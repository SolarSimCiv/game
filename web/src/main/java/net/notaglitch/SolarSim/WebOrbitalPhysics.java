package net.notaglitch.SolarSim;

import java.util.ArrayList;

/**
 * Browser's first deterministic N-body physics layer.
 *
 * The force law, softening, circular orbit initialization, zero-momentum
 * correction, and velocity-Verlet integration are ported from the original
 * SimView.computeAccelerations(), SimView.circularSpeed(), SimView.step()
 * and SimView.zeroMomentum(). Its inelastic collision-merger path conserves
 * mass, linear momentum, and center of mass as native SimView.collide does.
 * Fragmentation, hit-and-run, tidal disruption, black-hole accretion,
 * surface materials, and the native collision visual effects are still
 * pending; collisions currently merge instead of shattering.
 */
final class WebOrbitalPhysics {
    static final double G=1.0;
    static final double EPS2=0.010000000000000002;
    static final double DT=0.02;
    static final int MAX_STEPS=150;
    // SimView.physMul() controls physics separately from civilization days.
    // Run the native velocity-Verlet integrator from real elapsed frame time;
    // use a remainder so tiny 60Hz frames are not discarded.
    static final double PHYSICS_PER_SECOND=1.0;
    private double accumulator;
    static final String SAVE_TAG="simphys1";
    static final int MAX_SAVE_BODIES=512;

    static final class Body {
        final String name;
        final int color, type, planet, moon, origin;
        final boolean star;
        double m, radius;
        double x,y,vx,vy,ax,ay,previousX,previousY;
        Body(String name,int color,int type,int planet,int moon,int origin,boolean star,
             double m,double radius,double x,double y,double vx,double vy){
            this.name=name;this.color=color;this.type=type;this.origin=origin;
            this.planet=planet;this.moon=moon;this.star=star;
            this.m=m;this.radius=radius;
            this.x=x;this.y=y;this.vx=vx;this.vy=vy;
        }
    }

    final ArrayList<Body> bodies=new ArrayList<>();
    final int systemIndex;
    double time;
    int collisions;
    String lastCollision="";
    private WebOrbitalPhysics(int systemIndex){this.systemIndex=systemIndex;}

    static double circularSpeed(double mass,double distance) {
        double r2=distance*distance+EPS2;
        return Math.sqrt((G*mass*distance*distance)/(r2*Math.sqrt(r2)));
    }

    private Body add(String name,int color,int type,int planet,int moon,
                     boolean star,double mass,double radius,double x,double y,double vx,double vy){
        Body b=new Body(name,color,type,planet,moon,bodies.size(),star,
            Math.max(0.0000001,mass),Math.max(0.01,radius),x,y,vx,vy);
        bodies.add(b);
        return b;
    }

    private Body orbiter(Body host,String name,int color,int type,int planet,int moon,
                         double distance,double mass,double angle,boolean isMoon){
        double speed=circularSpeed(host.m+mass,distance);
        Body b=add(name,color,type,planet,moon,false,mass,
            Math.max(isMoon?0.3:0.4,Math.cbrt(Math.max(0.001,mass))*(type==7?1.5:type==8?1.2:0.5)),
            host.x+Math.cos(angle)*distance,host.y+Math.sin(angle)*distance,
            host.vx-Math.sin(angle)*speed,host.vy+Math.cos(angle)*speed);
        return b;
    }

    static WebOrbitalPhysics create(Galaxy.StarSys s) {
        WebOrbitalPhysics state=new WebOrbitalPhysics(s.index);
        JavaRandom random=new JavaRandom(s.seed ^ 2685821657736338717L);
        double total=Math.max(.001,s.totalMass());
        if(s.kind==4&&s.sep>0&&s.m2>0) {
            double v=Math.sqrt(G*total/s.sep);
            state.add(s.name+" A",s.color,0,-1,-1,true,s.m1,
                Galaxy.genStarRadius(s.kind,s.m1),-s.sep*s.m2/total,0,
                0,-v*s.m2/total);
            state.add(s.name+" B",s.color,0,-1,-1,true,s.m2,
                Galaxy.genStarRadius(s.kind,s.m2),s.sep*s.m1/total,0,
                0,v*s.m1/total);
        }else {
            state.add(s.name,s.color,0,-1,-1,true,s.m1,
                Galaxy.starRadius(s.kind,s.m1),0,0,0,0);
        }
        ArrayList<Body> companions=new ArrayList<>();
        for(Galaxy.Planet companion:s.sStars) {
            double angle=random.nextDouble()*Math.PI*2;
            double speed=circularSpeed(companion.m+total,companion.a);
            Body b=state.add(companion.name,companion.color,0,-1,-1,true,
                companion.m,Galaxy.genStarRadius(2,companion.m),
                companion.a*Math.cos(angle),companion.a*Math.sin(angle),
                -Math.sin(angle)*speed,Math.cos(angle)*speed);
            companions.add(b);
        }
        for(int i=0;i<s.planets.size();i++){
            Galaxy.Planet p=s.planets.get(i);
            Body host=p.host>=0&&p.host<companions.size()?companions.get(p.host):null;
            double angle=random.nextDouble()*Math.PI*2;
            Body planet;
            if(host!=null)planet=state.orbiter(host,p.name,p.color,p.type,i,-1,
                p.a,p.m,angle,false);
            else {
                double speed=circularSpeed(p.m+total,p.a);
                planet=state.add(p.name,p.color,p.type,i,-1,false,p.m,
                    Math.max(.4,Math.cbrt(Math.max(.001,p.m))*(p.type==7?1.5:p.type==8?1.2:.5)),
                    Math.cos(angle)*p.a,Math.sin(angle)*p.a,
                    -Math.sin(angle)*speed,Math.cos(angle)*speed);
            }
            for(int j=0;j<p.moons.size();j++){
                Galaxy.Moon moon=p.moons.get(j);
                double moonAngle=random.nextDouble()*Math.PI*2;
                state.orbiter(planet,moon.name,moon.color,moon.type,i,j,
                    moon.d,moon.m,moonAngle,true);
            }
        }
        state.zeroMomentum();
        state.computeAccelerations();
        return state;
    }

    void zeroMomentum(){
        double mass=0,mx=0,my=0;
        for(Body b:bodies){mass+=b.m;mx+=b.m*b.vx;my+=b.m*b.vy;}
        if(mass<=0)return;
        for(Body b:bodies){b.vx-=mx/mass;b.vy-=my/mass;}
    }

    void computeAccelerations(){
        for(Body b:bodies){b.ax=0;b.ay=0;}
        int n=bodies.size();
        for(int i=0;i<n;i++){
            Body a=bodies.get(i);
            for(int j=i+1;j<n;j++){
                Body b=bodies.get(j);
                double dx=b.x-a.x,dy=b.y-a.y;
                double rr=dx*dx+dy*dy+EPS2;
                double factor=G/(rr*Math.sqrt(rr));
                a.ax+=dx*b.m*factor;a.ay+=dy*b.m*factor;
                b.ax-=dx*a.m*factor;b.ay-=dy*a.m*factor;
            }
        }
    }

    void step(double dt){
        if(!(dt>0)||!Double.isFinite(dt))return;
        // Resolve initial overlaps before a massive star can leap through its
        // neighbour in the first integration substep.
        if(handleCollisions())computeAccelerations();
        for(Body b:bodies){
            b.previousX=b.x;b.previousY=b.y;
            b.vx+=.5*dt*b.ax;b.vy+=.5*dt*b.ay;
            b.x+=b.vx*dt;b.y+=b.vy*dt;
        }
        computeAccelerations();
        for(Body b:bodies){b.vx+=.5*dt*b.ax;b.vy+=.5*dt*b.ay;}
        // Swept collision test catches pairs that cross between two frames.
        if(handleCollisions(true))computeAccelerations();
        time+=dt;
    }

    /**
     * Native SimView.handleCollisions uses 0.9*(r1+r2) as contact distance.
     * This first browser path implements its low-energy merger branch only.
     * Collisions are discrete and deterministic; the larger mass survives.
     */
    boolean handleCollisions(){return handleCollisions(false);}

    private boolean handleCollisions(boolean swept){
        boolean merged=false;
        for(int i=0;i<bodies.size();i++){
            Body a=bodies.get(i);
            for(int j=i+1;j<bodies.size();){
                Body b=bodies.get(j);
                double dx=b.x-a.x,dy=b.y-a.y;
                double contact=.9*(a.radius+b.radius);
                boolean touch=dx*dx+dy*dy<contact*contact;
                if(!touch&&swept){
                    double pX=b.previousX-a.previousX,pY=b.previousY-a.previousY;
                    double dX=dx-pX,dY=dy-pY;
                    double len=dX*dX+dY*dY;
                    if(len>1e-15){
                        double t=Math.max(0,Math.min(1,-(pX*dX+pY*dY)/len));
                        double nearX=pX+t*dX,nearY=pY+t*dY;
                        touch=nearX*nearX+nearY*nearY<contact*contact;
                    }
                }
                if(!touch){j++;continue;}
                // These six equations are the native SimView.collide
                // center-of-mass and momentum-conserving inelastic merger.
                Body survivor=a.m>=b.m?a:b;
                Body absorbed=survivor==a?b:a;
                double combined=a.m+b.m;
                double px=a.m*a.vx+b.m*b.vx;
                double py=a.m*a.vy+b.m*b.vy;
                double comX=(a.m*a.x+b.m*b.x)/combined;
                double comY=(a.m*a.y+b.m*b.y)/combined;
                double newRadius=Math.cbrt(a.radius*a.radius*a.radius+
                    b.radius*b.radius*b.radius);
                survivor.x=comX;survivor.y=comY;
                survivor.vx=px/combined;survivor.vy=py/combined;
                survivor.m=combined;survivor.radius=newRadius;
                survivor.previousX=survivor.x;survivor.previousY=survivor.y;
                lastCollision=a.name+" + "+b.name;
                collisions++;
                merged=true;
                bodies.remove(survivor==a?j:i);
                if(survivor!=a){a=survivor;i--;break;}
                // Keep scanning for chained impacts on the survivor.
            }
        }
        return merged;
    }

    void advance(double civDays){
        // Explicit manual day advances retain their own simulation path.
        advanceFrame(Math.min(30,Math.max(0,civDays)));
    }

    void advanceFrame(double seconds){
        if(!Double.isFinite(seconds)||seconds<=0)return;
        accumulator+=Math.min(.3,seconds)*PHYSICS_PER_SECOND;
        int iterations=0;
        while(accumulator>=DT&&iterations<MAX_STEPS){
            step(DT);
            accumulator-=DT;
            iterations++;
        }
    }

    /** Versioned browser-only orbital snapshot, bound to the same generated
     * star system and native Civ day. Existing Civ.save() remains unchanged. */
    String save(Galaxy.StarSys system,double civDay){
        if(system==null||system.index!=systemIndex||bodies.isEmpty()||
            bodies.size()>MAX_SAVE_BODIES)throw new IllegalStateException("Invalid orbital save state");
        String collision=lastCollision.replace('\t',' ').replace('\n',' ').replace('\r',' ');
        if(collision.length()>160)collision=collision.substring(0,160);
        StringBuilder out=new StringBuilder(128+bodies.size()*120);
        out.append(SAVE_TAG).append('\n');
        out.append("sys\t").append(systemIndex).append('\t').append(system.seed)
            .append('\t').append(civDay).append('\t').append(time)
            .append('\t').append(accumulator).append('\t').append(collisions)
            .append('\t').append(collision).append('\t').append(bodies.size()).append('\n');
        for(Body b:bodies){
            out.append("b\t").append(b.origin).append('\t').append(b.m)
                .append('\t').append(b.radius).append('\t').append(b.x)
                .append('\t').append(b.y).append('\t').append(b.vx)
                .append('\t').append(b.vy).append('\n');
        }
        return out.toString();
    }

    private static double finite(String text,double min,double max) {
        double v=Double.parseDouble(text);
        if(!Double.isFinite(v)||v<min||v>max)
            throw new IllegalArgumentException("Invalid physics number");
        return v;
    }

    /** Validate the entire snapshot before replacing the live physics state.
     * Indexes refer to immutable generated identities: mergers remove bodies
     * but never invent new identities in the current browser implementation.
     * Return null for corrupt/mismatched save data; no partial mutation.
     */
    static WebOrbitalPhysics restore(Galaxy.StarSys system,double civDay,String text) {
        if(system==null||text==null||text.length()>150000||
            !text.startsWith(SAVE_TAG+"\n"))return null;
        try {
            String[] lines=text.split("\n",-1);
            if(lines.length<4||!lines[0].equals(SAVE_TAG))return null;
            String[] head=lines[1].split("\t",-1);
            if(head.length!=9||!head[0].equals("sys")||
                Integer.parseInt(head[1])!=system.index||
                Long.parseLong(head[2])!=system.seed)return null;
            double savedDay=finite(head[3],0,1e12);
            if(!Double.isFinite(civDay)||Math.abs(savedDay-civDay)>0.0001)return null;
            double savedTime=finite(head[4],0,1e12);
            double remainder=finite(head[5],0,DT+1e-8);
            int events=Integer.parseInt(head[6]);
            if(events<0||events>1000000||head[7].length()>160||
                head[7].indexOf('\r')>=0)return null;
            int count=Integer.parseInt(head[8]);
            WebOrbitalPhysics baseline=create(system);
            if(count<1||count>MAX_SAVE_BODIES||count>baseline.bodies.size()||
                lines.length!=count+3||!lines[count+2].isEmpty())return null;
            WebOrbitalPhysics result=new WebOrbitalPhysics(system.index);
            boolean[] seen=new boolean[baseline.bodies.size()];
            for(int i=0;i<count;i++){
                String[] row=lines[i+2].split("\t",-1);
                if(row.length!=8||!row[0].equals("b"))return null;
                int id=Integer.parseInt(row[1]);
                if(id<0||id>=seen.length||seen[id])return null;
                seen[id]=true;
                Body b=baseline.bodies.get(id);
                b.m=finite(row[2],0.000000001,1e15);
                b.radius=finite(row[3],0.000000001,1e10);
                b.x=finite(row[4],-1e12,1e12);b.y=finite(row[5],-1e12,1e12);
                b.vx=finite(row[6],-1e10,1e10);b.vy=finite(row[7],-1e10,1e10);
                b.previousX=b.x;b.previousY=b.y;
                result.bodies.add(b);
            }
            result.time=savedTime;result.accumulator=remainder;
            result.collisions=events;result.lastCollision=head[7];
            result.computeAccelerations();
            return result;
        }catch(RuntimeException badSave){return null;}
    }

    double momentum(){
        double x=0,y=0;
        for(Body b:bodies){x+=b.m*b.vx;y+=b.m*b.vy;}
        return Math.hypot(x,y);
    }

    double energy(){
        double energy=0;
        for(int i=0;i<bodies.size();i++){
            Body a=bodies.get(i);
            energy+=.5*a.m*(a.vx*a.vx+a.vy*a.vy);
            for(int j=i+1;j<bodies.size();j++){
                Body b=bodies.get(j);
                energy-=G*a.m*b.m/Math.sqrt(
                    Math.pow(a.x-b.x,2)+Math.pow(a.y-b.y,2)+EPS2);
            }
        }
        return energy;
    }
}
