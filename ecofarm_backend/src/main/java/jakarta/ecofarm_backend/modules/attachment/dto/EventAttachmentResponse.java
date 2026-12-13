package jakarta.ecofarm_backend.modules.attachment.dto;

import lombok.Builder;
import lombok.Getter;

@Getter
@Builder
public class EventAttachmentResponse {
    private Long id;
    private Long eventId;
    private String fileUrl;
    private String fileType;
    private Long fileSize;
    private String description;
    private Long createdAt;
}
