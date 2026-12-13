package jakarta.ecofarm_backend.common.dto.response;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.ecofarm_backend.common.enums.AnchorStatus;
import jakarta.ecofarm_backend.infrastructure.persistence.entity.Anchor;
import org.junit.jupiter.api.Test;

import java.util.Set;
import java.util.TreeSet;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AnchorResponseJsonTest {

    private final ObjectMapper mapper = new ObjectMapper();

    @Test
    void jsonPropertyNamesMatchAnchorEntity() {
        Anchor anchor = Anchor.builder()
                .id(1L)
                .version(2L)
                .isActive(true)
                .createdAt(1_000L)
                .updatedAt(2_000L)
                .chainName("BESU_PRIVATE")
                .blockchainTxHash("0xtx")
                .blockNumber(120L)
                .status(AnchorStatus.CONFIRMED)
                .anchoredAt(3_000L)
                .build();
        AnchorResponse response = AnchorResponse.builder()
                .id(1L)
                .version(2L)
                .active(true)
                .createdAt(1_000L)
                .updatedAt(2_000L)
                .snapshotId(10L)
                .chainName("BESU_PRIVATE")
                .blockchainTxHash("0xtx")
                .blockNumber(120L)
                .status(AnchorStatus.CONFIRMED.name())
                .anchoredAt(3_000L)
                .explorerUrl("https://explorer.example/tx/0xtx")
                .build();

        Set<String> entityProperties = propertyNames(mapper.valueToTree(anchor));
        Set<String> responseProperties = propertyNames(mapper.valueToTree(response));

        assertEquals(Set.of(
                "active", "anchoredAt", "blockNumber", "blockchainTxHash", "chainName",
                "createdAt", "id", "status", "updatedAt", "version"),
                entityProperties);
        assertTrue(responseProperties.containsAll(entityProperties));
    }

    private static Set<String> propertyNames(JsonNode json) {
        Set<String> names = new TreeSet<>();
        json.fieldNames().forEachRemaining(names::add);
        return names;
    }
}
