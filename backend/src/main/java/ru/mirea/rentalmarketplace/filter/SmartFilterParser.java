package ru.mirea.rentalmarketplace.filter;

import org.springframework.stereotype.Component;
import ru.mirea.rentalmarketplace.domain.PriorityLevel;
import ru.mirea.rentalmarketplace.domain.RentalRequestStatus;
import ru.mirea.rentalmarketplace.error.BadRequestException;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Разбирает человекочитаемый фильтр в типобезопасную модель.
 *
 * <p>Исходная строка фильтра не объединяется с SQL/JPQL. Парсер принимает только
 * известные команды, а Criteria API передаёт значения через параметры.</p>
 *
 * <p>Примеры: {@code статус:новая залог:нет цена>=5000 тег:срочно}.</p>
 */
@Component
public class SmartFilterParser {
    private static final Pattern TOKEN = Pattern.compile("\"([^\"]*)\"|(\\S+)");
    private static final Pattern PRICE = Pattern.compile(
            "^(?:цена|price)(<=|>=|=|<|>)([0-9]+(?:[.,][0-9]{1,2})?)$",
            Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);
    private static final BigDecimal MAX_PRICE = new BigDecimal("99999999.99");

    /** Разбирает строку; по умолчанию исключает архивные записи. */
    public RequestFilter parse(String source) {
        if (source == null || source.isBlank()) {
            return new RequestFilter("", null, null, null, null, null, false, List.of());
        }
        if (source.length() > 500) throw new BadRequestException("Строка фильтра слишком длинная");

        List<String> free = new ArrayList<>();
        String listing = null;
        RentalRequestStatus status = null;
        Boolean deposit = null;
        PriorityLevel priority = null;
        String tag = null;
        Boolean archived = false;
        List<RequestFilter.PriceConstraint> prices = new ArrayList<>();

        Matcher matcher = TOKEN.matcher(source.trim());
        while (matcher.find()) {
            String raw = matcher.group(1) != null ? matcher.group(1) : matcher.group(2);
            String token = raw.trim();
            if (token.isEmpty()) continue;
            String lower = token.toLowerCase(Locale.ROOT);

            Matcher priceMatcher = PRICE.matcher(lower);
            if (priceMatcher.matches()) {
                BigDecimal value = new BigDecimal(priceMatcher.group(2).replace(',', '.'));
                if (value.compareTo(MAX_PRICE) > 0) {
                    throw new BadRequestException("Значение цены слишком большое");
                }
                prices.add(new RequestFilter.PriceConstraint(operator(priceMatcher.group(1)), value));
                continue;
            }

            int colon = token.indexOf(':');
            if (colon > 0) {
                String key = lower.substring(0, colon);
                String value = stripQuotes(token.substring(colon + 1).trim());
                String normalized = value.toLowerCase(Locale.ROOT);
                switch (key) {
                    case "объект", "listing" -> listing = value;
                    case "статус", "status" -> status = status(normalized);
                    case "залог", "deposit" -> deposit = booleanValue(normalized, "залог");
                    case "приоритет", "priority" -> priority = priority(normalized);
                    case "тег", "tag" -> tag = value;
                    case "архив", "archived" -> archived = archivedValue(normalized);
                    default -> free.add(token);
                }
            } else {
                free.add(token);
            }
        }
        return new RequestFilter(String.join(" ", free), blankToNull(listing), status, deposit, priority,
                blankToNull(tag), archived, List.copyOf(prices));
    }

    private static RequestFilter.Operator operator(String value) {
        return switch (value) {
            case "<" -> RequestFilter.Operator.LT;
            case "<=" -> RequestFilter.Operator.LTE;
            case "=" -> RequestFilter.Operator.EQ;
            case ">=" -> RequestFilter.Operator.GTE;
            case ">" -> RequestFilter.Operator.GT;
            default -> throw new BadRequestException("Неизвестный оператор сравнения цены");
        };
    }

    private static RentalRequestStatus status(String value) {
        return switch (value) {
            case "новая", "new" -> RentalRequestStatus.NEW;
            case "подтверждена", "confirmed" -> RentalRequestStatus.CONFIRMED;
            case "активна", "active" -> RentalRequestStatus.ACTIVE;
            case "завершена", "completed" -> RentalRequestStatus.COMPLETED;
            case "отменена", "cancelled" -> RentalRequestStatus.CANCELLED;
            case "отклонена", "rejected" -> RentalRequestStatus.REJECTED;
            default -> throw new BadRequestException("Неизвестный статус: " + value);
        };
    }

    private static PriorityLevel priority(String value) {
        return switch (value) {
            case "не_применяется", "неприменимо", "not_applicable", "n/a" -> PriorityLevel.NOT_APPLICABLE;
            case "низкий", "low" -> PriorityLevel.LOW;
            case "обычный", "normal" -> PriorityLevel.NORMAL;
            case "высокий", "high" -> PriorityLevel.HIGH;
            case "срочный", "urgent" -> PriorityLevel.URGENT;
            default -> throw new BadRequestException("Неизвестный приоритет: " + value);
        };
    }

    private static Boolean booleanValue(String value, String field) {
        return switch (value) {
            case "да", "yes", "true", "1" -> true;
            case "нет", "no", "false", "0" -> false;
            default -> throw new BadRequestException("Поле «" + field + "» принимает да/нет");
        };
    }

    private static Boolean archivedValue(String value) {
        if (value.equals("все") || value.equals("all")) return null;
        return booleanValue(value, "архив");
    }

    private static String stripQuotes(String value) {
        return value.length() >= 2 && value.startsWith("\"") && value.endsWith("\"")
                ? value.substring(1, value.length() - 1) : value;
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }
}
