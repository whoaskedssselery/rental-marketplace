package ru.mirea.rentalmarketplace.android.model;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Fields mirror the stable Java REST contracts; tokens deliberately have no toString(). */
public final class RentalDtos {
  private RentalDtos() {}

  public static class User {
    public String id, email, displayName;
    public Set<String> roles;
    public boolean enabled, passwordChangeRequired;
    public long version;

    public boolean hasRole(String role) {
      return roles != null && roles.contains(role);
    }

    public boolean canEdit() {
      return hasRole("ADMIN") || hasRole("OWNER");
    }
  }

  public static class AuthResult {
    public String accessToken, refreshToken, challengeId;
    public User user;
    public boolean codeRequired;
  }

  public static class Page<T> {
    public List<T> content = new ArrayList<>();
    public int page, size, totalPages;
    public long totalElements;
    public boolean first, last;
  }

  public static class Listing {
    public String id, code, title, description, category, ownerId, ownerName;
    public BigDecimal pricePerDay;
    public boolean active;
    public long version;
  }

  public static class RentalRequest {
    public String id, requestNumber, listingId, listingCode, listingTitle, renterId, renterName;
    public String startDate, endDate, status, priorityLevel, pickupLocation, renterComment;
    public String createdAt, updatedAt;
    public int rentalDays;
    public BigDecimal totalPrice;
    public boolean depositPaid, archived;
    public Set<String> tags;
    public long version;
  }

  public static class RequestUpsert {
    public String requestNumber,
        listingId,
        renterId,
        startDate,
        endDate,
        status,
        pickupLocation,
        renterComment;
    public boolean depositPaid;
    public Set<String> tags;
    public Long version;
    public BigDecimal totalPrice;
  }

  public static class Note {
    public String id, requestId, authorId, authorName, body, createdAt, updatedAt;
    public boolean pinned;
    public long version;
  }

  public static class NamedCount {
    public String name;
    public long count;
  }

  public static class Analytics {
    public long total, active, archived, withDeposit;
    public BigDecimal averageTotalPrice;
    public List<NamedCount> byListing, byStatus, byPriority;
  }

  public static class AuditEvent {
    public String id,
        actorEmail,
        eventType,
        entityType,
        entityId,
        summary,
        occurredAt,
        correlationId;
  }

  public static class BulkFailure {
    public String id, message;
  }

  public static class BulkResult {
    public int requested, succeeded;
    public List<BulkFailure> failures;
  }

  public static class RowIssue {
    public long row;
    public String field, message;
  }

  public static class ImportPreview {
    public int totalRows, validRows, invalidRows;
    public List<RowIssue> issues;
  }

  public static class ImportResult {
    public int totalRows, created, updated, skipped;
    public List<RowIssue> issues;
  }

  public static class ApiError {
    public String message, correlationId;
    public Map<String, String> validationErrors;
  }
}
