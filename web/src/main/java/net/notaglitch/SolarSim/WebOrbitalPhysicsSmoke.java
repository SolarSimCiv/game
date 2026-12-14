package net.notaglitch.SolarSim;
/** Executable physics regression tests on both JVM and TeaVM implementations. */
public final class WebOrbitalPhysicsSmoke {
    private static void check(boolean ok,String message){
        if(!ok)throw new IllegalStateException(message);
    }
    private static void verifySystem(Galaxy.StarSys s){
        WebOrbitalPhysics model=WebOrbitalPhysics.create(s);
        WebOrbitalPhysics twin=WebOrbitalPhysics.create(s);
        check(model.bodies.size()==twin.bodies.size()&&model.bodies.size()>1,
            "Physics body initialization failed");
        for(int i=0;i<model.bodies.size();i++){
            WebOrbitalPhysics.Body a=model.bodies.get(i),b=twin.bodies.get(i);
            check(a.x==b.x&&a.y==b.y&&a.vx==b.vx&&a.vy==b.vy,"Physics initialization not deterministic");
        }
        double before=model.momentum();
        double energy=model.energy();
        check(Double.isFinite(energy)&&before<1e-8,"Initial system mass/momentum invalid: "+before);
        for(int i=0;i<300;i++){model.step(.02);twin.step(.02);}
        for(int i=0;i<model.bodies.size();i++){
            WebOrbitalPhysics.Body a=model.bodies.get(i),b=twin.bodies.get(i);
            check(Double.isFinite(a.x)&&Double.isFinite(a.y)&&Double.isFinite(a.vx)&&Double.isFinite(a.vy),
                "Body evolved to invalid position");
            check(a.x==b.x&&a.y==b.y&&a.vx==b.vx&&a.vy==b.vy,"Physics substeps not deterministic");
        }
        double finalMomentum=model.momentum();
        double relativeEnergy=Math.abs(model.energy()-energy)/Math.max(1,Math.abs(energy));
        check(finalMomentum<1e-7,"Total momentum drift: "+finalMomentum);
        check(relativeEnergy<0.1,"Energy drift beyond safe preview limits: "+relativeEnergy);
        System.out.println("PHYSICS_SYSTEM_OK "+s.name+" bodies="+model.bodies.size()+
            " momentum="+finalMomentum+" relativeEnergy="+relativeEnergy);
    }
    public static void main(String[] args){
        Galaxy g=new Galaxy("Physics Checks",123456789L,0,330,50,Galaxy.lanesArg(1,30));
        verifySystem(g.systems.get(0));
        for(Galaxy.StarSys s:g.systems)if(s.kind==4&&!s.planets.isEmpty()){
            verifySystem(s);break;
        }
        for(Galaxy.StarSys s:g.systems)if(s.planets.size()>3&&s.moonCount()>0){
            verifySystem(s);break;
        }
        System.out.println("NATIVE_GRAVITY_VERLET_OK");
    }
}
