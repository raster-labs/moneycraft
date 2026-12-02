package com.raster.moneycraft.desktop.ui;

import com.raster.moneycraft.desktop.client.dto.DayBookLineBreakupDto;
import com.raster.moneycraft.desktop.client.dto.VoucherSummaryDto;
import com.raster.moneycraft.desktop.keyboard.StateTokenRole;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.FlowLayout;
import java.awt.event.KeyAdapter;
import java.awt.event.KeyEvent;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Deque;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;
import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTable;
import javax.swing.ListSelectionModel;
import javax.swing.table.DefaultTableCellRenderer;
import javax.swing.table.DefaultTableModel;

/**
 * Dedicated live Day Book Register panel ({@code WF-VCH-014}, {@code GAP-W3-SWG-006}).
 *
 * <p>Starts with zero fake seeded rows, enforces canonical deterministic ordering
 * {@code (voucherDate ASC, voucherTypeName ASC, naturalVoucherNumber ASC, id ASC)}, maintains
 * sticky footer totals strictly excluding hidden, {@code CANCELLED}, {@code OPTIONAL},
 * {@code MEMORANDUM}, {@code REVERSING_JOURNAL}, and {@code POST_DATED} vouchers, and supports
 * {@code Enter}, {@code Alt+A}, {@code Alt+I}, {@code Alt+2}, {@code Alt+X}, {@code Alt+D},
 * {@code Space}/{@code Ctrl+Space}, {@code Alt+R}/{@code Alt+U}/{@code Ctrl+U},
 * {@code Alt+F1}, single-row {@code Shift+Enter}, {@code F4}, and {@code Alt+Q}/{@code Ctrl+O}.
 */
public final class DayBookPanel extends JPanel {

    private static final Color SELECTED_ROW_BG = new Color(0xE0, 0xF2, 0xF1);
    private static final Color DETAIL_ROW_BG = new Color(0xF6, 0xFA, 0xF9);
    private static final Color CANCELLED_FG = new Color(0x9E, 0x9E, 0x9E);

    private record DisplayRow(
        VoucherSummaryDto voucher,
        boolean detailLine,
        String detailText
    ) {
    }

    private final DefaultTableModel tableModel;
    private final JTable dayBookTable;
    private final JLabel filterSummaryLabel;
    private final JLabel selectionCounterLabel;
    private final JLabel hiddenCounterLabel;
    private final JLabel totalDebitLabel;
    private final JLabel totalCreditLabel;
    private final JCheckBox includeOptionalCheckBox;
    private final JCheckBox includeCancelledCheckBox;
    private final JCheckBox includePostDatedCheckBox;

    private final List<VoucherSummaryDto> loadedVouchers = new ArrayList<>();
    private final List<DisplayRow> displayRows = new ArrayList<>();
    private final Set<UUID> selectedVoucherIds = new LinkedHashSet<>();
    private final Set<UUID> hiddenVoucherIds = new LinkedHashSet<>();
    private final Deque<List<UUID>> hiddenHistoryStack = new ArrayDeque<>();
    private final Set<UUID> explodedVoucherIds = new LinkedHashSet<>();

    private boolean detailedMode;
    private UUID filterVoucherTypeId;
    private String filterVoucherTypeName;
    private BigDecimal visibleTotalDebit = BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);
    private BigDecimal visibleTotalCredit = BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);

    private Consumer<VoucherSummaryDto> onAlterVoucher;
    private Consumer<VoucherSummaryDto> onAddVoucher;
    private Consumer<VoucherSummaryDto> onInsertVoucher;
    private Consumer<VoucherSummaryDto> onDuplicateVoucher;
    private Consumer<VoucherSummaryDto> onCancelVoucher;
    private Consumer<VoucherSummaryDto> onDeleteVoucher;
    private Consumer<VoucherSummaryDto> onEditLogVoucher;
    private Runnable onFilterVoucherTypeRequested;
    private Runnable onReloadRequested;

    public DayBookPanel(BrandSwingTheme theme, DefaultTableModel sharedTableModel) {
        super(new BorderLayout(8, 8));
        Objects.requireNonNull(theme, "theme must not be null");
        this.tableModel = Objects.requireNonNull(sharedTableModel, "sharedTableModel must not be null");

        setBackground(BrandSwingTheme.WHITE);
        setBorder(BorderFactory.createEmptyBorder(10, 12, 10, 12));

        this.filterSummaryLabel = new JLabel("Day Book | All Voucher Types");
        this.filterSummaryLabel.setFont(theme.headingFont(14));
        this.filterSummaryLabel.setForeground(BrandSwingTheme.INK);

        this.selectionCounterLabel = new JLabel("0 selected");
        this.selectionCounterLabel.setFont(theme.bodyFont(12));
        this.selectionCounterLabel.setForeground(BrandSwingTheme.FOLD);

        this.hiddenCounterLabel = new JLabel("0 hidden");
        this.hiddenCounterLabel.setFont(theme.bodyFont(12));
        this.hiddenCounterLabel.setForeground(BrandSwingTheme.INK);

        this.includeOptionalCheckBox = new JCheckBox("Optional", true);
        this.includeOptionalCheckBox.setBackground(BrandSwingTheme.PAPER);
        this.includeOptionalCheckBox.addActionListener(e -> triggerReload());

        this.includeCancelledCheckBox = new JCheckBox("Cancelled", true);
        this.includeCancelledCheckBox.setBackground(BrandSwingTheme.PAPER);
        this.includeCancelledCheckBox.addActionListener(e -> triggerReload());

        this.includePostDatedCheckBox = new JCheckBox("Post-Dated", true);
        this.includePostDatedCheckBox.setBackground(BrandSwingTheme.PAPER);
        this.includePostDatedCheckBox.addActionListener(e -> triggerReload());

        JButton filterTypeBtn = theme.createStyledActionButton("Filter Type [F4]", StateTokenRole.ACTION_SECONDARY);
        filterTypeBtn.addActionListener(e -> {
            if (onFilterVoucherTypeRequested != null) {
                onFilterVoucherTypeRequested.run();
            }
        });

        JButton alterBtn = theme.createStyledActionButton("Alter [Enter]", StateTokenRole.ACTION_PRIMARY);
        alterBtn.addActionListener(e -> triggerAlterHighlighted());

        JButton addBtn = theme.createStyledActionButton("Add [Alt+A]", StateTokenRole.ACTION_SECONDARY);
        addBtn.addActionListener(e -> triggerAddAtHighlighted());

        JButton dupBtn = theme.createStyledActionButton("Duplicate [Alt+2]", StateTokenRole.ACTION_SECONDARY);
        dupBtn.addActionListener(e -> triggerDuplicateHighlighted());

        JButton insertBtn = theme.createStyledActionButton("Insert [Alt+I]", StateTokenRole.ACTION_SECONDARY);
        insertBtn.addActionListener(e -> triggerInsertAtHighlighted());

        JButton cancelBtn = theme.createStyledActionButton("Cancel [Alt+X]", StateTokenRole.ACTION_DANGER);
        cancelBtn.addActionListener(e -> triggerCancelHighlighted());

        JButton deleteBtn = theme.createStyledActionButton("Delete [Alt+D]", StateTokenRole.ACTION_DANGER);
        deleteBtn.addActionListener(e -> triggerDeleteHighlighted());

        JPanel topHeader = new JPanel(new BorderLayout(8, 4));
        topHeader.setBackground(BrandSwingTheme.WHITE);
        topHeader.add(filterSummaryLabel, BorderLayout.WEST);

        JPanel statusCounters = new JPanel(new FlowLayout(FlowLayout.RIGHT, 10, 0));
        statusCounters.setBackground(BrandSwingTheme.WHITE);
        statusCounters.add(selectionCounterLabel);
        statusCounters.add(hiddenCounterLabel);
        topHeader.add(statusCounters, BorderLayout.EAST);

        JPanel actionToolbar = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 4));
        actionToolbar.setBackground(BrandSwingTheme.PAPER);
        actionToolbar.add(filterTypeBtn);
        actionToolbar.add(includeOptionalCheckBox);
        actionToolbar.add(includeCancelledCheckBox);
        actionToolbar.add(includePostDatedCheckBox);
        actionToolbar.add(alterBtn);
        actionToolbar.add(addBtn);
        actionToolbar.add(dupBtn);
        actionToolbar.add(insertBtn);
        actionToolbar.add(cancelBtn);
        actionToolbar.add(deleteBtn);

        JPanel north = new JPanel(new BorderLayout(4, 4));
        north.setBackground(BrandSwingTheme.WHITE);
        north.add(topHeader, BorderLayout.NORTH);
        north.add(actionToolbar, BorderLayout.SOUTH);
        add(north, BorderLayout.NORTH);

        this.dayBookTable = new JTable(tableModel) {
            @Override
            public boolean isCellEditable(int row, int column) {
                return false;
            }
        };
        this.dayBookTable.setFont(theme.amountFont(13));
        this.dayBookTable.setRowHeight(24);
        this.dayBookTable.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        this.dayBookTable.setDefaultRenderer(Object.class, new DayBookCellRenderer());
        this.dayBookTable.addKeyListener(new KeyAdapter() {
            @Override
            public void keyPressed(KeyEvent e) {
                if (e.getKeyCode() == KeyEvent.VK_ENTER && e.getModifiersEx() == 0) {
                    e.consume();
                    triggerAlterHighlighted();
                }
            }
        });
        add(new JScrollPane(dayBookTable), BorderLayout.CENTER);

        this.totalDebitLabel = new JLabel("Total Debit: \u20B9 0.00");
        this.totalDebitLabel.setFont(theme.amountFont(14));
        this.totalDebitLabel.setForeground(BrandSwingTheme.INK);

        this.totalCreditLabel = new JLabel("Total Credit: \u20B9 0.00");
        this.totalCreditLabel.setFont(theme.amountFont(14));
        this.totalCreditLabel.setForeground(BrandSwingTheme.INK);

        JLabel footerLegend = new JLabel(
            "Space: Select | Alt+R: Hide | Alt+U/Ctrl+U: Restore | Alt+F1: Detailed | Shift+Enter: Explode Row | Alt+Q/Ctrl+O: Edit Log"
        );
        footerLegend.setFont(theme.bodyFont(11));
        footerLegend.setForeground(BrandSwingTheme.INK);

        JPanel totalsRight = new JPanel(new FlowLayout(FlowLayout.RIGHT, 16, 2));
        totalsRight.setBackground(BrandSwingTheme.PAPER);
        totalsRight.add(totalDebitLabel);
        totalsRight.add(totalCreditLabel);

        JPanel footer = new JPanel(new BorderLayout(8, 0));
        footer.setBackground(BrandSwingTheme.PAPER);
        footer.setBorder(BorderFactory.createEmptyBorder(6, 8, 6, 8));
        footer.add(footerLegend, BorderLayout.WEST);
        footer.add(totalsRight, BorderLayout.EAST);
        add(footer, BorderLayout.SOUTH);
    }

    public void setOnAlterVoucher(Consumer<VoucherSummaryDto> handler) {
        this.onAlterVoucher = handler;
    }

    public void setOnAddVoucher(Consumer<VoucherSummaryDto> handler) {
        this.onAddVoucher = handler;
    }

    public void setOnInsertVoucher(Consumer<VoucherSummaryDto> handler) {
        this.onInsertVoucher = handler;
    }

    public void setOnDuplicateVoucher(Consumer<VoucherSummaryDto> handler) {
        this.onDuplicateVoucher = handler;
    }

    public void setOnCancelVoucher(Consumer<VoucherSummaryDto> handler) {
        this.onCancelVoucher = handler;
    }

    public void setOnDeleteVoucher(Consumer<VoucherSummaryDto> handler) {
        this.onDeleteVoucher = handler;
    }

    public void setOnEditLogVoucher(Consumer<VoucherSummaryDto> handler) {
        this.onEditLogVoucher = handler;
    }

    public void setOnFilterVoucherTypeRequested(Runnable handler) {
        this.onFilterVoucherTypeRequested = handler;
    }

    public void setOnReloadRequested(Runnable handler) {
        this.onReloadRequested = handler;
    }

    public void populateVouchers(List<VoucherSummaryDto> vouchers) {
        loadedVouchers.clear();
        selectedVoucherIds.clear();
        hiddenVoucherIds.clear();
        hiddenHistoryStack.clear();
        explodedVoucherIds.clear();
        if (vouchers != null) {
            loadedVouchers.addAll(vouchers);
            loadedVouchers.sort(CANONICAL_DAY_BOOK_COMPARATOR);
        }
        rebuildVisibleTable(0);
    }

    public void setVoucherTypeFilter(UUID voucherTypeId, String voucherTypeName) {
        this.filterVoucherTypeId = voucherTypeId;
        this.filterVoucherTypeName = voucherTypeName;
        this.filterSummaryLabel.setText(
            voucherTypeName == null || voucherTypeName.isBlank()
                ? "Day Book | All Voucher Types"
                : "Day Book | Filter: " + voucherTypeName
        );
    }

    public UUID filterVoucherTypeId() {
        return filterVoucherTypeId;
    }

    public String filterVoucherTypeName() {
        return filterVoucherTypeName;
    }

    public boolean isIncludeOptional() {
        return includeOptionalCheckBox.isSelected();
    }

    public boolean isIncludeCancelled() {
        return includeCancelledCheckBox.isSelected();
    }

    public boolean isIncludePostDated() {
        return includePostDatedCheckBox.isSelected();
    }

    public void setBasisFlags(boolean includeOptional, boolean includeCancelled, boolean includePostDated) {
        includeOptionalCheckBox.setSelected(includeOptional);
        includeCancelledCheckBox.setSelected(includeCancelled);
        includePostDatedCheckBox.setSelected(includePostDated);
    }

    public JTable dayBookTable() {
        return dayBookTable;
    }

    public DefaultTableModel tableModel() {
        return tableModel;
    }

    public BigDecimal visibleTotalDebit() {
        return visibleTotalDebit;
    }

    public BigDecimal visibleTotalCredit() {
        return visibleTotalCredit;
    }

    public JLabel totalDebitLabel() {
        return totalDebitLabel;
    }

    public JLabel totalCreditLabel() {
        return totalCreditLabel;
    }

    public JLabel selectionCounterLabel() {
        return selectionCounterLabel;
    }

    public JLabel hiddenCounterLabel() {
        return hiddenCounterLabel;
    }

    public boolean isDetailedMode() {
        return detailedMode;
    }

    public Set<UUID> explodedVoucherIds() {
        return Set.copyOf(explodedVoucherIds);
    }

    public Set<UUID> selectedVoucherIds() {
        return Set.copyOf(selectedVoucherIds);
    }

    public Set<Integer> selectedRowIndices() {
        Set<Integer> indices = new LinkedHashSet<>();
        for (int i = 0; i < displayRows.size(); i++) {
            DisplayRow dr = displayRows.get(i);
            if (!dr.detailLine() && dr.voucher() != null && selectedVoucherIds.contains(dr.voucher().id())) {
                indices.add(i);
            }
        }
        return Set.copyOf(indices);
    }

    public int visibleVoucherRowCount() {
        int count = 0;
        for (DisplayRow dr : displayRows) {
            if (!dr.detailLine()) {
                count++;
            }
        }
        return count;
    }

    public Optional<VoucherSummaryDto> highlightedVoucher() {
        int row = dayBookTable.getSelectedRow();
        if (row < 0 && !displayRows.isEmpty()) {
            row = 0;
        }
        if (row >= 0 && row < displayRows.size()) {
            return Optional.ofNullable(displayRows.get(row).voucher());
        }
        return Optional.empty();
    }

    public void selectTableRow(int rowIndex) {
        if (rowIndex >= 0 && rowIndex < tableModel.getRowCount()) {
            dayBookTable.setRowSelectionInterval(rowIndex, rowIndex);
        }
    }

    public void toggleSelectHighlightedRow() {
        Optional<VoucherSummaryDto> current = highlightedVoucher();
        if (current.isEmpty() || current.get().id() == null) {
            return;
        }
        UUID id = current.get().id();
        if (!selectedVoucherIds.remove(id)) {
            selectedVoucherIds.add(id);
        }
        int row = Math.max(0, dayBookTable.getSelectedRow());
        rebuildVisibleTable(row);
    }

    public void toggleSelectAllVisibleRows() {
        List<UUID> visibleIds = new ArrayList<>();
        for (DisplayRow dr : displayRows) {
            if (!dr.detailLine() && dr.voucher() != null && dr.voucher().id() != null) {
                visibleIds.add(dr.voucher().id());
            }
        }
        if (visibleIds.isEmpty()) {
            return;
        }
        boolean allAlreadySelected = selectedVoucherIds.containsAll(visibleIds);
        if (allAlreadySelected) {
            selectedVoucherIds.clear();
        } else {
            selectedVoucherIds.addAll(visibleIds);
        }
        rebuildVisibleTable(Math.max(0, dayBookTable.getSelectedRow()));
    }

    public void hideSelectedOrFocusedRows() {
        List<UUID> batchToHide = new ArrayList<>();
        if (!selectedVoucherIds.isEmpty()) {
            for (DisplayRow dr : displayRows) {
                if (!dr.detailLine() && dr.voucher() != null && selectedVoucherIds.contains(dr.voucher().id())) {
                    batchToHide.add(dr.voucher().id());
                }
            }
            selectedVoucherIds.removeAll(batchToHide);
        } else {
            highlightedVoucher().map(VoucherSummaryDto::id).ifPresent(batchToHide::add);
        }
        if (batchToHide.isEmpty()) {
            return;
        }
        hiddenVoucherIds.addAll(batchToHide);
        hiddenHistoryStack.push(List.copyOf(batchToHide));
        rebuildVisibleTable(Math.max(0, dayBookTable.getSelectedRow()));
    }

    public void restoreLastHiddenBatch() {
        if (hiddenHistoryStack.isEmpty()) {
            return;
        }
        List<UUID> lastBatch = hiddenHistoryStack.pop();
        hiddenVoucherIds.removeAll(lastBatch);
        rebuildVisibleTable(Math.max(0, dayBookTable.getSelectedRow()));
    }

    public void restoreAllHiddenRows() {
        if (hiddenVoucherIds.isEmpty()) {
            return;
        }
        hiddenVoucherIds.clear();
        hiddenHistoryStack.clear();
        rebuildVisibleTable(Math.max(0, dayBookTable.getSelectedRow()));
    }

    public void toggleDetailedMode() {
        this.detailedMode = !this.detailedMode;
        rebuildVisibleTable(Math.max(0, dayBookTable.getSelectedRow()));
    }

    public void setDetailedMode(boolean detailed) {
        this.detailedMode = detailed;
        rebuildVisibleTable(Math.max(0, dayBookTable.getSelectedRow()));
    }

    /**
     * Explodes or collapses ONLY the highlighted voucher's constituent {@code lineBreakups} and
     * {@code narration} without flipping global {@code detailedMode} ({@code Shift+Enter}).
     */
    public boolean toggleExplodeHighlightedRow() {
        Optional<VoucherSummaryDto> current = highlightedVoucher();
        if (current.isEmpty() || current.get().id() == null) {
            return false;
        }
        UUID id = current.get().id();
        boolean expanded;
        if (explodedVoucherIds.contains(id)) {
            explodedVoucherIds.remove(id);
            expanded = false;
        } else {
            explodedVoucherIds.add(id);
            expanded = true;
        }
        rebuildVisibleTable(Math.max(0, dayBookTable.getSelectedRow()));
        return expanded;
    }

    public void markVoucherCancelledInPlace(UUID voucherId, long newVersionNo) {
        for (int i = 0; i < loadedVouchers.size(); i++) {
            VoucherSummaryDto v = loadedVouchers.get(i);
            if (Objects.equals(v.id(), voucherId)) {
                loadedVouchers.set(i, new VoucherSummaryDto(
                    v.id(),
                    v.voucherDate(),
                    v.effectiveDate(),
                    v.voucherTypeId(),
                    v.voucherTypeName(),
                    v.voucherTypeCategory(),
                    v.voucherNumber(),
                    "CANCELLED",
                    v.postingNature(),
                    v.persistedView(),
                    "(Cancelled)",
                    BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP),
                    BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP),
                    v.narration(),
                    newVersionNo > 0 ? newVersionNo : v.versionNo() + 1,
                    v.alterId(),
                    List.of(),
                    v.createdBy(),
                    v.createdByName(),
                    v.approvedBy(),
                    v.postedBy(),
                    v.approvalPolicy(),
                    v.rejectedBy(),
                    v.rejectedAt(),
                    v.rejectionReason(),
                    v.isPostDated()
                ));
                break;
            }
        }
        rebuildVisibleTable(Math.max(0, dayBookTable.getSelectedRow()));
    }

    public void removeDeletedVoucherInPlace(UUID voucherId) {
        loadedVouchers.removeIf(v -> Objects.equals(v.id(), voucherId));
        selectedVoucherIds.remove(voucherId);
        hiddenVoucherIds.remove(voucherId);
        explodedVoucherIds.remove(voucherId);
        rebuildVisibleTable(Math.max(0, dayBookTable.getSelectedRow()));
    }

    public void triggerAlterHighlighted() {
        highlightedVoucher().ifPresent(v -> {
            if (onAlterVoucher != null) {
                onAlterVoucher.accept(v);
            }
        });
    }

    public void triggerAddAtHighlighted() {
        if (onAddVoucher != null) {
            onAddVoucher.accept(highlightedVoucher().orElse(null));
        }
    }

    public void triggerInsertAtHighlighted() {
        if (onInsertVoucher != null) {
            onInsertVoucher.accept(highlightedVoucher().orElse(null));
        }
    }

    public void triggerDuplicateHighlighted() {
        highlightedVoucher().ifPresent(v -> {
            if (onDuplicateVoucher != null) {
                onDuplicateVoucher.accept(v);
            }
        });
    }

    public void triggerCancelHighlighted() {
        highlightedVoucher().ifPresent(v -> {
            if (onCancelVoucher != null) {
                onCancelVoucher.accept(v);
            }
        });
    }

    public void triggerDeleteHighlighted() {
        highlightedVoucher().ifPresent(v -> {
            if (onDeleteVoucher != null) {
                onDeleteVoucher.accept(v);
            }
        });
    }

    public void triggerEditLogHighlighted() {
        highlightedVoucher().ifPresent(v -> {
            if (onEditLogVoucher != null) {
                onEditLogVoucher.accept(v);
            }
        });
    }

    private void triggerReload() {
        if (onReloadRequested != null) {
            onReloadRequested.run();
        }
    }

    private void rebuildVisibleTable(int preferredSelection) {
        displayRows.clear();
        tableModel.setRowCount(0);

        BigDecimal sumDr = BigDecimal.ZERO;
        BigDecimal sumCr = BigDecimal.ZERO;

        for (VoucherSummaryDto v : loadedVouchers) {
            if (v.id() != null && hiddenVoucherIds.contains(v.id())) {
                continue;
            }
            String statusDisplay = formatStatusAndFlags(v);
            boolean selected = v.id() != null && selectedVoucherIds.contains(v.id());
            String baseParticulars = v.primaryParticulars() != null && !v.primaryParticulars().isBlank()
                ? v.primaryParticulars()
                : (v.narration() != null && !v.narration().isBlank() ? v.narration() : v.voucherTypeName());
            String particulars = (selected ? "[x] " : "") + baseParticulars;

            BigDecimal rowDr = v.totalDebit() == null ? BigDecimal.ZERO : v.totalDebit();
            BigDecimal rowCr = v.totalCredit() == null ? BigDecimal.ZERO : v.totalCredit();

            if (contributesToDayBookTotals(v)) {
                sumDr = sumDr.add(rowDr);
                sumCr = sumCr.add(rowCr);
            }

            displayRows.add(new DisplayRow(v, false, null));
            tableModel.addRow(new Object[]{
                v.voucherDate() != null ? v.voucherDate().toString() : "",
                particulars,
                v.voucherTypeName() != null ? v.voucherTypeName() : "",
                v.voucherNumber() != null ? v.voucherNumber() : "",
                formatAmount(rowDr),
                formatAmount(rowCr),
                statusDisplay
            });

            boolean expandThis = detailedMode || (v.id() != null && explodedVoucherIds.contains(v.id()));
            if (expandThis) {
                if (v.lineBreakups() != null && !v.lineBreakups().isEmpty()) {
                    for (DayBookLineBreakupDto b : v.lineBreakups()) {
                        String side = b.side() != null ? b.side().toUpperCase(Locale.ROOT) : "";
                        String amt = formatAmount(b.amount());
                        String detail = "    " + (b.ledgerName() != null ? b.ledgerName() : "Line " + b.lineNo())
                            + " (" + side + ")";
                        displayRows.add(new DisplayRow(v, true, detail));
                        tableModel.addRow(new Object[]{
                            "",
                            detail,
                            "",
                            "",
                            "DR".equals(side) ? amt : "",
                            "CR".equals(side) ? amt : "",
                            ""
                        });
                    }
                }
                if (v.narration() != null && !v.narration().isBlank()) {
                    String narLine = "    Narration: " + v.narration().trim();
                    displayRows.add(new DisplayRow(v, true, narLine));
                    tableModel.addRow(new Object[]{"", narLine, "", "", "", "", ""});
                }
            }
        }

        this.visibleTotalDebit = sumDr.setScale(2, RoundingMode.HALF_UP);
        this.visibleTotalCredit = sumCr.setScale(2, RoundingMode.HALF_UP);
        this.totalDebitLabel.setText("Total Debit: \u20B9 " + visibleTotalDebit.toPlainString());
        this.totalCreditLabel.setText("Total Credit: \u20B9 " + visibleTotalCredit.toPlainString());
        this.selectionCounterLabel.setText(selectedVoucherIds.size() + " selected");
        this.hiddenCounterLabel.setText(hiddenVoucherIds.size() + " hidden");

        if (tableModel.getRowCount() > 0) {
            int clamped = Math.max(0, Math.min(preferredSelection, tableModel.getRowCount() - 1));
            dayBookTable.setRowSelectionInterval(clamped, clamped);
        }
    }

    /**
     * Enforces {@code WF-VCH-014}: only active {@code NORMAL}, non-cancelled, non-post-dated
     * vouchers contribute to Day Book footer totals.
     */
    public static boolean contributesToDayBookTotals(VoucherSummaryDto v) {
        if (v == null) {
            return false;
        }
        String status = v.status() == null ? "" : v.status().trim().toUpperCase(Locale.ROOT);
        if ("CANCELLED".equals(status) || "REJECTED".equals(status) || "REVERSED".equals(status)) {
            return false;
        }
        String nature = v.postingNature() == null ? "NORMAL" : v.postingNature().trim().toUpperCase(Locale.ROOT);
        if (!"NORMAL".equals(nature)) {
            return false;
        }
        return !v.isPostDated();
    }

    private static String formatStatusAndFlags(VoucherSummaryDto v) {
        String base = v.status() != null && !v.status().isBlank() ? v.status() : "POSTED";
        List<String> badges = new ArrayList<>();
        badges.add(base);
        String nature = v.postingNature();
        if (nature != null && !"NORMAL".equalsIgnoreCase(nature)) {
            badges.add(nature.toUpperCase(Locale.ROOT));
        }
        if (v.isPostDated()) {
            badges.add("POST-DATED");
        }
        return String.join(" | ", badges);
    }

    private static String formatAmount(BigDecimal val) {
        return (val == null ? BigDecimal.ZERO : val).setScale(2, RoundingMode.HALF_UP).toPlainString();
    }

    public static final Comparator<VoucherSummaryDto> CANONICAL_DAY_BOOK_COMPARATOR = (a, b) -> {
        int dateCmp = Comparator.nullsLast(Comparator.<java.time.LocalDate>naturalOrder())
            .compare(a.voucherDate(), b.voucherDate());
        if (dateCmp != 0) {
            return dateCmp;
        }
        String typeA = a.voucherTypeName() == null ? "" : a.voucherTypeName().toLowerCase(Locale.ROOT);
        String typeB = b.voucherTypeName() == null ? "" : b.voucherTypeName().toLowerCase(Locale.ROOT);
        int typeCmp = typeA.compareTo(typeB);
        if (typeCmp != 0) {
            return typeCmp;
        }
        int numCmp = compareVoucherNumbersNaturally(a.voucherNumber(), b.voucherNumber());
        if (numCmp != 0) {
            return numCmp;
        }
        String idA = a.id() == null ? "" : a.id().toString();
        String idB = b.id() == null ? "" : b.id().toString();
        return idA.compareTo(idB);
    };

    private static int compareVoucherNumbersNaturally(String a, String b) {
        String sa = a == null ? "" : a.trim();
        String sb = b == null ? "" : b.trim();
        if (sa.equals(sb)) {
            return 0;
        }
        if (sa.matches("\\d+") && sb.matches("\\d+")) {
            return new BigDecimal(sa).compareTo(new BigDecimal(sb));
        }
        return sa.compareToIgnoreCase(sb);
    }

    private final class DayBookCellRenderer extends DefaultTableCellRenderer {
        @Override
        public Component getTableCellRendererComponent(
            JTable table,
            Object value,
            boolean isSelected,
            boolean hasFocus,
            int row,
            int column
        ) {
            Component c = super.getTableCellRendererComponent(table, value, isSelected, hasFocus, row, column);
            if (row >= 0 && row < displayRows.size()) {
                DisplayRow dr = displayRows.get(row);
                if (!isSelected) {
                    if (dr.detailLine()) {
                        c.setBackground(DETAIL_ROW_BG);
                        c.setForeground(BrandSwingTheme.INK);
                    } else if (dr.voucher() != null && dr.voucher().id() != null
                        && selectedVoucherIds.contains(dr.voucher().id())) {
                        c.setBackground(SELECTED_ROW_BG);
                        c.setForeground(BrandSwingTheme.INK);
                    } else {
                        c.setBackground(BrandSwingTheme.WHITE);
                        c.setForeground(
                            dr.voucher() != null && "CANCELLED".equalsIgnoreCase(dr.voucher().status())
                                ? CANCELLED_FG
                                : BrandSwingTheme.INK
                        );
                    }
                }
            }
            return c;
        }
    }
}
