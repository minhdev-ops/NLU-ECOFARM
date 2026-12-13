package jakarta.ecofarm_backend.modules.verification.facade;

import jakarta.ecofarm_backend.modules.verification.dto.OnChainLedgerData;
import jakarta.ecofarm_backend.modules.verification.dto.ProofBundleResponse;
import jakarta.ecofarm_backend.modules.verification.dto.PublicTrace;
import jakarta.ecofarm_backend.modules.verification.dto.TraceLedgerResponse;
import jakarta.ecofarm_backend.modules.verification.dto.VerifyResult;

public interface TraceFacade {

    PublicTrace getTrace(String code);

    PublicTrace getTrace(String code, String clientIp, String userAgent);

    VerifyResult verifyTrace(String code);

    ProofBundleResponse getProofBundle(String code);

    TraceLedgerResponse getLedger(String code);

    OnChainLedgerData getTransactionOnChain(String txHash, String chain);
}
