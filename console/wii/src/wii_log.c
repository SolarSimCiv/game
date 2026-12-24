/*
 * Nintendo Wii: wii-log.txt next to boot.dol, kept complete up to a crash or a freeze.
 *   - each line is written and flushed to the card at once (once the game runs: at most once a second)
 *   - what the game prints itself (stdout, stderr) goes in too
 *   - a crash writes down where it happened; a watchdog does the same when no picture is finished for a while
 *   - Reset or Power still ends a frozen game, so the card isn't cut off while it is being written
 * The addresses can be looked up with powerpc-eabi-addr2line -e solarsimciv.elf
 */
#include "wii_log.h"
#include <gccore.h>
#include <fat.h>
#include <malloc.h>
#include <ogc/libversion.h>
#include <ogc/lwp_watchdog.h>
#include <ogc/mutex.h>
#include <stdarg.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <sys/iosupport.h>
#include <tuxedo/ppc/exception.h>
#include <tuxedo/thread.h>
#include <unistd.h>

#define EARLY 4096
#define STUCK_SECONDS 8
#define MAX_LOG (2 * 1024 * 1024)

int32_t hb_exit_requested(void);

static FILE* g_file;
static char g_early[EARLY]; /* lines from before the card was ready */
static int g_early_len;
static long g_size;
static mutex_t g_lock = LWP_MUTEX_NULL;
static u64 g_start;
static const devoptab_t* g_console; /* where text went before: the television */
static KThread* g_main;
static volatile u32 g_frames, g_beat;
static volatile const char* g_step = "starting";
static volatile int g_screen = 1, g_dirty, g_crashed;
static PPCContext g_crash_ctx;
static unsigned g_crash_id;
static u8 g_crash_stack[16384] __attribute__((aligned(32)));

static void to_card(void) {
    if (!g_file) return;
    fflush(g_file);
    fsync(fileno(g_file));
    g_dirty = 0;
}

static void put(const char* s, int len) {
    if (len <= 0) return;
    if (g_lock != LWP_MUTEX_NULL) LWP_MutexLock(g_lock);
    if (g_file) {
        if (g_size < MAX_LOG) {
            g_size += (long) fwrite(s, 1, (size_t) len, g_file);
            g_dirty = 1;
            if (g_frames < 5 || g_crashed) to_card(); /* later on the watchdog does it */
        }
    } else {
        int n = len > EARLY - g_early_len ? EARLY - g_early_len : len;
        memcpy(g_early + g_early_len, s, (size_t) n);
        g_early_len += n;
    }
    if (g_screen && g_console && g_console->write_r) g_console->write_r(_REENT, NULL, s, (size_t) len);
    if (g_lock != LWP_MUTEX_NULL) LWP_MutexUnlock(g_lock);
}

void wii_log_write(const char* s, int len) { put(s, len); }

void wii_log(const char* fmt, ...) {
    char line[400];
    u32 ms = (u32) ticks_to_millisecs(gettime() - g_start);
    int n = snprintf(line, sizeof(line), "%4u.%03u ", (unsigned) (ms / 1000), (unsigned) (ms % 1000));
    va_list ap;
    va_start(ap, fmt);
    int m = vsnprintf(line + n, sizeof(line) - (size_t) n - 1, fmt, ap);
    va_end(ap);
    if (m < 0) return;
    n += m;
    if (n > (int) sizeof(line) - 2) n = (int) sizeof(line) - 2;
    line[n++] = '\n';
    put(line, n);
}

static ssize_t text_write(struct _reent* r, void* fd, const char* s, size_t len) {
    (void) r; (void) fd;
    put(s, (int) len);
    return (ssize_t) len;
}
static devoptab_t g_text = { .name = "log", .write_r = text_write };

static void where(const char* what, const PPCContext* c) {
    wii_log("%s: pc=%08x lr=%08x sp=%08x", what, (unsigned) c->pc, (unsigned) c->lr, (unsigned) c->gpr[1]);
    char line[260];
    int n = 0;
    u32 sp = c->gpr[1];
    for (int i = 0; i < 24; i++) {
        if ((sp & 3) || !((sp >= 0x80003000u && sp < 0x81800000u) || (sp >= 0x90000000u && sp < 0x94000000u))) break;
        u32 next = ((u32*) sp)[0], ret = 0;
        if (next <= sp || (next & 3) || !((next >= 0x80003000u && next < 0x81800000u) || (next >= 0x90000000u && next < 0x94000000u))) break;
        ret = ((u32*) next)[1];
        n += snprintf(line + n, sizeof(line) - (size_t) n, " %08x", (unsigned) ret);
        sp = next;
    }
    wii_log("  called from:%s", n ? line : " unknown");
}

static void memory(void) {
    struct mallinfo m = mallinfo();
    wii_log("memory: MEM1 %u KB and MEM2 %u KB never used, %u KB allocated, %u KB free in between", (unsigned) (SYS_GetArena1Size() / 1024),
            (unsigned) (SYS_GetArena2Size() / 1024), (unsigned) (m.uordblks / 1024), (unsigned) (m.fordblks / 1024));
}

static int is_ram(const void* p) {
    u32 a = (u32) p;
    return !(a & 3) && ((a >= 0x80003000u && a < 0x81800000u) || (a >= 0x90000000u && a < 0x94000000u));
}
/* every thread below the watchdog, most urgent first; a "running" one above the game keeps the game from its turn */
static void threads(void) {
    static const char* const state[] = { "new", "finished", "running", "waiting", "waiting for a lock" };
    KThread* t = KThreadGetSelf()->next;
    for (int i = 0; i < 16 && is_ram(t); i++, t = t->next) {
        char name[96];
        snprintf(name, sizeof(name), "thread %08x%s, rank %u, %s%s", (unsigned) (u32) t, t == g_main ? " (the game)" : "", (unsigned) t->prio,
                 t->state < 5 ? state[t->state] : "?", t->suspend ? ", suspended" : "");
        where(name, &t->ctx);
    }
}

static u32 g_fifo_at, g_fifo_size;
void wii_log_fifo(void* base, int size) {
    g_fifo_at = (u32) base;
    g_fifo_size = (u32) size;
    wii_log("graphics queue: %u KB at %08x", (unsigned) size / 1024, (unsigned) g_fifo_at);
}
void wii_log_bad_shapes(int corners) {
    static int told;
    if (told++ < 10) wii_log("left out a shape with %d impossible corners (frame %u)", corners, (unsigned) g_frames + 1);
}
/* the commands around the one the chip is reading */
static void chip_queue(void) {
    volatile u16* cp = (volatile u16*) 0xCC000000;
    u32 rd = (u32) cp[29] << 16 | cp[28], wt = (u32) cp[27] << 16 | cp[26], base = g_fifo_at & 0x3fffffffu;
    wii_log("chip queue: reading at %08x, written to %08x, status %04x", (unsigned) rd, (unsigned) wt, (unsigned) cp[0]);
    if (rd < base || rd >= base + g_fifo_size) return;
    u32 from = (rd - base) & ~31u;
    for (int i = -10; i < 6; i++) {
        u32 at = (from + g_fifo_size + (u32) (i * 32)) % g_fifo_size;
        volatile u32* w = (volatile u32*) ((g_fifo_at | 0x40000000u) + at);
        wii_log(" %c%05x %08x %08x %08x %08x %08x %08x %08x %08x", i == 0 ? '>' : ' ', (unsigned) at, (unsigned) w[0], (unsigned) w[1], (unsigned) w[2],
                (unsigned) w[3], (unsigned) w[4], (unsigned) w[5], (unsigned) w[6], (unsigned) w[7]);
    }
}

static void leave(void) {
    wii_log("leaving because Reset or Power was pressed");
    wii_log_close();
    SYS_ResetSystem(SYS_RETURNTOMENU, 0, 0);
}

/* runs on the crashed thread, with a fresh stack and interrupts on again, so the card can be written */
static void after_crash(void) {
    g_screen = 1;
    wii_log("*** CRASH: exception %u after %u frames, during: %s", g_crash_id, (unsigned) g_frames, (const char*) g_step);
    where("crashed at", &g_crash_ctx);
    for (int i = 0; i < 32; i += 8)
        wii_log("  r%02d %08x %08x %08x %08x %08x %08x %08x %08x", i, (unsigned) g_crash_ctx.gpr[i], (unsigned) g_crash_ctx.gpr[i + 1],
                (unsigned) g_crash_ctx.gpr[i + 2], (unsigned) g_crash_ctx.gpr[i + 3], (unsigned) g_crash_ctx.gpr[i + 4],
                (unsigned) g_crash_ctx.gpr[i + 5], (unsigned) g_crash_ctx.gpr[i + 6], (unsigned) g_crash_ctx.gpr[i + 7]);
    memory();
    wii_log("Saved to wii-log.txt. Press Reset on the Wii to leave.");
    for (;;) {
        if (hb_exit_requested()) leave();
        usleep(100000);
    }
}

static void on_crash(unsigned id, PPCContext* ctx) {
    if (g_crashed) for (;;) {} /* crashed again while writing it down */
    g_crashed = 1;
    g_crash_id = id;
    g_crash_ctx = *ctx;
    u32 sp = (u32) (g_crash_stack + sizeof(g_crash_stack) - 64);
    u32 msr = PPCMfmsr() | 0xB032; /* interrupts, floating point, machine check, address translation, recoverable */
    __asm__ volatile("mtsrr0 %0\n mtsrr1 %1\n mr 1,%2\n li 0,0\n stw 0,0(1)\n rfi\n" : : "r"((u32) after_crash), "r"(msr), "r"(sp) : "r0", "memory");
    __builtin_unreachable();
}

static void* watchdog(void* arg) {
    (void) arg;
    u32 last = 0, still = 0, told = 0, leaving = 0;
    for (;;) {
        sleep(1);
        g_beat++;
        if (g_crashed) continue;
        u32 now = g_frames;
        still = now == last ? still + 1 : 0;
        if (now != last) told = 0;
        last = now;
        if (g_dirty) {
            LWP_MutexLock(g_lock);
            to_card();
            LWP_MutexUnlock(g_lock);
        }
        if (still >= STUCK_SECONDS && still % STUCK_SECONDS == 0 && told < 5) {
            told++;
            wii_log("*** NOT RESPONDING for %u s after %u frames, during: %s", (unsigned) still, (unsigned) now, (const char*) g_step);
            where("the game is at", &g_main->ctx);
            threads();
            {
                u8 over, under, readIdle, cmdIdle, brk;
                GX_GetGPStatus(&over, &under, &readIdle, &cmdIdle, &brk);
                wii_log("graphics chip: queue %s, reading %s, commands %s, queue filled up %u times", over ? "FULL" : under ? "nearly empty" : "part full",
                        readIdle ? "idle" : "busy", cmdIdle ? "idle" : "BUSY", (unsigned) GX_GetOverflowCount());
                if (told <= 2) chip_queue();
            }
            memory();
        } else if (now && g_beat % 30 == 0) {
            wii_log("running: %u frames", (unsigned) now);
            memory();
        }
        leaving = hb_exit_requested() && still >= 2 ? leaving + 1 : 0;
        if (leaving >= 2) leave();
    }
    return NULL;
}

static void at_exit(void) { wii_log("the program ended by itself"); wii_log_close(); }

void wii_log_screen_init(void) {
    g_start = gettime();
    g_main = KThreadGetSelf();
    VIDEO_Init();
    GXRModeObj* mode = VIDEO_GetPreferredMode(NULL);
    void* xfb = MEM_K0_TO_K1(SYS_AllocateFramebuffer(mode));
    VIDEO_ClearFrameBuffer(mode, xfb, COLOR_BLACK);
    CON_Init(xfb, 32, 32, mode->fbWidth - 64, mode->xfbHeight - 64, mode->fbWidth * VI_DISPLAY_PIX_SZ);
    VIDEO_Configure(mode);
    VIDEO_SetNextFramebuffer(xfb);
    VIDEO_SetBlack(FALSE);
    VIDEO_Flush();
    VIDEO_WaitVSync();
    if (mode->viTVMode & VI_NON_INTERLACE) VIDEO_WaitVSync();
    LWP_MutexInit(&g_lock, true);
    g_console = devoptab_list[STD_OUT];
    devoptab_list[STD_OUT] = &g_text;
    devoptab_list[STD_ERR] = &g_text;
    setvbuf(stdout, NULL, _IOLBF, 512);
    setvbuf(stderr, NULL, _IONBF, 0);
    PPCExcptCurPanicFn = on_crash;
    wii_log("SolarSim Civ " WII_LOG_VERSION);
    wii_log("television: mode %u, %ux%u, %u lines", (unsigned) mode->viTVMode, (unsigned) mode->fbWidth, (unsigned) mode->efbHeight, (unsigned) mode->xfbHeight);
    wii_log("IOS %d revision %d, " _V_STRING, (int) IOS_GetVersion(), (int) IOS_GetRevision());
    memory();
    lwp_t t;
    if (LWP_CreateThread(&t, watchdog, NULL, NULL, 32768, 100) < 0) wii_log("no watchdog");
}

void wii_log_file_init(const char* home) {
    char path[192], old[192];
    snprintf(path, sizeof(path), "%s/wii-log.txt", home);
    snprintf(old, sizeof(old), "%s/wii-log-old.txt", home);
    remove(old);
    rename(path, old);
    FILE* f = fopen(path, "wb");
    if (!f) { wii_log("can't write %s", path); return; }
    LWP_MutexLock(g_lock);
    g_file = f;
    g_size = (long) fwrite(g_early, 1, (size_t) g_early_len, f);
    to_card();
    LWP_MutexUnlock(g_lock);
    atexit(at_exit);
    wii_log("logging to %s", path);
}

void wii_log_frame_begin(void) { wii_log_frame_step("drawing"); }
void wii_log_frame_step(const char* step) {
    g_step = step;
    if (g_frames < 3) wii_log("frame %u: %s", (unsigned) g_frames + 1, step);
}
void wii_log_frame_done(void) {
    g_step = "between pictures";
    if (g_frames < 3) wii_log("frame %u: shown", (unsigned) g_frames + 1);
    g_screen = 0;
    if (++g_frames == 3) { wii_log("three pictures shown, the game is running"); memory(); }
}
int wii_log_on_screen(void) { return g_screen; }

void wii_log_close(void) {
    if (g_lock == LWP_MUTEX_NULL) return;
    LWP_MutexLock(g_lock);
    if (g_file) { to_card(); fclose(g_file); g_file = NULL; }
    LWP_MutexUnlock(g_lock);
}
