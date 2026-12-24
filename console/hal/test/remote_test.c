#include "hb_remote.h"
#include <stdio.h>
#include <string.h>
static int bad = 0;
#define CHECK(c) do { if (!(c)) { printf("line %d: %s\n", __LINE__, #c); bad = 1; } } while (0)
int main(void) {
    HbRemote r; float x, y; memset(&r, 0, sizeof r);
    CHECK(hb_remote(&r, 0, 0, 0, &x, &y) == 0 && x == 0 && y == 0);
    /* no finger reported at all, as when only UIKit's presses arrive */
    CHECK(hb_remote(&r, HB_RC_CLICK, 0, 0, &x, &y) == HB_RC_CLICK);
    CHECK(hb_remote(&r, HB_RC_BACK, 0, 0, &x, &y) == HB_RC_BACK);
    CHECK(hb_remote(&r, HB_RC_PLAY, 0, 0, &x, &y) == HB_RC_PLAY);
    CHECK(hb_remote(&r, HB_RC_LEFT, 0, 0, &x, &y) == HB_RC_LEFT);
    /* a finger resting anywhere moves nothing; a swipe does, and up is negative */
    hb_remote(&r, 0, 0, 0, &x, &y);
    hb_remote(&r, 0, 0.7f, 0.1f, &x, &y); CHECK(x == 0 && y == 0);
    hb_remote(&r, 0, 0.7f, 0.9f, &x, &y); CHECK(x == 0 && y < -0.99f);
    hb_remote(&r, 0, 0, 0, &x, &y); CHECK(x == 0 && y == 0);
    /* swipe right, then click without lifting */
    hb_remote(&r, 0, -0.2f, 0.05f, &x, &y); hb_remote(&r, 0, 0.9f, 0.05f, &x, &y); CHECK(x == 1);
    CHECK(hb_remote(&r, HB_RC_CLICK, 0.9f, 0.05f, &x, &y) == HB_RC_CLICK);
    hb_remote(&r, 0, 0, 0, &x, &y);
    /* a finger put down on each edge and clicked, and the meaning holds until it is let go */
    const float at[4][2] = { { 0.1f, 0.9f }, { 0, -0.9f }, { -0.9f, 0.2f }, { 0.9f, 0 } };
    const uint32_t is[4] = { HB_RC_UP, HB_RC_DOWN, HB_RC_LEFT, HB_RC_RIGHT };
    for (int i = 0; i < 4; i++) {
        hb_remote(&r, 0, at[i][0], at[i][1], &x, &y);
        CHECK(hb_remote(&r, HB_RC_CLICK, at[i][0], at[i][1], &x, &y) == is[i]);
        CHECK(hb_remote(&r, HB_RC_CLICK, 0.1f, 0.1f, &x, &y) == is[i]);
        CHECK(hb_remote(&r, HB_RC_CLICK | is[i], at[i][0], at[i][1], &x, &y) == is[i]);
        CHECK(hb_remote(&r, 0, 0, 0, &x, &y) == 0);
    }
    printf(bad ? "Siri Remote: FAIL\n" : "Siri Remote: PASS\n");
    return bad;
}
