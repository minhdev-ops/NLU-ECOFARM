package jakarta.ecofarm_backend.infrastructure.persistence.entity;

import com.fasterxml.jackson.annotation.JsonIgnore;
import jakarta.ecofarm_backend.common.enums.ShipmentEvent;
import jakarta.ecofarm_backend.common.enums.ShipmentStatus;
import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import lombok.experimental.SuperBuilder;

@Entity
@Table(name = "shipments")
@Getter
@Setter
@SuperBuilder
@AllArgsConstructor
@NoArgsConstructor
public class Shipment extends BaseEntity {

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "batch_id", nullable = false, foreignKey = @ForeignKey(ConstraintMode.NO_CONSTRAINT))
    @JsonIgnore
    private Batch batch;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 50)
    @Setter(AccessLevel.NONE)
    private ShipmentStatus status;

    @Column(name = "destination", length = 500)
    private String destination;

    @Column(name = "shipped_at")
    private Long shippedAt;

    @Column(name = "delivered_at")
    private Long deliveredAt;

    @Column(name = "carrier", length = 255)
    private String carrier;

    @Column(name = "tracking_number", length = 255)
    private String trackingNumber;

    @Column(name = "notes", columnDefinition = "TEXT")
    private String notes;

    public ShipmentStatus fire(ShipmentEvent event) {
        if (status == null) {
            throw new IllegalStateException("Cannot fire event " + event + " on null status");
        }
        ShipmentStatus target = status.fire(event);
        this.status = target;
        return target;
    }

    public boolean canFire(ShipmentEvent event) {
        return status != null && status.canFire(event);
    }

    public void applyStatus(ShipmentStatus next) {
        this.status = next;
    }

    @Override
    public String toString() {
        return "Shipment{id=" + getId() + ", destination='" + destination + "', status=" + status + "}";
    }
}
