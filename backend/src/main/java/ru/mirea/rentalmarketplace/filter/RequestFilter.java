package ru.mirea.rentalmarketplace.filter;

import ru.mirea.rentalmarketplace.domain.PriorityLevel;
import ru.mirea.rentalmarketplace.domain.RentalRequestStatus;

import java.math.BigDecimal;
import java.util.List;

/** Результат безопасного разбора строки умного фильтра. */
public record RequestFilter(
        String freeText,
        String listing,
        RentalRequestStatus status,
        Boolean depositPaid,
        PriorityLevel priority,
        String tag,
        Boolean archived,
        List<PriceConstraint> prices) {

    public enum Operator { LT, LTE, EQ, GTE, GT }

    public record PriceConstraint(Operator operator, BigDecimal value) { }
}
