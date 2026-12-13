package jakarta.ecofarm_backend.modules.catalog.facade.impl;

import jakarta.ecofarm_backend.common.dto.request.GreenhouseCriteria;
import jakarta.ecofarm_backend.common.dto.response.BaseResponse;
import jakarta.ecofarm_backend.common.dto.response.CursorPageResponse;
import jakarta.ecofarm_backend.common.enums.ErrorCode;
import jakarta.ecofarm_backend.common.enums.GreenhouseStatus;
import jakarta.ecofarm_backend.common.exception.ConflictException;
import jakarta.ecofarm_backend.common.exception.EntityNotFoundException;
import jakarta.ecofarm_backend.infrastructure.persistence.entity.Greenhouse;
import jakarta.ecofarm_backend.infrastructure.service.GreenhouseService;
import jakarta.ecofarm_backend.modules.catalog.dto.GreenhouseRequest;
import jakarta.ecofarm_backend.modules.catalog.dto.GreenhouseResponse;
import jakarta.ecofarm_backend.modules.catalog.facade.GreenhouseFacade;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import jakarta.transaction.Transactional;

import java.util.List;
import java.util.Map;

@ApplicationScoped
public class GreenhouseFacadeImpl implements GreenhouseFacade {

    @Inject
    private GreenhouseService greenhouseService;

    @Override
    public BaseResponse<CursorPageResponse<GreenhouseResponse>> findGreenhouses(GreenhouseCriteria criteria) {
        List<Greenhouse> greenhouses = greenhouseService.findPage(criteria);
        boolean hasMore = greenhouses.size() > GreenhouseCriteria.LENGTH;
        List<Greenhouse> page = hasMore ? greenhouses.subList(0, GreenhouseCriteria.LENGTH) : greenhouses;

        List<Long> ids = page.stream().map(Greenhouse::getId).toList();
        Map<Long, Long> batchCounts = greenhouseService.countBatchesByGreenhouseIds(ids);

        List<GreenhouseResponse> content = page.stream()
                .map(g -> toResponse(g, batchCounts.getOrDefault(g.getId(), 0L)))
                .toList();

        Long lastId = page.isEmpty() ? null : page.get(page.size() - 1).getId();
        return BaseResponse.build(new CursorPageResponse<>(content, lastId, hasMore));
    }

    @Override
    public BaseResponse<Long> countGreenhouses(GreenhouseCriteria criteria) {
        return BaseResponse.build(greenhouseService.countActive(criteria));
    }

    @Override
    public BaseResponse<GreenhouseResponse> findGreenhouse(Long id) {
        Greenhouse greenhouse = greenhouseService.findById(id);
        if (greenhouse == null) {
            throw new EntityNotFoundException(ErrorCode.GREENHOUSE_NOT_FOUND);
        }
        return BaseResponse.build(toResponse(greenhouse, greenhouseService.countBatches(id)));
    }

    @Override
    @Transactional
    public BaseResponse<GreenhouseResponse> createGreenhouse(GreenhouseRequest request) {
        String code = request.getCode().trim().toUpperCase();
        String name = request.getName().trim();
        if (Boolean.TRUE.equals(greenhouseService.existsByCode(code))
                || Boolean.TRUE.equals(greenhouseService.existsByName(name))) {
            throw new ConflictException(ErrorCode.CODE_EXISTS);
        }

        Greenhouse greenhouse = new Greenhouse();
        applyRequest(greenhouse, request, code);
        greenhouseService.save(greenhouse);

        return BaseResponse.build(toResponse(greenhouse, 0L));
    }

    @Override
    @Transactional
    public BaseResponse<GreenhouseResponse> updateGreenhouse(Long id, GreenhouseRequest request) {
        Greenhouse greenhouse = greenhouseService.findById(id);
        if (greenhouse == null) {
            throw new EntityNotFoundException(ErrorCode.GREENHOUSE_NOT_FOUND);
        }

        if (request.getVersion() != null && !request.getVersion().equals(greenhouse.getVersion())) {
            throw new ConflictException(ErrorCode.VERSION_CONFLICT);
        }

        String code = request.getCode().trim().toUpperCase();
        Long batchCount = greenhouseService.countBatches(id);
        if (greenhouse.getCode() != null && !code.equalsIgnoreCase(greenhouse.getCode()) && batchCount > 0) {
            throw new ConflictException(ErrorCode.CATALOG_CODE_LOCKED);
        }
        if (Boolean.TRUE.equals(greenhouseService.existsByCodeAndIdNot(code, id))) {
            throw new ConflictException(ErrorCode.CODE_EXISTS);
        }

        String name = request.getName().trim();
        if (!name.equalsIgnoreCase(greenhouse.getName()) && Boolean.TRUE.equals(greenhouseService.existsByNameAndIdNot(name, id))) {
            throw new ConflictException(ErrorCode.CODE_EXISTS);
        }

        applyRequest(greenhouse, request, code);
        Greenhouse updated = greenhouseService.save(greenhouse);
        return BaseResponse.build(toResponse(updated, batchCount));
    }

    @Override
    @Transactional
    public BaseResponse<Boolean> deleteGreenhouse(Long id) {
        Greenhouse greenhouse = greenhouseService.findById(id);
        if (greenhouse == null) {
            throw new EntityNotFoundException(ErrorCode.GREENHOUSE_NOT_FOUND);
        }

        if (greenhouseService.countBatches(id) > 0
                || greenhouseService.countCertificates(id) > 0) {
            throw new ConflictException(ErrorCode.CATALOG_DELETE_LOCKED);
        }

        greenhouse.setActive(false);
        greenhouseService.save(greenhouse);
        return BaseResponse.build(true);
    }

    private void applyRequest(Greenhouse greenhouse, GreenhouseRequest request, String normalizedCode) {
        greenhouse.setCode(normalizedCode);
        greenhouse.setName(request.getName().trim());
        greenhouse.setLocation(request.getLocation() == null || request.getLocation().isBlank()
                ? null : request.getLocation().trim());
        greenhouse.setGpsLat(request.getGpsLat());
        greenhouse.setGpsLng(request.getGpsLng());
        greenhouse.setAreaSqm(request.getAreaSqm());
        GreenhouseStatus parsedStatus = request.getStatus() == null
                ? GreenhouseStatus.ACTIVE
                : GreenhouseStatus.fromString(request.getStatus());
        greenhouse.applyStatus(parsedStatus != null ? parsedStatus : GreenhouseStatus.ACTIVE);
        if (request.getActive() != null) {
            greenhouse.setActive(request.getActive());
        }
    }

    private GreenhouseResponse toResponse(Greenhouse greenhouse, Long batchCount) {
        return GreenhouseResponse.builder()
                .id(greenhouse.getId())
                .code(greenhouse.getCode())
                .name(greenhouse.getName())
                .location(greenhouse.getLocation())
                .gpsLat(greenhouse.getGpsLat())
                .gpsLng(greenhouse.getGpsLng())
                .areaSqm(greenhouse.getAreaSqm())
                .status(greenhouse.getStatus())
                .batchCount(batchCount)
                .active(greenhouse.isActive())
                .version(greenhouse.getVersion())
                .createdAt(greenhouse.getCreatedAt())
                .updatedAt(greenhouse.getUpdatedAt())
                .build();
    }
}
