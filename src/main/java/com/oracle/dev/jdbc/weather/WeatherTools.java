package com.oracle.dev.jdbc.weather;

import java.time.LocalDate;
import java.util.Map;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.stereotype.Component;

@Component
public class WeatherTools {

  private static final Logger log = LoggerFactory.getLogger(WeatherTools.class);

  private final WeatherService weatherService;

  public WeatherTools(WeatherService weatherService) {
    this.weatherService = weatherService;
  }

  @Tool(description = "Geocode a location given as a city name or a 'latitude,longitude' pair; "
      + "returns the place name, country and coordinates")
  public Map<String, Object> geocodeLocation(String location) {
    log.info("Spring AI tool call: geocodeLocation(location='{}')", location);
    WeatherService.ResolvedPlace place = weatherService.resolve(location);
    log.info("Spring AI tool result: geocodeLocation resolved name='{}', country='{}'", place.name(), place.country());
    return Map.of("name", place.name(), "country", place.country(), "latitude", place.latitude(), "longitude",
        place.longitude());
  }

  @Tool(description = "Get the current weather conditions in metric units for a latitude/longitude")
  public Map<String, Object> getCurrentWeather(double latitude, double longitude) {
    log.info("Spring AI tool call: getCurrentWeather(latitude={}, longitude={})", latitude, longitude);
    return weatherService.getWeather(latitude, longitude, LocalDate.now().toString(), null);
  }

  @Tool(description = "Get the weather forecast in metric units for an ISO date (yyyy-MM-dd) at a latitude/longitude")
  public Map<String, Object> getWeatherForecast(double latitude, double longitude, String date) {
    log.info("Spring AI tool call: getWeatherForecast(latitude={}, longitude={}, date={})", latitude, longitude, date);
    return weatherService.getWeather(latitude, longitude, date, null);
  }
}
