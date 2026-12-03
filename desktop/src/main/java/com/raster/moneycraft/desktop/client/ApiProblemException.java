package com.raster.moneycraft.desktop.client;

import com.raster.moneycraft.desktop.preferences.UiPreferencesEnvelopeDto;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * RFC 9457 ProblemDetail exception returned by the authoritative MoneyCraft server,
 * including structured 412 UI Preferences conflict payload fields (GAP-W1-SWG-017).
 */
public final class ApiProblemException extends RuntimeException {

    private final int statusCode;
    private final String code;
    private final String errorCode;
    private final String title;
    private final String detail;
    private final Map<String, String> fieldErrors;
    private final UiPreferencesEnvelopeDto conflictCurrentEnvelope;
    private final String conflictServerEtag;
    private final List<String> conflictingFields;

    public ApiProblemException(
        int statusCode,
        String code,
        String errorCode,
        String title,
        String detail,
        Map<String, String> fieldErrors
    ) {
        this(statusCode, code, errorCode, title, detail, fieldErrors, null, null, List.of());
    }

    public ApiProblemException(
        int statusCode,
        String code,
        String errorCode,
        String title,
        String detail,
        Map<String, String> fieldErrors,
        UiPreferencesEnvelopeDto conflictCurrentEnvelope,
        String conflictServerEtag,
        List<String> conflictingFields
    ) {
        super(formatMessage(statusCode, code, title, detail));
        this.statusCode = statusCode;
        this.code = code == null ? "MC-HTTP-" + statusCode : code;
        this.errorCode = errorCode == null ? this.code : errorCode;
        this.title = title == null ? "HTTP " + statusCode : title;
        this.detail = detail == null ? "" : detail;
        this.fieldErrors = fieldErrors == null
            ? Map.of()
            : Collections.unmodifiableMap(new LinkedHashMap<>(fieldErrors));
        this.conflictCurrentEnvelope = conflictCurrentEnvelope;
        this.conflictServerEtag = conflictServerEtag;
        this.conflictingFields = conflictingFields == null ? List.of() : List.copyOf(conflictingFields);
    }

    public int statusCode() {
        return statusCode;
    }

    public String code() {
        return code;
    }

    public String errorCode() {
        return errorCode;
    }

    public String title() {
        return title;
    }

    public String detail() {
        return detail;
    }

    public Map<String, String> fieldErrors() {
        return fieldErrors;
    }

    public Optional<UiPreferencesEnvelopeDto> conflictCurrentEnvelope() {
        return Optional.ofNullable(conflictCurrentEnvelope);
    }

    public Optional<String> conflictServerEtag() {
        return Optional.ofNullable(conflictServerEtag);
    }

    public List<String> conflictingFields() {
        return conflictingFields;
    }

    public boolean isStaleOptimisticLock() {
        return statusCode == 412;
    }

    public boolean isForbidden() {
        return statusCode == 403;
    }

    public boolean isUnauthorized() {
        return statusCode == 401;
    }

    public boolean isConflict() {
        return statusCode == 409;
    }

    public boolean isQuarantined() {
        return statusCode == 503
            && ("MC-SYSTEM-QUARANTINED".equalsIgnoreCase(code)
                || "MC-SYSTEM-QUARANTINED".equalsIgnoreCase(errorCode));
    }

    public boolean isConnectorDisabled() {
        return statusCode == 503
            && ("MC-CONNECTOR-DISABLED".equalsIgnoreCase(code)
                || "MC-CONNECTOR-DISABLED".equalsIgnoreCase(errorCode));
    }

    private static String formatMessage(int statusCode, String code, String title, String detail) {
        String effectiveCode = code == null ? "MC-HTTP-" + statusCode : code;
        String effectiveTitle = title == null ? "API Error" : title;
        String effectiveDetail = detail == null ? "" : ": " + detail;
        return "[" + statusCode + " " + effectiveCode + "] " + effectiveTitle + effectiveDetail;
    }
}
