package ru.mirea.rentalmarketplace.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import ru.mirea.rentalmarketplace.domain.RequestNote;

import java.util.List;
import java.util.UUID;

public interface RequestNoteRepository extends JpaRepository<RequestNote, UUID> {
    List<RequestNote> findByRequestIdOrderByPinnedDescCreatedAtDesc(UUID requestId);
}
