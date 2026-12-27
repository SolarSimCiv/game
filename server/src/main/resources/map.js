'use strict';
let lastIdentity=null;
let snapshot=null,selected=-1;
const el=id=>document.getElementById(id);
const text=(id,value)=>{el(id).textContent=String(value)};
const make=(tag,value,cls)=>{const n=document.createElement(tag);n.textContent=value;if(cls)n.className=cls;return n};
function rows(node,items,formatter){
 node.replaceChildren();
 if(!items.length){node.append(make('p','Nothing to display','muted'));return}
 for(const item of items)node.append(formatter(item));
}
function row(name,value){const n=make('div','','rowline');n.append(make('span',name),make('span',value,'sub'));return n}
function detail(){
 const item=snapshot?.systems?.find(s=>s.id===selected),panel=el('detail');
 panel.replaceChildren();
 if(!item){panel.append(make('p','Select a star to inspect what your civilization has discovered.','muted'));return}
 panel.append(make('h3',item.name));
 panel.append(row('System',String(item.id)));
 const terrLabel=item.territory?.length?item.territory.map(x=>{
  if(x.intel==='outdated'&&x.surveyedDay!=null)return `${x.name} (Outdated · Day ${Math.floor(x.surveyedDay)})`;
  if(x.intel==='fresh'&&x.surveyedDay!=null)return `${x.name} (Mapped · Day ${Math.floor(x.surveyedDay)})`;
  return x.name;
 }).join(' · '):'Unclaimed';
 panel.append(row('Territory',terrLabel));
 panel.append(row('Interior access',item.known?
   ({owner:'Own civilization',allied:'Alliance',visited:'Previously explored',operator:'Operator'}[item.visibility]||'Known'):'Restricted'));
 const marvel=item.hazardName||(item.hazard===2?'Magnetar':item.hazard?'Hazardous star':item.hole===2?'Supermassive black hole':item.hole?'Black hole':'');
 if(marvel)panel.append(row('Notable',marvel));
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
 if(item.natives?.length){
  panel.append(make('h3','Native peoples'));
  for(const n of item.natives){
   panel.append(row(n.name,n.world+' · '+n.species));
   panel.append(row(n.age,Number(n.population).toFixed(1)+' million'+(n.standing?' · '+n.standing:'')));
  }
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
 text('online',(snapshot.playersOnline||0)+' players online'+(snapshot.operator?' · Operator':snapshot.fogOfWar?' · Fog of War':''));
 text('date',snapshot.day!=null?'Day '+Math.floor(snapshot.day)+(snapshot.paused?' · Paused':''):'');
 const civs=snapshot.civilizations||[];
 rows(el('civs'),civs,p=>{
  const label=p.name+(p.mine?' · You':'')+(p.bot?' · Bot':'');
  const state=p.intel==='outdated'&&p.surveyedDay!=null?`Outdated Day ${Math.floor(p.surveyedDay)}`:p.intel==='fresh'&&p.surveyedDay!=null?`Mapped Day ${Math.floor(p.surveyedDay)}`:p.bot?'Computer':p.online?'Online':'Offline';
  const n=row(label,state);
  if(p.color)n.style.borderLeft='3px solid '+p.color;
  if(p.mine)n.style.color='#69e9b5';
  return n;
 });
 const diplomacy=[
  ...(snapshot.alliances||[]).map(pair=>['Alliance',pair.join(' + ')]),
  ...(snapshot.wars||[]).map(pair=>['War',pair.join(' vs ')])
 ];
 rows(el('diplomacy'),diplomacy,item=>row(item[0],item[1]));
 const bulletins=[...(snapshot.publicNews||[]).map(message=>'Galaxy · '+message),
   ...(snapshot.news||[]).map(message=>'My civilization · '+message)];
 rows(el('news'),bulletins,item=>make('p',item));
 detail();
}
async function update(){
 try{
  const r=await fetch('api/galaxy',{cache:'no-store'});
  if(!r.ok)throw Error('Galaxy API '+r.status);
  const latest=await r.json();
  snapshot=latest;view.set(latest);render();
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
const view=new GalaxyView(el('galaxy'),star=>{selected=star?star.id:-1;detail()});
el('reset').addEventListener('click',()=>view.reset());
el('zoomIn').addEventListener('click',()=>view.zoomBy(1.5));
el('zoomOut').addEventListener('click',()=>view.zoomBy(1/1.5));
el('lanes').addEventListener('change',e=>{view.lanes=e.target.checked;view.draw()});
el('territory').addEventListener('change',e=>{view.territory=e.target.checked;view.draw()});
el('search').addEventListener('input',e=>{
 const q=e.target.value.trim().toLowerCase();
 if(q.length<2)return;
 const named=(snapshot?.systems||[]).filter(s=>!s.merged);
 const s=named.find(s=>s.name.toLowerCase().startsWith(q))||named.find(s=>s.name.toLowerCase().includes(q));
 if(s){view.focus(s.id);return}
 const civ=(snapshot?.civilizations||[]).find(c=>(c.name||'').toLowerCase().startsWith(q))
   ||(snapshot?.civilizations||[]).find(c=>(c.name||'').toLowerCase().includes(q));
 if(civ){
  const target=named.find(st=>st.territory?.some(t=>t.name===civ.name&&t.home))
    ||named.find(st=>st.territory?.some(t=>t.name===civ.name));
  if(target)view.focus(target.id);
 }
});
el('logout').addEventListener('click',async()=>{
 await fetch('auth/logout',{method:'POST'});location.href='./';
});
identity();update();setInterval(update,5000);setInterval(identity,2500);
