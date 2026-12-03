package com.raster.moneycraft.statutory.web;

import com.raster.moneycraft.accounting.dto.VoucherDtos;
import com.raster.moneycraft.foundation.security.MoneyCraftPrincipal;
import com.raster.moneycraft.foundation.security.RbacAuthorizationService;
import com.raster.moneycraft.statutory.dto.StatutoryDtos;
import com.raster.moneycraft.statutory.service.EInvoiceAndEWayBillService;
import com.raster.moneycraft.statutory.service.GstAndTdsComputationService;
import com.raster.moneycraft.statutory.service.GstReturnsAndImsService;
import com.raster.moneycraft.statutory.service.StatRulePackAndGstMasterService;
import java.net.URI;
import java.time.LocalDate;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import org.springframework.format.annotation.DateTimeFormat;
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
import org.springframework.web.bind.annotation.RequestMethod;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * REST endpoints for Phase 5 Multi-GSTIN, Signed Statutory Rule Packs, Live GST Compute Preview,
 * Uncertain Transactions, GSTR-1/3B, One-Click GSTR-9 (.xlsx/.json), Rel 7.2 IMS Workbench,
 * and 30-Day Tink-Encrypted NIC e-Invoice / e-Way Bill Connector SPI.
 */
@RestController
@RequestMapping("/api/v1/companies/{companyId}")
public class GstStatutoryController {

    private static final MediaType XLSX_MEDIA_TYPE = MediaType.parseMediaType(
        "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"
    );

    private final StatRulePackAndGstMasterService gstMasterService;
    private final GstAndTdsComputationService gstComputationService;
    private final GstReturnsAndImsService gstReturnsAndImsService;
    private final EInvoiceAndEWayBillService einvoiceAndEwbService;
    private final RbacAuthorizationService rbacAuthorizationService;

    public GstStatutoryController(
        StatRulePackAndGstMasterService gstMasterService,
        GstAndTdsComputationService gstComputationService,
        GstReturnsAndImsService gstReturnsAndImsService,
        EInvoiceAndEWayBillService einvoiceAndEwbService,
        RbacAuthorizationService rbacAuthorizationService
    ) {
        this.gstMasterService = gstMasterService;
        this.gstComputationService = gstComputationService;
        this.gstReturnsAndImsService = gstReturnsAndImsService;
        this.einvoiceAndEwbService = einvoiceAndEwbService;
        this.rbacAuthorizationService = rbacAuthorizationService;
    }

    // -------------------------------------------------------------------------
    // 1. Multi-GSTIN & Signed Statutory Rule Packs
    // -------------------------------------------------------------------------

    @GetMapping("/statutory/rule-packs")
    public List<StatutoryDtos.StatutoryRulePackDto> listRulePacks(
        @PathVariable UUID companyId,
        @RequestParam(name = "asOfDate", required = false)
        @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate asOfDate
    ) {
        MoneyCraftPrincipal principal = rbacAuthorizationService.requireAuthenticatedPrincipal();
        return gstMasterService.listRulePacks(principal, companyId, asOfDate);
    }

    @GetMapping("/gst/registrations")
    public List<StatutoryDtos.GstRegistrationDto> listGstRegistrations(
        @PathVariable UUID companyId,
        @RequestParam(name = "includeInactive", required = false, defaultValue = "false") boolean includeInactive
    ) {
        MoneyCraftPrincipal principal = rbacAuthorizationService.requireAuthenticatedPrincipal();
        return gstMasterService.listGstRegistrations(principal, companyId, includeInactive);
    }

    @PostMapping("/gst/registrations")
    public ResponseEntity<StatutoryDtos.GstRegistrationDto> createGstRegistration(
        @PathVariable UUID companyId,
        @RequestBody StatutoryDtos.UpsertGstRegistrationRequest payload
    ) {
        MoneyCraftPrincipal actor = rbacAuthorizationService.requireAuthenticatedPrincipal();
        StatutoryDtos.GstRegistrationDto created =
            gstMasterService.createGstRegistration(actor, companyId, payload);
        return ResponseEntity
            .created(URI.create("/api/v1/companies/" + companyId + "/gst/registrations/" + created.id()))
            .eTag("v" + created.versionNo())
            .body(created);
    }

    @GetMapping("/gst/registrations/{registrationId:[0-9a-fA-F-]{36}}")
    public ResponseEntity<StatutoryDtos.GstRegistrationDto> getGstRegistration(
        @PathVariable UUID companyId,
        @PathVariable UUID registrationId
    ) {
        MoneyCraftPrincipal principal = rbacAuthorizationService.requireAuthenticatedPrincipal();
        StatutoryDtos.GstRegistrationDto dto =
            gstMasterService.getGstRegistration(principal, companyId, registrationId);
        return ResponseEntity.ok()
            .eTag("v" + dto.versionNo())
            .body(dto);
    }

    @PutMapping("/gst/registrations/{registrationId:[0-9a-fA-F-]{36}}")
    public ResponseEntity<StatutoryDtos.GstRegistrationDto> updateGstRegistration(
        @PathVariable UUID companyId,
        @PathVariable UUID registrationId,
        @RequestHeader(name = "If-Match", required = false) String ifMatchHeader,
        @RequestBody StatutoryDtos.UpsertGstRegistrationRequest payload
    ) {
        MoneyCraftPrincipal actor = rbacAuthorizationService.requireAuthenticatedPrincipal();
        StatutoryDtos.GstRegistrationDto updated = gstMasterService.updateGstRegistration(
            actor,
            companyId,
            registrationId,
            ifMatchHeader,
            payload
        );
        return ResponseEntity.ok()
            .eTag("v" + updated.versionNo())
            .body(updated);
    }

    @DeleteMapping("/gst/registrations/{registrationId:[0-9a-fA-F-]{36}}")
    public ResponseEntity<Void> deleteGstRegistration(
        @PathVariable UUID companyId,
        @PathVariable UUID registrationId
    ) {
        MoneyCraftPrincipal actor = rbacAuthorizationService.requireAuthenticatedPrincipal();
        gstMasterService.deleteGstRegistration(actor, companyId, registrationId);
        return ResponseEntity.noContent().build();
    }

    // -------------------------------------------------------------------------
    // 2. Live GST Compute Preview & Uncertain Transactions (`Ctrl+J`)
    // -------------------------------------------------------------------------

    @PostMapping("/gst/compute-preview")
    public StatutoryDtos.GstComputePreviewResponse computeGstPreview(
        @PathVariable UUID companyId,
        @RequestBody VoucherDtos.UpsertVoucherRequest payload
    ) {
        MoneyCraftPrincipal principal = rbacAuthorizationService.requireAuthenticatedPrincipal();
        return gstComputationService.computePreview(principal, companyId, payload);
    }

    @GetMapping("/gst/uncertain-transactions")
    public List<StatutoryDtos.UncertainTransactionDto> listUncertainTransactions(
        @PathVariable UUID companyId,
        @RequestParam(name = "fromDate", required = false)
        @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate fromDate,
        @RequestParam(name = "toDate", required = false)
        @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate toDate,
        @RequestParam(name = "gstRegistrationId", required = false) UUID gstRegistrationId
    ) {
        MoneyCraftPrincipal principal = rbacAuthorizationService.requireAuthenticatedPrincipal();
        return gstComputationService.listUncertainTransactions(
            principal,
            companyId,
            fromDate,
            toDate,
            gstRegistrationId
        );
    }

    @PostMapping("/gst/uncertain-transactions/{voucherId:[0-9a-fA-F-]{36}}/resolve")
    public StatutoryDtos.UncertainTransactionDto resolveUncertainTransaction(
        @PathVariable UUID companyId,
        @PathVariable UUID voucherId,
        @RequestBody StatutoryDtos.ResolveGstUncertainRequest payload
    ) {
        MoneyCraftPrincipal actor = rbacAuthorizationService.requireAuthenticatedPrincipal();
        return gstComputationService.resolveUncertainTransaction(actor, companyId, voucherId, payload);
    }

    @PostMapping("/gst/uncertain-transactions/{voucherId:[0-9a-fA-F-]{36}}/accept-conflict")
    public StatutoryDtos.UncertainTransactionDto acceptUncertainConflict(
        @PathVariable UUID companyId,
        @PathVariable UUID voucherId,
        @RequestBody(required = false) StatutoryDtos.AcceptGstConflictRequest payload
    ) {
        MoneyCraftPrincipal actor = rbacAuthorizationService.requireAuthenticatedPrincipal();
        return gstComputationService.acceptUncertainConflict(actor, companyId, voucherId, payload);
    }

    // -------------------------------------------------------------------------
    // 3. GST Returns (`GSTR-1`, `GSTR-2B`, `GSTR-3B`, One-Click `GSTR-9`)
    // -------------------------------------------------------------------------

    @GetMapping("/gst/gstr1")
    public StatutoryDtos.Gstr1ReportDto getGstr1(
        @PathVariable UUID companyId,
        @RequestParam(name = "fromDate", required = false)
        @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate fromDate,
        @RequestParam(name = "toDate", required = false)
        @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate toDate,
        @RequestParam(name = "gstRegistrationId", required = false) UUID gstRegistrationId
    ) {
        MoneyCraftPrincipal principal = rbacAuthorizationService.requireAuthenticatedPrincipal();
        return gstReturnsAndImsService.getGstr1(
            principal,
            companyId,
            fromDate,
            toDate,
            gstRegistrationId
        );
    }

    @PostMapping("/gst/gstr1/export")
    public ResponseEntity<byte[]> exportGstr1(
        @PathVariable UUID companyId,
        @RequestParam(name = "fromDate", required = false)
        @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate fromDateParam,
        @RequestParam(name = "toDate", required = false)
        @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate toDateParam,
        @RequestParam(name = "gstRegistrationId", required = false) UUID gstRegistrationIdParam,
        @RequestBody(required = false) Map<String, Object> body
    ) {
        MoneyCraftPrincipal principal = rbacAuthorizationService.requireAuthenticatedPrincipal();
        LocalDate fromDate = fromDateParam != null ? fromDateParam : parseDateFromMap(body, "fromDate");
        LocalDate toDate = toDateParam != null ? toDateParam : parseDateFromMap(body, "toDate");
        UUID gstRegId = gstRegistrationIdParam != null
            ? gstRegistrationIdParam
            : parseUuidFromMap(body, "gstRegistrationId");

        byte[] jsonBytes = gstReturnsAndImsService.exportGstr1Json(
            principal,
            companyId,
            fromDate,
            toDate,
            gstRegId
        );
        String filename = "GSTR1_" + (toDate != null ? toDate.toString() : "return") + ".json";
        return ResponseEntity.ok()
            .contentType(MediaType.APPLICATION_JSON)
            .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"" + filename + "\"")
            .body(jsonBytes);
    }

    @PostMapping({"/gst/gstr2b/import", "/gst/gstr2b/import-json"})
    public StatutoryDtos.Gstr2bReconciliationResponseDto importGstr2b(
        @PathVariable UUID companyId,
        @RequestBody StatutoryDtos.Gstr2bImportRequest payload
    ) {
        MoneyCraftPrincipal actor = rbacAuthorizationService.requireAuthenticatedPrincipal();
        return gstReturnsAndImsService.importGstr2b(actor, companyId, payload);
    }

    @GetMapping({"/gst/gstr2b/reconciliation", "/gst/gstr2b"})
    public StatutoryDtos.Gstr2bReconciliationResponseDto getGstr2bReconciliation(
        @PathVariable UUID companyId,
        @RequestParam(name = "gstRegistrationId", required = false) UUID gstRegistrationId,
        @RequestParam(name = "returnPeriod", required = false) String returnPeriod,
        @RequestParam(name = "status", required = false) String status,
        @RequestParam(name = "tolerance", required = false) String tolerance
    ) {
        MoneyCraftPrincipal principal = rbacAuthorizationService.requireAuthenticatedPrincipal();
        return gstReturnsAndImsService.getGstr2bReconciliation(
            principal,
            companyId,
            gstRegistrationId,
            returnPeriod,
            status,
            tolerance
        );
    }

    @PostMapping("/gst/gstr2b/{entryId:[0-9a-fA-F-]{36}}/match")
    public StatutoryDtos.Gstr2bReconciliationRowDto matchGstr2bEntry(
        @PathVariable UUID companyId,
        @PathVariable UUID entryId,
        @RequestBody StatutoryDtos.Gstr2bMatchRequest payload
    ) {
        MoneyCraftPrincipal actor = rbacAuthorizationService.requireAuthenticatedPrincipal();
        return gstReturnsAndImsService.matchGstr2bEntry(actor, companyId, entryId, payload);
    }

    @GetMapping("/gst/gstr3b")
    public StatutoryDtos.Gstr3bReportDto getGstr3b(
        @PathVariable UUID companyId,
        @RequestParam(name = "fromDate", required = false)
        @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate fromDate,
        @RequestParam(name = "toDate", required = false)
        @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate toDate,
        @RequestParam(name = "returnPeriod", required = false) String returnPeriod,
        @RequestParam(name = "gstRegistrationId", required = false) UUID gstRegistrationId
    ) {
        MoneyCraftPrincipal principal = rbacAuthorizationService.requireAuthenticatedPrincipal();
        return gstReturnsAndImsService.getGstr3b(
            principal,
            companyId,
            fromDate,
            toDate,
            returnPeriod,
            gstRegistrationId
        );
    }

    @PostMapping("/gst/gstr3b/export")
    public ResponseEntity<byte[]> exportGstr3b(
        @PathVariable UUID companyId,
        @RequestParam(name = "fromDate", required = false)
        @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate fromDateParam,
        @RequestParam(name = "toDate", required = false)
        @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate toDateParam,
        @RequestParam(name = "returnPeriod", required = false) String returnPeriodParam,
        @RequestParam(name = "gstRegistrationId", required = false) UUID gstRegistrationIdParam,
        @RequestBody(required = false) Map<String, Object> body
    ) {
        MoneyCraftPrincipal principal = rbacAuthorizationService.requireAuthenticatedPrincipal();
        LocalDate fromDate = fromDateParam != null ? fromDateParam : parseDateFromMap(body, "fromDate");
        LocalDate toDate = toDateParam != null ? toDateParam : parseDateFromMap(body, "toDate");
        String returnPeriod = returnPeriodParam != null && !returnPeriodParam.isBlank()
            ? returnPeriodParam
            : parseStringFromMap(body, "returnPeriod");
        UUID gstRegId = gstRegistrationIdParam != null
            ? gstRegistrationIdParam
            : parseUuidFromMap(body, "gstRegistrationId");

        byte[] jsonBytes = gstReturnsAndImsService.exportGstr3bJson(
            principal,
            companyId,
            fromDate,
            toDate,
            returnPeriod,
            gstRegId
        );
        String suffix = returnPeriod != null ? returnPeriod : (toDate != null ? toDate.toString() : "return");
        return ResponseEntity.ok()
            .contentType(MediaType.APPLICATION_JSON)
            .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"GSTR3B_" + suffix + ".json\"")
            .body(jsonBytes);
    }

    @GetMapping("/gst/gstr9")
    public StatutoryDtos.Gstr9ReportDto getGstr9(
        @PathVariable UUID companyId,
        @RequestParam(name = "fiscalYearId", required = false) String fiscalYearIdRaw,
        @RequestParam(name = "gstRegistrationId", required = false) UUID gstRegistrationId,
        @RequestParam(name = "sections", required = false, defaultValue = "ALL_SECTIONS") String sections
    ) {
        MoneyCraftPrincipal principal = rbacAuthorizationService.requireAuthenticatedPrincipal();
        return gstReturnsAndImsService.getGstr9(
            principal,
            companyId,
            parseOptionalUuid(fiscalYearIdRaw),
            gstRegistrationId,
            sections
        );
    }

    @PostMapping("/gst/gstr9/export")
    public ResponseEntity<byte[]> exportGstr9(
        @PathVariable UUID companyId,
        @RequestParam(name = "fiscalYearId", required = false) String fiscalYearIdParam,
        @RequestParam(name = "gstRegistrationId", required = false) UUID gstRegistrationIdParam,
        @RequestParam(name = "sections", required = false) String sectionsParam,
        @RequestParam(name = "format", required = false) String formatParam,
        @RequestBody(required = false) Map<String, Object> body
    ) {
        MoneyCraftPrincipal principal = rbacAuthorizationService.requireAuthenticatedPrincipal();
        UUID fiscalYearId = parseOptionalUuid(fiscalYearIdParam) != null
            ? parseOptionalUuid(fiscalYearIdParam)
            : parseUuidFromMap(body, "fiscalYearId");
        UUID gstRegId = gstRegistrationIdParam != null
            ? gstRegistrationIdParam
            : parseUuidFromMap(body, "gstRegistrationId");
        String rawSections = sectionsParam != null && !sectionsParam.isBlank()
            ? sectionsParam
            : parseStringFromMap(body, "sections");
        Object bodyFormat = body == null ? null : body.get("format");
        String rawFormat = formatParam != null && !formatParam.isBlank()
            ? formatParam
            : (bodyFormat instanceof String fmtStr && !fmtStr.isBlank() ? fmtStr : "XLSX");
        String normalizedFormat = rawFormat.trim().toUpperCase(Locale.ROOT);

        byte[] payload = gstReturnsAndImsService.exportGstr9(
            principal,
            companyId,
            fiscalYearId,
            gstRegId,
            rawSections,
            normalizedFormat
        );
        boolean isJson = "JSON".equals(normalizedFormat);
        String ext = isJson ? "json" : "xlsx";
        String filename = "GSTR9_" + (fiscalYearId != null ? fiscalYearId : "annual") + "." + ext;
        return ResponseEntity.ok()
            .contentType(isJson ? MediaType.APPLICATION_JSON : XLSX_MEDIA_TYPE)
            .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"" + filename + "\"")
            .body(payload);
    }

    // -------------------------------------------------------------------------
    // 4. Rel 7.2 IMS (Invoice Management System) Reconciliation & GSTIN Lookup
    // -------------------------------------------------------------------------

    @PostMapping("/gst/ims/import-json")
    public List<StatutoryDtos.ImsInvoiceDto> importImsJson(
        @PathVariable UUID companyId,
        @RequestBody StatutoryDtos.ImsImportRequest payload
    ) {
        MoneyCraftPrincipal actor = rbacAuthorizationService.requireAuthenticatedPrincipal();
        return gstReturnsAndImsService.importImsJson(actor, companyId, payload);
    }

    @GetMapping("/gst/ims/invoices")
    public List<StatutoryDtos.ImsInvoiceDto> listImsInvoices(
        @PathVariable UUID companyId,
        @RequestParam(name = "returnPeriod", required = false) String returnPeriod,
        @RequestParam(name = "gstRegistrationId", required = false) UUID gstRegistrationId,
        @RequestParam(name = "docType", required = false) String docType,
        @RequestParam(name = "imsSection", required = false) String imsSection
    ) {
        MoneyCraftPrincipal principal = rbacAuthorizationService.requireAuthenticatedPrincipal();
        return gstReturnsAndImsService.listImsInvoices(
            principal,
            companyId,
            returnPeriod,
            gstRegistrationId,
            docType,
            imsSection
        );
    }

    @GetMapping("/gst/ims/books-view")
    public List<StatutoryDtos.ImsBooksViewRowDto> listImsBooksView(
        @PathVariable UUID companyId,
        @RequestParam(name = "gstRegistrationId", required = false) UUID gstRegistrationId,
        @RequestParam(name = "returnPeriod", required = false) String returnPeriod
    ) {
        MoneyCraftPrincipal principal = rbacAuthorizationService.requireAuthenticatedPrincipal();
        return gstReturnsAndImsService.listImsBooksView(principal, companyId, gstRegistrationId, returnPeriod);
    }

    @PostMapping("/gst/ims/actions")
    public StatutoryDtos.ImsInvoiceDto applyImsAction(
        @PathVariable UUID companyId,
        @RequestBody StatutoryDtos.ImsActionRequest payload
    ) {
        MoneyCraftPrincipal actor = rbacAuthorizationService.requireAuthenticatedPrincipal();
        return gstReturnsAndImsService.applyImsAction(actor, companyId, payload);
    }

    @PostMapping("/gst/ims/actions/batch")
    public StatutoryDtos.ImsBatchActionResponse applyImsBatchAction(
        @PathVariable UUID companyId,
        @RequestBody StatutoryDtos.ImsBatchActionRequest payload
    ) {
        MoneyCraftPrincipal actor = rbacAuthorizationService.requireAuthenticatedPrincipal();
        return gstReturnsAndImsService.applyImsBatchAction(actor, companyId, payload);
    }

    @PostMapping("/gst/ims/export-json")
    public ResponseEntity<byte[]> exportImsOfflineJson(
        @PathVariable UUID companyId,
        @RequestParam(name = "returnPeriod", required = false) String returnPeriodParam,
        @RequestParam(name = "gstRegistrationId", required = false) UUID gstRegistrationIdParam,
        @RequestBody(required = false) Map<String, Object> body
    ) {
        MoneyCraftPrincipal principal = rbacAuthorizationService.requireAuthenticatedPrincipal();
        String returnPeriod = returnPeriodParam != null && !returnPeriodParam.isBlank()
            ? returnPeriodParam
            : parseStringFromMap(body, "returnPeriod");
        UUID gstRegId = gstRegistrationIdParam != null
            ? gstRegistrationIdParam
            : parseUuidFromMap(body, "gstRegistrationId");
        byte[] jsonBytes = gstReturnsAndImsService.exportImsOfflineJson(
            principal, companyId, returnPeriod, gstRegId
        );
        String filename = "IMS_ACTIONS_" + (returnPeriod != null ? returnPeriod : "current") + ".json";
        return ResponseEntity.ok()
            .contentType(MediaType.APPLICATION_JSON)
            .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"" + filename + "\"")
            .body(jsonBytes);
    }

    @PostMapping("/gst/gstin-lookup")
    public StatutoryDtos.GstinLookupResponse lookupGstin(
        @PathVariable UUID companyId,
        @RequestBody StatutoryDtos.GstinLookupRequest payload
    ) {
        MoneyCraftPrincipal principal = rbacAuthorizationService.requireAuthenticatedPrincipal();
        return gstReturnsAndImsService.lookupGstin(principal, companyId, payload);
    }

    // -------------------------------------------------------------------------
    // 5. 30-Day Tink-Encrypted NIC e-Invoice & e-Way Bill Registers + SPI
    // -------------------------------------------------------------------------

    @GetMapping("/gst/einvoice")
    public List<StatutoryDtos.EinvoiceRegisterRowDto> listEinvoiceRegister(
        @PathVariable UUID companyId,
        @RequestParam(name = "fromDate", required = false)
        @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate fromDate,
        @RequestParam(name = "toDate", required = false)
        @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate toDate,
        @RequestParam(name = "status", required = false) String status,
        @RequestParam(name = "gstRegistrationId", required = false) UUID gstRegistrationId
    ) {
        MoneyCraftPrincipal principal = rbacAuthorizationService.requireAuthenticatedPrincipal();
        return einvoiceAndEwbService.listEinvoiceRegister(
            principal, companyId, fromDate, toDate, status, gstRegistrationId
        );
    }

    @PostMapping("/gst/einvoice/{voucherId:[0-9a-fA-F-]{36}}/generate")
    public StatutoryDtos.EinvoiceGenerateResponse generateEinvoice(
        @PathVariable UUID companyId,
        @PathVariable UUID voucherId,
        @RequestParam(name = "enforce30DayWindow", required = false, defaultValue = "true")
        boolean enforce30DayWindow
    ) {
        MoneyCraftPrincipal actor = rbacAuthorizationService.requireAuthenticatedPrincipal();
        return einvoiceAndEwbService.generateEInvoice(actor, companyId, voucherId, enforce30DayWindow);
    }

    @PostMapping("/gst/einvoice/{voucherId:[0-9a-fA-F-]{36}}/cancel")
    public StatutoryDtos.EinvoiceGenerateResponse cancelEinvoice(
        @PathVariable UUID companyId,
        @PathVariable UUID voucherId,
        @RequestBody StatutoryDtos.EinvoiceCancelRequest payload
    ) {
        MoneyCraftPrincipal actor = rbacAuthorizationService.requireAuthenticatedPrincipal();
        return einvoiceAndEwbService.cancelEInvoice(actor, companyId, voucherId, payload);
    }

    @PostMapping("/gst/einvoice/import-offline")
    public List<StatutoryDtos.EinvoiceGenerateResponse> importEinvoiceOffline(
        @PathVariable UUID companyId,
        @RequestBody StatutoryDtos.EinvoiceOfflineImportRequest payload
    ) {
        MoneyCraftPrincipal actor = rbacAuthorizationService.requireAuthenticatedPrincipal();
        return einvoiceAndEwbService.importEinvoiceOffline(actor, companyId, payload);
    }

    @PostMapping("/gst/einvoice/export-offline-json")
    public ResponseEntity<byte[]> exportEinvoiceOfflineJson(
        @PathVariable UUID companyId,
        @RequestBody(required = false) StatutoryDtos.OfflineBulkExportRequest payload
    ) {
        MoneyCraftPrincipal principal = rbacAuthorizationService.requireAuthenticatedPrincipal();
        byte[] jsonBytes = einvoiceAndEwbService.exportEInvoiceOfflineJson(
            principal,
            companyId,
            payload
        );
        return ResponseEntity.ok()
            .contentType(MediaType.APPLICATION_JSON)
            .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"einvoice_bulk_offline.json\"")
            .body(jsonBytes);
    }

    @GetMapping({"/gst/eway-bill", "/gst/ewaybill"})
    public List<StatutoryDtos.EwayBillRegisterRowDto> listEwayBillRegister(
        @PathVariable UUID companyId,
        @RequestParam(name = "fromDate", required = false)
        @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate fromDate,
        @RequestParam(name = "toDate", required = false)
        @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate toDate,
        @RequestParam(name = "status", required = false) String status,
        @RequestParam(name = "gstRegistrationId", required = false) UUID gstRegistrationId
    ) {
        MoneyCraftPrincipal principal = rbacAuthorizationService.requireAuthenticatedPrincipal();
        return einvoiceAndEwbService.listEwayBillRegister(
            principal, companyId, fromDate, toDate, status, gstRegistrationId
        );
    }

    @PostMapping({
        "/gst/eway-bill/{voucherId:[0-9a-fA-F-]{36}}/generate",
        "/gst/ewaybill/{voucherId:[0-9a-fA-F-]{36}}/generate"
    })
    public StatutoryDtos.EwayBillGenerateResponse generateEwayBill(
        @PathVariable UUID companyId,
        @PathVariable UUID voucherId,
        @RequestBody(required = false) StatutoryDtos.EwayBillGenerateRequest payload
    ) {
        MoneyCraftPrincipal actor = rbacAuthorizationService.requireAuthenticatedPrincipal();
        return einvoiceAndEwbService.generateEWayBill(actor, companyId, voucherId, payload);
    }

    @PostMapping({
        "/gst/eway-bill/{voucherId:[0-9a-fA-F-]{36}}/cancel",
        "/gst/ewaybill/{voucherId:[0-9a-fA-F-]{36}}/cancel"
    })
    public StatutoryDtos.EwayBillGenerateResponse cancelEwayBill(
        @PathVariable UUID companyId,
        @PathVariable UUID voucherId,
        @RequestBody StatutoryDtos.EwayBillCancelRequest payload
    ) {
        MoneyCraftPrincipal actor = rbacAuthorizationService.requireAuthenticatedPrincipal();
        return einvoiceAndEwbService.cancelEWayBill(actor, companyId, voucherId, payload);
    }

    @RequestMapping(
        value = {
            "/gst/eway-bill/{voucherId:[0-9a-fA-F-]{36}}/part-b",
            "/gst/ewaybill/{voucherId:[0-9a-fA-F-]{36}}/part-b",
            "/gst/eway-bill/{voucherId:[0-9a-fA-F-]{36}}/update-part-b",
            "/gst/ewaybill/{voucherId:[0-9a-fA-F-]{36}}/update-part-b"
        },
        method = {RequestMethod.PUT, RequestMethod.POST}
    )
    public StatutoryDtos.EwayBillGenerateResponse updateEwayBillPartB(
        @PathVariable UUID companyId,
        @PathVariable UUID voucherId,
        @RequestBody StatutoryDtos.EwayBillPartBUpdateRequest payload
    ) {
        MoneyCraftPrincipal actor = rbacAuthorizationService.requireAuthenticatedPrincipal();
        return einvoiceAndEwbService.updateEWayBillPartB(actor, companyId, voucherId, payload);
    }

    @PostMapping({
        "/gst/eway-bill/{voucherId:[0-9a-fA-F-]{36}}/extend",
        "/gst/ewaybill/{voucherId:[0-9a-fA-F-]{36}}/extend",
        "/gst/eway-bill/{voucherId:[0-9a-fA-F-]{36}}/extend-validity",
        "/gst/ewaybill/{voucherId:[0-9a-fA-F-]{36}}/extend-validity"
    })
    public StatutoryDtos.EwayBillGenerateResponse extendEwayBillValidity(
        @PathVariable UUID companyId,
        @PathVariable UUID voucherId,
        @RequestBody StatutoryDtos.EwayBillExtendRequest payload
    ) {
        MoneyCraftPrincipal actor = rbacAuthorizationService.requireAuthenticatedPrincipal();
        return einvoiceAndEwbService.extendEWayBillValidity(actor, companyId, voucherId, payload);
    }

    @PostMapping({"/gst/eway-bill/import-offline", "/gst/ewaybill/import-offline"})
    public List<StatutoryDtos.EwayBillGenerateResponse> importEwayBillOffline(
        @PathVariable UUID companyId,
        @RequestBody StatutoryDtos.EwayBillOfflineImportRequest payload
    ) {
        MoneyCraftPrincipal actor = rbacAuthorizationService.requireAuthenticatedPrincipal();
        return einvoiceAndEwbService.importEWayBillOffline(actor, companyId, payload);
    }

    @PostMapping({"/gst/eway-bill/export-offline-json", "/gst/ewaybill/export-offline-json"})
    public ResponseEntity<byte[]> exportEwayBillOfflineJson(
        @PathVariable UUID companyId,
        @RequestBody(required = false) StatutoryDtos.OfflineBulkExportRequest payload
    ) {
        MoneyCraftPrincipal principal = rbacAuthorizationService.requireAuthenticatedPrincipal();
        byte[] jsonBytes = einvoiceAndEwbService.exportEWayBillOfflineJson(
            principal,
            companyId,
            payload
        );
        return ResponseEntity.ok()
            .contentType(MediaType.APPLICATION_JSON)
            .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"ewaybill_bulk_offline.json\"")
            .body(jsonBytes);
    }

    private String parseStringFromMap(Map<String, Object> body, String key) {
        if (body == null) {
            return null;
        }
        Object raw = body.get(key);
        if (raw instanceof String str && !str.isBlank()) {
            return str.trim();
        }
        return null;
    }

    private LocalDate parseDateFromMap(Map<String, Object> body, String key) {
        if (body == null) {
            return null;
        }
        Object raw = body.get(key);
        if (raw instanceof String str && !str.isBlank()) {
            return LocalDate.parse(str.trim());
        }
        return null;
    }

    private UUID parseUuidFromMap(Map<String, Object> body, String key) {
        if (body == null) {
            return null;
        }
        Object raw = body.get(key);
        if (raw instanceof String str && !str.isBlank()) {
            return parseOptionalUuid(str);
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
