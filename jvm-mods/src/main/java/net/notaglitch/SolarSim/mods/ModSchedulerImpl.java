package net.notaglitch.SolarSim.mods;

import net.notaglitch.solarsim.api.scheduler.ModScheduler;
import net.notaglitch.solarsim.api.scheduler.ScheduledTask;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;

/** Bounded, crash-isolated tick &amp; async scheduler replacing raw {@code Thread}/{@code Timer}/{@code Executors}. */
public final class ModSchedulerImpl {
    private static final class TickJob implements ScheduledTask {
        final String modId;
        final Runnable task;
        long nextTick;
        final long period; // 0 = one-shot
        final AtomicBoolean cancelled = new AtomicBoolean(false);

        TickJob(String modId, Runnable task, long nextTick, long period) {
            this.modId = modId;
            this.task = task;
            this.nextTick = nextTick;
            this.period = period;
        }

        @Override public void cancel() { cancelled.set(true); }
        @Override public boolean isCancelled() { return cancelled.get(); }
    }

    private final CrashIsolator isolator;
    private final List<TickJob> jobs = new CopyOnWriteArrayList<>();
    private final ExecutorService asyncPool = Executors.newFixedThreadPool(2, r -> {
        Thread t = new Thread(r, "solarsim-mod-async");
        t.setDaemon(true);
        return t;
    });
    private long tickCounter;
    /** tasks one mod may have waiting */
    private volatile int most = 1024;
    private final java.util.Map<String, java.util.concurrent.atomic.AtomicInteger> background = new java.util.concurrent.ConcurrentHashMap<>();

    public void setLimit(int tasks) { most = tasks; }

    private void add(TickJob job) {
        if (job.task == null) throw new IllegalArgumentException("No task given");
        int n = 0;
        for (TickJob j : jobs) if (j.modId.equals(job.modId) && !j.cancelled.get()) n++;
        if (n >= most) throw new IllegalStateException("A mod can have at most " + most + " tasks waiting");
        jobs.add(job);
    }

    public ModSchedulerImpl(CrashIsolator isolator) {
        this.isolator = isolator;
    }

    public ModScheduler forMod(String modId) {
        return new ModScheduler() {
            @Override
            public ScheduledTask runLater(long delayTicks, Runnable task) {
                TickJob job = new TickJob(modId, task, tickCounter + Math.max(0, delayTicks), 0);
                add(job);
                return job;
            }

            @Override
            public ScheduledTask runRepeating(long initialDelayTicks, long periodTicks, Runnable task) {
                TickJob job = new TickJob(modId, task, tickCounter + Math.max(0, initialDelayTicks), Math.max(1, periodTicks));
                add(job);
                return job;
            }

            @Override
            public ScheduledTask runAsync(Runnable task) {
                if (task == null) throw new IllegalArgumentException("No task given");
                AtomicBoolean cancelled = new AtomicBoolean(false);
                var waiting = background.computeIfAbsent(modId, k -> new java.util.concurrent.atomic.AtomicInteger());
                if (waiting.incrementAndGet() > most) {
                    waiting.decrementAndGet();
                    throw new IllegalStateException("A mod can have at most " + most + " tasks waiting");
                }
                asyncPool.submit(() -> {
                    CrashIsolator.markAsync();
                    try {
                        if (!cancelled.get()) isolator.runGuarded(modId, "async", task);
                    } finally {
                        waiting.decrementAndGet();
                    }
                });
                return new ScheduledTask() {
                    @Override public void cancel() { cancelled.set(true); }
                    @Override public boolean isCancelled() { return cancelled.get(); }
                };
            }
        };
    }

    public void tick() {
        tickCounter++;
        for (TickJob j : jobs) {
            if (j.cancelled.get()) {
                jobs.remove(j);
                continue;
            }
            if (tickCounter >= j.nextTick) {
                isolator.runGuarded(j.modId, "scheduler", j.task);
                if (j.period > 0 && !j.cancelled.get()) {
                    j.nextTick = tickCounter + j.period;
                } else {
                    jobs.remove(j);
                }
            }
        }
    }

    public void cancelMod(String modId) {
        for (TickJob j : jobs) {
            if (modId.equals(j.modId)) {
                j.cancel();
                jobs.remove(j);
            }
        }
    }

    public void shutdown() {
        for (TickJob j : jobs) j.cancel();
        jobs.clear();
        asyncPool.shutdownNow();
    }
}
