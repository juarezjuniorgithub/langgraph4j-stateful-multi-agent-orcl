package com.oracle.dev.jdbc.services;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ThreadExecutionLockTests {

  @Test
  void serializesOperationsForTheSameThread() throws Exception {
    ThreadExecutionLock lock = new ThreadExecutionLock();
    CountDownLatch firstStarted = new CountDownLatch(1);
    CountDownLatch releaseFirst = new CountDownLatch(1);
    CountDownLatch secondStarted = new CountDownLatch(1);

    try (ExecutorService executor = java.util.concurrent.Executors.newVirtualThreadPerTaskExecutor()) {
      Future<?> first = executor.submit(() -> lock.execute("loc-london", () -> {
        firstStarted.countDown();
        assertTrue(releaseFirst.await(2, TimeUnit.SECONDS));
        return null;
      }));
      assertTrue(firstStarted.await(2, TimeUnit.SECONDS));

      Future<?> second = executor.submit(() -> lock.execute("loc-london", () -> {
        secondStarted.countDown();
        return null;
      }));

      assertFalse(secondStarted.await(150, TimeUnit.MILLISECONDS));
      releaseFirst.countDown();
      first.get(2, TimeUnit.SECONDS);
      second.get(2, TimeUnit.SECONDS);
      assertTrue(secondStarted.await(2, TimeUnit.SECONDS));
    }
  }
}
