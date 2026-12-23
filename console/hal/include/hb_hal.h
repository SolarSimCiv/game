#pragma once
#include <stdint.h>

#ifdef __cplusplus
extern "C" {
#endif

/* Platform IDs */
#define HB_PLAT_WII  1
#define HB_PLAT_VITA 2
#define HB_PLAT_IOS  3
#define HB_PLAT_TVOS 4
#define HB_PLAT_XBOX 5

/* Path command opcodes (matched in android.graphics.Path) */
#define HB_PATH_MOVE  1
#define HB_PATH_LINE  2
#define HB_PATH_QUAD  3
#define HB_PATH_CUBIC 4
#define HB_PATH_CLOSE 5

/* Input event types (matched in ConsolePads.java) */
#define HB_EV_PAD_CONNECT    1
#define HB_EV_PAD_DISCONNECT 2
#define HB_EV_PAD_BUTTON     3
#define HB_EV_PAD_AXIS       4
#define HB_EV_TOUCH          5
#define HB_EV_TOUCH_MULTI    6
#define HB_EV_SCROLL         7
#define HB_EV_KEY            8
#define HB_EV_HOME_EXIT      9

/* Controls.java button IDs */
#define HB_BTN_A     1
#define HB_BTN_B     2
#define HB_BTN_X     3
#define HB_BTN_Y     4
#define HB_BTN_LB    5
#define HB_BTN_RB    6
#define HB_BTN_LT    7
#define HB_BTN_RT    8
#define HB_BTN_LS    9
#define HB_BTN_RS    10
#define HB_BTN_UP    11
#define HB_BTN_DOWN  12
#define HB_BTN_LEFT  13
#define HB_BTN_RIGHT 14
#define HB_BTN_VIEW  15
#define HB_BTN_MENU  16

/* Controls.java axis IDs */
#define HB_AXIS_LX 0
#define HB_AXIS_LY 1
#define HB_AXIS_RX 2
#define HB_AXIS_RY 3
#define HB_AXIS_LT 4
#define HB_AXIS_RT 5

/* Android MotionEvent actions */
#define HB_MOTION_DOWN         0
#define HB_MOTION_UP           1
#define HB_MOTION_MOVE         2
#define HB_MOTION_CANCEL       3
#define HB_MOTION_POINTER_DOWN 5
#define HB_MOTION_POINTER_UP   6

/* Paint style / cap / join / align */
#define HB_STYLE_FILL        0
#define HB_STYLE_STROKE      1
#define HB_STYLE_FILL_STROKE 2
#define HB_CAP_BUTT          0
#define HB_CAP_ROUND         1
#define HB_CAP_SQUARE        2
#define HB_ALIGN_LEFT        0
#define HB_ALIGN_CENTER      1
#define HB_ALIGN_RIGHT       2

/* Platform lifecycle & info */
void hb_platform_init(void);
int32_t hb_platform_poll_frame(void);
void hb_platform_shutdown(void);
int32_t hb_platform_id(void);
int32_t hb_screen_width(void);
int32_t hb_screen_height(void);
float hb_screen_density(void);
int32_t hb_screen_refresh_hz(void);
void hb_screen_safe_insets(void* out4); /* float[4]: left, top, right, bottom in pixels */
int32_t hb_platform_consume_pause_request(void); /* returns 1 once when app backgrounds/suspends */
int32_t hb_has_browser(void);
int32_t hb_has_native_ime(void);
int64_t hb_time_uptime_ms(void);
int32_t hb_exit_requested(void);
void hb_request_exit(void);
int32_t hb_device_info(void* out, int32_t cap);
const char* hb_fs_home_dir(void);
int32_t hb_fs_home_dir_into(void* out, int32_t cap);
int32_t hb_fs_asset_dir_into(void* out, int32_t cap);
void hb_log_write(const char* utf8, int len);
void hb_log_line(const void* msg);
int32_t hb_open_url(const void* url);

/* Graphics state */
void hb_gfx_begin_frame(void);
void hb_gfx_end_frame(void);
int32_t hb_gfx_save(void);
void hb_gfx_restore(void);
int32_t hb_gfx_save_layer_alpha(int32_t alpha);
void hb_gfx_translate(float dx, float dy);
void hb_gfx_rotate(float deg);
void hb_gfx_scale(float sx, float sy);
void hb_gfx_concat(const void* m9);
int32_t hb_gfx_clip_rect(float l, float t, float r, float b);
int32_t hb_gfx_clip_path(const void* ops, int32_t opCount, const void* coords, int32_t fillType);
int32_t hb_gfx_bind_target(int32_t texHandle, int32_t w, int32_t h);

/* Shaders & dash */
void hb_gfx_clear_shader(void);
void hb_gfx_set_linear_grad(float x0, float y0, float x1, float y1, const void* colors, const void* pos, int32_t count, int32_t tileMode);
void hb_gfx_set_radial_grad(float cx, float cy, float r, const void* colors, const void* pos, int32_t count, int32_t tileMode);
void hb_gfx_set_sweep_grad(float cx, float cy, const void* colors, const void* pos, int32_t count);
void hb_gfx_set_bitmap_shader(int32_t texHandle, int32_t tileX, int32_t tileY);
void hb_gfx_set_shader_matrix(const void* m9);
void hb_gfx_set_compose_alpha(float alpha);
void hb_gfx_set_dash(const void* intervals, int32_t count, float phase);

/* Drawing */
void hb_gfx_draw_color(int32_t argb);
void hb_gfx_draw_point(float x, float y, float size, int32_t argb, int32_t cap);
void hb_gfx_draw_line(float x0, float y0, float x1, float y1, float w, int32_t argb, int32_t cap);
void hb_gfx_draw_lines(const void* pts, int32_t offset, int32_t count, float w, int32_t argb, int32_t cap);
void hb_gfx_draw_rect(float l, float t, float r, float b, int32_t style, float strokeW, int32_t argb, int32_t aa);
void hb_gfx_draw_round_rect(float l, float t, float r, float b, float rx, float ry, int32_t style, float strokeW, int32_t argb, int32_t aa);
void hb_gfx_draw_circle(float cx, float cy, float rad, int32_t style, float strokeW, int32_t argb, int32_t aa);
void hb_gfx_draw_oval(float l, float t, float r, float b, int32_t style, float strokeW, int32_t argb, int32_t aa);
void hb_gfx_draw_arc(float l, float t, float r, float b, float startDeg, float sweepDeg, int32_t useCenter, int32_t style, float strokeW, int32_t argb, int32_t cap);
void hb_gfx_draw_path(const void* ops, int32_t opCount, const void* coords, int32_t fillType, int32_t style, float strokeW, int32_t argb, int32_t cap, int32_t join, int32_t aa);
void hb_gfx_draw_bitmap(int32_t texHandle, float sl, float st, float sr, float sb, float dl, float dt, float dr, float db, int32_t alpha, int32_t filter);
void hb_gfx_draw_text(const void* text, float x, float y, float size, int32_t argb, int32_t fontId, int32_t align, float letterSpacing, int32_t bold);

/* Textures */
int32_t hb_tex_create(int32_t w, int32_t h, int32_t isRenderTarget);
int32_t hb_tex_create_rgba(int32_t w, int32_t h, const void* rgba);
int32_t hb_tex_decode_png(const void* png, int32_t len, void* outWH);
void hb_tex_erase(int32_t handle, int32_t argb);
void hb_tex_destroy(int32_t handle);

/* Fonts */
float hb_font_measure(const void* text, float size, int32_t fontId, float letterSpacing, int32_t bold);
void hb_font_metrics(float size, int32_t fontId, int32_t bold, void* out4);

/* Assets */
int32_t hb_fs_asset_exists(const void* path);
int32_t hb_fs_asset_size(const void* path);
int32_t hb_fs_read_asset_into(const void* path, void* out, int32_t cap);

/* Input */
void hb_input_poll(void);
int32_t hb_input_event_count(void);
int32_t hb_input_event_type(int32_t idx);
int32_t hb_input_event_id(int32_t idx);
int32_t hb_input_event_a(int32_t idx);
float hb_input_event_b(int32_t idx);
float hb_input_event_c(int32_t idx);
void hb_input_pointer_cursor(void* out3);
int32_t hb_input_open_ime(const void* title, const void* initial, int32_t kind);
int32_t hb_input_poll_ime(void* outState, void* outText, int32_t cap);
void hb_input_set_rear_zoom(int32_t enabled);

/* Audio */
void hb_audio_init(void);
/* an asset's name, or "file:" and the whole path of a file; so for music */
int32_t hb_audio_sfx_load(const void* assetName);
/* its number may be given to another sound afterwards */
void hb_audio_sfx_unload(int32_t sfxId);
void hb_audio_sfx_play(int32_t sfxId, float leftVol, float rightVol);
void hb_audio_music_play(const void* assetName, float vol, int32_t loop);
void hb_audio_music_volume(float vol);
void hb_audio_music_stop(void);
void hb_audio_music_pause(int32_t paused);
int32_t hb_audio_music_ended(void);
int32_t hb_audio_music_pos_ms(void);
int32_t hb_audio_music_dur_ms(void);

/* Async HTTP(S) */
int32_t hb_http_request(const void* method, const void* url, const void* bearerToken, const void* jsonBody);
int32_t hb_http_post_json(const void* url, const void* json);
int32_t hb_http_get(const void* url);
int32_t hb_http_poll_status(int32_t reqId);
int32_t hb_http_poll_body_len(int32_t reqId);
int32_t hb_http_poll_body_into(int32_t reqId, void* out, int32_t cap);
void hb_http_release(int32_t reqId);

/* Raw RFC 1951 DEFLATE & CRC-32 helpers for pure-Java .ssmod ZIP loading (hb_gzip.c) */
int32_t hb_inflate_raw(const void* src, int32_t srcLen, void* dst, int32_t dstLen);
int32_t hb_crc32(const void* data, int32_t len);

/* Sockets (hal/src/hb_sock.c): nothing here waits for the network. What is said over them is in Net.java */
int32_t hb_sock_connect(const void* host, int32_t port);
int32_t hb_sock_listen(int32_t port);
int32_t hb_sock_udp(int32_t port);
int32_t hb_sock_state(int32_t sock); /* 0 = connecting, 1 = open, 2 = the other end is gone, 3 = failed */
int32_t hb_sock_error(int32_t sock); /* why it failed: 1 = no network, 2 = unknown name, 3 = no answer */
int32_t hb_sock_port(int32_t sock);
int32_t hb_sock_quiet_ms(int32_t sock);
int32_t hb_sock_accept(int32_t sock);
int32_t hb_sock_write(int32_t sock, const void* data, int32_t len);
int32_t hb_sock_line(int32_t sock, void* out, int32_t cap);
int32_t hb_sock_send(int32_t sock, const void* data, int32_t len);
int32_t hb_sock_next(int32_t sock);
int32_t hb_sock_take(int32_t sock, void* out, int32_t cap);
void hb_sock_idle(int32_t sock, const void* data, int32_t len, int32_t ms);
void hb_sock_close(int32_t sock, int32_t afterSending);
void hb_sock_send_to(int32_t sock, int32_t ip, int32_t port, const void* data, int32_t len);
int32_t hb_sock_recv_from(int32_t sock, void* out, int32_t cap, void* outIpPort);
int32_t hb_random(void* out, int32_t len);
int32_t hb_modpow(void* out, const void* base, const void* exp, int32_t expLen, const void* mod, int32_t len);
void hb_net_close(void);

/* Shared helpers implemented in console/hal/src/ */
typedef struct HbVec2 { float x, y; } HbVec2;
typedef struct HbVert { float x, y; uint32_t argb; } HbVert;
typedef struct HbTexVert { float x, y, u, v; uint32_t argb; } HbTexVert;

/* Backend PNG / Gradient texture upload hook */
int32_t hb_backend_create_rgba_tex(int32_t w, int32_t h, const uint8_t* rgba);
uint8_t* hb_png_decode_rgba(const uint8_t* png, int32_t len, int32_t* outW, int32_t* outH);

/* Shared gradient baker (hb_grad.c) */
int32_t hb_grad_bake_linear(const int32_t* colors, const float* pos, int32_t count);
int32_t hb_grad_bake_linear_tiled(const int32_t* colors, const float* pos, int32_t count, int32_t tileMode);
int32_t hb_grad_bake_radial(const int32_t* colors, const float* pos, int32_t count);
int32_t hb_grad_bake_radial_tiled(const int32_t* colors, const float* pos, int32_t count, int32_t tileMode);
int32_t hb_grad_bake_sweep(const int32_t* colors, const float* pos, int32_t count);

/* Shared path tessellator (hb_path.c) */
int32_t hb_path_flatten(const uint8_t* ops, int32_t opCount, const float* coords,
                        HbVec2* outPts, int32_t maxPts,
                        int32_t* outStarts, int32_t* outLens, uint8_t* outClosed, int32_t maxContours);
int32_t hb_path_flatten_at(float pxPerUnit, const uint8_t* ops, int32_t opCount, const float* coords,
                           HbVec2* outPts, int32_t maxPts,
                           int32_t* outStarts, int32_t* outLens, uint8_t* outClosed, int32_t maxContours);
/* triangles (3 points each) that fill the outlines, holes and all; returns the number of points */
int32_t hb_path_fill(const HbVec2* pts, const int32_t* starts, const int32_t* lens, int32_t contours, int32_t evenOdd,
                     HbVec2* out, int32_t maxOut);
int32_t hb_path_round_rect(float l, float t, float r, float b, float rx, float ry,
                           HbVec2* outPts, int32_t maxPts);
int32_t hb_path_triangulate(const HbVec2* pts, int32_t n, int32_t* outIdx, int32_t maxIdx);
int32_t hb_dash_segment(float x0, float y0, float x1, float y1,
                        const float* intervals, int32_t count, float phase,
                        HbVec2* outPairs, int32_t maxPairs);

/* Shared input ring helper (hb_input_queue.c) */
void hb_iq_clear(void);
void hb_iq_push(int32_t type, int32_t id, int32_t a, float b, float c);
/* The fingers now on the screen, at most 4 count: tells the game what changed since the last call, one finger at a time */
typedef void (*HbPush)(int32_t type, int32_t id, int32_t a, float b, float c);
void hb_touches(int32_t n, const int64_t* ids, const float* xs, const float* ys, int32_t cancelled, HbPush push);
void hb_iq_set_cursor(float x, float y, int32_t valid);

/* Shared asset helper implemented per platform */
int32_t hb_fs_copy_file(const char* fullPath, uint8_t* out, int32_t cap);
int32_t hb_fs_file_size(const char* fullPath);

#ifdef __cplusplus
}
#endif
