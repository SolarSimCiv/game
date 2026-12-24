/*
 * The Siri Remote as a small controller. It has few buttons, so where the finger is decides what a click means:
 *   click = A, Back = B, Play/Pause = Menu, a swipe = the left stick, a click on an edge = that way on the D-pad.
 * A finger that swiped and then clicks without lifting still means A: only one put down at the edge means the edge.
 */
#ifndef HB_REMOTE_H
#define HB_REMOTE_H
#include <math.h>
#include <stdint.h>

enum { HB_RC_CLICK = 1, HB_RC_BACK = 2, HB_RC_PLAY = 4, HB_RC_UP = 8, HB_RC_DOWN = 16, HB_RC_LEFT = 32, HB_RC_RIGHT = 64 };
#define HB_RC_ARROWS (HB_RC_UP | HB_RC_DOWN | HB_RC_LEFT | HB_RC_RIGHT)

typedef struct HbRemote {
    int touching, clicked;
    float ox, oy;      /* where the finger was put down */
    uint32_t click_is; /* what the click being held means */
} HbRemote;

/** down: HB_RC_* held now. x, y: the finger, -1 to 1 with up positive, 0 and 0 without one. Gives the HB_RC_* the game
 *  should see, and the stick with down positive, as the game counts it. */
static inline uint32_t hb_remote(HbRemote* r, uint32_t down, float x, float y, float* lx, float* ly) {
    int touch = x != 0.0f || y != 0.0f;
    if (touch && !r->touching) { r->ox = x; r->oy = y; }
    r->touching = touch;
    float dx = touch ? x - r->ox : 0.0f, dy = touch ? y - r->oy : 0.0f;
    if (!(down & HB_RC_CLICK)) r->clicked = 0;
    else if (!r->clicked) {
        r->clicked = 1;
        r->click_is = HB_RC_CLICK;
        if (touch && fabsf(dx) < 0.25f && fabsf(dy) < 0.25f && fmaxf(fabsf(x), fabsf(y)) > 0.6f)
            r->click_is = fabsf(x) > fabsf(y) ? (x > 0 ? HB_RC_RIGHT : HB_RC_LEFT) : (y > 0 ? HB_RC_UP : HB_RC_DOWN);
    }
    uint32_t out = down & ~(uint32_t) HB_RC_CLICK;
    /* a newer remote reports an edge as an arrow, sometimes with a click as well: once is enough */
    if (r->clicked && !(r->click_is != HB_RC_CLICK && (down & HB_RC_ARROWS))) out |= r->click_is;
    *lx = fmaxf(-1.0f, fminf(1.0f, dx * 1.4f));
    *ly = fmaxf(-1.0f, fminf(1.0f, -dy * 1.4f));
    return out;
}
#endif
