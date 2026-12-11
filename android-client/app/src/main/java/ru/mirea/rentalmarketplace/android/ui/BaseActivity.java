package ru.mirea.rentalmarketplace.android.ui;

import android.content.Intent;
import android.os.Bundle;
import android.view.View;
import android.view.ViewGroup;
import android.widget.*;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;
import com.google.android.material.appbar.MaterialToolbar;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.textfield.TextInputEditText;
import com.google.android.material.textfield.TextInputLayout;
import java.io.IOException;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.Consumer;
import ru.mirea.rentalmarketplace.android.R;
import ru.mirea.rentalmarketplace.android.RentalApp;
import ru.mirea.rentalmarketplace.android.model.RentalDtos.User;
import ru.mirea.rentalmarketplace.android.net.ApiException;

public abstract class BaseActivity extends AppCompatActivity {
  protected RentalApp app;
  protected FrameLayout content;
  protected LinearLayout column;
  protected boolean busy;
  private AlertDialog activeForm;
  private final Map<View, Boolean> enabled = new LinkedHashMap<>();

  protected boolean authenticated() {
    return true;
  }

  @Override
  protected void onCreate(Bundle state) {
    super.onCreate(state);
    app = (RentalApp) getApplication();
    WindowCompat.setDecorFitsSystemWindows(getWindow(), false);
    setContentView(R.layout.activity_base);
    ViewCompat.setOnApplyWindowInsetsListener(
        findViewById(R.id.root),
        (view, insets) -> {
          Insets bars =
              insets.getInsets(
                  WindowInsetsCompat.Type.systemBars() | WindowInsetsCompat.Type.displayCutout());
          Insets ime = insets.getInsets(WindowInsetsCompat.Type.ime());
          view.setPadding(bars.left, bars.top, bars.right, Math.max(bars.bottom, ime.bottom));
          return insets;
        });
    content = findViewById(R.id.content);
    MaterialToolbar toolbar = findViewById(R.id.toolbar);
    if (!(this instanceof LoginActivity) && !(this instanceof HomeActivity)) {
      toolbar.setNavigationIcon(R.drawable.ic_back);
      toolbar.setNavigationContentDescription(R.string.back);
      toolbar.setNavigationOnClickListener(v -> getOnBackPressedDispatcher().onBackPressed());
    }
    if (authenticated() && user() == null) login();
  }

  @Override
  protected void onResume() {
    super.onResume();
    if (authenticated()) {
      if (user() == null) login();
      else if (user().passwordChangeRequired && !(this instanceof PasswordActivity)) {
        startActivity(new Intent(this, PasswordActivity.class).putExtra("initial", true));
        finish();
      }
    }
  }

  protected User user() {
    return app.sessions.snapshot().user;
  }

  protected void title(String value) {
    ((MaterialToolbar) findViewById(R.id.toolbar)).setTitle(value);
  }

  protected void login() {
    startActivity(
        new Intent(this, LoginActivity.class)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK));
    finish();
  }

  protected void open(Class<?> activity) {
    startActivity(new Intent(this, activity));
  }

  protected int dp(int value) {
    return Math.round(value * getResources().getDisplayMetrics().density);
  }

  protected LinearLayout screen() {
    content.removeAllViews();
    ScrollView scroll = new ScrollView(this);
    scroll.setFillViewport(true);
    column = new LinearLayout(this);
    column.setOrientation(LinearLayout.VERTICAL);
    column.setPadding(dp(16), dp(12), dp(16), dp(24));
    scroll.addView(column);
    content.addView(scroll);
    return column;
  }

  protected TextView text(LinearLayout target, String value) {
    TextView view = new TextView(this);
    view.setText(value);
    view.setTextAppearance(com.google.android.material.R.style.TextAppearance_Material3_BodyLarge);
    view.setTextColor(getColor(R.color.text));
    LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, -2);
    params.bottomMargin = dp(12);
    target.addView(view, params);
    return view;
  }

  protected void heading(LinearLayout target, String value) {
    TextView view = text(target, value);
    view.setTextAppearance(com.google.android.material.R.style.TextAppearance_Material3_TitleLarge);
  }

  protected MaterialButton button(LinearLayout target, String label, Runnable action) {
    MaterialButton button = new MaterialButton(this);
    button.setText(label);
    button.setAllCaps(false);
    button.setMinHeight(dp(48));
    LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, -2);
    params.bottomMargin = dp(8);
    target.addView(button, params);
    button.setOnClickListener(
        v -> {
          if (!busy) action.run();
        });
    return button;
  }

  protected TextInputEditText field(LinearLayout target, String label, String value, int type) {
    TextInputLayout wrapper = new TextInputLayout(this);
    wrapper.setHint(label);
    TextInputEditText input = new TextInputEditText(wrapper.getContext());
    input.setInputType(type);
    input.setText(value == null ? "" : value);
    input.setSaveEnabled(false); // Passwords/forms never enter instance-state bundles.
    wrapper.addView(input);
    input.setTag(wrapper);
    LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, -2);
    params.bottomMargin = dp(12);
    target.addView(wrapper, params);
    return input;
  }

  protected Spinner choice(LinearLayout target, String label, String[] values, int selected) {
    text(target, label);
    Spinner spinner = new Spinner(this);
    spinner.setAdapter(
        new ArrayAdapter<>(this, android.R.layout.simple_spinner_dropdown_item, values));
    spinner.setSelection(Math.max(0, selected));
    spinner.setMinimumHeight(dp(48));
    target.addView(spinner, new LinearLayout.LayoutParams(-1, -2));
    return spinner;
  }

  protected CheckBox check(LinearLayout target, String label, boolean checked) {
    com.google.android.material.checkbox.MaterialCheckBox view =
        new com.google.android.material.checkbox.MaterialCheckBox(this);
    view.setText(label);
    view.setChecked(checked);
    view.setMinHeight(dp(48));
    target.addView(view);
    return view;
  }

  protected String value(EditText input) {
    return input.getText().toString();
  }

  protected void action(String label, Runnable action) {
    ((MaterialToolbar) findViewById(R.id.toolbar))
        .getMenu()
        .add(label)
        .setOnMenuItemClickListener(
            item -> {
              if (!busy) action.run();
              return true;
            });
  }

  protected void onWorkFinished() {}

  protected void showForm(AlertDialog dialog) {
    activeForm = dialog;
    dialog.setOnDismissListener(
        ignored -> {
          if (activeForm == dialog) activeForm = null;
        });
    dialog.show();
  }

  @Override
  protected void onDestroy() {
    if (activeForm != null) activeForm.dismiss();
    super.onDestroy();
  }

  protected void error(String message) {
    TextView error = findViewById(R.id.error);
    error.setText(message);
    error.setVisibility(View.VISIBLE);
    if (activeForm != null && activeForm.isShowing()) notice(message);
  }

  protected void confirm(String message, Runnable action) {
    new MaterialAlertDialogBuilder(this)
        .setTitle("Подтверждение")
        .setMessage(message)
        .setNegativeButton("Отмена", null)
        .setPositiveButton("Подтвердить", (d, w) -> action.run())
        .show();
  }

  protected void notice(String message) {
    new MaterialAlertDialogBuilder(this).setMessage(message).setPositiveButton("ОК", null).show();
  }

  @FunctionalInterface
  protected interface Job<T> {
    T run() throws Exception;
  }

  protected <T> void work(Job<T> job, Consumer<T> done) {
    if (busy || isFinishing()) return;
    busy = true;
    findViewById(R.id.error).setVisibility(View.GONE);
    findViewById(R.id.progress).setVisibility(View.VISIBLE);
    enabled.clear();
    captureEnabled(content);
    enabled.keySet().forEach(view -> view.setEnabled(false));
    long generation = app.sessions.snapshot().generation;
    app.io.execute(
        () -> {
          T result = null;
          Exception failure = null;
          try {
            result = authenticated() ? app.client.withSession(generation, job::run) : job.run();
          } catch (Exception e) {
            failure = e;
            if (authenticated() && e instanceof ApiException && ((ApiException) e).status == 401) {
              try {
                app.sessions.clear(generation);
              } catch (IOException ignored) {
                /* Memory already cleared. */
              }
            }
          }
          final T completed = result;
          final Exception error = failure;
          runOnUiThread(
              () -> {
                if (isFinishing() || isDestroyed()) return;
                busy = false;
                enabled.forEach(View::setEnabled);
                enabled.clear();
                findViewById(R.id.progress).setVisibility(View.GONE);
                onWorkFinished();
                if (authenticated() && app.sessions.snapshot().generation != generation) {
                  login();
                  return;
                }
                if (error == null) done.accept(completed);
                else if (error instanceof ApiException
                    && ((ApiException) error).status == 401
                    && authenticated()) {
                  login();
                } else
                  error(
                      error instanceof ApiException || error instanceof IllegalArgumentException
                          ? error.getMessage()
                          : "Не удалось выполнить действие. Проверьте соединение и повторите"
                              + " попытку");
              });
        });
  }

  private void captureEnabled(View view) {
    enabled.put(view, view.isEnabled());
    if (view instanceof ViewGroup group)
      for (int i = 0; i < group.getChildCount(); i++) captureEnabled(group.getChildAt(i));
  }
}
