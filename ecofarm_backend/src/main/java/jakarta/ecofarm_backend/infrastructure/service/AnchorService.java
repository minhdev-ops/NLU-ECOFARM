package jakarta.ecofarm_backend.infrastructure.service;

import jakarta.ecofarm_backend.common.enums.AnchorStatus;
import jakarta.ecofarm_backend.infrastructure.persistence.entity.Anchor;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.PositiveOrZero;

import java.util.List;
import java.util.Optional;

public interface AnchorService {

    void persist(Anchor anchor);

    Anchor merge(Anchor anchor);

    Anchor findById(@Positive Long id);

    List<Anchor> findByStatus(AnchorStatus status);

    List<Anchor> findPage(@PositiveOrZero int page, @Positive int size);

    long count();

    List<Anchor> findBySnapshotId(@Positive Long snapshotId);

    Optional<Anchor> findLatestByChainName(String chainName);
}
