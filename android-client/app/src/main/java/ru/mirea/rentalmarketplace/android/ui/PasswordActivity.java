package ru.mirea.rentalmarketplace.android.ui;

import android.content.Intent;
import android.os.Bundle;
import android.text.InputType;
import android.widget.EditText;
import android.widget.LinearLayout;
import java.util.Map;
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
    LinearLayout form = screen();
    text(form, "От 12 до 128 символов: заглавная и строчная буквы, цифра и специальный символ.");
    int type = InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD;
    EditText current = initial ? null : field(form, "Текущий пароль", "", type);
    EditText next = field(form, "Новый пароль", "", type);
    EditText repeat = field(form, "Повторите новый пароль", "", type);
    button(
        form,
        "Сохранить пароль",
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
      button(
          form,
          "Выйти",
          () ->
              work(
                  () -> {
                    app.client.logout();
                    return true;
                  },
                  done -> login()));
  }

  private void continueAfterInitialChange() {
    LinearLayout form = screen();
    text(form, "Пароль изменён. Обновите сессию, чтобы продолжить работу.");
    button(form, "Продолжить", this::restore);
    button(
        form,
        "Выйти",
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
