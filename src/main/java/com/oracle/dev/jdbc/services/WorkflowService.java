package com.oracle.dev.jdbc.services;

import java.util.Collection;
import java.util.List;
import java.util.Map;

import com.oracle.dev.jdbc.agents.MapAgent;
import com.oracle.dev.jdbc.agents.WeatherAgent;
import com.oracle.dev.jdbc.util.DateUtils;
import com.oracle.dev.jdbc.util.LocationUtils;
import org.bsc.langgraph4j.CompileConfig;
import org.bsc.langgraph4j.CompiledGraph;
import org.bsc.langgraph4j.GraphInput;
import org.bsc.langgraph4j.RunnableConfig;
import org.bsc.langgraph4j.StateGraph;
import org.bsc.langgraph4j.action.AsyncNodeActionWithConfig;
import org.bsc.langgraph4j.checkpoint.Checkpoint;
import org.bsc.langgraph4j.checkpoint.OracleSaverV2;
import org.bsc.langgraph4j.checkpoint.OracleSaverV2Dashboard;
import org.bsc.langgraph4j.state.AgentState;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.stereotype.Service;

import static org.bsc.langgraph4j.StateGraph.END;
import static org.bsc.langgraph4j.StateGraph.START;

@Service
public class WorkflowService {

  private static final Logger log = LoggerFactory.getLogger(WorkflowService.class);
  private static final String THREAD_PREFIX = "loc-";

  private final OracleSaverV2 saver;
  private final OracleSaverV2Dashboard dashboard;
  private final CompiledGraph<AgentState> workflow;
  private final AgentExecutionTracker tracker;
  private final ThreadExecutionLock threadExecutionLock = new ThreadExecutionLock();

  public WorkflowService(OracleSaverV2 saver, OracleSaverV2Dashboard dashboard, WeatherAgent weatherAgent,
      MapAgent mapAgent, AgentExecutionTracker tracker) throws Exception {
    StateGraph<AgentState> graph = new StateGraph<>(AgentState::new)
        .addNode(WeatherAgent.NAME, AsyncNodeActionWithConfig.node_async(weatherAgent))
        .addNode(MapAgent.NAME, AsyncNodeActionWithConfig.node_async(mapAgent)).addEdge(START, WeatherAgent.NAME)
        .addEdge(WeatherAgent.NAME, MapAgent.NAME).addEdge(MapAgent.NAME, END);
    this.workflow = graph.compile(CompileConfig.builder().checkpointSaver(saver).releaseThread(false).build());
    this.saver = saver;
    this.dashboard = dashboard;
    this.tracker = tracker;
    log.info("Compiled LangGraph4j workflow: {} -> {} -> END; Oracle checkpoint saver keeps thread memory available",
        WeatherAgent.NAME, MapAgent.NAME);
  }

  public String threadIdFor(String location) {
    return THREAD_PREFIX + LocationUtils.slugify(LocationUtils.requireLocation(location));
  }

  public String startAsync(String location, String date, boolean forceRefresh) {
    String normalizedLocation = LocationUtils.requireLocation(location);
    String normalizedDate = DateUtils.normalizeDate(date);
    String runId = tracker.start();
    String threadId = threadIdFor(normalizedLocation);
    log.info("Starting async workflow run: runId={}, location='{}', requestedDate={}, forceRefresh={}, threadId={}",
        runId, normalizedLocation, normalizedDate, forceRefresh, threadId);
    Thread.ofVirtual().name("agent-run-" + runId).start(() -> {
      try {
        run(normalizedLocation, normalizedDate, forceRefresh, runId);
      } catch (Exception e) {
        log.error("Async agent run {} failed", runId, e);
        tracker.failRun(runId, e.getMessage());
      }
    });
    return runId;
  }

  public WorkflowResult run(String location, String date, boolean forceRefresh) throws Exception {
    return run(location, date, forceRefresh, null);
  }

  public WorkflowResult run(String location, String date, boolean forceRefresh, String runId) throws Exception {
    String requestedDate = DateUtils.normalizeDate(date);
    String trimmedLocation = LocationUtils.requireLocation(location);
    String threadId = threadIdFor(trimmedLocation);
    log.info("Preparing workflow run: runId={}, location='{}', requestedDate={}, forceRefresh={}, threadId={}", runId,
        trimmedLocation, requestedDate, forceRefresh, threadId);
    return threadExecutionLock.execute(threadId,
        () -> runForThread(trimmedLocation, requestedDate, forceRefresh, runId, threadId));
  }

  private WorkflowResult runForThread(String trimmedLocation, String requestedDate, boolean forceRefresh, String runId,
      String threadId) throws Exception {
    try (MDC.MDCCloseable ignoredRun = runId == null ? null : MDC.putCloseable("runId", runId);
        MDC.MDCCloseable ignoredThread = MDC.putCloseable("threadId", threadId)) {
      RunnableConfig.Builder configBuilder = RunnableConfig.builder().threadId(threadId);
      if (runId != null) {
        configBuilder.putMetadata("runId", runId);
      }
      RunnableConfig config = configBuilder.build();

      String memoryTask = "Checking Oracle memory for '" + trimmedLocation + "'";
      tracker.startStep(runId, "orchestrator", memoryTask);
      if (!forceRefresh) {
        log.info("Checking Oracle checkpoint memory for location='{}' and requestedDate={}", trimmedLocation,
            requestedDate);
        Collection<Checkpoint> checkpoints = saver.list(config);
        log.info("Oracle checkpoint memory returned {} checkpoint(s) for threadId={}", checkpoints.size(), threadId);
        if (!checkpoints.isEmpty()) {
          Map<String, Object> state = checkpoints.iterator().next().state();
          // The map agent runs last; its output marks a complete two-agent run. Weather
          // is date-specific, so a complete result is reusable only for the same date.
          if (hasCompleteResultForDate(state, requestedDate)) {
            tracker.completeStep(runId, "orchestrator", memoryTask);
            log.info("Memory hit for location='{}', requestedDate={}, threadId={}", trimmedLocation, requestedDate,
                threadId);
            WorkflowResult result = WorkflowResult.of(threadId, trimmedLocation, requestedDate, true, state);
            tracker.completeRun(runId, result);
            return result;
          }
          log.info("Cached checkpoint exists but is not complete for requestedDate={}; re-running agents",
              requestedDate);
        }
        tracker.completeStep(runId, "orchestrator", memoryTask);
      } else {
        log.info("Force refresh requested; skipping checkpoint reuse for threadId={}", threadId);
        tracker.completeStep(runId, "orchestrator", memoryTask);
      }

      try {
        log.info("Invoking LangGraph4j workflow with Weather Agent followed by Map Agent");
        workflow.invoke(GraphInput.args(Map.of("location", trimmedLocation, "date", requestedDate)), config);
        log.info("LangGraph4j workflow invocation finished; loading final checkpoint state");
      } catch (Exception e) {
        // The async graph machinery wraps node failures; surface the root cause so that
        // client errors (e.g. unknown location) map to 400 instead of 500. The thread
        // is released so that failed runs never linger as (partial) memory entries.
        Throwable cause = e;
        while (cause.getCause() != null) {
          cause = cause.getCause();
        }
        log.warn("Workflow failed for location='{}', requestedDate={}, rootCause={}", trimmedLocation, requestedDate,
            cause.toString());
        try {
          saver.release(config);
          log.info("Released checkpoint thread {} after failed workflow run", threadId);
        } catch (Exception releaseError) {
          log.warn("Could not release thread {} after a failed run", threadId, releaseError);
        }
        tracker.failRun(runId, cause.getMessage());
        if (cause instanceof IllegalArgumentException illegalArgument) {
          throw illegalArgument;
        }
        throw e;
      }
      String readBackTask = "Loading final state from Oracle memory";
      tracker.startStep(runId, "orchestrator", readBackTask);
      Collection<Checkpoint> checkpoints = saver.list(config);
      Map<String, Object> state = checkpoints.isEmpty() ? Map.of() : checkpoints.iterator().next().state();
      tracker.completeStep(runId, "orchestrator", readBackTask);
      log.info("Fresh agent run completed for location='{}', requestedDate={}, threadId={}, finalStateKeys={}",
          trimmedLocation, requestedDate, threadId, state.keySet());
      WorkflowResult result = WorkflowResult.of(threadId, trimmedLocation, requestedDate, false, state);
      tracker.completeRun(runId, result);
      return result;
    }
  }

  public void forget(String location) throws Exception {
    String threadId = threadIdFor(location);
    log.info("Releasing Oracle checkpoint memory for location='{}', threadId={}", location, threadId);
    threadExecutionLock.execute(threadId, () -> {
      saver.release(RunnableConfig.builder().threadId(threadId).build());
      log.info("Released Oracle checkpoint memory for threadId={}", threadId);
      return null;
    });
  }

  public List<Map<String, Object>> rememberedLocations() throws Exception {
    log.info("Loading remembered LangGraph4j threads from Oracle checkpoint dashboard");
    List<Map<String, Object>> locations = dashboard.selectAllThreads().stream()
        .map(thread -> Map.<String, Object>of("threadId", thread.name(), "location",
            LocationUtils.prettyLocation(thread.name()), "lastSaved",
            thread.createdAt() == null ? "-" : thread.createdAt()))
        .toList();
    log.info("Oracle checkpoint dashboard returned {} remembered thread(s)", locations.size());
    return locations;
  }

  static boolean hasCompleteResultForDate(Map<String, Object> state, String requestedDate) {
    if (!state.containsKey("map") || !(state.get("weather") instanceof Map<?, ?> weather)) {
      return false;
    }
    return requestedDate.equals(weather.get("date"));
  }

  @SuppressWarnings("unchecked")
  public record WorkflowResult(String threadId, String location, String requestedDate, boolean memoryHit, String place,
      Map<String, Object> coordinates, Map<String, Object> weather, String weatherSummary, Map<String, Object> map,
      String mapSummary, List<String> agents, Map<String, Object> state) {

    public static WorkflowResult of(String threadId, String location, String requestedDate, boolean memoryHit,
        Map<String, Object> state) {
      return new WorkflowResult(threadId, location, requestedDate, memoryHit, (String) state.getOrDefault("place", ""),
          (Map<String, Object>) state.getOrDefault("coordinates", Map.of()),
          (Map<String, Object>) state.getOrDefault("weather", Map.of()),
          (String) state.getOrDefault("weatherSummary", ""), (Map<String, Object>) state.getOrDefault("map", Map.of()),
          (String) state.getOrDefault("mapSummary", ""), (List<String>) state.getOrDefault("agents", List.of()), state);
    }
  }
}
