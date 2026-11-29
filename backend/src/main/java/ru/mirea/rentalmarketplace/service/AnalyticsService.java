package ru.mirea.rentalmarketplace.service;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import ru.mirea.rentalmarketplace.dto.AnalyticsDtos.AnalyticsResponse;
import ru.mirea.rentalmarketplace.dto.AnalyticsDtos.NamedCount;
import ru.mirea.rentalmarketplace.repository.RentalRequestRepository;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;

/** Формирует компактную аналитическую сводку на стороне базы. */
@Service
public class AnalyticsService {
    private final RentalRequestRepository requests;

    public AnalyticsService(RentalRequestRepository requests) {
        this.requests = requests;
    }

    @Transactional(readOnly = true)
    public AnalyticsResponse summary() {
        BigDecimal average = requests.averageTotalPriceForActive();
        if (average != null) average = average.setScale(2, RoundingMode.HALF_UP);
        return new AnalyticsResponse(
                requests.count(),
                requests.countByArchivedFalse(),
                requests.countByArchivedTrue(),
                requests.countByArchivedFalseAndDepositPaidTrue(),
                average,
                map(requests.countActiveByListing()),
                map(requests.countActiveByStatus()),
                map(requests.countActiveByPriority()));
    }

    private static List<NamedCount> map(List<Object[]> rows) {
        return rows.stream()
                .map(row -> new NamedCount(String.valueOf(row[0]), ((Number) row[1]).longValue()))
                .toList();
    }
}
