package ru.mirea.rentalmarketplace.android.security;

import android.content.Context;
import android.content.SharedPreferences;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import android.util.Base64;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.KeyStore;
import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;

/** Android Keystore key cannot be exported; GCM authenticates both token and app namespace. */
public final class EncryptedTokenStore implements TokenStore {
  private static final String ALIAS = "rental.refresh.aes.v1";
  private final SharedPreferences preferences;
  private final byte[] aad;

  public EncryptedTokenStore(Context context) {
    preferences = context.getSharedPreferences("encrypted_session", Context.MODE_PRIVATE);
    aad = context.getPackageName().getBytes(StandardCharsets.UTF_8);
  }

  private SecretKey key() throws GeneralSecurityException, IOException {
    KeyStore store = KeyStore.getInstance("AndroidKeyStore");
    store.load(null);
    if (store.containsAlias(ALIAS)) return (SecretKey) store.getKey(ALIAS, null);
    KeyGenerator generator =
        KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore");
    generator.init(
        new KeyGenParameterSpec.Builder(
                ALIAS, KeyProperties.PURPOSE_ENCRYPT | KeyProperties.PURPOSE_DECRYPT)
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .setRandomizedEncryptionRequired(true)
            .build());
    return generator.generateKey();
  }

  @Override
  public String read() throws IOException {
    String encoded = preferences.getString("refresh", null);
    if (encoded == null) return null;
    try {
      String[] parts = encoded.split(":", -1);
      if (parts.length != 2) throw new GeneralSecurityException("Invalid encrypted session");
      Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
      cipher.init(
          Cipher.DECRYPT_MODE,
          key(),
          new GCMParameterSpec(128, Base64.decode(parts[0], Base64.NO_WRAP)));
      cipher.updateAAD(aad);
      return new String(
          cipher.doFinal(Base64.decode(parts[1], Base64.NO_WRAP)), StandardCharsets.UTF_8);
    } catch (GeneralSecurityException | IllegalArgumentException error) {
      clear();
      return null; // Invalidated key/ciphertext is never treated as an authenticated session.
    }
  }

  @Override
  public void write(String token) throws IOException {
    try {
      Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
      cipher.init(Cipher.ENCRYPT_MODE, key());
      cipher.updateAAD(aad);
      String encoded =
          Base64.encodeToString(cipher.getIV(), Base64.NO_WRAP)
              + ":"
              + Base64.encodeToString(
                  cipher.doFinal(token.getBytes(StandardCharsets.UTF_8)), Base64.NO_WRAP);
      if (!preferences.edit().putString("refresh", encoded).commit())
        throw new IOException("Не удалось сохранить защищённую сессию");
    } catch (GeneralSecurityException error) {
      throw new IOException("Не удалось зашифровать сессию", error);
    }
  }

  @Override
  public void clear() throws IOException {
    if (!preferences.edit().clear().commit())
      throw new IOException("Не удалось удалить локальную сессию");
  }
}
