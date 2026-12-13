package jakarta.ecofarm_backend.infrastructure.service.impl;

import jakarta.ecofarm_backend.common.enums.AnchorStatus;
import jakarta.ecofarm_backend.infrastructure.persistence.entity.Anchor;
import jakarta.ecofarm_backend.infrastructure.persistence.repository.AnchorRepository;
import jakarta.ecofarm_backend.infrastructure.service.AnchorService;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;

import java.util.List;
import java.util.Optional;

@ApplicationScoped
public class AnchorServiceImpl implements AnchorService {

    @Inject
    private AnchorRepository anchorRepository;

    @Override
    public void persist(Anchor anchor) {
        this.anchorRepository.persist(anchor);
    }

    @Override
    public Anchor merge(Anchor anchor) {
        return this.anchorRepository.merge(anchor);
    }

    @Override
    public Anchor findById(Long id) {
        return this.anchorRepository.findById(id);
    }

    @Override
    public List<Anchor> findByStatus(AnchorStatus status) {
        return this.anchorRepository.findByStatus(status);
    }

    @Override
    public List<Anchor> findPage(int page, int size) {
        return this.anchorRepository.findPage(page, size);
    }

    @Override
    public long count() {
        return this.anchorRepository.count();
    }

    @Override
    public List<Anchor> findBySnapshotId(Long snapshotId) {
        return this.anchorRepository.findBySnapshotId(snapshotId);
    }

    @Override
    public Optional<Anchor> findLatestByChainName(String chainName) {
        return this.anchorRepository.findLatestByChainName(chainName);
    }
}
