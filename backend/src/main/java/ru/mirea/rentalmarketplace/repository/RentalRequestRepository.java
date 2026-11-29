package ru.mirea.rentalmarketplace.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import ru.mirea.rentalmarketplace.domain.RentalRequest;
import ru.mirea.rentalmarketplace.domain.RentalRequestStatus;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface RentalRequestRepository
        extends JpaRepository<RentalRequest, UUID>, JpaSpecificationExecutor<RentalRequest> {

    boolean existsByRequestNumberIgnoreCase(String requestNumber);

    boolean existsByRequestNumberIgnoreCaseAndIdNot(String requestNumber, UUID id);

    Optional<RentalRequest> findByRequestNumberIgnoreCase(String requestNumber);

    long countByArchivedFalse();

    long countByArchivedTrue();

    long countByArchivedFalseAndDepositPaidTrue();

    long countByArchivedFalseAndStatus(RentalRequestStatus status);

    long countByListingId(UUID listingId);

    @Query("""
            select count(r) > 0 from RentalRequest r
            where r.listing.id = :listingId and r.archived = false
              and r.status in :statuses
              and r.startDate < :endDate and r.endDate > :startDate
              and r.id <> :excludeId
            """)
    boolean existsOverlapping(@Param("listingId") UUID listingId,
                              @Param("startDate") LocalDate startDate,
                              @Param("endDate") LocalDate endDate,
                              @Param("statuses") Collection<RentalRequestStatus> statuses,
                              @Param("excludeId") UUID excludeId);

    @Query("select coalesce(avg(r.totalPrice), 0) from RentalRequest r where r.archived = false")
    BigDecimal averageTotalPriceForActive();

    @Query("select l.title, count(r) from RentalRequest r join r.listing l "
            + "where r.archived = false group by l.title order by count(r) desc")
    List<Object[]> countActiveByListing();

    @Query("select r.status, count(r) from RentalRequest r "
            + "where r.archived = false group by r.status order by count(r) desc")
    List<Object[]> countActiveByStatus();

    @Query("select r.priorityLevel, count(r) from RentalRequest r "
            + "where r.archived = false group by r.priorityLevel order by count(r) desc")
    List<Object[]> countActiveByPriority();
}
