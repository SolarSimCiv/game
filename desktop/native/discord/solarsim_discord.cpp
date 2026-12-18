#define DISCORDPP_IMPLEMENTATION
#include "discordpp.h"

#include <jni.h>

#include <cstdint>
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
// Pending rotated refresh credential; Java immediately encrypts it via OS keyring/DPAPI.
std::string g_refreshPending;
bool g_authorizing = false;
uint64_t g_appId = 0;

constexpr bool acceptableRefreshLength(std::size_t n) {
    return n >= 16 && n <= 4096;
}
// Unlike OAuth access tokens, Discord refresh tokens can be only 30 bytes.
static_assert(acceptableRefreshLength(30), "Discord refresh token must survive restart");

void socialStatus(const std::string& state) {
    std::lock_guard<std::mutex> lock(g_socialMutex);
    g_socialStatus = state;
}

bool decodeUtf8ToUtf16(const std::string& text, std::vector<jchar>& out) {
    out.clear();
    out.reserve(text.size());
    std::size_t i = 0;
    const std::size_t n = text.size();
    while (i < n) {
        const uint8_t b0 = static_cast<uint8_t>(text[i]);
        if (b0 <= 0x7F) {
            out.push_back(static_cast<jchar>(b0));
            ++i;
            continue;
        }
        uint32_t cp = 0;
        if ((b0 & 0xE0) == 0xC0) {
            if (b0 < 0xC2 || i + 1 >= n) return false;
            const uint8_t b1 = static_cast<uint8_t>(text[i + 1]);
            if ((b1 & 0xC0) != 0x80) return false;
            cp = ((b0 & 0x1Fu) << 6) | (b1 & 0x3Fu);
            i += 2;
        } else if ((b0 & 0xF0) == 0xE0) {
            if (i + 2 >= n) return false;
            const uint8_t b1 = static_cast<uint8_t>(text[i + 1]);
            const uint8_t b2 = static_cast<uint8_t>(text[i + 2]);
            if ((b1 & 0xC0) != 0x80 || (b2 & 0xC0) != 0x80) return false;
            if (b0 == 0xE0 && b1 < 0xA0) return false;
            if (b0 == 0xED && b1 >= 0xA0) return false; // UTF-16 surrogates forbidden
            cp = ((b0 & 0x0Fu) << 12) | ((b1 & 0x3Fu) << 6) | (b2 & 0x3Fu);
            i += 3;
        } else if ((b0 & 0xF8) == 0xF0) {
            if (b0 > 0xF4 || i + 3 >= n) return false;
            const uint8_t b1 = static_cast<uint8_t>(text[i + 1]);
            const uint8_t b2 = static_cast<uint8_t>(text[i + 2]);
            const uint8_t b3 = static_cast<uint8_t>(text[i + 3]);
            if ((b1 & 0xC0) != 0x80 || (b2 & 0xC0) != 0x80 || (b3 & 0xC0) != 0x80) return false;
            if (b0 == 0xF0 && b1 < 0x90) return false;
            if (b0 == 0xF4 && b1 > 0x8F) return false;
            cp = ((b0 & 0x07u) << 18) | ((b1 & 0x3Fu) << 12) | ((b2 & 0x3Fu) << 6) | (b3 & 0x3Fu);
            i += 4;
        } else {
            return false;
        }
        if (cp <= 0xFFFF) {
            out.push_back(static_cast<jchar>(cp));
        } else {
            cp -= 0x10000;
            out.push_back(static_cast<jchar>(0xD800u + (cp >> 10)));
            out.push_back(static_cast<jchar>(0xDC00u + (cp & 0x3FFu)));
        }
    }
    return true;
}

jstring toJavaUtf16(JNIEnv* env, const std::string& text) {
    if (text.empty()) return env->NewStringUTF("");
    std::vector<jchar> utf16;
    if (!decodeUtf8ToUtf16(text, utf16)) {
        return env->NewStringUTF("[invalid Unicode]");
    }
    return env->NewString(utf16.data(), static_cast<jsize>(utf16.size()));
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

/** Both initial authorization and silent refresh use the exact same token path. */
void acceptDiscordTokens(std::weak_ptr<discordpp::Client> weak,
                         discordpp::ClientResult result, std::string token,
                         std::string refresh, discordpp::AuthorizationTokenType type,
                         bool restoring) {
    if (!result.Successful() || token.empty()) {
        socialStatus(restoring ? "Saved Discord session expired; authorize Discord again"
                               : "Discord token exchange failed; check public-client settings");
        std::lock_guard<std::mutex> lock(g_socialMutex);
        g_authorizing = false;
        return;
    }
    auto current = weak.lock();
    if (!current) return;
    // Access tokens live only in the SDK. The rotated refresh token goes to
    // Java once for authenticated encryption, never to logs or game saves.
    current->UpdateToken(type, std::move(token),
        [weak, rotatedRefresh = std::move(refresh)](discordpp::ClientResult updated) mutable {
            {
                std::lock_guard<std::mutex> lock(g_socialMutex);
                g_authorizing = false;
                if (updated.Successful() && !rotatedRefresh.empty())
                    g_refreshPending = std::move(rotatedRefresh);
            }
            if (!updated.Successful()) {
                socialStatus("Discord token update failed");
                return;
            }
            if (auto ready = weak.lock()) {
                socialStatus("Connecting to Discord");
                ready->Connect();
            }
        });
}

} // namespace

extern "C" {

JNIEXPORT jboolean JNICALL
Java_net_notaglitch_SolarSim_discord_SocialSdkBackend_nativeInit(
        JNIEnv* env, jclass, jlong appId, jstring launchCommand, jstring storedRefresh) {
    if (appId <= 0) return JNI_FALSE;
    std::string cmd = jstrToUtf8(env, launchCommand);
    std::string cachedRefresh = jstrToUtf8(env, storedRefresh);
    // Discord refresh tokens are not OAuth access tokens: the SDK currently
    // issues refresh credentials as short as 30 characters.
    if (!acceptableRefreshLength(cachedRefresh.size()))
        cachedRefresh.clear();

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
            g_authorizing = !cachedRefresh.empty();
            g_inviteResult.clear();
            g_refreshPending.clear();
            g_socialStatus = cachedRefresh.empty()
                ? "Discord authorization required" : "Restoring encrypted Discord session";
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

        g_client = client;
        if (!cachedRefresh.empty()) {
            std::weak_ptr<discordpp::Client> weak = client;
            // Preserve the string for the entire async SDK exchange, even if
            // the SDK temporarily holds a reference to its original buffer.
            auto retainedRefresh = std::make_shared<std::string>(std::move(cachedRefresh));
            client->RefreshToken(uid, *retainedRefresh,
                [weak, retainedRefresh](discordpp::ClientResult result, std::string token,
                       std::string refresh, discordpp::AuthorizationTokenType type,
                       int32_t, std::string) {
                    std::fill(retainedRefresh->begin(), retainedRefresh->end(), '\0');
                    acceptDiscordTokens(weak, result, std::move(token),
                                       std::move(refresh), type, true);
                });
        }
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
Java_net_notaglitch_SolarSim_discord_SocialSdkBackend_nativeTakeRefreshToken(JNIEnv* env, jclass) {
    std::string pending;
    {
        std::lock_guard<std::mutex> lock(g_socialMutex);
        if (g_refreshPending.empty()) return nullptr;
        pending = std::move(g_refreshPending);
        g_refreshPending.clear();
    }
    jstring result = env->NewStringUTF(pending.c_str());
    std::fill(pending.begin(), pending.end(), '\0');
    return result;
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


JNIEXPORT jboolean JNICALL
Java_net_notaglitch_SolarSim_discord_SocialSdkBackend_nativeAuthorize(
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
                       int32_t, std::string) {
                    acceptDiscordTokens(weak, tokenResult, std::move(token),
                                       std::move(refreshToken), tokenType, false);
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

JNIEXPORT jstring JNICALL
Java_net_notaglitch_SolarSim_discord_SocialSdkBackend_nativeSocialStatus(JNIEnv* env, jclass) {
    std::lock_guard<std::mutex> lock(g_socialMutex);
    return toJavaUtf16(env, g_socialStatus);
}

JNIEXPORT jobjectArray JNICALL
Java_net_notaglitch_SolarSim_discord_SocialSdkBackend_nativeGetFriends(JNIEnv* env, jclass) {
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
Java_net_notaglitch_SolarSim_discord_SocialSdkBackend_nativeSendActivityInvite(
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
Java_net_notaglitch_SolarSim_discord_SocialSdkBackend_nativePollInviteResult(
        JNIEnv* env, jclass) {
    std::lock_guard<std::mutex> lock(g_socialMutex);
    if (g_inviteResult.empty()) return nullptr;
    std::string result = std::move(g_inviteResult);
    g_inviteResult.clear();
    return toJavaUtf16(env, result);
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
    {
        std::lock_guard<std::mutex> lock(g_socialMutex);
        g_appId = 0;
        g_authorizing = false;
        g_inviteResult.clear();
        g_socialStatus = "Not signed in to Discord";
    }
}

} // extern "C"
