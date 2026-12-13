package jakarta.ecofarm_backend.infrastructure.service;

public record HarvestCommand(
        Long batchId,
        Long harvestedAt,
        Integer estimatedQuantity,
        String area,
        String notes,
        Long actorId,
        String clientIp
) {}
