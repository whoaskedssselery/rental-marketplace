package ru.mirea.rentalmarketplace;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import ru.mirea.rentalmarketplace.domain.*;
import ru.mirea.rentalmarketplace.repository.*;
import ru.mirea.rentalmarketplace.security.UserPrincipal;
import ru.mirea.rentalmarketplace.service.AuditService;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/** Exercises validation, persistence and CSV roundtrip through the actual REST layer. */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class RequestPriceTest {
    @Autowired private MockMvc mvc;
    @Autowired private ObjectMapper json;
    @Autowired private UserAccountRepository users;
    @Autowired private RentalListingRepository listings;
    @Autowired private RentalRequestRepository requests;
    @MockitoBean private AuditService audit;
    private UserPrincipal principal;
    private RentalListing listing;

    @BeforeEach
    void fixture() {
        UserAccount actor = new UserAccount(UUID.randomUUID(), "price@example.invalid", "Price tester",
                "synthetic-unused-hash", Set.of(Role.ADMIN));
        actor.setPasswordChangeRequired(false);
        users.saveAndFlush(actor);
        principal = UserPrincipal.from(actor);
        listing = listings.saveAndFlush(new RentalListing(UUID.randomUUID(), "PRICE-TEST", "Price test",
                "Test", new BigDecimal("100.00"), actor));
    }

    @AfterEach
    void cleanup() {
        requests.deleteAllById(requests.findAll().stream()
                .filter(request -> request.getListing().getId().equals(listing.getId()))
                .map(RentalRequest::getId).toList());
        listings.deleteById(listing.getId());
        users.deleteById(principal.id());
    }

    private Map<String, Object> body(String number, BigDecimal amount) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("requestNumber", number);
        body.put("listingId", listing.getId());
        body.put("startDate", "2028-01-01");
        body.put("endDate", "2028-01-03");
        body.put("status", "NEW");
        body.put("depositPaid", true);
        body.put("tags", Set.of("price-test"));
        if (amount != null) body.put("totalPrice", amount);
        return body;
    }

    private JsonNode create(String number, BigDecimal amount) throws Exception {
        String response = mvc.perform(post("/api/requests").with(user(principal))
                .contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsBytes(body(number, amount))))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        return json.readTree(response);
    }

    @Test
    void enteredPriceIsPersistedAndUpdatedWithVersion() throws Exception {
        JsonNode created = create("PRICE-EXPLICIT", new BigDecimal("123.45"));
        UUID id = UUID.fromString(created.get("id").asText());
        assertThat(requests.findById(id).orElseThrow().getTotalPrice()).isEqualByComparingTo("123.45");
        Map<String, Object> edited = body("PRICE-EXPLICIT", new BigDecimal("456.78"));
        edited.put("version", created.get("version").asLong());
        mvc.perform(put("/api/requests/" + id).with(user(principal)).contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsBytes(edited)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.totalPrice").value(456.78));
        mvc.perform(get("/api/requests/" + id).with(user(principal)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.totalPrice").value(456.78));
        edited.put("totalPrice", new BigDecimal("789.01"));
        mvc.perform(put("/api/requests/" + id).with(user(principal)).contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsBytes(edited)))
                .andExpect(status().isConflict());
    }

    @Test
    void legacyClientsCanOmitPriceAndKeepTariffCalculation() throws Exception {
        JsonNode created = create("PRICE-LEGACY", null);
        assertThat(created.get("totalPrice").decimalValue()).isEqualByComparingTo("200.00");
    }

    @Test
    void legacyEditsPreserveAgreedPriceUnlessRentalChanges() throws Exception {
        JsonNode created = create("PRICE-CROSS-CLIENT", new BigDecimal("123.45"));
        UUID id = UUID.fromString(created.get("id").asText());
        Map<String, Object> edited = body("PRICE-CROSS-CLIENT", null);
        edited.put("version", created.get("version").asLong());
        edited.put("pickupLocation", "Changed from web");
        String response = mvc.perform(put("/api/requests/" + id).with(user(principal))
                        .contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsBytes(edited)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.totalPrice").value(123.45))
                .andReturn().getResponse().getContentAsString();
        edited.put("version", json.readTree(response).get("version").asLong());
        edited.put("endDate", "2028-01-04");
        mvc.perform(put("/api/requests/" + id).with(user(principal))
                        .contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsBytes(edited)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.totalPrice").value(300));
    }

    @Test
    void rejectsNegativeZeroOverflowAndSubCentAmounts() throws Exception {
        for (String amount : new String[]{"-1", "0", "100000000.00", "1.001"}) {
            mvc.perform(post("/api/requests").with(user(principal)).contentType(MediaType.APPLICATION_JSON)
                            .content(json.writeValueAsBytes(body("PRICE-BAD", new BigDecimal(amount)))))
                    .andExpect(status().isBadRequest()).andExpect(jsonPath("$.validationErrors.totalPrice").exists());
        }
        assertThat(requests.existsByRequestNumberIgnoreCase("PRICE-BAD")).isFalse();
    }

    @Test
    void csvExportAndImportPreserveEnteredPriceAndOldCsvStillWorks() throws Exception {
        create("PRICE-EXPORT", new BigDecimal("123.45"));
        String csv = mvc.perform(get("/api/requests/export").param("q", "PRICE-EXPORT").with(user(principal)))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        assertThat(csv).contains("totalPrice").contains("123.45");
        byte[] copy = csv.replace("PRICE-EXPORT", "PRICE-IMPORT").replace("NEW", "CANCELLED")
                .getBytes(StandardCharsets.UTF_8);
        mvc.perform(multipart("/api/requests/import/preview").file(new MockMultipartFile("file", "price.csv", "text/csv", copy))
                        .with(user(principal)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.validRows").value(1));
        assertThat(requests.existsByRequestNumberIgnoreCase("PRICE-IMPORT")).isFalse();
        mvc.perform(multipart("/api/requests/import/apply").file(new MockMultipartFile("file", "price.csv", "text/csv", copy))
                        .with(user(principal)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.created").value(1));
        assertThat(requests.findByRequestNumberIgnoreCase("PRICE-IMPORT").orElseThrow().getTotalPrice())
                .isEqualByComparingTo("123.45");
        String old = "requestNumber,listingCode,renterEmail,startDate,endDate,status,depositPaid,pickupLocation,renterComment,tags\n"
                + "PRICE-OLDCSV,PRICE-TEST,price@example.invalid,2028-02-01,2028-02-03,NEW,true,,,\n";
        mvc.perform(multipart("/api/requests/import/apply").file(new MockMultipartFile("file", "old.csv", "text/csv", old.getBytes(StandardCharsets.UTF_8)))
                        .with(user(principal)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.created").value(1));
        assertThat(requests.findByRequestNumberIgnoreCase("PRICE-OLDCSV").orElseThrow().getTotalPrice())
                .isEqualByComparingTo("200.00");
    }
}
