package com.raster.moneycraft.desktop.ui;

import com.raster.moneycraft.desktop.client.dto.BankingDtos;
import com.raster.moneycraft.desktop.client.dto.GovernmentVaultDtos;
import com.raster.moneycraft.desktop.client.dto.LedgerDto;
import java.awt.BorderLayout;
import java.awt.Dimension;
import java.awt.GridLayout;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import javax.swing.JCheckBox;
import javax.swing.JComboBox;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JPasswordField;
import javax.swing.JScrollPane;
import javax.swing.JTable;
import javax.swing.JTextField;
import javax.swing.table.DefaultTableModel;

/**
 * Dedicated Swing dialog body panels for the {@code SUPER_ADMIN} Connected Portals &amp; Connected
 * Banking Vault ({@code W7-SWG-009}, {@code W7-SWG-010}):
 * <ul>
 *   <li>5-minute Password Step-Up Auth Proof ({@code government.stepUp}) with immediate
 *       {@code Arrays.fill(chars, '\0')} buffer zeroing</li>
 *   <li>Closed-schema Integration Profile Editor ({@code government.profileEditor}) with
 *       Connected Banking {@code mappedBankLedgerId} binding ({@code government.bankLedgerLink})</li>
 *   <li>Write-only Tink AEAD Credential Staging / Rotation ({@code government.credentialStage})
 *       with non-secret version history table and guaranteed password wipe on submit/Esc</li>
 *   <li>Audited Profile Disable ({@code government.disableConfirm})</li>
 *   <li>Air-Gap-Safe Connected Banking Statement Pull &amp; Payout Staging</li>
 * </ul>
 */
public final class GovernmentVaultDialog {

    private GovernmentVaultDialog() {
    }

    // =========================================================================
    // 1. 5-Minute Step-Up Auth Proof Dialog (`government.stepUp`)
    // =========================================================================

    public static final class StepUpAuthPanel extends JPanel {
        private final String action;
        private final UUID targetProfileId;
        private final Long expectedRevision;
        private final JPasswordField passwordField;

        public StepUpAuthPanel(
            BrandSwingTheme theme,
            String action,
            UUID targetProfileId,
            Long expectedRevision,
            String summaryDescription
        ) {
            super(new GridLayout(0, 2, 8, 6));
            setBackground(BrandSwingTheme.WHITE);
            setPreferredSize(new Dimension(500, 170));
            this.action = action;
            this.targetProfileId = targetProfileId;
            this.expectedRevision = expectedRevision;
            this.passwordField = new JPasswordField(24);

            add(new JLabel("Protected Action:"));
            add(new JLabel(action + (summaryDescription != null ? " — " + summaryDescription : "")));
            add(new JLabel("Target Profile / Rev:"));
            add(new JLabel(targetProfileId != null
                ? targetProfileId.toString().substring(0, 8) + " (rev " + expectedRevision + ")"
                : "New Draft Profile (CREATE)"));
            add(new JLabel("SUPER_ADMIN Password:"));
            add(passwordField);
            add(new JLabel("Step-Up Proof TTL:"));
            add(new JLabel("5 minutes single-use (X-Step-Up-Proof)"));
        }

        public JPasswordField passwordField() {
            return passwordField;
        }

        public GovernmentVaultDtos.PasswordStepUpRequest consumeAndBuildRequest() {
            char[] raw = passwordField.getPassword();
            try {
                if (raw == null || raw.length == 0) {
                    throw new IllegalArgumentException("SUPER_ADMIN password is required for Step-Up verification.");
                }
                String pw = new String(raw);
                boolean isCreate = "CREATE".equalsIgnoreCase(action);
                return new GovernmentVaultDtos.PasswordStepUpRequest(
                    pw,
                    isCreate ? null : targetProfileId,
                    action,
                    isCreate ? null : expectedRevision
                );
            } finally {
                wipePasswordField(passwordField, raw);
            }
        }

        public void wipeSecrets() {
            wipePasswordField(passwordField, null);
        }
    }

    // =========================================================================
    // 2. Closed-Schema Integration Profile Editor & Bank Ledger Linker
    // =========================================================================

    public static final class ProfileEditorPanel extends JPanel {
        private final List<GovernmentVaultDtos.AdmittedProviderSchemaDto> providers;
        private final List<LedgerDto> bankLedgers;
        private final JComboBox<String> providerCombo;
        private final JComboBox<String> environmentCombo;
        private final JTextField profileCodeField;
        private final JTextField profileNameField;
        private final JTextField registrationRefField;
        private final JTextField consentRefField;
        private final JTextField certFingerprintField;
        private final JComboBox<String> mappedBankLedgerCombo;
        private final JLabel endpointLabel;

        public ProfileEditorPanel(
            BrandSwingTheme theme,
            List<GovernmentVaultDtos.AdmittedProviderSchemaDto> providers,
            List<LedgerDto> bankLedgers,
            GovernmentVaultDtos.GovernmentIntegrationProfileDto existing
        ) {
            super(new GridLayout(0, 2, 8, 5));
            setBackground(BrandSwingTheme.WHITE);
            setPreferredSize(new Dimension(620, 340));
            this.providers = providers == null ? List.of() : List.copyOf(providers);
            this.bankLedgers = bankLedgers == null ? List.of() : List.copyOf(bankLedgers);

            this.providerCombo = new JComboBox<>();
            int provIdx = 0;
            for (int i = 0; i < this.providers.size(); i++) {
                GovernmentVaultDtos.AdmittedProviderSchemaDto p = this.providers.get(i);
                providerCombo.addItem(p.providerCode() + " — " + p.displayName() + " [" + p.domainCategory() + "]");
                if (existing != null && p.providerCode().equalsIgnoreCase(existing.providerCode())) {
                    provIdx = i;
                }
            }
            if (providerCombo.getItemCount() > 0) {
                providerCombo.setSelectedIndex(provIdx);
            }

            this.environmentCombo = new JComboBox<>(new String[]{"SANDBOX", "PRODUCTION"});
            if (existing != null && existing.environment() != null) {
                environmentCombo.setSelectedItem(existing.environment());
            }
            this.profileCodeField = new JTextField(
                existing != null ? safe(existing.profileCode()) : "ICICI-CIB-SBX", 18
            );
            this.profileNameField = new JTextField(
                existing != null ? safe(existing.profileName()) : "Connected Banking Sandbox", 24
            );
            this.registrationRefField = new JTextField(
                existing != null ? safe(existing.registrationRef()) : "CORP-ICICI-001", 20
            );
            this.consentRefField = new JTextField(
                existing != null ? safe(existing.consentEvidenceRef()) : "BOARD-RES-2026-01", 22
            );
            this.certFingerprintField = new JTextField(
                existing != null ? safe(existing.certificateFingerprintSha256()) : "", 24
            );

            this.mappedBankLedgerCombo = new JComboBox<>();
            this.mappedBankLedgerCombo.addItem("-- None (Non-Banking Profile) --");
            int bankIdx = 0;
            for (int i = 0; i < this.bankLedgers.size(); i++) {
                LedgerDto bl = this.bankLedgers.get(i);
                mappedBankLedgerCombo.addItem(bl.name());
                if (existing != null && existing.mappedBankLedgerId() != null
                    && existing.mappedBankLedgerId().equals(bl.id())) {
                    bankIdx = i + 1;
                }
            }
            mappedBankLedgerCombo.setSelectedIndex(bankIdx);

            this.endpointLabel = new JLabel("-");
            this.endpointLabel.setFont(theme.identifierMonoFont(11));

            providerCombo.addActionListener(e -> syncProviderEndpoint());
            environmentCombo.addActionListener(e -> syncProviderEndpoint());

            add(new JLabel("Admitted Provider:"));
            add(providerCombo);
            add(new JLabel("Environment:"));
            add(environmentCombo);
            add(new JLabel("Closed Endpoint Profile ID:"));
            add(endpointLabel);
            add(new JLabel("Profile Code:"));
            add(profileCodeField);
            add(new JLabel("Profile Display Name:"));
            add(profileNameField);
            add(new JLabel("Registration Ref (GSTIN / PAN / Bank Corp ID):"));
            add(registrationRefField);
            add(new JLabel("Mapped Company Bank Ledger (Connected Banking):"));
            add(mappedBankLedgerCombo);
            add(new JLabel("Consent Evidence Ref:"));
            add(consentRefField);
            add(new JLabel("Certificate SHA-256 (optional):"));
            add(certFingerprintField);
            syncProviderEndpoint();
        }

        private void syncProviderEndpoint() {
            GovernmentVaultDtos.AdmittedProviderSchemaDto sel = selectedProvider();
            if (sel == null) {
                endpointLabel.setText("-");
                mappedBankLedgerCombo.setEnabled(true);
                return;
            }
            boolean prod = "PRODUCTION".equalsIgnoreCase(String.valueOf(environmentCombo.getSelectedItem()));
            endpointLabel.setText(prod ? safe(sel.productionEndpointProfileId()) : safe(sel.sandboxEndpointProfileId()));
            boolean isBank = "CONNECTED_BANKING".equalsIgnoreCase(sel.domainCategory());
            mappedBankLedgerCombo.setEnabled(isBank);
            if (isBank && mappedBankLedgerCombo.getSelectedIndex() == 0 && !bankLedgers.isEmpty()) {
                mappedBankLedgerCombo.setSelectedIndex(1);
            }
        }

        public GovernmentVaultDtos.AdmittedProviderSchemaDto selectedProvider() {
            int idx = providerCombo.getSelectedIndex();
            return (idx >= 0 && idx < providers.size()) ? providers.get(idx) : null;
        }

        public JComboBox<String> providerCombo() {
            return providerCombo;
        }

        public JComboBox<String> environmentCombo() {
            return environmentCombo;
        }

        public JComboBox<String> mappedBankLedgerCombo() {
            return mappedBankLedgerCombo;
        }

        public JTextField profileCodeField() {
            return profileCodeField;
        }

        public JTextField profileNameField() {
            return profileNameField;
        }

        public JTextField registrationRefField() {
            return registrationRefField;
        }

        public Map<String, Object> buildClosedUpsertPayload(UUID companyId) {
            GovernmentVaultDtos.AdmittedProviderSchemaDto prov = selectedProvider();
            if (prov == null) {
                throw new IllegalArgumentException("Select an admitted provider schema.");
            }
            String env = String.valueOf(environmentCombo.getSelectedItem());
            String endpointId = "PRODUCTION".equalsIgnoreCase(env)
                ? prov.productionEndpointProfileId()
                : prov.sandboxEndpointProfileId();
            Map<String, Object> body = new LinkedHashMap<>();
            body.put("profileCode", safe(profileCodeField.getText()));
            body.put("profileName", safe(profileNameField.getText()));
            body.put("providerCode", prov.providerCode());
            body.put("endpointProfileId", endpointId);
            body.put("domainCategory", prov.domainCategory());
            body.put("environment", env);
            body.put("companyId", companyId.toString());
            body.put("registrationKind", prov.registrationKind());
            body.put("registrationRef", safe(registrationRefField.getText()));
            body.put("allowedOperationIds", new ArrayList<>(prov.allowedOperations()));
            String consent = safe(consentRefField.getText());
            if (!consent.isEmpty()) {
                body.put("consentEvidenceRef", consent);
            }
            String cert = safe(certFingerprintField.getText());
            if (!cert.isEmpty()) {
                body.put("certificateFingerprintSha256", cert);
            }
            if ("CONNECTED_BANKING".equalsIgnoreCase(prov.domainCategory())) {
                int bankIdx = mappedBankLedgerCombo.getSelectedIndex();
                if (bankIdx > 0 && bankIdx - 1 < bankLedgers.size()) {
                    body.put("mappedBankLedgerId", bankLedgers.get(bankIdx - 1).id().toString());
                }
            }
            return body;
        }
    }

    // =========================================================================
    // 3. Write-Only Tink AEAD Credential Stage / Rotate & Non-Secret Version History
    // =========================================================================

    public static final class CredentialStagePanel extends JPanel {
        private final boolean rotateMode;
        private final Map<String, JPasswordField> slotFields = new LinkedHashMap<>();
        private final JCheckBox retirePriorCheck;
        private final DefaultTableModel historyModel;

        public CredentialStagePanel(
            BrandSwingTheme theme,
            GovernmentVaultDtos.GovernmentIntegrationProfileDto profile,
            GovernmentVaultDtos.AdmittedProviderSchemaDto providerSchema,
            List<GovernmentVaultDtos.CredentialVersionHistoryDto> versionHistory,
            boolean rotateMode
        ) {
            super(new BorderLayout(8, 8));
            setBackground(BrandSwingTheme.WHITE);
            setPreferredSize(new Dimension(660, 420));
            this.rotateMode = rotateMode;

            JLabel hdr = new JLabel(
                (rotateMode ? "Rotate" : "Stage") + " Write-Only Tink AES256-GCM Credentials — "
                    + safe(profile.profileCode()) + " [" + safe(profile.environment()) + "]"
            );
            hdr.setFont(theme.headingFont(13));
            add(hdr, BorderLayout.NORTH);

            JPanel slotsPanel = new JPanel(new GridLayout(0, 2, 8, 5));
            slotsPanel.setBackground(BrandSwingTheme.WHITE);
            List<GovernmentVaultDtos.CredentialSlotSchemaDto> schemaSlots = providerSchema != null
                && !providerSchema.credentialSlots().isEmpty()
                ? providerSchema.credentialSlots()
                : List.of(
                    new GovernmentVaultDtos.CredentialSlotSchemaDto("clientId", "Client ID", "SECRET", 128, true, ""),
                    new GovernmentVaultDtos.CredentialSlotSchemaDto("clientSecret", "Client Secret", "SECRET", 256, true, "")
                );

            for (GovernmentVaultDtos.CredentialSlotSchemaDto slot : schemaSlots) {
                String existingStatus = profile.credentialSlots().stream()
                    .filter(m -> slot.slotKey().equals(m.slotKey()))
                    .map(GovernmentVaultDtos.CredentialSlotMetadataDto::status)
                    .findFirst()
                    .orElse("MISSING");
                JPasswordField pf = new JPasswordField(22);
                slotFields.put(slot.slotKey(), pf);
                slotsPanel.add(new JLabel(slot.label() + " (" + existingStatus + "):"));
                slotsPanel.add(pf);
            }
            this.retirePriorCheck = new JCheckBox("Retire Prior Credential Revision on Rotation", rotateMode);
            this.retirePriorCheck.setBackground(BrandSwingTheme.WHITE);
            slotsPanel.add(new JLabel("Rotation Mode:"));
            slotsPanel.add(retirePriorCheck);

            this.historyModel = new DefaultTableModel(
                new String[]{"Revision", "State", "Slots (Metadata Only)", "Staged By", "Staged At"},
                0
            );
            if (versionHistory != null) {
                for (GovernmentVaultDtos.CredentialVersionHistoryDto v : versionHistory) {
                    historyModel.addRow(new Object[]{
                        safe(v.credentialRevision()),
                        safe(v.state()),
                        v.slotCount() + " (" + String.join(", ", v.slotKeys()) + ")",
                        safe(v.stagedBy()),
                        v.stagedAt() != null ? v.stagedAt().toString() : "-"
                    });
                }
            }
            JTable historyTable = new JTable(historyModel);
            historyTable.setFont(theme.identifierMonoFont(11));
            historyTable.setRowHeight(20);

            JPanel center = new JPanel(new BorderLayout(6, 6));
            center.setBackground(BrandSwingTheme.WHITE);
            center.add(slotsPanel, BorderLayout.NORTH);
            center.add(new JScrollPane(historyTable), BorderLayout.CENTER);
            add(center, BorderLayout.CENTER);
        }

        public Map<String, JPasswordField> slotFields() {
            return slotFields;
        }

        public DefaultTableModel historyModel() {
            return historyModel;
        }

        public Map<String, Object> consumeAndBuildPayload(long expectedRevision) {
            Map<String, String> slots = new LinkedHashMap<>();
            try {
                for (Map.Entry<String, JPasswordField> entry : slotFields.entrySet()) {
                    char[] raw = entry.getValue().getPassword();
                    try {
                        if (raw != null && raw.length > 0) {
                            slots.put(entry.getKey(), new String(raw));
                        }
                    } finally {
                        wipePasswordField(entry.getValue(), raw);
                    }
                }
                if (slots.isEmpty()) {
                    throw new IllegalArgumentException("Enter at least one write-only credential slot value.");
                }
                Map<String, Object> body = new LinkedHashMap<>();
                body.put("slots", slots);
                body.put("expectedRevision", expectedRevision);
                body.put("action", rotateMode ? "ROTATE" : "STAGE_CREDENTIAL");
                body.put("retirePriorRevision", retirePriorCheck.isSelected());
                return body;
            } finally {
                wipeSecrets();
            }
        }

        public void wipeSecrets() {
            for (JPasswordField pf : slotFields.values()) {
                wipePasswordField(pf, null);
            }
        }
    }

    // =========================================================================
    // 4. Audited Profile Disable Dialog (`government.disableConfirm`)
    // =========================================================================

    public static final class DisableProfilePanel extends JPanel {
        private final JComboBox<String> reasonCodeCombo;
        private final JTextField reconciliationNoteField;
        private final JCheckBox revokeActiveCheck;

        public DisableProfilePanel(BrandSwingTheme theme, GovernmentVaultDtos.GovernmentIntegrationProfileDto profile) {
            super(new GridLayout(0, 2, 8, 6));
            setBackground(BrandSwingTheme.WHITE);
            setPreferredSize(new Dimension(520, 180));

            this.reasonCodeCombo = new JComboBox<>(new String[]{
                "ROTATION_MAINTENANCE", "CONSENT_REVOKED", "SUSPECTED_COMPROMISE",
                "PROVIDER_OUTAGE", "DECOMMISSIONED"
            });
            this.reconciliationNoteField = new JTextField("Audited disable by SUPER_ADMIN", 26);
            this.revokeActiveCheck = new JCheckBox("Revoke Active Credential Version", true);
            this.revokeActiveCheck.setBackground(BrandSwingTheme.WHITE);

            add(new JLabel("Target Profile:"));
            add(new JLabel(safe(profile.profileCode()) + " [" + safe(profile.environment()) + "]"));
            add(new JLabel("Reason Code:"));
            add(reasonCodeCombo);
            add(new JLabel("Reconciliation Note:"));
            add(reconciliationNoteField);
            add(new JLabel("Credential Custody:"));
            add(revokeActiveCheck);
        }

        public Map<String, Object> buildPayload(long expectedRevision) {
            Map<String, Object> body = new LinkedHashMap<>();
            body.put("reasonCode", String.valueOf(reasonCodeCombo.getSelectedItem()));
            body.put("reconciliationNote", safe(reconciliationNoteField.getText()));
            body.put("revokeActiveCredential", revokeActiveCheck.isSelected());
            body.put("expectedRevision", expectedRevision);
            return body;
        }
    }

    // =========================================================================
    // 5. Connected Banking Statement Pull & Payout Staging Dialogs
    // =========================================================================

    public static final class ConnectedBankStatementPullPanel extends JPanel {
        private final JTextField fromDateField;
        private final JTextField toDateField;

        public ConnectedBankStatementPullPanel(
            BrandSwingTheme theme,
            GovernmentVaultDtos.GovernmentIntegrationProfileDto profile,
            LocalDate defaultFrom,
            LocalDate defaultTo
        ) {
            super(new GridLayout(0, 2, 8, 6));
            setBackground(BrandSwingTheme.WHITE);
            setPreferredSize(new Dimension(480, 150));

            this.fromDateField = new JTextField(defaultFrom != null ? defaultFrom.toString() : "2026-04-01", 12);
            this.toDateField = new JTextField(defaultTo != null ? defaultTo.toString() : "2026-04-30", 12);

            add(new JLabel("Connected Bank Profile:"));
            add(new JLabel(safe(profile.providerCode()) + " -> " + safe(profile.mappedBankLedgerName())));
            add(new JLabel("From Date (YYYY-MM-DD):"));
            add(fromDateField);
            add(new JLabel("To Date (YYYY-MM-DD):"));
            add(toDateField);
            add(new JLabel("Air-Gap Safeguard:"));
            add(new JLabel("SANDBOX simulates; PRODUCTION fails closed if SPI disabled"));
        }

        public BankingDtos.ConnectedBankStatementPullRequest buildRequest() {
            return new BankingDtos.ConnectedBankStatementPullRequest(
                LocalDate.parse(fromDateField.getText().trim()),
                LocalDate.parse(toDateField.getText().trim()),
                null
            );
        }
    }

    public static final class ConnectedBankPayoutPanel extends JPanel {
        private final JTextField beneficiaryNameField;
        private final JPasswordField beneficiaryAccountField;
        private final JTextField beneficiaryIfscField;
        private final JComboBox<String> transferModeCombo;
        private final JTextField amountField;
        private final JTextField remarksField;
        private final JCheckBox dispatchLiveCheck;

        public ConnectedBankPayoutPanel(
            BrandSwingTheme theme,
            GovernmentVaultDtos.GovernmentIntegrationProfileDto profile
        ) {
            super(new GridLayout(0, 2, 8, 5));
            setBackground(BrandSwingTheme.WHITE);
            setPreferredSize(new Dimension(540, 260));

            this.beneficiaryNameField = new JTextField("", 22);
            this.beneficiaryAccountField = new JPasswordField(20);
            this.beneficiaryIfscField = new JTextField("HDFC0001234", 14);
            this.beneficiaryIfscField.setFont(theme.identifierMonoFont(12));
            this.transferModeCombo = new JComboBox<>(new String[]{"NEFT", "RTGS", "IMPS", "UPI"});
            this.amountField = new JTextField("10000.00", 12);
            this.amountField.setFont(theme.amountFont(12));
            this.remarksField = new JTextField("Vendor payout instruction", 24);
            this.dispatchLiveCheck = new JCheckBox("Live Dispatch (Blocked when Air-Gapped)", false);
            this.dispatchLiveCheck.setBackground(BrandSwingTheme.WHITE);

            add(new JLabel("Connected Bank Profile:"));
            add(new JLabel(safe(profile.providerCode()) + " [" + safe(profile.environment()) + "]"));
            add(new JLabel("Beneficiary Name:"));
            add(beneficiaryNameField);
            add(new JLabel("Beneficiary Account No (Write-Only):"));
            add(beneficiaryAccountField);
            add(new JLabel("Beneficiary IFSC:"));
            add(beneficiaryIfscField);
            add(new JLabel("Transfer Mode:"));
            add(transferModeCombo);
            add(new JLabel("Amount (\u20B9 Exact BigDecimal):"));
            add(amountField);
            add(new JLabel("Remarks:"));
            add(remarksField);
            add(new JLabel("Dispatch Mode:"));
            add(dispatchLiveCheck);
        }

        public JTextField beneficiaryNameField() {
            return beneficiaryNameField;
        }

        public JPasswordField beneficiaryAccountField() {
            return beneficiaryAccountField;
        }

        public JTextField beneficiaryIfscField() {
            return beneficiaryIfscField;
        }

        public JTextField amountField() {
            return amountField;
        }

        public BankingDtos.StageConnectedBankPayoutRequest consumeAndBuildRequest() {
            char[] acct = beneficiaryAccountField.getPassword();
            try {
                String acctStr = acct == null ? "" : new String(acct).trim();
                if (acctStr.length() < 4) {
                    throw new IllegalArgumentException("Beneficiary account number is required.");
                }
                BigDecimal amt = BankingReportRenderer.parseDec(amountField.getText());
                if (amt.compareTo(BigDecimal.ZERO) <= 0) {
                    throw new IllegalArgumentException("Payout amount must be > 0.00.");
                }
                return new BankingDtos.StageConnectedBankPayoutRequest(
                    null,
                    safe(beneficiaryNameField.getText()),
                    acctStr,
                    safe(beneficiaryIfscField.getText()).toUpperCase(java.util.Locale.ROOT),
                    String.valueOf(transferModeCombo.getSelectedItem()),
                    amt.toPlainString(),
                    safe(remarksField.getText()),
                    dispatchLiveCheck.isSelected()
                );
            } finally {
                wipePasswordField(beneficiaryAccountField, acct);
            }
        }

        public void wipeSecrets() {
            wipePasswordField(beneficiaryAccountField, null);
        }
    }

    private static void wipePasswordField(JPasswordField field, char[] buffer) {
        if (buffer != null) {
            Arrays.fill(buffer, '\0');
        }
        if (field != null) {
            char[] remaining = field.getPassword();
            if (remaining != null) {
                Arrays.fill(remaining, '\0');
            }
            field.setText("");
        }
    }

    private static String safe(String raw) {
        return raw == null ? "" : raw.trim();
    }
}
