package ru.mirea.rentalmarketplace.android.ui;

import android.os.Bundle;
import android.widget.LinearLayout;
import java.io.IOException;
import ru.mirea.rentalmarketplace.android.model.RentalDtos.User;
import ru.mirea.rentalmarketplace.android.util.RentalFormat;

public final class HomeActivity extends BaseActivity {
  @Override
  protected void onCreate(Bundle state) {
    super.onCreate(state);
    if (user() == null) return;
    title("Маркетплейс аренды");
    LinearLayout menu = screen();
    User user = user();
    heading(menu, user.displayName);
    text(menu, user.email);
    text(
        menu,
        String.join(" · ", user.roles.stream().map(RentalFormat::label).toArray(String[]::new)));
    button(menu, "Аналитика", () -> open(AnalyticsActivity.class));
    button(menu, "Заявки на аренду", () -> open(RequestsActivity.class));
    button(menu, "Объекты аренды", () -> open(ListingsActivity.class));
    if (user.hasRole("ADMIN")) {
      button(menu, "Пользователи", () -> open(UsersActivity.class));
      button(menu, "Журнал аудита", () -> open(AuditActivity.class));
    }
    button(menu, "Сменить пароль", () -> open(PasswordActivity.class));
    button(
        menu,
        "Выйти",
        () ->
            work(
                () -> {
                  try {
                    app.client.logout();
                  } catch (IOException ignored) {
                    /* Local state was cleared first. */
                  }
                  return true;
                },
                ignored -> login()));
  }
}
