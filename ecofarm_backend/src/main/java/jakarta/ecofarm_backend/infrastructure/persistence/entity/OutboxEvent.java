package jakarta.ecofarm_backend.infrastructure.persistence.entity;

import jakarta.ecofarm_backend.common.enums.OutboxTarget;
import jakarta.persistence.*;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import lombok.experimental.SuperBuilder;

@Entity
@Table(name = "outbox_events", uniqueConstraints = @UniqueConstraint(name = "uk_outbox_events_batch_seq", columnNames = {"batch_id_hash", "seq"}))
@Getter
@Setter
@SuperBuilder
@AllArgsConstructor
@NoArgsConstructor
public class OutboxEvent extends BaseEntity {

    @Column(name = "batch_id_hash", nullable = false, length = 255)
    private String batchIdHash;

    @Column(name = "seq", nullable = false)
    private Integer seq;

    @Enumerated(EnumType.STRING)
    @Column(name = "target_chain", nullable = false, length = 50)
    @Builder.Default
    private OutboxTarget targetChain = OutboxTarget.BOTH;

    @Column(name = "payload", columnDefinition = "TEXT")
    private String payload;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", length = 50)
    private OutboxStatus status;

    @Column(name = "processed_at")
    private Long processedAt;

    @Column(name = "retry_count")
    @Builder.Default
    private Integer retryCount = 0;

    public enum OutboxStatus { PENDING, PROCESSING, SUCCESS, FAILED }

    @Override
    public String toString() {
        return "OutboxEvent{id=" + getId() + ", batchIdHash='" + batchIdHash + "', seq=" + seq + ", status=" + status + "}";
    }
}
