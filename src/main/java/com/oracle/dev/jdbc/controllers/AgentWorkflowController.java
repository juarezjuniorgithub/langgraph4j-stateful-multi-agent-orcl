package com.oracle.dev.jdbc.controllers;

import java.time.DateTimeException;
import java.util.Map;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import com.oracle.dev.jdbc.map.MapService;
import com.oracle.dev.jdbc.services.AgentExecutionTracker;
import com.oracle.dev.jdbc.services.WorkflowService;
import com.oracle.dev.jdbc.util.DateUtils;
import com.oracle.dev.jdbc.weather.WeatherService;

@RestController
@RequestMapping("/api")
public class AgentWorkflowController {

  private static final Logger log = LoggerFactory.getLogger(AgentWorkflowController.class);

  private final WorkflowService workflowService;
  private final WeatherService weatherService;
  private final MapService mapService;
  private final AgentExecutionTracker tracker;

  public AgentWorkflowController(WorkflowService workflowService, WeatherService weatherService, MapService mapService,
      AgentExecutionTracker tracker) {
    this.workflowService = workflowService;
    this.weatherService = weatherService;
    this.mapService = mapService;
    this.tracker = tracker;
  }

  public record AgentRunRequest(String location, String date, Boolean forceRefresh) {
  }

  @ExceptionHandler(ResponseStatusException.class)
  public ProblemDetail responseStatusException(ResponseStatusException exception) {
    String detail = exception.getStatusCode().is4xxClientError() && exception.getReason() != null
        ? exception.getReason()
        : "The request could not be completed";
    log.warn("REST request rejected with status {} and detail '{}'", exception.getStatusCode(), detail);
    return ProblemDetail.forStatusAndDetail(exception.getStatusCode(), detail);
  }

  @PostMapping("/agents/run")
  public WorkflowService.WorkflowResult runAgents(@RequestBody AgentRunRequest request) {
    try {
      boolean forceRefresh = Boolean.TRUE.equals(request.forceRefresh());
      log.info("REST POST /api/agents/run received: location='{}', date='{}', forceRefresh={}", request.location(),
          request.date(), forceRefresh);
      WorkflowService.WorkflowResult result = workflowService.run(request.location(), request.date(), forceRefresh);
      log.info("REST POST /api/agents/run completed: location='{}', requestedDate={}, memoryHit={}, agents={}",
          result.location(), result.requestedDate(), result.memoryHit(), result.agents());
      return result;
    } catch (IllegalArgumentException | DateTimeException e) {
      log.warn("REST POST /api/agents/run validation failed: {}", e.getMessage());
      throw new ResponseStatusException(HttpStatus.BAD_REQUEST, e.getMessage());
    } catch (Exception e) {
      log.error("Agent workflow failed", e);
      throw new ResponseStatusException(HttpStatus.INTERNAL_SERVER_ERROR, e.getMessage());
    }
  }

  @PostMapping("/agents/runs")
  public Map<String, Object> startAgentRun(@RequestBody AgentRunRequest request) {
    try {
      boolean forceRefresh = Boolean.TRUE.equals(request.forceRefresh());
      log.info("REST POST /api/agents/runs received: location='{}', date='{}', forceRefresh={}", request.location(),
          request.date(), forceRefresh);
      String runId = workflowService.startAsync(request.location(), request.date(), forceRefresh);
      log.info("REST POST /api/agents/runs accepted: runId={}", runId);
      return Map.of("runId", runId);
    } catch (IllegalArgumentException | DateTimeException e) {
      log.warn("REST POST /api/agents/runs validation failed: {}", e.getMessage());
      throw new ResponseStatusException(HttpStatus.BAD_REQUEST, e.getMessage());
    }
  }

  @GetMapping("/agents/runs/{runId}/progress")
  public AgentExecutionTracker.RunExecution runProgress(@PathVariable String runId) {
    log.info("REST GET /api/agents/runs/{}/progress received", runId);
    AgentExecutionTracker.RunExecution progress = tracker.progress(runId)
        .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Unknown run: " + runId));
    log.info("REST GET /api/agents/runs/{}/progress returned status {} with {} steps", runId, progress.status(),
        progress.steps().size());
    return progress;
  }

  @GetMapping("/agents/runs/{runId}/result")
  public WorkflowService.WorkflowResult runResult(@PathVariable String runId) {
    log.info("REST GET /api/agents/runs/{}/result received", runId);
    WorkflowService.WorkflowResult result = (WorkflowService.WorkflowResult) tracker.result(runId)
        .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Result not available for run: " + runId));
    log.info("REST GET /api/agents/runs/{}/result returned location='{}', requestedDate={}, memoryHit={}", runId,
        result.location(), result.requestedDate(), result.memoryHit());
    return result;
  }

  @GetMapping("/weather")
  public Map<String, Object> weather(@RequestParam String location, @RequestParam(required = false) String date) {
    try {
      log.info("REST GET /api/weather received: location='{}', date='{}'", location, date);
      WeatherService.ResolvedPlace place = weatherService.resolve(location);
      String requestedDate = DateUtils.normalizeDate(date);
      Map<String, Object> weather = weatherService.getWeather(place.latitude(), place.longitude(), requestedDate,
          place.name());
      log.info("REST GET /api/weather completed: place='{}', requestedDate={}, source={}", place.name(), requestedDate,
          weather.get("source"));
      return weather;
    } catch (IllegalArgumentException | DateTimeException e) {
      log.warn("REST GET /api/weather validation failed: {}", e.getMessage());
      throw new ResponseStatusException(HttpStatus.BAD_REQUEST, e.getMessage());
    }
  }

  @GetMapping("/map")
  public Map<String, Object> map(@RequestParam String location) {
    try {
      log.info("REST GET /api/map received: location='{}'", location);
      MapService.PlaceInfo place = mapService.lookup(location);
      Map<String, Object> map = mapService.buildMap(place);
      log.info("REST GET /api/map completed: place='{}', category='{}'", place.displayName(), place.category());
      return map;
    } catch (IllegalArgumentException e) {
      log.warn("REST GET /api/map validation failed: {}", e.getMessage());
      throw new ResponseStatusException(HttpStatus.BAD_REQUEST, e.getMessage());
    }
  }

  @GetMapping("/memory")
  public Map<String, Object> memory() throws Exception {
    log.info("REST GET /api/memory received");
    var locations = workflowService.rememberedLocations();
    log.info("REST GET /api/memory completed: {} remembered locations", locations.size());
    return Map.of("locations", locations);
  }

  @DeleteMapping("/memory")
  public Map<String, Object> forget(@RequestParam String location) {
    try {
      log.info("REST DELETE /api/memory received: location='{}'", location);
      workflowService.forget(location);
      log.info("REST DELETE /api/memory completed: location='{}'", location);
      return Map.of("forgotten", true, "location", location);
    } catch (IllegalArgumentException e) {
      log.warn("REST DELETE /api/memory validation failed: {}", e.getMessage());
      throw new ResponseStatusException(HttpStatus.BAD_REQUEST, e.getMessage());
    } catch (Exception e) {
      log.error("Failed to forget location {}", location, e);
      throw new ResponseStatusException(HttpStatus.INTERNAL_SERVER_ERROR, e.getMessage());
    }
  }
}
