package jakarta.ecofarm_backend.infrastructure.service.impl;

import jakarta.ecofarm_backend.infrastructure.persistence.entity.Fruit;
import jakarta.ecofarm_backend.infrastructure.persistence.entity.QrCode;
import jakarta.ecofarm_backend.infrastructure.persistence.repository.FruitRepository;
import jakarta.ecofarm_backend.infrastructure.service.FruitService;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;

import java.util.ArrayList;
import java.util.List;

@ApplicationScoped
public class FruitServiceImpl implements FruitService {

    @Inject
    FruitRepository fruitRepository;

    @Override
    public List<Fruit> generateForQrCode(QrCode qrCode, int unitCount) {
        if (qrCode == null || unitCount <= 0) {
            return List.of();
        }
        List<Fruit> fruits = new ArrayList<>(unitCount);
        for (int serial = 1; serial <= unitCount; serial++) {
            fruits.add(Fruit.builder()
                    .qrCode(qrCode)
                    .serialNo(serial)
                    .build());
        }
        fruitRepository.persistAll(fruits);
        return fruits;
    }

    @Override
    public List<Fruit> findByQrCodeIdOrderBySerialNoAsc(Long qrCodeId) {
        return fruitRepository.findByQrCodeIdOrderBySerialNoAsc(qrCodeId);
    }

    @Override
    public List<Fruit> findPageByQrCodeId(Long qrCodeId, int offset, int limit) {
        return fruitRepository.findPageByQrCodeId(qrCodeId, offset, limit);
    }

    @Override
    public long countByQrCodeId(Long qrCodeId) {
        return fruitRepository.countByQrCodeId(qrCodeId);
    }
}
