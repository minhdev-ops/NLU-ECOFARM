package jakarta.ecofarm_backend.common.util;

import org.junit.jupiter.api.Test;
import org.web3j.abi.FunctionEncoder;
import org.web3j.abi.datatypes.Function;
import org.web3j.abi.datatypes.generated.Bytes32;
import org.web3j.abi.datatypes.generated.Uint32;
import org.web3j.abi.datatypes.generated.Uint64;
import org.web3j.utils.Numeric;

import java.math.BigInteger;
import java.nio.charset.StandardCharsets;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class BlockchainPayloadUtilTest {
    private static final String BATCH = "0x" + "11".repeat(32);
    private static final String ROOT = "0x" + "ab".repeat(32);
    private static final String PREV = "0x" + "00".repeat(32);

    @Test
    void extractRootFromJsonCalldata() {
        String json = "{\"merkleRoot\":\"" + ROOT + "\",\"batchId\":1}";
        String hex = "0x" + org.web3j.utils.Numeric.toHexString(json.getBytes(StandardCharsets.UTF_8)).substring(2);
        assertEquals(ROOT, BlockchainPayloadUtil.extractMerkleRootFromInput(hex));
    }

    @Test
    void extractRootFromAbiEncodedContractCalls() {
        String anchorRootCall = FunctionEncoder.encode(new Function("anchorRoot",
                List.of(new Bytes32(Numeric.hexStringToByteArray(BATCH)),
                        new Bytes32(Numeric.hexStringToByteArray(ROOT)),
                        new Uint64(BigInteger.ONE),
                        new Uint64(BigInteger.TEN),
                        new Uint32(BigInteger.TEN)),
                List.of()));
        assertEquals(ROOT, BlockchainPayloadUtil.extractMerkleRootFromInput(anchorRootCall));

        String updateRootCall = FunctionEncoder.encode(new Function("updateRoot",
                List.of(new Bytes32(Numeric.hexStringToByteArray(BATCH)),
                        new Bytes32(Numeric.hexStringToByteArray(ROOT)),
                        new Uint64(BigInteger.ONE),
                        new Uint64(BigInteger.valueOf(5)),
                        new Uint32(BigInteger.valueOf(5))),
                List.of()));
        assertEquals(ROOT, BlockchainPayloadUtil.extractMerkleRootFromInput(updateRootCall));

        String anchorBatchCall = FunctionEncoder.encode(new Function("anchorBatch",
                List.of(new Bytes32(Numeric.hexStringToByteArray(BATCH)),
                        new Bytes32(Numeric.hexStringToByteArray(ROOT))),
                List.of()));
        assertEquals(ROOT, BlockchainPayloadUtil.extractMerkleRootFromInput(anchorBatchCall));

        String appendBatchCall = FunctionEncoder.encode(new Function("appendBatchHash",
                List.of(new Bytes32(Numeric.hexStringToByteArray(BATCH)),
                        new Bytes32(Numeric.hexStringToByteArray(ROOT)),
                        new Bytes32(Numeric.hexStringToByteArray(PREV))),
                List.of()));
        assertEquals(ROOT, BlockchainPayloadUtil.extractMerkleRootFromInput(appendBatchCall));

        String appendCall = FunctionEncoder.encode(new Function("appendHash",
                List.of(new Bytes32(Numeric.hexStringToByteArray(ROOT)),
                        new Bytes32(Numeric.hexStringToByteArray(PREV))),
                List.of()));
        assertEquals(ROOT, BlockchainPayloadUtil.extractMerkleRootFromInput(appendCall));

        assertEquals(ROOT, BlockchainPayloadUtil.extractMerkleRootFromInput(ROOT));
    }

    @Test
    void describeTransactionInputDecodesAnchorRootAbi() {
        String anchorRootCall = FunctionEncoder.encode(new Function("anchorRoot",
                List.of(new Bytes32(Numeric.hexStringToByteArray(BATCH)),
                        new Bytes32(Numeric.hexStringToByteArray(ROOT)),
                        new Uint64(BigInteger.ONE),
                        new Uint64(BigInteger.TEN),
                        new Uint32(BigInteger.TEN)),
                List.of()));
        String described = BlockchainPayloadUtil.describeTransactionInput(anchorRootCall);
        assertTrue(described.contains("\"function\":\"anchorRoot\""));
        assertTrue(described.contains(ROOT));
        assertTrue(described.contains("\"count\":10"));
    }

    @Test
    void normalizeRootAcceptsMixedCaseAndOptionalPrefix() {
        String upper = "0X" + "AB".repeat(32);
        assertEquals(ROOT, BlockchainPayloadUtil.normalizeRoot(upper));
        assertEquals(ROOT, BlockchainPayloadUtil.normalizeRoot("  " + "AB".repeat(32) + " "));
    }

    @Test
    void normalizeRootRejectsMalformedValues() {
        assertNull(BlockchainPayloadUtil.normalizeRoot(null));
        assertNull(BlockchainPayloadUtil.normalizeRoot(""));
        assertNull(BlockchainPayloadUtil.normalizeRoot("0x1234"));
        assertNull(BlockchainPayloadUtil.normalizeRoot("0x" + "zz".repeat(32)));
        assertNull(BlockchainPayloadUtil.normalizeRoot("0x" + "ab".repeat(31) + "zz"));
    }

    @Test
    void extractRootReturnsNullForNonPayloadInput() {
        assertNull(BlockchainPayloadUtil.extractMerkleRootFromInput(null));
        assertNull(BlockchainPayloadUtil.extractMerkleRootFromInput(""));
        assertNull(BlockchainPayloadUtil.extractMerkleRootFromInput("0x123"));
        assertNull(BlockchainPayloadUtil.extractMerkleRootFromInput("0xaabb"));
        assertNull(BlockchainPayloadUtil.extractMerkleRootFromInput("not-hex-at-all"));
    }

    @Test
    void jsonWithoutValidRootYieldsNull() {
        String json = "{\"merkleRoot\":\"short\"}";
        String hex = org.web3j.utils.Numeric.toHexString(json.getBytes(StandardCharsets.UTF_8));
        assertNull(BlockchainPayloadUtil.extractMerkleRootFromInput(hex));
    }
}
