package jakarta.ecofarm_backend.infrastructure.service.impl;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import jakarta.ecofarm_backend.common.dto.response.AuditError;
import jakarta.ecofarm_backend.common.enums.AnchorEvent;
import jakarta.ecofarm_backend.common.enums.AnchorStatus;
import jakarta.ecofarm_backend.common.enums.BatchStatus;
import jakarta.ecofarm_backend.common.enums.EventChainStatus;
import jakarta.ecofarm_backend.common.enums.LedgerRecordStatus;
import jakarta.ecofarm_backend.common.enums.OutboxTarget;
import jakarta.ecofarm_backend.common.util.BlockchainChainUtil;
import jakarta.ecofarm_backend.common.util.MerkleHashUtil;
import jakarta.ecofarm_backend.config.BlockchainConfig;
import jakarta.ecofarm_backend.infrastructure.blockchain.BesuClient;
import jakarta.ecofarm_backend.infrastructure.blockchain.BlockchainClient;
import jakarta.ecofarm_backend.infrastructure.blockchain.PolygonClient;
import jakarta.ecofarm_backend.infrastructure.persistence.entity.Anchor;
import jakarta.ecofarm_backend.infrastructure.persistence.entity.AuditLog;
import jakarta.ecofarm_backend.infrastructure.persistence.entity.Batch;
import jakarta.ecofarm_backend.infrastructure.persistence.entity.CultivationEvent;
import jakarta.ecofarm_backend.infrastructure.persistence.entity.LedgerRecord;
import jakarta.ecofarm_backend.infrastructure.persistence.entity.MerkleSnapshot;
import jakarta.ecofarm_backend.infrastructure.persistence.entity.OutboxEvent;
import jakarta.ecofarm_backend.infrastructure.persistence.repository.BatchRepository;
import jakarta.ecofarm_backend.infrastructure.service.AnchorService;
import jakarta.ecofarm_backend.infrastructure.service.AuditLogService;
import jakarta.ecofarm_backend.infrastructure.service.BlockchainAnchoringService;
import jakarta.ecofarm_backend.infrastructure.service.CultivationEventService;
import jakarta.ecofarm_backend.infrastructure.service.LedgerRecordService;
import jakarta.ecofarm_backend.infrastructure.service.MerkleSnapshotService;
import jakarta.ecofarm_backend.infrastructure.service.OutboxEventService;
import jakarta.ejb.Schedule;
import jakarta.ejb.Singleton;
import jakarta.inject.Inject;
import org.web3j.crypto.Hash;

import java.util.List;
import java.util.Objects;
import java.util.concurrent.Semaphore;

@Singleton
public class BlockchainAnchoringServiceImpl implements BlockchainAnchoringService {

    @Inject
    private OutboxEventService outboxEventService;

    @Inject
    private AnchorService anchorService;

    @Inject
    private AuditLogService auditLogService;

    @Inject
    private BesuClient besuClient;

    @Inject
    private BlockchainConfig config;

    @Inject
    private PolygonClient polygonClient;

    @Inject
    private MerkleSnapshotService merkleSnapshotService;

    @Inject
    private BatchRepository batchRepository;

    @Inject
    private LedgerRecordService ledgerRecordService;

    @Inject
    private CultivationEventService cultivationEventService;

    private static final ObjectMapper MAPPER = new ObjectMapper();
    private final Semaphore rateLimiter = new Semaphore(2);

    @Override
    @Schedule(second = "*/10", minute = "*", hour = "*", persistent = false)
    public void processOutbox() {
        try {
            List<OutboxEvent> pending = outboxEventService.findPending();
            int processed = 0;
            for (OutboxEvent event : pending) {
                if (processed >= 10) break;
                try {
                    rateLimiter.acquire();
                    try {
                        processSingleEvent(event);
                        processed++;
                    } finally {
                        rateLimiter.release();
                    }
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    break;
                }
            }
        } catch (Exception e) {
            System.err.println("Error in processOutbox: " + e.getMessage());
        }
    }

    private void processSingleEvent(OutboxEvent event) {
        try {
            if (outboxEventService.existsProcessedByBatchIdHashAndSeq(event.getBatchIdHash(), event.getSeq())) {
                outboxEventService.complete(event);
                return;
            }

            String rawPayload = event.getPayload();
            JsonNode payload = parsePayload(rawPayload);
            MerkleSnapshot snapshot = resolveSnapshot(payload);
            OutboxTarget target = event.getTargetChain() != null ? event.getTargetChain() : OutboxTarget.BOTH;

            String lastTxHash = null;
            if (target == OutboxTarget.PRIVATE || target == OutboxTarget.BOTH) {
                String besuData = prepareBesuEventData(event, rawPayload, payload);
                String besuTxHash = besuClient.sendTransaction(besuData);
                long besuBlock = besuClient.getCurrentBlockNumber();
                lastTxHash = besuTxHash;

                recordLedgerAndConfirmEvent(payload, besuData, besuTxHash, besuBlock);

                if (snapshot != null) {
                    upsertAnchor(snapshot, BlockchainChainUtil.privateChainName(config), besuTxHash, besuBlock);
                }
            }

            if (target == OutboxTarget.PUBLIC) {
                if (config == null || config.getPublicRpcEndpoint() == null || config.getPublicRpcEndpoint().isBlank()) {
                    throw new IllegalStateException("PUBLIC_RPC_ENDPOINT is not configured for PUBLIC outbox target");
                }
                String polygonData = preparePolygonAnchorData(event, rawPayload, payload, snapshot);
                String polygonTxHash = polygonClient.sendTransaction(polygonData);
                long polygonBlock = polygonClient.getCurrentBlockNumber();
                lastTxHash = polygonTxHash;
                if (snapshot != null) {
                    upsertAnchor(snapshot, BlockchainChainUtil.publicChainName(config), polygonTxHash, polygonBlock);
                }
            } else if (target == OutboxTarget.BOTH) {
                if (config != null && config.getPublicRpcEndpoint() != null && !config.getPublicRpcEndpoint().isBlank()) {
                    String polygonData = preparePolygonAnchorData(event, rawPayload, payload, snapshot);
                    try {
                        String polygonTxHash = polygonClient.sendTransaction(polygonData);
                        long polygonBlock = polygonClient.getCurrentBlockNumber();
                        if (snapshot != null) {
                            upsertAnchor(snapshot, BlockchainChainUtil.publicChainName(config), polygonTxHash, polygonBlock);
                        }
                    } catch (Exception polyEx) {
                        System.err.println("Polygon anchoring warning (queued for PUBLIC retry): " + polyEx.getMessage());
                        boolean queued = enqueuePublicRetry(event, polygonData);
                        if (!queued && snapshot != null && snapshot.getId() != null) {
                            markChainAnchorFailed(snapshot.getId(), true);
                        }
                    }
                }
            }

            outboxEventService.complete(event);

            if (auditLogService != null) {
                auditLogService.persist(buildAuditLog(
                        "OUTBOX_PROCESS_SUCCESS",
                        "outbox_events",
                        event.getId(),
                        "{\"txHash\":\"" + (lastTxHash != null ? lastTxHash : "")
                                + "\",\"targetChain\":\"" + target.name()
                                + "\",\"batchIdHash\":\"" + event.getBatchIdHash() + "\"}"
                ));
            }
        } catch (Exception e) {
            handleFailure(event, e);
        }
    }

    private boolean enqueuePublicRetry(OutboxEvent sourceEvent, String polygonData) {
        if (outboxEventService == null || sourceEvent == null || sourceEvent.getBatchIdHash() == null) {
            return false;
        }
        try {
            if (!outboxEventService.existsPendingByBatchIdHashAndRange(
                    sourceEvent.getBatchIdHash(), 0, 0, OutboxTarget.PUBLIC)) {
                int nextSeq = outboxEventService.findNextSeqByBatchIdHash(sourceEvent.getBatchIdHash());
                OutboxEvent retryOutbox = OutboxEvent.builder()
                        .batchIdHash(sourceEvent.getBatchIdHash())
                        .seq(nextSeq)
                        .targetChain(OutboxTarget.PUBLIC)
                        .payload(polygonData)
                        .status(OutboxEvent.OutboxStatus.PENDING)
                        .retryCount(0)
                        .build();
                outboxEventService.persist(retryOutbox);
            }
            return true;
        } catch (Exception ex) {
            System.err.println("Failed to enqueue PUBLIC retry outbox: " + ex.getMessage());
            return false;
        }
    }

    private void recordLedgerAndConfirmEvent(JsonNode payload, String besuData, String txHash, long blockNumber) {
        if (payload == null || !payload.hasNonNull("eventId")) {
            return;
        }
        long eventId = payload.get("eventId").asLong(-1L);
        if (eventId <= 0 || cultivationEventService == null) {
            return;
        }
        CultivationEvent cultivationEvent = cultivationEventService.findById(eventId).orElse(null);
        if (cultivationEvent == null) {
            return;
        }
        if (cultivationEvent.getStatus() == EventChainStatus.PENDING) {
            cultivationEvent.setStatus(EventChainStatus.CONFIRMED);
            cultivationEventService.save(cultivationEvent);
        }
        if (ledgerRecordService != null) {
            if (txHash != null && !txHash.isBlank()) {
                var existingLedger = ledgerRecordService.findByTransactionId(txHash);
                if (existingLedger != null && existingLedger.isPresent()) {
                    return;
                }
            }
            JsonNode besuNode = parsePayload(besuData);
            String eventHash = (besuNode != null && besuNode.hasNonNull("eventHash"))
                    ? besuNode.get("eventHash").asText()
                    : Hash.sha3String(besuData == null ? "" : besuData);
            LedgerRecord record = LedgerRecord.builder()
                    .event(cultivationEvent)
                    .blockchainHash(eventHash)
                    .transactionId(txHash)
                    .blockNumber(blockNumber)
                    .confirmedAt(System.currentTimeMillis())
                    .build();
            record.applyStatus(LedgerRecordStatus.CONFIRMED);
            ledgerRecordService.persist(record);
        }
    }

    private void handleFailure(OutboxEvent event, Exception e) {
        String msg = e.getMessage() != null ? e.getMessage() : e.getClass().getName();
        int currentRetries = event.getRetryCount() != null ? event.getRetryCount() : 0;
        boolean isDeadLetter = (currentRetries + 1) >= 5;

        if (isDeadLetter) {
            outboxEventService.markFailed(event, "DLQ: " + msg);
            markSnapshotAnchorFailedOnDeadLetter(event);
            auditLogError(event, "DLQ_EXCEEDED_ATTEMPTS: " + msg);
            System.err.println("DLQ ALERT: Event " + event.getId()
                    + " for batchIdHash " + event.getBatchIdHash()
                    + " permanently failed after " + (currentRetries + 1) + " attempts. Reason: " + msg);
        } else {
            outboxEventService.incrementAttempts(event);
            auditLogError(event, "RETRY_" + (currentRetries + 1) + ": " + msg);
        }
    }

    private void markSnapshotAnchorFailedOnDeadLetter(OutboxEvent event) {
        if (merkleSnapshotService == null || anchorService == null) {
            return;
        }
        try {
            JsonNode payload = parsePayload(event.getPayload());
            MerkleSnapshot snapshot = resolveSnapshot(payload);
            if (snapshot == null || snapshot.getId() == null) {
                return;
            }
            OutboxTarget target = event.getTargetChain() != null ? event.getTargetChain() : OutboxTarget.BOTH;
            if (target == OutboxTarget.PRIVATE || target == OutboxTarget.BOTH) {
                markChainAnchorFailed(snapshot.getId(), false);
            }
            if (target == OutboxTarget.PUBLIC || target == OutboxTarget.BOTH) {
                markChainAnchorFailed(snapshot.getId(), true);
            }
            markBatchAnchorFailedIfApplicable(snapshot.getId());
        } catch (Exception ignored) {
        }
    }

    private void markChainAnchorFailed(Long snapshotId, boolean publicChain) {
        if (anchorService == null || snapshotId == null) {
            return;
        }
        for (Anchor anchor : anchorService.findBySnapshotId(snapshotId)) {
            boolean matches = publicChain
                    ? BlockchainChainUtil.isPublicChainName(anchor.getChainName(), config)
                    : BlockchainChainUtil.isPrivateChainName(anchor.getChainName(), config);
            if (matches && (anchor.getStatus() == AnchorStatus.PENDING || anchor.getStatus() == AnchorStatus.SUBMITTED)) {
                if (anchor.canFire(AnchorEvent.FAIL)) {
                    anchor.applyStatus(anchor.fire(AnchorEvent.FAIL));
                } else {
                    anchor.applyStatus(AnchorStatus.FAILED);
                }
                anchorService.merge(anchor);
            }
        }
    }

    private void markBatchAnchorFailedIfApplicable(Long snapshotId) {
        if (batchRepository == null || anchorService == null || snapshotId == null) {
            return;
        }
        boolean hasConfirmed = anchorService.findBySnapshotId(snapshotId).stream()
                .anyMatch(a -> a.getStatus() == AnchorStatus.CONFIRMED);
        if (hasConfirmed) {
            return;
        }
        Batch batch = batchRepository.findBySnapshotId(snapshotId);
        if (batch != null && batch.getStatus() == BatchStatus.ANCHORING) {
            batch.applyStatus(BatchStatus.ANCHOR_FAILED);
            batchRepository.save(batch);
        }
    }

    private void auditLogError(OutboxEvent event, String errorMsg) {
        try {
            AuditError auditError = AuditError.builder()
                    .message(errorMsg)
                    .batchIdHash(event.getBatchIdHash())
                    .seq(event.getSeq())
                    .build();
            auditLogService.persist(buildAuditLog(
                    "OUTBOX_PROCESS_ERROR",
                    "outbox_events",
                    event.getId(),
                    auditError.toString()));
        } catch (Exception ignored) {
        }
    }

    private JsonNode parsePayload(String payload) {
        if (payload == null || payload.isBlank()) {
            return null;
        }
        try {
            return MAPPER.readTree(payload);
        } catch (Exception e) {
            return null;
        }
    }

    private String prepareBesuEventData(OutboxEvent event, String rawPayload, JsonNode payload) {
        try {
            if (payload != null
                    && payload.hasNonNull("eventHash")
                    && payload.hasNonNull("prevHash")
                    && payload.hasNonNull("batchId")) {
                return rawPayload;
            }
            ObjectNode node = MAPPER.createObjectNode();
            String batchId = firstNonBlankText(payload, "batchId", "batchIdHash");
            if (batchId == null && event != null) {
                batchId = event.getBatchIdHash();
            }
            String eventHash = firstNonBlankText(payload, "eventHash", "rootHash", "merkleRoot", "root");
            if (eventHash == null) {
                eventHash = Hash.sha3String(rawPayload == null ? "" : rawPayload);
            }
            String prevHash = firstNonBlankText(payload, "prevHash");
            if (prevHash == null) {
                prevHash = MerkleHashUtil.ZERO_HASH;
            }
            if (batchId != null) {
                node.put("batchId", batchId);
            }
            node.put("eventHash", eventHash);
            node.put("prevHash", prevHash);
            node.put("payload", rawPayload == null ? "" : rawPayload);
            return MAPPER.writeValueAsString(node);
        } catch (Exception e) {
            return rawPayload;
        }
    }

    private String preparePolygonAnchorData(OutboxEvent event, String rawPayload, JsonNode payload, MerkleSnapshot snapshot) {
        try {
            String batchId = firstNonBlankText(payload, "batchId", "batchIdHash");
            if (batchId == null && event != null) {
                batchId = event.getBatchIdHash();
            }
            String root = firstNonBlankText(payload, "root", "rootHash", "merkleRoot");
            if (root == null && snapshot != null) {
                root = snapshot.getRootHash();
            }
            Long count = firstLongOrNull(payload, "count", "eventCount");
            if (count == null && snapshot != null && snapshot.getEventCount() != null) {
                count = snapshot.getEventCount().longValue();
            }
            if (count == null) {
                count = 1L;
            }
            Long fromSeq = firstLongOrNull(payload, "fromSeq");
            if (fromSeq == null) {
                fromSeq = 1L;
            }
            Long toSeq = firstLongOrNull(payload, "toSeq");
            if (toSeq == null) {
                toSeq = count;
            }
            boolean update = payload != null && payload.path("update").asBoolean(false);

            ObjectNode node = MAPPER.createObjectNode();
            if (batchId != null) {
                node.put("batchId", batchId);
            }
            if (root != null) {
                node.put("root", root);
                node.put("rootHash", root);
                node.put("merkleRoot", root);
            }
            node.put("fromSeq", fromSeq);
            node.put("toSeq", toSeq);
            node.put("count", count);
            node.put("update", update);
            if (snapshot != null && snapshot.getId() != null) {
                node.put("snapshotId", snapshot.getId());
            }
            return MAPPER.writeValueAsString(node);
        } catch (Exception e) {
            return rawPayload;
        }
    }

    private static String firstNonBlankText(JsonNode node, String... fields) {
        if (node == null) {
            return null;
        }
        for (String field : fields) {
            JsonNode value = node.get(field);
            if (value != null && value.isTextual() && !value.asText().isBlank()) {
                return value.asText();
            }
        }
        return null;
    }

    private static Long firstLongOrNull(JsonNode node, String... fields) {
        if (node == null) {
            return null;
        }
        for (String field : fields) {
            JsonNode value = node.get(field);
            if (value != null && !value.isNull() && value.isNumber()) {
                return value.asLong();
            }
        }
        return null;
    }

    private MerkleSnapshot resolveSnapshot(JsonNode payload) {
        if (payload == null || !payload.hasNonNull("snapshotId") || merkleSnapshotService == null) {
            return null;
        }
        try {
            return merkleSnapshotService.findById(payload.get("snapshotId").asLong());
        } catch (Exception e) {
            System.err.println("Không tìm thấy Merkle snapshot cho anchor: " + e.getMessage());
            return null;
        }
    }

    private void upsertAnchor(MerkleSnapshot snapshot, String chainName, String txHash, long blockNumber) {
        Anchor anchor = null;
        if (snapshot.getId() != null) {
            anchor = anchorService.findBySnapshotId(snapshot.getId()).stream()
                    .filter(a -> Objects.equals(a.getChainName(), chainName))
                    .findFirst()
                    .orElse(null);
        }
        if (anchor == null) {
            anchor = new Anchor();
        }
        anchor.setSnapshot(snapshot);
        anchor.setChainName(chainName);
        anchor.setBlockchainTxHash(txHash);
        anchor.applyStatus(AnchorStatus.SUBMITTED);
        anchor.setBlockNumber(blockNumber);
        anchorService.merge(anchor);
    }

    private BlockchainClient selectClient(String chainName) {
        return BlockchainChainUtil.isPublicChainName(chainName, config) ? polygonClient : besuClient;
    }

    @Override
    @Schedule(second = "0/5", minute = "*", hour = "*", persistent = false, info = "checkConfirmations")
    public void checkConfirmations() {
        try {
            for (Anchor anchor : anchorService.findByStatus(AnchorStatus.SUBMITTED)) {
                if (anchor.getBlockchainTxHash() == null) continue;
                try {
                    boolean isPublic = BlockchainChainUtil.isPublicChainName(anchor.getChainName(), config);
                    int required = isPublic
                            ? (config.getRequiredConfirmations() != null ? config.getRequiredConfirmations() : 12)
                            : (config.getPrivateRequiredConfirmations() != null ? config.getPrivateRequiredConfirmations() : 1);
                    BlockchainClient client = selectClient(anchor.getChainName());
                    int confirmations = client.getConfirmations(anchor.getBlockchainTxHash());
                    if (anchor.getBlockNumber() == null) {
                        anchor.setBlockNumber(client.getCurrentBlockNumber());
                    }
                    if (confirmations < 0) {
                        if (anchor.canFire(AnchorEvent.FAIL)) {
                            anchor.applyStatus(anchor.fire(AnchorEvent.FAIL));
                        } else {
                            anchor.applyStatus(AnchorStatus.FAILED);
                        }
                        if (anchor.getSnapshot() != null && anchor.getSnapshot().getId() != null) {
                            markBatchAnchorFailedIfApplicable(anchor.getSnapshot().getId());
                        }
                        if (auditLogService != null) {
                            auditLogService.persist(buildAuditLog(
                                    "ANCHOR_REVERTED", "anchors", anchor.getId(), anchor.toString()
                            ));
                        }
                    } else if (confirmations >= required) {
                        resolveConfirmedBlockNumber(client, anchor);
                        markBatchActive(anchor);
                        anchor.applyStatus(AnchorStatus.CONFIRMED);
                        anchor.setAnchoredAt(System.currentTimeMillis());
                        if (auditLogService != null) {
                            auditLogService.persist(buildAuditLog(
                                    "ANCHOR_CONFIRMED", "anchors", anchor.getId(), anchor.toString()
                            ));
                        }
                    }
                    anchorService.merge(anchor);
                } catch (Exception inner) {
                    System.err.println("checkConfirmations: anchor " + anchor.getId() + " failed: " + inner);
                }
            }
        } catch (Exception e) {
            System.err.println("Error in checkConfirmations: " + e.getMessage());
        }
    }

    private void resolveConfirmedBlockNumber(BlockchainClient client, Anchor anchor) {
        try {
            Long minedBlock = client.getMinedBlockNumber(anchor.getBlockchainTxHash());
            if (minedBlock != null && minedBlock > 0) {
                anchor.setBlockNumber(minedBlock);
                return;
            }
        } catch (Exception ignored) {
        }
        if (anchor.getBlockNumber() == null || anchor.getBlockNumber() <= 0) {
            try {
                long latest = client.getCurrentBlockNumber();
                if (latest > 0) {
                    anchor.setBlockNumber(latest);
                }
            } catch (Exception ignored) {
            }
        }
    }

    private void markBatchActive(Anchor anchor) {
        if (anchor.getSnapshot() == null || anchor.getSnapshot().getId() == null) {
            return;
        }
        Batch batch = batchRepository.findBySnapshotId(anchor.getSnapshot().getId());
        if (batch == null || (batch.getStatus() != BatchStatus.ANCHORING && batch.getStatus() != BatchStatus.ANCHOR_FAILED)) {
            return;
        }
        batch.applyStatus(BatchStatus.ACTIVE);
        batchRepository.save(batch);
    }

    private AuditLog buildAuditLog(String action, String entityType, Long entityId, String changes) {
        return AuditLog.builder()
                .actor(null)
                .action(action)
                .entityType(entityType)
                .entityId(entityId)
                .changes(changes)
                .timestamp(System.currentTimeMillis())
                .build();
    }
}
