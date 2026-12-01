package com.raster.moneycraft.desktop.preferences;

import com.raster.moneycraft.desktop.client.ApiProblemException;
import com.raster.moneycraft.desktop.client.DesktopApiClient;
import com.raster.moneycraft.desktop.client.DesktopJcsCanonicalizer;
import com.raster.moneycraft.desktop.client.VersionedResponse;
import com.raster.moneycraft.desktop.keyboard.DesktopCommandRegistry;
import com.raster.moneycraft.desktop.keyboard.KeyboardPreferenceState;
import com.raster.moneycraft.desktop.keyboard.ShortcutMode;
import java.awt.GraphicsEnvironment;
import java.awt.event.InputEvent;
import java.awt.event.KeyEvent;
import java.io.IOException;
import java.math.BigDecimal;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.attribute.PosixFileAttributeView;
import java.nio.file.attribute.PosixFilePermission;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;
import java.util.regex.Pattern;
import javax.swing.KeyStroke;
import javax.swing.SwingUtilities;

/**
 * Coordinates My Account ({@code /api/v1/me/ui-preferences}) and This Desktop OS-user-scoped
 * presentation preferences with independent property resolution, schemaVersion 2 validation,
 * revision conflict reporting, User A -> User B isolation, off-EDT async PATCH persistence,
 * live OS dark-mode detection, and Swing profile qualification guards
 * (Doc 50, Doc 52 §2, Swing Doc 03, PREF-A..F, S-03, GAP-W1-SWG-012/017).
 */
public final class DesktopPreferencesManager {

    private static final String SIGNED_OUT_SCOPE = "signed_out_anonymous_desktop";

    /**
     * Canonical qualified modifier chord patterns matching server {@code UiPreferencesService}
     * (Doc 45 §5, Doc 52 §2, KEY-001/KEY-002).
     */
    public static final Pattern ADMITTED_SWING_CHORD_PATTERN = Pattern.compile(
        "^(?:ctrl shift|alt shift|ctrl alt shift|ctrl alt) (?:[A-Z]|F(?:[1-9]|1[0-2]))$"
    );
    public static final Pattern ADMITTED_WEB_CHORD_PATTERN = Pattern.compile(
        "^(?:Ctrl\\+Shift|Alt\\+Shift|Ctrl\\+Alt\\+Shift|Ctrl\\+Alt)\\+(?:[A-Z]|F(?:[1-9]|1[0-2]))$"
    );

    private volatile URI hostOrigin;
    private final Path localPrefsDirectory;
    private final String qualifiedSwingProfileId;
    private final DesktopCommandRegistry commandRegistry;
    private final BooleanSupplier osDarkPreferenceDetector;
    private final DesktopJcsCanonicalizer canonicalizer = new DesktopJcsCanonicalizer();

    private volatile boolean localStorageWritable = true;
    private String activeSubjectScope = SIGNED_OUT_SCOPE;
    private UiPreferencesV2Dto accountConfirmed = UiPreferencesV2Dto.defaults();
    private String accountEtag;
    private String accountRevision = "0";
    private LocalOverrideEnvelope activeLocalOverrides = LocalOverrideEnvelope.empty(SIGNED_OUT_SCOPE);
    private UiPreferencesV2Dto unsavedAccountPreview;
    private String statusBanner = "Using default settings";
    private ConflictDetails lastConflict;

    public DesktopPreferencesManager(
        URI hostOrigin,
        Path localPrefsDirectory,
        String qualifiedSwingProfileId,
        DesktopCommandRegistry commandRegistry,
        BooleanSupplier osDarkPreferenceDetector
    ) {
        this.hostOrigin = Objects.requireNonNull(hostOrigin, "hostOrigin must not be null");
        this.localPrefsDirectory = Objects.requireNonNull(localPrefsDirectory, "localPrefsDirectory must not be null");
        this.qualifiedSwingProfileId = Objects.requireNonNull(
            qualifiedSwingProfileId,
            "qualifiedSwingProfileId must not be null"
        );
        this.commandRegistry = Objects.requireNonNull(commandRegistry, "commandRegistry must not be null");
        this.osDarkPreferenceDetector = Objects.requireNonNull(
            osDarkPreferenceDetector,
            "osDarkPreferenceDetector must not be null"
        );
        this.activeLocalOverrides = readValidatedLocalOverrides(SIGNED_OUT_SCOPE);
        applyEffectiveKeyboardToRegistry();
    }

    /**
     * Detects live OS dark-mode preference across macOS, Windows, and Linux with safe
     * fallback to {@code false} in headless or non-desktop environments (GAP-W1-SWG-012).
     */
    public static boolean detectOsDarkMode() {
        if (GraphicsEnvironment.isHeadless()) {
            return false;
        }
        String os = System.getProperty("os.name", "").toLowerCase(Locale.ROOT);
        try {
            if (os.contains("mac") || os.contains("darwin")) {
                Process p = new ProcessBuilder("/usr/bin/defaults", "read", "-g", "AppleInterfaceStyle")
                    .redirectErrorStream(true)
                    .start();
                if (p.waitFor(400, TimeUnit.MILLISECONDS) && p.exitValue() == 0) {
                    String out = new String(p.getInputStream().readAllBytes(), StandardCharsets.UTF_8).trim();
                    return "Dark".equalsIgnoreCase(out);
                }
                return false;
            }
            if (os.contains("win")) {
                Process p = new ProcessBuilder(
                    "reg", "query",
                    "HKCU\\Software\\Microsoft\\Windows\\CurrentVersion\\Themes\\Personalize",
                    "/v", "AppsUseLightTheme"
                ).redirectErrorStream(true).start();
                if (p.waitFor(500, TimeUnit.MILLISECONDS) && p.exitValue() == 0) {
                    String out = new String(p.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
                    return out.contains("0x0");
                }
                return false;
            }
            if (os.contains("linux")) {
                Process p = new ProcessBuilder(
                    "gsettings", "get", "org.gnome.desktop.interface", "color-scheme"
                ).redirectErrorStream(true).start();
                if (p.waitFor(400, TimeUnit.MILLISECONDS) && p.exitValue() == 0) {
                    String out = new String(p.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
                    return out.toLowerCase(Locale.ROOT).contains("prefer-dark");
                }
            }
        } catch (Exception ignored) {
            return false;
        }
        return false;
    }

    public URI hostOrigin() {
        return hostOrigin;
    }

    /**
     * Rebinds local desktop preference namespace when the workstation switches backend host IP/URL
     * (GAP-W1-SWG-012).
     */
    public synchronized void rebindHostOrigin(URI nextHostOrigin) {
        Objects.requireNonNull(nextHostOrigin, "nextHostOrigin must not be null");
        if (nextHostOrigin.equals(this.hostOrigin)) {
            return;
        }
        this.hostOrigin = nextHostOrigin;
        this.activeSubjectScope = SIGNED_OUT_SCOPE;
        this.accountConfirmed = UiPreferencesV2Dto.defaults();
        this.accountRevision = "0";
        this.accountEtag = null;
        this.unsavedAccountPreview = null;
        this.lastConflict = null;
        this.activeLocalOverrides = readValidatedLocalOverrides(SIGNED_OUT_SCOPE);
        applyEffectiveKeyboardToRegistry();
    }

    public void setLocalStorageWritable(boolean writable) {
        this.localStorageWritable = writable;
    }

    public synchronized String statusBanner() {
        return statusBanner;
    }

    public synchronized Optional<ConflictDetails> lastConflict() {
        return Optional.ofNullable(lastConflict);
    }

    public synchronized String activeSubjectScope() {
        return activeSubjectScope;
    }

    public synchronized String accountRevision() {
        return accountRevision;
    }

    public synchronized String accountEtag() {
        return accountEtag;
    }

    public synchronized UiPreferencesV2Dto accountConfirmed() {
        return accountConfirmed;
    }

    public synchronized AppearanceMode effectiveAppearanceChoice() {
        if (activeLocalOverrides.appearance() != null) {
            return activeLocalOverrides.appearance();
        }
        if (unsavedAccountPreview != null) {
            return unsavedAccountPreview.appearance();
        }
        return accountConfirmed.appearance();
    }

    /**
     * Resolves {@code SYSTEM} live against the OS dark-mode detector without rewriting the saved choice.
     */
    public synchronized boolean isEffectiveDarkTheme() {
        AppearanceMode choice = effectiveAppearanceChoice();
        if (choice == AppearanceMode.DARK) {
            return true;
        }
        if (choice == AppearanceMode.LIGHT) {
            return false;
        }
        return osDarkPreferenceDetector.getAsBoolean();
    }

    public synchronized BigDecimal effectiveTextScalePercent() {
        if (activeLocalOverrides.textScalePercent() != null) {
            return activeLocalOverrides.textScalePercent();
        }
        if (unsavedAccountPreview != null) {
            return unsavedAccountPreview.textScalePercent();
        }
        return accountConfirmed.textScalePercent();
    }

    /**
     * Returns the effective canonical keyboard wire payload suitable for server
     * {@code PATCH /api/v1/me/ui-preferences} sync and conflict resolution.
     */
    public synchronized UiPreferencesV2Dto.KeyboardWireValue effectiveKeyboardWireValue() {
        UiPreferencesV2Dto.KeyboardWireValue raw = activeLocalOverrides.keyboard();
        if (raw == null) {
            raw = unsavedAccountPreview != null
                ? unsavedAccountPreview.keyboard()
                : accountConfirmed.keyboard();
        }
        return canonicalizeKeyboardWireValue(raw);
    }

    /**
     * Formats a Swing {@link KeyStroke} into the exact canonical Swing chord grammar admitted by
     * server {@code UiPreferencesService.ADMITTED_SWING_CHORD_PATTERN} (e.g. {@code "ctrl shift S"},
     * {@code "alt shift A"}, {@code "ctrl alt F2"}, {@code "ctrl alt shift K"}) instead of JDK
     * {@link KeyStroke#toString()} ({@code "shift ctrl pressed S"}).
     */
    public static String formatCanonicalSwingChord(KeyStroke keyStroke) {
        if (keyStroke == null) {
            throw new IllegalArgumentException("KeyStroke must not be null.");
        }
        int mods = keyStroke.getModifiers();
        boolean ctrl = (mods & InputEvent.CTRL_DOWN_MASK) != 0;
        boolean alt = (mods & InputEvent.ALT_DOWN_MASK) != 0;
        boolean shift = (mods & InputEvent.SHIFT_DOWN_MASK) != 0;
        boolean meta = (mods & InputEvent.META_DOWN_MASK) != 0;
        if (meta) {
            throw new IllegalArgumentException("Meta modifier is not permitted in server-admitted Swing modifier chords.");
        }
        String modifierPrefix;
        if (ctrl && alt && shift) {
            modifierPrefix = "ctrl alt shift";
        } else if (ctrl && shift) {
            modifierPrefix = "ctrl shift";
        } else if (alt && shift) {
            modifierPrefix = "alt shift";
        } else if (ctrl && alt) {
            modifierPrefix = "ctrl alt";
        } else {
            throw new IllegalArgumentException(
                "Modifier chord must use ctrl shift, alt shift, ctrl alt, or ctrl alt shift."
            );
        }
        int kc = keyStroke.getKeyCode();
        String keyToken;
        if (kc >= KeyEvent.VK_A && kc <= KeyEvent.VK_Z) {
            keyToken = String.valueOf((char) ('A' + (kc - KeyEvent.VK_A)));
        } else if (kc >= KeyEvent.VK_F1 && kc <= KeyEvent.VK_F12) {
            keyToken = "F" + (kc - KeyEvent.VK_F1 + 1);
        } else {
            throw new IllegalArgumentException(
                "Modifier override key must be an ASCII letter (A-Z) or function key (F1-F12)."
            );
        }
        String formatted = modifierPrefix + " " + keyToken;
        if (!ADMITTED_SWING_CHORD_PATTERN.matcher(formatted).matches()) {
            throw new IllegalArgumentException("Formatted chord failed canonical pattern check: " + formatted);
        }
        return formatted;
    }

    /**
     * Normalizes a wire chord string into a server-admitted Swing or Web qualified modifier chord.
     */
    public static String normalizeWireChordId(String rawChordId) {
        if (rawChordId == null || rawChordId.isBlank()) {
            throw new IllegalArgumentException("chordId must not be blank.");
        }
        String trimmed = rawChordId.trim();
        if (ADMITTED_SWING_CHORD_PATTERN.matcher(trimmed).matches()
            || ADMITTED_WEB_CHORD_PATTERN.matcher(trimmed).matches()) {
            return trimmed;
        }
        KeyStroke parsed = KeyStroke.getKeyStroke(trimmed);
        if (parsed == null) {
            throw new IllegalArgumentException("Invalid or unqualified keyboard chord: " + trimmed);
        }
        return formatCanonicalSwingChord(parsed);
    }

    public static UiPreferencesV2Dto.KeyboardWireValue canonicalizeKeyboardWireValue(
        UiPreferencesV2Dto.KeyboardWireValue raw
    ) {
        if (raw == null) {
            return UiPreferencesV2Dto.KeyboardWireValue.defaults();
        }
        String normalizedProfile = raw.profileId() != null && !raw.profileId().isBlank()
            ? raw.profileId().trim()
            : null;
        List<UiPreferencesV2Dto.KeyboardOverrideEntry> normalizedOverrides = new ArrayList<>(raw.overrides().size());
        for (UiPreferencesV2Dto.KeyboardOverrideEntry entry : raw.overrides()) {
            normalizedOverrides.add(new UiPreferencesV2Dto.KeyboardOverrideEntry(
                entry.contextId().trim(),
                entry.commandId().trim(),
                normalizeWireChordId(entry.chordId())
            ));
        }
        return new UiPreferencesV2Dto.KeyboardWireValue(
            raw.version(),
            raw.mode(),
            raw.locale(),
            normalizedProfile,
            normalizedOverrides
        );
    }

    public synchronized boolean isLocalAppearanceMaskingAccount() {
        return !SIGNED_OUT_SCOPE.equals(activeSubjectScope) && activeLocalOverrides.appearance() != null;
    }

    /**
     * Loads authenticated account preferences after sign-in, discarding any prior person's state
     * without uploading signed-out choices automatically (Doc 50 §5, PREF-B).
     */
    public synchronized void onAuthenticatedAccountLoaded(VersionedResponse<UiPreferencesEnvelopeDto> response) {
        Objects.requireNonNull(response, "response must not be null");
        UiPreferencesEnvelopeDto env = response.body();
        this.activeSubjectScope = env.subjectScope();
        this.accountConfirmed = env.preferences();
        this.accountRevision = env.revision();
        this.accountEtag = response.etag();
        this.unsavedAccountPreview = null;
        this.lastConflict = null;
        this.activeLocalOverrides = readValidatedLocalOverrides(env.subjectScope());
        this.statusBanner = "Loaded account settings (rev " + env.revision() + ")";
        applyEffectiveKeyboardToRegistry();
    }

    public synchronized void onAccountFetchFailed(String safeScopeOrNull) {
        if (safeScopeOrNull != null && !safeScopeOrNull.isBlank()) {
            this.activeSubjectScope = safeScopeOrNull;
            this.activeLocalOverrides = readValidatedLocalOverrides(safeScopeOrNull);
        }
        this.statusBanner = "Account settings could not be loaded. Your saved settings have not been changed.";
        applyEffectiveKeyboardToRegistry();
    }

    /**
     * Clears authenticated in-memory state and pending previews on logout/expiry/person switch (PREF-B).
     */
    public synchronized void onLogoutOrSessionExpired() {
        this.activeSubjectScope = SIGNED_OUT_SCOPE;
        this.accountConfirmed = UiPreferencesV2Dto.defaults();
        this.accountRevision = "0";
        this.accountEtag = null;
        this.unsavedAccountPreview = null;
        this.lastConflict = null;
        this.activeLocalOverrides = readValidatedLocalOverrides(SIGNED_OUT_SCOPE);
        this.statusBanner = "Signed out; using signed-out desktop appearance settings.";
        commandRegistry.clearPreferencesOnLogout();
        applyEffectiveKeyboardToRegistry();
    }

    /**
     * Saves an explicit local override for this desktop installation and current subjectScope only.
     */
    public synchronized void saveLocalDesktopOverride(
        AppearanceMode appearanceOrInherit,
        BigDecimal textScaleOrInherit,
        UiPreferencesV2Dto.KeyboardWireValue keyboardOrInherit
    ) {
        if (textScaleOrInherit != null && !UiPreferencesV2Dto.isAllowedScale(textScaleOrInherit)) {
            throw new IllegalArgumentException("Unsupported textScalePercent: " + textScaleOrInherit);
        }
        UiPreferencesV2Dto.KeyboardWireValue normalizedKeyboard = keyboardOrInherit == null
            ? null
            : canonicalizeKeyboardWireValue(keyboardOrInherit);
        LocalOverrideEnvelope updated = new LocalOverrideEnvelope(
            2,
            activeSubjectScope,
            qualifiedSwingProfileId,
            appearanceOrInherit,
            textScaleOrInherit,
            normalizedKeyboard
        );
        this.activeLocalOverrides = updated;
        persistLocalOverrides(updated);
        applyEffectiveKeyboardToRegistry();
    }

    public synchronized void clearSelectedLocalOverrides(
        boolean clearAppearance,
        boolean clearTextScale,
        boolean clearKeyboard
    ) {
        LocalOverrideEnvelope updated = new LocalOverrideEnvelope(
            2,
            activeSubjectScope,
            qualifiedSwingProfileId,
            clearAppearance ? null : activeLocalOverrides.appearance(),
            clearTextScale ? null : activeLocalOverrides.textScalePercent(),
            clearKeyboard ? null : activeLocalOverrides.keyboard()
        );
        this.activeLocalOverrides = updated;
        persistLocalOverrides(updated);
        this.statusBanner = "Using account settings for cleared local properties.";
        applyEffectiveKeyboardToRegistry();
    }

    public synchronized void resetThisDesktopAppearanceSettings() {
        this.activeLocalOverrides = LocalOverrideEnvelope.empty(activeSubjectScope);
        Path file = localOverrideFilePath(activeSubjectScope);
        try {
            Files.deleteIfExists(file);
            this.statusBanner = "Reset this desktop's local appearance overrides.";
        } catch (IOException ignored) {
            this.statusBanner = "Desktop settings cleared for this session only.";
        }
        applyEffectiveKeyboardToRegistry();
    }

    /**
     * Non-blocking off-EDT PATCH for authenticated account settings via {@link DesktopApiClient}
     * using {@code If-Match} and UUID {@code Idempotency-Key}; hydrates 412 conflict details
     * directly from the server ProblemDetail payload without blocking the Swing EDT ([SW-S04]).
     */
    public CompletableFuture<Void> patchAccountPreferencesAsync(
        DesktopApiClient apiClient,
        UiPreferencesEnvelopeDto.PatchChanges changes,
        UUID intentionId,
        Runnable onCompletedOnEdt
    ) {
        Objects.requireNonNull(apiClient, "apiClient must not be null");
        Objects.requireNonNull(changes, "changes must not be null");

        UiPreferencesEnvelopeDto.PatchChanges canonicalChanges = changes.keyboard() == null
            ? changes
            : new UiPreferencesEnvelopeDto.PatchChanges(
                changes.appearance(),
                changes.textScalePercent(),
                canonicalizeKeyboardWireValue(changes.keyboard())
            );

        String currentEtag;
        UiPreferencesV2Dto previewCandidate;
        synchronized (this) {
            if (SIGNED_OUT_SCOPE.equals(activeSubjectScope) || accountEtag == null) {
                throw new IllegalStateException(
                    "Authenticate and load account preferences before saving to My account."
                );
            }
            previewCandidate = new UiPreferencesV2Dto(
                2,
                canonicalChanges.appearance() != null ? canonicalChanges.appearance() : accountConfirmed.appearance(),
                canonicalChanges.textScalePercent() != null ? canonicalChanges.textScalePercent() : accountConfirmed.textScalePercent(),
                canonicalChanges.keyboard() != null ? canonicalChanges.keyboard() : accountConfirmed.keyboard()
            );
            this.unsavedAccountPreview = previewCandidate;
            this.statusBanner = "Saving account settings...";
            currentEtag = this.accountEtag;
        }

        UUID resolvedIntention = intentionId == null ? UUID.randomUUID() : intentionId;
        return apiClient.patchAccountUiPreferences(
            new UiPreferencesEnvelopeDto.PatchRequest(2, canonicalChanges),
            currentEtag,
            resolvedIntention
        ).handle((committed, ex) -> {
            if (ex == null && committed != null && committed.body() != null) {
                applyCommittedAccountPatch(committed);
            } else {
                applyFailedAccountPatch(ex, previewCandidate);
            }
            if (onCompletedOnEdt != null) {
                if (SwingUtilities.isEventDispatchThread()) {
                    onCompletedOnEdt.run();
                } else {
                    SwingUtilities.invokeLater(onCompletedOnEdt);
                }
            }
            return null;
        });
    }

    /**
     * Patches authenticated account settings; never blocks the Swing EDT (delegates asynchronously
     * if invoked on the EDT; waits off-EDT when called from background/test threads).
     */
    public void patchAccountPreferences(
        DesktopApiClient apiClient,
        UiPreferencesEnvelopeDto.PatchChanges changes,
        UUID intentionId
    ) {
        CompletableFuture<Void> future = patchAccountPreferencesAsync(apiClient, changes, intentionId, null);
        if (!SwingUtilities.isEventDispatchThread()) {
            future.join();
        }
    }

    /**
     * Applies the server's latest preferences directly from a 412 conflict payload without requiring
     * an extra GET request (GAP-W1-SWG-017).
     */
    public synchronized void reloadLatestFromConflict() {
        if (lastConflict == null) {
            return;
        }
        this.accountConfirmed = lastConflict.currentAccountValue();
        if (lastConflict.serverRevision() != null && !lastConflict.serverRevision().isBlank()) {
            this.accountRevision = lastConflict.serverRevision();
        }
        if (lastConflict.serverEtag() != null && !lastConflict.serverEtag().isBlank()) {
            this.accountEtag = lastConflict.serverEtag();
        }
        this.unsavedAccountPreview = null;
        this.lastConflict = null;
        this.statusBanner = "Reloaded latest account settings (rev " + accountRevision + ").";
        applyEffectiveKeyboardToRegistry();
    }

    /**
     * Re-applies the user's proposed changes against the latest server ETag received in the 412 conflict.
     */
    public CompletableFuture<Void> reapplyProposedChangesAfterConflictAsync(
        DesktopApiClient apiClient,
        Runnable onCompletedOnEdt
    ) {
        Objects.requireNonNull(apiClient, "apiClient must not be null");
        UiPreferencesV2Dto proposed;
        synchronized (this) {
            if (lastConflict == null) {
                return CompletableFuture.completedFuture(null);
            }
            proposed = lastConflict.proposedPreviewValue();
            if (lastConflict.serverEtag() != null && !lastConflict.serverEtag().isBlank()) {
                this.accountEtag = lastConflict.serverEtag();
            }
            if (lastConflict.serverRevision() != null && !lastConflict.serverRevision().isBlank()) {
                this.accountRevision = lastConflict.serverRevision();
            }
            this.accountConfirmed = lastConflict.currentAccountValue();
        }
        return patchAccountPreferencesAsync(
            apiClient,
            new UiPreferencesEnvelopeDto.PatchChanges(
                proposed.appearance(),
                proposed.textScalePercent(),
                proposed.keyboard()
            ),
            UUID.randomUUID(),
            onCompletedOnEdt
        );
    }

    private synchronized void applyCommittedAccountPatch(VersionedResponse<UiPreferencesEnvelopeDto> committed) {
        this.accountConfirmed = committed.body().preferences();
        this.accountRevision = committed.body().revision();
        this.accountEtag = committed.etag();
        this.unsavedAccountPreview = null;
        this.lastConflict = null;
        this.statusBanner = isLocalAppearanceMaskingAccount()
            ? "Saved to your account (masked on this desktop by local override)."
            : "Saved to your account (rev " + accountRevision + ").";
        applyEffectiveKeyboardToRegistry();
    }

    private synchronized void applyFailedAccountPatch(Throwable ex, UiPreferencesV2Dto previewCandidate) {
        Throwable cause = ex != null && ex.getCause() != null ? ex.getCause() : ex;
        if (cause instanceof ApiProblemException problem && problem.isStaleOptimisticLock()) {
            UiPreferencesV2Dto serverLatest = problem.conflictCurrentEnvelope()
                .map(UiPreferencesEnvelopeDto::preferences)
                .orElse(accountConfirmed);
            String serverRev = problem.conflictCurrentEnvelope()
                .map(UiPreferencesEnvelopeDto::revision)
                .orElse(accountRevision);
            String serverEtag = problem.conflictServerEtag().orElse(accountEtag);
            this.lastConflict = new ConflictDetails(
                serverLatest,
                previewCandidate,
                problem.detail(),
                serverRev,
                serverEtag,
                problem.conflictingFields()
            );
            this.statusBanner = "These settings changed in another session. Review the saved values before applying your changes.";
        } else {
            this.statusBanner = "Your account setting could not be saved. This preview is still visible. Retry or revert.";
        }
        applyEffectiveKeyboardToRegistry();
    }

    private void applyEffectiveKeyboardToRegistry() {
        UiPreferencesV2Dto.KeyboardWireValue effectiveWire = activeLocalOverrides.keyboard();
        if (effectiveWire == null) {
            effectiveWire = unsavedAccountPreview != null
                ? unsavedAccountPreview.keyboard()
                : accountConfirmed.keyboard();
        }
        String ownerId = SIGNED_OUT_SCOPE.equals(activeSubjectScope) ? null : activeSubjectScope;
        if (effectiveWire.mode() == ShortcutMode.MODIFIER) {
            // Swing Doc 03 & Doc 50 §8: Never interpret a browser profileId as Swing-qualified!
            if (!qualifiedSwingProfileId.equals(effectiveWire.profileId())) {
                commandRegistry.applyPreferences(new KeyboardPreferenceState(
                    1, ownerId, ShortcutMode.OFF, "en-GB", null, Map.of()
                ));
                this.statusBanner = "Saved keyboard profile '" + effectiveWire.profileId()
                    + "' is not qualified for this Swing desktop; character/modifier shortcuts set to OFF.";
                return;
            }
            Map<String, KeyStroke> mappedOverrides = new LinkedHashMap<>();
            for (UiPreferencesV2Dto.KeyboardOverrideEntry entry : mapEntries(effectiveWire)) {
                KeyStroke ks = KeyStroke.getKeyStroke(entry.chordId());
                if (ks == null) {
                    commandRegistry.applyPreferences(new KeyboardPreferenceState(
                        1, ownerId, ShortcutMode.OFF, "en-GB", null, Map.of()
                    ));
                    return;
                }
                mappedOverrides.put(
                    KeyboardPreferenceState.overrideKey(entry.contextId(), entry.commandId()),
                    ks
                );
            }
            try {
                commandRegistry.applyPreferences(new KeyboardPreferenceState(
                    1, ownerId, ShortcutMode.MODIFIER, "en-GB", qualifiedSwingProfileId, mappedOverrides
                ));
            } catch (RuntimeException invalid) {
                commandRegistry.applyPreferences(new KeyboardPreferenceState(
                    1, ownerId, ShortcutMode.OFF, "en-GB", null, Map.of()
                ));
            }
            return;
        }

        commandRegistry.applyPreferences(new KeyboardPreferenceState(
            1, ownerId, effectiveWire.mode(), "en-GB", null, Map.of()
        ));
    }

    private static List<UiPreferencesV2Dto.KeyboardOverrideEntry> mapEntries(
        UiPreferencesV2Dto.KeyboardWireValue wire
    ) {
        return wire.overrides();
    }

    private LocalOverrideEnvelope readValidatedLocalOverrides(String scope) {
        if (!localStorageWritable) {
            return LocalOverrideEnvelope.empty(scope);
        }
        Path file = localOverrideFilePath(scope);
        if (!Files.exists(file)) {
            return LocalOverrideEnvelope.empty(scope);
        }
        try {
            byte[] bytes = Files.readAllBytes(file);
            if (bytes.length > 16384) {
                return LocalOverrideEnvelope.empty(scope);
            }
            LocalOverrideEnvelope parsed = canonicalizer.wireMapper()
                .readValue(new String(bytes, StandardCharsets.UTF_8), LocalOverrideEnvelope.class);
            if (parsed.schemaVersion() != 2 || !scope.equals(parsed.subjectScope())) {
                return LocalOverrideEnvelope.empty(scope);
            }
            if (parsed.textScalePercent() != null && !UiPreferencesV2Dto.isAllowedScale(parsed.textScalePercent())) {
                return new LocalOverrideEnvelope(
                    2, scope, qualifiedSwingProfileId, parsed.appearance(), null, parsed.keyboard()
                );
            }
            return parsed;
        } catch (Exception ignored) {
            // Malformed or newer unsupported schema falls back safely without overwriting.
            return LocalOverrideEnvelope.empty(scope);
        }
    }

    private void persistLocalOverrides(LocalOverrideEnvelope envelope) {
        if (!localStorageWritable) {
            this.statusBanner = "Desktop settings could not be stored. Applies for this session only.";
            return;
        }
        try {
            Files.createDirectories(localPrefsDirectory);
            Path target = localOverrideFilePath(envelope.subjectScope());
            Path tmp = target.resolveSibling(target.getFileName() + ".tmp");
            byte[] jsonBytes = canonicalizer.writeWireJson(envelope).getBytes(StandardCharsets.UTF_8);
            Files.write(tmp, jsonBytes);
            PosixFileAttributeView posix = Files.getFileAttributeView(tmp, PosixFileAttributeView.class);
            if (posix != null) {
                Set<PosixFilePermission> perms = EnumSet.of(
                    PosixFilePermission.OWNER_READ,
                    PosixFilePermission.OWNER_WRITE
                );
                Files.setPosixFilePermissions(tmp, perms);
            }
            Files.move(tmp, target, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            this.statusBanner = "Saved local override for this desktop.";
        } catch (IOException ignored) {
            this.statusBanner = "Desktop settings could not be stored. Applies for this session only.";
        }
    }

    private Path localOverrideFilePath(String scope) {
        String nsHash = canonicalizer.sha256Hex(hostOrigin + "|" + scope).substring(0, 24);
        return localPrefsDirectory.resolve("ui-prefs-v2-" + nsHash + ".json");
    }

    public record LocalOverrideEnvelope(
        int schemaVersion,
        String subjectScope,
        String desktopProfileId,
        AppearanceMode appearance,
        BigDecimal textScalePercent,
        UiPreferencesV2Dto.KeyboardWireValue keyboard
    ) {
        public static LocalOverrideEnvelope empty(String scope) {
            return new LocalOverrideEnvelope(2, scope, "mc-swing-default-en-gb", null, null, null);
        }
    }

    public record ConflictDetails(
        UiPreferencesV2Dto currentAccountValue,
        UiPreferencesV2Dto proposedPreviewValue,
        String serverDetail,
        String serverRevision,
        String serverEtag,
        List<String> conflictingFields
    ) {
        public ConflictDetails {
            conflictingFields = conflictingFields == null ? List.of() : List.copyOf(conflictingFields);
        }

        public ConflictDetails(
            UiPreferencesV2Dto currentAccountValue,
            UiPreferencesV2Dto proposedPreviewValue,
            String serverDetail
        ) {
            this(currentAccountValue, proposedPreviewValue, serverDetail, null, null, List.of());
        }
    }
}
