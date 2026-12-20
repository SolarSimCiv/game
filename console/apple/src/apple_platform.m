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
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <mach/mach_time.h>

extern int teavm_main_entry(int argc, char** argv);
extern void apple_gfx_init(MTKView* view);
extern void apple_gfx_begin_drawable(MTKView* view);
extern void apple_gfx_end_drawable(void);
extern void apple_input_attach(UIView* view);
extern void apple_input_push_touch_batch(int32_t action, int32_t count, const float* xs, const float* ys);
extern void apple_input_push_key(int32_t androidKeyCode, int32_t down);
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
static dispatch_semaphore_t g_frame_done_sem;
static MTKView* g_mtk_view = nil;
static UIViewController* g_root_vc = nil;

UIViewController* apple_root_vc(void) { return g_root_vc; }

static void* game_thread_fn(void* arg) {
    (void) arg;
    char arg0[] = "SolarSimCiv";
    char* argv[] = { arg0, NULL };
    teavm_main_entry(1, argv);
    g_exit = 1;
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

@interface SolarSimMTKView : MTKView
@end

@implementation SolarSimMTKView
#if !TARGET_OS_TV
- (void)forwardTouches:(NSSet<UITouch*>*)changed withEvent:(UIEvent*)event action:(int32_t)action {
    NSSet<UITouch*>* all = [event allTouches] ?: changed;
    NSMutableArray<UITouch*>* active = [NSMutableArray array];
    for (UITouch* t in all) {
        if (action == HB_MOTION_UP || action == HB_MOTION_CANCEL) {
            if ([changed containsObject:t] || (t.phase != UITouchPhaseEnded && t.phase != UITouchPhaseCancelled)) {
                [active addObject:t];
            }
        } else if (t.phase != UITouchPhaseEnded && t.phase != UITouchPhaseCancelled) {
            [active addObject:t];
        }
    }
    if (active.count == 0) return;
    CGFloat sc = self.contentScaleFactor > 0 ? self.contentScaleFactor : 1.0;
    float xs[4], ys[4];
    int32_t n = 0;
    for (UITouch* t in active) {
        if (n >= 4) break;
        CGPoint p = [t locationInView:self];
        xs[n] = (float) (p.x * sc);
        ys[n] = (float) (p.y * sc);
        n++;
    }
    apple_input_push_touch_batch(action, n, xs, ys);
}
- (void)touchesBegan:(NSSet<UITouch*>*)touches withEvent:(UIEvent*)event {
    [self forwardTouches:touches withEvent:event action:HB_MOTION_DOWN];
}
- (void)touchesMoved:(NSSet<UITouch*>*)touches withEvent:(UIEvent*)event {
    [self forwardTouches:touches withEvent:event action:HB_MOTION_MOVE];
}
- (void)touchesEnded:(NSSet<UITouch*>*)touches withEvent:(UIEvent*)event {
    [self forwardTouches:touches withEvent:event action:HB_MOTION_UP];
}
- (void)touchesCancelled:(NSSet<UITouch*>*)touches withEvent:(UIEvent*)event {
    [self forwardTouches:touches withEvent:event action:HB_MOTION_CANCEL];
}
#endif
- (void)safeAreaInsetsDidChange {
    [super safeAreaInsetsDidChange];
    UIEdgeInsets ei = self.safeAreaInsets;
    CGFloat sc = self.contentScaleFactor > 0 ? self.contentScaleFactor : 1.0;
    g_safe_insets[0] = (float) (ei.left * sc);
    g_safe_insets[1] = (float) (ei.top * sc);
    g_safe_insets[2] = (float) (ei.right * sc);
    g_safe_insets[3] = (float) (ei.bottom * sc);
}
@end

@interface SolarSimVC : UIViewController <MTKViewDelegate>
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
    self.controllerUserInteractionEnabled = NO;
    g_dp = (float) g_h / 540.0f;
#else
    g_dp = (float) [UIScreen mainScreen].scale * 0.65f;
#endif
    pthread_t th;
    pthread_create(&th, NULL, game_thread_fn, NULL);
    pthread_detach(th);
}

- (void)viewDidLayoutSubviews {
    [super viewDidLayoutSubviews];
    if (g_mtk_view) {
        UIEdgeInsets ei = self.view.safeAreaInsets;
        CGFloat sc = g_mtk_view.contentScaleFactor > 0 ? g_mtk_view.contentScaleFactor : 1.0;
        g_safe_insets[0] = (float) (ei.left * sc);
        g_safe_insets[1] = (float) (ei.top * sc);
        g_safe_insets[2] = (float) (ei.right * sc);
        g_safe_insets[3] = (float) (ei.bottom * sc);
    }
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
    if (g_exit) return;
    apple_gfx_begin_drawable(view);
    dispatch_semaphore_signal(g_frame_start_sem);
    dispatch_semaphore_wait(g_frame_done_sem, dispatch_time(DISPATCH_TIME_NOW, 100 * NSEC_PER_MSEC));
    apple_gfx_end_drawable();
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
    g_frame_done_sem = dispatch_semaphore_create(0);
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
- (void)onAppBackground { g_pause_requested = 1; apple_audio_set_interrupted(1); }
- (void)onAppResume { apple_audio_set_interrupted(0); }
@end

int main(int argc, char* argv[]) {
    @autoreleasepool {
        return UIApplicationMain(argc, argv, nil, NSStringFromClass([SolarSimAppDelegate class]));
    }
}

void hb_platform_init(void) {}
int32_t hb_platform_poll_frame(void) {
    if (g_exit) return 0;
    dispatch_semaphore_wait(g_frame_start_sem, DISPATCH_TIME_FOREVER);
    return g_exit ? 0 : 1;
}
void hb_platform_shutdown(void) { apple_audio_shutdown(); }

void apple_signal_frame_done(void) {
    if (g_frame_done_sem) dispatch_semaphore_signal(g_frame_done_sem);
}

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
    int32_t v = g_pause_requested;
    g_pause_requested = 0;
    return v;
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
        "Refresh rate: 60 Hz",
        u.machine, u.machine, (long) [NSProcessInfo processInfo].processorCount,
#if TARGET_OS_TV
        "tvOS",
#else
        "iOS",
#endif
        [UIDevice currentDevice].systemVersion.UTF8String, g_w, g_h);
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
    snprintf(out, cap, "%s/%s", g_asset_dir, rel ? rel : "");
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
