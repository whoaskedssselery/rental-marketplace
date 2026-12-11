package ru.mirea.rentalmarketplace.android.security;

import java.io.IOException;

/** The only persistent session value is the encrypted refresh token. */
public interface TokenStore {
  String read() throws IOException;

  void write(String token) throws IOException;

  void clear() throws IOException;
}
