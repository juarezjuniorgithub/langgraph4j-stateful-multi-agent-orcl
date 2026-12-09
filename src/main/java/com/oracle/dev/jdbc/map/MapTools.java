package com.oracle.dev.jdbc.map;

import java.util.Map;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.stereotype.Component;

@Component
public class MapTools {

  private static final Logger log = LoggerFactory.getLogger(MapTools.class);

  private final MapService mapService;

  public MapTools(MapService mapService) {
    this.mapService = mapService;
  }

  @Tool(description = "Look up a place by city name or 'latitude,longitude' on OpenStreetMap; "
      + "returns the display name, category and coordinates")
  public Map<String, Object> lookupPlace(String location) {
    log.info("Spring AI tool call: lookupPlace(location='{}')", location);
    MapService.PlaceInfo place = mapService.lookup(location);
    log.info("Spring AI tool result: lookupPlace resolved displayName='{}', category='{}'", place.displayName(),
        place.category());
    return Map.of("displayName", place.displayName(), "category", place.category(), "latitude", place.latitude(),
        "longitude", place.longitude());
  }

  @Tool(description = "Build an embeddable OpenStreetMap map for a latitude/longitude pair")
  public Map<String, Object> buildEmbeddableMap(double latitude, double longitude) {
    log.info("Spring AI tool call: buildEmbeddableMap(latitude={}, longitude={})", latitude, longitude);
    return mapService.buildMap(
        new MapService.PlaceInfo("%f, %f".formatted(latitude, longitude), latitude, longitude, "coordinates"));
  }
}
