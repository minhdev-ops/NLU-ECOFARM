package jakarta.ecofarm_backend.infrastructure.service;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.util.List;

@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ProofVerificationRequest {

    private String leaf;
    private List<String> proof;
    private String expectedRoot;
    private String contractAddress;
    private Integer chainId;
    private String batchCode;
    private String batchIdHash;
}