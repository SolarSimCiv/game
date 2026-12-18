'use strict';
/**
 * Draws a SolarSim galaxy the way the game's own map does (SimView.drawGalaxy, CivView.buildTerritories, Hazard.drawMap).
 * The dedicated server's map page and solarsim.fun use this same file: change server/src/main/resources/galaxy-view.js in
 * the game repository and copy it to js/galaxy-view.js on the website.
 */
(function(){
  const GRID=240; // identical to CivView.TERR_N
  const rgba=(hex,a)=>{const n=parseInt(/^#[0-9a-f]{6}$/i.test(hex)?hex.slice(1):'9fb4d8',16);return `rgba(${n>>16},${n>>8&255},${n&255},${a})`};
  class GalaxyView{
    constructor(canvas,onSelect){
      this.canvas=canvas;this.g=canvas.getContext('2d');this.onSelect=onSelect||(()=>{});
      this.data=null;this.selected=-1;this.zoom=1;this.panX=0;this.panY=0;this.lanes=true;this.territory=true;
      this.regions=[];this.regionKey='';this.pointers=new Map();this.queued=false;
      this.listen();
      new ResizeObserver(()=>this.resize()).observe(canvas);
      this.resize();
    }
    set(data){
      const first=!this.data?.systems?.length;
      this.data=data;
      if(!data?.systems?.length){this.draw();return}
      const shown=data.systems.filter(s=>!s.merged);
      let left=Infinity,right=-Infinity,top=Infinity,bottom=-Infinity;
      for(const s of shown){left=Math.min(left,s.x);right=Math.max(right,s.x);top=Math.min(top,s.y);bottom=Math.max(bottom,s.y)}
      this.box={x:(left+right)/2,y:(top+bottom)/2,w:Math.max(1,right-left),h:Math.max(1,bottom-top)};
      const len=(data.lanes||[]).map(([a,b])=>data.systems[a]&&data.systems[b]?Math.hypot(data.systems[a].x-data.systems[b].x,data.systems[a].y-data.systems[b].y):0);
      this.usual=len.length?[...len].sort((a,b)=>a-b)[len.length>>1]||1:this.box.w/20;
      this.bridge=len.map(l=>l>2.2*this.usual);
      this.buildRegions();
      if(first)this.reset();else this.draw();
    }
    // ---- view
    get dpr(){return this.canvas.width/Math.max(1,this.canvas.clientWidth)}
    get fit(){return this.box?Math.min(this.canvas.width*.9/this.box.w,this.canvas.height*.9/this.box.h):1}
    get scale(){return this.fit*this.zoom}
    xy(s){return [this.canvas.width/2+(s.x-this.box.x)*this.scale+this.panX,this.canvas.height/2+(s.y-this.box.y)*this.scale+this.panY]}
    resize(){
      const r=this.canvas.getBoundingClientRect(),d=Math.min(2,window.devicePixelRatio||1);
      const w=Math.max(1,Math.round(r.width*d)),h=Math.max(1,Math.round(r.height*d));
      if(w===this.canvas.width&&h===this.canvas.height)return;
      const k=this.canvas.width?w/this.canvas.width:1;
      this.canvas.width=w;this.canvas.height=h;this.panX*=k;this.panY*=k;this.draw();
    }
    reset(){this.zoom=1;this.panX=this.panY=0;this.draw()}
    zoomBy(factor,x=this.canvas.width/2,y=this.canvas.height/2){
      const next=Math.max(.5,Math.min(60,this.zoom*factor)),k=next/this.zoom,cx=this.canvas.width/2,cy=this.canvas.height/2;
      this.panX=x-cx-(x-cx-this.panX)*k;this.panY=y-cy-(y-cy-this.panY)*k;this.zoom=next;this.draw();
    }
    select(id){this.selected=id;this.draw();this.onSelect(this.data?.systems?.[id]||null)}
    focus(id){
      const s=this.data?.systems?.[id];if(!s)return;
      this.zoom=Math.max(this.zoom,5);const [x,y]=this.xy(s);
      this.panX+=this.canvas.width/2-x;this.panY+=this.canvas.height/2-y;this.select(id);
    }
    listen(){
      const c=this.canvas,at=e=>{const r=c.getBoundingClientRect();return [(e.clientX-r.left)*this.dpr,(e.clientY-r.top)*this.dpr]};
      c.addEventListener('wheel',e=>{e.preventDefault();this.zoomBy(Math.exp(-e.deltaY*.0015),...at(e))},{passive:false});
      c.addEventListener('pointerdown',e=>{c.setPointerCapture(e.pointerId);if(!this.pointers.size)this.moved=0;this.pointers.set(e.pointerId,at(e))});
      c.addEventListener('pointermove',e=>{
        const old=this.pointers.get(e.pointerId);if(!old)return;
        const now=at(e);this.pointers.set(e.pointerId,now);
        this.moved+=Math.hypot(now[0]-old[0],now[1]-old[1]);
        if(this.pointers.size===1){this.panX+=now[0]-old[0];this.panY+=now[1]-old[1];this.draw()}
        else if(this.pointers.size===2){
          const other=[...this.pointers].find(p=>p[0]!==e.pointerId)[1];
          const was=Math.hypot(old[0]-other[0],old[1]-other[1]),is=Math.hypot(now[0]-other[0],now[1]-other[1]);
          if(was>3)this.zoomBy(is/was,(now[0]+other[0])/2,(now[1]+other[1])/2);
        }
      });
      const up=e=>{
        if(!this.pointers.delete(e.pointerId)||e.type!=='pointerup'||this.moved>6*this.dpr||!this.data?.systems?.length)return;
        const [x,y]=at(e);let best=-1,dist=18*this.dpr;
        this.data.systems.forEach((s,i)=>{if(s.merged)return;const [sx,sy]=this.xy(s),d=Math.hypot(sx-x,sy-y);if(d<dist){dist=d;best=i}});
        this.select(best);
      };
      c.addEventListener('pointerup',up);c.addEventListener('pointercancel',up);
      c.addEventListener('keydown',e=>{
        const step=60*this.dpr,k=e.key;
        if(k==='+'||k==='=')this.zoomBy(1.4);else if(k==='-')this.zoomBy(1/1.4);else if(k==='0')this.reset();
        else if(k==='ArrowLeft')this.panX+=step;else if(k==='ArrowRight')this.panX-=step;
        else if(k==='ArrowUp')this.panY+=step;else if(k==='ArrowDown')this.panY-=step;else return;
        e.preventDefault();this.draw();
      });
    }
    // ---- territories: each world pushes its owner's influence outward; borders fall where two peoples' pushes balance
    buildRegions(){
      const d=this.data,owners=new Map(),homes=new Map();
      const valid=(d.systems||[]).filter(s=>!s.merged);
      for(const s of valid)if(s.territory?.length){
        const t=s.territory[0]; // a shared system counts for the first, as in the game: equal pushes have no border
        const k=t.color+'\0'+t.name;
        if(!owners.has(k))owners.set(k,{color:t.color,name:t.name,intel:t.intel||'live',surveyedDay:t.surveyedDay,at:[]});
        owners.get(k).at.push([s.x,s.y,t.reach||11]);
        if(t.home||!homes.has(k))homes.set(k,{x:s.x,y:s.y,name:t.name,color:t.color,outdated:t.intel==='outdated',surveyedDay:t.surveyedDay});
      }
      const deadStars=valid.filter(s=>s.hazard===2);
      const key=JSON.stringify([...owners])+'|'+deadStars.map(s=>s.id).join(',')+'|'+(d.territoryExtent||0);
      if(key===this.regionKey)return;this.regionKey=key;
      const scale=d.scale||1,unit=6.5*scale,T=13*scale,M=GRID+1;
      let ext=d.territoryExtent||0;
      if(!ext){
        let mx=1000*scale;
        for(const s of valid)mx=Math.max(mx,Math.abs(s.x),Math.abs(s.y));
        ext=mx*1.08;
      }
      const x0=-ext,y0=-ext,cell=2*ext/GRID;
      const smin=(a,b,k)=>(a<-1e8||b<-1e8)?Math.min(a,b):(a+b-Math.hypot(a-b,k))/2;
      // galaxyMask: shapes territory to the star-cluster outline and cuts magnetar dead zones
      const R=Math.max(50*scale,1.5*(d.territoryLaneLength||this.usual||60));
      const mask=new Float32Array(M*M).fill(-1e9),tmp=new Float32Array(M*M);
      for(const s of valid){
        const gx0=Math.max(0,Math.floor((s.x-R-x0)/cell)),gx1=Math.min(GRID,Math.ceil((s.x+R-x0)/cell));
        const gy0=Math.max(0,Math.floor((s.y-R-y0)/cell)),gy1=Math.min(GRID,Math.ceil((s.y+R-y0)/cell));
        for(let gy=gy0;gy<=gy1;gy++){
          const py=y0+gy*cell;
          for(let gx=gx0;gx<=gx1;gx++){
            const px=x0+gx*cell,v=R-Math.hypot(px-s.x,py-s.y),idx=gy*M+gx;
            if(v>mask[idx])mask[idx]=v;
          }
        }
      }
      for(let pass=0;pass<4;pass++){
        for(let gy=0;gy<M;gy++)for(let gx=0;gx<M;gx++){
          let sum=0,cnt=0;
          for(let dy=-2;dy<=2;dy++){
            const y=gy+dy;if(y<0||y>=M)continue;
            for(let dx=-2;dx<=2;dx++){
              const x=gx+dx;if(x<0||x>=M)continue;
              sum+=Math.max(-R,mask[y*M+x]);cnt++;
            }
          }
          tmp[gy*M+gx]=sum/cnt;
        }
        mask.set(tmp);
      }
      this.deadPath=null;
      if(deadStars.length){
        const F=d.deadZone||45*scale,kb=14*scale,rr=F+90*scale,hs=new Float32Array(M*M);
        for(const s of deadStars){
          const gx0=Math.max(0,Math.floor((s.x-rr-x0)/cell)),gx1=Math.min(GRID,Math.ceil((s.x+rr-x0)/cell));
          const gy0=Math.max(0,Math.floor((s.y-rr-y0)/cell)),gy1=Math.min(GRID,Math.ceil((s.y+rr-y0)/cell));
          for(let gy=gy0;gy<=gy1;gy++){
            const py=y0+gy*cell;
            for(let gx=gx0;gx<=gx1;gx++){
              const px=x0+gx*cell,q=Math.hypot(px-s.x,py-s.y);
              hs[gy*M+gx]+=Math.exp(-(q-F-2*scale)/kb);
            }
          }
        }
        const deadField=new Float32Array(M*M).fill(-1e9);
        for(let i=0;i<M*M;i++)if(hs[i]>1e-6){
          const dv=-kb*Math.log(hs[i]);
          mask[i]=smin(mask[i],dv,18*scale);
          deadField[i]=-dv;
        }
        this.deadPath=contour(deadField,M,x0,y0,cell,0);
      }
      const list=[...owners.values()];
      for(const o of list){
        const f=o.f=new Float32Array(M*M);
        for(const [px,py,reach] of o.at){
          const r=reach*unit,rr=r+3*T;
          const gx1=Math.min(GRID,Math.ceil((px+rr-x0)/cell)),gy1=Math.min(GRID,Math.ceil((py+rr-y0)/cell));
          for(let gy=Math.max(0,Math.floor((py-rr-y0)/cell));gy<=gy1;gy++)for(let gx=Math.max(0,Math.floor((px-rr-x0)/cell));gx<=gx1;gx++){
            const q=Math.hypot(x0+gx*cell-px,y0+gy*cell-py);if(q<=rr)f[gy*M+gx]+=Math.exp((r-q)/T);
          }
        }
        for(let i=0;i<f.length;i++)f[i]=f[i]>0?T*Math.log(f[i]):-1e9;
      }
      const kr=16*scale,minArea=6000*scale*scale;
      this.regions=list.map(o=>{
        const v=new Float32Array(M*M);
        for(let i=0;i<v.length;i++){
          let rival=-1e9;for(const p of list)if(p!==o&&p.f[i]>rival)rival=p.f[i];
          let val=smin(o.f[i],mask[i],kr);
          if(rival>-1e8)val=Math.min(val,(o.f[i]-rival)/2);
          v[i]=val;
        }
        return {color:o.color,intel:o.intel,path:contour(v,M,x0,y0,cell,minArea)};
      });
      this.homes=[...homes.values()];
    }
    // ---- drawing
    draw(){if(this.queued)return;this.queued=true;requestAnimationFrame(()=>{this.queued=false;this.paint()})}
    paint(){
      const {canvas,g}=this,w=canvas.width,h=canvas.height,d=this.dpr,data=this.data;
      g.setTransform(1,0,0,1,0,0);g.clearRect(0,0,w,h);
      if(!data?.systems?.length||!this.box)return;
      const z=this.scale,[cx,cy]=this.xy(this.box),R=Math.max(this.box.w,this.box.h)*.58*z;
      const glow=g.createRadialGradient(cx,cy,0,cx,cy,R);
      glow.addColorStop(0,'rgba(255,214,150,.22)');glow.addColorStop(.3,'rgba(120,120,220,.12)');glow.addColorStop(1,'rgba(60,70,160,0)');
      g.fillStyle=glow;g.fillRect(0,0,w,h);
      const stars=data.systems,pos=stars.map(s=>this.xy(s)),seen=(i,m)=>pos[i][0]>-m&&pos[i][1]>-m&&pos[i][0]<w+m&&pos[i][1]<h+m;
      if(this.territory&&this.regions.length){
        g.save();g.setTransform(z,0,0,z,w/2+this.panX-this.box.x*z,h/2+this.panY-this.box.y*z);g.lineJoin='round';
        for(const r of this.regions){
          const out=r.intel==='outdated';
          g.fillStyle=rgba(r.color,out?.08:.13);g.fill(r.path,'evenodd');
          g.save();g.clip(r.path,'evenodd');
          if(!out){g.strokeStyle=rgba(r.color,.14);g.lineWidth=14*d/z;g.stroke(r.path);}
          g.setLineDash(out?[10*d/z,7*d/z]:[]);
          g.strokeStyle=rgba(r.color,out?.55:.75);g.lineWidth=(out?2.1:2.8)*d/z;g.stroke(r.path);g.restore();
        }
        g.restore();
      }
      if(this.deadPath){ // smooth-unioned magnetar dead zones
        g.save();g.setTransform(z,0,0,z,w/2+this.panX-this.box.x*z,h/2+this.panY-this.box.y*z);g.lineJoin='round';
        g.fillStyle='rgba(150,100,255,.10)';g.fill(this.deadPath,'evenodd');
        g.strokeStyle='rgba(180,140,255,.35)';g.lineWidth=d/z;g.stroke(this.deadPath);
        g.restore();
      }else if(data.deadZone){
        g.fillStyle='rgba(150,100,255,.10)';g.strokeStyle='rgba(180,140,255,.35)';g.lineWidth=d;
        stars.forEach((s,i)=>{if(s.merged||s.hazard!==2||!seen(i,data.deadZone*z))return;g.beginPath();g.arc(...pos[i],data.deadZone*z,0,7);g.fill();g.stroke()});
      }
      if(this.lanes){
        const lw=Math.max(.9*d,Math.min(2*d,z*1.1));
        for(let pass=0;pass<3;pass++){
          g.beginPath();
          (data.lanes||[]).forEach(([a,b],i)=>{
            if(!pos[a]||!pos[b]||(pass===1&&this.bridge[i])||(pass===2&&!this.bridge[i]))return;
            g.moveTo(...pos[a]);g.lineTo(...pos[b]);
          });
          g.lineWidth=pass===0?lw+2*d:pass===1?lw:lw*1.5;
          g.strokeStyle=pass===0?'rgba(2,4,8,.5)':pass===1?'rgba(143,184,255,.42)':'rgba(184,224,255,.68)';g.stroke();
        }
      }
      for(const [a,b] of data.wormholes||[]){
        if(!pos[a]||!pos[b])continue;
        const [ax,ay]=pos[a],[bx,by]=pos[b];
        g.beginPath();g.moveTo(ax,ay);g.quadraticCurveTo((ax+bx)/2-(by-ay)*.18,(ay+by)/2+(bx-ax)*.18,bx,by);
        g.strokeStyle='rgba(176,124,255,.6)';g.lineWidth=1.5*d;g.stroke();
        for(const p of [pos[a],pos[b]]){g.beginPath();g.arc(...p,8*d,0,7);g.stroke()}
      }
      const spacing=this.usual*z,size=Math.max(.6,Math.min(1.5,spacing/(16*d)));
      const names=spacing>62*d;
      g.textAlign='center';g.font=`${Math.round(11*d)}px system-ui,sans-serif`;
      stars.forEach((s,i)=>{
        if(s.merged||!seen(i,40*d))return;
        const [x,y]=pos[i],color=s.color||'#b9c8ea',hz=s.hazard>0,r=(s.hole===2?7:s.hole?3.4:hz?1.7:2.5)*d*size;
        if(s.hole){
          g.beginPath();g.arc(x,y,r,0,7);g.fillStyle='#000';g.fill();g.strokeStyle='rgba(255,196,120,.95)';g.lineWidth=1.4*d;g.stroke();
        }else{
          if(!hz){g.beginPath();g.arc(x,y,r*2.3,0,7);g.fillStyle=rgba(color,.2);g.fill()}
          g.beginPath();g.arc(x,y,r,0,7);g.fillStyle=rgba(color,hz?.6:1);g.fill();
        }
        if(hz&&spacing>14*d){
          const t=r+3.2*d;g.beginPath();g.moveTo(x,y-t);g.lineTo(x+t*.95,y+t*.6);g.lineTo(x-t*.95,y+t*.6);g.closePath();
          g.strokeStyle=s.hazard===2?'rgba(180,140,255,.7)':'rgba(255,130,90,.5)';g.lineWidth=.9*d;g.stroke();
        }
        if(s.habitable){g.beginPath();g.arc(x,y,r+3*d,0,7);g.strokeStyle='rgba(124,255,176,.6)';g.lineWidth=d;g.stroke()}
        if(s.owned){g.beginPath();g.arc(x,y,r+5*d,0,7);g.strokeStyle='rgba(123,224,168,.9)';g.lineWidth=1.4*d;g.stroke()}
        if(i===this.selected){g.beginPath();g.arc(x,y,r+8*d,0,7);g.strokeStyle='#ffd166';g.lineWidth=2*d;g.stroke()}
        if(i===this.selected||(names&&!hz)||(s.hole===2&&spacing>14*d)||(hz&&spacing>110*d)){
          const ly=y+r+(i===this.selected?22:15)*d;
          g.lineWidth=3*d;g.strokeStyle='rgba(4,6,18,.85)';g.strokeText(s.name,x,ly);
          g.fillStyle=hz?'rgba(255,170,140,.85)':s.territory?.length?'#fff':'rgba(220,228,250,.8)';g.fillText(s.name,x,ly);
        }
      });
      if(this.territory&&this.homes?.length){
        g.textAlign='center';g.font=`600 ${Math.round(12*d)}px system-ui,sans-serif`;
        for(const hm of this.homes){
          const sx=w/2+this.panX+(hm.x-this.box.x)*z,sy=h/2+this.panY+(hm.y-this.box.y)*z-15*d;
          if(sx<-120||sx>w+120||sy<-60||sy>h+60)continue;
          const label=hm.outdated&&hm.surveyedDay!=null?`${hm.name} (Day ${Math.floor(hm.surveyedDay)})`:hm.name;
          g.lineWidth=3.5*d;g.strokeStyle='rgba(4,6,18,.9)';g.strokeText(label,sx,sy);
          g.fillStyle=rgba(hm.color,hm.outdated?.72:.95);g.fillText(label,sx,sy);
        }
      }
    }
  }
  /** Closed outlines where the field crosses zero, filtered and Chaikin+Bezier smoothed like CivView. */
  function contour(v,M,x0,y0,cell,minArea=0){
    const link=new Map(),pt=new Map();
    const cross=(a,b)=>{ // a point on the grid edge between neighbouring nodes a < b
      const k=a*2+(b-a===1?0:1);
      if(!pt.has(k)){const t=v[a]/(v[a]-v[b]),ax=a%M,ay=(a/M)|0;pt.set(k,b-a===1?[x0+(ax+t)*cell,y0+ay*cell]:[x0+ax*cell,y0+(ay+t)*cell])}
      return k;
    };
    const join=(a,b)=>{(link.get(a)||link.set(a,[]).get(a)).push(b);(link.get(b)||link.set(b,[]).get(b)).push(a)};
    for(let y=0;y<M-1;y++)for(let x=0;x<M-1;x++){
      const a=y*M+x,b=a+1,c=a+M,d=c+1,m=(v[a]>0)|(v[b]>0)<<1|(v[d]>0)<<2|(v[c]>0)<<3;
      if(m===0||m===15)continue;
      const T=()=>cross(a,b),R=()=>cross(b,d),B=()=>cross(c,d),L=()=>cross(a,c);
      if(m===1||m===14)join(L(),T());else if(m===2||m===13)join(T(),R());else if(m===4||m===11)join(R(),B());else if(m===8||m===7)join(B(),L());
      else if(m===3||m===12)join(L(),R());else if(m===6||m===9)join(T(),B());
      else if(m===5){join(L(),T());join(R(),B())}else{join(T(),R());join(B(),L())}
    }
    const path=new Path2D(),done=new Set();
    for(const start of link.keys()){
      if(done.has(start))continue;
      const pts=[];let at=start;
      while(at!==undefined&&!done.has(at)){
        done.add(at);pts.push(pt.get(at));
        at=link.get(at).find(n=>!done.has(n));
      }
      if(pts.length<3)continue;
      let area=0;
      for(let i=0;i<pts.length;i++){const a=pts[i],b=pts[(i+1)%pts.length];area+=a[0]*b[1]-b[0]*a[1]}
      if(minArea>0&&Math.abs(area)*.5<minArea)continue;
      let cur=pts;
      for(let pass=0;pass<3;pass++){
        const next=[];
        for(let i=0;i<cur.length;i++){
          const a=cur[i],b=cur[(i+1)%cur.length];
          next.push([a[0]*.75+b[0]*.25,a[1]*.75+b[1]*.25]);
          next.push([a[0]*.25+b[0]*.75,a[1]*.25+b[1]*.75]);
        }
        cur=next;
      }
      const n=cur.length;
      path.moveTo((cur[n-1][0]+cur[0][0])*.5,(cur[n-1][1]+cur[0][1])*.5);
      for(let i=0;i<n;i++){const a=cur[i],b=cur[(i+1)%n];path.quadraticCurveTo(a[0],a[1],(a[0]+b[0])*.5,(a[1]+b[1])*.5)}
      path.closePath();
    }
    return path;
  }
  window.GalaxyView=GalaxyView;
})();
