package jakarta.ecofarm_backend.infrastructure.persistence.repository;

import jakarta.ecofarm_backend.common.enums.AnchorStatus;
import jakarta.ecofarm_backend.infrastructure.persistence.entity.Anchor;

import java.util.List;
import java.util.Optional;

public interface AnchorRepository {
    void persist(Anchor anchor);

    Anchor merge(Anchor anchor);

    Anchor findById(Long id);

    List<Anchor> findByStatus(AnchorStatus status);

    List<Anchor> findPage(int page, int size);

    long count();

    List<Anchor> findBySnapshotId(Long snapshotId);

    Optional<Anchor> findLatestByChainName(String chainName);
}
