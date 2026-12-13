package jakarta.ecofarm_backend.infrastructure.persistence.repository.impl;

import jakarta.ecofarm_backend.infrastructure.persistence.entity.EventAttachment;
import jakarta.ecofarm_backend.infrastructure.persistence.repository.EventAttachmentRepository;
import jakarta.ejb.Stateless;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;

import java.util.List;
import java.util.Optional;

@Stateless
public class EventAttachmentRepositoryImpl implements EventAttachmentRepository {

    @PersistenceContext
    private EntityManager em;

    @Override
    public EventAttachment persist(EventAttachment attachment) {
        em.persist(attachment);
        return attachment;
    }

    @Override
    public Optional<EventAttachment> findById(Long id) {
        if (id == null) {
            return Optional.empty();
        }
        return Optional.ofNullable(em.find(EventAttachment.class, id));
    }

    @Override
    public Optional<EventAttachment> findByFileUrl(String fileUrl) {
        if (fileUrl == null || fileUrl.isBlank()) {
            return Optional.empty();
        }
        return em.createQuery(
                        "select a from EventAttachment a where a.fileUrl = :fileUrl",
                        EventAttachment.class)
                .setParameter("fileUrl", fileUrl)
                .setMaxResults(1)
                .getResultList()
                .stream()
                .findFirst();
    }

    @Override
    public List<EventAttachment> findByEventIdOrderByIdAsc(Long eventId) {
        if (eventId == null) {
            return List.of();
        }
        return em.createQuery(
                        "select a from EventAttachment a where a.event.id = :eventId order by a.id asc",
                        EventAttachment.class)
                .setParameter("eventId", eventId)
                .getResultList();
    }
}
