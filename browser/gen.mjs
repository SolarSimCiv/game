// writes src/.../ConsoleNative.java: every call of the console layer, handed to web/hal.js
import fs from 'node:fs';
const d = `
void platformInit()|int platformId()=6|int screenWidth()|int screenHeight()|float screenDensity()|int screenRefreshHz()=60|int consumePauseRequest()|int hasBrowser()=1|int hasNativeIme()=1
int exitRequested()=0|void requestExit()|void platformShutdown()|int openUrl(String url)|String deviceInfo()|void logLine(String msg)
void beginFrame()|void endFrame()|int save()|void restore()|int saveLayerAlpha(int alpha)|void translate(float dx, float dy)|void rotate(float deg)|void scale(float sx, float sy)
int clipRect(float l, float t, float r, float b)|int clipPath(byte[] ops, int opCount, float[] coords, int fillType)|int bindTarget(int tex, int w, int h)|void texFresh(int tex)
void clearShader()|void setLinearGradient(float x0, float y0, float x1, float y1, int[] colors, float[] pos, int count, int tileMode)
void setRadialGradient(float cx, float cy, float r, int[] colors, float[] pos, int count, int tileMode)|void setSweepGradient(float cx, float cy, int[] colors, float[] pos, int count)
void setBitmapShader(int tex, int tileX, int tileY)|void setComposeAlpha(float alpha)|void drawColor(int argb)|void drawPoint(float x, float y, float size, int argb, int cap)
void drawLine(float x0, float y0, float x1, float y1, float w, int argb, int cap)|void drawLines(float[] pts, int offset, int count, float w, int argb, int cap)
void drawRect(float l, float t, float r, float b, int style, float strokeW, int argb, int aa)|void drawRoundRect(float l, float t, float r, float b, float rx, float ry, int style, float strokeW, int argb, int aa)
void drawCircle(float cx, float cy, float rad, int style, float strokeW, int argb, int aa)|void drawOval(float l, float t, float r, float b, int style, float strokeW, int argb, int aa)
void drawArc(float l, float t, float r, float b, float startDeg, float sweepDeg, int useCenter, int style, float strokeW, int argb, int cap)
void drawPath(byte[] ops, int opCount, float[] coords, int fillType, int style, float strokeW, int argb, int cap, int join, int aa)
void drawBitmap(int tex, float sl, float st, float sr, float sb, float dl, float dt, float dr, float db, int alpha, int filter)
int texCreate(int w, int h, int isRenderTarget)|int texCreateArgb(int w, int h, int[] argb)|int texPng(byte[] png, int w, int h)|void texErase(int tex, int argb)|void texDestroy(int tex)
int assetExists(String path)|void inputPoll()|int inputEventCount()|int inputEventType(int i)|int inputEventId(int i)|int inputEventA(int i)|float inputEventB(int i)|float inputEventC(int i)
int openIme(String title, String initial, int kind)|int imeState()|String imeText()|void setRearZoom(int on)|void audioInit()|int sfxLoad(String name)|void sfxUnload(int id)|void sfxPlay(int id, float l, float r)
void musicPlay(String name, float vol, int loop)|void musicVolume(float vol)|void musicStop()|void musicPause(int paused)|int musicEnded()|int musicPosMs()|int musicDurMs()
boolean touchDevice()|String storeGet(String name)|void storePut(String name, String text)|double now()|int randomInt()|int startSeed()
boolean storeFailed()|void keep()|void fileOpen(boolean folder)|boolean hasFolders()|String fileText()|void fileSave(String name, String info, String text)
int cloudState()|String cloudList()|void cloudRefresh()|void cloudSignIn()|void cloudAsk(String what, int slot, String info, String text)|String cloudAnswer()
void fullscreen()|int fullscreenMode()|float safeInset(int side)
String modNames()|void modPut(String name, byte[] data)|void modDrop(String name)|boolean modsFailed()|String modNext()|void filePut(String path, byte[] data)|void fileDrop(String path)
int httpRequest(String method, String url, String bearer, String json)|int httpPollStatus(int id)|int httpPollBodyLen(int id)|String httpPollBody(int id)|void httpRelease(int id)
int sockConnect(String host, int port)|int sockState(int s)|int sockError(int s)|int sockQuietMs(int s)|int sockNext(int s)|String sockText(int s)|boolean sockWrite(int s, byte[] d)|boolean sockSend(int s, byte[] d)|void sockIdle(int s, byte[] d, int ms)|void sockClose(int s, int after)`.trim().split(/\n|\|/);
let j = '';
for (const s of d) {
  const [, ret, name, ps, val] = s.match(/^(\w+) (\w+)\((.*?)\)(?:=(.*))?$/);
  if (val) { j += `    public static ${ret} ${name}(${ps}) { return ${val}; }\n`; continue; }
  const names = ps ? ps.split(', ').map(p => p.split(' ')[1]) : [];
  const q = names.map(n => `"${n}"`).join(', ');
  j += `    @JSBody(params = {${q}}, script = "${ret === 'void' ? '' : 'return '}HB.${name}(${names.join(', ')});")\n    public static native ${ret} ${name}(${ps.replace(/(\w+\[\])/g, '@JSByRef(optional = true) $1')});\n`;
}
fs.writeFileSync('src/net/notaglitch/SolarSim/ConsoleNative.java', `package net.notaglitch.SolarSim;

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

${j}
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
`);
