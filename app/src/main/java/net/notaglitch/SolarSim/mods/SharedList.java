package net.notaglitch.SolarSim.mods;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Predicate;

/** A list that can be changed while others go through it. The console builds' own has no removeIf. */
final class SharedList<T> extends CopyOnWriteArrayList<T> {
    @Override public boolean removeIf(Predicate<? super T> which) {
        List<T> gone = new ArrayList<>();
        for (T t : this) if (which.test(t)) gone.add(t);
        return !gone.isEmpty() && removeAll(gone);
    }
}
