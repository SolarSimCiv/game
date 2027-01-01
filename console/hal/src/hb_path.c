#include "hb_hal.h"
#include <math.h>
#include <stdlib.h>
#include <string.h>

/* how many pixels one unit of the path is: points are as close together as the screen needs, whatever the units */
static float g_px = 1.0f;

static void push_pt(HbVec2* outPts, int32_t* count, int32_t maxPts, float x, float y) {
    if (*count >= maxPts) return;
    if (*count > 0) {
        float dx = x - outPts[*count - 1].x;
        float dy = y - outPts[*count - 1].y;
        if ((dx * dx + dy * dy) * g_px * g_px < 0.02f) return;
    }
    outPts[*count].x = x;
    outPts[*count].y = y;
    (*count)++;
}

static void flatten_quad(HbVec2* outPts, int32_t* count, int32_t maxPts,
                         float x0, float y0, float cx, float cy, float x1, float y1) {
    float dx = fabsf(x0 - 2.0f * cx + x1) + fabsf(y0 - 2.0f * cy + y1);
    int steps = 1 + (int) (sqrtf(dx * g_px) * 1.15f); /* never more than a fifth of a pixel off the curve */
    if (steps > 20) steps = 20;
    for (int i = 1; i <= steps; i++) {
        float t = (float) i / (float) steps;
        float mt = 1.0f - t;
        float x = mt * mt * x0 + 2.0f * mt * t * cx + t * t * x1;
        float y = mt * mt * y0 + 2.0f * mt * t * cy + t * t * y1;
        push_pt(outPts, count, maxPts, x, y);
    }
}

static void flatten_cubic(HbVec2* outPts, int32_t* count, int32_t maxPts,
                          float x0, float y0, float c1x, float c1y,
                          float c2x, float c2y, float x1, float y1) {
    float d1 = fabsf(x0 - 2.0f * c1x + c2x) + fabsf(y0 - 2.0f * c1y + c2y);
    float d2 = fabsf(c1x - 2.0f * c2x + x1) + fabsf(c1y - 2.0f * c2y + y1);
    int steps = (int) (sqrtf((d1 > d2 ? d1 : d2) * g_px) * 1.3f);
    if (steps < 4) { /* tiny curves: never more than a sixth of a pixel off */
        steps = 1 + (int) (sqrtf((d1 > d2 ? d1 : d2) * g_px) * 2.2f);
        if (steps < 2) steps = 2;
        if (steps > 4) steps = 4;
    }
    if (steps > 24) steps = 24;
    for (int i = 1; i <= steps; i++) {
        float t = (float) i / (float) steps;
        float mt = 1.0f - t;
        float mt2 = mt * mt, t2 = t * t;
        float x = mt2 * mt * x0 + 3.0f * mt2 * t * c1x + 3.0f * mt * t2 * c2x + t2 * t * x1;
        float y = mt2 * mt * y0 + 3.0f * mt2 * t * c1y + 3.0f * mt * t2 * c2y + t2 * t * y1;
        push_pt(outPts, count, maxPts, x, y);
    }
}

int32_t hb_path_flatten(const uint8_t* ops, int32_t opCount, const float* coords,
                        HbVec2* outPts, int32_t maxPts,
                        int32_t* outStarts, int32_t* outLens, uint8_t* outClosed, int32_t maxContours) {
    if (!ops || opCount <= 0 || !coords || !outPts || !outStarts || !outLens || !outClosed) return 0;
    int32_t ptCount = 0;
    int32_t cCount = 0;
    int32_t ci = 0;
    int32_t curStart = -1;
    float curX = 0.0f, curY = 0.0f;

    for (int32_t i = 0; i < opCount; i++) {
        uint8_t op = ops[i];
        if (op == HB_PATH_MOVE) {
            if (curStart >= 0 && ptCount - curStart >= 2 && cCount < maxContours) {
                outStarts[cCount] = curStart;
                outLens[cCount] = ptCount - curStart;
                outClosed[cCount] = 0;
                cCount++;
            }
            curX = coords[ci++];
            curY = coords[ci++];
            curStart = ptCount;
            push_pt(outPts, &ptCount, maxPts, curX, curY);
        } else if (op == HB_PATH_LINE) {
            float x = coords[ci++], y = coords[ci++];
            if (curStart < 0) curStart = ptCount;
            push_pt(outPts, &ptCount, maxPts, x, y);
            curX = x; curY = y;
        } else if (op == HB_PATH_QUAD) {
            float cx = coords[ci++], cy = coords[ci++];
            float x = coords[ci++], y = coords[ci++];
            if (curStart < 0) { curStart = ptCount; push_pt(outPts, &ptCount, maxPts, curX, curY); }
            flatten_quad(outPts, &ptCount, maxPts, curX, curY, cx, cy, x, y);
            curX = x; curY = y;
        } else if (op == HB_PATH_CUBIC) {
            float c1x = coords[ci++], c1y = coords[ci++];
            float c2x = coords[ci++], c2y = coords[ci++];
            float x = coords[ci++], y = coords[ci++];
            if (curStart < 0) { curStart = ptCount; push_pt(outPts, &ptCount, maxPts, curX, curY); }
            flatten_cubic(outPts, &ptCount, maxPts, curX, curY, c1x, c1y, c2x, c2y, x, y);
            curX = x; curY = y;
        } else if (op == HB_PATH_CLOSE) {
            if (curStart >= 0 && ptCount - curStart >= 2 && cCount < maxContours) {
                outStarts[cCount] = curStart;
                outLens[cCount] = ptCount - curStart;
                outClosed[cCount] = 1;
                cCount++;
                curX = outPts[curStart].x;
                curY = outPts[curStart].y;
            }
            curStart = -1;
        }
    }
    if (curStart >= 0 && ptCount - curStart >= 2 && cCount < maxContours) {
        outStarts[cCount] = curStart;
        outLens[cCount] = ptCount - curStart;
        outClosed[cCount] = 0;
        cCount++;
    }
    return cCount;
}

int32_t hb_path_flatten_at(float pxPerUnit, const uint8_t* ops, int32_t opCount, const float* coords,
                           HbVec2* outPts, int32_t maxPts,
                           int32_t* outStarts, int32_t* outLens, uint8_t* outClosed, int32_t maxContours) {
    g_px = pxPerUnit > 1e-9f ? pxPerUnit : 1e-9f;
    int32_t n = hb_path_flatten(ops, opCount, coords, outPts, maxPts, outStarts, outLens, outClosed, maxContours);
    g_px = 1.0f;
    return n;
}

/* ---- filling any shape: several outlines, holes, outlines that cross themselves. The sides are walked from top to
 * bottom, and every stretch between two of them that is inside becomes a trapezoid (two triangles) ---- */
typedef struct FillEdge { float x0, y0, x1, y1, k, at; int32_t dir; } FillEdge;
typedef struct FillSpan { int32_t l, r; float y; } FillSpan;

/* An outline goes down and up again, so its points come in a few long runs that are in order already (or the other way
 * round): those are found and merged, which is several times quicker than qsort. Equal ones keep their order. */
typedef struct FillKey { float y; int32_t of; } FillKey;
static FillKey* sorted(FillKey* a, FillKey* b, int32_t n) {
    int32_t runs = 0;
    for (int32_t i = 0; i < n; runs++) {
        int32_t s = i++;
        if (i < n && a[i].y < a[s].y) {
            while (i < n && a[i].y < a[i - 1].y) i++;
            for (int32_t l = s, r = i - 1; l < r; l++, r--) { FillKey t = a[l]; a[l] = a[r]; a[r] = t; }
        } else while (i < n && a[i].y >= a[i - 1].y) i++;
    }
    while (runs > 1) {
        runs = 0;
        for (int32_t i = 0; i < n; runs++) {
            int32_t l = i, m = l + 1;
            while (m < n && a[m].y >= a[m - 1].y) m++;
            int32_t r = m, e = m;
            if (e < n) { e++; while (e < n && a[e].y >= a[e - 1].y) e++; }
            int32_t lt = m;
            while (l < lt && r < e) b[i++] = a[r].y < a[l].y ? a[r++] : a[l++];
            while (l < lt) b[i++] = a[l++];
            while (r < e) b[i++] = a[r++];
        }
        FillKey* t = a; a = b; b = t;
    }
    return a;
}
static float edge_x(const FillEdge* e, float y) { return y <= e->y0 ? e->x0 : y >= e->y1 ? e->x1 : e->x0 + (y - e->y0) * e->k; }
static int32_t put_span(const FillEdge* e, FillSpan s, float y, HbVec2* out, int32_t n, int32_t max) {
    if (!(y > s.y) || n + 6 > max) return n;
    HbVec2 a = { edge_x(&e[s.l], s.y), s.y }, b = { edge_x(&e[s.r], s.y), s.y };
    HbVec2 c = { edge_x(&e[s.r], y), y }, d = { edge_x(&e[s.l], y), y };
    if (b.x > a.x) { out[n++] = a; out[n++] = b; out[n++] = c; }
    if (c.x > d.x) { out[n++] = a; out[n++] = c; out[n++] = d; }
    return n;
}
static int convex(const HbVec2* p, int32_t n) {
    int turn = 0, flips = 0, last = 0;
    for (int32_t i = 0; i < n; i++) {
        HbVec2 a = p[i], b = p[(i + 1) % n], c = p[(i + 2) % n];
        float z = (b.x - a.x) * (c.y - b.y) - (b.y - a.y) * (c.x - b.x);
        int way = b.x > a.x ? 1 : b.x < a.x ? -1 : 0;
        if (z > 0) { if (turn < 0) return 0; turn = 1; }
        else if (z < 0) { if (turn > 0) return 0; turn = -1; }
        if (way && last && way != last) flips++;
        if (way) last = way;
    }
    return turn && flips <= 2;
}

int32_t hb_path_fill(const HbVec2* pts, const int32_t* starts, const int32_t* lens, int32_t contours, int32_t evenOdd,
                     HbVec2* out, int32_t maxOut) {
    static FillEdge* e;
    static FillKey* keys; /* the sides by their upper ends, then the heights, then room for sorting */
    static int32_t* live;
    static FillSpan* spans;
    static int32_t cap;
    int32_t total = 0, real = 0, one = 0, n = 0;
    if (!pts || !out) return 0;
    for (int32_t c = 0; c < contours; c++) if (lens[c] >= 3) { total += lens[c]; real++; one = c; }
    if (!real) return 0;
    if (real == 1 && convex(pts + starts[one], lens[one])) {
        const HbVec2* p = pts + starts[one];
        for (int32_t i = 1; i + 1 < lens[one] && n + 3 <= maxOut; i++) { out[n++] = p[0]; out[n++] = p[i]; out[n++] = p[i + 1]; }
        return n;
    }
    if (total > cap) {
        free(e); free(keys); free(live); free(spans);
        cap = total + total / 2 + 64;
        e = (FillEdge*) malloc((size_t) cap * sizeof(*e));
        keys = (FillKey*) malloc((size_t) cap * 5 * sizeof(*keys));
        live = (int32_t*) malloc((size_t) cap * sizeof(*live));
        spans = (FillSpan*) malloc((size_t) cap * 2 * sizeof(*spans));
        if (!e || !keys || !live || !spans) {
            free(e); free(keys); free(live); free(spans);
            e = NULL; keys = NULL; live = NULL; spans = NULL; cap = 0;
            return 0;
        }
    }
    int32_t ne = 0, ny = 0, nl = 0, next = 0;
    FillKey *ord = keys, *ys = keys + cap, *room = keys + 3 * cap;
    for (int32_t c = 0; c < contours; c++) {
        if (lens[c] < 3) continue;
        int32_t end = -1; /* the point the last height is from */
        for (int32_t i = 0; i < lens[c]; i++) {
            HbVec2 a = pts[starts[c] + i], b = pts[starts[c] + (i + 1) % lens[c]];
            if (a.y == b.y || !isfinite(a.x + a.y + b.x + b.y)) continue;
            if (end != i) ys[ny++].y = a.y;
            ys[ny++].y = b.y;
            end = i + 1;
            FillEdge* d = &e[ne];
            d->dir = a.y < b.y ? 1 : -1;
            if (d->dir < 0) { HbVec2 t = a; a = b; b = t; }
            d->x0 = a.x; d->y0 = a.y; d->x1 = b.x; d->y1 = b.y;
            d->k = (b.x - a.x) / (b.y - a.y);
            ord[ne].y = a.y; ord[ne].of = ne;
            ne++;
        }
    }
    if (!ne) return 0;
    ys = sorted(ys, room, ny);
    FillKey* other = ys == room ? keys + cap : room;
    ord = sorted(ord, other, ne);
    int32_t u = 1;
    for (int32_t i = 1; i < ny; i++) if (ys[i].y > ys[u - 1].y) ys[u++].y = ys[i].y;
    FillSpan *was = spans, *now = spans + cap;
    int32_t nw = 0;
    for (int32_t k = 0; k + 1 < u; k++) {
        float ya = ys[k].y, yb = ys[k + 1].y, mid = ya + (yb - ya) * 0.5f;
        int32_t o = 0;
        for (int32_t i = 0; i < nl; i++) if (e[live[i]].y1 > ya) live[o++] = live[i];
        nl = o;
        while (next < ne && ord[next].y <= ya) live[nl++] = ord[next++].of;
        for (int32_t i = 0; i < nl; i++) { /* left to right; nearly in order already */
            int32_t v = live[i], j = i;
            e[v].at = edge_x(&e[v], mid);
            while (j > 0 && e[live[j - 1]].at > e[v].at) { live[j] = live[j - 1]; j--; }
            live[j] = v;
        }
        int32_t wind = 0, from = -1, nn = 0;
        for (int32_t i = 0; i < nl; i++) {
            int in = evenOdd ? wind & 1 : wind != 0;
            wind += evenOdd ? 1 : e[live[i]].dir;
            int still = evenOdd ? wind & 1 : wind != 0;
            if (!in && still) from = live[i];
            else if (in && !still) { now[nn].l = from; now[nn].r = live[i]; now[nn++].y = ya; }
        }
        for (int32_t i = 0; i < nw; i++) { /* a stretch between the same two sides goes on */
            int32_t j = i < nn && now[i].l == was[i].l && now[i].r == was[i].r ? i : 0;
            while (j < nn && (now[j].l != was[i].l || now[j].r != was[i].r)) j++;
            if (j < nn) now[j].y = was[i].y;
            else n = put_span(e, was[i], ya, out, n, maxOut);
        }
        FillSpan* t = was; was = now; now = t;
        nw = nn;
    }
    for (int32_t i = 0; i < nw; i++) n = put_span(e, was[i], ys[u - 1].y, out, n, maxOut);
    return n;
}

int32_t hb_path_round_rect(float l, float t, float r, float b, float rx, float ry,
                           HbVec2* outPts, int32_t maxPts) {
    if (!outPts || maxPts < 8 || r <= l || b <= t) return 0;
    float hw = (r - l) * 0.5f;
    float hh = (b - t) * 0.5f;
    if (rx < 0.0f) rx = 0.0f;
    if (ry < 0.0f) ry = 0.0f;
    if (rx > hw) rx = hw;
    if (ry > hh) ry = hh;
    if (rx < 0.5f || ry < 0.5f) {
        outPts[0] = (HbVec2){ l, t };
        outPts[1] = (HbVec2){ r, t };
        outPts[2] = (HbVec2){ r, b };
        outPts[3] = (HbVec2){ l, b };
        return 4;
    }
    int32_t segs = (int32_t) ((rx + ry) * 0.25f);
    if (segs < 4) segs = 4;
    if (segs > 8) segs = 8;
    int32_t n = 0;
    const float halfPi = 1.57079632679f;
    float cx[4] = { r - rx, r - rx, l + rx, l + rx };
    float cy[4] = { t + ry, b - ry, b - ry, t + ry };
    float a0[4] = { -halfPi, 0.0f, halfPi, halfPi * 2.0f };
    for (int corner = 0; corner < 4; corner++) {
        for (int s = 0; s <= segs && n < maxPts; s++) {
            float a = a0[corner] + halfPi * ((float) s / (float) segs);
            outPts[n].x = cx[corner] + cosf(a) * rx;
            outPts[n].y = cy[corner] + sinf(a) * ry;
            n++;
        }
    }
    return n;
}

static float tri_cross(HbVec2 a, HbVec2 b, HbVec2 c) {
    return (b.x - a.x) * (c.y - a.y) - (b.y - a.y) * (c.x - a.x);
}

static int pt_in_tri(HbVec2 p, HbVec2 a, HbVec2 b, HbVec2 c) {
    float c1 = tri_cross(a, b, p);
    float c2 = tri_cross(b, c, p);
    float c3 = tri_cross(c, a, p);
    return (c1 >= -1e-5f && c2 >= -1e-5f && c3 >= -1e-5f);
}

int32_t hb_path_triangulate(const HbVec2* pts, int32_t n, int32_t* outIdx, int32_t maxIdx) {
    if (!pts || !outIdx || n < 3 || maxIdx < 3) return 0;
    /* Strip closing duplicate if present */
    if (n > 3) {
        float dx = pts[n - 1].x - pts[0].x;
        float dy = pts[n - 1].y - pts[0].y;
        if (dx * dx + dy * dy < 1e-4f) n--;
    }
    if (n == 3) {
        outIdx[0] = 0; outIdx[1] = 1; outIdx[2] = 2;
        return 3;
    }
    /* Compute signed area to determine winding (positive = CCW in math coords) */
    float area = 0.0f;
    for (int32_t i = 0; i < n; i++) {
        HbVec2 a = pts[i];
        HbVec2 b = pts[(i + 1) % n];
        area += a.x * b.y - b.x * a.y;
    }
    if (fabsf(area) < 1e-6f) return 0;

    int32_t stackBuf[256];
    int32_t* idx = (n <= 256) ? stackBuf : (int32_t*) malloc((size_t) n * sizeof(int32_t));
    if (!idx) return 0;
    for (int32_t i = 0; i < n; i++) {
        idx[i] = (area > 0.0f) ? i : (n - 1 - i);
    }

    int32_t rem = n;
    int32_t outCount = 0;
    int32_t guard = 0;
    int32_t maxGuard = n * n + 16;

    while (rem > 3 && outCount + 3 <= maxIdx && guard++ < maxGuard) {
        int clipped = 0;
        for (int32_t i = 0; i < rem; i++) {
            int32_t prev = idx[(i + rem - 1) % rem];
            int32_t cur  = idx[i];
            int32_t next = idx[(i + 1) % rem];
            HbVec2 a = pts[prev], b = pts[cur], c = pts[next];
            if (tri_cross(a, b, c) <= 1e-5f) continue;
            int hasInside = 0;
            for (int32_t j = 0; j < rem; j++) {
                int32_t k = idx[j];
                if (k == prev || k == cur || k == next) continue;
                if (pt_in_tri(pts[k], a, b, c)) { hasInside = 1; break; }
            }
            if (!hasInside) {
                outIdx[outCount++] = prev;
                outIdx[outCount++] = cur;
                outIdx[outCount++] = next;
                for (int32_t j = i; j < rem - 1; j++) idx[j] = idx[j + 1];
                rem--;
                clipped = 1;
                break;
            }
        }
        if (!clipped) break; /* Self-intersecting/degenerate fallback */
    }
    if (rem == 3 && outCount + 3 <= maxIdx) {
        outIdx[outCount++] = idx[0];
        outIdx[outCount++] = idx[1];
        outIdx[outCount++] = idx[2];
    } else if (rem > 3 && outCount == 0) {
        /* Convex fan fallback if polygon was malformed */
        for (int32_t i = 1; i < n - 1 && outCount + 3 <= maxIdx; i++) {
            outIdx[outCount++] = 0;
            outIdx[outCount++] = i;
            outIdx[outCount++] = i + 1;
        }
    }
    if (idx != stackBuf) free(idx);
    return outCount;
}

int32_t hb_dash_segment(float x0, float y0, float x1, float y1,
                        const float* intervals, int32_t count, float phase,
                        HbVec2* outPairs, int32_t maxPairs) {
    if (!outPairs || maxPairs <= 0) return 0;
    float dx = x1 - x0;
    float dy = y1 - y0;
    float len = sqrtf(dx * dx + dy * dy);
    if (len < 1e-4f) return 0;
    if (!intervals || count < 2) {
        outPairs[0] = (HbVec2){ x0, y0 };
        outPairs[1] = (HbVec2){ x1, y1 };
        return 1;
    }
    float total = 0.0f;
    for (int32_t i = 0; i < count; i++) {
        if (intervals[i] > 0.0f) total += intervals[i];
    }
    if (total < 1e-4f) {
        outPairs[0] = (HbVec2){ x0, y0 };
        outPairs[1] = (HbVec2){ x1, y1 };
        return 1;
    }
    float p = fmodf(phase, total);
    if (p < 0.0f) p += total;
    int32_t idx = 0;
    float rem = intervals[0] > 0.0f ? intervals[0] : 0.0f;
    while (p >= rem && idx < count * 2) {
        p -= rem;
        idx = (idx + 1) % count;
        rem = intervals[idx] > 0.0f ? intervals[idx] : 0.0f;
    }
    rem -= p;

    float ux = dx / len;
    float uy = dy / len;
    float dist = 0.0f;
    int32_t pairs = 0;
    int32_t guard = 0;
    while (dist < len && pairs < maxPairs && guard++ < 4096) {
        float step = rem < (len - dist) ? rem : (len - dist);
        if (step > 1e-4f && (idx & 1) == 0) {
            outPairs[pairs * 2]     = (HbVec2){ x0 + ux * dist, y0 + uy * dist };
            outPairs[pairs * 2 + 1] = (HbVec2){ x0 + ux * (dist + step), y0 + uy * (dist + step) };
            pairs++;
        }
        dist += step;
        idx = (idx + 1) % count;
        rem = intervals[idx] > 0.0f ? intervals[idx] : 0.0f;
    }
    return pairs;
}
