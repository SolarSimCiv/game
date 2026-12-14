package net.notaglitch.SolarSim;

public final class WebCivSmoke {
    public static void main(String[] args) {
        WebCivGame.newGame("Web Test Galaxy",123456789L,0,330,Civ.SP_TERRESTRIAL);
        String initial=WebCivGame.status();
        if(!initial.contains("\"active\":true") || !initial.contains("\"resources\""))
            throw new AssertionError("Native Civ initialization failed");
        if (WebCivGame.civ.rivals.size() < 2 || !WebCivGame.civ.rivalsPlaced)
            throw new AssertionError("Native rival civilizations were not founded");
        double rivalTechBefore=WebCivGame.civ.rivals.get(0).tech;
        Civ.Colony h=WebCivGame.civ.colony(WebCivGame.civ.homeSys,WebCivGame.civ.homeBody);
        if(h==null || !h.settled || h.farm!=2)throw new AssertionError("Native homeworld not initialized");
        String build=WebCivGame.command("farm","");
        if(h.farm!=3)throw new AssertionError("Farm upgrade did not apply: "+build);
        String forward=WebCivGame.command("advance","2.0");
        if(WebCivGame.civ.day<1.9)throw new AssertionError("Economy did not advance: "+forward);
        if(WebCivGame.civ.rivals.get(0).tech<=rivalTechBefore)
            throw new AssertionError("Rival simulation and technology did not advance");
        String order=WebCivGame.command("sell","1,5");
        if(!order.startsWith("Market order completed"))
            throw new AssertionError("Market failed: "+order);
        String save=WebCivGame.save();
        if(!save.startsWith(Civ.SAVE_TAG+"\n"))
            throw new AssertionError("Not the original Civ save format");
        if(!WebCivGame.load(save))throw new AssertionError("Load failed");
        if(WebCivGame.civ.day<1.9)throw new AssertionError("Load failed to restore game time");
        if(WebCivGame.civ.rivals.size()<2 || WebCivGame.civ.rivals.get(0).tech<=rivalTechBefore)
            throw new AssertionError("Native rivals were not restored from the save");
        if(WebCivGame.civ.colony(h.sys,h.body).farm!=3)
            throw new AssertionError("Load failed to restore homeworld improvement");
        System.out.println("NATIVE_CIV_WEB_ENGINE_OK home="+h.body+" saveBytes="+save.length()+" day="+WebCivGame.civ.day);
    }
}
