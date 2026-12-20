#include "hb_hal.h"
#include <stdlib.h>
#include <string.h>

/* Shared async HTTP(S) request slot table. Platform backends implement hb_http_platform_start(). */
#define MAX_HTTP_REQS 16

typedef struct HttpSlot {
    int32_t used;
    int32_t dropped;         /* let go before its answer: kept until that is in, or it would land in the next request */
    volatile int32_t status; /* 0 = pending, >0 = HTTP status, <0 = error */
    char* body;
    int32_t bodyLen;
    char method[12];
    char url[512];
    char* bearer;
    char* reqBody;
} HttpSlot;

static HttpSlot g_reqs[MAX_HTTP_REQS];

void hb_http_platform_start(int32_t slot, const char* method, const char* url,
                            const char* bearerToken, const char* jsonBody);

void hb_http_complete(int32_t slot, int32_t status, const char* body, int32_t len) {
    if (slot < 0 || slot >= MAX_HTTP_REQS) return;
    HttpSlot* s = &g_reqs[slot];
    if (s->body) { free(s->body); s->body = NULL; }
    if (body && len > 0) {
        s->body = (char*) malloc((size_t) len + 1);
        if (s->body) {
            memcpy(s->body, body, (size_t) len);
            s->body[len] = '\0';
            s->bodyLen = len;
        }
    } else {
        s->bodyLen = 0;
    }
    s->status = status == 0 ? -1 : status;
}

static int32_t alloc_req(const char* method, const char* url, const char* bearer, const char* jsonBody) {
    if (!url || !url[0]) return -1;
    int32_t slot = -1;
    for (int32_t i = 0; i < MAX_HTTP_REQS; i++) {
        if (g_reqs[i].dropped && g_reqs[i].status) hb_http_release(i);
        if (!g_reqs[i].used) { slot = i; break; }
    }
    if (slot < 0) return -1;
    HttpSlot* s = &g_reqs[slot];
    memset(s, 0, sizeof(*s));
    s->used = 1;
    strncpy(s->method, (method && method[0]) ? method : "GET", sizeof(s->method) - 1);
    strncpy(s->url, url, sizeof(s->url) - 1);
    if (bearer && bearer[0]) {
        size_t n = strlen(bearer);
        s->bearer = (char*) malloc(n + 1);
        if (s->bearer) memcpy(s->bearer, bearer, n + 1);
    }
    if (jsonBody) {
        size_t n = strlen(jsonBody);
        s->reqBody = (char*) malloc(n + 1);
        if (s->reqBody) memcpy(s->reqBody, jsonBody, n + 1);
    }
    hb_http_platform_start(slot, s->method, s->url, s->bearer, s->reqBody);
    return slot;
}

int32_t hb_http_request(const void* method, const void* url, const void* bearerToken, const void* jsonBody) {
    return alloc_req((const char*) method, (const char*) url, (const char*) bearerToken, (const char*) jsonBody);
}

int32_t hb_http_post_json(const void* url, const void* json) {
    return alloc_req("POST", (const char*) url, NULL, (const char*) json);
}

int32_t hb_http_get(const void* url) {
    return alloc_req("GET", (const char*) url, NULL, NULL);
}

int32_t hb_http_poll_status(int32_t reqId) {
    if (reqId < 0 || reqId >= MAX_HTTP_REQS || !g_reqs[reqId].used || g_reqs[reqId].dropped) return -1;
    return g_reqs[reqId].status;
}

int32_t hb_http_poll_body_len(int32_t reqId) {
    if (reqId < 0 || reqId >= MAX_HTTP_REQS || !g_reqs[reqId].used) return 0;
    return g_reqs[reqId].bodyLen;
}

int32_t hb_http_poll_body_into(int32_t reqId, void* out, int32_t cap) {
    if (reqId < 0 || reqId >= MAX_HTTP_REQS || !g_reqs[reqId].used || !out || cap <= 0) return 0;
    HttpSlot* s = &g_reqs[reqId];
    if (!s->body || s->bodyLen <= 0) return 0;
    int32_t n = s->bodyLen > cap ? cap : s->bodyLen;
    memcpy(out, s->body, (size_t) n);
    return n;
}

void hb_http_release(int32_t reqId) {
    if (reqId < 0 || reqId >= MAX_HTTP_REQS) return;
    HttpSlot* s = &g_reqs[reqId];
    if (s->used && !s->status) { s->dropped = 1; return; }
    if (s->body) free(s->body);
    if (s->bearer) free(s->bearer);
    if (s->reqBody) free(s->reqBody);
    memset(s, 0, sizeof(*s));
}
