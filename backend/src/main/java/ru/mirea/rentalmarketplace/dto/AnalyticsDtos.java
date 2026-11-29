package ru.mirea.rentalmarketplace.dto;

import java.math.BigDecimal;
import java.util.List;

/** DTO аналитической панели. */
public final class AnalyticsDtos {
    private AnalyticsDtos() {
    }

    public record NamedCount(String name, long count) {
    }

    public record AnalyticsResponse(
            long total,
            long active,
            long archived,
            long withDeposit,
            BigDecimal averageTotalPrice,
            List<NamedCount> byListing,
            List<NamedCount> byStatus,
            List<NamedCount> byPriority) {
    }
}
