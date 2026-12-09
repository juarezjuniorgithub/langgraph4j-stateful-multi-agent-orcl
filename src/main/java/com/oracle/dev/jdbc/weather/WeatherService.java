package com.oracle.dev.jdbc.weather;

import java.time.Instant;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Objects;
import java.util.Map;
import java.util.Optional;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.oracle.dev.jdbc.util.LocationUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;

@Service
public class WeatherService {

  private static final Logger log = LoggerFactory.getLogger(WeatherService.class);

  private final RestClient restClient;
  private final WeatherProperties properties;

  public WeatherService(RestClient.Builder restClientBuilder, WeatherProperties properties) {
    this.properties = properties;
    this.restClient = restClientBuilder.baseUrl(properties.baseUrl()).build();
  }

  public record ResolvedPlace(String name, String country, String state, double latitude, double longitude) {
  }

  @JsonIgnoreProperties(ignoreUnknown = true)
  record GeoMatch(String name, String state, String country, double lat, double lon) {
  }

  @JsonIgnoreProperties(ignoreUnknown = true)
  record CurrentConditions(CurrentMain main, CurrentWind wind, List<Condition> weather, String name, long dt) {
  }

  @JsonIgnoreProperties(ignoreUnknown = true)
  record CurrentMain(@JsonProperty("temp") double temperature, @JsonProperty("feels_like") double feelsLike,
      int humidity, int pressure) {
  }

  @JsonIgnoreProperties(ignoreUnknown = true)
  record CurrentWind(double speed, int deg) {
  }

  @JsonIgnoreProperties(ignoreUnknown = true)
  record Condition(String main, String description) {
  }

  @JsonIgnoreProperties(ignoreUnknown = true)
  record Forecast(List<ForecastItem> list) {
  }

  @JsonIgnoreProperties(ignoreUnknown = true)
  record ForecastItem(CurrentMain main, CurrentWind wind, List<Condition> weather,
      @JsonProperty("dt_txt") String dateTimeText) {
  }

  public ResolvedPlace resolve(String location) {
    String normalizedLocation = LocationUtils.requireLocation(location);
    log.info("Resolving weather location '{}'", normalizedLocation);
    return LocationUtils.parseCoordinates(normalizedLocation).map(coords -> resolveByCoordinates(coords[0], coords[1]))
        .orElseGet(() -> resolveByName(normalizedLocation));
  }

  public Map<String, Object> getWeather(double latitude, double longitude, String date, String placeName) {
    LocalDate requestedDate = LocalDate.parse(date);
    LocalDate today = LocalDate.now();
    log.info("Loading OpenWeather data: place='{}', latitude={}, longitude={}, requestedDate={}, today={}", placeName,
        latitude, longitude, requestedDate, today);
    if (!requestedDate.isAfter(today)) {
      String note = requestedDate.isBefore(today) ? "Requested date is in the past; showing current conditions." : null;
      log.info("Requested date {} is not after today; using OpenWeather current conditions", requestedDate);
      return currentWeather(latitude, longitude, requestedDate, placeName, note);
    }
    log.info("Requesting OpenWeather forecast endpoint for requestedDate={}", requestedDate);
    Forecast forecast = restClient.get()
        .uri(builder -> builder.path(properties.forecastPath()).queryParam("lat", latitude).queryParam("lon", longitude)
            .queryParam("units", "metric").queryParam("appid", properties.apiKey()).build())
        .retrieve().body(Forecast.class);
    Optional<ForecastItem> match = forecast == null || forecast.list() == null ? Optional.empty()
        : forecast.list().stream().filter(Objects::nonNull)
            .filter(item -> item.dateTimeText() != null && item.dateTimeText().startsWith(requestedDate.toString()))
            .findFirst();
    if (match.isPresent()) {
      ForecastItem item = match.get();
      log.info("OpenWeather forecast match found for requestedDate={} at observedAt={}", requestedDate,
          item.dateTimeText());
      return toMap(placeName, latitude, longitude, requestedDate, "forecast", item.main(), item.wind(), item.weather(),
          item.dateTimeText(), null);
    }
    log.info("No OpenWeather forecast item matched requestedDate={}; falling back to current conditions",
        requestedDate);
    return currentWeather(latitude, longitude, requestedDate, placeName,
        "Requested date is beyond the 5-day forecast window; showing current conditions.");
  }

  private ResolvedPlace resolveByName(String location) {
    log.info("Calling OpenWeather geocoding endpoint for location='{}'", location);
    GeoMatch[] matches = restClient.get().uri(builder -> builder.path(properties.geocodingPath())
        .queryParam("q", location).queryParam("limit", 1).queryParam("appid", properties.apiKey()).build()).retrieve()
        .body(GeoMatch[].class);
    if (matches == null || matches.length == 0) {
      throw new IllegalArgumentException("Location not found: " + location);
    }
    GeoMatch match = matches[0];
    log.info(
        "OpenWeather geocoding resolved location='{}' to name='{}', country='{}', state='{}', latitude={}, longitude={}",
        location, match.name(), match.country(), match.state(), match.lat(), match.lon());
    return new ResolvedPlace(match.name(), match.country(), match.state(), match.lat(), match.lon());
  }

  private ResolvedPlace resolveByCoordinates(double latitude, double longitude) {
    try {
      log.info("Calling OpenWeather reverse geocoding endpoint for latitude={}, longitude={}", latitude, longitude);
      GeoMatch[] matches = restClient.get()
          .uri(builder -> builder.path(properties.reverseGeocodingPath()).queryParam("lat", latitude)
              .queryParam("lon", longitude).queryParam("limit", 1).queryParam("appid", properties.apiKey()).build())
          .retrieve().body(GeoMatch[].class);
      if (matches != null && matches.length > 0) {
        GeoMatch match = matches[0];
        log.info("OpenWeather reverse geocoding resolved coordinates to name='{}', country='{}', state='{}'",
            match.name(), match.country(), match.state());
        return new ResolvedPlace(match.name(), match.country(), match.state(), latitude, longitude);
      }
    } catch (Exception e) {
      log.warn("OpenWeather reverse geocoding failed for {}, {}", latitude, longitude, e);
    }
    return new ResolvedPlace("%f, %f".formatted(latitude, longitude), "", null, latitude, longitude);
  }

  private Map<String, Object> currentWeather(double latitude, double longitude, LocalDate requestedDate,
      String placeName, String note) {
    log.info("Calling OpenWeather current weather endpoint for place='{}', latitude={}, longitude={}", placeName,
        latitude, longitude);
    CurrentConditions current = restClient.get()
        .uri(builder -> builder.path(properties.currentWeatherPath()).queryParam("lat", latitude)
            .queryParam("lon", longitude).queryParam("units", "metric").queryParam("appid", properties.apiKey())
            .build())
        .retrieve().body(CurrentConditions.class);
    if (current == null) {
      throw new IllegalStateException("OpenWeather returned no current conditions");
    }
    String observedAt = Instant.ofEpochSecond(current.dt()).toString();
    log.info("OpenWeather current conditions loaded for place='{}', observedAt={}", placeName, observedAt);
    return toMap(placeName, latitude, longitude, requestedDate, "current", current.main(), current.wind(),
        current.weather(), observedAt, note);
  }

  static Map<String, Object> toMap(String placeName, double latitude, double longitude, LocalDate date, String source,
      CurrentMain main, CurrentWind wind, List<Condition> conditions, String observedAt, String note) {
    if (main == null || wind == null) {
      throw new IllegalStateException("OpenWeather returned incomplete weather conditions");
    }
    Condition condition = conditions == null ? null
        : conditions.stream().filter(Objects::nonNull).findFirst().orElse(null);
    Map<String, Object> weather = new LinkedHashMap<>();
    weather.put("place", placeName);
    weather.put("latitude", latitude);
    weather.put("longitude", longitude);
    weather.put("date", date.toString());
    weather.put("source", source);
    weather.put("temperature", main.temperature());
    weather.put("feelsLike", main.feelsLike());
    weather.put("condition", condition == null ? "" : condition.main());
    weather.put("description", condition == null ? "" : condition.description());
    weather.put("humidity", main.humidity());
    weather.put("windSpeed", wind.speed());
    weather.put("windDirection", wind.deg());
    weather.put("pressure", main.pressure());
    weather.put("observedAt", observedAt);
    if (note != null) {
      weather.put("note", note);
    }
    return weather;
  }
}
