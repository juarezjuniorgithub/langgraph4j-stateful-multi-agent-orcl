package com.oracle.dev.jdbc.util;

import java.time.LocalDate;

public final class DateUtils {

  private DateUtils() {
  }

  public static String defaultDate() {
    return LocalDate.now().plusDays(1).toString();
  }

  public static String normalizeDate(String date) {
    if (date == null || date.isBlank()) {
      return defaultDate();
    }
    return LocalDate.parse(date.trim()).toString();
  }
}
