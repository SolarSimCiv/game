package net.notaglitch.SolarSim;

import android.graphics.Canvas;
import android.graphics.RectF;
import android.view.View;
import android.view.ViewGroup;

/** What the controller's buttons do, in a strip below the game. While it shows, the game is that much shorter. */
final class PadStrip extends View {
    private final MainActivity activity;
    private final SimView sim;
    private int height;

    PadStrip(MainActivity activity, SimView sim) {
        super(activity);
        this.activity = activity;
        this.sim = sim;
        setWillNotDraw(false);
        sim.afterFrame = this::follow;
    }

    boolean showing() {
        return height > 0;
    }

    /** after every frame of the game, which may be in the middle of drawing: the new sizes wait until that is done */
    private void follow() {
        float want = sim.pad.stripHeight();
        RectF edge = want > 0 ? activity.screenInsets() : null;
        int px = want > 0 ? Math.round(want + (edge != null ? edge.bottom : 0)) : 0;
        if (px != height) {
            height = px;
            post(this::resize);
        } else if (px > 0) {
            postInvalidateOnAnimation();
        }
    }

    private void resize() {
        ViewGroup.LayoutParams mine = getLayoutParams(), games = sim.getLayoutParams();
        if (mine == null || !(games instanceof ViewGroup.MarginLayoutParams)) return;
        mine.height = height;
        setLayoutParams(mine);
        ((ViewGroup.MarginLayoutParams) games).bottomMargin = height;
        sim.setLayoutParams(games);
    }

    @Override protected void onDraw(Canvas c) {
        if (height <= 0) return;
        RectF edge = activity.screenInsets();
        c.drawColor(0xFF04050F);
        sim.pad.drawStrip(c, getWidth(), height - (edge != null ? edge.bottom : 0), edge != null ? edge.left : 0, edge != null ? edge.right : 0);
    }
}
