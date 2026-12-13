package jakarta.ecofarm_backend.common.util;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.ecofarm_backend.infrastructure.persistence.entity.CultivationEvent;
import org.web3j.crypto.Hash;
import org.web3j.utils.Numeric;

import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.List;

/**
 * Chuẩn hóa phép băm Merkle tương thích 100% với Solidity {@code MerkleAnchor._verify}:
 * sorted-pair {@code keccak256(abi.encodePacked(minBytes32, maxBytes32))}.
 */
public final class MerkleHashUtil {

    public static final String ZERO_HASH = "0x" + "0".repeat(64);
    private static final ObjectMapper MAPPER = new ObjectMapper();

    private MerkleHashUtil() {
    }

    public static String computeLeafHash(String saltValue, Integer seq, String eventHash, String prevHash) {
        String salt = (saltValue != null && !saltValue.isBlank()) ? saltValue : "0";
        String cleanEventHash = eventHash != null ? eventHash : "";
        String cleanPrevHash = (prevHash != null && !prevHash.isBlank()) ? prevHash : ZERO_HASH;
        String leafInput = salt + ":" + seq + ":" + cleanEventHash + ":" + cleanPrevHash;
        return Hash.sha3String(leafInput);
    }

    public static String extractPrevHash(CultivationEvent event) {
        if (event == null) {
            return ZERO_HASH;
        }
        if (event.getPrevHash() != null && !event.getPrevHash().isBlank()) {
            return event.getPrevHash();
        }
        return extractPrevHashFromJson(event.getEventData());
    }

    public static String extractPrevHashFromJson(String eventData) {
        if (eventData == null || eventData.isBlank()) {
            return ZERO_HASH;
        }
        try {
            JsonNode node = MAPPER.readTree(eventData);
            String prev = node.path("prevHash").asText(null);
            return (prev != null && !prev.isBlank()) ? prev : ZERO_HASH;
        } catch (Exception e) {
            return ZERO_HASH;
        }
    }

    public static String hashPair(String left, String right) {
        byte[] leftBytes = toBytes32(left);
        byte[] rightBytes = toBytes32(right);
        byte[] min;
        byte[] max;
        if (Arrays.compareUnsigned(leftBytes, rightBytes) <= 0) {
            min = leftBytes;
            max = rightBytes;
        } else {
            min = rightBytes;
            max = leftBytes;
        }
        byte[] combined = new byte[64];
        System.arraycopy(min, 0, combined, 0, 32);
        System.arraycopy(max, 0, combined, 32, 32);
        return Numeric.toHexString(Hash.sha3(combined));
    }

    public static String verifyProof(String leaf, List<String> proof) {
        String current = normalizeBytes32Hex(leaf);
        if (proof == null || proof.isEmpty()) {
            return current;
        }
        for (String sibling : proof) {
            current = hashPair(current, sibling);
        }
        return current;
    }

    public static String normalizeBytes32Hex(String value) {
        if (value == null) {
            return ZERO_HASH;
        }
        String clean = value.trim();
        if (clean.startsWith("0x") || clean.startsWith("0X")) {
            clean = clean.substring(2);
        }
        if (clean.length() == 64 && clean.matches("[0-9a-fA-F]{64}")) {
            return "0x" + clean.toLowerCase();
        }
        return Hash.sha3String(value);
    }

    private static byte[] toBytes32(String value) {
        if (value == null) {
            return new byte[32];
        }
        String clean = value.trim();
        if (clean.startsWith("0x") || clean.startsWith("0X")) {
            clean = clean.substring(2);
        }
        if (clean.length() == 64 && clean.matches("[0-9a-fA-F]{64}")) {
            return Numeric.hexStringToByteArray("0x" + clean);
        }
        return Hash.sha3(value.getBytes(StandardCharsets.UTF_8));
    }
}
