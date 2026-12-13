package jakarta.ecofarm_backend.infrastructure.service.impl;

import jakarta.ecofarm_backend.config.BlockchainConfig;
import jakarta.ecofarm_backend.infrastructure.blockchain.BesuClient;
import jakarta.ecofarm_backend.infrastructure.blockchain.PolygonClient;
import jakarta.ecofarm_backend.infrastructure.service.TraceService.LedgerInspectView;
import jakarta.ecofarm_backend.infrastructure.service.TraceService.OnChainTxView;
import jakarta.ecofarm_backend.infrastructure.service.TraceView;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.web3j.abi.FunctionEncoder;
import org.web3j.abi.datatypes.Function;
import org.web3j.abi.datatypes.generated.Bytes32;
import org.web3j.abi.datatypes.generated.Uint32;
import org.web3j.abi.datatypes.generated.Uint64;
import org.web3j.utils.Numeric;

import java.io.IOException;
import java.math.BigInteger;
import java.util.List;
import java.util.Map;

import static jakarta.ecofarm_backend.support.TestDoubles.inject;
import static org.junit.jupiter.api.Assertions.*;

class TraceServiceLedgerTest {

    private static final String BATCH_ID_HASH = "0x" + "11".repeat(32);
    private static final String EVENT_HASH = "0x" + "22".repeat(32);
    private static final String PREV_HASH = "0x" + "00".repeat(32);
    private static final String ROOT_HASH = "0x" + "ab".repeat(32);

    private TraceServiceImpl service;
    private boolean polygonOffline;

    @BeforeEach
    void setUp() {
        service = new TraceServiceImpl();
        polygonOffline = false;
        inject(service, "blockchainConfig", new BlockchainConfig());

        String besuCalldata = FunctionEncoder.encode(new Function("appendBatchHash",
                List.of(
                        new Bytes32(Numeric.hexStringToByteArray(BATCH_ID_HASH)),
                        new Bytes32(Numeric.hexStringToByteArray(EVENT_HASH)),
                        new Bytes32(Numeric.hexStringToByteArray(PREV_HASH))
                ),
                List.of()));

        String polygonCalldata = FunctionEncoder.encode(new Function("anchorRoot",
                List.of(
                        new Bytes32(Numeric.hexStringToByteArray(BATCH_ID_HASH)),
                        new Bytes32(Numeric.hexStringToByteArray(ROOT_HASH)),
                        new Uint64(BigInteger.ONE),
                        new Uint64(BigInteger.TWO),
                        new Uint32(BigInteger.TWO)
                ),
                List.of()));

        inject(service, "besuClient", new BesuClient() {
            @Override
            public Map<String, Object> getTransactionInfo(String txHash) {
                return Map.of(
                        "txHash", txHash,
                        "status", "SUCCESS",
                        "blockNumber", 55L,
                        "confirmations", 3L,
                        "gasUsed", 48000L,
                        "from", "0xBesuSender",
                        "to", "0xEventLogContract",
                        "explorerUrl", "http://localhost:8545/tx/" + txHash,
                        "rawInputHex", besuCalldata,
                        "decodedPayload", "{\"function\":\"appendBatchHash\",\"eventHash\":\"" + EVENT_HASH + "\"}"
                );
            }
        });

        inject(service, "polygonClient", new PolygonClient() {
            @Override
            public Map<String, Object> getTransactionInfo(String txHash) throws IOException {
                if (polygonOffline) {
                    throw new IOException("RPC timeout");
                }
                return Map.of(
                        "txHash", txHash,
                        "status", "SUCCESS",
                        "blockNumber", 9001L,
                        "confirmations", 15L,
                        "gasUsed", 65000L,
                        "from", "0xPolySender",
                        "to", "0xMerkleContract",
                        "explorerUrl", "https://amoy.polygonscan.com/tx/" + txHash,
                        "rawInputHex", polygonCalldata,
                        "decodedPayload", "{\"function\":\"anchorRoot\",\"root\":\"" + ROOT_HASH + "\"}"
                );
            }
        });
    }

    @Test
    void inspectLedgerReadsPublicPrivateAndEventTransactions() {
        TraceView view = new TraceView(
                "QR1234567890123456789012", "PRINTED", 100L, 200L,
                "PKG-1", null, 1, 10L, "DL-GH1-121226", "ACTIVE",
                null, null, null, 100, 1L, "NM-1", "Da Lat",
                "Dưa lưới Taki", null, 80, List.of(),
                List.of(new TraceView.EventView(
                        1, "SOWING", "CONFIRMED", 150L, EVENT_HASH, PREV_HASH,
                        "usr_1", "Kỹ sư A", "Gieo hạt", "{}", "0x" + "cc".repeat(32), 55L, List.of()
                )),
                null, ROOT_HASH, 1, 9L, null,
                List.of(
                        new TraceView.AnchorView(1L, 9L, "BESU_PRIVATE", "0x" + "dd".repeat(32), 55L, "CONFIRMED", 180L, null, 1),
                        new TraceView.AnchorView(2L, 9L, "POLYGON_AMOY", "0x" + "ee".repeat(32), 9001L, "CONFIRMED", 200L, "https://amoy.polygonscan.com/tx/0x" + "ee".repeat(32), 12)
                ),
                List.of(), true, false
        );

        LedgerInspectView ledger = service.inspectLedger(view.qrCode(), view);

        assertEquals("DL-GH1-121226", ledger.batchCode());
        assertNotNull(ledger.publicLedger());
        assertEquals("SUCCESS", ledger.publicLedger().status());
        assertEquals(ROOT_HASH, ledger.publicLedger().extractedRoot());
        assertNotNull(ledger.privateLedger());
        assertEquals(EVENT_HASH, ledger.privateLedger().extractedRoot());
        assertEquals(1, ledger.eventLedgers().size());
        assertEquals("0x" + "cc".repeat(32), ledger.eventLedgers().get(0).txHash());
        assertEquals("SUCCESS", ledger.eventLedgers().get(0).onChain().status());
    }

    @Test
    void inspectTransactionHandlesOfflineRpcGracefully() {
        polygonOffline = true;
        OnChainTxView tx = service.inspectTransaction("0x" + "ff".repeat(32), "polygon");

        assertEquals("UNAVAILABLE", tx.status());
        assertEquals("POLYGON_AMOY", tx.chain());
        assertNotNull(tx.error());
        assertTrue(tx.error().contains("RPC timeout"));
    }
}
