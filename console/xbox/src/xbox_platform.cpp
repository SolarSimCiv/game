/*
 * Xbox One / Xbox Series X|S (and Windows 11 local preview) UWP Platform Layer.
 * Uses C++/CX (/ZW) IFrameworkView + CoreWindow + ApplicationViewBoundsMode::UseCoreWindow
 * so SolarSimCiv runs edge-to-edge on TV in Xbox Developer Mode without overscan clipping.
 * TeaVM runs on a dedicated fiber/thread synchronized with CoreWindow events.
 */
#include "hb_hal.h"
#include <windows.h>
#include <inspectable.h>
#include <dxgi1_4.h>
#include <cstdio>
#include <cstdlib>
#include <cstring>
#include <string>
#include <atomic>
#include <thread>
#include <mutex>
#include <condition_variable>

using namespace Platform;
using namespace Windows::ApplicationModel;
using namespace Windows::ApplicationModel::Activation;
using namespace Windows::ApplicationModel::Core;
using namespace Windows::Foundation;
using namespace Windows::Graphics::Display;
using namespace Windows::Storage;
using namespace Windows::System::Profile;
using namespace Windows::UI::Core;
using namespace Windows::UI::ViewManagement;

static std::string wide_to_utf8(const std::wstring& w);
static std::wstring utf8_to_wide(const char* s);

extern "C" int teavm_main_entry(int argc, char** argv); /* renamed via -Dmain=teavm_main_entry */
void xbox_gfx_init(void* coreWindowPtr, int w, int h);
void xbox_gfx_request_resize(int w, int h);
void xbox_gfx_trim(void);
void xbox_gfx_shutdown(void);
void xbox_input_attach(CoreWindow^ window);
void xbox_input_scale(float x, float y);
void xbox_audio_suspend(int paused);
void xbox_audio_tick(void);
void xbox_audio_shutdown(void);

static std::atomic<int32_t> g_exit{0};
static std::atomic<int32_t> g_pause_requested{0};
static std::atomic<int32_t> g_frames{0}, g_pause_frame{0}; /* frames begun, and the one that saw the request */
static std::atomic<int32_t> g_w{1280};
static std::atomic<int32_t> g_h{720};
static std::atomic<float> g_dp{1.0f};
static std::atomic<int32_t> g_is_xbox{0};
static std::atomic<int32_t> g_resized{0};
static std::string g_home_dir;
static std::string g_asset_dir;
static std::string g_gpu_name = "Direct3D 11";
static uint64_t g_start_ms = 0;

static std::mutex g_ev_mtx;
static std::condition_variable g_ev_cv;
static std::atomic<int> g_win_ready{0};
static CoreWindow^ g_window = nullptr;

static std::string wide_to_utf8(const std::wstring& w) {
    if (w.empty()) return {};
    int n = WideCharToMultiByte(CP_UTF8, 0, w.c_str(), (int) w.size(), nullptr, 0, nullptr, nullptr);
    std::string out((size_t) n, '\0');
    WideCharToMultiByte(CP_UTF8, 0, w.c_str(), (int) w.size(), out.data(), n, nullptr, nullptr);
    return out;
}

static std::wstring utf8_to_wide(const char* s) {
    if (!s || !s[0]) return {};
    int len = (int) strlen(s);
    int n = MultiByteToWideChar(CP_UTF8, 0, s, len, nullptr, 0);
    std::wstring out((size_t) n, L'\0');
    MultiByteToWideChar(CP_UTF8, 0, s, len, out.data(), n);
    return out;
}

static void init_dirs(void) {
    auto local = ApplicationData::Current->LocalFolder->Path;
    auto pkg = Package::Current->InstalledLocation->Path;
    g_home_dir = wide_to_utf8(local->Data());
    g_asset_dir = wide_to_utf8(pkg->Data()) + "\\assets";
    for (const char* d : { "\\prefs", "\\saves", "\\benchmarks" }) CreateDirectoryW(utf8_to_wide((g_home_dir + d).c_str()).c_str(), nullptr);
}

static void update_metrics(CoreWindow^ w) {
    float scale = 1.0f;
    try {
        auto di = DisplayInformation::GetForCurrentView();
        scale = (float) di->RawPixelsPerViewPixel;
    } catch (...) {}
    int pw = (int) (w->Bounds.Width * scale + 0.5f);
    int ph = (int) (w->Bounds.Height * scale + 0.5f);
    if (pw < 640) pw = 1280;
    if (ph < 360) ph = 720;
    g_w.store(pw);
    g_h.store(ph);
    g_dp.store(g_is_xbox.load() ? (ph / 540.0f) : (scale * (ph > 900 ? 1.15f : 1.0f)));
    if (w->Bounds.Width > 0 && w->Bounds.Height > 0) xbox_input_scale((float) pw / w->Bounds.Width, (float) ph / w->Bounds.Height);
    g_resized.store(1);
}

void xbox_set_gpu_name(const char* name) {
    if (name && name[0]) g_gpu_name = name;
}

ref class SolarSimView sealed : public IFrameworkView {
public:
    virtual void Initialize(CoreApplicationView^ appView) {
        appView->Activated += ref new TypedEventHandler<CoreApplicationView^, IActivatedEventArgs^>(
            this, &SolarSimView::OnActivated);
        CoreApplication::Suspending += ref new EventHandler<SuspendingEventArgs^>(
            this, &SolarSimView::OnSuspending);
        CoreApplication::Resuming += ref new EventHandler<Object^>(
            this, &SolarSimView::OnResuming);
        auto fam = AnalyticsInfo::VersionInfo->DeviceFamily;
        g_is_xbox.store(fam == "Windows.Xbox" ? 1 : 0);
        init_dirs();
    }

    virtual void SetWindow(CoreWindow^ window) {
        g_window = window;
        try {
            ApplicationView::GetForCurrentView()->SetDesiredBoundsMode(ApplicationViewBoundsMode::UseCoreWindow);
        } catch (...) {}
        try { /* else B on a controller closes the game */
            SystemNavigationManager::GetForCurrentView()->BackRequested += ref new EventHandler<BackRequestedEventArgs^>(
                [](Object^, BackRequestedEventArgs^ args) { args->Handled = true; });
            ApplicationView::GetForCurrentView()->SetPreferredMinSize(Size(640, 360));
        } catch (...) {}
        xbox_input_attach(window);
        update_metrics(window);
        window->SizeChanged += ref new TypedEventHandler<CoreWindow^, WindowSizeChangedEventArgs^>(
            this, &SolarSimView::OnSizeChanged);
        window->Closed += ref new TypedEventHandler<CoreWindow^, CoreWindowEventArgs^>(
            this, &SolarSimView::OnClosed);
    }

    virtual void Load(String^ entryPoint) { (void) entryPoint; }

    virtual void Run() {
        CoreWindow^ w = CoreWindow::GetForCurrentThread();
        w->Activate();
        xbox_gfx_init(reinterpret_cast<::IInspectable*>(w), g_w.load(), g_h.load());
        g_win_ready.store(1);

        // Run TeaVM C game loop on a worker thread so CoreWindow stays 100% responsive
        std::thread gameThread([]() {
            char arg0[] = "SolarSimCiv";
            char* argv[] = { arg0, nullptr };
            teavm_main_entry(1, argv);
            g_exit.store(1);
        });

        while (!g_exit.load()) {
            w->Dispatcher->ProcessEvents(CoreProcessEventsOption::ProcessOneAndAllPending);
            if (g_resized.exchange(0)) {
                xbox_gfx_request_resize(g_w.load(), g_h.load());
            }
            if (g_exit.load()) break;
        }
        g_exit.store(1);
        if (gameThread.joinable()) gameThread.join();
        xbox_audio_shutdown();
        xbox_gfx_shutdown();
    }

    virtual void Uninitialize() {}

private:
    void OnActivated(CoreApplicationView^ sender, IActivatedEventArgs^ args) {
        (void) sender; (void) args;
        CoreWindow::GetForCurrentThread()->Activate();
    }
    void OnSizeChanged(CoreWindow^ sender, WindowSizeChangedEventArgs^ args) {
        (void) args;
        update_metrics(sender);
    }
    void OnClosed(CoreWindow^ sender, CoreWindowEventArgs^ args) {
        (void) sender; (void) args;
        g_pause_requested.store(1);
        g_exit.store(1);
    }
    void OnSuspending(Object^ sender, SuspendingEventArgs^ args) {
        (void) sender;
        auto def = args->SuspendingOperation->GetDeferral();
        g_pause_requested.store(1);
        xbox_audio_suspend(1);
        xbox_gfx_trim();
        for (int i = 0; i < 80 && !g_exit.load() && (g_pause_requested.load() || g_frames.load() == g_pause_frame.load()); i++) Sleep(50); // until the frame that saves is over
        def->Complete();
    }
    void OnResuming(Object^ sender, Object^ args) {
        (void) sender; (void) args;
        xbox_audio_suspend(0);
    }
};

ref class SolarSimViewSource sealed : IFrameworkViewSource {
public:
    virtual IFrameworkView^ CreateView() { return ref new SolarSimView(); }
};

[MTAThreadAttribute]
int main(Array<String^>^ args) {
    (void) args;
    CoreApplication::Run(ref new SolarSimViewSource());
    return 0;
}

extern "C" {

void hb_platform_init(void) {
    g_start_ms = GetTickCount64();
    OutputDebugStringA("[SolarSim-Xbox] UWP platform initialized\n");
}

int32_t hb_platform_poll_frame(void) {
    g_frames.fetch_add(1);
    xbox_audio_tick();
    return g_exit.load() ? 0 : 1;
}

void hb_platform_shutdown(void) {
    g_exit.store(1);
}

int32_t hb_platform_id(void) { return HB_PLAT_XBOX; }
int32_t hb_screen_width(void) { return g_w.load(); }
int32_t hb_screen_height(void) { return g_h.load(); }
float hb_screen_density(void) { return g_dp.load(); }
int32_t hb_screen_refresh_hz(void) { return 60; }
void hb_screen_safe_insets(void* out4) {
    if (!out4) return;
    float* f = (float*) out4;
    if (g_is_xbox.load()) {
        float mx = (float) g_w.load() * 0.035f;
        float my = (float) g_h.load() * 0.035f;
        f[0] = mx; f[1] = my; f[2] = mx; f[3] = my;
    } else {
        f[0] = f[1] = f[2] = f[3] = 0.0f;
    }
}
int32_t hb_platform_consume_pause_request(void) {
    if (!g_pause_requested.load()) return 0;
    g_pause_frame.store(g_frames.load());
    return g_pause_requested.exchange(0);
}
int32_t hb_has_browser(void) { return g_is_xbox.load() ? 0 : 1; } /* Windows opens default browser; Xbox uses phone-link UX */
int32_t hb_has_native_ime(void) { return 0; } /* Use built-in controller-friendly ConsoleOsk */
int64_t hb_time_uptime_ms(void) { return (int64_t) (GetTickCount64() - g_start_ms); }
int32_t hb_exit_requested(void) { return g_exit.load(); }
void hb_request_exit(void) { g_exit.store(1); }
int32_t hb_open_url(const void* url) {
    if (g_is_xbox.load() || !url) return 0;
    const char* s = (const char*) url;
    if (!s[0]) return 0;
    try {
        std::wstring wurl = utf8_to_wide(s);
        Uri^ uri = ref new Uri(ref new String(wurl.c_str()));
        Windows::System::Launcher::LaunchUriAsync(uri);
        return 1;
    } catch (...) {
        return 0;
    }
}

const char* hb_fs_home_dir(void) { return g_home_dir.c_str(); }

static int32_t copy_str(const std::string& s, void* out, int32_t cap) {
    if (!out || cap <= 0) return 0;
    int32_t n = (int32_t) s.size();
    if (n > cap) n = cap;
    memcpy(out, s.data(), (size_t) n);
    return n;
}

int32_t hb_fs_home_dir_into(void* out, int32_t cap) { return copy_str(g_home_dir, out, cap); }
int32_t hb_fs_asset_dir_into(void* out, int32_t cap) { return copy_str(g_asset_dir, out, cap); }

int32_t hb_device_info(void* out, int32_t cap) {
    char buf[512];
    int n = snprintf(buf, sizeof(buf),
        "Device: %s\n"
        "GPU: %s\n"
        "System: Xbox/Windows UWP (Direct3D 11 / TeaVM C)\n"
        "Display: %dx%d\n"
        "Refresh rate: 60 Hz",
        g_is_xbox.load() ? "Xbox Console (Dev Mode UWP)" : "Windows PC (UWP)",
        g_gpu_name.c_str(),
        g_w.load(), g_h.load());
    if (n < 0) return 0;
    if (n > cap) n = cap;
    memcpy(out, buf, (size_t) n);
    return n;
}

void hb_log_write(const char* utf8, int len) {
    if (!utf8 || len <= 0) return;
    std::string s(utf8, (size_t) len);
    OutputDebugStringA(s.c_str());
}

void hb_log_line(const void* msg) {
    if (!msg) return;
    OutputDebugStringA((const char*) msg);
    OutputDebugStringA("\n");
}

} /* extern "C" */

static std::string asset_full_path(const char* path) {
    std::string rel = path ? path : "";
    for (char& c : rel) if (c == '/') c = '\\';
    return g_asset_dir + "\\" + rel;
}

extern "C" {

int32_t hb_fs_file_size(const char* fullPath) {
    if (!fullPath) return -1;
    WIN32_FILE_ATTRIBUTE_DATA fad;
    if (!GetFileAttributesExW(utf8_to_wide(fullPath).c_str(), GetFileExInfoStandard, &fad)) return -1;
    return (int32_t) fad.nFileSizeLow;
}

int32_t hb_fs_copy_file(const char* fullPath, uint8_t* out, int32_t cap) {
    if (!fullPath || !out || cap <= 0) return -1;
    FILE* f = _wfopen(utf8_to_wide(fullPath).c_str(), L"rb");
    if (!f) return -1;
    size_t got = fread(out, 1, (size_t) cap, f);
    fclose(f);
    return (int32_t) got;
}

int32_t hb_fs_asset_exists(const void* path) {
    return hb_fs_file_size(asset_full_path((const char*) path).c_str()) >= 0 ? 1 : 0;
}

int32_t hb_fs_asset_size(const void* path) {
    if (path && strncmp((const char*) path, "file:", 5) == 0) return hb_fs_file_size((const char*) path + 5);
    return hb_fs_file_size(asset_full_path((const char*) path).c_str());
}

int32_t hb_fs_read_asset_into(const void* path, void* out, int32_t cap) {
    if (path && strncmp((const char*) path, "file:", 5) == 0) return hb_fs_copy_file((const char*) path + 5, (uint8_t*) out, cap);
    return hb_fs_copy_file(asset_full_path((const char*) path).c_str(), (uint8_t*) out, cap);
}

} /* extern "C" */
