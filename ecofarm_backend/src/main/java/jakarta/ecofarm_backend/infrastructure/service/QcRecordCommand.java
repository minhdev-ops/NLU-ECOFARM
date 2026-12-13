package jakarta.ecofarm_backend.infrastructure.service;

import java.util.List;

public record QcRecordCommand(
        Long batchId,
        List<Double> brixSamples,
        List<Double> weightSamples,
        Boolean passed,
        List<String> photoHashes,
        Long harvestDate,
        String notes,
        Long occurredAt,
        Long actorId,
        String clientIp
) {}
