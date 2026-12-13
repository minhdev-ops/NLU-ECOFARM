package jakarta.ecofarm_backend.modules.batch.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Getter
@Setter
@Builder
@AllArgsConstructor
@NoArgsConstructor
public class HarvestResponse {
    private Long batchId;
    private String batchCode;
    private String status;
    private Long actualHarvestDate;
    private Integer estimatedQuantity;
    private String area;
    private String eventHash;
    private String besuTxHash;
    private Long besuBlockNumber;
    private String explorerUrl;
    private String message;
}
