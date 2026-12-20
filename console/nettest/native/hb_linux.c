/* A console with no screen, sound or buttons, for console/nettest. Everything not here does nothing (hb_stubs.c). */
#include "hb_hal.h"
#include <execinfo.h>
#include <pthread.h>
#include <signal.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <sys/stat.h>
#include <time.h>
#include <unistd.h>

static const char* env(const char* k, const char* d) { const char* v = getenv(k); return v && *v ? v : d; }
static int32_t copy(const char* s, void* out, int32_t cap) {
    int32_t n = (int32_t) strlen(s);
    if (n > cap) n = cap;
    memcpy(out, s, (size_t) n);
    return n;
}

static void crashed(int sig) {
    void* at[40];
    backtrace_symbols_fd(at, backtrace(at, 40), 1);
    signal(sig, SIG_DFL);
    raise(sig);
}

void hb_platform_init(void) {
    signal(SIGSEGV, crashed);
    char p[600];
    mkdir(hb_fs_home_dir(), 0777);
    const char* d[] = {"prefs", "saves", "benchmarks"};
    for (int i = 0; i < 3; i++) { snprintf(p, sizeof(p), "%s/%s", hb_fs_home_dir(), d[i]); mkdir(p, 0777); }
}
int32_t hb_platform_poll_frame(void) { if (!getenv("HB_FAST")) usleep(16000); return 1; } /* HB_FAST: as many frames as it can */
void hb_platform_shutdown(void) { hb_net_close(); fflush(stdout); _exit(0); }
int32_t hb_platform_id(void) { return HB_PLAT_VITA; }
int32_t hb_screen_width(void) { return 960; }
int32_t hb_screen_height(void) { return 544; }
float hb_screen_density(void) { return 0.9f; }
int32_t hb_screen_refresh_hz(void) { return 60; }
int64_t hb_time_uptime_ms(void) {
    struct timespec t;
    clock_gettime(CLOCK_MONOTONIC, &t);
    return (int64_t) t.tv_sec * 1000 + t.tv_nsec / 1000000;
}
const char* hb_fs_home_dir(void) { return env("HB_HOME", "/tmp/hbcheck"); }
int32_t hb_fs_home_dir_into(void* out, int32_t cap) { return copy(hb_fs_home_dir(), out, cap); }
int32_t hb_fs_asset_dir_into(void* out, int32_t cap) { return copy("/nowhere", out, cap); }
int32_t hb_fs_asset_size(const void* p) { (void) p; return -1; }
void hb_log_write(const char* s, int n) { fwrite(s, 1, (size_t) n, stdout); fflush(stdout); }
void hb_log_line(const void* s) {
    time_t t = time(NULL);
    char b[16];
    strftime(b, sizeof(b), "%H:%M:%S", localtime(&t));
    printf("%s %s\n", b, (const char*) s);
    fflush(stdout);
}
int32_t hb_check_script(void* out, int32_t cap) { return copy(env("HB_SCRIPT", ""), out, cap); }
float hb_font_measure(const void* t, float size, int32_t f, float ls, int32_t b) { (void) f; (void) ls; (void) b; return (float) strlen((const char*) t) * size * 0.5f; }
void hb_font_metrics(float size, int32_t f, int32_t b, void* out4) {
    (void) f; (void) b;
    float* m = (float*) out4;
    m[0] = -size * 0.9f; m[1] = size * 0.2f; m[2] = -size; m[3] = size * 0.25f;
}
int32_t hb_tex_create(int32_t w, int32_t h, int32_t t) { static int32_t n; (void) w; (void) h; (void) t; return ++n; }
int32_t hb_tex_create_rgba(int32_t w, int32_t h, const void* p) { (void) p; return hb_tex_create(w, h, 0); }
int32_t hb_gfx_save(void) { return 1; }

/* HTTPS through the curl program. Only public pages are asked for, unless HB_ACCOUNTS names a stand-in for the account
 * service (console/nettest/accounts.py): the real one is never signed in to from here. */
void hb_http_complete(int32_t slot, int32_t status, const char* body, int32_t len);
typedef struct Job { int32_t slot; char cmd[2400]; } Job;
static void* fetch(void* arg) {
    Job* j = (Job*) arg;
    char* body = (char*) calloc(1, 70000);
    FILE* f = popen(j->cmd, "r");
    int32_t n = f ? (int32_t) fread(body, 1, 69999, f) : 0;
    int ok = f && pclose(f) == 0 && n >= 3; /* the status code is the last thing it says */
    hb_http_complete(j->slot, ok ? atoi(body + n - 3) : -1, body, ok ? n - 3 : 0);
    free(body);
    free(j);
    return NULL;
}
void hb_http_platform_start(int32_t slot, const char* method, const char* url, const char* bearer, const char* json) {
    static const char real[] = "https://accounts.notaglitch.net";
    const char* standIn = env("HB_ACCOUNTS", "");
    int accounts = !strncmp(url, real, sizeof(real) - 1);
    if (accounts && *standIn) url += sizeof(real) - 1;
    else if (strcmp(method, "GET") || (bearer && *bearer) || json) { hb_http_complete(slot, -1, "", 0); return; }
    if (strchr(url, '\'') || (bearer && strchr(bearer, '\'')) || (json && strchr(json, '\''))) { hb_http_complete(slot, -1, "", 0); return; }
    Job* j = (Job*) calloc(1, sizeof(Job));
    j->slot = slot;
    snprintf(j->cmd, sizeof(j->cmd), "curl -sS -m 10 -w '%%{http_code}' -X %s %s%s%s %s%s%s '%s%s'", method,
             bearer && *bearer ? "-H 'Authorization: Bearer " : "", bearer ? bearer : "", bearer && *bearer ? "'" : "",
             json ? "-H 'Content-Type: application/json' -d '" : "", json ? json : "", json ? "'" : "",
             accounts ? standIn : "", url);
    pthread_t t;
    pthread_create(&t, NULL, fetch, j);
    pthread_detach(t);
}
