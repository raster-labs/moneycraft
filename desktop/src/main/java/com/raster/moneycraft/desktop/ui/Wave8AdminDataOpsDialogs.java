package com.raster.moneycraft.desktop.ui;

import com.raster.moneycraft.desktop.client.dto.Wave8AdminDataOpsDtos;
import com.raster.moneycraft.desktop.keyboard.StateTokenRole;
import java.awt.BorderLayout;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.GraphicsEnvironment;
import java.awt.GridLayout;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.Arrays;
import java.util.Base64;
import java.util.List;
import java.util.UUID;
import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JComboBox;
import javax.swing.JFileChooser;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JPasswordField;
import javax.swing.JScrollPane;
import javax.swing.JTextArea;
import javax.swing.JTextField;
import javax.swing.filechooser.FileNameExtensionFilter;

/**
 * Interactive Swing dialog body panels for Wave 8 Admin Console (Principals, RBAC Grants,
 * {@code SUPER_ADMIN}, Scoped Service API Keys with One-Time Plaintext Reveal, Passkeys/OIDC/TOTP),
 * Wave 8 Password Step-Up Auth, Fiscal Year &amp; Period Locks ({@code If-Match} + mandatory
 * {@code reason >= 5}), and {@code Alt+Y} Company Data Operations (Backup, Restore, Split Financial
 * Year, Safe Repair) ({@code W8-SWG-005}).
 *
 * <p>Every {@link JPasswordField} consumer zeroes its {@code char[]} buffer immediately via
 * {@link Arrays#fill(char[], char)} and clears the Swing field inside a {@code finally} block.
 */
public final class Wave8AdminDataOpsDialogs {

    private Wave8AdminDataOpsDialogs() {
    }

    public static void wipePasswordBuffer(JPasswordField field, char[] buffer) {
        if (buffer != null) {
            Arrays.fill(buffer, '\0');
        }
        if (field != null) {
            field.setText("");
        }
    }

    // =========================================================================
    // 1. Wave 8 Step-Up Auth Proof Dialog (targetProfileId = null + targetResourceRef)
    // =========================================================================

    public static final class Wave8StepUpAuthPanel extends JPanel {
        private final String action;
        private final String targetResourceRef;
        private final JPasswordField passwordField;
        private volatile boolean lastBufferZeroed;

        public Wave8StepUpAuthPanel(
            BrandSwingTheme theme,
            String action,
            String targetResourceRef,
            String summaryDescription
        ) {
            super(new GridLayout(0, 2, 8, 6));
            setBackground(BrandSwingTheme.WHITE);
            setPreferredSize(new Dimension(520, 170));
            this.action = action;
            this.targetResourceRef = targetResourceRef;
            this.passwordField = new JPasswordField(24);

            add(new JLabel("Protected Action:"));
            add(new JLabel(action + (summaryDescription != null ? " — " + summaryDescription : "")));
            add(new JLabel("Target Resource:"));
            add(new JLabel(targetResourceRef != null ? targetResourceRef : "(installation / active company)"));
            add(new JLabel("Operator Password:"));
            add(passwordField);
            add(new JLabel("Step-Up Proof Policy:"));
            add(new JLabel("5-min single-use (X-MoneyCraft-StepUp-Token), char[] zeroed immediately"));
        }

        public JPasswordField passwordField() {
            return passwordField;
        }

        public boolean wasLastBufferZeroed() {
            return lastBufferZeroed;
        }

        public Wave8AdminDataOpsDtos.Wave8StepUpRequest consumeAndBuildRequest() {
            char[] raw = passwordField.getPassword();
            try {
                if (raw == null || raw.length == 0) {
                    throw new IllegalArgumentException("Password is required for Step-Up verification.");
                }
                String pw = new String(raw);
                return Wave8AdminDataOpsDtos.Wave8StepUpRequest.forResource(pw, action, targetResourceRef);
            } finally {
                wipePasswordBuffer(passwordField, raw);
                this.lastBufferZeroed = raw == null || allZero(raw);
            }
        }

        public void wipeSecrets() {
            wipePasswordBuffer(passwordField, null);
        }
    }

    // =========================================================================
    // 2. Principal Create, Status / Password Reset & Grants Panels (`admin.principals`)
    // =========================================================================

    public static final class CreatePrincipalPanel extends JPanel {
        private final JTextField usernameField;
        private final JTextField displayNameField;
        private final JTextField emailField;
        private final JPasswordField passwordField;
        private final JComboBox<String> systemRoleCombo;

        public CreatePrincipalPanel(BrandSwingTheme theme) {
            super(new GridLayout(0, 2, 8, 6));
            setBackground(BrandSwingTheme.WHITE);
            setPreferredSize(new Dimension(520, 220));
            this.usernameField = new JTextField("", 20);
            this.displayNameField = new JTextField("", 24);
            this.emailField = new JTextField("", 24);
            this.passwordField = new JPasswordField(22);
            this.systemRoleCombo = new JComboBox<>(new String[]{
                "NONE", "SYSTEM_OPERATOR", "SECURITY_AUDITOR", "INSTALLATION_OWNER"
            });

            add(new JLabel("Username:"));
            add(usernameField);
            add(new JLabel("Display Name:"));
            add(displayNameField);
            add(new JLabel("Email (Optional):"));
            add(emailField);
            add(new JLabel("Initial Password (>= 12 chars):"));
            add(passwordField);
            add(new JLabel("System Role:"));
            add(systemRoleCombo);
        }

        public JTextField usernameField() {
            return usernameField;
        }

        public JTextField displayNameField() {
            return displayNameField;
        }

        public JPasswordField passwordField() {
            return passwordField;
        }

        public Wave8AdminDataOpsDtos.CreatePrincipalRequest consumeAndBuildRequest() {
            char[] raw = passwordField.getPassword();
            try {
                if (usernameField.getText().isBlank() || displayNameField.getText().isBlank()) {
                    throw new IllegalArgumentException("Username and display name are required.");
                }
                if (raw == null || raw.length < 12) {
                    throw new IllegalArgumentException("Password must be at least 12 characters.");
                }
                String role = String.valueOf(systemRoleCombo.getSelectedItem());
                List<String> roles = "NONE".equals(role) ? List.of() : List.of(role);
                return new Wave8AdminDataOpsDtos.CreatePrincipalRequest(
                    usernameField.getText().trim(),
                    displayNameField.getText().trim(),
                    emailField.getText().isBlank() ? null : emailField.getText().trim(),
                    new String(raw),
                    roles
                );
            } finally {
                wipePasswordBuffer(passwordField, raw);
            }
        }
    }

    public static final class PrincipalStatusAndResetPanel extends JPanel {
        private final boolean passwordResetMode;
        private final JComboBox<String> statusCombo;
        private final JPasswordField newPasswordField;
        private final JCheckBox mustChangeCheck;
        private final JTextField reasonField;

        public PrincipalStatusAndResetPanel(
            BrandSwingTheme theme,
            Wave8AdminDataOpsDtos.AdminPrincipalRecordDto target,
            boolean passwordResetMode
        ) {
            super(new GridLayout(0, 2, 8, 6));
            setBackground(BrandSwingTheme.WHITE);
            setPreferredSize(new Dimension(520, 190));
            this.passwordResetMode = passwordResetMode;
            this.statusCombo = new JComboBox<>(new String[]{"ENABLED", "DISABLED", "LOCKED"});
            if (target != null) {
                statusCombo.setSelectedItem(target.effectiveStatus());
            }
            this.newPasswordField = new JPasswordField(22);
            this.mustChangeCheck = new JCheckBox("Require password change on next login", true);
            this.mustChangeCheck.setBackground(BrandSwingTheme.WHITE);
            this.reasonField = new JTextField("", 26);

            add(new JLabel("Target Principal:"));
            add(new JLabel(target != null ? target.displayName() + " (" + target.username() + ")" : "-"));
            if (passwordResetMode) {
                add(new JLabel("New Password (>= 12 chars):"));
                add(newPasswordField);
                add(new JLabel("Rotation Policy:"));
                add(mustChangeCheck);
            } else {
                add(new JLabel("Target Status:"));
                add(statusCombo);
            }
            add(new JLabel("Audit Reason (>= 5 chars):"));
            add(reasonField);
        }

        public JComboBox<String> statusCombo() {
            return statusCombo;
        }

        public JPasswordField newPasswordField() {
            return newPasswordField;
        }

        public JTextField reasonField() {
            return reasonField;
        }

        public boolean isPasswordResetMode() {
            return passwordResetMode;
        }

        public Wave8AdminDataOpsDtos.UpdatePrincipalStatusRequest buildStatusRequest() {
            String reason = reasonField.getText().trim();
            if (reason.length() < 5) {
                throw new IllegalArgumentException("Audit reason (>= 5 chars) is required.");
            }
            return new Wave8AdminDataOpsDtos.UpdatePrincipalStatusRequest(
                String.valueOf(statusCombo.getSelectedItem()),
                reason
            );
        }

        public Wave8AdminDataOpsDtos.ResetPrincipalPasswordRequest consumeAndBuildResetRequest() {
            char[] raw = newPasswordField.getPassword();
            try {
                if (raw == null || raw.length < 12) {
                    throw new IllegalArgumentException("New password must be at least 12 characters.");
                }
                String reason = reasonField.getText().trim();
                if (reason.length() < 5) {
                    throw new IllegalArgumentException("Audit reason (>= 5 chars) is required.");
                }
                return new Wave8AdminDataOpsDtos.ResetPrincipalPasswordRequest(
                    new String(raw),
                    mustChangeCheck.isSelected(),
                    reason
                );
            } finally {
                wipePasswordBuffer(newPasswordField, raw);
            }
        }
    }

    public static final class ManagePrincipalGrantsPanel extends JPanel {
        private final JComboBox<String> roleCombo;
        private final JTextField backdatedDaysField;
        private final JCheckBox exportPermittedCheck;
        private final JCheckBox superAdminCheck;
        private final JTextField reasonField;

        public ManagePrincipalGrantsPanel(
            BrandSwingTheme theme,
            Wave8AdminDataOpsDtos.AdminPrincipalRecordDto target,
            UUID activeCompanyId
        ) {
            super(new GridLayout(0, 2, 8, 6));
            setBackground(BrandSwingTheme.WHITE);
            setPreferredSize(new Dimension(540, 230));

            this.roleCombo = new JComboBox<>(new String[]{
                "COMPANY_ADMIN",
                "AUDITOR_APPROVER",
                "SENIOR_ACCOUNTANT",
                "DATA_ENTRY_OPERATOR",
                "INVENTORY_CLERK",
                "READ_ONLY_VIEWER"
            });
            this.backdatedDaysField = new JTextField("30", 8);
            this.exportPermittedCheck = new JCheckBox("Export Permitted", true);
            this.exportPermittedCheck.setBackground(BrandSwingTheme.WHITE);
            this.superAdminCheck = new JCheckBox(
                "Installation SUPER_ADMIN Designation", target != null && target.superAdmin()
            );
            this.superAdminCheck.setBackground(BrandSwingTheme.WHITE);
            this.reasonField = new JTextField("Role governance update", 24);

            add(new JLabel("Principal:"));
            add(new JLabel(target != null ? target.displayName() + " (" + target.username() + ")" : "-"));
            add(new JLabel("Active Company ID:"));
            add(new JLabel(activeCompanyId != null ? activeCompanyId.toString() : "No active company"));
            add(new JLabel("MoneyCraft Company Role:"));
            add(roleCombo);
            add(new JLabel("Backdated Days Limit (blank = unlimited):"));
            add(backdatedDaysField);
            add(exportPermittedCheck);
            add(superAdminCheck);
            add(new JLabel("Governance Reason:"));
            add(reasonField);
        }

        public JComboBox<String> roleCombo() {
            return roleCombo;
        }

        public JCheckBox superAdminCheck() {
            return superAdminCheck;
        }

        public String reasonText() {
            return reasonField.getText().trim();
        }

        public Wave8AdminDataOpsDtos.AssignCompanyGrantRequest buildGrantRequest(UUID companyId) {
            Integer days = null;
            if (!backdatedDaysField.getText().isBlank()) {
                days = Integer.parseInt(backdatedDaysField.getText().trim());
            }
            return new Wave8AdminDataOpsDtos.AssignCompanyGrantRequest(
                companyId,
                String.valueOf(roleCombo.getSelectedItem()),
                List.of(),
                List.of(),
                days,
                exportPermittedCheck.isSelected()
            );
        }
    }

    // =========================================================================
    // 3. Service API Keys Issue + One-Time Plaintext Reveal (`admin.serviceKeys`)
    // =========================================================================

    public static final class IssueServiceKeyPanel extends JPanel {
        private final JTextField labelField;
        private final JTextField scopesField;
        private final JTextField endpointsField;
        private final JTextField expiresDaysField;

        public IssueServiceKeyPanel(BrandSwingTheme theme) {
            super(new GridLayout(0, 2, 8, 6));
            setBackground(BrandSwingTheme.WHITE);
            setPreferredSize(new Dimension(540, 200));

            this.labelField = new JTextField("ERP Integration Read-Only Key", 24);
            this.scopesField = new JTextField("report.read, exchange.export", 26);
            this.endpointsField = new JTextField("/api/v1/companies/*/reports/*", 26);
            this.expiresDaysField = new JTextField("90", 8);

            add(new JLabel("Service Key Label:"));
            add(labelField);
            add(new JLabel("Scopes (comma-separated):"));
            add(scopesField);
            add(new JLabel("Endpoint Allowlist (comma-separated):"));
            add(endpointsField);
            add(new JLabel("Expires In Days (1..365):"));
            add(expiresDaysField);
        }

        public JTextField labelField() {
            return labelField;
        }

        public JTextField scopesField() {
            return scopesField;
        }

        public JTextField endpointsField() {
            return endpointsField;
        }

        public Wave8AdminDataOpsDtos.CreateServiceKeyRequest buildRequest(UUID activeCompanyId) {
            if (labelField.getText().isBlank()) {
                throw new IllegalArgumentException("Service key label is required.");
            }
            int days = 90;
            try {
                days = Math.max(1, Math.min(365, Integer.parseInt(expiresDaysField.getText().trim())));
            } catch (NumberFormatException ignored) {
                days = 90;
            }
            List<String> scopes = parseComma(scopesField.getText());
            List<String> endpoints = parseComma(endpointsField.getText());
            List<UUID> companies = activeCompanyId == null ? List.of() : List.of(activeCompanyId);
            return new Wave8AdminDataOpsDtos.CreateServiceKeyRequest(
                labelField.getText().trim(),
                companies,
                endpoints,
                null,
                scopes,
                days
            );
        }
    }

    public static final class OneTimeSecretRevealPanel extends JPanel {
        private final JTextField secretField;

        public OneTimeSecretRevealPanel(
            BrandSwingTheme theme,
            Wave8AdminDataOpsDtos.CreatedServiceKeyResponse created
        ) {
            super(new BorderLayout(8, 8));
            setBackground(BrandSwingTheme.WHITE);
            setPreferredSize(new Dimension(580, 170));

            JLabel warn = new JLabel(
                "COPY NOW — Plaintext Service API Key is displayed EXACTLY ONCE and never retrievable again!"
            );
            warn.setFont(theme.headingFont(12));
            warn.setForeground(BrandSwingTheme.ERROR);

            this.secretField = new JTextField(created.effectivePlaintextKey(), 44);
            this.secretField.setEditable(false);
            this.secretField.setFont(theme.identifierMonoFont(13));

            JPanel info = new JPanel(new GridLayout(0, 2, 6, 4));
            info.setBackground(BrandSwingTheme.WHITE);
            info.add(new JLabel("Key Label:"));
            info.add(new JLabel(created.label()));
            info.add(new JLabel("Masked Directory Prefix:"));
            info.add(new JLabel(created.keyPrefix() + "****"));
            info.add(new JLabel("Expires At:"));
            info.add(new JLabel(created.expiresAt() != null ? created.expiresAt().toString() : "Default"));

            add(warn, BorderLayout.NORTH);
            add(secretField, BorderLayout.CENTER);
            add(info, BorderLayout.SOUTH);
        }

        public JTextField secretField() {
            return secretField;
        }

        public void clearSecretDisplay() {
            secretField.setText("");
        }
    }

    // =========================================================================
    // 4. OIDC Link & TOTP MFA Dialog (`admin.serviceKeys`)
    // =========================================================================

    public static final class TotpMfaPanel extends JPanel {
        private final JTextField labelField;
        private final JTextField totpCodeField;
        private final JTextArea enrollOutputArea;
        private UUID pendingFactorId;

        public TotpMfaPanel(
            BrandSwingTheme theme,
            Wave8AdminDataOpsDtos.TotpStatusDto status,
            Runnable onEnroll,
            Runnable onVerify,
            Runnable onDisable
        ) {
            super(new BorderLayout(8, 8));
            setBackground(BrandSwingTheme.WHITE);
            setPreferredSize(new Dimension(560, 280));
            this.pendingFactorId = status != null ? status.factorId() : null;
            this.labelField = new JTextField(
                status != null && status.label() != null ? status.label() : "Authenticator App", 22
            );
            this.totpCodeField = new JTextField("", 10);
            this.totpCodeField.setFont(theme.identifierMonoFont(14));
            this.enrollOutputArea = new JTextArea(
                status != null && status.enrolled()
                    ? "Status: ENROLLED (" + status.state() + "), Recovery codes remaining: "
                        + status.remainingRecoveryCodes()
                    : "Status: NOT ENROLLED. Click Enroll TOTP to generate otpauth:// URI & recovery codes.",
                5, 46
            );
            this.enrollOutputArea.setEditable(false);
            this.enrollOutputArea.setFont(theme.identifierMonoFont(12));

            JPanel form = new JPanel(new GridLayout(0, 2, 8, 5));
            form.setBackground(BrandSwingTheme.WHITE);
            form.add(new JLabel("Authenticator Label:"));
            form.add(labelField);
            form.add(new JLabel("6-Digit Verification Code:"));
            form.add(totpCodeField);
            add(form, BorderLayout.NORTH);
            add(new JScrollPane(enrollOutputArea), BorderLayout.CENTER);

            JPanel btns = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 3));
            btns.setBackground(BrandSwingTheme.PAPER);
            JButton enrollBtn = theme.createStyledActionButton("Enroll TOTP", StateTokenRole.ACTION_PRIMARY);
            enrollBtn.addActionListener(e -> {
                if (onEnroll != null) {
                    onEnroll.run();
                }
            });
            JButton verifyBtn = theme.createStyledActionButton("Verify Code", StateTokenRole.ACTION_PRIMARY);
            verifyBtn.addActionListener(e -> {
                if (onVerify != null) {
                    onVerify.run();
                }
            });
            JButton disableBtn = theme.createStyledActionButton("Disable TOTP (Step-Up)", StateTokenRole.ACTION_DANGER);
            disableBtn.addActionListener(e -> {
                if (onDisable != null) {
                    onDisable.run();
                }
            });
            btns.add(enrollBtn);
            btns.add(verifyBtn);
            btns.add(disableBtn);
            add(btns, BorderLayout.SOUTH);
        }

        public void applyEnrollment(Wave8AdminDataOpsDtos.TotpEnrollResponse resp) {
            if (resp == null) {
                return;
            }
            this.pendingFactorId = resp.factorId();
            enrollOutputArea.setText(
                "URI: " + resp.otpauthUri() + "\n"
                    + "Base32 Secret: " + resp.base32Secret() + "\n"
                    + "Recovery Codes (SAVE ONCE): " + String.join(" | ", resp.recoveryCodesOnce())
            );
        }

        public String labelText() {
            return labelField.getText().trim();
        }

        public UUID pendingFactorId() {
            return pendingFactorId;
        }

        public String totpCodeText() {
            return totpCodeField.getText().trim();
        }
    }

    // =========================================================================
    // 5. Fiscal Period / Fiscal Year Lock Dialog (`admin.periodLocks`)
    // =========================================================================

    public static final class PeriodLockActionPanel extends JPanel {
        private final boolean fiscalYearMode;
        private final String ifMatchEtag;
        private final JComboBox<String> stateCombo;
        private final JTextField reasonField;

        public PeriodLockActionPanel(
            BrandSwingTheme theme,
            String targetLabel,
            String currentState,
            String ifMatchEtag,
            boolean fiscalYearMode
        ) {
            super(new GridLayout(0, 2, 8, 6));
            setBackground(BrandSwingTheme.WHITE);
            setPreferredSize(new Dimension(540, 190));
            this.fiscalYearMode = fiscalYearMode;
            this.ifMatchEtag = ifMatchEtag;
            this.stateCombo = fiscalYearMode
                ? new JComboBox<>(new String[]{"CLOSED", "OPEN"})
                : new JComboBox<>(new String[]{"SOFT_LOCKED", "CLOSED", "OPEN"});
            if (currentState != null) {
                if ("OPEN".equalsIgnoreCase(currentState)) {
                    stateCombo.setSelectedIndex(0);
                } else {
                    stateCombo.setSelectedItem("OPEN");
                }
            }
            this.reasonField = new JTextField("", 28);

            add(new JLabel(fiscalYearMode ? "Fiscal Year:" : "Accounting Period:"));
            add(new JLabel(targetLabel));
            add(new JLabel("Concurrency If-Match ETag:"));
            add(new JLabel(ifMatchEtag != null ? ifMatchEtag : "\"v1\""));
            add(new JLabel("Target Lock State:"));
            add(stateCombo);
            add(new JLabel("Mandatory Audit Reason (>= 5 chars):"));
            add(reasonField);
        }

        public JComboBox<String> stateCombo() {
            return stateCombo;
        }

        public JTextField reasonField() {
            return reasonField;
        }

        public String ifMatchEtag() {
            return ifMatchEtag;
        }

        public boolean isFiscalYearMode() {
            return fiscalYearMode;
        }

        public String validatedReason() {
            String r = reasonField.getText().trim();
            if (r.length() < 5) {
                throw new IllegalArgumentException("Audit reason must be at least 5 characters.");
            }
            return r;
        }

        public Wave8AdminDataOpsDtos.PatchPeriodStateRequest buildPeriodRequest() {
            return new Wave8AdminDataOpsDtos.PatchPeriodStateRequest(
                String.valueOf(stateCombo.getSelectedItem()),
                validatedReason()
            );
        }

        public Wave8AdminDataOpsDtos.LockFiscalYearRequest buildFiscalYearRequest() {
            String st = String.valueOf(stateCombo.getSelectedItem());
            return new Wave8AdminDataOpsDtos.LockFiscalYearRequest(
                "CLOSED".equalsIgnoreCase(st),
                st,
                validatedReason()
            );
        }
    }

    // =========================================================================
    // 6. Alt+Y Company Backup, Restore, Split FY & Repair Dialogs
    // =========================================================================

    public static final class CompanyBackupPanel extends JPanel {
        private final JTextField labelField;
        private final JCheckBox includeEditLogCheck;
        private final JPasswordField encryptPasswordField;

        public CompanyBackupPanel(BrandSwingTheme theme) {
            super(new GridLayout(0, 2, 8, 6));
            setBackground(BrandSwingTheme.WHITE);
            setPreferredSize(new Dimension(520, 170));
            this.labelField = new JTextField("Manual Backup " + LocalDate.now(), 26);
            this.includeEditLogCheck = new JCheckBox("Include Immutable MCA Edit Log", true);
            this.includeEditLogCheck.setBackground(BrandSwingTheme.WHITE);
            this.encryptPasswordField = new JPasswordField(22);

            add(new JLabel("Backup Snapshot Label:"));
            add(labelField);
            add(new JLabel("MCA Edit Log:"));
            add(includeEditLogCheck);
            add(new JLabel("Optional Tink AEAD Backup Password:"));
            add(encryptPasswordField);
        }

        public JTextField labelField() {
            return labelField;
        }

        public JPasswordField encryptPasswordField() {
            return encryptPasswordField;
        }

        public Wave8AdminDataOpsDtos.CreateBackupRequest consumeAndBuildRequest() {
            char[] raw = encryptPasswordField.getPassword();
            try {
                String lbl = labelField.getText().trim();
                if (lbl.isBlank()) {
                    throw new IllegalArgumentException("Backup label is required.");
                }
                String pw = raw != null && raw.length > 0 ? new String(raw) : null;
                return new Wave8AdminDataOpsDtos.CreateBackupRequest(lbl, includeEditLogCheck.isSelected(), pw);
            } finally {
                wipePasswordBuffer(encryptPasswordField, raw);
            }
        }
    }

    public static final class CompanyRestorePanel extends JPanel {
        private final UUID selectedBackupId;
        private final JComboBox<String> modeCombo;
        private final JTextField targetCodeField;
        private final JTextField targetLegalNameField;
        private final JTextField overwriteConfirmField;
        private final JTextField expectedShaField;
        private final JPasswordField decryptionPasswordField;
        private final JLabel archiveStatusLabel;
        private byte[] uploadedArchiveBytes;

        public CompanyRestorePanel(
            BrandSwingTheme theme,
            Wave8AdminDataOpsDtos.BackupSnapshotDto selectedBackup
        ) {
            super(new GridLayout(0, 2, 8, 6));
            setBackground(BrandSwingTheme.WHITE);
            setPreferredSize(new Dimension(580, 290));
            this.selectedBackupId = selectedBackup != null ? selectedBackup.id() : null;
            this.modeCombo = new JComboBox<>(new String[]{"NEW_COMPANY", "REPLACE_TARGET"});
            this.targetCodeField = new JTextField("RESTORED-01", 18);
            this.targetLegalNameField = new JTextField("Restored Company Books", 26);
            this.overwriteConfirmField = new JTextField("", 18);
            this.expectedShaField = new JTextField(
                selectedBackup != null && selectedBackup.sha256Hex() != null ? selectedBackup.sha256Hex() : "", 26
            );
            this.decryptionPasswordField = new JPasswordField(22);
            this.archiveStatusLabel = new JLabel(
                selectedBackup != null
                    ? "Stored Backup: " + selectedBackup.label() + " [" + selectedBackup.id().toString().substring(0, 8) + "]"
                    : "Choose local .mcbak.zip archive"
            );

            JButton browseBtn = theme.createStyledActionButton("Browse .mcbak.zip...", StateTokenRole.ACTION_SECONDARY);
            browseBtn.addActionListener(e -> chooseBackupZip());

            add(new JLabel("Backup Source:"));
            JPanel srcRow = new JPanel(new BorderLayout(4, 0));
            srcRow.setBackground(BrandSwingTheme.WHITE);
            srcRow.add(archiveStatusLabel, BorderLayout.CENTER);
            srcRow.add(browseBtn, BorderLayout.EAST);
            add(srcRow);
            add(new JLabel("Restore Mode (Step-Up Required):"));
            add(modeCombo);
            add(new JLabel("Target Company Code (NEW_COMPANY):"));
            add(targetCodeField);
            add(new JLabel("Target Legal Name (NEW_COMPANY):"));
            add(targetLegalNameField);
            add(new JLabel("Confirm Overwrite Code (REPLACE_TARGET):"));
            add(overwriteConfirmField);
            add(new JLabel("Expected SHA-256 Digest:"));
            add(expectedShaField);
            add(new JLabel("Decryption Password (if encrypted):"));
            add(decryptionPasswordField);
        }

        private void chooseBackupZip() {
            if (GraphicsEnvironment.isHeadless()) {
                return;
            }
            JFileChooser chooser = new JFileChooser();
            chooser.setFileFilter(new FileNameExtensionFilter("MoneyCraft Backup Archive (*.zip)", "zip"));
            if (chooser.showOpenDialog(this) == JFileChooser.APPROVE_OPTION && chooser.getSelectedFile() != null) {
                try {
                    Path p = chooser.getSelectedFile().toPath();
                    setUploadedArchiveBytes(p.getFileName().toString(), Files.readAllBytes(p));
                } catch (IOException ex) {
                    archiveStatusLabel.setText("Failed reading backup archive: " + ex.getMessage());
                }
            }
        }

        public void setUploadedArchiveBytes(String fileName, byte[] bytes) {
            this.uploadedArchiveBytes = bytes == null ? null : bytes.clone();
            this.archiveStatusLabel.setText("Loaded " + fileName + " (" + (bytes == null ? 0 : bytes.length) + " bytes)");
        }

        public JComboBox<String> modeCombo() {
            return modeCombo;
        }

        public JTextField targetCodeField() {
            return targetCodeField;
        }

        public JTextField targetLegalNameField() {
            return targetLegalNameField;
        }

        public JPasswordField decryptionPasswordField() {
            return decryptionPasswordField;
        }

        public Wave8AdminDataOpsDtos.RestoreCompanyRequest consumeAndBuildRequest() {
            char[] raw = decryptionPasswordField.getPassword();
            try {
                String b64 = uploadedArchiveBytes != null && uploadedArchiveBytes.length > 0
                    ? Base64.getEncoder().encodeToString(uploadedArchiveBytes) : null;
                if (selectedBackupId == null && b64 == null) {
                    throw new IllegalArgumentException("Select a stored backup or load a .mcbak.zip archive.");
                }
                String mode = String.valueOf(modeCombo.getSelectedItem());
                String pw = raw != null && raw.length > 0 ? new String(raw) : null;
                return new Wave8AdminDataOpsDtos.RestoreCompanyRequest(
                    b64 == null ? selectedBackupId : null,
                    b64,
                    mode,
                    targetCodeField.getText().trim(),
                    targetLegalNameField.getText().trim(),
                    pw,
                    overwriteConfirmField.getText().isBlank() ? null : overwriteConfirmField.getText().trim(),
                    expectedShaField.getText().isBlank() ? null : expectedShaField.getText().trim()
                );
            } finally {
                wipePasswordBuffer(decryptionPasswordField, raw);
            }
        }
    }

    public static final class SplitFiscalYearPanel extends JPanel {
        private final JTextField splitDateField;
        private final JTextField p1CodeField;
        private final JTextField p2CodeField;
        private final JTextField p1NameField;
        private final JTextField p2NameField;
        private final JLabel previewSummaryLabel;
        private UUID lastPreviewJobId;

        public SplitFiscalYearPanel(BrandSwingTheme theme, Runnable onPreview) {
            super(new BorderLayout(8, 8));
            setBackground(BrandSwingTheme.WHITE);
            setPreferredSize(new Dimension(560, 260));

            this.splitDateField = new JTextField("2026-10-01", 12);
            this.p1CodeField = new JTextField("FY26-H1", 14);
            this.p2CodeField = new JTextField("FY26-H2", 14);
            this.p1NameField = new JTextField("Company Books (Period 1)", 24);
            this.p2NameField = new JTextField("Company Books (Period 2)", 24);
            this.previewSummaryLabel = new JLabel(
                "Run Split Preview first to verify \u20B9 0.00 opening carry-forward balance before Step-Up Execute"
            );
            this.previewSummaryLabel.setFont(theme.bodyFont(12));

            JPanel form = new JPanel(new GridLayout(0, 2, 8, 5));
            form.setBackground(BrandSwingTheme.WHITE);
            form.add(new JLabel("Split From Date (YYYY-MM-DD):"));
            form.add(splitDateField);
            form.add(new JLabel("Period 1 Company Code:"));
            form.add(p1CodeField);
            form.add(new JLabel("Period 1 Legal Name:"));
            form.add(p1NameField);
            form.add(new JLabel("Period 2 Company Code:"));
            form.add(p2CodeField);
            form.add(new JLabel("Period 2 Legal Name:"));
            form.add(p2NameField);
            add(form, BorderLayout.CENTER);

            JPanel south = new JPanel(new BorderLayout(6, 4));
            south.setBackground(BrandSwingTheme.PAPER);
            south.setBorder(BorderFactory.createEmptyBorder(4, 6, 4, 6));
            JButton previewBtn = theme.createStyledActionButton("1. Run Split Preview", StateTokenRole.ACTION_SECONDARY);
            previewBtn.addActionListener(e -> {
                if (onPreview != null) {
                    onPreview.run();
                }
            });
            south.add(previewBtn, BorderLayout.WEST);
            south.add(previewSummaryLabel, BorderLayout.CENTER);
            add(south, BorderLayout.SOUTH);
        }

        public void applyPreviewResult(Wave8AdminDataOpsDtos.SplitJobDto preview) {
            if (preview == null) {
                return;
            }
            this.lastPreviewJobId = preview.id();
            previewSummaryLabel.setText(
                (preview.preCheckPassed() ? "PRE-CHECK PASS" : "BLOCKED")
                    + " | Ledgers=" + preview.carryForwardLedgerCount()
                    + " | Dr \u20B9 " + Wave8WorkbenchRenderer.fmt(preview.openingTbDr())
                    + " == Cr \u20B9 " + Wave8WorkbenchRenderer.fmt(preview.openingTbCr())
                    + " | Var \u20B9 " + Wave8WorkbenchRenderer.fmt(preview.varianceAmount())
            );
        }

        public JTextField splitDateField() {
            return splitDateField;
        }

        public JTextField p1CodeField() {
            return p1CodeField;
        }

        public JTextField p2CodeField() {
            return p2CodeField;
        }

        public JLabel previewSummaryLabel() {
            return previewSummaryLabel;
        }

        public Wave8AdminDataOpsDtos.SplitPreviewRequest buildPreviewRequest() {
            return new Wave8AdminDataOpsDtos.SplitPreviewRequest(
                LocalDate.parse(splitDateField.getText().trim()),
                p1CodeField.getText().trim(),
                p2CodeField.getText().trim(),
                p1NameField.getText().trim(),
                p2NameField.getText().trim()
            );
        }

        public Wave8AdminDataOpsDtos.SplitExecuteRequest buildExecuteRequest() {
            return new Wave8AdminDataOpsDtos.SplitExecuteRequest(
                LocalDate.parse(splitDateField.getText().trim()),
                p1CodeField.getText().trim(),
                p2CodeField.getText().trim(),
                p1NameField.getText().trim(),
                p2NameField.getText().trim(),
                lastPreviewJobId
            );
        }
    }

    private static boolean allZero(char[] chars) {
        for (char c : chars) {
            if (c != '\0') {
                return false;
            }
        }
        return true;
    }

    private static List<String> parseComma(String raw) {
        if (raw == null || raw.isBlank()) {
            return List.of();
        }
        return Arrays.stream(raw.split(","))
            .map(String::trim)
            .filter(s -> !s.isEmpty())
            .toList();
    }
}
