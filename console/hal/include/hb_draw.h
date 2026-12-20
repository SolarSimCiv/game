#pragma once
/* 2D drawing shared by the Wii and the PS Vita (hal/src/hb_draw.c): transforms, clips, shapes, strokes, gradients and
 * text turned into triangles on the screen. A console only has to draw those triangles. Drawing into a picture is done by
 * the processor (hal/src/hb_soft.c): the game only does that for a few small ones, once. */
#include "hb_hal.h"

#ifdef __cplusplus
extern "C" {
#endif

#define HB_TEX_ATLAS (-1) /* the letters: their shape is in the texture, their colour comes with the triangles */

typedef struct HbDrawVert { float x, y, u, v; } HbDrawVert;

typedef struct HbClip {
    int32_t x, y, w, h;   /* only inside this rectangle */
    int32_t whole;        /* ...which is the whole screen */
    int32_t shaped;       /* and inside this shape: */
    const HbVec2* tri;    /* its triangles, on the screen */
    int32_t n;            /* points, 3 each */
} HbClip;

/* what a console provides */
void hb_be_tris(int32_t tex, const HbDrawVert* v, int32_t n, uint32_t argb); /* tex 0: one colour */
void hb_be_clip(const HbClip* c);
void hb_be_tex_dims(int32_t tex, float* w, float* h); /* in memory, at least a pixel more each way than was asked for when made to be drawn into; 0 for no texture */
void hb_be_tex_size(int32_t tex, int32_t* w, int32_t* h); /* as asked for */
int32_t hb_be_tex_read(int32_t tex, uint8_t* rgba);   /* the whole texture, rows top to bottom; 0 if it can't */
void hb_be_tex_write(int32_t tex, const uint8_t* rgba);

/* what it calls */
void hb_draw_begin(int32_t screenW, int32_t screenH);
void hb_draw_flush_text(void);
void hb_draw_reclip(void);        /* the clip has to be given again before the next triangle */
void hb_draw_forget(int32_t tex); /* a texture is gone */

/* drawing by the processor: rgba pixels, colours not multiplied by their alpha */
typedef struct HbSoft {
    uint8_t* px;
    int32_t w, h;
    int32_t x0, y0, x1, y1; /* drawn only in here */
    uint8_t* mask;          /* and only where this isn't 0, when there is one */
} HbSoft;
void hb_soft_tris(HbSoft* s, const uint8_t* tex, int32_t tw, int32_t th, const HbDrawVert* v, int32_t n, uint32_t argb);
void hb_soft_clip(HbSoft* s, const HbClip* c, uint8_t* maskRoom); /* maskRoom: w * h bytes */

#ifdef __cplusplus
}
#endif
