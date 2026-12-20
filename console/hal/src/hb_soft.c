#include "hb_draw.h"
#include <math.h>
#include <string.h>

static float fmin3(float a, float b, float c) { float m = a < b ? a : b; return m < c ? m : c; }
static float fmax3(float a, float b, float c) { float m = a > b ? a : b; return m > c ? m : c; }

static void sample(const uint8_t* t, int32_t tw, int32_t th, float u, float v, float* out) {
    float x = u * (float) tw - 0.5f, y = v * (float) th - 0.5f;
    x = x < 0 ? 0 : x > (float) (tw - 1) ? (float) (tw - 1) : x;
    y = y < 0 ? 0 : y > (float) (th - 1) ? (float) (th - 1) : y;
    int32_t x0 = (int32_t) x, y0 = (int32_t) y, x1 = x0 + 1, y1 = y0 + 1;
    float fx = x - (float) x0, fy = y - (float) y0;
    if (x1 >= tw) x1 = tw - 1;
    if (y1 >= th) y1 = th - 1;
    const uint8_t *a = t + (y0 * tw + x0) * 4, *b = t + (y0 * tw + x1) * 4, *c = t + (y1 * tw + x0) * 4, *d = t + (y1 * tw + x1) * 4;
    for (int i = 0; i < 4; i++)
        out[i] = ((float) a[i] * (1 - fx) + (float) b[i] * fx) * (1 - fy) + ((float) c[i] * (1 - fx) + (float) d[i] * fx) * fy;
}

static void blend(uint8_t* d, float r, float g, float b, float a) { /* a: 0..1 */
    float da = (float) d[3] * (1.0f / 255.0f), oa = a + da * (1 - a);
    if (oa <= 0) return;
    float k = a / oa;
    d[0] = (uint8_t) ((float) d[0] + (r - (float) d[0]) * k + 0.5f);
    d[1] = (uint8_t) ((float) d[1] + (g - (float) d[1]) * k + 0.5f);
    d[2] = (uint8_t) ((float) d[2] + (b - (float) d[2]) * k + 0.5f);
    d[3] = (uint8_t) (oa * 255.0f + 0.5f);
}

/* every pixel whose middle is inside; one on the line between two triangles belongs to just one of them */
static int top_left(float dx, float dy) { return dy < 0 || (dy == 0 && dx > 0); }

void hb_soft_tris(HbSoft* s, const uint8_t* tex, int32_t tw, int32_t th, const HbDrawVert* v, int32_t n, uint32_t argb) {
    float ca = (float) (argb >> 24) / 255.0f, cr = (float) (argb >> 16 & 255), cg = (float) (argb >> 8 & 255), cb = (float) (argb & 255);
    for (int32_t i = 0; i + 2 < n; i += 3) {
        HbDrawVert a = v[i], b = v[i + 1], c = v[i + 2];
        double area = ((double) b.x - a.x) * ((double) c.y - a.y) - ((double) b.y - a.y) * ((double) c.x - a.x);
        if (!(fabs(area) > 1e-9) || !isfinite(area)) continue;
        if (area < 0) { HbDrawVert t = b; b = c; c = t; area = -area; }
        float lx = fmin3(a.x, b.x, c.x), hx = fmax3(a.x, b.x, c.x), ly = fmin3(a.y, b.y, c.y), hy = fmax3(a.y, b.y, c.y);
        if (hx <= (float) s->x0 || hy <= (float) s->y0 || lx >= (float) s->x1 || ly >= (float) s->y1) continue;
        int32_t x0 = lx > (float) s->x0 ? (int32_t) lx : s->x0, x1 = hx < (float) s->x1 ? (int32_t) hx + 1 : s->x1;
        int32_t y0 = ly > (float) s->y0 ? (int32_t) ly : s->y0, y1 = hy < (float) s->y1 ? (int32_t) hy + 1 : s->y1;
        if (x1 > s->x1) x1 = s->x1;
        if (y1 > s->y1) y1 = s->y1;
        int ia = top_left(c.x - b.x, c.y - b.y), ib = top_left(a.x - c.x, a.y - c.y), ic = top_left(b.x - a.x, b.y - a.y);
        double ax = -((double) c.y - b.y), bx = -((double) a.y - c.y), cx = -((double) b.y - a.y);
        for (int32_t y = y0; y < y1; y++) {
            double py = y + 0.5, px = x0 + 0.5;
            double ra = ((double) c.x - b.x) * (py - b.y) - ((double) c.y - b.y) * (px - b.x);
            double rb = ((double) a.x - c.x) * (py - c.y) - ((double) a.y - c.y) * (px - c.x);
            double rc = ((double) b.x - a.x) * (py - a.y) - ((double) b.y - a.y) * (px - a.x);
            uint8_t* d = s->px + (y * s->w + x0) * 4;
            for (int32_t x = x0; x < x1; x++, d += 4) {
                double k = x - x0, wa = ra + ax * k, wb = rb + bx * k, wc = rc + cx * k;
                if (wa < 0 || wb < 0 || wc < 0 || (wa == 0 && !ia) || (wb == 0 && !ib) || (wc == 0 && !ic)) continue;
                if (s->mask && !s->mask[y * s->w + x]) continue;
                if (!tex) { blend(d, cr, cg, cb, ca); continue; }
                float q[4], fa = (float) (wa / area), fb = (float) (wb / area), fc = (float) (wc / area);
                sample(tex, tw, th, fa * a.u + fb * b.u + fc * c.u, fa * a.v + fb * b.v + fc * c.v, q);
                blend(d, q[0] * cr / 255.0f, q[1] * cg / 255.0f, q[2] * cb / 255.0f, q[3] * ca / 255.0f);
            }
        }
    }
}

void hb_soft_clip(HbSoft* s, const HbClip* c, uint8_t* room) {
    s->x0 = c->x < 0 ? 0 : c->x;
    s->y0 = c->y < 0 ? 0 : c->y;
    s->x1 = c->x + c->w > s->w ? s->w : c->x + c->w;
    s->y1 = c->y + c->h > s->h ? s->h : c->y + c->h;
    s->mask = NULL;
    if (!c->shaped || !room) return;
    memset(room, 0, (size_t) s->w * (size_t) s->h);
    for (int32_t i = 0; i + 2 < c->n; i += 3) {
        HbVec2 p[3] = { c->tri[i], c->tri[i + 1], c->tri[i + 2] };
        float ly = fmin3(p[0].y, p[1].y, p[2].y), hy = fmax3(p[0].y, p[1].y, p[2].y);
        if (!(hy > (float) s->y0) || !(ly < (float) s->y1)) continue;
        int32_t y0 = ly > (float) s->y0 ? (int32_t) ly : s->y0, y1 = hy < (float) s->y1 ? (int32_t) hy + 1 : s->y1;
        if (y1 > s->y1) y1 = s->y1;
        for (int32_t y = y0; y < y1; y++) {
            float py = (float) y + 0.5f, l = 1e9f, r = -1e9f;
            for (int k = 0; k < 3; k++) {
                HbVec2 a = p[k], b = p[(k + 1) % 3];
                if ((a.y <= py) == (b.y <= py)) continue;
                float x = a.x + (b.x - a.x) * (py - a.y) / (b.y - a.y);
                if (x < l) l = x;
                if (x > r) r = x;
            }
            if (l > r) continue;
            int32_t x0 = l < (float) s->x0 ? s->x0 : l > (float) s->x1 ? s->x1 : (int32_t) ceilf(l - 0.5f);
            int32_t x1 = r > (float) s->x1 ? s->x1 : r < (float) s->x0 ? s->x0 : (int32_t) ceilf(r - 0.5f);
            if (x0 < s->x0) x0 = s->x0;
            if (x1 > s->x1) x1 = s->x1;
            if (x1 > x0) memset(room + y * s->w + x0, 1, (size_t) (x1 - x0));
        }
    }
    s->mask = room;
}
