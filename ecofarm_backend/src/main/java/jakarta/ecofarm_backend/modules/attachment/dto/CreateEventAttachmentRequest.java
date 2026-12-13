package jakarta.ecofarm_backend.modules.attachment.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import jakarta.ws.rs.FormParam;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.ToString;
import org.jboss.resteasy.plugins.providers.multipart.InputPart;

@Getter
@ToString
@AllArgsConstructor
@NoArgsConstructor
public class CreateEventAttachmentRequest {

    @FormParam("eventId")
    @NotNull(message = "eventId is required")
    @Positive(message = "eventId must be positive")
    private Long eventId;

    @FormParam("description")
    @Size(max = 500, message = "description must be at most 500 characters")
    private String description;

    @FormParam("file")
    private InputPart file;
}
