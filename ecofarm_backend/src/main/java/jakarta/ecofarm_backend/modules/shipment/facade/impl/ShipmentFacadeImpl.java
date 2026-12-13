package jakarta.ecofarm_backend.modules.shipment.facade.impl;

import jakarta.ecofarm_backend.common.dto.ActorContext;
import jakarta.ecofarm_backend.common.dto.response.BaseResponse;
import jakarta.ecofarm_backend.common.dto.response.CursorPageResponse;
import jakarta.ecofarm_backend.common.enums.BatchStatus;
import jakarta.ecofarm_backend.common.enums.ErrorCode;
import jakarta.ecofarm_backend.common.enums.ShipmentEvent;
import jakarta.ecofarm_backend.common.enums.ShipmentStatus;
import jakarta.ecofarm_backend.common.exception.ConflictException;
import jakarta.ecofarm_backend.common.exception.EntityNotFoundException;
import jakarta.ecofarm_backend.infrastructure.persistence.entity.AuditLog;
import jakarta.ecofarm_backend.infrastructure.persistence.entity.Batch;
import jakarta.ecofarm_backend.infrastructure.persistence.entity.Shipment;
import jakarta.ecofarm_backend.infrastructure.persistence.entity.User;
import jakarta.ecofarm_backend.infrastructure.service.AuditLogService;
import jakarta.ecofarm_backend.infrastructure.service.BatchService;
import jakarta.ecofarm_backend.infrastructure.service.ShipmentService;
import jakarta.ecofarm_backend.infrastructure.service.UserService;
import jakarta.ecofarm_backend.modules.shipment.dto.CreateShipmentRequest;
import jakarta.ecofarm_backend.modules.shipment.dto.ShipmentCriteria;
import jakarta.ecofarm_backend.modules.shipment.dto.ShipmentResponse;
import jakarta.ecofarm_backend.modules.shipment.dto.UpdateShipmentRequest;
import jakarta.ecofarm_backend.modules.shipment.facade.ShipmentFacade;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import jakarta.transaction.Transactional;

import java.util.List;

@ApplicationScoped
public class ShipmentFacadeImpl implements ShipmentFacade {

    @Inject
    private ShipmentService shipmentService;

    @Inject
    private BatchService batchService;

    @Inject
    private AuditLogService auditLogService;

    @Inject
    private UserService userService;

    @Override
    public BaseResponse<CursorPageResponse<ShipmentResponse>> findShipments(ShipmentCriteria criteria) {
        List<Shipment> rows = shipmentService.findPage(
                criteria.getBatchFilter().orElse(null),
                criteria.getStatus(),
                criteria.getLastIndexFilter().orElse(null),
                ShipmentCriteria.LENGTH);

        boolean hasMore = rows.size() > ShipmentCriteria.LENGTH;
        List<Shipment> page = hasMore ? rows.subList(0, ShipmentCriteria.LENGTH) : rows;
        List<ShipmentResponse> content = page.stream().map(this::toResponse).toList();
        Long lastIndex = page.isEmpty() ? null : page.get(page.size() - 1).getId();
        return BaseResponse.build(new CursorPageResponse<>(content, lastIndex, hasMore));
    }

    @Override
    public BaseResponse<ShipmentResponse> findShipment(Long id) {
        return BaseResponse.build(toResponse(requireShipment(id)));
    }

    @Override
    public BaseResponse<List<ShipmentResponse>> findShipmentsByBatch(Long batchId) {
        List<ShipmentResponse> content = shipmentService.findByBatchId(batchId).stream()
                .map(this::toResponse)
                .toList();
        return BaseResponse.build(content);
    }

    @Override
    @Transactional
    public BaseResponse<ShipmentResponse> createShipment(CreateShipmentRequest request, ActorContext actor) {
        Batch batch = batchService.findById(request.getBatchId());
        if (batch == null) {
            throw new EntityNotFoundException(ErrorCode.BATCH_NOT_FOUND);
        }
        BatchStatus batchStatus = statusOf(batch);
        if (batchStatus != BatchStatus.ACTIVE && batchStatus != BatchStatus.SHIPPED) {
            throw new ConflictException(ErrorCode.BATCH_NOT_SHIPPABLE,
                    List.of("Lô đang ở trạng thái " + batchStatus + "; chỉ xuất kho khi lô đã ACTIVE"));
        }

        Shipment shipment = new Shipment();
        shipment.setBatch(batch);
        shipment.setDestination(request.getDestination().trim());
        shipment.setCarrier(trimToNull(request.getCarrier()));
        shipment.setTrackingNumber(trimToNull(request.getTrackingNumber()));
        shipment.setNotes(request.getNotes());
        shipment.applyStatus(ShipmentStatus.PENDING);
        shipment.setActive(true);

        Shipment saved = shipmentService.save(shipment);
        audit(actor, "SHIPMENT_CREATED", saved.getId(),
                "{\"batchId\":" + batch.getId() + ",\"destination\":\"" + escape(saved.getDestination()) + "\"}");
        return BaseResponse.build(toResponse(saved));
    }

    @Override
    @Transactional
    public BaseResponse<ShipmentResponse> updateShipment(Long id, UpdateShipmentRequest request, ActorContext actor) {
        Shipment shipment = requireShipment(id);
        ShipmentStatus current = shipment.getStatus();
        if (current != ShipmentStatus.PENDING && current != null) {
            throw new ConflictException(ErrorCode.SHIPMENT_STATUS_INVALID,
                    List.of("Chỉ sửa được phiếu đang PENDING (hiện tại: " + current + ")"));
        }
        if (request.getVersion() != null && shipment.getVersion() != null
                && !request.getVersion().equals(shipment.getVersion())) {
            throw new ConflictException(ErrorCode.VERSION_CONFLICT);
        }

        shipment.setDestination(request.getDestination().trim());
        shipment.setCarrier(trimToNull(request.getCarrier()));
        shipment.setTrackingNumber(trimToNull(request.getTrackingNumber()));
        shipment.setNotes(request.getNotes());

        Shipment saved = shipmentService.save(shipment);
        audit(actor, "SHIPMENT_UPDATED", saved.getId(), null);
        return BaseResponse.build(toResponse(saved));
    }

    @Override
    @Transactional
    public BaseResponse<ShipmentResponse> dispatchShipment(Long id, ActorContext actor) {
        Shipment shipment = requireShipment(id);
        ShipmentStatus current = shipment.getStatus();
        if (current == null || !current.canFire(ShipmentEvent.DISPATCH)) {
            throw new ConflictException(ErrorCode.SHIPMENT_STATUS_INVALID,
                    List.of("Không thể xuất kho từ trạng thái " + current));
        }

        shipment.fire(ShipmentEvent.DISPATCH);
        shipment.setShippedAt(System.currentTimeMillis());
        Shipment saved = shipmentService.save(shipment);

        Batch batch = shipment.getBatch();
        if (batch != null && statusOf(batch) == BatchStatus.ACTIVE) {
            batch.applyStatus(BatchStatus.SHIPPED);
            batchService.save(batch);
        }

        audit(actor, "SHIPMENT_DISPATCHED", saved.getId(),
                "{\"batchId\":" + (batch != null ? batch.getId() : null) + "}");
        return BaseResponse.build(toResponse(saved));
    }

    @Override
    @Transactional
    public BaseResponse<ShipmentResponse> receiveShipment(Long id, ActorContext actor) {
        Shipment shipment = requireShipment(id);
        ShipmentStatus current = shipment.getStatus();
        if (current == null || !current.canFire(ShipmentEvent.RECEIVE)) {
            throw new ConflictException(ErrorCode.SHIPMENT_STATUS_INVALID,
                    List.of("Không thể xác nhận nhận hàng từ trạng thái " + current));
        }

        shipment.fire(ShipmentEvent.RECEIVE);
        shipment.setDeliveredAt(System.currentTimeMillis());
        Shipment saved = shipmentService.save(shipment);

        audit(actor, "SHIPMENT_DELIVERED", saved.getId(), null);
        return BaseResponse.build(toResponse(saved));
    }

    @Override
    @Transactional
    public BaseResponse<ShipmentResponse> cancelShipment(Long id, ActorContext actor) {
        Shipment shipment = requireShipment(id);
        ShipmentStatus current = shipment.getStatus();
        if (current == null || !current.canFire(ShipmentEvent.CANCEL)) {
            throw new ConflictException(ErrorCode.SHIPMENT_STATUS_INVALID,
                    List.of("Không thể huỷ phiếu ở trạng thái " + current));
        }

        shipment.fire(ShipmentEvent.CANCEL);
        Shipment saved = shipmentService.save(shipment);

        Batch batch = saved.getBatch();
        if (batch != null && statusOf(batch) == BatchStatus.SHIPPED
                && shipmentService.countActiveByBatchId(batch.getId()) == 0) {
            batch.applyStatus(BatchStatus.ACTIVE);
            batchService.save(batch);
        }

        audit(actor, "SHIPMENT_CANCELLED", saved.getId(), null);
        return BaseResponse.build(toResponse(saved));
    }

    private Shipment requireShipment(Long id) {
        Shipment shipment = shipmentService.findById(id);
        if (shipment == null) {
            throw new EntityNotFoundException(ErrorCode.SHIPMENT_NOT_FOUND);
        }
        return shipment;
    }

    private BatchStatus statusOf(Batch batch) {
        return batch == null || batch.getStatus() == null ? BatchStatus.DRAFT : batch.getStatus();
    }

    private void audit(ActorContext actor, String action, Long shipmentId, String changes) {
        User actorUser = actor != null && actor.actorId() != null
                ? userService.findById(actor.actorId()).orElse(null) : null;
        AuditLog log = AuditLog.builder()
                .actor(actorUser)
                .action(action)
                .entityType("shipments")
                .entityId(shipmentId)
                .changes(changes)
                .ipAddress(actor != null ? actor.ipAddr() : null)
                .timestamp(System.currentTimeMillis())
                .build();
        auditLogService.persist(log);
    }

    private String trimToNull(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }

    private String escape(String value) {
        return value == null ? "" : value.replace("\\", "\\\\").replace("\"", "\\\"");
    }

    private ShipmentResponse toResponse(Shipment shipment) {
        Batch batch = shipment.getBatch();
        return ShipmentResponse.builder()
                .id(shipment.getId())
                .batchId(batch != null ? batch.getId() : null)
                .batchCode(batch != null ? batch.getBatchCode() : null)
                .greenhouseName(batch != null && batch.getGreenhouse() != null
                        ? batch.getGreenhouse().getName() : null)
                .status(shipment.getStatus())
                .destination(shipment.getDestination())
                .shippedAt(shipment.getShippedAt())
                .deliveredAt(shipment.getDeliveredAt())
                .carrier(shipment.getCarrier())
                .trackingNumber(shipment.getTrackingNumber())
                .notes(shipment.getNotes())
                .createdAt(shipment.getCreatedAt())
                .updatedAt(shipment.getUpdatedAt())
                .version(shipment.getVersion())
                .build();
    }
}
