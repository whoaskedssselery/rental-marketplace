package ru.mirea.rentalmarketplace.service;

import jakarta.validation.ConstraintViolation;
import jakarta.validation.Validator;
import org.apache.commons.csv.CSVFormat;
import org.apache.commons.csv.CSVParser;
import org.apache.commons.csv.CSVPrinter;
import org.apache.commons.csv.CSVRecord;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.interceptor.TransactionAspectSupport;
import org.springframework.web.multipart.MultipartFile;
import ru.mirea.rentalmarketplace.config.AppProperties;
import ru.mirea.rentalmarketplace.domain.RentalListing;
import ru.mirea.rentalmarketplace.domain.RentalRequest;
import ru.mirea.rentalmarketplace.domain.RentalRequestStatus;
import ru.mirea.rentalmarketplace.domain.UserAccount;
import ru.mirea.rentalmarketplace.dto.ImportDtos.ImportMode;
import ru.mirea.rentalmarketplace.dto.ImportDtos.ImportPreview;
import ru.mirea.rentalmarketplace.dto.ImportDtos.ImportResult;
import ru.mirea.rentalmarketplace.dto.ImportDtos.RowIssue;
import ru.mirea.rentalmarketplace.dto.RequestDtos.RequestResponse;
import ru.mirea.rentalmarketplace.dto.RequestDtos.RequestUpsert;
import ru.mirea.rentalmarketplace.error.BadRequestException;
import ru.mirea.rentalmarketplace.filter.RequestFilter;
import ru.mirea.rentalmarketplace.filter.RequestSpecifications;
import ru.mirea.rentalmarketplace.filter.SmartFilterParser;
import ru.mirea.rentalmarketplace.repository.RentalListingRepository;
import ru.mirea.rentalmarketplace.repository.RentalRequestRepository;
import ru.mirea.rentalmarketplace.repository.UserAccountRepository;
import ru.mirea.rentalmarketplace.security.CurrentUserService;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.io.OutputStreamWriter;
import java.io.Reader;
import java.io.Writer;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Защищённый CSV import/export заявок.
 *
 * <p>Предварительная проверка отделена от импорта: ошибки видны до записи в базу.
 * При экспорте нейтрализуются значения, которые Excel может воспринять как формулы.</p>
 */
@Service
public class CsvRequestService {
    private static final String[] HEADERS = {
            "requestNumber", "listingCode", "renterEmail", "startDate", "endDate",
            "status", "depositPaid", "pickupLocation", "renterComment", "tags"
    };

    private final RentalRequestRepository requests;
    private final RentalListingRepository listings;
    private final UserAccountRepository users;
    private final RentalRequestService requestService;
    private final CurrentUserService currentUser;
    private final SmartFilterParser parser;
    private final RequestMapper mapper;
    private final Validator validator;
    private final AppProperties properties;
    private final AuditService audit;

    public CsvRequestService(RentalRequestRepository requests, RentalListingRepository listings,
                             UserAccountRepository users, RentalRequestService requestService,
                             CurrentUserService currentUser, SmartFilterParser parser,
                             RequestMapper mapper, Validator validator,
                             AppProperties properties, AuditService audit) {
        this.requests = requests;
        this.listings = listings;
        this.users = users;
        this.requestService = requestService;
        this.currentUser = currentUser;
        this.parser = parser;
        this.mapper = mapper;
        this.validator = validator;
        this.properties = properties;
        this.audit = audit;
    }

    /**
     * Проверяет CSV без записи в базу: строки проходят те же правила, что и при импорте,
     * после чего транзакция откатывается.
     */
    @Transactional
    public ImportPreview preview(MultipartFile file, ImportMode mode) {
        Outcome outcome = process(file, mode == null ? ImportMode.CREATE_ONLY : mode);
        TransactionAspectSupport.currentTransactionStatus().setRollbackOnly();
        int valid = outcome.created() + outcome.updated();
        return new ImportPreview(outcome.totalRows(), valid, outcome.totalRows() - valid, outcome.issues());
    }

    /** Применяет только валидные строки и возвращает детальный итог. */
    @Transactional
    public ImportResult apply(MultipartFile file, ImportMode mode) {
        ImportMode effectiveMode = mode == null ? ImportMode.CREATE_ONLY : mode;
        Outcome outcome = process(file, effectiveMode);
        int skipped = outcome.totalRows() - outcome.created() - outcome.updated();
        audit.record("REQUEST_CSV_IMPORTED", "RENTAL_REQUEST", null, "Импортирован CSV с заявками",
                Map.of("created", outcome.created(), "updated", outcome.updated(),
                        "skipped", skipped, "mode", effectiveMode.name()));
        return new ImportResult(outcome.totalRows(), outcome.created(), outcome.updated(), skipped, outcome.issues());
    }

    private Outcome process(MultipartFile file, ImportMode mode) {
        ParsedFile parsed = parse(file, mode);
        UserAccount actor = currentUser.requireEntity();
        int created = 0;
        int updated = 0;
        List<RowIssue> issues = new ArrayList<>(parsed.issues());
        for (ParsedRow row : parsed.rows()) {
            try {
                RentalRequest existing = requests.findByRequestNumberIgnoreCase(row.request().requestNumber())
                        .orElse(null);
                requestService.upsertFromImport(existing, row.request(), actor);
                if (existing == null) created++; else updated++;
            } catch (RuntimeException ex) {
                issues.add(new RowIssue(row.rowNumber(), "row", safeMessage(ex)));
            }
        }
        return new Outcome(parsed.totalRows(), created, updated, List.copyOf(issues));
    }

    /** Экспортирует текущую выборку постранично, не загружая весь набор в память. */
    @Transactional(readOnly = true)
    public void export(String query, OutputStream output) throws IOException {
        output.write("\ufeff".getBytes(StandardCharsets.UTF_8));
        RequestFilter filter = parser.parse(query);
        try (Writer writer = new OutputStreamWriter(output, StandardCharsets.UTF_8);
             CSVPrinter printer = new CSVPrinter(writer, CSVFormat.DEFAULT.builder().setHeader(exportHeaders()).get())) {
            int page = 0;
            while (true) {
                var result = requests.findAll(RequestSpecifications.from(filter),
                        PageRequest.of(page, 500, Sort.by("createdAt").ascending().and(Sort.by("requestNumber").ascending())));
                for (RentalRequest entity : result.getContent()) {
                    RequestResponse dto = mapper.toResponse(entity);
                    printer.printRecord(
                            safeCell(dto.requestNumber()), safeCell(dto.listingCode()),
                            safeCell(entity.getRenter().getEmail()), dto.startDate(), dto.endDate(),
                            dto.status(), dto.depositPaid(), safeCell(dto.pickupLocation()),
                            safeCell(dto.renterComment()), safeCell(String.join("|", dto.tags())), dto.totalPrice());
                }
                if (result.isLast()) break;
                page++;
            }
            printer.flush();
        }
        audit.record("REQUEST_CSV_EXPORTED", "RENTAL_REQUEST", null, "Экспортирована выборка заявок",
                Map.of("query", query == null ? "" : query));
    }

    private ParsedFile parse(MultipartFile file, ImportMode mode) {
        if (file == null || file.isEmpty()) throw new BadRequestException("Выберите непустой CSV-файл");
        List<ParsedRow> validRows = new ArrayList<>();
        List<RowIssue> issues = new ArrayList<>();
        Set<String> numbersInFile = new LinkedHashSet<>();
        int total = 0;
        CSVFormat format = CSVFormat.DEFAULT.builder()
                .setHeader()
                .setSkipHeaderRecord(true)
                .setIgnoreEmptyLines(true)
                .setTrim(true)
                .get();
        try (Reader reader = new BufferedReader(new InputStreamReader(file.getInputStream(), StandardCharsets.UTF_8));
             CSVParser csv = CSVParser.parse(skipBom(reader), format)) {
            validateHeaders(csv.getHeaderMap());
            for (CSVRecord record : csv) {
                total++;
                long rowNumber = record.getRecordNumber() + 1;
                if (total > properties.importLimits().maxRows()) {
                    throw new BadRequestException("CSV содержит больше " + properties.importLimits().maxRows() + " строк");
                }
                try {
                    ParsedRow row = toRow(record, rowNumber);
                    Set<ConstraintViolation<RequestUpsert>> violations = validator.validate(row.request());
                    if (!violations.isEmpty()) {
                        for (ConstraintViolation<RequestUpsert> violation : violations) {
                            issues.add(new RowIssue(rowNumber, violation.getPropertyPath().toString(), violation.getMessage()));
                        }
                        continue;
                    }
                    String key = row.request().requestNumber().toLowerCase(Locale.ROOT);
                    if (!numbersInFile.add(key)) {
                        issues.add(new RowIssue(rowNumber, "requestNumber", "Дубликат requestNumber внутри файла"));
                        continue;
                    }
                    if (mode == ImportMode.CREATE_ONLY
                            && requests.existsByRequestNumberIgnoreCase(row.request().requestNumber())) {
                        issues.add(new RowIssue(rowNumber, "requestNumber", "Запись уже существует"));
                        continue;
                    }
                    validRows.add(row);
                } catch (RuntimeException ex) {
                    issues.add(new RowIssue(rowNumber, "row", safeMessage(ex)));
                }
            }
        } catch (IOException ex) {
            throw new BadRequestException("Не удалось прочитать CSV в UTF-8");
        } catch (IllegalArgumentException ex) {
            throw new BadRequestException("Некорректная структура CSV: " + ex.getMessage());
        }
        return new ParsedFile(total, List.copyOf(validRows), List.copyOf(issues));
    }

    private static Reader skipBom(Reader reader) throws IOException {
        reader.mark(1);
        if (reader.read() != '\ufeff') reader.reset();
        return reader;
    }

    private ParsedRow toRow(CSVRecord record, long rowNumber) {
        String number = required(record, "requestNumber");
        String listingCode = required(record, "listingCode");
        RentalListing listing = listings.findByCodeIgnoreCase(listingCode)
                .orElseThrow(() -> new BadRequestException("Объект не найден: " + listingCode));
        if (!listing.isActive()) throw new BadRequestException("Объект отключён: " + listingCode);
        String renterEmail = required(record, "renterEmail");
        UserAccount renter = users.findByEmailIgnoreCase(renterEmail)
                .orElseThrow(() -> new BadRequestException("Арендатор не найден: " + renterEmail));
        RequestUpsert request = new RequestUpsert(
                number,
                listing.getId(),
                renter.getId(),
                parseDate(required(record, "startDate"), "startDate"),
                parseDate(required(record, "endDate"), "endDate"),
                parseStatus(required(record, "status")),
                parseBoolean(nullable(record, "depositPaid")),
                nullable(record, "pickupLocation"),
                nullable(record, "renterComment"),
                parseTags(nullable(record, "tags")),
                null,
                record.isMapped("totalPrice") && nullable(record, "totalPrice") != null
                        ? new BigDecimal(nullable(record, "totalPrice")) : null);
        return new ParsedRow(rowNumber, request);
    }

    private static String[] exportHeaders() {
        String[] result = Arrays.copyOf(HEADERS, HEADERS.length + 1);
        result[HEADERS.length] = "totalPrice";
        return result;
    }

    private static void validateHeaders(Map<String, Integer> actual) {
        for (String header : HEADERS) {
            if (!actual.containsKey(header)) throw new BadRequestException("Отсутствует колонка: " + header);
        }
    }

    private static String required(CSVRecord record, String field) {
        String value = nullable(record, field);
        if (value == null) throw new BadRequestException("Не заполнено поле " + field);
        return value;
    }

    private static String nullable(CSVRecord record, String field) {
        String value = record.get(field);
        if (value == null) return null;
        value = value.replace("\ufeff", "").trim();
        return value.isEmpty() ? null : value;
    }

    private static LocalDate parseDate(String value, String field) {
        try {
            return LocalDate.parse(value);
        } catch (DateTimeParseException ex) {
            throw new BadRequestException("Поле " + field + " должно иметь формат YYYY-MM-DD");
        }
    }

    private static boolean parseBoolean(String value) {
        if (value == null) return false;
        return switch (value.toLowerCase(Locale.ROOT)) {
            case "true", "1", "yes", "да" -> true;
            case "false", "0", "no", "нет" -> false;
            default -> throw new BadRequestException("depositPaid принимает true/false или да/нет");
        };
    }

    private static RentalRequestStatus parseStatus(String value) {
        String normalized = value.toLowerCase(Locale.ROOT).replace('-', '_').replace(' ', '_');
        return switch (normalized) {
            case "new", "новая" -> RentalRequestStatus.NEW;
            case "confirmed", "подтверждена" -> RentalRequestStatus.CONFIRMED;
            case "active", "активна" -> RentalRequestStatus.ACTIVE;
            case "completed", "завершена" -> RentalRequestStatus.COMPLETED;
            case "cancelled", "отменена" -> RentalRequestStatus.CANCELLED;
            case "rejected", "отклонена" -> RentalRequestStatus.REJECTED;
            default -> throw new BadRequestException("Неизвестный status: " + value);
        };
    }

    private static Set<String> parseTags(String value) {
        if (value == null) return Set.of();
        LinkedHashSet<String> tags = new LinkedHashSet<>();
        Arrays.stream(value.split("\\|")).map(String::trim).filter(v -> !v.isEmpty())
                .map(v -> v.toLowerCase(Locale.ROOT)).forEach(tags::add);
        return tags;
    }

    private static String safeCell(Object value) {
        if (value == null) return "";
        String cell = String.valueOf(value);
        if (!cell.isEmpty() && "=+-@\t\r".indexOf(cell.charAt(0)) >= 0) return "'" + cell;
        return cell;
    }

    private static String safeMessage(RuntimeException ex) {
        String message = ex.getMessage();
        return message == null || message.isBlank() ? "Некорректная строка" : message;
    }

    private record Outcome(int totalRows, int created, int updated, List<RowIssue> issues) { }

    private record ParsedRow(long rowNumber, RequestUpsert request) { }

    private record ParsedFile(int totalRows, List<ParsedRow> rows, List<RowIssue> issues) { }
}
