package ru.mirea.rentalmarketplace.android.net;

import java.io.IOException;

public final class ApiException extends IOException {
  public final int status;

  public ApiException(int status, String message) {
    super(message);
    this.status = status;
  }
}
