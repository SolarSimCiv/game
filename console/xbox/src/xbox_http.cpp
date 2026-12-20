/*
 * Xbox One / Series X|S UWP HTTPS client using Windows::Web::Http::HttpClient (TLS 1.3!).
 * Supports GET / POST / DELETE, Authorization: Bearer <token>, and JSON request bodies for:
 *   - Benchmark uploads (https://solarsim.fun/api/benchmarks)
 *   - Not a Glitch device linking & social API (https://accounts.notaglitch.net/*)
 */
#include "hb_hal.h"
#include <windows.h>
#include <string>
#include <thread>
#include <cstring>

using namespace Platform;
using namespace Windows::Foundation;
using namespace Windows::Web::Http;
using namespace Windows::Web::Http::Headers;

extern "C" void hb_http_complete(int32_t slot, int32_t status, const char* body, int32_t len);

static std::wstring utf8_to_wide(const std::string& s) {
    if (s.empty()) return {};
    int n = MultiByteToWideChar(CP_UTF8, 0, s.c_str(), (int) s.size(), nullptr, 0);
    std::wstring out((size_t) n, L'\0');
    MultiByteToWideChar(CP_UTF8, 0, s.c_str(), (int) s.size(), out.data(), n);
    return out;
}

static std::string wide_to_utf8(const std::wstring& w) {
    if (w.empty()) return {};
    int n = WideCharToMultiByte(CP_UTF8, 0, w.c_str(), (int) w.size(), nullptr, 0, nullptr, nullptr);
    std::string out((size_t) n, '\0');
    WideCharToMultiByte(CP_UTF8, 0, w.c_str(), (int) w.size(), out.data(), n, nullptr, nullptr);
    return out;
}

template <typename T>
static T sync_wait(IAsyncOperation<T>^ op) {
    HANDLE ev = CreateEventEx(nullptr, nullptr, CREATE_EVENT_MANUAL_RESET, EVENT_ALL_ACCESS);
    op->Completed = ref new AsyncOperationCompletedHandler<T>(
        [ev](IAsyncOperation<T>^, AsyncStatus) { SetEvent(ev); });
    DWORD r = WaitForSingleObjectEx(ev, 300000, FALSE); /* a mod may take a while */
    if (r != WAIT_OBJECT_0) { op->Cancel(); WaitForSingleObjectEx(ev, INFINITE, FALSE); }
    CloseHandle(ev);
    return op->GetResults();
}

template <typename T, typename P>
static T sync_wait_p(IAsyncOperationWithProgress<T, P>^ op) {
    HANDLE ev = CreateEventEx(nullptr, nullptr, CREATE_EVENT_MANUAL_RESET, EVENT_ALL_ACCESS);
    op->Completed = ref new AsyncOperationWithProgressCompletedHandler<T, P>(
        [ev](IAsyncOperationWithProgress<T, P>^, AsyncStatus) { SetEvent(ev); });
    DWORD r = WaitForSingleObjectEx(ev, 300000, FALSE); /* a mod may take a while */
    if (r != WAIT_OBJECT_0) { op->Cancel(); WaitForSingleObjectEx(ev, INFINITE, FALSE); }
    CloseHandle(ev);
    return op->GetResults();
}

extern "C" void hb_http_platform_start(int32_t slot, const char* method, const char* url,
                                       const char* bearerToken, const char* jsonBody) {
    std::string m = (method && method[0]) ? method : "GET";
    std::string u = url ? url : "";
    std::string tok = bearerToken ? bearerToken : "";
    std::string body = jsonBody ? jsonBody : "";
    bool hasBody = (jsonBody != nullptr);

    std::thread([slot, m, u, tok, body, hasBody]() {
        try {
            HttpClient^ client = ref new HttpClient();
            client->DefaultRequestHeaders->Accept->Append(
                ref new HttpMediaTypeWithQualityHeaderValue("application/json"));
            client->DefaultRequestHeaders->Accept->Append(
                ref new HttpMediaTypeWithQualityHeaderValue("*/*"));
            client->DefaultRequestHeaders->UserAgent->TryParseAdd("SolarSimCiv-Xbox");
            if (!tok.empty()) {
                client->DefaultRequestHeaders->Authorization =
                    ref new HttpCredentialsHeaderValue("Bearer", ref new String(utf8_to_wide(tok).c_str()));
            }
            Uri^ uri = ref new Uri(ref new String(utf8_to_wide(u).c_str()));
            HttpMethod^ hm = (m == "POST") ? HttpMethod::Post :
                             (m == "DELETE") ? HttpMethod::Delete :
                             (m == "PUT") ? HttpMethod::Put : HttpMethod::Get;
            HttpRequestMessage^ req = ref new HttpRequestMessage(hm, uri);
            if (hasBody) {
                req->Content = ref new HttpStringContent(
                    ref new String(utf8_to_wide(body).c_str()),
                    Windows::Storage::Streams::UnicodeEncoding::Utf8,
                    "application/json");
            }
            HttpResponseMessage^ resp = sync_wait_p(client->SendRequestAsync(req));
            int32_t code = static_cast<int32_t>(resp->StatusCode);
            Windows::Storage::Streams::IBuffer^ buf = sync_wait_p(resp->Content->ReadAsBufferAsync());
            if (buf && buf->Length > 0) {
                auto reader = Windows::Storage::Streams::DataReader::FromBuffer(buf);
                Platform::Array<uint8_t>^ bytes = ref new Platform::Array<uint8_t>(buf->Length);
                reader->ReadBytes(bytes);
                hb_http_complete(slot, code, reinterpret_cast<const char*>(bytes->Data), (int32_t) bytes->Length);
            } else {
                hb_http_complete(slot, code, "", 0);
            }
        } catch (...) {
            hb_http_complete(slot, -1, "", 0);
        }
    }).detach();
}
