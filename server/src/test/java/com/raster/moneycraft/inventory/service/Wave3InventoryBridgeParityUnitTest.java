package com.raster.moneycraft.inventory.service;

import com.raster.moneycraft.accounting.dto.VoucherDtos;
import com.raster.moneycraft.accounting.service.CompanyMasterSequenceHelper;
import com.raster.moneycraft.accounting.spi.VoucherInventoryBridge;
import com.raster.moneycraft.foundation.error.MoneyCraftException;
import com.raster.moneycraft.foundation.security.CompanyGrantInfo;
import com.raster.moneycraft.foundation.security.CompanyRole;
import com.raster.moneycraft.foundation.security.MoneyCraftPrincipal;
import com.raster.moneycraft.foundation.security.RbacAuthorizationService;
import com.raster.moneycraft.inventory.dto.SupplyChainReportDtos;
import java.math.BigDecimal;
import java.sql.ResultSet;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;
import org.assertj.core.api.Assertions;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.ArgumentMatchers;
import org.mockito.Mockito;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowCallbackHandler;
import org.springframework.jdbc.core.RowMapper;
import tools.jackson.databind.ObjectMapper;

/**
 * Pure JUnit 5 unit tests covering Wave 3 Inventory & Order Bridge gaps:
 * GAP-W3-SRV-005 (dual % + Amount exact BigDecimal discount, batch sum reconciliation,
 *                 mandatory batch name when maintain_in_batches = true,
 *                 JOB_WORK_OUT_ORDER & JOB_WORK_IN_ORDER direction + fulfillment + open orders,
 *                 accountingLedgerId & discountAmount persistence and read round-trip),
 * GAP-W3-SRV-003 (isPostDated deferral of stock batch adjustments & order fulfillment).
 */
class Wave3InventoryBridgeParityUnitTest {

    @Test
    void dualDiscountFormulaComputesExactBigDecimalNetAndRejectsNegativeNet() {
        // 10 * 100.00 = 1000.00 -> -10% = 900.00 -> -50.00 = 850.00
        BigDecimal net1 = InventoryVoucherBridgeService.computeDualDiscountLineAmount(
            new BigDecimal("10"),
            new BigDecimal("100.00"),
            new BigDecimal("10"),
            new BigDecimal("50.00"),
            2,
            0
        );
        Assertions.assertThat(net1).isEqualByComparingTo("850.00");

        // Exact fractional precision: 3 * 333.33 = 999.99 -> -5% = 949.9905 -> -49.99 = 900.0005 -> 900.00
        BigDecimal net2 = InventoryVoucherBridgeService.computeDualDiscountLineAmount(
            new BigDecimal("3"),
            new BigDecimal("333.33"),
            new BigDecimal("5"),
            new BigDecimal("49.99"),
            2,
            0
        );
        Assertions.assertThat(net2).isEqualByComparingTo("900.00");

        // Zero discountAmount preserves pure % discount
        BigDecimal net3 = InventoryVoucherBridgeService.computeDualDiscountLineAmount(
            new BigDecimal("5"),
            new BigDecimal("200.00"),
            new BigDecimal("12.5"),
            BigDecimal.ZERO,
            2,
            0
        );
        Assertions.assertThat(net3).isEqualByComparingTo("875.00");

        // Discount exceeding afterPct throws 422 MC-INV-DISCOUNT-EXCEEDS-AMOUNT
        Assertions.assertThatThrownBy(() ->
            InventoryVoucherBridgeService.computeDualDiscountLineAmount(
                new BigDecimal("10"),
                new BigDecimal("100.00"),
                new BigDecimal("10"),
                new BigDecimal("900.01"),
                2,
                1
            )
        )
            .isInstanceOf(MoneyCraftException.class)
            .satisfies(ex -> {
                MoneyCraftException mce = (MoneyCraftException) ex;
                Assertions.assertThat(mce.status()).isEqualTo(HttpStatus.UNPROCESSABLE_ENTITY);
                Assertions.assertThat(mce.code()).isEqualTo("MC-INV-DISCOUNT-EXCEEDS-AMOUNT");
            });
    }

    @Test
    void jobWorkOrderCategoriesResolveCanonicalDirections() {
        Assertions.assertThat(
            InventoryVoucherBridgeService.resolveDirection(null, "JOB_WORK_OUT_ORDER", 0)
        ).isEqualTo("OUTWARD");
        Assertions.assertThat(
            InventoryVoucherBridgeService.resolveDirection(null, "JOB_WORK_IN_ORDER", 0)
        ).isEqualTo("INWARD");
        Assertions.assertThat(
            InventoryVoucherBridgeService.resolveDirection(null, "SALES_ORDER", 0)
        ).isEqualTo("OUTWARD");
        Assertions.assertThat(
            InventoryVoucherBridgeService.resolveDirection(null, "PURCHASE_ORDER", 0)
        ).isEqualTo("INWARD");
    }

    @Test
    void batchAllocationMismatchAndBlankBatchOnBatchTrackedItemRejectedWith422() {
        UUID companyId = UUID.randomUUID();
        UUID itemId = UUID.randomUUID();
        UUID uomId = UUID.randomUUID();
        UUID godownId = UUID.randomUUID();
        UUID salesLedgerId = UUID.randomUUID();
        UUID partyLedgerId = UUID.randomUUID();

        JdbcTemplate jdbc = Mockito.mock(JdbcTemplate.class);
        ValuationService valuation = Mockito.mock(ValuationService.class);
        InventoryVoucherBridgeService bridge = new InventoryVoucherBridgeService(jdbc, valuation);

        stubStockItemAndGodown(jdbc, valuation, companyId, itemId, uomId, godownId, salesLedgerId, true);

        // 1. Omitting batchAllocations on maintain_in_batches=true item when movesInventory=true -> 422
        VoucherDtos.VoucherInventoryLineDto missingBatchLine = new VoucherDtos.VoucherInventoryLineDto(
            null, 1, salesLedgerId, itemId, "Sterile Gloves", "OUTWARD", uomId, "PCS",
            "10", "10", "100.00", "0", "0.00", "1000.00", null, null, null, null, false, List.of()
        );
        VoucherInventoryBridge.InventoryPrepareCommand cmdMissing = prepareCmd(
            companyId, "SALES", true, partyLedgerId, salesLedgerId, Set.of(itemId), List.of(missingBatchLine)
        );
        Assertions.assertThatThrownBy(() -> bridge.lockAndPrepareInventory(cmdMissing))
            .isInstanceOf(MoneyCraftException.class)
            .satisfies(ex -> {
                MoneyCraftException mce = (MoneyCraftException) ex;
                Assertions.assertThat(mce.status()).isEqualTo(HttpStatus.UNPROCESSABLE_ENTITY);
                Assertions.assertThat(mce.code()).isEqualTo("MC-INV-BATCH-NAME-REQUIRED");
            });

        // 2. Explicit batchAllocations with blank batchName -> 422 MC-INV-BATCH-NAME-REQUIRED
        VoucherDtos.BatchAllocationDto blankBatch = new VoucherDtos.BatchAllocationDto(
            null, godownId, "Main Location", null, "   ", "10", "10", "100.00", "1000.00", null, null, false
        );
        VoucherDtos.VoucherInventoryLineDto blankBatchLine = new VoucherDtos.VoucherInventoryLineDto(
            null, 1, salesLedgerId, itemId, "Sterile Gloves", "OUTWARD", uomId, "PCS",
            "10", "10", "100.00", "0", "0.00", "1000.00", null, null, null, null, false, List.of(blankBatch)
        );
        VoucherInventoryBridge.InventoryPrepareCommand cmdBlank = prepareCmd(
            companyId, "SALES", true, partyLedgerId, salesLedgerId, Set.of(itemId), List.of(blankBatchLine)
        );
        Assertions.assertThatThrownBy(() -> bridge.lockAndPrepareInventory(cmdBlank))
            .isInstanceOf(MoneyCraftException.class)
            .satisfies(ex -> {
                MoneyCraftException mce = (MoneyCraftException) ex;
                Assertions.assertThat(mce.status()).isEqualTo(HttpStatus.UNPROCESSABLE_ENTITY);
                Assertions.assertThat(mce.code()).isEqualTo("MC-INV-BATCH-NAME-REQUIRED");
            });

        // 3. Batch qty sum (6 + 3 = 9) != line actualQty (10) -> 422 MC-INV-BATCH-QTY-MISMATCH
        VoucherDtos.BatchAllocationDto b1 = new VoucherDtos.BatchAllocationDto(
            null, godownId, "Main Location", null, "LOT-A", "6", "6", "100.00", "600.00", null, null, false
        );
        VoucherDtos.BatchAllocationDto b2 = new VoucherDtos.BatchAllocationDto(
            null, godownId, "Main Location", null, "LOT-B", "3", "3", "100.00", "300.00", null, null, false
        );
        VoucherDtos.VoucherInventoryLineDto mismatchLine = new VoucherDtos.VoucherInventoryLineDto(
            null, 1, salesLedgerId, itemId, "Sterile Gloves", "OUTWARD", uomId, "PCS",
            "10", "10", "100.00", "0", "0.00", "1000.00", null, null, null, null, false, List.of(b1, b2)
        );
        VoucherInventoryBridge.InventoryPrepareCommand cmdMismatch = prepareCmd(
            companyId, "SALES", true, partyLedgerId, salesLedgerId, Set.of(itemId), List.of(mismatchLine)
        );
        Assertions.assertThatThrownBy(() -> bridge.lockAndPrepareInventory(cmdMismatch))
            .isInstanceOf(MoneyCraftException.class)
            .satisfies(ex -> {
                MoneyCraftException mce = (MoneyCraftException) ex;
                Assertions.assertThat(mce.status()).isEqualTo(HttpStatus.UNPROCESSABLE_ENTITY);
                Assertions.assertThat(mce.code()).isEqualTo("MC-INV-BATCH-QTY-MISMATCH");
            });
    }

    @Test
    void persistAndLoadRoundTripAccountingLedgerIdDiscountAmountJobWorkOrderAndPostDatedDeferral() {
        UUID companyId = UUID.randomUUID();
        UUID journalId = UUID.randomUUID();
        UUID itemId = UUID.randomUUID();
        UUID uomId = UUID.randomUUID();
        UUID godownId = UUID.randomUUID();
        UUID acctLedgerId = UUID.randomUUID();
        UUID partyLedgerId = UUID.randomUUID();
        UUID allocId = UUID.randomUUID();

        JdbcTemplate jdbc = Mockito.mock(JdbcTemplate.class);
        ValuationService valuation = Mockito.mock(ValuationService.class);
        InventoryVoucherBridgeService bridge = new InventoryVoucherBridgeService(jdbc, valuation);

        stubStockItemAndGodown(jdbc, valuation, companyId, itemId, uomId, godownId, acctLedgerId, false);
        Mockito.when(jdbc.query(
            ArgumentMatchers.contains("FROM mc_stock_batch"),
            ArgumentMatchers.<RowMapper<Object>>any(),
            ArgumentMatchers.<Object[]>any()
        )).thenReturn(List.of());

        // Prepare a JOB_WORK_OUT_ORDER line with dual discount (10% + 50.00 on 10 * 100 = 850.00) and accountingLedgerId
        VoucherDtos.VoucherInventoryLineDto invLine = new VoucherDtos.VoucherInventoryLineDto(
            null, 1, acctLedgerId, itemId, "Steel Rod", null, uomId, "PCS",
            "10", "10", "100.00", "10", "50.00", null, null, "JWO-001", null, null, false, List.of()
        );
        VoucherInventoryBridge.PreparedInventoryContext ctx = bridge.lockAndPrepareInventory(
            prepareCmd(companyId, "JOB_WORK_OUT_ORDER", false, partyLedgerId, null, Set.of(itemId), List.of(invLine))
        );

        // 1. Persist active (non-post-dated) JOB_WORK_OUT_ORDER -> inserts accounting_ledger_id, discount_amount,
        //    and mc_order_line_fulfillment!
        bridge.persistAndApplyInventory(new VoucherInventoryBridge.InventoryPersistCommand(
            companyId,
            journalId,
            "JWO-001",
            LocalDate.of(2025, 5, 10),
            "POSTED",
            "NORMAL",
            false,
            "JOB_WORK_OUT_ORDER",
            false,
            partyLedgerId,
            null,
            ctx
        ));

        ArgumentCaptor<Object[]> invInsertArgs = ArgumentCaptor.forClass(Object[].class);
        Mockito.verify(jdbc).update(
            ArgumentMatchers.contains("INSERT INTO mc_inventory_allocation"),
            invInsertArgs.capture()
        );
        Object[] args = invInsertArgs.getValue();
        Assertions.assertThat(args[4]).isEqualTo(acctLedgerId);
        Assertions.assertThat((BigDecimal) args[12]).isEqualByComparingTo("50.00");
        Assertions.assertThat((BigDecimal) args[13]).isEqualByComparingTo("850.00");

        ArgumentCaptor<Object[]> orderInsertArgs = ArgumentCaptor.forClass(Object[].class);
        Mockito.verify(jdbc).update(
            ArgumentMatchers.contains("INSERT INTO mc_order_line_fulfillment"),
            orderInsertArgs.capture()
        );
        Assertions.assertThat(orderInsertArgs.getValue()[4]).isEqualTo("JWO-001");

        // 2. Persist POST-DATED (isPostDated = true) JOB_WORK_OUT_ORDER -> skips mc_order_line_fulfillment!
        Mockito.clearInvocations(jdbc);
        bridge.persistAndApplyInventory(new VoucherInventoryBridge.InventoryPersistCommand(
            companyId,
            journalId,
            "JWO-PD-002",
            LocalDate.of(2025, 6, 15),
            "POSTED",
            "NORMAL",
            true,
            "JOB_WORK_OUT_ORDER",
            false,
            partyLedgerId,
            null,
            ctx
        ));
        Mockito.verify(jdbc, Mockito.never()).update(
            ArgumentMatchers.contains("INSERT INTO mc_order_line_fulfillment"),
            ArgumentMatchers.any(Object[].class)
        );

        // 3. loadInventoryLines returns persisted accountingLedgerId & formatted discountAmount (not null!)
        Mockito.doNothing().when(jdbc).query(
            ArgumentMatchers.contains("FROM mc_batch_allocation"),
            ArgumentMatchers.any(RowCallbackHandler.class),
            ArgumentMatchers.<Object[]>any()
        );
        Mockito.when(jdbc.query(
            ArgumentMatchers.contains("FROM mc_inventory_allocation ia"),
            ArgumentMatchers.<RowMapper<Object>>any(),
            ArgumentMatchers.eq(companyId),
            ArgumentMatchers.eq(journalId)
        )).thenAnswer(inv -> {
            RowMapper<?> mapper = inv.getArgument(1);
            ResultSet rs = Mockito.mock(ResultSet.class);
            Mockito.when(rs.getObject("id", UUID.class)).thenReturn(allocId);
            Mockito.when(rs.getInt("line_no")).thenReturn(1);
            Mockito.when(rs.getObject("accounting_ledger_id", UUID.class)).thenReturn(acctLedgerId);
            Mockito.when(rs.getObject("stock_item_id", UUID.class)).thenReturn(itemId);
            Mockito.when(rs.getString("item_name")).thenReturn("Steel Rod");
            Mockito.when(rs.getString("movement_direction")).thenReturn("OUTWARD");
            Mockito.when(rs.getObject("uom_id", UUID.class)).thenReturn(uomId);
            Mockito.when(rs.getString("uom_symbol")).thenReturn("PCS");
            Mockito.when(rs.getBigDecimal("actual_qty")).thenReturn(new BigDecimal("10"));
            Mockito.when(rs.getBigDecimal("billed_qty")).thenReturn(new BigDecimal("10"));
            Mockito.when(rs.getBigDecimal("rate")).thenReturn(new BigDecimal("100.00"));
            Mockito.when(rs.getBigDecimal("discount_pct")).thenReturn(new BigDecimal("10"));
            Mockito.when(rs.getBigDecimal("discount_amount")).thenReturn(new BigDecimal("50.00"));
            Mockito.when(rs.getBigDecimal("amount")).thenReturn(new BigDecimal("850.00"));
            Mockito.when(rs.getBigDecimal("declared_mrp")).thenReturn(null);
            Mockito.when(rs.getString("order_ref_no")).thenReturn("JWO-001");
            Mockito.when(rs.getString("tracking_no")).thenReturn(null);
            Mockito.when(rs.getObject("linked_inward_allocation_id", UUID.class)).thenReturn(null);
            return List.of(mapper.mapRow(rs, 0));
        });

        List<VoucherDtos.VoucherInventoryLineDto> loaded = bridge.loadInventoryLines(companyId, journalId, 2);
        Assertions.assertThat(loaded).hasSize(1);
        Assertions.assertThat(loaded.getFirst().accountingLedgerId()).isEqualTo(acctLedgerId);
        Assertions.assertThat(loaded.getFirst().discountPct()).isEqualTo("10");
        Assertions.assertThat(loaded.getFirst().discountAmount()).isEqualTo("50.00");
        Assertions.assertThat(loaded.getFirst().amount()).isEqualTo("850.00");
    }

    @Test
    void valuationServiceListOpenOrdersAdmitsJobWorkOrdersAndExcludesPostDated() {
        UUID companyId = UUID.randomUUID();
        MoneyCraftPrincipal user = new MoneyCraftPrincipal(
            UUID.randomUUID(),
            "PERSON",
            "inv.mgr",
            "Inventory Manager",
            List.of(),
            List.of(new CompanyGrantInfo(
                UUID.randomUUID(), companyId, CompanyRole.SENIOR_ACCOUNTANT,
                List.of(), List.of(), null, false, "EXPLICIT", null
            )),
            false,
            null,
            List.of(),
            List.of()
        );
        JdbcTemplate jdbc = Mockito.mock(JdbcTemplate.class);
        CompanyMasterSequenceHelper seqHelper = Mockito.mock(CompanyMasterSequenceHelper.class);
        RbacAuthorizationService rbac = Mockito.mock(RbacAuthorizationService.class);
        Mockito.when(seqHelper.readCompanyCurrencyMeta(companyId))
            .thenReturn(new CompanyMasterSequenceHelper.CompanyCurrencyMeta(2, "INR", "SINGLE_STEP"));

        AtomicReference<String> capturedSql = new AtomicReference<>();
        Mockito.when(jdbc.query(
            ArgumentMatchers.anyString(),
            ArgumentMatchers.<RowMapper<Object>>any(),
            ArgumentMatchers.any(Object[].class)
        )).thenAnswer(inv -> {
            capturedSql.set(inv.getArgument(0));
            return List.of();
        });

        ValuationService valuationService = new ValuationService(jdbc, seqHelper, rbac, new ObjectMapper());
        List<SupplyChainReportDtos.OpenOrderLineDto> jwo = valuationService.listOpenOrders(
            user, companyId, "JOB_WORK_OUT_ORDER", null
        );
        Assertions.assertThat(jwo).isEmpty();
        Assertions.assertThat(capturedSql.get()).contains("j.is_post_dated = false");

        List<SupplyChainReportDtos.OpenOrderLineDto> jwi = valuationService.listOpenOrders(
            user, companyId, "JOB_WORK_IN_ORDER", null
        );
        Assertions.assertThat(jwi).isEmpty();
    }

    private static void stubStockItemAndGodown(
        JdbcTemplate jdbc,
        ValuationService valuation,
        UUID companyId,
        UUID itemId,
        UUID uomId,
        UUID godownId,
        UUID defaultLedgerId,
        boolean maintainInBatches
    ) {
        Mockito.when(jdbc.query(
            ArgumentMatchers.contains("FROM mc_stock_item si"),
            ArgumentMatchers.<RowMapper<Object>>any(),
            ArgumentMatchers.eq(companyId),
            ArgumentMatchers.eq(itemId)
        )).thenAnswer(inv -> {
            RowMapper<?> mapper = inv.getArgument(1);
            ResultSet rs = Mockito.mock(ResultSet.class);
            Mockito.when(rs.getObject("id", UUID.class)).thenReturn(itemId);
            Mockito.when(rs.getString("name")).thenReturn("Test Item");
            Mockito.when(rs.getObject("stock_group_id", UUID.class)).thenReturn(null);
            Mockito.when(rs.getString("group_name")).thenReturn("Primary");
            Mockito.when(rs.getString("hsn_sac_code")).thenReturn("72071100");
            Mockito.when(rs.getObject("base_uom_id", UUID.class)).thenReturn(uomId);
            Mockito.when(rs.getString("base_uom_symbol")).thenReturn("PCS");
            Mockito.when(rs.getObject("alternate_uom_id", UUID.class)).thenReturn(null);
            Mockito.when(rs.getBigDecimal("conversion_numerator")).thenReturn(null);
            Mockito.when(rs.getBigDecimal("conversion_denominator")).thenReturn(null);
            Mockito.when(rs.getString("costing_method")).thenReturn("AVG_COST");
            Mockito.when(rs.getBigDecimal("standard_cost")).thenReturn(BigDecimal.ZERO);
            Mockito.when(rs.getBigDecimal("opening_qty")).thenReturn(BigDecimal.ZERO);
            Mockito.when(rs.getBigDecimal("opening_rate")).thenReturn(BigDecimal.ZERO);
            Mockito.when(rs.getBigDecimal("opening_value")).thenReturn(BigDecimal.ZERO);
            Mockito.when(rs.getBoolean("maintain_in_batches")).thenReturn(maintainInBatches);
            Mockito.when(rs.getBoolean("use_expiry_dates")).thenReturn(false);
            Mockito.when(rs.getObject("default_sales_ledger_id", UUID.class)).thenReturn(defaultLedgerId);
            Mockito.when(rs.getObject("default_purchase_ledger_id", UUID.class)).thenReturn(defaultLedgerId);
            Mockito.when(rs.getBoolean("active")).thenReturn(true);
            return List.of(mapper.mapRow(rs, 0));
        });

        Mockito.when(jdbc.query(
            ArgumentMatchers.contains("SELECT id FROM mc_stock_batch"),
            ArgumentMatchers.<RowMapper<Object>>any(),
            ArgumentMatchers.<Object[]>any()
        )).thenReturn(List.of());

        Mockito.when(valuation.loadCompanyUoms(companyId))
            .thenReturn(Map.of(uomId, new ValuationService.UomConversionMeta(
                uomId, "PCS", "SIMPLE", 2, null, null, null
            )));
        Mockito.when(valuation.convertToBaseUom(
            ArgumentMatchers.any(),
            ArgumentMatchers.eq(uomId),
            ArgumentMatchers.any(),
            ArgumentMatchers.anyMap()
        )).thenAnswer(inv -> inv.getArgument(0));
        Mockito.when(valuation.findMainLocationGodownId(companyId)).thenReturn(godownId);
        Mockito.when(jdbc.query(
            ArgumentMatchers.contains("FROM mc_godown"),
            ArgumentMatchers.<RowMapper<Boolean>>any(),
            ArgumentMatchers.eq(companyId),
            ArgumentMatchers.eq(godownId)
        )).thenReturn(List.of(Boolean.TRUE));
    }

    private static VoucherInventoryBridge.InventoryPrepareCommand prepareCmd(
        UUID companyId,
        String baseCategory,
        boolean movesInventory,
        UUID partyLedgerId,
        UUID headerAccountingLedgerId,
        Set<UUID> itemIdsToLock,
        List<VoucherDtos.VoucherInventoryLineDto> lines
    ) {
        return new VoucherInventoryBridge.InventoryPrepareCommand(
            companyId,
            null,
            LocalDate.of(2025, 5, 10),
            LocalDate.of(2025, 5, 10),
            2,
            baseCategory,
            "SALES".equals(baseCategory),
            movesInventory,
            false,
            "ITEM_INVOICE",
            "NORMAL",
            "POSTED",
            partyLedgerId,
            false,
            headerAccountingLedgerId,
            null,
            "VCH-001",
            itemIdsToLock,
            List.of(),
            lines
        );
    }
}
