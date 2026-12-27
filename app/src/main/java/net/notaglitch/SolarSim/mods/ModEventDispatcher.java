package net.notaglitch.SolarSim.mods;

import net.notaglitch.solarsim.api.event.CancellableEvent;
import net.notaglitch.solarsim.api.event.Event;
import net.notaglitch.solarsim.api.event.EventBus;
import net.notaglitch.solarsim.api.event.EventPriority;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Consumer;

/** Priority-ordered, crash-isolated event bus shared across all loaded mods. */
public final class ModEventDispatcher {
    private static final class Entry {
        final String modId;
        final Class<? extends Event> type;
        final EventPriority priority;
        final boolean ignoreCancelled;
        final Consumer<Event> listener;
        volatile boolean active = true;

        Entry(String modId, Class<? extends Event> type, EventPriority priority, boolean ignoreCancelled, Consumer<Event> listener) {
            this.modId = modId;
            this.type = type;
            this.priority = priority;
            this.ignoreCancelled = ignoreCancelled;
            this.listener = listener;
        }
    }

    private final Map<Class<?>, CopyOnWriteArrayList<Entry>> listeners = new ConcurrentHashMap<>();
    private final CrashIsolator isolator;

    public ModEventDispatcher(CrashIsolator isolator) {
        this.isolator = isolator;
    }

    public EventBus forMod(String modId) {
        return new EventBus() {
            private final List<Entry> own = new ArrayList<>();

            @Override
            public <T extends Event> AutoCloseable subscribe(Class<T> eventType, Consumer<T> listener) {
                return subscribe(eventType, EventPriority.NORMAL, false, listener);
            }

            @Override
            public <T extends Event> AutoCloseable subscribe(Class<T> eventType, EventPriority priority, Consumer<T> listener) {
                return subscribe(eventType, priority, false, listener);
            }

            @Override
            @SuppressWarnings("unchecked")
            public <T extends Event> AutoCloseable subscribe(Class<T> eventType, EventPriority priority, boolean ignoreCancelled, Consumer<T> listener) {
                Entry entry = new Entry(modId, eventType, priority, ignoreCancelled, (Consumer<Event>) listener);
                CopyOnWriteArrayList<Entry> list = listeners.computeIfAbsent(eventType, k -> new SharedList<>());
                list.add(entry);
                list.sort(Comparator.comparingInt((Entry e) -> e.priority.ordinal()).thenComparing(e -> e.modId)); // the same order on every machine
                synchronized (own) { own.add(entry); }
                return () -> {
                    entry.active = false;
                    list.remove(entry);
                };
            }

            @Override
            public void unsubscribeAll() {
                synchronized (own) {
                    for (Entry e : own) {
                        e.active = false;
                        CopyOnWriteArrayList<Entry> list = listeners.get(e.type);
                        if (list != null) list.remove(e);
                    }
                    own.clear();
                }
            }
        };
    }

    public void removeMod(String modId) {
        for (CopyOnWriteArrayList<Entry> list : listeners.values()) {
            list.removeIf(e -> modId.equals(e.modId));
        }
    }

    public void clearAll() {
        listeners.clear();
    }

    /** whether any mod listens for this, so what it would be told needn't be put together */
    public boolean has(Class<? extends Event> type) {
        CopyOnWriteArrayList<Entry> list = listeners.get(type);
        return list != null && !list.isEmpty();
    }

    /** tells one mod only */
    public void dispatchTo(String modId, Event event) {
        CopyOnWriteArrayList<Entry> list = listeners.get(event.getClass());
        if (list != null) for (Entry e : list)
            if (e.active && modId.equals(e.modId)) isolator.runGuarded(modId, "event:" + event.getClass().getSimpleName(), () -> e.listener.accept(event));
    }

    /** tells only some mods */
    public void dispatch(Event event, java.util.function.Predicate<String> mods) {
        CopyOnWriteArrayList<Entry> list = listeners.get(event.getClass());
        if (list != null) for (Entry e : list)
            if (e.active && mods.test(e.modId)) isolator.runGuarded(e.modId, "event:" + event.getClass().getSimpleName(), () -> e.listener.accept(event));
    }

    public <T extends Event> T dispatch(T event) {
        CopyOnWriteArrayList<Entry> list = listeners.get(event.getClass());
        if (list == null || list.isEmpty()) return event;
        for (Entry e : list) {
            if (!e.active) continue;
            if (event instanceof CancellableEvent ce && ce.isCancelled() && !e.ignoreCancelled) continue;
            isolator.runGuarded(e.modId, "event:" + event.getClass().getSimpleName(), () -> e.listener.accept(event));
        }
        return event;
    }
}
