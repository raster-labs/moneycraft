package com.raster.moneycraft.desktop.ui;

import com.raster.moneycraft.desktop.client.dto.SupplyChainDtos;
import java.awt.BorderLayout;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.event.KeyAdapter;
import java.awt.event.KeyEvent;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;
import javax.swing.BorderFactory;
import javax.swing.JComboBox;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTable;
import javax.swing.JTextField;
import javax.swing.ListSelectionModel;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import javax.swing.table.DefaultTableModel;

/**
 * Keyboard-first Open Order &amp; Pending Tracking Picker modal ({@code voucher.openOrderPicker},
 * {@code GAP-W4-SWG-002}, {@code KEY-INV-012}).
 *
 * <p>Supports {@code ArrowUp}/{@code ArrowDown} navigation, {@code Space} multi-select toggle,
 * {@code Enter} apply, {@code Alt+W} pre-close callback on highlighted order, and live search across
 * {@code SALES_ORDER}, {@code PURCHASE_ORDER}, {@code JOB_WORK_OUT_ORDER}, and {@code JOB_WORK_IN_ORDER}.
 */
public final class OpenOrderPickerDialog extends JPanel {

    public static final String[] ORDER_TYPES = new String[]{
        "SALES_ORDER",
        "PURCHASE_ORDER",
        "JOB_WORK_OUT_ORDER",
        "JOB_WORK_IN_ORDER"
    };

    private final JComboBox<String> orderTypeCombo;
    private final JTextField searchField;
    private final JLabel statusLabel;
    private final DefaultTableModel tableModel;
    private final JTable ordersTable;

    private final List<SupplyChainDtos.OpenOrderLineDto> allOrders = new ArrayList<>();
    private final List<SupplyChainDtos.OpenOrderLineDto> visibleOrders = new ArrayList<>();
    private final Set<UUID> checkedAllocationIds = new LinkedHashSet<>();

    private Consumer<String> onOrderTypeChanged;
    private Runnable onApplyRequested;
    private Consumer<SupplyChainDtos.OpenOrderLineDto> onPrecloseRequested;

    public OpenOrderPickerDialog(BrandSwingTheme theme, String initialOrderType) {
        super(new BorderLayout(8, 8));
        Objects.requireNonNull(theme, "theme must not be null");
        setBackground(BrandSwingTheme.WHITE);
        setBorder(BorderFactory.createEmptyBorder(8, 8, 8, 8));
        setPreferredSize(new Dimension(920, 380));

        this.orderTypeCombo = new JComboBox<>(ORDER_TYPES);
        this.orderTypeCombo.setFont(theme.bodyFont(12));
        if (initialOrderType != null && !initialOrderType.isBlank()) {
            this.orderTypeCombo.setSelectedItem(initialOrderType.trim().toUpperCase(Locale.ROOT));
        }
        this.orderTypeCombo.addActionListener(e -> {
            if (onOrderTypeChanged != null) {
                Object sel = orderTypeCombo.getSelectedItem();
                if (sel != null) {
                    onOrderTypeChanged.accept(sel.toString());
                }
            }
        });

        this.searchField = new JTextField(22);
        this.searchField.setFont(theme.bodyFont(12));
        this.searchField.getDocument().addDocumentListener(new DocumentListener() {
            @Override
            public void insertUpdate(DocumentEvent e) {
                rebuildTable();
            }

            @Override
            public void removeUpdate(DocumentEvent e) {
                rebuildTable();
            }

            @Override
            public void changedUpdate(DocumentEvent e) {
                rebuildTable();
            }
        });

        JPanel filterBar = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 4));
        filterBar.setBackground(BrandSwingTheme.PAPER);
        filterBar.add(new JLabel("Order Type:"));
        filterBar.add(orderTypeCombo);
        filterBar.add(new JLabel("Filter (Order / Tracking / Item / Party):"));
        filterBar.add(searchField);
        add(filterBar, BorderLayout.NORTH);

        this.tableModel = new DefaultTableModel(
            new Object[]{
                "Sel", "Order No.", "Tracking No.", "Party", "Stock Item",
                "Due On", "Overdue", "Ordered", "Deliv/Recd", "Billed", "Pending", "Rate (\u20B9)", "Status"
            },
            0
        ) {
            @Override
            public boolean isCellEditable(int row, int column) {
                return false;
            }
        };
        this.ordersTable = new JTable(tableModel);
        this.ordersTable.setFont(theme.amountFont(12));
        this.ordersTable.setRowHeight(24);
        this.ordersTable.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        this.ordersTable.addKeyListener(new KeyAdapter() {
            @Override
            public void keyPressed(KeyEvent e) {
                if (e.getKeyCode() == KeyEvent.VK_SPACE) {
                    toggleCheckedForHighlightedRow();
                    e.consume();
                } else if (e.getKeyCode() == KeyEvent.VK_ENTER && e.getModifiersEx() == 0) {
                    if (onApplyRequested != null) {
                        onApplyRequested.run();
                    }
                    e.consume();
                } else if (e.getKeyCode() == KeyEvent.VK_W && e.isAltDown()) {
                    highlightedOrder().ifPresent(ord -> {
                        if (onPrecloseRequested != null) {
                            onPrecloseRequested.accept(ord);
                        }
                    });
                    e.consume();
                }
            }
        });
        add(new JScrollPane(ordersTable), BorderLayout.CENTER);

        this.statusLabel = new JLabel(
            "ArrowUp/Down: navigate | Space: toggle select | Enter / [A]: Apply Selected | Alt+W: Pre-Close | Esc / [C]: Close"
        );
        this.statusLabel.setFont(theme.bodyFont(12));
        this.statusLabel.setForeground(BrandSwingTheme.FOLD);
        add(statusLabel, BorderLayout.SOUTH);
    }

    public void setOnOrderTypeChanged(Consumer<String> handler) {
        this.onOrderTypeChanged = handler;
    }

    public void setOnApplyRequested(Runnable handler) {
        this.onApplyRequested = handler;
    }

    public void setOnPrecloseRequested(Consumer<SupplyChainDtos.OpenOrderLineDto> handler) {
        this.onPrecloseRequested = handler;
    }

    public void setOrders(List<SupplyChainDtos.OpenOrderLineDto> orders) {
        allOrders.clear();
        checkedAllocationIds.clear();
        if (orders != null) {
            allOrders.addAll(orders);
        }
        rebuildTable();
    }

    public void setStatusText(String text) {
        statusLabel.setText(text == null ? "" : text);
    }

    public String selectedOrderType() {
        Object sel = orderTypeCombo.getSelectedItem();
        return sel == null ? "SALES_ORDER" : sel.toString();
    }

    public JTable ordersTable() {
        return ordersTable;
    }

    public JTextField searchField() {
        return searchField;
    }

    public JComboBox<String> orderTypeCombo() {
        return orderTypeCombo;
    }

    public List<SupplyChainDtos.OpenOrderLineDto> visibleOrders() {
        return List.copyOf(visibleOrders);
    }

    public Optional<SupplyChainDtos.OpenOrderLineDto> highlightedOrder() {
        int row = ordersTable.getSelectedRow();
        if (row < 0 && !visibleOrders.isEmpty()) {
            row = 0;
        }
        if (row >= 0 && row < visibleOrders.size()) {
            return Optional.of(visibleOrders.get(row));
        }
        return Optional.empty();
    }

    public void toggleCheckedForHighlightedRow() {
        int row = ordersTable.getSelectedRow();
        if (row < 0 || row >= visibleOrders.size()) {
            return;
        }
        SupplyChainDtos.OpenOrderLineDto ord = visibleOrders.get(row);
        UUID key = resolveOrderKey(ord);
        if (checkedAllocationIds.contains(key)) {
            checkedAllocationIds.remove(key);
        } else {
            checkedAllocationIds.add(key);
        }
        tableModel.setValueAt(checkedAllocationIds.contains(key) ? "[X]" : "[ ]", row, 0);
        updateSelectionStatus();
    }

    public List<SupplyChainDtos.OpenOrderLineDto> resolveSelectedOrders() {
        List<SupplyChainDtos.OpenOrderLineDto> result = new ArrayList<>();
        if (!checkedAllocationIds.isEmpty()) {
            for (SupplyChainDtos.OpenOrderLineDto ord : visibleOrders) {
                if (checkedAllocationIds.contains(resolveOrderKey(ord))) {
                    result.add(ord);
                }
            }
            return List.copyOf(result);
        }
        highlightedOrder().ifPresent(result::add);
        return List.copyOf(result);
    }

    private void rebuildTable() {
        visibleOrders.clear();
        tableModel.setRowCount(0);
        String needle = searchField.getText() == null ? "" : searchField.getText().trim().toLowerCase(Locale.ROOT);
        for (SupplyChainDtos.OpenOrderLineDto ord : allOrders) {
            if (!needle.isEmpty()) {
                String haystack = (nonNull(ord.orderNo()) + " " + nonNull(ord.trackingNo()) + " "
                    + nonNull(ord.partyLedgerName()) + " " + nonNull(ord.stockItemName()) + " "
                    + nonNull(ord.status())).toLowerCase(Locale.ROOT);
                if (!haystack.contains(needle)) {
                    continue;
                }
            }
            visibleOrders.add(ord);
            UUID key = resolveOrderKey(ord);
            tableModel.addRow(new Object[]{
                checkedAllocationIds.contains(key) ? "[X]" : "[ ]",
                nonNull(ord.orderNo()),
                nonNull(ord.trackingNo()),
                nonNull(ord.partyLedgerName()),
                nonNull(ord.stockItemName()),
                ord.dueDate() != null ? ord.dueDate().toString() : "",
                ord.overdueDays() > 0 ? ord.overdueDays() + "d" : "0d",
                fmtQty(ord.orderedQty()),
                fmtQty(ord.deliveredReceivedQty()),
                fmtQty(ord.billedQty()),
                fmtQty(ord.pendingQty()),
                fmtAmt(ord.rate()),
                nonNull(ord.status())
            });
        }
        if (tableModel.getRowCount() > 0) {
            ordersTable.setRowSelectionInterval(0, 0);
        }
        updateSelectionStatus();
    }

    private void updateSelectionStatus() {
        if (visibleOrders.isEmpty()) {
            statusLabel.setText("No matching open orders or pending tracking notes.");
            return;
        }
        statusLabel.setText(
            visibleOrders.size() + " open order/tracking line(s) | Checked: " + checkedAllocationIds.size()
                + " | Space: toggle | Enter/[A]: Apply | Alt+W: Pre-Close"
        );
    }

    private static UUID resolveOrderKey(SupplyChainDtos.OpenOrderLineDto ord) {
        if (ord.orderAllocationId() != null) {
            return ord.orderAllocationId();
        }
        if (ord.orderVoucherId() != null) {
            return ord.orderVoucherId();
        }
        return UUID.nameUUIDFromBytes(
            (nonNull(ord.orderNo()) + "|" + nonNull(ord.trackingNo()) + "|" + nonNull(ord.stockItemName()))
                .getBytes(java.nio.charset.StandardCharsets.UTF_8)
        );
    }

    private static String nonNull(String s) {
        return s == null ? "" : s;
    }

    private static String fmtQty(BigDecimal val) {
        return (val == null ? BigDecimal.ZERO : val).setScale(3, RoundingMode.HALF_UP).toPlainString();
    }

    private static String fmtAmt(BigDecimal val) {
        return (val == null ? BigDecimal.ZERO : val).setScale(2, RoundingMode.HALF_UP).toPlainString();
    }
}
