package net.notaglitch.SolarSim;

import org.teavm.jso.JSBody;
import org.teavm.jso.JSByRef;
import org.teavm.jso.JSFunctor;
import org.teavm.jso.JSObject;
import org.teavm.jso.typedarrays.Int8Array;

/** The console version's one way out, for a browser: written by gen.mjs, answered by web/hal.js. */
public final class ConsoleNative {
    private ConsoleNative() {}
    public static final int PLAT_WII = 1, PLAT_VITA = 2, PLAT_IOS = 3, PLAT_TVOS = 4, PLAT_XBOX = 5;

    public static int platformPollFrame() { return 1; }
    /** the browser calls back for every frame: nothing here may ever wait */
    static void loop(Runnable frame) { nextFrame(() -> { loop(frame); frame.run(); }); }
    @JSFunctor interface Tick extends JSObject { void tick(); }
    @JSBody(params = {"f"}, script = "HB.nextFrame(f);")
    private static native void nextFrame(Tick f);

    @JSBody(params = {}, script = "HB.platformInit();")
    public static native void platformInit();
    public static int platformId() { return 6; }
    @JSBody(params = {}, script = "return HB.screenWidth();")
    public static native int screenWidth();
    @JSBody(params = {}, script = "return HB.screenHeight();")
    public static native int screenHeight();
    @JSBody(params = {}, script = "return HB.screenDensity();")
    public static native float screenDensity();
    public static int screenRefreshHz() { return 60; }
    @JSBody(params = {}, script = "return HB.consumePauseRequest();")
    public static native int consumePauseRequest();
    public static int hasBrowser() { return 1; }
    public static int hasNativeIme() { return 1; }
    public static int exitRequested() { return 0; }
    @JSBody(params = {}, script = "HB.requestExit();")
    public static native void requestExit();
    @JSBody(params = {}, script = "HB.platformShutdown();")
    public static native void platformShutdown();
    @JSBody(params = {"url"}, script = "return HB.openUrl(url);")
    public static native int openUrl(String url);
    @JSBody(params = {}, script = "return HB.deviceInfo();")
    public static native String deviceInfo();
    @JSBody(params = {"msg"}, script = "HB.logLine(msg);")
    public static native void logLine(String msg);
    @JSBody(params = {}, script = "HB.beginFrame();")
    public static native void beginFrame();
    @JSBody(params = {}, script = "HB.endFrame();")
    public static native void endFrame();
    @JSBody(params = {}, script = "return HB.save();")
    public static native int save();
    @JSBody(params = {}, script = "HB.restore();")
    public static native void restore();
    @JSBody(params = {"alpha"}, script = "return HB.saveLayerAlpha(alpha);")
    public static native int saveLayerAlpha(int alpha);
    @JSBody(params = {"dx", "dy"}, script = "HB.translate(dx, dy);")
    public static native void translate(float dx, float dy);
    @JSBody(params = {"deg"}, script = "HB.rotate(deg);")
    public static native void rotate(float deg);
    @JSBody(params = {"sx", "sy"}, script = "HB.scale(sx, sy);")
    public static native void scale(float sx, float sy);
    @JSBody(params = {"l", "t", "r", "b"}, script = "return HB.clipRect(l, t, r, b);")
    public static native int clipRect(float l, float t, float r, float b);
    @JSBody(params = {"ops", "opCount", "coords", "fillType"}, script = "return HB.clipPath(ops, opCount, coords, fillType);")
    public static native int clipPath(@JSByRef(optional = true) byte[] ops, int opCount, @JSByRef(optional = true) float[] coords, int fillType);
    @JSBody(params = {"tex", "w", "h"}, script = "return HB.bindTarget(tex, w, h);")
    public static native int bindTarget(int tex, int w, int h);
    @JSBody(params = {"tex"}, script = "HB.texFresh(tex);")
    public static native void texFresh(int tex);
    @JSBody(params = {}, script = "HB.clearShader();")
    public static native void clearShader();
    @JSBody(params = {"x0", "y0", "x1", "y1", "colors", "pos", "count", "tileMode"}, script = "HB.setLinearGradient(x0, y0, x1, y1, colors, pos, count, tileMode);")
    public static native void setLinearGradient(float x0, float y0, float x1, float y1, @JSByRef(optional = true) int[] colors, @JSByRef(optional = true) float[] pos, int count, int tileMode);
    @JSBody(params = {"cx", "cy", "r", "colors", "pos", "count", "tileMode"}, script = "HB.setRadialGradient(cx, cy, r, colors, pos, count, tileMode);")
    public static native void setRadialGradient(float cx, float cy, float r, @JSByRef(optional = true) int[] colors, @JSByRef(optional = true) float[] pos, int count, int tileMode);
    @JSBody(params = {"cx", "cy", "colors", "pos", "count"}, script = "HB.setSweepGradient(cx, cy, colors, pos, count);")
    public static native void setSweepGradient(float cx, float cy, @JSByRef(optional = true) int[] colors, @JSByRef(optional = true) float[] pos, int count);
    @JSBody(params = {"tex", "tileX", "tileY"}, script = "HB.setBitmapShader(tex, tileX, tileY);")
    public static native void setBitmapShader(int tex, int tileX, int tileY);
    @JSBody(params = {"alpha"}, script = "HB.setComposeAlpha(alpha);")
    public static native void setComposeAlpha(float alpha);
    @JSBody(params = {"argb"}, script = "HB.drawColor(argb);")
    public static native void drawColor(int argb);
    @JSBody(params = {"x", "y", "size", "argb", "cap"}, script = "HB.drawPoint(x, y, size, argb, cap);")
    public static native void drawPoint(float x, float y, float size, int argb, int cap);
    @JSBody(params = {"x0", "y0", "x1", "y1", "w", "argb", "cap"}, script = "HB.drawLine(x0, y0, x1, y1, w, argb, cap);")
    public static native void drawLine(float x0, float y0, float x1, float y1, float w, int argb, int cap);
    @JSBody(params = {"pts", "offset", "count", "w", "argb", "cap"}, script = "HB.drawLines(pts, offset, count, w, argb, cap);")
    public static native void drawLines(@JSByRef(optional = true) float[] pts, int offset, int count, float w, int argb, int cap);
    @JSBody(params = {"l", "t", "r", "b", "style", "strokeW", "argb", "aa"}, script = "HB.drawRect(l, t, r, b, style, strokeW, argb, aa);")
    public static native void drawRect(float l, float t, float r, float b, int style, float strokeW, int argb, int aa);
    @JSBody(params = {"l", "t", "r", "b", "rx", "ry", "style", "strokeW", "argb", "aa"}, script = "HB.drawRoundRect(l, t, r, b, rx, ry, style, strokeW, argb, aa);")
    public static native void drawRoundRect(float l, float t, float r, float b, float rx, float ry, int style, float strokeW, int argb, int aa);
    @JSBody(params = {"cx", "cy", "rad", "style", "strokeW", "argb", "aa"}, script = "HB.drawCircle(cx, cy, rad, style, strokeW, argb, aa);")
    public static native void drawCircle(float cx, float cy, float rad, int style, float strokeW, int argb, int aa);
    @JSBody(params = {"l", "t", "r", "b", "style", "strokeW", "argb", "aa"}, script = "HB.drawOval(l, t, r, b, style, strokeW, argb, aa);")
    public static native void drawOval(float l, float t, float r, float b, int style, float strokeW, int argb, int aa);
    @JSBody(params = {"l", "t", "r", "b", "startDeg", "sweepDeg", "useCenter", "style", "strokeW", "argb", "cap"}, script = "HB.drawArc(l, t, r, b, startDeg, sweepDeg, useCenter, style, strokeW, argb, cap);")
    public static native void drawArc(float l, float t, float r, float b, float startDeg, float sweepDeg, int useCenter, int style, float strokeW, int argb, int cap);
    @JSBody(params = {"ops", "opCount", "coords", "fillType", "style", "strokeW", "argb", "cap", "join", "aa"}, script = "HB.drawPath(ops, opCount, coords, fillType, style, strokeW, argb, cap, join, aa);")
    public static native void drawPath(@JSByRef(optional = true) byte[] ops, int opCount, @JSByRef(optional = true) float[] coords, int fillType, int style, float strokeW, int argb, int cap, int join, int aa);
    @JSBody(params = {"tex", "sl", "st", "sr", "sb", "dl", "dt", "dr", "db", "alpha", "filter"}, script = "HB.drawBitmap(tex, sl, st, sr, sb, dl, dt, dr, db, alpha, filter);")
    public static native void drawBitmap(int tex, float sl, float st, float sr, float sb, float dl, float dt, float dr, float db, int alpha, int filter);
    @JSBody(params = {"w", "h", "isRenderTarget"}, script = "return HB.texCreate(w, h, isRenderTarget);")
    public static native int texCreate(int w, int h, int isRenderTarget);
    @JSBody(params = {"w", "h", "argb"}, script = "return HB.texCreateArgb(w, h, argb);")
    public static native int texCreateArgb(int w, int h, @JSByRef(optional = true) int[] argb);
    @JSBody(params = {"png", "w", "h"}, script = "return HB.texPng(png, w, h);")
    public static native int texPng(@JSByRef(optional = true) byte[] png, int w, int h);
    @JSBody(params = {"tex", "argb"}, script = "HB.texErase(tex, argb);")
    public static native void texErase(int tex, int argb);
    @JSBody(params = {"tex"}, script = "HB.texDestroy(tex);")
    public static native void texDestroy(int tex);
    @JSBody(params = {"path"}, script = "return HB.assetExists(path);")
    public static native int assetExists(String path);
    @JSBody(params = {}, script = "HB.inputPoll();")
    public static native void inputPoll();
    @JSBody(params = {}, script = "return HB.inputEventCount();")
    public static native int inputEventCount();
    @JSBody(params = {"i"}, script = "return HB.inputEventType(i);")
    public static native int inputEventType(int i);
    @JSBody(params = {"i"}, script = "return HB.inputEventId(i);")
    public static native int inputEventId(int i);
    @JSBody(params = {"i"}, script = "return HB.inputEventA(i);")
    public static native int inputEventA(int i);
    @JSBody(params = {"i"}, script = "return HB.inputEventB(i);")
    public static native float inputEventB(int i);
    @JSBody(params = {"i"}, script = "return HB.inputEventC(i);")
    public static native float inputEventC(int i);
    @JSBody(params = {"title", "initial", "kind"}, script = "return HB.openIme(title, initial, kind);")
    public static native int openIme(String title, String initial, int kind);
    @JSBody(params = {}, script = "return HB.imeState();")
    public static native int imeState();
    @JSBody(params = {}, script = "return HB.imeText();")
    public static native String imeText();
    @JSBody(params = {"on"}, script = "HB.setRearZoom(on);")
    public static native void setRearZoom(int on);
    @JSBody(params = {}, script = "HB.audioInit();")
    public static native void audioInit();
    @JSBody(params = {"name"}, script = "return HB.sfxLoad(name);")
    public static native int sfxLoad(String name);
    @JSBody(params = {"id"}, script = "HB.sfxUnload(id);")
    public static native void sfxUnload(int id);
    @JSBody(params = {"id", "l", "r"}, script = "HB.sfxPlay(id, l, r);")
    public static native void sfxPlay(int id, float l, float r);
    @JSBody(params = {"name", "vol", "loop"}, script = "HB.musicPlay(name, vol, loop);")
    public static native void musicPlay(String name, float vol, int loop);
    @JSBody(params = {"vol"}, script = "HB.musicVolume(vol);")
    public static native void musicVolume(float vol);
    @JSBody(params = {}, script = "HB.musicStop();")
    public static native void musicStop();
    @JSBody(params = {"paused"}, script = "HB.musicPause(paused);")
    public static native void musicPause(int paused);
    @JSBody(params = {}, script = "return HB.musicEnded();")
    public static native int musicEnded();
    @JSBody(params = {}, script = "return HB.musicPosMs();")
    public static native int musicPosMs();
    @JSBody(params = {}, script = "return HB.musicDurMs();")
    public static native int musicDurMs();
    @JSBody(params = {}, script = "return HB.touchDevice();")
    public static native boolean touchDevice();
    @JSBody(params = {"name"}, script = "return HB.storeGet(name);")
    public static native String storeGet(String name);
    @JSBody(params = {"name", "text"}, script = "HB.storePut(name, text);")
    public static native void storePut(String name, String text);
    @JSBody(params = {}, script = "return HB.now();")
    public static native double now();
    @JSBody(params = {}, script = "return HB.randomInt();")
    public static native int randomInt();
    @JSBody(params = {}, script = "return HB.startSeed();")
    public static native int startSeed();
    @JSBody(params = {}, script = "return HB.storeFailed();")
    public static native boolean storeFailed();
    @JSBody(params = {}, script = "HB.keep();")
    public static native void keep();
    @JSBody(params = {"folder"}, script = "HB.fileOpen(folder);")
    public static native void fileOpen(boolean folder);
    @JSBody(params = {}, script = "return HB.hasFolders();")
    public static native boolean hasFolders();
    @JSBody(params = {}, script = "return HB.fileText();")
    public static native String fileText();
    @JSBody(params = {"name", "info", "text"}, script = "HB.fileSave(name, info, text);")
    public static native void fileSave(String name, String info, String text);
    @JSBody(params = {}, script = "return HB.cloudState();")
    public static native int cloudState();
    @JSBody(params = {}, script = "return HB.cloudList();")
    public static native String cloudList();
    @JSBody(params = {}, script = "HB.cloudRefresh();")
    public static native void cloudRefresh();
    @JSBody(params = {}, script = "HB.cloudSignIn();")
    public static native void cloudSignIn();
    @JSBody(params = {"what", "slot", "info", "text"}, script = "HB.cloudAsk(what, slot, info, text);")
    public static native void cloudAsk(String what, int slot, String info, String text);
    @JSBody(params = {}, script = "return HB.cloudAnswer();")
    public static native String cloudAnswer();
    @JSBody(params = {}, script = "HB.fullscreen();")
    public static native void fullscreen();
    @JSBody(params = {}, script = "return HB.fullscreenMode();")
    public static native int fullscreenMode();
    @JSBody(params = {"side"}, script = "return HB.safeInset(side);")
    public static native float safeInset(int side);
    @JSBody(params = {}, script = "return HB.modNames();")
    public static native String modNames();
    @JSBody(params = {"name", "data"}, script = "HB.modPut(name, data);")
    public static native void modPut(String name, @JSByRef(optional = true) byte[] data);
    @JSBody(params = {"name"}, script = "HB.modDrop(name);")
    public static native void modDrop(String name);
    @JSBody(params = {}, script = "return HB.modsFailed();")
    public static native boolean modsFailed();
    @JSBody(params = {}, script = "return HB.modNext();")
    public static native String modNext();
    @JSBody(params = {"path", "data"}, script = "HB.filePut(path, data);")
    public static native void filePut(String path, @JSByRef(optional = true) byte[] data);
    @JSBody(params = {"path"}, script = "HB.fileDrop(path);")
    public static native void fileDrop(String path);
    @JSBody(params = {"method", "url", "bearer", "json"}, script = "return HB.httpRequest(method, url, bearer, json);")
    public static native int httpRequest(String method, String url, String bearer, String json);
    @JSBody(params = {"id"}, script = "return HB.httpPollStatus(id);")
    public static native int httpPollStatus(int id);
    @JSBody(params = {"id"}, script = "return HB.httpPollBodyLen(id);")
    public static native int httpPollBodyLen(int id);
    @JSBody(params = {"id"}, script = "return HB.httpPollBody(id);")
    public static native String httpPollBody(int id);
    @JSBody(params = {"id"}, script = "HB.httpRelease(id);")
    public static native void httpRelease(int id);
    @JSBody(params = {"host", "port"}, script = "return HB.sockConnect(host, port);")
    public static native int sockConnect(String host, int port);
    @JSBody(params = {"s"}, script = "return HB.sockState(s);")
    public static native int sockState(int s);
    @JSBody(params = {"s"}, script = "return HB.sockError(s);")
    public static native int sockError(int s);
    @JSBody(params = {"s"}, script = "return HB.sockQuietMs(s);")
    public static native int sockQuietMs(int s);
    @JSBody(params = {"s"}, script = "return HB.sockNext(s);")
    public static native int sockNext(int s);
    @JSBody(params = {"s"}, script = "return HB.sockText(s);")
    public static native String sockText(int s);
    @JSBody(params = {"s", "d"}, script = "return HB.sockWrite(s, d);")
    public static native boolean sockWrite(int s, @JSByRef(optional = true) byte[] d);
    @JSBody(params = {"s", "d"}, script = "return HB.sockSend(s, d);")
    public static native boolean sockSend(int s, @JSByRef(optional = true) byte[] d);
    @JSBody(params = {"s", "d", "ms"}, script = "HB.sockIdle(s, d, ms);")
    public static native void sockIdle(int s, @JSByRef(optional = true) byte[] d, int ms);
    @JSBody(params = {"s", "after"}, script = "HB.sockClose(s, after);")
    public static native void sockClose(int s, int after);

    public static long uptimeMs() { return (long) now(); }
    public static String homeDir() { return "/solarsim"; }
    public static String assetDir() { return "/assets"; }
    public static void screenSafeInsets(float[] out) { if (out != null) for (int i = 0; i < 4; i++) out[i] = safeInset(i); }
    public static void inputPointerCursor(float[] out) { out[2] = 0f; }

    @JSBody(params = {"a", "b", "c", "d", "e", "f"}, script = "HB.concat(a, b, c, d, e, f);")
    private static native void concat(float a, float b, float c, float d, float e, float f);
    @JSBody(params = {"a", "b", "c", "d", "e", "f"}, script = "HB.setShaderMatrix(a, b, c, d, e, f);")
    private static native void shaderMatrix(float a, float b, float c, float d, float e, float f);
    @JSBody(params = {"a", "b", "count", "phase"}, script = "HB.setDash(a, b, count, phase);")
    private static native void dash(float a, float b, int count, float phase);
    @JSBody(params = {"text", "x", "y", "size", "argb", "font", "align", "spacing"}, script = "HB.drawText(text, x, y, size, argb, font, align, spacing);")
    private static native void text(String text, float x, float y, float size, int argb, int font, int align, float spacing);
    @JSBody(params = {"text", "size", "font", "spacing"}, script = "return HB.fontMeasure(text, size, font, spacing);")
    private static native float measure(String text, float size, int font, float spacing);
    @JSBody(params = {"path"}, script = "return HB.readAsset(path);")
    private static native Int8Array asset(String path);

    public static void concat(float[] m) { if (m != null) concat(m[0], m[1], m[2], m[3], m[4], m[5]); }
    public static void setShaderMatrix(float[] m) { if (m != null) shaderMatrix(m[0], m[1], m[2], m[3], m[4], m[5]); }
    public static void setDash(float[] d, int count, float phase) { if (d == null || count < 2) dash(0, 0, 0, 0); else dash(d[0], d[1], count, phase); }
    public static void drawText(String t, float x, float y, float size, int argb, int font, int align, float spacing, int bold) {
        if (t != null && !t.isEmpty()) text(t, x, y, size, argb, bold != 0 ? 1 : font, align, spacing);
    }
    public static float fontMeasure(String t, float size, int font, float spacing, int bold) {
        return t == null || t.isEmpty() ? 0f : measure(t, size, bold != 0 ? 1 : font, spacing);
    }
    public static void fontMetrics(float size, int font, int bold, float[] o) { o[0] = -size * 1.05f; o[1] = -size * 0.85f; o[2] = size * 0.25f; o[3] = size * 0.35f; }
    public static int texDecodePng(byte[] p, int len, int[] wh) {
        if (len < 24 || p[1] != 'P' || p[2] != 'N' || p[3] != 'G') return 0;
        wh[0] = (p[18] & 255) << 8 | p[19] & 255;
        wh[1] = (p[22] & 255) << 8 | p[23] & 255;
        return texPng(p, wh[0], wh[1]);
    }
    public static byte[] readAsset(String path) { Int8Array a = asset(path); return a == null ? null : a.copyToJavaArray(); }
    public static String pollIme(int[] state) { state[0] = imeState(); return state[0] == 1 ? imeText() : ""; }

    public static byte[] inflateRaw(byte[] src, int off, int len, int expected) {
        if (src == null || expected < 0) return null;
        byte[] out = new byte[expected];
        try {
            java.util.zip.Inflater in = new java.util.zip.Inflater(true);
            in.setInput(src, off, len);
            int n = 0, got;
            while (n < expected && (got = in.inflate(out, n, expected - n)) > 0) n += got;
            return n == expected ? out : null;
        } catch (Exception e) { return null; }
    }
    public static int crc32(byte[] data) { java.util.zip.CRC32 c = new java.util.zip.CRC32(); if (data != null) c.update(data, 0, data.length); return (int) c.getValue(); }

    // requests and connections go through the gateway beside the page (gateway.mjs)
    public static int httpPostJson(String url, String json) { return httpRequest("POST", url, null, json); }
    public static int httpGet(String url) { return httpRequest("GET", url, null, null); }
    public static byte[] httpPollBytes(int id) { Int8Array a = answer(id); return a == null ? new byte[0] : a.copyToJavaArray(); }
    @JSBody(params = {"id"}, script = "return HB.httpBytes(id);")
    private static native Int8Array answer(int id);
    /** a kept mod; "" for the one modNext() has just named, null when it's too big */
    public static byte[] modBytes(String name) { Int8Array a = mod(name); return a == null ? null : a.copyToJavaArray(); }
    @JSBody(params = {"name"}, script = "return HB.modBytes(name);")
    private static native Int8Array mod(String name);
    static int sockListen(int port) { return -1; } // a page can't be called from outside: relays only
    static int sockUdp(int port) { return -1; }
    static int sockPort(int s) { return 0; }
    static int sockAccept(int s) { return -1; }
    static int sockLine(int s, byte[] out) {
        String l = sockText(s);
        if (l == null) return -1;
        byte[] b = l.getBytes(java.nio.charset.StandardCharsets.UTF_8);
        if (b.length > out.length) return -2;
        System.arraycopy(b, 0, out, 0, b.length);
        return b.length;
    }
    static int sockTake(int s, byte[] out) {
        Int8Array a = sockBytes(s);
        if (a == null) return -1;
        byte[] b = a.copyToJavaArray();
        System.arraycopy(b, 0, out, 0, Math.min(b.length, out.length));
        return b.length;
    }
    static boolean modPow(byte[] out, byte[] base, byte[] exp, byte[] mod) {
        Int8Array a = power(base, exp, mod);
        if (a == null) return false;
        System.arraycopy(a.copyToJavaArray(), 0, out, 0, out.length);
        return true;
    }
    static void sockSendTo(int s, int ip, int port, byte[] d) {}
    static int sockRecvFrom(int s, byte[] out, int[] ipPort) { return -1; }
    @JSBody(params = {"s"}, script = "return HB.sockBytes(s);")
    private static native Int8Array sockBytes(int s);
    @JSBody(params = {"b", "e", "m"}, script = "return HB.modPow(b, e, m);")
    private static native Int8Array power(@JSByRef(optional = true) byte[] b, @JSByRef(optional = true) byte[] e, @JSByRef(optional = true) byte[] m);
    static boolean random(byte[] out) { for (int i = 0; i < out.length; i++) out[i] = (byte) randomInt(); return true; }
}
