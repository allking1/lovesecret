package com.project.lovesecret.support;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

/**
 * Runs tasks at the same moment: every thread waits on one latch, then all start together, so
 * their transactions really overlap in MySQL. Times out instead of hanging on a deadlock.
 */
public final class Concurrently {

    private static final long TIMEOUT_SECONDS = 30;

    private Concurrently() {}

    /** Runs every task once, all started together; results in task order. */
    @SafeVarargs
    public static <T> List<T> run(Callable<T>... tasks) throws Exception {
        return run(List.of(tasks));
    }

    /** Runs {@code task} {@code times} times in parallel. */
    public static <T> List<T> repeat(int times, Callable<T> task) throws Exception {
        List<Callable<T>> tasks = new ArrayList<>();
        for (int i = 0; i < times; i++) {
            tasks.add(task);
        }
        return run(tasks);
    }

    /** Runs every task of the list once, all started together; results in task order. */
    public static <T> List<T> runAll(List<Callable<T>> tasks) throws Exception {
        return run(tasks);
    }

    private static <T> List<T> run(List<Callable<T>> tasks) throws Exception {
        CountDownLatch ready = new CountDownLatch(tasks.size());
        CountDownLatch start = new CountDownLatch(1);
        // Not try-with-resources: ExecutorService.close() waits for every task, so a deadlocked task would
        // hang the build. shutdownNow() interrupts the threads after a timeout instead.
        ExecutorService executor = Executors.newFixedThreadPool(tasks.size());
        try {
            List<Future<T>> futures = new ArrayList<>();
            for (Callable<T> task : tasks) {
                futures.add(executor.submit(() -> {
                    ready.countDown();
                    start.await();
                    return task.call();
                }));
            }
            if (!ready.await(TIMEOUT_SECONDS, TimeUnit.SECONDS)) {
                throw new IllegalStateException("Threads did not start within " + TIMEOUT_SECONDS + " s");
            }
            start.countDown();
            List<T> results = new ArrayList<>();
            for (Future<T> future : futures) {
                results.add(future.get(TIMEOUT_SECONDS, TimeUnit.SECONDS)); // TimeoutException fails the test
            }
            return results;
        } finally {
            executor.shutdownNow();
        }
    }
}
