package jakarta.ecofarm_backend.infrastructure.service;

import jakarta.ecofarm_backend.infrastructure.persistence.entity.CultivationEvent;

import java.util.List;

public interface MerkleTreeService {

    record MerkleResult(String merkleRoot, List<String> leafHashes, String leavesJson) {
    }

    MerkleResult buildTree(String salt, List<CultivationEvent> events);

    default MerkleResult buildTree(Long saltEnc, List<CultivationEvent> events) {
        return buildTree(saltEnc != null ? String.valueOf(saltEnc) : "0", events);
    }
}
