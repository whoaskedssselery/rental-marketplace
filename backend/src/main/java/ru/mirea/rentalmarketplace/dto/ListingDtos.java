package ru.mirea.rentalmarketplace.dto;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

/** DTO-контракты справочника объектов аренды. */
public final class ListingDtos {
    private ListingDtos() {
    }

    public record ListingRequest(
            @NotBlank @Size(max = 50) String code,
            @NotBlank @Size(max = 200) String title,
            @Size(max = 4000) String description,
            @NotBlank @Size(max = 50) String category,
            @NotNull @DecimalMin("0.01") @DecimalMax("9999999.99") BigDecimal pricePerDay,
            UUID ownerId,
            Boolean active,
            Long version) {
    }

    public record ListingResponse(
            UUID id,
            String code,
            String title,
            String description,
            String category,
            BigDecimal pricePerDay,
            UUID ownerId,
            String ownerName,
            boolean active,
            Instant createdAt,
            Instant updatedAt,
            long version) {
    }
}
