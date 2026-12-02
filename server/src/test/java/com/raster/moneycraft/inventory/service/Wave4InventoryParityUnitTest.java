package com.raster.moneycraft.inventory.service;

import com.raster.moneycraft.accounting.dto.VoucherDtos;
import com.raster.moneycraft.accounting.service.CompanyMasterSequenceHelper;
import com.raster.moneycraft.accounting.spi.VoucherInventoryBridge;
import com.raster.moneycraft.foundation.audit.AuditChainService;
import com.raster.moneycraft.foundation.audit.EditLogSnapshotService;
import com.raster.moneycraft.foundation.authority.AuthorityGuard;
import com.raster.moneycraft.foundation.error.MoneyCraftException;
import com.raster.moneycraft.foundation.preferences.UiPreferencesDtos;
import com.raster.moneycraft.foundation.preferences.UiPreferencesService;
import com.raster.moneycraft.foundation.security.CompanyGrantInfo;
import com.raster.moneycraft.foundation.security.CompanyRole;
import com.raster.moneycraft.foundation.security.MoneyCraftPrincipal;
import com.raster.moneycraft.foundation.security.RbacAuthorizationService;
import com.raster.moneycraft.inventory.dto.InventoryMasterDtos;
import com.raster.moneycraft.inventory.dto.SupplyChainReportDtos;
import com.raster.moneycraft.inventory.web.InventorySupplyChainController;
import com.raster.moneycraft.reporting.dto.ReportingDtos;
import com.raster.moneycraft.reporting.service.FinancialStatementService;
import com.raster.moneycraft.reporting.service.TallyLevel3ReportingService;
import java.io.InputStream;
import java.math.BigDecimal;
import java.sql.ResultSet;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.assertj.core.api.Assertions;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.ArgumentMatchers;
import org.mockito.Mockito;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowCallbackHandler;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;
import org.springframework.test.web.servlet.result.MockMvcResultMatchers;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionStatus;
import org.yaml.snakeyaml.Yaml;
import tools.jackson.databind.ObjectMapper;

/**
 * Pure JUnit 5 verification suite covering ALL 9 Wave 4 server parity gaps
 * (`GAP-W4-SRV-001` through `GAP-W4-SRV-009`), Golden Vector B (`₹ 0.00` variance),
 * mid-period negative stock FIFO, Physical Stock count-0 & variance delta, O2C/P2P pre-close,
 * manufacturing BOM cost rules, 12 costing + 8 NRV methods, COGS/GP, Stock Item Monthly,
 * optional-param Movement Analysis, Batch Ageing buckets, 360° Stock Query, OpenAPI YAML,
 * and Wave 4 keyboard command registry.
 */
class Wave4InventoryParityUnitTest {

    // =========================================================================
    // GAP-W4-SRV-003: Golden Vector B, Mid-Period Negative FIFO, Same-Day Order,
    // Annual FIFO vs Perpetual FIFO
    // =========================================================================

    @Test
    void goldenVectorBFifoAndAvgMatchTallyPrimeToZeroPaisaBeforeAndAfterBackdate() {
        UUID uomId = UUID.randomUUID();
        UUID itemFifoId = UUID.randomUUID();
        UUID itemAvgId = UUID.randomUUID();
        LocalDate booksFrom = LocalDate.of(2025, 4, 1);

        ValuationService svc = new ValuationService(
            Mockito.mock(JdbcTemplate.class),
            Mockito.mock(CompanyMasterSequenceHelper.class),
            Mockito.mock(RbacAuthorizationService.class),
            new ObjectMapper()
        );
        Map<UUID, ValuationService.UomConversionMeta> uoms = Map.of(
            uomId, new ValuationService.UomConversionMeta(uomId, "SIMPLE", "NOS", 0, null, null, null)
        );

        ValuationService.ItemValuationMeta fifoItem = itemMeta(itemFifoId, "Widget-FIFO", uomId, "FIFO", "AVG_PRICE", null);
        ValuationService.ItemValuationMeta avgItem = itemMeta(itemAvgId, "Widget-AVG", uomId, "AVG_COST", "AVG_PRICE", null);

        // Initial Golden Vector B: May 1 Purchase 10@100, May 2 Purchase 10@130, May 31 Sale 12@200
        List<ValuationService.RawMovement> initialRaw = List.of(
            rawMov(itemFifoId, LocalDate.of(2025, 5, 1), "PURCHASE", "INWARD", uomId, "10", "1000.00"),
            rawMov(itemFifoId, LocalDate.of(2025, 5, 2), "PURCHASE", "INWARD", uomId, "10", "1300.00"),
            rawMov(itemFifoId, LocalDate.of(2025, 5, 31), "SALES", "OUTWARD", uomId, "12", "2400.00")
        );
        LocalDate asOf = LocalDate.of(2025, 5, 31);

        ValuationService.PointValuation initFifo = svc.evaluatePointValuation(
            fifoItem, booksFrom, asOf, svc.buildEffectiveMovements(initialRaw, fifoItem, uoms, asOf), "FIFO", 2
        );
        Assertions.assertThat(initFifo.closingQty()).isEqualByComparingTo("8");
        Assertions.assertThat(initFifo.closingRate()).isEqualByComparingTo("130.00");
        Assertions.assertThat(initFifo.closingValue()).isEqualByComparingTo("1040.00");

        ValuationService.PointValuation initAvg = svc.evaluatePointValuation(
            avgItem, booksFrom, asOf, svc.buildEffectiveMovements(initialRaw, avgItem, uoms, asOf), "AVG_COST", 2
        );
        Assertions.assertThat(initAvg.closingQty()).isEqualByComparingTo("8");
        Assertions.assertThat(initAvg.closingRate()).isEqualByComparingTo("115.00");
        Assertions.assertThat(initAvg.closingValue()).isEqualByComparingTo("920.00");

        // After back-dated Purchase (2025-04-02 5@70) + Purchase Return Debit Note (2025-05-02 -2@130)
        // Intentionally supplied out of chronological order to test deterministic sorting!
        List<ValuationService.RawMovement> postBackdateRaw = List.of(
            rawMov(itemFifoId, LocalDate.of(2025, 5, 2), "DEBIT_NOTE", "OUTWARD", uomId, "2", "260.00"),
            rawMov(itemFifoId, LocalDate.of(2025, 5, 31), "SALES", "OUTWARD", uomId, "12", "2400.00"),
            rawMov(itemFifoId, LocalDate.of(2025, 5, 2), "PURCHASE", "INWARD", uomId, "10", "1300.00"),
            rawMov(itemFifoId, LocalDate.of(2025, 5, 1), "PURCHASE", "INWARD", uomId, "10", "1000.00"),
            rawMov(itemFifoId, LocalDate.of(2025, 4, 2), "PURCHASE", "INWARD", uomId, "5", "350.00")
        );

        ValuationService.PointValuation postFifo = svc.evaluatePointValuation(
            fifoItem, booksFrom, asOf, svc.buildEffectiveMovements(postBackdateRaw, fifoItem, uoms, asOf), "FIFO", 2
        );
        Assertions.assertThat(postFifo.closingQty()).isEqualByComparingTo("11");
        Assertions.assertThat(postFifo.closingRate()).isEqualByComparingTo("121.82");
        Assertions.assertThat(postFifo.closingValue()).isEqualByComparingTo("1340.00");

        ValuationService.PointValuation postAvg = svc.evaluatePointValuation(
            avgItem, booksFrom, asOf, svc.buildEffectiveMovements(postBackdateRaw, avgItem, uoms, asOf), "AVG_COST", 2
        );
        Assertions.assertThat(postAvg.closingQty()).isEqualByComparingTo("11");
        Assertions.assertThat(postAvg.closingRate()).isEqualByComparingTo("103.91");
        Assertions.assertThat(postAvg.closingValue()).isEqualByComparingTo("1143.04");
    }

    @Test
    void midPeriodNegativeStockFifoOffsetsPendingShortageAndAnnualVsPerpetualFifoDifferentiate() {
        UUID uomId = UUID.randomUUID();
        UUID itemId = UUID.randomUUID();
        LocalDate booksFrom = LocalDate.of(2025, 4, 1);

        ValuationService svc = new ValuationService(
            Mockito.mock(JdbcTemplate.class),
            Mockito.mock(CompanyMasterSequenceHelper.class),
            Mockito.mock(RbacAuthorizationService.class),
            new ObjectMapper()
        );
        Map<UUID, ValuationService.UomConversionMeta> uoms = Map.of(
            uomId, new ValuationService.UomConversionMeta(uomId, "SIMPLE", "NOS", 0, null, null, null)
        );
        ValuationService.ItemValuationMeta item = itemMeta(itemId, "Copper Rod", uomId, "FIFO", "AVG_PRICE", null);

        // Scenario 1: 10 OUT -> 15 IN @ 120 => closing 5 @ 120.00 = 600.00 (NEVER 15 @ ... = 1600.00!)
        List<ValuationService.RawMovement> negRaw1 = List.of(
            rawMov(itemId, LocalDate.of(2025, 5, 1), "SALES", "OUTWARD", uomId, "10", "1500.00"),
            rawMov(itemId, LocalDate.of(2025, 5, 5), "PURCHASE", "INWARD", uomId, "15", "1800.00")
        );
        LocalDate d1 = LocalDate.of(2025, 5, 10);
        List<ValuationService.EffectiveMovement> eff1 = svc.buildEffectiveMovements(negRaw1, item, uoms, d1);
        ValuationService.PointValuation pv1 = svc.evaluatePointValuation(item, booksFrom, d1, eff1, "FIFO", 2);
        Assertions.assertThat(pv1.closingQty()).isEqualByComparingTo("5");
        Assertions.assertThat(pv1.closingRate()).isEqualByComparingTo("120.00");
        Assertions.assertThat(pv1.closingValue()).isEqualByComparingTo("600.00");

        List<ValuationService.MutableLayer> layers1 = svc.buildSimulatedLayers(item, booksFrom, eff1, "FIFO", 2);
        BigDecimal layerSum = layers1.stream().map(l -> l.remainingQty).reduce(BigDecimal.ZERO, BigDecimal::add);
        Assertions.assertThat(layerSum).isEqualByComparingTo("5");

        // Scenario 2: 10 OUT -> 10 IN @ 100 -> 5 IN @ 120 => closing 5 @ 120.00 = 600.00
        List<ValuationService.RawMovement> negRaw2 = List.of(
            rawMov(itemId, LocalDate.of(2025, 5, 1), "SALES", "OUTWARD", uomId, "10", "1500.00"),
            rawMov(itemId, LocalDate.of(2025, 5, 3), "PURCHASE", "INWARD", uomId, "10", "1000.00"),
            rawMov(itemId, LocalDate.of(2025, 5, 5), "PURCHASE", "INWARD", uomId, "5", "600.00")
        );
        ValuationService.PointValuation pv2 = svc.evaluatePointValuation(
            item, booksFrom, d1, svc.buildEffectiveMovements(negRaw2, item, uoms, d1), "FIFO", 2
        );
        Assertions.assertThat(pv2.closingQty()).isEqualByComparingTo("5");
        Assertions.assertThat(pv2.closingRate()).isEqualByComparingTo("120.00");
        Assertions.assertThat(pv2.closingValue()).isEqualByComparingTo("600.00");

        // Scenario 3: Annual FIFO vs FIFO Perpetual across Indian FY rollover (Apr 1, 2026)
        List<ValuationService.RawMovement> multiFy = List.of(
            rawMov(itemId, LocalDate.of(2025, 5, 1), "PURCHASE", "INWARD", uomId, "5", "500.00"),
            rawMov(itemId, LocalDate.of(2025, 6, 1), "PURCHASE", "INWARD", uomId, "5", "1000.00"),
            rawMov(itemId, LocalDate.of(2026, 4, 10), "SALES", "OUTWARD", uomId, "5", "1200.00")
        );
        LocalDate fy2 = LocalDate.of(2026, 4, 15);
        List<ValuationService.EffectiveMovement> effFy2 = svc.buildEffectiveMovements(multiFy, item, uoms, fy2);

        ValuationService.PointValuation annualFifo = svc.evaluatePointValuation(item, booksFrom, fy2, effFy2, "FIFO_ANNUAL", 2);
        Assertions.assertThat(annualFifo.closingQty()).isEqualByComparingTo("5");
        Assertions.assertThat(annualFifo.closingRate()).isEqualByComparingTo("150.00");
        Assertions.assertThat(annualFifo.closingValue()).isEqualByComparingTo("750.00");

        ValuationService.PointValuation perpFifo = svc.evaluatePointValuation(item, booksFrom, fy2, effFy2, "FIFO_PERPETUAL", 2);
        Assertions.assertThat(perpFifo.closingQty()).isEqualByComparingTo("5");
        Assertions.assertThat(perpFifo.closingRate()).isEqualByComparingTo("200.00");
        Assertions.assertThat(perpFifo.closingValue()).isEqualByComparingTo("1000.00");
    }

    // =========================================================================
    // GAP-W4-SRV-001: Physical Stock Preview, Count 0, Surplus Cost & Dynamic Backdate
    // =========================================================================

    @Test
    void physicalStockPreviewAndBridgeSupportZeroCountSurplusValuationAndBackdatedRecalc() {
        UUID companyId = UUID.randomUUID();
        UUID journalId = UUID.randomUUID();
        UUID itemId = UUID.randomUUID();
        UUID uomId = UUID.randomUUID();
        UUID godownId = UUID.randomUUID();
        LocalDate asOf = LocalDate.of(2025, 5, 31);

        // 1. Preview endpoint verifies shortage (100->85), count 0 (50->0), surplus (100->115 @ live 120.00), and none
        JdbcTemplate jdbc = Mockito.mock(JdbcTemplate.class);
        CompanyMasterSequenceHelper seq = Mockito.mock(CompanyMasterSequenceHelper.class);
        RbacAuthorizationService rbac = Mockito.mock(RbacAuthorizationService.class);
        ValuationService valMock = Mockito.mock(ValuationService.class);

        Mockito.when(seq.readCompanyCurrencyMeta(companyId))
            .thenReturn(new CompanyMasterSequenceHelper.CompanyCurrencyMeta(2, "INR", "SINGLE_STEP"));
        Mockito.when(valMock.findMainLocationGodownId(companyId)).thenReturn(godownId);
        Mockito.doNothing().when(jdbc).query(
            ArgumentMatchers.contains("FROM mc_godown"),
            ArgumentMatchers.any(RowCallbackHandler.class),
            ArgumentMatchers.eq(companyId)
        );
        ValuationService.ItemValuationMeta meta = itemMeta(itemId, "Steel Coil", uomId, "AVG_COST", "AVG_PRICE", null);
        Mockito.when(valMock.loadSingleItemMeta(companyId, itemId)).thenReturn(meta);
        Mockito.when(valMock.computeBatchBookQtyAsOf(companyId, itemId, godownId, "B-SHORT", asOf, null))
            .thenReturn(new BigDecimal("100"));
        Mockito.when(valMock.computeBatchBookQtyAsOf(companyId, itemId, godownId, "B-ZERO", asOf, null))
            .thenReturn(new BigDecimal("50"));
        Mockito.when(valMock.computeBatchBookQtyAsOf(companyId, itemId, godownId, "B-SURP", asOf, null))
            .thenReturn(new BigDecimal("100"));
        Mockito.when(valMock.resolveUnitCostAsOf(companyId, meta, asOf, 2))
            .thenReturn(new BigDecimal("120.00"));

        InventoryReportingService reporting = new InventoryReportingService(jdbc, seq, rbac, valMock);
        SupplyChainReportDtos.PhysicalStockPreviewResponse preview = reporting.previewPhysicalStock(
            adminPrincipal(companyId),
            companyId,
            new SupplyChainReportDtos.PhysicalStockPreviewRequest(
                asOf,
                List.of(
                    new SupplyChainReportDtos.PhysicalStockPreviewLineInput(itemId, godownId, "B-SHORT", "85"),
                    new SupplyChainReportDtos.PhysicalStockPreviewLineInput(itemId, godownId, "B-ZERO", "0"),
                    new SupplyChainReportDtos.PhysicalStockPreviewLineInput(itemId, godownId, "B-SURP", "115")
                )
            )
        );
        Assertions.assertThat(preview.lines()).hasSize(3);
        Assertions.assertThat(preview.lines().get(0).varianceQty()).isEqualTo("-15");
        Assertions.assertThat(preview.lines().get(0).adjustmentDirection()).isEqualTo("OUTWARD");
        Assertions.assertThat(preview.lines().get(0).varianceValue()).isEqualTo("-1800.00");

        Assertions.assertThat(preview.lines().get(1).physicalCountedQty()).isEqualTo("0");
        Assertions.assertThat(preview.lines().get(1).varianceQty()).isEqualTo("-50");
        Assertions.assertThat(preview.lines().get(1).adjustmentDirection()).isEqualTo("OUTWARD");
        Assertions.assertThat(preview.lines().get(1).varianceValue()).isEqualTo("-6000.00");

        Assertions.assertThat(preview.lines().get(2).varianceQty()).isEqualTo("15");
        Assertions.assertThat(preview.lines().get(2).adjustmentDirection()).isEqualTo("INWARD");
        Assertions.assertThat(preview.lines().get(2).valuationRate()).isEqualTo("120.00");
        Assertions.assertThat(preview.lines().get(2).varianceValue()).isEqualTo("1800.00");
        Assertions.assertThat(preview.totalVarianceQty()).isEqualTo("-50");
        Assertions.assertThat(preview.totalVarianceValue()).isEqualTo("-6000.00");

        // 2. Posting Physical Stock count = 0 via InventoryVoucherBridgeService computes OUTWARD 50 & persists variance
        JdbcTemplate bridgeJdbc = Mockito.mock(JdbcTemplate.class);
        ValuationService bridgeVal = Mockito.mock(ValuationService.class);
        stubBridgeMocks(bridgeJdbc, bridgeVal, companyId, itemId, uomId, godownId, true);
        Mockito.when(bridgeVal.computeBatchBookQtyAsOf(companyId, itemId, godownId, "Primary Batch", asOf, null))
            .thenReturn(new BigDecimal("50"));
        Mockito.when(bridgeVal.resolveUnitCostAsOf(ArgumentMatchers.eq(companyId), ArgumentMatchers.any(), ArgumentMatchers.eq(asOf), ArgumentMatchers.eq(2)))
            .thenReturn(new BigDecimal("120.00"));

        InventoryVoucherBridgeService bridge = new InventoryVoucherBridgeService(bridgeJdbc, bridgeVal);
        VoucherDtos.VoucherInventoryLineDto zeroCountLine = new VoucherDtos.VoucherInventoryLineDto(
            null, 1, null, itemId, "Steel Coil", null, uomId, "NOS",
            "0", "0", null, "0", "0.00", null, null, null, null, null, false, List.of(),
            null, null, "0", null, null
        );
        VoucherInventoryBridge.PreparedInventoryContext ctx = bridge.lockAndPrepareInventory(
            new VoucherInventoryBridge.InventoryPrepareCommand(
                companyId, null, asOf, asOf, 2, "PHYSICAL_STOCK", false, true, false,
                "AS_VOUCHER", "NORMAL", "POSTED", null, false, null, null, "PHY-1",
                Set.of(itemId), List.of(), List.of(zeroCountLine)
            )
        );
        bridge.persistAndApplyInventory(new VoucherInventoryBridge.InventoryPersistCommand(
            companyId, journalId, "PHY-1", asOf, "POSTED", "NORMAL", false,
            "PHYSICAL_STOCK", true, null, null, ctx
        ));

        ArgumentCaptor<Object[]> insertArgs = ArgumentCaptor.forClass(Object[].class);
        Mockito.verify(bridgeJdbc).update(
            ArgumentMatchers.contains("INSERT INTO mc_inventory_allocation"),
            insertArgs.capture()
        );
        Object[] args = insertArgs.getValue();
        Assertions.assertThat(args[6]).isEqualTo("OUTWARD");
        Assertions.assertThat((BigDecimal) args[8]).isEqualByComparingTo("50");
        Assertions.assertThat((BigDecimal) args[13]).isEqualByComparingTo("6000.00");
        Assertions.assertThat((BigDecimal) args[18]).isEqualByComparingTo("0");
        Assertions.assertThat((BigDecimal) args[19]).isEqualByComparingTo("50");
        Assertions.assertThat((BigDecimal) args[20]).isEqualByComparingTo("-50");

        // 3. Dynamic Physical Stock in ValuationService: back-dated +20 purchase before count 85 keeps closing == 85!
        ValuationService realVal = new ValuationService(
            Mockito.mock(JdbcTemplate.class),
            Mockito.mock(CompanyMasterSequenceHelper.class),
            Mockito.mock(RbacAuthorizationService.class),
            new ObjectMapper()
        );
        Map<UUID, ValuationService.UomConversionMeta> uoms = Map.of(
            uomId, new ValuationService.UomConversionMeta(uomId, "SIMPLE", "NOS", 0, null, null, null)
        );
        List<ValuationService.RawMovement> rawWithBackdate = List.of(
            new ValuationService.RawMovement(
                UUID.randomUUID(), UUID.randomUUID(), itemId,
                LocalDate.of(2025, 5, 1), LocalDate.of(2025, 5, 1),
                "Purchase", "PURCHASE", "P-1", null, null, null,
                "INWARD", uomId, new BigDecimal("100"), new BigDecimal("10000.00"),
                null, null, godownId, null
            ),
            new ValuationService.RawMovement(
                UUID.randomUUID(), UUID.randomUUID(), itemId,
                LocalDate.of(2025, 5, 10), LocalDate.of(2025, 5, 10),
                "Purchase", "PURCHASE", "P-2", null, null, null,
                "INWARD", uomId, new BigDecimal("20"), new BigDecimal("2000.00"),
                null, null, godownId, null
            ),
            new ValuationService.RawMovement(
                UUID.randomUUID(), UUID.randomUUID(), itemId,
                LocalDate.of(2025, 5, 20), LocalDate.of(2025, 5, 20),
                "Physical Stock", "PHYSICAL_STOCK", "PHY-1", null, null, null,
                "OUTWARD", uomId, new BigDecimal("15"), new BigDecimal("1500.00"),
                null, null, godownId, null,
                new BigDecimal("85"), new BigDecimal("100"), new BigDecimal("-15")
            )
        );
        ValuationService.PointValuation pvAfterBackdate = realVal.evaluatePointValuation(
            meta,
            LocalDate.of(2025, 4, 1),
            LocalDate.of(2025, 5, 31),
            realVal.buildEffectiveMovements(rawWithBackdate, meta, uoms, LocalDate.of(2025, 5, 31)),
            "AVG_COST",
            2
        );
        Assertions.assertThat(pvAfterBackdate.closingQty()).isEqualByComparingTo("85");
        Assertions.assertThat(pvAfterBackdate.closingValue()).isEqualByComparingTo("8500.00");
    }

    // =========================================================================
    // GAP-W4-SRV-002: Order Pre-Close, Party/Category Scoping, Over-Fulfillment,
    // dueOnDate, Bills Pending
    // =========================================================================

    @Test
    void orderPrecloseValidatesBoundsEtagAndUpdatesStatusWithEditLogAndAudit() {
        UUID companyId = UUID.randomUUID();
        UUID orderAllocId = UUID.randomUUID();
        UUID orderJournalId = UUID.randomUUID();
        UUID fulfillId = UUID.randomUUID();
        UUID itemId = UUID.randomUUID();
        UUID uomId = UUID.randomUUID();
        UUID partyId = UUID.randomUUID();

        JdbcTemplate jdbc = Mockito.mock(JdbcTemplate.class);
        PlatformTransactionManager txMgr = Mockito.mock(PlatformTransactionManager.class);
        Mockito.when(txMgr.getTransaction(ArgumentMatchers.any())).thenReturn(Mockito.mock(TransactionStatus.class));
        AuthorityGuard authorityGuard = Mockito.mock(AuthorityGuard.class);
        RbacAuthorizationService rbac = Mockito.mock(RbacAuthorizationService.class);
        CompanyMasterSequenceHelper seq = Mockito.mock(CompanyMasterSequenceHelper.class);
        EditLogSnapshotService editLog = Mockito.mock(EditLogSnapshotService.class);
        AuditChainService audit = Mockito.mock(AuditChainService.class);

        Mockito.when(seq.allocateForAlterOrDelete(companyId, false)).thenReturn(
            new CompanyMasterSequenceHelper.AllocatedMasterSeq(
                2, "INR", "SINGLE_STEP", 10L, 42L, LocalDate.of(2025, 4, 1), true
            )
        );

        stubLockedOrderLine(jdbc, companyId, orderAllocId, fulfillId, orderJournalId, partyId, itemId, uomId,
            "SO-001", "100", "40", "40", "0", "0", "PARTIAL", 3L, "250.00");

        OrderPrecloseService svc = new OrderPrecloseService(
            jdbc, txMgr, authorityGuard, rbac, seq, editLog, audit
        );
        MoneyCraftPrincipal actor = adminPrincipal(companyId);

        // 1. Blank reason -> 422 MC-INV-PRECLOSE-REASON-REQUIRED
        Assertions.assertThatThrownBy(() -> svc.precloseOrder(
            actor, companyId, orderAllocId, "\"v3\"",
            new SupplyChainReportDtos.PrecloseOrderRequest("20", "   ", LocalDate.of(2025, 5, 25))
        )).isInstanceOf(MoneyCraftException.class)
            .satisfies(ex -> Assertions.assertThat(((MoneyCraftException) ex).code())
                .isEqualTo("MC-INV-PRECLOSE-REASON-REQUIRED"));

        // 2. Exceeding pending qty (60) -> 422 MC-INV-PRECLOSE-QTY-INVALID
        Assertions.assertThatThrownBy(() -> svc.precloseOrder(
            actor, companyId, orderAllocId, "\"v3\"",
            new SupplyChainReportDtos.PrecloseOrderRequest("65", "Customer cancelled excess", LocalDate.of(2025, 5, 25))
        )).isInstanceOf(MoneyCraftException.class)
            .satisfies(ex -> Assertions.assertThat(((MoneyCraftException) ex).code())
                .isEqualTo("MC-INV-PRECLOSE-QTY-INVALID"));

        // 3. Stale If-Match -> 412 MC-CONCURRENCY-STALE-VERSION
        Assertions.assertThatThrownBy(() -> svc.precloseOrder(
            actor, companyId, orderAllocId, "\"v1\"",
            new SupplyChainReportDtos.PrecloseOrderRequest("60", "Cancelled balance", LocalDate.of(2025, 5, 25))
        )).isInstanceOf(MoneyCraftException.class)
            .satisfies(ex -> Assertions.assertThat(((MoneyCraftException) ex).code())
                .isEqualTo("MC-CONCURRENCY-STALE-VERSION"));

        // 4. Valid full pre-close of remaining 60 -> status PRECLOSED, versionNo 4, Edit Log + Audit recorded
        SupplyChainReportDtos.OpenOrderLineDto res = svc.precloseOrder(
            actor, companyId, orderAllocId, "\"v3\"",
            new SupplyChainReportDtos.PrecloseOrderRequest("60", "Short-closed per buyer email", LocalDate.of(2025, 5, 25))
        );
        Assertions.assertThat(res.status()).isEqualTo("PRECLOSED");
        Assertions.assertThat(res.preclosedQty()).isEqualTo("60");
        Assertions.assertThat(res.pendingQty()).isEqualTo("0");
        Assertions.assertThat(res.precloseReason()).isEqualTo("Short-closed per buyer email");
        Assertions.assertThat(res.versionNo()).isEqualTo(4L);

        Mockito.verify(editLog).recordVersion(
            ArgumentMatchers.eq(companyId), ArgumentMatchers.eq("VOUCHER"), ArgumentMatchers.eq(orderJournalId),
            ArgumentMatchers.anyLong(), ArgumentMatchers.eq(42L), ArgumentMatchers.eq(4L),
            ArgumentMatchers.eq("ALTER"), ArgumentMatchers.eq(actor.principalId()), ArgumentMatchers.eq("erp.admin"),
            ArgumentMatchers.eq("SO-001"), ArgumentMatchers.eq(LocalDate.of(2025, 5, 1)),
            ArgumentMatchers.any(), ArgumentMatchers.any()
        );
        Mockito.verify(audit).appendCompanyEvent(
            ArgumentMatchers.eq(companyId), ArgumentMatchers.eq(actor.principalId()), ArgumentMatchers.eq("PERSON"),
            ArgumentMatchers.eq("ORDER_PRECLOSE"), ArgumentMatchers.eq("ORDER_FULFILLMENT"),
            ArgumentMatchers.eq(orderAllocId.toString()), ArgumentMatchers.eq("SUCCESS"),
            ArgumentMatchers.isNull(), ArgumentMatchers.anyMap()
        );
    }

    @Test
    void orderScopingOverFulfillmentGuardDueOnDateAndBillsPendingWorkCleanly() {
        Assertions.assertThat(InventoryVoucherBridgeService.resolveExpectedOrderCategory("DELIVERY_NOTE"))
            .isEqualTo("SALES_ORDER");
        Assertions.assertThat(InventoryVoucherBridgeService.resolveExpectedOrderCategory("RECEIPT_NOTE"))
            .isEqualTo("PURCHASE_ORDER");
        Assertions.assertThat(InventoryVoucherBridgeService.resolveExpectedOrderCategory("MATERIAL_OUT"))
            .isEqualTo("JOB_WORK_OUT_ORDER");
        Assertions.assertThat(InventoryVoucherBridgeService.resolveExpectedOrderCategory("MATERIAL_IN"))
            .isEqualTo("JOB_WORK_IN_ORDER");

        UUID companyId = UUID.randomUUID();
        UUID journalId = UUID.randomUUID();
        UUID itemId = UUID.randomUUID();
        UUID uomId = UUID.randomUUID();
        UUID godownId = UUID.randomUUID();
        UUID partyId = UUID.randomUUID();
        LocalDate orderDate = LocalDate.of(2025, 5, 10);
        LocalDate customDueDate = LocalDate.of(2025, 6, 30);

        JdbcTemplate jdbc = Mockito.mock(JdbcTemplate.class);
        ValuationService val = Mockito.mock(ValuationService.class);
        stubBridgeMocks(jdbc, val, companyId, itemId, uomId, godownId, true);

        InventoryVoucherBridgeService bridge = new InventoryVoucherBridgeService(jdbc, val);

        // 1. Persisting SALES_ORDER writes custom dueOnDate (2025-06-30), NOT effectiveDate (2025-05-10)
        VoucherDtos.VoucherInventoryLineDto soLine = new VoucherDtos.VoucherInventoryLineDto(
            null, 1, null, itemId, "Widget", "OUTWARD", uomId, "NOS",
            "10", "10", "100.00", "0", "0.00", "1000.00", null, "SO-99", null, null, false, List.of(),
            customDueDate, false, null, null, null
        );
        VoucherInventoryBridge.PreparedInventoryContext soCtx = bridge.lockAndPrepareInventory(
            new VoucherInventoryBridge.InventoryPrepareCommand(
                companyId, null, orderDate, orderDate, 2, "SALES_ORDER", false, false, false,
                "ITEM_INVOICE", "NORMAL", "POSTED", partyId, false, null, null, "SO-99",
                Set.of(itemId), List.of(), List.of(soLine)
            )
        );
        bridge.persistAndApplyInventory(new VoucherInventoryBridge.InventoryPersistCommand(
            companyId, journalId, "SO-99", orderDate, "POSTED", "NORMAL", false,
            "SALES_ORDER", false, partyId, null, soCtx
        ));
        ArgumentCaptor<Object[]> olfArgs = ArgumentCaptor.forClass(Object[].class);
        Mockito.verify(jdbc).update(
            ArgumentMatchers.contains("INSERT INTO mc_order_line_fulfillment"),
            olfArgs.capture()
        );
        Assertions.assertThat(olfArgs.getValue()[7]).isEqualTo(customDueDate);

        // 2. DELIVERY_NOTE exceeding orderedQty - preclosedQty throws 422 MC-INV-ORDER-OVERFULFILLED
        Mockito.when(jdbc.query(
            ArgumentMatchers.contains("FROM mc_order_line_fulfillment olf"),
            ArgumentMatchers.<RowMapper<Object>>any(),
            ArgumentMatchers.eq(companyId),
            ArgumentMatchers.eq(itemId),
            ArgumentMatchers.eq("SALES_ORDER"),
            ArgumentMatchers.eq(partyId),
            ArgumentMatchers.eq(partyId),
            ArgumentMatchers.eq("SO-99")
        )).thenAnswer(inv -> {
            RowMapper<?> mapper = inv.getArgument(1);
            ResultSet rs = Mockito.mock(ResultSet.class);
            Mockito.when(rs.getObject("id", UUID.class)).thenReturn(UUID.randomUUID());
            Mockito.when(rs.getBigDecimal("ordered_qty")).thenReturn(new BigDecimal("10"));
            Mockito.when(rs.getBigDecimal("delivered_received_qty")).thenReturn(new BigDecimal("4"));
            Mockito.when(rs.getBigDecimal("billed_qty")).thenReturn(BigDecimal.ZERO);
            Mockito.when(rs.getBigDecimal("rejected_qty")).thenReturn(BigDecimal.ZERO);
            Mockito.when(rs.getBigDecimal("preclosed_qty")).thenReturn(new BigDecimal("2"));
            Mockito.when(rs.getString("tracking_no")).thenReturn(null);
            Mockito.when(rs.getString("status")).thenReturn("PARTIAL");
            return List.of(mapper.mapRow(rs, 0));
        });

        VoucherDtos.VoucherInventoryLineDto dnExcess = new VoucherDtos.VoucherInventoryLineDto(
            null, 1, null, itemId, "Widget", "OUTWARD", uomId, "NOS",
            "5", "5", "100.00", "0", "0.00", "500.00", null, "SO-99", "DC-01", null, false, List.of(),
            null, false, null, null, null
        );
        VoucherInventoryBridge.PreparedInventoryContext dnCtx = bridge.lockAndPrepareInventory(
            new VoucherInventoryBridge.InventoryPrepareCommand(
                companyId, null, orderDate, orderDate, 2, "DELIVERY_NOTE", false, true, false,
                "ITEM_INVOICE", "NORMAL", "POSTED", partyId, false, null, null, "DC-01",
                Set.of(itemId), List.of(), List.of(dnExcess)
            )
        );
        Assertions.assertThatThrownBy(() -> bridge.persistAndApplyInventory(
            new VoucherInventoryBridge.InventoryPersistCommand(
                companyId, UUID.randomUUID(), "DC-01", orderDate, "POSTED", "NORMAL", false,
                "DELIVERY_NOTE", true, partyId, null, dnCtx
            )
        )).isInstanceOf(MoneyCraftException.class)
            .satisfies(ex -> Assertions.assertThat(((MoneyCraftException) ex).code())
                .isEqualTo("MC-INV-ORDER-OVERFULFILLED"));

        // 3. Bills Pending computes delivered - billed - rejected > 0
        JdbcTemplate repJdbc = Mockito.mock(JdbcTemplate.class);
        CompanyMasterSequenceHelper seq = Mockito.mock(CompanyMasterSequenceHelper.class);
        RbacAuthorizationService rbac = Mockito.mock(RbacAuthorizationService.class);
        Mockito.when(seq.readCompanyCurrencyMeta(companyId))
            .thenReturn(new CompanyMasterSequenceHelper.CompanyCurrencyMeta(2, "INR", "SINGLE_STEP"));
        Mockito.doAnswer(inv -> {
            RowCallbackHandler rch = inv.getArgument(1);
            ResultSet rs = Mockito.mock(ResultSet.class);
            Mockito.when(rs.getObject("journal_id", UUID.class)).thenReturn(journalId);
            Mockito.when(rs.getObject("alloc_id", UUID.class)).thenReturn(UUID.randomUUID());
            Mockito.when(rs.getObject("voucher_date", LocalDate.class)).thenReturn(LocalDate.of(2025, 5, 10));
            Mockito.when(rs.getString("voucher_number")).thenReturn("DN-001");
            Mockito.when(rs.getString("tracking_no")).thenReturn("TRK-001");
            Mockito.when(rs.getString("order_ref_no")).thenReturn("SO-99");
            Mockito.when(rs.getObject("party_ledger_id", UUID.class)).thenReturn(partyId);
            Mockito.when(rs.getString("party_name")).thenReturn("Acme Buyer");
            Mockito.when(rs.getObject("stock_item_id", UUID.class)).thenReturn(itemId);
            Mockito.when(rs.getString("item_name")).thenReturn("Widget");
            Mockito.when(rs.getString("uom_symbol")).thenReturn("NOS");
            Mockito.when(rs.getBigDecimal("note_qty")).thenReturn(new BigDecimal("10"));
            Mockito.when(rs.getBigDecimal("billed_qty")).thenReturn(new BigDecimal("4"));
            Mockito.when(rs.getBigDecimal("rejected_qty")).thenReturn(new BigDecimal("1"));
            Mockito.when(rs.getBigDecimal("rate")).thenReturn(new BigDecimal("200.00"));
            Mockito.when(rs.getBigDecimal("amount")).thenReturn(new BigDecimal("2000.00"));
            rch.processRow(rs);
            return null;
        }).when(repJdbc).query(
            ArgumentMatchers.contains("FROM mc_inventory_allocation ia"),
            ArgumentMatchers.any(RowCallbackHandler.class),
            ArgumentMatchers.any(Object[].class)
        );

        InventoryReportingService repSvc = new InventoryReportingService(repJdbc, seq, rbac, val);
        SupplyChainReportDtos.BillsPendingReportDto bp = repSvc.getBillsPending(
            adminPrincipal(companyId), companyId, "SALES_BILLS_TO_MAKE", null, LocalDate.of(2025, 5, 31), null
        );
        Assertions.assertThat(bp.rows()).hasSize(1);
        Assertions.assertThat(bp.rows().getFirst().pendingQty()).isEqualTo("5");
        Assertions.assertThat(bp.rows().getFirst().pendingValue()).isEqualTo("1000.00");
        Assertions.assertThat(bp.totalPendingQty()).isEqualTo("5");
        Assertions.assertThat(bp.totalPendingValue()).isEqualTo("1000.00");
    }

    // =========================================================================
    // GAP-W4-SRV-004: Non-Storage Godown Guard, BOM Co-Product <= 100%,
    // ORACLE-INV-004 Manufacturing Cost & Transfer Additional Costs
    // =========================================================================

    @Test
    void nonStorageGodownRejectedBomOracle190ItemizedCostsAndTransferCapitalization() {
        UUID companyId = UUID.randomUUID();
        UUID itemId = UUID.randomUUID();
        UUID uomId = UUID.randomUUID();
        UUID nonStorageGodownId = UUID.randomUUID();

        // 1. Non-storage godown (allow_storage_of_materials = false) -> 422 MC-INV-GODOWN-NO-STORAGE
        JdbcTemplate jdbc = Mockito.mock(JdbcTemplate.class);
        ValuationService valMock = Mockito.mock(ValuationService.class);
        stubBridgeMocks(jdbc, valMock, companyId, itemId, uomId, nonStorageGodownId, false);
        InventoryVoucherBridgeService bridge = new InventoryVoucherBridgeService(jdbc, valMock);

        VoucherDtos.VoucherInventoryLineDto line = new VoucherDtos.VoucherInventoryLineDto(
            null, 1, null, itemId, "Widget", "INWARD", uomId, "NOS",
            "5", "5", "100.00", "0", "0.00", "500.00", null, null, null, null, false, List.of()
        );
        Assertions.assertThatThrownBy(() -> bridge.lockAndPrepareInventory(
            new VoucherInventoryBridge.InventoryPrepareCommand(
                companyId, null, LocalDate.of(2025, 5, 10), LocalDate.of(2025, 5, 10), 2,
                "PURCHASE", false, true, false, "ITEM_INVOICE", "NORMAL", "POSTED",
                null, false, null, null, "PUR-1", Set.of(itemId), List.of(), List.of(line)
            )
        )).isInstanceOf(MoneyCraftException.class)
            .satisfies(ex -> Assertions.assertThat(((MoneyCraftException) ex).code())
                .isEqualTo("MC-INV-GODOWN-NO-STORAGE"));

        // 2. Transfer additional costs capitalized into FIFO/AVG closing stock (1000 OUT -> 1050 IN => +50)
        ValuationService realVal = new ValuationService(
            Mockito.mock(JdbcTemplate.class),
            Mockito.mock(CompanyMasterSequenceHelper.class),
            Mockito.mock(RbacAuthorizationService.class),
            new ObjectMapper()
        );
        Map<UUID, ValuationService.UomConversionMeta> uoms = Map.of(
            uomId, new ValuationService.UomConversionMeta(uomId, "SIMPLE", "NOS", 0, null, null, null)
        );
        ValuationService.ItemValuationMeta fifoMeta = itemMeta(itemId, "Widget", uomId, "FIFO", "AVG_PRICE", null);
        UUID transferJournalId = UUID.randomUUID();
        List<ValuationService.RawMovement> transferMovs = List.of(
            rawMov(itemId, LocalDate.of(2025, 5, 1), "PURCHASE", "INWARD", uomId, "10", "1000.00"),
            new ValuationService.RawMovement(
                UUID.randomUUID(), transferJournalId, itemId,
                LocalDate.of(2025, 5, 5), LocalDate.of(2025, 5, 5),
                "Stock Journal", "STOCK_JOURNAL", "SJ-1", null, null, null,
                "OUTWARD", uomId, new BigDecimal("10"), new BigDecimal("1000.00"),
                null, null, UUID.randomUUID(), null
            ),
            new ValuationService.RawMovement(
                UUID.randomUUID(), transferJournalId, itemId,
                LocalDate.of(2025, 5, 5), LocalDate.of(2025, 5, 5),
                "Stock Journal", "STOCK_JOURNAL", "SJ-1", null, null, null,
                "INWARD", uomId, new BigDecimal("10"), new BigDecimal("1050.00"),
                null, null, UUID.randomUUID(), null
            )
        );
        ValuationService.PointValuation transferPv = realVal.evaluatePointValuation(
            fifoMeta,
            LocalDate.of(2025, 4, 1),
            LocalDate.of(2025, 5, 10),
            realVal.buildEffectiveMovements(transferMovs, fifoMeta, uoms, LocalDate.of(2025, 5, 10)),
            "FIFO",
            2
        );
        Assertions.assertThat(transferPv.closingQty()).isEqualByComparingTo("10");
        Assertions.assertThat(transferPv.closingRate()).isEqualByComparingTo("105.00");
        Assertions.assertThat(transferPv.closingValue()).isEqualByComparingTo("1050.00");

        // 3. BOM co-product > 100% guard -> 422 MC-INV-BOM-COST-ALLOC-EXCEEDS-100
        InventoryMasterService masterSvc = new InventoryMasterService(
            Mockito.mock(JdbcTemplate.class),
            Mockito.mock(PlatformTransactionManager.class),
            Mockito.mock(AuthorityGuard.class),
            Mockito.mock(RbacAuthorizationService.class),
            Mockito.mock(CompanyMasterSequenceHelper.class),
            Mockito.mock(EditLogSnapshotService.class),
            Mockito.mock(AuditChainService.class),
            realVal,
            new ObjectMapper()
        );
        UUID rawId = UUID.randomUUID();
        UUID co1Id = UUID.randomUUID();
        UUID co2Id = UUID.randomUUID();
        Assertions.assertThatThrownBy(() -> masterSvc.createBom(
            adminPrincipal(companyId),
            companyId,
            new InventoryMasterDtos.UpsertBomRequest(
                itemId,
                "Bad BOM",
                "10",
                List.of(),
                List.of(
                    new InventoryMasterDtos.BomComponentDto(1, rawId, rawId, null, null, "RAW_MATERIAL", null, null, "5", "0"),
                    new InventoryMasterDtos.BomComponentDto(2, co1Id, co1Id, null, null, "CO_PRODUCT", null, null, "2", "60"),
                    new InventoryMasterDtos.BomComponentDto(3, co2Id, co2Id, null, null, "BY_PRODUCT", null, null, "1", "50")
                ),
                true,
                null
            )
        )).isInstanceOf(MoneyCraftException.class)
            .satisfies(ex -> Assertions.assertThat(((MoneyCraftException) ex).code())
                .isEqualTo("MC-INV-BOM-COST-ALLOC-EXCEEDS-100"));
    }

    @Test
    void manufacturingPreviewOracleInv004ComputesExact190UnitCostWithItemizedCostsAndScrapCredit() {
        UUID companyId = UUID.randomUUID();
        UUID bomId = UUID.randomUUID();
        UUID finItemId = UUID.randomUUID();
        UUID rm1Id = UUID.randomUUID();
        UUID rm2Id = UUID.randomUUID();
        UUID scrapId = UUID.randomUUID();
        UUID uomId = UUID.randomUUID();
        UUID labourLedgerId = UUID.randomUUID();
        UUID powerLedgerId = UUID.randomUUID();
        LocalDate asOf = LocalDate.of(2025, 5, 31);

        JdbcTemplate jdbc = Mockito.mock(JdbcTemplate.class);
        CompanyMasterSequenceHelper seq = Mockito.mock(CompanyMasterSequenceHelper.class);
        RbacAuthorizationService rbac = Mockito.mock(RbacAuthorizationService.class);
        Mockito.when(seq.readCompanyCurrencyMeta(companyId))
            .thenReturn(new CompanyMasterSequenceHelper.CompanyCurrencyMeta(2, "INR", "SINGLE_STEP"));
        Mockito.when(seq.readBooksBeginningFrom(companyId)).thenReturn(LocalDate.of(2025, 4, 1));

        String rulesJson = """
            [
              {"ledgerId":"%s","description":"Direct Labour","calculationBasis":"FIXED_AMOUNT","rateOrAmount":"200.00"},
              {"ledgerId":"%s","description":"Factory Power","calculationBasis":"FIXED_AMOUNT","rateOrAmount":"150.00"}
            ]
            """.formatted(labourLedgerId, powerLedgerId);

        Mockito.when(jdbc.query(
            ArgumentMatchers.contains("FROM mc_bom b"),
            ArgumentMatchers.<RowMapper<Object>>any(),
            ArgumentMatchers.eq(companyId),
            ArgumentMatchers.eq(bomId)
        )).thenAnswer(inv -> {
            RowMapper<?> mapper = inv.getArgument(1);
            ResultSet rs = Mockito.mock(ResultSet.class);
            Mockito.when(rs.getObject("id", UUID.class)).thenReturn(bomId);
            Mockito.when(rs.getObject("stock_item_id", UUID.class)).thenReturn(finItemId);
            Mockito.when(rs.getString("item_name")).thenReturn("Assembled Motor");
            Mockito.when(rs.getString("uom_symbol")).thenReturn("NOS");
            Mockito.when(rs.getString("bom_name")).thenReturn("Standard Assembly");
            Mockito.when(rs.getBigDecimal("unit_of_manufacture")).thenReturn(new BigDecimal("10"));
            Mockito.when(rs.getString("rules_json")).thenReturn(rulesJson);
            return List.of(mapper.mapRow(rs, 0));
        });

        Mockito.when(jdbc.query(
            ArgumentMatchers.contains("FROM mc_bom_component"),
            ArgumentMatchers.<RowMapper<Object>>any(),
            ArgumentMatchers.eq(companyId),
            ArgumentMatchers.eq(bomId)
        )).thenAnswer(inv -> {
            RowMapper<?> mapper = inv.getArgument(1);
            ResultSet r1 = Mockito.mock(ResultSet.class);
            Mockito.when(r1.getInt("line_no")).thenReturn(1);
            Mockito.when(r1.getObject("component_item_id", UUID.class)).thenReturn(rm1Id);
            Mockito.when(r1.getString("component_type")).thenReturn("RAW_MATERIAL");
            Mockito.when(r1.getBigDecimal("quantity")).thenReturn(new BigDecimal("10"));
            Mockito.when(r1.getBigDecimal("cost_allocation_pct")).thenReturn(BigDecimal.ZERO);

            ResultSet r2 = Mockito.mock(ResultSet.class);
            Mockito.when(r2.getInt("line_no")).thenReturn(2);
            Mockito.when(r2.getObject("component_item_id", UUID.class)).thenReturn(rm2Id);
            Mockito.when(r2.getString("component_type")).thenReturn("RAW_MATERIAL");
            Mockito.when(r2.getBigDecimal("quantity")).thenReturn(new BigDecimal("10"));
            Mockito.when(r2.getBigDecimal("cost_allocation_pct")).thenReturn(BigDecimal.ZERO);

            ResultSet r3 = Mockito.mock(ResultSet.class);
            Mockito.when(r3.getInt("line_no")).thenReturn(3);
            Mockito.when(r3.getObject("component_item_id", UUID.class)).thenReturn(scrapId);
            Mockito.when(r3.getString("component_type")).thenReturn("SCRAP");
            Mockito.when(r3.getBigDecimal("quantity")).thenReturn(new BigDecimal("5"));
            Mockito.when(r3.getBigDecimal("cost_allocation_pct")).thenReturn(BigDecimal.ZERO);
            return List.of(mapper.mapRow(r1, 0), mapper.mapRow(r2, 1), mapper.mapRow(r3, 2));
        });

        Mockito.doAnswer(inv -> {
            RowCallbackHandler rch = inv.getArgument(1);
            UUID lId = inv.getArgument(3);
            ResultSet rs = Mockito.mock(ResultSet.class);
            Mockito.when(rs.getObject("id", UUID.class)).thenReturn(lId);
            Mockito.when(rs.getString("name")).thenReturn(labourLedgerId.equals(lId) ? "Wages Direct" : "Power & Fuel");
            rch.processRow(rs);
            return null;
        }).when(jdbc).query(
            ArgumentMatchers.contains("FROM mc_ledger"),
            ArgumentMatchers.any(RowCallbackHandler.class),
            ArgumentMatchers.eq(companyId),
            ArgumentMatchers.any(UUID.class)
        );

        ValuationService svc = Mockito.spy(new ValuationService(jdbc, seq, rbac, new ObjectMapper()));
        Mockito.doReturn(UUID.randomUUID()).when(svc).findMainLocationGodownId(companyId);
        Mockito.doReturn(Map.of(uomId, new ValuationService.UomConversionMeta(uomId, "SIMPLE", "NOS", 0, null, null, null)))
            .when(svc).loadCompanyUoms(companyId);

        ValuationService.ItemValuationMeta rm1 = new ValuationService.ItemValuationMeta(
            rm1Id, "Copper Coil", null, "Raw", null, uomId, "NOS", null, null, null,
            "STD_COST", new BigDecimal("100.00"), new BigDecimal("50"), new BigDecimal("100.00"), new BigDecimal("5000.00")
        );
        ValuationService.ItemValuationMeta rm2 = new ValuationService.ItemValuationMeta(
            rm2Id, "Iron Core", null, "Raw", null, uomId, "NOS", null, null, null,
            "STD_COST", new BigDecimal("60.00"), new BigDecimal("50"), new BigDecimal("60.00"), new BigDecimal("3000.00")
        );
        ValuationService.ItemValuationMeta scrap = new ValuationService.ItemValuationMeta(
            scrapId, "Copper Scrap", null, "Scrap", null, uomId, "NOS", null, null, null,
            "STD_COST", new BigDecimal("10.00"), new BigDecimal("10"), new BigDecimal("10.00"), new BigDecimal("100.00")
        );
        Mockito.doReturn(rm1).when(svc).loadSingleItemMeta(companyId, rm1Id);
        Mockito.doReturn(rm2).when(svc).loadSingleItemMeta(companyId, rm2Id);
        Mockito.doReturn(scrap).when(svc).loadSingleItemMeta(companyId, scrapId);
        Mockito.doReturn(List.of()).when(svc).loadActiveMovementsForItem(ArgumentMatchers.eq(companyId), ArgumentMatchers.any(), ArgumentMatchers.eq(asOf));

        SupplyChainReportDtos.ManufacturingPreviewResponse preview = svc.previewManufacturing(
            adminPrincipal(companyId),
            companyId,
            new SupplyChainReportDtos.ManufacturingPreviewRequest(bomId, finItemId, "10", null, asOf, null)
        );
        // Raw Materials = 1000 + 600 = 1600.00; Additional Costs = 200 + 150 = 350.00; Scrap = 50.00
        // Net Total Cost = 1600 + 350 - 50 = 1900.00 => 190.00 / unit!
        Assertions.assertThat(preview.componentTotalCost()).isEqualTo("1600.00");
        Assertions.assertThat(preview.additionalCostTotal()).isEqualTo("350.00");
        Assertions.assertThat(preview.scrapDeductionTotal()).isEqualTo("50.00");
        Assertions.assertThat(preview.totalManufacturingCost()).isEqualTo("1900.00");
        Assertions.assertThat(preview.effectiveUnitRate()).isEqualTo("190.00");
        Assertions.assertThat(preview.additionalCostLines()).hasSize(2);
        Assertions.assertThat(preview.additionalCostLines().get(0).ledgerName()).isEqualTo("Wages Direct");
        Assertions.assertThat(preview.additionalCostLines().get(0).amount()).isEqualTo("200.00");
        Assertions.assertThat(preview.additionalCostLines().get(1).ledgerName()).isEqualTo("Power & Fuel");
        Assertions.assertThat(preview.additionalCostLines().get(1).amount()).isEqualTo("150.00");
    }

    @Test
    void stockSummaryComputesCogsGrossProfitPctAndFiltersZeroMovementItems() {
        UUID companyId = UUID.randomUUID();
        UUID itemActiveId = UUID.randomUUID();
        UUID itemZeroId = UUID.randomUUID();
        UUID uomId = UUID.randomUUID();
        LocalDate from = LocalDate.of(2025, 4, 1);
        LocalDate to = LocalDate.of(2025, 5, 31);

        JdbcTemplate jdbc = Mockito.mock(JdbcTemplate.class);
        CompanyMasterSequenceHelper seq = Mockito.mock(CompanyMasterSequenceHelper.class);
        RbacAuthorizationService rbac = Mockito.mock(RbacAuthorizationService.class);
        Mockito.when(seq.readCompanyCurrencyMeta(companyId))
            .thenReturn(new CompanyMasterSequenceHelper.CompanyCurrencyMeta(2, "INR", "SINGLE_STEP"));
        Mockito.when(seq.readBooksBeginningFrom(companyId)).thenReturn(from);

        ValuationService svc = Mockito.spy(new ValuationService(jdbc, seq, rbac, new ObjectMapper()));
        ValuationService.ItemValuationMeta activeItem = itemMeta(itemActiveId, "Laptop", uomId, "FIFO", "AVG_PRICE", null);
        ValuationService.ItemValuationMeta zeroItem = itemMeta(itemZeroId, "Dormant Cable", uomId, "FIFO", "AVG_PRICE", null);

        Mockito.doReturn(Map.of(uomId, new ValuationService.UomConversionMeta(uomId, "SIMPLE", "NOS", 0, null, null, null)))
            .when(svc).loadCompanyUoms(companyId);
        Mockito.doReturn(List.of()).when(svc).loadStockGroups(companyId);
        Mockito.doReturn(List.of(activeItem, zeroItem)).when(svc).loadActiveItems(companyId, null);
        // Purchase 10 @ 100 = 1000.00; Sell 6 @ 150 = 900.00 -> Closing 4 @ 100 = 400.00
        // COGS (Consumption) = 0 + 1000 - 400 = 600.00; Gross Profit = 900 - 600 = 300.00; GP% = 300 / 900 * 100 = 33.33%
        Mockito.doReturn(Map.of(
            itemActiveId, List.of(
                rawMov(itemActiveId, LocalDate.of(2025, 4, 10), "PURCHASE", "INWARD", uomId, "10", "1000.00"),
                rawMov(itemActiveId, LocalDate.of(2025, 5, 10), "SALES", "OUTWARD", uomId, "6", "900.00")
            )
        )).when(svc).loadAllActiveMovementsUpTo(companyId, to, false);

        SupplyChainReportDtos.StockSummaryReportDto report = svc.getStockSummary(
            adminPrincipal(companyId), companyId, from, to, null, null, false, false, true, "ITEM"
        );
        Assertions.assertThat(report.items()).hasSize(1);
        SupplyChainReportDtos.StockSummaryItemDto row = report.items().getFirst();
        Assertions.assertThat(row.consumptionValue()).isEqualTo("600.00");
        Assertions.assertThat(row.grossProfit()).isEqualTo("300.00");
        Assertions.assertThat(row.grossProfitPct()).isEqualTo("33.33");
        Assertions.assertThat(report.totalConsumptionValue()).isEqualTo("600.00");
        Assertions.assertThat(report.totalGrossProfit()).isEqualTo("300.00");
        Assertions.assertThat(report.totalGrossProfitPct()).isEqualTo("33.33");
        Assertions.assertThat(report.showProfit()).isTrue();
        Assertions.assertThat(report.includeZero()).isFalse();
        Assertions.assertThat(report.groupBy()).isEqualTo("ITEM");
    }

    @Test
    void rejectionsOutTrackingReducesMatchingInwardReceiptLayer() {
        UUID uomId = UUID.randomUUID();
        UUID itemId = UUID.randomUUID();
        LocalDate booksFrom = LocalDate.of(2025, 4, 1);
        LocalDate asOf = LocalDate.of(2025, 5, 31);

        ValuationService svc = new ValuationService(
            Mockito.mock(JdbcTemplate.class),
            Mockito.mock(CompanyMasterSequenceHelper.class),
            Mockito.mock(RbacAuthorizationService.class),
            new ObjectMapper()
        );
        Map<UUID, ValuationService.UomConversionMeta> uoms = Map.of(
            uomId, new ValuationService.UomConversionMeta(uomId, "SIMPLE", "NOS", 0, null, null, null)
        );
        ValuationService.ItemValuationMeta meta = itemMeta(itemId, "Valve", uomId, "FIFO", "AVG_PRICE", null);

        // Purchase 10 @ 100 (TRK-A), Receipt Note 10 @ 200 (TRK-B), Rejections Out 4 @ 200 (TRK-B)
        // Must reduce layer TRK-B (200) -> remaining: 10@100 (1000) + 6@200 (1200) = 16 @ 137.50 = 2200.00!
        List<ValuationService.RawMovement> movs = List.of(
            new ValuationService.RawMovement(
                UUID.randomUUID(), UUID.randomUUID(), itemId,
                LocalDate.of(2025, 5, 1), LocalDate.of(2025, 5, 1),
                "Purchase", "PURCHASE", "P-1", null, null, null,
                "INWARD", uomId, new BigDecimal("10"), new BigDecimal("1000.00"),
                "TRK-A", null, null, null
            ),
            new ValuationService.RawMovement(
                UUID.randomUUID(), UUID.randomUUID(), itemId,
                LocalDate.of(2025, 5, 2), LocalDate.of(2025, 5, 2),
                "Receipt Note", "RECEIPT_NOTE", "RN-1", null, null, null,
                "INWARD", uomId, new BigDecimal("10"), new BigDecimal("2000.00"),
                "TRK-B", null, null, null
            ),
            new ValuationService.RawMovement(
                UUID.randomUUID(), UUID.randomUUID(), itemId,
                LocalDate.of(2025, 5, 3), LocalDate.of(2025, 5, 3),
                "Rejections Out", "REJECTIONS_OUT", "RO-1", null, null, null,
                "OUTWARD", uomId, new BigDecimal("4"), new BigDecimal("800.00"),
                "TRK-B", null, null, null
            )
        );
        ValuationService.PointValuation pv = svc.evaluatePointValuation(
            meta, booksFrom, asOf, svc.buildEffectiveMovements(movs, meta, uoms, asOf), "FIFO", 2
        );
        Assertions.assertThat(pv.closingQty()).isEqualByComparingTo("16");
        Assertions.assertThat(pv.closingValue()).isEqualByComparingTo("2200.00");
    }

    // =========================================================================
    // GAP-W4-SRV-005: 12 Costing Methods, 8 Market/NRV Methods & Negative Closing
    // =========================================================================

    @Test
    void allCostingMethodsLowerOfCostOrNrvMarkToMarketAndNegativeClosingCosting() {
        UUID uomId = UUID.randomUUID();
        UUID itemId = UUID.randomUUID();
        LocalDate booksFrom = LocalDate.of(2025, 4, 1);
        LocalDate asOf = LocalDate.of(2025, 5, 31);

        ValuationService svc = new ValuationService(
            Mockito.mock(JdbcTemplate.class),
            Mockito.mock(CompanyMasterSequenceHelper.class),
            Mockito.mock(RbacAuthorizationService.class),
            new ObjectMapper()
        );
        Map<UUID, ValuationService.UomConversionMeta> uoms = Map.of(
            uomId, new ValuationService.UomConversionMeta(uomId, "SIMPLE", "NOS", 0, null, null, null)
        );

        // Aliases normalize cleanly
        Assertions.assertThat(ValuationService.normalizeCostingMethod("FIFO_ANNUAL")).isEqualTo("FIFO");
        Assertions.assertThat(ValuationService.normalizeCostingMethod("LIFO")).isEqualTo("LIFO_ANNUAL");
        Assertions.assertThat(ValuationService.normalizeCostingMethod("STANDARD_COST")).isEqualTo("STD_COST");

        // LOWER_OF_COST_OR_NRV: Cost = 120.00, NRV = 95.00 => values closing 10 units at 950.00 (95.00/unit)
        ValuationService.ItemValuationMeta nrvItem = itemMeta(
            itemId, "Perishable Pack", uomId, "AVG_COST", "LOWER_OF_COST_OR_NRV", new BigDecimal("95.00")
        );
        List<ValuationService.RawMovement> purch = List.of(
            rawMov(itemId, LocalDate.of(2025, 5, 1), "PURCHASE", "INWARD", uomId, "10", "1200.00")
        );
        List<ValuationService.EffectiveMovement> eff = svc.buildEffectiveMovements(purch, nrvItem, uoms, asOf);
        ValuationService.PointValuation nrvVal = svc.evaluatePointValuation(nrvItem, booksFrom, asOf, eff, "AVG_COST", 2);
        Assertions.assertThat(nrvVal.closingRate()).isEqualByComparingTo("95.00");
        Assertions.assertThat(nrvVal.closingValue()).isEqualByComparingTo("950.00");

        // MARK_TO_MARKET override -> 95.00/unit even if cost was lower
        ValuationService.ItemValuationMeta mtmItem = itemMeta(
            itemId, "Bullion", uomId, "AVG_COST", "MARK_TO_MARKET", new BigDecimal("150.00")
        );
        ValuationService.PointValuation mtmVal = svc.evaluatePointValuation(mtmItem, booksFrom, asOf, eff, "MARK_TO_MARKET", 2);
        Assertions.assertThat(mtmVal.closingRate()).isEqualByComparingTo("150.00");
        Assertions.assertThat(mtmVal.closingValue()).isEqualByComparingTo("1500.00");

        // AVG_COST_MONTHLY (TallyPrime Monthly Periodic Weighted Avg):
        // April closing = 10 @ 100 = 1000.00; May opening (10@100=1000) + May inward (10@160=1600) => 2600/20 = 130.00!
        // May closing = 15 @ 130.00 = 1950.00!
        ValuationService.ItemValuationMeta monthlyItem = itemMeta(itemId, "Yarn", uomId, "AVG_COST_MONTHLY", "AVG_PRICE", null);
        List<ValuationService.RawMovement> monthlyRaw = List.of(
            rawMov(itemId, LocalDate.of(2025, 4, 5), "PURCHASE", "INWARD", uomId, "10", "1000.00"),
            rawMov(itemId, LocalDate.of(2025, 5, 2), "SALES", "OUTWARD", uomId, "5", "900.00"),
            rawMov(itemId, LocalDate.of(2025, 5, 10), "PURCHASE", "INWARD", uomId, "10", "1600.00")
        );
        ValuationService.PointValuation monthlyVal = svc.evaluatePointValuation(
            monthlyItem, booksFrom, asOf, svc.buildEffectiveMovements(monthlyRaw, monthlyItem, uoms, asOf),
            "AVG_COST_MONTHLY", 2
        );
        Assertions.assertThat(monthlyVal.closingQty()).isEqualByComparingTo("15");
        Assertions.assertThat(monthlyVal.closingRate()).isEqualByComparingTo("130.00");
        Assertions.assertThat(monthlyVal.closingValue()).isEqualByComparingTo("1950.00");

        // Negative closing stock costing (closingQty = -5, last purchase cost = 100.00 => -500.00, negativeStock = true)
        ValuationService.ItemValuationMeta negItem = itemMeta(itemId, "Fast Mover", uomId, "FIFO", "AVG_PRICE", null);
        List<ValuationService.RawMovement> negMovs = List.of(
            rawMov(itemId, LocalDate.of(2025, 5, 1), "PURCHASE", "INWARD", uomId, "10", "1000.00"),
            rawMov(itemId, LocalDate.of(2025, 5, 5), "SALES", "OUTWARD", uomId, "15", "2250.00")
        );
        ValuationService.PointValuation negVal = svc.evaluatePointValuation(
            negItem, booksFrom, asOf, svc.buildEffectiveMovements(negMovs, negItem, uoms, asOf), "FIFO", 2
        );
        Assertions.assertThat(negVal.closingQty()).isEqualByComparingTo("-5");
        Assertions.assertThat(negVal.closingRate()).isEqualByComparingTo("100.00");
        Assertions.assertThat(negVal.closingValue()).isEqualByComparingTo("-500.00");
        Assertions.assertThat(negVal.negativeStock()).isTrue();
    }

    // =========================================================================
    // GAP-W4-SRV-006 & GAP-W4-SRV-007: Controller Optional stockItemId Movement
    // Analysis, Stock Item Monthly 12-Month Buckets & Batch Ageing Buckets
    // =========================================================================

    @Test
    void controllerAllowsOmittedStockItemIdOnMovementAnalysisAndExposesWave4Endpoints() throws Exception {
        UUID companyId = UUID.randomUUID();
        UUID orderAllocId = UUID.randomUUID();
        UUID itemId = UUID.randomUUID();

        ValuationService valSvc = Mockito.mock(ValuationService.class);
        OrderPrecloseService precloseSvc = Mockito.mock(OrderPrecloseService.class);
        InventoryReportingService repSvc = Mockito.mock(InventoryReportingService.class);
        RbacAuthorizationService rbac = Mockito.mock(RbacAuthorizationService.class);
        Mockito.when(rbac.requireAuthenticatedPrincipal()).thenReturn(adminPrincipal(companyId));

        Mockito.when(valSvc.getMovementAnalysis(
            ArgumentMatchers.any(), ArgumentMatchers.eq(companyId),
            ArgumentMatchers.eq("STOCK_GROUP"), ArgumentMatchers.isNull(),
            ArgumentMatchers.isNull(), ArgumentMatchers.isNull(),
            ArgumentMatchers.isNull(), ArgumentMatchers.isNull()
        )).thenReturn(new SupplyChainReportDtos.MovementAnalysisReportDto(
            null, "ALL (STOCK_GROUP)", "", LocalDate.of(2025, 4, 1), null,
            "10", "1000.00", "5", "800.00", List.of(), "STOCK_GROUP", "100.00", "160.00", List.of()
        ));

        Mockito.when(precloseSvc.precloseOrder(
            ArgumentMatchers.any(), ArgumentMatchers.eq(companyId), ArgumentMatchers.eq(orderAllocId),
            ArgumentMatchers.eq("\"v2\""), ArgumentMatchers.any()
        )).thenReturn(new SupplyChainReportDtos.OpenOrderLineDto(
            UUID.randomUUID(), orderAllocId, "SO-1", LocalDate.of(2025, 5, 1), LocalDate.of(2025, 5, 31),
            "SALES_ORDER", null, "Buyer", itemId, "Widget", UUID.randomUUID(), "NOS",
            "10", "4", "4", "0", "0", null, "PRECLOSED", "100.00", "0",
            "6", "Cancelled", LocalDate.of(2025, 5, 15), null, null, "0", "0", 0L, "0.00", 3L
        ));

        MockMvc mvc = MockMvcBuilders.standaloneSetup(
            new InventorySupplyChainController(valSvc, precloseSvc, repSvc, rbac)
        ).build();

        // Movement analysis WITHOUT stockItemId MUST return HTTP 200 (never 400!)
        mvc.perform(MockMvcRequestBuilders.get(
                "/api/v1/companies/{companyId}/reports/movement-analysis", companyId
            ).param("groupBy", "STOCK_GROUP"))
            .andExpect(MockMvcResultMatchers.status().isOk())
            .andExpect(MockMvcResultMatchers.jsonPath("$.groupBy").value("STOCK_GROUP"));

        // Order pre-close returns HTTP 200 + ETag header
        mvc.perform(MockMvcRequestBuilders.post(
                "/api/v1/companies/{companyId}/orders/{orderAllocationId}/preclose", companyId, orderAllocId
            )
            .header("If-Match", "\"v2\"")
            .contentType("application/json")
            .content("{\"precloseQty\":\"6\",\"reason\":\"Cancelled\"}"))
            .andExpect(MockMvcResultMatchers.status().isOk())
            .andExpect(MockMvcResultMatchers.header().string("ETag", "\"v3\""))
            .andExpect(MockMvcResultMatchers.jsonPath("$.status").value("PRECLOSED"));
    }

    @Test
    void stockItemMonthlyReturns12IndianFyBucketsAndBatchAgeingClassifiesExpiryStatuses() {
        UUID companyId = UUID.randomUUID();
        UUID itemId = UUID.randomUUID();
        UUID uomId = UUID.randomUUID();
        LocalDate fyStart = LocalDate.of(2025, 4, 1);
        LocalDate fyEnd = LocalDate.of(2026, 3, 31);

        JdbcTemplate jdbc = Mockito.mock(JdbcTemplate.class);
        CompanyMasterSequenceHelper seq = Mockito.mock(CompanyMasterSequenceHelper.class);
        RbacAuthorizationService rbac = Mockito.mock(RbacAuthorizationService.class);
        Mockito.when(seq.readCompanyCurrencyMeta(companyId))
            .thenReturn(new CompanyMasterSequenceHelper.CompanyCurrencyMeta(2, "INR", "SINGLE_STEP"));
        Mockito.when(seq.readBooksBeginningFrom(companyId)).thenReturn(fyStart);

        ValuationService valSvc = Mockito.spy(new ValuationService(jdbc, seq, rbac, new ObjectMapper()));
        ValuationService.ItemValuationMeta meta = itemMeta(itemId, "Motor", uomId, "FIFO", "AVG_PRICE", null);
        Mockito.doReturn(meta).when(valSvc).loadSingleItemMeta(companyId, itemId);
        Mockito.doReturn(Map.of(uomId, new ValuationService.UomConversionMeta(uomId, "SIMPLE", "NOS", 0, null, null, null)))
            .when(valSvc).loadCompanyUoms(companyId);
        Mockito.doReturn(List.of(
            rawMov(itemId, LocalDate.of(2025, 4, 10), "PURCHASE", "INWARD", uomId, "10", "1000.00"),
            rawMov(itemId, LocalDate.of(2025, 6, 15), "SALES", "OUTWARD", uomId, "4", "700.00")
        )).when(valSvc).loadActiveMovementsForItem(companyId, itemId, fyEnd, false);

        InventoryReportingService repSvc = new InventoryReportingService(jdbc, seq, rbac, valSvc);
        SupplyChainReportDtos.StockItemMonthlyReportDto monthly = repSvc.getStockItemMonthly(
            adminPrincipal(companyId), companyId, itemId, fyStart, fyEnd, null, null, false
        );
        Assertions.assertThat(monthly.months()).hasSize(12);
        Assertions.assertThat(monthly.months().getFirst().yearMonth()).isEqualTo("2025-04");
        Assertions.assertThat(monthly.months().getFirst().inwardQty()).isEqualTo("10");
        Assertions.assertThat(monthly.months().getFirst().closingQty()).isEqualTo("10");
        Assertions.assertThat(monthly.months().get(2).yearMonth()).isEqualTo("2025-06");
        Assertions.assertThat(monthly.months().get(2).outwardQty()).isEqualTo("4");
        Assertions.assertThat(monthly.months().get(2).closingQty()).isEqualTo("6");
        Assertions.assertThat(monthly.closingQty()).isEqualTo("6");
        Assertions.assertThat(monthly.closingValue()).isEqualTo("600.00");

        // Batch Ageing classification: EXPIRED (-5d), EXPIRING_SOON (+15d <= 30d), FRESH (+90d), NO_EXPIRY (null)
        UUID bExp = UUID.randomUUID();
        UUID bSoon = UUID.randomUUID();
        UUID bFresh = UUID.randomUUID();
        UUID bNone = UUID.randomUUID();
        UUID gId = UUID.randomUUID();
        LocalDate asOf = LocalDate.of(2025, 6, 1);

        Mockito.doReturn(List.of(meta)).when(valSvc).loadActiveItems(companyId, null);
        Mockito.doReturn(Map.of()).when(valSvc).loadAllActiveMovementsUpTo(companyId, asOf, false);
        Mockito.doReturn(Map.of(
            bExp, new BigDecimal("5"),
            bSoon, new BigDecimal("8"),
            bFresh, new BigDecimal("10"),
            bNone, new BigDecimal("4")
        )).when(valSvc).computeBatchClosingQuantitiesAsOf(
            ArgumentMatchers.eq(companyId), ArgumentMatchers.isNull(), ArgumentMatchers.eq(asOf),
            ArgumentMatchers.anyMap(), ArgumentMatchers.anyMap()
        );
        Mockito.doAnswer(inv -> {
            RowCallbackHandler rch = inv.getArgument(1);
            emitBatchRow(rch, bExp, itemId, gId, "Main", "B-EXP", LocalDate.of(2025, 1, 1), LocalDate.of(2025, 5, 27));
            emitBatchRow(rch, bSoon, itemId, gId, "Main", "B-SOON", LocalDate.of(2025, 1, 1), LocalDate.of(2025, 6, 16));
            emitBatchRow(rch, bFresh, itemId, gId, "Main", "B-FRESH", LocalDate.of(2025, 1, 1), LocalDate.of(2025, 8, 30));
            emitBatchRow(rch, bNone, itemId, gId, "Main", "B-NONE", null, null);
            return null;
        }).when(jdbc).query(
            ArgumentMatchers.contains("FROM mc_stock_batch b"),
            ArgumentMatchers.any(RowCallbackHandler.class),
            ArgumentMatchers.any(Object[].class)
        );

        SupplyChainReportDtos.BatchAgeingReportDto ageing = valSvc.getBatchAgeing(
            adminPrincipal(companyId), companyId, null, asOf, 30
        );
        Assertions.assertThat(ageing.expiryThresholdDays()).isEqualTo(30);
        Assertions.assertThat(ageing.expiredCount()).isEqualTo(1L);
        Assertions.assertThat(ageing.expiringSoonCount()).isEqualTo(1L);
        Assertions.assertThat(ageing.freshCount()).isEqualTo(1L);
        Assertions.assertThat(ageing.noExpiryCount()).isEqualTo(1L);
    }

    // =========================================================================
    // GAP-W4-SRV-008: 360-Degree Stock Query (ATP, Pending Orders, Alternatives)
    // =========================================================================

    @Test
    void stockQueryComputesAtpPendingOrdersAndSameCategoryAlternatives() {
        UUID companyId = UUID.randomUUID();
        UUID itemId = UUID.randomUUID();
        UUID altItemId = UUID.randomUUID();
        UUID catId = UUID.randomUUID();
        UUID gId = UUID.randomUUID();

        RbacAuthorizationService rbac = Mockito.mock(RbacAuthorizationService.class);
        FinancialStatementService finSvc = Mockito.mock(FinancialStatementService.class);
        ValuationService valSvc = Mockito.mock(ValuationService.class);
        JdbcTemplate jdbc = Mockito.mock(JdbcTemplate.class);
        PlatformTransactionManager txMgr = Mockito.mock(PlatformTransactionManager.class);
        Mockito.when(txMgr.getTransaction(ArgumentMatchers.any())).thenReturn(Mockito.mock(TransactionStatus.class));

        // Company meta
        Mockito.when(jdbc.query(
            ArgumentMatchers.contains("FROM mc_company"),
            ArgumentMatchers.<RowMapper<Object>>any(),
            ArgumentMatchers.eq(companyId)
        )).thenAnswer(inv -> {
            RowMapper<?> mapper = inv.getArgument(1);
            ResultSet rs = Mockito.mock(ResultSet.class);
            Mockito.when(rs.getString("base_currency_code")).thenReturn("INR");
            Mockito.when(rs.getInt("currency_scale")).thenReturn(2);
            Mockito.when(rs.getObject("financial_year_from", LocalDate.class)).thenReturn(LocalDate.of(2025, 4, 1));
            Mockito.when(rs.getObject("books_beginning_from", LocalDate.class)).thenReturn(LocalDate.of(2025, 4, 1));
            return List.of(mapper.mapRow(rs, 0));
        });

        // Stock item header
        Mockito.when(jdbc.query(
            ArgumentMatchers.contains("FROM mc_stock_item si"),
            ArgumentMatchers.<RowMapper<Object>>any(),
            ArgumentMatchers.eq(companyId),
            ArgumentMatchers.eq(itemId)
        )).thenAnswer(inv -> {
            RowMapper<?> mapper = inv.getArgument(1);
            ResultSet rs = Mockito.mock(ResultSet.class);
            Mockito.when(rs.getObject("id", UUID.class)).thenReturn(itemId);
            Mockito.when(rs.getString("name")).thenReturn("Samsung 55 OLED");
            Mockito.when(rs.getString("alias_code")).thenReturn("SAM-55");
            Mockito.when(rs.getString("part_no")).thenReturn("P-55");
            Mockito.when(rs.getObject("stock_group_id", UUID.class)).thenReturn(UUID.randomUUID());
            Mockito.when(rs.getString("stock_group_name")).thenReturn("Televisions");
            Mockito.when(rs.getObject("stock_category_id", UUID.class)).thenReturn(catId);
            Mockito.when(rs.getString("stock_category_name")).thenReturn("55 Inch");
            Mockito.when(rs.getString("uom_symbol")).thenReturn("NOS");
            Mockito.when(rs.getString("costing_method")).thenReturn("FIFO");
            Mockito.when(rs.getString("market_valuation_method")).thenReturn("LOWER_OF_COST_OR_NRV");
            Mockito.when(rs.getBigDecimal("nrv_unit_price")).thenReturn(new BigDecimal("48000.00"));
            Mockito.when(rs.getString("hsn_sac_code")).thenReturn("85287200");
            Mockito.when(rs.getBigDecimal("gst_rate_pct")).thenReturn(new BigDecimal("28"));
            Mockito.when(rs.getBigDecimal("standard_cost")).thenReturn(new BigDecimal("45000.00"));
            Mockito.when(rs.getBigDecimal("standard_selling_price")).thenReturn(new BigDecimal("55000.00"));
            Mockito.when(rs.getBigDecimal("opening_qty")).thenReturn(BigDecimal.ZERO);
            Mockito.when(rs.getBigDecimal("opening_rate")).thenReturn(BigDecimal.ZERO);
            Mockito.when(rs.getBigDecimal("opening_value")).thenReturn(BigDecimal.ZERO);
            return List.of(mapper.mapRow(rs, 0));
        });

        // Same-category alternative item
        Mockito.when(jdbc.query(
            ArgumentMatchers.contains("si.stock_category_id = ?"),
            ArgumentMatchers.<RowMapper<Object>>any(),
            ArgumentMatchers.eq(companyId),
            ArgumentMatchers.eq(catId),
            ArgumentMatchers.eq(itemId)
        )).thenAnswer(inv -> {
            RowMapper<?> mapper = inv.getArgument(1);
            ResultSet rs = Mockito.mock(ResultSet.class);
            Mockito.when(rs.getObject("id", UUID.class)).thenReturn(altItemId);
            Mockito.when(rs.getString("name")).thenReturn("LG 55 OLED");
            Mockito.when(rs.getString("alias_code")).thenReturn("LG-55");
            Mockito.when(rs.getString("part_no")).thenReturn("L-55");
            Mockito.when(rs.getString("uom_symbol")).thenReturn("NOS");
            Mockito.when(rs.getBigDecimal("standard_selling_price")).thenReturn(new BigDecimal("54000.00"));
            return List.of(mapper.mapRow(rs, 0));
        });

        // Last purchase / sale return empty cleanly
        Mockito.when(jdbc.query(
            ArgumentMatchers.contains("FROM mc_inventory_allocation ia"),
            ArgumentMatchers.<RowMapper<Object>>any(),
            ArgumentMatchers.<Object[]>any()
        )).thenReturn(List.of());

        SupplyChainReportDtos.StockSummaryItemDto mainSum = new SupplyChainReportDtos.StockSummaryItemDto(
            itemId, "Samsung 55 OLED", null, "Televisions", "85287200", "NOS", "FIFO",
            "0", "0.00", "0.00", "20", "900000.00", "0", "0.00", "20", "45000.00", "900000.00"
        );
        SupplyChainReportDtos.StockSummaryItemDto altSum = new SupplyChainReportDtos.StockSummaryItemDto(
            altItemId, "LG 55 OLED", null, "Televisions", "85287200", "NOS", "FIFO",
            "0", "0.00", "0.00", "7", "308000.00", "0", "0.00", "7", "44000.00", "308000.00"
        );
        Mockito.when(valSvc.getStockSummary(
            ArgumentMatchers.any(), ArgumentMatchers.eq(companyId), ArgumentMatchers.any(),
            ArgumentMatchers.any(), ArgumentMatchers.isNull(), ArgumentMatchers.isNull()
        )).thenReturn(new SupplyChainReportDtos.StockSummaryReportDto(
            LocalDate.of(2025, 4, 1), LocalDate.of(2026, 3, 31), null, List.of(),
            List.of(mainSum, altSum), "0.00", "1208000.00", "0.00", "27", "1208000.00"
        ));
        Mockito.when(valSvc.getBatchAgeing(
            ArgumentMatchers.any(), ArgumentMatchers.eq(companyId), ArgumentMatchers.eq(itemId), ArgumentMatchers.any()
        )).thenReturn(new SupplyChainReportDtos.BatchAgeingReportDto(
            LocalDate.of(2026, 3, 31),
            List.of(new SupplyChainReportDtos.BatchAgeingRowDto(
                UUID.randomUUID(), itemId, "Samsung 55 OLED", gId, "Showroom", "B-1",
                LocalDate.of(2025, 4, 1), LocalDate.of(2027, 4, 1), 365L, false, "20", "900000.00", "FRESH"
            ))
        ));
        Mockito.when(valSvc.getMovementAnalysis(
            ArgumentMatchers.any(), ArgumentMatchers.eq(companyId), ArgumentMatchers.eq(itemId),
            ArgumentMatchers.any(), ArgumentMatchers.any()
        )).thenReturn(new SupplyChainReportDtos.MovementAnalysisReportDto(
            itemId, "Samsung 55 OLED", "NOS", LocalDate.of(2025, 4, 1), LocalDate.of(2026, 3, 31),
            "20", "900000.00", "0", "0.00", List.of()
        ));
        // Pending SO = 6, Pending PO = 10 => ATP = 20 + 10 - 6 = 24!
        Mockito.when(valSvc.listOpenOrders(
            ArgumentMatchers.any(), ArgumentMatchers.eq(companyId), ArgumentMatchers.eq("SALES_ORDER"),
            ArgumentMatchers.isNull(), ArgumentMatchers.eq("OPEN"), ArgumentMatchers.isNull(),
            ArgumentMatchers.eq(itemId), ArgumentMatchers.any()
        )).thenReturn(List.of(new SupplyChainReportDtos.OpenOrderLineDto(
            UUID.randomUUID(), UUID.randomUUID(), "SO-10", LocalDate.of(2025, 5, 1), LocalDate.of(2025, 5, 20),
            "SALES_ORDER", null, "Buyer A", itemId, "Samsung 55 OLED", UUID.randomUUID(), "NOS",
            "6", "0", "0", "0", "6", null, "OPEN", "55000.00", "0",
            "0", null, null, null, null, "6", "6", 0L, "330000.00", 1L
        )));
        Mockito.when(valSvc.listOpenOrders(
            ArgumentMatchers.any(), ArgumentMatchers.eq(companyId), ArgumentMatchers.eq("PURCHASE_ORDER"),
            ArgumentMatchers.isNull(), ArgumentMatchers.eq("OPEN"), ArgumentMatchers.isNull(),
            ArgumentMatchers.eq(itemId), ArgumentMatchers.any()
        )).thenReturn(List.of(new SupplyChainReportDtos.OpenOrderLineDto(
            UUID.randomUUID(), UUID.randomUUID(), "PO-20", LocalDate.of(2025, 5, 2), LocalDate.of(2025, 5, 25),
            "PURCHASE_ORDER", null, "Vendor B", itemId, "Samsung 55 OLED", UUID.randomUUID(), "NOS",
            "10", "0", "0", "0", "10", null, "OPEN", "45000.00", "0",
            "0", null, null, null, null, "10", "10", 0L, "450000.00", 1L
        )));

        TallyLevel3ReportingService reportSvc = new TallyLevel3ReportingService(rbac, finSvc, valSvc, jdbc, txMgr);
        ReportingDtos.StockQueryReportDto sq = reportSvc.getStockQuery(
            adminPrincipal(companyId), companyId, itemId, LocalDate.of(2025, 4, 1), LocalDate.of(2026, 3, 31)
        );
        Assertions.assertThat(sq.marketValuationMethod()).isEqualTo("LOWER_OF_COST_OR_NRV");
        Assertions.assertThat(sq.nrvUnitPrice()).isEqualTo("48000.00");
        Assertions.assertThat(sq.pendingSalesOrderQty()).isEqualTo("6");
        Assertions.assertThat(sq.pendingPurchaseOrderQty()).isEqualTo("10");
        Assertions.assertThat(sq.availableToPromiseQty()).isEqualTo("24");
        Assertions.assertThat(sq.pendingSalesOrders()).hasSize(1);
        Assertions.assertThat(sq.pendingPurchaseOrders()).hasSize(1);
        Assertions.assertThat(sq.sameCategoryAlternatives()).hasSize(1);
        Assertions.assertThat(sq.sameCategoryAlternatives().getFirst().stockItemName()).isEqualTo("LG 55 OLED");
        Assertions.assertThat(sq.sameCategoryAlternatives().getFirst().closingQty()).isEqualTo("7");
        Assertions.assertThat(sq.godownBreakup()).hasSize(1);
        Assertions.assertThat(sq.batchBreakup()).hasSize(1);
    }

    // =========================================================================
    // GAP-W4-SRV-009: OpenAPI YAML Integrity & Wave 4 Keyboard Allowlist
    // =========================================================================

    @Test
    @SuppressWarnings("unchecked")
    void openApiSpecDefinesAllWave4PathsTypedStockQueryAndKeyboardAllowlistMatchesWave4() throws Exception {
        Map<String, Object> doc;
        try (InputStream is = getClass().getClassLoader().getResourceAsStream("openapi/moneycraft-v1.yaml")) {
            Assertions.assertThat(is).isNotNull();
            doc = new Yaml().load(is);
        }
        Map<String, Object> paths = (Map<String, Object>) doc.get("paths");
        Assertions.assertThat(paths).containsKeys(
            "/companies/{companyId}/orders/{orderAllocationId}/preclose",
            "/companies/{companyId}/vouchers/physical-stock-preview",
            "/companies/{companyId}/reports/bills-pending",
            "/companies/{companyId}/reports/stock-item-monthly",
            "/companies/{companyId}/reports/inventory-registers",
            "/companies/{companyId}/reports/stock-category-summary",
            "/companies/{companyId}/reports/bom-cost-estimation",
            "/companies/{companyId}/reports/movement-analysis",
            "/companies/{companyId}/reports/stock-query"
        );

        // movement-analysis stockItemId must NOT be required
        Map<String, Object> mvGet = (Map<String, Object>) ((Map<String, Object>) paths.get(
            "/companies/{companyId}/reports/movement-analysis"
        )).get("get");
        List<Map<String, Object>> mvParams = (List<Map<String, Object>>) mvGet.get("parameters");
        Map<String, Object> itemParam = mvParams.stream()
            .filter(p -> "stockItemId".equals(p.get("name")))
            .findFirst()
            .orElseThrow();
        Assertions.assertThat(itemParam.get("required")).isEqualTo(Boolean.FALSE);

        // stock-query must use typed StockQueryReportDto (NOT raw type: object)
        Map<String, Object> sqGet = (Map<String, Object>) ((Map<String, Object>) paths.get(
            "/companies/{companyId}/reports/stock-query"
        )).get("get");
        Map<String, Object> sqResponses = (Map<String, Object>) sqGet.get("responses");
        Map<String, Object> sq200 = (Map<String, Object>) sqResponses.get("200");
        Map<String, Object> sqJson = (Map<String, Object>) ((Map<String, Object>) sq200.get("content")).get("application/json");
        Map<String, Object> sqSchema = (Map<String, Object>) sqJson.get("schema");
        Assertions.assertThat(sqSchema.get("$ref")).isEqualTo("#/components/schemas/StockQueryReportDto");

        Map<String, Object> schemas = (Map<String, Object>) ((Map<String, Object>) doc.get("components")).get("schemas");
        Assertions.assertThat(schemas).containsKeys(
            "PrecloseOrderRequest",
            "PhysicalStockPreviewRequest",
            "PhysicalStockPreviewResponse",
            "BillsPendingReportDto",
            "StockItemMonthlyReportDto",
            "InventoryRegisterReportDto",
            "StockCategorySummaryReportDto",
            "BomCostEstimationReportDto",
            "StockQueryReportDto"
        );

        // Wave 4 keyboard allowlist in UiPreferencesService validated via real closed-registry parser
        ObjectMapper om = new ObjectMapper();
        UiPreferencesDtos.KeyboardPreferenceV1Dto parsed = UiPreferencesService.validateClosedKeyboardNode(
            om.readTree("""
                {
                  "version": 1,
                  "mode": "MODIFIER",
                  "locale": "en-GB",
                  "profileId": "mc-en-gb-qualified-mod-v1",
                  "overrides": [
                    { "contextId": "voucher.openOrderPicker", "commandId": "voucher.linkOpenOrder", "chordId": "Alt+Shift+O" },
                    { "contextId": "voucher.godownBatchAllocation", "commandId": "inventory.stockQuery", "chordId": "Alt+Shift+S" },
                    { "contextId": "report.basisOfValues", "commandId": "report.showProfit", "chordId": "Alt+Shift+F7" },
                    { "contextId": "report.basisOfValues", "commandId": "report.monthlySummary", "chordId": "Alt+Shift+F6" },
                    { "contextId": "report.basisOfValues", "commandId": "report.itemWise", "chordId": "Alt+Shift+F5" },
                    { "contextId": "report.basisOfValues", "commandId": "report.switchGroup", "chordId": "Alt+Shift+F4" },
                    { "contextId": "order.preclose", "commandId": "order.preclose", "chordId": "Alt+Shift+C" },
                    { "contextId": "order.precloseConfirm", "commandId": "order.precloseConfirm", "chordId": "Alt+Shift+Y" },
                    { "contextId": "voucher.godownBatchAllocation", "commandId": "inventory.physicalStockPreview", "chordId": "Alt+Shift+P" },
                    { "contextId": "voucher.godownBatchAllocation", "commandId": "inventory.bomPreview", "chordId": "Alt+Shift+B" }
                  ]
                }
                """)
        );
        Assertions.assertThat(parsed.overrides()).hasSize(10);
    }

    // =========================================================================
    // DEFECT-W4-001 (P0): listOpenOrders 5 Canonical OpenAPI statusFilter Values
    // + Legacy Aliases + Live StockQuery -> listOpenOrders("OPEN") Integration
    // =========================================================================

    @Test
    void listOpenOrdersSupportsAllFiveCanonicalStatusFiltersLegacyAliasesAndStockQueryIntegration() {
        // 1. Normalization of all 5 canonical OpenAPI values + legacy aliases + invalid guard
        Assertions.assertThat(ValuationService.normalizeOrderStatusFilter(null)).isEqualTo("OPEN");
        Assertions.assertThat(ValuationService.normalizeOrderStatusFilter("")).isEqualTo("OPEN");
        Assertions.assertThat(ValuationService.normalizeOrderStatusFilter("OPEN")).isEqualTo("OPEN");
        Assertions.assertThat(ValuationService.normalizeOrderStatusFilter("OPEN_ONLY")).isEqualTo("OPEN");
        Assertions.assertThat(ValuationService.normalizeOrderStatusFilter("ALL")).isEqualTo("ALL");
        Assertions.assertThat(ValuationService.normalizeOrderStatusFilter("OVERDUE")).isEqualTo("OVERDUE");
        Assertions.assertThat(ValuationService.normalizeOrderStatusFilter("PRECLOSED")).isEqualTo("PRECLOSED");
        Assertions.assertThat(ValuationService.normalizeOrderStatusFilter("PRECLOSED_ONLY")).isEqualTo("PRECLOSED");
        Assertions.assertThat(ValuationService.normalizeOrderStatusFilter("FULFILLED")).isEqualTo("FULFILLED");
        Assertions.assertThatThrownBy(() -> ValuationService.normalizeOrderStatusFilter("BOGUS"))
            .isInstanceOf(MoneyCraftException.class)
            .satisfies(ex -> Assertions.assertThat(((MoneyCraftException) ex).code())
                .isEqualTo("MC-INV-INVALID-ORDER-STATUS-FILTER"));

        UUID companyId = UUID.randomUUID();
        UUID itemId = UUID.randomUUID();
        UUID uomId = UUID.randomUUID();
        LocalDate asOf = LocalDate.of(2025, 6, 15);
        MoneyCraftPrincipal actor = adminPrincipal(companyId);

        JdbcTemplate jdbc = Mockito.mock(JdbcTemplate.class);
        CompanyMasterSequenceHelper seq = Mockito.mock(CompanyMasterSequenceHelper.class);
        RbacAuthorizationService rbac = Mockito.mock(RbacAuthorizationService.class);
        Mockito.when(seq.readCompanyCurrencyMeta(companyId))
            .thenReturn(new CompanyMasterSequenceHelper.CompanyCurrencyMeta(2, "INR", "SINGLE_STEP"));

        List<String> capturedSqls = new ArrayList<>();
        Mockito.when(jdbc.query(
            ArgumentMatchers.contains("FROM mc_order_line_fulfillment olf"),
            ArgumentMatchers.<RowMapper<Object>>any(),
            ArgumentMatchers.any(Object[].class)
        )).thenAnswer(inv -> {
            String sql = inv.getArgument(0);
            capturedSqls.add(sql);
            RowMapper<?> mapper = inv.getArgument(1);
            List<Object> mapped = new ArrayList<>();
            // Emit 4 representative order rows: overdue open, future open, preclosed, fulfilled
            if (sql.contains("olf.status = 'FULFILLED'")) {
                mapped.add(mapper.mapRow(mockOrderRow(
                    "SO-FUL", LocalDate.of(2025, 5, 1), LocalDate.of(2025, 5, 10),
                    itemId, uomId, "10", "10", "10", "0", "0", "FULFILLED"
                ), 0));
            } else if (sql.contains("olf.status = 'PRECLOSED'")) {
                mapped.add(mapper.mapRow(mockOrderRow(
                    "SO-PRE", LocalDate.of(2025, 5, 1), LocalDate.of(2025, 5, 10),
                    itemId, uomId, "10", "4", "4", "0", "6", "PRECLOSED"
                ), 0));
            } else if (sql.contains("olf.due_on_date < ?")) {
                mapped.add(mapper.mapRow(mockOrderRow(
                    "SO-OVR", LocalDate.of(2025, 5, 1), LocalDate.of(2025, 5, 20),
                    itemId, uomId, "10", "2", "0", "0", "0", "PARTIAL"
                ), 0));
                // Even if DB returned a non-overdue row, post-filter must exclude it
                mapped.add(mapper.mapRow(mockOrderRow(
                    "SO-FUT", LocalDate.of(2025, 5, 1), LocalDate.of(2025, 7, 1),
                    itemId, uomId, "10", "0", "0", "0", "0", "OPEN"
                ), 1));
            } else {
                mapped.add(mapper.mapRow(mockOrderRow(
                    "SO-OPEN", LocalDate.of(2025, 5, 1), LocalDate.of(2025, 7, 1),
                    itemId, uomId, "10", "0", "0", "0", "0", "OPEN"
                ), 0));
            }
            return mapped;
        });

        ValuationService realVal = new ValuationService(jdbc, seq, rbac, new ObjectMapper());

        // OPEN & OPEN_ONLY both succeed and return open line
        List<SupplyChainReportDtos.OpenOrderLineDto> openRes = realVal.listOpenOrders(
            actor, companyId, "SALES_ORDER", null, "OPEN", null, itemId, asOf
        );
        Assertions.assertThat(openRes).hasSize(1);
        Assertions.assertThat(openRes.getFirst().orderNo()).isEqualTo("SO-OPEN");
        Assertions.assertThat(capturedSqls.getLast()).contains("olf.status IN ('OPEN', 'PARTIAL')");

        List<SupplyChainReportDtos.OpenOrderLineDto> openAlias = realVal.listOpenOrders(
            actor, companyId, "SALES_ORDER", null, "OPEN_ONLY", null, itemId, asOf
        );
        Assertions.assertThat(openAlias).hasSize(1);

        // OVERDUE filters strictly overdueDays > 0 and excludes future-due rows
        List<SupplyChainReportDtos.OpenOrderLineDto> overdueRes = realVal.listOpenOrders(
            actor, companyId, "SALES_ORDER", null, "OVERDUE", null, itemId, asOf
        );
        Assertions.assertThat(overdueRes).hasSize(1);
        Assertions.assertThat(overdueRes.getFirst().orderNo()).isEqualTo("SO-OVR");
        Assertions.assertThat(overdueRes.getFirst().overdueDays()).isEqualTo(26L);
        Assertions.assertThat(capturedSqls.getLast()).contains("olf.due_on_date < ?");

        // PRECLOSED & PRECLOSED_ONLY succeed and skip standalone tracking notes
        List<SupplyChainReportDtos.OpenOrderLineDto> preRes = realVal.listOpenOrders(
            actor, companyId, "SALES_ORDER", null, "PRECLOSED", null, itemId, asOf
        );
        Assertions.assertThat(preRes).hasSize(1);
        Assertions.assertThat(preRes.getFirst().status()).isEqualTo("PRECLOSED");
        Assertions.assertThat(preRes.getFirst().preclosedQty()).isEqualTo("6");

        List<SupplyChainReportDtos.OpenOrderLineDto> preAlias = realVal.listOpenOrders(
            actor, companyId, "SALES_ORDER", null, "PRECLOSED_ONLY", null, itemId, asOf
        );
        Assertions.assertThat(preAlias).hasSize(1);

        // FULFILLED succeeds and skips standalone tracking notes
        List<SupplyChainReportDtos.OpenOrderLineDto> fulRes = realVal.listOpenOrders(
            actor, companyId, "SALES_ORDER", null, "FULFILLED", null, itemId, asOf
        );
        Assertions.assertThat(fulRes).hasSize(1);
        Assertions.assertThat(fulRes.getFirst().status()).isEqualTo("FULFILLED");
        Assertions.assertThat(fulRes.getFirst().pendingQty()).isEqualTo("0");

        // ALL succeeds without status clause
        List<SupplyChainReportDtos.OpenOrderLineDto> allRes = realVal.listOpenOrders(
            actor, companyId, "SALES_ORDER", null, "ALL", null, itemId, asOf
        );
        Assertions.assertThat(allRes).hasSize(1);
        Assertions.assertThat(capturedSqls.getLast()).doesNotContain("olf.status IN");

        // 2. Live integration proof: TallyLevel3ReportingService.getStockQuery invoking REAL ValuationService.listOpenOrders("OPEN")
        ValuationService spiedRealVal = Mockito.spy(realVal);
        Mockito.doReturn(new SupplyChainReportDtos.StockSummaryReportDto(
            LocalDate.of(2025, 4, 1), asOf, null, List.of(),
            List.of(new SupplyChainReportDtos.StockSummaryItemDto(
                itemId, "Widget", null, "Primary", "72071100", "NOS", "FIFO",
                "0", "0.00", "0.00", "25", "2500.00", "0", "0.00", "25", "100.00", "2500.00"
            )),
            "0.00", "2500.00", "0.00", "25", "2500.00"
        )).when(spiedRealVal).getStockSummary(
            ArgumentMatchers.any(), ArgumentMatchers.eq(companyId), ArgumentMatchers.any(),
            ArgumentMatchers.any(), ArgumentMatchers.isNull(), ArgumentMatchers.isNull()
        );
        Mockito.doReturn(new SupplyChainReportDtos.BatchAgeingReportDto(asOf, List.of()))
            .when(spiedRealVal).getBatchAgeing(
                ArgumentMatchers.any(), ArgumentMatchers.eq(companyId), ArgumentMatchers.eq(itemId), ArgumentMatchers.any()
            );
        Mockito.doReturn(new SupplyChainReportDtos.GodownSummaryReportDto(asOf, List.of(), "0.00"))
            .when(spiedRealVal).getGodownSummary(
                ArgumentMatchers.any(), ArgumentMatchers.eq(companyId), ArgumentMatchers.isNull(), ArgumentMatchers.any()
            );
        Mockito.doReturn(new SupplyChainReportDtos.MovementAnalysisReportDto(
            itemId, "Widget", "NOS", LocalDate.of(2025, 4, 1), asOf, "25", "2500.00", "0", "0.00", List.of()
        )).when(spiedRealVal).getMovementAnalysis(
            ArgumentMatchers.any(), ArgumentMatchers.eq(companyId), ArgumentMatchers.eq(itemId),
            ArgumentMatchers.any(), ArgumentMatchers.any()
        );

        JdbcTemplate repJdbc = Mockito.mock(JdbcTemplate.class);
        PlatformTransactionManager txMgr = Mockito.mock(PlatformTransactionManager.class);
        Mockito.when(txMgr.getTransaction(ArgumentMatchers.any())).thenReturn(Mockito.mock(TransactionStatus.class));
        Mockito.when(repJdbc.query(
            ArgumentMatchers.contains("FROM mc_company"),
            ArgumentMatchers.<RowMapper<Object>>any(),
            ArgumentMatchers.eq(companyId)
        )).thenAnswer(inv -> {
            RowMapper<?> mapper = inv.getArgument(1);
            ResultSet rs = Mockito.mock(ResultSet.class);
            Mockito.when(rs.getString("base_currency_code")).thenReturn("INR");
            Mockito.when(rs.getInt("currency_scale")).thenReturn(2);
            Mockito.when(rs.getObject("financial_year_from", LocalDate.class)).thenReturn(LocalDate.of(2025, 4, 1));
            Mockito.when(rs.getObject("books_beginning_from", LocalDate.class)).thenReturn(LocalDate.of(2025, 4, 1));
            return List.of(mapper.mapRow(rs, 0));
        });
        Mockito.when(repJdbc.query(
            ArgumentMatchers.contains("FROM mc_stock_item si"),
            ArgumentMatchers.<RowMapper<Object>>any(),
            ArgumentMatchers.eq(companyId),
            ArgumentMatchers.eq(itemId)
        )).thenAnswer(inv -> {
            RowMapper<?> mapper = inv.getArgument(1);
            ResultSet rs = Mockito.mock(ResultSet.class);
            Mockito.when(rs.getObject("id", UUID.class)).thenReturn(itemId);
            Mockito.when(rs.getString("name")).thenReturn("Widget");
            Mockito.when(rs.getString("uom_symbol")).thenReturn("NOS");
            Mockito.when(rs.getString("costing_method")).thenReturn("FIFO");
            Mockito.when(rs.getString("market_valuation_method")).thenReturn("AVG_PRICE");
            Mockito.when(rs.getBigDecimal("opening_qty")).thenReturn(BigDecimal.ZERO);
            Mockito.when(rs.getBigDecimal("opening_rate")).thenReturn(BigDecimal.ZERO);
            Mockito.when(rs.getBigDecimal("opening_value")).thenReturn(BigDecimal.ZERO);
            return List.of(mapper.mapRow(rs, 0));
        });
        Mockito.when(repJdbc.query(
            ArgumentMatchers.contains("FROM mc_inventory_allocation ia"),
            ArgumentMatchers.<RowMapper<Object>>any(),
            ArgumentMatchers.<Object[]>any()
        )).thenReturn(List.of());

        TallyLevel3ReportingService l3 = new TallyLevel3ReportingService(
            rbac, Mockito.mock(FinancialStatementService.class), spiedRealVal, repJdbc, txMgr
        );
        // Must NOT throw 422 MC-INV-INVALID-ORDER-STATUS-FILTER when calling real listOpenOrders("OPEN")!
        ReportingDtos.StockQueryReportDto sq = l3.getStockQuery(
            actor, companyId, itemId, LocalDate.of(2025, 4, 1), asOf
        );
        Assertions.assertThat(sq.pendingSalesOrders()).hasSize(1);
        Assertions.assertThat(sq.pendingPurchaseOrders()).hasSize(1);
        Assertions.assertThat(sq.availableToPromiseQty()).isEqualTo("25");
    }

    // =========================================================================
    // DEFECT-W4-005 (P2): Bills Pending goodsPendingRows, Non-Null Effective
    // toDate on Inventory Registers & Category Summary, Real Category Market Value
    // =========================================================================

    @Test
    void billsPendingGoodsPendingRowsNonNullEffectiveToDateAndCategorySummaryMarketValueWork() {
        UUID companyId = UUID.randomUUID();
        UUID itemId = UUID.randomUUID();
        UUID uomId = UUID.randomUUID();
        UUID catId = UUID.randomUUID();
        UUID partyId = UUID.randomUUID();
        LocalDate booksFrom = LocalDate.of(2025, 4, 1);
        MoneyCraftPrincipal actor = adminPrincipal(companyId);

        JdbcTemplate jdbc = Mockito.mock(JdbcTemplate.class);
        CompanyMasterSequenceHelper seq = Mockito.mock(CompanyMasterSequenceHelper.class);
        RbacAuthorizationService rbac = Mockito.mock(RbacAuthorizationService.class);
        Mockito.when(seq.readCompanyCurrencyMeta(companyId))
            .thenReturn(new CompanyMasterSequenceHelper.CompanyCurrencyMeta(2, "INR", "SINGLE_STEP"));
        Mockito.when(seq.readBooksBeginningFrom(companyId)).thenReturn(booksFrom);

        // 1. Bills Pending populates goodsPendingRows for invoices billed ahead of delivery
        Mockito.doAnswer(inv -> {
            RowCallbackHandler rch = inv.getArgument(1);
            ResultSet rs = Mockito.mock(ResultSet.class);
            Mockito.when(rs.getObject("journal_id", UUID.class)).thenReturn(UUID.randomUUID());
            Mockito.when(rs.getObject("alloc_id", UUID.class)).thenReturn(UUID.randomUUID());
            Mockito.when(rs.getObject("voucher_date", LocalDate.class)).thenReturn(LocalDate.of(2025, 5, 12));
            Mockito.when(rs.getString("voucher_number")).thenReturn("INV-101");
            Mockito.when(rs.getString("tracking_no")).thenReturn("TRK-ADV-1");
            Mockito.when(rs.getString("order_ref_no")).thenReturn("SO-101");
            Mockito.when(rs.getObject("party_ledger_id", UUID.class)).thenReturn(partyId);
            Mockito.when(rs.getString("party_name")).thenReturn("Advance Buyer");
            Mockito.when(rs.getObject("stock_item_id", UUID.class)).thenReturn(itemId);
            Mockito.when(rs.getString("item_name")).thenReturn("Transformer");
            Mockito.when(rs.getString("uom_symbol")).thenReturn("NOS");
            Mockito.when(rs.getBigDecimal("billed_qty")).thenReturn(new BigDecimal("10"));
            Mockito.when(rs.getBigDecimal("delivered_qty")).thenReturn(new BigDecimal("4"));
            Mockito.when(rs.getBigDecimal("rejected_qty")).thenReturn(BigDecimal.ZERO);
            Mockito.when(rs.getBigDecimal("rate")).thenReturn(new BigDecimal("500.00"));
            Mockito.when(rs.getBigDecimal("amount")).thenReturn(new BigDecimal("5000.00"));
            rch.processRow(rs);
            return null;
        }).when(jdbc).query(
            ArgumentMatchers.contains("FROM mc_inventory_allocation bia"),
            ArgumentMatchers.any(RowCallbackHandler.class),
            ArgumentMatchers.any(Object[].class)
        );

        ValuationService valSpy = Mockito.spy(new ValuationService(jdbc, seq, rbac, new ObjectMapper()));
        InventoryReportingService repSvc = new InventoryReportingService(jdbc, seq, rbac, valSpy);

        SupplyChainReportDtos.BillsPendingReportDto bp = repSvc.getBillsPending(
            actor, companyId, "SALES_BILLS_TO_MAKE", null, LocalDate.of(2025, 5, 31), null
        );
        Assertions.assertThat(bp.goodsPendingRows()).hasSize(1);
        Assertions.assertThat(bp.goodsPendingRows().getFirst().category()).isEqualTo("SALES_GOODS_TO_DELIVER");
        Assertions.assertThat(bp.goodsPendingRows().getFirst().billedQty()).isEqualTo("10");
        Assertions.assertThat(bp.goodsPendingRows().getFirst().deliveredQty()).isEqualTo("4");
        Assertions.assertThat(bp.goodsPendingRows().getFirst().pendingQty()).isEqualTo("6");
        Assertions.assertThat(bp.goodsPendingRows().getFirst().pendingValue()).isEqualTo("3000.00");

        // 2. Inventory Registers returns non-null effective toDate when ?toDate= is omitted
        SupplyChainReportDtos.InventoryRegisterReportDto reg = repSvc.getInventoryRegisters(
            actor, companyId, "STOCK_TRANSFERS", booksFrom, null
        );
        Assertions.assertThat(reg.toDate()).isNotNull();
        Assertions.assertThat(reg.toDate()).isAfterOrEqualTo(booksFrom);

        // 3. Stock Category Summary returns non-null effective toDate AND real marketRate / marketValue
        Mockito.when(jdbc.query(
            ArgumentMatchers.contains("FROM mc_stock_category"),
            ArgumentMatchers.<RowMapper<Object>>any(),
            ArgumentMatchers.eq(companyId)
        )).thenAnswer(inv -> {
            RowMapper<?> mapper = inv.getArgument(1);
            ResultSet rs = Mockito.mock(ResultSet.class);
            Mockito.when(rs.getObject("id", UUID.class)).thenReturn(catId);
            Mockito.when(rs.getString("name")).thenReturn("Industrial");
            Mockito.when(rs.getObject("parent_stock_category_id", UUID.class)).thenReturn(null);
            Mockito.when(rs.getInt("depth_level")).thenReturn(0);
            return List.of(mapper.mapRow(rs, 0));
        });
        ValuationService.ItemValuationMeta catItem = new ValuationService.ItemValuationMeta(
            itemId, "Transformer", null, "Primary", "8504",
            uomId, "NOS", null, null, null,
            "FIFO", new BigDecimal("100.00"), new BigDecimal("10"), new BigDecimal("100.00"), new BigDecimal("1000.00"),
            catId, "Industrial", "STD_SELLING_PRICE", new BigDecimal("180.00"), null
        );
        Mockito.doReturn(Map.of(uomId, new ValuationService.UomConversionMeta(uomId, "SIMPLE", "NOS", 0, null, null, null)))
            .when(valSpy).loadCompanyUoms(companyId);
        Mockito.doReturn(List.of(catItem)).when(valSpy).loadActiveItems(companyId, null);
        Mockito.doReturn(Map.of()).when(valSpy).loadAllActiveMovementsUpTo(
            ArgumentMatchers.eq(companyId), ArgumentMatchers.any(LocalDate.class), ArgumentMatchers.eq(false)
        );

        SupplyChainReportDtos.StockCategorySummaryReportDto catSum = repSvc.getStockCategorySummary(
            actor, companyId, null, booksFrom, null, null
        );
        Assertions.assertThat(catSum.toDate()).isNotNull();
        Assertions.assertThat(catSum.toDate()).isAfterOrEqualTo(booksFrom);
        Assertions.assertThat(catSum.items()).hasSize(1);
        Assertions.assertThat(catSum.items().getFirst().marketRate()).isEqualTo("180.00");
        Assertions.assertThat(catSum.items().getFirst().marketValue()).isEqualTo("1800.00");
    }

    private static ResultSet mockOrderRow(
        String orderNo,
        LocalDate orderDate,
        LocalDate dueDate,
        UUID itemId,
        UUID uomId,
        String ordered,
        String delivered,
        String billed,
        String rejected,
        String preclosed,
        String status
    ) throws Exception {
        ResultSet rs = Mockito.mock(ResultSet.class);
        Mockito.when(rs.getObject("order_journal_id", UUID.class)).thenReturn(UUID.randomUUID());
        Mockito.when(rs.getObject("order_allocation_id", UUID.class)).thenReturn(UUID.randomUUID());
        Mockito.when(rs.getString("order_ref_no")).thenReturn(orderNo);
        Mockito.when(rs.getObject("order_date", LocalDate.class)).thenReturn(orderDate);
        Mockito.when(rs.getObject("due_on_date", LocalDate.class)).thenReturn(dueDate);
        Mockito.when(rs.getString("base_category")).thenReturn("SALES_ORDER");
        Mockito.when(rs.getObject("party_ledger_id", UUID.class)).thenReturn(UUID.randomUUID());
        Mockito.when(rs.getString("party_name")).thenReturn("Acme Buyer");
        Mockito.when(rs.getObject("stock_item_id", UUID.class)).thenReturn(itemId);
        Mockito.when(rs.getString("item_name")).thenReturn("Widget");
        Mockito.when(rs.getObject("stock_group_id", UUID.class)).thenReturn(null);
        Mockito.when(rs.getObject("uom_id", UUID.class)).thenReturn(uomId);
        Mockito.when(rs.getString("uom_symbol")).thenReturn("NOS");
        Mockito.when(rs.getBigDecimal("ordered_qty")).thenReturn(new BigDecimal(ordered));
        Mockito.when(rs.getBigDecimal("delivered_received_qty")).thenReturn(new BigDecimal(delivered));
        Mockito.when(rs.getBigDecimal("billed_qty")).thenReturn(new BigDecimal(billed));
        Mockito.when(rs.getBigDecimal("rejected_qty")).thenReturn(new BigDecimal(rejected));
        Mockito.when(rs.getBigDecimal("preclosed_qty")).thenReturn(new BigDecimal(preclosed));
        Mockito.when(rs.getString("status")).thenReturn(status);
        Mockito.when(rs.getBigDecimal("rate")).thenReturn(new BigDecimal("100.00"));
        Mockito.when(rs.getBigDecimal("discount_pct")).thenReturn(BigDecimal.ZERO);
        Mockito.when(rs.getObject("version_no", Long.class)).thenReturn(1L);
        return rs;
    }

    // =========================================================================
    // Helpers
    // =========================================================================

    private static ValuationService.ItemValuationMeta itemMeta(
        UUID id,
        String name,
        UUID uomId,
        String costingMethod,
        String marketMethod,
        BigDecimal nrv
    ) {
        return new ValuationService.ItemValuationMeta(
            id, name, null, "Primary", "72071100",
            uomId, "NOS", null, null, null,
            costingMethod, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO,
            null, null, marketMethod, null, nrv
        );
    }

    private static ValuationService.RawMovement rawMov(
        UUID itemId,
        LocalDate date,
        String baseCategory,
        String direction,
        UUID uomId,
        String qty,
        String amt
    ) {
        return new ValuationService.RawMovement(
            UUID.randomUUID(),
            UUID.randomUUID(),
            itemId,
            date,
            date,
            baseCategory,
            baseCategory,
            "V-" + date,
            null,
            null,
            null,
            direction,
            uomId,
            new BigDecimal(qty),
            new BigDecimal(amt),
            null,
            null,
            null,
            null
        );
    }

    private static MoneyCraftPrincipal adminPrincipal(UUID companyId) {
        return new MoneyCraftPrincipal(
            UUID.randomUUID(),
            "PERSON",
            "erp.admin",
            "ERP Admin",
            List.of(),
            List.of(new CompanyGrantInfo(
                UUID.randomUUID(), companyId, CompanyRole.COMPANY_ADMIN,
                List.of(), List.of(), null, false, "EXPLICIT", null
            )),
            false,
            null,
            List.of(),
            List.of()
        );
    }

    private static void stubBridgeMocks(
        JdbcTemplate jdbc,
        ValuationService valuation,
        UUID companyId,
        UUID itemId,
        UUID uomId,
        UUID godownId,
        boolean allowStorage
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
            Mockito.when(rs.getString("name")).thenReturn("Steel Coil");
            Mockito.when(rs.getObject("stock_group_id", UUID.class)).thenReturn(null);
            Mockito.when(rs.getString("group_name")).thenReturn("Primary");
            Mockito.when(rs.getString("hsn_sac_code")).thenReturn("72071100");
            Mockito.when(rs.getObject("base_uom_id", UUID.class)).thenReturn(uomId);
            Mockito.when(rs.getString("base_uom_symbol")).thenReturn("NOS");
            Mockito.when(rs.getString("costing_method")).thenReturn("AVG_COST");
            Mockito.when(rs.getBigDecimal("standard_cost")).thenReturn(BigDecimal.ZERO);
            Mockito.when(rs.getBigDecimal("opening_qty")).thenReturn(BigDecimal.ZERO);
            Mockito.when(rs.getBigDecimal("opening_rate")).thenReturn(BigDecimal.ZERO);
            Mockito.when(rs.getBigDecimal("opening_value")).thenReturn(BigDecimal.ZERO);
            Mockito.when(rs.getBoolean("maintain_in_batches")).thenReturn(false);
            Mockito.when(rs.getBoolean("use_expiry_dates")).thenReturn(false);
            Mockito.when(rs.getBoolean("active")).thenReturn(true);
            return List.of(mapper.mapRow(rs, 0));
        });
        Mockito.when(jdbc.query(
            ArgumentMatchers.contains("FROM mc_stock_batch"),
            ArgumentMatchers.<RowMapper<Object>>any(),
            ArgumentMatchers.<Object[]>any()
        )).thenReturn(new ArrayList<>());
        Mockito.when(jdbc.query(
            ArgumentMatchers.contains("FROM mc_godown"),
            ArgumentMatchers.<RowMapper<Boolean>>any(),
            ArgumentMatchers.eq(companyId),
            ArgumentMatchers.eq(godownId)
        )).thenReturn(List.of(allowStorage));
        Mockito.when(valuation.loadCompanyUoms(companyId))
            .thenReturn(Map.of(uomId, new ValuationService.UomConversionMeta(
                uomId, "SIMPLE", "NOS", 0, null, null, null
            )));
        Mockito.when(valuation.convertToBaseUom(
            ArgumentMatchers.any(), ArgumentMatchers.eq(uomId), ArgumentMatchers.any(), ArgumentMatchers.anyMap()
        )).thenAnswer(inv -> inv.getArgument(0));
        Mockito.when(valuation.findMainLocationGodownId(companyId)).thenReturn(godownId);
    }

    private static void stubLockedOrderLine(
        JdbcTemplate jdbc,
        UUID companyId,
        UUID orderAllocId,
        UUID fulfillId,
        UUID orderJournalId,
        UUID partyId,
        UUID itemId,
        UUID uomId,
        String orderNo,
        String ordered,
        String delivered,
        String billed,
        String rejected,
        String preclosed,
        String status,
        long versionNo,
        String unitRate
    ) {
        Mockito.when(jdbc.query(
            ArgumentMatchers.contains("FROM mc_order_line_fulfillment olf"),
            ArgumentMatchers.<RowMapper<Object>>any(),
            ArgumentMatchers.eq(companyId),
            ArgumentMatchers.eq(orderAllocId),
            ArgumentMatchers.eq(orderAllocId)
        )).thenAnswer(inv -> {
            RowMapper<?> mapper = inv.getArgument(1);
            ResultSet rs = Mockito.mock(ResultSet.class);
            Mockito.when(rs.getObject("fulfillment_id", UUID.class)).thenReturn(fulfillId);
            Mockito.when(rs.getObject("order_journal_id", UUID.class)).thenReturn(orderJournalId);
            Mockito.when(rs.getObject("order_allocation_id", UUID.class)).thenReturn(orderAllocId);
            Mockito.when(rs.getString("order_ref_no")).thenReturn(orderNo);
            Mockito.when(rs.getObject("order_date", LocalDate.class)).thenReturn(LocalDate.of(2025, 5, 1));
            Mockito.when(rs.getObject("due_on_date", LocalDate.class)).thenReturn(LocalDate.of(2025, 5, 31));
            Mockito.when(rs.getString("order_type")).thenReturn("SALES_ORDER");
            Mockito.when(rs.getObject("party_ledger_id", UUID.class)).thenReturn(partyId);
            Mockito.when(rs.getString("party_name")).thenReturn("Acme Corp");
            Mockito.when(rs.getObject("stock_item_id", UUID.class)).thenReturn(itemId);
            Mockito.when(rs.getString("item_name")).thenReturn("Widget");
            Mockito.when(rs.getObject("uom_id", UUID.class)).thenReturn(uomId);
            Mockito.when(rs.getString("uom_symbol")).thenReturn("NOS");
            Mockito.when(rs.getBigDecimal("ordered_qty")).thenReturn(new BigDecimal(ordered));
            Mockito.when(rs.getBigDecimal("delivered_received_qty")).thenReturn(new BigDecimal(delivered));
            Mockito.when(rs.getBigDecimal("billed_qty")).thenReturn(new BigDecimal(billed));
            Mockito.when(rs.getBigDecimal("rejected_qty")).thenReturn(new BigDecimal(rejected));
            Mockito.when(rs.getBigDecimal("preclosed_qty")).thenReturn(new BigDecimal(preclosed));
            Mockito.when(rs.getString("status")).thenReturn(status);
            Mockito.when(rs.getString("voucher_number")).thenReturn(orderNo);
            Mockito.when(rs.getLong("master_seq_id")).thenReturn(11L);
            Mockito.when(rs.getLong("version_no")).thenReturn(versionNo);
            Mockito.when(rs.getBigDecimal("unit_rate")).thenReturn(new BigDecimal(unitRate));
            Mockito.when(rs.getBigDecimal("discount_pct")).thenReturn(BigDecimal.ZERO);
            return List.of(mapper.mapRow(rs, 0));
        });
    }

    private static void emitBatchRow(
        RowCallbackHandler rch,
        UUID batchId,
        UUID itemId,
        UUID godownId,
        String godownName,
        String batchName,
        LocalDate mfgDate,
        LocalDate expiryDate
    ) throws Exception {
        ResultSet rs = Mockito.mock(ResultSet.class);
        Mockito.when(rs.getObject("id", UUID.class)).thenReturn(batchId);
        Mockito.when(rs.getObject("stock_item_id", UUID.class)).thenReturn(itemId);
        Mockito.when(rs.getObject("godown_id", UUID.class)).thenReturn(godownId);
        Mockito.when(rs.getString("godown_name")).thenReturn(godownName);
        Mockito.when(rs.getString("batch_name")).thenReturn(batchName);
        Mockito.when(rs.getObject("mfg_date", LocalDate.class)).thenReturn(mfgDate);
        Mockito.when(rs.getObject("expiry_date", LocalDate.class)).thenReturn(expiryDate);
        rch.processRow(rs);
    }
}
