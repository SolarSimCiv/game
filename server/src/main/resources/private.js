'use strict';
(() => {
  const $ = id => document.getElementById(id);
  const state = {logged:false,user:null,selected:null,conversations:[],players:[],busy:false};
  const say = message => { $('status').textContent=message; };
  const unpack = async response => {
    const body=await response.json();
    if (!response.ok) throw new Error(body.error || 'Request failed');
    return body;
  };
  const element = (tag, css, text) => {
    const item=document.createElement(tag);
    if (css) item.className=css;
    if (text!==undefined) item.textContent=String(text);
    return item;
  };
  async function post(data) {
    return unpack(await fetch('/api/messages',{method:'POST',credentials:'same-origin',cache:'no-store',
      headers:{'Content-Type':'application/json','X-SolarSim-Chat':'1'},body:JSON.stringify(data)}));
  }
  async function login() {
    const result=await unpack(await fetch('/api/me',{credentials:'same-origin',cache:'no-store'}));
    state.logged=Boolean(result.user?.id);state.user=result.user;
    $('signin').hidden=state.logged;$('identity').hidden=!state.logged;
    $('identity').textContent=state.logged?'Signed in: '+(result.user.username||'NAG account'):'';
    $('allow-requests').disabled=!state.logged;
    if (!state.logged) say(result.loginAvailable?'Sign in with Not a Glitch to continue.':'NAG login unavailable for this server.');
    return state.logged;
  }
  async function refreshInbox() {
    if (!state.logged) return;
    const data=await unpack(await fetch('/api/messages',{credentials:'same-origin',cache:'no-store'}));
    state.userToken=data.self || null;
    state.conversations=Array.isArray(data.conversations)?data.conversations:[];
    state.players=Array.isArray(data.players)?data.players:[];
    $('allow-requests').checked=data.allowRequests!==false;
    $('privacy-state').textContent='Only approved members can read a private conversation.';
    $('create').disabled=!state.players.length;
    const selectedPlayers=new Set([...$('player-select').querySelectorAll('input:checked')].map(e=>e.value));
    const selectable=document.createDocumentFragment();
    for(const player of state.players) {
      const wrapper=element('label','participant');
      const checkbox=element('input');checkbox.type='checkbox';checkbox.value=player.id;
      checkbox.checked=selectedPlayers.has(player.id);
      wrapper.append(checkbox,element('span','',player.name||'Player'));selectable.append(wrapper);
    }
    $('player-select').replaceChildren(selectable);
    const items=document.createDocumentFragment();
    for(const c of state.conversations) {
      const wrap=element('div','conversation-row'+(state.selected===c.id?' selected':''));
      const choose=element('button','conversation-link',(c.type==='group'?c.title:
        c.members.filter(m=>m.id!==state.userToken).map(m=>m.name).join(', ')||'Direct messages')+
        (c.pending?' · Invitation':''));
      choose.type='button';choose.addEventListener('click',()=>openConversation(c.id));
      wrap.append(choose);items.append(wrap);
    }
    if(!state.conversations.length) items.append(element('p','empty','No conversations yet.'));
    $('conversations').replaceChildren(items);
    if(state.selected && !state.conversations.some(c=>c.id===state.selected)) resetConversation();
  }
  function resetConversation() {
    state.selected=null;
    $('conversation-title').textContent='Choose a conversation';
    $('messages').replaceChildren();$('members').replaceChildren();
    $('message').disabled=true;$('send').disabled=true;
    for(const id of ['accept','decline','leave']) $(id).hidden=true;
  }
  function paint(items) {
    const area=$('messages');const bottom=area.scrollTop+area.clientHeight>=area.scrollHeight-80;
    const fragment=document.createDocumentFragment();
    for(const message of items) {
      const card=element('article','item');
      const meta=element('div','meta');
      const time=element('time','time');
      if(Number.isFinite(message.time)){time.dateTime=new Date(message.time).toISOString();time.textContent=new Date(message.time).toLocaleString();}
      meta.append(element('span','author',message.name||'Player'),time);
      card.append(meta,element('div','body',message.text||''));fragment.append(card);
    }
    if(!items.length) fragment.append(element('p','empty','No messages visible to your account.'));
    area.replaceChildren(fragment);if(bottom) area.scrollTop=area.scrollHeight;
  }
  async function openConversation(id) {
    if(!state.logged) return;
    state.selected=id;
    try {
      const c=await unpack(await fetch('/api/messages?id='+encodeURIComponent(id),
        {credentials:'same-origin',cache:'no-store'}));
      if(state.selected!==id) return;
      $('conversation-title').textContent=c.title||'Private conversation';
      $('accept').hidden=!c.pending;$('decline').hidden=!c.pending;
      $('leave').hidden=Boolean(c.pending);
      $('message').disabled=Boolean(c.pending);
      $('send').disabled=Boolean(c.pending)||state.busy;
      const members=document.createDocumentFragment();
      for(const member of c.members||[]) {
        const badge=element('span','member',member.name+(member.accepted?'':' · pending'));
        if(c.canManage && c.type==='group' && member.id!==state.userToken) {
          const kick=element('button','member-remove','Remove');kick.type='button';
          kick.addEventListener('click',()=>act('kick',{id,member:member.id}));
          badge.append(kick);
        }
        members.append(badge);
      }
      if(c.canManage && c.type==='group') {
        const select=element('select','member-invite');
        const existing=new Set((c.members||[]).map(m=>m.id));
        const placeholder=element('option','','Invite player…');placeholder.value='';select.append(placeholder);
        for(const player of state.players) if(!existing.has(player.id)){
          const option=element('option','',player.name);option.value=player.id;select.append(option);
        }
        const button=element('button','','Invite');button.type='button';
        button.addEventListener('click',()=>{if(select.value) act('invite',{id,member:select.value});});
        members.append(select,button);
      }
      $('members').replaceChildren(members);paint(Array.isArray(c.messages)?c.messages:[]);
      say(c.pending?'Accept this invitation before viewing or sending messages.':
        'Private conversation · stored on this dedicated server');
    } catch(error) { say(error.message); }
  }
  async function act(action, other={}) {
    if(state.busy || !state.logged) return;
    state.busy=true;
    try{
      const result=await post({action,...other});
      await refreshInbox();
      if(state.selected && !['decline','leave'].includes(action)) await openConversation(state.selected);
      if(['decline','leave'].includes(action)) resetConversation();
      return result;
    }catch(error){say(error.message);}finally{state.busy=false;}
  }
  $('allow-requests').addEventListener('change',()=>act('prefs',{allowRequests:$('allow-requests').checked}));
  $('create').addEventListener('click',async()=>{
    const members=[...$('player-select').querySelectorAll('input:checked')].map(x=>x.value);
    if(!members.length || members.length>7){say('Choose 1–7 distinct players.');return;}
    const result=await act('create',{members,title:$('group-title').value});
    if(result?.id) await openConversation(result.id);
  });
  $('accept').addEventListener('click',()=>act('accept',{id:state.selected}));
  $('decline').addEventListener('click',()=>act('decline',{id:state.selected}));
  $('leave').addEventListener('click',()=>act('leave',{id:state.selected}));
  $('composer').addEventListener('submit',async event=>{
    event.preventDefault();const text=$('message').value.trim();
    if(!state.selected || !text || state.busy || $('message').disabled) return;
    const success=await act('send',{id:state.selected,text});
    if(success?.ok) $('message').value='';
  });
  async function poll() {
    if(document.hidden || state.busy) return;
    try {if(await login()){await refreshInbox();if(state.selected) await openConversation(state.selected);}}
    catch(error){state.logged=false;resetConversation();say(error.message);}
  }
  (async()=>{await poll();})();
  setInterval(poll,6000);
})();