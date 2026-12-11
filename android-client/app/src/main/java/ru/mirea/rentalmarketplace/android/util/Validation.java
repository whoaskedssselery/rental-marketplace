package ru.mirea.rentalmarketplace.android.util;

import java.time.LocalDate;
import java.util.LinkedHashSet;
import java.util.Set;

public final class Validation {
  private Validation() {}

  public static String passwordError(String password, String email) {
    if (password == null || password.length() < 12 || password.length() > 128)
      return "Пароль должен содержать от 12 до 128 символов";
    if (!password.chars().anyMatch(Character::isUpperCase)
        || !password.chars().anyMatch(Character::isLowerCase)
        || !password.chars().anyMatch(Character::isDigit)
        || !password.chars().anyMatch(c -> !Character.isLetterOrDigit(c)))
      return "Нужны заглавная и строчная буквы, цифра и специальный символ";
    String local = email == null ? "" : email.split("@", 2)[0];
    if (local.length() >= 4
        && password
            .toLowerCase(java.util.Locale.ROOT)
            .contains(local.toLowerCase(java.util.Locale.ROOT)))
      return "Пароль не должен содержать логин";
    return null;
  }

  public static String dateError(String start, String end) {
    try {
      if (!LocalDate.parse(end).isAfter(LocalDate.parse(start)))
        return "Конец аренды должен быть позже начала";
      return null;
    } catch (RuntimeException error) {
      return "Укажите даты в формате ГГГГ-ММ-ДД";
    }
  }

  public static Set<String> tags(String value) {
    Set<String> tags = new LinkedHashSet<>();
    for (String part : value.split(",")) if (!part.trim().isEmpty()) tags.add(part.trim());
    if (tags.size() > 20 || tags.stream().anyMatch(tag -> tag.length() > 50))
      throw new IllegalArgumentException("Не более 20 тегов, каждый до 50 символов");
    return tags;
  }
}
