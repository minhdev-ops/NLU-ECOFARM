package jakarta.ecofarm_backend.infrastructure.service.impl;

import jakarta.ecofarm_backend.infrastructure.persistence.entity.EventAttachment;
import jakarta.ecofarm_backend.infrastructure.persistence.repository.EventAttachmentRepository;
import jakarta.ecofarm_backend.infrastructure.service.EventAttachmentService;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;

import java.util.List;
import java.util.Optional;

@ApplicationScoped
public class EventAttachmentServiceImpl implements EventAttachmentService {

    @Inject
    private EventAttachmentRepository eventAttachmentRepository;

    @Override
    public EventAttachment persist(EventAttachment attachment) {
        return eventAttachmentRepository.persist(attachment);
    }

    @Override
    public Optional<EventAttachment> findById(Long id) {
        return eventAttachmentRepository.findById(id);
    }

    @Override
    public Optional<EventAttachment> findByFileUrl(String fileUrl) {
        return eventAttachmentRepository.findByFileUrl(fileUrl);
    }

    @Override
    public List<EventAttachment> findByEventId(Long eventId) {
        return eventAttachmentRepository.findByEventIdOrderByIdAsc(eventId);
    }
}
