package com.oracle.dev.jdbc.agents;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;

import org.bsc.langgraph4j.RunnableConfig;
import org.bsc.langgraph4j.action.NodeActionWithConfig;
import org.bsc.langgraph4j.state.AgentState;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.stereotype.Component;

import com.oracle.dev.jdbc.map.MapService;
import com.oracle.dev.jdbc.map.MapTools;
import com.oracle.dev.jdbc.services.AgentExecutionTracker;

@Component
public class MapAgent implements NodeActionWithConfig<AgentState> {

  public static final String NAME = "map_agent";

  private static final Logger log = LoggerFactory.getLogger(MapAgent.class);

  private final ChatClient chatClient;
  private final MapService mapService;
  private final MapTools mapTools;
  private final AgentExecutionTracker tracker;

  public MapAgent(ChatClient.Builder chatClientBuilder, MapService mapService, MapTools mapTools,
      AgentExecutionTracker tracker) {
    this.chatClient = chatClientBuilder.defaultSystem("""
        You are the Map Agent in a two-agent travel assistant.
        You describe places using OpenStreetMap data in at most two sentences.
        """).build();
    this.mapService = mapService;
    this.mapTools = mapTools;
    this.tracker = tracker;
  }

  @Override
  public Map<String, Object> apply(AgentState state, RunnableConfig config) {
    String runId = config.metadata("runId").map(Object::toString).orElse(null);
    try (MDC.MDCCloseable ignoredRun = runId == null ? null : MDC.putCloseable("runId", runId);
        MDC.MDCCloseable ignoredThread = config.threadId().map(threadId -> MDC.putCloseable("threadId", threadId))
            .orElse(null)) {
      Map<String, Object> coordinates = state.<Map<String, Object>>value("coordinates")
          .orElseThrow(() -> new IllegalStateException("Missing 'coordinates' in agent state"));
      double latitude = coordinate(coordinates, "latitude");
      double longitude = coordinate(coordinates, "longitude");
      log.info("[{}] starting: latitude={}, longitude={}, runId={}", NAME, latitude, longitude, runId);

      MapService.PlaceInfo place = runStep(runId, "Looking up place on OpenStreetMap",
          () -> mapService.lookup(latitude, longitude));
      log.info("[{}] OpenStreetMap lookup resolved to place='{}', category='{}'", NAME, place.displayName(),
          place.category());

      Map<String, Object> map = runStep(runId, "Building embeddable OpenStreetMap", () -> mapService.buildMap(place));
      log.info("[{}] OpenStreetMap embed built for place='{}'", NAME, map.get("place"));

      String summary = runStep(runId, "Generating place description", () -> generateSummary(place));

      log.info("[{}] produced map for {} ({}, {})", NAME, place.displayName(), place.latitude(), place.longitude());

      List<String> agents = new ArrayList<>(state.<List<String>>value("agents").orElse(List.of()));
      agents.add(NAME);

      return Map.of("map", map, "mapSummary", summary, "agents", List.copyOf(agents));
    }
  }

  private double coordinate(Map<String, Object> coordinates, String name) {
    Object value = coordinates.get(name);
    if (value instanceof Number number) {
      return number.doubleValue();
    }
    throw new IllegalStateException("Missing numeric '" + name + "' in agent state coordinates");
  }

  private <T> T runStep(String runId, String task, Supplier<T> action) {
    tracker.startStep(runId, NAME, task);
    try {
      T result = action.get();
      tracker.completeStep(runId, NAME, task);
      return result;
    } catch (RuntimeException e) {
      tracker.failStep(runId, NAME, task, e.getMessage());
      throw e;
    }
  }

  private String generateSummary(MapService.PlaceInfo place) {
    String prompt = """
        Place: %s
        Category: %s
        Coordinates: %f, %f

        In at most two sentences, describe where this place is and what kind of location it is.
        The lookup tools are available if you need more detail.
        """.formatted(place.displayName(), place.category(), place.latitude(), place.longitude());
    try {
      log.info("[{}] requesting Spring AI chat place description for place='{}'", NAME, place.displayName());
      String content = chatClient.prompt().tools(mapTools).user(prompt).call().content();
      log.info("[{}] Spring AI chat place description completed for place='{}'", NAME, place.displayName());
      return content == null || content.isBlank() ? fallbackSummary(place) : content.strip();
    } catch (Exception e) {
      log.warn("[{}] LLM briefing failed, falling back to template summary", NAME, e);
      return fallbackSummary(place);
    }
  }

  private String fallbackSummary(MapService.PlaceInfo place) {
    return "OpenStreetMap places %s at %.4f, %.4f (%s).".formatted(place.displayName(), place.latitude(),
        place.longitude(), place.category());
  }
}
