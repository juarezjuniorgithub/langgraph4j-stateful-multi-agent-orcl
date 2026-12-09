package com.oracle.dev.jdbc.map;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Map;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.oracle.dev.jdbc.util.LocationUtils;

@Service
public class MapService {

  private static final Logger log = LoggerFactory.getLogger(MapService.class);
  private static final double BBOX_DELTA = 0.01;

  private final RestClient nominatim;
  private final OpenStreetMapProperties properties;

  public MapService(RestClient.Builder restClientBuilder, OpenStreetMapProperties properties) {
    this.properties = properties;
    this.nominatim = restClientBuilder.baseUrl(properties.nominatimBaseUrl())
        .defaultHeader("User-Agent", properties.userAgent()).build();
  }

  public record PlaceInfo(String displayName, double latitude, double longitude, String category) {
  }

  @JsonIgnoreProperties(ignoreUnknown = true)
  record NominatimPlace(@JsonProperty("display_name") String displayName, @JsonProperty("lat") String latitude,
      @JsonProperty("lon") String longitude, @JsonProperty("class") String category, String type) {
  }

  public PlaceInfo lookup(String location) {
    String normalizedLocation = LocationUtils.requireLocation(location);
    log.info("Resolving OpenStreetMap location '{}'", normalizedLocation);
    return LocationUtils.parseCoordinates(normalizedLocation).map(coords -> reverseLookup(coords[0], coords[1]))
        .orElseGet(() -> searchByName(normalizedLocation));
  }

  public PlaceInfo lookup(double latitude, double longitude) {
    log.info("Resolving OpenStreetMap coordinates latitude={}, longitude={}", latitude, longitude);
    return reverseLookup(latitude, longitude);
  }

  public Map<String, Object> buildMap(PlaceInfo place) {
    log.info("Building OpenStreetMap response for place='{}', category='{}', latitude={}, longitude={}",
        place.displayName(), place.category(), place.latitude(), place.longitude());
    String bbox = "%f,%f,%f,%f".formatted(place.longitude() - BBOX_DELTA, place.latitude() - BBOX_DELTA,
        place.longitude() + BBOX_DELTA, place.latitude() + BBOX_DELTA);
    String embedUrl = properties.embedBaseUrl() + "?bbox=" + URLEncoder.encode(bbox, StandardCharsets.UTF_8)
        + "&layer=mapnik&marker=" + place.latitude() + "," + place.longitude();
    String mapLink = "https://www.openstreetmap.org/?mlat=" + place.latitude() + "&mlon=" + place.longitude()
        + "#map=15/" + place.latitude() + "/" + place.longitude();
    Map<String, Object> map = new LinkedHashMap<>();
    map.put("place", place.displayName());
    map.put("latitude", place.latitude());
    map.put("longitude", place.longitude());
    map.put("category", place.category());
    map.put("embedUrl", embedUrl);
    map.put("mapLink", mapLink);
    map.put("attribution", "© OpenStreetMap contributors");
    return map;
  }

  public Map<String, Object> buildMap(String location) {
    return buildMap(lookup(location));
  }

  private PlaceInfo searchByName(String location) {
    log.info("Calling OpenStreetMap Nominatim search endpoint for location='{}'", location);
    NominatimPlace[] places = nominatim.get().uri(builder -> builder.path("/search").queryParam("q", location)
        .queryParam("format", "json").queryParam("limit", 1).build()).retrieve().body(NominatimPlace[].class);
    if (places == null || places.length == 0) {
      throw new IllegalArgumentException("Place not found on OpenStreetMap: " + location);
    }
    log.info("OpenStreetMap Nominatim search returned a place for location='{}'", location);
    return toPlaceInfo(places[0]);
  }

  private PlaceInfo reverseLookup(double latitude, double longitude) {
    try {
      log.info("Calling OpenStreetMap Nominatim reverse endpoint for latitude={}, longitude={}", latitude, longitude);
      NominatimPlace place = nominatim.get().uri(builder -> builder.path("/reverse").queryParam("lat", latitude)
          .queryParam("lon", longitude).queryParam("format", "json").queryParam("zoom", 14).build()).retrieve()
          .body(NominatimPlace.class);
      if (place != null && place.displayName() != null) {
        PlaceInfo resolvedPlace = toPlaceInfo(place);
        log.info("OpenStreetMap reverse lookup resolved coordinates to place='{}', category='{}'",
            resolvedPlace.displayName(), resolvedPlace.category());
        // Keep the map marker on the Weather Agent's resolved coordinates, not a nearby
        // Nominatim feature.
        return new PlaceInfo(resolvedPlace.displayName(), latitude, longitude, resolvedPlace.category());
      }
    } catch (Exception e) {
      log.warn("Nominatim reverse lookup failed for {}, {}", latitude, longitude, e);
    }
    return new PlaceInfo("%f, %f".formatted(latitude, longitude), latitude, longitude, "coordinates");
  }

  private PlaceInfo toPlaceInfo(NominatimPlace place) {
    String category = place.category() == null ? "" : place.category();
    if (place.type() != null) {
      category = category.isEmpty() ? place.type() : category + "/" + place.type();
    }
    return new PlaceInfo(place.displayName(), Double.parseDouble(place.latitude()),
        Double.parseDouble(place.longitude()), category);
  }
}
