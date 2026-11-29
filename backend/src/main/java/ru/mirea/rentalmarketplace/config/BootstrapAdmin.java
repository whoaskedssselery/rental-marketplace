package ru.mirea.rentalmarketplace.config;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.CommandLineRunner;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import ru.mirea.rentalmarketplace.domain.Role;
import ru.mirea.rentalmarketplace.domain.UserAccount;
import ru.mirea.rentalmarketplace.repository.UserAccountRepository;
import ru.mirea.rentalmarketplace.security.PasswordPolicy;

import java.util.Locale;
import java.util.Set;
import java.util.UUID;

/** Создаёт первого администратора, пока войти администратором некому, и только из внешних секретов. */
@Component
public class BootstrapAdmin implements CommandLineRunner {
    private static final Logger log = LoggerFactory.getLogger(BootstrapAdmin.class);
    private final UserAccountRepository users;
    private final AppProperties properties;
    private final PasswordEncoder encoder;
    private final PasswordPolicy policy;

    public BootstrapAdmin(UserAccountRepository users, AppProperties properties,
                          PasswordEncoder encoder, PasswordPolicy policy) {
        this.users = users;
        this.properties = properties;
        this.encoder = encoder;
        this.policy = policy;
    }

    @Override
    @Transactional
    public void run(String... args) {
        // Пользователи из КР №1 не имеют BCrypt-пароля, поэтому проверяется наличие именно входящего администратора.
        if (users.existsByRolesContainingAndPasswordHashStartingWith(Role.ADMIN, "$2")) return;
        String email = properties.bootstrap().email();
        String password = properties.bootstrap().password();
        if (email == null || email.isBlank() || password == null || password.isBlank()) {
            log.warn("No administrator can sign in, but bootstrap administrator variables are not configured");
            return;
        }
        email = email.trim().toLowerCase(Locale.ROOT);
        policy.validate(password, email);
        UserAccount admin = new UserAccount(UUID.randomUUID(), email,
                properties.bootstrap().name() == null || properties.bootstrap().name().isBlank()
                        ? "System Administrator" : properties.bootstrap().name().trim(),
                encoder.encode(password), Set.of(Role.ADMIN, Role.OWNER, Role.RENTER));
        admin.setPasswordChangeRequired(true);
        users.save(admin);
        log.info("Bootstrap administrator created for {}. Temporary password is never logged.", email);
    }
}
