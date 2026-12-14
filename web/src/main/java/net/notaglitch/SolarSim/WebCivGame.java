package net.notaglitch.SolarSim;

import java.util.ArrayList;
import java.util.Locale;

/**
 * Browser adapter for the game's ORIGINAL Civ model.
 * No gameplay values or research tree are duplicated in JavaScript.
 * Android-only orbital physics/flight controls are not part of this adapter yet.
 */
final class WebCivGame {
    static Galaxy galaxy;
    static Civ civ;
    static String last = "Choose your galaxy to begin.";
    // Rivals use the native galaxy's typical biome shares until rendered surface
    // measurements are available. This matches Rivals.zonesOf's native fallback.
    private static final Rivals.Zoner ZONER = new Rivals.Zoner() {
        public double[] zones(int sys, String body, int ptype, double mass) {
            return Civ.defaultZones(ptype);
        }
    };
    private static double dailyFraction = 0.0;

    private static Galaxy.StarSys at(int index) {
        if (galaxy == null || index < 0 || index >= galaxy.systems.size()) return null;
        return galaxy.systems.get(index);
    }

    static void newGame(String name, long seed, int shape, int stars, int species) {
        if (stars != GalaxySnapshot.DEFAULT_STARS || shape < 0 || shape >= Galaxy.TYPE_NAMES.length)
            throw new IllegalArgumentException("Only native default-size galaxies and five standard shapes are available.");
        if (name == null || name.length() < 1 || name.length() > 60)
            throw new IllegalArgumentException("Galaxy name must have 1–60 characters");
        if (species < 0 || species >= Civ.NSPECIES) throw new IllegalArgumentException("Invalid species.");
        Galaxy g = new Galaxy(name, seed, shape, stars, 50, Galaxy.lanesArg(1, 30));
        Galaxy.StarSys homeSystem = g.randomHabitable(new JavaRandom(g.seed), null);
        if (homeSystem == null) {
            for (Galaxy.StarSys system : g.systems) {
                if (system.kind == 2) {homeSystem = system;break;}
            }
        }
        if (homeSystem == null) homeSystem = g.systems.get(0);
        Galaxy.Planet home = WebHome.ensureHome(homeSystem,null,species);
        if (home == null) throw new IllegalStateException("No homeworld could be created");
        Civ c = Civ.found(homeSystem.index,homeSystem.name,home.name,home.type,species);
        c.fog=true;
        c.seen.add(homeSystem.index);
        galaxy=g;
        civ=c;
        attach();
        dailyFraction=0.0;
        // Native CivView enables rivals in normal single-player games; placing
        // them once and ticking their model is essential to genuine gameplay.
        if (!c.rivalsPlaced) Rivals.place(c,g,ZONER);
        last="Founded your "+Civ.SPECIES_NAMES[species]+" civilization on "+home.name+".";
        c.events.add(last);
    }

    static void attach() {
        if (galaxy == null || civ == null) return;
        civ.galaxyRef=galaxy;
        civ.specials=new Civ.Specials() {
            public int tag(int sys,String body) {
                Galaxy.StarSys s=at(sys);
                return s == null ? 0 : Galaxy.tagOf(s,body);
            }
            public int special(int sys) {
                Galaxy.StarSys s=at(sys);return s==null?-1:s.special;
            }
            public int starKind(int sys) {
                Galaxy.StarSys s=at(sys);return s==null?-1:s.kind;
            }
            public int ptype(int sys,String body) {
                Galaxy.StarSys s=at(sys);
                if(s==null)return -1;
                for(Galaxy.Planet p:s.planets) {
                    if(body.equals(p.name))return p.type;
                    for(Galaxy.Moon m:p.moons)if(body.equals(m.name))return m.type;
                }
                return -1;
            }
            public boolean ringed(int sys,String body) {
                Galaxy.StarSys s=at(sys);
                if(s==null)return false;
                for(Galaxy.Planet p:s.planets)if(body.equals(p.name))return p.rings;
                return false;
            }
            public String parentOf(int sys,String body) {
                Galaxy.StarSys s=at(sys);
                if(s==null)return null;
                for(Galaxy.Planet p:s.planets)
                    for(Galaxy.Moon m:p.moons)if(body.equals(m.name))return p.name;
                return null;
            }
            public int jumps(int a,int b) {
                if(a==b)return 0;
                if(at(a)==null || at(b)==null)return 99;
                int[] path=galaxy.route(a,b);
                return path==null?99:Math.max(0,path.length-1);
            }
        };
    }

    static String command(String op,String value) {
        if(civ == null)return last="Start a civilization first.";
        try {
            switch(op) {
                case "advance": {
                    double dt=Double.parseDouble(value);
                    if(!Double.isFinite(dt) || dt <= 0 || dt > 30)
                        return last="Choose between 0 and 30 days.";
                    final Civ c=civ;
                    final Civ.Deposits deposits=new Civ.Deposits(){
                        public double[] of(Civ.Colony colony) {
                            Galaxy.StarSys s=at(colony.sys);
                            return c.deposits(s==null?colony.sys:s.seed,colony.sys,colony.body,colony.ptype);
                        }
                    };
                    double remain=dt;
                    while(remain > 0.00000001) {
                        double step=Math.min(remain,1.0-dailyFraction);
                        if (dailyFraction + step >= 0.99999999) {
                            // Mirrors CivView's daily sequence, including wars,
                            // diplomacy, rival expansion, supply and logistics.
                            Rivals.tick(c,galaxy,1,ZONER);
                            Logistics.day(c,galaxy,1);
                            dailyFraction=0;
                        } else dailyFraction+=step;
                        c.tick(step,deposits);
                        remain-=step;
                    }
                    last=String.format(Locale.US,"Advanced %.2f days using native Civ, rivals and logistics.",dt);
                    return last;
                }
                case "diplomacy": {
                    String[] parts=value.split(",",2);
                    if(parts.length!=2)return last="Choose a civilization and diplomatic action.";
                    int id=Integer.parseInt(parts[0]);
                    Civ.Rival r=civ.rival(id);
                    if(r==null || !r.met || r.gone)
                        return last="Diplomacy requires first contact with an active civilization.";
                    String action=parts[1];
                    String blocked;
                    switch(action) {
                        case "trade": blocked=Diplomacy.signTrade(civ,r);break;
                        case "endTrade":
                            if(!r.trade)return last="No trade agreement to end.";
                            Diplomacy.endTrade(civ,r);blocked=null;break;
                        case "cohab": blocked=Diplomacy.signCohab(civ,r);break;
                        case "endCohab":
                            if(!r.cohab)return last="No cohabitation treaty to end.";
                            Diplomacy.endCohab(civ,r);blocked=null;break;
                        case "gift": blocked=Diplomacy.gift(civ,r);break;
                        case "charts": blocked=Diplomacy.shareCharts(civ,galaxy,r);break;
                        case "institute": blocked=Diplomacy.buildInstitute(civ,r);break;
                        case "passage": blocked=Diplomacy.signPassage(civ,r);break;
                        case "lease": blocked=Diplomacy.signLease(civ,r,ZONER);break;
                        case "migrants": blocked=Diplomacy.welcomeMigrants(civ,r);break;
                        case "accept": blocked=Diplomacy.accept(civ,galaxy,r,ZONER);break;
                        case "decline":
                            if(r.offer==Diplomacy.OF_NONE)return last="No pending diplomatic proposal.";
                            Diplomacy.decline(civ,r);blocked=null;break;
                        case "peace": blocked=War.offerPeace(civ,r);break;
                        default:return last="Unknown diplomatic action.";
                    }
                    if(blocked!=null)return last=blocked;
                    return last="Diplomacy: "+action+" with "+r.full()+" completed.";
                }
                case "fleet": {
                    String blocked;
                    if("build".equals(value))blocked=War.buildShip(civ);
                    else if("scrap".equals(value))blocked=War.scrapShip(civ);
                    else return last="Unknown fleet action.";
                    return last=blocked==null?("Fleet action "+value+" completed."):blocked;
                }
                case "war": {
                    String[] parts=value.split(",",2);
                    if(parts.length!=2)return last="Choose a civilization and cause for war.";
                    int id=Integer.parseInt(parts[0]), cause=Integer.parseInt(parts[1]);
                    if(cause<War.CB_NONE || cause>War.CB_BLOCKADE)
                        return last="Invalid cause for war.";
                    Civ.Rival r=civ.rival(id);
                    if(r==null || !r.met || r.gone)
                        return last="You must make first contact before declaring war.";
                    String blocked=War.declare(civ,galaxy,r,cause);
                    if(blocked!=null)return last=blocked;
                    return last="Declared war on "+r.full()+" using the native warfare model.";
                }
                case "research": {
                    int id=Integer.parseInt(value);
                    if(id<0 || id>=Civ.TECHS.length)return last="Invalid research ID.";
                    Civ.Tech tech=Civ.TECHS[id];
                    last=civ.research(tech) ? "Started "+civ.techName(tech) :
                        "Cannot research "+civ.techName(tech)+" yet. Check prerequisites, resources and slots.";
                    return last;
                }
                case "farm": {
                    Civ.Colony c=civ.colony(civ.homeSys,civ.homeBody);
                    if(c==null || !civ.canFarm(c) || c.farm>=civ.maxFarm(c))
                        return last="No farm upgrade available for your homeworld.";
                    double[] cost=Civ.farmCost(c.farm), mats=civ.farmMats(c,c.farm);
                    if(!civ.afford(cost) || !civ.affordMats(c.sys,mats))
                        return last="Not enough resources or materials for a farm upgrade.";
                    civ.pay(cost,0);civ.payMats(c.sys,mats);c.farm++;
                    return last="Built native "+civ.farmNameOf(c)+" level "+c.farm+".";
                }
                case "mine": {
                    Civ.Colony c=civ.colony(civ.homeSys,civ.homeBody);
                    if(c==null || c.mine<1 || c.mine>=civ.maxMine(c))
                        return last="A mining rig is required before it can be upgraded.";
                    double[] cost=Civ.mineUpgradeCost(c.mine);
                    if(!civ.afford(cost))return last="Not enough resources for mine upgrade.";
                    civ.pay(cost,0);c.mine++;
                    return last="Upgraded native mine to level "+c.mine+".";
                }
                case "buy": case "sell": {
                    String[] parts=value.split(",",-1);
                    if(parts.length!=2)return last="Invalid market order.";
                    int resource=Integer.parseInt(parts[0]);
                    double amount=Double.parseDouble(parts[1]);
                    if(resource<Civ.FOOD || resource>=Civ.SCI || !Double.isFinite(amount) ||
                       amount<=0 || amount>10000)return last="Market amount must be 1–10,000 and resource must be tradable.";
                    boolean ok="buy".equals(op)?civ.buy(resource,amount):civ.sell(resource,amount);
                    return last=ok?("Market order completed: "+op+" "+amount+" "+civ.resNames()[resource]):
                        "Market order refused: insufficient funds, stock or restricted resource.";
                }
                default:return last="Unknown civilization command.";
            }
        } catch (RuntimeException e) {
            return last="Command failed: "+e.getMessage();
        }
    }

    static boolean load(String save) {
        if(galaxy==null || save==null || save.length()>1500000 ||
           !save.startsWith(Civ.SAVE_TAG+"\n"))return false;
        Civ restored=Civ.load(save);
        if(restored==null || restored.homeSys<0 || at(restored.homeSys)==null)return false;
        // Recreate the exact native home system before attaching the Civ save.
        Galaxy.StarSys s=at(restored.homeSys);
        WebHome.ensureHome(s,restored.homeBody,restored.species);
        civ=restored;
        attach();
        // Restore the native day boundary so advancing a partial day after
        // reloading doesn't tick rivals/logistics too early or too late.
        dailyFraction=Math.max(0.0,restored.day-Math.floor(restored.day));
        last="Loaded your native civilization save.";
        return true;
    }

    static String save() {
        if(civ==null)throw new IllegalStateException("No active civilization");
        return civ.save();
    }

    static void quote(StringBuilder out,String value) {
        out.append('"');
        if(value!=null)for(int i=0;i<value.length();i++){
            char ch=value.charAt(i);
            if(ch=='"' || ch=='\\')out.append('\\').append(ch);
            else if(ch<32) {
                String h=Integer.toHexString(ch);
                out.append("\\u");
                for(int k=h.length();k<4;k++)out.append('0');
                out.append(h);
            }else out.append(ch);
        }
        out.append('"');
    }

    static String status() {
        if(civ==null)return "{\"active\":false}";
        StringBuilder out=new StringBuilder(24000);
        out.append("{\"active\":true,\"day\":").append(civ.day)
           .append(",\"age\":").append(civ.age())
           .append(",\"homeSystem\":").append(civ.homeSys)
           .append(",\"homeWorld\":");quote(out,civ.homeBody);
        out.append(",\"species\":");quote(out,Civ.SPECIES_NAMES[civ.species]);
        out.append(",\"last\":");quote(out,last);
        out.append(",\"won\":").append(civ.won)
           .append(",\"researchSlots\":").append(civ.researchSlots());
        out.append(",\"resources\":[");
        for(int i=0;i<Civ.RES_NAMES.length;i++){
            if(i>0)out.append(',');
            out.append("{\"id\":").append(i).append(",\"name\":");quote(out,civ.resNames()[i]);
            out.append(",\"short\":");quote(out,civ.resShort()[i]);
            out.append(",\"value\":").append(civ.res[i]).append(",\"rate\":").append(civ.rate[i]);
            out.append('}');
        }
        out.append("],\"colonies\":[");
        for(int i=0;i<civ.colonies.size();i++){
            Civ.Colony c=civ.colonies.get(i);
            if(i>0)out.append(',');
            out.append("{\"system\":").append(c.sys).append(",\"body\":");quote(out,c.body);
            out.append(",\"population\":").append(c.pop).append(",\"cap\":").append(c.cap)
               .append(",\"farm\":").append(c.farm).append(",\"mine\":").append(c.mine)
               .append(",\"maxFarm\":").append(civ.maxFarm(c)).append(",\"maxMine\":").append(civ.maxMine(c))
               .append(",\"linked\":").append(c.linked).append(",\"port\":").append(c.port)
               .append(",\"settled\":").append(c.settled).append('}');
        }
        out.append("],\"techs\":[");
        for(int i=0;i<Civ.TECHS.length;i++){
            Civ.Tech t=Civ.TECHS[i];
            if(!civ.forMe(t))continue;
            if(out.charAt(out.length()-1)!='[')out.append(',');
            out.append("{\"id\":").append(t.id).append(",\"name\":");
            quote(out,civ.techName(t));
            out.append(",\"branch\":");quote(out,Civ.BRANCH_NAMES[t.branch]);
            out.append(",\"tier\":").append(t.tier)
               .append(",\"cost\":").append(civ.techSci(t))
               .append(",\"exo\":").append(t.exo)
               .append(",\"known\":").append(civ.tech[t.id])
               .append(",\"available\":").append(civ.canResearch(t))
               .append(",\"visible\":").append(civ.techShown(t))
               .append('}');
        }
        out.append("],\"events\":[");
        int count=0;
        for(int i=Math.max(0,civ.events.size()-15);i<civ.events.size();i++){
            if(count++>0)out.append(',');
            quote(out,civ.events.get(i));
        }
        out.append("],\"goals\":[");
        for(int i=0;i<civ.goals.length;i++){
            if(i>0)out.append(',');
            out.append("{\"name\":");quote(out,Civ.GOALS[i]);
            out.append(",\"done\":").append(civ.goals[i]).append('}');
        }
        out.append("],\"reputation\":").append(civ.reputation)
           .append(",\"warships\":").append(civ.fleet)
           .append(",\"warshipBuildBlock\":");quote(out,War.buildBlock(civ));
        out.append(",\"knownRivals\":[");
        int discovered=0;
        for (Civ.Rival rival : civ.rivals) {
            if (!rival.met || rival.gone) continue;
            if(discovered++>0)out.append(',');
            out.append("{\"id\":").append(rival.id).append(",\"name\":");
            quote(out,rival.full());
            out.append(",\"species\":");quote(out,Civ.SPECIES_NAMES[rival.species]);
            out.append(",\"worlds\":").append(civ.rivalWorlds(rival.id));
            out.append(",\"population\":").append(civ.rivalPop(rival.id));
            out.append(",\"techAge\":").append(rival.tech);
            out.append(",\"mood\":").append(rival.mood);
            out.append(",\"war\":").append(rival.war);
            out.append(",\"trade\":").append(rival.trade)
               .append(",\"cohab\":").append(rival.cohab)
               .append(",\"passage\":").append(rival.passage)
               .append(",\"charts\":").append(rival.charts)
               .append(",\"institute\":").append(rival.institute)
               .append(",\"lease\":").append(rival.leaseSys >= 0)
               .append(",\"offer\":").append(rival.offer);
            out.append(",\"offerText\":");quote(out,Diplomacy.offerText(civ,rival));
            out.append(",\"tradeBlock\":");quote(out,Diplomacy.tradeBlock(civ,rival));
            out.append(",\"cohabBlock\":");quote(out,Diplomacy.cohabBlock(civ,rival));
            out.append(",\"passageBlock\":");quote(out,Diplomacy.passageBlock(civ,rival));
            out.append(",\"chartsBlock\":");quote(out,Diplomacy.chartsBlock(civ,rival));
            out.append(",\"instituteBlock\":");quote(out,Diplomacy.instituteBlock(civ,rival));
            out.append(",\"giftBlock\":");quote(out,Diplomacy.giftBlock(civ,rival));
            out.append(",\"leaseBlock\":");quote(out,Diplomacy.leaseBlock(civ,rival,ZONER));
            out.append(",\"migrantsBlock\":");quote(out,Diplomacy.welcomeBlock(civ,rival));
            out.append(",\"peaceBlock\":");quote(out,rival.war?null:"Not at war");
            out.append(",\"warBlock\":");quote(out,War.declareBlock(civ,rival));
            out.append('}');
        }
        out.append("],\"fleets\":").append(civ.crafts.size())
            .append(",\"starships\":").append(civ.transit.size())
            .append(",\"rivals\":").append(civ.rivals.size())
            .append('}');
        return out.toString();
    }
    private WebCivGame(){}
}
