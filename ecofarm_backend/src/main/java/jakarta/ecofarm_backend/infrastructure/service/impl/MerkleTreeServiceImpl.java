package jakarta.ecofarm_backend.infrastructure.service.impl;

import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.ecofarm_backend.common.util.CanonicalJsonUtil;
import jakarta.ecofarm_backend.common.util.MerkleHashUtil;
import jakarta.ecofarm_backend.infrastructure.persistence.entity.CultivationEvent;
import jakarta.ecofarm_backend.infrastructure.service.MerkleTreeService;
import jakarta.enterprise.context.ApplicationScoped;

import java.util.ArrayList;
import java.util.List;

@ApplicationScoped
public class MerkleTreeServiceImpl implements MerkleTreeService {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    @Override
    public MerkleResult buildTree(String saltValue, List<CultivationEvent> events) {
        if (events == null || events.isEmpty()) {
            throw new IllegalArgumentException("Cannot build Merkle tree with empty events");
        }

        List<String> leafHashes = new ArrayList<>();

        for (CultivationEvent event : events) {
            String computed = CanonicalJsonUtil.hashJson(event.getEventData());
            String eventHash = computed != null ? computed : "";
            String prevHash = MerkleHashUtil.extractPrevHash(event);
            leafHashes.add(MerkleHashUtil.computeLeafHash(saltValue, event.getSeq(), eventHash, prevHash));
        }

        List<String> currentLevel = new ArrayList<>(leafHashes);
        while (currentLevel.size() > 1) {
            List<String> nextLevel = new ArrayList<>();
            for (int i = 0; i < currentLevel.size(); i += 2) {
                String left = currentLevel.get(i);
                String right = (i + 1 < currentLevel.size()) ? currentLevel.get(i + 1) : left;
                nextLevel.add(MerkleHashUtil.hashPair(left, right));
            }
            currentLevel = nextLevel;
        }

        String leavesJson;
        try {
            leavesJson = MAPPER.writeValueAsString(leafHashes);
        } catch (Exception e) {
            throw new IllegalStateException("Failed to serialize Merkle leaves", e);
        }

        return new MerkleResult(currentLevel.get(0), leafHashes, leavesJson);
    }
}
