package com.oracle.dev.jdbc.util;

import java.time.LocalDate;
import java.util.Optional;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class LocationUtilsTests {

  @Test
  void parsesCoordinatePairs() {
    Optional<double[]> coords = LocationUtils.parseCoordinates(" 48.8566 , 2.3522 ");
    assertTrue(coords.isPresent());
    assertEquals(48.8566, coords.get()[0]);
    assertEquals(2.3522, coords.get()[1]);
    assertTrue(LocationUtils.isCoordinates("48.8566, 2.3522"));
  }

  @Test
  void rejectsNonCoordinateLocations() {
    assertTrue(LocationUtils.parseCoordinates("London").isEmpty());
    assertTrue(LocationUtils.parseCoordinates(null).isEmpty());
    assertFalse(LocationUtils.isCoordinates("London"));
  }

  @Test
  void rejectsOutOfRangeCoordinates() {
    assertThrows(IllegalArgumentException.class, () -> LocationUtils.parseCoordinates("90.1, 0"));
    assertThrows(IllegalArgumentException.class, () -> LocationUtils.parseCoordinates("0, -180.1"));
    assertFalse(LocationUtils.isCoordinates("91, 0"));
    assertThrows(IllegalArgumentException.class, () -> LocationUtils.requireLocation("0, 181"));
  }

  @Test
  void requiresAndNormalizesLocations() {
    assertEquals("Dublin", LocationUtils.requireLocation("  Dublin  "));
    assertThrows(IllegalArgumentException.class, () -> LocationUtils.requireLocation(null));
    assertThrows(IllegalArgumentException.class, () -> LocationUtils.requireLocation("  "));
  }

  @Test
  void slugifyNormalizesLocationNames() {
    assertEquals("new-york", LocationUtils.slugify("New  York"));
    assertEquals("s-o-paulo", LocationUtils.slugify("São Paulo"));
    assertEquals("48-8566-2-3522", LocationUtils.slugify("48.8566, 2.3522"));
    assertEquals("unknown", LocationUtils.slugify("   "));
  }

  @Test
  void prettyLocationHumanizesThreadIds() {
    assertEquals("New York", LocationUtils.prettyLocation("loc-new-york"));
    assertEquals("London", LocationUtils.prettyLocation("loc-london"));
  }
}
