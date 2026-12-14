package main

import (
    "encoding/json"
    "io"
    "net"
    "net/http"
    "strings"
    "sync"
    "time"
)

// A public GAME listing contains only a coarse region code. Never send an
// IP address, geographical coordinates, or a player identifier to the website.
// The relay discovers each public room host's approximate region from its
// *TCP peer* IP; the client's INFO message is not trusted for geolocation.
type regionCacheEntry struct {
    code string
    expires time.Time
}
var regionCacheMu sync.Mutex
var regionCache = map[string]regionCacheEntry{}
var regionHTTP = &http.Client{Timeout: 3*time.Second}

func publicHostIP(ip string) bool {
    a:=net.ParseIP(ip)
    if a==nil || a.To4()==nil || !a.IsGlobalUnicast() || a.IsPrivate() {return false}
    b:=a.To4()
    if b[0]==100 && b[1]>=64 && b[1]<=127{return false}
    if b[0]==198 && (b[1]==18 || b[1]==19){return false}
    if b[0]==192 && b[1]==0 && (b[2]==0 || b[2]==2){return false}
    if b[0]==198 && b[1]==51 && b[2]==100{return false}
    if b[0]==203 && b[1]==0 && b[2]==113{return false}
    return true
}

func coarseRegion(code,continent string, longitude float64) string {
    code=strings.ToUpper(code)
    switch code {
    case "AE","BH","CY","IL","IQ","IR","JO","KW","LB","OM","PS","QA","SA","SY","TR","YE":return "ME"
    case "AF","BD","BT","IN","LK","MV","NP","PK":return "SA-ASIA"
    case "BN","ID","KH","LA","MM","MY","PH","SG","TH","TL","VN":return "SEA"
    case "CN","HK","JP","KP","KR","MN","MO","TW":return "EA"
    }
    switch strings.ToLower(continent) {
    case "south america":return "SA"
    case "africa":return "AF"
    case "europe":return "EU"
    case "oceania":return "OCE"
    case "asia":if longitude>=100{return "EA"};return "ME"
    case "north america":
        if longitude<=-108{return "NA-WEST"}
        if longitude<=-90{return "NA-CENTRAL"}
        return "NA-EAST"
    }
    return ""
}
func regionOf(ip string) string {
    if !publicHostIP(ip){return ""} // local dedicated games inherit relay region
    regionCacheMu.Lock()
    entry,hit:=regionCache[ip]
    if hit && time.Now().Before(entry.expires){
        regionCacheMu.Unlock()
        return entry.code
    }
    regionCacheMu.Unlock()
    code:=""
    response,err:=regionHTTP.Get("https://ipwho.is/"+ip)
    if err==nil {
        defer response.Body.Close()
        if response.StatusCode==http.StatusOK {
            var result struct {
                Success bool `json:"success"`
                CountryCode string `json:"country_code"`
                Continent string `json:"continent"`
                Longitude float64 `json:"longitude"`
            }
            if json.NewDecoder(io.LimitReader(response.Body,4096)).Decode(&result)==nil && result.Success {
                code=coarseRegion(result.CountryCode,result.Continent,result.Longitude)
            }
        }
    }
    ttl:=5*time.Minute
    if code!=""{ttl=24*time.Hour}
    regionCacheMu.Lock()
    regionCache[ip]=regionCacheEntry{code:code,expires:time.Now().Add(ttl)}
    regionCacheMu.Unlock()
    return code
}

func resolveRoomRegion(r *room) {
    if !r.listed{return}
    go func(){
        region:=regionOf(r.hostIP)
        r.mu.Lock()
        r.regionCode=region
        r.mu.Unlock()
    }()
}

func roomRegion(r *room) string {
    r.mu.Lock()
    defer r.mu.Unlock()
    return r.regionCode
}
