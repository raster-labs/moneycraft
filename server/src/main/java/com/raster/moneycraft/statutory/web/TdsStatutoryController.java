package com.raster.moneycraft.statutory.web;

import com.raster.moneycraft.foundation.security.MoneyCraftPrincipal;
import com.raster.moneycraft.foundation.security.RbacAuthorizationService;
import com.raster.moneycraft.statutory.dto.StatutoryDtos;
import com.raster.moneycraft.statutory.service.TdsAndEditLogService;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * REST endpoints for TDS Natures (194C, 194J, 194H, 194I, 194Q, 206C & custom sections),
 * Challan ITNS 281 recording, Quarterly Form 26Q return, and Protean FVU 1.2 export.
 */
@RestController
@RequestMapping("/api/v1/companies/{companyId}/tds")
public class TdsStatutoryController {

    private static final MediaType FVU_TEXT_UTF8 = new MediaType("text", "plain", StandardCharsets.UTF_8);

    private final TdsAndEditLogService tdsAndEditLogService;
    private final RbacAuthorizationService rbacAuthorizationService;

    public TdsStatutoryController(
        TdsAndEditLogService tdsAndEditLogService,
        RbacAuthorizationService rbacAuthorizationService
    ) {
        this.tdsAndEditLogService = tdsAndEditLogService;
        this.rbacAuthorizationService = rbacAuthorizationService;
    }

    @GetMapping("/natures")
    public List<StatutoryDtos.TdsNatureDto> listTdsNatures(
        @PathVariable UUID companyId,
        @RequestParam(name = "includeInactive", required = false, defaultValue = "false") boolean includeInactive
    ) {
        MoneyCraftPrincipal principal = rbacAuthorizationService.requireAuthenticatedPrincipal();
        return tdsAndEditLogService.listTdsNatures(principal, companyId, includeInactive);
    }

    @PostMapping("/natures")
    public ResponseEntity<StatutoryDtos.TdsNatureDto> createTdsNature(
        @PathVariable UUID companyId,
        @RequestBody StatutoryDtos.UpsertTdsNatureRequest payload
    ) {
        MoneyCraftPrincipal actor = rbacAuthorizationService.requireAuthenticatedPrincipal();
        StatutoryDtos.TdsNatureDto created =
            tdsAndEditLogService.createTdsNature(actor, companyId, payload);
        return ResponseEntity
            .created(URI.create("/api/v1/companies/" + companyId + "/tds/natures/" + created.id()))
            .eTag("\"v" + created.versionNo() + "\"")
            .body(created);
    }

    @GetMapping("/natures/{natureId:[0-9a-fA-F-]{36}}")
    public ResponseEntity<StatutoryDtos.TdsNatureDto> getTdsNature(
        @PathVariable UUID companyId,
        @PathVariable UUID natureId
    ) {
        MoneyCraftPrincipal principal = rbacAuthorizationService.requireAuthenticatedPrincipal();
        StatutoryDtos.TdsNatureDto dto =
            tdsAndEditLogService.getTdsNature(principal, companyId, natureId);
        return ResponseEntity.ok()
            .eTag("\"v" + dto.versionNo() + "\"")
            .body(dto);
    }

    @PutMapping("/natures/{natureId:[0-9a-fA-F-]{36}}")
    public ResponseEntity<StatutoryDtos.TdsNatureDto> updateTdsNature(
        @PathVariable UUID companyId,
        @PathVariable UUID natureId,
        @RequestHeader(name = "If-Match", required = false) String ifMatchHeader,
        @RequestBody StatutoryDtos.UpsertTdsNatureRequest payload
    ) {
        MoneyCraftPrincipal actor = rbacAuthorizationService.requireAuthenticatedPrincipal();
        StatutoryDtos.TdsNatureDto updated = tdsAndEditLogService.updateTdsNature(
            actor, companyId, natureId, ifMatchHeader, payload
        );
        return ResponseEntity.ok()
            .eTag("\"v" + updated.versionNo() + "\"")
            .body(updated);
    }

    @DeleteMapping("/natures/{natureId:[0-9a-fA-F-]{36}}")
    public ResponseEntity<Void> deleteTdsNature(
        @PathVariable UUID companyId,
        @PathVariable UUID natureId
    ) {
        MoneyCraftPrincipal actor = rbacAuthorizationService.requireAuthenticatedPrincipal();
        tdsAndEditLogService.deleteTdsNature(actor, companyId, natureId);
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/deductions")
    public List<StatutoryDtos.TdsDeductionRowDto> listTdsDeductions(
        @PathVariable UUID companyId,
        @RequestParam(name = "fiscalYearId", required = false) String fiscalYearIdRaw,
        @RequestParam(name = "quarter", required = false) String quarter,
        @RequestParam(name = "sectionCode", required = false) String sectionCode,
        @RequestParam(name = "status", required = false) String status,
        @RequestParam(name = "isTcs", required = false) Boolean isTcs
    ) {
        MoneyCraftPrincipal principal = rbacAuthorizationService.requireAuthenticatedPrincipal();
        return tdsAndEditLogService.listTdsDeductions(
            principal,
            companyId,
            parseOptionalUuid(fiscalYearIdRaw),
            quarter,
            sectionCode,
            status,
            isTcs
        );
    }

    @GetMapping("/challans")
    public List<StatutoryDtos.TdsChallanDto> listTdsChallans(
        @PathVariable UUID companyId,
        @RequestParam(name = "fiscalYearId", required = false) String fiscalYearIdRaw,
        @RequestParam(name = "quarter", required = false) String quarter,
        @RequestParam(name = "sectionCode", required = false) String sectionCode
    ) {
        MoneyCraftPrincipal principal = rbacAuthorizationService.requireAuthenticatedPrincipal();
        return tdsAndEditLogService.listTdsChallans(
            principal,
            companyId,
            parseOptionalUuid(fiscalYearIdRaw),
            quarter,
            sectionCode
        );
    }

    @PostMapping("/challans")
    public ResponseEntity<StatutoryDtos.TdsChallanDto> createTdsChallan(
        @PathVariable UUID companyId,
        @RequestBody StatutoryDtos.CreateTdsChallanRequest payload
    ) {
        MoneyCraftPrincipal actor = rbacAuthorizationService.requireAuthenticatedPrincipal();
        StatutoryDtos.TdsChallanDto created =
            tdsAndEditLogService.createTdsChallan(actor, companyId, payload);
        return ResponseEntity
            .created(URI.create("/api/v1/companies/" + companyId + "/tds/challans/" + created.id()))
            .body(created);
    }

    @PostMapping("/challans/{challanId:[0-9a-fA-F-]{36}}/map")
    public StatutoryDtos.TdsChallanDto mapDeductionsToChallan(
        @PathVariable UUID companyId,
        @PathVariable UUID challanId,
        @RequestBody StatutoryDtos.MapChallanDeductionsRequest payload
    ) {
        MoneyCraftPrincipal actor = rbacAuthorizationService.requireAuthenticatedPrincipal();
        return tdsAndEditLogService.mapDeductionsToChallan(actor, companyId, challanId, payload);
    }

    @GetMapping({"/form26q", "/form-26q"})
    public StatutoryDtos.TdsForm26qReportDto getForm26q(
        @PathVariable UUID companyId,
        @RequestParam(name = "quarter", required = false, defaultValue = "Q1") String quarter,
        @RequestParam(name = "fiscalYearId", required = false) String fiscalYearIdRaw
    ) {
        MoneyCraftPrincipal principal = rbacAuthorizationService.requireAuthenticatedPrincipal();
        return tdsAndEditLogService.getForm26q(
            principal,
            companyId,
            quarter,
            parseOptionalUuid(fiscalYearIdRaw)
        );
    }

    @GetMapping({"/form-27eq", "/form27eq"})
    public StatutoryDtos.TdsForm26qReportDto getForm27eq(
        @PathVariable UUID companyId,
        @RequestParam(name = "quarter", required = false, defaultValue = "Q1") String quarter,
        @RequestParam(name = "fiscalYearId", required = false) String fiscalYearIdRaw
    ) {
        MoneyCraftPrincipal principal = rbacAuthorizationService.requireAuthenticatedPrincipal();
        return tdsAndEditLogService.getForm27eq(
            principal,
            companyId,
            quarter,
            parseOptionalUuid(fiscalYearIdRaw)
        );
    }

    @PostMapping("/validate-fvu")
    public StatutoryDtos.TdsFvuValidationResponseDto validateFvu(
        @PathVariable UUID companyId,
        @RequestParam(name = "quarter", required = false) String quarterParam,
        @RequestParam(name = "fiscalYearId", required = false) String fiscalYearIdParam,
        @RequestParam(name = "formType", required = false) String formTypeParam,
        @RequestBody(required = false) Map<String, Object> body
    ) {
        MoneyCraftPrincipal principal = rbacAuthorizationService.requireAuthenticatedPrincipal();
        String quarter = extractString(quarterParam, body, "quarter", "Q1");
        UUID fiscalYearId = extractUuid(fiscalYearIdParam, body, "fiscalYearId");
        String formType = extractString(formTypeParam, body, "formType", "26Q");
        return tdsAndEditLogService.validateFvu(principal, companyId, quarter, fiscalYearId, formType);
    }

    @PostMapping("/export-fvu")
    public ResponseEntity<byte[]> exportForm26qFvu(
        @PathVariable UUID companyId,
        @RequestParam(name = "quarter", required = false) String quarterParam,
        @RequestParam(name = "fiscalYearId", required = false) String fiscalYearIdParam,
        @RequestParam(name = "formType", required = false) String formTypeParam,
        @RequestParam(name = "fileFormat", required = false) String fileFormatParam,
        @RequestBody(required = false) Map<String, Object> body
    ) {
        MoneyCraftPrincipal actor = rbacAuthorizationService.requireAuthenticatedPrincipal();
        String quarter = extractString(quarterParam, body, "quarter", "Q1");
        UUID fiscalYearId = extractUuid(fiscalYearIdParam, body, "fiscalYearId");
        String formType = extractString(formTypeParam, body, "formType", "26Q");
        String fileFormat = extractString(fileFormatParam, body, "fileFormat", "FVU");

        byte[] fvuBytes = tdsAndEditLogService.exportFormFvu(
            actor,
            companyId,
            quarter,
            fiscalYearId,
            formType,
            fileFormat
        );
        String ext = "TXT".equalsIgnoreCase(fileFormat) ? "txt" : "fvu";
        String filename = "Form" + formType + "_" + quarter + "_" + (fiscalYearId != null ? fiscalYearId : "FY")
            + "." + ext;
        return ResponseEntity.ok()
            .contentType(FVU_TEXT_UTF8)
            .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"" + filename + "\"")
            .body(fvuBytes);
    }

    private static String extractString(String param, Map<String, Object> body, String key, String defaultValue) {
        if (param != null && !param.isBlank()) {
            return param.trim();
        }
        if (body != null && body.get(key) instanceof String s && !s.isBlank()) {
            return s.trim();
        }
        return defaultValue;
    }

    private static UUID extractUuid(String param, Map<String, Object> body, String key) {
        UUID direct = parseOptionalUuid(param);
        if (direct != null) {
            return direct;
        }
        if (body != null && body.get(key) instanceof String s) {
            return parseOptionalUuid(s);
        }
        return null;
    }

    private static UUID parseOptionalUuid(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        String trimmed = raw.trim();
        if (trimmed.length() != 36) {
            return null;
        }
        try {
            return UUID.fromString(trimmed);
        } catch (IllegalArgumentException ex) {
            return null;
        }
    }
}
