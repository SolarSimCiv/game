/* Controllers for the desktop game, through SDL 3. Every call must come from one thread: see DesktopGamepads.java. */
#include <SDL3/SDL.h>
#define SDL_MAIN_HANDLED /* Java has the main function: this only declares SDL_SetMainReady */
#include <SDL3/SDL_main.h>
#include <jni.h>

#if defined(__linux__) && defined(__GLIBC__)
/* Built on a glibc from 2.38 on, these calls would need that version or later on the player's computer too.
   Pointing them at the old names keeps the library working on older distributions, as the rest of the game does. */
#include <stdarg.h>
extern long old_strtol(const char *, char **, int) __asm__("strtol");
extern unsigned long old_strtoul(const char *, char **, int) __asm__("strtoul");
extern long long old_strtoll(const char *, char **, int) __asm__("strtoll");
extern unsigned long long old_strtoull(const char *, char **, int) __asm__("strtoull");
extern int old_vsscanf(const char *, const char *, va_list) __asm__("vsscanf");
long __isoc23_strtol(const char *s, char **e, int b) { return old_strtol(s, e, b); }
unsigned long __isoc23_strtoul(const char *s, char **e, int b) { return old_strtoul(s, e, b); }
long long __isoc23_strtoll(const char *s, char **e, int b) { return old_strtoll(s, e, b); }
unsigned long long __isoc23_strtoull(const char *s, char **e, int b) { return old_strtoull(s, e, b); }
int __isoc23_vsscanf(const char *s, const char *f, va_list v) { return old_vsscanf(s, f, v); }
int __isoc23_sscanf(const char *s, const char *f, ...)
{
    va_list v;
    va_start(v, f);
    int n = old_vsscanf(s, f, v);
    va_end(v);
    return n;
}
#endif

enum { CONNECTED = 1, DISCONNECTED = 2, BUTTON = 3, AXIS = 4 };

static SDL_Gamepad *pads[16];

static void hints(void)
{
    /* the game has no SDL window, so SDL would think it is always in the background. Java ignores input without focus */
    SDL_SetHint(SDL_HINT_JOYSTICK_ALLOW_BACKGROUND_EVENTS, "1");
    /* Windows sends controller messages to a window: SDL keeps a hidden one on a thread of its own */
    SDL_SetHint(SDL_HINT_JOYSTICK_THREAD, "1");
#if defined(_WIN32)
    /* Windows GameInput covers modern handheld controllers such as ROG Xbox Ally.
       Retain XInput support for older Xbox-style gamepads. */
    SDL_SetHint(SDL_HINT_JOYSTICK_GAMEINPUT, "1");
    SDL_SetHint(SDL_HINT_XINPUT_ENABLED, "1");
#endif
    /* Apple's GameController framework wants the app's main thread, which is Java's. IOKit and HIDAPI do not */
    SDL_SetHint(SDL_HINT_JOYSTICK_MFI, "0");
    SDL_SetHint(SDL_HINT_NO_SIGNAL_HANDLERS, "1");
}

JNIEXPORT jstring JNICALL Java_net_notaglitch_SolarSim_gamepad_DesktopGamepads_start(JNIEnv *env, jclass c)
{
    (void)c;
    hints();
    SDL_SetMainReady();
    if (!SDL_Init(SDL_INIT_GAMEPAD)) {
        return (*env)->NewStringUTF(env, SDL_GetError());
    }
    int count = 0;
    SDL_JoystickID *ids = SDL_GetGamepads(&count);
    SDL_Log("[SolarSim Controllers] SDL initialized; detected %d gamepad(s)", count);
    SDL_free(ids);
    return NULL;
}

JNIEXPORT void JNICALL Java_net_notaglitch_SolarSim_gamepad_DesktopGamepads_stop(JNIEnv *env, jclass c)
{
    (void)env;
    (void)c;
    for (int i = 0; i < 16; i++) {
        if (pads[i]) {
            SDL_CloseGamepad(pads[i]);
        }
        pads[i] = NULL;
    }
    SDL_Quit();
}

static int keep(SDL_Gamepad *pad)
{
    for (int i = 0; i < 16; i++) {
        if (!pads[i]) {
            pads[i] = pad;
            return 1;
        }
    }
    SDL_CloseGamepad(pad);
    return 0;
}

/* Fills out with events of four ints, {what, controller, a, b}, and returns how many */
JNIEXPORT jint JNICALL Java_net_notaglitch_SolarSim_gamepad_DesktopGamepads_poll(JNIEnv *env, jclass c, jintArray out)
{
    (void)c;
    jint room = (*env)->GetArrayLength(env, out) / 4, n = 0;
    SDL_Event e;
    while (n < room && SDL_PollEvent(&e)) {
        jint v[4] = { 0, 0, 0, 0 };
        switch (e.type) {
        case SDL_EVENT_GAMEPAD_ADDED: {
            SDL_Gamepad *pad = SDL_OpenGamepad(e.gdevice.which);
            if (!pad || !keep(pad)) {
                continue;
            }
            v[0] = CONNECTED;
            v[1] = (jint)e.gdevice.which;
            v[2] = (jint)(((Uint32)SDL_GetGamepadVendor(pad) << 16) | SDL_GetGamepadProduct(pad));
            v[3] = (jint)SDL_GetRealGamepadType(pad);
            break;
        }
        case SDL_EVENT_GAMEPAD_REMOVED:
            for (int i = 0; i < 16; i++) {
                if (pads[i] && SDL_GetGamepadID(pads[i]) == e.gdevice.which) {
                    SDL_CloseGamepad(pads[i]);
                    pads[i] = NULL;
                }
            }
            v[0] = DISCONNECTED;
            v[1] = (jint)e.gdevice.which;
            break;
        case SDL_EVENT_GAMEPAD_BUTTON_DOWN:
        case SDL_EVENT_GAMEPAD_BUTTON_UP:
            v[0] = BUTTON;
            v[1] = (jint)e.gbutton.which;
            v[2] = e.gbutton.button;
            v[3] = e.gbutton.down ? 1 : 0;
            break;
        case SDL_EVENT_GAMEPAD_AXIS_MOTION:
            v[0] = AXIS;
            v[1] = (jint)e.gaxis.which;
            v[2] = e.gaxis.axis;
            v[3] = e.gaxis.value;
            break;
        default:
            continue;
        }
        (*env)->SetIntArrayRegion(env, out, n * 4, 4, v);
        n++;
    }
    return n;
}

JNIEXPORT jstring JNICALL Java_net_notaglitch_SolarSim_gamepad_DesktopGamepads_name(JNIEnv *env, jclass c, jint id)
{
    (void)c;
    SDL_Gamepad *pad = SDL_GetGamepadFromID((SDL_JoystickID)id);
    const char *name = pad ? SDL_GetGamepadName(pad) : NULL;
    if (!name) {
        return NULL;
    }
    char plain[128]; /* Java wants its own kind of UTF-8: anything unusual in a name becomes a space */
    int i = 0;
    for (; name[i] && i < 127; i++) {
        plain[i] = name[i] >= 32 && name[i] < 127 ? name[i] : ' ';
    }
    plain[i] = 0;
    return (*env)->NewStringUTF(env, plain);
}

/* ---- a pretend controller, so tests can try the whole way from SDL to the game on every system ---- */
static SDL_Joystick *pretend;

JNIEXPORT jint JNICALL Java_net_notaglitch_SolarSim_gamepad_DesktopGamepads_pretendPlug(JNIEnv *env, jclass c, jint vendor, jint product)
{
    (void)env;
    (void)c;
    SDL_VirtualJoystickDesc desc;
    SDL_INIT_INTERFACE(&desc);
    desc.type = SDL_JOYSTICK_TYPE_GAMEPAD;
    desc.vendor_id = (Uint16)vendor;
    desc.product_id = (Uint16)product;
    desc.naxes = SDL_GAMEPAD_AXIS_COUNT;
    desc.nbuttons = SDL_GAMEPAD_BUTTON_COUNT;
    desc.name = "Pretend controller";
    SDL_JoystickID id = SDL_AttachVirtualJoystick(&desc);
    pretend = id ? SDL_OpenJoystick(id) : NULL;
    return (jint)id;
}

JNIEXPORT void JNICALL Java_net_notaglitch_SolarSim_gamepad_DesktopGamepads_pretendButton(JNIEnv *env, jclass c, jint button, jboolean down)
{
    (void)env;
    (void)c;
    SDL_SetJoystickVirtualButton(pretend, button, down == JNI_TRUE);
}

JNIEXPORT void JNICALL Java_net_notaglitch_SolarSim_gamepad_DesktopGamepads_pretendAxis(JNIEnv *env, jclass c, jint axis, jint value)
{
    (void)env;
    (void)c;
    SDL_SetJoystickVirtualAxis(pretend, axis, (Sint16)value);
}

JNIEXPORT void JNICALL Java_net_notaglitch_SolarSim_gamepad_DesktopGamepads_pretendUnplug(JNIEnv *env, jclass c)
{
    (void)env;
    (void)c;
    if (pretend) {
        SDL_JoystickID id = SDL_GetJoystickID(pretend);
        SDL_CloseJoystick(pretend);
        pretend = NULL;
        SDL_DetachVirtualJoystick(id);
    }
}
