package com.oracle.dev.jdbc.util;

import java.time.LocalDate;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class DateUtilsTests {

  @Test
  void normalizesBlankDatesToTomorrow() {
    assertEquals(LocalDate.now().plusDays(1).toString(), DateUtils.normalizeDate(null));
    assertEquals(LocalDate.now().plusDays(1).toString(), DateUtils.normalizeDate("  "));
  }

  @Test
  void normalizesIsoDates() {
    assertEquals("2026-10-05", DateUtils.normalizeDate("2026-10-05"));
    assertEquals("2026-10-05", DateUtils.normalizeDate(" 2026-10-05 "));
  }

  @Test
  void rejectsInvalidDates() {
    assertThrows(java.time.format.DateTimeParseException.class, () -> DateUtils.normalizeDate("05/10/2026"));
  }
}
