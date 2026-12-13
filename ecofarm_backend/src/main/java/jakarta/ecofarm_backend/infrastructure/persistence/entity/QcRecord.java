package jakarta.ecofarm_backend.infrastructure.persistence.entity;

import com.fasterxml.jackson.annotation.JsonIgnore;
import jakarta.ecofarm_backend.common.enums.QcEvent;
import jakarta.ecofarm_backend.common.enums.QcRecordStatus;
import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import lombok.experimental.SuperBuilder;

@Entity
@Table(name = "qc_records")
@Getter
@Setter
@SuperBuilder
@AllArgsConstructor
@NoArgsConstructor
public class QcRecord extends BaseEntity {

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "batch_id", nullable = false, foreignKey = @ForeignKey(ConstraintMode.NO_CONSTRAINT))
    @JsonIgnore
    private Batch batch;

    @ManyToOne(fetch = FetchType.LAZY, optional = true)
    @JoinColumn(name = "inspected_by_user_id", foreignKey = @ForeignKey(ConstraintMode.NO_CONSTRAINT))
    @JsonIgnore
    private User inspectedByUser;

    @Column(name = "inspected_at")
    private Long inspectedAt;

    @ManyToOne(fetch = FetchType.LAZY, optional = true)
    @JoinColumn(name = "reviewed_by_user_id", foreignKey = @ForeignKey(ConstraintMode.NO_CONSTRAINT))
    @JsonIgnore
    private User reviewedByUser;

    @Column(name = "reviewed_at")
    private Long reviewedAt;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 50)
    @Setter(AccessLevel.NONE)
    private QcRecordStatus status;

    @Column(name = "sample_size")
    private Integer sampleSize;

    @Column(name = "pass_count")
    private Integer passCount;

    @Column(name = "fail_count")
    private Integer failCount;

    @Column(name = "test_results", columnDefinition = "TEXT")
    private String testResults;

    @Column(name = "notes", columnDefinition = "TEXT")
    private String notes;

    public QcRecordStatus fire(QcEvent event) {
        if (status == null) {
            throw new IllegalStateException("Cannot fire event " + event + " on null status");
        }
        QcRecordStatus target = status.fire(event);
        this.status = target;
        return target;
    }

    public boolean canFire(QcEvent event) {
        return status != null && status.canFire(event);
    }

    public void applyStatus(QcRecordStatus next) {
        this.status = next;
    }

    @Override
    public String toString() {
        return "QcRecord{id=" + getId() + ", status=" + status + ", sampleSize=" + sampleSize + "}";
    }
}
