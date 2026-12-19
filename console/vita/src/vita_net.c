/*
 * PS Vita Networking (SceNet) + HTTPS Benchmark Upload & Relay Directory (libcurl + libssl).
 */
#include "hb_hal.h"
#include <psp2/net/net.h>
#include <psp2/net/netctl.h>
#include <psp2/kernel/threadmgr.h>
#include <curl/curl.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>

extern void hb_http_complete(int32_t slot, int32_t status, const char* body, int32_t len);
extern void hb_net_set_status(const char* s);
extern void hb_net_set_relay_code(const char* s);
extern void hb_net_set_local_ip(const char* s);
extern void hb_net_push_event(int32_t kind, int32_t peer, int32_t type, const uint8_t* data, int32_t len, const char* text);

static int32_t g_net_ready = 0;
static char g_net_mem[256 * 1024];

static void ensure_net(void) {
    if (g_net_ready) return;
    SceNetInitParam ip;
    ip.memory = g_net_mem;
    ip.size = sizeof(g_net_mem);
    ip.flags = 0;
    sceNetInit(&ip);
    sceNetCtlInit();
    SceNetCtlInfo info;
    if (sceNetCtlInetGetInfo(SCE_NETCTL_INFO_GET_IP_ADDRESS, &info) == 0) {
        hb_net_set_local_ip(info.ip_address);
    }
    curl_global_init(CURL_GLOBAL_DEFAULT);
    g_net_ready = 1;
}

typedef struct CurlBuf { char* ptr; size_t len; } CurlBuf;
static size_t write_cb(void* data, size_t sz, size_t nm, void* user) {
    size_t n = sz * nm;
    CurlBuf* b = (CurlBuf*) user;
    char* np = (char*) realloc(b->ptr, b->len + n + 1);
    if (!np) return 0;
    b->ptr = np;
    memcpy(b->ptr + b->len, data, n);
    b->len += n;
    b->ptr[b->len] = '\0';
    return n;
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
    ensure_net();
    CURL* curl = curl_easy_init();
    if (!curl) {
        hb_http_complete(j->slot, -1, "", 0);
        if (j->bearer) free(j->bearer);
        if (j->body) free(j->body);
        free(j);
        return 0;
    }
    CurlBuf resp = { NULL, 0 };
    struct curl_slist* hdrs = NULL;
    curl_easy_setopt(curl, CURLOPT_URL, j->url);
    curl_easy_setopt(curl, CURLOPT_CUSTOMREQUEST, j->method);
    curl_easy_setopt(curl, CURLOPT_WRITEFUNCTION, write_cb);
    curl_easy_setopt(curl, CURLOPT_WRITEDATA, &resp);
    curl_easy_setopt(curl, CURLOPT_USERAGENT, "SolarSimCiv-Console");
    curl_easy_setopt(curl, CURLOPT_TIMEOUT, 12L);
    /* Verify TLS against bundled modern root CAs if present (app0:assets/certs.pem). */
    FILE* cf = fopen("app0:assets/certs.pem", "rb");
    if (cf) {
        fclose(cf);
        curl_easy_setopt(curl, CURLOPT_CAINFO, "app0:assets/certs.pem");
        curl_easy_setopt(curl, CURLOPT_SSL_VERIFYPEER, 1L);
    } else {
        curl_easy_setopt(curl, CURLOPT_SSL_VERIFYPEER, 0L);
    }
    hdrs = curl_slist_append(hdrs, "Accept: application/json");
    if (j->bearer && j->bearer[0]) {
        char auth[512];
        snprintf(auth, sizeof(auth), "Authorization: Bearer %s", j->bearer);
        hdrs = curl_slist_append(hdrs, auth);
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
    return 0;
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
    if (th >= 0) sceKernelStartThread(th, sizeof(j), &j);
    else { if (j->bearer) free(j->bearer); if (j->body) free(j->body); free(j); hb_http_complete(slot, -1, "", 0); }
}

int32_t hb_net_host(const void* code, const void* name, const void* gameName, int32_t maxPlayers, const void* mode, const void* password, int32_t listed, const void* relayAddr) {
    (void) name; (void) gameName; (void) maxPlayers; (void) mode; (void) password; (void) listed; (void) relayAddr;
    ensure_net();
    hb_net_set_relay_code(code ? (const char*) code : "");
    hb_net_set_status("LAN host ready");
    hb_net_push_event(HB_NET_EV_HOST_READY, 0, 0, NULL, 0, "Host ready");
    return 1;
}

int32_t hb_net_join(const void* code, const void* name, int32_t species, const void* password, const void* relayAddr) {
    (void) code; (void) name; (void) species; (void) password; (void) relayAddr;
    ensure_net();
    hb_net_set_status("Connecting...");
    return 1;
}

void hb_net_find_lan(const void* code) {
    (void) code;
    ensure_net();
    hb_net_push_event(HB_NET_EV_LIST_DONE, -1, 0, NULL, 0, "");
}

void hb_net_list_rooms(const void* relayAddr) {
    (void) relayAddr;
    hb_net_push_event(HB_NET_EV_LIST_DONE, -1, 0, NULL, 0, "");
}

void hb_net_send(int32_t targetPeer, int32_t msgType, const void* data, int32_t len) {
    (void) targetPeer; (void) msgType; (void) data; (void) len;
}

void hb_net_close(void) {}
