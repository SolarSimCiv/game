'use strict';
/**
 * TeaVM-native canvas layout regression. Verify menu controls fit and remain
 * separate at real iPhone portrait/landscape and desktop CSS viewport sizes.
 * Rendering data comes from the original Java compiled game, not mocked UI.
 */
const vm=require('node:vm'),fs=require('node:fs'),path=require('node:path');
const assert=require('node:assert/strict');
const code=fs.readFileSync(path.join(__dirname,'../build/generated/teavm/js/solarsim-galaxy.js'),'utf8');
const frames=[];
const context={console,performance:{now:()=>Date.now()}};
context.window={
  solarsimWebConfig:'NATIVE|FRAME|390,844',
  solarsimNativeReady:raw=>frames.push(JSON.parse(raw)),
  solarsimNativeEvent:()=>{},solarsimGalaxyError:error=>{throw Error(error)},
  solarsimWebCivExport:()=>{},solarsimWebSpecies:1
};
context.self=context.window;
vm.runInNewContext(code,context,{timeout:60000});
function call(command){
  context.window.solarsimWebConfig=command;
  let problem;
  context.window.solarsimWebMain([],err=>{if(err!=null)problem=String(err)});
  if(problem)throw Error(problem);
}
function draw(width,height){
  call('NATIVE|FRAME|'+width+','+height);
  const result=frames.at(-1);
  assert.ok(result,'No Java frame');
  return result;
}
function buttons(result,w,h,screen){
  const out=[];
  for(const c of result.commands){
    if(c[0]==='round'&&c[8]===0){
      if(out.some(a=>Math.abs(a[0]-c[1])<.01&&Math.abs(a[1]-c[2])<.01))continue;
      const [left,top,right,bottom]=c.slice(1,5);
      assert.ok(left>=-.01&&top>=-.01&&right<=w+.01&&bottom<=h+.01,
        screen+' button extends beyond '+w+'x'+h+': '+JSON.stringify([left,top,right,bottom]));
      assert.ok(right>left+10&&bottom>top+10,screen+' invalid button geometry');
      out.push([left,top,right,bottom]);
    }
  }
  for(let i=0;i<out.length;i++)for(let j=i+1;j<out.length;j++){
    const a=out[i],b=out[j];
    assert.ok(a[2]<=b[0]+.01||b[2]<=a[0]+.01||a[3]<=b[1]+.01||b[3]<=a[1]+.01,
      screen+' buttons overlap: '+JSON.stringify([a,b]));
  }
  return out;
}
function clickRect(rect){
  call('NATIVE|TAP|'+((rect[0]+rect[2])*.5).toFixed(2)+','+
      ((rect[1]+rect[3])*.5).toFixed(2));
}
const sizes=[[390,844],[844,390],[320,568],[667,375],[1280,720],[1024,768]];
for(const [w,h] of sizes){
  call('NATIVE|BACK');
  const title=draw(w,h);
  assert.equal(title.screen,1);
  const rect=buttons(title,w,h,'title');
  assert.equal(rect.length,5,'Expected five menu cards');
  const texts=title.commands.filter(c=>c[0]==='text').map(c=>c[1]);
  assert.ok(texts.includes('SOLARSIM'),'Title missing');
  assert.ok(texts.includes('New Galaxy'),'New Galaxy missing');
  assert.ok(texts.includes('Saved Games'),'Saved Games missing');
  assert.ok(!texts.some(t=>String(t).includes('browser port in progress')&&w<h),
    'Portrait footer overlaps iPhone home indicator');
  const subtitles=title.commands.filter(c=>c[0]==='text'&&c[1].startsWith('Build worlds.'));
  assert.ok(subtitles.length===1,'Subtitle missing or cut off entirely');
  if(w<h){
    const galaxyDots=title.commands.filter(c=>c[0]==='circle');
    assert.ok(galaxyDots.length>300,'Original animated title artwork missing');
  }
  clickRect(rect[0]); const choice=draw(w,h);
  assert.equal(choice.screen,2);
  assert.ok(buttons(choice,w,h,'mode select').length===3);
  clickRect(buttons(choice,w,h,'mode select')[0]);
  const creation=draw(w,h);
  assert.equal(creation.screen,3);
  assert.ok(buttons(creation,w,h,'new world').length===6);
  console.log('NATIVE_LAYOUT_OK',w+'x'+h,'title menu, mode select, world creation');
}
