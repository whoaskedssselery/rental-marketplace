package ru.mirea.rentalmarketplace.android.util;

import android.content.ContentResolver;
import android.net.Uri;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;

public final class DocumentFiles {
  private DocumentFiles() {}

  public static byte[] readCsv(ContentResolver resolver, Uri uri) throws IOException {
    try (InputStream input = resolver.openInputStream(uri);
        ByteArrayOutputStream output = new ByteArrayOutputStream()) {
      if (input == null) throw new IOException("Не удалось открыть выбранный файл");
      byte[] buffer = new byte[8192];
      int count;
      while ((count = input.read(buffer)) != -1) {
        if (output.size() + count > 5 * 1024 * 1024)
          throw new IllegalArgumentException("CSV должен быть не больше 5 МБ");
        output.write(buffer, 0, count);
      }
      if (output.size() == 0) throw new IllegalArgumentException("Выбран пустой CSV-файл");
      return output.toByteArray();
    }
  }

  public static void write(ContentResolver resolver, Uri uri, InputStream input)
      throws IOException {
    try (OutputStream output = resolver.openOutputStream(uri, "wt")) {
      if (output == null) throw new IOException("Не удалось открыть файл для записи");
      byte[] buffer = new byte[8192];
      int count;
      while ((count = input.read(buffer)) != -1) output.write(buffer, 0, count);
    }
  }
}
