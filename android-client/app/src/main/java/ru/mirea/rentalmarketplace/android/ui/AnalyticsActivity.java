package ru.mirea.rentalmarketplace.android.ui;

import android.os.Bundle;
import android.widget.LinearLayout;
import java.util.List;
import ru.mirea.rentalmarketplace.android.model.RentalDtos.*;
import ru.mirea.rentalmarketplace.android.util.RentalFormat;

public final class AnalyticsActivity extends BaseActivity {
  @Override
  protected void onCreate(Bundle state) {
    super.onCreate(state);
    if (user() == null) return;
    title("Аналитика");
    screen();
    load();
  }

  private void load() {
    work(() -> app.client.execute(app.client.api.analytics()), this::show);
  }

  private void show(Analytics data) {
    LinearLayout list = screen();
    heading(list, "Заявки на аренду");
    text(
        list,
        "Всего: "
            + data.total
            + "\nАктивных: "
            + data.active
            + "\nВ архиве: "
            + data.archived
            + "\nС залогом: "
            + data.withDeposit
            + "\nСредняя сумма: "
            + RentalFormat.money(data.averageTotalPrice));
    group(list, "По объектам", data.byListing, false);
    group(list, "По статусам", data.byStatus, true);
    group(list, "По приоритету", data.byPriority, true);
    button(list, "Обновить", this::load);
  }

  private void group(LinearLayout parent, String title, List<NamedCount> items, boolean labels) {
    heading(parent, title);
    if (items == null || items.isEmpty()) text(parent, "Нет данных");
    else
      for (NamedCount item : items)
        text(parent, (labels ? RentalFormat.label(item.name) : item.name) + ": " + item.count);
  }
}
