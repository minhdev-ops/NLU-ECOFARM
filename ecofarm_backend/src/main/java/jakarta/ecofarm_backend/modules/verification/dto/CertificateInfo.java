package jakarta.ecofarm_backend.modules.verification.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class CertificateInfo {
    private String certificateType;
    private String issuer;
    private Long issueDate;
    private Long expiryDate;
    private String certificateUrl;
}
