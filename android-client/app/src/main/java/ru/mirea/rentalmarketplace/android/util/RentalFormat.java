package ru.mirea.rentalmarketplace.android.util;

import java.math.BigDecimal;
import java.text.NumberFormat;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Locale;
import java.util.Map;

public final class RentalFormat {
  private RentalFormat() {}

  public static final String[] STATUSES = {
    "NEW", "CONFIRMED", "ACTIVE", "COMPLETED", "CANCELLED", "REJECTED"
  };
  private static final Map<String, String> LABELS =
      Map.ofEntries(
          Map.entry("NEW", "Новая"),
          Map.entry("CONFIRMED", "Подтверждена"),
          Map.entry("ACTIVE", "В аренде"),
          Map.entry("COMPLETED", "Завершена"),
          Map.entry("CANCELLED", "Отменена"),
          Map.entry("REJECTED", "Отклонена"),
          Map.entry("URGENT", "Срочный"),
          Map.entry("NOT_APPLICABLE", "Не применяется"),
          Map.entry("LOW", "Низкий"),
          Map.entry("NORMAL", "Обычный"),
          Map.entry("HIGH", "Высокий"),
          Map.entry("ADMIN", "Администратор"),
          Map.entry("OWNER", "Владелец"),
          Map.entry("RENTER", "Арендатор"));

  public static String label(String value) {
    return value == null ? "—" : LABELS.getOrDefault(value, value);
  }

  public static String money(BigDecimal value) {
    if (value == null) return "—";
    NumberFormat format = NumberFormat.getNumberInstance(Locale.forLanguageTag("ru-RU"));
    format.setMinimumFractionDigits(2);
    format.setMaximumFractionDigits(2);
    return format.format(value) + " руб.";
  }

  public static String date(String value) {
    if (value == null || value.isBlank()) return "—";
    try {
      return LocalDate.parse(value).format(DateTimeFormatter.ofPattern("dd.MM.uuuu"));
    } catch (RuntimeException ignored) {
      return value;
    }
  }

  public static String time(String value) {
    if (value == null) return "—";
    try {
      return DateTimeFormatter.ofPattern("dd.MM.uuuu HH:mm")
          .withZone(ZoneId.systemDefault())
          .format(Instant.parse(value));
    } catch (RuntimeException ignored) {
      return value;
    }
  }
}
