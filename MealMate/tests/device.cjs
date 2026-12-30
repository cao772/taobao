'use strict';
const fs=require('node:fs'),vm=require('node:vm'),path=require('node:path');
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
  localStorage:{getItem:k=>store.get(k)??null,setItem:(k,v)=>store.set(k,v),removeItem:k=>store.delete(k)},
  setTimeout:(f,n)=>{if(n<500)soon.push(f);else timers.set(f,Clock.now()+n);return f},
  clearTimeout(f){timers.delete(f)},setInterval(){}
 });
 const run=s=>vm.runInContext(s,context);
 const load=()=>{scripts.forEach(run)};
 const tap=name=>docEvents.click({target:{closest:()=>({dataset:{do:name}})}});
 function setup(enabled,allowAdd){
  tap('fixedMeal');
  field('#branch').value='一碗小满（南园店）';field('#food').value='鸡腿饭';field('#area').value='青禾大厦东门';
  field('#autoOn').checked=enabled;field('#autoAdd').checked=allowAdd;tap('autoSave')
 }
 function reply(prices,at=Array(2).fill(Math.max(Clock.now(),calls.at(-1)?.requestAt||0)),running=false){
  window.onPriceState({running,slot:1,p:prices,status:['已读到','未核实'],at})
 }
 const get=()=>field('#root').innerHTML;
 return {field,store,calls,visible(show){context.document.hidden=!show;docEvents.visibilitychange()},tick,load,setup,reply,get,run,tap,window,go:()=>soon.splice(0).forEach(f=>f()),allow(){allowed=true},revoke(){allowed=false}};
}
module.exports=device;
