package ru.mirea.rentalmarketplace.android.ui;

import android.content.Intent;
import android.os.Bundle;
import android.view.View;
import android.widget.EditText;
import java.util.Map;
import ru.mirea.rentalmarketplace.android.R;
import ru.mirea.rentalmarketplace.android.util.Validation;

public final class PasswordActivity extends BaseActivity {
  private boolean initialSaved;

  @Override
  protected void onCreate(Bundle state) {
    super.onCreate(state);
    if (user() == null) return;
    boolean initial = user().passwordChangeRequired;
    initialSaved = state != null && state.getBoolean("initialSaved");
    title(initial ? "Смените временный пароль" : "Смена пароля");
    if (initialSaved) {
      continueAfterInitialChange();
      return;
    }
    View form = screen(R.layout.form_password);
    EditText current = input(form, R.id.password_current, "");
    ((View) current.getTag()).setVisibility(initial ? View.GONE : View.VISIBLE);
    EditText next = input(form, R.id.password_next, "");
    EditText repeat = input(form, R.id.password_repeat, "");
    form.findViewById(R.id.password_logout).setVisibility(initial ? View.VISIBLE : View.GONE);
    click(
        form,
        R.id.password_save,
        () -> {
          String secret = value(next), old = initial ? "" : value(current);
          String problem = Validation.passwordError(secret, user().email);
          if (problem != null) {
            error(problem);
            return;
          }
          if (!secret.equals(value(repeat))) {
            error("Пароли не совпадают");
            return;
          }
          if (!initial && old.isEmpty()) {
            error("Введите текущий пароль");
            return;
          }
          work(
              () -> {
                if (initial) {
                  app.client.changeInitialPassword(secret);
                } else {
                  app.client.execute(
                      app.client.api.changePassword(
                          Map.of("currentPassword", old, "newPassword", secret)));
                  app.client.logout();
                }
                return true;
              },
              done -> {
                if (initial) {
                  initialSaved = true;
                  continueAfterInitialChange();
                  restore();
                } else login();
              });
        });
    if (initial)
      work(
          () -> app.client.execute(app.client.api.me()),
          profile -> {
            if (!profile.passwordChangeRequired) {
              initialSaved = true;
              continueAfterInitialChange();
              restore();
            }
          });
    if (initial)
      click(
          form,
          R.id.password_logout,
          () ->
              work(
                  () -> {
                    app.client.logout();
                    return true;
                  },
                  done -> login()));
  }

  private void continueAfterInitialChange() {
    View form = screen(R.layout.form_password_continue);
    click(form, R.id.password_continue, this::restore);
    click(
        form,
        R.id.password_logout,
        () ->
            work(
                () -> {
                  app.client.logout();
                  return true;
                },
                done -> login()));
  }

  private void restore() {
    work(
        () -> app.client.restoreSession(),
        restored -> {
          if (!restored) {
            login();
            return;
          }
          startActivity(
              new Intent(this, HomeActivity.class)
                  .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK));
          finish();
        });
  }

  @Override
  protected void onSaveInstanceState(Bundle out) {
    super.onSaveInstanceState(out);
    out.putBoolean("initialSaved", initialSaved);
  }
}
