package ru.mirea.rentalmarketplace.android.ui;

import android.os.Bundle;
import android.text.InputType;
import android.widget.*;
import androidx.appcompat.app.AlertDialog;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import java.math.BigDecimal;
import java.util.*;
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
    LinearLayout form = new LinearLayout(this);
    form.setOrientation(LinearLayout.VERTICAL);
    form.setPadding(dp(16), 0, dp(16), 0);
    int type = InputType.TYPE_CLASS_TEXT;
    EditText code = field(form, "Код", listing == null ? "" : listing.code, type);
    EditText title = field(form, "Название", listing == null ? "" : listing.title, type);
    EditText category = field(form, "Категория", listing == null ? "" : listing.category, type);
    EditText price =
        field(
            form,
            "Цена за день, руб.",
            listing == null ? "" : listing.pricePerDay.toPlainString(),
            InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL);
    EditText description =
        field(
            form,
            "Описание",
            listing == null ? "" : listing.description,
            type | InputType.TYPE_TEXT_FLAG_MULTI_LINE);
    CheckBox active = check(form, "Активный объект", listing == null || listing.active);
    ScrollView scroll = new ScrollView(this);
    scroll.addView(form);
    AlertDialog dialog =
        new MaterialAlertDialogBuilder(this)
            .setTitle(listing == null ? "Новый объект" : "Изменить объект")
            .setView(scroll)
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
