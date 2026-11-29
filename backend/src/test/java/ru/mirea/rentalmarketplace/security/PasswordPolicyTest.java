package ru.mirea.rentalmarketplace.security;

import org.junit.jupiter.api.Test;
import ru.mirea.rentalmarketplace.error.BadRequestException;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Проверяет минимальную серверную политику паролей. */
class PasswordPolicyTest {
    private final PasswordPolicy policy = new PasswordPolicy();

    @Test
    void acceptsStrongPassword() {
        assertThatCode(() -> policy.validate("Correct-Horse-2026!", "owner@example.org"))
                .doesNotThrowAnyException();
    }

    @Test
    void rejectsPasswordContainingLogin() {
        assertThatThrownBy(() -> policy.validate("Owner-Strong-2026!", "owner@example.org"))
                .isInstanceOf(BadRequestException.class);
    }
}
