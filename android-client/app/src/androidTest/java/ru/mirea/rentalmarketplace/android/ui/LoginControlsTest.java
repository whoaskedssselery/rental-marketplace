package ru.mirea.rentalmarketplace.android.ui;

import static androidx.test.espresso.Espresso.onView;
import static androidx.test.espresso.assertion.ViewAssertions.matches;
import static androidx.test.espresso.matcher.ViewMatchers.*;
import static org.hamcrest.Matchers.allOf;

import android.widget.EditText;
import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import org.junit.Test;
import org.junit.runner.RunWith;
import ru.mirea.rentalmarketplace.android.RentalApp;

@RunWith(AndroidJUnit4.class)
public class LoginControlsTest {
  @Test
  public void initialSessionCheckAndRecreationLeaveBothInputsEnabled() throws Exception {
    RentalApp app =
        (RentalApp)
            InstrumentationRegistry.getInstrumentation().getTargetContext().getApplicationContext();
    app.sessions.clear(app.sessions.snapshot().generation);
    try (ActivityScenario<LoginActivity> scenario = ActivityScenario.launch(LoginActivity.class)) {
      // Espresso waits for the main thread; poll only the app's asynchronous restore completion.
      for (int i = 0; i < 50; i++) {
        final boolean[] busy = {true};
        scenario.onActivity(activity -> busy[0] = activity.busy);
        if (!busy[0]) break;
        Thread.sleep(100);
      }
      assertInputs();
      scenario.recreate();
      for (int i = 0; i < 50; i++) {
        final boolean[] busy = {true};
        scenario.onActivity(activity -> busy[0] = activity.busy);
        if (!busy[0]) break;
        Thread.sleep(100);
      }
      assertInputs();
    }
  }

  private void assertInputs() {
    onView(allOf(isAssignableFrom(EditText.class), withHint("Email"))).check(matches(isEnabled()));
    onView(allOf(isAssignableFrom(EditText.class), withHint("Пароль"))).check(matches(isEnabled()));
    onView(withText("Войти")).check(matches(isEnabled()));
  }
}
