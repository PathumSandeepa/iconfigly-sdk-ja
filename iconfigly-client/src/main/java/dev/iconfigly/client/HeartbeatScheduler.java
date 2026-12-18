package dev.iconfigly.client;

import java.time.Duration;
import java.util.Objects;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;

final class HeartbeatScheduler {

    private static final double JITTER_FACTOR = 0.15d;

    private final Duration baseInterval;
    private final Runnable heartbeatTask;
    private final Runnable deregisterTask;
    private final Consumer<Throwable> onError;
    private final boolean shutdownHookEnabled;
    private final ScheduledExecutorService executor;
    private final AtomicBoolean closed = new AtomicBoolean(false);
    private Thread shutdownHook;

    HeartbeatScheduler(
            Duration baseInterval,
            Runnable heartbeatTask,
            Runnable deregisterTask,
            Consumer<Throwable> onError,
            boolean shutdownHookEnabled
    ) {
        this.baseInterval = Objects.requireNonNull(baseInterval, "baseInterval");
        this.heartbeatTask = Objects.requireNonNull(heartbeatTask, "heartbeatTask");
        this.deregisterTask = Objects.requireNonNull(deregisterTask, "deregisterTask");
        this.onError = onError;
        this.shutdownHookEnabled = shutdownHookEnabled;
        this.executor = Executors.newSingleThreadScheduledExecutor(runnable -> {
            Thread thread = new Thread(runnable, "iconfigly-heartbeat");
            thread.setDaemon(true);
            return thread;
        });
    }

    static long computeJitteredDelayMillis(Duration interval) {
        long baseMillis = Math.max(1L, interval.toMillis());
        double offset = ThreadLocalRandom.current().nextDouble(-JITTER_FACTOR, JITTER_FACTOR);
        return Math.max(1L, Math.round(baseMillis * (1.0d + offset)));
    }

    void start() {
        if (closed.get() || baseInterval.isZero() || baseInterval.isNegative()) {
            return;
        }
        registerShutdownHook();
        scheduleNext();
    }

    void stop() {
        if (!closed.compareAndSet(false, true)) {
            return;
        }
        unregisterShutdownHook();
        executor.shutdownNow();
    }

    private void registerShutdownHook() {
        if (!shutdownHookEnabled) {
            return;
        }
        Thread hook = new Thread(() -> {
            if (closed.compareAndSet(false, true)) {
                executor.shutdownNow();
                runSafely(deregisterTask);
            }
        }, "iconfigly-shutdown");
        this.shutdownHook = hook;
        Runtime.getRuntime().addShutdownHook(hook);
    }

    private void unregisterShutdownHook() {
        if (shutdownHook == null) {
            return;
        }
        try {
            Runtime.getRuntime().removeShutdownHook(shutdownHook);
        } catch (IllegalStateException ignored) {
        }
    }

    private void scheduleNext() {
        if (closed.get() || executor.isShutdown()) {
            return;
        }
        long delayMillis = computeJitteredDelayMillis(baseInterval);
        executor.schedule(this::runTick, delayMillis, TimeUnit.MILLISECONDS);
    }

    private void runTick() {
        if (closed.get()) {
            return;
        }
        try {
            heartbeatTask.run();
        } catch (Throwable ex) {
            if (onError != null) {
                onError.accept(ex);
            }
        } finally {
            scheduleNext();
        }
    }

    private void runSafely(Runnable task) {
        try {
            task.run();
        } catch (Throwable ex) {
            if (onError != null) {
                onError.accept(ex);
            }
        }
    }
}
