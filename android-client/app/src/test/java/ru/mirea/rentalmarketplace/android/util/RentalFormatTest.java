package ru.mirea.rentalmarketplace.android.util;

import static org.junit.Assert.*;

import org.junit.Test;

public class RentalFormatTest {
  @Test
  public void statusesAndPrioritiesHaveRentalLabels() {
    assertEquals("В аренде", RentalFormat.label("ACTIVE"));
    assertEquals("Срочный", RentalFormat.label("URGENT"));
    assertEquals("Не применяется", RentalFormat.label("NOT_APPLICABLE"));
    assertEquals("FUTURE_STATUS", RentalFormat.label("FUTURE_STATUS"));
    assertEquals("—", RentalFormat.label(null));
  }

  @Test
  public void datesHandleValidMissingAndUnknownValues() {
    assertEquals("11.12.2026", RentalFormat.date("2026-12-11"));
    assertEquals("—", RentalFormat.date(null));
    assertEquals("unexpected", RentalFormat.date("unexpected"));
  }

  @Test
  public void moneyPreservesDecimals() {
    String result = RentalFormat.money(new java.math.BigDecimal("1500.50"));
    assertTrue(result.endsWith(",50 руб."));
    assertEquals("—", RentalFormat.money(null));
  }
}
