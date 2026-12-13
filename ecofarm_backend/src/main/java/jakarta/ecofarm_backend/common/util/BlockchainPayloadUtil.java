package jakarta.ecofarm_backend.common.util;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.web3j.crypto.Hash;
import org.web3j.utils.Numeric;

import java.math.BigInteger;
import java.nio.charset.StandardCharsets;

public final class BlockchainPayloadUtil {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    private static final String SEL_ANCHOR_ROOT = selector("anchorRoot(bytes32,bytes32,uint64,uint64,uint32)");
    private static final String SEL_UPDATE_ROOT = selector("updateRoot(bytes32,bytes32,uint64,uint64,uint32)");
    private static final String SEL_ANCHOR_BATCH = selector("anchorBatch(bytes32,bytes32)");
    private static final String SEL_APPEND_BATCH_HASH = selector("appendBatchHash(bytes32,bytes32,bytes32)");
    private static final String SEL_APPEND_HASH = selector("appendHash(bytes32,bytes32)");

    private BlockchainPayloadUtil() {
    }

    private static String selector(String signature) {
        String digest = Hash.sha3String(signature);
        return digest.substring(2, 10).toLowerCase();
    }

    public static String extractMerkleRootFromInput(String input) {
        if (input == null) {
            return null;
        }
        String hex = (input.startsWith("0x") || input.startsWith("0X")) ? input.substring(2) : input;
        hex = hex.trim();
        if (hex.isEmpty() || hex.length() % 2 != 0 || !hex.matches("^[0-9a-fA-F]+$")) {
            return null;
        }

        String normalizedHex = hex.toLowerCase();
        if (normalizedHex.length() >= 8) {
            String sel = normalizedHex.substring(0, 8);
            if ((sel.equals(SEL_ANCHOR_ROOT) || sel.equals(SEL_UPDATE_ROOT)
                    || sel.equals(SEL_ANCHOR_BATCH) || sel.equals(SEL_APPEND_BATCH_HASH))
                    && normalizedHex.length() >= 8 + 128) {
                return normalizeRoot(normalizedHex.substring(8 + 64, 8 + 128));
            }
            if (sel.equals(SEL_APPEND_HASH) && normalizedHex.length() >= 8 + 64) {
                return normalizeRoot(normalizedHex.substring(8, 8 + 64));
            }
        }

        if (normalizedHex.length() == 64) {
            return normalizeRoot(normalizedHex);
        }

        try {
            String text = new String(Numeric.hexStringToByteArray(hex), StandardCharsets.UTF_8).trim();
            if (!text.startsWith("{")) {
                return null;
            }
            JsonNode node = MAPPER.readTree(text);
            String candidate = firstText(node, "rootHash", "merkleRoot", "root", "eventHash");
            return normalizeRoot(candidate);
        } catch (Exception e) {
            return null;
        }
    }

    public static String describeTransactionInput(String input) {
        if (input == null || input.isBlank()) {
            return "";
        }
        String hex = (input.startsWith("0x") || input.startsWith("0X")) ? input.substring(2) : input;
        if (hex.length() % 2 != 0 || !hex.matches("^[0-9a-fA-F]+$")) {
            return input;
        }
        String lower = hex.toLowerCase();
        try {
            if (lower.length() >= 8) {
                String sel = lower.substring(0, 8);
                if ((sel.equals(SEL_ANCHOR_ROOT) || sel.equals(SEL_UPDATE_ROOT)) && lower.length() >= 8 + 320) {
                    ObjectNode out = MAPPER.createObjectNode();
                    out.put("function", sel.equals(SEL_UPDATE_ROOT) ? "updateRoot" : "anchorRoot");
                    out.put("batchId", "0x" + lower.substring(8, 8 + 64));
                    out.put("root", "0x" + lower.substring(8 + 64, 8 + 128));
                    out.put("fromSeq", new BigInteger(lower.substring(8 + 128, 8 + 192), 16).longValue());
                    out.put("toSeq", new BigInteger(lower.substring(8 + 192, 8 + 256), 16).longValue());
                    out.put("count", new BigInteger(lower.substring(8 + 256, 8 + 320), 16).longValue());
                    return MAPPER.writeValueAsString(out);
                }
                if (sel.equals(SEL_APPEND_BATCH_HASH) && lower.length() >= 8 + 192) {
                    ObjectNode out = MAPPER.createObjectNode();
                    out.put("function", "appendBatchHash");
                    out.put("batchId", "0x" + lower.substring(8, 8 + 64));
                    out.put("eventHash", "0x" + lower.substring(8 + 64, 8 + 128));
                    out.put("prevHash", "0x" + lower.substring(8 + 128, 8 + 192));
                    return MAPPER.writeValueAsString(out);
                }
                if (sel.equals(SEL_APPEND_HASH) && lower.length() >= 8 + 128) {
                    ObjectNode out = MAPPER.createObjectNode();
                    out.put("function", "appendHash");
                    out.put("eventHash", "0x" + lower.substring(8, 8 + 64));
                    out.put("prevHash", "0x" + lower.substring(8 + 64, 8 + 128));
                    return MAPPER.writeValueAsString(out);
                }
            }
            return new String(Numeric.hexStringToByteArray(hex), StandardCharsets.UTF_8);
        } catch (Exception e) {
            return new String(Numeric.hexStringToByteArray(hex), StandardCharsets.UTF_8);
        }
    }

    private static String firstText(JsonNode node, String... fields) {
        for (String f : fields) {
            String v = node.path(f).asText(null);
            if (v != null && !v.isBlank()) {
                return v;
            }
        }
        return null;
    }

    public static String normalizeRoot(String value) {
        if (value == null) {
            return null;
        }
        String root = value.trim();
        if (root.startsWith("0x") || root.startsWith("0X")) {
            root = root.substring(2);
        }
        if (!root.matches("^[0-9a-fA-F]{64}$")) {
            return null;
        }
        return "0x" + root.toLowerCase();
    }
}
