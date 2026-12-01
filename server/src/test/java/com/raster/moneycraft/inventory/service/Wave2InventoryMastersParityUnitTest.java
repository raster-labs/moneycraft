package com.raster.moneycraft.inventory.service;

import com.raster.moneycraft.accounting.service.CompanyMasterSequenceHelper;
import com.raster.moneycraft.foundation.audit.AuditChainService;
import com.raster.moneycraft.foundation.audit.EditLogSnapshotService;
import com.raster.moneycraft.foundation.authority.AuthorityGuard;
import com.raster.moneycraft.foundation.error.GlobalProblemExceptionHandler;
import com.raster.moneycraft.foundation.error.MoneyCraftException;
import com.raster.moneycraft.foundation.security.CompanyGrantInfo;
import com.raster.moneycraft.foundation.security.CompanyRole;
import com.raster.moneycraft.foundation.security.MoneyCraftPrincipal;
import com.raster.moneycraft.foundation.security.RbacAuthorizationService;
import com.raster.moneycraft.inventory.dto.InventoryMasterDtos;
import com.raster.moneycraft.inventory.web.InventoryMasterController;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.assertj.core.api.Assertions;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentMatchers;
import org.mockito.Mockito;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;
import org.springframework.test.web.servlet.result.MockMvcResultMatchers;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.TransactionStatus;
import org.springframework.transaction.support.SimpleTransactionStatus;
import tools.jackson.databind.ObjectMapper;

/**
 * Pure JUnit 5 unit tests covering Wave 2 Inventory master backend gaps:
 * GAP-W2-SRV-004 (PriceList & BOM DELETE),
 * GAP-W2-SRV-005 (Main Location protection + ?includeInactive across all 7 inventory list endpoints),
 * GAP-W2-SRV-006 (Transacted Stock Item baseUomId 409, referenced UOM type/factor 409, Tobacco MRP 422),
 * GAP-W2-SRV-007 (MCA Edit Log for PRICE_LIST and BOM).
 */
class Wave2InventoryMastersParityUnitTest {

    private final ObjectMapper objectMapper = new ObjectMapper();

    // =========================================================================
    // GAP-W2-SRV-005: Main Location Protection & ?includeInactive
    // =========================================================================

    @Test
    @SuppressWarnings("unchecked")
    void updateGodownBlocksRenamingOrDeactivatingMainLocation() {
        UUID companyId = UUID.randomUUID();
        UUID mainLocationId = UUID.randomUUID();
        MoneyCraftPrincipal admin = adminPrincipal(companyId);

        JdbcTemplate jdbc = Mockito.mock(JdbcTemplate.class);
        InventoryMasterService service = buildService(jdbc, Mockito.mock(EditLogSnapshotService.class), companyId);

        InventoryMasterDtos.GodownDto mainLocation = new InventoryMasterDtos.GodownDto(
            mainLocationId, companyId, "Main Location", null, null, null,
            "HQ Warehouse", true, false, false, "/" + mainLocationId + "/", 1,
            true, true, 1L, 1L, 1L, Instant.now(), Instant.now()
        );

        Mockito.when(jdbc.query(
            ArgumentMatchers.contains("FROM mc_godown g"),
            ArgumentMatchers.any(RowMapper.class),
            ArgumentMatchers.any(Object[].class)
        )).thenReturn(List.of(mainLocation));

        // 1. Deactivating Main Location -> 422 MC-INV-SYSTEM-GODOWN-PROTECTED
        InventoryMasterDtos.UpsertGodownRequest deactivateReq = new InventoryMasterDtos.UpsertGodownRequest(
            "Main Location", null, null, "HQ Warehouse", true, false, false, false, 1L
        );
        Assertions.assertThatThrownBy(() ->
            service.updateGodown(admin, companyId, mainLocationId, "\"v1\"", deactivateReq)
        )
            .isInstanceOf(MoneyCraftException.class)
            .satisfies(ex -> {
                MoneyCraftException mce = (MoneyCraftException) ex;
                Assertions.assertThat(mce.status()).isEqualTo(HttpStatus.UNPROCESSABLE_ENTITY);
                Assertions.assertThat(mce.code()).isEqualTo("MC-INV-SYSTEM-GODOWN-PROTECTED");
            });

        // 2. Renaming Main Location -> 422 MC-INV-SYSTEM-GODOWN-PROTECTED
        InventoryMasterDtos.UpsertGodownRequest renameReq = new InventoryMasterDtos.UpsertGodownRequest(
            "Secondary Depot", null, null, "HQ Warehouse", true, false, false, true, 1L
        );
        Assertions.assertThatThrownBy(() ->
            service.updateGodown(admin, companyId, mainLocationId, "\"v1\"", renameReq)
        )
            .isInstanceOf(MoneyCraftException.class)
            .satisfies(ex -> {
                MoneyCraftException mce = (MoneyCraftException) ex;
                Assertions.assertThat(mce.status()).isEqualTo(HttpStatus.UNPROCESSABLE_ENTITY);
                Assertions.assertThat(mce.code()).isEqualTo("MC-INV-SYSTEM-GODOWN-PROTECTED");
            });
    }

    @Test
    void inventoryControllerSupportsIncludeInactiveAcrossAllSevenListEndpointsAndDeletePriceListBom()
        throws Exception {
        UUID companyId = UUID.randomUUID();
        UUID priceListId = UUID.randomUUID();
        UUID bomId = UUID.randomUUID();
        MoneyCraftPrincipal admin = adminPrincipal(companyId);

        InventoryMasterService mockService = Mockito.mock(InventoryMasterService.class);
        RbacAuthorizationService rbacGuard = Mockito.mock(RbacAuthorizationService.class);
        Mockito.when(rbacGuard.requireAuthenticatedPrincipal()).thenReturn(admin);

        Mockito.when(mockService.listUoms(admin, companyId, true)).thenReturn(List.of());
        Mockito.when(mockService.listGodowns(admin, companyId, true)).thenReturn(List.of());
        Mockito.when(mockService.listStockGroups(admin, companyId, true)).thenReturn(List.of());
        Mockito.when(mockService.listStockCategories(admin, companyId, true)).thenReturn(List.of());
        Mockito.when(mockService.listStockItems(admin, companyId, null, null, true)).thenReturn(List.of());
        Mockito.when(mockService.listPriceLists(admin, companyId, true)).thenReturn(List.of());
        Mockito.when(mockService.listBoms(admin, companyId, null, true)).thenReturn(List.of());

        MockMvc mvc = MockMvcBuilders.standaloneSetup(new InventoryMasterController(mockService, rbacGuard))
            .setControllerAdvice(new GlobalProblemExceptionHandler())
            .build();

        for (String path : List.of(
            "/uoms", "/godowns", "/stock-groups", "/stock-categories",
            "/stock-items", "/price-lists", "/boms"
        )) {
            mvc.perform(MockMvcRequestBuilders.get("/api/v1/companies/" + companyId + path)
                    .param("includeInactive", "true"))
                .andExpect(MockMvcResultMatchers.status().isOk());
        }

        Mockito.verify(mockService).listUoms(admin, companyId, true);
        Mockito.verify(mockService).listGodowns(admin, companyId, true);
        Mockito.verify(mockService).listStockGroups(admin, companyId, true);
        Mockito.verify(mockService).listStockCategories(admin, companyId, true);
        Mockito.verify(mockService).listStockItems(admin, companyId, null, null, true);
        Mockito.verify(mockService).listPriceLists(admin, companyId, true);
        Mockito.verify(mockService).listBoms(admin, companyId, null, true);

        // DELETE /price-lists/{id} and DELETE /boms/{id}
        mvc.perform(MockMvcRequestBuilders.delete("/api/v1/companies/" + companyId + "/price-lists/" + priceListId))
            .andExpect(MockMvcResultMatchers.status().isNoContent());
        mvc.perform(MockMvcRequestBuilders.delete("/api/v1/companies/" + companyId + "/boms/" + bomId))
            .andExpect(MockMvcResultMatchers.status().isNoContent());

        Mockito.verify(mockService).deletePriceList(admin, companyId, priceListId);
        Mockito.verify(mockService).deleteBom(admin, companyId, bomId);
    }

    // =========================================================================
    // GAP-W2-SRV-006: Transacted Stock Item / Referenced UOM Immutability & Tobacco MRP
    // =========================================================================

    @Test
    @SuppressWarnings("unchecked")
    void updateStockItemBlocksBaseUomChangeWhenTransacted() {
        UUID companyId = UUID.randomUUID();
        UUID stockItemId = UUID.randomUUID();
        UUID nosUomId = UUID.randomUUID();
        UUID boxUomId = UUID.randomUUID();
        MoneyCraftPrincipal admin = adminPrincipal(companyId);

        JdbcTemplate jdbc = Mockito.mock(JdbcTemplate.class);
        InventoryMasterService service = buildService(jdbc, Mockito.mock(EditLogSnapshotService.class), companyId);

        InventoryMasterDtos.StockItemDto existing = sampleStockItem(companyId, stockItemId, nosUomId);
        Mockito.when(jdbc.query(
            ArgumentMatchers.contains("FROM mc_stock_item si"),
            ArgumentMatchers.any(RowMapper.class),
            ArgumentMatchers.any(Object[].class)
        )).thenReturn(List.of(existing));
        Mockito.when(jdbc.queryForObject(
            ArgumentMatchers.contains("FROM mc_inventory_allocation"),
            ArgumentMatchers.eq(Long.class),
            ArgumentMatchers.eq(companyId),
            ArgumentMatchers.eq(stockItemId)
        )).thenReturn(4L);

        InventoryMasterDtos.UpsertStockItemRequest changeUomReq = new InventoryMasterDtos.UpsertStockItemRequest(
            "Widget Pro", null, null, null, null, null, boxUomId, null, null, null,
            false, false, false, "AVG_COST", "AVG_PRICE", null, null,
            null, null, null, null, null, null, null,
            "APPLICABLE", "GOODS", "847130", "18.00", null, null,
            false, null, null, null, true, 1L
        );

        Assertions.assertThatThrownBy(() ->
            service.updateStockItem(admin, companyId, stockItemId, "\"v1\"", changeUomReq)
        )
            .isInstanceOf(MoneyCraftException.class)
            .satisfies(ex -> {
                MoneyCraftException mce = (MoneyCraftException) ex;
                Assertions.assertThat(mce.status()).isEqualTo(HttpStatus.CONFLICT);
                Assertions.assertThat(mce.code()).isEqualTo("MC-INV-ITEM-UOM-LOCKED");
            });
    }

    @Test
    @SuppressWarnings("unchecked")
    void updateUomBlocksTypeOrConversionChangeWhenReferenced() {
        UUID companyId = UUID.randomUUID();
        UUID boxUomId = UUID.randomUUID();
        UUID nosUomId = UUID.randomUUID();
        UUID packUomId = UUID.randomUUID();
        MoneyCraftPrincipal admin = adminPrincipal(companyId);

        JdbcTemplate jdbc = Mockito.mock(JdbcTemplate.class);
        InventoryMasterService service = buildService(jdbc, Mockito.mock(EditLogSnapshotService.class), companyId);

        InventoryMasterDtos.UomDto existingCompound = new InventoryMasterDtos.UomDto(
            boxUomId, companyId, "COMPOUND", "BOX-10", "Box of 10 Nos", "BOX-BOX", 0,
            packUomId, "BOX", "10", nosUomId, "NOS", true, 5L, 5L, 1L, Instant.now(), Instant.now()
        );
        Mockito.when(jdbc.query(
            ArgumentMatchers.contains("FROM mc_uom u"),
            ArgumentMatchers.any(RowMapper.class),
            ArgumentMatchers.any(Object[].class)
        )).thenReturn(List.of(existingCompound));
        // Referenced by at least 1 stock item
        Mockito.when(jdbc.queryForObject(
            ArgumentMatchers.contains("FROM mc_stock_item"),
            ArgumentMatchers.eq(Long.class),
            ArgumentMatchers.any(Object[].class)
        )).thenReturn(2L);

        // Changing conversionFactor 10 -> 12 on referenced compound UOM -> 409 MC-INV-UOM-LOCKED
        InventoryMasterDtos.UpsertUomRequest changeConvReq = new InventoryMasterDtos.UpsertUomRequest(
            "COMPOUND", "BOX-10", "Box of 12 Nos", "BOX-BOX", 0,
            packUomId, "12", nosUomId, true, 1L
        );
        Assertions.assertThatThrownBy(() ->
            service.updateUom(admin, companyId, boxUomId, "\"v1\"", changeConvReq)
        )
            .isInstanceOf(MoneyCraftException.class)
            .satisfies(ex -> {
                MoneyCraftException mce = (MoneyCraftException) ex;
                Assertions.assertThat(mce.status()).isEqualTo(HttpStatus.CONFLICT);
                Assertions.assertThat(mce.code()).isEqualTo("MC-INV-UOM-LOCKED");
            });

        // Changing uomType COMPOUND -> SIMPLE on referenced UOM -> 409 MC-INV-UOM-LOCKED
        InventoryMasterDtos.UpsertUomRequest changeTypeReq = new InventoryMasterDtos.UpsertUomRequest(
            "SIMPLE", "BOX-10", "Box", "BOX-BOX", 0,
            null, null, null, true, 1L
        );
        Assertions.assertThatThrownBy(() ->
            service.updateUom(admin, companyId, boxUomId, "\"v1\"", changeTypeReq)
        )
            .isInstanceOf(MoneyCraftException.class)
            .satisfies(ex -> {
                MoneyCraftException mce = (MoneyCraftException) ex;
                Assertions.assertThat(mce.status()).isEqualTo(HttpStatus.CONFLICT);
                Assertions.assertThat(mce.code()).isEqualTo("MC-INV-UOM-LOCKED");
            });
    }

    @Test
    void stockItemRequiresPositiveMrpWhenTobaccoMrpItemIsTrue() {
        UUID companyId = UUID.randomUUID();
        UUID uomId = UUID.randomUUID();
        MoneyCraftPrincipal admin = adminPrincipal(companyId);

        JdbcTemplate jdbc = Mockito.mock(JdbcTemplate.class);
        InventoryMasterService service = buildService(jdbc, Mockito.mock(EditLogSnapshotService.class), companyId);

        // 1. Missing MRP (null) -> 422 MC-TAX-MRP-REQUIRED
        InventoryMasterDtos.UpsertStockItemRequest nullMrpReq = new InventoryMasterDtos.UpsertStockItemRequest(
            "Classic Virginia 20s", null, null, null, null, null, uomId, null, null, null,
            false, false, false, "AVG_COST", "AVG_PRICE", null, null,
            null, null, null, null, null, null, null,
            "APPLICABLE", "GOODS", "24022090", "28.00", null, null,
            true, null, null, null, true, null
        );
        Assertions.assertThatThrownBy(() -> service.createStockItem(admin, companyId, nullMrpReq))
            .isInstanceOf(MoneyCraftException.class)
            .satisfies(ex -> {
                MoneyCraftException mce = (MoneyCraftException) ex;
                Assertions.assertThat(mce.status()).isEqualTo(HttpStatus.UNPROCESSABLE_ENTITY);
                Assertions.assertThat(mce.code()).isEqualTo("MC-TAX-MRP-REQUIRED");
            });

        // 2. Zero MRP ("0.00") -> 422 MC-TAX-MRP-REQUIRED
        InventoryMasterDtos.UpsertStockItemRequest zeroMrpReq = new InventoryMasterDtos.UpsertStockItemRequest(
            "Classic Virginia 20s", null, null, null, null, null, uomId, null, null, null,
            false, false, false, "AVG_COST", "AVG_PRICE", null, null,
            null, null, null, null, null, null, null,
            "APPLICABLE", "GOODS", "24022090", "28.00", null, null,
            true, "0.00", null, null, true, null
        );
        Assertions.assertThatThrownBy(() -> service.createStockItem(admin, companyId, zeroMrpReq))
            .isInstanceOf(MoneyCraftException.class)
            .satisfies(ex -> {
                MoneyCraftException mce = (MoneyCraftException) ex;
                Assertions.assertThat(mce.status()).isEqualTo(HttpStatus.UNPROCESSABLE_ENTITY);
                Assertions.assertThat(mce.code()).isEqualTo("MC-TAX-MRP-REQUIRED");
            });
    }

    // =========================================================================
    // GAP-W2-SRV-004 & GAP-W2-SRV-007: PriceList & BOM DELETE + MCA Edit Log
    // =========================================================================

    @Test
    @SuppressWarnings("unchecked")
    void deletePriceListAndDeleteBomRecordMcaEditLog() {
        UUID companyId = UUID.randomUUID();
        UUID priceListId = UUID.randomUUID();
        UUID bomId = UUID.randomUUID();
        UUID stockItemId = UUID.randomUUID();
        MoneyCraftPrincipal admin = adminPrincipal(companyId);

        JdbcTemplate jdbc = Mockito.mock(JdbcTemplate.class);
        EditLogSnapshotService editLog = Mockito.mock(EditLogSnapshotService.class);
        InventoryMasterService service = buildService(jdbc, editLog, companyId);

        InventoryMasterService.PriceListHeaderRow priceListRow = new InventoryMasterService.PriceListHeaderRow(
            priceListId, companyId, "Wholesale Tier A", LocalDate.of(2025, 4, 1),
            "INR", true, 60L, 60L, 1L, Instant.now(), Instant.now()
        );
        InventoryMasterService.BomRow bomRow = new InventoryMasterService.BomRow(
            bomId, companyId, stockItemId, "Finished Assembly", "Standard BOM",
            new BigDecimal("1"), "[]", true, 70L, 70L, 1L, Instant.now(), Instant.now()
        );

        Mockito.when(jdbc.query(
            ArgumentMatchers.contains("FROM mc_price_list"),
            ArgumentMatchers.any(RowMapper.class),
            ArgumentMatchers.any(Object[].class)
        )).thenReturn(List.of(priceListRow));
        Mockito.when(jdbc.query(
            ArgumentMatchers.contains("FROM mc_price_tier"),
            ArgumentMatchers.any(RowMapper.class),
            ArgumentMatchers.any(Object[].class)
        )).thenReturn(List.of());
        Mockito.when(jdbc.query(
            ArgumentMatchers.contains("FROM mc_bom WHERE"),
            ArgumentMatchers.any(RowMapper.class),
            ArgumentMatchers.any(Object[].class)
        )).thenReturn(List.of(bomId));
        Mockito.when(jdbc.query(
            ArgumentMatchers.contains("FROM mc_bom b"),
            ArgumentMatchers.any(RowMapper.class),
            ArgumentMatchers.any(Object[].class)
        )).thenReturn(List.of(bomRow));
        Mockito.when(jdbc.query(
            ArgumentMatchers.contains("FROM mc_bom_component"),
            ArgumentMatchers.any(RowMapper.class),
            ArgumentMatchers.any(Object[].class)
        )).thenReturn(List.of());

        service.deletePriceList(admin, companyId, priceListId);
        Mockito.verify(editLog).recordVersion(
            ArgumentMatchers.eq(companyId),
            ArgumentMatchers.eq("PRICE_LIST"),
            ArgumentMatchers.eq(priceListId),
            ArgumentMatchers.eq(60L),
            ArgumentMatchers.eq(61L),
            ArgumentMatchers.eq(2L),
            ArgumentMatchers.eq("DELETE"),
            ArgumentMatchers.eq(admin.principalId()),
            ArgumentMatchers.eq(admin.username()),
            ArgumentMatchers.eq("Wholesale Tier A"),
            ArgumentMatchers.eq(LocalDate.of(2025, 4, 1)),
            ArgumentMatchers.any(),
            ArgumentMatchers.any()
        );

        service.deleteBom(admin, companyId, bomId);
        Mockito.verify(editLog).recordVersion(
            ArgumentMatchers.eq(companyId),
            ArgumentMatchers.eq("BOM"),
            ArgumentMatchers.eq(bomId),
            ArgumentMatchers.eq(70L),
            ArgumentMatchers.eq(61L),
            ArgumentMatchers.eq(2L),
            ArgumentMatchers.eq("DELETE"),
            ArgumentMatchers.eq(admin.principalId()),
            ArgumentMatchers.eq(admin.username()),
            ArgumentMatchers.eq("Standard BOM"),
            ArgumentMatchers.isNull(),
            ArgumentMatchers.any(),
            ArgumentMatchers.any()
        );
    }

    // =========================================================================
    // Test Fixture Helpers
    // =========================================================================

    private InventoryMasterService buildService(
        JdbcTemplate jdbc,
        EditLogSnapshotService editLog,
        UUID companyId
    ) {
        AuthorityGuard authorityGuard = Mockito.mock(AuthorityGuard.class);
        RbacAuthorizationService rbacGuard = Mockito.mock(RbacAuthorizationService.class);
        CompanyMasterSequenceHelper seqHelper = Mockito.mock(CompanyMasterSequenceHelper.class);
        AuditChainService auditChain = Mockito.mock(AuditChainService.class);
        ValuationService valuationService = Mockito.mock(ValuationService.class);

        Mockito.when(seqHelper.allocateForCreate(companyId, false))
            .thenReturn(new CompanyMasterSequenceHelper.AllocatedMasterSeq(2, "INR", "SINGLE_STEP", 60L, 60L));
        Mockito.when(seqHelper.allocateForAlterOrDelete(companyId, false))
            .thenReturn(new CompanyMasterSequenceHelper.AllocatedMasterSeq(2, "INR", "SINGLE_STEP", 60L, 61L));

        return new InventoryMasterService(
            jdbc,
            noopTxManager(),
            authorityGuard,
            rbacGuard,
            seqHelper,
            editLog,
            auditChain,
            valuationService,
            objectMapper
        );
    }

    private static InventoryMasterDtos.StockItemDto sampleStockItem(
        UUID companyId,
        UUID stockItemId,
        UUID baseUomId
    ) {
        return new InventoryMasterDtos.StockItemDto(
            stockItemId, companyId, "Widget Pro", null, null, null,
            null, null, null, null,
            baseUomId, "NOS", 0, null, null, null, null,
            false, false, false, "WEIGHTED_AVG", "AVG_PRICE", null, null,
            "0", "0.00", "0.00", null, null, null, null,
            "APPLICABLE", "GOODS", "847130", "18.00", null, null,
            false, null, null, null, true, 12L, 12L, 1L, Instant.now(), Instant.now()
        );
    }

    private static MoneyCraftPrincipal adminPrincipal(UUID companyId) {
        return new MoneyCraftPrincipal(
            UUID.randomUUID(),
            "PERSON",
            "admin1",
            "Admin User",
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

    private static PlatformTransactionManager noopTxManager() {
        return new PlatformTransactionManager() {
            @Override
            public TransactionStatus getTransaction(TransactionDefinition definition) {
                return new SimpleTransactionStatus();
            }

            @Override
            public void commit(TransactionStatus status) {
            }

            @Override
            public void rollback(TransactionStatus status) {
            }
        };
    }
}
