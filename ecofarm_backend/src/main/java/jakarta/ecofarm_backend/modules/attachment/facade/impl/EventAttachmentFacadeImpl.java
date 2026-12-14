package jakarta.ecofarm_backend.modules.attachment.facade.impl;

import jakarta.ecofarm_backend.common.dto.response.BaseResponse;
import jakarta.ecofarm_backend.common.enums.ErrorCode;
import jakarta.ecofarm_backend.common.enums.RoleEnum;
import jakarta.ecofarm_backend.common.exception.EntityNotFoundException;
import jakarta.ecofarm_backend.common.exception.InternalServerException;
import jakarta.ecofarm_backend.common.exception.InvalidFileException;
import jakarta.ecofarm_backend.common.exception.PermissionDeniedException;
import jakarta.ecofarm_backend.common.util.ByteArrayPart;
import jakarta.ecofarm_backend.common.util.CurrentUserUtil;
import jakarta.ecofarm_backend.common.util.MimeTypeVerifier;
import jakarta.ecofarm_backend.infrastructure.persistence.entity.CultivationEvent;
import jakarta.ecofarm_backend.infrastructure.persistence.entity.EventAttachment;
import jakarta.ecofarm_backend.infrastructure.security.UserSecurityDetailsPrincipal;
import jakarta.ecofarm_backend.infrastructure.service.BatchService;
import jakarta.ecofarm_backend.infrastructure.service.CultivationEventService;
import jakarta.ecofarm_backend.infrastructure.service.EventAttachmentService;
import jakarta.ecofarm_backend.infrastructure.service.StorageService;
import jakarta.ecofarm_backend.modules.attachment.dto.AttachmentFile;
import jakarta.ecofarm_backend.modules.attachment.dto.CreateEventAttachmentRequest;
import jakarta.ecofarm_backend.modules.attachment.dto.EventAttachmentResponse;
import jakarta.ecofarm_backend.modules.attachment.facade.EventAttachmentFacade;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import jakarta.transaction.Transactional;
import jakarta.ws.rs.core.EntityPart;
import jakarta.ws.rs.core.MediaType;

import java.io.IOException;
import java.io.InputStream;
import java.util.List;

@ApplicationScoped
public class EventAttachmentFacadeImpl implements EventAttachmentFacade {

    @Inject
    private CurrentUserUtil currentUser;

    @Inject
    private CultivationEventService cultivationEventService;

    @Inject
    private EventAttachmentService eventAttachmentService;

    @Inject
    private BatchService batchService;

    @Inject
    private StorageService storageService;

    @Override
    @Transactional
    public BaseResponse<Boolean> createAttachment(CreateEventAttachmentRequest request, EntityPart file) {
        UserSecurityDetailsPrincipal principal = currentUser.get();

        CultivationEvent event = findActiveEvent(request.getEventId());

        Long batchId = event.getBatch() == null ? null : event.getBatch().getId();
        requireAssigned(batchId, principal);

        MimeTypeVerifier.validateFile(file);

        byte[] fileBytes = readBytes(file);
        MediaType mediaType = file.getMediaType();
        String declaredMime = mediaType != null ? mediaType.getType() + "/" + mediaType.getSubtype() : null;
        MimeTypeVerifier.verify(declaredMime, fileBytes);

        ByteArrayPart byteArrayPart = ByteArrayPart.builder()
                .original(file)
                .data(fileBytes)
                .build();

        String fileKey = storageService.upload(byteArrayPart);
        String fileUrl = storageService.getUrl(fileKey);

        EventAttachment attachment = EventAttachment.builder()
                .event(event)
                .fileUrl(fileUrl)
                .fileType(declaredMime)
                .fileSize((long) fileBytes.length)
                .description(request.getDescription())
                .build();

        eventAttachmentService.persist(attachment);

        return BaseResponse.build(true);
    }

    @Override
    @Transactional
    public BaseResponse<List<EventAttachmentResponse>> findByEvent(Long eventId) {
        findActiveEvent(eventId);

        List<EventAttachmentResponse> attachments = eventAttachmentService.findByEventId(eventId)
                .stream()
                .map(this::toResponse)
                .toList();

        return BaseResponse.build(attachments);
    }

    @Override
    @Transactional
    public AttachmentFile openFile(String fileKey) {
        String expectedUrl = storageService.getUrl(fileKey);
        EventAttachment attachment = eventAttachmentService.findByFileUrl(expectedUrl)
                .or(() -> eventAttachmentService.findByFileUrl(fileKey))
                .orElseThrow(() -> new EntityNotFoundException(ErrorCode.ATTACHMENT_NOT_FOUND));

        if (!storageService.exists(fileKey)) {
            throw new EntityNotFoundException(ErrorCode.ATTACHMENT_NOT_FOUND);
        }

        return AttachmentFile.builder()
                .fileKey(fileKey)
                .fileName(fileKey)
                .mimeType(attachment.getFileType())
                .content(storageService.open(fileKey))
                .build();
    }

    private EventAttachmentResponse toResponse(EventAttachment attachment) {
        return EventAttachmentResponse.builder()
                .id(attachment.getId())
                .eventId(attachment.getEvent() != null ? attachment.getEvent().getId() : null)
                .fileUrl(attachment.getFileUrl())
                .fileType(attachment.getFileType())
                .fileSize(attachment.getFileSize())
                .description(attachment.getDescription())
                .createdAt(attachment.getCreatedAt())
                .build();
    }

    private CultivationEvent findActiveEvent(Long eventId) {
        return cultivationEventService.findById(eventId)
                .orElseThrow(() -> new EntityNotFoundException(ErrorCode.EVENT_NOT_FOUND));
    }

    private void requireAssigned(Long batchId, UserSecurityDetailsPrincipal principal) {
        if (principal == null || principal.getId() == null) {
            throw new PermissionDeniedException(ErrorCode.PERMISSION_DENIED);
        }
        if (principal.hasRole(RoleEnum.ADMIN.name())
                || principal.hasRole(RoleEnum.QUALITY_CONTROL.name())) {
            return;
        }
        if (principal.hasRole(RoleEnum.ENGINEER.name())) {
            var batch = batchService.findById(batchId);
            if (batch == null) {
                throw new EntityNotFoundException(ErrorCode.BATCH_NOT_FOUND);
            }
            if (!batch.isOwnedByEngineer(principal.getId())) {
                throw new PermissionDeniedException(ErrorCode.BATCH_NOT_ASSIGNED);
            }
            return;
        }
        boolean isUserAssignedBatch = batchService.isAssigned(batchId, principal.getId());
        if (!isUserAssignedBatch) {
            throw new PermissionDeniedException(ErrorCode.BATCH_NOT_ASSIGNED);
        }
    }

    private byte[] readBytes(EntityPart file) {
        if (file == null) {
            throw new InvalidFileException(ErrorCode.FILE_EMPTY);
        }
        try (InputStream is = file.getContent()) {
            return is.readAllBytes();
        } catch (IOException e) {
            throw new InternalServerException(ErrorCode.FILE_READ_ERROR, e);
        }
    }
}
