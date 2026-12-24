/*
 * Nintendo Wii platform implementation:
 *   - VIDEO_Init, fatInitDefault (SD card), SYS reset/power auto-save callbacks
 *   - Aspect ratio detection (16:9 -> logical 854x480, 4:3 -> logical 640x480)
 *   - Embedded fallback fonts (SSTTypwRg.TTF / SSTTypwBd.TTF) + SD asset loading
 *   - Hardware specs for Benchmark upload (no web browser -> manual phone link!)
 */
#include "hb_hal.h"
#include "wii_log.h"
#include <gccore.h>
#include <fat.h>
#include <ogc/lwp_watchdog.h>
#include <ogc/system.h>
#include <ogc/conf.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <sys/stat.h>

extern const uint8_t SSTTypwRg_TTF[];
extern const uint32_t SSTTypwRg_TTF_size;
extern const uint8_t SSTTypwBd_TTF[];
extern const uint32_t SSTTypwBd_TTF_size;

void wii_net_boot(void);
void wii_gfx_init(void);
void wii_gfx_shutdown(void);
int32_t wii_gfx_refresh_hz(void);
void wii_input_init(int32_t w, int32_t h);
void wii_audio_shutdown(void);

static volatile int32_t g_exit = 0;
static int32_t g_fat_ok = 0;
static char g_home_dir[128] = "sd:/apps/solarsimciv";
static char g_asset_dir[160] = "sd:/apps/solarsimciv/assets";
static int32_t g_w = 640, g_h = 480;
static float g_dp = 0.72f;
static uint64_t g_start_ticks = 0;

static int path_exists(const char* p) {
    struct stat st;
    return p && stat(p, &st) == 0;
}

static void on_reset(u32 irq, void* ctx) { (void) irq; (void) ctx; g_exit = 1; }
static void on_power(void) { g_exit = 1; }

void hb_platform_init(void) {
    g_start_ticks = gettime();
    SYS_SetResetCallback(on_reset);
    SYS_SetPowerCallback(on_power);
    wii_log_screen_init();
    wii_log("getting the SD card ready");
    g_fat_ok = fatInitDefault() ? 1 : 0;
    wii_log("SD card or USB drive: %s", g_fat_ok ? "ready" : "NOT FOUND");
    if (g_fat_ok) {
        const char* dev = "sd:";
        if ((!path_exists("sd:/apps/solarsimciv/assets") && path_exists("usb:/apps/solarsimciv/assets")) ||
            (!path_exists("sd:/apps/solarsimciv") && path_exists("usb:/apps/solarsimciv")) ||
            (!path_exists("sd:/") && path_exists("usb:/"))) {
            dev = "usb:";
        }
        snprintf(g_home_dir, sizeof(g_home_dir), "%s/apps/solarsimciv", dev);
        snprintf(g_asset_dir, sizeof(g_asset_dir), "%s/apps/solarsimciv/assets", dev);
        char dir[192];
        snprintf(dir, sizeof(dir), "%s/apps", dev);
        mkdir(dir, 0777);
        mkdir(g_home_dir, 0777);
        wii_log_file_init(g_home_dir);
        snprintf(dir, sizeof(dir), "%s/prefs", g_home_dir);
        mkdir(dir, 0777);
        snprintf(dir, sizeof(dir), "%s/saves", g_home_dir);
        mkdir(dir, 0777);
        snprintf(dir, sizeof(dir), "%s/benchmarks", g_home_dir);
        mkdir(dir, 0777);
    }
    wii_log("folders ready");
    int isWide = (CONF_GetAspectRatio() == CONF_ASPECT_16_9);
    g_w = isWide ? 854 : 640;
    g_h = 480;
    g_dp = isWide ? 0.72f : 0.68f;
    wii_net_boot();
    wii_log("network lock ready, starting graphics");
    wii_gfx_init();
    wii_log("graphics ready, starting controllers");
    wii_input_init(g_w, g_h);
    wii_log("controllers ready, starting the game: %dx%d (wide=%d, fat=%d, home=%s)", g_w, g_h, isWide, g_fat_ok, g_home_dir);
}

int32_t hb_platform_poll_frame(void) {
    return g_exit ? 0 : 1;
}

void hb_platform_shutdown(void) {
    hb_net_close();
    wii_audio_shutdown();
    wii_gfx_shutdown();
    wii_log("closed normally");
    wii_log_close();
    exit(0);
}

int32_t hb_platform_id(void) { return HB_PLAT_WII; }
int32_t hb_screen_width(void) { return g_w; }
int32_t hb_screen_height(void) { return g_h; }
float hb_screen_density(void) { return g_dp; }
int32_t hb_screen_refresh_hz(void) { return wii_gfx_refresh_hz(); }
void hb_screen_safe_insets(void* out4) { /* many a television hides the edges of the picture */
    float* f = (float*) out4;
    if (!f) return;
    f[0] = f[2] = (float) g_w * 0.035f;
    f[1] = f[3] = (float) g_h * 0.035f;
}
int32_t hb_platform_consume_pause_request(void) { return 0; } /* it never sleeps with the game open; Reset and Power end the game, which saves */
int32_t hb_has_browser(void) { return 0; }
int32_t hb_has_native_ime(void) { return 0; }
int64_t hb_time_uptime_ms(void) { return (int64_t) ticks_to_millisecs(gettime() - g_start_ticks); }
int32_t hb_exit_requested(void) { return g_exit; }
void hb_request_exit(void) { g_exit = 1; }
int32_t hb_open_url(const void* url) { (void) url; return 0; }

const char* hb_fs_home_dir(void) { return g_home_dir; }
const char* wii_fs_asset_dir(void) { return g_asset_dir; }

static int32_t copy_cstr(const char* s, void* out, int32_t cap) {
    if (!s || !out || cap <= 0) return 0;
    int32_t n = (int32_t) strlen(s);
    if (n > cap) n = cap;
    memcpy(out, s, (size_t) n);
    return n;
}

int32_t hb_fs_home_dir_into(void* out, int32_t cap) { return copy_cstr(g_home_dir, out, cap); }
int32_t hb_fs_asset_dir_into(void* out, int32_t cap) { return copy_cstr(g_asset_dir, out, cap); }

int32_t hb_device_info(void* out, int32_t cap) {
    char buf[512];
    int n = snprintf(buf, sizeof(buf),
        "Device: Nintendo Wii\n"
        "CPU: PowerPC 750CL Broadway 729 MHz\n"
        "CPU cores: 1\n"
        "GPU: ATI Hollywood GX\n"
        "Memory: 88 MB (24 MB MEM1 + 64 MB MEM2)\n"
        "System: Wii Homebrew (libogc / TeaVM C)\n"
        "Display: %dx%d\n"
        "Refresh rate: %d Hz",
        g_w, g_h, (int) hb_screen_refresh_hz());
    if (n < 0) return 0;
    if (n > cap) n = cap;
    memcpy(out, buf, (size_t) n);
    return n;
}

void hb_log_write(const char* utf8, int len) {
    if (!utf8 || len <= 0) return;
    char tmp[256];
    while (len > 0) {
        int n = len > 255 ? 255 : len;
        memcpy(tmp, utf8, (size_t) n);
        tmp[n] = '\0';
        SYS_Report("%s", tmp);
        wii_log_write(tmp, n);
        utf8 += n;
        len -= n;
    }
}

void hb_log_line(const void* msg) {
    if (!msg) return;
    SYS_Report("%s\n", (const char*) msg);
    wii_log("%s", (const char*) msg);
}

static int32_t find_embedded(const char* path, const uint8_t** outPtr) {
    if (!path) return -1;
    if (strcmp(path, "fonts/SSTTypwRg.TTF") == 0) { *outPtr = SSTTypwRg_TTF; return (int32_t) SSTTypwRg_TTF_size; }
    if (strcmp(path, "fonts/SSTTypwBd.TTF") == 0) { *outPtr = SSTTypwBd_TTF; return (int32_t) SSTTypwBd_TTF_size; }
    return -1;
}

static void asset_full_path(const char* path, char* out, size_t cap) {
    snprintf(out, cap, "%s/%s", g_asset_dir, path ? path : "");
}

int32_t hb_fs_file_size(const char* fullPath) {
    struct stat st;
    if (!fullPath || stat(fullPath, &st) != 0) return -1;
    return (int32_t) st.st_size;
}

int32_t hb_fs_copy_file(const char* fullPath, uint8_t* out, int32_t cap) {
    FILE* f = fopen(fullPath, "rb");
    if (!f) return -1;
    size_t got = fread(out, 1, (size_t) cap, f);
    fclose(f);
    wii_log("read %s: %d of %d bytes", fullPath, (int) got, (int) cap);
    return (int32_t) got;
}

int32_t hb_fs_asset_exists(const void* path) {
    const char* p = (const char*) path;
    if (!p) return 0;
    const uint8_t* emb = NULL;
    if (find_embedded(p, &emb) >= 0) return 1;
    if (!g_fat_ok) return 0;
    char full[256];
    asset_full_path(p, full, sizeof(full));
    return hb_fs_file_size(full) >= 0 ? 1 : 0;
}

int32_t hb_fs_asset_size(const void* path) {
    const char* p = (const char*) path;
    if (!p) return -1;
    if (g_fat_ok) {
        char full[256];
        asset_full_path(p, full, sizeof(full));
        int32_t sz = hb_fs_file_size(full);
        if (sz >= 0) return sz;
    }
    const uint8_t* emb = NULL;
    return find_embedded(p, &emb);
}

int32_t hb_fs_read_asset_into(const void* path, void* out, int32_t cap) {
    const char* p = (const char*) path;
    if (!p || !out || cap <= 0) return -1;
    if (g_fat_ok) {
        char full[256];
        asset_full_path(p, full, sizeof(full));
        int32_t got = hb_fs_copy_file(full, (uint8_t*) out, cap);
        if (got >= 0) return got;
    }
    const uint8_t* emb = NULL;
    int32_t esz = find_embedded(p, &emb);
    if (esz >= 0) {
        int32_t n = esz > cap ? cap : esz;
        memcpy(out, emb, (size_t) n);
        return n;
    }
    return -1;
}
