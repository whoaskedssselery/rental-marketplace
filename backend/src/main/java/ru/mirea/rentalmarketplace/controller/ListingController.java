package ru.mirea.rentalmarketplace.controller;

import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import ru.mirea.rentalmarketplace.dto.ListingDtos.ListingRequest;
import ru.mirea.rentalmarketplace.dto.ListingDtos.ListingResponse;
import ru.mirea.rentalmarketplace.service.ListingService;

import java.util.List;
import java.util.UUID;

/** REST-контур справочника объектов аренды. */
@RestController
@RequestMapping("/api/listings")
@SecurityRequirement(name = "bearerAuth")
public class ListingController {
    private final ListingService listings;

    public ListingController(ListingService listings) {
        this.listings = listings;
    }

    @GetMapping
    @PreAuthorize("hasAnyRole('RENTER','OWNER','ADMIN')")
    public List<ListingResponse> list(@RequestParam(defaultValue = "false") boolean activeOnly) {
        return listings.list(activeOnly);
    }

    @PostMapping
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<ListingResponse> create(@Valid @RequestBody ListingRequest request) {
        return ResponseEntity.status(201).body(listings.create(request));
    }

    @PutMapping("/{id}")
    @PreAuthorize("hasRole('ADMIN')")
    public ListingResponse update(@PathVariable UUID id, @Valid @RequestBody ListingRequest request) {
        return listings.update(id, request);
    }

    @PatchMapping("/{id}/active")
    @PreAuthorize("hasRole('ADMIN')")
    public ListingResponse setActive(@PathVariable UUID id, @RequestParam boolean active,
                                     @RequestParam long version) {
        return listings.setActive(id, active, version);
    }
}
