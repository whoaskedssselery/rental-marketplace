package ru.mirea.rentalmarketplace.service;

import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import ru.mirea.rentalmarketplace.domain.RentalRequest;
import ru.mirea.rentalmarketplace.domain.RequestNote;
import ru.mirea.rentalmarketplace.domain.Role;
import ru.mirea.rentalmarketplace.domain.UserAccount;
import ru.mirea.rentalmarketplace.dto.NoteDtos.NoteRequest;
import ru.mirea.rentalmarketplace.dto.NoteDtos.NoteResponse;
import ru.mirea.rentalmarketplace.error.ConflictException;
import ru.mirea.rentalmarketplace.error.NotFoundException;
import ru.mirea.rentalmarketplace.repository.RentalRequestRepository;
import ru.mirea.rentalmarketplace.repository.RequestNoteRepository;
import ru.mirea.rentalmarketplace.security.CurrentUserService;

import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Управляет заметками к заявкам и правами автора на их изменение. */
@Service
public class NoteService {
    private final RequestNoteRepository notes;
    private final RentalRequestRepository requests;
    private final CurrentUserService currentUser;
    private final AuditService audit;

    public NoteService(RequestNoteRepository notes, RentalRequestRepository requests,
                       CurrentUserService currentUser, AuditService audit) {
        this.notes = notes;
        this.requests = requests;
        this.currentUser = currentUser;
        this.audit = audit;
    }

    @Transactional(readOnly = true)
    public List<NoteResponse> list(UUID requestId) {
        requireRequest(requestId);
        return notes.findByRequestIdOrderByPinnedDescCreatedAtDesc(requestId)
                .stream().map(NoteService::toResponse).toList();
    }

    @Transactional
    public NoteResponse create(UUID requestId, NoteRequest request) {
        RentalRequest rentalRequest = requireRequest(requestId);
        UserAccount actor = currentUser.requireEntity();
        RequestNote note = new RequestNote(UUID.randomUUID(), rentalRequest, actor,
                request.body().trim(), request.pinned());
        RequestNote saved = notes.saveAndFlush(note);
        audit.record("NOTE_CREATED", "REQUEST_NOTE", saved.getId(),
                "Добавлена заметка к заявке", Map.of("requestId", requestId));
        return toResponse(saved);
    }

    @Transactional
    public NoteResponse update(UUID requestId, UUID noteId, NoteRequest request) {
        RequestNote note = requireNote(requestId, noteId);
        assertAuthorOrAdmin(note, currentUser.requireEntity());
        if (request.version() == null || request.version() != note.getVersion()) {
            throw new ConflictException("Заметка уже изменена. Обновите данные");
        }
        note.setBody(request.body().trim());
        note.setPinned(request.pinned());
        notes.saveAndFlush(note);
        audit.record("NOTE_UPDATED", "REQUEST_NOTE", noteId, "Изменена заметка", Map.of("requestId", requestId));
        return toResponse(note);
    }

    @Transactional
    public void delete(UUID requestId, UUID noteId) {
        RequestNote note = requireNote(requestId, noteId);
        assertAuthorOrAdmin(note, currentUser.requireEntity());
        notes.delete(note);
        audit.record("NOTE_DELETED", "REQUEST_NOTE", noteId, "Удалена заметка", Map.of("requestId", requestId));
    }

    private RentalRequest requireRequest(UUID id) {
        return requests.findById(id).orElseThrow(() -> new NotFoundException("Заявка не найдена"));
    }

    private RequestNote requireNote(UUID requestId, UUID noteId) {
        RequestNote note = notes.findById(noteId).orElseThrow(() -> new NotFoundException("Заметка не найдена"));
        if (!note.getRequest().getId().equals(requestId)) throw new NotFoundException("Заметка не найдена");
        return note;
    }

    private static void assertAuthorOrAdmin(RequestNote note, UserAccount actor) {
        if (!note.getAuthor().getId().equals(actor.getId()) && !actor.getRoles().contains(Role.ADMIN)) {
            throw new AccessDeniedException("Only note author or administrator can modify it");
        }
    }

    private static NoteResponse toResponse(RequestNote note) {
        return new NoteResponse(note.getId(), note.getRequest().getId(), note.getAuthor().getId(),
                note.getAuthor().getDisplayName(), note.getBody(), note.isPinned(),
                note.getCreatedAt(), note.getUpdatedAt(), note.getVersion());
    }
}
