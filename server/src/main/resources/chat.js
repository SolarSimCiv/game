'use strict';
(() => {
  const $ = id => document.getElementById(id);
  const keys = ['global','trading','alliance'];
  let current = 'global', logged = false, reading = false, sending = false;
  const say = message => { $('status').textContent = message; };
  async function unpack(response) {
    const body = await response.json();
    if (!response.ok) throw Error(body.error || 'Server request failed');
    return body;
  }
  async function checkLogin() {
    try {
      const data = await unpack(await fetch('api/me',{credentials:'same-origin',cache:'no-store'}));
      logged = Boolean(data.user?.id);
      $('signin').hidden = logged;
      $('identity').hidden = !logged;
      $('identity').textContent = logged ? 'Signed in: '+(data.user.username || 'NAG account') : '';
      $('message').disabled = !logged;
      $('send').disabled = !logged || sending;
      $('message').placeholder = logged ? 'Message '+current : 'Sign in to post';
      if (!logged) say(data.loginAvailable ? 'Sign in with Not a Glitch and return to this page.' : 'NAG login is not configured for this server.');
      return logged;
    } catch(error) {
      logged = false;
      $('send').disabled = true;
      $('message').disabled = true;
      say(error.message);
      return false;
    }
  }
  function paint(items) {
    const target = $('messages');
    const atBottom = target.scrollTop+target.clientHeight >= target.scrollHeight-85;
    const fragment = document.createDocumentFragment();
    if (!items.length) {
      const empty=document.createElement('p');
      empty.className='empty';
      empty.textContent=current==='alliance'?'No alliance messages are visible to your account.':'No messages in this channel yet.';
      fragment.append(empty);
    }
    for (const item of items) {
      const article=document.createElement('article');article.className='item';
      const metadata=document.createElement('div');metadata.className='meta';
      const author=document.createElement('span');author.className='author';
      author.textContent=item.name || 'Player';
      const time=document.createElement('time');time.className='time';
      if (Number.isFinite(item.time)) {
        time.dateTime=new Date(item.time).toISOString();
        time.textContent=new Date(item.time).toLocaleString();
      }
      const content=document.createElement('div');content.className='body';content.textContent=item.text || '';
      metadata.append(author,time);article.append(metadata,content);fragment.append(article);
    }
    target.replaceChildren(fragment);
    if (atBottom) target.scrollTop=target.scrollHeight;
  }
  async function refresh() {
    if (!logged || reading || document.hidden) return;
    reading=true;
    try {
      const selected=current;
      const data=await unpack(await fetch('api/chat?channel='+selected,{credentials:'same-origin',cache:'no-store'}));
      if (selected===current) {
        paint(Array.isArray(data.messages)?data.messages:[]);
        say('Connected · '+selected+' channel · stored on this server');
      }
    } catch(error) {say(error.message);} finally {reading=false;}
  }
  for (const tab of document.querySelectorAll('[data-channel]')) tab.addEventListener('click',() => {
    if (!keys.includes(tab.dataset.channel)) return;
    current=tab.dataset.channel;
    for (const other of document.querySelectorAll('[data-channel]')) {
      const active=other.dataset.channel===current;
      other.classList.toggle('selected',active);
      other.setAttribute('aria-selected',String(active));
    }
    $('messages').replaceChildren();
    refresh();
  });
  $('composer').addEventListener('submit',async event=>{
    event.preventDefault();
    const text=$('message').value.trim();
    if (!logged || sending || !text) return;
    sending=true;$('send').disabled=true;
    try {
      await unpack(await fetch('api/chat',{method:'POST',credentials:'same-origin',cache:'no-store',
        headers:{'Content-Type':'application/json','X-SolarSim-Chat':'1'},
        body:JSON.stringify({channel:current,text})}));
      $('message').value='';
      await refresh();
    } catch(error) {say(error.message);} finally {sending=false;$('send').disabled=!logged;}
  });
  (async()=>{await checkLogin();await refresh();})();
  setInterval(async()=>{if(!document.hidden){await checkLogin();await refresh();}},6000);
})();
