package ru.mirea.rentalmarketplace.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import ru.mirea.rentalmarketplace.domain.VerificationCode;

import java.util.List;
import java.util.UUID;

/** Доступ к одноразовым кодам из писем. */
public interface VerificationCodeRepository extends JpaRepository<VerificationCode, UUID> {
    List<VerificationCode> findByUserIdAndPurpose(UUID userId, VerificationCode.Purpose purpose);
}
