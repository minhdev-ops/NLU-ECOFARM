package jakarta.ecofarm_backend.infrastructure.persistence.repository;

import jakarta.ecofarm_backend.infrastructure.persistence.entity.RefreshToken;

import java.util.List;
import java.util.Optional;

public interface RefreshTokenRepository {

    Optional<RefreshToken> findByTokenHash(String tokenHash);

    List<RefreshToken> findActiveByFamilyId(String familyId);

    List<RefreshToken> findActiveByUserId(Long userId);

    RefreshToken save(RefreshToken refreshToken);

    int revokeFamily(String familyId, long revokedAt);

    int revokeAllForUser(Long userId, long revokedAt);
}
