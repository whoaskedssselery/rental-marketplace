package ru.mirea.rentalmarketplace.service;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import ru.mirea.rentalmarketplace.config.AppProperties;
import ru.mirea.rentalmarketplace.domain.RentalListing;
import ru.mirea.rentalmarketplace.domain.RentalRequest;
import ru.mirea.rentalmarketplace.domain.RentalRequestStatus;
import ru.mirea.rentalmarketplace.domain.UserAccount;
import ru.mirea.rentalmarketplace.dto.RequestDtos.BulkAction;
import ru.mirea.rentalmarketplace.dto.RequestDtos.BulkFailure;
import ru.mirea.rentalmarketplace.dto.RequestDtos.BulkRequest;
import ru.mirea.rentalmarketplace.dto.RequestDtos.BulkResult;
import ru.mirea.rentalmarketplace.dto.RequestDtos.RequestResponse;
import ru.mirea.rentalmarketplace.dto.RequestDtos.RequestUpsert;
import ru.mirea.rentalmarketplace.error.BadRequestException;
import ru.mirea.rentalmarketplace.error.ConflictException;
import ru.mirea.rentalmarketplace.error.NotFoundException;
import ru.mirea.rentalmarketplace.filter.RequestFilter;
import ru.mirea.rentalmarketplace.filter.RequestSpecifications;
import ru.mirea.rentalmarketplace.filter.SmartFilterParser;
import ru.mirea.rentalmarketplace.repository.RentalListingRepository;
import ru.mirea.rentalmarketplace.repository.RentalRequestRepository;
import ru.mirea.rentalmarketplace.repository.UserAccountRepository;
import ru.mirea.rentalmarketplace.security.CurrentUserService;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/** Основной прикладной сервис заявок на аренду. */
@Service
public class RentalRequestService {
    private static final UUID NO_ID = new UUID(0L, 0L);
    private static final BigDecimal MAX_TOTAL = new BigDecimal("99999999.99");
    private static final Set<RentalRequestStatus> BLOCKING =
            EnumSet.of(RentalRequestStatus.NEW, RentalRequestStatus.CONFIRMED, RentalRequestStatus.ACTIVE);

    private static final Map<RentalRequestStatus, Set<RentalRequestStatus>> TRANSITIONS = Map.of(
            RentalRequestStatus.NEW, EnumSet.of(RentalRequestStatus.CONFIRMED,
                    RentalRequestStatus.REJECTED, RentalRequestStatus.CANCELLED),
            RentalRequestStatus.CONFIRMED, EnumSet.of(RentalRequestStatus.ACTIVE, RentalRequestStatus.CANCELLED),
            RentalRequestStatus.ACTIVE, EnumSet.of(RentalRequestStatus.COMPLETED),
            RentalRequestStatus.COMPLETED, EnumSet.noneOf(RentalRequestStatus.class),
            RentalRequestStatus.CANCELLED, EnumSet.noneOf(RentalRequestStatus.class),
            RentalRequestStatus.REJECTED, EnumSet.noneOf(RentalRequestStatus.class));

    private final RentalRequestRepository requests;
    private final RentalListingRepository listings;
    private final UserAccountRepository users;
    private final CurrentUserService currentUser;
    private final SmartFilterParser parser;
    private final RequestMapper mapper;
    private final PriorityCalculator priorityCalculator;
    private final AuditService audit;
    private final AppProperties properties;

    public RentalRequestService(RentalRequestRepository requests, RentalListingRepository listings,
                                UserAccountRepository users, CurrentUserService currentUser,
                                SmartFilterParser parser, RequestMapper mapper,
                                PriorityCalculator priorityCalculator, AuditService audit,
                                AppProperties properties) {
        this.requests = requests;
        this.listings = listings;
        this.users = users;
        this.currentUser = currentUser;
        this.parser = parser;
        this.mapper = mapper;
        this.priorityCalculator = priorityCalculator;
        this.audit = audit;
        this.properties = properties;
    }

    /** Выполняет безопасный умный поиск с пагинацией. */
    @Transactional(readOnly = true)
    public Page<RequestResponse> search(String query, Pageable pageable) {
        RequestFilter filter = parser.parse(query);
        return requests.findAll(RequestSpecifications.from(filter), pageable).map(mapper::toResponse);
    }

    /** Возвращает одну заявку независимо от архивного статуса. */
    @Transactional(readOnly = true)
    public RequestResponse get(UUID id) {
        return mapper.toResponse(require(id));
    }

    /** Создаёт заявку; стоимость и приоритет рассчитываются на сервере. */
    @Transactional
    public RequestResponse create(RequestUpsert request) {
        UserAccount actor = currentUser.requireEntity();
        RentalListing listing = resolveListing(request.listingId());
        UserAccount renter = resolveRenter(request.renterId(), actor);
        String number = resolveNumber(request.requestNumber(), null);
        RentalRequest entity = new RentalRequest(UUID.randomUUID(), number, listing, renter, actor);
        apply(entity, request, listing, renter, actor);
        RentalRequest saved = requests.saveAndFlush(entity);
        audit.record("REQUEST_CREATED", "RENTAL_REQUEST", saved.getId(),
                "Создана заявка " + saved.getRequestNumber(), Map.of());
        return mapper.toResponse(saved);
    }

    /** Изменяет заявку только при совпадении optimistic version. */
    @Transactional
    public RequestResponse update(UUID id, RequestUpsert request) {
        RentalRequest entity = require(id);
        verifyVersion(request.version(), entity.getVersion());
        UserAccount actor = currentUser.requireEntity();
        RentalListing listing = resolveListing(request.listingId());
        UserAccount renter = request.renterId() == null ? entity.getRenter() : resolveRenter(request.renterId(), actor);

        boolean schedulingChanged = !entity.getListing().getId().equals(listing.getId())
                || !entity.getStartDate().equals(request.startDate())
                || !entity.getEndDate().equals(request.endDate());
        if (schedulingChanged && entity.getStatus() != RentalRequestStatus.NEW) {
            throw new BadRequestException("Объект и даты можно менять только у новой заявки");
        }
        if (request.requestNumber() != null && !request.requestNumber().isBlank()) {
            entity.setRequestNumber(resolveNumber(request.requestNumber(), id));
        }
        verifyTransition(entity.getStatus(), request.status());
        apply(entity, request, listing, renter, actor);
        requests.saveAndFlush(entity);
        audit.record("REQUEST_UPDATED", "RENTAL_REQUEST", id,
                "Изменена заявка " + entity.getRequestNumber(), Map.of("version", entity.getVersion()));
        return mapper.toResponse(entity);
    }

    /** Архивирует заявку вместо физического удаления. */
    @Transactional
    public RequestResponse archive(UUID id) {
        RentalRequest entity = require(id);
        archiveInternal(entity, currentUser.requireEntity());
        requests.flush();
        audit.record("REQUEST_ARCHIVED", "RENTAL_REQUEST", id,
                "Заявка " + entity.getRequestNumber() + " перемещена в архив", Map.of());
        return mapper.toResponse(entity);
    }

    /** Возвращает заявку из архива, если даты не заняты другой заявкой. */
    @Transactional
    public RequestResponse restore(UUID id) {
        RentalRequest entity = require(id);
        restoreInternal(entity, currentUser.requireEntity());
        requests.flush();
        audit.record("REQUEST_RESTORED", "RENTAL_REQUEST", id,
                "Заявка " + entity.getRequestNumber() + " восстановлена из архива", Map.of());
        return mapper.toResponse(entity);
    }

    /** Безвозвратно удаляет запись только при включённом feature flag и явном подтверждении. */
    @Transactional
    public void permanentDelete(UUID id, String confirmation) {
        if (!properties.permanentDeleteEnabled()) {
            throw new BadRequestException("Безвозвратное удаление отключено конфигурацией сервера");
        }
        if (!"PERMANENTLY_DELETE".equals(confirmation)) {
            throw new BadRequestException("Для удаления требуется заголовок X-Confirm-Delete: PERMANENTLY_DELETE");
        }
        RentalRequest entity = require(id);
        if (!entity.isArchived()) {
            throw new BadRequestException("Окончательно удалить можно только архивную заявку");
        }
        String number = entity.getRequestNumber();
        requests.delete(entity);
        audit.record("REQUEST_PERMANENTLY_DELETED", "RENTAL_REQUEST", id,
                "Безвозвратно удалена заявка " + number, Map.of());
    }

    /** Выполняет ограниченную массовую операцию и сообщает ошибки отдельных UUID. */
    @Transactional
    public BulkResult bulk(BulkRequest request) {
        validateBulkRequest(request);
        UserAccount actor = currentUser.requireEntity();
        int succeeded = 0;
        List<BulkFailure> failures = new ArrayList<>();
        for (UUID id : request.ids()) {
            RentalRequest entity = requests.findById(id).orElse(null);
            if (entity == null) {
                failures.add(new BulkFailure(id, "Заявка не найдена"));
                continue;
            }
            try {
                applyBulk(entity, request, actor);
                requests.flush();
                succeeded++;
            } catch (RuntimeException ex) {
                failures.add(new BulkFailure(id, ex.getMessage()));
            }
        }
        audit.record("REQUEST_BULK_" + request.action().name(), "RENTAL_REQUEST", null,
                "Выполнена массовая операция",
                Map.of("requested", request.ids().size(), "succeeded", succeeded));
        return new BulkResult(request.ids().size(), succeeded, failures);
    }

    /** Используется CSV-сервисом внутри транзакции без дублирования правил. */
    RentalRequest upsertFromImport(RentalRequest existing, RequestUpsert request, UserAccount actor) {
        RentalListing listing = resolveListing(request.listingId());
        UserAccount renter = resolveRenter(request.renterId(), actor);
        if (existing == null) {
            String number = resolveNumber(request.requestNumber(), null);
            RentalRequest created = new RentalRequest(UUID.randomUUID(), number, listing, renter, actor);
            apply(created, request, listing, renter, actor);
            return requests.saveAndFlush(created);
        }
        verifyTransition(existing.getStatus(), request.status());
        apply(existing, request, listing, renter, actor);
        return requests.saveAndFlush(existing);
    }

    private void apply(RentalRequest entity, RequestUpsert request, RentalListing listing,
                       UserAccount renter, UserAccount actor) {
        LocalDate start = request.startDate();
        LocalDate end = request.endDate();
        if (!end.isAfter(start)) {
            throw new BadRequestException("Дата окончания должна быть позже даты начала");
        }
        int days = (int) ChronoUnit.DAYS.between(start, end);
        BigDecimal total = request.totalPrice();
        if (total == null) {
            boolean sameRental = entity.getListing() != null
                    && listing.getId().equals(entity.getListing().getId())
                    && start.equals(entity.getStartDate()) && end.equals(entity.getEndDate());
            total = sameRental && entity.getTotalPrice() != null ? entity.getTotalPrice()
                    : listing.getPricePerDay().multiply(BigDecimal.valueOf(days));
        }
        if (total.compareTo(new BigDecimal("0.01")) < 0 || total.compareTo(MAX_TOTAL) > 0
                || total.stripTrailingZeros().scale() > 2) {
            throw new BadRequestException("Сумма от 0,01 до 99 999 999,99, не более двух знаков после запятой");
        }
        if (BLOCKING.contains(request.status()) && !entity.isArchived()
                && requests.existsOverlapping(listing.getId(), start, end, BLOCKING,
                entity.getId() == null ? NO_ID : entity.getId())) {
            throw new ConflictException("Объект уже занят на выбранные даты");
        }
        entity.setListing(listing);
        entity.setRenter(renter);
        entity.setStartDate(start);
        entity.setEndDate(end);
        entity.setRentalDays(days);
        entity.setTotalPrice(total);
        entity.setStatus(request.status());
        entity.setDepositPaid(request.depositPaid());
        entity.setPickupLocation(normalizeNullable(request.pickupLocation()));
        entity.setRenterComment(normalizeNullable(request.renterComment()));
        entity.setTags(normalizeTags(request.tags()));
        entity.setPriorityLevel(priorityCalculator.calculate(
                request.status(), start, end, request.depositPaid(), LocalDate.now()));
        entity.setUpdatedBy(actor);
    }

    private void applyBulk(RentalRequest entity, BulkRequest request, UserAccount actor) {
        switch (request.action()) {
            case ARCHIVE -> archiveInternal(entity, actor);
            case RESTORE -> restoreInternal(entity, actor);
            case SET_STATUS -> {
                verifyTransition(entity.getStatus(), request.status());
                entity.setStatus(request.status());
                entity.setPriorityLevel(priorityCalculator.calculate(entity.getStatus(), entity.getStartDate(),
                        entity.getEndDate(), entity.isDepositPaid(), LocalDate.now()));
                entity.setUpdatedBy(actor);
            }
            case ADD_TAG -> {
                Set<String> tags = new LinkedHashSet<>(entity.getTags());
                tags.add(normalizeTag(request.tag()));
                entity.setTags(tags);
                entity.setUpdatedBy(actor);
            }
            case REMOVE_TAG -> {
                Set<String> tags = new LinkedHashSet<>(entity.getTags());
                tags.remove(normalizeTag(request.tag()));
                entity.setTags(tags);
                entity.setUpdatedBy(actor);
            }
        }
    }

    private static void validateBulkRequest(BulkRequest request) {
        if (request.action() == BulkAction.SET_STATUS && request.status() == null) {
            throw new BadRequestException("Для SET_STATUS требуется status");
        }
        if ((request.action() == BulkAction.ADD_TAG || request.action() == BulkAction.REMOVE_TAG)
                && (request.tag() == null || request.tag().isBlank())) {
            throw new BadRequestException("Для операции с тегом требуется tag");
        }
    }

    private static void archiveInternal(RentalRequest entity, UserAccount actor) {
        entity.setArchived(true);
        entity.setArchivedAt(Instant.now());
        entity.setArchivedBy(actor);
        entity.setUpdatedBy(actor);
    }

    private void restoreInternal(RentalRequest entity, UserAccount actor) {
        if (BLOCKING.contains(entity.getStatus())
                && requests.existsOverlapping(entity.getListing().getId(), entity.getStartDate(),
                entity.getEndDate(), BLOCKING, entity.getId())) {
            throw new ConflictException("Нельзя восстановить: даты уже заняты другой заявкой");
        }
        entity.setArchived(false);
        entity.setArchivedAt(null);
        entity.setArchivedBy(null);
        entity.setUpdatedBy(actor);
    }

    private static void verifyTransition(RentalRequestStatus from, RentalRequestStatus to) {
        if (from == to) return;
        if (!TRANSITIONS.get(from).contains(to)) {
            throw new BadRequestException("Недопустимый переход статуса: " + from + " → " + to);
        }
    }

    private RentalRequest require(UUID id) {
        return requests.findById(id).orElseThrow(() -> new NotFoundException("Заявка не найдена"));
    }

    private RentalListing resolveListing(UUID id) {
        RentalListing listing = listings.findById(id)
                .orElseThrow(() -> new BadRequestException("Объект аренды не найден"));
        if (!listing.isActive()) throw new BadRequestException("Нельзя оформить заявку на отключённый объект");
        return listing;
    }

    private UserAccount resolveRenter(UUID renterId, UserAccount actor) {
        if (renterId == null) return actor;
        UserAccount renter = users.findById(renterId)
                .orElseThrow(() -> new BadRequestException("Арендатор не найден"));
        if (!renter.isEnabled()) throw new BadRequestException("Учётная запись арендатора отключена");
        return renter;
    }

    private String resolveNumber(String requested, UUID currentId) {
        String normalized = normalizeNullable(requested);
        if (normalized == null) {
            String generated;
            do {
                generated = "REQ-" + LocalDate.now().getYear() + "-"
                        + UUID.randomUUID().toString().substring(0, 8).toUpperCase(Locale.ROOT);
            } while (requests.existsByRequestNumberIgnoreCase(generated));
            return generated;
        }
        boolean exists = currentId == null
                ? requests.existsByRequestNumberIgnoreCase(normalized)
                : requests.existsByRequestNumberIgnoreCaseAndIdNot(normalized, currentId);
        if (exists) throw new ConflictException("Номер заявки уже используется");
        return normalized;
    }

    private static void verifyVersion(Long requested, long actual) {
        if (requested == null) throw new BadRequestException("Для изменения требуется поле version");
        if (requested != actual) {
            throw new ConflictException("Заявка уже изменена. Обновите данные и повторите операцию");
        }
    }

    private static Set<String> normalizeTags(Set<String> tags) {
        if (tags == null) return Set.of();
        LinkedHashSet<String> result = new LinkedHashSet<>();
        for (String tag : tags) result.add(normalizeTag(tag));
        if (result.size() > 20) throw new BadRequestException("Допустимо не более 20 тегов");
        return result;
    }

    private static String normalizeTag(String value) {
        if (value == null || value.trim().isEmpty()) throw new BadRequestException("Тег не может быть пустым");
        String normalized = value.trim().replaceAll("\\s+", " ").toLowerCase(Locale.ROOT);
        if (normalized.length() > 50) throw new BadRequestException("Тег длиннее 50 символов");
        return normalized;
    }

    private static String normalizeNullable(String value) {
        return value == null || value.trim().isEmpty() ? null : value.trim().replaceAll("\\s+", " ");
    }
}
