/*
 * Small self-contained gzip for game messages: one implementation for every console, because the Xbox build has no zlib.
 * Reads anything java.util.zip.GZIPOutputStream writes; writes LZ77 with fixed Huffman codes, which Java reads back.
 */
#include "hb_gzip.h"
#include <stdlib.h>
#include <string.h>

/* ------------------------------------------------------------------ CRC-32 */
static uint32_t crc_of(const uint8_t* p, size_t n) {
    static const uint32_t t[16] = {
        0x00000000, 0x1db71064, 0x3b6e20c8, 0x26d930ac, 0x76dc4190, 0x6b6b51f4, 0x4db26158, 0x5005713c,
        0xedb88320, 0xf00f9344, 0xd6d6a3e8, 0xcb61b38c, 0x9b64c2b0, 0x86d3d2d4, 0xa00ae278, 0xbdbdf21c};
    uint32_t c = 0xffffffffu;
    while (n--) {
        c ^= *p++;
        c = t[c & 15] ^ (c >> 4);
        c = t[c & 15] ^ (c >> 4);
    }
    return ~c;
}

static uint32_t le32(const uint8_t* p) {
    return (uint32_t) p[0] | (uint32_t) p[1] << 8 | (uint32_t) p[2] << 16 | (uint32_t) p[3] << 24;
}

static const uint16_t LEN_BASE[29] = {3, 4, 5, 6, 7, 8, 9, 10, 11, 13, 15, 17, 19, 23, 27, 31, 35, 43, 51, 59, 67, 83, 99, 115, 131, 163, 195, 227, 258};
static const uint8_t LEN_EXTRA[29] = {0, 0, 0, 0, 0, 0, 0, 0, 1, 1, 1, 1, 2, 2, 2, 2, 3, 3, 3, 3, 4, 4, 4, 4, 5, 5, 5, 5, 0};
static const uint16_t DIST_BASE[30] = {1, 2, 3, 4, 5, 7, 9, 13, 17, 25, 33, 49, 65, 97, 129, 193, 257, 385, 513, 769, 1025, 1537, 2049, 3073, 4097, 6145, 8193, 12289, 16385, 24577};
static const uint8_t DIST_EXTRA[30] = {0, 0, 0, 0, 1, 1, 2, 2, 3, 3, 4, 4, 5, 5, 6, 6, 7, 7, 8, 8, 9, 9, 10, 10, 11, 11, 12, 12, 13, 13};

static uint32_t reverse(uint32_t v, int bits) {
    uint32_t r = 0;
    while (bits--) { r = r << 1 | (v & 1); v >>= 1; }
    return r;
}

/* ------------------------------------------------------------------ reading */
#define FAST 10

typedef struct Huff {
    uint16_t fast[1 << FAST]; /* symbol | length << 9, 0 = longer than FAST bits (or no such code) */
    uint16_t count[16], symbol[288];
} Huff;

typedef struct In {
    const uint8_t* p;
    const uint8_t* end;
    uint32_t hold;
    int bits, bad;
} In;

static void fill(In* in) {
    while (in->bits <= 24) {
        if (in->p < in->end) in->hold |= (uint32_t) *in->p++ << in->bits;
        else if (in->p - in->end > 8) { in->bad = 1; return; }
        else in->p++; /* a few zero bytes past the end are fine; using them is caught by the size and CRC checks */
        in->bits += 8;
    }
}

static uint32_t take(In* in, int n) {
    if (n == 0) return 0;
    if (in->bits < n) fill(in);
    uint32_t v = in->hold & ((1u << n) - 1);
    in->hold >>= n;
    in->bits -= n;
    return v;
}

static int build(Huff* h, const uint8_t* len, int n) {
    uint16_t offs[16];
    uint32_t next[16];
    memset(h->fast, 0, sizeof(h->fast));
    memset(h->count, 0, sizeof(h->count));
    for (int i = 0; i < n; i++) h->count[len[i]]++;
    h->count[0] = 0;
    int left = 1;
    for (int l = 1; l < 16; l++) {
        left = left * 2 - h->count[l];
        if (left < 0) return 0; /* more codes than fit */
    }
    offs[1] = 0;
    uint32_t code = 0;
    for (int l = 1; l < 16; l++) {
        code = (code + (l > 1 ? h->count[l - 1] : 0)) << 1;
        next[l] = code;
        if (l < 15) offs[l + 1] = (uint16_t) (offs[l] + h->count[l]);
    }
    for (int i = 0; i < n; i++) {
        int l = len[i];
        if (!l) continue;
        h->symbol[offs[l]++] = (uint16_t) i;
        uint32_t c = next[l]++;
        if (l <= FAST) for (uint32_t r = reverse(c, l); r < (1u << FAST); r += 1u << l) h->fast[r] = (uint16_t) (i | l << 9);
    }
    return 1;
}

static int symbol(In* in, const Huff* h) {
    if (in->bits < 15) fill(in);
    uint16_t f = h->fast[in->hold & ((1 << FAST) - 1)];
    if (f) {
        in->hold >>= f >> 9;
        in->bits -= f >> 9;
        return f & 511;
    }
    int code = 0, first = 0, index = 0;
    for (int l = 1; l < 16; l++) {
        code |= (int) (in->hold >> (l - 1) & 1);
        int c = h->count[l];
        if (code - c < first) {
            in->hold >>= l;
            in->bits -= l;
            return h->symbol[index + (code - first)];
        }
        index += c;
        first = (first + c) << 1;
        code <<= 1;
    }
    return -1;
}

static int dynamic(In* in, Huff* lit, Huff* dist) {
    static const uint8_t ORDER[19] = {16, 17, 18, 0, 8, 7, 9, 6, 10, 5, 11, 4, 12, 3, 13, 2, 14, 1, 15};
    uint8_t len[320];
    int nl = (int) take(in, 5) + 257, nd = (int) take(in, 5) + 1, nc = (int) take(in, 4) + 4;
    if (nl > 286 || nd > 30) return 0;
    memset(len, 0, sizeof(len));
    for (int i = 0; i < nc; i++) len[ORDER[i]] = (uint8_t) take(in, 3);
    if (!build(lit, len, 19)) return 0;
    memset(len, 0, sizeof(len));
    for (int i = 0; i < nl + nd;) {
        int s = symbol(in, lit);
        if (s < 0 || in->bad) return 0;
        if (s < 16) { len[i++] = (uint8_t) s; continue; }
        int prev = 0, rep;
        if (s == 16) {
            if (!i) return 0;
            prev = len[i - 1];
            rep = 3 + (int) take(in, 2);
        } else rep = s == 17 ? 3 + (int) take(in, 3) : 11 + (int) take(in, 7);
        if (i + rep > nl + nd) return 0;
        while (rep--) len[i++] = (uint8_t) prev;
    }
    return build(lit, len, nl) && build(dist, len + nl, nd);
}

static int inflate_into(In* in, uint8_t* out, size_t cap) {
    size_t n = 0;
    Huff* lit = (Huff*) malloc(sizeof(Huff) * 2);
    if (!lit) return 0;
    Huff* dist = lit + 1;
    int last = 0, ok = 0;
    while (!last) {
        last = (int) take(in, 1);
        int type = (int) take(in, 2);
        if (type == 0) {
            take(in, in->bits & 7);
            uint32_t len = take(in, 16), inv = take(in, 16);
            if ((len ^ 0xffff) != inv || len > cap - n) goto done;
            while (len--) out[n++] = (uint8_t) take(in, 8);
            if (in->bad) goto done;
            continue;
        }
        if (type == 1) {
            uint8_t l[288], d[30];
            for (int i = 0; i < 288; i++) l[i] = i < 144 ? 8 : i < 256 ? 9 : i < 280 ? 7 : 8;
            memset(d, 5, sizeof(d));
            build(lit, l, 288);
            build(dist, d, 30);
        } else if (type != 2 || !dynamic(in, lit, dist)) goto done;
        for (;;) {
            int s = symbol(in, lit);
            if (s < 0 || in->bad) goto done;
            if (s < 256) {
                if (n >= cap) goto done;
                out[n++] = (uint8_t) s;
                continue;
            }
            if (s == 256) break;
            if ((s -= 257) >= 29) goto done;
            size_t len = LEN_BASE[s] + take(in, LEN_EXTRA[s]);
            int ds = symbol(in, dist);
            if (ds < 0 || ds >= 30) goto done;
            size_t back = DIST_BASE[ds] + take(in, DIST_EXTRA[ds]);
            if (back > n || len > cap - n) goto done;
            for (const uint8_t* from = out + n - back; len--;) out[n++] = *from++;
        }
    }
    ok = n == cap;
done:
    free(lit);
    return ok;
}

uint8_t* hb_gunzip(const uint8_t* gz, int32_t len, int32_t maxOut, int32_t* outLen) {
    if (!gz || len < 18 || gz[0] != 0x1f || gz[1] != 0x8b || gz[2] != 8) return NULL;
    int flags = gz[3];
    int32_t at = 10, end = len - 8;
    if (flags & 4) at += 2 + (at + 2 <= end ? gz[at] | gz[at + 1] << 8 : 0);
    for (int f = 8; f <= 16; f <<= 1) {
        if (!(flags & f)) continue;
        while (at < end && gz[at]) at++;
        at++;
    }
    if (flags & 2) at += 2;
    if (at >= end) return NULL;
    uint32_t size = le32(gz + end + 4);
    if (size > (uint32_t) maxOut) return NULL;
    uint8_t* out = (uint8_t*) malloc(size + 1u);
    if (!out) return NULL;
    In in = {gz + at, gz + end, 0, 0, 0};
    if (!inflate_into(&in, out, size) || crc_of(out, size) != le32(gz + end)) {
        free(out);
        return NULL;
    }
    out[size] = 0;
    *outLen = (int32_t) size;
    return out;
}

/* ------------------------------------------------------------------ writing */
typedef struct Out {
    uint8_t* p;
    uint32_t hold;
    int bits;
} Out;

static void put(Out* o, uint32_t v, int n) {
    o->hold |= v << o->bits;
    o->bits += n;
    while (o->bits >= 8) {
        *o->p++ = (uint8_t) o->hold;
        o->hold >>= 8;
        o->bits -= 8;
    }
}

static void put_lit(Out* o, int s) {
    if (s < 144) put(o, reverse((uint32_t) (0x30 + s), 8), 8);
    else if (s < 256) put(o, reverse((uint32_t) (0x190 + s - 144), 9), 9);
    else if (s < 280) put(o, reverse((uint32_t) (s - 256), 7), 7);
    else put(o, reverse((uint32_t) (0xc0 + s - 280), 8), 8);
}

#define HASH_BITS 13
#define WINDOW 32768
#define CHAIN 12

static uint32_t hash3(const uint8_t* p) {
    return ((uint32_t) p[0] | (uint32_t) p[1] << 8 | (uint32_t) p[2] << 16) * 2654435761u >> (32 - HASH_BITS);
}

uint8_t* hb_gzip(const uint8_t* data, int32_t len, int32_t* outLen) {
    if (len < 0) return NULL;
    int32_t* head = (int32_t*) malloc(sizeof(int32_t) * ((1 << HASH_BITS) + WINDOW));
    uint8_t* out = (uint8_t*) malloc((size_t) len + (size_t) len / 8 + 64); /* a literal is at most 9 bits */
    if (!head || !out) {
        free(head);
        free(out);
        return NULL;
    }
    int32_t* prev = head + (1 << HASH_BITS);
    for (int i = 0; i < 1 << HASH_BITS; i++) head[i] = -1;
    static const uint8_t HEADER[10] = {0x1f, 0x8b, 8, 0, 0, 0, 0, 0, 0, 0xff};
    memcpy(out, HEADER, 10);
    Out o = {out + 10, 0, 0};
    put(&o, 1, 1);
    put(&o, 1, 2);
    for (int32_t i = 0; i < len;) {
        int32_t best = 0, dist = 0;
        if (i + 3 <= len) {
            int32_t max = len - i < 258 ? len - i : 258;
            int32_t c = head[hash3(data + i)];
            for (int k = 0; k < CHAIN && c >= 0 && i - c < WINDOW; k++) {
                int32_t m = 0;
                while (m < max && data[c + m] == data[i + m]) m++;
                if (m > best) {
                    best = m;
                    dist = i - c;
                    if (m == max) break;
                }
                c = prev[c & (WINDOW - 1)];
            }
        }
        int32_t step = best >= 3 ? best : 1;
        if (best >= 3) {
            int s = 28, d = 29;
            while (LEN_BASE[s] > best) s--;
            while (DIST_BASE[d] > dist) d--;
            put_lit(&o, 257 + s);
            put(&o, (uint32_t) (best - LEN_BASE[s]), LEN_EXTRA[s]);
            put(&o, reverse((uint32_t) d, 5), 5);
            put(&o, (uint32_t) (dist - DIST_BASE[d]), DIST_EXTRA[d]);
        } else put_lit(&o, data[i]);
        while (step--) {
            if (i + 3 <= len) {
                uint32_t h = hash3(data + i);
                prev[i & (WINDOW - 1)] = head[h];
                head[h] = i;
            }
            i++;
        }
    }
    put_lit(&o, 256);
    if (o.bits) put(&o, 0, 8 - o.bits);
    uint32_t tail[2] = {crc_of(data, (size_t) len), (uint32_t) len};
    for (int i = 0; i < 8; i++) *o.p++ = (uint8_t) (tail[i >> 2] >> (8 * (i & 3)));
    free(head);
    *outLen = (int32_t) (o.p - out);
    return out;
}

int32_t hb_inflate_raw(const void* src, int32_t srcLen, void* dst, int32_t dstLen) {
    if (!src || srcLen < 0 || !dst || dstLen < 0) return 0;
    if (dstLen == 0) return 1;
    In in = { (const uint8_t*) src, (const uint8_t*) src + srcLen, 0, 0, 0 };
    return inflate_into(&in, (uint8_t*) dst, (size_t) dstLen) ? 1 : 0;
}

int32_t hb_crc32(const void* data, int32_t len) {
    if (!data || len <= 0) return 0;
    return (int32_t) crc_of((const uint8_t*) data, (size_t) len);
}
