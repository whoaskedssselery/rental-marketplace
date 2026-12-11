package ru.mirea.rentalmarketplace.android.ui;

import android.os.Bundle;
import android.text.InputType;
import android.widget.*;
import java.time.LocalDate;
import java.util.*;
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
    LinearLayout form = screen();
    if (listings.isEmpty()) {
      text(
          form, "Нет активных объектов аренды. Администратор должен добавить объект в справочник.");
      return;
    }
    int type = InputType.TYPE_CLASS_TEXT;
    EditText number =
        field(
            form,
            "Номер (пусто — автоматически)",
            existing == null ? "" : existing.requestNumber,
            type);
    String[] names =
        listings.stream()
            .map(
                l -> l.code + " · " + l.title + " · " + RentalFormat.money(l.pricePerDay) + "/день")
            .toArray(String[]::new);
    int selected = 0;
    if (existing != null)
      for (int i = 0; i < listings.size(); i++)
        if (listings.get(i).id.equals(existing.listingId)) selected = i;
    Spinner listing = choice(form, "Объект аренды", names, selected);
    text(form, "Арендатор: " + (existing == null ? user().displayName : existing.renterName));
    EditText start =
        field(
            form,
            "Начало (ГГГГ-ММ-ДД)",
            existing == null ? LocalDate.now().toString() : existing.startDate,
            InputType.TYPE_CLASS_DATETIME | InputType.TYPE_DATETIME_VARIATION_DATE);
    EditText end =
        field(
            form,
            "Конец (ГГГГ-ММ-ДД)",
            existing == null ? LocalDate.now().plusDays(1).toString() : existing.endDate,
            InputType.TYPE_CLASS_DATETIME | InputType.TYPE_DATETIME_VARIATION_DATE);
    Spinner status =
        choice(
            form,
            "Статус",
            Arrays.stream(RentalFormat.STATUSES).map(RentalFormat::label).toArray(String[]::new),
            existing == null ? 0 : Arrays.asList(RentalFormat.STATUSES).indexOf(existing.status));
    CheckBox deposit = check(form, "Залог оплачен", existing != null && existing.depositPaid);
    EditText pickup =
        field(form, "Место выдачи", existing == null ? "" : existing.pickupLocation, type);
    EditText comment =
        field(
            form,
            "Комментарий арендатора",
            existing == null ? "" : existing.renterComment,
            type | InputType.TYPE_TEXT_FLAG_MULTI_LINE);
    EditText tags =
        field(
            form,
            "Теги через запятую",
            existing == null || existing.tags == null ? "" : String.join(", ", existing.tags),
            type);
    text(
        form,
        "Сумма, число дней аренды и приоритет рассчитываются сервером по датам и цене объекта.");
    if (existing != null) text(form, "Текущая сумма: " + RentalFormat.money(existing.totalPrice));
    button(
        form,
        "Сохранить",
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
