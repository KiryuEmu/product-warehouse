package com.productwarehouse.media.service;

import com.fasterxml.jackson.databind.JsonNode;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.net.URI;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/** Small defensive readers for untrusted provider JSON. */
final class SearchJson {

    private SearchJson() {
    }

    static String text(JsonNode node, String field) {
        if (node == null || !node.isObject()) {
            return "";
        }
        JsonNode value = node.get(field);
        if (value == null || value.isNull() || value.isContainerNode()) {
            return "";
        }
        return value.asText("").trim();
    }

    static String oneLine(String value, int maxChars) {
        if (value == null) {
            return "";
        }
        String cleaned = value.replace('\u0000', ' ').replaceAll("[\\p{Cntrl}\\s]+", " ").trim();
        return clip(cleaned, maxChars);
    }

    static String clip(String value, int maxCodePoints) {
        if (value == null || value.isEmpty()) {
            return "";
        }
        int count = value.codePointCount(0, value.length());
        if (count <= maxCodePoints) {
            return value;
        }
        int end = value.offsetByCodePoints(0, Math.max(1, maxCodePoints - 1));
        return value.substring(0, end) + "…";
    }

    static BigDecimal decimal(JsonNode node, String field) {
        if (node == null || !node.isObject()) {
            return null;
        }
        JsonNode value = node.get(field);
        if (value == null || value.isNull() || value.isContainerNode()) {
            return null;
        }
        try {
            String raw = value.asText("").trim();
            return raw.isEmpty() ? null : new BigDecimal(raw);
        } catch (NumberFormatException ignored) {
            return null;
        }
    }

    /** Provider price fields are in fen / cents; product prices are displayed in yuan. */
    static BigDecimal yuanFromCents(JsonNode node, String field) {
        BigDecimal cents = decimal(node, field);
        if (cents == null || cents.signum() < 0) {
            return null;
        }
        return cents.movePointLeft(2).setScale(2, RoundingMode.HALF_UP);
    }

    /** Commission rates are reported per mille; the UI displays a percentage. */
    static BigDecimal percentFromPerMille(JsonNode node, String field) {
        BigDecimal perMille = decimal(node, field);
        if (perMille == null || perMille.signum() < 0 || perMille.compareTo(BigDecimal.valueOf(1000)) > 0) {
            return null;
        }
        return perMille.movePointLeft(1).setScale(2, RoundingMode.HALF_UP);
    }

    static Long longValue(JsonNode node, String field) {
        if (node == null || !node.isObject()) {
            return null;
        }
        JsonNode value = node.get(field);
        if (value == null || value.isNull() || value.isContainerNode()) {
            return null;
        }
        try {
            return Long.parseLong(value.asText("").trim());
        } catch (NumberFormatException ignored) {
            return null;
        }
    }

    static String safeHttpUrl(String value) {
        if (value == null || value.isBlank()) {
            return "";
        }
        String trimmed = value.trim();
        if (trimmed.length() > 2048) {
            return "";
        }
        try {
            URI uri = URI.create(trimmed);
            String scheme = uri.getScheme();
            if (scheme == null || !(scheme.equalsIgnoreCase("http") || scheme.equalsIgnoreCase("https"))) {
                return "";
            }
            if (uri.getHost() == null || uri.getHost().isBlank() || uri.getRawUserInfo() != null) {
                return "";
            }
            return uri.toASCIIString();
        } catch (IllegalArgumentException ignored) {
            return "";
        }
    }

    static List<String> urls(JsonNode item, String... fields) {
        Set<String> result = new LinkedHashSet<>();
        for (String field : fields) {
            if (result.size() >= 50) {
                break;
            }
            JsonNode value = item == null ? null : item.get(field);
            if (value == null || value.isNull()) {
                continue;
            }
            if (value.isArray()) {
                for (JsonNode entry : value) {
                    if (!entry.isValueNode()) {
                        continue;
                    }
                    String url = safeHttpUrl(entry.asText(""));
                    if (!url.isEmpty()) {
                        result.add(url);
                    }
                    if (result.size() >= 50) {
                        break;
                    }
                }
            } else if (value.isTextual()) {
                for (String part : value.asText("").split("[\\r\\n,]+")) {
                    String url = safeHttpUrl(part);
                    if (!url.isEmpty()) {
                        result.add(url);
                    }
                    if (result.size() >= 50) {
                        break;
                    }
                }
            }
        }
        return new ArrayList<>(result);
    }

    static String errorSuffix(JsonNode root, String messageField, String codeField) {
        String message = oneLine(text(root, messageField), 240);
        String code = oneLine(text(root, codeField), 60);
        if (!message.isEmpty() && !code.isEmpty()) {
            return "：" + message + "（" + code + "）";
        }
        if (!message.isEmpty()) {
            return "：" + message;
        }
        if (!code.isEmpty()) {
            return "（" + code + "）";
        }
        return "";
    }
}
