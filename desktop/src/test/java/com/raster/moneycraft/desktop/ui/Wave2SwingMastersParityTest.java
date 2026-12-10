package com.raster.moneycraft.desktop.ui;

import com.raster.moneycraft.desktop.auth.AdmittedNativeIssuerProfile;
import com.raster.moneycraft.desktop.auth.HostNativeIssuerFactory;
import com.raster.moneycraft.desktop.auth.InMemoryAccessTokenHolder;
import com.raster.moneycraft.desktop.auth.NativePkceAuthClient;
import com.raster.moneycraft.desktop.auth.PlatformSecretStoreCredentialVault;
import com.raster.moneycraft.desktop.client.ContextEpochGuard;
import com.raster.moneycraft.desktop.client.DesktopApiClient;
import com.raster.moneycraft.desktop.client.DesktopClientConfig;
import com.raster.moneycraft.desktop.client.DesktopSessionCoordinator;
import com.raster.moneycraft.desktop.client.VersionedResponse;
import com.raster.moneycraft.desktop.client.dto.CompanyDto;
import com.raster.moneycraft.desktop.client.dto.MasterDtos;
import com.raster.moneycraft.desktop.client.dto.VoucherSummaryDto;
import com.raster.moneycraft.desktop.device.PrintAttemptLedger;
import com.raster.moneycraft.desktop.device.ScaleAndBarcodeCaptureManager;
import com.raster.moneycraft.desktop.help.ContextualHelpCatalog;
import com.raster.moneycraft.desktop.keyboard.DesktopCommandRegistry;
import com.raster.moneycraft.desktop.preferences.DesktopPreferencesManager;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.awt.event.ActionEvent;
import java.awt.event.FocusEvent;
import java.awt.event.InputEvent;
import java.awt.event.KeyEvent;
import java.io.IOException;
import java.io.OutputStream;
import java.math.BigDecimal;
import java.net.InetSocketAddress;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.security.SecureRandom;
import java.time.Instant;
import java.time.LocalDate;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.BooleanSupplier;
import javax.swing.Action;
import javax.swing.InputMap;
import javax.swing.JComponent;
import javax.swing.KeyStroke;
import javax.swing.SwingUtilities;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Deterministic Wave 2 Java 25 Swing Desktop Masters, Shortcuts &amp; Edit Log Parity Verification
 * Suite proving all 9 Wave 2 Swing gaps ({@code GAP-W2-SWG-001} through {@code GAP-W2-SWG-009})
 * over a real loopback HTTP server with exact wire payload, header, verb, and UI assertions.
 */
final class Wave2SwingMastersParityTest {

    private static final JsonMapper JSON = JsonMapper.builder().build();

    private static final UUID COMPANY_ID = UUID.fromString("aaaaaaaa-1111-4111-8111-111111111100");
    private static final UUID GROUP_CURRENT_ASSETS = UUID.fromString("11111111-1111-4111-8111-111111111101");
    private static final UUID GROUP_SUNDRY_DEBTORS = UUID.fromString("11111111-1111-4111-8111-111111111102");
    private static final UUID LEDGER_ACME_ID = UUID.fromString("22222222-2222-4222-8222-222222222201");
    private static final UUID LEDGER_IN_USE_ID = UUID.fromString("22222222-2222-4222-8222-222222222202");
    private static final UUID CURRENCY_USD_ID = UUID.fromString("33333333-3333-4333-8333-333333333301");
    private static final UUID FOREX_RATE_ID = UUID.fromString("33333333-3333-4333-8333-333333333302");
    private static final UUID COST_CAT_PRIMARY_ID = UUID.fromString("44444444-4444-4444-8444-444444444401");
    private static final UUID COST_CENTRE_HQ_ID = UUID.fromString("44444444-4444-4444-8444-444444444402");
    private static final UUID VOUCHER_TYPE_SALES_ID = UUID.fromString("55555555-5555-4555-8555-555555555501");
    private static final UUID VOUCHER_TYPE_CUSTOM_ID = UUID.fromString("55555555-5555-4555-8555-555555555502");
    private static final UUID UOM_NOS_ID = UUID.fromString("66666666-6666-4666-8666-666666666601");
    private static final UUID UOM_BOX_ID = UUID.fromString("66666666-6666-4666-8666-666666666602");
    private static final UUID GODOWN_MAIN_ID = UUID.fromString("77777777-7777-4777-8777-777777777701");
    private static final UUID GODOWN_SOUTH_ID = UUID.fromString("77777777-7777-4777-8777-777777777702");
    private static final UUID STOCK_GROUP_FG_ID = UUID.fromString("88888888-8888-4888-8888-888888888801");
    private static final UUID STOCK_CAT_STD_ID = UUID.fromString("88888888-8888-4888-8888-888888888802");
    private static final UUID STOCK_ITEM_FINISHED_ID = UUID.fromString("99999999-9999-4999-8999-999999999901");
    private static final UUID STOCK_ITEM_COMP_ID = UUID.fromString("99999999-9999-4999-8999-999999999902");
    private static final UUID PRICE_LIST_ID = UUID.fromString("aaaaaaaa-2222-4222-8222-222222222201");
    private static final UUID BOM_ID = UUID.fromString("aaaaaaaa-3333-4333-8333-333333333301");
    private static final UUID GST_REG_ID = UUID.fromString("aaaaaaaa-4444-4444-8444-444444444401");
    private static final UUID TDS_NATURE_ID = UUID.fromString("aaaaaaaa-5555-4555-8555-555555555501");

    @TempDir
    Path tempDir;

    private record CapturedRequest(
        String method,
        String path,
        String query,
        String ifMatch,
        String body
    ) {
        JsonNode jsonBody() {
            if (body == null || body.isBlank()) {
                return JSON.nullNode();
            }
            return JSON.readTree(body);
        }
    }

    private final class MockWave2Server implements AutoCloseable {
        final HttpServer server;
        final List<CapturedRequest> requests = new CopyOnWriteArrayList<>();
        final AtomicBoolean returnEmptyLists = new AtomicBoolean(false);
        final AtomicBoolean forceLedgerPost422 = new AtomicBoolean(false);
        final AtomicBoolean forceInlineConflict409 = new AtomicBoolean(false);
        final AtomicReference<String> ledgerAcmeName = new AtomicReference<>("Acme Pharma");
        final AtomicInteger ledgerAcmeVersion = new AtomicInteger(1);
        final AtomicBoolean ledgerAcmeDeleted = new AtomicBoolean(false);

        MockWave2Server() throws IOException {
            this.server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
            this.server.createContext("/api/v1/", this::handle);
            this.server.start();
        }

        URI baseUri() {
            return URI.create("http://127.0.0.1:" + server.getAddress().getPort());
        }

        List<CapturedRequest> findRequests(String method, String pathSuffix) {
            return requests.stream()
                .filter(r -> method.equals(r.method()) && r.path().endsWith(pathSuffix))
                .toList();
        }

        private void handle(HttpExchange ex) throws IOException {
            String method = ex.getRequestMethod();
            String path = ex.getRequestURI().getPath();
            String query = ex.getRequestURI().getRawQuery();
            String ifMatch = ex.getRequestHeaders().getFirst("If-Match");
            String body = new String(ex.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
            requests.add(new CapturedRequest(method, path, query == null ? "" : query, ifMatch, body));

            int status = 200;
            String etag = "\"v1\"";
            String responseJson = "{}";

            if ("DELETE".equals(method)) {
                if (path.endsWith("/ledgers/" + LEDGER_IN_USE_ID)) {
                    status = 409;
                    responseJson = "{\"title\":\"Conflict\",\"detail\":\"Cannot delete ledger in use by posted vouchers\"}";
                } else {
                    if (path.endsWith("/ledgers/" + LEDGER_ACME_ID)) {
                        ledgerAcmeDeleted.set(true);
                    }
                    status = 204;
                    responseJson = "";
                }
            } else if (path.endsWith("/account-groups") && "GET".equals(method)) {
                responseJson = returnEmptyLists.get()
                    ? "{\"items\":[],\"nextCursor\":null,\"hasMore\":false}"
                    : """
                        {"items":[
                         {"id":"%s","name":"Current Assets","aliasCode":"CA","parentGroupId":null,"parentGroupName":null,
                          "nature":"ASSETS","isSystemGroup":true,"behavesLikeSubledger":false,"netDebitCreditForReporting":true,
                          "usedForCalculation":false,"affectsGrossProfit":false,"versionNo":1},
                         {"id":"%s","name":"Sundry Debtors","aliasCode":"SD","parentGroupId":"%s","parentGroupName":"Current Assets",
                          "nature":"ASSETS","isSystemGroup":true,"behavesLikeSubledger":false,"netDebitCreditForReporting":true,
                          "usedForCalculation":false,"affectsGrossProfit":false,"versionNo":1}],
                         "nextCursor":null,"hasMore":false}
                        """.formatted(GROUP_CURRENT_ASSETS, GROUP_SUNDRY_DEBTORS, GROUP_CURRENT_ASSETS);
            } else if (path.endsWith("/account-groups") && "POST".equals(method)) {
                if (forceInlineConflict409.get()) {
                    status = 409;
                    responseJson = "{\"title\":\"Conflict\",\"detail\":\"Duplicate account group name already exists\"}";
                } else {
                    JsonNode req = JSON.readTree(body);
                    status = 201;
                    responseJson = """
                        {"id":"%s","name":"%s","aliasCode":"%s","parentGroupId":"%s","parentGroupName":"Current Assets",
                         "nature":"%s","isSystemGroup":false,"behavesLikeSubledger":%s,"netDebitCreditForReporting":%s,
                         "usedForCalculation":false,"affectsGrossProfit":%s,"versionNo":1}
                        """.formatted(
                        UUID.randomUUID(),
                        req.path("name").asText("New Group"),
                        req.path("aliasCode").asText("NG"),
                        req.path("parentGroupId").asText(GROUP_CURRENT_ASSETS.toString()),
                        req.path("nature").asText("ASSETS"),
                        req.path("behavesLikeSubledger").asBoolean(false),
                        req.path("netDebitCreditForReporting").asBoolean(true),
                        req.path("affectsGrossProfit").asBoolean(false)
                    );
                }
            } else if (path.contains("/account-groups/") && "GET".equals(method)) {
                responseJson = """
                    {"id":"%s","name":"Sundry Debtors","aliasCode":"SD","parentGroupId":"%s","parentGroupName":"Current Assets",
                     "nature":"ASSETS","isSystemGroup":false,"behavesLikeSubledger":false,"netDebitCreditForReporting":true,
                     "usedForCalculation":true,"methodToAllocatePurchase":"APPROPRIATE_BY_VALUE","scheduleIiiLineCode":"CA-TR",
                     "affectsGrossProfit":false,"sortOrder":42,"versionNo":1}
                    """.formatted(GROUP_SUNDRY_DEBTORS, GROUP_CURRENT_ASSETS);
            } else if (path.contains("/account-groups/") && "PUT".equals(method)) {
                JsonNode req = JSON.readTree(body);
                etag = "\"v2\"";
                responseJson = """
                    {"id":"%s","name":"%s","aliasCode":"%s","parentGroupId":"%s","parentGroupName":"Current Assets",
                     "nature":"%s","isSystemGroup":false,"versionNo":2}
                    """.formatted(
                    GROUP_SUNDRY_DEBTORS,
                    req.path("name").asText("Altered Group"),
                    req.path("aliasCode").asText("AG"),
                    GROUP_CURRENT_ASSETS,
                    req.path("nature").asText("ASSETS")
                );
            } else if (path.endsWith("/ledgers/" + LEDGER_ACME_ID) && "GET".equals(method)) {
                int ver = ledgerAcmeVersion.get();
                etag = "\"v" + ver + "\"";
                responseJson = """
                    {"id":"%s","name":"%s","aliasCode":"ACME","groupId":"%s","groupName":"Sundry Debtors",
                     "openingBalance":"25000.00","openingSide":"DR","currencyCode":"INR",
                     "maintainBillByBill":true,"defaultCreditPeriodDays":30,"costCentresApplicable":false,
                     "cessRatePct":"1.50","appropriationBasis":"BY_VALUE","roundingMethod":"NORMAL",
                     "roundingLimit":"1.00","mailingName":"Acme Mailing","mailingAddress":"Chennai",
                     "msmeRegistrationType":"SMALL","lowerTdsApplicable":true,"lowerTdsCertificateNo":"CERT-197",
                     "lowerTdsRatePct":"2.00","lowerTdsValidFrom":"2026-04-01","lowerTdsValidTo":"2027-03-31",
                     "bankDetails":{"accountHolder":"Acme Pharma","accountNumber":"XXXX1234","ifscCode":"HDFC0001234",
                     "bankName":"HDFC","branch":"Anna Nagar","upiId":"acme@hdfcbank"},"active":true,"versionNo":%d}
                    """.formatted(LEDGER_ACME_ID, ledgerAcmeName.get(), GROUP_SUNDRY_DEBTORS, ver);
            } else if (path.endsWith("/ledgers/" + LEDGER_ACME_ID) && "PUT".equals(method)) {
                JsonNode req = JSON.readTree(body);
                String newName = req.path("name").asText(ledgerAcmeName.get());
                ledgerAcmeName.set(newName);
                int ver = ledgerAcmeVersion.incrementAndGet();
                etag = "\"v" + ver + "\"";
                responseJson = """
                    {"id":"%s","name":"%s","aliasCode":"%s","groupId":"%s","groupName":"Sundry Debtors",
                     "openingBalance":"%s","openingSide":"%s","currencyCode":"INR","active":true,"versionNo":%d}
                    """.formatted(
                    LEDGER_ACME_ID,
                    newName,
                    req.path("aliasCode").asText("ACME"),
                    req.path("groupId").asText(GROUP_SUNDRY_DEBTORS.toString()),
                    req.path("openingBalance").asText("25000.00"),
                    req.path("openingSide").asText("DR"),
                    ver
                );
            } else if (path.endsWith("/ledgers") && "GET".equals(method)) {
                if (returnEmptyLists.get()) {
                    responseJson = "{\"items\":[],\"nextCursor\":null,\"hasMore\":false}";
                } else {
                    String acmeJson = ledgerAcmeDeleted.get()
                        ? ""
                        : """
                            {"id":"%s","name":"%s","aliasCode":"ACME","groupId":"%s","groupName":"Sundry Debtors",
                             "openingBalance":"25000.00","openingSide":"DR","currencyCode":"INR",
                             "bankDetails":{"accountHolder":"Acme Pharma","accountNumber":"XXXX1234","ifscCode":"HDFC0001234",
                             "bankName":"HDFC","branch":"Anna Nagar","upiId":"acme@hdfcbank"},"active":true,"versionNo":%d},
                            """.formatted(LEDGER_ACME_ID, ledgerAcmeName.get(), GROUP_SUNDRY_DEBTORS, ledgerAcmeVersion.get());
                    responseJson = """
                        {"items":[%s
                         {"id":"%s","name":"Posted Sales Ledger","aliasCode":"PSL","groupId":"%s","groupName":"Sundry Debtors",
                          "openingBalance":"5000.00","openingSide":"CR","currencyCode":"INR","active":true,"versionNo":2}],
                         "nextCursor":null,"hasMore":false}
                        """.formatted(acmeJson, LEDGER_IN_USE_ID, GROUP_SUNDRY_DEBTORS);
                }
            } else if (path.endsWith("/ledgers") && "POST".equals(method)) {
                if (forceLedgerPost422.get()) {
                    status = 422;
                    responseJson = "{\"title\":\"Validation Error\",\"detail\":\"Invalid GSTIN checksum on ledger\"}";
                } else if (forceInlineConflict409.get()) {
                    status = 409;
                    responseJson = "{\"title\":\"Conflict\",\"detail\":\"Duplicate ledger name exists\"}";
                } else {
                    JsonNode req = JSON.readTree(body);
                    status = 201;
                    responseJson = """
                        {"id":"%s","name":"%s","aliasCode":"%s","groupId":"%s","groupName":"Sundry Debtors",
                         "openingBalance":"%s","openingSide":"%s","currencyCode":"INR","active":true,"versionNo":1}
                        """.formatted(
                        UUID.randomUUID(),
                        req.path("name").asText("New Ledger"),
                        req.path("aliasCode").asText("NL"),
                        req.path("groupId").asText(GROUP_SUNDRY_DEBTORS.toString()),
                        req.path("openingBalance").asText("0.00"),
                        req.path("openingSide").asText("DR")
                    );
                }
            } else if (path.endsWith("/currencies") && "GET".equals(method)) {
                responseJson = returnEmptyLists.get()
                    ? "[]"
                    : """
                        [{"id":"%s","isoCode":"USD","symbol":"$","formalName":"US Dollar","decimalPlaces":2,
                          "decimalSymbol":"Cents","isBaseCurrency":false,"active":true,"versionNo":1}]
                        """.formatted(CURRENCY_USD_ID);
            } else if (path.endsWith("/currencies") && "POST".equals(method)) {
                JsonNode req = JSON.readTree(body);
                status = 201;
                responseJson = """
                    {"id":"%s","isoCode":"%s","symbol":"%s","formalName":"%s","decimalPlaces":%d,
                     "decimalSymbol":"Cents","isBaseCurrency":false,"active":true,"versionNo":1}
                    """.formatted(
                    UUID.randomUUID(),
                    req.path("isoCode").asText("EUR"),
                    req.path("symbol").asText("\u20AC"),
                    req.path("formalName").asText("Euro"),
                    req.path("decimalPlaces").asInt(2)
                );
            } else if (path.contains("/currencies/") && path.endsWith("/rates") && "GET".equals(method)) {
                responseJson = returnEmptyLists.get()
                    ? "[]"
                    : """
                        [{"id":"%s","currencyId":"%s","isoCode":"USD","effectiveDate":"2026-04-10",
                          "standardRate":"84.100000","sellingRate":"84.400000","buyingRate":"83.900000","versionNo":1}]
                        """.formatted(FOREX_RATE_ID, CURRENCY_USD_ID);
            } else if (path.contains("/currencies/") && path.endsWith("/rates") && "POST".equals(method)) {
                JsonNode req = JSON.readTree(body);
                status = 201;
                responseJson = """
                    {"id":"%s","currencyId":"%s","isoCode":"USD","effectiveDate":"%s",
                     "standardRate":"%s","sellingRate":"%s","buyingRate":"%s","versionNo":1}
                    """.formatted(
                    UUID.randomUUID(),
                    CURRENCY_USD_ID,
                    req.path("effectiveDate").asText("2026-04-15"),
                    req.path("standardRate").asText("84.50"),
                    req.path("sellingRate").asText("84.80"),
                    req.path("buyingRate").asText("84.20")
                );
            } else if (path.contains("/currencies/") && !path.endsWith("/rates") && "GET".equals(method)) {
                responseJson = """
                    {"id":"%s","isoCode":"GBP","symbol":"\u00A3","formalName":"British Pound","decimalPlaces":2,
                     "decimalSymbol":"Pence","showAmountInMillions":false,"suffixSymbolToAmount":true,
                     "addSpaceBetweenAmountAndSymbol":false,"isBaseCurrency":false,"active":true,"versionNo":1}
                    """.formatted(CURRENCY_USD_ID);
            } else if (path.contains("/currencies/") && "PUT".equals(method)) {
                etag = "\"v2\"";
                responseJson = """
                    {"id":"%s","isoCode":"USD","symbol":"$","formalName":"United States Dollar","decimalPlaces":2,
                     "decimalSymbol":"Cents","isBaseCurrency":false,"active":true,"versionNo":2}
                    """.formatted(CURRENCY_USD_ID);
            } else if (path.endsWith("/cost-categories") && "GET".equals(method)) {
                responseJson = returnEmptyLists.get()
                    ? "[]"
                    : """
                        [{"id":"%s","name":"Primary Cost Category","allocateRevenueItems":true,
                          "allocateNonRevenueItems":false,"isPrimaryCategory":true,"active":true,"versionNo":1}]
                        """.formatted(COST_CAT_PRIMARY_ID);
            } else if (path.endsWith("/cost-categories") && "POST".equals(method)) {
                JsonNode req = JSON.readTree(body);
                status = 201;
                responseJson = """
                    {"id":"%s","name":"%s","allocateRevenueItems":%s,"allocateNonRevenueItems":%s,
                     "isPrimaryCategory":false,"active":true,"versionNo":1}
                    """.formatted(
                    UUID.randomUUID(),
                    req.path("name").asText("Branches"),
                    req.path("allocateRevenueItems").asBoolean(true),
                    req.path("allocateNonRevenueItems").asBoolean(false)
                );
            } else if (path.contains("/cost-categories/") && ("GET".equals(method) || "PUT".equals(method))) {
                etag = "\"v2\"";
                responseJson = """
                    {"id":"%s","name":"Branches Updated","allocateRevenueItems":true,
                     "allocateNonRevenueItems":true,"isPrimaryCategory":false,"active":true,"versionNo":2}
                    """.formatted(COST_CAT_PRIMARY_ID);
            } else if (path.endsWith("/cost-centres") && "GET".equals(method)) {
                responseJson = returnEmptyLists.get()
                    ? "[]"
                    : """
                        [{"id":"%s","categoryId":"%s","categoryName":"Primary Cost Category",
                          "parentCostCentreId":null,"name":"Head Office","aliasCode":"HO","active":true,"versionNo":1}]
                        """.formatted(COST_CENTRE_HQ_ID, COST_CAT_PRIMARY_ID);
            } else if (path.endsWith("/cost-centres") && "POST".equals(method)) {
                JsonNode req = JSON.readTree(body);
                status = 201;
                responseJson = """
                    {"id":"%s","categoryId":"%s","categoryName":"Primary Cost Category",
                     "parentCostCentreId":null,"name":"%s","aliasCode":"%s","active":true,"versionNo":1}
                    """.formatted(
                    UUID.randomUUID(),
                    req.path("categoryId").asText(COST_CAT_PRIMARY_ID.toString()),
                    req.path("name").asText("South Division"),
                    req.path("aliasCode").asText("SD")
                );
            } else if (path.contains("/cost-centres/") && "PUT".equals(method)) {
                etag = "\"v2\"";
                responseJson = """
                    {"id":"%s","categoryId":"%s","categoryName":"Primary Cost Category",
                     "parentCostCentreId":null,"name":"Head Office Altered","aliasCode":"HOA","active":true,"versionNo":2}
                    """.formatted(COST_CENTRE_HQ_ID, COST_CAT_PRIMARY_ID);
            } else if (path.contains("/voucher-types/") && path.endsWith("/number-series")) {
                if ("PUT".equals(method)) {
                    JsonNode req = JSON.readTree(body);
                    String prefix = req.path("prefix").asText("");
                    String suffix = req.path("suffix").asText("");
                    int width = req.path("minWidth").asInt(4);
                    long start = req.path("startingNumber").asLong(1);
                    String num = String.format("%0" + Math.max(1, width) + "d", start);
                    etag = "\"v2\"";
                    responseJson = """
                        {"id":"%s","voucherTypeId":"%s","seriesName":"%s","prefix":"%s","suffix":"%s",
                         "startingNumber":%d,"nextNumber":%d,"minWidth":%d,"prefillWithZero":%s,
                         "restartPeriodicity":"%s","previewExample":"%s","versionNo":2}
                        """.formatted(
                        UUID.randomUUID(),
                        VOUCHER_TYPE_CUSTOM_ID,
                        req.path("seriesName").asText("Default"),
                        prefix,
                        suffix,
                        start,
                        start,
                        width,
                        req.path("prefillWithZero").asBoolean(true),
                        req.path("restartPeriodicity").asText("YEARLY"),
                        prefix + num + suffix
                    );
                } else {
                    responseJson = """
                        [{"id":"%s","voucherTypeId":"%s","seriesName":"Default","prefix":"INV/","suffix":"/26-27",
                          "startingNumber":1,"nextNumber":1,"minWidth":4,"prefillWithZero":true,
                          "restartPeriodicity":"YEARLY","previewExample":"INV/0001/26-27","versionNo":1}]
                        """.formatted(UUID.randomUUID(), VOUCHER_TYPE_CUSTOM_ID);
                }
            } else if (path.endsWith("/voucher-types") && "GET".equals(method)) {
                responseJson = returnEmptyLists.get()
                    ? "[]"
                    : """
                        [{"id":"%s","name":"Tax Invoice","abbreviation":"TINV","parentVoucherType":"SALES","category":"SALES",
                          "isSystemType":false,"postsAccountingEntries":true,"movesInventory":true,
                          "numberingMethod":"AUTOMATIC_MANUAL_OVERRIDE","preventDuplicates":true,
                          "defaultEntryMode":"ITEM_INVOICE","useEffectiveDates":true,"allowNarrationPerLedger":true,
                          "isManufacturingJournal":false,"approvalPolicy":"FOUR_EYES","shortcutKey":"F8","active":true,"versionNo":1},
                         {"id":"%s","name":"Sales","abbreviation":"SLS","parentVoucherType":"SALES","category":"SALES",
                          "isSystemType":true,"postsAccountingEntries":true,"movesInventory":true,
                          "numberingMethod":"AUTOMATIC_RETAIN_NUMBERS","preventDuplicates":true,
                          "defaultEntryMode":"ITEM_INVOICE","useEffectiveDates":false,"allowNarrationPerLedger":false,
                          "isManufacturingJournal":false,"approvalPolicy":"SINGLE_STEP","shortcutKey":"F8","active":true,"versionNo":1}]
                        """.formatted(VOUCHER_TYPE_CUSTOM_ID, VOUCHER_TYPE_SALES_ID);
            } else if (path.contains("/voucher-types/") && !path.endsWith("/number-series") && "GET".equals(method)) {
                responseJson = """
                    {"id":"%s","name":"Tax Invoice","abbreviation":"TINV","parentVoucherTypeId":"%s","parentVoucherType":"SALES",
                     "category":"SALES","isSystemType":false,"postsAccountingEntries":true,"movesInventory":true,
                     "numberingMethod":"AUTOMATIC_MANUAL_OVERRIDE","preventDuplicates":true,"defaultEntryMode":"ITEM_INVOICE",
                     "allowZeroValued":true,"isOptionalByDefault":true,"useEffectiveDates":true,"allowNarrationPerLedger":true,
                     "printAfterSave":true,"isManufacturingJournal":true,"approvalPolicy":"FOUR_EYES","shortcutKey":"F8",
                     "active":true,"versionNo":1}
                    """.formatted(VOUCHER_TYPE_CUSTOM_ID, VOUCHER_TYPE_SALES_ID);
            } else if (path.endsWith("/voucher-types") && "POST".equals(method)) {
                JsonNode req = JSON.readTree(body);
                status = 201;
                responseJson = """
                    {"id":"%s","name":"%s","abbreviation":"%s","parentVoucherType":"%s","category":"%s",
                     "isSystemType":false,"postsAccountingEntries":%s,"movesInventory":%s,
                     "numberingMethod":"%s","preventDuplicates":true,
                     "defaultEntryMode":"ITEM_INVOICE","useEffectiveDates":%s,"allowNarrationPerLedger":%s,
                     "isManufacturingJournal":%s,"approvalPolicy":"%s","active":true,"versionNo":1}
                    """.formatted(
                    UUID.randomUUID(),
                    req.path("name").asText("Custom Journal"),
                    req.path("abbreviation").asText("CJ"),
                    req.path("parentVoucherType").asText("STOCK_JOURNAL"),
                    req.path("category").asText("STOCK_JOURNAL"),
                    req.path("postsAccountingEntries").asBoolean(true),
                    req.path("movesInventory").asBoolean(false),
                    req.path("numberingMethod").asText("AUTOMATIC_MANUAL_OVERRIDE"),
                    req.path("useEffectiveDates").asBoolean(false),
                    req.path("allowNarrationPerLedger").asBoolean(false),
                    req.path("isManufacturingJournal").asBoolean(false),
                    req.path("approvalPolicy").asText("SINGLE_STEP")
                );
            } else if (path.contains("/voucher-types/") && "PUT".equals(method)) {
                etag = "\"v2\"";
                responseJson = """
                    {"id":"%s","name":"Tax Invoice Altered","abbreviation":"TINV","parentVoucherType":"SALES","category":"SALES",
                     "isSystemType":false,"postsAccountingEntries":true,"movesInventory":true,
                     "numberingMethod":"AUTOMATIC_MANUAL_OVERRIDE","preventDuplicates":true,
                     "defaultEntryMode":"ITEM_INVOICE","useEffectiveDates":true,"allowNarrationPerLedger":true,
                     "isManufacturingJournal":false,"approvalPolicy":"FOUR_EYES","shortcutKey":"F8","active":true,"versionNo":2}
                    """.formatted(VOUCHER_TYPE_CUSTOM_ID);
            } else if (path.endsWith("/uoms") && "GET".equals(method)) {
                responseJson = returnEmptyLists.get()
                    ? "[]"
                    : """
                        [{"id":"%s","uomType":"SIMPLE","symbol":"NOS","formalName":"Numbers","gstUqcCode":"NOS-NUMBERS",
                          "decimalPlaces":0,"active":true,"versionNo":1},
                         {"id":"%s","uomType":"SIMPLE","symbol":"BOX","formalName":"Boxes","gstUqcCode":"BOX-BOX",
                          "decimalPlaces":0,"active":true,"versionNo":1}]
                        """.formatted(UOM_NOS_ID, UOM_BOX_ID);
            } else if (path.endsWith("/uoms") && "POST".equals(method)) {
                JsonNode req = JSON.readTree(body);
                status = 201;
                responseJson = """
                    {"id":"%s","uomType":"%s","symbol":"%s","formalName":"%s","gstUqcCode":"%s",
                     "decimalPlaces":%d,"firstUomId":%s,"conversionFactor":%s,"secondUomId":%s,"active":true,"versionNo":1}
                    """.formatted(
                    UUID.randomUUID(),
                    req.path("uomType").asText("SIMPLE"),
                    req.path("symbol").asText("CTN"),
                    req.path("formalName").asText("Carton"),
                    req.path("gstUqcCode").asText("CTN-CARTONS"),
                    req.path("decimalPlaces").asInt(0),
                    req.hasNonNull("firstUomId") ? "\"" + req.get("firstUomId").asText() + "\"" : "null",
                    req.hasNonNull("conversionFactor") ? "\"" + req.get("conversionFactor").asText() + "\"" : "null",
                    req.hasNonNull("secondUomId") ? "\"" + req.get("secondUomId").asText() + "\"" : "null"
                );
            } else if (path.contains("/uoms/") && "PUT".equals(method)) {
                etag = "\"v2\"";
                responseJson = """
                    {"id":"%s","uomType":"SIMPLE","symbol":"NOS","formalName":"Numbers Altered","gstUqcCode":"NOS-NUMBERS",
                     "decimalPlaces":0,"active":true,"versionNo":2}
                    """.formatted(UOM_NOS_ID);
            } else if (path.endsWith("/godowns") && "GET".equals(method)) {
                responseJson = returnEmptyLists.get()
                    ? "[]"
                    : """
                        [{"id":"%s","name":"Main Location","aliasCode":"MAIN","parentGodownId":null,"address":"HQ",
                          "allowStorageOfMaterials":true,"isSystemGodown":true,"active":true,"versionNo":1},
                         {"id":"%s","name":"South Warehouse","aliasCode":"SW","parentGodownId":"%s","address":"Chennai",
                          "allowStorageOfMaterials":true,"isSystemGodown":false,"active":true,"versionNo":1}]
                        """.formatted(GODOWN_MAIN_ID, GODOWN_SOUTH_ID, GODOWN_MAIN_ID);
            } else if (path.endsWith("/godowns") && "POST".equals(method)) {
                JsonNode req = JSON.readTree(body);
                status = 201;
                responseJson = """
                    {"id":"%s","name":"%s","aliasCode":"%s","parentGodownId":"%s","address":"%s",
                     "allowStorageOfMaterials":true,"isSystemGodown":false,"active":true,"versionNo":1}
                    """.formatted(
                    UUID.randomUUID(),
                    req.path("name").asText("East Depot"),
                    req.path("aliasCode").asText("ED"),
                    req.path("parentGodownId").asText(GODOWN_MAIN_ID.toString()),
                    req.path("address").asText("Bengaluru")
                );
            } else if (path.contains("/godowns/") && "GET".equals(method)) {
                responseJson = """
                    {"id":"%s","name":"South Warehouse","aliasCode":"SW","parentGodownId":"%s","parentGodownName":"Main Location",
                     "address":"Chennai","allowStorageOfMaterials":true,"ourStockWithThirdParty":false,
                     "thirdPartyStockWithUs":true,"isSystemGodown":false,"active":true,"versionNo":1}
                    """.formatted(GODOWN_SOUTH_ID, GODOWN_MAIN_ID);
            } else if (path.contains("/godowns/") && "PUT".equals(method)) {
                etag = "\"v2\"";
                responseJson = """
                    {"id":"%s","name":"South Warehouse Altered","aliasCode":"SW","parentGodownId":"%s","address":"Madurai",
                     "allowStorageOfMaterials":true,"isSystemGodown":false,"active":true,"versionNo":2}
                    """.formatted(GODOWN_SOUTH_ID, GODOWN_MAIN_ID);
            } else if (path.endsWith("/stock-groups") && "GET".equals(method)) {
                responseJson = returnEmptyLists.get()
                    ? "[]"
                    : """
                        [{"id":"%s","name":"Finished Goods","aliasCode":"FG","parentStockGroupId":null,
                          "shouldQuantitiesOfItemsBeAdded":true,"hsnSacCode":"8471","gstRatePct":"18.00",
                          "cessRatePct":"0.00","active":true,"versionNo":1}]
                        """.formatted(STOCK_GROUP_FG_ID);
            } else if (path.endsWith("/stock-groups") && "POST".equals(method)) {
                JsonNode req = JSON.readTree(body);
                status = 201;
                responseJson = """
                    {"id":"%s","name":"%s","aliasCode":"%s","parentStockGroupId":"%s",
                     "shouldQuantitiesOfItemsBeAdded":true,"hsnSacCode":"%s","gstRatePct":"%s",
                     "cessRatePct":"0.00","active":true,"versionNo":1}
                    """.formatted(
                    UUID.randomUUID(),
                    req.path("name").asText("Electronics"),
                    req.path("aliasCode").asText("ELC"),
                    req.path("parentStockGroupId").asText(STOCK_GROUP_FG_ID.toString()),
                    req.path("hsnSacCode").asText("8504"),
                    req.path("gstRatePct").asText("18.00")
                );
            } else if (path.contains("/stock-groups/") && "PUT".equals(method)) {
                etag = "\"v2\"";
                responseJson = """
                    {"id":"%s","name":"Finished Goods Altered","aliasCode":"FG","active":true,"versionNo":2}
                    """.formatted(STOCK_GROUP_FG_ID);
            } else if (path.endsWith("/stock-categories") && "GET".equals(method)) {
                responseJson = returnEmptyLists.get()
                    ? "[]"
                    : """
                        [{"id":"%s","name":"Standard Grade","aliasCode":"STD","parentStockCategoryId":null,
                          "active":true,"versionNo":1}]
                        """.formatted(STOCK_CAT_STD_ID);
            } else if (path.endsWith("/stock-categories") && "POST".equals(method)) {
                JsonNode req = JSON.readTree(body);
                status = 201;
                responseJson = """
                    {"id":"%s","name":"%s","aliasCode":"%s","parentStockCategoryId":"%s","active":true,"versionNo":1}
                    """.formatted(
                    UUID.randomUUID(),
                    req.path("name").asText("Premium Grade"),
                    req.path("aliasCode").asText("PRM"),
                    req.path("parentStockCategoryId").asText(STOCK_CAT_STD_ID.toString())
                );
            } else if (path.contains("/stock-categories/") && "PUT".equals(method)) {
                etag = "\"v2\"";
                responseJson = """
                    {"id":"%s","name":"Standard Grade Altered","aliasCode":"STD","active":true,"versionNo":2}
                    """.formatted(STOCK_CAT_STD_ID);
            } else if (path.endsWith("/stock-items") && "GET".equals(method)) {
                responseJson = returnEmptyLists.get()
                    ? "[]"
                    : """
                        [{"id":"%s","name":"Pump Assembly","aliasCode":"PA-01","partNo":"PA-100","description":"Assembly",
                          "stockGroupId":"%s","stockGroupName":"Finished Goods","stockCategoryId":"%s","stockCategoryName":"Standard Grade",
                          "baseUomId":"%s","baseUomSymbol":"NOS","costingMethod":"FIFO","marketValuationMethod":"LAST_SALE_PRICE",
                          "gstApplicability":"APPLICABLE","hsnSacCode":"8413","gstRatePct":"18.00","cessRatePct":"0.00",
                          "isTobaccoMrpItem":false,"openingQty":"10.000","openingRate":"500.00","openingValue":"5000.00",
                          "active":true,"versionNo":1},
                         {"id":"%s","name":"Copper Coil","aliasCode":"CC-01","partNo":"CC-200","description":"Coil",
                          "stockGroupId":"%s","stockGroupName":"Finished Goods","stockCategoryId":"%s","stockCategoryName":"Standard Grade",
                          "baseUomId":"%s","baseUomSymbol":"NOS","costingMethod":"AVG_COST","marketValuationMethod":"LAST_SALE_PRICE",
                          "gstApplicability":"APPLICABLE","hsnSacCode":"8504","gstRatePct":"18.00","cessRatePct":"0.00",
                          "isTobaccoMrpItem":false,"openingQty":"25.000","openingRate":"80.00","openingValue":"2000.00",
                          "active":true,"versionNo":1}]
                        """.formatted(
                        STOCK_ITEM_FINISHED_ID, STOCK_GROUP_FG_ID, STOCK_CAT_STD_ID, UOM_NOS_ID,
                        STOCK_ITEM_COMP_ID, STOCK_GROUP_FG_ID, STOCK_CAT_STD_ID, UOM_NOS_ID
                    );
            } else if (path.endsWith("/stock-items") && "POST".equals(method)) {
                JsonNode req = JSON.readTree(body);
                status = 201;
                responseJson = """
                    {"id":"%s","name":"%s","partNo":"%s","stockGroupId":"%s","stockGroupName":"Finished Goods",
                     "baseUomId":"%s","baseUomSymbol":"NOS","costingMethod":"%s","hsnSacCode":"%s",
                     "gstRatePct":"%s","isTobaccoMrpItem":%s,"mrpPerUnit":%s,"openingQty":"%s","openingRate":"%s",
                     "openingValue":"%s","active":true,"versionNo":1}
                    """.formatted(
                    UUID.randomUUID(),
                    req.path("name").asText("Tobacco Pack"),
                    req.path("partNo").asText("TP-1"),
                    req.path("stockGroupId").asText(STOCK_GROUP_FG_ID.toString()),
                    req.path("baseUomId").asText(UOM_NOS_ID.toString()),
                    req.path("costingMethod").asText("FIFO"),
                    req.path("hsnSacCode").asText("2402"),
                    req.path("gstRatePct").asText("28.00"),
                    req.path("isTobaccoMrpItem").asBoolean(false),
                    req.hasNonNull("mrpPerUnit") ? "\"" + req.get("mrpPerUnit").asText() + "\"" : "null",
                    req.path("openingQty").asText("0.000"),
                    req.path("openingRate").asText("0.00"),
                    req.path("openingValue").asText("0.00")
                );
            } else if (path.contains("/stock-items/") && "GET".equals(method)) {
                responseJson = """
                    {"id":"%s","name":"Pump Assembly","aliasCode":"PA-01","partNo":"PA-100","description":"Hydraulic Pump Assembly",
                     "stockGroupId":"%s","stockGroupName":"Finished Goods","stockCategoryId":"%s","stockCategoryName":"Standard Grade",
                     "baseUomId":"%s","baseUomSymbol":"NOS","alternateUomId":"%s","alternateUomSymbol":"BOX",
                     "conversionNumerator":"12","conversionDenominator":"1","maintainInBatches":true,"trackDateOfMfg":true,
                     "useExpiryDates":true,"costingMethod":"FIFO","marketValuationMethod":"LAST_SALE_PRICE",
                     "standardCost":"410.00","standardSellingPrice":"620.00","openingQty":"10.000","openingRate":"500.00",
                     "openingValue":"5000.00","openingGodownId":"%s","openingBatchName":"B-01",
                     "gstApplicability":"EXEMPT","gstSupplyType":"CAPITAL_GOODS","hsnSacCode":"8413",
                     "gstRatePct":"18.00","cessRatePct":"2.50","isTobaccoMrpItem":false,"active":true,"versionNo":1}
                    """.formatted(
                    STOCK_ITEM_FINISHED_ID, STOCK_GROUP_FG_ID, STOCK_CAT_STD_ID,
                    UOM_NOS_ID, UOM_BOX_ID, GODOWN_MAIN_ID
                );
            } else if (path.contains("/stock-items/") && "PUT".equals(method)) {
                etag = "\"v2\"";
                responseJson = """
                    {"id":"%s","name":"Pump Assembly Altered","stockGroupId":"%s","baseUomId":"%s","active":true,"versionNo":2}
                    """.formatted(STOCK_ITEM_FINISHED_ID, STOCK_GROUP_FG_ID, UOM_NOS_ID);
            } else if (path.endsWith("/price-lists/lookup") && "GET".equals(method)) {
                responseJson = """
                    {"priceListId":"%s","priceLevelName":"Wholesale","effectiveFrom":"2026-04-01",
                     "stockItemId":"%s","currencyCode":"INR","rate":"425.00","discountPct":"7.50"}
                    """.formatted(PRICE_LIST_ID, STOCK_ITEM_FINISHED_ID);
            } else if (path.endsWith("/price-lists") && "GET".equals(method)) {
                responseJson = returnEmptyLists.get()
                    ? "[]"
                    : """
                        [{"id":"%s","priceLevelName":"Wholesale","effectiveFrom":"2026-04-01","currencyCode":"INR",
                          "tiers":[{"id":"%s","stockItemId":"%s","stockItemName":"Pump Assembly","fromQty":"0.000",
                            "lessThanQty":"50.000","rate":"475.00","discountPct":"5.00"}],
                          "active":true,"versionNo":1}]
                        """.formatted(PRICE_LIST_ID, UUID.randomUUID(), STOCK_ITEM_FINISHED_ID);
            } else if (path.endsWith("/price-lists") && "POST".equals(method)) {
                JsonNode req = JSON.readTree(body);
                status = 201;
                responseJson = """
                    {"id":"%s","priceLevelName":"%s","effectiveFrom":"%s","currencyCode":"INR",
                     "tiers":%s,"active":true,"versionNo":1}
                    """.formatted(
                    UUID.randomUUID(),
                    req.path("priceLevelName").asText("Distributor"),
                    req.path("effectiveFrom").asText("2026-04-01"),
                    req.path("tiers").toString()
                );
            } else if (path.contains("/price-lists/") && "PUT".equals(method)) {
                etag = "\"v2\"";
                responseJson = """
                    {"id":"%s","priceLevelName":"Wholesale Updated","effectiveFrom":"2026-04-01","currencyCode":"INR",
                     "tiers":[],"active":true,"versionNo":2}
                    """.formatted(PRICE_LIST_ID);
            } else if (path.endsWith("/boms") && "GET".equals(method)) {
                responseJson = returnEmptyLists.get()
                    ? "[]"
                    : """
                        [{"id":"%s","stockItemId":"%s","stockItemName":"Pump Assembly","bomName":"Standard BOM",
                          "unitOfManufacture":"1.000","components":[{"lineNo":1,"componentItemId":"%s",
                            "componentItemName":"Copper Coil","componentType":"RAW_MATERIAL","quantity":"2.000",
                            "costAllocationPct":"100.00"}],
                          "additionalCostRules":[],"active":true,"versionNo":1}]
                        """.formatted(BOM_ID, STOCK_ITEM_FINISHED_ID, STOCK_ITEM_COMP_ID);
            } else if (path.endsWith("/boms") && "POST".equals(method)) {
                JsonNode req = JSON.readTree(body);
                status = 201;
                responseJson = """
                    {"id":"%s","stockItemId":"%s","stockItemName":"Pump Assembly","bomName":"%s",
                     "unitOfManufacture":"%s","components":%s,"additionalCostRules":[],"active":true,"versionNo":1}
                    """.formatted(
                    UUID.randomUUID(),
                    req.path("stockItemId").asText(STOCK_ITEM_FINISHED_ID.toString()),
                    req.path("bomName").asText("Production BOM"),
                    req.path("unitOfManufacture").asText("1.000"),
                    req.path("components").toString()
                );
            } else if (path.contains("/boms/") && "PUT".equals(method)) {
                etag = "\"v2\"";
                responseJson = """
                    {"id":"%s","stockItemId":"%s","bomName":"Standard BOM Updated","unitOfManufacture":"2.000",
                     "components":[],"additionalCostRules":[],"active":true,"versionNo":2}
                    """.formatted(BOM_ID, STOCK_ITEM_FINISHED_ID);
            } else if (path.endsWith("/gst/registrations") && "GET".equals(method)) {
                responseJson = returnEmptyLists.get()
                    ? "[]"
                    : """
                        [{"id":"%s","registrationName":"TN Primary","stateCode":"33","stateName":"Tamil Nadu",
                          "registrationType":"REGULAR","gstin":"33AAACA1234A1Z5","effectiveFrom":"2026-04-01",
                          "effectiveTo":"2027-03-31","periodicity":"MONTHLY","isDefault":true,"active":true,"versionNo":1}]
                        """.formatted(GST_REG_ID);
            } else if (path.endsWith("/gst/registrations") && "POST".equals(method)) {
                JsonNode req = JSON.readTree(body);
                status = 201;
                responseJson = """
                    {"id":"%s","registrationName":"%s","stateCode":"%s","stateName":"%s","registrationType":"%s",
                     "gstin":"%s","effectiveFrom":"%s","effectiveTo":%s,"periodicity":"%s",
                     "isDefault":%s,"active":true,"versionNo":1}
                    """.formatted(
                    UUID.randomUUID(),
                    req.path("registrationName").asText("MH Branch"),
                    req.path("stateCode").asText("27"),
                    req.path("stateName").asText("Maharashtra"),
                    req.path("registrationType").asText("REGULAR"),
                    req.path("gstin").asText("27AAACA1234A1Z2"),
                    req.path("effectiveFrom").asText("2026-04-01"),
                    req.hasNonNull("effectiveTo") ? "\"" + req.get("effectiveTo").asText() + "\"" : "null",
                    req.path("periodicity").asText("MONTHLY"),
                    req.path("isDefault").asBoolean(false)
                );
            } else if (path.contains("/gst/registrations/") && "PUT".equals(method)) {
                etag = "\"v2\"";
                responseJson = """
                    {"id":"%s","registrationName":"TN Primary Updated","stateCode":"33","stateName":"Tamil Nadu",
                     "registrationType":"REGULAR","gstin":"33AAACA1234A1Z5","effectiveFrom":"2026-04-01",
                     "effectiveTo":"2028-03-31","periodicity":"QUARTERLY","isDefault":true,"active":true,"versionNo":2}
                    """.formatted(GST_REG_ID);
            } else if (path.endsWith("/tds/natures") && "GET".equals(method)) {
                responseJson = returnEmptyLists.get()
                    ? "[]"
                    : """
                        [{"id":"%s","sectionCode":"194J","paymentCode":"94J","name":"Professional Services",
                          "description":"Fees for technical/professional services","rateIndividualHufPct":"10.00",
                          "rateOtherDeducteePct":"10.00","noPanHigherRatePct":"20.00","singleBillThreshold":"30000.00",
                          "annualAggregateThreshold":"30000.00","isTcs":false,"effectiveFrom":"2026-04-01",
                          "active":true,"versionNo":1}]
                        """.formatted(TDS_NATURE_ID);
            } else if (path.endsWith("/tds/natures") && "POST".equals(method)) {
                JsonNode req = JSON.readTree(body);
                status = 201;
                responseJson = """
                    {"id":"%s","sectionCode":"%s","paymentCode":"%s","name":"%s","description":"%s",
                     "rateIndividualHufPct":"%s","rateOtherDeducteePct":"%s","noPanHigherRatePct":"%s",
                     "singleBillThreshold":"%s","annualAggregateThreshold":"%s","isTcs":%s,
                     "effectiveFrom":"%s","active":true,"versionNo":1}
                    """.formatted(
                    UUID.randomUUID(),
                    req.path("sectionCode").asText("194C"),
                    req.path("paymentCode").asText("94C"),
                    req.path("name").asText("Contractors"),
                    req.path("description").asText("Contract payments"),
                    req.path("rateIndividualHufPct").asText("1.00"),
                    req.path("rateOtherDeducteePct").asText("2.00"),
                    req.path("noPanHigherRatePct").asText("20.00"),
                    req.path("singleBillThreshold").asText("30000.00"),
                    req.path("annualAggregateThreshold").asText("100000.00"),
                    req.path("isTcs").asBoolean(false),
                    req.path("effectiveFrom").asText("2026-04-01")
                );
            } else if (path.contains("/tds/natures/") && ("GET".equals(method) || "PUT".equals(method))) {
                etag = "\"v2\"";
                responseJson = """
                    {"id":"%s","sectionCode":"194J","paymentCode":"94J","name":"Professional Services Altered",
                     "description":"Updated","rateIndividualHufPct":"10.00","rateOtherDeducteePct":"10.00",
                     "noPanHigherRatePct":"20.00","singleBillThreshold":"50000.00","annualAggregateThreshold":"50000.00",
                     "isTcs":false,"effectiveFrom":"2026-04-01","active":true,"versionNo":2}
                    """.formatted(TDS_NATURE_ID);
            } else if (path.endsWith("/chart-of-accounts/tree")) {
                responseJson = """
                    {"nodes":[{"id":"%s","name":"Current Assets","nodeType":"GROUP","nature":"ASSETS",
                      "openingDebit":"25000.00","openingCredit":"0.00","children":[
                        {"id":"%s","name":"Sundry Debtors","nodeType":"GROUP","nature":"ASSETS",
                         "openingDebit":"25000.00","openingCredit":"0.00","children":[
                           {"id":"%s","name":"Acme Pharma","nodeType":"LEDGER","nature":"ASSETS",
                            "openingDebit":"25000.00","openingCredit":"0.00","children":[]}
                         ]}
                      ]}],
                     "totalGroups":2,"totalLedgers":1,"totalOpeningDebit":"25000.00",
                     "totalOpeningCredit":"0.00","openingDifference":"25000.00"}
                    """.formatted(GROUP_CURRENT_ASSETS, GROUP_SUNDRY_DEBTORS, LEDGER_ACME_ID);
            } else if (path.contains("/edit-log/") && path.endsWith("/versions")) {
                String[] segs = path.split("/");
                String eType = segs[segs.length - 3];
                String eId = segs[segs.length - 2];
                responseJson = """
                    [{"id":"%s","entityType":"%s","entityId":"%s","versionNo":1,"masterId":101,"alterId":1,
                      "operation":"CREATE","actorUsername":"admin","occurredAt":"2026-04-01T10:00:00Z",
                      "canonicalSnapshot":{"name":"Original Name","openingBalance":"10000.00","currencyCode":"INR"},
                      "changedFields":[{"fieldPath":"name","beforeValue":null,"afterValue":"Original Name"}],
                      "snapshotSha256Hex":"0123456789abcdef0123456789abcdef"},
                     {"id":"%s","entityType":"%s","entityId":"%s","versionNo":2,"masterId":101,"alterId":2,
                      "operation":"ALTER","actorUsername":"auditor","occurredAt":"2026-04-15T11:30:00Z",
                      "canonicalSnapshot":{"name":"Altered Name","openingBalance":"25000.00","currencyCode":"INR"},
                      "changedFields":[
                        {"fieldPath":"name","beforeValue":"Original Name","afterValue":"Altered Name"},
                        {"fieldPath":"openingBalance","beforeValue":"10000.00","afterValue":"25000.00"}
                      ],
                      "snapshotSha256Hex":"fedcba9876543210fedcba9876543210"}]
                    """.formatted(UUID.randomUUID(), eType, eId, UUID.randomUUID(), eType, eId);
            } else if (path.endsWith("/periods")) {
                responseJson = "[{\"id\":\"" + UUID.randomUUID() + "\",\"startDate\":\"2026-04-01\",\"endDate\":\"2027-03-31\"}]";
            }

            byte[] out = responseJson.getBytes(StandardCharsets.UTF_8);
            ex.getResponseHeaders().set("Content-Type", "application/json");
            ex.getResponseHeaders().set("ETag", etag);
            ex.sendResponseHeaders(status, status == 204 ? -1 : out.length);
            if (status != 204) {
                try (OutputStream os = ex.getResponseBody()) {
                    os.write(out);
                }
            }
            ex.close();
        }

        @Override
        public void close() {
            server.stop(0);
        }
    }

    private MoneyCraftDesktopFrame createConnectedFrame(MockWave2Server server) {
        byte[] key = new byte[32];
        new SecureRandom().nextBytes(key);
        BrandSwingTheme theme = new BrandSwingTheme();
        DesktopCommandRegistry registry = new DesktopCommandRegistry();
        ContextEpochGuard epochGuard = new ContextEpochGuard();
        DesktopPreferencesManager prefs = new DesktopPreferencesManager(
            server.baseUri(),
            tempDir.resolve("prefs-" + UUID.randomUUID()),
            "mc-swing-default-en-gb",
            registry,
            () -> false
        );
        MoneyCraftDesktopFrame frame = new MoneyCraftDesktopFrame(
            theme,
            registry,
            new PrintAttemptLedger(tempDir.resolve("ledger-" + UUID.randomUUID() + ".enc"), key),
            new ScaleAndBarcodeCaptureManager(registry),
            prefs,
            new ContextualHelpCatalog(),
            epochGuard,
            null
        );
        URI hostOrigin = server.baseUri();
        AdmittedNativeIssuerProfile issuerProfile = HostNativeIssuerFactory.forHostOrigin(hostOrigin, true);
        InMemoryAccessTokenHolder tokenHolder = new InMemoryAccessTokenHolder();
        tokenHolder.storeInMemory(
            hostOrigin,
            hostOrigin.toString(),
            issuerProfile.clientId(),
            "wave2-operator",
            "mc_nat_at_wave2_test",
            "id_tok_wave2",
            Instant.now().plusSeconds(3600)
        );
        PlatformSecretStoreCredentialVault vault = new PlatformSecretStoreCredentialVault(
            hostOrigin,
            issuerProfile.clientId(),
            "wave2-test",
            tokenHolder,
            new PlatformSecretStoreCredentialVault.UnavailableOsSecretBackend(
                PlatformSecretStoreCredentialVault.PlatformKind.MACOS_KEYCHAIN
            ),
            true
        );
        NativePkceAuthClient authClient = new NativePkceAuthClient(vault, uri -> { });
        DesktopApiClient apiClient = new DesktopApiClient(
            DesktopClientConfig.loopbackTestConfig(hostOrigin),
            () -> tokenHolder.accessTokenForOrigin(hostOrigin)
        );
        DesktopSessionCoordinator coordinator = new DesktopSessionCoordinator(
            apiClient,
            authClient,
            issuerProfile,
            epochGuard,
            prefs,
            registry
        );
        CompanyDto company = new CompanyDto(
            COMPANY_ID, "100001", "Wave2 Test Corp", "Wave2 Test Corp", "IN", "33",
            "INR", "\u20B9", 2, LocalDate.of(2026, 4, 1), LocalDate.of(2026, 4, 1), 1L
        );
        coordinator.selectCompany(company, "\"v1\"");
        frame.attachSessionCoordinator(coordinator);
        frame.activateSelectedCompany(company);
        waitForEdt();
        return frame;
    }

    // =========================================================================
    // GAP-W2-SWG-001: Real Canonical Server Payloads, Real UUIDs, Forex Endpoint
    //                 & Zero Optimistic Fake Table Appends Across All 14 Masters
    // =========================================================================

    @Test
    void gap001_canonicalServerPayloadsRealUuidsForexEndpointAndNoOptimisticRowsAcrossAll14Masters() throws Exception {
        try (MockWave2Server server = new MockWave2Server()) {
            MoneyCraftDesktopFrame frame = createConnectedFrame(server);
            MastersWorkbenchPanel panel = frame.mastersWorkbenchPanel();
            frame.showView(MoneyCraftDesktopFrame.VIEW_MASTERS);

            // 1. Account Group: real parentGroupId UUID (never nameUUIDFromBytes!)
            panel.activateRoute("MASTER_CREATE:GROUP");
            awaitCondition(() -> !panel.groupParentCombo().options().isEmpty(), 3000);
            panel.groupNameField().setText("South Sundry Debtors");
            panel.groupAliasField().setText("SSD");
            panel.groupParentCombo().setSelectedById(GROUP_CURRENT_ASSETS);
            panel.groupSubledgerBox().setSelected(true);
            panel.groupAffectsGrossProfitBox().setSelected(false);
            server.requests.clear();
            panel.submitActiveMasterCreateOrAlter();
            awaitCondition(() -> !server.findRequests("POST", "/account-groups").isEmpty(), 3000);
            JsonNode grpBody = server.findRequests("POST", "/account-groups").get(0).jsonBody();
            assertEquals("South Sundry Debtors", grpBody.get("name").asText());
            assertEquals("SSD", grpBody.get("aliasCode").asText());
            assertEquals(GROUP_CURRENT_ASSETS.toString(), grpBody.get("parentGroupId").asText());
            assertTrue(grpBody.get("behavesLikeSubledger").asBoolean());

            // 2. Ledger: real groupId UUID + Wave 2 fields + invalid BigDecimal check + 422 no-optimistic-append check
            panel.activateRoute("MASTER_CREATE:LEDGER");
            awaitCondition(() -> !panel.ledgerGroupCombo().options().isEmpty(), 3000);
            panel.ledgerNameField().setText("Bad Decimal Ledger");
            panel.ledgerGroupCombo().setSelectedById(GROUP_SUNDRY_DEBTORS);
            panel.ledgerOpeningBalField().setText("not-a-number");
            server.requests.clear();
            panel.submitActiveMasterCreateOrAlter();
            waitForEdt();
            assertTrue(server.findRequests("POST", "/ledgers").isEmpty(), "Non-numeric BigDecimal must not dispatch HTTP");
            assertFalse(panel.errorBannerLabel().getText().isBlank());

            // Server 422 must NOT optimistically append a row to mastersTableModel
            int rowsBefore422 = frame.mastersTableModel().getRowCount();
            server.forceLedgerPost422.set(true);
            panel.ledgerNameField().setText("Rejected GSTIN Ledger");
            panel.ledgerOpeningBalField().setText("15000.50");
            panel.submitActiveMasterCreateOrAlter();
            awaitCondition(() -> panel.errorBannerLabel().getText().contains("Invalid GSTIN"), 3000);
            assertEquals(rowsBefore422, frame.mastersTableModel().getRowCount(), "422 error must not optimistically append row");
            server.forceLedgerPost422.set(false);

            // Valid Ledger POST with all Wave 2 fields
            panel.ledgerNameField().setText("Apollo Distributors");
            panel.ledgerAliasField().setText("APL");
            panel.ledgerOpeningBalField().setText("12500.75");
            panel.ledgerCessRateField().setText("1.25");
            panel.ledgerMailingNameField().setText("Apollo Mailing");
            panel.ledgerMailingAddressField().setText("42 Mount Road Chennai");
            panel.ledgerBillWiseBox().setSelected(true);
            panel.ledgerCreditDaysField().setText("45");
            server.requests.clear();
            panel.submitActiveMasterCreateOrAlter();
            awaitCondition(() -> !server.findRequests("POST", "/ledgers").isEmpty(), 3000);
            JsonNode ledBody = server.findRequests("POST", "/ledgers").get(0).jsonBody();
            assertEquals("Apollo Distributors", ledBody.get("name").asText());
            assertEquals(GROUP_SUNDRY_DEBTORS.toString(), ledBody.get("groupId").asText());
            assertNotEquals(
                UUID.nameUUIDFromBytes("Sundry Debtors".getBytes(StandardCharsets.UTF_8)).toString(),
                ledBody.get("groupId").asText()
            );
            assertEquals("12500.75", ledBody.get("openingBalance").asText());
            assertEquals("1.25", ledBody.get("cessRatePct").asText());
            assertEquals("Apollo Mailing", ledBody.get("mailingName").asText());
            assertEquals("42 Mount Road Chennai", ledBody.get("mailingAddress").asText());
            assertEquals(45, ledBody.get("defaultCreditPeriodDays").asInt());

            // 3. Currency & 4. Forex Rates (real /currencies/{currencyId}/rates endpoint!)
            panel.activateRoute("MASTER_CREATE:CURRENCY");
            waitForEdt();
            panel.currencyIsoField().setText("GBP");
            panel.currencySymbolField().setText("\u00A3");
            panel.currencyFormalNameField().setText("British Pound");
            server.requests.clear();
            panel.submitActiveMasterCreateOrAlter();
            awaitCondition(() -> !server.findRequests("POST", "/currencies").isEmpty(), 3000);
            JsonNode curBody = server.findRequests("POST", "/currencies").get(0).jsonBody();
            assertEquals("GBP", curBody.get("isoCode").asText());
            assertEquals("British Pound", curBody.get("formalName").asText());

            panel.activateRoute("MASTER_CREATE:FOREX_RATES");
            awaitCondition(() -> !panel.forexCurrencyCombo().options().isEmpty(), 3000);
            panel.forexCurrencyCombo().setSelectedById(CURRENCY_USD_ID);
            panel.forexDateField().setText("2026-04-15");
            panel.forexStdRateField().setText("84.500000");
            panel.forexSellingRateField().setText("84.800000");
            panel.forexBuyingRateField().setText("84.200000");
            server.requests.clear();
            panel.submitActiveMasterCreateOrAlter();
            awaitCondition(() -> !server.findRequests("POST", "/currencies/" + CURRENCY_USD_ID + "/rates").isEmpty(), 3000);
            JsonNode fxBody = server.findRequests("POST", "/currencies/" + CURRENCY_USD_ID + "/rates").get(0).jsonBody();
            assertEquals("2026-04-15", fxBody.get("effectiveDate").asText());
            assertEquals("84.500000", fxBody.get("standardRate").asText());
            assertEquals("84.800000", fxBody.get("sellingRate").asText());
            assertEquals("84.200000", fxBody.get("buyingRate").asText());

            // 5. Cost Category & 6. Cost Centre (real categoryId UUID)
            panel.activateRoute("MASTER_CREATE:COST_CATEGORY");
            waitForEdt();
            panel.costCategoryNameField().setText("Regions");
            panel.costCatRevBox().setSelected(true);
            panel.costCatNonRevBox().setSelected(true);
            server.requests.clear();
            panel.submitActiveMasterCreateOrAlter();
            awaitCondition(() -> !server.findRequests("POST", "/cost-categories").isEmpty(), 3000);
            assertEquals("Regions", server.findRequests("POST", "/cost-categories").get(0).jsonBody().get("name").asText());

            panel.activateRoute("MASTER_CREATE:COST_CENTRE");
            awaitCondition(() -> !panel.costCentreCategoryCombo().options().isEmpty(), 3000);
            panel.costCentreCategoryCombo().setSelectedById(COST_CAT_PRIMARY_ID);
            panel.costCentreNameField().setText("South Division");
            panel.costCentreAliasField().setText("SDV");
            server.requests.clear();
            panel.submitActiveMasterCreateOrAlter();
            awaitCondition(() -> !server.findRequests("POST", "/cost-centres").isEmpty(), 3000);
            JsonNode ccBody = server.findRequests("POST", "/cost-centres").get(0).jsonBody();
            assertEquals(COST_CAT_PRIMARY_ID.toString(), ccBody.get("categoryId").asText());
            assertEquals("South Division", ccBody.get("name").asText());

            // 7. Voucher Type (AUTOMATIC_MANUAL_OVERRIDE + Wave 2 flags)
            panel.activateRoute("MASTER_CREATE:VOUCHER_TYPE");
            waitForEdt();
            panel.voucherTypeNameField().setText("Mfg Journal");
            panel.voucherTypeAbbrField().setText("MFG");
            panel.voucherTypeCategoryCombo().setSelectedItem("STOCK_JOURNAL");
            panel.voucherTypeNumberingCombo().setSelectedItem("AUTOMATIC_MANUAL_OVERRIDE");
            panel.vtUseEffectiveDatesBox().setSelected(true);
            panel.vtNarrationPerLedgerBox().setSelected(true);
            panel.vtMfgJournalBox().setSelected(true);
            server.requests.clear();
            panel.submitActiveMasterCreateOrAlter();
            awaitCondition(() -> !server.findRequests("POST", "/voucher-types").isEmpty(), 3000);
            JsonNode vtBody = server.findRequests("POST", "/voucher-types").get(0).jsonBody();
            assertEquals("AUTOMATIC_MANUAL_OVERRIDE", vtBody.get("numberingMethod").asText());
            assertTrue(vtBody.get("useEffectiveDates").asBoolean());
            assertTrue(vtBody.get("allowNarrationPerLedger").asBoolean());
            assertTrue(vtBody.get("isManufacturingJournal").asBoolean());

            // 8. UOM (Compound UOM with real firstUomId / secondUomId UUIDs)
            panel.activateRoute("MASTER_CREATE:UOM");
            awaitCondition(() -> !panel.uomFirstCombo().options().isEmpty(), 3000);
            panel.uomTypeCombo().setSelectedItem("COMPOUND");
            panel.uomSymbolField().setText("BOX12");
            panel.uomFormalNameField().setText("Box of 12 Nos");
            panel.uomUqcField().setText("BOX-BOX");
            panel.uomFirstCombo().setSelectedById(UOM_BOX_ID);
            panel.uomConversionField().setText("12");
            panel.uomSecondCombo().setSelectedById(UOM_NOS_ID);
            server.requests.clear();
            panel.submitActiveMasterCreateOrAlter();
            awaitCondition(() -> !server.findRequests("POST", "/uoms").isEmpty(), 3000);
            JsonNode uomBody = server.findRequests("POST", "/uoms").get(0).jsonBody();
            assertEquals("COMPOUND", uomBody.get("uomType").asText());
            assertEquals(UOM_BOX_ID.toString(), uomBody.get("firstUomId").asText());
            assertEquals(UOM_NOS_ID.toString(), uomBody.get("secondUomId").asText());
            assertEquals("12", uomBody.get("conversionFactor").asText());

            // 9. Godown, 10. Stock Group, 11. Stock Category, 12. Stock Item, 13. Price List, 14. BOM, Multi-GSTIN, TDS Nature
            panel.activateRoute("MASTER_CREATE:GODOWN");
            awaitCondition(() -> !panel.godownParentCombo().options().isEmpty(), 3000);
            panel.godownNameField().setText("East Depot");
            panel.godownParentCombo().setSelectedById(GODOWN_MAIN_ID);
            panel.godownAddressField().setText("Bengaluru");
            server.requests.clear();
            panel.submitActiveMasterCreateOrAlter();
            awaitCondition(() -> !server.findRequests("POST", "/godowns").isEmpty(), 3000);
            assertEquals(GODOWN_MAIN_ID.toString(), server.findRequests("POST", "/godowns").get(0).jsonBody().get("parentGodownId").asText());

            panel.activateRoute("MASTER_CREATE:STOCK_GROUP");
            awaitCondition(() -> !panel.stockGroupParentCombo().options().isEmpty(), 3000);
            panel.stockGroupNameField().setText("Electronics");
            panel.stockGroupParentCombo().setSelectedById(STOCK_GROUP_FG_ID);
            panel.stockGroupHsnField().setText("8504");
            panel.stockGroupGstRateField().setText("18.00");
            server.requests.clear();
            panel.submitActiveMasterCreateOrAlter();
            awaitCondition(() -> !server.findRequests("POST", "/stock-groups").isEmpty(), 3000);
            assertEquals(STOCK_GROUP_FG_ID.toString(), server.findRequests("POST", "/stock-groups").get(0).jsonBody().get("parentStockGroupId").asText());

            panel.activateRoute("MASTER_CREATE:STOCK_CATEGORY");
            awaitCondition(() -> !panel.stockCatParentCombo().options().isEmpty(), 3000);
            panel.stockCatNameField().setText("Premium Grade");
            panel.stockCatParentCombo().setSelectedById(STOCK_CAT_STD_ID);
            server.requests.clear();
            panel.submitActiveMasterCreateOrAlter();
            awaitCondition(() -> !server.findRequests("POST", "/stock-categories").isEmpty(), 3000);
            assertEquals(STOCK_CAT_STD_ID.toString(), server.findRequests("POST", "/stock-categories").get(0).jsonBody().get("parentStockCategoryId").asText());

            panel.activateRoute("MASTER_CREATE:STOCK_ITEM");
            awaitCondition(() -> !panel.stockItemGroupCombo().options().isEmpty()
                && !panel.stockItemBaseUomCombo().options().isEmpty(), 3000);
            panel.stockItemNameField().setText("Tobacco Blend");
            panel.stockItemGroupCombo().setSelectedById(STOCK_GROUP_FG_ID);
            panel.stockItemBaseUomCombo().setSelectedById(UOM_NOS_ID);
            panel.stockItemCostingCombo().setSelectedItem("LIFO_ANNUAL");
            panel.stockItemHsnField().setText("2402");
            panel.stockItemGstRateField().setText("28.00");
            panel.stockItemTobaccoMrpBox().setSelected(true);
            panel.stockItemMrpField().setText("145.00");
            panel.stockItemOpenQtyField().setText("10");
            panel.stockItemOpenRateField().setText("95.50");
            assertEquals("955.00", panel.stockItemOpenValueField().getText());
            server.requests.clear();
            panel.submitActiveMasterCreateOrAlter();
            awaitCondition(() -> !server.findRequests("POST", "/stock-items").isEmpty(), 3000);
            JsonNode itemBody = server.findRequests("POST", "/stock-items").get(0).jsonBody();
            assertEquals(STOCK_GROUP_FG_ID.toString(), itemBody.get("stockGroupId").asText());
            assertEquals(UOM_NOS_ID.toString(), itemBody.get("baseUomId").asText());
            assertTrue(itemBody.get("isTobaccoMrpItem").asBoolean());
            assertEquals("145.00", itemBody.get("mrpPerUnit").asText());
            assertEquals("955.00", itemBody.get("openingValue").asText());

            panel.activateRoute("STATUTORY_CREATE:GST_REGISTRATIONS");
            waitForEdt();
            panel.gstRegNameField().setText("Maharashtra Branch");
            panel.gstRegGstinField().setText("27AAACA1234A1Z2");
            panel.gstRegEffFromField().setText("2026-04-01");
            panel.gstRegEffToField().setText("2027-03-31");
            server.requests.clear();
            panel.submitActiveMasterCreateOrAlter();
            awaitCondition(() -> !server.findRequests("POST", "/gst/registrations").isEmpty(), 3000);
            JsonNode gstBody = server.findRequests("POST", "/gst/registrations").get(0).jsonBody();
            assertEquals("27", gstBody.get("stateCode").asText());
            assertEquals("Maharashtra", gstBody.get("stateName").asText());
            assertEquals("2027-03-31", gstBody.get("effectiveTo").asText());

            panel.activateRoute("STATUTORY_CREATE:TDS_NATURE");
            waitForEdt();
            panel.tdsSectionField().setText("194C");
            panel.tdsPaymentCodeField().setText("94C");
            panel.tdsNameField().setText("Contractors");
            panel.tdsRateIndField().setText("1.00");
            panel.tdsRateOtherField().setText("2.00");
            panel.tdsRateNoPanField().setText("20.00");
            panel.tdsSingleThreshField().setText("30000.00");
            panel.tdsAnnualThreshField().setText("100000.00");
            server.requests.clear();
            panel.submitActiveMasterCreateOrAlter();
            awaitCondition(() -> !server.findRequests("POST", "/tds/natures").isEmpty(), 3000);
            JsonNode tdsBody = server.findRequests("POST", "/tds/natures").get(0).jsonBody();
            assertEquals("194C", tdsBody.get("sectionCode").asText());
            assertEquals("100000.00", tdsBody.get("annualAggregateThreshold").asText());
        }
    }

    // =========================================================================
    // GAP-W2-SWG-002: Real Alter (PUT + If-Match) & Alt+D Delete Lifecycle
    //                 (System Master & 409 Conflict Protection, Day Book Safe)
    // =========================================================================

    @Test
    void gap002_realAlterPutIfMatchAndAltDDeleteWithSystemAnd409ConflictProtectionWithoutTouchingDayBook()
        throws Exception {
        try (MockWave2Server server = new MockWave2Server()) {
            MoneyCraftDesktopFrame frame = createConnectedFrame(server);
            MastersWorkbenchPanel panel = frame.mastersWorkbenchPanel();
            JComponent shell = frame.shellContentPanel();

            // 1. Alter Ledger -> real PUT /ledgers/{id} with If-Match (NEVER duplicate POST!) + masked bank preserved
            panel.activateRoute("MASTER_ALTER:LEDGER");
            frame.showView(MoneyCraftDesktopFrame.VIEW_MASTERS);
            awaitCondition(() -> frame.mastersTableModel().getRowCount() == 2
                && !panel.ledgerNameField().getText().isBlank(), 3000);
            assertEquals("XXXX1234", panel.ledgerBankAccountField().getText());
            panel.ledgerNameField().setText("Acme Pharma Renamed");
            server.requests.clear();
            panel.submitActiveMasterCreateOrAlter();
            awaitCondition(() -> !server.findRequests("PUT", "/ledgers/" + LEDGER_ACME_ID).isEmpty(), 3000);
            assertTrue(server.findRequests("POST", "/ledgers").isEmpty(), "Alter mode must NEVER send duplicate POST");
            CapturedRequest putReq = server.findRequests("PUT", "/ledgers/" + LEDGER_ACME_ID).get(0);
            assertEquals("\"v1\"", putReq.ifMatch());
            assertTrue(putReq.jsonBody().path("bankDetails").path("accountNumber").isNull(),
                "Masked bank account must send accountNumber=null to preserve existing encrypted server bank_account_siv");
            assertEquals("HDFC0001234", putReq.jsonBody().path("bankDetails").path("ifscCode").asText());
            assertFalse(putReq.jsonBody().path("clearBankDetails").asBoolean(false));

            // 2. Alt+D on VIEW_MASTERS deletes selected custom master WITHOUT touching Day Book!
            frame.populateDayBookRows(List.of(
                new VoucherSummaryDto(
                    UUID.randomUUID(), LocalDate.of(2026, 4, 15), LocalDate.of(2026, 4, 15),
                    UUID.randomUUID(), "Sales", "SALES", "SLS-0001", "POSTED", "NORMAL", "ITEM_INVOICE",
                    "Acme Pharma", new BigDecimal("15000.00"), new BigDecimal("15000.00"), "Cash Sale", 1L
                ),
                new VoucherSummaryDto(
                    UUID.randomUUID(), LocalDate.of(2026, 4, 16), LocalDate.of(2026, 4, 16),
                    UUID.randomUUID(), "Payment", "PAYMENT", "PAY-0001", "POSTED", "NORMAL", "SINGLE_ENTRY",
                    "Cash", new BigDecimal("5000.00"), new BigDecimal("5000.00"), "Office Rent", 1L
                )
            ));
            int dayBookRowsBefore = frame.dayBookTableModel().getRowCount();
            assertEquals(2, dayBookRowsBefore);
            server.requests.clear();
            panel.mastersTable().setRowSelectionInterval(0, 0);
            fireKeyStroke(shell, KeyStroke.getKeyStroke(KeyEvent.VK_D, InputEvent.ALT_DOWN_MASK));
            assertEquals("error.recoverable", frame.commandRegistry().activeModalContextId().orElseThrow());
            pressModalChar(frame, frame.commandRegistry().currentGeneration(), KeyEvent.VK_Y, 'y');
            awaitCondition(() -> !server.findRequests("DELETE", "/ledgers/" + LEDGER_ACME_ID).isEmpty(), 3000);
            assertEquals(dayBookRowsBefore, frame.dayBookTableModel().getRowCount(),
                "Alt+D on VIEW_MASTERS must NEVER touch dayBookTableModel");

            // 3. Alt+D on referenced ledger returns 409 Conflict -> inline error surfaced, row preserved
            awaitCondition(() -> frame.mastersTableModel().getRowCount() == 1, 3000);
            panel.mastersTable().setRowSelectionInterval(0, 0);
            server.requests.clear();
            fireKeyStroke(shell, KeyStroke.getKeyStroke(KeyEvent.VK_D, InputEvent.ALT_DOWN_MASK));
            pressModalChar(frame, frame.commandRegistry().currentGeneration(), KeyEvent.VK_Y, 'y');
            awaitCondition(() -> panel.errorBannerLabel().getText().contains("in use"), 3000);
            assertEquals(1, frame.mastersTableModel().getRowCount());
            assertEquals(dayBookRowsBefore, frame.dayBookTableModel().getRowCount());

            // 4. Alt+D on system-protected Godown (Main Location) is blocked locally before HTTP
            panel.activateRoute("MASTER_ALTER:GODOWN");
            awaitCondition(() -> frame.mastersTableModel().getRowCount() == 2, 3000);
            panel.mastersTable().setRowSelectionInterval(0, 0); // Main Location (isSystemGodown=true)
            server.requests.clear();
            fireKeyStroke(shell, KeyStroke.getKeyStroke(KeyEvent.VK_D, InputEvent.ALT_DOWN_MASK));
            waitForEdt();
            assertTrue(frame.commandRegistry().activeModalContextId().isEmpty());
            assertTrue(panel.errorBannerLabel().getText().contains("System/predefined master"));
            assertTrue(server.findRequests("DELETE", "/godowns/" + GODOWN_MAIN_ID).isEmpty());

            // 5. Verify DesktopApiClient PUT + If-Match & DELETE across remaining master endpoints
            DesktopApiClient api = new DesktopApiClient(
                DesktopClientConfig.loopbackTestConfig(server.baseUri()),
                () -> Optional.of("tok")
            );
            api.updateAccountGroup(COMPANY_ID, GROUP_SUNDRY_DEBTORS,
                new MasterDtos.UpsertAccountGroupCommand("SD", "SD", GROUP_CURRENT_ASSETS, "ASSETS",
                    false, false, true, false, null, null, null, null, null, 1L),
                "\"v1\"", UUID.randomUUID()).join();
            api.deleteAccountGroup(COMPANY_ID, GROUP_SUNDRY_DEBTORS).join();
            api.updateCurrency(COMPANY_ID, CURRENCY_USD_ID,
                new MasterDtos.UpsertCurrencyCommand("USD", "$", "US Dollar", 2, "Cents", false, false, true, true, 1L),
                "\"v1\"", UUID.randomUUID()).join();
            api.deleteForexRate(COMPANY_ID, CURRENCY_USD_ID, FOREX_RATE_ID).join();
            api.deleteCurrency(COMPANY_ID, CURRENCY_USD_ID).join();
            api.updateCostCategory(COMPANY_ID, COST_CAT_PRIMARY_ID,
                new MasterDtos.UpsertCostCategoryCommand("Cat", true, false, true, 1L),
                "\"v1\"", UUID.randomUUID()).join();
            api.deleteCostCategory(COMPANY_ID, COST_CAT_PRIMARY_ID).join();
            api.updateCostCentre(COMPANY_ID, COST_CENTRE_HQ_ID,
                new MasterDtos.UpsertCostCentreCommand(COST_CAT_PRIMARY_ID, null, "HQ", "HQ", true, 1L),
                "\"v1\"", UUID.randomUUID()).join();
            api.deleteCostCentre(COMPANY_ID, COST_CENTRE_HQ_ID).join();
            api.deleteVoucherType(COMPANY_ID, VOUCHER_TYPE_CUSTOM_ID).join();
            api.updateUom(COMPANY_ID, UOM_NOS_ID,
                new MasterDtos.UpsertUomCommand("SIMPLE", "NOS", "Numbers", "NOS-NUMBERS", 0, null, null, null, true, 1L),
                "\"v1\"", UUID.randomUUID()).join();
            api.deleteUom(COMPANY_ID, UOM_NOS_ID).join();
            api.updateGodown(COMPANY_ID, GODOWN_SOUTH_ID,
                new MasterDtos.UpsertGodownCommand("SW", "SW", GODOWN_MAIN_ID, "Chennai", true, false, false, true, 1L),
                "\"v1\"", UUID.randomUUID()).join();
            api.deleteGodown(COMPANY_ID, GODOWN_SOUTH_ID).join();
            api.updateStockGroup(COMPANY_ID, STOCK_GROUP_FG_ID,
                new MasterDtos.UpsertStockGroupCommand("FG", "FG", null, true, "8471", new BigDecimal("18.00"), BigDecimal.ZERO, true, 1L),
                "\"v1\"", UUID.randomUUID()).join();
            api.deleteStockGroup(COMPANY_ID, STOCK_GROUP_FG_ID).join();
            api.updateStockCategory(COMPANY_ID, STOCK_CAT_STD_ID,
                new MasterDtos.UpsertStockCategoryCommand("STD", "STD", null, true, 1L),
                "\"v1\"", UUID.randomUUID()).join();
            api.deleteStockCategory(COMPANY_ID, STOCK_CAT_STD_ID).join();
            api.deleteStockItem(COMPANY_ID, STOCK_ITEM_FINISHED_ID).join();
            api.deletePriceList(COMPANY_ID, PRICE_LIST_ID).join();
            api.deleteBom(COMPANY_ID, BOM_ID).join();
            api.deleteGstRegistration(COMPANY_ID, GST_REG_ID).join();
            api.updateTdsNature(COMPANY_ID, TDS_NATURE_ID,
                new MasterDtos.UpsertTdsNatureCommand("194J", "94J", "Prof", "Desc",
                    new BigDecimal("10.00"), new BigDecimal("10.00"), new BigDecimal("20.00"),
                    new BigDecimal("50000.00"), new BigDecimal("50000.00"), false, LocalDate.of(2026, 4, 1), true, 1L),
                "\"v1\"", UUID.randomUUID()).join();
            api.deleteTdsNature(COMPANY_ID, TDS_NATURE_ID).join();

            assertTrue(server.requests.stream().anyMatch(r -> "DELETE".equals(r.method()) && r.path().endsWith("/tds/natures/" + TDS_NATURE_ID)));
            assertTrue(server.requests.stream().anyMatch(r -> "DELETE".equals(r.method()) && r.path().endsWith("/rates/" + FOREX_RATE_ID)));
            assertTrue(server.requests.stream().anyMatch(r -> "PUT".equals(r.method()) && "\"v1\"".equals(r.ifMatch()) && r.path().endsWith("/cost-categories/" + COST_CAT_PRIMARY_ID)));
        }
    }

    // =========================================================================
    // GAP-W2-SWG-003: Dynamic Route-Specific Domain Forms (Number Series,
    //                 Price List Multi-Row Slabs, BOM Components, Tobacco MRP)
    // =========================================================================

    @Test
    void gap003_dynamicRouteSpecificFormsForAll14MastersIncludingNumberSeriesPriceSlabsBomAndTdsNature()
        throws Exception {
        try (MockWave2Server server = new MockWave2Server()) {
            MoneyCraftDesktopFrame frame = createConnectedFrame(server);
            MastersWorkbenchPanel panel = frame.mastersWorkbenchPanel();
            frame.showView(MoneyCraftDesktopFrame.VIEW_MASTERS);

            // 1. Voucher Type Number Series + Live previewExample
            panel.activateRoute("MASTER_ALTER:VOUCHER_TYPE");
            awaitCondition(() -> frame.mastersTableModel().getRowCount() == 2, 3000);
            panel.mastersTable().setRowSelectionInterval(0, 0);
            awaitCondition(() -> panel.nsPrefixField().getText().equals("INV/"), 3000);
            panel.nsPrefixField().setText("TN-INV/");
            panel.nsSuffixField().setText("/26-27");
            panel.nsStartNumberField().setText("101");
            panel.nsMinWidthField().setText("5");
            panel.nsPrefillZeroBox().setSelected(true);
            panel.nsRestartCombo().setSelectedItem("MONTHLY");
            server.requests.clear();
            panel.submitNumberSeriesOnly();
            awaitCondition(() -> !server.findRequests("PUT", "/voucher-types/" + VOUCHER_TYPE_CUSTOM_ID + "/number-series").isEmpty(), 3000);
            awaitCondition(() -> panel.nsPreviewLabel().getText().contains("TN-INV/00101/26-27"), 3000);
            JsonNode nsReq = server.findRequests("PUT", "/voucher-types/" + VOUCHER_TYPE_CUSTOM_ID + "/number-series").get(0).jsonBody();
            assertEquals("TN-INV/", nsReq.get("prefix").asText());
            assertEquals("MONTHLY", nsReq.get("restartPeriodicity").asText());

            // 2. Price List Multi-Row Slab Table
            panel.activateRoute("MASTER_CREATE:PRICE_LIST");
            awaitCondition(() -> !panel.priceListSlabItemCombo().options().isEmpty(), 3000);
            panel.priceListLevelField().setText("Distributor Tier");
            panel.priceListEffFromField().setText("2026-04-01");
            panel.priceListSlabItemCombo().setSelectedById(STOCK_ITEM_FINISHED_ID);
            panel.priceListSlabFromQtyField().setText("0");
            panel.priceListSlabToQtyField().setText("50");
            panel.priceListSlabRateField().setText("480.00");
            panel.priceListSlabDiscField().setText("2.00");
            panel.addPriceListSlabFromInputs();
            panel.priceListSlabFromQtyField().setText("50");
            panel.priceListSlabToQtyField().setText("200");
            panel.priceListSlabRateField().setText("450.00");
            panel.priceListSlabDiscField().setText("5.00");
            panel.addPriceListSlabFromInputs();
            assertEquals(2, panel.priceListSlabsModel().getRowCount());
            server.requests.clear();
            panel.submitActiveMasterCreateOrAlter();
            awaitCondition(() -> !server.findRequests("POST", "/price-lists").isEmpty(), 3000);
            JsonNode plReq = server.findRequests("POST", "/price-lists").get(0).jsonBody();
            assertEquals("Distributor Tier", plReq.get("priceLevelName").asText());
            assertEquals(2, plReq.get("tiers").size());
            assertEquals(STOCK_ITEM_FINISHED_ID.toString(), plReq.get("tiers").get(0).get("stockItemId").asText());

            // 3. BOM Multi-Row Component Table (blocks self-reference, persists real component UUIDs)
            panel.activateRoute("MASTER_CREATE:BOM");
            awaitCondition(() -> !panel.bomFinishedItemCombo().options().isEmpty()
                && !panel.bomCompItemCombo().options().isEmpty(), 3000);
            panel.bomFinishedItemCombo().setSelectedById(STOCK_ITEM_FINISHED_ID);
            panel.bomNameField().setText("Production Assembly BOM");
            panel.bomOutputQtyField().setText("2.000");
            panel.bomCompItemCombo().setSelectedById(STOCK_ITEM_FINISHED_ID); // self-reference blocked
            panel.addBomComponentFromInputs();
            assertEquals(0, panel.bomComponentsModel().getRowCount());
            assertTrue(panel.errorBannerLabel().getText().contains("cannot reference itself"));
            panel.bomCompItemCombo().setSelectedById(STOCK_ITEM_COMP_ID);
            panel.bomCompQtyField().setText("4.000");
            panel.addBomComponentFromInputs();
            assertEquals(1, panel.bomComponentsModel().getRowCount());
            server.requests.clear();
            panel.submitActiveMasterCreateOrAlter();
            awaitCondition(() -> !server.findRequests("POST", "/boms").isEmpty(), 3000);
            JsonNode bomReq = server.findRequests("POST", "/boms").get(0).jsonBody();
            assertEquals(STOCK_ITEM_FINISHED_ID.toString(), bomReq.get("stockItemId").asText());
            assertEquals(STOCK_ITEM_COMP_ID.toString(), bomReq.get("components").get(0).get("componentItemId").asText());

            // 4. Stock Item Tobacco Deemed MRP rejects <= 0
            panel.activateRoute("MASTER_CREATE:STOCK_ITEM");
            awaitCondition(() -> !panel.stockItemGroupCombo().options().isEmpty(), 3000);
            panel.stockItemNameField().setText("Invalid Tobacco");
            panel.stockItemGroupCombo().setSelectedById(STOCK_GROUP_FG_ID);
            panel.stockItemBaseUomCombo().setSelectedById(UOM_NOS_ID);
            panel.stockItemTobaccoMrpBox().setSelected(true);
            panel.stockItemMrpField().setText("0");
            server.requests.clear();
            panel.submitActiveMasterCreateOrAlter();
            waitForEdt();
            assertTrue(server.findRequests("POST", "/stock-items").isEmpty());
            assertTrue(panel.errorBannerLabel().getText().contains("MRP / Unit > 0"));

            // 5. Multi-GSTIN auto-syncs 38-state dropdown from 2-digit GSTIN prefix
            panel.activateRoute("STATUTORY_CREATE:GST_REGISTRATIONS");
            waitForEdt();
            panel.gstRegGstinField().setText("29AABCU9603R1Z9");
            assertEquals("29-Karnataka", String.valueOf(panel.gstRegStateCombo().getSelectedItem()));
        }
    }

    // =========================================================================
    // GAP-W2-SWG-004: Real Inline Alt+C Create & Ctrl+Enter Alter Modals
    //                 (Server Persistence, In-Place Label Refresh, Inline Errors)
    // =========================================================================

    @Test
    void gap004_realInlineAltCCreateAndCtrlEnterAlterModalsWithServerPersistenceAndLabelRefresh() throws Exception {
        try (MockWave2Server server = new MockWave2Server()) {
            MoneyCraftDesktopFrame frame = createConnectedFrame(server);
            JComponent shell = frame.shellContentPanel();

            // 1. Voucher Entry Alt+C -> real SecondaryMasterModalPanel -> real server groupId UUID -> draft preserved
            frame.showView(MoneyCraftDesktopFrame.VIEW_VOUCHER_ENTRY);
            awaitCondition(() -> !frame.voucherLedgerComboBox().options().isEmpty(), 3000);
            frame.voucherDebitField().setText("42,500.00");
            frame.voucherCreditField().setText("42,500.00");
            frame.setVoucherDraftDirty(true);
            frame.voucherLedgerField().setText("Rapid Inline Party");

            fireKeyStroke(shell, KeyStroke.getKeyStroke(KeyEvent.VK_C, InputEvent.ALT_DOWN_MASK));
            assertEquals("ledger.create", frame.commandRegistry().activeModalContextId().orElseThrow());
            SecondaryMasterModalPanel createModal = frame.activeSecondaryMasterPanel();
            assertNotNull(createModal);
            assertFalse(createModal.isAlterMode());
            awaitCondition(() -> !createModal.primaryParentCombo().options().isEmpty(), 3000);
            createModal.primaryParentCombo().setSelectedById(GROUP_SUNDRY_DEBTORS);

            // Server 409 error must stay open and display RFC 9457 error inline (ZERO err -> {})
            server.forceInlineConflict409.set(true);
            pressModalChar(frame, frame.commandRegistry().currentGeneration(), KeyEvent.VK_S, 's');
            awaitCondition(() -> createModal.errorLabel().getText().contains("Duplicate ledger"), 3000);
            assertEquals("ledger.create", frame.commandRegistry().activeModalContextId().orElseThrow());
            server.forceInlineConflict409.set(false);

            // Now save cleanly -> POST /ledgers with real server UUID, draft intact
            server.requests.clear();
            pressModalChar(frame, frame.commandRegistry().currentGeneration(), KeyEvent.VK_S, 's');
            awaitCondition(() -> frame.commandRegistry().activeModalContextId().isEmpty(), 3000);
            JsonNode inlineLedReq = server.findRequests("POST", "/ledgers").get(0).jsonBody();
            assertEquals("Rapid Inline Party", inlineLedReq.get("name").asText());
            assertEquals(GROUP_SUNDRY_DEBTORS.toString(), inlineLedReq.get("groupId").asText());
            assertEquals("Rapid Inline Party", frame.voucherLedgerField().getText());
            assertEquals("42,500.00", frame.voucherDebitField().getText());
            assertTrue(frame.isVoucherDraftDirty());

            // 2. Voucher Entry Ctrl+Enter on selected ledger -> Alter Modal -> PUT + If-Match -> label refreshes in place!
            frame.voucherLedgerComboBox().setSelectedById(LEDGER_ACME_ID);
            assertEquals("Acme Pharma", frame.voucherLedgerField().getText());
            fireKeyStroke(shell, KeyStroke.getKeyStroke(KeyEvent.VK_ENTER, InputEvent.CTRL_DOWN_MASK));
            assertEquals("ledger.create", frame.commandRegistry().activeModalContextId().orElseThrow());
            SecondaryMasterModalPanel alterModal = frame.activeSecondaryMasterPanel();
            assertNotNull(alterModal);
            assertTrue(alterModal.isAlterMode());
            assertEquals(LEDGER_ACME_ID, alterModal.targetId());
            awaitCondition(() -> !alterModal.primaryParentCombo().options().isEmpty()
                && alterModal.primaryParentCombo().selectedId() != null
                && "Acme Pharma".equals(alterModal.nameField().getText()), 8000);
            SwingUtilities.invokeAndWait(() -> alterModal.nameField().setText("Acme Pharma Enterprise"));
            server.requests.clear();
            SwingUtilities.invokeAndWait(() ->
                pressModalChar(frame, frame.commandRegistry().currentGeneration(), KeyEvent.VK_S, 's')
            );
            awaitCondition(() -> frame.commandRegistry().activeModalContextId().isEmpty()
                && frame.commandRegistry().inFlightMutationCommandId().isEmpty(), 8000);
            List<CapturedRequest> putReqs = server.findRequests("PUT", "/ledgers/" + LEDGER_ACME_ID);
            assertEquals(1, putReqs.size());
            assertEquals("\"v1\"", putReqs.get(0).ifMatch());
            assertEquals(LEDGER_ACME_ID, frame.voucherLedgerComboBox().selectedId());
            assertEquals("Acme Pharma Enterprise", frame.voucherLedgerField().getText());

            // 3. On VIEW_MASTERS, Alt+C on ledgerGroupCombo updates ledgerGroupCombo WITHOUT overwriting voucherLedgerField!
            frame.mastersWorkbenchPanel().activateRoute("MASTER_CREATE:LEDGER");
            frame.showView(MoneyCraftDesktopFrame.VIEW_MASTERS);
            awaitCondition(() -> !frame.mastersWorkbenchPanel().ledgerGroupCombo().options().isEmpty(), 3000);
            frame.mastersWorkbenchPanel().ledgerGroupCombo().triggerInlineCreate();
            SecondaryMasterModalPanel grpModal = frame.activeSecondaryMasterPanel();
            assertNotNull(grpModal);
            assertEquals(SecondaryMasterModalPanel.MasterKind.ACCOUNT_GROUP, grpModal.kind());
            awaitCondition(() -> !grpModal.primaryParentCombo().options().isEmpty(), 8000);
            SwingUtilities.invokeAndWait(() -> {
                grpModal.nameField().setText("Export Debtors");
                grpModal.primaryParentCombo().setSelectedById(GROUP_CURRENT_ASSETS);
            });
            server.requests.clear();
            SwingUtilities.invokeAndWait(() ->
                pressModalChar(frame, frame.commandRegistry().currentGeneration(), KeyEvent.VK_S, 's')
            );
            awaitCondition(() -> frame.commandRegistry().activeModalContextId().isEmpty()
                && frame.commandRegistry().inFlightMutationCommandId().isEmpty(), 8000);
            assertEquals("Export Debtors", frame.mastersWorkbenchPanel().ledgerGroupCombo().selectedName());
            assertEquals("Acme Pharma Enterprise", frame.voucherLedgerField().getText(),
                "Masters Alt+C must NEVER overwrite hidden voucherLedgerField");
        }
    }

    // =========================================================================
    // GAP-W2-SWG-005: StrictMasterComboBox Blocking Spelling Error on Enter,
    //                 Tab & FocusLost (Never Silently Accepts/Clears/Reverts)
    // =========================================================================

    @Test
    void gap005_strictMasterComboBoxBlocksEnterTabAndFocusLostWithSpellingError() throws Exception {
        try (MockWave2Server server = new MockWave2Server()) {
            MoneyCraftDesktopFrame frame = createConnectedFrame(server);
            frame.showView(MoneyCraftDesktopFrame.VIEW_VOUCHER_ENTRY);
            awaitCondition(() -> !frame.voucherLedgerComboBox().options().isEmpty(), 3000);

            StrictMasterComboBox combo = frame.voucherLedgerComboBox();
            combo.editorField().setText("Ghost Unrecognized Ledger");

            // 1. Enter on unmatched text -> Spelling Error, text kept intact, modal raised
            dispatchEditorKey(combo, KeyEvent.VK_ENTER, '\n');
            assertTrue(combo.isSpellingErrorActive());
            assertTrue(combo.lastSpellingErrorMessage().contains("Spelling Error"));
            assertEquals("Ghost Unrecognized Ledger", combo.editorField().getText(),
                "Spelling Error must NOT silently clear or revert user text");
            assertEquals("error.recoverable", frame.commandRegistry().activeModalContextId().orElseThrow());

            // Pressing Alt+C from Spelling Error modal opens inline Create seeded with invalid text!
            KeyEvent altC = new KeyEvent(
                frame.rootPane(), KeyEvent.KEY_PRESSED, System.currentTimeMillis(),
                InputEvent.ALT_DOWN_MASK, KeyEvent.VK_C, 'c'
            );
            frame.dispatchPhysicalKeyEvent(altC, frame.rootPane(), false);
            assertEquals("ledger.create", frame.commandRegistry().activeModalContextId().orElseThrow());
            assertEquals("Ghost Unrecognized Ledger", frame.activeSecondaryMasterPanel().nameField().getText());
            frame.closeModal("ledger.create");

            // 2. Tab on unmatched text -> blocked with Spelling Error
            combo.editorField().setText("Another Unknown Party");
            dispatchEditorKey(combo, KeyEvent.VK_TAB, '\t');
            assertTrue(combo.isSpellingErrorActive());
            assertEquals("error.recoverable", frame.commandRegistry().activeModalContextId().orElseThrow());
            frame.closeModal("error.recoverable");

            // 3. FocusLost on unmatched text -> blocked with Spelling Error
            combo.editorField().setText("Focus Lost Ghost");
            for (var fl : combo.editorField().getFocusListeners()) {
                fl.focusLost(new FocusEvent(combo.editorField(), FocusEvent.FOCUS_LOST, false));
            }
            assertTrue(combo.isSpellingErrorActive());
            assertEquals("error.recoverable", frame.commandRegistry().activeModalContextId().orElseThrow());
            frame.closeModal("error.recoverable");

            // 4. Submit blocked while Spelling Error active; valid prefix + Enter commits cleanly
            frame.setVoucherDraftDirty(true);
            frame.submitVoucherSaveOrAccept(null, null, "journal.saveDraft");
            assertTrue(frame.isVoucherDraftDirty(), "Voucher submit must be blocked while Spelling Error is active");
            if (frame.commandRegistry().activeModalContextId().isPresent()) {
                frame.closeModal("error.recoverable");
            }

            combo.editorField().setText("Acme");
            dispatchEditorKey(combo, KeyEvent.VK_ENTER, '\n');
            assertFalse(combo.isSpellingErrorActive());
            assertEquals(LEDGER_ACME_ID, combo.selectedId());
            assertEquals("Acme Pharma", combo.selectedName());
        }
    }

    // =========================================================================
    // GAP-W2-SWG-006: Canonical Response Parsing, Real Forex Load & Zero Fake
    //                 Offline Seed Rows or Dummy Hardcoded Defaults
    // =========================================================================

    @Test
    void gap006_canonicalDtoParsingRealForexLoadAndCleanEmptyStateZeroFakeDefaults() throws Exception {
        try (MockWave2Server server = new MockWave2Server()) {
            MoneyCraftDesktopFrame frame = createConnectedFrame(server);
            MastersWorkbenchPanel panel = frame.mastersWorkbenchPanel();
            frame.showView(MoneyCraftDesktopFrame.VIEW_MASTERS);

            // 1. Real Forex Rates load from /currencies/{currencyId}/rates
            server.requests.clear();
            panel.activateRoute("MASTER:FOREX_RATES");
            awaitCondition(() -> frame.mastersTableModel().getRowCount() == 1, 3000);
            assertTrue(server.findRequests("GET", "/currencies/" + CURRENCY_USD_ID + "/rates").size() >= 1);
            assertEquals("USD", frame.mastersTableModel().getValueAt(0, 0));
            assertEquals("2026-04-10", frame.mastersTableModel().getValueAt(0, 1));
            assertEquals("84.100000", frame.mastersTableModel().getValueAt(0, 2));

            // 2. Empty server responses render clean "No matching records" with ZERO fake seed rows
            server.returnEmptyLists.set(true);
            for (String route : List.of(
                "MASTER:LEDGER", "MASTER:GODOWN", "MASTER:STOCK_ITEM",
                "MASTER:FOREX_RATES", "STATUTORY:GST_REGISTRATIONS", "STATUTORY:TDS_NATURE"
            )) {
                panel.activateRoute(route);
                awaitCondition(() -> panel.emptyStateLabel().isVisible(), 3000);
                assertEquals(0, frame.mastersTableModel().getRowCount(), "Route " + route + " must have 0 fake rows");
                assertTrue(panel.emptyStateLabel().getText().contains("No matching records"));
            }

            // 3. Verify zero hardcoded dummy default strings remain in fresh forms
            assertFalse(panel.forexStdRateField().getText().contains("83.50"));
            assertFalse(panel.godownNameField().getText().contains("Chennai Manufacturing Unit"));
            assertFalse(panel.stockItemNameField().getText().contains("Widget-FIFO"));
            assertFalse(panel.gstRegGstinField().getText().contains("33AABCU9603R1ZM"));
        }
    }

    // =========================================================================
    // GAP-W2-SWG-007: Collapsible Chart of Accounts Tree (H), Real Alt+F1,
    //                 Search Across Collapsed Ledgers & F10 10-Master Switcher
    // =========================================================================

    @Test
    void gap007_collapsibleCoaTreeAltF1ExpandCollapseSearchCollapsedLedgersAndF10TenMasterSwitcher() throws Exception {
        try (MockWave2Server server = new MockWave2Server()) {
            MoneyCraftDesktopFrame frame = createConnectedFrame(server);
            MastersWorkbenchPanel panel = frame.mastersWorkbenchPanel();
            CoaTreeExplorerPanel coaPanel = panel.coaTreeExplorerPanel();
            JComponent shell = frame.shellContentPanel();

            panel.activateRoute("MASTER:COA_TREE");
            frame.showView(MoneyCraftDesktopFrame.VIEW_MASTERS);
            awaitCondition(() -> coaPanel.tree().getRowCount() >= 1, 3000);

            // 1. Alt+F1 genuinely expands & collapses the hierarchical JTree
            coaPanel.setDetailedExpanded(false);
            int collapsedRows = coaPanel.tree().getRowCount();
            fireKeyStroke(shell, KeyStroke.getKeyStroke(KeyEvent.VK_F1, InputEvent.ALT_DOWN_MASK));
            assertTrue(coaPanel.isDetailedExpanded());
            int expandedRows = coaPanel.tree().getRowCount();
            assertTrue(expandedRows > collapsedRows, "Alt+F1 must expand JTree branches (" + expandedRows + " > " + collapsedRows + ")");

            fireKeyStroke(shell, KeyStroke.getKeyStroke(KeyEvent.VK_F1, InputEvent.ALT_DOWN_MASK));
            assertFalse(coaPanel.isDetailedExpanded());
            assertEquals(collapsedRows, coaPanel.tree().getRowCount());

            // 2. Search matches leaf ledger "Acme Pharma" even while collapsed (auto-expands ancestors!)
            coaPanel.searchField().setText("Acme Pharma");
            waitForEdt();
            assertTrue(coaPanel.tree().getRowCount() >= 3, "Search must auto-expand ancestor branches to reveal leaf ledger");
            coaPanel.selectRowByName("Acme Pharma");
            assertEquals(LEDGER_ACME_ID, coaPanel.selectedEntry().orElseThrow().id());

            // 3. Direct Alt+Q from CoA opens MCA Edit Log Redline Modal for selected leaf Ledger!
            fireKeyStroke(shell, KeyStroke.getKeyStroke(KeyEvent.VK_Q, InputEvent.ALT_DOWN_MASK));
            awaitCondition(() -> frame.activeEditLogRedlinePanel() != null
                && frame.activeEditLogRedlinePanel().versionsTableModel().getRowCount() == 2, 3000);
            assertEquals("LEDGER", frame.activeEditLogRedlinePanel().entityType());
            assertEquals(LEDGER_ACME_ID, frame.activeEditLogRedlinePanel().entityId());
            frame.closeModal("message.details");

            // 4. F10 switches through ALL 10 CoA master views without switching to Memorandum voucher!
            coaPanel.searchField().setText("");
            Set<CoaTreeExplorerPanel.CoaMasterView> visitedViews = new LinkedHashSet<>();
            visitedViews.add(coaPanel.activeMasterView());
            for (int i = 0; i < CoaTreeExplorerPanel.CoaMasterView.values().length; i++) {
                fireKeyStroke(shell, KeyStroke.getKeyStroke(KeyEvent.VK_F10, 0));
                waitForEdt();
                assertEquals(MoneyCraftDesktopFrame.VIEW_MASTERS, frame.activeViewName(),
                    "F10 on CoA Explorer must switch CoA master views, not leave for Memorandum voucher");
                visitedViews.add(coaPanel.activeMasterView());
            }
            assertEquals(10, visitedViews.size(), "F10 must cover all 10 CoA master views");
        }
    }

    // =========================================================================
    // GAP-W2-SWG-008: Contextual Alt+Q MCA Edit Log Redline Modal (All 17 Types,
    //                 Real Entity ID, Show Altered Only Default & F12 Toggle)
    // =========================================================================

    @Test
    void gap008_contextualAltQEditLogRedlineModalAllEntityTypesDefaultAlteredOnlyAndF12Toggle() throws Exception {
        assertEquals(17, EditLogRedlinePanel.SUPPORTED_ENTITY_TYPES.size());
        assertTrue(EditLogRedlinePanel.SUPPORTED_ENTITY_TYPES.containsAll(List.of(
            "VOUCHER", "LEDGER", "ACCOUNT_GROUP", "STOCK_ITEM", "STOCK_GROUP", "STOCK_CATEGORY",
            "GODOWN", "UOM", "VOUCHER_TYPE", "COST_CENTRE", "GST_REGISTRATION", "COMPANY",
            "CURRENCY", "COST_CATEGORY", "PRICE_LIST", "BOM", "TDS_NATURE"
        )));

        try (MockWave2Server server = new MockWave2Server()) {
            MoneyCraftDesktopFrame frame = createConnectedFrame(server);
            MastersWorkbenchPanel panel = frame.mastersWorkbenchPanel();
            JComponent shell = frame.shellContentPanel();

            // 1. Alt+Q on TDS Nature master fetches /edit-log/TDS_NATURE/{TDS_NATURE_ID}/versions
            panel.activateRoute("STATUTORY_ALTER:TDS_NATURE");
            frame.showView(MoneyCraftDesktopFrame.VIEW_MASTERS);
            awaitCondition(() -> frame.mastersTableModel().getRowCount() == 1, 3000);
            server.requests.clear();
            fireKeyStroke(shell, KeyStroke.getKeyStroke(KeyEvent.VK_Q, InputEvent.ALT_DOWN_MASK));
            awaitCondition(() -> frame.activeEditLogRedlinePanel() != null
                && frame.activeEditLogRedlinePanel().versionsTableModel().getRowCount() == 2, 3000);

            assertTrue(server.findRequests("GET", "/edit-log/TDS_NATURE/" + TDS_NATURE_ID + "/versions").size() == 1);
            assertTrue(server.requests.stream().noneMatch(r -> r.path().contains("fb3a3957-f63e-4cd7-9b12-64eb27b7e1b5")),
                "Static fallback UUID must NEVER be queried");

            // 2. Defaults to Show Altered Values Only = true (2 altered fields, excluding unchanged currencyCode)
            EditLogRedlinePanel redline = frame.activeEditLogRedlinePanel();
            assertTrue(redline.isShowAlteredOnly());
            assertEquals(2, redline.diffTableModel().getRowCount());

            // 3. Physical F12 toggles Show Altered Only -> false (now includes unchanged currencyCode -> 3 rows)
            KeyEvent f12 = new KeyEvent(
                frame.rootPane(), KeyEvent.KEY_PRESSED, System.currentTimeMillis(), 0, KeyEvent.VK_F12, KeyEvent.CHAR_UNDEFINED
            );
            frame.dispatchPhysicalKeyEvent(f12, frame.rootPane(), false);
            assertFalse(redline.isShowAlteredOnly());
            assertEquals(3, redline.diffTableModel().getRowCount());

            frame.dispatchPhysicalKeyEvent(new KeyEvent(
                frame.rootPane(), KeyEvent.KEY_PRESSED, System.currentTimeMillis(), 0, KeyEvent.VK_F12, KeyEvent.CHAR_UNDEFINED
            ), frame.rootPane(), false);
            assertTrue(redline.isShowAlteredOnly());
            assertEquals(2, redline.diffTableModel().getRowCount());
            frame.closeModal("message.details");
        }
    }

    // =========================================================================
    // GAP-W2-SWG-009: Typed DTOs, Price Lookup Params, Gateway Mnemonic Alignment,
    //                 ?includeInactive Toggle & Master Form editor.dirty Guard
    // =========================================================================

    @Test
    void gap009_typedDtosPriceLookupParamsGatewayMnemonicAlignmentShowInactiveAndMasterDirtyGuard() throws Exception {
        // 1. Gateway Mnemonic Alignment (Doc 59 §2.3)
        GatewayCascadeTree tree = new GatewayCascadeTree();
        tree.activateByMnemonic('C'); // Create
        tree.activateByMnemonic('A'); // Accounting Masters
        GatewayCascadeTree.DrillOutcome forexOut = tree.activateByMnemonic('R');
        assertEquals("MASTER_CREATE:FOREX_RATES", forexOut.leafTargetActionId());
        assertEquals("MASTER_CREATE:COST_CATEGORY", tree.activateByMnemonic('Y').leafTargetActionId());
        assertEquals("MASTER_CREATE:COST_CENTRE", tree.activateByMnemonic('O').leafTargetActionId());

        tree.resetToRoot();
        tree.activateByMnemonic('C'); // Create
        tree.activateByMnemonic('I'); // Inventory Masters
        assertEquals("MASTER_CREATE:GODOWN", tree.activateByMnemonic('D').leafTargetActionId());

        try (MockWave2Server server = new MockWave2Server()) {
            MoneyCraftDesktopFrame frame = createConnectedFrame(server);
            MastersWorkbenchPanel panel = frame.mastersWorkbenchPanel();

            // 2. Price Lookup Query Params (priceLevelName, asOfDate, qty)
            DesktopApiClient api = new DesktopApiClient(
                DesktopClientConfig.loopbackTestConfig(server.baseUri()),
                () -> Optional.of("tok")
            );
            MasterDtos.PriceLookupDto lookup = api.lookupPriceListRateTyped(
                COMPANY_ID, "Wholesale", STOCK_ITEM_FINISHED_ID, LocalDate.of(2026, 4, 15), new BigDecimal("25")
            ).join();
            assertEquals(new BigDecimal("425.00"), lookup.rate());
            assertEquals(new BigDecimal("7.50"), lookup.discountPct());
            CapturedRequest lookupReq = server.findRequests("GET", "/price-lists/lookup").get(0);
            assertTrue(lookupReq.query().contains("priceLevelName=Wholesale"));
            assertTrue(lookupReq.query().contains("asOfDate=2026-04-15"));
            assertTrue(lookupReq.query().contains("qty=25"));

            // 3. Show Inactive toggle sends ?includeInactive=true
            panel.activateRoute("MASTER:LEDGER");
            frame.showView(MoneyCraftDesktopFrame.VIEW_MASTERS);
            awaitCondition(() -> frame.mastersTableModel().getRowCount() == 2, 3000);
            server.requests.clear();
            panel.showInactiveCheckBox().doClick();
            awaitCondition(() -> server.findRequests("GET", "/ledgers").stream()
                .anyMatch(r -> r.query().contains("includeInactive=true")), 3000);

            // 4. Master Form Dirty Guard (editor.dirty on Escape -> Stay keeps edits, Discard exits to Gateway)
            panel.activateRoute("MASTER_CREATE:LEDGER");
            waitForEdt();
            assertFalse(panel.isFormDirty());
            panel.ledgerNameField().setText("Unsaved Master Edit");
            assertTrue(panel.isFormDirty());
            assertTrue(frame.isCurrentEditorDirty());

            frame.handleEscapeKey();
            assertEquals("editor.dirty", frame.commandRegistry().activeModalContextId().orElseThrow());
            pressModalChar(frame, frame.commandRegistry().currentGeneration(), KeyEvent.VK_T, 't'); // Stay
            assertEquals(MoneyCraftDesktopFrame.VIEW_MASTERS, frame.activeViewName());
            assertEquals("Unsaved Master Edit", panel.ledgerNameField().getText());
            assertTrue(panel.isFormDirty());

            frame.handleEscapeKey();
            assertEquals("editor.dirty", frame.commandRegistry().activeModalContextId().orElseThrow());
            pressModalChar(frame, frame.commandRegistry().currentGeneration(), KeyEvent.VK_D, 'd'); // Discard
            assertEquals(MoneyCraftDesktopFrame.VIEW_GATEWAY, frame.activeViewName());
            assertFalse(panel.isFormDirty());

            // Verify VersionedResponse<LedgerDto> deserializes all Wave 2 LedgerResponse fields cleanly
            VersionedResponse<com.raster.moneycraft.desktop.client.dto.LedgerDto> ledResp =
                api.getLedger(COMPANY_ID, LEDGER_ACME_ID).join();
            assertEquals(new BigDecimal("1.50"), ledResp.body().cessRatePct());
            assertEquals("BY_VALUE", ledResp.body().appropriationBasis());
            assertEquals("SMALL", ledResp.body().msmeRegistrationType());
            assertEquals("CERT-197", ledResp.body().lowerTdsCertificateNo());
            assertEquals("XXXX1234", ledResp.body().bankDetails().accountNumber());
        }
    }

    // =========================================================================
    // RETRY ROUND 1: Cross-Layer Server Enum Parity, Voucher Flags, Bank Edit
    //                Preservation & BOM RAW_MATERIAL (DEFECT-W2-001..004, 006)
    // =========================================================================

    @Test
    void retryRound1_defects001to004And006_exactServerEnumParityVoucherFlagsBankPreservationAndBomRawMaterial()
        throws Exception {
        Set<String> serverValidNumbering = Set.of(
            "AUTOMATIC_RETAIN_NUMBERS", "AUTOMATIC_RENUMBER", "AUTOMATIC_MANUAL_OVERRIDE",
            "MULTI_USER_AUTO", "MANUAL", "NONE"
        );
        Set<String> serverValidApproval = Set.of("SINGLE_STEP", "FOUR_EYES");
        Set<String> serverValidAppropBasis = Set.of("", "BY_VALUE", "BY_QTY");
        Set<String> serverValidRounding = Set.of("NONE", "NORMAL_HALF_UP", "UPWARD", "DOWNWARD");
        Set<String> serverValidStockGstApp = Set.of("APPLICABLE", "NOT_APPLICABLE", "EXEMPT", "NIL_RATED", "NON_GST");
        Set<String> serverValidBomRoles = Set.of("RAW_MATERIAL", "CO_PRODUCT", "BY_PRODUCT", "SCRAP");

        try (MockWave2Server server = new MockWave2Server()) {
            MoneyCraftDesktopFrame frame = createConnectedFrame(server);
            MastersWorkbenchPanel panel = frame.mastersWorkbenchPanel();
            frame.showView(MoneyCraftDesktopFrame.VIEW_MASTERS);

            // DEFECT-W2-001: Voucher Type numberingMethod & approvalPolicy strictly match VoucherTypeService allowlists
            assertEquals(serverValidNumbering, comboItems(panel.voucherTypeNumberingCombo()));
            assertEquals(serverValidApproval, comboItems(panel.voucherTypeApprovalCombo()));
            assertFalse(comboItems(panel.voucherTypeNumberingCombo()).contains("AUTOMATIC"));
            assertFalse(comboItems(panel.voucherTypeApprovalCombo()).contains("NONE"));

            // DEFECT-W2-002: Category-sensitive defaults on Create & full preservation on Alter
            panel.activateRoute("MASTER_CREATE:VOUCHER_TYPE");
            waitForEdt();
            assertEquals("AUTOMATIC_RETAIN_NUMBERS", panel.voucherTypeNumberingCombo().getSelectedItem());
            assertEquals("SINGLE_STEP", panel.voucherTypeApprovalCombo().getSelectedItem());
            panel.voucherTypeCategoryCombo().setSelectedItem("STOCK_JOURNAL");
            assertFalse(panel.vtPostsAccountingBox().isSelected());
            assertTrue(panel.vtMovesInventoryBox().isSelected());
            panel.voucherTypeCategoryCombo().setSelectedItem("MEMORANDUM");
            assertFalse(panel.vtPostsAccountingBox().isSelected());
            assertFalse(panel.vtMovesInventoryBox().isSelected());
            panel.voucherTypeCategoryCombo().setSelectedItem("SALES");
            assertTrue(panel.vtPostsAccountingBox().isSelected());
            assertTrue(panel.vtMovesInventoryBox().isSelected());

            panel.activateRoute("MASTER_ALTER:VOUCHER_TYPE");
            awaitCondition(() -> frame.mastersTableModel().getRowCount() == 2, 3000);
            panel.mastersTable().setRowSelectionInterval(0, 0);
            awaitCondition(() -> "Tax Invoice".equals(panel.voucherTypeNameField().getText()), 3000);
            assertTrue(panel.vtPostsAccountingBox().isSelected());
            assertTrue(panel.vtMovesInventoryBox().isSelected());
            assertEquals("FOUR_EYES", panel.voucherTypeApprovalCombo().getSelectedItem());
            server.requests.clear();
            panel.submitActiveMasterCreateOrAlter();
            awaitCondition(() -> !server.findRequests("PUT", "/voucher-types/" + VOUCHER_TYPE_CUSTOM_ID).isEmpty(), 3000);
            JsonNode vtPut = server.findRequests("PUT", "/voucher-types/" + VOUCHER_TYPE_CUSTOM_ID).get(0).jsonBody();
            assertTrue(serverValidNumbering.contains(vtPut.get("numberingMethod").asText()));
            assertEquals("FOUR_EYES", vtPut.get("approvalPolicy").asText());
            assertTrue(vtPut.get("postsAccountingEntries").asBoolean());
            assertTrue(vtPut.get("movesInventory").asBoolean());
            assertEquals("F8", vtPut.get("shortcutKey").asText());

            // DEFECT-W2-003: Ledger appropriationBasis/roundingMethod allowlists + masked bank account keeps branch/IFSC/UPI edits
            assertEquals(serverValidAppropBasis, comboItems(panel.ledgerAppropriationBasisCombo()));
            assertEquals(serverValidRounding, comboItems(panel.ledgerRoundingMethodCombo()));
            assertFalse(comboItems(panel.ledgerAppropriationBasisCombo()).contains("NOT_APPLICABLE"));
            assertFalse(comboItems(panel.ledgerRoundingMethodCombo()).contains("NOT_APPLICABLE"));

            panel.activateRoute("MASTER_ALTER:LEDGER");
            awaitCondition(() -> frame.mastersTableModel().getRowCount() == 2
                && "XXXX1234".equals(panel.ledgerBankAccountField().getText()), 3000);
            panel.ledgerBankBranchField().setText("Adyar Main");
            panel.ledgerBankIfscField().setText("HDFC0009999");
            panel.ledgerBankUpiField().setText("acme.adyar@hdfcbank");
            server.requests.clear();
            panel.submitActiveMasterCreateOrAlter();
            awaitCondition(() -> !server.findRequests("PUT", "/ledgers/" + LEDGER_ACME_ID).isEmpty(), 3000);
            JsonNode ledPut = server.findRequests("PUT", "/ledgers/" + LEDGER_ACME_ID).get(0).jsonBody();
            assertTrue(ledPut.get("bankDetails").get("accountNumber").isNull(),
                "Masked account must be transmitted as null so LedgerService preserves bank_account_siv");
            assertEquals("Adyar Main", ledPut.get("bankDetails").get("branch").asText());
            assertEquals("HDFC0009999", ledPut.get("bankDetails").get("ifscCode").asText());
            assertEquals("acme.adyar@hdfcbank", ledPut.get("bankDetails").get("upiId").asText());
            assertTrue(serverValidRounding.contains(ledPut.get("roundingMethod").asText()));

            // DEFECT-W2-004: Stock Item gstApplicability matches InventoryMasterService.VALID_GST_APPLICABILITY (NO "UNDEFINED")
            assertEquals(serverValidStockGstApp, comboItems(panel.stockItemGstAppCombo()));
            assertFalse(comboItems(panel.stockItemGstAppCombo()).contains("UNDEFINED"));

            // DEFECT-W2-006: BOM componentType includes RAW_MATERIAL and round-trips cleanly
            assertEquals(serverValidBomRoles, comboItems(panel.bomCompRoleCombo()));
            panel.activateRoute("MASTER_ALTER:BOM");
            awaitCondition(() -> panel.bomComponentsModel().getRowCount() == 1, 3000);
            assertEquals("RAW_MATERIAL", panel.bomComponentsModel().getValueAt(0, 2));
        }
    }

    // =========================================================================
    // RETRY ROUND 1: Inline Ctrl+Enter Alter Non-Shown Field Preservation Across
    //                All 5 Kinds (DEFECT-W2-005) & Gateway Show More/Inactive (007)
    // =========================================================================

    @Test
    void retryRound1_defect005And007_inlineAlterPreservesAllUnshownFieldsAndGatewayShowMoreInactiveToggles()
        throws Exception {
        try (MockWave2Server server = new MockWave2Server()) {
            MoneyCraftDesktopFrame frame = createConnectedFrame(server);

            // 1. STOCK_ITEM inline Ctrl+Enter Alter preserves opening stock, alt UOM, std cost, gstApplicability, cessRatePct
            frame.openInlineMasterModal(
                SecondaryMasterModalPanel.MasterKind.STOCK_ITEM, true, STOCK_ITEM_FINISHED_ID, "Pump Assembly", saved -> { }
            );
            SecondaryMasterModalPanel siModal = frame.activeSecondaryMasterPanel();
            awaitCondition(() -> "PA-100".equals(siModal.aliasOrCodeField().getText()), 3000);
            siModal.nameField().setText("Pump Assembly V2");
            server.requests.clear();
            pressModalChar(frame, frame.commandRegistry().currentGeneration(), KeyEvent.VK_S, 's');
            awaitCondition(() -> frame.commandRegistry().activeModalContextId().isEmpty(), 3000);
            JsonNode siPut = server.findRequests("PUT", "/stock-items/" + STOCK_ITEM_FINISHED_ID).get(0).jsonBody();
            assertEquals("Pump Assembly V2", siPut.get("name").asText());
            assertEquals("PA-01", siPut.get("aliasCode").asText());
            assertEquals("Hydraulic Pump Assembly", siPut.get("description").asText());
            assertEquals(UOM_BOX_ID.toString(), siPut.get("alternateUomId").asText());
            assertEquals("12", siPut.get("conversionNumerator").asText());
            assertEquals("LAST_SALE_PRICE", siPut.get("marketValuationMethod").asText());
            assertEquals("410.00", siPut.get("standardCost").asText());
            assertEquals("620.00", siPut.get("standardSellingPrice").asText());
            assertEquals("10.000", siPut.get("openingQty").asText());
            assertEquals("500.00", siPut.get("openingRate").asText());
            assertEquals("5000.00", siPut.get("openingValue").asText());
            assertEquals(GODOWN_MAIN_ID.toString(), siPut.get("openingGodownId").asText());
            assertEquals("B-01", siPut.get("openingBatchName").asText());
            assertEquals("EXEMPT", siPut.get("gstApplicability").asText());
            assertEquals("CAPITAL_GOODS", siPut.get("gstSupplyType").asText());
            assertEquals("2.50", siPut.get("cessRatePct").asText());

            // 2. ACCOUNT_GROUP inline Alter preserves netDebitCreditForReporting, usedForCalculation, methodToAllocatePurchase, scheduleIiiLineCode
            frame.openInlineMasterModal(
                SecondaryMasterModalPanel.MasterKind.ACCOUNT_GROUP, true, GROUP_SUNDRY_DEBTORS, "Sundry Debtors", saved -> { }
            );
            SecondaryMasterModalPanel grpModal = frame.activeSecondaryMasterPanel();
            awaitCondition(() -> "SD".equals(grpModal.aliasOrCodeField().getText()), 3000);
            grpModal.nameField().setText("Trade Receivables");
            server.requests.clear();
            pressModalChar(frame, frame.commandRegistry().currentGeneration(), KeyEvent.VK_S, 's');
            awaitCondition(() -> frame.commandRegistry().activeModalContextId().isEmpty(), 3000);
            JsonNode grpPut = server.findRequests("PUT", "/account-groups/" + GROUP_SUNDRY_DEBTORS).get(0).jsonBody();
            assertTrue(grpPut.get("netDebitCreditForReporting").asBoolean());
            assertTrue(grpPut.get("usedForCalculation").asBoolean());
            assertEquals("APPROPRIATE_BY_VALUE", grpPut.get("methodToAllocatePurchase").asText());
            assertEquals("CA-TR", grpPut.get("scheduleIiiLineCode").asText());

            // 3. VOUCHER_TYPE inline Alter preserves postsAccountingEntries, movesInventory, approvalPolicy, shortcutKey, all flags
            frame.openInlineMasterModal(
                SecondaryMasterModalPanel.MasterKind.VOUCHER_TYPE, true, VOUCHER_TYPE_CUSTOM_ID, "Tax Invoice", saved -> { }
            );
            SecondaryMasterModalPanel vtModal = frame.activeSecondaryMasterPanel();
            awaitCondition(() -> "TINV".equals(vtModal.aliasOrCodeField().getText()), 3000);
            assertEquals(Set.of(
                "AUTOMATIC_RETAIN_NUMBERS", "AUTOMATIC_RENUMBER", "AUTOMATIC_MANUAL_OVERRIDE",
                "MULTI_USER_AUTO", "MANUAL", "NONE"
            ), comboItems(vtModal.modeOrTypeCombo()));
            vtModal.nameField().setText("Tax Invoice Pro");
            server.requests.clear();
            pressModalChar(frame, frame.commandRegistry().currentGeneration(), KeyEvent.VK_S, 's');
            awaitCondition(() -> frame.commandRegistry().activeModalContextId().isEmpty(), 3000);
            JsonNode vtPut = server.findRequests("PUT", "/voucher-types/" + VOUCHER_TYPE_CUSTOM_ID).get(0).jsonBody();
            assertEquals("FOUR_EYES", vtPut.get("approvalPolicy").asText());
            assertTrue(vtPut.get("postsAccountingEntries").asBoolean());
            assertTrue(vtPut.get("movesInventory").asBoolean());
            assertEquals("ITEM_INVOICE", vtPut.get("defaultEntryMode").asText());
            assertTrue(vtPut.get("allowZeroValued").asBoolean());
            assertTrue(vtPut.get("isOptionalByDefault").asBoolean());
            assertTrue(vtPut.get("allowNarrationPerLedger").asBoolean());
            assertTrue(vtPut.get("printAfterSave").asBoolean());
            assertTrue(vtPut.get("isManufacturingJournal").asBoolean());
            assertEquals("F8", vtPut.get("shortcutKey").asText());

            // 4. CURRENCY inline Alter preserves decimalSymbol, suffixSymbolToAmount, addSpaceBetweenAmountAndSymbol
            frame.openInlineMasterModal(
                SecondaryMasterModalPanel.MasterKind.CURRENCY, true, CURRENCY_USD_ID, "British Pound", saved -> { }
            );
            SecondaryMasterModalPanel curModal = frame.activeSecondaryMasterPanel();
            awaitCondition(() -> "GBP".equals(curModal.aliasOrCodeField().getText()), 3000);
            curModal.nameField().setText("Pound Sterling");
            server.requests.clear();
            pressModalChar(frame, frame.commandRegistry().currentGeneration(), KeyEvent.VK_S, 's');
            awaitCondition(() -> frame.commandRegistry().activeModalContextId().isEmpty(), 3000);
            JsonNode curPut = server.findRequests("PUT", "/currencies/" + CURRENCY_USD_ID).get(0).jsonBody();
            assertEquals("Pence", curPut.get("decimalSymbol").asText());
            assertTrue(curPut.get("suffixSymbolToAmount").asBoolean());
            assertFalse(curPut.get("addSpaceBetweenAmountAndSymbol").asBoolean());

            // 5. GODOWN inline Alter preserves thirdPartyStockWithUs
            frame.openInlineMasterModal(
                SecondaryMasterModalPanel.MasterKind.GODOWN, true, GODOWN_SOUTH_ID, "South Warehouse", saved -> { }
            );
            SecondaryMasterModalPanel gdnModal = frame.activeSecondaryMasterPanel();
            awaitCondition(() -> "SW".equals(gdnModal.aliasOrCodeField().getText()), 3000);
            gdnModal.statutoryOrHsnField().setText("Madurai Hub");
            server.requests.clear();
            pressModalChar(frame, frame.commandRegistry().currentGeneration(), KeyEvent.VK_S, 's');
            awaitCondition(() -> frame.commandRegistry().activeModalContextId().isEmpty(), 3000);
            JsonNode gdnPut = server.findRequests("PUT", "/godowns/" + GODOWN_SOUTH_ID).get(0).jsonBody();
            assertTrue(gdnPut.get("thirdPartyStockWithUs").asBoolean());

            // 6. DEFECT-W2-007: Gateway Create & Alter expose Show More ('M') and Show Inactive ('X') toggles
            frame.gatewayTree().resetToRoot();
            frame.triggerGatewayMnemonic('C');
            assertFalse(frame.gatewayTree().isShowMoreMasters());
            assertFalse(frame.gatewayTree().isShowInactiveMasters());
            frame.triggerGatewayMnemonic('M');
            assertTrue(frame.gatewayTree().isShowMoreMasters());
            frame.triggerGatewayMnemonic('X');
            assertTrue(frame.gatewayTree().isShowInactiveMasters());
            assertTrue(frame.mastersWorkbenchPanel().showInactiveCheckBox().isSelected());

            frame.gatewayTree().resetToRoot();
            frame.triggerGatewayMnemonic('A');
            assertEquals("GATEWAY_TOGGLE:SHOW_MORE", frame.gatewayTree().activateByMnemonic('M').leafTargetActionId());
            assertEquals("GATEWAY_TOGGLE:SHOW_INACTIVE", frame.gatewayTree().activateByMnemonic('X').leafTargetActionId());
        }
    }

    private static Set<String> comboItems(javax.swing.JComboBox<String> combo) {
        Set<String> items = new LinkedHashSet<>();
        for (int i = 0; i < combo.getItemCount(); i++) {
            items.add(combo.getItemAt(i));
        }
        return items;
    }

    // -------------------------------------------------------------------------
    // Test Helpers
    // -------------------------------------------------------------------------

    private static void dispatchEditorKey(StrictMasterComboBox combo, int keyCode, char keyChar) {
        KeyEvent evt = new KeyEvent(
            combo.editorField(), KeyEvent.KEY_PRESSED, System.currentTimeMillis(), 0, keyCode, keyChar
        );
        for (var kl : combo.editorField().getKeyListeners()) {
            kl.keyPressed(evt);
        }
    }

    private static void pressModalChar(MoneyCraftDesktopFrame frame, long generation, int keyCode, char keyChar) {
        KeyEvent pressed = new KeyEvent(
            frame.rootPane(), KeyEvent.KEY_PRESSED, System.currentTimeMillis(), 0, keyCode, keyChar
        );
        KeyEvent released = new KeyEvent(
            frame.rootPane(), KeyEvent.KEY_RELEASED, System.currentTimeMillis() + 1, 0, keyCode, keyChar
        );
        frame.dispatchKeyToActiveModal(pressed, frame.rootPane(), false, generation);
        frame.dispatchKeyToActiveModal(released, frame.rootPane(), false, generation);
    }

    private static void fireKeyStroke(JComponent scopedContainer, KeyStroke keyStroke) {
        InputMap map = scopedContainer.getInputMap(JComponent.WHEN_ANCESTOR_OF_FOCUSED_COMPONENT);
        Object actionKey = map.get(keyStroke);
        assertNotNull(actionKey, "Expected registered InputMap binding for " + keyStroke);
        Action action = scopedContainer.getActionMap().get(actionKey);
        assertNotNull(action, "Expected ActionMap entry for " + actionKey);
        action.actionPerformed(new ActionEvent(scopedContainer, ActionEvent.ACTION_PERFORMED, actionKey.toString()));
    }

    private static void waitForEdt() {
        try {
            SwingUtilities.invokeAndWait(() -> { });
            Thread.sleep(60L);
            SwingUtilities.invokeAndWait(() -> { });
        } catch (Exception ignored) {
            // Headless EDT drain best effort
        }
    }

    private static void awaitCondition(BooleanSupplier condition, long timeoutMs) throws Exception {
        long effectiveTimeoutMs = Math.max(timeoutMs, 8000L);
        long deadline = System.currentTimeMillis() + effectiveTimeoutMs;
        while (System.currentTimeMillis() < deadline) {
            boolean[] satisfied = new boolean[1];
            SwingUtilities.invokeAndWait(() -> satisfied[0] = condition.getAsBoolean());
            if (satisfied[0]) {
                return;
            }
            Thread.sleep(25L);
        }
        boolean[] finalCheck = new boolean[1];
        SwingUtilities.invokeAndWait(() -> finalCheck[0] = condition.getAsBoolean());
        assertTrue(finalCheck[0], "Condition not satisfied within " + effectiveTimeoutMs + "ms");
    }
}
