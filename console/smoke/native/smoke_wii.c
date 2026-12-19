#include <gccore.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <fat.h>
#include <wiiuse/wpad.h>
#include <ogc/system.h>
#include <stdint.h>

const char* hb_fs_home_dir(void) {
    return "sd:/apps/solarsimciv";
}

void hb_log_write(const char* utf8, int len) {
    if (!utf8 || len <= 0) return;
    char tmp[256];
    while (len > 0) {
        int n = len > 255 ? 255 : len;
        memcpy(tmp, utf8, (size_t) n);
        tmp[n] = '\0';
        SYS_Report("%s", tmp);
        utf8 += n;
        len -= n;
    }
}

void smoke_report(int32_t checksum, int32_t gcObjects, int32_t floatBits, int32_t longLo, int32_t longHi) {
    SYS_Report("[WiiSmoke] checksum=0x%08x gcObjects=%d floatBits=0x%08x doubleBits=0x%08x%08x\n",
        (unsigned) checksum, (int) gcObjects, (unsigned) floatBits, (unsigned) longHi, (unsigned) longLo);
}

/* TeaVM generates main(argc, argv) inside all.c */
int __real_main(int argc, char** argv);
