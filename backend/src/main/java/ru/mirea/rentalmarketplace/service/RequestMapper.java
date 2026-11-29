package ru.mirea.rentalmarketplace.service;

import org.springframework.stereotype.Component;
import ru.mirea.rentalmarketplace.domain.RentalRequest;
import ru.mirea.rentalmarketplace.dto.RequestDtos.RequestResponse;

import java.util.Set;

/** Преобразует entity в публичный DTO внутри активной транзакции. */
@Component
public class RequestMapper {

    public RequestResponse toResponse(RentalRequest request) {
        return new RequestResponse(
                request.getId(),
                request.getRequestNumber(),
                request.getListing().getId(),
                request.getListing().getCode(),
                request.getListing().getTitle(),
                request.getRenter().getId(),
                request.getRenter().getDisplayName(),
                request.getStartDate(),
                request.getEndDate(),
                request.getRentalDays(),
                request.getStatus(),
                request.getTotalPrice(),
                request.isDepositPaid(),
                request.getPriorityLevel(),
                request.getPickupLocation(),
                request.getRenterComment(),
                request.isArchived(),
                request.getArchivedAt(),
                Set.copyOf(request.getTags()),
                request.getCreatedAt(),
                request.getUpdatedAt(),
                request.getVersion());
    }
}
