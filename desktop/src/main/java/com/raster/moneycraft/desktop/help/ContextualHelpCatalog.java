package com.raster.moneycraft.desktop.help;

import com.raster.moneycraft.desktop.client.DesktopJcsCanonicalizer;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import tools.jackson.databind.JsonNode;

/**
 * Air-gapped contextual help catalogue and Escape-first help overlay state manager
 * covering HELP-110-001 through HELP-110-026 (Doc 50 §7, Doc 57, Swing Execution Prompt §6).
 */
public final class ContextualHelpCatalog {

    private static final String CATALOGUE_RESOURCE = "/help/contextual_help_catalogue.json";

    private final Map<String, HelpEntry> byHelpId = new LinkedHashMap<>();
    private final Map<String, HelpEntry> byContextKey = new LinkedHashMap<>();
    private final Map<String, HelpEntry> wave8ByHelpId = new LinkedHashMap<>();
    private final Map<String, HelpEntry> wave8ByContextKey = new LinkedHashMap<>();
    private HelpEntry activeOverlayEntry;
    private String returnControlName;

    public ContextualHelpCatalog() {
        loadBundledCatalogue();
        registerEntry(new HelpEntry(
            "HELP-110-026",
            "en-GB",
            "Keyboard shortcuts and function bar reference",
            "keyboardShortcuts",
            "Navigate MoneyCraft mouselessly using classic ERP chords (F1-F12, Alt+G Go To, Ctrl+G Switch To, Alt+F SmartFind, Ctrl+A Accept, and 6-layer Escape).",
            "Single-underline top menus use Alt+K/Y/Z/O/E/M/P. Voucher types use F4-F10, Alt+F5-F9, and Ctrl+F5-F9. "
                + "Inside modals, press bracketed [X] action letters in CHARACTER mode or qualified chords in MODIFIER mode. "
                + "Press Escape to unwind Help -> Dropdown -> Modal -> Alt+G Stack -> Gateway -> Dirty Guard.",
            "All users"
        ));
        registerEntry(new HelpEntry(
            "HELP-110-027",
            "en-GB",
            "Local printers, scales and barcode workflows",
            "localDevices",
            "Bind only admitted printer, serial scale and barcode profiles; spool acceptance is not physical paper completion.",
            "Reconcile any OUTCOME_UNKNOWN print attempt before requesting an audited DUPLICATE / REPRINT copy. "
                + "Activating an unframed keyboard-wedge barcode workflow suppresses character-only modal shortcuts.",
            "Native client operator"
        ));
        registerWave8Entry(new HelpEntry(
            "HELP-W8-001",
            "en-GB",
            "Native .1800 company migration and zero-variance proof",
            "migration1800",
            "Stage legacy .1800 binary directories or .zip archives strictly read-only without modifying source files or touching .lic files.",
            "Inspect the 6-metric Trial Balance proof and per-ledger variance diff before committing. "
                + "Atomic commit is hard-blocked unless variance equals exact 0.00 and writes MCA Edit Log version 1 (MIGRATE_IN) across all promoted masters and vouchers. "
                + "Press Ctrl+P to export the signed Migration Reconciliation PDF certificate.",
            "Company Admin / Installation Owner"
        ));
        registerWave8Entry(new HelpEntry(
            "HELP-W8-002",
            "en-GB",
            "7-step guided spreadsheet importer (.xlsx, .xls, .xlsm, .ods, .csv)",
            "spreadsheetWizard",
            "Upload spreadsheets, select sheet and header row, map columns with reusable templates, validate dry-run rows, and commit idempotently.",
            "Invalid Excel 1900-02-29 serial-60 leap dates are blocked during dry-run. "
                + "Workbooks containing formula cells require explicit cachedFormulaConsent acknowledgement; formulas and macros are never executed. "
                + "Downloaded Errors CSV and Reconciliation CSV neutralize leading =, +, -, @, tab, and CR characters.",
            "Voucher creator / Company Admin"
        ));
        registerWave8Entry(new HelpEntry(
            "HELP-W8-003",
            "en-GB",
            "Canonical XML <ENVELOPE>, JSONEx, import exceptions and sync rules",
            "xmlJsonExchange",
            "Exchange masters and vouchers using strict -Dr / +Cr sign law, XXE-hardened XML parsing, and string-encoded JSONEx decimals.",
            "DOCTYPE and ENTITY declarations are rejected automatically. "
                + "Resolve unresolved import exceptions from the Import Exceptions Queue or run deterministic branch synchronization rules via Alt+Z.",
            "Voucher creator / Company Admin"
        ));
        registerWave8Entry(new HelpEntry(
            "HELP-W8-004",
            "en-GB",
            "Visual extension workbench, FEEL/DMN sandbox and static .tdl importer",
            "extensionsTdl",
            "Author declarative MC-EXTENSION-PACKAGE-1 packages, encrypted SELECTED_PRIVATE custom fields, pure-BigDecimal FEEL/DMN rules, and read-only ODBC projections.",
            "Legacy .tdl files are analyzed statically and NEVER executed at runtime, generating a 5-disposition Functional Parity Matrix exportable as JSON, CSV, or PDF. "
                + "Packages transition DRAFT -> VALIDATED -> ACTIVE / SUSPENDED -> RETIRED (immutable history).",
            "Company Admin / Installation Owner"
        ));
        registerWave8Entry(new HelpEntry(
            "HELP-W8-005",
            "en-GB",
            "Admin console, RBAC, service API keys, period locks and Alt+Y data operations",
            "adminDataOps",
            "Manage Protected Authority principals, company RBAC grants, masked Service API Keys, Passkeys/OIDC/TOTP, Fiscal Period Locks, and Alt+Y Backup/Restore/Split/Verify/Repair.",
            "Service API Key plaintext secrets are revealed ONCE on issuance and masked thereafter. "
                + "Fiscal Period and Financial Year locks require If-Match ETag concurrency control and a mandatory reason (>= 5 characters). "
                + "Sensitive Restore, Split FY, Principal Suspend/Reset, Service Key, and Quarantine Recovery actions require fresh 5-minute password Step-Up verification.",
            "Company Admin / Auditor / Installation Owner"
        ));
    }

    public Map<String, HelpEntry> entriesById() {
        return Collections.unmodifiableMap(byHelpId);
    }

    public Optional<HelpEntry> findByHelpId(String helpId) {
        HelpEntry entry = byHelpId.get(helpId);
        if (entry == null) {
            entry = wave8ByHelpId.get(helpId);
        }
        return Optional.ofNullable(entry);
    }

    public Optional<HelpEntry> findByContextKey(String contextKey) {
        HelpEntry entry = byContextKey.get(contextKey);
        if (entry == null) {
            entry = wave8ByContextKey.get(contextKey);
        }
        return Optional.ofNullable(entry);
    }

    public Optional<HelpEntry> activeOverlayEntry() {
        return Optional.ofNullable(activeOverlayEntry);
    }

    public Optional<String> closeButtonAccessibleLabel() {
        if (activeOverlayEntry == null) {
            return Optional.empty();
        }
        String target = returnControlName == null || returnControlName.isBlank()
            ? activeOverlayEntry.title()
            : returnControlName;
        return Optional.of("Close help and return to " + target + ".");
    }

    public HelpEntry openHelpOverlay(String helpIdOrContextKey, String invokingControlName) {
        Objects.requireNonNull(helpIdOrContextKey, "helpIdOrContextKey must not be null");
        HelpEntry entry = byHelpId.get(helpIdOrContextKey);
        if (entry == null) {
            entry = byContextKey.get(helpIdOrContextKey);
        }
        if (entry == null) {
            entry = wave8ByHelpId.get(helpIdOrContextKey);
        }
        if (entry == null) {
            entry = wave8ByContextKey.get(helpIdOrContextKey);
        }
        if (entry == null) {
            throw new IllegalArgumentException("Unknown contextual help entry: " + helpIdOrContextKey);
        }
        this.activeOverlayEntry = entry;
        this.returnControlName = invokingControlName;
        return entry;
    }

    /**
     * Dismisses the topmost help overlay on Escape BEFORE any underlying financial dialog or
     * editor processes the keystroke (Doc 50 §7, HELP-A).
     *
     * @return true if an open help overlay consumed the Escape keystroke
     */
    public boolean dismissTopmostHelpOnEscape() {
        if (this.activeOverlayEntry != null) {
            this.activeOverlayEntry = null;
            this.returnControlName = null;
            return true;
        }
        return false;
    }

    private void registerEntry(HelpEntry entry) {
        byHelpId.put(entry.helpId(), entry);
        byContextKey.put(entry.contextKey(), entry);
    }

    private void registerWave8Entry(HelpEntry entry) {
        wave8ByHelpId.put(entry.helpId(), entry);
        wave8ByContextKey.put(entry.contextKey(), entry);
    }

    private void loadBundledCatalogue() {
        String rawJson = readCatalogueJson();
        DesktopJcsCanonicalizer canonicalizer = new DesktopJcsCanonicalizer();
        try {
            JsonNode root = canonicalizer.wireMapper().readTree(rawJson);
            JsonNode items = root.get("items");
            if (items == null || !items.isArray()) {
                throw new IllegalStateException("Contextual help catalogue missing items array.");
            }
            for (int i = 0; i < items.size(); i++) {
                JsonNode item = items.get(i);
                HelpEntry entry = new HelpEntry(
                    item.path("help_id").asString(),
                    item.path("locale").asString("en-GB"),
                    item.path("title").asString(),
                    item.path("context_key").asString(),
                    item.path("short_text").asString(),
                    item.path("instructions").asString(),
                    item.path("audience").asString("All users")
                );
                registerEntry(entry);
            }
        } catch (Exception ex) {
            throw new IllegalStateException("Failed parsing bundled contextual_help_catalogue.json", ex);
        }
    }

    private static String readCatalogueJson() {
        try (InputStream in = ContextualHelpCatalog.class.getResourceAsStream(CATALOGUE_RESOURCE)) {
            if (in != null) {
                return new String(in.readAllBytes(), StandardCharsets.UTF_8);
            }
            Path fallback = Path.of("desktop/src/main/resources/help/contextual_help_catalogue.json");
            if (Files.exists(fallback)) {
                return Files.readString(fallback, StandardCharsets.UTF_8);
            }
            throw new IllegalStateException("Missing bundled help catalogue: " + CATALOGUE_RESOURCE);
        } catch (IOException ex) {
            throw new IllegalStateException("Failed reading bundled help catalogue.", ex);
        }
    }

    public record HelpEntry(
        String helpId,
        String locale,
        String title,
        String contextKey,
        String shortText,
        String instructions,
        String audience
    ) {
        public HelpEntry {
            Objects.requireNonNull(helpId, "helpId must not be null");
            Objects.requireNonNull(locale, "locale must not be null");
            Objects.requireNonNull(title, "title must not be null");
            Objects.requireNonNull(contextKey, "contextKey must not be null");
            Objects.requireNonNull(shortText, "shortText must not be null");
            Objects.requireNonNull(instructions, "instructions must not be null");
            Objects.requireNonNull(audience, "audience must not be null");
        }
    }
}
