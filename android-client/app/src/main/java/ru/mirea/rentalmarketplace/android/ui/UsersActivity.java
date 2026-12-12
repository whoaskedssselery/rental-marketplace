package ru.mirea.rentalmarketplace.android.ui;

import android.os.Bundle;
import android.view.View;
import android.widget.*;
import androidx.appcompat.app.AlertDialog;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import java.util.*;
import ru.mirea.rentalmarketplace.android.R;
import ru.mirea.rentalmarketplace.android.model.RentalDtos.*;
import ru.mirea.rentalmarketplace.android.ui.adapter.RecordAdapter;
import ru.mirea.rentalmarketplace.android.util.*;

public final class UsersActivity extends PagedActivity<User> {
  @Override
  protected boolean searchable() {
    return false;
  }

  @Override
  protected void onCreate(Bundle state) {
    super.onCreate(state);
    if (user() == null) return;
    if (!user().hasRole("ADMIN")) {
      finish();
      return;
    }
    title("Пользователи");
    button(actions, "Создать пользователя", () -> edit(null));
  }

  @Override
  protected RecordAdapter<User> createAdapter() {
    return new RecordAdapter<>(
        u -> u.id,
        u -> u.displayName,
        u ->
            u.email
                + "\n"
                + String.join(
                    " · ", u.roles.stream().map(RentalFormat::label).toArray(String[]::new))
                + (u.enabled ? "" : " · Отключён"),
        u ->
            new MaterialAlertDialogBuilder(this)
                .setTitle(u.displayName)
                .setItems(
                    new String[] {"Изменить профиль и роли", "Сбросить временный пароль"},
                    (d, which) -> {
                      if (which == 0) edit(u);
                      else reset(u);
                    })
                .show());
  }

  @Override
  protected Page<User> fetch() throws Exception {
    return app.client.execute(app.client.api.users(page, size));
  }

  private void edit(User user) {
    View form = form(R.layout.dialog_user);
    EditText name = input(form, R.id.user_name, user == null ? "" : user.displayName);
    EditText email = input(form, R.id.user_email, user == null ? "" : user.email);
    EditText password = input(form, R.id.user_password, "");
    ((View) password.getTag()).setVisibility(user == null ? View.VISIBLE : View.GONE);
    CheckBox enabled = checked(form, R.id.user_enabled, user == null || user.enabled);
    enabled.setVisibility(user == null ? View.GONE : View.VISIBLE);
    String[] codes = {"RENTER", "OWNER", "ADMIN"};
    int[] roleIds = {R.id.role_renter, R.id.role_owner, R.id.role_admin};
    List<CheckBox> roles = new ArrayList<>();
    for (int i = 0; i < codes.length; i++)
      roles.add(
          checked(
              form, roleIds[i], user == null ? codes[i].equals("RENTER") : user.hasRole(codes[i])));
    AlertDialog dialog =
        new MaterialAlertDialogBuilder(this)
            .setTitle(user == null ? "Новый пользователь" : "Изменить пользователя")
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
                      String address = value(email).trim(), displayName = value(name).trim();
                      if (!android.util.Patterns.EMAIL_ADDRESS.matcher(address).matches()
                          || address.length() > 254) {
                        email.setError("Проверьте email");
                        return;
                      }
                      if (displayName.isEmpty() || displayName.length() > 160) {
                        name.setError("ФИО от 1 до 160 символов");
                        return;
                      }
                      List<String> assigned = new ArrayList<>();
                      for (int i = 0; i < codes.length; i++)
                        if (roles.get(i).isChecked()) assigned.add(codes[i]);
                      if (assigned.isEmpty()) {
                        roles.get(0).setError("Выберите хотя бы одну роль");
                        return;
                      }
                      Map<String, Object> values = new HashMap<>();
                      values.put("email", address);
                      values.put("displayName", displayName);
                      values.put("roles", assigned);
                      if (user == null) {
                        String secret = value(password);
                        String problem = Validation.passwordError(secret, address);
                        if (problem != null) {
                          password.setError(problem);
                          return;
                        }
                        values.put("temporaryPassword", secret);
                      } else {
                        values.put("enabled", enabled.isChecked());
                        values.put("version", user.version);
                      }
                      work(
                          () ->
                              app.client.execute(
                                  user == null
                                      ? app.client.api.createUser(values)
                                      : app.client.api.updateUser(user.id, values)),
                          done -> {
                            dialog.dismiss();
                            load();
                          });
                    }));
    showForm(dialog);
  }

  private void reset(User user) {
    View form = form(R.layout.dialog_reset);
    EditText password = input(form, R.id.reset_password, "");
    AlertDialog dialog =
        new MaterialAlertDialogBuilder(this)
            .setTitle("Сброс пароля: " + user.displayName)
            .setView(form)
            .setNegativeButton("Отмена", null)
            .setPositiveButton("Сбросить", null)
            .create();
    dialog.setOnShowListener(
        d ->
            dialog
                .getButton(AlertDialog.BUTTON_POSITIVE)
                .setOnClickListener(
                    v -> {
                      String secret = value(password);
                      String problem = Validation.passwordError(secret, user.email);
                      if (problem != null) {
                        password.setError(problem);
                        return;
                      }
                      work(
                          () ->
                              app.client.execute(
                                  app.client.api.resetPassword(
                                      user.id, Map.of("temporaryPassword", secret))),
                          done -> {
                            password.setText("");
                            dialog.dismiss();
                            notice(
                                "Временный пароль установлен. При входе пользователь должен его"
                                    + " заменить.");
                            load();
                          });
                    }));
    showForm(dialog);
  }
}
