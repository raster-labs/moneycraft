package com.raster.moneycraft.statutory.web;

import com.raster.moneycraft.foundation.security.MoneyCraftPrincipal;
import com.raster.moneycraft.foundation.security.RbacAuthorizationService;
import com.raster.moneycraft.statutory.dto.StatutoryDtos;
import com.raster.moneycraft.statutory.service.TdsAndEditLogService;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * REST endpoints for Immutable MCA Rule 3(1) Proviso Edit Log (`Alt+Q`) version timelines,
 * complete 18-entity Explorer (including deleted and cancelled records), redline field diffs,
 * canonical snapshots, and SHA-256 hashes.
 */
@RestController
@RequestMapping("/api/v1/companies/{companyId}/edit-log")
public class EditLogController {

    private final TdsAndEditLogService tdsAndEditLogService;
    private final RbacAuthorizationService rbacAuthorizationService;

    public EditLogController(
        TdsAndEditLogService tdsAndEditLogService,
        RbacAuthorizationService rbacAuthorizationService
    ) {
        this.tdsAndEditLogService = tdsAndEditLogService;
        this.rbacAuthorizationService = rbacAuthorizationService;
    }

    @GetMapping("/explorer")
    public StatutoryDtos.EditLogExplorerResponseDto exploreEditLog(
        @PathVariable UUID companyId,
        @RequestParam(name = "entityType", required = false) String entityType,
        @RequestParam(name = "operation", required = false) String operation,
        @RequestParam(name = "actorId", required = false) UUID actorId,
        @RequestParam(name = "actorPrincipalId", required = false) UUID actorPrincipalId,
        @RequestParam(name = "fromDate", required = false)
        @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate fromDate,
        @RequestParam(name = "toDate", required = false)
        @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate toDate,
        @RequestParam(name = "search", required = false) String search,
        @RequestParam(name = "cursor", required = false) String cursor,
        @RequestParam(name = "limit", required = false) Integer limit
    ) {
        MoneyCraftPrincipal principal = rbacAuthorizationService.requireAuthenticatedPrincipal();
        UUID effectiveActorId = actorId != null ? actorId : actorPrincipalId;
        return tdsAndEditLogService.exploreEditLog(
            principal,
            companyId,
            entityType,
            operation,
            effectiveActorId,
            fromDate,
            toDate,
            search,
            cursor,
            limit
        );
    }

    @GetMapping("/{entityType}/{entityId:[0-9a-fA-F-]{36}}/versions")
    public List<StatutoryDtos.EditLogVersionDto> listEditLogVersions(
        @PathVariable UUID companyId,
        @PathVariable String entityType,
        @PathVariable UUID entityId
    ) {
        MoneyCraftPrincipal principal = rbacAuthorizationService.requireAuthenticatedPrincipal();
        return tdsAndEditLogService.listEditLogVersions(principal, companyId, entityType, entityId);
    }
}
