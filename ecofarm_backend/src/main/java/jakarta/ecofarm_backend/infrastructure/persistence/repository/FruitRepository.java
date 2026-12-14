package jakarta.ecofarm_backend.infrastructure.persistence.repository;

import jakarta.ecofarm_backend.infrastructure.persistence.entity.Fruit;

import java.util.List;

public interface FruitRepository {

    void persist(Fruit fruit);

    void persistAll(List<Fruit> fruits);

    List<Fruit> findByQrCodeIdOrderBySerialNoAsc(Long qrCodeId);

    List<Fruit> findPageByQrCodeId(Long qrCodeId, int offset, int limit);

    long countByQrCodeId(Long qrCodeId);
}
