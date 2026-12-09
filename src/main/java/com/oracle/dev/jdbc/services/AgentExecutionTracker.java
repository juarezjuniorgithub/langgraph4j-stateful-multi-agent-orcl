package com.oracle.dev.jdbc.services;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedQueue;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

@Component
public class AgentExecutionTracker {

  private static final Logger log = LoggerFactory.getLogger(AgentExecutionTracker.class);

  public enum Status {
    RUNNING, COMPLETED, FAILED
  }

  public record Step(String agent, String task, Status status, String startedAt, String finishedAt, String error) {
  }

  public record RunExecution(String runId, Status status, List<Step> steps, String error) {
  }

  private static final int MAX_RUNS = 50;

  private static class Run {
    final ConcurrentLinkedQueue<Step> steps = new ConcurrentLinkedQueue<>();
    volatile Status status = Status.RUNNING;
    volatile Object result;
    volatile String error;
  }

  private final Map<String, Run> runs = new ConcurrentHashMap<>();
  private final ConcurrentLinkedQueue<String> insertionOrder = new ConcurrentLinkedQueue<>();

  public synchronized String start() {
    String runId = UUID.randomUUID().toString();
    runs.put(runId, new Run());
    insertionOrder.add(runId);
    while (insertionOrder.size() > MAX_RUNS) {
      String oldest = insertionOrder.poll();
      if (oldest != null) {
        runs.remove(oldest);
        log.info("Pruned old async run tracking entry: runId={}", oldest);
      }
    }
    log.info("Started async run tracking: runId={}, retainedRuns={}", runId, runs.size());
    return runId;
  }

  public void startStep(String runId, String agent, String task) {
    Run run = runId == null ? null : runs.get(runId);
    if (run == null) {
      return;
    }
    log.info("Run {} step started: agent='{}', task='{}'", runId, agent, task);
    run.steps.add(new Step(agent, task, Status.RUNNING, Instant.now().toString(), null, null));
  }

  public void completeStep(String runId, String agent, String task) {
    transition(runId, agent, task, Status.COMPLETED, null);
  }

  public void failStep(String runId, String agent, String task, String error) {
    transition(runId, agent, task, Status.FAILED, error);
  }

  public void completeRun(String runId, Object result) {
    Run run = runId == null ? null : runs.get(runId);
    if (run == null) {
      return;
    }
    run.result = result;
    run.status = Status.COMPLETED;
    log.info("Run {} completed", runId);
  }

  public void failRun(String runId, String error) {
    Run run = runId == null ? null : runs.get(runId);
    if (run == null) {
      return;
    }
    if (run.error == null) {
      run.error = error;
    }
    run.status = Status.FAILED;
    log.warn("Run {} failed: {}", runId, error);
  }

  public Optional<RunExecution> progress(String runId) {
    Run run = runs.get(runId);
    if (run == null) {
      return Optional.empty();
    }
    return Optional.of(new RunExecution(runId, run.status, List.copyOf(run.steps), run.error));
  }

  public Optional<Object> result(String runId) {
    Run run = runs.get(runId);
    return run == null ? Optional.empty() : Optional.ofNullable(run.result);
  }

  private void transition(String runId, String agent, String task, Status status, String error) {
    Run run = runId == null ? null : runs.get(runId);
    if (run == null) {
      return;
    }
    run.steps.stream()
        .filter(step -> step.agent().equals(agent) && step.task().equals(task) && step.status() == Status.RUNNING)
        .reduce((first, second) -> second).ifPresent(step -> run.steps.remove(step));
    String timestamp = Instant.now().toString();
    run.steps.add(new Step(agent, task, status, timestamp, status == Status.RUNNING ? null : timestamp, error));
    if (status == Status.FAILED) {
      log.warn("Run {} step failed: agent='{}', task='{}', error='{}'", runId, agent, task, error);
    } else {
      log.info("Run {} step completed: agent='{}', task='{}'", runId, agent, task);
    }
  }
}
