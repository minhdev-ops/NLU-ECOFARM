package jakarta.ecofarm_backend.modules.packaging.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;

@Getter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ExportedBatchResponse {
    private Long batchId;
    private String batchCode;
    private String status;
    private String greenhouseName;
    private String varietyName;
    private Long actualHarvestDate;
    private Long activatedAt;

    private Long packageId;
    private String packageCode;
    private BigDecimal weightKg;
    private Integer unitCount;

    private int qrTotal;
    private int qrPrinted;
    private int qrGenerated;
    private int qrSuperseded;
    private int reprintTotal;

    private String anchorStatus;
    private String privateTxHash;
    private String publicTxHash;
}
