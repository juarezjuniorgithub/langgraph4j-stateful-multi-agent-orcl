package com.oracle.dev.jdbc.weather;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class WeatherServiceTests {

  @Test
  void mapsValidWeatherConditions() {
    Map<String, Object> weather = WeatherService.toMap("Dublin", 53.3498, -6.2603, LocalDate.of(2026, 10, 5), "current",
        new WeatherService.CurrentMain(14.5, 13.9, 70, 1015), new WeatherService.CurrentWind(4.2, 180),
        List.of(new WeatherService.Condition("Clouds", "overcast")), "2026-10-05T12:00:00Z", null);

    assertEquals("Clouds", weather.get("condition"));
    assertEquals("overcast", weather.get("description"));
    assertEquals(4.2, weather.get("windSpeed"));
  }

  @Test
  void rejectsIncompleteWeatherConditions() {
    WeatherService.CurrentMain main = new WeatherService.CurrentMain(14.5, 13.9, 70, 1015);
    WeatherService.CurrentWind wind = new WeatherService.CurrentWind(4.2, 180);

    assertThrows(IllegalStateException.class, () -> WeatherService.toMap("Dublin", 53.3498, -6.2603,
        LocalDate.of(2026, 10, 5), "current", null, wind, List.of(), "2026-10-05T12:00:00Z", null));
    assertThrows(IllegalStateException.class, () -> WeatherService.toMap("Dublin", 53.3498, -6.2603,
        LocalDate.of(2026, 10, 5), "current", main, null, List.of(), "2026-10-05T12:00:00Z", null));
  }
}
