package jakarta.ecofarm_backend.infrastructure.service;

import jakarta.ecofarm_backend.infrastructure.persistence.entity.Batch;
import jakarta.ecofarm_backend.infrastructure.persistence.entity.MerkleSnapshot;
import jakarta.ecofarm_backend.infrastructure.persistence.entity.PackageEntity;

import java.util.Map;

public record ActivationResult(
        Batch batch,
        PackageEntity pkg,
        MerkleSnapshot snapshot,
        String rootHash,
        int eventCount,
        Long outboxId,
        Map<String, Object> auditDetail
) {}
