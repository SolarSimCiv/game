'use strict';
// JVM/TeaVM cross-runtime galaxy parity regression. Same galaxy seed and native
// Civ founding lifecycle on both sides (otherwise homeworld moons differ).
const assert=require('node:assert/strict');
const fs=require('node:fs');
const path=require('node:path');
const vm=require('node:vm');
const {spawnSync}=require('node:child_process');

const root=path.join(__dirname,'..');
const bundle=fs.readFileSync(path.join(root,'build/generated/teavm/js/solarsim-galaxy.js'),'utf8');
const cls=path.join(root,'build/classes/java/main');
let generated=null,latestCiv=null;
const browser={
  solarsimWebConfig:'',
  solarsimWebSpecies:1,
  solarsimGalaxyReady(json){generated=JSON.parse(json)},
  solarsimCivReady(json){latestCiv=JSON.parse(json)},
  solarsimGalaxyError(message){throw new Error('TeaVM: '+message)}
};
vm.runInNewContext(bundle,{window:browser,self:browser,console},{timeout:120000,filename:'solarsim-galaxy.js'});
assert.equal(typeof browser.solarsimWebMain,'function');

const shapes=[0,1,2,3,4], seeds=['123456789','-987654321'];
let total=0, maxCoordError=0, minorColorDifferences=0;
for(const shape of shapes)for(const seed of seeds){
  generated=null; latestCiv=null;
  browser.solarsimWebConfig=shape+'|'+seed+'|Parity Galaxy|330';
  browser.solarsimWebMain();
  assert.ok(generated&&latestCiv?.active,'Browser did not start Civ');
  const proc=spawnSync('java',['-cp',cls,'net.notaglitch.SolarSim.GalaxySnapshot',seed,String(shape)],
    {encoding:'utf8',maxBuffer:32*1024*1024,timeout:120000});
  if(proc.status!==0)throw new Error('Native Java snapshot failed: '+proc.stderr);
  const native=JSON.parse(proc.stdout);
  const web=generated;
  const where='shape='+shape+' seed='+seed;
  assert.equal(web.shape,native.shape,where+' shape');
  assert.equal(web.seed,native.seed,where+' seed');
  assert.equal(web.stars.length,native.stars.length,where+' system count');
  assert.deepEqual(web.lanes,native.lanes,where+' native hyperlanes');
  for(let i=0;i<web.stars.length;i++){
    const a=web.stars[i],b=native.stars[i];
    for(const k of ['name','seed','kind','special','hazard','planets','moons']){
      assert.equal(a[k],b[k],where+' star='+i+' '+k);
    }
    if(a.color!==b.color){
      const channels=[0,8,16,24];
      const delta=Math.max(...channels.map(s=>Math.abs((a.color>>>s&255)-(b.color>>>s&255))));
      assert.ok(delta<=1,where+' star='+i+' RGB channel delta='+delta);
      minorColorDifferences++;
    }
    for(const k of ['x','y']){
      const err=Math.abs(a[k]-b[k]);
      assert.ok(err<=0.001,where+' star='+i+' '+k+' coordinate error='+err);
      maxCoordError=Math.max(maxCoordError,err);
    }
  }
  console.log('PARITY_OK',where,'stars',web.stars.length,'lanes',web.lanes.length);
  total++;
}
console.log('PARITY_MATRIX_OK',total,'galaxies across 5 shapes and 2 seeds; max coordinate difference',maxCoordError,'1-LSB color differences',minorColorDifferences);
