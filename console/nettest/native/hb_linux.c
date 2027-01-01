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
int32_t hb_platform_id(void) { /* its name or its number */
    static const char* const names[] = { "", "wii", "vita", "ios", "tvos", "xbox" };
    const char* p = env("HB_PLAT", "2");
    for (int i = 1; i < 6; i++) if (strcmp(p, names[i]) == 0) return i;
    return atoi(p);
}
float hb_screen_density(void) { return (float) atof(env("HB_DENSITY", "0.9")); }
int32_t hb_screen_refresh_hz(void) { return 60; }
int64_t hb_time_uptime_ms(void) {
    struct timespec t;
    clock_gettime(CLOCK_MONOTONIC, &t);
    return (int64_t) t.tv_sec * 1000 + t.tv_nsec / 1000000;
}
const char* hb_fs_home_dir(void) { return env("HB_HOME", "/tmp/hbcheck"); }
int32_t hb_fs_home_dir_into(void* out, int32_t cap) { return copy(hb_fs_home_dir(), out, cap); }
int32_t hb_fs_asset_dir_into(void* out, int32_t cap) { return copy("/nowhere", out, cap); }
static FILE* asset(const void* p) {
    char f[600];
    if (strncmp((const char*) p, "file:", 5) == 0) snprintf(f, sizeof(f), "%s", (const char*) p + 5); /* a whole path */
    else snprintf(f, sizeof(f), "%s/%s", env("HB_ASSETS", HB_ASSETS_DIR), (const char*) p);
    return fopen(f, "rb");
}
int32_t hb_fs_asset_size(const void* p) {
    FILE* f = asset(p);
    if (!f) return -1;
    fseek(f, 0, SEEK_END);
    long n = ftell(f);
    fclose(f);
    return (int32_t) n;
}
int32_t hb_fs_asset_exists(const void* p) { return hb_fs_asset_size(p) >= 0; }
int32_t hb_fs_read_asset_into(const void* p, void* out, int32_t cap) {
    FILE* f = asset(p);
    if (!f) return -1;
    int32_t n = (int32_t) fread(out, 1, (size_t) cap, f);
    fclose(f);
    return n;
}

/* what a script presses: a tap (0: x, y), a button (1: HB_BTN_...) or the left stick (2: x, y) */
static int32_t g_kind = -1, g_step;
static float g_a, g_b;
void hb_check_input(int32_t kind, float a, float b) { g_kind = kind; g_step = 0; g_a = a; g_b = b; }
void hb_input_poll(void) {
    hb_iq_clear();
    if (g_kind < 0) return;
    if (g_kind == 0) hb_iq_push(HB_EV_TOUCH, 0, g_step ? HB_MOTION_UP : HB_MOTION_DOWN, g_a, g_b);
    else if (g_kind == 1) hb_iq_push(HB_EV_PAD_BUTTON, 0, (int32_t) g_a, g_step ? 0.0f : 1.0f, 0.0f);
    else { hb_iq_push(HB_EV_PAD_AXIS, 0, HB_AXIS_LX, g_a, 0.0f); hb_iq_push(HB_EV_PAD_AXIS, 0, HB_AXIS_LY, g_b, 0.0f); g_step = 1; }
    if (g_step++) g_kind = -1;
}
void hb_log_write(const char* s, int n) { fwrite(s, 1, (size_t) n, stdout); fflush(stdout); }
void hb_log_line(const void* s) {
    time_t t = time(NULL);
    char b[16];
    strftime(b, sizeof(b), "%H:%M:%S", localtime(&t));
    printf("%s %s\n", b, (const char*) s);
    fflush(stdout);
}
int32_t hb_check_script(void* out, int32_t cap) { return copy(env("HB_SCRIPT", ""), out, cap); }

/* HTTPS through the curl program. Only public pages are asked for, unless HB_ACCOUNTS names a stand-in for the account
 * service (console/nettest/accounts.py) and HB_CLOUD one for cloud saves: the real ones are never signed in to from here. */
void hb_http_complete(int32_t slot, int32_t status, const char* body, int32_t len);
typedef struct Job { int32_t slot; char file[40]; char cmd[1400]; } Job;
static void* fetch(void* arg) {
    Job* j = (Job*) arg;
    size_t cap = 65536, len = 0, n;
    char* body = (char*) malloc(cap);
    FILE* f = popen(j->cmd, "r");
    while (f && body && (n = fread(body + len, 1, cap - len - 1, f)) > 0) {
        if ((len += n) + 1 == cap) body = (char*) realloc(body, cap *= 2);
    }
    if (body) body[len] = 0;
    int ok = f && pclose(f) == 0 && body && len >= 3; /* the status code is the last thing it says */
    hb_http_complete(j->slot, ok ? atoi(body + len - 3) : -1, body, ok ? (int32_t) len - 3 : 0);
    if (j->file[0]) unlink(j->file);
    free(body);
    free(j);
    return NULL;
}
void hb_http_platform_start(int32_t slot, const char* method, const char* url, const char* bearer, const char* json) {
    static const struct { const char *real, *env; } services[] = {{"https://accounts.notaglitch.net", "HB_ACCOUNTS"}, {"https://solarsim.fun/api/cloud-saves", "HB_CLOUD"}};
    const char* standIn = "";
    for (int i = 0; i < 2; i++) {
        size_t n = strlen(services[i].real);
        if (strncmp(url, services[i].real, n) || !*env(services[i].env, "")) continue;
        standIn = env(services[i].env, "");
        url += n;
    }
    if (!*standIn && (strcmp(method, "GET") || (bearer && *bearer) || json)) { hb_http_complete(slot, -1, "", 0); return; }
    if (strchr(url, '\'') || (bearer && strchr(bearer, '\''))) { hb_http_complete(slot, -1, "", 0); return; }
    Job* j = (Job*) calloc(1, sizeof(Job));
    j->slot = slot;
    if (json) { /* a whole galaxy is too long for a command */
        strcpy(j->file, "/tmp/hb_body_XXXXXX");
        int d = mkstemp(j->file);
        FILE* f = d < 0 ? NULL : fdopen(d, "w");
        if (!f) { free(j); hb_http_complete(slot, -1, "", 0); return; }
        fputs(json, f);
        fclose(f);
    }
    snprintf(j->cmd, sizeof(j->cmd), "curl -sS -m 30 -w '%%{http_code}' -X %s %s%s%s %s '%s%s' %s%s", method,
             bearer && *bearer ? "-H 'Authorization: Bearer " : "", bearer ? bearer : "", bearer && *bearer ? "'" : "",
             json ? "-H 'Content-Type: application/json' --data-binary @-" : "", standIn, url, json ? "< " : "< /dev/null", j->file);
    pthread_t t;
    pthread_create(&t, NULL, fetch, j);
    pthread_detach(t);
}

/* No sound here, but what the game asks for is opened and looked at. HB_AUDIO=1 says so */
static int32_t sound_there(const char* what, const char* name) {
    int32_t n = hb_fs_asset_size(name);
    char head[4] = {0};
    if (n > 4) { uint8_t* all = malloc((size_t) n); if (all && hb_fs_read_asset_into(name, all, n) == n) memcpy(head, all, 4); free(all); }
    int32_t ok = memcmp(head, "OggS", 4) == 0;
    if (getenv("HB_AUDIO")) fprintf(stderr, "%s %s: %s\n", what, name, ok ? "OK" : "NOT THERE");
    return ok;
}
static int32_t g_sounds;
int32_t hb_audio_sfx_load(const void* name) { return sound_there("sound", (const char*) name) ? ++g_sounds : 0; }
void hb_audio_sfx_unload(int32_t id) { if (getenv("HB_AUDIO")) fprintf(stderr, "unload sound %d\n", id); }
void hb_audio_sfx_play(int32_t id, float l, float r) { if (getenv("HB_AUDIO")) fprintf(stderr, "play sound %d %.2f %.2f\n", id, l, r); }
void hb_audio_music_play(const void* name, float vol, int32_t loop) { (void) vol; (void) loop; sound_there("music", (const char*) name); }

/* HB_SAFE=left,top,right,bottom in pixels: what an iPhone or a television covers */
void hb_screen_safe_insets(void* out4) {
    float* o = out4;
    o[0] = o[1] = o[2] = o[3] = 0;
    const char* e = getenv("HB_SAFE");
    if (e) sscanf(e, "%f,%f,%f,%f", o, o + 1, o + 2, o + 3);
}
