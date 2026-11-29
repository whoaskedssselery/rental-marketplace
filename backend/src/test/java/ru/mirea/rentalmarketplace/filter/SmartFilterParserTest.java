package ru.mirea.rentalmarketplace.filter;

import org.junit.jupiter.api.Test;
import ru.mirea.rentalmarketplace.domain.PriorityLevel;
import ru.mirea.rentalmarketplace.domain.RentalRequestStatus;
import ru.mirea.rentalmarketplace.error.BadRequestException;

import java.math.BigDecimal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Проверяет русские и английские команды умного фильтра. */
class SmartFilterParserTest {
    private final SmartFilterParser parser = new SmartFilterParser();

    @Test
    void parsesMixedSmartQuery() {
        RequestFilter result = parser.parse(
                "перфоратор объект:TOOL-01 цена>=500,50 залог:нет приоритет:срочный тег:vip");

        assertThat(result.freeText()).isEqualTo("перфоратор");
        assertThat(result.listing()).isEqualTo("TOOL-01");
        assertThat(result.status()).isNull();
        assertThat(result.depositPaid()).isFalse();
        assertThat(result.priority()).isEqualTo(PriorityLevel.URGENT);
        assertThat(result.tag()).isEqualTo("vip");
        assertThat(result.archived()).isFalse();
        assertThat(result.prices()).hasSize(1);
        assertThat(result.prices().get(0).operator()).isEqualTo(RequestFilter.Operator.GTE);
        assertThat(result.prices().get(0).value()).isEqualByComparingTo(new BigDecimal("500.50"));
    }

    @Test
    void supportsQuotedFreeTextAndStatus() {
        RequestFilter result = parser.parse("\"Иван Петров\" status:confirmed archived:all");

        assertThat(result.freeText()).isEqualTo("Иван Петров");
        assertThat(result.status()).isEqualTo(RentalRequestStatus.CONFIRMED);
        assertThat(result.archived()).isNull();
    }

    @Test
    void injectionAttemptStaysFreeText() {
        RequestFilter result = parser.parse("'; DROP TABLE rental_request; --");

        assertThat(result.freeText()).contains("DROP");
        assertThat(result.status()).isNull();
    }

    @Test
    void rejectsUnknownStatus() {
        assertThatThrownBy(() -> parser.parse("статус:неизвестно"))
                .isInstanceOf(BadRequestException.class);
    }
}
