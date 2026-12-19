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
