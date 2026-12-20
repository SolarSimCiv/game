/*
 * Apple iOS / iPadOS / tvOS HTTPS Client (NSURLSession, TLS 1.3).
 * Supports GET / POST / DELETE, Authorization: Bearer <token>, and JSON request bodies for:
 *   - Benchmark upload (https://solarsim.fun/api/benchmarks)
 *   - Not a Glitch device linking & social API (https://accounts.notaglitch.net/...)
 */
#import <Foundation/Foundation.h>
#include "hb_hal.h"

extern void hb_http_complete(int32_t slot, int32_t status, const char* body, int32_t len);

void hb_http_platform_start(int32_t slot, const char* method, const char* url,
                            const char* bearerToken, const char* jsonBody) {
    NSString* nsMethod = method && method[0] ? [NSString stringWithUTF8String:method] : @"GET";
    NSString* nsUrl = url ? [NSString stringWithUTF8String:url] : @"";
    NSURL* u = [NSURL URLWithString:nsUrl];
    if (!u) { hb_http_complete(slot, -1, "", 0); return; }

    NSMutableURLRequest* req = [NSMutableURLRequest requestWithURL:u];
    req.HTTPMethod = nsMethod;
    req.timeoutInterval = 30.0;
    [req setValue:@"application/json, */*" forHTTPHeaderField:@"Accept"];
    [req setValue:@"SolarSimCiv-Apple" forHTTPHeaderField:@"User-Agent"];
    if (bearerToken && bearerToken[0]) {
        NSString* tok = [NSString stringWithUTF8String:bearerToken];
        [req setValue:[@"Bearer " stringByAppendingString:tok] forHTTPHeaderField:@"Authorization"];
    }
    if (jsonBody) {
        req.HTTPBody = [[NSString stringWithUTF8String:jsonBody] dataUsingEncoding:NSUTF8StringEncoding];
        [req setValue:@"application/json; charset=utf-8" forHTTPHeaderField:@"Content-Type"];
    }
    NSURLSessionDataTask* task = [[NSURLSession sharedSession] dataTaskWithRequest:req
        completionHandler:^(NSData* data, NSURLResponse* resp, NSError* err) {
            if (err || ![resp isKindOfClass:[NSHTTPURLResponse class]]) {
                hb_http_complete(slot, -1, "", 0);
                return;
            }
            NSInteger code = ((NSHTTPURLResponse*) resp).statusCode;
            const char* bytes = data ? (const char*) data.bytes : "";
            int32_t len = data ? (int32_t) data.length : 0;
            hb_http_complete(slot, (int32_t) code, bytes, len);
        }];
    [task resume];
}
