package jakarta.ecofarm_backend.infrastructure.service;

import jakarta.ecofarm_backend.infrastructure.persistence.entity.Fruit;
import jakarta.ecofarm_backend.infrastructure.persistence.entity.QrCode;

import java.util.List;

public interface FruitService {

    List<Fruit> generateForQrCode(QrCode qrCode, int unitCount);

    List<Fruit> findByQrCodeIdOrderBySerialNoAsc(Long qrCodeId);

    List<Fruit> findPageByQrCodeId(Long qrCodeId, int offset, int limit);

    long countByQrCodeId(Long qrCodeId);
}
