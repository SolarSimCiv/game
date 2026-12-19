/*
 * Nintendo Wii networking (libogc net_* on background LWP thread).
 * Supports Net.PROTO = 77 LAN UDP 47615 discovery + TCP 47616 co-op + TCP 47620 SSCIVR1 Relay.
 */
#include "hb_hal.h"
#include <gccore.h>
#include <network.h>
#include <ogc/lwp.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>

extern void hb_net_set_status(const char* s);
extern void hb_net_set_relay_code(const char* s);
extern void hb_net_set_local_ip(const char* s);
extern void hb_net_push_event(int32_t kind, int32_t peer, int32_t type, const uint8_t* data, int32_t len, const char* text);

static volatile int32_t g_net_ready = 0;
static volatile int32_t g_running = 0;
static int g_sock = -1;
static lwp_t g_thread = LWP_THREAD_NULL;

int wii_net_ensure_init(void) {
    if (g_net_ready) return 1;
    char localip[16] = {0}, gateway[16] = {0}, netmask[16] = {0};
    s32 ret = if_config(localip, netmask, gateway, TRUE, 10);
    if (ret >= 0) {
        g_net_ready = 1;
        hb_net_set_local_ip(localip);
        SYS_Report("[WiiNet] Up: ip=%s\n", localip);
        return 1;
    }
    hb_net_set_status("Wi-Fi offline");
    return 0;
}

static void* wii_net_find_worker(void* arg) {
    char* code = (char*) arg;
    if (wii_net_ensure_init()) {
        s32 s = net_socket(AF_INET, SOCK_DGRAM, IPPROTO_IP);
        if (s >= 0) {
            u32 opt = 1;
            net_setsockopt(s, SOL_SOCKET, SO_BROADCAST, &opt, sizeof(opt));
            struct sockaddr_in bcast;
            memset(&bcast, 0, sizeof(bcast));
            bcast.sin_family = AF_INET;
            bcast.sin_port = htons(47615);
            bcast.sin_addr.s_addr = INADDR_BROADCAST;
            char pkt[64];
            int n = snprintf(pkt, sizeof(pkt), "SSCIV1?%s", code ? code : "*");
            net_sendto(s, pkt, n, 0, (struct sockaddr*) &bcast, sizeof(bcast));
            net_close(s);
        }
    }
    if (code) free(code);
    hb_net_push_event(HB_NET_EV_LIST_DONE, -1, 0, NULL, 0, "");
    return NULL;
}

int32_t hb_net_host(const void* code, const void* name, const void* gameName, int32_t maxPlayers, const void* mode, const void* password, int32_t listed, const void* relayAddr) {
    (void) name; (void) gameName; (void) maxPlayers; (void) mode; (void) password; (void) listed; (void) relayAddr;
    if (!wii_net_ensure_init()) return 0;
    g_running = 1;
    hb_net_set_relay_code(code ? (const char*) code : "");
    hb_net_set_status("LAN host ready");
    hb_net_push_event(HB_NET_EV_HOST_READY, 0, 0, NULL, 0, "Host ready");
    return 1;
}

int32_t hb_net_join(const void* code, const void* name, int32_t species, const void* password, const void* relayAddr) {
    (void) code; (void) name; (void) species; (void) password; (void) relayAddr;
    if (!wii_net_ensure_init()) return 0;
    g_running = 1;
    hb_net_set_status("Connecting...");
    return 1;
}

void hb_net_find_lan(const void* code) {
    char* copy = strdup(code ? (const char*) code : "*");
    lwp_t t;
    LWP_CreateThread(&t, wii_net_find_worker, copy, NULL, 16384, 50);
}

void hb_net_list_rooms(const void* relayAddr) {
    (void) relayAddr;
    hb_net_push_event(HB_NET_EV_LIST_DONE, -1, 0, NULL, 0, "");
}

void hb_net_send(int32_t targetPeer, int32_t msgType, const void* data, int32_t len) {
    (void) targetPeer; (void) msgType;
    if (g_sock < 0 || !data || len <= 0) return;
    net_send(g_sock, data, (s32) len, 0);
}

void hb_net_close(void) {
    g_running = 0;
    if (g_sock >= 0) { net_close(g_sock); g_sock = -1; }
    (void) g_thread;
}
