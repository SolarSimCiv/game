#pragma once

#include <cstdio>

#if defined(__ANDROID__)
#include <android/log.h>
#define SSXR_LOGI(...) __android_log_print(ANDROID_LOG_INFO, "SolarSimXR", __VA_ARGS__)
#define SSXR_LOGW(...) __android_log_print(ANDROID_LOG_WARN, "SolarSimXR", __VA_ARGS__)
#define SSXR_LOGE(...) __android_log_print(ANDROID_LOG_ERROR, "SolarSimXR", __VA_ARGS__)
#else
#define SSXR_LOGI(...) (std::fprintf(stdout, "[SolarSimXR] " __VA_ARGS__), std::fputc('\n', stdout), std::fflush(stdout))
#define SSXR_LOGW(...) (std::fprintf(stderr, "[SolarSimXR] warn: " __VA_ARGS__), std::fputc('\n', stderr))
#define SSXR_LOGE(...) (std::fprintf(stderr, "[SolarSimXR] error: " __VA_ARGS__), std::fputc('\n', stderr))
#endif
