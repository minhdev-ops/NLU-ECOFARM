package jakarta.ecofarm_backend.infrastructure.service;

import jakarta.ecofarm_backend.infrastructure.security.UserSecurityDetailsPrincipal;

import java.util.List;
import java.util.Optional;

public interface JwtService {
    String generateAccessToken(String email);

    String generateAccessToken(Long id, String email, List<String> roles);

    String generateRefreshToken(String email);

    Boolean validateToken(String token);

    String getEmailFromJwtToken(String token);

    Long getUserIdFromJwtToken(String token);

    List<String> getRolesFromJwtToken(String token);

    Optional<UserSecurityDetailsPrincipal> parseAccessToken(String token);

    String generateAccountActivationToken(String email);

    Boolean hasTokenType(String token, String type);

    String generateForgotPasswordToken(String email);
}
