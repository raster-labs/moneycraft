package com.raster.moneycraft.desktop.ui;

import com.raster.moneycraft.desktop.client.dto.StatutoryDtos;
import java.awt.BorderLayout;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.GridLayout;
import java.io.IOException;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JComboBox;
import javax.swing.JFileChooser;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTextArea;
import javax.swing.JTextField;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.ObjectMapper;

/**
 * Clean modular Swing dialog panels for all Wave 6 Statutory &amp; Audit interactive modals
 * ({@code GAP-W6-SWG-002}..{@code GAP-W6-SWG-010}).
 *
 * <p>Uses {@link BigDecimal} exclusively for all amounts, rates, and tolerances.
 */
public final class StatutoryActionDialogs {

    private static final ObjectMapper JSON_MAPPER = new ObjectMapper();

    private StatutoryActionDialogs() {
    }

    // =========================================================================
    // 1. GST Uncertain Inline Resolve & Accept Conflict (`gst.uncertainResolve`)
    // =========================================================================

    public static final class UncertainResolvePanel extends JPanel {
        private final JTextField partyGstinField;
        private final JTextField posStateField;
        private final JTextField hsnSacField;
        private final JTextField gstRateField;
        private final JTextField cessRateField;
        private final JTextField shippingBillNoField;
        private final JTextField portCodeField;
        private final JTextField origInvoiceNoField;
        private final JTextField remarksField;
        private final JCheckBox updatePartyMasterCheck;

        public UncertainResolvePanel(BrandSwingTheme theme, StatutoryDtos.UncertainTransactionDto item) {
            super(new BorderLayout(8, 8));
            setBackground(BrandSwingTheme.WHITE);
            setPreferredSize(new Dimension(620, 360));

            String header = item != null
                ? "Voucher #" + nonNull(item.voucherNumber()) + " (" + nonNull(item.partyName())
                    + ") | Defect: " + nonNull(item.exceptionCode())
                : "Resolve GST Uncertain Transaction";
            JLabel hdr = new JLabel(header);
            hdr.setFont(theme.headingFont(13));
            hdr.setForeground(BrandSwingTheme.ERROR);
            add(hdr, BorderLayout.NORTH);

            this.partyGstinField = new JTextField(item != null ? nonNull(item.partyGstin()) : "", 18);
            this.partyGstinField.setFont(theme.identifierMonoFont(12));
            this.posStateField = new JTextField("", 8);
            this.hsnSacField = new JTextField("", 12);
            this.hsnSacField.setFont(theme.identifierMonoFont(12));
            this.gstRateField = new JTextField("", 10);
            this.cessRateField = new JTextField("", 10);
            this.shippingBillNoField = new JTextField("", 14);
            this.portCodeField = new JTextField("", 10);
            this.origInvoiceNoField = new JTextField("", 16);
            this.remarksField = new JTextField("Resolved in Swing Statutory Workbench", 28);
            this.updatePartyMasterCheck = new JCheckBox("Update Party Ledger Master GSTIN", true);
            this.updatePartyMasterCheck.setBackground(BrandSwingTheme.WHITE);

            JPanel form = new JPanel(new GridLayout(0, 2, 8, 5));
            form.setBackground(BrandSwingTheme.WHITE);
            form.add(new JLabel("Party GSTIN (15-char):"));
            form.add(partyGstinField);
            form.add(new JLabel("Place of Supply State Code (2-digit):"));
            form.add(posStateField);
            form.add(new JLabel("HSN / SAC Code (4/6/8 digits):"));
            form.add(hsnSacField);
            form.add(new JLabel("GST Rate (%):"));
            form.add(gstRateField);
            form.add(new JLabel("Cess Rate (%):"));
            form.add(cessRateField);
            form.add(new JLabel("Export Port Code:"));
            form.add(portCodeField);
            form.add(new JLabel("Shipping Bill No.:"));
            form.add(shippingBillNoField);
            form.add(new JLabel("CDN Original Invoice No.:"));
            form.add(origInvoiceNoField);
            form.add(new JLabel("Resolution / Accept Remarks:"));
            form.add(remarksField);
            form.add(new JLabel("Master Sync:"));
            form.add(updatePartyMasterCheck);
            add(new JScrollPane(form), BorderLayout.CENTER);
        }

        public JTextField partyGstinField() {
            return partyGstinField;
        }

        public JTextField posStateField() {
            return posStateField;
        }

        public JTextField hsnSacField() {
            return hsnSacField;
        }

        public JTextField gstRateField() {
            return gstRateField;
        }

        public JTextField remarksField() {
            return remarksField;
        }

        public StatutoryDtos.ResolveGstUncertainRequest buildResolveRequest() {
            return new StatutoryDtos.ResolveGstUncertainRequest(
                blankToNull(partyGstinField.getText()),
                blankToNull(posStateField.getText()),
                blankToNull(hsnSacField.getText()),
                blankToNull(gstRateField.getText()),
                blankToNull(cessRateField.getText()),
                null,
                blankToNull(shippingBillNoField.getText()),
                null,
                blankToNull(portCodeField.getText()),
                blankToNull(origInvoiceNoField.getText()),
                null,
                null,
                null,
                updatePartyMasterCheck.isSelected(),
                blankToNull(remarksField.getText())
            );
        }

        public String acceptReason() {
            String r = remarksField.getText().trim();
            return r.isEmpty() ? "Conflict accepted in Swing Workbench" : r;
        }
    }

    // =========================================================================
    // 2. GSTR-2B JSON Import & Manual Match (`gst.gstr2bImport`)
    // =========================================================================

    public static final class Gstr2bImportPanel extends JPanel {
        private final JTextField returnPeriodField;
        private final JTextField toleranceField;
        private final JTextField sourceFileField;
        private final JTextArea jsonTextArea;

        public Gstr2bImportPanel(BrandSwingTheme theme, String defaultPeriod, String defaultTolerance) {
            super(new BorderLayout(8, 8));
            setBackground(BrandSwingTheme.WHITE);
            setPreferredSize(new Dimension(660, 360));

            this.returnPeriodField = new JTextField(defaultPeriod != null ? defaultPeriod : "042026", 10);
            this.toleranceField = new JTextField(defaultTolerance != null ? defaultTolerance : "1.00", 8);
            this.sourceFileField = new JTextField("gstr2b_portal.json", 22);
            this.jsonTextArea = new JTextArea(10, 52);
            this.jsonTextArea.setFont(theme.identifierMonoFont(12));

            JButton browseBtn = new JButton("Load JSON File...");
            browseBtn.addActionListener(e -> loadJsonFileInto(this, sourceFileField, jsonTextArea));

            JPanel top = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 4));
            top.setBackground(BrandSwingTheme.PAPER);
            top.add(new JLabel("Period (MMYYYY):"));
            top.add(returnPeriodField);
            top.add(new JLabel("Tolerance (\u20B9):"));
            top.add(toleranceField);
            top.add(sourceFileField);
            top.add(browseBtn);
            add(top, BorderLayout.NORTH);
            add(new JScrollPane(jsonTextArea), BorderLayout.CENTER);
        }

        public JTextField returnPeriodField() {
            return returnPeriodField;
        }

        public JTextField toleranceField() {
            return toleranceField;
        }

        public JTextArea jsonTextArea() {
            return jsonTextArea;
        }

        @SuppressWarnings("unchecked")
        public StatutoryDtos.Gstr2bImportRequest buildRequest(UUID gstRegistrationId, String activeGstin) {
            String raw = jsonTextArea.getText().trim();
            Map<String, Object> dataMap = null;
            Map<String, Object> docdataMap = null;
            List<Map<String, Object>> entries = null;
            String fileGstin = activeGstin;
            if (!raw.isBlank()) {
                try {
                    if (raw.startsWith("[")) {
                        entries = JSON_MAPPER.readValue(raw, new TypeReference<>() { });
                    } else {
                        Map<String, Object> parsed = JSON_MAPPER.readValue(raw, new TypeReference<>() { });
                        if (parsed.get("gstin") instanceof String g && !g.isBlank()) {
                            fileGstin = g.trim();
                        }
                        if (parsed.get("data") instanceof Map<?, ?> m) {
                            dataMap = (Map<String, Object>) m;
                        } else if (parsed.get("docdata") instanceof Map<?, ?> m) {
                            docdataMap = (Map<String, Object>) m;
                        } else if (parsed.get("entries") instanceof List<?> list) {
                            entries = (List<Map<String, Object>>) list;
                        } else if (parsed.get("invoices") instanceof List<?> list) {
                            entries = (List<Map<String, Object>>) list;
                        } else {
                            docdataMap = parsed;
                        }
                    }
                } catch (Exception ex) {
                    throw new IllegalArgumentException("Invalid GSTR-2B JSON: " + ex.getMessage());
                }
            }
            return new StatutoryDtos.Gstr2bImportRequest(
                blankToNull(returnPeriodField.getText()),
                gstRegistrationId,
                blankToNull(sourceFileField.getText()),
                blankToNull(toleranceField.getText()),
                fileGstin,
                dataMap,
                docdataMap,
                entries
            );
        }
    }

    public static final class Gstr2bManualMatchPanel extends JPanel {
        private final JComboBox<String> matchStatusCombo;
        private final JTextField voucherIdField;
        private final JTextField mismatchReasonField;
        private final JCheckBox unmatchCheckBox;

        public Gstr2bManualMatchPanel(BrandSwingTheme theme, StatutoryDtos.Gstr2bReconciliationRowDto row) {
            super(new BorderLayout(8, 8));
            setBackground(BrandSwingTheme.WHITE);
            setPreferredSize(new Dimension(540, 220));

            this.matchStatusCombo = new JComboBox<>(new String[]{
                "MATCHED", "MISMATCHED", "AVAILABLE_ONLY_IN_2B", "AVAILABLE_ONLY_IN_BOOKS"
            });
            if (row != null && row.matchStatus() != null) {
                matchStatusCombo.setSelectedItem(row.matchStatus());
            }
            this.voucherIdField = new JTextField(
                row != null && row.matchedVoucherId() != null ? row.matchedVoucherId().toString() : "",
                36
            );
            this.voucherIdField.setFont(theme.identifierMonoFont(12));
            this.mismatchReasonField = new JTextField(row != null ? nonNull(row.mismatchReason()) : "", 28);
            this.unmatchCheckBox = new JCheckBox("Clear / Unmatch Existing Voucher Link", false);
            this.unmatchCheckBox.setBackground(BrandSwingTheme.WHITE);

            JPanel form = new JPanel(new GridLayout(0, 2, 8, 6));
            form.setBackground(BrandSwingTheme.WHITE);
            form.add(new JLabel("Reconciliation Status:"));
            form.add(matchStatusCombo);
            form.add(new JLabel("Books Purchase Voucher UUID:"));
            form.add(voucherIdField);
            form.add(new JLabel("Mismatch / Override Remarks:"));
            form.add(mismatchReasonField);
            form.add(new JLabel("Unmatch:"));
            form.add(unmatchCheckBox);
            add(form, BorderLayout.CENTER);
        }

        public JComboBox<String> matchStatusCombo() {
            return matchStatusCombo;
        }

        public JTextField voucherIdField() {
            return voucherIdField;
        }

        public StatutoryDtos.Gstr2bMatchRequest buildRequest(UUID entryId) {
            UUID vchId = null;
            String rawUuid = voucherIdField.getText().trim();
            if (!rawUuid.isEmpty()) {
                vchId = UUID.fromString(rawUuid);
            }
            return new StatutoryDtos.Gstr2bMatchRequest(
                entryId,
                unmatchCheckBox.isSelected() ? null : vchId,
                String.valueOf(matchStatusCombo.getSelectedItem()),
                blankToNull(mismatchReasonField.getText()),
                unmatchCheckBox.isSelected()
            );
        }
    }

    // =========================================================================
    // 3. Rel 7.2 IMS Action / Batch Action, Remarks, Import & GSTIN Lookup
    // =========================================================================

    public static final class ImsActionPanel extends JPanel {
        private final JComboBox<String> actionCombo;
        private final JTextField itcReductionField;
        private final JTextField effectiveFilingPeriodField;
        private final JTextField effective2bPeriodField;
        private final JTextField effective3bPeriodField;
        private final JCheckBox excludeFromGstr3bCheck;
        private final JTextField remarksField;

        public ImsActionPanel(BrandSwingTheme theme, int selectedCount, StatutoryDtos.ImsInvoiceDto sample) {
            super(new BorderLayout(8, 8));
            setBackground(BrandSwingTheme.WHITE);
            setPreferredSize(new Dimension(600, 310));

            JLabel hdr = new JLabel(
                "Rel 7.2 IMS Set Action Status — " + selectedCount + " invoice(s) selected"
                    + (sample != null ? " (e.g. " + nonNull(sample.invoiceNumber()) + ")" : "")
            );
            hdr.setFont(theme.headingFont(13));
            add(hdr, BorderLayout.NORTH);

            this.actionCombo = new JComboBox<>(new String[]{"ACCEPT", "REJECT", "PENDING", "NO_ACTION"});
            if (sample != null) {
                actionCombo.setSelectedItem(sample.resolvedAction());
            }
            this.itcReductionField = new JTextField(
                sample != null && sample.itcReductionAmount() != null
                    ? StatutoryReportRenderer.fmt(sample.itcReductionAmount()) : "0.00",
                14
            );
            this.itcReductionField.setFont(theme.amountFont(13));
            String effPeriod = sample != null && sample.effectiveFilingPeriod() != null
                ? sample.effectiveFilingPeriod() : "";
            this.effectiveFilingPeriodField = new JTextField(effPeriod, 10);
            this.effective2bPeriodField = new JTextField(
                sample != null && sample.effectiveGstr2bPeriod() != null ? sample.effectiveGstr2bPeriod() : effPeriod,
                10
            );
            this.effective3bPeriodField = new JTextField(
                sample != null && sample.effectiveGstr3bPeriod() != null ? sample.effectiveGstr3bPeriod() : effPeriod,
                10
            );
            this.excludeFromGstr3bCheck = new JCheckBox(
                "Exclude from GSTR-3B (on Reject)",
                sample != null && sample.excludeFromGstr3b()
            );
            this.excludeFromGstr3bCheck.setBackground(BrandSwingTheme.WHITE);
            this.remarksField = new JTextField(sample != null ? nonNull(sample.remarks()) : "", 28);

            JPanel form = new JPanel(new GridLayout(0, 2, 8, 6));
            form.setBackground(BrandSwingTheme.WHITE);
            form.add(new JLabel("IMS Action ([A] Accept / [R] Reject / [P] Pending / [N] No Action):"));
            form.add(actionCombo);
            form.add(new JLabel("Partial ITC Reduction Amount (\u20B9):"));
            form.add(itcReductionField);
            form.add(new JLabel("Effective Filing Period (MMYYYY — Accept/Pending):"));
            form.add(effectiveFilingPeriodField);
            form.add(new JLabel("Effective GSTR-2B Period (MMYYYY):"));
            form.add(effective2bPeriodField);
            form.add(new JLabel("Effective GSTR-3B Period (MMYYYY):"));
            form.add(effective3bPeriodField);
            form.add(new JLabel("GSTR-3B Exclusion:"));
            form.add(excludeFromGstr3bCheck);
            form.add(new JLabel("Remarks (Mandatory on Reject / ITC Reduction):"));
            form.add(remarksField);
            add(form, BorderLayout.CENTER);
        }

        public JComboBox<String> actionCombo() {
            return actionCombo;
        }

        public JTextField itcReductionField() {
            return itcReductionField;
        }

        public JTextField effectiveFilingPeriodField() {
            return effectiveFilingPeriodField;
        }

        public JCheckBox excludeFromGstr3bCheck() {
            return excludeFromGstr3bCheck;
        }

        public JTextField remarksField() {
            return remarksField;
        }

        public void selectAction(String action) {
            actionCombo.setSelectedItem(action);
        }

        public StatutoryDtos.ImsActionRequest buildSingleRequest(UUID imsInvoiceId) {
            return new StatutoryDtos.ImsActionRequest(
                imsInvoiceId,
                String.valueOf(actionCombo.getSelectedItem()),
                normalizeDecimalOrZero(itcReductionField.getText()),
                blankToNull(remarksField.getText()),
                blankToNull(effectiveFilingPeriodField.getText()),
                excludeFromGstr3bCheck.isSelected(),
                blankToNull(effective2bPeriodField.getText()),
                blankToNull(effective3bPeriodField.getText())
            );
        }

        public StatutoryDtos.ImsBatchActionRequest buildBatchRequest(List<UUID> imsInvoiceIds) {
            return new StatutoryDtos.ImsBatchActionRequest(
                List.copyOf(imsInvoiceIds),
                String.valueOf(actionCombo.getSelectedItem()),
                normalizeDecimalOrZero(itcReductionField.getText()),
                blankToNull(remarksField.getText()),
                blankToNull(effectiveFilingPeriodField.getText()),
                excludeFromGstr3bCheck.isSelected(),
                blankToNull(effective2bPeriodField.getText()),
                blankToNull(effective3bPeriodField.getText())
            );
        }
    }

    public static final class ImsImportPanel extends JPanel {
        private final JTextField returnPeriodField;
        private final JTextField sourceFileField;
        private final JTextArea jsonTextArea;

        public ImsImportPanel(BrandSwingTheme theme, String defaultPeriod) {
            super(new BorderLayout(8, 8));
            setBackground(BrandSwingTheme.WHITE);
            setPreferredSize(new Dimension(640, 340));

            this.returnPeriodField = new JTextField(defaultPeriod != null ? defaultPeriod : "042026", 10);
            this.sourceFileField = new JTextField("ims_portal.json", 22);
            this.jsonTextArea = new JTextArea(10, 52);
            this.jsonTextArea.setFont(theme.identifierMonoFont(12));

            JButton browseBtn = new JButton("Load IMS JSON...");
            browseBtn.addActionListener(e -> loadJsonFileInto(this, sourceFileField, jsonTextArea));

            JPanel top = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 4));
            top.setBackground(BrandSwingTheme.PAPER);
            top.add(new JLabel("Period (MMYYYY):"));
            top.add(returnPeriodField);
            top.add(sourceFileField);
            top.add(browseBtn);
            add(top, BorderLayout.NORTH);
            add(new JScrollPane(jsonTextArea), BorderLayout.CENTER);
        }

        public JTextArea jsonTextArea() {
            return jsonTextArea;
        }

        @SuppressWarnings("unchecked")
        public StatutoryDtos.ImsImportRequest buildRequest(UUID gstRegistrationId) {
            String raw = jsonTextArea.getText().trim();
            List<Map<String, Object>> invoices = null;
            Map<String, Object> dataMap = null;
            Map<String, Object> docdataMap = null;
            Map<String, Object> invdataMap = null;
            if (!raw.isBlank()) {
                try {
                    if (raw.startsWith("[")) {
                        invoices = JSON_MAPPER.readValue(raw, new TypeReference<>() { });
                    } else {
                        Map<String, Object> parsed = JSON_MAPPER.readValue(raw, new TypeReference<>() { });
                        if (parsed.get("invoices") instanceof List<?> list) {
                            invoices = (List<Map<String, Object>>) list;
                        } else if (parsed.get("data") instanceof Map<?, ?> m) {
                            dataMap = (Map<String, Object>) m;
                        } else if (parsed.get("docdata") instanceof Map<?, ?> m) {
                            docdataMap = (Map<String, Object>) m;
                        } else if (parsed.get("invdata") instanceof Map<?, ?> m) {
                            invdataMap = (Map<String, Object>) m;
                        } else {
                            invdataMap = parsed;
                        }
                    }
                } catch (Exception ex) {
                    throw new IllegalArgumentException("Invalid IMS JSON: " + ex.getMessage());
                }
            }
            return new StatutoryDtos.ImsImportRequest(
                blankToNull(returnPeriodField.getText()),
                gstRegistrationId,
                invoices,
                dataMap,
                docdataMap,
                invdataMap
            );
        }
    }

    public static final class GstinLookupPanel extends JPanel {
        private final JTextField gstinField;
        private final JCheckBox preferLocalCacheCheck;
        private final JLabel resultLabel;

        public GstinLookupPanel(BrandSwingTheme theme, String initialGstin) {
            super(new BorderLayout(8, 8));
            setBackground(BrandSwingTheme.WHITE);
            setPreferredSize(new Dimension(540, 180));

            this.gstinField = new JTextField(initialGstin != null ? initialGstin : "", 20);
            this.gstinField.setFont(theme.identifierMonoFont(13));
            this.preferLocalCacheCheck = new JCheckBox("Check Local Master Cache First (Air-Gapped Safe)", true);
            this.preferLocalCacheCheck.setBackground(BrandSwingTheme.WHITE);
            this.resultLabel = new JLabel("Enter a 15-char GSTIN/UIN and press Lookup.");
            this.resultLabel.setFont(theme.bodyFont(12));
            this.resultLabel.setBorder(BorderFactory.createEmptyBorder(6, 4, 6, 4));

            JPanel form = new JPanel(new GridLayout(0, 2, 8, 6));
            form.setBackground(BrandSwingTheme.WHITE);
            form.add(new JLabel("GSTIN / UIN (15 chars):"));
            form.add(gstinField);
            form.add(new JLabel("Lookup Mode:"));
            form.add(preferLocalCacheCheck);
            add(form, BorderLayout.NORTH);
            add(resultLabel, BorderLayout.CENTER);
        }

        public JTextField gstinField() {
            return gstinField;
        }

        public JLabel resultLabel() {
            return resultLabel;
        }

        public StatutoryDtos.GstinLookupRequest buildRequest() {
            return new StatutoryDtos.GstinLookupRequest(
                gstinField.getText().trim().toUpperCase(java.util.Locale.ROOT),
                preferLocalCacheCheck.isSelected()
            );
        }

        public void showLookupResult(StatutoryDtos.GstinLookupResponse resp) {
            resultLabel.setForeground(BrandSwingTheme.FOLD);
            resultLabel.setText(
                "Found [" + nonNull(resp.source()) + "]: " + nonNull(resp.legalName())
                    + " | State: " + nonNull(resp.stateCode()) + " " + nonNull(resp.stateName())
                    + " | Type: " + nonNull(resp.registrationType()) + " | Status: " + nonNull(resp.status())
            );
        }

        public void showError(String msg) {
            resultLabel.setForeground(BrandSwingTheme.ERROR);
            resultLabel.setText(msg);
        }
    }

    // =========================================================================
    // 4. e-Invoice Cancel, Offline NIC Import, e-Way Bill Part-B & Extend
    // =========================================================================

    public static final class CancelReasonPanel extends JPanel {
        private final JComboBox<String> reasonCodeCombo;
        private final JTextField remarksField;

        public CancelReasonPanel(BrandSwingTheme theme, String targetLabel) {
            super(new BorderLayout(8, 8));
            setBackground(BrandSwingTheme.WHITE);
            setPreferredSize(new Dimension(520, 170));

            JLabel hdr = new JLabel("Cancel " + targetLabel + " (24-Hour NIC Window Guard Enforced)");
            hdr.setFont(theme.headingFont(13));
            hdr.setForeground(BrandSwingTheme.ERROR);
            add(hdr, BorderLayout.NORTH);

            this.reasonCodeCombo = new JComboBox<>(new String[]{
                "1 - Duplicate", "2 - Data Entry Mistake", "3 - Order Cancelled", "4 - Others"
            });
            this.remarksField = new JTextField("Cancelled within 24h window", 28);

            JPanel form = new JPanel(new GridLayout(0, 2, 8, 6));
            form.setBackground(BrandSwingTheme.WHITE);
            form.add(new JLabel("NIC Reason Code:"));
            form.add(reasonCodeCombo);
            form.add(new JLabel("Cancellation Remarks:"));
            form.add(remarksField);
            add(form, BorderLayout.CENTER);
        }

        public JTextField remarksField() {
            return remarksField;
        }

        private String selectedReasonCode() {
            String raw = String.valueOf(reasonCodeCombo.getSelectedItem());
            return raw.isEmpty() ? "1" : raw.substring(0, 1);
        }

        public StatutoryDtos.EinvoiceCancelRequest buildEinvoiceCancelRequest() {
            return new StatutoryDtos.EinvoiceCancelRequest(selectedReasonCode(), remarksField.getText().trim());
        }

        public StatutoryDtos.EwayBillCancelRequest buildEwayBillCancelRequest() {
            return new StatutoryDtos.EwayBillCancelRequest(selectedReasonCode(), remarksField.getText().trim());
        }
    }

    public static final class OfflineNicImportPanel extends JPanel {
        private final JTextField sourceFileField;
        private final JTextField voucherNoField;
        private final JTextField irnOrEwbField;
        private final JTextField ackNoField;
        private final JTextArea jsonTextArea;
        private final boolean ewayBillMode;

        public OfflineNicImportPanel(BrandSwingTheme theme, boolean ewayBillMode, String defaultVoucherNo) {
            super(new BorderLayout(8, 8));
            setBackground(BrandSwingTheme.WHITE);
            setPreferredSize(new Dimension(640, 340));
            this.ewayBillMode = ewayBillMode;

            this.sourceFileField = new JTextField(ewayBillMode ? "ewb_nic_response.json" : "irp_signed_response.json", 22);
            this.voucherNoField = new JTextField(defaultVoucherNo != null ? defaultVoucherNo : "", 14);
            this.irnOrEwbField = new JTextField("", 32);
            this.irnOrEwbField.setFont(theme.identifierMonoFont(12));
            this.ackNoField = new JTextField("", 16);
            this.jsonTextArea = new JTextArea(7, 50);
            this.jsonTextArea.setFont(theme.identifierMonoFont(12));

            JButton browseBtn = new JButton("Load NIC JSON...");
            browseBtn.addActionListener(e -> loadJsonFileInto(this, sourceFileField, jsonTextArea));

            JPanel fields = new JPanel(new GridLayout(0, 2, 6, 4));
            fields.setBackground(BrandSwingTheme.PAPER);
            fields.add(new JLabel("Source Filename:"));
            JPanel fileRow = new JPanel(new FlowLayout(FlowLayout.LEFT, 4, 0));
            fileRow.setOpaque(false);
            fileRow.add(sourceFileField);
            fileRow.add(browseBtn);
            fields.add(fileRow);
            fields.add(new JLabel("Voucher No (if manual entry):"));
            fields.add(voucherNoField);
            fields.add(new JLabel(ewayBillMode ? "e-Way Bill No (12 digits):" : "Signed IRN (64 chars):"));
            fields.add(irnOrEwbField);
            fields.add(new JLabel(ewayBillMode ? "Vehicle No:" : "NIC Ack No:"));
            fields.add(ackNoField);

            add(fields, BorderLayout.NORTH);
            add(new JScrollPane(jsonTextArea), BorderLayout.CENTER);
        }

        public JTextField voucherNoField() {
            return voucherNoField;
        }

        public JTextField irnOrEwbField() {
            return irnOrEwbField;
        }

        public JTextField ackNoField() {
            return ackNoField;
        }

        public JTextArea jsonTextArea() {
            return jsonTextArea;
        }

        public StatutoryDtos.EinvoiceOfflineImportRequest buildEinvoiceRequest(UUID selectedVoucherId) {
            String raw = jsonTextArea.getText().trim();
            if (!raw.isBlank()) {
                try {
                    if (raw.startsWith("[")) {
                        List<StatutoryDtos.EinvoiceOfflineImportItem> list = JSON_MAPPER.readValue(raw, new TypeReference<>() { });
                        return new StatutoryDtos.EinvoiceOfflineImportRequest(
                            sourceFileField.getText().trim(), list, null, null, null, null, null, null, null, null
                        );
                    }
                    return JSON_MAPPER.readValue(raw, StatutoryDtos.EinvoiceOfflineImportRequest.class);
                } catch (Exception ex) {
                    throw new IllegalArgumentException("Invalid NIC IRP JSON: " + ex.getMessage());
                }
            }
            StatutoryDtos.EinvoiceOfflineImportItem item = new StatutoryDtos.EinvoiceOfflineImportItem(
                selectedVoucherId,
                blankToNull(voucherNoField.getText()),
                blankToNull(irnOrEwbField.getText()),
                blankToNull(ackNoField.getText()),
                java.time.Instant.now().toString(),
                null,
                "SIGNED-QR-OFFLINE",
                null
            );
            return new StatutoryDtos.EinvoiceOfflineImportRequest(
                sourceFileField.getText().trim(), List.of(item),
                selectedVoucherId, item.voucherNumber(), item.irn(), item.ackNo(), item.ackDate(), null, item.signedQrCode(), null
            );
        }

        public StatutoryDtos.EwayBillOfflineImportRequest buildEwayBillRequest(UUID selectedVoucherId) {
            String raw = jsonTextArea.getText().trim();
            if (!raw.isBlank()) {
                try {
                    if (raw.startsWith("[")) {
                        List<StatutoryDtos.EwayBillOfflineImportItem> list = JSON_MAPPER.readValue(raw, new TypeReference<>() { });
                        return new StatutoryDtos.EwayBillOfflineImportRequest(sourceFileField.getText().trim(), list);
                    }
                    return JSON_MAPPER.readValue(raw, StatutoryDtos.EwayBillOfflineImportRequest.class);
                } catch (Exception ex) {
                    throw new IllegalArgumentException("Invalid NIC EWB JSON: " + ex.getMessage());
                }
            }
            StatutoryDtos.EwayBillOfflineImportItem item = new StatutoryDtos.EwayBillOfflineImportItem(
                selectedVoucherId,
                blankToNull(voucherNoField.getText()),
                blankToNull(irnOrEwbField.getText()),
                java.time.Instant.now().toString(),
                java.time.Instant.now().plusSeconds(86400L).toString(),
                "ROAD",
                120,
                blankToNull(ackNoField.getText()),
                "R",
                null,
                null,
                null,
                LocalDate.now()
            );
            return new StatutoryDtos.EwayBillOfflineImportRequest(sourceFileField.getText().trim(), List.of(item));
        }
    }

    public static final class EwayBillPartBPanel extends JPanel {
        private final JComboBox<String> transportModeCombo;
        private final JComboBox<String> vehicleTypeCombo;
        private final JTextField vehicleNoField;
        private final JTextField transporterIdField;
        private final JTextField transporterNameField;
        private final JTextField transportDocNoField;
        private final JTextField transportDocDateField;
        private final JTextField distanceKmField;
        private final JTextField fromPlaceField;
        private final JTextField fromStateField;
        private final JComboBox<String> reasonCodeCombo;
        private final JTextField remarksField;

        public EwayBillPartBPanel(BrandSwingTheme theme, StatutoryDtos.EwayBillRegisterRowDto row) {
            super(new BorderLayout(8, 8));
            setBackground(BrandSwingTheme.WHITE);
            setPreferredSize(new Dimension(600, 380));

            this.transportModeCombo = new JComboBox<>(new String[]{"ROAD", "RAIL", "AIR", "SHIP"});
            if (row != null && row.transportMode() != null) {
                transportModeCombo.setSelectedItem(row.transportMode());
            }
            this.vehicleTypeCombo = new JComboBox<>(new String[]{"R", "O"});
            this.vehicleNoField = new JTextField(row != null ? nonNull(row.vehicleNo()) : "TN09AB1234", 16);
            this.vehicleNoField.setFont(theme.identifierMonoFont(12));
            this.transporterIdField = new JTextField(row != null ? nonNull(row.transporterId()) : "", 18);
            this.transporterNameField = new JTextField(row != null ? nonNull(row.transporterName()) : "", 22);
            this.transportDocNoField = new JTextField(row != null ? nonNull(row.transportDocNo()) : "", 16);
            this.transportDocDateField = new JTextField(
                row != null && row.transportDocDate() != null ? row.transportDocDate().toString() : LocalDate.now().toString(),
                12
            );
            this.distanceKmField = new JTextField(row != null && row.distanceKm() > 0 ? String.valueOf(row.distanceKm()) : "120", 8);
            this.fromPlaceField = new JTextField(row != null ? nonNull(row.partBFromPlace()) : "Chennai", 16);
            this.fromStateField = new JTextField(row != null ? nonNull(row.partBFromState()) : "33", 6);
            this.reasonCodeCombo = new JComboBox<>(new String[]{
                "1 - Due to Break Down", "2 - Due to Transshipment", "3 - Others", "4 - First Time"
            });
            this.remarksField = new JTextField("Part-B updated in Swing", 24);

            JPanel form = new JPanel(new GridLayout(0, 2, 8, 5));
            form.setBackground(BrandSwingTheme.WHITE);
            form.add(new JLabel("Transport Mode:"));
            form.add(transportModeCombo);
            form.add(new JLabel("Vehicle Type (R=Regular / O=ODC):"));
            form.add(vehicleTypeCombo);
            form.add(new JLabel("Vehicle Number:"));
            form.add(vehicleNoField);
            form.add(new JLabel("Transporter ID (GSTIN/Transin):"));
            form.add(transporterIdField);
            form.add(new JLabel("Transporter Name:"));
            form.add(transporterNameField);
            form.add(new JLabel("Transport Doc No (LR/RR/AWB):"));
            form.add(transportDocNoField);
            form.add(new JLabel("Transport Doc Date (YYYY-MM-DD):"));
            form.add(transportDocDateField);
            form.add(new JLabel("Approx Distance (km):"));
            form.add(distanceKmField);
            form.add(new JLabel("From Place:"));
            form.add(fromPlaceField);
            form.add(new JLabel("From State Code (2-digit):"));
            form.add(fromStateField);
            form.add(new JLabel("Update Reason Code:"));
            form.add(reasonCodeCombo);
            form.add(new JLabel("Remarks:"));
            form.add(remarksField);
            add(new JScrollPane(form), BorderLayout.CENTER);
        }

        public JTextField vehicleNoField() {
            return vehicleNoField;
        }

        public JTextField distanceKmField() {
            return distanceKmField;
        }

        public StatutoryDtos.EwayBillGenerateRequest buildGenerateRequest() {
            return new StatutoryDtos.EwayBillGenerateRequest(
                blankToNull(transporterIdField.getText()),
                blankToNull(transporterNameField.getText()),
                String.valueOf(transportModeCombo.getSelectedItem()),
                parseIntOrDefault(distanceKmField.getText(), 100),
                blankToNull(vehicleNoField.getText()),
                String.valueOf(vehicleTypeCombo.getSelectedItem()),
                blankToNull(transportDocNoField.getText()),
                parseDateOrNull(transportDocDateField.getText())
            );
        }

        public StatutoryDtos.EwayBillPartBUpdateRequest buildPartBUpdateRequest() {
            String rc = String.valueOf(reasonCodeCombo.getSelectedItem());
            return new StatutoryDtos.EwayBillPartBUpdateRequest(
                String.valueOf(transportModeCombo.getSelectedItem()),
                blankToNull(vehicleNoField.getText()),
                String.valueOf(vehicleTypeCombo.getSelectedItem()),
                blankToNull(transporterIdField.getText()),
                blankToNull(transporterNameField.getText()),
                blankToNull(transportDocNoField.getText()),
                parseDateOrNull(transportDocDateField.getText()),
                blankToNull(fromPlaceField.getText()),
                blankToNull(fromStateField.getText()),
                rc.isEmpty() ? "1" : rc.substring(0, 1),
                blankToNull(remarksField.getText()),
                parseIntOrDefault(distanceKmField.getText(), 100)
            );
        }
    }

    public static final class EwayBillExtendPanel extends JPanel {
        private final JTextField remainingDistanceField;
        private final JTextField fromPlaceField;
        private final JTextField fromStateField;
        private final JTextField vehicleNoField;
        private final JComboBox<String> transportModeCombo;
        private final JComboBox<String> reasonCodeCombo;
        private final JTextField remarksField;
        private final JCheckBox enforce8HourCheck;

        public EwayBillExtendPanel(BrandSwingTheme theme, StatutoryDtos.EwayBillRegisterRowDto row) {
            super(new BorderLayout(8, 8));
            setBackground(BrandSwingTheme.WHITE);
            setPreferredSize(new Dimension(560, 290));

            this.remainingDistanceField = new JTextField("150", 10);
            this.fromPlaceField = new JTextField(row != null && row.partBFromPlace() != null ? row.partBFromPlace() : "Hosur", 16);
            this.fromStateField = new JTextField(row != null && row.partBFromState() != null ? row.partBFromState() : "33", 6);
            this.vehicleNoField = new JTextField(row != null ? nonNull(row.vehicleNo()) : "TN09AB1234", 16);
            this.vehicleNoField.setFont(theme.identifierMonoFont(12));
            this.transportModeCombo = new JComboBox<>(new String[]{"ROAD", "RAIL", "AIR", "SHIP"});
            this.reasonCodeCombo = new JComboBox<>(new String[]{
                "1 - Natural Calamity", "2 - Law & Order Situation", "3 - Transshipment", "4 - Accident", "99 - Others"
            });
            this.remarksField = new JTextField("In transit delay", 24);
            this.enforce8HourCheck = new JCheckBox("Enforce 8-Hour Window Before/After Expiry", true);
            this.enforce8HourCheck.setBackground(BrandSwingTheme.WHITE);

            JPanel form = new JPanel(new GridLayout(0, 2, 8, 5));
            form.setBackground(BrandSwingTheme.WHITE);
            form.add(new JLabel("Remaining Distance (km):"));
            form.add(remainingDistanceField);
            form.add(new JLabel("Current Place:"));
            form.add(fromPlaceField);
            form.add(new JLabel("Current State Code:"));
            form.add(fromStateField);
            form.add(new JLabel("Vehicle Number:"));
            form.add(vehicleNoField);
            form.add(new JLabel("Transport Mode:"));
            form.add(transportModeCombo);
            form.add(new JLabel("Extension Reason Code:"));
            form.add(reasonCodeCombo);
            form.add(new JLabel("Remarks:"));
            form.add(remarksField);
            form.add(new JLabel("8-Hour Window Guard:"));
            form.add(enforce8HourCheck);
            add(form, BorderLayout.CENTER);
        }

        public StatutoryDtos.EwayBillExtendRequest buildRequest() {
            String rc = String.valueOf(reasonCodeCombo.getSelectedItem());
            String code = rc.contains(" ") ? rc.substring(0, rc.indexOf(' ')) : rc;
            return new StatutoryDtos.EwayBillExtendRequest(
                parseIntOrDefault(remainingDistanceField.getText(), 100),
                blankToNull(fromPlaceField.getText()),
                blankToNull(fromStateField.getText()),
                blankToNull(vehicleNoField.getText()),
                String.valueOf(transportModeCombo.getSelectedItem()),
                code,
                blankToNull(remarksField.getText()),
                enforce8HourCheck.isSelected()
            );
        }
    }

    // =========================================================================
    // 5. TDS Challan ITNS 281 Create & Deduction Mapping (`tds.challanMap`)
    // =========================================================================

    public static final class TdsChallanPanel extends JPanel {
        private final JTextField bsrCodeField;
        private final JTextField serialNoField;
        private final JTextField depositDateField;
        private final JComboBox<String> quarterCombo;
        private final JTextField sectionCodeField;
        private final JComboBox<String> minorHeadCombo;
        private final JTextField tdsAmountField;
        private final JTextField surchargeField;
        private final JTextField cessField;
        private final JTextField interestField;
        private final JTextField fee234eField;
        private final Map<UUID, JCheckBox> deductionChecks = new LinkedHashMap<>();

        public TdsChallanPanel(
            BrandSwingTheme theme,
            String defaultQuarter,
            List<StatutoryDtos.TdsDeductionRowDto> unmappedDeductions,
            List<UUID> preselectedIds
        ) {
            super(new BorderLayout(8, 8));
            setBackground(BrandSwingTheme.WHITE);
            setPreferredSize(new Dimension(640, 420));

            this.bsrCodeField = new JTextField("0510001", 10);
            this.bsrCodeField.setFont(theme.identifierMonoFont(12));
            this.serialNoField = new JTextField("00123", 8);
            this.serialNoField.setFont(theme.identifierMonoFont(12));
            this.depositDateField = new JTextField(LocalDate.now().toString(), 12);
            this.quarterCombo = new JComboBox<>(new String[]{"Q1", "Q2", "Q3", "Q4"});
            if (defaultQuarter != null) {
                quarterCombo.setSelectedItem(defaultQuarter);
            }
            String defaultSection = unmappedDeductions != null && !unmappedDeductions.isEmpty()
                && unmappedDeductions.get(0).sectionCode() != null
                ? unmappedDeductions.get(0).sectionCode()
                : "194J";
            this.sectionCodeField = new JTextField(defaultSection, 10);
            this.minorHeadCombo = new JComboBox<>(new String[]{"200", "400"});
            BigDecimal initialSum = BigDecimal.ZERO;
            if (unmappedDeductions != null) {
                for (StatutoryDtos.TdsDeductionRowDto d : unmappedDeductions) {
                    boolean pre = preselectedIds == null || preselectedIds.isEmpty() || preselectedIds.contains(d.id());
                    if (pre) {
                        initialSum = initialSum.add(d.resolvedTds());
                    }
                }
            }
            this.tdsAmountField = new JTextField(initialSum.setScale(2, RoundingMode.HALF_UP).toPlainString(), 14);
            this.tdsAmountField.setFont(theme.amountFont(13));
            this.surchargeField = new JTextField("0.00", 10);
            this.cessField = new JTextField("0.00", 10);
            this.interestField = new JTextField("0.00", 10);
            this.fee234eField = new JTextField("0.00", 10);

            JPanel form = new JPanel(new GridLayout(0, 2, 8, 4));
            form.setBackground(BrandSwingTheme.WHITE);
            form.add(new JLabel("BSR Code (7 digits):"));
            form.add(bsrCodeField);
            form.add(new JLabel("Challan Serial No (5 digits):"));
            form.add(serialNoField);
            form.add(new JLabel("Deposit Date (YYYY-MM-DD):"));
            form.add(depositDateField);
            form.add(new JLabel("Quarter:"));
            form.add(quarterCombo);
            form.add(new JLabel("Section Code:"));
            form.add(sectionCodeField);
            form.add(new JLabel("Minor Head (200=Taxpayer / 400=Reg Assessment):"));
            form.add(minorHeadCombo);
            form.add(new JLabel("TDS / TCS Amount (\u20B9):"));
            form.add(tdsAmountField);
            form.add(new JLabel("Surcharge (\u20B9):"));
            form.add(surchargeField);
            form.add(new JLabel("Education Cess (\u20B9):"));
            form.add(cessField);
            form.add(new JLabel("Interest (\u20B9):"));
            form.add(interestField);
            form.add(new JLabel("Fee u/s 234E (\u20B9):"));
            form.add(fee234eField);
            add(form, BorderLayout.NORTH);

            JPanel dedListPanel = new JPanel(new GridLayout(0, 1, 2, 2));
            dedListPanel.setBackground(BrandSwingTheme.PAPER);
            dedListPanel.setBorder(BorderFactory.createTitledBorder("Map Unlinked Deductions to Challan"));
            if (unmappedDeductions != null && !unmappedDeductions.isEmpty()) {
                for (StatutoryDtos.TdsDeductionRowDto d : unmappedDeductions) {
                    boolean pre = preselectedIds == null || preselectedIds.isEmpty() || preselectedIds.contains(d.id());
                    JCheckBox cb = new JCheckBox(
                        "Vch #" + nonNull(d.voucherNumber()) + " | " + nonNull(d.deducteeName())
                            + " (" + nonNull(d.sectionCode()) + ") — \u20B9 "
                            + StatutoryReportRenderer.fmt(d.resolvedTds()),
                        pre
                    );
                    cb.setBackground(BrandSwingTheme.PAPER);
                    cb.addActionListener(e -> recomputeTdsFromChecked(unmappedDeductions));
                    deductionChecks.put(d.id(), cb);
                    dedListPanel.add(cb);
                }
            } else {
                dedListPanel.add(new JLabel("No unmapped deductions found in selected quarter."));
            }
            add(new JScrollPane(dedListPanel), BorderLayout.CENTER);
        }

        private void recomputeTdsFromChecked(List<StatutoryDtos.TdsDeductionRowDto> unmapped) {
            BigDecimal sum = BigDecimal.ZERO;
            for (StatutoryDtos.TdsDeductionRowDto d : unmapped) {
                JCheckBox cb = deductionChecks.get(d.id());
                if (cb != null && cb.isSelected()) {
                    sum = sum.add(d.resolvedTds());
                }
            }
            tdsAmountField.setText(sum.setScale(2, RoundingMode.HALF_UP).toPlainString());
        }

        public JTextField bsrCodeField() {
            return bsrCodeField;
        }

        public JTextField serialNoField() {
            return serialNoField;
        }

        public JTextField tdsAmountField() {
            return tdsAmountField;
        }

        public List<UUID> selectedDeductionIds() {
            List<UUID> ids = new ArrayList<>();
            for (Map.Entry<UUID, JCheckBox> e : deductionChecks.entrySet()) {
                if (e.getValue().isSelected()) {
                    ids.add(e.getKey());
                }
            }
            return ids;
        }

        public StatutoryDtos.CreateTdsChallanRequest buildCreateRequest(UUID fiscalYearId) {
            return new StatutoryDtos.CreateTdsChallanRequest(
                String.valueOf(quarterCombo.getSelectedItem()),
                fiscalYearId,
                null,
                blankToNull(sectionCodeField.getText()),
                bsrCodeField.getText().trim(),
                serialNoField.getText().trim(),
                parseDateOrNull(depositDateField.getText()),
                null,
                null,
                null,
                normalizeDecimalOrZero(tdsAmountField.getText()),
                normalizeDecimalOrZero(surchargeField.getText()),
                normalizeDecimalOrZero(cessField.getText()),
                normalizeDecimalOrZero(interestField.getText()),
                normalizeDecimalOrZero(fee234eField.getText()),
                "0.00",
                String.valueOf(minorHeadCombo.getSelectedItem()),
                selectedDeductionIds()
            );
        }
    }

    // =========================================================================
    // 6. Quarantine Enter / Recover Ceremony Panel (`audit.quarantineConfirm` / `admin.quarantineRecover`)
    // =========================================================================

    public static final class QuarantineActionPanel extends JPanel {
        private final JTextField reasonOrReceiptField;
        private final JLabel validationLabel;

        public QuarantineActionPanel(BrandSwingTheme theme, boolean recoveryMode, String currentReason) {
            super(new BorderLayout(8, 8));
            setBackground(BrandSwingTheme.WHITE);
            setPreferredSize(new Dimension(560, 175));

            JLabel hdr = new JLabel(
                recoveryMode
                    ? "Recover Installation from Fail-Closed QUARANTINE"
                    : "Enter Fail-Closed System QUARANTINE (Blocks All Writes with 503)"
            );
            hdr.setFont(theme.headingFont(13));
            hdr.setForeground(BrandSwingTheme.ERROR);
            add(hdr, BorderLayout.NORTH);

            this.reasonOrReceiptField = new JTextField("", 34);
            this.reasonOrReceiptField.setFont(theme.bodyFont(13));
            this.validationLabel = new JLabel(
                recoveryMode
                    ? "Active reason: " + nonNull(currentReason) + " — Enter verified recovery receipt / reason (>= 10 chars)."
                    : "Enter mandatory security incident reason (>= 10 chars)."
            );
            this.validationLabel.setFont(theme.bodyFont(12));

            JPanel center = new JPanel(new GridLayout(0, 1, 4, 6));
            center.setBackground(BrandSwingTheme.WHITE);
            center.add(validationLabel);
            center.add(reasonOrReceiptField);
            add(center, BorderLayout.CENTER);
        }

        public JTextField reasonOrReceiptField() {
            return reasonOrReceiptField;
        }

        public String validatedText() {
            String txt = reasonOrReceiptField.getText().trim();
            if (txt.length() < 10) {
                throw new IllegalArgumentException("Mandatory incident/recovery text must be at least 10 characters.");
            }
            return txt;
        }
    }

    // =========================================================================
    // Utilities
    // =========================================================================

    private static void loadJsonFileInto(JPanel parent, JTextField filenameField, JTextArea targetArea) {
        JFileChooser chooser = new JFileChooser();
        int res = chooser.showOpenDialog(parent);
        if (res == JFileChooser.APPROVE_OPTION && chooser.getSelectedFile() != null) {
            try {
                filenameField.setText(chooser.getSelectedFile().getName());
                String content = Files.readString(chooser.getSelectedFile().toPath(), StandardCharsets.UTF_8);
                targetArea.setText(content);
            } catch (IOException ex) {
                targetArea.setText("Failed reading file: " + ex.getMessage());
            }
        }
    }

    private static String normalizeDecimalOrZero(String raw) {
        if (raw == null || raw.isBlank()) {
            return "0.00";
        }
        String cleaned = raw.trim().replace(",", "");
        return new BigDecimal(cleaned).setScale(2, RoundingMode.HALF_UP).toPlainString();
    }

    private static int parseIntOrDefault(String raw, int fallback) {
        if (raw == null || raw.isBlank()) {
            return fallback;
        }
        try {
            return Integer.parseInt(raw.trim());
        } catch (NumberFormatException ex) {
            return fallback;
        }
    }

    private static LocalDate parseDateOrNull(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        try {
            return LocalDate.parse(raw.trim());
        } catch (Exception ex) {
            return null;
        }
    }

    private static String blankToNull(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }

    private static String nonNull(String s) {
        return s == null ? "" : s;
    }
}
