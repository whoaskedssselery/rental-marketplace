package ru.mirea.rentalmarketplace.android.ui;

import android.os.Bundle;
import android.view.View;
import android.widget.*;
import java.time.LocalDate;
import java.util.*;
import ru.mirea.rentalmarketplace.android.R;
import ru.mirea.rentalmarketplace.android.model.RentalDtos.*;
import ru.mirea.rentalmarketplace.android.util.*;

public final class RequestFormActivity extends BaseActivity {
  private String id;

  private static final class FormData {
    final List<Listing> listings;
    final RentalRequest request;

    FormData(List<Listing> listings, RentalRequest request) {
      this.listings = listings;
      this.request = request;
    }
  }

  @Override
  protected void onCreate(Bundle state) {
    super.onCreate(state);
    if (user() == null) return;
    if (!user().canEdit()) {
      error("Недостаточно прав");
      finish();
      return;
    }
    id = getIntent().getStringExtra("id");
    title(id == null ? "Новая заявка" : "Изменить заявку");
    screen();
    button(column, "Повторить загрузку", this::load);
    load();
  }

  private void load() {
    work(
        () ->
            new FormData(
                app.client.execute(app.client.api.listings(false)),
                id == null ? null : app.client.execute(app.client.api.request(id))),
        this::show);
  }

  private void show(FormData data) {
    RentalRequest existing = data.request;
    List<Listing> listings = new ArrayList<>();
    for (Listing listing : data.listings)
      if (listing.active || (existing != null && listing.id.equals(existing.listingId)))
        listings.add(listing);
    View form = screen(R.layout.form_request);
    if (listings.isEmpty()) {
      error("Нет активных объектов аренды. Администратор должен добавить объект в справочник.");
      form.findViewById(R.id.request_save).setEnabled(false);
      form.findViewById(R.id.request_calculate).setEnabled(false);
      return;
    }
    EditText number =
        input(form, R.id.request_number, existing == null ? "" : existing.requestNumber);
    String[] names =
        listings.stream()
            .map(
                l -> l.code + " · " + l.title + " · " + RentalFormat.money(l.pricePerDay) + "/день")
            .toArray(String[]::new);
    int selected = 0;
    if (existing != null)
      for (int i = 0; i < listings.size(); i++)
        if (listings.get(i).id.equals(existing.listingId)) selected = i;
    Spinner listing = select(form, R.id.request_listing, names, selected);
    ((TextView) form.findViewById(R.id.request_renter))
        .setText("Арендатор: " + (existing == null ? user().displayName : existing.renterName));
    EditText start =
        input(
            form,
            R.id.request_start,
            existing == null ? LocalDate.now().toString() : existing.startDate);
    EditText end =
        input(
            form,
            R.id.request_end,
            existing == null ? LocalDate.now().plusDays(1).toString() : existing.endDate);
    EditText price =
        input(
            form,
            R.id.request_price,
            (existing == null ? listings.get(selected).pricePerDay : existing.totalPrice)
                .toPlainString());
    click(
        form,
        R.id.request_calculate,
        () -> {
          String problem = Validation.dateError(value(start).trim(), value(end).trim());
          if (problem != null) {
            error(problem);
            return;
          }
          long days =
              java.time.temporal.ChronoUnit.DAYS.between(
                  LocalDate.parse(value(start).trim()), LocalDate.parse(value(end).trim()));
          price.setText(
              listings
                  .get(listing.getSelectedItemPosition())
                  .pricePerDay
                  .multiply(java.math.BigDecimal.valueOf(days))
                  .toPlainString());
        });
    Spinner status =
        select(
            form,
            R.id.request_status,
            Arrays.stream(RentalFormat.STATUSES).map(RentalFormat::label).toArray(String[]::new),
            existing == null ? 0 : Arrays.asList(RentalFormat.STATUSES).indexOf(existing.status));
    CheckBox deposit =
        checked(form, R.id.request_deposit, existing != null && existing.depositPaid);
    EditText pickup =
        input(form, R.id.request_pickup, existing == null ? "" : existing.pickupLocation);
    EditText comment =
        input(form, R.id.request_comment, existing == null ? "" : existing.renterComment);
    EditText tags =
        input(
            form,
            R.id.request_tags,
            existing == null || existing.tags == null ? "" : String.join(", ", existing.tags));
    click(
        form,
        R.id.request_save,
        () -> {
          RequestUpsert values = new RequestUpsert();
          values.requestNumber = value(number).trim();
          values.listingId = listings.get(listing.getSelectedItemPosition()).id;
          values.startDate = value(start).trim();
          values.endDate = value(end).trim();
          String problem = Validation.dateError(values.startDate, values.endDate);
          if (problem != null) {
            error(problem);
            return;
          }
          values.status = RentalFormat.STATUSES[status.getSelectedItemPosition()];
          try {
            values.totalPrice = Validation.price(value(price));
          } catch (IllegalArgumentException ex) {
            price.setError(ex.getMessage());
            return;
          }
          values.depositPaid = deposit.isChecked();
          values.pickupLocation = value(pickup).trim();
          values.renterComment = value(comment).trim();
          if (values.requestNumber.length() > 100
              || values.pickupLocation.length() > 200
              || values.renterComment.length() > 1000) {
            error("Превышена длина номера, места выдачи или комментария");
            return;
          }
          try {
            values.tags = Validation.tags(value(tags));
          } catch (IllegalArgumentException e) {
            error(e.getMessage());
            return;
          }
          if (existing != null) {
            values.version = existing.version;
            values.renterId = existing.renterId;
          }
          work(
              () ->
                  app.client.execute(
                      existing == null
                          ? app.client.api.createRequest(values)
                          : app.client.api.updateRequest(id, values)),
              result -> finish());
        });
  }
}
