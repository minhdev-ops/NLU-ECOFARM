package jakarta.ecofarm_backend.infrastructure.persistence.entity;

import com.fasterxml.jackson.annotation.JsonIgnore;
import jakarta.ecofarm_backend.common.enums.LedgerRecordStatus;
import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import lombok.experimental.SuperBuilder;

@Entity
@Table(name = "ledger_records")
@Getter
@Setter
@SuperBuilder
@AllArgsConstructor
@NoArgsConstructor
public class LedgerRecord extends BaseEntity {

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "event_id", nullable = false, foreignKey = @ForeignKey(ConstraintMode.NO_CONSTRAINT))
    @JsonIgnore
    private CultivationEvent event;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 50)
    @Setter(AccessLevel.NONE)
    private LedgerRecordStatus status;

    @Column(name = "blockchain_hash", length = 255)
    private String blockchainHash;

    @Column(name = "transaction_id", length = 255)
    private String transactionId;

    @Column(name = "block_number")
    private Long blockNumber;

    @Column(name = "confirmed_at")
    private Long confirmedAt;

    public void applyStatus(LedgerRecordStatus next) {
        this.status = next;
    }

    @Override
    public String toString() {
        return "LedgerRecord{id=" + getId() + ", transactionId='" + transactionId + "', status=" + status + "}";
    }
}
