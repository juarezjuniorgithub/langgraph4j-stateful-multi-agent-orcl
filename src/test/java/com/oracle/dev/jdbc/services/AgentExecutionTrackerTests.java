package com.oracle.dev.jdbc.services;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

class AgentExecutionTrackerTests {

  @Test
  void completedStepHasOneConsistentCompletionTimestamp() {
    AgentExecutionTracker tracker = new AgentExecutionTracker();
    String runId = tracker.start();

    tracker.startStep(runId, "weather_agent", "Fetching weather");
    tracker.completeStep(runId, "weather_agent", "Fetching weather");

    AgentExecutionTracker.Step step = tracker.progress(runId).orElseThrow().steps().getFirst();
    assertEquals(AgentExecutionTracker.Status.COMPLETED, step.status());
    assertNotNull(step.finishedAt());
    assertEquals(step.startedAt(), step.finishedAt());
    assertNull(step.error());
  }

  @Test
  void exposesTheRunFailureToProgressClients() {
    AgentExecutionTracker tracker = new AgentExecutionTracker();
    String runId = tracker.start();

    tracker.failRun(runId, "Weather provider is unavailable");

    AgentExecutionTracker.RunExecution progress = tracker.progress(runId).orElseThrow();
    assertEquals(AgentExecutionTracker.Status.FAILED, progress.status());
    assertEquals("Weather provider is unavailable", progress.error());
  }
}
