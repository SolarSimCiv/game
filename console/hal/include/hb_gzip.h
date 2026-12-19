#pragma once
#include <stdint.h>

/* Both return a malloc'd buffer the caller frees, or NULL. hb_gunzip refuses a result over maxOut bytes. */
uint8_t* hb_gunzip(const uint8_t* gz, int32_t len, int32_t maxOut, int32_t* outLen);
uint8_t* hb_gzip(const uint8_t* data, int32_t len, int32_t* outLen);
