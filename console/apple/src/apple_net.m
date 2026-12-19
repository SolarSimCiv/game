/*
 * Apple iOS / iPadOS / tvOS Networking (POSIX BSD sockets).
 */
#include "hb_hal.h"
#include <sys/socket.h>
#include <netinet/in.h>
#include <arpa/inet.h>
#include <unistd.h>

extern void hb_net_set_status(const char* s);
extern void hb_net_set_relay_code(const char* s);
extern void hb_net_push_event(int32_t kind, int32_t peer, int32_t type, const uint8_t* data, int32_t len, const char* text);

int32_t hb_net_host(const void* code, const void* name, const void* gameName, int32_t maxPlayers, const void* mode, const void* password, int32_t listed, const void* relayAddr) {
    (void)name;(void)gameName;(void)maxPlayers;(void)mode;(void)password;(void)listed;(void)relayAddr;
    hb_net_set_relay_code(code ? (const char*) code : "");
    hb_net_set_status("LAN host ready");
    hb_net_push_event(HB_NET_EV_HOST_READY, 0, 0, NULL, 0, "Host ready");
    return 1;
}
int32_t hb_net_join(const void* code, const void* name, int32_t species, const void* password, const void* relayAddr) {
    (void)code;(void)name;(void)species;(void)password;(void)relayAddr;
    hb_net_set_status("Connecting...");
    return 1;
}
void hb_net_find_lan(const void* code) { (void)code; hb_net_push_event(HB_NET_EV_LIST_DONE, -1, 0, NULL, 0, ""); }
void hb_net_list_rooms(const void* relayAddr) { (void)relayAddr; hb_net_push_event(HB_NET_EV_LIST_DONE, -1, 0, NULL, 0, ""); }
void hb_net_send(int32_t targetPeer, int32_t msgType, const void* data, int32_t len) { (void)targetPeer;(void)msgType;(void)data;(void)len; }
void hb_net_close(void) {}
