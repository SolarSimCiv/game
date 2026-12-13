package android.graphics;

public class DashPathEffect extends PathEffect {
    final float[] intervals;
    final float phase;

    public DashPathEffect(float[] intervals, float phase) {
        this.intervals = intervals == null ? new float[]{4f, 4f} : intervals.clone();
        this.phase = phase;
    }
}
