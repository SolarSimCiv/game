'use strict';
/** Executes the actual TeaVM browser artifact inside a mocked browser global. */
const fs=require('node:fs');
const path=require('node:path');
const vm=require('node:vm');
const assert=require('node:assert/strict');
const script=fs.readFileSync(path.join(__dirname,'../build/generated/teavm/js/solarsim-galaxy.js'),'utf8');
const results=[];
const context={console};
context.window={
  solarsimWebConfig:'0|123456789|Parity Galaxy|330',
  solarsimGalaxyReady:json=>results.push(JSON.parse(json)),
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
  if(process.env.SOLARSIM_SNAPSHOT_JSON){fs.writeFileSync(process.env.SOLARSIM_SNAPSHOT_JSON,JSON.stringify(galaxy)+'\n')}
}).catch(err=>{console.error(err);process.exitCode=1});
