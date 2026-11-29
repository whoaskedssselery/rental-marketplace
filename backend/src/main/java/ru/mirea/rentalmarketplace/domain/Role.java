package ru.mirea.rentalmarketplace.domain;

/**
 * Роли прикладного доступа. Сервер проверяет их независимо от того, какие кнопки
 * скрыл конкретный клиент.
 */
public enum Role {
    RENTER,
    OWNER,
    ADMIN
}
