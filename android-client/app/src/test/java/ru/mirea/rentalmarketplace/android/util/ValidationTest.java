package ru.mirea.rentalmarketplace.android.util;

import static org.junit.Assert.*;

import org.junit.Test;

public class ValidationTest {
  @Test
  public void passwordMatchesJavaServerRulesAndDoesNotTrim() {
    assertNull(Validation.passwordError("УчебныйПример42!", "demo@example.invalid"));
    assertNotNull(Validation.passwordError("short", "demo@example.invalid"));
    assertNotNull(Validation.passwordError("OnlyLettersHere", "demo@example.invalid"));
    assertNotNull(Validation.passwordError("ExampleDemo42!", "example@example.invalid"));
    assertNull(Validation.passwordError("Abcd!efgh1234", "abc@example.invalid"));
  }

  @Test
  public void rentalEndMustBeStrictlyAfterStart() {
    assertNull(Validation.dateError("2026-12-11", "2026-12-12"));
    assertNotNull(Validation.dateError("2026-12-11", "2026-12-11"));
    assertNotNull(Validation.dateError("2026-12-12", "2026-12-11"));
    assertNotNull(Validation.dateError("2026-02-30", "2026-12-11"));
    assertNotNull(Validation.dateError("", ""));
  }

  @Test
  public void tagsAreTrimmedDeduplicatedAndBounded() {
    assertEquals(
        java.util.Set.of("камера", "съёмка"), Validation.tags(" камера, , съёмка, камера "));
    assertThrows(IllegalArgumentException.class, () -> Validation.tags("x".repeat(51)));
    assertEquals(java.util.Set.of(), Validation.tags(" , "));
  }
}
