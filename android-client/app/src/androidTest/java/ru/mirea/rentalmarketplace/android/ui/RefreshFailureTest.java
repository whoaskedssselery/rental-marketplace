package ru.mirea.rentalmarketplace.android.ui;

import static androidx.test.espresso.Espresso.onView;
import static androidx.test.espresso.assertion.ViewAssertions.matches;
import static androidx.test.espresso.matcher.ViewMatchers.*;
import static org.junit.Assert.*;

import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import com.google.gson.Gson;
import java.util.concurrent.TimeUnit;
import okhttp3.mockwebserver.MockResponse;
import okhttp3.mockwebserver.MockWebServer;
import org.junit.Test;
import org.junit.runner.RunWith;
import ru.mirea.rentalmarketplace.android.RentalApp;
import ru.mirea.rentalmarketplace.android.model.RentalDtos.AuthResult;
import ru.mirea.rentalmarketplace.android.net.ApiClient;
import ru.mirea.rentalmarketplace.android.security.SessionManager;
import ru.mirea.rentalmarketplace.android.security.TokenStore;

@RunWith(AndroidJUnit4.class)
public class RefreshFailureTest {
  @Test
  public void refreshServerFailureReturnsToLoginAndClearsSession() throws Exception {
    RentalApp app =
        (RentalApp)
            InstrumentationRegistry.getInstrumentation().getTargetContext().getApplicationContext();
    SessionManager originalSessions = app.sessions;
    ApiClient originalClient = app.client;
    MemoryStore store = new MemoryStore();
    SessionManager sessions = new SessionManager(store);
    AuthResult result =
        new Gson()
            .fromJson(
                "{\"accessToken\":\"synthetic-access\",\"refreshToken\":\"synthetic-refresh\","
                    + "\"user\":{\"id\":\"synthetic-user\",\"roles\":[\"ADMIN\"]}}",
                AuthResult.class);
    sessions.acceptLogin(sessions.beginLogin(), result);
    try (MockWebServer server = new MockWebServer()) {
      server.start();
      server.enqueue(new MockResponse().setResponseCode(401));
      server.enqueue(new MockResponse().setResponseCode(503));
      app.sessions = sessions;
      app.client = new ApiClient(server.url("/api/").toString(), sessions);
      try (ActivityScenario<ListingsActivity> scenario =
          ActivityScenario.launch(ListingsActivity.class)) {
        assertNotNull(server.takeRequest(5, TimeUnit.SECONDS));
        assertEquals("/api/auth/refresh", server.takeRequest(5, TimeUnit.SECONDS).getPath());
        for (int i = 0; i < 100; i++) {
          try {
            onView(withText("Войти")).check(matches(isDisplayed()));
            break;
          } catch (androidx.test.espresso.NoMatchingViewException missing) {
            if (i == 99) throw missing;
            Thread.sleep(100);
          }
        }
        onView(withText("Войти")).check(matches(isEnabled()));
        assertNull(sessions.snapshot().accessToken);
        assertNull(sessions.snapshot().refreshToken);
        assertNull(store.read());
        assertEquals(2, server.getRequestCount());
      }
    } finally {
      app.sessions = originalSessions;
      app.client = originalClient;
    }
  }

  private static final class MemoryStore implements TokenStore {
    private String value;

    public synchronized String read() {
      return value;
    }

    public synchronized void write(String token) {
      value = token;
    }

    public synchronized void clear() {
      value = null;
    }
  }
}
