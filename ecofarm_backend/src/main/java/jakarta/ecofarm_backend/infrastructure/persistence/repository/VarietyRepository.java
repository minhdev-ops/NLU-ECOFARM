package jakarta.ecofarm_backend.infrastructure.persistence.repository;

import jakarta.ecofarm_backend.common.dto.request.VarietyCriteria;
import jakarta.ecofarm_backend.infrastructure.persistence.entity.Variety;

import java.util.List;
import java.util.Map;

public interface VarietyRepository {

    List<Variety> findPage(VarietyCriteria criteria);

    Long countActive(VarietyCriteria criteria);

    Map<Long, Long> countBatchesByVarietyIds(List<Long> varietyIds);

    Variety findById(Long id);

    boolean existsByCode(String code);

    boolean existsByCodeAndIdNot(String code, Long id);

    boolean existsByName(String name);

    boolean existsByNameAndIdNot(String name, Long id);

    Long countBatches(Long varietyId);

    void delete(Variety variety);

    Variety save(Variety variety);
}
