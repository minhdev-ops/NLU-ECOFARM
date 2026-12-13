package jakarta.ecofarm_backend.common.util;

import jakarta.ecofarm_backend.config.BlockchainConfig;

public final class BlockchainChainUtil {

    public static final String PRIVATE_CHAIN = "BESU_PRIVATE";
    public static final String PUBLIC_CHAIN = "POLYGON_AMOY";

    private BlockchainChainUtil() {
    }

    public static String privateChainName(BlockchainConfig config) {
        return PRIVATE_CHAIN;
    }

    public static String publicChainName(BlockchainConfig config) {
        return PUBLIC_CHAIN;
    }

    public static boolean isPublicChainName(String chainName, BlockchainConfig config) {
        if (chainName == null || chainName.isBlank()) {
            return false;
        }
        String normalized = chainName.trim();
        if (PUBLIC_CHAIN.equalsIgnoreCase(normalized)
                || "PUBLIC".equalsIgnoreCase(normalized)
                || normalized.toLowerCase().contains("polygon")
                || normalized.toLowerCase().contains("amoy")) {
            return true;
        }
        return config != null
                && config.getPublicChainId() != null
                && String.valueOf(config.getPublicChainId()).equals(normalized);
    }

    public static boolean isPrivateChainName(String chainName, BlockchainConfig config) {
        return !isPublicChainName(chainName, config);
    }

    public static boolean isPublicChain(Integer chainId, BlockchainConfig config) {
        return chainId != null && config != null && chainId.equals(config.getPublicChainId());
    }

    public static Integer privateChainId(BlockchainConfig config) {
        if (config == null || config.getPrivateNetworkId() == null) {
            return null;
        }
        try {
            return Integer.valueOf(config.getPrivateNetworkId().trim());
        } catch (NumberFormatException e) {
            return null;
        }
    }

    public static boolean isPrivateChain(Integer chainId, BlockchainConfig config) {
        if (chainId == null) {
            return true;
        }
        if (config == null || config.getPrivateNetworkId() == null) {
            return false;
        }
        try {
            return Long.parseLong(config.getPrivateNetworkId().trim()) == chainId.longValue();
        } catch (NumberFormatException e) {
            return false;
        }
    }
}
