package jakarta.ecofarm_backend.modules.blockchain.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;

@Getter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class OutboxEventResponse {
    private Long id;
    private Long version;
    private Boolean active;
    private Long createdAt;
    private Long updatedAt;
    private String batchIdHash;
    private Integer seq;
    private String targetChain;
    private String payload;
    private String status;
    private Long processedAt;
    private Integer retryCount;
}
