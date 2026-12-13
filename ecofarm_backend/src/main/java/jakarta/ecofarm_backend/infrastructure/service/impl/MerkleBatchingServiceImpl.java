package jakarta.ecofarm_backend.infrastructure.service.impl;

import jakarta.ecofarm_backend.common.util.CanonicalJsonUtil;
import jakarta.ecofarm_backend.common.util.MerkleHashUtil;
import jakarta.ecofarm_backend.infrastructure.persistence.entity.CultivationEvent;
import jakarta.ecofarm_backend.infrastructure.service.MerkleBatchingService;
import jakarta.enterprise.context.ApplicationScoped;

import java.util.ArrayList;
import java.util.List;

@ApplicationScoped
public class MerkleBatchingServiceImpl implements MerkleBatchingService {

    @Override
    public BatchResult buildBatch(List<CultivationEvent> pendingEvents, String saltValue) {
        if (pendingEvents == null || pendingEvents.isEmpty()) {
            throw new IllegalArgumentException("Cannot build batch with empty events");
        }

        List<String> leafHashes = new ArrayList<>(pendingEvents.size());
        for (CultivationEvent event : pendingEvents) {
            String computed = CanonicalJsonUtil.hashJson(event.getEventData());
            String eventHash = computed != null ? computed : "";
            String prevHash = MerkleHashUtil.extractPrevHash(event);
            leafHashes.add(MerkleHashUtil.computeLeafHash(saltValue, event.getSeq(), eventHash, prevHash));
        }

        List<List<String>> proofs = new ArrayList<>(leafHashes.size());
        for (int i = 0; i < leafHashes.size(); i++) {
            proofs.add(buildProof(i, leafHashes));
        }

        int fromSeq = pendingEvents.get(0).getSeq();
        int toSeq = pendingEvents.get(pendingEvents.size() - 1).getSeq();

        return new BatchResult(
                buildRoot(leafHashes),
                fromSeq,
                toSeq,
                leafHashes.size(),
                leafHashes,
                proofs
        );
    }

    @Override
    public List<String> buildProof(int leafIndex, List<String> leafHashes) {
        if (leafHashes == null || leafHashes.isEmpty() || leafIndex < 0 || leafIndex >= leafHashes.size()) {
            throw new IndexOutOfBoundsException("Invalid leaf index: " + leafIndex);
        }

        List<String> proof = new ArrayList<>();
        List<String> currentLevel = new ArrayList<>(leafHashes);
        int index = leafIndex;

        while (currentLevel.size() > 1) {
            int siblingIndex = index ^ 1;
            if (siblingIndex < currentLevel.size()) {
                proof.add(currentLevel.get(siblingIndex));
            } else {
                proof.add(currentLevel.get(index));
            }

            List<String> nextLevel = new ArrayList<>((currentLevel.size() + 1) / 2);
            for (int i = 0; i < currentLevel.size(); i += 2) {
                String left = currentLevel.get(i);
                String right = i + 1 < currentLevel.size() ? currentLevel.get(i + 1) : left;
                nextLevel.add(MerkleHashUtil.hashPair(left, right));
            }
            currentLevel = nextLevel;
            index >>>= 1;
        }

        return proof;
    }

    public String buildRoot(List<String> leafHashes) {
        if (leafHashes.isEmpty()) {
            throw new IllegalArgumentException("Cannot build root from empty leaf hashes");
        }
        List<String> currentLevel = new ArrayList<>(leafHashes);
        while (currentLevel.size() > 1) {
            List<String> nextLevel = new ArrayList<>((currentLevel.size() + 1) / 2);
            for (int i = 0; i < currentLevel.size(); i += 2) {
                String left = currentLevel.get(i);
                String right = i + 1 < currentLevel.size() ? currentLevel.get(i + 1) : left;
                nextLevel.add(MerkleHashUtil.hashPair(left, right));
            }
            currentLevel = nextLevel;
        }
        return currentLevel.get(0);
    }
}
