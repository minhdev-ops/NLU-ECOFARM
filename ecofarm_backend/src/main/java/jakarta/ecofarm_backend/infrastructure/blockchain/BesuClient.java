package jakarta.ecofarm_backend.infrastructure.blockchain;

import java.io.IOException;
import java.math.BigInteger;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import jakarta.ecofarm_backend.common.util.BlockchainPayloadUtil;
import jakarta.ecofarm_backend.config.BlockchainConfig;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import org.web3j.abi.FunctionEncoder;
import org.web3j.abi.datatypes.Function;
import org.web3j.abi.datatypes.generated.Bytes32;
import org.web3j.crypto.Credentials;
import org.web3j.crypto.RawTransaction;
import org.web3j.crypto.TransactionEncoder;
import org.web3j.protocol.Web3j;
import org.web3j.protocol.core.DefaultBlockParameterName;
import org.web3j.protocol.core.methods.response.EthBlockNumber;
import org.web3j.protocol.core.methods.response.EthChainId;
import org.web3j.protocol.core.methods.response.EthGetTransactionCount;
import org.web3j.protocol.core.methods.response.EthGetTransactionReceipt;
import org.web3j.protocol.core.methods.response.EthSendTransaction;
import org.web3j.protocol.http.HttpService;
import org.web3j.utils.Numeric;

@ApplicationScoped
public class BesuClient implements BlockchainClient {

    @Inject
    BlockchainConfig config;

    private volatile Web3j web3j;
    private volatile Credentials credentials;
    private final Object txSendLock = new Object();

    public BesuClient() {
    }

    @Override
    public void connect() throws IOException {
        ensureConnected();
    }

    @Override
    public void disconnect() {
        Web3j current = web3j;
        if (current != null) {
            current.shutdown();
            web3j = null;
            credentials = null;
        }
    }

    @Override
    public boolean isConnected() {
        if (web3j != null) {
            try {
                web3j.ethBlockNumber().send();
                return true;
            } catch (Exception e) {
                disconnect();
                return false;
            }
        }
        return false;
    }

    @Override
    public String sendTransaction(String data) throws Exception {
        ensureConnected();
        String contractAddr = config.getPrivateContractAddress();
        if (contractAddr != null && !contractAddr.isBlank()) {
            String encoded = encodeAppendHash(data);
            return sendContractTransaction(contractAddr, encoded);
        }
        byte[] payload = hexOrUtf8(data);
        String txHash;
        synchronized (txSendLock) {
            EthGetTransactionCount nonceResp = web3j.ethGetTransactionCount(credentials.getAddress(), DefaultBlockParameterName.PENDING).send();
            if (nonceResp.hasError()) {
                throw new RuntimeException("Besu eth_getTransactionCount error: " + nonceResp.getError().getMessage());
            }
            long nonce = nonceResp.getTransactionCount().longValueExact();
            BigInteger gasPrice = BigInteger.valueOf(config.getPrivateGasPrice());
            BigInteger gasLimit = calculateRawGasLimit(payload);
            RawTransaction raw = RawTransaction.createTransaction(BigInteger.valueOf(nonce), gasPrice, gasLimit, credentials.getAddress(), BigInteger.ZERO, Numeric.toHexString(payload));

            long chainId = Long.parseLong(config.getPrivateNetworkId());
            byte[] signed = TransactionEncoder.signMessage(raw, chainId, credentials);
            EthSendTransaction resp = web3j.ethSendRawTransaction(Numeric.toHexString(signed)).send();
            if (resp.hasError()) {
                throw new RuntimeException("eth_sendRawTransaction error: " + resp.getError().getMessage());
            }
            txHash = resp.getTransactionHash();
        }
        if (txHash == null || txHash.isEmpty()) {
            throw new RuntimeException("eth_sendRawTransaction returned no hash");
        }
        return txHash;
    }

    static BigInteger calculateRawGasLimit(byte[] payload) {
        long len = payload != null ? payload.length : 0L;
        long estimated = 21_000L + len * 16L + 50_000L;
        return BigInteger.valueOf(Math.min(10_000_000L, Math.max(100_000L, estimated)));
    }

    private static final ObjectMapper JSON_MAPPER = new ObjectMapper();

    /**
     * Encode appendBatchHash(bytes32 batchId, bytes32 eventHash, bytes32 prevHash) nếu có batchId hợp lệ,
     * hoặc fallback sang appendHash(bytes32 eventHash, bytes32 prevHash) cho EventLogAnchor contract.
     */
    String encodeAppendHash(String data) {
        try {
            JsonNode node = JSON_MAPPER.readTree(data);
            String eventHash = node.hasNonNull("eventHash") ? node.get("eventHash").asText() : null;
            String prevHash = node.hasNonNull("prevHash") ? node.get("prevHash").asText() : null;
            String batchId = node.hasNonNull("batchId") ? node.get("batchId").asText()
                    : (node.hasNonNull("batchIdHash") ? node.get("batchIdHash").asText() : null);
            if (eventHash == null || prevHash == null) {
                throw new IllegalArgumentException("appendHash payload requires eventHash and prevHash");
            }
            if (isValidBytes32Hex(batchId)) {
                Function function = new Function(
                        "appendBatchHash",
                        List.of(new Bytes32(toBytes32(batchId)), new Bytes32(toBytes32(eventHash)), new Bytes32(toBytes32(prevHash))),
                        List.of());
                return FunctionEncoder.encode(function);
            }
            Function function = new Function(
                    "appendHash",
                    List.of(new Bytes32(toBytes32(eventHash)), new Bytes32(toBytes32(prevHash))),
                    List.of());
            return FunctionEncoder.encode(function);
        } catch (IllegalArgumentException e) {
            throw e;
        } catch (Exception e) {
            throw new IllegalArgumentException("Failed to encode appendHash function: " + e.getMessage(), e);
        }
    }

    private static boolean isValidBytes32Hex(String hex) {
        if (hex == null || hex.isBlank()) {
            return false;
        }
        String clean = hex.startsWith("0x") || hex.startsWith("0X") ? hex.substring(2) : hex;
        return clean.length() == 64 && clean.matches("[0-9a-fA-F]{64}");
    }

    private static byte[] toBytes32(String hex) {
        String clean = hex.startsWith("0x") || hex.startsWith("0X") ? hex.substring(2) : hex;
        if (clean.length() != 64 || !clean.matches("[0-9a-fA-F]+")) {
            throw new IllegalArgumentException("Invalid bytes32 hex value: " + hex);
        }
        return Numeric.hexStringToByteArray("0x" + clean);
    }

    private String sendContractTransaction(String contractAddress, String encodedData) throws Exception {
        String txHash;
        synchronized (txSendLock) {
            EthGetTransactionCount nonceResp = web3j.ethGetTransactionCount(credentials.getAddress(), DefaultBlockParameterName.PENDING).send();
            if (nonceResp.hasError()) {
                throw new RuntimeException("Besu eth_getTransactionCount error: " + nonceResp.getError().getMessage());
            }
            long nonce = nonceResp.getTransactionCount().longValueExact();
            BigInteger gasPrice = BigInteger.valueOf(config.getPrivateGasPrice());
            RawTransaction raw = RawTransaction.createTransaction(BigInteger.valueOf(nonce), gasPrice, BigInteger.valueOf(200_000L), contractAddress, BigInteger.ZERO, encodedData);

            long chainId = Long.parseLong(config.getPrivateNetworkId());
            byte[] signed = TransactionEncoder.signMessage(raw, chainId, credentials);
            EthSendTransaction resp = web3j.ethSendRawTransaction(Numeric.toHexString(signed)).send();
            if (resp.hasError()) {
                throw new RuntimeException("appendHash eth_sendRawTransaction error: " + resp.getError().getMessage());
            }
            txHash = resp.getTransactionHash();
        }
        if (txHash == null || txHash.isEmpty()) {
            throw new RuntimeException("appendHash eth_sendRawTransaction returned no hash");
        }
        return txHash;
    }

    @Override
    public long getCurrentBlockNumber() throws IOException {
        ensureConnected();
        try {
            EthBlockNumber resp = web3j.ethBlockNumber().send();
            if (resp.hasError()) {
                throw new RuntimeException("eth_blockNumber error: " + resp.getError().getMessage());
            }
            return resp.getBlockNumber().longValueExact();
        } catch (IOException e) {
            throw new RuntimeException("Besu eth_blockNumber I/O failure: " + e.getMessage(), e);
        }
    }

    @Override
    public int getConfirmations(String txHash) throws Exception {
        ensureConnected();
        EthGetTransactionReceipt receiptResp = web3j.ethGetTransactionReceipt(txHash).send();
        if (receiptResp.hasError()) {
            throw new RuntimeException("eth_getTransactionReceipt error: " + receiptResp.getError().getMessage());
        }
        if (receiptResp.getTransactionReceipt().isEmpty()) {
            return 0;
        }
        var receipt = receiptResp.getTransactionReceipt().get();
        if ("0x0".equalsIgnoreCase(receipt.getStatus())) {
            return -1;
        }
        long minedAt = receipt.getBlockNumber().longValueExact();
        long latest = web3j.ethBlockNumber().send().getBlockNumber().longValueExact();
        return (int) Math.max(1L, latest - minedAt + 1L);
    }

    @Override
    public Long getMinedBlockNumber(String txHash) throws Exception {
        ensureConnected();
        EthGetTransactionReceipt receiptResp = web3j.ethGetTransactionReceipt(txHash).send();
        if (receiptResp.hasError() || receiptResp.getTransactionReceipt().isEmpty()) {
            return null;
        }
        BigInteger bn = receiptResp.getTransactionReceipt().get().getBlockNumber();
        return bn != null ? bn.longValueExact() : null;
    }

    public String getBatchChainRoot(String batchIdHash) throws Exception {
        String contractAddr = config != null ? config.getPrivateContractAddress() : null;
        if (contractAddr == null || contractAddr.isBlank() || !isValidBytes32Hex(batchIdHash)) {
            return null;
        }
        Function function = new Function(
                "getBatchChainRoot",
                List.of(new Bytes32(toBytes32(batchIdHash))),
                List.of());
        return callContract(contractAddr, FunctionEncoder.encode(function));
    }

    @Override
    public String callContract(String contractAddress, String data) throws Exception {
        ensureConnected();
        org.web3j.protocol.core.methods.response.EthCall resp = web3j.ethCall(org.web3j.protocol.core.methods.request.Transaction.createEthCallTransaction(null, contractAddress, data), DefaultBlockParameterName.LATEST).send();
        if (resp.hasError()) {
            throw new RuntimeException("Besu eth_call error: " + resp.getError().getMessage());
        }
        String value = resp.getValue();
        if (value == null || value.isEmpty()) {
            throw new RuntimeException("Besu eth_call returned no value");
        }
        return value;
    }

    @Override
    public String getTransactionInput(String txHash) throws Exception {
        ensureConnected();
        org.web3j.protocol.core.methods.response.EthTransaction resp = web3j.ethGetTransactionByHash(txHash).send();
        if (resp.hasError()) {
            throw new RuntimeException("Besu eth_getTransactionByHash error: " + resp.getError().getMessage());
        }
        if (resp.getTransaction().isEmpty()) {
            throw new RuntimeException("Besu transaction not found: " + txHash);
        }
        return resp.getTransaction().get().getInput();
    }

    public Map<String, Object> getTransactionInfo(String txHash) throws IOException {
        ensureConnected();
        Map<String, Object> result = new HashMap<>();
        result.put("txHash", txHash);
        result.put("explorerUrl", config != null ? config.privateTxUrl(txHash) : null);

        org.web3j.protocol.core.methods.response.EthTransaction txResp = web3j.ethGetTransactionByHash(txHash).send();
        if (txResp.hasError()) {
            throw new IOException("Besu eth_getTransactionByHash error: " + txResp.getError().getMessage());
        }
        if (txResp.getTransaction().isPresent()) {
            org.web3j.protocol.core.methods.response.Transaction tx = txResp.getTransaction().get();
            result.put("from", tx.getFrom());
            result.put("to", tx.getTo());
            String inputHex = tx.getInput();
            result.put("rawInputHex", inputHex);
            if (inputHex != null && inputHex.startsWith("0x") && inputHex.length() > 2) {
                try {
                    result.put("decodedPayload", BlockchainPayloadUtil.describeTransactionInput(inputHex));
                } catch (Exception e) {
                    result.put("decodedPayload", "Lỗi decode: " + e.getMessage());
                }
            } else {
                result.put("decodedPayload", "");
            }
        }

        EthGetTransactionReceipt receiptResp = web3j.ethGetTransactionReceipt(txHash).send();
        if (!receiptResp.hasError() && receiptResp.getTransactionReceipt().isPresent()) {
            org.web3j.protocol.core.methods.response.TransactionReceipt receipt = receiptResp.getTransactionReceipt().get();
            result.put("status", "0x1".equalsIgnoreCase(receipt.getStatus()) ? "SUCCESS" : "FAILED");
            result.put("blockNumber", receipt.getBlockNumber() != null ? receipt.getBlockNumber().longValue() : null);
            result.put("gasUsed", receipt.getGasUsed() != null ? receipt.getGasUsed().longValue() : null);
            long latestBlock = web3j.ethBlockNumber().send().getBlockNumber().longValue();
            long minedBlock = receipt.getBlockNumber().longValue();
            result.put("confirmations", Math.max(1L, latestBlock - minedBlock + 1L));
        } else {
            result.put("status", "PENDING_OR_NOT_FOUND");
        }
        return result;
    }

    private synchronized void ensureConnected() throws IOException {
        if (web3j != null) {
            return;
        }
        Web3j client;
        EthChainId chainIdResp;
        try {
            client = Web3j.build(new HttpService(config.getPrivateRpcEndpoint()));
            chainIdResp = client.ethChainId().send();
        } catch (IOException e) {
            throw new RuntimeException("Besu RPC unreachable: " + e.getMessage(), e);
        }
        if (chainIdResp.hasError()) {
            client.shutdown();
            throw new IOException("Besu eth_chainId error: " + chainIdResp.getError().getMessage());
        }
        long actual = chainIdResp.getChainId().longValueExact();
        long expected = Long.parseLong(config.getPrivateNetworkId());
        if (actual != expected) {
            client.shutdown();
            throw new IOException("Besu chainId mismatch: endpoint has " + actual + ", config expects " + expected);
        }
        credentials = Credentials.create(config.getPrivateAccountKey());
        web3j = client;
    }

    private static byte[] hexOrUtf8(String data) {
        if (data != null && data.startsWith("0x") && data.length() % 2 == 0) {
            return Numeric.hexStringToByteArray(data);
        }
        return data == null ? new byte[0] : data.getBytes(java.nio.charset.StandardCharsets.UTF_8);
    }
}
