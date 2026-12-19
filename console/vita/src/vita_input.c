/*
 * PlayStation Vita Input:
 *   - Front multi-touch (up to 4 pointers -> pinch zoom via ScaleGestureDetector!)
 *   - Twin sticks + buttons (PadInput with "vita" prompts + PSTV L2/R2/L3/R3)
 *   - Toggleable rear touchpad left/right zones -> L2/R2 zoom
 *   - Native SceImeDialog keyboard
 */
#include "hb_hal.h"
#include <psp2/ctrl.h>
#include <psp2/touch.h>
#include <psp2/ime_dialog.h>
#include <psp2/common_dialog.h>
#include <math.h>
#include <string.h>

static int32_t g_connected = 0;
static uint32_t g_prev_btns = 0;
static int32_t g_rear_zoom = 1;
static int32_t g_rear_l = 0, g_rear_r = 0;
static int32_t g_prev_touch = 0;
static int32_t g_ime_open = 0;
static uint16_t g_ime_buf[SCE_IME_DIALOG_MAX_TEXT_LENGTH + 1];
static uint16_t g_ime_title[128];
static uint16_t g_ime_init[256];

void vita_input_init(void) {
    sceCtrlSetSamplingModeExt(SCE_CTRL_MODE_ANALOG_WIDE);
    sceTouchSetSamplingState(SCE_TOUCH_PORT_FRONT, SCE_TOUCH_SAMPLING_STATE_START);
    sceTouchSetSamplingState(SCE_TOUCH_PORT_BACK, SCE_TOUCH_SAMPLING_STATE_START);
}

static float stick_norm(unsigned char v) {
    float f = ((float) v - 128.0f) / 127.0f;
    if (fabsf(f) < 0.16f) return 0.0f;
    if (f > 1.0f) return 1.0f;
    if (f < -1.0f) return -1.0f;
    return f;
}

static void emit_btn(uint32_t cur, uint32_t prev, uint32_t mask, int32_t hb) {
    int c = (cur & mask) != 0, p = (prev & mask) != 0;
    if (c != p) hb_iq_push(HB_EV_PAD_BUTTON, 0, hb, c ? 1.0f : 0.0f, 0.0f);
}

void hb_input_poll(void) {
    hb_iq_clear();
    if (!g_connected) {
        g_connected = 1;
        hb_iq_push(HB_EV_PAD_CONNECT, 0, 2 /* vita */, 0.0f, 0.0f);
    }
    SceCtrlData pad;
    if (sceCtrlPeekBufferPositiveExt2(0, &pad, 1) > 0) {
        uint32_t b = pad.buttons, p = g_prev_btns;
        g_prev_btns = b;
        emit_btn(b, p, SCE_CTRL_CROSS, HB_BTN_A);
        emit_btn(b, p, SCE_CTRL_CIRCLE, HB_BTN_B);
        emit_btn(b, p, SCE_CTRL_SQUARE, HB_BTN_X);
        emit_btn(b, p, SCE_CTRL_TRIANGLE, HB_BTN_Y);
        emit_btn(b, p, SCE_CTRL_L1, HB_BTN_LB);
        emit_btn(b, p, SCE_CTRL_R1, HB_BTN_RB);
        emit_btn(b, p, SCE_CTRL_L2, HB_BTN_LT);
        emit_btn(b, p, SCE_CTRL_R2, HB_BTN_RT);
        emit_btn(b, p, SCE_CTRL_L3, HB_BTN_LS);
        emit_btn(b, p, SCE_CTRL_R3, HB_BTN_RS);
        emit_btn(b, p, SCE_CTRL_UP, HB_BTN_UP);
        emit_btn(b, p, SCE_CTRL_DOWN, HB_BTN_DOWN);
        emit_btn(b, p, SCE_CTRL_LEFT, HB_BTN_LEFT);
        emit_btn(b, p, SCE_CTRL_RIGHT, HB_BTN_RIGHT);
        emit_btn(b, p, SCE_CTRL_SELECT, HB_BTN_VIEW);
        emit_btn(b, p, SCE_CTRL_START, HB_BTN_MENU);
        hb_iq_push(HB_EV_PAD_AXIS, 0, HB_AXIS_LX, stick_norm(pad.lx), 0.0f);
        hb_iq_push(HB_EV_PAD_AXIS, 0, HB_AXIS_LY, stick_norm(pad.ly), 0.0f);
        hb_iq_push(HB_EV_PAD_AXIS, 0, HB_AXIS_RX, stick_norm(pad.rx), 0.0f);
        hb_iq_push(HB_EV_PAD_AXIS, 0, HB_AXIS_RY, stick_norm(pad.ry), 0.0f);
    }

    /* Front capacitive multi-touch (1920x1088 sensor -> 960x544 display) */
    SceTouchData ft;
    if (sceTouchPeek(SCE_TOUCH_PORT_FRONT, &ft, 1) > 0) {
        int n = (int) ft.reportNum;
        if (n > 4) n = 4;
        if (n > 0) {
            int act = (g_prev_touch == 0) ? HB_MOTION_DOWN : (n > g_prev_touch ? HB_MOTION_POINTER_DOWN : HB_MOTION_MOVE);
            for (int i = 0; i < n; i++) {
                float x = (float) ft.report[i].x * 0.5f;
                float y = (float) ft.report[i].y * 0.5f;
                int flags = act | (n << 8) | (i == n - 1 ? 0x1000 : 0);
                hb_iq_push(HB_EV_TOUCH_MULTI, i, flags, x, y);
            }
        } else if (g_prev_touch > 0) {
            hb_iq_push(HB_EV_TOUCH, 0, HB_MOTION_UP, 0.0f, 0.0f);
        }
        g_prev_touch = n;
    }

    /* Toggleable rear touchpad left/right -> L2/R2 zoom */
    if (g_rear_zoom) {
        SceTouchData bt;
        if (sceTouchPeek(SCE_TOUCH_PORT_BACK, &bt, 1) > 0) {
            int l = 0, r = 0;
            for (int i = 0; i < (int) bt.reportNum; i++) {
                if (bt.report[i].x < 960) l = 1;
                else r = 1;
            }
            if (l != g_rear_l) { g_rear_l = l; hb_iq_push(HB_EV_PAD_BUTTON, 0, HB_BTN_LT, l ? 1.0f : 0.0f, 0.0f); }
            if (r != g_rear_r) { g_rear_r = r; hb_iq_push(HB_EV_PAD_BUTTON, 0, HB_BTN_RT, r ? 1.0f : 0.0f, 0.0f); }
        }
    }
}

static void ascii_to_u16(const char* src, uint16_t* dst, int maxLen) {
    int i = 0;
    if (src) {
        for (; src[i] && i < maxLen - 1; i++) dst[i] = (uint8_t) src[i];
    }
    dst[i] = 0;
}

int32_t hb_input_open_ime(const void* title, const void* initial, int32_t kind) {
    if (g_ime_open) return 0;
    ascii_to_u16((const char*) title, g_ime_title, 128);
    ascii_to_u16((const char*) initial, g_ime_init, 256);
    memset(g_ime_buf, 0, sizeof(g_ime_buf));
    SceImeDialogParam param;
    sceImeDialogParamInit(&param);
    param.supportedLanguages = 0x0001FFFF;
    param.languagesForced = SCE_TRUE;
    param.type = (kind == 1) ? SCE_IME_TYPE_NUMBER : SCE_IME_TYPE_BASIC_LATIN;
    param.option = 0;
    param.textBoxMode = (kind == 2) ? SCE_IME_DIALOG_TEXTBOX_MODE_PASSWORD : SCE_IME_DIALOG_TEXTBOX_MODE_DEFAULT;
    param.title = g_ime_title;
    param.maxTextLength = 128;
    param.initialText = g_ime_init;
    param.inputTextBuffer = g_ime_buf;
    if (sceImeDialogInit(&param) >= 0) {
        g_ime_open = 1;
        return 1;
    }
    return 0;
}

int32_t hb_input_poll_ime(void* outState, void* outText, int32_t cap) {
    int32_t* st = (int32_t*) outState;
    if (st) st[0] = 0;
    if (!g_ime_open) return 0;
    SceCommonDialogStatus status = sceImeDialogGetStatus();
    if (status == SCE_COMMON_DIALOG_STATUS_FINISHED) {
        SceImeDialogResult res;
        memset(&res, 0, sizeof(res));
        sceImeDialogGetResult(&res);
        sceImeDialogTerm();
        g_ime_open = 0;
        if (res.button == SCE_IME_DIALOG_BUTTON_ENTER) {
            if (st) st[0] = 1;
            char* out = (char*) outText;
            int n = 0;
            while (g_ime_buf[n] && n < cap - 1) {
                uint16_t ch = g_ime_buf[n];
                out[n++] = (ch < 128) ? (char) ch : '?';
            }
            return n;
        } else {
            if (st) st[0] = 2;
        }
    }
    return 0;
}

void hb_input_set_rear_zoom(int32_t enabled) { g_rear_zoom = enabled ? 1 : 0; }
