package ru.mirea.rentalmarketplace.service;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import ru.mirea.rentalmarketplace.config.AppProperties;
import ru.mirea.rentalmarketplace.domain.RentalRequest;
import ru.mirea.rentalmarketplace.error.BadRequestException;
import ru.mirea.rentalmarketplace.filter.SmartFilterParser;
import ru.mirea.rentalmarketplace.repository.RentalListingRepository;
import ru.mirea.rentalmarketplace.repository.RentalRequestRepository;
import ru.mirea.rentalmarketplace.repository.UserAccountRepository;
import ru.mirea.rentalmarketplace.security.CurrentUserService;

import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.*;

/** Enforces the archive requirement even when the API is called without the Android UI. */
@ExtendWith(MockitoExtension.class)
class PermanentDeleteTest {
    @Mock private RentalRequestRepository requests;
    @Mock private RentalListingRepository listings;
    @Mock private UserAccountRepository users;
    @Mock private CurrentUserService currentUser;
    @Mock private SmartFilterParser parser;
    @Mock private RequestMapper mapper;
    @Mock private PriorityCalculator priorityCalculator;
    @Mock private AuditService audit;
    @Mock private AppProperties properties;
    @InjectMocks private RentalRequestService service;

    private final UUID id = UUID.randomUUID();

    @Test
    void disabledFeatureRejectsDeletionBeforeReadingRecord() {
        assertThatThrownBy(() -> service.permanentDelete(id, "PERMANENTLY_DELETE"))
                .isInstanceOf(BadRequestException.class).hasMessageContaining("отключено");
        verifyNoInteractions(requests, audit);
    }

    @Test
    void explicitConfirmationIsRequired() {
        when(properties.permanentDeleteEnabled()).thenReturn(true);
        assertThatThrownBy(() -> service.permanentDelete(id, null))
                .isInstanceOf(BadRequestException.class).hasMessageContaining("X-Confirm-Delete");
        verifyNoInteractions(requests, audit);
    }

    @Test
    void activeRecordCannotBePermanentlyDeleted() {
        when(properties.permanentDeleteEnabled()).thenReturn(true);
        RentalRequest request = new RentalRequest(id, "TEST-DELETE", null, null, null);
        when(requests.findById(id)).thenReturn(Optional.of(request));
        assertThatThrownBy(() -> service.permanentDelete(id, "PERMANENTLY_DELETE"))
                .isInstanceOf(BadRequestException.class).hasMessageContaining("архивную");
        verify(requests, never()).delete(any(RentalRequest.class));
        verifyNoInteractions(audit);
    }

    @Test
    void archivedRecordIsDeletedAndAudited() {
        when(properties.permanentDeleteEnabled()).thenReturn(true);
        RentalRequest request = new RentalRequest(id, "TEST-DELETE", null, null, null);
        request.setArchived(true);
        when(requests.findById(id)).thenReturn(Optional.of(request));
        service.permanentDelete(id, "PERMANENTLY_DELETE");
        verify(requests).delete(request);
        verify(audit).record("REQUEST_PERMANENTLY_DELETED", "RENTAL_REQUEST", id,
                "Безвозвратно удалена заявка TEST-DELETE", Map.of());
    }
}
