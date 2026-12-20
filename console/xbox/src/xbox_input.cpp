/*
 * Xbox One / Series X|S UWP Input:
 *   - Windows::Gaming::Input::Gamepad (all 4 slots, "xbox" prompt icons)
 *   - CoreWindow pointer (mouse / touch / scroll wheel) and keyboard fallback
 */
#include "hb_hal.h"
#include <windows.h>
#include <atomic>
#include <cmath>
#include <mutex>
#include <vector>

using namespace Windows::Foundation;
using namespace Windows::Gaming::Input;
using namespace Windows::System;
using namespace Windows::UI::Core;
using namespace Windows::UI::Input;

struct PendingEv { int32_t type, id, a; float b, c; };
static std::mutex g_mtx;
static std::vector<PendingEv> g_pending;
static bool g_connected[4] = {};
static uint32_t g_prev_btns[4] = {};
static std::atomic<float> g_sx{1.0f}, g_sy{1.0f}; // the window's units to the game's pixels

void xbox_input_scale(float x, float y) {
    g_sx.store(x);
    g_sy.store(y);
}

// fingers, and the mouse while a button is held
struct Contact { int64_t id; float x, y; };
static std::vector<Contact> g_contacts;

static void push_async(int32_t type, int32_t id, int32_t a, float b, float c) {
    std::lock_guard<std::mutex> lk(g_mtx);
    if (g_pending.size() < 256) g_pending.push_back({ type, id, a, b, c });
}

static void contact(PointerEventArgs^ args, int down, int cancelled) {
    auto p = args->CurrentPoint;
    int64_t id = p->PointerId;
    auto at = g_contacts.begin();
    while (at != g_contacts.end() && at->id != id) ++at;
    float x = p->Position.X * g_sx.load(), y = p->Position.Y * g_sy.load();
    if (at != g_contacts.end()) { at->x = x; at->y = y; }
    else if (down > 0) g_contacts.push_back({ id, x, y });
    else return;
    for (int pass = 0; pass < 2; pass++) { // let go where it is now, not where it was seen last
        std::vector<int64_t> ids;
        std::vector<float> xs, ys;
        for (const auto& c : g_contacts) { ids.push_back(c.id); xs.push_back(c.x); ys.push_back(c.y); }
        hb_touches((int32_t) ids.size(), ids.data(), xs.data(), ys.data(), cancelled, push_async);
        if (down >= 0 || pass) break;
        for (at = g_contacts.begin(); at->id != id; ++at) {}
        g_contacts.erase(at);
    }
}

static int32_t vk_to_android(VirtualKey vk) {
    int k = static_cast<int>(vk);
    if (k >= static_cast<int>(VirtualKey::A) && k <= static_cast<int>(VirtualKey::Z)) {
        return 29 + (k - static_cast<int>(VirtualKey::A));
    }
    if (k >= static_cast<int>(VirtualKey::Number0) && k <= static_cast<int>(VirtualKey::Number9)) {
        return 7 + (k - static_cast<int>(VirtualKey::Number0));
    }
    switch (vk) {
        case VirtualKey::Up: return 19;
        case VirtualKey::Down: return 20;
        case VirtualKey::Left: return 21;
        case VirtualKey::Right: return 22;
        case VirtualKey::Enter: return 66;
        case VirtualKey::Escape: return 111;
        case VirtualKey::Space: return 62;
        case VirtualKey::Back: return 67;
        case VirtualKey::Tab: return 61;
        case VirtualKey::Shift:
        case VirtualKey::LeftShift:
        case VirtualKey::RightShift: return 59;
        case VirtualKey::Control:
        case VirtualKey::LeftControl:
        case VirtualKey::RightControl: return 113;
        case VirtualKey::Add: return 70;
        case VirtualKey::Subtract: return 69;
        default:
            if (k == 187) return 70; /* OEM Plus / Equals */
            if (k == 189) return 69; /* OEM Minus */
            return 0;
    }
}

void xbox_input_attach(CoreWindow^ window) {
    window->KeyDown += ref new TypedEventHandler<CoreWindow^, KeyEventArgs^>(
        [](CoreWindow^, KeyEventArgs^ args) {
            int32_t code = vk_to_android(args->VirtualKey);
            if (code != 0) push_async(HB_EV_KEY, 0, code, 1.0f, 0.0f);
        });
    window->KeyUp += ref new TypedEventHandler<CoreWindow^, KeyEventArgs^>(
        [](CoreWindow^, KeyEventArgs^ args) {
            int32_t code = vk_to_android(args->VirtualKey);
            if (code != 0) push_async(HB_EV_KEY, 0, code, 0.0f, 0.0f);
        });

    window->PointerPressed += ref new TypedEventHandler<CoreWindow^, PointerEventArgs^>(
        [](CoreWindow^, PointerEventArgs^ args) {
            contact(args, 1, 0);
        });
    window->PointerMoved += ref new TypedEventHandler<CoreWindow^, PointerEventArgs^>(
        [](CoreWindow^, PointerEventArgs^ args) {
            contact(args, 0, 0);
        });
    window->PointerReleased += ref new TypedEventHandler<CoreWindow^, PointerEventArgs^>(
        [](CoreWindow^, PointerEventArgs^ args) {
            contact(args, -1, 0);
        });
    window->PointerCaptureLost += ref new TypedEventHandler<CoreWindow^, PointerEventArgs^>(
        [](CoreWindow^, PointerEventArgs^ args) {
            contact(args, -1, 1);
        });
    window->PointerWheelChanged += ref new TypedEventHandler<CoreWindow^, PointerEventArgs^>(
        [](CoreWindow^, PointerEventArgs^ args) {
            auto p = args->CurrentPoint->Position;
            int delta = args->CurrentPoint->Properties->MouseWheelDelta;
            push_async(HB_EV_SCROLL, (int32_t) ((delta / 120.0f) * 1000.0f), 0, p.X * g_sx.load(), p.Y * g_sy.load());
        });
}

static float deadzone(double v) {
    if (std::fabs(v) < 0.14) return 0.0f;
    if (v > 1.0) return 1.0f;
    if (v < -1.0) return -1.0f;
    return (float) v;
}

static void emit_btn(int32_t id, uint32_t cur, uint32_t prev, GamepadButtons mask, int32_t hbBtn) {
    uint32_t m = static_cast<uint32_t>(mask);
    int c = (cur & m) != 0;
    int p = (prev & m) != 0;
    if (c != p) hb_iq_push(HB_EV_PAD_BUTTON, id, hbBtn, c ? 1.0f : 0.0f, 0.0f);
}

extern "C" {

void hb_input_poll(void) {
    hb_iq_clear();
    {
        std::lock_guard<std::mutex> lk(g_mtx);
        for (const auto& e : g_pending) hb_iq_push(e.type, e.id, e.a, e.b, e.c);
        g_pending.clear();
    }

    auto pads = Gamepad::Gamepads;
    for (int i = 0; i < 4; i++) {
        if ((unsigned int) i >= pads->Size) {
            if (g_connected[i]) {
                g_connected[i] = false;
                hb_iq_push(HB_EV_PAD_DISCONNECT, i, 0, 0.0f, 0.0f);
            }
            continue;
        }
        if (!g_connected[i]) {
            g_connected[i] = true;
            hb_iq_push(HB_EV_PAD_CONNECT, i, 0 /* xboxseries */, 0.0f, 0.0f);
        }
        GamepadReading r = pads->GetAt((unsigned int) i)->GetCurrentReading();
        uint32_t cur = static_cast<uint32_t>(r.Buttons);
        uint32_t prev = g_prev_btns[i];
        g_prev_btns[i] = cur;
        emit_btn(i, cur, prev, GamepadButtons::A, HB_BTN_A);
        emit_btn(i, cur, prev, GamepadButtons::B, HB_BTN_B);
        emit_btn(i, cur, prev, GamepadButtons::X, HB_BTN_X);
        emit_btn(i, cur, prev, GamepadButtons::Y, HB_BTN_Y);
        emit_btn(i, cur, prev, GamepadButtons::LeftShoulder, HB_BTN_LB);
        emit_btn(i, cur, prev, GamepadButtons::RightShoulder, HB_BTN_RB);
        emit_btn(i, cur, prev, GamepadButtons::LeftThumbstick, HB_BTN_LS);
        emit_btn(i, cur, prev, GamepadButtons::RightThumbstick, HB_BTN_RS);
        emit_btn(i, cur, prev, GamepadButtons::DPadUp, HB_BTN_UP);
        emit_btn(i, cur, prev, GamepadButtons::DPadDown, HB_BTN_DOWN);
        emit_btn(i, cur, prev, GamepadButtons::DPadLeft, HB_BTN_LEFT);
        emit_btn(i, cur, prev, GamepadButtons::DPadRight, HB_BTN_RIGHT);
        emit_btn(i, cur, prev, GamepadButtons::View, HB_BTN_VIEW);
        emit_btn(i, cur, prev, GamepadButtons::Menu, HB_BTN_MENU);
        hb_iq_push(HB_EV_PAD_AXIS, i, HB_AXIS_LX, deadzone(r.LeftThumbstickX), 0.0f);
        hb_iq_push(HB_EV_PAD_AXIS, i, HB_AXIS_LY, deadzone(-r.LeftThumbstickY), 0.0f);
        hb_iq_push(HB_EV_PAD_AXIS, i, HB_AXIS_RX, deadzone(r.RightThumbstickX), 0.0f);
        hb_iq_push(HB_EV_PAD_AXIS, i, HB_AXIS_RY, deadzone(-r.RightThumbstickY), 0.0f);
        hb_iq_push(HB_EV_PAD_AXIS, i, HB_AXIS_LT, (float) r.LeftTrigger, 0.0f);
        hb_iq_push(HB_EV_PAD_AXIS, i, HB_AXIS_RT, (float) r.RightTrigger, 0.0f);
    }
}

int32_t hb_input_open_ime(const void* title, const void* initial, int32_t kind) {
    (void) title; (void) initial; (void) kind;
    return 0;
}

int32_t hb_input_poll_ime(void* outState, void* outText, int32_t cap) {
    (void) outText; (void) cap;
    if (outState) ((int32_t*) outState)[0] = 0;
    return 0;
}

void hb_input_set_rear_zoom(int32_t enabled) { (void) enabled; }

} /* extern "C" */
