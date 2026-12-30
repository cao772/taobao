'use strict';
const fs=require('node:fs'),vm=require('node:vm'),assert=require('node:assert/strict'),path=require('node:path');
const scripts=Array.from(fs.readFileSync(path.join(__dirname,'../app/src/main/assets/index.html'),'utf8').matchAll(/<script>([\s\S]*?)<\/script>/g),x=>x[1]);
function device({allowed=true,launched=true}={}){
 const calls=[],store=new Map(),elements={},docEvents={},soon=[];
 const window={scrollTo(){},FanAndroid:{
  isLaunch:()=>launched,isReady:()=>allowed,start:s=>calls.push(JSON.parse(s)),cancel:()=>calls.push('cancel'),
  settings:()=>calls.push('settings'),openApp:i=>calls.push(Number(i))
 }};
 const field=id=>elements[id]||=( {open:false,textContent:'',value:'',innerHTML:'',addEventListener(){},focus(){},showModal(){this.open=true},close(){this.open=false}} );
 const context=vm.createContext({
  window,document:{hidden:false,querySelector:field,addEventListener(type,f){docEvents[type]=f}},
  localStorage:{getItem:k=>store.get(k)||null,setItem:(k,v)=>store.set(k,v),removeItem:k=>store.delete(k)},
  setTimeout:(f,n)=>{if(n<500)soon.push(f)},clearTimeout(){},setInterval(){}
 });
 const run=s=>vm.runInContext(s,context);
 const load=()=>{scripts.forEach(run)};
 const tap=name=>docEvents.click({target:{closest:()=>({dataset:{do:name}})}});
 function setup(enabled,allowAdd){
  field('#branch').value='一碗小满（南园店）';field('#food').value='鸡腿饭';field('#area').value='青禾大厦东门';
  field('#autoOn').checked=enabled;field('#autoAdd').checked=allowAdd;tap('autoSave')
 }
 function reply(prices,at=[Date.now(),Date.now()],running=false){
  window.onPriceState({running,slot:1,p:prices,status:['已读到','未核实'],at})
 }
 const get=()=>field('#root').innerHTML;
 return {store,calls,load,setup,reply,get,run,tap,window,go:()=>soon.splice(0).forEach(f=>f()),allow(){allowed=true}};
}
const a=device();a.load();a.go();assert.match(a.get(),/常点的一餐/);assert.doesNotMatch(a.get(),/示例比价|选两张结算截图/);
assert.equal(a.calls.length,0);a.setup(true,true);assert.equal(a.calls.length,1);
assert.equal(a.calls[0].allowAdd,true);assert.equal(a.calls[0].shop,'一碗小满（南园店）');
a.window.onFanOpen();assert.equal(a.calls.length,1);
a.reply([1250,null],[Date.now(),0],true);assert.doesNotMatch(a.get(),/外卖更省|闪购更省/);
a.reply([1250,1299]);assert.match(a.get(),/淘宝闪购更省/);assert.match(a.get(),/0.49/);
const key='fanbibi.local.v1',auto='fanbibi.autoprice.v1';
assert.doesNotMatch(a.store.get(key),/青禾/);assert.equal(JSON.parse(a.store.get(key)).length,1);
a.window.onFanOpen();assert.equal(a.calls.length,2);assert.doesNotMatch(a.get(),/12.50/);
a.reply([null,1111],[0,Date.now()]);assert.match(a.get(),/暂时无法比价/);assert.match(a.get(),/11.11/);assert.equal(JSON.parse(a.store.get(key)).length,1);
a.tap('autoRun');a.reply([1000,900],[Date.now()-200000,Date.now()]);assert.doesNotMatch(a.get(),/美团外卖更省/);
a.tap('autoRun');a.reply([1000,1000]);assert.match(a.get(),/两边同价/);
a.tap('autoRun');a.tap('autoStop');a.reply([1000,1]);assert.doesNotMatch(a.get(),/美团外卖更省/);
assert.equal(a.calls.at(-1),'cancel');
const b=device({allowed:false});b.load();b.go();b.setup(true,false);assert.equal(b.calls.length,0);
b.tap('autoSettings');assert.equal(b.calls[0],'settings');b.allow();b.window.onFanReady();b.window.onFanOpen();assert.equal(b.calls[1].allowAdd,false);
b.reply([2000,1000]);b.tap('autoToggle');b.window.onFanOpen();assert.equal(b.calls.length,2);
const c=device();c.store.set(auto,a.store.get(auto));c.load();c.go();assert.equal(c.calls.length,1);
const share=device({launched:false});share.store.set(auto,a.store.get(auto));share.load();share.go();assert.equal(share.calls.length,0);
const paused=device();paused.store.set(auto,b.store.get(auto));paused.load();paused.go();assert.equal(paused.calls.length,0);
console.log('Auto launch, app re-entry, share suppression, pause, cancellation, missing/expired quote, tie, price difference, history & permission tests passed.');
