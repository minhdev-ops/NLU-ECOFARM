package jakarta.ecofarm_backend.modules.shipment.facade.impl;

import jakarta.ecofarm_backend.common.dto.ActorContext;
import jakarta.ecofarm_backend.common.enums.BatchStatus;
import jakarta.ecofarm_backend.common.enums.ErrorCode;
import jakarta.ecofarm_backend.common.enums.ShipmentStatus;
import jakarta.ecofarm_backend.common.exception.ConflictException;
import jakarta.ecofarm_backend.common.exception.EntityNotFoundException;
import jakarta.ecofarm_backend.infrastructure.persistence.entity.Batch;
import jakarta.ecofarm_backend.infrastructure.persistence.entity.Shipment;
import jakarta.ecofarm_backend.infrastructure.service.AuditLogService;
import jakarta.ecofarm_backend.infrastructure.service.BatchService;
import jakarta.ecofarm_backend.infrastructure.service.ShipmentService;
import jakarta.ecofarm_backend.infrastructure.service.UserService;
import jakarta.ecofarm_backend.modules.shipment.dto.CreateShipmentRequest;
import jakarta.ecofarm_backend.modules.shipment.dto.ShipmentCriteria;
import jakarta.ecofarm_backend.modules.shipment.dto.ShipmentResponse;
import jakarta.ecofarm_backend.modules.shipment.dto.UpdateShipmentRequest;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Optional;

import static jakarta.ecofarm_backend.support.TestDoubles.inject;
import static jakarta.ecofarm_backend.support.TestDoubles.proxy;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

class ShipmentFacadeImplTest {

    private ShipmentFacadeImpl facade;
    private Batch batch;
    private Shipment shipment;

    @BeforeEach
    void setUp() {
        batch = Batch.builder().id(10L).batchCode("BCH-10").status(BatchStatus.ACTIVE).build();
        shipment = Shipment.builder()
                .id(5L)
                .batch(batch)
                .destination("BigC")
                .carrier("EcoLogistics")
                .trackingNumber("TRK-001")
                .status(ShipmentStatus.PENDING)
                .build();

        facade = new ShipmentFacadeImpl();
        inject(facade, "batchService", proxy(BatchService.class, (p, m, a) -> switch (m.getName()) {
            case "findById" -> batch;
            case "save" -> a[0];
            default -> throw new AssertionError("Unexpected BatchService." + m.getName());
        }));
        inject(facade, "shipmentService", proxy(ShipmentService.class, (p, m, a) -> switch (m.getName()) {
            case "findById" -> shipment;
            case "save" -> a[0];
            case "countActiveByBatchId" -> 0L;
            case "findPage" -> List.of();
            default -> throw new AssertionError("Unexpected ShipmentService." + m.getName());
        }));
        inject(facade, "auditLogService", proxy(AuditLogService.class, (p, m, a) -> null));
        inject(facade, "userService", proxy(UserService.class, (p, m, a) -> Optional.empty()));
    }

    @Test
    void createRejectsBatchThatIsNotActive() {
        batch.applyStatus(BatchStatus.DRAFT);

        ConflictException ex = assertThrows(ConflictException.class, () -> facade.createShipment(
                new CreateShipmentRequest(10L, "Cho", "EcoLogistics", "TRK-01", null), ActorContext.empty()));

        assertEquals(ErrorCode.BATCH_NOT_SHIPPABLE.getCode(), ex.getCode());
    }

    @Test
    void createRejectsUnknownBatch() {
        inject(facade, "batchService", proxy(BatchService.class, (p, m, a) -> null));

        assertThrows(EntityNotFoundException.class,
                () -> facade.createShipment(new CreateShipmentRequest(99L, "Cho", "EcoLogistics", "TRK-01", null), ActorContext.empty()));
    }

    @Test
    void dispatchMovesShipmentAndBatchToShipped() {
        ShipmentResponse response = facade.dispatchShipment(5L, ActorContext.empty()).getData();

        assertEquals(ShipmentStatus.SHIPPED, response.getStatus());
        assertEquals(BatchStatus.SHIPPED, batch.getStatus());
        assertEquals(ShipmentStatus.SHIPPED, shipment.getStatus());
        assertNotNull(shipment.getShippedAt());
    }

    @Test
    void dispatchRejectsAlreadyDeliveredShipment() {
        shipment.applyStatus(ShipmentStatus.DELIVERED);

        ConflictException ex = assertThrows(ConflictException.class,
                () -> facade.dispatchShipment(5L, ActorContext.empty()));

        assertEquals(ErrorCode.SHIPMENT_STATUS_INVALID.getCode(), ex.getCode());
    }

    @Test
    void cancellingLastShipmentReleasesBatchBackToActive() {
        shipment.applyStatus(ShipmentStatus.SHIPPED);
        batch.applyStatus(BatchStatus.SHIPPED);

        ShipmentResponse response = facade.cancelShipment(5L, ActorContext.empty()).getData();

        assertEquals(ShipmentStatus.CANCELLED, response.getStatus());
        assertEquals(BatchStatus.ACTIVE, batch.getStatus());
    }

    @Test
    void cancellingOneOfManyShipmentsKeepsBatchShipped() {
        shipment.applyStatus(ShipmentStatus.SHIPPED);
        batch.applyStatus(BatchStatus.SHIPPED);
        inject(facade, "shipmentService", proxy(ShipmentService.class, (p, m, a) -> switch (m.getName()) {
            case "findById" -> shipment;
            case "save" -> a[0];
            case "countActiveByBatchId" -> 1L;
            default -> throw new AssertionError("Unexpected ShipmentService." + m.getName());
        }));

        facade.cancelShipment(5L, ActorContext.empty());

        assertEquals(BatchStatus.SHIPPED, batch.getStatus());
    }

    @Test
    void updateRejectsShipmentThatAlreadyLeftWarehouse() {
        shipment.applyStatus(ShipmentStatus.SHIPPED);

        ConflictException ex = assertThrows(ConflictException.class, () -> facade.updateShipment(
                5L, new UpdateShipmentRequest("New place", "EcoLogistics", "TRK-99", null, 0L), ActorContext.empty()));

        assertEquals(ErrorCode.SHIPMENT_STATUS_INVALID.getCode(), ex.getCode());
    }

    @Test
    void listReturnsEmptyPageForNoData() {
        var page = facade.findShipments(new ShipmentCriteria()).getData();

        assertEquals(0, page.getContent().size());
        assertEquals(null, page.getLastIndex());
        assertEquals(false, page.isHasMore());
    }
}
