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
