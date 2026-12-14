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
        // Use the real native diplomacy and warship subsystems, not a browser mock.
        Civ.Rival contact=WebCivGame.civ.rivals.get(0);
        if(!WebCivGame.command("diplomacy",contact.id+",gift").contains("first contact"))
            throw new AssertionError("Uncontacted rival accepted a diplomatic action");
        contact.met=true;
        contact.mood=60;
        WebCivGame.civ.res[Civ.CR]=Math.max(WebCivGame.civ.res[Civ.CR],2000);
        String pact=WebCivGame.command("diplomacy",contact.id+",trade");
        if(!contact.trade)throw new AssertionError("Native trade pact failed: "+pact);
        String gift=WebCivGame.command("diplomacy",contact.id+",gift");
        if(!gift.contains("completed"))throw new AssertionError("Native diplomatic gift failed: "+gift);
        String report=WebCivGame.status();
        if(!report.contains("\"knownRivals\"") || !report.contains("\"trade\":true"))
            throw new AssertionError("Diplomacy not exposed to the browser dashboard");
        WebCivGame.civ.tech[Civ.T_WARSHIP]=true;
        WebCivGame.civ.res[Civ.METAL]=Math.max(WebCivGame.civ.res[Civ.METAL],500);
        WebCivGame.civ.res[Civ.FUEL]=Math.max(WebCivGame.civ.res[Civ.FUEL],500);
        double beforeShips=WebCivGame.civ.fleet;
        String fleet=WebCivGame.command("fleet","build");
        if(WebCivGame.civ.fleet!=beforeShips+1)
            throw new AssertionError("Native warship construction failed: "+fleet);
        String noRival=WebCivGame.command("diplomacy","-999,trade");
        if(!noRival.contains("first contact"))throw new AssertionError("Unknown rival was allowed");
        String save=WebCivGame.save();
        if(!save.startsWith(Civ.SAVE_TAG+"\n"))
            throw new AssertionError("Not the original Civ save format");
        if(!WebCivGame.load(save))throw new AssertionError("Load failed");
        if(WebCivGame.civ.day<1.9)throw new AssertionError("Load failed to restore game time");
        if(WebCivGame.civ.rivals.size()<2 || WebCivGame.civ.rivals.get(0).tech<=rivalTechBefore)
            throw new AssertionError("Native rivals were not restored from the save");
        if(WebCivGame.civ.colony(h.sys,h.body).farm!=3)
            throw new AssertionError("Load failed to restore homeworld improvement");
        if(!WebCivGame.civ.rival(contact.id).trade)
            throw new AssertionError("Load lost the native diplomatic trade pact");
        if(WebCivGame.civ.fleet != beforeShips+1)
            throw new AssertionError("Load lost the commissioned warship");
        String declaration=WebCivGame.command("war",contact.id+",0");
        if(!WebCivGame.civ.rival(contact.id).war || WebCivGame.civ.rival(contact.id).trade)
            throw new AssertionError("Native declaration did not start war and break trade: "+declaration);
        if(!WebCivGame.command("war",contact.id+",99").contains("Invalid cause"))
            throw new AssertionError("Invalid casus belli accepted");
        System.out.println("NATIVE_CIV_WEB_ENGINE_OK home="+h.body+" saveBytes="+save.length()+" day="+WebCivGame.civ.day);
    }
}
