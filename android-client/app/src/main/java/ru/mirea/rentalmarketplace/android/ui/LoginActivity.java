package ru.mirea.rentalmarketplace.android.ui;

import android.content.Intent;
import android.os.Bundle;
import android.text.InputType;
import android.view.View;
import android.widget.EditText;
import android.widget.LinearLayout;

public final class LoginActivity extends BaseActivity {
  private long loginGeneration;

  @Override
  protected boolean authenticated() {
    return false;
  }

  @Override
  protected void onCreate(Bundle state) {
    super.onCreate(state);
    title("Вход");
    showLogin();
    if (app.sessions.snapshot().user != null) enter();
    else
      work(
          () -> app.client.restoreSession(),
          restored -> {
            if (restored) enter();
          });
  }

  private void showLogin() {
    LinearLayout form = screen();
    heading(form, "Маркетплейс аренды");
    text(form, "Войдите в свою учётную запись");
    EditText email =
        field(
            form,
            "Email",
            "",
            InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS);
    EditText password =
        field(
            form, "Пароль", "", InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
    password.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS);
    button(
        form,
        "Войти",
        () -> {
          String address = value(email).trim(), secret = value(password);
          if (!android.util.Patterns.EMAIL_ADDRESS.matcher(address).matches() || secret.isEmpty()) {
            error("Введите корректный email и пароль");
            return;
          }
          work(
              () -> {
                loginGeneration = app.sessions.beginLogin();
                return app.client.login(address, secret, loginGeneration);
              },
              result -> {
                password.setText("");
                if (result.codeRequired) showCode(result.challengeId);
                else enter();
              });
        });
    button(
        form,
        "Восстановить сессию",
        () ->
            work(
                () -> app.client.restoreSession(),
                restored -> {
                  if (restored) enter();
                  else error("Сохранённой сессии нет. Введите логин и пароль");
                }));
  }

  private void showCode(String challenge) {
    LinearLayout form = screen();
    heading(form, "Код из письма");
    text(form, "Введите шестизначный код подтверждения входа");
    EditText code = field(form, "Код", "", InputType.TYPE_CLASS_NUMBER);
    button(
        form,
        "Подтвердить",
        () -> {
          String digits = value(code).trim();
          if (!digits.matches("[0-9]{6}")) {
            error("Введите 6 цифр из письма");
            return;
          }
          work(
              () -> {
                app.client.verify(challenge, digits, loginGeneration);
                return true;
              },
              result -> enter());
        });
    button(form, "Назад ко входу", this::showLogin);
  }

  private void enter() {
    Class<?> target =
        app.sessions.snapshot().user.passwordChangeRequired
            ? PasswordActivity.class
            : HomeActivity.class;
    startActivity(
        new Intent(this, target)
            .putExtra("initial", true)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK));
    finish();
  }
}
