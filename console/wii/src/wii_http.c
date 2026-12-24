/*
 * Nintendo Wii async HTTPS/HTTP client using BearSSL TLS 1.2 over libogc net_* sockets.
 * Supports:
 *   - Benchmark upload (POST https://solarsim.fun/api/benchmarks)
 *   - Not a Glitch device linking & social API (https://accounts.notaglitch.net/...)
 *   - GET / POST / DELETE, Authorization: Bearer <token>, Content-Length & chunked bodies
 * One background thread takes the requests in turn, so the 60 Hz frame loop never stalls: with a thread for each,
 * requests that overlapped now and then failed.
 */
#include "hb_hal.h"
#include <gccore.h>
#include <network.h>
#include <ogc/lwp.h>
#include <ogc/lwp_watchdog.h>
#include <ogc/mutex.h>
#include <ogc/semaphore.h>
#include <errno.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include "wii_log.h"
#include <time.h>
#include <unistd.h>

extern int wii_net_ensure_init(void);
extern int wii_net_resolve(const char* host, struct in_addr* out);
extern void wii_random(void* out, int len);
extern void hb_http_complete(int32_t slot, int32_t status, const char* body, int32_t len);

#ifdef HB_HAVE_BEARSSL
#include "bearssl.h"
#include "wii_trust_anchors.h"
#endif

#define MAX_RESPONSE (8 * 1024 * 1024) /* a mod is at most 4 MB here; it doubles from 64 KB */

typedef struct WiiHttpJob {
    int32_t slot;
    char method[12];
    char url[512];
    char* bearer;
    char* body;
    struct WiiHttpJob* next;
} WiiHttpJob;

static int parse_url(const char* url, char* host, size_t hcap, int* outPort, char* path, size_t pcap, int* outTls) {
    *outTls = 0;
    *outPort = 80;
    const char* p = url;
    if (strncmp(p, "https://", 8) == 0) { *outTls = 1; *outPort = 443; p += 8; }
    else if (strncmp(p, "http://", 7) == 0) { p += 7; }
    else return 0;
    const char* slash = strchr(p, '/');
    size_t hlen = slash ? (size_t) (slash - p) : strlen(p);
    if (hlen == 0 || hlen >= hcap) return 0;
    memcpy(host, p, hlen);
    host[hlen] = '\0';
    char* colon = strchr(host, ':');
    if (colon) { *colon = '\0'; *outPort = atoi(colon + 1); }
    snprintf(path, pcap, "%s", slash ? slash : "/");
    return 1;
}

static int wii_tcp_connect(const char* host, int port) {
    struct in_addr addr;
    if (!wii_net_resolve(host, &addr)) { wii_log("download: no address for %s", host); return -1; }
    wii_log("download: found the address");
    int s = net_socket(AF_INET, SOCK_STREAM, IPPROTO_IP);
    if (s < 0) { wii_log("download: no socket (%d)", s); return -1; }
    struct sockaddr_in sin;
    memset(&sin, 0, sizeof(sin));
    sin.sin_family = AF_INET;
    sin.sin_port = htons((u16) port);
    sin.sin_addr = addr;
    u32 on = 1;
    net_ioctl(s, FIONBIO, &on); /* so that a server that says nothing can't hold up the requests after this one */
    u64 since = gettime();
    for (;;) {
        s32 r = net_connect(s, (struct sockaddr*) &sin, sizeof(sin));
        if (r >= 0 || r == -EISCONN) return s;
        if ((r != -EINPROGRESS && r != -EALREADY && r != -EAGAIN) || diff_sec(since, gettime()) >= 10) { wii_log("download: connecting gave %d", (int) r); break; }
        usleep(20000);
    }
    net_close(s);
    return -1;
}

/* The Wii's network code copies every read through one small heap it has for all connections: asking for a big piece
 * makes whatever else is being read at that moment fail. Both give up after 15 seconds without a word. */
static s32 recv_some(int fd, void* buf, size_t len) {
    u64 since = gettime();
    for (;;) {
        s32 r = net_recv(fd, buf, (s32) (len > 4096 ? 4096 : len), 0);
        if (r != -EAGAIN || diff_sec(since, gettime()) >= 15) return r;
        usleep(5000);
    }
}

static s32 send_some(int fd, const void* buf, size_t len) {
    u64 since = gettime();
    for (;;) {
        s32 r = net_send(fd, buf, (s32) (len > 4096 ? 4096 : len), 0);
        if (r != -EAGAIN || diff_sec(since, gettime()) >= 15) return r;
        usleep(5000);
    }
}

static int send_all(int fd, const char* buf, size_t len) {
    while (len > 0) {
        s32 r = send_some(fd, buf, len);
        if (r <= 0) return 0;
        buf += r;
        len -= (size_t) r;
    }
    return 1;
}

#ifdef HB_HAVE_BEARSSL
static int sock_read(void* ctx, unsigned char* buf, size_t len) {
    int fd = *(int*) ctx;
    for (;;) {
        int r = recv_some(fd, buf, len);
        if (r <= 0) return -1;
        return r;
    }
}

static int sock_write(void* ctx, const unsigned char* buf, size_t len) {
    int fd = *(int*) ctx;
    for (;;) {
        int w = send_some(fd, buf, len);
        if (w <= 0) return -1;
        return w;
    }
}
#endif

static int str_contains_ci(const char* hay, const char* needle) {
    size_t nl = strlen(needle);
    for (const char* p = hay; *p; p++) {
        size_t i = 0;
        while (i < nl && p[i]) {
            char a = p[i]; if (a >= 'A' && a <= 'Z') a = (char) (a + 32);
            char b = needle[i]; if (b >= 'A' && b <= 'Z') b = (char) (b + 32);
            if (a != b) break;
            i++;
        }
        if (i == nl) return 1;
    }
    return 0;
}

static char* dechunk_body(const char* src, size_t len, size_t* outLen) {
    char* out = (char*) malloc(len + 1);
    if (!out) { *outLen = 0; return NULL; }
    size_t pos = 0, w = 0;
    while (pos < len) {
        char* endLine = (char*) memchr(src + pos, '\n', len - pos);
        if (!endLine) break;
        size_t lineLen = (size_t) (endLine - (src + pos));
        unsigned long chunkSz = strtoul(src + pos, NULL, 16);
        pos += lineLen + 1;
        if (chunkSz == 0) break;
        if (pos + chunkSz > len) chunkSz = len - pos;
        memcpy(out + w, src + pos, chunkSz);
        w += chunkSz;
        pos += chunkSz;
        if (pos < len && src[pos] == '\r') pos++;
        if (pos < len && src[pos] == '\n') pos++;
    }
    out[w] = '\0';
    *outLen = w;
    return out;
}

static int parse_http_response(const char* raw, size_t rawLen, char** outBody, size_t* outBodyLen) {
    if (!raw || rawLen < 12) return -1;
    const char* sp = strchr(raw, ' ');
    if (!sp) return -1;
    int status = atoi(sp + 1);
    if (status <= 0) return -1;
    const char* sep = strstr(raw, "\r\n\r\n");
    size_t hdrEndOff = 4;
    if (!sep) {
        sep = strstr(raw, "\n\n");
        hdrEndOff = 2;
    }
    if (!sep) { *outBody = NULL; *outBodyLen = 0; return status; }
    size_t hdrLen = (size_t) (sep - raw);
    char* hdrs = (char*) malloc(hdrLen + 1);
    int chunked = 0;
    long want = -1;
    if (hdrs) {
        memcpy(hdrs, raw, hdrLen);
        hdrs[hdrLen] = '\0';
        chunked = str_contains_ci(hdrs, "transfer-encoding: chunked");
        for (const char* l = hdrs; l; l = strchr(l, '\n')) {
            if (*l == '\n') l++;
            if (strncasecmp(l, "content-length:", 15) == 0) want = atol(l + 15);
            if (!*l) break;
        }
        free(hdrs);
    }
    const char* bStart = sep + hdrEndOff;
    size_t bLen = rawLen - (size_t) (bStart - raw);
    if (!chunked && want >= 0 && bLen < (size_t) want) return -1; /* it broke off */
    if (chunked) {
        *outBody = dechunk_body(bStart, bLen, outBodyLen);
    } else {
        *outBody = (char*) malloc(bLen + 1);
        if (*outBody) {
            memcpy(*outBody, bStart, bLen);
            (*outBody)[bLen] = '\0';
            *outBodyLen = bLen;
        }
    }
    return status;
}

static void free_job(WiiHttpJob* j) {
    if (!j) return;
    if (j->bearer) free(j->bearer);
    if (j->body) free(j->body);
    free(j);
}

static void wii_http_run(WiiHttpJob* j) {
    char host[128], path[384];
    int port = 443, isTls = 1;
    wii_log("download: %s %s", j->method, j->url);
    if (!parse_url(j->url, host, sizeof(host), &port, path, sizeof(path), &isTls) || !wii_net_ensure_init()) {
        hb_http_complete(j->slot, -1, "", 0);
        free_job(j);
        return;
    }

    int fd = wii_tcp_connect(host, port);
    if (fd < 0) {
        wii_log("[WiiHttp] Connect failed: %s:%d", host, port);
        hb_http_complete(j->slot, -1, "", 0);
        free_job(j);
        return;
    }

    size_t bodyLen = j->body ? strlen(j->body) : 0;
    char hdr[3072];
    int hlen = snprintf(hdr, sizeof(hdr),
        "%s %s HTTP/1.1\r\n"
        "Host: %s\r\n"
        "User-Agent: SolarSimCiv-Wii\r\n"
        "Accept: application/json, */*\r\n"
        "Cache-Control: no-store\r\n"
        "Connection: close\r\n",
        j->method, path, host);
    if (j->bearer && j->bearer[0] && hlen > 0 && hlen < (int) sizeof(hdr) - 64) {
        hlen += snprintf(hdr + hlen, sizeof(hdr) - (size_t) hlen, "Authorization: Bearer %s\r\n", j->bearer);
    }
    if (j->body && hlen > 0 && hlen < (int) sizeof(hdr) - 128) {
        hlen += snprintf(hdr + hlen, sizeof(hdr) - (size_t) hlen,
            "Content-Type: application/json; charset=utf-8\r\nContent-Length: %u\r\n",
            (unsigned) bodyLen);
    }
    if (hlen > 0 && hlen < (int) sizeof(hdr) - 4) {
        hdr[hlen++] = '\r';
        hdr[hlen++] = '\n';
    }

    size_t respCap = 65536;
    char* resp = (char*) malloc(respCap);
    size_t respLen = 0;
    int ok = 0, tooBig = 0;

    if (!resp) {
        net_close(fd);
        hb_http_complete(j->slot, -1, "", 0);
        free_job(j);
        return;
    }

#ifdef HB_HAVE_BEARSSL
    if (isTls) {
        br_ssl_client_context* sc = (br_ssl_client_context*) malloc(sizeof(*sc));
        br_x509_minimal_context* xc = (br_x509_minimal_context*) malloc(sizeof(*xc));
        unsigned char* iobuf = (unsigned char*) malloc(BR_SSL_BUFSIZE_BIDI);
        if (!sc || !xc || !iobuf) {
            if (sc) free(sc);
            if (xc) free(xc);
            if (iobuf) free(iobuf);
            free(resp);
            net_close(fd);
            hb_http_complete(j->slot, -1, "", 0);
            free_job(j);
            return;
        }
        wii_log("download: connected");
        br_ssl_client_init_full(sc, xc, WII_TRUST_ANCHORS, WII_TRUST_ANCHOR_COUNT);
        uint8_t seed[32];
        wii_random(seed, sizeof(seed));
        br_ssl_engine_inject_entropy(&sc->eng, seed, sizeof(seed));

        /* Pass RTC time if plausible (> 2024-01-01) so expired certs are rejected without breaking dead-battery Wiis */
        time_t now = time(NULL);
        if (now > 1704067200) {
            uint32_t days = (uint32_t) ((uint64_t) now / 86400ULL) + 719528U;
            uint32_t secs = (uint32_t) ((uint64_t) now % 86400ULL);
            br_x509_minimal_set_time(xc, days, secs);
        }

        br_ssl_engine_set_buffer(&sc->eng, iobuf, BR_SSL_BUFSIZE_BIDI, 1);
        br_ssl_client_reset(sc, host, 0);

        br_sslio_context ioc;
        br_sslio_init(&ioc, &sc->eng, sock_read, &fd, sock_write, &fd);

        if (br_sslio_write_all(&ioc, hdr, (size_t) hlen) == 0 &&
            (bodyLen == 0 || br_sslio_write_all(&ioc, j->body, bodyLen) == 0) &&
            br_sslio_flush(&ioc) == 0) {
            wii_log("download: secure, asked");
            for (;;) {
                int r = br_sslio_read(&ioc, resp + respLen, respCap - respLen - 1);
                if (r <= 0) break;
                respLen += (size_t) r;
                if (respLen + 1 >= respCap) {
                    if (respCap >= MAX_RESPONSE) { tooBig = 1; break; }
                    size_t nc = respCap * 2;
                    char* nr = (char*) realloc(resp, nc);
                    if (!nr) break;
                    resp = nr;
                    respCap = nc;
                }
            }
            ok = (respLen > 0);
        } else {
            wii_log("[WiiHttp] BearSSL error=%d on %s", br_ssl_engine_last_error(&sc->eng), host);
        }
        br_sslio_close(&ioc);
        free(iobuf);
        free(xc);
        free(sc);
    } else
#else
    if (isTls) {
        wii_log("[WiiHttp] TLS disabled (no HB_HAVE_BEARSSL): %s", host);
        free(resp);
        net_close(fd);
        hb_http_complete(j->slot, -2, "", 0);
        free_job(j);
        return;
    }
#endif
    {
        if (send_all(fd, hdr, (size_t) hlen) && send_all(fd, j->body, bodyLen)) {
            for (;;) {
                int r = recv_some(fd, resp + respLen, respCap - respLen - 1);
                if (r <= 0) break;
                respLen += (size_t) r;
                if (respLen + 1 >= respCap) {
                    if (respCap >= MAX_RESPONSE) { tooBig = 1; break; }
                    size_t nc = respCap * 2;
                    char* nr = (char*) realloc(resp, nc);
                    if (!nr) break;
                    resp = nr;
                    respCap = nc;
                }
            }
            ok = (respLen > 0);
        }
    }

    net_close(fd);
    if (!ok || tooBig) {
        wii_log("download: nothing usable, %u bytes, too big: %d", (unsigned) respLen, tooBig);
        free(resp);
        hb_http_complete(j->slot, -1, "", 0);
        free_job(j);
        return;
    }
    resp[respLen] = '\0';
    wii_log("download: %u bytes came in", (unsigned) respLen);
    char* pBody = NULL;
    size_t pBodyLen = 0;
    int status = parse_http_response(resp, respLen, &pBody, &pBodyLen);
    free(resp);
    wii_log("download: status %d, %u bytes of content", status, (unsigned) pBodyLen);
    hb_http_complete(j->slot, status > 0 ? status : -1, pBody ? pBody : "", (int32_t) pBodyLen);
    if (pBody) free(pBody);
    free_job(j);
    return;
}

static WiiHttpJob *g_first, *g_last;
static mutex_t g_queue = LWP_MUTEX_NULL;
static sem_t g_waiting = LWP_SEM_NULL;

static void* wii_http_worker(void* arg) {
    (void) arg;
    for (;;) {
        LWP_SemWait(g_waiting);
        LWP_MutexLock(g_queue);
        WiiHttpJob* j = g_first;
        if (j) g_first = j->next;
        if (!g_first) g_last = NULL;
        LWP_MutexUnlock(g_queue);
        if (j) wii_http_run(j);
    }
    return NULL;
}

/* only the game thread calls this */
void hb_http_platform_start(int32_t slot, const char* method, const char* url,
                            const char* bearerToken, const char* jsonBody) {
    WiiHttpJob* j = (WiiHttpJob*) calloc(1, sizeof(WiiHttpJob));
    if (!j) { hb_http_complete(slot, -1, "", 0); return; }
    j->slot = slot;
    strncpy(j->method, (method && method[0]) ? method : "GET", sizeof(j->method) - 1);
    strncpy(j->url, url ? url : "", sizeof(j->url) - 1);
    if (bearerToken && bearerToken[0]) j->bearer = strdup(bearerToken);
    if (jsonBody) j->body = strdup(jsonBody);
    static int running;
    if (!running) {
        lwp_t t;
        if (g_queue == LWP_MUTEX_NULL) LWP_MutexInit(&g_queue, false);
        if (g_waiting == LWP_SEM_NULL) LWP_SemInit(&g_waiting, 0, 1000);
        running = LWP_CreateThread(&t, wii_http_worker, NULL, NULL, 65536, 70) == 0;
        if (!running) {
            free_job(j);
            hb_http_complete(slot, -1, "", 0);
            return;
        }
    }
    LWP_MutexLock(g_queue);
    if (g_last) g_last->next = j;
    else g_first = j;
    g_last = j;
    LWP_MutexUnlock(g_queue);
    LWP_SemPost(g_waiting);
}
