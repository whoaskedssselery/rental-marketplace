package ru.mirea.rentalmarketplace.service;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.mail.MailException;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import ru.mirea.rentalmarketplace.domain.UserAccount;
import ru.mirea.rentalmarketplace.domain.VerificationCode;
import ru.mirea.rentalmarketplace.dto.AuthDtos.CodeChallenge;
import ru.mirea.rentalmarketplace.error.BadRequestException;
import ru.mirea.rentalmarketplace.repository.VerificationCodeRepository;

import java.security.SecureRandom;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** Выдаёт одноразовые коды по email (SMTP) и проверяет их. */
@Service
public class VerificationService {
    private static final Duration LIFETIME = Duration.ofMinutes(10);
    private static final Duration RESEND_PAUSE = Duration.ofSeconds(60);
    private static final int MAX_ATTEMPTS = 5;
    private static final String INVALID = "Неверный или просроченный код";

    private final VerificationCodeRepository codes;
    private final PasswordEncoder encoder;
    private final JavaMailSender mailSender;
    private final boolean enabled;
    private final String from;
    private final SecureRandom random = new SecureRandom();

    public VerificationService(VerificationCodeRepository codes, PasswordEncoder encoder,
                               JavaMailSender mailSender,
                               @Value("${app.two-factor.enabled:false}") boolean enabled,
                               @Value("${app.two-factor.from:}") String from) {
        this.codes = codes;
        this.encoder = encoder;
        this.mailSender = mailSender;
        this.enabled = enabled;
        this.from = from;
    }

    public boolean enabled() {
        return enabled;
    }

    /** Заменяет прежний код новым и отправляет его на email пользователя. */
    @Transactional
    public CodeChallenge send(UserAccount user, VerificationCode.Purpose purpose) {
        Instant now = Instant.now();
        List<VerificationCode> previous = codes.findByUserIdAndPurpose(user.getId(), purpose);
        if (purpose == VerificationCode.Purpose.REGISTRATION
                && previous.stream().anyMatch(code -> code.getCreatedAt().isAfter(now.minus(RESEND_PAUSE)))) {
            throw new BadRequestException("Код уже отправлен. Повторить можно через минуту");
        }
        // Действует только самый новый код.
        codes.deleteAll(previous.stream().filter(code -> code.getConsumedAt() == null).toList());

        String value = String.format("%06d", random.nextInt(1_000_000));
        VerificationCode code = codes.save(new VerificationCode(UUID.randomUUID(), user, purpose,
                encoder.encode(value), now, now.plus(LIFETIME)));

        SimpleMailMessage message = new SimpleMailMessage();
        if (!from.isBlank()) message.setFrom(from);
        message.setTo(user.getEmail());
        message.setSubject("Код подтверждения — Маркетплейс аренды");
        message.setText("Ваш код: " + value + "\nОн действует 10 минут. "
                + "Если вы не запрашивали код, просто проигнорируйте письмо.");
        try {
            mailSender.send(message);
        } catch (MailException ex) {
            // Исключение откатывает транзакцию: неотправленный код не остаётся в базе.
            throw new BadRequestException("Не удалось отправить письмо с кодом. Проверьте настройки SMTP");
        }
        return new CodeChallenge(true, code.getId(), code.getExpiresAt());
    }

    /**
     * Проверяет код и помечает его использованным. Неудачная попытка сохраняется:
     * после пяти ошибок код перестаёт действовать.
     */
    @Transactional(noRollbackFor = BadRequestException.class)
    public UserAccount verify(UUID challengeId, String value, VerificationCode.Purpose purpose) {
        VerificationCode code = codes.findById(challengeId)
                .orElseThrow(() -> new BadRequestException(INVALID));
        if (code.getPurpose() != purpose || code.getConsumedAt() != null
                || !code.getExpiresAt().isAfter(Instant.now()) || code.getAttempts() >= MAX_ATTEMPTS) {
            throw new BadRequestException(INVALID);
        }
        if (!encoder.matches(value, code.getCodeHash())) {
            code.registerAttempt();
            throw new BadRequestException(INVALID);
        }
        code.consume(Instant.now());
        return code.getUser();
    }

    /** Учётная запись ждёт подтверждения регистрации: код выдавался, но не был использован. */
    @Transactional(readOnly = true)
    public boolean awaitsRegistration(UserAccount user) {
        List<VerificationCode> issued =
                codes.findByUserIdAndPurpose(user.getId(), VerificationCode.Purpose.REGISTRATION);
        return !user.isEnabled() && !issued.isEmpty()
                && issued.stream().allMatch(code -> code.getConsumedAt() == null);
    }
}
