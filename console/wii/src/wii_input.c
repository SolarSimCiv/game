/*
 * Nintendo Wii Input System:
 *   - Classic Controller / Pro (PadInput + Wii prompts)
 *   - Wii Remote IR Pointer (acts as smooth mouse/touch pointer with reticle!) + Nunchuk
 *   - GameCube Controller (PAD_ScanPads ports 0..3)
 */
#include "hb_hal.h"
#include "wii_log.h"
#include <gccore.h>
#include <wiiuse/wpad.h>
#include <math.h>
#include <stdlib.h>

static int32_t g_w = 640, g_h = 480;
static int32_t g_pad_connected[4];
static int32_t g_gc_connected[4];
static int32_t g_ir_down = 0;
static float g_ir_x = 0.0f, g_ir_y = 0.0f;
static u32 g_prev_classic[4];
static u32 g_prev_gc[4];
static u32 g_prev_wpad[4];
static u32 g_prev_remote[4], g_prev_nunchuk[4];
static float g_stick_x[4], g_stick_y[4];
static int32_t g_remote_known[4];

void wii_input_init(int32_t w, int32_t h) {
    g_w = w; g_h = h;
    PAD_Init();
    WPAD_Init();
    WPAD_SetDataFormat(WPAD_CHAN_ALL, WPAD_FMT_BTNS_ACC_IR);
    WPAD_SetVRes(WPAD_CHAN_ALL, (u32) w, (u32) h);
}

static void emit_btn_diff(int32_t id, u32 cur, u32 prev, u32 mask, int32_t hbBtn) {
    int c = (cur & mask) != 0;
    int p = (prev & mask) != 0;
    if (c != p) hb_iq_push(HB_EV_PAD_BUTTON, id, hbBtn, c ? 1.0f : 0.0f, 0.0f);
}

static float clamp_axis(float v) {
    if (fabsf(v) < 0.12f) return 0.0f;
    if (v > 1.0f) return 1.0f;
    if (v < -1.0f) return -1.0f;
    return v;
}

void hb_input_poll(void) {
    hb_iq_clear();
    WPAD_ScanPads();
    PAD_ScanPads();

    int irValidAny = 0;
    for (int ch = 0; ch < 4; ch++) {
        WPADData* wd = WPAD_Data(ch);
        if (!wd) continue;
        u32 btns = wd->data_present ? wd->btns_h : 0;
        u32 prevW = g_prev_wpad[ch];
        g_prev_wpad[ch] = btns;

        if (wd->exp.type == WPAD_EXP_CLASSIC) {
            if (!g_pad_connected[ch]) {
                g_pad_connected[ch] = 1;
                hb_iq_push(HB_EV_PAD_CONNECT, ch, 1 /* wii */, 0.0f, 0.0f);
            }
            u32 cb = wd->exp.classic.btns;
            u32 pb = g_prev_classic[ch];
            g_prev_classic[ch] = cb;
            emit_btn_diff(ch, cb, pb, CLASSIC_CTRL_BUTTON_A, HB_BTN_A);
            emit_btn_diff(ch, cb, pb, CLASSIC_CTRL_BUTTON_B, HB_BTN_B);
            emit_btn_diff(ch, cb, pb, CLASSIC_CTRL_BUTTON_X, HB_BTN_X);
            emit_btn_diff(ch, cb, pb, CLASSIC_CTRL_BUTTON_Y, HB_BTN_Y);
            emit_btn_diff(ch, cb, pb, CLASSIC_CTRL_BUTTON_FULL_L, HB_BTN_LB);
            emit_btn_diff(ch, cb, pb, CLASSIC_CTRL_BUTTON_FULL_R, HB_BTN_RB);
            emit_btn_diff(ch, cb, pb, CLASSIC_CTRL_BUTTON_ZL, HB_BTN_LT);
            emit_btn_diff(ch, cb, pb, CLASSIC_CTRL_BUTTON_ZR, HB_BTN_RT);
            emit_btn_diff(ch, cb, pb, CLASSIC_CTRL_BUTTON_UP, HB_BTN_UP);
            emit_btn_diff(ch, cb, pb, CLASSIC_CTRL_BUTTON_DOWN, HB_BTN_DOWN);
            emit_btn_diff(ch, cb, pb, CLASSIC_CTRL_BUTTON_LEFT, HB_BTN_LEFT);
            emit_btn_diff(ch, cb, pb, CLASSIC_CTRL_BUTTON_RIGHT, HB_BTN_RIGHT);
            emit_btn_diff(ch, cb, pb, CLASSIC_CTRL_BUTTON_PLUS, HB_BTN_MENU);
            emit_btn_diff(ch, cb, pb, CLASSIC_CTRL_BUTTON_MINUS, HB_BTN_VIEW);
            if ((cb & CLASSIC_CTRL_BUTTON_HOME) && !(pb & CLASSIC_CTRL_BUTTON_HOME)) {
                hb_iq_push(HB_EV_HOME_EXIT, ch, 0, 0.0f, 0.0f);
            }
            float lx = (wd->exp.classic.ljs.pos.x - wd->exp.classic.ljs.center.x) / (float) (wd->exp.classic.ljs.max.x - wd->exp.classic.ljs.center.x + 1);
            float ly = -(wd->exp.classic.ljs.pos.y - wd->exp.classic.ljs.center.y) / (float) (wd->exp.classic.ljs.max.y - wd->exp.classic.ljs.center.y + 1);
            float rx = (wd->exp.classic.rjs.pos.x - wd->exp.classic.rjs.center.x) / (float) (wd->exp.classic.rjs.max.x - wd->exp.classic.rjs.center.x + 1);
            float ry = -(wd->exp.classic.rjs.pos.y - wd->exp.classic.rjs.center.y) / (float) (wd->exp.classic.rjs.max.y - wd->exp.classic.rjs.center.y + 1);
            hb_iq_push(HB_EV_PAD_AXIS, ch, HB_AXIS_LX, clamp_axis(lx), 0.0f);
            hb_iq_push(HB_EV_PAD_AXIS, ch, HB_AXIS_LY, clamp_axis(ly), 0.0f);
            hb_iq_push(HB_EV_PAD_AXIS, ch, HB_AXIS_RX, clamp_axis(rx), 0.0f);
            hb_iq_push(HB_EV_PAD_AXIS, ch, HB_AXIS_RY, clamp_axis(ry), 0.0f);
        } else if (g_pad_connected[ch]) {
            g_pad_connected[ch] = 0;
            hb_iq_push(HB_EV_PAD_DISCONNECT, ch, 0, 0.0f, 0.0f);
        }

        /* The remote itself and a Nunchuk: the stick looks around, Z and C zoom, the cross goes from button to button.
           Not with a Classic Controller, which is played with both hands */
        if (wd->exp.type != WPAD_EXP_CLASSIC) {
            int id = 20 + ch, onScreen = ch == 0 && wd->ir.valid;
            int nunchuk = wd->exp.type == WPAD_EXP_NUNCHUK;
            u32 nb = nunchuk ? wd->exp.nunchuk.btns : 0, np = g_prev_nunchuk[ch];
            float sx = 0.0f, sy = 0.0f;
            if (nunchuk) {
                joystick_t* s = &wd->exp.nunchuk.js;
                sx = clamp_axis(((float) s->pos.x - s->center.x) / (float) (s->max.x - s->center.x + 1));
                sy = clamp_axis(-((float) s->pos.y - s->center.y) / (float) (s->max.y - s->center.y + 1));
            }
            u32 cross = WPAD_BUTTON_UP | WPAD_BUTTON_DOWN | WPAD_BUTTON_LEFT | WPAD_BUTTON_RIGHT;
            u32 mine = cross | WPAD_BUTTON_B | WPAD_BUTTON_1 | WPAD_BUTTON_2 | (onScreen ? 0 : WPAD_BUTTON_A | WPAD_BUTTON_PLUS | WPAD_BUTTON_MINUS);
            u32 now = btns & mine, was = g_prev_remote[ch];
            if (!g_remote_known[ch] && (now || nb || sx != 0.0f || sy != 0.0f)) {
                g_remote_known[ch] = 1;
                hb_iq_push(HB_EV_PAD_CONNECT, id, 1 /* wii */, 0.0f, 0.0f);
            }
            if (g_remote_known[ch]) {
                emit_btn_diff(id, now, was, WPAD_BUTTON_A, HB_BTN_A);
                emit_btn_diff(id, now, was, WPAD_BUTTON_B, HB_BTN_B);
                emit_btn_diff(id, now, was, WPAD_BUTTON_1, HB_BTN_X);
                emit_btn_diff(id, now, was, WPAD_BUTTON_2, HB_BTN_Y);
                emit_btn_diff(id, now, was, WPAD_BUTTON_PLUS, HB_BTN_MENU);
                emit_btn_diff(id, now, was, WPAD_BUTTON_MINUS, HB_BTN_VIEW);
                emit_btn_diff(id, now, was, WPAD_BUTTON_UP, HB_BTN_UP);
                emit_btn_diff(id, now, was, WPAD_BUTTON_DOWN, HB_BTN_DOWN);
                emit_btn_diff(id, now, was, WPAD_BUTTON_LEFT, HB_BTN_LEFT);
                emit_btn_diff(id, now, was, WPAD_BUTTON_RIGHT, HB_BTN_RIGHT);
                emit_btn_diff(id, nb, np, NUNCHUK_BUTTON_Z, HB_BTN_LT);
                emit_btn_diff(id, nb, np, NUNCHUK_BUTTON_C, HB_BTN_RT);
                if (sx != g_stick_x[ch] || sy != g_stick_y[ch]) {
                    hb_iq_push(HB_EV_PAD_AXIS, id, HB_AXIS_LX, sx, 0.0f);
                    hb_iq_push(HB_EV_PAD_AXIS, id, HB_AXIS_LY, sy, 0.0f);
                }
            }
            g_prev_remote[ch] = now;
            g_prev_nunchuk[ch] = nb;
            g_stick_x[ch] = sx;
            g_stick_y[ch] = sy;
            if ((btns & WPAD_BUTTON_HOME) && !(prevW & WPAD_BUTTON_HOME)) hb_iq_push(HB_EV_HOME_EXIT, id, 0, 0.0f, 0.0f);
        }

        /* Wiimote IR Pointer (mouse/touch mode!) */
        if (ch == 0 && wd->ir.valid) {
            irValidAny = 1;
            g_ir_x = wd->ir.x;
            g_ir_y = wd->ir.y;
            if (g_ir_x < 0.0f) g_ir_x = 0.0f;
            if (g_ir_x > (float) g_w) g_ir_x = (float) g_w;
            if (g_ir_y < 0.0f) g_ir_y = 0.0f;
            if (g_ir_y > (float) g_h) g_ir_y = (float) g_h;
            hb_iq_set_cursor(g_ir_x, g_ir_y, 1);

            int aDown = (btns & WPAD_BUTTON_A) != 0;
            if (aDown && !g_ir_down) {
                g_ir_down = 1;
                hb_iq_push(HB_EV_TOUCH, 0, HB_MOTION_DOWN, g_ir_x, g_ir_y);
            } else if (aDown && g_ir_down) {
                hb_iq_push(HB_EV_TOUCH, 0, HB_MOTION_MOVE, g_ir_x, g_ir_y);
            } else if (!aDown && g_ir_down) {
                g_ir_down = 0;
                hb_iq_push(HB_EV_TOUCH, 0, HB_MOTION_UP, g_ir_x, g_ir_y);
            }
            if ((btns & WPAD_BUTTON_PLUS) && !(prevW & WPAD_BUTTON_PLUS)) {
                hb_iq_push(HB_EV_SCROLL, 1200, 0, g_ir_x, g_ir_y);
            }
            if ((btns & WPAD_BUTTON_MINUS) && !(prevW & WPAD_BUTTON_MINUS)) {
                hb_iq_push(HB_EV_SCROLL, -1200, 0, g_ir_x, g_ir_y);
            }
        }
    }
    if (!irValidAny) {
        if (g_ir_down) {
            g_ir_down = 0;
            hb_iq_push(HB_EV_TOUCH, 0, HB_MOTION_UP, g_ir_x, g_ir_y);
        }
        hb_iq_set_cursor(g_ir_x, g_ir_y, 0);
    }

    /* GameCube controllers (ports 0..3 -> IDs 10..13) */
    for (int p = 0; p < 4; p++) {
        u16 btns = PAD_ButtonsHeld(p);
        s8 sx = PAD_StickX(p), sy = PAD_StickY(p);
        s8 cx = PAD_SubStickX(p), cy = PAD_SubStickY(p);
        int connected = (PAD_ButtonsDown(p) | btns) != 0 || abs(sx) > 2 || abs(sy) > 2 || g_gc_connected[p];
        if (!connected) continue;
        int id = 10 + p;
        if (!g_gc_connected[p]) {
            g_gc_connected[p] = 1;
            hb_iq_push(HB_EV_PAD_CONNECT, id, 1 /* wii */, 0.0f, 0.0f);
        }
        u32 pb = g_prev_gc[p];
        g_prev_gc[p] = btns;
        emit_btn_diff(id, btns, pb, PAD_BUTTON_A, HB_BTN_A);
        emit_btn_diff(id, btns, pb, PAD_BUTTON_B, HB_BTN_B);
        emit_btn_diff(id, btns, pb, PAD_BUTTON_X, HB_BTN_X);
        emit_btn_diff(id, btns, pb, PAD_BUTTON_Y, HB_BTN_Y);
        emit_btn_diff(id, btns, pb, PAD_TRIGGER_L, HB_BTN_LT);
        emit_btn_diff(id, btns, pb, PAD_TRIGGER_R, HB_BTN_RT);
        emit_btn_diff(id, btns, pb, PAD_TRIGGER_Z, HB_BTN_VIEW);
        emit_btn_diff(id, btns, pb, PAD_BUTTON_START, HB_BTN_MENU);
        emit_btn_diff(id, btns, pb, PAD_BUTTON_UP, HB_BTN_UP);
        emit_btn_diff(id, btns, pb, PAD_BUTTON_DOWN, HB_BTN_DOWN);
        emit_btn_diff(id, btns, pb, PAD_BUTTON_LEFT, HB_BTN_LEFT);
        emit_btn_diff(id, btns, pb, PAD_BUTTON_RIGHT, HB_BTN_RIGHT);
        hb_iq_push(HB_EV_PAD_AXIS, id, HB_AXIS_LX, clamp_axis((float) sx / 85.0f), 0.0f);
        hb_iq_push(HB_EV_PAD_AXIS, id, HB_AXIS_LY, clamp_axis(-(float) sy / 85.0f), 0.0f);
        hb_iq_push(HB_EV_PAD_AXIS, id, HB_AXIS_RX, clamp_axis((float) cx / 85.0f), 0.0f);
        hb_iq_push(HB_EV_PAD_AXIS, id, HB_AXIS_RY, clamp_axis(-(float) cy / 85.0f), 0.0f);
    }
}

int32_t hb_input_open_ime(const void* title, const void* initial, int32_t kind) {
    (void) title; (void) initial; (void) kind;
    return 0; /* Wii uses ConsoleOsk */
}

int32_t hb_input_poll_ime(void* outState, void* outText, int32_t cap) {
    (void) outText; (void) cap;
    if (outState) ((int32_t*) outState)[0] = 0;
    return 0;
}

void hb_input_set_rear_zoom(int32_t enabled) { (void) enabled; }
