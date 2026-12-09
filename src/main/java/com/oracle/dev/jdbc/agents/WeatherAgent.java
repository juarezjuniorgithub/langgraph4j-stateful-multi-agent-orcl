package com.oracle.dev.jdbc.agents;

import java.time.LocalDate;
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

import com.oracle.dev.jdbc.services.AgentExecutionTracker;
import com.oracle.dev.jdbc.weather.WeatherService;
import com.oracle.dev.jdbc.weather.WeatherTools;

@Component
public class WeatherAgent implements NodeActionWithConfig<AgentState> {

  public static final String NAME = "weather_agent";

  private static final Logger log = LoggerFactory.getLogger(WeatherAgent.class);

  private final ChatClient chatClient;
  private final WeatherService weatherService;
  private final WeatherTools weatherTools;
  private final AgentExecutionTracker tracker;

  public WeatherAgent(ChatClient.Builder chatClientBuilder, WeatherService weatherService, WeatherTools weatherTools,
      AgentExecutionTracker tracker) {
    this.chatClient = chatClientBuilder.defaultSystem("""
        You are the Weather Agent in a two-agent travel assistant.
        You describe weather conditions for a requested place and date, in metric units,
        in at most three sentences.
        """).build();
    this.weatherService = weatherService;
    this.weatherTools = weatherTools;
    this.tracker = tracker;
  }

  @Override
  public Map<String, Object> apply(AgentState state, RunnableConfig config) {
    String runId = config.metadata("runId").map(Object::toString).orElse(null);
    try (MDC.MDCCloseable ignoredRun = runId == null ? null : MDC.putCloseable("runId", runId);
        MDC.MDCCloseable ignoredThread = config.threadId().map(threadId -> MDC.putCloseable("threadId", threadId))
            .orElse(null)) {
      String location = state.<String>value("location")
          .orElseThrow(() -> new IllegalStateException("Missing 'location' in agent state"));
      String date = state.<String>value("date").orElse(LocalDate.now().plusDays(1).toString());
      log.info("[{}] starting: location='{}', requestedDate={}, runId={}", NAME, location, date, runId);

      WeatherService.ResolvedPlace place = runStep(runId, "Resolving location coordinates",
          () -> weatherService.resolve(location));
      log.info("[{}] resolved location='{}' to place='{}' ({}, {})", NAME, location, place.name(), place.latitude(),
          place.longitude());

      String weatherTask = "Fetching weather from OpenWeather for " + date;
      Map<String, Object> weather = runStep(runId, weatherTask,
          () -> weatherService.getWeather(place.latitude(), place.longitude(), date, place.name()));
      log.info("[{}] weather data loaded for place='{}', requestedDate={}, source={}, condition='{}'", NAME,
          place.name(), date, weather.get("source"), weather.get("description"));

      String summary = runStep(runId, "Generating weather briefing", () -> generateSummary(place, weather, date));

      log.info("[{}] produced briefing for {} ({})", NAME, place.name(), date);

      return Map.of("place", place.name(), "coordinates",
          Map.of("latitude", place.latitude(), "longitude", place.longitude()), "weather", weather, "weatherSummary",
          summary, "agents", List.of(NAME));
    }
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

  private String generateSummary(WeatherService.ResolvedPlace place, Map<String, Object> weather, String date) {
    String prompt = """
        Place: %s (latitude %s, longitude %s)
        Requested date: %s
        Weather data: %s

        Write a concise weather briefing (max three sentences) for this place and date.
        The data above is authoritative; only call a tool if essential information is missing.
        """.formatted(place.name(), place.latitude(), place.longitude(), date, weather);
    try {
      log.info("[{}] requesting Spring AI chat briefing for place='{}', requestedDate={}", NAME, place.name(), date);
      String content = chatClient.prompt().tools(weatherTools).user(prompt).call().content();
      log.info("[{}] Spring AI chat briefing completed for place='{}'", NAME, place.name());
      return content == null || content.isBlank() ? fallbackSummary(weather) : content.strip();
    } catch (Exception e) {
      log.warn("[{}] LLM briefing failed, falling back to template summary", NAME, e);
      return fallbackSummary(weather);
    }
  }

  private String fallbackSummary(Map<String, Object> weather) {
    return "Weather for %s on %s: %s, %.1f°C (feels like %.1f°C), humidity %d%%, wind %.1f m/s.".formatted(
        weather.get("place"), weather.get("date"), weather.get("description"),
        ((Number) weather.get("temperature")).doubleValue(), ((Number) weather.get("feelsLike")).doubleValue(),
        ((Number) weather.get("humidity")).intValue(), ((Number) weather.get("windSpeed")).doubleValue());
  }
}
