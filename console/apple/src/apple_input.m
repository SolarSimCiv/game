/*
 * Apple iOS / iPadOS / tvOS Input:
 *   - UITouch multi-touch on iOS / iPadOS
 *   - GCController (extended gamepad + Siri Remote micro gamepad on tvOS)
 *   - Native UIAlertController text input prompt (hb_has_native_ime() = 1)
 */
#import <UIKit/UIKit.h>
#import <GameController/GameController.h>
#import <TargetConditionals.h>
#include "hb_hal.h"
#include <math.h>
#include <string.h>

extern UIViewController* apple_root_vc(void);

static volatile int32_t g_ime_state = 0; /* 0=none/open, 1=done, 2=cancel */
static char g_ime_text[512];
static int32_t g_pad_connected = 0;
static uint32_t g_prev_btns = 0;

/* Thread-safe ring of pending UIKit touch/scroll/key events drained in hb_input_poll */
typedef struct PendingEv {
    int32_t type, id, a;
    float b, c;
} PendingEv;
#define MAX_PENDING 512
static PendingEv g_pending[MAX_PENDING];
static int g_phead = 0, g_ptail = 0;

static NSLock* g_turn; /* UIKit's thread puts events in, the game's takes them out */

static void push_pending(int32_t type, int32_t id, int32_t a, float b, float c) {
    [g_turn lock];
    int next = (g_phead + 1) % MAX_PENDING;
    if (next != g_ptail) {
        g_pending[g_phead] = (PendingEv){ type, id, a, b, c };
        g_phead = next;
    }
    [g_turn unlock];
}

void apple_input_touches(int32_t n, const int64_t* ids, const float* xs, const float* ys, int32_t cancelled) {
    hb_touches(n, ids, xs, ys, cancelled, push_pending);
}

void apple_input_push_scroll(float x, float y, float dy) {
    push_pending(HB_EV_SCROLL, (int32_t) (dy * 100.0f), 0, x, y);
}

void apple_input_push_key(int32_t androidKeyCode, int32_t down) {
    push_pending(HB_EV_KEY, 0, androidKeyCode, down ? 1.0f : 0.0f, 0.0f);
}

void apple_input_attach(UIView* view) {
    g_turn = [[NSLock alloc] init];
#if !TARGET_OS_TV
    view.multipleTouchEnabled = YES;
#else
    (void) view;
#endif
}

static void emit_b(uint32_t cur, uint32_t prev, uint32_t bit, int32_t hbBtn) {
    int c = (cur & bit) != 0, p = (prev & bit) != 0;
    if (c != p) hb_iq_push(HB_EV_PAD_BUTTON, 0, hbBtn, c ? 1.0f : 0.0f, 0.0f);
}

void hb_input_poll(void) {
    hb_iq_clear();
    [g_turn lock];
    for (int n = 0; g_ptail != g_phead && n < 96; n++) { /* the rest next frame: the queue has room for 128 */
        PendingEv ev = g_pending[g_ptail];
        g_ptail = (g_ptail + 1) % MAX_PENDING;
        hb_iq_push(ev.type, ev.id, ev.a, ev.b, ev.c);
    }
    [g_turn unlock];
    NSArray<GCController*>* pads = [GCController controllers];
    if (pads.count == 0) {
        if (g_pad_connected) {
            g_pad_connected = 0;
            hb_iq_push(HB_EV_PAD_DISCONNECT, 0, 0, 0.0f, 0.0f);
        }
        return;
    }
    if (!g_pad_connected) {
        g_pad_connected = 1;
        hb_iq_push(HB_EV_PAD_CONNECT, 0, 0, 0.0f, 0.0f);
    }
    GCController* c = pads.firstObject;
    uint32_t cur = 0;
    if (c.extendedGamepad) {
        GCExtendedGamepad* g = c.extendedGamepad;
        if (g.buttonA.pressed) cur |= (1u << 0);
        if (g.buttonB.pressed) cur |= (1u << 1);
        if (g.buttonX.pressed) cur |= (1u << 2);
        if (g.buttonY.pressed) cur |= (1u << 3);
        if (g.leftShoulder.pressed) cur |= (1u << 4);
        if (g.rightShoulder.pressed) cur |= (1u << 5);
        if (g.dpad.up.pressed) cur |= (1u << 6);
        if (g.dpad.down.pressed) cur |= (1u << 7);
        if (g.dpad.left.pressed) cur |= (1u << 8);
        if (g.dpad.right.pressed) cur |= (1u << 9);
        if (g.buttonMenu.pressed) cur |= (1u << 10);
        if (g.buttonOptions.pressed) cur |= (1u << 11);
        if (g.leftThumbstickButton.pressed) cur |= (1u << 12);
        if (g.rightThumbstickButton.pressed) cur |= (1u << 13);
        hb_iq_push(HB_EV_PAD_AXIS, 0, HB_AXIS_LX, g.leftThumbstick.xAxis.value, 0.0f);
        hb_iq_push(HB_EV_PAD_AXIS, 0, HB_AXIS_LY, -g.leftThumbstick.yAxis.value, 0.0f);
        hb_iq_push(HB_EV_PAD_AXIS, 0, HB_AXIS_RX, g.rightThumbstick.xAxis.value, 0.0f);
        hb_iq_push(HB_EV_PAD_AXIS, 0, HB_AXIS_RY, -g.rightThumbstick.yAxis.value, 0.0f);
        hb_iq_push(HB_EV_PAD_AXIS, 0, HB_AXIS_LT, g.leftTrigger.value, 0.0f);
        hb_iq_push(HB_EV_PAD_AXIS, 0, HB_AXIS_RT, g.rightTrigger.value, 0.0f);
    } else if (c.microGamepad) {
        GCMicroGamepad* m = c.microGamepad;
        m.reportsAbsoluteDpadValues = YES;
        if (m.buttonA.pressed) cur |= (1u << 0);
        if (m.buttonMenu.pressed) cur |= (1u << 1); /* Map Siri Remote Menu/Back to B in-game */
        if (m.buttonX.pressed) cur |= (1u << 2);
        hb_iq_push(HB_EV_PAD_AXIS, 0, HB_AXIS_LX, m.dpad.xAxis.value, 0.0f);
        hb_iq_push(HB_EV_PAD_AXIS, 0, HB_AXIS_LY, -m.dpad.yAxis.value, 0.0f);
    }
    uint32_t p = g_prev_btns; g_prev_btns = cur;
    emit_b(cur, p, 1u << 0, HB_BTN_A);
    emit_b(cur, p, 1u << 1, HB_BTN_B);
    emit_b(cur, p, 1u << 2, HB_BTN_X);
    emit_b(cur, p, 1u << 3, HB_BTN_Y);
    emit_b(cur, p, 1u << 4, HB_BTN_LB);
    emit_b(cur, p, 1u << 5, HB_BTN_RB);
    emit_b(cur, p, 1u << 6, HB_BTN_UP);
    emit_b(cur, p, 1u << 7, HB_BTN_DOWN);
    emit_b(cur, p, 1u << 8, HB_BTN_LEFT);
    emit_b(cur, p, 1u << 9, HB_BTN_RIGHT);
    emit_b(cur, p, 1u << 10, HB_BTN_MENU);
    emit_b(cur, p, 1u << 11, HB_BTN_VIEW);
    emit_b(cur, p, 1u << 12, HB_BTN_LS);
    emit_b(cur, p, 1u << 13, HB_BTN_RS);
}

int32_t hb_input_open_ime(const void* title, const void* initial, int32_t kind) {
    NSString* t = title ? [NSString stringWithUTF8String:(const char*) title] : @"Enter text";
    NSString* init = initial ? [NSString stringWithUTF8String:(const char*) initial] : @"";
    g_ime_state = 0;
    g_ime_text[0] = '\0';
    dispatch_async(dispatch_get_main_queue(), ^{
        UIViewController* vc = apple_root_vc();
        if (!vc) { g_ime_state = 2; return; }
        UIAlertController* ac = [UIAlertController alertControllerWithTitle:t message:nil preferredStyle:UIAlertControllerStyleAlert];
        [ac addTextFieldWithConfigurationHandler:^(UITextField* tf) {
            tf.text = init;
            if (kind == 1) tf.keyboardType = UIKeyboardTypeNumberPad;
            else if (kind == 2) tf.secureTextEntry = YES;
        }];
        [ac addAction:[UIAlertAction actionWithTitle:@"Cancel" style:UIAlertActionStyleCancel handler:^(UIAlertAction* a) {
            (void) a; g_ime_state = 2;
        }]];
        [ac addAction:[UIAlertAction actionWithTitle:@"OK" style:UIAlertActionStyleDefault handler:^(UIAlertAction* a) {
            (void) a;
            NSString* val = ac.textFields.firstObject.text ?: @"";
            strncpy(g_ime_text, val.UTF8String, sizeof(g_ime_text) - 1);
            g_ime_state = 1;
        }]];
        [vc presentViewController:ac animated:YES completion:nil];
    });
    return 1;
}

int32_t hb_input_poll_ime(void* outState, void* outText, int32_t cap) {
    int32_t st = g_ime_state;
    if (outState) ((int32_t*) outState)[0] = st;
    if (st == 1 && outText && cap > 0) {
        int32_t n = (int32_t) strlen(g_ime_text);
        if (n > cap) n = cap;
        memcpy(outText, g_ime_text, (size_t) n);
        g_ime_state = 0;
        return n;
    }
    if (st == 2) g_ime_state = 0;
    return 0;
}

void hb_input_set_rear_zoom(int32_t enabled) { (void) enabled; }
