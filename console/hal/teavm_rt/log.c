#include "log.h"
#include "definitions.h"
#include <stdio.h>
#include <stdlib.h>
#include <inttypes.h>
#include <wchar.h>

#if TEAVM_WINDOWS
    #include <Windows.h>
#endif

#if TEAVM_WII || TEAVM_VITA
    #include <stdint.h>
    extern void hb_log_write(const char* utf8, int len);
    static char teavm_log_utf8_buf[512];
    static int teavm_log_utf8_len = 0;

    static void teavm_log_flush_utf8(void) {
        if (teavm_log_utf8_len > 0) {
            hb_log_write(teavm_log_utf8_buf, teavm_log_utf8_len);
            teavm_log_utf8_len = 0;
        }
    }

    static void teavm_log_push_byte(unsigned char b) {
        if (teavm_log_utf8_len >= (int) sizeof(teavm_log_utf8_buf) - 1) {
            teavm_log_flush_utf8();
        }
        teavm_log_utf8_buf[teavm_log_utf8_len++] = (char) b;
        if (b == '\n') teavm_log_flush_utf8();
    }

    static void teavm_log_push_cp(uint32_t cp) {
        if (cp < 0x80) {
            teavm_log_push_byte((unsigned char) cp);
        } else if (cp < 0x800) {
            teavm_log_push_byte((unsigned char) (0xC0 | (cp >> 6)));
            teavm_log_push_byte((unsigned char) (0x80 | (cp & 0x3F)));
        } else {
            teavm_log_push_byte((unsigned char) (0xE0 | (cp >> 12)));
            teavm_log_push_byte((unsigned char) (0x80 | ((cp >> 6) & 0x3F)));
            teavm_log_push_byte((unsigned char) (0x80 | (cp & 0x3F)));
        }
    }
#endif

#if !TEAVM_CUSTOM_LOG
    static char16_t* teavm_utf16ToUtf32(char16_t* source, char32_t* target) {
        char16_t c = *source;
        if ((c & 0xFC00) == 0xD800) {
            char16_t n = *(source + 1);
            if ((n & 0xFC00) == 0xDC00) {
                *target = (((c & ~0xFC00) << 10) | (n & ~0xFC00)) + 0x10000;
                return source + 2;
            }
        }
        *target = c;
        return source + 1;
    }

    void teavm_printString(char16_t* s) {
        #if TEAVM_WII || TEAVM_VITA
            while (*s != '\0') {
                char32_t cp;
                s = teavm_utf16ToUtf32(s, &cp);
                teavm_log_push_cp((uint32_t) cp);
            }
            teavm_log_flush_utf8();
        #elif !TEAVM_WINDOWS_LOG
            #if TEAVM_WINDOWS
                fprintf(stderr, "%ls", s);
            #elif TEAVM_PSP
                fprintf(stderr, "%ls", s);
            #else
                int32_t cap = 128;
                wchar_t* buf = malloc(sizeof(wchar_t) * cap);
                wchar_t* out = buf;
                int32_t sz = 0;
                while (*s != '\0') {
                    s = teavm_utf16ToUtf32(s, out++);
                    if (++sz == cap) {
                        cap *= 2;
                        buf = realloc(buf, sizeof(wchar_t) * cap);
                        out = buf + sz;
                    }
                }
                *out = '\0';
                fprintf(stderr, "%ls", buf);
                free(buf);
            #endif
        #else
            OutputDebugStringW(s);
        #endif
    }

    void teavm_printWString(wchar_t* s) {
        #if !TEAVM_WINDOWS_LOG
            fprintf(stderr, "%ls", s);
        #else
            OutputDebugStringW(s);
        #endif
    }

    void teavm_printInt(int32_t i) {
        #if TEAVM_WII || TEAVM_VITA
            char str[16];
            int n = snprintf(str, sizeof(str), "%" PRId32, i);
            if (n > 0) hb_log_write(str, n);
        #elif !TEAVM_WINDOWS_LOG
            fprintf(stderr, "%" PRId32, i);
        #else
            wchar_t str[10];
            swprintf(str, 10, L"%d", i);
            OutputDebugStringW(str);
        #endif
    }

    #if TEAVM_WII || TEAVM_VITA
        void teavm_logCodePoint(int32_t c) {
            teavm_log_push_cp((uint32_t) c);
        }
    #elif !TEAVM_WINDOWS_LOG
        void teavm_logCodePoint(int32_t c) {
            putwchar(c);
        }
    #else
        void teavm_logCodePoint(int32_t c) {
            char16_t buffer[2] = { (char16_t) c, 0 };
            OutputDebugStringW(buffer);
        }
    #endif
#endif

static int32_t teavm_logCharBuffer;
static int teavm_logCharBufferRemaining;
static int teavm_logCharBufferSize;

void teavm_logchar(int32_t c) {
    if (teavm_logCharBufferRemaining > 0) {
        teavm_logCharBuffer = teavm_logCharBuffer << 6 | (c & 0x3F);
        if (--teavm_logCharBufferRemaining == 0) {
            teavm_logCodePoint(teavm_logCharBuffer);
        }
    } else if ((c & 0x80) == 0) {
        teavm_logCodePoint(c);
    } else if ((c & 0xE0) == 0xC0) {
        teavm_logCharBuffer = c & 0x1F;
        teavm_logCharBufferRemaining = 1;
    } else if ((c & 0xF0) == 0xE0) {
        teavm_logCharBuffer = c & 0x0F;
        teavm_logCharBufferRemaining = 2;
    } else if ((c & 0xF8) == 0xF0) {
        teavm_logCharBuffer = c & 0x07;
        teavm_logCharBufferRemaining = 3;
    }
}