package com.raster.moneycraft.desktop.ui;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Official Indian GST 2-digit State / UT code catalog (38 codes including Ladakh 38 &amp; Other Territory 97)
 * matching authoritative server validation (WF-SHL-005, GAP-W1-SWG-003).
 */
public final class IndianGstStates {

    private static final Map<String, String> CODE_TO_NAME;
    private static final String[] DISPLAY_OPTIONS;

    static {
        Map<String, String> map = new LinkedHashMap<>();
        map.put("01", "Jammu & Kashmir");
        map.put("02", "Himachal Pradesh");
        map.put("03", "Punjab");
        map.put("04", "Chandigarh");
        map.put("05", "Uttarakhand");
        map.put("06", "Haryana");
        map.put("07", "Delhi");
        map.put("08", "Rajasthan");
        map.put("09", "Uttar Pradesh");
        map.put("10", "Bihar");
        map.put("11", "Sikkim");
        map.put("12", "Arunachal Pradesh");
        map.put("13", "Nagaland");
        map.put("14", "Manipur");
        map.put("15", "Mizoram");
        map.put("16", "Tripura");
        map.put("17", "Meghalaya");
        map.put("18", "Assam");
        map.put("19", "West Bengal");
        map.put("20", "Jharkhand");
        map.put("21", "Odisha");
        map.put("22", "Chhattisgarh");
        map.put("23", "Madhya Pradesh");
        map.put("24", "Gujarat");
        map.put("25", "Daman & Diu");
        map.put("26", "Dadra & Nagar Haveli and Daman & Diu");
        map.put("27", "Maharashtra");
        map.put("28", "Andhra Pradesh (Old)");
        map.put("29", "Karnataka");
        map.put("30", "Goa");
        map.put("31", "Lakshadweep");
        map.put("32", "Kerala");
        map.put("33", "Tamil Nadu");
        map.put("34", "Puducherry");
        map.put("35", "Andaman & Nicobar Islands");
        map.put("36", "Telangana");
        map.put("37", "Andhra Pradesh");
        map.put("38", "Ladakh");
        map.put("97", "Other Territory");
        CODE_TO_NAME = Collections.unmodifiableMap(map);
        DISPLAY_OPTIONS = map.entrySet().stream()
            .map(e -> e.getKey() + "-" + e.getValue())
            .toArray(String[]::new);
    }

    private IndianGstStates() {
    }

    public static Map<String, String> allStates() {
        return CODE_TO_NAME;
    }

    public static String[] displayOptions() {
        return DISPLAY_OPTIONS.clone();
    }

    public static String nameForCode(String code) {
        if (code == null || code.isBlank()) {
            return "Karnataka";
        }
        String normalized = extractCode(code);
        return CODE_TO_NAME.getOrDefault(normalized, "Karnataka");
    }

    public static String displayOptionForCode(String code) {
        String normalized = extractCode(code);
        String name = CODE_TO_NAME.getOrDefault(normalized, "Karnataka");
        return normalized + "-" + name;
    }

    public static String extractCode(String raw) {
        if (raw == null || raw.isBlank()) {
            return "29";
        }
        String trimmed = raw.trim();
        if (trimmed.length() >= 2 && Character.isDigit(trimmed.charAt(0)) && Character.isDigit(trimmed.charAt(1))) {
            String candidate = trimmed.substring(0, 2);
            if (CODE_TO_NAME.containsKey(candidate)) {
                return candidate;
            }
        }
        for (Map.Entry<String, String> entry : CODE_TO_NAME.entrySet()) {
            if (entry.getValue().equalsIgnoreCase(trimmed)) {
                return entry.getKey();
            }
        }
        return trimmed.length() >= 2 ? trimmed.substring(0, 2) : "29";
    }
}
