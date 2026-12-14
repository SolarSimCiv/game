package main

import "testing"

func TestCoarseHostRegions(t *testing.T) {
    tests:=[]struct{country,continent string;lon float64;want string}{
        {"US","North America",-118,"NA-WEST"},
        {"US","North America",-95,"NA-CENTRAL"},
        {"US","North America",-85,"NA-EAST"},
        {"BR","South America",-46,"SA"},
        {"DE","Europe",8,"EU"},
        {"AE","Asia",55,"ME"},
        {"ZA","Africa",28,"AF"},
        {"IN","Asia",72,"SA-ASIA"},
        {"SG","Asia",103,"SEA"},
        {"JP","Asia",139,"EA"},
        {"AU","Oceania",151,"OCE"},
    }
    for _,v:=range tests{
        if got:=coarseRegion(v.country,v.continent,v.lon);got!=v.want{
            t.Errorf("region(%s,%s,%f)=%q want %q",v.country,v.continent,v.lon,got,v.want)
        }
    }
}
func TestOnlyPublicHostIPsAreGeolocated(t *testing.T){
    for _,ip:=range []string{"127.0.0.1","192.168.1.2","10.0.0.1","172.16.1.1",
        "100.64.1.1","203.0.113.9","198.51.100.1","::1"}{
        if publicHostIP(ip){t.Errorf("unsafe address accepted: %q",ip)}
    }
    if !publicHostIP("8.8.8.8"){t.Error("public address rejected")}
}
