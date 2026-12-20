/*
 * PlayStation Vita platform layer (VitaSDK).
 * - Clocks: 444 MHz ARM / 222 MHz GPU / 222 MHz Bus (safe standard homebrew performance)
 * - Saves/prefs in ux0:data/SolarSimCiv/, assets bundled in app0:assets/
 * - Native SceImeDialog keyboard + no web browser (manual phone share link for Benchmark!)
 */
#include "hb_hal.h"
#include <psp2/kernel/processmgr.h>
#include <psp2/kernel/clib.h>
#include <psp2/io/fcntl.h>
#include <psp2/io/stat.h>
#include <psp2/power.h>
#include <psp2/sysmodule.h>
#include <psp2/kernel/threadmgr.h>
#include <psp2/kernel/sysmem.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>

void vita_gfx_init(void);
void vita_gfx_shutdown(void);
void vita_input_init(void);
void vita_audio_shutdown(void);

static volatile int32_t g_exit = 0;
static uint64_t g_start_us = 0;
static volatile int32_t g_pause = 0;

/* told when the player presses the PS button, lets it sleep or the battery runs out: the game saves */
static int on_power(int id, int count, int what, void* common) {
    (void) id; (void) count; (void) common;
    if (what & (SCE_POWER_CB_SYSTEM_SUSPEND | SCE_POWER_CB_THERMAL_SUSPEND | SCE_POWER_CB_LOW_BATTERY_SUSPEND | SCE_POWER_CB_UNK_0x100000)) g_pause = 1;
    return 0;
}
static int power_thread(SceSize args, void* argp) {
    (void) args; (void) argp;
    int cb = sceKernelCreateCallback("hb_power", 0, on_power, NULL);
    if (cb >= 0) scePowerRegisterCallback(cb);
    while (!g_exit) sceKernelDelayThreadCB(500000);
    return sceKernelExitDeleteThread(0);
}

void hb_platform_init(void) {
    scePowerSetArmClockFrequency(444);
    scePowerSetBusClockFrequency(222);
    scePowerSetGpuClockFrequency(222);
    scePowerSetGpuXbarClockFrequency(166);

    sceIoMkdir("ux0:data/SolarSimCiv", 0777);
    sceIoMkdir("ux0:data/SolarSimCiv/prefs", 0777);
    sceIoMkdir("ux0:data/SolarSimCiv/saves", 0777);
    sceIoMkdir("ux0:data/SolarSimCiv/benchmarks", 0777);

    sceSysmoduleLoadModule(SCE_SYSMODULE_NET);
    sceSysmoduleLoadModule(SCE_SYSMODULE_HTTP);
    sceSysmoduleLoadModule(SCE_SYSMODULE_SSL);

    g_start_us = sceKernelGetProcessTimeWide();
    SceUID th = sceKernelCreateThread("hb_power", power_thread, 0x10000100, 0x1000, 0, 0, NULL);
    if (th >= 0) sceKernelStartThread(th, 0, NULL);
    vita_gfx_init();
    vita_input_init();
    sceClibPrintf("[SolarSim-Vita] Initialized 960x544\n");
}

int32_t hb_platform_poll_frame(void) {
    static int frames;
    if (++frames % 600 == 0) sceKernelPowerTick(SCE_KERNEL_POWER_TICK_DISABLE_AUTO_SUSPEND); /* watching a galaxy isn't being away */
    return g_exit ? 0 : 1;
}

void hb_platform_shutdown(void) {
    hb_net_close();
    vita_audio_shutdown();
    vita_gfx_shutdown();
    sceKernelExitProcess(0);
}

int32_t hb_platform_id(void) { return HB_PLAT_VITA; }
int32_t hb_screen_width(void) { return 960; }
int32_t hb_screen_height(void) { return 544; }
float hb_screen_density(void) { return 0.90f; }
int32_t hb_screen_refresh_hz(void) { return 60; }
int32_t hb_platform_consume_pause_request(void) {
    int32_t p = g_pause;
    if (p) g_pause = 0;
    return p;
}
void hb_screen_safe_insets(void* out4) { /* a PS TV is on a television, whose edges may be hidden */
    int tv = sceKernelGetModel() == SCE_KERNEL_MODEL_VITATV;
    float* f = (float*) out4;
    if (!f) return;
    f[0] = f[2] = tv ? 34.0f : 0.0f;
    f[1] = f[3] = tv ? 19.0f : 0.0f;
}
int32_t hb_has_browser(void) { return 0; }
int32_t hb_has_native_ime(void) { return 1; }
int64_t hb_time_uptime_ms(void) { return (int64_t) ((sceKernelGetProcessTimeWide() - g_start_us) / 1000ULL); }
int32_t hb_exit_requested(void) { return g_exit; }
void hb_request_exit(void) { g_exit = 1; }
int32_t hb_open_url(const void* url) { (void) url; return 0; }

const char* hb_fs_home_dir(void) { return "ux0:data/SolarSimCiv"; }

static int32_t copy_cstr(const char* s, void* out, int32_t cap) {
    if (!s || !out || cap <= 0) return 0;
    int32_t n = (int32_t) strlen(s);
    if (n > cap) n = cap;
    memcpy(out, s, (size_t) n);
    return n;
}

int32_t hb_fs_home_dir_into(void* out, int32_t cap) { return copy_cstr("ux0:data/SolarSimCiv", out, cap); }
int32_t hb_fs_asset_dir_into(void* out, int32_t cap) { return copy_cstr("app0:assets", out, cap); }

int32_t hb_device_info(void* out, int32_t cap) {
    char buf[512];
    int n = snprintf(buf, sizeof(buf),
        "Device: PlayStation Vita\n"
        "CPU: Quad-core ARM Cortex-A9 (444 MHz)\n"
        "CPU cores: 3\n"
        "GPU: PowerVR SGX543MP4+ (222 MHz)\n"
        "Memory: 512 MB LPDDR2 + 128 MB VRAM\n"
        "System: PS Vita Homebrew (VitaSDK / vita2d / TeaVM C)\n"
        "Display: 960x544\n"
        "Refresh rate: 60 Hz");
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
        sceClibPrintf("%s", tmp);
        utf8 += n;
        len -= n;
    }
}

void hb_log_line(const void* msg) {
    if (msg) sceClibPrintf("%s\n", (const char*) msg);
}

static void asset_full_path(const char* path, char* out, size_t cap) {
    snprintf(out, cap, "app0:assets/%s", path ? path : "");
}

int32_t hb_fs_file_size(const char* fullPath) {
    SceIoStat st;
    if (!fullPath || sceIoGetstat(fullPath, &st) < 0) return -1;
    return (int32_t) st.st_size;
}

int32_t hb_fs_copy_file(const char* fullPath, uint8_t* out, int32_t cap) {
    SceUID fd = sceIoOpen(fullPath, SCE_O_RDONLY, 0);
    if (fd < 0) return -1;
    int got = sceIoRead(fd, out, (SceSize) cap);
    sceIoClose(fd);
    return got;
}

int32_t hb_fs_asset_exists(const void* path) {
    char full[256];
    asset_full_path((const char*) path, full, sizeof(full));
    return hb_fs_file_size(full) >= 0 ? 1 : 0;
}

int32_t hb_fs_asset_size(const void* path) {
    char full[256];
    asset_full_path((const char*) path, full, sizeof(full));
    return hb_fs_file_size(full);
}

int32_t hb_fs_read_asset_into(const void* path, void* out, int32_t cap) {
    char full[256];
    asset_full_path((const char*) path, full, sizeof(full));
    return hb_fs_copy_file(full, (uint8_t*) out, cap);
}
