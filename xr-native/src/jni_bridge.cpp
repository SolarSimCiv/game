// JNI entry points for net.notaglitch.SolarSim.XrNative (xr-native/java/.../XrNative.java). The long handle is an XrApp*.
#include "xr_app.h"
#include "log.h"

#include <jni.h>

#include <cstring>
#include <string>
#include <vector>

using namespace ssxr;

namespace {

JavaVM* g_vm = nullptr;

XrApp* app(jlong h) { return reinterpret_cast<XrApp*>(h); }

std::string str(JNIEnv* env, jstring s) {
    if (!s) return {};
    const char* c = env->GetStringUTFChars(s, nullptr);
    std::string out = c ? c : "";
    if (c) env->ReleaseStringUTFChars(s, c);
    return out;
}

/** Java ARGB ints -> RGBA bytes */
void argbToRgba(const jint* src, size_t n, std::vector<uint8_t>& out) {
    out.resize(n * 4);
    for (size_t i = 0; i < n; i++) {
        uint32_t p = uint32_t(src[i]);
        out[i * 4] = uint8_t(p >> 16);
        out[i * 4 + 1] = uint8_t(p >> 8);
        out[i * 4 + 2] = uint8_t(p);
        out[i * 4 + 3] = uint8_t(p >> 24);
    }
}

} // namespace

extern "C" {

JNIEXPORT jint JNICALL JNI_OnLoad(JavaVM* vm, void*) {
    g_vm = vm;
    return JNI_VERSION_1_6;
}

#define XRN(name) Java_net_notaglitch_SolarSim_XrNative_##name

JNIEXPORT jlong JNICALL XRN(nativeCreate)(JNIEnv* env, jclass, jobject activity, jint flags, jstring tableModel) {
    AppConfig cfg;
    cfg.flags = uint32_t(flags);
    cfg.tableModelPath = str(env, tableModel);
    cfg.android.javaVm = g_vm;
    cfg.android.activity = activity ? env->NewGlobalRef(activity) : nullptr;
    return reinterpret_cast<jlong>(new XrApp(cfg));
}

JNIEXPORT jboolean JNICALL XRN(nativeStart)(JNIEnv*, jclass, jlong h) { return h && app(h)->start(); }

JNIEXPORT void JNICALL XRN(nativeStop)(JNIEnv*, jclass, jlong h) {
    if (h) app(h)->stop();
}

JNIEXPORT void JNICALL XRN(nativeDestroy)(JNIEnv* env, jclass, jlong h, jobject /*unused*/) {
    if (!h) return;
    XrApp* a = app(h);
    a->stop();
    delete a;
}

JNIEXPORT jboolean JNICALL XRN(nativeSubmitWorld)(JNIEnv* env, jclass, jlong h, jobject buffer, jint length) {
    if (!h || !buffer) return JNI_FALSE;
    void* data = env->GetDirectBufferAddress(buffer);
    jlong cap = env->GetDirectBufferCapacity(buffer);
    if (!data || length < 0 || length > cap) return JNI_FALSE;
    return app(h)->submitWorld(data, size_t(length)) ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT void JNICALL XRN(nativeUploadBodyTexture)(JNIEnv* env, jclass, jlong h, jint bodyId, jint version, jintArray albedo,
                                                   jintArray emissive, jint w, jint hgt) {
    if (!h || !albedo || w <= 0 || hgt <= 0 || w > 4096 || hgt > 4096) return;
    const size_t n = size_t(w) * size_t(hgt);
    if (size_t(env->GetArrayLength(albedo)) < n) return;
    TextureUpload t;
    t.bodyId = bodyId;
    t.version = version;
    t.width = uint32_t(w);
    t.height = uint32_t(hgt);
    jint* a = env->GetIntArrayElements(albedo, nullptr);
    argbToRgba(a, n, t.albedo);
    env->ReleaseIntArrayElements(albedo, a, JNI_ABORT);
    if (emissive && size_t(env->GetArrayLength(emissive)) >= n) {
        jint* e = env->GetIntArrayElements(emissive, nullptr);
        argbToRgba(e, n, t.emissive);
        env->ReleaseIntArrayElements(emissive, e, JNI_ABORT);
    }
    app(h)->uploadTexture(std::move(t));
}

JNIEXPORT void JNICALL XRN(nativeUpdateHud)(JNIEnv* env, jclass, jlong h, jint panel, jobject rgba, jint w, jint hgt, jfloat widthM) {
    if (!h || !rgba || w <= 0 || hgt <= 0) return;
    void* data = env->GetDirectBufferAddress(rgba);
    jlong cap = env->GetDirectBufferCapacity(rgba);
    if (!data || cap < jlong(w) * hgt * 4) return;
    app(h)->hud().update(panel, static_cast<const uint8_t*>(data), uint32_t(w), uint32_t(hgt), widthM);
}

JNIEXPORT void JNICALL XRN(nativeSetHudPose)(JNIEnv* env, jclass, jlong h, jint panel, jfloatArray pose) {
    if (!h) return;
    if (!pose) {
        app(h)->hud().setVisible(panel, false);
        return;
    }
    if (env->GetArrayLength(pose) < 7) return;
    jfloat p[7];
    env->GetFloatArrayRegion(pose, 0, 7, p);
    Pose ps{{p[0], p[1], p[2]}, Quat{p[3], p[4], p[5], p[6]}.normalized()};
    app(h)->hud().setPose(panel, ps);
    app(h)->hud().setVisible(panel, true);
}

JNIEXPORT jint JNICALL XRN(nativePollInput)(JNIEnv* env, jclass, jlong h, jobject buffer, jint capacity) {
    if (!h || !buffer) return 0;
    void* data = env->GetDirectBufferAddress(buffer);
    jlong bytes = env->GetDirectBufferCapacity(buffer);
    if (!data) return 0;
    int cap = int(std::min<jlong>(capacity, bytes / jlong(sizeof(InputEvent))));
    return app(h)->pollInput(static_cast<InputEvent*>(data), cap);
}

JNIEXPORT void JNICALL XRN(nativeSetMode)(JNIEnv*, jclass, jlong h, jint mode) {
    if (h) app(h)->setMode(uint32_t(mode));
}

JNIEXPORT void JNICALL XRN(nativeSnapToTable)(JNIEnv*, jclass, jlong h) {
    if (h) app(h)->snapToTable();
}

JNIEXPORT jboolean JNICALL XRN(nativeGetPoses)(JNIEnv* env, jclass, jlong h, jfloatArray out) {
    if (!h || !out || env->GetArrayLength(out) < 16) return JNI_FALSE;
    float p[16];
    bool ok = app(h)->poses(p);
    env->SetFloatArrayRegion(out, 0, 16, p);
    return ok ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT jint JNICALL XRN(nativeGetState)(JNIEnv*, jclass, jlong h) { return h ? app(h)->state() : APP_IDLE; }

JNIEXPORT jstring JNICALL XRN(nativeInfo)(JNIEnv* env, jclass, jlong h) {
    std::string s = h ? app(h)->info() : std::string("not created");
    return env->NewStringUTF(s.c_str());
}

} // extern "C"
