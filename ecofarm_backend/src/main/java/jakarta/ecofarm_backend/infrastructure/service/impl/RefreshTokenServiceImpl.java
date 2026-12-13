package jakarta.ecofarm_backend.infrastructure.service.impl;

import jakarta.ecofarm_backend.infrastructure.persistence.entity.RefreshToken;
import jakarta.ecofarm_backend.infrastructure.persistence.repository.RefreshTokenRepository;
import jakarta.ecofarm_backend.infrastructure.service.RefreshTokenService;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;

import java.util.List;
import java.util.Optional;

@ApplicationScoped
public class RefreshTokenServiceImpl implements RefreshTokenService {

    @Inject
    private RefreshTokenRepository refreshTokenRepository;

    @Override
    public Optional<RefreshToken> findByTokenHash(String tokenHash) {
        return refreshTokenRepository.findByTokenHash(tokenHash);
    }

    @Override
    public List<RefreshToken> findActiveByFamilyId(String familyId) {
        return refreshTokenRepository.findActiveByFamilyId(familyId);
    }

    @Override
    public List<RefreshToken> findActiveByUserId(Long userId) {
        return refreshTokenRepository.findActiveByUserId(userId);
    }

    @Override
    public RefreshToken save(RefreshToken refreshToken) {
        return refreshTokenRepository.save(refreshToken);
    }

    @Override
    public int revokeFamily(String familyId, long revokedAt) {
        return refreshTokenRepository.revokeFamily(familyId, revokedAt);
    }

    @Override
    public int revokeAllForUser(Long userId, long revokedAt) {
        return refreshTokenRepository.revokeAllForUser(userId, revokedAt);
    }
}
