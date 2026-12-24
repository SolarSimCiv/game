/*
 * Apple iOS / iPadOS / tvOS Platform Layer (Objective-C + UIKit + MetalKit).
 * TeaVM main() runs on a dedicated game pthread synchronized with MTKViewDelegate vsync.
 *   - iOS / iPadOS: HB_PLAT_IOS, hb_has_browser() = 1 (opens Safari for Benchmark & NAG /link),
 *     saves in Documents/SolarSimCiv/
 *   - tvOS:         HB_PLAT_TVOS, hb_has_browser() = 0 (shows phone link for Benchmark & NAG /link),
 *     saves in Library/Caches/SolarSimCiv/
 */
#import <UIKit/UIKit.h>
#import <Metal/Metal.h>
#import <MetalKit/MetalKit.h>
#import <TargetConditionals.h>
#import <sys/utsname.h>
#import <pthread.h>
#include "hb_hal.h"
#include "hb_remote.h"
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <mach/mach_time.h>
#include <stdatomic.h>

extern int teavm_main_entry(int argc, char** argv);
extern void apple_gfx_init(MTKView* view);
extern void apple_input_attach(UIView* view);
extern void apple_input_touches(int32_t n, const int64_t* ids, const float* xs, const float* ys, int32_t cancelled);
extern void apple_input_push_key(int32_t androidKeyCode, int32_t down);
extern void apple_input_remote(uint32_t button, int32_t down);
extern void apple_input_remote_touch(float x, float y);
extern void apple_audio_shutdown(void);
extern void apple_audio_set_interrupted(int paused);

static volatile int32_t g_exit = 0;
static volatile int32_t g_pause_requested = 0;
static volatile int32_t g_refresh_hz = 60;
static volatile int32_t g_w = 1280, g_h = 720;
static volatile float g_dp = 1.0f;
static volatile float g_safe_insets[4] = { 0, 0, 0, 0 };
static char g_home_dir[1024];
static char g_asset_dir[1024];
static uint64_t g_start_ns = 0;
static mach_timebase_info_data_t g_tb;
static dispatch_semaphore_t g_frame_start_sem;
static atomic_int g_tick;               /* a frame has been asked for and not begun */
static atomic_int g_frames, g_pause_frame; /* frames begun, and the one that saw the request to save */
static atomic_int g_hidden;             /* in the background the chip may not be used */

int apple_can_draw(void) { return !atomic_load(&g_hidden); }
static void ask_frame(void) {
    if (!atomic_exchange(&g_tick, 1)) dispatch_semaphore_signal(g_frame_start_sem);
}
static MTKView* g_mtk_view = nil;
static UIViewController* g_root_vc = nil;

UIViewController* apple_root_vc(void) { return g_root_vc; }

static void* game_thread_fn(void* arg) {
    (void) arg;
    char arg0[] = "SolarSimCiv";
    char* argv[] = { arg0, NULL };
    teavm_main_entry(1, argv);
    g_exit = 1;
    /* the game has saved and closed: without this its last picture would stay up, frozen */
    dispatch_async(dispatch_get_main_queue(), ^{ exit(0); });
    return NULL;
}

static void init_paths(void) {
#if TARGET_OS_TV
    NSString* base = NSSearchPathForDirectoriesInDomains(NSCachesDirectory, NSUserDomainMask, YES).firstObject;
    NSString* home = [base stringByAppendingPathComponent:@"SolarSimCiv"];
#else
    NSString* base = NSSearchPathForDirectoriesInDomains(NSDocumentDirectory, NSUserDomainMask, YES).firstObject;
    NSString* home = [base stringByAppendingPathComponent:@"SolarSimCiv"];
#endif
    NSFileManager* fm = [NSFileManager defaultManager];
    for (NSString* sub in @[@"", @"prefs", @"saves", @"benchmarks"]) {
        [fm createDirectoryAtPath:[home stringByAppendingPathComponent:sub]
      withIntermediateDirectories:YES attributes:nil error:nil];
    }
    strncpy(g_home_dir, home.UTF8String, sizeof(g_home_dir) - 1);
    NSString* assets = [[[NSBundle mainBundle] resourcePath] stringByAppendingPathComponent:@"assets"];
    strncpy(g_asset_dir, assets.UTF8String, sizeof(g_asset_dir) - 1);
}

/** what the controls stay clear of. On the main thread */
static void update_safe_insets(UIView* v) {
    UIEdgeInsets ei = v.safeAreaInsets;
    CGFloat sc = v.contentScaleFactor > 0 ? v.contentScaleFactor : 1.0, top = ei.top;
#if !TARGET_OS_TV
    /* an iPad draws its bar (time, battery, the way back to the last app) over the game without always counting it in
       the safe area; it is up to 32 points tall */
    if (UIDevice.currentDevice.userInterfaceIdiom == UIUserInterfaceIdiomPad) {
        top = MAX(top, 32.0);
        UIStatusBarManager* bar = v.window.windowScene.statusBarManager;
        if (bar && !bar.statusBarHidden) top = MAX(top, bar.statusBarFrame.size.height);
    }
#endif
    float now[4] = { (float) (ei.left * sc), (float) (top * sc), (float) (ei.right * sc), (float) (ei.bottom * sc) };
    int changed = 0;
    for (int i = 0; i < 4; i++) {
        if (g_safe_insets[i] != now[i]) changed = 1;
        g_safe_insets[i] = now[i];
    }
    if (changed) NSLog(@"SolarSim safe area: left %.0f top %.0f (reported %.0f) right %.0f bottom %.0f", now[0], now[1], ei.top * sc, now[2], now[3]);
}

@interface SolarSimMTKView : MTKView
@end

@implementation SolarSimMTKView
#if !TARGET_OS_TV
- (void)tell:(UIEvent*)event cancelled:(int)cancelled {
    int64_t ids[16];
    float xs[16], ys[16];
    int32_t n = 0;
    CGFloat sc = self.contentScaleFactor > 0 ? self.contentScaleFactor : 1.0;
    for (int pass = 0; pass < 2; pass++) { /* first where all are, then without those let go */
        n = 0;
        for (UITouch* t in [event allTouches]) {
            if (n >= 16 || t.phase == UITouchPhaseCancelled) continue;
            if (t.phase == UITouchPhaseEnded && pass) continue;
            CGPoint p = [t locationInView:self];
            ids[n] = (int64_t) (intptr_t) t;
            xs[n] = (float) (p.x * sc);
            ys[n++] = (float) (p.y * sc);
        }
        apple_input_touches(n, ids, xs, ys, cancelled);
    }
}
- (void)touchesBegan:(NSSet<UITouch*>*)touches withEvent:(UIEvent*)event { (void) touches; [self tell:event cancelled:0]; }
- (void)touchesMoved:(NSSet<UITouch*>*)touches withEvent:(UIEvent*)event { (void) touches; [self tell:event cancelled:0]; }
- (void)touchesEnded:(NSSet<UITouch*>*)touches withEvent:(UIEvent*)event { (void) touches; [self tell:event cancelled:0]; }
- (void)touchesCancelled:(NSSet<UITouch*>*)touches withEvent:(UIEvent*)event { (void) touches; [self tell:event cancelled:1]; }
#endif
- (void)safeAreaInsetsDidChange {
    [super safeAreaInsetsDidChange];
    update_safe_insets(self);
}
@end

#if TARGET_OS_TV
#import <GameController/GameController.h>
@interface SolarSimVC : GCEventViewController <MTKViewDelegate>
#else
@interface SolarSimVC : UIViewController <MTKViewDelegate>
#endif
@end

@implementation SolarSimVC
- (void)viewDidLoad {
    [super viewDidLoad];
    id<MTLDevice> dev = MTLCreateSystemDefaultDevice();
    SolarSimMTKView* v = [[SolarSimMTKView alloc] initWithFrame:self.view.bounds device:dev];
    v.autoresizingMask = UIViewAutoresizingFlexibleWidth | UIViewAutoresizingFlexibleHeight;
    v.colorPixelFormat = MTLPixelFormatBGRA8Unorm;
    NSInteger maxHz = [UIScreen mainScreen].maximumFramesPerSecond;
    if (maxHz < 60) maxHz = 60;
    if (maxHz > 120) maxHz = 120;
    g_refresh_hz = (int32_t) maxHz;
    v.preferredFramesPerSecond = maxHz;
    v.delegate = self;
    [self.view addSubview:v];
    g_mtk_view = v;
    apple_gfx_init(v);
    apple_input_attach(v);

    CGSize sz = v.drawableSize;
    g_w = (int32_t) (sz.width > 0 ? sz.width : v.bounds.size.width);
    g_h = (int32_t) (sz.height > 0 ? sz.height : v.bounds.size.height);
#if TARGET_OS_TV
    self.controllerUserInteractionEnabled = YES; /* the remote's presses come through here too, and work the keyboard */
    g_dp = (float) g_h / 540.0f;
#else
    g_dp = (float) [UIScreen mainScreen].scale * 0.65f;
#endif
    pthread_t th;
    pthread_create(&th, NULL, game_thread_fn, NULL);
    pthread_detach(th);
}

#if TARGET_OS_TV
- (BOOL)canBecomeFirstResponder { return YES; }
- (void)viewDidAppear:(BOOL)animated {
    [super viewDidAppear:animated];
    [self becomeFirstResponder];
}
/* not handed on to super: tvOS would take Back as leaving the game */
- (void)presses:(NSSet<UIPress*>*)presses down:(int32_t)down {
    for (UIPress* p in presses) {
        uint32_t b = p.type == UIPressTypeSelect ? HB_RC_CLICK : p.type == UIPressTypeMenu ? HB_RC_BACK
                : p.type == UIPressTypePlayPause ? HB_RC_PLAY : p.type == UIPressTypeUpArrow ? HB_RC_UP : p.type == UIPressTypeDownArrow ? HB_RC_DOWN
                : p.type == UIPressTypeLeftArrow ? HB_RC_LEFT : p.type == UIPressTypeRightArrow ? HB_RC_RIGHT : 0;
        if (b) apple_input_remote(b, down);
    }
}
- (void)pressesBegan:(NSSet<UIPress*>*)presses withEvent:(UIPressesEvent*)event { (void) event; [self presses:presses down:1]; }
- (void)pressesEnded:(NSSet<UIPress*>*)presses withEvent:(UIPressesEvent*)event { (void) event; [self presses:presses down:0]; }
- (void)pressesCancelled:(NSSet<UIPress*>*)presses withEvent:(UIPressesEvent*)event { (void) event; [self presses:presses down:0]; }
/* a finger on the remote starts in the middle of the screen wherever it is put down. Never exactly 0, which is no finger */
- (void)finger:(NSSet<UITouch*>*)touches {
    static CGPoint from;
    UITouch* t = touches.anyObject;
    CGPoint p = [t locationInView:self.view];
    if (t.phase == UITouchPhaseBegan) from = p;
    CGFloat reach = MAX(1.0, self.view.bounds.size.height * 0.5);
    apple_input_remote_touch((float) ((p.x - from.x) / reach) + 0.001f, (float) ((from.y - p.y) / reach) + 0.001f);
}
- (void)touchesBegan:(NSSet<UITouch*>*)touches withEvent:(UIEvent*)event { (void) event; [self finger:touches]; }
- (void)touchesMoved:(NSSet<UITouch*>*)touches withEvent:(UIEvent*)event { (void) event; [self finger:touches]; }
- (void)touchesEnded:(NSSet<UITouch*>*)touches withEvent:(UIEvent*)event { (void) touches; (void) event; apple_input_remote_touch(0, 0); }
- (void)touchesCancelled:(NSSet<UITouch*>*)touches withEvent:(UIEvent*)event { (void) touches; (void) event; apple_input_remote_touch(0, 0); }
#endif

- (void)viewDidLayoutSubviews {
    [super viewDidLayoutSubviews];
    if (g_mtk_view) update_safe_insets(g_mtk_view);
}

- (void)mtkView:(MTKView*)view drawableSizeWillChange:(CGSize)size {
    g_w = (int32_t) (size.width > 1 ? size.width : 1280);
    g_h = (int32_t) (size.height > 1 ? size.height : 720);
#if TARGET_OS_TV
    g_dp = (float) g_h / 540.0f;
#else
    g_dp = (float) view.contentScaleFactor * 0.65f;
#endif
}

- (void)drawInMTKView:(MTKView*)view {
    static unsigned n;
    if (n++ % 60 == 0) update_safe_insets(view); /* the bar can come and go without a layout */
    if (!g_exit) ask_frame();
}
@end

@interface SolarSimAppDelegate : UIResponder <UIApplicationDelegate>
@property (strong, nonatomic) UIWindow* window;
@end

@implementation SolarSimAppDelegate
- (BOOL)application:(UIApplication*)app didFinishLaunchingWithOptions:(NSDictionary*)opts {
    (void) app; (void) opts;
    mach_timebase_info(&g_tb);
    g_start_ns = mach_absolute_time();
    g_frame_start_sem = dispatch_semaphore_create(0);
    init_paths();
    self.window = [[UIWindow alloc] initWithFrame:[UIScreen mainScreen].bounds];
    SolarSimVC* vc = [[SolarSimVC alloc] init];
    g_root_vc = vc;
    self.window.rootViewController = vc;
    [self.window makeKeyAndVisible];
    [[NSNotificationCenter defaultCenter] addObserver:self selector:@selector(onAppResign)
        name:UIApplicationWillResignActiveNotification object:nil];
    [[NSNotificationCenter defaultCenter] addObserver:self selector:@selector(onAppBackground)
        name:UIApplicationDidEnterBackgroundNotification object:nil];
    [[NSNotificationCenter defaultCenter] addObserver:self selector:@selector(onAppResume)
        name:UIApplicationDidBecomeActiveNotification object:nil];
    return YES;
}
- (void)onAppResign { g_pause_requested = 1; apple_audio_set_interrupted(1); }
- (void)onAppBackground {
    atomic_store(&g_hidden, 1);
    g_pause_requested = 1;
    apple_audio_set_interrupted(1);
    for (int i = 0; i < 80 && !g_exit && (g_pause_requested || atomic_load(&g_frames) == atomic_load(&g_pause_frame)); i++) {
        ask_frame(); /* the view no longer does; until the frame that saves is over */
        [NSThread sleepForTimeInterval:0.05];
    }
}
- (void)onAppResume { atomic_store(&g_hidden, 0); apple_audio_set_interrupted(0); }
@end

int main(int argc, char* argv[]) {
    @autoreleasepool {
        return UIApplicationMain(argc, argv, nil, NSStringFromClass([SolarSimAppDelegate class]));
    }
}

void hb_platform_init(void) {}
int32_t hb_platform_poll_frame(void) {
    if (g_exit) return 0;
    atomic_fetch_add(&g_frames, 1);
    dispatch_semaphore_wait(g_frame_start_sem, DISPATCH_TIME_FOREVER);
    atomic_store(&g_tick, 0);
    return g_exit ? 0 : 1;
}
void hb_platform_shutdown(void) { apple_audio_shutdown(); }

int32_t hb_platform_id(void) {
#if TARGET_OS_TV
    return HB_PLAT_TVOS;
#else
    return HB_PLAT_IOS;
#endif
}
int32_t hb_screen_width(void) { return g_w; }
int32_t hb_screen_height(void) { return g_h; }
float hb_screen_density(void) { return g_dp; }
int32_t hb_screen_refresh_hz(void) { return g_refresh_hz; }
void hb_screen_safe_insets(void* out4) {
    if (!out4) return;
    float* f = (float*) out4;
    f[0] = g_safe_insets[0]; f[1] = g_safe_insets[1];
    f[2] = g_safe_insets[2]; f[3] = g_safe_insets[3];
}
int32_t hb_platform_consume_pause_request(void) {
    if (!g_pause_requested) return 0;
    atomic_store(&g_pause_frame, atomic_load(&g_frames));
    g_pause_requested = 0;
    return 1;
}
int32_t hb_has_browser(void) {
#if TARGET_OS_TV
    return 0;
#else
    return 1;
#endif
}
int32_t hb_has_native_ime(void) { return 1; }
int64_t hb_time_uptime_ms(void) {
    uint64_t d = mach_absolute_time() - g_start_ns;
    return (int64_t) ((d * g_tb.numer / g_tb.denom) / 1000000ULL);
}
int32_t hb_exit_requested(void) { return g_exit; }
void hb_request_exit(void) { g_exit = 1; }

int32_t hb_open_url(const void* url) {
#if TARGET_OS_TV
    (void) url;
    return 0;
#else
    if (!url) return 0;
    NSString* s = [NSString stringWithUTF8String:(const char*) url];
    NSURL* u = s ? [NSURL URLWithString:s] : nil;
    if (!u) return 0;
    dispatch_async(dispatch_get_main_queue(), ^{
        [[UIApplication sharedApplication] openURL:u options:@{} completionHandler:nil];
    });
    return 1;
#endif
}

const char* hb_fs_home_dir(void) { return g_home_dir; }
static int32_t copy_c(const char* s, void* out, int32_t cap) {
    if (!s || !out || cap <= 0) return 0;
    int32_t n = (int32_t) strlen(s);
    if (n > cap) n = cap;
    memcpy(out, s, (size_t) n);
    return n;
}
int32_t hb_fs_home_dir_into(void* out, int32_t cap) { return copy_c(g_home_dir, out, cap); }
int32_t hb_fs_asset_dir_into(void* out, int32_t cap) { return copy_c(g_asset_dir, out, cap); }

int32_t hb_device_info(void* out, int32_t cap) {
    struct utsname u;
    uname(&u);
    char buf[512];
    int n = snprintf(buf, sizeof(buf),
        "Device: %s\n"
        "CPU: Apple Silicon (%s)\n"
        "CPU cores: %ld\n"
        "GPU: Apple Metal\n"
        "System: %s %s (TeaVM C / Metal)\n"
        "Display: %dx%d\n"
        "Refresh rate: %d Hz",
        u.machine, u.machine, (long) [NSProcessInfo processInfo].processorCount,
#if TARGET_OS_TV
        "tvOS",
#else
        "iOS",
#endif
        [UIDevice currentDevice].systemVersion.UTF8String, g_w, g_h, g_refresh_hz);
    if (n < 0) return 0;
    if (n > cap) n = cap;
    memcpy(out, buf, (size_t) n);
    return n;
}

void hb_log_write(const char* utf8, int len) {
    if (utf8 && len > 0) fwrite(utf8, 1, (size_t) len, stdout);
}
void hb_log_line(const void* msg) {
    if (msg) NSLog(@"[SolarSim] %s", (const char*) msg);
}

static void asset_path(const char* rel, char* out, size_t cap) {
    if (rel && strncmp(rel, "file:", 5) == 0) snprintf(out, cap, "%s", rel + 5); /* a whole path */
    else snprintf(out, cap, "%s/%s", g_asset_dir, rel ? rel : "");
}
int32_t hb_fs_file_size(const char* fullPath) {
    if (!fullPath) return -1;
    FILE* f = fopen(fullPath, "rb");
    if (!f) return -1;
    fseek(f, 0, SEEK_END);
    long sz = ftell(f);
    fclose(f);
    return (int32_t) sz;
}
int32_t hb_fs_copy_file(const char* fullPath, uint8_t* out, int32_t cap) {
    FILE* f = fopen(fullPath, "rb");
    if (!f) return -1;
    size_t got = fread(out, 1, (size_t) cap, f);
    fclose(f);
    return (int32_t) got;
}
int32_t hb_fs_asset_exists(const void* path) {
    char full[1024]; asset_path((const char*) path, full, sizeof(full));
    return hb_fs_file_size(full) >= 0 ? 1 : 0;
}
int32_t hb_fs_asset_size(const void* path) {
    char full[1024]; asset_path((const char*) path, full, sizeof(full));
    return hb_fs_file_size(full);
}
int32_t hb_fs_read_asset_into(const void* path, void* out, int32_t cap) {
    char full[1024]; asset_path((const char*) path, full, sizeof(full));
    return hb_fs_copy_file(full, (uint8_t*) out, cap);
}
