/*
 * Sockets for every console: the game thread only ever reads and fills buffers here, and never waits for the network.
 *
 * One thread moves bytes between the buffers and non-blocking sockets. Looking up a name and connecting can take
 * seconds, so each of those runs on a short thread of its own. What the bytes mean is Net.java's business, apart from
 * cutting them into lines and game messages (a 4-byte length, negative when the rest is gzipped), which is done here so
 * a whole snapshot never sits in the small Java heap twice.
 *
 * Nintendo Wii (libogc), PS Vita (newlib), Xbox/Windows (Winsock), Apple and Linux (POSIX; Linux is for the tests).
 */
#include "hb_hal.h"
#include "hb_gzip.h"
#include <stdio.h>
#include <stdlib.h>
#include <string.h>

/* ================================================================== platform */
#if defined(GEKKO)
#include <gccore.h>
#include <network.h>
#include <ogc/lwp.h>
#include <ogc/mutex.h>
#include <errno.h>
#include <unistd.h>

int wii_net_ensure_init(void);
int wii_net_resolve(const char* host, struct in_addr* out);
uint32_t wii_net_ip(void);
uint32_t wii_net_mask(void);
void wii_random(void* out, int len);

typedef int sock_t;
#define NO_SOCK (-1)
static mutex_t g_lock = LWP_MUTEX_NULL;
static void lock_init(void) { if (g_lock == LWP_MUTEX_NULL) LWP_MutexInit(&g_lock, false); }
static void lock(void) { LWP_MutexLock(g_lock); }
static void unlock(void) { LWP_MutexUnlock(g_lock); }
static void nap(int ms) { usleep((useconds_t) ms * 1000); }
static int slot_number(const void* slot);
static int start(void* (*run)(void*), void* arg) {
    /* a finished thread keeps its memory until somebody asks after it: the next one in its place does */
    static lwp_t mine[65];
    static u8 had[65];
    int i = arg ? slot_number(arg) + 1 : 0;
    if (had[i]) LWP_JoinThread(mine[i], NULL);
    had[i] = LWP_CreateThread(&mine[i], run, arg, NULL, 32768, 80) >= 0; /* above the game (64), or a busy frame starves it */
    return had[i];
}
#define THREAD_FN static void*
#define THREAD_END return NULL
#define MAX_FRAME (6 * 1024 * 1024)

#define SK(x) net_##x
static int again(int r) { return r == -EAGAIN || r == -EWOULDBLOCK; }
static int last_error(int r) { return r; }
static void nonblock(sock_t s) {
    u32 on = 1;
    net_ioctl(s, FIONBIO, &on);
}
static void close_fd(sock_t s) { net_close(s); }
static int ready(void) { return wii_net_ensure_init(); }
#define SOCKLEN socklen_t

#else /* ---- everything with ordinary sockets ---- */

#if defined(_WIN32)
#include <winsock2.h>
#include <ws2tcpip.h>
#include <windows.h>
#include <bcrypt.h>
typedef SOCKET sock_t;
#define NO_SOCK INVALID_SOCKET
static SRWLOCK g_lock = SRWLOCK_INIT;
static void lock_init(void) {}
static void lock(void) { AcquireSRWLockExclusive(&g_lock); }
static void unlock(void) { ReleaseSRWLockExclusive(&g_lock); }
static void nap(int ms) { Sleep((DWORD) ms); }
static int start(DWORD (WINAPI* run)(LPVOID), void* arg) {
    HANDLE t = CreateThread(NULL, 0, run, arg, 0, NULL);
    if (!t) return 0;
    CloseHandle(t);
    return 1;
}
#define THREAD_FN static DWORD WINAPI
#define THREAD_END return 0
static int last_error(int r) { (void) r; return WSAGetLastError(); }
static int again(int e) { return e == WSAEWOULDBLOCK || e == WSAEINPROGRESS; }
static void nonblock(sock_t s) { u_long on = 1; ioctlsocket(s, FIONBIO, &on); }
static void close_fd(sock_t s) { closesocket(s); }
static int ready(void) {
    static int ok;
    WSADATA d;
    if (!ok) ok = WSAStartup(MAKEWORD(2, 2), &d) == 0;
    return ok;
}
#define SOCKLEN int
#else
#include <arpa/inet.h>
#include <errno.h>
#include <fcntl.h>
#include <netdb.h>
#include <netinet/in.h>
#include <netinet/tcp.h>
#include <pthread.h>
#include <sys/select.h>
#include <sys/socket.h>
#include <unistd.h>
#if defined(__vita__)
#include <psp2/kernel/rng.h>
int vita_net_ensure_init(void);
uint32_t vita_net_ip(void);
uint32_t vita_net_mask(void);
#else
#include <ifaddrs.h>
#include <net/if.h>
#endif
typedef int sock_t;
#define NO_SOCK (-1)
static pthread_mutex_t g_lock = PTHREAD_MUTEX_INITIALIZER;
static void lock_init(void) {}
static void lock(void) { pthread_mutex_lock(&g_lock); }
static void unlock(void) { pthread_mutex_unlock(&g_lock); }
static void nap(int ms) { usleep((useconds_t) ms * 1000); }
static int start(void* (*run)(void*), void* arg) {
    pthread_t t;
    pthread_attr_t a;
    pthread_attr_init(&a);
    pthread_attr_setdetachstate(&a, PTHREAD_CREATE_DETACHED);
    pthread_attr_setstacksize(&a, 256 * 1024);
    int ok = pthread_create(&t, &a, run, arg) == 0;
    pthread_attr_destroy(&a);
    return ok;
}
#define THREAD_FN static void*
#define THREAD_END return NULL
static int last_error(int r) { (void) r; return errno; }
static int again(int e) { return e == EAGAIN || e == EWOULDBLOCK || e == EINPROGRESS || e == EINTR; }
static void nonblock(sock_t s) {
#if defined(__vita__)
    int on = 1;
    setsockopt(s, SOL_SOCKET, SO_NONBLOCK, &on, sizeof(on));
#else
    fcntl(s, F_SETFL, fcntl(s, F_GETFL, 0) | O_NONBLOCK);
#endif
}
static void close_fd(sock_t s) { close(s); }
static int ready(void) {
#if defined(__vita__)
    return vita_net_ensure_init();
#else
    return 1;
#endif
}
#define SOCKLEN socklen_t
#endif

#if defined(__vita__)
#define MAX_FRAME (8 * 1024 * 1024)
#else
#define MAX_FRAME (32 * 1024 * 1024)
#endif
#define SK(x) x
#endif

#if defined(MSG_NOSIGNAL) && !defined(_WIN32) && !defined(GEKKO) && !defined(__vita__)
#define SEND_FLAGS MSG_NOSIGNAL
#else
#define SEND_FLAGS 0
#endif

/* ================================================================== slots */
enum { TCP = 1, LISTEN = 2, UDP = 3 };
enum { CONNECTING = 0, OPEN = 1, ENDED = 2, FAILED = 3 }; /* as in Net.java */
enum { ERR_NETWORK = 1, ERR_NAME = 2, ERR_CONNECT = 3 };

#define SLOTS 64
#define CONNECT_MS 8000
#define FLUSH_MS 5000
#define READ_AHEAD (1024 * 1024) /* past this the sender waits, as it would for a slow line */
#define CHUNK 16384

typedef struct Buf {
    uint8_t* p;
    int32_t at, len, cap; /* live bytes are p[at .. len) */
} Buf;

typedef struct Slot {
    int used, kind, opening; /* opening: its thread still owns it */
    int state, err, closing; /* closing: 1 = once everything queued has gone out, 2 = now */
    sock_t fd;
    int port;
    char host[256];
    Buf in, out;
    int64_t heardAt, saidAt, closeBy;
    uint8_t idle[32]; /* sent by itself after idleMs of silence, so a long load isn't taken for a lost connection */
    int idleLen, idleMs;
    uint8_t* msg;
    int32_t msgLen;
    sock_t waiting[8];
    int waitingN;
} Slot;

static Slot g_slots[SLOTS];
static volatile int g_running, g_stop;
#if defined(GEKKO)
static int slot_number(const void* s) { return (int) ((const Slot*) s - g_slots); }
#endif

static int put_buf(Buf* b, const void* data, int32_t n) {
    if (b->at == b->len) b->at = b->len = 0;
    if (b->len + n > b->cap) {
        if (b->at) {
            memmove(b->p, b->p + b->at, (size_t) (b->len - b->at));
            b->len -= b->at;
            b->at = 0;
        }
        if (b->len + n > b->cap) {
            int32_t cap = b->cap ? b->cap : 4096;
            while (cap < b->len + n) cap = cap < 1024 * 1024 ? cap * 2 : cap + 1024 * 1024;
            uint8_t* p = (uint8_t*) realloc(b->p, (size_t) cap);
            if (!p) return 0;
            b->p = p;
            b->cap = cap;
        }
    }
    memcpy(b->p + b->len, data, (size_t) n);
    b->len += n;
    return 1;
}

static void drop_buf(Buf* b) {
    free(b->p);
    memset(b, 0, sizeof(*b));
}

static int32_t held(const Buf* b) { return b->len - b->at; }

static int32_t frame_len(const uint8_t* p) {
    return (int32_t) ((uint32_t) p[0] << 24 | (uint32_t) p[1] << 16 | (uint32_t) p[2] << 8 | (uint32_t) p[3]);
}

static void free_slot(Slot* s) {
    if (s->fd != NO_SOCK) close_fd(s->fd);
    for (int i = 0; i < s->waitingN; i++) close_fd(s->waiting[i]);
    drop_buf(&s->in);
    drop_buf(&s->out);
    free(s->msg);
    memset(s, 0, sizeof(*s));
    s->fd = NO_SOCK;
}

static Slot* slot(int32_t i) { return i >= 0 && i < SLOTS && g_slots[i].used ? &g_slots[i] : NULL; }

static void tune(sock_t fd) {
    int on = 1;
    nonblock(fd);
#if defined(GEKKO)
    net_setsockopt(fd, IPPROTO_TCP, TCP_NODELAY, &on, sizeof(on));
#else
    setsockopt(fd, IPPROTO_TCP, TCP_NODELAY, (const char*) &on, sizeof(on));
    setsockopt(fd, SOL_SOCKET, SO_KEEPALIVE, (const char*) &on, sizeof(on));
#if defined(SO_NOSIGPIPE)
    setsockopt(fd, SOL_SOCKET, SO_NOSIGPIPE, &on, sizeof(on));
#endif
#endif
}

/* ================================================================== the thread that moves the bytes */
static int pump_one(Slot* s) {
    uint8_t chunk[CHUNK];
    int busy = 0;
    lock();
    if (!s->used || s->opening) { unlock(); return 0; }
    int64_t now = hb_time_uptime_ms();
    if (s->closing && (s->closing == 2 || s->state != OPEN || s->kind != TCP || !held(&s->out) || now > s->closeBy)) {
        free_slot(s);
        unlock();
        return 1;
    }
    if (s->state != OPEN || s->kind == UDP) { unlock(); return 0; }
    sock_t fd = s->fd;
    if (s->kind == LISTEN) {
        int room = s->waitingN < 8;
        unlock();
        if (!room) return 0;
        struct sockaddr_storage from;
        SOCKLEN n = sizeof(from);
        memset(&from, 0, sizeof(from));
        sock_t c = SK(accept)(fd, (struct sockaddr*) &from, &n);
#if defined(_WIN32)
        if (c == INVALID_SOCKET) return 0;
#else
        if (c < 0) return 0;
#endif
        tune(c);
        lock();
        s->waiting[s->waitingN++] = c;
        unlock();
        return 1;
    }
    if (s->idleMs && !held(&s->out) && now - s->saidAt >= s->idleMs) put_buf(&s->out, s->idle, s->idleLen);
    int32_t n = held(&s->out);
    if (n > CHUNK) n = CHUNK;
    if (n) memcpy(chunk, s->out.p + s->out.at, (size_t) n);
    int32_t got = held(&s->in), want = READ_AHEAD;
    if (got >= 4 && s->idleMs) { /* speaking in messages: always let the one that has begun in */
        int32_t f = frame_len(s->in.p + s->in.at);
        if (f != INT32_MIN && abs(f) <= MAX_FRAME && abs(f) + 4 > want) want = abs(f) + 4;
    }
    int room = got < want;
    unlock();

    int gone = 0;
    if (n) {
        int r = (int) SK(send)(fd, (const char*) chunk, n, SEND_FLAGS);
        if (r > 0) {
            lock();
            s->out.at += r;
            s->saidAt = now;
            unlock();
            busy = 1;
        } else if (r < 0 && !again(last_error(r))) gone = 1;
    }
    if (room) {
        int r = (int) SK(recv)(fd, (char*) chunk, CHUNK, 0);
        if (r > 0) {
            lock();
            if (!put_buf(&s->in, chunk, r)) gone = 1;
            s->heardAt = now;
            unlock();
            return 1;
        }
        if (r == 0 || !again(last_error(r))) gone = 1;
    }
    if (gone) {
        lock();
        s->state = ENDED;
        unlock();
    }
    return busy;
}

THREAD_FN pump(void* arg) {
    (void) arg;
    for (;;) {
        int busy = 0, used[SLOTS];
        lock();
        int stop = g_stop;
        for (int i = 0; i < SLOTS; i++) used[i] = g_slots[i].used;
        unlock();
        if (stop) break;
        for (int i = 0; i < SLOTS; i++) if (used[i]) busy |= pump_one(&g_slots[i]);
        if (!busy) nap(5);
    }
    lock();
    g_running = 0;
    unlock();
    THREAD_END;
}

/* ================================================================== opening */
#if defined(GEKKO)
static int dial(const char* host, int port, sock_t* out) {
    struct sockaddr_in sin;
    memset(&sin, 0, sizeof(sin));
    sin.sin_family = AF_INET;
    sin.sin_port = htons((u16) port);
    if (!wii_net_resolve(host, &sin.sin_addr)) return ERR_NAME;
    s32 fd = net_socket(AF_INET, SOCK_STREAM, IPPROTO_IP);
    if (fd < 0) return ERR_CONNECT;
    nonblock(fd);
    int64_t end = hb_time_uptime_ms() + CONNECT_MS;
    while (hb_time_uptime_ms() < end && !g_stop) { /* asked again until it says it is connected: the Wii has no other way */
        s32 r = net_connect(fd, (struct sockaddr*) &sin, sizeof(sin));
        if (r >= 0 || r == -EISCONN) {
            *out = fd;
            return 0;
        }
        if (r != -EINPROGRESS && r != -EALREADY && !again(r)) break;
        nap(20);
    }
    net_close(fd);
    return ERR_CONNECT;
}
#else
static int dial(const char* host, int port, sock_t* out) {
    struct addrinfo want, *all = NULL;
    char service[8];
    memset(&want, 0, sizeof(want));
#if defined(__vita__)
    want.ai_family = AF_INET;
#else
    want.ai_family = AF_UNSPEC;
#endif
    want.ai_socktype = SOCK_STREAM;
    snprintf(service, sizeof(service), "%d", port);
    if (getaddrinfo(host, service, &want, &all) != 0 || !all) return ERR_NAME;
    int err = ERR_CONNECT;
    for (struct addrinfo* a = all; a && err && !g_stop; a = a->ai_next) {
        sock_t fd = socket(a->ai_family, a->ai_socktype, a->ai_protocol);
        if (fd == NO_SOCK) continue;
        nonblock(fd);
        int r = connect(fd, a->ai_addr, (SOCKLEN) a->ai_addrlen);
        if (r != 0 && again(last_error(r))) {
            fd_set w, x;
            struct timeval t = {CONNECT_MS / 1000, 0};
            FD_ZERO(&w);
            FD_ZERO(&x);
            FD_SET(fd, &w);
            FD_SET(fd, &x); /* Windows reports a refused connection here */
            int e = 1;
            SOCKLEN n = sizeof(e);
            if (select((int) fd + 1, NULL, &w, &x, &t) > 0 && getsockopt(fd, SOL_SOCKET, SO_ERROR, (char*) &e, &n) == 0 && e == 0
                    && FD_ISSET(fd, &w)) r = 0;
        }
        if (r == 0) {
            *out = fd;
            err = 0;
        } else close_fd(fd);
    }
    freeaddrinfo(all);
    return err;
}
#endif

static int listen_on(int kind, int port, sock_t* out, int* bound) {
    sock_t fd = SK(socket)(AF_INET, kind == UDP ? SOCK_DGRAM : SOCK_STREAM, 0);
#if defined(_WIN32)
    if (fd == INVALID_SOCKET) return ERR_NETWORK;
#else
    if (fd < 0) return ERR_NETWORK;
#endif
    int on = 1;
    if (kind == UDP) SK(setsockopt)(fd, SOL_SOCKET, SO_BROADCAST, (const char*) &on, sizeof(on));
#if !defined(_WIN32) /* there it would let two games share the port */
    SK(setsockopt)(fd, SOL_SOCKET, SO_REUSEADDR, (const char*) &on, sizeof(on));
#endif
    for (int go = 0; go < 2; go++) {
        struct sockaddr_in sin;
        memset(&sin, 0, sizeof(sin));
        sin.sin_family = AF_INET;
        sin.sin_port = htons((uint16_t) (go ? 0 : port));
        sin.sin_addr.s_addr = htonl(INADDR_ANY);
        if (SK(bind)(fd, (struct sockaddr*) &sin, sizeof(sin)) == 0) {
            SOCKLEN n = sizeof(sin);
            *bound = !go && port ? port : 0;
            if (!*bound && SK(getsockname)(fd, (struct sockaddr*) &sin, &n) == 0) *bound = ntohs(sin.sin_port);
            if (kind == LISTEN && SK(listen)(fd, 8) < 0) break;
            nonblock(fd);
            *out = fd;
            return 0;
        }
        if (kind == UDP) break; /* another port would never hear the search */
    }
    close_fd(fd);
    return ERR_NETWORK;
}

THREAD_FN opener(void* arg) {
    Slot* s = (Slot*) arg;
    sock_t fd = NO_SOCK;
    int bound = 0, err = ERR_NETWORK;
    if (ready()) err = s->kind == TCP ? dial(s->host, s->port, &fd) : listen_on(s->kind, s->port, &fd, &bound);
    if (!err && s->kind == TCP) tune(fd);
    lock();
    s->fd = fd;
    s->err = err;
    if (bound) s->port = bound;
    s->heardAt = s->saidAt = hb_time_uptime_ms();
    s->state = err ? FAILED : OPEN;
    s->opening = 0;
    unlock();
    THREAD_END;
}

static int32_t open_slot(int kind, const char* host, int port) {
    lock_init();
    if (!g_running) {
        g_stop = 0;
        g_running = 1;
        for (int i = 0; i < SLOTS; i++) if (!g_slots[i].used) g_slots[i].fd = NO_SOCK;
        if (!start(pump, NULL)) {
            g_running = 0;
            return -1;
        }
    }
    lock();
    int32_t i = 0;
    while (i < SLOTS && g_slots[i].used) i++;
    if (i == SLOTS) { unlock(); return -1; }
    Slot* s = &g_slots[i];
    memset(s, 0, sizeof(*s));
    s->fd = NO_SOCK;
    s->kind = kind;
    s->port = port;
    snprintf(s->host, sizeof(s->host), "%s", host ? host : "");
    s->opening = 1;
    s->used = 1;
    unlock();
    if (!start(opener, s)) {
        lock();
        s->opening = 0;
        s->state = FAILED;
        s->err = ERR_NETWORK;
        unlock();
    }
    return i;
}

/* ================================================================== for Net.java */
int32_t hb_sock_connect(const void* host, int32_t port) { return open_slot(TCP, (const char*) host, port); }
int32_t hb_sock_listen(int32_t port) { return open_slot(LISTEN, NULL, port); }
int32_t hb_sock_udp(int32_t port) { return open_slot(UDP, NULL, port); }

int32_t hb_sock_state(int32_t i) {
    int32_t r = FAILED;
    if (!g_running) return r;
    lock();
    Slot* s = slot(i);
    if (s) r = s->state;
    unlock();
    return r;
}

int32_t hb_sock_error(int32_t i) {
    Slot* s = slot(i);
    return s ? s->err : ERR_NETWORK;
}

int32_t hb_sock_port(int32_t i) {
    Slot* s = slot(i);
    return s ? s->port : 0;
}

/* how long the other end has been silent, however long the game itself was busy */
int32_t hb_sock_quiet_ms(int32_t i) {
    int32_t r = 0;
    if (!g_running) return r;
    lock();
    Slot* s = slot(i);
    if (s && s->state == OPEN && !s->opening && !held(&s->in)) r = (int32_t) (hb_time_uptime_ms() - s->heardAt);
    unlock();
    return r;
}

int32_t hb_sock_accept(int32_t i) {
    int32_t r = -1;
    if (!g_running) return r;
    lock();
    Slot* s = slot(i);
    if (s && s->waitingN) {
        for (int32_t k = 0; k < SLOTS; k++) {
            if (g_slots[k].used) continue;
            Slot* n = &g_slots[k];
            memset(n, 0, sizeof(*n));
            n->kind = TCP;
            n->fd = s->waiting[0];
            n->state = OPEN;
            n->heardAt = n->saidAt = hb_time_uptime_ms();
            n->used = 1;
            memmove(s->waiting, s->waiting + 1, sizeof(sock_t) * (size_t) --s->waitingN);
            r = k;
            break;
        }
    }
    unlock();
    return r;
}

/* plain bytes (the relay's text lines) */
int32_t hb_sock_write(int32_t i, const void* data, int32_t len) {
    int32_t ok = 0;
    if (!g_running || !data || len <= 0) return ok;
    lock();
    Slot* s = slot(i);
    if (s && !s->closing && s->state <= OPEN) ok = held(&s->out) + (int64_t) len <= MAX_FRAME && put_buf(&s->out, data, len);
    unlock();
    return ok;
}

/* a whole line without its end: its length, -1 = not here yet, -2 = too long */
int32_t hb_sock_line(int32_t i, void* out, int32_t cap) {
    int32_t r = -1;
    if (!g_running) return r;
    lock();
    Slot* s = slot(i);
    if (s && held(&s->in)) {
        uint8_t* p = s->in.p + s->in.at;
        uint8_t* end = (uint8_t*) memchr(p, '\n', (size_t) held(&s->in));
        int32_t n = end ? (int32_t) (end - p) : held(&s->in);
        if (n > cap) r = -2;
        else if (end) {
            s->in.at += n + 1;
            while (n && p[n - 1] == '\r') n--;
            memcpy(out, p, (size_t) n);
            r = n;
        }
    }
    unlock();
    return r;
}

/* one game message, gzipped when that is worth it. 0 = the line is gone or can't keep up */
int32_t hb_sock_send(int32_t i, const void* data, int32_t len) {
    if (!g_running || !data || len < 0) return 0;
    uint8_t* zip = NULL;
    int32_t n = len, head = len;
    if (len > 512) {
        zip = hb_gzip((const uint8_t*) data, len, &n);
        if (zip && n < len) head = -n;
        else { free(zip); zip = NULL; n = len; }
    }
    uint8_t h[4] = {(uint8_t) ((uint32_t) head >> 24), (uint8_t) ((uint32_t) head >> 16), (uint8_t) ((uint32_t) head >> 8), (uint8_t) head};
    int32_t ok = 0;
    lock();
    Slot* s = slot(i);
    if (s && !s->closing && s->state <= OPEN && held(&s->out) + (int64_t) n + 4 <= MAX_FRAME) {
        ok = put_buf(&s->out, h, 4) && put_buf(&s->out, zip ? zip : data, n);
    }
    unlock();
    free(zip);
    return ok;
}

/* the next whole message, unpacked: its size (then hb_sock_take), -1 = not here yet, -2 = not a message */
int32_t hb_sock_next(int32_t i) {
    if (!g_running) return -1;
    int32_t r = -1;
    uint8_t* raw = NULL;
    int32_t n = 0;
    lock();
    Slot* s = slot(i);
    if (s && s->msg) { free(s->msg); s->msg = NULL; }
    if (s && held(&s->in) >= 4) {
        n = frame_len(s->in.p + s->in.at);
        int32_t size = n == INT32_MIN ? INT32_MAX : abs(n);
        if (size > MAX_FRAME) r = -2;
        else if (held(&s->in) - 4 >= size) {
            raw = (uint8_t*) malloc((size_t) size + 1);
            if (raw) {
                memcpy(raw, s->in.p + s->in.at + 4, (size_t) size);
                s->in.at += size + 4;
                if (s->in.at == s->in.len && s->in.cap > 256 * 1024) drop_buf(&s->in);
                r = size;
            } else r = -2;
        }
    }
    unlock();
    if (!raw) return r;
    if (n < 0) {
        uint8_t* plain = hb_gunzip(raw, -n, MAX_FRAME, &r);
        free(raw);
        raw = plain;
        if (!raw) return -2;
    }
    s->msg = raw; /* only this thread touches msg, and only it can ask for the slot to go */
    s->msgLen = r;
    return r;
}

int32_t hb_sock_take(int32_t i, void* out, int32_t cap) {
    Slot* s = slot(i);
    if (!s || !s->msg || !out) return 0;
    int32_t n = s->msgLen < cap ? s->msgLen : cap;
    memcpy(out, s->msg, (size_t) n);
    free(s->msg);
    s->msg = NULL;
    return n;
}

void hb_sock_idle(int32_t i, const void* data, int32_t len, int32_t ms) {
    if (!g_running || len > 32) return;
    lock();
    Slot* s = slot(i);
    if (s) {
        memcpy(s->idle, data, (size_t) len);
        s->idleLen = len;
        s->idleMs = ms;
    }
    unlock();
}

/* after = 1: once everything queued has been sent */
void hb_sock_close(int32_t i, int32_t after) {
    if (!g_running) return;
    lock();
    Slot* s = slot(i);
    if (s && s->closing != 2) {
        if (!s->closing) s->closeBy = hb_time_uptime_ms() + FLUSH_MS;
        s->closing = after ? 1 : 2;
    }
    unlock();
}

/* ------------------------------------------------------------------ finding games on the same network */
static int networks(uint32_t* ip, uint32_t* mask, int max) {
    int n = 0;
#if defined(GEKKO)
    if (max && wii_net_ip()) { ip[0] = wii_net_ip(); mask[0] = wii_net_mask(); n = 1; }
#elif defined(__vita__)
    if (max && vita_net_ip()) { ip[0] = vita_net_ip(); mask[0] = vita_net_mask(); n = 1; }
#elif defined(_WIN32)
    INTERFACE_INFO info[16];
    DWORD got = 0;
    SOCKET s = socket(AF_INET, SOCK_DGRAM, 0);
    if (s == INVALID_SOCKET) return 0;
    if (WSAIoctl(s, SIO_GET_INTERFACE_LIST, NULL, 0, info, sizeof(info), &got, NULL, NULL) == 0)
        for (DWORD k = 0; k < got / sizeof(info[0]) && n < max; k++) {
            if (!(info[k].iiFlags & IFF_UP) || (info[k].iiFlags & IFF_LOOPBACK)) continue;
            ip[n] = ntohl(info[k].iiAddress.AddressIn.sin_addr.s_addr);
            mask[n++] = ntohl(info[k].iiNetmask.AddressIn.sin_addr.s_addr);
        }
    closesocket(s);
#else
    struct ifaddrs* all = NULL;
    if (getifaddrs(&all) != 0) return 0;
    for (struct ifaddrs* a = all; a && n < max; a = a->ifa_next) {
        if (!a->ifa_addr || !a->ifa_netmask || a->ifa_addr->sa_family != AF_INET) continue;
        if (!(a->ifa_flags & IFF_UP) || (a->ifa_flags & IFF_LOOPBACK)) continue;
        ip[n] = ntohl(((struct sockaddr_in*) a->ifa_addr)->sin_addr.s_addr);
        mask[n++] = ntohl(((struct sockaddr_in*) a->ifa_netmask)->sin_addr.s_addr);
    }
    freeifaddrs(all);
#endif
    return n;
}

static void send_to(sock_t fd, uint32_t ip, int port, const void* data, int32_t len) {
    struct sockaddr_in to;
    memset(&to, 0, sizeof(to));
    to.sin_family = AF_INET;
    to.sin_port = htons((uint16_t) port);
    to.sin_addr.s_addr = htonl(ip);
    SK(sendto)(fd, (const char*) data, len, 0, (struct sockaddr*) &to, sizeof(to));
}

static sock_t udp_fd(int32_t i) {
    sock_t fd = NO_SOCK;
    if (!g_running) return fd;
    lock();
    Slot* s = slot(i);
    if (s && s->kind == UDP && s->state == OPEN && !s->closing) fd = s->fd; /* closed by the pump only once asked to */
    unlock();
    return fd;
}

/* ip 0 = everybody on every network this console is on */
void hb_sock_send_to(int32_t i, int32_t ip, int32_t port, const void* data, int32_t len) {
    sock_t fd = udp_fd(i);
    if (fd == NO_SOCK) return;
    if (ip) {
        send_to(fd, (uint32_t) ip, port, data, len);
        return;
    }
    uint32_t ips[8], masks[8];
    int n = networks(ips, masks, 8);
    send_to(fd, 0xffffffffu, port, data, len);
    send_to(fd, 0x7f000001u, port, data, len);
    for (int k = 0; k < n; k++) {
        send_to(fd, ips[k] | ~masks[k], port, data, len);
#if defined(__APPLE__) /* iOS drops broadcasts from apps without Apple's special permission: ask each neighbour instead */
        for (uint32_t h = 1; h < 255; h++) if (((ips[k] & 0xffffff00u) | h) != ips[k]) send_to(fd, (ips[k] & 0xffffff00u) | h, port, data, len);
#endif
    }
}

/* out2 gets the sender's address and port */
int32_t hb_sock_recv_from(int32_t i, void* out, int32_t cap, void* out2) {
    sock_t fd = udp_fd(i);
    if (fd == NO_SOCK) return -1;
    struct sockaddr_in from;
    SOCKLEN n = sizeof(from);
    memset(&from, 0, sizeof(from));
    int r = (int) SK(recvfrom)(fd, (char*) out, cap, 0, (struct sockaddr*) &from, &n);
    if (r < 0) return -1;
    ((int32_t*) out2)[0] = (int32_t) ntohl(from.sin_addr.s_addr);
    ((int32_t*) out2)[1] = ntohs(from.sin_port);
    return r;
}

/* ------------------------------------------------------------------ the rest */
/* for encrypting a password or sign-in to a server: must not be guessable */
int32_t hb_random(void* out, int32_t len) {
#if defined(GEKKO)
    wii_random(out, len);
    return 1;
#elif defined(__vita__)
    for (int32_t at = 0; at < len; at += 64)
        if (sceKernelGetRandomNumber((uint8_t*) out + at, (SceSize) (len - at < 64 ? len - at : 64)) < 0) return 0;
    return 1;
#elif defined(_WIN32)
    return BCryptGenRandom(NULL, (PUCHAR) out, (ULONG) len, BCRYPT_USE_SYSTEM_PREFERRED_RNG) >= 0;
#elif defined(__APPLE__)
    arc4random_buf(out, (size_t) len);
    return 1;
#else
    FILE* f = fopen("/dev/urandom", "rb");
    int ok = f && fread(out, 1, (size_t) len, f) == (size_t) len;
    if (f) fclose(f);
    return ok;
#endif
}

/* the app is closing: give a goodbye a moment to go out */
void hb_net_close(void) {
    if (!g_running) return;
    for (int32_t i = 0; i < SLOTS; i++) hb_sock_close(i, 1);
    for (int t = 0; t < 50; t++) {
        int left = 0;
        lock();
        for (int i = 0; i < SLOTS; i++) left |= g_slots[i].used && !g_slots[i].opening;
        unlock();
        if (!left) break;
        nap(10);
    }
    lock();
    g_stop = 1;
    unlock();
}
