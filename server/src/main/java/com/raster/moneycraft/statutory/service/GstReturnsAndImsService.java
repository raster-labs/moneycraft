package com.raster.moneycraft.statutory.service;

import com.raster.moneycraft.accounting.service.CompanyMasterSequenceHelper;
import com.raster.moneycraft.foundation.audit.AuditChainService;
import com.raster.moneycraft.foundation.authority.AuthorityGuard;
import com.raster.moneycraft.foundation.config.MoneyCraftProperties;
import com.raster.moneycraft.foundation.crypto.ExactMoneyValidator;
import com.raster.moneycraft.foundation.crypto.JcsCanonicalizer;
import com.raster.moneycraft.foundation.error.MoneyCraftException;
import com.raster.moneycraft.foundation.security.MoneyCraftPrincipal;
import com.raster.moneycraft.foundation.security.RbacAuthorizationService;
import com.raster.moneycraft.ops.connector.OutboundConnectorAdapter;
import com.raster.moneycraft.ops.connector.OutboundConnectorRegistry;
import com.raster.moneycraft.ops.connector.StatutoryConnectorHttpAdapter;
import com.raster.moneycraft.ops.connector.StatutoryHttpResponse;
import com.raster.moneycraft.statutory.dto.StatutoryDtos;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Duration;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.Font;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.springframework.beans.factory.annotation.Autowired;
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
 * Generates India GST Returns ({@code GSTR-1} all 12 sections with natural Table 13 and
 * canonical GSTN offline JSON, {@code GSTR-2B} 4-bucket tolerance reconciliation engine,
 * {@code GSTR-3B} Tables 3.1/3.2/4/5/6.1 with Rule 88A & offline JSON, and Rel 7.2
 * One-Click {@code GSTR-9} Multi-GSTIN {@code .xlsx}/{@code .json} annual return) and manages
 * the Rel 7.2 Invoice Management System ({@code IMS}) workbench plus gated GSTIN lookup.
 */
@Service
public class GstReturnsAndImsService {

    private static final BigDecimal ONE_PAISA = new BigDecimal("0.01");
    private static final BigDecimal DEFAULT_GSTR2B_TOLERANCE = new BigDecimal("1.00");
    private static final DateTimeFormatter FILING_PERIOD_FMT = DateTimeFormatter.ofPattern("MMyyyy");
    private static final DateTimeFormatter GSTN_DATE_FMT = DateTimeFormatter.ofPattern("dd-MM-yyyy");
    private static final Pattern NATURAL_TOKEN_PATTERN = Pattern.compile("(\\d+|\\D+)");

    private static final Set<String> VALID_IMS_ACTIONS = Set.of(
        "NO_ACTION", "ACCEPT", "REJECT", "PENDING"
    );

    private static final Set<String> VALID_IMS_DOC_TYPES = Set.of(
        "INVOICE", "DEBIT_NOTE", "CREDIT_NOTE", "AMENDMENT",
        "B2B", "B2BA", "B2BCN", "B2BDN", "CDNR", "CDNRA", "B2BDNA",
        "IMPG", "IMPGA", "IMPGSEZ", "IMPGSEZA"
    );

    private static final Set<String> ORIGINAL_CREDIT_NOTE_DOC_TYPES = Set.of(
        "CREDIT_NOTE", "B2BCN", "CDNR"
    );

    private static final Set<String> AMENDMENT_IMS_DOC_TYPES = Set.of(
        "AMENDMENT", "B2BA", "CDNRA", "B2BDNA", "IMPGA", "IMPGSEZA"
    );

    private static final Set<String> VALID_GSTR2B_DOC_TYPES = Set.of(
        "B2B", "B2BA", "CDNR", "CDNRA", "ISD", "ISDA", "IMPG", "IMPGSEZ"
    );

    private static final Set<String> VALID_GSTR2B_STATUSES = Set.of(
        "MATCHED", "MISMATCHED", "AVAILABLE_ONLY_IN_2B", "AVAILABLE_ONLY_IN_BOOKS"
    );

    private final AuthorityGuard authorityGuard;
    private final RbacAuthorizationService rbacGuard;
    private final CompanyMasterSequenceHelper sequenceHelper;
    private final StatRulePackAndGstMasterService rulePackAndGstMasterService;
    private final GstAndTdsComputationService computationService;
    private final AuditChainService auditChainService;
    private final ObjectMapper objectMapper;
    private final JcsCanonicalizer jcsCanonicalizer;
    private final OutboundConnectorRegistry outboundConnectorRegistry;
    private final MoneyCraftProperties properties;
    private final JdbcTemplate businessJdbcTemplate;
    private final TransactionTemplate businessTxTemplate;

    public GstReturnsAndImsService(
        AuthorityGuard authorityGuard,
        RbacAuthorizationService rbacGuard,
        CompanyMasterSequenceHelper sequenceHelper,
        StatRulePackAndGstMasterService rulePackAndGstMasterService,
        GstAndTdsComputationService computationService,
        AuditChainService auditChainService,
        ObjectMapper objectMapper,
        @Qualifier("businessJdbcTemplate") JdbcTemplate businessJdbcTemplate,
        @Qualifier("transactionManager") PlatformTransactionManager businessTransactionManager
    ) {
        this(
            authorityGuard,
            rbacGuard,
            sequenceHelper,
            rulePackAndGstMasterService,
            computationService,
            auditChainService,
            objectMapper,
            new JcsCanonicalizer(),
            null,
            new MoneyCraftProperties(),
            businessJdbcTemplate,
            businessTransactionManager
        );
    }

    @Autowired
    public GstReturnsAndImsService(
        AuthorityGuard authorityGuard,
        RbacAuthorizationService rbacGuard,
        CompanyMasterSequenceHelper sequenceHelper,
        StatRulePackAndGstMasterService rulePackAndGstMasterService,
        GstAndTdsComputationService computationService,
        AuditChainService auditChainService,
        ObjectMapper objectMapper,
        JcsCanonicalizer jcsCanonicalizer,
        OutboundConnectorRegistry outboundConnectorRegistry,
        MoneyCraftProperties properties,
        @Qualifier("businessJdbcTemplate") JdbcTemplate businessJdbcTemplate,
        @Qualifier("transactionManager") PlatformTransactionManager businessTransactionManager
    ) {
        this.authorityGuard = authorityGuard;
        this.rbacGuard = rbacGuard;
        this.sequenceHelper = sequenceHelper;
        this.rulePackAndGstMasterService = rulePackAndGstMasterService;
        this.computationService = computationService;
        this.auditChainService = auditChainService;
        this.objectMapper = objectMapper;
        this.jcsCanonicalizer = jcsCanonicalizer;
        this.outboundConnectorRegistry = outboundConnectorRegistry;
        this.properties = properties;
        this.businessJdbcTemplate = businessJdbcTemplate;
        this.businessTxTemplate = new TransactionTemplate(businessTransactionManager);
    }

    // -------------------------------------------------------------------------
    // 1. GSTR-1 All 12 Sections, Natural Table 13 & Canonical GSTN Offline JSON
    // -------------------------------------------------------------------------

    public StatutoryDtos.Gstr1ReportDto getGstr1(
        MoneyCraftPrincipal principal,
        UUID companyId,
        LocalDate rawFromDate,
        LocalDate rawToDate,
        UUID gstRegistrationId
    ) {
        rbacGuard.requireCompanyAccess(principal, companyId);
        int scale = sequenceHelper.readCompanyCurrencyMeta(companyId).currencyScale();
        DateWindow window = resolveDateWindow(companyId, rawFromDate, rawToDate, null);
        StatRulePackAndGstMasterService.RulePackConfig rulePack =
            rulePackAndGstMasterService.loadActiveRulePack(window.toDate());
        StatRulePackAndGstMasterService.GstRegContext gstReg =
            rulePackAndGstMasterService.resolveRegistrationOrCompanyFallback(
                companyId,
                gstRegistrationId,
                window.toDate()
            );

        List<OutwardAllocRow> allocRows = loadOutwardAllocRows(
            companyId,
            window.fromDate(),
            window.toDate(),
            gstRegistrationId
        );

        Map<UUID, List<OutwardAllocRow>> byJournal = new LinkedHashMap<>();
        for (OutwardAllocRow r : allocRows) {
            byJournal.computeIfAbsent(r.journalId(), k -> new ArrayList<>()).add(r);
        }

        List<StatutoryDtos.Gstr1B2bRowDto> b2b = new ArrayList<>();
        List<StatutoryDtos.Gstr1B2clRowDto> b2cl = new ArrayList<>();
        Map<B2csKey, BucketAcc> b2csMap = new LinkedHashMap<>();
        List<StatutoryDtos.Gstr1CdnrRowDto> cdnr = new ArrayList<>();
        List<StatutoryDtos.Gstr1CdnrRowDto> cdnur = new ArrayList<>();
        List<StatutoryDtos.Gstr1ExportRowDto> exp = new ArrayList<>();
        Map<String, ExemptAcc> exemptMap = initTable8ExemptMap();

        Map<HsnKey, HsnAcc> hsnB2bMap = new LinkedHashMap<>();
        Map<HsnKey, HsnAcc> hsnB2cMap = new LinkedHashMap<>();

        BigDecimal totalTaxable = BigDecimal.ZERO;
        BigDecimal totalIgst = BigDecimal.ZERO;
        BigDecimal totalCgst = BigDecimal.ZERO;
        BigDecimal totalSgst = BigDecimal.ZERO;
        BigDecimal totalCess = BigDecimal.ZERO;

        String companyState = firstNonBlank(gstReg.stateCode(), "33");

        for (Map.Entry<UUID, List<OutwardAllocRow>> entry : byJournal.entrySet()) {
            UUID jId = entry.getKey();
            List<OutwardAllocRow> jRows = entry.getValue();
            OutwardAllocRow first = jRows.getFirst();
            boolean isNote = "CREDIT_NOTE".equals(first.baseCategory()) || "DEBIT_NOTE".equals(first.baseCategory());
            BigDecimal sign = "CREDIT_NOTE".equals(first.baseCategory()) ? BigDecimal.ONE.negate() : BigDecimal.ONE;
            boolean hasPartyGstin = first.partyGstin() != null && !first.partyGstin().isBlank();
            boolean isIntra = companyState.equals(first.posState());

            // Separate Table 8 Exempt/Nil/Non-GST rows so they NEVER leak into B2B/B2CS
            List<OutwardAllocRow> taxableRows = new ArrayList<>();
            for (OutwardAllocRow r : jRows) {
                if (isExemptOrNonGst(r.supplyNature())) {
                    String bucketKey = resolveTable8BucketKey(isIntra, hasPartyGstin);
                    ExemptAcc ex = exemptMap.get(bucketKey);
                    BigDecimal signedVal = r.assessableValue().multiply(sign);
                    if ("NIL_RATED".equals(r.supplyNature())) {
                        ex.nilRated = ex.nilRated.add(signedVal);
                    } else if ("EXEMPT".equals(r.supplyNature())) {
                        ex.exempt = ex.exempt.add(signedVal);
                    } else {
                        ex.nonGst = ex.nonGst.add(signedVal);
                    }
                    // Also include Exempt/Nil HSN in HSN summary (with 0% rate)
                    accumulateHsn(r, sign, hasPartyGstin, rulePack, hsnB2bMap, hsnB2cMap);
                } else {
                    taxableRows.add(r);
                }
            }
            if (taxableRows.isEmpty()) {
                continue;
            }

            BigDecimal invTaxable = BigDecimal.ZERO;
            BigDecimal invTax = BigDecimal.ZERO;
            for (OutwardAllocRow r : taxableRows) {
                invTaxable = invTaxable.add(r.assessableValue());
                invTax = invTax.add(r.igstAmount()).add(r.cgstAmount()).add(r.sgstAmount()).add(r.cessAmount());

                totalTaxable = totalTaxable.add(r.assessableValue().multiply(sign));
                totalIgst = totalIgst.add(r.igstAmount().multiply(sign));
                totalCgst = totalCgst.add(r.cgstAmount().multiply(sign));
                totalSgst = totalSgst.add(r.sgstAmount().multiply(sign));
                totalCess = totalCess.add(r.cessAmount().multiply(sign));

                accumulateHsn(r, sign, hasPartyGstin, rulePack, hsnB2bMap, hsnB2cMap);
            }
            BigDecimal invoiceTotalValue = invTaxable.add(invTax);

            Map<BigDecimal, BucketAcc> slabMap = new LinkedHashMap<>();
            for (OutwardAllocRow r : taxableRows) {
                slabMap.computeIfAbsent(r.gstRatePct().stripTrailingZeros(), k -> new BucketAcc()).add(
                    r.assessableValue(),
                    r.igstAmount(),
                    r.cgstAmount(),
                    r.sgstAmount(),
                    r.cessAmount()
                );
            }

            String primarySupply = taxableRows.getFirst().supplyNature();
            boolean isExportSupply = "EXPORT_WPAY".equals(primarySupply) || "EXPORT_WOPAY".equals(primarySupply);
            if (isNote) {
                String noteType = "CREDIT_NOTE".equals(first.baseCategory()) ? "C" : "D";
                boolean eligibleForCdnur = isExportSupply
                    || ("INTER_STATE_TAXABLE".equals(primarySupply)
                        && invoiceTotalValue.compareTo(rulePack.b2clInvoiceThresholdInr()) > 0);
                if (hasPartyGstin || eligibleForCdnur) {
                    for (Map.Entry<BigDecimal, BucketAcc> se : slabMap.entrySet()) {
                        BucketAcc b = se.getValue();
                        StatutoryDtos.Gstr1CdnrRowDto dto = new StatutoryDtos.Gstr1CdnrRowDto(
                            jId,
                            first.partyGstin(),
                            first.partyName(),
                            first.voucherNumber(),
                            first.voucherDate(),
                            noteType,
                            first.posState(),
                            ExactMoneyValidator.formatExactScale(invoiceTotalValue, scale),
                            ExactMoneyValidator.formatExactScale(b.taxable, scale),
                            ExactMoneyValidator.formatExactScale(b.igst, scale),
                            ExactMoneyValidator.formatExactScale(b.cgst, scale),
                            ExactMoneyValidator.formatExactScale(b.sgst, scale),
                            ExactMoneyValidator.formatExactScale(b.cess, scale),
                            first.originalInvoiceNo(),
                            first.originalInvoiceDate(),
                            first.cdnReasonCode(),
                            StatRulePackAndGstMasterService.formatRate2(se.getKey())
                        );
                        if (hasPartyGstin) {
                            cdnr.add(dto);
                        } else {
                            cdnur.add(dto);
                        }
                    }
                } else {
                    // Unregistered B2CS credit/debit notes net into Table 7 B2CS (never CDNUR!)
                    String splyTy = "INTER_STATE_TAXABLE".equals(primarySupply) ? "INTER" : "INTRA";
                    for (Map.Entry<BigDecimal, BucketAcc> se : slabMap.entrySet()) {
                        BucketAcc b = se.getValue();
                        B2csKey bk = new B2csKey(splyTy, first.posState(), se.getKey());
                        b2csMap.computeIfAbsent(bk, k -> new BucketAcc()).add(
                            b.taxable.multiply(sign),
                            b.igst.multiply(sign),
                            b.cgst.multiply(sign),
                            b.sgst.multiply(sign),
                            b.cess.multiply(sign)
                        );
                    }
                }
            } else if (isExportSupply) {
                String expType = firstNonBlank(
                    first.exportType(),
                    "EXPORT_WPAY".equals(primarySupply) ? "WPAY" : "WOPAY"
                );
                BucketAcc sumAll = new BucketAcc();
                for (BucketAcc b : slabMap.values()) {
                    sumAll.add(b.taxable, b.igst, b.cgst, b.sgst, b.cess);
                }
                exp.add(
                    new StatutoryDtos.Gstr1ExportRowDto(
                        jId,
                        expType,
                        first.voucherNumber(),
                        first.voucherDate(),
                        ExactMoneyValidator.formatExactScale(invoiceTotalValue, scale),
                        first.shippingPortCode(),
                        first.shippingBillNo(),
                        first.shippingBillDate(),
                        ExactMoneyValidator.formatExactScale(sumAll.taxable, scale),
                        ExactMoneyValidator.formatExactScale(sumAll.igst, scale),
                        ExactMoneyValidator.formatExactScale(sumAll.cess, scale)
                    )
                );
            } else if (hasPartyGstin
                || "SEZ_WPAY".equals(primarySupply)
                || "SEZ_WOPAY".equals(primarySupply)
                || "DEEMED_EXPORT".equals(primarySupply)) {
                for (Map.Entry<BigDecimal, BucketAcc> se : slabMap.entrySet()) {
                    BucketAcc b = se.getValue();
                    b2b.add(
                        new StatutoryDtos.Gstr1B2bRowDto(
                            jId,
                            first.partyGstin() == null ? "" : first.partyGstin(),
                            first.partyName(),
                            first.voucherNumber(),
                            first.voucherDate(),
                            ExactMoneyValidator.formatExactScale(invoiceTotalValue, scale),
                            first.posState(),
                            first.isRcm(),
                            StatRulePackAndGstMasterService.formatRate2(se.getKey()),
                            ExactMoneyValidator.formatExactScale(b.taxable, scale),
                            ExactMoneyValidator.formatExactScale(b.igst, scale),
                            ExactMoneyValidator.formatExactScale(b.cgst, scale),
                            ExactMoneyValidator.formatExactScale(b.sgst, scale),
                            ExactMoneyValidator.formatExactScale(b.cess, scale)
                        )
                    );
                }
            } else if ("INTER_STATE_TAXABLE".equals(primarySupply)
                && invoiceTotalValue.compareTo(rulePack.b2clInvoiceThresholdInr()) > 0) {
                for (Map.Entry<BigDecimal, BucketAcc> se : slabMap.entrySet()) {
                    BucketAcc b = se.getValue();
                    b2cl.add(
                        new StatutoryDtos.Gstr1B2clRowDto(
                            jId,
                            first.voucherNumber(),
                            first.voucherDate(),
                            ExactMoneyValidator.formatExactScale(invoiceTotalValue, scale),
                            first.posState(),
                            StatRulePackAndGstMasterService.formatRate2(se.getKey()),
                            ExactMoneyValidator.formatExactScale(b.taxable, scale),
                            ExactMoneyValidator.formatExactScale(b.igst, scale),
                            ExactMoneyValidator.formatExactScale(b.cess, scale)
                        )
                    );
                }
            } else {
                String splyTy = "INTER_STATE_TAXABLE".equals(primarySupply) ? "INTER" : "INTRA";
                for (Map.Entry<BigDecimal, BucketAcc> se : slabMap.entrySet()) {
                    BucketAcc b = se.getValue();
                    B2csKey bk = new B2csKey(splyTy, first.posState(), se.getKey());
                    b2csMap.computeIfAbsent(bk, k -> new BucketAcc()).add(
                        b.taxable,
                        b.igst,
                        b.cgst,
                        b.sgst,
                        b.cess
                    );
                }
            }
        }

        List<StatutoryDtos.Gstr1B2csRowDto> b2cs = new ArrayList<>();
        for (Map.Entry<B2csKey, BucketAcc> e : b2csMap.entrySet()) {
            B2csKey k = e.getKey();
            BucketAcc b = e.getValue();
            b2cs.add(
                new StatutoryDtos.Gstr1B2csRowDto(
                    k.supplyType(),
                    k.pos(),
                    StatRulePackAndGstMasterService.formatRate2(k.ratePct()),
                    ExactMoneyValidator.formatExactScale(b.taxable, scale),
                    ExactMoneyValidator.formatExactScale(b.igst, scale),
                    ExactMoneyValidator.formatExactScale(b.cgst, scale),
                    ExactMoneyValidator.formatExactScale(b.sgst, scale),
                    ExactMoneyValidator.formatExactScale(b.cess, scale)
                )
            );
        }

        List<StatutoryDtos.Gstr1AdvanceRowDto> at = loadGstr1AdvancesReceived(
            companyId, window.fromDate(), window.toDate(), gstRegistrationId, companyState, scale
        );
        List<StatutoryDtos.Gstr1AdvanceRowDto> atadj = loadGstr1AdvancesAdjusted(
            companyId, window.fromDate(), window.toDate(), gstRegistrationId, companyState, scale
        );
        List<StatutoryDtos.Gstr1ExemptSummaryRowDto> exemptRows = buildTable8ExemptDtos(exemptMap, scale);

        List<StatutoryDtos.Gstr1HsnSummaryRowDto> hsnB2b = toHsnDtoList(hsnB2bMap, scale);
        List<StatutoryDtos.Gstr1HsnSummaryRowDto> hsnB2c = toHsnDtoList(hsnB2cMap, scale);
        List<StatutoryDtos.Gstr1DocSummaryRowDto> docSummary = loadGstr1DocumentSummary(
            companyId,
            window.fromDate(),
            window.toDate(),
            gstRegistrationId
        );
        int uncertainCount = (int) computationService.listUncertainTransactions(
            principal,
            companyId,
            window.fromDate(),
            window.toDate(),
            gstRegistrationId
        ).stream()
            .filter(u -> u.voucherTypeName() == null
                || !"purchase".equalsIgnoreCase(u.voucherTypeName().trim()))
            .count();

        BigDecimal totalTax = totalIgst.add(totalCgst).add(totalSgst).add(totalCess);
        return new StatutoryDtos.Gstr1ReportDto(
            window.fromDate(),
            window.toDate(),
            gstReg.id(),
            gstReg.gstin(),
            List.copyOf(b2b),
            List.copyOf(b2cl),
            List.copyOf(b2cs),
            List.copyOf(cdnr),
            List.copyOf(cdnur),
            List.copyOf(exp),
            hsnB2b,
            hsnB2c,
            docSummary,
            uncertainCount,
            ExactMoneyValidator.formatExactScale(totalTaxable.setScale(scale, RoundingMode.HALF_UP), scale),
            ExactMoneyValidator.formatExactScale(totalIgst.setScale(scale, RoundingMode.HALF_UP), scale),
            ExactMoneyValidator.formatExactScale(totalCgst.setScale(scale, RoundingMode.HALF_UP), scale),
            ExactMoneyValidator.formatExactScale(totalSgst.setScale(scale, RoundingMode.HALF_UP), scale),
            ExactMoneyValidator.formatExactScale(totalCess.setScale(scale, RoundingMode.HALF_UP), scale),
            ExactMoneyValidator.formatExactScale(totalTax.setScale(scale, RoundingMode.HALF_UP), scale),
            at,
            atadj,
            exemptRows
        );
    }

    public byte[] exportGstr1Json(
        MoneyCraftPrincipal principal,
        UUID companyId,
        LocalDate fromDate,
        LocalDate toDate,
        UUID gstRegistrationId
    ) {
        StatutoryDtos.Gstr1ReportDto report = getGstr1(principal, companyId, fromDate, toDate, gstRegistrationId);
        Map<String, Object> portalPayload = buildCanonicalGstr1Payload(report, jcsCanonicalizer);
        try {
            return objectMapper.writerWithDefaultPrettyPrinter()
                .writeValueAsString(portalPayload)
                .getBytes(StandardCharsets.UTF_8);
        } catch (JacksonException ex) {
            throw new IllegalStateException("Failed to serialize GSTR-1 portal JSON", ex);
        }
    }

    /**
     * Builds canonical GSTN Offline Tool v3.1.6 GSTR-1 JSON with a real RFC 8785 JCS SHA-256 hash.
     */
    public static Map<String, Object> buildCanonicalGstr1Payload(
        StatutoryDtos.Gstr1ReportDto report,
        JcsCanonicalizer canonicalizer
    ) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("gstin", report.gstin() != null ? report.gstin() : "");
        body.put("fp", FILING_PERIOD_FMT.format(report.toDate()));
        body.put("version", "GST3.1.6");

        // B2B grouped by recipient ctin -> inv[] -> itms[]
        Map<String, Map<String, List<StatutoryDtos.Gstr1B2bRowDto>>> b2bGrouped = new LinkedHashMap<>();
        for (StatutoryDtos.Gstr1B2bRowDto row : report.b2b()) {
            String ctin = row.partyGstin() == null ? "" : row.partyGstin();
            String invKey = row.invoiceNumber() + "|" + row.invoiceDate();
            b2bGrouped.computeIfAbsent(ctin, k -> new LinkedHashMap<>())
                .computeIfAbsent(invKey, k -> new ArrayList<>())
                .add(row);
        }
        List<Map<String, Object>> b2bJson = new ArrayList<>();
        for (Map.Entry<String, Map<String, List<StatutoryDtos.Gstr1B2bRowDto>>> ce : b2bGrouped.entrySet()) {
            List<Map<String, Object>> invList = new ArrayList<>();
            for (List<StatutoryDtos.Gstr1B2bRowDto> slabs : ce.getValue().values()) {
                StatutoryDtos.Gstr1B2bRowDto first = slabs.getFirst();
                List<Map<String, Object>> itms = new ArrayList<>();
                int itemNo = 1;
                for (StatutoryDtos.Gstr1B2bRowDto s : slabs) {
                    Map<String, Object> det = new LinkedHashMap<>();
                    det.put("rt", new BigDecimal(s.gstRatePct()));
                    det.put("txval", new BigDecimal(s.taxableValue()));
                    det.put("iamt", new BigDecimal(s.igstAmount()));
                    det.put("camt", new BigDecimal(s.cgstAmount()));
                    det.put("samt", new BigDecimal(s.sgstAmount()));
                    det.put("csamt", new BigDecimal(s.cessAmount()));
                    Map<String, Object> itm = new LinkedHashMap<>();
                    itm.put("num", itemNo * 100 + itemNo);
                    itm.put("itm_det", det);
                    itms.add(itm);
                    itemNo++;
                }
                Map<String, Object> inv = new LinkedHashMap<>();
                inv.put("inum", first.invoiceNumber());
                inv.put("idt", formatGstnDate(first.invoiceDate()));
                inv.put("val", new BigDecimal(first.invoiceValue()));
                inv.put("pos", first.placeOfSupply());
                inv.put("rchrg", first.reverseCharge() ? "Y" : "N");
                inv.put("inv_typ", "R");
                inv.put("itms", itms);
                invList.add(inv);
            }
            Map<String, Object> partyNode = new LinkedHashMap<>();
            partyNode.put("ctin", ce.getKey());
            partyNode.put("inv", invList);
            b2bJson.add(partyNode);
        }
        body.put("b2b", b2bJson);

        // B2CL grouped by pos
        Map<String, List<StatutoryDtos.Gstr1B2clRowDto>> b2clByPos = new LinkedHashMap<>();
        for (StatutoryDtos.Gstr1B2clRowDto row : report.b2cl()) {
            b2clByPos.computeIfAbsent(row.placeOfSupply(), k -> new ArrayList<>()).add(row);
        }
        List<Map<String, Object>> b2clJson = new ArrayList<>();
        for (Map.Entry<String, List<StatutoryDtos.Gstr1B2clRowDto>> pe : b2clByPos.entrySet()) {
            List<Map<String, Object>> invList = new ArrayList<>();
            for (StatutoryDtos.Gstr1B2clRowDto r : pe.getValue()) {
                Map<String, Object> det = new LinkedHashMap<>();
                det.put("rt", new BigDecimal(r.gstRatePct()));
                det.put("txval", new BigDecimal(r.taxableValue()));
                det.put("iamt", new BigDecimal(r.igstAmount()));
                det.put("csamt", new BigDecimal(r.cessAmount()));
                Map<String, Object> inv = new LinkedHashMap<>();
                inv.put("inum", r.invoiceNumber());
                inv.put("idt", formatGstnDate(r.invoiceDate()));
                inv.put("val", new BigDecimal(r.invoiceValue()));
                inv.put("itms", List.of(Map.of("num", 101, "itm_det", det)));
                invList.add(inv);
            }
            b2clJson.add(Map.of("pos", pe.getKey(), "inv", invList));
        }
        body.put("b2cl", b2clJson);

        // B2CS
        List<Map<String, Object>> b2csJson = new ArrayList<>();
        for (StatutoryDtos.Gstr1B2csRowDto r : report.b2cs()) {
            Map<String, Object> node = new LinkedHashMap<>();
            node.put("sply_ty", r.supplyType());
            node.put("pos", r.placeOfSupply());
            node.put("typ", "OE");
            node.put("rt", new BigDecimal(r.gstRatePct()));
            node.put("txval", new BigDecimal(r.taxableValue()));
            node.put("iamt", new BigDecimal(r.igstAmount()));
            node.put("camt", new BigDecimal(r.cgstAmount()));
            node.put("samt", new BigDecimal(r.sgstAmount()));
            node.put("csamt", new BigDecimal(r.cessAmount()));
            b2csJson.add(node);
        }
        body.put("b2cs", b2csJson);

        // CDNR grouped by ctin
        Map<String, List<StatutoryDtos.Gstr1CdnrRowDto>> cdnrByCtin = new LinkedHashMap<>();
        for (StatutoryDtos.Gstr1CdnrRowDto r : report.cdnr()) {
            cdnrByCtin.computeIfAbsent(r.partyGstin() == null ? "" : r.partyGstin(), k -> new ArrayList<>()).add(r);
        }
        List<Map<String, Object>> cdnrJson = new ArrayList<>();
        for (Map.Entry<String, List<StatutoryDtos.Gstr1CdnrRowDto>> ce : cdnrByCtin.entrySet()) {
            List<Map<String, Object>> notes = new ArrayList<>();
            for (StatutoryDtos.Gstr1CdnrRowDto r : ce.getValue()) {
                notes.add(buildCdnNoteNode(r, false));
            }
            cdnrJson.add(Map.of("ctin", ce.getKey(), "nt", notes));
        }
        body.put("cdnr", cdnrJson);

        // CDNUR
        List<Map<String, Object>> cdnurJson = new ArrayList<>();
        for (StatutoryDtos.Gstr1CdnrRowDto r : report.cdnur()) {
            cdnurJson.add(buildCdnNoteNode(r, true));
        }
        body.put("cdnur", cdnurJson);

        // EXP grouped by exp_typ
        Map<String, List<StatutoryDtos.Gstr1ExportRowDto>> expByType = new LinkedHashMap<>();
        for (StatutoryDtos.Gstr1ExportRowDto r : report.exp()) {
            expByType.computeIfAbsent(r.exportType() == null ? "WOPAY" : r.exportType(), k -> new ArrayList<>()).add(r);
        }
        List<Map<String, Object>> expJson = new ArrayList<>();
        for (Map.Entry<String, List<StatutoryDtos.Gstr1ExportRowDto>> ee : expByType.entrySet()) {
            List<Map<String, Object>> invs = new ArrayList<>();
            for (StatutoryDtos.Gstr1ExportRowDto r : ee.getValue()) {
                Map<String, Object> inv = new LinkedHashMap<>();
                inv.put("inum", r.invoiceNumber());
                inv.put("idt", formatGstnDate(r.invoiceDate()));
                inv.put("val", new BigDecimal(r.invoiceValue()));
                if (r.portCode() != null && !r.portCode().isBlank()) {
                    inv.put("sbpcode", r.portCode());
                }
                if (r.shippingBillNo() != null && !r.shippingBillNo().isBlank()) {
                    inv.put("sbnum", r.shippingBillNo());
                }
                if (r.shippingBillDate() != null) {
                    inv.put("sbdt", formatGstnDate(r.shippingBillDate()));
                }
                Map<String, Object> itm = new LinkedHashMap<>();
                itm.put("txval", new BigDecimal(r.taxableValue()));
                itm.put("iamt", new BigDecimal(r.igstAmount()));
                itm.put("csamt", new BigDecimal(r.cessAmount()));
                inv.put("itms", List.of(itm));
                invs.add(inv);
            }
            expJson.add(Map.of("exp_typ", ee.getKey(), "inv", invs));
        }
        body.put("exp", expJson);

        // Table 11A (at) & 11B (txpd)
        body.put("at", buildGstnAdvanceJson(report.at(), false));
        body.put("txpd", buildGstnAdvanceJson(report.atadj(), true));

        // Table 8 Nil / Exempt / Non-GST
        List<Map<String, Object>> nilInv = new ArrayList<>();
        for (StatutoryDtos.Gstr1ExemptSummaryRowDto ex : report.exempt()) {
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("sply_ty", mapTable8GstnSupplyType(ex.supplyCategory()));
            row.put("nil_amt", new BigDecimal(ex.nilRatedAmount()));
            row.put("expt_amt", new BigDecimal(ex.exemptedAmount()));
            row.put("ngsup_amt", new BigDecimal(ex.nonGstAmount()));
            nilInv.add(row);
        }
        body.put("nil", Map.of("inv", nilInv));

        // Table 12 Phase III bifurcated HSN (hsn_b2b & hsn_b2c)
        Map<String, Object> hsnNode = new LinkedHashMap<>();
        hsnNode.put("hsn_b2b", buildGstnHsnList(report.hsnB2b()));
        hsnNode.put("hsn_b2c", buildGstnHsnList(report.hsnB2c()));
        body.put("hsn", hsnNode);

        // Table 13 Document Summary (doc_issue)
        List<Map<String, Object>> docDet = new ArrayList<>();
        int docNum = 1;
        for (StatutoryDtos.Gstr1DocSummaryRowDto d : report.documentSummary()) {
            Map<String, Object> docsEntry = new LinkedHashMap<>();
            docsEntry.put("num", docNum);
            docsEntry.put("from", d.serialFrom());
            docsEntry.put("to", d.serialTo());
            docsEntry.put("totnum", d.totalCount());
            docsEntry.put("cancel", d.cancelledCount());
            docsEntry.put("net_issue", d.netIssuedCount());
            Map<String, Object> det = new LinkedHashMap<>();
            det.put("doc_num", mapGstr1DocNum(d.baseCategory()));
            det.put("doc_typ", d.documentNature());
            det.put("docs", List.of(docsEntry));
            docDet.add(det);
            docNum++;
        }
        body.put("doc_issue", Map.of("doc_det", docDet));

        // Real SHA-256 integrity hash computed over canonical RFC 8785 JCS body (NEVER hardcoded "hash")
        String canonicalJson = canonicalizer.canonicalizeObject(body);
        String sha256Hex = JcsCanonicalizer.toHex(
            canonicalizer.sha256(canonicalJson.getBytes(StandardCharsets.UTF_8))
        );

        Map<String, Object> finalPayload = new LinkedHashMap<>();
        finalPayload.put("gstin", body.get("gstin"));
        finalPayload.put("fp", body.get("fp"));
        finalPayload.put("version", body.get("version"));
        finalPayload.put("hash", sha256Hex);
        finalPayload.put("b2b", body.get("b2b"));
        finalPayload.put("b2cl", body.get("b2cl"));
        finalPayload.put("b2cs", body.get("b2cs"));
        finalPayload.put("cdnr", body.get("cdnr"));
        finalPayload.put("cdnur", body.get("cdnur"));
        finalPayload.put("exp", body.get("exp"));
        finalPayload.put("at", body.get("at"));
        finalPayload.put("txpd", body.get("txpd"));
        finalPayload.put("nil", body.get("nil"));
        finalPayload.put("hsn", body.get("hsn"));
        finalPayload.put("doc_issue", body.get("doc_issue"));
        return finalPayload;
    }

    /**
     * Natural numeric comparator for Table 13 voucher serial ranges so {@code "INV-2" < "INV-10"}.
     */
    public static int compareNaturalVoucherNumbers(String a, String b) {
        String left = a == null ? "" : a.trim();
        String right = b == null ? "" : b.trim();
        Matcher m1 = NATURAL_TOKEN_PATTERN.matcher(left);
        Matcher m2 = NATURAL_TOKEN_PATTERN.matcher(right);
        while (m1.find() && m2.find()) {
            String t1 = m1.group();
            String t2 = m2.group();
            boolean d1 = Character.isDigit(t1.charAt(0));
            boolean d2 = Character.isDigit(t2.charAt(0));
            int cmp;
            if (d1 && d2) {
                BigDecimal n1 = new BigDecimal(t1);
                BigDecimal n2 = new BigDecimal(t2);
                cmp = n1.compareTo(n2);
                if (cmp == 0) {
                    cmp = Integer.compare(t1.length(), t2.length());
                }
            } else {
                cmp = t1.compareToIgnoreCase(t2);
            }
            if (cmp != 0) {
                return cmp;
            }
        }
        return Integer.compare(left.length(), right.length());
    }

    // -------------------------------------------------------------------------
    // 2. GSTR-2B Reconciliation Engine (`import`, `reconciliation`, `match`)
    // -------------------------------------------------------------------------

    public StatutoryDtos.Gstr2bReconciliationResponseDto importGstr2b(
        MoneyCraftPrincipal actor,
        UUID companyId,
        StatutoryDtos.Gstr2bImportRequest request
    ) {
        authorityGuard.assertWritable();
        CompanyMasterSequenceHelper.requireMasterWriteRole(rbacGuard, actor, companyId);
        if (request == null) {
            throw new MoneyCraftException(
                HttpStatus.UNPROCESSABLE_ENTITY,
                "MC-GSTR2B-PAYLOAD-EMPTY",
                "GSTR-2B Payload Required",
                "Provide GSTR-2B entries or canonical GSTN GSTR-2B JSON data."
            );
        }

        List<ParsedGstr2bRow> parsedRows = extractGstr2bRows(request);
        if (parsedRows.isEmpty()) {
            throw new MoneyCraftException(
                HttpStatus.UNPROCESSABLE_ENTITY,
                "MC-GSTR2B-PAYLOAD-EMPTY",
                "GSTR-2B Entries Empty",
                "No valid GSTR-2B supplier rows were found in the payload."
            );
        }

        return businessTxTemplate.execute(tx -> {
            int scale = sequenceHelper.readCompanyCurrencyMeta(companyId).currencyScale();
            UUID regId = request.gstRegistrationId() != null
                ? request.gstRegistrationId()
                : rulePackAndGstMasterService.resolveDefaultCompanyGstinId(companyId, LocalDate.now());
            if (regId == null) {
                throw new MoneyCraftException(
                    HttpStatus.UNPROCESSABLE_ENTITY,
                    "MC-GSTR2B-GST-REG-REQUIRED",
                    "Company GST Registration Required",
                    "Configure at least one company GSTIN registration before importing GSTR-2B."
                );
            }
            StatRulePackAndGstMasterService.GstRegContext regCtx =
                rulePackAndGstMasterService.resolveRegistrationOrCompanyFallback(companyId, regId, LocalDate.now());

            String payloadGstin = extractGstr2bRecipientGstin(request);
            if (payloadGstin != null && regCtx.gstin() != null
                && !payloadGstin.equalsIgnoreCase(regCtx.gstin().trim())) {
                throw new MoneyCraftException(
                    HttpStatus.UNPROCESSABLE_ENTITY,
                    "MC-GSTR2B-GSTIN-MISMATCH",
                    "GSTR-2B Recipient GSTIN Mismatch",
                    "Imported GSTR-2B GSTIN '" + payloadGstin
                        + "' does not match selected company GSTIN '" + regCtx.gstin() + "'."
                );
            }

            String returnPeriod = normalizeFilingPeriod(
                firstNonBlank(request.returnPeriod(), extractGstr2bReturnPeriod(request)),
                LocalDate.now()
            );
            BigDecimal tolerance = parseTolerance(request.toleranceAmount(), scale);
            String filename = firstNonBlank(request.sourceFilename(), "gstr2b-" + returnPeriod + ".json");

            ensureActorProjected(actor);
            UUID batchId = UUID.randomUUID();
            businessJdbcTemplate.update(
                """
                INSERT INTO mc_gstr2b_import_batch (
                    id, company_id, gst_registration_id, return_period,
                    imported_by, source_filename, row_count, tolerance_amount
                ) VALUES (?, ?, ?, ?, ?, ?, ?, ?)
                """,
                batchId,
                companyId,
                regId,
                returnPeriod,
                actor.principalId(),
                filename,
                parsedRows.size(),
                tolerance
            );

            List<BookPurchaseCandidate> bookCandidates = loadBookPurchaseCandidatesForGstr2b(
                companyId, regId, returnPeriod
            );

            for (ParsedGstr2bRow row : parsedRows) {
                String supplierGstin = ExactMoneyValidator.validatePartyGstin(row.supplierGstin(), null);
                BigDecimal taxable = row.taxableValue().setScale(scale, RoundingMode.HALF_UP);
                BigDecimal igst = row.igst().setScale(scale, RoundingMode.HALF_UP);
                BigDecimal cgst = row.cgst().setScale(scale, RoundingMode.HALF_UP);
                BigDecimal sgst = row.sgst().setScale(scale, RoundingMode.HALF_UP);
                BigDecimal cess = row.cess().setScale(scale, RoundingMode.HALF_UP);

                Gstr2bMatchOutcome outcome = matchAgainstBookCandidates(
                    supplierGstin,
                    row.invoiceNumber(),
                    taxable,
                    igst,
                    cgst,
                    sgst,
                    cess,
                    tolerance,
                    bookCandidates
                );

                businessJdbcTemplate.update(
                    """
                    INSERT INTO mc_gstr2b_entry (
                        id, company_id, batch_id, gst_registration_id, return_period,
                        supplier_gstin, supplier_name, doc_type, invoice_number, invoice_date,
                        place_of_supply, reverse_charge, taxable_value, igst_amount, cgst_amount,
                        sgst_amount, cess_amount, itc_availability, match_status,
                        matched_journal_id, mismatch_reason, manual_override, version_no
                    ) VALUES (
                        ?, ?, ?, ?, ?,
                        ?, ?, ?, ?, ?,
                        ?, ?, ?, ?, ?,
                        ?, ?, ?, ?,
                        ?, ?, false, 1
                    )
                    ON CONFLICT (company_id, gst_registration_id, return_period,
                                 supplier_gstin, doc_type, invoice_number, invoice_date)
                    DO UPDATE SET
                        batch_id = EXCLUDED.batch_id,
                        supplier_name = EXCLUDED.supplier_name,
                        place_of_supply = EXCLUDED.place_of_supply,
                        reverse_charge = EXCLUDED.reverse_charge,
                        taxable_value = EXCLUDED.taxable_value,
                        igst_amount = EXCLUDED.igst_amount,
                        cgst_amount = EXCLUDED.cgst_amount,
                        sgst_amount = EXCLUDED.sgst_amount,
                        cess_amount = EXCLUDED.cess_amount,
                        itc_availability = EXCLUDED.itc_availability,
                        match_status = CASE
                            WHEN mc_gstr2b_entry.manual_override THEN mc_gstr2b_entry.match_status
                            ELSE EXCLUDED.match_status
                        END,
                        matched_journal_id = CASE
                            WHEN mc_gstr2b_entry.manual_override THEN mc_gstr2b_entry.matched_journal_id
                            ELSE EXCLUDED.matched_journal_id
                        END,
                        mismatch_reason = CASE
                            WHEN mc_gstr2b_entry.manual_override THEN mc_gstr2b_entry.mismatch_reason
                            ELSE EXCLUDED.mismatch_reason
                        END,
                        version_no = mc_gstr2b_entry.version_no + 1,
                        updated_at = clock_timestamp()
                    """,
                    UUID.randomUUID(),
                    companyId,
                    batchId,
                    regId,
                    returnPeriod,
                    supplierGstin,
                    row.supplierName(),
                    row.docType(),
                    row.invoiceNumber(),
                    row.invoiceDate(),
                    row.placeOfSupply(),
                    row.reverseCharge(),
                    taxable,
                    igst,
                    cgst,
                    sgst,
                    cess,
                    row.itcAvailability(),
                    outcome.status(),
                    outcome.matchedVoucherId(),
                    outcome.mismatchReason()
                );
            }

            auditChainService.appendCompanyEvent(
                companyId,
                actor.principalId(),
                actor.kind(),
                "GSTR2B_IMPORT",
                "GSTR2B_BATCH",
                batchId.toString(),
                "SUCCESS",
                null,
                Map.of(
                    "returnPeriod", returnPeriod,
                    "rowCount", parsedRows.size(),
                    "toleranceAmount", ExactMoneyValidator.formatExactScale(tolerance, scale)
                )
            );

            return getGstr2bReconciliation(
                actor,
                companyId,
                regId,
                returnPeriod,
                null,
                ExactMoneyValidator.formatExactScale(tolerance, scale)
            );
        });
    }

    public StatutoryDtos.Gstr2bReconciliationResponseDto getGstr2bReconciliation(
        MoneyCraftPrincipal principal,
        UUID companyId,
        UUID rawGstRegistrationId,
        String rawReturnPeriod,
        String rawStatus,
        String rawTolerance
    ) {
        rbacGuard.requireCompanyAccess(principal, companyId);
        int scale = sequenceHelper.readCompanyCurrencyMeta(companyId).currencyScale();
        String returnPeriod = normalizeFilingPeriod(rawReturnPeriod, LocalDate.now());
        BigDecimal tolerance = parseTolerance(rawTolerance, scale);
        DateWindow window = resolveDateWindow(companyId, null, null, returnPeriod);

        UUID regId = rawGstRegistrationId != null
            ? rawGstRegistrationId
            : rulePackAndGstMasterService.resolveDefaultCompanyGstinId(companyId, window.toDate());
        StatRulePackAndGstMasterService.GstRegContext regCtx =
            rulePackAndGstMasterService.resolveRegistrationOrCompanyFallback(companyId, regId, window.toDate());

        String statusFilter = null;
        if (rawStatus != null && !rawStatus.isBlank() && !"ALL".equalsIgnoreCase(rawStatus.trim())) {
            statusFilter = rawStatus.trim().toUpperCase(Locale.ROOT);
            if (!VALID_GSTR2B_STATUSES.contains(statusFilter)) {
                throw new MoneyCraftException(
                    HttpStatus.BAD_REQUEST,
                    "MC-GSTR2B-STATUS-INVALID",
                    "Invalid GSTR-2B Status Filter",
                    "status must be one of " + VALID_GSTR2B_STATUSES + " or ALL."
                );
            }
        }

        List<Object> params = new ArrayList<>();
        params.add(companyId);
        params.add(returnPeriod);
        StringBuilder where = new StringBuilder("e.company_id = ? AND e.return_period = ?");
        if (regId != null) {
            where.append(" AND e.gst_registration_id = ?");
            params.add(regId);
        }

        List<BookPurchaseCandidate> bookCandidates = loadBookPurchaseCandidatesForGstr2b(
            companyId, regId, returnPeriod
        );
        Map<UUID, BookPurchaseCandidate> booksById = new HashMap<>();
        for (BookPurchaseCandidate b : bookCandidates) {
            booksById.put(b.journalId(), b);
        }

        List<StatutoryDtos.Gstr2bReconciliationRowDto> allRows = new ArrayList<>();
        Set<UUID> matchedBookIds = new HashSet<>();

        int matchedCount = 0;
        int mismatchedCount = 0;
        int onlyIn2bCount = 0;
        BigDecimal portalTotalTaxable = BigDecimal.ZERO;
        BigDecimal portalTotalTax = BigDecimal.ZERO;
        BigDecimal booksTotalTaxable = BigDecimal.ZERO;
        BigDecimal booksTotalTax = BigDecimal.ZERO;

        List<Map<String, Object>> entryRows = businessJdbcTemplate.queryForList(
            """
            SELECT e.id, e.batch_id, e.gst_registration_id, e.return_period, e.supplier_gstin,
                   COALESCE(e.supplier_name, e.supplier_gstin) AS supplier_name,
                   e.doc_type, e.invoice_number, e.invoice_date, e.place_of_supply,
                   e.reverse_charge, e.taxable_value, e.igst_amount, e.cgst_amount,
                   e.sgst_amount, e.cess_amount, e.itc_availability,
                   e.match_status, e.matched_journal_id, e.mismatch_reason,
                   e.manual_override, e.version_no
              FROM mc_gstr2b_entry e
             WHERE
            """ + where + " ORDER BY e.invoice_date ASC, e.invoice_number ASC",
            params.toArray()
        );

        UUID latestBatchId = null;
        for (Map<String, Object> r : entryRows) {
            UUID entryId = (UUID) r.get("id");
            UUID rowBatchId = (UUID) r.get("batch_id");
            if (latestBatchId == null && rowBatchId != null) {
                latestBatchId = rowBatchId;
            }
            String supplierGstin = (String) r.get("supplier_gstin");
            String invNo = (String) r.get("invoice_number");
            LocalDate invDate = LocalDate.parse(r.get("invoice_date").toString());
            BigDecimal pTaxable = ((BigDecimal) r.get("taxable_value")).setScale(scale, RoundingMode.HALF_UP);
            BigDecimal pIgst = ((BigDecimal) r.get("igst_amount")).setScale(scale, RoundingMode.HALF_UP);
            BigDecimal pCgst = ((BigDecimal) r.get("cgst_amount")).setScale(scale, RoundingMode.HALF_UP);
            BigDecimal pSgst = ((BigDecimal) r.get("sgst_amount")).setScale(scale, RoundingMode.HALF_UP);
            BigDecimal pCess = ((BigDecimal) r.get("cess_amount")).setScale(scale, RoundingMode.HALF_UP);
            BigDecimal pTax = pIgst.add(pCgst).add(pSgst).add(pCess);

            boolean manualOverride = Boolean.TRUE.equals(r.get("manual_override"));
            UUID linkedId = (UUID) r.get("matched_journal_id");
            String effectiveStatus = (String) r.get("match_status");
            String mismatchReason = (String) r.get("mismatch_reason");

            BookPurchaseCandidate book = linkedId != null ? booksById.get(linkedId) : null;
            if (!manualOverride) {
                Gstr2bMatchOutcome liveOutcome = book != null
                    ? evaluateGstr2bMatch(
                        pTaxable, pIgst, pCgst, pSgst, pCess,
                        book.taxable(), book.igst(), book.cgst(), book.sgst(), book.cess(),
                        tolerance
                    )
                    : matchAgainstBookCandidates(
                        supplierGstin, invNo, pTaxable, pIgst, pCgst, pSgst, pCess, tolerance, bookCandidates
                    );
                effectiveStatus = liveOutcome.status();
                mismatchReason = liveOutcome.mismatchReason();
                if (book == null && liveOutcome.matchedVoucherId() != null) {
                    linkedId = liveOutcome.matchedVoucherId();
                    book = booksById.get(linkedId);
                }
            }

            if (linkedId != null) {
                matchedBookIds.add(linkedId);
            }

            portalTotalTaxable = portalTotalTaxable.add(pTaxable);
            portalTotalTax = portalTotalTax.add(pTax);
            if ("MATCHED".equals(effectiveStatus)) {
                matchedCount++;
            } else if ("MISMATCHED".equals(effectiveStatus)) {
                mismatchedCount++;
            } else {
                onlyIn2bCount++;
            }

            BigDecimal bTaxable = book == null ? null : book.taxable().setScale(scale, RoundingMode.HALF_UP);
            BigDecimal bIgst = book == null ? null : book.igst().setScale(scale, RoundingMode.HALF_UP);
            BigDecimal bCgst = book == null ? null : book.cgst().setScale(scale, RoundingMode.HALF_UP);
            BigDecimal bSgst = book == null ? null : book.sgst().setScale(scale, RoundingMode.HALF_UP);
            BigDecimal bCess = book == null ? null : book.cess().setScale(scale, RoundingMode.HALF_UP);
            BigDecimal bTax = book == null ? null : book.totalTax().setScale(scale, RoundingMode.HALF_UP);
            BigDecimal taxVariance = bTax == null ? pTax : pTax.subtract(bTax);

            allRows.add(
                new StatutoryDtos.Gstr2bReconciliationRowDto(
                    entryId,
                    rowBatchId,
                    (UUID) r.get("gst_registration_id"),
                    (String) r.get("return_period"),
                    supplierGstin,
                    (String) r.get("supplier_name"),
                    (String) r.get("doc_type"),
                    invNo,
                    invDate,
                    (String) r.get("place_of_supply"),
                    Boolean.TRUE.equals(r.get("reverse_charge")),
                    (String) r.get("itc_availability"),
                    ExactMoneyValidator.formatExactScale(pTaxable, scale),
                    ExactMoneyValidator.formatExactScale(pIgst, scale),
                    ExactMoneyValidator.formatExactScale(pCgst, scale),
                    ExactMoneyValidator.formatExactScale(pSgst, scale),
                    ExactMoneyValidator.formatExactScale(pCess, scale),
                    ExactMoneyValidator.formatExactScale(pTax, scale),
                    bTaxable == null ? null : ExactMoneyValidator.formatExactScale(bTaxable, scale),
                    bIgst == null ? null : ExactMoneyValidator.formatExactScale(bIgst, scale),
                    bCgst == null ? null : ExactMoneyValidator.formatExactScale(bCgst, scale),
                    bSgst == null ? null : ExactMoneyValidator.formatExactScale(bSgst, scale),
                    bCess == null ? null : ExactMoneyValidator.formatExactScale(bCess, scale),
                    bTax == null ? null : ExactMoneyValidator.formatExactScale(bTax, scale),
                    ExactMoneyValidator.formatExactScale(taxVariance, scale),
                    effectiveStatus,
                    linkedId,
                    book != null ? book.voucherNumber() : null,
                    mismatchReason,
                    manualOverride,
                    ((Number) r.get("version_no")).longValue()
                )
            );
        }

        int onlyInBooksCount = 0;
        for (BookPurchaseCandidate b : bookCandidates) {
            booksTotalTaxable = booksTotalTaxable.add(b.taxable().setScale(scale, RoundingMode.HALF_UP));
            booksTotalTax = booksTotalTax.add(b.totalTax().setScale(scale, RoundingMode.HALF_UP));
            if (!matchedBookIds.contains(b.journalId())) {
                onlyInBooksCount++;
                BigDecimal bTaxable = b.taxable().setScale(scale, RoundingMode.HALF_UP);
                BigDecimal bIgst = b.igst().setScale(scale, RoundingMode.HALF_UP);
                BigDecimal bCgst = b.cgst().setScale(scale, RoundingMode.HALF_UP);
                BigDecimal bSgst = b.sgst().setScale(scale, RoundingMode.HALF_UP);
                BigDecimal bCess = b.cess().setScale(scale, RoundingMode.HALF_UP);
                BigDecimal bTax = b.totalTax().setScale(scale, RoundingMode.HALF_UP);
                String zeroStr = ExactMoneyValidator.formatExactScale(BigDecimal.ZERO, scale);
                allRows.add(
                    new StatutoryDtos.Gstr2bReconciliationRowDto(
                        null,
                        latestBatchId,
                        regCtx.id(),
                        returnPeriod,
                        b.supplierGstin(),
                        b.supplierName(),
                        "DEBIT_NOTE".equals(b.baseCategory()) ? "CDNR" : "B2B",
                        firstNonBlank(b.supplierInvoiceNo(), b.voucherNumber()),
                        b.voucherDate(),
                        b.posState(),
                        b.isRcm(),
                        "N",
                        zeroStr,
                        zeroStr,
                        zeroStr,
                        zeroStr,
                        zeroStr,
                        zeroStr,
                        ExactMoneyValidator.formatExactScale(bTaxable, scale),
                        ExactMoneyValidator.formatExactScale(bIgst, scale),
                        ExactMoneyValidator.formatExactScale(bCgst, scale),
                        ExactMoneyValidator.formatExactScale(bSgst, scale),
                        ExactMoneyValidator.formatExactScale(bCess, scale),
                        ExactMoneyValidator.formatExactScale(bTax, scale),
                        ExactMoneyValidator.formatExactScale(bTax.negate(), scale),
                        "AVAILABLE_ONLY_IN_BOOKS",
                        b.journalId(),
                        b.voucherNumber(),
                        "Invoice recorded in books but missing from GSTR-2B return period " + returnPeriod,
                        false,
                        1L
                    )
                );
            }
        }

        String finalStatusFilter = statusFilter;
        List<StatutoryDtos.Gstr2bReconciliationRowDto> filtered = finalStatusFilter == null
            ? allRows
            : allRows.stream().filter(row -> finalStatusFilter.equals(row.matchStatus())).toList();

        StatutoryDtos.Gstr2bReconciliationSummaryDto summary = new StatutoryDtos.Gstr2bReconciliationSummaryDto(
            allRows.size(),
            matchedCount,
            mismatchedCount,
            onlyIn2bCount,
            onlyInBooksCount,
            ExactMoneyValidator.formatExactScale(portalTotalTaxable, scale),
            ExactMoneyValidator.formatExactScale(portalTotalTax, scale),
            ExactMoneyValidator.formatExactScale(booksTotalTaxable, scale),
            ExactMoneyValidator.formatExactScale(booksTotalTax, scale),
            ExactMoneyValidator.formatExactScale(portalTotalTax.subtract(booksTotalTax), scale)
        );

        return new StatutoryDtos.Gstr2bReconciliationResponseDto(
            latestBatchId,
            regCtx.id(),
            regCtx.gstin(),
            returnPeriod,
            ExactMoneyValidator.formatExactScale(tolerance, scale),
            summary,
            List.copyOf(filtered)
        );
    }

    public StatutoryDtos.Gstr2bReconciliationRowDto matchGstr2bEntry(
        MoneyCraftPrincipal actor,
        UUID companyId,
        UUID entryId,
        StatutoryDtos.Gstr2bMatchRequest request
    ) {
        authorityGuard.assertWritable();
        CompanyMasterSequenceHelper.requireMasterWriteRole(rbacGuard, actor, companyId);
        if (request == null) {
            throw new MoneyCraftException(
                HttpStatus.UNPROCESSABLE_ENTITY,
                "MC-GSTR2B-MATCH-PAYLOAD-REQUIRED",
                "Match Payload Required",
                "Supply a match request (with matchedVoucherId/voucherId to link or unmatch=true)."
            );
        }

        return businessTxTemplate.execute(tx -> {
            int scale = sequenceHelper.readCompanyCurrencyMeta(companyId).currencyScale();
            List<Map<String, Object>> rows = businessJdbcTemplate.queryForList(
                """
                SELECT id, batch_id, gst_registration_id, return_period, supplier_gstin,
                       COALESCE(supplier_name, supplier_gstin) AS supplier_name,
                       doc_type, invoice_number, invoice_date, place_of_supply,
                       reverse_charge, taxable_value, igst_amount, cgst_amount,
                       sgst_amount, cess_amount, itc_availability, version_no
                  FROM mc_gstr2b_entry
                 WHERE company_id = ? AND id = ?
                 FOR UPDATE
                """,
                companyId,
                entryId
            );
            if (rows.isEmpty()) {
                throw new MoneyCraftException(
                    HttpStatus.NOT_FOUND,
                    "MC-GSTR2B-ENTRY-NOT-FOUND",
                    "GSTR-2B Entry Not Found",
                    "GSTR-2B entry " + entryId + " does not exist."
                );
            }
            Map<String, Object> e = rows.getFirst();
            BigDecimal pTaxable = ((BigDecimal) e.get("taxable_value")).setScale(scale, RoundingMode.HALF_UP);
            BigDecimal pIgst = ((BigDecimal) e.get("igst_amount")).setScale(scale, RoundingMode.HALF_UP);
            BigDecimal pCgst = ((BigDecimal) e.get("cgst_amount")).setScale(scale, RoundingMode.HALF_UP);
            BigDecimal pSgst = ((BigDecimal) e.get("sgst_amount")).setScale(scale, RoundingMode.HALF_UP);
            BigDecimal pCess = ((BigDecimal) e.get("cess_amount")).setScale(scale, RoundingMode.HALF_UP);
            BigDecimal pTax = pIgst.add(pCgst).add(pSgst).add(pCess);

            ensureActorProjected(actor);
            UUID voucherId = Boolean.TRUE.equals(request.unmatch()) ? null : request.matchedVoucherId();
            String newStatus;
            String mismatchReason;
            boolean manualOverride;
            BookPurchaseCandidate book = null;

            if (voucherId == null) {
                newStatus = "AVAILABLE_ONLY_IN_2B";
                mismatchReason = notBlank(request.mismatchReason())
                    ? request.mismatchReason().trim()
                    : "Unmatched manually";
                manualOverride = false;
            } else {
                book = loadSingleBookPurchaseCandidate(companyId, voucherId);
                if (book == null) {
                    throw new MoneyCraftException(
                        HttpStatus.NOT_FOUND,
                        "MC-ACC-VOUCHER-NOT-FOUND",
                        "Voucher Not Found",
                        "Purchase voucher " + voucherId + " does not exist or is not posted."
                    );
                }
                Gstr2bMatchOutcome eval = evaluateGstr2bMatch(
                    pTaxable, pIgst, pCgst, pSgst, pCess,
                    book.taxable(), book.igst(), book.cgst(), book.sgst(), book.cess(),
                    DEFAULT_GSTR2B_TOLERANCE
                );
                String explicitStatus = notBlank(request.matchStatus())
                    ? request.matchStatus().trim().toUpperCase(Locale.ROOT)
                    : null;
                newStatus = (explicitStatus != null && VALID_GSTR2B_STATUSES.contains(explicitStatus))
                    ? explicitStatus
                    : eval.status();
                mismatchReason = "MATCHED".equals(newStatus)
                    ? (notBlank(request.mismatchReason()) ? request.mismatchReason().trim() : null)
                    : firstNonBlank(request.mismatchReason(), eval.mismatchReason());
                manualOverride = true;
            }

            long nextVersion = ((Number) e.get("version_no")).longValue() + 1L;
            businessJdbcTemplate.update(
                """
                UPDATE mc_gstr2b_entry
                   SET match_status = ?,
                       matched_journal_id = ?,
                       mismatch_reason = ?,
                       manual_override = ?,
                       reconciled_by = ?,
                       reconciled_at = clock_timestamp(),
                       version_no = ?,
                       updated_at = clock_timestamp()
                 WHERE company_id = ? AND id = ?
                """,
                newStatus,
                voucherId,
                mismatchReason,
                manualOverride,
                actor.principalId(),
                nextVersion,
                companyId,
                entryId
            );

            auditChainService.appendCompanyEvent(
                companyId,
                actor.principalId(),
                actor.kind(),
                "GSTR2B_MANUAL_MATCH",
                "GSTR2B_ENTRY",
                entryId.toString(),
                "SUCCESS",
                null,
                Map.of(
                    "matchStatus", newStatus,
                    "voucherId", voucherId == null ? "NONE" : voucherId.toString(),
                    "manualOverride", manualOverride
                )
            );

            BigDecimal bTaxable = book == null ? null : book.taxable().setScale(scale, RoundingMode.HALF_UP);
            BigDecimal bIgst = book == null ? null : book.igst().setScale(scale, RoundingMode.HALF_UP);
            BigDecimal bCgst = book == null ? null : book.cgst().setScale(scale, RoundingMode.HALF_UP);
            BigDecimal bSgst = book == null ? null : book.sgst().setScale(scale, RoundingMode.HALF_UP);
            BigDecimal bCess = book == null ? null : book.cess().setScale(scale, RoundingMode.HALF_UP);
            BigDecimal bTax = book == null ? null : book.totalTax().setScale(scale, RoundingMode.HALF_UP);
            BigDecimal variance = bTax == null ? pTax : pTax.subtract(bTax);

            return new StatutoryDtos.Gstr2bReconciliationRowDto(
                entryId,
                (UUID) e.get("batch_id"),
                (UUID) e.get("gst_registration_id"),
                (String) e.get("return_period"),
                (String) e.get("supplier_gstin"),
                (String) e.get("supplier_name"),
                (String) e.get("doc_type"),
                (String) e.get("invoice_number"),
                LocalDate.parse(e.get("invoice_date").toString()),
                (String) e.get("place_of_supply"),
                Boolean.TRUE.equals(e.get("reverse_charge")),
                (String) e.get("itc_availability"),
                ExactMoneyValidator.formatExactScale(pTaxable, scale),
                ExactMoneyValidator.formatExactScale(pIgst, scale),
                ExactMoneyValidator.formatExactScale(pCgst, scale),
                ExactMoneyValidator.formatExactScale(pSgst, scale),
                ExactMoneyValidator.formatExactScale(pCess, scale),
                ExactMoneyValidator.formatExactScale(pTax, scale),
                bTaxable == null ? null : ExactMoneyValidator.formatExactScale(bTaxable, scale),
                bIgst == null ? null : ExactMoneyValidator.formatExactScale(bIgst, scale),
                bCgst == null ? null : ExactMoneyValidator.formatExactScale(bCgst, scale),
                bSgst == null ? null : ExactMoneyValidator.formatExactScale(bSgst, scale),
                bCess == null ? null : ExactMoneyValidator.formatExactScale(bCess, scale),
                bTax == null ? null : ExactMoneyValidator.formatExactScale(bTax, scale),
                ExactMoneyValidator.formatExactScale(variance, scale),
                newStatus,
                voucherId,
                book != null ? book.voucherNumber() : null,
                mismatchReason,
                manualOverride,
                nextVersion
            );
        });
    }

    /**
     * Pure exact-decimal GSTR-2B tolerance reconciliation matcher (default ₹ 1.00 tolerance).
     */
    public static Gstr2bMatchOutcome evaluateGstr2bMatch(
        BigDecimal portalTaxable,
        BigDecimal portalIgst,
        BigDecimal portalCgst,
        BigDecimal portalSgst,
        BigDecimal portalCess,
        BigDecimal bookTaxable,
        BigDecimal bookIgst,
        BigDecimal bookCgst,
        BigDecimal bookSgst,
        BigDecimal bookCess,
        BigDecimal tolerance
    ) {
        BigDecimal tol = tolerance == null || tolerance.signum() < 0 ? DEFAULT_GSTR2B_TOLERANCE : tolerance;
        BigDecimal pTotalTax = portalIgst.add(portalCgst).add(portalSgst).add(portalCess);
        BigDecimal bTotalTax = bookIgst.add(bookCgst).add(bookSgst).add(bookCess);
        List<String> diffs = new ArrayList<>();
        if (portalTaxable.subtract(bookTaxable).abs().compareTo(tol) > 0) {
            diffs.add("Taxable value diff " + portalTaxable.subtract(bookTaxable).toPlainString());
        }
        if (portalIgst.subtract(bookIgst).abs().compareTo(tol) > 0) {
            diffs.add("IGST diff " + portalIgst.subtract(bookIgst).toPlainString());
        }
        if (portalCgst.subtract(bookCgst).abs().compareTo(tol) > 0) {
            diffs.add("CGST diff " + portalCgst.subtract(bookCgst).toPlainString());
        }
        if (portalSgst.subtract(bookSgst).abs().compareTo(tol) > 0) {
            diffs.add("SGST diff " + portalSgst.subtract(bookSgst).toPlainString());
        }
        if (portalCess.subtract(bookCess).abs().compareTo(tol) > 0) {
            diffs.add("Cess diff " + portalCess.subtract(bookCess).toPlainString());
        }
        if (diffs.isEmpty() && pTotalTax.subtract(bTotalTax).abs().compareTo(tol) <= 0) {
            return new Gstr2bMatchOutcome("MATCHED", null, null);
        }
        return new Gstr2bMatchOutcome("MISMATCHED", null, String.join("; ", diffs));
    }

    public record Gstr2bMatchOutcome(
        String status,
        UUID matchedVoucherId,
        String mismatchReason
    ) {
    }

    // -------------------------------------------------------------------------
    // 3. Rel 7.2 IMS Workbench (`import`, `invoices`, `books-view`, `actions`, `batch`, `export`, `gstin-lookup`)
    // -------------------------------------------------------------------------

    public List<StatutoryDtos.ImsInvoiceDto> importImsJson(
        MoneyCraftPrincipal actor,
        UUID companyId,
        StatutoryDtos.ImsImportRequest request
    ) {
        authorityGuard.assertWritable();
        CompanyMasterSequenceHelper.requireMasterWriteRole(rbacGuard, actor, companyId);
        List<Map<String, Object>> normalizedRows = extractImsRawInvoices(request);
        if (normalizedRows.isEmpty()) {
            throw new MoneyCraftException(
                HttpStatus.UNPROCESSABLE_ENTITY,
                "MC-IMS-PAYLOAD-EMPTY",
                "IMS Import Payload Empty",
                "Supply a non-empty list of supplier inward invoices or canonical GSTN IMS JSON."
            );
        }

        return businessTxTemplate.execute(tx -> {
            int scale = sequenceHelper.readCompanyCurrencyMeta(companyId).currencyScale();
            String defaultPeriod = normalizeFilingPeriod(request.returnPeriod(), LocalDate.now());
            UUID regId = request.gstRegistrationId() != null
                ? request.gstRegistrationId()
                : rulePackAndGstMasterService.resolveDefaultCompanyGstinId(companyId, LocalDate.now());
            if (regId == null) {
                throw new MoneyCraftException(
                    HttpStatus.UNPROCESSABLE_ENTITY,
                    "MC-IMS-GST-REG-REQUIRED",
                    "Company GST Registration Required",
                    "Configure at least one company GSTIN registration before importing IMS invoices."
                );
            }
            StatRulePackAndGstMasterService.GstRegContext regCtx =
                rulePackAndGstMasterService.resolveRegistrationOrCompanyFallback(companyId, regId, LocalDate.now());

            List<UUID> touchedIds = new ArrayList<>();
            for (Map<String, Object> raw : normalizedRows) {
                String supplierGstin = ExactMoneyValidator.validatePartyGstin(
                    asStr(raw, "supplierGstin", "ctin", "stin"),
                    null
                );
                String supplierName = firstNonBlank(
                    asStr(raw, "supplierName", "supplierLegalName", "trdnm"),
                    supplierGstin
                );
                String docType = normalizeImsDocType(asStr(raw, "docType", "doctyp", "_section"));
                String imsSection = firstNonBlank(asStr(raw, "imsSection", "_section"), inferImsSection(docType));
                String invNo = asStr(raw, "invoiceNumber", "inum", "nt_num", "docNo");
                if (invNo == null || invNo.isBlank()) {
                    throw new MoneyCraftException(
                        HttpStatus.UNPROCESSABLE_ENTITY,
                        "MC-IMS-INVOICE-NO-REQUIRED",
                        "Supplier Invoice Number Required",
                        "Each IMS inward invoice requires 'invoiceNumber'."
                    );
                }
                LocalDate invDate = parseIsoDate(
                    asStr(raw, "invoiceDate", "idt", "nt_dt", "docDate"),
                    LocalDate.now()
                );
                String pos = firstNonBlank(asStr(raw, "placeOfSupplyState", "pos"), regCtx.stateCode(), "33");
                boolean isRcm = "Y".equalsIgnoreCase(asStr(raw, "rchrg"))
                    || Boolean.parseBoolean(String.valueOf(raw.getOrDefault("isRcm", "false")));
                String retPeriod = normalizeFilingPeriod(
                    asStr(raw, "returnPeriod", "fp", "rtnprd"),
                    invDate,
                    defaultPeriod
                );
                String eff2b = normalizeFilingPeriod(asStr(raw, "effectiveGstr2bPeriod", "eff_2b_fp"), invDate, retPeriod);
                String eff3b = normalizeFilingPeriod(asStr(raw, "effectiveGstr3bPeriod", "eff_3b_fp"), invDate, retPeriod);
                String origInvNo = asStr(raw, "amendmentOriginalInvoiceNo", "oinum", "ont_num");
                LocalDate origInvDate = parseIsoDateOrNull(asStr(raw, "amendmentOriginalInvoiceDate", "oidt", "ont_dt"));

                BigDecimal taxable = parseMoneyOpt(asStr(raw, "taxableValue", "txval"), scale);
                BigDecimal igst = parseMoneyOpt(asStr(raw, "igstAmount", "iamt"), scale);
                BigDecimal cgst = parseMoneyOpt(asStr(raw, "cgstAmount", "camt"), scale);
                BigDecimal sgst = parseMoneyOpt(asStr(raw, "sgstAmount", "samt"), scale);
                BigDecimal cess = parseMoneyOpt(asStr(raw, "cessAmount", "csamt"), scale);
                String explicitPortalItc = asStr(raw, "portalItcAmount");
                BigDecimal portalItc = explicitPortalItc != null && !explicitPortalItc.isBlank()
                    ? parseMoneyOpt(explicitPortalItc, scale)
                    : igst.add(cgst).add(sgst).add(cess);

                BookMatchResult match = matchBookPurchase(
                    companyId,
                    supplierGstin,
                    invNo.trim(),
                    taxable,
                    portalItc
                );

                List<UUID> existingIds = businessJdbcTemplate.query(
                    """
                    SELECT id FROM mc_ims_inward_invoice
                     WHERE company_id = ? AND gst_registration_id = ?
                       AND supplier_gstin = ? AND doc_type = ?
                       AND invoice_number = ? AND invoice_date = ?
                    """,
                    (rs, rowNum) -> rs.getObject("id", UUID.class),
                    companyId,
                    regId,
                    supplierGstin,
                    docType,
                    invNo.trim(),
                    invDate
                );

                if (existingIds.isEmpty()) {
                    UUID imsId = UUID.randomUUID();
                    businessJdbcTemplate.update(
                        """
                        INSERT INTO mc_ims_inward_invoice (
                            id, company_id, gst_registration_id, supplier_gstin, supplier_legal_name,
                            doc_type, ims_section, invoice_number, invoice_date, place_of_supply_state, is_rcm,
                            portal_return_period, effective_filing_period,
                            effective_gstr2b_period, effective_gstr3b_period, exclude_from_gstr3b,
                            amendment_original_invoice_no, amendment_original_invoice_date,
                            portal_taxable_value, portal_igst, portal_cgst, portal_sgst, portal_cess,
                            portal_itc_amount, itc_reduction_amount, ims_action,
                            match_status, matched_journal_id, version_no
                        ) VALUES (
                            ?, ?, ?, ?, ?,
                            ?, ?, ?, ?, ?, ?,
                            ?, ?,
                            ?, ?, false,
                            ?, ?,
                            ?, ?, ?, ?, ?,
                            ?, 0, 'NO_ACTION',
                            ?, ?, 1
                        )
                        """,
                        imsId,
                        companyId,
                        regId,
                        supplierGstin,
                        supplierName,
                        docType,
                        imsSection,
                        invNo.trim(),
                        invDate,
                        pos,
                        isRcm,
                        retPeriod,
                        retPeriod,
                        eff2b,
                        eff3b,
                        origInvNo,
                        origInvDate,
                        taxable,
                        igst,
                        cgst,
                        sgst,
                        cess,
                        portalItc,
                        match.matchStatus(),
                        match.matchedJournalId()
                    );
                    touchedIds.add(imsId);
                } else {
                    UUID imsId = existingIds.getFirst();
                    businessJdbcTemplate.update(
                        """
                        UPDATE mc_ims_inward_invoice
                           SET supplier_legal_name = ?,
                               ims_section = ?,
                               amendment_original_invoice_no = COALESCE(?, amendment_original_invoice_no),
                               amendment_original_invoice_date = COALESCE(?, amendment_original_invoice_date),
                               portal_taxable_value = ?,
                               portal_igst = ?,
                               portal_cgst = ?,
                               portal_sgst = ?,
                               portal_cess = ?,
                               portal_itc_amount = ?,
                               match_status = ?,
                               matched_journal_id = ?,
                               version_no = version_no + 1,
                               updated_at = clock_timestamp()
                         WHERE company_id = ? AND id = ?
                        """,
                        supplierName,
                        imsSection,
                        origInvNo,
                        origInvDate,
                        taxable,
                        igst,
                        cgst,
                        sgst,
                        cess,
                        portalItc,
                        match.matchStatus(),
                        match.matchedJournalId(),
                        companyId,
                        imsId
                    );
                    touchedIds.add(imsId);
                }
            }

            auditChainService.appendCompanyEvent(
                companyId,
                actor.principalId(),
                actor.kind(),
                "IMS_IMPORT_JSON",
                "IMS_BATCH",
                defaultPeriod,
                "SUCCESS",
                null,
                Map.of("importedCount", touchedIds.size(), "returnPeriod", defaultPeriod)
            );

            return loadImsDtosByIds(companyId, touchedIds, scale);
        });
    }

    public List<StatutoryDtos.ImsInvoiceDto> listImsInvoices(
        MoneyCraftPrincipal principal,
        UUID companyId,
        String returnPeriod,
        UUID gstRegistrationId
    ) {
        return listImsInvoices(principal, companyId, returnPeriod, gstRegistrationId, null, null);
    }

    public List<StatutoryDtos.ImsInvoiceDto> listImsInvoices(
        MoneyCraftPrincipal principal,
        UUID companyId,
        String returnPeriod,
        UUID gstRegistrationId,
        String docTypeFilter,
        String imsSectionFilter
    ) {
        rbacGuard.requireCompanyAccess(principal, companyId);
        int scale = sequenceHelper.readCompanyCurrencyMeta(companyId).currencyScale();

        List<Object> params = new ArrayList<>();
        params.add(companyId);
        StringBuilder where = new StringBuilder("ims.company_id = ?");
        if (returnPeriod != null && !returnPeriod.isBlank()) {
            String normPeriod = returnPeriod.trim();
            where.append(" AND (ims.portal_return_period = ? OR ims.effective_filing_period = ? "
                + "OR ims.effective_gstr2b_period = ? OR ims.effective_gstr3b_period = ?)");
            params.add(normPeriod);
            params.add(normPeriod);
            params.add(normPeriod);
            params.add(normPeriod);
        }
        if (gstRegistrationId != null) {
            where.append(" AND ims.gst_registration_id = ?");
            params.add(gstRegistrationId);
        }
        if (docTypeFilter != null && !docTypeFilter.isBlank()) {
            where.append(" AND ims.doc_type = ?");
            params.add(docTypeFilter.trim().toUpperCase(Locale.ROOT));
        }
        if (imsSectionFilter != null && !imsSectionFilter.isBlank()) {
            where.append(" AND ims.ims_section = ?");
            params.add(imsSectionFilter.trim().toUpperCase(Locale.ROOT));
        }

        String sql = imsSelectSql(where.toString()) + " ORDER BY ims.invoice_date ASC, ims.invoice_number ASC";
        return businessJdbcTemplate.query(
            sql,
            (rs, rowNum) -> mapImsDto(rs, scale),
            params.toArray()
        );
    }

    /**
     * TallyPrime Rel 7.1/7.2 IMS Books View ({@code GET /gst/ims/books-view}): lists posted inward
     * book vouchers for the return period side-by-side with linked IMS portal records.
     */
    public List<StatutoryDtos.ImsBooksViewRowDto> listImsBooksView(
        MoneyCraftPrincipal principal,
        UUID companyId,
        UUID gstRegistrationId,
        String rawReturnPeriod
    ) {
        rbacGuard.requireCompanyAccess(principal, companyId);
        int scale = sequenceHelper.readCompanyCurrencyMeta(companyId).currencyScale();
        String returnPeriod = normalizeFilingPeriod(rawReturnPeriod, LocalDate.now());
        DateWindow window = resolveDateWindow(companyId, null, null, returnPeriod);

        List<Object> params = new ArrayList<>();
        params.add(companyId);
        params.add(window.fromDate());
        params.add(window.toDate());
        StringBuilder regClause = new StringBuilder();
        if (gstRegistrationId != null) {
            regClause.append(" AND j.company_gstin_id = ?");
            params.add(gstRegistrationId);
        }

        String sql =
            """
            SELECT j.id AS voucher_id,
                   COALESCE(j.voucher_number, '') AS voucher_number,
                   j.voucher_date,
                   vt.name AS voucher_type_name,
                   COALESCE(j.supplier_invoice_no, j.voucher_number, '') AS supplier_invoice_no,
                   COALESCE(j.supplier_invoice_date, j.voucher_date) AS supplier_invoice_date,
                   COALESCE(j.party_gstin, '') AS party_gstin,
                   COALESCE(pl.name, COALESCE(j.party_mailing_name, 'Supplier')) AS party_name,
                   COALESCE(SUM(ta.assessable_value), 0::numeric) AS books_taxable,
                   COALESCE(SUM(ta.igst_amount), 0::numeric) AS books_igst,
                   COALESCE(SUM(ta.cgst_amount), 0::numeric) AS books_cgst,
                   COALESCE(SUM(ta.sgst_utgst_amount), 0::numeric) AS books_sgst,
                   COALESCE(SUM(ta.cess_amount), 0::numeric) AS books_cess,
                   ims.id AS ims_id,
                   ims.match_status AS ims_match_status
              FROM mc_journal j
              JOIN mc_voucher_type vt
                ON vt.company_id = j.company_id AND vt.id = j.voucher_type_id
              JOIN mc_tax_allocation ta
                ON ta.company_id = j.company_id AND ta.journal_id = j.id
              LEFT JOIN mc_ledger pl
                ON pl.company_id = j.company_id AND pl.id = j.party_ledger_id
              LEFT JOIN mc_ims_inward_invoice ims
                ON ims.company_id = j.company_id AND ims.matched_journal_id = j.id
             WHERE j.company_id = ?
               AND j.status = 'POSTED'
               AND j.posting_nature = 'NORMAL'
               AND j.is_post_dated = false
               AND j.voucher_date BETWEEN ? AND ?
               AND vt.base_category IN ('PURCHASE', 'DEBIT_NOTE')
               AND ta.is_uncertain_transaction = false
            """ + regClause + """
             GROUP BY j.id, j.voucher_number, j.voucher_date, vt.name, j.supplier_invoice_no,
                      j.supplier_invoice_date, j.party_gstin, pl.name, j.party_mailing_name,
                      ims.id, ims.match_status
             ORDER BY j.voucher_date ASC, j.voucher_number ASC
            """;

        return businessJdbcTemplate.query(
            sql,
            (rs, rowNum) -> {
                BigDecimal bTaxable = rs.getBigDecimal("books_taxable").setScale(scale, RoundingMode.HALF_UP);
                BigDecimal bIgst = rs.getBigDecimal("books_igst").setScale(scale, RoundingMode.HALF_UP);
                BigDecimal bCgst = rs.getBigDecimal("books_cgst").setScale(scale, RoundingMode.HALF_UP);
                BigDecimal bSgst = rs.getBigDecimal("books_sgst").setScale(scale, RoundingMode.HALF_UP);
                BigDecimal bCess = rs.getBigDecimal("books_cess").setScale(scale, RoundingMode.HALF_UP);
                BigDecimal bTax = bIgst.add(bCgst).add(bSgst).add(bCess);
                BigDecimal bInvVal = bTaxable.add(bTax);
                UUID imsId = rs.getObject("ims_id", UUID.class);
                String status;
                if (imsId == null) {
                    status = "ONLY_IN_BOOKS";
                } else if ("EXACT_MATCH".equals(rs.getString("ims_match_status"))) {
                    status = "MATCHED";
                } else {
                    status = "MISMATCHED";
                }
                return new StatutoryDtos.ImsBooksViewRowDto(
                    rs.getObject("voucher_id", UUID.class),
                    rs.getString("voucher_number"),
                    rs.getObject("voucher_date", LocalDate.class),
                    rs.getString("voucher_type_name"),
                    rs.getString("party_name"),
                    rs.getString("party_gstin"),
                    rs.getString("supplier_invoice_no"),
                    rs.getObject("supplier_invoice_date", LocalDate.class),
                    ExactMoneyValidator.formatExactScale(bTaxable, scale),
                    ExactMoneyValidator.formatExactScale(bIgst, scale),
                    ExactMoneyValidator.formatExactScale(bCgst, scale),
                    ExactMoneyValidator.formatExactScale(bSgst, scale),
                    ExactMoneyValidator.formatExactScale(bCess, scale),
                    ExactMoneyValidator.formatExactScale(bTax, scale),
                    ExactMoneyValidator.formatExactScale(bInvVal, scale),
                    status
                );
            },
            params.toArray()
        );
    }

    public StatutoryDtos.ImsInvoiceDto applyImsAction(
        MoneyCraftPrincipal actor,
        UUID companyId,
        StatutoryDtos.ImsActionRequest request
    ) {
        authorityGuard.assertWritable();
        CompanyMasterSequenceHelper.requireMasterWriteRole(rbacGuard, actor, companyId);
        return businessTxTemplate.execute(tx -> applyImsActionInTx(actor, companyId, request));
    }

    /**
     * Atomic batch IMS action execution ({@code POST /gst/ims/actions/batch}) — all items succeed
     * or the entire transaction rolls back cleanly.
     */
    public StatutoryDtos.ImsBatchActionResponse applyImsBatchAction(
        MoneyCraftPrincipal actor,
        UUID companyId,
        StatutoryDtos.ImsBatchActionRequest request
    ) {
        authorityGuard.assertWritable();
        CompanyMasterSequenceHelper.requireMasterWriteRole(rbacGuard, actor, companyId);
        if (request == null || request.imsInvoiceIds() == null || request.imsInvoiceIds().isEmpty()) {
            throw new MoneyCraftException(
                HttpStatus.UNPROCESSABLE_ENTITY,
                "MC-IMS-BATCH-EMPTY",
                "IMS Batch Empty",
                "Provide at least one IMS invoice ID in imsInvoiceIds."
            );
        }
        return businessTxTemplate.execute(tx -> {
            int scale = sequenceHelper.readCompanyCurrencyMeta(companyId).currencyScale();
            List<StatutoryDtos.ImsInvoiceDto> updated = new ArrayList<>(request.imsInvoiceIds().size());
            BigDecimal totalDelta = BigDecimal.ZERO;
            for (UUID imsId : request.imsInvoiceIds()) {
                StatutoryDtos.ImsActionRequest single = new StatutoryDtos.ImsActionRequest(
                    imsId,
                    request.action(),
                    request.itcReductionAmount(),
                    request.remarks(),
                    request.effectiveFilingPeriod(),
                    request.excludeFromGstr3b(),
                    request.effectiveGstr2bPeriod(),
                    request.effectiveGstr3bPeriod()
                );
                StatutoryDtos.ImsInvoiceDto res = applyImsActionInTx(actor, companyId, single);
                updated.add(res);
                BigDecimal net = new BigDecimal(res.portalItcAmount()).subtract(new BigDecimal(res.itcReductionAmount()));
                if ("REJECT".equals(res.imsAction()) || "PENDING".equals(res.imsAction()) || res.excludeFromGstr3b()) {
                    totalDelta = totalDelta.subtract(net);
                } else {
                    totalDelta = totalDelta.add(net);
                }
            }
            return new StatutoryDtos.ImsBatchActionResponse(
                updated.size(),
                request.action() == null ? "" : request.action().trim().toUpperCase(Locale.ROOT),
                ExactMoneyValidator.formatExactScale(totalDelta.setScale(scale, RoundingMode.HALF_UP), scale),
                List.copyOf(updated)
            );
        });
    }

    private StatutoryDtos.ImsInvoiceDto applyImsActionInTx(
        MoneyCraftPrincipal actor,
        UUID companyId,
        StatutoryDtos.ImsActionRequest request
    ) {
        if (request == null || request.imsInvoiceId() == null) {
            throw new MoneyCraftException(
                HttpStatus.UNPROCESSABLE_ENTITY,
                "MC-IMS-ID-REQUIRED",
                "IMS Invoice ID Required",
                "Field 'imsInvoiceId' is required."
            );
        }

        String action = request.action() == null ? "" : request.action().trim().toUpperCase(Locale.ROOT);
        if (!VALID_IMS_ACTIONS.contains(action)) {
            throw new MoneyCraftException(
                HttpStatus.UNPROCESSABLE_ENTITY,
                "MC-IMS-ACTION-INVALID",
                "Invalid IMS Action",
                "action must be one of " + VALID_IMS_ACTIONS + "."
            );
        }

        int scale = sequenceHelper.readCompanyCurrencyMeta(companyId).currencyScale();
        List<Map<String, Object>> rows = businessJdbcTemplate.queryForList(
            """
            SELECT ims_action, doc_type, portal_itc_amount, effective_filing_period,
                   effective_gstr2b_period, effective_gstr3b_period, exclude_from_gstr3b, invoice_date
              FROM mc_ims_inward_invoice
             WHERE company_id = ? AND id = ?
             FOR UPDATE
            """,
            companyId,
            request.imsInvoiceId()
        );
        if (rows.isEmpty()) {
            throw new MoneyCraftException(
                HttpStatus.NOT_FOUND,
                "MC-IMS-NOT-FOUND",
                "IMS Invoice Not Found",
                "IMS inward invoice " + request.imsInvoiceId() + " does not exist."
            );
        }
        Map<String, Object> existing = rows.getFirst();
        String priorAction = (String) existing.get("ims_action");
        String docType = (String) existing.get("doc_type");
        BigDecimal portalItc = (BigDecimal) existing.get("portal_itc_amount");
        String existingEffPeriod = (String) existing.get("effective_filing_period");
        String existingEff2b = (String) existing.get("effective_gstr2b_period");
        String existingEff3b = (String) existing.get("effective_gstr3b_period");
        boolean existingExclude = Boolean.TRUE.equals(existing.get("exclude_from_gstr3b"));
        LocalDate invDate = LocalDate.parse(existing.get("invoice_date").toString());

        if ("PENDING".equals(action) && ORIGINAL_CREDIT_NOTE_DOC_TYPES.contains(docType)) {
            throw new MoneyCraftException(
                HttpStatus.UNPROCESSABLE_ENTITY,
                "MC-IMS-PENDING-BLOCKED-FOR-CN",
                "PENDING Action Not Permitted On Original Credit Note",
                "GSTN IMS rules prohibit placing an original Credit Note (" + docType + ") in PENDING state."
            );
        }

        StatRulePackAndGstMasterService.RulePackConfig rulePack =
            rulePackAndGstMasterService.loadActiveRulePack(invDate);

        BigDecimal reduction = (request.itcReductionAmount() == null || request.itcReductionAmount().isBlank())
            ? BigDecimal.ZERO.setScale(scale, RoundingMode.UNNECESSARY)
            : ExactMoneyValidator.parseAndValidateExactScale(
                request.itcReductionAmount(),
                scale,
                "itcReductionAmount"
            );
        if (reduction.compareTo(portalItc) > 0) {
            throw new MoneyCraftException(
                HttpStatus.UNPROCESSABLE_ENTITY,
                "MC-IMS-REDUCTION-EXCEEDS-ITC",
                "ITC Reduction Exceeds Portal ITC",
                "itcReductionAmount cannot exceed portalItcAmount (" + portalItc.toPlainString() + ")."
            );
        }

        String remarks = request.remarks() == null ? null : request.remarks().trim();
        boolean remarksMissing = remarks == null || remarks.isEmpty();
        boolean rejectNeedsRemarks = "REJECT".equals(action) && rulePack.imsRemarksMandatoryOnReject();
        boolean reductionNeedsRemarks = reduction.signum() > 0 && rulePack.imsRemarksMandatoryOnItcReduction();
        boolean amendmentNeedsRemarks = AMENDMENT_IMS_DOC_TYPES.contains(docType)
            && ("REJECT".equals(action) || reduction.signum() > 0);
        if ((rejectNeedsRemarks || reductionNeedsRemarks || amendmentNeedsRemarks) && remarksMissing) {
            throw new MoneyCraftException(
                HttpStatus.UNPROCESSABLE_ENTITY,
                "MC-IMS-REMARKS-REQUIRED",
                "IMS Remarks Mandatory",
                "TallyPrime Rel 7.2 / GSTN IMS requires non-empty remarks when action is REJECT "
                    + "or when partial itcReductionAmount is specified.",
                Map.of("remarks", "Remarks are mandatory for REJECT or ITC reduction")
            );
        }
        if (remarks != null && remarks.length() > 255) {
            remarks = remarks.substring(0, 255);
        }

        String targetFilingPeriod = notBlank(request.effectiveFilingPeriod())
            ? normalizeFilingPeriod(request.effectiveFilingPeriod(), invDate)
            : existingEffPeriod;
        String targetEff2b = notBlank(request.effectiveGstr2bPeriod())
            ? normalizeFilingPeriod(request.effectiveGstr2bPeriod(), invDate)
            : (notBlank(request.effectiveFilingPeriod()) ? targetFilingPeriod : firstNonBlank(existingEff2b, targetFilingPeriod));
        String targetEff3b = notBlank(request.effectiveGstr3bPeriod())
            ? normalizeFilingPeriod(request.effectiveGstr3bPeriod(), invDate)
            : (notBlank(request.effectiveFilingPeriod()) ? targetFilingPeriod : firstNonBlank(existingEff3b, targetFilingPeriod));
        boolean excludeFrom3b = request.excludeFromGstr3b() != null
            ? request.excludeFromGstr3b()
            : existingExclude;

        businessJdbcTemplate.update(
            """
            UPDATE mc_ims_inward_invoice
               SET ims_action = ?,
                   itc_reduction_amount = ?,
                   remarks = ?,
                   effective_filing_period = ?,
                   effective_gstr2b_period = ?,
                   effective_gstr3b_period = ?,
                   exclude_from_gstr3b = ?,
                   version_no = version_no + 1,
                   updated_at = clock_timestamp()
             WHERE company_id = ? AND id = ?
            """,
            action,
            reduction,
            remarks,
            targetFilingPeriod,
            targetEff2b,
            targetEff3b,
            excludeFrom3b,
            companyId,
            request.imsInvoiceId()
        );

        ensureActorProjected(actor);
        businessJdbcTemplate.update(
            """
            INSERT INTO mc_ims_action_log (
                id, company_id, ims_invoice_id, prior_action, new_action,
                itc_reduction_amount, remarks, effective_filing_period,
                exclude_from_gstr3b, effective_gstr2b_period, effective_gstr3b_period,
                pushed_to_gstn, actor_principal_id
            ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, false, ?)
            """,
            UUID.randomUUID(),
            companyId,
            request.imsInvoiceId(),
            priorAction,
            action,
            reduction,
            remarks,
            targetFilingPeriod,
            excludeFrom3b,
            targetEff2b,
            targetEff3b,
            actor.principalId()
        );

        auditChainService.appendCompanyEvent(
            companyId,
            actor.principalId(),
            actor.kind(),
            "IMS_ACTION_APPLY",
            "IMS_INVOICE",
            request.imsInvoiceId().toString(),
            "SUCCESS",
            null,
            Map.of(
                "priorAction", priorAction,
                "newAction", action,
                "itcReductionAmount", ExactMoneyValidator.formatExactScale(reduction, scale),
                "effectiveFilingPeriod", targetFilingPeriod,
                "excludeFromGstr3b", excludeFrom3b
            )
        );

        return loadImsDtosByIds(companyId, List.of(request.imsInvoiceId()), scale).getFirst();
    }

    /**
     * Generates canonical offline GSTN IMS action JSON ({@code POST /gst/ims/export-json}).
     */
    public byte[] exportImsOfflineJson(
        MoneyCraftPrincipal principal,
        UUID companyId,
        String rawReturnPeriod,
        UUID gstRegistrationId
    ) {
        rbacGuard.requireCompanyAccess(principal, companyId);
        String returnPeriod = normalizeFilingPeriod(rawReturnPeriod, LocalDate.now());
        StatRulePackAndGstMasterService.GstRegContext regCtx =
            rulePackAndGstMasterService.resolveRegistrationOrCompanyFallback(companyId, gstRegistrationId, LocalDate.now());
        List<StatutoryDtos.ImsInvoiceDto> invoices = listImsInvoices(principal, companyId, returnPeriod, gstRegistrationId);

        Map<String, List<Map<String, Object>>> invdata = new LinkedHashMap<>();
        for (StatutoryDtos.ImsInvoiceDto inv : invoices) {
            String sectionKey = (inv.imsSection() == null ? inferImsSection(inv.docType()) : inv.imsSection())
                .toLowerCase(Locale.ROOT);
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("stin", inv.supplierGstin());
            item.put("inum", inv.invoiceNumber());
            item.put("idt", formatGstnDate(inv.invoiceDate()));
            item.put("doctyp", inv.docType());
            item.put("action", mapGstnImsActionCode(inv.imsAction()));
            item.put("txval", new BigDecimal(inv.taxableValue()));
            item.put("iamt", new BigDecimal(inv.igstAmount()));
            item.put("camt", new BigDecimal(inv.cgstAmount()));
            item.put("samt", new BigDecimal(inv.sgstAmount()));
            item.put("csamt", new BigDecimal(inv.cessAmount()));
            item.put("itc_red_amt", new BigDecimal(inv.itcReductionAmount()));
            item.put("excl_3b", inv.excludeFromGstr3b());
            item.put("eff_2b_fp", inv.effectiveGstr2bPeriod());
            item.put("eff_3b_fp", inv.effectiveGstr3bPeriod());
            if (notBlank(inv.remarks())) {
                item.put("remarks", inv.remarks());
            }
            if (notBlank(inv.amendmentOriginalInvoiceNo())) {
                item.put("oinum", inv.amendmentOriginalInvoiceNo());
            }
            if (inv.amendmentOriginalInvoiceDate() != null) {
                item.put("oidt", formatGstnDate(inv.amendmentOriginalInvoiceDate()));
            }
            invdata.computeIfAbsent(sectionKey, k -> new ArrayList<>()).add(item);
        }

        Map<String, Object> body = new LinkedHashMap<>();
        body.put("gstin", regCtx.gstin() != null ? regCtx.gstin() : "");
        body.put("rtnprd", returnPeriod);
        body.put("invdata", invdata);
        String sha256Hex = JcsCanonicalizer.toHex(
            jcsCanonicalizer.sha256(jcsCanonicalizer.canonicalizeObject(body).getBytes(StandardCharsets.UTF_8))
        );

        Map<String, Object> out = new LinkedHashMap<>(body);
        out.put("hash", sha256Hex);
        try {
            return objectMapper.writerWithDefaultPrettyPrinter()
                .writeValueAsString(out)
                .getBytes(StandardCharsets.UTF_8);
        } catch (JacksonException ex) {
            throw new IllegalStateException("Failed to serialize IMS offline JSON", ex);
        }
    }

    /**
     * Authenticated GSTIN/UIN lookup ({@code POST /gst/gstin-lookup}) strictly gated behind the
     * disabled-by-default {@code GSTIN_LOOKUP} Outbound Connector SPI ({@code 503 MC-CONNECTOR-DISABLED}
     * when air-gapped; {@code 422 MC-TAX-INVALID-GSTIN} on invalid Mod-36 checksum).
     */
    public StatutoryDtos.GstinLookupResponse lookupGstin(
        MoneyCraftPrincipal principal,
        UUID companyId,
        StatutoryDtos.GstinLookupRequest request
    ) {
        rbacGuard.requireCompanyAccess(principal, companyId);
        if (request == null || !notBlank(request.gstin())) {
            throw new MoneyCraftException(
                HttpStatus.UNPROCESSABLE_ENTITY,
                "MC-TAX-INVALID-GSTIN",
                "GSTIN Required",
                "Provide a valid 15-character GSTIN to look up."
            );
        }
        String validatedGstin = ExactMoneyValidator.validatePartyGstin(request.gstin(), null);
        String stateCode = validatedGstin.substring(0, 2);

        if (Boolean.TRUE.equals(request.preferLocalCache())) {
            List<Map<String, Object>> localRows = businessJdbcTemplate.queryForList(
                """
                SELECT name, party_registration_type, state_code
                  FROM mc_ledger
                 WHERE company_id = ? AND upper(COALESCE(gstin, '')) = ?
                 LIMIT 1
                """,
                companyId,
                validatedGstin
            );
            if (!localRows.isEmpty()) {
                Map<String, Object> r = localRows.getFirst();
                String name = (String) r.get("name");
                return new StatutoryDtos.GstinLookupResponse(
                    validatedGstin,
                    name,
                    name,
                    firstNonBlank((String) r.get("state_code"), stateCode),
                    "State-" + firstNonBlank((String) r.get("state_code"), stateCode),
                    firstNonBlank((String) r.get("party_registration_type"), "REGULAR"),
                    "ACTIVE",
                    "LOCAL_CACHE"
                );
            }
        }

        if (outboundConnectorRegistry == null) {
            throw new MoneyCraftException(
                HttpStatus.SERVICE_UNAVAILABLE,
                "MC-CONNECTOR-DISABLED",
                "Outbound Connector Disabled (Air-Gapped Default)",
                "GSTIN lookup connector is disabled in offline/air-gapped mode."
            );
        }

        String baseUrl = properties != null && notBlank(properties.getConnector().getEwayBillBaseUrl())
            ? properties.getConnector().getEwayBillBaseUrl().replaceAll("/+$", "")
            : "https://ewaybillgst.gov.in";
        URI lookupUri = URI.create(baseUrl + "/eicore/v1.03/GetGSTINDetails?gstin=" + validatedGstin);
        OutboundConnectorAdapter adapter = outboundConnectorRegistry.requireEnabledConnector(
            "GSTIN_LOOKUP",
            lookupUri
        );
        if (!(adapter instanceof StatutoryConnectorHttpAdapter httpAdapter)) {
            throw new MoneyCraftException(
                HttpStatus.SERVICE_UNAVAILABLE,
                "MC-CONNECTOR-DISABLED",
                "GSTIN Lookup Adapter Unavailable",
                "GSTIN_LOOKUP HTTP adapter is not configured."
            );
        }
        StatutoryHttpResponse resp = httpAdapter.getSafeProbe(lookupUri, Map.of(), Duration.ofSeconds(10));
        if (resp.statusCode() < 200 || resp.statusCode() >= 300) {
            throw new MoneyCraftException(
                HttpStatus.BAD_GATEWAY,
                "MC-GSTIN-LOOKUP-FAILED",
                "GSTIN Portal Lookup Failed",
                "Portal returned HTTP " + resp.statusCode() + " for GSTIN " + validatedGstin + "."
            );
        }
        try {
            JsonNode tree = objectMapper.readTree(resp.body());
            String legalName = firstNonBlank(
                textOrNull(tree, "LegalName"),
                textOrNull(tree, "lgnm"),
                textOrNull(tree, "legalName"),
                validatedGstin
            );
            String tradeName = firstNonBlank(
                textOrNull(tree, "TradeName"),
                textOrNull(tree, "tradeNam"),
                textOrNull(tree, "tradeName"),
                legalName
            );
            String status = firstNonBlank(
                textOrNull(tree, "Status"),
                textOrNull(tree, "sts"),
                "ACTIVE"
            );
            String regType = firstNonBlank(
                textOrNull(tree, "TxpType"),
                textOrNull(tree, "dty"),
                "REGULAR"
            );
            String stateName = firstNonBlank(
                textOrNull(tree, "StateName"),
                textOrNull(tree, "stj"),
                "State-" + stateCode
            );
            return new StatutoryDtos.GstinLookupResponse(
                validatedGstin,
                legalName,
                tradeName,
                stateCode,
                stateName,
                regType,
                status,
                "LIVE_SPI"
            );
        } catch (JacksonException ex) {
            throw new MoneyCraftException(
                HttpStatus.BAD_GATEWAY,
                "MC-GSTIN-LOOKUP-PARSE-ERROR",
                "GSTIN Lookup Parse Error",
                "Could not parse GSTIN lookup portal JSON response."
            );
        }
    }

    // -------------------------------------------------------------------------
    // 4. GSTR-3B Tables 3.1/3.2/4/5/6.1 (Rule 88A) & Canonical Offline JSON Export
    // -------------------------------------------------------------------------

    public StatutoryDtos.Gstr3bReportDto getGstr3b(
        MoneyCraftPrincipal principal,
        UUID companyId,
        LocalDate rawFromDate,
        LocalDate rawToDate,
        String rawReturnPeriod,
        UUID gstRegistrationId
    ) {
        rbacGuard.requireCompanyAccess(principal, companyId);
        int scale = sequenceHelper.readCompanyCurrencyMeta(companyId).currencyScale();
        DateWindow window = resolveDateWindow(companyId, rawFromDate, rawToDate, rawReturnPeriod);
        StatRulePackAndGstMasterService.GstRegContext gstReg =
            rulePackAndGstMasterService.resolveRegistrationOrCompanyFallback(
                companyId,
                gstRegistrationId,
                window.toDate()
            );
        String companyState = firstNonBlank(gstReg.stateCode(), "33");

        // 1. Outward Table 3.1(a), 3.1(b), 3.1(c), 3.1(e) & Table 3.2 Inter-State Unregistered
        List<OutwardAllocRow> outwardRows = loadOutwardAllocRows(
            companyId,
            window.fromDate(),
            window.toDate(),
            gstRegistrationId
        );
        BucketAcc tbl31a = new BucketAcc();
        BucketAcc tbl31b = new BucketAcc();
        BucketAcc tbl31c = new BucketAcc();
        BucketAcc tbl31e = new BucketAcc();
        Map<String, BucketAcc> tbl32Map = new LinkedHashMap<>();

        for (OutwardAllocRow r : outwardRows) {
            BigDecimal sign = "CREDIT_NOTE".equals(r.baseCategory()) ? BigDecimal.ONE.negate() : BigDecimal.ONE;
            String sn = r.supplyNature();
            if ("EXPORT_WPAY".equals(sn) || "EXPORT_WOPAY".equals(sn)
                || "SEZ_WPAY".equals(sn) || "SEZ_WOPAY".equals(sn)) {
                tbl31b.addSigned(r, sign);
            } else if ("EXEMPT".equals(sn) || "NIL_RATED".equals(sn)) {
                tbl31c.addSigned(r, sign);
            } else if ("NON_GST".equals(sn)) {
                tbl31e.addSigned(r, sign);
            } else {
                tbl31a.addSigned(r, sign);
                boolean unregistered = r.partyGstin() == null || r.partyGstin().isBlank();
                if (unregistered && "INTER_STATE_TAXABLE".equals(sn)) {
                    tbl32Map.computeIfAbsent(r.posState(), k -> new BucketAcc()).addSigned(r, sign);
                }
            }
        }

        List<StatutoryDtos.Gstr3bTable32RowDto> table32 = new ArrayList<>();
        for (Map.Entry<String, BucketAcc> e : tbl32Map.entrySet()) {
            table32.add(
                new StatutoryDtos.Gstr3bTable32RowDto(
                    "UNREGISTERED",
                    e.getKey(),
                    ExactMoneyValidator.formatExactScale(e.getValue().taxable.setScale(scale, RoundingMode.HALF_UP), scale),
                    ExactMoneyValidator.formatExactScale(e.getValue().igst.setScale(scale, RoundingMode.HALF_UP), scale)
                )
            );
        }

        // 2. Inward RCM Table 3.1(d) & 4(A)(3)
        BucketAcc rcmBucket = loadRcmBucket(companyId, window.fromDate(), window.toDate(), gstRegistrationId);

        // 3. Table 4(A)(5) All Other ITC (Books + Rel 7.2 IMS Reconciliation & Carryover)
        ItcSynthesisResult itcSynth = synthesizeEligibleAndReversedItc(
            companyId,
            window,
            gstRegistrationId,
            rcmBucket,
            scale
        );

        // 4. Table 5 Exempt / Nil-Rated / Non-GST Inward Supplies
        StatutoryDtos.Gstr3bTable5ExemptInwardDto table5 = loadGstr3bTable5ExemptInward(
            companyId, window.fromDate(), window.toDate(), gstRegistrationId, companyState, scale
        );

        // 5. Rule 88A Cross-Utilization & Table 6.1 Payment of Tax (RCM 100% Cash!)
        Rule88aSettlement settlement = computeRule88aSettlement(
            tbl31a.igst.add(tbl31b.igst).max(BigDecimal.ZERO),
            tbl31a.cgst.add(tbl31b.cgst).max(BigDecimal.ZERO),
            tbl31a.sgst.add(tbl31b.sgst).max(BigDecimal.ZERO),
            tbl31a.cess.add(tbl31b.cess).max(BigDecimal.ZERO),
            rcmBucket.igst.max(BigDecimal.ZERO),
            rcmBucket.cgst.max(BigDecimal.ZERO),
            rcmBucket.sgst.max(BigDecimal.ZERO),
            rcmBucket.cess.max(BigDecimal.ZERO),
            itcSynth.netEligible().igst.max(BigDecimal.ZERO),
            itcSynth.netEligible().cgst.max(BigDecimal.ZERO),
            itcSynth.netEligible().sgst.max(BigDecimal.ZERO),
            itcSynth.netEligible().cess.max(BigDecimal.ZERO),
            scale
        );

        int uncertainCount = computationService.listUncertainTransactions(
            principal,
            companyId,
            window.fromDate(),
            window.toDate(),
            gstRegistrationId
        ).size();

        Map<String, StatutoryDtos.Gstr3bTaxBucketDto> breakdown = new LinkedHashMap<>();
        breakdown.put("4A3_INWARD_RCM", toBucketDto(rcmBucket, scale));
        breakdown.put("4A5_ALL_OTHER_ITC", toBucketDto(itcSynth.allOtherItc(), scale));

        return new StatutoryDtos.Gstr3bReportDto(
            window.fromDate(),
            window.toDate(),
            window.returnPeriodLabel(),
            gstReg.id(),
            gstReg.gstin(),
            toBucketDto(tbl31a, scale),
            toBucketDto(tbl31b, scale),
            toBucketDto(tbl31c, scale),
            toBucketDto(rcmBucket, scale),
            toBucketDto(itcSynth.netEligible(), scale),
            breakdown,
            toBucketDto(itcSynth.reversedTotal(), scale),
            settlement.netTaxPayable(),
            itcSynth.imsAcceptedCount(),
            ExactMoneyValidator.formatExactScale(itcSynth.imsPendingDeferred().setScale(scale, RoundingMode.HALF_UP), scale),
            ExactMoneyValidator.formatExactScale(itcSynth.imsReductionTotal().setScale(scale, RoundingMode.HALF_UP), scale),
            uncertainCount,
            toBucketDto(tbl31e, scale),
            List.copyOf(table32),
            table5,
            settlement.table61Rows()
        );
    }

    public byte[] exportGstr3bJson(
        MoneyCraftPrincipal principal,
        UUID companyId,
        LocalDate fromDate,
        LocalDate toDate,
        String returnPeriod,
        UUID gstRegistrationId
    ) {
        StatutoryDtos.Gstr3bReportDto report = getGstr3b(
            principal, companyId, fromDate, toDate, returnPeriod, gstRegistrationId
        );
        Map<String, Object> payload = buildCanonicalGstr3bPayload(report, jcsCanonicalizer);
        try {
            return objectMapper.writerWithDefaultPrettyPrinter()
                .writeValueAsString(payload)
                .getBytes(StandardCharsets.UTF_8);
        } catch (JacksonException ex) {
            throw new IllegalStateException("Failed to serialize GSTR-3B offline JSON", ex);
        }
    }

    /**
     * Builds canonical GSTN GSTR-3B offline JSON ({@code gstin}, {@code ret_period},
     * {@code sup_details}, {@code inter_sup}, {@code itc_elg}, {@code inward_sup}, {@code tx_pmt},
     * plus RFC 8785 JCS SHA-256 {@code hash}).
     */
    public static Map<String, Object> buildCanonicalGstr3bPayload(
        StatutoryDtos.Gstr3bReportDto report,
        JcsCanonicalizer canonicalizer
    ) {
        Map<String, Object> supDetails = new LinkedHashMap<>();
        supDetails.put("osup_det", toGstn3bTaxNode(report.outwardTaxable()));
        supDetails.put("osup_zero", toGstn3bTaxNode(report.outwardZeroRated()));
        supDetails.put("osup_nil_exmp", Map.of("txval", new BigDecimal(report.outwardNilExempt().taxableValue())));
        supDetails.put("isup_rev", toGstn3bTaxNode(report.inwardRcm()));
        supDetails.put("osup_nongst", Map.of("txval", new BigDecimal(report.outwardNonGst().taxableValue())));

        List<Map<String, Object>> unregDetails = new ArrayList<>();
        for (StatutoryDtos.Gstr3bTable32RowDto row : report.table32InterStateUnregistered()) {
            unregDetails.add(Map.of(
                "pos", row.placeOfSupply(),
                "txval", new BigDecimal(row.taxableValue()),
                "iamt", new BigDecimal(row.igstAmount())
            ));
        }
        Map<String, Object> interSup = Map.of("unreg_details", unregDetails);

        StatutoryDtos.Gstr3bTaxBucketDto itc4a3 = report.itcTable4aBreakdown()
            .getOrDefault("4A3_INWARD_RCM", report.inwardRcm());
        StatutoryDtos.Gstr3bTaxBucketDto itc4a5 = report.itcTable4aBreakdown()
            .getOrDefault("4A5_ALL_OTHER_ITC", report.eligibleItc());
        Map<String, Object> itcElg = new LinkedHashMap<>();
        itcElg.put("itc_avl", List.of(
            toGstn3bItcNode("ISRC", itc4a3),
            toGstn3bItcNode("OTH", itc4a5)
        ));
        itcElg.put("itc_rev", List.of(toGstn3bItcNode("OTH", report.itcReversed())));
        itcElg.put("itc_net", toGstn3bTaxOnlyNode(report.eligibleItc()));

        StatutoryDtos.Gstr3bTable5ExemptInwardDto t5 = report.table5ExemptNilNonGst();
        Map<String, Object> inwardSup = Map.of(
            "isup_details",
            List.of(
                Map.of(
                    "ty", "GST",
                    "inter", new BigDecimal(t5.compositionExemptNilInterState()),
                    "intra", new BigDecimal(t5.compositionExemptNilIntraState())
                ),
                Map.of(
                    "ty", "NONGST",
                    "inter", new BigDecimal(t5.nonGstInterState()),
                    "intra", new BigDecimal(t5.nonGstIntraState())
                )
            )
        );

        List<Map<String, Object>> txPmt = new ArrayList<>();
        for (StatutoryDtos.Gstr3bTable61TaxPaymentRowDto r : report.table61PaymentOfTax()) {
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("tax_head", r.taxHead());
            row.put("supply_category", r.supplyCategory());
            row.put("rcm", "REVERSE_CHARGE".equals(r.supplyCategory()));
            row.put("tax_payable", new BigDecimal(r.taxPayable()));
            row.put("pd_igst", new BigDecimal(r.paidThroughIgstItc()));
            row.put("pd_cgst", new BigDecimal(r.paidThroughCgstItc()));
            row.put("pd_sgst", new BigDecimal(r.paidThroughSgstItc()));
            row.put("pd_cess", new BigDecimal(r.paidThroughCessItc()));
            row.put("pd_cash", new BigDecimal(r.paidInCash()));
            txPmt.add(row);
        }

        Map<String, Object> body = new LinkedHashMap<>();
        body.put("gstin", report.gstin() != null ? report.gstin() : "");
        body.put("ret_period", report.returnPeriod());
        body.put("sup_details", supDetails);
        body.put("inter_sup", interSup);
        body.put("itc_elg", itcElg);
        body.put("inward_sup", inwardSup);
        body.put("tx_pmt", txPmt);

        String sha256Hex = JcsCanonicalizer.toHex(
            canonicalizer.sha256(canonicalizer.canonicalizeObject(body).getBytes(StandardCharsets.UTF_8))
        );
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("gstin", body.get("gstin"));
        out.put("ret_period", body.get("ret_period"));
        out.put("hash", sha256Hex);
        out.put("sup_details", body.get("sup_details"));
        out.put("inter_sup", body.get("inter_sup"));
        out.put("itc_elg", body.get("itc_elg"));
        out.put("inward_sup", body.get("inward_sup"));
        out.put("tx_pmt", body.get("tx_pmt"));
        return out;
    }

    /**
     * Pure exact-decimal CGST Rule 88A ITC cross-utilization + Table 6.1 tax payment solver.
     * Enforces: (1) IGST ITC exhausts IGST -> CGST -> SGST; (2) CGST ITC exhausts CGST -> IGST
     * (never SGST); (3) SGST ITC exhausts SGST -> IGST (never CGST); (4) Cess ITC -> Cess only;
     * (5) Reverse Charge liability (Table 3.1(d)) is paid 100% in Cash (NEVER via ITC).
     */
    public static Rule88aSettlement computeRule88aSettlement(
        BigDecimal outIgst,
        BigDecimal outCgst,
        BigDecimal outSgst,
        BigDecimal outCess,
        BigDecimal rcmIgst,
        BigDecimal rcmCgst,
        BigDecimal rcmSgst,
        BigDecimal rcmCess,
        BigDecimal itcIgst,
        BigDecimal itcCgst,
        BigDecimal itcSgst,
        BigDecimal itcCess,
        int scale
    ) {
        BigDecimal remOutI = outIgst.max(BigDecimal.ZERO);
        BigDecimal remOutC = outCgst.max(BigDecimal.ZERO);
        BigDecimal remOutS = outSgst.max(BigDecimal.ZERO);
        BigDecimal remOutCs = outCess.max(BigDecimal.ZERO);

        BigDecimal remItcI = itcIgst.max(BigDecimal.ZERO);
        BigDecimal remItcC = itcCgst.max(BigDecimal.ZERO);
        BigDecimal remItcS = itcSgst.max(BigDecimal.ZERO);
        BigDecimal remItcCs = itcCess.max(BigDecimal.ZERO);

        // 1. IGST ITC -> IGST, then CGST, then SGST
        BigDecimal igstByIgst = remItcI.min(remOutI);
        remItcI = remItcI.subtract(igstByIgst);
        remOutI = remOutI.subtract(igstByIgst);

        BigDecimal cgstByIgst = remItcI.min(remOutC);
        remItcI = remItcI.subtract(cgstByIgst);
        remOutC = remOutC.subtract(cgstByIgst);

        BigDecimal sgstByIgst = remItcI.min(remOutS);
        remItcI = remItcI.subtract(sgstByIgst);
        remOutS = remOutS.subtract(sgstByIgst);

        // 2. CGST ITC -> CGST, then IGST (NEVER SGST)
        BigDecimal cgstByCgst = remItcC.min(remOutC);
        remItcC = remItcC.subtract(cgstByCgst);
        remOutC = remOutC.subtract(cgstByCgst);

        BigDecimal igstByCgst = remItcC.min(remOutI);
        remItcC = remItcC.subtract(igstByCgst);
        remOutI = remOutI.subtract(igstByCgst);

        // 3. SGST ITC -> SGST, then IGST (NEVER CGST)
        BigDecimal sgstBySgst = remItcS.min(remOutS);
        remItcS = remItcS.subtract(sgstBySgst);
        remOutS = remOutS.subtract(sgstBySgst);

        BigDecimal igstBySgst = remItcS.min(remOutI);
        remItcS = remItcS.subtract(igstBySgst);
        remOutI = remOutI.subtract(igstBySgst);

        // 4. Cess ITC -> Cess only
        BigDecimal cessByCess = remItcCs.min(remOutCs);
        remOutCs = remOutCs.subtract(cessByCess);

        BigDecimal z = BigDecimal.ZERO.setScale(scale, RoundingMode.UNNECESSARY);
        String zeroStr = ExactMoneyValidator.formatExactScale(z, scale);

        List<StatutoryDtos.Gstr3bTable61TaxPaymentRowDto> rows = new ArrayList<>();
        rows.add(buildTable61Row("IGST", false, outIgst, igstByIgst, igstByCgst, igstBySgst, z, remOutI, scale));
        rows.add(buildTable61Row("CGST", false, outCgst, cgstByIgst, cgstByCgst, z, z, remOutC, scale));
        rows.add(buildTable61Row("SGST", false, outSgst, sgstByIgst, z, sgstBySgst, z, remOutS, scale));
        rows.add(buildTable61Row("CESS", false, outCess, z, z, z, cessByCess, remOutCs, scale));

        // 5. Mandatory 100% Cash Reverse Charge rows (Table 3.1(d) — NEVER offset by ITC!)
        BigDecimal rcmI = rcmIgst.max(BigDecimal.ZERO);
        BigDecimal rcmC = rcmCgst.max(BigDecimal.ZERO);
        BigDecimal rcmS = rcmSgst.max(BigDecimal.ZERO);
        BigDecimal rcmCs = rcmCess.max(BigDecimal.ZERO);
        if (rcmI.add(rcmC).add(rcmS).add(rcmCs).signum() > 0) {
            rows.add(buildTable61Row("IGST (RCM)", true, rcmI, z, z, z, z, rcmI, scale));
            rows.add(buildTable61Row("CGST (RCM)", true, rcmC, z, z, z, z, rcmC, scale));
            rows.add(buildTable61Row("SGST (RCM)", true, rcmS, z, z, z, z, rcmS, scale));
            rows.add(buildTable61Row("CESS (RCM)", true, rcmCs, z, z, z, z, rcmCs, scale));
        }

        BigDecimal cashIgst = remOutI.add(rcmI).setScale(scale, RoundingMode.HALF_UP);
        BigDecimal cashCgst = remOutC.add(rcmC).setScale(scale, RoundingMode.HALF_UP);
        BigDecimal cashSgst = remOutS.add(rcmS).setScale(scale, RoundingMode.HALF_UP);
        BigDecimal cashCess = remOutCs.add(rcmCs).setScale(scale, RoundingMode.HALF_UP);
        BigDecimal cashTotal = cashIgst.add(cashCgst).add(cashSgst).add(cashCess);

        StatutoryDtos.Gstr3bTaxBucketDto netPayable = new StatutoryDtos.Gstr3bTaxBucketDto(
            zeroStr,
            ExactMoneyValidator.formatExactScale(cashIgst, scale),
            ExactMoneyValidator.formatExactScale(cashCgst, scale),
            ExactMoneyValidator.formatExactScale(cashSgst, scale),
            ExactMoneyValidator.formatExactScale(cashCess, scale),
            ExactMoneyValidator.formatExactScale(cashTotal, scale)
        );

        return new Rule88aSettlement(List.copyOf(rows), netPayable);
    }

    public record Rule88aSettlement(
        List<StatutoryDtos.Gstr3bTable61TaxPaymentRowDto> table61Rows,
        StatutoryDtos.Gstr3bTaxBucketDto netTaxPayable
    ) {
    }

    // -------------------------------------------------------------------------
    // 5. Rel 7.2 One-Click GSTR-9 Multi-GSTIN Annual Return (`.xlsx` & `.json`)
    // -------------------------------------------------------------------------

    public StatutoryDtos.Gstr9ReportDto getGstr9(
        MoneyCraftPrincipal principal,
        UUID companyId,
        UUID rawFiscalYearId
    ) {
        return getGstr9(principal, companyId, rawFiscalYearId, null, "ALL_SECTIONS");
    }

    public StatutoryDtos.Gstr9ReportDto getGstr9(
        MoneyCraftPrincipal principal,
        UUID companyId,
        UUID rawFiscalYearId,
        UUID gstRegistrationId,
        String rawSections
    ) {
        rbacGuard.requireCompanyAccess(principal, companyId);
        int scale = sequenceHelper.readCompanyCurrencyMeta(companyId).currencyScale();
        String sections = normalizeGstr9Sections(rawSections);
        FiscalYearWindow fy = resolveFiscalYearWindow(companyId, rawFiscalYearId);
        DateWindow fyDateWindow = resolveDateWindow(companyId, fy.startDate(), fy.endDate(), null);

        StatutoryDtos.Gstr1ReportDto gstr1Year = getGstr1(
            principal,
            companyId,
            fy.startDate(),
            fy.endDate(),
            gstRegistrationId
        );
        StatutoryDtos.Gstr3bReportDto gstr3bYear = getGstr3b(
            principal,
            companyId,
            fy.startDate(),
            fy.endDate(),
            null,
            gstRegistrationId
        );

        // Table 4 Outward + RCM (4N includes 4G RCM!)
        BucketAcc b2cAcc = new BucketAcc();
        for (StatutoryDtos.Gstr1B2csRowDto r : gstr1Year.b2cs()) {
            b2cAcc.addStrings(r.taxableValue(), r.igstAmount(), r.cgstAmount(), r.sgstAmount(), r.cessAmount());
        }
        for (StatutoryDtos.Gstr1B2clRowDto r : gstr1Year.b2cl()) {
            b2cAcc.addStrings(r.taxableValue(), r.igstAmount(), "0", "0", r.cessAmount());
        }
        BucketAcc b2bAcc = new BucketAcc();
        for (StatutoryDtos.Gstr1B2bRowDto r : gstr1Year.b2b()) {
            b2bAcc.addStrings(r.taxableValue(), r.igstAmount(), r.cgstAmount(), r.sgstAmount(), r.cessAmount());
        }
        BucketAcc expWpay = new BucketAcc();
        BucketAcc expWopay = new BucketAcc();
        for (StatutoryDtos.Gstr1ExportRowDto r : gstr1Year.exp()) {
            if ("WPAY".equals(r.exportType())) {
                expWpay.addStrings(r.taxableValue(), r.igstAmount(), "0", "0", r.cessAmount());
            } else {
                expWopay.addStrings(r.taxableValue(), "0", "0", "0", "0");
            }
        }
        BucketAcc table4N = new BucketAcc();
        table4N.addStrings(
            gstr1Year.totalTaxableValue(),
            gstr1Year.totalIgst(),
            gstr1Year.totalCgst(),
            gstr1Year.totalSgst(),
            gstr1Year.totalCess()
        );
        table4N.addStrings(
            gstr3bYear.inwardRcm().taxableValue(),
            gstr3bYear.inwardRcm().igstAmount(),
            gstr3bYear.inwardRcm().cgstAmount(),
            gstr3bYear.inwardRcm().sgstAmount(),
            gstr3bYear.inwardRcm().cessAmount()
        );

        List<StatutoryDtos.Gstr9TableRowDto> table4 = List.of(
            toGstr9Row("4A", "Supplies made to un-registered persons (B2C)", b2cAcc, scale),
            toGstr9Row("4B", "Supplies made to registered persons (B2B)", b2bAcc, scale),
            toGstr9Row("4C", "Zero rated supply (Export) on payment of tax", expWpay, scale),
            bucketToGstr9Row("4G", "Inward supplies on which tax is to be paid on reverse charge", gstr3bYear.inwardRcm()),
            toGstr9Row("4N", "Supplies and advances on which tax is to be paid (including 4G RCM)", table4N, scale)
        );

        BucketAcc exemptAndNonGst = new BucketAcc();
        exemptAndNonGst.addStrings(gstr3bYear.outwardNilExempt().taxableValue(), "0", "0", "0", "0");
        exemptAndNonGst.addStrings(gstr3bYear.outwardNonGst().taxableValue(), "0", "0", "0", "0");
        List<StatutoryDtos.Gstr9TableRowDto> table5 = List.of(
            toGstr9Row("5A", "Zero rated supply (Export) without payment of tax", expWopay, scale),
            toGstr9Row("5D_5F", "Exempted, Nil Rated and Non-GST supplies", exemptAndNonGst, scale)
        );

        // Table 6: Split Inputs / Capital Goods / Input Services cleanly
        Map<String, BucketAcc> itcSplit = loadInwardItcByCategory(
            companyId, fy.startDate(), fy.endDate(), gstRegistrationId
        );
        List<StatutoryDtos.Gstr9TableRowDto> table6 = List.of(
            toGstr9Row("6B_INPUTS", "Inward supplies (other than imports and RCM) — Inputs", itcSplit.get("ELIGIBLE_INPUTS"), scale),
            toGstr9Row("6B_CAPITAL_GOODS", "Inward supplies (other than imports and RCM) — Capital Goods", itcSplit.get("ELIGIBLE_CAPITAL_GOODS"), scale),
            toGstr9Row("6B_INPUT_SERVICES", "Inward supplies (other than imports and RCM) — Input Services", itcSplit.get("ELIGIBLE_INPUT_SERVICES"), scale),
            bucketToGstr9Row(
                "6B",
                "Inward supplies (other than imports and RCM) — Total",
                gstr3bYear.itcTable4aBreakdown().getOrDefault("4A5_ALL_OTHER_ITC", gstr3bYear.eligibleItc())
            ),
            bucketToGstr9Row("6C_6D", "Inward supplies liable to reverse charge (RCM ITC)", gstr3bYear.inwardRcm()),
            bucketToGstr9Row("6O", "Total ITC availed", gstr3bYear.eligibleItc())
        );

        List<StatutoryDtos.Gstr9TableRowDto> table7 = List.of(
            bucketToGstr9Row("7A_7H", "ITC Reversed (Purchase Returns & Rel 7.2 IMS Reductions)", gstr3bYear.itcReversed())
        );

        // Table 8A: STRICT Multi-GSTIN, FY period, non-REJECT, head-by-head IGST/CGST/SGST/Cess split!
        BucketAcc portal2bBucket = loadPortal2bItcBucket(companyId, fyDateWindow, gstRegistrationId);
        BucketAcc booksItcBucket = new BucketAcc();
        booksItcBucket.addStrings(
            gstr3bYear.eligibleItc().taxableValue(),
            gstr3bYear.eligibleItc().igstAmount(),
            gstr3bYear.eligibleItc().cgstAmount(),
            gstr3bYear.eligibleItc().sgstAmount(),
            gstr3bYear.eligibleItc().cessAmount()
        );
        BucketAcc diff8d = new BucketAcc();
        if (portal2bBucket.totalTax().signum() > 0) {
            diff8d.add(
                BigDecimal.ZERO,
                portal2bBucket.igst.subtract(booksItcBucket.igst),
                portal2bBucket.cgst.subtract(booksItcBucket.cgst),
                portal2bBucket.sgst.subtract(booksItcBucket.sgst),
                portal2bBucket.cess.subtract(booksItcBucket.cess)
            );
        }
        BigDecimal reconDiffTotal = diff8d.totalTax().setScale(scale, RoundingMode.HALF_UP);

        List<StatutoryDtos.Gstr9TableRowDto> table8 = List.of(
            toGstr9Row("8A", "ITC as per GSTR-2B / IMS Portal (Head-wise IGST/CGST/SGST/Cess)", portal2bBucket, scale),
            bucketToGstr9Row("8B", "ITC as per Books / Table 6B", gstr3bYear.eligibleItc()),
            toGstr9Row("8D", "ITC Difference (8A minus 8B)", diff8d, scale)
        );

        List<StatutoryDtos.Gstr9TableRowDto> table9 = List.of(
            toGstr9Row("9_PAYABLE", "Total Tax Payable (including RCM)", table4N, scale),
            bucketToGstr9Row("9_NET_CASH", "Net Tax Payable in Cash after ITC", gstr3bYear.netTaxPayable())
        );

        // Tables 10-16 (Prior FY amendments, differential tax, demands/refunds, composition/deemed supply)
        BucketAcc zeroBucket = new BucketAcc();
        List<StatutoryDtos.Gstr9TableRowDto> table10To13 = List.of(
            toGstr9Row("10", "Supplies / tax declared through Amendments (+) net of debit notes", zeroBucket, scale),
            toGstr9Row("11", "Supplies / tax reduced through Amendments (-) net of credit notes", zeroBucket, scale),
            toGstr9Row("12", "Reversal of ITC availed during previous financial year", zeroBucket, scale),
            toGstr9Row("13", "ITC availed for the previous financial year", zeroBucket, scale)
        );
        List<StatutoryDtos.Gstr9TableRowDto> table14 = List.of(
            toGstr9Row("14_PAYABLE", "Differential tax paid on account of declaration in Table 10 & 11", zeroBucket, scale)
        );
        List<StatutoryDtos.Gstr9TableRowDto> table15 = List.of(
            toGstr9Row("15A_15G", "Particulars of Demands and Refunds", zeroBucket, scale)
        );
        List<StatutoryDtos.Gstr9TableRowDto> table16 = List.of(
            toGstr9Row("16A", "Supplies received from Composition taxpayers", zeroBucket, scale),
            toGstr9Row("16B", "Deemed supply under Section 143", zeroBucket, scale),
            toGstr9Row("16C", "Goods sent on approval basis but not returned", zeroBucket, scale)
        );

        // Books vs GSTR-1 vs GSTR-3B Variance Table
        BigDecimal gstr3bOutTaxable = new BigDecimal(gstr3bYear.outwardTaxable().taxableValue())
            .add(new BigDecimal(gstr3bYear.outwardZeroRated().taxableValue()));
        BigDecimal gstr3bOutIgst = new BigDecimal(gstr3bYear.outwardTaxable().igstAmount())
            .add(new BigDecimal(gstr3bYear.outwardZeroRated().igstAmount()));
        BigDecimal gstr3bOutCgst = new BigDecimal(gstr3bYear.outwardTaxable().cgstAmount())
            .add(new BigDecimal(gstr3bYear.outwardZeroRated().cgstAmount()));
        BigDecimal gstr3bOutSgst = new BigDecimal(gstr3bYear.outwardTaxable().sgstAmount())
            .add(new BigDecimal(gstr3bYear.outwardZeroRated().sgstAmount()));
        BigDecimal gstr3bOutCess = new BigDecimal(gstr3bYear.outwardTaxable().cessAmount())
            .add(new BigDecimal(gstr3bYear.outwardZeroRated().cessAmount()));

        List<StatutoryDtos.Gstr9VarianceRowDto> variance = List.of(
            buildVarianceRow("OUTWARD_TAXABLE", new BigDecimal(gstr1Year.totalTaxableValue()),
                new BigDecimal(gstr1Year.totalTaxableValue()), gstr3bOutTaxable, scale),
            buildVarianceRow("OUTWARD_IGST", new BigDecimal(gstr1Year.totalIgst()),
                new BigDecimal(gstr1Year.totalIgst()), gstr3bOutIgst, scale),
            buildVarianceRow("OUTWARD_CGST", new BigDecimal(gstr1Year.totalCgst()),
                new BigDecimal(gstr1Year.totalCgst()), gstr3bOutCgst, scale),
            buildVarianceRow("OUTWARD_SGST", new BigDecimal(gstr1Year.totalSgst()),
                new BigDecimal(gstr1Year.totalSgst()), gstr3bOutSgst, scale),
            buildVarianceRow("OUTWARD_CESS", new BigDecimal(gstr1Year.totalCess()),
                new BigDecimal(gstr1Year.totalCess()), gstr3bOutCess, scale),
            buildVarianceRow("INWARD_ITC_TOTAL", booksItcBucket.totalTax(),
                portal2bBucket.totalTax().signum() == 0 ? booksItcBucket.totalTax() : portal2bBucket.totalTax(),
                booksItcBucket.totalTax(), scale)
        );

        List<StatutoryDtos.Gstr1HsnSummaryRowDto> table17OutwardHsn = new ArrayList<>();
        table17OutwardHsn.addAll(gstr1Year.hsnB2b());
        table17OutwardHsn.addAll(gstr1Year.hsnB2c());

        List<StatutoryDtos.Gstr1HsnSummaryRowDto> table18InwardHsn = loadInwardHsnSummary(
            companyId,
            fy.startDate(),
            fy.endDate(),
            gstRegistrationId,
            scale
        );

        boolean hsnOnly = "HSN_ONLY".equals(sections);
        return new StatutoryDtos.Gstr9ReportDto(
            fy.id(),
            fy.label(),
            gstr1Year.gstin(),
            hsnOnly ? List.of() : table4,
            hsnOnly ? List.of() : table5,
            hsnOnly ? List.of() : table6,
            hsnOnly ? List.of() : table7,
            hsnOnly ? List.of() : table8,
            hsnOnly ? List.of() : table9,
            List.copyOf(table17OutwardHsn),
            table18InwardHsn,
            gstr1Year.totalTaxableValue(),
            gstr1Year.totalTax(),
            gstr3bYear.eligibleItc().totalTax(),
            gstr3bYear.itcReversed().totalTax(),
            gstr3bYear.netTaxPayable().totalTax(),
            ExactMoneyValidator.formatExactScale(reconDiffTotal, scale),
            gstr1Year.gstRegistrationId(),
            sections,
            hsnOnly ? List.of() : table10To13,
            hsnOnly ? List.of() : table14,
            hsnOnly ? List.of() : table15,
            hsnOnly ? List.of() : table16,
            hsnOnly ? List.of() : variance
        );
    }

    public byte[] exportGstr9(
        MoneyCraftPrincipal principal,
        UUID companyId,
        UUID fiscalYearId,
        String rawFormat
    ) {
        return exportGstr9(principal, companyId, fiscalYearId, null, "ALL_SECTIONS", rawFormat);
    }

    public byte[] exportGstr9(
        MoneyCraftPrincipal principal,
        UUID companyId,
        UUID fiscalYearId,
        UUID gstRegistrationId,
        String rawSections,
        String rawFormat
    ) {
        StatutoryDtos.Gstr9ReportDto report = getGstr9(
            principal, companyId, fiscalYearId, gstRegistrationId, rawSections
        );
        String format = rawFormat == null ? "XLSX" : rawFormat.trim().toUpperCase(Locale.ROOT);
        if ("JSON".equals(format)) {
            try {
                return objectMapper.writerWithDefaultPrettyPrinter()
                    .writeValueAsString(report)
                    .getBytes(StandardCharsets.UTF_8);
            } catch (JacksonException ex) {
                throw new IllegalStateException("Failed to serialize GSTR-9 JSON", ex);
            }
        }
        if (!"XLSX".equals(format)) {
            throw new MoneyCraftException(
                HttpStatus.BAD_REQUEST,
                "MC-GSTR9-FORMAT-INVALID",
                "Unsupported GSTR-9 Export Format",
                "format must be XLSX or JSON."
            );
        }
        return renderGstr9Workbook(report);
    }

    // -------------------------------------------------------------------------
    // Internal Synthesis, Parsers & Apache POI Workbook Helpers
    // -------------------------------------------------------------------------

    record DateWindow(
        LocalDate fromDate,
        LocalDate toDate,
        String returnPeriodLabel,
        Set<String> coveredFilingPeriods
    ) {
    }

    private record FiscalYearWindow(
        UUID id,
        String label,
        LocalDate startDate,
        LocalDate endDate
    ) {
    }

    private record OutwardAllocRow(
        UUID journalId,
        LocalDate voucherDate,
        String voucherNumber,
        String baseCategory,
        String partyName,
        String partyGstin,
        String posState,
        boolean isRcm,
        String supplyNature,
        String hsnSacCode,
        String uqcCode,
        BigDecimal billedQty,
        BigDecimal assessableValue,
        BigDecimal gstRatePct,
        BigDecimal igstAmount,
        BigDecimal cgstAmount,
        BigDecimal sgstAmount,
        BigDecimal cessAmount,
        String exportType,
        String shippingBillNo,
        LocalDate shippingBillDate,
        String shippingPortCode,
        String originalInvoiceNo,
        LocalDate originalInvoiceDate,
        String cdnReasonCode
    ) {
        String hsnOrDefault(String raw) {
            return raw == null || raw.isBlank() ? "0000" : raw.trim();
        }
    }

    private record ParsedGstr2bRow(
        String supplierGstin,
        String supplierName,
        String docType,
        String invoiceNumber,
        LocalDate invoiceDate,
        String placeOfSupply,
        boolean reverseCharge,
        BigDecimal taxableValue,
        BigDecimal igst,
        BigDecimal cgst,
        BigDecimal sgst,
        BigDecimal cess,
        String itcAvailability
    ) {
    }

    private record BookPurchaseCandidate(
        UUID journalId,
        String voucherNumber,
        String supplierInvoiceNo,
        LocalDate voucherDate,
        String baseCategory,
        String supplierGstin,
        String supplierName,
        String posState,
        boolean isRcm,
        BigDecimal taxable,
        BigDecimal igst,
        BigDecimal cgst,
        BigDecimal sgst,
        BigDecimal cess
    ) {
        BigDecimal totalTax() {
            return igst.add(cgst).add(sgst).add(cess);
        }
    }

    private record B2csKey(String supplyType, String pos, BigDecimal ratePct) {
    }

    private record HsnKey(String hsn, String uqc, BigDecimal ratePct) {
    }

    private record DocSeriesGroupKey(String voucherTypeName, String baseCategory, UUID numberSeriesId) {
    }

    private static final class ExemptAcc {
        BigDecimal nilRated = BigDecimal.ZERO;
        BigDecimal exempt = BigDecimal.ZERO;
        BigDecimal nonGst = BigDecimal.ZERO;
    }

    static final class BucketAcc {
        BigDecimal taxable = BigDecimal.ZERO;
        BigDecimal igst = BigDecimal.ZERO;
        BigDecimal cgst = BigDecimal.ZERO;
        BigDecimal sgst = BigDecimal.ZERO;
        BigDecimal cess = BigDecimal.ZERO;

        void add(BigDecimal tx, BigDecimal i, BigDecimal c, BigDecimal s, BigDecimal cs) {
            taxable = taxable.add(tx);
            igst = igst.add(i);
            cgst = cgst.add(c);
            sgst = sgst.add(s);
            cess = cess.add(cs);
        }

        void addSigned(OutwardAllocRow r, BigDecimal sign) {
            add(
                r.assessableValue().multiply(sign),
                r.igstAmount().multiply(sign),
                r.cgstAmount().multiply(sign),
                r.sgstAmount().multiply(sign),
                r.cessAmount().multiply(sign)
            );
        }

        void addStrings(String tx, String i, String c, String s, String cs) {
            add(
                tx == null ? BigDecimal.ZERO : new BigDecimal(tx),
                i == null ? BigDecimal.ZERO : new BigDecimal(i),
                c == null ? BigDecimal.ZERO : new BigDecimal(c),
                s == null ? BigDecimal.ZERO : new BigDecimal(s),
                cs == null ? BigDecimal.ZERO : new BigDecimal(cs)
            );
        }

        BigDecimal totalTax() {
            return igst.add(cgst).add(sgst).add(cess);
        }
    }

    private static final class HsnAcc {
        BigDecimal qty = BigDecimal.ZERO;
        BigDecimal taxable = BigDecimal.ZERO;
        BigDecimal igst = BigDecimal.ZERO;
        BigDecimal cgst = BigDecimal.ZERO;
        BigDecimal sgst = BigDecimal.ZERO;
        BigDecimal cess = BigDecimal.ZERO;

        void add(BigDecimal q, BigDecimal tx, BigDecimal i, BigDecimal c, BigDecimal s, BigDecimal cs) {
            qty = qty.add(q);
            taxable = taxable.add(tx);
            igst = igst.add(i);
            cgst = cgst.add(c);
            sgst = sgst.add(s);
            cess = cess.add(cs);
        }
    }

    private record BookMatchResult(UUID matchedJournalId, String matchStatus) {
    }

    private record ItcSynthesisResult(
        BucketAcc allOtherItc,
        BucketAcc netEligible,
        BucketAcc reversedTotal,
        int imsAcceptedCount,
        BigDecimal imsPendingDeferred,
        BigDecimal imsReductionTotal
    ) {
    }

    private static void accumulateHsn(
        OutwardAllocRow r,
        BigDecimal sign,
        boolean hasPartyGstin,
        StatRulePackAndGstMasterService.RulePackConfig rulePack,
        Map<HsnKey, HsnAcc> hsnB2bMap,
        Map<HsnKey, HsnAcc> hsnB2cMap
    ) {
        String hsn = r.hsnOrDefault(r.hsnSacCode());
        boolean isSac = rulePack.omitUqcForPureSac() && hsn.startsWith(rulePack.sacPrefix());
        String uqc = isSac ? "NA" : (r.uqcCode() == null || r.uqcCode().isBlank() ? "NOS" : r.uqcCode());
        BigDecimal qtyForHsn = isSac ? BigDecimal.ZERO : r.billedQty().multiply(sign);
        HsnKey hk = new HsnKey(hsn, uqc, r.gstRatePct().stripTrailingZeros());
        Map<HsnKey, HsnAcc> targetHsnMap = hasPartyGstin ? hsnB2bMap : hsnB2cMap;
        targetHsnMap.computeIfAbsent(hk, k -> new HsnAcc()).add(
            qtyForHsn,
            r.assessableValue().multiply(sign),
            r.igstAmount().multiply(sign),
            r.cgstAmount().multiply(sign),
            r.sgstAmount().multiply(sign),
            r.cessAmount().multiply(sign)
        );
    }

    private static boolean isExemptOrNonGst(String supplyNature) {
        return "EXEMPT".equals(supplyNature) || "NIL_RATED".equals(supplyNature) || "NON_GST".equals(supplyNature);
    }

    private static Map<String, ExemptAcc> initTable8ExemptMap() {
        Map<String, ExemptAcc> map = new LinkedHashMap<>();
        map.put("INTRA_B2B", new ExemptAcc());
        map.put("INTER_B2B", new ExemptAcc());
        map.put("INTRA_B2C", new ExemptAcc());
        map.put("INTER_B2C", new ExemptAcc());
        return map;
    }

    private static String resolveTable8BucketKey(boolean isIntra, boolean hasPartyGstin) {
        if (isIntra) {
            return hasPartyGstin ? "INTRA_B2B" : "INTRA_B2C";
        }
        return hasPartyGstin ? "INTER_B2B" : "INTER_B2C";
    }

    private static List<StatutoryDtos.Gstr1ExemptSummaryRowDto> buildTable8ExemptDtos(
        Map<String, ExemptAcc> exemptMap,
        int scale
    ) {
        List<StatutoryDtos.Gstr1ExemptSummaryRowDto> rows = new ArrayList<>();
        for (Map.Entry<String, ExemptAcc> e : exemptMap.entrySet()) {
            ExemptAcc acc = e.getValue();
            if (acc.nilRated.signum() != 0 || acc.exempt.signum() != 0 || acc.nonGst.signum() != 0) {
                rows.add(
                    new StatutoryDtos.Gstr1ExemptSummaryRowDto(
                        e.getKey(),
                        ExactMoneyValidator.formatExactScale(acc.nilRated.setScale(scale, RoundingMode.HALF_UP), scale),
                        ExactMoneyValidator.formatExactScale(acc.exempt.setScale(scale, RoundingMode.HALF_UP), scale),
                        ExactMoneyValidator.formatExactScale(acc.nonGst.setScale(scale, RoundingMode.HALF_UP), scale)
                    )
                );
            }
        }
        return List.copyOf(rows);
    }

    private List<StatutoryDtos.Gstr1AdvanceRowDto> loadGstr1AdvancesReceived(
        UUID companyId,
        LocalDate fromDate,
        LocalDate toDate,
        UUID gstRegistrationId,
        String companyState,
        int scale
    ) {
        List<Object> params = new ArrayList<>();
        params.add(companyId);
        params.add(fromDate);
        params.add(toDate);
        StringBuilder regClause = new StringBuilder();
        if (gstRegistrationId != null) {
            regClause.append(" AND j.company_gstin_id = ?");
            params.add(gstRegistrationId);
        }

        Map<B2csKey, BucketAcc> advMap = new LinkedHashMap<>();
        String sql =
            """
            SELECT COALESCE(j.place_of_supply_state, ?) AS pos_state,
                   (ta.cgst_rate_pct + ta.sgst_utgst_rate_pct + ta.igst_rate_pct) AS gst_rate_pct,
                   ta.assessable_value, ta.igst_amount, ta.cgst_amount, ta.sgst_utgst_amount, ta.cess_amount
              FROM mc_tax_allocation ta
              JOIN mc_journal j
                ON j.company_id = ta.company_id AND j.id = ta.journal_id
              JOIN mc_voucher_type vt
                ON vt.company_id = j.company_id AND vt.id = j.voucher_type_id
             WHERE ta.company_id = ?
               AND j.status = 'POSTED'
               AND j.posting_nature = 'NORMAL'
               AND j.is_post_dated = false
               AND j.voucher_date BETWEEN ? AND ?
               AND vt.base_category = 'RECEIPT'
               AND ta.is_uncertain_transaction = false
            """ + regClause;
        List<Object> fullParams = new ArrayList<>();
        fullParams.add(companyState);
        fullParams.addAll(params);

        businessJdbcTemplate.query(
            sql,
            rs -> {
                String pos = rs.getString("pos_state");
                String splyTy = companyState.equals(pos) ? "INTRA" : "INTER";
                B2csKey key = new B2csKey(splyTy, pos, rs.getBigDecimal("gst_rate_pct").stripTrailingZeros());
                advMap.computeIfAbsent(key, k -> new BucketAcc()).add(
                    rs.getBigDecimal("assessable_value"),
                    rs.getBigDecimal("igst_amount"),
                    rs.getBigDecimal("cgst_amount"),
                    rs.getBigDecimal("sgst_utgst_amount"),
                    rs.getBigDecimal("cess_amount")
                );
            },
            fullParams.toArray()
        );

        return toAdvanceDtos(advMap, scale);
    }

    List<StatutoryDtos.Gstr1AdvanceRowDto> loadGstr1AdvancesAdjusted(
        UUID companyId,
        LocalDate fromDate,
        LocalDate toDate,
        UUID gstRegistrationId,
        String companyState,
        int scale
    ) {
        StringBuilder regClause = new StringBuilder();
        if (gstRegistrationId != null) {
            regClause.append(" AND j.company_gstin_id = ?");
        }

        Map<B2csKey, BucketAcc> adjMap = new LinkedHashMap<>();
        String sql =
            """
            SELECT COALESCE(j.place_of_supply_state, ?) AS pos_state,
                   COALESCE(ta_sum.avg_rate, 0::numeric) AS gst_rate_pct,
                   ba.amount AS adj_amount
              FROM mc_bill_allocation ba
              JOIN mc_journal_line jl
                ON jl.company_id = ba.company_id AND jl.id = ba.journal_line_id
              JOIN mc_journal j
                ON j.company_id = jl.company_id AND j.id = jl.journal_id
              JOIN mc_voucher_type vt
                ON vt.company_id = j.company_id AND vt.id = j.voucher_type_id
              LEFT JOIN (
                  SELECT journal_id,
                         MAX(cgst_rate_pct + sgst_utgst_rate_pct + igst_rate_pct) AS avg_rate
                    FROM mc_tax_allocation
                   WHERE company_id = ?
                   GROUP BY journal_id
              ) ta_sum ON ta_sum.journal_id = j.id
             WHERE ba.company_id = ?
               AND ba.allocation_type = 'AGST_REF'
               AND j.status = 'POSTED'
               AND j.posting_nature = 'NORMAL'
               AND j.is_post_dated = false
               AND j.voucher_date BETWEEN ? AND ?
               AND vt.base_category = 'SALES'
               AND EXISTS (
                   SELECT 1
                     FROM mc_bill_allocation adv_ba
                     JOIN mc_journal_line adv_jl
                       ON adv_jl.company_id = adv_ba.company_id AND adv_jl.id = adv_ba.journal_line_id
                     JOIN mc_journal adv_j
                       ON adv_j.company_id = adv_jl.company_id AND adv_j.id = adv_jl.journal_id
                     JOIN mc_voucher_type adv_vt
                       ON adv_vt.company_id = adv_j.company_id AND adv_vt.id = adv_j.voucher_type_id
                    WHERE adv_ba.company_id = ba.company_id
                      AND adv_ba.bill_name = ba.bill_name
                      AND adv_ba.allocation_type = 'ADVANCE'
                      AND adv_j.status = 'POSTED'
                      AND adv_j.posting_nature = 'NORMAL'
                      AND adv_j.is_post_dated = false
                      AND adv_vt.base_category = 'RECEIPT'
               )
            """ + regClause;
        List<Object> qParams = new ArrayList<>();
        qParams.add(companyState);
        qParams.add(companyId);
        qParams.add(companyId);
        qParams.add(fromDate);
        qParams.add(toDate);
        if (gstRegistrationId != null) {
            qParams.add(gstRegistrationId);
        }

        businessJdbcTemplate.query(
            sql,
            rs -> {
                String pos = rs.getString("pos_state");
                String splyTy = companyState.equals(pos) ? "INTRA" : "INTER";
                BigDecimal rate = rs.getBigDecimal("gst_rate_pct").stripTrailingZeros();
                BigDecimal amt = rs.getBigDecimal("adj_amount");
                BigDecimal tax = amt.multiply(rate).divide(new BigDecimal("100"), scale, RoundingMode.HALF_UP);
                BigDecimal igst = "INTER".equals(splyTy) ? tax : BigDecimal.ZERO;
                BigDecimal cgst = "INTRA".equals(splyTy)
                    ? tax.divide(new BigDecimal("2"), scale, RoundingMode.HALF_UP) : BigDecimal.ZERO;
                BigDecimal sgst = "INTRA".equals(splyTy) ? tax.subtract(cgst) : BigDecimal.ZERO;
                B2csKey key = new B2csKey(splyTy, pos, rate);
                adjMap.computeIfAbsent(key, k -> new BucketAcc()).add(amt, igst, cgst, sgst, BigDecimal.ZERO);
            },
            qParams.toArray()
        );
        return toAdvanceDtos(adjMap, scale);
    }

    private static List<StatutoryDtos.Gstr1AdvanceRowDto> toAdvanceDtos(Map<B2csKey, BucketAcc> map, int scale) {
        List<StatutoryDtos.Gstr1AdvanceRowDto> list = new ArrayList<>();
        for (Map.Entry<B2csKey, BucketAcc> e : map.entrySet()) {
            B2csKey k = e.getKey();
            BucketAcc b = e.getValue();
            list.add(
                new StatutoryDtos.Gstr1AdvanceRowDto(
                    k.pos(),
                    k.supplyType(),
                    StatRulePackAndGstMasterService.formatRate2(k.ratePct()),
                    ExactMoneyValidator.formatExactScale(b.taxable.setScale(scale, RoundingMode.HALF_UP), scale),
                    ExactMoneyValidator.formatExactScale(b.igst.setScale(scale, RoundingMode.HALF_UP), scale),
                    ExactMoneyValidator.formatExactScale(b.cgst.setScale(scale, RoundingMode.HALF_UP), scale),
                    ExactMoneyValidator.formatExactScale(b.sgst.setScale(scale, RoundingMode.HALF_UP), scale),
                    ExactMoneyValidator.formatExactScale(b.cess.setScale(scale, RoundingMode.HALF_UP), scale)
                )
            );
        }
        return List.copyOf(list);
    }

    private DateWindow resolveDateWindow(
        UUID companyId,
        LocalDate rawFrom,
        LocalDate rawTo,
        String rawReturnPeriod
    ) {
        if (rawFrom == null && rawTo == null && rawReturnPeriod != null && rawReturnPeriod.trim().length() == 6) {
            String rp = rawReturnPeriod.trim();
            int month = Integer.parseInt(rp.substring(0, 2));
            int year = Integer.parseInt(rp.substring(2, 6));
            YearMonth ym = YearMonth.of(year, month);
            return new DateWindow(ym.atDay(1), ym.atEndOfMonth(), rp, Set.of(rp));
        }

        LocalDate from = rawFrom;
        LocalDate to = rawTo;
        if (from == null || to == null) {
            FiscalYearWindow fy = resolveFiscalYearWindow(companyId, null);
            if (from == null) {
                from = fy.startDate();
            }
            if (to == null) {
                to = fy.endDate();
            }
        }
        Set<String> periods = new LinkedHashSet<>();
        YearMonth cur = YearMonth.from(from);
        YearMonth end = YearMonth.from(to);
        while (!cur.isAfter(end)) {
            periods.add(String.format(Locale.ROOT, "%02d%04d", cur.getMonthValue(), cur.getYear()));
            cur = cur.plusMonths(1);
        }
        String label = (rawReturnPeriod != null && !rawReturnPeriod.isBlank())
            ? rawReturnPeriod.trim()
            : FILING_PERIOD_FMT.format(to);
        if (rawReturnPeriod != null && !rawReturnPeriod.isBlank()) {
            periods = Set.of(rawReturnPeriod.trim());
        }
        return new DateWindow(from, to, label, Set.copyOf(periods));
    }

    private FiscalYearWindow resolveFiscalYearWindow(UUID companyId, UUID fiscalYearId) {
        if (fiscalYearId != null) {
            List<FiscalYearWindow> rows = businessJdbcTemplate.query(
                "SELECT id, display_label, start_date, end_date FROM mc_fiscal_year WHERE company_id = ? AND id = ?",
                (rs, rowNum) -> new FiscalYearWindow(
                    rs.getObject("id", UUID.class),
                    rs.getString("display_label"),
                    rs.getObject("start_date", LocalDate.class),
                    rs.getObject("end_date", LocalDate.class)
                ),
                companyId,
                fiscalYearId
            );
            if (rows.isEmpty()) {
                throw new MoneyCraftException(
                    HttpStatus.NOT_FOUND,
                    "MC-ACC-FY-NOT-FOUND",
                    "Fiscal Year Not Found",
                    "Fiscal year " + fiscalYearId + " does not exist."
                );
            }
            return rows.getFirst();
        }

        List<FiscalYearWindow> all = businessJdbcTemplate.query(
            """
            SELECT id, display_label, start_date, end_date
              FROM mc_fiscal_year
             WHERE company_id = ?
             ORDER BY is_closed ASC, start_date DESC
             LIMIT 1
            """,
            (rs, rowNum) -> new FiscalYearWindow(
                rs.getObject("id", UUID.class),
                rs.getString("display_label"),
                rs.getObject("start_date", LocalDate.class),
                rs.getObject("end_date", LocalDate.class)
            ),
            companyId
        );
        if (all.isEmpty()) {
            return new FiscalYearWindow(
                null,
                "FY 2025-26",
                LocalDate.of(2025, 4, 1),
                LocalDate.of(2026, 3, 31)
            );
        }
        return all.getFirst();
    }

    private List<OutwardAllocRow> loadOutwardAllocRows(
        UUID companyId,
        LocalDate fromDate,
        LocalDate toDate,
        UUID gstRegistrationId
    ) {
        List<Object> params = new ArrayList<>();
        params.add(companyId);
        params.add(fromDate);
        params.add(toDate);

        StringBuilder regClause = new StringBuilder();
        if (gstRegistrationId != null) {
            regClause.append(" AND j.company_gstin_id = ?");
            params.add(gstRegistrationId);
        }

        String sql =
            """
            SELECT j.id AS journal_id, j.voucher_date, COALESCE(j.voucher_number, '') AS voucher_number,
                   vt.base_category, COALESCE(pl.name, COALESCE(j.party_mailing_name, 'Cash')) AS party_name,
                   j.party_gstin, COALESCE(j.place_of_supply_state, '33') AS pos_state,
                   ta.is_rcm, ta.supply_nature, ta.hsn_sac_code, ta.gst_uqc_code,
                   ta.billed_qty, ta.assessable_value,
                   (ta.cgst_rate_pct + ta.sgst_utgst_rate_pct + ta.igst_rate_pct) AS gst_rate_pct,
                   ta.igst_amount, ta.cgst_amount, ta.sgst_utgst_amount, ta.cess_amount,
                   j.export_type, j.shipping_bill_no, j.shipping_bill_date, j.shipping_port_code,
                   j.original_invoice_no, j.original_invoice_date, j.cdn_reason_code
              FROM mc_tax_allocation ta
              JOIN mc_journal j
                ON j.company_id = ta.company_id AND j.id = ta.journal_id
              JOIN mc_voucher_type vt
                ON vt.company_id = j.company_id AND vt.id = j.voucher_type_id
              LEFT JOIN mc_ledger pl
                ON pl.company_id = j.company_id AND pl.id = j.party_ledger_id
             WHERE ta.company_id = ?
               AND j.status = 'POSTED'
               AND j.posting_nature = 'NORMAL'
               AND j.is_post_dated = false
               AND j.voucher_date BETWEEN ? AND ?
               AND vt.base_category IN ('SALES', 'CREDIT_NOTE', 'DEBIT_NOTE')
               AND ta.itc_eligibility = 'NOT_APPLICABLE'
               AND ta.is_rcm = false
               AND ta.is_uncertain_transaction = false
            """ + regClause + " ORDER BY j.voucher_date ASC, j.voucher_number ASC, ta.created_at ASC";

        return businessJdbcTemplate.query(
            sql,
            (rs, rowNum) -> new OutwardAllocRow(
                rs.getObject("journal_id", UUID.class),
                rs.getObject("voucher_date", LocalDate.class),
                rs.getString("voucher_number"),
                rs.getString("base_category"),
                rs.getString("party_name"),
                rs.getString("party_gstin"),
                rs.getString("pos_state"),
                rs.getBoolean("is_rcm"),
                rs.getString("supply_nature"),
                rs.getString("hsn_sac_code"),
                rs.getString("gst_uqc_code"),
                rs.getBigDecimal("billed_qty"),
                rs.getBigDecimal("assessable_value"),
                rs.getBigDecimal("gst_rate_pct"),
                rs.getBigDecimal("igst_amount"),
                rs.getBigDecimal("cgst_amount"),
                rs.getBigDecimal("sgst_utgst_amount"),
                rs.getBigDecimal("cess_amount"),
                rs.getString("export_type"),
                rs.getString("shipping_bill_no"),
                rs.getObject("shipping_bill_date", LocalDate.class),
                rs.getString("shipping_port_code"),
                rs.getString("original_invoice_no"),
                rs.getObject("original_invoice_date", LocalDate.class),
                rs.getString("cdn_reason_code")
            ),
            params.toArray()
        );
    }

    private List<StatutoryDtos.Gstr1DocSummaryRowDto> loadGstr1DocumentSummary(
        UUID companyId,
        LocalDate fromDate,
        LocalDate toDate,
        UUID gstRegistrationId
    ) {
        List<Object> params = new ArrayList<>();
        params.add(companyId);
        params.add(fromDate);
        params.add(toDate);
        StringBuilder regClause = new StringBuilder();
        if (gstRegistrationId != null) {
            regClause.append(" AND j.company_gstin_id = ?");
            params.add(gstRegistrationId);
        }

        String sql =
            """
            SELECT vt.name AS voucher_type_name,
                   vt.base_category,
                   j.number_series_id,
                   j.voucher_number,
                   j.status
              FROM mc_journal j
              JOIN mc_voucher_type vt
                ON vt.company_id = j.company_id AND vt.id = j.voucher_type_id
             WHERE j.company_id = ?
               AND j.posting_nature = 'NORMAL'
               AND j.is_post_dated = false
               AND j.voucher_number IS NOT NULL
               AND j.voucher_date BETWEEN ? AND ?
               AND vt.base_category IN ('SALES', 'CREDIT_NOTE', 'DEBIT_NOTE', 'DELIVERY_NOTE')
               AND j.status IN ('POSTED', 'REVERSED', 'CANCELLED')
            """ + regClause + " ORDER BY vt.base_category ASC, vt.name ASC";

        Map<DocSeriesGroupKey, List<Map<String, Object>>> grouped = new LinkedHashMap<>();
        List<Map<String, Object>> rawRows = businessJdbcTemplate.queryForList(sql, params.toArray());
        for (Map<String, Object> r : rawRows) {
            DocSeriesGroupKey key = new DocSeriesGroupKey(
                (String) r.get("voucher_type_name"),
                (String) r.get("base_category"),
                (UUID) r.get("number_series_id")
            );
            grouped.computeIfAbsent(key, k -> new ArrayList<>()).add(r);
        }

        Map<UUID, Long> unusedBySeries = new HashMap<>();
        businessJdbcTemplate.query(
            """
            SELECT number_series_id, COUNT(*) AS cnt
              FROM mc_unused_voucher_number
             WHERE company_id = ?
               AND status IN ('AVAILABLE', 'CANCELLED_FOR_GSTR1')
             GROUP BY number_series_id
            """,
            rs -> {
                unusedBySeries.put(rs.getObject("number_series_id", UUID.class), rs.getLong("cnt"));
            },
            companyId
        );

        List<StatutoryDtos.Gstr1DocSummaryRowDto> out = new ArrayList<>();
        for (Map.Entry<DocSeriesGroupKey, List<Map<String, Object>>> entry : grouped.entrySet()) {
            DocSeriesGroupKey k = entry.getKey();
            List<Map<String, Object>> list = entry.getValue();
            List<String> numbers = list.stream()
                .map(m -> (String) m.get("voucher_number"))
                .filter(GstReturnsAndImsService::notBlank)
                .sorted(GstReturnsAndImsService::compareNaturalVoucherNumbers)
                .toList();
            String fromNo = numbers.isEmpty() ? "" : numbers.getFirst();
            String toNo = numbers.isEmpty() ? "" : numbers.getLast();
            long total = list.size();
            long cancelled = list.stream().filter(m -> "CANCELLED".equals(m.get("status"))).count();
            long netIssued = total - cancelled;
            long unused = k.numberSeriesId() == null ? 0L : unusedBySeries.getOrDefault(k.numberSeriesId(), 0L);

            String nature = switch (k.baseCategory()) {
                case "SALES" -> "Invoices for outward supply";
                case "CREDIT_NOTE" -> "Credit Note";
                case "DEBIT_NOTE" -> "Debit Note";
                default -> "Delivery Challan";
            };
            out.add(
                new StatutoryDtos.Gstr1DocSummaryRowDto(
                    nature,
                    k.voucherTypeName(),
                    k.baseCategory(),
                    fromNo,
                    toNo,
                    total,
                    cancelled,
                    netIssued,
                    k.numberSeriesId(),
                    unused
                )
            );
        }
        return List.copyOf(out);
    }

    private BucketAcc loadRcmBucket(
        UUID companyId,
        LocalDate fromDate,
        LocalDate toDate,
        UUID gstRegistrationId
    ) {
        List<Object> params = new ArrayList<>();
        params.add(companyId);
        params.add(fromDate);
        params.add(toDate);
        StringBuilder regClause = new StringBuilder();
        if (gstRegistrationId != null) {
            regClause.append(" AND j.company_gstin_id = ?");
            params.add(gstRegistrationId);
        }
        BucketAcc acc = new BucketAcc();
        String sql =
            """
            SELECT COALESCE(SUM(ta.assessable_value), 0::numeric) AS tx,
                   COALESCE(SUM(ta.igst_amount), 0::numeric) AS igst,
                   COALESCE(SUM(ta.cgst_amount), 0::numeric) AS cgst,
                   COALESCE(SUM(ta.sgst_utgst_amount), 0::numeric) AS sgst,
                   COALESCE(SUM(ta.cess_amount), 0::numeric) AS cess
              FROM mc_tax_allocation ta
              JOIN mc_journal j
                ON j.company_id = ta.company_id AND j.id = ta.journal_id
             WHERE ta.company_id = ?
               AND j.status = 'POSTED'
               AND j.posting_nature = 'NORMAL'
               AND j.is_post_dated = false
               AND j.voucher_date BETWEEN ? AND ?
               AND ta.is_rcm = true
               AND ta.is_uncertain_transaction = false
            """ + regClause;
        businessJdbcTemplate.query(
            sql,
            rs -> {
                acc.add(
                    rs.getBigDecimal("tx"),
                    rs.getBigDecimal("igst"),
                    rs.getBigDecimal("cgst"),
                    rs.getBigDecimal("sgst"),
                    rs.getBigDecimal("cess")
                );
            },
            params.toArray()
        );
        return acc;
    }

    private StatutoryDtos.Gstr3bTable5ExemptInwardDto loadGstr3bTable5ExemptInward(
        UUID companyId,
        LocalDate fromDate,
        LocalDate toDate,
        UUID gstRegistrationId,
        String companyState,
        int scale
    ) {
        List<Object> params = new ArrayList<>();
        params.add(companyId);
        params.add(fromDate);
        params.add(toDate);
        StringBuilder regClause = new StringBuilder();
        if (gstRegistrationId != null) {
            regClause.append(" AND j.company_gstin_id = ?");
            params.add(gstRegistrationId);
        }

        final BigDecimal[] interExempt = {BigDecimal.ZERO};
        final BigDecimal[] intraExempt = {BigDecimal.ZERO};
        final BigDecimal[] interNonGst = {BigDecimal.ZERO};
        final BigDecimal[] intraNonGst = {BigDecimal.ZERO};

        String sql =
            """
            SELECT ta.supply_nature,
                   COALESCE(j.party_state_code, COALESCE(j.place_of_supply_state, '')) AS party_state,
                   ta.assessable_value
              FROM mc_tax_allocation ta
              JOIN mc_journal j
                ON j.company_id = ta.company_id AND j.id = ta.journal_id
              JOIN mc_voucher_type vt
                ON vt.company_id = j.company_id AND vt.id = j.voucher_type_id
             WHERE ta.company_id = ?
               AND j.status = 'POSTED'
               AND j.posting_nature = 'NORMAL'
               AND j.is_post_dated = false
               AND j.voucher_date BETWEEN ? AND ?
               AND vt.base_category = 'PURCHASE'
               AND ta.supply_nature IN ('EXEMPT', 'NIL_RATED', 'NON_GST')
               AND ta.is_uncertain_transaction = false
            """ + regClause;

        businessJdbcTemplate.query(
            sql,
            rs -> {
                String sn = rs.getString("supply_nature");
                String pState = rs.getString("party_state");
                boolean isIntra = pState == null || pState.isBlank() || companyState.equals(pState);
                BigDecimal val = rs.getBigDecimal("assessable_value");
                if ("NON_GST".equals(sn)) {
                    if (isIntra) {
                        intraNonGst[0] = intraNonGst[0].add(val);
                    } else {
                        interNonGst[0] = interNonGst[0].add(val);
                    }
                } else {
                    if (isIntra) {
                        intraExempt[0] = intraExempt[0].add(val);
                    } else {
                        interExempt[0] = interExempt[0].add(val);
                    }
                }
            },
            params.toArray()
        );

        return new StatutoryDtos.Gstr3bTable5ExemptInwardDto(
            ExactMoneyValidator.formatExactScale(interExempt[0].setScale(scale, RoundingMode.HALF_UP), scale),
            ExactMoneyValidator.formatExactScale(intraExempt[0].setScale(scale, RoundingMode.HALF_UP), scale),
            ExactMoneyValidator.formatExactScale(interNonGst[0].setScale(scale, RoundingMode.HALF_UP), scale),
            ExactMoneyValidator.formatExactScale(intraNonGst[0].setScale(scale, RoundingMode.HALF_UP), scale)
        );
    }

    private ItcSynthesisResult synthesizeEligibleAndReversedItc(
        UUID companyId,
        DateWindow window,
        UUID gstRegistrationId,
        BucketAcc rcmBucket,
        int scale
    ) {
        List<Object> bookParams = new ArrayList<>();
        bookParams.add(companyId);
        bookParams.add(window.fromDate());
        bookParams.add(window.toDate());
        StringBuilder regClause = new StringBuilder();
        if (gstRegistrationId != null) {
            regClause.append(" AND j.company_gstin_id = ?");
            bookParams.add(gstRegistrationId);
        }

        BucketAcc unmatchedBooksItc = new BucketAcc();
        BucketAcc purchaseReturnsReversed = new BucketAcc();

        String bookSql =
            """
            SELECT vt.base_category,
                   ta.assessable_value, ta.igst_amount, ta.cgst_amount, ta.sgst_utgst_amount, ta.cess_amount,
                   EXISTS (
                       SELECT 1 FROM mc_ims_inward_invoice ims
                        WHERE ims.company_id = ta.company_id
                          AND ims.matched_journal_id = ta.journal_id
                   ) AS has_ims_link
              FROM mc_tax_allocation ta
              JOIN mc_journal j
                ON j.company_id = ta.company_id AND j.id = ta.journal_id
              JOIN mc_voucher_type vt
                ON vt.company_id = j.company_id AND vt.id = j.voucher_type_id
             WHERE ta.company_id = ?
               AND j.status = 'POSTED'
               AND j.posting_nature = 'NORMAL'
               AND j.is_post_dated = false
               AND j.voucher_date BETWEEN ? AND ?
               AND ta.is_rcm = false
               AND ta.is_uncertain_transaction = false
               AND ta.itc_eligibility IN ('ELIGIBLE_INPUTS', 'ELIGIBLE_CAPITAL_GOODS', 'ELIGIBLE_INPUT_SERVICES')
            """ + regClause;

        businessJdbcTemplate.query(
            bookSql,
            rs -> {
                String cat = rs.getString("base_category");
                boolean hasIms = rs.getBoolean("has_ims_link");
                if ("DEBIT_NOTE".equals(cat)) {
                    purchaseReturnsReversed.add(
                        rs.getBigDecimal("assessable_value"),
                        rs.getBigDecimal("igst_amount"),
                        rs.getBigDecimal("cgst_amount"),
                        rs.getBigDecimal("sgst_utgst_amount"),
                        rs.getBigDecimal("cess_amount")
                    );
                } else if (!hasIms) {
                    unmatchedBooksItc.add(
                        rs.getBigDecimal("assessable_value"),
                        rs.getBigDecimal("igst_amount"),
                        rs.getBigDecimal("cgst_amount"),
                        rs.getBigDecimal("sgst_utgst_amount"),
                        rs.getBigDecimal("cess_amount")
                    );
                }
            },
            bookParams.toArray()
        );

        BucketAcc imsNetAccepted = new BucketAcc();
        BucketAcc imsReductionBucket = new BucketAcc();
        final int[] acceptedCount = {0};
        final BigDecimal[] pendingDeferred = {BigDecimal.ZERO};
        final BigDecimal[] reductionTotal = {BigDecimal.ZERO};

        List<Object> imsParams = new ArrayList<>();
        imsParams.add(companyId);
        StringBuilder imsWhere = new StringBuilder("company_id = ?");
        if (gstRegistrationId != null) {
            imsWhere.append(" AND gst_registration_id = ?");
            imsParams.add(gstRegistrationId);
        }

        businessJdbcTemplate.query(
            """
            SELECT portal_return_period,
                   COALESCE(effective_gstr3b_period, effective_filing_period) AS eff_3b_period,
                   exclude_from_gstr3b,
                   ims_action,
                   portal_taxable_value, portal_igst, portal_cgst, portal_sgst, portal_cess,
                   portal_itc_amount, itc_reduction_amount, is_rcm
              FROM mc_ims_inward_invoice
            """ + " WHERE " + imsWhere,
            rs -> {
                if (rs.getBoolean("is_rcm") || rs.getBoolean("exclude_from_gstr3b")) {
                    return;
                }
                String portalFp = rs.getString("portal_return_period");
                String effFp = rs.getString("eff_3b_period");
                String action = rs.getString("ims_action");
                BigDecimal portalItc = rs.getBigDecimal("portal_itc_amount");
                BigDecimal red = rs.getBigDecimal("itc_reduction_amount");

                if ("PENDING".equals(action) && window.coveredFilingPeriods().contains(portalFp)) {
                    pendingDeferred[0] = pendingDeferred[0].add(portalItc);
                    return;
                }
                if ("REJECT".equals(action)) {
                    return;
                }
                if (("ACCEPT".equals(action) || "NO_ACTION".equals(action))
                    && window.coveredFilingPeriods().contains(effFp)) {
                    if ("ACCEPT".equals(action)) {
                        acceptedCount[0]++;
                    }
                    BigDecimal tx = rs.getBigDecimal("portal_taxable_value");
                    BigDecimal igst = rs.getBigDecimal("portal_igst");
                    BigDecimal cgst = rs.getBigDecimal("portal_cgst");
                    BigDecimal sgst = rs.getBigDecimal("portal_sgst");
                    BigDecimal cess = rs.getBigDecimal("portal_cess");

                    if (red.signum() > 0 && portalItc.signum() > 0) {
                        reductionTotal[0] = reductionTotal[0].add(red);
                        BigDecimal ratioKeep = portalItc.subtract(red).divide(portalItc, 8, RoundingMode.HALF_UP);
                        BigDecimal netI = igst.multiply(ratioKeep).setScale(scale, RoundingMode.HALF_UP);
                        BigDecimal netC = cgst.multiply(ratioKeep).setScale(scale, RoundingMode.HALF_UP);
                        BigDecimal netS = sgst.multiply(ratioKeep).setScale(scale, RoundingMode.HALF_UP);
                        BigDecimal netCs = portalItc.subtract(red).subtract(netI).subtract(netC).subtract(netS);
                        if (netCs.signum() < 0) {
                            netS = netS.add(netCs);
                            netCs = BigDecimal.ZERO.setScale(scale, RoundingMode.UNNECESSARY);
                        }
                        imsNetAccepted.add(tx, netI, netC, netS, netCs);
                        imsReductionBucket.add(
                            BigDecimal.ZERO,
                            igst.subtract(netI),
                            cgst.subtract(netC),
                            sgst.subtract(netS),
                            cess.subtract(netCs)
                        );
                    } else {
                        imsNetAccepted.add(tx, igst, cgst, sgst, cess);
                    }
                }
            },
            imsParams.toArray()
        );

        BucketAcc allOther = new BucketAcc();
        allOther.add(
            unmatchedBooksItc.taxable.add(imsNetAccepted.taxable),
            unmatchedBooksItc.igst.add(imsNetAccepted.igst),
            unmatchedBooksItc.cgst.add(imsNetAccepted.cgst),
            unmatchedBooksItc.sgst.add(imsNetAccepted.sgst),
            unmatchedBooksItc.cess.add(imsNetAccepted.cess)
        );

        BucketAcc reversed = new BucketAcc();
        reversed.add(
            purchaseReturnsReversed.taxable,
            purchaseReturnsReversed.igst.add(imsReductionBucket.igst),
            purchaseReturnsReversed.cgst.add(imsReductionBucket.cgst),
            purchaseReturnsReversed.sgst.add(imsReductionBucket.sgst),
            purchaseReturnsReversed.cess.add(imsReductionBucket.cess)
        );

        BucketAcc netEligible = new BucketAcc();
        netEligible.add(
            allOther.taxable.add(rcmBucket.taxable).subtract(purchaseReturnsReversed.taxable).max(BigDecimal.ZERO),
            allOther.igst.add(rcmBucket.igst).subtract(purchaseReturnsReversed.igst).max(BigDecimal.ZERO),
            allOther.cgst.add(rcmBucket.cgst).subtract(purchaseReturnsReversed.cgst).max(BigDecimal.ZERO),
            allOther.sgst.add(rcmBucket.sgst).subtract(purchaseReturnsReversed.sgst).max(BigDecimal.ZERO),
            allOther.cess.add(rcmBucket.cess).subtract(purchaseReturnsReversed.cess).max(BigDecimal.ZERO)
        );

        return new ItcSynthesisResult(
            allOther,
            netEligible,
            reversed,
            acceptedCount[0],
            pendingDeferred[0],
            reductionTotal[0]
        );
    }

    private Map<String, BucketAcc> loadInwardItcByCategory(
        UUID companyId,
        LocalDate fromDate,
        LocalDate toDate,
        UUID gstRegistrationId
    ) {
        Map<String, BucketAcc> map = new LinkedHashMap<>();
        map.put("ELIGIBLE_INPUTS", new BucketAcc());
        map.put("ELIGIBLE_CAPITAL_GOODS", new BucketAcc());
        map.put("ELIGIBLE_INPUT_SERVICES", new BucketAcc());

        List<Object> params = new ArrayList<>();
        params.add(companyId);
        params.add(fromDate);
        params.add(toDate);
        StringBuilder regClause = new StringBuilder();
        if (gstRegistrationId != null) {
            regClause.append(" AND j.company_gstin_id = ?");
            params.add(gstRegistrationId);
        }

        String sql =
            """
            SELECT ta.itc_eligibility,
                   COALESCE(SUM(ta.assessable_value), 0::numeric) AS tx,
                   COALESCE(SUM(ta.igst_amount), 0::numeric) AS igst,
                   COALESCE(SUM(ta.cgst_amount), 0::numeric) AS cgst,
                   COALESCE(SUM(ta.sgst_utgst_amount), 0::numeric) AS sgst,
                   COALESCE(SUM(ta.cess_amount), 0::numeric) AS cess
              FROM mc_tax_allocation ta
              JOIN mc_journal j
                ON j.company_id = ta.company_id AND j.id = ta.journal_id
              JOIN mc_voucher_type vt
                ON vt.company_id = j.company_id AND vt.id = j.voucher_type_id
             WHERE ta.company_id = ?
               AND j.status = 'POSTED'
               AND j.posting_nature = 'NORMAL'
               AND j.is_post_dated = false
               AND j.voucher_date BETWEEN ? AND ?
               AND vt.base_category = 'PURCHASE'
               AND ta.is_rcm = false
               AND ta.is_uncertain_transaction = false
               AND ta.itc_eligibility IN ('ELIGIBLE_INPUTS', 'ELIGIBLE_CAPITAL_GOODS', 'ELIGIBLE_INPUT_SERVICES')
            """ + regClause + " GROUP BY ta.itc_eligibility";

        businessJdbcTemplate.query(
            sql,
            rs -> {
                String cat = rs.getString("itc_eligibility");
                BucketAcc acc = map.get(cat);
                if (acc != null) {
                    acc.add(
                        rs.getBigDecimal("tx"),
                        rs.getBigDecimal("igst"),
                        rs.getBigDecimal("cgst"),
                        rs.getBigDecimal("sgst"),
                        rs.getBigDecimal("cess")
                    );
                }
            },
            params.toArray()
        );
        return map;
    }

    /**
     * Loads Table 8A GSTR-2B / IMS ITC strictly filtered by {@code gstRegistrationId}, FY period,
     * non-{@code REJECT}, and {@code exclude_from_gstr3b = false}, splitting IGST/CGST/SGST/Cess
     * accurately into separate heads.
     */
    BucketAcc loadPortal2bItcBucket(
        UUID companyId,
        DateWindow fyWindow,
        UUID gstRegistrationId
    ) {
        BucketAcc acc = new BucketAcc();

        // Prefer dedicated mc_gstr2b_entry records if present for this FY + GST registration
        List<Object> params2b = new ArrayList<>();
        params2b.add(companyId);
        StringBuilder where2b = new StringBuilder("company_id = ? AND itc_availability IN ('Y', 'AVAILABLE')");
        if (gstRegistrationId != null) {
            where2b.append(" AND gst_registration_id = ?");
            params2b.add(gstRegistrationId);
        }
        if (!fyWindow.coveredFilingPeriods().isEmpty()) {
            where2b.append(" AND return_period IN (");
            int idx = 0;
            for (String p : fyWindow.coveredFilingPeriods()) {
                if (idx++ > 0) {
                    where2b.append(", ");
                }
                where2b.append("?");
                params2b.add(p);
            }
            where2b.append(")");
        }
        final int[] count2b = {0};
        businessJdbcTemplate.query(
            "SELECT COUNT(*) AS cnt, "
                + "COALESCE(SUM(taxable_value), 0::numeric) AS tx, "
                + "COALESCE(SUM(igst_amount), 0::numeric) AS igst, "
                + "COALESCE(SUM(cgst_amount), 0::numeric) AS cgst, "
                + "COALESCE(SUM(sgst_amount), 0::numeric) AS sgst, "
                + "COALESCE(SUM(cess_amount), 0::numeric) AS cess "
                + "FROM mc_gstr2b_entry WHERE " + where2b,
            rs -> {
                count2b[0] = rs.getInt("cnt");
                if (count2b[0] > 0) {
                    acc.add(
                        rs.getBigDecimal("tx"),
                        rs.getBigDecimal("igst"),
                        rs.getBigDecimal("cgst"),
                        rs.getBigDecimal("sgst"),
                        rs.getBigDecimal("cess")
                    );
                }
            },
            params2b.toArray()
        );
        if (count2b[0] > 0) {
            return acc;
        }

        // Fallback to non-rejected IMS portal records scoped strictly to gstRegistrationId & FY
        List<Object> imsParams = new ArrayList<>();
        imsParams.add(companyId);
        imsParams.add(fyWindow.fromDate());
        imsParams.add(fyWindow.toDate());
        StringBuilder imsWhere = new StringBuilder(
            "company_id = ? AND invoice_date BETWEEN ? AND ? "
                + "AND ims_action <> 'REJECT' AND exclude_from_gstr3b = false"
        );
        if (gstRegistrationId != null) {
            imsWhere.append(" AND gst_registration_id = ?");
            imsParams.add(gstRegistrationId);
        }
        businessJdbcTemplate.query(
            """
            SELECT COALESCE(SUM(portal_taxable_value), 0::numeric) AS tx,
                   COALESCE(SUM(portal_igst), 0::numeric) AS igst,
                   COALESCE(SUM(portal_cgst), 0::numeric) AS cgst,
                   COALESCE(SUM(portal_sgst), 0::numeric) AS sgst,
                   COALESCE(SUM(portal_cess), 0::numeric) AS cess
              FROM mc_ims_inward_invoice
             WHERE
            """ + imsWhere,
            rs -> {
                acc.add(
                    rs.getBigDecimal("tx"),
                    rs.getBigDecimal("igst"),
                    rs.getBigDecimal("cgst"),
                    rs.getBigDecimal("sgst"),
                    rs.getBigDecimal("cess")
                );
            },
            imsParams.toArray()
        );
        return acc;
    }

    private List<BookPurchaseCandidate> loadBookPurchaseCandidatesForGstr2b(
        UUID companyId,
        UUID gstRegistrationId,
        String returnPeriod
    ) {
        DateWindow window = resolveDateWindow(companyId, null, null, returnPeriod);
        List<Object> params = new ArrayList<>();
        params.add(companyId);
        params.add(window.fromDate());
        params.add(window.toDate());
        StringBuilder regClause = new StringBuilder();
        if (gstRegistrationId != null) {
            regClause.append(" AND j.company_gstin_id = ?");
            params.add(gstRegistrationId);
        }

        String sql =
            """
            SELECT j.id,
                   COALESCE(j.voucher_number, '') AS voucher_number,
                   COALESCE(j.supplier_invoice_no, '') AS supplier_invoice_no,
                   j.voucher_date,
                   vt.base_category,
                   COALESCE(j.party_gstin, '') AS party_gstin,
                   COALESCE(pl.name, COALESCE(j.party_mailing_name, 'Supplier')) AS party_name,
                   COALESCE(j.place_of_supply_state, '33') AS pos_state,
                   j.is_reverse_charge,
                   COALESCE(SUM(ta.assessable_value), 0::numeric) AS book_taxable,
                   COALESCE(SUM(ta.igst_amount), 0::numeric) AS book_igst,
                   COALESCE(SUM(ta.cgst_amount), 0::numeric) AS book_cgst,
                   COALESCE(SUM(ta.sgst_utgst_amount), 0::numeric) AS book_sgst,
                   COALESCE(SUM(ta.cess_amount), 0::numeric) AS book_cess
              FROM mc_journal j
              JOIN mc_voucher_type vt
                ON vt.company_id = j.company_id AND vt.id = j.voucher_type_id
              JOIN mc_tax_allocation ta
                ON ta.company_id = j.company_id AND ta.journal_id = j.id
              LEFT JOIN mc_ledger pl
                ON pl.company_id = j.company_id AND pl.id = j.party_ledger_id
             WHERE j.company_id = ?
               AND j.status = 'POSTED'
               AND j.posting_nature = 'NORMAL'
               AND j.is_post_dated = false
               AND j.voucher_date BETWEEN ? AND ?
               AND vt.base_category IN ('PURCHASE', 'DEBIT_NOTE', 'JOURNAL')
               AND ta.is_uncertain_transaction = false
            """ + regClause + """
             GROUP BY j.id, j.voucher_number, j.supplier_invoice_no, j.voucher_date,
                      vt.base_category, j.party_gstin, pl.name, j.party_mailing_name,
                      j.place_of_supply_state, j.is_reverse_charge
             ORDER BY j.voucher_date ASC, j.voucher_number ASC
            """;

        return businessJdbcTemplate.query(
            sql,
            (rs, rowNum) -> new BookPurchaseCandidate(
                rs.getObject("id", UUID.class),
                rs.getString("voucher_number"),
                rs.getString("supplier_invoice_no"),
                rs.getObject("voucher_date", LocalDate.class),
                rs.getString("base_category"),
                rs.getString("party_gstin"),
                rs.getString("party_name"),
                rs.getString("pos_state"),
                rs.getBoolean("is_reverse_charge"),
                rs.getBigDecimal("book_taxable"),
                rs.getBigDecimal("book_igst"),
                rs.getBigDecimal("book_cgst"),
                rs.getBigDecimal("book_sgst"),
                rs.getBigDecimal("book_cess")
            ),
            params.toArray()
        );
    }

    private BookPurchaseCandidate loadSingleBookPurchaseCandidate(UUID companyId, UUID voucherId) {
        List<BookPurchaseCandidate> rows = businessJdbcTemplate.query(
            """
            SELECT j.id,
                   COALESCE(j.voucher_number, '') AS voucher_number,
                   COALESCE(j.supplier_invoice_no, '') AS supplier_invoice_no,
                   j.voucher_date,
                   vt.base_category,
                   COALESCE(j.party_gstin, '') AS party_gstin,
                   COALESCE(pl.name, COALESCE(j.party_mailing_name, 'Supplier')) AS party_name,
                   COALESCE(j.place_of_supply_state, '33') AS pos_state,
                   j.is_reverse_charge,
                   COALESCE(SUM(ta.assessable_value), 0::numeric) AS book_taxable,
                   COALESCE(SUM(ta.igst_amount), 0::numeric) AS book_igst,
                   COALESCE(SUM(ta.cgst_amount), 0::numeric) AS book_cgst,
                   COALESCE(SUM(ta.sgst_utgst_amount), 0::numeric) AS book_sgst,
                   COALESCE(SUM(ta.cess_amount), 0::numeric) AS book_cess
              FROM mc_journal j
              JOIN mc_voucher_type vt
                ON vt.company_id = j.company_id AND vt.id = j.voucher_type_id
              LEFT JOIN mc_tax_allocation ta
                ON ta.company_id = j.company_id AND ta.journal_id = j.id
              LEFT JOIN mc_ledger pl
                ON pl.company_id = j.company_id AND pl.id = j.party_ledger_id
             WHERE j.company_id = ? AND j.id = ? AND j.status = 'POSTED'
             GROUP BY j.id, j.voucher_number, j.supplier_invoice_no, j.voucher_date,
                      vt.base_category, j.party_gstin, pl.name, j.party_mailing_name,
                      j.place_of_supply_state, j.is_reverse_charge
            """,
            (rs, rowNum) -> new BookPurchaseCandidate(
                rs.getObject("id", UUID.class),
                rs.getString("voucher_number"),
                rs.getString("supplier_invoice_no"),
                rs.getObject("voucher_date", LocalDate.class),
                rs.getString("base_category"),
                rs.getString("party_gstin"),
                rs.getString("party_name"),
                rs.getString("pos_state"),
                rs.getBoolean("is_reverse_charge"),
                rs.getBigDecimal("book_taxable"),
                rs.getBigDecimal("book_igst"),
                rs.getBigDecimal("book_cgst"),
                rs.getBigDecimal("book_sgst"),
                rs.getBigDecimal("book_cess")
            ),
            companyId,
            voucherId
        );
        return rows.isEmpty() ? null : rows.getFirst();
    }

    private static Gstr2bMatchOutcome matchAgainstBookCandidates(
        String supplierGstin,
        String portalInvNo,
        BigDecimal pTaxable,
        BigDecimal pIgst,
        BigDecimal pCgst,
        BigDecimal pSgst,
        BigDecimal pCess,
        BigDecimal tolerance,
        List<BookPurchaseCandidate> books
    ) {
        String normPortal = normalizeDocNumber(portalInvNo);
        for (BookPurchaseCandidate b : books) {
            if (!supplierGstin.equalsIgnoreCase(b.supplierGstin())) {
                continue;
            }
            String normSupp = normalizeDocNumber(b.supplierInvoiceNo());
            String normVch = normalizeDocNumber(b.voucherNumber());
            if (normPortal.equals(normSupp) || normPortal.equals(normVch)) {
                Gstr2bMatchOutcome eval = evaluateGstr2bMatch(
                    pTaxable, pIgst, pCgst, pSgst, pCess,
                    b.taxable(), b.igst(), b.cgst(), b.sgst(), b.cess(),
                    tolerance
                );
                return new Gstr2bMatchOutcome(eval.status(), b.journalId(), eval.mismatchReason());
            }
        }
        return new Gstr2bMatchOutcome(
            "AVAILABLE_ONLY_IN_2B",
            null,
            "Invoice present in GSTR-2B but not found in purchase books"
        );
    }

    private BookMatchResult matchBookPurchase(
        UUID companyId,
        String supplierGstin,
        String portalInvNo,
        BigDecimal portalTaxable,
        BigDecimal portalTax
    ) {
        String normPortalNo = normalizeDocNumber(portalInvNo);
        List<Map<String, Object>> candidates = businessJdbcTemplate.queryForList(
            """
            SELECT j.id,
                   COALESCE(j.supplier_invoice_no, '') AS supp_no,
                   COALESCE(j.voucher_number, '') AS vch_no,
                   COALESCE((
                       SELECT SUM(ta.assessable_value)
                         FROM mc_tax_allocation ta
                        WHERE ta.company_id = j.company_id AND ta.journal_id = j.id
                   ), 0::numeric) AS book_taxable,
                   COALESCE((
                       SELECT SUM(ta.igst_amount + ta.cgst_amount + ta.sgst_utgst_amount + ta.cess_amount)
                         FROM mc_tax_allocation ta
                        WHERE ta.company_id = j.company_id AND ta.journal_id = j.id
                   ), 0::numeric) AS book_tax
              FROM mc_journal j
              JOIN mc_voucher_type vt
                ON vt.company_id = j.company_id AND vt.id = j.voucher_type_id
             WHERE j.company_id = ?
               AND j.status = 'POSTED'
               AND j.posting_nature = 'NORMAL'
               AND j.is_post_dated = false
               AND vt.base_category IN ('PURCHASE', 'DEBIT_NOTE', 'JOURNAL')
               AND upper(COALESCE(j.party_gstin, '')) = ?
            """,
            companyId,
            supplierGstin.toUpperCase(Locale.ROOT)
        );

        for (Map<String, Object> row : candidates) {
            String suppNo = normalizeDocNumber((String) row.get("supp_no"));
            String vchNo = normalizeDocNumber((String) row.get("vch_no"));
            if (normPortalNo.equals(suppNo) || normPortalNo.equals(vchNo)) {
                UUID jId = (UUID) row.get("id");
                BigDecimal bTaxable = (BigDecimal) row.get("book_taxable");
                BigDecimal bTax = (BigDecimal) row.get("book_tax");
                boolean exact = bTaxable.subtract(portalTaxable).abs().compareTo(ONE_PAISA) <= 0
                    && bTax.subtract(portalTax).abs().compareTo(ONE_PAISA) <= 0;
                return new BookMatchResult(jId, exact ? "EXACT_MATCH" : "PARTIAL_MISMATCH");
            }
        }
        return new BookMatchResult(null, "MISSING_IN_BOOKS");
    }

    private List<StatutoryDtos.ImsInvoiceDto> loadImsDtosByIds(UUID companyId, List<UUID> ids, int scale) {
        if (ids.isEmpty()) {
            return List.of();
        }
        List<Object> params = new ArrayList<>();
        params.add(companyId);
        StringBuilder inSql = new StringBuilder();
        for (UUID id : ids) {
            if (!inSql.isEmpty()) {
                inSql.append(", ");
            }
            inSql.append("?");
            params.add(id);
        }
        String sql = imsSelectSql("ims.company_id = ? AND ims.id IN (" + inSql + ")")
            + " ORDER BY ims.invoice_date ASC, ims.invoice_number ASC";
        return businessJdbcTemplate.query(
            sql,
            (rs, rowNum) -> mapImsDto(rs, scale),
            params.toArray()
        );
    }

    private static String imsSelectSql(String whereClause) {
        return """
            SELECT ims.id, ims.gst_registration_id, ims.supplier_gstin,
                   COALESCE(ims.supplier_legal_name, ims.supplier_gstin) AS supplier_name,
                   ims.doc_type, ims.ims_section, ims.invoice_number, ims.invoice_date,
                   ims.place_of_supply_state, ims.is_rcm, ims.portal_return_period,
                   ims.effective_filing_period, ims.effective_gstr2b_period,
                   ims.effective_gstr3b_period, ims.exclude_from_gstr3b,
                   ims.amendment_original_invoice_no, ims.amendment_original_invoice_date,
                   ims.portal_taxable_value, ims.portal_igst, ims.portal_cgst,
                   ims.portal_sgst, ims.portal_cess, ims.portal_itc_amount,
                   ims.itc_reduction_amount, ims.ims_action, ims.remarks,
                   ims.match_status, ims.matched_journal_id, ims.version_no,
                   j.total_debit AS books_invoice_value,
                   (
                       SELECT SUM(ta.igst_amount + ta.cgst_amount + ta.sgst_utgst_amount + ta.cess_amount)
                         FROM mc_tax_allocation ta
                        WHERE ta.company_id = ims.company_id
                          AND ta.journal_id = ims.matched_journal_id
                   ) AS books_tax_amount
              FROM mc_ims_inward_invoice ims
              LEFT JOIN mc_journal j
                ON j.company_id = ims.company_id AND j.id = ims.matched_journal_id
            """ + " WHERE " + whereClause;
    }

    private static StatutoryDtos.ImsInvoiceDto mapImsDto(ResultSet rs, int scale) throws SQLException {
        BigDecimal taxable = rs.getBigDecimal("portal_taxable_value").setScale(scale, RoundingMode.HALF_UP);
        BigDecimal igst = rs.getBigDecimal("portal_igst").setScale(scale, RoundingMode.HALF_UP);
        BigDecimal cgst = rs.getBigDecimal("portal_cgst").setScale(scale, RoundingMode.HALF_UP);
        BigDecimal sgst = rs.getBigDecimal("portal_sgst").setScale(scale, RoundingMode.HALF_UP);
        BigDecimal cess = rs.getBigDecimal("portal_cess").setScale(scale, RoundingMode.HALF_UP);
        BigDecimal portalItc = rs.getBigDecimal("portal_itc_amount").setScale(scale, RoundingMode.HALF_UP);
        BigDecimal invVal = taxable.add(igst).add(cgst).add(sgst).add(cess);
        BigDecimal red = rs.getBigDecimal("itc_reduction_amount").setScale(scale, RoundingMode.HALF_UP);
        BigDecimal bVal = rs.getBigDecimal("books_invoice_value");
        BigDecimal bTax = rs.getBigDecimal("books_tax_amount");
        String action = rs.getString("ims_action");
        String effFp = rs.getString("effective_filing_period");

        return new StatutoryDtos.ImsInvoiceDto(
            rs.getObject("id", UUID.class),
            rs.getObject("gst_registration_id", UUID.class),
            rs.getString("supplier_gstin"),
            rs.getString("supplier_name"),
            rs.getString("doc_type"),
            rs.getString("invoice_number"),
            rs.getObject("invoice_date", LocalDate.class),
            rs.getString("place_of_supply_state"),
            rs.getBoolean("is_rcm"),
            rs.getString("portal_return_period"),
            effFp,
            ExactMoneyValidator.formatExactScale(invVal, scale),
            ExactMoneyValidator.formatExactScale(taxable, scale),
            ExactMoneyValidator.formatExactScale(igst, scale),
            ExactMoneyValidator.formatExactScale(cgst, scale),
            ExactMoneyValidator.formatExactScale(sgst, scale),
            ExactMoneyValidator.formatExactScale(cess, scale),
            ExactMoneyValidator.formatExactScale(portalItc, scale),
            ExactMoneyValidator.formatExactScale(red, scale),
            action,
            action,
            rs.getString("remarks"),
            rs.getString("match_status"),
            rs.getObject("matched_journal_id", UUID.class),
            bVal == null ? null : ExactMoneyValidator.formatExactScale(bVal.setScale(scale, RoundingMode.HALF_UP), scale),
            bTax == null ? null : ExactMoneyValidator.formatExactScale(bTax.setScale(scale, RoundingMode.HALF_UP), scale),
            rs.getLong("version_no"),
            firstNonBlank(rs.getString("ims_section"), "B2B"),
            rs.getBoolean("exclude_from_gstr3b"),
            firstNonBlank(rs.getString("effective_gstr2b_period"), effFp),
            firstNonBlank(rs.getString("effective_gstr3b_period"), effFp),
            rs.getString("amendment_original_invoice_no"),
            rs.getObject("amendment_original_invoice_date", LocalDate.class)
        );
    }

    private List<StatutoryDtos.Gstr1HsnSummaryRowDto> loadInwardHsnSummary(
        UUID companyId,
        LocalDate fromDate,
        LocalDate toDate,
        UUID gstRegistrationId,
        int scale
    ) {
        List<Object> params = new ArrayList<>();
        params.add(companyId);
        params.add(fromDate);
        params.add(toDate);
        StringBuilder regClause = new StringBuilder();
        if (gstRegistrationId != null) {
            regClause.append(" AND j.company_gstin_id = ?");
            params.add(gstRegistrationId);
        }

        Map<HsnKey, HsnAcc> map = new LinkedHashMap<>();
        businessJdbcTemplate.query(
            """
            SELECT COALESCE(ta.hsn_sac_code, '0000') AS hsn,
                   COALESCE(ta.gst_uqc_code, 'NOS') AS uqc,
                   (ta.cgst_rate_pct + ta.sgst_utgst_rate_pct + ta.igst_rate_pct) AS rate_pct,
                   ta.billed_qty, ta.assessable_value,
                   ta.igst_amount, ta.cgst_amount, ta.sgst_utgst_amount, ta.cess_amount
              FROM mc_tax_allocation ta
              JOIN mc_journal j
                ON j.company_id = ta.company_id AND j.id = ta.journal_id
              JOIN mc_voucher_type vt
                ON vt.company_id = j.company_id AND vt.id = j.voucher_type_id
             WHERE ta.company_id = ?
               AND j.status = 'POSTED'
               AND j.posting_nature = 'NORMAL'
               AND j.is_post_dated = false
               AND j.voucher_date BETWEEN ? AND ?
               AND vt.base_category = 'PURCHASE'
               AND ta.is_uncertain_transaction = false
            """ + regClause,
            rs -> {
                String hsn = rs.getString("hsn");
                String uqc = hsn.startsWith("99") ? "NA" : rs.getString("uqc");
                BigDecimal qty = hsn.startsWith("99") ? BigDecimal.ZERO : rs.getBigDecimal("billed_qty");
                HsnKey k = new HsnKey(hsn, uqc, rs.getBigDecimal("rate_pct").stripTrailingZeros());
                map.computeIfAbsent(k, x -> new HsnAcc()).add(
                    qty,
                    rs.getBigDecimal("assessable_value"),
                    rs.getBigDecimal("igst_amount"),
                    rs.getBigDecimal("cgst_amount"),
                    rs.getBigDecimal("sgst_utgst_amount"),
                    rs.getBigDecimal("cess_amount")
                );
            },
            params.toArray()
        );
        return toHsnDtoList(map, scale);
    }

    @SuppressWarnings("unchecked")
    private static List<ParsedGstr2bRow> extractGstr2bRows(StatutoryDtos.Gstr2bImportRequest request) {
        List<ParsedGstr2bRow> out = new ArrayList<>();
        if (request.entries() != null) {
            for (Map<String, Object> raw : request.entries()) {
                out.add(parseFlatGstr2bRow(raw, "B2B", null, null));
            }
        }
        Map<String, Object> docdata = null;
        if (request.docdata() != null) {
            docdata = request.docdata();
        } else if (request.data() != null && request.data().get("docdata") instanceof Map<?, ?> m) {
            docdata = (Map<String, Object>) m;
        }
        if (docdata != null) {
            for (String section : List.of("b2b", "b2ba", "cdnr", "cdnra", "isd", "isda", "impg", "impgsez")) {
                Object secObj = docdata.get(section);
                if (!(secObj instanceof List<?> list)) {
                    continue;
                }
                String docType = section.toUpperCase(Locale.ROOT);
                for (Object itemObj : list) {
                    if (!(itemObj instanceof Map<?, ?> supplierMapRaw)) {
                        continue;
                    }
                    Map<String, Object> supplierMap = (Map<String, Object>) supplierMapRaw;
                    String ctin = asStr(supplierMap, "ctin", "supplierGstin");
                    String trdnm = firstNonBlank(asStr(supplierMap, "trdnm", "supplierName"), ctin);
                    Object nestedDocs = supplierMap.get("inv");
                    if (nestedDocs == null) {
                        nestedDocs = supplierMap.get("nt");
                    }
                    if (nestedDocs instanceof List<?> docsList) {
                        for (Object docObj : docsList) {
                            if (docObj instanceof Map<?, ?> docMapRaw) {
                                out.add(parseFlatGstr2bRow((Map<String, Object>) docMapRaw, docType, ctin, trdnm));
                            }
                        }
                    } else if (ctin != null) {
                        out.add(parseFlatGstr2bRow(supplierMap, docType, ctin, trdnm));
                    }
                }
            }
        }
        return out;
    }

    @SuppressWarnings("unchecked")
    private static ParsedGstr2bRow parseFlatGstr2bRow(
        Map<String, Object> raw,
        String defaultDocType,
        String fallbackCtin,
        String fallbackName
    ) {
        String supplierGstin = firstNonBlank(asStr(raw, "supplierGstin", "ctin", "stin"), fallbackCtin);
        String supplierName = firstNonBlank(asStr(raw, "supplierName", "trdnm"), fallbackName, supplierGstin);
        String rawDocType = firstNonBlank(asStr(raw, "docType", "doctyp"), defaultDocType).toUpperCase(Locale.ROOT);
        String docType = VALID_GSTR2B_DOC_TYPES.contains(rawDocType) ? rawDocType : "B2B";
        String invNo = firstNonBlank(asStr(raw, "invoiceNumber", "inum", "ntnum", "nt_num", "boe_num"), "INV-0");
        LocalDate invDate = parseIsoDate(asStr(raw, "invoiceDate", "dt", "idt", "nt_dt"), LocalDate.now());
        String pos = firstNonBlank(asStr(raw, "placeOfSupply", "pos"), supplierGstin != null && supplierGstin.length() >= 2 ? supplierGstin.substring(0, 2) : "33");
        boolean rcm = "Y".equalsIgnoreCase(asStr(raw, "rev", "rchrg"))
            || Boolean.parseBoolean(String.valueOf(raw.getOrDefault("reverseCharge", "false")));
        String itcAvl = normalizeGstr2bItcAvailability(asStr(raw, "itcavl", "itcAvailability"));

        BigDecimal tx = parseBigDecimalOpt(asStr(raw, "taxableValue", "txval"));
        BigDecimal igst = parseBigDecimalOpt(asStr(raw, "igstAmount", "igst", "iamt"));
        BigDecimal cgst = parseBigDecimalOpt(asStr(raw, "cgstAmount", "cgst", "camt"));
        BigDecimal sgst = parseBigDecimalOpt(asStr(raw, "sgstAmount", "sgst", "samt"));
        BigDecimal cess = parseBigDecimalOpt(asStr(raw, "cessAmount", "cess", "csamt"));

        if (tx.signum() == 0 && raw.get("items") instanceof List<?> itemsList) {
            for (Object it : itemsList) {
                if (it instanceof Map<?, ?> itMapRaw) {
                    Map<String, Object> im = (Map<String, Object>) itMapRaw;
                    tx = tx.add(parseBigDecimalOpt(asStr(im, "txval", "taxableValue")));
                    igst = igst.add(parseBigDecimalOpt(asStr(im, "igst", "iamt")));
                    cgst = cgst.add(parseBigDecimalOpt(asStr(im, "cgst", "camt")));
                    sgst = sgst.add(parseBigDecimalOpt(asStr(im, "sgst", "samt")));
                    cess = cess.add(parseBigDecimalOpt(asStr(im, "cess", "csamt")));
                }
            }
        }
        return new ParsedGstr2bRow(
            supplierGstin, supplierName, docType, invNo, invDate, pos, rcm, tx, igst, cgst, sgst, cess, itcAvl
        );
    }

    /**
     * Normalizes GSTR-2B portal / DDL {@code itc_availability} values:
     * {@code "N"}, {@code "NO"}, {@code "NOT_AVAILABLE"}, and {@code "INELIGIBLE"} map to {@code "N"};
     * {@code "Y"}, {@code "YES"}, {@code "AVAILABLE"}, and omitted values map to {@code "Y"}.
     */
    public static String normalizeGstr2bItcAvailability(String raw) {
        if (raw == null || raw.isBlank()) {
            return "Y";
        }
        String norm = raw.trim().toUpperCase(Locale.ROOT);
        if ("N".equals(norm) || "NO".equals(norm) || "NOT_AVAILABLE".equals(norm) || "INELIGIBLE".equals(norm)) {
            return "N";
        }
        if ("Y".equals(norm) || "YES".equals(norm) || "AVAILABLE".equals(norm)) {
            return "Y";
        }
        return "Y";
    }

    private static String extractGstr2bRecipientGstin(StatutoryDtos.Gstr2bImportRequest req) {
        if (notBlank(req.gstin())) {
            return req.gstin().trim().toUpperCase(Locale.ROOT);
        }
        if (req.data() != null) {
            String g = asStr(req.data(), "gstin", "rcptGstin");
            if (notBlank(g)) {
                return g.toUpperCase(Locale.ROOT);
            }
        }
        return null;
    }

    private static String extractGstr2bReturnPeriod(StatutoryDtos.Gstr2bImportRequest req) {
        if (req.data() != null) {
            return asStr(req.data(), "rtnprd", "fp", "returnPeriod");
        }
        return null;
    }

    @SuppressWarnings("unchecked")
    private static List<Map<String, Object>> extractImsRawInvoices(StatutoryDtos.ImsImportRequest req) {
        if (req == null) {
            return List.of();
        }
        List<Map<String, Object>> result = new ArrayList<>();
        if (req.invoices() != null) {
            result.addAll(req.invoices());
        }
        Map<String, Object> container = req.invdata() != null
            ? req.invdata()
            : (req.docdata() != null
                ? req.docdata()
                : (req.data() != null && req.data().get("invdata") instanceof Map<?, ?> m
                    ? (Map<String, Object>) m
                    : (req.data() != null && req.data().get("docdata") instanceof Map<?, ?> m2
                        ? (Map<String, Object>) m2
                        : req.data())));
        if (container != null) {
            for (String sec : List.of("b2b", "b2ba", "b2bcn", "b2bdn", "cdnr", "cdnra", "b2bdna",
                "impg", "impga", "impgsez", "impgseza")) {
                Object obj = container.get(sec);
                if (obj instanceof List<?> list) {
                    for (Object el : list) {
                        if (el instanceof Map<?, ?> rawMap) {
                            Map<String, Object> copy = new LinkedHashMap<>((Map<String, Object>) rawMap);
                            copy.putIfAbsent("_section", sec.toUpperCase(Locale.ROOT));
                            result.add(copy);
                        }
                    }
                }
            }
        }
        return result;
    }

    private static List<StatutoryDtos.Gstr1HsnSummaryRowDto> toHsnDtoList(Map<HsnKey, HsnAcc> map, int scale) {
        List<StatutoryDtos.Gstr1HsnSummaryRowDto> list = new ArrayList<>(map.size());
        List<Map.Entry<HsnKey, HsnAcc>> sorted = new ArrayList<>(map.entrySet());
        sorted.sort(Comparator.comparing(e -> e.getKey().hsn()));
        for (Map.Entry<HsnKey, HsnAcc> e : sorted) {
            HsnKey k = e.getKey();
            HsnAcc a = e.getValue();
            BigDecimal totalVal = a.taxable.add(a.igst).add(a.cgst).add(a.sgst).add(a.cess);
            String qtyStr = ExactMoneyValidator.formatPlainDecimal(a.qty.stripTrailingZeros());
            list.add(
                new StatutoryDtos.Gstr1HsnSummaryRowDto(
                    k.hsn(),
                    "HSN " + k.hsn(),
                    k.uqc(),
                    k.uqc(),
                    qtyStr,
                    qtyStr,
                    ExactMoneyValidator.formatExactScale(totalVal.setScale(scale, RoundingMode.HALF_UP), scale),
                    StatRulePackAndGstMasterService.formatRate2(k.ratePct()),
                    ExactMoneyValidator.formatExactScale(a.taxable.setScale(scale, RoundingMode.HALF_UP), scale),
                    ExactMoneyValidator.formatExactScale(a.igst.setScale(scale, RoundingMode.HALF_UP), scale),
                    ExactMoneyValidator.formatExactScale(a.cgst.setScale(scale, RoundingMode.HALF_UP), scale),
                    ExactMoneyValidator.formatExactScale(a.sgst.setScale(scale, RoundingMode.HALF_UP), scale),
                    ExactMoneyValidator.formatExactScale(a.cess.setScale(scale, RoundingMode.HALF_UP), scale)
                )
            );
        }
        return List.copyOf(list);
    }

    private static StatutoryDtos.Gstr3bTaxBucketDto toBucketDto(BucketAcc b, int scale) {
        return new StatutoryDtos.Gstr3bTaxBucketDto(
            ExactMoneyValidator.formatExactScale(b.taxable.setScale(scale, RoundingMode.HALF_UP), scale),
            ExactMoneyValidator.formatExactScale(b.igst.setScale(scale, RoundingMode.HALF_UP), scale),
            ExactMoneyValidator.formatExactScale(b.cgst.setScale(scale, RoundingMode.HALF_UP), scale),
            ExactMoneyValidator.formatExactScale(b.sgst.setScale(scale, RoundingMode.HALF_UP), scale),
            ExactMoneyValidator.formatExactScale(b.cess.setScale(scale, RoundingMode.HALF_UP), scale),
            ExactMoneyValidator.formatExactScale(b.totalTax().setScale(scale, RoundingMode.HALF_UP), scale)
        );
    }

    private static StatutoryDtos.Gstr3bTable61TaxPaymentRowDto buildTable61Row(
        String taxHead,
        boolean rcm,
        BigDecimal payable,
        BigDecimal byIgst,
        BigDecimal byCgst,
        BigDecimal bySgst,
        BigDecimal byCess,
        BigDecimal cash,
        int scale
    ) {
        String zeroStr = ExactMoneyValidator.formatExactScale(BigDecimal.ZERO, scale);
        return new StatutoryDtos.Gstr3bTable61TaxPaymentRowDto(
            taxHead,
            rcm ? "REVERSE_CHARGE" : "REGULAR",
            ExactMoneyValidator.formatExactScale(payable.setScale(scale, RoundingMode.HALF_UP), scale),
            ExactMoneyValidator.formatExactScale(byIgst.setScale(scale, RoundingMode.HALF_UP), scale),
            ExactMoneyValidator.formatExactScale(byCgst.setScale(scale, RoundingMode.HALF_UP), scale),
            ExactMoneyValidator.formatExactScale(bySgst.setScale(scale, RoundingMode.HALF_UP), scale),
            ExactMoneyValidator.formatExactScale(byCess.setScale(scale, RoundingMode.HALF_UP), scale),
            ExactMoneyValidator.formatExactScale(cash.setScale(scale, RoundingMode.HALF_UP), scale),
            zeroStr,
            zeroStr
        );
    }

    private static StatutoryDtos.Gstr9TableRowDto toGstr9Row(
        String code,
        String desc,
        BucketAcc b,
        int scale
    ) {
        return new StatutoryDtos.Gstr9TableRowDto(
            code,
            desc,
            ExactMoneyValidator.formatExactScale(b.taxable.setScale(scale, RoundingMode.HALF_UP), scale),
            ExactMoneyValidator.formatExactScale(b.igst.setScale(scale, RoundingMode.HALF_UP), scale),
            ExactMoneyValidator.formatExactScale(b.cgst.setScale(scale, RoundingMode.HALF_UP), scale),
            ExactMoneyValidator.formatExactScale(b.sgst.setScale(scale, RoundingMode.HALF_UP), scale),
            ExactMoneyValidator.formatExactScale(b.cess.setScale(scale, RoundingMode.HALF_UP), scale)
        );
    }

    private static StatutoryDtos.Gstr9TableRowDto bucketToGstr9Row(
        String code,
        String desc,
        StatutoryDtos.Gstr3bTaxBucketDto b
    ) {
        return new StatutoryDtos.Gstr9TableRowDto(
            code,
            desc,
            b.taxableValue() == null ? "0.00" : b.taxableValue(),
            b.igstAmount(),
            b.cgstAmount(),
            b.sgstAmount(),
            b.cessAmount()
        );
    }

    private static StatutoryDtos.Gstr9VarianceRowDto buildVarianceRow(
        String metric,
        BigDecimal books,
        BigDecimal gstr1,
        BigDecimal gstr3b,
        int scale
    ) {
        BigDecimal b = books.setScale(scale, RoundingMode.HALF_UP);
        BigDecimal g1 = gstr1.setScale(scale, RoundingMode.HALF_UP);
        BigDecimal g3 = gstr3b.setScale(scale, RoundingMode.HALF_UP);
        return new StatutoryDtos.Gstr9VarianceRowDto(
            metric,
            ExactMoneyValidator.formatExactScale(b, scale),
            ExactMoneyValidator.formatExactScale(g1, scale),
            ExactMoneyValidator.formatExactScale(g3, scale),
            ExactMoneyValidator.formatExactScale(b.subtract(g1), scale),
            ExactMoneyValidator.formatExactScale(b.subtract(g3), scale)
        );
    }

    private static byte[] renderGstr9Workbook(StatutoryDtos.Gstr9ReportDto report) {
        try (XSSFWorkbook wb = new XSSFWorkbook(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            CellStyle headerStyle = wb.createCellStyle();
            Font boldFont = wb.createFont();
            boldFont.setBold(true);
            headerStyle.setFont(boldFont);

            Sheet overview = wb.createSheet("GSTR9_Overview");
            writeStringRow(overview, 0, headerStyle, "Field", "Value");
            writeStringRow(overview, 1, null, "Financial Year", report.financialYearLabel());
            writeStringRow(overview, 2, null, "GSTIN", report.gstin() != null ? report.gstin() : "");
            writeStringRow(overview, 3, null, "Sections", report.sections());
            writeStringRow(overview, 4, null, "Total Outward Taxable", report.totalOutwardTaxable());
            writeStringRow(overview, 5, null, "Total Outward Tax", report.totalOutwardTax());
            writeStringRow(overview, 6, null, "Total ITC Availed", report.totalItcAvailed());
            writeStringRow(overview, 7, null, "Total ITC Reversed", report.totalItcReversed());
            writeStringRow(overview, 8, null, "Net Tax Payable", report.netTaxPayable());
            writeStringRow(overview, 9, null, "GSTR-2B / IMS Difference", report.reconciliationDifference());

            if (!"HSN_ONLY".equals(report.sections())) {
                writeTableRowsSheet(wb, "Table_4_Outward", headerStyle, report.table4Outward());
                writeTableRowsSheet(wb, "Table_5_Exempt", headerStyle, report.table5Exempt());

                List<StatutoryDtos.Gstr9TableRowDto> tbl67 = new ArrayList<>(report.table6ItcAvailed());
                tbl67.addAll(report.table7ItcReversed());
                writeTableRowsSheet(wb, "Table_6_7_ITC", headerStyle, tbl67);

                List<StatutoryDtos.Gstr9TableRowDto> tbl89 = new ArrayList<>(report.table8Reconciliation());
                tbl89.addAll(report.table9TaxPaid());
                writeTableRowsSheet(wb, "Table_8_9_Recon_Tax", headerStyle, tbl89);

                List<StatutoryDtos.Gstr9TableRowDto> tbl1016 = new ArrayList<>();
                tbl1016.addAll(report.table10To13PriorFyAmendments());
                tbl1016.addAll(report.table14DifferentialTax());
                tbl1016.addAll(report.table15DemandsRefunds());
                tbl1016.addAll(report.table16CompositionDeemedSupply());
                writeTableRowsSheet(wb, "Table_10_16_Other", headerStyle, tbl1016);

                Sheet varSheet = wb.createSheet("Variance_Books_1_3B");
                writeStringRow(varSheet, 0, headerStyle, "Metric", "Books", "GSTR-1 / 2B", "GSTR-3B", "Books - GSTR1", "Books - GSTR3B");
                int rIdx = 1;
                for (StatutoryDtos.Gstr9VarianceRowDto v : report.reconciliationVariance()) {
                    writeStringRow(varSheet, rIdx++, null, v.metric(), v.booksAmount(), v.gstr1Amount(),
                        v.gstr3bAmount(), v.booksVsGstr1Diff(), v.gstr1VsGstr3bDiff());
                }
            }

            writeHsnSheet(wb, "Table_17_HSN_Outward", headerStyle, report.table17HsnOutward());
            writeHsnSheet(wb, "Table_18_HSN_Inward", headerStyle, report.table18HsnInward());

            wb.write(out);
            return out.toByteArray();
        } catch (IOException ex) {
            throw new IllegalStateException("Failed to build GSTR-9 XLSX workbook", ex);
        }
    }

    private static void writeTableRowsSheet(
        XSSFWorkbook wb,
        String sheetName,
        CellStyle headerStyle,
        List<StatutoryDtos.Gstr9TableRowDto> rows
    ) {
        Sheet sheet = wb.createSheet(sheetName);
        writeStringRow(sheet, 0, headerStyle, "Table Code", "Description", "Taxable Value", "IGST", "CGST", "SGST", "Cess");
        int rowIdx = 1;
        for (StatutoryDtos.Gstr9TableRowDto r : rows) {
            writeStringRow(sheet, rowIdx++, null, r.tableCode(), r.description(), r.taxableValue(),
                r.igstAmount(), r.cgstAmount(), r.sgstAmount(), r.cessAmount());
        }
    }

    private static void writeHsnSheet(
        XSSFWorkbook wb,
        String sheetName,
        CellStyle headerStyle,
        List<StatutoryDtos.Gstr1HsnSummaryRowDto> rows
    ) {
        Sheet sheet = wb.createSheet(sheetName);
        writeStringRow(sheet, 0, headerStyle, "HSN/SAC", "UQC", "Total Quantity", "GST Rate %",
            "Taxable Value", "IGST", "CGST", "SGST", "Cess");
        int rowIdx = 1;
        for (StatutoryDtos.Gstr1HsnSummaryRowDto r : rows) {
            writeStringRow(sheet, rowIdx++, null, r.hsnSacCode(), r.uqcCode(), r.totalQuantity(),
                r.gstRatePct(), r.taxableValue(), r.igstAmount(), r.cgstAmount(), r.sgstAmount(), r.cessAmount());
        }
    }

    private static void writeStringRow(Sheet sheet, int rowIdx, CellStyle style, String... values) {
        Row row = sheet.createRow(rowIdx);
        for (int i = 0; i < values.length; i++) {
            Cell cell = row.createCell(i);
            cell.setCellValue(values[i] == null ? "" : values[i]);
            if (style != null) {
                cell.setCellStyle(style);
            }
        }
    }

    private static Map<String, Object> buildCdnNoteNode(StatutoryDtos.Gstr1CdnrRowDto r, boolean unregistered) {
        Map<String, Object> det = new LinkedHashMap<>();
        det.put("rt", new BigDecimal(r.gstRatePct() == null ? "0.00" : r.gstRatePct()));
        det.put("txval", new BigDecimal(r.taxableValue()));
        det.put("iamt", new BigDecimal(r.igstAmount()));
        det.put("camt", new BigDecimal(r.cgstAmount()));
        det.put("samt", new BigDecimal(r.sgstAmount()));
        det.put("csamt", new BigDecimal(r.cessAmount()));

        Map<String, Object> note = new LinkedHashMap<>();
        note.put("nt_num", r.noteNumber());
        note.put("nt_dt", formatGstnDate(r.noteDate()));
        note.put("ntty", r.noteType());
        note.put("val", new BigDecimal(r.noteValue()));
        note.put("pos", r.placeOfSupply());
        if (unregistered) {
            note.put("typ", "B2CL");
        }
        if (notBlank(r.originalInvoiceNumber())) {
            note.put("inum", r.originalInvoiceNumber());
        }
        if (r.originalInvoiceDate() != null) {
            note.put("idt", formatGstnDate(r.originalInvoiceDate()));
        }
        if (notBlank(r.reasonCode())) {
            note.put("rsn", r.reasonCode());
        }
        note.put("itms", List.of(Map.of("num", 101, "itm_det", det)));
        return note;
    }

    private static List<Map<String, Object>> buildGstnAdvanceJson(
        List<StatutoryDtos.Gstr1AdvanceRowDto> rows,
        boolean adjusted
    ) {
        List<Map<String, Object>> list = new ArrayList<>();
        for (StatutoryDtos.Gstr1AdvanceRowDto r : rows) {
            Map<String, Object> det = new LinkedHashMap<>();
            det.put("rt", new BigDecimal(r.gstRatePct()));
            det.put("ad_amt", new BigDecimal(r.advanceAmount()));
            det.put("iamt", new BigDecimal(r.igstAmount()));
            det.put("camt", new BigDecimal(r.cgstAmount()));
            det.put("samt", new BigDecimal(r.sgstAmount()));
            det.put("csamt", new BigDecimal(r.cessAmount()));
            list.add(Map.of("pos", r.placeOfSupply(), "sply_ty", r.supplyType(), "itms", List.of(det)));
        }
        return list;
    }

    private static List<Map<String, Object>> buildGstnHsnList(List<StatutoryDtos.Gstr1HsnSummaryRowDto> rows) {
        List<Map<String, Object>> list = new ArrayList<>(rows.size());
        int num = 1;
        for (StatutoryDtos.Gstr1HsnSummaryRowDto r : rows) {
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("num", num++);
            item.put("hsn_sc", r.hsnSacCode());
            item.put("desc", r.description());
            item.put("uqc", r.uqcCode());
            item.put("qty", new BigDecimal(r.totalQuantity()));
            item.put("rt", new BigDecimal(r.gstRatePct()));
            item.put("txval", new BigDecimal(r.taxableValue()));
            item.put("iamt", new BigDecimal(r.igstAmount()));
            item.put("camt", new BigDecimal(r.cgstAmount()));
            item.put("samt", new BigDecimal(r.sgstAmount()));
            item.put("csamt", new BigDecimal(r.cessAmount()));
            list.add(item);
        }
        return list;
    }

    private static String mapTable8GstnSupplyType(String cat) {
        return switch (cat) {
            case "INTRA_B2B" -> "INTRAB2B";
            case "INTER_B2B" -> "INTERB2B";
            case "INTRA_B2C" -> "INTRAB2C";
            default -> "INTERB2C";
        };
    }

    private static int mapGstr1DocNum(String baseCategory) {
        return switch (baseCategory) {
            case "SALES" -> 1;
            case "DEBIT_NOTE" -> 4;
            case "CREDIT_NOTE" -> 5;
            default -> 12;
        };
    }

    private static Map<String, Object> toGstn3bTaxNode(StatutoryDtos.Gstr3bTaxBucketDto b) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("txval", new BigDecimal(b.taxableValue()));
        m.put("iamt", new BigDecimal(b.igstAmount()));
        m.put("camt", new BigDecimal(b.cgstAmount()));
        m.put("samt", new BigDecimal(b.sgstAmount()));
        m.put("csamt", new BigDecimal(b.cessAmount()));
        return m;
    }

    private static Map<String, Object> toGstn3bTaxOnlyNode(StatutoryDtos.Gstr3bTaxBucketDto b) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("iamt", new BigDecimal(b.igstAmount()));
        m.put("camt", new BigDecimal(b.cgstAmount()));
        m.put("samt", new BigDecimal(b.sgstAmount()));
        m.put("csamt", new BigDecimal(b.cessAmount()));
        return m;
    }

    private static Map<String, Object> toGstn3bItcNode(String ty, StatutoryDtos.Gstr3bTaxBucketDto b) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("ty", ty);
        m.put("iamt", new BigDecimal(b.igstAmount()));
        m.put("camt", new BigDecimal(b.cgstAmount()));
        m.put("samt", new BigDecimal(b.sgstAmount()));
        m.put("csamt", new BigDecimal(b.cessAmount()));
        return m;
    }

    private static String mapGstnImsActionCode(String action) {
        return switch (action == null ? "NO_ACTION" : action) {
            case "ACCEPT" -> "A";
            case "REJECT" -> "R";
            case "PENDING" -> "P";
            default -> "N";
        };
    }

    private static String normalizeGstr9Sections(String raw) {
        if (raw == null || raw.isBlank()) {
            return "ALL_SECTIONS";
        }
        String up = raw.trim().toUpperCase(Locale.ROOT);
        if ("HSN_ONLY".equals(up) || "ALL_SECTIONS".equals(up)) {
            return up;
        }
        throw new MoneyCraftException(
            HttpStatus.BAD_REQUEST,
            "MC-GSTR9-SECTIONS-INVALID",
            "Invalid GSTR-9 Sections Parameter",
            "sections must be ALL_SECTIONS or HSN_ONLY."
        );
    }

    private static String inferImsSection(String docType) {
        return switch (docType) {
            case "INVOICE" -> "B2B";
            case "CREDIT_NOTE" -> "B2BCN";
            case "DEBIT_NOTE" -> "B2BDN";
            case "AMENDMENT" -> "B2BA";
            default -> docType;
        };
    }

    private static BigDecimal parseTolerance(String rawTolerance, int scale) {
        if (rawTolerance == null || rawTolerance.isBlank()) {
            return DEFAULT_GSTR2B_TOLERANCE.setScale(scale, RoundingMode.UNNECESSARY);
        }
        return ExactMoneyValidator.parseAndValidateBoundedDecimal(
            rawTolerance,
            scale,
            BigDecimal.ZERO,
            new BigDecimal("100000"),
            false,
            "toleranceAmount"
        ).setScale(scale, RoundingMode.HALF_UP);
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

    private static String normalizeFilingPeriod(String raw, LocalDate fallbackDate) {
        return normalizeFilingPeriod(raw, fallbackDate, null);
    }

    private static String normalizeFilingPeriod(String raw, LocalDate fallbackDate, String explicitFallback) {
        if (raw != null && !raw.isBlank()) {
            String digits = raw.replaceAll("[^0-9]", "");
            if (digits.length() == 6) {
                int firstTwo = Integer.parseInt(digits.substring(0, 2));
                if (firstTwo >= 1 && firstTwo <= 12) {
                    return digits;
                }
                return digits.substring(4, 6) + digits.substring(0, 4);
            }
        }
        if (explicitFallback != null && !explicitFallback.isBlank()) {
            return explicitFallback;
        }
        return FILING_PERIOD_FMT.format(fallbackDate);
    }

    private static String normalizeImsDocType(String raw) {
        if (raw == null || raw.isBlank()) {
            return "INVOICE";
        }
        String up = raw.trim().toUpperCase(Locale.ROOT);
        if ("INV".equals(up) || "R".equals(up)) {
            return "INVOICE";
        }
        if ("DN".equals(up) || "D".equals(up)) {
            return "DEBIT_NOTE";
        }
        if ("CN".equals(up) || "C".equals(up)) {
            return "CREDIT_NOTE";
        }
        return VALID_IMS_DOC_TYPES.contains(up) ? up : "INVOICE";
    }

    private static String normalizeDocNumber(String raw) {
        if (raw == null) {
            return "";
        }
        return raw.trim().toUpperCase(Locale.ROOT).replaceAll("[\\s\\-/]", "");
    }

    private static BigDecimal parseMoneyOpt(String raw, int scale) {
        if (raw == null || raw.isBlank()) {
            return BigDecimal.ZERO.setScale(scale, RoundingMode.UNNECESSARY);
        }
        return new BigDecimal(raw.trim()).setScale(scale, RoundingMode.HALF_UP);
    }

    private static BigDecimal parseBigDecimalOpt(String raw) {
        if (raw == null || raw.isBlank()) {
            return BigDecimal.ZERO;
        }
        return new BigDecimal(raw.trim());
    }

    private static LocalDate parseIsoDate(String raw, LocalDate fallback) {
        LocalDate parsed = parseIsoDateOrNull(raw);
        return parsed == null ? fallback : parsed;
    }

    private static LocalDate parseIsoDateOrNull(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        String t = raw.trim();
        if (t.matches("^[0-9]{2}-[0-9]{2}-[0-9]{4}$")) {
            return LocalDate.parse(t, GSTN_DATE_FMT);
        }
        if (t.matches("^[0-9]{2}/[0-9]{2}/[0-9]{4}$")) {
            return LocalDate.parse(t, DateTimeFormatter.ofPattern("dd/MM/yyyy"));
        }
        return LocalDate.parse(t);
    }

    private static String formatGstnDate(LocalDate d) {
        return d == null ? "" : GSTN_DATE_FMT.format(d);
    }

    private static String textOrNull(JsonNode node, String field) {
        if (node == null || !node.hasNonNull(field)) {
            return null;
        }
        String s = node.get(field).asString();
        return s == null || s.isBlank() ? null : s.trim();
    }

    private static String asStr(Map<String, Object> map, String... keys) {
        for (String k : keys) {
            Object v = map.get(k);
            if (v != null) {
                String s = String.valueOf(v).trim();
                if (!s.isEmpty()) {
                    return s;
                }
            }
        }
        return null;
    }

    private static String firstNonBlank(String... candidates) {
        for (String c : candidates) {
            if (c != null && !c.isBlank()) {
                return c.trim();
            }
        }
        return null;
    }

    private static boolean notBlank(String s) {
        return s != null && !s.isBlank();
    }
}
