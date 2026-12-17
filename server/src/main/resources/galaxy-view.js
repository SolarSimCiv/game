'use strict';
/**
 * Draws a SolarSim galaxy the way the game's own map does (SimView.drawGalaxy, CivView.buildTerritories, Hazard.drawMap).
 * The dedicated server's map page and solarsim.fun use this same file: change server/src/main/resources/galaxy-view.js in
 * the game repository and copy it to js/galaxy-view.js on the website.
 */
(function(){
  const GRID=200;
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
      const d=this.data,owners=new Map();
      for(const s of d.systems)if(!s.merged&&s.territory?.length){
        const t=s.territory[0]; // a shared system counts for the first, as in the game: equal pushes have no border
        const k=t.color+t.name;if(!owners.has(k))owners.set(k,{color:t.color,name:t.name,at:[]});
        owners.get(k).at.push([s.x,s.y,t.reach||11]);
      }
      const key=JSON.stringify([...owners]);if(key===this.regionKey)return;this.regionKey=key;
      const unit=6.5*(d.scale||1),T=13*(d.scale||1),pad=15*unit+3*T,M=GRID+1;
      const size=Math.max(this.box.w,this.box.h)+2*pad,x0=this.box.x-size/2,y0=this.box.y-size/2,cell=size/GRID;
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
        for(let i=0;i<f.length;i++)f[i]=f[i]>0?T*Math.log(f[i]):-1e6;
      }
      this.regions=list.map(o=>{
        const v=new Float32Array(M*M);
        for(let i=0;i<v.length;i++){
          let rival=-1e6;for(const p of list)if(p!==o&&p.f[i]>rival)rival=p.f[i];
          v[i]=rival>-1e5?Math.min(o.f[i],(o.f[i]-rival)/2):o.f[i];
        }
        return {color:o.color,path:contour(v,M,x0,y0,cell)};
      });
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
          g.fillStyle=rgba(r.color,.13);g.fill(r.path,'evenodd');
          g.save();g.clip(r.path,'evenodd');
          g.strokeStyle=rgba(r.color,.14);g.lineWidth=14*d/z;g.stroke(r.path);
          g.strokeStyle=rgba(r.color,.75);g.lineWidth=2.8*d/z;g.stroke(r.path);g.restore();
        }
        g.restore();
      }
      if(data.deadZone){ // magnetar dead zones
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
    }
  }
  /** Closed outlines where the field crosses zero (marching squares; the field is negative all round the edge). */
  function contour(v,M,x0,y0,cell){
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
      let at=start,first=true;
      while(at!==undefined&&!done.has(at)){
        done.add(at);const p=pt.get(at);first?path.moveTo(...p):path.lineTo(...p);first=false;
        at=link.get(at).find(n=>!done.has(n));
      }
      path.closePath();
    }
    return path;
  }
  window.GalaxyView=GalaxyView;
})();
