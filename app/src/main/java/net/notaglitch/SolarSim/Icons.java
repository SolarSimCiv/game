package net.notaglitch.SolarSim;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;

final class Icons {
    static final int BIO = 32;
    static final int ROCKET = 34;
    static final int FLASK = 35;
    static final int DOME = 36;
    static final int COINS = 37;
    static final int FLAG = 38;
    static final int DROP = 39;
    static final int BURN = 40;
    static final int STATION = 41;
    static final int HOME = 42;
    static final int ORBIT = 43;
    static final int PICK = 44;
    static final int PORT = 45;
    static final int CHART = 46;
    static final int FARM = 47;
    static final int BRAKE = 48;
    static final int NOTE = 49;
    static final int BOOK = 50;
    static final int REGIONS = 51;
    static final int GEAR = 52;
    static final int SHIELD = 53;
    static final int MEDIC = 54;
    static final int CHIP = 55;
    static final int PENCIL = 56;
    static final int CLOSE = 25;
    static final int COMET = 5;
    static final int DETONATE = 8;
    static final int FASTER = 13;
    static final int FLING = 1;
    static final int FOLLOW = 14;
    static final int GALAXY = 33;
    static final int GROW = 26;
    static final int HELP = 18;
    static final int HIDE = 19;
    static final int LEFT = 23;
    static final int MENU = 31;
    static final int MINUS = 22;
    static final int MOON = 3;
    static final int NONE = 0;
    static final int NOVA = 29;
    static final int PAUSE = 10;
    static final int PLANET = 2;
    static final int PLAY = 11;
    static final int PLUS = 21;
    static final int RESET = 15;
    static final int RIGHT = 24;
    static final int SCENE = 16;
    static final int SHOCK = 7;
    static final int SHOW = 20;
    static final int SHRINK = 27;
    static final int SLOWER = 12;
    static final int STABILIZE = 9;
    static final int STAR = 4;
    static final int SUPERNOVA = 28;
    static final int TRAILS = 17;
    static final int WELL = 6;
    static final int WIND = 30;
    private final Paint p = new Paint(1);
    private final Path path = new Path();
    private final Path path2 = new Path();
    private final RectF rf = new RectF();

    Icons() {
        this.p.setStrokeCap(Paint.Cap.ROUND);
        this.p.setStrokeJoin(Paint.Join.ROUND);
    }

    /** the interface's icons as mods know them: solarsim:ui/ and the name */
    private static final String[] NAMES = {"none", "fling", "planet", "moon", "star", "comet", "well", "shock", "detonate", "stabilize", "pause", "play", "slower", "faster", "follow", "reset", "scene", "trails", "help", "hide", "show", "plus", "minus", "left", "right", "close", "grow", "shrink", "supernova", "nova", "wind", "menu", "bio", "galaxy", "rocket", "flask", "dome", "coins", "flag", "drop", "burn", "station", "home", "orbit", "pick", "port", "chart", "farm", "brake", "note", "book", "regions", "gear", "shield", "medic", "chip", "pencil"};
    private static final net.notaglitch.solarsim.api.ModId[] IDS = new net.notaglitch.solarsim.api.ModId[NAMES.length];

    private static boolean modded(Canvas canvas, int i, float x, float y, float half, int alpha) {
        var art = CivView.art();
        if (art == null || i < 0 || i >= NAMES.length || NAMES[i] == null) return false;
        if (IDS[i] == null) IDS[i] = net.notaglitch.solarsim.api.ModId.of("solarsim", "ui/" + NAMES[i]);
        return art.drawIcon(canvas, IDS[i], null, x - half, y - half, x + half, y + half, alpha);
    }

    void draw(Canvas canvas, int i, float f, float f2, float f3, int i2) {
        if (modded(canvas, i, f, f2, f3, i2 >>> 24)) return;
        this.p.setColor(i2);
        this.p.setStrokeWidth(Math.max(1.5f, 0.15f * f3));
        switch (i) {
            case 0:
                stroke();
                canvas.drawCircle(f, f2, 0.7f * f3, this.p);
                canvas.drawLine(f - (0.5f * f3), f2 + (0.5f * f3), f + (0.5f * f3), f2 - (0.5f * f3), this.p);
                break;
            case 1:
                fill();
                canvas.drawCircle(f - (0.55f * f3), (0.55f * f3) + f2, 0.22f * f3, this.p);
                stroke();
                canvas.drawLine(f - (0.4f * f3), f2 + (0.4f * f3), f + (0.65f * f3), f2 - (0.65f * f3), this.p);
                canvas.drawLine(f + (0.65f * f3), f2 - (0.65f * f3), f + (0.15f * f3), f2 - (0.62f * f3), this.p);
                canvas.drawLine(f + (0.65f * f3), f2 - (0.65f * f3), f + (0.62f * f3), f2 - (0.15f * f3), this.p);
                break;
            case 2:
                fill();
                canvas.drawCircle(f, f2, 0.45f * f3, this.p);
                stroke();
                canvas.save();
                canvas.rotate(-20.0f, f, f2);
                this.rf.set(f - (0.95f * f3), f2 - (0.28f * f3), (0.95f * f3) + f, (0.28f * f3) + f2);
                canvas.drawArc(this.rf, -10.0f, 200.0f, false, this.p);
                canvas.restore();
                break;
            case 3:
                fill();
                this.path.reset();
                this.path.addCircle(f, f2, 0.7f * f3, Path.Direction.CW);
                this.path2.reset();
                this.path2.addCircle((0.4f * f3) + f, f2 - (0.25f * f3), 0.6f * f3, Path.Direction.CW);
                this.path.op(this.path2, Path.Op.DIFFERENCE);
                canvas.drawPath(this.path, this.p);
                break;
            case 4:
                fill();
                starPath(f, f2, f3 * 0.9f, f3 * 0.3f, 4, 0.0f);
                canvas.drawPath(this.path, this.p);
                break;
            case 5:
                fill();
                canvas.drawCircle((0.4f * f3) + f, f2 - (0.4f * f3), 0.28f * f3, this.p);
                stroke();
                canvas.drawLine(f + (0.2f * f3), f2 - (0.2f * f3), f - (0.75f * f3), f2 + (0.75f * f3), this.p);
                canvas.drawLine(f + (0.05f * f3), f2 - (0.45f * f3), f - (0.6f * f3), f2 + (0.2f * f3), this.p);
                canvas.drawLine(f + (0.45f * f3), f2 - (0.05f * f3), f - (0.2f * f3), f2 + (0.6f * f3), this.p);
                break;
            case 6:
                stroke();
                int i3 = 0;
                while (true) {
                    int i4 = i3;
                    if (i4 < 3) {
                        float f4 = (0.85f - (i4 * 0.28f)) * f3;
                        this.rf.set(f - f4, f2 - f4, f + f4, f4 + f2);
                        canvas.drawArc(this.rf, i4 * 110, 250.0f, false, this.p);
                        i3 = i4 + 1;
                    } else {
                        fill();
                        canvas.drawCircle(f, f2, 0.12f * f3, this.p);
                        break;
}
                    
                }
                break;
            case 7:
                fill();
                canvas.drawCircle(f, f2, 0.22f * f3, this.p);
                stroke();
                int i5 = 0;
                while (true) {
                    int i6 = i5;
                    if (i6 < 8) {
                        double d = (((double) i6) * 3.141592653589793d) / 4.0d;
                        canvas.drawLine(f + (((float) Math.cos(d)) * f3 * 0.45f), f2 + (((float) Math.sin(d)) * f3 * 0.45f), f + (((float) Math.cos(d)) * f3 * 0.85f), f2 + (((float) Math.sin(d)) * f3 * 0.85f), this.p);
                        i5 = i6 + 1;
                    } else { break; }
                    
                }
                break;
            case 8:
                fill();
                starPath(f, f2, f3 * 0.95f, f3 * 0.45f, 9, 0.2f);
                canvas.drawPath(this.path, this.p);
                break;
            case 9:
                stroke();
                canvas.drawCircle(f, f2, 0.72f * f3, this.p);
                fill();
                canvas.drawCircle(f, f2, 0.2f * f3, this.p);
                canvas.drawCircle((0.51f * f3) + f, f2 - (0.51f * f3), 0.17f * f3, this.p);
                break;
            case 10:
                fill();
                this.rf.set(f - (0.5f * f3), f2 - (0.6f * f3), f - (0.15f * f3), (0.6f * f3) + f2);
                canvas.drawRoundRect(this.rf, 0.08f * f3, 0.08f * f3, this.p);
                this.rf.set((0.15f * f3) + f, f2 - (0.6f * f3), (0.5f * f3) + f, (0.6f * f3) + f2);
                canvas.drawRoundRect(this.rf, 0.08f * f3, 0.08f * f3, this.p);
                break;
            case PLAY /* 11 */:
                fill();
                this.path.reset();
                this.path.moveTo(f - (0.4f * f3), f2 - (0.6f * f3));
                this.path.lineTo((0.6f * f3) + f, f2);
                this.path.lineTo(f - (0.4f * f3), (0.6f * f3) + f2);
                this.path.close();
                canvas.drawPath(this.path, this.p);
                break;
            case SLOWER /* 12 */:
            case FASTER /* 13 */:
                fill();
                float f5 = i == FASTER ? 1.0f : -1.0f;
                int i7 = 0;
                while (true) {
                    int i8 = i7;
                    if (i8 < 2) {
                        float f6 = ((i8 == 0 ? (-f3) * 0.35f : 0.3f * f3) * f5) + f;
                        this.path.reset();
                        this.path.moveTo(f6 - ((f5 * f3) * 0.35f), f2 - (0.5f * f3));
                        this.path.lineTo((f5 * f3 * 0.35f) + f6, f2);
                        this.path.lineTo(f6 - ((f5 * f3) * 0.35f), (0.5f * f3) + f2);
                        this.path.close();
                        canvas.drawPath(this.path, this.p);
                        i7 = i8 + 1;
                    } else { break; }
                    
                }
                break;
            case FOLLOW /* 14 */:
                stroke();
                canvas.drawCircle(f, f2, 0.5f * f3, this.p);
                canvas.drawLine(f, f2 - (0.9f * f3), f, f2 - (0.65f * f3), this.p);
                canvas.drawLine(f, f2 + (0.65f * f3), f, f2 + (0.9f * f3), this.p);
                canvas.drawLine(f - (0.9f * f3), f2, f - (0.65f * f3), f2, this.p);
                canvas.drawLine(f + (0.65f * f3), f2, f + (0.9f * f3), f2, this.p);
                fill();
                canvas.drawCircle(f, f2, 0.16f * f3, this.p);
                break;
            case RESET /* 15 */:
                stroke();
                this.rf.set(f - (0.65f * f3), f2 - (0.65f * f3), (0.65f * f3) + f, (0.65f * f3) + f2);
                canvas.drawArc(this.rf, -60.0f, 290.0f, false, this.p);
                float fCos = f + (0.65f * f3 * ((float) Math.cos(Math.toRadians(-60.0d))));
                float fSin = f2 + (0.65f * f3 * ((float) Math.sin(Math.toRadians(-60.0d))));
                canvas.drawLine(fCos, fSin, fCos - (0.38f * f3), fSin - (0.05f * f3), this.p);
                canvas.drawLine(fCos, fSin, fCos + (0.02f * f3), fSin + (0.38f * f3), this.p);
                break;
            case SCENE /* 16 */:
                stroke();
                canvas.drawCircle(f, f2, 0.25f * f3, this.p);
                this.rf.set(f - (0.85f * f3), f2 - (0.45f * f3), (0.85f * f3) + f, (0.45f * f3) + f2);
                canvas.drawOval(this.rf, this.p);
                fill();
                canvas.drawCircle((0.6f * f3) + f, (0.32f * f3) + f2, 0.14f * f3, this.p);
                canvas.drawCircle(f - (0.75f * f3), f2 - (0.2f * f3), 0.1f * f3, this.p);
                break;
            case TRAILS /* 17 */:
                stroke();
                this.path.reset();
                this.path.moveTo(f - (0.85f * f3), (0.5f * f3) + f2);
                this.path.quadTo(f - (0.1f * f3), (0.6f * f3) + f2, (0.4f * f3) + f, f2 - (0.3f * f3));
                canvas.drawPath(this.path, this.p);
                fill();
                canvas.drawCircle((0.5f * f3) + f, f2 - (0.45f * f3), 0.22f * f3, this.p);
                break;
            case HELP /* 18 */:
                stroke();
                canvas.drawCircle(f, f2, 0.8f * f3, this.p);
                this.rf.set(f - (0.3f * f3), f2 - (0.5f * f3), (0.3f * f3) + f, (0.05f * f3) + f2);
                canvas.drawArc(this.rf, 180.0f, 250.0f, false, this.p);
                canvas.drawLine(f + (0.05f * f3), f2 + (0.05f * f3), f, f2 + (0.2f * f3), this.p);
                fill();
                canvas.drawCircle(f, (0.48f * f3) + f2, 0.09f * f3, this.p);
                break;
            case HIDE /* 19 */:
            case SHOW /* 20 */:
                stroke();
                this.path.reset();
                this.path.moveTo(f - (0.85f * f3), f2);
                this.path.quadTo(f, f2 - (0.85f * f3), (0.85f * f3) + f, f2);
                this.path.quadTo(f, (0.85f * f3) + f2, f - (0.85f * f3), f2);
                canvas.drawPath(this.path, this.p);
                fill();
                canvas.drawCircle(f, f2, 0.22f * f3, this.p);
                if (i == HIDE) {
                    stroke();
                    canvas.drawLine(f - (0.7f * f3), f2 + (0.7f * f3), f + (0.7f * f3), f2 - (0.7f * f3), this.p);
                }
                break;
            case PLUS /* 21 */:
                stroke();
                canvas.drawLine(f - (0.55f * f3), f2, f + (0.55f * f3), f2, this.p);
                canvas.drawLine(f, f2 - (0.55f * f3), f, f2 + (0.55f * f3), this.p);
                break;
            case MINUS /* 22 */:
                stroke();
                canvas.drawLine(f - (0.55f * f3), f2, f + (0.55f * f3), f2, this.p);
                break;
            case LEFT /* 23 */:
            case RIGHT /* 24 */:
                stroke();
                float f7 = i == RIGHT ? 1.0f : -1.0f;
                canvas.drawLine(f - ((f7 * f3) * 0.25f), f2 - (0.5f * f3), f + (f7 * f3 * 0.25f), f2, this.p);
                canvas.drawLine(f + (f7 * f3 * 0.25f), f2, f - ((f7 * f3) * 0.25f), f2 + (0.5f * f3), this.p);
                break;
            case CLOSE /* 25 */:
                stroke();
                canvas.drawLine(f - (0.45f * f3), f2 - (0.45f * f3), f + (0.45f * f3), f2 + (0.45f * f3), this.p);
                canvas.drawLine(f - (0.45f * f3), f2 + (0.45f * f3), f + (0.45f * f3), f2 - (0.45f * f3), this.p);
                break;
            case GROW /* 26 */:
            case SHRINK /* 27 */:
                stroke();
                canvas.drawCircle(f, f2, 0.75f * f3, this.p);
                canvas.drawLine(f - (0.38f * f3), f2, f + (0.38f * f3), f2, this.p);
                if (i == GROW) {
                    canvas.drawLine(f, f2 - (0.38f * f3), f, f2 + (0.38f * f3), this.p);
                }
                break;
            case SUPERNOVA /* 28 */:
                fill();
                starPath(f, f2, f3 * 0.95f, f3 * 0.38f, 8, 0.2f);
                canvas.drawPath(this.path, this.p);
                this.p.setColor(-14671824);
                canvas.drawCircle(f, f2, 0.2f * f3, this.p);
                this.p.setColor(i2);
                stroke();
                canvas.drawCircle(f, f2, 0.2f * f3, this.p);
                break;
            case NOVA /* 29 */:
                fill();
                canvas.drawCircle(f, f2, 0.28f * f3, this.p);
                stroke();
                canvas.drawCircle(f, f2, 0.55f * f3, this.p);
                this.rf.set(f - (0.85f * f3), f2 - (0.85f * f3), (0.85f * f3) + f, (0.85f * f3) + f2);
                int i9 = 0;
                while (true) {
                    int i10 = i9;
                    if (i10 < 4) {
                        canvas.drawArc(this.rf, (i10 * 90) + RESET, 50.0f, false, this.p);
                        i9 = i10 + 1;
                    } else { break; }
                    
                }
                break;
            case WIND /* 30 */:
                fill();
                canvas.drawCircle(f - (0.6f * f3), f2, 0.26f * f3, this.p);
                stroke();
                for (int i11 = -1; i11 <= 1; i11++) {
                    float f8 = (i11 * f3 * 0.42f) + f2;
                    this.path.reset();
                    this.path.moveTo(f - (0.2f * f3), f8);
                    this.path.quadTo((0.3f * f3) + f, f8 - (0.2f * f3), (0.85f * f3) + f, f8 + (i11 * f3 * 0.12f));
                    canvas.drawPath(this.path, this.p);
                }
                break;
            case MENU /* 31 */:
                fill();
                int i12 = 0;
                while (true) {
                    int i13 = i12;
                    if (i13 < 3) {
                        for (int i14 = 0; i14 < 3; i14++) {
                            canvas.drawCircle(((i13 - 1) * f3 * 0.6f) + f, ((i14 - 1) * f3 * 0.6f) + f2, 0.17f * f3, this.p);
                        }
                        i12 = i13 + 1;
                    } else { break; }
                    
                }
                break;
            case BIO /* 32 */:
                stroke();
                this.path.reset();
                this.path.moveTo(f - (0.6f * f3), (0.65f * f3) + f2);
                this.path.quadTo(f - (0.7f * f3), f2 - (0.7f * f3), (0.7f * f3) + f, f2 - (0.7f * f3));
                this.path.quadTo((0.7f * f3) + f, (0.6f * f3) + f2, f - (0.6f * f3), (0.65f * f3) + f2);
                canvas.drawPath(this.path, this.p);
                canvas.drawLine(f - (0.6f * f3), f2 + (0.65f * f3), f + (0.25f * f3), f2 - (0.25f * f3), this.p);
                break;
            case ROCKET:
                fill();
                this.path.reset();
                this.path.moveTo(f, f2 - (0.95f * f3));
                this.path.quadTo((0.42f * f3) + f, f2 - (0.45f * f3), (0.3f * f3) + f, (0.35f * f3) + f2);
                this.path.lineTo(f - (0.3f * f3), (0.35f * f3) + f2);
                this.path.quadTo(f - (0.42f * f3), f2 - (0.45f * f3), f, f2 - (0.95f * f3));
                this.path.close();
                canvas.drawPath(this.path, this.p);
                this.path.reset();
                this.path.moveTo(f - (0.3f * f3), f2);
                this.path.lineTo(f - (0.62f * f3), (0.55f * f3) + f2);
                this.path.lineTo(f - (0.28f * f3), (0.4f * f3) + f2);
                this.path.close();
                this.path.moveTo((0.3f * f3) + f, f2);
                this.path.lineTo((0.62f * f3) + f, (0.55f * f3) + f2);
                this.path.lineTo((0.28f * f3) + f, (0.4f * f3) + f2);
                this.path.close();
                canvas.drawPath(this.path, this.p);
                canvas.drawCircle(f, (0.72f * f3) + f2, 0.16f * f3, this.p);
                break;
            case FLASK:
                stroke();
                this.path.reset();
                this.path.moveTo(f - (0.22f * f3), f2 - (0.85f * f3));
                this.path.lineTo(f - (0.22f * f3), f2 - (0.25f * f3));
                this.path.lineTo(f - (0.7f * f3), (0.75f * f3) + f2);
                this.path.lineTo((0.7f * f3) + f, (0.75f * f3) + f2);
                this.path.lineTo((0.22f * f3) + f, f2 - (0.25f * f3));
                this.path.lineTo((0.22f * f3) + f, f2 - (0.85f * f3));
                canvas.drawPath(this.path, this.p);
                canvas.drawLine(f - (0.35f * f3), f2 - (0.85f * f3), (0.35f * f3) + f, f2 - (0.85f * f3), this.p);
                fill();
                this.path.reset();
                this.path.moveTo(f - (0.45f * f3), (0.25f * f3) + f2);
                this.path.lineTo((0.45f * f3) + f, (0.25f * f3) + f2);
                this.path.lineTo((0.65f * f3) + f, (0.7f * f3) + f2);
                this.path.lineTo(f - (0.65f * f3), (0.7f * f3) + f2);
                this.path.close();
                canvas.drawPath(this.path, this.p);
                break;
            case DOME:
                stroke();
                this.rf.set(f - (0.75f * f3), f2 - (0.6f * f3), (0.75f * f3) + f, (0.9f * f3) + f2);
                canvas.drawArc(this.rf, 180.0f, 180.0f, false, this.p);
                canvas.drawLine(f - (0.9f * f3), (0.15f * f3) + f2, (0.9f * f3) + f, (0.15f * f3) + f2, this.p);
                canvas.drawLine(f, f2 - (0.6f * f3), f, (0.15f * f3) + f2, this.p);
                canvas.drawLine(f - (0.5f * f3), f2 - (0.4f * f3), (0.5f * f3) + f, f2 - (0.4f * f3), this.p);
                fill();
                canvas.drawCircle(f, f2 - (0.75f * f3), 0.1f * f3, this.p);
                break;
            case COINS:
                stroke();
                for (int k = 0; k < 3; k++) {
                    float yy = ((0.5f - (k * 0.42f)) * f3) + f2;
                    this.rf.set(f - (0.65f * f3), yy - (0.22f * f3), (0.65f * f3) + f, (0.22f * f3) + yy);
                    canvas.drawOval(this.rf, this.p);
                }
                break;
            case FLAG:
                stroke();
                canvas.drawLine(f - (0.55f * f3), f2 - (0.85f * f3), f - (0.55f * f3), (0.9f * f3) + f2, this.p);
                fill();
                this.path.reset();
                this.path.moveTo(f - (0.55f * f3), f2 - (0.85f * f3));
                this.path.lineTo((0.75f * f3) + f, f2 - (0.5f * f3));
                this.path.lineTo(f - (0.55f * f3), f2 - (0.1f * f3));
                this.path.close();
                canvas.drawPath(this.path, this.p);
                break;
            case DROP:
                stroke();
                canvas.drawLine(f, f2 - (0.85f * f3), f, (0.35f * f3) + f2, this.p);
                canvas.drawLine(f - (0.4f * f3), f2 - (0.05f * f3), f, (0.38f * f3) + f2, this.p);
                canvas.drawLine((0.4f * f3) + f, f2 - (0.05f * f3), f, (0.38f * f3) + f2, this.p);
                this.rf.set(f - (0.8f * f3), (0.55f * f3) + f2, (0.8f * f3) + f, (1.4f * f3) + f2);
                canvas.drawArc(this.rf, 200.0f, 140.0f, false, this.p);
                break;
            case BURN:
                fill();
                this.path.reset();
                this.path.moveTo(f, f2 - (0.9f * f3));
                this.path.quadTo((0.75f * f3) + f, f2 - (0.1f * f3), (0.45f * f3) + f, (0.55f * f3) + f2);
                this.path.quadTo(f, (0.95f * f3) + f2, f - (0.45f * f3), (0.55f * f3) + f2);
                this.path.quadTo(f - (0.75f * f3), f2 - (0.1f * f3), f, f2 - (0.9f * f3));
                this.path.close();
                canvas.drawPath(this.path, this.p);
                break;
            case STATION:
                fill();
                this.rf.set(f - (0.22f * f3), f2 - (0.22f * f3), (0.22f * f3) + f, (0.22f * f3) + f2);
                canvas.drawRect(this.rf, this.p);
                this.rf.set(f - (0.95f * f3), f2 - (0.32f * f3), f - (0.4f * f3), (0.32f * f3) + f2);
                canvas.drawRect(this.rf, this.p);
                this.rf.set((0.4f * f3) + f, f2 - (0.32f * f3), (0.95f * f3) + f, (0.32f * f3) + f2);
                canvas.drawRect(this.rf, this.p);
                stroke();
                canvas.drawLine(f - (0.4f * f3), f2, (0.4f * f3) + f, f2, this.p);
                break;
            case HOME:
                stroke();
                this.path.reset();
                this.path.moveTo(f - (0.8f * f3), f2 - (0.05f * f3));
                this.path.lineTo(f, f2 - (0.8f * f3));
                this.path.lineTo((0.8f * f3) + f, f2 - (0.05f * f3));
                canvas.drawPath(this.path, this.p);
                this.path.reset();
                this.path.moveTo(f - (0.55f * f3), f2 - (0.25f * f3));
                this.path.lineTo(f - (0.55f * f3), (0.75f * f3) + f2);
                this.path.lineTo((0.55f * f3) + f, (0.75f * f3) + f2);
                this.path.lineTo((0.55f * f3) + f, f2 - (0.25f * f3));
                canvas.drawPath(this.path, this.p);
                break;
            case ORBIT:
                stroke();
                this.rf.set(f - (0.9f * f3), f2 - (0.5f * f3), (0.9f * f3) + f, (0.5f * f3) + f2);
                canvas.drawOval(this.rf, this.p);
                fill();
                canvas.drawCircle(f, f2, 0.28f * f3, this.p);
                canvas.drawCircle((0.62f * f3) + f, f2 - (0.36f * f3), 0.14f * f3, this.p);
                break;
            case PICK:
                stroke();
                canvas.drawLine(f - (0.6f * f3), (0.7f * f3) + f2, (0.35f * f3) + f, f2 - (0.25f * f3), this.p);
                this.rf.set(f - (0.55f * f3), f2 - (0.95f * f3), (0.95f * f3) + f, (0.45f * f3) + f2);
                canvas.drawArc(this.rf, 200.0f, 130.0f, false, this.p);
                break;
            case PORT:
                stroke();
                this.rf.set(f - (0.75f * f3), f2 - (0.75f * f3), (0.75f * f3) + f, (0.75f * f3) + f2);
                canvas.drawRoundRect(this.rf, 0.25f * f3, 0.25f * f3, this.p);
                canvas.drawLine(f, f2 - (0.45f * f3), f, (0.45f * f3) + f2, this.p);
                canvas.drawLine(f - (0.45f * f3), f2, (0.45f * f3) + f, f2, this.p);
                break;
            case FARM:
                stroke();
                canvas.drawLine(f, (0.85f * f3) + f2, f, f2 - (0.55f * f3), this.p);
                this.path.reset();
                this.path.moveTo(f, (0.15f * f3) + f2);
                this.path.quadTo(f - (0.85f * f3), (0.1f * f3) + f2, f - (0.75f * f3), f2 - (0.55f * f3));
                this.path.quadTo(f - (0.1f * f3), f2 - (0.5f * f3), f, (0.15f * f3) + f2);
                this.path.moveTo(f, f2 - (0.15f * f3));
                this.path.quadTo((0.85f * f3) + f, f2 - (0.2f * f3), (0.75f * f3) + f, f2 - (0.85f * f3));
                this.path.quadTo((0.1f * f3) + f, f2 - (0.8f * f3), f, f2 - (0.15f * f3));
                canvas.drawPath(this.path, this.p);
                canvas.drawLine(f - (0.6f * f3), (0.85f * f3) + f2, (0.6f * f3) + f, (0.85f * f3) + f2, this.p);
                break;
            case NOTE:
                // two beamed eighth notes
                fill();
                canvas.drawCircle(f - (0.55f * f3), (0.55f * f3) + f2, 0.27f * f3, this.p);
                canvas.drawCircle((0.5f * f3) + f, (0.4f * f3) + f2, 0.27f * f3, this.p);
                stroke();
                canvas.drawLine(f - (0.3f * f3), (0.55f * f3) + f2, f - (0.3f * f3), f2 - (0.65f * f3), this.p);
                canvas.drawLine((0.75f * f3) + f, (0.4f * f3) + f2, (0.75f * f3) + f, f2 - (0.8f * f3), this.p);
                canvas.drawLine(f - (0.3f * f3), f2 - (0.65f * f3), (0.75f * f3) + f, f2 - (0.8f * f3), this.p);
                break;
            case PENCIL:
                stroke();
                this.path.reset();
                this.path.moveTo(f - (0.75f * f3), (0.75f * f3) + f2);
                this.path.lineTo(f - (0.6f * f3), (0.2f * f3) + f2);
                this.path.lineTo((0.35f * f3) + f, f2 - (0.75f * f3));
                this.path.lineTo((0.75f * f3) + f, f2 - (0.35f * f3));
                this.path.lineTo(f - (0.2f * f3), (0.6f * f3) + f2);
                this.path.close();
                canvas.drawPath(this.path, this.p);
                canvas.drawLine((0.1f * f3) + f, f2 - (0.5f * f3), (0.5f * f3) + f, f2 - (0.1f * f3), this.p);
                break;
            case BRAKE:
                // flame pointing forward + backward arrow: a retro burn
                stroke();
                canvas.drawLine((0.8f * f3) + f, f2, f - (0.6f * f3), f2, this.p);
                this.path.reset();
                this.path.moveTo(f - (0.15f * f3), f2 - (0.45f * f3));
                this.path.lineTo(f - (0.65f * f3), f2);
                this.path.lineTo(f - (0.15f * f3), (0.45f * f3) + f2);
                canvas.drawPath(this.path, this.p);
                canvas.drawLine((0.8f * f3) + f, f2 - (0.75f * f3), (0.8f * f3) + f, (0.75f * f3) + f2, this.p);
                break;
            case BOOK:
                // an open book: two pages meeting at the spine
                stroke();
                this.path.reset();
                this.path.moveTo(f, f2 - (0.5f * f3));
                this.path.quadTo(f - (0.45f * f3), f2 - (0.8f * f3), f - (0.9f * f3), f2 - (0.62f * f3));
                this.path.lineTo(f - (0.9f * f3), (0.62f * f3) + f2);
                this.path.quadTo(f - (0.45f * f3), (0.45f * f3) + f2, f, (0.75f * f3) + f2);
                this.path.quadTo((0.45f * f3) + f, (0.45f * f3) + f2, (0.9f * f3) + f, (0.62f * f3) + f2);
                this.path.lineTo((0.9f * f3) + f, f2 - (0.62f * f3));
                this.path.quadTo((0.45f * f3) + f, f2 - (0.8f * f3), f, f2 - (0.5f * f3));
                canvas.drawPath(this.path, this.p);
                canvas.drawLine(f, f2 - (0.5f * f3), f, (0.75f * f3) + f2, this.p);
                break;
            case CHART:
                stroke();
                canvas.drawLine(f - (0.8f * f3), (0.8f * f3) + f2, (0.85f * f3) + f, (0.8f * f3) + f2, this.p);
                canvas.drawLine(f - (0.8f * f3), (0.8f * f3) + f2, f - (0.8f * f3), f2 - (0.85f * f3), this.p);
                this.path.reset();
                this.path.moveTo(f - (0.55f * f3), (0.35f * f3) + f2);
                this.path.lineTo(f - (0.1f * f3), f2 - (0.15f * f3));
                this.path.lineTo((0.2f * f3) + f, (0.15f * f3) + f2);
                this.path.lineTo((0.75f * f3) + f, f2 - (0.6f * f3));
                canvas.drawPath(this.path, this.p);
                break;
            case GEAR: { // a cog: eight teeth round a ring with a hub
                stroke();
                canvas.drawCircle(f, f2, 0.45f * f3, this.p);
                canvas.drawCircle(f, f2, 0.15f * f3, this.p);
                this.p.setStrokeWidth(Math.max(1.5f, 0.2f * f3));
                for (int k = 0; k < 8; k++) {
                    double a = k * Math.PI / 4;
                    float cs = (float) Math.cos(a), sn = (float) Math.sin(a);
                    canvas.drawLine(f + cs * 0.5f * f3, f2 + sn * 0.5f * f3, f + cs * 0.75f * f3, f2 + sn * 0.75f * f3, this.p);
                }
                break;
            }
            case SHIELD: { // a heater shield with a ridge down the middle
                stroke();
                this.path.reset();
                this.path.moveTo(f, f2 - 0.8f * f3);
                this.path.lineTo(f + 0.65f * f3, f2 - 0.55f * f3);
                this.path.quadTo(f + 0.65f * f3, f2 + 0.45f * f3, f, f2 + 0.85f * f3);
                this.path.quadTo(f - 0.65f * f3, f2 + 0.45f * f3, f - 0.65f * f3, f2 - 0.55f * f3);
                this.path.close();
                canvas.drawPath(this.path, this.p);
                canvas.drawLine(f, f2 - 0.55f * f3, f, f2 + 0.55f * f3, this.p);
                break;
            }
            case MEDIC: { // a rounded cross
                stroke();
                this.p.setStrokeWidth(Math.max(2f, 0.36f * f3));
                this.p.setStrokeCap(Paint.Cap.ROUND);
                canvas.drawLine(f, f2 - 0.6f * f3, f, f2 + 0.6f * f3, this.p);
                canvas.drawLine(f - 0.6f * f3, f2, f + 0.6f * f3, f2, this.p);
                break;
            }
            case CHIP: { // a chip: a square core with pins on every side
                stroke();
                this.rf.set(f - 0.45f * f3, f2 - 0.45f * f3, f + 0.45f * f3, f2 + 0.45f * f3);
                canvas.drawRoundRect(this.rf, 0.1f * f3, 0.1f * f3, this.p);
                this.rf.set(f - 0.18f * f3, f2 - 0.18f * f3, f + 0.18f * f3, f2 + 0.18f * f3);
                canvas.drawRect(this.rf, this.p);
                for (int k = -1; k <= 1; k++) {
                    float o = k * 0.25f * f3;
                    canvas.drawLine(f + o, f2 - 0.45f * f3, f + o, f2 - 0.75f * f3, this.p);
                    canvas.drawLine(f + o, f2 + 0.45f * f3, f + o, f2 + 0.75f * f3, this.p);
                    canvas.drawLine(f - 0.45f * f3, f2 + o, f - 0.75f * f3, f2 + o, this.p);
                    canvas.drawLine(f + 0.45f * f3, f2 + o, f + 0.75f * f3, f2 + o, this.p);
                }
                break;
            }
            case REGIONS: // two soft regions meeting along a curve
                stroke();
                this.path.reset();
                this.path.moveTo(f - (0.85f * f3), f2 - (0.2f * f3));
                this.path.cubicTo(f - (0.7f * f3), f2 - (0.95f * f3), (0.2f * f3) + f, f2 - (0.9f * f3), (0.8f * f3) + f, f2 - (0.35f * f3));
                this.path.cubicTo((0.95f * f3) + f, (0.3f * f3) + f2, (0.4f * f3) + f, (0.9f * f3) + f2, f - (0.25f * f3), (0.8f * f3) + f2);
                this.path.cubicTo(f - (0.85f * f3), (0.7f * f3) + f2, f - (0.95f * f3), (0.3f * f3) + f2, f - (0.85f * f3), f2 - (0.2f * f3));
                canvas.drawPath(this.path, this.p);
                this.path.reset();
                this.path.moveTo(f - (0.2f * f3), f2 - (0.85f * f3));
                this.path.cubicTo(f - (0.45f * f3), f2 - (0.2f * f3), (0.25f * f3) + f, (0.1f * f3) + f2, f - (0.05f * f3), (0.82f * f3) + f2);
                canvas.drawPath(this.path, this.p);
                fill();
                canvas.drawCircle(f - (0.45f * f3), f2 - (0.1f * f3), 0.12f * f3, this.p);
                canvas.drawCircle((0.4f * f3) + f, f2 - (0.2f * f3), 0.12f * f3, this.p);
                break;
            case GALAXY /* 33 */:
                fill();
                canvas.drawCircle(f, f2, 0.18f * f3, this.p);
                stroke();
                int i15 = 0;
                while (true) {
                    int i16 = i15;
                    if (i16 < 2) {
                        canvas.save();
                        canvas.rotate(i16 * Body.TRAIL, f, f2);
                        this.rf.set(f - (0.55f * f3), f2 - (0.55f * f3), (0.55f * f3) + f, (0.55f * f3) + f2);
                        canvas.drawArc(this.rf, 180.0f, 150.0f, false, this.p);
                        this.rf.set(f - (0.9f * f3), f2 - (0.65f * f3), (0.2f * f3) + f, (0.65f * f3) + f2);
                        canvas.drawArc(this.rf, 70.0f, 120.0f, false, this.p);
                        canvas.restore();
                        i15 = i16 + 1;
                    } else { break; }
                    
                }
                break;
        }
        this.p.setStyle(Paint.Style.FILL);
    }

    private void stroke() {
        this.p.setStyle(Paint.Style.STROKE);
    }

    private void fill() {
        this.p.setStyle(Paint.Style.FILL);
    }

    private void starPath(float f, float f2, float f3, float f4, int i, float f5) {
        this.path.reset();
        int i2 = i * 2;
        for (int i3 = 0; i3 < i2; i3++) {
            double d = (((double) f5) + ((((double) i3) * 3.141592653589793d) / ((double) i))) - 1.5707963267948966d;
            float f6 = i3 % 2 == 0 ? f3 : f4;
            float fCos = (((float) Math.cos(d)) * f6) + f;
            float fSin = (f6 * ((float) Math.sin(d))) + f2;
            if (i3 == 0) {
                this.path.moveTo(fCos, fSin);
            } else {
                this.path.lineTo(fCos, fSin);
            }
        }
        this.path.close();
    }
}
