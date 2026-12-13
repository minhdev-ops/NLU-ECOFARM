package jakarta.ecofarm_backend.common.util;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import org.web3j.crypto.Hash;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

public final class CanonicalJsonUtil {

    private static final ObjectMapper MAPPER = new ObjectMapper()
            .configure(SerializationFeature.ORDER_MAP_ENTRIES_BY_KEYS, true)
            .setSerializationInclusion(JsonInclude.Include.NON_NULL);

    private CanonicalJsonUtil() {
    }

    public static String toCanonicalJson(Object payload) {
        try {
            return MAPPER.writeValueAsString(sortValue(payload));
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Failed to serialize to canonical JSON", e);
        }
    }

    public static String hash(Object payload) {
        String canonical = toCanonicalJson(payload);
        return "0x" + Hash.sha3String(canonical).substring(2);
    }

    public static String hashJson(String canonicalJson) {
        if (canonicalJson == null || canonicalJson.isBlank()) {
            return null;
        }
        return "0x" + Hash.sha3String(canonicalJson).substring(2);
    }

    public static Map<String, Object> sortMap(Map<String, Object> map) {
        if (map == null) {
            return Map.of();
        }
        @SuppressWarnings("unchecked")
        Map<String, Object> sorted = (Map<String, Object>) sortValue(map);
        return sorted;
    }

    private static Object sortValue(Object value) {
        if (value instanceof Map) {
            @SuppressWarnings("unchecked")
            Map<String, Object> nested = (Map<String, Object>) value;
            return sort(nested);
        }
        if (value instanceof List) {
            List<Object> list = new ArrayList<>();
            for (Object item : (List<?>) value) {
                list.add(sortValue(item));
            }
            return list;
        }
        return value;
    }

    private static Map<String, Object> sort(Map<String, Object> source) {
        Map<String, Object> sorted = new TreeMap<>();
        for (Map.Entry<String, Object> e : source.entrySet()) {
            sorted.put(e.getKey(), sortValue(e.getValue()));
        }
        return sorted;
    }
}