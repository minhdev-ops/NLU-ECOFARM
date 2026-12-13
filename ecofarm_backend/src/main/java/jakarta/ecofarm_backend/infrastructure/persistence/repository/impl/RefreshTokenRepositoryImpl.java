package jakarta.ecofarm_backend.infrastructure.persistence.repository.impl;

import jakarta.ecofarm_backend.infrastructure.persistence.entity.RefreshToken;
import jakarta.ecofarm_backend.infrastructure.persistence.repository.RefreshTokenRepository;
import jakarta.ejb.Stateless;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;

import java.util.List;
import java.util.Optional;

@Stateless
public class RefreshTokenRepositoryImpl implements RefreshTokenRepository {

    @PersistenceContext
    private EntityManager em;

    @Override
    public Optional<RefreshToken> findByTokenHash(String tokenHash) {
        return em.createQuery(
                        "SELECT rt FROM RefreshToken rt LEFT JOIN FETCH rt.user WHERE rt.tokenHash = :tokenHash",
                        RefreshToken.class)
                .setParameter("tokenHash", tokenHash)
                .getResultStream()
                .findFirst();
    }

    @Override
    public List<RefreshToken> findActiveByFamilyId(String familyId) {
        return em.createQuery(
                        "SELECT rt FROM RefreshToken rt WHERE rt.familyId = :familyId AND rt.revoked = false AND rt.isActive = true",
                        RefreshToken.class)
                .setParameter("familyId", familyId)
                .getResultList();
    }

    @Override
    public List<RefreshToken> findActiveByUserId(Long userId) {
        return em.createQuery(
                        "SELECT rt FROM RefreshToken rt WHERE rt.user.id = :userId AND rt.revoked = false AND rt.isActive = true",
                        RefreshToken.class)
                .setParameter("userId", userId)
                .getResultList();
    }

    @Override
    public RefreshToken save(RefreshToken refreshToken) {
        if (refreshToken.getId() == null) {
            em.persist(refreshToken);
            return refreshToken;
        }
        return em.merge(refreshToken);
    }

    @Override
    public int revokeFamily(String familyId, long revokedAt) {
        return em.createQuery(
                        "UPDATE RefreshToken rt SET rt.revoked = true, rt.revokedAt = :revokedAt WHERE rt.familyId = :familyId AND rt.revoked = false")
                .setParameter("revokedAt", revokedAt)
                .setParameter("familyId", familyId)
                .executeUpdate();
    }

    @Override
    public int revokeAllForUser(Long userId, long revokedAt) {
        return em.createQuery(
                        "UPDATE RefreshToken rt SET rt.revoked = true, rt.revokedAt = :revokedAt WHERE rt.user.id = :userId AND rt.revoked = false")
                .setParameter("revokedAt", revokedAt)
                .setParameter("userId", userId)
                .executeUpdate();
    }
}
