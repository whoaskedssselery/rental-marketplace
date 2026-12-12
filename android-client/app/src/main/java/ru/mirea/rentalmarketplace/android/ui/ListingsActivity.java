package ru.mirea.rentalmarketplace.android.ui;

import android.os.Bundle;
import android.view.View;
import android.widget.*;
import androidx.appcompat.app.AlertDialog;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import java.math.BigDecimal;
import java.util.*;
import ru.mirea.rentalmarketplace.android.R;
import ru.mirea.rentalmarketplace.android.model.RentalDtos.*;
import ru.mirea.rentalmarketplace.android.ui.adapter.RecordAdapter;
import ru.mirea.rentalmarketplace.android.util.RentalFormat;

public final class ListingsActivity extends PagedActivity<Listing> {
  @Override
  protected boolean searchable() {
    return false;
  }

  @Override
  protected void onCreate(Bundle state) {
    super.onCreate(state);
    if (user() == null) return;
    title("Объекты аренды");
    if (user().hasRole("ADMIN")) button(actions, "Создать объект", () -> edit(null));
  }

  @Override
  protected RecordAdapter<Listing> createAdapter() {
    return new RecordAdapter<>(
        l -> l.id,
        l -> l.title + " · " + l.code,
        l ->
            l.category
                + " · "
                + RentalFormat.money(l.pricePerDay)
                + "/день"
                + (l.active ? "" : " · Отключён"),
        this::details);
  }

  @Override
  protected Page<Listing> fetch() throws Exception {
    Page<Listing> result = new Page<>();
    result.content = app.client.execute(app.client.api.listings(false));
    result.totalPages = 1;
    result.totalElements = result.content.size();
    result.first = true;
    result.last = true;
    return result;
  }

  private void details(Listing listing) {
    MaterialAlertDialogBuilder dialog =
        new MaterialAlertDialogBuilder(this)
            .setTitle(listing.title)
            .setMessage(
                listing.category
                    + "\n"
                    + RentalFormat.money(listing.pricePerDay)
                    + "/день\nВладелец: "
                    + listing.ownerName
                    + "\n"
                    + Objects.toString(listing.description, ""))
            .setNegativeButton("Закрыть", null);
    if (user().hasRole("ADMIN")) {
      dialog.setPositiveButton("Изменить", (d, w) -> edit(listing));
      dialog.setNeutralButton(
          listing.active ? "Отключить" : "Включить",
          (d, w) ->
              work(
                  () ->
                      app.client.execute(
                          app.client.api.setListingActive(
                              listing.id, !listing.active, listing.version)),
                  done -> load()));
    }
    dialog.show();
  }

  private void edit(Listing listing) {
    View form = form(R.layout.dialog_listing);
    EditText code = input(form, R.id.listing_code, listing == null ? "" : listing.code);
    EditText title = input(form, R.id.listing_title, listing == null ? "" : listing.title);
    EditText category = input(form, R.id.listing_category, listing == null ? "" : listing.category);
    EditText price =
        input(form, R.id.listing_price, listing == null ? "" : listing.pricePerDay.toPlainString());
    EditText description =
        input(form, R.id.listing_description, listing == null ? "" : listing.description);
    CheckBox active = checked(form, R.id.listing_active, listing == null || listing.active);
    AlertDialog dialog =
        new MaterialAlertDialogBuilder(this)
            .setTitle(listing == null ? "Новый объект" : "Изменить объект")
            .setView(form)
            .setNegativeButton("Отмена", null)
            .setPositiveButton("Сохранить", null)
            .create();
    dialog.setOnShowListener(
        d ->
            dialog
                .getButton(AlertDialog.BUTTON_POSITIVE)
                .setOnClickListener(
                    v -> {
                      String c = value(code).trim(),
                          t = value(title).trim(),
                          cat = value(category).trim(),
                          desc = value(description).trim();
                      if (c.isEmpty() || c.length() > 50) {
                        code.setError("Код от 1 до 50 символов");
                        return;
                      }
                      if (t.isEmpty() || t.length() > 200) {
                        title.setError("Название от 1 до 200 символов");
                        return;
                      }
                      if (cat.isEmpty() || cat.length() > 50) {
                        category.setError("Категория от 1 до 50 символов");
                        return;
                      }
                      if (desc.length() > 4000) {
                        description.setError("Не более 4000 символов");
                        return;
                      }
                      BigDecimal amount;
                      try {
                        amount = new BigDecimal(value(price).replace(',', '.'));
                        if (amount.compareTo(new BigDecimal("0.01")) < 0
                            || amount.compareTo(new BigDecimal("9999999.99")) > 0)
                          throw new NumberFormatException();
                      } catch (NumberFormatException e) {
                        price.setError("Цена от 0,01 до 9 999 999,99");
                        return;
                      }
                      Map<String, Object> values = new HashMap<>();
                      values.put("code", c);
                      values.put("title", t);
                      values.put("category", cat);
                      values.put("pricePerDay", amount);
                      values.put("description", desc);
                      values.put("active", active.isChecked());
                      if (listing != null) {
                        values.put("version", listing.version);
                        values.put("ownerId", listing.ownerId);
                      }
                      work(
                          () ->
                              app.client.execute(
                                  listing == null
                                      ? app.client.api.createListing(values)
                                      : app.client.api.updateListing(listing.id, values)),
                          done -> {
                            dialog.dismiss();
                            load();
                          });
                    }));
    showForm(dialog);
  }
}
