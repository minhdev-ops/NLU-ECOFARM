package jakarta.ecofarm_backend.infrastructure.persistence.entity;

import com.fasterxml.jackson.annotation.JsonIgnore;
import jakarta.ecofarm_backend.common.enums.AmendReason;
import jakarta.ecofarm_backend.common.enums.EventChainStatus;
import jakarta.ecofarm_backend.common.enums.EventReviewStatus;
import jakarta.ecofarm_backend.common.enums.EventType;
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
@Table(name = "cultivation_events")
@Getter
@Setter
@SuperBuilder
@AllArgsConstructor
@NoArgsConstructor
public class CultivationEvent extends BaseEntity {

    @ManyToOne(fetch = FetchType.LAZY, optional = true)
    @JoinColumn(name = "batch_id", foreignKey = @ForeignKey(ConstraintMode.NO_CONSTRAINT))
    @JsonIgnore
    private Batch batch;

    @Column(name = "seq")
    private Integer seq;

    @Enumerated(EnumType.STRING)
    @Column(name = "event_type", nullable = false, length = 50)
    private EventType eventType;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 50)
    private EventChainStatus status;

    @Enumerated(EnumType.STRING)
    @Column(name = "review_status", nullable = false, length = 50)
    @Builder.Default
    private EventReviewStatus reviewStatus = EventReviewStatus.UNREVIEWED;

    @ManyToOne(fetch = FetchType.LAZY, optional = true)
    @JoinColumn(name = "recorded_by_user_id", foreignKey = @ForeignKey(ConstraintMode.NO_CONSTRAINT))
    @JsonIgnore
    private User recordedBy;

    @Column(name = "recorded_at")
    private Long recordedAt;

    @ManyToOne(fetch = FetchType.LAZY, optional = true)
    @JoinColumn(name = "reviewed_by_user_id", foreignKey = @ForeignKey(ConstraintMode.NO_CONSTRAINT))
    @JsonIgnore
    private User reviewedBy;

    @Column(name = "reviewed_at")
    private Long reviewedAt;

    @ManyToOne(fetch = FetchType.LAZY, optional = true)
    @JoinColumn(name = "pending_approver_id", foreignKey = @ForeignKey(ConstraintMode.NO_CONSTRAINT))
    @JsonIgnore
    private User pendingApprover;

    @ManyToOne(fetch = FetchType.LAZY, optional = true)
    @JoinColumn(name = "amends_event_id", foreignKey = @ForeignKey(ConstraintMode.NO_CONSTRAINT))
    @JsonIgnore
    private CultivationEvent amendsEvent;

    @Enumerated(EnumType.STRING)
    @Column(name = "amend_reason", length = 50)
    private AmendReason amendReason;

    @Column(name = "event_data", columnDefinition = "TEXT")
    private String eventData;

    @Column(name = "notes", columnDefinition = "TEXT")
    private String notes;

    @Column(name = "prev_hash", length = 255)
    private String prevHash;

    @Column(name = "merkle_proof", columnDefinition = "TEXT")
    private String merkleProof;

    @OneToMany(mappedBy = "amendsEvent", fetch = FetchType.LAZY)
    @Builder.Default
    private List<CultivationEvent> amendedEvents = new ArrayList<>();

    @OneToMany(mappedBy = "event", fetch = FetchType.LAZY, cascade = CascadeType.ALL)
    @Builder.Default
    private List<EventAttachment> eventAttachments = new ArrayList<>();

    @OneToMany(mappedBy = "event", fetch = FetchType.LAZY)
    @Builder.Default
    private List<LedgerRecord> ledgerRecords = new ArrayList<>();
}
