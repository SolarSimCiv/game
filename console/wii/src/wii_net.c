/*
 * Nintendo Wii: getting on the network, looking up names and random numbers. The sockets are in hal/src/hb_sock.c.
 * Everything here can take seconds and is called from several background threads, so each takes its turn.
 */
#include "hb_hal.h"
#include <gccore.h>
#include <network.h>
#include <ogc/es.h>
#include <ogc/lwp_watchdog.h>
#include <ogc/mutex.h>
#include <string.h>
#include "wii_log.h"
#include <time.h>
#include <unistd.h>
#include "bearssl.h"

static mutex_t g_turn = LWP_MUTEX_NULL;
static volatile int g_up;
static uint32_t g_ip, g_mask;

/* on the game thread, before any other thread exists */
void wii_net_boot(void) {
    LWP_MutexInit(&g_turn, false);
}

static uint32_t quad(const char* s) {
    struct in_addr a;
    return inet_aton(s, &a) ? ntohl(a.s_addr) : 0;
}

int wii_net_ensure_init(void) {
    if (g_up) return 1;
    LWP_MutexLock(g_turn);
    if (!g_up) {
        char ip[16] = {0}, mask[16] = {0}, gateway[16] = {0};
        s32 r = if_config(ip, mask, gateway, TRUE, 10);
        if (r >= 0) {
            g_ip = quad(ip);
            g_mask = quad(mask);
            g_up = 1;
        }
        wii_log("[WiiNet] %s (%d)", r >= 0 ? "up" : "no network", (int) r);
    }
    LWP_MutexUnlock(g_turn);
    return g_up;
}

uint32_t wii_net_ip(void) { return g_ip; }
uint32_t wii_net_mask(void) { return g_mask ? g_mask : 0xffffff00u; }

int wii_net_resolve(const char* host, struct in_addr* out) {
    if (inet_aton(host, out)) return 1;
    LWP_MutexLock(g_turn);
    struct hostent* he = net_gethostbyname(host); /* its answer is in memory shared by every caller */
    int ok = he && he->h_addr_list && he->h_addr_list[0] && he->h_length == 4;
    if (ok) memcpy(out, he->h_addr_list[0], 4);
    LWP_MutexUnlock(g_turn);
    return ok;
}

/* The Wii offers programs no random numbers. How long its other processor takes to answer varies by a few of the
 * clock's ticks (60 million a second), so many of those answers are hashed together, with this console's own id. */
void wii_random(void* out, int len) {
    static br_hmac_drbg_context rng;
    static int seeded;
    LWP_MutexLock(g_turn);
    struct { u64 at[256]; u32 id; time_t clock; void* stack; } seed;
    memset(&seed, 0, sizeof(seed));
    ES_GetDeviceID(&seed.id);
    seed.clock = time(NULL);
    seed.stack = &seed;
    for (int i = 0; i < 256; i++) {
        u32 id;
        if (i & 7) ES_GetDeviceID(&id);
        else usleep(50);
        seed.at[i] = gettime();
    }
    if (!seeded) br_hmac_drbg_init(&rng, &br_sha256_vtable, &seed, sizeof(seed));
    else br_hmac_drbg_update(&rng, &seed, sizeof(seed));
    seeded = 1;
    br_hmac_drbg_generate(&rng, out, (size_t) len);
    LWP_MutexUnlock(g_turn);
}
