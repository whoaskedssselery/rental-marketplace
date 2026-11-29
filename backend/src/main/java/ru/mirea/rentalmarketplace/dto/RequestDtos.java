package ru.mirea.rentalmarketplace.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import ru.mirea.rentalmarketplace.domain.PriorityLevel;
import ru.mirea.rentalmarketplace.domain.RentalRequestStatus;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/** DTO-контракты заявок на аренду и массовых операций. */
public final class RequestDtos {
    private RequestDtos() {
    }

    /**
     * Входная модель создания и изменения заявки. Стоимость, число дней и приоритет
     * рассчитываются на сервере и из запроса не принимаются.
     */
    public record RequestUpsert(
            @Size(max = 100) String requestNumber,
            @NotNull UUID listingId,
            UUID renterId,
            @NotNull LocalDate startDate,
            @NotNull LocalDate endDate,
            @NotNull RentalRequestStatus status,
            boolean depositPaid,
            @Size(max = 200) String pickupLocation,
            @Size(max = 1000) String renterComment,
            @Size(max = 20) Set<@NotBlank @Size(max = 50) String> tags,
            Long version) {
    }

    /** Выходная карточка заявки. */
    public record RequestResponse(
            UUID id,
            String requestNumber,
            UUID listingId,
            String listingCode,
            String listingTitle,
            UUID renterId,
            String renterName,
            LocalDate startDate,
            LocalDate endDate,
            int rentalDays,
            RentalRequestStatus status,
            BigDecimal totalPrice,
            boolean depositPaid,
            PriorityLevel priorityLevel,
            String pickupLocation,
            String renterComment,
            boolean archived,
            Instant archivedAt,
            Set<String> tags,
            Instant createdAt,
            Instant updatedAt,
            long version) {
    }

    /** Поддерживаемые массовые действия. */
    public enum BulkAction { ARCHIVE, RESTORE, SET_STATUS, ADD_TAG, REMOVE_TAG }

    /** Запрос массового изменения. */
    public record BulkRequest(
            @NotNull @Size(min = 1, max = 500) Set<UUID> ids,
            @NotNull BulkAction action,
            RentalRequestStatus status,
            @Size(max = 50) String tag) {
    }

    /** Результат массовой операции с явным списком ошибок. */
    public record BulkResult(int requested, int succeeded, List<BulkFailure> failures) {
    }

    /** Ошибка отдельной записи в массовой операции. */
    public record BulkFailure(UUID id, String message) {
    }
}
