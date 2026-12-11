package ru.mirea.rentalmarketplace.android.security;

import static org.junit.Assert.*;

import android.content.Context;
import android.content.ContextWrapper;
import android.content.SharedPreferences;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import org.junit.Test;
import org.junit.runner.RunWith;

@RunWith(AndroidJUnit4.class)
public class EncryptedTokenStoreTest {
  @Test
  public void tokenIsEncryptedWithRandomIvAndCanBeCleared() throws Exception {
    Context original = InstrumentationRegistry.getInstrumentation().getTargetContext();
    Context context =
        new ContextWrapper(original) {
          @Override
          public SharedPreferences getSharedPreferences(String name, int mode) {
            return super.getSharedPreferences("unit_test_" + name, mode);
          }
        };
    EncryptedTokenStore store = new EncryptedTokenStore(context);
    String fixture = "synthetic-refresh-fixture-not-a-real-token";
    try {
      store.write(fixture);
      String first =
          context
              .getSharedPreferences("encrypted_session", Context.MODE_PRIVATE)
              .getString("refresh", null);
      assertNotNull(first);
      assertFalse(first.contains(fixture));
      assertEquals(fixture, store.read());
      store.write(fixture);
      String second =
          context
              .getSharedPreferences("encrypted_session", Context.MODE_PRIVATE)
              .getString("refresh", null);
      assertNotEquals(first, second);
      assertEquals(fixture, store.read());
      store.clear();
      assertNull(store.read());
    } finally {
      store.clear();
    }
  }
}
