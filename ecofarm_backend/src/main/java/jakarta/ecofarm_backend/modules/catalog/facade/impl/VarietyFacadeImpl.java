package jakarta.ecofarm_backend.modules.catalog.facade.impl;

import jakarta.ecofarm_backend.common.dto.request.VarietyCriteria;
import jakarta.ecofarm_backend.common.dto.response.BaseResponse;
import jakarta.ecofarm_backend.common.dto.response.CursorPageResponse;
import jakarta.ecofarm_backend.common.enums.ErrorCode;
import jakarta.ecofarm_backend.common.exception.ConflictException;
import jakarta.ecofarm_backend.common.exception.EntityNotFoundException;
import jakarta.ecofarm_backend.common.exception.UnprocessableEntityException;
import jakarta.ecofarm_backend.infrastructure.persistence.entity.Variety;
import jakarta.ecofarm_backend.infrastructure.service.VarietyService;
import jakarta.ecofarm_backend.modules.catalog.dto.VarietyRequest;
import jakarta.ecofarm_backend.modules.catalog.dto.VarietyResponse;
import jakarta.ecofarm_backend.modules.catalog.facade.VarietyFacade;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import jakarta.transaction.Transactional;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

@ApplicationScoped
public class VarietyFacadeImpl implements VarietyFacade {

    private static final int UNUSED_DAYS_POLLINATION_TO_HARVEST = -1;

    @Inject
    private VarietyService varietyService;

    @Override
    public BaseResponse<CursorPageResponse<VarietyResponse>> findVarieties(VarietyCriteria criteria) {
        List<Variety> varieties = varietyService.findPage(criteria);
        boolean hasMore = varieties.size() > VarietyCriteria.LENGTH;
        List<Variety> page = hasMore ? varieties.subList(0, VarietyCriteria.LENGTH) : varieties;

        List<Long> ids = page.stream().map(Variety::getId).toList();
        Map<Long, Long> batchCounts = varietyService.countBatchesByVarietyIds(ids);

        List<VarietyResponse> content = page.stream()
                .map(v -> toResponse(v, batchCounts.getOrDefault(v.getId(), 0L)))
                .toList();

        Long lastId = page.isEmpty() ? null : page.get(page.size() - 1).getId();
        return BaseResponse.build(new CursorPageResponse<>(content, lastId, hasMore));
    }

    @Override
    public BaseResponse<Long> countVarieties(VarietyCriteria criteria) {
        return BaseResponse.build(varietyService.countActive(criteria));
    }

    @Override
    public BaseResponse<VarietyResponse> findVariety(Long id) {
        Variety variety = varietyService.findById(id);
        if (variety == null) {
            throw new EntityNotFoundException(ErrorCode.VARIETY_NOT_FOUND);
        }
        return BaseResponse.build(toResponse(variety, varietyService.countBatches(id)));
    }

    @Override
    @Transactional
    public BaseResponse<VarietyResponse> createVariety(VarietyRequest request) {
        validateThresholds(request);

        String code = request.getCode().trim().toUpperCase();
        String name = request.getName().trim();
        if (Boolean.TRUE.equals(varietyService.existsByCode(code))
                || Boolean.TRUE.equals(varietyService.existsByName(name))) {
            throw new ConflictException(ErrorCode.CODE_EXISTS);
        }

        Variety variety = Variety.builder()
                .code(code)
                .name(name)
                .description(trimOrNull(request.getDescription()))
                .daysPollinationToHarvest(UNUSED_DAYS_POLLINATION_TO_HARVEST)
                .growthCycleDays(request.getGrowthCycleDays())
                .minBrix(request.getMinBrix())
                .maxBrix(request.getMaxBrix())
                .minWeight(request.getMinWeight())
                .maxWeight(request.getMaxWeight())
                .minIsolationDays(request.getMinIsolationDays())
                .toleranceMinBrix(request.getToleranceMinBrix())
                .toleranceMaxBrix(request.getToleranceMaxBrix())
                .toleranceMinWeight(request.getToleranceMinWeight())
                .toleranceMaxWeight(request.getToleranceMaxWeight())
                .build();
        if (request.getActive() != null) {
            variety.setActive(request.getActive());
        }

        varietyService.save(variety);
        return BaseResponse.build(toResponse(variety, 0L));
    }

    @Override
    @Transactional
    public BaseResponse<VarietyResponse> updateVariety(Long id, VarietyRequest request) {
        validateThresholds(request);

        Variety variety = varietyService.findById(id);
        if (variety == null) {
            throw new EntityNotFoundException(ErrorCode.VARIETY_NOT_FOUND);
        }

        if (request.getVersion() != null && !request.getVersion().equals(variety.getVersion())) {
            throw new ConflictException(ErrorCode.VERSION_CONFLICT);
        }

        String code = request.getCode().trim().toUpperCase();
        Long batchCount = varietyService.countBatches(id);
        if (variety.getCode() != null && !code.equalsIgnoreCase(variety.getCode()) && batchCount > 0) {
            throw new ConflictException(ErrorCode.CATALOG_CODE_LOCKED);
        }
        if (Boolean.TRUE.equals(varietyService.existsByCodeAndIdNot(code, id))) {
            throw new ConflictException(ErrorCode.CODE_EXISTS);
        }

        String name = request.getName().trim();
        if (!name.equalsIgnoreCase(variety.getName()) && Boolean.TRUE.equals(varietyService.existsByNameAndIdNot(name, id))) {
            throw new ConflictException(ErrorCode.CODE_EXISTS);
        }

        applyRequest(variety, request, code);
        Variety updated = varietyService.save(variety);
        return BaseResponse.build(toResponse(updated, batchCount));
    }

    @Override
    @Transactional
    public BaseResponse<Boolean> deleteVariety(Long id) {
        Variety variety = varietyService.findById(id);
        if (variety == null) {
            throw new EntityNotFoundException(ErrorCode.VARIETY_NOT_FOUND);
        }

        if (varietyService.countBatches(id) > 0) {
            throw new ConflictException(ErrorCode.CATALOG_DELETE_LOCKED);
        }

        variety.setActive(false);
        varietyService.save(variety);
        return BaseResponse.build(true);
    }

    private void applyRequest(Variety variety, VarietyRequest request, String normalizedCode) {
        variety.setCode(normalizedCode);
        variety.setName(request.getName().trim());
        variety.setDescription(trimOrNull(request.getDescription()));
        variety.setDaysPollinationToHarvest(UNUSED_DAYS_POLLINATION_TO_HARVEST);
        variety.setGrowthCycleDays(request.getGrowthCycleDays());
        variety.setMinBrix(request.getMinBrix());
        variety.setMaxBrix(request.getMaxBrix());
        variety.setMinWeight(request.getMinWeight());
        variety.setMaxWeight(request.getMaxWeight());
        variety.setMinIsolationDays(request.getMinIsolationDays());
        variety.setToleranceMinBrix(request.getToleranceMinBrix());
        variety.setToleranceMaxBrix(request.getToleranceMaxBrix());
        variety.setToleranceMinWeight(request.getToleranceMinWeight());
        variety.setToleranceMaxWeight(request.getToleranceMaxWeight());
        if (request.getActive() != null) {
            variety.setActive(request.getActive());
        }
    }

    private void validateThresholds(VarietyRequest request) {
        List<String> errors = new ArrayList<>();
        checkMinMax(request.getMinBrix(), request.getMaxBrix(), "Minimum Brix must not exceed Maximum Brix", errors);
        checkMinMax(request.getMinWeight(), request.getMaxWeight(), "Minimum weight must not exceed Maximum weight", errors);
        checkMinMax(request.getToleranceMinBrix(), request.getToleranceMaxBrix(),
                "Tolerance minimum Brix must not exceed Tolerance maximum Brix", errors);
        checkMinMax(request.getToleranceMinWeight(), request.getToleranceMaxWeight(),
                "Tolerance minimum weight must not exceed Tolerance maximum weight", errors);
        if (!errors.isEmpty()) {
            throw new UnprocessableEntityException(ErrorCode.QC_SAMPLE_VALUE_INVALID, errors);
        }
    }

    private void checkMinMax(BigDecimal min, BigDecimal max, String message, List<String> errors) {
        if (min != null && max != null && min.compareTo(max) > 0) {
            errors.add(message);
        }
    }

    private String trimOrNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }

    private VarietyResponse toResponse(Variety variety, Long batchCount) {
        return VarietyResponse.builder()
                .id(variety.getId())
                .code(variety.getCode())
                .name(variety.getName())
                .description(variety.getDescription())
                .growthCycleDays(variety.getGrowthCycleDays())
                .minBrix(variety.getMinBrix())
                .maxBrix(variety.getMaxBrix())
                .minWeight(variety.getMinWeight())
                .maxWeight(variety.getMaxWeight())
                .minIsolationDays(variety.getMinIsolationDays())
                .toleranceMinBrix(variety.getToleranceMinBrix())
                .toleranceMaxBrix(variety.getToleranceMaxBrix())
                .toleranceMinWeight(variety.getToleranceMinWeight())
                .toleranceMaxWeight(variety.getToleranceMaxWeight())
                .batchCount(batchCount)
                .active(variety.isActive())
                .version(variety.getVersion())
                .createdAt(variety.getCreatedAt())
                .updatedAt(variety.getUpdatedAt())
                .build();
    }
}
