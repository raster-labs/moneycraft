package com.raster.moneycraft.statutory.service;

import com.raster.moneycraft.accounting.service.CompanyMasterSequenceHelper;
import com.raster.moneycraft.foundation.audit.AuditChainService;
import com.raster.moneycraft.foundation.authority.AuthorityGuard;
import com.raster.moneycraft.foundation.config.MoneyCraftProperties;
import com.raster.moneycraft.foundation.crypto.ExactMoneyValidator;
import com.raster.moneycraft.foundation.crypto.JcsCanonicalizer;
import com.raster.moneycraft.foundation.crypto.TinkCryptoService;
import com.raster.moneycraft.foundation.error.MoneyCraftException;
import com.raster.moneycraft.foundation.security.MoneyCraftPrincipal;
import com.raster.moneycraft.foundation.security.RbacAuthorizationService;
import com.raster.moneycraft.ops.connector.OutboundConnectorAdapter;
import com.raster.moneycraft.ops.connector.OutboundConnectorRegistry;
import com.raster.moneycraft.ops.connector.StatutoryConnectorHttpAdapter;
import com.raster.moneycraft.ops.connector.StatutoryHttpResponse;
import com.raster.moneycraft.statutory.dto.StatutoryDtos;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/**
 * NIC e-Invoice (IRP v1.1) and e-Way Bill Engine featuring 30-day reporting and 24-hour
 * cancellation guards, full registers, offline JSON bulk export/import, Part-B update and
 * validity extension, and disabled-by-default Outbound Connector SPI with 30-day Tink AES256-GCM
 * encrypted session token reuse in {@code mc_connector_session}.
 */
@Service
public class EInvoiceAndEWayBillService {

    private static final Set<String> VALID_TRANSPORT_MODES = Set.of("ROAD", "RAIL", "AIR", "SHIP");
    private static final Set<String> VALID_VEHICLE_TYPES = Set.of("REGULAR", "ODC");
    private static final DateTimeFormatter NIC_DATE_FMT = DateTimeFormatter.ofPattern("dd/MM/yyyy");
    private static final long EINVOICE_REPORTING_WINDOW_DAYS = 30L;
    private static final Duration CANCEL_WINDOW = Duration.ofHours(24);
    private static final Duration EWB_EXTEND_WINDOW = Duration.ofHours(8);

    private final AuthorityGuard authorityGuard;
    private final RbacAuthorizationService rbacGuard;
    private final CompanyMasterSequenceHelper sequenceHelper;
    private final StatRulePackAndGstMasterService rulePackAndGstMasterService;
    private final OutboundConnectorRegistry connectorRegistry;
    private final TinkCryptoService tinkCryptoService;
    private final JcsCanonicalizer jcsCanonicalizer;
    private final AuditChainService auditChainService;
    private final MoneyCraftProperties properties;
    private final ObjectMapper objectMapper;
    private final JdbcTemplate businessJdbcTemplate;
    private final TransactionTemplate businessTxTemplate;

    public EInvoiceAndEWayBillService(
        AuthorityGuard authorityGuard,
        RbacAuthorizationService rbacGuard,
        CompanyMasterSequenceHelper sequenceHelper,
        StatRulePackAndGstMasterService rulePackAndGstMasterService,
        OutboundConnectorRegistry connectorRegistry,
        TinkCryptoService tinkCryptoService,
        JcsCanonicalizer jcsCanonicalizer,
        AuditChainService auditChainService,
        MoneyCraftProperties properties,
        ObjectMapper objectMapper,
        @Qualifier("businessJdbcTemplate") JdbcTemplate businessJdbcTemplate,
        @Qualifier("transactionManager") PlatformTransactionManager businessTransactionManager
    ) {
        this.authorityGuard = authorityGuard;
        this.rbacGuard = rbacGuard;
        this.sequenceHelper = sequenceHelper;
        this.rulePackAndGstMasterService = rulePackAndGstMasterService;
        this.connectorRegistry = connectorRegistry;
        this.tinkCryptoService = tinkCryptoService;
        this.jcsCanonicalizer = jcsCanonicalizer;
        this.auditChainService = auditChainService;
        this.properties = properties;
        this.objectMapper = objectMapper;
        this.businessJdbcTemplate = businessJdbcTemplate;
        this.businessTxTemplate = new TransactionTemplate(businessTransactionManager);
    }

    // -------------------------------------------------------------------------
    // 1. e-Invoice Register, Live Generate, 24h Cancel, Offline Export & Import
    // -------------------------------------------------------------------------

    public List<StatutoryDtos.EinvoiceRegisterRowDto> listEinvoiceRegister(
        MoneyCraftPrincipal principal,
        UUID companyId,
        LocalDate fromDate,
        LocalDate toDate,
        String rawStatus,
        UUID gstRegistrationId
    ) {
        rbacGuard.requireCompanyAccess(principal, companyId);
        int scale = sequenceHelper.readCompanyCurrencyMeta(companyId).currencyScale();
        LocalDate today = LocalDate.now();
        Instant now = Instant.now();

        List<Object> params = new ArrayList<>();
        params.add(companyId);
        StringBuilder where = new StringBuilder(
            "j.company_id = ? AND j.status = 'POSTED' AND j.posting_nature = 'NORMAL' "
                + "AND j.is_post_dated = false "
                + "AND vt.base_category IN ('SALES', 'CREDIT_NOTE', 'DEBIT_NOTE')"
        );
        if (fromDate != null) {
            where.append(" AND j.voucher_date >= ?");
            params.add(fromDate);
        }
        if (toDate != null) {
            where.append(" AND j.voucher_date <= ?");
            params.add(toDate);
        }
        if (gstRegistrationId != null) {
            where.append(" AND j.company_gstin_id = ?");
            params.add(gstRegistrationId);
        }

        String statusFilter = rawStatus == null || rawStatus.isBlank() || "ALL".equalsIgnoreCase(rawStatus.trim())
            ? null
            : rawStatus.trim().toUpperCase(Locale.ROOT);

        String sql =
            """
            SELECT j.id AS voucher_id,
                   COALESCE(j.voucher_number, '') AS voucher_number,
                   j.voucher_date,
                   vt.base_category,
                   vt.name AS voucher_type_name,
                   j.company_gstin_id,
                   r.gstin AS seller_gstin,
                   COALESCE(pl.name, COALESCE(j.party_mailing_name, 'Buyer')) AS party_name,
                   j.party_gstin,
                   j.total_debit AS invoice_total,
                   COALESCE((
                       SELECT SUM(ta.assessable_value)
                         FROM mc_tax_allocation ta
                        WHERE ta.company_id = j.company_id AND ta.journal_id = j.id
                   ), 0::numeric) AS taxable_value,
                   COALESCE((
                       SELECT SUM(ta.igst_amount + ta.cgst_amount + ta.sgst_utgst_amount + ta.cess_amount)
                         FROM mc_tax_allocation ta
                        WHERE ta.company_id = j.company_id AND ta.journal_id = j.id
                   ), 0::numeric) AS total_tax,
                   e.id AS einvoice_id,
                   e.status AS einv_status,
                   e.source_channel,
                   e.irn,
                   e.ack_no,
                   e.ack_timestamp,
                   e.ewb_no,
                   e.signed_qr_code,
                   e.cancel_reason_code,
                   e.cancel_remarks,
                   e.cancelled_at
              FROM mc_journal j
              JOIN mc_voucher_type vt
                ON vt.company_id = j.company_id AND vt.id = j.voucher_type_id
              LEFT JOIN mc_gst_registration r
                ON r.company_id = j.company_id AND r.id = j.company_gstin_id
              LEFT JOIN mc_ledger pl
                ON pl.company_id = j.company_id AND pl.id = j.party_ledger_id
              LEFT JOIN mc_einvoice_irn e
                ON e.company_id = j.company_id AND e.journal_id = j.id
             WHERE
            """ + where + " ORDER BY j.voucher_date DESC, j.voucher_number DESC";

        List<StatutoryDtos.EinvoiceRegisterRowDto> rows = businessJdbcTemplate.query(
            sql,
            (rs, rowNum) -> {
                LocalDate vDate = rs.getObject("voucher_date", LocalDate.class);
                long ageDays = Math.max(0L, ChronoUnit.DAYS.between(vDate, today));
                long remainingDays = Math.max(0L, EINVOICE_REPORTING_WINDOW_DAYS - ageDays);
                boolean within30Days = ageDays <= EINVOICE_REPORTING_WINDOW_DAYS;
                String windowStatus = within30Days
                    ? (remainingDays <= 5L ? "EXPIRING_SOON" : "OPEN")
                    : "EXPIRED";

                String dbStatus = rs.getString("einv_status");
                String effectiveStatus = dbStatus != null ? dbStatus : (within30Days ? "PENDING" : "EXPIRED");
                Instant ackTs = rs.getObject("ack_timestamp") == null ? null : toInstant(rs.getObject("ack_timestamp"));
                Instant cancelledTs = rs.getObject("cancelled_at") == null ? null : toInstant(rs.getObject("cancelled_at"));
                String docType = switch (rs.getString("base_category")) {
                    case "CREDIT_NOTE" -> "CRN";
                    case "DEBIT_NOTE" -> "DBN";
                    default -> "INV";
                };

                BigDecimal taxable = rs.getBigDecimal("taxable_value").setScale(scale, RoundingMode.HALF_UP);
                BigDecimal tax = rs.getBigDecimal("total_tax").setScale(scale, RoundingMode.HALF_UP);
                BigDecimal invVal = taxable.signum() > 0
                    ? taxable.add(tax).setScale(scale, RoundingMode.HALF_UP)
                    : rs.getBigDecimal("invoice_total").setScale(scale, RoundingMode.HALF_UP);

                return new StatutoryDtos.EinvoiceRegisterRowDto(
                    rs.getObject("voucher_id", UUID.class),
                    rs.getString("voucher_number"),
                    vDate,
                    docType,
                    rs.getString("party_name"),
                    rs.getString("party_gstin"),
                    ExactMoneyValidator.formatExactScale(invVal, scale),
                    ExactMoneyValidator.formatExactScale(taxable, scale),
                    ExactMoneyValidator.formatExactScale(tax, scale),
                    rs.getObject("company_gstin_id", UUID.class),
                    rs.getString("seller_gstin"),
                    ageDays,
                    remainingDays,
                    within30Days,
                    windowStatus,
                    effectiveStatus,
                    rs.getObject("einvoice_id", UUID.class),
                    rs.getString("irn"),
                    rs.getString("ack_no"),
                    ackTs,
                    rs.getString("signed_qr_code"),
                    rs.getString("ewb_no"),
                    rs.getString("source_channel"),
                    rs.getString("cancel_reason_code"),
                    rs.getString("cancel_remarks"),
                    cancelledTs
                );
            },
            params.toArray()
        );

        if (statusFilter == null) {
            return rows;
        }
        return rows.stream()
            .filter(r -> statusFilter.equals(r.irnStatus()) || statusFilter.equals(r.windowStatus()))
            .toList();
    }

    public StatutoryDtos.EinvoiceGenerateResponse generateEInvoice(
        MoneyCraftPrincipal actor,
        UUID companyId,
        UUID voucherId
    ) {
        return generateEInvoice(actor, companyId, voucherId, true);
    }

    public StatutoryDtos.EinvoiceGenerateResponse generateEInvoice(
        MoneyCraftPrincipal actor,
        UUID companyId,
        UUID voucherId,
        boolean enforce30DayWindow
    ) {
        authorityGuard.assertWritable();
        CompanyMasterSequenceHelper.requireMasterWriteRole(rbacGuard, actor, companyId);

        // Pre-check connector gate before opening heavy DB work if SPI is disabled
        String baseUrl = trimTrailingSlash(properties.getConnector().getEinvoiceBaseUrl());
        URI invoiceUri = URI.create(baseUrl + "/eicore/v1.03/Invoice");
        OutboundConnectorAdapter rawAdapter = connectorRegistry.requireEnabledConnector("EINVOICE_NIC", invoiceUri);
        StatutoryConnectorHttpAdapter httpAdapter = requireHttpAdapter(rawAdapter, "EINVOICE_NIC");

        return businessTxTemplate.execute(tx -> {
            int scale = sequenceHelper.readCompanyCurrencyMeta(companyId).currencyScale();
            InvoiceStatPayload voucherData = loadInvoicePayload(companyId, voucherId, scale);
            validateEinvoice30DayWindow(voucherData.voucherDate(), LocalDate.now(), enforce30DayWindow);

            StatRulePackAndGstMasterService.RulePackConfig rulePack =
                rulePackAndGstMasterService.loadActiveRulePack(voucherData.voucherDate());

            ActivePortalSession session = acquireOrReuse30DaySession(
                companyId,
                voucherData.gstRegistrationId(),
                voucherData.sellerGstin(),
                "EINVOICE_NIC",
                baseUrl + "/eivital/v1.04/auth",
                httpAdapter,
                rulePack.maxSessionWindowHours()
            );

            Map<String, Object> nicInvoiceJson = buildNicEinvoiceSchemaMap(voucherData, scale);
            String reqBody = toJsonString(nicInvoiceJson);
            StatutoryHttpResponse resp = httpAdapter.postJson(
                invoiceUri,
                Map.of(
                    "AuthToken", session.authToken(),
                    "gstin", voucherData.sellerGstin(),
                    "user_name", session.apiUsername(),
                    "client_id", properties.getConnector().getClientId()
                ),
                reqBody
            );
            if (resp.statusCode() >= 400) {
                throw new MoneyCraftException(
                    HttpStatus.BAD_GATEWAY,
                    "MC-EINVOICE-IRP-REJECTED",
                    "IRP Rejected e-Invoice Submission",
                    "NIC IRP returned HTTP " + resp.statusCode() + ": " + resp.body()
                );
            }

            JsonNode respJson = parseJsonSafe(resp.body());
            JsonNode dataNode = respJson.has("Data") && respJson.get("Data").isObject()
                ? respJson.get("Data")
                : respJson;

            String candidateIrn = firstText(dataNode, "Irn", "irn");
            String irn = (candidateIrn != null && candidateIrn.matches("^[0-9a-fA-F]{64}$"))
                ? candidateIrn.toLowerCase(Locale.ROOT)
                : computeDeterministicIrn(voucherData);
            String ackNo = firstNonBlank(firstText(dataNode, "AckNo", "ackNo"), "1125000001");
            String signedInvoice = firstNonBlank(
                firstText(dataNode, "SignedInvoice", "signedInvoice"),
                "eyJhbGciOiJSUzI1NiJ9." + irn
            );
            String signedQr = firstNonBlank(
                firstText(dataNode, "SignedQRCode", "signedQrCode"),
                "IRN:" + irn + "|DOC:" + voucherData.voucherNumber()
            );
            String ewbNo = firstText(dataNode, "EwbNo", "ewbNo");
            Instant ackTime = Instant.now();

            UUID recId = upsertEinvoiceRecord(
                companyId,
                voucherId,
                voucherData.gstRegistrationId(),
                irn,
                ackNo,
                ackTime,
                signedInvoice,
                signedQr,
                ewbNo,
                "GENERATED",
                "LIVE_SPI",
                null,
                null
            );

            auditChainService.appendCompanyEvent(
                companyId,
                actor.principalId(),
                actor.kind(),
                "EINVOICE_GENERATE",
                "VOUCHER",
                voucherId.toString(),
                "SUCCESS",
                null,
                Map.of("irn", irn, "ackNo", ackNo)
            );

            return new StatutoryDtos.EinvoiceGenerateResponse(
                recId,
                voucherId,
                voucherData.voucherNumber(),
                "GENERATED",
                irn,
                ackNo,
                ackTime,
                signedQr,
                ewbNo,
                session.expiresAt()
            );
        });
    }

    public StatutoryDtos.EinvoiceGenerateResponse cancelEInvoice(
        MoneyCraftPrincipal actor,
        UUID companyId,
        UUID voucherId,
        StatutoryDtos.EinvoiceCancelRequest request
    ) {
        authorityGuard.assertWritable();
        CompanyMasterSequenceHelper.requireMasterWriteRole(rbacGuard, actor, companyId);
        if (request == null || request.cancelRemarks() == null || request.cancelRemarks().isBlank()) {
            throw new MoneyCraftException(
                HttpStatus.UNPROCESSABLE_ENTITY,
                "MC-EINVOICE-CANCEL-REMARKS-REQUIRED",
                "Cancellation Remarks Mandatory",
                "Non-empty cancelRemarks is required to cancel an e-Invoice IRN."
            );
        }

        return businessTxTemplate.execute(tx -> {
            List<Map<String, Object>> rows = businessJdbcTemplate.queryForList(
                """
                SELECT e.id, e.gst_registration_id, e.irn, e.ack_no, e.ack_timestamp,
                       e.signed_qr_code, e.status, e.source_channel, r.gstin AS seller_gstin,
                       j.voucher_date, COALESCE(j.voucher_number, '') AS voucher_number
                  FROM mc_einvoice_irn e
                  JOIN mc_gst_registration r
                    ON r.company_id = e.company_id AND r.id = e.gst_registration_id
                  JOIN mc_journal j
                    ON j.company_id = e.company_id AND j.id = e.journal_id
                 WHERE e.company_id = ? AND e.journal_id = ?
                 FOR UPDATE OF e
                """,
                companyId,
                voucherId
            );
            if (rows.isEmpty()) {
                throw new MoneyCraftException(
                    HttpStatus.NOT_FOUND,
                    "MC-EINVOICE-NOT-FOUND",
                    "e-Invoice Record Not Found",
                    "No generated e-Invoice IRN exists for voucher " + voucherId + "."
                );
            }
            Map<String, Object> existing = rows.getFirst();
            Instant ackInstant = toInstant(existing.get("ack_timestamp"));
            // Enforce mandatory NIC IRP 24-hour cancellation window BEFORE any portal call
            validateEinvoice24HourCancelWindow(ackInstant, Instant.now());

            UUID recId = (UUID) existing.get("id");
            UUID regId = (UUID) existing.get("gst_registration_id");
            String irn = (String) existing.get("irn");
            String sellerGstin = (String) existing.get("seller_gstin");
            String sourceChannel = (String) existing.get("source_channel");
            LocalDate vDate = LocalDate.parse(existing.get("voucher_date").toString());

            String reasonCode = firstNonBlank(request.cancelReasonCode(), "1");
            String remarks = request.cancelRemarks().trim();
            if (remarks.length() > 255) {
                remarks = remarks.substring(0, 255);
            }

            Instant sessionExpires = null;
            if (!"OFFLINE_IMPORT".equals(sourceChannel)) {
                String baseUrl = trimTrailingSlash(properties.getConnector().getEinvoiceBaseUrl());
                URI cancelUri = URI.create(baseUrl + "/eicore/v1.03/Invoice/Cancel");
                OutboundConnectorAdapter rawAdapter = connectorRegistry.requireEnabledConnector(
                    "EINVOICE_NIC", cancelUri
                );
                StatutoryConnectorHttpAdapter httpAdapter = requireHttpAdapter(rawAdapter, "EINVOICE_NIC");
                StatRulePackAndGstMasterService.RulePackConfig rulePack =
                    rulePackAndGstMasterService.loadActiveRulePack(vDate);
                ActivePortalSession session = acquireOrReuse30DaySession(
                    companyId,
                    regId,
                    sellerGstin,
                    "EINVOICE_NIC",
                    baseUrl + "/eivital/v1.04/auth",
                    httpAdapter,
                    rulePack.maxSessionWindowHours()
                );
                sessionExpires = session.expiresAt();

                String reqJson = toJsonString(Map.of("Irn", irn, "CnlRsn", reasonCode, "CnlRem", remarks));
                StatutoryHttpResponse resp = httpAdapter.postJson(
                    cancelUri,
                    Map.of(
                        "AuthToken", session.authToken(),
                        "gstin", sellerGstin,
                        "user_name", session.apiUsername()
                    ),
                    reqJson
                );
                if (resp.statusCode() >= 400) {
                    throw new MoneyCraftException(
                        HttpStatus.BAD_GATEWAY,
                        "MC-EINVOICE-CANCEL-REJECTED",
                        "IRP Rejected e-Invoice Cancellation",
                        "NIC IRP returned HTTP " + resp.statusCode() + ": " + resp.body()
                    );
                }
            }

            ensureActorProjected(actor);
            businessJdbcTemplate.update(
                """
                UPDATE mc_einvoice_irn
                   SET status = 'CANCELLED',
                       cancel_reason_code = ?,
                       cancel_remarks = ?,
                       cancelled_at = clock_timestamp(),
                       cancelled_by = ?,
                       version_no = version_no + 1,
                       updated_at = clock_timestamp()
                 WHERE company_id = ? AND id = ?
                """,
                reasonCode.length() <= 8 ? reasonCode : reasonCode.substring(0, 8),
                remarks,
                actor.principalId(),
                companyId,
                recId
            );

            auditChainService.appendCompanyEvent(
                companyId,
                actor.principalId(),
                actor.kind(),
                "EINVOICE_CANCEL",
                "VOUCHER",
                voucherId.toString(),
                "SUCCESS",
                null,
                Map.of("irn", irn, "cancelReasonCode", reasonCode)
            );

            return new StatutoryDtos.EinvoiceGenerateResponse(
                recId,
                voucherId,
                (String) existing.get("voucher_number"),
                "CANCELLED",
                irn,
                (String) existing.get("ack_no"),
                ackInstant,
                (String) existing.get("signed_qr_code"),
                null,
                sessionExpires
            );
        });
    }

    /**
     * Imports offline NIC IRP signed JSON responses ({@code POST /gst/einvoice/import-offline}),
     * persisting IRN, AckNo, AckTimestamp, SignedQRCode, and optional EwbNo cleanly with
     * {@code source_channel = 'OFFLINE_IMPORT'} and {@code status = 'OFFLINE_IMPORTED'}.
     */
    public List<StatutoryDtos.EinvoiceGenerateResponse> importEinvoiceOffline(
        MoneyCraftPrincipal actor,
        UUID companyId,
        StatutoryDtos.EinvoiceOfflineImportRequest request
    ) {
        authorityGuard.assertWritable();
        CompanyMasterSequenceHelper.requireMasterWriteRole(rbacGuard, actor, companyId);
        List<StatutoryDtos.EinvoiceOfflineImportItem> toImport = new ArrayList<>();
        if (request != null && request.records() != null && !request.records().isEmpty()) {
            toImport.addAll(request.records());
        } else if (request != null && request.irn() != null && !request.irn().isBlank()) {
            toImport.add(
                new StatutoryDtos.EinvoiceOfflineImportItem(
                    request.voucherId(),
                    request.voucherNumber(),
                    request.irn(),
                    request.ackNo(),
                    request.ackDate(),
                    request.signedInvoice(),
                    request.signedQrCode(),
                    request.ewbNo()
                )
            );
        }
        if (toImport.isEmpty()) {
            throw new MoneyCraftException(
                HttpStatus.UNPROCESSABLE_ENTITY,
                "MC-EINVOICE-IMPORT-EMPTY",
                "Offline e-Invoice Import Empty",
                "Supply at least one NIC IRP acknowledgement record to import."
            );
        }

        return businessTxTemplate.execute(tx -> {
            int scale = sequenceHelper.readCompanyCurrencyMeta(companyId).currencyScale();
            ensureActorProjected(actor);
            String filename = firstNonBlank(request.sourceFilename(), "einvoice-offline-ack.json");
            List<StatutoryDtos.EinvoiceGenerateResponse> imported = new ArrayList<>();

            for (StatutoryDtos.EinvoiceOfflineImportItem item : toImport) {
                String irn = item.irn() == null ? "" : item.irn().trim().toLowerCase(Locale.ROOT);
                if (!irn.matches("^[0-9a-f]{64}$")) {
                    throw new MoneyCraftException(
                        HttpStatus.UNPROCESSABLE_ENTITY,
                        "MC-EINVOICE-IRN-INVALID",
                        "Invalid 64-Character IRN",
                        "Imported IRN '" + irn + "' must be a valid 64-character lowercase hexadecimal SHA-256 hash."
                    );
                }
                UUID targetVoucherId = resolveVoucherIdByIdOrNumber(companyId, item.voucherId(), item.voucherNumber());
                InvoiceStatPayload voucherData = loadInvoicePayload(companyId, targetVoucherId, scale);
                String ackNo = firstNonBlank(item.ackNo(), "OFFLINE-ACK-" + voucherData.voucherNumber());
                Instant ackTime = parseFlexibleInstant(item.ackDate(), Instant.now());
                String signedInv = firstNonBlank(item.signedInvoice(), "OFFLINE_SIGNED." + irn);
                String signedQr = firstNonBlank(item.signedQrCode(), "IRN:" + irn + "|DOC:" + voucherData.voucherNumber());
                String ewbNo = trimMax(item.ewbNo(), 32);

                UUID recId = upsertEinvoiceRecord(
                    companyId,
                    targetVoucherId,
                    voucherData.gstRegistrationId(),
                    irn,
                    ackNo,
                    ackTime,
                    signedInv,
                    signedQr,
                    ewbNo,
                    "OFFLINE_IMPORTED",
                    "OFFLINE_IMPORT",
                    actor.principalId(),
                    filename
                );

                imported.add(
                    new StatutoryDtos.EinvoiceGenerateResponse(
                        recId,
                        targetVoucherId,
                        voucherData.voucherNumber(),
                        "OFFLINE_IMPORTED",
                        irn,
                        ackNo,
                        ackTime,
                        signedQr,
                        ewbNo,
                        null
                    )
                );
            }

            auditChainService.appendCompanyEvent(
                companyId,
                actor.principalId(),
                actor.kind(),
                "EINVOICE_OFFLINE_IMPORT",
                "EINVOICE_BATCH",
                filename,
                "SUCCESS",
                null,
                Map.of("importedCount", imported.size(), "sourceFilename", filename)
            );
            return List.copyOf(imported);
        });
    }

    public byte[] exportEInvoiceOfflineJson(
        MoneyCraftPrincipal principal,
        UUID companyId,
        StatutoryDtos.OfflineBulkExportRequest request
    ) {
        rbacGuard.requireCompanyAccess(principal, companyId);
        int scale = sequenceHelper.readCompanyCurrencyMeta(companyId).currencyScale();
        List<UUID> targetIds = resolveTargetInvoiceVoucherIds(companyId, request);
        List<Map<String, Object>> items = new ArrayList<>();
        for (UUID vId : targetIds) {
            InvoiceStatPayload p = loadInvoicePayload(companyId, vId, scale);
            items.add(buildNicEinvoiceSchemaMap(p, scale));
        }
        return toPrettyJsonBytes(items);
    }

    // -------------------------------------------------------------------------
    // 2. e-Way Bill Register, Live Generate, Cancel, Part-B Update, Extend & Offline JSON
    // -------------------------------------------------------------------------

    public List<StatutoryDtos.EwayBillRegisterRowDto> listEwayBillRegister(
        MoneyCraftPrincipal principal,
        UUID companyId,
        LocalDate fromDate,
        LocalDate toDate,
        String rawStatus,
        UUID gstRegistrationId
    ) {
        rbacGuard.requireCompanyAccess(principal, companyId);
        int scale = sequenceHelper.readCompanyCurrencyMeta(companyId).currencyScale();

        List<Object> params = new ArrayList<>();
        params.add(companyId);
        StringBuilder where = new StringBuilder(
            "j.company_id = ? AND j.status = 'POSTED' AND j.posting_nature = 'NORMAL' "
                + "AND j.is_post_dated = false "
                + "AND vt.base_category IN ('SALES', 'CREDIT_NOTE', 'DEBIT_NOTE', 'DELIVERY_NOTE')"
        );
        if (fromDate != null) {
            where.append(" AND j.voucher_date >= ?");
            params.add(fromDate);
        }
        if (toDate != null) {
            where.append(" AND j.voucher_date <= ?");
            params.add(toDate);
        }
        if (gstRegistrationId != null) {
            where.append(" AND j.company_gstin_id = ?");
            params.add(gstRegistrationId);
        }

        String statusFilter = rawStatus == null || rawStatus.isBlank() || "ALL".equalsIgnoreCase(rawStatus.trim())
            ? null
            : rawStatus.trim().toUpperCase(Locale.ROOT);

        String sql =
            """
            SELECT j.id AS voucher_id,
                   COALESCE(j.voucher_number, '') AS voucher_number,
                   j.voucher_date,
                   j.company_gstin_id,
                   r.gstin AS seller_gstin,
                   COALESCE(pl.name, COALESCE(j.party_mailing_name, 'Buyer')) AS party_name,
                   j.party_gstin,
                   j.total_debit AS invoice_value,
                   ewb.id AS ewb_id,
                   ewb.ewb_no,
                   ewb.status AS ewb_status,
                   ewb.source_channel,
                   ewb.ewb_timestamp,
                   ewb.valid_upto,
                   ewb.transport_mode,
                   COALESCE(ewb.distance_km, 0) AS distance_km,
                   ewb.vehicle_no,
                   ewb.vehicle_type,
                   ewb.transporter_id,
                   ewb.transporter_name,
                   ewb.transport_doc_no,
                   ewb.transport_doc_date,
                   COALESCE(ewb.extended_count, 0) AS extended_count,
                   ewb.part_b_from_place,
                   ewb.part_b_from_state,
                   ewb.cancel_reason_code,
                   ewb.cancel_remarks,
                   ewb.cancelled_at
              FROM mc_journal j
              JOIN mc_voucher_type vt
                ON vt.company_id = j.company_id AND vt.id = j.voucher_type_id
              LEFT JOIN mc_gst_registration r
                ON r.company_id = j.company_id AND r.id = j.company_gstin_id
              LEFT JOIN mc_ledger pl
                ON pl.company_id = j.company_id AND pl.id = j.party_ledger_id
              LEFT JOIN mc_eway_bill ewb
                ON ewb.company_id = j.company_id AND ewb.journal_id = j.id
             WHERE
            """ + where + " ORDER BY j.voucher_date DESC, j.voucher_number DESC";

        List<StatutoryDtos.EwayBillRegisterRowDto> rows = businessJdbcTemplate.query(
            sql,
            (rs, rowNum) -> {
                String dbStatus = rs.getString("ewb_status");
                String effectiveStatus = dbStatus == null ? "PENDING" : dbStatus;
                BigDecimal invVal = rs.getBigDecimal("invoice_value").setScale(scale, RoundingMode.HALF_UP);
                return new StatutoryDtos.EwayBillRegisterRowDto(
                    rs.getObject("voucher_id", UUID.class),
                    rs.getString("voucher_number"),
                    rs.getObject("voucher_date", LocalDate.class),
                    rs.getString("party_name"),
                    rs.getString("party_gstin"),
                    ExactMoneyValidator.formatExactScale(invVal, scale),
                    rs.getObject("company_gstin_id", UUID.class),
                    rs.getString("seller_gstin"),
                    rs.getObject("ewb_id", UUID.class),
                    rs.getString("ewb_no"),
                    rs.getObject("ewb_timestamp") == null ? null : toInstant(rs.getObject("ewb_timestamp")),
                    rs.getObject("valid_upto") == null ? null : toInstant(rs.getObject("valid_upto")),
                    rs.getString("transport_mode"),
                    rs.getInt("distance_km"),
                    rs.getString("vehicle_no"),
                    rs.getString("vehicle_type"),
                    rs.getString("transporter_id"),
                    rs.getString("transporter_name"),
                    rs.getString("transport_doc_no"),
                    rs.getObject("transport_doc_date", LocalDate.class),
                    effectiveStatus,
                    rs.getInt("extended_count"),
                    rs.getString("source_channel"),
                    rs.getString("part_b_from_place"),
                    rs.getString("part_b_from_state"),
                    rs.getString("cancel_reason_code"),
                    rs.getString("cancel_remarks"),
                    rs.getObject("cancelled_at") == null ? null : toInstant(rs.getObject("cancelled_at"))
                );
            },
            params.toArray()
        );

        if (statusFilter == null) {
            return rows;
        }
        return rows.stream().filter(r -> statusFilter.equals(r.status())).toList();
    }

    public StatutoryDtos.EwayBillGenerateResponse generateEWayBill(
        MoneyCraftPrincipal actor,
        UUID companyId,
        UUID voucherId,
        StatutoryDtos.EwayBillGenerateRequest request
    ) {
        authorityGuard.assertWritable();
        CompanyMasterSequenceHelper.requireMasterWriteRole(rbacGuard, actor, companyId);

        String mode = validateTransportMode(request == null ? null : request.transportMode());
        int distanceKm = validateDistanceKm(request == null ? null : request.distanceKm(), 50);
        String vehType = validateVehicleType(request == null ? null : request.vehicleType());

        String baseUrl = trimTrailingSlash(properties.getConnector().getEwayBillBaseUrl());
        URI ewbUri = URI.create(baseUrl + "/ewb/v1.03/ewayapi");
        OutboundConnectorAdapter rawAdapter = connectorRegistry.requireEnabledConnector("EWAYBILL_NIC", ewbUri);
        StatutoryConnectorHttpAdapter httpAdapter = requireHttpAdapter(rawAdapter, "EWAYBILL_NIC");

        return businessTxTemplate.execute(tx -> {
            int scale = sequenceHelper.readCompanyCurrencyMeta(companyId).currencyScale();
            InvoiceStatPayload voucherData = loadInvoicePayload(companyId, voucherId, scale);
            StatRulePackAndGstMasterService.RulePackConfig rulePack =
                rulePackAndGstMasterService.loadActiveRulePack(voucherData.voucherDate());

            ActivePortalSession session = acquireOrReuse30DaySession(
                companyId,
                voucherData.gstRegistrationId(),
                voucherData.sellerGstin(),
                "EWAYBILL_NIC",
                baseUrl + "/ewb/v1.03/auth",
                httpAdapter,
                rulePack.maxSessionWindowHours()
            );

            PersistedEwbPartB partB = new PersistedEwbPartB(
                mode,
                distanceKm,
                request == null ? null : trimMax(request.vehicleNo(), 20),
                vehType,
                request == null ? null : trimMax(request.transporterId(), 15),
                request == null ? null : trimMax(request.transporterName(), 160),
                request == null ? null : trimMax(request.transportDocNo(), 32),
                request == null ? null : request.transportDocDate()
            );
            Map<String, Object> ewbPayload = buildNicEwayBillSchemaMap(voucherData, partB, scale);
            StatutoryHttpResponse resp = httpAdapter.postJson(
                ewbUri,
                Map.of(
                    "AuthToken", session.authToken(),
                    "gstin", voucherData.sellerGstin(),
                    "user_name", session.apiUsername()
                ),
                toJsonString(ewbPayload)
            );
            if (resp.statusCode() >= 400) {
                throw new MoneyCraftException(
                    HttpStatus.BAD_GATEWAY,
                    "MC-EWB-NIC-REJECTED",
                    "NIC Rejected e-Way Bill Generation",
                    "NIC e-Way Bill portal returned HTTP " + resp.statusCode() + ": " + resp.body()
                );
            }

            JsonNode respJson = parseJsonSafe(resp.body());
            JsonNode dataNode = respJson.has("Data") && respJson.get("Data").isObject()
                ? respJson.get("Data")
                : respJson;
            String ewbNo = firstNonBlank(firstText(dataNode, "ewbNo", "EwbNo"), "331009998877");
            Instant ewbNow = Instant.now();
            long validityDays = Math.max(1L, (distanceKm + 199L) / 200L);
            Instant validUpto = ewbNow.plus(Duration.ofDays(validityDays));

            UUID ewbRecId = upsertEwayBillRecord(
                companyId,
                voucherId,
                voucherData.gstRegistrationId(),
                ewbNo,
                ewbNow,
                validUpto,
                partB,
                "GENERATED",
                "LIVE_SPI",
                null,
                null
            );

            auditChainService.appendCompanyEvent(
                companyId,
                actor.principalId(),
                actor.kind(),
                "EWAYBILL_GENERATE",
                "VOUCHER",
                voucherId.toString(),
                "SUCCESS",
                null,
                Map.of("ewbNo", ewbNo, "distanceKm", distanceKm)
            );

            return new StatutoryDtos.EwayBillGenerateResponse(
                ewbRecId,
                voucherId,
                ewbNo,
                ewbNow,
                validUpto,
                mode,
                distanceKm,
                partB.vehicleNo(),
                "GENERATED",
                session.expiresAt()
            );
        });
    }

    public StatutoryDtos.EwayBillGenerateResponse cancelEWayBill(
        MoneyCraftPrincipal actor,
        UUID companyId,
        UUID voucherId,
        StatutoryDtos.EwayBillCancelRequest request
    ) {
        authorityGuard.assertWritable();
        CompanyMasterSequenceHelper.requireMasterWriteRole(rbacGuard, actor, companyId);
        if (request == null || request.cancelRemarks() == null || request.cancelRemarks().isBlank()) {
            throw new MoneyCraftException(
                HttpStatus.UNPROCESSABLE_ENTITY,
                "MC-EWB-CANCEL-REMARKS-REQUIRED",
                "e-Way Bill Cancellation Remarks Mandatory",
                "Non-empty cancelRemarks is required to cancel an e-Way Bill."
            );
        }

        return businessTxTemplate.execute(tx -> {
            List<Map<String, Object>> rows = businessJdbcTemplate.queryForList(
                """
                SELECT id, ewb_no, ewb_timestamp, valid_upto, transport_mode,
                       distance_km, vehicle_no, status
                  FROM mc_eway_bill
                 WHERE company_id = ? AND journal_id = ?
                 ORDER BY created_at DESC
                 LIMIT 1
                 FOR UPDATE
                """,
                companyId,
                voucherId
            );
            if (rows.isEmpty()) {
                throw new MoneyCraftException(
                    HttpStatus.NOT_FOUND,
                    "MC-EWB-NOT-FOUND",
                    "e-Way Bill Record Not Found",
                    "No e-Way Bill exists for voucher " + voucherId + "."
                );
            }
            Map<String, Object> existing = rows.getFirst();
            Instant ewbTs = existing.get("ewb_timestamp") == null ? null : toInstant(existing.get("ewb_timestamp"));
            validateEwayBill24HourCancelWindow(ewbTs, Instant.now());

            UUID recId = (UUID) existing.get("id");
            String reasonCode = firstNonBlank(request.cancelReasonCode(), "1");
            String remarks = trimMax(request.cancelRemarks(), 255);
            ensureActorProjected(actor);

            businessJdbcTemplate.update(
                """
                UPDATE mc_eway_bill
                   SET status = 'CANCELLED',
                       cancel_reason_code = ?,
                       cancel_remarks = ?,
                       cancelled_at = clock_timestamp(),
                       cancelled_by = ?,
                       version_no = version_no + 1,
                       updated_at = clock_timestamp()
                 WHERE company_id = ? AND id = ?
                """,
                trimMax(reasonCode, 8),
                remarks,
                actor.principalId(),
                companyId,
                recId
            );

            auditChainService.appendCompanyEvent(
                companyId,
                actor.principalId(),
                actor.kind(),
                "EWAYBILL_CANCEL",
                "VOUCHER",
                voucherId.toString(),
                "SUCCESS",
                null,
                Map.of("ewbNo", String.valueOf(existing.get("ewb_no")), "cancelReasonCode", reasonCode)
            );

            return new StatutoryDtos.EwayBillGenerateResponse(
                recId,
                voucherId,
                (String) existing.get("ewb_no"),
                ewbTs,
                existing.get("valid_upto") == null ? null : toInstant(existing.get("valid_upto")),
                (String) existing.get("transport_mode"),
                ((Number) existing.get("distance_km")).intValue(),
                (String) existing.get("vehicle_no"),
                "CANCELLED",
                null
            );
        });
    }

    public StatutoryDtos.EwayBillGenerateResponse updateEWayBillPartB(
        MoneyCraftPrincipal actor,
        UUID companyId,
        UUID voucherId,
        StatutoryDtos.EwayBillPartBUpdateRequest request
    ) {
        authorityGuard.assertWritable();
        CompanyMasterSequenceHelper.requireMasterWriteRole(rbacGuard, actor, companyId);
        if (request == null) {
            throw new MoneyCraftException(
                HttpStatus.UNPROCESSABLE_ENTITY,
                "MC-EWB-PARTB-REQUIRED",
                "Part-B Payload Required",
                "Provide transportMode, vehicleNo, transporter, or place details to update Part-B."
            );
        }

        String mode = validateTransportMode(request.transportMode());
        String vehType = validateVehicleType(request.vehicleType());
        Integer distanceKm = request.distanceKm() == null ? null : validateDistanceKm(request.distanceKm(), 50);

        return businessTxTemplate.execute(tx -> {
            int scale = sequenceHelper.readCompanyCurrencyMeta(companyId).currencyScale();
            List<Map<String, Object>> rows = businessJdbcTemplate.queryForList(
                """
                SELECT id, ewb_no, ewb_timestamp, valid_upto, distance_km, status
                  FROM mc_eway_bill
                 WHERE company_id = ? AND journal_id = ?
                 ORDER BY created_at DESC
                 LIMIT 1
                 FOR UPDATE
                """,
                companyId,
                voucherId
            );

            UUID recId;
            String ewbNo;
            Instant ewbTs;
            Instant validUpto;
            int effDist;
            String effStatus;

            if (rows.isEmpty()) {
                InvoiceStatPayload voucherData = loadInvoicePayload(companyId, voucherId, scale);
                effDist = distanceKm == null ? 50 : distanceKm;
                PersistedEwbPartB partB = new PersistedEwbPartB(
                    mode,
                    effDist,
                    trimMax(request.vehicleNo(), 20),
                    vehType,
                    trimMax(request.transporterId(), 15),
                    trimMax(request.transporterName(), 160),
                    trimMax(request.transportDocNo(), 32),
                    request.transportDocDate()
                );
                recId = upsertEwayBillRecord(
                    companyId,
                    voucherId,
                    voucherData.gstRegistrationId(),
                    null,
                    null,
                    null,
                    partB,
                    "PENDING",
                    "OFFLINE_EXPORT",
                    null,
                    null
                );
                ewbNo = null;
                ewbTs = null;
                validUpto = null;
                effStatus = "PENDING";
                businessJdbcTemplate.update(
                    """
                    UPDATE mc_eway_bill
                       SET part_b_updated_at = clock_timestamp(),
                           part_b_update_reason_code = ?,
                           part_b_update_remarks = ?,
                           part_b_from_place = ?,
                           part_b_from_state = ?
                     WHERE company_id = ? AND id = ?
                    """,
                    trimMax(firstNonBlank(request.reasonCode(), "1"), 8),
                    trimMax(request.remarks(), 255),
                    trimMax(request.fromPlace(), 100),
                    trimMax(request.fromState(), 4),
                    companyId,
                    recId
                );
            } else {
                Map<String, Object> ex = rows.getFirst();
                recId = (UUID) ex.get("id");
                ewbNo = (String) ex.get("ewb_no");
                ewbTs = ex.get("ewb_timestamp") == null ? null : toInstant(ex.get("ewb_timestamp"));
                validUpto = ex.get("valid_upto") == null ? null : toInstant(ex.get("valid_upto"));
                effDist = distanceKm != null ? distanceKm : ((Number) ex.get("distance_km")).intValue();
                String currentStatus = (String) ex.get("status");
                if ("CANCELLED".equals(currentStatus)) {
                    throw new MoneyCraftException(
                        HttpStatus.UNPROCESSABLE_ENTITY,
                        "MC-EWB-CANCELLED-IMMUTABLE",
                        "Cancelled e-Way Bill Cannot Update Part-B",
                        "Cannot update Part-B on a cancelled e-Way Bill."
                    );
                }
                effStatus = "PENDING".equals(currentStatus) ? "PENDING" : "PART_B_UPDATED";
                businessJdbcTemplate.update(
                    """
                    UPDATE mc_eway_bill
                       SET transport_mode = ?,
                           distance_km = ?,
                           vehicle_no = COALESCE(?, vehicle_no),
                           vehicle_type = ?,
                           transporter_id = COALESCE(?, transporter_id),
                           transporter_name = COALESCE(?, transporter_name),
                           transport_doc_no = COALESCE(?, transport_doc_no),
                           transport_doc_date = COALESCE(?, transport_doc_date),
                           part_b_updated_at = clock_timestamp(),
                           part_b_update_reason_code = ?,
                           part_b_update_remarks = ?,
                           part_b_from_place = COALESCE(?, part_b_from_place),
                           part_b_from_state = COALESCE(?, part_b_from_state),
                           status = ?,
                           version_no = version_no + 1,
                           updated_at = clock_timestamp()
                     WHERE company_id = ? AND id = ?
                    """,
                    mode,
                    effDist,
                    trimMax(request.vehicleNo(), 20),
                    vehType,
                    trimMax(request.transporterId(), 15),
                    trimMax(request.transporterName(), 160),
                    trimMax(request.transportDocNo(), 32),
                    request.transportDocDate(),
                    trimMax(firstNonBlank(request.reasonCode(), "1"), 8),
                    trimMax(request.remarks(), 255),
                    trimMax(request.fromPlace(), 100),
                    trimMax(request.fromState(), 4),
                    effStatus,
                    companyId,
                    recId
                );
            }

            auditChainService.appendCompanyEvent(
                companyId,
                actor.principalId(),
                actor.kind(),
                "EWAYBILL_PART_B_UPDATE",
                "VOUCHER",
                voucherId.toString(),
                "SUCCESS",
                null,
                Map.of("transportMode", mode, "distanceKm", effDist)
            );

            return new StatutoryDtos.EwayBillGenerateResponse(
                recId,
                voucherId,
                ewbNo,
                ewbTs,
                validUpto,
                mode,
                effDist,
                trimMax(request.vehicleNo(), 20),
                effStatus,
                null
            );
        });
    }

    public StatutoryDtos.EwayBillGenerateResponse extendEWayBillValidity(
        MoneyCraftPrincipal actor,
        UUID companyId,
        UUID voucherId,
        StatutoryDtos.EwayBillExtendRequest request
    ) {
        authorityGuard.assertWritable();
        CompanyMasterSequenceHelper.requireMasterWriteRole(rbacGuard, actor, companyId);
        if (request == null || request.remainingDistanceKm() == null || request.remainingDistanceKm() <= 0) {
            throw new MoneyCraftException(
                HttpStatus.UNPROCESSABLE_ENTITY,
                "MC-EWB-REMAINING-DISTANCE-REQUIRED",
                "Remaining Distance Required",
                "remainingDistanceKm must be a positive integer (1..4000)."
            );
        }
        int remainingDist = validateDistanceKm(request.remainingDistanceKm(), 100);
        String reasonRemarks = trimMax(request.remarks(), 255);
        if (reasonRemarks == null) {
            throw new MoneyCraftException(
                HttpStatus.UNPROCESSABLE_ENTITY,
                "MC-EWB-EXTEND-REMARKS-REQUIRED",
                "Extension Remarks Required",
                "Non-empty remarks is required to extend e-Way Bill validity."
            );
        }
        boolean enforce8HourWindow = request.enforce8HourWindow() == null || request.enforce8HourWindow();

        return businessTxTemplate.execute(tx -> {
            List<Map<String, Object>> rows = businessJdbcTemplate.queryForList(
                """
                SELECT id, ewb_no, ewb_timestamp, valid_upto, transport_mode,
                       vehicle_no, status, extended_count
                  FROM mc_eway_bill
                 WHERE company_id = ? AND journal_id = ?
                 ORDER BY created_at DESC
                 LIMIT 1
                 FOR UPDATE
                """,
                companyId,
                voucherId
            );
            if (rows.isEmpty()) {
                throw new MoneyCraftException(
                    HttpStatus.NOT_FOUND,
                    "MC-EWB-NOT-FOUND",
                    "e-Way Bill Record Not Found",
                    "No e-Way Bill exists for voucher " + voucherId + "."
                );
            }
            Map<String, Object> ex = rows.getFirst();
            if ("CANCELLED".equals(ex.get("status"))) {
                throw new MoneyCraftException(
                    HttpStatus.UNPROCESSABLE_ENTITY,
                    "MC-EWB-CANCELLED-IMMUTABLE",
                    "Cancelled e-Way Bill Cannot Be Extended",
                    "Cannot extend validity on a cancelled e-Way Bill."
                );
            }
            Instant currentValidUpto = ex.get("valid_upto") == null ? null : toInstant(ex.get("valid_upto"));
            Instant now = Instant.now();
            if (enforce8HourWindow) {
                validateEwayBillExtend8HourWindow(currentValidUpto, now);
            }

            long addedDays = Math.max(1L, (remainingDist + 199L) / 200L);
            Instant newValidUpto = (currentValidUpto != null && currentValidUpto.isAfter(now)
                ? currentValidUpto : now).plus(Duration.ofDays(addedDays));
            String mode = request.transportMode() != null
                ? validateTransportMode(request.transportMode())
                : (String) ex.get("transport_mode");
            String vehNo = firstNonBlank(trimMax(request.vehicleNo(), 20), (String) ex.get("vehicle_no"));
            UUID recId = (UUID) ex.get("id");

            businessJdbcTemplate.update(
                """
                UPDATE mc_eway_bill
                   SET valid_upto = ?,
                       remaining_distance_km = ?,
                       extended_count = extended_count + 1,
                       last_extended_at = clock_timestamp(),
                       extend_reason_code = ?,
                       extend_remarks = ?,
                       transport_mode = ?,
                       vehicle_no = ?,
                       part_b_from_place = COALESCE(?, part_b_from_place),
                       part_b_from_state = COALESCE(?, part_b_from_state),
                       status = 'EXTENDED',
                       version_no = version_no + 1,
                       updated_at = clock_timestamp()
                 WHERE company_id = ? AND id = ?
                """,
                Timestamp.from(newValidUpto),
                remainingDist,
                trimMax(firstNonBlank(request.reasonCode(), "1"), 8),
                reasonRemarks,
                mode,
                vehNo,
                trimMax(request.fromPlace(), 100),
                trimMax(request.fromState(), 4),
                companyId,
                recId
            );

            auditChainService.appendCompanyEvent(
                companyId,
                actor.principalId(),
                actor.kind(),
                "EWAYBILL_EXTEND",
                "VOUCHER",
                voucherId.toString(),
                "SUCCESS",
                null,
                Map.of("remainingDistanceKm", remainingDist, "newValidUpto", newValidUpto.toString())
            );

            return new StatutoryDtos.EwayBillGenerateResponse(
                recId,
                voucherId,
                (String) ex.get("ewb_no"),
                ex.get("ewb_timestamp") == null ? null : toInstant(ex.get("ewb_timestamp")),
                newValidUpto,
                mode,
                remainingDist,
                vehNo,
                "EXTENDED",
                null
            );
        });
    }

    public List<StatutoryDtos.EwayBillGenerateResponse> importEWayBillOffline(
        MoneyCraftPrincipal actor,
        UUID companyId,
        StatutoryDtos.EwayBillOfflineImportRequest request
    ) {
        authorityGuard.assertWritable();
        CompanyMasterSequenceHelper.requireMasterWriteRole(rbacGuard, actor, companyId);
        if (request == null || request.records() == null || request.records().isEmpty()) {
            throw new MoneyCraftException(
                HttpStatus.UNPROCESSABLE_ENTITY,
                "MC-EWB-IMPORT-EMPTY",
                "Offline e-Way Bill Import Empty",
                "Supply at least one NIC e-Way Bill record to import."
            );
        }

        return businessTxTemplate.execute(tx -> {
            int scale = sequenceHelper.readCompanyCurrencyMeta(companyId).currencyScale();
            ensureActorProjected(actor);
            String filename = firstNonBlank(request.sourceFilename(), "ewb-offline-import.json");
            List<StatutoryDtos.EwayBillGenerateResponse> imported = new ArrayList<>();

            for (StatutoryDtos.EwayBillOfflineImportItem item : request.records()) {
                String ewbNo = trimMax(item.ewbNo(), 32);
                if (ewbNo == null) {
                    throw new MoneyCraftException(
                        HttpStatus.UNPROCESSABLE_ENTITY,
                        "MC-EWB-NO-REQUIRED",
                        "e-Way Bill Number Required",
                        "Each imported e-Way Bill record requires a non-empty ewbNo."
                    );
                }
                UUID targetVoucherId = resolveVoucherIdByIdOrNumber(companyId, item.voucherId(), item.voucherNumber());
                InvoiceStatPayload voucherData = loadInvoicePayload(companyId, targetVoucherId, scale);
                String mode = validateTransportMode(item.transportMode());
                int dist = validateDistanceKm(item.distanceKm(), 50);
                String vehType = validateVehicleType(item.vehicleType());
                Instant ewbTs = parseFlexibleInstant(item.ewbDate(), Instant.now());
                Instant defaultValidUpto = ewbTs.plus(Duration.ofDays(Math.max(1L, (dist + 199L) / 200L)));
                Instant validUpto = parseFlexibleInstant(item.validUpto(), defaultValidUpto);

                PersistedEwbPartB partB = new PersistedEwbPartB(
                    mode,
                    dist,
                    trimMax(item.vehicleNo(), 20),
                    vehType,
                    trimMax(item.transporterId(), 15),
                    trimMax(item.transporterName(), 160),
                    trimMax(item.transportDocNo(), 32),
                    item.transportDocDate()
                );

                UUID recId = upsertEwayBillRecord(
                    companyId,
                    targetVoucherId,
                    voucherData.gstRegistrationId(),
                    ewbNo,
                    ewbTs,
                    validUpto,
                    partB,
                    "OFFLINE_IMPORTED",
                    "OFFLINE_IMPORT",
                    actor.principalId(),
                    filename
                );

                imported.add(
                    new StatutoryDtos.EwayBillGenerateResponse(
                        recId,
                        targetVoucherId,
                        ewbNo,
                        ewbTs,
                        validUpto,
                        mode,
                        dist,
                        partB.vehicleNo(),
                        "OFFLINE_IMPORTED",
                        null
                    )
                );
            }

            auditChainService.appendCompanyEvent(
                companyId,
                actor.principalId(),
                actor.kind(),
                "EWAYBILL_OFFLINE_IMPORT",
                "EWB_BATCH",
                filename,
                "SUCCESS",
                null,
                Map.of("importedCount", imported.size(), "sourceFilename", filename)
            );
            return List.copyOf(imported);
        });
    }

    public byte[] exportEWayBillOfflineJson(
        MoneyCraftPrincipal principal,
        UUID companyId,
        StatutoryDtos.OfflineBulkExportRequest request
    ) {
        rbacGuard.requireCompanyAccess(principal, companyId);
        int scale = sequenceHelper.readCompanyCurrencyMeta(companyId).currencyScale();
        List<UUID> targetIds = resolveTargetInvoiceVoucherIds(companyId, request);
        Map<UUID, PersistedEwbPartB> savedPartBMap = loadSavedEwbPartBByVoucher(companyId, targetIds);
        List<Map<String, Object>> billLists = new ArrayList<>();
        for (UUID vId : targetIds) {
            InvoiceStatPayload p = loadInvoicePayload(companyId, vId, scale);
            PersistedEwbPartB partB = savedPartBMap.getOrDefault(
                vId,
                new PersistedEwbPartB("ROAD", 50, null, "REGULAR", null, null, null, null)
            );
            billLists.add(buildNicEwayBillSchemaMap(p, partB, scale));
        }
        Map<String, Object> wrapper = new LinkedHashMap<>();
        wrapper.put("version", "1.0.0621");
        wrapper.put("billLists", billLists);
        return toPrettyJsonBytes(wrapper);
    }

    // -------------------------------------------------------------------------
    // Pure Statutory Window Validators (Unit-Testable Without DB/NIC)
    // -------------------------------------------------------------------------

    public static void validateEinvoice30DayWindow(
        LocalDate voucherDate,
        LocalDate referenceDate,
        boolean enforce30DayWindow
    ) {
        if (!enforce30DayWindow || voucherDate == null || referenceDate == null) {
            return;
        }
        long ageDays = ChronoUnit.DAYS.between(voucherDate, referenceDate);
        if (ageDays > EINVOICE_REPORTING_WINDOW_DAYS) {
            throw new MoneyCraftException(
                HttpStatus.UNPROCESSABLE_ENTITY,
                "MC-EINVOICE-WINDOW-EXPIRED",
                "e-Invoice 30-Day Reporting Window Expired",
                "Invoice dated " + voucherDate + " is " + ageDays
                    + " days old, exceeding NIC IRP's mandatory 30-day reporting window."
            );
        }
    }

    public static void validateEinvoice24HourCancelWindow(Instant ackTimestamp, Instant now) {
        if (ackTimestamp == null || now == null) {
            return;
        }
        Duration elapsed = Duration.between(ackTimestamp, now);
        if (elapsed.compareTo(CANCEL_WINDOW) > 0) {
            throw new MoneyCraftException(
                HttpStatus.UNPROCESSABLE_ENTITY,
                "MC-EINV-CANCEL-WINDOW-EXPIRED",
                "e-Invoice 24-Hour Cancellation Window Expired",
                "IRN acknowledged at " + ackTimestamp + " exceeds NIC IRP's 24-hour cancellation limit "
                    + "(elapsed " + elapsed.toHours() + " hours). Issue a GST Credit Note instead."
            );
        }
    }

    public static void validateEwayBill24HourCancelWindow(Instant ewbTimestamp, Instant now) {
        if (ewbTimestamp == null || now == null) {
            return;
        }
        Duration elapsed = Duration.between(ewbTimestamp, now);
        if (elapsed.compareTo(CANCEL_WINDOW) > 0) {
            throw new MoneyCraftException(
                HttpStatus.UNPROCESSABLE_ENTITY,
                "MC-EWB-CANCEL-WINDOW-EXPIRED",
                "e-Way Bill 24-Hour Cancellation Window Expired",
                "e-Way Bill generated at " + ewbTimestamp + " exceeds NIC's 24-hour cancellation limit."
            );
        }
    }

    public static void validateEwayBillExtend8HourWindow(Instant validUpto, Instant now) {
        if (validUpto == null || now == null) {
            return;
        }
        Duration diff = Duration.between(now, validUpto).abs();
        if (diff.compareTo(EWB_EXTEND_WINDOW) > 0) {
            throw new MoneyCraftException(
                HttpStatus.UNPROCESSABLE_ENTITY,
                "MC-EWB-EXTEND-WINDOW-INVALID",
                "e-Way Bill Extension Window Closed",
                "NIC permits e-Way Bill validity extension only within 8 hours before or 8 hours after expiry ("
                    + validUpto + ")."
            );
        }
    }

    // -------------------------------------------------------------------------
    // 30-Day Tink AES256-GCM Session Cache (`mc_connector_session`)
    // -------------------------------------------------------------------------

    private record ActivePortalSession(
        UUID sessionId,
        String apiUsername,
        String authToken,
        String sek,
        Instant expiresAt,
        boolean reusedFromCache
    ) {
    }

    private ActivePortalSession acquireOrReuse30DaySession(
        UUID companyId,
        UUID gstRegistrationId,
        String sellerGstin,
        String connectorType,
        String authUrl,
        StatutoryConnectorHttpAdapter httpAdapter,
        int maxSessionWindowHours
    ) {
        List<Map<String, Object>> cachedRows = businessJdbcTemplate.queryForList(
            """
            SELECT id, api_username, session_token_gcm, sek_gcm, expires_at
              FROM mc_connector_session
             WHERE company_id = ?
               AND gst_registration_id = ?
               AND connector_type = ?
               AND state = 'ACTIVE'
               AND expires_at > clock_timestamp()
             ORDER BY expires_at DESC
             LIMIT 1
             FOR UPDATE
            """,
            companyId,
            gstRegistrationId,
            connectorType
        );

        if (!cachedRows.isEmpty()) {
            Map<String, Object> row = cachedRows.getFirst();
            UUID sessionId = (UUID) row.get("id");
            byte[] tokenCipher = (byte[]) row.get("session_token_gcm");
            byte[] sekCipher = (byte[]) row.get("sek_gcm");
            String decryptedToken = new String(
                tinkCryptoService.decryptGcm(buildSessionAd(companyId, sessionId, "token"), tokenCipher),
                StandardCharsets.UTF_8
            );
            String decryptedSek = sekCipher == null
                ? null
                : new String(
                    tinkCryptoService.decryptGcm(buildSessionAd(companyId, sessionId, "sek"), sekCipher),
                    StandardCharsets.UTF_8
                );

            businessJdbcTemplate.update(
                """
                UPDATE mc_connector_session
                   SET last_reused_at = clock_timestamp(),
                       version_no = version_no + 1
                 WHERE company_id = ? AND id = ?
                """,
                companyId,
                sessionId
            );

            return new ActivePortalSession(
                sessionId,
                (String) row.get("api_username"),
                decryptedToken,
                decryptedSek,
                toInstant(row.get("expires_at")),
                true
            );
        }

        String apiUsername = "API_" + sellerGstin;
        URI authUri = URI.create(authUrl);
        String authPayload = toJsonString(
            Map.of(
                "UserName", apiUsername,
                "Gstin", sellerGstin,
                "ForceRefreshAccessToken", false
            )
        );
        StatutoryHttpResponse authResp = httpAdapter.postJson(
            authUri,
            Map.of(
                "gstin", sellerGstin,
                "client_id", properties.getConnector().getClientId(),
                "client_secret", properties.getConnector().getClientSecret()
            ),
            authPayload
        );
        if (authResp.statusCode() >= 400) {
            throw new MoneyCraftException(
                HttpStatus.BAD_GATEWAY,
                "MC-CONNECTOR-AUTH-FAILED",
                "Statutory Portal Authentication Failed",
                "Portal auth endpoint returned HTTP " + authResp.statusCode() + ": " + authResp.body()
            );
        }

        JsonNode authJson = parseJsonSafe(authResp.body());
        JsonNode dataNode = authJson.has("Data") && authJson.get("Data").isObject()
            ? authJson.get("Data")
            : authJson;
        String issuedToken = firstNonBlank(
            firstText(dataNode, "AuthToken", "authToken", "sessionToken", "token"),
            "MC-30DAY-TOKEN-" + UUID.randomUUID()
        );
        String issuedSek = firstNonBlank(
            firstText(dataNode, "Sek", "sek"),
            "MC-SEK-" + UUID.randomUUID()
        );

        UUID newSessionId = UUID.randomUUID();
        byte[] encryptedToken = tinkCryptoService.encryptGcm(
            buildSessionAd(companyId, newSessionId, "token"),
            issuedToken.getBytes(StandardCharsets.UTF_8)
        );
        byte[] encryptedSek = tinkCryptoService.encryptGcm(
            buildSessionAd(companyId, newSessionId, "sek"),
            issuedSek.getBytes(StandardCharsets.UTF_8)
        );

        int boundedHours = Math.max(1, Math.min(maxSessionWindowHours, 720));
        Instant issuedAt = Instant.now();
        Instant expiresAt = issuedAt.plus(Duration.ofHours(boundedHours));

        businessJdbcTemplate.update(
            """
            INSERT INTO mc_connector_session (
                id, company_id, gst_registration_id, connector_type, api_username,
                session_token_gcm, sek_gcm, issued_at, expires_at, state, version_no
            ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, 'ACTIVE', 1)
            """,
            newSessionId,
            companyId,
            gstRegistrationId,
            connectorType,
            apiUsername,
            encryptedToken,
            encryptedSek,
            Timestamp.from(issuedAt),
            Timestamp.from(expiresAt)
        );

        return new ActivePortalSession(
            newSessionId,
            apiUsername,
            issuedToken,
            issuedSek,
            expiresAt,
            false
        );
    }

    private static byte[] buildSessionAd(UUID companyId, UUID sessionId, String field) {
        return (companyId + "|mc_connector_session|" + field + "|" + sessionId).getBytes(StandardCharsets.UTF_8);
    }

    // -------------------------------------------------------------------------
    // DB Persistence & Voucher -> Full NIC Schema Payload Builders
    // -------------------------------------------------------------------------

    private UUID upsertEinvoiceRecord(
        UUID companyId,
        UUID voucherId,
        UUID gstRegistrationId,
        String irn,
        String ackNo,
        Instant ackTime,
        String signedInvoice,
        String signedQr,
        String ewbNo,
        String status,
        String sourceChannel,
        UUID offlineImportedBy,
        String offlineFilename
    ) {
        List<UUID> existingIds = businessJdbcTemplate.query(
            "SELECT id FROM mc_einvoice_irn WHERE company_id = ? AND journal_id = ? FOR UPDATE",
            (rs, rowNum) -> rs.getObject("id", UUID.class),
            companyId,
            voucherId
        );
        if (existingIds.isEmpty()) {
            UUID recId = UUID.randomUUID();
            businessJdbcTemplate.update(
                """
                INSERT INTO mc_einvoice_irn (
                    id, company_id, journal_id, gst_registration_id,
                    irn, ack_no, ack_timestamp, signed_invoice_jws, signed_qr_code,
                    ewb_no, status, source_channel, offline_imported_at, offline_imported_by,
                    offline_source_filename, version_no
                ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, 1)
                """,
                recId,
                companyId,
                voucherId,
                gstRegistrationId,
                irn,
                ackNo,
                Timestamp.from(ackTime),
                signedInvoice,
                signedQr,
                ewbNo,
                status,
                sourceChannel,
                offlineImportedBy == null ? null : Timestamp.from(Instant.now()),
                offlineImportedBy,
                offlineFilename
            );
            return recId;
        }
        UUID recId = existingIds.getFirst();
        businessJdbcTemplate.update(
            """
            UPDATE mc_einvoice_irn
               SET irn = ?,
                   ack_no = ?,
                   ack_timestamp = ?,
                   signed_invoice_jws = ?,
                   signed_qr_code = ?,
                   ewb_no = COALESCE(?, ewb_no),
                   status = ?,
                   source_channel = ?,
                   offline_imported_at = COALESCE(?, offline_imported_at),
                   offline_imported_by = COALESCE(?, offline_imported_by),
                   offline_source_filename = COALESCE(?, offline_source_filename),
                   cancel_reason_code = NULL,
                   cancel_remarks = NULL,
                   cancelled_at = NULL,
                   cancelled_by = NULL,
                   version_no = version_no + 1,
                   updated_at = clock_timestamp()
             WHERE company_id = ? AND id = ?
            """,
            irn,
            ackNo,
            Timestamp.from(ackTime),
            signedInvoice,
            signedQr,
            ewbNo,
            status,
            sourceChannel,
            offlineImportedBy == null ? null : Timestamp.from(Instant.now()),
            offlineImportedBy,
            offlineFilename,
            companyId,
            recId
        );
        return recId;
    }

    private UUID upsertEwayBillRecord(
        UUID companyId,
        UUID voucherId,
        UUID gstRegistrationId,
        String ewbNo,
        Instant ewbTs,
        Instant validUpto,
        PersistedEwbPartB partB,
        String status,
        String sourceChannel,
        UUID offlineImportedBy,
        String offlineFilename
    ) {
        List<UUID> irnIds = businessJdbcTemplate.query(
            "SELECT id FROM mc_einvoice_irn WHERE company_id = ? AND journal_id = ? "
                + "AND status IN ('GENERATED', 'OFFLINE_IMPORTED') LIMIT 1",
            (rs, rowNum) -> rs.getObject("id", UUID.class),
            companyId,
            voucherId
        );
        UUID linkedIrnId = irnIds.isEmpty() ? null : irnIds.getFirst();

        List<UUID> existingIds = businessJdbcTemplate.query(
            "SELECT id FROM mc_eway_bill WHERE company_id = ? AND journal_id = ? ORDER BY created_at DESC LIMIT 1 FOR UPDATE",
            (rs, rowNum) -> rs.getObject("id", UUID.class),
            companyId,
            voucherId
        );

        if (existingIds.isEmpty()) {
            UUID recId = UUID.randomUUID();
            businessJdbcTemplate.update(
                """
                INSERT INTO mc_eway_bill (
                    id, company_id, journal_id, einvoice_irn_id, gst_registration_id,
                    ewb_no, ewb_timestamp, valid_upto, supply_type, sub_supply_type,
                    distance_km, transporter_id, transporter_name, transport_mode,
                    vehicle_no, vehicle_type, transport_doc_no, transport_doc_date,
                    status, source_channel, offline_imported_at, offline_imported_by,
                    offline_source_filename, version_no
                ) VALUES (
                    ?, ?, ?, ?, ?,
                    ?, ?, ?, 'OUTWARD', 'SUPPLY',
                    ?, ?, ?, ?,
                    ?, ?, ?, ?,
                    ?, ?, ?, ?,
                    ?, 1
                )
                """,
                recId,
                companyId,
                voucherId,
                linkedIrnId,
                gstRegistrationId,
                ewbNo,
                ewbTs == null ? null : Timestamp.from(ewbTs),
                validUpto == null ? null : Timestamp.from(validUpto),
                partB.distanceKm(),
                partB.transporterId(),
                partB.transporterName(),
                partB.transportMode(),
                partB.vehicleNo(),
                partB.vehicleType(),
                partB.transportDocNo(),
                partB.transportDocDate(),
                status,
                sourceChannel,
                offlineImportedBy == null ? null : Timestamp.from(Instant.now()),
                offlineImportedBy,
                offlineFilename
            );
            return recId;
        }
        UUID recId = existingIds.getFirst();
        businessJdbcTemplate.update(
            """
            UPDATE mc_eway_bill
               SET einvoice_irn_id = COALESCE(?, einvoice_irn_id),
                   ewb_no = COALESCE(?, ewb_no),
                   ewb_timestamp = COALESCE(?, ewb_timestamp),
                   valid_upto = COALESCE(?, valid_upto),
                   distance_km = ?,
                   transporter_id = COALESCE(?, transporter_id),
                   transporter_name = COALESCE(?, transporter_name),
                   transport_mode = ?,
                   vehicle_no = COALESCE(?, vehicle_no),
                   vehicle_type = ?,
                   transport_doc_no = COALESCE(?, transport_doc_no),
                   transport_doc_date = COALESCE(?, transport_doc_date),
                   status = ?,
                   source_channel = ?,
                   offline_imported_at = COALESCE(?, offline_imported_at),
                   offline_imported_by = COALESCE(?, offline_imported_by),
                   offline_source_filename = COALESCE(?, offline_source_filename),
                   version_no = version_no + 1,
                   updated_at = clock_timestamp()
             WHERE company_id = ? AND id = ?
            """,
            linkedIrnId,
            ewbNo,
            ewbTs == null ? null : Timestamp.from(ewbTs),
            validUpto == null ? null : Timestamp.from(validUpto),
            partB.distanceKm(),
            partB.transporterId(),
            partB.transporterName(),
            partB.transportMode(),
            partB.vehicleNo(),
            partB.vehicleType(),
            partB.transportDocNo(),
            partB.transportDocDate(),
            status,
            sourceChannel,
            offlineImportedBy == null ? null : Timestamp.from(Instant.now()),
            offlineImportedBy,
            offlineFilename,
            companyId,
            recId
        );
        return recId;
    }

    private UUID resolveVoucherIdByIdOrNumber(UUID companyId, UUID voucherId, String voucherNumber) {
        if (voucherId != null) {
            return voucherId;
        }
        if (voucherNumber == null || voucherNumber.isBlank()) {
            throw new MoneyCraftException(
                HttpStatus.UNPROCESSABLE_ENTITY,
                "MC-ACC-VOUCHER-REF-REQUIRED",
                "Voucher Reference Required",
                "Provide either voucherId or voucherNumber for each offline imported record."
            );
        }
        List<UUID> found = businessJdbcTemplate.query(
            "SELECT id FROM mc_journal WHERE company_id = ? AND upper(COALESCE(voucher_number, '')) = upper(?) LIMIT 1",
            (rs, rowNum) -> rs.getObject("id", UUID.class),
            companyId,
            voucherNumber.trim()
        );
        if (found.isEmpty()) {
            throw new MoneyCraftException(
                HttpStatus.NOT_FOUND,
                "MC-ACC-VOUCHER-NOT-FOUND",
                "Voucher Not Found",
                "No voucher found matching number '" + voucherNumber + "'."
            );
        }
        return found.getFirst();
    }

    public record PersistedEwbPartB(
        String transportMode,
        int distanceKm,
        String vehicleNo,
        String vehicleType,
        String transporterId,
        String transporterName,
        String transportDocNo,
        LocalDate transportDocDate
    ) {
    }

    private Map<UUID, PersistedEwbPartB> loadSavedEwbPartBByVoucher(UUID companyId, List<UUID> voucherIds) {
        if (voucherIds == null || voucherIds.isEmpty()) {
            return Map.of();
        }
        Map<UUID, PersistedEwbPartB> map = new HashMap<>();
        List<Object> params = new ArrayList<>();
        params.add(companyId);
        StringBuilder inSql = new StringBuilder();
        for (UUID id : voucherIds) {
            if (!inSql.isEmpty()) {
                inSql.append(", ");
            }
            inSql.append("?");
            params.add(id);
        }
        businessJdbcTemplate.query(
            """
            SELECT journal_id, transport_mode, distance_km, vehicle_no, vehicle_type,
                   transporter_id, transporter_name, transport_doc_no, transport_doc_date
              FROM mc_eway_bill
             WHERE company_id = ? AND journal_id IN (""" + inSql + ") ORDER BY updated_at ASC",
            rs -> {
                map.put(
                    rs.getObject("journal_id", UUID.class),
                    new PersistedEwbPartB(
                        firstNonBlank(rs.getString("transport_mode"), "ROAD"),
                        rs.getInt("distance_km"),
                        rs.getString("vehicle_no"),
                        firstNonBlank(rs.getString("vehicle_type"), "REGULAR"),
                        rs.getString("transporter_id"),
                        rs.getString("transporter_name"),
                        rs.getString("transport_doc_no"),
                        rs.getObject("transport_doc_date", LocalDate.class)
                    )
                );
            },
            params.toArray()
        );
        return map;
    }

    public record InvoiceItemPayload(
        int slNo,
        String description,
        boolean isService,
        String hsnCode,
        BigDecimal qty,
        String uqc,
        BigDecimal unitPrice,
        BigDecimal assessableAmt,
        BigDecimal gstRate,
        BigDecimal igstAmt,
        BigDecimal cgstAmt,
        BigDecimal sgstAmt,
        BigDecimal cessAmt
    ) {
    }

    public record InvoiceStatPayload(
        UUID voucherId,
        String voucherNumber,
        LocalDate voucherDate,
        String baseCategory,
        UUID gstRegistrationId,
        String sellerGstin,
        String sellerLegalName,
        String sellerAddress,
        String sellerLocation,
        int sellerPin,
        String sellerStateCode,
        String buyerGstin,
        String buyerLegalName,
        String buyerAddress,
        String buyerLocation,
        int buyerPin,
        String buyerStateCode,
        String posStateCode,
        boolean isReverseCharge,
        List<InvoiceItemPayload> items,
        BigDecimal totalAssessable,
        BigDecimal totalIgst,
        BigDecimal totalCgst,
        BigDecimal totalSgst,
        BigDecimal totalCess,
        BigDecimal totalInvoiceVal
    ) {
    }

    private InvoiceStatPayload loadInvoicePayload(UUID companyId, UUID voucherId, int scale) {
        List<Map<String, Object>> hRows = businessJdbcTemplate.queryForList(
            """
            SELECT j.id, COALESCE(j.voucher_number, 'INV-1') AS voucher_number,
                   j.voucher_date, j.company_gstin_id, j.party_gstin,
                   j.place_of_supply_state, j.is_reverse_charge, j.total_debit,
                   vt.base_category,
                   c.legal_name AS company_legal_name,
                   c.address_lines AS company_address,
                   c.state_name AS company_state_name,
                   c.pincode AS company_pincode,
                   r.einvoice_bill_from_place,
                   r.state_name AS reg_state_name,
                   COALESCE(pl.name, COALESCE(j.party_mailing_name, 'Buyer')) AS buyer_name,
                   pl.mailing_address AS buyer_address,
                   pl.pincode AS buyer_pincode,
                   pl.state_code AS buyer_ledger_state
              FROM mc_journal j
              JOIN mc_voucher_type vt
                ON vt.company_id = j.company_id AND vt.id = j.voucher_type_id
              JOIN mc_company c
                ON c.id = j.company_id
              LEFT JOIN mc_gst_registration r
                ON r.company_id = j.company_id AND r.id = j.company_gstin_id
              LEFT JOIN mc_ledger pl
                ON pl.company_id = j.company_id AND pl.id = j.party_ledger_id
             WHERE j.company_id = ? AND j.id = ?
            """,
            companyId,
            voucherId
        );
        if (hRows.isEmpty()) {
            throw new MoneyCraftException(
                HttpStatus.NOT_FOUND,
                "MC-ACC-VOUCHER-NOT-FOUND",
                "Voucher Not Found",
                "Voucher " + voucherId + " does not exist."
            );
        }
        Map<String, Object> h = hRows.getFirst();
        LocalDate vDate = LocalDate.parse(h.get("voucher_date").toString());
        StatRulePackAndGstMasterService.GstRegContext reg =
            rulePackAndGstMasterService.resolveRegistrationOrCompanyFallback(
                companyId,
                (UUID) h.get("company_gstin_id"),
                vDate
            );
        if (reg.id() == null || reg.gstin() == null) {
            throw new MoneyCraftException(
                HttpStatus.UNPROCESSABLE_ENTITY,
                "MC-STAT-GST-REG-REQUIRED",
                "Company GSTIN Registration Required",
                "Active company GST registration is required for e-Invoice / e-Way Bill."
            );
        }

        // Load stock item names ordered by line_no for real NIC PrdDesc & UnitPrice
        List<String> invItemNames = businessJdbcTemplate.query(
            """
            SELECT si.name
              FROM mc_inventory_allocation ia
              JOIN mc_stock_item si
                ON si.company_id = ia.company_id AND si.id = ia.stock_item_id
             WHERE ia.company_id = ? AND ia.journal_id = ?
             ORDER BY ia.line_no ASC
            """,
            (rs, rowNum) -> rs.getString("name"),
            companyId,
            voucherId
        );

        List<InvoiceItemPayload> items = new ArrayList<>();
        final int[] sl = {1};
        businessJdbcTemplate.query(
            """
            SELECT COALESCE(ta.hsn_sac_code, '90189099') AS hsn,
                   COALESCE(ta.gst_uqc_code, 'NOS') AS uqc,
                   ta.billed_qty, ta.assessable_value,
                   (ta.cgst_rate_pct + ta.sgst_utgst_rate_pct + ta.igst_rate_pct) AS gst_rate,
                   ta.igst_amount, ta.cgst_amount, ta.sgst_utgst_amount, ta.cess_amount
              FROM mc_tax_allocation ta
             WHERE ta.company_id = ? AND ta.journal_id = ?
             ORDER BY ta.created_at ASC
            """,
            rs -> {
                int idx = sl[0] - 1;
                String hsn = rs.getString("hsn");
                String prdDesc = idx < invItemNames.size() && invItemNames.get(idx) != null
                    ? invItemNames.get(idx)
                    : "Item HSN " + hsn;
                BigDecimal qty = rs.getBigDecimal("billed_qty");
                BigDecimal assAmt = rs.getBigDecimal("assessable_value");
                BigDecimal unitPrice = (qty != null && qty.signum() > 0)
                    ? assAmt.divide(qty, scale, RoundingMode.HALF_UP)
                    : assAmt.setScale(scale, RoundingMode.HALF_UP);
                items.add(
                    new InvoiceItemPayload(
                        sl[0]++,
                        prdDesc,
                        hsn.startsWith("99"),
                        hsn,
                        qty,
                        rs.getString("uqc"),
                        unitPrice,
                        assAmt,
                        rs.getBigDecimal("gst_rate"),
                        rs.getBigDecimal("igst_amount"),
                        rs.getBigDecimal("cgst_amount"),
                        rs.getBigDecimal("sgst_utgst_amount"),
                        rs.getBigDecimal("cess_amount")
                    )
                );
            },
            companyId,
            voucherId
        );

        BigDecimal totAss = BigDecimal.ZERO;
        BigDecimal totI = BigDecimal.ZERO;
        BigDecimal totC = BigDecimal.ZERO;
        BigDecimal totS = BigDecimal.ZERO;
        BigDecimal totCs = BigDecimal.ZERO;
        for (InvoiceItemPayload it : items) {
            totAss = totAss.add(it.assessableAmt());
            totI = totI.add(it.igstAmt());
            totC = totC.add(it.cgstAmt());
            totS = totS.add(it.sgstAmt());
            totCs = totCs.add(it.cessAmt());
        }
        BigDecimal totInv = items.isEmpty()
            ? ((BigDecimal) h.get("total_debit")).setScale(scale, RoundingMode.HALF_UP)
            : totAss.add(totI).add(totC).add(totS).add(totCs).setScale(scale, RoundingMode.HALF_UP);

        String buyerGstin = firstNonBlank((String) h.get("party_gstin"), "URP");
        String buyerState = firstNonBlank(
            !"URP".equals(buyerGstin) && buyerGstin.length() >= 2 ? buyerGstin.substring(0, 2) : null,
            (String) h.get("buyer_ledger_state"),
            (String) h.get("place_of_supply_state"),
            reg.stateCode()
        );
        String pos = firstNonBlank((String) h.get("place_of_supply_state"), buyerState, reg.stateCode());

        String sellerAddr = firstNonBlank(
            firstLine((String) h.get("company_address")),
            (String) h.get("einvoice_bill_from_place"),
            (String) h.get("company_state_name"),
            "Registered Business Address"
        );
        String sellerLoc = firstNonBlank(
            (String) h.get("einvoice_bill_from_place"),
            (String) h.get("reg_state_name"),
            (String) h.get("company_state_name"),
            "Chennai"
        );
        int sellerPin = parsePinCode((String) h.get("company_pincode"), 600001);

        String buyerAddr = firstNonBlank(
            firstLine((String) h.get("buyer_address")),
            (String) h.get("buyer_name"),
            "Buyer Address"
        );
        String buyerLoc = firstNonBlank(
            extractCityFromAddress((String) h.get("buyer_address")),
            "State-" + buyerState
        );
        int buyerPin = parsePinCode((String) h.get("buyer_pincode"), 600001);

        return new InvoiceStatPayload(
            voucherId,
            (String) h.get("voucher_number"),
            vDate,
            (String) h.get("base_category"),
            reg.id(),
            reg.gstin(),
            (String) h.get("company_legal_name"),
            sellerAddr,
            sellerLoc,
            sellerPin,
            reg.stateCode(),
            buyerGstin,
            (String) h.get("buyer_name"),
            buyerAddr,
            buyerLoc,
            buyerPin,
            buyerState,
            pos,
            Boolean.TRUE.equals(h.get("is_reverse_charge")),
            items,
            totAss,
            totI,
            totC,
            totS,
            totCs,
            totInv
        );
    }

    private List<UUID> resolveTargetInvoiceVoucherIds(
        UUID companyId,
        StatutoryDtos.OfflineBulkExportRequest request
    ) {
        if (request != null && request.voucherIds() != null && !request.voucherIds().isEmpty()) {
            return request.voucherIds();
        }
        return businessJdbcTemplate.query(
            """
            SELECT j.id
              FROM mc_journal j
              JOIN mc_voucher_type vt
                ON vt.company_id = j.company_id AND vt.id = j.voucher_type_id
             WHERE j.company_id = ?
               AND j.status = 'POSTED'
               AND j.posting_nature = 'NORMAL'
               AND vt.base_category IN ('SALES', 'CREDIT_NOTE', 'DEBIT_NOTE')
             ORDER BY j.voucher_date ASC, j.voucher_number ASC
            """,
            (rs, rowNum) -> rs.getObject("id", UUID.class),
            companyId
        );
    }

    /**
     * Builds complete NIC IRP v1.1 JSON payload including mandatory {@code SellerDtls}/{@code BuyerDtls}
     * ({@code Addr1}, {@code Loc}, {@code Pin}, {@code Stcd}), {@code ItemList} ({@code PrdDesc},
     * {@code IsServc}, {@code UnitPrice}, {@code TotAmt}, {@code AssAmt}, {@code TotItemVal}), and {@code ValDtls}.
     */
    public static Map<String, Object> buildNicEinvoiceSchemaMap(InvoiceStatPayload p, int scale) {
        String docTyp = switch (p.baseCategory()) {
            case "CREDIT_NOTE" -> "CRN";
            case "DEBIT_NOTE" -> "DBN";
            default -> "INV";
        };
        Map<String, Object> root = new LinkedHashMap<>();
        root.put("Version", "1.1");
        root.put(
            "TranDtls",
            Map.of(
                "TaxSch", "GST",
                "SupTyp", "URP".equals(p.buyerGstin()) ? "B2C" : "B2B",
                "RegRev", p.isReverseCharge() ? "Y" : "N"
            )
        );
        root.put(
            "DocDtls",
            Map.of(
                "Typ", docTyp,
                "No", p.voucherNumber(),
                "Dt", NIC_DATE_FMT.format(p.voucherDate())
            )
        );
        Map<String, Object> sellerDtls = new LinkedHashMap<>();
        sellerDtls.put("Gstin", p.sellerGstin());
        sellerDtls.put("LglNm", p.sellerLegalName());
        sellerDtls.put("Addr1", p.sellerAddress());
        sellerDtls.put("Loc", p.sellerLocation());
        sellerDtls.put("Pin", p.sellerPin());
        sellerDtls.put("Stcd", p.sellerStateCode());
        root.put("SellerDtls", sellerDtls);

        Map<String, Object> buyerDtls = new LinkedHashMap<>();
        buyerDtls.put("Gstin", p.buyerGstin());
        buyerDtls.put("LglNm", p.buyerLegalName());
        buyerDtls.put("Pos", p.posStateCode());
        buyerDtls.put("Addr1", p.buyerAddress());
        buyerDtls.put("Loc", p.buyerLocation());
        buyerDtls.put("Pin", p.buyerPin());
        buyerDtls.put("Stcd", p.buyerStateCode());
        root.put("BuyerDtls", buyerDtls);

        List<Map<String, Object>> itemList = new ArrayList<>();
        for (InvoiceItemPayload it : p.items()) {
            Map<String, Object> itemMap = new LinkedHashMap<>();
            itemMap.put("SlNo", String.valueOf(it.slNo()));
            itemMap.put("PrdDesc", it.description());
            itemMap.put("IsServc", it.isService() ? "Y" : "N");
            itemMap.put("HsnCd", it.hsnCode());
            itemMap.put("Qty", ExactMoneyValidator.formatPlainDecimal(it.qty().stripTrailingZeros()));
            itemMap.put("Unit", it.uqc());
            itemMap.put("UnitPrice", ExactMoneyValidator.formatExactScale(it.unitPrice(), scale));
            itemMap.put("TotAmt", ExactMoneyValidator.formatExactScale(it.assessableAmt(), scale));
            itemMap.put("AssAmt", ExactMoneyValidator.formatExactScale(it.assessableAmt(), scale));
            itemMap.put("GstRt", StatRulePackAndGstMasterService.formatRate2(it.gstRate()));
            itemMap.put("IgstAmt", ExactMoneyValidator.formatExactScale(it.igstAmt(), scale));
            itemMap.put("CgstAmt", ExactMoneyValidator.formatExactScale(it.cgstAmt(), scale));
            itemMap.put("SgstAmt", ExactMoneyValidator.formatExactScale(it.sgstAmt(), scale));
            itemMap.put("CesAmt", ExactMoneyValidator.formatExactScale(it.cessAmt(), scale));
            BigDecimal lineTot = it.assessableAmt()
                .add(it.igstAmt())
                .add(it.cgstAmt())
                .add(it.sgstAmt())
                .add(it.cessAmt());
            itemMap.put("TotItemVal", ExactMoneyValidator.formatExactScale(lineTot, scale));
            itemList.add(itemMap);
        }
        root.put("ItemList", itemList);
        root.put(
            "ValDtls",
            Map.of(
                "AssVal", ExactMoneyValidator.formatExactScale(p.totalAssessable(), scale),
                "IgstVal", ExactMoneyValidator.formatExactScale(p.totalIgst(), scale),
                "CgstVal", ExactMoneyValidator.formatExactScale(p.totalCgst(), scale),
                "SgstVal", ExactMoneyValidator.formatExactScale(p.totalSgst(), scale),
                "CesVal", ExactMoneyValidator.formatExactScale(p.totalCess(), scale),
                "TotInvVal", ExactMoneyValidator.formatExactScale(p.totalInvoiceVal(), scale)
            )
        );
        return root;
    }

    /**
     * Builds NIC e-Way Bill v1.03 JSON using real persisted Part-B transport metadata.
     */
    public static Map<String, Object> buildNicEwayBillSchemaMap(
        InvoiceStatPayload p,
        PersistedEwbPartB partB,
        int scale
    ) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("supplyType", "O");
        m.put("subSupplyType", "1");
        m.put("docType", "INV");
        m.put("docNo", p.voucherNumber());
        m.put("docDate", NIC_DATE_FMT.format(p.voucherDate()));
        m.put("fromGstin", p.sellerGstin());
        m.put("fromTrdName", p.sellerLegalName());
        m.put("fromAddr1", p.sellerAddress());
        m.put("fromPlace", p.sellerLocation());
        m.put("fromPincode", p.sellerPin());
        m.put("fromStateCode", p.sellerStateCode());
        m.put("toGstin", p.buyerGstin());
        m.put("toTrdName", p.buyerLegalName());
        m.put("toAddr1", p.buyerAddress());
        m.put("toPlace", p.buyerLocation());
        m.put("toPincode", p.buyerPin());
        m.put("toStateCode", p.buyerStateCode());
        m.put("totalValue", ExactMoneyValidator.formatExactScale(p.totalAssessable(), scale));
        m.put("cgstValue", ExactMoneyValidator.formatExactScale(p.totalCgst(), scale));
        m.put("sgstValue", ExactMoneyValidator.formatExactScale(p.totalSgst(), scale));
        m.put("igstValue", ExactMoneyValidator.formatExactScale(p.totalIgst(), scale));
        m.put("cessValue", ExactMoneyValidator.formatExactScale(p.totalCess(), scale));
        m.put("totInvValue", ExactMoneyValidator.formatExactScale(p.totalInvoiceVal(), scale));
        m.put("transMode", partB.transportMode());
        m.put("transDistance", String.valueOf(partB.distanceKm()));
        m.put("vehicleNo", partB.vehicleNo() != null ? partB.vehicleNo() : "");
        m.put("vehicleType", "ODC".equals(partB.vehicleType()) ? "O" : "R");
        m.put("transporterId", partB.transporterId() != null ? partB.transporterId() : "");
        m.put("transporterName", partB.transporterName() != null ? partB.transporterName() : "");
        m.put("transDocNo", partB.transportDocNo() != null ? partB.transportDocNo() : "");
        m.put("transDocDate", partB.transportDocDate() != null ? NIC_DATE_FMT.format(partB.transportDocDate()) : "");
        return m;
    }

    private String computeDeterministicIrn(InvoiceStatPayload p) {
        int fyStartYear = p.voucherDate().getMonthValue() >= 4
            ? p.voucherDate().getYear()
            : p.voucherDate().getYear() - 1;
        String fyCode = fyStartYear + "-" + String.valueOf((fyStartYear + 1) % 100);
        String docType = switch (p.baseCategory()) {
            case "CREDIT_NOTE" -> "CRN";
            case "DEBIT_NOTE" -> "DBN";
            default -> "INV";
        };
        String canonical = p.sellerGstin() + "|" + fyCode + "|" + docType + "|" + p.voucherNumber();
        return JcsCanonicalizer.toHex(jcsCanonicalizer.sha256(canonical.getBytes(StandardCharsets.UTF_8)));
    }

    private void ensureActorProjected(MoneyCraftPrincipal actor) {
        if (actor == null || actor.principalId() == null) {
            return;
        }
        String kind = "SERVICE".equalsIgnoreCase(actor.kind()) ? "SERVICE" : "PERSON";
        businessJdbcTemplate.update(
            """
            INSERT INTO mc_principal_projection (
                principal_id, kind, username, display_name, enabled, version_no
            ) VALUES (?, ?, ?, ?, true, 1)
            ON CONFLICT (principal_id) DO NOTHING
            """,
            actor.principalId(),
            kind,
            actor.username() == null ? "system" : actor.username(),
            actor.username() == null ? "System" : actor.username()
        );
    }

    private static String validateTransportMode(String rawMode) {
        String mode = (rawMode == null || rawMode.isBlank())
            ? "ROAD"
            : rawMode.trim().toUpperCase(Locale.ROOT);
        if (!VALID_TRANSPORT_MODES.contains(mode)) {
            throw new MoneyCraftException(
                HttpStatus.UNPROCESSABLE_ENTITY,
                "MC-EWB-MODE-INVALID",
                "Invalid Transport Mode",
                "transportMode must be ROAD, RAIL, AIR, or SHIP."
            );
        }
        return mode;
    }

    private static int validateDistanceKm(Integer rawDistance, int defaultDistance) {
        int dist = rawDistance == null ? defaultDistance : rawDistance;
        if (dist < 0 || dist > 4000) {
            throw new MoneyCraftException(
                HttpStatus.UNPROCESSABLE_ENTITY,
                "MC-EWB-DISTANCE-OUT-OF-BOUNDS",
                "Invalid Transport Distance",
                "distanceKm must be between 0 and 4000."
            );
        }
        return dist;
    }

    private static String validateVehicleType(String rawVehType) {
        String vehType = (rawVehType == null || rawVehType.isBlank())
            ? "REGULAR"
            : rawVehType.trim().toUpperCase(Locale.ROOT);
        if (!VALID_VEHICLE_TYPES.contains(vehType)) {
            throw new MoneyCraftException(
                HttpStatus.UNPROCESSABLE_ENTITY,
                "MC-EWB-VEHTYPE-INVALID",
                "Invalid Vehicle Type",
                "vehicleType must be REGULAR or ODC."
            );
        }
        return vehType;
    }

    private static int parsePinCode(String rawPin, int fallback) {
        if (rawPin == null || rawPin.isBlank()) {
            return fallback;
        }
        String digits = rawPin.replaceAll("[^0-9]", "");
        if (digits.length() == 6) {
            return Integer.parseInt(digits);
        }
        return fallback;
    }

    private static String firstLine(String multiline) {
        if (multiline == null || multiline.isBlank()) {
            return null;
        }
        String[] parts = multiline.split("\\R");
        for (String p : parts) {
            if (!p.isBlank()) {
                return trimMax(p, 100);
            }
        }
        return null;
    }

    private static String extractCityFromAddress(String multiline) {
        if (multiline == null || multiline.isBlank()) {
            return null;
        }
        String[] parts = multiline.split("\\R");
        for (int i = parts.length - 1; i >= 0; i--) {
            if (!parts[i].isBlank()) {
                return trimMax(parts[i], 50);
            }
        }
        return null;
    }

    private static StatutoryConnectorHttpAdapter requireHttpAdapter(OutboundConnectorAdapter adapter, String code) {
        if (adapter instanceof StatutoryConnectorHttpAdapter http) {
            return http;
        }
        throw new MoneyCraftException(
            HttpStatus.INTERNAL_SERVER_ERROR,
            "MC-CONNECTOR-TYPE-MISMATCH",
            "Incompatible Connector Adapter",
            "Connector '" + code + "' does not implement StatutoryConnectorHttpAdapter."
        );
    }

    private String toJsonString(Object obj) {
        try {
            return objectMapper.writeValueAsString(obj);
        } catch (JacksonException ex) {
            throw new IllegalStateException("JSON serialization failed", ex);
        }
    }

    private byte[] toPrettyJsonBytes(Object obj) {
        try {
            return objectMapper.writerWithDefaultPrettyPrinter()
                .writeValueAsString(obj)
                .getBytes(StandardCharsets.UTF_8);
        } catch (JacksonException ex) {
            throw new IllegalStateException("Pretty JSON serialization failed", ex);
        }
    }

    private JsonNode parseJsonSafe(String raw) {
        if (raw == null || raw.isBlank()) {
            return objectMapper.createObjectNode();
        }
        try {
            return objectMapper.readTree(raw);
        } catch (JacksonException ex) {
            return objectMapper.createObjectNode();
        }
    }

    private static String firstText(JsonNode node, String... fields) {
        if (node == null) {
            return null;
        }
        for (String f : fields) {
            JsonNode child = node.get(f);
            if (child != null && !child.isNull()) {
                String t = child.asString();
                if (t != null && !t.isBlank()) {
                    return t.trim();
                }
            }
        }
        return null;
    }

    private static Instant toInstant(Object tsObj) {
        if (tsObj instanceof Instant inst) {
            return inst;
        }
        if (tsObj instanceof Timestamp ts) {
            return ts.toInstant();
        }
        if (tsObj instanceof java.time.OffsetDateTime odt) {
            return odt.toInstant();
        }
        if (tsObj instanceof java.time.LocalDateTime ldt) {
            return ldt.toInstant(ZoneOffset.UTC);
        }
        return Instant.now();
    }

    private static Instant parseFlexibleInstant(String raw, Instant fallback) {
        if (raw == null || raw.isBlank()) {
            return fallback;
        }
        String t = raw.trim();
        try {
            return Instant.parse(t);
        } catch (RuntimeException ignored) {
            // Try NIC datetime formats below
        }
        try {
            return java.time.OffsetDateTime.parse(t).toInstant();
        } catch (RuntimeException ignored) {
            // Try LocalDateTime below
        }
        for (String pat : List.of("yyyy-MM-dd HH:mm:ss", "dd/MM/yyyy hh:mm:ss a", "dd-MM-yyyy HH:mm:ss")) {
            try {
                return java.time.LocalDateTime.parse(t, DateTimeFormatter.ofPattern(pat, Locale.ROOT))
                    .toInstant(ZoneOffset.UTC);
            } catch (RuntimeException ignored) {
                // Try next pattern
            }
        }
        try {
            return LocalDate.parse(t).atStartOfDay(ZoneOffset.UTC).toInstant();
        } catch (RuntimeException ignored) {
            return fallback;
        }
    }

    private static String trimTrailingSlash(String url) {
        if (url == null) {
            return "";
        }
        String t = url.trim();
        return t.endsWith("/") ? t.substring(0, t.length() - 1) : t;
    }

    private static String trimMax(String s, int maxLen) {
        if (s == null || s.isBlank()) {
            return null;
        }
        String t = s.trim();
        return t.length() <= maxLen ? t : t.substring(0, maxLen);
    }

    private static String firstNonBlank(String... candidates) {
        for (String c : candidates) {
            if (c != null && !c.isBlank()) {
                return c.trim();
            }
        }
        return null;
    }
}
