package com.raster.moneycraft.desktop.client;

import com.raster.moneycraft.desktop.auth.PlatformSecretStoreCredentialVault;
import com.raster.moneycraft.desktop.client.dto.AccountBookReportDto;
import com.raster.moneycraft.desktop.client.dto.ApproveVoucherCommand;
import com.raster.moneycraft.desktop.client.dto.BalanceSheetReportDto;
import com.raster.moneycraft.desktop.client.dto.BankingDtos;
import com.raster.moneycraft.desktop.client.dto.CoaTreeDto;
import com.raster.moneycraft.desktop.client.dto.CompanyDto;
import com.raster.moneycraft.desktop.client.dto.CompanyF12ConfigDto;
import com.raster.moneycraft.desktop.client.dto.CreateCompanyCommand;
import com.raster.moneycraft.desktop.client.dto.CreateLedgerCommand;
import com.raster.moneycraft.desktop.client.dto.CursorPageDto;
import com.raster.moneycraft.desktop.client.dto.FinancialReportDtos;
import com.raster.moneycraft.desktop.client.dto.GovernmentVaultDtos;
import com.raster.moneycraft.desktop.client.dto.GstComputePreviewDto;
import com.raster.moneycraft.desktop.client.dto.LedgerDto;
import com.raster.moneycraft.desktop.client.dto.MasterDtos;
import com.raster.moneycraft.desktop.client.dto.NextVoucherNumberDto;
import com.raster.moneycraft.desktop.client.dto.OpenBillDto;
import com.raster.moneycraft.desktop.client.dto.ProfitAndLossReportDto;
import com.raster.moneycraft.desktop.client.dto.RejectVoucherCommand;
import com.raster.moneycraft.desktop.client.dto.StatutoryDtos;
import com.raster.moneycraft.desktop.client.dto.StockBatchDto;
import com.raster.moneycraft.desktop.client.dto.SupplyChainDtos;
import com.raster.moneycraft.desktop.client.dto.SystemStatusDto;
import com.raster.moneycraft.desktop.client.dto.TrialBalanceReportDto;
import com.raster.moneycraft.desktop.client.dto.UnusedVoucherNumberDto;
import com.raster.moneycraft.desktop.client.dto.UpsertVoucherCommand;
import com.raster.moneycraft.desktop.client.dto.VoucherDto;
import com.raster.moneycraft.desktop.client.dto.VoucherSummaryDto;
import com.raster.moneycraft.desktop.client.dto.Wave8AdminDataOpsDtos;
import com.raster.moneycraft.desktop.client.dto.Wave8MigrationExchangeDtos;
import com.raster.moneycraft.desktop.preferences.UiPreferencesEnvelopeDto;
import com.raster.moneycraft.desktop.preferences.UiPreferencesV2Dto;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.math.BigDecimal;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;
import java.util.function.Supplier;
import javax.swing.SwingUtilities;
import tools.jackson.core.JacksonException;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.JsonNode;

/**
 * Non-blocking Java 25 {@link HttpClient} transport for the MoneyCraft 1.0.0 desktop client (SWG-001).
 * Executes all serialization and network operations off the Swing Event Dispatch Thread and marshals
 * UI callbacks onto {@link SwingUtilities#invokeLater(Runnable)}.
 */
public final class DesktopApiClient implements AutoCloseable {

    private static final byte[] PDF_MAGIC = {'%', 'P', 'D', 'F', '-'};

    private final DesktopClientConfig config;
    private final DesktopJcsCanonicalizer canonicalizer;
    private final Supplier<Optional<String>> accessTokenSupplier;
    private final ExecutorService ioExecutor;
    private final HttpClient httpClient;
    private final Map<UUID, MutationIntention> unresolvedMutations = new ConcurrentHashMap<>();
    private final AtomicBoolean lastCallExecutedOffEdt = new AtomicBoolean(false);
    private volatile Consumer<ApiProblemException> quarantineListener;

    public DesktopApiClient(
        DesktopClientConfig config,
        Supplier<Optional<String>> accessTokenSupplier
    ) {
        this(config, new DesktopJcsCanonicalizer(), accessTokenSupplier);
    }

    public DesktopApiClient(
        DesktopClientConfig config,
        DesktopJcsCanonicalizer canonicalizer,
        Supplier<Optional<String>> accessTokenSupplier
    ) {
        this.config = Objects.requireNonNull(config, "config must not be null");
        this.canonicalizer = Objects.requireNonNull(canonicalizer, "canonicalizer must not be null");
        this.accessTokenSupplier = Objects.requireNonNull(accessTokenSupplier, "accessTokenSupplier must not be null");
        this.ioExecutor = Executors.newThreadPerTaskExecutor(
            Thread.ofVirtual().name("mc-desktop-io-", 0).factory()
        );

        HttpClient.Builder builder = HttpClient.newBuilder()
            .connectTimeout(config.connectTimeout())
            .followRedirects(HttpClient.Redirect.NEVER)
            .executor(ioExecutor);
        if (config.sslContext() != null) {
            builder.sslContext(config.sslContext());
        }
        if ("https".equalsIgnoreCase(config.baseApiUri().getScheme())) {
            builder.sslParameters(config.verifiedSslParameters());
        }
        this.httpClient = builder.build();
    }

    public DesktopClientConfig config() {
        return config;
    }

    public DesktopJcsCanonicalizer canonicalizer() {
        return canonicalizer;
    }

    public boolean wasLastCallExecutedOffEdt() {
        return lastCallExecutedOffEdt.get();
    }

    public Map<UUID, MutationIntention> unresolvedMutations() {
        return Collections.unmodifiableMap(new LinkedHashMap<>(unresolvedMutations));
    }

    public void clearTransientStateOnLogout() {
        unresolvedMutations.clear();
    }

    /**
     * Registers a UI callback notified on the EDT whenever any backend endpoint rejects a call
     * with HTTP {@code 503 MC-SYSTEM-QUARANTINED} ({@code GAP-W6-SWG-002}).
     */
    public void setQuarantineListener(Consumer<ApiProblemException> listener) {
        this.quarantineListener = listener;
    }

    /**
     * Marshals completion of an asynchronous background API operation onto the Swing EDT.
     */
    public static <T> void deliverOnEdt(
        CompletableFuture<T> future,
        Consumer<T> onSuccess,
        Consumer<Throwable> onError
    ) {
        Objects.requireNonNull(future, "future must not be null");
        Objects.requireNonNull(onSuccess, "onSuccess must not be null");
        Objects.requireNonNull(onError, "onError must not be null");
        future.whenComplete((result, error) -> SwingUtilities.invokeLater(() -> {
            if (error != null) {
                Throwable unwrapped = error instanceof CompletionException && error.getCause() != null
                    ? error.getCause()
                    : error;
                onError.accept(unwrapped);
            } else {
                onSuccess.accept(result);
            }
        }));
    }

    public CompletableFuture<SystemStatusDto> getSystemStatus() {
        return sendGetJson("/api/v1/system/status", false, new TypeReference<>() {
        });
    }

    public CompletableFuture<List<CompanyDto>> listCompanies() {
        return sendGetJson("/api/v1/companies", true, new TypeReference<>() {
        });
    }

    /**
     * Delivers an async completion onto the Swing EDT only if {@link ContextEpochGuard} confirms
     * the originating window, authority, company, and view context is still current (S-04, AT-ITER110-027).
     */
    public static <T> void deliverOnEdtIfCurrent(
        ContextEpochGuard epochGuard,
        ContextEpochGuard.EpochSnapshot expectedSnapshot,
        CompletableFuture<T> future,
        Consumer<T> onSuccess,
        Consumer<Throwable> onError,
        Runnable onStaleDiscarded
    ) {
        Objects.requireNonNull(epochGuard, "epochGuard must not be null");
        Objects.requireNonNull(expectedSnapshot, "expectedSnapshot must not be null");
        deliverOnEdt(
            future,
            result -> {
                if (epochGuard.isCurrent(expectedSnapshot)) {
                    onSuccess.accept(result);
                } else if (onStaleDiscarded != null) {
                    onStaleDiscarded.run();
                }
            },
            err -> {
                if (epochGuard.isCurrent(expectedSnapshot)) {
                    onError.accept(err);
                } else if (onStaleDiscarded != null) {
                    onStaleDiscarded.run();
                }
            }
        );
    }

    public CompletableFuture<VersionedResponse<CompanyDto>> createCompany(
        CreateCompanyCommand command,
        UUID intentionId
    ) {
        Objects.requireNonNull(command, "command must not be null");
        UUID resolvedIntention = intentionId == null ? UUID.randomUUID() : intentionId;
        String idempotencyKey = canonicalizer.deriveIdempotencyKey("company.create", resolvedIntention, command);
        return sendMutationJson(
            resolvedIntention,
            "company.create",
            "POST",
            "/api/v1/companies",
            command,
            idempotencyKey,
            null,
            CompanyDto.class
        );
    }

    public CompletableFuture<VersionedResponse<CompanyF12ConfigDto>> getF12Config(UUID companyId) {
        Objects.requireNonNull(companyId, "companyId must not be null");
        return CompletableFuture.supplyAsync(() -> {
            recordOffEdtExecution();
            URI uri = resolvePath("/api/v1/companies/" + companyId + "/f12-config");
            HttpRequest req = baseRequest(uri, true).GET().build();
            return executeJsonVersioned(req, CompanyF12ConfigDto.class);
        }, ioExecutor);
    }

    public CompletableFuture<VersionedResponse<CompanyF12ConfigDto>> updateF12Config(
        UUID companyId,
        CompanyF12ConfigDto payload,
        String ifMatchEtag,
        UUID intentionId
    ) {
        Objects.requireNonNull(companyId, "companyId must not be null");
        Objects.requireNonNull(payload, "payload must not be null");
        UUID resolvedIntention = intentionId == null ? UUID.randomUUID() : intentionId;
        String idempotencyKey = canonicalizer.deriveIdempotencyKey("company.f12Config", resolvedIntention, payload);
        return sendMutationJson(
            resolvedIntention,
            "company.f12Config",
            "PUT",
            "/api/v1/companies/" + companyId + "/f12-config",
            payload,
            idempotencyKey,
            ifMatchEtag,
            CompanyF12ConfigDto.class
        );
    }

    public CompletableFuture<VersionedResponse<CompanyDto>> updateCompanyFeatures(
        UUID companyId,
        CreateCompanyCommand command,
        String ifMatchEtag,
        UUID intentionId
    ) {
        Objects.requireNonNull(companyId, "companyId must not be null");
        Objects.requireNonNull(command, "command must not be null");
        if (ifMatchEtag == null || ifMatchEtag.isBlank()) {
            throw new IllegalArgumentException("If-Match ETag is required when updating F11 Company Features.");
        }
        UUID resolvedIntention = intentionId == null ? UUID.randomUUID() : intentionId;
        String idempotencyKey = canonicalizer.deriveIdempotencyKey("company.alter", resolvedIntention, command);
        return sendMutationJson(
            resolvedIntention,
            "company.alter",
            "PUT",
            "/api/v1/companies/" + companyId,
            command,
            idempotencyKey,
            ifMatchEtag,
            CompanyDto.class
        );
    }

    public CompletableFuture<VersionedResponse<UiPreferencesEnvelopeDto>> getAccountUiPreferences() {
        return CompletableFuture.supplyAsync(() -> {
            recordOffEdtExecution();
            URI uri = resolvePath("/api/v1/me/ui-preferences");
            HttpRequest req = baseRequest(uri, true).GET().build();
            return executeJsonVersioned(req, UiPreferencesEnvelopeDto.class);
        }, ioExecutor);
    }

    public CompletableFuture<VersionedResponse<UiPreferencesEnvelopeDto>> patchAccountUiPreferences(
        UiPreferencesEnvelopeDto.PatchRequest patchRequest,
        String ifMatchEtag,
        UUID idempotencyUuid
    ) {
        Objects.requireNonNull(patchRequest, "patchRequest must not be null");
        Objects.requireNonNull(idempotencyUuid, "idempotencyUuid must not be null");
        if (ifMatchEtag == null || ifMatchEtag.isBlank()) {
            throw new IllegalArgumentException("If-Match ETag is required for PATCH /api/v1/me/ui-preferences.");
        }
        return sendMutationJson(
            idempotencyUuid,
            "preferences.update",
            "PATCH",
            "/api/v1/me/ui-preferences",
            patchRequest,
            idempotencyUuid.toString(),
            ifMatchEtag,
            UiPreferencesEnvelopeDto.class
        );
    }

    public CompletableFuture<CoaTreeDto> getChartOfAccountsTree(UUID companyId) {
        Objects.requireNonNull(companyId, "companyId must not be null");
        return sendGetJson(
            "/api/v1/companies/" + companyId + "/chart-of-accounts/tree",
            true,
            new TypeReference<>() {
            }
        );
    }

    public CompletableFuture<CursorPageDto<LedgerDto>> listLedgers(
        UUID companyId,
        String query,
        String cursor,
        Integer limit
    ) {
        return listLedgers(companyId, query, cursor, limit, false);
    }

    public CompletableFuture<CursorPageDto<LedgerDto>> listLedgers(
        UUID companyId,
        String query,
        String cursor,
        Integer limit,
        boolean includeInactive
    ) {
        Objects.requireNonNull(companyId, "companyId must not be null");
        Map<String, String> params = new LinkedHashMap<>();
        if (query != null && !query.isBlank()) {
            params.put("q", query);
        }
        if (cursor != null && !cursor.isBlank()) {
            params.put("cursor", cursor);
        }
        if (limit != null) {
            params.put("limit", limit.toString());
        }
        if (includeInactive) {
            params.put("includeInactive", "true");
        }
        return sendGetJson(
            buildPathWithQuery("/api/v1/companies/" + companyId + "/ledgers", params),
            true,
            new TypeReference<>() {
            }
        );
    }

    public CompletableFuture<VersionedResponse<LedgerDto>> createLedger(
        UUID companyId,
        CreateLedgerCommand command,
        UUID intentionId
    ) {
        Objects.requireNonNull(companyId, "companyId must not be null");
        Objects.requireNonNull(command, "command must not be null");
        UUID resolvedIntention = intentionId == null ? UUID.randomUUID() : intentionId;
        String idempotencyKey = canonicalizer.deriveIdempotencyKey("ledger.create", resolvedIntention, command);
        return sendMutationJson(
            resolvedIntention,
            "ledger.create",
            "POST",
            "/api/v1/companies/" + companyId + "/ledgers",
            command,
            idempotencyKey,
            null,
            LedgerDto.class
        );
    }

    public CompletableFuture<CursorPageDto<VoucherSummaryDto>> listVouchers(
        UUID companyId,
        LocalDate fromDate,
        LocalDate toDate,
        String cursor,
        Integer limit
    ) {
        return listVouchers(
            companyId,
            fromDate,
            toDate,
            null,
            null,
            null,
            null,
            null,
            null,
            null,
            cursor,
            limit
        );
    }

    public CompletableFuture<CursorPageDto<VoucherSummaryDto>> listVouchers(
        UUID companyId,
        LocalDate fromDate,
        LocalDate toDate,
        UUID voucherTypeId,
        String voucherCategory,
        UUID ledgerId,
        String status,
        Boolean includeOptional,
        Boolean includeCancelled,
        Boolean includePostDated,
        String cursor,
        Integer limit
    ) {
        Objects.requireNonNull(companyId, "companyId must not be null");
        Map<String, String> params = new LinkedHashMap<>();
        if (fromDate != null) {
            params.put("fromDate", fromDate.toString());
        }
        if (toDate != null) {
            params.put("toDate", toDate.toString());
        }
        if (voucherTypeId != null) {
            params.put("voucherTypeId", voucherTypeId.toString());
        }
        if (voucherCategory != null && !voucherCategory.isBlank()) {
            params.put("voucherCategory", voucherCategory.trim());
        }
        if (ledgerId != null) {
            params.put("ledgerId", ledgerId.toString());
        }
        if (status != null && !status.isBlank()) {
            params.put("status", status.trim());
        }
        if (includeOptional != null) {
            params.put("includeOptional", includeOptional.toString());
        }
        if (includeCancelled != null) {
            params.put("includeCancelled", includeCancelled.toString());
        }
        if (includePostDated != null) {
            params.put("includePostDated", includePostDated.toString());
        }
        if (cursor != null && !cursor.isBlank()) {
            params.put("cursor", cursor);
        }
        if (limit != null) {
            params.put("limit", limit.toString());
        }
        return sendGetJson(
            buildPathWithQuery("/api/v1/companies/" + companyId + "/vouchers", params),
            true,
            new TypeReference<>() {
            }
        );
    }

    public CompletableFuture<VersionedResponse<VoucherDto>> getVoucher(UUID companyId, UUID voucherId) {
        Objects.requireNonNull(companyId, "companyId must not be null");
        Objects.requireNonNull(voucherId, "voucherId must not be null");
        return CompletableFuture.supplyAsync(() -> {
            recordOffEdtExecution();
            URI uri = resolvePath("/api/v1/companies/" + companyId + "/vouchers/" + voucherId);
            HttpRequest.Builder req = baseRequest(uri, true).GET();
            return executeJsonVersioned(req.build(), VoucherDto.class);
        }, ioExecutor);
    }

    public CompletableFuture<VersionedResponse<VoucherDto>> createVoucher(
        UUID companyId,
        UpsertVoucherCommand command,
        UUID intentionId
    ) {
        Objects.requireNonNull(companyId, "companyId must not be null");
        Objects.requireNonNull(command, "command must not be null");
        UUID resolvedIntention = intentionId == null ? UUID.randomUUID() : intentionId;
        String idempotencyKey = canonicalizer.deriveIdempotencyKey("voucher.create", resolvedIntention, command);
        return sendMutationJson(
            resolvedIntention,
            "voucher.create",
            "POST",
            "/api/v1/companies/" + companyId + "/vouchers",
            command,
            idempotencyKey,
            null,
            VoucherDto.class
        );
    }

    public CompletableFuture<VersionedResponse<VoucherDto>> updateVoucher(
        UUID companyId,
        UUID voucherId,
        UpsertVoucherCommand command,
        String ifMatchEtag,
        UUID intentionId
    ) {
        Objects.requireNonNull(companyId, "companyId must not be null");
        Objects.requireNonNull(voucherId, "voucherId must not be null");
        Objects.requireNonNull(command, "command must not be null");
        if (ifMatchEtag == null || ifMatchEtag.isBlank()) {
            throw new IllegalArgumentException("If-Match ETag is mandatory for optimistic concurrency on voucher updates.");
        }
        UUID resolvedIntention = intentionId == null ? UUID.randomUUID() : intentionId;
        String idempotencyKey = canonicalizer.deriveIdempotencyKey("voucher.update", resolvedIntention, command);
        return sendMutationJson(
            resolvedIntention,
            "voucher.update",
            "PUT",
            "/api/v1/companies/" + companyId + "/vouchers/" + voucherId,
            command,
            idempotencyKey,
            ifMatchEtag,
            VoucherDto.class
        );
    }

    public CompletableFuture<VersionedResponse<VoucherDto>> approveVoucher(
        UUID companyId,
        UUID voucherId,
        ApproveVoucherCommand command,
        String ifMatchEtag,
        UUID intentionId
    ) {
        Objects.requireNonNull(companyId, "companyId must not be null");
        Objects.requireNonNull(voucherId, "voucherId must not be null");
        ApproveVoucherCommand body = command == null ? new ApproveVoucherCommand(Boolean.FALSE, null) : command;
        UUID resolvedIntention = intentionId == null ? UUID.randomUUID() : intentionId;
        String idempotencyKey = canonicalizer.deriveIdempotencyKey("voucher.approve", resolvedIntention, body);
        return sendMutationJson(
            resolvedIntention,
            "voucher.approve",
            "POST",
            "/api/v1/companies/" + companyId + "/vouchers/" + voucherId + "/approve",
            body,
            idempotencyKey,
            ifMatchEtag,
            VoucherDto.class
        );
    }

    public CompletableFuture<VersionedResponse<VoucherDto>> rejectVoucher(
        UUID companyId,
        UUID voucherId,
        RejectVoucherCommand command,
        String ifMatchEtag,
        UUID intentionId
    ) {
        Objects.requireNonNull(companyId, "companyId must not be null");
        Objects.requireNonNull(voucherId, "voucherId must not be null");
        RejectVoucherCommand body = command == null ? new RejectVoucherCommand("Rejected by checker") : command;
        UUID resolvedIntention = intentionId == null ? UUID.randomUUID() : intentionId;
        String idempotencyKey = canonicalizer.deriveIdempotencyKey("voucher.reject", resolvedIntention, body);
        return sendMutationJson(
            resolvedIntention,
            "voucher.reject",
            "POST",
            "/api/v1/companies/" + companyId + "/vouchers/" + voucherId + "/reject",
            body,
            idempotencyKey,
            ifMatchEtag,
            VoucherDto.class
        );
    }

    public CompletableFuture<Void> deleteVoucher(
        UUID companyId,
        UUID voucherId,
        String ifMatchEtag,
        UUID intentionId
    ) {
        Objects.requireNonNull(companyId, "companyId must not be null");
        Objects.requireNonNull(voucherId, "voucherId must not be null");
        UUID resolvedIntention = intentionId == null ? UUID.randomUUID() : intentionId;
        String idempotencyKey = canonicalizer.deriveIdempotencyKey("voucher.delete", resolvedIntention, voucherId.toString());
        return sendDeleteWithHeaders(
            "/api/v1/companies/" + companyId + "/vouchers/" + voucherId,
            idempotencyKey,
            ifMatchEtag
        );
    }

    public CompletableFuture<List<UnusedVoucherNumberDto>> listUnusedVoucherNumbers(
        UUID companyId,
        UUID voucherTypeId,
        String voucherTypeName
    ) {
        Objects.requireNonNull(companyId, "companyId must not be null");
        Map<String, String> params = new LinkedHashMap<>();
        if (voucherTypeId != null) {
            params.put("voucherTypeId", voucherTypeId.toString());
        }
        if (voucherTypeName != null && !voucherTypeName.isBlank()) {
            params.put("voucherTypeName", voucherTypeName.trim());
        }
        return sendGetJson(
            buildPathWithQuery("/api/v1/companies/" + companyId + "/vouchers/unused-numbers", params),
            true,
            new TypeReference<>() {
            }
        );
    }

    public CompletableFuture<VersionedResponse<VoucherDto>> postVoucher(
        UUID companyId,
        UUID voucherId,
        String ifMatchEtag,
        UUID intentionId
    ) {
        Objects.requireNonNull(companyId, "companyId must not be null");
        Objects.requireNonNull(voucherId, "voucherId must not be null");
        Map<String, Object> emptyBody = Map.of();
        UUID resolvedIntention = intentionId == null ? UUID.randomUUID() : intentionId;
        String idempotencyKey = canonicalizer.deriveIdempotencyKey("voucher.post", resolvedIntention, voucherId.toString());
        return sendMutationJson(
            resolvedIntention,
            "voucher.post",
            "POST",
            "/api/v1/companies/" + companyId + "/vouchers/" + voucherId + "/post",
            emptyBody,
            idempotencyKey,
            ifMatchEtag,
            VoucherDto.class
        );
    }

    /**
     * Retries an unresolved mutation using its exact original Idempotency-Key, If-Match header,
     * and wire payload (UX-009 / AT09-SWG-001-B). Never allocates a second financial key.
     */
    public <T> CompletableFuture<VersionedResponse<T>> retryUncertainMutation(
        MutationIntention intention,
        Class<T> responseType
    ) {
        Objects.requireNonNull(intention, "intention must not be null");
        Objects.requireNonNull(responseType, "responseType must not be null");
        return CompletableFuture.supplyAsync(() -> {
            recordOffEdtExecution();
            return executeMutationIntention(intention, responseType);
        }, ioExecutor);
    }

    public CompletableFuture<TrialBalanceReportDto> getTrialBalance(
        UUID companyId,
        LocalDate fromDate,
        LocalDate toDate,
        boolean includeOptional
    ) {
        return getTrialBalance(companyId, fromDate, toDate, includeOptional, false, "UNITS");
    }

    public CompletableFuture<TrialBalanceReportDto> getTrialBalance(
        UUID companyId,
        LocalDate fromDate,
        LocalDate toDate,
        boolean includeOptional,
        boolean includePostDated,
        String roundingScale
    ) {
        Objects.requireNonNull(companyId, "companyId must not be null");
        Map<String, String> params = new LinkedHashMap<>();
        if (fromDate != null) {
            params.put("fromDate", fromDate.toString());
        }
        if (toDate != null) {
            params.put("toDate", toDate.toString());
        }
        params.put("includeOptional", Boolean.toString(includeOptional));
        if (includePostDated) {
            params.put("includePostDated", "true");
        }
        if (roundingScale != null && !roundingScale.isBlank() && !"UNITS".equalsIgnoreCase(roundingScale)) {
            params.put("roundingScale", roundingScale);
        }
        return sendGetJson(
            buildPathWithQuery("/api/v1/companies/" + companyId + "/reports/trial-balance", params),
            true,
            new TypeReference<>() {
            }
        );
    }

    public CompletableFuture<BalanceSheetReportDto> getBalanceSheet(
        UUID companyId,
        LocalDate asOfDate,
        String format,
        boolean includeOptional
    ) {
        return getBalanceSheet(companyId, asOfDate, format, includeOptional, false, "UNITS");
    }

    public CompletableFuture<BalanceSheetReportDto> getBalanceSheet(
        UUID companyId,
        LocalDate asOfDate,
        String format,
        boolean includeOptional,
        boolean includePostDated,
        String roundingScale
    ) {
        Objects.requireNonNull(companyId, "companyId must not be null");
        Map<String, String> params = new LinkedHashMap<>();
        if (asOfDate != null) {
            params.put("asOfDate", asOfDate.toString());
        }
        if (format != null && !format.isBlank()) {
            params.put("format", format);
        }
        params.put("includeOptional", Boolean.toString(includeOptional));
        if (includePostDated) {
            params.put("includePostDated", "true");
        }
        if (roundingScale != null && !roundingScale.isBlank()) {
            params.put("roundingScale", roundingScale);
        }
        return sendGetJson(
            buildPathWithQuery("/api/v1/companies/" + companyId + "/reports/balance-sheet", params),
            true,
            new TypeReference<>() {
            }
        );
    }

    public CompletableFuture<AccountBookReportDto> getAccountBookReport(
        UUID companyId,
        String bookType,
        UUID groupId,
        LocalDate fromDate,
        LocalDate toDate
    ) {
        return getAccountBookReport(companyId, bookType, groupId, null, fromDate, toDate, false, false, false, "UNITS");
    }

    public CompletableFuture<AccountBookReportDto> getAccountBookReport(
        UUID companyId,
        String bookType,
        UUID groupId,
        UUID ledgerId,
        LocalDate fromDate,
        LocalDate toDate
    ) {
        return getAccountBookReport(companyId, bookType, groupId, ledgerId, fromDate, toDate, false, false, false, "UNITS");
    }

    public CompletableFuture<AccountBookReportDto> getAccountBookReport(
        UUID companyId,
        String bookType,
        UUID groupId,
        UUID ledgerId,
        LocalDate fromDate,
        LocalDate toDate,
        boolean columnar,
        boolean includeOptional,
        boolean includePostDated,
        String roundingScale
    ) {
        Objects.requireNonNull(companyId, "companyId must not be null");
        Objects.requireNonNull(bookType, "bookType must not be null");
        Map<String, String> params = new LinkedHashMap<>();
        params.put("bookType", bookType);
        if (groupId != null) {
            params.put("groupId", groupId.toString());
        }
        if (ledgerId != null) {
            params.put("ledgerId", ledgerId.toString());
        }
        if (fromDate != null) {
            params.put("fromDate", fromDate.toString());
        }
        if (toDate != null) {
            params.put("toDate", toDate.toString());
        }
        if (columnar) {
            params.put("columnar", "true");
        }
        if (includeOptional) {
            params.put("includeOptional", "true");
        }
        if (includePostDated) {
            params.put("includePostDated", "true");
        }
        if (roundingScale != null && !roundingScale.isBlank() && !"UNITS".equalsIgnoreCase(roundingScale)) {
            params.put("roundingScale", roundingScale);
        }
        return sendGetJson(
            buildPathWithQuery("/api/v1/companies/" + companyId + "/reports/account-books", params),
            true,
            new TypeReference<>() {
            }
        );
    }

    public CompletableFuture<AccountBookReportDto.ExceptionReportDto> getExceptionReport(
        UUID companyId,
        String exceptionType,
        LocalDate fromDate,
        LocalDate toDate
    ) {
        return getExceptionReport(companyId, exceptionType, fromDate, toDate, null);
    }

    public CompletableFuture<AccountBookReportDto.ExceptionReportDto> getExceptionReport(
        UUID companyId,
        String exceptionType,
        LocalDate fromDate,
        LocalDate toDate,
        LocalDate asOfDate
    ) {
        Objects.requireNonNull(companyId, "companyId must not be null");
        Objects.requireNonNull(exceptionType, "exceptionType must not be null");
        Map<String, String> params = new LinkedHashMap<>();
        params.put("type", exceptionType);
        if (fromDate != null) {
            params.put("fromDate", fromDate.toString());
        }
        if (toDate != null) {
            params.put("toDate", toDate.toString());
        }
        if (asOfDate != null) {
            params.put("asOfDate", asOfDate.toString());
        }
        return sendGetJson(
            buildPathWithQuery("/api/v1/companies/" + companyId + "/reports/exceptions", params),
            true,
            new TypeReference<>() {
            }
        );
    }

    public CompletableFuture<AccountBookReportDto.StatisticsReportDto> getStatisticsReport(
        UUID companyId,
        LocalDate fromDate,
        LocalDate toDate
    ) {
        Objects.requireNonNull(companyId, "companyId must not be null");
        Map<String, String> params = new LinkedHashMap<>();
        if (fromDate != null) {
            params.put("fromDate", fromDate.toString());
        }
        if (toDate != null) {
            params.put("toDate", toDate.toString());
        }
        return sendGetJson(
            buildPathWithQuery("/api/v1/companies/" + companyId + "/reports/statistics", params),
            true,
            new TypeReference<>() {
            }
        );
    }

    public CompletableFuture<AccountBookReportDto.StockQueryReportDto> getStockQueryReport(
        UUID companyId,
        UUID stockItemId,
        LocalDate fromDate,
        LocalDate toDate
    ) {
        Objects.requireNonNull(companyId, "companyId must not be null");
        Map<String, String> params = new LinkedHashMap<>();
        if (stockItemId != null) {
            params.put("stockItemId", stockItemId.toString());
        }
        if (fromDate != null) {
            params.put("fromDate", fromDate.toString());
        }
        if (toDate != null) {
            params.put("toDate", toDate.toString());
        }
        return sendGetJson(
            buildPathWithQuery("/api/v1/companies/" + companyId + "/reports/stock-query", params),
            true,
            new TypeReference<>() {
            }
        );
    }

    public CompletableFuture<SupplyChainDtos.StockQuery360ReportDto> getStockQueryTyped(
        UUID companyId,
        UUID stockItemId,
        LocalDate fromDate,
        LocalDate toDate
    ) {
        Objects.requireNonNull(companyId, "companyId must not be null");
        Map<String, String> params = new LinkedHashMap<>();
        if (stockItemId != null) {
            params.put("stockItemId", stockItemId.toString());
        }
        if (fromDate != null) {
            params.put("fromDate", fromDate.toString());
        }
        if (toDate != null) {
            params.put("toDate", toDate.toString());
        }
        return sendGetJson(
            buildPathWithQuery("/api/v1/companies/" + companyId + "/reports/stock-query", params),
            true,
            new TypeReference<>() {
            }
        );
    }

    public CompletableFuture<AccountBookReportDto.AdjacentVoucherDto> getAdjacentVoucher(
        UUID companyId,
        UUID currentVoucherId,
        String voucherCategory,
        LocalDate voucherDate,
        String direction
    ) {
        return getAdjacentVoucher(companyId, currentVoucherId, null, voucherCategory, voucherDate, direction);
    }

    public CompletableFuture<AccountBookReportDto.AdjacentVoucherDto> getAdjacentVoucher(
        UUID companyId,
        UUID currentVoucherId,
        UUID voucherTypeId,
        String voucherCategory,
        LocalDate voucherDate,
        String direction
    ) {
        Objects.requireNonNull(companyId, "companyId must not be null");
        Objects.requireNonNull(direction, "direction must not be null");
        Map<String, String> params = new LinkedHashMap<>();
        if (currentVoucherId != null) {
            params.put("currentVoucherId", currentVoucherId.toString());
        }
        if (voucherTypeId != null) {
            params.put("voucherTypeId", voucherTypeId.toString());
        }
        if (voucherCategory != null && !voucherCategory.isBlank()) {
            params.put("voucherCategory", voucherCategory);
        }
        if (voucherDate != null) {
            params.put("voucherDate", voucherDate.toString());
        }
        params.put("direction", direction);
        return sendGetJson(
            buildPathWithQuery("/api/v1/companies/" + companyId + "/vouchers/adjacent", params),
            true,
            new TypeReference<>() {
            }
        );
    }

    public CompletableFuture<AccountBookReportDto.LastNarrationDto> getLastNarration(
        UUID companyId,
        UUID voucherTypeId,
        String voucherCategory,
        UUID ledgerId
    ) {
        Objects.requireNonNull(companyId, "companyId must not be null");
        Map<String, String> params = new LinkedHashMap<>();
        if (voucherTypeId != null) {
            params.put("voucherTypeId", voucherTypeId.toString());
        }
        if (voucherCategory != null && !voucherCategory.isBlank()) {
            params.put("voucherCategory", voucherCategory);
        }
        if (ledgerId != null) {
            params.put("ledgerId", ledgerId.toString());
        }
        return sendGetJson(
            buildPathWithQuery("/api/v1/companies/" + companyId + "/vouchers/last-narration", params),
            true,
            new TypeReference<>() {
            }
        );
    }

    public CompletableFuture<VersionedResponse<VoucherDto>> cancelVoucher(
        UUID companyId,
        UUID voucherId,
        String reason,
        UUID intentionId
    ) {
        return cancelVoucher(companyId, voucherId, reason, null, intentionId);
    }

    public CompletableFuture<VersionedResponse<VoucherDto>> cancelVoucher(
        UUID companyId,
        UUID voucherId,
        String reason,
        String ifMatchEtag,
        UUID intentionId
    ) {
        Objects.requireNonNull(companyId, "companyId must not be null");
        Objects.requireNonNull(voucherId, "voucherId must not be null");
        Map<String, Object> body = Map.of("reason", reason == null || reason.isBlank() ? "Cancelled by operator" : reason.trim());
        UUID resolvedIntention = intentionId == null ? UUID.randomUUID() : intentionId;
        String idempotencyKey = canonicalizer.deriveIdempotencyKey("voucher.cancel", resolvedIntention, body);
        return sendMutationJson(
            resolvedIntention,
            "voucher.cancel",
            "POST",
            "/api/v1/companies/" + companyId + "/vouchers/" + voucherId + "/cancel",
            body,
            idempotencyKey,
            ifMatchEtag,
            VoucherDto.class
        );
    }

    /**
     * Streams deterministic server-rendered PDF bytes for a report without passing HTML/scripts/options.
     */
    public CompletableFuture<byte[]> streamReportPdf(
        UUID companyId,
        String reportType,
        Map<String, Object> filterBody,
        UUID intentionId
    ) {
        Objects.requireNonNull(companyId, "companyId must not be null");
        Objects.requireNonNull(reportType, "reportType must not be null");
        if (reportType.isBlank() || reportType.contains("/") || reportType.contains("..")) {
            throw new IllegalArgumentException("Invalid reportType: " + reportType);
        }
        Map<String, Object> safeBody = filterBody == null ? Map.of() : filterBody;
        UUID resolvedIntention = intentionId == null ? UUID.randomUUID() : intentionId;
        String idempotencyKey = canonicalizer.deriveIdempotencyKey("report.pdf." + reportType, resolvedIntention, safeBody);
        return streamPdfPost(
            "/api/v1/companies/" + companyId + "/reports/" + reportType + "/pdf",
            safeBody,
            idempotencyKey
        );
    }

    public CompletableFuture<byte[]> streamVoucherPdf(UUID companyId, UUID voucherId, UUID intentionId) {
        return streamVoucherPdf(companyId, voucherId, Map.of(), intentionId);
    }

    public CompletableFuture<byte[]> streamVoucherPdf(
        UUID companyId,
        UUID voucherId,
        Map<String, Object> optionsBody,
        UUID intentionId
    ) {
        Objects.requireNonNull(companyId, "companyId must not be null");
        Objects.requireNonNull(voucherId, "voucherId must not be null");
        Map<String, Object> safeBody = optionsBody == null ? Map.of() : optionsBody;
        UUID resolvedIntention = intentionId == null ? UUID.randomUUID() : intentionId;
        String idempotencyKey = canonicalizer.deriveIdempotencyKey("voucher.pdf", resolvedIntention, safeBody);
        return streamPdfPost(
            "/api/v1/companies/" + companyId + "/vouchers/" + voucherId + "/print-pdf",
            safeBody,
            idempotencyKey
        );
    }

    public CompletableFuture<VersionedResponse<FinancialReportDtos.PrintConfigDto>> getPrintConfig(UUID companyId) {
        Objects.requireNonNull(companyId, "companyId must not be null");
        return sendGetVersioned(
            "/api/v1/companies/" + companyId + "/print-config",
            FinancialReportDtos.PrintConfigDto.class
        );
    }

    public CompletableFuture<VersionedResponse<FinancialReportDtos.PrintConfigDto>> updatePrintConfig(
        UUID companyId,
        FinancialReportDtos.UpdatePrintConfigRequest request,
        String ifMatchEtag,
        UUID intentionId
    ) {
        Objects.requireNonNull(companyId, "companyId must not be null");
        Objects.requireNonNull(request, "request must not be null");
        UUID resolvedIntention = intentionId == null ? UUID.randomUUID() : intentionId;
        String idempotencyKey = canonicalizer.deriveIdempotencyKey("print.config.update", resolvedIntention, request);
        return sendMutationJson(
            resolvedIntention,
            "print.config.update",
            "PUT",
            "/api/v1/companies/" + companyId + "/print-config",
            request,
            idempotencyKey,
            ifMatchEtag,
            FinancialReportDtos.PrintConfigDto.class
        );
    }

    public CompletableFuture<byte[]> exportScheduleIiiExcel(
        UUID companyId,
        LocalDate fromDate,
        LocalDate toDate,
        LocalDate asOfDate,
        LocalDate comparativeAsOfDate,
        String entityFormat,
        String roundingScale,
        boolean includeOptional,
        boolean includePostDated
    ) {
        Objects.requireNonNull(companyId, "companyId must not be null");
        Map<String, String> params = new LinkedHashMap<>();
        if (fromDate != null) {
            params.put("fromDate", fromDate.toString());
        }
        if (toDate != null) {
            params.put("toDate", toDate.toString());
        }
        if (asOfDate != null) {
            params.put("asOfDate", asOfDate.toString());
        }
        if (comparativeAsOfDate != null) {
            params.put("comparativeAsOfDate", comparativeAsOfDate.toString());
        }
        if (entityFormat != null && !entityFormat.isBlank()) {
            params.put("entityFormat", entityFormat);
        }
        if (roundingScale != null && !roundingScale.isBlank()) {
            params.put("roundingScale", roundingScale);
        }
        if (includeOptional) {
            params.put("includeOptional", "true");
        }
        if (includePostDated) {
            params.put("includePostDated", "true");
        }
        String path = buildPathWithQuery(
            "/api/v1/companies/" + companyId + "/reports/schedule-iii/export-excel",
            params
        );
        return streamBinaryGet(
            path,
            "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet, application/problem+json"
        );
    }

    // =========================================================================
    // Domain 1: System, Principal Hydration & Native OIDC Discovery
    // =========================================================================

    public CompletableFuture<JsonNode> getAuthenticatedMe() {
        return sendGetJson("/api/v1/auth/me", true, new TypeReference<>() {
        });
    }

    public CompletableFuture<JsonNode> getNativeOpenIdConfiguration() {
        return sendGetJson("/api/v1/auth/native/.well-known/openid-configuration", false, new TypeReference<>() {
        });
    }

    public CompletableFuture<JsonNode> getNativeJwks() {
        return sendGetJson("/api/v1/auth/native/jwks.json", false, new TypeReference<>() {
        });
    }

    // =========================================================================
    // Domain 3: Companies, Fiscal Years & Accounting Periods
    // =========================================================================

    public CompletableFuture<VersionedResponse<CompanyDto>> getCompany(UUID companyId) {
        Objects.requireNonNull(companyId, "companyId must not be null");
        return CompletableFuture.supplyAsync(() -> {
            recordOffEdtExecution();
            URI uri = resolvePath("/api/v1/companies/" + companyId);
            HttpRequest req = baseRequest(uri, true).GET().build();
            return executeJsonVersioned(req, CompanyDto.class);
        }, ioExecutor);
    }

    public CompletableFuture<List<Map<String, Object>>> listFiscalYears(UUID companyId) {
        Objects.requireNonNull(companyId, "companyId must not be null");
        return sendGetJson("/api/v1/companies/" + companyId + "/fiscal-years", true, new TypeReference<>() {
        });
    }

    public CompletableFuture<List<StatutoryDtos.FiscalYearDto>> listFiscalYearsTyped(UUID companyId) {
        Objects.requireNonNull(companyId, "companyId must not be null");
        return sendGetJson("/api/v1/companies/" + companyId + "/fiscal-years", true, new TypeReference<>() {
        });
    }

    public CompletableFuture<VersionedResponse<JsonNode>> createFiscalYear(
        UUID companyId,
        Map<String, Object> command,
        UUID intentionId
    ) {
        Objects.requireNonNull(companyId, "companyId must not be null");
        Objects.requireNonNull(command, "command must not be null");
        UUID resolved = intentionId == null ? UUID.randomUUID() : intentionId;
        String key = canonicalizer.deriveIdempotencyKey("company.fy.create", resolved, command);
        return sendMutationJson(
            resolved, "company.fy.create", "POST",
            "/api/v1/companies/" + companyId + "/fiscal-years",
            command, key, null, JsonNode.class
        );
    }

    public CompletableFuture<List<Map<String, Object>>> listPeriods(UUID companyId) {
        Objects.requireNonNull(companyId, "companyId must not be null");
        return sendGetJson("/api/v1/companies/" + companyId + "/periods", true, new TypeReference<>() {
        });
    }

    public CompletableFuture<VersionedResponse<JsonNode>> patchPeriodState(
        UUID companyId,
        UUID periodId,
        Map<String, Object> command,
        String ifMatchEtag,
        UUID intentionId
    ) {
        Objects.requireNonNull(companyId, "companyId must not be null");
        Objects.requireNonNull(periodId, "periodId must not be null");
        Objects.requireNonNull(command, "command must not be null");
        UUID resolved = intentionId == null ? UUID.randomUUID() : intentionId;
        String key = canonicalizer.deriveIdempotencyKey("company.period.patch", resolved, command);
        return sendMutationJson(
            resolved, "company.period.patch", "PATCH",
            "/api/v1/companies/" + companyId + "/periods/" + periodId,
            command, key, ifMatchEtag, JsonNode.class
        );
    }

    // =========================================================================
    // Domain 4: Accounting Masters (Groups, Ledgers, Currencies, Cost, Voucher Types)
    // =========================================================================

    public CompletableFuture<JsonNode> listAccountGroups(UUID companyId) {
        Objects.requireNonNull(companyId, "companyId must not be null");
        return sendGetJson("/api/v1/companies/" + companyId + "/account-groups", true, new TypeReference<>() {
        });
    }

    public CompletableFuture<CursorPageDto<MasterDtos.AccountGroupDto>> listAccountGroupsTyped(
        UUID companyId,
        String query,
        Integer limit
    ) {
        Objects.requireNonNull(companyId, "companyId must not be null");
        Map<String, String> params = new LinkedHashMap<>();
        if (query != null && !query.isBlank()) {
            params.put("q", query);
        }
        if (limit != null) {
            params.put("limit", limit.toString());
        }
        return sendGetJson(
            buildPathWithQuery("/api/v1/companies/" + companyId + "/account-groups", params),
            true,
            new TypeReference<>() {
            }
        );
    }

    public CompletableFuture<VersionedResponse<MasterDtos.AccountGroupDto>> getAccountGroup(
        UUID companyId,
        UUID groupId
    ) {
        Objects.requireNonNull(companyId, "companyId must not be null");
        Objects.requireNonNull(groupId, "groupId must not be null");
        return sendGetVersioned(
            "/api/v1/companies/" + companyId + "/account-groups/" + groupId,
            MasterDtos.AccountGroupDto.class
        );
    }

    public CompletableFuture<VersionedResponse<JsonNode>> createAccountGroup(
        UUID companyId,
        Map<String, Object> command,
        UUID intentionId
    ) {
        Objects.requireNonNull(companyId, "companyId must not be null");
        Objects.requireNonNull(command, "command must not be null");
        UUID resolved = intentionId == null ? UUID.randomUUID() : intentionId;
        String key = canonicalizer.deriveIdempotencyKey("group.create", resolved, command);
        return sendMutationJson(
            resolved, "group.create", "POST",
            "/api/v1/companies/" + companyId + "/account-groups",
            command, key, null, JsonNode.class
        );
    }

    public CompletableFuture<VersionedResponse<MasterDtos.AccountGroupDto>> createAccountGroup(
        UUID companyId,
        MasterDtos.UpsertAccountGroupCommand command,
        UUID intentionId
    ) {
        Objects.requireNonNull(companyId, "companyId must not be null");
        Objects.requireNonNull(command, "command must not be null");
        UUID resolved = intentionId == null ? UUID.randomUUID() : intentionId;
        String key = canonicalizer.deriveIdempotencyKey("group.create", resolved, command);
        return sendMutationJson(
            resolved, "group.create", "POST",
            "/api/v1/companies/" + companyId + "/account-groups",
            command, key, null, MasterDtos.AccountGroupDto.class
        );
    }

    public CompletableFuture<VersionedResponse<JsonNode>> updateAccountGroup(
        UUID companyId,
        UUID groupId,
        Map<String, Object> command,
        String ifMatchEtag,
        UUID intentionId
    ) {
        Objects.requireNonNull(companyId, "companyId must not be null");
        Objects.requireNonNull(groupId, "groupId must not be null");
        Objects.requireNonNull(command, "command must not be null");
        UUID resolved = intentionId == null ? UUID.randomUUID() : intentionId;
        String key = canonicalizer.deriveIdempotencyKey("group.update", resolved, command);
        return sendMutationJson(
            resolved, "group.update", "PUT",
            "/api/v1/companies/" + companyId + "/account-groups/" + groupId,
            command, key, ifMatchEtag, JsonNode.class
        );
    }

    public CompletableFuture<VersionedResponse<MasterDtos.AccountGroupDto>> updateAccountGroup(
        UUID companyId,
        UUID groupId,
        MasterDtos.UpsertAccountGroupCommand command,
        String ifMatchEtag,
        UUID intentionId
    ) {
        Objects.requireNonNull(companyId, "companyId must not be null");
        Objects.requireNonNull(groupId, "groupId must not be null");
        Objects.requireNonNull(command, "command must not be null");
        UUID resolved = intentionId == null ? UUID.randomUUID() : intentionId;
        String key = canonicalizer.deriveIdempotencyKey("group.update", resolved, command);
        return sendMutationJson(
            resolved, "group.update", "PUT",
            "/api/v1/companies/" + companyId + "/account-groups/" + groupId,
            command, key, ifMatchEtag, MasterDtos.AccountGroupDto.class
        );
    }

    public CompletableFuture<Void> deleteAccountGroup(UUID companyId, UUID groupId) {
        Objects.requireNonNull(companyId, "companyId must not be null");
        Objects.requireNonNull(groupId, "groupId must not be null");
        return sendDelete("/api/v1/companies/" + companyId + "/account-groups/" + groupId);
    }

    public CompletableFuture<List<LedgerDto>> typeaheadLedgers(UUID companyId, String query, Integer limit) {
        Objects.requireNonNull(companyId, "companyId must not be null");
        Map<String, String> params = new LinkedHashMap<>();
        if (query != null && !query.isBlank()) {
            params.put("q", query);
        }
        if (limit != null) {
            params.put("limit", limit.toString());
        }
        return sendGetJson(
            buildPathWithQuery("/api/v1/companies/" + companyId + "/ledgers/typeahead", params),
            true,
            new TypeReference<>() {
            }
        );
    }

    public CompletableFuture<VersionedResponse<LedgerDto>> getLedger(UUID companyId, UUID ledgerId) {
        Objects.requireNonNull(companyId, "companyId must not be null");
        Objects.requireNonNull(ledgerId, "ledgerId must not be null");
        return sendGetVersioned(
            "/api/v1/companies/" + companyId + "/ledgers/" + ledgerId,
            LedgerDto.class
        );
    }

    public CompletableFuture<VersionedResponse<LedgerDto>> updateLedger(
        UUID companyId,
        UUID ledgerId,
        CreateLedgerCommand command,
        String ifMatchEtag,
        UUID intentionId
    ) {
        Objects.requireNonNull(companyId, "companyId must not be null");
        Objects.requireNonNull(ledgerId, "ledgerId must not be null");
        Objects.requireNonNull(command, "command must not be null");
        UUID resolved = intentionId == null ? UUID.randomUUID() : intentionId;
        String key = canonicalizer.deriveIdempotencyKey("ledger.update", resolved, command);
        return sendMutationJson(
            resolved, "ledger.update", "PUT",
            "/api/v1/companies/" + companyId + "/ledgers/" + ledgerId,
            command, key, ifMatchEtag, LedgerDto.class
        );
    }

    public CompletableFuture<Void> deleteLedger(UUID companyId, UUID ledgerId) {
        Objects.requireNonNull(companyId, "companyId must not be null");
        Objects.requireNonNull(ledgerId, "ledgerId must not be null");
        return sendDelete("/api/v1/companies/" + companyId + "/ledgers/" + ledgerId);
    }

    public CompletableFuture<JsonNode> listCurrencies(UUID companyId) {
        return listCurrencies(companyId, false);
    }

    public CompletableFuture<JsonNode> listCurrencies(UUID companyId, boolean includeInactive) {
        Objects.requireNonNull(companyId, "companyId must not be null");
        Map<String, String> params = includeInactive ? Map.of("includeInactive", "true") : Map.of();
        return sendGetJson(
            buildPathWithQuery("/api/v1/companies/" + companyId + "/currencies", params),
            true,
            new TypeReference<>() {
            }
        );
    }

    public CompletableFuture<List<MasterDtos.CurrencyDto>> listCurrenciesTyped(
        UUID companyId,
        boolean includeInactive
    ) {
        Objects.requireNonNull(companyId, "companyId must not be null");
        Map<String, String> params = includeInactive ? Map.of("includeInactive", "true") : Map.of();
        return sendGetJson(
            buildPathWithQuery("/api/v1/companies/" + companyId + "/currencies", params),
            true,
            new TypeReference<>() {
            }
        );
    }

    public CompletableFuture<VersionedResponse<MasterDtos.CurrencyDto>> getCurrency(
        UUID companyId,
        UUID currencyId
    ) {
        Objects.requireNonNull(companyId, "companyId must not be null");
        Objects.requireNonNull(currencyId, "currencyId must not be null");
        return sendGetVersioned(
            "/api/v1/companies/" + companyId + "/currencies/" + currencyId,
            MasterDtos.CurrencyDto.class
        );
    }

    public CompletableFuture<VersionedResponse<JsonNode>> createCurrency(
        UUID companyId,
        Map<String, Object> command,
        UUID intentionId
    ) {
        Objects.requireNonNull(companyId, "companyId must not be null");
        Objects.requireNonNull(command, "command must not be null");
        UUID resolved = intentionId == null ? UUID.randomUUID() : intentionId;
        String key = canonicalizer.deriveIdempotencyKey("currency.create", resolved, command);
        return sendMutationJson(
            resolved, "currency.create", "POST",
            "/api/v1/companies/" + companyId + "/currencies",
            command, key, null, JsonNode.class
        );
    }

    public CompletableFuture<VersionedResponse<MasterDtos.CurrencyDto>> createCurrency(
        UUID companyId,
        MasterDtos.UpsertCurrencyCommand command,
        UUID intentionId
    ) {
        Objects.requireNonNull(companyId, "companyId must not be null");
        Objects.requireNonNull(command, "command must not be null");
        UUID resolved = intentionId == null ? UUID.randomUUID() : intentionId;
        String key = canonicalizer.deriveIdempotencyKey("currency.create", resolved, command);
        return sendMutationJson(
            resolved, "currency.create", "POST",
            "/api/v1/companies/" + companyId + "/currencies",
            command, key, null, MasterDtos.CurrencyDto.class
        );
    }

    public CompletableFuture<VersionedResponse<MasterDtos.CurrencyDto>> updateCurrency(
        UUID companyId,
        UUID currencyId,
        MasterDtos.UpsertCurrencyCommand command,
        String ifMatchEtag,
        UUID intentionId
    ) {
        Objects.requireNonNull(companyId, "companyId must not be null");
        Objects.requireNonNull(currencyId, "currencyId must not be null");
        Objects.requireNonNull(command, "command must not be null");
        UUID resolved = intentionId == null ? UUID.randomUUID() : intentionId;
        String key = canonicalizer.deriveIdempotencyKey("currency.update", resolved, command);
        return sendMutationJson(
            resolved, "currency.update", "PUT",
            "/api/v1/companies/" + companyId + "/currencies/" + currencyId,
            command, key, ifMatchEtag, MasterDtos.CurrencyDto.class
        );
    }

    public CompletableFuture<Void> deleteCurrency(UUID companyId, UUID currencyId) {
        Objects.requireNonNull(companyId, "companyId must not be null");
        Objects.requireNonNull(currencyId, "currencyId must not be null");
        return sendDelete("/api/v1/companies/" + companyId + "/currencies/" + currencyId);
    }

    public CompletableFuture<JsonNode> listForexRates(UUID companyId, UUID currencyId) {
        Objects.requireNonNull(companyId, "companyId must not be null");
        Objects.requireNonNull(currencyId, "currencyId must not be null");
        return sendGetJson(
            "/api/v1/companies/" + companyId + "/currencies/" + currencyId + "/rates",
            true,
            new TypeReference<>() {
            }
        );
    }

    public CompletableFuture<List<MasterDtos.ForexRateDto>> listForexRatesTyped(UUID companyId, UUID currencyId) {
        Objects.requireNonNull(companyId, "companyId must not be null");
        Objects.requireNonNull(currencyId, "currencyId must not be null");
        return sendGetJson(
            "/api/v1/companies/" + companyId + "/currencies/" + currencyId + "/rates",
            true,
            new TypeReference<>() {
            }
        );
    }

    public CompletableFuture<VersionedResponse<JsonNode>> createForexRate(
        UUID companyId,
        UUID currencyId,
        Map<String, Object> command,
        UUID intentionId
    ) {
        Objects.requireNonNull(companyId, "companyId must not be null");
        Objects.requireNonNull(currencyId, "currencyId must not be null");
        Objects.requireNonNull(command, "command must not be null");
        UUID resolved = intentionId == null ? UUID.randomUUID() : intentionId;
        String key = canonicalizer.deriveIdempotencyKey("forex.create", resolved, command);
        return sendMutationJson(
            resolved, "forex.create", "POST",
            "/api/v1/companies/" + companyId + "/currencies/" + currencyId + "/rates",
            command, key, null, JsonNode.class
        );
    }

    public CompletableFuture<VersionedResponse<MasterDtos.ForexRateDto>> upsertForexRate(
        UUID companyId,
        UUID currencyId,
        MasterDtos.UpsertForexRateCommand command,
        UUID intentionId
    ) {
        Objects.requireNonNull(companyId, "companyId must not be null");
        Objects.requireNonNull(currencyId, "currencyId must not be null");
        Objects.requireNonNull(command, "command must not be null");
        UUID resolved = intentionId == null ? UUID.randomUUID() : intentionId;
        String key = canonicalizer.deriveIdempotencyKey("forex.upsert", resolved, command);
        return sendMutationJson(
            resolved, "forex.upsert", "POST",
            "/api/v1/companies/" + companyId + "/currencies/" + currencyId + "/rates",
            command, key, null, MasterDtos.ForexRateDto.class
        );
    }

    public CompletableFuture<Void> deleteForexRate(UUID companyId, UUID currencyId, UUID rateId) {
        Objects.requireNonNull(companyId, "companyId must not be null");
        Objects.requireNonNull(currencyId, "currencyId must not be null");
        Objects.requireNonNull(rateId, "rateId must not be null");
        return sendDelete("/api/v1/companies/" + companyId + "/currencies/" + currencyId + "/rates/" + rateId);
    }

    public CompletableFuture<JsonNode> listCostCategories(UUID companyId) {
        return listCostCategories(companyId, false);
    }

    public CompletableFuture<JsonNode> listCostCategories(UUID companyId, boolean includeInactive) {
        Objects.requireNonNull(companyId, "companyId must not be null");
        Map<String, String> params = includeInactive ? Map.of("includeInactive", "true") : Map.of();
        return sendGetJson(
            buildPathWithQuery("/api/v1/companies/" + companyId + "/cost-categories", params),
            true,
            new TypeReference<>() {
            }
        );
    }

    public CompletableFuture<List<MasterDtos.CostCategoryDto>> listCostCategoriesTyped(
        UUID companyId,
        boolean includeInactive
    ) {
        Objects.requireNonNull(companyId, "companyId must not be null");
        Map<String, String> params = includeInactive ? Map.of("includeInactive", "true") : Map.of();
        return sendGetJson(
            buildPathWithQuery("/api/v1/companies/" + companyId + "/cost-categories", params),
            true,
            new TypeReference<>() {
            }
        );
    }

    public CompletableFuture<VersionedResponse<MasterDtos.CostCategoryDto>> getCostCategory(
        UUID companyId,
        UUID categoryId
    ) {
        Objects.requireNonNull(companyId, "companyId must not be null");
        Objects.requireNonNull(categoryId, "categoryId must not be null");
        return sendGetVersioned(
            "/api/v1/companies/" + companyId + "/cost-categories/" + categoryId,
            MasterDtos.CostCategoryDto.class
        );
    }

    public CompletableFuture<VersionedResponse<JsonNode>> createCostCategory(
        UUID companyId,
        Map<String, Object> command,
        UUID intentionId
    ) {
        Objects.requireNonNull(companyId, "companyId must not be null");
        Objects.requireNonNull(command, "command must not be null");
        UUID resolved = intentionId == null ? UUID.randomUUID() : intentionId;
        String key = canonicalizer.deriveIdempotencyKey("costCategory.create", resolved, command);
        return sendMutationJson(
            resolved, "costCategory.create", "POST",
            "/api/v1/companies/" + companyId + "/cost-categories",
            command, key, null, JsonNode.class
        );
    }

    public CompletableFuture<VersionedResponse<MasterDtos.CostCategoryDto>> createCostCategory(
        UUID companyId,
        MasterDtos.UpsertCostCategoryCommand command,
        UUID intentionId
    ) {
        Objects.requireNonNull(companyId, "companyId must not be null");
        Objects.requireNonNull(command, "command must not be null");
        UUID resolved = intentionId == null ? UUID.randomUUID() : intentionId;
        String key = canonicalizer.deriveIdempotencyKey("costCategory.create", resolved, command);
        return sendMutationJson(
            resolved, "costCategory.create", "POST",
            "/api/v1/companies/" + companyId + "/cost-categories",
            command, key, null, MasterDtos.CostCategoryDto.class
        );
    }

    public CompletableFuture<VersionedResponse<MasterDtos.CostCategoryDto>> updateCostCategory(
        UUID companyId,
        UUID categoryId,
        MasterDtos.UpsertCostCategoryCommand command,
        String ifMatchEtag,
        UUID intentionId
    ) {
        Objects.requireNonNull(companyId, "companyId must not be null");
        Objects.requireNonNull(categoryId, "categoryId must not be null");
        Objects.requireNonNull(command, "command must not be null");
        UUID resolved = intentionId == null ? UUID.randomUUID() : intentionId;
        String key = canonicalizer.deriveIdempotencyKey("costCategory.update", resolved, command);
        return sendMutationJson(
            resolved, "costCategory.update", "PUT",
            "/api/v1/companies/" + companyId + "/cost-categories/" + categoryId,
            command, key, ifMatchEtag, MasterDtos.CostCategoryDto.class
        );
    }

    public CompletableFuture<Void> deleteCostCategory(UUID companyId, UUID categoryId) {
        Objects.requireNonNull(companyId, "companyId must not be null");
        Objects.requireNonNull(categoryId, "categoryId must not be null");
        return sendDelete("/api/v1/companies/" + companyId + "/cost-categories/" + categoryId);
    }

    public CompletableFuture<JsonNode> listCostCentres(UUID companyId) {
        return listCostCentres(companyId, null, false);
    }

    public CompletableFuture<JsonNode> listCostCentres(UUID companyId, UUID categoryId, boolean includeInactive) {
        Objects.requireNonNull(companyId, "companyId must not be null");
        Map<String, String> params = new LinkedHashMap<>();
        if (categoryId != null) {
            params.put("categoryId", categoryId.toString());
        }
        if (includeInactive) {
            params.put("includeInactive", "true");
        }
        return sendGetJson(
            buildPathWithQuery("/api/v1/companies/" + companyId + "/cost-centres", params),
            true,
            new TypeReference<>() {
            }
        );
    }

    public CompletableFuture<List<MasterDtos.CostCentreDto>> listCostCentresTyped(
        UUID companyId,
        UUID categoryId,
        boolean includeInactive
    ) {
        Objects.requireNonNull(companyId, "companyId must not be null");
        Map<String, String> params = new LinkedHashMap<>();
        if (categoryId != null) {
            params.put("categoryId", categoryId.toString());
        }
        if (includeInactive) {
            params.put("includeInactive", "true");
        }
        return sendGetJson(
            buildPathWithQuery("/api/v1/companies/" + companyId + "/cost-centres", params),
            true,
            new TypeReference<>() {
            }
        );
    }

    public CompletableFuture<VersionedResponse<MasterDtos.CostCentreDto>> getCostCentre(
        UUID companyId,
        UUID centreId
    ) {
        Objects.requireNonNull(companyId, "companyId must not be null");
        Objects.requireNonNull(centreId, "centreId must not be null");
        return sendGetVersioned(
            "/api/v1/companies/" + companyId + "/cost-centres/" + centreId,
            MasterDtos.CostCentreDto.class
        );
    }

    public CompletableFuture<VersionedResponse<JsonNode>> createCostCentre(
        UUID companyId,
        Map<String, Object> command,
        UUID intentionId
    ) {
        Objects.requireNonNull(companyId, "companyId must not be null");
        Objects.requireNonNull(command, "command must not be null");
        UUID resolved = intentionId == null ? UUID.randomUUID() : intentionId;
        String key = canonicalizer.deriveIdempotencyKey("costCentre.create", resolved, command);
        return sendMutationJson(
            resolved, "costCentre.create", "POST",
            "/api/v1/companies/" + companyId + "/cost-centres",
            command, key, null, JsonNode.class
        );
    }

    public CompletableFuture<VersionedResponse<MasterDtos.CostCentreDto>> createCostCentre(
        UUID companyId,
        MasterDtos.UpsertCostCentreCommand command,
        UUID intentionId
    ) {
        Objects.requireNonNull(companyId, "companyId must not be null");
        Objects.requireNonNull(command, "command must not be null");
        UUID resolved = intentionId == null ? UUID.randomUUID() : intentionId;
        String key = canonicalizer.deriveIdempotencyKey("costCentre.create", resolved, command);
        return sendMutationJson(
            resolved, "costCentre.create", "POST",
            "/api/v1/companies/" + companyId + "/cost-centres",
            command, key, null, MasterDtos.CostCentreDto.class
        );
    }

    public CompletableFuture<VersionedResponse<MasterDtos.CostCentreDto>> updateCostCentre(
        UUID companyId,
        UUID centreId,
        MasterDtos.UpsertCostCentreCommand command,
        String ifMatchEtag,
        UUID intentionId
    ) {
        Objects.requireNonNull(companyId, "companyId must not be null");
        Objects.requireNonNull(centreId, "centreId must not be null");
        Objects.requireNonNull(command, "command must not be null");
        UUID resolved = intentionId == null ? UUID.randomUUID() : intentionId;
        String key = canonicalizer.deriveIdempotencyKey("costCentre.update", resolved, command);
        return sendMutationJson(
            resolved, "costCentre.update", "PUT",
            "/api/v1/companies/" + companyId + "/cost-centres/" + centreId,
            command, key, ifMatchEtag, MasterDtos.CostCentreDto.class
        );
    }

    public CompletableFuture<Void> deleteCostCentre(UUID companyId, UUID centreId) {
        Objects.requireNonNull(companyId, "companyId must not be null");
        Objects.requireNonNull(centreId, "centreId must not be null");
        return sendDelete("/api/v1/companies/" + companyId + "/cost-centres/" + centreId);
    }

    public CompletableFuture<JsonNode> listVoucherTypes(UUID companyId) {
        return listVoucherTypes(companyId, false);
    }

    public CompletableFuture<JsonNode> listVoucherTypes(UUID companyId, boolean includeInactive) {
        Objects.requireNonNull(companyId, "companyId must not be null");
        Map<String, String> params = includeInactive ? Map.of("includeInactive", "true") : Map.of();
        return sendGetJson(
            buildPathWithQuery("/api/v1/companies/" + companyId + "/voucher-types", params),
            true,
            new TypeReference<>() {
            }
        );
    }

    public CompletableFuture<List<MasterDtos.VoucherTypeDto>> listVoucherTypesTyped(
        UUID companyId,
        boolean includeInactive
    ) {
        Objects.requireNonNull(companyId, "companyId must not be null");
        Map<String, String> params = includeInactive ? Map.of("includeInactive", "true") : Map.of();
        return sendGetJson(
            buildPathWithQuery("/api/v1/companies/" + companyId + "/voucher-types", params),
            true,
            new TypeReference<>() {
            }
        );
    }

    public CompletableFuture<VersionedResponse<MasterDtos.VoucherTypeDto>> getVoucherType(
        UUID companyId,
        UUID voucherTypeId
    ) {
        Objects.requireNonNull(companyId, "companyId must not be null");
        Objects.requireNonNull(voucherTypeId, "voucherTypeId must not be null");
        return sendGetVersioned(
            "/api/v1/companies/" + companyId + "/voucher-types/" + voucherTypeId,
            MasterDtos.VoucherTypeDto.class
        );
    }

    public CompletableFuture<VersionedResponse<JsonNode>> createVoucherType(
        UUID companyId,
        Map<String, Object> command,
        UUID intentionId
    ) {
        Objects.requireNonNull(companyId, "companyId must not be null");
        Objects.requireNonNull(command, "command must not be null");
        UUID resolved = intentionId == null ? UUID.randomUUID() : intentionId;
        String key = canonicalizer.deriveIdempotencyKey("voucherType.create", resolved, command);
        return sendMutationJson(
            resolved, "voucherType.create", "POST",
            "/api/v1/companies/" + companyId + "/voucher-types",
            command, key, null, JsonNode.class
        );
    }

    public CompletableFuture<VersionedResponse<MasterDtos.VoucherTypeDto>> createVoucherType(
        UUID companyId,
        MasterDtos.UpsertVoucherTypeCommand command,
        UUID intentionId
    ) {
        Objects.requireNonNull(companyId, "companyId must not be null");
        Objects.requireNonNull(command, "command must not be null");
        UUID resolved = intentionId == null ? UUID.randomUUID() : intentionId;
        String key = canonicalizer.deriveIdempotencyKey("voucherType.create", resolved, command);
        return sendMutationJson(
            resolved, "voucherType.create", "POST",
            "/api/v1/companies/" + companyId + "/voucher-types",
            command, key, null, MasterDtos.VoucherTypeDto.class
        );
    }

    public CompletableFuture<VersionedResponse<MasterDtos.VoucherTypeDto>> updateVoucherType(
        UUID companyId,
        UUID voucherTypeId,
        MasterDtos.UpsertVoucherTypeCommand command,
        String ifMatchEtag,
        UUID intentionId
    ) {
        Objects.requireNonNull(companyId, "companyId must not be null");
        Objects.requireNonNull(voucherTypeId, "voucherTypeId must not be null");
        Objects.requireNonNull(command, "command must not be null");
        UUID resolved = intentionId == null ? UUID.randomUUID() : intentionId;
        String key = canonicalizer.deriveIdempotencyKey("voucherType.update", resolved, command);
        return sendMutationJson(
            resolved, "voucherType.update", "PUT",
            "/api/v1/companies/" + companyId + "/voucher-types/" + voucherTypeId,
            command, key, ifMatchEtag, MasterDtos.VoucherTypeDto.class
        );
    }

    public CompletableFuture<Void> deleteVoucherType(UUID companyId, UUID voucherTypeId) {
        Objects.requireNonNull(companyId, "companyId must not be null");
        Objects.requireNonNull(voucherTypeId, "voucherTypeId must not be null");
        return sendDelete("/api/v1/companies/" + companyId + "/voucher-types/" + voucherTypeId);
    }

    public CompletableFuture<List<MasterDtos.NumberSeriesDto>> listVoucherTypeNumberSeries(
        UUID companyId,
        UUID voucherTypeId,
        UUID fiscalYearId,
        UUID gstRegistrationId
    ) {
        Objects.requireNonNull(companyId, "companyId must not be null");
        Objects.requireNonNull(voucherTypeId, "voucherTypeId must not be null");
        Map<String, String> params = new LinkedHashMap<>();
        if (fiscalYearId != null) {
            params.put("fiscalYearId", fiscalYearId.toString());
        }
        if (gstRegistrationId != null) {
            params.put("gstRegistrationId", gstRegistrationId.toString());
        }
        return sendGetJson(
            buildPathWithQuery("/api/v1/companies/" + companyId + "/voucher-types/" + voucherTypeId + "/number-series", params),
            true,
            new TypeReference<>() {
            }
        );
    }

    public CompletableFuture<VersionedResponse<MasterDtos.NumberSeriesDto>> upsertVoucherTypeNumberSeries(
        UUID companyId,
        UUID voucherTypeId,
        MasterDtos.UpsertNumberSeriesCommand command,
        String ifMatchEtag,
        UUID intentionId
    ) {
        Objects.requireNonNull(companyId, "companyId must not be null");
        Objects.requireNonNull(voucherTypeId, "voucherTypeId must not be null");
        Objects.requireNonNull(command, "command must not be null");
        UUID resolved = intentionId == null ? UUID.randomUUID() : intentionId;
        String key = canonicalizer.deriveIdempotencyKey("voucherType.numberSeries.upsert", resolved, command);
        return sendMutationJson(
            resolved, "voucherType.numberSeries.upsert", "PUT",
            "/api/v1/companies/" + companyId + "/voucher-types/" + voucherTypeId + "/number-series",
            command, key, ifMatchEtag, MasterDtos.NumberSeriesDto.class
        );
    }

    // =========================================================================
    // Domain 5: Inventory Masters, Batches, Price Lists & BOM
    // =========================================================================

    public CompletableFuture<JsonNode> listUoms(UUID companyId) {
        return listUoms(companyId, false);
    }

    public CompletableFuture<JsonNode> listUoms(UUID companyId, boolean includeInactive) {
        Objects.requireNonNull(companyId, "companyId must not be null");
        Map<String, String> params = includeInactive ? Map.of("includeInactive", "true") : Map.of();
        return sendGetJson(
            buildPathWithQuery("/api/v1/companies/" + companyId + "/uoms", params),
            true,
            new TypeReference<>() {
            }
        );
    }

    public CompletableFuture<List<MasterDtos.UomDto>> listUomsTyped(UUID companyId, boolean includeInactive) {
        Objects.requireNonNull(companyId, "companyId must not be null");
        Map<String, String> params = includeInactive ? Map.of("includeInactive", "true") : Map.of();
        return sendGetJson(
            buildPathWithQuery("/api/v1/companies/" + companyId + "/uoms", params),
            true,
            new TypeReference<>() {
            }
        );
    }

    public CompletableFuture<VersionedResponse<MasterDtos.UomDto>> getUom(UUID companyId, UUID uomId) {
        Objects.requireNonNull(companyId, "companyId must not be null");
        Objects.requireNonNull(uomId, "uomId must not be null");
        return sendGetVersioned("/api/v1/companies/" + companyId + "/uoms/" + uomId, MasterDtos.UomDto.class);
    }

    public CompletableFuture<VersionedResponse<JsonNode>> createUom(
        UUID companyId,
        Map<String, Object> command,
        UUID intentionId
    ) {
        Objects.requireNonNull(companyId, "companyId must not be null");
        Objects.requireNonNull(command, "command must not be null");
        UUID resolved = intentionId == null ? UUID.randomUUID() : intentionId;
        String key = canonicalizer.deriveIdempotencyKey("uom.create", resolved, command);
        return sendMutationJson(
            resolved, "uom.create", "POST",
            "/api/v1/companies/" + companyId + "/uoms",
            command, key, null, JsonNode.class
        );
    }

    public CompletableFuture<VersionedResponse<MasterDtos.UomDto>> createUom(
        UUID companyId,
        MasterDtos.UpsertUomCommand command,
        UUID intentionId
    ) {
        Objects.requireNonNull(companyId, "companyId must not be null");
        Objects.requireNonNull(command, "command must not be null");
        UUID resolved = intentionId == null ? UUID.randomUUID() : intentionId;
        String key = canonicalizer.deriveIdempotencyKey("uom.create", resolved, command);
        return sendMutationJson(
            resolved, "uom.create", "POST",
            "/api/v1/companies/" + companyId + "/uoms",
            command, key, null, MasterDtos.UomDto.class
        );
    }

    public CompletableFuture<VersionedResponse<MasterDtos.UomDto>> updateUom(
        UUID companyId,
        UUID uomId,
        MasterDtos.UpsertUomCommand command,
        String ifMatchEtag,
        UUID intentionId
    ) {
        Objects.requireNonNull(companyId, "companyId must not be null");
        Objects.requireNonNull(uomId, "uomId must not be null");
        Objects.requireNonNull(command, "command must not be null");
        UUID resolved = intentionId == null ? UUID.randomUUID() : intentionId;
        String key = canonicalizer.deriveIdempotencyKey("uom.update", resolved, command);
        return sendMutationJson(
            resolved, "uom.update", "PUT",
            "/api/v1/companies/" + companyId + "/uoms/" + uomId,
            command, key, ifMatchEtag, MasterDtos.UomDto.class
        );
    }

    public CompletableFuture<Void> deleteUom(UUID companyId, UUID uomId) {
        Objects.requireNonNull(companyId, "companyId must not be null");
        Objects.requireNonNull(uomId, "uomId must not be null");
        return sendDelete("/api/v1/companies/" + companyId + "/uoms/" + uomId);
    }

    public CompletableFuture<JsonNode> listGodowns(UUID companyId) {
        return listGodowns(companyId, false);
    }

    public CompletableFuture<JsonNode> listGodowns(UUID companyId, boolean includeInactive) {
        Objects.requireNonNull(companyId, "companyId must not be null");
        Map<String, String> params = includeInactive ? Map.of("includeInactive", "true") : Map.of();
        return sendGetJson(
            buildPathWithQuery("/api/v1/companies/" + companyId + "/godowns", params),
            true,
            new TypeReference<>() {
            }
        );
    }

    public CompletableFuture<List<MasterDtos.GodownDto>> listGodownsTyped(UUID companyId, boolean includeInactive) {
        Objects.requireNonNull(companyId, "companyId must not be null");
        Map<String, String> params = includeInactive ? Map.of("includeInactive", "true") : Map.of();
        return sendGetJson(
            buildPathWithQuery("/api/v1/companies/" + companyId + "/godowns", params),
            true,
            new TypeReference<>() {
            }
        );
    }

    public CompletableFuture<VersionedResponse<MasterDtos.GodownDto>> getGodown(UUID companyId, UUID godownId) {
        Objects.requireNonNull(companyId, "companyId must not be null");
        Objects.requireNonNull(godownId, "godownId must not be null");
        return sendGetVersioned("/api/v1/companies/" + companyId + "/godowns/" + godownId, MasterDtos.GodownDto.class);
    }

    public CompletableFuture<VersionedResponse<JsonNode>> createGodown(
        UUID companyId,
        Map<String, Object> command,
        UUID intentionId
    ) {
        Objects.requireNonNull(companyId, "companyId must not be null");
        Objects.requireNonNull(command, "command must not be null");
        UUID resolved = intentionId == null ? UUID.randomUUID() : intentionId;
        String key = canonicalizer.deriveIdempotencyKey("godown.create", resolved, command);
        return sendMutationJson(
            resolved, "godown.create", "POST",
            "/api/v1/companies/" + companyId + "/godowns",
            command, key, null, JsonNode.class
        );
    }

    public CompletableFuture<VersionedResponse<MasterDtos.GodownDto>> createGodown(
        UUID companyId,
        MasterDtos.UpsertGodownCommand command,
        UUID intentionId
    ) {
        Objects.requireNonNull(companyId, "companyId must not be null");
        Objects.requireNonNull(command, "command must not be null");
        UUID resolved = intentionId == null ? UUID.randomUUID() : intentionId;
        String key = canonicalizer.deriveIdempotencyKey("godown.create", resolved, command);
        return sendMutationJson(
            resolved, "godown.create", "POST",
            "/api/v1/companies/" + companyId + "/godowns",
            command, key, null, MasterDtos.GodownDto.class
        );
    }

    public CompletableFuture<VersionedResponse<MasterDtos.GodownDto>> updateGodown(
        UUID companyId,
        UUID godownId,
        MasterDtos.UpsertGodownCommand command,
        String ifMatchEtag,
        UUID intentionId
    ) {
        Objects.requireNonNull(companyId, "companyId must not be null");
        Objects.requireNonNull(godownId, "godownId must not be null");
        Objects.requireNonNull(command, "command must not be null");
        UUID resolved = intentionId == null ? UUID.randomUUID() : intentionId;
        String key = canonicalizer.deriveIdempotencyKey("godown.update", resolved, command);
        return sendMutationJson(
            resolved, "godown.update", "PUT",
            "/api/v1/companies/" + companyId + "/godowns/" + godownId,
            command, key, ifMatchEtag, MasterDtos.GodownDto.class
        );
    }

    public CompletableFuture<Void> deleteGodown(UUID companyId, UUID godownId) {
        Objects.requireNonNull(companyId, "companyId must not be null");
        Objects.requireNonNull(godownId, "godownId must not be null");
        return sendDelete("/api/v1/companies/" + companyId + "/godowns/" + godownId);
    }

    public CompletableFuture<JsonNode> listStockGroups(UUID companyId) {
        return listStockGroups(companyId, false);
    }

    public CompletableFuture<JsonNode> listStockGroups(UUID companyId, boolean includeInactive) {
        Objects.requireNonNull(companyId, "companyId must not be null");
        Map<String, String> params = includeInactive ? Map.of("includeInactive", "true") : Map.of();
        return sendGetJson(
            buildPathWithQuery("/api/v1/companies/" + companyId + "/stock-groups", params),
            true,
            new TypeReference<>() {
            }
        );
    }

    public CompletableFuture<List<MasterDtos.StockGroupDto>> listStockGroupsTyped(
        UUID companyId,
        boolean includeInactive
    ) {
        Objects.requireNonNull(companyId, "companyId must not be null");
        Map<String, String> params = includeInactive ? Map.of("includeInactive", "true") : Map.of();
        return sendGetJson(
            buildPathWithQuery("/api/v1/companies/" + companyId + "/stock-groups", params),
            true,
            new TypeReference<>() {
            }
        );
    }

    public CompletableFuture<VersionedResponse<MasterDtos.StockGroupDto>> getStockGroup(
        UUID companyId,
        UUID stockGroupId
    ) {
        Objects.requireNonNull(companyId, "companyId must not be null");
        Objects.requireNonNull(stockGroupId, "stockGroupId must not be null");
        return sendGetVersioned(
            "/api/v1/companies/" + companyId + "/stock-groups/" + stockGroupId,
            MasterDtos.StockGroupDto.class
        );
    }

    public CompletableFuture<VersionedResponse<JsonNode>> createStockGroup(
        UUID companyId,
        Map<String, Object> command,
        UUID intentionId
    ) {
        Objects.requireNonNull(companyId, "companyId must not be null");
        Objects.requireNonNull(command, "command must not be null");
        UUID resolved = intentionId == null ? UUID.randomUUID() : intentionId;
        String key = canonicalizer.deriveIdempotencyKey("stockGroup.create", resolved, command);
        return sendMutationJson(
            resolved, "stockGroup.create", "POST",
            "/api/v1/companies/" + companyId + "/stock-groups",
            command, key, null, JsonNode.class
        );
    }

    public CompletableFuture<VersionedResponse<MasterDtos.StockGroupDto>> createStockGroup(
        UUID companyId,
        MasterDtos.UpsertStockGroupCommand command,
        UUID intentionId
    ) {
        Objects.requireNonNull(companyId, "companyId must not be null");
        Objects.requireNonNull(command, "command must not be null");
        UUID resolved = intentionId == null ? UUID.randomUUID() : intentionId;
        String key = canonicalizer.deriveIdempotencyKey("stockGroup.create", resolved, command);
        return sendMutationJson(
            resolved, "stockGroup.create", "POST",
            "/api/v1/companies/" + companyId + "/stock-groups",
            command, key, null, MasterDtos.StockGroupDto.class
        );
    }

    public CompletableFuture<VersionedResponse<MasterDtos.StockGroupDto>> updateStockGroup(
        UUID companyId,
        UUID stockGroupId,
        MasterDtos.UpsertStockGroupCommand command,
        String ifMatchEtag,
        UUID intentionId
    ) {
        Objects.requireNonNull(companyId, "companyId must not be null");
        Objects.requireNonNull(stockGroupId, "stockGroupId must not be null");
        Objects.requireNonNull(command, "command must not be null");
        UUID resolved = intentionId == null ? UUID.randomUUID() : intentionId;
        String key = canonicalizer.deriveIdempotencyKey("stockGroup.update", resolved, command);
        return sendMutationJson(
            resolved, "stockGroup.update", "PUT",
            "/api/v1/companies/" + companyId + "/stock-groups/" + stockGroupId,
            command, key, ifMatchEtag, MasterDtos.StockGroupDto.class
        );
    }

    public CompletableFuture<Void> deleteStockGroup(UUID companyId, UUID stockGroupId) {
        Objects.requireNonNull(companyId, "companyId must not be null");
        Objects.requireNonNull(stockGroupId, "stockGroupId must not be null");
        return sendDelete("/api/v1/companies/" + companyId + "/stock-groups/" + stockGroupId);
    }

    public CompletableFuture<JsonNode> listStockCategories(UUID companyId) {
        return listStockCategories(companyId, false);
    }

    public CompletableFuture<JsonNode> listStockCategories(UUID companyId, boolean includeInactive) {
        Objects.requireNonNull(companyId, "companyId must not be null");
        Map<String, String> params = includeInactive ? Map.of("includeInactive", "true") : Map.of();
        return sendGetJson(
            buildPathWithQuery("/api/v1/companies/" + companyId + "/stock-categories", params),
            true,
            new TypeReference<>() {
            }
        );
    }

    public CompletableFuture<List<MasterDtos.StockCategoryDto>> listStockCategoriesTyped(
        UUID companyId,
        boolean includeInactive
    ) {
        Objects.requireNonNull(companyId, "companyId must not be null");
        Map<String, String> params = includeInactive ? Map.of("includeInactive", "true") : Map.of();
        return sendGetJson(
            buildPathWithQuery("/api/v1/companies/" + companyId + "/stock-categories", params),
            true,
            new TypeReference<>() {
            }
        );
    }

    public CompletableFuture<VersionedResponse<MasterDtos.StockCategoryDto>> getStockCategory(
        UUID companyId,
        UUID stockCategoryId
    ) {
        Objects.requireNonNull(companyId, "companyId must not be null");
        Objects.requireNonNull(stockCategoryId, "stockCategoryId must not be null");
        return sendGetVersioned(
            "/api/v1/companies/" + companyId + "/stock-categories/" + stockCategoryId,
            MasterDtos.StockCategoryDto.class
        );
    }

    public CompletableFuture<VersionedResponse<JsonNode>> createStockCategory(
        UUID companyId,
        Map<String, Object> command,
        UUID intentionId
    ) {
        Objects.requireNonNull(companyId, "companyId must not be null");
        Objects.requireNonNull(command, "command must not be null");
        UUID resolved = intentionId == null ? UUID.randomUUID() : intentionId;
        String key = canonicalizer.deriveIdempotencyKey("stockCategory.create", resolved, command);
        return sendMutationJson(
            resolved, "stockCategory.create", "POST",
            "/api/v1/companies/" + companyId + "/stock-categories",
            command, key, null, JsonNode.class
        );
    }

    public CompletableFuture<VersionedResponse<MasterDtos.StockCategoryDto>> createStockCategory(
        UUID companyId,
        MasterDtos.UpsertStockCategoryCommand command,
        UUID intentionId
    ) {
        Objects.requireNonNull(companyId, "companyId must not be null");
        Objects.requireNonNull(command, "command must not be null");
        UUID resolved = intentionId == null ? UUID.randomUUID() : intentionId;
        String key = canonicalizer.deriveIdempotencyKey("stockCategory.create", resolved, command);
        return sendMutationJson(
            resolved, "stockCategory.create", "POST",
            "/api/v1/companies/" + companyId + "/stock-categories",
            command, key, null, MasterDtos.StockCategoryDto.class
        );
    }

    public CompletableFuture<VersionedResponse<MasterDtos.StockCategoryDto>> updateStockCategory(
        UUID companyId,
        UUID stockCategoryId,
        MasterDtos.UpsertStockCategoryCommand command,
        String ifMatchEtag,
        UUID intentionId
    ) {
        Objects.requireNonNull(companyId, "companyId must not be null");
        Objects.requireNonNull(stockCategoryId, "stockCategoryId must not be null");
        Objects.requireNonNull(command, "command must not be null");
        UUID resolved = intentionId == null ? UUID.randomUUID() : intentionId;
        String key = canonicalizer.deriveIdempotencyKey("stockCategory.update", resolved, command);
        return sendMutationJson(
            resolved, "stockCategory.update", "PUT",
            "/api/v1/companies/" + companyId + "/stock-categories/" + stockCategoryId,
            command, key, ifMatchEtag, MasterDtos.StockCategoryDto.class
        );
    }

    public CompletableFuture<Void> deleteStockCategory(UUID companyId, UUID stockCategoryId) {
        Objects.requireNonNull(companyId, "companyId must not be null");
        Objects.requireNonNull(stockCategoryId, "stockCategoryId must not be null");
        return sendDelete("/api/v1/companies/" + companyId + "/stock-categories/" + stockCategoryId);
    }

    public CompletableFuture<JsonNode> listStockItems(
        UUID companyId,
        String query,
        String cursor,
        Integer limit
    ) {
        return listStockItems(companyId, null, query, cursor, limit, false);
    }

    public CompletableFuture<JsonNode> listStockItems(
        UUID companyId,
        UUID stockGroupId,
        String query,
        String cursor,
        Integer limit,
        boolean includeInactive
    ) {
        Objects.requireNonNull(companyId, "companyId must not be null");
        Map<String, String> params = new LinkedHashMap<>();
        if (stockGroupId != null) {
            params.put("stockGroupId", stockGroupId.toString());
        }
        if (query != null && !query.isBlank()) {
            params.put("q", query);
        }
        if (cursor != null && !cursor.isBlank()) {
            params.put("cursor", cursor);
        }
        if (limit != null) {
            params.put("limit", limit.toString());
        }
        if (includeInactive) {
            params.put("includeInactive", "true");
        }
        return sendGetJson(
            buildPathWithQuery("/api/v1/companies/" + companyId + "/stock-items", params),
            true,
            new TypeReference<>() {
            }
        );
    }

    public CompletableFuture<List<MasterDtos.StockItemDto>> listStockItemsTyped(
        UUID companyId,
        UUID stockGroupId,
        String query,
        boolean includeInactive
    ) {
        Objects.requireNonNull(companyId, "companyId must not be null");
        Map<String, String> params = new LinkedHashMap<>();
        if (stockGroupId != null) {
            params.put("stockGroupId", stockGroupId.toString());
        }
        if (query != null && !query.isBlank()) {
            params.put("q", query);
        }
        if (includeInactive) {
            params.put("includeInactive", "true");
        }
        return sendGetJson(
            buildPathWithQuery("/api/v1/companies/" + companyId + "/stock-items", params),
            true,
            new TypeReference<>() {
            }
        );
    }

    public CompletableFuture<VersionedResponse<MasterDtos.StockItemDto>> getStockItem(
        UUID companyId,
        UUID stockItemId
    ) {
        Objects.requireNonNull(companyId, "companyId must not be null");
        Objects.requireNonNull(stockItemId, "stockItemId must not be null");
        return sendGetVersioned(
            "/api/v1/companies/" + companyId + "/stock-items/" + stockItemId,
            MasterDtos.StockItemDto.class
        );
    }

    public CompletableFuture<JsonNode> typeaheadStockItems(UUID companyId, String query, Integer limit) {
        Objects.requireNonNull(companyId, "companyId must not be null");
        Map<String, String> params = new LinkedHashMap<>();
        if (query != null && !query.isBlank()) {
            params.put("q", query);
        }
        if (limit != null) {
            params.put("limit", limit.toString());
        }
        return sendGetJson(
            buildPathWithQuery("/api/v1/companies/" + companyId + "/stock-items/typeahead", params),
            true,
            new TypeReference<>() {
            }
        );
    }

    public CompletableFuture<VersionedResponse<JsonNode>> createStockItem(
        UUID companyId,
        Map<String, Object> command,
        UUID intentionId
    ) {
        Objects.requireNonNull(companyId, "companyId must not be null");
        Objects.requireNonNull(command, "command must not be null");
        UUID resolved = intentionId == null ? UUID.randomUUID() : intentionId;
        String key = canonicalizer.deriveIdempotencyKey("stockItem.create", resolved, command);
        return sendMutationJson(
            resolved, "stockItem.create", "POST",
            "/api/v1/companies/" + companyId + "/stock-items",
            command, key, null, JsonNode.class
        );
    }

    public CompletableFuture<VersionedResponse<MasterDtos.StockItemDto>> createStockItem(
        UUID companyId,
        MasterDtos.UpsertStockItemCommand command,
        UUID intentionId
    ) {
        Objects.requireNonNull(companyId, "companyId must not be null");
        Objects.requireNonNull(command, "command must not be null");
        UUID resolved = intentionId == null ? UUID.randomUUID() : intentionId;
        String key = canonicalizer.deriveIdempotencyKey("stockItem.create", resolved, command);
        return sendMutationJson(
            resolved, "stockItem.create", "POST",
            "/api/v1/companies/" + companyId + "/stock-items",
            command, key, null, MasterDtos.StockItemDto.class
        );
    }

    public CompletableFuture<VersionedResponse<MasterDtos.StockItemDto>> updateStockItem(
        UUID companyId,
        UUID stockItemId,
        MasterDtos.UpsertStockItemCommand command,
        String ifMatchEtag,
        UUID intentionId
    ) {
        Objects.requireNonNull(companyId, "companyId must not be null");
        Objects.requireNonNull(stockItemId, "stockItemId must not be null");
        Objects.requireNonNull(command, "command must not be null");
        UUID resolved = intentionId == null ? UUID.randomUUID() : intentionId;
        String key = canonicalizer.deriveIdempotencyKey("stockItem.update", resolved, command);
        return sendMutationJson(
            resolved, "stockItem.update", "PUT",
            "/api/v1/companies/" + companyId + "/stock-items/" + stockItemId,
            command, key, ifMatchEtag, MasterDtos.StockItemDto.class
        );
    }

    public CompletableFuture<Void> deleteStockItem(UUID companyId, UUID stockItemId) {
        Objects.requireNonNull(companyId, "companyId must not be null");
        Objects.requireNonNull(stockItemId, "stockItemId must not be null");
        return sendDelete("/api/v1/companies/" + companyId + "/stock-items/" + stockItemId);
    }

    public CompletableFuture<JsonNode> listStockItemBatches(UUID companyId, UUID stockItemId) {
        Objects.requireNonNull(companyId, "companyId must not be null");
        Objects.requireNonNull(stockItemId, "stockItemId must not be null");
        return sendGetJson(
            "/api/v1/companies/" + companyId + "/stock-items/" + stockItemId + "/batches",
            true,
            new TypeReference<>() {
            }
        );
    }

    public CompletableFuture<List<StockBatchDto>> listStockItemBatchesTyped(
        UUID companyId,
        UUID stockItemId,
        UUID godownId,
        LocalDate asOfDate
    ) {
        Objects.requireNonNull(companyId, "companyId must not be null");
        Objects.requireNonNull(stockItemId, "stockItemId must not be null");
        Map<String, String> params = new LinkedHashMap<>();
        if (godownId != null) {
            params.put("godownId", godownId.toString());
        }
        if (asOfDate != null) {
            params.put("asOfDate", asOfDate.toString());
        }
        return sendGetJson(
            buildPathWithQuery(
                "/api/v1/companies/" + companyId + "/stock-items/" + stockItemId + "/batches",
                params
            ),
            true,
            new TypeReference<>() {
            }
        );
    }

    public CompletableFuture<JsonNode> listPriceLists(UUID companyId) {
        return listPriceLists(companyId, false);
    }

    public CompletableFuture<JsonNode> listPriceLists(UUID companyId, boolean includeInactive) {
        Objects.requireNonNull(companyId, "companyId must not be null");
        Map<String, String> params = includeInactive ? Map.of("includeInactive", "true") : Map.of();
        return sendGetJson(
            buildPathWithQuery("/api/v1/companies/" + companyId + "/price-lists", params),
            true,
            new TypeReference<>() {
            }
        );
    }

    public CompletableFuture<List<MasterDtos.PriceListDto>> listPriceListsTyped(
        UUID companyId,
        boolean includeInactive
    ) {
        Objects.requireNonNull(companyId, "companyId must not be null");
        Map<String, String> params = includeInactive ? Map.of("includeInactive", "true") : Map.of();
        return sendGetJson(
            buildPathWithQuery("/api/v1/companies/" + companyId + "/price-lists", params),
            true,
            new TypeReference<>() {
            }
        );
    }

    public CompletableFuture<VersionedResponse<MasterDtos.PriceListDto>> getPriceList(
        UUID companyId,
        UUID priceListId
    ) {
        Objects.requireNonNull(companyId, "companyId must not be null");
        Objects.requireNonNull(priceListId, "priceListId must not be null");
        return sendGetVersioned(
            "/api/v1/companies/" + companyId + "/price-lists/" + priceListId,
            MasterDtos.PriceListDto.class
        );
    }

    public CompletableFuture<JsonNode> lookupPriceListRate(
        UUID companyId,
        String priceLevelName,
        UUID stockItemId,
        LocalDate asOfDate,
        BigDecimal qty
    ) {
        Objects.requireNonNull(companyId, "companyId must not be null");
        Map<String, String> params = new LinkedHashMap<>();
        if (priceLevelName != null && !priceLevelName.isBlank()) {
            params.put("priceLevelName", priceLevelName);
        }
        if (stockItemId != null) {
            params.put("stockItemId", stockItemId.toString());
        }
        if (asOfDate != null) {
            params.put("asOfDate", asOfDate.toString());
        }
        if (qty != null) {
            params.put("qty", qty.toPlainString());
        }
        return sendGetJson(
            buildPathWithQuery("/api/v1/companies/" + companyId + "/price-lists/lookup", params),
            true,
            new TypeReference<>() {
            }
        );
    }

    public CompletableFuture<MasterDtos.PriceLookupDto> lookupPriceListRateTyped(
        UUID companyId,
        String priceLevelName,
        UUID stockItemId,
        LocalDate asOfDate,
        BigDecimal qty
    ) {
        Objects.requireNonNull(companyId, "companyId must not be null");
        Map<String, String> params = new LinkedHashMap<>();
        if (priceLevelName != null && !priceLevelName.isBlank()) {
            params.put("priceLevelName", priceLevelName);
        }
        if (stockItemId != null) {
            params.put("stockItemId", stockItemId.toString());
        }
        if (asOfDate != null) {
            params.put("asOfDate", asOfDate.toString());
        }
        if (qty != null) {
            params.put("qty", qty.toPlainString());
        }
        return sendGetJson(
            buildPathWithQuery("/api/v1/companies/" + companyId + "/price-lists/lookup", params),
            true,
            new TypeReference<>() {
            }
        );
    }

    public CompletableFuture<VersionedResponse<JsonNode>> createPriceList(
        UUID companyId,
        Map<String, Object> command,
        UUID intentionId
    ) {
        Objects.requireNonNull(companyId, "companyId must not be null");
        Objects.requireNonNull(command, "command must not be null");
        UUID resolved = intentionId == null ? UUID.randomUUID() : intentionId;
        String key = canonicalizer.deriveIdempotencyKey("priceList.create", resolved, command);
        return sendMutationJson(
            resolved, "priceList.create", "POST",
            "/api/v1/companies/" + companyId + "/price-lists",
            command, key, null, JsonNode.class
        );
    }

    public CompletableFuture<VersionedResponse<MasterDtos.PriceListDto>> createPriceList(
        UUID companyId,
        MasterDtos.UpsertPriceListCommand command,
        UUID intentionId
    ) {
        Objects.requireNonNull(companyId, "companyId must not be null");
        Objects.requireNonNull(command, "command must not be null");
        UUID resolved = intentionId == null ? UUID.randomUUID() : intentionId;
        String key = canonicalizer.deriveIdempotencyKey("priceList.create", resolved, command);
        return sendMutationJson(
            resolved, "priceList.create", "POST",
            "/api/v1/companies/" + companyId + "/price-lists",
            command, key, null, MasterDtos.PriceListDto.class
        );
    }

    public CompletableFuture<VersionedResponse<MasterDtos.PriceListDto>> updatePriceList(
        UUID companyId,
        UUID priceListId,
        MasterDtos.UpsertPriceListCommand command,
        String ifMatchEtag,
        UUID intentionId
    ) {
        Objects.requireNonNull(companyId, "companyId must not be null");
        Objects.requireNonNull(priceListId, "priceListId must not be null");
        Objects.requireNonNull(command, "command must not be null");
        UUID resolved = intentionId == null ? UUID.randomUUID() : intentionId;
        String key = canonicalizer.deriveIdempotencyKey("priceList.update", resolved, command);
        return sendMutationJson(
            resolved, "priceList.update", "PUT",
            "/api/v1/companies/" + companyId + "/price-lists/" + priceListId,
            command, key, ifMatchEtag, MasterDtos.PriceListDto.class
        );
    }

    public CompletableFuture<Void> deletePriceList(UUID companyId, UUID priceListId) {
        Objects.requireNonNull(companyId, "companyId must not be null");
        Objects.requireNonNull(priceListId, "priceListId must not be null");
        return sendDelete("/api/v1/companies/" + companyId + "/price-lists/" + priceListId);
    }

    public CompletableFuture<JsonNode> listBoms(UUID companyId) {
        return listBoms(companyId, null, false);
    }

    public CompletableFuture<JsonNode> listBoms(UUID companyId, UUID stockItemId, boolean includeInactive) {
        Objects.requireNonNull(companyId, "companyId must not be null");
        Map<String, String> params = new LinkedHashMap<>();
        if (stockItemId != null) {
            params.put("stockItemId", stockItemId.toString());
        }
        if (includeInactive) {
            params.put("includeInactive", "true");
        }
        return sendGetJson(
            buildPathWithQuery("/api/v1/companies/" + companyId + "/boms", params),
            true,
            new TypeReference<>() {
            }
        );
    }

    public CompletableFuture<List<MasterDtos.BomDto>> listBomsTyped(
        UUID companyId,
        UUID stockItemId,
        boolean includeInactive
    ) {
        Objects.requireNonNull(companyId, "companyId must not be null");
        Map<String, String> params = new LinkedHashMap<>();
        if (stockItemId != null) {
            params.put("stockItemId", stockItemId.toString());
        }
        if (includeInactive) {
            params.put("includeInactive", "true");
        }
        return sendGetJson(
            buildPathWithQuery("/api/v1/companies/" + companyId + "/boms", params),
            true,
            new TypeReference<>() {
            }
        );
    }

    public CompletableFuture<VersionedResponse<MasterDtos.BomDto>> getBom(UUID companyId, UUID bomId) {
        Objects.requireNonNull(companyId, "companyId must not be null");
        Objects.requireNonNull(bomId, "bomId must not be null");
        return sendGetVersioned("/api/v1/companies/" + companyId + "/boms/" + bomId, MasterDtos.BomDto.class);
    }

    public CompletableFuture<VersionedResponse<JsonNode>> createBom(
        UUID companyId,
        Map<String, Object> command,
        UUID intentionId
    ) {
        Objects.requireNonNull(companyId, "companyId must not be null");
        Objects.requireNonNull(command, "command must not be null");
        UUID resolved = intentionId == null ? UUID.randomUUID() : intentionId;
        String key = canonicalizer.deriveIdempotencyKey("bom.create", resolved, command);
        return sendMutationJson(
            resolved, "bom.create", "POST",
            "/api/v1/companies/" + companyId + "/boms",
            command, key, null, JsonNode.class
        );
    }

    public CompletableFuture<VersionedResponse<MasterDtos.BomDto>> createBom(
        UUID companyId,
        MasterDtos.UpsertBomCommand command,
        UUID intentionId
    ) {
        Objects.requireNonNull(companyId, "companyId must not be null");
        Objects.requireNonNull(command, "command must not be null");
        UUID resolved = intentionId == null ? UUID.randomUUID() : intentionId;
        String key = canonicalizer.deriveIdempotencyKey("bom.create", resolved, command);
        return sendMutationJson(
            resolved, "bom.create", "POST",
            "/api/v1/companies/" + companyId + "/boms",
            command, key, null, MasterDtos.BomDto.class
        );
    }

    public CompletableFuture<VersionedResponse<MasterDtos.BomDto>> updateBom(
        UUID companyId,
        UUID bomId,
        MasterDtos.UpsertBomCommand command,
        String ifMatchEtag,
        UUID intentionId
    ) {
        Objects.requireNonNull(companyId, "companyId must not be null");
        Objects.requireNonNull(bomId, "bomId must not be null");
        Objects.requireNonNull(command, "command must not be null");
        UUID resolved = intentionId == null ? UUID.randomUUID() : intentionId;
        String key = canonicalizer.deriveIdempotencyKey("bom.update", resolved, command);
        return sendMutationJson(
            resolved, "bom.update", "PUT",
            "/api/v1/companies/" + companyId + "/boms/" + bomId,
            command, key, ifMatchEtag, MasterDtos.BomDto.class
        );
    }

    public CompletableFuture<Void> deleteBom(UUID companyId, UUID bomId) {
        Objects.requireNonNull(companyId, "companyId must not be null");
        Objects.requireNonNull(bomId, "bomId must not be null");
        return sendDelete("/api/v1/companies/" + companyId + "/boms/" + bomId);
    }

    public CompletableFuture<JsonNode> listOpenOrders(UUID companyId, String orderType) {
        Objects.requireNonNull(companyId, "companyId must not be null");
        Map<String, String> params = new LinkedHashMap<>();
        if (orderType != null && !orderType.isBlank()) {
            params.put("orderType", orderType);
        }
        return sendGetJson(
            buildPathWithQuery("/api/v1/companies/" + companyId + "/orders/open", params),
            true,
            new TypeReference<>() {
            }
        );
    }

    public CompletableFuture<List<SupplyChainDtos.OpenOrderLineDto>> listOpenOrdersTyped(
        UUID companyId,
        String orderType,
        UUID partyLedgerId,
        String statusFilter,
        UUID stockGroupId,
        UUID stockItemId,
        LocalDate asOfDate
    ) {
        Objects.requireNonNull(companyId, "companyId must not be null");
        Map<String, String> params = new LinkedHashMap<>();
        if (orderType != null && !orderType.isBlank()) {
            params.put("orderType", orderType.trim());
        }
        if (partyLedgerId != null) {
            params.put("partyLedgerId", partyLedgerId.toString());
        }
        if (statusFilter != null && !statusFilter.isBlank()) {
            params.put("statusFilter", statusFilter.trim());
        }
        if (stockGroupId != null) {
            params.put("stockGroupId", stockGroupId.toString());
        }
        if (stockItemId != null) {
            params.put("stockItemId", stockItemId.toString());
        }
        if (asOfDate != null) {
            params.put("asOfDate", asOfDate.toString());
        }
        return sendGetJson(
            buildPathWithQuery("/api/v1/companies/" + companyId + "/orders/open", params),
            true,
            new TypeReference<>() {
            }
        );
    }

    public CompletableFuture<VersionedResponse<SupplyChainDtos.OpenOrderLineDto>> precloseOrder(
        UUID companyId,
        UUID orderAllocationId,
        SupplyChainDtos.PrecloseOrderRequest request,
        String ifMatchEtag,
        UUID intentionId
    ) {
        Objects.requireNonNull(companyId, "companyId must not be null");
        Objects.requireNonNull(orderAllocationId, "orderAllocationId must not be null");
        Objects.requireNonNull(request, "request must not be null");
        UUID resolved = intentionId == null ? UUID.randomUUID() : intentionId;
        String key = canonicalizer.deriveIdempotencyKey("order.preclose", resolved, request);
        return sendMutationJson(
            resolved, "order.preclose", "POST",
            "/api/v1/companies/" + companyId + "/orders/" + orderAllocationId + "/preclose",
            request, key, ifMatchEtag, SupplyChainDtos.OpenOrderLineDto.class
        );
    }

    public CompletableFuture<VersionedResponse<SupplyChainDtos.PhysicalStockPreviewResponse>> previewPhysicalStock(
        UUID companyId,
        SupplyChainDtos.PhysicalStockPreviewRequest request,
        UUID intentionId
    ) {
        Objects.requireNonNull(companyId, "companyId must not be null");
        Objects.requireNonNull(request, "request must not be null");
        UUID resolved = intentionId == null ? UUID.randomUUID() : intentionId;
        String key = canonicalizer.deriveIdempotencyKey("voucher.physicalStockPreview", resolved, request);
        return sendMutationJson(
            resolved, "voucher.physicalStockPreview", "POST",
            "/api/v1/companies/" + companyId + "/vouchers/physical-stock-preview",
            request, key, null, SupplyChainDtos.PhysicalStockPreviewResponse.class
        );
    }

    public CompletableFuture<VersionedResponse<JsonNode>> previewManufacturingBom(
        UUID companyId,
        Map<String, Object> command,
        UUID intentionId
    ) {
        Objects.requireNonNull(companyId, "companyId must not be null");
        Objects.requireNonNull(command, "command must not be null");
        UUID resolved = intentionId == null ? UUID.randomUUID() : intentionId;
        String key = canonicalizer.deriveIdempotencyKey("voucher.mfgPreview", resolved, command);
        return sendMutationJson(
            resolved, "voucher.mfgPreview", "POST",
            "/api/v1/companies/" + companyId + "/vouchers/manufacturing-preview",
            command, key, null, JsonNode.class
        );
    }

    public CompletableFuture<VersionedResponse<SupplyChainDtos.ManufacturingPreviewResponse>> previewManufacturingBomTyped(
        UUID companyId,
        SupplyChainDtos.ManufacturingPreviewRequest request,
        UUID intentionId
    ) {
        Objects.requireNonNull(companyId, "companyId must not be null");
        Objects.requireNonNull(request, "request must not be null");
        UUID resolved = intentionId == null ? UUID.randomUUID() : intentionId;
        String key = canonicalizer.deriveIdempotencyKey("voucher.mfgPreview", resolved, request);
        return sendMutationJson(
            resolved, "voucher.mfgPreview", "POST",
            "/api/v1/companies/" + companyId + "/vouchers/manufacturing-preview",
            request, key, null, SupplyChainDtos.ManufacturingPreviewResponse.class
        );
    }

    // =========================================================================
    // Domain 6: Additional Voucher & Open-Bill Operations
    // =========================================================================

    public CompletableFuture<JsonNode> getNextVoucherNumber(
        UUID companyId,
        UUID voucherTypeId,
        LocalDate voucherDate
    ) {
        return getNextVoucherNumber(companyId, voucherTypeId, voucherDate, null);
    }

    public CompletableFuture<JsonNode> getNextVoucherNumber(
        UUID companyId,
        UUID voucherTypeId,
        LocalDate voucherDate,
        UUID gstRegistrationId
    ) {
        Objects.requireNonNull(companyId, "companyId must not be null");
        Map<String, String> params = new LinkedHashMap<>();
        if (voucherTypeId != null) {
            params.put("voucherTypeId", voucherTypeId.toString());
        }
        if (voucherDate != null) {
            params.put("voucherDate", voucherDate.toString());
        }
        if (gstRegistrationId != null) {
            params.put("gstRegistrationId", gstRegistrationId.toString());
        }
        return sendGetJson(
            buildPathWithQuery("/api/v1/companies/" + companyId + "/vouchers/next-number", params),
            true,
            new TypeReference<>() {
            }
        );
    }

    public CompletableFuture<NextVoucherNumberDto> getNextVoucherNumberTyped(
        UUID companyId,
        UUID voucherTypeId,
        String voucherTypeName,
        LocalDate voucherDate,
        UUID gstRegistrationId
    ) {
        Objects.requireNonNull(companyId, "companyId must not be null");
        Map<String, String> params = new LinkedHashMap<>();
        if (voucherTypeId != null) {
            params.put("voucherTypeId", voucherTypeId.toString());
        }
        if (voucherTypeName != null && !voucherTypeName.isBlank()) {
            params.put("voucherTypeName", voucherTypeName.trim());
        }
        if (voucherDate != null) {
            params.put("voucherDate", voucherDate.toString());
        }
        if (gstRegistrationId != null) {
            params.put("gstRegistrationId", gstRegistrationId.toString());
        }
        return sendGetJson(
            buildPathWithQuery("/api/v1/companies/" + companyId + "/vouchers/next-number", params),
            true,
            new TypeReference<>() {
            }
        );
    }

    public CompletableFuture<VersionedResponse<VoucherDto>> reverseVoucher(
        UUID companyId,
        UUID voucherId,
        Map<String, Object> command,
        String ifMatchEtag,
        UUID intentionId
    ) {
        Objects.requireNonNull(companyId, "companyId must not be null");
        Objects.requireNonNull(voucherId, "voucherId must not be null");
        Map<String, Object> safeBody = command == null ? Map.of() : command;
        UUID resolved = intentionId == null ? UUID.randomUUID() : intentionId;
        String key = canonicalizer.deriveIdempotencyKey("voucher.reverse", resolved, safeBody);
        return sendMutationJson(
            resolved, "voucher.reverse", "POST",
            "/api/v1/companies/" + companyId + "/vouchers/" + voucherId + "/reverse",
            safeBody, key, ifMatchEtag, VoucherDto.class
        );
    }

    public CompletableFuture<JsonNode> listOpenBills(UUID companyId, UUID ledgerId) {
        Objects.requireNonNull(companyId, "companyId must not be null");
        Objects.requireNonNull(ledgerId, "ledgerId must not be null");
        return sendGetJson(
            "/api/v1/companies/" + companyId + "/ledgers/" + ledgerId + "/open-bills",
            true,
            new TypeReference<>() {
            }
        );
    }

    public CompletableFuture<List<OpenBillDto>> listOpenBillsTyped(
        UUID companyId,
        UUID ledgerId,
        UUID excludeVoucherId
    ) {
        Objects.requireNonNull(companyId, "companyId must not be null");
        Objects.requireNonNull(ledgerId, "ledgerId must not be null");
        Map<String, String> params = new LinkedHashMap<>();
        if (excludeVoucherId != null) {
            params.put("excludeVoucherId", excludeVoucherId.toString());
        }
        return sendGetJson(
            buildPathWithQuery(
                "/api/v1/companies/" + companyId + "/ledgers/" + ledgerId + "/open-bills",
                params
            ),
            true,
            new TypeReference<>() {
            }
        );
    }

    // =========================================================================
    // Domain 7: Financial & Inventory Reports, SmartFind & MCA Edit Log
    // =========================================================================

    public CompletableFuture<ProfitAndLossReportDto> getProfitAndLoss(
        UUID companyId,
        LocalDate fromDate,
        LocalDate toDate,
        boolean includeOptional
    ) {
        return getProfitAndLoss(companyId, fromDate, toDate, "HORIZONTAL", includeOptional, false, "UNITS");
    }

    public CompletableFuture<ProfitAndLossReportDto> getProfitAndLoss(
        UUID companyId,
        LocalDate fromDate,
        LocalDate toDate,
        String format,
        boolean includeOptional,
        boolean includePostDated,
        String roundingScale
    ) {
        Objects.requireNonNull(companyId, "companyId must not be null");
        Map<String, String> params = new LinkedHashMap<>();
        if (fromDate != null) {
            params.put("fromDate", fromDate.toString());
        }
        if (toDate != null) {
            params.put("toDate", toDate.toString());
        }
        if (format != null && !format.isBlank()) {
            params.put("format", format);
        }
        params.put("includeOptional", Boolean.toString(includeOptional));
        if (includePostDated) {
            params.put("includePostDated", "true");
        }
        if (roundingScale != null && !roundingScale.isBlank()) {
            params.put("roundingScale", roundingScale);
        }
        return sendGetJson(
            buildPathWithQuery("/api/v1/companies/" + companyId + "/reports/profit-and-loss", params),
            true,
            new TypeReference<>() {
            }
        );
    }

    public CompletableFuture<JsonNode> getScheduleIiiReport(
        UUID companyId,
        LocalDate asOfDate,
        LocalDate comparativeAsOfDate
    ) {
        Objects.requireNonNull(companyId, "companyId must not be null");
        Map<String, String> params = new LinkedHashMap<>();
        if (asOfDate != null) {
            params.put("asOfDate", asOfDate.toString());
        }
        if (comparativeAsOfDate != null) {
            params.put("comparativeAsOfDate", comparativeAsOfDate.toString());
        }
        return sendGetJson(
            buildPathWithQuery("/api/v1/companies/" + companyId + "/reports/schedule-iii", params),
            true,
            new TypeReference<>() {
            }
        );
    }

    public CompletableFuture<FinancialReportDtos.ScheduleIiiReportDto> getScheduleIiiTyped(
        UUID companyId,
        LocalDate asOfDate,
        LocalDate comparativeAsOfDate,
        String entityFormat,
        String roundingScale,
        boolean includeOptional,
        boolean includePostDated
    ) {
        Objects.requireNonNull(companyId, "companyId must not be null");
        Map<String, String> params = new LinkedHashMap<>();
        if (asOfDate != null) {
            params.put("asOfDate", asOfDate.toString());
        }
        if (comparativeAsOfDate != null) {
            params.put("comparativeAsOfDate", comparativeAsOfDate.toString());
        }
        if (entityFormat != null && !entityFormat.isBlank()) {
            params.put("entityFormat", entityFormat);
        }
        if (roundingScale != null && !roundingScale.isBlank()) {
            params.put("roundingScale", roundingScale);
        }
        if (includeOptional) {
            params.put("includeOptional", "true");
        }
        if (includePostDated) {
            params.put("includePostDated", "true");
        }
        return sendGetJson(
            buildPathWithQuery("/api/v1/companies/" + companyId + "/reports/schedule-iii", params),
            true,
            new TypeReference<>() {
            }
        );
    }

    public CompletableFuture<JsonNode> getCashFlowReport(
        UUID companyId,
        LocalDate fromDate,
        LocalDate toDate
    ) {
        Objects.requireNonNull(companyId, "companyId must not be null");
        Map<String, String> params = new LinkedHashMap<>();
        if (fromDate != null) {
            params.put("fromDate", fromDate.toString());
        }
        if (toDate != null) {
            params.put("toDate", toDate.toString());
        }
        return sendGetJson(
            buildPathWithQuery("/api/v1/companies/" + companyId + "/reports/cash-flow", params),
            true,
            new TypeReference<>() {
            }
        );
    }

    public CompletableFuture<FinancialReportDtos.CashFlowReportDto> getCashFlowTyped(
        UUID companyId,
        LocalDate fromDate,
        LocalDate toDate,
        boolean includeOptional,
        boolean includePostDated,
        String roundingScale
    ) {
        Objects.requireNonNull(companyId, "companyId must not be null");
        Map<String, String> params = new LinkedHashMap<>();
        if (fromDate != null) {
            params.put("fromDate", fromDate.toString());
        }
        if (toDate != null) {
            params.put("toDate", toDate.toString());
        }
        if (includeOptional) {
            params.put("includeOptional", "true");
        }
        if (includePostDated) {
            params.put("includePostDated", "true");
        }
        if (roundingScale != null && !roundingScale.isBlank()) {
            params.put("roundingScale", roundingScale);
        }
        return sendGetJson(
            buildPathWithQuery("/api/v1/companies/" + companyId + "/reports/cash-flow", params),
            true,
            new TypeReference<>() {
            }
        );
    }

    public CompletableFuture<FinancialReportDtos.FundsFlowReportDto> getFundsFlowTyped(
        UUID companyId,
        LocalDate fromDate,
        LocalDate toDate,
        boolean includeOptional,
        boolean includePostDated,
        String roundingScale
    ) {
        Objects.requireNonNull(companyId, "companyId must not be null");
        Map<String, String> params = new LinkedHashMap<>();
        if (fromDate != null) {
            params.put("fromDate", fromDate.toString());
        }
        if (toDate != null) {
            params.put("toDate", toDate.toString());
        }
        if (includeOptional) {
            params.put("includeOptional", "true");
        }
        if (includePostDated) {
            params.put("includePostDated", "true");
        }
        if (roundingScale != null && !roundingScale.isBlank()) {
            params.put("roundingScale", roundingScale);
        }
        return sendGetJson(
            buildPathWithQuery("/api/v1/companies/" + companyId + "/reports/funds-flow", params),
            true,
            new TypeReference<>() {
            }
        );
    }

    public CompletableFuture<JsonNode> getRatioAnalysisReport(
        UUID companyId,
        LocalDate fromDate,
        LocalDate toDate
    ) {
        Objects.requireNonNull(companyId, "companyId must not be null");
        Map<String, String> params = new LinkedHashMap<>();
        if (fromDate != null) {
            params.put("fromDate", fromDate.toString());
        }
        if (toDate != null) {
            params.put("toDate", toDate.toString());
        }
        return sendGetJson(
            buildPathWithQuery("/api/v1/companies/" + companyId + "/reports/ratios", params),
            true,
            new TypeReference<>() {
            }
        );
    }

    public CompletableFuture<FinancialReportDtos.RatioAnalysisReportDto> getRatioAnalysisTyped(
        UUID companyId,
        LocalDate fromDate,
        LocalDate toDate,
        boolean includeOptional,
        boolean includePostDated,
        String roundingScale
    ) {
        Objects.requireNonNull(companyId, "companyId must not be null");
        Map<String, String> params = new LinkedHashMap<>();
        if (fromDate != null) {
            params.put("fromDate", fromDate.toString());
        }
        if (toDate != null) {
            params.put("toDate", toDate.toString());
        }
        if (includeOptional) {
            params.put("includeOptional", "true");
        }
        if (includePostDated) {
            params.put("includePostDated", "true");
        }
        if (roundingScale != null && !roundingScale.isBlank()) {
            params.put("roundingScale", roundingScale);
        }
        return sendGetJson(
            buildPathWithQuery("/api/v1/companies/" + companyId + "/reports/ratios", params),
            true,
            new TypeReference<>() {
            }
        );
    }

    public CompletableFuture<JsonNode> getAgeingReport(
        UUID companyId,
        String type,
        LocalDate asOfDate
    ) {
        Objects.requireNonNull(companyId, "companyId must not be null");
        Map<String, String> params = new LinkedHashMap<>();
        if (type != null && !type.isBlank()) {
            params.put("type", type);
        }
        if (asOfDate != null) {
            params.put("asOfDate", asOfDate.toString());
        }
        return sendGetJson(
            buildPathWithQuery("/api/v1/companies/" + companyId + "/reports/ageing", params),
            true,
            new TypeReference<>() {
            }
        );
    }

    public CompletableFuture<FinancialReportDtos.AgeingReportDto> getAgeingTyped(
        UUID companyId,
        String type,
        LocalDate asOfDate,
        String ageingBy,
        String buckets,
        UUID ledgerId,
        UUID groupId,
        boolean includeOptional,
        boolean includePostDated,
        String roundingScale
    ) {
        Objects.requireNonNull(companyId, "companyId must not be null");
        Map<String, String> params = new LinkedHashMap<>();
        if (type != null && !type.isBlank()) {
            params.put("type", type);
        }
        if (asOfDate != null) {
            params.put("asOfDate", asOfDate.toString());
        }
        if (ageingBy != null && !ageingBy.isBlank()) {
            params.put("ageingBy", ageingBy);
        }
        if (buckets != null && !buckets.isBlank()) {
            params.put("buckets", buckets);
        }
        if (ledgerId != null) {
            params.put("ledgerId", ledgerId.toString());
        }
        if (groupId != null) {
            params.put("groupId", groupId.toString());
        }
        if (includeOptional) {
            params.put("includeOptional", "true");
        }
        if (includePostDated) {
            params.put("includePostDated", "true");
        }
        if (roundingScale != null && !roundingScale.isBlank()) {
            params.put("roundingScale", roundingScale);
        }
        return sendGetJson(
            buildPathWithQuery("/api/v1/companies/" + companyId + "/reports/ageing", params),
            true,
            new TypeReference<>() {
            }
        );
    }

    public CompletableFuture<FinancialReportDtos.CostCentreReportDto> getCostCentresTyped(
        UUID companyId,
        String view,
        UUID categoryId,
        UUID costCentreId,
        UUID ledgerId,
        UUID groupId,
        LocalDate fromDate,
        LocalDate toDate,
        boolean includeOptional,
        boolean includePostDated,
        String roundingScale
    ) {
        Objects.requireNonNull(companyId, "companyId must not be null");
        Map<String, String> params = new LinkedHashMap<>();
        if (view != null && !view.isBlank()) {
            params.put("view", view);
        }
        if (categoryId != null) {
            params.put("categoryId", categoryId.toString());
        }
        if (costCentreId != null) {
            params.put("costCentreId", costCentreId.toString());
        }
        if (ledgerId != null) {
            params.put("ledgerId", ledgerId.toString());
        }
        if (groupId != null) {
            params.put("groupId", groupId.toString());
        }
        if (fromDate != null) {
            params.put("fromDate", fromDate.toString());
        }
        if (toDate != null) {
            params.put("toDate", toDate.toString());
        }
        if (includeOptional) {
            params.put("includeOptional", "true");
        }
        if (includePostDated) {
            params.put("includePostDated", "true");
        }
        if (roundingScale != null && !roundingScale.isBlank()) {
            params.put("roundingScale", roundingScale);
        }
        return sendGetJson(
            buildPathWithQuery("/api/v1/companies/" + companyId + "/reports/cost-centres", params),
            true,
            new TypeReference<>() {
            }
        );
    }

    public CompletableFuture<JsonNode> getStockSummaryReport(
        UUID companyId,
        LocalDate fromDate,
        LocalDate toDate
    ) {
        Objects.requireNonNull(companyId, "companyId must not be null");
        Map<String, String> params = new LinkedHashMap<>();
        if (fromDate != null) {
            params.put("fromDate", fromDate.toString());
        }
        if (toDate != null) {
            params.put("toDate", toDate.toString());
        }
        return sendGetJson(
            buildPathWithQuery("/api/v1/companies/" + companyId + "/reports/stock-summary", params),
            true,
            new TypeReference<>() {
            }
        );
    }

    public CompletableFuture<JsonNode> getGodownSummaryReport(
        UUID companyId,
        UUID godownId,
        LocalDate asOfDate
    ) {
        Objects.requireNonNull(companyId, "companyId must not be null");
        Map<String, String> params = new LinkedHashMap<>();
        if (godownId != null) {
            params.put("godownId", godownId.toString());
        }
        if (asOfDate != null) {
            params.put("asOfDate", asOfDate.toString());
        }
        return sendGetJson(
            buildPathWithQuery("/api/v1/companies/" + companyId + "/reports/godown-summary", params),
            true,
            new TypeReference<>() {
            }
        );
    }

    public CompletableFuture<JsonNode> getMovementAnalysisReport(
        UUID companyId,
        UUID stockItemId,
        LocalDate fromDate,
        LocalDate toDate
    ) {
        Objects.requireNonNull(companyId, "companyId must not be null");
        Map<String, String> params = new LinkedHashMap<>();
        if (stockItemId != null) {
            params.put("stockItemId", stockItemId.toString());
        }
        if (fromDate != null) {
            params.put("fromDate", fromDate.toString());
        }
        if (toDate != null) {
            params.put("toDate", toDate.toString());
        }
        return sendGetJson(
            buildPathWithQuery("/api/v1/companies/" + companyId + "/reports/movement-analysis", params),
            true,
            new TypeReference<>() {
            }
        );
    }

    public CompletableFuture<JsonNode> getBatchAgeingReport(UUID companyId, LocalDate asOfDate) {
        Objects.requireNonNull(companyId, "companyId must not be null");
        Map<String, String> params = new LinkedHashMap<>();
        if (asOfDate != null) {
            params.put("asOfDate", asOfDate.toString());
        }
        return sendGetJson(
            buildPathWithQuery("/api/v1/companies/" + companyId + "/reports/batch-ageing", params),
            true,
            new TypeReference<>() {
            }
        );
    }

    // -------------------------------------------------------------------------
    // Wave 4 Strongly-Typed Inventory Books & Statements Endpoints (GAP-W4-SWG-006)
    // -------------------------------------------------------------------------

    public CompletableFuture<SupplyChainDtos.StockSummaryReportDto> getStockSummaryTyped(
        UUID companyId,
        LocalDate fromDate,
        LocalDate toDate,
        UUID stockGroupId,
        String valuationMethodOverride,
        boolean includeOptional,
        boolean includeZero,
        boolean showProfit,
        String groupBy
    ) {
        Objects.requireNonNull(companyId, "companyId must not be null");
        Map<String, String> params = new LinkedHashMap<>();
        if (fromDate != null) {
            params.put("fromDate", fromDate.toString());
        }
        if (toDate != null) {
            params.put("toDate", toDate.toString());
        }
        if (stockGroupId != null) {
            params.put("stockGroupId", stockGroupId.toString());
        }
        if (valuationMethodOverride != null && !valuationMethodOverride.isBlank()) {
            params.put("valuationMethodOverride", valuationMethodOverride.trim());
        }
        params.put("includeOptional", Boolean.toString(includeOptional));
        params.put("includeZero", Boolean.toString(includeZero));
        params.put("showProfit", Boolean.toString(showProfit));
        if (groupBy != null && !groupBy.isBlank()) {
            params.put("groupBy", groupBy.trim());
        }
        return sendGetJson(
            buildPathWithQuery("/api/v1/companies/" + companyId + "/reports/stock-summary", params),
            true,
            new TypeReference<>() {
            }
        );
    }

    public CompletableFuture<SupplyChainDtos.StockItemMonthlyReportDto> getStockItemMonthly(
        UUID companyId,
        UUID stockItemId,
        LocalDate fromDate,
        LocalDate toDate,
        UUID godownId,
        String valuationMethod,
        boolean includeOptional
    ) {
        Objects.requireNonNull(companyId, "companyId must not be null");
        Objects.requireNonNull(stockItemId, "stockItemId must not be null");
        Map<String, String> params = new LinkedHashMap<>();
        params.put("stockItemId", stockItemId.toString());
        if (fromDate != null) {
            params.put("fromDate", fromDate.toString());
        }
        if (toDate != null) {
            params.put("toDate", toDate.toString());
        }
        if (godownId != null) {
            params.put("godownId", godownId.toString());
        }
        if (valuationMethod != null && !valuationMethod.isBlank()) {
            params.put("valuationMethod", valuationMethod.trim());
        }
        params.put("includeOptional", Boolean.toString(includeOptional));
        return sendGetJson(
            buildPathWithQuery("/api/v1/companies/" + companyId + "/reports/stock-item-monthly", params),
            true,
            new TypeReference<>() {
            }
        );
    }

    public CompletableFuture<SupplyChainDtos.GodownSummaryReportDto> getGodownSummaryTyped(
        UUID companyId,
        UUID godownId,
        LocalDate fromDate,
        LocalDate asOfDate
    ) {
        Objects.requireNonNull(companyId, "companyId must not be null");
        Map<String, String> params = new LinkedHashMap<>();
        if (godownId != null) {
            params.put("godownId", godownId.toString());
        }
        if (fromDate != null) {
            params.put("fromDate", fromDate.toString());
        }
        if (asOfDate != null) {
            params.put("asOfDate", asOfDate.toString());
        }
        return sendGetJson(
            buildPathWithQuery("/api/v1/companies/" + companyId + "/reports/godown-summary", params),
            true,
            new TypeReference<>() {
            }
        );
    }

    public CompletableFuture<SupplyChainDtos.MovementAnalysisReportDto> getMovementAnalysisTyped(
        UUID companyId,
        String groupBy,
        UUID stockItemId,
        UUID stockGroupId,
        UUID partyLedgerId,
        LocalDate fromDate,
        LocalDate toDate
    ) {
        Objects.requireNonNull(companyId, "companyId must not be null");
        Map<String, String> params = new LinkedHashMap<>();
        if (groupBy != null && !groupBy.isBlank()) {
            params.put("groupBy", groupBy.trim());
        }
        if (stockItemId != null) {
            params.put("stockItemId", stockItemId.toString());
        }
        if (stockGroupId != null) {
            params.put("stockGroupId", stockGroupId.toString());
        }
        if (partyLedgerId != null) {
            params.put("partyLedgerId", partyLedgerId.toString());
        }
        if (fromDate != null) {
            params.put("fromDate", fromDate.toString());
        }
        if (toDate != null) {
            params.put("toDate", toDate.toString());
        }
        return sendGetJson(
            buildPathWithQuery("/api/v1/companies/" + companyId + "/reports/movement-analysis", params),
            true,
            new TypeReference<>() {
            }
        );
    }

    public CompletableFuture<SupplyChainDtos.BatchAgeingReportDto> getBatchAgeingTyped(
        UUID companyId,
        UUID stockItemId,
        LocalDate asOfDate,
        Integer expiryThresholdDays
    ) {
        Objects.requireNonNull(companyId, "companyId must not be null");
        Map<String, String> params = new LinkedHashMap<>();
        if (stockItemId != null) {
            params.put("stockItemId", stockItemId.toString());
        }
        if (asOfDate != null) {
            params.put("asOfDate", asOfDate.toString());
        }
        if (expiryThresholdDays != null) {
            params.put("expiryThresholdDays", expiryThresholdDays.toString());
        }
        return sendGetJson(
            buildPathWithQuery("/api/v1/companies/" + companyId + "/reports/batch-ageing", params),
            true,
            new TypeReference<>() {
            }
        );
    }

    public CompletableFuture<SupplyChainDtos.BillsPendingReportDto> getBillsPending(
        UUID companyId,
        String type,
        LocalDate asOfDate,
        UUID partyLedgerId
    ) {
        Objects.requireNonNull(companyId, "companyId must not be null");
        Map<String, String> params = new LinkedHashMap<>();
        if (type != null && !type.isBlank()) {
            params.put("type", type.trim());
        }
        if (asOfDate != null) {
            params.put("asOfDate", asOfDate.toString());
        }
        if (partyLedgerId != null) {
            params.put("partyLedgerId", partyLedgerId.toString());
        }
        return sendGetJson(
            buildPathWithQuery("/api/v1/companies/" + companyId + "/reports/bills-pending", params),
            true,
            new TypeReference<>() {
            }
        );
    }

    public CompletableFuture<SupplyChainDtos.InventoryRegisterReportDto> getInventoryRegisters(
        UUID companyId,
        String type,
        LocalDate fromDate,
        LocalDate toDate
    ) {
        Objects.requireNonNull(companyId, "companyId must not be null");
        Map<String, String> params = new LinkedHashMap<>();
        if (type != null && !type.isBlank()) {
            params.put("type", type.trim());
        }
        if (fromDate != null) {
            params.put("fromDate", fromDate.toString());
        }
        if (toDate != null) {
            params.put("toDate", toDate.toString());
        }
        return sendGetJson(
            buildPathWithQuery("/api/v1/companies/" + companyId + "/reports/inventory-registers", params),
            true,
            new TypeReference<>() {
            }
        );
    }

    public CompletableFuture<SupplyChainDtos.StockCategorySummaryReportDto> getStockCategorySummary(
        UUID companyId,
        UUID stockCategoryId,
        LocalDate fromDate,
        LocalDate toDate,
        String valuationMethodOverride
    ) {
        Objects.requireNonNull(companyId, "companyId must not be null");
        Map<String, String> params = new LinkedHashMap<>();
        if (stockCategoryId != null) {
            params.put("stockCategoryId", stockCategoryId.toString());
        }
        if (fromDate != null) {
            params.put("fromDate", fromDate.toString());
        }
        if (toDate != null) {
            params.put("toDate", toDate.toString());
        }
        if (valuationMethodOverride != null && !valuationMethodOverride.isBlank()) {
            params.put("valuationMethodOverride", valuationMethodOverride.trim());
        }
        return sendGetJson(
            buildPathWithQuery("/api/v1/companies/" + companyId + "/reports/stock-category-summary", params),
            true,
            new TypeReference<>() {
            }
        );
    }

    public CompletableFuture<SupplyChainDtos.BomCostEstimationReportDto> getBomCostEstimation(
        UUID companyId,
        UUID bomId,
        UUID stockItemId,
        UUID stockGroupId,
        BigDecimal quantity,
        LocalDate asOfDate
    ) {
        Objects.requireNonNull(companyId, "companyId must not be null");
        Map<String, String> params = new LinkedHashMap<>();
        if (bomId != null) {
            params.put("bomId", bomId.toString());
        }
        if (stockItemId != null) {
            params.put("stockItemId", stockItemId.toString());
        }
        if (stockGroupId != null) {
            params.put("stockGroupId", stockGroupId.toString());
        }
        if (quantity != null) {
            params.put("quantity", quantity.toPlainString());
        }
        if (asOfDate != null) {
            params.put("asOfDate", asOfDate.toString());
        }
        return sendGetJson(
            buildPathWithQuery("/api/v1/companies/" + companyId + "/reports/bom-cost-estimation", params),
            true,
            new TypeReference<>() {
            }
        );
    }

    public CompletableFuture<JsonNode> smartFind(UUID companyId, String query, Integer limit) {
        return smartFind(companyId, query, "ACTIVE", limit);
    }

    public CompletableFuture<JsonNode> smartFind(UUID companyId, String query, String scope, Integer limit) {
        Objects.requireNonNull(companyId, "companyId must not be null");
        Map<String, String> params = new LinkedHashMap<>();
        if (query != null && !query.isBlank()) {
            params.put("q", query);
        }
        if (scope != null && !scope.isBlank()) {
            params.put("scope", scope);
        }
        if (limit != null) {
            params.put("limit", limit.toString());
        }
        return sendGetJson(
            buildPathWithQuery("/api/v1/companies/" + companyId + "/search/smartfind", params),
            true,
            new TypeReference<>() {
            }
        );
    }

    public CompletableFuture<JsonNode> getEditLogVersions(UUID companyId, String entityType, UUID entityId) {
        Objects.requireNonNull(companyId, "companyId must not be null");
        Objects.requireNonNull(entityType, "entityType must not be null");
        Objects.requireNonNull(entityId, "entityId must not be null");
        return sendGetJson(
            "/api/v1/companies/" + companyId + "/edit-log/" + entityType + "/" + entityId + "/versions",
            true,
            new TypeReference<>() {
            }
        );
    }

    public CompletableFuture<List<MasterDtos.EditLogVersionDto>> getEditLogVersionsTyped(
        UUID companyId,
        String entityType,
        UUID entityId
    ) {
        Objects.requireNonNull(companyId, "companyId must not be null");
        Objects.requireNonNull(entityType, "entityType must not be null");
        Objects.requireNonNull(entityId, "entityId must not be null");
        return sendGetJson(
            "/api/v1/companies/" + companyId + "/edit-log/" + entityType + "/" + entityId + "/versions",
            true,
            new TypeReference<>() {
            }
        );
    }

    public CompletableFuture<StatutoryDtos.EditLogExplorerResponseDto> exploreEditLog(
        UUID companyId,
        String entityType,
        String operation,
        UUID actorId,
        LocalDate fromDate,
        LocalDate toDate,
        String search,
        String cursor,
        Integer limit
    ) {
        Objects.requireNonNull(companyId, "companyId must not be null");
        Map<String, String> params = new LinkedHashMap<>();
        if (entityType != null && !entityType.isBlank() && !"ALL".equalsIgnoreCase(entityType)) {
            params.put("entityType", entityType.trim());
        }
        if (operation != null && !operation.isBlank() && !"ALL".equalsIgnoreCase(operation)) {
            params.put("operation", operation.trim());
        }
        if (actorId != null) {
            params.put("actorId", actorId.toString());
        }
        if (fromDate != null) {
            params.put("fromDate", fromDate.toString());
        }
        if (toDate != null) {
            params.put("toDate", toDate.toString());
        }
        if (search != null && !search.isBlank()) {
            params.put("search", search.trim());
        }
        if (cursor != null && !cursor.isBlank()) {
            params.put("cursor", cursor.trim());
        }
        if (limit != null && limit > 0) {
            params.put("limit", limit.toString());
        }
        return sendGetJson(
            buildPathWithQuery("/api/v1/companies/" + companyId + "/edit-log/explorer", params),
            true,
            new TypeReference<>() {
            }
        );
    }

    // =========================================================================
    // Domain 8: Statutory GST (Multi-GSTIN, GSTR-1/2B/3B/9, IMS, e-Inv) & TDS
    // =========================================================================

    public CompletableFuture<JsonNode> listStatutoryRulePacks(UUID companyId) {
        Objects.requireNonNull(companyId, "companyId must not be null");
        return sendGetJson("/api/v1/companies/" + companyId + "/statutory/rule-packs", true, new TypeReference<>() {
        });
    }

    public CompletableFuture<JsonNode> listGstRegistrations(UUID companyId) {
        return listGstRegistrations(companyId, false);
    }

    public CompletableFuture<JsonNode> listGstRegistrations(UUID companyId, boolean includeInactive) {
        Objects.requireNonNull(companyId, "companyId must not be null");
        Map<String, String> params = includeInactive ? Map.of("includeInactive", "true") : Map.of();
        return sendGetJson(
            buildPathWithQuery("/api/v1/companies/" + companyId + "/gst/registrations", params),
            true,
            new TypeReference<>() {
            }
        );
    }

    public CompletableFuture<List<MasterDtos.GstRegistrationDto>> listGstRegistrationsTyped(
        UUID companyId,
        boolean includeInactive
    ) {
        Objects.requireNonNull(companyId, "companyId must not be null");
        Map<String, String> params = includeInactive ? Map.of("includeInactive", "true") : Map.of();
        return sendGetJson(
            buildPathWithQuery("/api/v1/companies/" + companyId + "/gst/registrations", params),
            true,
            new TypeReference<>() {
            }
        );
    }

    public CompletableFuture<VersionedResponse<MasterDtos.GstRegistrationDto>> getGstRegistration(
        UUID companyId,
        UUID registrationId
    ) {
        Objects.requireNonNull(companyId, "companyId must not be null");
        Objects.requireNonNull(registrationId, "registrationId must not be null");
        return sendGetVersioned(
            "/api/v1/companies/" + companyId + "/gst/registrations/" + registrationId,
            MasterDtos.GstRegistrationDto.class
        );
    }

    public CompletableFuture<VersionedResponse<JsonNode>> createGstRegistration(
        UUID companyId,
        Map<String, Object> command,
        UUID intentionId
    ) {
        Objects.requireNonNull(companyId, "companyId must not be null");
        Objects.requireNonNull(command, "command must not be null");
        UUID resolved = intentionId == null ? UUID.randomUUID() : intentionId;
        String key = canonicalizer.deriveIdempotencyKey("gst.registration.create", resolved, command);
        return sendMutationJson(
            resolved, "gst.registration.create", "POST",
            "/api/v1/companies/" + companyId + "/gst/registrations",
            command, key, null, JsonNode.class
        );
    }

    public CompletableFuture<VersionedResponse<MasterDtos.GstRegistrationDto>> createGstRegistration(
        UUID companyId,
        MasterDtos.UpsertGstRegistrationCommand command,
        UUID intentionId
    ) {
        Objects.requireNonNull(companyId, "companyId must not be null");
        Objects.requireNonNull(command, "command must not be null");
        UUID resolved = intentionId == null ? UUID.randomUUID() : intentionId;
        String key = canonicalizer.deriveIdempotencyKey("gst.registration.create", resolved, command);
        return sendMutationJson(
            resolved, "gst.registration.create", "POST",
            "/api/v1/companies/" + companyId + "/gst/registrations",
            command, key, null, MasterDtos.GstRegistrationDto.class
        );
    }

    public CompletableFuture<VersionedResponse<MasterDtos.GstRegistrationDto>> updateGstRegistration(
        UUID companyId,
        UUID registrationId,
        MasterDtos.UpsertGstRegistrationCommand command,
        String ifMatchEtag,
        UUID intentionId
    ) {
        Objects.requireNonNull(companyId, "companyId must not be null");
        Objects.requireNonNull(registrationId, "registrationId must not be null");
        Objects.requireNonNull(command, "command must not be null");
        UUID resolved = intentionId == null ? UUID.randomUUID() : intentionId;
        String key = canonicalizer.deriveIdempotencyKey("gst.registration.update", resolved, command);
        return sendMutationJson(
            resolved, "gst.registration.update", "PUT",
            "/api/v1/companies/" + companyId + "/gst/registrations/" + registrationId,
            command, key, ifMatchEtag, MasterDtos.GstRegistrationDto.class
        );
    }

    public CompletableFuture<Void> deleteGstRegistration(UUID companyId, UUID registrationId) {
        Objects.requireNonNull(companyId, "companyId must not be null");
        Objects.requireNonNull(registrationId, "registrationId must not be null");
        return sendDelete("/api/v1/companies/" + companyId + "/gst/registrations/" + registrationId);
    }

    public CompletableFuture<VersionedResponse<JsonNode>> computeGstPreview(
        UUID companyId,
        Map<String, Object> command,
        UUID intentionId
    ) {
        Objects.requireNonNull(companyId, "companyId must not be null");
        Objects.requireNonNull(command, "command must not be null");
        UUID resolved = intentionId == null ? UUID.randomUUID() : intentionId;
        String key = canonicalizer.deriveIdempotencyKey("gst.computePreview", resolved, command);
        return sendMutationJson(
            resolved, "gst.computePreview", "POST",
            "/api/v1/companies/" + companyId + "/gst/compute-preview",
            command, key, null, JsonNode.class
        );
    }

    public CompletableFuture<VersionedResponse<GstComputePreviewDto>> computeGstPreview(
        UUID companyId,
        UpsertVoucherCommand command,
        UUID intentionId
    ) {
        Objects.requireNonNull(companyId, "companyId must not be null");
        Objects.requireNonNull(command, "command must not be null");
        UUID resolved = intentionId == null ? UUID.randomUUID() : intentionId;
        String key = canonicalizer.deriveIdempotencyKey("gst.computePreview", resolved, command);
        return sendMutationJson(
            resolved, "gst.computePreview", "POST",
            "/api/v1/companies/" + companyId + "/gst/compute-preview",
            command, key, null, GstComputePreviewDto.class
        );
    }

    public CompletableFuture<JsonNode> listGstUncertainTransactions(
        UUID companyId,
        LocalDate fromDate,
        LocalDate toDate
    ) {
        Objects.requireNonNull(companyId, "companyId must not be null");
        Map<String, String> params = new LinkedHashMap<>();
        if (fromDate != null) {
            params.put("fromDate", fromDate.toString());
        }
        if (toDate != null) {
            params.put("toDate", toDate.toString());
        }
        return sendGetJson(
            buildPathWithQuery("/api/v1/companies/" + companyId + "/gst/uncertain-transactions", params),
            true,
            new TypeReference<>() {
            }
        );
    }

    public CompletableFuture<List<StatutoryDtos.UncertainTransactionDto>> listGstUncertainTransactionsTyped(
        UUID companyId,
        LocalDate fromDate,
        LocalDate toDate,
        UUID gstRegistrationId
    ) {
        Objects.requireNonNull(companyId, "companyId must not be null");
        Map<String, String> params = new LinkedHashMap<>();
        if (fromDate != null) {
            params.put("fromDate", fromDate.toString());
        }
        if (toDate != null) {
            params.put("toDate", toDate.toString());
        }
        if (gstRegistrationId != null) {
            params.put("gstRegistrationId", gstRegistrationId.toString());
        }
        return sendGetJson(
            buildPathWithQuery("/api/v1/companies/" + companyId + "/gst/uncertain-transactions", params),
            true,
            new TypeReference<>() {
            }
        );
    }

    public CompletableFuture<VersionedResponse<StatutoryDtos.UncertainTransactionDto>> resolveGstUncertainTransaction(
        UUID companyId,
        UUID voucherId,
        StatutoryDtos.ResolveGstUncertainRequest command,
        UUID intentionId
    ) {
        Objects.requireNonNull(companyId, "companyId must not be null");
        Objects.requireNonNull(voucherId, "voucherId must not be null");
        Objects.requireNonNull(command, "command must not be null");
        UUID resolved = intentionId == null ? UUID.randomUUID() : intentionId;
        String key = canonicalizer.deriveIdempotencyKey("gst.uncertain.resolve", resolved, command);
        return sendMutationJson(
            resolved, "gst.uncertain.resolve", "POST",
            "/api/v1/companies/" + companyId + "/gst/uncertain-transactions/" + voucherId + "/resolve",
            command, key, null, StatutoryDtos.UncertainTransactionDto.class
        );
    }

    public CompletableFuture<VersionedResponse<JsonNode>> acceptGstConflict(
        UUID companyId,
        UUID voucherId,
        Map<String, Object> command,
        UUID intentionId
    ) {
        Objects.requireNonNull(companyId, "companyId must not be null");
        Objects.requireNonNull(voucherId, "voucherId must not be null");
        Map<String, Object> safeBody = command == null ? Map.of() : command;
        UUID resolved = intentionId == null ? UUID.randomUUID() : intentionId;
        String key = canonicalizer.deriveIdempotencyKey("gst.acceptConflict", resolved, safeBody);
        return sendMutationJson(
            resolved, "gst.acceptConflict", "POST",
            "/api/v1/companies/" + companyId + "/gst/uncertain-transactions/" + voucherId + "/accept-conflict",
            safeBody, key, null, JsonNode.class
        );
    }

    public CompletableFuture<VersionedResponse<StatutoryDtos.UncertainTransactionDto>> acceptGstConflictTyped(
        UUID companyId,
        UUID voucherId,
        String reason,
        UUID intentionId
    ) {
        Objects.requireNonNull(companyId, "companyId must not be null");
        Objects.requireNonNull(voucherId, "voucherId must not be null");
        StatutoryDtos.AcceptGstConflictRequest req = new StatutoryDtos.AcceptGstConflictRequest(reason);
        UUID resolved = intentionId == null ? UUID.randomUUID() : intentionId;
        String key = canonicalizer.deriveIdempotencyKey("gst.acceptConflict", resolved, req);
        return sendMutationJson(
            resolved, "gst.acceptConflict", "POST",
            "/api/v1/companies/" + companyId + "/gst/uncertain-transactions/" + voucherId + "/accept-conflict",
            req, key, null, StatutoryDtos.UncertainTransactionDto.class
        );
    }

    public CompletableFuture<JsonNode> getGstr1Report(
        UUID companyId,
        LocalDate fromDate,
        LocalDate toDate
    ) {
        Objects.requireNonNull(companyId, "companyId must not be null");
        Map<String, String> params = new LinkedHashMap<>();
        if (fromDate != null) {
            params.put("fromDate", fromDate.toString());
        }
        if (toDate != null) {
            params.put("toDate", toDate.toString());
        }
        return sendGetJson(
            buildPathWithQuery("/api/v1/companies/" + companyId + "/gst/gstr1", params),
            true,
            new TypeReference<>() {
            }
        );
    }

    public CompletableFuture<StatutoryDtos.Gstr1ReportDto> getGstr1ReportTyped(
        UUID companyId,
        LocalDate fromDate,
        LocalDate toDate,
        UUID gstRegistrationId
    ) {
        Objects.requireNonNull(companyId, "companyId must not be null");
        Map<String, String> params = new LinkedHashMap<>();
        if (fromDate != null) {
            params.put("fromDate", fromDate.toString());
        }
        if (toDate != null) {
            params.put("toDate", toDate.toString());
        }
        if (gstRegistrationId != null) {
            params.put("gstRegistrationId", gstRegistrationId.toString());
        }
        return sendGetJson(
            buildPathWithQuery("/api/v1/companies/" + companyId + "/gst/gstr1", params),
            true,
            new TypeReference<>() {
            }
        );
    }

    public CompletableFuture<byte[]> exportGstr1Bytes(
        UUID companyId,
        LocalDate fromDate,
        LocalDate toDate,
        UUID gstRegistrationId,
        UUID intentionId
    ) {
        Objects.requireNonNull(companyId, "companyId must not be null");
        Map<String, String> params = new LinkedHashMap<>();
        Map<String, Object> body = new LinkedHashMap<>();
        if (fromDate != null) {
            params.put("fromDate", fromDate.toString());
            body.put("fromDate", fromDate.toString());
        }
        if (toDate != null) {
            params.put("toDate", toDate.toString());
            body.put("toDate", toDate.toString());
        }
        if (gstRegistrationId != null) {
            params.put("gstRegistrationId", gstRegistrationId.toString());
            body.put("gstRegistrationId", gstRegistrationId.toString());
        }
        UUID resolved = intentionId == null ? UUID.randomUUID() : intentionId;
        String key = canonicalizer.deriveIdempotencyKey("gst.gstr1.export", resolved, body);
        return sendMutationBytes(
            "POST",
            buildPathWithQuery("/api/v1/companies/" + companyId + "/gst/gstr1/export", params),
            body,
            key,
            "application/json, application/problem+json"
        );
    }

    public CompletableFuture<VersionedResponse<StatutoryDtos.Gstr2bReconciliationResponseDto>> importGstr2b(
        UUID companyId,
        StatutoryDtos.Gstr2bImportRequest command,
        UUID intentionId
    ) {
        Objects.requireNonNull(companyId, "companyId must not be null");
        Objects.requireNonNull(command, "command must not be null");
        UUID resolved = intentionId == null ? UUID.randomUUID() : intentionId;
        String key = canonicalizer.deriveIdempotencyKey("gst.gstr2b.import", resolved, command);
        return sendMutationJson(
            resolved, "gst.gstr2b.import", "POST",
            "/api/v1/companies/" + companyId + "/gst/gstr2b/import",
            command, key, null, StatutoryDtos.Gstr2bReconciliationResponseDto.class
        );
    }

    public CompletableFuture<StatutoryDtos.Gstr2bReconciliationResponseDto> getGstr2bReconciliation(
        UUID companyId,
        UUID gstRegistrationId,
        String returnPeriod,
        String status,
        String tolerance
    ) {
        Objects.requireNonNull(companyId, "companyId must not be null");
        Map<String, String> params = new LinkedHashMap<>();
        if (gstRegistrationId != null) {
            params.put("gstRegistrationId", gstRegistrationId.toString());
        }
        if (returnPeriod != null && !returnPeriod.isBlank()) {
            params.put("returnPeriod", returnPeriod.trim());
        }
        if (status != null && !status.isBlank() && !"ALL".equalsIgnoreCase(status)) {
            params.put("status", status.trim());
        }
        if (tolerance != null && !tolerance.isBlank()) {
            params.put("tolerance", tolerance.trim());
        }
        return sendGetJson(
            buildPathWithQuery("/api/v1/companies/" + companyId + "/gst/gstr2b/reconciliation", params),
            true,
            new TypeReference<>() {
            }
        );
    }

    public CompletableFuture<VersionedResponse<StatutoryDtos.Gstr2bReconciliationRowDto>> matchGstr2bEntry(
        UUID companyId,
        UUID entryId,
        StatutoryDtos.Gstr2bMatchRequest command,
        UUID intentionId
    ) {
        Objects.requireNonNull(companyId, "companyId must not be null");
        Objects.requireNonNull(entryId, "entryId must not be null");
        Objects.requireNonNull(command, "command must not be null");
        UUID resolved = intentionId == null ? UUID.randomUUID() : intentionId;
        String key = canonicalizer.deriveIdempotencyKey("gst.gstr2b.match", resolved, command);
        return sendMutationJson(
            resolved, "gst.gstr2b.match", "POST",
            "/api/v1/companies/" + companyId + "/gst/gstr2b/" + entryId + "/match",
            command, key, null, StatutoryDtos.Gstr2bReconciliationRowDto.class
        );
    }

    public CompletableFuture<JsonNode> getGstr3bReport(
        UUID companyId,
        LocalDate fromDate,
        LocalDate toDate
    ) {
        Objects.requireNonNull(companyId, "companyId must not be null");
        Map<String, String> params = new LinkedHashMap<>();
        if (fromDate != null) {
            params.put("fromDate", fromDate.toString());
        }
        if (toDate != null) {
            params.put("toDate", toDate.toString());
        }
        return sendGetJson(
            buildPathWithQuery("/api/v1/companies/" + companyId + "/gst/gstr3b", params),
            true,
            new TypeReference<>() {
            }
        );
    }

    public CompletableFuture<StatutoryDtos.Gstr3bReportDto> getGstr3bReportTyped(
        UUID companyId,
        LocalDate fromDate,
        LocalDate toDate,
        String returnPeriod,
        UUID gstRegistrationId
    ) {
        Objects.requireNonNull(companyId, "companyId must not be null");
        Map<String, String> params = new LinkedHashMap<>();
        if (fromDate != null) {
            params.put("fromDate", fromDate.toString());
        }
        if (toDate != null) {
            params.put("toDate", toDate.toString());
        }
        if (returnPeriod != null && !returnPeriod.isBlank()) {
            params.put("returnPeriod", returnPeriod.trim());
        }
        if (gstRegistrationId != null) {
            params.put("gstRegistrationId", gstRegistrationId.toString());
        }
        return sendGetJson(
            buildPathWithQuery("/api/v1/companies/" + companyId + "/gst/gstr3b", params),
            true,
            new TypeReference<>() {
            }
        );
    }

    public CompletableFuture<byte[]> exportGstr3bBytes(
        UUID companyId,
        LocalDate fromDate,
        LocalDate toDate,
        String returnPeriod,
        UUID gstRegistrationId,
        UUID intentionId
    ) {
        Objects.requireNonNull(companyId, "companyId must not be null");
        Map<String, String> params = new LinkedHashMap<>();
        Map<String, Object> body = new LinkedHashMap<>();
        if (fromDate != null) {
            params.put("fromDate", fromDate.toString());
            body.put("fromDate", fromDate.toString());
        }
        if (toDate != null) {
            params.put("toDate", toDate.toString());
            body.put("toDate", toDate.toString());
        }
        if (returnPeriod != null && !returnPeriod.isBlank()) {
            params.put("returnPeriod", returnPeriod.trim());
            body.put("returnPeriod", returnPeriod.trim());
        }
        if (gstRegistrationId != null) {
            params.put("gstRegistrationId", gstRegistrationId.toString());
            body.put("gstRegistrationId", gstRegistrationId.toString());
        }
        UUID resolved = intentionId == null ? UUID.randomUUID() : intentionId;
        String key = canonicalizer.deriveIdempotencyKey("gst.gstr3b.export", resolved, body);
        return sendMutationBytes(
            "POST",
            buildPathWithQuery("/api/v1/companies/" + companyId + "/gst/gstr3b/export", params),
            body,
            key,
            "application/json, application/problem+json"
        );
    }

    public CompletableFuture<JsonNode> getGstr9Report(UUID companyId, String financialYear) {
        Objects.requireNonNull(companyId, "companyId must not be null");
        Map<String, String> params = new LinkedHashMap<>();
        if (financialYear != null && !financialYear.isBlank()) {
            params.put("fiscalYearId", financialYear);
        }
        return sendGetJson(
            buildPathWithQuery("/api/v1/companies/" + companyId + "/gst/gstr9", params),
            true,
            new TypeReference<>() {
            }
        );
    }

    public CompletableFuture<StatutoryDtos.Gstr9ReportDto> getGstr9ReportTyped(
        UUID companyId,
        UUID fiscalYearId,
        UUID gstRegistrationId,
        String sections
    ) {
        Objects.requireNonNull(companyId, "companyId must not be null");
        Map<String, String> params = new LinkedHashMap<>();
        if (fiscalYearId != null) {
            params.put("fiscalYearId", fiscalYearId.toString());
        }
        if (gstRegistrationId != null) {
            params.put("gstRegistrationId", gstRegistrationId.toString());
        }
        if (sections != null && !sections.isBlank()) {
            params.put("sections", sections.trim());
        }
        return sendGetJson(
            buildPathWithQuery("/api/v1/companies/" + companyId + "/gst/gstr9", params),
            true,
            new TypeReference<>() {
            }
        );
    }

    /**
     * Streams binary {@code .xlsx} or {@code .json} GSTR-9 export bytes directly without attempting
     * Jackson JSON deserialization on binary Excel content ({@code GAP-W6-SWG-007}, {@code GAP-W6-SWG-014}).
     */
    public CompletableFuture<byte[]> exportGstr9(
        UUID companyId,
        UUID fiscalYearId,
        UUID gstRegistrationId,
        String sections,
        String format,
        UUID intentionId
    ) {
        Objects.requireNonNull(companyId, "companyId must not be null");
        String resolvedFormat = format == null || format.isBlank() ? "XLSX" : format.trim().toUpperCase(java.util.Locale.ROOT);
        String resolvedSections = sections == null || sections.isBlank() ? "ALL_SECTIONS" : sections.trim();
        Map<String, String> params = new LinkedHashMap<>();
        Map<String, Object> body = new LinkedHashMap<>();
        if (fiscalYearId != null) {
            params.put("fiscalYearId", fiscalYearId.toString());
            body.put("fiscalYearId", fiscalYearId.toString());
        }
        if (gstRegistrationId != null) {
            params.put("gstRegistrationId", gstRegistrationId.toString());
            body.put("gstRegistrationId", gstRegistrationId.toString());
        }
        params.put("sections", resolvedSections);
        body.put("sections", resolvedSections);
        params.put("format", resolvedFormat);
        body.put("format", resolvedFormat);
        UUID resolved = intentionId == null ? UUID.randomUUID() : intentionId;
        String key = canonicalizer.deriveIdempotencyKey("gst.gstr9.export", resolved, body);
        String accept = "JSON".equals(resolvedFormat)
            ? "application/json, application/problem+json"
            : "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet, application/problem+json";
        return sendMutationBytes(
            "POST",
            buildPathWithQuery("/api/v1/companies/" + companyId + "/gst/gstr9/export", params),
            body,
            key,
            accept
        );
    }

    public CompletableFuture<JsonNode> listImsInvoices(UUID companyId) {
        Objects.requireNonNull(companyId, "companyId must not be null");
        return sendGetJson("/api/v1/companies/" + companyId + "/gst/ims/invoices", true, new TypeReference<>() {
        });
    }

    public CompletableFuture<List<StatutoryDtos.ImsInvoiceDto>> listImsInvoicesTyped(
        UUID companyId,
        String returnPeriod,
        UUID gstRegistrationId,
        String docType,
        String imsSection
    ) {
        Objects.requireNonNull(companyId, "companyId must not be null");
        Map<String, String> params = new LinkedHashMap<>();
        if (returnPeriod != null && !returnPeriod.isBlank()) {
            params.put("returnPeriod", returnPeriod.trim());
        }
        if (gstRegistrationId != null) {
            params.put("gstRegistrationId", gstRegistrationId.toString());
        }
        if (docType != null && !docType.isBlank() && !"ALL".equalsIgnoreCase(docType)) {
            params.put("docType", docType.trim());
        }
        if (imsSection != null && !imsSection.isBlank() && !"ALL".equalsIgnoreCase(imsSection)) {
            params.put("imsSection", imsSection.trim());
        }
        return sendGetJson(
            buildPathWithQuery("/api/v1/companies/" + companyId + "/gst/ims/invoices", params),
            true,
            new TypeReference<>() {
            }
        );
    }

    public CompletableFuture<List<StatutoryDtos.ImsBooksViewRowDto>> listImsBooksView(
        UUID companyId,
        UUID gstRegistrationId,
        String returnPeriod
    ) {
        Objects.requireNonNull(companyId, "companyId must not be null");
        Map<String, String> params = new LinkedHashMap<>();
        if (gstRegistrationId != null) {
            params.put("gstRegistrationId", gstRegistrationId.toString());
        }
        if (returnPeriod != null && !returnPeriod.isBlank()) {
            params.put("returnPeriod", returnPeriod.trim());
        }
        return sendGetJson(
            buildPathWithQuery("/api/v1/companies/" + companyId + "/gst/ims/books-view", params),
            true,
            new TypeReference<>() {
            }
        );
    }

    public CompletableFuture<VersionedResponse<List<StatutoryDtos.ImsInvoiceDto>>> importImsJsonTyped(
        UUID companyId,
        StatutoryDtos.ImsImportRequest command,
        UUID intentionId
    ) {
        Objects.requireNonNull(companyId, "companyId must not be null");
        Objects.requireNonNull(command, "command must not be null");
        UUID resolved = intentionId == null ? UUID.randomUUID() : intentionId;
        String key = canonicalizer.deriveIdempotencyKey("gst.ims.import", resolved, command);
        return sendMutationJsonTypeRef(
            resolved, "gst.ims.import", "POST",
            "/api/v1/companies/" + companyId + "/gst/ims/import-json",
            command, key, null,
            new TypeReference<>() {
            }
        );
    }

    public CompletableFuture<VersionedResponse<JsonNode>> importImsJson(
        UUID companyId,
        Map<String, Object> command,
        UUID intentionId
    ) {
        Objects.requireNonNull(companyId, "companyId must not be null");
        Objects.requireNonNull(command, "command must not be null");
        UUID resolved = intentionId == null ? UUID.randomUUID() : intentionId;
        String key = canonicalizer.deriveIdempotencyKey("gst.ims.import", resolved, command);
        return sendMutationJson(
            resolved, "gst.ims.import", "POST",
            "/api/v1/companies/" + companyId + "/gst/ims/import-json",
            command, key, null, JsonNode.class
        );
    }

    public CompletableFuture<VersionedResponse<StatutoryDtos.ImsInvoiceDto>> applyImsActionTyped(
        UUID companyId,
        StatutoryDtos.ImsActionRequest command,
        UUID intentionId
    ) {
        Objects.requireNonNull(companyId, "companyId must not be null");
        Objects.requireNonNull(command, "command must not be null");
        UUID resolved = intentionId == null ? UUID.randomUUID() : intentionId;
        String key = canonicalizer.deriveIdempotencyKey("gst.ims.action", resolved, command);
        return sendMutationJson(
            resolved, "gst.ims.action", "POST",
            "/api/v1/companies/" + companyId + "/gst/ims/actions",
            command, key, null, StatutoryDtos.ImsInvoiceDto.class
        );
    }

    public CompletableFuture<VersionedResponse<StatutoryDtos.ImsBatchActionResponse>> applyImsBatchAction(
        UUID companyId,
        StatutoryDtos.ImsBatchActionRequest command,
        UUID intentionId
    ) {
        Objects.requireNonNull(companyId, "companyId must not be null");
        Objects.requireNonNull(command, "command must not be null");
        UUID resolved = intentionId == null ? UUID.randomUUID() : intentionId;
        String key = canonicalizer.deriveIdempotencyKey("gst.ims.batchAction", resolved, command);
        return sendMutationJson(
            resolved, "gst.ims.batchAction", "POST",
            "/api/v1/companies/" + companyId + "/gst/ims/actions/batch",
            command, key, null, StatutoryDtos.ImsBatchActionResponse.class
        );
    }

    public CompletableFuture<byte[]> exportImsOfflineJsonBytes(
        UUID companyId,
        String returnPeriod,
        UUID gstRegistrationId,
        UUID intentionId
    ) {
        Objects.requireNonNull(companyId, "companyId must not be null");
        Map<String, String> params = new LinkedHashMap<>();
        Map<String, Object> body = new LinkedHashMap<>();
        if (returnPeriod != null && !returnPeriod.isBlank()) {
            params.put("returnPeriod", returnPeriod.trim());
            body.put("returnPeriod", returnPeriod.trim());
        }
        if (gstRegistrationId != null) {
            params.put("gstRegistrationId", gstRegistrationId.toString());
            body.put("gstRegistrationId", gstRegistrationId.toString());
        }
        UUID resolved = intentionId == null ? UUID.randomUUID() : intentionId;
        String key = canonicalizer.deriveIdempotencyKey("gst.ims.exportJson", resolved, body);
        return sendMutationBytes(
            "POST",
            buildPathWithQuery("/api/v1/companies/" + companyId + "/gst/ims/export-json", params),
            body,
            key,
            "application/json, application/problem+json"
        );
    }

    public CompletableFuture<VersionedResponse<StatutoryDtos.GstinLookupResponse>> lookupGstin(
        UUID companyId,
        StatutoryDtos.GstinLookupRequest command,
        UUID intentionId
    ) {
        Objects.requireNonNull(companyId, "companyId must not be null");
        Objects.requireNonNull(command, "command must not be null");
        UUID resolved = intentionId == null ? UUID.randomUUID() : intentionId;
        String key = canonicalizer.deriveIdempotencyKey("gst.gstinLookup", resolved, command);
        return sendMutationJson(
            resolved, "gst.gstinLookup", "POST",
            "/api/v1/companies/" + companyId + "/gst/gstin-lookup",
            command, key, null, StatutoryDtos.GstinLookupResponse.class
        );
    }

    // --- e-Invoice & e-Way Bill Registers & Lifecycle Operations (GAP-W6-SWG-008) ---

    public CompletableFuture<List<StatutoryDtos.EinvoiceRegisterRowDto>> listEinvoiceRegister(
        UUID companyId,
        LocalDate fromDate,
        LocalDate toDate,
        String status,
        UUID gstRegistrationId
    ) {
        Objects.requireNonNull(companyId, "companyId must not be null");
        Map<String, String> params = new LinkedHashMap<>();
        if (fromDate != null) {
            params.put("fromDate", fromDate.toString());
        }
        if (toDate != null) {
            params.put("toDate", toDate.toString());
        }
        if (status != null && !status.isBlank() && !"ALL".equalsIgnoreCase(status)) {
            params.put("status", status.trim());
        }
        if (gstRegistrationId != null) {
            params.put("gstRegistrationId", gstRegistrationId.toString());
        }
        return sendGetJson(
            buildPathWithQuery("/api/v1/companies/" + companyId + "/gst/einvoice", params),
            true,
            new TypeReference<>() {
            }
        );
    }

    public CompletableFuture<VersionedResponse<StatutoryDtos.EinvoiceGenerateResponse>> generateEinvoice(
        UUID companyId,
        UUID voucherId,
        boolean enforce30DayWindow,
        UUID intentionId
    ) {
        Objects.requireNonNull(companyId, "companyId must not be null");
        Objects.requireNonNull(voucherId, "voucherId must not be null");
        Map<String, Object> body = Map.of("enforce30DayWindow", enforce30DayWindow);
        UUID resolved = intentionId == null ? UUID.randomUUID() : intentionId;
        String key = canonicalizer.deriveIdempotencyKey("gst.einvoice.generate", resolved, voucherId.toString());
        return sendMutationJson(
            resolved, "gst.einvoice.generate", "POST",
            "/api/v1/companies/" + companyId + "/gst/einvoice/" + voucherId
                + "/generate?enforce30DayWindow=" + enforce30DayWindow,
            body, key, null, StatutoryDtos.EinvoiceGenerateResponse.class
        );
    }

    public CompletableFuture<VersionedResponse<StatutoryDtos.EinvoiceGenerateResponse>> cancelEinvoice(
        UUID companyId,
        UUID voucherId,
        StatutoryDtos.EinvoiceCancelRequest command,
        UUID intentionId
    ) {
        Objects.requireNonNull(companyId, "companyId must not be null");
        Objects.requireNonNull(voucherId, "voucherId must not be null");
        Objects.requireNonNull(command, "command must not be null");
        UUID resolved = intentionId == null ? UUID.randomUUID() : intentionId;
        String key = canonicalizer.deriveIdempotencyKey("gst.einvoice.cancel", resolved, command);
        return sendMutationJson(
            resolved, "gst.einvoice.cancel", "POST",
            "/api/v1/companies/" + companyId + "/gst/einvoice/" + voucherId + "/cancel",
            command, key, null, StatutoryDtos.EinvoiceGenerateResponse.class
        );
    }

    public CompletableFuture<byte[]> exportEinvoiceOfflineJsonBytes(
        UUID companyId,
        List<UUID> voucherIds,
        UUID intentionId
    ) {
        Objects.requireNonNull(companyId, "companyId must not be null");
        StatutoryDtos.OfflineBulkExportRequest req = new StatutoryDtos.OfflineBulkExportRequest(
            voucherIds == null ? List.of() : List.copyOf(voucherIds)
        );
        UUID resolved = intentionId == null ? UUID.randomUUID() : intentionId;
        String key = canonicalizer.deriveIdempotencyKey("gst.einvoice.exportOffline", resolved, req);
        return sendMutationBytes(
            "POST",
            "/api/v1/companies/" + companyId + "/gst/einvoice/export-offline-json",
            req,
            key,
            "application/json, application/problem+json"
        );
    }

    public CompletableFuture<VersionedResponse<List<StatutoryDtos.EinvoiceGenerateResponse>>> importEinvoiceOffline(
        UUID companyId,
        StatutoryDtos.EinvoiceOfflineImportRequest command,
        UUID intentionId
    ) {
        Objects.requireNonNull(companyId, "companyId must not be null");
        Objects.requireNonNull(command, "command must not be null");
        UUID resolved = intentionId == null ? UUID.randomUUID() : intentionId;
        String key = canonicalizer.deriveIdempotencyKey("gst.einvoice.importOffline", resolved, command);
        return sendMutationJsonTypeRef(
            resolved, "gst.einvoice.importOffline", "POST",
            "/api/v1/companies/" + companyId + "/gst/einvoice/import-offline",
            command, key, null,
            new TypeReference<>() {
            }
        );
    }

    public CompletableFuture<List<StatutoryDtos.EwayBillRegisterRowDto>> listEwayBillRegister(
        UUID companyId,
        LocalDate fromDate,
        LocalDate toDate,
        String status,
        UUID gstRegistrationId
    ) {
        Objects.requireNonNull(companyId, "companyId must not be null");
        Map<String, String> params = new LinkedHashMap<>();
        if (fromDate != null) {
            params.put("fromDate", fromDate.toString());
        }
        if (toDate != null) {
            params.put("toDate", toDate.toString());
        }
        if (status != null && !status.isBlank() && !"ALL".equalsIgnoreCase(status)) {
            params.put("status", status.trim());
        }
        if (gstRegistrationId != null) {
            params.put("gstRegistrationId", gstRegistrationId.toString());
        }
        return sendGetJson(
            buildPathWithQuery("/api/v1/companies/" + companyId + "/gst/eway-bill", params),
            true,
            new TypeReference<>() {
            }
        );
    }

    public CompletableFuture<VersionedResponse<StatutoryDtos.EwayBillGenerateResponse>> generateEwayBill(
        UUID companyId,
        UUID voucherId,
        StatutoryDtos.EwayBillGenerateRequest command,
        UUID intentionId
    ) {
        Objects.requireNonNull(companyId, "companyId must not be null");
        Objects.requireNonNull(voucherId, "voucherId must not be null");
        Object body = command == null ? Map.of() : command;
        UUID resolved = intentionId == null ? UUID.randomUUID() : intentionId;
        String key = canonicalizer.deriveIdempotencyKey("gst.ewb.generate", resolved, body);
        return sendMutationJson(
            resolved, "gst.ewb.generate", "POST",
            "/api/v1/companies/" + companyId + "/gst/eway-bill/" + voucherId + "/generate",
            body, key, null, StatutoryDtos.EwayBillGenerateResponse.class
        );
    }

    public CompletableFuture<VersionedResponse<StatutoryDtos.EwayBillGenerateResponse>> cancelEwayBill(
        UUID companyId,
        UUID voucherId,
        StatutoryDtos.EwayBillCancelRequest command,
        UUID intentionId
    ) {
        Objects.requireNonNull(companyId, "companyId must not be null");
        Objects.requireNonNull(voucherId, "voucherId must not be null");
        Objects.requireNonNull(command, "command must not be null");
        UUID resolved = intentionId == null ? UUID.randomUUID() : intentionId;
        String key = canonicalizer.deriveIdempotencyKey("gst.ewb.cancel", resolved, command);
        return sendMutationJson(
            resolved, "gst.ewb.cancel", "POST",
            "/api/v1/companies/" + companyId + "/gst/eway-bill/" + voucherId + "/cancel",
            command, key, null, StatutoryDtos.EwayBillGenerateResponse.class
        );
    }

    public CompletableFuture<VersionedResponse<StatutoryDtos.EwayBillGenerateResponse>> updateEwayBillPartB(
        UUID companyId,
        UUID voucherId,
        StatutoryDtos.EwayBillPartBUpdateRequest command,
        UUID intentionId
    ) {
        Objects.requireNonNull(companyId, "companyId must not be null");
        Objects.requireNonNull(voucherId, "voucherId must not be null");
        Objects.requireNonNull(command, "command must not be null");
        UUID resolved = intentionId == null ? UUID.randomUUID() : intentionId;
        String key = canonicalizer.deriveIdempotencyKey("gst.ewb.partB", resolved, command);
        return sendMutationJson(
            resolved, "gst.ewb.partB", "PUT",
            "/api/v1/companies/" + companyId + "/gst/eway-bill/" + voucherId + "/part-b",
            command, key, null, StatutoryDtos.EwayBillGenerateResponse.class
        );
    }

    public CompletableFuture<VersionedResponse<StatutoryDtos.EwayBillGenerateResponse>> extendEwayBill(
        UUID companyId,
        UUID voucherId,
        StatutoryDtos.EwayBillExtendRequest command,
        UUID intentionId
    ) {
        Objects.requireNonNull(companyId, "companyId must not be null");
        Objects.requireNonNull(voucherId, "voucherId must not be null");
        Objects.requireNonNull(command, "command must not be null");
        UUID resolved = intentionId == null ? UUID.randomUUID() : intentionId;
        String key = canonicalizer.deriveIdempotencyKey("gst.ewb.extend", resolved, command);
        return sendMutationJson(
            resolved, "gst.ewb.extend", "POST",
            "/api/v1/companies/" + companyId + "/gst/eway-bill/" + voucherId + "/extend",
            command, key, null, StatutoryDtos.EwayBillGenerateResponse.class
        );
    }

    public CompletableFuture<byte[]> exportEwayBillOfflineJsonBytes(
        UUID companyId,
        List<UUID> voucherIds,
        UUID intentionId
    ) {
        Objects.requireNonNull(companyId, "companyId must not be null");
        StatutoryDtos.OfflineBulkExportRequest req = new StatutoryDtos.OfflineBulkExportRequest(
            voucherIds == null ? List.of() : List.copyOf(voucherIds)
        );
        UUID resolved = intentionId == null ? UUID.randomUUID() : intentionId;
        String key = canonicalizer.deriveIdempotencyKey("gst.ewb.exportOffline", resolved, req);
        return sendMutationBytes(
            "POST",
            "/api/v1/companies/" + companyId + "/gst/eway-bill/export-offline-json",
            req,
            key,
            "application/json, application/problem+json"
        );
    }

    public CompletableFuture<VersionedResponse<List<StatutoryDtos.EwayBillGenerateResponse>>> importEwayBillOffline(
        UUID companyId,
        StatutoryDtos.EwayBillOfflineImportRequest command,
        UUID intentionId
    ) {
        Objects.requireNonNull(companyId, "companyId must not be null");
        Objects.requireNonNull(command, "command must not be null");
        UUID resolved = intentionId == null ? UUID.randomUUID() : intentionId;
        String key = canonicalizer.deriveIdempotencyKey("gst.ewb.importOffline", resolved, command);
        return sendMutationJsonTypeRef(
            resolved, "gst.ewb.importOffline", "POST",
            "/api/v1/companies/" + companyId + "/gst/eway-bill/import-offline",
            command, key, null,
            new TypeReference<>() {
            }
        );
    }

    public CompletableFuture<JsonNode> listTdsNatures(UUID companyId) {
        return listTdsNatures(companyId, false);
    }

    public CompletableFuture<JsonNode> listTdsNatures(UUID companyId, boolean includeInactive) {
        Objects.requireNonNull(companyId, "companyId must not be null");
        Map<String, String> params = includeInactive ? Map.of("includeInactive", "true") : Map.of();
        return sendGetJson(
            buildPathWithQuery("/api/v1/companies/" + companyId + "/tds/natures", params),
            true,
            new TypeReference<>() {
            }
        );
    }

    public CompletableFuture<List<MasterDtos.TdsNatureDto>> listTdsNaturesTyped(
        UUID companyId,
        boolean includeInactive
    ) {
        Objects.requireNonNull(companyId, "companyId must not be null");
        Map<String, String> params = includeInactive ? Map.of("includeInactive", "true") : Map.of();
        return sendGetJson(
            buildPathWithQuery("/api/v1/companies/" + companyId + "/tds/natures", params),
            true,
            new TypeReference<>() {
            }
        );
    }

    public CompletableFuture<VersionedResponse<MasterDtos.TdsNatureDto>> getTdsNature(
        UUID companyId,
        UUID natureId
    ) {
        Objects.requireNonNull(companyId, "companyId must not be null");
        Objects.requireNonNull(natureId, "natureId must not be null");
        return sendGetVersioned(
            "/api/v1/companies/" + companyId + "/tds/natures/" + natureId,
            MasterDtos.TdsNatureDto.class
        );
    }

    public CompletableFuture<VersionedResponse<MasterDtos.TdsNatureDto>> createTdsNature(
        UUID companyId,
        MasterDtos.UpsertTdsNatureCommand command,
        UUID intentionId
    ) {
        Objects.requireNonNull(companyId, "companyId must not be null");
        Objects.requireNonNull(command, "command must not be null");
        UUID resolved = intentionId == null ? UUID.randomUUID() : intentionId;
        String key = canonicalizer.deriveIdempotencyKey("tds.nature.create", resolved, command);
        return sendMutationJson(
            resolved, "tds.nature.create", "POST",
            "/api/v1/companies/" + companyId + "/tds/natures",
            command, key, null, MasterDtos.TdsNatureDto.class
        );
    }

    public CompletableFuture<VersionedResponse<MasterDtos.TdsNatureDto>> updateTdsNature(
        UUID companyId,
        UUID natureId,
        MasterDtos.UpsertTdsNatureCommand command,
        String ifMatchEtag,
        UUID intentionId
    ) {
        Objects.requireNonNull(companyId, "companyId must not be null");
        Objects.requireNonNull(natureId, "natureId must not be null");
        Objects.requireNonNull(command, "command must not be null");
        UUID resolved = intentionId == null ? UUID.randomUUID() : intentionId;
        String key = canonicalizer.deriveIdempotencyKey("tds.nature.update", resolved, command);
        return sendMutationJson(
            resolved, "tds.nature.update", "PUT",
            "/api/v1/companies/" + companyId + "/tds/natures/" + natureId,
            command, key, ifMatchEtag, MasterDtos.TdsNatureDto.class
        );
    }

    public CompletableFuture<Void> deleteTdsNature(UUID companyId, UUID natureId) {
        Objects.requireNonNull(companyId, "companyId must not be null");
        Objects.requireNonNull(natureId, "natureId must not be null");
        return sendDelete("/api/v1/companies/" + companyId + "/tds/natures/" + natureId);
    }

    public CompletableFuture<VersionedResponse<JsonNode>> recordTdsChallan(
        UUID companyId,
        Map<String, Object> command,
        UUID intentionId
    ) {
        Objects.requireNonNull(companyId, "companyId must not be null");
        Objects.requireNonNull(command, "command must not be null");
        UUID resolved = intentionId == null ? UUID.randomUUID() : intentionId;
        String key = canonicalizer.deriveIdempotencyKey("tds.challan.create", resolved, command);
        return sendMutationJson(
            resolved, "tds.challan.create", "POST",
            "/api/v1/companies/" + companyId + "/tds/challans",
            command, key, null, JsonNode.class
        );
    }

    public CompletableFuture<VersionedResponse<StatutoryDtos.TdsChallanDto>> recordTdsChallanTyped(
        UUID companyId,
        StatutoryDtos.CreateTdsChallanRequest command,
        UUID intentionId
    ) {
        Objects.requireNonNull(companyId, "companyId must not be null");
        Objects.requireNonNull(command, "command must not be null");
        UUID resolved = intentionId == null ? UUID.randomUUID() : intentionId;
        String key = canonicalizer.deriveIdempotencyKey("tds.challan.create", resolved, command);
        return sendMutationJson(
            resolved, "tds.challan.create", "POST",
            "/api/v1/companies/" + companyId + "/tds/challans",
            command, key, null, StatutoryDtos.TdsChallanDto.class
        );
    }

    public CompletableFuture<List<StatutoryDtos.TdsDeductionRowDto>> listTdsDeductions(
        UUID companyId,
        UUID fiscalYearId,
        String quarter,
        String sectionCode,
        String status,
        Boolean isTcs
    ) {
        Objects.requireNonNull(companyId, "companyId must not be null");
        Map<String, String> params = new LinkedHashMap<>();
        if (fiscalYearId != null) {
            params.put("fiscalYearId", fiscalYearId.toString());
        }
        if (quarter != null && !quarter.isBlank()) {
            params.put("quarter", quarter.trim());
        }
        if (sectionCode != null && !sectionCode.isBlank() && !"ALL".equalsIgnoreCase(sectionCode)) {
            params.put("sectionCode", sectionCode.trim());
        }
        if (status != null && !status.isBlank() && !"ALL".equalsIgnoreCase(status)) {
            params.put("status", status.trim());
        }
        if (isTcs != null) {
            params.put("isTcs", isTcs.toString());
        }
        return sendGetJson(
            buildPathWithQuery("/api/v1/companies/" + companyId + "/tds/deductions", params),
            true,
            new TypeReference<>() {
            }
        );
    }

    public CompletableFuture<List<StatutoryDtos.TdsChallanDto>> listTdsChallans(
        UUID companyId,
        UUID fiscalYearId,
        String quarter,
        String sectionCode
    ) {
        Objects.requireNonNull(companyId, "companyId must not be null");
        Map<String, String> params = new LinkedHashMap<>();
        if (fiscalYearId != null) {
            params.put("fiscalYearId", fiscalYearId.toString());
        }
        if (quarter != null && !quarter.isBlank()) {
            params.put("quarter", quarter.trim());
        }
        if (sectionCode != null && !sectionCode.isBlank() && !"ALL".equalsIgnoreCase(sectionCode)) {
            params.put("sectionCode", sectionCode.trim());
        }
        return sendGetJson(
            buildPathWithQuery("/api/v1/companies/" + companyId + "/tds/challans", params),
            true,
            new TypeReference<>() {
            }
        );
    }

    public CompletableFuture<VersionedResponse<StatutoryDtos.TdsChallanDto>> mapTdsChallanDeductions(
        UUID companyId,
        UUID challanId,
        StatutoryDtos.MapChallanDeductionsRequest command,
        UUID intentionId
    ) {
        Objects.requireNonNull(companyId, "companyId must not be null");
        Objects.requireNonNull(challanId, "challanId must not be null");
        Objects.requireNonNull(command, "command must not be null");
        UUID resolved = intentionId == null ? UUID.randomUUID() : intentionId;
        String key = canonicalizer.deriveIdempotencyKey("tds.challan.map", resolved, command);
        return sendMutationJson(
            resolved, "tds.challan.map", "POST",
            "/api/v1/companies/" + companyId + "/tds/challans/" + challanId + "/map",
            command, key, null, StatutoryDtos.TdsChallanDto.class
        );
    }

    public CompletableFuture<JsonNode> getForm26QReport(
        UUID companyId,
        String financialYear,
        String quarter
    ) {
        Objects.requireNonNull(companyId, "companyId must not be null");
        Map<String, String> params = new LinkedHashMap<>();
        if (financialYear != null && !financialYear.isBlank()) {
            params.put("fiscalYearId", financialYear);
        }
        if (quarter != null && !quarter.isBlank()) {
            params.put("quarter", quarter);
        }
        return sendGetJson(
            buildPathWithQuery("/api/v1/companies/" + companyId + "/tds/form-26q", params),
            true,
            new TypeReference<>() {
            }
        );
    }

    public CompletableFuture<StatutoryDtos.TdsForm26qReportDto> getForm26qTyped(
        UUID companyId,
        UUID fiscalYearId,
        String quarter
    ) {
        Objects.requireNonNull(companyId, "companyId must not be null");
        Map<String, String> params = new LinkedHashMap<>();
        if (fiscalYearId != null) {
            params.put("fiscalYearId", fiscalYearId.toString());
        }
        if (quarter != null && !quarter.isBlank()) {
            params.put("quarter", quarter.trim());
        }
        return sendGetJson(
            buildPathWithQuery("/api/v1/companies/" + companyId + "/tds/form-26q", params),
            true,
            new TypeReference<>() {
            }
        );
    }

    public CompletableFuture<StatutoryDtos.TdsForm26qReportDto> getForm27eqTyped(
        UUID companyId,
        UUID fiscalYearId,
        String quarter
    ) {
        Objects.requireNonNull(companyId, "companyId must not be null");
        Map<String, String> params = new LinkedHashMap<>();
        if (fiscalYearId != null) {
            params.put("fiscalYearId", fiscalYearId.toString());
        }
        if (quarter != null && !quarter.isBlank()) {
            params.put("quarter", quarter.trim());
        }
        return sendGetJson(
            buildPathWithQuery("/api/v1/companies/" + companyId + "/tds/form-27eq", params),
            true,
            new TypeReference<>() {
            }
        );
    }

    public CompletableFuture<VersionedResponse<StatutoryDtos.TdsFvuValidationResponseDto>> validateTdsFvu(
        UUID companyId,
        UUID fiscalYearId,
        String quarter,
        String formType,
        UUID intentionId
    ) {
        Objects.requireNonNull(companyId, "companyId must not be null");
        String resolvedQuarter = quarter == null || quarter.isBlank() ? "Q1" : quarter.trim();
        String resolvedForm = formType == null || formType.isBlank() ? "26Q" : formType.trim().toUpperCase(java.util.Locale.ROOT);
        Map<String, String> params = new LinkedHashMap<>();
        Map<String, Object> body = new LinkedHashMap<>();
        params.put("quarter", resolvedQuarter);
        body.put("quarter", resolvedQuarter);
        params.put("formType", resolvedForm);
        body.put("formType", resolvedForm);
        if (fiscalYearId != null) {
            params.put("fiscalYearId", fiscalYearId.toString());
            body.put("fiscalYearId", fiscalYearId.toString());
        }
        UUID resolved = intentionId == null ? UUID.randomUUID() : intentionId;
        String key = canonicalizer.deriveIdempotencyKey("tds.fvu.validate", resolved, body);
        return sendMutationJson(
            resolved, "tds.fvu.validate", "POST",
            buildPathWithQuery("/api/v1/companies/" + companyId + "/tds/validate-fvu", params),
            body, key, null, StatutoryDtos.TdsFvuValidationResponseDto.class
        );
    }

    /**
     * Streams raw Protean FVU 1.2 ({@code text/plain}) bytes directly without attempting Jackson JSON
     * deserialization ({@code GAP-W6-SWG-009}, {@code GAP-W6-SWG-014}).
     */
    public CompletableFuture<byte[]> exportTdsFvu(
        UUID companyId,
        UUID fiscalYearId,
        String quarter,
        String formType,
        String fileFormat,
        UUID intentionId
    ) {
        Objects.requireNonNull(companyId, "companyId must not be null");
        String resolvedQuarter = quarter == null || quarter.isBlank() ? "Q1" : quarter.trim();
        String resolvedForm = formType == null || formType.isBlank() ? "26Q" : formType.trim().toUpperCase(java.util.Locale.ROOT);
        String resolvedFormat = fileFormat == null || fileFormat.isBlank() ? "FVU" : fileFormat.trim().toUpperCase(java.util.Locale.ROOT);
        Map<String, String> params = new LinkedHashMap<>();
        Map<String, Object> body = new LinkedHashMap<>();
        params.put("quarter", resolvedQuarter);
        body.put("quarter", resolvedQuarter);
        params.put("formType", resolvedForm);
        body.put("formType", resolvedForm);
        params.put("fileFormat", resolvedFormat);
        body.put("fileFormat", resolvedFormat);
        if (fiscalYearId != null) {
            params.put("fiscalYearId", fiscalYearId.toString());
            body.put("fiscalYearId", fiscalYearId.toString());
        }
        UUID resolved = intentionId == null ? UUID.randomUUID() : intentionId;
        String key = canonicalizer.deriveIdempotencyKey("tds.fvu.export", resolved, body);
        return sendMutationBytes(
            "POST",
            buildPathWithQuery("/api/v1/companies/" + companyId + "/tds/export-fvu", params),
            body,
            key,
            "text/plain, application/problem+json"
        );
    }

    // =========================================================================
    // Domain 9: Banking, BRS, Payroll & OCR Staging
    // =========================================================================

    public CompletableFuture<JsonNode> listChequeBooks(UUID companyId) {
        Objects.requireNonNull(companyId, "companyId must not be null");
        return sendGetJson("/api/v1/companies/" + companyId + "/banking/cheque-books", true, new TypeReference<>() {
        });
    }

    public CompletableFuture<VersionedResponse<JsonNode>> createChequeBook(
        UUID companyId,
        Map<String, Object> command,
        UUID intentionId
    ) {
        Objects.requireNonNull(companyId, "companyId must not be null");
        Objects.requireNonNull(command, "command must not be null");
        UUID resolved = intentionId == null ? UUID.randomUUID() : intentionId;
        String key = canonicalizer.deriveIdempotencyKey("banking.chequeBook.create", resolved, command);
        return sendMutationJson(
            resolved, "banking.chequeBook.create", "POST",
            "/api/v1/companies/" + companyId + "/banking/cheque-books",
            command, key, null, JsonNode.class
        );
    }

    public CompletableFuture<JsonNode> listChequeLeaves(UUID companyId, UUID bookId) {
        Objects.requireNonNull(companyId, "companyId must not be null");
        Objects.requireNonNull(bookId, "bookId must not be null");
        return sendGetJson(
            "/api/v1/companies/" + companyId + "/banking/cheque-books/" + bookId + "/leaves",
            true,
            new TypeReference<>() {
            }
        );
    }

    public CompletableFuture<VersionedResponse<JsonNode>> importBankStatement(
        UUID companyId,
        Map<String, Object> command,
        UUID intentionId
    ) {
        Objects.requireNonNull(companyId, "companyId must not be null");
        Objects.requireNonNull(command, "command must not be null");
        UUID resolved = intentionId == null ? UUID.randomUUID() : intentionId;
        String key = canonicalizer.deriveIdempotencyKey("banking.statement.import", resolved, command);
        return sendMutationJson(
            resolved, "banking.statement.import", "POST",
            "/api/v1/companies/" + companyId + "/banking/statements/import",
            command, key, null, JsonNode.class
        );
    }

    public CompletableFuture<JsonNode> getBrsReport(
        UUID companyId,
        UUID bankLedgerId,
        LocalDate fromDate,
        LocalDate toDate
    ) {
        Objects.requireNonNull(companyId, "companyId must not be null");
        Map<String, String> params = new LinkedHashMap<>();
        if (bankLedgerId != null) {
            params.put("bankLedgerId", bankLedgerId.toString());
        }
        if (fromDate != null) {
            params.put("fromDate", fromDate.toString());
        }
        if (toDate != null) {
            params.put("toDate", toDate.toString());
        }
        return sendGetJson(
            buildPathWithQuery("/api/v1/companies/" + companyId + "/banking/brs", params),
            true,
            new TypeReference<>() {
            }
        );
    }

    public CompletableFuture<VersionedResponse<JsonNode>> autoMatchBrs(
        UUID companyId,
        Map<String, Object> command,
        UUID intentionId
    ) {
        Objects.requireNonNull(companyId, "companyId must not be null");
        Map<String, Object> safeBody = command == null ? Map.of() : command;
        UUID resolved = intentionId == null ? UUID.randomUUID() : intentionId;
        String key = canonicalizer.deriveIdempotencyKey("banking.brs.autoMatch", resolved, safeBody);
        return sendMutationJson(
            resolved, "banking.brs.autoMatch", "POST",
            "/api/v1/companies/" + companyId + "/banking/brs/auto-match",
            safeBody, key, null, JsonNode.class
        );
    }

    public CompletableFuture<VersionedResponse<JsonNode>> reconcileBrsLine(
        UUID companyId,
        Map<String, Object> command,
        UUID intentionId
    ) {
        Objects.requireNonNull(companyId, "companyId must not be null");
        Objects.requireNonNull(command, "command must not be null");
        UUID resolved = intentionId == null ? UUID.randomUUID() : intentionId;
        String key = canonicalizer.deriveIdempotencyKey("banking.brs.reconcile", resolved, command);
        return sendMutationJson(
            resolved, "banking.brs.reconcile", "PUT",
            "/api/v1/companies/" + companyId + "/banking/brs/reconcile",
            command, key, null, JsonNode.class
        );
    }

    public CompletableFuture<JsonNode> listPayrollHeads(UUID companyId) {
        Objects.requireNonNull(companyId, "companyId must not be null");
        return sendGetJson("/api/v1/companies/" + companyId + "/banking/payroll/heads", true, new TypeReference<>() {
        });
    }

    public CompletableFuture<JsonNode> listEmployees(UUID companyId) {
        Objects.requireNonNull(companyId, "companyId must not be null");
        return sendGetJson(
            "/api/v1/companies/" + companyId + "/banking/payroll/employees",
            true,
            new TypeReference<>() {
            }
        );
    }

    public CompletableFuture<JsonNode> listOcrStagingDocuments(UUID companyId) {
        Objects.requireNonNull(companyId, "companyId must not be null");
        return sendGetJson(
            "/api/v1/companies/" + companyId + "/banking/ocr-staging/documents",
            true,
            new TypeReference<>() {
            }
        );
    }

    // -------------------------------------------------------------------------
    // Wave 7 Typed Banking, Auto-BRS, Cheques, Deposit Slips, PDC, OCR & Connected Banking
    // -------------------------------------------------------------------------

    public CompletableFuture<List<BankingDtos.BankLedgerBrsOverviewDto>> listAllBanksBrsSummary(
        UUID companyId,
        LocalDate asOfDate
    ) {
        Objects.requireNonNull(companyId, "companyId must not be null");
        Map<String, String> params = new LinkedHashMap<>();
        if (asOfDate != null) {
            params.put("asOfDate", asOfDate.toString());
        }
        return sendGetJson(
            buildPathWithQuery("/api/v1/companies/" + companyId + "/banking/brs/summary", params),
            true,
            new TypeReference<>() {
            }
        );
    }

    public CompletableFuture<BankingDtos.BrsSummaryDto> getBrsSummaryTyped(
        UUID companyId,
        UUID bankLedgerId,
        LocalDate asOfDate,
        LocalDate fromDate,
        LocalDate toDate,
        Boolean includeReconciled,
        Boolean showRemarks,
        Boolean showFavouringName
    ) {
        Objects.requireNonNull(companyId, "companyId must not be null");
        Objects.requireNonNull(bankLedgerId, "bankLedgerId must not be null");
        Map<String, String> params = new LinkedHashMap<>();
        params.put("bankLedgerId", bankLedgerId.toString());
        if (asOfDate != null) {
            params.put("asOfDate", asOfDate.toString());
        }
        if (fromDate != null) {
            params.put("fromDate", fromDate.toString());
        }
        if (toDate != null) {
            params.put("toDate", toDate.toString());
        }
        if (includeReconciled != null) {
            params.put("includeReconciled", includeReconciled.toString());
        }
        if (showRemarks != null) {
            params.put("showRemarks", showRemarks.toString());
        }
        if (showFavouringName != null) {
            params.put("showFavouringName", showFavouringName.toString());
        }
        return sendGetJson(
            buildPathWithQuery("/api/v1/companies/" + companyId + "/banking/brs", params),
            true,
            new TypeReference<>() {
            }
        );
    }

    public CompletableFuture<VersionedResponse<BankingDtos.BankStatementImportResponse>> importBankStatementTyped(
        UUID companyId,
        BankingDtos.ImportBankStatementRequest request,
        UUID intentionId
    ) {
        Objects.requireNonNull(companyId, "companyId must not be null");
        Objects.requireNonNull(request, "request must not be null");
        UUID resolved = intentionId == null ? UUID.randomUUID() : intentionId;
        String key = canonicalizer.deriveIdempotencyKey("banking.statement.import", resolved, request);
        return sendMutationJson(
            resolved, "banking.statement.import", "POST",
            "/api/v1/companies/" + companyId + "/banking/statements/import",
            request, key, null, BankingDtos.BankStatementImportResponse.class
        );
    }

    public CompletableFuture<VersionedResponse<BankingDtos.AutoMatchBrsResponse>> autoMatchBrsTyped(
        UUID companyId,
        BankingDtos.AutoMatchBrsRequest request,
        UUID intentionId
    ) {
        Objects.requireNonNull(companyId, "companyId must not be null");
        Objects.requireNonNull(request, "request must not be null");
        UUID resolved = intentionId == null ? UUID.randomUUID() : intentionId;
        String key = canonicalizer.deriveIdempotencyKey("banking.brs.autoMatch", resolved, request);
        return sendMutationJson(
            resolved, "banking.brs.autoMatch", "POST",
            "/api/v1/companies/" + companyId + "/banking/brs/auto-match",
            request, key, null, BankingDtos.AutoMatchBrsResponse.class
        );
    }

    public CompletableFuture<VersionedResponse<BankingDtos.BrsSummaryDto>> manualReconcileBrsTyped(
        UUID companyId,
        BankingDtos.ManualReconcileBrsRequest request,
        UUID intentionId
    ) {
        Objects.requireNonNull(companyId, "companyId must not be null");
        Objects.requireNonNull(request, "request must not be null");
        UUID resolved = intentionId == null ? UUID.randomUUID() : intentionId;
        String key = canonicalizer.deriveIdempotencyKey("banking.brs.reconcile", resolved, request);
        return sendMutationJson(
            resolved, "banking.brs.reconcile", "PUT",
            "/api/v1/companies/" + companyId + "/banking/brs/reconcile",
            request, key, null, BankingDtos.BrsSummaryDto.class
        );
    }

    public CompletableFuture<BankingDtos.BrsPotentialMatchesSummaryDto> getBrsPotentialMatches(
        UUID companyId,
        UUID bankLedgerId,
        LocalDate asOfDate
    ) {
        Objects.requireNonNull(companyId, "companyId must not be null");
        Objects.requireNonNull(bankLedgerId, "bankLedgerId must not be null");
        Map<String, String> params = new LinkedHashMap<>();
        params.put("bankLedgerId", bankLedgerId.toString());
        if (asOfDate != null) {
            params.put("asOfDate", asOfDate.toString());
        }
        return sendGetJson(
            buildPathWithQuery("/api/v1/companies/" + companyId + "/banking/brs/potential-matches", params),
            true,
            new TypeReference<>() {
            }
        );
    }

    public CompletableFuture<VersionedResponse<BankingDtos.BrsSummaryDto>> acceptBrsMatch(
        UUID companyId,
        UUID matchId,
        UUID intentionId
    ) {
        Objects.requireNonNull(companyId, "companyId must not be null");
        Objects.requireNonNull(matchId, "matchId must not be null");
        UUID resolved = intentionId == null ? UUID.randomUUID() : intentionId;
        Map<String, Object> body = Map.of();
        String key = canonicalizer.deriveIdempotencyKey("banking.brs.acceptMatch", resolved, body);
        return sendMutationJson(
            resolved, "banking.brs.acceptMatch", "POST",
            "/api/v1/companies/" + companyId + "/banking/brs/matches/" + matchId + "/accept",
            body, key, null, BankingDtos.BrsSummaryDto.class
        );
    }

    public CompletableFuture<VersionedResponse<BankingDtos.BrsSummaryDto>> rejectBrsMatch(
        UUID companyId,
        UUID matchId,
        String reason,
        UUID intentionId
    ) {
        Objects.requireNonNull(companyId, "companyId must not be null");
        Objects.requireNonNull(matchId, "matchId must not be null");
        UUID resolved = intentionId == null ? UUID.randomUUID() : intentionId;
        BankingDtos.RejectBrsMatchRequest body = new BankingDtos.RejectBrsMatchRequest(reason);
        String key = canonicalizer.deriveIdempotencyKey("banking.brs.rejectMatch", resolved, body);
        return sendMutationJson(
            resolved, "banking.brs.rejectMatch", "POST",
            "/api/v1/companies/" + companyId + "/banking/brs/matches/" + matchId + "/reject",
            body, key, null, BankingDtos.BrsSummaryDto.class
        );
    }

    public CompletableFuture<VersionedResponse<BankingDtos.BrsSummaryDto>> unmatchBrsMatch(
        UUID companyId,
        UUID matchId,
        UUID intentionId
    ) {
        Objects.requireNonNull(companyId, "companyId must not be null");
        Objects.requireNonNull(matchId, "matchId must not be null");
        UUID resolved = intentionId == null ? UUID.randomUUID() : intentionId;
        String key = canonicalizer.deriveIdempotencyKey("banking.brs.unmatch", resolved, Map.of("matchId", matchId.toString()));
        return sendDeleteJson(
            "/api/v1/companies/" + companyId + "/banking/brs/matches/" + matchId,
            key,
            BankingDtos.BrsSummaryDto.class
        );
    }

    public CompletableFuture<VersionedResponse<BankingDtos.CreateVoucherFromBankLinesResponse>> createVoucherFromBankLines(
        UUID companyId,
        BankingDtos.CreateVoucherFromBankLinesRequest request,
        UUID intentionId
    ) {
        Objects.requireNonNull(companyId, "companyId must not be null");
        Objects.requireNonNull(request, "request must not be null");
        UUID resolved = intentionId == null ? UUID.randomUUID() : intentionId;
        String key = canonicalizer.deriveIdempotencyKey("banking.brs.createVoucher", resolved, request);
        return sendMutationJson(
            resolved, "banking.brs.createVoucher", "POST",
            "/api/v1/companies/" + companyId + "/banking/brs/create-voucher",
            request, key, null, BankingDtos.CreateVoucherFromBankLinesResponse.class
        );
    }

    public CompletableFuture<List<BankingDtos.ChequeBookDto>> listChequeBooksTyped(UUID companyId) {
        Objects.requireNonNull(companyId, "companyId must not be null");
        return sendGetJson(
            "/api/v1/companies/" + companyId + "/banking/cheque-books",
            true,
            new TypeReference<>() {
            }
        );
    }

    public CompletableFuture<VersionedResponse<BankingDtos.ChequeBookDto>> createChequeBookTyped(
        UUID companyId,
        BankingDtos.CreateChequeBookRequest request,
        UUID intentionId
    ) {
        Objects.requireNonNull(companyId, "companyId must not be null");
        Objects.requireNonNull(request, "request must not be null");
        UUID resolved = intentionId == null ? UUID.randomUUID() : intentionId;
        String key = canonicalizer.deriveIdempotencyKey("banking.chequeBook.create", resolved, request);
        return sendMutationJson(
            resolved, "banking.chequeBook.create", "POST",
            "/api/v1/companies/" + companyId + "/banking/cheque-books",
            request, key, null, BankingDtos.ChequeBookDto.class
        );
    }

    public CompletableFuture<BankingDtos.ChequeRegisterResponseDto> getChequeRegister(
        UUID companyId,
        UUID bankLedgerId,
        UUID chequeBookId,
        String statusBucket,
        String search,
        String fromNumber,
        String toNumber,
        String minAmount,
        String maxAmount,
        LocalDate fromDate,
        LocalDate toDate
    ) {
        Objects.requireNonNull(companyId, "companyId must not be null");
        Map<String, String> params = new LinkedHashMap<>();
        if (bankLedgerId != null) {
            params.put("bankLedgerId", bankLedgerId.toString());
        }
        if (chequeBookId != null) {
            params.put("chequeBookId", chequeBookId.toString());
        }
        if (statusBucket != null && !statusBucket.isBlank() && !"ALL".equalsIgnoreCase(statusBucket)) {
            params.put("statusBucket", statusBucket.trim());
        }
        if (search != null && !search.isBlank()) {
            params.put("search", search.trim());
        }
        if (fromNumber != null && !fromNumber.isBlank()) {
            params.put("fromNumber", fromNumber.trim());
        }
        if (toNumber != null && !toNumber.isBlank()) {
            params.put("toNumber", toNumber.trim());
        }
        if (minAmount != null && !minAmount.isBlank()) {
            params.put("minAmount", minAmount.trim());
        }
        if (maxAmount != null && !maxAmount.isBlank()) {
            params.put("maxAmount", maxAmount.trim());
        }
        if (fromDate != null) {
            params.put("fromDate", fromDate.toString());
        }
        if (toDate != null) {
            params.put("toDate", toDate.toString());
        }
        return sendGetJson(
            buildPathWithQuery("/api/v1/companies/" + companyId + "/banking/cheques/register", params),
            true,
            new TypeReference<>() {
            }
        );
    }

    public CompletableFuture<VersionedResponse<BankingDtos.ChequeLeafDto>> updateChequeLeafStatus(
        UUID companyId,
        UUID leafId,
        BankingDtos.UpdateChequeLeafStatusRequest request,
        UUID intentionId
    ) {
        Objects.requireNonNull(companyId, "companyId must not be null");
        Objects.requireNonNull(leafId, "leafId must not be null");
        Objects.requireNonNull(request, "request must not be null");
        UUID resolved = intentionId == null ? UUID.randomUUID() : intentionId;
        String key = canonicalizer.deriveIdempotencyKey("banking.cheque.updateStatus", resolved, request);
        return sendMutationJson(
            resolved, "banking.cheque.updateStatus", "PUT",
            "/api/v1/companies/" + companyId + "/banking/cheques/leaves/" + leafId + "/status",
            request, key, null, BankingDtos.ChequeLeafDto.class
        );
    }

    public CompletableFuture<List<BankingDtos.ChequePrintConfigDto>> listChequePrintPresets(UUID companyId) {
        Objects.requireNonNull(companyId, "companyId must not be null");
        return sendGetJson(
            "/api/v1/companies/" + companyId + "/banking/cheques/print-config/presets",
            true,
            new TypeReference<>() {
            }
        );
    }

    public CompletableFuture<BankingDtos.ChequePrintConfigDto> getChequePrintConfig(
        UUID companyId,
        UUID bankLedgerId
    ) {
        Objects.requireNonNull(companyId, "companyId must not be null");
        Objects.requireNonNull(bankLedgerId, "bankLedgerId must not be null");
        return sendGetJson(
            "/api/v1/companies/" + companyId + "/banking/cheques/print-config/" + bankLedgerId,
            true,
            new TypeReference<>() {
            }
        );
    }

    public CompletableFuture<VersionedResponse<BankingDtos.ChequePrintConfigDto>> upsertChequePrintConfig(
        UUID companyId,
        UUID bankLedgerId,
        BankingDtos.UpsertChequePrintConfigRequest request,
        UUID intentionId
    ) {
        Objects.requireNonNull(companyId, "companyId must not be null");
        Objects.requireNonNull(bankLedgerId, "bankLedgerId must not be null");
        Objects.requireNonNull(request, "request must not be null");
        UUID resolved = intentionId == null ? UUID.randomUUID() : intentionId;
        String key = canonicalizer.deriveIdempotencyKey("banking.cheque.printConfig", resolved, request);
        return sendMutationJson(
            resolved, "banking.cheque.printConfig", "PUT",
            "/api/v1/companies/" + companyId + "/banking/cheques/print-config/" + bankLedgerId,
            request, key, null, BankingDtos.ChequePrintConfigDto.class
        );
    }

    public CompletableFuture<List<BankingDtos.ChequePendingPrintDto>> listPendingPrintCheques(
        UUID companyId,
        UUID bankLedgerId,
        String printStatus,
        LocalDate fromDate,
        LocalDate toDate
    ) {
        Objects.requireNonNull(companyId, "companyId must not be null");
        Map<String, String> params = new LinkedHashMap<>();
        if (bankLedgerId != null) {
            params.put("bankLedgerId", bankLedgerId.toString());
        }
        if (printStatus != null && !printStatus.isBlank()) {
            params.put("printStatus", printStatus.trim());
        }
        if (fromDate != null) {
            params.put("fromDate", fromDate.toString());
        }
        if (toDate != null) {
            params.put("toDate", toDate.toString());
        }
        return sendGetJson(
            buildPathWithQuery("/api/v1/companies/" + companyId + "/banking/cheques/pending-print", params),
            true,
            new TypeReference<>() {
            }
        );
    }

    public CompletableFuture<byte[]> streamChequePrintPdf(
        UUID companyId,
        BankingDtos.ChequePrintPdfRequest request,
        UUID intentionId
    ) {
        Objects.requireNonNull(companyId, "companyId must not be null");
        UUID resolved = intentionId == null ? UUID.randomUUID() : intentionId;
        Object payload = request == null ? Map.of() : request;
        String key = canonicalizer.deriveIdempotencyKey("banking.cheque.printPdf", resolved, payload);
        return streamPdfPost("/api/v1/companies/" + companyId + "/banking/cheques/print-pdf", payload, key);
    }

    public CompletableFuture<BankingDtos.DepositSlipListResponseDto> listDepositSlips(
        UUID companyId,
        String type,
        UUID bankLedgerId,
        LocalDate fromDate,
        LocalDate toDate
    ) {
        Objects.requireNonNull(companyId, "companyId must not be null");
        Map<String, String> params = new LinkedHashMap<>();
        if (type != null && !type.isBlank()) {
            params.put("type", type.trim());
        }
        if (bankLedgerId != null) {
            params.put("bankLedgerId", bankLedgerId.toString());
        }
        if (fromDate != null) {
            params.put("fromDate", fromDate.toString());
        }
        if (toDate != null) {
            params.put("toDate", toDate.toString());
        }
        return sendGetJson(
            buildPathWithQuery("/api/v1/companies/" + companyId + "/banking/deposit-slips", params),
            true,
            new TypeReference<>() {
            }
        );
    }

    public CompletableFuture<BankingDtos.CashDepositSlipDto> getCashDepositSlip(UUID companyId, UUID journalId) {
        Objects.requireNonNull(companyId, "companyId must not be null");
        Objects.requireNonNull(journalId, "journalId must not be null");
        return sendGetJson(
            "/api/v1/companies/" + companyId + "/banking/deposit-slips/cash/" + journalId + "/denominations",
            true,
            new TypeReference<>() {
            }
        );
    }

    public CompletableFuture<VersionedResponse<BankingDtos.CashDepositSlipDto>> upsertCashDepositSlip(
        UUID companyId,
        UUID journalId,
        BankingDtos.UpsertCashDepositSlipRequest request,
        UUID intentionId
    ) {
        Objects.requireNonNull(companyId, "companyId must not be null");
        Objects.requireNonNull(journalId, "journalId must not be null");
        Objects.requireNonNull(request, "request must not be null");
        UUID resolved = intentionId == null ? UUID.randomUUID() : intentionId;
        String key = canonicalizer.deriveIdempotencyKey("banking.depositSlip.saveDenom", resolved, request);
        return sendMutationJson(
            resolved, "banking.depositSlip.saveDenom", "PUT",
            "/api/v1/companies/" + companyId + "/banking/deposit-slips/cash/" + journalId + "/denominations",
            request, key, null, BankingDtos.CashDepositSlipDto.class
        );
    }

    public CompletableFuture<BankingDtos.PostDatedSummaryDto> getPostDatedSummary(
        UUID companyId,
        UUID ledgerId,
        LocalDate fromDate,
        LocalDate toDate,
        LocalDate asOfDate,
        String status
    ) {
        Objects.requireNonNull(companyId, "companyId must not be null");
        Map<String, String> params = new LinkedHashMap<>();
        if (ledgerId != null) {
            params.put("ledgerId", ledgerId.toString());
        }
        if (fromDate != null) {
            params.put("fromDate", fromDate.toString());
        }
        if (toDate != null) {
            params.put("toDate", toDate.toString());
        }
        if (asOfDate != null) {
            params.put("asOfDate", asOfDate.toString());
        }
        if (status != null && !status.isBlank() && !"ALL".equalsIgnoreCase(status)) {
            params.put("status", status.trim());
        }
        return sendGetJson(
            buildPathWithQuery("/api/v1/companies/" + companyId + "/banking/post-dated-summary", params),
            true,
            new TypeReference<>() {
            }
        );
    }

    public CompletableFuture<VersionedResponse<BankingDtos.RegularizePdcResponse>> regularizePostDatedVoucher(
        UUID companyId,
        UUID voucherId,
        BankingDtos.RegularizePdcRequest request,
        UUID intentionId
    ) {
        Objects.requireNonNull(companyId, "companyId must not be null");
        Objects.requireNonNull(voucherId, "voucherId must not be null");
        UUID resolved = intentionId == null ? UUID.randomUUID() : intentionId;
        BankingDtos.RegularizePdcRequest body = request == null
            ? new BankingDtos.RegularizePdcRequest(null, null) : request;
        String key = canonicalizer.deriveIdempotencyKey("banking.pdc.regularize", resolved, body);
        return sendMutationJson(
            resolved, "banking.pdc.regularize", "POST",
            "/api/v1/companies/" + companyId + "/banking/post-dated/" + voucherId + "/regularize",
            body, key, null, BankingDtos.RegularizePdcResponse.class
        );
    }

    public CompletableFuture<List<BankingDtos.OcrStagedDocumentDto>> listOcrDocumentsTyped(UUID companyId) {
        Objects.requireNonNull(companyId, "companyId must not be null");
        return sendGetJson(
            "/api/v1/companies/" + companyId + "/banking/ocr-staging/documents",
            true,
            new TypeReference<>() {
            }
        );
    }

    public CompletableFuture<VersionedResponse<BankingDtos.OcrStagedDocumentDto>> stageOcrDocument(
        UUID companyId,
        BankingDtos.CreateOcrStagedDocRequest request,
        UUID intentionId
    ) {
        Objects.requireNonNull(companyId, "companyId must not be null");
        Objects.requireNonNull(request, "request must not be null");
        UUID resolved = intentionId == null ? UUID.randomUUID() : intentionId;
        String key = canonicalizer.deriveIdempotencyKey("banking.ocr.stage", resolved, request);
        return sendMutationJson(
            resolved, "banking.ocr.stage", "POST",
            "/api/v1/companies/" + companyId + "/banking/ocr-staging/documents",
            request, key, null, BankingDtos.OcrStagedDocumentDto.class
        );
    }

    public CompletableFuture<VersionedResponse<BankingDtos.OcrStagedDocumentDto>> updateOcrDocument(
        UUID companyId,
        UUID docId,
        BankingDtos.UpdateOcrStagedDocRequest request,
        UUID intentionId
    ) {
        Objects.requireNonNull(companyId, "companyId must not be null");
        Objects.requireNonNull(docId, "docId must not be null");
        Objects.requireNonNull(request, "request must not be null");
        UUID resolved = intentionId == null ? UUID.randomUUID() : intentionId;
        String key = canonicalizer.deriveIdempotencyKey("banking.ocr.update", resolved, request);
        return sendMutationJson(
            resolved, "banking.ocr.update", "PUT",
            "/api/v1/companies/" + companyId + "/banking/ocr-staging/documents/" + docId,
            request, key, null, BankingDtos.OcrStagedDocumentDto.class
        );
    }

    public CompletableFuture<VersionedResponse<BankingDtos.OcrStagedDocumentDto>> rejectOcrDocument(
        UUID companyId,
        UUID docId,
        BankingDtos.RejectOcrDocumentRequest request,
        UUID intentionId
    ) {
        Objects.requireNonNull(companyId, "companyId must not be null");
        Objects.requireNonNull(docId, "docId must not be null");
        Objects.requireNonNull(request, "request must not be null");
        UUID resolved = intentionId == null ? UUID.randomUUID() : intentionId;
        String key = canonicalizer.deriveIdempotencyKey("banking.ocr.reject", resolved, request);
        return sendMutationJson(
            resolved, "banking.ocr.reject", "POST",
            "/api/v1/companies/" + companyId + "/banking/ocr-staging/documents/" + docId + "/reject",
            request, key, null, BankingDtos.OcrStagedDocumentDto.class
        );
    }

    public CompletableFuture<VersionedResponse<BankingDtos.ApproveConvertOcrResponse>> approveConvertOcrDocument(
        UUID companyId,
        UUID docId,
        BankingDtos.ApproveConvertOcrRequest request,
        UUID intentionId
    ) {
        Objects.requireNonNull(companyId, "companyId must not be null");
        Objects.requireNonNull(docId, "docId must not be null");
        Objects.requireNonNull(request, "request must not be null");
        UUID resolved = intentionId == null ? UUID.randomUUID() : intentionId;
        String key = canonicalizer.deriveIdempotencyKey("banking.ocr.convert", resolved, request);
        return sendMutationJson(
            resolved, "banking.ocr.convert", "POST",
            "/api/v1/companies/" + companyId + "/banking/ocr-staging/documents/" + docId + "/approve-convert",
            request, key, null, BankingDtos.ApproveConvertOcrResponse.class
        );
    }

    public CompletableFuture<VersionedResponse<BankingDtos.ConnectedBankStatementPullResponse>> pullConnectedBankStatement(
        UUID companyId,
        UUID profileId,
        BankingDtos.ConnectedBankStatementPullRequest request,
        UUID intentionId
    ) {
        Objects.requireNonNull(companyId, "companyId must not be null");
        Objects.requireNonNull(profileId, "profileId must not be null");
        UUID resolved = intentionId == null ? UUID.randomUUID() : intentionId;
        Object body = request == null ? Map.of() : request;
        String key = canonicalizer.deriveIdempotencyKey("banking.connected.pullStmt", resolved, body);
        return sendMutationJson(
            resolved, "banking.connected.pullStmt", "POST",
            "/api/v1/companies/" + companyId + "/banking/connected/" + profileId + "/pull-statement",
            body, key, null, BankingDtos.ConnectedBankStatementPullResponse.class
        );
    }

    public CompletableFuture<VersionedResponse<BankingDtos.ConnectedBankStagingDto>> stageConnectedBankPayout(
        UUID companyId,
        UUID profileId,
        BankingDtos.StageConnectedBankPayoutRequest request,
        UUID intentionId
    ) {
        Objects.requireNonNull(companyId, "companyId must not be null");
        Objects.requireNonNull(profileId, "profileId must not be null");
        Objects.requireNonNull(request, "request must not be null");
        UUID resolved = intentionId == null ? UUID.randomUUID() : intentionId;
        String key = canonicalizer.deriveIdempotencyKey("banking.connected.stagePayout", resolved, request);
        return sendMutationJson(
            resolved, "banking.connected.stagePayout", "POST",
            "/api/v1/companies/" + companyId + "/banking/connected/" + profileId + "/stage-payout",
            request, key, null, BankingDtos.ConnectedBankStagingDto.class
        );
    }

    public CompletableFuture<List<BankingDtos.ConnectedBankStagingDto>> listConnectedBankStaging(
        UUID companyId,
        UUID profileId
    ) {
        Objects.requireNonNull(companyId, "companyId must not be null");
        Objects.requireNonNull(profileId, "profileId must not be null");
        return sendGetJson(
            "/api/v1/companies/" + companyId + "/banking/connected/" + profileId + "/staging",
            true,
            new TypeReference<>() {
            }
        );
    }

    // =========================================================================
    // Domain 10: Import, Exchange, Legacy .1800 Migration & Extensions
    // =========================================================================

    public CompletableFuture<JsonNode> listMigrationImports(UUID companyId) {
        Objects.requireNonNull(companyId, "companyId must not be null");
        return sendGetJson("/api/v1/companies/" + companyId + "/imports", true, new TypeReference<>() {
        });
    }

    public CompletableFuture<VersionedResponse<JsonNode>> stageLegacy1800Import(
        UUID companyId,
        Map<String, Object> command,
        UUID intentionId
    ) {
        Objects.requireNonNull(companyId, "companyId must not be null");
        Objects.requireNonNull(command, "command must not be null");
        UUID resolved = intentionId == null ? UUID.randomUUID() : intentionId;
        String key = canonicalizer.deriveIdempotencyKey("migration.1800.stage", resolved, command);
        return sendMutationJson(
            resolved, "migration.1800.stage", "POST",
            "/api/v1/companies/" + companyId + "/imports/legacy-1800/stage",
            command, key, null, JsonNode.class
        );
    }

    public CompletableFuture<JsonNode> getMigrationProof(UUID companyId, UUID jobId) {
        Objects.requireNonNull(companyId, "companyId must not be null");
        Objects.requireNonNull(jobId, "jobId must not be null");
        return sendGetJson(
            "/api/v1/companies/" + companyId + "/imports/" + jobId + "/proof",
            true,
            new TypeReference<>() {
            }
        );
    }

    public CompletableFuture<VersionedResponse<JsonNode>> commitMigrationImport(
        UUID companyId,
        UUID jobId,
        UUID intentionId
    ) {
        Objects.requireNonNull(companyId, "companyId must not be null");
        Objects.requireNonNull(jobId, "jobId must not be null");
        Map<String, Object> body = Map.of();
        UUID resolved = intentionId == null ? UUID.randomUUID() : intentionId;
        String key = canonicalizer.deriveIdempotencyKey("migration.1800.commit", resolved, jobId.toString());
        return sendMutationJson(
            resolved, "migration.1800.commit", "POST",
            "/api/v1/companies/" + companyId + "/imports/" + jobId + "/commit",
            body, key, null, JsonNode.class
        );
    }

    public CompletableFuture<JsonNode> listExchangeTemplates(UUID companyId) {
        Objects.requireNonNull(companyId, "companyId must not be null");
        return sendGetJson("/api/v1/companies/" + companyId + "/exchange/templates", true, new TypeReference<>() {
        });
    }

    public CompletableFuture<VersionedResponse<JsonNode>> exportCanonicalXml(
        UUID companyId,
        Map<String, Object> command,
        UUID intentionId
    ) {
        Objects.requireNonNull(companyId, "companyId must not be null");
        Map<String, Object> safeBody = command == null ? Map.of() : command;
        UUID resolved = intentionId == null ? UUID.randomUUID() : intentionId;
        String key = canonicalizer.deriveIdempotencyKey("exchange.xml.export", resolved, safeBody);
        return sendMutationJson(
            resolved, "exchange.xml.export", "POST",
            "/api/v1/companies/" + companyId + "/exports/xml",
            safeBody, key, null, JsonNode.class
        );
    }

    public CompletableFuture<VersionedResponse<JsonNode>> importCanonicalXml(
        UUID companyId,
        Map<String, Object> command,
        UUID intentionId
    ) {
        Objects.requireNonNull(companyId, "companyId must not be null");
        Objects.requireNonNull(command, "command must not be null");
        UUID resolved = intentionId == null ? UUID.randomUUID() : intentionId;
        String key = canonicalizer.deriveIdempotencyKey("exchange.xml.import", resolved, command);
        return sendMutationJson(
            resolved, "exchange.xml.import", "POST",
            "/api/v1/companies/" + companyId + "/imports/xml",
            command, key, null, JsonNode.class
        );
    }

    public CompletableFuture<VersionedResponse<JsonNode>> exportJsonEx(
        UUID companyId,
        Map<String, Object> command,
        UUID intentionId
    ) {
        Objects.requireNonNull(companyId, "companyId must not be null");
        Map<String, Object> safeBody = command == null ? Map.of() : command;
        UUID resolved = intentionId == null ? UUID.randomUUID() : intentionId;
        String key = canonicalizer.deriveIdempotencyKey("exchange.jsonex.export", resolved, safeBody);
        return sendMutationJson(
            resolved, "exchange.jsonex.export", "POST",
            "/api/v1/companies/" + companyId + "/exports/jsonex",
            safeBody, key, null, JsonNode.class
        );
    }

    public CompletableFuture<VersionedResponse<JsonNode>> importJsonEx(
        UUID companyId,
        Map<String, Object> command,
        UUID intentionId
    ) {
        Objects.requireNonNull(companyId, "companyId must not be null");
        Objects.requireNonNull(command, "command must not be null");
        UUID resolved = intentionId == null ? UUID.randomUUID() : intentionId;
        String key = canonicalizer.deriveIdempotencyKey("exchange.jsonex.import", resolved, command);
        return sendMutationJson(
            resolved, "exchange.jsonex.import", "POST",
            "/api/v1/companies/" + companyId + "/imports/jsonex",
            command, key, null, JsonNode.class
        );
    }

    public CompletableFuture<JsonNode> listSpreadsheetTemplates(UUID companyId) {
        Objects.requireNonNull(companyId, "companyId must not be null");
        return sendGetJson(
            "/api/v1/companies/" + companyId + "/spreadsheet-imports/templates",
            true,
            new TypeReference<>() {
            }
        );
    }

    public CompletableFuture<JsonNode> listSpreadsheetBatches(UUID companyId) {
        Objects.requireNonNull(companyId, "companyId must not be null");
        return sendGetJson(
            "/api/v1/companies/" + companyId + "/spreadsheet-imports/batches",
            true,
            new TypeReference<>() {
            }
        );
    }

    public CompletableFuture<VersionedResponse<JsonNode>> stageSpreadsheetBatch(
        UUID companyId,
        Map<String, Object> command,
        UUID intentionId
    ) {
        Objects.requireNonNull(companyId, "companyId must not be null");
        Objects.requireNonNull(command, "command must not be null");
        UUID resolved = intentionId == null ? UUID.randomUUID() : intentionId;
        String key = canonicalizer.deriveIdempotencyKey("spreadsheet.batch.prepare", resolved, command);
        return sendMutationJson(
            resolved, "spreadsheet.batch.prepare", "POST",
            "/api/v1/companies/" + companyId + "/spreadsheet-imports/prepare",
            command, key, null, JsonNode.class
        );
    }

    public CompletableFuture<VersionedResponse<JsonNode>> executeSpreadsheetBatch(
        UUID companyId,
        UUID batchId,
        Map<String, Object> command,
        UUID intentionId
    ) {
        Objects.requireNonNull(companyId, "companyId must not be null");
        Objects.requireNonNull(batchId, "batchId must not be null");
        Map<String, Object> safeBody = command == null ? Map.of() : command;
        UUID resolved = intentionId == null ? UUID.randomUUID() : intentionId;
        String key = canonicalizer.deriveIdempotencyKey("spreadsheet.batch.execute", resolved, safeBody);
        return sendMutationJson(
            resolved, "spreadsheet.batch.execute", "POST",
            "/api/v1/companies/" + companyId + "/spreadsheet-imports/batches/" + batchId + "/execute",
            safeBody, key, null, JsonNode.class
        );
    }

    public CompletableFuture<JsonNode> listExtensionPackages(UUID companyId) {
        Objects.requireNonNull(companyId, "companyId must not be null");
        return sendGetJson("/api/v1/companies/" + companyId + "/extensions/packages", true, new TypeReference<>() {
        });
    }

    public CompletableFuture<JsonNode> listExtensionBindings(UUID companyId) {
        Objects.requireNonNull(companyId, "companyId must not be null");
        return sendGetJson("/api/v1/companies/" + companyId + "/extensions/bindings", true, new TypeReference<>() {
        });
    }

    public CompletableFuture<JsonNode> listCustomFields(UUID companyId) {
        Objects.requireNonNull(companyId, "companyId must not be null");
        return sendGetJson(
            "/api/v1/companies/" + companyId + "/extensions/custom-fields",
            true,
            new TypeReference<>() {
            }
        );
    }

    public CompletableFuture<VersionedResponse<JsonNode>> evaluateExtensionPreview(
        UUID companyId,
        Map<String, Object> command,
        UUID intentionId
    ) {
        Objects.requireNonNull(companyId, "companyId must not be null");
        Objects.requireNonNull(command, "command must not be null");
        UUID resolved = intentionId == null ? UUID.randomUUID() : intentionId;
        String key = canonicalizer.deriveIdempotencyKey("extension.evaluatePreview", resolved, command);
        return sendMutationJson(
            resolved, "extension.evaluatePreview", "POST",
            "/api/v1/companies/" + companyId + "/extensions/evaluate-preview",
            command, key, null, JsonNode.class
        );
    }

    public CompletableFuture<JsonNode> listTdlImports(UUID companyId) {
        Objects.requireNonNull(companyId, "companyId must not be null");
        return sendGetJson(
            "/api/v1/companies/" + companyId + "/extensions/tdl-imports",
            true,
            new TypeReference<>() {
            }
        );
    }

    public CompletableFuture<VersionedResponse<JsonNode>> stageTdlImport(
        UUID companyId,
        Map<String, Object> command,
        UUID intentionId
    ) {
        Objects.requireNonNull(companyId, "companyId must not be null");
        Objects.requireNonNull(command, "command must not be null");
        UUID resolved = intentionId == null ? UUID.randomUUID() : intentionId;
        String key = canonicalizer.deriveIdempotencyKey("extension.tdl.stage", resolved, command);
        return sendMutationJson(
            resolved, "extension.tdl.stage", "POST",
            "/api/v1/companies/" + companyId + "/extensions/tdl-imports",
            command, key, null, JsonNode.class
        );
    }

    public CompletableFuture<VersionedResponse<JsonNode>> executeOdbcQuery(
        UUID companyId,
        Map<String, Object> command,
        UUID intentionId
    ) {
        Objects.requireNonNull(companyId, "companyId must not be null");
        Objects.requireNonNull(command, "command must not be null");
        UUID resolved = intentionId == null ? UUID.randomUUID() : intentionId;
        String key = canonicalizer.deriveIdempotencyKey("extension.odbc.query", resolved, command);
        return sendMutationJson(
            resolved, "extension.odbc.query", "POST",
            "/api/v1/companies/" + companyId + "/extensions/odbc-query",
            command, key, null, JsonNode.class
        );
    }

    // =========================================================================
    // Domain 11: Admin Audit Hash-Chain & Government Interface Inventory
    // =========================================================================

    public CompletableFuture<JsonNode> verifyAuditHashChain() {
        return sendGetJson("/api/v1/admin/audit/verify", true, new TypeReference<>() {
        });
    }

    public CompletableFuture<StatutoryDtos.AuditChainVerifyDto> verifyAuditHashChainTyped() {
        return sendGetJson("/api/v1/admin/audit/verify", true, new TypeReference<>() {
        });
    }

    public CompletableFuture<StatutoryDtos.AuditForensicEventsResponseDto> listForensicAuditEvents(
        UUID companyId,
        String eventType,
        Instant fromTs,
        Instant toTs,
        Long aroundSequence,
        Integer limit
    ) {
        Map<String, String> params = new LinkedHashMap<>();
        if (companyId != null) {
            params.put("companyId", companyId.toString());
        }
        if (eventType != null && !eventType.isBlank() && !"ALL".equalsIgnoreCase(eventType)) {
            params.put("eventType", eventType.trim());
        }
        if (fromTs != null) {
            params.put("fromTs", fromTs.toString());
        }
        if (toTs != null) {
            params.put("toTs", toTs.toString());
        }
        if (aroundSequence != null && aroundSequence > 0L) {
            params.put("aroundSequence", aroundSequence.toString());
        }
        if (limit != null && limit > 0) {
            params.put("limit", limit.toString());
        }
        return sendGetJson(
            buildPathWithQuery("/api/v1/admin/audit/events", params),
            true,
            new TypeReference<>() {
            }
        );
    }

    public CompletableFuture<VersionedResponse<SystemStatusDto>> enterQuarantine(
        String reason,
        UUID intentionId
    ) {
        StatutoryDtos.EnterQuarantineRequest req = new StatutoryDtos.EnterQuarantineRequest(reason);
        UUID resolved = intentionId == null ? UUID.randomUUID() : intentionId;
        String key = canonicalizer.deriveIdempotencyKey("admin.quarantine.enter", resolved, req);
        return sendMutationJson(
            resolved, "admin.quarantine.enter", "POST",
            "/api/v1/admin/quarantine/enter",
            req, key, null, SystemStatusDto.class
        );
    }

    public CompletableFuture<VersionedResponse<SystemStatusDto>> recoverQuarantine(
        String recoveryReceipt,
        UUID intentionId
    ) {
        StatutoryDtos.RecoverQuarantineRequest req = new StatutoryDtos.RecoverQuarantineRequest(
            recoveryReceipt, recoveryReceipt
        );
        UUID resolved = intentionId == null ? UUID.randomUUID() : intentionId;
        String key = canonicalizer.deriveIdempotencyKey("admin.quarantine.recover", resolved, req);
        return sendMutationJson(
            resolved, "admin.quarantine.recover", "POST",
            "/api/v1/admin/quarantine/recover",
            req, key, null, SystemStatusDto.class
        );
    }

    public CompletableFuture<JsonNode> getGovernmentInterfaceInventory() {
        return sendGetJson("/api/v1/admin/government-interface-inventory", true, new TypeReference<>() {
        });
    }

    public CompletableFuture<JsonNode> listGovernmentIntegrationProfiles(UUID companyId) {
        Map<String, String> params = new LinkedHashMap<>();
        if (companyId != null) {
            params.put("companyId", companyId.toString());
        }
        return sendGetJson(
            buildPathWithQuery("/api/v1/admin/government-integration-profiles", params),
            true,
            new TypeReference<>() {
            }
        );
    }

    // -------------------------------------------------------------------------
    // Wave 7 SUPER_ADMIN Connected Portals & Banking Vault + Step-Up Auth
    // -------------------------------------------------------------------------

    public CompletableFuture<VersionedResponse<GovernmentVaultDtos.PasswordStepUpResponse>> createPasswordStepUpIntent(
        GovernmentVaultDtos.PasswordStepUpRequest request
    ) {
        Objects.requireNonNull(request, "request must not be null");
        return CompletableFuture.supplyAsync(() -> {
            recordOffEdtExecution();
            URI uri = resolvePath("/api/v1/auth/step-up/password");
            String wireJson = canonicalizer.writeWireJson(request);
            HttpRequest httpRequest = baseRequest(uri, true)
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(wireJson, StandardCharsets.UTF_8))
                .build();
            return executeJsonVersioned(httpRequest, GovernmentVaultDtos.PasswordStepUpResponse.class);
        }, ioExecutor);
    }

    public CompletableFuture<GovernmentVaultDtos.OutboundConnectorStatusResponse> getOutboundConnectorsStatus() {
        return sendGetJson(
            "/api/v1/admin/outbound-connectors/status",
            true,
            new TypeReference<>() {
            }
        );
    }

    public CompletableFuture<GovernmentVaultDtos.GovernmentInterfaceInventoryResponse> getGovernmentInterfaceInventoryTyped() {
        return sendGetJson(
            "/api/v1/admin/government-interface-inventory",
            true,
            new TypeReference<>() {
            }
        );
    }

    public CompletableFuture<List<GovernmentVaultDtos.GovernmentIntegrationProfileDto>> listGovernmentIntegrationProfilesTyped() {
        return sendGetJson(
            "/api/v1/admin/government-integration-profiles",
            true,
            new TypeReference<>() {
            }
        );
    }

    public CompletableFuture<VersionedResponse<GovernmentVaultDtos.GovernmentIntegrationProfileDto>> getGovernmentIntegrationProfile(
        UUID profileId
    ) {
        Objects.requireNonNull(profileId, "profileId must not be null");
        return sendGetVersioned(
            "/api/v1/admin/government-integration-profiles/" + profileId,
            GovernmentVaultDtos.GovernmentIntegrationProfileDto.class
        );
    }

    public CompletableFuture<VersionedResponse<GovernmentVaultDtos.GovernmentIntegrationProfileDto>> createGovernmentIntegrationProfile(
        Map<String, Object> body,
        String stepUpProof,
        UUID intentionId
    ) {
        Objects.requireNonNull(body, "body must not be null");
        UUID resolved = intentionId == null ? UUID.randomUUID() : intentionId;
        return sendVaultMutationJson(
            "POST",
            "/api/v1/admin/government-integration-profiles",
            body,
            resolved.toString(),
            null,
            stepUpProof,
            GovernmentVaultDtos.GovernmentIntegrationProfileDto.class
        );
    }

    public CompletableFuture<VersionedResponse<GovernmentVaultDtos.GovernmentIntegrationProfileDto>> updateGovernmentIntegrationProfile(
        UUID profileId,
        Map<String, Object> body,
        String ifMatchEtag,
        String stepUpProof,
        UUID intentionId
    ) {
        Objects.requireNonNull(profileId, "profileId must not be null");
        Objects.requireNonNull(body, "body must not be null");
        UUID resolved = intentionId == null ? UUID.randomUUID() : intentionId;
        return sendVaultMutationJson(
            "PUT",
            "/api/v1/admin/government-integration-profiles/" + profileId,
            body,
            resolved.toString(),
            ifMatchEtag,
            stepUpProof,
            GovernmentVaultDtos.GovernmentIntegrationProfileDto.class
        );
    }

    public CompletableFuture<List<GovernmentVaultDtos.CredentialVersionHistoryDto>> listGovernmentCredentialVersions(
        UUID profileId
    ) {
        Objects.requireNonNull(profileId, "profileId must not be null");
        return sendGetJson(
            "/api/v1/admin/government-integration-profiles/" + profileId + "/credential-versions",
            true,
            new TypeReference<>() {
            }
        );
    }

    public CompletableFuture<VersionedResponse<GovernmentVaultDtos.StagedCredentialVersionResponse>> stageGovernmentCredentials(
        UUID profileId,
        Map<String, Object> body,
        String ifMatchEtag,
        String stepUpProof,
        UUID intentionId
    ) {
        Objects.requireNonNull(profileId, "profileId must not be null");
        Objects.requireNonNull(body, "body must not be null");
        UUID resolved = intentionId == null ? UUID.randomUUID() : intentionId;
        return sendVaultMutationJson(
            "POST",
            "/api/v1/admin/government-integration-profiles/" + profileId + "/credential-versions",
            body,
            resolved.toString(),
            ifMatchEtag,
            stepUpProof,
            GovernmentVaultDtos.StagedCredentialVersionResponse.class
        );
    }

    public CompletableFuture<VersionedResponse<GovernmentVaultDtos.ValidationOutcomeDto>> startGovernmentValidation(
        UUID profileId,
        Map<String, Object> body,
        String ifMatchEtag,
        String stepUpProof,
        UUID intentionId
    ) {
        Objects.requireNonNull(profileId, "profileId must not be null");
        UUID resolved = intentionId == null ? UUID.randomUUID() : intentionId;
        return sendVaultMutationJson(
            "POST",
            "/api/v1/admin/government-integration-profiles/" + profileId + "/validations",
            body == null ? Map.of() : body,
            resolved.toString(),
            ifMatchEtag,
            stepUpProof,
            GovernmentVaultDtos.ValidationOutcomeDto.class
        );
    }

    public CompletableFuture<GovernmentVaultDtos.ValidationOutcomeDto> getGovernmentValidation(
        UUID profileId,
        UUID validationId
    ) {
        Objects.requireNonNull(profileId, "profileId must not be null");
        Objects.requireNonNull(validationId, "validationId must not be null");
        return sendGetJson(
            "/api/v1/admin/government-integration-profiles/" + profileId + "/validations/" + validationId,
            true,
            new TypeReference<>() {
            }
        );
    }

    public CompletableFuture<VersionedResponse<GovernmentVaultDtos.GovernmentIntegrationProfileDto>> activateGovernmentProfile(
        UUID profileId,
        Map<String, Object> body,
        String ifMatchEtag,
        String stepUpProof,
        UUID intentionId
    ) {
        Objects.requireNonNull(profileId, "profileId must not be null");
        Objects.requireNonNull(body, "body must not be null");
        UUID resolved = intentionId == null ? UUID.randomUUID() : intentionId;
        return sendVaultMutationJson(
            "POST",
            "/api/v1/admin/government-integration-profiles/" + profileId + "/activate",
            body,
            resolved.toString(),
            ifMatchEtag,
            stepUpProof,
            GovernmentVaultDtos.GovernmentIntegrationProfileDto.class
        );
    }

    public CompletableFuture<VersionedResponse<GovernmentVaultDtos.GovernmentIntegrationProfileDto>> disableGovernmentProfile(
        UUID profileId,
        Map<String, Object> body,
        String ifMatchEtag,
        String stepUpProof,
        UUID intentionId
    ) {
        Objects.requireNonNull(profileId, "profileId must not be null");
        Objects.requireNonNull(body, "body must not be null");
        UUID resolved = intentionId == null ? UUID.randomUUID() : intentionId;
        return sendVaultMutationJson(
            "POST",
            "/api/v1/admin/government-integration-profiles/" + profileId + "/disable",
            body,
            resolved.toString(),
            ifMatchEtag,
            stepUpProof,
            GovernmentVaultDtos.GovernmentIntegrationProfileDto.class
        );
    }

    public CompletableFuture<List<GovernmentVaultDtos.ProfileAuditEntryDto>> getGovernmentProfileAudit(
        UUID profileId,
        int limit
    ) {
        Objects.requireNonNull(profileId, "profileId must not be null");
        Map<String, String> params = new LinkedHashMap<>();
        params.put("limit", Integer.toString(Math.max(1, limit)));
        return sendGetJson(
            buildPathWithQuery("/api/v1/admin/government-integration-profiles/" + profileId + "/audit", params),
            true,
            new TypeReference<>() {
            }
        );
    }

    private <T> CompletableFuture<VersionedResponse<T>> sendVaultMutationJson(
        String method,
        String path,
        Object payload,
        String uuidIdempotencyKey,
        String ifMatchEtag,
        String stepUpProof,
        Class<T> responseType
    ) {
        return CompletableFuture.supplyAsync(() -> {
            recordOffEdtExecution();
            URI uri = resolvePath(path);
            String wireJson = canonicalizer.writeWireJson(payload == null ? Map.of() : payload);
            HttpRequest.Builder reqBuilder = baseRequest(uri, true)
                .header("Content-Type", "application/json")
                .header("Idempotency-Key", uuidIdempotencyKey);
            if (ifMatchEtag != null && !ifMatchEtag.isBlank()) {
                reqBuilder.header("If-Match", ifMatchEtag);
            }
            if (stepUpProof != null && !stepUpProof.isBlank()) {
                reqBuilder.header("X-Step-Up-Proof", stepUpProof.trim());
                reqBuilder.header("X-MoneyCraft-StepUp-Token", stepUpProof.trim());
                reqBuilder.header("X-Step-Up-Intent", stepUpProof.trim());
            }
            HttpRequest request = reqBuilder.method(
                method,
                HttpRequest.BodyPublishers.ofString(wireJson, StandardCharsets.UTF_8)
            ).build();
            return executeJsonVersioned(request, responseType);
        }, ioExecutor);
    }

    private <T> CompletableFuture<VersionedResponse<T>> sendDeleteJson(
        String path,
        String idempotencyKey,
        Class<T> responseType
    ) {
        return CompletableFuture.supplyAsync(() -> {
            recordOffEdtExecution();
            URI uri = resolvePath(path);
            HttpRequest.Builder reqBuilder = baseRequest(uri, true);
            if (idempotencyKey != null && !idempotencyKey.isBlank()) {
                reqBuilder.header("Idempotency-Key", idempotencyKey);
            }
            HttpRequest request = reqBuilder.DELETE().build();
            return executeJsonVersioned(request, responseType);
        }, ioExecutor);
    }

    // =========================================================================
    // Wave 8: Typed .1800 Migration, 7-Step Spreadsheet, Exchange, Extensions/TDL,
    //         Admin/RBAC/ServiceKeys/Passkeys/OIDC/TOTP, Period Locks & Alt+Y Data Ops
    // =========================================================================

    public CompletableFuture<List<Wave8MigrationExchangeDtos.ImportJobSummaryDto>> listImportJobs(UUID companyId) {
        Objects.requireNonNull(companyId, "companyId must not be null");
        return sendGetJsonListLenient(
            "/api/v1/companies/" + companyId + "/imports",
            Wave8MigrationExchangeDtos.ImportJobSummaryDto.class
        );
    }

    public CompletableFuture<VersionedResponse<Wave8MigrationExchangeDtos.ImportJobProofDto>> stageLegacy1800Path(
        UUID companyId,
        Wave8MigrationExchangeDtos.StageLegacy1800Request request,
        UUID intentionId
    ) {
        Objects.requireNonNull(companyId, "companyId must not be null");
        Objects.requireNonNull(request, "request must not be null");
        UUID resolved = intentionId == null ? UUID.randomUUID() : intentionId;
        String key = canonicalizer.deriveIdempotencyKey("migration.1800.stagePath", resolved, request);
        return sendMutationJson(
            resolved, "migration.1800.stagePath", "POST",
            "/api/v1/companies/" + companyId + "/imports/legacy-1800/stage",
            request, key, null, Wave8MigrationExchangeDtos.ImportJobProofDto.class
        );
    }

    public CompletableFuture<VersionedResponse<Wave8MigrationExchangeDtos.ImportJobProofDto>> stageLegacy1800ZipUpload(
        UUID companyId,
        String fileName,
        byte[] zipBytes,
        String label,
        UUID intentionId
    ) {
        Objects.requireNonNull(companyId, "companyId must not be null");
        Objects.requireNonNull(zipBytes, "zipBytes must not be null");
        String safeFile = fileName == null || fileName.isBlank() ? "snapshot.zip" : fileName.trim();
        UUID resolved = intentionId == null ? UUID.randomUUID() : intentionId;
        String key = canonicalizer.deriveIdempotencyKey("migration.1800.stageUpload", resolved, safeFile);
        Map<String, String> fields = new LinkedHashMap<>();
        if (label != null && !label.isBlank()) {
            fields.put("label", label.trim());
        }
        return sendMultipartUploadJson(
            "/api/v1/companies/" + companyId + "/imports/legacy-1800/stage-upload",
            "file",
            safeFile,
            "application/zip",
            zipBytes,
            fields,
            key,
            null,
            Wave8MigrationExchangeDtos.ImportJobProofDto.class
        );
    }

    public CompletableFuture<Wave8MigrationExchangeDtos.ImportJobProofDto> getImportJobProof(
        UUID companyId,
        UUID jobId
    ) {
        Objects.requireNonNull(companyId, "companyId must not be null");
        Objects.requireNonNull(jobId, "jobId must not be null");
        return sendGetJson(
            "/api/v1/companies/" + companyId + "/imports/" + jobId + "/proof",
            true,
            new TypeReference<>() {
            }
        );
    }

    public CompletableFuture<Wave8MigrationExchangeDtos.ImportStagingRecordsPageDto> listImportStagingRecords(
        UUID companyId,
        UUID jobId,
        String entityType,
        String status,
        int limit,
        int offset
    ) {
        Objects.requireNonNull(companyId, "companyId must not be null");
        Objects.requireNonNull(jobId, "jobId must not be null");
        Map<String, String> params = new LinkedHashMap<>();
        if (entityType != null && !entityType.isBlank() && !"ALL".equalsIgnoreCase(entityType)) {
            params.put("entityType", entityType.trim());
        }
        if (status != null && !status.isBlank() && !"ALL".equalsIgnoreCase(status)) {
            params.put("status", status.trim());
        }
        params.put("limit", Integer.toString(Math.max(1, limit)));
        params.put("offset", Integer.toString(Math.max(0, offset)));
        return sendGetJson(
            buildPathWithQuery("/api/v1/companies/" + companyId + "/imports/" + jobId + "/records", params),
            true,
            new TypeReference<>() {
            }
        );
    }

    public CompletableFuture<VersionedResponse<Wave8MigrationExchangeDtos.ImportJobProofDto>> commitImportJob(
        UUID companyId,
        UUID jobId,
        UUID intentionId
    ) {
        Objects.requireNonNull(companyId, "companyId must not be null");
        Objects.requireNonNull(jobId, "jobId must not be null");
        UUID resolved = intentionId == null ? UUID.randomUUID() : intentionId;
        String key = canonicalizer.deriveIdempotencyKey("migration.1800.commitTyped", resolved, jobId.toString());
        return sendMutationJson(
            resolved, "migration.1800.commitTyped", "POST",
            "/api/v1/companies/" + companyId + "/imports/" + jobId + "/commit",
            Map.of(), key, null, Wave8MigrationExchangeDtos.ImportJobProofDto.class
        );
    }

    public CompletableFuture<VersionedResponse<Wave8MigrationExchangeDtos.ImportJobProofDto>> cancelImportJob(
        UUID companyId,
        UUID jobId,
        String reason,
        UUID intentionId
    ) {
        Objects.requireNonNull(companyId, "companyId must not be null");
        Objects.requireNonNull(jobId, "jobId must not be null");
        Wave8MigrationExchangeDtos.CancelImportJobRequest body =
            new Wave8MigrationExchangeDtos.CancelImportJobRequest(reason);
        UUID resolved = intentionId == null ? UUID.randomUUID() : intentionId;
        String key = canonicalizer.deriveIdempotencyKey("migration.1800.cancel", resolved, body);
        return sendMutationJson(
            resolved, "migration.1800.cancel", "POST",
            "/api/v1/companies/" + companyId + "/imports/" + jobId + "/cancel",
            body, key, null, Wave8MigrationExchangeDtos.ImportJobProofDto.class
        );
    }

    public CompletableFuture<List<Wave8MigrationExchangeDtos.SpreadsheetBatchDto>> listSpreadsheetBatchesTyped(
        UUID companyId
    ) {
        Objects.requireNonNull(companyId, "companyId must not be null");
        return sendGetJsonListLenient(
            "/api/v1/companies/" + companyId + "/spreadsheet-imports/batches",
            Wave8MigrationExchangeDtos.SpreadsheetBatchDto.class
        );
    }

    public CompletableFuture<VersionedResponse<Wave8MigrationExchangeDtos.SpreadsheetBatchDto>> prepareSpreadsheetBatch(
        UUID companyId,
        Wave8MigrationExchangeDtos.PrepareSpreadsheetBatchRequest request,
        UUID intentionId
    ) {
        Objects.requireNonNull(companyId, "companyId must not be null");
        Objects.requireNonNull(request, "request must not be null");
        UUID resolved = intentionId == null ? UUID.randomUUID() : intentionId;
        String key = canonicalizer.deriveIdempotencyKey("spreadsheet.prepare", resolved, request);
        return sendMutationJson(
            resolved, "spreadsheet.prepare", "POST",
            "/api/v1/companies/" + companyId + "/spreadsheet-imports/prepare",
            request, key, null, Wave8MigrationExchangeDtos.SpreadsheetBatchDto.class
        );
    }

    public CompletableFuture<VersionedResponse<Wave8MigrationExchangeDtos.SpreadsheetBatchDto>> remapSpreadsheetBatch(
        UUID companyId,
        UUID batchId,
        Wave8MigrationExchangeDtos.RemapSpreadsheetBatchRequest request,
        UUID intentionId
    ) {
        Objects.requireNonNull(companyId, "companyId must not be null");
        Objects.requireNonNull(batchId, "batchId must not be null");
        Objects.requireNonNull(request, "request must not be null");
        UUID resolved = intentionId == null ? UUID.randomUUID() : intentionId;
        String key = canonicalizer.deriveIdempotencyKey("spreadsheet.remap", resolved, request);
        return sendMutationJson(
            resolved, "spreadsheet.remap", "PUT",
            "/api/v1/companies/" + companyId + "/spreadsheet-imports/batches/" + batchId + "/remap",
            request, key, null, Wave8MigrationExchangeDtos.SpreadsheetBatchDto.class
        );
    }

    public CompletableFuture<VersionedResponse<Wave8MigrationExchangeDtos.SpreadsheetBatchDto>> executeSpreadsheetBatchTyped(
        UUID companyId,
        UUID batchId,
        Wave8MigrationExchangeDtos.ExecuteSpreadsheetBatchRequest request,
        UUID intentionId
    ) {
        Objects.requireNonNull(companyId, "companyId must not be null");
        Objects.requireNonNull(batchId, "batchId must not be null");
        Object body = request == null
            ? new Wave8MigrationExchangeDtos.ExecuteSpreadsheetBatchRequest("POST", false, null)
            : request;
        UUID resolved = intentionId == null ? UUID.randomUUID() : intentionId;
        String key = canonicalizer.deriveIdempotencyKey("spreadsheet.execute", resolved, body);
        return sendMutationJson(
            resolved, "spreadsheet.execute", "POST",
            "/api/v1/companies/" + companyId + "/spreadsheet-imports/batches/" + batchId + "/execute",
            body, key, null, Wave8MigrationExchangeDtos.SpreadsheetBatchDto.class
        );
    }

    public CompletableFuture<VersionedResponse<Wave8MigrationExchangeDtos.SpreadsheetBatchDto>> resumeSpreadsheetBatch(
        UUID companyId,
        UUID batchId,
        Wave8MigrationExchangeDtos.ExecuteSpreadsheetBatchRequest request,
        UUID intentionId
    ) {
        Objects.requireNonNull(companyId, "companyId must not be null");
        Objects.requireNonNull(batchId, "batchId must not be null");
        Object body = request == null
            ? new Wave8MigrationExchangeDtos.ExecuteSpreadsheetBatchRequest("POST", true, null)
            : request;
        UUID resolved = intentionId == null ? UUID.randomUUID() : intentionId;
        String key = canonicalizer.deriveIdempotencyKey("spreadsheet.resume", resolved, body);
        return sendMutationJson(
            resolved, "spreadsheet.resume", "POST",
            "/api/v1/companies/" + companyId + "/spreadsheet-imports/batches/" + batchId + "/resume",
            body, key, null, Wave8MigrationExchangeDtos.SpreadsheetBatchDto.class
        );
    }

    public CompletableFuture<VersionedResponse<Wave8MigrationExchangeDtos.SpreadsheetBatchDto>> cancelSpreadsheetBatch(
        UUID companyId,
        UUID batchId,
        UUID intentionId
    ) {
        Objects.requireNonNull(companyId, "companyId must not be null");
        Objects.requireNonNull(batchId, "batchId must not be null");
        UUID resolved = intentionId == null ? UUID.randomUUID() : intentionId;
        String key = canonicalizer.deriveIdempotencyKey("spreadsheet.cancel", resolved, batchId.toString());
        return sendMutationJson(
            resolved, "spreadsheet.cancel", "POST",
            "/api/v1/companies/" + companyId + "/spreadsheet-imports/batches/" + batchId + "/cancel",
            Map.of(), key, null, Wave8MigrationExchangeDtos.SpreadsheetBatchDto.class
        );
    }

    public CompletableFuture<List<Wave8MigrationExchangeDtos.SpreadsheetTemplateDto>> listSpreadsheetTemplatesTyped(
        UUID companyId
    ) {
        Objects.requireNonNull(companyId, "companyId must not be null");
        return sendGetJsonListLenient(
            "/api/v1/companies/" + companyId + "/spreadsheet-imports/templates",
            Wave8MigrationExchangeDtos.SpreadsheetTemplateDto.class
        );
    }

    public CompletableFuture<VersionedResponse<Wave8MigrationExchangeDtos.SpreadsheetTemplateDto>> saveSpreadsheetTemplate(
        UUID companyId,
        Wave8MigrationExchangeDtos.SaveSpreadsheetTemplateRequest request,
        UUID intentionId
    ) {
        Objects.requireNonNull(companyId, "companyId must not be null");
        Objects.requireNonNull(request, "request must not be null");
        UUID resolved = intentionId == null ? UUID.randomUUID() : intentionId;
        String key = canonicalizer.deriveIdempotencyKey("spreadsheet.template.save", resolved, request);
        return sendMutationJson(
            resolved, "spreadsheet.template.save", "POST",
            "/api/v1/companies/" + companyId + "/spreadsheet-imports/templates",
            request, key, null, Wave8MigrationExchangeDtos.SpreadsheetTemplateDto.class
        );
    }

    public CompletableFuture<Void> deleteSpreadsheetTemplate(UUID companyId, UUID templateId) {
        Objects.requireNonNull(companyId, "companyId must not be null");
        Objects.requireNonNull(templateId, "templateId must not be null");
        return sendDelete("/api/v1/companies/" + companyId + "/spreadsheet-imports/templates/" + templateId);
    }

    public CompletableFuture<byte[]> downloadSpreadsheetErrorsCsv(UUID companyId, UUID batchId) {
        Objects.requireNonNull(companyId, "companyId must not be null");
        Objects.requireNonNull(batchId, "batchId must not be null");
        return streamBinaryGet(
            "/api/v1/companies/" + companyId + "/spreadsheet-imports/batches/" + batchId + "/errors.csv",
            "text/csv, application/problem+json"
        );
    }

    public CompletableFuture<byte[]> downloadSpreadsheetReconciliationCsv(UUID companyId, UUID batchId) {
        Objects.requireNonNull(companyId, "companyId must not be null");
        Objects.requireNonNull(batchId, "batchId must not be null");
        return streamBinaryGet(
            "/api/v1/companies/" + companyId + "/spreadsheet-imports/batches/" + batchId + "/reconciliation.csv",
            "text/csv, application/problem+json"
        );
    }

    public CompletableFuture<VersionedResponse<Wave8MigrationExchangeDtos.ExportDataResultDto>> exportXml(
        UUID companyId,
        Wave8MigrationExchangeDtos.ExportDataRequest request,
        UUID intentionId
    ) {
        Objects.requireNonNull(companyId, "companyId must not be null");
        Object body = request == null ? Map.of() : request;
        UUID resolved = intentionId == null ? UUID.randomUUID() : intentionId;
        String key = canonicalizer.deriveIdempotencyKey("exchange.exportXml", resolved, body);
        return sendMutationJson(
            resolved, "exchange.exportXml", "POST",
            "/api/v1/companies/" + companyId + "/exports/xml",
            body, key, null, Wave8MigrationExchangeDtos.ExportDataResultDto.class
        );
    }

    public CompletableFuture<VersionedResponse<Wave8MigrationExchangeDtos.ImportDataResultDto>> importXml(
        UUID companyId,
        Wave8MigrationExchangeDtos.ImportDataRequest request,
        UUID intentionId
    ) {
        Objects.requireNonNull(companyId, "companyId must not be null");
        Objects.requireNonNull(request, "request must not be null");
        UUID resolved = intentionId == null ? UUID.randomUUID() : intentionId;
        String key = canonicalizer.deriveIdempotencyKey("exchange.importXml", resolved, request);
        return sendMutationJson(
            resolved, "exchange.importXml", "POST",
            "/api/v1/companies/" + companyId + "/imports/xml",
            request, key, null, Wave8MigrationExchangeDtos.ImportDataResultDto.class
        );
    }

    public CompletableFuture<VersionedResponse<Wave8MigrationExchangeDtos.JsonExExportResponseDto>> exportJsonExTyped(
        UUID companyId,
        Wave8MigrationExchangeDtos.ExportDataRequest request,
        UUID intentionId
    ) {
        Objects.requireNonNull(companyId, "companyId must not be null");
        Object body = request == null ? Map.of() : request;
        UUID resolved = intentionId == null ? UUID.randomUUID() : intentionId;
        String key = canonicalizer.deriveIdempotencyKey("exchange.exportJsonEx", resolved, body);
        return sendMutationJson(
            resolved, "exchange.exportJsonEx", "POST",
            "/api/v1/companies/" + companyId + "/exports/jsonex",
            body, key, null, Wave8MigrationExchangeDtos.JsonExExportResponseDto.class
        );
    }

    public CompletableFuture<VersionedResponse<Wave8MigrationExchangeDtos.ImportDataResultDto>> importJsonExTyped(
        UUID companyId,
        Wave8MigrationExchangeDtos.ImportDataRequest request,
        UUID intentionId
    ) {
        Objects.requireNonNull(companyId, "companyId must not be null");
        Objects.requireNonNull(request, "request must not be null");
        UUID resolved = intentionId == null ? UUID.randomUUID() : intentionId;
        String key = canonicalizer.deriveIdempotencyKey("exchange.importJsonEx", resolved, request);
        return sendMutationJson(
            resolved, "exchange.importJsonEx", "POST",
            "/api/v1/companies/" + companyId + "/imports/jsonex",
            request, key, null, Wave8MigrationExchangeDtos.ImportDataResultDto.class
        );
    }

    public CompletableFuture<byte[]> exportExcel(
        UUID companyId,
        Wave8MigrationExchangeDtos.ExportDataRequest request,
        UUID intentionId
    ) {
        Objects.requireNonNull(companyId, "companyId must not be null");
        Object body = request == null ? Map.of() : request;
        UUID resolved = intentionId == null ? UUID.randomUUID() : intentionId;
        String key = canonicalizer.deriveIdempotencyKey("exchange.exportExcel", resolved, body);
        return sendMutationBytes(
            "POST",
            "/api/v1/companies/" + companyId + "/exports/excel",
            body,
            key,
            "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet, application/problem+json"
        );
    }

    public CompletableFuture<VersionedResponse<Wave8MigrationExchangeDtos.ImportDataResultDto>> importExcel(
        UUID companyId,
        Wave8MigrationExchangeDtos.ImportDataRequest request,
        UUID intentionId
    ) {
        Objects.requireNonNull(companyId, "companyId must not be null");
        Objects.requireNonNull(request, "request must not be null");
        UUID resolved = intentionId == null ? UUID.randomUUID() : intentionId;
        String key = canonicalizer.deriveIdempotencyKey("exchange.importExcel", resolved, request);
        return sendMutationJson(
            resolved, "exchange.importExcel", "POST",
            "/api/v1/companies/" + companyId + "/imports/excel",
            request, key, null, Wave8MigrationExchangeDtos.ImportDataResultDto.class
        );
    }

    public CompletableFuture<byte[]> downloadSampleExcel(UUID companyId, String sampleType) {
        Objects.requireNonNull(companyId, "companyId must not be null");
        Map<String, String> params = new LinkedHashMap<>();
        params.put("type", sampleType == null || sampleType.isBlank() ? "ALL" : sampleType.trim());
        return streamBinaryGet(
            buildPathWithQuery("/api/v1/companies/" + companyId + "/exchange/sample-excel", params),
            "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet, application/problem+json"
        );
    }

    public CompletableFuture<List<Wave8MigrationExchangeDtos.ImportExceptionItemDto>> listImportExceptions(
        UUID companyId
    ) {
        Objects.requireNonNull(companyId, "companyId must not be null");
        return sendGetJsonListLenient(
            "/api/v1/companies/" + companyId + "/exchange/import-exceptions",
            Wave8MigrationExchangeDtos.ImportExceptionItemDto.class
        );
    }

    public CompletableFuture<VersionedResponse<Wave8MigrationExchangeDtos.ImportExceptionItemDto>> resolveImportException(
        UUID companyId,
        String exceptionId,
        Wave8MigrationExchangeDtos.ResolveImportExceptionRequest request,
        UUID intentionId
    ) {
        Objects.requireNonNull(companyId, "companyId must not be null");
        Objects.requireNonNull(exceptionId, "exceptionId must not be null");
        Objects.requireNonNull(request, "request must not be null");
        UUID resolved = intentionId == null ? UUID.randomUUID() : intentionId;
        String key = canonicalizer.deriveIdempotencyKey("exchange.exception.resolve", resolved, request);
        return sendMutationJson(
            resolved, "exchange.exception.resolve", "POST",
            "/api/v1/companies/" + companyId + "/exchange/import-exceptions/"
                + URLEncoder.encode(exceptionId.trim(), StandardCharsets.UTF_8) + "/resolve",
            request, key, null, Wave8MigrationExchangeDtos.ImportExceptionItemDto.class
        );
    }

    public CompletableFuture<List<Wave8MigrationExchangeDtos.SyncRuleDto>> listSyncRules(UUID companyId) {
        Objects.requireNonNull(companyId, "companyId must not be null");
        return sendGetJsonListLenient(
            "/api/v1/companies/" + companyId + "/exchange/sync-rules",
            Wave8MigrationExchangeDtos.SyncRuleDto.class
        );
    }

    public CompletableFuture<VersionedResponse<Wave8MigrationExchangeDtos.SyncRuleDto>> createSyncRule(
        UUID companyId,
        Wave8MigrationExchangeDtos.SyncRuleRequest request,
        UUID intentionId
    ) {
        Objects.requireNonNull(companyId, "companyId must not be null");
        Objects.requireNonNull(request, "request must not be null");
        UUID resolved = intentionId == null ? UUID.randomUUID() : intentionId;
        String key = canonicalizer.deriveIdempotencyKey("exchange.syncRule.create", resolved, request);
        return sendMutationJson(
            resolved, "exchange.syncRule.create", "POST",
            "/api/v1/companies/" + companyId + "/exchange/sync-rules",
            request, key, null, Wave8MigrationExchangeDtos.SyncRuleDto.class
        );
    }

    public CompletableFuture<VersionedResponse<Wave8MigrationExchangeDtos.SyncSessionResultDto>> executeSyncRule(
        UUID companyId,
        UUID ruleId,
        UUID intentionId
    ) {
        Objects.requireNonNull(companyId, "companyId must not be null");
        Objects.requireNonNull(ruleId, "ruleId must not be null");
        UUID resolved = intentionId == null ? UUID.randomUUID() : intentionId;
        String key = canonicalizer.deriveIdempotencyKey("exchange.syncRule.execute", resolved, ruleId.toString());
        return sendMutationJson(
            resolved, "exchange.syncRule.execute", "POST",
            "/api/v1/companies/" + companyId + "/exchange/sync-rules/" + ruleId + "/execute",
            Map.of(), key, null, Wave8MigrationExchangeDtos.SyncSessionResultDto.class
        );
    }

    public CompletableFuture<VersionedResponse<Wave8MigrationExchangeDtos.DataVerificationReportDto>> verifyCompanyData(
        UUID companyId,
        UUID intentionId
    ) {
        Objects.requireNonNull(companyId, "companyId must not be null");
        UUID resolved = intentionId == null ? UUID.randomUUID() : intentionId;
        String key = canonicalizer.deriveIdempotencyKey("exchange.verifyData", resolved, companyId.toString());
        return sendMutationJson(
            resolved, "exchange.verifyData", "POST",
            "/api/v1/companies/" + companyId + "/exchange/verify-data",
            Map.of(), key, null, Wave8MigrationExchangeDtos.DataVerificationReportDto.class
        );
    }

    // --- Extensions & Static .tdl ---

    public CompletableFuture<List<Wave8MigrationExchangeDtos.CustomFieldDefDto>> listCustomFieldsTyped(
        UUID companyId,
        String ownerEntityType
    ) {
        Objects.requireNonNull(companyId, "companyId must not be null");
        Map<String, String> params = new LinkedHashMap<>();
        if (ownerEntityType != null && !ownerEntityType.isBlank() && !"ALL".equalsIgnoreCase(ownerEntityType)) {
            params.put("ownerEntityType", ownerEntityType.trim());
        }
        return sendGetJsonListLenient(
            buildPathWithQuery("/api/v1/companies/" + companyId + "/extensions/custom-fields", params),
            Wave8MigrationExchangeDtos.CustomFieldDefDto.class
        );
    }

    public CompletableFuture<VersionedResponse<Wave8MigrationExchangeDtos.CustomFieldDefDto>> createCustomField(
        UUID companyId,
        Wave8MigrationExchangeDtos.UpsertCustomFieldDefRequest request,
        UUID intentionId
    ) {
        Objects.requireNonNull(companyId, "companyId must not be null");
        Objects.requireNonNull(request, "request must not be null");
        UUID resolved = intentionId == null ? UUID.randomUUID() : intentionId;
        String key = canonicalizer.deriveIdempotencyKey("extension.customField.create", resolved, request);
        return sendMutationJson(
            resolved, "extension.customField.create", "POST",
            "/api/v1/companies/" + companyId + "/extensions/custom-fields",
            request, key, null, Wave8MigrationExchangeDtos.CustomFieldDefDto.class
        );
    }

    public CompletableFuture<VersionedResponse<Wave8MigrationExchangeDtos.CustomFieldDefDto>> updateCustomField(
        UUID companyId,
        UUID fieldId,
        Wave8MigrationExchangeDtos.UpdateCustomFieldDefRequest request,
        String ifMatchEtag,
        UUID intentionId
    ) {
        Objects.requireNonNull(companyId, "companyId must not be null");
        Objects.requireNonNull(fieldId, "fieldId must not be null");
        Objects.requireNonNull(request, "request must not be null");
        UUID resolved = intentionId == null ? UUID.randomUUID() : intentionId;
        String key = canonicalizer.deriveIdempotencyKey("extension.customField.update", resolved, request);
        return sendMutationJson(
            resolved, "extension.customField.update", "PUT",
            "/api/v1/companies/" + companyId + "/extensions/custom-fields/" + fieldId,
            request, key, ifMatchEtag, Wave8MigrationExchangeDtos.CustomFieldDefDto.class
        );
    }

    public CompletableFuture<Void> deleteCustomField(UUID companyId, UUID fieldId) {
        Objects.requireNonNull(companyId, "companyId must not be null");
        Objects.requireNonNull(fieldId, "fieldId must not be null");
        return sendDelete("/api/v1/companies/" + companyId + "/extensions/custom-fields/" + fieldId);
    }

    public CompletableFuture<List<Wave8MigrationExchangeDtos.ExtensionPackageDto>> listExtensionPackagesTyped(
        UUID companyId
    ) {
        Objects.requireNonNull(companyId, "companyId must not be null");
        return sendGetJsonListLenient(
            "/api/v1/companies/" + companyId + "/extensions/packages",
            Wave8MigrationExchangeDtos.ExtensionPackageDto.class
        );
    }

    public CompletableFuture<List<Wave8MigrationExchangeDtos.ExtensionBindingDto>> listExtensionBindingsTyped(
        UUID companyId
    ) {
        Objects.requireNonNull(companyId, "companyId must not be null");
        return sendGetJsonListLenient(
            "/api/v1/companies/" + companyId + "/extensions/bindings",
            Wave8MigrationExchangeDtos.ExtensionBindingDto.class
        );
    }

    public CompletableFuture<VersionedResponse<Wave8MigrationExchangeDtos.ExtensionPackageDto>> createExtensionPackage(
        UUID companyId,
        Wave8MigrationExchangeDtos.CreateExtensionPackageRequest request,
        UUID intentionId
    ) {
        Objects.requireNonNull(companyId, "companyId must not be null");
        Objects.requireNonNull(request, "request must not be null");
        UUID resolved = intentionId == null ? UUID.randomUUID() : intentionId;
        String key = canonicalizer.deriveIdempotencyKey("extension.package.create", resolved, request);
        return sendMutationJson(
            resolved, "extension.package.create", "POST",
            "/api/v1/companies/" + companyId + "/extensions/packages",
            request, key, null, Wave8MigrationExchangeDtos.ExtensionPackageDto.class
        );
    }

    public CompletableFuture<VersionedResponse<Wave8MigrationExchangeDtos.ExtensionPackageDto>> validateExtensionPackage(
        UUID companyId,
        UUID packageId,
        UUID intentionId
    ) {
        Objects.requireNonNull(companyId, "companyId must not be null");
        Objects.requireNonNull(packageId, "packageId must not be null");
        UUID resolved = intentionId == null ? UUID.randomUUID() : intentionId;
        String key = canonicalizer.deriveIdempotencyKey("extension.package.validate", resolved, packageId.toString());
        return sendMutationJson(
            resolved, "extension.package.validate", "POST",
            "/api/v1/companies/" + companyId + "/extensions/packages/" + packageId + "/validate",
            Map.of(), key, null, Wave8MigrationExchangeDtos.ExtensionPackageDto.class
        );
    }

    public CompletableFuture<VersionedResponse<Wave8MigrationExchangeDtos.ExtensionBindingDto>> activateExtensionPackage(
        UUID companyId,
        UUID packageId,
        String ifMatchEtag,
        UUID intentionId
    ) {
        Objects.requireNonNull(companyId, "companyId must not be null");
        Objects.requireNonNull(packageId, "packageId must not be null");
        UUID resolved = intentionId == null ? UUID.randomUUID() : intentionId;
        String key = canonicalizer.deriveIdempotencyKey("extension.package.activate", resolved, packageId.toString());
        return sendMutationJson(
            resolved, "extension.package.activate", "POST",
            "/api/v1/companies/" + companyId + "/extensions/packages/" + packageId + "/activate",
            Map.of(), key, ifMatchEtag, Wave8MigrationExchangeDtos.ExtensionBindingDto.class
        );
    }

    public CompletableFuture<VersionedResponse<Wave8MigrationExchangeDtos.ExtensionBindingDto>> suspendExtensionPackage(
        UUID companyId,
        UUID packageId,
        String ifMatchEtag,
        UUID intentionId
    ) {
        Objects.requireNonNull(companyId, "companyId must not be null");
        Objects.requireNonNull(packageId, "packageId must not be null");
        UUID resolved = intentionId == null ? UUID.randomUUID() : intentionId;
        String key = canonicalizer.deriveIdempotencyKey("extension.package.suspend", resolved, packageId.toString());
        return sendMutationJson(
            resolved, "extension.package.suspend", "POST",
            "/api/v1/companies/" + companyId + "/extensions/packages/" + packageId + "/suspend",
            Map.of(), key, ifMatchEtag, Wave8MigrationExchangeDtos.ExtensionBindingDto.class
        );
    }

    public CompletableFuture<VersionedResponse<Wave8MigrationExchangeDtos.ExtensionPackageDto>> retireExtensionPackage(
        UUID companyId,
        UUID packageId,
        String ifMatchEtag,
        UUID intentionId
    ) {
        Objects.requireNonNull(companyId, "companyId must not be null");
        Objects.requireNonNull(packageId, "packageId must not be null");
        UUID resolved = intentionId == null ? UUID.randomUUID() : intentionId;
        String key = canonicalizer.deriveIdempotencyKey("extension.package.retire", resolved, packageId.toString());
        return sendMutationJson(
            resolved, "extension.package.retire", "POST",
            "/api/v1/companies/" + companyId + "/extensions/packages/" + packageId + "/retire",
            Map.of(), key, ifMatchEtag, Wave8MigrationExchangeDtos.ExtensionPackageDto.class
        );
    }

    public CompletableFuture<VersionedResponse<Wave8MigrationExchangeDtos.EvaluatePreviewResponse>> evaluateExtensionPreviewTyped(
        UUID companyId,
        Wave8MigrationExchangeDtos.EvaluatePreviewRequest request,
        UUID intentionId
    ) {
        Objects.requireNonNull(companyId, "companyId must not be null");
        Objects.requireNonNull(request, "request must not be null");
        UUID resolved = intentionId == null ? UUID.randomUUID() : intentionId;
        String key = canonicalizer.deriveIdempotencyKey("extension.evaluatePreviewTyped", resolved, request);
        return sendMutationJson(
            resolved, "extension.evaluatePreviewTyped", "POST",
            "/api/v1/companies/" + companyId + "/extensions/evaluate-preview",
            request, key, null, Wave8MigrationExchangeDtos.EvaluatePreviewResponse.class
        );
    }

    public CompletableFuture<List<Wave8MigrationExchangeDtos.TdlImportProjectDto>> listTdlImportsTyped(UUID companyId) {
        Objects.requireNonNull(companyId, "companyId must not be null");
        return sendGetJsonListLenient(
            "/api/v1/companies/" + companyId + "/extensions/tdl-imports",
            Wave8MigrationExchangeDtos.TdlImportProjectDto.class
        );
    }

    public CompletableFuture<VersionedResponse<Wave8MigrationExchangeDtos.TdlImportProjectDto>> analyzeTdlImport(
        UUID companyId,
        Wave8MigrationExchangeDtos.ImportTdlProjectRequest request,
        UUID intentionId
    ) {
        Objects.requireNonNull(companyId, "companyId must not be null");
        Objects.requireNonNull(request, "request must not be null");
        UUID resolved = intentionId == null ? UUID.randomUUID() : intentionId;
        String key = canonicalizer.deriveIdempotencyKey("extension.tdl.analyze", resolved, request);
        return sendMutationJson(
            resolved, "extension.tdl.analyze", "POST",
            "/api/v1/companies/" + companyId + "/extensions/tdl-imports",
            request, key, null, Wave8MigrationExchangeDtos.TdlImportProjectDto.class
        );
    }

    public CompletableFuture<byte[]> exportTdlParityMatrix(UUID companyId, UUID projectId, String format) {
        Objects.requireNonNull(companyId, "companyId must not be null");
        Objects.requireNonNull(projectId, "projectId must not be null");
        String fmt = "JSON".equalsIgnoreCase(format) ? "JSON" : "CSV";
        String accept = "JSON".equals(fmt) ? "application/json, application/problem+json" : "text/csv, application/problem+json";
        return streamBinaryGet(
            "/api/v1/companies/" + companyId + "/extensions/tdl-imports/" + projectId + "/export?format=" + fmt,
            accept
        );
    }

    public CompletableFuture<VersionedResponse<Wave8MigrationExchangeDtos.OdbcProjectionQueryResponse>> runOdbcProjectionQuery(
        UUID companyId,
        Wave8MigrationExchangeDtos.OdbcProjectionQueryRequest request,
        UUID intentionId
    ) {
        Objects.requireNonNull(companyId, "companyId must not be null");
        Objects.requireNonNull(request, "request must not be null");
        UUID resolved = intentionId == null ? UUID.randomUUID() : intentionId;
        String key = canonicalizer.deriveIdempotencyKey("extension.odbc.queryTyped", resolved, request);
        return sendMutationJson(
            resolved, "extension.odbc.queryTyped", "POST",
            "/api/v1/companies/" + companyId + "/extensions/odbc/query",
            request, key, null, Wave8MigrationExchangeDtos.OdbcProjectionQueryResponse.class
        );
    }

    // --- Admin, RBAC, Service API Keys, Passkeys, OIDC, TOTP, Step-Up & Period Locks ---

    public CompletableFuture<VersionedResponse<Wave8AdminDataOpsDtos.Wave8StepUpResponse>> issueStepUpProof(
        Wave8AdminDataOpsDtos.Wave8StepUpRequest request
    ) {
        Objects.requireNonNull(request, "request must not be null");
        return CompletableFuture.supplyAsync(() -> {
            recordOffEdtExecution();
            URI uri = resolvePath("/api/v1/auth/step-up/password");
            String wireJson = canonicalizer.writeWireJson(request);
            HttpRequest httpRequest = baseRequest(uri, true)
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(wireJson, StandardCharsets.UTF_8))
                .build();
            return executeJsonVersioned(httpRequest, Wave8AdminDataOpsDtos.Wave8StepUpResponse.class);
        }, ioExecutor);
    }

    public CompletableFuture<List<Wave8AdminDataOpsDtos.AdminPrincipalRecordDto>> listAdminPrincipals() {
        return sendGetJsonListLenient("/api/v1/admin/principals", Wave8AdminDataOpsDtos.AdminPrincipalRecordDto.class);
    }

    public CompletableFuture<VersionedResponse<Wave8AdminDataOpsDtos.AdminPrincipalRecordDto>> createAdminPrincipal(
        Wave8AdminDataOpsDtos.CreatePrincipalRequest request,
        UUID intentionId
    ) {
        Objects.requireNonNull(request, "request must not be null");
        UUID resolved = intentionId == null ? UUID.randomUUID() : intentionId;
        String key = canonicalizer.deriveIdempotencyKey("admin.principal.create", resolved, request.username());
        return sendMutationJson(
            resolved, "admin.principal.create", "POST",
            "/api/v1/admin/principals",
            request, key, null, Wave8AdminDataOpsDtos.AdminPrincipalRecordDto.class
        );
    }

    public CompletableFuture<VersionedResponse<Wave8AdminDataOpsDtos.AdminPrincipalRecordDto>> updatePrincipalStatus(
        String principalRef,
        Wave8AdminDataOpsDtos.UpdatePrincipalStatusRequest request,
        String stepUpProof,
        UUID intentionId
    ) {
        Objects.requireNonNull(principalRef, "principalRef must not be null");
        Objects.requireNonNull(request, "request must not be null");
        UUID resolved = intentionId == null ? UUID.randomUUID() : intentionId;
        String encodedRef = URLEncoder.encode(principalRef.trim(), StandardCharsets.UTF_8);
        return sendVaultMutationJson(
            "PATCH",
            "/api/v1/admin/principals/" + encodedRef + "/status",
            request,
            resolved.toString(),
            null,
            stepUpProof,
            Wave8AdminDataOpsDtos.AdminPrincipalRecordDto.class
        );
    }

    public CompletableFuture<List<Wave8AdminDataOpsDtos.CompanyGrantSummaryDto>> listPrincipalGrants(
        String principalRef
    ) {
        Objects.requireNonNull(principalRef, "principalRef must not be null");
        String encodedRef = URLEncoder.encode(principalRef.trim(), StandardCharsets.UTF_8);
        return sendGetJsonListLenient(
            "/api/v1/admin/principals/" + encodedRef + "/grants",
            Wave8AdminDataOpsDtos.CompanyGrantSummaryDto.class
        );
    }

    public CompletableFuture<VersionedResponse<Wave8AdminDataOpsDtos.CompanyGrantSummaryDto>> upsertPrincipalGrant(
        String principalRef,
        Wave8AdminDataOpsDtos.AssignCompanyGrantRequest request,
        UUID intentionId
    ) {
        Objects.requireNonNull(principalRef, "principalRef must not be null");
        Objects.requireNonNull(request, "request must not be null");
        UUID resolved = intentionId == null ? UUID.randomUUID() : intentionId;
        String encodedRef = URLEncoder.encode(principalRef.trim(), StandardCharsets.UTF_8);
        String key = canonicalizer.deriveIdempotencyKey("admin.principal.grant", resolved, request);
        return sendMutationJson(
            resolved, "admin.principal.grant", "PUT",
            "/api/v1/admin/principals/" + encodedRef + "/grants",
            request, key, null, Wave8AdminDataOpsDtos.CompanyGrantSummaryDto.class
        );
    }

    public CompletableFuture<Void> revokePrincipalGrant(String principalRef, UUID companyId) {
        Objects.requireNonNull(principalRef, "principalRef must not be null");
        Objects.requireNonNull(companyId, "companyId must not be null");
        String encodedRef = URLEncoder.encode(principalRef.trim(), StandardCharsets.UTF_8);
        return sendDelete("/api/v1/admin/principals/" + encodedRef + "/grants/" + companyId);
    }

    public CompletableFuture<VersionedResponse<Wave8AdminDataOpsDtos.PasswordResetResultDto>> resetPrincipalPassword(
        String principalRef,
        Wave8AdminDataOpsDtos.ResetPrincipalPasswordRequest request,
        String stepUpProof,
        UUID intentionId
    ) {
        Objects.requireNonNull(principalRef, "principalRef must not be null");
        Objects.requireNonNull(request, "request must not be null");
        UUID resolved = intentionId == null ? UUID.randomUUID() : intentionId;
        String encodedRef = URLEncoder.encode(principalRef.trim(), StandardCharsets.UTF_8);
        return sendVaultMutationJson(
            "POST",
            "/api/v1/admin/principals/" + encodedRef + "/reset-password",
            request,
            resolved.toString(),
            null,
            stepUpProof,
            Wave8AdminDataOpsDtos.PasswordResetResultDto.class
        );
    }

    public CompletableFuture<VersionedResponse<Wave8AdminDataOpsDtos.SuperAdminDesignationDto>> designateSuperAdmin(
        UUID principalId,
        String reason,
        UUID intentionId
    ) {
        Objects.requireNonNull(principalId, "principalId must not be null");
        UUID resolved = intentionId == null ? UUID.randomUUID() : intentionId;
        Wave8AdminDataOpsDtos.SuperAdminDesignationRequest body =
            new Wave8AdminDataOpsDtos.SuperAdminDesignationRequest(reason);
        return sendVaultMutationJson(
            "PUT",
            "/api/v1/admin/super-admin-designations/" + principalId,
            body,
            resolved.toString(),
            null,
            null,
            Wave8AdminDataOpsDtos.SuperAdminDesignationDto.class
        );
    }

    public CompletableFuture<VersionedResponse<Wave8AdminDataOpsDtos.SuperAdminDesignationDto>> revokeSuperAdmin(
        UUID principalId,
        String reason,
        UUID intentionId
    ) {
        Objects.requireNonNull(principalId, "principalId must not be null");
        UUID resolved = intentionId == null ? UUID.randomUUID() : intentionId;
        Wave8AdminDataOpsDtos.SuperAdminDesignationRequest body =
            new Wave8AdminDataOpsDtos.SuperAdminDesignationRequest(reason);
        return sendVaultMutationJson(
            "DELETE",
            "/api/v1/admin/super-admin-designations/" + principalId,
            body,
            resolved.toString(),
            null,
            null,
            Wave8AdminDataOpsDtos.SuperAdminDesignationDto.class
        );
    }

    public CompletableFuture<List<Wave8AdminDataOpsDtos.ServiceKeySummaryDto>> listServiceKeys() {
        return sendGetJsonListLenient("/api/v1/admin/service-keys", Wave8AdminDataOpsDtos.ServiceKeySummaryDto.class);
    }

    public CompletableFuture<VersionedResponse<Wave8AdminDataOpsDtos.CreatedServiceKeyResponse>> issueServiceKey(
        Wave8AdminDataOpsDtos.CreateServiceKeyRequest request,
        String stepUpProof,
        UUID intentionId
    ) {
        Objects.requireNonNull(request, "request must not be null");
        UUID resolved = intentionId == null ? UUID.randomUUID() : intentionId;
        return sendVaultMutationJson(
            "POST",
            "/api/v1/admin/service-keys",
            request,
            resolved.toString(),
            null,
            stepUpProof,
            Wave8AdminDataOpsDtos.CreatedServiceKeyResponse.class
        );
    }

    public CompletableFuture<VersionedResponse<Wave8AdminDataOpsDtos.ServiceKeySummaryDto>> revokeServiceKey(
        UUID keyId,
        String stepUpProof,
        UUID intentionId
    ) {
        Objects.requireNonNull(keyId, "keyId must not be null");
        UUID resolved = intentionId == null ? UUID.randomUUID() : intentionId;
        return sendVaultMutationJson(
            "POST",
            "/api/v1/admin/service-keys/" + keyId + "/revoke",
            Map.of(),
            resolved.toString(),
            null,
            stepUpProof,
            Wave8AdminDataOpsDtos.ServiceKeySummaryDto.class
        );
    }

    public CompletableFuture<List<Wave8AdminDataOpsDtos.PasskeySummaryDto>> listPasskeys() {
        return sendGetJsonListLenient("/api/v1/auth/passkeys", Wave8AdminDataOpsDtos.PasskeySummaryDto.class);
    }

    public CompletableFuture<Void> revokePasskey(UUID passkeyId) {
        Objects.requireNonNull(passkeyId, "passkeyId must not be null");
        return sendDelete("/api/v1/auth/passkeys/" + passkeyId);
    }

    public CompletableFuture<List<Wave8AdminDataOpsDtos.OidcIssuerDto>> listOidcIssuers(boolean includeDisabled) {
        return sendGetJsonListLenient(
            "/api/v1/admin/oidc/issuers?includeDisabled=" + includeDisabled,
            Wave8AdminDataOpsDtos.OidcIssuerDto.class
        );
    }

    public CompletableFuture<VersionedResponse<Wave8AdminDataOpsDtos.OidcIssuerDto>> updateOidcIssuer(
        UUID issuerId,
        Wave8AdminDataOpsDtos.UpdateOidcIssuerRequest request,
        UUID intentionId
    ) {
        Objects.requireNonNull(issuerId, "issuerId must not be null");
        Objects.requireNonNull(request, "request must not be null");
        UUID resolved = intentionId == null ? UUID.randomUUID() : intentionId;
        String key = canonicalizer.deriveIdempotencyKey("admin.oidc.updateIssuer", resolved, request);
        return sendMutationJson(
            resolved, "admin.oidc.updateIssuer", "PATCH",
            "/api/v1/admin/oidc/issuers/" + issuerId,
            request, key, null, Wave8AdminDataOpsDtos.OidcIssuerDto.class
        );
    }

    public CompletableFuture<List<Wave8AdminDataOpsDtos.OidcLinkDto>> listOidcLinks() {
        return sendGetJsonListLenient("/api/v1/admin/oidc/links", Wave8AdminDataOpsDtos.OidcLinkDto.class);
    }

    public CompletableFuture<VersionedResponse<Wave8AdminDataOpsDtos.OidcLinkDto>> createOidcLink(
        Wave8AdminDataOpsDtos.CreateOidcLinkRequest request,
        UUID intentionId
    ) {
        Objects.requireNonNull(request, "request must not be null");
        UUID resolved = intentionId == null ? UUID.randomUUID() : intentionId;
        String key = canonicalizer.deriveIdempotencyKey("admin.oidc.createLink", resolved, request);
        return sendMutationJson(
            resolved, "admin.oidc.createLink", "POST",
            "/api/v1/admin/oidc/links",
            request, key, null, Wave8AdminDataOpsDtos.OidcLinkDto.class
        );
    }

    public CompletableFuture<Void> deleteOidcLink(UUID linkId) {
        Objects.requireNonNull(linkId, "linkId must not be null");
        return sendDelete("/api/v1/admin/oidc/links/" + linkId);
    }

    public CompletableFuture<Wave8AdminDataOpsDtos.TotpStatusDto> getTotpStatus() {
        return sendGetJson("/api/v1/auth/mfa/totp", true, new TypeReference<>() {
        });
    }

    public CompletableFuture<VersionedResponse<Wave8AdminDataOpsDtos.TotpEnrollResponse>> enrollTotp(
        String label,
        UUID intentionId
    ) {
        Wave8AdminDataOpsDtos.TotpEnrollRequest body = new Wave8AdminDataOpsDtos.TotpEnrollRequest(label);
        UUID resolved = intentionId == null ? UUID.randomUUID() : intentionId;
        String key = canonicalizer.deriveIdempotencyKey("auth.mfa.totpEnroll", resolved, body);
        return sendMutationJson(
            resolved, "auth.mfa.totpEnroll", "POST",
            "/api/v1/auth/mfa/totp/enroll",
            body, key, null, Wave8AdminDataOpsDtos.TotpEnrollResponse.class
        );
    }

    public CompletableFuture<VersionedResponse<Wave8AdminDataOpsDtos.TotpStatusDto>> verifyTotp(
        UUID factorId,
        String code,
        UUID intentionId
    ) {
        Wave8AdminDataOpsDtos.TotpVerifyRequest body = new Wave8AdminDataOpsDtos.TotpVerifyRequest(factorId, code);
        UUID resolved = intentionId == null ? UUID.randomUUID() : intentionId;
        String key = canonicalizer.deriveIdempotencyKey("auth.mfa.totpVerify", resolved, body);
        return sendMutationJson(
            resolved, "auth.mfa.totpVerify", "POST",
            "/api/v1/auth/mfa/totp/verify",
            body, key, null, Wave8AdminDataOpsDtos.TotpStatusDto.class
        );
    }

    public CompletableFuture<Void> disableTotp(String password, String stepUpProof, UUID intentionId) {
        UUID resolved = intentionId == null ? UUID.randomUUID() : intentionId;
        Wave8AdminDataOpsDtos.TotpDisableRequest body = new Wave8AdminDataOpsDtos.TotpDisableRequest(password);
        return CompletableFuture.supplyAsync(() -> {
            recordOffEdtExecution();
            URI uri = resolvePath("/api/v1/auth/mfa/totp");
            String wireJson = canonicalizer.writeWireJson(body);
            HttpRequest.Builder reqBuilder = baseRequest(uri, true)
                .header("Content-Type", "application/json")
                .header("Idempotency-Key", resolved.toString());
            if (stepUpProof != null && !stepUpProof.isBlank()) {
                reqBuilder.header("X-Step-Up-Proof", stepUpProof.trim());
                reqBuilder.header("X-MoneyCraft-StepUp-Token", stepUpProof.trim());
                reqBuilder.header("X-Step-Up-Intent", stepUpProof.trim());
            }
            HttpRequest request = reqBuilder.method(
                "DELETE",
                HttpRequest.BodyPublishers.ofString(wireJson, StandardCharsets.UTF_8)
            ).build();
            try {
                HttpResponse<String> response = httpClient.send(
                    request,
                    HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8)
                );
                if (response.statusCode() >= 400) {
                    throw parseProblemException(
                        response.statusCode(),
                        response.body(),
                        response.headers().firstValue("ETag").orElse(null)
                    );
                }
                return null;
            } catch (InterruptedException ex) {
                Thread.currentThread().interrupt();
                throw new IllegalStateException("Interrupted disabling TOTP MFA.", ex);
            } catch (IOException ex) {
                throw new IllegalStateException("Network failure disabling TOTP MFA: " + ex.getMessage(), ex);
            }
        }, ioExecutor);
    }

    public CompletableFuture<VersionedResponse<SystemStatusDto>> recoverQuarantineWithStepUp(
        String recoveryReceipt,
        String stepUpProof,
        UUID intentionId
    ) {
        StatutoryDtos.RecoverQuarantineRequest req = new StatutoryDtos.RecoverQuarantineRequest(
            recoveryReceipt, recoveryReceipt
        );
        UUID resolved = intentionId == null ? UUID.randomUUID() : intentionId;
        return sendVaultMutationJson(
            "POST",
            "/api/v1/admin/quarantine/recover",
            req,
            resolved.toString(),
            null,
            stepUpProof,
            SystemStatusDto.class
        );
    }

    public CompletableFuture<List<Wave8AdminDataOpsDtos.FiscalYearLockDto>> listFiscalYearsForLocks(UUID companyId) {
        Objects.requireNonNull(companyId, "companyId must not be null");
        return sendGetJsonListLenient(
            "/api/v1/companies/" + companyId + "/fiscal-years",
            Wave8AdminDataOpsDtos.FiscalYearLockDto.class
        );
    }

    public CompletableFuture<List<Wave8AdminDataOpsDtos.AccountingPeriodDto>> listFiscalPeriods(UUID companyId) {
        Objects.requireNonNull(companyId, "companyId must not be null");
        return sendGetJsonListLenient(
            "/api/v1/companies/" + companyId + "/periods",
            Wave8AdminDataOpsDtos.AccountingPeriodDto.class
        );
    }

    public CompletableFuture<VersionedResponse<Wave8AdminDataOpsDtos.AccountingPeriodDto>> lockFiscalPeriod(
        UUID companyId,
        UUID periodId,
        Wave8AdminDataOpsDtos.PatchPeriodStateRequest request,
        String ifMatchEtag,
        UUID intentionId
    ) {
        Objects.requireNonNull(companyId, "companyId must not be null");
        Objects.requireNonNull(periodId, "periodId must not be null");
        Objects.requireNonNull(request, "request must not be null");
        UUID resolved = intentionId == null ? UUID.randomUUID() : intentionId;
        String key = canonicalizer.deriveIdempotencyKey("admin.period.lock", resolved, request);
        return sendMutationJson(
            resolved, "admin.period.lock", "PATCH",
            "/api/v1/companies/" + companyId + "/periods/" + periodId,
            request, key, ifMatchEtag, Wave8AdminDataOpsDtos.AccountingPeriodDto.class
        );
    }

    public CompletableFuture<VersionedResponse<Wave8AdminDataOpsDtos.FiscalYearLockDto>> lockFiscalYear(
        UUID companyId,
        UUID fyId,
        Wave8AdminDataOpsDtos.LockFiscalYearRequest request,
        String ifMatchEtag,
        UUID intentionId
    ) {
        Objects.requireNonNull(companyId, "companyId must not be null");
        Objects.requireNonNull(fyId, "fyId must not be null");
        Objects.requireNonNull(request, "request must not be null");
        UUID resolved = intentionId == null ? UUID.randomUUID() : intentionId;
        String key = canonicalizer.deriveIdempotencyKey("admin.fy.lock", resolved, request);
        return sendMutationJson(
            resolved, "admin.fy.lock", "POST",
            "/api/v1/companies/" + companyId + "/fiscal-years/" + fyId + "/lock",
            request, key, ifMatchEtag, Wave8AdminDataOpsDtos.FiscalYearLockDto.class
        );
    }

    // --- Alt+Y Company Data Operations (Backup / Restore / Split / Repair) ---

    public CompletableFuture<List<Wave8AdminDataOpsDtos.BackupSnapshotDto>> listCompanyBackups(UUID companyId) {
        Objects.requireNonNull(companyId, "companyId must not be null");
        return sendGetJsonListLenient(
            "/api/v1/companies/" + companyId + "/data/backups",
            Wave8AdminDataOpsDtos.BackupSnapshotDto.class
        );
    }

    public CompletableFuture<VersionedResponse<Wave8AdminDataOpsDtos.BackupSnapshotDto>> createCompanyBackup(
        UUID companyId,
        Wave8AdminDataOpsDtos.CreateBackupRequest request,
        UUID intentionId
    ) {
        Objects.requireNonNull(companyId, "companyId must not be null");
        Object body = request == null
            ? new Wave8AdminDataOpsDtos.CreateBackupRequest("Manual Backup", true, null)
            : request;
        UUID resolved = intentionId == null ? UUID.randomUUID() : intentionId;
        String key = canonicalizer.deriveIdempotencyKey("data.backup.create", resolved, body);
        return sendMutationJson(
            resolved, "data.backup.create", "POST",
            "/api/v1/companies/" + companyId + "/data/backups",
            body, key, null, Wave8AdminDataOpsDtos.BackupSnapshotDto.class
        );
    }

    public CompletableFuture<byte[]> downloadCompanyBackup(UUID companyId, UUID backupId) {
        Objects.requireNonNull(companyId, "companyId must not be null");
        Objects.requireNonNull(backupId, "backupId must not be null");
        return streamBinaryGet(
            "/api/v1/companies/" + companyId + "/data/backups/" + backupId + "/download",
            "application/zip, application/octet-stream, application/problem+json"
        );
    }

    public CompletableFuture<VersionedResponse<Wave8AdminDataOpsDtos.RestoreCompanyResultDto>> restoreCompanyBackup(
        UUID companyId,
        Wave8AdminDataOpsDtos.RestoreCompanyRequest request,
        String stepUpProof,
        UUID intentionId
    ) {
        Objects.requireNonNull(companyId, "companyId must not be null");
        Objects.requireNonNull(request, "request must not be null");
        UUID resolved = intentionId == null ? UUID.randomUUID() : intentionId;
        return sendVaultMutationJson(
            "POST",
            "/api/v1/companies/" + companyId + "/data/restore",
            request,
            resolved.toString(),
            null,
            stepUpProof,
            Wave8AdminDataOpsDtos.RestoreCompanyResultDto.class
        );
    }

    public CompletableFuture<VersionedResponse<Wave8AdminDataOpsDtos.SplitJobDto>> previewSplitFiscalYear(
        UUID companyId,
        Wave8AdminDataOpsDtos.SplitPreviewRequest request,
        UUID intentionId
    ) {
        Objects.requireNonNull(companyId, "companyId must not be null");
        Objects.requireNonNull(request, "request must not be null");
        UUID resolved = intentionId == null ? UUID.randomUUID() : intentionId;
        String key = canonicalizer.deriveIdempotencyKey("data.split.preview", resolved, request);
        return sendMutationJson(
            resolved, "data.split.preview", "POST",
            "/api/v1/companies/" + companyId + "/data/split/preview",
            request, key, null, Wave8AdminDataOpsDtos.SplitJobDto.class
        );
    }

    public CompletableFuture<VersionedResponse<Wave8AdminDataOpsDtos.SplitJobDto>> executeSplitFiscalYear(
        UUID companyId,
        Wave8AdminDataOpsDtos.SplitExecuteRequest request,
        String stepUpProof,
        UUID intentionId
    ) {
        Objects.requireNonNull(companyId, "companyId must not be null");
        Objects.requireNonNull(request, "request must not be null");
        UUID resolved = intentionId == null ? UUID.randomUUID() : intentionId;
        return sendVaultMutationJson(
            "POST",
            "/api/v1/companies/" + companyId + "/data/split",
            request,
            resolved.toString(),
            null,
            stepUpProof,
            Wave8AdminDataOpsDtos.SplitJobDto.class
        );
    }

    public CompletableFuture<List<Wave8AdminDataOpsDtos.SplitJobDto>> listSplitJobs(UUID companyId) {
        Objects.requireNonNull(companyId, "companyId must not be null");
        return sendGetJsonListLenient(
            "/api/v1/companies/" + companyId + "/data/splits",
            Wave8AdminDataOpsDtos.SplitJobDto.class
        );
    }

    public CompletableFuture<VersionedResponse<Wave8AdminDataOpsDtos.DataRepairRunDto>> runDataRepair(
        UUID companyId,
        Wave8AdminDataOpsDtos.DataRepairRequest request,
        UUID intentionId
    ) {
        Objects.requireNonNull(companyId, "companyId must not be null");
        Object body = request == null ? new Wave8AdminDataOpsDtos.DataRepairRequest("SAFE_REPAIR") : request;
        UUID resolved = intentionId == null ? UUID.randomUUID() : intentionId;
        String key = canonicalizer.deriveIdempotencyKey("data.repair.run", resolved, body);
        return sendMutationJson(
            resolved, "data.repair.run", "POST",
            "/api/v1/companies/" + companyId + "/data/repair",
            body, key, null, Wave8AdminDataOpsDtos.DataRepairRunDto.class
        );
    }

    public CompletableFuture<List<Wave8AdminDataOpsDtos.DataRepairRunDto>> listDataRepairRuns(UUID companyId) {
        Objects.requireNonNull(companyId, "companyId must not be null");
        return sendGetJsonListLenient(
            "/api/v1/companies/" + companyId + "/data/repairs",
            Wave8AdminDataOpsDtos.DataRepairRunDto.class
        );
    }

    private <T> CompletableFuture<List<T>> sendGetJsonListLenient(String pathAndQuery, Class<T> elementType) {
        return CompletableFuture.supplyAsync(() -> {
            recordOffEdtExecution();
            URI uri = resolvePath(pathAndQuery);
            HttpRequest request = baseRequest(uri, true).GET().build();
            try {
                HttpResponse<String> response = httpClient.send(
                    request,
                    HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8)
                );
                if (response.statusCode() >= 400) {
                    throw parseProblemException(
                        response.statusCode(),
                        response.body(),
                        response.headers().firstValue("ETag").orElse(null)
                    );
                }
                JsonNode root = canonicalizer.wireMapper().readTree(response.body());
                if (root == null || !root.isArray()) {
                    return List.of();
                }
                List<T> items = new ArrayList<>(root.size());
                for (int i = 0; i < root.size(); i++) {
                    items.add(canonicalizer.wireMapper().treeToValue(root.get(i), elementType));
                }
                return List.copyOf(items);
            } catch (InterruptedException ex) {
                Thread.currentThread().interrupt();
                throw new IllegalStateException("Interrupted during API list read.", ex);
            } catch (JacksonException ex) {
                throw new IllegalStateException("Failed to deserialize server JSON list response.", ex);
            } catch (IOException ex) {
                throw new IllegalStateException("Network list read failure: " + ex.getMessage(), ex);
            }
        }, ioExecutor);
    }

    private <T> CompletableFuture<VersionedResponse<T>> sendMultipartUploadJson(
        String path,
        String fileFieldName,
        String fileName,
        String fileContentType,
        byte[] fileBytes,
        Map<String, String> formFields,
        String idempotencyKey,
        String stepUpProof,
        Class<T> responseType
    ) {
        return CompletableFuture.supplyAsync(() -> {
            recordOffEdtExecution();
            URI uri = resolvePath(path);
            String boundary = "----MoneyCraftBoundary" + UUID.randomUUID().toString().replace("-", "");
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            try {
                if (formFields != null) {
                    for (Map.Entry<String, String> entry : formFields.entrySet()) {
                        if (entry.getKey() == null || entry.getValue() == null) {
                            continue;
                        }
                        out.write(("--" + boundary + "\r\n").getBytes(StandardCharsets.UTF_8));
                        out.write(("Content-Disposition: form-data; name=\"" + entry.getKey() + "\"\r\n\r\n")
                            .getBytes(StandardCharsets.UTF_8));
                        out.write(entry.getValue().getBytes(StandardCharsets.UTF_8));
                        out.write("\r\n".getBytes(StandardCharsets.UTF_8));
                    }
                }
                String safeName = fileName.replace("\"", "_");
                out.write(("--" + boundary + "\r\n").getBytes(StandardCharsets.UTF_8));
                out.write(("Content-Disposition: form-data; name=\"" + fileFieldName
                    + "\"; filename=\"" + safeName + "\"\r\n").getBytes(StandardCharsets.UTF_8));
                out.write(("Content-Type: " + fileContentType + "\r\n\r\n").getBytes(StandardCharsets.UTF_8));
                out.write(fileBytes);
                out.write(("\r\n--" + boundary + "--\r\n").getBytes(StandardCharsets.UTF_8));
            } catch (IOException ex) {
                throw new IllegalStateException("Failed building multipart upload payload.", ex);
            }
            HttpRequest.Builder reqBuilder = baseRequest(uri, true)
                .header("Content-Type", "multipart/form-data; boundary=" + boundary);
            if (idempotencyKey != null && !idempotencyKey.isBlank()) {
                reqBuilder.header("Idempotency-Key", idempotencyKey);
            }
            if (stepUpProof != null && !stepUpProof.isBlank()) {
                reqBuilder.header("X-Step-Up-Proof", stepUpProof.trim());
                reqBuilder.header("X-MoneyCraft-StepUp-Token", stepUpProof.trim());
                reqBuilder.header("X-Step-Up-Intent", stepUpProof.trim());
            }
            HttpRequest request = reqBuilder
                .POST(HttpRequest.BodyPublishers.ofByteArray(out.toByteArray()))
                .build();
            return executeJsonVersioned(request, responseType);
        }, ioExecutor);
    }

    @Override
    public void close() {
        unresolvedMutations.clear();
        httpClient.close();
        ioExecutor.close();
    }

    private CompletableFuture<byte[]> sendMutationBytes(
        String method,
        String path,
        Object payload,
        String idempotencyKey,
        String acceptHeader
    ) {
        return CompletableFuture.supplyAsync(() -> {
            recordOffEdtExecution();
            URI uri = resolvePath(path);
            String jsonBody = canonicalizer.writeWireJson(payload == null ? Map.of() : payload);
            HttpRequest.Builder reqBuilder = baseRequest(uri, true)
                .header("Accept", acceptHeader == null || acceptHeader.isBlank()
                    ? "*/*, application/problem+json" : acceptHeader)
                .header("Content-Type", "application/json");
            if (idempotencyKey != null && !idempotencyKey.isBlank()) {
                reqBuilder.header("Idempotency-Key", idempotencyKey);
            }
            HttpRequest request = reqBuilder.method(
                method,
                HttpRequest.BodyPublishers.ofString(jsonBody, StandardCharsets.UTF_8)
            ).build();
            try {
                HttpResponse<InputStream> response = httpClient.send(request, HttpResponse.BodyHandlers.ofInputStream());
                try (InputStream in = response.body()) {
                    byte[] bytes = in.readAllBytes();
                    if (response.statusCode() >= 400) {
                        throw parseProblemException(
                            response.statusCode(),
                            new String(bytes, StandardCharsets.UTF_8),
                            response.headers().firstValue("ETag").orElse(null)
                        );
                    }
                    if (bytes.length == 0) {
                        throw new IllegalStateException("Server binary export response was empty.");
                    }
                    return bytes;
                }
            } catch (InterruptedException ex) {
                Thread.currentThread().interrupt();
                throw new IllegalStateException("Interrupted while streaming binary export.", ex);
            } catch (IOException ex) {
                throw new IllegalStateException("Transport failure while streaming binary export: " + ex.getMessage(), ex);
            }
        }, ioExecutor);
    }

    private <T> CompletableFuture<VersionedResponse<T>> sendMutationJsonTypeRef(
        UUID intentionId,
        String operationCode,
        String method,
        String path,
        Object payload,
        String idempotencyKey,
        String ifMatchEtag,
        TypeReference<T> responseTypeRef
    ) {
        return CompletableFuture.supplyAsync(() -> {
            recordOffEdtExecution();
            URI uri = resolvePath(path);
            String wireJson = canonicalizer.writeWireJson(payload);
            String canonicalSha256 = canonicalizer.sha256Hex(canonicalizer.canonicalizeJson(wireJson));
            MutationIntention intention = new MutationIntention(
                intentionId,
                operationCode,
                method,
                uri,
                idempotencyKey,
                ifMatchEtag,
                wireJson,
                canonicalSha256,
                Instant.now()
            );
            HttpRequest.Builder reqBuilder = baseRequest(intention.requestUri(), true)
                .header("Content-Type", "application/json")
                .header("Idempotency-Key", intention.idempotencyKey());
            if (intention.ifMatchEtag() != null && !intention.ifMatchEtag().isBlank()) {
                reqBuilder.header("If-Match", intention.ifMatchEtag());
            }
            HttpRequest request = reqBuilder.method(
                intention.httpMethod(),
                HttpRequest.BodyPublishers.ofString(intention.wirePayloadJson(), StandardCharsets.UTF_8)
            ).build();
            try {
                HttpResponse<String> response = httpClient.send(
                    request,
                    HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8)
                );
                unresolvedMutations.remove(intention.intentionId());
                if (response.statusCode() >= 400) {
                    throw parseProblemException(
                        response.statusCode(),
                        response.body(),
                        response.headers().firstValue("ETag").orElse(null)
                    );
                }
                T parsed = canonicalizer.wireMapper().readValue(response.body(), responseTypeRef);
                String etag = response.headers().firstValue("ETag").orElse(null);
                return new VersionedResponse<>(parsed, etag, response.statusCode());
            } catch (InterruptedException ex) {
                Thread.currentThread().interrupt();
                unresolvedMutations.put(intention.intentionId(), intention);
                throw new UncertainTransportException(intention, ex);
            } catch (JacksonException ex) {
                unresolvedMutations.remove(intention.intentionId());
                throw new IllegalStateException("Failed to deserialize mutation response.", ex);
            } catch (IOException ex) {
                unresolvedMutations.put(intention.intentionId(), intention);
                throw new UncertainTransportException(intention, ex);
            }
        }, ioExecutor);
    }

    private CompletableFuture<byte[]> streamBinaryGet(String path, String acceptHeader) {
        return CompletableFuture.supplyAsync(() -> {
            recordOffEdtExecution();
            URI uri = resolvePath(path);
            HttpRequest request = baseRequest(uri, true)
                .header("Accept", acceptHeader)
                .GET()
                .build();
            try {
                HttpResponse<InputStream> response = httpClient.send(request, HttpResponse.BodyHandlers.ofInputStream());
                try (InputStream in = response.body()) {
                    byte[] bytes = in.readAllBytes();
                    if (response.statusCode() >= 400) {
                        throw parseProblemException(
                            response.statusCode(),
                            new String(bytes, StandardCharsets.UTF_8),
                            response.headers().firstValue("ETag").orElse(null)
                        );
                    }
                    if (bytes.length == 0) {
                        throw new IllegalStateException("Server binary export response was empty.");
                    }
                    return bytes;
                }
            } catch (InterruptedException ex) {
                Thread.currentThread().interrupt();
                throw new IllegalStateException("Interrupted while streaming binary export.", ex);
            } catch (IOException ex) {
                throw new IllegalStateException("Transport failure while streaming binary export: " + ex.getMessage(), ex);
            }
        }, ioExecutor);
    }

    private CompletableFuture<byte[]> streamPdfPost(String path, Object body, String idempotencyKey) {
        return CompletableFuture.supplyAsync(() -> {
            recordOffEdtExecution();
            URI uri = resolvePath(path);
            String jsonBody = canonicalizer.writeWireJson(body);
            HttpRequest request = baseRequest(uri, true)
                .header("Accept", "application/pdf, application/problem+json")
                .header("Content-Type", "application/json")
                .header("Idempotency-Key", idempotencyKey)
                .POST(HttpRequest.BodyPublishers.ofString(jsonBody, StandardCharsets.UTF_8))
                .build();
            try {
                HttpResponse<InputStream> response = httpClient.send(request, HttpResponse.BodyHandlers.ofInputStream());
                try (InputStream in = response.body()) {
                    byte[] bytes = in.readAllBytes();
                    if (response.statusCode() >= 400) {
                        throw parseProblemException(
                            response.statusCode(),
                            new String(bytes, StandardCharsets.UTF_8),
                            response.headers().firstValue("ETag").orElse(null)
                        );
                    }
                    verifyPdfSignature(bytes);
                    return bytes;
                }
            } catch (InterruptedException ex) {
                Thread.currentThread().interrupt();
                throw new IllegalStateException("Interrupted while streaming PDF output.", ex);
            } catch (IOException ex) {
                throw new IllegalStateException("Transport failure while streaming PDF output: " + ex.getMessage(), ex);
            }
        }, ioExecutor);
    }

    private <T> CompletableFuture<VersionedResponse<T>> sendGetVersioned(String path, Class<T> responseType) {
        return CompletableFuture.supplyAsync(() -> {
            recordOffEdtExecution();
            URI uri = resolvePath(path);
            HttpRequest req = baseRequest(uri, true).GET().build();
            return executeJsonVersioned(req, responseType);
        }, ioExecutor);
    }

    private CompletableFuture<Void> sendDelete(String path) {
        return sendDeleteWithHeaders(path, null, null);
    }

    private CompletableFuture<Void> sendDeleteWithHeaders(
        String path,
        String idempotencyKey,
        String ifMatchEtag
    ) {
        return CompletableFuture.supplyAsync(() -> {
            recordOffEdtExecution();
            URI uri = resolvePath(path);
            HttpRequest.Builder builder = baseRequest(uri, true);
            if (idempotencyKey != null && !idempotencyKey.isBlank()) {
                builder.header("Idempotency-Key", idempotencyKey);
            }
            if (ifMatchEtag != null && !ifMatchEtag.isBlank()) {
                builder.header("If-Match", ifMatchEtag);
            }
            HttpRequest request = builder.DELETE().build();
            try {
                HttpResponse<String> response = httpClient.send(
                    request,
                    HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8)
                );
                if (response.statusCode() >= 400) {
                    throw parseProblemException(
                        response.statusCode(),
                        response.body(),
                        response.headers().firstValue("ETag").orElse(null)
                    );
                }
                return null;
            } catch (InterruptedException ex) {
                Thread.currentThread().interrupt();
                throw new IllegalStateException("Interrupted during API delete.", ex);
            } catch (IOException ex) {
                throw new IllegalStateException("Network delete failure: " + ex.getMessage(), ex);
            }
        }, ioExecutor);
    }

    private <T> CompletableFuture<T> sendGetJson(
        String pathAndQuery,
        boolean authenticated,
        TypeReference<T> typeReference
    ) {
        return CompletableFuture.supplyAsync(() -> {
            recordOffEdtExecution();
            URI uri = resolvePath(pathAndQuery);
            HttpRequest request = baseRequest(uri, authenticated).GET().build();
            try {
                HttpResponse<String> response = httpClient.send(
                    request,
                    HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8)
                );
                if (response.statusCode() >= 400) {
                    throw parseProblemException(
                        response.statusCode(),
                        response.body(),
                        response.headers().firstValue("ETag").orElse(null)
                    );
                }
                return canonicalizer.wireMapper().readValue(response.body(), typeReference);
            } catch (InterruptedException ex) {
                Thread.currentThread().interrupt();
                throw new IllegalStateException("Interrupted during API read.", ex);
            } catch (JacksonException ex) {
                throw new IllegalStateException("Failed to deserialize server JSON response.", ex);
            } catch (IOException ex) {
                throw new IllegalStateException("Network read failure: " + ex.getMessage(), ex);
            }
        }, ioExecutor);
    }

    private <T> CompletableFuture<VersionedResponse<T>> sendMutationJson(
        UUID intentionId,
        String operationCode,
        String method,
        String path,
        Object payload,
        String idempotencyKey,
        String ifMatchEtag,
        Class<T> responseType
    ) {
        return CompletableFuture.supplyAsync(() -> {
            recordOffEdtExecution();
            URI uri = resolvePath(path);
            String wireJson = canonicalizer.writeWireJson(payload);
            String canonicalSha256 = canonicalizer.sha256Hex(canonicalizer.canonicalizeJson(wireJson));
            MutationIntention intention = new MutationIntention(
                intentionId,
                operationCode,
                method,
                uri,
                idempotencyKey,
                ifMatchEtag,
                wireJson,
                canonicalSha256,
                Instant.now()
            );
            return executeMutationIntention(intention, responseType);
        }, ioExecutor);
    }

    private <T> VersionedResponse<T> executeMutationIntention(MutationIntention intention, Class<T> responseType) {
        HttpRequest.Builder reqBuilder = baseRequest(intention.requestUri(), true)
            .header("Content-Type", "application/json")
            .header("Idempotency-Key", intention.idempotencyKey());
        if (intention.ifMatchEtag() != null && !intention.ifMatchEtag().isBlank()) {
            reqBuilder.header("If-Match", intention.ifMatchEtag());
        }
        HttpRequest.BodyPublisher publisher = HttpRequest.BodyPublishers.ofString(
            intention.wirePayloadJson(),
            StandardCharsets.UTF_8
        );
        HttpRequest request = reqBuilder.method(intention.httpMethod(), publisher).build();
        try {
            HttpResponse<String> response = httpClient.send(
                request,
                HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8)
            );
            unresolvedMutations.remove(intention.intentionId());
            if (response.statusCode() >= 400) {
                throw parseProblemException(
                    response.statusCode(),
                    response.body(),
                    response.headers().firstValue("ETag").orElse(null)
                );
            }
            T parsed = canonicalizer.wireMapper().readValue(response.body(), responseType);
            String etag = response.headers().firstValue("ETag").orElse(null);
            return new VersionedResponse<>(parsed, etag, response.statusCode());
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            unresolvedMutations.put(intention.intentionId(), intention);
            throw new UncertainTransportException(intention, ex);
        } catch (JacksonException ex) {
            unresolvedMutations.remove(intention.intentionId());
            throw new IllegalStateException("Failed to deserialize mutation response.", ex);
        } catch (IOException ex) {
            unresolvedMutations.put(intention.intentionId(), intention);
            throw new UncertainTransportException(intention, ex);
        }
    }

    private <T> VersionedResponse<T> executeJsonVersioned(HttpRequest request, Class<T> responseType) {
        try {
            HttpResponse<String> response = httpClient.send(
                request,
                HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8)
            );
            if (response.statusCode() >= 400) {
                throw parseProblemException(
                    response.statusCode(),
                    response.body(),
                    response.headers().firstValue("ETag").orElse(null)
                );
            }
            T parsed = canonicalizer.wireMapper().readValue(response.body(), responseType);
            String etag = response.headers().firstValue("ETag").orElse(null);
            return new VersionedResponse<>(parsed, etag, response.statusCode());
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Interrupted during API read.", ex);
        } catch (JacksonException ex) {
            throw new IllegalStateException("Failed to deserialize server JSON response.", ex);
        } catch (IOException ex) {
            throw new IllegalStateException("Network read failure: " + ex.getMessage(), ex);
        }
    }

    private HttpRequest.Builder baseRequest(URI uri, boolean authenticated) {
        HttpRequest.Builder builder = HttpRequest.newBuilder(uri)
            .timeout(config.requestTimeout())
            .header("Accept", "application/json, application/problem+json")
            .header("X-MoneyCraft-Client-Profile", "SWING_PERSONAL_V1");
        if (authenticated) {
            String token = accessTokenSupplier.get()
                .filter(val -> !val.isBlank())
                .filter(val -> !PlatformSecretStoreCredentialVault.REFRESH_REQUIRED_SENTINEL.equals(val))
                .orElseThrow(() -> new ApiProblemException(
                    401,
                    "MC-AUTH-REQUIRED",
                    "MC-AUTH-REQUIRED",
                    "Authentication Required",
                    "Sign in via the external system browser PKCE flow before invoking protected endpoints.",
                    Map.of()
                ));
            if (config.rejectServiceApiKeys() && token.startsWith("mc_sk_")) {
                throw new IllegalStateException(
                    "SWG-002 violation: interactive Swing personal client must not borrow a service API key."
                );
            }
            builder.header("Authorization", "Bearer " + token);
        }
        return builder;
    }

    private ApiProblemException parseProblemException(int statusCode, String rawBody, String responseEtagHeader) {
        if (rawBody == null || rawBody.isBlank()) {
            return new ApiProblemException(
                statusCode, null, null, "HTTP " + statusCode, "", Map.of(), null, responseEtagHeader, List.of()
            );
        }
        try {
            JsonNode root = canonicalizer.wireMapper().readTree(rawBody);
            String code = textOrNull(root, "code");
            String errorCode = textOrNull(root, "errorCode");
            String title = textOrNull(root, "title");
            String detail = textOrNull(root, "detail");
            Map<String, String> fieldErrors = new LinkedHashMap<>();
            JsonNode fieldsNode = root.get("fieldErrors");
            if (fieldsNode != null && fieldsNode.isObject()) {
                for (Map.Entry<String, JsonNode> entry : fieldsNode.properties()) {
                    fieldErrors.put(entry.getKey(), entry.getValue().asString(""));
                }
            }
            String conflictServerEtag = responseEtagHeader;
            UiPreferencesEnvelopeDto conflictEnvelope = null;
            List<String> conflictingFields = new ArrayList<>();

            JsonNode conflictingNode = root.get("conflictingFields");
            if (conflictingNode != null && conflictingNode.isArray()) {
                for (int i = 0; i < conflictingNode.size(); i++) {
                    String f = conflictingNode.get(i).asString(null);
                    if (f != null && !f.isBlank()) {
                        conflictingFields.add(f);
                    }
                }
            }

            JsonNode currentNode = root.get("current");
            if (currentNode != null && currentNode.isObject()) {
                String currentEtag = textOrNull(currentNode, "etag");
                if (currentEtag != null && !currentEtag.isBlank()) {
                    conflictServerEtag = currentEtag;
                }
                conflictEnvelope = tryParsePreferenceEnvelope(
                    currentNode.get("preferences"),
                    textOrNull(currentNode, "revision"),
                    textOrNull(currentNode, "subjectScope")
                );
            }
            if (conflictEnvelope == null) {
                String serverEtag = textOrNull(root, "serverEtag");
                if (serverEtag != null && !serverEtag.isBlank()) {
                    conflictServerEtag = serverEtag;
                }
                conflictEnvelope = tryParsePreferenceEnvelope(
                    root.get("serverCurrent"),
                    textOrNull(root, "serverRevision"),
                    textOrNull(root, "subjectScope")
                );
            }
            ApiProblemException ex = new ApiProblemException(
                statusCode,
                code,
                errorCode,
                title,
                detail,
                fieldErrors,
                conflictEnvelope,
                conflictServerEtag,
                conflictingFields
            );
            notifyQuarantineIfApplicable(ex);
            return ex;
        } catch (JacksonException ignored) {
            ApiProblemException ex = new ApiProblemException(
                statusCode, null, null, "HTTP " + statusCode, rawBody, Map.of(), null, responseEtagHeader, List.of()
            );
            notifyQuarantineIfApplicable(ex);
            return ex;
        }
    }

    private void notifyQuarantineIfApplicable(ApiProblemException ex) {
        Consumer<ApiProblemException> listener = this.quarantineListener;
        if (listener != null && ex != null && ex.isQuarantined()) {
            SwingUtilities.invokeLater(() -> listener.accept(ex));
        }
    }

    private UiPreferencesEnvelopeDto tryParsePreferenceEnvelope(
        JsonNode prefsNode,
        String revision,
        String subjectScope
    ) {
        if (prefsNode == null || prefsNode.isNull() || revision == null || subjectScope == null) {
            return null;
        }
        try {
            UiPreferencesV2Dto prefs = canonicalizer.wireMapper().treeToValue(prefsNode, UiPreferencesV2Dto.class);
            if (prefs == null) {
                return null;
            }
            return new UiPreferencesEnvelopeDto(prefs, revision, subjectScope);
        } catch (Exception ignored) {
            return null;
        }
    }

    private static String textOrNull(JsonNode node, String field) {
        JsonNode child = node.get(field);
        if (child == null || child.isNull()) {
            return null;
        }
        return child.asString(null);
    }

    private static void verifyPdfSignature(byte[] bytes) {
        if (bytes == null || bytes.length < PDF_MAGIC.length) {
            throw new IllegalStateException("Server PDF response was empty or truncated.");
        }
        for (int i = 0; i < PDF_MAGIC.length; i++) {
            if (bytes[i] != PDF_MAGIC[i]) {
                throw new IllegalStateException("Server response did not contain a valid %PDF- document header.");
            }
        }
    }

    private URI resolvePath(String pathAndQuery) {
        String base = config.baseApiUri().toString();
        if (base.endsWith("/")) {
            base = base.substring(0, base.length() - 1);
        }
        String suffix = pathAndQuery.startsWith("/") ? pathAndQuery : "/" + pathAndQuery;
        return URI.create(base + suffix);
    }

    private static String buildPathWithQuery(String path, Map<String, String> params) {
        if (params.isEmpty()) {
            return path;
        }
        StringBuilder sb = new StringBuilder(path).append('?');
        boolean first = true;
        for (Map.Entry<String, String> entry : params.entrySet()) {
            if (!first) {
                sb.append('&');
            }
            first = false;
            sb.append(URLEncoder.encode(entry.getKey(), StandardCharsets.UTF_8))
                .append('=')
                .append(URLEncoder.encode(entry.getValue(), StandardCharsets.UTF_8));
        }
        return sb.toString();
    }

    private void recordOffEdtExecution() {
        boolean onEdt = SwingUtilities.isEventDispatchThread();
        lastCallExecutedOffEdt.set(!onEdt);
        if (onEdt) {
            throw new IllegalStateException("ND-S01 / SWG-001 violation: network I/O must never run on the Swing EDT.");
        }
    }
}
