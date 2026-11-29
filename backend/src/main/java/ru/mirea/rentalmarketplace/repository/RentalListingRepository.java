package ru.mirea.rentalmarketplace.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import ru.mirea.rentalmarketplace.domain.RentalListing;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface RentalListingRepository extends JpaRepository<RentalListing, UUID> {
    Optional<RentalListing> findByCodeIgnoreCase(String code);

    boolean existsByCodeIgnoreCase(String code);

    boolean existsByCodeIgnoreCaseAndIdNot(String code, UUID id);

    List<RentalListing> findAllByOrderByCodeAsc();

    List<RentalListing> findByActiveTrueOrderByCodeAsc();
}
