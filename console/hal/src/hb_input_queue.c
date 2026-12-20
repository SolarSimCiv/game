#include "hb_hal.h"
#include <string.h>

#define HB_MAX_INPUT_EVENTS 128

typedef struct HbInputEvent {
    int32_t type;
    int32_t id;
    int32_t a;
    float b;
    float c;
} HbInputEvent;

static HbInputEvent g_ev[HB_MAX_INPUT_EVENTS];
static int32_t g_ev_count = 0;
static float g_cursor_x = 0.0f;
static float g_cursor_y = 0.0f;
static int32_t g_cursor_valid = 0;

void hb_iq_clear(void) {
    g_ev_count = 0;
}

void hb_iq_push(int32_t type, int32_t id, int32_t a, float b, float c) {
    if (g_ev_count >= HB_MAX_INPUT_EVENTS) return;
    HbInputEvent* e = &g_ev[g_ev_count++];
    e->type = type;
    e->id = id;
    e->a = a;
    e->b = b;
    e->c = c;
}

static int64_t g_finger[4];
static float g_finger_x[4], g_finger_y[4];
static int32_t g_fingers;

static void tell(int32_t action, HbPush push) {
    if (g_fingers == 1) { push(HB_EV_TOUCH, 0, action, g_finger_x[0], g_finger_y[0]); return; }
    for (int32_t i = 0; i < g_fingers; i++)
        push(HB_EV_TOUCH_MULTI, i, action | (g_fingers << 8) | (i == g_fingers - 1 ? 0x1000 : 0), g_finger_x[i], g_finger_y[i]);
}

void hb_touches(int32_t n, const int64_t* ids, const float* xs, const float* ys, int32_t cancelled, HbPush push) {
    /* lifted ones first, where they were; those that stay keep their order */
    for (int32_t i = 0; i < g_fingers; ) {
        int32_t still = 0;
        for (int32_t j = 0; j < n; j++) if (ids[j] == g_finger[i]) still = 1;
        if (still) { i++; continue; }
        float x = g_finger_x[i], y = g_finger_y[i];
        for (int32_t j = i; j + 1 < g_fingers; j++) {
            g_finger[j] = g_finger[j + 1];
            g_finger_x[j] = g_finger_x[j + 1];
            g_finger_y[j] = g_finger_y[j + 1];
        }
        g_finger_x[g_fingers - 1] = x;
        g_finger_y[g_fingers - 1] = y;
        tell(g_fingers > 1 ? HB_MOTION_POINTER_UP : cancelled ? HB_MOTION_CANCEL : HB_MOTION_UP, push);
        g_fingers--;
    }
    int32_t moved = 0;
    for (int32_t i = 0; i < g_fingers; i++)
        for (int32_t j = 0; j < n; j++) {
            if (ids[j] != g_finger[i]) continue;
            if (xs[j] != g_finger_x[i] || ys[j] != g_finger_y[i]) moved = 1;
            g_finger_x[i] = xs[j];
            g_finger_y[i] = ys[j];
        }
    if (moved) tell(HB_MOTION_MOVE, push);
    for (int32_t j = 0; j < n && g_fingers < 4; j++) {
        int32_t known = 0;
        for (int32_t i = 0; i < g_fingers; i++) if (ids[j] == g_finger[i]) known = 1;
        if (known) continue;
        g_finger[g_fingers] = ids[j];
        g_finger_x[g_fingers] = xs[j];
        g_finger_y[g_fingers] = ys[j];
        g_fingers++;
        tell(g_fingers > 1 ? HB_MOTION_POINTER_DOWN : HB_MOTION_DOWN, push);
    }
}

void hb_iq_set_cursor(float x, float y, int32_t valid) {
    g_cursor_x = x;
    g_cursor_y = y;
    g_cursor_valid = valid;
}

int32_t hb_input_event_count(void) {
    return g_ev_count;
}

int32_t hb_input_event_type(int32_t idx) {
    return (idx >= 0 && idx < g_ev_count) ? g_ev[idx].type : 0;
}

int32_t hb_input_event_id(int32_t idx) {
    return (idx >= 0 && idx < g_ev_count) ? g_ev[idx].id : 0;
}

int32_t hb_input_event_a(int32_t idx) {
    return (idx >= 0 && idx < g_ev_count) ? g_ev[idx].a : 0;
}

float hb_input_event_b(int32_t idx) {
    return (idx >= 0 && idx < g_ev_count) ? g_ev[idx].b : 0.0f;
}

float hb_input_event_c(int32_t idx) {
    return (idx >= 0 && idx < g_ev_count) ? g_ev[idx].c : 0.0f;
}

void hb_input_pointer_cursor(void* out3) {
    if (!out3) return;
    float* f = (float*) out3;
    f[0] = g_cursor_x;
    f[1] = g_cursor_y;
    f[2] = g_cursor_valid ? 1.0f : 0.0f;
}
