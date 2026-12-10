#define DISCORDPP_IMPLEMENTATION
#include "discordpp.h"

#include <jni.h>

#include <cstdint>
#include <deque>
#include <iostream>
#include <memory>
#include <mutex>
#include <string>

namespace {

std::mutex g_clientMutex;
std::shared_ptr<discordpp::Client> g_client;

std::mutex g_joinMutex;
std::deque<std::string> g_joinQueue;

std::string jstrToUtf8(JNIEnv* env, jstring js) {
    if (!env || !js) return {};
    const char* chars = env->GetStringUTFChars(js, nullptr);
    if (!chars) return {};
    std::string out(chars);
    env->ReleaseStringUTFChars(js, chars);
    return out;
}

} // namespace

extern "C" {

JNIEXPORT jboolean JNICALL
Java_net_notaglitch_SolarSim_discord_SocialSdkBackend_nativeInit(
        JNIEnv* env, jclass, jlong appId, jstring launchCommand) {
    if (appId <= 0) return JNI_FALSE;
    std::string cmd = jstrToUtf8(env, launchCommand);

    try {
        std::lock_guard<std::mutex> lock(g_clientMutex);
        if (g_client) {
            g_client->ClearRichPresence();
            g_client.reset();
        }
        {
            std::lock_guard<std::mutex> jlock(g_joinMutex);
            g_joinQueue.clear();
        }

        auto client = std::make_shared<discordpp::Client>();
        client->AddLogCallback([](std::string message, discordpp::LoggingSeverity severity) {
            if (severity >= discordpp::LoggingSeverity::Warning) {
                std::cerr << "[DiscordSDK] " << message << '\n';
            }
        }, discordpp::LoggingSeverity::Warning);

        client->SetActivityJoinCallback([](std::string joinSecret) {
            if (joinSecret.empty()) return;
            std::lock_guard<std::mutex> jlock(g_joinMutex);
            g_joinQueue.push_back(std::move(joinSecret));
        });

        uint64_t uid = static_cast<uint64_t>(appId);
        if (!cmd.empty()) {
            client->RegisterLaunchCommand(uid, cmd);
        }
        client->SetApplicationId(uid);

        g_client = std::move(client);
        return JNI_TRUE;
    } catch (const std::exception& e) {
        std::cerr << "[DiscordSDK] nativeInit exception: " << e.what() << '\n';
        return JNI_FALSE;
    } catch (...) {
        std::cerr << "[DiscordSDK] nativeInit unknown exception\n";
        return JNI_FALSE;
    }
}

JNIEXPORT void JNICALL
Java_net_notaglitch_SolarSim_discord_SocialSdkBackend_nativeUpdatePresence(
        JNIEnv* env,
        jclass,
        jstring jDetails,
        jstring jState,
        jlong startEpochMs,
        jstring jLargeImage,
        jstring jLargeText,
        jstring jSmallImage,
        jstring jSmallText,
        jstring jPartyId,
        jint partySize,
        jint partyMax,
        jboolean partyPublic,
        jstring jJoinSecret) {
    std::shared_ptr<discordpp::Client> client;
    {
        std::lock_guard<std::mutex> lock(g_clientMutex);
        client = g_client;
    }
    if (!client) return;

    std::string details = jstrToUtf8(env, jDetails);
    std::string state = jstrToUtf8(env, jState);
    std::string largeImg = jstrToUtf8(env, jLargeImage);
    std::string largeTxt = jstrToUtf8(env, jLargeText);
    std::string smallImg = jstrToUtf8(env, jSmallImage);
    std::string smallTxt = jstrToUtf8(env, jSmallText);
    std::string partyId = jstrToUtf8(env, jPartyId);
    std::string joinSecret = jstrToUtf8(env, jJoinSecret);

    try {
        discordpp::Activity activity;
        activity.SetType(discordpp::ActivityTypes::Playing);
        activity.SetSupportedPlatforms(discordpp::ActivityGamePlatforms::Desktop);

        if (details.size() >= 2) activity.SetDetails(details);
        if (state.size() >= 2) activity.SetState(state);

        if (startEpochMs > 0) {
            discordpp::ActivityTimestamps ts;
            ts.SetStart(static_cast<uint64_t>(startEpochMs));
            activity.SetTimestamps(ts);
        }

        if (!largeImg.empty() || !smallImg.empty()) {
            discordpp::ActivityAssets assets;
            if (!largeImg.empty()) assets.SetLargeImage(largeImg);
            if (largeTxt.size() >= 2) assets.SetLargeText(largeTxt);
            if (!smallImg.empty()) assets.SetSmallImage(smallImg);
            if (smallTxt.size() >= 2) assets.SetSmallText(smallTxt);
            activity.SetAssets(assets);
        }

        if (partyId.size() >= 2 && partySize >= 1 && partyMax >= partySize) {
            discordpp::ActivityParty party;
            party.SetId(partyId);
            party.SetCurrentSize(static_cast<int32_t>(partySize));
            party.SetMaxSize(static_cast<int32_t>(partyMax));
            party.SetPrivacy(partyPublic ? discordpp::ActivityPartyPrivacy::Public : discordpp::ActivityPartyPrivacy::Private);
            activity.SetParty(party);
        }

        if (joinSecret.size() >= 2) {
            discordpp::ActivitySecrets secrets;
            secrets.SetJoin(joinSecret);
            activity.SetSecrets(secrets);
        }

        client->UpdateRichPresence(std::move(activity), [](discordpp::ClientResult result) {
            if (!result.Successful()) {
                std::cerr << "[DiscordSDK] UpdateRichPresence failed (status="
                          << static_cast<int>(result.Type()) << ")\n";
            }
        });
    } catch (const std::exception& e) {
        std::cerr << "[DiscordSDK] nativeUpdatePresence exception: " << e.what() << '\n';
    } catch (...) {
        std::cerr << "[DiscordSDK] nativeUpdatePresence unknown exception\n";
    }
}

JNIEXPORT void JNICALL
Java_net_notaglitch_SolarSim_discord_SocialSdkBackend_nativeClearPresence(JNIEnv*, jclass) {
    std::shared_ptr<discordpp::Client> client;
    {
        std::lock_guard<std::mutex> lock(g_clientMutex);
        client = g_client;
    }
    if (!client) return;
    try {
        client->ClearRichPresence();
    } catch (...) {
    }
}

JNIEXPORT void JNICALL
Java_net_notaglitch_SolarSim_discord_SocialSdkBackend_nativeRunCallbacks(JNIEnv*, jclass) {
    try {
        discordpp::RunCallbacks();
    } catch (...) {
    }
}

JNIEXPORT jstring JNICALL
Java_net_notaglitch_SolarSim_discord_SocialSdkBackend_nativePollJoinSecret(JNIEnv* env, jclass) {
    std::string next;
    {
        std::lock_guard<std::mutex> lock(g_joinMutex);
        if (g_joinQueue.empty()) return nullptr;
        next = std::move(g_joinQueue.front());
        g_joinQueue.pop_front();
    }
    return env->NewStringUTF(next.c_str());
}

JNIEXPORT void JNICALL
Java_net_notaglitch_SolarSim_discord_SocialSdkBackend_nativeShutdown(JNIEnv*, jclass) {
    std::shared_ptr<discordpp::Client> client;
    {
        std::lock_guard<std::mutex> lock(g_clientMutex);
        client = std::move(g_client);
        g_client.reset();
    }
    if (client) {
        try {
            client->ClearRichPresence();
            discordpp::RunCallbacks();
        } catch (...) {
        }
    }
    std::lock_guard<std::mutex> jlock(g_joinMutex);
    g_joinQueue.clear();
}

} // extern "C"
