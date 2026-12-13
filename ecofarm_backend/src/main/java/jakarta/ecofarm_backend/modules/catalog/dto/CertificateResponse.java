package jakarta.ecofarm_backend.modules.catalog.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;

@Builder
@Getter
@AllArgsConstructor
@NoArgsConstructor
public class CertificateResponse {
    private Long id;
    private Long greenhouseId;
    private String certificateType;
    private String issuer;
    private Long issueDate;
    private Long expiryDate;
    private String certificateUrl;
    private Boolean active;
    private Long version;
    private Long createdAt;
    private Long updatedAt;
}
