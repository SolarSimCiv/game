#include "steam_api.h"

#include <jni.h>

#include <cstdint>
#include <deque>
#include <memory>
#include <mutex>
#include <string>
#include <unordered_map>
#include <vector>

namespace {

std::mutex g_mutex;
bool g_initialized = false;
std::deque<std::string> g_joinQueue;
std::unordered_map<std::string, SteamLeaderboard_t> g_leaderboards;

std::string jstrToUtf8(JNIEnv* env, jstring js) {
    if (!env || !js) return {};
    const char* chars = env->GetStringUTFChars(js, nullptr);
    if (!chars) return {};
    std::string out(chars);
    env->ReleaseStringUTFChars(js, chars);
    return out;
}

jstring toJavaString(JNIEnv* env, const char* utf8) {
    if (!env || !utf8) return nullptr;
    return env->NewStringUTF(utf8);
}

struct PendingScore {
    int32 score;
    std::string boardName;
    CCallResult<PendingScore, LeaderboardFindResult_t> callResult;

    void onFind(LeaderboardFindResult_t* result, bool ioFailure) {
        if (!ioFailure && result && result->m_bLeaderboardFound && result->m_hSteamLeaderboard != 0) {
            {
                std::lock_guard<std::mutex> lock(g_mutex);
                g_leaderboards[boardName] = result->m_hSteamLeaderboard;
            }
            if (SteamUserStats()) {
                SteamUserStats()->UploadLeaderboardScore(
                    result->m_hSteamLeaderboard,
                    k_ELeaderboardUploadScoreMethodKeepBest,
                    score,
                    nullptr,
                    0
                );
            }
        }
        delete this;
    }
};

class SteamCallbackListener {
public:
    STEAM_CALLBACK(SteamCallbackListener, OnJoinRequested, GameRichPresenceJoinRequested_t) {
        if (!pParam) return;
        std::string connect(pParam->m_rgchConnect);
        if (!connect.empty()) {
            std::lock_guard<std::mutex> lock(g_mutex);
            g_joinQueue.push_back(std::move(connect));
        }
    }
};

std::unique_ptr<SteamCallbackListener> g_listener;

} // namespace

extern "C" {

JNIEXPORT jboolean JNICALL
Java_net_notaglitch_SolarSim_steam_SteamNative_nativeRestartAppIfNecessary(
        JNIEnv*, jclass, jint appId) {
    if (appId <= 0) return JNI_FALSE;
    return SteamAPI_RestartAppIfNecessary(static_cast<uint32>(appId)) ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT jboolean JNICALL
Java_net_notaglitch_SolarSim_steam_SteamNative_nativeInit(JNIEnv*, jclass) {
    std::lock_guard<std::mutex> lock(g_mutex);
    if (g_initialized) return JNI_TRUE;
    SteamErrMsg errMsg{};
    if (SteamAPI_InitEx(&errMsg) != k_ESteamAPIInitResult_OK) {
        return JNI_FALSE;
    }
    g_listener = std::make_unique<SteamCallbackListener>();
    g_initialized = true;
    return JNI_TRUE;
}

JNIEXPORT void JNICALL
Java_net_notaglitch_SolarSim_steam_SteamNative_nativeShutdown(JNIEnv*, jclass) {
    std::lock_guard<std::mutex> lock(g_mutex);
    if (!g_initialized) return;
    g_listener.reset();
    g_leaderboards.clear();
    g_joinQueue.clear();
    SteamAPI_Shutdown();
    g_initialized = false;
}

JNIEXPORT void JNICALL
Java_net_notaglitch_SolarSim_steam_SteamNative_nativeRunCallbacks(JNIEnv*, jclass) {
    if (!g_initialized) return;
    SteamAPI_RunCallbacks();
}

JNIEXPORT jstring JNICALL
Java_net_notaglitch_SolarSim_steam_SteamNative_nativeGetPersonaName(JNIEnv* env, jclass) {
    if (!g_initialized || !SteamFriends()) return nullptr;
    return toJavaString(env, SteamFriends()->GetPersonaName());
}

JNIEXPORT jlong JNICALL
Java_net_notaglitch_SolarSim_steam_SteamNative_nativeGetSteamId(JNIEnv*, jclass) {
    if (!g_initialized || !SteamUser()) return 0;
    return static_cast<jlong>(SteamUser()->GetSteamID().ConvertToUint64());
}

JNIEXPORT jboolean JNICALL
Java_net_notaglitch_SolarSim_steam_SteamNative_nativeUnlockAchievement(
        JNIEnv* env, jclass, jstring apiName) {
    if (!g_initialized || !SteamUserStats()) return JNI_FALSE;
    std::string name = jstrToUtf8(env, apiName);
    if (name.empty()) return JNI_FALSE;
    bool ok = SteamUserStats()->SetAchievement(name.c_str());
    if (ok) SteamUserStats()->StoreStats();
    return ok ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT jboolean JNICALL
Java_net_notaglitch_SolarSim_steam_SteamNative_nativeIncrementStat(
        JNIEnv* env, jclass, jstring statName, jint delta, jstring achName, jint maxProgress) {
    if (!g_initialized || !SteamUserStats() || delta <= 0) return JNI_FALSE;
    std::string stat = jstrToUtf8(env, statName);
    if (stat.empty()) return JNI_FALSE;
    int32 current = 0;
    SteamUserStats()->GetStat(stat.c_str(), &current);
    int32 next = current + static_cast<int32>(delta);
    bool ok = SteamUserStats()->SetStat(stat.c_str(), next);
    if (ok && achName != nullptr && maxProgress > 0) {
        std::string ach = jstrToUtf8(env, achName);
        if (!ach.empty()) {
            SteamUserStats()->IndicateAchievementProgress(
                ach.c_str(),
                static_cast<uint32>(next > maxProgress ? maxProgress : next),
                static_cast<uint32>(maxProgress)
            );
            if (next >= maxProgress) {
                SteamUserStats()->SetAchievement(ach.c_str());
            }
        }
    }
    if (ok) SteamUserStats()->StoreStats();
    return ok ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT jboolean JNICALL
Java_net_notaglitch_SolarSim_steam_SteamNative_nativeSubmitLeaderboardScore(
        JNIEnv* env, jclass, jstring boardName, jint score, jboolean ascending) {
    if (!g_initialized || !SteamUserStats()) return JNI_FALSE;
    std::string board = jstrToUtf8(env, boardName);
    if (board.empty()) return JNI_FALSE;

    SteamLeaderboard_t handle = 0;
    {
        std::lock_guard<std::mutex> lock(g_mutex);
        auto it = g_leaderboards.find(board);
        if (it != g_leaderboards.end()) handle = it->second;
    }
    if (handle != 0) {
        SteamUserStats()->UploadLeaderboardScore(
            handle, k_ELeaderboardUploadScoreMethodKeepBest, static_cast<int32>(score), nullptr, 0);
        return JNI_TRUE;
    }
    auto* pending = new PendingScore();
    pending->score = static_cast<int32>(score);
    pending->boardName = board;
    ELeaderboardSortMethod sort = ascending ? k_ELeaderboardSortMethodAscending : k_ELeaderboardSortMethodDescending;
    SteamAPICall_t call = SteamUserStats()->FindOrCreateLeaderboard(
        board.c_str(), sort, k_ELeaderboardDisplayTypeNumeric);
    pending->callResult.Set(call, pending, &PendingScore::onFind);
    return JNI_TRUE;
}

JNIEXPORT void JNICALL
Java_net_notaglitch_SolarSim_steam_SteamNative_nativeActivateOverlay(
        JNIEnv* env, jclass, jstring dialog) {
    if (!g_initialized || !SteamFriends()) return;
    std::string d = jstrToUtf8(env, dialog);
    if (d.empty()) d = "Achievements";
    SteamFriends()->ActivateGameOverlay(d.c_str());
}

JNIEXPORT jboolean JNICALL
Java_net_notaglitch_SolarSim_steam_SteamNative_nativeSetRichPresence(
        JNIEnv* env, jclass, jstring key, jstring value) {
    if (!g_initialized || !SteamFriends()) return JNI_FALSE;
    std::string k = jstrToUtf8(env, key);
    if (k.empty()) return JNI_FALSE;
    std::string v = jstrToUtf8(env, value);
    return SteamFriends()->SetRichPresence(k.c_str(), v.empty() ? nullptr : v.c_str()) ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT void JNICALL
Java_net_notaglitch_SolarSim_steam_SteamNative_nativeClearRichPresence(JNIEnv*, jclass) {
    if (!g_initialized || !SteamFriends()) return;
    SteamFriends()->ClearRichPresence();
}

JNIEXPORT void JNICALL
Java_net_notaglitch_SolarSim_steam_SteamNative_nativeOpenInviteDialog(
        JNIEnv* env, jclass, jstring connectString) {
    if (!g_initialized || !SteamFriends()) return;
    std::string c = jstrToUtf8(env, connectString);
    if (!c.empty()) {
        SteamFriends()->ActivateGameOverlayInviteDialogConnectString(c.c_str());
    } else {
        SteamFriends()->ActivateGameOverlay("Friends");
    }
}

JNIEXPORT jstring JNICALL
Java_net_notaglitch_SolarSim_steam_SteamNative_nativePollJoinConnect(JNIEnv* env, jclass) {
    std::lock_guard<std::mutex> lock(g_mutex);
    if (g_joinQueue.empty()) return nullptr;
    std::string next = std::move(g_joinQueue.front());
    g_joinQueue.pop_front();
    return toJavaString(env, next.c_str());
}

} // extern "C"
