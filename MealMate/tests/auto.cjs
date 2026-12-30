'use strict';
const fs=require('node:fs'),vm=require('node:vm'),assert=require('node:assert/strict'),path=require('node:path');
const scripts=Array.from(fs.readFileSync(path.join(__dirname,'../app/src/main/assets/index.html'),'utf8').matchAll(/<script>([\s\S]*?)<\/script>/g),x=>x[1]);
function device({allowed=true,launched=true,store=new Map(),now=null}={}){
 const calls=[],elements={},docEvents={},soon=[],timers=new Map();
 class Clock extends Date {static now(){return now??Date.now()}}
 function tick(ms){
  now=Clock.now()+ms;
  for(const [fn,at] of timers)if(at<=now){timers.delete(fn);fn()}
 }
 const window={scrollTo(){},FanAndroid:{
  isLaunch:()=>launched,isReady:()=>allowed,start:s=>calls.push(JSON.parse(s)),cancel:()=>calls.push('cancel'),
  settings:()=>calls.push('settings'),openApp:i=>calls.push(Number(i))
 }};
 const field=id=>elements[id]||=( {open:false,textContent:'',value:'',innerHTML:'',addEventListener(type,f){this[type]=f},focus(){},showModal(){this.open=true},close(){this.open=false}} );
 const context=vm.createContext({
  Date:Clock,window,document:{hidden:false,querySelector:field,addEventListener(type,f){docEvents[type]=f}},
  localStorage:{getItem:k=>store.get(k)||null,setItem:(k,v)=>store.set(k,v),removeItem:k=>store.delete(k)},
  setTimeout:(f,n)=>{if(n<500)soon.push(f);else timers.set(f,Clock.now()+n);return f},
  clearTimeout(f){timers.delete(f)},setInterval(){}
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
 return {field,store,calls,tick,load,setup,reply,get,run,tap,window,go:()=>soon.splice(0).forEach(f=>f()),allow(){allowed=true},revoke(){allowed=false}};
}
const a=device();a.load();a.go();assert.match(a.get(),/常点的一餐/);assert.doesNotMatch(a.get(),/示例比价|选两张结算截图|其他方式比价/);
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
b.tap('autoSettings');assert.equal(b.calls[0],'settings');b.allow();b.window.onFanReady();assert.equal(b.calls[1].allowAdd,false);
b.window.onFanReady();b.window.onFanOpen();assert.equal(b.calls.length,2);
b.reply([2000,1000]);b.tap('autoToggle');b.window.onFanOpen();assert.equal(b.calls.length,2);assert.doesNotMatch(b.get(),/美团外卖更省/);
const c=device();c.store.set(auto,a.store.get(auto));c.load();c.go();assert.equal(c.calls.length,1);
const share=device({launched:false});share.store.set(auto,a.store.get(auto));share.load();share.go();assert.equal(share.calls.length,0);
const paused=device();paused.store.set(auto,b.store.get(auto));paused.load();paused.go();assert.equal(paused.calls.length,0);

const flight='fanbibi.inflight.v1',t=1789123456789;
// Tapping a known meal never opens a screenshot or manual entry form.
const repeat=device({now:t});repeat.load();repeat.go();repeat.setup(true,true);
repeat.reply([1850,2060],[t,t]);repeat.tap('nav:1');
assert.match(repeat.get(),/data-do="autoRun"/);assert.doesNotMatch(repeat.get(),/设为常查|截图/);
repeat.tick(2000);repeat.tap('autoRun');assert.equal(repeat.calls.length,2);
assert.equal(repeat.calls[1].allowAdd,true);assert.doesNotMatch(repeat.get(),/18[.]50/);
repeat.tap('autoStop');repeat.tap('autoEdit');
for (const id of ['food','branch']){
 repeat.field('#autoAdd').checked=true;
 repeat.field('#root').input({target:{id}});
 assert.equal(repeat.field('#autoAdd').checked,false);
}
repeat.field('#area').value='收货地址';repeat.tap('autoSave');
assert.match(repeat.field('#autoWarn').textContent,/只写地点/);assert.equal(repeat.calls.length,3);
const oldRecord=JSON.parse(repeat.store.get(key))[0];
oldRecord.automatic=false;oldRecord.dish='另一份餐';
const restored=device({store:new Map([[auto,repeat.store.get(auto)],[key,JSON.stringify([oldRecord])]]),launched:false});
restored.load();restored.go();restored.tap('nav:2');restored.tap('reuse:'+t);
assert.match(restored.get(),/常点的一餐/);assert.doesNotMatch(restored.get(),/截图/);
assert.equal(restored.run('draftPrefs.allowAdd'),false);assert.equal(restored.calls.length,0);
const state=(requestAt,p=[2230,1950],at=[requestAt,requestAt])=>
 ({running:false,requestAt,slot:1,p,at,status:['已核对','已核对']});
const first=device({now:t});first.load();first.go();first.setup(true,false);
assert.equal(first.calls[0].requestAt,t);
assert.equal(first.store.get(flight),String(t));
// Android may rebuild the WebView between visiting the platforms and receiving the result.
const rebuilt=device({now:t+1000,store:first.store,launched:false});rebuilt.load();rebuilt.go();
assert.equal(rebuilt.window.onFanResult(state(t-1)),true);
assert.equal(rebuilt.store.get(flight),String(t));
assert.equal(rebuilt.window.onFanResult(state(t)),true);
assert.match(rebuilt.get(),/美团外卖更省/);assert.equal(rebuilt.store.has(flight),false);
assert.equal(rebuilt.window.onFanResult(state(t,[123,999])),true);
assert.match(rebuilt.get(),/美团外卖更省/);assert.equal(JSON.parse(rebuilt.store.get(key)).length,1);
rebuilt.window.onFanReady();assert.equal(rebuilt.calls.length,0);
rebuilt.tick(119000);assert.doesNotMatch(rebuilt.get(),/美团外卖更省/);
rebuilt.tap('open:1');assert.equal(rebuilt.calls.length,0);
rebuilt.tap('nav:2');rebuilt.tap('view:'+t);assert.match(rebuilt.get(),/历史比价/);
assert.doesNotMatch(rebuilt.get(),/截图|粘贴|更正金额/);
rebuilt.tap('reuse:'+t);assert.equal(rebuilt.calls.length,1);assert.match(rebuilt.get(),/正在查价/);
const next=rebuilt.calls.at(-1).requestAt;
assert.equal(rebuilt.window.onFanResult(state(t)),true);assert.equal(rebuilt.store.get(flight),String(next));
rebuilt.tap('autoStop');assert.equal(rebuilt.store.has(flight),false);
assert.equal(rebuilt.window.onFanResult(state(next)),true);
assert.doesNotMatch(rebuilt.get(),/美团外卖更省/);assert.match(rebuilt.get(),/本次已停止/);
rebuilt.tick(1500);rebuilt.tap('autoRun');
assert.equal(rebuilt.window.onFanResult({...state(0,[null,null]),status:['请先解锁','未查询']}),true);
assert.match(rebuilt.get(),/请先解锁/);assert.equal(rebuilt.store.has(flight),false);
rebuilt.tick(1500);rebuilt.tap('autoRun');rebuilt.tick(145000);
assert.equal(rebuilt.calls.at(-1),'cancel');assert.equal(rebuilt.store.has(flight),false);
assert.match(rebuilt.get(),/查询超时/);
const expired=device({now:t+160000,store:new Map([[auto,a.store.get(auto)],[flight,String(t)]]),launched:false});
expired.load();expired.go();assert.equal(expired.window.onFanResult(state(t)),true);
assert.equal(expired.store.has(flight),false);assert.equal(expired.store.has(key),false);
const badStart=device({now:t});badStart.window.FanAndroid.start=()=>{throw Error('bridge not ready')};
badStart.load();badStart.go();badStart.setup(true,true);
assert.equal(badStart.store.has(flight),false);assert.match(badStart.get(),/启动失败/);
const gap=device({now:t});gap.load();gap.go();gap.setup(true,false);gap.tick(91000);
gap.window.onFanResult(state(t,[100,222],[t,t+91000]));
assert.match(gap.get(),/相隔超过 90 秒/);assert.equal(gap.store.has(key),false);
const disabled=device({now:t});disabled.load();disabled.setup(true,true);disabled.window.onFanResult(state(t));
disabled.revoke();disabled.window.onFanReady();assert.match(disabled.get(),/等待开启服务/);
assert.doesNotMatch(disabled.get(),/美团外卖更省|19\.50/);
console.log('Auto launch, re-entry, sharing, stop, timeout, quote lifetime, history, permission, round IDs, WebView recreation and ACK tests passed.');
