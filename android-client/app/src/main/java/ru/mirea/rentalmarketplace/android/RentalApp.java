package ru.mirea.rentalmarketplace.android;

import android.app.Application;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import ru.mirea.rentalmarketplace.android.net.ApiClient;
import ru.mirea.rentalmarketplace.android.security.EncryptedTokenStore;
import ru.mirea.rentalmarketplace.android.security.SessionManager;

public final class RentalApp extends Application {
  public final ExecutorService io = Executors.newFixedThreadPool(4);
  public SessionManager sessions;
  public ApiClient client;

  @Override
  public void onCreate() {
    super.onCreate();
    sessions = new SessionManager(new EncryptedTokenStore(this));
    client = new ApiClient(BuildConfig.API_BASE_URL, sessions);
  }
}
