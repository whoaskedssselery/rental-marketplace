package ru.mirea.rentalmarketplace.service;

import org.springframework.stereotype.Component;
import ru.mirea.rentalmarketplace.domain.PriorityLevel;
import ru.mirea.rentalmarketplace.domain.RentalRequestStatus;

import java.time.LocalDate;
import java.time.temporal.ChronoUnit;

/**
 * Единообразно рассчитывает приоритет обработки заявки для всех клиентов.
 *
 * <p>Правила:
 * завершённые, отменённые и отклонённые заявки не имеют приоритета; активная аренда
 * получает HIGH, если возврат уже сегодня или завтра, иначе NORMAL; для новых и
 * подтверждённых заявок приоритет зависит от числа дней до начала аренды
 * (до 1 дня — URGENT, до 3 — HIGH, до 7 — NORMAL, позже — LOW), а отсутствие залога
 * повышает приоритет на одну ступень.</p>
 */
@Component
public class PriorityCalculator {

    public PriorityLevel calculate(RentalRequestStatus status, LocalDate startDate, LocalDate endDate,
                                   boolean depositPaid, LocalDate today) {
        if (status == RentalRequestStatus.COMPLETED
                || status == RentalRequestStatus.CANCELLED
                || status == RentalRequestStatus.REJECTED) {
            return PriorityLevel.NOT_APPLICABLE;
        }
        if (status == RentalRequestStatus.ACTIVE) {
            long daysToReturn = ChronoUnit.DAYS.between(today, endDate);
            return daysToReturn <= 1 ? PriorityLevel.HIGH : PriorityLevel.NORMAL;
        }
        long daysToStart = ChronoUnit.DAYS.between(today, startDate);
        PriorityLevel base;
        if (daysToStart <= 1) base = PriorityLevel.URGENT;
        else if (daysToStart <= 3) base = PriorityLevel.HIGH;
        else if (daysToStart <= 7) base = PriorityLevel.NORMAL;
        else base = PriorityLevel.LOW;
        return depositPaid ? base : raise(base);
    }

    private static PriorityLevel raise(PriorityLevel level) {
        return switch (level) {
            case LOW -> PriorityLevel.NORMAL;
            case NORMAL -> PriorityLevel.HIGH;
            case HIGH, URGENT -> PriorityLevel.URGENT;
            case NOT_APPLICABLE -> PriorityLevel.NOT_APPLICABLE;
        };
    }
}
