package jakarta.ecofarm_backend.modules.catalog;

import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.ecofarm_backend.common.enums.ErrorCode;
import jakarta.ecofarm_backend.common.enums.GreenhouseStatus;
import jakarta.ecofarm_backend.common.exception.ConflictException;
import jakarta.ecofarm_backend.common.exception.UnprocessableEntityException;
import jakarta.ecofarm_backend.common.exception.EntityNotFoundException;
import jakarta.ecofarm_backend.infrastructure.persistence.entity.Batch;
import jakarta.ecofarm_backend.infrastructure.persistence.entity.Certificate;
import jakarta.ecofarm_backend.infrastructure.persistence.entity.Greenhouse;
import jakarta.ecofarm_backend.infrastructure.persistence.entity.Variety;
import jakarta.ecofarm_backend.infrastructure.persistence.repository.CertificateRepository;
import jakarta.ecofarm_backend.infrastructure.persistence.repository.GreenhouseRepository;
import jakarta.ecofarm_backend.infrastructure.service.CertificateService;
import jakarta.ecofarm_backend.infrastructure.service.GreenhouseService;
import jakarta.ecofarm_backend.infrastructure.service.VarietyService;
import jakarta.ecofarm_backend.infrastructure.service.impl.CertificateServiceImpl;
import jakarta.ecofarm_backend.infrastructure.service.impl.GreenhouseServiceImpl;
import jakarta.ecofarm_backend.modules.catalog.dto.CertificateRequest;
import jakarta.ecofarm_backend.modules.catalog.dto.GreenhouseRequest;
import jakarta.ecofarm_backend.modules.catalog.dto.VarietyRequest;
import jakarta.ecofarm_backend.modules.catalog.facade.impl.CertificateFacadeImpl;
import jakarta.ecofarm_backend.modules.catalog.facade.impl.GreenhouseFacadeImpl;
import jakarta.ecofarm_backend.modules.catalog.facade.impl.VarietyFacadeImpl;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Field;
import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Proxy;

import static org.junit.jupiter.api.Assertions.*;

class CatalogActiveUpdateTest {
    private final ObjectMapper mapper = new ObjectMapper();
    private final Greenhouse greenhouse = Greenhouse.builder()
            .id(1L).code("GH-01").name("Greenhouse").location("Zone A").status(GreenhouseStatus.ACTIVE).version(3L).build();
    private final Variety variety = Variety.builder()
            .id(2L).code("VAR-01").name("Variety").description("Melon")
            .daysPollinationToHarvest(-1).growthCycleDays(75)
            .minBrix(new java.math.BigDecimal("14.0")).minIsolationDays(15)
            .version(3L).build();
    private final Certificate certificate = Certificate.builder()
            .id(4L).greenhouse(greenhouse).certificateType("VIETGAP").issuer("MARD")
            .issueDate(1_700_000_000_000L).expiryDate(1_800_000_000_000L)
            .certificateUrl("https://cdn.ecofarm.vn/certificate.pdf").version(3L).build();
    private final GreenhouseFacadeImpl greenhouseFacade = new GreenhouseFacadeImpl();
    private final VarietyFacadeImpl varietyFacade = new VarietyFacadeImpl();
    private final CertificateFacadeImpl certificateFacade = new CertificateFacadeImpl();
    private int saves;

    CatalogActiveUpdateTest() throws Exception {
        Batch batch = Batch.builder().greenhouse(greenhouse).variety(variety).build();
        greenhouse.getBatches().add(batch);
        greenhouse.getCertificates().add(certificate);
        variety.getBatches().add(batch);
        GreenhouseRepository greenhouseRepository = proxy(GreenhouseRepository.class, (p, method, args) -> switch (method.getName()) {
            case "findById" -> greenhouse.getId().equals(args[0]) ? greenhouse : null;
            case "existsByCode", "existsByCodeAndIdNot", "existsByName", "existsByNameAndIdNot" -> false;
            case "countBatches", "countCertificates" -> 1L;
            case "save" -> { saves++; yield args[0]; }
            default -> throw new AssertionError("Unexpected repository call: " + method.getName());
        });
        VarietyService varietyService = proxy(VarietyService.class, (p, method, args) -> switch (method.getName()) {
            case "findById" -> variety.getId().equals(args[0]) ? variety : null;
            case "existsByCode", "existsByCodeAndIdNot", "existsByName", "existsByNameAndIdNot" -> false;
            case "countBatches" -> 1L;
            case "save" -> { saves++; yield args[0]; }
            default -> throw new AssertionError("Unexpected service call: " + method.getName());
        });
        CertificateRepository certificateRepository = proxy(CertificateRepository.class, (p, method, args) -> switch (method.getName()) {
            case "findById" -> certificate.getId().equals(args[0]) ? certificate : null;
            case "save" -> { saves++; yield args[0]; }
            default -> throw new AssertionError("Unexpected repository call: " + method.getName());
        });
        GreenhouseServiceImpl greenhouseService = new GreenhouseServiceImpl();
        CertificateServiceImpl certificateService = new CertificateServiceImpl();
        inject(greenhouseService, "greenhouseRepository", greenhouseRepository);
        inject(certificateService, "certificateRepository", certificateRepository);
        inject(greenhouseFacade, "greenhouseService", greenhouseService);
        inject(varietyFacade, "varietyService", varietyService);
        inject(certificateFacade, "certificateService", certificateService);
        inject(certificateFacade, "greenhouseService", greenhouseService);
    }

    @Test
    void catalogFacadesDependOnServicesInsteadOfRepositories() {
        for (Class<?> facade : new Class<?>[]{GreenhouseFacadeImpl.class, VarietyFacadeImpl.class, CertificateFacadeImpl.class}) {
            for (Field field : facade.getDeclaredFields()) {
                if (field.isAnnotationPresent(jakarta.inject.Inject.class)) {
                    assertTrue(field.getType() == GreenhouseService.class
                                    || field.getType() == VarietyService.class
                                    || field.getType() == CertificateService.class,
                            facade.getSimpleName() + "." + field.getName() + " must inject a service");
                }
            }
        }
    }

    @Test
    void falseSoftDeletesAllThreeWithoutRemovingReferences() throws Exception {
        assertFalse(greenhouseFacade.updateGreenhouse(1L, greenhouseRequest(false)).getData().getActive());
        assertFalse(varietyFacade.updateVariety(2L, varietyRequest(false)).getData().getActive());
        assertFalse(certificateFacade.updateCertificate(4L, certificateRequest(false)).getData().getActive());
        assertFalse(greenhouse.isActive());
        assertFalse(variety.isActive());
        assertFalse(certificate.isActive());
        assertSame(greenhouse, certificate.getGreenhouse());
        assertSame(greenhouse, variety.getBatches().get(0).getGreenhouse());
        assertEquals(1, greenhouse.getBatches().size());
        assertEquals(1, greenhouse.getCertificates().size());
        assertEquals(GreenhouseStatus.ACTIVE, greenhouse.getStatus());
        assertEquals(3, saves);
    }

    @Test
    void trueCanReactivateAllThree() throws Exception {
        greenhouse.setActive(false);
        variety.setActive(false);
        certificate.setActive(false);
        assertTrue(greenhouseFacade.updateGreenhouse(1L, greenhouseRequest(true)).getData().getActive());
        assertTrue(varietyFacade.updateVariety(2L, varietyRequest(true)).getData().getActive());
        assertTrue(certificateFacade.updateCertificate(4L, certificateRequest(true)).getData().getActive());
    }

    @Test
    void omittedActivePreservesExistingState() throws Exception {
        greenhouse.setActive(false);
        variety.setActive(false);
        certificate.setActive(false);
        assertFalse(greenhouseFacade.updateGreenhouse(1L, greenhouseRequest(null)).getData().getActive());
        assertFalse(varietyFacade.updateVariety(2L, varietyRequest(null)).getData().getActive());
        assertFalse(certificateFacade.updateCertificate(4L, certificateRequest(null)).getData().getActive());
    }

    @Test
    void createDefaultsToActive() throws Exception {
        assertTrue(greenhouseFacade.createGreenhouse(greenhouseRequest(null)).getData().getActive());
        assertTrue(varietyFacade.createVariety(varietyRequest(null)).getData().getActive());
        assertTrue(certificateFacade.createCertificate(certificateRequest(null)).getData().getActive());
    }

    @Test
    void staleVersionsCannotChangeActive() throws Exception {
        GreenhouseRequest gh = greenhouseRequest(false);
        VarietyRequest va = varietyRequest(false);
        CertificateRequest cert = certificateRequest(false);
        inject(gh, "version", 2L);
        inject(va, "version", 2L);
        inject(cert, "version", 2L);
        assertEquals(ErrorCode.VERSION_CONFLICT.getCode(),
                assertThrows(ConflictException.class, () -> greenhouseFacade.updateGreenhouse(1L, gh)).getCode());
        assertEquals(ErrorCode.VERSION_CONFLICT.getCode(),
                assertThrows(ConflictException.class, () -> varietyFacade.updateVariety(2L, va)).getCode());
        assertEquals(ErrorCode.VERSION_CONFLICT.getCode(),
                assertThrows(ConflictException.class, () -> certificateFacade.updateCertificate(4L, cert)).getCode());
        assertTrue(greenhouse.isActive());
        assertTrue(variety.isActive());
        assertTrue(certificate.isActive());
        assertEquals(0, saves);
    }

    @Test
    void missingCertificateIsNotFound() {
        assertThrows(EntityNotFoundException.class,
                () -> certificateFacade.updateCertificate(99L, certificateRequest(false)));
        assertEquals(0, saves);
    }

    @Test
    void certificateRejectsInvalidDates() throws Exception {
        CertificateRequest request = certificateRequest(false);
        inject(request, "expiryDate", 1_600_000_000_000L);
        assertEquals(ErrorCode.INVALID_DATE.getCode(),
                assertThrows(ConflictException.class, () -> certificateFacade.updateCertificate(4L, request)).getCode());
        assertTrue(certificate.isActive());
        assertEquals(0, saves);
    }

    @Test
    void certificateCanBeEditedWhenItsGreenhouseIsSoftDeleted() throws Exception {
        greenhouse.setActive(false);
        CertificateRequest request = certificateRequest(false);
        inject(request, "issuer", " NEW-ISSUER ");
        var response = certificateFacade.updateCertificate(4L, request).getData();
        assertEquals("NEW-ISSUER", response.getIssuer());
        assertEquals("https://cdn.ecofarm.vn/certificate.pdf", response.getCertificateUrl());
        assertEquals(1L, response.getGreenhouseId());
        assertFalse(response.getActive());
    }

    @Test
    void codeIsLockedWhenBatchesReferenceCatalogItem() throws Exception {
        GreenhouseRequest gh = mapper.readValue(
                "{\"code\":\"GH-NEW\",\"name\":\"Greenhouse\",\"location\":\"Zone A\",\"status\":\"ACTIVE\",\"version\":3}",
                GreenhouseRequest.class);
        VarietyRequest va = mapper.readValue(
                "{\"code\":\"VAR-NEW\",\"name\":\"Variety\",\"growthCycleDays\":75,\"minBrix\":14.0,\"minIsolationDays\":15,\"version\":3}",
                VarietyRequest.class);
        assertEquals(ErrorCode.CATALOG_CODE_LOCKED.getCode(),
                assertThrows(ConflictException.class, () -> greenhouseFacade.updateGreenhouse(1L, gh)).getCode());
        assertEquals(ErrorCode.CATALOG_CODE_LOCKED.getCode(),
                assertThrows(ConflictException.class, () -> varietyFacade.updateVariety(2L, va)).getCode());
        assertEquals(0, saves);
    }

    @Test
    void varietyMapsExtendedFields() throws Exception {
        var created = varietyFacade.createVariety(varietyRequest(null)).getData();
        assertEquals("VAR-01", created.getCode());
        assertEquals(75, created.getGrowthCycleDays());
        assertEquals(new java.math.BigDecimal("14.0"), created.getMinBrix());
        assertEquals(new java.math.BigDecimal("16.5"), created.getMaxBrix());
        assertEquals(new java.math.BigDecimal("1.2"), created.getMinWeight());
        assertEquals(new java.math.BigDecimal("2.0"), created.getMaxWeight());
        assertEquals(15, created.getMinIsolationDays());
        assertEquals(new java.math.BigDecimal("13.0"), created.getToleranceMinBrix());
        assertEquals(new java.math.BigDecimal("17.0"), created.getToleranceMaxBrix());
        assertEquals(new java.math.BigDecimal("1.0"), created.getToleranceMinWeight());
        assertEquals(new java.math.BigDecimal("2.2"), created.getToleranceMaxWeight());
    }

    @Test
    void varietyRejectsInvalidMinMaxRange() throws Exception {
        VarietyRequest invalid = mapper.readValue(
                "{\"code\":\"VAR-BAD\",\"name\":\"Bad Variety\",\"growthCycleDays\":75,"
                        + "\"minBrix\":18.0,\"maxBrix\":14.0,\"minWeight\":2.5,\"maxWeight\":1.5}",
                VarietyRequest.class);
        UnprocessableEntityException ex = assertThrows(UnprocessableEntityException.class,
                () -> varietyFacade.createVariety(invalid));
        assertEquals(ErrorCode.QC_SAMPLE_VALUE_INVALID.getCode(), ex.getCode());
        assertEquals(2, ex.getErrors().size());
        assertEquals(0, saves);
    }

    private GreenhouseRequest greenhouseRequest(Boolean active) throws Exception {
        return mapper.readValue("{\"code\":\"GH-01\",\"name\":\"Greenhouse\",\"location\":\"Zone A\",\"gpsLat\":10.87,\"gpsLng\":106.79,\"status\":\"ACTIVE\",\"version\":3"
                + activeField(active) + "}", GreenhouseRequest.class);
    }

    private VarietyRequest varietyRequest(Boolean active) throws Exception {
        return mapper.readValue("{\"code\":\"VAR-01\",\"name\":\"Variety\",\"description\":\"Melon\",\"growthCycleDays\":75,"
                + "\"minBrix\":14.0,\"maxBrix\":16.5,\"minWeight\":1.2,\"maxWeight\":2.0,\"minIsolationDays\":15,"
                + "\"toleranceMinBrix\":13.0,\"toleranceMaxBrix\":17.0,\"toleranceMinWeight\":1.0,\"toleranceMaxWeight\":2.2,\"version\":3"
                + activeField(active) + "}", VarietyRequest.class);
    }

    private CertificateRequest certificateRequest(Boolean active) throws Exception {
        return mapper.readValue("{\"greenhouseId\":1,\"certificateType\":\"VIETGAP\",\"issuer\":\"MARD\","
                + "\"issueDate\":1700000000000,\"expiryDate\":1800000000000,\"certificateUrl\":\"https://cdn.ecofarm.vn/certificate.pdf\",\"version\":3"
                + activeField(active) + "}", CertificateRequest.class);
    }

    private String activeField(Boolean active) {
        return active == null ? "" : ",\"active\":" + active;
    }

    private static <T> T proxy(Class<T> type, InvocationHandler handler) {
        return type.cast(Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[]{type}, handler));
    }

    private static void inject(Object target, String name, Object value) throws Exception {
        Field field = target.getClass().getDeclaredField(name);
        field.setAccessible(true);
        field.set(target, value);
    }
}
