#include "hb_hal.h"
#include <png.h>
#include <stdlib.h>
#include <string.h>

typedef struct PngMemReader {
    const uint8_t* data;
    size_t size;
    size_t pos;
} PngMemReader;

static void png_read_mem(png_structp png_ptr, png_bytep out, png_size_t len) {
    PngMemReader* r = (PngMemReader*) png_get_io_ptr(png_ptr);
    if (r->pos + len > r->size) {
        png_error(png_ptr, "EOF");
        return;
    }
    memcpy(out, r->data + r->pos, len);
    r->pos += len;
}

uint8_t* hb_png_decode_rgba(const uint8_t* png, int32_t len, int32_t* outW, int32_t* outH) {
    if (!png || len < 8 || png_sig_cmp(png, 0, 8) != 0) return NULL;
    png_structp pp = png_create_read_struct(PNG_LIBPNG_VER_STRING, NULL, NULL, NULL);
    if (!pp) return NULL;
    png_infop info = png_create_info_struct(pp);
    if (!info) { png_destroy_read_struct(&pp, NULL, NULL); return NULL; }
    if (setjmp(png_jmpbuf(pp))) { png_destroy_read_struct(&pp, &info, NULL); return NULL; }

    PngMemReader reader = { png, (size_t) len, 0 };
    png_set_read_fn(pp, &reader, png_read_mem);
    png_read_info(pp, info);

    png_uint_32 w = png_get_image_width(pp, info);
    png_uint_32 h = png_get_image_height(pp, info);
    png_byte color = png_get_color_type(pp, info);
    png_byte depth = png_get_bit_depth(pp, info);

    if (depth == 16) png_set_strip_16(pp);
    if (color == PNG_COLOR_TYPE_PALETTE) png_set_palette_to_rgb(pp);
    if (color == PNG_COLOR_TYPE_GRAY && depth < 8) png_set_expand_gray_1_2_4_to_8(pp);
    if (png_get_valid(pp, info, PNG_INFO_tRNS)) png_set_tRNS_to_alpha(pp);
    if (color == PNG_COLOR_TYPE_RGB || color == PNG_COLOR_TYPE_GRAY || color == PNG_COLOR_TYPE_PALETTE)
        png_set_filler(pp, 0xFF, PNG_FILLER_AFTER);
    if (color == PNG_COLOR_TYPE_GRAY || color == PNG_COLOR_TYPE_GRAY_ALPHA)
        png_set_gray_to_rgb(pp);
    png_read_update_info(pp, info);

    uint8_t* rgba = (uint8_t*) malloc((size_t) w * (size_t) h * 4);
    png_bytep* rows = (png_bytep*) malloc((size_t) h * sizeof(png_bytep));
    if (!rgba || !rows) {
        free(rgba); free(rows);
        png_destroy_read_struct(&pp, &info, NULL);
        return NULL;
    }
    for (png_uint_32 y = 0; y < h; y++) rows[y] = rgba + y * w * 4;
    png_read_image(pp, rows);
    free(rows);
    png_destroy_read_struct(&pp, &info, NULL);
    if (outW) *outW = (int32_t) w;
    if (outH) *outH = (int32_t) h;
    return rgba;
}
