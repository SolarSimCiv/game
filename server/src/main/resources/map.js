'use strict';
const canvas=document.getElementById('galaxy'),g=canvas.getContext('2d');
let lastIdentity=null;
let snapshot=null,selected=-1,zoom=1,panX=0,panY=0,homeX=0,homeY=0,fit=1,dragged=false;
const pointers=new Map();
const el=id=>document.getElementById(id);
const text=(id,value)=>{el(id).textContent=String(value)};
const make=(tag,value,cls)=>{const n=document.createElement(tag);n.textContent=value;if(cls)n.className=cls;return n};
function rows(node,items,formatter){
 node.replaceChildren();
 if(!items.length){node.append(make('p','Nothing to display','muted'));return}
 for(const item of items)node.append(formatter(item));
}
function row(name,value){const n=make('div','','rowline');n.append(make('span',name),make('span',value,'sub'));return n}
function resize(){
 const r=canvas.getBoundingClientRect(),d=Math.min(2,devicePixelRatio||1);
 canvas.width=Math.max(1,Math.round(r.width*d));canvas.height=Math.max(1,Math.round(r.height*d));
 draw();
}
function calcFit(){
 if(!snapshot?.systems?.length)return;
 const xs=snapshot.systems.map(s=>s.x),ys=snapshot.systems.map(s=>s.y);
 const left=Math.min(...xs),right=Math.max(...xs),top=Math.min(...ys),bottom=Math.max(...ys);
 homeX=(left+right)/2;homeY=(top+bottom)/2;
 fit=Math.min((canvas.width*.86)/Math.max(1,right-left),(canvas.height*.86)/Math.max(1,bottom-top));
}
function xy(s){return [canvas.width/2+(s.x-homeX)*fit*zoom+panX,canvas.height/2+(s.y-homeY)*fit*zoom+panY]}
function draw(){
 if(!canvas.width||!canvas.height)return;
 const w=canvas.width,h=canvas.height;g.clearRect(0,0,w,h);
 if(!snapshot?.systems?.length)return;
 const stars=snapshot.systems;
 if(el('lanes').checked&&snapshot.lanes){
  g.lineWidth=Math.max(0.5,Math.min(1.4,canvas.width/1200));
  g.strokeStyle='rgba(102,139,203,.23)';
  g.beginPath();
  for(const [a,b] of snapshot.lanes){
   if(!stars[a]||!stars[b])continue;
   const x=xy(stars[a]),y=xy(stars[b]);g.moveTo(x[0],x[1]);g.lineTo(y[0],y[1]);
  }
  g.stroke();
 }
 const marked=el('owned').checked;
 for(const s of stars){
  const [x,y]=xy(s);if(x<-24||x>w+24||y<-24||y>h+24)continue;
  const mine=marked&&s.owned,active=s.id===selected;
  const r=mine?5.5:active?5:2.4;
  // Civilization territorial control is public even when the system interior is secret.
  // Each ruler gets a distinct coloured halo; shared systems show multiple arcs.
  if(s.territory?.length){
   const owners=s.territory;
   owners.forEach((owner,index)=>{
    g.beginPath();g.arc(x,y,r+7,index*Math.PI*2/owners.length,
      (index+1)*Math.PI*2/owners.length);
    g.strokeStyle=owner.color;g.lineWidth=Math.max(2.2,canvas.width/500);g.stroke();
   });
  }
  if(mine||active){
   g.beginPath();g.arc(x,y,r+12,0,Math.PI*2);
   g.strokeStyle=mine?'rgba(83,238,179,.72)':'#ffe49c';g.lineWidth=2;g.stroke();
  }
  g.beginPath();g.arc(x,y,r,0,Math.PI*2);
  g.fillStyle=mine?'#66efba':s.known?'#dbe8ff':'#59759e';g.fill();
  if(active||(mine&&zoom>1.1)||(s.known&&zoom>3.2)){
   g.fillStyle='#cddff8';g.font=Math.max(11,canvas.width/115)+'px system-ui';
   g.fillText(s.name,x+10,y-8);
  }
 }
}
function detail(){
 const item=snapshot?.systems?.find(s=>s.id===selected),panel=el('detail');
 panel.replaceChildren();
 if(!item){panel.append(make('p','Select a star to inspect what your civilization has discovered.','muted'));return}
 panel.append(make('h3',item.name));
 panel.append(row('System',String(item.id)));
 panel.append(row('Territory',item.territory?.map(x=>x.name).join(' · ')||'Unclaimed'));
 panel.append(row('Interior access',item.known?
   ({owner:'Own civilization',allied:'Alliance',visited:'Previously explored'}[item.visibility]||'Known'):'Restricted'));
 if(item.known){
  panel.append(row('Stellar type',item.kind||'Unknown'));
  panel.append(row('Habitable',item.habitable?'Yes':'No'));
  const worlds=item.planets||[];
  panel.append(make('h3','Orbital layout · '+worlds.length+' planets'));
  if(!worlds.length)panel.append(make('p','No planets recorded','muted'));
  worlds.forEach(p=>{
   panel.append(row(p.name,'Orbit '+Number(p.orbit).toFixed(1)));
   (p.moons||[]).forEach(m=>panel.append(row('  ↳ '+m.name,
     'Moon orbit '+Number(m.orbit).toFixed(1))));
  });
 }
 if(item.owned){
  panel.append(make('h3','My civilization'));
  for(const c of item.colonies||[]){
   panel.append(row(c.body,Math.round(c.population*100)/100+' population'));
   panel.append(row('Facilities',[
    c.mine?'Mines '+c.mine:'',c.farm?'Farms '+c.farm:'',c.spaceport?'Spaceport':''
   ].filter(Boolean).join(' · ')||'No facilities'));
  }
 }
 if(!item.known)panel.append(make('p','System interiors and orbital layouts are shown to the owner, its allies, or peaceful visitors with exploration records. Territorial control is public.','muted'));
}
function render(){
 if(!snapshot){return}
 text('server',snapshot.running?snapshot.name:'No galaxy running on this relay');
 text('online',(snapshot.playersOnline||0)+' players online');
 text('date',snapshot.day!=null?'Day '+Math.floor(snapshot.day)+(snapshot.paused?' · Paused':''):'');
 const civs=snapshot.civilizations||[];
 rows(el('civs'),civs,p=>{
  const n=row(p.name+(p.mine?' · You':''),p.online?'Online':'Offline');
  if(p.mine)n.style.color='#69e9b5';return n;
 });
 const diplomacy=[
  ...(snapshot.alliances||[]).map(pair=>['Alliance',pair.join(' + ')]),
  ...(snapshot.wars||[]).map(pair=>['War',pair.join(' vs ')])
 ];
 rows(el('diplomacy'),diplomacy,item=>row(item[0],item[1]));
 const bulletins=[...(snapshot.publicNews||[]).map(message=>'Galaxy · '+message),
   ...(snapshot.news||[]).map(message=>'My civilization · '+message)];
 rows(el('news'),bulletins,item=>make('p',item));
 detail();draw();
}
async function update(){
 try{
  const r=await fetch('api/galaxy',{cache:'no-store'});
  if(!r.ok)throw Error('Galaxy API '+r.status);
  const latest=await r.json();
  if(!snapshot?.systems?.length&&latest.systems?.length){snapshot=latest;calcFit();}
  else snapshot=latest;
  render();
 }catch(e){text('server',e.message)}
}
async function identity(){
 try{
  const r=await fetch('api/me',{cache:'no-store'}),info=await r.json();
  el('signin').hidden=!!info.user||!info.loginAvailable;
  el('logout').hidden=!info.user;
  text('account',info.user?'Signed in: '+info.user.username:info.loginAvailable?'Guest overview · Sign in to see your discoveries':'Guest overview · Link the dedicated server at solarsim.fun/server-panel');
  const userId=info.user?.id||null;
  if(lastIdentity!==userId){lastIdentity=userId;await update();}
 }catch(e){text('account','Account status unavailable')}
}
function moveTo(s){selected=s.id;const [x,y]=xy(s);panX+=canvas.width/2-x;panY+=canvas.height/2-y;detail();draw()}
canvas.addEventListener('wheel',e=>{
 e.preventDefault();const factor=Math.exp(-e.deltaY*.0015);
 const r=canvas.getBoundingClientRect(),d=canvas.width/Math.max(1,r.width);
 const x=(e.clientX-r.left)*d,y=(e.clientY-r.top)*d;
 const next=Math.max(.25,Math.min(120,zoom*factor)),scale=next/zoom;
 panX=x-canvas.width/2-(x-canvas.width/2-panX)*scale;
 panY=y-canvas.height/2-(y-canvas.height/2-panY)*scale;zoom=next;draw();
},{passive:false});
canvas.addEventListener('pointerdown',e=>{canvas.setPointerCapture(e.pointerId);pointers.set(e.pointerId,[e.clientX,e.clientY]);dragged=false});
canvas.addEventListener('pointermove',e=>{
 if(!pointers.has(e.pointerId))return;
 const old=pointers.get(e.pointerId),dx=e.clientX-old[0],dy=e.clientY-old[1];
 pointers.set(e.pointerId,[e.clientX,e.clientY]);
 if(Math.abs(dx)+Math.abs(dy)>0)dragged=true;
 const d=canvas.width/Math.max(1,canvas.getBoundingClientRect().width);
 if(pointers.size===1){panX+=dx*d;panY+=dy*d}
 else if(pointers.size===2){
  const other=[...pointers].find(x=>x[0]!==e.pointerId)?.[1];
  if(other){
   const oldDistance=Math.hypot(old[0]-other[0],old[1]-other[1]);
   const newDistance=Math.hypot(e.clientX-other[0],e.clientY-other[1]);
   if(oldDistance>3)zoom=Math.max(.25,Math.min(120,zoom*newDistance/oldDistance));
  }
 }
 draw();
});
canvas.addEventListener('pointerup',e=>{
 const rect=canvas.getBoundingClientRect(),d=canvas.width/Math.max(1,rect.width);
 const x=(e.clientX-rect.left)*d,y=(e.clientY-rect.top)*d;
 pointers.delete(e.pointerId);
 if(dragged||!snapshot?.systems)return;
 let found=null,dist=14;
 for(const s of snapshot.systems){
  const [sx,sy]=xy(s),v=Math.hypot(sx-x,sy-y);
  if(v<dist){dist=v;found=s}
 }
 if(found){selected=found.id;detail();draw()}
});
canvas.addEventListener('pointercancel',e=>pointers.delete(e.pointerId));
el('reset').addEventListener('click',()=>{zoom=1;panX=panY=0;calcFit();draw()});
el('zoomIn').addEventListener('click',()=>{zoom=Math.min(120,zoom*1.5);draw()});
el('zoomOut').addEventListener('click',()=>{zoom=Math.max(.25,zoom/1.5);draw()});
el('lanes').addEventListener('change',draw);el('owned').addEventListener('change',draw);
el('search').addEventListener('input',e=>{
 const q=e.target.value.trim().toLowerCase();
 if(q.length<2)return;
 const s=snapshot?.systems?.find(s=>s.known&&s.name.toLowerCase().includes(q));
 if(s)moveTo(s);
});
el('logout').addEventListener('click',async()=>{
 await fetch('auth/logout',{method:'POST'});location.href='./';
});
new ResizeObserver(()=>{resize();if(snapshot&&!fit)calcFit()}).observe(canvas);
resize();identity();update();setInterval(update,5000);setInterval(identity,2500);