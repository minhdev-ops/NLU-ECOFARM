package jakarta.ecofarm_backend.infrastructure.persistence.entity;

import com.fasterxml.jackson.annotation.JsonIgnore;
import jakarta.ecofarm_backend.common.enums.BatchEvent;
import jakarta.ecofarm_backend.common.enums.BatchStatus;
import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import lombok.experimental.SuperBuilder;

import java.util.ArrayList;
import java.util.List;

@Entity
@Table(name = "batches", uniqueConstraints = @UniqueConstraint(name = "uk_batches_batch_code", columnNames = "batch_code"))
@Getter
@Setter
@SuperBuilder
@AllArgsConstructor
@NoArgsConstructor
public class Batch extends BaseEntity {

    @ManyToOne(fetch = FetchType.LAZY, optional = true)
    @JoinColumn(name = "greenhouse_id", foreignKey = @ForeignKey(ConstraintMode.NO_CONSTRAINT))
    @JsonIgnore
    private Greenhouse greenhouse;

    @ManyToOne(fetch = FetchType.LAZY, optional = true)
    @JoinColumn(name = "variety_id", foreignKey = @ForeignKey(ConstraintMode.NO_CONSTRAINT))
    @JsonIgnore
    private Variety variety;

    @ManyToOne(fetch = FetchType.LAZY, optional = true)
    @JoinColumn(name = "created_by_user_id", foreignKey = @ForeignKey(ConstraintMode.NO_CONSTRAINT))
    @JsonIgnore
    private User createdBy;

    @ManyToOne(fetch = FetchType.LAZY, optional = true)
    @JoinColumn(name = "assigned_engineer_id", foreignKey = @ForeignKey(ConstraintMode.NO_CONSTRAINT))
    @JsonIgnore
    private User assignedEngineer;

    @Column(name = "batch_code", nullable = false, unique = true, length = 100)
    private String batchCode;

    @Column(name = "start_date")
    private Long startDate;

    @Column(name = "expected_harvest_date")
    private Long expectedHarvestDate;

    @Column(name = "actual_harvest_date")
    private Long actualHarvestDate;

    @Column(name = "quantity_planted")
    private Integer quantityPlanted;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 50)
    @Setter(AccessLevel.NONE)
    private BatchStatus status;

    @Column(name = "notes", columnDefinition = "TEXT")
    private String notes;

    @OneToMany(mappedBy = "batch", fetch = FetchType.LAZY)
    @Builder.Default
    private List<BatchAssignment> batchAssignments = new ArrayList<>();

    @OneToMany(mappedBy = "batch", fetch = FetchType.LAZY)
    @Builder.Default
    private List<CultivationEvent> cultivationEvents = new ArrayList<>();

    @OneToMany(mappedBy = "batch", fetch = FetchType.LAZY)
    @Builder.Default
    private List<BatchTask> batchTasks = new ArrayList<>();

    @OneToMany(mappedBy = "batch", fetch = FetchType.LAZY)
    @Builder.Default
    private List<PackageEntity> packageEntities = new ArrayList<>();

    @OneToMany(mappedBy = "batch", fetch = FetchType.LAZY)
    @Builder.Default
    private List<QcRecord> qcRecords = new ArrayList<>();

    @OneToMany(mappedBy = "batch", fetch = FetchType.LAZY)
    @Builder.Default
    private List<Recall> recalls = new ArrayList<>();

    @OneToMany(mappedBy = "batch", fetch = FetchType.LAZY)
    @Builder.Default
    private List<Shipment> shipments = new ArrayList<>();

    @OneToMany(mappedBy = "batch", fetch = FetchType.LAZY)
    @Builder.Default
    private List<MerkleSnapshot> merkleSnapshots = new ArrayList<>();

    public BatchStatus fire(BatchEvent event) {
        if (status == null) {
            throw new IllegalStateException("Cannot fire event " + event + " on null status");
        }
        BatchStatus target = status.fire(event);
        this.status = target;
        return target;
    }

    public boolean canFire(BatchEvent event) {
        return status != null && status.canFire(event);
    }

    public void applyStatus(BatchStatus next) {
        this.status = next;
    }

    public User resolveOwnerEngineer() {
        return assignedEngineer != null ? assignedEngineer : createdBy;
    }

    public boolean isOwnedByEngineer(Long userId) {
        if (userId == null) {
            return false;
        }
        User owner = resolveOwnerEngineer();
        return owner != null && userId.equals(owner.getId());
    }

    @Override
    public String toString() {
        return "Batch{id=" + getId() + ", batchCode='" + batchCode + "', status=" + status + "}";
    }
}
