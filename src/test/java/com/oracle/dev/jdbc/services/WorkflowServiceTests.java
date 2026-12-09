package com.oracle.dev.jdbc.services;

import java.util.Map;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class WorkflowServiceTests {

  @Test
  void reusesOnlyACompleteResultForTheRequestedDate() {
    Map<String, Object> state = Map.of("map", Map.of("place", "London"), "weather", Map.of("date", "2026-10-08"));

    assertTrue(WorkflowService.hasCompleteResultForDate(state, "2026-10-08"));
    assertFalse(WorkflowService.hasCompleteResultForDate(state, "2026-10-09"));
  }

  @Test
  void doesNotReusePartialOrMalformedResults() {
    assertFalse(
        WorkflowService.hasCompleteResultForDate(Map.of("weather", Map.of("date", "2026-10-08")), "2026-10-08"));
    assertFalse(
        WorkflowService.hasCompleteResultForDate(Map.of("map", Map.of(), "weather", "unavailable"), "2026-10-08"));
  }
}
