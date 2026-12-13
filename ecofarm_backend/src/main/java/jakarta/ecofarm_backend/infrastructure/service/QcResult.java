package jakarta.ecofarm_backend.infrastructure.service;

import jakarta.ecofarm_backend.infrastructure.persistence.entity.QcRecord;

public record QcResult(
        QcRecord record,
        String message,
        Long eventId
) {
    public QcResult(QcRecord record, String message) {
        this(record, message, null);
    }
}
