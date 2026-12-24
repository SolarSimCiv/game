/*
 * PS Vita: getting on the network + HTTPS (libcurl + libssl). The game's own sockets are in hal/src/hb_sock.c.
 */
#include "hb_hal.h"
#include <psp2/net/net.h>
#include <psp2/net/netctl.h>
#include <psp2/kernel/threadmgr.h>
#include <curl/curl.h>
#include <pthread.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>

extern void hb_http_complete(int32_t slot, int32_t status, const char* body, int32_t len);

static volatile int32_t g_net_ready = 0;
static char g_net_mem[256 * 1024];
static pthread_mutex_t g_turn = PTHREAD_MUTEX_INITIALIZER; /* asked for by several background threads */

int vita_net_ensure_init(void) {
    pthread_mutex_lock(&g_turn);
    if (!g_net_ready) {
        SceNetInitParam ip;
        ip.memory = g_net_mem;
        ip.size = sizeof(g_net_mem);
        ip.flags = 0;
        sceNetInit(&ip);
        sceNetCtlInit();
        curl_global_init(CURL_GLOBAL_DEFAULT);
        g_net_ready = 1;
    }
    pthread_mutex_unlock(&g_turn);
    int state = 0;
    return sceNetCtlInetGetState(&state) >= 0 && state == SCE_NETCTL_STATE_CONNECTED;
}

/* read each time: the Vita changes networks while games run */
static uint32_t address(int what) {
    SceNetCtlInfo info;
    SceNetInAddr a;
    if (sceNetCtlInetGetInfo(what, &info) < 0) return 0;
    const char* s = what == SCE_NETCTL_INFO_GET_NETMASK ? info.netmask : info.ip_address;
    return sceNetInetPton(SCE_NET_AF_INET, s, &a) > 0 ? sceNetNtohl(a.s_addr) : 0;
}

uint32_t vita_net_ip(void) { return address(SCE_NETCTL_INFO_GET_IP_ADDRESS); }
uint32_t vita_net_mask(void) {
    uint32_t m = address(SCE_NETCTL_INFO_GET_NETMASK);
    return m ? m : 0xffffff00u;
}

/* the biggest thing asked for is a mod; nothing a server sends may fill the memory */
#define MAX_BODY (26u * 1024 * 1024)
typedef struct CurlBuf { char* ptr; size_t len, cap; } CurlBuf;
static size_t write_cb(void* data, size_t sz, size_t nm, void* user) {
    size_t n = sz * nm;
    CurlBuf* b = (CurlBuf*) user;
    if (n > MAX_BODY || b->len + n > MAX_BODY) return 0;
    if (b->len + n + 1 > b->cap) {
        size_t c = b->cap * 2 > b->len + n + 1 ? b->cap * 2 : b->len + n + 1;
        char* np = (char*) realloc(b->ptr, c);
        if (!np) return 0;
        b->ptr = np;
        b->cap = c;
    }
    memcpy(b->ptr + b->len, data, n);
    b->len += n;
    b->ptr[b->len] = '\0';
    return n;
}

/* libcurl asks this whether a host is a bare address, and takes the error code some systems answer for a name as a yes.
 * It then leaves the name out of the secure connection, which the server refuses. Linked in with --wrap=inet_pton */
int __real_inet_pton(int af, const char* src, void* dst);
int __wrap_inet_pton(int af, const char* src, void* dst) {
    return __real_inet_pton(af, src, dst) > 0 ? 1 : 0;
}

typedef struct HttpJob {
    int32_t slot;
    char method[12];
    char url[512];
    char* bearer;
    char* body;
} HttpJob;

static int http_thread(SceSize args, void* argp) {
    (void) args;
    HttpJob* j = *(HttpJob**) argp;
    vita_net_ensure_init();
    CURL* curl = curl_easy_init();
    if (!curl) {
        hb_http_complete(j->slot, -1, "", 0);
        if (j->bearer) free(j->bearer);
        if (j->body) free(j->body);
        free(j);
        return sceKernelExitDeleteThread(0);
    }
    CurlBuf resp = { NULL, 0, 0 };
    struct curl_slist* hdrs = NULL;
    curl_easy_setopt(curl, CURLOPT_URL, j->url);
    curl_easy_setopt(curl, CURLOPT_CUSTOMREQUEST, j->method);
    curl_easy_setopt(curl, CURLOPT_WRITEFUNCTION, write_cb);
    curl_easy_setopt(curl, CURLOPT_WRITEDATA, &resp);
    curl_easy_setopt(curl, CURLOPT_USERAGENT, "SolarSimCiv-Console");
    curl_easy_setopt(curl, CURLOPT_NOSIGNAL, 1L);
    curl_easy_setopt(curl, CURLOPT_CONNECTTIMEOUT, 12L);
    curl_easy_setopt(curl, CURLOPT_LOW_SPEED_LIMIT, 50L); /* a mod may take a while; silence may not */
    curl_easy_setopt(curl, CURLOPT_LOW_SPEED_TIME, 15L);
    curl_easy_setopt(curl, CURLOPT_TIMEOUT, 300L);
    if (!strcmp(j->method, "GET") && !j->bearer) { /* downloads may be somewhere else; a sign-in never goes along */
        curl_easy_setopt(curl, CURLOPT_FOLLOWLOCATION, 1L);
        curl_easy_setopt(curl, CURLOPT_MAXREDIRS, 4L);
        curl_easy_setopt(curl, CURLOPT_REDIR_PROTOCOLS_STR, "https");
    }
    /* without the list of who to trust nothing is asked for at all: a sign-in must not go to just anybody */
    curl_easy_setopt(curl, CURLOPT_CAINFO, "app0:assets/certs.pem");
    curl_easy_setopt(curl, CURLOPT_SSL_VERIFYPEER, 1L);
    hdrs = curl_slist_append(hdrs, "Accept: application/json, */*");
    if (j->bearer && j->bearer[0]) {
        size_t n = strlen(j->bearer) + 32;
        char* auth = (char*) malloc(n);
        if (auth) {
            snprintf(auth, n, "Authorization: Bearer %s", j->bearer);
            hdrs = curl_slist_append(hdrs, auth);
            free(auth);
        }
    }
    if (j->body) {
        hdrs = curl_slist_append(hdrs, "Content-Type: application/json; charset=utf-8");
        curl_easy_setopt(curl, CURLOPT_POSTFIELDS, j->body);
    }
    curl_easy_setopt(curl, CURLOPT_HTTPHEADER, hdrs);
    CURLcode res = curl_easy_perform(curl);
    long code = 0;
    curl_easy_getinfo(curl, CURLINFO_RESPONSE_CODE, &code);
    if (hdrs) curl_slist_free_all(hdrs);
    curl_easy_cleanup(curl);
    if (res == CURLE_OK && code > 0) hb_http_complete(j->slot, (int32_t) code, resp.ptr ? resp.ptr : "", (int32_t) resp.len);
    else hb_http_complete(j->slot, -1, "", 0);
    if (resp.ptr) free(resp.ptr);
    if (j->bearer) free(j->bearer);
    if (j->body) free(j->body);
    free(j);
    return sceKernelExitDeleteThread(0); /* nobody waits for it */
}

void hb_http_platform_start(int32_t slot, const char* method, const char* url,
                            const char* bearerToken, const char* jsonBody) {
    HttpJob* j = (HttpJob*) calloc(1, sizeof(HttpJob));
    if (!j) { hb_http_complete(slot, -1, "", 0); return; }
    j->slot = slot;
    strncpy(j->method, (method && method[0]) ? method : "GET", sizeof(j->method) - 1);
    strncpy(j->url, url ? url : "", sizeof(j->url) - 1);
    if (bearerToken && bearerToken[0]) j->bearer = strdup(bearerToken);
    if (jsonBody) j->body = strdup(jsonBody);
    SceUID th = sceKernelCreateThread("hb_http", http_thread, 0x10000100, 0x10000, 0, 0, NULL);
    if (th >= 0 && sceKernelStartThread(th, sizeof(j), &j) >= 0) return;
    if (th >= 0) sceKernelDeleteThread(th);
    { if (j->bearer) free(j->bearer); if (j->body) free(j->body); free(j); hb_http_complete(slot, -1, "", 0); }
}
