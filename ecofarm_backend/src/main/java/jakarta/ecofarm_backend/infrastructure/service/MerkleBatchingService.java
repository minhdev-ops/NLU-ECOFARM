package jakarta.ecofarm_backend.infrastructure.service;

import jakarta.ecofarm_backend.infrastructure.persistence.entity.CultivationEvent;

import java.util.List;

public interface MerkleBatchingService {

    record BatchResult(
            String merkleRoot,
            int fromSeq,
            int toSeq,
            int count,
            List<String> leafHashes,
            List<List<String>> proofs
    ) {}

    BatchResult buildBatch(List<CultivationEvent> pendingEvents, String salt);

    default BatchResult buildBatch(List<CultivationEvent> pendingEvents, Long saltEnc) {
        return buildBatch(pendingEvents, saltEnc != null ? String.valueOf(saltEnc) : "0");
    }

    List<String> buildProof(int leafIndex, List<String> leafHashes);
}
