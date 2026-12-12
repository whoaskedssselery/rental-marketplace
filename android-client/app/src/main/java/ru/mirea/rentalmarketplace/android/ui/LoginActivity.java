package ru.mirea.rentalmarketplace.android.ui;

import android.content.Intent;
import android.os.Bundle;
import android.view.View;
import android.widget.EditText;
import ru.mirea.rentalmarketplace.android.R;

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
    View form = screen(R.layout.form_login);
    EditText email = input(form, R.id.login_email, "");
    EditText password = input(form, R.id.login_password, "");
    click(
        form,
        R.id.login_submit,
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
    click(
        form,
        R.id.login_restore,
        () ->
            work(
                () -> app.client.restoreSession(),
                restored -> {
                  if (restored) enter();
                  else error("Сохранённой сессии нет. Введите логин и пароль");
                }));
  }

  private void showCode(String challenge) {
    View form = screen(R.layout.form_code);
    EditText code = input(form, R.id.login_code, "");
    click(
        form,
        R.id.code_submit,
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
    click(form, R.id.code_back, this::showLogin);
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
