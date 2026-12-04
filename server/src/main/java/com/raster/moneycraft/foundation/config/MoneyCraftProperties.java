package com.raster.moneycraft.foundation.config;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "moneycraft")
public class MoneyCraftProperties {

    private String version = "1.0.0-SNAPSHOT";
    private UUID installationId = UUID.fromString("00000000-0000-4000-8000-000000000000");
    private String baseUrl = "https://localhost:18443";
    private final Flyway flyway = new Flyway();
    private final Migrator migrator = new Migrator();
    private final Webauthn webauthn = new Webauthn();
    private final Security security = new Security();
    private final Crypto crypto = new Crypto();
    private final Connector connector = new Connector();
    private final Migration migration = new Migration();

    public String getVersion() {
        return version;
    }

    public void setVersion(String version) {
        this.version = version;
    }

    public UUID getInstallationId() {
        return installationId;
    }

    public void setInstallationId(UUID installationId) {
        this.installationId = installationId;
    }

    public String getBaseUrl() {
        return baseUrl;
    }

    public void setBaseUrl(String baseUrl) {
        this.baseUrl = baseUrl;
    }

    public Flyway getFlyway() {
        return flyway;
    }

    public Migrator getMigrator() {
        return migrator;
    }

    public Webauthn getWebauthn() {
        return webauthn;
    }

    public Security getSecurity() {
        return security;
    }

    public Crypto getCrypto() {
        return crypto;
    }

    public Connector getConnector() {
        return connector;
    }

    public Migration getMigration() {
        return migration;
    }

    public static class Flyway {
        private boolean enabled = true;

        public boolean isEnabled() {
            return enabled;
        }

        public void setEnabled(boolean enabled) {
            this.enabled = enabled;
        }
    }

    public static class Migrator {
        private boolean only;
        private boolean exitOnComplete;

        public boolean isOnly() {
            return only;
        }

        public void setOnly(boolean only) {
            this.only = only;
        }

        public boolean isExitOnComplete() {
            return exitOnComplete;
        }

        public void setExitOnComplete(boolean exitOnComplete) {
            this.exitOnComplete = exitOnComplete;
        }
    }

    public static class Webauthn {
        private String rpId = "localhost";
        private String rpName = "MoneyCraft";
        private List<String> allowedOrigins = new ArrayList<>();

        public String getRpId() {
            return rpId;
        }

        public void setRpId(String rpId) {
            this.rpId = rpId;
        }

        public String getRpName() {
            return rpName;
        }

        public void setRpName(String rpName) {
            this.rpName = rpName;
        }

        public List<String> getAllowedOrigins() {
            return allowedOrigins;
        }

        public void setAllowedOrigins(List<String> allowedOrigins) {
            this.allowedOrigins = allowedOrigins;
        }
    }

    public static class Security {
        private boolean cookieSecure = true;
        private String initialSuperAdminUsername = "";
        private String providerConfigPath = "";
        private String providerCustodianPublicKey = "";
        private boolean allowTestProviderProfile;
        private boolean enforceAdminStepUp;
        private Map<String, String> secretRegistry = new LinkedHashMap<>();
        private Map<String, String> evidenceRegistry = new LinkedHashMap<>();
        private final Argon2 argon2 = new Argon2();

        public boolean isCookieSecure() {
            return cookieSecure;
        }

        public void setCookieSecure(boolean cookieSecure) {
            this.cookieSecure = cookieSecure;
        }

        public String getInitialSuperAdminUsername() {
            return initialSuperAdminUsername;
        }

        public void setInitialSuperAdminUsername(String initialSuperAdminUsername) {
            this.initialSuperAdminUsername = initialSuperAdminUsername;
        }

        public String getProviderConfigPath() {
            return providerConfigPath;
        }

        public void setProviderConfigPath(String providerConfigPath) {
            this.providerConfigPath = providerConfigPath;
        }

        public String getProviderCustodianPublicKey() {
            return providerCustodianPublicKey;
        }

        public void setProviderCustodianPublicKey(String providerCustodianPublicKey) {
            this.providerCustodianPublicKey = providerCustodianPublicKey;
        }

        public boolean isAllowTestProviderProfile() {
            return allowTestProviderProfile;
        }

        public void setAllowTestProviderProfile(boolean allowTestProviderProfile) {
            this.allowTestProviderProfile = allowTestProviderProfile;
        }

        public boolean isEnforceAdminStepUp() {
            return enforceAdminStepUp;
        }

        public void setEnforceAdminStepUp(boolean enforceAdminStepUp) {
            this.enforceAdminStepUp = enforceAdminStepUp;
        }

        public Map<String, String> getSecretRegistry() {
            return secretRegistry;
        }

        public void setSecretRegistry(Map<String, String> secretRegistry) {
            this.secretRegistry = secretRegistry;
        }

        public Map<String, String> getEvidenceRegistry() {
            return evidenceRegistry;
        }

        public void setEvidenceRegistry(Map<String, String> evidenceRegistry) {
            this.evidenceRegistry = evidenceRegistry;
        }

        public Argon2 getArgon2() {
            return argon2;
        }
    }

    public static class Argon2 {
        private int saltLength = 16;
        private int hashLength = 32;
        private int parallelism = 1;
        private int memoryKib = 65536;
        private int iterations = 3;

        public int getSaltLength() {
            return saltLength;
        }

        public void setSaltLength(int saltLength) {
            this.saltLength = saltLength;
        }

        public int getHashLength() {
            return hashLength;
        }

        public void setHashLength(int hashLength) {
            this.hashLength = hashLength;
        }

        public int getParallelism() {
            return parallelism;
        }

        public void setParallelism(int parallelism) {
            this.parallelism = parallelism;
        }

        public int getMemoryKib() {
            return memoryKib;
        }

        public void setMemoryKib(int memoryKib) {
            this.memoryKib = memoryKib;
        }

        public int getIterations() {
            return iterations;
        }

        public void setIterations(int iterations) {
            this.iterations = iterations;
        }
    }

    public static class Crypto {
        private String kekKeyId = "local-envelope-kek-v1";
        private String masterKek = "";
        private String cursorHmacSeed = "";
        private String idempotencyHmacSeed = "";
        private boolean allowEphemeralDevKek;

        public String getKekKeyId() {
            return kekKeyId;
        }

        public void setKekKeyId(String kekKeyId) {
            this.kekKeyId = kekKeyId;
        }

        public String getMasterKek() {
            return masterKek;
        }

        public void setMasterKek(String masterKek) {
            this.masterKek = masterKek;
        }

        public String getCursorHmacSeed() {
            return cursorHmacSeed;
        }

        public void setCursorHmacSeed(String cursorHmacSeed) {
            this.cursorHmacSeed = cursorHmacSeed;
        }

        public String getIdempotencyHmacSeed() {
            return idempotencyHmacSeed;
        }

        public void setIdempotencyHmacSeed(String idempotencyHmacSeed) {
            this.idempotencyHmacSeed = idempotencyHmacSeed;
        }

        public boolean isAllowEphemeralDevKek() {
            return allowEphemeralDevKek;
        }

        public void setAllowEphemeralDevKek(boolean allowEphemeralDevKek) {
            this.allowEphemeralDevKek = allowEphemeralDevKek;
        }
    }

    public static class Connector {
        private boolean enabled;
        private List<String> egressHostnameAllowlist = new ArrayList<>();
        private boolean allowLoopbackHttp;
        private String einvoiceBaseUrl = "https://einvoice1.gst.gov.in";
        private String ewayBillBaseUrl = "https://ewaybillgst.gov.in";
        private String imsBaseUrl = "https://services.gst.gov.in";
        private String clientId = "MC-STATUTORY-CLIENT";
        private String clientSecret = "MC-STATUTORY-SECRET";
        private Map<String, String> endpointProfileOverrides = new LinkedHashMap<>();

        public boolean isEnabled() {
            return enabled;
        }

        public void setEnabled(boolean enabled) {
            this.enabled = enabled;
        }

        public List<String> getEgressHostnameAllowlist() {
            return egressHostnameAllowlist;
        }

        public void setEgressHostnameAllowlist(List<String> egressHostnameAllowlist) {
            this.egressHostnameAllowlist = egressHostnameAllowlist;
        }

        public boolean isAllowLoopbackHttp() {
            return allowLoopbackHttp;
        }

        public void setAllowLoopbackHttp(boolean allowLoopbackHttp) {
            this.allowLoopbackHttp = allowLoopbackHttp;
        }

        public String getEinvoiceBaseUrl() {
            return einvoiceBaseUrl;
        }

        public void setEinvoiceBaseUrl(String einvoiceBaseUrl) {
            this.einvoiceBaseUrl = einvoiceBaseUrl;
        }

        public String getEwayBillBaseUrl() {
            return ewayBillBaseUrl;
        }

        public void setEwayBillBaseUrl(String ewayBillBaseUrl) {
            this.ewayBillBaseUrl = ewayBillBaseUrl;
        }

        public String getImsBaseUrl() {
            return imsBaseUrl;
        }

        public void setImsBaseUrl(String imsBaseUrl) {
            this.imsBaseUrl = imsBaseUrl;
        }

        public String getClientId() {
            return clientId;
        }

        public void setClientId(String clientId) {
            this.clientId = clientId;
        }

        public String getClientSecret() {
            return clientSecret;
        }

        public void setClientSecret(String clientSecret) {
            this.clientSecret = clientSecret;
        }

        public Map<String, String> getEndpointProfileOverrides() {
            return endpointProfileOverrides;
        }

        public void setEndpointProfileOverrides(Map<String, String> endpointProfileOverrides) {
            this.endpointProfileOverrides = endpointProfileOverrides;
        }
    }

    public static class Migration {
        private List<String> allowedRoots = new ArrayList<>();
        private long maxUploadBytes = 64L * 1024L * 1024L;
        private int maxUploadEntries = 512;
        private long maxUncompressedBytes = 256L * 1024L * 1024L;

        public List<String> getAllowedRoots() {
            return allowedRoots;
        }

        public void setAllowedRoots(List<String> allowedRoots) {
            this.allowedRoots = allowedRoots == null ? new ArrayList<>() : new ArrayList<>(allowedRoots);
        }

        public long getMaxUploadBytes() {
            return maxUploadBytes;
        }

        public void setMaxUploadBytes(long maxUploadBytes) {
            this.maxUploadBytes = maxUploadBytes;
        }

        public int getMaxUploadEntries() {
            return maxUploadEntries;
        }

        public void setMaxUploadEntries(int maxUploadEntries) {
            this.maxUploadEntries = maxUploadEntries;
        }

        public long getMaxUncompressedBytes() {
            return maxUncompressedBytes;
        }

        public void setMaxUncompressedBytes(long maxUncompressedBytes) {
            this.maxUncompressedBytes = maxUncompressedBytes;
        }
    }
}
