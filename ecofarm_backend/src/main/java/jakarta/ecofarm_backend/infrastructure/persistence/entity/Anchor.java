package jakarta.ecofarm_backend.infrastructure.persistence.entity;

import com.fasterxml.jackson.annotation.JsonIgnore;
import jakarta.ecofarm_backend.common.enums.AnchorEvent;
import jakarta.ecofarm_backend.common.enums.AnchorStatus;
import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import lombok.experimental.SuperBuilder;

@Entity
@Table(name = "anchors")
@Getter
@Setter
@SuperBuilder
@AllArgsConstructor
@NoArgsConstructor
public class Anchor extends BaseEntity {

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "snapshot_id", nullable = false, foreignKey = @ForeignKey(ConstraintMode.NO_CONSTRAINT))
    @JsonIgnore
    private MerkleSnapshot snapshot;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 50)
    @Setter(AccessLevel.NONE)
    private AnchorStatus status;

    @Column(name = "blockchain_tx_hash", length = 255)
    private String blockchainTxHash;

    @Column(name = "block_number")
    private Long blockNumber;

    @Column(name = "anchored_at")
    private Long anchoredAt;

    @Column(name = "chain_name", length = 50)
    private String chainName;

    public AnchorStatus fire(AnchorEvent event) {
        if (status == null) {
            throw new IllegalStateException("Cannot fire event on null status");
        }
        return status.fire(event);
    }

    public boolean canFire(AnchorEvent event) {
        if (status == null) {
            return false;
        }
        return status.canFire(event);
    }

    public void applyStatus(AnchorStatus next) {
        this.status = next;
    }

    @Override
    public String toString() {
        return "Anchor{id=" + getId() + ", chainName='" + chainName + "', status=" + status + "}";
    }
}
