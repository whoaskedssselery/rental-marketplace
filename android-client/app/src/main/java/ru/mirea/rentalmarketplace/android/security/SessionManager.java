package ru.mirea.rentalmarketplace.android.security;

import java.io.IOException;
import ru.mirea.rentalmarketplace.android.model.RentalDtos.AuthResult;
import ru.mirea.rentalmarketplace.android.model.RentalDtos.User;

/** Generation checks prevent a delayed login/refresh from reviving a logged-out session. */
public final class SessionManager {
  public static final class Snapshot {
    public final long generation;
    public final String accessToken, refreshToken;
    public final User user;

    Snapshot(long generation, String accessToken, String refreshToken, User user) {
      this.generation = generation;
      this.accessToken = accessToken;
      this.refreshToken = refreshToken;
      this.user = user;
    }
  }

  private final TokenStore store;
  private Snapshot current = new Snapshot(0, null, null, null);

  public SessionManager(TokenStore store) {
    this.store = store;
  }

  public synchronized Snapshot snapshot() {
    return current;
  }

  public synchronized void loadStoredToken() throws IOException {
    if (current.user == null && current.refreshToken == null)
      current = new Snapshot(current.generation, null, store.read(), null);
  }

  public synchronized long beginLogin() throws IOException {
    clear(current.generation);
    return current.generation;
  }

  public synchronized boolean acceptLogin(long generation, AuthResult result) throws IOException {
    if (generation != current.generation) return false;
    requireComplete(result);
    store.write(result.refreshToken);
    current = new Snapshot(generation, result.accessToken, result.refreshToken, result.user);
    return true;
  }

  public synchronized boolean rotate(Snapshot original, AuthResult result) throws IOException {
    if (original.generation != current.generation
        || !java.util.Objects.equals(original.refreshToken, current.refreshToken)) return false;
    requireComplete(result);
    store.write(result.refreshToken);
    current =
        new Snapshot(current.generation, result.accessToken, result.refreshToken, result.user);
    return true;
  }

  public synchronized void clear(long generation) throws IOException {
    if (generation != current.generation) return;
    current = new Snapshot(current.generation + 1, null, null, null);
    store.clear();
  }

  private static void requireComplete(AuthResult result) throws IOException {
    if (result == null
        || result.user == null
        || result.accessToken == null
        || result.refreshToken == null
        || result.accessToken.isBlank()
        || result.refreshToken.isBlank()) throw new IOException("Сервер вернул неполную сессию");
  }
}
