package com.raster.moneycraft.desktop.keyboard;

import java.awt.Component;
import java.awt.GraphicsEnvironment;
import java.awt.Toolkit;
import java.awt.event.ActionEvent;
import java.awt.event.InputEvent;
import java.awt.event.KeyEvent;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Deque;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.BooleanSupplier;
import javax.swing.AbstractAction;
import javax.swing.ActionMap;
import javax.swing.InputMap;
import javax.swing.JComboBox;
import javax.swing.JComponent;
import javax.swing.JTable;
import javax.swing.KeyStroke;
import javax.swing.text.JTextComponent;

/**
 * Shared semantic command registry and Swing InputMap/ActionMap + immediate modal action-letter
 * dispatcher for MoneyCraft Desktop (KEY-001, KEY-002, DEV-003).
 */
public final class DesktopCommandRegistry {

    public static final String DESIGNATED_CAPTURE_CLIENT_PROP = "mc.designatedCaptureControl";

    /**
     * Exact 17 Wave 7 Banking, Auto-BRS, Cheque/Post-Dated, OCR Staging &amp; SUPER_ADMIN Vault
     * modal/screen context IDs synchronized 1:1 with server {@code UiPreferencesService} ({@code W7-SWG-011}).
     */
    public static final Set<String> ADMITTED_WAVE7_CONTEXTS = Set.of(
        "banking.brs",
        "banking.statementImport",
        "banking.brsConfigure",
        "banking.brsCreateVoucher",
        "banking.chequeRegister",
        "banking.chequeBookCreate",
        "banking.chequeStatus",
        "banking.chequePrintConfig",
        "banking.depositSlip",
        "banking.postDated",
        "banking.pdcRegularize",
        "banking.ocrStaging",
        "banking.ocrReview",
        "banking.ocrReject",
        "government.vault",
        "government.credentialStage",
        "government.bankLedgerLink"
    );

    /**
     * Exact 10 Wave 8 Native .1800 Migration, Data Exchange, Spreadsheet Wizard, Extensions/TDL,
     * Admin Console, Service Keys, Period Locks &amp; Alt+Y Data Ops modal/screen context IDs
     * synchronized 1:1 with server {@code UiPreferencesService} ({@code W8-SWG-006}, {@code SHORTCUT_SPEC §6.1}).
     */
    public static final Set<String> ADMITTED_WAVE8_CONTEXTS = Set.of(
        "migration.stage1800",
        "exchange.importExport",
        "spreadsheet.wizard",
        "extension.workbench",
        "extension.tdlImport",
        "admin.principals",
        "admin.serviceKeys",
        "admin.periodLocks",
        "data.backupRestore",
        "data.splitVerifyRepair"
    );

    private final Map<String, DesktopCommandDefinition> definitions = new LinkedHashMap<>();
    private final Map<String, NativeKeyBindingProfile> admittedProfiles = new LinkedHashMap<>();
    private final Deque<ActiveModalContext> modalStack = new ArrayDeque<>();
    private final Set<Integer> currentlyHeldKeyCodes = new HashSet<>();
    private final List<ScopedBindingTarget> boundComponents = new ArrayList<>();
    private final AtomicLong contextGeneration = new AtomicLong(1L);

    private KeyboardPreferenceState preferenceState = KeyboardPreferenceState.defaults(null);
    private boolean unframedWedgeScannerActive;
    private String inFlightMutationCommandId;

    public DesktopCommandRegistry() {
        registerDefaultDefinitions();
        NativeKeyBindingProfile defaultProfile = NativeKeyBindingProfile.defaultDesktopProfile();
        admittedProfiles.put(defaultProfile.profileId(), defaultProfile);
    }

    public void registerCommand(DesktopCommandDefinition definition) {
        Objects.requireNonNull(definition, "definition must not be null");
        definitions.put(definition.commandId(), definition);
    }

    public void registerProfile(NativeKeyBindingProfile profile) {
        Objects.requireNonNull(profile, "profile must not be null");
        admittedProfiles.put(profile.profileId(), profile);
    }

    public Optional<DesktopCommandDefinition> findCommand(String commandId) {
        return Optional.ofNullable(definitions.get(commandId));
    }

    public Map<String, DesktopCommandDefinition> commands() {
        return Collections.unmodifiableMap(definitions);
    }

    /**
     * Returns context-scoped alias chords per Doc 59 (e.g. {@code Alt+N} for Calculator outside
     * comparative reports, {@code Alt+R} for Repeat Narration inside Voucher Entry and Reject in
     * Approval Queue, {@code Alt+P} for Post in Approval Queue, {@code F4} for Filter Voucher Type
     * in Day Book, and {@code Ctrl+O} for MCA Edit Log) without introducing shell-scope collisions.
     */
    public Map<String, List<KeyStroke>> contextualAliasBindings() {
        Map<String, List<KeyStroke>> aliases = new LinkedHashMap<>();
        aliases.put("audit.editLog", List.of(KeyStroke.getKeyStroke("ctrl O")));
        aliases.put("shell.calculator", List.of(KeyStroke.getKeyStroke("alt N")));
        aliases.put("voucher.repeatNarration", List.of(KeyStroke.getKeyStroke("alt R")));
        aliases.put("voucher.toggleOptional", List.of(KeyStroke.getKeyStroke("alt L")));
        aliases.put("daybook.filterType", List.of(KeyStroke.getKeyStroke(KeyEvent.VK_F4, 0)));
        aliases.put("approval.reject", List.of(KeyStroke.getKeyStroke("alt R")));
        aliases.put("approval.post", List.of(KeyStroke.getKeyStroke("alt P")));
        aliases.put("report.addColumn", List.of(KeyStroke.getKeyStroke("alt C"), KeyStroke.getKeyStroke("ctrl alt C")));
        aliases.put("report.alterColumn", List.of(KeyStroke.getKeyStroke("alt A")));
        aliases.put("report.deleteColumn", List.of(KeyStroke.getKeyStroke("alt D")));
        aliases.put("report.switchGroup", List.of(KeyStroke.getKeyStroke(KeyEvent.VK_F4, 0)));
        aliases.put("report.toggleItemWise", List.of(KeyStroke.getKeyStroke(KeyEvent.VK_F5, 0)));
        aliases.put("report.monthlySummary", List.of(KeyStroke.getKeyStroke(KeyEvent.VK_F6, 0)));
        aliases.put("report.toggleProfit", List.of(KeyStroke.getKeyStroke(KeyEvent.VK_F7, 0)));
        aliases.put("order.toggleAllOrders", List.of(KeyStroke.getKeyStroke(KeyEvent.VK_F8, 0)));
        aliases.put("order.preclose", List.of(KeyStroke.getKeyStroke("alt W")));
        aliases.put("inventory.stockQuery", List.of(KeyStroke.getKeyStroke("alt S")));
        aliases.put("voucher.stockQuery", List.of(KeyStroke.getKeyStroke("alt S")));
        aliases.put("voucher.linkOpenOrder", List.of(KeyStroke.getKeyStroke("alt shift O")));
        aliases.put("voucher.expandBomPreview", List.of(KeyStroke.getKeyStroke("alt B")));
        aliases.put("report.changeView", List.of(KeyStroke.getKeyStroke("ctrl H"), KeyStroke.getKeyStroke("alt H")));
        aliases.put("report.verticalToggle", List.of(KeyStroke.getKeyStroke("ctrl H"), KeyStroke.getKeyStroke("alt H")));
        aliases.put("report.switchLedgerOrGroup", List.of(KeyStroke.getKeyStroke(KeyEvent.VK_F4, 0)));
        aliases.put("report.switchLedger", List.of(KeyStroke.getKeyStroke(KeyEvent.VK_F4, 0)));
        aliases.put("report.toggleLedgerWise", List.of(KeyStroke.getKeyStroke(KeyEvent.VK_F5, 0)));
        aliases.put("report.ledgerWise", List.of(KeyStroke.getKeyStroke(KeyEvent.VK_F5, 0)));
        aliases.put("report.monthlyOrAgeing", List.of(KeyStroke.getKeyStroke(KeyEvent.VK_F6, 0)));
        aliases.put("report.ageingBuckets", List.of(KeyStroke.getKeyStroke(KeyEvent.VK_F6, 0)));
        aliases.put("report.togglePercentages", List.of(KeyStroke.getKeyStroke(KeyEvent.VK_F7, 0)));
        aliases.put("report.showPercentages", List.of(KeyStroke.getKeyStroke(KeyEvent.VK_F7, 0)));
        aliases.put("report.toggleColumnar", List.of(KeyStroke.getKeyStroke(KeyEvent.VK_F8, 0)));
        aliases.put("report.columnar", List.of(KeyStroke.getKeyStroke(KeyEvent.VK_F8, 0)));
        aliases.put("print.exportExcel", List.of(KeyStroke.getKeyStroke("alt shift E")));
        return Collections.unmodifiableMap(aliases);
    }

    public long currentGeneration() {
        return contextGeneration.get();
    }

    public KeyboardPreferenceState preferenceState() {
        return preferenceState;
    }

    public boolean isUnframedWedgeScannerActive() {
        return unframedWedgeScannerActive;
    }

    public boolean isCharacterShortcutDispatchEffective() {
        return !unframedWedgeScannerActive && preferenceState.mode() == ShortcutMode.CHARACTER;
    }

    /**
     * Turns on or off unframed keyboard-wedge barcode workflow suppression (DEV-003, KEY-001).
     * Forces all character-only shortcuts off across open and newly opened modals without
     * overwriting the user's saved preference mode.
     */
    public synchronized void setUnframedWedgeScannerActive(boolean active) {
        if (this.unframedWedgeScannerActive != active) {
            this.unframedWedgeScannerActive = active;
            advanceGeneration();
        }
    }

    public synchronized void bindAuthenticatedOwner(String principalId) {
        Objects.requireNonNull(principalId, "principalId must not be null");
        String existingOwner = preferenceState.ownerPrincipalId();
        if (existingOwner == null) {
            this.preferenceState = new KeyboardPreferenceState(
                1,
                principalId,
                preferenceState.mode(),
                preferenceState.locale(),
                preferenceState.qualifiedProfileId(),
                preferenceState.modifierOverrides()
            );
        } else if (!existingOwner.equals(principalId)) {
            this.preferenceState = KeyboardPreferenceState.defaults(principalId);
        }
        advanceGeneration();
    }

    public synchronized void clearPreferencesOnLogout() {
        this.preferenceState = KeyboardPreferenceState.defaults(null);
        this.inFlightMutationCommandId = null;
        this.currentlyHeldKeyCodes.clear();
        this.modalStack.clear();
        advanceGeneration();
    }

    /**
     * Atomically validates and applies a user preference state, advancing contextGeneration.
     */
    public synchronized void applyPreferences(KeyboardPreferenceState nextPreference) {
        Objects.requireNonNull(nextPreference, "nextPreference must not be null");
        if (nextPreference.mode() == ShortcutMode.MODIFIER) {
            String profileId = nextPreference.qualifiedProfileId();
            if (profileId == null || !admittedProfiles.containsKey(profileId)) {
                throw new InvalidModalActionSetException(
                    "MODIFIER mode requires a qualified NativeKeyBindingProfile (" + profileId + ")."
                );
            }
            NativeKeyBindingProfile profile = admittedProfiles.get(profileId);
            Set<String> seenPerContext = new HashSet<>();
            for (Map.Entry<String, KeyStroke> entry : nextPreference.modifierOverrides().entrySet()) {
                KeyStroke chord = entry.getValue();
                if (chord == null || (chord.getModifiers() & (InputEvent.CTRL_DOWN_MASK | InputEvent.ALT_DOWN_MASK)) == 0) {
                    throw new InvalidModalActionSetException(
                        "Override chord for '" + entry.getKey() + "' must include a qualified Ctrl/Alt modifier."
                    );
                }
                String chordToken = entry.getKey().split("::")[0] + "|" + chord;
                if (!seenPerContext.add(chordToken)) {
                    throw new InvalidModalActionSetException(
                        "Duplicate modifier chord override within same context: " + chord
                    );
                }
                if (profile.systemReservedUnavailableBindings().contains(chord.toString())) {
                    throw new InvalidModalActionSetException(
                        "Chord conflicts with OS-reserved binding: " + chord
                    );
                }
            }
        }
        this.preferenceState = nextPreference;
        advanceGeneration();
        rebindAllScopedComponents();
    }

    /**
     * Connects scoped ANCESTOR InputMap/ActionMap bindings to shared semantic command handlers,
     * avoiding duplicate window-level bindings with unpredictable lookup order (KEY-002).
     */
    public synchronized void bindScopedCommands(
        JComponent container,
        Map<String, Runnable> handlers,
        Map<String, BooleanSupplier> enablementPredicates
    ) {
        Objects.requireNonNull(container, "container must not be null");
        Objects.requireNonNull(handlers, "handlers must not be null");
        Map<String, BooleanSupplier> safePredicates = enablementPredicates == null ? Map.of() : enablementPredicates;
        ScopedBindingTarget target = new ScopedBindingTarget(
            container,
            new LinkedHashMap<>(handlers),
            new LinkedHashMap<>(safePredicates)
        );
        boundComponents.removeIf(existing -> existing.container() == container);
        boundComponents.add(target);
        installScopedBindings(target);
    }

    /**
     * Returns whether at least one bound Swing component currently has an explicit handler registered
     * for {@code commandId} ({@code DEFECT-W3-004}).
     */
    public synchronized boolean hasBoundHandler(String commandId) {
        if (commandId == null || commandId.isBlank()) {
            return false;
        }
        for (ScopedBindingTarget target : boundComponents) {
            if (target.handlers().containsKey(commandId)) {
                return true;
            }
        }
        return false;
    }

    /**
     * Invokes the bound {@link Action} for {@code commandId} across registered scoped targets
     * (preferring the most specific panel-scoped binding first), respecting enablement and modal
     * guards ({@code DEFECT-W3-004}).
     */
    public synchronized boolean triggerBoundCommand(String commandId) {
        if (commandId == null || commandId.isBlank()) {
            return false;
        }
        for (int i = boundComponents.size() - 1; i >= 0; i--) {
            ScopedBindingTarget target = boundComponents.get(i);
            if (!target.handlers().containsKey(commandId)) {
                continue;
            }
            BooleanSupplier enabled = target.enablementPredicates().getOrDefault(commandId, () -> true);
            if (!enabled.getAsBoolean()) {
                continue;
            }
            javax.swing.Action action = target.container().getActionMap().get(commandId);
            if (action != null) {
                action.actionPerformed(new ActionEvent(
                    target.container(), ActionEvent.ACTION_PERFORMED, commandId
                ));
                return true;
            }
        }
        return false;
    }

    /**
     * Re-applies scoped InputMap/ActionMap bindings cleanly after a Swing Look-and-Feel change (AT09-KEY-002-C).
     */
    public synchronized void refreshAfterLookAndFeelChange() {
        advanceGeneration();
        rebindAllScopedComponents();
    }

    /**
     * Validates and activates a topmost modal surface context, recording held physical keys so
     * opening or pre-held keys cannot immediately trigger an action in the new modal (KEY-001).
     */
    public synchronized long pushModalContext(
        String contextId,
        String locale,
        List<ModalActionSpec> actions
    ) {
        Objects.requireNonNull(contextId, "contextId must not be null");
        Objects.requireNonNull(locale, "locale must not be null");
        Objects.requireNonNull(actions, "actions must not be null");
        if (contextId.isBlank() || actions.isEmpty()) {
            throw new InvalidModalActionSetException("Modal context requires non-blank contextId and actions.");
        }

        validateCompleteActionSet(contextId, locale, actions);
        long generation = advanceGeneration();
        Set<Integer> heldAtOpen = new HashSet<>(currentlyHeldKeyCodes);
        modalStack.push(new ActiveModalContext(
            contextId,
            locale,
            generation,
            List.copyOf(actions),
            heldAtOpen
        ));
        return generation;
    }

    public synchronized void popModalContext(String contextId) {
        if (!modalStack.isEmpty() && modalStack.peek().contextId().equals(contextId)) {
            modalStack.pop();
            advanceGeneration();
            return;
        }
        modalStack.removeIf(ctx -> ctx.contextId().equals(contextId));
        advanceGeneration();
    }

    public synchronized Optional<String> activeModalContextId() {
        return modalStack.isEmpty() ? Optional.empty() : Optional.of(modalStack.peek().contextId());
    }

    public synchronized long activeModalGeneration() {
        return modalStack.isEmpty() ? contextGeneration.get() : modalStack.peek().generation();
    }

    public synchronized List<ModalActionSpec> activeModalActions() {
        return modalStack.isEmpty() ? List.of() : modalStack.peek().actions();
    }

    public synchronized void markMutationCompleted(String commandId) {
        if (Objects.equals(this.inFlightMutationCommandId, commandId)) {
            this.inFlightMutationCommandId = null;
        }
    }

    public synchronized Optional<String> inFlightMutationCommandId() {
        return Optional.ofNullable(inFlightMutationCommandId);
    }

    /**
     * Formats visible hint suffix for a modal action button reflecting current mode and scanner state.
     */
    public synchronized String formatActionHint(ModalActionSpec spec) {
        Objects.requireNonNull(spec, "spec must not be null");
        if (isCharacterShortcutDispatchEffective()) {
            return "[" + spec.pairDisplay() + "]";
        }
        if (preferenceState.mode() == ShortcutMode.MODIFIER) {
            KeyStroke effectiveChord = resolveEffectiveModifierChord(spec);
            if (effectiveChord != null) {
                return "[" + effectiveChord + "]";
            }
        }
        return "[Tab/Enter]";
    }

    /**
     * Processes a Swing KeyEvent against the topmost modal context with full KEY-001 / KEY-002 guards.
     *
     * @return true if the event matched the topmost modal (dispatched or reserved by disabled action)
     */
    public synchronized boolean processModalKeyEvent(
        KeyEvent event,
        Component focusOwner,
        boolean imeCompositionActive,
        long eventGeneration
    ) {
        Objects.requireNonNull(event, "event must not be null");
        int keyCode = event.getKeyCode();

        if (event.getID() == KeyEvent.KEY_RELEASED) {
            currentlyHeldKeyCodes.remove(keyCode);
            for (ActiveModalContext ctx : modalStack) {
                ctx.heldAtOpenKeyCodes().remove(keyCode);
            }
            return false;
        }

        if (event.getID() != KeyEvent.KEY_PRESSED) {
            return false;
        }

        boolean alreadyHeld = !currentlyHeldKeyCodes.add(keyCode);
        if (modalStack.isEmpty()) {
            return false;
        }

        ActiveModalContext top = modalStack.peek();
        if (eventGeneration != top.generation() || eventGeneration != contextGeneration.get()) {
            return false;
        }
        if (imeCompositionActive || isInputConsumingComponent(focusOwner)) {
            return false;
        }
        if (event.isAltGraphDown()) {
            return false;
        }
        if (alreadyHeld || top.heldAtOpenKeyCodes().contains(keyCode)) {
            return true;
        }

        if (preferenceState.mode() == ShortcutMode.MODIFIER) {
            KeyStroke incoming = KeyStroke.getKeyStrokeForEvent(event);
            for (ModalActionSpec spec : top.actions()) {
                KeyStroke targetChord = resolveEffectiveModifierChord(spec);
                if (targetChord != null && targetChord.equals(incoming)) {
                    executeEligibleModalAction(spec);
                    event.consume();
                    return true;
                }
            }
            return false;
        }

        if (!isCharacterShortcutDispatchEffective()) {
            return false;
        }

        int disallowedModifiers = InputEvent.CTRL_DOWN_MASK | InputEvent.ALT_DOWN_MASK | InputEvent.META_DOWN_MASK;
        if ((event.getModifiersEx() & disallowedModifiers) != 0) {
            return false;
        }

        char ch = event.getKeyChar();
        if (ch == KeyEvent.CHAR_UNDEFINED) {
            return false;
        }

        List<ModalActionSpec> matches = new ArrayList<>();
        for (ModalActionSpec spec : top.actions()) {
            if (spec.matchesCharacter(ch)) {
                matches.add(spec);
            }
        }
        if (matches.size() > 1) {
            // Runtime ambiguity safeguard: fail closed and never pick an arbitrary action.
            event.consume();
            return true;
        }
        if (matches.size() == 1) {
            ModalActionSpec matched = matches.get(0);
            executeEligibleModalAction(matched);
            event.consume();
            return true;
        }
        // Topmost modal consumes unmapped character fall-through so background screens never fire.
        return Character.isLetterOrDigit(ch);
    }

    public static boolean isInputConsumingComponent(Component focusOwner) {
        if (focusOwner == null) {
            return false;
        }
        if (focusOwner instanceof JTextComponent) {
            return true;
        }
        if (focusOwner instanceof JTable table && table.isEditing()) {
            return true;
        }
        if (focusOwner instanceof JComboBox<?> combo && combo.isEditable()) {
            return true;
        }
        if (focusOwner instanceof JComponent jc
            && Boolean.TRUE.equals(jc.getClientProperty(DESIGNATED_CAPTURE_CLIENT_PROP))) {
            return true;
        }
        Component parent = focusOwner.getParent();
        if (parent instanceof JComboBox<?> parentCombo && parentCombo.isEditable()) {
            return true;
        }
        return parent instanceof JTable parentTable && parentTable.isEditing();
    }

    private void executeEligibleModalAction(ModalActionSpec spec) {
        if (!spec.enabledPredicate().getAsBoolean()) {
            // Disabled action reserves its pair; never falls through to another command.
            return;
        }
        DesktopCommandDefinition def = definitions.get(spec.commandId());
        boolean isMutation = def != null && def.financialMutation();
        if (isMutation) {
            if (inFlightMutationCommandId != null) {
                return;
            }
            inFlightMutationCommandId = spec.commandId();
        }
        spec.actionHandler().run();
    }

    private KeyStroke resolveEffectiveModifierChord(ModalActionSpec spec) {
        String key = KeyboardPreferenceState.overrideKey(spec.contextId(), spec.commandId());
        KeyStroke override = preferenceState.modifierOverrides().get(key);
        if (override != null) {
            return override;
        }
        if (spec.qualifiedModifierChord() != null) {
            return spec.qualifiedModifierChord();
        }
        String profileId = preferenceState.qualifiedProfileId();
        if (profileId != null && admittedProfiles.containsKey(profileId)) {
            return admittedProfiles.get(profileId).qualifiedModifierCandidates().get(spec.commandId());
        }
        return null;
    }

    private static void validateCompleteActionSet(
        String contextId,
        String locale,
        List<ModalActionSpec> actions
    ) {
        Set<Character> usedChars = new HashSet<>();
        Set<String> seenCommandIds = new HashSet<>();
        for (ModalActionSpec spec : actions) {
            if (!contextId.equals(spec.contextId()) || !locale.equals(spec.locale())) {
                throw new InvalidModalActionSetException(
                    "Action '" + spec.commandId() + "' context/locale mismatch for modal '" + contextId + "'."
                );
            }
            if (!seenCommandIds.add(spec.commandId())) {
                throw new InvalidModalActionSetException(
                    "Duplicate commandId '" + spec.commandId() + "' in modal '" + contextId + "'."
                );
            }
            if (!usedChars.add(spec.lowerLetter()) || !usedChars.add(spec.upperLetter())) {
                throw new InvalidModalActionSetException(
                    "Colliding action-letter pair '" + spec.pairDisplay() + "' in modal '" + contextId + "'."
                );
            }
        }
    }

    private void rebindAllScopedComponents() {
        for (ScopedBindingTarget target : boundComponents) {
            installScopedBindings(target);
        }
    }

    private void installScopedBindings(ScopedBindingTarget target) {
        JComponent container = target.container();
        InputMap ancestorMap = container.getInputMap(JComponent.WHEN_ANCESTOR_OF_FOCUSED_COMPONENT);
        ActionMap actionMap = container.getActionMap();
        ancestorMap.clear();
        actionMap.clear();

        Set<KeyStroke> boundChords = new HashSet<>();
        for (Map.Entry<String, Runnable> entry : target.handlers().entrySet()) {
            String commandId = entry.getKey();
            DesktopCommandDefinition def = definitions.get(commandId);
            if (def == null) {
                throw new IllegalArgumentException("Unregistered semantic commandId: " + commandId);
            }
            BooleanSupplier enabledSupplier = target.enablementPredicates()
                .getOrDefault(commandId, () -> true);

            KeyStroke chord = selectScopedChord(def);
            if (chord != null && boundChords.add(chord)) {
                ancestorMap.put(chord, commandId);
            }
            actionMap.put(commandId, new ScopedCommandAction(commandId, def.financialMutation(), enabledSupplier, entry.getValue()));
        }
        for (Map.Entry<String, Runnable> entry : target.handlers().entrySet()) {
            String commandId = entry.getKey();
            DesktopCommandDefinition def = definitions.get(commandId);
            KeyStroke altChord = def != null ? def.qualifiedAlternativeBinding() : null;
            if (altChord != null && boundChords.add(altChord)) {
                ancestorMap.put(altChord, commandId);
            }
        }
    }

    private KeyStroke selectScopedChord(DesktopCommandDefinition def) {
        KeyStroke primary = def.primaryBinding();
        if (primary != null) {
            int mods = primary.getModifiers();
            int code = primary.getKeyCode();
            boolean hasModifier = (mods & (InputEvent.CTRL_DOWN_MASK | InputEvent.ALT_DOWN_MASK | InputEvent.META_DOWN_MASK)) != 0;
            boolean specialKey = (code >= KeyEvent.VK_F1 && code <= KeyEvent.VK_F12)
                || code == KeyEvent.VK_ESCAPE
                || code == KeyEvent.VK_PAGE_UP
                || code == KeyEvent.VK_PAGE_DOWN
                || code == KeyEvent.VK_SPACE
                || (code == KeyEvent.VK_ENTER && (mods & InputEvent.SHIFT_DOWN_MASK) != 0);
            if (hasModifier || specialKey) {
                return primary;
            }
        }
        return def.qualifiedAlternativeBinding();
    }

    private long advanceGeneration() {
        return contextGeneration.incrementAndGet();
    }

    /**
     * Resolves the platform-native command accelerator modifier via {@link Toolkit#getMenuShortcutKeyMaskEx()}
     * when running with a toolkit, or deterministic OS convention in headless mode ([SW-S05], GAP-W1-SWG-015).
     */
    public static int resolvePlatformMenuShortcutMask() {
        if (!GraphicsEnvironment.isHeadless()) {
            try {
                return Toolkit.getDefaultToolkit().getMenuShortcutKeyMaskEx();
            } catch (Exception ignored) {
                // Fall back to OS-derived convention below.
            }
        }
        String os = System.getProperty("os.name", "").toLowerCase(Locale.ROOT);
        return (os.contains("mac") || os.contains("darwin"))
            ? InputEvent.META_DOWN_MASK
            : InputEvent.CTRL_DOWN_MASK;
    }

    /**
     * Detects any primary or alternative chord collisions across a scoped set of command IDs.
     */
    public synchronized Map<KeyStroke, List<String>> findChordCollisionsInScope(Collection<String> commandIds) {
        Map<KeyStroke, List<String>> owners = new LinkedHashMap<>();
        if (commandIds == null) {
            return Map.of();
        }
        for (String commandId : commandIds) {
            DesktopCommandDefinition def = definitions.get(commandId);
            if (def == null) {
                continue;
            }
            KeyStroke primary = selectScopedChord(def);
            if (primary != null) {
                owners.computeIfAbsent(primary, k -> new ArrayList<>()).add(commandId);
            }
            KeyStroke alt = def.qualifiedAlternativeBinding();
            if (alt != null && !alt.equals(primary)) {
                owners.computeIfAbsent(alt, k -> new ArrayList<>()).add(commandId);
            }
        }
        Map<KeyStroke, List<String>> collisions = new LinkedHashMap<>();
        for (Map.Entry<KeyStroke, List<String>> entry : owners.entrySet()) {
            if (entry.getValue().size() > 1) {
                collisions.put(entry.getKey(), List.copyOf(entry.getValue()));
            }
        }
        return collisions;
    }

    private void registerDefaultDefinitions() {
        int platformMask = resolvePlatformMenuShortcutMask();
        boolean macMask = (platformMask & InputEvent.META_DOWN_MASK) != 0;

        registerCommand(new DesktopCommandDefinition(
            "company.open", "Open company", "company.read", StateTokenRole.ACTION_PRIMARY,
            "mc.icon.company", false, KeyStroke.getKeyStroke(KeyEvent.VK_F3, 0),
            KeyStroke.getKeyStroke("ctrl alt O"), "Company > Open Company", List.of("macOS Mission Control F3")
        ));
        registerCommand(new DesktopCommandDefinition(
            "company.features", "Company features", "company.manage", StateTokenRole.ACTION_SECONDARY,
            null, false, KeyStroke.getKeyStroke(KeyEvent.VK_F11, 0),
            KeyStroke.getKeyStroke("ctrl shift F11"), "Company > Features", List.of("macOS Show Desktop F11")
        ));
        registerCommand(new DesktopCommandDefinition(
            "ledger.select", "Select", "master.read", StateTokenRole.ACTION_PRIMARY,
            "mc.icon.ledger", false, KeyStroke.getKeyStroke("alt shift L"),
            null, "Masters > Select Ledger", List.of()
        ));
        registerCommand(new DesktopCommandDefinition(
            "ledger.create", "Create ledger", "master.create", StateTokenRole.ACTION_SECONDARY,
            "mc.icon.ledger", false, KeyStroke.getKeyStroke("alt C"),
            KeyStroke.getKeyStroke("ctrl shift N"), "Masters > Create Ledger", List.of()
        ));
        registerCommand(new DesktopCommandDefinition(
            "ledger.save", "Save", "master.create", StateTokenRole.ACTION_PRIMARY,
            "mc.icon.save-document", true, KeyStroke.getKeyStroke("ctrl alt S"),
            null, "Masters > Save Ledger", List.of()
        ));
        registerCommand(new DesktopCommandDefinition(
            "journal.saveDraft", "Save draft", "voucher.create", StateTokenRole.ACTION_PRIMARY,
            "mc.icon.save-document", true, KeyStroke.getKeyStroke("ctrl S"),
            KeyStroke.getKeyStroke("ctrl shift S"), "Voucher > Save Draft", List.of()
        ));
        registerCommand(new DesktopCommandDefinition(
            "journal.approve", "Approve", "voucher.approve", StateTokenRole.ACTION_PRIMARY,
            "mc.icon.approve-shield", true, KeyStroke.getKeyStroke("alt shift A"),
            null, "Voucher > Approve", List.of()
        ));
        registerCommand(new DesktopCommandDefinition(
            "journal.post", "Post", "voucher.post", StateTokenRole.ACTION_PRIMARY,
            "mc.icon.post-ledger", true, KeyStroke.getKeyStroke("ctrl alt P"),
            null, "Voucher > Post", List.of()
        ));
        registerCommand(new DesktopCommandDefinition(
            "context.date", "Change date", "company.read", StateTokenRole.ACTION_SECONDARY,
            "mc.icon.calendar", false, KeyStroke.getKeyStroke(KeyEvent.VK_F2, 0),
            KeyStroke.getKeyStroke("ctrl alt 2"), "Context > Change Date", List.of()
        ));
        registerCommand(new DesktopCommandDefinition(
            "context.applyDate", "Apply", "company.read", StateTokenRole.ACTION_PRIMARY,
            "mc.icon.calendar", false, KeyStroke.getKeyStroke("alt shift ENTER"),
            null, "Context > Apply Date", List.of()
        ));
        registerCommand(new DesktopCommandDefinition(
            "report.open", "Ledger report", "report.read", StateTokenRole.ACTION_SECONDARY,
            "mc.icon.ledger", false, KeyStroke.getKeyStroke("alt shift G"),
            null, "Reports > Open Report", List.of()
        ));
        registerCommand(new DesktopCommandDefinition(
            "report.back", "Return to report", "report.read", StateTokenRole.ACTION_SECONDARY,
            "mc.icon.back", false, KeyStroke.getKeyStroke("alt LEFT"),
            null, "Reports > Return", List.of()
        ));
        registerCommand(new DesktopCommandDefinition(
            "report.refresh", "Refresh report", "report.read", StateTokenRole.ACTION_SECONDARY,
            "mc.icon.refresh", false, KeyStroke.getKeyStroke("alt shift R"),
            null, "Reports > Refresh", List.of()
        ));
        registerCommand(new DesktopCommandDefinition(
            "report.applyFilters", "Apply", "report.read", StateTokenRole.ACTION_PRIMARY,
            "mc.icon.filter", false, KeyStroke.getKeyStroke("ctrl shift F"),
            null, "Reports > Apply Filters", List.of()
        ));
        registerCommand(new DesktopCommandDefinition(
            "report.clearFilters", "Clear", "report.read", StateTokenRole.ACTION_SECONDARY,
            "mc.icon.clear-filter", false, KeyStroke.getKeyStroke("ctrl alt L"),
            null, "Reports > Clear Filters", List.of()
        ));
        registerCommand(new DesktopCommandDefinition(
            "report.output", "Report output", "export", StateTokenRole.ACTION_SECONDARY,
            "mc.icon.print", false, KeyStroke.getKeyStroke(KeyEvent.VK_P, platformMask),
            macMask ? KeyStroke.getKeyStroke(KeyEvent.VK_P, InputEvent.CTRL_DOWN_MASK) : null,
            "Reports > Print / Export", List.of()
        ));
        registerCommand(new DesktopCommandDefinition(
            "report.print", "Print", "export", StateTokenRole.ACTION_SECONDARY,
            "mc.icon.print", false, KeyStroke.getKeyStroke("ctrl shift P"),
            null, "Reports > Print", List.of()
        ));
        registerCommand(new DesktopCommandDefinition(
            "report.export", "Export PDF", "export", StateTokenRole.ACTION_SECONDARY,
            "mc.icon.export", false, KeyStroke.getKeyStroke("ctrl E"),
            KeyStroke.getKeyStroke("ctrl alt E"), "Reports > Export PDF", List.of()
        ));
        registerCommand(new DesktopCommandDefinition(
            "editor.close", "Close", "authenticated", StateTokenRole.ACTION_SECONDARY,
            "mc.icon.close", false, KeyStroke.getKeyStroke(KeyEvent.VK_ESCAPE, 0),
            KeyStroke.getKeyStroke("ctrl shift C"), "View > Close", List.of()
        ));
        registerCommand(new DesktopCommandDefinition(
            "editor.discard", "Discard", "authenticated", StateTokenRole.ACTION_DANGER,
            "mc.icon.discard-draft", false, KeyStroke.getKeyStroke("ctrl shift D"),
            null, "Voucher > Discard Unsaved Edits", List.of()
        ));
        registerCommand(new DesktopCommandDefinition(
            "editor.stay", "Stay", "authenticated", StateTokenRole.ACTION_SECONDARY,
            null, false, KeyStroke.getKeyStroke("ctrl shift T"),
            null, "Voucher > Stay in Editor", List.of()
        ));
        registerCommand(new DesktopCommandDefinition(
            "request.check", "Check status", "authenticated", StateTokenRole.ACTION_SECONDARY,
            "mc.icon.refresh", false, KeyStroke.getKeyStroke("ctrl shift K"),
            null, "Recovery > Check Status", List.of()
        ));
        registerCommand(new DesktopCommandDefinition(
            "request.retryOriginal", "Retry original", "authenticated", StateTokenRole.ACTION_SECONDARY,
            "mc.icon.refresh", true, KeyStroke.getKeyStroke("ctrl alt R"),
            null, "Recovery > Retry Original", List.of()
        ));
        registerCommand(new DesktopCommandDefinition(
            "request.details", "Details", "authenticated", StateTokenRole.ACTION_SECONDARY,
            "mc.icon.details", false, KeyStroke.getKeyStroke("ctrl shift I"),
            null, "Recovery > Diagnostic Details", List.of()
        ));
        registerCommand(new DesktopCommandDefinition(
            "keyboard.open", "Keyboard settings", "public", StateTokenRole.ACTION_SECONDARY,
            "mc.icon.keyboard", false, KeyStroke.getKeyStroke(KeyEvent.VK_COMMA, platformMask),
            macMask ? KeyStroke.getKeyStroke(KeyEvent.VK_COMMA, InputEvent.CTRL_DOWN_MASK) : null,
            "Preferences > Keyboard Settings", List.of()
        ));
        registerCommand(new DesktopCommandDefinition(
            "keyboard.apply", "Apply", "public", StateTokenRole.ACTION_PRIMARY,
            null, false, KeyStroke.getKeyStroke("alt shift V"),
            null, "Preferences > Apply Keyboard Settings", List.of()
        ));
        registerCommand(new DesktopCommandDefinition(
            "keyboard.defaults", "Reset defaults", "public", StateTokenRole.ACTION_SECONDARY,
            null, false, KeyStroke.getKeyStroke("alt shift X"),
            null, "Preferences > Reset Keyboard Defaults", List.of()
        ));
        registerCommand(new DesktopCommandDefinition(
            "device.captureScale", "Capture scale weight", "voucher.create", StateTokenRole.ACTION_SECONDARY,
            "mc.icon.refresh", false, KeyStroke.getKeyStroke("ctrl shift W"),
            KeyStroke.getKeyStroke("alt shift W"), "Devices > Capture Scale Reading", List.of()
        ));
        registerCommand(new DesktopCommandDefinition(
            "device.reconcilePrint", "Reconcile print status", "export", StateTokenRole.ACTION_SECONDARY,
            "mc.icon.unknown", false, KeyStroke.getKeyStroke("ctrl shift Q"),
            KeyStroke.getKeyStroke("alt shift Q"), "Devices > Reconcile Uncertain Output", List.of()
        ));
        registerCommand(new DesktopCommandDefinition(
            "device.reprintDuplicate", "Audited duplicate reprint", "export", StateTokenRole.ACTION_PRIMARY,
            "mc.icon.print", false, KeyStroke.getKeyStroke("ctrl shift M"),
            KeyStroke.getKeyStroke("alt shift M"), "Devices > Reprint Duplicate Copy", List.of()
        ));
        registerFullShortcutParityDefinitions(platformMask, macMask);
    }

    private void registerFullShortcutParityDefinitions(int platformMask, boolean macMask) {
        registerCommand(new DesktopCommandDefinition(
            "help.open", "Contextual help", "public", StateTokenRole.ACTION_SECONDARY,
            "mc.icon.details", false, KeyStroke.getKeyStroke(KeyEvent.VK_F1, 0),
            KeyStroke.getKeyStroke("ctrl shift F1"), "Help > Contextual Help", List.of()
        ));
        registerCommand(new DesktopCommandDefinition(
            "report.toggleDetailed", "Detailed / Condensed", "report.read", StateTokenRole.ACTION_SECONDARY,
            null, false, KeyStroke.getKeyStroke(KeyEvent.VK_F1, InputEvent.ALT_DOWN_MASK),
            KeyStroke.getKeyStroke("shift F1"), "Reports > Toggle Detailed", List.of()
        ));
        registerCommand(new DesktopCommandDefinition(
            "context.period", "Change period", "company.read", StateTokenRole.ACTION_SECONDARY,
            "mc.icon.calendar", false, KeyStroke.getKeyStroke(KeyEvent.VK_F2, InputEvent.ALT_DOWN_MASK),
            KeyStroke.getKeyStroke("ctrl shift F2"), "Context > Change Period", List.of()
        ));
        registerCommand(new DesktopCommandDefinition(
            "company.select", "Select company", "company.read", StateTokenRole.ACTION_SECONDARY,
            "mc.icon.company", false, KeyStroke.getKeyStroke(KeyEvent.VK_F3, InputEvent.ALT_DOWN_MASK),
            KeyStroke.getKeyStroke("ctrl shift F3"), "Company > Select Company", List.of()
        ));
        registerCommand(new DesktopCommandDefinition(
            "company.shut", "Shut company", "company.read", StateTokenRole.ACTION_SECONDARY,
            "mc.icon.close", false, KeyStroke.getKeyStroke(KeyEvent.VK_F3, InputEvent.CTRL_DOWN_MASK),
            KeyStroke.getKeyStroke("ctrl alt F3"), "Company > Shut Company", List.of()
        ));
        registerCommand(new DesktopCommandDefinition(
            "company.configure", "Configure", "authenticated", StateTokenRole.ACTION_SECONDARY,
            null, false, KeyStroke.getKeyStroke(KeyEvent.VK_F12, 0),
            KeyStroke.getKeyStroke("ctrl shift F12"), "Company > Configure", List.of()
        ));
        registerCommand(new DesktopCommandDefinition(
            "nav.goTo", "Go To overlay", "authenticated", StateTokenRole.ACTION_SECONDARY,
            "mc.icon.search", false, KeyStroke.getKeyStroke("alt G"),
            KeyStroke.getKeyStroke("ctrl shift G"), "Navigation > Go To", List.of()
        ));
        registerCommand(new DesktopCommandDefinition(
            "nav.switchTo", "Switch To", "authenticated", StateTokenRole.ACTION_SECONDARY,
            "mc.icon.search", false, KeyStroke.getKeyStroke("ctrl G"),
            KeyStroke.getKeyStroke("ctrl alt G"), "Navigation > Switch To", List.of()
        ));
        registerCommand(new DesktopCommandDefinition(
            "commands.menu", "Commands palette", "public", StateTokenRole.ACTION_SECONDARY,
            "mc.icon.search", false, KeyStroke.getKeyStroke(KeyEvent.VK_K, platformMask),
            macMask ? KeyStroke.getKeyStroke(KeyEvent.VK_K, InputEvent.CTRL_DOWN_MASK) : null,
            "Navigation > Commands Palette", List.of()
        ));
        registerCommand(new DesktopCommandDefinition(
            "shell.calculator", "Commercial calculator", "authenticated", StateTokenRole.ACTION_SECONDARY,
            null, false, KeyStroke.getKeyStroke("ctrl N"),
            KeyStroke.getKeyStroke("ctrl alt N"), "Utilities > Calculator",
            List.of("Alt+N contextual alias outside comparative reports (Doc 59 §1.3)")
        ));
        registerCommand(new DesktopCommandDefinition(
            "menu.company", "Company menu", "authenticated", StateTokenRole.ACTION_SECONDARY,
            "mc.icon.company", false, KeyStroke.getKeyStroke("alt K"),
            KeyStroke.getKeyStroke("alt shift K"), "Top Bar > Company", List.of()
        ));
        registerCommand(new DesktopCommandDefinition(
            "menu.data", "Data menu", "authenticated", StateTokenRole.ACTION_SECONDARY,
            null, false, KeyStroke.getKeyStroke("alt Y"),
            KeyStroke.getKeyStroke("ctrl shift Y"), "Top Bar > Data", List.of()
        ));
        registerCommand(new DesktopCommandDefinition(
            "menu.exchange", "Exchange menu", "authenticated", StateTokenRole.ACTION_SECONDARY,
            null, false, KeyStroke.getKeyStroke("alt Z"),
            KeyStroke.getKeyStroke("ctrl shift Z"), "Top Bar > Exchange", List.of()
        ));
        registerCommand(new DesktopCommandDefinition(
            "menu.import", "Import menu", "import.read", StateTokenRole.ACTION_SECONDARY,
            "mc.icon.import", false, KeyStroke.getKeyStroke("alt O"),
            KeyStroke.getKeyStroke("ctrl shift O"), "Top Bar > Import", List.of()
        ));
        registerCommand(new DesktopCommandDefinition(
            "menu.export", "Export menu", "export", StateTokenRole.ACTION_SECONDARY,
            "mc.icon.export", false, KeyStroke.getKeyStroke("alt E"),
            KeyStroke.getKeyStroke("ctrl shift E"), "Top Bar > Export", List.of()
        ));
        registerCommand(new DesktopCommandDefinition(
            "menu.share", "Share menu", "export", StateTokenRole.ACTION_SECONDARY,
            null, false, KeyStroke.getKeyStroke("alt M"),
            KeyStroke.getKeyStroke("alt shift N"), "Top Bar > Share", List.of()
        ));
        registerCommand(new DesktopCommandDefinition(
            "menu.print", "Print menu", "export", StateTokenRole.ACTION_SECONDARY,
            "mc.icon.print", false, KeyStroke.getKeyStroke("alt P"),
            KeyStroke.getKeyStroke("alt shift P"), "Top Bar > Print", List.of()
        ));
        registerCommand(new DesktopCommandDefinition(
            "voucher.contra", "Contra voucher", "voucher.create", StateTokenRole.ACTION_SECONDARY,
            null, false, KeyStroke.getKeyStroke(KeyEvent.VK_F4, 0),
            KeyStroke.getKeyStroke("ctrl shift F4"), "Vouchers > Contra", List.of("Alt+F4 reserved by Windows")
        ));
        registerCommand(new DesktopCommandDefinition(
            "voucher.payment", "Payment voucher", "voucher.create", StateTokenRole.ACTION_SECONDARY,
            null, false, KeyStroke.getKeyStroke(KeyEvent.VK_F5, 0),
            KeyStroke.getKeyStroke("ctrl shift F5"), "Vouchers > Payment", List.of()
        ));
        registerCommand(new DesktopCommandDefinition(
            "voucher.receipt", "Receipt voucher", "voucher.create", StateTokenRole.ACTION_SECONDARY,
            null, false, KeyStroke.getKeyStroke(KeyEvent.VK_F6, 0),
            KeyStroke.getKeyStroke("ctrl shift F6"), "Vouchers > Receipt", List.of()
        ));
        registerCommand(new DesktopCommandDefinition(
            "voucher.journal", "Journal voucher", "voucher.create", StateTokenRole.ACTION_SECONDARY,
            null, false, KeyStroke.getKeyStroke(KeyEvent.VK_F7, 0),
            KeyStroke.getKeyStroke("ctrl shift F7"), "Vouchers > Journal", List.of()
        ));
        registerCommand(new DesktopCommandDefinition(
            "voucher.sales", "Sales voucher", "voucher.create", StateTokenRole.ACTION_SECONDARY,
            null, false, KeyStroke.getKeyStroke(KeyEvent.VK_F8, 0),
            KeyStroke.getKeyStroke("ctrl shift F8"), "Vouchers > Sales", List.of()
        ));
        registerCommand(new DesktopCommandDefinition(
            "voucher.purchase", "Purchase voucher", "voucher.create", StateTokenRole.ACTION_SECONDARY,
            null, false, KeyStroke.getKeyStroke(KeyEvent.VK_F9, 0),
            KeyStroke.getKeyStroke("ctrl shift F9"), "Vouchers > Purchase", List.of()
        ));
        registerCommand(new DesktopCommandDefinition(
            "voucher.other", "Other vouchers", "voucher.create", StateTokenRole.ACTION_SECONDARY,
            null, false, KeyStroke.getKeyStroke(KeyEvent.VK_F10, 0),
            KeyStroke.getKeyStroke("ctrl shift F10"), "Vouchers > Other Vouchers", List.of()
        ));
        registerCommand(new DesktopCommandDefinition(
            "voucher.debitNote", "Debit note", "voucher.create", StateTokenRole.ACTION_SECONDARY,
            null, false, KeyStroke.getKeyStroke(KeyEvent.VK_F5, InputEvent.ALT_DOWN_MASK),
            KeyStroke.getKeyStroke("ctrl alt F5"), "Vouchers > Debit Note", List.of()
        ));
        registerCommand(new DesktopCommandDefinition(
            "voucher.creditNote", "Credit note", "voucher.create", StateTokenRole.ACTION_SECONDARY,
            null, false, KeyStroke.getKeyStroke(KeyEvent.VK_F6, InputEvent.ALT_DOWN_MASK),
            KeyStroke.getKeyStroke("ctrl alt F6"), "Vouchers > Credit Note", List.of()
        ));
        registerCommand(new DesktopCommandDefinition(
            "voucher.stockJournal", "Stock / Manufacturing journal", "voucher.create", StateTokenRole.ACTION_SECONDARY,
            null, false, KeyStroke.getKeyStroke(KeyEvent.VK_F7, InputEvent.ALT_DOWN_MASK),
            KeyStroke.getKeyStroke("ctrl alt F7"), "Vouchers > Stock Journal", List.of()
        ));
        registerCommand(new DesktopCommandDefinition(
            "voucher.deliveryNote", "Delivery note", "voucher.create", StateTokenRole.ACTION_SECONDARY,
            null, false, KeyStroke.getKeyStroke(KeyEvent.VK_F8, InputEvent.ALT_DOWN_MASK),
            KeyStroke.getKeyStroke("ctrl alt F8"), "Vouchers > Delivery Note", List.of()
        ));
        registerCommand(new DesktopCommandDefinition(
            "voucher.receiptNote", "Receipt note", "voucher.create", StateTokenRole.ACTION_SECONDARY,
            null, false, KeyStroke.getKeyStroke(KeyEvent.VK_F9, InputEvent.ALT_DOWN_MASK),
            KeyStroke.getKeyStroke("ctrl alt F9"), "Vouchers > Receipt Note", List.of()
        ));
        registerCommand(new DesktopCommandDefinition(
            "voucher.rejectionsOut", "Rejections Out", "voucher.create", StateTokenRole.ACTION_SECONDARY,
            null, false, KeyStroke.getKeyStroke(KeyEvent.VK_F5, InputEvent.CTRL_DOWN_MASK),
            KeyStroke.getKeyStroke("alt shift F5"), "Vouchers > Rejections Out", List.of()
        ));
        registerCommand(new DesktopCommandDefinition(
            "voucher.rejectionsIn", "Rejections In", "voucher.create", StateTokenRole.ACTION_SECONDARY,
            null, false, KeyStroke.getKeyStroke(KeyEvent.VK_F6, InputEvent.CTRL_DOWN_MASK),
            KeyStroke.getKeyStroke("alt shift F6"), "Vouchers > Rejections In", List.of()
        ));
        registerCommand(new DesktopCommandDefinition(
            "voucher.physicalStock", "Physical stock", "voucher.create", StateTokenRole.ACTION_SECONDARY,
            null, false, KeyStroke.getKeyStroke(KeyEvent.VK_F7, InputEvent.CTRL_DOWN_MASK),
            KeyStroke.getKeyStroke("alt shift F7"), "Vouchers > Physical Stock", List.of()
        ));
        registerCommand(new DesktopCommandDefinition(
            "voucher.salesOrder", "Sales order", "voucher.create", StateTokenRole.ACTION_SECONDARY,
            null, false, KeyStroke.getKeyStroke(KeyEvent.VK_F8, InputEvent.CTRL_DOWN_MASK),
            KeyStroke.getKeyStroke("alt shift F8"), "Vouchers > Sales Order", List.of()
        ));
        registerCommand(new DesktopCommandDefinition(
            "voucher.purchaseOrder", "Purchase order", "voucher.create", StateTokenRole.ACTION_SECONDARY,
            null, false, KeyStroke.getKeyStroke(KeyEvent.VK_F9, InputEvent.CTRL_DOWN_MASK),
            KeyStroke.getKeyStroke("alt shift F9"), "Vouchers > Purchase Order", List.of()
        ));
        registerCommand(new DesktopCommandDefinition(
            "voucher.changeMode", "Change voucher mode", "voucher.create", StateTokenRole.ACTION_SECONDARY,
            null, false, KeyStroke.getKeyStroke("ctrl H"),
            KeyStroke.getKeyStroke("alt H"), "Vouchers > Change Mode", List.of()
        ));
        registerCommand(new DesktopCommandDefinition(
            "voucher.toggleOptional", "Toggle Optional voucher", "voucher.create", StateTokenRole.ACTION_SECONDARY,
            null, false, KeyStroke.getKeyStroke("ctrl L"),
            KeyStroke.getKeyStroke("ctrl shift L"), "Vouchers > Optional", List.of()
        ));
        registerCommand(new DesktopCommandDefinition(
            "voucher.togglePostDated", "Toggle Post-Dated voucher", "voucher.create", StateTokenRole.ACTION_SECONDARY,
            null, false, KeyStroke.getKeyStroke("ctrl T"),
            KeyStroke.getKeyStroke("alt T"), "Vouchers > Post-Dated", List.of()
        ));
        registerCommand(new DesktopCommandDefinition(
            "voucher.moreDetails", "More details / Tax analysis", "voucher.read", StateTokenRole.ACTION_SECONDARY,
            "mc.icon.details", false, KeyStroke.getKeyStroke("ctrl I"),
            KeyStroke.getKeyStroke("ctrl alt I"), "Vouchers > More Details", List.of()
        ));
        registerCommand(new DesktopCommandDefinition(
            "voucher.inlineAlter", "Inline master alter", "master.create", StateTokenRole.ACTION_SECONDARY,
            "mc.icon.ledger", false, KeyStroke.getKeyStroke("ctrl ENTER"),
            KeyStroke.getKeyStroke("ctrl shift ENTER"), "Vouchers > Alter Master", List.of()
        ));
        registerCommand(new DesktopCommandDefinition(
            "voucher.repeatNarration", "Repeat narration", "voucher.create", StateTokenRole.ACTION_SECONDARY,
            null, false, KeyStroke.getKeyStroke("ctrl R"),
            KeyStroke.getKeyStroke("ctrl shift R"), "Vouchers > Repeat Narration",
            List.of("Alt+R contextual alias inside Voucher Entry (Doc 59 §1.3)")
        ));
        registerCommand(new DesktopCommandDefinition(
            "voucher.prev", "Previous voucher", "voucher.read", StateTokenRole.ACTION_SECONDARY,
            "mc.icon.back", false, KeyStroke.getKeyStroke(KeyEvent.VK_PAGE_UP, 0),
            KeyStroke.getKeyStroke("ctrl PAGE_UP"), "Vouchers > Previous Voucher", List.of()
        ));
        registerCommand(new DesktopCommandDefinition(
            "voucher.next", "Next voucher", "voucher.read", StateTokenRole.ACTION_SECONDARY,
            null, false, KeyStroke.getKeyStroke(KeyEvent.VK_PAGE_DOWN, 0),
            KeyStroke.getKeyStroke("ctrl PAGE_DOWN"), "Vouchers > Next Voucher", List.of()
        ));
        registerCommand(new DesktopCommandDefinition(
            "voucher.deleteLine", "Delete voucher line", "voucher.create", StateTokenRole.ACTION_DANGER,
            "mc.icon.delete", false, KeyStroke.getKeyStroke("ctrl D"),
            KeyStroke.getKeyStroke("alt shift D"), "Vouchers > Delete Line", List.of()
        ));
        registerCommand(new DesktopCommandDefinition(
            "voucher.accept", "Accept voucher", "voucher.create", StateTokenRole.ACTION_PRIMARY,
            "mc.icon.save-document", true, KeyStroke.getKeyStroke("ctrl A"),
            KeyStroke.getKeyStroke("ctrl shift A"), "Vouchers > Accept", List.of()
        ));
        registerCommand(new DesktopCommandDefinition(
            "app.quitOrBack", "Quit or step back", "public", StateTokenRole.ACTION_SECONDARY,
            "mc.icon.close", false, KeyStroke.getKeyStroke("ctrl Q"),
            null, "File > Exit", List.of("Cmd+Q reserved by macOS QuitHandler")
        ));
        registerCommand(new DesktopCommandDefinition(
            "daybook.duplicate", "Duplicate voucher", "voucher.create", StateTokenRole.ACTION_SECONDARY,
            null, false, KeyStroke.getKeyStroke("alt 2"),
            KeyStroke.getKeyStroke("ctrl shift 2"), "Day Book > Duplicate Voucher", List.of()
        ));
        registerCommand(new DesktopCommandDefinition(
            "daybook.insert", "Insert voucher", "voucher.create", StateTokenRole.ACTION_SECONDARY,
            null, false, KeyStroke.getKeyStroke("alt I"),
            KeyStroke.getKeyStroke("alt shift I"), "Day Book > Insert Voucher", List.of()
        ));
        registerCommand(new DesktopCommandDefinition(
            "daybook.cancel", "Cancel voucher", "voucher.post", StateTokenRole.ACTION_DANGER,
            "mc.icon.delete", true, KeyStroke.getKeyStroke("alt X"),
            KeyStroke.getKeyStroke("ctrl shift X"), "Day Book > Cancel Voucher", List.of()
        ));
        registerCommand(new DesktopCommandDefinition(
            "grid.selectRow", "Select / deselect row", "authenticated", StateTokenRole.ACTION_SECONDARY,
            null, false, KeyStroke.getKeyStroke(KeyEvent.VK_SPACE, 0),
            KeyStroke.getKeyStroke("alt SPACE"), "Grid > Toggle Row Selection", List.of()
        ));
        registerCommand(new DesktopCommandDefinition(
            "grid.selectAll", "Select all rows", "authenticated", StateTokenRole.ACTION_SECONDARY,
            null, false, KeyStroke.getKeyStroke(KeyEvent.VK_SPACE, InputEvent.CTRL_DOWN_MASK),
            KeyStroke.getKeyStroke("ctrl shift SPACE"), "Grid > Select All Rows", List.of()
        ));
        registerCommand(new DesktopCommandDefinition(
            "grid.removeLine", "Remove / hide line", "report.read", StateTokenRole.ACTION_SECONDARY,
            null, false, KeyStroke.getKeyStroke("alt R"),
            null, "Grid > Hide Selected Row", List.of()
        ));
        registerCommand(new DesktopCommandDefinition(
            "grid.restoreLine", "Restore last hidden line", "report.read", StateTokenRole.ACTION_SECONDARY,
            null, false, KeyStroke.getKeyStroke("alt U"),
            KeyStroke.getKeyStroke("alt shift U"), "Grid > Restore Last Hidden Row", List.of()
        ));
        registerCommand(new DesktopCommandDefinition(
            "voucher.unusedNumbers", "Unused voucher numbers", "voucher.read", StateTokenRole.ACTION_SECONDARY,
            null, false, KeyStroke.getKeyStroke("ctrl alt U"),
            null, "Vouchers > Unused Voucher Numbers", List.of()
        ));
        registerCommand(new DesktopCommandDefinition(
            "grid.restoreAllLines", "Restore all hidden lines", "report.read", StateTokenRole.ACTION_SECONDARY,
            null, false, KeyStroke.getKeyStroke("ctrl U"),
            KeyStroke.getKeyStroke("ctrl shift U"), "Grid > Restore All Hidden Rows", List.of()
        ));
        registerCommand(new DesktopCommandDefinition(
            "report.explodeRow", "Explode row details", "report.read", StateTokenRole.ACTION_SECONDARY,
            null, false, KeyStroke.getKeyStroke(KeyEvent.VK_ENTER, InputEvent.SHIFT_DOWN_MASK),
            KeyStroke.getKeyStroke("alt ENTER"), "Reports > Explode Row", List.of()
        ));
        registerCommand(new DesktopCommandDefinition(
            "report.addColumn", "New comparative column", "report.read", StateTokenRole.ACTION_SECONDARY,
            null, false, KeyStroke.getKeyStroke("alt C"),
            KeyStroke.getKeyStroke("ctrl alt C"), "Reports > New Column",
            List.of("Report-scoped Alt+C with Ctrl+Alt+C alias (KEY-INV-023)")
        ));
        registerCommand(new DesktopCommandDefinition(
            "report.alterColumn", "Alter comparative column", "report.read", StateTokenRole.ACTION_SECONDARY,
            null, false, KeyStroke.getKeyStroke("alt A"),
            null, "Reports > Alter Column",
            List.of("Report-scoped Alt+A (KEY-INV-024)")
        ));
        registerCommand(new DesktopCommandDefinition(
            "report.deleteColumn", "Delete comparative column", "report.read", StateTokenRole.ACTION_SECONDARY,
            null, false, KeyStroke.getKeyStroke("alt D"),
            null, "Reports > Delete Column",
            List.of("Report-scoped Alt+D when comparative columns exist (KEY-INV-026)")
        ));
        registerCommand(new DesktopCommandDefinition(
            "report.switchGroup", "Switch stock group / item / godown", "report.read", StateTokenRole.ACTION_SECONDARY,
            "mc.icon.filter", false, KeyStroke.getKeyStroke(KeyEvent.VK_F4, 0),
            null, "Reports > Switch Group / Item",
            List.of("Report-scoped F4 (KEY-INV-017)")
        ));
        registerCommand(new DesktopCommandDefinition(
            "report.toggleItemWise", "Toggle item-wise flat view", "report.read", StateTokenRole.ACTION_SECONDARY,
            null, false, KeyStroke.getKeyStroke(KeyEvent.VK_F5, 0),
            null, "Reports > Toggle Item-Wise",
            List.of("Report-scoped F5 (KEY-INV-018)")
        ));
        registerCommand(new DesktopCommandDefinition(
            "report.monthlySummary", "Stock item monthly summary / order ageing", "report.read", StateTokenRole.ACTION_SECONDARY,
            null, false, KeyStroke.getKeyStroke(KeyEvent.VK_F6, 0),
            null, "Reports > Monthly Summary",
            List.of("Report-scoped F6 (KEY-INV-019)")
        ));
        registerCommand(new DesktopCommandDefinition(
            "report.toggleProfit", "Show / hide gross profit (COGS / GP %)", "report.read", StateTokenRole.ACTION_SECONDARY,
            null, false, KeyStroke.getKeyStroke(KeyEvent.VK_F7, 0),
            null, "Reports > Toggle Gross Profit",
            List.of("Report-scoped F7 (KEY-INV-020)")
        ));
        registerCommand(new DesktopCommandDefinition(
            "order.toggleAllOrders", "Toggle all orders vs pending only", "report.read", StateTokenRole.ACTION_SECONDARY,
            null, false, KeyStroke.getKeyStroke(KeyEvent.VK_F8, 0),
            null, "Orders > All / Pending Orders",
            List.of("Order Outstandings F8 (KEY-INV-021)")
        ));
        registerCommand(new DesktopCommandDefinition(
            "order.preclose", "Pre-close highlighted order", "voucher.create", StateTokenRole.ACTION_DANGER,
            null, false, KeyStroke.getKeyStroke("alt W"),
            KeyStroke.getKeyStroke("ctrl alt W"), "Orders > Pre-Close Order",
            List.of("Alt+W in Order Outstandings and Open Order Picker (KEY-INV-030)")
        ));
        registerCommand(new DesktopCommandDefinition(
            "order.precloseConfirm", "Confirm order pre-close", "voucher.create", StateTokenRole.ACTION_DANGER,
            null, true, KeyStroke.getKeyStroke("ctrl alt shift W"),
            null, "Orders > Confirm Pre-Close",
            List.of("Modal confirmation action inside order.preclose")
        ));
        registerCommand(new DesktopCommandDefinition(
            "voucher.stockQuery", "360° Stock Query for active item", "report.read", StateTokenRole.ACTION_SECONDARY,
            "mc.icon.search", false, KeyStroke.getKeyStroke("alt S"),
            KeyStroke.getKeyStroke("alt shift S"), "Inventory > 360° Stock Query",
            List.of("Alt+S yields to SmartFind scope toggle while SmartFind modal is open (KEY-INV-014)")
        ));
        registerCommand(new DesktopCommandDefinition(
            "inventory.stockQuery", "360° Stock Query from inventory report", "report.read", StateTokenRole.ACTION_SECONDARY,
            "mc.icon.search", false, KeyStroke.getKeyStroke("alt S"),
            null, "Reports > 360° Stock Query",
            List.of("Report-scoped Alt+S (KEY-INV-014)")
        ));
        registerCommand(new DesktopCommandDefinition(
            "voucher.linkOpenOrder", "Link open order / pending tracking", "voucher.create", StateTokenRole.ACTION_SECONDARY,
            null, false, KeyStroke.getKeyStroke("alt shift O"),
            null, "Vouchers > Link Open Order / Tracking",
            List.of("Alt+Shift+O opens keyboard-navigable Open Order Picker (KEY-INV-012)")
        ));
        registerCommand(new DesktopCommandDefinition(
            "voucher.expandBomPreview", "Expand BOM manufacturing preview", "voucher.create", StateTokenRole.ACTION_SECONDARY,
            null, false, KeyStroke.getKeyStroke("alt B"),
            KeyStroke.getKeyStroke("ctrl alt B"), "Vouchers > Expand BOM Preview",
            List.of("Alt+B triggers live /vouchers/manufacturing-preview (KEY-INV-013)")
        ));
        registerCommand(new DesktopCommandDefinition(
            "inventory.physicalStockPreview", "Preview physical stock variance", "voucher.create", StateTokenRole.ACTION_SECONDARY,
            null, false, KeyStroke.getKeyStroke("ctrl alt V"),
            null, "Vouchers > Physical Stock Variance Preview",
            List.of("Ctrl+Alt+V triggers live /vouchers/physical-stock-preview")
        ));
        registerCommand(new DesktopCommandDefinition(
            "report.drillDown", "Drill down report row", "report.read", StateTokenRole.ACTION_SECONDARY,
            null, false, KeyStroke.getKeyStroke(KeyEvent.VK_ENTER, 0),
            null, "Reports > Drill Down",
            List.of("Table-scoped Enter drill-down (KEY-INV-032)")
        ));
        registerCommand(new DesktopCommandDefinition(
            "report.stepUp", "Step up report drill-down", "report.read", StateTokenRole.ACTION_SECONDARY,
            "mc.icon.back", false, KeyStroke.getKeyStroke(KeyEvent.VK_BACK_SPACE, 0),
            null, "Reports > Step Up",
            List.of("Table-scoped Backspace/Esc step-up (KEY-INV-032)")
        ));
        registerCommand(new DesktopCommandDefinition(
            "report.autoColumn", "Auto column", "report.read", StateTokenRole.ACTION_SECONDARY,
            null, false, KeyStroke.getKeyStroke("alt N"),
            null, "Reports > Auto Column", List.of()
        ));
        registerCommand(new DesktopCommandDefinition(
            "audit.editLog", "MCA Edit Log viewer", "report.read", StateTokenRole.ACTION_SECONDARY,
            "mc.icon.details", false, KeyStroke.getKeyStroke("alt Q"),
            KeyStroke.getKeyStroke("ctrl O"), "Audit > Edit Log Redline",
            List.of("Alt+Q and Ctrl+O (Related Reports > Edit Log, Doc 59 §3.2)")
        ));
        registerCommand(new DesktopCommandDefinition(
            "search.smartFind", "SmartFind global search", "authenticated", StateTokenRole.ACTION_SECONDARY,
            "mc.icon.search", false, KeyStroke.getKeyStroke("alt F"),
            KeyStroke.getKeyStroke("ctrl F"), "Navigation > SmartFind", List.of()
        ));
        registerCommand(new DesktopCommandDefinition(
            "voucher.autofill", "Autofill voucher lines", "voucher.create", StateTokenRole.ACTION_SECONDARY,
            null, false, KeyStroke.getKeyStroke("ctrl alt F"),
            KeyStroke.getKeyStroke("alt shift F"), "Vouchers > Autofill", List.of()
        ));
        registerCommand(new DesktopCommandDefinition(
            "daybook.add", "Add voucher from register", "voucher.create", StateTokenRole.ACTION_SECONDARY,
            null, false, KeyStroke.getKeyStroke("alt A"),
            KeyStroke.getKeyStroke("ctrl alt A"), "Day Book > Add Voucher", List.of()
        ));
        registerCommand(new DesktopCommandDefinition(
            "daybook.delete", "Delete draft voucher", "voucher.create", StateTokenRole.ACTION_DANGER,
            "mc.icon.delete", true, KeyStroke.getKeyStroke("alt D"),
            KeyStroke.getKeyStroke("ctrl alt D"), "Day Book > Delete Voucher", List.of()
        ));
        registerCommand(new DesktopCommandDefinition(
            "report.basisOfValues", "Basis of Values", "report.read", StateTokenRole.ACTION_SECONDARY,
            "mc.icon.filter", false, KeyStroke.getKeyStroke("ctrl B"),
            KeyStroke.getKeyStroke("ctrl shift B"), "Reports > Basis of Values", List.of()
        ));
        registerCommand(new DesktopCommandDefinition(
            "report.exceptions", "Exception Reports", "report.read", StateTokenRole.ACTION_SECONDARY,
            "mc.icon.warning", false, KeyStroke.getKeyStroke("ctrl J"),
            KeyStroke.getKeyStroke("ctrl shift J"), "Reports > Exceptions", List.of()
        ));
        registerCommand(new DesktopCommandDefinition(
            "banking.autoMatch", "Auto BRS Matching", "voucher.create", StateTokenRole.ACTION_SECONDARY,
            "mc.icon.refresh", true, KeyStroke.getKeyStroke("ctrl alt M"),
            null, "Banking > Auto BRS", List.of()
        ));
        registerCommand(new DesktopCommandDefinition(
            "daybook.filterType", "Filter Day Book by voucher type", "voucher.read", StateTokenRole.ACTION_SECONDARY,
            "mc.icon.filter", false, KeyStroke.getKeyStroke(KeyEvent.VK_F4, 0),
            null, "Day Book > Filter Voucher Type",
            List.of("Panel-scoped F4 in Day Book; F4 switches to Contra in Voucher Entry")
        ));
        registerCommand(new DesktopCommandDefinition(
            "approval.reject", "Reject voucher in Approval Queue", "voucher.approve", StateTokenRole.ACTION_DANGER,
            "mc.icon.close", true, KeyStroke.getKeyStroke("alt R"),
            null, "Approval Queue > Reject Voucher",
            List.of("Panel-scoped Alt+R in Approval Queue")
        ));
        registerCommand(new DesktopCommandDefinition(
            "approval.post", "Post approved voucher in Approval Queue", "voucher.post", StateTokenRole.ACTION_PRIMARY,
            "mc.icon.post-ledger", true, KeyStroke.getKeyStroke("alt P"),
            null, "Approval Queue > Post Voucher",
            List.of("Panel-scoped Alt+P in Approval Queue")
        ));
        registerCommand(new DesktopCommandDefinition(
            "report.cursorMove", "Move report cursor", "report.read", StateTokenRole.ACTION_SECONDARY,
            null, false, KeyStroke.getKeyStroke(KeyEvent.VK_DOWN, 0),
            null, "Reports > Move Cursor", List.of()
        ));
        registerCommand(new DesktopCommandDefinition(
            "report.changeView", "Toggle Horizontal / Vertical statement format", "report.read", StateTokenRole.ACTION_SECONDARY,
            null, false, KeyStroke.getKeyStroke("ctrl H"),
            KeyStroke.getKeyStroke("alt H"), "Reports > Change View",
            List.of("Report-scoped Ctrl+H / Alt+H (KEY-RPT-020)")
        ));
        registerCommand(new DesktopCommandDefinition(
            "report.verticalToggle", "Toggle Vertical statement layout", "report.read", StateTokenRole.ACTION_SECONDARY,
            null, false, KeyStroke.getKeyStroke("ctrl H"),
            KeyStroke.getKeyStroke("alt H"), "Reports > Vertical Toggle",
            List.of("Report-scoped Ctrl+H / Alt+H alias (KEY-RPT-020)")
        ));
        registerCommand(new DesktopCommandDefinition(
            "report.switchLedger", "Switch Ledger / Group / Cost Centre", "report.read", StateTokenRole.ACTION_SECONDARY,
            "mc.icon.filter", false, KeyStroke.getKeyStroke(KeyEvent.VK_F4, 0),
            null, "Reports > Switch Ledger",
            List.of("Report-scoped F4 (KEY-RPT-021)")
        ));
        registerCommand(new DesktopCommandDefinition(
            "report.switchLedgerOrGroup", "Switch Ledger / Group / Cost Centre", "report.read", StateTokenRole.ACTION_SECONDARY,
            "mc.icon.filter", false, KeyStroke.getKeyStroke(KeyEvent.VK_F4, 0),
            null, "Reports > Switch Ledger or Group",
            List.of("Report-scoped F4 (KEY-RPT-021)")
        ));
        registerCommand(new DesktopCommandDefinition(
            "report.ledgerWise", "Toggle Ledger-wise flat view", "report.read", StateTokenRole.ACTION_SECONDARY,
            null, false, KeyStroke.getKeyStroke(KeyEvent.VK_F5, 0),
            null, "Reports > Ledger-Wise",
            List.of("Report-scoped F5 (KEY-RPT-022)")
        ));
        registerCommand(new DesktopCommandDefinition(
            "report.toggleLedgerWise", "Toggle Ledger-wise flat view", "report.read", StateTokenRole.ACTION_SECONDARY,
            null, false, KeyStroke.getKeyStroke(KeyEvent.VK_F5, 0),
            null, "Reports > Toggle Ledger-Wise",
            List.of("Report-scoped F5 (KEY-RPT-022)")
        ));
        registerCommand(new DesktopCommandDefinition(
            "report.monthlyOrAgeing", "Toggle Monthly Summary / Ageing Buckets", "report.read", StateTokenRole.ACTION_SECONDARY,
            null, false, KeyStroke.getKeyStroke(KeyEvent.VK_F6, 0),
            null, "Reports > Monthly / Ageing",
            List.of("Report-scoped F6 (KEY-RPT-023)")
        ));
        registerCommand(new DesktopCommandDefinition(
            "report.ageingBuckets", "Configure Ageing Methods & Custom Buckets", "report.read", StateTokenRole.ACTION_SECONDARY,
            null, false, KeyStroke.getKeyStroke(KeyEvent.VK_F6, 0),
            null, "Reports > Ageing Buckets",
            List.of("Outstandings/Ageing F6 (KEY-RPT-023)")
        ));
        registerCommand(new DesktopCommandDefinition(
            "report.showPercentages", "Show / hide % of Net Sales", "report.read", StateTokenRole.ACTION_SECONDARY,
            null, false, KeyStroke.getKeyStroke(KeyEvent.VK_F7, 0),
            null, "Reports > Show Percentages",
            List.of("Report-scoped F7 (KEY-RPT-024)")
        ));
        registerCommand(new DesktopCommandDefinition(
            "report.togglePercentages", "Toggle % of Net Sales", "report.read", StateTokenRole.ACTION_SECONDARY,
            null, false, KeyStroke.getKeyStroke(KeyEvent.VK_F7, 0),
            null, "Reports > Toggle Percentages",
            List.of("Report-scoped F7 (KEY-RPT-024)")
        ));
        registerCommand(new DesktopCommandDefinition(
            "report.columnar", "Toggle Columnar Register", "report.read", StateTokenRole.ACTION_SECONDARY,
            null, false, KeyStroke.getKeyStroke(KeyEvent.VK_F8, 0),
            null, "Reports > Columnar Register",
            List.of("Register-scoped F8 (KEY-RPT-025)")
        ));
        registerCommand(new DesktopCommandDefinition(
            "report.toggleColumnar", "Toggle Columnar Register", "report.read", StateTokenRole.ACTION_SECONDARY,
            null, false, KeyStroke.getKeyStroke(KeyEvent.VK_F8, 0),
            null, "Reports > Toggle Columnar Register",
            List.of("Register-scoped F8 (KEY-RPT-025)")
        ));
        registerCommand(new DesktopCommandDefinition(
            "report.periodStep", "Step report period forward/backward", "report.read", StateTokenRole.ACTION_SECONDARY,
            null, false, KeyStroke.getKeyStroke(KeyEvent.VK_CLOSE_BRACKET, 0),
            KeyStroke.getKeyStroke(KeyEvent.VK_OPEN_BRACKET, 0), "Reports > Step Period",
            List.of("KEY-RPT-027")
        ));
        registerCommand(new DesktopCommandDefinition(
            "gateway.balanceSheet", "Open Balance Sheet", "report.read", StateTokenRole.ACTION_SECONDARY,
            null, false, KeyStroke.getKeyStroke("alt shift B"),
            null, "Gateway > Balance Sheet", List.of("KEY-RPT-001")
        ));
        registerCommand(new DesktopCommandDefinition(
            "gateway.profitLoss", "Open Profit & Loss A/c", "report.read", StateTokenRole.ACTION_SECONDARY,
            null, false, KeyStroke.getKeyStroke("alt shift Y"),
            null, "Gateway > Profit & Loss A/c", List.of("KEY-RPT-002")
        ));
        registerCommand(new DesktopCommandDefinition(
            "gateway.ratioAnalysis", "Open Ratio Analysis", "report.read", StateTokenRole.ACTION_SECONDARY,
            null, false, KeyStroke.getKeyStroke("alt shift Z"),
            null, "Gateway > Ratio Analysis", List.of("KEY-RPT-003")
        ));
        registerCommand(new DesktopCommandDefinition(
            "gateway.displayReports", "Open Display More Reports", "report.read", StateTokenRole.ACTION_SECONDARY,
            null, false, KeyStroke.getKeyStroke("alt shift M"),
            null, "Gateway > Display More Reports", List.of("KEY-RPT-004")
        ));
        registerCommand(new DesktopCommandDefinition(
            "print.configure", "Company Print Configuration", "export", StateTokenRole.ACTION_SECONDARY,
            "mc.icon.print", false, KeyStroke.getKeyStroke("ctrl alt shift P"),
            null, "Print > Print Configuration", List.of("MENU-RPT-033")
        ));
        registerCommand(new DesktopCommandDefinition(
            "print.deviceConsole", "Local Device & Spooler Console", "export", StateTokenRole.ACTION_SECONDARY,
            "mc.icon.print", false, KeyStroke.getKeyStroke("ctrl alt shift D"),
            null, "Print > Local Device Console", List.of("WF-RPT-012")
        ));
        registerCommand(new DesktopCommandDefinition(
            "print.reprint", "Audited Duplicate Reprint", "export", StateTokenRole.ACTION_PRIMARY,
            "mc.icon.print", false, KeyStroke.getKeyStroke("ctrl shift M"),
            null, "Print > Audited Reprint", List.of("KEY-RPT-032")
        ));
        registerCommand(new DesktopCommandDefinition(
            "print.rawDevice", "Dispatch Raw ESC/POS / ESC/P / TSPL Print", "export", StateTokenRole.ACTION_SECONDARY,
            "mc.icon.print", false, KeyStroke.getKeyStroke("ctrl alt shift R"),
            null, "Print > Raw Device Output", List.of("WF-RPT-012")
        ));
        registerCommand(new DesktopCommandDefinition(
            "print.exportExcel", "Export Schedule III Excel (.xlsx)", "export", StateTokenRole.ACTION_SECONDARY,
            "mc.icon.export", false, KeyStroke.getKeyStroke("alt shift E"),
            null, "Export > Schedule III Excel (.xlsx)", List.of("KEY-RPT-031")
        ));

        // Wave 6 Statutory Compliance & MCA Edit Log / MC-AUDIT-2 Admitted Commands (GAP-W6-SWG-001..013)
        registerCommand(new DesktopCommandDefinition(
            "statutory.gstr1", "Open GSTR-1 Outward Supplies", "report.read", StateTokenRole.ACTION_SECONDARY,
            null, false, null, null, "Statutory > GSTR-1", List.of("MENU-STAT-015")
        ));
        registerCommand(new DesktopCommandDefinition(
            "statutory.gstr2b", "Open GSTR-2B Reconciliation", "report.read", StateTokenRole.ACTION_SECONDARY,
            null, false, null, null, "Statutory > GSTR-2B", List.of("MENU-STAT-016")
        ));
        registerCommand(new DesktopCommandDefinition(
            "statutory.gstr3b", "Open GSTR-3B Monthly Summary", "report.read", StateTokenRole.ACTION_SECONDARY,
            null, false, null, null, "Statutory > GSTR-3B", List.of("MENU-STAT-017")
        ));
        registerCommand(new DesktopCommandDefinition(
            "statutory.gstr9", "Open One-Click GSTR-9 Annual Return", "report.read", StateTokenRole.ACTION_SECONDARY,
            null, false, null, null, "Statutory > GSTR-9", List.of("MENU-STAT-018")
        ));
        registerCommand(new DesktopCommandDefinition(
            "statutory.ims", "Open Rel 7.2 IMS Inward Workbench", "report.read", StateTokenRole.ACTION_SECONDARY,
            null, false, null, null, "Statutory > IMS", List.of("MENU-STAT-019")
        ));
        registerCommand(new DesktopCommandDefinition(
            "statutory.einvoice", "Open e-Invoice Register", "report.read", StateTokenRole.ACTION_SECONDARY,
            null, false, null, null, "Statutory > e-Invoice", List.of("MENU-STAT-020")
        ));
        registerCommand(new DesktopCommandDefinition(
            "statutory.ewayBill", "Open e-Way Bill Register", "report.read", StateTokenRole.ACTION_SECONDARY,
            null, false, null, null, "Statutory > e-Way Bill", List.of("MENU-STAT-021")
        ));
        registerCommand(new DesktopCommandDefinition(
            "statutory.tds26q", "Open TDS Form 26Q Workbench", "report.read", StateTokenRole.ACTION_SECONDARY,
            null, false, null, null, "Statutory > TDS Form 26Q", List.of("MENU-STAT-024")
        ));
        registerCommand(new DesktopCommandDefinition(
            "statutory.tcs27eq", "Open TCS Form 27EQ Workbench", "report.read", StateTokenRole.ACTION_SECONDARY,
            null, false, null, null, "Statutory > TCS Form 27EQ", List.of("MENU-STAT-027")
        ));
        registerCommand(new DesktopCommandDefinition(
            "statutory.editLogExplorer", "Open 18-Entity MCA Edit Log Explorer", "report.read", StateTokenRole.ACTION_SECONDARY,
            null, false, null, null, "Audit > MCA Edit Log Explorer", List.of("MENU-STAT-029")
        ));
        registerCommand(new DesktopCommandDefinition(
            "statutory.auditChain", "Open MC-AUDIT-2 Hash-Chain & Quarantine Console", "report.read", StateTokenRole.ACTION_SECONDARY,
            null, false, null, null, "Audit > MC-AUDIT-2 Hash-Chain", List.of("MENU-STAT-030")
        ));
        registerCommand(new DesktopCommandDefinition(
            "ims.defaultView", "IMS Default View (Section Grouped)", "report.read", StateTokenRole.ACTION_SECONDARY,
            null, false, KeyStroke.getKeyStroke(KeyEvent.VK_F6, 0), null, "IMS > Default View", List.of("KEY-STAT-015")
        ));
        registerCommand(new DesktopCommandDefinition(
            "ims.reconView", "IMS Reconciliation View", "report.read", StateTokenRole.ACTION_SECONDARY,
            null, false, KeyStroke.getKeyStroke(KeyEvent.VK_F7, 0), null, "IMS > Reconciliation View", List.of("KEY-STAT-016")
        ));
        registerCommand(new DesktopCommandDefinition(
            "ims.actionView", "IMS Action Status View", "report.read", StateTokenRole.ACTION_SECONDARY,
            null, false, KeyStroke.getKeyStroke(KeyEvent.VK_F8, 0), null, "IMS > Action View", List.of("KEY-STAT-017")
        ));
        registerCommand(new DesktopCommandDefinition(
            "ims.booksView", "IMS Books View (Only in Books)", "report.read", StateTokenRole.ACTION_SECONDARY,
            null, false, KeyStroke.getKeyStroke(KeyEvent.VK_F9, 0), null, "IMS > Books View", List.of("KEY-STAT-018")
        ));
        registerCommand(new DesktopCommandDefinition(
            "ims.gstinLookup", "Fetch Party Name by GSTIN/UIN (SPI)", "report.read", StateTokenRole.ACTION_SECONDARY,
            "mc.icon.search", false, KeyStroke.getKeyStroke(KeyEvent.VK_F9, InputEvent.SHIFT_DOWN_MASK),
            null, "IMS > GSTIN Lookup", List.of("KEY-STAT-019")
        ));
        registerCommand(new DesktopCommandDefinition(
            "ims.setAction", "Set IMS Action Status Modal", "statutory.gst.write", StateTokenRole.ACTION_PRIMARY,
            null, false, KeyStroke.getKeyStroke(KeyEvent.VK_F10, 0), null, "IMS > Set Action Status", List.of("KEY-STAT-022")
        ));
        registerCommand(new DesktopCommandDefinition(
            "ims.remarks", "Add / Edit IMS Remarks", "statutory.gst.write", StateTokenRole.ACTION_SECONDARY,
            null, false, null, null, "IMS > Remarks", List.of("KEY-STAT-023")
        ));
        registerCommand(new DesktopCommandDefinition(
            "ims.batchAction", "Apply IMS Batch Action", "statutory.gst.write", StateTokenRole.ACTION_PRIMARY,
            null, true, null, null, "IMS > Batch Action", List.of("WF-STAT-006")
        ));
        registerCommand(new DesktopCommandDefinition(
            "ims.accept", "Accept IMS Invoice(s)", "statutory.gst.write", StateTokenRole.ACTION_PRIMARY,
            null, false, null, null, "IMS > Accept", List.of("WF-STAT-006")
        ));
        registerCommand(new DesktopCommandDefinition(
            "ims.reject", "Reject IMS Invoice(s)", "statutory.gst.write", StateTokenRole.ACTION_DANGER,
            null, false, null, null, "IMS > Reject", List.of("WF-STAT-006")
        ));
        registerCommand(new DesktopCommandDefinition(
            "ims.pending", "Mark IMS Invoice(s) Pending", "statutory.gst.write", StateTokenRole.ACTION_SECONDARY,
            null, false, null, null, "IMS > Pending", List.of("WF-STAT-006")
        ));
        registerCommand(new DesktopCommandDefinition(
            "ims.noAction", "Reset IMS Action to No Action", "statutory.gst.write", StateTokenRole.ACTION_SECONDARY,
            null, false, null, null, "IMS > No Action", List.of("WF-STAT-006")
        ));
        registerCommand(new DesktopCommandDefinition(
            "ims.itcReduction", "Set Rel 7.2 Partial ITC Reduction", "statutory.gst.write", StateTokenRole.ACTION_SECONDARY,
            null, false, null, null, "IMS > ITC Reduction", List.of("WF-STAT-006")
        ));
        registerCommand(new DesktopCommandDefinition(
            "gst.resolveUncertain", "Resolve GST Uncertain Transaction", "statutory.gst.write", StateTokenRole.ACTION_PRIMARY,
            null, false, null, null, "GST > Resolve Uncertain", List.of("KEY-STAT-013")
        ));
        registerCommand(new DesktopCommandDefinition(
            "gst.acceptConflict", "Accept GST Conflict As Is", "statutory.gst.write", StateTokenRole.ACTION_SECONDARY,
            null, false, null, null, "GST > Accept Conflict", List.of("KEY-STAT-014")
        ));
        registerCommand(new DesktopCommandDefinition(
            "gst.exportJson", "Export Statutory Return JSON / Excel", "export", StateTokenRole.ACTION_PRIMARY,
            "mc.icon.export", false, null, null, "Statutory > Export", List.of("KEY-STAT-009")
        ));
        registerCommand(new DesktopCommandDefinition(
            "gst.importJson", "Import Statutory Portal JSON", "statutory.gst.write", StateTokenRole.ACTION_SECONDARY,
            null, false, null, null, "Statutory > Import JSON", List.of("KEY-STAT-010")
        ));
        registerCommand(new DesktopCommandDefinition(
            "gst.gstr2bReconcile", "Re-run GSTR-2B Reconciliation", "report.read", StateTokenRole.ACTION_SECONDARY,
            "mc.icon.refresh", false, null, null, "GSTR-2B > Reconcile", List.of("KEY-STAT-026")
        ));
        registerCommand(new DesktopCommandDefinition(
            "gst.gstr2bManualMatch", "Manual Match GSTR-2B Entry", "statutory.gst.write", StateTokenRole.ACTION_PRIMARY,
            null, false, null, null, "GSTR-2B > Manual Match", List.of("KEY-STAT-026")
        ));
        registerCommand(new DesktopCommandDefinition(
            "gst.einvoiceGenerate", "Generate IRN / e-Way Bill", "statutory.gst.write", StateTokenRole.ACTION_PRIMARY,
            null, false, KeyStroke.getKeyStroke("ctrl shift E"), null, "e-Invoice > Generate", List.of("KEY-STAT-027")
        ));
        registerCommand(new DesktopCommandDefinition(
            "gst.einvoiceCancel", "Cancel IRN / e-Way Bill (24h Guard)", "statutory.gst.write", StateTokenRole.ACTION_DANGER,
            null, false, KeyStroke.getKeyStroke("alt X"), null, "e-Invoice > Cancel", List.of("KEY-STAT-028")
        ));
        registerCommand(new DesktopCommandDefinition(
            "gst.einvoiceImportOffline", "Import Offline NIC e-Invoice / EWB JSON", "statutory.gst.write", StateTokenRole.ACTION_SECONDARY,
            null, false, null, null, "e-Invoice > Import Offline JSON", List.of("WF-STAT-009")
        ));
        registerCommand(new DesktopCommandDefinition(
            "gst.ewbPartB", "Update e-Way Bill Part-B Vehicle", "statutory.gst.write", StateTokenRole.ACTION_SECONDARY,
            null, false, KeyStroke.getKeyStroke("alt B"), null, "e-Way Bill > Update Part-B", List.of("KEY-STAT-029")
        ));
        registerCommand(new DesktopCommandDefinition(
            "gst.ewbExtend", "Extend e-Way Bill Validity", "statutory.gst.write", StateTokenRole.ACTION_SECONDARY,
            null, false, null, null, "e-Way Bill > Extend Validity", List.of("KEY-STAT-030")
        ));
        registerCommand(new DesktopCommandDefinition(
            "gst.ewbCancel", "Cancel e-Way Bill", "statutory.gst.write", StateTokenRole.ACTION_DANGER,
            null, false, null, null, "e-Way Bill > Cancel", List.of("KEY-STAT-028")
        ));
        registerCommand(new DesktopCommandDefinition(
            "tds.validateFvu", "Validate Protean FVU 1.2 / Extend EWB", "report.read", StateTokenRole.ACTION_SECONDARY,
            null, false, KeyStroke.getKeyStroke("alt V"), null, "TDS > Validate FVU 1.2", List.of("KEY-STAT-032")
        ));
        registerCommand(new DesktopCommandDefinition(
            "tds.exportFvu", "Export Protean FVU 1.2 File", "export", StateTokenRole.ACTION_PRIMARY,
            "mc.icon.export", false, null, null, "TDS > Export FVU 1.2", List.of("WF-STAT-012")
        ));
        registerCommand(new DesktopCommandDefinition(
            "tds.recordChallan", "Record Challan ITNS 281", "statutory.tds.write", StateTokenRole.ACTION_PRIMARY,
            null, false, null, null, "TDS > Record Challan", List.of("KEY-STAT-031")
        ));
        registerCommand(new DesktopCommandDefinition(
            "tds.mapChallan", "Map Deductions to Challan ITNS 281", "statutory.tds.write", StateTokenRole.ACTION_PRIMARY,
            null, false, null, null, "TDS > Map Challan", List.of("WF-STAT-012")
        ));
        registerCommand(new DesktopCommandDefinition(
            "audit.verifyChain", "Verify MC-AUDIT-2 Cryptographic Hash Chain", "admin.audit.read", StateTokenRole.ACTION_PRIMARY,
            "mc.icon.refresh", false, null, null, "Audit > Verify Hash Chain", List.of("KEY-STAT-033")
        ));
        registerCommand(new DesktopCommandDefinition(
            "audit.toggleAlteredOnly", "Toggle Show Altered Values Only [F12]", "report.read", StateTokenRole.ACTION_SECONDARY,
            "mc.icon.details", false, KeyStroke.getKeyStroke(KeyEvent.VK_F12, 0), null, "Edit Log > Toggle Altered Only", List.of("KEY-STAT-005")
        ));
        registerCommand(new DesktopCommandDefinition(
            "audit.quarantineEnter", "Enter Fail-Closed System Quarantine", "admin.owner", StateTokenRole.ACTION_DANGER,
            null, false, null, null, "Audit > Enter Quarantine", List.of("WF-STAT-014")
        ));
        registerCommand(new DesktopCommandDefinition(
            "audit.quarantineRecover", "Recover from Fail-Closed Quarantine", "admin.owner", StateTokenRole.ACTION_PRIMARY,
            null, false, null, null, "Audit > Recover Quarantine", List.of("WF-STAT-014")
        ));

        // Wave 7 Banking, Auto-BRS, Cheque/Post-Dated, OCR Staging & SUPER_ADMIN Vault (+33 commands, W7-SWG-011)
        registerCommand(new DesktopCommandDefinition(
            "banking.importStatement", "Import Bank Statement (CSV / MT940 / CAMT.053 / Excel)", "voucher.create",
            StateTokenRole.ACTION_PRIMARY, "mc.icon.import", false, KeyStroke.getKeyStroke("ctrl alt O"),
            null, "Banking > Import Bank Statement", List.of("KEY-BNK-005", "Panel-scoped Alt+O on BRS")
        ));
        registerCommand(new DesktopCommandDefinition(
            "banking.brsConfigure", "Configure Auto-BRS Options [F12]", "report.read",
            StateTokenRole.ACTION_SECONDARY, "mc.icon.filter", false, null,
            null, "Banking > Configure BRS", List.of("KEY-BNK-004")
        ));
        registerCommand(new DesktopCommandDefinition(
            "banking.brsAcceptMatch", "Accept Probable BRS Match", "voucher.create",
            StateTokenRole.ACTION_PRIMARY, "mc.icon.post-ledger", false, null,
            null, "Banking > Accept Probable Match", List.of("KEY-BNK-007")
        ));
        registerCommand(new DesktopCommandDefinition(
            "banking.brsRejectMatch", "Reject Probable BRS Match", "voucher.create",
            StateTokenRole.ACTION_DANGER, "mc.icon.close", false, null,
            null, "Banking > Reject Probable Match", List.of("KEY-BNK-008")
        ));
        registerCommand(new DesktopCommandDefinition(
            "banking.brsUnmatch", "Unmatch Confirmed BRS Pair", "voucher.create",
            StateTokenRole.ACTION_DANGER, "mc.icon.close", false, null,
            null, "Banking > Unmatch BRS Pair", List.of("KEY-BNK-009")
        ));
        registerCommand(new DesktopCommandDefinition(
            "banking.brsCreateVoucher", "Create Voucher from Unreconciled Bank Line", "voucher.create",
            StateTokenRole.ACTION_PRIMARY, "mc.icon.save-document", false, null,
            null, "Banking > Create Voucher from Bank Line", List.of("KEY-BNK-011")
        ));
        registerCommand(new DesktopCommandDefinition(
            "banking.brsConsolidateVoucher", "Create Consolidated Multi-Entry Voucher from Selected Bank Lines", "voucher.create",
            StateTokenRole.ACTION_PRIMARY, "mc.icon.save-document", false, null,
            null, "Banking > Consolidate Bank Lines to Voucher", List.of("KEY-BNK-012")
        ));
        registerCommand(new DesktopCommandDefinition(
            "banking.brsPrintStatement", "Print Bank Reconciliation Statement PDF", "export",
            StateTokenRole.ACTION_PRIMARY, "mc.icon.print", false, null,
            null, "Banking > Print BRS Statement", List.of("KEY-BNK-013")
        ));
        registerCommand(new DesktopCommandDefinition(
            "banking.chequeBookCreate", "Configure Cheque Book Range", "master.write",
            StateTokenRole.ACTION_PRIMARY, "mc.icon.save-document", false, KeyStroke.getKeyStroke("alt shift N"),
            null, "Banking > Create Cheque Book", List.of("KEY-BNK-015")
        ));
        registerCommand(new DesktopCommandDefinition(
            "banking.chequeMarkCancelled", "Mark Cheque Leaf Cancelled", "voucher.create",
            StateTokenRole.ACTION_DANGER, "mc.icon.close", false, null,
            null, "Banking > Cancel Cheque Leaf", List.of("KEY-BNK-016")
        ));
        registerCommand(new DesktopCommandDefinition(
            "banking.chequeMarkBlank", "Mark Cheque Leaf Blank", "voucher.create",
            StateTokenRole.ACTION_SECONDARY, "mc.icon.details", false, null,
            null, "Banking > Mark Cheque Blank", List.of("KEY-BNK-017")
        ));
        registerCommand(new DesktopCommandDefinition(
            "banking.chequePrint", "Print CTS-2010 A/c Payee Cheque PDF", "export",
            StateTokenRole.ACTION_PRIMARY, "mc.icon.print", false, null,
            null, "Banking > Print Cheque PDF", List.of("KEY-BNK-018")
        ));
        registerCommand(new DesktopCommandDefinition(
            "banking.chequePrintConfig", "Configure CTS-2010 Cheque Dimensions [F12]", "master.write",
            StateTokenRole.ACTION_SECONDARY, "mc.icon.filter", false, null,
            null, "Banking > Cheque Print Dimensions", List.of("KEY-BNK-004")
        ));
        registerCommand(new DesktopCommandDefinition(
            "banking.depositSlipCash", "Switch to Cash Deposit Slip (Denominations)", "report.read",
            StateTokenRole.ACTION_SECONDARY, null, false, null,
            null, "Banking > Cash Deposit Slip", List.of("KEY-BNK-019")
        ));
        registerCommand(new DesktopCommandDefinition(
            "banking.depositSlipCheque", "Switch to Cheque Deposit Slip", "report.read",
            StateTokenRole.ACTION_SECONDARY, null, false, null,
            null, "Banking > Cheque Deposit Slip", List.of("KEY-BNK-019")
        ));
        registerCommand(new DesktopCommandDefinition(
            "banking.depositSlipSaveDenom", "Save Cash Deposit Slip Denominations (2000..1)", "voucher.create",
            StateTokenRole.ACTION_PRIMARY, "mc.icon.save-document", false, null,
            null, "Banking > Save Cash Denominations", List.of("KEY-BNK-020")
        ));
        registerCommand(new DesktopCommandDefinition(
            "banking.depositSlipPrint", "Print Cash / Cheque Deposit Pay-In Slip PDF", "export",
            StateTokenRole.ACTION_PRIMARY, "mc.icon.print", false, null,
            null, "Banking > Print Deposit Slip", List.of("KEY-BNK-013")
        ));
        registerCommand(new DesktopCommandDefinition(
            "banking.pdcRegularize", "Regularize Post-Dated Voucher to Normal Posted", "voucher.create",
            StateTokenRole.ACTION_PRIMARY, "mc.icon.post-ledger", false, null,
            null, "Banking > Regularize PDC", List.of("KEY-BNK-021")
        ));
        registerCommand(new DesktopCommandDefinition(
            "banking.pdcCancel", "Cancel Post-Dated Voucher", "voucher.create",
            StateTokenRole.ACTION_DANGER, "mc.icon.close", false, null,
            null, "Banking > Cancel PDC", List.of("KEY-BNK-023")
        ));
        registerCommand(new DesktopCommandDefinition(
            "banking.pdcPrint", "Print Post-Dated Summary PDF", "export",
            StateTokenRole.ACTION_PRIMARY, "mc.icon.print", false, null,
            null, "Banking > Print Post-Dated Summary", List.of("KEY-BNK-013")
        ));
        registerCommand(new DesktopCommandDefinition(
            "banking.ocrStageDocument", "Stage Document for Offline OCR Review", "voucher.create",
            StateTokenRole.ACTION_PRIMARY, "mc.icon.import", false, null,
            null, "Banking > Stage OCR Document", List.of("KEY-OCR-001")
        ));
        registerCommand(new DesktopCommandDefinition(
            "banking.ocrEditFields", "Review & Edit Extracted OCR Fields", "voucher.create",
            StateTokenRole.ACTION_SECONDARY, "mc.icon.details", false, null,
            null, "Banking > Review OCR Document", List.of("KEY-OCR-002")
        ));
        registerCommand(new DesktopCommandDefinition(
            "banking.ocrConvertVoucher", "Approve & Convert OCR Document to Draft/Posted Voucher", "voucher.create",
            StateTokenRole.ACTION_PRIMARY, "mc.icon.post-ledger", false, null,
            null, "Banking > Convert OCR to Voucher", List.of("KEY-OCR-004")
        ));
        registerCommand(new DesktopCommandDefinition(
            "banking.ocrRejectDocument", "Reject / Archive OCR Document", "voucher.create",
            StateTokenRole.ACTION_DANGER, "mc.icon.close", false, null,
            null, "Banking > Reject OCR Document", List.of("KEY-OCR-005")
        ));
        registerCommand(new DesktopCommandDefinition(
            "government.openVault", "Open SUPER_ADMIN Connected Portals & Banking Vault", "admin.super",
            StateTokenRole.ACTION_PRIMARY, "mc.icon.details", false, null,
            null, "Company > Government & Banking Vault (SUPER_ADMIN)", List.of("KEY-VAULT-001")
        ));
        registerCommand(new DesktopCommandDefinition(
            "government.createProfile", "Create Integration Profile Draft", "admin.super",
            StateTokenRole.ACTION_PRIMARY, "mc.icon.save-document", false, null,
            null, "Vault > New Profile Draft", List.of("KEY-VAULT-002")
        ));
        registerCommand(new DesktopCommandDefinition(
            "government.stageCredentials", "Stage Write-Only Tink AEAD Credentials", "admin.super",
            StateTokenRole.ACTION_PRIMARY, "mc.icon.save-document", false, null,
            null, "Vault > Stage Credentials", List.of("KEY-VAULT-003")
        ));
        registerCommand(new DesktopCommandDefinition(
            "government.rotateCredentials", "Rotate Write-Only Tink AEAD Credentials", "admin.super",
            StateTokenRole.ACTION_SECONDARY, "mc.icon.refresh", false, null,
            null, "Vault > Rotate Credentials", List.of("KEY-VAULT-003")
        ));
        registerCommand(new DesktopCommandDefinition(
            "government.validateConnection", "Run Safe 202 Async Connection Probe", "admin.super",
            StateTokenRole.ACTION_SECONDARY, "mc.icon.refresh", false, null,
            null, "Vault > Validate Connection", List.of("KEY-VAULT-004")
        ));
        registerCommand(new DesktopCommandDefinition(
            "government.activateProfile", "Activate Validated Integration Profile", "admin.super",
            StateTokenRole.ACTION_PRIMARY, "mc.icon.post-ledger", false, KeyStroke.getKeyStroke("ctrl shift A"),
            null, "Vault > Activate Profile", List.of("KEY-VAULT-005")
        ));
        registerCommand(new DesktopCommandDefinition(
            "government.linkBankLedger", "Map Connected Banking Profile to Company Bank Ledger", "admin.super",
            StateTokenRole.ACTION_SECONDARY, "mc.icon.details", false, null,
            null, "Vault > Link Bank Ledger", List.of("WF-VAULT-004")
        ));
        registerCommand(new DesktopCommandDefinition(
            "government.pullBankStatement", "Connected Banking: Pull Bank Statement into Auto-BRS", "admin.super",
            StateTokenRole.ACTION_PRIMARY, "mc.icon.import", false, null,
            null, "Vault > Pull Connected Bank Statement", List.of("KEY-VAULT-008")
        ));
        registerCommand(new DesktopCommandDefinition(
            "government.stagePayoutInstruction", "Connected Banking: Stage Air-Gap-Safe Payout Instruction", "admin.super",
            StateTokenRole.ACTION_SECONDARY, "mc.icon.save-document", false, null,
            null, "Vault > Stage Payout Instruction", List.of("KEY-VAULT-008")
        ));

        // Wave 8 Native .1800 Migration, Data Exchange, Spreadsheet, Extensions/TDL, Admin & Alt+Y Data Ops (+28 commands, W8-SWG-006)
        registerCommand(new DesktopCommandDefinition(
            "migration.stage1800", "Stage Legacy .1800 Snapshot (Server Path or .zip)", "company.admin",
            StateTokenRole.ACTION_PRIMARY, "mc.icon.import", false, null,
            null, "Import > Native .1800 Company Migration", List.of("KEY-W8-001")
        ));
        registerCommand(new DesktopCommandDefinition(
            "migration.inspectProof", "Inspect .1800 6-Metric Proof & Staged Records", "company.admin",
            StateTokenRole.ACTION_SECONDARY, "mc.icon.details", false, null,
            null, "Migration > Inspect Proof & Records", List.of("KEY-W8-002")
        ));
        registerCommand(new DesktopCommandDefinition(
            "migration.commit", "Atomic Commit Staged .1800 Batch (Zero-Variance Gated)", "company.admin",
            StateTokenRole.ACTION_PRIMARY, "mc.icon.post-ledger", false, null,
            null, "Migration > Commit Batch", List.of("KEY-W8-003")
        ));
        registerCommand(new DesktopCommandDefinition(
            "migration.cancel", "Cancel / Discard Staged .1800 Batch", "company.admin",
            StateTokenRole.ACTION_DANGER, "mc.icon.close", false, null,
            null, "Migration > Cancel Batch", List.of("KEY-W8-004")
        ));
        registerCommand(new DesktopCommandDefinition(
            "exchange.exportXmlJson", "Export Canonical XML / JSONEx / Excel", "export",
            StateTokenRole.ACTION_PRIMARY, "mc.icon.export", false, null,
            null, "Export > XML / JSONEx / Excel", List.of("KEY-W8-006")
        ));
        registerCommand(new DesktopCommandDefinition(
            "exchange.importXmlJson", "Import Canonical XML / JSONEx / Excel", "voucher.create",
            StateTokenRole.ACTION_PRIMARY, "mc.icon.import", false, null,
            null, "Import > XML / JSONEx / Excel", List.of("KEY-W8-007")
        ));
        registerCommand(new DesktopCommandDefinition(
            "exchange.resolveException", "Resolve Import Exception / Execute Sync Rule", "voucher.create",
            StateTokenRole.ACTION_SECONDARY, "mc.icon.refresh", false, null,
            null, "Exchange > Exceptions & Sync Rules", List.of("KEY-W8-008")
        ));
        registerCommand(new DesktopCommandDefinition(
            "spreadsheet.prepare", "Upload & Prepare 7-Step Spreadsheet Batch", "voucher.create",
            StateTokenRole.ACTION_PRIMARY, "mc.icon.import", false, null,
            null, "Import > 7-Step Guided Spreadsheet Wizard", List.of("KEY-W8-009")
        ));
        registerCommand(new DesktopCommandDefinition(
            "spreadsheet.saveTemplate", "Save / Manage Spreadsheet Mapping Template", "master.create",
            StateTokenRole.ACTION_SECONDARY, "mc.icon.save-document", false, null,
            null, "Spreadsheet > Mapping Templates", List.of("KEY-W8-010")
        ));
        registerCommand(new DesktopCommandDefinition(
            "spreadsheet.execute", "Execute / Resume Staged Spreadsheet Batch", "voucher.create",
            StateTokenRole.ACTION_PRIMARY, "mc.icon.post-ledger", false, null,
            null, "Spreadsheet > Execute Batch", List.of("KEY-W8-011")
        ));
        registerCommand(new DesktopCommandDefinition(
            "spreadsheet.downloadErrors", "Download OWASP-Safe Errors / Reconciliation CSV", "export",
            StateTokenRole.ACTION_SECONDARY, "mc.icon.export", false, null,
            null, "Spreadsheet > Download Errors / Recon CSV", List.of("KEY-W8-012")
        ));
        registerCommand(new DesktopCommandDefinition(
            "extension.createField", "Create / Edit Custom Field Definition", "company.admin",
            StateTokenRole.ACTION_PRIMARY, "mc.icon.save-document", false, null,
            null, "Extensions > Custom Fields", List.of("KEY-W8-013")
        ));
        registerCommand(new DesktopCommandDefinition(
            "extension.createPackage", "Create / Upload MC-EXTENSION-PACKAGE-1 Package", "company.admin",
            StateTokenRole.ACTION_PRIMARY, "mc.icon.save-document", false, null,
            null, "Extensions > Packages", List.of("KEY-W8-014")
        ));
        registerCommand(new DesktopCommandDefinition(
            "extension.evaluateFeelDmn", "Evaluate Pure-BigDecimal FEEL / DMN / ODBC Preview", "report.read",
            StateTokenRole.ACTION_SECONDARY, "mc.icon.search", false, null,
            null, "Extensions > FEEL / DMN / ODBC Sandbox", List.of("KEY-W8-015")
        ));
        registerCommand(new DesktopCommandDefinition(
            "extension.toggleBinding", "Validate / Activate / Suspend Extension Binding", "company.admin",
            StateTokenRole.ACTION_PRIMARY, "mc.icon.post-ledger", false, null,
            null, "Extensions > Toggle Package Binding", List.of("KEY-W8-016")
        ));
        registerCommand(new DesktopCommandDefinition(
            "extension.retirePackage", "Retire Extension Package", "company.admin",
            StateTokenRole.ACTION_DANGER, "mc.icon.close", false, null,
            null, "Extensions > Retire Package", List.of("KEY-W8-017")
        ));
        registerCommand(new DesktopCommandDefinition(
            "extension.importTdl", "Analyze Static .tdl & Export 5-Disposition Matrix", "company.admin",
            StateTokenRole.ACTION_PRIMARY, "mc.icon.import", false, null,
            null, "Import > Static .tdl Importer & Parity Matrix", List.of("KEY-W8-018")
        ));
        registerCommand(new DesktopCommandDefinition(
            "admin.openConsole", "Open Users, Roles & Security Console", "company.admin",
            StateTokenRole.ACTION_PRIMARY, "mc.icon.details", false, null,
            null, "Company > Users, Roles & Security Console", List.of("KEY-W8-019")
        ));
        registerCommand(new DesktopCommandDefinition(
            "admin.createPrincipal", "Create Local Operator Principal", "admin.owner",
            StateTokenRole.ACTION_PRIMARY, "mc.icon.save-document", false, null,
            null, "Admin > Create Principal", List.of("KEY-W8-020")
        ));
        registerCommand(new DesktopCommandDefinition(
            "admin.manageGrants", "Manage Company RBAC Grants / Status / Super Admin", "admin.owner",
            StateTokenRole.ACTION_SECONDARY, "mc.icon.details", false, null,
            null, "Admin > Manage Grants & Status", List.of("KEY-W8-021")
        ));
        registerCommand(new DesktopCommandDefinition(
            "admin.issueServiceKey", "Issue / Revoke Scoped Service API Key", "admin.owner",
            StateTokenRole.ACTION_PRIMARY, "mc.icon.save-document", false, null,
            null, "Admin > Service API Keys", List.of("KEY-W8-022")
        ));
        registerCommand(new DesktopCommandDefinition(
            "admin.managePasskeys", "Manage WebAuthn Passkeys, OIDC Links & TOTP MFA", "company.admin",
            StateTokenRole.ACTION_SECONDARY, "mc.icon.details", false, null,
            null, "Admin > Passkeys, OIDC & TOTP", List.of("KEY-W8-023")
        ));
        registerCommand(new DesktopCommandDefinition(
            "admin.lockPeriod", "Lock / Soft-Lock / Reopen Fiscal Period or FY", "company.admin",
            StateTokenRole.ACTION_PRIMARY, "mc.icon.details", false, null,
            null, "Data > Fiscal Period Locks", List.of("KEY-W8-024")
        ));
        registerCommand(new DesktopCommandDefinition(
            "data.backup", "Create & Download Company Backup (.mcbak.zip)", "company.admin",
            StateTokenRole.ACTION_PRIMARY, "mc.icon.save-document", false, null,
            null, "Data > Backup Company Data", List.of("KEY-W8-025")
        ));
        registerCommand(new DesktopCommandDefinition(
            "data.restore", "Restore Company Backup (Step-Up Guarded)", "company.admin",
            StateTokenRole.ACTION_DANGER, "mc.icon.import", false, null,
            null, "Data > Restore Company Data", List.of("KEY-W8-026")
        ));
        registerCommand(new DesktopCommandDefinition(
            "data.splitFiscalYear", "Preview & Split Financial Year (Step-Up Guarded)", "company.admin",
            StateTokenRole.ACTION_PRIMARY, "mc.icon.details", false, null,
            null, "Data > Split Financial Year", List.of("KEY-W8-027")
        ));
        registerCommand(new DesktopCommandDefinition(
            "data.verifyCompany", "Verify Company Data Integrity & MC-AUDIT-2", "company.admin",
            StateTokenRole.ACTION_SECONDARY, "mc.icon.refresh", false, null,
            null, "Data > Verify Company Data", List.of("KEY-W8-028")
        ));
        registerCommand(new DesktopCommandDefinition(
            "data.repairCompany", "Repair / Rewrite Company Data (Non-Destructive)", "company.admin",
            StateTokenRole.ACTION_SECONDARY, "mc.icon.refresh", false, null,
            null, "Data > Repair Company Data", List.of("KEY-W8-029")
        ));
    }

    private record ActiveModalContext(
        String contextId,
        String locale,
        long generation,
        List<ModalActionSpec> actions,
        Set<Integer> heldAtOpenKeyCodes
    ) {
    }

    private record ScopedBindingTarget(
        JComponent container,
        Map<String, Runnable> handlers,
        Map<String, BooleanSupplier> enablementPredicates
    ) {
    }

    private final class ScopedCommandAction extends AbstractAction {
        private final String commandId;
        private final boolean mutation;
        private final BooleanSupplier enabledSupplier;
        private final Runnable handler;

        private ScopedCommandAction(
            String commandId,
            boolean mutation,
            BooleanSupplier enabledSupplier,
            Runnable handler
        ) {
            this.commandId = commandId;
            this.mutation = mutation;
            this.enabledSupplier = enabledSupplier;
            this.handler = handler;
        }

        @Override
        public void actionPerformed(ActionEvent event) {
            synchronized (DesktopCommandRegistry.this) {
                boolean allowedInsideModal = "editor.close".equals(commandId)
                    || "help.open".equals(commandId)
                    || "voucher.accept".equals(commandId)
                    || "voucher.deleteLine".equals(commandId);
                if (!modalStack.isEmpty() && !allowedInsideModal) {
                    return;
                }
                if (!enabledSupplier.getAsBoolean()) {
                    return;
                }
                Component focusOwner = event.getSource() instanceof Component comp ? comp : null;
                if (isInputConsumingComponent(focusOwner) && event.getActionCommand() != null
                    && event.getActionCommand().length() == 1) {
                    return;
                }
                if (mutation && modalStack.isEmpty()) {
                    if (inFlightMutationCommandId != null) {
                        return;
                    }
                    inFlightMutationCommandId = commandId;
                }
                handler.run();
            }
        }
    }
}
