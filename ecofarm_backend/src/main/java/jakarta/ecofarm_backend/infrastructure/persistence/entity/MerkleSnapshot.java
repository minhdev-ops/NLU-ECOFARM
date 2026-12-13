package jakarta.ecofarm_backend.infrastructure.persistence.entity;

import com.fasterxml.jackson.annotation.JsonIgnore;
import jakarta.persistence.*;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import lombok.experimental.SuperBuilder;

import java.util.ArrayList;
import java.util.List;

@Entity
@Table(name = "merkle_snapshots")
@Getter
@Setter
@SuperBuilder
@AllArgsConstructor
@NoArgsConstructor
public class MerkleSnapshot extends BaseEntity {

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "batch_id", nullable = false, foreignKey = @ForeignKey(ConstraintMode.NO_CONSTRAINT))
    @JsonIgnore
    private Batch batch;

    @Column(name = "root_hash", nullable = false, length = 255)
    private String rootHash;

    @Column(name = "snapshot_at")
    private Long snapshotAt;

    @Column(name = "event_count")
    private Integer eventCount;

    @Column(name = "metadata", columnDefinition = "TEXT")
    private String metadata;

    @OneToMany(mappedBy = "snapshot", fetch = FetchType.LAZY)
    @Builder.Default
    private List<Anchor> anchors = new ArrayList<>();

    @Override
    public String toString() {
        return "MerkleSnapshot{id=" + getId() + ", rootHash='" + rootHash + "', eventCount=" + eventCount + "}";
    }
}
