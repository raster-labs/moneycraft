package com.raster.moneycraft.desktop.ui;

import com.raster.moneycraft.desktop.client.dto.SupplyChainDtos;
import java.awt.BorderLayout;
import java.awt.Dimension;
import java.awt.GridLayout;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.Objects;
import javax.swing.BorderFactory;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JTextField;

/**
 * Audited Order Pre-Close modal panel ({@code order.preclose}, {@code Alt+W},
 * {@code GAP-W4-SWG-002}, {@code GAP-W4-SWG-005}, {@code KEY-INV-030}).
 *
 * <p>Validates exact {@link BigDecimal} {@code 0 < precloseQty <= pendingQty} and mandatory
 * non-blank reason before emitting {@link SupplyChainDtos.PrecloseOrderRequest}.
 */
public final class OrderPrecloseDialog extends JPanel {

    private final SupplyChainDtos.OpenOrderLineDto targetOrder;
    private final BigDecimal maxPendingQty;
    private final JTextField precloseQtyField;
    private final JTextField precloseDateField;
    private final JTextField reasonField;
    private final JLabel errorLabel;

    public OrderPrecloseDialog(
        BrandSwingTheme theme,
        SupplyChainDtos.OpenOrderLineDto targetOrder,
        LocalDate defaultDate
    ) {
        super(new BorderLayout(8, 8));
        Objects.requireNonNull(theme, "theme must not be null");
        this.targetOrder = Objects.requireNonNull(targetOrder, "targetOrder must not be null");
        BigDecimal pending = targetOrder.pendingQty() != null ? targetOrder.pendingQty() : BigDecimal.ZERO;
        this.maxPendingQty = pending.setScale(3, RoundingMode.HALF_UP);

        setBackground(BrandSwingTheme.WHITE);
        setBorder(BorderFactory.createEmptyBorder(10, 12, 10, 12));
        setPreferredSize(new Dimension(560, 260));

        String orderDesc = "Order #" + nonNull(targetOrder.orderNo())
            + " | " + nonNull(targetOrder.partyLedgerName())
            + " | Item: " + nonNull(targetOrder.stockItemName())
            + " | Pending: " + this.maxPendingQty.toPlainString()
            + " " + nonNull(targetOrder.uomSymbol());
        JLabel summaryLabel = new JLabel(orderDesc);
        summaryLabel.setFont(theme.headingFont(13));
        summaryLabel.setForeground(BrandSwingTheme.INK);
        add(summaryLabel, BorderLayout.NORTH);

        this.precloseQtyField = new JTextField(this.maxPendingQty.toPlainString(), 14);
        this.precloseQtyField.setFont(theme.amountFont(13));

        LocalDate effDate = defaultDate != null ? defaultDate : LocalDate.now();
        this.precloseDateField = new JTextField(effDate.toString(), 14);
        this.precloseDateField.setFont(theme.identifierMonoFont(13));

        this.reasonField = new JTextField(28);
        this.reasonField.setFont(theme.bodyFont(13));

        JPanel form = new JPanel(new GridLayout(4, 2, 8, 8));
        form.setBackground(BrandSwingTheme.WHITE);
        form.add(new JLabel("Ordered / Pending Qty:"));
        form.add(new JLabel(
            fmtQty(targetOrder.orderedQty()) + " ordered / " + this.maxPendingQty.toPlainString() + " pending"
        ));
        form.add(new JLabel("Pre-Close Qty (> 0 and <= Pending):"));
        form.add(precloseQtyField);
        form.add(new JLabel("Pre-Close Date (YYYY-MM-DD):"));
        form.add(precloseDateField);
        form.add(new JLabel("Pre-Close Reason (Mandatory):"));
        form.add(reasonField);
        add(form, BorderLayout.CENTER);

        this.errorLabel = new JLabel(" ");
        this.errorLabel.setFont(theme.bodyFont(12));
        this.errorLabel.setForeground(BrandSwingTheme.ERROR);
        add(errorLabel, BorderLayout.SOUTH);
    }

    public SupplyChainDtos.PrecloseOrderRequest validateAndBuild() {
        errorLabel.setText(" ");
        BigDecimal qty = parseDecimal(precloseQtyField.getText());
        if (qty == null || qty.signum() <= 0) {
            errorLabel.setText("Pre-Close Qty must be strictly greater than 0.");
            return null;
        }
        if (maxPendingQty.signum() > 0 && qty.compareTo(maxPendingQty) > 0) {
            errorLabel.setText(
                "Pre-Close Qty (" + qty.toPlainString() + ") cannot exceed Pending Qty ("
                    + maxPendingQty.toPlainString() + ")."
            );
            return null;
        }
        String reason = reasonField.getText() == null ? "" : reasonField.getText().trim();
        if (reason.isEmpty()) {
            errorLabel.setText("Pre-Close Reason is mandatory.");
            return null;
        }
        LocalDate date;
        try {
            date = LocalDate.parse(precloseDateField.getText().trim());
        } catch (DateTimeParseException ex) {
            errorLabel.setText("Invalid Pre-Close Date (use YYYY-MM-DD).");
            return null;
        }
        return new SupplyChainDtos.PrecloseOrderRequest(
            qty.setScale(3, RoundingMode.HALF_UP),
            reason,
            date,
            targetOrder.versionNo()
        );
    }

    public SupplyChainDtos.OpenOrderLineDto targetOrder() {
        return targetOrder;
    }

    public JTextField precloseQtyField() {
        return precloseQtyField;
    }

    public JTextField precloseDateField() {
        return precloseDateField;
    }

    public JTextField reasonField() {
        return reasonField;
    }

    public JLabel errorLabel() {
        return errorLabel;
    }

    private static BigDecimal parseDecimal(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        try {
            return new BigDecimal(raw.replace(",", "").trim());
        } catch (NumberFormatException ex) {
            return null;
        }
    }

    private static String fmtQty(BigDecimal val) {
        return (val == null ? BigDecimal.ZERO : val).setScale(3, RoundingMode.HALF_UP).toPlainString();
    }

    private static String nonNull(String s) {
        return s == null ? "" : s;
    }
}
