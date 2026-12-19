#include "hb_hal.h"
#define STB_IMAGE_IMPLEMENTATION
#define STBI_ONLY_PNG
#define STBI_NO_STDIO
#include "../third_party/stb_image.h"
#include <stdlib.h>

uint8_t* hb_png_decode_rgba(const uint8_t* png, int32_t len, int32_t* outW, int32_t* outH) {
    if (!png || len < 8) return NULL;
    int w = 0, h = 0, comp = 0;
    stbi_uc* rgba = stbi_load_from_memory(png, len, &w, &h, &comp, 4);
    if (!rgba) return NULL;
    if (outW) *outW = w;
    if (outH) *outH = h;
    return rgba;
}
