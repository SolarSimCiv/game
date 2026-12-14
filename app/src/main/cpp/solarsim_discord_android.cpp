#define DISCORDPP_IMPLEMENTATION
#include "discordpp.h"

#include <jni.h>

#include <codecvt>
#include <locale>
#include <cstdint>
#include <chrono>
#include <algorithm>
#include <vector>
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

std::mutex g_socialMutex;
std::string g_socialStatus = "Not signed in to Discord";
std::string g_inviteResult;
std::vector<std::string> g_tokenUpdate; // one-shot credentials handoff to Android Keystore
bool g_authorizing = false;
uint64_t g_appId = 0;

void socialStatus(const std::string& state) {
    std::lock_guard<std::mutex> lock(g_socialMutex);
    g_socialStatus = state;
}
void authenticationFailed(const std::string& reason) {
    std::lock_guard<std::mutex> lock(g_socialMutex);
    g_socialStatus = reason;
    g_authorizing = false;
}

// Discord public clients rotate their access and refresh tokens on every refresh.
// Keep them only until Java persists both through the Android hardware Keystore.
void finishTokenExchange(std::weak_ptr<discordpp::Client> weak,
                         discordpp::ClientResult result,
                         std::string access, std::string refresh,
                         discordpp::AuthorizationTokenType type,
                         int32_t expiresIn) {
    if (!result.Successful() || access.empty() || refresh.empty()) {
        authenticationFailed("Discord token exchange failed; check OAuth public-client settings");
        return;
    }
    auto client = weak.lock();
    if (!client) { authenticationFailed("Discord client was closed during authentication"); return; }
    const auto now = std::chrono::system_clock::now();
    const int64_t expires = std::chrono::duration_cast<std::chrono::milliseconds>(
        now.time_since_epoch()).count() + static_cast<int64_t>(
            std::max(60, expiresIn)) * 1000;
    // Copy the access token before moving it into the SDK's UpdateToken call.
    std::string savedAccess = access;
    client->UpdateToken(type, std::move(access),
        [weak, savedAccess = std::move(savedAccess), refresh = std::move(refresh),
         type, expires](discordpp::ClientResult updated) mutable {
            if (!updated.Successful()) {
                authenticationFailed("Discord rejected the OAuth token");
                return;
            }
            {
                std::lock_guard<std::mutex> lock(g_socialMutex);
                g_authorizing = false;
                g_tokenUpdate = { std::move(savedAccess), std::move(refresh),
                    std::to_string(expires), std::to_string(static_cast<int>(type)) };
                g_socialStatus = "Connecting to Discord";
            }
            if (auto current = weak.lock()) current->Connect();
        });
}


jstring toJavaUtf16(JNIEnv* env, const std::string& text) {
    if (text.empty()) return env->NewStringUTF("");
    try {
        std::wstring_convert<std::codecvt_utf8_utf16<char16_t>, char16_t> converter;
        std::u16string utf16 = converter.from_bytes(text);
        return env->NewString(reinterpret_cast<const jchar*>(utf16.data()),
                              static_cast<jsize>(utf16.size()));
    } catch (...) {
        return env->NewStringUTF("[invalid Unicode]");
    }
}

std::string field(std::string value) {
    for (char& ch : value) if (ch == '\r' || ch == '\n' || ch == '\t') ch = ' ';
    return value;
}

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
Java_net_notaglitch_SolarSim_AndroidDiscordSocial_nativeInit(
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
        {
            std::lock_guard<std::mutex> state(g_socialMutex);
            g_appId = uid;
            g_authorizing = false;
            g_inviteResult.clear();
            g_tokenUpdate.clear();
            g_socialStatus = "Discord authorization required";
        }
        client->SetStatusChangedCallback([](discordpp::Client::Status status,
                                             discordpp::Client::Error, int32_t) {
            if (status == discordpp::Client::Status::Ready) socialStatus("Connected to Discord");
            else if (status == discordpp::Client::Status::Reconnecting) socialStatus("Reconnecting to Discord");
            else if (status == discordpp::Client::Status::Disconnected)
                socialStatus("Discord disconnected: click Connect");
        });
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
Java_net_notaglitch_SolarSim_AndroidDiscordSocial_nativeUpdatePresence(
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
        // Discord can route invites to both our Android and Windows game builds.
        activity.SetSupportedPlatforms(static_cast<discordpp::ActivityGamePlatforms>(
            static_cast<int>(discordpp::ActivityGamePlatforms::Android) |
            static_cast<int>(discordpp::ActivityGamePlatforms::Desktop)));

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
Java_net_notaglitch_SolarSim_AndroidDiscordSocial_nativeClearPresence(JNIEnv*, jclass) {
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
Java_net_notaglitch_SolarSim_AndroidDiscordSocial_nativeRunCallbacks(JNIEnv*, jclass) {
    try {
        discordpp::RunCallbacks();
    } catch (...) {
    }
}

JNIEXPORT jstring JNICALL
Java_net_notaglitch_SolarSim_AndroidDiscordSocial_nativePollJoinSecret(JNIEnv* env, jclass) {
    std::string next;
    {
        std::lock_guard<std::mutex> lock(g_joinMutex);
        if (g_joinQueue.empty()) return nullptr;
        next = std::move(g_joinQueue.front());
        g_joinQueue.pop_front();
    }
    return env->NewStringUTF(next.c_str());
}


JNIEXPORT jboolean JNICALL
Java_net_notaglitch_SolarSim_AndroidDiscordSocial_nativeAuthorize(
        JNIEnv*, jclass) {
    std::shared_ptr<discordpp::Client> client;
    uint64_t appId;
    {
        std::lock_guard<std::mutex> lock(g_clientMutex);
        client = g_client;
    }
    if (!client) return JNI_FALSE;
    {
        std::lock_guard<std::mutex> lock(g_socialMutex);
        if (g_authorizing) return JNI_FALSE;
        if (client->GetStatus() == discordpp::Client::Status::Ready) return JNI_FALSE;
        g_authorizing = true;
        appId = g_appId;
        g_socialStatus = "Opening Discord authorization";
    }
    try {
        auto verifier = client->CreateAuthorizationCodeVerifier();
        std::string verifierString = verifier.Verifier();
        discordpp::AuthorizationArgs args;
        args.SetClientId(appId);
        args.SetScopes(discordpp::Client::GetDefaultPresenceScopes());
        args.SetCodeChallenge(verifier.Challenge());
        std::weak_ptr<discordpp::Client> weak = client;
        client->Authorize(std::move(args),
            [weak, appId, verifierString](discordpp::ClientResult result,
                                           std::string code, std::string redirectUri) {
            if (!result.Successful() || code.empty()) {
                socialStatus("Discord authorization cancelled or failed");
                std::lock_guard<std::mutex> lock(g_socialMutex);
                g_authorizing = false;
                return;
            }
            auto connected = weak.lock();
            if (!connected) return;
            socialStatus("Exchanging Discord authorization code");
            connected->GetToken(appId, code, verifierString, redirectUri,
                [weak](discordpp::ClientResult tokenResult, std::string token,
                       std::string refreshToken, discordpp::AuthorizationTokenType tokenType,
                       int32_t expiresIn, std::string /*scopes*/) {
                    finishTokenExchange(weak, tokenResult, std::move(token),
                                        std::move(refreshToken), tokenType, expiresIn);
                });
        });
        return JNI_TRUE;
    } catch (...) {
        socialStatus("Discord authorization could not start");
        std::lock_guard<std::mutex> lock(g_socialMutex);
        g_authorizing = false;
        return JNI_FALSE;
    }
}

JNIEXPORT jboolean JNICALL
Java_net_notaglitch_SolarSim_AndroidDiscordSocial_nativeRestoreToken(
        JNIEnv* env, jclass, jstring jToken) {
    std::shared_ptr<discordpp::Client> client;
    {
        std::lock_guard<std::mutex> lock(g_clientMutex);
        client = g_client;
    }
    if (!client) return JNI_FALSE;
    std::string access = jstrToUtf8(env, jToken);
    if (access.empty() || access.size() > 4096) return JNI_FALSE;
    try {
        std::weak_ptr<discordpp::Client> weak = client;
        socialStatus("Restoring previous Discord session");
        client->UpdateToken(discordpp::AuthorizationTokenType::Bearer, std::move(access),
            [weak](discordpp::ClientResult result) {
                if (!result.Successful()) {
                    authenticationFailed("Discord session expired; reconnect your Discord account");
                    return;
                }
                if (auto current = weak.lock()) current->Connect();
            });
        return JNI_TRUE;
    } catch (...) { return JNI_FALSE; }
}

JNIEXPORT jboolean JNICALL
Java_net_notaglitch_SolarSim_AndroidDiscordSocial_nativeRefreshToken(
        JNIEnv* env, jclass, jstring jRefresh) {
    std::shared_ptr<discordpp::Client> client;
    uint64_t appId = 0;
    {
        std::lock_guard<std::mutex> lock(g_clientMutex);
        client = g_client;
    }
    if (!client) return JNI_FALSE;
    auto token = jstrToUtf8(env, jRefresh);
    if (token.empty() || token.size() > 4096) return JNI_FALSE;
    {
        std::lock_guard<std::mutex> lock(g_socialMutex);
        if (g_authorizing) return JNI_FALSE;
        g_authorizing = true;
        appId = g_appId;
        g_socialStatus = "Refreshing Discord OAuth token";
    }
    try {
        std::weak_ptr<discordpp::Client> weak = client;
        client->RefreshToken(appId, token,
            [weak](discordpp::ClientResult result, std::string access,
                   std::string refresh, discordpp::AuthorizationTokenType type,
                   int32_t expiresIn, std::string /*scopes*/) {
                finishTokenExchange(weak, result, std::move(access),
                                    std::move(refresh), type, expiresIn);
            });
        return JNI_TRUE;
    } catch (...) {
        authenticationFailed("Discord refresh failed; reconnect your account");
        return JNI_FALSE;
    }
}

JNIEXPORT jobjectArray JNICALL
Java_net_notaglitch_SolarSim_AndroidDiscordSocial_nativePollTokenUpdate(JNIEnv* env, jclass) {
    std::vector<std::string> result;
    {
        std::lock_guard<std::mutex> lock(g_socialMutex);
        if (g_tokenUpdate.empty()) return nullptr;
        result = std::move(g_tokenUpdate);
        g_tokenUpdate.clear();
    }
    jclass cls = env->FindClass("java/lang/String");
    if (!cls) return nullptr;
    jobjectArray values = env->NewObjectArray(static_cast<jsize>(result.size()), cls, nullptr);
    if (!values) return nullptr;
    for (jsize i = 0; i < static_cast<jsize>(result.size()); ++i) {
        jstring value = toJavaUtf16(env, result[static_cast<size_t>(i)]);
        env->SetObjectArrayElement(values, i, value);
        env->DeleteLocalRef(value);
    }
    return values;
}

JNIEXPORT jstring JNICALL
Java_net_notaglitch_SolarSim_AndroidDiscordSocial_nativeSocialStatus(JNIEnv* env, jclass) {
    std::lock_guard<std::mutex> lock(g_socialMutex);
    return toJavaUtf16(env, g_socialStatus);
}

JNIEXPORT jobjectArray JNICALL
Java_net_notaglitch_SolarSim_AndroidDiscordSocial_nativeGetFriends(JNIEnv* env, jclass) {
    std::shared_ptr<discordpp::Client> client;
    {
        std::lock_guard<std::mutex> lock(g_clientMutex);
        client = g_client;
    }
    std::vector<std::string> names;
    try {
        if (client && client->GetStatus() == discordpp::Client::Status::Ready) {
            for (const auto& relationship : client->GetRelationships()) {
                if (relationship.DiscordRelationshipType() != discordpp::RelationshipType::Friend)
                    continue;
                auto user = relationship.User();
                if (!user || !*user) continue;
                std::string name = field(user->DisplayName());
                auto avatar = field(user->AvatarUrl(discordpp::UserHandle::AvatarType::Png,
                                                    discordpp::UserHandle::AvatarType::Png));
                names.push_back(std::to_string(relationship.Id()) + "\t" + name + "\t"
                    + std::to_string(static_cast<int>(user->Status())) + "\t" + avatar);
                if (names.size() >= 2000) break;
            }
        }
    } catch (const std::exception& ex) {
        std::cerr << "[DiscordSDK] GetRelationships: " << ex.what() << '\n';
    }
    jclass stringClass = env->FindClass("java/lang/String");
    if (!stringClass) return nullptr;
    jobjectArray array = env->NewObjectArray(static_cast<jsize>(names.size()), stringClass, nullptr);
    if (!array) return nullptr;
    for (jsize i = 0; i < static_cast<jsize>(names.size()); i++) {
        jstring value = toJavaUtf16(env, names[static_cast<size_t>(i)]);
        env->SetObjectArrayElement(array, i, value);
        env->DeleteLocalRef(value);
    }
    return array;
}

JNIEXPORT jboolean JNICALL
Java_net_notaglitch_SolarSim_AndroidDiscordSocial_nativeSendActivityInvite(
        JNIEnv* env, jclass, jstring jUserId) {
    std::shared_ptr<discordpp::Client> client;
    {
        std::lock_guard<std::mutex> lock(g_clientMutex);
        client = g_client;
    }
    if (!client || client->GetStatus() != discordpp::Client::Status::Ready) return JNI_FALSE;
    std::string raw = jstrToUtf8(env, jUserId);
    if (raw.empty() || raw.size() > 20 ||
            !std::all_of(raw.begin(), raw.end(), [](char ch) {return ch >= '0' && ch <= '9';}))
        return JNI_FALSE;
    uint64_t target;
    try { target = std::stoull(raw); } catch (...) { return JNI_FALSE; }
    if (!target) return JNI_FALSE;
    try {
        client->SendActivityInvite(target, "Join my SolarSim Civ galaxy!",
            [](discordpp::ClientResult result) {
                std::lock_guard<std::mutex> lock(g_socialMutex);
                g_inviteResult = result.Successful()
                    ? "Discord sent the activity invite"
                    : "Discord rejected the invite; check friendship and game joinability";
            });
        return JNI_TRUE;
    } catch (...) { return JNI_FALSE; }
}

JNIEXPORT jstring JNICALL
Java_net_notaglitch_SolarSim_AndroidDiscordSocial_nativePollInviteResult(
        JNIEnv* env, jclass) {
    std::lock_guard<std::mutex> lock(g_socialMutex);
    if (g_inviteResult.empty()) return nullptr;
    std::string result = std::move(g_inviteResult);
    g_inviteResult.clear();
    return toJavaUtf16(env, result);
}

JNIEXPORT void JNICALL
Java_net_notaglitch_SolarSim_AndroidDiscordSocial_nativeShutdown(JNIEnv*, jclass) {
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
    {
        std::lock_guard<std::mutex> lock(g_socialMutex);
        g_appId = 0;
        g_authorizing = false;
        g_inviteResult.clear();
        g_tokenUpdate.clear();
        g_socialStatus = "Not signed in to Discord";
    }
}

} // extern "C"
