package net.notaglitch.SolarSim;

import java.nio.charset.StandardCharsets;
import org.teavm.interop.Address;
import org.teavm.interop.Import;

/**
 * Pure-C ABI bridge via TeaVM @Import using ONLY primitives and org.teavm.interop.Address.
 * Public Java helpers encode Strings/arrays via reusable static buffers so Canvas/Paint/Bitmap
 * stay ergonomic while Wii, PS Vita, and Apple C backends remain 100% pure standard C.
 */
public final class ConsoleNative {
    private ConsoleNative() {}

    public static final int PLAT_WII = 1;
    public static final int PLAT_VITA = 2;
    public static final int PLAT_IOS = 3;
    public static final int PLAT_TVOS = 4;
    public static final int PLAT_XBOX = 5;

    private static byte[] utf8A = new byte[1024];
    private static byte[] utf8B = new byte[512];
    private static byte[] utf8C = new byte[512];
    private static byte[] utf8D = new byte[512];
    private static byte[] utf8E = new byte[512];
    private static byte[] outBuf = new byte[65536];

    /** The address is only good until something is allocated: for several strings, encode() them all and then ask at() */
    private static Address cstr(String s, int slot) {
        encode(s, slot);
        return at(s, slot);
    }

    private static Address at(String s, int slot) {
        if (s == null) return Address.fromInt(0);
        return Address.ofData(slot == 0 ? utf8A : slot == 1 ? utf8B : slot == 2 ? utf8C : slot == 3 ? utf8D : utf8E);
    }

    private static void encode(String s, int slot) {
        if (s == null) return;
        byte[] raw = s.getBytes(StandardCharsets.UTF_8);
        byte[] dst;
        switch (slot) {
            case 0: dst = utf8A; break;
            case 1: dst = utf8B; break;
            case 2: dst = utf8C; break;
            case 3: dst = utf8D; break;
            default: dst = utf8E; break;
        }
        if (raw.length + 1 > dst.length) {
            dst = new byte[raw.length + 1];
            switch (slot) {
                case 0: utf8A = dst; break;
                case 1: utf8B = dst; break;
                case 2: utf8C = dst; break;
                case 3: utf8D = dst; break;
                default: utf8E = dst; break;
            }
        }
        System.arraycopy(raw, 0, dst, 0, raw.length);
        dst[raw.length] = 0;
    }

    private static Address ptr(byte[] a) { return a == null ? Address.fromInt(0) : Address.ofData(a); }
    private static Address ptr(int[] a) { return a == null ? Address.fromInt(0) : Address.ofData(a); }
    private static Address ptr(float[] a) { return a == null ? Address.fromInt(0) : Address.ofData(a); }

    private static String decodeOut(int n) {
        if (n <= 0) return "";
        if (n > outBuf.length) n = outBuf.length;
        return new String(outBuf, 0, n, StandardCharsets.UTF_8);
    }

    // ---- Native @Import declarations (primitives + Address only!) ----
    @Import(name = "hb_platform_init") public static native void platformInit();
    @Import(name = "hb_platform_poll_frame") public static native int platformPollFrame();
    @Import(name = "hb_platform_shutdown") public static native void platformShutdown();
    @Import(name = "hb_platform_id") public static native int platformId();
    @Import(name = "hb_screen_width") public static native int screenWidth();
    @Import(name = "hb_screen_height") public static native int screenHeight();
    @Import(name = "hb_screen_density") public static native float screenDensity();
    @Import(name = "hb_screen_refresh_hz") public static native int screenRefreshHz();
    @Import(name = "hb_screen_safe_insets") private static native void hbScreenSafeInsets(Address out4);
    @Import(name = "hb_platform_consume_pause_request") public static native int consumePauseRequest();
    @Import(name = "hb_has_browser") public static native int hasBrowser();
    @Import(name = "hb_has_native_ime") public static native int hasNativeIme();
    @Import(name = "hb_time_uptime_ms") public static native long uptimeMs();
    @Import(name = "hb_exit_requested") public static native int exitRequested();
    @Import(name = "hb_request_exit") public static native void requestExit();
    @Import(name = "hb_open_url") private static native int hbOpenUrl(Address url);
    @Import(name = "hb_device_info") private static native int hbDeviceInfo(Address out, int cap);
    @Import(name = "hb_fs_home_dir_into") private static native int hbHomeDirInto(Address out, int cap);
    @Import(name = "hb_fs_asset_dir_into") private static native int hbAssetDirInto(Address out, int cap);
    @Import(name = "hb_log_line") private static native void hbLogLine(Address msg);

    @Import(name = "hb_gfx_begin_frame") public static native void beginFrame();
    @Import(name = "hb_gfx_end_frame") public static native void endFrame();
    @Import(name = "hb_gfx_save") public static native int save();
    @Import(name = "hb_gfx_restore") public static native void restore();
    @Import(name = "hb_gfx_save_layer_alpha") public static native int saveLayerAlpha(int alpha);
    @Import(name = "hb_gfx_translate") public static native void translate(float dx, float dy);
    @Import(name = "hb_gfx_rotate") public static native void rotate(float deg);
    @Import(name = "hb_gfx_scale") public static native void scale(float sx, float sy);
    @Import(name = "hb_gfx_concat") private static native void hbConcat(Address m9);
    @Import(name = "hb_gfx_clip_rect") public static native int clipRect(float l, float t, float r, float b);
    @Import(name = "hb_gfx_clip_path") private static native int hbClipPath(Address ops, int opCount, Address coords, int fillType);
    @Import(name = "hb_gfx_bind_target") public static native int bindTarget(int texHandle, int w, int h);

    @Import(name = "hb_gfx_clear_shader") public static native void clearShader();
    @Import(name = "hb_gfx_set_linear_grad") private static native void hbSetLinearGrad(
            float x0, float y0, float x1, float y1, Address colors, Address pos, int count, int tileMode);
    @Import(name = "hb_gfx_set_radial_grad") private static native void hbSetRadialGrad(
            float cx, float cy, float r, Address colors, Address pos, int count, int tileMode);
    @Import(name = "hb_gfx_set_sweep_grad") private static native void hbSetSweepGrad(
            float cx, float cy, Address colors, Address pos, int count);
    @Import(name = "hb_gfx_set_bitmap_shader") public static native void setBitmapShader(int texHandle, int tileX, int tileY);
    @Import(name = "hb_gfx_set_shader_matrix") private static native void hbSetShaderMatrix(Address m9);
    @Import(name = "hb_gfx_set_compose_alpha") public static native void setComposeAlpha(float alpha);
    @Import(name = "hb_gfx_set_dash") private static native void hbSetDash(Address intervals, int count, float phase);

    @Import(name = "hb_gfx_draw_color") public static native void drawColor(int argb);
    @Import(name = "hb_gfx_draw_point") public static native void drawPoint(float x, float y, float size, int argb, int cap);
    @Import(name = "hb_gfx_draw_line") public static native void drawLine(float x0, float y0, float x1, float y1, float w, int argb, int cap);
    @Import(name = "hb_gfx_draw_lines") private static native void hbDrawLines(Address pts, int offset, int count, float w, int argb, int cap);
    @Import(name = "hb_gfx_draw_rect") public static native void drawRect(float l, float t, float r, float b, int style, float strokeW, int argb, int aa);
    @Import(name = "hb_gfx_draw_round_rect") public static native void drawRoundRect(float l, float t, float r, float b, float rx, float ry, int style, float strokeW, int argb, int aa);
    @Import(name = "hb_gfx_draw_circle") public static native void drawCircle(float cx, float cy, float rad, int style, float strokeW, int argb, int aa);
    @Import(name = "hb_gfx_draw_oval") public static native void drawOval(float l, float t, float r, float b, int style, float strokeW, int argb, int aa);
    @Import(name = "hb_gfx_draw_arc") public static native void drawArc(float l, float t, float r, float b, float startDeg, float sweepDeg, int useCenter, int style, float strokeW, int argb, int cap);
    @Import(name = "hb_gfx_draw_path") private static native void hbDrawPath(
            Address ops, int opCount, Address coords, int fillType, int style, float strokeW, int argb, int cap, int join, int aa);
    @Import(name = "hb_gfx_draw_bitmap") public static native void drawBitmap(
            int texHandle, float sl, float st, float sr, float sb, float dl, float dt, float dr, float db, int alpha, int filter);
    @Import(name = "hb_gfx_draw_text") private static native void hbDrawText(
            Address text, float x, float y, float size, int argb, int fontId, int align, float letterSpacing, int bold);

    @Import(name = "hb_tex_create") public static native int texCreate(int w, int h, int isRenderTarget);
    @Import(name = "hb_tex_create_rgba") private static native int hbTexCreateRgba(int w, int h, Address rgba);
    @Import(name = "hb_tex_decode_png") private static native int hbTexDecodePng(Address png, int len, Address outWH);
    @Import(name = "hb_tex_erase") public static native void texErase(int handle, int argb);
    @Import(name = "hb_tex_destroy") public static native void texDestroy(int handle);

    @Import(name = "hb_font_measure") private static native float hbFontMeasure(Address text, float size, int fontId, float letterSpacing, int bold);
    @Import(name = "hb_font_metrics") private static native void hbFontMetrics(float size, int fontId, int bold, Address out4);

    @Import(name = "hb_fs_asset_exists") private static native int hbAssetExists(Address path);
    @Import(name = "hb_fs_asset_size") private static native int hbAssetSize(Address path);
    @Import(name = "hb_fs_read_asset_into") private static native int hbReadAssetInto(Address path, Address out, int cap);

    @Import(name = "hb_input_poll") public static native void inputPoll();
    @Import(name = "hb_input_event_count") public static native int inputEventCount();
    @Import(name = "hb_input_event_type") public static native int inputEventType(int idx);
    @Import(name = "hb_input_event_id") public static native int inputEventId(int idx);
    @Import(name = "hb_input_event_a") public static native int inputEventA(int idx);
    @Import(name = "hb_input_event_b") public static native float inputEventB(int idx);
    @Import(name = "hb_input_event_c") public static native float inputEventC(int idx);
    @Import(name = "hb_input_pointer_cursor") private static native void hbInputPointerCursor(Address out3);
    @Import(name = "hb_input_open_ime") private static native int hbOpenIme(Address title, Address initial, int kind);
    @Import(name = "hb_input_poll_ime") private static native int hbPollIme(Address outState, Address outText, int cap);
    @Import(name = "hb_input_set_rear_zoom") public static native void setRearZoom(int enabled);

    @Import(name = "hb_audio_init") public static native void audioInit();
    @Import(name = "hb_audio_sfx_load") private static native int hbSfxLoad(Address assetName);
    @Import(name = "hb_audio_sfx_unload") public static native void sfxUnload(int sfxId);
    @Import(name = "hb_audio_sfx_play") public static native void sfxPlay(int sfxId, float leftVol, float rightVol);
    @Import(name = "hb_audio_music_play") private static native void hbMusicPlay(Address assetName, float vol, int loop);
    @Import(name = "hb_audio_music_volume") public static native void musicVolume(float vol);
    @Import(name = "hb_audio_music_stop") public static native void musicStop();
    @Import(name = "hb_audio_music_pause") public static native void musicPause(int paused);
    @Import(name = "hb_audio_music_ended") public static native int musicEnded();
    @Import(name = "hb_audio_music_pos_ms") public static native int musicPosMs();
    @Import(name = "hb_audio_music_dur_ms") public static native int musicDurMs();

    @Import(name = "hb_http_request") private static native int hbHttpRequest(Address method, Address url, Address bearer, Address json);
    @Import(name = "hb_http_post_json") private static native int hbHttpPostJson(Address url, Address json);
    @Import(name = "hb_http_get") private static native int hbHttpGet(Address url);
    @Import(name = "hb_http_poll_status") public static native int httpPollStatus(int reqId);
    @Import(name = "hb_http_poll_body_len") public static native int httpPollBodyLen(int reqId);
    @Import(name = "hb_http_poll_body_into") private static native int hbHttpPollBodyInto(int reqId, Address out, int cap);
    @Import(name = "hb_http_release") public static native void httpRelease(int reqId);
    @Import(name = "hb_inflate_raw") private static native int hbInflateRaw(Address src, int srcLen, Address dst, int dstLen);
    @Import(name = "hb_crc32") private static native int hbCrc32(Address data, int len);

    // Sockets (hal/src/hb_sock.c): none of these wait for the network
    @Import(name = "hb_sock_connect") private static native int hbSockConnect(Address host, int port);
    @Import(name = "hb_sock_listen") static native int sockListen(int port);
    @Import(name = "hb_sock_udp") static native int sockUdp(int port);
    @Import(name = "hb_sock_state") static native int sockState(int sock);
    @Import(name = "hb_sock_error") static native int sockError(int sock);
    @Import(name = "hb_sock_port") static native int sockPort(int sock);
    @Import(name = "hb_sock_quiet_ms") static native int sockQuietMs(int sock);
    @Import(name = "hb_sock_accept") static native int sockAccept(int sock);
    @Import(name = "hb_sock_write") private static native int hbSockWrite(int sock, Address data, int len);
    @Import(name = "hb_sock_line") private static native int hbSockLine(int sock, Address out, int cap);
    @Import(name = "hb_sock_send") private static native int hbSockSend(int sock, Address data, int len);
    @Import(name = "hb_sock_next") static native int sockNext(int sock);
    @Import(name = "hb_sock_take") private static native int hbSockTake(int sock, Address out, int cap);
    @Import(name = "hb_sock_idle") private static native void hbSockIdle(int sock, Address data, int len, int ms);
    @Import(name = "hb_sock_close") static native void sockClose(int sock, int afterSending);
    @Import(name = "hb_sock_send_to") private static native void hbSockSendTo(int sock, int ip, int port, Address data, int len);
    @Import(name = "hb_sock_recv_from") private static native int hbSockRecvFrom(int sock, Address out, int cap, Address outIpPort);
    @Import(name = "hb_random") private static native int hbRandom(Address out, int len);
    @Import(name = "hb_modpow") private static native int hbModPow(Address out, Address base, Address exp, int expLen, Address mod, int len);

    // ---- Ergonomic Java wrappers ----
    public static int openUrl(String url) { return hbOpenUrl(cstr(url, 0)); }
    public static String deviceInfo() { return decodeOut(hbDeviceInfo(Address.ofData(outBuf), outBuf.length)); }
    public static String homeDir() { return decodeOut(hbHomeDirInto(Address.ofData(outBuf), outBuf.length)); }
    public static String assetDir() { return decodeOut(hbAssetDirInto(Address.ofData(outBuf), outBuf.length)); }
    public static void logLine(String msg) { hbLogLine(cstr(msg, 0)); }

    public static void concat(float[] m9) { if (m9 != null) hbConcat(Address.ofData(m9)); }
    public static int clipPath(byte[] ops, int opCount, float[] coords, int fillType) {
        return hbClipPath(ptr(ops), opCount, ptr(coords), fillType);
    }
    public static void setLinearGradient(float x0, float y0, float x1, float y1, int[] colors, float[] pos, int count, int tileMode) {
        hbSetLinearGrad(x0, y0, x1, y1, ptr(colors), ptr(pos), count, tileMode);
    }
    public static void setRadialGradient(float cx, float cy, float r, int[] colors, float[] pos, int count, int tileMode) {
        hbSetRadialGrad(cx, cy, r, ptr(colors), ptr(pos), count, tileMode);
    }
    public static void setSweepGradient(float cx, float cy, int[] colors, float[] pos, int count) {
        hbSetSweepGrad(cx, cy, ptr(colors), ptr(pos), count);
    }
    public static void setShaderMatrix(float[] m9) { if (m9 != null) hbSetShaderMatrix(Address.ofData(m9)); }
    public static void setDash(float[] intervals, int count, float phase) { hbSetDash(ptr(intervals), count, phase); }
    public static void drawLines(float[] pts, int offset, int count, float w, int argb, int cap) {
        if (pts != null) hbDrawLines(Address.ofData(pts), offset, count, w, argb, cap);
    }
    public static void drawPath(byte[] ops, int opCount, float[] coords, int fillType, int style, float strokeW, int argb, int cap, int join, int aa) {
        hbDrawPath(ptr(ops), opCount, ptr(coords), fillType, style, strokeW, argb, cap, join, aa);
    }
    public static void drawText(String text, float x, float y, float size, int argb, int fontId, int align, float letterSpacing, int bold) {
        if (text != null && !text.isEmpty()) hbDrawText(cstr(text, 0), x, y, size, argb, fontId, align, letterSpacing, bold);
    }

    public static int texCreateRgba(int w, int h, byte[] rgba) { return hbTexCreateRgba(w, h, ptr(rgba)); }
    public static int texDecodePng(byte[] png, int len, int[] outWH) { return hbTexDecodePng(ptr(png), len, ptr(outWH)); }
    public static float fontMeasure(String text, float size, int fontId, float letterSpacing, int bold) {
        return text == null || text.isEmpty() ? 0f : hbFontMeasure(cstr(text, 0), size, fontId, letterSpacing, bold);
    }
    public static void fontMetrics(float size, int fontId, int bold, float[] out4) { hbFontMetrics(size, fontId, bold, ptr(out4)); }

    public static int assetExists(String path) { return hbAssetExists(cstr(path, 0)); }
    public static byte[] readAsset(String path) {
        Address p = cstr(path, 0);
        int size = hbAssetSize(p);
        if (size < 0) return null;
        if (size == 0) return new byte[0];
        byte[] buf = new byte[size];
        int got = hbReadAssetInto(at(path, 0), Address.ofData(buf), size);
        if (got < 0) return null;
        if (got == size) return buf;
        byte[] exact = new byte[got];
        System.arraycopy(buf, 0, exact, 0, got);
        return exact;
    }

    public static void inputPointerCursor(float[] out3) { hbInputPointerCursor(ptr(out3)); }
    public static int openIme(String title, String initial, int kind) {
        encode(title, 0);
        encode(initial, 1);
        return hbOpenIme(at(title, 0), at(initial, 1), kind);
    }
    public static String pollIme(int[] outState) { return decodeOut(hbPollIme(ptr(outState), Address.ofData(outBuf), outBuf.length)); }

    public static int sfxLoad(String assetName) { return hbSfxLoad(cstr(assetName, 0)); }
    public static void musicPlay(String assetName, float vol, int loop) { hbMusicPlay(cstr(assetName, 0), vol, loop); }

    public static int httpRequest(String method, String url, String bearer, String json) {
        if (method == null) method = "GET";
        if (bearer != null && bearer.isEmpty()) bearer = null;
        encode(method, 0);
        encode(url, 1);
        encode(bearer, 2);
        encode(json, 3);
        return hbHttpRequest(at(method, 0), at(url, 1), at(bearer, 2), at(json, 3));
    }
    public static int httpPostJson(String url, String json) {
        encode(url, 0);
        encode(json, 1);
        return hbHttpPostJson(at(url, 0), at(json, 1));
    }
    public static int httpGet(String url) { return hbHttpGet(cstr(url, 0)); }
    public static String httpPollBody(int reqId) { return decodeOut(hbHttpPollBodyInto(reqId, Address.ofData(outBuf), outBuf.length)); }
    public static byte[] httpPollBytes(int reqId) {
        int len = httpPollBodyLen(reqId);
        if (len <= 0) return new byte[0];
        byte[] buf = new byte[len];
        int got = hbHttpPollBodyInto(reqId, Address.ofData(buf), len);
        if (got <= 0) return new byte[0];
        if (got == len) return buf;
        byte[] exact = new byte[got];
        System.arraycopy(buf, 0, exact, 0, got);
        return exact;
    }
    public static void screenSafeInsets(float[] out4) { if (out4 != null && out4.length >= 4) hbScreenSafeInsets(Address.ofData(out4)); }
    public static byte[] inflateRaw(byte[] src, int off, int len, int expectedLen) {
        if (src == null || expectedLen < 0) return null;
        if (expectedLen == 0) return new byte[0];
        byte[] in = (off == 0 && len == src.length) ? src : new byte[len];
        if (in != src) System.arraycopy(src, off, in, 0, len);
        byte[] dst = new byte[expectedLen];
        return hbInflateRaw(Address.ofData(in), len, Address.ofData(dst), expectedLen) != 0 ? dst : null;
    }
    public static int crc32(byte[] data) {
        return data == null || data.length == 0 ? 0 : hbCrc32(Address.ofData(data), data.length);
    }

    static int sockConnect(String host, int port) {
        byte[] h = (host + "\0").getBytes(StandardCharsets.UTF_8);
        return hbSockConnect(Address.ofData(h), port);
    }
    static boolean sockWrite(int sock, byte[] data) { return hbSockWrite(sock, Address.ofData(data), data.length) != 0; }
    static boolean sockSend(int sock, byte[] data) { return hbSockSend(sock, Address.ofData(data), data.length) != 0; }
    /** reads a line without its end: its length, -1 = not here yet, -2 = too long for out */
    static int sockLine(int sock, byte[] out) { return hbSockLine(sock, Address.ofData(out), out.length); }
    static int sockTake(int sock, byte[] out) { return hbSockTake(sock, Address.ofData(out), out.length); }
    static void sockIdle(int sock, byte[] data, int ms) { hbSockIdle(sock, Address.ofData(data), data.length, ms); }
    static void sockSendTo(int sock, int ip, int port, byte[] data) { hbSockSendTo(sock, ip, port, Address.ofData(data), data.length); }
    static int sockRecvFrom(int sock, byte[] out, int[] ipPort) {
        return hbSockRecvFrom(sock, Address.ofData(out), out.length, Address.ofData(ipPort));
    }
    /** out = base^exp mod "mod"; out, base and mod are equally long */
    static boolean modPow(byte[] out, byte[] base, byte[] exp, byte[] mod) {
        return hbModPow(Address.ofData(out), Address.ofData(base), Address.ofData(exp), exp.length, Address.ofData(mod), mod.length) != 0;
    }
    static boolean random(byte[] out) { return hbRandom(Address.ofData(out), out.length) != 0; }
}
