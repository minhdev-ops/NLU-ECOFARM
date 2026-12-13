package jakarta.ecofarm_backend.config;

import jakarta.enterprise.context.ApplicationScoped;

@ApplicationScoped
public class BlockchainConfig {

    private String privateRpcEndpoint = EnvConfig.getKey("PRIVATE_RPC_ENDPOINT", "http://localhost:8545");

    private String privateNetworkId = EnvConfig.getKey("PRIVATE_NETWORK_ID", "1337");

    private String privateAccountKey = EnvConfig.getKey("PRIVATE_ACCOUNT_KEY");

    private String privateContractAddress = EnvConfig.getKey("PRIVATE_CONTRACT_ADDRESS");

    private Long privateGasPrice = parseLongOrDefault("PRIVATE_GAS_PRICE", 1000000000L);

    private Integer privateRequiredConfirmations = EnvConfig.getInt("PRIVATE_REQUIRED_CONFIRMATIONS", 1);

    private String publicRpcEndpoint = EnvConfig.getKey("PUBLIC_RPC_ENDPOINT", "https://polygon-amoy-bor-rpc.publicnode.com");

    private Integer publicChainId = EnvConfig.getInt("PUBLIC_CHAIN_ID", 80002);

    private Long gasPrice = parseLongOrDefault("PUBLIC_GAS_PRICE", 30000000000L);

    private Integer requiredConfirmations = EnvConfig.getInt("PUBLIC_REQUIRED_CONFIRMATIONS", 12);

    private String publicAccountKey = EnvConfig.getKey("PUBLIC_ACCOUNT_KEY");

    private String publicContractAddress = EnvConfig.getKey("PUBLIC_CONTRACT_ADDRESS");

    private String privateExplorerUrl = EnvConfig.getKey("PRIVATE_EXPLORER_URL", "http://localhost:8545/tx/");
    private String publicExplorerUrl = EnvConfig.getKey("PUBLIC_EXPLORER_URL", "https://amoy.polygonscan.com/tx/");

    public String getPrivateRpcEndpoint() { return privateRpcEndpoint; }
    public void setPrivateRpcEndpoint(String privateRpcEndpoint) { this.privateRpcEndpoint = privateRpcEndpoint; }
    public String getPrivateNetworkId() { return privateNetworkId; }
    public void setPrivateNetworkId(String privateNetworkId) { this.privateNetworkId = privateNetworkId; }
    public String getPublicRpcEndpoint() { return publicRpcEndpoint; }
    public void setPublicRpcEndpoint(String publicRpcEndpoint) { this.publicRpcEndpoint = publicRpcEndpoint; }
    public String getPrivateAccountKey() { return privateAccountKey; }
    public void setPrivateAccountKey(String privateAccountKey) { this.privateAccountKey = privateAccountKey; }
    public String getPrivateContractAddress() { return privateContractAddress; }
    public void setPrivateContractAddress(String privateContractAddress) { this.privateContractAddress = privateContractAddress; }
    public String getPublicContractAddress() { return publicContractAddress; }
    public void setPublicContractAddress(String publicContractAddress) { this.publicContractAddress = publicContractAddress; }
    public Integer getPublicChainId() { return publicChainId; }
    public void setPublicChainId(Integer publicChainId) { this.publicChainId = publicChainId; }
    public Long getPrivateGasPrice() { return privateGasPrice; }
    public void setPrivateGasPrice(Long privateGasPrice) { this.privateGasPrice = privateGasPrice; }
    public Integer getPrivateRequiredConfirmations() { return privateRequiredConfirmations; }
    public void setPrivateRequiredConfirmations(Integer privateRequiredConfirmations) { this.privateRequiredConfirmations = privateRequiredConfirmations; }
    public Long getGasPrice() { return gasPrice; }
    public void setGasPrice(Long gasPrice) { this.gasPrice = gasPrice; }
    public Integer getRequiredConfirmations() { return requiredConfirmations; }
    public void setRequiredConfirmations(Integer requiredConfirmations) { this.requiredConfirmations = requiredConfirmations; }

    private static Long parseLongOrDefault(String key, long def) {
        String raw = EnvConfig.getKey(key);
        if (raw == null || raw.isBlank()) {
            return def;
        }
        try {
            return Long.parseLong(raw.trim());
        } catch (NumberFormatException e) {
            return def;
        }
    }
    public String getPublicAccountKey(){return publicAccountKey; }
    public void setPublicAccountKey(String publicAccountKey){this.publicAccountKey=publicAccountKey;}
    public String getPrivateExplorerUrl() { return privateExplorerUrl; }
    public void setPrivateExplorerUrl(String privateExplorerUrl) { this.privateExplorerUrl = privateExplorerUrl; }
    public String getPublicExplorerUrl() { return publicExplorerUrl; }
    public void setPublicExplorerUrl(String publicExplorerUrl) { this.publicExplorerUrl = publicExplorerUrl; }

    public String publicTxUrl(String txHash) { return explorerTxUrl(publicExplorerUrl, txHash); }

    public String privateTxUrl(String txHash) { return explorerTxUrl(privateExplorerUrl, txHash); }

    private static String explorerTxUrl(String base, String txHash) {
        if (txHash == null) return null;
        if (base == null || base.isBlank()) return txHash;
        return base.endsWith("/") ? base + txHash : base + "/" + txHash;
    }
}
