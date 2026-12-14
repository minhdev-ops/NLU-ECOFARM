package jakarta.ecofarm_backend.infrastructure.blockchain;

import java.io.IOException;
import java.math.BigInteger;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import jakarta.ecofarm_backend.common.util.BlockchainPayloadUtil;
import jakarta.ecofarm_backend.config.BlockchainConfig;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.web3j.abi.FunctionEncoder;
import org.web3j.abi.datatypes.Function;
import org.web3j.abi.datatypes.generated.Bytes32;
import org.web3j.abi.datatypes.generated.Uint32;
import org.web3j.abi.datatypes.generated.Uint64;
import org.web3j.crypto.Credentials;
import org.web3j.crypto.RawTransaction;
import org.web3j.crypto.TransactionEncoder;
import org.web3j.protocol.Web3j;
import org.web3j.protocol.core.DefaultBlockParameterName;
import org.web3j.protocol.core.methods.response.*;
import org.web3j.protocol.http.HttpService;
import org.web3j.utils.Numeric;

@ApplicationScoped
public class PolygonClient implements BlockchainClient {

    @Inject
    BlockchainConfig config;

    private static final ObjectMapper MAPPER = new ObjectMapper();

    private volatile Web3j web3j;
    private volatile Credentials credentials;
    private final Object txSendLock = new Object();

    public PolygonClient() {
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
        String contractAddress = config.getPublicContractAddress();
        if (contractAddress != null && !contractAddress.isBlank()) {
            String encoded = encodeAnchorRoot(data);
            return sendToContract(contractAddress, encoded, 300_000L, "public");
        }
        byte[] payload = hexOrUtf8(data);
        String txHash;
        synchronized (txSendLock) {
            EthGetTransactionCount nonceResp = web3j.ethGetTransactionCount(credentials.getAddress(), DefaultBlockParameterName.PENDING).send();
            if (nonceResp.hasError()) {
                throw new RuntimeException("Polygon eth_getTransactionCount error: " + nonceResp.getError().getMessage());
            }
            long nonce = nonceResp.getTransactionCount().longValueExact();
            BigInteger gasPrice = fetchGasPrice();
            BigInteger gasLimit = calculateRawGasLimit(payload);
            RawTransaction raw = RawTransaction.createTransaction(BigInteger.valueOf(nonce), gasPrice, gasLimit, credentials.getAddress(), BigInteger.ZERO, Numeric.toHexString(payload));

            long chainId = config.getPublicChainId().longValue();
            byte[] signed = TransactionEncoder.signMessage(raw, chainId, credentials);

            EthSendTransaction resp = web3j.ethSendRawTransaction(Numeric.toHexString(signed)).send();
            if (resp.hasError()) {
                throw new RuntimeException("Polygon eth_sendRawTransaction error: " + resp.getError().getMessage());
            }
            txHash = resp.getTransactionHash();
        }
        if (txHash == null || txHash.isEmpty()) {
            throw new RuntimeException("Polygon eth_sendRawTransaction returned no hash");
        }
        return txHash;
    }

    String encodeAnchorRoot(String data) {
        JsonNode node;
        try {
            node = MAPPER.readTree(data);
        } catch (Exception e) {
            throw new IllegalArgumentException("Invalid JSON payload for anchorRoot: " + e.getMessage(), e);
        }
        if (node == null || !node.isObject()) {
            throw new IllegalArgumentException("Invalid JSON payload for anchorRoot: expected object");
        }

        String batchId = firstNonBlankText(node, "batchId", "batchIdHash");
        String root = firstNonBlankText(node, "root", "rootHash", "merkleRoot");
        Long count = firstLongOrNull(node, "count", "eventCount");
        Long fromSeq = firstLongOrNull(node, "fromSeq");
        Long toSeq = firstLongOrNull(node, "toSeq");
        if (fromSeq == null && count != null && count > 0) {
            fromSeq = 1L;
        }
        if (toSeq == null && count != null && count > 0) {
            toSeq = count;
        }

        if (batchId == null || root == null || fromSeq == null || toSeq == null || count == null) {
            throw new IllegalArgumentException("Missing required fields in anchorRoot payload");
        }

        String fnName = node.path("update").asBoolean(false) ? "updateRoot" : "anchorRoot";

        try {
            Function function = new Function(
                    fnName,
                    List.of(
                            new Bytes32(Numeric.hexStringToByteArray(normalizeHash(batchId, "batchId"))),
                            new Bytes32(Numeric.hexStringToByteArray(normalizeHash(root, "root"))),
                            new Uint64(BigInteger.valueOf(fromSeq)),
                            new Uint64(BigInteger.valueOf(toSeq)),
                            new Uint32(BigInteger.valueOf(count))
                    ),
                    List.of());
            return FunctionEncoder.encode(function);
        } catch (IllegalArgumentException e) {
            throw e;
        } catch (Exception e) {
            throw new IllegalArgumentException("Failed to encode " + fnName + " function: " + e.getMessage(), e);
        }
    }

    private static String firstNonBlankText(JsonNode node, String... fields) {
        for (String field : fields) {
            String value = textOrNull(node, field);
            if (value != null) {
                return value;
            }
        }
        return null;
    }

    private static Long firstLongOrNull(JsonNode node, String... fields) {
        for (String field : fields) {
            Long value = longOrNull(node, field);
            if (value != null) {
                return value;
            }
        }
        return null;
    }

    private static String textOrNull(JsonNode node, String field) {
        JsonNode value = node.get(field);
        if (value == null || value.isNull() || !value.isTextual()) {
            return null;
        }
        String text = value.asText();
        return text == null || text.isBlank() ? null : text;
    }

    private static Long longOrNull(JsonNode node, String field) {
        JsonNode value = node.get(field);
        if (value == null || value.isNull()) {
            return null;
        }
        try {
            return value.asLong();
        } catch (Exception e) {
            return null;
        }
    }

    private static String normalizeHash(String value, String field) {
        String hex = value.startsWith("0x") || value.startsWith("0X") ? value.substring(2) : value;
        if (hex.length() != 64 || !hex.matches("[0-9a-fA-F]{64}")) {
            throw new IllegalArgumentException("Invalid " + field + " hex value: " + value);
        }
        return "0x" + hex;
    }

    private String sendToContract(String contractAddress, String encodedData, long gasLimit, String type) throws Exception {
        String txHash;
        synchronized (txSendLock) {
            EthGetTransactionCount nonceResp = web3j.ethGetTransactionCount(credentials.getAddress(), DefaultBlockParameterName.PENDING).send();
            if (nonceResp.hasError()) {
                throw new RuntimeException(type + " eth_getTransactionCount error: " + nonceResp.getError().getMessage());
            }
            long nonce = nonceResp.getTransactionCount().longValueExact();
            BigInteger gasPrice = fetchGasPrice();
            RawTransaction raw = RawTransaction.createTransaction(
                    BigInteger.valueOf(nonce), gasPrice, BigInteger.valueOf(gasLimit),
                    contractAddress, BigInteger.ZERO, encodedData);

            long chainId = config.getPublicChainId().longValue();
            byte[] signed = TransactionEncoder.signMessage(raw, chainId, credentials);

            EthSendTransaction resp = web3j.ethSendRawTransaction(Numeric.toHexString(signed)).send();
            if (resp.hasError()) {
                throw new RuntimeException(type + " eth_sendRawTransaction error: " + resp.getError().getMessage());
            }
            txHash = resp.getTransactionHash();
        }
        if (txHash == null || txHash.isEmpty()) {
            throw new RuntimeException(type + " eth_sendRawTransaction returned no hash");
        }
        return txHash;
    }

    @Override
    public long getCurrentBlockNumber() throws IOException {
        ensureConnected();
        try {
            EthBlockNumber resp = web3j.ethBlockNumber().send();
            if (resp.hasError()) {
                throw new RuntimeException("Polygon eth_blockNumber error: " + resp.getError().getMessage());
            }
            return resp.getBlockNumber().longValueExact();
        } catch (IOException e) {
            throw new RuntimeException("Polygon eth_blockNumber I/O failure: " + e.getMessage(), e);
        }
    }

    @Override
    public int getConfirmations(String txHash) throws Exception {
        ensureConnected();
        EthGetTransactionReceipt receiptResp = web3j.ethGetTransactionReceipt(txHash).send();
        if (receiptResp.hasError()) {
            throw new RuntimeException("Polygon eth_getTransactionReceipt error: " + receiptResp.getError().getMessage());
        }
        if (receiptResp.getTransactionReceipt().isEmpty()) {
            return 0;
        }
        TransactionReceipt receipt = receiptResp.getTransactionReceipt().get();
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

    private static BigInteger calculateRawGasLimit(byte[] payload) {
        long len = payload != null ? payload.length : 0L;
        long estimated = 21_000L + len * 16L + 50_000L;
        return BigInteger.valueOf(Math.min(10_000_000L, Math.max(100_000L, estimated)));
    }

    @Override
    public String callContract(String contractAddress, String data) throws Exception {
        ensureConnected();
        org.web3j.protocol.core.methods.response.EthCall resp = web3j.ethCall(org.web3j.protocol.core.methods.request.Transaction.createEthCallTransaction(null, contractAddress, data), DefaultBlockParameterName.LATEST).send();
        if (resp.hasError()) {
            throw new RuntimeException("Polygon eth_call error: " + resp.getError().getMessage());
        }
        String value = resp.getValue();
        if (value == null || value.isEmpty()) {
            throw new RuntimeException("Polygon eth_call returned no value");
        }
        return value;
    }

    @Override
    public String getTransactionInput(String txHash) throws Exception {
        ensureConnected();
        EthTransaction resp = web3j.ethGetTransactionByHash(txHash).send();
        if (resp.hasError()) {
            throw new RuntimeException("Polygon eth_getTransactionByHash error: " + resp.getError().getMessage());
        }
        if (resp.getTransaction().isEmpty()) {
            throw new RuntimeException("Polygon transaction not found: " + txHash);
        }
        return resp.getTransaction().get().getInput();
    }

    private synchronized void ensureConnected() throws IOException {
        if (web3j != null) {
            return;
        }
        Web3j client;
        EthChainId chainIdResp;
        try {
            client = Web3j.build(new HttpService(config.getPublicRpcEndpoint()));
            chainIdResp = client.ethChainId().send();
        } catch (IOException e) {
            throw new RuntimeException("Polygon RPC unreachable: " + e.getMessage(), e);
        }
        if (chainIdResp.hasError()) {
            client.shutdown();
            throw new IOException("Polygon eth_chainId error: " + chainIdResp.getError().getMessage());
        }
        long actual = chainIdResp.getChainId().longValueExact();
        long expected = config.getPublicChainId().longValue();
        if (actual != expected) {
            client.shutdown();
            throw new IOException("Polygon chainId mismatch: endpoint has " + actual + ", config expects " + expected);
        }
        credentials = Credentials.create(config.getPublicAccountKey());
        web3j = client;
    }

    private BigInteger fetchGasPrice() {
        try {
            EthGasPrice gasPriceResp = web3j.ethGasPrice().send();
            if (!gasPriceResp.hasError() && gasPriceResp.getGasPrice() != null) {
                return gasPriceResp.getGasPrice();
            }
        } catch (Exception ignored) {
        }
        return BigInteger.valueOf(config.getGasPrice());
    }

    private static byte[] hexOrUtf8(String data) {
        if (data != null && data.startsWith("0x") && data.length() % 2 == 0) {
            return Numeric.hexStringToByteArray(data);
        }
        return data == null ? new byte[0] : data.getBytes(StandardCharsets.UTF_8);
    }

    public Map<String, Object> getTransactionInfo(String txHash) throws IOException {
        ensureConnected();
        Map<String, Object> result = new HashMap<>();
        result.put("txHash", txHash);
        result.put("explorerUrl", config.publicTxUrl(txHash));
        org.web3j.protocol.core.methods.response.EthTransaction txResp = web3j.ethGetTransactionByHash(txHash).send();
        if (txResp.getTransaction().isPresent()) {
            org.web3j.protocol.core.methods.response.Transaction tx = txResp.getTransaction().get();
            result.put("from", tx.getFrom());
            result.put("to", tx.getTo());
            result.put("rawInputHex", tx.getInput());
            String inputHex = tx.getInput();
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
        if (receiptResp.getTransactionReceipt().isPresent()) {
            TransactionReceipt receipt = receiptResp.getTransactionReceipt().get();
            result.put("status", "0x1".equals(receipt.getStatus()) ? "SUCCESS" : "FAILED");
            result.put("blockNumber", receipt.getBlockNumber() != null ? receipt.getBlockNumber().longValue() : null);
            result.put("gasUsed", receipt.getGasUsed() != null ? receipt.getGasUsed().longValue() : null);

            long latestBlock = web3j.ethBlockNumber().send().getBlockNumber().longValue();
            long minedBlock = receipt.getBlockNumber().longValue();
            result.put("confirmations", Math.max(0L, latestBlock - minedBlock));
        } else {
            result.put("status", "PENDING_OR_NOT_FOUND");
        }
        return result;
    }
}