'use strict';
/** TeaVM integration smoke test for native TitleGalaxy Canvas and menu input. */
const fs=require('node:fs'),path=require('node:path'),vm=require('node:vm'),assert=require('node:assert/strict');
const js=fs.readFileSync(path.join(__dirname,'../build/generated/teavm/js/solarsim-galaxy.js'),'utf8');
const frames=[],events=[];
const context={console,performance:{now:()=>Date.now()}};
context.window={
  solarsimWebConfig:'NATIVE|FRAME|1280,720',
  solarsimNativeReady:json=>frames.push(JSON.parse(json)),
  solarsimGalaxyReady:()=>{},solarsimCivReady:()=>{},
  solarsimNativeEvent:action=>events.push(action),
  solarsimWebCivExport:()=>{},
  solarsimWebSpecies:1,
  solarsimGalaxyError:msg=>{throw Error(msg)}
};
context.self=context.window;
vm.runInNewContext(js,context,{timeout:50000});
async function run() {
  const call=async command=>{context.window.solarsimWebConfig=command;let result;context.window.solarsimWebMain([],r=>{result=r});if(result!=null)throw Error('TeaVM native error: '+String(result));};
  const frame=async(w=1280,h=720)=>{await call('NATIVE|FRAME|'+w+','+h);return frames.at(-1);};
  let first=await frame();
  assert.ok(first,'Native frame was not returned');
  assert.equal(first.screen,1);
  assert.ok(first.drawCount>330,'Original native TitleGalaxy drawing operations are missing');
  assert.ok(first.commands.some(c=>c[0]==='circle'&&Array.isArray(c[8])&&c[8][0]==='rad'),'Original native radial gradients are missing');
  assert.ok(first.commands.some(c=>c[0]==='text'&&c[1]==='SOLARSIM'),'Original title missing');
  assert.ok(first.commands.some(c=>c[0]==='text'&&c[1]==='New Galaxy'),'Native title menu missing');
  await call('NATIVE|TAP|830,292');assert.equal(events.at(-1),'NEW');
  assert.equal((await frame()).screen,2,'New Game mode selector missing');
  await call('NATIVE|TAP|470,270');assert.equal(events.at(-1),'SINGLE');
  assert.equal((await frame()).screen,3,'Create screen missing');
  const initialShape=(await frame()).commands.find(c=>c[0]==='text'&&c[1].startsWith('Shape: '))[1];
  await call('NATIVE|TAP|420,230');
  const changedShape=(await frame()).commands.find(c=>c[0]==='text'&&c[1].startsWith('Shape: '))[1];
  assert.notEqual(initialShape,changedShape,'Shape selector did not cycle');
  await call('NATIVE|TAP|420,290');await frame();
  await call('NATIVE|TAP|420,440');assert.equal(events.at(-1),'START');
  let game=await frame();
  assert.equal(game.screen,4);
  assert.ok(game.world.shape>=0&&game.world.shape<=4,'Native Java galaxy shape is invalid');
  assert.equal(game.world.stars,330,'Native default galaxy size not enforced');
  assert.ok(game.commands.some(c=>c[0]==='text'&&c[1].includes('Day ')),'Native Civ time was not displayed');
  assert.equal(game.view,'system','The main gameplay view must open in the native star system');
  assert.ok(game.drawCount>20,'Star system and planetary orbital rings did not render');
  assert.ok(game.bodyCount>=2,'The system must simulate multiple N-body objects');
  assert.equal(game.collisionCount,0,'New generated world unexpectedly began with a collision');
  assert.ok(game.commands.some(c=>c[0]==='text'&&c[1].includes('moons')),'Selected homeworld details missing');
  const startingZoom=game.zoom;
  assert.ok(startingZoom>=.02&&startingZoom<=300,'Native absolute camera initial zoom is invalid');
  assert.equal(game.physicsTime,0,'Native gravitational clock should initialize at zero');
  await call('NATIVE|ZOOM|2');
  assert.ok((await frame()).zoom>startingZoom,'Native system camera did not zoom');
  await call('NATIVE|ZOOM|0.5');
  await frame();
  await call('NATIVE|TAP|1240,323'); // Accessible on-canvas zoom +.
  assert.ok((await frame()).zoom>startingZoom,'On-canvas zoom plus did not work');
  await call('NATIVE|TAP|1240,375');
  assert.ok(Math.abs((await frame()).zoom-startingZoom)<.01,'On-canvas zoom minus did not work');
  // The gravity clock must move regardless of the Civ calendar and expose
  // observable position changes rather than a static orbital diagram.
  const clockBefore=(await frame()).physicsTime;
  const dayBefore=(await frame()).day;
  for(let i=0;i<10;i++)await call('NATIVE|TICK|0.1');
  const running=await frame();
  assert.ok(running.physicsTime>clockBefore+.75,'Physics is visually frozen despite Civ day advancement');
  assert.ok(Math.abs((running.day-dayBefore)-1)<.06,'Native clock default must progress 1 day/s, got '+(running.day-dayBefore));
  assert.ok(running.commands.some(c=>c[0]==='text'&&String(c[1]).includes('Year 1')),'Native calendar missing');
  // Speed controls use SimView's original 7-step Civ speed table.
  await call('NATIVE|TAP|850,690'); // + time speed, not +7 manual days.
  await frame();
  const fastBefore=(await frame()).day;
  for(let i=0;i<10;i++)await call('NATIVE|TICK|0.1');
  const fastAfter=(await frame()).day;
  console.log('SPEED_CHECK',fastBefore,fastAfter,fastAfter-fastBefore);
  assert.ok(Math.abs(fastAfter-fastBefore-1.5)<.07,'1.5 days/s native speed mismatch');
  await call('NATIVE|TAP|755,690'); // - returns to the native default.
  await frame();
  await call('NATIVE|TAP|975,690'); // Pause the continuous simulation.
  const paused=await frame();
  assert.equal(paused.paused,true,'Pause button did not stop game loop');
  await call('NATIVE|TICK|0.3');await call('NATIVE|TICK|0.3');
  assert.equal((await frame()).day,paused.day,'Paused Civ simulation still advanced');
  await call('NATIVE|TAP|975,690');
  assert.equal((await frame()).paused,false,'Resume control failed');
  // The native game supports 0.02x to 300x absolute camera zoom.
  await call('NATIVE|ZOOM|1000000000');
  const deep=await frame();
  assert.ok(Math.abs(deep.zoom-300)<1e-5,'Deep planet-level camera must reach the native 300x maximum');
  const physicalDiscs=deep.commands.filter(c=>c[0]==='circle'&&c[3]>75);
  assert.ok(physicalDiscs.length>0,'Native 300x zoom must enlarge physical bodies, not merely the camera scale');
  assert.ok(physicalDiscs.some(c=>Array.isArray(c[8])&&c[8][0]==='rad'),
    'Close-up bodies should render illuminated radial surface shading');
  await call('NATIVE|ZOOM|.00000001');
  assert.ok(Math.abs((await frame()).zoom-.02)<1e-5,'Native camera must zoom all the way out to .02x');
  await call('NATIVE|ZOOM|'+(startingZoom/.02));
  await frame();
  const before=game.commands.find(c=>c[0]==='text'&&c[1].startsWith('Day '))[1];
  await call('NATIVE|TAP|45,690'); // Open Economy HUD on the native Canvas.
  let economy=await frame();
  assert.ok(economy.commands.some(c=>c[0]==='text'&&c[1]==='ECONOMY'),'Economy panel failed to open');
  assert.ok(economy.commands.some(c=>c[0]==='text'&&c[1]==='Build farm'),'Native Civ farm action absent');
  assert.ok(economy.commands.some(c=>c[0]==='text'&&c[1]==='Credits'),'Native Civ resource rows absent');
  await call('NATIVE|TAP|200,690'); // Research HUD.
  let research=await frame();
  assert.ok(research.commands.some(c=>c[0]==='text'&&c[1]==='RESEARCH'),'Research panel failed to open');
  assert.ok(research.commands.some(c=>c[0]==='text'&&c[1].includes('science')),'Native science costs not shown');
  await call('NATIVE|TAP|470,690'); // Fleet HUD.
  let fleet=await frame();
  assert.ok(fleet.commands.some(c=>c[0]==='text'&&c[1]==='FLEET'),'Fleet panel failed to open');
  assert.ok(fleet.commands.some(c=>c[0]==='text'&&c[1].includes('Strategic warships')),'Original War fleet state absent');
  for(let i=0;i<10;i++)await call('NATIVE|TICK|0.1');
  await frame();
  const after=frames.at(-1).commands.find(c=>c[0]==='text'&&c[1].startsWith('Day '))[1];
  assert.notEqual(before,after,'Native economy did not advance automatically');
  const mobile=await frame(390,844);
  assert.ok(mobile.commands.some(c=>c[0]==='text'&&c[1]==='FLEET'),'Mobile HUD draw failed');
  assert.ok(mobile.drawCount>20,'Mobile star system rendering incomplete');
  await call('NATIVE|TAP|370,810'); // Mobile fifth button switches to galaxy map.
  const galaxy=await frame(390,844);
  assert.equal(galaxy.view,'galaxy','Strategic galaxy view must remain available on request');
  assert.ok(galaxy.drawCount>330,'Native strategic galaxy map missing');
  await call('NATIVE|TAP|370,810');
  assert.equal((await frame(390,844)).view,'system','Return to system view broken');
  // The bridge must restore exact physics after a full native Civ save/load.
  let civSaved=null,physSaved=null,physicsImported=null;
  context.window.solarsimCivExport=t=>{civSaved=t};
  context.window.solarsimPhysExport=t=>{physSaved=t};
  await call('GAME|EXPORT');
  await call('NATIVE|PHYS_EXPORT');
  assert.ok(civSaved?.startsWith('civ23\n'),'Native Civ export failed');
  assert.ok(physSaved?.startsWith('simphys1\n'),'Versioned browser physics export failed');
  const savedPhysicalFrame=await frame(390,844);
  context.window.solarsimWebCivImport=civSaved;
  await call('GAME|LOAD');
  context.window.solarsimWebCivImport='';
  assert.equal((await frame(390,844)).physicsTime,0,'Native load should reset orbital runtime before applying snapshot');
  context.window.solarsimPhysImportResult=ok=>{physicsImported=ok};
  context.window.solarsimWebPhysImport=physSaved;
  await call('NATIVE|PHYS_IMPORT');
  assert.equal(physicsImported,true,'Physics snapshot import was rejected by the Java bridge');
  let afterRestore=await frame(390,844);
  assert.equal(afterRestore.physicsTime,savedPhysicalFrame.physicsTime,'Physics time was not restored');
  assert.equal(afterRestore.bodyCount,savedPhysicalFrame.bodyCount,'Physical body survivors were not restored');
  assert.equal(afterRestore.collisionCount,savedPhysicalFrame.collisionCount,'Collision count was not restored');
  physSaved=null;
  await call('NATIVE|PHYS_EXPORT');
  assert.ok(physSaved,'Export after import did not return a snapshot');
  const secondExport=physSaved;
  context.window.solarsimWebPhysImport='simphys1\ncorrupted';
  physicsImported=null;
  await call('NATIVE|PHYS_IMPORT');
  assert.equal(physicsImported,false,'Corrupt physics snapshot should be rejected');
  physSaved=null;
  await call('NATIVE|PHYS_EXPORT');
  assert.equal(physSaved,secondExport,'Rejected physics import must leave state unchanged');
  console.log('PHYSICS_BRIDGE_ROUND_TRIP_OK',afterRestore.bodyCount,'bodies');
  console.log('NATIVE_CANVAS_BRIDGE_OK',first.drawCount,'title draw calls',game.drawCount,
      'game draw calls with Economy/Research/Fleet HUDs',before,'=>',after);
}
run().catch(error=>{console.error(error);process.exitCode=1});
