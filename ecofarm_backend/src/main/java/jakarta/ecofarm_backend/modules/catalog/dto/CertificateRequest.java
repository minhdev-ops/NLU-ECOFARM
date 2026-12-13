package jakarta.ecofarm_backend.modules.catalog.dto;

import jakarta.validation.constraints.*;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.ToString;

@AllArgsConstructor
@NoArgsConstructor
@Getter
@ToString
public class CertificateRequest {
    @NotNull(message = "Nhà màng không được trống")
    @Positive
    private Long greenhouseId;

    @NotBlank(message = "Certificate type must not be blank")
    @Size(max = 100, message = "Certificate type must be at most 100 characters")
    private String certificateType;

    @Size(max = 255, message = "Issuer must be at most 255 characters")
    private String issuer;

    @Positive
    private Long issueDate;

    @Positive
    private Long expiryDate;

    @Size(max = 1000, message = "Certificate URL must be at most 1000 characters")
    private String certificateUrl;

    private Boolean active;

    @PositiveOrZero
    private Long version;
}
