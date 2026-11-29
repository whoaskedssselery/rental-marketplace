package ru.mirea.rentalmarketplace.service;

import org.junit.jupiter.api.Test;
import ru.mirea.rentalmarketplace.domain.PriorityLevel;
import ru.mirea.rentalmarketplace.domain.RentalRequestStatus;

import java.time.LocalDate;

import static org.assertj.core.api.Assertions.assertThat;

/** Проверяет расчёт приоритета заявки. */
class PriorityCalculatorTest {
    private static final LocalDate TODAY = LocalDate.of(2026, 11, 29);
    private final PriorityCalculator calculator = new PriorityCalculator();

    @Test
    void finishedRequestsHaveNoPriority() {
        for (RentalRequestStatus status : new RentalRequestStatus[]{
                RentalRequestStatus.COMPLETED, RentalRequestStatus.CANCELLED, RentalRequestStatus.REJECTED}) {
            assertThat(calculator.calculate(status, TODAY, TODAY.plusDays(2), true, TODAY))
                    .isEqualTo(PriorityLevel.NOT_APPLICABLE);
        }
    }

    @Test
    void newRequestStartingTomorrowIsUrgent() {
        assertThat(calculator.calculate(RentalRequestStatus.NEW, TODAY.plusDays(1),
                TODAY.plusDays(3), true, TODAY)).isEqualTo(PriorityLevel.URGENT);
    }

    @Test
    void unpaidDepositRaisesPriorityByOneLevel() {
        assertThat(calculator.calculate(RentalRequestStatus.CONFIRMED, TODAY.plusDays(10),
                TODAY.plusDays(12), true, TODAY)).isEqualTo(PriorityLevel.LOW);
        assertThat(calculator.calculate(RentalRequestStatus.CONFIRMED, TODAY.plusDays(10),
                TODAY.plusDays(12), false, TODAY)).isEqualTo(PriorityLevel.NORMAL);
    }

    @Test
    void activeRentalEndingSoonIsHigh() {
        assertThat(calculator.calculate(RentalRequestStatus.ACTIVE, TODAY.minusDays(2),
                TODAY.plusDays(1), true, TODAY)).isEqualTo(PriorityLevel.HIGH);
        assertThat(calculator.calculate(RentalRequestStatus.ACTIVE, TODAY.minusDays(2),
                TODAY.plusDays(5), true, TODAY)).isEqualTo(PriorityLevel.NORMAL);
    }
}
