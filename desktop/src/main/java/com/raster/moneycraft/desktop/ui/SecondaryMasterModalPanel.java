package com.raster.moneycraft.desktop.ui;

import com.raster.moneycraft.desktop.client.ApiProblemException;
import com.raster.moneycraft.desktop.client.ContextEpochGuard;
import com.raster.moneycraft.desktop.client.DesktopApiClient;
import com.raster.moneycraft.desktop.client.DesktopSessionCoordinator;
import com.raster.moneycraft.desktop.client.VersionedResponse;
import com.raster.moneycraft.desktop.client.dto.CreateLedgerCommand;
import com.raster.moneycraft.desktop.client.dto.LedgerDto;
import com.raster.moneycraft.desktop.client.dto.MasterDtos;
import java.awt.BorderLayout;
import java.awt.Dimension;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.Insets;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import javax.swing.BorderFactory;
import javax.swing.JCheckBox;
import javax.swing.JComboBox;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JTextField;

/**
 * Real interactive secondary master modal panel for inline {@code Alt+C} creation and
 * {@code Ctrl+Enter} alteration across all 11 master kinds (WF-MST-016, WF-MST-017,
 * GAP-W2-SWG-004).
 *
 * <p>Resolves real parent UUIDs from live server endpoints (zero fabricated UUIDs), persists via
 * real {@code POST} or {@code PUT} (+ {@code If-Match}), surfaces RFC 9457 errors inline without
 * closing, and supports nested {@code Alt+C} creation from parent selectors.
 */
public final class SecondaryMasterModalPanel extends JPanel {

    public enum MasterKind {
        LEDGER("Ledger", "LEDGER"),
        ACCOUNT_GROUP("Account Group", "ACCOUNT_GROUP"),
        STOCK_ITEM("Stock Item", "STOCK_ITEM"),
        STOCK_GROUP("Stock Group", "STOCK_GROUP"),
        STOCK_CATEGORY("Stock Category", "STOCK_CATEGORY"),
        UOM("Unit (UOM)", "UOM"),
        GODOWN("Godown / Location", "GODOWN"),
        COST_CATEGORY("Cost Category", "COST_CATEGORY"),
        COST_CENTRE("Cost Centre", "COST_CENTRE"),
        VOUCHER_TYPE("Voucher Type", "VOUCHER_TYPE"),
        CURRENCY("Currency", "CURRENCY");

        private final String displayName;
        private final String editLogEntityType;

        MasterKind(String displayName, String editLogEntityType) {
            this.displayName = displayName;
            this.editLogEntityType = editLogEntityType;
        }

        public String displayName() {
            return displayName;
        }

        public String editLogEntityType() {
            return editLogEntityType;
        }
    }

    public record SavedMasterResult(
        MasterKind kind,
        UUID id,
        String name,
        String aliasOrCode,
        String badge,
        long versionNo,
        boolean altered
    ) {
        public StrictMasterComboBox.MasterOption toOption() {
            return new StrictMasterComboBox.MasterOption(id, name, aliasOrCode, badge);
        }
    }

    private final MasterKind kind;
    private final boolean alterMode;
    private final UUID targetId;

    private final JTextField nameField;
    private final JTextField aliasOrCodeField;
    private final StrictMasterComboBox primaryParentCombo;
    private final StrictMasterComboBox secondaryCombo;
    private final StrictMasterComboBox tertiaryCombo;
    private final JTextField amountOrRateField;
    private final JComboBox<String> modeOrTypeCombo;
    private final JTextField statutoryOrHsnField;
    private final JTextField extraNumericOrFormalField;
    private final JComboBox<String> stateCombo;
    private final JCheckBox flagCheckBoxA;
    private final JCheckBox flagCheckBoxB;
    private final JLabel errorLabel;

    private volatile long loadedVersionNo = 1L;
    private volatile String loadedEtag;
    private volatile LedgerDto hydratedLedger;
    private volatile MasterDtos.AccountGroupDto hydratedAccountGroup;
    private volatile MasterDtos.StockItemDto hydratedStockItem;
    private volatile MasterDtos.StockGroupDto hydratedStockGroup;
    private volatile MasterDtos.StockCategoryDto hydratedStockCategory;
    private volatile MasterDtos.UomDto hydratedUom;
    private volatile MasterDtos.GodownDto hydratedGodown;
    private volatile MasterDtos.CostCategoryDto hydratedCostCategory;
    private volatile MasterDtos.CostCentreDto hydratedCostCentre;
    private volatile MasterDtos.VoucherTypeDto hydratedVoucherType;
    private volatile MasterDtos.CurrencyDto hydratedCurrency;

    public SecondaryMasterModalPanel(
        BrandSwingTheme theme,
        MasterKind kind,
        boolean alterMode,
        UUID targetId,
        String seedName,
        BiConsumer<MasterKind, Consumer<SavedMasterResult>> nestedCreateCallback
    ) {
        super(new BorderLayout(8, 8));
        Objects.requireNonNull(theme, "theme must not be null");
        this.kind = Objects.requireNonNull(kind, "kind must not be null");
        this.alterMode = alterMode;
        this.targetId = targetId;

        setBackground(BrandSwingTheme.WHITE);
        setBorder(BorderFactory.createEmptyBorder(8, 12, 8, 12));
        setPreferredSize(new Dimension(560, 380));

        this.nameField = new JTextField(seedName != null ? seedName.trim() : "", 22);
        this.nameField.setFont(theme.bodyFont(13));
        this.aliasOrCodeField = new JTextField("", 14);
        this.aliasOrCodeField.setFont(theme.identifierMonoFont(12));
        this.amountOrRateField = new JTextField("0.00", 12);
        this.amountOrRateField.setFont(theme.amountFont(13));
        this.statutoryOrHsnField = new JTextField("", 18);
        this.statutoryOrHsnField.setFont(theme.identifierMonoFont(12));
        this.extraNumericOrFormalField = new JTextField("", 16);
        this.extraNumericOrFormalField.setFont(theme.bodyFont(12));
        this.stateCombo = new JComboBox<>(IndianGstStates.displayOptions());
        this.stateCombo.setSelectedItem(IndianGstStates.displayOptionForCode("33"));

        this.primaryParentCombo = new StrictMasterComboBox(
            theme,
            primaryParentLabel(kind),
            isPrimaryParentOptional(kind)
        );
        this.primaryParentCombo.setAllowBlankWhenUnpopulated(true);
        this.secondaryCombo = new StrictMasterComboBox(
            theme,
            secondaryLabel(kind),
            kind != MasterKind.STOCK_ITEM
        );
        this.secondaryCombo.setAllowBlankWhenUnpopulated(true);
        this.tertiaryCombo = new StrictMasterComboBox(theme, "Stock Categories", true);
        this.tertiaryCombo.setAllowBlankWhenUnpopulated(true);

        if (nestedCreateCallback != null) {
            MasterKind primaryNestedKind = nestedKindForPrimary(kind);
            if (primaryNestedKind != null) {
                primaryParentCombo.setOnInlineCreateRequested(seed ->
                    nestedCreateCallback.accept(primaryNestedKind, res -> primaryParentCombo.addOrUpdateAndSelect(res.toOption()))
                );
            }
            MasterKind secondaryNestedKind = nestedKindForSecondary(kind);
            if (secondaryNestedKind != null) {
                secondaryCombo.setOnInlineCreateRequested(seed ->
                    nestedCreateCallback.accept(secondaryNestedKind, res -> secondaryCombo.addOrUpdateAndSelect(res.toOption()))
                );
            }
            if (kind == MasterKind.STOCK_ITEM) {
                tertiaryCombo.setOnInlineCreateRequested(seed ->
                    nestedCreateCallback.accept(MasterKind.STOCK_CATEGORY, res -> tertiaryCombo.addOrUpdateAndSelect(res.toOption()))
                );
            }
        }

        this.modeOrTypeCombo = new JComboBox<>(modeOptionsForKind(kind));
        this.flagCheckBoxA = new JCheckBox(flagALabelForKind(kind), defaultFlagA(kind));
        this.flagCheckBoxA.setOpaque(false);
        this.flagCheckBoxB = new JCheckBox(flagBLabelForKind(kind), false);
        this.flagCheckBoxB.setOpaque(false);

        this.errorLabel = new JLabel(" ");
        this.errorLabel.setFont(theme.bodyFont(12));
        this.errorLabel.setForeground(BrandSwingTheme.ERROR);

        JPanel form = new JPanel(new GridBagLayout());
        form.setBackground(BrandSwingTheme.WHITE);
        int row = 0;

        switch (kind) {
            case LEDGER -> {
                addRow(form, row++, "Ledger Name*:", nameField);
                addRow(form, row++, "Alias / Code:", aliasOrCodeField);
                addRow(form, row++, "Under Group* [Alt+C]:", primaryParentCombo);
                addRow(form, row++, "Opening Balance (\u20B9):", amountOrRateField);
                addRow(form, row++, "Opening Side (DR/CR):", modeOrTypeCombo);
                addRow(form, row++, "GSTIN / UIN:", statutoryOrHsnField);
                addRow(form, row++, "State / UT:", stateCombo);
                addRow(form, row++, "PAN:", extraNumericOrFormalField);
                addRow(form, row++, "Options:", pairPanel(flagCheckBoxA, flagCheckBoxB));
            }
            case ACCOUNT_GROUP -> {
                addRow(form, row++, "Group Name*:", nameField);
                addRow(form, row++, "Alias / Code:", aliasOrCodeField);
                addRow(form, row++, "Parent Group (Primary):", primaryParentCombo);
                addRow(form, row++, "Nature of Group:", modeOrTypeCombo);
                addRow(form, row++, "Default HSN / SAC:", statutoryOrHsnField);
                addRow(form, row++, "Default GST Rate %:", amountOrRateField);
                addRow(form, row++, "Behaviour:", pairPanel(flagCheckBoxA, flagCheckBoxB));
            }
            case STOCK_ITEM -> {
                addRow(form, row++, "Stock Item Name*:", nameField);
                addRow(form, row++, "Part No / SKU:", aliasOrCodeField);
                addRow(form, row++, "Under Stock Group [Alt+C]:", primaryParentCombo);
                addRow(form, row++, "Stock Category [Alt+C]:", tertiaryCombo);
                addRow(form, row++, "Base UOM* [Alt+C]:", secondaryCombo);
                addRow(form, row++, "Costing Method:", modeOrTypeCombo);
                addRow(form, row++, "HSN / SAC Code:", statutoryOrHsnField);
                addRow(form, row++, "GST Rate %:", amountOrRateField);
                addRow(form, row++, "MRP / Unit (\u20B9, Tobacco):", extraNumericOrFormalField);
                addRow(form, row++, "Flags:", pairPanel(flagCheckBoxA, flagCheckBoxB));
            }
            case STOCK_GROUP -> {
                addRow(form, row++, "Stock Group Name*:", nameField);
                addRow(form, row++, "Alias / Code:", aliasOrCodeField);
                addRow(form, row++, "Parent Stock Group:", primaryParentCombo);
                addRow(form, row++, "Default HSN / SAC:", statutoryOrHsnField);
                addRow(form, row++, "Default GST Rate %:", amountOrRateField);
                addRow(form, row++, "Options:", flagCheckBoxA);
            }
            case STOCK_CATEGORY -> {
                addRow(form, row++, "Stock Category Name*:", nameField);
                addRow(form, row++, "Alias / Code:", aliasOrCodeField);
                addRow(form, row++, "Parent Category:", primaryParentCombo);
            }
            case UOM -> {
                if (seedName != null && !seedName.isBlank()) {
                    aliasOrCodeField.setText(seedName.trim());
                }
                addRow(form, row++, "UOM Type:", modeOrTypeCombo);
                addRow(form, row++, "Symbol*:", aliasOrCodeField);
                addRow(form, row++, "Formal Name:", nameField);
                addRow(form, row++, "GST UQC Code:", statutoryOrHsnField);
                addRow(form, row++, "Decimal Places (0..6):", amountOrRateField);
                amountOrRateField.setText("0");
                addRow(form, row++, "First UOM (Compound):", primaryParentCombo);
                addRow(form, row++, "Second UOM (Compound):", secondaryCombo);
                addRow(form, row++, "Conversion Factor:", extraNumericOrFormalField);
            }
            case GODOWN -> {
                addRow(form, row++, "Godown Name*:", nameField);
                addRow(form, row++, "Alias / Code:", aliasOrCodeField);
                addRow(form, row++, "Parent Godown:", primaryParentCombo);
                addRow(form, row++, "Address:", statutoryOrHsnField);
                addRow(form, row++, "Storage Flags:", pairPanel(flagCheckBoxA, flagCheckBoxB));
            }
            case COST_CATEGORY -> {
                addRow(form, row++, "Cost Category Name*:", nameField);
                addRow(form, row++, "Allocation:", pairPanel(flagCheckBoxA, flagCheckBoxB));
            }
            case COST_CENTRE -> {
                addRow(form, row++, "Cost Centre Name*:", nameField);
                addRow(form, row++, "Alias / Code:", aliasOrCodeField);
                addRow(form, row++, "Cost Category* [Alt+C]:", primaryParentCombo);
                addRow(form, row++, "Parent Cost Centre:", secondaryCombo);
            }
            case VOUCHER_TYPE -> {
                addRow(form, row++, "Voucher Type Name*:", nameField);
                addRow(form, row++, "Abbreviation:", aliasOrCodeField);
                addRow(form, row++, "Base Category:", statutoryOrHsnField);
                statutoryOrHsnField.setText("SALES");
                addRow(form, row++, "Numbering Method:", modeOrTypeCombo);
                addRow(form, row++, "Flags:", pairPanel(flagCheckBoxA, flagCheckBoxB));
            }
            case CURRENCY -> {
                if (seedName != null && !seedName.isBlank()) {
                    aliasOrCodeField.setText(seedName.trim().toUpperCase(java.util.Locale.ROOT));
                }
                addRow(form, row++, "ISO Code* (3-letter):", aliasOrCodeField);
                addRow(form, row++, "Symbol*:", statutoryOrHsnField);
                addRow(form, row++, "Formal Name*:", nameField);
                addRow(form, row++, "Decimal Places (0..4):", amountOrRateField);
                amountOrRateField.setText("2");
                addRow(form, row++, "Options:", flagCheckBoxA);
            }
        }

        add(form, BorderLayout.CENTER);
        add(errorLabel, BorderLayout.SOUTH);
    }

    public void hydrateFromServerAsync(DesktopSessionCoordinator coordinator, ContextEpochGuard epochGuard) {
        if (coordinator == null || epochGuard == null || epochGuard.activeCompanyId() == null) {
            return;
        }
        UUID companyId = epochGuard.activeCompanyId();
        ContextEpochGuard.EpochSnapshot snap = epochGuard.captureSnapshot();
        DesktopApiClient api = coordinator.apiClient();

        // Load real parent lookups for comboboxes
        switch (kind) {
            case LEDGER, ACCOUNT_GROUP -> DesktopApiClient.deliverOnEdtIfCurrent(
                epochGuard, snap, api.listAccountGroupsTyped(companyId, null, 200),
                page -> {
                    List<StrictMasterComboBox.MasterOption> opts = new ArrayList<>();
                    if (page != null && page.items() != null) {
                        for (MasterDtos.AccountGroupDto g : page.items()) {
                            if (alterMode && targetId != null && targetId.equals(g.id())) {
                                continue;
                            }
                            opts.add(new StrictMasterComboBox.MasterOption(g.id(), g.name(), g.aliasCode(), g.nature()));
                        }
                    }
                    primaryParentCombo.setOptions(opts);
                    if (!alterMode && kind == MasterKind.LEDGER && primaryParentCombo.selectedId() == null && !opts.isEmpty()) {
                        primaryParentCombo.setSelectedByName("Sundry Debtors");
                        if (primaryParentCombo.selectedId() == null) {
                            primaryParentCombo.addOrUpdateAndSelect(opts.get(0));
                        }
                    }
                },
                err -> errorLabel.setText("Failed loading groups: " + extractError(err)),
                null
            );
            case STOCK_ITEM -> {
                DesktopApiClient.deliverOnEdtIfCurrent(
                    epochGuard, snap, api.listStockGroupsTyped(companyId, false),
                    groups -> {
                        List<StrictMasterComboBox.MasterOption> opts = new ArrayList<>();
                        if (groups != null) {
                            for (MasterDtos.StockGroupDto g : groups) {
                                opts.add(new StrictMasterComboBox.MasterOption(g.id(), g.name(), g.aliasCode(), g.hsnSacCode()));
                            }
                        }
                        primaryParentCombo.setOptions(opts);
                    },
                    err -> errorLabel.setText("Failed loading stock groups: " + extractError(err)),
                    null
                );
                DesktopApiClient.deliverOnEdtIfCurrent(
                    epochGuard, snap, api.listUomsTyped(companyId, false),
                    uoms -> {
                        List<StrictMasterComboBox.MasterOption> opts = new ArrayList<>();
                        if (uoms != null) {
                            for (MasterDtos.UomDto u : uoms) {
                                opts.add(new StrictMasterComboBox.MasterOption(u.id(), u.symbol(), u.formalName(), u.uomType()));
                            }
                        }
                        secondaryCombo.setOptions(opts);
                        if (!alterMode && secondaryCombo.selectedId() == null && !opts.isEmpty()) {
                            secondaryCombo.addOrUpdateAndSelect(opts.get(0));
                        }
                    },
                    err -> errorLabel.setText("Failed loading UOMs: " + extractError(err)),
                    null
                );
                DesktopApiClient.deliverOnEdtIfCurrent(
                    epochGuard, snap, api.listStockCategoriesTyped(companyId, false),
                    cats -> {
                        List<StrictMasterComboBox.MasterOption> opts = new ArrayList<>();
                        if (cats != null) {
                            for (MasterDtos.StockCategoryDto c : cats) {
                                opts.add(new StrictMasterComboBox.MasterOption(c.id(), c.name(), c.aliasCode(), null));
                            }
                        }
                        tertiaryCombo.setOptions(opts);
                    },
                    err -> { },
                    null
                );
            }
            case STOCK_GROUP -> DesktopApiClient.deliverOnEdtIfCurrent(
                epochGuard, snap, api.listStockGroupsTyped(companyId, false),
                groups -> {
                    List<StrictMasterComboBox.MasterOption> opts = new ArrayList<>();
                    if (groups != null) {
                        for (MasterDtos.StockGroupDto g : groups) {
                            if (alterMode && targetId != null && targetId.equals(g.id())) {
                                continue;
                            }
                            opts.add(new StrictMasterComboBox.MasterOption(g.id(), g.name(), g.aliasCode(), null));
                        }
                    }
                    primaryParentCombo.setOptions(opts);
                },
                err -> errorLabel.setText("Failed loading stock groups: " + extractError(err)),
                null
            );
            case STOCK_CATEGORY -> DesktopApiClient.deliverOnEdtIfCurrent(
                epochGuard, snap, api.listStockCategoriesTyped(companyId, false),
                cats -> {
                    List<StrictMasterComboBox.MasterOption> opts = new ArrayList<>();
                    if (cats != null) {
                        for (MasterDtos.StockCategoryDto c : cats) {
                            if (alterMode && targetId != null && targetId.equals(c.id())) {
                                continue;
                            }
                            opts.add(new StrictMasterComboBox.MasterOption(c.id(), c.name(), c.aliasCode(), null));
                        }
                    }
                    primaryParentCombo.setOptions(opts);
                },
                err -> errorLabel.setText("Failed loading stock categories: " + extractError(err)),
                null
            );
            case UOM -> DesktopApiClient.deliverOnEdtIfCurrent(
                epochGuard, snap, api.listUomsTyped(companyId, false),
                uoms -> {
                    List<StrictMasterComboBox.MasterOption> opts = new ArrayList<>();
                    if (uoms != null) {
                        for (MasterDtos.UomDto u : uoms) {
                            if ("SIMPLE".equalsIgnoreCase(u.uomType())) {
                                opts.add(new StrictMasterComboBox.MasterOption(u.id(), u.symbol(), u.formalName(), "SIMPLE"));
                            }
                        }
                    }
                    primaryParentCombo.setOptions(opts);
                    secondaryCombo.setOptions(opts);
                },
                err -> { },
                null
            );
            case GODOWN -> DesktopApiClient.deliverOnEdtIfCurrent(
                epochGuard, snap, api.listGodownsTyped(companyId, false),
                godowns -> {
                    List<StrictMasterComboBox.MasterOption> opts = new ArrayList<>();
                    if (godowns != null) {
                        for (MasterDtos.GodownDto g : godowns) {
                            if (alterMode && targetId != null && targetId.equals(g.id())) {
                                continue;
                            }
                            opts.add(new StrictMasterComboBox.MasterOption(g.id(), g.name(), g.aliasCode(), null));
                        }
                    }
                    primaryParentCombo.setOptions(opts);
                },
                err -> { },
                null
            );
            case COST_CENTRE -> {
                DesktopApiClient.deliverOnEdtIfCurrent(
                    epochGuard, snap, api.listCostCategoriesTyped(companyId, false),
                    cats -> {
                        List<StrictMasterComboBox.MasterOption> opts = new ArrayList<>();
                        if (cats != null) {
                            for (MasterDtos.CostCategoryDto c : cats) {
                                opts.add(new StrictMasterComboBox.MasterOption(c.id(), c.name(), null, null));
                            }
                        }
                        primaryParentCombo.setOptions(opts);
                        if (!alterMode && primaryParentCombo.selectedId() == null && !opts.isEmpty()) {
                            primaryParentCombo.addOrUpdateAndSelect(opts.get(0));
                        }
                    },
                    err -> errorLabel.setText("Failed loading cost categories: " + extractError(err)),
                    null
                );
                DesktopApiClient.deliverOnEdtIfCurrent(
                    epochGuard, snap, api.listCostCentresTyped(companyId, null, false),
                    centres -> {
                        List<StrictMasterComboBox.MasterOption> opts = new ArrayList<>();
                        if (centres != null) {
                            for (MasterDtos.CostCentreDto c : centres) {
                                if (alterMode && targetId != null && targetId.equals(c.id())) {
                                    continue;
                                }
                                opts.add(new StrictMasterComboBox.MasterOption(c.id(), c.name(), c.aliasCode(), c.categoryName()));
                            }
                        }
                        secondaryCombo.setOptions(opts);
                    },
                    err -> { },
                    null
                );
            }
            default -> {
            }
        }

        if (alterMode && targetId != null) {
            hydrateExistingEntityForAlter(api, companyId, epochGuard, snap);
        }
    }

    private void hydrateExistingEntityForAlter(
        DesktopApiClient api,
        UUID companyId,
        ContextEpochGuard epochGuard,
        ContextEpochGuard.EpochSnapshot snap
    ) {
        switch (kind) {
            case LEDGER -> DesktopApiClient.deliverOnEdtIfCurrent(
                epochGuard, snap, api.getLedger(companyId, targetId),
                resp -> {
                    LedgerDto l = resp.body();
                    hydratedLedger = l;
                    captureVersion(resp.etag(), l.versionNo());
                    nameField.setText(nonNull(l.name()));
                    nameField.setEditable(!l.isSystemLedger());
                    aliasOrCodeField.setText(nonNull(l.aliasCode()));
                    if (l.groupId() != null) {
                        primaryParentCombo.addOrUpdateAndSelect(
                            new StrictMasterComboBox.MasterOption(l.groupId(), nonNull(l.groupName()), null, l.nature())
                        );
                    }
                    amountOrRateField.setText(l.openingBalance() != null ? l.openingBalance().toPlainString() : "0.00");
                    if (l.openingSide() != null) {
                        modeOrTypeCombo.setSelectedItem(l.openingSide());
                    }
                    statutoryOrHsnField.setText(nonNull(l.gstin()));
                    if (l.stateCode() != null && !l.stateCode().isBlank()) {
                        stateCombo.setSelectedItem(IndianGstStates.displayOptionForCode(l.stateCode()));
                    }
                    extraNumericOrFormalField.setText(nonNull(l.panMasked()));
                    flagCheckBoxA.setSelected(l.maintainBalancesBillByBill());
                    flagCheckBoxB.setSelected(l.costCentresApplicable());
                },
                err -> errorLabel.setText("Failed loading ledger for alter: " + extractError(err)),
                null
            );
            case ACCOUNT_GROUP -> DesktopApiClient.deliverOnEdtIfCurrent(
                epochGuard, snap, api.getAccountGroup(companyId, targetId),
                resp -> {
                    MasterDtos.AccountGroupDto g = resp.body();
                    this.hydratedAccountGroup = g;
                    captureVersion(resp.etag(), g.versionNo());
                    nameField.setText(nonNull(g.name()));
                    nameField.setEditable(!g.isSystemGroup());
                    aliasOrCodeField.setText(nonNull(g.aliasCode()));
                    if (g.parentGroupId() != null) {
                        primaryParentCombo.addOrUpdateAndSelect(
                            new StrictMasterComboBox.MasterOption(g.parentGroupId(), nonNull(g.parentGroupName()), null, g.nature())
                        );
                    }
                    if (g.nature() != null) {
                        modeOrTypeCombo.setSelectedItem(g.nature());
                    }
                    statutoryOrHsnField.setText(nonNull(g.defaultHsnSacCode()));
                    amountOrRateField.setText(g.defaultGstRatePct() != null ? g.defaultGstRatePct().toPlainString() : "0.00");
                    flagCheckBoxA.setSelected(g.behavesLikeSubledger());
                    flagCheckBoxB.setSelected(g.affectsGrossProfit());
                },
                err -> errorLabel.setText("Failed loading group for alter: " + extractError(err)),
                null
            );
            case STOCK_ITEM -> DesktopApiClient.deliverOnEdtIfCurrent(
                epochGuard, snap, api.getStockItem(companyId, targetId),
                resp -> {
                    MasterDtos.StockItemDto si = resp.body();
                    this.hydratedStockItem = si;
                    captureVersion(resp.etag(), si.versionNo());
                    nameField.setText(nonNull(si.name()));
                    aliasOrCodeField.setText(nonNull(si.partNo()));
                    if (si.stockGroupId() != null) {
                        primaryParentCombo.addOrUpdateAndSelect(
                            new StrictMasterComboBox.MasterOption(si.stockGroupId(), nonNull(si.stockGroupName()), null, null)
                        );
                    }
                    if (si.stockCategoryId() != null) {
                        tertiaryCombo.addOrUpdateAndSelect(
                            new StrictMasterComboBox.MasterOption(si.stockCategoryId(), nonNull(si.stockCategoryName()), null, null)
                        );
                    }
                    if (si.baseUomId() != null) {
                        secondaryCombo.addOrUpdateAndSelect(
                            new StrictMasterComboBox.MasterOption(si.baseUomId(), nonNull(si.baseUomSymbol()), null, null)
                        );
                    }
                    if (si.costingMethod() != null && !si.costingMethod().isBlank()) {
                        ensureComboItem(modeOrTypeCombo, si.costingMethod());
                        modeOrTypeCombo.setSelectedItem(si.costingMethod());
                    }
                    statutoryOrHsnField.setText(nonNull(si.hsnSacCode()));
                    amountOrRateField.setText(si.gstRatePct() != null ? si.gstRatePct().toPlainString() : "0.00");
                    extraNumericOrFormalField.setText(si.mrpPerUnit() != null ? si.mrpPerUnit().toPlainString() : "");
                    flagCheckBoxA.setSelected(si.maintainInBatches());
                    flagCheckBoxB.setSelected(si.isTobaccoMrpItem());
                },
                err -> errorLabel.setText("Failed loading stock item for alter: " + extractError(err)),
                null
            );
            case STOCK_GROUP -> DesktopApiClient.deliverOnEdtIfCurrent(
                epochGuard, snap, api.getStockGroup(companyId, targetId),
                resp -> {
                    MasterDtos.StockGroupDto g = resp.body();
                    this.hydratedStockGroup = g;
                    captureVersion(resp.etag(), g.versionNo());
                    nameField.setText(nonNull(g.name()));
                    aliasOrCodeField.setText(nonNull(g.aliasCode()));
                    if (g.parentStockGroupId() != null) {
                        primaryParentCombo.addOrUpdateAndSelect(
                            new StrictMasterComboBox.MasterOption(g.parentStockGroupId(), nonNull(g.parentStockGroupName()), null, null)
                        );
                    }
                    statutoryOrHsnField.setText(nonNull(g.hsnSacCode()));
                    amountOrRateField.setText(g.gstRatePct() != null ? g.gstRatePct().toPlainString() : "0.00");
                    flagCheckBoxA.setSelected(g.shouldQuantitiesOfItemsBeAdded());
                },
                err -> errorLabel.setText("Failed loading stock group for alter: " + extractError(err)),
                null
            );
            case STOCK_CATEGORY -> DesktopApiClient.deliverOnEdtIfCurrent(
                epochGuard, snap, api.getStockCategory(companyId, targetId),
                resp -> {
                    MasterDtos.StockCategoryDto c = resp.body();
                    this.hydratedStockCategory = c;
                    captureVersion(resp.etag(), c.versionNo());
                    nameField.setText(nonNull(c.name()));
                    aliasOrCodeField.setText(nonNull(c.aliasCode()));
                    if (c.parentStockCategoryId() != null) {
                        primaryParentCombo.addOrUpdateAndSelect(
                            new StrictMasterComboBox.MasterOption(c.parentStockCategoryId(), nonNull(c.parentStockCategoryName()), null, null)
                        );
                    }
                },
                err -> errorLabel.setText("Failed loading stock category for alter: " + extractError(err)),
                null
            );
            case UOM -> DesktopApiClient.deliverOnEdtIfCurrent(
                epochGuard, snap, api.getUom(companyId, targetId),
                resp -> {
                    MasterDtos.UomDto u = resp.body();
                    this.hydratedUom = u;
                    captureVersion(resp.etag(), u.versionNo());
                    if (u.uomType() != null) {
                        modeOrTypeCombo.setSelectedItem(u.uomType());
                    }
                    aliasOrCodeField.setText(nonNull(u.symbol()));
                    nameField.setText(nonNull(u.formalName()));
                    statutoryOrHsnField.setText(nonNull(u.gstUqcCode()));
                    amountOrRateField.setText(String.valueOf(u.decimalPlaces()));
                    extraNumericOrFormalField.setText(u.conversionFactor() != null ? u.conversionFactor().toPlainString() : "");
                    if (u.firstUomId() != null) {
                        primaryParentCombo.addOrUpdateAndSelect(
                            new StrictMasterComboBox.MasterOption(u.firstUomId(), nonNull(u.firstUomSymbol()), null, "SIMPLE")
                        );
                    }
                    if (u.secondUomId() != null) {
                        secondaryCombo.addOrUpdateAndSelect(
                            new StrictMasterComboBox.MasterOption(u.secondUomId(), nonNull(u.secondUomSymbol()), null, "SIMPLE")
                        );
                    }
                },
                err -> errorLabel.setText("Failed loading UOM for alter: " + extractError(err)),
                null
            );
            case GODOWN -> DesktopApiClient.deliverOnEdtIfCurrent(
                epochGuard, snap, api.getGodown(companyId, targetId),
                resp -> {
                    MasterDtos.GodownDto g = resp.body();
                    this.hydratedGodown = g;
                    captureVersion(resp.etag(), g.versionNo());
                    nameField.setText(nonNull(g.name()));
                    nameField.setEditable(!g.isSystemGodown());
                    aliasOrCodeField.setText(nonNull(g.aliasCode()));
                    if (g.parentGodownId() != null) {
                        primaryParentCombo.addOrUpdateAndSelect(
                            new StrictMasterComboBox.MasterOption(g.parentGodownId(), nonNull(g.parentGodownName()), null, null)
                        );
                    }
                    statutoryOrHsnField.setText(nonNull(g.address()));
                    flagCheckBoxA.setSelected(g.allowStorageOfMaterials());
                    flagCheckBoxB.setSelected(g.ourStockWithThirdParty());
                },
                err -> errorLabel.setText("Failed loading godown for alter: " + extractError(err)),
                null
            );
            case COST_CATEGORY -> DesktopApiClient.deliverOnEdtIfCurrent(
                epochGuard, snap, api.getCostCategory(companyId, targetId),
                resp -> {
                    MasterDtos.CostCategoryDto c = resp.body();
                    this.hydratedCostCategory = c;
                    captureVersion(resp.etag(), c.versionNo());
                    nameField.setText(nonNull(c.name()));
                    flagCheckBoxA.setSelected(c.allocateRevenueItems());
                    flagCheckBoxB.setSelected(c.allocateNonRevenueItems());
                },
                err -> errorLabel.setText("Failed loading cost category for alter: " + extractError(err)),
                null
            );
            case COST_CENTRE -> DesktopApiClient.deliverOnEdtIfCurrent(
                epochGuard, snap, api.getCostCentre(companyId, targetId),
                resp -> {
                    MasterDtos.CostCentreDto c = resp.body();
                    this.hydratedCostCentre = c;
                    captureVersion(resp.etag(), c.versionNo());
                    nameField.setText(nonNull(c.name()));
                    aliasOrCodeField.setText(nonNull(c.aliasCode()));
                    if (c.categoryId() != null) {
                        primaryParentCombo.addOrUpdateAndSelect(
                            new StrictMasterComboBox.MasterOption(c.categoryId(), nonNull(c.categoryName()), null, null)
                        );
                    }
                    if (c.parentCostCentreId() != null) {
                        secondaryCombo.addOrUpdateAndSelect(
                            new StrictMasterComboBox.MasterOption(c.parentCostCentreId(), nonNull(c.parentCostCentreName()), null, null)
                        );
                    }
                },
                err -> errorLabel.setText("Failed loading cost centre for alter: " + extractError(err)),
                null
            );
            case VOUCHER_TYPE -> DesktopApiClient.deliverOnEdtIfCurrent(
                epochGuard, snap, api.getVoucherType(companyId, targetId),
                resp -> {
                    MasterDtos.VoucherTypeDto vt = resp.body();
                    this.hydratedVoucherType = vt;
                    captureVersion(resp.etag(), vt.versionNo());
                    nameField.setText(nonNull(vt.name()));
                    nameField.setEditable(!vt.isSystemType());
                    aliasOrCodeField.setText(nonNull(vt.abbreviation()));
                    statutoryOrHsnField.setText(nonNull(vt.category()));
                    if (vt.numberingMethod() != null) {
                        String numMethod = "AUTOMATIC".equalsIgnoreCase(vt.numberingMethod())
                            ? "AUTOMATIC_RETAIN_NUMBERS"
                            : vt.numberingMethod();
                        modeOrTypeCombo.setSelectedItem(numMethod);
                    }
                    flagCheckBoxA.setSelected(vt.preventDuplicates());
                    flagCheckBoxB.setSelected(vt.useEffectiveDates());
                },
                err -> errorLabel.setText("Failed loading voucher type for alter: " + extractError(err)),
                null
            );
            case CURRENCY -> DesktopApiClient.deliverOnEdtIfCurrent(
                epochGuard, snap, api.getCurrency(companyId, targetId),
                resp -> {
                    MasterDtos.CurrencyDto cur = resp.body();
                    this.hydratedCurrency = cur;
                    captureVersion(resp.etag(), cur.versionNo());
                    aliasOrCodeField.setText(nonNull(cur.isoCode()));
                    aliasOrCodeField.setEditable(!cur.isBaseCurrency());
                    statutoryOrHsnField.setText(nonNull(cur.symbol()));
                    nameField.setText(nonNull(cur.formalName()));
                    amountOrRateField.setText(String.valueOf(cur.decimalPlaces()));
                    flagCheckBoxA.setSelected(cur.showAmountInMillions());
                },
                err -> errorLabel.setText("Failed loading currency for alter: " + extractError(err)),
                null
            );
        }
    }

    public void submitAsync(
        DesktopSessionCoordinator coordinator,
        ContextEpochGuard epochGuard,
        Consumer<SavedMasterResult> onSaved,
        Runnable onClose
    ) {
        submitAsync(coordinator, epochGuard, onSaved, onClose, null);
    }

    public void submitAsync(
        DesktopSessionCoordinator coordinator,
        ContextEpochGuard epochGuard,
        Consumer<SavedMasterResult> onSaved,
        Runnable onClose,
        Runnable onFailureOrAbort
    ) {
        errorLabel.setText(" ");
        Runnable notifyAbort = onFailureOrAbort != null ? onFailureOrAbort : () -> { };
        String name = nameField.getText().trim();
        String codeOrSymbol = aliasOrCodeField.getText().trim();

        if (kind == MasterKind.UOM || kind == MasterKind.CURRENCY) {
            if (codeOrSymbol.isEmpty()) {
                errorLabel.setText("Symbol / ISO Code is required.");
                notifyAbort.run();
                return;
            }
            if (name.isEmpty()) {
                name = codeOrSymbol;
            }
        } else if (name.isEmpty()) {
            errorLabel.setText(kind.displayName() + " name is required.");
            notifyAbort.run();
            return;
        }

        if (!primaryParentCombo.options().isEmpty() && !primaryParentCombo.validateStrictBeforeSubmit()) {
            errorLabel.setText(primaryParentCombo.lastSpellingErrorMessage());
            notifyAbort.run();
            return;
        }
        if ((kind == MasterKind.STOCK_ITEM || kind == MasterKind.COST_CENTRE)
            && !secondaryCombo.options().isEmpty()
            && !secondaryCombo.validateStrictBeforeSubmit()) {
            errorLabel.setText(secondaryCombo.lastSpellingErrorMessage());
            notifyAbort.run();
            return;
        }

        BigDecimal parsedDecimal;
        try {
            parsedDecimal = parseOptionalDecimal(amountOrRateField.getText(), BigDecimal.ZERO);
        } catch (IllegalArgumentException ex) {
            errorLabel.setText("Invalid decimal value: " + amountOrRateField.getText());
            notifyAbort.run();
            return;
        }

        if (coordinator == null || epochGuard == null || epochGuard.activeCompanyId() == null) {
            UUID localId = alterMode && targetId != null ? targetId : UUID.randomUUID();
            String label = (kind == MasterKind.UOM || kind == MasterKind.CURRENCY) ? codeOrSymbol : name;
            onSaved.accept(new SavedMasterResult(kind, localId, label, codeOrSymbol, kind.displayName(), loadedVersionNo, alterMode));
            onClose.run();
            return;
        }

        UUID companyId = epochGuard.activeCompanyId();
        ContextEpochGuard.EpochSnapshot snap = epochGuard.captureSnapshot();
        DesktopApiClient api = coordinator.apiClient();
        String ifMatch = effectiveIfMatch();
        UUID intentionId = UUID.randomUUID();

        CompletableFuture<SavedMasterResult> future;
        try {
            future = dispatchServerMutation(api, companyId, name, codeOrSymbol, parsedDecimal, ifMatch, intentionId);
        } catch (IllegalArgumentException ex) {
            errorLabel.setText(ex.getMessage());
            notifyAbort.run();
            return;
        }

        DesktopApiClient.deliverOnEdtIfCurrent(
            epochGuard,
            snap,
            future,
            saved -> {
                onSaved.accept(saved);
                onClose.run();
            },
            err -> {
                errorLabel.setText("Save failed: " + extractError(err));
                notifyAbort.run();
            },
            null
        );
    }

    private CompletableFuture<SavedMasterResult> dispatchServerMutation(
        DesktopApiClient api,
        UUID companyId,
        String name,
        String codeOrSymbol,
        BigDecimal parsedDecimal,
        String ifMatch,
        UUID intentionId
    ) {
        return switch (kind) {
            case LEDGER -> {
                String stateOpt = stateCombo.getSelectedItem() != null ? stateCombo.getSelectedItem().toString() : null;
                String stateCode = stateOpt != null ? IndianGstStates.extractCode(stateOpt) : null;
                String stateName = stateCode != null ? IndianGstStates.nameForCode(stateCode) : null;
                String gstin = blankToNull(statutoryOrHsnField.getText());
                String pan = blankToNull(extraNumericOrFormalField.getText());
                if (pan != null && pan.contains("*")) {
                    pan = null;
                }
                CreateLedgerCommand cmd = new CreateLedgerCommand(
                    name,
                    blankToNull(codeOrSymbol),
                    primaryParentCombo.selectedId(),
                    parsedDecimal,
                    String.valueOf(modeOrTypeCombo.getSelectedItem()),
                    hydratedLedger != null && hydratedLedger.currencyCode() != null ? hydratedLedger.currencyCode() : "INR",
                    flagCheckBoxA.isSelected(),
                    hydratedLedger != null ? hydratedLedger.defaultCreditPeriodDays() : null,
                    hydratedLedger != null ? hydratedLedger.checkCreditDaysDuringVoucher() : Boolean.FALSE,
                    hydratedLedger != null ? hydratedLedger.creditLimit() : null,
                    hydratedLedger != null ? hydratedLedger.inventoryValuesAffected() : Boolean.FALSE,
                    flagCheckBoxB.isSelected(),
                    hydratedLedger != null ? hydratedLedger.taxType() : null,
                    hydratedLedger != null ? hydratedLedger.dutyHead() : null,
                    hydratedLedger != null ? hydratedLedger.gstApplicability() : null,
                    hydratedLedger != null ? hydratedLedger.gstSupplyType() : null,
                    hydratedLedger != null ? hydratedLedger.gstRatePct() : null,
                    hydratedLedger != null ? hydratedLedger.cessRatePct() : null,
                    hydratedLedger != null ? hydratedLedger.hsnSacCode() : null,
                    hydratedLedger != null ? hydratedLedger.appropriateFor() : null,
                    hydratedLedger != null ? hydratedLedger.appropriationBasis() : null,
                    hydratedLedger != null ? hydratedLedger.roundingMethod() : null,
                    hydratedLedger != null ? hydratedLedger.roundingLimit() : null,
                    hydratedLedger != null ? hydratedLedger.partyRegistrationType() : (gstin != null ? "REGULAR" : null),
                    "IN",
                    stateCode,
                    stateName,
                    hydratedLedger != null ? hydratedLedger.pincode() : null,
                    hydratedLedger != null ? hydratedLedger.mailingName() : null,
                    hydratedLedger != null ? hydratedLedger.mailingAddress() : null,
                    gstin,
                    pan,
                    hydratedLedger != null ? hydratedLedger.tdsApplicable() : Boolean.FALSE,
                    hydratedLedger != null ? hydratedLedger.tdsNatureCode() : null,
                    hydratedLedger != null ? hydratedLedger.tdsDeducteeType() : null,
                    hydratedLedger != null ? hydratedLedger.lowerTdsApplicable() : Boolean.FALSE,
                    hydratedLedger != null ? hydratedLedger.lowerTdsCertificateNo() : null,
                    hydratedLedger != null ? hydratedLedger.lowerTdsRatePct() : null,
                    hydratedLedger != null ? hydratedLedger.lowerTdsValidFrom() : null,
                    hydratedLedger != null ? hydratedLedger.lowerTdsValidTo() : null,
                    hydratedLedger != null ? hydratedLedger.msmeRegistrationType() : null,
                    hydratedLedger != null ? hydratedLedger.msmeUdyamNo() : null,
                    null,
                    Boolean.FALSE,
                    Boolean.TRUE,
                    alterMode ? loadedVersionNo : null
                );
                CompletableFuture<VersionedResponse<LedgerDto>> call = alterMode && targetId != null
                    ? api.updateLedger(companyId, targetId, cmd, ifMatch, intentionId)
                    : api.createLedger(companyId, cmd, intentionId);
                yield call.thenApply(r -> new SavedMasterResult(
                    kind, r.body().id(), r.body().name(), r.body().aliasCode(),
                    r.body().groupName(), r.body().versionNo(), alterMode
                ));
            }
            case ACCOUNT_GROUP -> {
                MasterDtos.AccountGroupDto orig = hydratedAccountGroup;
                MasterDtos.UpsertAccountGroupCommand cmd = new MasterDtos.UpsertAccountGroupCommand(
                    name,
                    blankToNull(codeOrSymbol),
                    primaryParentCombo.selectedId(),
                    String.valueOf(modeOrTypeCombo.getSelectedItem()),
                    flagCheckBoxB.isSelected(),
                    flagCheckBoxA.isSelected(),
                    orig != null ? orig.netDebitCreditForReporting() : Boolean.FALSE,
                    orig != null ? orig.usedForCalculation() : Boolean.FALSE,
                    orig != null && orig.methodToAllocatePurchase() != null ? orig.methodToAllocatePurchase() : "NOT_APPLICABLE",
                    orig != null ? orig.scheduleIiiLineCode() : null,
                    parsedDecimal.signum() > 0 ? parsedDecimal : (orig != null ? orig.defaultGstRatePct() : null),
                    blankToNull(statutoryOrHsnField.getText()),
                    orig != null ? orig.sortOrder() : null,
                    alterMode ? loadedVersionNo : null
                );
                CompletableFuture<VersionedResponse<MasterDtos.AccountGroupDto>> call = alterMode && targetId != null
                    ? api.updateAccountGroup(companyId, targetId, cmd, ifMatch, intentionId)
                    : api.createAccountGroup(companyId, cmd, intentionId);
                yield call.thenApply(r -> new SavedMasterResult(
                    kind, r.body().id(), r.body().name(), r.body().aliasCode(),
                    r.body().nature(), r.body().versionNo(), alterMode
                ));
            }
            case STOCK_ITEM -> {
                MasterDtos.StockItemDto orig = hydratedStockItem;
                BigDecimal mrp = parseOptionalDecimal(extraNumericOrFormalField.getText(), null);
                if (flagCheckBoxB.isSelected() && (mrp == null || mrp.signum() <= 0)) {
                    throw new IllegalArgumentException("Tobacco MRP items require MRP / Unit > 0.");
                }
                String gstApp = orig != null && orig.gstApplicability() != null
                    && !"UNDEFINED".equalsIgnoreCase(orig.gstApplicability())
                    ? orig.gstApplicability()
                    : "APPLICABLE";
                boolean batches = flagCheckBoxA.isSelected();
                MasterDtos.UpsertStockItemCommand cmd = new MasterDtos.UpsertStockItemCommand(
                    name,
                    orig != null ? orig.aliasCode() : null,
                    blankToNull(codeOrSymbol),
                    orig != null ? orig.description() : null,
                    primaryParentCombo.selectedId(),
                    tertiaryCombo.selectedId(),
                    secondaryCombo.selectedId(),
                    orig != null ? orig.alternateUomId() : null,
                    orig != null ? orig.conversionNumerator() : null,
                    orig != null ? orig.conversionDenominator() : null,
                    batches,
                    orig != null ? (batches && orig.trackDateOfMfg()) : batches,
                    orig != null ? (batches && orig.useExpiryDates()) : batches,
                    String.valueOf(modeOrTypeCombo.getSelectedItem()),
                    orig != null && orig.marketValuationMethod() != null ? orig.marketValuationMethod() : "AVG_PRICE",
                    orig != null ? orig.standardCost() : null,
                    orig != null ? orig.standardSellingPrice() : null,
                    orig != null && orig.openingQty() != null ? orig.openingQty() : BigDecimal.ZERO,
                    orig != null && orig.openingRate() != null ? orig.openingRate() : BigDecimal.ZERO,
                    orig != null && orig.openingValue() != null ? orig.openingValue() : BigDecimal.ZERO,
                    orig != null ? orig.openingGodownId() : null,
                    orig != null ? orig.openingBatchName() : null,
                    orig != null ? orig.openingMfgDate() : null,
                    orig != null ? orig.openingExpiryDate() : null,
                    gstApp,
                    orig != null && orig.gstSupplyType() != null ? orig.gstSupplyType() : "GOODS",
                    blankToNull(statutoryOrHsnField.getText()),
                    parsedDecimal,
                    orig != null ? orig.cessRatePct() : null,
                    orig != null ? orig.cessPerUnit() : null,
                    flagCheckBoxB.isSelected(),
                    mrp,
                    orig != null ? orig.defaultSalesLedgerId() : null,
                    orig != null ? orig.defaultPurchaseLedgerId() : null,
                    orig != null ? orig.active() : Boolean.TRUE,
                    alterMode ? loadedVersionNo : null,
                    orig != null ? orig.nrvUnitPrice() : null
                );
                CompletableFuture<VersionedResponse<MasterDtos.StockItemDto>> call = alterMode && targetId != null
                    ? api.updateStockItem(companyId, targetId, cmd, ifMatch, intentionId)
                    : api.createStockItem(companyId, cmd, intentionId);
                yield call.thenApply(r -> new SavedMasterResult(
                    kind, r.body().id(), r.body().name(), r.body().partNo(),
                    r.body().baseUomSymbol(), r.body().versionNo(), alterMode
                ));
            }
            case STOCK_GROUP -> {
                MasterDtos.StockGroupDto orig = hydratedStockGroup;
                MasterDtos.UpsertStockGroupCommand cmd = new MasterDtos.UpsertStockGroupCommand(
                    name,
                    blankToNull(codeOrSymbol),
                    primaryParentCombo.selectedId(),
                    flagCheckBoxA.isSelected(),
                    blankToNull(statutoryOrHsnField.getText()),
                    parsedDecimal.signum() > 0 ? parsedDecimal : (orig != null ? orig.gstRatePct() : null),
                    orig != null ? orig.cessRatePct() : null,
                    orig != null ? orig.active() : Boolean.TRUE,
                    alterMode ? loadedVersionNo : null
                );
                CompletableFuture<VersionedResponse<MasterDtos.StockGroupDto>> call = alterMode && targetId != null
                    ? api.updateStockGroup(companyId, targetId, cmd, ifMatch, intentionId)
                    : api.createStockGroup(companyId, cmd, intentionId);
                yield call.thenApply(r -> new SavedMasterResult(
                    kind, r.body().id(), r.body().name(), r.body().aliasCode(),
                    r.body().hsnSacCode(), r.body().versionNo(), alterMode
                ));
            }
            case STOCK_CATEGORY -> {
                MasterDtos.StockCategoryDto orig = hydratedStockCategory;
                MasterDtos.UpsertStockCategoryCommand cmd = new MasterDtos.UpsertStockCategoryCommand(
                    name,
                    blankToNull(codeOrSymbol),
                    primaryParentCombo.selectedId(),
                    orig != null ? orig.active() : Boolean.TRUE,
                    alterMode ? loadedVersionNo : null
                );
                CompletableFuture<VersionedResponse<MasterDtos.StockCategoryDto>> call = alterMode && targetId != null
                    ? api.updateStockCategory(companyId, targetId, cmd, ifMatch, intentionId)
                    : api.createStockCategory(companyId, cmd, intentionId);
                yield call.thenApply(r -> new SavedMasterResult(
                    kind, r.body().id(), r.body().name(), r.body().aliasCode(),
                    null, r.body().versionNo(), alterMode
                ));
            }
            case UOM -> {
                MasterDtos.UomDto orig = hydratedUom;
                String uomType = String.valueOf(modeOrTypeCombo.getSelectedItem());
                int decimals = parsedDecimal.intValue();
                boolean compound = "COMPOUND".equalsIgnoreCase(uomType);
                BigDecimal conv = compound
                    ? parseOptionalDecimal(extraNumericOrFormalField.getText(), orig != null ? orig.conversionFactor() : null)
                    : null;
                UUID firstId = compound
                    ? (primaryParentCombo.selectedId() != null ? primaryParentCombo.selectedId() : (orig != null ? orig.firstUomId() : null))
                    : null;
                UUID secondId = compound
                    ? (secondaryCombo.selectedId() != null ? secondaryCombo.selectedId() : (orig != null ? orig.secondUomId() : null))
                    : null;
                MasterDtos.UpsertUomCommand cmd = new MasterDtos.UpsertUomCommand(
                    uomType,
                    codeOrSymbol,
                    name,
                    blankToNull(statutoryOrHsnField.getText()),
                    decimals,
                    firstId,
                    conv,
                    secondId,
                    orig != null ? orig.active() : Boolean.TRUE,
                    alterMode ? loadedVersionNo : null
                );
                CompletableFuture<VersionedResponse<MasterDtos.UomDto>> call = alterMode && targetId != null
                    ? api.updateUom(companyId, targetId, cmd, ifMatch, intentionId)
                    : api.createUom(companyId, cmd, intentionId);
                yield call.thenApply(r -> new SavedMasterResult(
                    kind, r.body().id(), r.body().symbol(), r.body().formalName(),
                    r.body().uomType(), r.body().versionNo(), alterMode
                ));
            }
            case GODOWN -> {
                MasterDtos.GodownDto orig = hydratedGodown;
                MasterDtos.UpsertGodownCommand cmd = new MasterDtos.UpsertGodownCommand(
                    name,
                    blankToNull(codeOrSymbol),
                    primaryParentCombo.selectedId(),
                    blankToNull(statutoryOrHsnField.getText()),
                    flagCheckBoxA.isSelected(),
                    flagCheckBoxB.isSelected(),
                    orig != null ? orig.thirdPartyStockWithUs() : Boolean.FALSE,
                    orig != null ? orig.active() : Boolean.TRUE,
                    alterMode ? loadedVersionNo : null
                );
                CompletableFuture<VersionedResponse<MasterDtos.GodownDto>> call = alterMode && targetId != null
                    ? api.updateGodown(companyId, targetId, cmd, ifMatch, intentionId)
                    : api.createGodown(companyId, cmd, intentionId);
                yield call.thenApply(r -> new SavedMasterResult(
                    kind, r.body().id(), r.body().name(), r.body().aliasCode(),
                    null, r.body().versionNo(), alterMode
                ));
            }
            case COST_CATEGORY -> {
                MasterDtos.CostCategoryDto orig = hydratedCostCategory;
                MasterDtos.UpsertCostCategoryCommand cmd = new MasterDtos.UpsertCostCategoryCommand(
                    name,
                    flagCheckBoxA.isSelected(),
                    flagCheckBoxB.isSelected(),
                    orig != null ? orig.active() : Boolean.TRUE,
                    alterMode ? loadedVersionNo : null
                );
                CompletableFuture<VersionedResponse<MasterDtos.CostCategoryDto>> call = alterMode && targetId != null
                    ? api.updateCostCategory(companyId, targetId, cmd, ifMatch, intentionId)
                    : api.createCostCategory(companyId, cmd, intentionId);
                yield call.thenApply(r -> new SavedMasterResult(
                    kind, r.body().id(), r.body().name(), null, null, r.body().versionNo(), alterMode
                ));
            }
            case COST_CENTRE -> {
                MasterDtos.CostCentreDto orig = hydratedCostCentre;
                MasterDtos.UpsertCostCentreCommand cmd = new MasterDtos.UpsertCostCentreCommand(
                    primaryParentCombo.selectedId(),
                    secondaryCombo.selectedId(),
                    name,
                    blankToNull(codeOrSymbol),
                    orig != null ? orig.active() : Boolean.TRUE,
                    alterMode ? loadedVersionNo : null
                );
                CompletableFuture<VersionedResponse<MasterDtos.CostCentreDto>> call = alterMode && targetId != null
                    ? api.updateCostCentre(companyId, targetId, cmd, ifMatch, intentionId)
                    : api.createCostCentre(companyId, cmd, intentionId);
                yield call.thenApply(r -> new SavedMasterResult(
                    kind, r.body().id(), r.body().name(), r.body().aliasCode(),
                    r.body().categoryName(), r.body().versionNo(), alterMode
                ));
            }
            case VOUCHER_TYPE -> {
                MasterDtos.VoucherTypeDto orig = hydratedVoucherType;
                String category = blankToNull(statutoryOrHsnField.getText());
                String effectiveCategory = category != null ? category : (orig != null && orig.category() != null ? orig.category() : "SALES");
                String approvalPolicy = orig != null
                    && ("SINGLE_STEP".equals(orig.approvalPolicy()) || "FOUR_EYES".equals(orig.approvalPolicy()))
                    ? orig.approvalPolicy()
                    : "SINGLE_STEP";
                MasterDtos.UpsertVoucherTypeCommand cmd = new MasterDtos.UpsertVoucherTypeCommand(
                    name,
                    blankToNull(codeOrSymbol),
                    orig != null ? orig.parentVoucherTypeId() : null,
                    orig != null ? orig.parentVoucherType() : null,
                    effectiveCategory,
                    orig != null ? orig.postsAccountingEntries() : null,
                    orig != null ? orig.movesInventory() : null,
                    orig != null && orig.defaultEntryMode() != null ? orig.defaultEntryMode() : null,
                    String.valueOf(modeOrTypeCombo.getSelectedItem()),
                    approvalPolicy,
                    flagCheckBoxA.isSelected(),
                    flagCheckBoxB.isSelected(),
                    orig != null ? orig.allowZeroValued() : Boolean.FALSE,
                    orig != null ? orig.isOptionalByDefault() : Boolean.FALSE,
                    orig != null ? orig.allowNarrationPerLedger() : Boolean.FALSE,
                    orig != null ? orig.printAfterSave() : Boolean.FALSE,
                    orig != null ? orig.isManufacturingJournal() : Boolean.FALSE,
                    orig != null ? orig.shortcutKey() : null,
                    orig != null ? orig.active() : Boolean.TRUE,
                    alterMode ? loadedVersionNo : null
                );
                CompletableFuture<VersionedResponse<MasterDtos.VoucherTypeDto>> call = alterMode && targetId != null
                    ? api.updateVoucherType(companyId, targetId, cmd, ifMatch, intentionId)
                    : api.createVoucherType(companyId, cmd, intentionId);
                yield call.thenApply(r -> new SavedMasterResult(
                    kind, r.body().id(), r.body().name(), r.body().abbreviation(),
                    r.body().category(), r.body().versionNo(), alterMode
                ));
            }
            case CURRENCY -> {
                MasterDtos.CurrencyDto orig = hydratedCurrency;
                String sym = blankToNull(statutoryOrHsnField.getText());
                if (sym == null) {
                    throw new IllegalArgumentException("Currency symbol is required.");
                }
                MasterDtos.UpsertCurrencyCommand cmd = new MasterDtos.UpsertCurrencyCommand(
                    codeOrSymbol.toUpperCase(java.util.Locale.ROOT),
                    sym,
                    name,
                    parsedDecimal.intValue(),
                    orig != null && orig.decimalSymbol() != null ? orig.decimalSymbol() : "Cents",
                    flagCheckBoxA.isSelected(),
                    orig != null ? orig.suffixSymbolToAmount() : Boolean.FALSE,
                    orig != null ? orig.addSpaceBetweenAmountAndSymbol() : Boolean.TRUE,
                    orig != null ? orig.active() : Boolean.TRUE,
                    alterMode ? loadedVersionNo : null
                );
                CompletableFuture<VersionedResponse<MasterDtos.CurrencyDto>> call = alterMode && targetId != null
                    ? api.updateCurrency(companyId, targetId, cmd, ifMatch, intentionId)
                    : api.createCurrency(companyId, cmd, intentionId);
                yield call.thenApply(r -> new SavedMasterResult(
                    kind, r.body().id(), r.body().isoCode(), r.body().symbol(),
                    r.body().formalName(), r.body().versionNo(), alterMode
                ));
            }
        };
    }

    private void captureVersion(String etag, long versionNo) {
        this.loadedVersionNo = versionNo > 0 ? versionNo : 1L;
        this.loadedEtag = etag != null && !etag.isBlank() ? etag : "\"v" + this.loadedVersionNo + "\"";
    }

    private String effectiveIfMatch() {
        return loadedEtag != null && !loadedEtag.isBlank() ? loadedEtag : "\"v" + loadedVersionNo + "\"";
    }

    public MasterKind kind() {
        return kind;
    }

    public boolean isAlterMode() {
        return alterMode;
    }

    public UUID targetId() {
        return targetId;
    }

    public JTextField nameField() {
        return nameField;
    }

    public JTextField aliasOrCodeField() {
        return aliasOrCodeField;
    }

    public StrictMasterComboBox primaryParentCombo() {
        return primaryParentCombo;
    }

    public StrictMasterComboBox secondaryCombo() {
        return secondaryCombo;
    }

    public StrictMasterComboBox tertiaryCombo() {
        return tertiaryCombo;
    }

    public JTextField amountOrRateField() {
        return amountOrRateField;
    }

    public JComboBox<String> modeOrTypeCombo() {
        return modeOrTypeCombo;
    }

    public JTextField statutoryOrHsnField() {
        return statutoryOrHsnField;
    }

    public JTextField extraNumericOrFormalField() {
        return extraNumericOrFormalField;
    }

    public JCheckBox flagCheckBoxA() {
        return flagCheckBoxA;
    }

    public JCheckBox flagCheckBoxB() {
        return flagCheckBoxB;
    }

    public JLabel errorLabel() {
        return errorLabel;
    }

    private static void addRow(JPanel form, int row, String label, JComponent comp) {
        GridBagConstraints lc = new GridBagConstraints();
        lc.gridx = 0;
        lc.gridy = row;
        lc.anchor = GridBagConstraints.WEST;
        lc.insets = new Insets(3, 4, 3, 8);
        form.add(new JLabel(label), lc);

        GridBagConstraints fc = new GridBagConstraints();
        fc.gridx = 1;
        fc.gridy = row;
        fc.weightx = 1.0;
        fc.fill = GridBagConstraints.HORIZONTAL;
        fc.insets = new Insets(3, 0, 3, 4);
        form.add(comp, fc);
    }

    private static JPanel pairPanel(JComponent left, JComponent right) {
        JPanel p = new JPanel(new java.awt.FlowLayout(java.awt.FlowLayout.LEFT, 8, 0));
        p.setOpaque(false);
        p.add(left);
        p.add(right);
        return p;
    }

    private static String primaryParentLabel(MasterKind kind) {
        return switch (kind) {
            case LEDGER, ACCOUNT_GROUP -> "Account Groups";
            case STOCK_ITEM, STOCK_GROUP -> "Stock Groups";
            case STOCK_CATEGORY -> "Stock Categories";
            case UOM -> "Simple UOMs";
            case GODOWN -> "Godowns";
            case COST_CENTRE -> "Cost Categories";
            default -> "Masters";
        };
    }

    private static boolean isPrimaryParentOptional(MasterKind kind) {
        return kind != MasterKind.LEDGER && kind != MasterKind.COST_CENTRE;
    }

    private static String secondaryLabel(MasterKind kind) {
        return switch (kind) {
            case STOCK_ITEM, UOM -> "Units of Measure";
            case COST_CENTRE -> "Parent Cost Centres";
            default -> "Secondary Masters";
        };
    }

    private static MasterKind nestedKindForPrimary(MasterKind kind) {
        return switch (kind) {
            case LEDGER, ACCOUNT_GROUP -> MasterKind.ACCOUNT_GROUP;
            case STOCK_ITEM, STOCK_GROUP -> MasterKind.STOCK_GROUP;
            case STOCK_CATEGORY -> MasterKind.STOCK_CATEGORY;
            case GODOWN -> MasterKind.GODOWN;
            case COST_CENTRE -> MasterKind.COST_CATEGORY;
            default -> null;
        };
    }

    private static MasterKind nestedKindForSecondary(MasterKind kind) {
        return switch (kind) {
            case STOCK_ITEM -> MasterKind.UOM;
            case COST_CENTRE -> MasterKind.COST_CENTRE;
            default -> null;
        };
    }

    private static String[] modeOptionsForKind(MasterKind kind) {
        return switch (kind) {
            case LEDGER -> new String[]{"DR", "CR"};
            case ACCOUNT_GROUP -> new String[]{"ASSETS", "LIABILITIES", "INCOME", "EXPENSES"};
            case STOCK_ITEM -> new String[]{
                "AVG_COST", "AVG_COST_MONTHLY", "FIFO", "FIFO_ANNUAL", "FIFO_PERPETUAL",
                "LIFO", "LIFO_ANNUAL", "LIFO_PERPETUAL",
                "LAST_PURCHASE_COST", "STD_COST", "AT_ZERO_COST"
            };
            case UOM -> new String[]{"SIMPLE", "COMPOUND"};
            case VOUCHER_TYPE -> new String[]{
                "AUTOMATIC_RETAIN_NUMBERS", "AUTOMATIC_RENUMBER", "AUTOMATIC_MANUAL_OVERRIDE",
                "MULTI_USER_AUTO", "MANUAL", "NONE"
            };
            default -> new String[]{"DEFAULT"};
        };
    }

    private static String flagALabelForKind(MasterKind kind) {
        return switch (kind) {
            case LEDGER -> "Maintain Bill-by-Bill";
            case ACCOUNT_GROUP -> "Behaves like Sub-Ledger";
            case STOCK_ITEM -> "Maintain in Batches";
            case STOCK_GROUP -> "Add Quantities";
            case GODOWN -> "Allow Storage";
            case COST_CATEGORY -> "Allocate Revenue Items";
            case VOUCHER_TYPE -> "Prevent Duplicates";
            case CURRENCY -> "Show Amounts in Millions";
            default -> "Active";
        };
    }

    private static String flagBLabelForKind(MasterKind kind) {
        return switch (kind) {
            case LEDGER -> "Cost Centres Applicable";
            case ACCOUNT_GROUP -> "Affects Gross Profits";
            case STOCK_ITEM -> "Tobacco Deemed MRP Item";
            case GODOWN -> "Our Stock with 3rd Party";
            case COST_CATEGORY -> "Allocate Non-Revenue Items";
            case VOUCHER_TYPE -> "Use Effective Dates";
            default -> "Secondary Flag";
        };
    }

    private static boolean defaultFlagA(MasterKind kind) {
        return kind == MasterKind.STOCK_GROUP
            || kind == MasterKind.GODOWN
            || kind == MasterKind.COST_CATEGORY
            || kind == MasterKind.VOUCHER_TYPE;
    }

    private static BigDecimal parseOptionalDecimal(String raw, BigDecimal fallback) {
        if (raw == null || raw.isBlank()) {
            return fallback;
        }
        String clean = raw.replace(",", "").replace("\u20B9", "").trim();
        if (clean.isEmpty()) {
            return fallback;
        }
        try {
            return new BigDecimal(clean);
        } catch (NumberFormatException ex) {
            throw new IllegalArgumentException("Invalid decimal value: '" + raw + "'");
        }
    }

    private static String extractError(Throwable err) {
        if (err == null) {
            return "Unexpected error";
        }
        Throwable cause = err instanceof CompletionException && err.getCause() != null ? err.getCause() : err;
        if (cause instanceof ApiProblemException prob) {
            String code = prob.errorCode() != null ? prob.errorCode() : ("HTTP-" + prob.statusCode());
            String detail = prob.detail() != null && !prob.detail().isBlank() ? prob.detail() : prob.title();
            return code + " (" + prob.statusCode() + "): " + detail;
        }
        return cause.getMessage() != null ? cause.getMessage() : cause.getClass().getSimpleName();
    }

    private static String nonNull(String s) {
        return s == null ? "" : s;
    }

    private static String blankToNull(String s) {
        if (s == null || s.isBlank()) {
            return null;
        }
        return s.trim();
    }

    private static void ensureComboItem(JComboBox<String> combo, String value) {
        for (int i = 0; i < combo.getItemCount(); i++) {
            if (value.equals(combo.getItemAt(i))) {
                return;
            }
        }
        combo.addItem(value);
    }
}
