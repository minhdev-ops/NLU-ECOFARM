package jakarta.ecofarm_backend.common.dto.response;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;

@Builder
@Getter
@NoArgsConstructor
@AllArgsConstructor
public class AuditLogResponse {

    private Long id;

    private Long actorId;

    private String actorName;

    private String actorEmail;

    private String action;

    private String entityType;

    private Long entityId;

    private String changes;

    private String ipAddress;

    private String userAgent;

    private Long timestamp;

    private Long createdAt;
}
