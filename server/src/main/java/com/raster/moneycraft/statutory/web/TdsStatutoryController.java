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

    @GetMapping("/form26q")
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

    @PostMapping("/export-fvu")
    public ResponseEntity<byte[]> exportForm26qFvu(
        @PathVariable UUID companyId,
        @RequestParam(name = "quarter", required = false) String quarterParam,
        @RequestParam(name = "fiscalYearId", required = false) String fiscalYearIdParam,
        @RequestBody(required = false) Map<String, Object> body
    ) {
        MoneyCraftPrincipal actor = rbacAuthorizationService.requireAuthenticatedPrincipal();
        Object bodyQuarter = body == null ? null : body.get("quarter");
        Object bodyFy = body == null ? null : body.get("fiscalYearId");
        String quarter = quarterParam != null && !quarterParam.isBlank()
            ? quarterParam
            : (bodyQuarter instanceof String qStr && !qStr.isBlank() ? qStr : "Q1");
        UUID fiscalYearId = parseOptionalUuid(fiscalYearIdParam) != null
            ? parseOptionalUuid(fiscalYearIdParam)
            : (bodyFy instanceof String fyStr ? parseOptionalUuid(fyStr) : null);

        byte[] fvuBytes = tdsAndEditLogService.exportForm26qFvu(
            actor,
            companyId,
            quarter,
            fiscalYearId
        );
        String filename = "Form26Q_" + quarter + "_" + (fiscalYearId != null ? fiscalYearId : "FY") + ".fvu";
        return ResponseEntity.ok()
            .contentType(FVU_TEXT_UTF8)
            .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"" + filename + "\"")
            .body(fvuBytes);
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
