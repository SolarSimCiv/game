/* Fast, portable regression tests for the shared console HAL.
 * Run with: bash console/hal/test/run.sh
 */
#include "hb_hal.h"
#include <assert.h>
#include <stdint.h>
#include <stdio.h>
#include <string.h>
static int ev_count, ev_last_type, ev_last_action;
static void capture(int32_t type, int32_t id, int32_t action, float x, float y) {
    (void)id; (void)x; (void)y;
    ++ev_count; ev_last_type = type; ev_last_action = action;
}
static void check_input(void) {
    hb_iq_clear();
    assert(hb_input_event_count() == 0);
    hb_iq_push(HB_EV_PAD_BUTTON, 3, HB_BTN_A, 1.f, 0.f);
    assert(hb_input_event_count() == 1);
    assert(hb_input_event_type(0) == HB_EV_PAD_BUTTON);
    assert(hb_input_event_id(0) == 3);
    assert(hb_input_event_a(0) == HB_BTN_A);
    assert(hb_input_event_b(0) == 1.f);
    hb_iq_clear();
    assert(hb_input_event_count() == 0);
    const int64_t ids[2] = {42, 77};
    const float xs[2] = {5.f, 15.f}, ys[2] = {7.f, 17.f};
    hb_touches(1, ids, xs, ys, 0, capture);
    assert(ev_count == 1 && ev_last_type == HB_EV_TOUCH && ev_last_action == HB_MOTION_DOWN);
    hb_touches(2, ids, xs, ys, 0, capture);
    assert(ev_count == 3 && ev_last_type == HB_EV_TOUCH_MULTI);
    hb_touches(1, ids, xs, ys, 0, capture);
    assert(ev_count >= 4);
    hb_touches(0, ids, xs, ys, 0, capture);
    assert(ev_last_action == HB_MOTION_UP);
}
static void check_zip_helpers(void) {
    assert((uint32_t)hb_crc32("123456789", 9) == 0xcbf43926u);
    const unsigned char stored[] = {1,5,0,250,255,'h','e','l','l','o'};
    char out[5] = {0};
    assert(hb_inflate_raw(stored, (int32_t)sizeof(stored), out, 5));
    assert(memcmp(out, "hello", 5) == 0);
    assert(!hb_inflate_raw(stored, 4, out, 5));
}
static void check_path(void) {
    const uint8_t ops[] = {HB_PATH_MOVE, HB_PATH_LINE, HB_PATH_LINE, HB_PATH_LINE, HB_PATH_CLOSE};
    const float coords[] = {0,0, 10,0, 10,10, 0,10};
    HbVec2 pts[64], triangles[128];
    int32_t starts[8], lens[8];
    uint8_t closed[8];
    int32_t n=hb_path_flatten(ops,5,coords,pts,64,starts,lens,closed,8);
    assert(n==1 && lens[0]>=4 && closed[0]);
    int32_t verts=hb_path_fill(pts,starts,lens,n,0,triangles,128);
    assert(verts>=3 && verts%3==0);
}
int main(void) {
    check_input(); check_zip_helpers(); check_path();
    puts("Console HAL native tests: PASS (input, touch, deflate, CRC, path)");
    return 0;
}
