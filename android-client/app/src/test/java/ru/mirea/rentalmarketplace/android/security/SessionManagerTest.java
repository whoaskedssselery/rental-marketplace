package ru.mirea.rentalmarketplace.android.security;

import static org.junit.Assert.*;

import java.io.IOException;
import org.junit.Test;
import ru.mirea.rentalmarketplace.android.model.RentalDtos.*;

public class SessionManagerTest {
  public static class MemoryStore implements TokenStore {
    public String token;

    @Override
    public String read() {
      return token;
    }

    @Override
    public void write(String token) throws IOException {
      this.token = token;
    }

    @Override
    public void clear() {
      token = null;
    }
  }

  public static AuthResult result(String token) {
    AuthResult result = new AuthResult();
    result.accessToken = "test-access-" + token;
    result.refreshToken = "test-refresh-" + token;
    result.user = new User();
    result.user.id = "synthetic-user";
    result.user.roles = java.util.Set.of("RENTER");
    return result;
  }

  @Test
  public void logoutPreventsDelayedLoginOrRefreshFromRevivingSession() throws Exception {
    MemoryStore store = new MemoryStore();
    SessionManager sessions = new SessionManager(store);
    long generation = sessions.beginLogin();
    sessions.acceptLogin(generation, result("old"));
    SessionManager.Snapshot original = sessions.snapshot();
    sessions.clear(generation);
    assertFalse(sessions.rotate(original, result("late")));
    assertFalse(sessions.acceptLogin(generation, result("late-login")));
    assertNull(sessions.snapshot().accessToken);
    assertNull(store.token);
  }

  @Test
  public void oldRefreshCannotOverwriteNewLoginEvenForTheSameUser() throws Exception {
    SessionManager sessions = new SessionManager(new MemoryStore());
    sessions.acceptLogin(sessions.beginLogin(), result("old"));
    SessionManager.Snapshot original = sessions.snapshot();
    sessions.acceptLogin(sessions.beginLogin(), result("new"));
    assertFalse(sessions.rotate(original, result("late")));
    assertEquals("test-access-new", sessions.snapshot().accessToken);
  }

  @Test
  public void rotatingRejectsAlreadyConsumedRefreshAndPersistsOnlyRefresh() throws Exception {
    MemoryStore store = new MemoryStore();
    SessionManager sessions = new SessionManager(store);
    sessions.acceptLogin(sessions.beginLogin(), result("one"));
    SessionManager.Snapshot original = sessions.snapshot();
    assertTrue(sessions.rotate(original, result("two")));
    assertFalse(sessions.rotate(original, result("three")));
    assertEquals("test-refresh-two", store.token);
  }

  @Test
  public void incompleteServerResponseIsNotAnAuthenticatedSession() throws Exception {
    SessionManager sessions = new SessionManager(new MemoryStore());
    assertThrows(IOException.class, () -> sessions.acceptLogin(0, new AuthResult()));
    assertNull(sessions.snapshot().user);
  }
}
