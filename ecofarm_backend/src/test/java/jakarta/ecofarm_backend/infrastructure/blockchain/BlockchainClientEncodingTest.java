package jakarta.ecofarm_backend.infrastructure.blockchain;

import jakarta.ecofarm_backend.common.util.BlockchainPayloadUtil;
import org.junit.jupiter.api.Test;
import org.web3j.crypto.Hash;

import static org.junit.jupiter.api.Assertions.*;

class BlockchainClientEncodingTest {

    private static final String BATCH_HASH = Hash.sha3String("DL-GH1-121226");
    private static final String ROOT_HASH = "0x" + "aa".repeat(32);
    private static final String PREV_HASH = "0x" + "00".repeat(32);

    @Test
    void besuEncodesAppendBatchHashWhenBatchIdPresentAndLegacyAppendHashOtherwise() {
        BesuClient client = new BesuClient();

        String batchJson = "{\"batchId\":\"" + BATCH_HASH + "\",\"eventHash\":\"" + ROOT_HASH
                + "\",\"prevHash\":\"" + PREV_HASH + "\"}";
        String batchCalldata = client.encodeAppendHash(batchJson);
        assertTrue(batchCalldata.startsWith("0x"));
        assertEquals(ROOT_HASH, BlockchainPayloadUtil.extractMerkleRootFromInput(batchCalldata));
        assertTrue(BlockchainPayloadUtil.describeTransactionInput(batchCalldata).contains("appendBatchHash"));

        String legacyJson = "{\"eventHash\":\"" + ROOT_HASH + "\",\"prevHash\":\"" + PREV_HASH + "\"}";
        String legacyCalldata = client.encodeAppendHash(legacyJson);
        assertEquals(ROOT_HASH, BlockchainPayloadUtil.extractMerkleRootFromInput(legacyCalldata));
        assertTrue(BlockchainPayloadUtil.describeTransactionInput(legacyCalldata).contains("appendHash"));
    }

    @Test
    void polygonEncodesAnchorRootAndUpdateRoot() {
        PolygonClient client = new PolygonClient();

        String createJson = "{\"batchId\":\"" + BATCH_HASH + "\",\"root\":\"" + ROOT_HASH
                + "\",\"fromSeq\":1,\"toSeq\":5,\"count\":5,\"update\":false}";
        String createCalldata = client.encodeAnchorRoot(createJson);
        assertEquals(ROOT_HASH, BlockchainPayloadUtil.extractMerkleRootFromInput(createCalldata));
        assertTrue(BlockchainPayloadUtil.describeTransactionInput(createCalldata).contains("\"function\":\"anchorRoot\""));

        String updateJson = "{\"batchIdHash\":\"" + BATCH_HASH + "\",\"merkleRoot\":\"" + ROOT_HASH
                + "\",\"eventCount\":8,\"update\":true}";
        String updateCalldata = client.encodeAnchorRoot(updateJson);
        assertEquals(ROOT_HASH, BlockchainPayloadUtil.extractMerkleRootFromInput(updateCalldata));
        String described = BlockchainPayloadUtil.describeTransactionInput(updateCalldata);
        assertTrue(described.contains("\"function\":\"updateRoot\""));
        assertTrue(described.contains("\"count\":8"));
    }

    @Test
    void besuCalculateRawGasLimitScalesForLargePayloads() {
        assertEquals(java.math.BigInteger.valueOf(100_000L),
                BesuClient.calculateRawGasLimit(new byte[100]));

        byte[] largePayload = new byte[6_000];
        java.math.BigInteger gasLimit = BesuClient.calculateRawGasLimit(largePayload);
        assertTrue(gasLimit.longValue() > 100_000L);
        assertEquals(java.math.BigInteger.valueOf(167_000L), gasLimit);
    }
}
