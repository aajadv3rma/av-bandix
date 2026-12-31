/* TEST ONLY. Never packaged in the APK.
 * Replaces the daemon's raw aarch64 syscalls so the unmodified command/JSON code
 * runs on a build host: QRTR sockets are answered by a tiny in-memory modem and
 * the single "client" is stdin/stdout. */
#define _GNU_SOURCE
#include <stdint.h>
#include <stdlib.h>
#include <string.h>
#include <sys/syscall.h>
#include <time.h>
#include <unistd.h>
#include <fcntl.h>

typedef unsigned char B;
#define LISTEN_FD 900
#define CLIENT_FD 901
#define FAKE_BASE 1000

struct sock { int service, sim, len; B rsp[2048]; } socks[64];
static int nsock, accepted;

struct prefs { B rat[2], legacy[8], lte[8], ext[32], sa[64], nsa[64], mode, netsel[5], usage[4]; } pref[2];
static B lte_lock[512]; static int lte_lock_len = 1;
static B nr_type[4] = {2}; static B nr_pci[74]; static int have_pci;

static void bit(B *m, int b) { m[(b - 1) / 8] |= 1 << ((b - 1) % 8); }

static int put(B *o, int p, int id, const void *v, int n) {
  o[p] = id; o[p + 1] = n & 255; o[p + 2] = n >> 8;
  memcpy(o + p + 3, v, n);
  return p + 3 + n;
}

static void hw_lte(B *m) { bit(m, 1); bit(m, 3); bit(m, 7); bit(m, 28); }
static void hw_nr(B *m) { bit(m, 41); bit(m, 77); bit(m, 78); }
static const uint64_t HW_LEGACY = (1ULL << 7) | (1ULL << 8) | (1ULL << 19) | (1ULL << 22) | (1ULL << 26);

static void init(void) {
  for (int i = 0; i < 2; i++) {
    pref[i].rat[0] = 0x58;
    memcpy(pref[i].legacy, &HW_LEGACY, 8);
    hw_lte(pref[i].lte); hw_lte(pref[i].ext); hw_nr(pref[i].sa); hw_nr(pref[i].nsa);
  }
}

static void handle(struct sock *s, const B *q, int n) {
  int msg = q[3] | q[4] << 8, p = 10;
  B *o = s->rsp;
  B ok[4] = {0}, fail[4] = {1, 0, 17, 0};
  int rejected = 0;
  struct prefs *c = &pref[s->sim];
  for (int i = 7; i + 3 <= n;) {
    int id = q[i], l = q[i + 1] | q[i + 2] << 8;
    const B *v = q + i + 3;
    if (s->service == 3 && msg == 0x45 && id == 1) s->sim = v[0];
    if (msg == 0x33) {
      if (id == 0x11) memcpy(c->rat, v, 2);
      if (id == 0x12) memcpy(c->legacy, v, 8);
      if (id == 0x15) { memcpy(c->lte, v, 8); memset(c->ext, 0, 32); memcpy(c->ext, v, 8); }
      if (id == 0x24) memcpy(c->ext, v, 32);
      if (id == 0x2B) { memcpy(c->sa, v, 64); memcpy(c->nsa, v, 64); }
      if (id == 0x2F || id == 0x30) {
        if (getenv("FAKE_REJECT_INDEPENDENT")) rejected = 1;
        else memcpy(id == 0x2F ? c->sa : c->nsa, v, 64);
      }
      if (id == 0x2E) c->mode = v[0];
      if (id == 0x16) memcpy(c->netsel, v, 5);
      if (id == 0x21) memcpy(c->usage, v, 4);
    }
    if (msg == 0xD8 && id == 1) {
      int count = v[0];
      lte_lock[0] = count; lte_lock_len = 1;
      for (int k = 0; k < count; k++) { memcpy(lte_lock + lte_lock_len, v + 1 + 6 * k, 4); lte_lock_len += 4; }
    }
    if (msg == 0x10E) {
      if (id == 0x01) { memcpy(nr_type, v, 4); have_pci = 0; }
      if (id == 0x10) { memcpy(nr_pci, v, 74); have_pci = 1; }
    }
    i += 3 + l;
  }
  o[0] = 2; o[1] = q[1]; o[2] = q[2]; o[3] = q[3]; o[4] = q[4];
  p = 7;
  p = put(o, p, 2, rejected ? fail : ok, 4);
  if (s->service == 3 && msg == 0x34) {
    B m4[4] = {c->mode, 0, 0, 0};
    p = put(o, p, 0x11, c->rat, 2);
    p = put(o, p, 0x12, c->legacy, 8);
    p = put(o, p, 0x15, c->lte, 8);
    p = put(o, p, 0x23, c->ext, 32);
    p = put(o, p, 0x2C, c->sa, 64);
    p = put(o, p, 0x2D, c->nsa, 64);
    p = put(o, p, 0x2B, m4, 4);
    p = put(o, p, 0x16, c->netsel, 5);
    p = put(o, p, 0x1F, c->usage, 4);
  }
  if (s->service == 2 && msg == 0x45) {
    B lte[8] = {0};
    B lta[] = {4, 0, 1, 0, 3, 0, 7, 0, 28, 0};
    B nr[] = {3, 0, 41, 0, 77, 0, 78, 0};
    hw_lte(lte);
    p = put(o, p, 0x01, &HW_LEGACY, 8);
    p = put(o, p, 0x10, lte, 8);
    p = put(o, p, 0x12, lta, sizeof lta);
    p = put(o, p, 0x13, nr, sizeof nr);
  }
  if (msg == 0xD7) p = put(o, p, 0x10, lte_lock, lte_lock_len);
  if (msg == 0x10F) {
    p = put(o, p, 0x10, nr_type, 4);
    if (have_pci) p = put(o, p, 0x11, nr_pci, 74);
  }
  if (s->service == 3 && msg == 0x4D) {
    B lte[] = {2, 2};
    p = put(o, p, 0x14, lte, 2);
  }
  if (s->service == 3 && msg == 0x4F) {
    B sig[] = {(B)-61, (B)-11, (B)(-97 & 255), 0xFF, 85, 0}; /* rssi, rsrq, rsrp, snr*10 */
    p = put(o, p, 0x14, sig, 6);
  }
  o[5] = (p - 7) & 255; o[6] = (p - 7) >> 8;
  s->len = p;
}

typedef long s64;
static s64 sys(s64 n, s64 a, s64 b, s64 c, s64 d, s64 e, s64 f) {
  static int ready;
  if (!ready) { init(); ready = 1; }
  struct sock *s = a >= FAKE_BASE ? &socks[a - FAKE_BASE] : 0;
  switch (n) {
    case 198: /* socket */
      if (a == 1) return LISTEN_FD;
      memset(&socks[nsock % 64], 0, sizeof socks[0]);
      return FAKE_BASE + (nsock++ % 64);
    case 200: case 201: case 208: return 0; /* bind, listen, setsockopt */
    case 203: s->service = ((uint32_t *)b)[2] - 10; return 0; /* connect: port = service + 10 */
    case 206: { /* sendto */
      const B *q = (const B *)b;
      if (e) { /* QRTR control lookup */
        uint32_t r[5] = {4, ((const uint32_t *)q)[1], 1, 0, ((const uint32_t *)q)[1] + 10};
        memcpy(s->rsp, r, 20); s->len = 20;
      } else handle(s, q, c);
      return c;
    }
    case 207: { /* recvfrom */
      if (!s->len) return -1;
      int len = s->len < c ? s->len : (int)c;
      memcpy((void *)b, s->rsp, len); s->len = 0;
      return len;
    }
    case 73: return accepted ? 0 : 1; /* ppoll */
    case 242: accepted = 1; return CLIENT_FD;
    case 209: { uint32_t *cr = (uint32_t *)d; cr[0] = 1; cr[1] = 0; cr[2] = 0; return 0; }
    case 56: return syscall(SYS_openat, a, b, c, d);
    case 63: return read(a == CLIENT_FD ? 0 : (int)a, (void *)b, c);
    case 64: return write(a == CLIENT_FD ? 1 : (int)a, (void *)b, c);
    case 57: return a >= 900 ? 0 : close((int)a);
    case 101: return 0; /* nanosleep */
    case 113: return syscall(SYS_clock_gettime, a, b);
    case 93: _exit((int)a);
  }
  return -1;
}
s64 sc1(s64 n, s64 a) { return sys(n, a, 0, 0, 0, 0, 0); }
s64 sc2(s64 n, s64 a, s64 b) { return sys(n, a, b, 0, 0, 0, 0); }
s64 sc3(s64 n, s64 a, s64 b, s64 c) { return sys(n, a, b, c, 0, 0, 0); }
s64 sc4(s64 n, s64 a, s64 b, s64 c, s64 d) { return sys(n, a, b, c, d, 0, 0); }
s64 sc5(s64 n, s64 a, s64 b, s64 c, s64 d, s64 e) { return sys(n, a, b, c, d, e, 0); }
s64 sc6(s64 n, s64 a, s64 b, s64 c, s64 d, s64 e, s64 f) { return sys(n, a, b, c, d, e, f); }
