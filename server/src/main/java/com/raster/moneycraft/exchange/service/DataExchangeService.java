package com.raster.moneycraft.exchange.service;

import com.raster.moneycraft.accounting.dto.VoucherDtos;
import com.raster.moneycraft.accounting.service.CompanyMasterSequenceHelper;
import com.raster.moneycraft.accounting.service.VoucherService;
import com.raster.moneycraft.exchange.dto.ExchangeDtos;
import com.raster.moneycraft.foundation.audit.AuditChainService;
import com.raster.moneycraft.foundation.audit.EditLogSnapshotService;
import com.raster.moneycraft.foundation.authority.AuthorityGuard;
import com.raster.moneycraft.foundation.company.FiscalPeriodService;
import com.raster.moneycraft.foundation.crypto.ExactMoneyValidator;
import com.raster.moneycraft.foundation.crypto.JcsCanonicalizer;
import com.raster.moneycraft.foundation.error.MoneyCraftException;
import com.raster.moneycraft.foundation.security.MoneyCraftPrincipal;
import com.raster.moneycraft.foundation.security.RbacAuthorizationService;
import com.raster.moneycraft.foundation.tenant.TenantContextHolder;
import com.raster.moneycraft.inventory.dto.InventoryMasterDtos;
import com.raster.moneycraft.inventory.service.InventoryMasterService;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.StringReader;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.charset.StandardCharsets;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;
import javax.xml.XMLConstants;
import javax.xml.parsers.DocumentBuilder;
import javax.xml.parsers.DocumentBuilderFactory;
import javax.xml.parsers.ParserConfigurationException;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.Node;
import org.w3c.dom.NodeList;
import org.xml.sax.InputSource;
import org.xml.sax.SAXException;
import tools.jackson.core.JacksonException;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/**
 * Canonical `<ENVELOPE>` XML, `JSONEx`, and Apache POI `.xlsx` Data Exchange service.
 * Enforces universal signed ledger convention (-Dr / +Cr), XXE hardening, &#4; stripping,
 * and idempotent GUID/name upsert with exact fixed-point BigDecimal strings.
 * Wire-format tags required for external XML/JSONEx interoperability are retained under NC-090-02.
 */
@Service
public class DataExchangeService {

    private static final DateTimeFormatter COMPACT_DATE_FMT = DateTimeFormatter.BASIC_ISO_DATE;
    private static final Pattern NUMERIC_ENTITY_CTRL_PATTERN = Pattern.compile(
        "&#(?:x0*[0-8bcef]|0*(?:[0-8]|1[124-9]|2[0-9]|3[01]));",
        Pattern.CASE_INSENSITIVE
    );
    private static final Pattern RAW_CTRL_CHARS_PATTERN = Pattern.compile("[\\x00-\\x08\\x0B\\x0C\\x0E-\\x1F]");
    private static final Pattern EXCEL_COL_PATTERN = Pattern.compile("^[A-Za-z]{1,2}$");
    private static final String SYNC_RULE_SHEET_MARKER = "__MC_SYNC_RULE__";
    private static final String META_SCOPE_KEY = "__mcMeta_templateScope";
    private static final String META_FROM_COL_KEY = "__mcMeta_fromColumn";
    private static final String META_TO_COL_KEY = "__mcMeta_toColumn";
    private static final String META_EXCLUDE_COL_KEY = "__mcMeta_excludeRowColumn";
    private static final String META_EXCLUDE_OP_KEY = "__mcMeta_excludeRowOperator";
    private static final String META_EXCLUDE_VAL_KEY = "__mcMeta_excludeRowValue";
    private static final Set<String> VALID_TARGET_TYPES = Set.of(
        "LEDGERS", "STOCK_ITEMS", "ACCOUNTING_VOUCHERS", "ITEM_VOUCHERS", "BANK_STATEMENT"
    );
    private static final Set<String> VALID_DUP_MODES = Set.of("REJECT", "SKIP", "UPDATE_IF_DRAFT");
    private static final Set<String> VALID_MASTER_DUP_RULES = Set.of(
        "COMBINE_OPENING_BALANCES", "IGNORE_DUPLICATES", "MODIFY_WITH_NEW_DATA"
    );
    private static final Set<String> VALID_EXCEPTION_BEHAVIORS = Set.of(
        "STOP_AT_FIRST_EXCEPTION", "RECORD_EXCEPTIONS_AND_IMPORT", "IGNORE_EXCEPTIONS_AND_IMPORT"
    );

    private final AuthorityGuard authorityGuard;
    private final RbacAuthorizationService rbacGuard;
    private final CompanyMasterSequenceHelper sequenceHelper;
    private final FiscalPeriodService fiscalPeriodService;
    private final InventoryMasterService inventoryMasterService;
    private final VoucherService voucherService;
    private final EditLogSnapshotService editLogSnapshotService;
    private final AuditChainService auditChainService;
    private final JcsCanonicalizer jcsCanonicalizer;
    private final ObjectMapper objectMapper;
    private final JdbcTemplate businessJdbcTemplate;
    private final TransactionTemplate businessTxTemplate;
    private final SpreadsheetFormatParser spreadsheetFormatParser;

    public DataExchangeService(
        AuthorityGuard authorityGuard,
        RbacAuthorizationService rbacGuard,
        CompanyMasterSequenceHelper sequenceHelper,
        FiscalPeriodService fiscalPeriodService,
        InventoryMasterService inventoryMasterService,
        VoucherService voucherService,
        EditLogSnapshotService editLogSnapshotService,
        AuditChainService auditChainService,
        JcsCanonicalizer jcsCanonicalizer,
        ObjectMapper objectMapper,
        @Qualifier("businessJdbcTemplate") JdbcTemplate businessJdbcTemplate,
        @Qualifier("transactionManager") PlatformTransactionManager businessTransactionManager
    ) {
        this(
            authorityGuard,
            rbacGuard,
            sequenceHelper,
            fiscalPeriodService,
            inventoryMasterService,
            voucherService,
            editLogSnapshotService,
            auditChainService,
            jcsCanonicalizer,
            objectMapper,
            businessJdbcTemplate,
            businessTransactionManager,
            new SpreadsheetFormatParser()
        );
    }

    @Autowired
    public DataExchangeService(
        AuthorityGuard authorityGuard,
        RbacAuthorizationService rbacGuard,
        CompanyMasterSequenceHelper sequenceHelper,
        FiscalPeriodService fiscalPeriodService,
        InventoryMasterService inventoryMasterService,
        VoucherService voucherService,
        EditLogSnapshotService editLogSnapshotService,
        AuditChainService auditChainService,
        JcsCanonicalizer jcsCanonicalizer,
        ObjectMapper objectMapper,
        @Qualifier("businessJdbcTemplate") JdbcTemplate businessJdbcTemplate,
        @Qualifier("transactionManager") PlatformTransactionManager businessTransactionManager,
        SpreadsheetFormatParser spreadsheetFormatParser
    ) {
        this.authorityGuard = authorityGuard;
        this.rbacGuard = rbacGuard;
        this.sequenceHelper = sequenceHelper;
        this.fiscalPeriodService = fiscalPeriodService;
        this.inventoryMasterService = inventoryMasterService;
        this.voucherService = voucherService;
        this.editLogSnapshotService = editLogSnapshotService;
        this.auditChainService = auditChainService;
        this.jcsCanonicalizer = jcsCanonicalizer;
        this.objectMapper = objectMapper;
        this.businessJdbcTemplate = businessJdbcTemplate;
        this.businessTxTemplate = new TransactionTemplate(businessTransactionManager);
        this.spreadsheetFormatParser = spreadsheetFormatParser == null
            ? new SpreadsheetFormatParser()
            : spreadsheetFormatParser;
    }

    // =========================================================================
    // 1. Exchange Mapping Templates (mc_exchange_mapping_template)
    // =========================================================================

    public List<ExchangeDtos.ExchangeMappingTemplateDto> listTemplates(
        MoneyCraftPrincipal principal,
        UUID companyId
    ) {
        rbacGuard.requireCompanyAccess(principal, companyId);
        List<ExchangeDtos.ExchangeMappingTemplateDto> local = businessJdbcTemplate.query(
            """
            SELECT id, name, target_type, sheet_name, header_row_index,
                   column_mappings_json, default_values_json, duplicate_handling,
                   active, version_no, created_at
              FROM mc_exchange_mapping_template
             WHERE company_id = ? AND active = true AND COALESCE(sheet_name, '') <> '__MC_SYNC_RULE__'
             ORDER BY lower(name) ASC, id ASC
            """,
            (rs, rowNum) -> mapTemplateRow(rs),
            companyId
        );
        List<ExchangeDtos.ExchangeMappingTemplateDto> shared = TenantContextHolder.callWithSystemBypass(
            "exchange-list-shared-templates",
            () -> businessJdbcTemplate.query(
                """
                SELECT id, name, target_type, sheet_name, header_row_index,
                       column_mappings_json, default_values_json, duplicate_handling,
                       active, version_no, created_at
                  FROM mc_exchange_mapping_template
                 WHERE company_id <> ?
                   AND active = true
                   AND COALESCE(sheet_name, '') <> '__MC_SYNC_RULE__'
                   AND default_values_json->>'__mcMeta_templateScope' = 'ALL_COMPANIES'
                 ORDER BY lower(name) ASC, id ASC
                """,
                (rs, rowNum) -> mapTemplateRow(rs),
                companyId
            )
        );
        if (shared == null || shared.isEmpty()) {
            return local;
        }
        List<ExchangeDtos.ExchangeMappingTemplateDto> combined = new ArrayList<>(local);
        Set<UUID> seen = new HashSet<>();
        for (ExchangeDtos.ExchangeMappingTemplateDto t : local) {
            seen.add(t.id());
        }
        for (ExchangeDtos.ExchangeMappingTemplateDto t : shared) {
            if (seen.add(t.id())) {
                combined.add(t);
            }
        }
        return combined;
    }

    public ExchangeDtos.ExchangeMappingTemplateDto createTemplate(
        MoneyCraftPrincipal actor,
        UUID companyId,
        ExchangeDtos.CreateExchangeTemplateRequest request
    ) {
        authorityGuard.assertWritable();
        CompanyMasterSequenceHelper.requireMasterWriteRole(rbacGuard, actor, companyId);

        if (request == null) {
            throw new MoneyCraftException(
                HttpStatus.BAD_REQUEST,
                "MC-EXG-TEMPLATE-REQUIRED",
                "Template Payload Required",
                "Provide a mapping template payload."
            );
        }
        String rawName = request.name() != null && !request.name().isBlank()
            ? request.name().trim()
            : (request.templateName() == null ? "" : request.templateName().trim());
        if (rawName.isEmpty()) {
            throw new MoneyCraftException(
                HttpStatus.BAD_REQUEST,
                "MC-EXG-TEMPLATE-NAME-REQUIRED",
                "Template Name Required",
                "Invalid mapping template name."
            );
        }
        if (request.columnMappings() != null && request.columnMappings().isEmpty()
            && (request.defaultValues() == null || request.defaultValues().isEmpty())) {
            throw new MoneyCraftException(
                HttpStatus.UNPROCESSABLE_ENTITY,
                "MC-EXG-TEMPLATE-MAPPING-EMPTY",
                "Empty Field Mappings",
                "Unable to save the mapping template, as there is no mapping of MoneyCraft target fields with the Excel data."
            );
        }

        String fromCol = normalizeAndValidateExcelColumn(request.fromColumn());
        String toCol = normalizeAndValidateExcelColumn(request.toColumn());
        if (fromCol != null && toCol != null && excelColumnToIndex(toCol) < excelColumnToIndex(fromCol)) {
            throw new MoneyCraftException(
                HttpStatus.UNPROCESSABLE_ENTITY,
                "MC-EXG-TEMPLATE-COLUMN-RANGE",
                "Invalid Column Range in Mapping Template",
                "In the selected mapping template, the value in the 'to' field should be greater than or equal "
                    + "to the value in the 'from' field."
            );
        }

        String targetType = resolveTargetType(request.targetType(), request.entityScope());
        String dupMode = request.duplicateHandling() == null || request.duplicateHandling().isBlank()
            ? "SKIP"
            : request.duplicateHandling().trim().toUpperCase(Locale.ROOT);
        if (!VALID_DUP_MODES.contains(dupMode)) {
            dupMode = "SKIP";
        }
        int headerRow = request.headerRowIndex() == null || request.headerRowIndex() < 1
            ? 1
            : request.headerRowIndex();
        String sheetName = request.sheetName() == null || request.sheetName().isBlank()
            ? "Sheet1"
            : request.sheetName().trim();
        Map<String, String> mappings = request.columnMappings() == null ? Map.of() : request.columnMappings();
        Map<String, String> defaults = new LinkedHashMap<>(
            request.defaultValues() == null ? Map.of() : request.defaultValues()
        );
        String scope = "ALL_COMPANIES".equalsIgnoreCase(request.templateScope())
            ? "ALL_COMPANIES"
            : "THIS_COMPANY";
        defaults.put(META_SCOPE_KEY, scope);
        if (fromCol != null) {
            defaults.put(META_FROM_COL_KEY, fromCol);
        }
        if (toCol != null) {
            defaults.put(META_TO_COL_KEY, toCol);
        }
        if (request.excludeRowColumn() != null && !request.excludeRowColumn().isBlank()) {
            defaults.put(META_EXCLUDE_COL_KEY, request.excludeRowColumn().trim());
            defaults.put(
                META_EXCLUDE_OP_KEY,
                request.excludeRowOperator() == null || request.excludeRowOperator().isBlank()
                    ? "CONTAINS"
                    : request.excludeRowOperator().trim().toUpperCase(Locale.ROOT)
            );
            defaults.put(
                META_EXCLUDE_VAL_KEY,
                request.excludeRowValue() == null ? "" : request.excludeRowValue().trim()
            );
        }

        String finalDupMode = dupMode;
        return businessTxTemplate.execute(tx -> {
            ensurePrincipalProjected(actor);
            UUID id = UUID.randomUUID();
            businessJdbcTemplate.update(
                """
                INSERT INTO mc_exchange_mapping_template (
                    id, company_id, name, target_type, sheet_name, header_row_index,
                    column_mappings_json, default_values_json, duplicate_handling,
                    active, version_no, created_by
                ) VALUES (?, ?, ?, ?, ?, ?, ?::jsonb, ?::jsonb, ?, true, 1, ?)
                """,
                id,
                companyId,
                rawName,
                targetType,
                sheetName,
                headerRow,
                toJson(mappings),
                toJson(defaults),
                finalDupMode,
                actor.principalId()
            );

            auditChainService.appendCompanyEvent(
                companyId,
                actor.principalId(),
                actor.kind(),
                "EXCHANGE_TEMPLATE_CREATE",
                "EXCHANGE_TEMPLATE",
                id.toString(),
                "SUCCESS",
                null,
                Map.of("name", rawName, "targetType", targetType, "templateScope", scope)
            );

            return businessJdbcTemplate.queryForObject(
                """
                SELECT id, name, target_type, sheet_name, header_row_index,
                       column_mappings_json, default_values_json, duplicate_handling,
                       active, version_no, created_at
                  FROM mc_exchange_mapping_template
                 WHERE company_id = ? AND id = ?
                """,
                (rs, rowNum) -> mapTemplateRow(rs),
                companyId,
                id
            );
        });
    }

    public void deleteTemplate(
        MoneyCraftPrincipal actor,
        UUID companyId,
        UUID templateId
    ) {
        authorityGuard.assertWritable();
        CompanyMasterSequenceHelper.requireMasterWriteRole(rbacGuard, actor, companyId);
        businessTxTemplate.executeWithoutResult(tx -> {
            ensurePrincipalProjected(actor);
            int affected = businessJdbcTemplate.update(
                """
                DELETE FROM mc_exchange_mapping_template
                 WHERE company_id = ? AND id = ? AND COALESCE(sheet_name, '') <> '__MC_SYNC_RULE__'
                """,
                companyId,
                templateId
            );
            if (affected == 0) {
                Integer sharedAffected = TenantContextHolder.callWithSystemBypass(
                    "exchange-delete-shared-template",
                    () -> businessJdbcTemplate.update(
                        """
                        DELETE FROM mc_exchange_mapping_template
                         WHERE id = ?
                           AND COALESCE(sheet_name, '') <> '__MC_SYNC_RULE__'
                           AND default_values_json->>'__mcMeta_templateScope' = 'ALL_COMPANIES'
                        """,
                        templateId
                    )
                );
                if (sharedAffected == null || sharedAffected == 0) {
                    throw new MoneyCraftException(
                        HttpStatus.NOT_FOUND,
                        "MC-EXG-TEMPLATE-NOT-FOUND",
                        "Mapping Template Not Found",
                        "Exchange mapping template " + templateId + " was not found."
                    );
                }
            }
            auditChainService.appendCompanyEvent(
                companyId,
                actor.principalId(),
                actor.kind(),
                "EXCHANGE_TEMPLATE_DELETE",
                "EXCHANGE_TEMPLATE",
                templateId.toString(),
                "SUCCESS",
                null,
                Map.of("templateId", templateId.toString())
            );
        });
    }

    private static String normalizeAndValidateExcelColumn(String rawCol) {
        if (rawCol == null || rawCol.isBlank()) {
            return null;
        }
        String trimmed = rawCol.trim().toUpperCase(Locale.ROOT);
        if (!EXCEL_COL_PATTERN.matcher(trimmed).matches()) {
            throw new MoneyCraftException(
                HttpStatus.UNPROCESSABLE_ENTITY,
                "MC-EXG-TEMPLATE-COLUMN-RANGE",
                "Invalid Column Letter in Mapping Template",
                "The value entered for the from/to column in the mapping template is invalid. "
                    + "Enter a value from A to ZZ and try again."
            );
        }
        return trimmed;
    }

    private static int excelColumnToIndex(String col) {
        int result = 0;
        for (int i = 0; i < col.length(); i++) {
            result = result * 26 + (col.charAt(i) - 'A' + 1);
        }
        return result;
    }

    // =========================================================================
    // 2. Canonical <ENVELOPE> XML Export & Import (NC-090-02 Wire Interoperability)
    // =========================================================================

    public ExchangeDtos.ExportDataResultDto exportXml(
        MoneyCraftPrincipal principal,
        UUID companyId,
        ExchangeDtos.ExportDataRequest request
    ) {
        rbacGuard.requireExportPermitted(principal, companyId);
        ExchangeDtos.JsonExDataDto bundle = collectCompanyExchangeBundle(principal, companyId, request);
        String companyName = queryCompanyName(companyId);

        // NC-090-02: Exact external XML wire tags (<TALLYREQUEST>, <TALLYMESSAGE>, TallyUDF)
        // preserved strictly for wire-level envelope interoperability.
        StringBuilder sb = new StringBuilder(16384);
        sb.append("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n");
        sb.append("<!-- MoneyCraft 1.0.0 Canonical XML Envelope Export (Universal Sign Law: -Dr / +Cr) -->\n");
        sb.append("<ENVELOPE>\n");
        sb.append("  <HEADER>\n");
        sb.append("    <TALLYREQUEST>Import Data</TALLYREQUEST>\n");
        sb.append("  </HEADER>\n");
        sb.append("  <BODY>\n");
        sb.append("    <IMPORTDATA>\n");
        sb.append("      <REQUESTDESC>\n");
        sb.append("        <REPORTNAME>All Masters</REPORTNAME>\n");
        sb.append("        <STATICVARIABLES>\n");
        sb.append("          <SVCURRENTCOMPANY>").append(escapeXml(companyName)).append("</SVCURRENTCOMPANY>\n");
        sb.append("        </STATICVARIABLES>\n");
        sb.append("      </REQUESTDESC>\n");
        sb.append("      <REQUESTDATA>\n");

        for (ExchangeDtos.JsonExGroupDto g : bundle.groups()) {
            sb.append("        <TALLYMESSAGE xmlns:UDF=\"TallyUDF\">\n");
            sb.append("          <GROUP NAME=\"").append(escapeXml(g.name())).append("\" ACTION=\"Create\">\n");
            sb.append("            <GUID>").append(escapeXml(g.guid())).append("</GUID>\n");
            sb.append("            <NAME>").append(escapeXml(g.name())).append("</NAME>\n");
            sb.append("            <PARENT>").append(escapeXml(nullToEmpty(g.parent()))).append("</PARENT>\n");
            boolean isRev = "INCOME".equals(g.nature()) || "EXPENSES".equals(g.nature());
            boolean deemedPos = "ASSETS".equals(g.nature()) || "EXPENSES".equals(g.nature());
            sb.append("            <ISREVENUE>").append(isRev ? "Yes" : "No").append("</ISREVENUE>\n");
            sb.append("            <ISDEEMEDPOSITIVE>").append(deemedPos ? "Yes" : "No")
                .append("</ISDEEMEDPOSITIVE>\n");
            sb.append("            <AFFECTSGROSSPROFIT>").append(g.affectsGrossProfit() ? "Yes" : "No")
                .append("</AFFECTSGROSSPROFIT>\n");
            sb.append("            <ISSUBLEDGER>").append(g.behavesLikeSubledger() ? "Yes" : "No")
                .append("</ISSUBLEDGER>\n");
            sb.append("          </GROUP>\n");
            sb.append("        </TALLYMESSAGE>\n");
        }

        for (ExchangeDtos.JsonExUomDto u : bundle.uoms()) {
            sb.append("        <TALLYMESSAGE xmlns:UDF=\"TallyUDF\">\n");
            sb.append("          <UNIT NAME=\"").append(escapeXml(u.symbol())).append("\" ACTION=\"Create\">\n");
            sb.append("            <NAME>").append(escapeXml(u.symbol())).append("</NAME>\n");
            sb.append("            <ORIGINALNAME>").append(escapeXml(nullToEmpty(u.formalName())))
                .append("</ORIGINALNAME>\n");
            sb.append("            <DECIMALPLACES>").append(u.decimalPlaces()).append("</DECIMALPLACES>\n");
            sb.append("            <ISSIMPLEUNIT>Yes</ISSIMPLEUNIT>\n");
            sb.append("          </UNIT>\n");
            sb.append("        </TALLYMESSAGE>\n");
        }

        for (ExchangeDtos.JsonExGodownDto gd : bundle.godowns()) {
            sb.append("        <TALLYMESSAGE xmlns:UDF=\"TallyUDF\">\n");
            sb.append("          <GODOWN NAME=\"").append(escapeXml(gd.name())).append("\" ACTION=\"Create\">\n");
            sb.append("            <NAME>").append(escapeXml(gd.name())).append("</NAME>\n");
            sb.append("            <PARENT>").append(escapeXml(nullToEmpty(gd.parent()))).append("</PARENT>\n");
            sb.append("          </GODOWN>\n");
            sb.append("        </TALLYMESSAGE>\n");
        }

        for (ExchangeDtos.JsonExStockGroupDto sg : bundle.stockGroups()) {
            sb.append("        <TALLYMESSAGE xmlns:UDF=\"TallyUDF\">\n");
            sb.append("          <STOCKGROUP NAME=\"").append(escapeXml(sg.name())).append("\" ACTION=\"Create\">\n");
            sb.append("            <NAME>").append(escapeXml(sg.name())).append("</NAME>\n");
            sb.append("            <PARENT>").append(escapeXml(nullToEmpty(sg.parent()))).append("</PARENT>\n");
            sb.append("          </STOCKGROUP>\n");
            sb.append("        </TALLYMESSAGE>\n");
        }

        for (ExchangeDtos.JsonExStockItemDto si : bundle.stockItems()) {
            sb.append("        <TALLYMESSAGE xmlns:UDF=\"TallyUDF\">\n");
            sb.append("          <STOCKITEM NAME=\"").append(escapeXml(si.name())).append("\" ACTION=\"Create\">\n");
            sb.append("            <GUID>").append(escapeXml(si.guid())).append("</GUID>\n");
            sb.append("            <NAME>").append(escapeXml(si.name())).append("</NAME>\n");
            sb.append("            <PARENT>").append(escapeXml(nullToEmpty(si.stockGroup()))).append("</PARENT>\n");
            sb.append("            <BASEUNITS>").append(escapeXml(nullToEmpty(si.baseUom()))).append("</BASEUNITS>\n");
            sb.append("            <COSTINGMETHOD>").append(escapeXml(nullToEmpty(si.costingMethod())))
                .append("</COSTINGMETHOD>\n");
            sb.append("            <OPENINGBALANCE>").append(escapeXml(si.openingQty())).append("</OPENINGBALANCE>\n");
            sb.append("            <OPENINGRATE>").append(escapeXml(si.openingRate())).append("</OPENINGRATE>\n");
            BigDecimal openVal = new BigDecimal(si.openingValue());
            String signedOpenVal = openVal.signum() > 0 ? "-" + si.openingValue() : "0.00";
            sb.append("            <OPENINGVALUE>").append(escapeXml(signedOpenVal)).append("</OPENINGVALUE>\n");
            sb.append("          </STOCKITEM>\n");
            sb.append("        </TALLYMESSAGE>\n");
        }

        for (ExchangeDtos.JsonExLedgerDto l : bundle.ledgers()) {
            BigDecimal ob = new BigDecimal(l.openingBalance());
            String signedOb = ob.signum() == 0
                ? "0.00"
                : ("DR".equals(l.openingSide()) ? "-" + l.openingBalance() : l.openingBalance());
            sb.append("        <TALLYMESSAGE xmlns:UDF=\"TallyUDF\">\n");
            sb.append("          <LEDGER NAME=\"").append(escapeXml(l.name())).append("\" ACTION=\"Create\">\n");
            sb.append("            <GUID>").append(escapeXml(l.guid())).append("</GUID>\n");
            sb.append("            <NAME>").append(escapeXml(l.name())).append("</NAME>\n");
            sb.append("            <PARENT>").append(escapeXml(nullToEmpty(l.groupName()))).append("</PARENT>\n");
            sb.append("            <ISBILLWISEON>").append(l.maintainBalancesBillByBill() ? "Yes" : "No")
                .append("</ISBILLWISEON>\n");
            sb.append("            <OPENINGBALANCE>").append(escapeXml(signedOb)).append("</OPENINGBALANCE>\n");
            if (l.gstin() != null && !l.gstin().isBlank()) {
                sb.append("            <PARTYGSTIN>").append(escapeXml(l.gstin())).append("</PARTYGSTIN>\n");
            }
            if (l.stateName() != null && !l.stateName().isBlank()) {
                sb.append("            <LEDSTATENAME>").append(escapeXml(l.stateName())).append("</LEDSTATENAME>\n");
            }
            sb.append("          </LEDGER>\n");
            sb.append("        </TALLYMESSAGE>\n");
        }

        for (ExchangeDtos.JsonExVoucherDto v : bundle.vouchers()) {
            sb.append("        <TALLYMESSAGE xmlns:UDF=\"TallyUDF\">\n");
            sb.append("          <VOUCHER REMOTEID=\"").append(escapeXml(v.guid()))
                .append("\" VCHTYPE=\"").append(escapeXml(v.voucherTypeName()))
                .append("\" ACTION=\"Create\">\n");
            sb.append("            <GUID>").append(escapeXml(v.guid())).append("</GUID>\n");
            sb.append("            <DATE>").append(v.voucherDate().format(COMPACT_DATE_FMT)).append("</DATE>\n");
            sb.append("            <EFFECTIVEDATE>").append(v.effectiveDate().format(COMPACT_DATE_FMT))
                .append("</EFFECTIVEDATE>\n");
            sb.append("            <VOUCHERTYPENAME>").append(escapeXml(v.voucherTypeName()))
                .append("</VOUCHERTYPENAME>\n");
            sb.append("            <VOUCHERNUMBER>").append(escapeXml(nullToEmpty(v.voucherNumber())))
                .append("</VOUCHERNUMBER>\n");
            sb.append("            <PERSISTEDVIEW>").append(escapeXml(nullToEmpty(v.persistedView())))
                .append("</PERSISTEDVIEW>\n");
            if (v.partyLedgerName() != null && !v.partyLedgerName().isBlank()) {
                sb.append("            <PARTYLEDGERNAME>").append(escapeXml(v.partyLedgerName()))
                    .append("</PARTYLEDGERNAME>\n");
            }
            if (v.supplierInvoiceNo() != null && !v.supplierInvoiceNo().isBlank()) {
                sb.append("            <REFERENCE>").append(escapeXml(v.supplierInvoiceNo())).append("</REFERENCE>\n");
            }
            if (v.narration() != null && !v.narration().isBlank()) {
                sb.append("            <NARRATION>").append(escapeXml(v.narration())).append("</NARRATION>\n");
            }
            sb.append("            <ISOPTIONAL>")
                .append("OPTIONAL".equals(v.postingNature()) ? "Yes" : "No")
                .append("</ISOPTIONAL>\n");

            for (ExchangeDtos.JsonExVoucherLineDto line : v.lines()) {
                boolean isDr = "DR".equals(line.side());
                String signedAmt = isDr ? "-" + line.amount() : line.amount();
                sb.append("            <ALLLEDGERENTRIES.LIST>\n");
                sb.append("              <LEDGERNAME>").append(escapeXml(line.ledgerName())).append("</LEDGERNAME>\n");
                sb.append("              <ISDEEMEDPOSITIVE>").append(isDr ? "Yes" : "No")
                    .append("</ISDEEMEDPOSITIVE>\n");
                sb.append("              <ISPARTYLEDGER>")
                    .append("PARTY".equals(line.lineRole()) ? "Yes" : "No")
                    .append("</ISPARTYLEDGER>\n");
                sb.append("              <AMOUNT>").append(escapeXml(signedAmt)).append("</AMOUNT>\n");
                for (ExchangeDtos.JsonExBillAllocationDto ba : line.billAllocations()) {
                    boolean bDr = "DR".equals(ba.side());
                    String bSigned = bDr ? "-" + ba.amount() : ba.amount();
                    sb.append("              <BILLALLOCATIONS.LIST>\n");
                    sb.append("                <NAME>").append(escapeXml(ba.billName())).append("</NAME>\n");
                    sb.append("                <BILLTYPE>").append(escapeXml(toWireBillType(ba.allocationType())))
                        .append("</BILLTYPE>\n");
                    sb.append("                <AMOUNT>").append(escapeXml(bSigned)).append("</AMOUNT>\n");
                    sb.append("              </BILLALLOCATIONS.LIST>\n");
                }
                sb.append("            </ALLLEDGERENTRIES.LIST>\n");
            }

            for (ExchangeDtos.JsonExInventoryLineDto inv : v.inventoryLines()) {
                boolean inward = "INWARD".equals(inv.movementDirection());
                String signedInvAmt = inward ? "-" + inv.amount() : inv.amount();
                sb.append("            <ALLINVENTORYENTRIES.LIST>\n");
                sb.append("              <STOCKITEMNAME>").append(escapeXml(inv.stockItemName()))
                    .append("</STOCKITEMNAME>\n");
                sb.append("              <ISDEEMEDPOSITIVE>").append(inward ? "Yes" : "No")
                    .append("</ISDEEMEDPOSITIVE>\n");
                sb.append("              <ACTUALQTY>").append(escapeXml(inv.actualQty())).append("</ACTUALQTY>\n");
                sb.append("              <BILLEDQTY>").append(escapeXml(inv.billedQty())).append("</BILLEDQTY>\n");
                sb.append("              <UOM>").append(escapeXml(nullToEmpty(inv.uomSymbol()))).append("</UOM>\n");
                sb.append("              <RATE>").append(escapeXml(inv.rate())).append("</RATE>\n");
                sb.append("              <AMOUNT>").append(escapeXml(signedInvAmt)).append("</AMOUNT>\n");
                sb.append("              <BATCHALLOCATIONS.LIST>\n");
                sb.append("                <GODOWNNAME>").append(escapeXml(nullToEmpty(inv.godownName())))
                    .append("</GODOWNNAME>\n");
                sb.append("                <BATCHNAME>").append(escapeXml(nullToEmpty(inv.batchName())))
                    .append("</BATCHNAME>\n");
                sb.append("                <ACTUALQTY>").append(escapeXml(inv.actualQty())).append("</ACTUALQTY>\n");
                sb.append("                <BILLEDQTY>").append(escapeXml(inv.billedQty())).append("</BILLEDQTY>\n");
                sb.append("                <AMOUNT>").append(escapeXml(signedInvAmt)).append("</AMOUNT>\n");
                sb.append("              </BATCHALLOCATIONS.LIST>\n");
                sb.append("            </ALLINVENTORYENTRIES.LIST>\n");
            }

            sb.append("          </VOUCHER>\n");
            sb.append("        </TALLYMESSAGE>\n");
        }

        sb.append("      </REQUESTDATA>\n");
        sb.append("    </IMPORTDATA>\n");
        sb.append("  </BODY>\n");
        sb.append("</ENVELOPE>\n");

        String xml = sb.toString();
        String shaHex = JcsCanonicalizer.toHex(jcsCanonicalizer.sha256(xml.getBytes(StandardCharsets.UTF_8)));
        int count = totalBundleCount(bundle);
        return new ExchangeDtos.ExportDataResultDto(
            "XML",
            "moneycraft-export.xml",
            "application/xml",
            xml,
            xml,
            count,
            shaHex
        );
    }

    public ExchangeDtos.ImportDataResultDto importXml(
        MoneyCraftPrincipal actor,
        UUID companyId,
        String rawXmlPayload,
        boolean dryRun
    ) {
        return importXml(actor, companyId, rawXmlPayload, dryRun, "MODIFY_WITH_NEW_DATA", false, null);
    }

    public ExchangeDtos.ImportDataResultDto importXml(
        MoneyCraftPrincipal actor,
        UUID companyId,
        String rawXmlPayload,
        boolean dryRun,
        String masterDuplicateRule,
        boolean overwriteVoucherByGuid,
        String exceptionBehavior
    ) {
        authorityGuard.assertWritable();
        CompanyMasterSequenceHelper.requireMasterWriteRole(rbacGuard, actor, companyId);

        if (rawXmlPayload == null || rawXmlPayload.isBlank()) {
            throw new MoneyCraftException(
                HttpStatus.BAD_REQUEST,
                "MC-EXG-XML-EMPTY",
                "Empty XML Payload",
                "Provide a non-empty <ENVELOPE> XML payload."
            );
        }

        int scale = sequenceHelper.readCompanyCurrencyMeta(companyId).currencyScale();
        String sanitizedXml = stripXmlControlCharacters(rawXmlPayload);
        Document doc = parseXmlSafely(sanitizedXml);
        ExchangeDtos.JsonExDataDto parsed = parseEnvelopeDomToBundle(doc, scale);
        return applyExchangeBundle(
            actor,
            companyId,
            parsed,
            "XML",
            "IMPORT_XML",
            "LEGACY_XML",
            dryRun,
            masterDuplicateRule,
            overwriteVoucherByGuid,
            exceptionBehavior
        );
    }

    // =========================================================================
    // 3. Rel 7.2 JSONEx Export & Import
    // =========================================================================

    public ExchangeDtos.JsonExExportResponseDto exportJsonEx(
        MoneyCraftPrincipal principal,
        UUID companyId,
        ExchangeDtos.ExportDataRequest request
    ) {
        rbacGuard.requireExportPermitted(principal, companyId);
        ExchangeDtos.JsonExHeaderDto header = new ExchangeDtos.JsonExHeaderDto(
            1,
            "Export",
            "Data",
            "MoneyCraft JSONEx"
        );
        ExchangeDtos.JsonExDataDto data = collectCompanyExchangeBundle(principal, companyId, request);
        Map<String, Object> canonicalEnvelope = new LinkedHashMap<>();
        canonicalEnvelope.put("header", header);
        canonicalEnvelope.put("data", data);
        String content = toJson(canonicalEnvelope);
        String shaHex = JcsCanonicalizer.toHex(jcsCanonicalizer.sha256(content.getBytes(StandardCharsets.UTF_8)));

        return new ExchangeDtos.JsonExExportResponseDto(
            header,
            data,
            "JSONEX",
            "moneycraft-rel72-jsonex.json",
            "application/json",
            content,
            totalBundleCount(data),
            shaHex
        );
    }

    public ExchangeDtos.ImportDataResultDto importJsonEx(
        MoneyCraftPrincipal actor,
        UUID companyId,
        ExchangeDtos.ImportDataRequest request
    ) {
        authorityGuard.assertWritable();
        CompanyMasterSequenceHelper.requireMasterWriteRole(rbacGuard, actor, companyId);

        if (request == null) {
            throw new MoneyCraftException(
                HttpStatus.BAD_REQUEST,
                "MC-EXG-JSONEX-EMPTY",
                "Empty JSONEx Payload",
                "Provide a Rel 7.2 JSONEx payload."
            );
        }

        ExchangeDtos.JsonExDataDto bundle = request.data();
        if (bundle == null) {
            String raw = request.content() != null && !request.content().isBlank()
                ? request.content()
                : request.rawJson();
            if (raw == null || raw.isBlank()) {
                throw new MoneyCraftException(
                    HttpStatus.BAD_REQUEST,
                    "MC-EXG-JSONEX-EMPTY",
                    "Empty JSONEx Content",
                    "Provide JSONEx 'data' object or 'content' string."
                );
            }
            try {
                JsonNode root = objectMapper.readTree(raw);
                JsonNode headerNode = root.get("header");
                if (headerNode != null && headerNode.has("version") && headerNode.get("version").asInt() < 1) {
                    throw new MoneyCraftException(
                        HttpStatus.UNPROCESSABLE_ENTITY,
                        "MC-EXG-JSONEX-VERSION",
                        "Unsupported JSONEx Version",
                        "JSONEx header.version must be >= 1."
                    );
                }
                JsonNode dataNode = root.has("data") ? root.get("data") : root;
                bundle = objectMapper.treeToValue(dataNode, ExchangeDtos.JsonExDataDto.class);
            } catch (JacksonException ex) {
                throw new MoneyCraftException(
                    HttpStatus.UNPROCESSABLE_ENTITY,
                    "MC-EXG-JSONEX-INVALID",
                    "Malformed JSONEx Payload",
                    "Failed to parse JSONEx payload: " + ex.getMessage()
                );
            }
        }

        int scale = sequenceHelper.readCompanyCurrencyMeta(companyId).currencyScale();
        validateBundleMoneyScale(bundle, scale);
        boolean dryRun = Boolean.TRUE.equals(request.dryRun());
        return applyExchangeBundle(
            actor,
            companyId,
            bundle,
            "JSONEX",
            "IMPORT_JSONEX",
            "LEGACY_JSONEX",
            dryRun,
            request.masterDuplicateRule(),
            Boolean.TRUE.equals(request.overwriteVoucherByGuid()),
            request.exceptionBehavior()
        );
    }

    // =========================================================================
    // 4. OpenXML Excel (.xlsx) Export & Import
    // =========================================================================

    public byte[] exportExcel(
        MoneyCraftPrincipal principal,
        UUID companyId,
        ExchangeDtos.ExportDataRequest request
    ) {
        rbacGuard.requireExportPermitted(principal, companyId);
        ExchangeDtos.JsonExDataDto bundle = collectCompanyExchangeBundle(principal, companyId, request);

        try (Workbook wb = new XSSFWorkbook(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            Sheet groupsSheet = wb.createSheet("Groups");
            writeRow(groupsSheet, 0, "GUID", "Name", "Parent", "Nature", "AffectsGrossProfit", "Subledger");
            int rIdx = 1;
            for (ExchangeDtos.JsonExGroupDto g : bundle.groups()) {
                writeRow(
                    groupsSheet, rIdx++, g.guid(), g.name(), nullToEmpty(g.parent()),
                    g.nature(), Boolean.toString(g.affectsGrossProfit()), Boolean.toString(g.behavesLikeSubledger())
                );
            }

            Sheet uomSheet = wb.createSheet("UOMs");
            writeRow(uomSheet, 0, "Symbol", "FormalName", "DecimalPlaces");
            rIdx = 1;
            for (ExchangeDtos.JsonExUomDto u : bundle.uoms()) {
                writeRow(uomSheet, rIdx++, u.symbol(), nullToEmpty(u.formalName()), Integer.toString(u.decimalPlaces()));
            }

            Sheet gdSheet = wb.createSheet("Godowns");
            writeRow(gdSheet, 0, "Name", "Parent");
            rIdx = 1;
            for (ExchangeDtos.JsonExGodownDto gd : bundle.godowns()) {
                writeRow(gdSheet, rIdx++, gd.name(), nullToEmpty(gd.parent()));
            }

            Sheet sgSheet = wb.createSheet("StockGroups");
            writeRow(sgSheet, 0, "Name", "Parent");
            rIdx = 1;
            for (ExchangeDtos.JsonExStockGroupDto sg : bundle.stockGroups()) {
                writeRow(sgSheet, rIdx++, sg.name(), nullToEmpty(sg.parent()));
            }

            Sheet siSheet = wb.createSheet("StockItems");
            writeRow(
                siSheet, 0, "GUID", "Name", "StockGroup", "BaseUom",
                "CostingMethod", "OpeningQty", "OpeningRate", "OpeningValue"
            );
            rIdx = 1;
            for (ExchangeDtos.JsonExStockItemDto si : bundle.stockItems()) {
                writeRow(
                    siSheet, rIdx++, si.guid(), si.name(), nullToEmpty(si.stockGroup()),
                    nullToEmpty(si.baseUom()), nullToEmpty(si.costingMethod()),
                    si.openingQty(), si.openingRate(), si.openingValue()
                );
            }

            Sheet ledSheet = wb.createSheet("Ledgers");
            writeRow(
                ledSheet, 0, "GUID", "Name", "GroupName", "OpeningBalance",
                "OpeningSide", "BillWise", "GSTIN", "StateName"
            );
            rIdx = 1;
            for (ExchangeDtos.JsonExLedgerDto l : bundle.ledgers()) {
                writeRow(
                    ledSheet, rIdx++, l.guid(), l.name(), nullToEmpty(l.groupName()),
                    l.openingBalance(), l.openingSide(), Boolean.toString(l.maintainBalancesBillByBill()),
                    nullToEmpty(l.gstin()), nullToEmpty(l.stateName())
                );
            }

            Sheet vchSheet = wb.createSheet("Vouchers");
            writeRow(
                vchSheet, 0, "GUID", "VoucherType", "VoucherNumber", "VoucherDate", "EffectiveDate",
                "PersistedView", "PostingNature", "PartyLedger", "Reference", "Narration"
            );
            Sheet lineSheet = wb.createSheet("VoucherLines");
            writeRow(
                lineSheet, 0, "VoucherGUID", "LineNo", "LineRole", "LedgerName", "Side", "Amount", "BillAllocationsJson"
            );
            Sheet invSheet = wb.createSheet("InventoryLines");
            writeRow(
                invSheet, 0, "VoucherGUID", "LineNo", "StockItemName", "Direction", "UomSymbol",
                "ActualQty", "BilledQty", "Rate", "Amount", "GodownName", "BatchName"
            );

            int vRow = 1;
            int lRow = 1;
            int iRow = 1;
            for (ExchangeDtos.JsonExVoucherDto v : bundle.vouchers()) {
                writeRow(
                    vchSheet, vRow++, v.guid(), v.voucherTypeName(), nullToEmpty(v.voucherNumber()),
                    v.voucherDate().toString(), v.effectiveDate().toString(),
                    nullToEmpty(v.persistedView()), nullToEmpty(v.postingNature()),
                    nullToEmpty(v.partyLedgerName()), nullToEmpty(v.supplierInvoiceNo()), nullToEmpty(v.narration())
                );
                for (ExchangeDtos.JsonExVoucherLineDto line : v.lines()) {
                    writeRow(
                        lineSheet, lRow++, v.guid(), Integer.toString(line.lineNo()),
                        nullToEmpty(line.lineRole()), line.ledgerName(), line.side(), line.amount(),
                        toJson(line.billAllocations())
                    );
                }
                for (ExchangeDtos.JsonExInventoryLineDto inv : v.inventoryLines()) {
                    writeRow(
                        invSheet, iRow++, v.guid(), Integer.toString(inv.lineNo()),
                        inv.stockItemName(), inv.movementDirection(), nullToEmpty(inv.uomSymbol()),
                        inv.actualQty(), inv.billedQty(), inv.rate(), inv.amount(),
                        nullToEmpty(inv.godownName()), nullToEmpty(inv.batchName())
                    );
                }
            }

            wb.write(out);
            return out.toByteArray();
        } catch (IOException ex) {
            throw new IllegalStateException("Failed to render Excel workbook", ex);
        }
    }

    public ExchangeDtos.ImportDataResultDto importExcelBytes(
        MoneyCraftPrincipal actor,
        UUID companyId,
        byte[] workbookBytes,
        UUID templateId,
        String targetType,
        boolean dryRun
    ) {
        return importExcelBytes(
            actor, companyId, workbookBytes, templateId, targetType, dryRun,
            "MODIFY_WITH_NEW_DATA", false, "STOP_AT_FIRST_EXCEPTION"
        );
    }

    public ExchangeDtos.ImportDataResultDto importExcelBytes(
        MoneyCraftPrincipal actor,
        UUID companyId,
        byte[] workbookBytes,
        UUID templateId,
        String targetType,
        boolean dryRun,
        String masterDuplicateRule,
        boolean overwriteVoucherByGuid,
        String exceptionBehavior
    ) {
        return importExcelBytes(
            actor,
            companyId,
            "upload.xlsx",
            workbookBytes,
            templateId,
            targetType,
            dryRun,
            masterDuplicateRule,
            overwriteVoucherByGuid,
            exceptionBehavior,
            false
        );
    }

    public ExchangeDtos.ImportDataResultDto importExcelBytes(
        MoneyCraftPrincipal actor,
        UUID companyId,
        String fileName,
        byte[] workbookBytes,
        UUID templateId,
        String targetType,
        boolean dryRun,
        String masterDuplicateRule,
        boolean overwriteVoucherByGuid,
        String exceptionBehavior,
        boolean cachedFormulaConsent
    ) {
        authorityGuard.assertWritable();
        CompanyMasterSequenceHelper.requireMasterWriteRole(rbacGuard, actor, companyId);

        if (workbookBytes == null || workbookBytes.length == 0) {
            throw new MoneyCraftException(
                HttpStatus.BAD_REQUEST,
                "MC-EXG-EXCEL-EMPTY",
                "Empty Excel Workbook",
                "Provide non-empty .xlsx workbook bytes."
            );
        }

        int scale = sequenceHelper.readCompanyCurrencyMeta(companyId).currencyScale();
        String safeFileName = (fileName == null || fileName.isBlank()) ? "upload.xlsx" : fileName.trim();
        SpreadsheetFormatParser.ParsedWorkbook parsedWorkbook = spreadsheetFormatParser.parse(
            safeFileName,
            null,
            workbookBytes,
            ','
        );

        assertSpreadsheetSafetyGuards(parsedWorkbook, cachedFormulaConsent);

        ExchangeDtos.JsonExDataDto bundle;
        if (templateId != null) {
            ExchangeDtos.ExchangeMappingTemplateDto tpl = requireTemplateById(companyId, templateId);
            bundle = parseMappedParsedWorkbook(parsedWorkbook, tpl, scale);
        } else if (findSheetByName(parsedWorkbook, "Ledgers") != null
            || findSheetByName(parsedWorkbook, "Vouchers") != null) {
            bundle = parseCanonicalMultiSheetParsedWorkbook(parsedWorkbook, scale);
        } else {
            if (parsedWorkbook.sheets().isEmpty()) {
                throw new MoneyCraftException(
                    HttpStatus.UNPROCESSABLE_ENTITY,
                    "MC-EXG-EXCEL-INVALID",
                    "Empty Workbook",
                    "Uploaded spreadsheet contains no sheets."
                );
            }
            ExchangeDtos.ExchangeMappingTemplateDto defaultTpl = new ExchangeDtos.ExchangeMappingTemplateDto(
                null, "Default", "Default", resolveTargetType(targetType, null), "VOUCHERS",
                parsedWorkbook.sheets().getFirst().name(), 1, Map.of(), Map.of(), "SKIP", true, 1L, null
            );
            bundle = parseMappedParsedWorkbook(parsedWorkbook, defaultTpl, scale);
        }

        validateBundleMoneyScale(bundle, scale);

        return applyExchangeBundle(
            actor,
            companyId,
            bundle,
            "EXCEL",
            "IMPORT_EXCEL",
            "EXCEL_MAPPED",
            dryRun,
            masterDuplicateRule,
            overwriteVoucherByGuid,
            exceptionBehavior
        );
    }

    public ExchangeDtos.ImportDataResultDto importExcelJsonRequest(
        MoneyCraftPrincipal actor,
        UUID companyId,
        ExchangeDtos.ImportDataRequest request
    ) {
        if (request == null) {
            throw new MoneyCraftException(
                HttpStatus.BAD_REQUEST,
                "MC-EXG-EXCEL-EMPTY",
                "Empty Excel Request",
                "Provide base64Content or excelBase64."
            );
        }
        String b64 = firstNonBlank(request.excelBase64(), request.base64Content(), request.content());
        if (b64 == null) {
            throw new MoneyCraftException(
                HttpStatus.BAD_REQUEST,
                "MC-EXG-EXCEL-EMPTY",
                "Missing Base64 Excel Payload",
                "Provide base64Content or excelBase64."
            );
        }
        int commaIdx = b64.indexOf(',');
        if (b64.startsWith("data:") && commaIdx > 0) {
            b64 = b64.substring(commaIdx + 1);
        }
        byte[] decoded;
        try {
            decoded = Base64.getMimeDecoder().decode(b64.trim());
        } catch (IllegalArgumentException ex) {
            throw new MoneyCraftException(
                HttpStatus.BAD_REQUEST,
                "MC-EXG-EXCEL-BASE64",
                "Invalid Base64 Excel Payload",
                "Failed to decode base64 .xlsx payload."
            );
        }
        return importExcelBytes(
            actor,
            companyId,
            firstNonBlank(request.fileName(), "upload.xlsx"),
            decoded,
            request.templateId(),
            request.targetType(),
            Boolean.TRUE.equals(request.dryRun()),
            request.masterDuplicateRule(),
            Boolean.TRUE.equals(request.overwriteVoucherByGuid()),
            request.exceptionBehavior(),
            Boolean.TRUE.equals(request.cachedFormulaConsent())
        );
    }

    // =========================================================================
    // 5. TallyPrime Gold ASCII (.csv), HTML Web-Publishing & Sample Excel Files
    // =========================================================================

    public ExchangeDtos.ExportDataResultDto exportAscii(
        MoneyCraftPrincipal principal,
        UUID companyId,
        ExchangeDtos.ExportDataRequest request
    ) {
        rbacGuard.requireExportPermitted(principal, companyId);
        ExchangeDtos.JsonExDataDto bundle = collectCompanyExchangeBundle(principal, companyId, request);
        String scope = request == null || request.entityScope() == null || request.entityScope().isBlank()
            ? "ALL"
            : request.entityScope().trim().toUpperCase(Locale.ROOT);
        boolean includeNarr = request == null || !Boolean.FALSE.equals(request.includeNarration());

        StringBuilder sb = new StringBuilder(8192);
        int recordCount = 0;
        if ("MASTERS".equals(scope) || "TRIAL_BALANCE".equals(scope)) {
            sb.append("RecordType,GUID,Name,GroupName,OpeningBalance,OpeningSide,BillWise,GSTIN,StateName\n");
            for (ExchangeDtos.JsonExLedgerDto l : bundle.ledgers()) {
                sb.append("LEDGER,")
                    .append(csvSafe(l.guid())).append(',')
                    .append(csvSafe(l.name())).append(',')
                    .append(csvSafe(l.groupName())).append(',')
                    .append(csvSafe(l.openingBalance())).append(',')
                    .append(csvSafe(l.openingSide())).append(',')
                    .append(l.maintainBalancesBillByBill() ? "Yes" : "No").append(',')
                    .append(csvSafe(l.gstin())).append(',')
                    .append(csvSafe(l.stateName())).append('\n');
                recordCount++;
            }
        } else if ("REMINDER_LETTERS".equals(scope) || "CONFIRMATION_OF_ACCOUNTS".equals(scope)) {
            sb.append("ReportType,PartyLedger,GroupName,OpeningBalance,OpeningSide,GSTIN,StateName\n");
            for (ExchangeDtos.JsonExLedgerDto l : bundle.ledgers()) {
                String grp = nullToEmpty(l.groupName()).toLowerCase(Locale.ROOT);
                if (grp.contains("debtor") || grp.contains("creditor") || l.maintainBalancesBillByBill()) {
                    sb.append(csvSafe(scope)).append(',')
                        .append(csvSafe(l.name())).append(',')
                        .append(csvSafe(l.groupName())).append(',')
                        .append(csvSafe(l.openingBalance())).append(',')
                        .append(csvSafe(l.openingSide())).append(',')
                        .append(csvSafe(l.gstin())).append(',')
                        .append(csvSafe(l.stateName())).append('\n');
                    recordCount++;
                }
            }
        } else {
            sb.append("RecordType,GUID,VoucherType,VoucherNumber,Date,LedgerName,Side,Amount,Narration\n");
            for (ExchangeDtos.JsonExLedgerDto l : bundle.ledgers()) {
                sb.append("LEDGER,")
                    .append(csvSafe(l.guid())).append(",,,")
                    .append(csvSafe(l.name())).append(',')
                    .append(csvSafe(l.openingSide())).append(',')
                    .append(csvSafe(l.openingBalance())).append(',')
                    .append(csvSafe(l.groupName())).append('\n');
                recordCount++;
            }
            for (ExchangeDtos.JsonExVoucherDto v : bundle.vouchers()) {
                String narr = includeNarr ? v.narration() : "";
                for (ExchangeDtos.JsonExVoucherLineDto line : v.lines()) {
                    sb.append("VOUCHER_LINE,")
                        .append(csvSafe(v.guid())).append(',')
                        .append(csvSafe(v.voucherTypeName())).append(',')
                        .append(csvSafe(v.voucherNumber())).append(',')
                        .append(v.voucherDate()).append(',')
                        .append(csvSafe(line.ledgerName())).append(',')
                        .append(csvSafe(line.side())).append(',')
                        .append(csvSafe(line.amount())).append(',')
                        .append(csvSafe(narr)).append('\n');
                }
                recordCount++;
            }
        }

        String csv = sb.toString();
        String shaHex = JcsCanonicalizer.toHex(jcsCanonicalizer.sha256(csv.getBytes(StandardCharsets.UTF_8)));
        return new ExchangeDtos.ExportDataResultDto(
            "ASCII",
            "moneycraft-export.csv",
            "text/csv",
            csv,
            csv,
            recordCount,
            shaHex
        );
    }

    public ExchangeDtos.ExportDataResultDto exportHtml(
        MoneyCraftPrincipal principal,
        UUID companyId,
        ExchangeDtos.ExportDataRequest request
    ) {
        rbacGuard.requireExportPermitted(principal, companyId);
        ExchangeDtos.JsonExDataDto bundle = collectCompanyExchangeBundle(principal, companyId, request);
        String companyName = queryCompanyName(companyId);
        String scope = request == null || request.entityScope() == null || request.entityScope().isBlank()
            ? "ALL"
            : request.entityScope().trim().toUpperCase(Locale.ROOT);
        boolean includeNarr = request == null || !Boolean.FALSE.equals(request.includeNarration());
        String signer = request == null ? null : request.digitalSignatureSignerName();

        StringBuilder sb = new StringBuilder(16384);
        sb.append("<!DOCTYPE html>\n<html lang=\"en\">\n<head>\n<meta charset=\"UTF-8\">\n");
        sb.append("<title>").append(escapeXml(companyName)).append(" — ").append(escapeXml(scope))
            .append(" Export</title>\n");
        sb.append("<style>")
            .append("body{font-family:'Manrope',sans-serif;color:#0F172A;margin:24px;}")
            .append("table{width:100%;border-collapse:collapse;margin-top:16px;}")
            .append("th,td{border:1px solid #CBD5E1;padding:6px 10px;text-align:left;font-size:13px;}")
            .append("th{background:#F1F5F9;font-weight:700;}")
            .append(".amt{text-align:right;font-variant-numeric:tabular-nums lining-nums;font-weight:600;}")
            .append(".code{font-family:'JetBrains Mono',monospace;}")
            .append("</style>\n</head>\n<body>\n");
        sb.append("<h1>").append(escapeXml(companyName)).append("</h1>\n");
        sb.append("<h2>Export Scope: ").append(escapeXml(scope)).append("</h2>\n");

        if (!bundle.ledgers().isEmpty()) {
            sb.append("<h3>Ledgers (").append(bundle.ledgers().size()).append(")</h3>\n");
            sb.append("<table><thead><tr><th>Ledger Name</th><th>Group</th><th>Side</th>")
                .append("<th class=\"amt\">Opening Balance</th><th>GSTIN</th></tr></thead><tbody>\n");
            for (ExchangeDtos.JsonExLedgerDto l : bundle.ledgers()) {
                sb.append("<tr><td>").append(escapeXml(l.name())).append("</td><td>")
                    .append(escapeXml(nullToEmpty(l.groupName()))).append("</td><td class=\"code\">")
                    .append(escapeXml(l.openingSide())).append("</td><td class=\"amt\">")
                    .append(escapeXml(l.openingBalance())).append("</td><td class=\"code\">")
                    .append(escapeXml(nullToEmpty(l.gstin()))).append("</td></tr>\n");
            }
            sb.append("</tbody></table>\n");
        }

        if (!bundle.vouchers().isEmpty()) {
            sb.append("<h3>Vouchers (").append(bundle.vouchers().size()).append(")</h3>\n");
            sb.append("<table><thead><tr><th>Date</th><th>Voucher Type</th><th>No.</th>")
                .append("<th>Particulars</th><th>Side</th><th class=\"amt\">Amount</th>")
                .append("<th>Narration</th></tr></thead><tbody>\n");
            for (ExchangeDtos.JsonExVoucherDto v : bundle.vouchers()) {
                String narr = includeNarr ? nullToEmpty(v.narration()) : "";
                for (ExchangeDtos.JsonExVoucherLineDto line : v.lines()) {
                    sb.append("<tr><td class=\"code\">").append(v.voucherDate()).append("</td><td>")
                        .append(escapeXml(v.voucherTypeName())).append("</td><td class=\"code\">")
                        .append(escapeXml(nullToEmpty(v.voucherNumber()))).append("</td><td>")
                        .append(escapeXml(line.ledgerName())).append("</td><td class=\"code\">")
                        .append(escapeXml(line.side())).append("</td><td class=\"amt\">")
                        .append(escapeXml(line.amount())).append("</td><td>")
                        .append(escapeXml(narr)).append("</td></tr>\n");
                }
            }
            sb.append("</tbody></table>\n");
        }

        if (signer != null && !signer.isBlank()) {
            sb.append("<footer style=\"margin-top:24px;padding:12px;border:1px solid #94A3B8;\">")
                .append("<strong>Digital Signature Block:</strong> Signed by ")
                .append(escapeXml(signer.trim()))
                .append("</footer>\n");
        }
        sb.append("</body>\n</html>\n");

        String html = sb.toString();
        String shaHex = JcsCanonicalizer.toHex(jcsCanonicalizer.sha256(html.getBytes(StandardCharsets.UTF_8)));
        return new ExchangeDtos.ExportDataResultDto(
            "HTML",
            "moneycraft-export.html",
            "text/html",
            html,
            html,
            totalBundleCount(bundle),
            shaHex
        );
    }

    public byte[] generateSampleExcel(
        MoneyCraftPrincipal principal,
        UUID companyId,
        String sampleType
    ) {
        rbacGuard.requireCompanyAccess(principal, companyId);
        String type = sampleType == null || sampleType.isBlank()
            ? "ALL"
            : sampleType.trim().toUpperCase(Locale.ROOT);

        try (Workbook wb = new XSSFWorkbook(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            boolean all = "ALL".equals(type);
            if (all || "ACCOUNTING_MASTERS".equals(type) || "LEDGERS".equals(type)) {
                Sheet groupsSheet = wb.createSheet("Groups");
                writeRow(groupsSheet, 0, "GUID", "Name", "Parent", "Nature", "AffectsGrossProfit", "Subledger");
                writeRow(
                    groupsSheet, 1, "sample-grp-01", "South Zone Debtors", "Sundry Debtors",
                    "ASSETS", "false", "true"
                );

                Sheet ledSheet = wb.createSheet("Ledgers");
                writeRow(
                    ledSheet, 0, "GUID", "Name", "GroupName", "OpeningBalance",
                    "OpeningSide", "BillWise", "GSTIN", "StateName"
                );
                writeRow(
                    ledSheet, 1, "sample-led-01", "Sample Customer A/c", "Sundry Debtors",
                    "15000.00", "DR", "true", "", "Tamil Nadu"
                );
                writeRow(
                    ledSheet, 2, "sample-led-02", "Sample Sales A/c", "Sales Accounts",
                    "0.00", "CR", "false", "", "Tamil Nadu"
                );
            }
            if (all || "INVENTORY_MASTERS".equals(type) || "STOCK_ITEMS".equals(type)) {
                Sheet uomSheet = wb.createSheet("UOMs");
                writeRow(uomSheet, 0, "Symbol", "FormalName", "DecimalPlaces");
                writeRow(uomSheet, 1, "NOS", "Numbers", "2");

                Sheet gdSheet = wb.createSheet("Godowns");
                writeRow(gdSheet, 0, "Name", "Parent");
                writeRow(gdSheet, 1, "Main Location", "");

                Sheet sgSheet = wb.createSheet("StockGroups");
                writeRow(sgSheet, 0, "Name", "Parent");
                writeRow(sgSheet, 1, "Finished Goods", "");

                Sheet siSheet = wb.createSheet("StockItems");
                writeRow(
                    siSheet, 0, "GUID", "Name", "StockGroup", "BaseUom",
                    "CostingMethod", "OpeningQty", "OpeningRate", "OpeningValue"
                );
                writeRow(
                    siSheet, 1, "sample-item-01", "Sample Widget 100", "Finished Goods",
                    "NOS", "FIFO", "10.00", "100.00", "1000.00"
                );
            }
            if (all || "ACCOUNTING_VOUCHERS".equals(type) || "ITEM_VOUCHERS".equals(type)) {
                Sheet vchSheet = wb.createSheet("Vouchers");
                writeRow(
                    vchSheet, 0, "GUID", "VoucherType", "VoucherNumber", "VoucherDate", "EffectiveDate",
                    "PersistedView", "PostingNature", "PartyLedger", "Reference", "Narration"
                );
                writeRow(
                    vchSheet, 1, "sample-vch-01", "Sales", "SAMPLE-001", "2026-04-01", "2026-04-01",
                    "AS_VOUCHER", "NORMAL", "Sample Customer A/c", "REF-001", "Sample sales entry"
                );

                Sheet lineSheet = wb.createSheet("VoucherLines");
                writeRow(
                    lineSheet, 0, "VoucherGUID", "LineNo", "LineRole",
                    "LedgerName", "Side", "Amount", "BillAllocationsJson"
                );
                writeRow(
                    lineSheet, 1, "sample-vch-01", "1", "PARTY",
                    "Sample Customer A/c", "DR", "5000.00", "[]"
                );
                writeRow(
                    lineSheet, 2, "sample-vch-01", "2", "LEDGER",
                    "Sample Sales A/c", "CR", "5000.00", "[]"
                );

                Sheet invSheet = wb.createSheet("InventoryLines");
                writeRow(
                    invSheet, 0, "VoucherGUID", "LineNo", "StockItemName", "Direction", "UomSymbol",
                    "ActualQty", "BilledQty", "Rate", "Amount", "GodownName", "BatchName"
                );
            }
            wb.write(out);
            return out.toByteArray();
        } catch (IOException ex) {
            throw new IllegalStateException("Failed to generate sample Excel workbook", ex);
        }
    }

    public static String csvSafe(String val) {
        if (val == null || val.isEmpty()) {
            return "";
        }
        int firstNonSpaceIdx = 0;
        while (firstNonSpaceIdx < val.length() && val.charAt(firstNonSpaceIdx) == ' ') {
            firstNonSpaceIdx++;
        }
        char rawFirst = val.charAt(0);
        char firstNonSpace = firstNonSpaceIdx < val.length() ? val.charAt(firstNonSpaceIdx) : rawFirst;
        boolean formulaTrigger = isCsvFormulaTrigger(rawFirst) || isCsvFormulaTrigger(firstNonSpace);

        String sanitized = val.replace("\r", " ").replace("\n", " ");
        if (formulaTrigger) {
            sanitized = "'" + sanitized;
        }
        if (sanitized.contains(",") || sanitized.contains("\"")) {
            return "\"" + sanitized.replace("\"", "\"\"") + "\"";
        }
        return sanitized;
    }

    private static boolean isCsvFormulaTrigger(char ch) {
        return ch == '=' || ch == '+' || ch == '-' || ch == '@' || ch == '\t' || ch == '\r';
    }

    // =========================================================================
    // Internal Bundle Export / Import Engine
    // =========================================================================

    private ExchangeDtos.JsonExDataDto collectCompanyExchangeBundle(
        MoneyCraftPrincipal principal,
        UUID companyId,
        ExchangeDtos.ExportDataRequest req
    ) {
        int scale = sequenceHelper.readCompanyCurrencyMeta(companyId).currencyScale();
        String scope = req == null || req.entityScope() == null || req.entityScope().isBlank()
            ? "ALL"
            : req.entityScope().trim().toUpperCase(Locale.ROOT);
        boolean includeMasters = !"VOUCHERS".equals(scope)
            || (req != null && Boolean.TRUE.equals(req.includeDependentMasters()));
        boolean includeVouchers = !"MASTERS".equals(scope);

        List<ExchangeDtos.JsonExGroupDto> groups = new ArrayList<>();
        List<ExchangeDtos.JsonExUomDto> uoms = new ArrayList<>();
        List<ExchangeDtos.JsonExGodownDto> godowns = new ArrayList<>();
        List<ExchangeDtos.JsonExStockGroupDto> stockGroups = new ArrayList<>();
        List<ExchangeDtos.JsonExStockItemDto> stockItems = new ArrayList<>();
        List<ExchangeDtos.JsonExLedgerDto> ledgers = new ArrayList<>();
        List<ExchangeDtos.JsonExVoucherDto> vouchers = new ArrayList<>();

        if (includeMasters) {
            groups.addAll(businessJdbcTemplate.query(
                """
                SELECT g.id, g.name, pg.name AS parent_name, g.nature,
                       g.affects_gross_profit, g.behaves_like_subledger
                  FROM mc_account_group g
                  LEFT JOIN mc_account_group pg
                    ON pg.company_id = g.company_id AND pg.id = g.parent_group_id
                 WHERE g.company_id = ?
                 ORDER BY g.depth_level ASC, g.sort_order ASC, lower(g.name) ASC
                """,
                (rs, rowNum) -> new ExchangeDtos.JsonExGroupDto(
                    rs.getObject("id", UUID.class).toString(),
                    rs.getString("name"),
                    rs.getString("parent_name"),
                    rs.getString("nature"),
                    rs.getBoolean("affects_gross_profit"),
                    rs.getBoolean("behaves_like_subledger")
                ),
                companyId
            ));

            for (InventoryMasterDtos.UomDto u : inventoryMasterService.listUoms(principal, companyId)) {
                uoms.add(new ExchangeDtos.JsonExUomDto(u.symbol(), u.formalName(), u.decimalPlaces()));
            }

            godowns.addAll(businessJdbcTemplate.query(
                """
                SELECT g.name, pg.name AS parent_name
                  FROM mc_godown g
                  LEFT JOIN mc_godown pg ON pg.company_id = g.company_id AND pg.id = g.parent_godown_id
                 WHERE g.company_id = ? AND g.active = true
                 ORDER BY g.depth_level ASC, lower(g.name) ASC
                """,
                (rs, rowNum) -> new ExchangeDtos.JsonExGodownDto(
                    rs.getString("name"),
                    rs.getString("parent_name")
                ),
                companyId
            ));

            for (InventoryMasterDtos.StockGroupDto sg : inventoryMasterService.listStockGroups(principal, companyId)) {
                stockGroups.add(new ExchangeDtos.JsonExStockGroupDto(sg.name(), sg.parentStockGroupName()));
            }

            for (InventoryMasterDtos.StockItemDto si : inventoryMasterService.listStockItems(
                principal, companyId, null, null
            )) {
                stockItems.add(new ExchangeDtos.JsonExStockItemDto(
                    si.id().toString(),
                    si.name(),
                    si.stockGroupName(),
                    si.baseUomSymbol(),
                    si.costingMethod(),
                    si.openingQty(),
                    si.openingRate(),
                    si.openingValue()
                ));
            }

            ledgers.addAll(businessJdbcTemplate.query(
                """
                SELECT l.id, l.name, g.name AS group_name, l.opening_balance, trim(l.opening_side) AS opening_side,
                       l.maintain_balances_bill_by_bill, l.gstin, l.state_name, l.tax_type, l.duty_head
                  FROM mc_ledger l
                  LEFT JOIN mc_account_group g ON g.company_id = l.company_id AND g.id = l.group_id
                 WHERE l.company_id = ? AND l.active = true
                 ORDER BY lower(l.name) ASC, l.id ASC
                """,
                (rs, rowNum) -> new ExchangeDtos.JsonExLedgerDto(
                    rs.getObject("id", UUID.class).toString(),
                    rs.getString("name"),
                    rs.getString("group_name"),
                    ExactMoneyValidator.formatExactScale(rs.getBigDecimal("opening_balance"), scale),
                    rs.getString("opening_side"),
                    rs.getBoolean("maintain_balances_bill_by_bill"),
                    rs.getString("gstin"),
                    rs.getString("state_name"),
                    rs.getString("tax_type"),
                    rs.getString("duty_head")
                ),
                companyId
            ));
        }

        if (includeVouchers) {
            List<Object> params = new ArrayList<>();
            params.add(companyId);
            StringBuilder where = new StringBuilder(
                "j.company_id = ? AND j.status IN ('POSTED', 'OPTIONAL')"
            );
            if (req != null && req.fromDate() != null) {
                where.append(" AND j.voucher_date >= ?");
                params.add(req.fromDate());
            }
            if (req != null && req.toDate() != null) {
                where.append(" AND j.voucher_date <= ?");
                params.add(req.toDate());
            }

            List<VoucherHeaderRow> journalIds = businessJdbcTemplate.query(
                "SELECT j.id, COALESCE(j.source_guid, j.id::text) AS guid FROM mc_journal j WHERE "
                    + where + " ORDER BY j.voucher_date ASC, j.master_seq_id ASC",
                (rs, rowNum) -> new VoucherHeaderRow(
                    rs.getObject("id", UUID.class),
                    rs.getString("guid")
                ),
                params.toArray()
            );

            for (VoucherHeaderRow jRow : journalIds) {
                VoucherDtos.VoucherDetailDto d = voucherService.getVoucher(principal, companyId, jRow.id());
                boolean includeNarr = req == null || !Boolean.FALSE.equals(req.includeNarration());
                boolean includeBills = req == null || !Boolean.FALSE.equals(req.includeBillWise());
                boolean includeInv = req == null || !Boolean.FALSE.equals(req.includeInventory());
                List<ExchangeDtos.JsonExVoucherLineDto> vLines = new ArrayList<>();
                for (VoucherDtos.VoucherLineDetailDto l : d.lines()) {
                    List<ExchangeDtos.JsonExBillAllocationDto> bList = new ArrayList<>();
                    if (includeBills) {
                        for (VoucherDtos.BillAllocationDto ba : l.billAllocations()) {
                            bList.add(new ExchangeDtos.JsonExBillAllocationDto(
                                ba.allocationType(), ba.billName(), ba.side(), ba.amount()
                            ));
                        }
                    }
                    vLines.add(new ExchangeDtos.JsonExVoucherLineDto(
                        l.lineNo(), l.lineRole(), l.ledgerName(), l.side(), l.amount(), bList
                    ));
                }

                List<ExchangeDtos.JsonExInventoryLineDto> iLines = new ArrayList<>();
                if (includeInv) {
                    int iSeq = 1;
                    for (VoucherDtos.VoucherInventoryLineDto inv : d.inventoryLines()) {
                        String gdName = null;
                        String batchName = null;
                        if (inv.batchAllocations() != null && !inv.batchAllocations().isEmpty()) {
                            gdName = inv.batchAllocations().getFirst().godownName();
                            batchName = inv.batchAllocations().getFirst().batchName();
                        }
                        iLines.add(new ExchangeDtos.JsonExInventoryLineDto(
                            inv.lineNo() == null ? iSeq : inv.lineNo(),
                            inv.stockItemName(),
                            inv.movementDirection(),
                            inv.uomSymbol(),
                            inv.actualQty(),
                            inv.billedQty(),
                            inv.rate(),
                            inv.amount(),
                            gdName,
                            batchName
                        ));
                        iSeq++;
                    }
                }

                vouchers.add(new ExchangeDtos.JsonExVoucherDto(
                    jRow.guid(),
                    d.voucherTypeName(),
                    d.voucherNumber(),
                    d.voucherDate(),
                    d.effectiveDate(),
                    d.persistedView(),
                    d.postingNature(),
                    d.partyLedgerName(),
                    d.supplierInvoiceNo(),
                    includeNarr ? d.narration() : null,
                    vLines,
                    iLines
                ));
            }
        }

        return new ExchangeDtos.JsonExDataDto(
            groups, uoms, godowns, stockGroups, stockItems, ledgers, vouchers
        );
    }

    private ExchangeDtos.ImportDataResultDto applyExchangeBundle(
        MoneyCraftPrincipal actor,
        UUID companyId,
        ExchangeDtos.JsonExDataDto bundle,
        String format,
        String journalOrigin,
        String jobType,
        boolean dryRun,
        String rawMasterDupRule,
        boolean overwriteVoucherByGuid,
        String rawExceptionBehavior
    ) {
        String masterDupRule = normalizeMasterDuplicateRule(rawMasterDupRule);
        String excBehavior = normalizeExceptionBehavior(rawExceptionBehavior);
        List<ExchangeDtos.JsonExGroupDto> groups = bundle.groups() == null ? List.of() : bundle.groups();
        List<ExchangeDtos.JsonExUomDto> uoms = bundle.uoms() == null ? List.of() : bundle.uoms();
        List<ExchangeDtos.JsonExGodownDto> godowns = bundle.godowns() == null ? List.of() : bundle.godowns();
        List<ExchangeDtos.JsonExStockGroupDto> stockGroups =
            bundle.stockGroups() == null ? List.of() : bundle.stockGroups();
        List<ExchangeDtos.JsonExStockItemDto> stockItems =
            bundle.stockItems() == null ? List.of() : bundle.stockItems();
        List<ExchangeDtos.JsonExLedgerDto> ledgers = bundle.ledgers() == null ? List.of() : bundle.ledgers();
        List<ExchangeDtos.JsonExVoucherDto> allVouchers = bundle.vouchers() == null ? List.of() : bundle.vouchers();

        int scale = sequenceHelper.readCompanyCurrencyMeta(companyId).currencyScale();
        BigDecimal totalDr = BigDecimal.ZERO.setScale(scale, RoundingMode.UNNECESSARY);
        BigDecimal totalCr = BigDecimal.ZERO.setScale(scale, RoundingMode.UNNECESSARY);
        List<ExchangeDtos.JsonExVoucherDto> vouchers = new ArrayList<>();
        UUID jobId = UUID.randomUUID();
        List<ExchangeDtos.ImportExceptionItemDto> recordedExceptions = new ArrayList<>();

        for (ExchangeDtos.JsonExVoucherDto v : allVouchers) {
            BigDecimal vDr = BigDecimal.ZERO.setScale(scale, RoundingMode.UNNECESSARY);
            BigDecimal vCr = BigDecimal.ZERO.setScale(scale, RoundingMode.UNNECESSARY);
            if (v.lines() != null) {
                for (ExchangeDtos.JsonExVoucherLineDto l : v.lines()) {
                    BigDecimal amt = ExactMoneyValidator.parseAndValidateExactScale(
                        l.amount(), scale, "voucherLine.amount"
                    );
                    if ("DR".equalsIgnoreCase(l.side())) {
                        vDr = vDr.add(amt);
                    } else {
                        vCr = vCr.add(amt);
                    }
                }
            }
            boolean vBalanced = vDr.compareTo(vCr) == 0 && (v.lines() == null || v.lines().isEmpty() || vDr.signum() > 0);
            if (!vBalanced) {
                if ("STOP_AT_FIRST_EXCEPTION".equals(excBehavior)) {
                    throw new MoneyCraftException(
                        HttpStatus.UNPROCESSABLE_ENTITY,
                        "MC-EXG-UNBALANCED-PAYLOAD",
                        "Unbalanced Exchange Payload",
                        "Imported voucher lines total DR " + vDr + " != total CR " + vCr + "."
                    );
                }
                if ("RECORD_EXCEPTIONS_AND_IMPORT".equals(excBehavior)) {
                    String excId = "exc-" + UUID.randomUUID();
                    String ident = firstNonBlank(v.voucherNumber(), v.guid(), "VOUCHER");
                    Map<String, Object> rawSnap = new LinkedHashMap<>();
                    rawSnap.put("voucherTypeName", v.voucherTypeName() == null ? "Journal" : v.voucherTypeName());
                    rawSnap.put(
                        "voucherDate",
                        (v.voucherDate() == null ? LocalDate.of(2025, 4, 1) : v.voucherDate()).toString()
                    );
                    rawSnap.put("voucherDr", vDr.toPlainString());
                    rawSnap.put("voucherCr", vCr.toPlainString());
                    rawSnap.put("narration", nullToEmpty(v.narration()));
                    recordedExceptions.add(new ExchangeDtos.ImportExceptionItemDto(
                        excId,
                        jobId,
                        "VOUCHER",
                        ident,
                        "MC-EXG-UNBALANCED-VOUCHER",
                        "Unbalanced voucher lines: DR " + vDr + " != CR " + vCr,
                        rawSnap,
                        false,
                        null,
                        Instant.now()
                    ));
                }
                continue;
            }
            totalDr = totalDr.add(vDr);
            totalCr = totalCr.add(vCr);
            vouchers.add(v);
        }

        if (dryRun) {
            return new ExchangeDtos.ImportDataResultDto(
                null,
                format,
                "DRY_RUN_VALIDATED",
                groups.size(),
                ledgers.size(),
                stockItems.size(),
                vouchers.size(),
                totalDr.toPlainString(),
                totalCr.toPlainString(),
                true,
                format + " dry-run validation succeeded with zero balance variance.",
                0,
                0,
                0,
                recordedExceptions.size(),
                recordedExceptions
            );
        }

        BigDecimal finalDr = totalDr;
        BigDecimal finalCr = totalCr;
        return businessTxTemplate.execute(tx -> {
            ensurePrincipalProjected(actor);
            String baseCurrency = sequenceHelper.readCompanyCurrencyMeta(companyId).baseCurrencyCode();

            if (!vouchers.isEmpty()) {
                LocalDate minD = vouchers.stream()
                    .map(ExchangeDtos.JsonExVoucherDto::voucherDate)
                    .filter(d -> d != null)
                    .min(Comparator.naturalOrder())
                    .orElse(LocalDate.of(2025, 4, 1));
                LocalDate maxD = vouchers.stream()
                    .map(ExchangeDtos.JsonExVoucherDto::voucherDate)
                    .filter(d -> d != null)
                    .max(Comparator.naturalOrder())
                    .orElse(minD);
                ensureFiscalYearsCoverRange(companyId, actor.principalId(), minD, maxD);
            }

            int createdGroups = upsertGroups(actor, companyId, groups);
            Map<String, UUID> uomMap = upsertUoms(actor, companyId, uoms);
            Map<String, UUID> gdMap = upsertGodowns(actor, companyId, godowns);
            Map<String, UUID> sgMap = upsertStockGroups(actor, companyId, stockGroups);

            Set<String> billWiseLedgerNames = new HashSet<>();
            for (ExchangeDtos.JsonExVoucherDto v : vouchers) {
                if (v.lines() != null) {
                    for (ExchangeDtos.JsonExVoucherLineDto l : v.lines()) {
                        if (l.billAllocations() != null && !l.billAllocations().isEmpty()) {
                            billWiseLedgerNames.add(l.ledgerName().trim().toLowerCase(Locale.ROOT));
                        }
                    }
                }
            }

            UpsertedLedgersResult ledgerRes = upsertLedgers(
                actor, companyId, scale, baseCurrency, ledgers, billWiseLedgerNames, masterDupRule
            );

            UUID salesLedger = ledgerRes.byLowerName().values().stream()
                .filter(r -> "INCOME".equals(r.nature()))
                .map(LedgerRef::id)
                .findFirst()
                .orElse(null);
            UUID purchaseLedger = ledgerRes.byLowerName().values().stream()
                .filter(r -> "EXPENSES".equals(r.nature()))
                .map(LedgerRef::id)
                .findFirst()
                .orElse(null);

            UpsertedItemsResult itemRes = upsertStockItems(
                actor, companyId, scale, stockItems, uomMap, sgMap,
                gdMap.get("main location"), salesLedger, purchaseLedger, masterDupRule
            );

            UpsertedVouchersResult vchRes = upsertVouchers(
                actor, companyId, scale, baseCurrency, journalOrigin,
                vouchers, ledgerRes.byLowerName(), itemRes.byLowerName(), uomMap, gdMap,
                overwriteVoucherByGuid
            );

            int totalRead = groups.size() + ledgers.size() + stockItems.size() + allVouchers.size();
            int validCount = totalRead - recordedExceptions.size();
            Map<String, Object> diagMap = new LinkedHashMap<>();
            diagMap.put("sourceCompanyName", format + " Exchange Import");
            diagMap.put("masterDuplicateRule", masterDupRule);
            diagMap.put("overwriteVoucherByGuid", overwriteVoucherByGuid);
            diagMap.put("exceptionBehavior", excBehavior);
            diagMap.put("exceptions", recordedExceptions);

            businessJdbcTemplate.update(
                """
                INSERT INTO mc_import_job (
                    id, company_id, job_type, status, total_records_read, valid_records_count,
                    error_records_count, diagnostics_json, initiated_by, committed_by, completed_at
                ) VALUES (?, ?, ?, 'COMMITTED', ?, ?, ?, ?::jsonb, ?, ?, clock_timestamp())
                """,
                jobId,
                companyId,
                jobType,
                totalRead,
                Math.max(0, validCount),
                recordedExceptions.size(),
                toJson(diagMap),
                actor.principalId(),
                actor.principalId()
            );

            auditChainService.appendCompanyEvent(
                companyId,
                actor.principalId(),
                actor.kind(),
                "EXCHANGE_IMPORT_" + format,
                "IMPORT_JOB",
                jobId.toString(),
                "SUCCESS",
                null,
                Map.of(
                    "groupsImported", createdGroups,
                    "ledgersImported", ledgerRes.touchedCount(),
                    "stockItemsImported", itemRes.createdCount(),
                    "vouchersImported", vchRes.importedCount(),
                    "vouchersUpdated", vchRes.updatedCount(),
                    "exceptionsRecorded", recordedExceptions.size()
                )
            );

            int totalMastersSkipped = ledgerRes.skippedCount() + itemRes.skippedCount();
            return new ExchangeDtos.ImportDataResultDto(
                jobId,
                format,
                "IMPORTED",
                createdGroups,
                ledgerRes.touchedCount(),
                itemRes.createdCount(),
                vchRes.importedCount(),
                finalDr.toPlainString(),
                finalCr.toPlainString(),
                true,
                format + " import committed with zero double-entry variance.",
                totalMastersSkipped,
                vchRes.updatedCount(),
                vchRes.skippedCount(),
                recordedExceptions.size(),
                recordedExceptions
            );
        });
    }

    private int upsertGroups(
        MoneyCraftPrincipal actor,
        UUID companyId,
        List<ExchangeDtos.JsonExGroupDto> groups
    ) {
        Map<String, ExistingGroup> byLower = loadGroupsMap(companyId);
        List<ExchangeDtos.JsonExGroupDto> pending = new ArrayList<>();
        for (ExchangeDtos.JsonExGroupDto g : groups) {
            if (g.name() != null && !g.name().isBlank()
                && !byLower.containsKey(g.name().trim().toLowerCase(Locale.ROOT))) {
                pending.add(g);
            }
        }
        int created = 0;
        int maxPasses = pending.size() + 2;
        for (int pass = 0; pass < maxPasses && !pending.isEmpty(); pass++) {
            List<ExchangeDtos.JsonExGroupDto> next = new ArrayList<>();
            for (ExchangeDtos.JsonExGroupDto g : pending) {
                String pKey = g.parent() == null ? "" : g.parent().trim().toLowerCase(Locale.ROOT);
                boolean root = pKey.isEmpty() || "primary".equals(pKey);
                ExistingGroup parent = root ? null : byLower.get(pKey);
                if (!root && parent == null && pass < maxPasses - 1) {
                    next.add(g);
                    continue;
                }
                String nature = parent != null
                    ? parent.nature()
                    : (g.nature() == null || g.nature().isBlank() ? "LIABILITIES" : g.nature());
                int depth = parent == null ? 0 : parent.depth() + 1;
                CompanyMasterSequenceHelper.AllocatedMasterSeq seq = sequenceHelper.allocateForCreate(companyId, true);
                UUID id = UUID.randomUUID();
                String clean = g.name().trim();
                businessJdbcTemplate.update(
                    """
                    INSERT INTO mc_account_group (
                        id, company_id, name, parent_group_id, nature,
                        affects_gross_profit, behaves_like_subledger,
                        depth_level, is_system_group, sort_order,
                        master_seq_id, alter_id, version_no
                    ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, false, 500, ?, ?, 1)
                    """,
                    id, companyId, clean, parent == null ? null : parent.id(), nature,
                    g.affectsGrossProfit(), g.behavesLikeSubledger(), (short) depth,
                    seq.masterSeqId(), seq.alterId()
                );
                byLower.put(clean.toLowerCase(Locale.ROOT), new ExistingGroup(id, clean, nature, depth));
                editLogSnapshotService.recordVersion(
                    companyId, "ACCOUNT_GROUP", id, seq.masterSeqId(), seq.alterId(), 1L,
                    "CREATE", actor.principalId(), actor.username(), clean, null, null,
                    Map.of("id", id.toString(), "name", clean, "nature", nature)
                );
                created++;
            }
            pending = next;
        }
        return created;
    }

    private Map<String, UUID> upsertUoms(
        MoneyCraftPrincipal actor,
        UUID companyId,
        List<ExchangeDtos.JsonExUomDto> uoms
    ) {
        Map<String, UUID> map = new HashMap<>();
        for (InventoryMasterDtos.UomDto existing : inventoryMasterService.listUoms(actor, companyId)) {
            map.put(existing.symbol().trim().toLowerCase(Locale.ROOT), existing.id());
        }
        for (ExchangeDtos.JsonExUomDto u : uoms) {
            if (u.symbol() == null || u.symbol().isBlank()) {
                continue;
            }
            String sym = u.symbol().trim();
            if (map.containsKey(sym.toLowerCase(Locale.ROOT))) {
                continue;
            }
            InventoryMasterDtos.UomDto created = inventoryMasterService.createUom(
                actor,
                companyId,
                new InventoryMasterDtos.UpsertUomRequest(
                    "SIMPLE",
                    sym,
                    u.formalName() == null || u.formalName().isBlank() ? sym : u.formalName().trim(),
                    null,
                    Math.max(0, Math.min(6, u.decimalPlaces())),
                    null,
                    null,
                    null,
                    true,
                    null
                )
            );
            map.put(sym.toLowerCase(Locale.ROOT), created.id());
        }
        return map;
    }

    private Map<String, UUID> upsertGodowns(
        MoneyCraftPrincipal actor,
        UUID companyId,
        List<ExchangeDtos.JsonExGodownDto> godowns
    ) {
        Map<String, UUID> map = new HashMap<>();
        businessJdbcTemplate.query(
            "SELECT id, name FROM mc_godown WHERE company_id = ?",
            (rs, rowNum) -> {
                map.put(rs.getString("name").trim().toLowerCase(Locale.ROOT), rs.getObject("id", UUID.class));
                return null;
            },
            companyId
        );
        for (ExchangeDtos.JsonExGodownDto gd : godowns) {
            if (gd.name() == null || gd.name().isBlank()) {
                continue;
            }
            String name = gd.name().trim();
            if (map.containsKey(name.toLowerCase(Locale.ROOT))) {
                continue;
            }
            UUID parentId = gd.parent() == null ? null : map.get(gd.parent().trim().toLowerCase(Locale.ROOT));
            InventoryMasterDtos.GodownDto created = inventoryMasterService.createGodown(
                actor, companyId,
                new InventoryMasterDtos.UpsertGodownRequest(name, null, parentId, null, true, false, false, true, null)
            );
            map.put(name.toLowerCase(Locale.ROOT), created.id());
        }
        return map;
    }

    private Map<String, UUID> upsertStockGroups(
        MoneyCraftPrincipal actor,
        UUID companyId,
        List<ExchangeDtos.JsonExStockGroupDto> stockGroups
    ) {
        Map<String, UUID> map = new HashMap<>();
        for (InventoryMasterDtos.StockGroupDto sg : inventoryMasterService.listStockGroups(actor, companyId)) {
            map.put(sg.name().trim().toLowerCase(Locale.ROOT), sg.id());
        }
        for (ExchangeDtos.JsonExStockGroupDto sg : stockGroups) {
            if (sg.name() == null || sg.name().isBlank()) {
                continue;
            }
            String name = sg.name().trim();
            if (map.containsKey(name.toLowerCase(Locale.ROOT))) {
                continue;
            }
            UUID parentId = sg.parent() == null ? null : map.get(sg.parent().trim().toLowerCase(Locale.ROOT));
            InventoryMasterDtos.StockGroupDto created = inventoryMasterService.createStockGroup(
                actor, companyId,
                new InventoryMasterDtos.UpsertStockGroupRequest(name, null, parentId, true, null, null, null, true, null)
            );
            map.put(name.toLowerCase(Locale.ROOT), created.id());
        }
        return map;
    }

    private UpsertedLedgersResult upsertLedgers(
        MoneyCraftPrincipal actor,
        UUID companyId,
        int scale,
        String baseCurrency,
        List<ExchangeDtos.JsonExLedgerDto> ledgers,
        Set<String> billWiseLedgerNames,
        String masterDupRule
    ) {
        Map<String, ExistingGroup> groups = loadGroupsMap(companyId);
        Map<String, LedgerRef> byLower = loadLedgersMap(companyId);
        int touched = 0;
        int skipped = 0;

        for (ExchangeDtos.JsonExLedgerDto l : ledgers) {
            if (l.name() == null || l.name().isBlank()) {
                continue;
            }
            String clean = l.name().trim();
            String lower = clean.toLowerCase(Locale.ROOT);
            BigDecimal ob = l.openingBalance() == null || l.openingBalance().isBlank()
                ? BigDecimal.ZERO.setScale(scale, RoundingMode.UNNECESSARY)
                : ExactMoneyValidator.parseAndValidateExactScale(l.openingBalance(), scale, "openingBalance");
            String side = "DR".equalsIgnoreCase(l.openingSide()) ? "DR" : "CR";
            boolean billWise = l.maintainBalancesBillByBill() || billWiseLedgerNames.contains(lower);
            String gstin = sanitizeOptionalGstin(l.gstin());
            String stateName = l.stateName() == null || l.stateName().isBlank() ? null : l.stateName().trim();

            LedgerRef existing = byLower.get(lower);
            if (existing != null) {
                if ("IGNORE_DUPLICATES".equals(masterDupRule)) {
                    skipped++;
                    continue;
                }
                BigDecimal targetOb = ob;
                String targetSide = side;
                if ("COMBINE_OPENING_BALANCES".equals(masterDupRule)) {
                    ExistingLedgerBalance curBal = queryExistingLedgerBalance(companyId, existing.id(), scale);
                    BigDecimal curSigned = "DR".equals(curBal.side()) ? curBal.balance().negate() : curBal.balance();
                    BigDecimal impSigned = "DR".equals(side) ? ob.negate() : ob;
                    BigDecimal netSigned = curSigned.add(impSigned);
                    targetOb = netSigned.abs().setScale(scale, RoundingMode.UNNECESSARY);
                    targetSide = netSigned.signum() <= 0 ? "DR" : "CR";
                }
                CompanyMasterSequenceHelper.AllocatedMasterSeq altSeq =
                    sequenceHelper.allocateForAlterOrDelete(companyId, true);
                businessJdbcTemplate.update(
                    """
                    UPDATE mc_ledger
                       SET opening_balance = ?,
                           opening_side = ?,
                           maintain_balances_bill_by_bill = maintain_balances_bill_by_bill OR ?,
                           gstin = COALESCE(?, gstin),
                           state_name = COALESCE(?, state_name),
                           alter_id = ?,
                           version_no = version_no + 1,
                           updated_at = clock_timestamp()
                     WHERE company_id = ? AND id = ?
                    """,
                    targetOb, targetSide, billWise, gstin, stateName, altSeq.alterId(), companyId, existing.id()
                );
                Long verNo = businessJdbcTemplate.queryForObject(
                    "SELECT version_no FROM mc_ledger WHERE company_id = ? AND id = ?",
                    Long.class,
                    companyId,
                    existing.id()
                );
                Long masterSeq = businessJdbcTemplate.queryForObject(
                    "SELECT master_seq_id FROM mc_ledger WHERE company_id = ? AND id = ?",
                    Long.class,
                    companyId,
                    existing.id()
                );
                editLogSnapshotService.recordVersion(
                    companyId, "LEDGER", existing.id(),
                    masterSeq == null ? 1L : masterSeq,
                    altSeq.alterId(),
                    verNo == null ? 2L : verNo,
                    "ALTER", actor.principalId(), actor.username(), existing.name(), null, null,
                    Map.of(
                        "id", existing.id().toString(),
                        "name", existing.name(),
                        "openingBalance", targetOb.toPlainString(),
                        "openingSide", targetSide,
                        "duplicateRule", masterDupRule
                    )
                );
                byLower.put(lower, new LedgerRef(existing.id(), existing.name(), existing.nature(),
                    existing.billWise() || billWise));
                touched++;
                continue;
            }

            boolean isPnl = "profit & loss a/c".equals(lower);
            ExistingGroup pg = isPnl ? null : resolveGroup(l.groupName(), groups);
            UUID groupId = pg == null ? null : pg.id();
            String nature = pg == null ? "LIABILITIES" : pg.nature();
            String taxType = l.taxType() != null && !l.taxType().isBlank() ? l.taxType() : "NONE";
            String dutyHead = l.dutyHead() != null && !l.dutyHead().isBlank() ? l.dutyHead() : null;

            CompanyMasterSequenceHelper.AllocatedMasterSeq seq = sequenceHelper.allocateForCreate(companyId, true);
            UUID id = UUID.randomUUID();
            businessJdbcTemplate.update(
                """
                INSERT INTO mc_ledger (
                    id, company_id, name, group_id, opening_balance, opening_side, currency_code,
                    maintain_balances_bill_by_bill, credit_limit, inventory_values_affected,
                    cost_centres_applicable, tax_type, duty_head, gst_applicability, appropriate_for,
                    party_registration_type, gstin, state_name,
                    is_system_ledger, active, master_seq_id, alter_id, version_no, created_by
                ) VALUES (
                    ?, ?, ?, ?, ?, ?, ?,
                    ?, 0, false,
                    false, ?, ?, 'NOT_APPLICABLE', 'NONE',
                    ?, ?, ?,
                    false, true, ?, ?, 1, ?
                )
                """,
                id, companyId, clean, groupId, ob, side, baseCurrency,
                billWise, taxType, dutyHead, gstin != null ? "REGULAR" : "UNKNOWN", gstin, stateName,
                seq.masterSeqId(), seq.alterId(), actor.principalId()
            );
            byLower.put(lower, new LedgerRef(id, clean, nature, billWise));
            editLogSnapshotService.recordVersion(
                companyId, "LEDGER", id, seq.masterSeqId(), seq.alterId(), 1L,
                "CREATE", actor.principalId(), actor.username(), clean, null, null,
                Map.of("id", id.toString(), "name", clean, "openingBalance", ob.toPlainString(), "openingSide", side)
            );
            touched++;
        }
        return new UpsertedLedgersResult(byLower, touched, skipped);
    }

    private UpsertedItemsResult upsertStockItems(
        MoneyCraftPrincipal actor,
        UUID companyId,
        int scale,
        List<ExchangeDtos.JsonExStockItemDto> items,
        Map<String, UUID> uomMap,
        Map<String, UUID> sgMap,
        UUID mainGodownId,
        UUID salesLedger,
        UUID purchaseLedger,
        String masterDupRule
    ) {
        Map<String, ItemRef> map = new HashMap<>();
        Map<String, InventoryMasterDtos.StockItemDto> existingDtos = new HashMap<>();
        for (InventoryMasterDtos.StockItemDto existing : inventoryMasterService.listStockItems(
            actor, companyId, null, null
        )) {
            String key = existing.name().trim().toLowerCase(Locale.ROOT);
            map.put(key, new ItemRef(existing.id(), existing.name(), existing.baseUomId()));
            existingDtos.put(key, existing);
        }
        int createdCount = 0;
        int skippedCount = 0;
        for (ExchangeDtos.JsonExStockItemDto si : items) {
            if (si.name() == null || si.name().isBlank()) {
                continue;
            }
            String clean = si.name().trim();
            String lower = clean.toLowerCase(Locale.ROOT);
            String openQty = si.openingQty() == null || si.openingQty().isBlank() ? "0" : si.openingQty();
            String openVal = si.openingValue() == null || si.openingValue().isBlank()
                ? ExactMoneyValidator.formatExactScale(BigDecimal.ZERO, scale)
                : si.openingValue();
            BigDecimal qDec = new BigDecimal(openQty).abs();
            BigDecimal vDec = new BigDecimal(openVal).abs().setScale(scale, RoundingMode.HALF_UP);
            String openRate = si.openingRate() != null && !si.openingRate().isBlank()
                ? si.openingRate()
                : (qDec.signum() > 0 ? vDec.divide(qDec, 6, RoundingMode.HALF_UP).toPlainString() : "0");

            if (map.containsKey(lower)) {
                if ("IGNORE_DUPLICATES".equals(masterDupRule)) {
                    skippedCount++;
                    continue;
                }
                InventoryMasterDtos.StockItemDto curItem = existingDtos.get(lower);
                BigDecimal targetQty = qDec;
                BigDecimal targetVal = vDec;
                if ("COMBINE_OPENING_BALANCES".equals(masterDupRule) && curItem != null) {
                    BigDecimal curQ = curItem.openingQty() == null
                        ? BigDecimal.ZERO
                        : new BigDecimal(curItem.openingQty()).abs();
                    BigDecimal curV = curItem.openingValue() == null
                        ? BigDecimal.ZERO
                        : new BigDecimal(curItem.openingValue()).abs();
                    targetQty = curQ.add(qDec);
                    targetVal = curV.add(vDec).setScale(scale, RoundingMode.HALF_UP);
                }
                BigDecimal targetRate = targetQty.signum() > 0
                    ? targetVal.divide(targetQty, scale, RoundingMode.HALF_UP)
                    : BigDecimal.ZERO.setScale(scale, RoundingMode.UNNECESSARY);
                CompanyMasterSequenceHelper.AllocatedMasterSeq altSeq =
                    sequenceHelper.allocateForAlterOrDelete(companyId, true);
                UUID itemId = map.get(lower).id();
                businessJdbcTemplate.update(
                    """
                    UPDATE mc_stock_item
                       SET opening_qty = ?,
                           opening_rate = ?,
                           opening_value = ?,
                           alter_id = ?,
                           version_no = version_no + 1,
                           updated_at = clock_timestamp()
                     WHERE company_id = ? AND id = ?
                    """,
                    targetQty, targetRate, targetVal, altSeq.alterId(), companyId, itemId
                );
                Long verNo = businessJdbcTemplate.queryForObject(
                    "SELECT version_no FROM mc_stock_item WHERE company_id = ? AND id = ?",
                    Long.class,
                    companyId,
                    itemId
                );
                Long masterSeq = businessJdbcTemplate.queryForObject(
                    "SELECT master_seq_id FROM mc_stock_item WHERE company_id = ? AND id = ?",
                    Long.class,
                    companyId,
                    itemId
                );
                editLogSnapshotService.recordVersion(
                    companyId, "STOCK_ITEM", itemId,
                    masterSeq == null ? 1L : masterSeq,
                    altSeq.alterId(),
                    verNo == null ? 2L : verNo,
                    "ALTER", actor.principalId(), actor.username(), clean, null, null,
                    Map.of(
                        "id", itemId.toString(),
                        "name", clean,
                        "openingQty", targetQty.toPlainString(),
                        "openingValue", targetVal.toPlainString(),
                        "duplicateRule", masterDupRule
                    )
                );
                createdCount++;
                continue;
            }
            String sym = si.baseUom() == null || si.baseUom().isBlank() ? "Nos" : si.baseUom().trim();
            UUID uomId = uomMap.get(sym.toLowerCase(Locale.ROOT));
            if (uomId == null) {
                InventoryMasterDtos.UomDto createdUom = inventoryMasterService.createUom(
                    actor, companyId,
                    new InventoryMasterDtos.UpsertUomRequest("SIMPLE", sym, sym, null, 2, null, null, null, true, null)
                );
                uomId = createdUom.id();
                uomMap.put(sym.toLowerCase(Locale.ROOT), uomId);
            }
            UUID sgId = si.stockGroup() == null ? null : sgMap.get(si.stockGroup().trim().toLowerCase(Locale.ROOT));

            InventoryMasterDtos.StockItemDto created = inventoryMasterService.createStockItem(
                actor,
                companyId,
                new InventoryMasterDtos.UpsertStockItemRequest(
                    clean, null, null, null, sgId, null, uomId, null, null, null,
                    false, false, false, mapCosting(si.costingMethod()), "AVG_PRICE", null, null,
                    qDec.toPlainString(), openRate, vDec.toPlainString(), mainGodownId, "Primary Batch",
                    null, null, "APPLICABLE", "GOODS", null, null, null, null, false, null,
                    salesLedger, purchaseLedger, true, null
                )
            );
            map.put(lower, new ItemRef(created.id(), clean, uomId));
            createdCount++;
        }
        return new UpsertedItemsResult(map, createdCount, skippedCount);
    }

    private UpsertedVouchersResult upsertVouchers(
        MoneyCraftPrincipal actor,
        UUID companyId,
        int scale,
        String baseCurrency,
        String origin,
        List<ExchangeDtos.JsonExVoucherDto> vouchers,
        Map<String, LedgerRef> ledgers,
        Map<String, ItemRef> items,
        Map<String, UUID> uoms,
        Map<String, UUID> godowns,
        boolean overwriteVoucherByGuid
    ) {
        businessJdbcTemplate.update(
            "UPDATE mc_voucher_type SET prevent_duplicate_numbers = false WHERE company_id = ?",
            companyId
        );

        List<ExchangeDtos.JsonExVoucherDto> sorted = new ArrayList<>(vouchers);
        sorted.sort(
            Comparator.comparing((ExchangeDtos.JsonExVoucherDto v) ->
                v.voucherDate() == null ? LocalDate.of(2025, 4, 1) : v.voucherDate()
            ).thenComparing(DataExchangeService::hasAgstRef)
        );

        UUID mainGodownId = godowns.get("main location");
        int imported = 0;
        int updated = 0;
        int skipped = 0;

        for (ExchangeDtos.JsonExVoucherDto v : sorted) {
            ExistingJournalMeta existingJournal = (v.guid() != null && !v.guid().isBlank())
                ? findJournalBySourceGuid(companyId, v.guid().trim())
                : null;
            if (existingJournal != null && !overwriteVoucherByGuid) {
                skipped++;
                continue;
            }
            if (v.lines() == null || v.lines().isEmpty()) {
                continue;
            }
            LocalDate vDate = v.voucherDate() == null ? LocalDate.of(2025, 4, 1) : v.voucherDate();
            LocalDate effDate = v.effectiveDate() == null ? vDate : v.effectiveDate();

            UUID partyLedgerId = null;
            if (v.partyLedgerName() != null && !v.partyLedgerName().isBlank()) {
                LedgerRef p = ledgers.get(v.partyLedgerName().trim().toLowerCase(Locale.ROOT));
                if (p != null) {
                    partyLedgerId = p.id();
                }
            }

            List<VoucherDtos.VoucherLineRequest> reqLines = new ArrayList<>();
            UUID fallbackAccLedgerId = null;
            int lineSeq = 1;
            for (ExchangeDtos.JsonExVoucherLineDto l : v.lines()) {
                LedgerRef lRef = ensureLedger(actor, companyId, baseCurrency, l.ledgerName().trim(), ledgers);
                String side = "DR".equalsIgnoreCase(l.side()) ? "DR" : "CR";
                BigDecimal amt = ExactMoneyValidator.parseAndValidateExactScale(l.amount(), scale, "amount");
                if (amt.signum() == 0) {
                    continue;
                }
                String amtStr = ExactMoneyValidator.formatExactScale(amt, scale);
                if ("INCOME".equals(lRef.nature()) || "EXPENSES".equals(lRef.nature())) {
                    fallbackAccLedgerId = lRef.id();
                }
                if (partyLedgerId == null && "PARTY".equalsIgnoreCase(l.lineRole())) {
                    partyLedgerId = lRef.id();
                }

                List<VoucherDtos.BillAllocationDto> bAllocs = new ArrayList<>();
                BigDecimal bSum = BigDecimal.ZERO;
                if (l.billAllocations() != null) {
                    for (ExchangeDtos.JsonExBillAllocationDto ba : l.billAllocations()) {
                        if (ba.billName() == null || ba.billName().isBlank()) {
                            continue;
                        }
                        BigDecimal bAmt = ExactMoneyValidator.parseAndValidateExactScale(
                            ba.amount(), scale, "billAmount"
                        );
                        if (bAmt.signum() == 0) {
                            continue;
                        }
                        String bSide = "DR".equalsIgnoreCase(ba.side()) ? "DR" : "CR";
                        String bType = normalizeBillAllocType(ba.allocationType());
                        bAllocs.add(new VoucherDtos.BillAllocationDto(
                            null, bType, ba.billName().trim(), null, null, bSide,
                            ExactMoneyValidator.formatExactScale(bAmt, scale),
                            null, null, null, null, "AGST_REF".equals(bType)
                        ));
                        bSum = bSum.add(bSide.equals(side) ? bAmt : bAmt.negate());
                    }
                }
                if (lRef.billWise() && bAllocs.isEmpty()) {
                    bAllocs.add(new VoucherDtos.BillAllocationDto(
                        null, "ON_ACCOUNT", "On Account", null, null, side, amtStr,
                        null, null, null, null, true
                    ));
                } else if (!bAllocs.isEmpty() && bSum.compareTo(amt) != 0) {
                    BigDecimal diff = amt.subtract(bSum);
                    String diffSide = diff.signum() >= 0 ? side : ("DR".equals(side) ? "CR" : "DR");
                    bAllocs.add(new VoucherDtos.BillAllocationDto(
                        null, "ON_ACCOUNT", "On Account", null, null, diffSide,
                        ExactMoneyValidator.formatExactScale(diff.abs(), scale),
                        null, null, null, null, true
                    ));
                }

                String role = (partyLedgerId != null && partyLedgerId.equals(lRef.id())) ? "PARTY" : "LEDGER";
                reqLines.add(new VoucherDtos.VoucherLineRequest(
                    lineSeq++, role, lRef.id(), side, amtStr,
                    null, null, null, null, null, false, null, null,
                    bAllocs, List.of(), List.of()
                ));
            }

            List<VoucherDtos.VoucherInventoryLineDto> invLines = new ArrayList<>();
            int invSeq = 1;
            if (v.inventoryLines() != null) {
                for (ExchangeDtos.JsonExInventoryLineDto inv : v.inventoryLines()) {
                    if (inv.stockItemName() == null || inv.stockItemName().isBlank()) {
                        continue;
                    }
                    ItemRef itemRef = items.get(inv.stockItemName().trim().toLowerCase(Locale.ROOT));
                    if (itemRef == null) {
                        continue;
                    }
                    UUID uomId = inv.uomSymbol() == null || inv.uomSymbol().isBlank()
                        ? itemRef.baseUomId()
                        : uoms.getOrDefault(inv.uomSymbol().trim().toLowerCase(Locale.ROOT), itemRef.baseUomId());
                    UUID gdId = inv.godownName() == null || inv.godownName().isBlank()
                        ? mainGodownId
                        : godowns.getOrDefault(inv.godownName().trim().toLowerCase(Locale.ROOT), mainGodownId);
                    String bName = inv.batchName() == null || inv.batchName().isBlank()
                        ? "Primary Batch"
                        : inv.batchName().trim();

                    VoucherDtos.BatchAllocationDto bDto = new VoucherDtos.BatchAllocationDto(
                        null, gdId, null, null, bName, inv.actualQty(), inv.billedQty(),
                        inv.rate(), inv.amount(), null, null, true
                    );
                    invLines.add(new VoucherDtos.VoucherInventoryLineDto(
                        null, invSeq++, fallbackAccLedgerId, itemRef.id(), itemRef.name(),
                        inv.movementDirection(), uomId, null, inv.actualQty(), inv.billedQty(),
                        inv.rate(), "0", inv.amount(), null, null, null, null, true, List.of(bDto)
                    ));
                }
            }

            String view = invLines.isEmpty() ? "AS_VOUCHER" : "ITEM_INVOICE";
            String nature = "OPTIONAL".equalsIgnoreCase(v.postingNature()) ? "OPTIONAL" : "NORMAL";
            String vtName = resolveVoucherTypeName(companyId, v.voucherTypeName());

            VoucherDtos.UpsertVoucherRequest upsertReq = new VoucherDtos.UpsertVoucherRequest(
                null, vtName, null,
                v.voucherNumber() == null || v.voucherNumber().isBlank() ? null : v.voucherNumber().trim(),
                vDate, effDate, null, view, nature, "POST",
                v.supplierInvoiceNo(), null, partyLedgerId, fallbackAccLedgerId,
                null, null, null, null, null, false, null, baseCurrency, "1",
                v.narration(), v.guid(), existingJournal == null ? null : existingJournal.versionNo(),
                reqLines, invLines
            );

            if (existingJournal != null) {
                voucherService.updateVoucher(
                    actor,
                    companyId,
                    existingJournal.id(),
                    "\"v" + existingJournal.versionNo() + "\"",
                    upsertReq
                );
                updated++;
            } else {
                voucherService.createImportedVoucher(
                    actor,
                    companyId,
                    upsertReq,
                    origin,
                    "CREATE"
                );
                imported++;
            }
        }
        return new UpsertedVouchersResult(imported, updated, skipped);
    }

    // =========================================================================
    // 6. Import Exception Resolution & Client/Server Data Synchronization
    // =========================================================================

    public List<ExchangeDtos.ImportExceptionItemDto> listImportExceptions(
        MoneyCraftPrincipal principal,
        UUID companyId
    ) {
        rbacGuard.requireCompanyAccess(principal, companyId);
        List<String> diagRows = businessJdbcTemplate.query(
            """
            SELECT diagnostics_json::text
              FROM mc_import_job
             WHERE company_id = ? AND error_records_count > 0
             ORDER BY started_at DESC, id DESC
            """,
            (rs, rowNum) -> rs.getString(1),
            companyId
        );
        List<ExchangeDtos.ImportExceptionItemDto> items = new ArrayList<>();
        for (String json : diagRows) {
            items.addAll(parseExceptionsFromDiagnostics(json));
        }
        return items;
    }

    public ExchangeDtos.ImportExceptionItemDto resolveImportException(
        MoneyCraftPrincipal actor,
        UUID companyId,
        String exceptionId,
        ExchangeDtos.ResolveImportExceptionRequest request
    ) {
        authorityGuard.assertWritable();
        CompanyMasterSequenceHelper.requireMasterWriteRole(rbacGuard, actor, companyId);
        if (exceptionId == null || exceptionId.isBlank() || request == null) {
            throw new MoneyCraftException(
                HttpStatus.BAD_REQUEST,
                "MC-EXG-EXCEPTION-RESOLVE-INVALID",
                "Invalid Exception Resolution Request",
                "Provide exceptionId and valid balanced voucher resolution details."
            );
        }
        int scale = sequenceHelper.readCompanyCurrencyMeta(companyId).currencyScale();
        BigDecimal amt = ExactMoneyValidator.parseAndValidateExactScale(
            request.amount(), scale, "resolve.amount"
        );
        if (amt.signum() <= 0
            || request.debitLedgerName() == null || request.debitLedgerName().isBlank()
            || request.creditLedgerName() == null || request.creditLedgerName().isBlank()) {
            throw new MoneyCraftException(
                HttpStatus.UNPROCESSABLE_ENTITY,
                "MC-EXG-EXCEPTION-RESOLVE-UNBALANCED",
                "Invalid Exception Resolution Lines",
                "Provide non-blank debitLedgerName, creditLedgerName, and positive amount."
            );
        }

        return businessTxTemplate.execute(tx -> {
            ensurePrincipalProjected(actor);
            String baseCurrency = sequenceHelper.readCompanyCurrencyMeta(companyId).baseCurrencyCode();
            LocalDate vDate = request.voucherDate() == null ? LocalDate.of(2025, 4, 1) : request.voucherDate();
            ensureFiscalYearsCoverRange(companyId, actor.principalId(), vDate, vDate);

            Map<String, LedgerRef> ledgers = loadLedgersMap(companyId);
            LedgerRef drRef = ensureLedger(actor, companyId, baseCurrency, request.debitLedgerName().trim(), ledgers);
            LedgerRef crRef = ensureLedger(actor, companyId, baseCurrency, request.creditLedgerName().trim(), ledgers);
            String amtStr = ExactMoneyValidator.formatExactScale(amt, scale);
            String vtName = resolveVoucherTypeName(companyId, request.voucherTypeName());
            String narr = (request.narration() == null || request.narration().isBlank())
                ? "Created due to Data Exception Resolution"
                : request.narration().trim() + " [Created due to Data Exception Resolution]";

            VoucherDtos.VoucherDetailDto resolvedVch = voucherService.createImportedVoucher(
                actor,
                companyId,
                new VoucherDtos.UpsertVoucherRequest(
                    null, vtName, null, null, vDate, vDate, null, "AS_VOUCHER", "NORMAL", "POST",
                    null, null, null, null, null, null, null, null, null, false, null, baseCurrency, "1",
                    narr, "exc-resolved-" + exceptionId.trim(), null,
                    List.of(
                        new VoucherDtos.VoucherLineRequest(
                            1, "LEDGER", drRef.id(), "DR", amtStr, null, null, null, null, null,
                            false, null, null, List.of(), List.of(), List.of()
                        ),
                        new VoucherDtos.VoucherLineRequest(
                            2, "LEDGER", crRef.id(), "CR", amtStr, null, null, null, null, null,
                            false, null, null, List.of(), List.of(), List.of()
                        )
                    ),
                    List.of()
                ),
                "IMPORT_XML",
                "CREATE"
            );

            ExchangeDtos.ImportExceptionItemDto updatedItem = markExceptionResolved(
                companyId, exceptionId.trim(), resolvedVch.id()
            );
            auditChainService.appendCompanyEvent(
                companyId,
                actor.principalId(),
                actor.kind(),
                "EXCHANGE_EXCEPTION_RESOLVE",
                "VOUCHER",
                resolvedVch.id().toString(),
                "SUCCESS",
                null,
                Map.of("exceptionId", exceptionId.trim(), "amount", amtStr)
            );
            return updatedItem;
        });
    }

    public List<ExchangeDtos.SyncRuleDto> listSyncRules(
        MoneyCraftPrincipal principal,
        UUID companyId
    ) {
        rbacGuard.requireCompanyAccess(principal, companyId);
        return businessJdbcTemplate.query(
            """
            SELECT id, company_id, name, default_values_json, active, created_at
              FROM mc_exchange_mapping_template
             WHERE company_id = ? AND sheet_name = '__MC_SYNC_RULE__' AND active = true
             ORDER BY lower(name) ASC, id ASC
            """,
            (rs, rowNum) -> mapSyncRuleRow(rs),
            companyId
        );
    }

    public ExchangeDtos.SyncRuleDto createSyncRule(
        MoneyCraftPrincipal actor,
        UUID companyId,
        ExchangeDtos.SyncRuleRequest request
    ) {
        authorityGuard.assertWritable();
        CompanyMasterSequenceHelper.requireMasterWriteRole(rbacGuard, actor, companyId);
        if (request == null || request.ruleName() == null || request.ruleName().isBlank()) {
            throw new MoneyCraftException(
                HttpStatus.BAD_REQUEST,
                "MC-SYNC-RULE-NAME-REQUIRED",
                "Synchronization Rule Name Required",
                "Insufficient information for Synchronisation- No Client Rule Name present"
            );
        }
        String sourceGuid = companyId.toString();
        String targetGuid = request.targetCompanyGuid() != null && !request.targetCompanyGuid().isBlank()
            ? request.targetCompanyGuid().trim()
            : (request.targetCompanyId() == null ? "" : request.targetCompanyId().toString());
        if (targetGuid.isEmpty()) {
            throw new MoneyCraftException(
                HttpStatus.BAD_REQUEST,
                "MC-SYNC-TARGET-REQUIRED",
                "Target Company Required for Synchronization",
                "Insufficient information for Synchronisation- No Destination Company Name present"
            );
        }
        if (sourceGuid.equalsIgnoreCase(targetGuid)
            || (request.targetCompanyId() != null && companyId.equals(request.targetCompanyId()))) {
            throw new MoneyCraftException(
                HttpStatus.UNPROCESSABLE_ENTITY,
                "MC-SYNC-SAME-COMPANY-GUID",
                "Cannot Synchronize Company With Itself",
                "Client and Server companies have same GUID. Cannot proceed with synchronization."
            );
        }

        String ruleName = request.ruleName().trim();
        String ruleType = request.ruleType() == null || request.ruleType().isBlank()
            ? "FULL_SYNC"
            : request.ruleType().trim().toUpperCase(Locale.ROOT);
        String direction = request.direction() == null || request.direction().isBlank()
            ? "BOTH_WAYS"
            : request.direction().trim().toUpperCase(Locale.ROOT);
        String dupRule = normalizeMasterDuplicateRule(request.masterDuplicateRule());
        boolean overwriteVch = Boolean.TRUE.equals(request.overwriteVoucherByGuid());

        Map<String, String> meta = new LinkedHashMap<>();
        meta.put("ruleType", ruleType);
        meta.put("direction", direction);
        if (request.targetCompanyId() != null) {
            meta.put("targetCompanyId", request.targetCompanyId().toString());
        }
        meta.put("targetCompanyGuid", targetGuid);
        meta.put(
            "targetCompanyName",
            request.targetCompanyName() == null ? "Remote Company" : request.targetCompanyName().trim()
        );
        meta.put(
            "serverUrl",
            request.serverUrl() == null || request.serverUrl().isBlank()
                ? "http://localhost:18080"
                : request.serverUrl().trim()
        );
        meta.put("masterDuplicateRule", dupRule);
        meta.put("overwriteVoucherByGuid", Boolean.toString(overwriteVch));
        meta.put("lastSyncAlterId", "0");

        return businessTxTemplate.execute(tx -> {
            ensurePrincipalProjected(actor);
            UUID id = UUID.randomUUID();
            businessJdbcTemplate.update(
                """
                INSERT INTO mc_exchange_mapping_template (
                    id, company_id, name, target_type, sheet_name, header_row_index,
                    column_mappings_json, default_values_json, duplicate_handling,
                    active, version_no, created_by
                ) VALUES (?, ?, ?, 'ACCOUNTING_VOUCHERS', '__MC_SYNC_RULE__', 1, '{}'::jsonb, ?::jsonb, 'SKIP', true, 1, ?)
                """,
                id,
                companyId,
                ruleName,
                toJson(meta),
                actor.principalId()
            );
            auditChainService.appendCompanyEvent(
                companyId,
                actor.principalId(),
                actor.kind(),
                "SYNC_RULE_CREATE",
                "SYNC_RULE",
                id.toString(),
                "SUCCESS",
                null,
                Map.of("ruleName", ruleName, "ruleType", ruleType, "targetCompanyGuid", targetGuid)
            );
            return businessJdbcTemplate.queryForObject(
                """
                SELECT id, company_id, name, default_values_json, active, created_at
                  FROM mc_exchange_mapping_template
                 WHERE company_id = ? AND id = ?
                """,
                (rs, rowNum) -> mapSyncRuleRow(rs),
                companyId,
                id
            );
        });
    }

    public ExchangeDtos.SyncSessionResultDto executeSyncRule(
        MoneyCraftPrincipal actor,
        UUID companyId,
        UUID ruleId
    ) {
        authorityGuard.assertWritable();
        CompanyMasterSequenceHelper.requireMasterWriteRole(rbacGuard, actor, companyId);
        List<ExchangeDtos.SyncRuleDto> rules = businessJdbcTemplate.query(
            """
            SELECT id, company_id, name, default_values_json, active, created_at
              FROM mc_exchange_mapping_template
             WHERE company_id = ? AND id = ? AND sheet_name = '__MC_SYNC_RULE__'
            """,
            (rs, rowNum) -> mapSyncRuleRow(rs),
            companyId,
            ruleId
        );
        if (rules.isEmpty()) {
            throw new MoneyCraftException(
                HttpStatus.NOT_FOUND,
                "MC-SYNC-RULE-NOT-FOUND",
                "Synchronization Rule Not Found",
                "Sync rule " + ruleId + " does not exist in company " + companyId + "."
            );
        }
        ExchangeDtos.SyncRuleDto rule = rules.getFirst();
        if (rule.targetCompanyId() != null && companyId.equals(rule.targetCompanyId())) {
            throw new MoneyCraftException(
                HttpStatus.UNPROCESSABLE_ENTITY,
                "MC-SYNC-SAME-COMPANY-GUID",
                "Cannot Synchronize Company With Itself",
                "Client and Server companies have same GUID. Cannot proceed with synchronization."
            );
        }

        UUID targetCmpId = rule.targetCompanyId();
        int mastersSynced = 0;
        int vouchersSynced = 0;
        long prevWatermark = rule.lastSyncAlterId();

        if (targetCmpId != null) {
            rbacGuard.requireCompanyAccess(actor, targetCmpId);
            String scope = "MASTER_SYNC".equals(rule.ruleType())
                ? "MASTERS"
                : ("TRANSACTION_SYNC".equals(rule.ruleType()) ? "VOUCHERS" : "ALL");
            ExchangeDtos.ExportDataRequest expReq = new ExchangeDtos.ExportDataRequest(
                scope, null, null, true, null
            );

            if (!"RECEIVE_ONLY".equals(rule.direction())) {
                ExchangeDtos.JsonExDataDto outboundBundle = collectCompanyExchangeBundle(actor, companyId, expReq);
                ExchangeDtos.ImportDataResultDto sendRes = TenantContextHolder.callWithCompany(
                    targetCmpId,
                    () -> applyExchangeBundle(
                        actor, targetCmpId, outboundBundle, "JSONEX", "IMPORT_JSONEX", "LEGACY_JSONEX",
                        false, rule.masterDuplicateRule(), rule.overwriteVoucherByGuid(), "IGNORE_EXCEPTIONS_AND_IMPORT"
                    )
                );
                if (sendRes != null) {
                    mastersSynced += sendRes.groupsImported() + sendRes.ledgersImported() + sendRes.stockItemsImported();
                    vouchersSynced += sendRes.vouchersImported() + sendRes.vouchersUpdated();
                }
            }
            if (!"SEND_ONLY".equals(rule.direction())) {
                ExchangeDtos.JsonExDataDto inboundBundle = TenantContextHolder.callWithCompany(
                    targetCmpId,
                    () -> collectCompanyExchangeBundle(actor, targetCmpId, expReq)
                );
                if (inboundBundle != null) {
                    ExchangeDtos.ImportDataResultDto recvRes = applyExchangeBundle(
                        actor, companyId, inboundBundle, "JSONEX", "IMPORT_JSONEX", "LEGACY_JSONEX",
                        false, rule.masterDuplicateRule(), rule.overwriteVoucherByGuid(), "IGNORE_EXCEPTIONS_AND_IMPORT"
                    );
                    mastersSynced += recvRes.groupsImported() + recvRes.ledgersImported() + recvRes.stockItemsImported();
                    vouchersSynced += recvRes.vouchersImported() + recvRes.vouchersUpdated();
                }
            }
        }

        Long currentMaxAlterId = businessJdbcTemplate.queryForObject(
            """
            SELECT GREATEST(
                COALESCE((SELECT MAX(alter_id) FROM mc_account_group WHERE company_id = ?), 0),
                COALESCE((SELECT MAX(alter_id) FROM mc_ledger WHERE company_id = ?), 0),
                COALESCE((SELECT MAX(alter_id) FROM mc_stock_item WHERE company_id = ?), 0),
                COALESCE((SELECT MAX(alter_id) FROM mc_journal WHERE company_id = ?), 0)
            )
            """,
            Long.class,
            companyId,
            companyId,
            companyId,
            companyId
        );
        long newWatermark = Math.max(prevWatermark, currentMaxAlterId == null ? 0L : currentMaxAlterId);

        businessTxTemplate.executeWithoutResult(tx -> {
            Map<String, String> updatedMeta = new LinkedHashMap<>();
            updatedMeta.put("ruleType", rule.ruleType());
            updatedMeta.put("direction", rule.direction());
            if (rule.targetCompanyId() != null) {
                updatedMeta.put("targetCompanyId", rule.targetCompanyId().toString());
            }
            updatedMeta.put("targetCompanyGuid", rule.targetCompanyGuid());
            updatedMeta.put("targetCompanyName", rule.targetCompanyName());
            updatedMeta.put("serverUrl", rule.serverUrl());
            updatedMeta.put("masterDuplicateRule", rule.masterDuplicateRule());
            updatedMeta.put("overwriteVoucherByGuid", Boolean.toString(rule.overwriteVoucherByGuid()));
            updatedMeta.put("lastSyncAlterId", Long.toString(newWatermark));

            businessJdbcTemplate.update(
                """
                UPDATE mc_exchange_mapping_template
                   SET default_values_json = ?::jsonb,
                       version_no = version_no + 1,
                       updated_at = clock_timestamp()
                 WHERE company_id = ? AND id = ?
                """,
                toJson(updatedMeta),
                companyId,
                ruleId
            );
        });

        return new ExchangeDtos.SyncSessionResultDto(
            UUID.randomUUID(),
            ruleId,
            rule.ruleName(),
            companyId,
            targetCmpId,
            "COMPLETED",
            prevWatermark,
            newWatermark,
            mastersSynced,
            vouchersSynced,
            0,
            "Synchronising Company \"" + queryCompanyName(companyId) + "\" for Rule \"" + rule.ruleName() + "\" completed.",
            Instant.now()
        );
    }

    // =========================================================================
    // 11. Loop 2..5 TallyPrime Gold Deep-Dive Capabilities
    // =========================================================================

    public ExchangeDtos.MultiAccountReportExportResponse exportMultiAccountReport(
        MoneyCraftPrincipal actor,
        UUID companyId,
        ExchangeDtos.MultiAccountReportExportRequest request
    ) {
        rbacGuard.requireCompanyAccess(actor, companyId);
        rbacGuard.requireExportPermitted(actor, companyId);

        CompanyMasterSequenceHelper.CompanyCurrencyMeta meta = sequenceHelper.readCompanyCurrencyMeta(companyId);
        int scale = meta.currencyScale();
        String companyName = queryCompanyName(companyId);

        String reportType = (request == null || request.reportType() == null || request.reportType().isBlank())
            ? "CONFIRMATION_OF_ACCOUNTS"
            : request.reportType().trim().toUpperCase(Locale.ROOT);
        if (!"CONFIRMATION_OF_ACCOUNTS".equals(reportType) && !"REMINDER_LETTER".equals(reportType)) {
            throw new MoneyCraftException(
                HttpStatus.UNPROCESSABLE_ENTITY,
                "MC-EXG-MULTI-ACCOUNT-TYPE-INVALID",
                "Invalid Multi-Account Report Type",
                "reportType must be CONFIRMATION_OF_ACCOUNTS or REMINDER_LETTER."
            );
        }

        String format = (request == null || request.format() == null || request.format().isBlank())
            ? "JSON"
            : request.format().trim().toUpperCase(Locale.ROOT);
        LocalDate fromDate = (request == null || request.fromDate() == null)
            ? LocalDate.of(2000, 1, 1)
            : request.fromDate();
        LocalDate toDate = (request == null || request.toDate() == null)
            ? LocalDate.of(2099, 12, 31)
            : request.toDate();
        boolean includeZero = request != null && Boolean.TRUE.equals(request.includeZeroBalanceParties());
        Map<UUID, List<OpenPartyBillSlice>> openBillsByLedger = loadOpenPartyBillSlices(companyId, toDate);

        List<ExchangeDtos.MultiAccountPartyStatementDto> statements = businessJdbcTemplate.query(
            """
            WITH RECURSIVE party_groups AS (
                SELECT id, name
                  FROM mc_account_group
                 WHERE company_id = ?
                   AND lower(name) IN ('sundry debtors', 'sundry creditors')
                UNION ALL
                SELECT g.id, g.name
                  FROM mc_account_group g
                  JOIN party_groups pg ON g.parent_group_id = pg.id
                 WHERE g.company_id = ?
            )
            SELECT l.id, l.name, pg.name AS group_name, l.gstin,
                   l.opening_balance, trim(l.opening_side) AS opening_side,
                   COALESCE((
                       SELECT SUM(CASE WHEN trim(e.side) = 'DR' THEN e.base_currency_amount ELSE -e.base_currency_amount END)
                         FROM mc_entry e
                        WHERE e.company_id = l.company_id
                          AND e.ledger_id = l.id
                          AND e.entry_date < ?
                   ), 0::numeric) AS pre_period_net_dr,
                   COALESCE((
                       SELECT SUM(e.base_currency_amount)
                         FROM mc_entry e
                        WHERE e.company_id = l.company_id
                          AND e.ledger_id = l.id
                          AND trim(e.side) = 'DR'
                          AND e.entry_date >= ?
                          AND e.entry_date <= ?
                   ), 0::numeric) AS period_dr,
                   COALESCE((
                       SELECT SUM(e.base_currency_amount)
                         FROM mc_entry e
                        WHERE e.company_id = l.company_id
                          AND e.ledger_id = l.id
                          AND trim(e.side) = 'CR'
                          AND e.entry_date >= ?
                          AND e.entry_date <= ?
                   ), 0::numeric) AS period_cr
              FROM mc_ledger l
              JOIN party_groups pg ON pg.id = l.group_id
             WHERE l.company_id = ?
               AND l.active = true
             ORDER BY l.name ASC
            """,
            (rs, rowNum) -> {
                UUID ledgerId = rs.getObject("id", UUID.class);
                BigDecimal baseOb = rs.getBigDecimal("opening_balance");
                String baseSide = rs.getString("opening_side");
                BigDecimal signedOb = "CR".equalsIgnoreCase(baseSide) ? baseOb.negate() : baseOb;
                BigDecimal effObSigned = signedOb.add(rs.getBigDecimal("pre_period_net_dr"));
                String effObSide = effObSigned.signum() < 0 ? "CR" : "DR";
                BigDecimal effObAbs = effObSigned.abs();

                BigDecimal periodDr = rs.getBigDecimal("period_dr");
                BigDecimal periodCr = rs.getBigDecimal("period_cr");
                BigDecimal closingSigned = effObSigned.add(periodDr).subtract(periodCr);
                String closingSide = closingSigned.signum() < 0 ? "CR" : "DR";
                BigDecimal closingAbs = closingSigned.abs();

                BigDecimal b0 = BigDecimal.ZERO;
                BigDecimal b31 = BigDecimal.ZERO;
                BigDecimal b61 = BigDecimal.ZERO;
                BigDecimal b90 = BigDecimal.ZERO;
                for (OpenPartyBillSlice slice : openBillsByLedger.getOrDefault(ledgerId, List.of())) {
                    BigDecimal pending = "DR".equals(closingSide) ? slice.netDr() : slice.netDr().negate();
                    if (pending.signum() <= 0) {
                        continue;
                    }
                    long overdueDays = Math.max(0L, ChronoUnit.DAYS.between(slice.effectiveDueDate(), toDate));
                    if (overdueDays <= 30L) {
                        b0 = b0.add(pending);
                    } else if (overdueDays <= 60L) {
                        b31 = b31.add(pending);
                    } else if (overdueDays <= 90L) {
                        b61 = b61.add(pending);
                    } else {
                        b90 = b90.add(pending);
                    }
                }
                BigDecimal allocatedTotal = b0.add(b31).add(b61).add(b90);
                if (closingAbs.compareTo(allocatedTotal) > 0) {
                    b0 = b0.add(closingAbs.subtract(allocatedTotal));
                }

                return new ExchangeDtos.MultiAccountPartyStatementDto(
                    ledgerId,
                    rs.getString("name"),
                    rs.getString("group_name"),
                    rs.getString("gstin"),
                    ExactMoneyValidator.formatExactScale(effObAbs, scale),
                    effObSide,
                    ExactMoneyValidator.formatExactScale(periodDr, scale),
                    ExactMoneyValidator.formatExactScale(periodCr, scale),
                    ExactMoneyValidator.formatExactScale(closingAbs, scale),
                    closingSide,
                    ExactMoneyValidator.formatExactScale(b0, scale),
                    ExactMoneyValidator.formatExactScale(b31, scale),
                    ExactMoneyValidator.formatExactScale(b61, scale),
                    ExactMoneyValidator.formatExactScale(b90, scale)
                );
            },
            companyId,
            companyId,
            fromDate,
            fromDate,
            toDate,
            fromDate,
            toDate,
            companyId
        );

        String zeroFmt = ExactMoneyValidator.formatExactScale(BigDecimal.ZERO, scale);
        List<ExchangeDtos.MultiAccountPartyStatementDto> filtered = statements.stream()
            .filter(s -> includeZero
                || !zeroFmt.equals(s.closingBalance())
                || !zeroFmt.equals(s.periodDebit())
                || !zeroFmt.equals(s.periodCredit()))
            .toList();

        String rendered;
        if ("HTML".equals(format)) {
            StringBuilder html = new StringBuilder();
            html.append("<!DOCTYPE html><html lang=\"en\"><head><meta charset=\"UTF-8\"><title>")
                .append(escapeXml(reportType)).append(" - ").append(escapeXml(companyName))
                .append("</title></head><body><h1>").append(escapeXml(companyName))
                .append(" — ").append(escapeXml(reportType)).append("</h1><table>")
                .append("<thead><tr><th>Party</th><th>Group</th><th>Opening</th><th>Debit</th>")
                .append("<th>Credit</th><th>Closing</th><th>0-30 Days</th><th>31-60 Days</th>")
                .append("<th>61-90 Days</th><th>&gt;90 Days</th></tr></thead><tbody>");
            for (ExchangeDtos.MultiAccountPartyStatementDto s : filtered) {
                html.append("<tr><td>").append(escapeXml(s.partyName())).append("</td><td>")
                    .append(escapeXml(s.groupName())).append("</td><td>")
                    .append(s.openingBalance()).append(' ').append(s.openingSide()).append("</td><td>")
                    .append(s.periodDebit()).append("</td><td>").append(s.periodCredit()).append("</td><td>")
                    .append(s.closingBalance()).append(' ').append(s.closingSide()).append("</td><td>")
                    .append(s.slab0To30()).append("</td><td>")
                    .append(s.slab31To60()).append("</td><td>")
                    .append(s.slab61To90()).append("</td><td>")
                    .append(s.slabOver90()).append("</td></tr>");
            }
            html.append("</tbody></table></body></html>");
            rendered = html.toString();
        } else if ("ASCII".equals(format) || "CSV".equals(format)) {
            StringBuilder csv = new StringBuilder();
            csv.append("PARTY_NAME,GROUP_NAME,OPENING_BALANCE,OPENING_SIDE,PERIOD_DEBIT,PERIOD_CREDIT,CLOSING_BALANCE,CLOSING_SIDE,SLAB_0_30,SLAB_31_60,SLAB_61_90,SLAB_OVER_90\n");
            for (ExchangeDtos.MultiAccountPartyStatementDto s : filtered) {
                csv.append(csvSafe(s.partyName())).append(',')
                    .append(csvSafe(s.groupName())).append(',')
                    .append(csvSafe(s.openingBalance())).append(',')
                    .append(csvSafe(s.openingSide())).append(',')
                    .append(csvSafe(s.periodDebit())).append(',')
                    .append(csvSafe(s.periodCredit())).append(',')
                    .append(csvSafe(s.closingBalance())).append(',')
                    .append(csvSafe(s.closingSide())).append(',')
                    .append(csvSafe(s.slab0To30())).append(',')
                    .append(csvSafe(s.slab31To60())).append(',')
                    .append(csvSafe(s.slab61To90())).append(',')
                    .append(csvSafe(s.slabOver90())).append('\n');
            }
            rendered = csv.toString();
        } else {
            rendered = toJson(filtered);
        }

        return new ExchangeDtos.MultiAccountReportExportResponse(
            companyId,
            companyName,
            reportType,
            fromDate,
            toDate,
            format,
            filtered.size(),
            filtered,
            rendered
        );
    }

    public ExchangeDtos.EditLogSummaryResponseDto getEditLogSummary(
        MoneyCraftPrincipal actor,
        UUID companyId,
        String entityType,
        boolean onlyAltered,
        String usernameFilter
    ) {
        rbacGuard.requireCompanyAccess(actor, companyId);

        String normType = (entityType == null || entityType.isBlank())
            ? "ALL"
            : entityType.trim().toUpperCase(Locale.ROOT).replace('-', '_');
        String normUser = (usernameFilter == null || usernameFilter.isBlank())
            ? null
            : usernameFilter.trim();

        List<Object> params = new ArrayList<>();
        params.add(companyId);
        StringBuilder innerWhere = new StringBuilder("v.company_id = ?");
        if (!"ALL".equals(normType)) {
            innerWhere.append(" AND v.entity_type = ?");
            params.add(normType);
        }

        String sql =
            """
            WITH ranked AS (
                SELECT v.entity_type,
                       v.entity_id,
                       v.version_no,
                       v.alter_id,
                       v.operation,
                       v.actor_username,
                       v.occurred_at,
                       v.voucher_number_snapshot,
                       COALESCE(
                           NULLIF(v.voucher_number_snapshot, ''),
                           NULLIF(v.canonical_snapshot->>'name', ''),
                           NULLIF(v.canonical_snapshot->>'legalName', ''),
                           NULLIF(v.canonical_snapshot->>'registrationName', ''),
                           NULLIF(v.canonical_snapshot->>'sectionCode', ''),
                           NULLIF(v.canonical_snapshot->>'symbol', ''),
                           NULLIF(v.canonical_snapshot->>'code', ''),
                           v.entity_id::text
                       ) AS display_label,
                       COUNT(*) OVER (PARTITION BY v.entity_type, v.entity_id) AS version_count,
                       ROW_NUMBER() OVER (
                           PARTITION BY v.entity_type, v.entity_id
                           ORDER BY v.version_no DESC, v.occurred_at DESC
                       ) AS rn
                  FROM mc_edit_log_version v
                 WHERE
            """ + innerWhere + "\n" + """
            )
            SELECT entity_type, entity_id, display_label, voucher_number_snapshot,
                   operation, version_no, version_count, alter_id, actor_username, occurred_at
              FROM ranked
             WHERE rn = 1
             ORDER BY occurred_at DESC, alter_id DESC
            """;

        List<ExchangeDtos.EditLogSummaryItemDto> allItems = businessJdbcTemplate.query(
            sql,
            (rs, rowNum) -> {
                String eType = rs.getString("entity_type");
                String op = rs.getString("operation");
                int vCount = Math.max(rs.getInt("version_no"), rs.getInt("version_count"));
                String activity = switch (op) {
                    case "DELETE" -> "DELETED";
                    case "CANCEL" -> "CANCELLED";
                    case "REVERSE" -> "REVERSED";
                    case "ALTER" -> "ALTERED";
                    default -> vCount > 1 ? "ALTERED" : "CREATED";
                };
                String dueTo = switch (op) {
                    case "DELETE" -> "ENTITY_DELETION";
                    case "CANCEL" -> "VOUCHER_CANCELLATION";
                    case "REVERSE" -> "VOUCHER_REVERSAL";
                    case "ALTER" -> "VOUCHER".equals(eType) ? "USER_ALTERATION" : "MASTER_ALTERATION";
                    default -> "INITIAL_CREATION";
                };
                Timestamp ts = rs.getTimestamp("occurred_at");
                return new ExchangeDtos.EditLogSummaryItemDto(
                    eType,
                    rs.getObject("entity_id", UUID.class),
                    rs.getString("display_label"),
                    rs.getString("voucher_number_snapshot"),
                    activity,
                    dueTo,
                    vCount,
                    rs.getLong("alter_id"),
                    rs.getString("actor_username"),
                    ts == null ? Instant.now() : ts.toInstant()
                );
            },
            params.toArray()
        );

        int alteredCount = (int) allItems.stream().filter(i -> i.versionCount() > 1).count();
        List<ExchangeDtos.EditLogSummaryItemDto> filtered = allItems.stream()
            .filter(i -> !onlyAltered || i.versionCount() > 1)
            .filter(i -> normUser == null || normUser.equalsIgnoreCase(i.lastModifiedBy()))
            .toList();

        return new ExchangeDtos.EditLogSummaryResponseDto(
            companyId,
            normType,
            onlyAltered,
            filtered.size(),
            alteredCount,
            filtered
        );
    }

    public ExchangeDtos.DashboardTilesExportResponse exportDashboardTiles(
        MoneyCraftPrincipal actor,
        UUID companyId,
        ExchangeDtos.DashboardTilesExportRequest request
    ) {
        rbacGuard.requireCompanyAccess(actor, companyId);
        rbacGuard.requireExportPermitted(actor, companyId);

        CompanyMasterSequenceHelper.CompanyCurrencyMeta meta = sequenceHelper.readCompanyCurrencyMeta(companyId);
        int scale = meta.currencyScale();
        String companyName = queryCompanyName(companyId);

        LocalDate fromDate = (request == null || request.fromDate() == null)
            ? LocalDate.of(2000, 1, 1)
            : request.fromDate();
        LocalDate toDate = (request == null || request.toDate() == null)
            ? LocalDate.of(2099, 12, 31)
            : request.toDate();
        String format = (request == null || request.format() == null || request.format().isBlank())
            ? "JSON"
            : request.format().trim().toUpperCase(Locale.ROOT);

        BigDecimal totalDr = queryScalarMoney(
            """
            SELECT COALESCE(SUM(opening_balance) FILTER (WHERE trim(opening_side) = 'DR'), 0::numeric)
                 + COALESCE((SELECT SUM(base_currency_amount) FROM mc_entry WHERE company_id = ? AND trim(side) = 'DR' AND entry_date <= ?), 0::numeric)
              FROM mc_ledger
             WHERE company_id = ? AND active = true
            """,
            companyId,
            toDate,
            companyId
        );
        BigDecimal totalCr = queryScalarMoney(
            """
            SELECT COALESCE(SUM(opening_balance) FILTER (WHERE trim(opening_side) = 'CR'), 0::numeric)
                 + COALESCE((SELECT SUM(base_currency_amount) FROM mc_entry WHERE company_id = ? AND trim(side) = 'CR' AND entry_date <= ?), 0::numeric)
              FROM mc_ledger
             WHERE company_id = ? AND active = true
            """,
            companyId,
            toDate,
            companyId
        );

        BigDecimal cashBankNetDr = queryScalarMoney(
            """
            SELECT COALESCE(SUM(
                CASE WHEN trim(l.opening_side) = 'DR' THEN l.opening_balance ELSE -l.opening_balance END
                + COALESCE((
                    SELECT SUM(CASE WHEN trim(e.side) = 'DR' THEN e.base_currency_amount ELSE -e.base_currency_amount END)
                      FROM mc_entry e
                     WHERE e.company_id = l.company_id AND e.ledger_id = l.id AND e.entry_date <= ?
                ), 0::numeric)
            ), 0::numeric)
              FROM mc_ledger l
              JOIN mc_account_group g ON g.company_id = l.company_id AND g.id = l.group_id
             WHERE l.company_id = ?
               AND lower(g.name) IN ('cash-in-hand', 'bank accounts', 'bank od a/c')
            """,
            toDate,
            companyId
        );

        BigDecimal receivablesNetDr = queryScalarMoney(
            """
            SELECT COALESCE(SUM(
                CASE WHEN trim(l.opening_side) = 'DR' THEN l.opening_balance ELSE -l.opening_balance END
                + COALESCE((
                    SELECT SUM(CASE WHEN trim(e.side) = 'DR' THEN e.base_currency_amount ELSE -e.base_currency_amount END)
                      FROM mc_entry e
                     WHERE e.company_id = l.company_id AND e.ledger_id = l.id AND e.entry_date <= ?
                ), 0::numeric)
            ), 0::numeric)
              FROM mc_ledger l
              JOIN mc_account_group g ON g.company_id = l.company_id AND g.id = l.group_id
             WHERE l.company_id = ?
               AND lower(g.name) = 'sundry debtors'
            """,
            toDate,
            companyId
        );

        BigDecimal stockOpeningVal = queryScalarMoney(
            "SELECT COALESCE(SUM(opening_value), 0::numeric) FROM mc_stock_item WHERE company_id = ? AND active = true",
            companyId
        );
        Integer uncertainGstCount = businessJdbcTemplate.queryForObject(
            """
            SELECT COUNT(*)
              FROM mc_stock_item
             WHERE company_id = ?
               AND active = true
               AND gst_applicability = 'APPLICABLE'
               AND (hsn_sac_code IS NULL OR length(trim(hsn_sac_code)) = 0)
            """,
            Integer.class,
            companyId
        );

        List<ExchangeDtos.DashboardTileDto> tiles = List.of(
            new ExchangeDtos.DashboardTileDto(
                "TRIAL_BALANCE_SUMMARY",
                "Trial Balance Summary",
                "Total Debit",
                ExactMoneyValidator.formatExactScale(totalDr, scale),
                Map.of(
                    "totalDebit", ExactMoneyValidator.formatExactScale(totalDr, scale),
                    "totalCredit", ExactMoneyValidator.formatExactScale(totalCr, scale),
                    "netVariance", ExactMoneyValidator.formatExactScale(totalDr.subtract(totalCr).abs(), scale)
                )
            ),
            new ExchangeDtos.DashboardTileDto(
                "CASH_AND_BANK_SUMMARY",
                "Cash & Bank Summary",
                "Net Cash/Bank Balance",
                ExactMoneyValidator.formatExactScale(cashBankNetDr.abs(), scale),
                Map.of(
                    "balance", ExactMoneyValidator.formatExactScale(cashBankNetDr.abs(), scale),
                    "side", cashBankNetDr.signum() < 0 ? "CR" : "DR"
                )
            ),
            new ExchangeDtos.DashboardTileDto(
                "RECEIVABLES_AND_PAYABLES",
                "Receivables & Payables",
                "Sundry Debtors Closing",
                ExactMoneyValidator.formatExactScale(receivablesNetDr.abs(), scale),
                Map.of(
                    "sundryDebtors", ExactMoneyValidator.formatExactScale(receivablesNetDr.abs(), scale),
                    "side", receivablesNetDr.signum() < 0 ? "CR" : "DR"
                )
            ),
            new ExchangeDtos.DashboardTileDto(
                "INVENTORY_VALUATION_SUMMARY",
                "Inventory Valuation Summary",
                "Opening Stock Value",
                ExactMoneyValidator.formatExactScale(stockOpeningVal, scale),
                Map.of("openingStockValue", ExactMoneyValidator.formatExactScale(stockOpeningVal, scale))
            ),
            new ExchangeDtos.DashboardTileDto(
                "GST_LIABILITY_AND_UNCERTAIN_TRANSACTIONS",
                "GST Liability & Uncertain Transactions",
                "Uncertain Masters/Transactions",
                Integer.toString(uncertainGstCount == null ? 0 : uncertainGstCount),
                Map.of("uncertainCount", Integer.toString(uncertainGstCount == null ? 0 : uncertainGstCount))
            )
        );

        String rendered;
        if ("HTML".equals(format)) {
            StringBuilder html = new StringBuilder();
            html.append("<!DOCTYPE html><html lang=\"en\"><head><meta charset=\"UTF-8\"><title>Dashboard Tiles - ")
                .append(escapeXml(companyName)).append("</title></head><body><h1>")
                .append(escapeXml(companyName)).append(" — Dashboard Tiles</h1><ul>");
            for (ExchangeDtos.DashboardTileDto t : tiles) {
                html.append("<li><strong>").append(escapeXml(t.tileTitle())).append("</strong>: ")
                    .append(escapeXml(t.primaryMetricLabel())).append(" = ")
                    .append(escapeXml(t.primaryMetricValue())).append("</li>");
            }
            html.append("</ul></body></html>");
            rendered = html.toString();
        } else if ("ASCII".equals(format) || "CSV".equals(format)) {
            StringBuilder csv = new StringBuilder("TILE_CODE,TILE_TITLE,METRIC_LABEL,METRIC_VALUE\n");
            for (ExchangeDtos.DashboardTileDto t : tiles) {
                csv.append(csvSafe(t.tileCode())).append(',')
                    .append(csvSafe(t.tileTitle())).append(',')
                    .append(csvSafe(t.primaryMetricLabel())).append(',')
                    .append(csvSafe(t.primaryMetricValue())).append('\n');
            }
            rendered = csv.toString();
        } else {
            rendered = toJson(tiles);
        }

        return new ExchangeDtos.DashboardTilesExportResponse(
            companyId,
            companyName,
            fromDate,
            toDate,
            format,
            tiles.size(),
            tiles,
            rendered
        );
    }

    public ExchangeDtos.DataVerificationReportDto verifyCompanyData(
        MoneyCraftPrincipal actor,
        UUID companyId
    ) {
        rbacGuard.requireCompanyAccess(actor, companyId);
        CompanyMasterSequenceHelper.CompanyCurrencyMeta meta = sequenceHelper.readCompanyCurrencyMeta(companyId);
        int scale = meta.currencyScale();
        String companyName = queryCompanyName(companyId);

        Integer unbalancedVouchers = businessJdbcTemplate.queryForObject(
            """
            SELECT COUNT(*)
              FROM mc_journal
             WHERE company_id = ?
               AND status = 'POSTED'
               AND total_debit <> total_credit
            """,
            Integer.class,
            companyId
        );
        int unbalCnt = unbalancedVouchers == null ? 0 : unbalancedVouchers;

        Integer unitMismatches = businessJdbcTemplate.queryForObject(
            """
            SELECT COUNT(*)
              FROM mc_inventory_allocation ia
              JOIN mc_stock_item si
                ON si.company_id = ia.company_id AND si.id = ia.stock_item_id
             WHERE ia.company_id = ?
               AND ia.uom_id IS NOT NULL
               AND ia.uom_id <> si.base_uom_id
               AND (si.alternate_uom_id IS NULL OR ia.uom_id <> si.alternate_uom_id)
            """,
            Integer.class,
            companyId
        );
        int unitCnt = unitMismatches == null ? 0 : unitMismatches;

        Integer missingHsnOrGstin = businessJdbcTemplate.queryForObject(
            """
            SELECT (
                SELECT COUNT(*)
                  FROM mc_stock_item
                 WHERE company_id = ?
                   AND active = true
                   AND gst_applicability = 'APPLICABLE'
                   AND (hsn_sac_code IS NULL OR length(trim(hsn_sac_code)) = 0)
            ) + (
                SELECT COUNT(*)
                  FROM mc_ledger
                 WHERE company_id = ?
                   AND active = true
                   AND party_registration_type = 'REGULAR'
                   AND (gstin IS NULL OR length(trim(gstin)) <> 15)
            )
            """,
            Integer.class,
            companyId,
            companyId
        );
        int hsnGstinCnt = missingHsnOrGstin == null ? 0 : missingHsnOrGstin;

        BigDecimal postedEntryDiff = queryScalarMoney(
            """
            SELECT ABS(
                COALESCE(SUM(CASE WHEN trim(side) = 'DR' THEN base_currency_amount ELSE -base_currency_amount END), 0::numeric)
            )
              FROM mc_entry
             WHERE company_id = ?
            """,
            companyId
        );

        int pendingExceptions = (int) listImportExceptions(actor, companyId).stream()
            .filter(e -> !e.resolved())
            .count();
        boolean ready = unbalCnt == 0 && unitCnt == 0 && pendingExceptions == 0 && postedEntryDiff.signum() == 0;

        List<ExchangeDtos.DataVerificationCheckDto> checks = List.of(
            new ExchangeDtos.DataVerificationCheckDto(
                "DOUBLE_ENTRY_GL_PARITY",
                "General Ledger Double-Entry Balance (DR == CR)",
                unbalCnt == 0 && postedEntryDiff.signum() == 0 ? "PASS" : "ISSUE_FOUND",
                unbalCnt,
                "Posted GL Dr/Cr variance: " + ExactMoneyValidator.formatExactScale(postedEntryDiff, scale)
            ),
            new ExchangeDtos.DataVerificationCheckDto(
                "STOCK_UOM_CONSISTENCY",
                "Voucher & Stock Item Unit Consistency",
                unitCnt == 0 ? "PASS" : "ISSUE_FOUND",
                unitCnt,
                unitCnt == 0 ? "All inventory allocations match stock item units." : (unitCnt + " unit mismatch(es) found.")
            ),
            new ExchangeDtos.DataVerificationCheckDto(
                "STATUTORY_HSN_GSTIN_COMPLETENESS",
                "Taxable Stock Item HSN & Regular Party GSTIN Completeness",
                hsnGstinCnt == 0 ? "PASS" : "WARN",
                hsnGstinCnt,
                hsnGstinCnt == 0 ? "All taxable masters carry valid HSN/GSTIN." : (hsnGstinCnt + " master(s) missing HSN/GSTIN.")
            ),
            new ExchangeDtos.DataVerificationCheckDto(
                "IMPORT_EXCEPTIONS_REGISTER",
                "Unresolved Import Exceptions Queue",
                pendingExceptions == 0 ? "PASS" : "ISSUE_FOUND",
                pendingExceptions,
                pendingExceptions == 0
                    ? "Zero unresolved import exceptions."
                    : (pendingExceptions + " unresolved import exception(s) require resolution before Split/Sync.")
            )
        );

        return new ExchangeDtos.DataVerificationReportDto(
            companyId,
            companyName,
            ExactMoneyValidator.formatExactScale(postedEntryDiff, scale),
            unbalCnt,
            unitCnt,
            hsnGstinCnt,
            pendingExceptions,
            ready,
            checks
        );
    }

    private BigDecimal queryScalarMoney(String sql, Object... args) {
        BigDecimal val = businessJdbcTemplate.queryForObject(sql, BigDecimal.class, args);
        return val == null ? BigDecimal.ZERO : val;
    }

    // =========================================================================
    // XML & Excel Parsing Helpers
    // =========================================================================

    public static String stripXmlControlCharacters(String rawXml) {
        String withoutEntities = NUMERIC_ENTITY_CTRL_PATTERN.matcher(rawXml).replaceAll("");
        return RAW_CTRL_CHARS_PATTERN.matcher(withoutEntities).replaceAll("");
    }

    private static Document parseXmlSafely(String xml) {
        try {
            DocumentBuilderFactory dbf = DocumentBuilderFactory.newInstance();
            dbf.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true);
            dbf.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
            dbf.setFeature("http://xml.org/sax/features/external-general-entities", false);
            dbf.setFeature("http://xml.org/sax/features/external-parameter-entities", false);
            dbf.setXIncludeAware(false);
            dbf.setExpandEntityReferences(false);
            DocumentBuilder builder = dbf.newDocumentBuilder();
            return builder.parse(new InputSource(new StringReader(xml)));
        } catch (ParserConfigurationException | SAXException | IOException ex) {
            throw new MoneyCraftException(
                HttpStatus.UNPROCESSABLE_ENTITY,
                "MC-EXG-XML-INVALID",
                "Invalid XML Envelope Payload",
                "Failed to parse <ENVELOPE> XML payload: " + ex.getMessage()
            );
        }
    }

    public static ExchangeDtos.JsonExDataDto parseXmlBundleForCompanyScale(String rawXmlPayload, int scale) {
        String sanitizedXml = stripXmlControlCharacters(rawXmlPayload);
        Document doc = parseXmlSafely(sanitizedXml);
        return parseEnvelopeDomToBundle(doc, scale);
    }

    private static BigDecimal parseExactScaledMoney(String rawVal, int scale, String fieldName) {
        String cleaned = parseLeadingDecimal(rawVal, "0");
        BigDecimal parsed;
        try {
            parsed = new BigDecimal(cleaned);
        } catch (NumberFormatException ex) {
            throw new MoneyCraftException(
                HttpStatus.UNPROCESSABLE_ENTITY,
                "MC-ACC-DECIMAL-INVALID",
                "Invalid Decimal Format",
                "Field '" + fieldName + "' contains invalid decimal '" + rawVal + "'."
            );
        }
        BigDecimal stripped = parsed.stripTrailingZeros();
        if (stripped.scale() > scale) {
            throw new MoneyCraftException(
                HttpStatus.UNPROCESSABLE_ENTITY,
                "MC-ACC-SCALE-OVERFLOW",
                "Excess Decimal Scale",
                "Field '" + fieldName + "' value '" + cleaned
                    + "' exceeds active company currency scale " + scale + "."
            );
        }
        return parsed.setScale(scale, RoundingMode.UNNECESSARY);
    }

    public static void validateBundleMoneyScale(ExchangeDtos.JsonExDataDto bundle, int scale) {
        if (bundle == null) {
            return;
        }
        if (bundle.ledgers() != null) {
            for (ExchangeDtos.JsonExLedgerDto l : bundle.ledgers()) {
                if (l.openingBalance() != null && !l.openingBalance().isBlank()) {
                    parseExactScaledMoney(l.openingBalance(), scale, "ledger.openingBalance(" + l.name() + ")");
                }
            }
        }
        if (bundle.stockItems() != null) {
            for (ExchangeDtos.JsonExStockItemDto si : bundle.stockItems()) {
                if (si.openingValue() != null && !si.openingValue().isBlank()) {
                    parseExactScaledMoney(si.openingValue(), scale, "stockItem.openingValue(" + si.name() + ")");
                }
            }
        }
        if (bundle.vouchers() != null) {
            for (ExchangeDtos.JsonExVoucherDto v : bundle.vouchers()) {
                if (v.lines() != null) {
                    for (ExchangeDtos.JsonExVoucherLineDto line : v.lines()) {
                        if (line.amount() != null && !line.amount().isBlank()) {
                            parseExactScaledMoney(line.amount(), scale, "voucher.line.amount(" + line.ledgerName() + ")");
                        }
                        if (line.billAllocations() != null) {
                            for (ExchangeDtos.JsonExBillAllocationDto ba : line.billAllocations()) {
                                if (ba.amount() != null && !ba.amount().isBlank()) {
                                    parseExactScaledMoney(ba.amount(), scale, "voucher.billAllocation.amount(" + ba.billName() + ")");
                                }
                            }
                        }
                    }
                }
                if (v.inventoryLines() != null) {
                    for (ExchangeDtos.JsonExInventoryLineDto inv : v.inventoryLines()) {
                        if (inv.amount() != null && !inv.amount().isBlank()) {
                            parseExactScaledMoney(inv.amount(), scale, "voucher.inventoryLine.amount(" + inv.stockItemName() + ")");
                        }
                    }
                }
            }
        }
    }

    private static ExchangeDtos.JsonExDataDto parseEnvelopeDomToBundle(Document doc, int scale) {
        List<ExchangeDtos.JsonExGroupDto> groups = new ArrayList<>();
        NodeList groupNodes = doc.getElementsByTagName("GROUP");
        for (int i = 0; i < groupNodes.getLength(); i++) {
            Element el = (Element) groupNodes.item(i);
            String name = firstNonBlank(el.getAttribute("NAME"), childText(el, "NAME"));
            if (name == null) {
                continue;
            }
            String guid = firstNonBlank(childText(el, "GUID"), UUID.randomUUID().toString());
            String parent = childText(el, "PARENT");
            boolean isRev = isYes(childText(el, "ISREVENUE"));
            boolean deemedPos = isYes(childText(el, "ISDEEMEDPOSITIVE"));
            String nature = isRev ? (deemedPos ? "EXPENSES" : "INCOME") : (deemedPos ? "ASSETS" : "LIABILITIES");
            groups.add(new ExchangeDtos.JsonExGroupDto(
                guid, name, parent, nature,
                isYes(childText(el, "AFFECTSGROSSPROFIT")),
                isYes(childText(el, "ISSUBLEDGER"))
            ));
        }

        List<ExchangeDtos.JsonExUomDto> uoms = new ArrayList<>();
        NodeList unitNodes = doc.getElementsByTagName("UNIT");
        for (int i = 0; i < unitNodes.getLength(); i++) {
            Element el = (Element) unitNodes.item(i);
            String sym = firstNonBlank(el.getAttribute("NAME"), childText(el, "NAME"));
            if (sym == null) {
                continue;
            }
            String decStr = childText(el, "DECIMALPLACES");
            int dec = decStr == null || decStr.isBlank() ? 2 : Integer.parseInt(decStr.trim());
            uoms.add(new ExchangeDtos.JsonExUomDto(sym, childText(el, "ORIGINALNAME"), dec));
        }

        List<ExchangeDtos.JsonExGodownDto> godowns = new ArrayList<>();
        NodeList gdNodes = doc.getElementsByTagName("GODOWN");
        for (int i = 0; i < gdNodes.getLength(); i++) {
            Element el = (Element) gdNodes.item(i);
            String name = firstNonBlank(el.getAttribute("NAME"), childText(el, "NAME"));
            if (name != null) {
                godowns.add(new ExchangeDtos.JsonExGodownDto(name, childText(el, "PARENT")));
            }
        }

        List<ExchangeDtos.JsonExStockGroupDto> stockGroups = new ArrayList<>();
        NodeList sgNodes = doc.getElementsByTagName("STOCKGROUP");
        for (int i = 0; i < sgNodes.getLength(); i++) {
            Element el = (Element) sgNodes.item(i);
            String name = firstNonBlank(el.getAttribute("NAME"), childText(el, "NAME"));
            if (name != null) {
                stockGroups.add(new ExchangeDtos.JsonExStockGroupDto(name, childText(el, "PARENT")));
            }
        }

        List<ExchangeDtos.JsonExStockItemDto> stockItems = new ArrayList<>();
        NodeList siNodes = doc.getElementsByTagName("STOCKITEM");
        for (int i = 0; i < siNodes.getLength(); i++) {
            Element el = (Element) siNodes.item(i);
            String name = firstNonBlank(el.getAttribute("NAME"), childText(el, "NAME"));
            if (name == null) {
                continue;
            }
            String openQty = parseLeadingDecimal(childText(el, "OPENINGBALANCE"), "0");
            String openRate = parseLeadingDecimal(childText(el, "OPENINGRATE"), "0");
            BigDecimal openVal = parseExactScaledMoney(
                childText(el, "OPENINGVALUE"), scale, "STOCKITEM.OPENINGVALUE(" + name + ")"
            ).abs();
            stockItems.add(new ExchangeDtos.JsonExStockItemDto(
                firstNonBlank(childText(el, "GUID"), UUID.randomUUID().toString()),
                name,
                childText(el, "PARENT"),
                childText(el, "BASEUNITS"),
                childText(el, "COSTINGMETHOD"),
                openQty,
                openRate,
                openVal.toPlainString()
            ));
        }

        List<ExchangeDtos.JsonExLedgerDto> ledgers = new ArrayList<>();
        NodeList ledNodes = doc.getElementsByTagName("LEDGER");
        for (int i = 0; i < ledNodes.getLength(); i++) {
            Element el = (Element) ledNodes.item(i);
            String name = firstNonBlank(el.getAttribute("NAME"), childText(el, "NAME"));
            if (name == null) {
                continue;
            }
            BigDecimal signedOb = parseExactScaledMoney(
                childText(el, "OPENINGBALANCE"), scale, "LEDGER.OPENINGBALANCE(" + name + ")"
            );
            String obSide = signedOb.signum() < 0 ? "DR" : "CR";
            String obStr = signedOb.abs().toPlainString();
            ledgers.add(new ExchangeDtos.JsonExLedgerDto(
                firstNonBlank(childText(el, "GUID"), UUID.randomUUID().toString()),
                name,
                childText(el, "PARENT"),
                obStr,
                obSide,
                isYes(childText(el, "ISBILLWISEON")),
                childText(el, "PARTYGSTIN"),
                childText(el, "LEDSTATENAME"),
                "NONE",
                null
            ));
        }

        List<ExchangeDtos.JsonExVoucherDto> vouchers = new ArrayList<>();
        NodeList vNodes = doc.getElementsByTagName("VOUCHER");
        for (int i = 0; i < vNodes.getLength(); i++) {
            Element el = (Element) vNodes.item(i);
            if (isYes(childText(el, "ISDELETED")) || isYes(childText(el, "ISCANCELLED"))) {
                continue;
            }
            String guid = firstNonBlank(childText(el, "GUID"), el.getAttribute("REMOTEID"), UUID.randomUUID().toString());
            String vtName = firstNonBlank(childText(el, "VOUCHERTYPENAME"), el.getAttribute("VCHTYPE"), "Journal");
            LocalDate vDate = parseCompactOrIsoDate(childText(el, "DATE"));
            LocalDate effDate = parseCompactOrIsoDate(firstNonBlank(childText(el, "EFFECTIVEDATE"), childText(el, "DATE")));
            boolean optional = isYes(childText(el, "ISOPTIONAL"));

            List<ExchangeDtos.JsonExVoucherLineDto> lines = new ArrayList<>();
            List<Element> entryEls = directChildrenByTag(el, "ALLLEDGERENTRIES.LIST");
            if (entryEls.isEmpty()) {
                entryEls = directChildrenByTag(el, "LEDGERENTRIES.LIST");
            }
            int lNo = 1;
            for (Element le : entryEls) {
                String lName = childText(le, "LEDGERNAME");
                if (lName == null || lName.isBlank()) {
                    continue;
                }
                BigDecimal signedAmt = parseExactScaledMoney(
                    childText(le, "AMOUNT"), scale, "VOUCHER.AMOUNT(" + lName + ")"
                );
                boolean deemedPos = isYes(childText(le, "ISDEEMEDPOSITIVE"));
                String side = (signedAmt.signum() < 0 || (signedAmt.signum() == 0 && deemedPos)) ? "DR" : "CR";
                String amtStr = signedAmt.abs().toPlainString();

                List<ExchangeDtos.JsonExBillAllocationDto> bAllocs = new ArrayList<>();
                for (Element be : directChildrenByTag(le, "BILLALLOCATIONS.LIST")) {
                    String bName = childText(be, "NAME");
                    if (bName == null || bName.isBlank()) {
                        continue;
                    }
                    BigDecimal bSigned = parseExactScaledMoney(
                        childText(be, "AMOUNT"), scale, "BILLALLOCATIONS.AMOUNT(" + bName + ")"
                    );
                    if (bSigned.signum() == 0) {
                        continue;
                    }
                    bAllocs.add(new ExchangeDtos.JsonExBillAllocationDto(
                        normalizeBillAllocType(childText(be, "BILLTYPE")),
                        bName,
                        bSigned.signum() < 0 ? "DR" : "CR",
                        bSigned.abs().toPlainString()
                    ));
                }

                lines.add(new ExchangeDtos.JsonExVoucherLineDto(
                    lNo++,
                    isYes(childText(le, "ISPARTYLEDGER")) ? "PARTY" : "LEDGER",
                    lName,
                    side,
                    amtStr,
                    bAllocs
                ));
            }

            List<ExchangeDtos.JsonExInventoryLineDto> invLines = new ArrayList<>();
            int iNo = 1;
            for (Element ie : directChildrenByTag(el, "ALLINVENTORYENTRIES.LIST")) {
                String itemName = childText(ie, "STOCKITEMNAME");
                if (itemName == null || itemName.isBlank()) {
                    continue;
                }
                boolean inward = isYes(childText(ie, "ISDEEMEDPOSITIVE"));
                String actualQty = parseLeadingDecimal(childText(ie, "ACTUALQTY"), "0");
                String billedQty = parseLeadingDecimal(childText(ie, "BILLEDQTY"), actualQty);
                String rate = parseLeadingDecimal(childText(ie, "RATE"), "0");
                String amt = parseExactScaledMoney(
                    childText(ie, "AMOUNT"), scale, "INVENTORY.AMOUNT(" + itemName + ")"
                ).abs().toPlainString();
                String uom = childText(ie, "UOM");
                String gdName = null;
                String batchName = null;
                List<Element> batchEls = directChildrenByTag(ie, "BATCHALLOCATIONS.LIST");
                if (!batchEls.isEmpty()) {
                    gdName = childText(batchEls.getFirst(), "GODOWNNAME");
                    batchName = childText(batchEls.getFirst(), "BATCHNAME");
                }
                invLines.add(new ExchangeDtos.JsonExInventoryLineDto(
                    iNo++, itemName, inward ? "INWARD" : "OUTWARD", uom,
                    actualQty, billedQty, rate, amt, gdName, batchName
                ));
            }

            vouchers.add(new ExchangeDtos.JsonExVoucherDto(
                guid, vtName, childText(el, "VOUCHERNUMBER"), vDate, effDate,
                invLines.isEmpty() ? "AS_VOUCHER" : "ITEM_INVOICE",
                optional ? "OPTIONAL" : "NORMAL",
                childText(el, "PARTYLEDGERNAME"),
                childText(el, "REFERENCE"),
                childText(el, "NARRATION"),
                lines,
                invLines
            ));
        }

        return new ExchangeDtos.JsonExDataDto(
            groups, uoms, godowns, stockGroups, stockItems, ledgers, vouchers
        );
    }

    private static void assertSpreadsheetSafetyGuards(
        SpreadsheetFormatParser.ParsedWorkbook workbook,
        boolean cachedFormulaConsent
    ) {
        if (workbook.formulaCellsDetected() && !cachedFormulaConsent) {
            throw new MoneyCraftException(
                HttpStatus.UNPROCESSABLE_ENTITY,
                "MC-SPR-FORMULA-CONSENT-REQUIRED",
                "Cached Formula Value Consent Required",
                "Workbook contains formula cells; formulas/macros are never executed. Confirm cachedFormulaConsent=true to import cached values."
            );
        }
        for (SpreadsheetFormatParser.ParsedSheet sheet : workbook.sheets()) {
            for (SpreadsheetFormatParser.ParsedRow row : sheet.rows()) {
                for (SpreadsheetFormatParser.ParsedCell cell : row.cells()) {
                    if (cell.kind() == SpreadsheetFormatParser.CellKind.FORMULA_ERROR) {
                        throw new MoneyCraftException(
                            HttpStatus.UNPROCESSABLE_ENTITY,
                            "MC-SPR-FORMULA-ERROR",
                            "Spreadsheet Formula Error Detected",
                            "Cell " + sheet.name() + "!" + cell.cellRef()
                                + " contains spreadsheet error token '" + cell.rawText() + "'."
                        );
                    }
                    String trimmed = cell.rawText() == null ? "" : cell.rawText().trim();
                    if ("1900-02-29".equals(trimmed) || "29/02/1900".equals(trimmed) || "29-02-1900".equals(trimmed)) {
                        throw new MoneyCraftException(
                            HttpStatus.UNPROCESSABLE_ENTITY,
                            "MC-SPR-INVALID-DATE-1900-LEAP",
                            "Fictitious 1900-02-29 Date Rejected",
                            "Cell " + sheet.name() + "!" + cell.cellRef()
                                + " contains fictitious Excel leap date 1900-02-29."
                        );
                    }
                }
            }
        }
    }

    private static SpreadsheetFormatParser.ParsedSheet findSheetByName(
        SpreadsheetFormatParser.ParsedWorkbook workbook,
        String targetName
    ) {
        if (workbook == null || targetName == null || targetName.isBlank()) {
            return null;
        }
        for (SpreadsheetFormatParser.ParsedSheet s : workbook.sheets()) {
            if (targetName.equals(s.name())) {
                return s;
            }
        }
        for (SpreadsheetFormatParser.ParsedSheet s : workbook.sheets()) {
            if (targetName.equalsIgnoreCase(s.name())) {
                return s;
            }
        }
        return null;
    }

    private static String parsedCellText(SpreadsheetFormatParser.ParsedRow row, int zeroBasedColIdx) {
        if (row == null || zeroBasedColIdx < 0) {
            return "";
        }
        SpreadsheetFormatParser.ParsedCell cell = row.cellAtOneBased(zeroBasedColIdx + 1);
        if (cell == null || cell.kind() == SpreadsheetFormatParser.CellKind.BLANK) {
            return "";
        }
        if (cell.dateValue() != null) {
            return cell.dateValue().toString();
        }
        if (cell.numericValue() != null) {
            return cell.numericValue().toPlainString();
        }
        return cell.rawText() == null ? "" : cell.rawText().trim();
    }

    private static LocalDate resolveParsedExcelDate(
        SpreadsheetFormatParser.ParsedRow row,
        int zeroBasedColIdx,
        String workbookDateSystem,
        String sheetName
    ) {
        SpreadsheetFormatParser.ParsedCell cell = row.cellAtOneBased(zeroBasedColIdx + 1);
        try {
            return SpreadsheetFormatParser.resolveAccountingDate(cell, workbookDateSystem, "AUTO", sheetName);
        } catch (MoneyCraftException ex) {
            if (ex.getMessage() != null && ex.getMessage().contains("1900-02-29")) {
                throw new MoneyCraftException(
                    HttpStatus.UNPROCESSABLE_ENTITY,
                    "MC-SPR-INVALID-DATE-1900-LEAP",
                    ex.title(),
                    ex.getMessage()
                );
            }
            throw ex;
        }
    }

    private ExchangeDtos.JsonExDataDto parseCanonicalMultiSheetParsedWorkbook(
        SpreadsheetFormatParser.ParsedWorkbook wb,
        int scale
    ) {
        List<ExchangeDtos.JsonExGroupDto> groups = new ArrayList<>();
        SpreadsheetFormatParser.ParsedSheet gSheet = findSheetByName(wb, "Groups");
        if (gSheet != null) {
            for (SpreadsheetFormatParser.ParsedRow row : gSheet.rows()) {
                if (row.rowNumber() <= 1) {
                    continue;
                }
                String name = parsedCellText(row, 1);
                if (!name.isBlank()) {
                    groups.add(new ExchangeDtos.JsonExGroupDto(
                        parsedCellText(row, 0), name, emptyToNull(parsedCellText(row, 2)),
                        parsedCellText(row, 3), Boolean.parseBoolean(parsedCellText(row, 4)),
                        Boolean.parseBoolean(parsedCellText(row, 5))
                    ));
                }
            }
        }

        List<ExchangeDtos.JsonExUomDto> uoms = new ArrayList<>();
        SpreadsheetFormatParser.ParsedSheet uSheet = findSheetByName(wb, "UOMs");
        if (uSheet != null) {
            for (SpreadsheetFormatParser.ParsedRow row : uSheet.rows()) {
                if (row.rowNumber() <= 1) {
                    continue;
                }
                String sym = parsedCellText(row, 0);
                if (!sym.isBlank()) {
                    String dec = parsedCellText(row, 2);
                    uoms.add(new ExchangeDtos.JsonExUomDto(
                        sym, parsedCellText(row, 1), dec.isBlank() ? 2 : Integer.parseInt(dec)
                    ));
                }
            }
        }

        List<ExchangeDtos.JsonExGodownDto> godowns = new ArrayList<>();
        SpreadsheetFormatParser.ParsedSheet gdSheet = findSheetByName(wb, "Godowns");
        if (gdSheet != null) {
            for (SpreadsheetFormatParser.ParsedRow row : gdSheet.rows()) {
                if (row.rowNumber() <= 1) {
                    continue;
                }
                String name = parsedCellText(row, 0);
                if (!name.isBlank()) {
                    godowns.add(new ExchangeDtos.JsonExGodownDto(name, emptyToNull(parsedCellText(row, 1))));
                }
            }
        }

        List<ExchangeDtos.JsonExStockGroupDto> stockGroups = new ArrayList<>();
        SpreadsheetFormatParser.ParsedSheet sgSheet = findSheetByName(wb, "StockGroups");
        if (sgSheet != null) {
            for (SpreadsheetFormatParser.ParsedRow row : sgSheet.rows()) {
                if (row.rowNumber() <= 1) {
                    continue;
                }
                String name = parsedCellText(row, 0);
                if (!name.isBlank()) {
                    stockGroups.add(new ExchangeDtos.JsonExStockGroupDto(name, emptyToNull(parsedCellText(row, 1))));
                }
            }
        }

        List<ExchangeDtos.JsonExStockItemDto> stockItems = new ArrayList<>();
        SpreadsheetFormatParser.ParsedSheet siSheet = findSheetByName(wb, "StockItems");
        if (siSheet != null) {
            for (SpreadsheetFormatParser.ParsedRow row : siSheet.rows()) {
                if (row.rowNumber() <= 1) {
                    continue;
                }
                String name = parsedCellText(row, 1);
                if (!name.isBlank()) {
                    stockItems.add(new ExchangeDtos.JsonExStockItemDto(
                        parsedCellText(row, 0), name, emptyToNull(parsedCellText(row, 2)),
                        emptyToNull(parsedCellText(row, 3)), emptyToNull(parsedCellText(row, 4)),
                        parsedCellText(row, 5), parsedCellText(row, 6), parsedCellText(row, 7)
                    ));
                }
            }
        }

        List<ExchangeDtos.JsonExLedgerDto> ledgers = new ArrayList<>();
        SpreadsheetFormatParser.ParsedSheet lSheet = findSheetByName(wb, "Ledgers");
        if (lSheet != null) {
            for (SpreadsheetFormatParser.ParsedRow row : lSheet.rows()) {
                if (row.rowNumber() <= 1) {
                    continue;
                }
                String name = parsedCellText(row, 1);
                if (!name.isBlank()) {
                    ledgers.add(new ExchangeDtos.JsonExLedgerDto(
                        parsedCellText(row, 0), name, emptyToNull(parsedCellText(row, 2)),
                        parsedCellText(row, 3), parsedCellText(row, 4),
                        Boolean.parseBoolean(parsedCellText(row, 5)),
                        emptyToNull(parsedCellText(row, 6)), emptyToNull(parsedCellText(row, 7)),
                        "NONE", null
                    ));
                }
            }
        }

        Map<String, List<ExchangeDtos.JsonExVoucherLineDto>> linesByVGuid = new LinkedHashMap<>();
        SpreadsheetFormatParser.ParsedSheet vlSheet = findSheetByName(wb, "VoucherLines");
        if (vlSheet != null) {
            for (SpreadsheetFormatParser.ParsedRow row : vlSheet.rows()) {
                if (row.rowNumber() <= 1) {
                    continue;
                }
                String vGuid = parsedCellText(row, 0);
                if (vGuid.isBlank()) {
                    continue;
                }
                String billJson = parsedCellText(row, 6);
                List<ExchangeDtos.JsonExBillAllocationDto> bills = billJson.isBlank()
                    ? List.of()
                    : parseBillAllocJson(billJson);
                linesByVGuid.computeIfAbsent(vGuid, k -> new ArrayList<>()).add(
                    new ExchangeDtos.JsonExVoucherLineDto(
                        Integer.parseInt(parsedCellText(row, 1)),
                        parsedCellText(row, 2),
                        parsedCellText(row, 3),
                        parsedCellText(row, 4),
                        parsedCellText(row, 5),
                        bills
                    )
                );
            }
        }

        Map<String, List<ExchangeDtos.JsonExInventoryLineDto>> invByVGuid = new LinkedHashMap<>();
        SpreadsheetFormatParser.ParsedSheet ilSheet = findSheetByName(wb, "InventoryLines");
        if (ilSheet != null) {
            for (SpreadsheetFormatParser.ParsedRow row : ilSheet.rows()) {
                if (row.rowNumber() <= 1) {
                    continue;
                }
                String vGuid = parsedCellText(row, 0);
                if (vGuid.isBlank()) {
                    continue;
                }
                invByVGuid.computeIfAbsent(vGuid, k -> new ArrayList<>()).add(
                    new ExchangeDtos.JsonExInventoryLineDto(
                        Integer.parseInt(parsedCellText(row, 1)),
                        parsedCellText(row, 2),
                        parsedCellText(row, 3),
                        emptyToNull(parsedCellText(row, 4)),
                        parsedCellText(row, 5),
                        parsedCellText(row, 6),
                        parsedCellText(row, 7),
                        parsedCellText(row, 8),
                        emptyToNull(parsedCellText(row, 9)),
                        emptyToNull(parsedCellText(row, 10))
                    )
                );
            }
        }

        List<ExchangeDtos.JsonExVoucherDto> vouchers = new ArrayList<>();
        SpreadsheetFormatParser.ParsedSheet vSheet = findSheetByName(wb, "Vouchers");
        if (vSheet != null) {
            for (SpreadsheetFormatParser.ParsedRow row : vSheet.rows()) {
                if (row.rowNumber() <= 1) {
                    continue;
                }
                String vGuid = parsedCellText(row, 0);
                if (vGuid.isBlank()) {
                    continue;
                }
                LocalDate vDate = resolveParsedExcelDate(row, 3, wb.dateSystem(), vSheet.name());
                LocalDate effDate = parsedCellText(row, 4).isBlank()
                    ? vDate
                    : resolveParsedExcelDate(row, 4, wb.dateSystem(), vSheet.name());
                vouchers.add(new ExchangeDtos.JsonExVoucherDto(
                    vGuid,
                    parsedCellText(row, 1),
                    emptyToNull(parsedCellText(row, 2)),
                    vDate,
                    effDate,
                    emptyToNull(parsedCellText(row, 5)),
                    emptyToNull(parsedCellText(row, 6)),
                    emptyToNull(parsedCellText(row, 7)),
                    emptyToNull(parsedCellText(row, 8)),
                    emptyToNull(parsedCellText(row, 9)),
                    linesByVGuid.getOrDefault(vGuid, List.of()),
                    invByVGuid.getOrDefault(vGuid, List.of())
                ));
            }
        }

        return new ExchangeDtos.JsonExDataDto(
            groups, uoms, godowns, stockGroups, stockItems, ledgers, vouchers
        );
    }

    private ExchangeDtos.JsonExDataDto parseMappedParsedWorkbook(
        SpreadsheetFormatParser.ParsedWorkbook wb,
        ExchangeDtos.ExchangeMappingTemplateDto tpl,
        int scale
    ) {
        SpreadsheetFormatParser.ParsedSheet sheet = tpl.sheetName() != null && findSheetByName(wb, tpl.sheetName()) != null
            ? findSheetByName(wb, tpl.sheetName())
            : wb.sheets().getFirst();
        int headerRowNo = Math.max(1, tpl.headerRowIndex());
        SpreadsheetFormatParser.ParsedRow headerRow = sheet.rows().stream()
            .filter(r -> r.rowNumber() == headerRowNo)
            .findFirst()
            .orElse(null);

        int minColIdx = tpl.fromColumn() != null && !tpl.fromColumn().isBlank()
            ? Math.max(0, excelColumnToIndex(tpl.fromColumn().trim().toUpperCase(Locale.ROOT)) - 1)
            : 0;
        int maxColIdx = tpl.toColumn() != null && !tpl.toColumn().isBlank()
            ? Math.max(0, excelColumnToIndex(tpl.toColumn().trim().toUpperCase(Locale.ROOT)) - 1)
            : Integer.MAX_VALUE;
        Map<String, Integer> colByHeader = new HashMap<>();
        if (headerRow != null) {
            for (SpreadsheetFormatParser.ParsedCell cell : headerRow.cells()) {
                int zeroIdx = cell.columnIndex() - 1;
                if (zeroIdx >= minColIdx && zeroIdx <= maxColIdx) {
                    String h = parsedCellText(headerRow, zeroIdx);
                    if (!h.isBlank()) {
                        colByHeader.put(h.trim().toLowerCase(Locale.ROOT), zeroIdx);
                    }
                }
            }
        }

        Map<String, String> fieldToHeader = new HashMap<>();
        for (Map.Entry<String, String> e : tpl.columnMappings().entrySet()) {
            fieldToHeader.put(e.getValue().trim().toLowerCase(Locale.ROOT), e.getKey().trim().toLowerCase(Locale.ROOT));
            fieldToHeader.put(e.getKey().trim().toLowerCase(Locale.ROOT), e.getValue().trim().toLowerCase(Locale.ROOT));
        }

        List<ExchangeDtos.JsonExLedgerDto> ledgers = new ArrayList<>();
        List<ExchangeDtos.JsonExVoucherDto> vouchers = new ArrayList<>();
        Map<String, String> defaults = tpl.defaultValues() == null ? Map.of() : tpl.defaultValues();
        String defaultGroup = firstNonBlank(
            defaults.get("groupName"), defaults.get("group"), defaults.get("parentGroup"), "Sundry Debtors"
        );
        String zeroStr = BigDecimal.ZERO.setScale(scale, RoundingMode.UNNECESSARY).toPlainString();

        if ("LEDGERS".equals(tpl.targetType())) {
            for (SpreadsheetFormatParser.ParsedRow row : sheet.rows()) {
                if (row.rowNumber() <= headerRowNo || isParsedRowExcluded(row, colByHeader, tpl)) {
                    continue;
                }
                String name = mappedParsedCell(row, colByHeader, fieldToHeader, "name", "ledgername", "account name");
                if (name.isBlank()) {
                    continue;
                }
                String grp = mappedParsedCell(
                    row, colByHeader, fieldToHeader, "groupname", "group", "parent", "parentgroup"
                );
                String ob = mappedParsedCell(row, colByHeader, fieldToHeader, "openingbalance", "opening");
                String side = mappedParsedCell(row, colByHeader, fieldToHeader, "openingside", "side");
                String drColVal = mappedParsedCell(
                    row, colByHeader, fieldToHeader, "openingdebit", "debit", "opening dr"
                );
                String crColVal = mappedParsedCell(
                    row, colByHeader, fieldToHeader, "openingcredit", "credit", "opening cr"
                );
                if (ob.isBlank() && (!drColVal.isBlank() || !crColVal.isBlank())) {
                    BigDecimal drAmt = parseExactScaledMoney(drColVal, scale, "openingDebit").abs();
                    BigDecimal crAmt = parseExactScaledMoney(crColVal, scale, "openingCredit").abs();
                    BigDecimal net = crAmt.subtract(drAmt);
                    ob = net.abs().toPlainString();
                    side = net.signum() <= 0 ? "DR" : "CR";
                }
                String billWiseRaw = mappedParsedCell(
                    row, colByHeader, fieldToHeader, "billwise", "maintainbalancesbillbybill"
                );
                boolean billWise = isYes(billWiseRaw)
                    || billWiseRaw.toLowerCase(Locale.ROOT).contains("billwise");
                ledgers.add(new ExchangeDtos.JsonExLedgerDto(
                    UUID.randomUUID().toString(),
                    name,
                    grp.isBlank() ? defaultGroup : grp,
                    ob.isBlank() ? zeroStr : parseExactScaledMoney(ob, scale, "openingBalance").abs().toPlainString(),
                    side.isBlank() ? "DR" : side,
                    billWise,
                    null,
                    null,
                    "NONE",
                    null
                ));
            }
        } else {
            for (SpreadsheetFormatParser.ParsedRow row : sheet.rows()) {
                if (row.rowNumber() <= headerRowNo || isParsedRowExcluded(row, colByHeader, tpl)) {
                    continue;
                }
                String drLedger = mappedParsedCell(
                    row, colByHeader, fieldToHeader, "debitledger", "debit ledger", "drledger"
                );
                String crLedger = mappedParsedCell(
                    row, colByHeader, fieldToHeader, "creditledger", "credit ledger", "crledger"
                );
                String amtRaw = mappedParsedCell(row, colByHeader, fieldToHeader, "amount", "value");
                if (drLedger.isBlank() || crLedger.isBlank() || amtRaw.isBlank()) {
                    continue;
                }
                String amt = parseExactScaledMoney(amtRaw, scale, "voucher.amount").abs().toPlainString();
                String vType = mappedParsedCell(row, colByHeader, fieldToHeader, "vouchertype", "voucher type", "type");
                String vNo = mappedParsedCell(row, colByHeader, fieldToHeader, "vouchernumber", "voucher no", "number");
                Integer dateColIdx = findMappedColIdx(colByHeader, fieldToHeader, "voucherdate", "date");
                LocalDate vDate;
                if (dateColIdx == null || parsedCellText(row, dateColIdx).isBlank()) {
                    vDate = LocalDate.of(2025, 4, 1);
                } else {
                    vDate = resolveParsedExcelDate(row, dateColIdx, wb.dateSystem(), sheet.name());
                }
                String narr = mappedParsedCell(row, colByHeader, fieldToHeader, "narration", "remarks");

                vouchers.add(new ExchangeDtos.JsonExVoucherDto(
                    UUID.randomUUID().toString(),
                    vType.isBlank() ? "Journal" : vType,
                    emptyToNull(vNo),
                    vDate,
                    vDate,
                    "AS_VOUCHER",
                    "NORMAL",
                    null,
                    null,
                    emptyToNull(narr),
                    List.of(
                        new ExchangeDtos.JsonExVoucherLineDto(1, "LEDGER", drLedger, "DR", amt, List.of()),
                        new ExchangeDtos.JsonExVoucherLineDto(2, "LEDGER", crLedger, "CR", amt, List.of())
                    ),
                    List.of()
                ));
            }
        }

        return new ExchangeDtos.JsonExDataDto(
            List.of(), List.of(), List.of(), List.of(), List.of(), ledgers, vouchers
        );
    }

    private static boolean isParsedRowExcluded(
        SpreadsheetFormatParser.ParsedRow row,
        Map<String, Integer> colByHeader,
        ExchangeDtos.ExchangeMappingTemplateDto tpl
    ) {
        if (row == null || tpl.excludeRowColumn() == null || tpl.excludeRowColumn().isBlank()) {
            return false;
        }
        Integer colIdx = colByHeader.get(tpl.excludeRowColumn().trim().toLowerCase(Locale.ROOT));
        if (colIdx == null) {
            return false;
        }
        String cellVal = parsedCellText(row, colIdx);
        String op = tpl.excludeRowOperator() == null
            ? "CONTAINS"
            : tpl.excludeRowOperator().trim().toUpperCase(Locale.ROOT);
        String target = tpl.excludeRowValue() == null ? "" : tpl.excludeRowValue().trim();
        if ("IS_EMPTY".equals(op)) {
            return cellVal.isBlank();
        }
        if ("EQUALS".equals(op)) {
            return cellVal.equalsIgnoreCase(target);
        }
        if ("STARTS_WITH".equals(op)) {
            return cellVal.toLowerCase(Locale.ROOT).startsWith(target.toLowerCase(Locale.ROOT));
        }
        return !target.isEmpty() && cellVal.toLowerCase(Locale.ROOT).contains(target.toLowerCase(Locale.ROOT));
    }

    // =========================================================================
    // Low-Level Utility Helpers
    // =========================================================================

    private void ensureFiscalYearsCoverRange(UUID companyId, UUID actorId, LocalDate minDate, LocalDate maxDate) {
        int startYear = minDate.getMonthValue() >= 4 ? minDate.getYear() : minDate.getYear() - 1;
        int endYear = maxDate.getMonthValue() >= 4 ? maxDate.getYear() : maxDate.getYear() - 1;
        LocalDate minFyStart = LocalDate.of(startYear, 4, 1);

        businessJdbcTemplate.update(
            """
            UPDATE mc_company
               SET financial_year_from = LEAST(financial_year_from, ?),
                   books_beginning_from = LEAST(books_beginning_from, ?),
                   updated_at = clock_timestamp()
             WHERE id = ?
            """,
            minFyStart, minFyStart, companyId
        );

        List<FySpan> spans = businessJdbcTemplate.query(
            "SELECT start_date, end_date FROM mc_fiscal_year WHERE company_id = ?",
            (rs, rowNum) -> new FySpan(
                rs.getObject("start_date", LocalDate.class),
                rs.getObject("end_date", LocalDate.class)
            ),
            companyId
        );

        for (int yr = startYear; yr <= endYear; yr++) {
            LocalDate fyS = LocalDate.of(yr, 4, 1);
            LocalDate fyE = fyS.plusYears(1).minusDays(1);
            boolean exists = spans.stream().anyMatch(s -> !fyE.isBefore(s.start()) && !fyS.isAfter(s.end()));
            if (!exists) {
                String code = "FY" + yr + "-" + String.format("%02d", (yr + 1) % 100);
                String label = "FY " + yr + "-" + String.format("%02d", (yr + 1) % 100);
                fiscalPeriodService.seedFiscalYearWithMonthlyPeriodsInCurrentTx(
                    companyId, actorId, code, label, fyS, fyE
                );
            }
        }
    }

    private ExchangeDtos.ExchangeMappingTemplateDto requireTemplateById(UUID companyId, UUID templateId) {
        List<ExchangeDtos.ExchangeMappingTemplateDto> rows = businessJdbcTemplate.query(
            """
            SELECT id, name, target_type, sheet_name, header_row_index,
                   column_mappings_json, default_values_json, duplicate_handling,
                   active, version_no, created_at
              FROM mc_exchange_mapping_template
             WHERE company_id = ? AND id = ?
            """,
            (rs, rowNum) -> mapTemplateRow(rs),
            companyId,
            templateId
        );
        if (rows.isEmpty()) {
            List<ExchangeDtos.ExchangeMappingTemplateDto> shared = TenantContextHolder.callWithSystemBypass(
                "exchange-load-shared-template",
                () -> businessJdbcTemplate.query(
                    """
                    SELECT id, name, target_type, sheet_name, header_row_index,
                           column_mappings_json, default_values_json, duplicate_handling,
                           active, version_no, created_at
                      FROM mc_exchange_mapping_template
                     WHERE id = ? AND default_values_json->>'__mcMeta_templateScope' = 'ALL_COMPANIES'
                    """,
                    (rs, rowNum) -> mapTemplateRow(rs),
                    templateId
                )
            );
            if (shared != null && !shared.isEmpty()) {
                return shared.getFirst();
            }
            throw new MoneyCraftException(
                HttpStatus.NOT_FOUND,
                "MC-EXG-TEMPLATE-NOT-FOUND",
                "Mapping Template Not Found",
                "Exchange mapping template " + templateId + " was not found."
            );
        }
        return rows.getFirst();
    }

    private ExchangeDtos.ExchangeMappingTemplateDto mapTemplateRow(ResultSet rs) throws SQLException {
        String name = rs.getString("name");
        String targetType = rs.getString("target_type");
        String scope = ("LEDGERS".equals(targetType) || "STOCK_ITEMS".equals(targetType)) ? "MASTERS" : "VOUCHERS";
        Map<String, String> mappings = parseStringMap(rs.getString("column_mappings_json"));
        Map<String, String> rawDefaults = parseStringMap(rs.getString("default_values_json"));
        String tplScope = rawDefaults.getOrDefault(META_SCOPE_KEY, "THIS_COMPANY");
        String fromCol = rawDefaults.get(META_FROM_COL_KEY);
        String toCol = rawDefaults.get(META_TO_COL_KEY);
        String exCol = rawDefaults.get(META_EXCLUDE_COL_KEY);
        String exOp = rawDefaults.get(META_EXCLUDE_OP_KEY);
        String exVal = rawDefaults.get(META_EXCLUDE_VAL_KEY);
        Map<String, String> cleanDefaults = new LinkedHashMap<>();
        for (Map.Entry<String, String> entry : rawDefaults.entrySet()) {
            if (!entry.getKey().startsWith("__mcMeta_")) {
                cleanDefaults.put(entry.getKey(), entry.getValue());
            }
        }
        return new ExchangeDtos.ExchangeMappingTemplateDto(
            rs.getObject("id", UUID.class),
            name,
            name,
            targetType,
            scope,
            rs.getString("sheet_name"),
            rs.getInt("header_row_index"),
            mappings,
            cleanDefaults,
            rs.getString("duplicate_handling"),
            tplScope,
            fromCol,
            toCol,
            exCol,
            exOp,
            exVal,
            rs.getBoolean("active"),
            rs.getLong("version_no"),
            rs.getTimestamp("created_at").toInstant()
        );
    }

    private ExchangeDtos.SyncRuleDto mapSyncRuleRow(ResultSet rs) throws SQLException {
        Map<String, String> meta = parseStringMap(rs.getString("default_values_json"));
        String targetCmpIdRaw = meta.get("targetCompanyId");
        UUID targetCmpId = (targetCmpIdRaw == null || targetCmpIdRaw.isBlank())
            ? null
            : UUID.fromString(targetCmpIdRaw.trim());
        long lastAlter = 0L;
        try {
            lastAlter = Long.parseLong(meta.getOrDefault("lastSyncAlterId", "0"));
        } catch (NumberFormatException ignored) {
            lastAlter = 0L;
        }
        return new ExchangeDtos.SyncRuleDto(
            rs.getObject("id", UUID.class),
            rs.getObject("company_id", UUID.class),
            rs.getString("name"),
            meta.getOrDefault("ruleType", "FULL_SYNC"),
            meta.getOrDefault("direction", "BOTH_WAYS"),
            targetCmpId,
            meta.getOrDefault("targetCompanyGuid", ""),
            meta.getOrDefault("targetCompanyName", "Remote Company"),
            meta.getOrDefault("serverUrl", "http://localhost:18080"),
            meta.getOrDefault("masterDuplicateRule", "MODIFY_WITH_NEW_DATA"),
            Boolean.parseBoolean(meta.getOrDefault("overwriteVoucherByGuid", "false")),
            lastAlter,
            rs.getBoolean("active"),
            rs.getTimestamp("created_at").toInstant()
        );
    }

    private ExistingJournalMeta findJournalBySourceGuid(UUID companyId, String guid) {
        List<ExistingJournalMeta> rows = businessJdbcTemplate.query(
            """
            SELECT id, version_no
              FROM mc_journal
             WHERE company_id = ? AND source_guid = ? AND status NOT IN ('CANCELLED', 'REVERSED')
             ORDER BY created_at DESC, id DESC
            """,
            (rs, rowNum) -> new ExistingJournalMeta(
                rs.getObject("id", UUID.class),
                rs.getLong("version_no")
            ),
            companyId,
            guid
        );
        return rows.isEmpty() ? null : rows.getFirst();
    }

    private ExistingLedgerBalance queryExistingLedgerBalance(UUID companyId, UUID ledgerId, int scale) {
        List<ExistingLedgerBalance> rows = businessJdbcTemplate.query(
            "SELECT opening_balance, trim(opening_side) AS side FROM mc_ledger WHERE company_id = ? AND id = ?",
            (rs, rowNum) -> new ExistingLedgerBalance(
                rs.getBigDecimal("opening_balance").setScale(scale, RoundingMode.HALF_UP),
                rs.getString("side")
            ),
            companyId,
            ledgerId
        );
        return rows.isEmpty()
            ? new ExistingLedgerBalance(BigDecimal.ZERO.setScale(scale, RoundingMode.UNNECESSARY), "DR")
            : rows.getFirst();
    }

    private static String normalizeMasterDuplicateRule(String raw) {
        if (raw == null || raw.isBlank()) {
            return "MODIFY_WITH_NEW_DATA";
        }
        String u = raw.trim().toUpperCase(Locale.ROOT);
        if (u.contains("COMBINE")) {
            return "COMBINE_OPENING_BALANCES";
        }
        if (u.contains("IGNORE") || "SKIP".equals(u)) {
            return "IGNORE_DUPLICATES";
        }
        if (VALID_MASTER_DUP_RULES.contains(u)) {
            return u;
        }
        return "MODIFY_WITH_NEW_DATA";
    }

    private static String normalizeExceptionBehavior(String raw) {
        if (raw == null || raw.isBlank()) {
            return "STOP_AT_FIRST_EXCEPTION";
        }
        String u = raw.trim().toUpperCase(Locale.ROOT);
        if (u.contains("RECORD") || u.contains("CONTINUE")) {
            return "RECORD_EXCEPTIONS_AND_IMPORT";
        }
        if (u.contains("IGNORE")) {
            return "IGNORE_EXCEPTIONS_AND_IMPORT";
        }
        if (VALID_EXCEPTION_BEHAVIORS.contains(u)) {
            return u;
        }
        return "STOP_AT_FIRST_EXCEPTION";
    }

    private List<ExchangeDtos.ImportExceptionItemDto> parseExceptionsFromDiagnostics(String json) {
        if (json == null || json.isBlank()) {
            return List.of();
        }
        try {
            JsonNode root = objectMapper.readTree(json);
            JsonNode excNode = root.get("exceptions");
            if (excNode == null || !excNode.isArray()) {
                return List.of();
            }
            return objectMapper.treeToValue(
                excNode,
                objectMapper.getTypeFactory().constructCollectionType(
                    List.class, ExchangeDtos.ImportExceptionItemDto.class
                )
            );
        } catch (JacksonException ignored) {
            return List.of();
        }
    }

    private ExchangeDtos.ImportExceptionItemDto markExceptionResolved(
        UUID companyId,
        String exceptionId,
        UUID resolvedVoucherId
    ) {
        List<JobDiagRow> jobs = businessJdbcTemplate.query(
            """
            SELECT id, diagnostics_json::text AS diag
              FROM mc_import_job
             WHERE company_id = ? AND error_records_count > 0
             ORDER BY started_at DESC, id DESC
            """,
            (rs, rowNum) -> new JobDiagRow(rs.getObject("id", UUID.class), rs.getString("diag")),
            companyId
        );
        for (JobDiagRow row : jobs) {
            List<ExchangeDtos.ImportExceptionItemDto> items = parseExceptionsFromDiagnostics(row.diag());
            boolean found = false;
            ExchangeDtos.ImportExceptionItemDto resolvedItem = null;
            List<ExchangeDtos.ImportExceptionItemDto> updatedList = new ArrayList<>();
            for (ExchangeDtos.ImportExceptionItemDto item : items) {
                if (exceptionId.equals(item.exceptionId())) {
                    found = true;
                    resolvedItem = new ExchangeDtos.ImportExceptionItemDto(
                        item.exceptionId(),
                        item.jobId(),
                        item.entityType(),
                        item.identifier(),
                        item.errorCode(),
                        item.message(),
                        item.rawPayload(),
                        true,
                        resolvedVoucherId,
                        item.createdAt()
                    );
                    updatedList.add(resolvedItem);
                } else {
                    updatedList.add(item);
                }
            }
            if (found) {
                Map<String, Object> diagMap = new LinkedHashMap<>();
                diagMap.put("sourceCompanyName", "Resolved Exchange Import");
                diagMap.put("exceptions", updatedList);
                businessJdbcTemplate.update(
                    """
                    UPDATE mc_import_job
                       SET diagnostics_json = ?::jsonb
                     WHERE company_id = ? AND id = ?
                    """,
                    toJson(diagMap),
                    companyId,
                    row.id()
                );
                return resolvedItem;
            }
        }
        throw new MoneyCraftException(
            HttpStatus.NOT_FOUND,
            "MC-EXG-EXCEPTION-NOT-FOUND",
            "Import Exception Not Found",
            "Import exception " + exceptionId + " was not found in company " + companyId + "."
        );
    }

    private String queryCompanyName(UUID companyId) {
        return businessJdbcTemplate.queryForObject(
            "SELECT legal_name FROM mc_company WHERE id = ?",
            String.class,
            companyId
        );
    }

    private String resolveVoucherTypeName(UUID companyId, String raw) {
        String clean = raw == null || raw.isBlank() ? "Journal" : raw.trim();
        List<String> rows = businessJdbcTemplate.query(
            "SELECT name FROM mc_voucher_type WHERE company_id = ? AND lower(name) = lower(?)",
            (rs, rowNum) -> rs.getString("name"),
            companyId,
            clean
        );
        return rows.isEmpty() ? "Journal" : rows.getFirst();
    }

    private LedgerRef ensureLedger(
        MoneyCraftPrincipal actor,
        UUID companyId,
        String baseCurrency,
        String name,
        Map<String, LedgerRef> ledgers
    ) {
        String lower = name.toLowerCase(Locale.ROOT);
        LedgerRef existing = ledgers.get(lower);
        if (existing != null) {
            return existing;
        }
        UUID suspenseId = businessJdbcTemplate.queryForObject(
            "SELECT id FROM mc_account_group WHERE company_id = ? AND lower(name) = 'suspense a/c'",
            UUID.class,
            companyId
        );
        CompanyMasterSequenceHelper.AllocatedMasterSeq seq = sequenceHelper.allocateForCreate(companyId, true);
        UUID id = UUID.randomUUID();
        businessJdbcTemplate.update(
            """
            INSERT INTO mc_ledger (
                id, company_id, name, group_id, opening_balance, opening_side, currency_code,
                maintain_balances_bill_by_bill, credit_limit, tax_type, gst_applicability,
                appropriate_for, party_registration_type, is_system_ledger, active,
                master_seq_id, alter_id, version_no, created_by
            ) VALUES (
                ?, ?, ?, ?, 0, 'CR', ?, false, 0, 'NONE', 'NOT_APPLICABLE',
                'NONE', 'UNKNOWN', false, true, ?, ?, 1, ?
            )
            """,
            id, companyId, name, suspenseId, baseCurrency, seq.masterSeqId(), seq.alterId(), actor.principalId()
        );
        LedgerRef created = new LedgerRef(id, name, "LIABILITIES", false);
        ledgers.put(lower, created);
        return created;
    }

    private Map<String, ExistingGroup> loadGroupsMap(UUID companyId) {
        Map<String, ExistingGroup> map = new LinkedHashMap<>();
        businessJdbcTemplate.query(
            "SELECT id, name, nature, depth_level FROM mc_account_group WHERE company_id = ?",
            (rs, rowNum) -> {
                String n = rs.getString("name");
                map.put(n.trim().toLowerCase(Locale.ROOT), new ExistingGroup(
                    rs.getObject("id", UUID.class), n, rs.getString("nature"), rs.getShort("depth_level")
                ));
                return null;
            },
            companyId
        );
        return map;
    }

    private Map<String, LedgerRef> loadLedgersMap(UUID companyId) {
        Map<String, LedgerRef> map = new LinkedHashMap<>();
        businessJdbcTemplate.query(
            """
            SELECT l.id, l.name, COALESCE(g.nature, 'LIABILITIES') AS nature, l.maintain_balances_bill_by_bill
              FROM mc_ledger l
              LEFT JOIN mc_account_group g ON g.company_id = l.company_id AND g.id = l.group_id
             WHERE l.company_id = ?
            """,
            (rs, rowNum) -> {
                String n = rs.getString("name");
                map.put(n.trim().toLowerCase(Locale.ROOT), new LedgerRef(
                    rs.getObject("id", UUID.class), n, rs.getString("nature"),
                    rs.getBoolean("maintain_balances_bill_by_bill")
                ));
                return null;
            },
            companyId
        );
        return map;
    }

    private static ExistingGroup resolveGroup(String groupName, Map<String, ExistingGroup> groups) {
        if (groupName != null && !groupName.isBlank()) {
            ExistingGroup g = groups.get(groupName.trim().toLowerCase(Locale.ROOT));
            if (g != null) {
                return g;
            }
        }
        return groups.getOrDefault("current liabilities", groups.values().stream().findFirst().orElse(null));
    }

    private static String resolveTargetType(String rawTargetType, String rawEntityScope) {
        if (rawTargetType != null && !rawTargetType.isBlank()) {
            String upper = rawTargetType.trim().toUpperCase(Locale.ROOT);
            if (VALID_TARGET_TYPES.contains(upper)) {
                return upper;
            }
        }
        if (rawEntityScope != null && "MASTERS".equalsIgnoreCase(rawEntityScope.trim())) {
            return "LEDGERS";
        }
        return "ACCOUNTING_VOUCHERS";
    }

    private void ensurePrincipalProjected(MoneyCraftPrincipal actor) {
        businessJdbcTemplate.update(
            """
            INSERT INTO mc_principal_projection (principal_id, kind, username, display_name, enabled, version_no)
            VALUES (?, ?, ?, ?, true, 1)
            ON CONFLICT (principal_id) DO NOTHING
            """,
            actor.principalId(),
            actor.kind(),
            actor.username(),
            actor.displayName() == null || actor.displayName().isBlank() ? actor.username() : actor.displayName()
        );
    }

    private static boolean hasAgstRef(ExchangeDtos.JsonExVoucherDto v) {
        if (v.lines() == null) {
            return false;
        }
        for (ExchangeDtos.JsonExVoucherLineDto l : v.lines()) {
            if (l.billAllocations() != null) {
                for (ExchangeDtos.JsonExBillAllocationDto ba : l.billAllocations()) {
                    if ("AGST_REF".equals(normalizeBillAllocType(ba.allocationType()))) {
                        return true;
                    }
                }
            }
        }
        return false;
    }

    private static String normalizeBillAllocType(String raw) {
        if (raw == null || raw.isBlank()) {
            return "NEW_REF";
        }
        String u = raw.trim().toUpperCase(Locale.ROOT);
        if (u.startsWith("AGST") || u.contains("AGAINST")) {
            return "AGST_REF";
        }
        if (u.startsWith("ADV")) {
            return "ADVANCE";
        }
        if (u.contains("ON_ACCOUNT") || u.contains("ON ACCOUNT")) {
            return "ON_ACCOUNT";
        }
        return "NEW_REF";
    }

    private static String toWireBillType(String allocType) {
        if ("AGST_REF".equals(allocType)) {
            return "Agst Ref";
        }
        if ("ADVANCE".equals(allocType)) {
            return "Advance";
        }
        if ("ON_ACCOUNT".equals(allocType)) {
            return "On Account";
        }
        return "New Ref";
    }

    private static String mapCosting(String raw) {
        if (raw == null || raw.isBlank()) {
            return "AVG_COST";
        }
        String u = raw.trim().toUpperCase(Locale.ROOT);
        if (u.contains("FIFO_PERPETUAL")) {
            return "FIFO_PERPETUAL";
        }
        if (u.contains("FIFO")) {
            return "FIFO";
        }
        if (u.contains("LIFO_PERPETUAL")) {
            return "LIFO_PERPETUAL";
        }
        if (u.contains("LIFO")) {
            return "LIFO_ANNUAL";
        }
        if (u.contains("LAST")) {
            return "LAST_PURCHASE_COST";
        }
        if (u.contains("STD")) {
            return "STD_COST";
        }
        if (u.contains("ZERO")) {
            return "AT_ZERO_COST";
        }
        return "AVG_COST";
    }

    private static String sanitizeOptionalGstin(String rawGstin) {
        if (rawGstin == null || rawGstin.isBlank()) {
            return null;
        }
        try {
            return ExactMoneyValidator.validatePartyGstin(rawGstin, null);
        } catch (MoneyCraftException ignored) {
            return null;
        }
    }

    private static void writeRow(Sheet sheet, int rowIdx, String... values) {
        Row row = sheet.createRow(rowIdx);
        for (int c = 0; c < values.length; c++) {
            Cell cell = row.createCell(c);
            cell.setCellValue(values[c] == null ? "" : values[c]);
        }
    }

    private static Integer findMappedColIdx(
        Map<String, Integer> colByHeader,
        Map<String, String> fieldToHeader,
        String... candidateFields
    ) {
        for (String cand : candidateFields) {
            String mappedHeader = fieldToHeader.get(cand);
            if (mappedHeader != null && colByHeader.containsKey(mappedHeader)) {
                return colByHeader.get(mappedHeader);
            }
            if (colByHeader.containsKey(cand)) {
                return colByHeader.get(cand);
            }
        }
        return null;
    }

    private static String mappedParsedCell(
        SpreadsheetFormatParser.ParsedRow row,
        Map<String, Integer> colByHeader,
        Map<String, String> fieldToHeader,
        String... candidateFields
    ) {
        Integer colIdx = findMappedColIdx(colByHeader, fieldToHeader, candidateFields);
        return colIdx == null ? "" : parsedCellText(row, colIdx);
    }

    private static List<Element> directChildrenByTag(Element parent, String tagName) {
        List<Element> list = new ArrayList<>();
        NodeList nl = parent.getChildNodes();
        for (int i = 0; i < nl.getLength(); i++) {
            Node n = nl.item(i);
            if (n instanceof Element el && tagName.equals(el.getTagName())) {
                list.add(el);
            }
        }
        return list;
    }

    private static String childText(Element parent, String tagName) {
        List<Element> children = directChildrenByTag(parent, tagName);
        if (children.isEmpty()) {
            return null;
        }
        String text = children.getFirst().getTextContent();
        return text == null ? null : text.trim();
    }

    private static boolean isYes(String val) {
        return val != null && ("yes".equalsIgnoreCase(val.trim()) || "true".equalsIgnoreCase(val.trim()));
    }

    private static LocalDate parseCompactOrIsoDate(String raw) {
        if (raw == null || raw.isBlank()) {
            return LocalDate.of(2025, 4, 1);
        }
        String t = raw.trim();
        if (t.length() == 8 && t.chars().allMatch(Character::isDigit)) {
            return LocalDate.parse(t, COMPACT_DATE_FMT);
        }
        return LocalDate.parse(t);
    }

    private static String parseLeadingDecimal(String raw, String fallback) {
        if (raw == null || raw.isBlank()) {
            return fallback;
        }
        String trimmed = raw.trim();
        StringBuilder token = new StringBuilder();
        for (int i = 0; i < trimmed.length(); i++) {
            char ch = trimmed.charAt(i);
            if ((ch >= '0' && ch <= '9') || ch == '.' || (ch == '-' && token.isEmpty())) {
                token.append(ch);
            } else if (!token.isEmpty()) {
                break;
            }
        }
        return token.isEmpty() || "-".equals(token.toString()) ? fallback : token.toString();
    }

    private static String escapeXml(String s) {
        if (s == null || s.isEmpty()) {
            return "";
        }
        return s.replace("&", "&amp;")
            .replace("<", "&lt;")
            .replace(">", "&gt;")
            .replace("\"", "&quot;")
            .replace("'", "&apos;");
    }

    private static String nullToEmpty(String s) {
        return s == null ? "" : s;
    }

    private static String emptyToNull(String s) {
        return s == null || s.isBlank() ? null : s;
    }

    private static String firstNonBlank(String... values) {
        for (String v : values) {
            if (v != null && !v.isBlank()) {
                return v.trim();
            }
        }
        return null;
    }

    private static int totalBundleCount(ExchangeDtos.JsonExDataDto b) {
        return b.groups().size() + b.uoms().size() + b.godowns().size()
            + b.stockGroups().size() + b.stockItems().size() + b.ledgers().size() + b.vouchers().size();
    }

    private String toJson(Object obj) {
        try {
            return objectMapper.writeValueAsString(obj);
        } catch (JacksonException ex) {
            throw new IllegalStateException("Failed to serialize exchange JSON", ex);
        }
    }

    private Map<String, String> parseStringMap(String json) {
        if (json == null || json.isBlank()) {
            return Map.of();
        }
        try {
            return objectMapper.readValue(json, new TypeReference<Map<String, String>>() { });
        } catch (JacksonException ignored) {
            return Map.of();
        }
    }

    private List<ExchangeDtos.JsonExBillAllocationDto> parseBillAllocJson(String json) {
        try {
            return objectMapper.readValue(
                json, new TypeReference<List<ExchangeDtos.JsonExBillAllocationDto>>() { }
            );
        } catch (JacksonException ignored) {
            return List.of();
        }
    }

    private record VoucherHeaderRow(UUID id, String guid) {
    }

    private record ExistingGroup(UUID id, String name, String nature, int depth) {
    }

    private record LedgerRef(UUID id, String name, String nature, boolean billWise) {
    }

    private record ItemRef(UUID id, String name, UUID baseUomId) {
    }

    private record UpsertedLedgersResult(Map<String, LedgerRef> byLowerName, int touchedCount, int skippedCount) {
    }

    private record UpsertedItemsResult(Map<String, ItemRef> byLowerName, int createdCount, int skippedCount) {
    }

    private record UpsertedVouchersResult(int importedCount, int updatedCount, int skippedCount) {
    }

    private record ExistingJournalMeta(UUID id, long versionNo) {
    }

    private record ExistingLedgerBalance(BigDecimal balance, String side) {
    }

    private record JobDiagRow(UUID id, String diag) {
    }

    private Map<UUID, List<OpenPartyBillSlice>> loadOpenPartyBillSlices(UUID companyId, LocalDate asOfDate) {
        Map<UUID, List<OpenPartyBillSlice>> byLedger = new LinkedHashMap<>();
        businessJdbcTemplate.query(
            """
            SELECT ba.ledger_id,
                   COALESCE(
                       MIN(COALESCE(ba.due_date, j.effective_date))
                           FILTER (WHERE ba.allocation_type IN ('NEW_REF', 'ADVANCE')),
                       MIN(j.effective_date)
                   ) AS eff_due_date,
                   SUM(CASE WHEN trim(ba.side) = 'DR' THEN ba.amount ELSE -ba.amount END) AS net_dr
              FROM mc_bill_allocation ba
              JOIN mc_journal j
                ON j.company_id = ba.company_id
               AND j.id = ba.journal_id
             WHERE ba.company_id = ?
               AND j.status = 'POSTED'
               AND j.posting_nature = 'NORMAL'
               AND j.effective_date <= ?
               AND ba.bill_name IS NOT NULL
               AND length(trim(ba.bill_name)) > 0
             GROUP BY ba.ledger_id, lower(trim(ba.bill_name))
            """,
            (rs, rowNum) -> {
                UUID ledgerId = rs.getObject("ledger_id", UUID.class);
                LocalDate dueDate = rs.getObject("eff_due_date", LocalDate.class);
                BigDecimal netDr = rs.getBigDecimal("net_dr");
                if (netDr != null && netDr.signum() != 0) {
                    byLedger.computeIfAbsent(ledgerId, k -> new ArrayList<>())
                        .add(new OpenPartyBillSlice(dueDate != null ? dueDate : asOfDate, netDr));
                }
                return null;
            },
            companyId,
            asOfDate
        );
        return byLedger;
    }

    private record OpenPartyBillSlice(LocalDate effectiveDueDate, BigDecimal netDr) {
    }

    private record FySpan(LocalDate start, LocalDate end) {
    }
}
