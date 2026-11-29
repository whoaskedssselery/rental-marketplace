package ru.mirea.rentalmarketplace.domain;

/** Статус заявки на аренду. */
public enum RentalRequestStatus {
    NEW,
    CONFIRMED,
    ACTIVE,
    COMPLETED,
    CANCELLED,
    REJECTED
}
