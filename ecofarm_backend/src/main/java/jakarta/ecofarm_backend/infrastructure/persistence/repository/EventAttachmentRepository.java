package jakarta.ecofarm_backend.infrastructure.persistence.repository;

import jakarta.ecofarm_backend.infrastructure.persistence.entity.EventAttachment;

import java.util.List;
import java.util.Optional;

public interface EventAttachmentRepository {

    EventAttachment persist(EventAttachment attachment);

    Optional<EventAttachment> findById(Long id);

    Optional<EventAttachment> findByFileUrl(String fileUrl);

    List<EventAttachment> findByEventIdOrderByIdAsc(Long eventId);
}
