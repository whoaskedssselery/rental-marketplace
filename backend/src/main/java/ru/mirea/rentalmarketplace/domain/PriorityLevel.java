package ru.mirea.rentalmarketplace.domain;

/** Вычисляемый приоритет обработки заявки. */
public enum PriorityLevel {
    /** Для завершённых, отменённых и отклонённых заявок приоритет не рассчитывается. */
    NOT_APPLICABLE,
    LOW,
    NORMAL,
    HIGH,
    URGENT
}
