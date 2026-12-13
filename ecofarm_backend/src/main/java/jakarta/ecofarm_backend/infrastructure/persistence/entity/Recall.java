package jakarta.ecofarm_backend.infrastructure.persistence.entity;

import com.fasterxml.jackson.annotation.JsonIgnore;
import jakarta.persistence.*;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import lombok.experimental.SuperBuilder;

@Entity
@Table(name = "recalls")
@Getter
@Setter
@SuperBuilder
@AllArgsConstructor
@NoArgsConstructor
public class Recall extends BaseEntity {

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "batch_id", nullable = false, foreignKey = @ForeignKey(ConstraintMode.NO_CONSTRAINT))
    @JsonIgnore
    private Batch batch;

    @ManyToOne(fetch = FetchType.LAZY, optional = true)
    @JoinColumn(name = "created_by_user_id", foreignKey = @ForeignKey(ConstraintMode.NO_CONSTRAINT))
    @JsonIgnore
    private User createdByUser;

    @Column(name = "recall_reason", columnDefinition = "TEXT")
    private String recallReason;

    @Column(name = "initiated_at")
    private Long initiatedAt;

    @Column(name = "completed_at")
    private Long completedAt;

    @Column(name = "affected_quantity")
    private Integer affectedQuantity;

    @Column(name = "notes", columnDefinition = "TEXT")
    private String notes;

    @Override
    public String toString() {
        return "Recall{id=" + getId() + ", recallReason='" + recallReason + "'}";
    }
}
