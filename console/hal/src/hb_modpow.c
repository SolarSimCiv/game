#include "hb_hal.h"
#include <stdlib.h>
#include <string.h>

/* base^exp mod m, for the key a console makes to host account-only games: far too slow in translated Java on a Wii.
 * Montgomery multiplication on 32-bit words, four bits of the exponent at a time, always doing the same work. */
#define MAX_WORDS 64

typedef uint32_t Num[MAX_WORDS];

static void load(Num r, const uint8_t* b, int n) {
    for (int i = 0; i < n; i++) {
        const uint8_t* p = b + 4 * (n - 1 - i);
        r[i] = (uint32_t) p[0] << 24 | (uint32_t) p[1] << 16 | (uint32_t) p[2] << 8 | p[3];
    }
}

/* r = t - m if t (with its top word) is at least m, else t */
static void reduce(Num r, const uint32_t* t, uint32_t top, const Num m, int n) {
    Num d;
    uint32_t borrow = 0;
    for (int i = 0; i < n; i++) {
        uint64_t v = (uint64_t) t[i] - m[i] - borrow;
        d[i] = (uint32_t) v;
        borrow = (uint32_t) (v >> 63);
    }
    uint32_t keep = 0u - (uint32_t) (top < borrow); /* all ones: it was already smaller */
    for (int i = 0; i < n; i++) r[i] = (t[i] & keep) | (d[i] & ~keep);
}

/* r = a * b / 2^(32n) mod m */
static void mul(Num r, const Num a, const Num b, const Num m, uint32_t inv, int n) {
    uint32_t t[MAX_WORDS + 2] = {0};
    for (int i = 0; i < n; i++) {
        uint64_t c = 0;
        for (int j = 0; j < n; j++) {
            c += (uint64_t) a[i] * b[j] + t[j];
            t[j] = (uint32_t) c;
            c >>= 32;
        }
        c += t[n];
        t[n] = (uint32_t) c;
        t[n + 1] = (uint32_t) (c >> 32);
        uint32_t q = t[0] * inv;
        c = ((uint64_t) q * m[0] + t[0]) >> 32;
        for (int j = 1; j < n; j++) {
            c += (uint64_t) q * m[j] + t[j];
            t[j - 1] = (uint32_t) c;
            c >>= 32;
        }
        c += t[n];
        t[n - 1] = (uint32_t) c;
        t[n] = t[n + 1] + (uint32_t) (c >> 32);
    }
    reduce(r, t, t[n], m, n);
}

/* all numbers big-endian; len: bytes of out, base and mod (a multiple of 4, at most 256); mod odd, base below it */
int32_t hb_modpow(void* out, const void* base, const void* exp, int32_t expLen, const void* mod, int32_t len) {
    int n = len / 4;
    if (len <= 0 || len % 4 || n > MAX_WORDS || expLen <= 0 || !(((const uint8_t*) mod)[len - 1] & 1)) return 0;
    Num* pow = (Num*) malloc(16 * sizeof(Num));
    if (!pow) return 0;
    Num m, x, r2, got;
    load(m, (const uint8_t*) mod, n);
    load(x, (const uint8_t*) base, n);
    uint32_t inv = m[0]; /* -1/m mod 2^32 */
    for (int i = 0; i < 4; i++) inv *= 2 - m[0] * inv;
    inv = 0u - inv;

    memset(r2, 0, sizeof(r2)); /* 2^(64n) mod m, by doubling 1 */
    r2[0] = 1;
    for (int i = 0; i < 64 * n; i++) {
        uint32_t top = r2[n - 1] >> 31;
        for (int j = n - 1; j > 0; j--) r2[j] = r2[j] << 1 | r2[j - 1] >> 31;
        r2[0] <<= 1;
        reduce(r2, r2, top, m, n);
    }
    memset(got, 0, sizeof(got));
    got[0] = 1;
    mul(pow[0], got, r2, m, inv, n);
    mul(pow[1], x, r2, m, inv, n);
    for (int i = 2; i < 16; i++) mul(pow[i], pow[i - 1], pow[1], m, inv, n);

    memcpy(x, pow[0], sizeof(x));
    for (int i = 0; i < 2 * expLen; i++) {
        uint8_t e = ((const uint8_t*) exp)[i / 2];
        e = i & 1 ? e & 15 : e >> 4;
        for (int k = 0; k < 4; k++) mul(x, x, x, m, inv, n);
        memset(r2, 0, sizeof(r2));
        for (uint32_t k = 0; k < 16; k++) { /* reads every one, so that how long it takes says nothing about the key */
            uint32_t pick = 0u - (uint32_t) (k == e);
            for (int j = 0; j < n; j++) r2[j] |= pow[k][j] & pick;
        }
        mul(x, x, r2, m, inv, n);
    }
    mul(x, x, got, m, inv, n);
    for (int i = 0; i < n; i++) {
        uint8_t* p = (uint8_t*) out + 4 * (n - 1 - i);
        p[0] = (uint8_t) (x[i] >> 24); p[1] = (uint8_t) (x[i] >> 16); p[2] = (uint8_t) (x[i] >> 8); p[3] = (uint8_t) x[i];
    }
    memset(pow, 0, 16 * sizeof(Num));
    free(pow);
    return 1;
}
