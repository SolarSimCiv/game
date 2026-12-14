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
    private static void verifyMergers(Galaxy.StarSys s){
        for(boolean bigFirst:new boolean[]{true,false}){
            WebOrbitalPhysics model=WebOrbitalPhysics.create(s);
            WebOrbitalPhysics.Body a=model.bodies.get(0),b=model.bodies.get(1);
            model.bodies.clear();model.bodies.add(a);model.bodies.add(b);
            a.m=bigFirst?4:2;a.radius=bigFirst?2:1.5;
            b.m=bigFirst?2:4;b.radius=bigFirst?1.5:2;
            a.x=-.5;a.y=0;a.vx=2;a.vy=1;
            b.x=.5;b.y=0;b.vx=-2;b.vy=3;
            final double total=a.m+b.m;
            final double px=a.m*a.vx+b.m*b.vx;
            final double py=a.m*a.vy+b.m*b.vy;
            final double com=(a.m*a.x+b.m*b.x)/total;
            final double volume=Math.pow(a.radius,3)+Math.pow(b.radius,3);
            check(model.handleCollisions(),"Directly overlapping bodies did not collide");
            check(model.bodies.size()==1&&model.collisions==1,"Collision did not remove one body");
            WebOrbitalPhysics.Body merged=model.bodies.get(0);
            check(merged==(bigFirst?a:b),"The more massive body must survive");
            check(Math.abs(merged.m-total)<1e-12,"Mass lost in merger");
            check(Math.abs(merged.x-com)<1e-12,"Center of mass not conserved");
            check(Math.abs(merged.m*merged.vx-px)<1e-12,"Horizontal momentum lost");
            check(Math.abs(merged.m*merged.vy-py)<1e-12,"Vertical momentum lost");
            check(Math.abs(Math.pow(merged.radius,3)-volume)<1e-10,"Radius volume not conserved");
            check(!model.handleCollisions(),"A single body cannot collide");
        }
        WebOrbitalPhysics separated=WebOrbitalPhysics.create(s);
        separated.bodies.subList(2,separated.bodies.size()).clear();
        separated.bodies.get(0).x=-100;separated.bodies.get(1).x=100;
        separated.bodies.get(0).y=0;separated.bodies.get(1).y=0;
        separated.bodies.get(0).radius=1;separated.bodies.get(1).radius=1;
        check(!separated.handleCollisions(),"Distant bodies collided spuriously");
        WebOrbitalPhysics automatic=WebOrbitalPhysics.create(s);
        automatic.bodies.subList(2,automatic.bodies.size()).clear();
        WebOrbitalPhysics.Body left=automatic.bodies.get(0),right=automatic.bodies.get(1);
        left.x=-.5;right.x=.5;left.y=right.y=0;
        left.radius=right.radius=2;left.vx=right.vx=left.vy=right.vy=0;
        automatic.computeAccelerations();
        automatic.step(.02);
        check(automatic.bodies.size()==1&&automatic.collisions==1,
            "Velocity-Verlet step failed to integrate collision detection");
        WebOrbitalPhysics fast=WebOrbitalPhysics.create(s);
        fast.bodies.subList(2,fast.bodies.size()).clear();
        WebOrbitalPhysics.Body f1=fast.bodies.get(0),f2=fast.bodies.get(1);
        f1.m=f2.m=1;f1.radius=f2.radius=1;
        f1.x=-10;f2.x=10;f1.y=f2.y=0;
        f1.vx=1000;f2.vx=-1000;f1.vy=f2.vy=0;
        fast.computeAccelerations();fast.step(.02);
        check(fast.bodies.size()==1&&fast.collisions==1,
            "High-speed impact tunneled through without collision");
        System.out.println("PHYSICS_COLLISION_MASS_MOMENTUM_OK");
    }
    private static void verifySaveRoundTrip(Galaxy.StarSys s){
        WebOrbitalPhysics original=WebOrbitalPhysics.create(s);
        original.advanceFrame(.11);
        final double day=12.375;
        String saved=original.save(s,day);
        WebOrbitalPhysics restored=WebOrbitalPhysics.restore(s,day,saved);
        check(restored!=null,"Versioned orbital snapshot was rejected");
        check(restored.systemIndex==original.systemIndex&&restored.time==original.time,
            "Physics time or system changed after reload");
        check(restored.bodies.size()==original.bodies.size(),"Body count changed after reload");
        for(int i=0;i<original.bodies.size();i++){
            WebOrbitalPhysics.Body a=original.bodies.get(i),b=restored.bodies.get(i);
            check(a.origin==b.origin&&a.m==b.m&&a.radius==b.radius&&
                a.x==b.x&&a.y==b.y&&a.vx==b.vx&&a.vy==b.vy,
                "Body mass/position/velocity not restored exactly");
        }
        original.advanceFrame(.17);restored.advanceFrame(.17);
        for(int i=0;i<original.bodies.size();i++){
            WebOrbitalPhysics.Body a=original.bodies.get(i),b=restored.bodies.get(i);
            check(a.x==b.x&&a.y==b.y&&a.vx==b.vx&&a.vy==b.vy,
                "Restored and uninterrupted orbital trajectories diverged");
        }
        check(WebOrbitalPhysics.restore(s,day+1,saved)==null,
            "A physics save from another civilization day was accepted");
        check(WebOrbitalPhysics.restore(s,day,saved.replace(
            "\t"+s.seed+"\t","\t"+(s.seed+1)+"\t"))==null,
            "A physics snapshot from another star seed was accepted");
        check(WebOrbitalPhysics.restore(s,day,saved.replace(
            "\t"+original.bodies.get(0).m+"\t","\tNaN\t"))==null,
            "Not-a-number mass was accepted");
        check(WebOrbitalPhysics.restore(s,day,saved.substring(0,saved.length()-5))==null,
            "Truncated physics snapshot was accepted");
        // Reconstruct survivors after a merger rather than respawning the missing body.
        WebOrbitalPhysics impact=WebOrbitalPhysics.create(s);
        WebOrbitalPhysics.Body a=impact.bodies.get(0),b=impact.bodies.get(1);
        a.x=b.x;a.y=b.y;
        check(impact.handleCollisions(),"Forced impact did not merge");
        String merged=impact.save(s,day);
        WebOrbitalPhysics after=WebOrbitalPhysics.restore(s,day,merged);
        check(after!=null&&after.bodies.size()==impact.bodies.size()&&
            after.collisions==impact.collisions&&after.lastCollision.equals(impact.lastCollision),
            "Prior merger outcomes were not restored");
        for(int i=0;i<after.bodies.size();i++){
            WebOrbitalPhysics.Body c=after.bodies.get(i),d=impact.bodies.get(i);
            check(c.origin==d.origin&&c.m==d.m&&c.radius==d.radius&&
                c.x==d.x&&c.y==d.y&&c.vx==d.vx&&c.vy==d.vy,
                "Survivor state changed during saved physics restoration");
        }
        System.out.println("PHYSICS_SAVE_RESTORE_EXACT_OK");
    }
    public static void main(String[] args){
        Galaxy g=new Galaxy("Physics Checks",123456789L,0,330,50,Galaxy.lanesArg(1,30));
        verifySystem(g.systems.get(0));
        verifyMergers(g.systems.get(0));
        verifySaveRoundTrip(g.systems.get(0));
        for(Galaxy.StarSys s:g.systems)if(s.kind==4&&!s.planets.isEmpty()){
            verifySystem(s);break;
        }
        for(Galaxy.StarSys s:g.systems)if(s.planets.size()>3&&s.moonCount()>0){
            verifySystem(s);break;
        }
        System.out.println("NATIVE_GRAVITY_VERLET_OK");
    }
}
