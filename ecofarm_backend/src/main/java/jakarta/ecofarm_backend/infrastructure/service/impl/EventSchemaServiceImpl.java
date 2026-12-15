package jakarta.ecofarm_backend.infrastructure.service.impl;

import jakarta.ecofarm_backend.common.enums.EventType;
import jakarta.ecofarm_backend.infrastructure.service.EventSchemaService;
import jakarta.enterprise.context.ApplicationScoped;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Set;

@ApplicationScoped
public class EventSchemaServiceImpl implements EventSchemaService {

    private static final Map<EventType, List<String>> REQUIRED = Map.ofEntries(
            Map.entry(EventType.SOWING, List.of("varietyId", "sowDate", "seedLot", "quantity")),
            Map.entry(EventType.POLLINATION, List.of("pollinationDate", "method", "flowerCount")),
            Map.entry(EventType.FERTILIZE_IRRIGATE, List.of("fertilizerName", "amountKg", "unit", "appliedAt")),
            Map.entry(EventType.SPRAY_PESTICIDE, List.of("pesticideName", "dosage", "unit", "appliedAt")),
            Map.entry(EventType.POLLINATION_ISOLATION, List.of("stoppedAt", "isolationDays", "reason")),
            Map.entry(EventType.BRIX_MEASUREMENT, List.of("brix", "sampleCount", "measuredAt")),
            Map.entry(EventType.HARVEST, List.of("harvestDate", "totalWeightKg", "grade")),
            Map.entry(EventType.NOTE, List.of("text")),
            Map.entry(EventType.PRUNE_SHOOTS, List.of("shootsRemoved", "note")),
            Map.entry(EventType.IRRIGATE, List.of("waterLiters", "appliedAt")),
            Map.entry(EventType.GROWTH_MILESTONE, List.of("stage", "observedAt")),
            Map.entry(EventType.VINE_TRAINING, List.of("method", "completedAt")),
            Map.entry(EventType.TOPPING_PRUNING, List.of("nodeCount", "completedAt")),
            Map.entry(EventType.FLOWER_SELECTION, List.of("selectedCount", "rejectedCount", "completedAt")),
            Map.entry(EventType.FRUIT_SELECTION, List.of("selectedCount", "rejectedCount", "completedAt")),
            Map.entry(EventType.FRUIT_GROWTH_CHECK, List.of("avgDiameterCm", "avgWeightGrams", "observedAt")),
            Map.entry(EventType.NETTING, List.of("nettingType", "completedAt")),
            Map.entry(EventType.SWEETENING_START, List.of("startDate", "expectedDays")),
            Map.entry(EventType.TASK_ASSIGNED, List.of("taskId", "taskType", "workerId", "assignedAt"))
    );

    private static final Set<String> NUMERIC = Set.of(
            "varietyId", "quantity", "flowerCount", "waterLiters", "amountKg", "shootsRemoved",
            "isolationDays", "brix", "sampleCount", "nodeCount", "selectedCount", "rejectedCount",
            "avgDiameterCm", "avgWeightGrams", "expectedDays", "totalWeightKg", "taskId", "workerId"
    );

    @Override
    public List<String> validate(EventType type, Map<String, Object> data) {
        List<String> fields = REQUIRED.get(type);
        if (fields == null) {
            return List.of("Invalid event type: " + type.name());
        }
        if (data == null) {
            data = Collections.emptyMap();
        }
        List<String> errors = new ArrayList<>();
        for (String field : fields) {
            Object value = data.get(field);
            if (value == null || (value instanceof String s && s.isBlank())) {
                errors.add("Thiếu trường bắt buộc: " + field);
            }
        }
        for (Map.Entry<String, Object> entry : data.entrySet()) {
            String field = entry.getKey();
            Object value = entry.getValue();
            if (!NUMERIC.contains(field) || value == null) {
                continue;
            }
            Double number = toDouble(value);
            if (number == null || !Double.isFinite(number)) {
                errors.add("Giá trị phải là số hợp lệ: " + field);
            } else if (number < 0) {
                errors.add("Không được nhập số âm: " + field);
            }
        }
        if (type == EventType.GROWTH_MILESTONE) {
            Object stage = data.get("stage");
            if (stage != null && !"TWO_LEAVES".equals(stage) && !"SIX_LEAVES".equals(stage)) {
                errors.add("Giai đoạn ra lá phải là TWO_LEAVES hoặc SIX_LEAVES");
            }
        }
        if (type == EventType.NOTE) {
            Object text = data.get("text");
            int length = text instanceof String s ? s.length() : 0;
            if (length < 1 || length > 2000) {
                errors.add("Nội dung ghi chú phải từ 1 đến 2000 ký tự");
            }
        }
        return errors;
    }

    private static Double toDouble(Object value) {
        if (value instanceof Number n) {
            return n.doubleValue();
        }
        if (value instanceof String s && !s.isBlank()) {
            try {
                return Double.parseDouble(s.trim());
            } catch (NumberFormatException e) {
                return null;
            }
        }
        return null;
    }
}
