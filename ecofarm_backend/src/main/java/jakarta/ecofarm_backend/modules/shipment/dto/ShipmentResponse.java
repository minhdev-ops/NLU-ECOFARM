package jakarta.ecofarm_backend.modules.shipment.dto;

import jakarta.ecofarm_backend.common.enums.ShipmentStatus;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;

@Getter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ShipmentResponse {
    private Long id;
    private Long batchId;
    private String batchCode;
    private String greenhouseName;
    private ShipmentStatus status;
    private String destination;
    private Long shippedAt;
    private Long deliveredAt;
    private String carrier;
    private String trackingNumber;
    private String notes;
    private Long createdAt;
    private Long updatedAt;
    private Long version;
}
