/*
 * Portable SolarSimCiv Net.PROTO = 76 framing helpers (shared by Wii, Vita, Xbox UWP, Apple).
 * Wire format: 4-byte big-endian payload length + 1-byte flags + UTF-8 ("type\nbody").
 * LAN discovery: UDP 47615 ("SSCIV1" magic). LAN game: TCP 47616. Relay: TCP 47620 ("SSCIVR1").
 */
#include "hb_hal.h"
#include <stdint.h>
#include <string.h>

#define HB_NET_DISC_PORT  47615
#define HB_NET_GAME_PORT  47616
#define HB_NET_RELAY_PORT 47620
#define HB_NET_PROTO      76
#define HB_NET_MAX_FRAME  (2 * 1024 * 1024)

int32_t hb_net_encode_frame(uint8_t* out, int32_t outCap, uint8_t flags, const uint8_t* payload, int32_t len) {
    if (!out || len < 0 || len > HB_NET_MAX_FRAME || outCap < len + 5) return -1;
    uint32_t total = (uint32_t) (len + 1);
    out[0] = (uint8_t) ((total >> 24) & 0xFF);
    out[1] = (uint8_t) ((total >> 16) & 0xFF);
    out[2] = (uint8_t) ((total >> 8) & 0xFF);
    out[3] = (uint8_t) (total & 0xFF);
    out[4] = flags;
    if (len > 0 && payload) memcpy(out + 5, payload, (size_t) len);
    return len + 5;
}

int32_t hb_net_decode_frame_header(const uint8_t* hdr5, uint8_t* outFlags, int32_t* outPayloadLen) {
    if (!hdr5 || !outFlags || !outPayloadLen) return 0;
    uint32_t total = ((uint32_t) hdr5[0] << 24) | ((uint32_t) hdr5[1] << 16)
                   | ((uint32_t) hdr5[2] << 8)  | (uint32_t) hdr5[3];
    if (total < 1 || total > (uint32_t) (HB_NET_MAX_FRAME + 1)) return 0;
    *outFlags = hdr5[4];
    *outPayloadLen = (int32_t) (total - 1);
    return 1;
}

int32_t hb_net_build_disc_probe(char* out, int32_t outCap, const char* code) {
    if (!out || outCap < 32) return 0;
    const char* c = (code && code[0]) ? code : "*";
    size_t n = strlen("SSCIV1?") + strlen(c);
    if ((int32_t) n >= outCap) return 0;
    memcpy(out, "SSCIV1?", 7);
    memcpy(out + 7, c, strlen(c) + 1);
    return (int32_t) n;
}

int32_t hb_net_build_relay_list(char* out, int32_t outCap) {
    static const char kList[] = "SSCIVR1 LIST\n";
    if (!out || outCap < (int32_t) sizeof(kList)) return 0;
    memcpy(out, kList, sizeof(kList));
    return (int32_t) (sizeof(kList) - 1);
}
