package jakarta.ecofarm_backend.infrastructure.service.impl;

import jakarta.ecofarm_backend.common.util.BlockchainChainUtil;
import jakarta.ecofarm_backend.common.util.BlockchainPayloadUtil;
import jakarta.ecofarm_backend.config.BlockchainConfig;
import jakarta.ecofarm_backend.infrastructure.blockchain.BesuClient;
import jakarta.ecofarm_backend.infrastructure.blockchain.BlockchainClient;
import jakarta.ecofarm_backend.infrastructure.blockchain.PolygonClient;
import jakarta.ecofarm_backend.infrastructure.persistence.entity.Anchor;
import jakarta.ecofarm_backend.infrastructure.persistence.entity.MerkleSnapshot;
import jakarta.ecofarm_backend.infrastructure.service.AnchorService;
import jakarta.ecofarm_backend.infrastructure.service.MerkleSnapshotService;
import jakarta.ecofarm_backend.infrastructure.service.ReconciliationService;
import jakarta.ecofarm_backend.infrastructure.service.ReconciliationView;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

@ApplicationScoped
public class ReconciliationServiceImpl implements ReconciliationService {

    @Inject
    private MerkleSnapshotService snapshotService;

    @Inject
    private AnchorService anchorService;

    @Inject
    private BesuClient besuClient;

    @Inject
    private PolygonClient polygonClient;

    @Inject
    private BlockchainConfig config;

    @Override
    public List<ReconciliationView> reconcileAll() {
        List<MerkleSnapshot> snapshots = snapshotService.findAll();
        List<ReconciliationView> items = new ArrayList<>();

        Map<String, String> rootCache = new HashMap<>();

        for (MerkleSnapshot snapshot : snapshots) {
            List<Anchor> anchors = snapshot.getId() != null
                    ? anchorService.findBySnapshotId(snapshot.getId())
                    : Collections.emptyList();

            Anchor privateAnchor = latestAnchor(anchors, false);
            Anchor publicAnchor = latestAnchor(anchors, true);

            String privateRoot = cachedRoot(privateAnchor, false, rootCache);
            String publicRoot = cachedRoot(publicAnchor, true, rootCache);

            ReconciliationView item = new ReconciliationView(
                    snapshot.getBatch() != null ? snapshot.getBatch().getId() : null,
                    snapshot.getBatch() != null ? snapshot.getBatch().getBatchCode() : "BATCH-?",
                    snapshot.getRootHash(),
                    privateRoot,
                    publicRoot,
                    resolveResult(snapshot.getRootHash(), privateAnchor, privateRoot, publicAnchor, publicRoot)
            );

            items.add(item);
        }

        return items;
    }

    private String cachedRoot(Anchor anchor, boolean publicChain, Map<String, String> cache) {
        if (anchor == null || anchor.getBlockchainTxHash() == null || anchor.getBlockchainTxHash().isBlank()) {
            return null;
        }
        return cache.computeIfAbsent(anchor.getBlockchainTxHash(), key -> readRoot(anchor, publicChain));
    }

    private String resolveResult(String dbRoot,
                                 Anchor privateAnchor, String privateRoot,
                                 Anchor publicAnchor, String publicRoot) {
        if (privateAnchor == null && publicAnchor == null) {
            return "MISMATCH_DB_PRIVATE";
        }
        if (privateAnchor != null) {
            if (privateRoot == null || dbRoot == null || !dbRoot.equalsIgnoreCase(privateRoot)) {
                return "MISMATCH_DB_PRIVATE";
            }
        }
        if (publicAnchor != null) {
            if (publicRoot == null || dbRoot == null || !dbRoot.equalsIgnoreCase(publicRoot)) {
                return "MISMATCH_DB_PUBLIC";
            }
        }
        return "OK";
    }

    private String readRoot(Anchor anchor, boolean publicChain) {
        if (anchor == null || anchor.getBlockchainTxHash() == null || anchor.getBlockchainTxHash().isBlank()) {
            return null;
        }
        try {
            BlockchainClient client = publicChain ? polygonClient : besuClient;
            String input = client.getTransactionInput(anchor.getBlockchainTxHash());
            return BlockchainPayloadUtil.extractMerkleRootFromInput(input);
        } catch (Exception e) {
            System.err.println("Không đọc được root từ tx " + anchor.getBlockchainTxHash()
                    + " trên chain " + (publicChain ? "public" : "private") + ": " + e.getMessage());
            return null;
        }
    }

    private Anchor latestAnchor(List<Anchor> anchors, boolean publicChain) {
        if (anchors == null) {
            return null;
        }
        return anchors.stream()
                .filter(a -> publicChain
                        ? BlockchainChainUtil.isPublicChainName(a.getChainName(), config)
                        : BlockchainChainUtil.isPrivateChainName(a.getChainName(), config))
                .max(Comparator.comparing(a -> a.getId() != null ? a.getId() : Long.MIN_VALUE))
                .orElse(null);
    }
}
