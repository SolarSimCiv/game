#include "hb_hal.h"
#include <math.h>
#include <stdlib.h>
#include <string.h>

static void push_pt(HbVec2* outPts, int32_t* count, int32_t maxPts, float x, float y) {
    if (*count >= maxPts) return;
    if (*count > 0) {
        float dx = x - outPts[*count - 1].x;
        float dy = y - outPts[*count - 1].y;
        if (dx * dx + dy * dy < 0.02f) return;
    }
    outPts[*count].x = x;
    outPts[*count].y = y;
    (*count)++;
}

static void flatten_quad(HbVec2* outPts, int32_t* count, int32_t maxPts,
                         float x0, float y0, float cx, float cy, float x1, float y1) {
    float dx = fabsf(x0 - 2.0f * cx + x1) + fabsf(y0 - 2.0f * cy + y1);
    int steps = (int) (sqrtf(dx) * 1.15f);
    if (steps < 4) steps = 4;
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
    int steps = (int) (sqrtf(d1 > d2 ? d1 : d2) * 1.3f);
    if (steps < 4) steps = 4;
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
