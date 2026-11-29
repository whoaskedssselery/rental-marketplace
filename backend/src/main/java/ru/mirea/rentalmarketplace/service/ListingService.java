package ru.mirea.rentalmarketplace.service;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import ru.mirea.rentalmarketplace.domain.RentalListing;
import ru.mirea.rentalmarketplace.domain.UserAccount;
import ru.mirea.rentalmarketplace.dto.ListingDtos.ListingRequest;
import ru.mirea.rentalmarketplace.dto.ListingDtos.ListingResponse;
import ru.mirea.rentalmarketplace.error.BadRequestException;
import ru.mirea.rentalmarketplace.error.ConflictException;
import ru.mirea.rentalmarketplace.error.NotFoundException;
import ru.mirea.rentalmarketplace.repository.RentalListingRepository;
import ru.mirea.rentalmarketplace.repository.UserAccountRepository;
import ru.mirea.rentalmarketplace.security.CurrentUserService;

import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/** Прикладные операции над справочником объектов аренды. */
@Service
public class ListingService {
    private final RentalListingRepository listings;
    private final UserAccountRepository users;
    private final CurrentUserService currentUser;
    private final AuditService audit;

    public ListingService(RentalListingRepository listings, UserAccountRepository users,
                          CurrentUserService currentUser, AuditService audit) {
        this.listings = listings;
        this.users = users;
        this.currentUser = currentUser;
        this.audit = audit;
    }

    @Transactional(readOnly = true)
    public List<ListingResponse> list(boolean activeOnly) {
        return (activeOnly ? listings.findByActiveTrueOrderByCodeAsc() : listings.findAllByOrderByCodeAsc())
                .stream().map(ListingService::toResponse).toList();
    }

    @Transactional
    public ListingResponse create(ListingRequest request) {
        String code = normalizeCode(request.code());
        if (listings.existsByCodeIgnoreCase(code)) {
            throw new ConflictException("Объект с таким кодом уже существует");
        }
        UserAccount owner = resolveOwner(request.ownerId());
        RentalListing listing = new RentalListing(UUID.randomUUID(), code, request.title().trim(),
                request.category().trim(), request.pricePerDay(), owner);
        listing.setDescription(normalizeNullable(request.description()));
        if (request.active() != null) listing.setActive(request.active());
        RentalListing saved = listings.saveAndFlush(listing);
        audit.record("LISTING_CREATED", "LISTING", saved.getId(), "Создан объект " + code, Map.of());
        return toResponse(saved);
    }

    @Transactional
    public ListingResponse update(UUID id, ListingRequest request) {
        RentalListing listing = require(id);
        if (request.version() == null || request.version() != listing.getVersion()) {
            throw new ConflictException("Объект уже изменён. Обновите список");
        }
        String code = normalizeCode(request.code());
        if (listings.existsByCodeIgnoreCaseAndIdNot(code, id)) {
            throw new ConflictException("Объект с таким кодом уже существует");
        }
        listing.setCode(code);
        listing.setTitle(request.title().trim());
        listing.setCategory(request.category().trim());
        listing.setPricePerDay(request.pricePerDay());
        listing.setDescription(normalizeNullable(request.description()));
        if (request.ownerId() != null) listing.setOwner(resolveOwner(request.ownerId()));
        if (request.active() != null) listing.setActive(request.active());
        listings.saveAndFlush(listing);
        audit.record("LISTING_UPDATED", "LISTING", id, "Изменён объект " + code, Map.of());
        return toResponse(listing);
    }

    /** Включает или отключает объект без физического удаления. */
    @Transactional
    public ListingResponse setActive(UUID id, boolean active, long version) {
        RentalListing listing = require(id);
        if (version != listing.getVersion()) {
            throw new ConflictException("Объект уже изменён. Обновите список");
        }
        listing.setActive(active);
        listings.saveAndFlush(listing);
        audit.record(active ? "LISTING_ACTIVATED" : "LISTING_DEACTIVATED", "LISTING", id,
                (active ? "Включён" : "Отключён") + " объект " + listing.getCode(), Map.of());
        return toResponse(listing);
    }

    private RentalListing require(UUID id) {
        return listings.findById(id).orElseThrow(() -> new NotFoundException("Объект не найден"));
    }

    private UserAccount resolveOwner(UUID ownerId) {
        if (ownerId == null) return currentUser.requireEntity();
        return users.findById(ownerId).orElseThrow(() -> new BadRequestException("Владелец не найден"));
    }

    private static ListingResponse toResponse(RentalListing listing) {
        return new ListingResponse(listing.getId(), listing.getCode(), listing.getTitle(),
                listing.getDescription(), listing.getCategory(), listing.getPricePerDay(),
                listing.getOwner().getId(), listing.getOwner().getDisplayName(), listing.isActive(),
                listing.getCreatedAt(), listing.getUpdatedAt(), listing.getVersion());
    }

    private static String normalizeCode(String value) {
        if (value == null || value.isBlank()) throw new BadRequestException("Код объекта обязателен");
        return value.trim().replaceAll("\\s+", "").toUpperCase(Locale.ROOT);
    }

    private static String normalizeNullable(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }
}
