'use strict';
/** Executes the actual TeaVM browser artifact inside a mocked browser global. */
const fs=require('node:fs');
const path=require('node:path');
const vm=require('node:vm');
const assert=require('node:assert/strict');
const script=fs.readFileSync(path.join(__dirname,'../build/generated/teavm/js/solarsim-galaxy.js'),'utf8');
const results=[], states=[];
let exported=null;
const context={console};
context.window={
  solarsimWebConfig:'0|123456789|Parity Galaxy|330',
  solarsimGalaxyReady:json=>results.push(JSON.parse(json)),
  solarsimCivReady:json=>states.push(JSON.parse(json)),
  solarsimCivExport:save=>{exported=save;},
  solarsimWebSpecies:1,
  solarsimGalaxyError:msg=>{throw Error('Java browser error: '+msg)}
};
context.self=context.window;
vm.runInNewContext(script,context,{timeout:45000,filename:'solarsim-galaxy.js'});
assert.equal(typeof context.window.solarsimWebMain,'function','TeaVM browser entry point missing');
const maybePromise=context.window.solarsimWebMain();
Promise.resolve(maybePromise).then(()=>{
  assert.equal(results.length,1,'Browser did not generate a galaxy');
  const galaxy=results[0];
  assert.equal(galaxy.shape,'Spiral');
  assert.ok(galaxy.stars.length>=330);
  assert.ok(galaxy.lanes.length>0);
  assert.equal(galaxy.seed,'123456789');
  console.log('BROWSER GALAXY OK',galaxy.stars.length,'systems',galaxy.lanes.length,'hyperlanes',galaxy.stars[0].name, 'LAST',galaxy.stars.at(-1).name,'SECOND',galaxy.stars[1].x,galaxy.stars[1].y);
  assert.equal(states.length,1,'Native Civ model did not initialize');
  assert.equal(states[0].active,true);
  assert.ok(states[0].colonies.length>0);
  assert.ok(states[0].rivals>=2,'Native rival civilizations did not spawn');
  const initial=states[0];
  context.window.solarsimWebConfig='GAME|farm';
  context.window.solarsimWebMain();
  assert.equal(states.at(-1).colonies[0].farm,initial.colonies[0].farm+1);
  context.window.solarsimWebConfig='GAME|advance|2';
  context.window.solarsimWebMain();
  assert.ok(states.at(-1).day>=2,'Native Civ economy did not advance');
  context.window.solarsimWebConfig='GAME|sell|1,5';
  context.window.solarsimWebMain();
  assert.match(states.at(-1).last,/Market order completed/);
  context.window.solarsimWebConfig='GAME|EXPORT';
  context.window.solarsimWebMain();
  assert.ok(exported && exported.startsWith('civ23\n'),'Native Civ save not exported');
  context.window.solarsimWebCivImport=exported;
  context.window.solarsimWebConfig='GAME|LOAD';
  context.window.solarsimWebMain();
  assert.ok(states.at(-1).day>=2,'Native Civ save did not restore');
  console.log('BROWSER_NATIVE_CIV_OK',states.at(-1).homeWorld,'days',states.at(-1).day,'saveChars',exported.length);
  if(process.env.SOLARSIM_SNAPSHOT_JSON){fs.writeFileSync(process.env.SOLARSIM_SNAPSHOT_JSON,JSON.stringify(galaxy)+'\n')}
}).catch(err=>{console.error(err);process.exitCode=1});
