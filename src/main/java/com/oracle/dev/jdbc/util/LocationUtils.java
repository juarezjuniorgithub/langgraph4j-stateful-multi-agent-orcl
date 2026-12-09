package com.oracle.dev.jdbc.util;

import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public final class LocationUtils {

  private static final Pattern COORDINATES = Pattern
      .compile("^\\s*(-?\\d+(?:\\.\\d+)?)\\s*,\\s*(-?\\d+(?:\\.\\d+)?)\\s*$");
  private static final int MAX_SLUG_LENGTH = 80;

  private LocationUtils() {
  }

  public static boolean isCoordinates(String location) {
    try {
      return parseCoordinates(location).isPresent();
    } catch (IllegalArgumentException ignored) {
      return false;
    }
  }

  public static Optional<double[]> parseCoordinates(String location) {
    if (location == null) {
      return Optional.empty();
    }
    Matcher matcher = COORDINATES.matcher(location);
    if (!matcher.matches()) {
      return Optional.empty();
    }
    double latitude = Double.parseDouble(matcher.group(1));
    double longitude = Double.parseDouble(matcher.group(2));
    validateCoordinates(latitude, longitude);
    return Optional.of(new double[] { latitude, longitude });
  }

  /**
   * Normalizes a user-supplied location for use by external services and memory
   * identifiers.
   */
  public static String requireLocation(String location) {
    String normalized = location == null ? "" : location.trim();
    if (normalized.isEmpty()) {
      throw new IllegalArgumentException("Location is required");
    }
    if (COORDINATES.matcher(normalized).matches()) {
      parseCoordinates(normalized);
    }
    return normalized;
  }

  private static void validateCoordinates(double latitude, double longitude) {
    if (latitude < -90 || latitude > 90) {
      throw new IllegalArgumentException("Latitude must be between -90 and 90");
    }
    if (longitude < -180 || longitude > 180) {
      throw new IllegalArgumentException("Longitude must be between -180 and 180");
    }
  }

  public static String slugify(String location) {
    String slug = location == null ? "" : location.toLowerCase().trim();
    slug = slug.replaceAll("[^a-z0-9]+", "-");
    if (slug.startsWith("-")) {
      slug = slug.substring(1);
    }
    if (slug.endsWith("-")) {
      slug = slug.substring(0, slug.length() - 1);
    }
    if (slug.length() > MAX_SLUG_LENGTH) {
      slug = slug.substring(0, MAX_SLUG_LENGTH);
    }
    return slug.isEmpty() ? "unknown" : slug;
  }

  public static String prettyLocation(String threadId) {
    String name = threadId.startsWith("loc-") ? threadId.substring("loc-".length()) : threadId;
    StringBuilder pretty = new StringBuilder();
    for (String word : name.split("-")) {
      if (word.isEmpty()) {
        continue;
      }
      if (!pretty.isEmpty()) {
        pretty.append(' ');
      }
      pretty.append(Character.toUpperCase(word.charAt(0))).append(word.substring(1));
    }
    return pretty.isEmpty() ? threadId : pretty.toString();
  }
}
