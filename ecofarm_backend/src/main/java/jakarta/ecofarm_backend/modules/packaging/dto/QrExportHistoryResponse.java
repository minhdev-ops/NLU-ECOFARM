package jakarta.ecofarm_backend.modules.packaging.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;

@Getter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class QrExportHistoryResponse {
    private Long id;
    private String action;
    private Long actorId;
    private String actorName;
    private Long packageId;
    private String changes;
    private String ipAddress;
    private Long timestamp;
}
