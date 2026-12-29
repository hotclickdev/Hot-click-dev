package com.hotclick.service.customermemory;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

final class CustomerMemoryHelpers {

    private CustomerMemoryHelpers() {}

    static boolean isValidVisitorId(String visitorId) {
        if (visitorId == null || visitorId.isBlank()) return false;
        try { UUID.fromString(visitorId); return true; }
        catch (IllegalArgumentException e) { return false; }
    }

    static List<String> parseJsonArray(String json, ObjectMapper objectMapper) {
        if (json == null || json.isBlank()) return List.of();
        try {
            JsonNode node = objectMapper.readTree(json);
            if (!node.isArray()) return List.of();
            List<String> list = new ArrayList<>();
            node.forEach(n -> list.add(n.asText()));
            return Collections.unmodifiableList(list);
        } catch (Exception e) {
            return List.of();
        }
    }

    @SuppressWarnings("unchecked")
    static List<String> castList(Object obj) {
        if (obj instanceof List<?> l) return (List<String>) l;
        return List.of();
    }

    static List<String> mergeList(List<String> existing, List<String> incoming, int maxSize) {
        Map<String, String> byKey = new LinkedHashMap<>();
        if (existing != null) {
            for (String s : existing) if (s != null && !s.isBlank()) putLast(byKey, s);
        }
        if (incoming != null) {
            for (String s : incoming) if (s != null && !s.isBlank()) putLast(byKey, s);
        }
        List<String> merged = new ArrayList<>(byKey.values());
        if (merged.size() > maxSize) merged = new ArrayList<>(merged.subList(merged.size() - maxSize, merged.size()));
        return Collections.unmodifiableList(merged);
    }

    private static void putLast(Map<String, String> byKey, String s) {
        String key = mergeKey(s);
        byKey.remove(key);
        byKey.put(key, s);
    }

    private static String mergeKey(String s) {
        String norm = CustomerMemoryAffinityService.normalize(s);
        return norm.isEmpty() ? s.toLowerCase(java.util.Locale.ROOT).trim() : norm;
    }

    static String truncate(String s, int max) {
        if (s == null) return "";
        return s.length() <= max ? s : s.substring(0, max) + "…";
    }

    static String xmlEscape(String s) {
        if (s == null) return "";
        return s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
    }
}
