package ru.mirea.rentalmarketplace.android.ui;

import android.os.Bundle;
import android.view.View;
import java.io.IOException;
import ru.mirea.rentalmarketplace.android.R;
import ru.mirea.rentalmarketplace.android.model.RentalDtos.User;
import ru.mirea.rentalmarketplace.android.util.RentalFormat;

public final class HomeActivity extends BaseActivity {
  @Override
  protected void onCreate(Bundle state) {
    super.onCreate(state);
    if (user() == null) return;
    title("Маркетплейс аренды");
    View menu = screen(R.layout.screen_home);
    User user = user();
    ((android.widget.TextView) menu.findViewById(R.id.home_name)).setText(user.displayName);
    ((android.widget.TextView) menu.findViewById(R.id.home_email)).setText(user.email);
    ((android.widget.TextView) menu.findViewById(R.id.home_roles))
        .setText(
            String.join(
                " · ", user.roles.stream().map(RentalFormat::label).toArray(String[]::new)));
    click(menu, R.id.home_analytics, () -> open(AnalyticsActivity.class));
    click(menu, R.id.home_requests, () -> open(RequestsActivity.class));
    click(menu, R.id.home_listings, () -> open(ListingsActivity.class));
    menu.findViewById(R.id.home_users)
        .setVisibility(user.hasRole("ADMIN") ? View.VISIBLE : View.GONE);
    menu.findViewById(R.id.home_audit)
        .setVisibility(user.hasRole("ADMIN") ? View.VISIBLE : View.GONE);
    click(menu, R.id.home_users, () -> open(UsersActivity.class));
    click(menu, R.id.home_audit, () -> open(AuditActivity.class));
    click(menu, R.id.home_password, () -> open(PasswordActivity.class));
    click(
        menu,
        R.id.home_logout,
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
