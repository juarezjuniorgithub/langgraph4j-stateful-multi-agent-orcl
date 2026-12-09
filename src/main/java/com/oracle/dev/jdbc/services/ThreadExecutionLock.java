package com.oracle.dev.jdbc.services;

import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import java.util.concurrent.locks.ReentrantLock;

final class ThreadExecutionLock {

  private final ConcurrentMap<String, LockReference> locks = new ConcurrentHashMap<>();

  <T> T execute(String threadId, ThrowingSupplier<T> action) throws Exception {
    LockReference reference = locks.compute(threadId, (ignored, current) -> {
      LockReference lock = current == null ? new LockReference() : current;
      lock.holders++;
      return lock;
    });
    reference.lock.lock();
    try {
      return action.get();
    } finally {
      reference.lock.unlock();
      locks.computeIfPresent(threadId, (ignored, current) -> {
        current.holders--;
        return current.holders == 0 ? null : current;
      });
    }
  }

  @FunctionalInterface
  interface ThrowingSupplier<T> {
    T get() throws Exception;
  }

  private static final class LockReference {
    private final ReentrantLock lock = new ReentrantLock();
    private int holders;
  }
}
