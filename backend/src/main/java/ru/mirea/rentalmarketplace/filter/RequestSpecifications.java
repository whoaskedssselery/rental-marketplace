package ru.mirea.rentalmarketplace.filter;

import jakarta.persistence.criteria.Join;
import jakarta.persistence.criteria.JoinType;
import jakarta.persistence.criteria.Predicate;
import jakarta.persistence.criteria.Root;
import jakarta.persistence.criteria.Subquery;
import org.springframework.data.jpa.domain.Specification;
import ru.mirea.rentalmarketplace.domain.RentalListing;
import ru.mirea.rentalmarketplace.domain.RentalRequest;
import ru.mirea.rentalmarketplace.domain.UserAccount;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Создаёт параметризованную JPA Specification из разобранного фильтра. */
public final class RequestSpecifications {
    private RequestSpecifications() { }

    public static Specification<RentalRequest> from(RequestFilter filter) {
        return (root, query, cb) -> {
            List<Predicate> predicates = new ArrayList<>();
            if (filter.archived() != null) predicates.add(cb.equal(root.get("archived"), filter.archived()));
            if (filter.status() != null) predicates.add(cb.equal(root.get("status"), filter.status()));
            if (filter.depositPaid() != null) predicates.add(cb.equal(root.get("depositPaid"), filter.depositPaid()));
            if (filter.priority() != null) predicates.add(cb.equal(root.get("priorityLevel"), filter.priority()));

            Join<RentalRequest, RentalListing> listingJoin = root.join("listing", JoinType.INNER);
            Join<RentalRequest, UserAccount> renterJoin = root.join("renter", JoinType.INNER);

            if (filter.listing() != null) {
                String like = "%" + escape(filter.listing()) + "%";
                predicates.add(cb.or(
                        cb.like(cb.lower(listingJoin.get("code")), like, '\\'),
                        cb.like(cb.lower(listingJoin.get("title")), like, '\\')));
            }

            if (filter.tag() != null) {
                Subquery<Long> sub = query.subquery(Long.class);
                Root<RentalRequest> subRoot = sub.from(RentalRequest.class);
                Join<RentalRequest, String> tagJoin = subRoot.joinSet("tags", JoinType.INNER);
                sub.select(cb.literal(1L)).where(
                        cb.equal(subRoot.get("id"), root.get("id")),
                        cb.equal(cb.lower(tagJoin), filter.tag().toLowerCase(Locale.ROOT)));
                predicates.add(cb.exists(sub));
            }

            if (filter.freeText() != null && !filter.freeText().isBlank()) {
                String like = "%" + escape(filter.freeText()) + "%";
                predicates.add(cb.or(
                        cb.like(cb.lower(root.get("requestNumber")), like, '\\'),
                        cb.like(cb.lower(root.get("pickupLocation")), like, '\\'),
                        cb.like(cb.lower(root.get("renterComment")), like, '\\'),
                        cb.like(cb.lower(listingJoin.get("title")), like, '\\'),
                        cb.like(cb.lower(listingJoin.get("code")), like, '\\'),
                        cb.like(cb.lower(renterJoin.get("displayName")), like, '\\'),
                        cb.like(cb.lower(renterJoin.get("email")), like, '\\')));
            }

            filter.prices().forEach(constraint -> predicates.add(switch (constraint.operator()) {
                case LT -> cb.lessThan(root.get("totalPrice"), constraint.value());
                case LTE -> cb.lessThanOrEqualTo(root.get("totalPrice"), constraint.value());
                case EQ -> cb.equal(root.get("totalPrice"), constraint.value());
                case GTE -> cb.greaterThanOrEqualTo(root.get("totalPrice"), constraint.value());
                case GT -> cb.greaterThan(root.get("totalPrice"), constraint.value());
            }));
            return cb.and(predicates.toArray(Predicate[]::new));
        };
    }

    private static String escape(String value) {
        return value.toLowerCase(Locale.ROOT)
                .replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
    }
}
