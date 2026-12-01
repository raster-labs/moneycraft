package com.raster.moneycraft.reporting;

import com.raster.moneycraft.foundation.company.CompanyDtos;
import com.raster.moneycraft.foundation.company.CompanyService;
import com.raster.moneycraft.foundation.security.MoneyCraftPrincipal;
import com.raster.moneycraft.foundation.security.RbacAuthorizationService;
import com.raster.moneycraft.reporting.dto.ReportingDtos;
import com.raster.moneycraft.reporting.service.SmartFindService;
import java.math.BigDecimal;
import java.sql.ResultSet;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.assertj.core.api.Assertions;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentMatchers;
import org.mockito.Mockito;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowCallbackHandler;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.TransactionStatus;
import org.springframework.transaction.support.SimpleTransactionStatus;

/**
 * Pure JUnit 5 unit tests for Wave 1 server gap GAP-W1-SRV-005 (SmartFind canonical /app/... routes).
 */
class SmartFindCanonicalRoutesUnitTest {

    @Test
    void canonicalRouteMappingEmitsSpaAppPrefixedPathsForAllEntityTypes() {
        UUID sampleId = UUID.randomUUID();
        Assertions.assertThat(SmartFindService.canonicalRoute("LEDGER", sampleId))
            .isEqualTo("/app/masters/ledgers");
        Assertions.assertThat(SmartFindService.canonicalRoute("ACCOUNT_GROUP", sampleId))
            .isEqualTo("/app/masters/groups");
        Assertions.assertThat(SmartFindService.canonicalRoute("STOCK_ITEM", sampleId))
            .isEqualTo("/app/inventory/stock-items");
        Assertions.assertThat(SmartFindService.canonicalRoute("VOUCHER", sampleId))
            .isEqualTo("/app/vouchers/" + sampleId);
        Assertions.assertThat(SmartFindService.canonicalRoute("BILL_ALLOCATION", sampleId))
            .isEqualTo("/app/vouchers/" + sampleId);
        Assertions.assertThat(SmartFindService.canonicalRoute("GST_REGISTRATION", sampleId))
            .isEqualTo("/app/statutory/gst-registrations");
    }

    @Test
    void searchResultsEmitCanonicalAppRoutesAcrossAllSixEntityQueries() {
        UUID companyId = UUID.randomUUID();
        UUID ledgerId = UUID.randomUUID();
        UUID groupId = UUID.randomUUID();
        UUID itemId = UUID.randomUUID();
        UUID voucherId = UUID.randomUUID();
        UUID billId = UUID.randomUUID();
        UUID gstRegId = UUID.randomUUID();

        RbacAuthorizationService rbacGuard = Mockito.mock(RbacAuthorizationService.class);
        CompanyService companyService = Mockito.mock(CompanyService.class);
        JdbcTemplate businessJdbc = Mockito.mock(JdbcTemplate.class);
        PlatformTransactionManager txManager = new NoOpTransactionManager();

        MoneyCraftPrincipal principal = new MoneyCraftPrincipal(
            UUID.randomUUID(), "PERSON", "user1", "Operator",
            List.of(), List.of(), false, null, List.of(), List.of()
        );
        CompanyDtos.CompanySummaryDto company = new CompanyDtos.CompanySummaryDto(
            companyId, "APEX01", "Apex Industrial Corp", "Apex Industrial",
            "IN", "33", "600001", null, "INR", "\u20B9", 2,
            LocalDate.of(2025, 4, 1), LocalDate.of(2025, 4, 1), null, 1L, null
        );
        Mockito.when(companyService.getCompany(principal, companyId)).thenReturn(company);

        Mockito.doAnswer(inv -> {
            String sql = inv.getArgument(0);
            RowCallbackHandler handler = inv.getArgument(1);
            ResultSet rs = Mockito.mock(ResultSet.class);
            if (sql.contains("FROM mc_ledger")) {
                Mockito.when(rs.getObject("id", UUID.class)).thenReturn(ledgerId);
                Mockito.when(rs.getString("name")).thenReturn("Apex Debtors");
                Mockito.when(rs.getString("alias_code")).thenReturn("APX");
                Mockito.when(rs.getString("party_gstin")).thenReturn(null);
                Mockito.when(rs.getString("group_name")).thenReturn("Sundry Debtors");
                Mockito.when(rs.getBigDecimal("opening_balance")).thenReturn(new BigDecimal("1000.00"));
                handler.processRow(rs);
            } else if (sql.contains("FROM mc_account_group")) {
                Mockito.when(rs.getObject("id", UUID.class)).thenReturn(groupId);
                Mockito.when(rs.getString("name")).thenReturn("Apex Assets");
                Mockito.when(rs.getString("nature")).thenReturn("ASSETS");
                handler.processRow(rs);
            } else if (sql.contains("FROM mc_stock_item")) {
                Mockito.when(rs.getObject("id", UUID.class)).thenReturn(itemId);
                Mockito.when(rs.getString("name")).thenReturn("Apex Valve");
                Mockito.when(rs.getString("sku_code")).thenReturn("VAL-01");
                Mockito.when(rs.getString("hsn_sac_code")).thenReturn("8481");
                handler.processRow(rs);
            } else if (sql.contains("FROM mc_journal")) {
                Mockito.when(rs.getObject("id", UUID.class)).thenReturn(voucherId);
                Mockito.when(rs.getString("vch_type")).thenReturn("Sales");
                Mockito.when(rs.getString("voucher_number")).thenReturn("SAL/001");
                Mockito.when(rs.getObject("voucher_date")).thenReturn(LocalDate.of(2025, 5, 10));
                Mockito.when(rs.getString("supplier_invoice_no")).thenReturn(null);
                Mockito.when(rs.getString("narration")).thenReturn("Apex sale");
                Mockito.when(rs.getBigDecimal("total_debit")).thenReturn(new BigDecimal("11800.00"));
                handler.processRow(rs);
            } else if (sql.contains("FROM mc_bill_allocation")) {
                Mockito.when(rs.getObject("id", UUID.class)).thenReturn(billId);
                Mockito.when(rs.getObject("journal_id", UUID.class)).thenReturn(voucherId);
                Mockito.when(rs.getString("bill_name")).thenReturn("APEX-BILL-1");
                Mockito.when(rs.getString("party_name")).thenReturn("Apex Debtors");
                Mockito.when(rs.getBigDecimal("amount")).thenReturn(new BigDecimal("11800.00"));
                handler.processRow(rs);
            } else if (sql.contains("FROM mc_gst_registration")) {
                Mockito.when(rs.getObject("id", UUID.class)).thenReturn(gstRegId);
                Mockito.when(rs.getString("gstin")).thenReturn("33AABCA1234F1Z5");
                Mockito.when(rs.getString("registration_name")).thenReturn("Apex TN GST");
                Mockito.when(rs.getString("state_name")).thenReturn("Tamil Nadu");
                handler.processRow(rs);
            }
            return null;
        }).when(businessJdbc).query(
            ArgumentMatchers.anyString(),
            ArgumentMatchers.any(RowCallbackHandler.class),
            ArgumentMatchers.any(Object[].class)
        );

        SmartFindService service = new SmartFindService(rbacGuard, companyService, businessJdbc, txManager);
        ReportingDtos.SmartFindResponseDto response = service.search(principal, companyId, "Apex", "ACTIVE", 20);

        Assertions.assertThat(response.results()).hasSize(6);
        Assertions.assertThat(response.results())
            .extracting(ReportingDtos.SmartFindHitDto::entityType, ReportingDtos.SmartFindHitDto::route)
            .containsExactly(
                Assertions.tuple("LEDGER", "/app/masters/ledgers"),
                Assertions.tuple("ACCOUNT_GROUP", "/app/masters/groups"),
                Assertions.tuple("STOCK_ITEM", "/app/inventory/stock-items"),
                Assertions.tuple("VOUCHER", "/app/vouchers/" + voucherId),
                Assertions.tuple("BILL_ALLOCATION", "/app/vouchers/" + voucherId),
                Assertions.tuple("GST_REGISTRATION", "/app/statutory/gst-registrations")
            );
    }

    private static final class NoOpTransactionManager implements PlatformTransactionManager {

        @Override
        public TransactionStatus getTransaction(TransactionDefinition definition) {
            return new SimpleTransactionStatus();
        }

        @Override
        public void commit(TransactionStatus status) {
            // No-op for pure unit tests
        }

        @Override
        public void rollback(TransactionStatus status) {
            // No-op for pure unit tests
        }
    }
}
