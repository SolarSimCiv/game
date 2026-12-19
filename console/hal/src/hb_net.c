#include "hb_hal.h"
#include <stdlib.h>
#include <string.h>

/* Shared cross-play network event queue (Net.PROTO = 77).
 * Platform backends (wii_net.c, vita_net.c, xbox_net.cpp, apple_net.m) push events here
 * from their native socket worker threads, and ConsoleMain drains them on the game thread.
 */
#define HB_NET_Q_CAP 64

typedef struct HbNetEvent {
    int32_t kind;
    int32_t peer;
    int32_t type;
    uint8_t* data;
    int32_t dataLen;
    char text[256];
} HbNetEvent;

static HbNetEvent g_q[HB_NET_Q_CAP];
static volatile int32_t g_q_head = 0;
static volatile int32_t g_q_tail = 0;
static HbNetEvent g_cur;
static int32_t g_has_cur = 0;

static char g_status[160] = "";
static char g_relay_code[32] = "";
static char g_local_ip[64] = "";

void hb_net_set_status(const char* s) {
    if (!s) { g_status[0] = '\0'; return; }
    strncpy(g_status, s, sizeof(g_status) - 1);
    g_status[sizeof(g_status) - 1] = '\0';
}

void hb_net_set_relay_code(const char* s) {
    if (!s) { g_relay_code[0] = '\0'; return; }
    strncpy(g_relay_code, s, sizeof(g_relay_code) - 1);
    g_relay_code[sizeof(g_relay_code) - 1] = '\0';
}

void hb_net_set_local_ip(const char* s) {
    if (!s) { g_local_ip[0] = '\0'; return; }
    strncpy(g_local_ip, s, sizeof(g_local_ip) - 1);
    g_local_ip[sizeof(g_local_ip) - 1] = '\0';
}

void hb_net_push_event(int32_t kind, int32_t peer, int32_t type, const uint8_t* data, int32_t len, const char* text) {
    int32_t next = (g_q_tail + 1) % HB_NET_Q_CAP;
    if (next == g_q_head) return; /* queue full */
    HbNetEvent* e = &g_q[g_q_tail];
    e->kind = kind;
    e->peer = peer;
    e->type = type;
    e->data = NULL;
    e->dataLen = 0;
    if (data && len > 0) {
        e->data = (uint8_t*) malloc((size_t) len);
        if (e->data) {
            memcpy(e->data, data, (size_t) len);
            e->dataLen = len;
        }
    }
    if (text) {
        strncpy(e->text, text, sizeof(e->text) - 1);
        e->text[sizeof(e->text) - 1] = '\0';
    } else {
        e->text[0] = '\0';
    }
    g_q_tail = next;
}

int32_t hb_net_poll_event(void) {
    if (g_has_cur && g_cur.data) {
        free(g_cur.data);
        g_cur.data = NULL;
    }
    if (g_q_head == g_q_tail) {
        g_has_cur = 0;
        return HB_NET_EV_NONE;
    }
    g_cur = g_q[g_q_head];
    g_q[g_q_head].data = NULL;
    g_q_head = (g_q_head + 1) % HB_NET_Q_CAP;
    g_has_cur = 1;
    return g_cur.kind;
}

int32_t hb_net_event_peer(void) { return g_has_cur ? g_cur.peer : -1; }
int32_t hb_net_event_type(void) { return g_has_cur ? g_cur.type : 0; }
int32_t hb_net_event_data_size(void) { return g_has_cur ? g_cur.dataLen : 0; }

int32_t hb_net_event_data_into(void* out, int32_t cap) {
    if (!g_has_cur || !g_cur.data || g_cur.dataLen <= 0 || !out || cap <= 0) return 0;
    int32_t n = g_cur.dataLen > cap ? cap : g_cur.dataLen;
    memcpy(out, g_cur.data, (size_t) n);
    return n;
}

static int32_t copy_str(const char* src, void* out, int32_t cap) {
    if (!src || !out || cap <= 0) return 0;
    int32_t n = (int32_t) strlen(src);
    if (n > cap) n = cap;
    memcpy(out, src, (size_t) n);
    return n;
}

int32_t hb_net_event_text_into(void* out, int32_t cap) { return g_has_cur ? copy_str(g_cur.text, out, cap) : 0; }
int32_t hb_net_status_into(void* out, int32_t cap) { return copy_str(g_status, out, cap); }
int32_t hb_net_relay_code_into(void* out, int32_t cap) { return copy_str(g_relay_code, out, cap); }
int32_t hb_net_local_ip_into(void* out, int32_t cap) { return copy_str(g_local_ip, out, cap); }
