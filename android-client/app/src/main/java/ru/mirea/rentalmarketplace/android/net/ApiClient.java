package ru.mirea.rentalmarketplace.android.net;

import com.google.gson.Gson;
import java.io.IOException;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import retrofit2.Call;
import retrofit2.Response;
import retrofit2.Retrofit;
import retrofit2.converter.gson.GsonConverterFactory;
import ru.mirea.rentalmarketplace.android.model.RentalDtos.*;
import ru.mirea.rentalmarketplace.android.security.SessionManager;

public final class ApiClient {
  private final Object refreshLock = new Object();
  private final Object initialPasswordLock = new Object();
  private final ThreadLocal<Long> expectedGeneration = new ThreadLocal<>();
  private final SessionManager sessions;
  private final RentalApi publicApi;
  public final RentalApi api;
  private final Gson gson = new Gson();

  public ApiClient(String baseUrl, SessionManager sessions) {
    this.sessions = sessions;
    OkHttpClient transport =
        new OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .callTimeout(60, TimeUnit.SECONDS)
            .followRedirects(false)
            .followSslRedirects(false)
            .addInterceptor(
                chain ->
                    chain.proceed(
                        chain
                            .request()
                            .newBuilder()
                            .header("X-Correlation-ID", UUID.randomUUID().toString())
                            .build()))
            .build();
    publicApi = retrofit(baseUrl, transport);
    OkHttpClient authenticated =
        transport
            .newBuilder()
            .addInterceptor(
                chain -> {
                  SessionManager.Snapshot session = sessions.snapshot();
                  Long expected = expectedGeneration.get();
                  if (expected != null && expected != session.generation)
                    throw new IOException("Сессия изменена");
                  Request.Builder request =
                      chain.request().newBuilder().tag(SessionManager.Snapshot.class, session);
                  if (session.accessToken != null)
                    request.header("Authorization", "Bearer " + session.accessToken);
                  return chain.proceed(request.build());
                })
            .authenticator(
                (route, response) -> {
                  if (response.priorResponse() != null) return null; // Exactly one replay.
                  SessionManager.Snapshot original =
                      response.request().tag(SessionManager.Snapshot.class);
                  if (original == null || original.accessToken == null) return null;
                  synchronized (refreshLock) {
                    SessionManager.Snapshot current = sessions.snapshot();
                    if (current.generation != original.generation || current.refreshToken == null)
                      return null;
                    if (Objects.equals(current.accessToken, original.accessToken)
                        && !refresh(current)) return null;
                    current = sessions.snapshot();
                    if (current.generation != original.generation || current.accessToken == null)
                      return null;
                    return response
                        .request()
                        .newBuilder()
                        .header("Authorization", "Bearer " + current.accessToken)
                        .build();
                  }
                })
            .build();
    api = retrofit(baseUrl, authenticated);
  }

  private RentalApi retrofit(String base, OkHttpClient http) {
    return new Retrofit.Builder()
        .baseUrl(base)
        .client(http)
        .addConverterFactory(GsonConverterFactory.create(gson))
        .build()
        .create(RentalApi.class);
  }

  public <T> T withSession(long generation, java.util.concurrent.Callable<T> job) throws Exception {
    Long previous = expectedGeneration.get();
    expectedGeneration.set(generation);
    try {
      if (sessions.snapshot().generation != generation) throw new IOException("Сессия изменена");
      return job.call();
    } finally {
      if (previous == null) expectedGeneration.remove();
      else expectedGeneration.set(previous);
    }
  }

  public <T> T execute(Call<T> call) throws IOException {
    Response<T> response = call.execute();
    if (response.isSuccessful()) return response.body();
    String message =
        switch (response.code()) {
          case 401 -> "Сессия истекла. Войдите снова";
          case 403 -> "Недостаточно прав для этого действия";
          case 409 -> "Запись изменена. Обновите данные и повторите действие";
          default -> "Ошибка сервера (" + response.code() + ")";
        };
    if (response.errorBody() != null) {
      try (okhttp3.ResponseBody body = response.errorBody()) {
        try {
          ApiError error = gson.fromJson(body.string(), ApiError.class);
          if (error != null && error.message != null) message = error.message;
          if (error != null && error.validationErrors != null && !error.validationErrors.isEmpty())
            message += "\n" + String.join("\n", error.validationErrors.values());
        } catch (RuntimeException ignored) {
          /* HTTP status remains useful for non-JSON responses. */
        }
      }
    }
    throw new ApiException(response.code(), message);
  }

  public AuthResult login(String email, String password, long generation) throws IOException {
    AuthResult result =
        execute(
            publicApi.login(Map.of("email", email, "password", password, "clientType", "NATIVE")));
    if (result == null) throw new IOException("Сервер не вернул результат входа");
    if (!result.codeRequired && !sessions.acceptLogin(generation, result))
      throw new IOException("Попытка входа отменена");
    return result;
  }

  public void verify(String challenge, String code, long generation) throws IOException {
    AuthResult result =
        execute(
            publicApi.verifyCode(
                Map.of("challengeId", challenge, "code", code, "clientType", "NATIVE")));
    if (!sessions.acceptLogin(generation, result)) throw new IOException("Попытка входа отменена");
  }

  public boolean restoreSession() throws IOException {
    synchronized (refreshLock) {
      checkedSession();
      sessions.loadStoredToken();
      SessionManager.Snapshot session = checkedSession();
      return session.refreshToken != null && refresh(session);
    }
  }

  private boolean refresh(SessionManager.Snapshot original) throws IOException {
    // Refresh uses its own client. Every failure ends only the original session generation.
    try {
      Response<AuthResult> response =
          publicApi.refresh(Map.of("refreshToken", original.refreshToken)).execute();
      if (response.isSuccessful()) {
        if (sessions.rotate(original, response.body())) return true;
        if (sessions.snapshot().generation != original.generation) return false;
      }
      if (response.errorBody() != null) response.errorBody().close();
    } catch (IOException | RuntimeException failure) {
      // A transport failure during refresh is terminal, as required by KR4.
    }
    sessions.clear(original.generation);
    return false;
  }

  private SessionManager.Snapshot checkedSession() throws IOException {
    SessionManager.Snapshot session = sessions.snapshot();
    Long expected = expectedGeneration.get();
    if (expected != null && expected != session.generation)
      throw new IOException("Сессия изменена");
    return session;
  }

  public void changeInitialPassword(String newPassword) throws IOException {
    synchronized (initialPasswordLock) {
      // Reconcile before posting: a lost response or Activity recreation must not repeat a
      // completed change.
      checkedSession();
      User current = execute(api.me());
      if (current == null) throw new IOException("Не удалось получить профиль");
      if (current.passwordChangeRequired)
        execute(api.changeInitialPassword(Map.of("newPassword", newPassword)));
    }
  }

  public void logout() throws IOException {
    SessionManager.Snapshot previous = checkedSession();
    sessions.clear(previous.generation); // Local logout succeeds even when the server is offline.
    if (previous.refreshToken != null)
      execute(publicApi.logout(Map.of("refreshToken", previous.refreshToken)));
  }
}
