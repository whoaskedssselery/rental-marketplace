package ru.mirea.rentalmarketplace.service;

import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import ru.mirea.rentalmarketplace.domain.Role;
import ru.mirea.rentalmarketplace.domain.UserAccount;
import ru.mirea.rentalmarketplace.domain.VerificationCode;
import ru.mirea.rentalmarketplace.dto.AuthDtos.CodeChallenge;
import ru.mirea.rentalmarketplace.dto.AuthDtos.RegisterRequest;
import ru.mirea.rentalmarketplace.dto.AuthDtos.VerifyCodeRequest;
import ru.mirea.rentalmarketplace.error.BadRequestException;
import ru.mirea.rentalmarketplace.error.ConflictException;
import ru.mirea.rentalmarketplace.repository.UserAccountRepository;
import ru.mirea.rentalmarketplace.security.PasswordPolicy;

import java.util.Locale;
import java.util.Set;
import java.util.UUID;

/** Самостоятельная регистрация арендатора с подтверждением email. */
@Service
public class RegistrationService {
    private final UserAccountRepository users;
    private final PasswordEncoder encoder;
    private final PasswordPolicy policy;
    private final VerificationService verification;
    private final AuditService audit;

    public RegistrationService(UserAccountRepository users, PasswordEncoder encoder, PasswordPolicy policy,
                               VerificationService verification, AuditService audit) {
        this.users = users;
        this.encoder = encoder;
        this.policy = policy;
        this.verification = verification;
        this.audit = audit;
    }

    /** Создаёт отключённую учётную запись и отправляет код подтверждения. */
    @Transactional
    public CodeChallenge register(RegisterRequest request) {
        if (!verification.enabled()) {
            throw new BadRequestException("Регистрация отключена: на сервере не настроена отправка писем");
        }
        String email = request.email().trim().toLowerCase(Locale.ROOT);
        policy.validate(request.password(), email);

        UserAccount user = users.findByEmailIgnoreCase(email).orElse(null);
        if (user == null) {
            // Роль всегда минимальная: повысить её может только администратор.
            user = new UserAccount(UUID.randomUUID(), email, request.displayName().trim(),
                    encoder.encode(request.password()), Set.of(Role.RENTER));
        } else if (verification.awaitsRegistration(user)) {
            user.setDisplayName(request.displayName().trim());
            user.setPasswordHash(encoder.encode(request.password()));
        } else {
            throw new ConflictException("Пользователь с таким email уже существует");
        }
        user.setEnabled(false);
        user.setPasswordChangeRequired(false);
        UserAccount saved = users.saveAndFlush(user);
        return verification.send(saved, VerificationCode.Purpose.REGISTRATION);
    }

    /** Включает учётную запись после ввода кода из письма. */
    @Transactional(noRollbackFor = BadRequestException.class)
    public void confirm(VerifyCodeRequest request) {
        UserAccount user = verification.verify(request.challengeId(), request.code(),
                VerificationCode.Purpose.REGISTRATION);
        user.setEnabled(true);
        audit.record("USER_REGISTERED", "USER", user.getId(), "Подтверждена регистрация " + user.getEmail(),
                java.util.Map.of());
    }
}
