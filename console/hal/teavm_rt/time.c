#ifdef __APPLE__
    #ifndef _DARWIN_C_SOURCE
    #define _DARWIN_C_SOURCE
    #endif
#elif !defined(_WIN32)
    #ifndef _POSIX_C_SOURCE
    #define _POSIX_C_SOURCE 200112L
    #endif
#endif

#include "time.h"
#include "definitions.h"
#include <time.h>
#include <math.h>

#if TEAVM_PSP || TEAVM_WII || TEAVM_VITA
    // no extra windows headers
#endif
#if TEAVM_WII
    #include <ogc/lwp_watchdog.h>
    static uint64_t teavm_wii_bootTicks;
    static int64_t teavm_wii_bootEpochMs;
#elif TEAVM_VITA
    #include <psp2/kernel/processmgr.h>
    static uint64_t teavm_vita_bootUs;
    static int64_t teavm_vita_bootEpochMs;
#endif

#if TEAVM_WINDOWS
    #include <Windows.h>
    int64_t teavm_unixTimeOffset;
    int64_t teavm_perfFrequency, teavm_perfInitTime;
#endif

void teavm_initTime() {
    #if TEAVM_WII
        teavm_wii_bootTicks = gettime();
        teavm_wii_bootEpochMs = (int64_t) time(NULL) * INT64_C(1000);
    #elif TEAVM_VITA
        teavm_vita_bootUs = sceKernelGetProcessTimeWide();
        teavm_vita_bootEpochMs = (int64_t) time(NULL) * INT64_C(1000);
    #endif
    #if TEAVM_WINDOWS
        SYSTEMTIME unixEpochStart = {
            .wYear = 1970,
            .wMonth = 1,
            .wDayOfWeek = 3,
            .wDay = 1
        };
        FILETIME fileTimeStart;
        SystemTimeToFileTime(&unixEpochStart, &fileTimeStart);
        teavm_unixTimeOffset = fileTimeStart.dwLowDateTime | ((uint64_t) fileTimeStart.dwHighDateTime << 32);
    #endif
}

#if TEAVM_UNIX
    int64_t teavm_currentTimeMillis() {
        struct timespec time;
        clock_gettime(CLOCK_REALTIME, &time);

        return time.tv_sec * INT64_C(1000) + (int64_t) round(time.tv_nsec / 1000000);
    }
    int64_t teavm_currentTimeNano() {
        struct timespec time;
        clock_gettime(CLOCK_REALTIME, &time);

        return time.tv_sec * INT64_C(1000000000) + (int64_t) round(time.tv_nsec);
    }
#endif

#if TEAVM_WINDOWS
    int64_t teavm_currentTimeMillis() {
        SYSTEMTIME time;
        FILETIME fileTime;
        GetSystemTime(&time);
        SystemTimeToFileTime(&time, &fileTime);
        uint64_t current = fileTime.dwLowDateTime | ((uint64_t) fileTime.dwHighDateTime << 32);
        return (int64_t) ((current - teavm_unixTimeOffset) / 10000);
    }

    int64_t teavm_currentTimeNano() {
        LARGE_INTEGER perf = { .QuadPart = 0 };
        QueryPerformanceCounter(&perf);
        int64_t dt = perf.QuadPart - teavm_perfInitTime;
        return dt * INT64_C(1000000000) / teavm_perfFrequency;
    }
#endif

#if TEAVM_PSP
    int64_t teavm_currentTimeMillis() {
        return (int64_t) sceKernelLibcTime(NULL) * 1000;
    }
    int64_t teavm_currentTimeNano() {
        return (int64_t) sceKernelLibcTime(NULL) * 1000000000;
    }
#endif

#if TEAVM_WII
    int64_t teavm_currentTimeMillis() {
        uint64_t now = gettime();
        return teavm_wii_bootEpochMs + (int64_t) ticks_to_millisecs(now - teavm_wii_bootTicks);
    }
    int64_t teavm_currentTimeNano() {
        return (int64_t) ticks_to_nanosecs(gettime());
    }
#endif

#if TEAVM_VITA
    int64_t teavm_currentTimeMillis() {
        uint64_t nowUs = sceKernelGetProcessTimeWide();
        return teavm_vita_bootEpochMs + (int64_t) ((nowUs - teavm_vita_bootUs) / 1000ULL);
    }
    int64_t teavm_currentTimeNano() {
        return (int64_t) (sceKernelGetProcessTimeWide() * 1000ULL);
    }
#endif

#if TEAVM_WINDOWS
    #undef gmtime_r
    #undef localtime_r
    #define gmtime_r(a, b) gmtime_s(b, a)
    #define localtime_r(a, b) localtime_s(b, a)
#endif

int32_t teavm_timeZoneOffset() {
    struct tm tm;
    time_t t = time(NULL);
    localtime_r(&t, &tm);
    time_t local = mktime(&tm);
    gmtime_r(&t, &tm);
    time_t utc = mktime(&tm);
    return (int32_t) (difftime(utc, local) / 60);
}
