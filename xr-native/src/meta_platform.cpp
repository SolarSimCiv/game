// Meta Horizon Platform SDK bridge for the quest flavor: entitlement check, achievements and leaderboards, behind
// PlatformServices (the Java MetaPlatform class in the quest flavor calls these). Only built with
// -DENABLE_META_PLATFORM=ON and META_PLATFORM_SDK_DIR pointing at the SDK, which is proprietary: never commit it.
#if SSXR_META_PLATFORM

#include "log.h"

#include <OVR_Platform.h>
#include <jni.h>

#include <mutex>
#include <string>

namespace {
std::mutex g_joinLock;
std::string g_joinLobby; // a friend's invite was accepted: the lobby (relay|room) to join
} // namespace

extern "C" {

#define MP(name) Java_net_notaglitch_SolarSim_MetaPlatform_##name

/** returns true if the platform initialised (the entitlement result arrives through nativePump) */
JNIEXPORT jboolean JNICALL MP(nativeInit)(JNIEnv* env, jclass, jobject activity, jstring appId) {
    const char* id = env->GetStringUTFChars(appId, nullptr);
    ovrPlatformInitializeResult r = ovr_PlatformInitializeAndroid(id, activity, env);
    env->ReleaseStringUTFChars(appId, id);
    if (r != ovrPlatformInitialize_Success) {
        SSXR_LOGE("Meta platform init failed (%d)", int(r));
        return JNI_FALSE;
    }
    ovr_Entitlement_GetIsViewerEntitled();
    return JNI_TRUE;
}

/**
 * drains the platform's message queue; returns 1 once the entitlement check passed, -1 if it failed, 0 otherwise
 * (achievement / leaderboard replies are only logged)
 */
JNIEXPORT jint JNICALL MP(nativePump)(JNIEnv*, jclass) {
    jint result = 0;
    while (ovrMessageHandle m = ovr_PopMessage()) {
        const bool err = ovr_Message_IsError(m);
        switch (ovr_Message_GetType(m)) {
            case ovrMessage_Entitlement_GetIsViewerEntitled:
                result = err ? -1 : 1;
                break;
            case ovrMessage_Notification_GroupPresence_JoinIntentReceived:
                if (!err) {
                    ovrGroupPresenceJoinIntentHandle intent = ovr_Message_GetGroupPresenceJoinIntent(m);
                    const char* lobby = intent ? ovr_GroupPresenceJoinIntent_GetLobbySessionId(intent) : nullptr;
                    if (lobby && *lobby) {
                        std::lock_guard<std::mutex> g(g_joinLock);
                        g_joinLobby = lobby;
                    }
                }
                break;
            case ovrMessage_GroupPresence_Set:
            case ovrMessage_GroupPresence_Clear:
            case ovrMessage_GroupPresence_LaunchInvitePanel:
            case ovrMessage_Achievements_Unlock:
            case ovrMessage_Achievements_AddCount:
            case ovrMessage_Leaderboard_WriteEntry:
                if (err) SSXR_LOGW("Meta platform request failed: %s", ovr_Error_GetMessage(ovr_Message_GetError(m)));
                break;
            default:
                break;
        }
        ovr_FreeMessage(m);
    }
    return result;
}

JNIEXPORT void JNICALL MP(nativeUnlock)(JNIEnv* env, jclass, jstring name) {
    const char* n = env->GetStringUTFChars(name, nullptr);
    ovr_Achievements_Unlock(n);
    env->ReleaseStringUTFChars(name, n);
}

JNIEXPORT void JNICALL MP(nativeAddCount)(JNIEnv* env, jclass, jstring name, jlong count) {
    const char* n = env->GetStringUTFChars(name, nullptr);
    ovr_Achievements_AddCount(n, (unsigned long long) count);
    env->ReleaseStringUTFChars(name, n);
}

JNIEXPORT void JNICALL MP(nativeWriteScore)(JNIEnv* env, jclass, jstring board, jlong score) {
    const char* b = env->GetStringUTFChars(board, nullptr);
    ovr_Leaderboard_WriteEntry(b, (long long) score, nullptr, 0, false);
    env->ReleaseStringUTFChars(board, b);
}

/** shows this game as joinable (or not) to friends: lobby is "relay|room" */
JNIEXPORT void JNICALL MP(nativeSetPresence)(JNIEnv* env, jclass, jstring destination, jstring lobby, jboolean joinable) {
    const char* d = env->GetStringUTFChars(destination, nullptr);
    const char* l = env->GetStringUTFChars(lobby, nullptr);
    ovrGroupPresenceOptionsHandle o = ovr_GroupPresenceOptions_Create();
    ovr_GroupPresenceOptions_SetDestinationApiName(o, d);
    ovr_GroupPresenceOptions_SetLobbySessionId(o, l);
    ovr_GroupPresenceOptions_SetIsJoinable(o, joinable == JNI_TRUE);
    ovr_GroupPresence_Set(o);
    ovr_GroupPresenceOptions_Destroy(o);
    env->ReleaseStringUTFChars(lobby, l);
    env->ReleaseStringUTFChars(destination, d);
}

JNIEXPORT void JNICALL MP(nativeClearPresence)(JNIEnv*, jclass) { ovr_GroupPresence_Clear(); }

JNIEXPORT void JNICALL MP(nativeLaunchInvitePanel)(JNIEnv*, jclass) {
    ovrInviteOptionsHandle o = ovr_InviteOptions_Create();
    ovr_GroupPresence_LaunchInvitePanel(o);
    ovr_InviteOptions_Destroy(o);
}

/** the lobby of an accepted invite, once (null if none) */
JNIEXPORT jstring JNICALL MP(nativeTakeJoinIntent)(JNIEnv* env, jclass) {
    std::lock_guard<std::mutex> g(g_joinLock);
    if (g_joinLobby.empty()) return nullptr;
    jstring s = env->NewStringUTF(g_joinLobby.c_str());
    g_joinLobby.clear();
    return s;
}

} // extern "C"

#endif // SSXR_META_PLATFORM
