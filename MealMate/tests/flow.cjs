// Node-only state and template tests. Uses mock form fields, no real browser or native OCR.
const fs=require('node:fs'),path=require('node:path'),vm=require('node:vm'),assert=require('node:assert/strict');
const source=fs.readFileSync(path.resolve(__dirname,'../app/src/main/assets/index.html'),'utf8');
const scripts=Array.from(source.matchAll(/<script>([\s\S]*?)<\/script>/g),x=>x[1]);
assert.equal(scripts.length,2);
function client(native=false,initial='[]'){
 const fields={},actions=[],calls=[];
 function field(id){return fields[id]||=( {
   value:'',textContent:'',innerHTML:'',open:false,
   addEventListener(type,fn){this[type]=fn},
   showModal(){this.open=true},close(){this.open=false;this.onClose?.()},
   focus(){},scrollIntoView(){},replaceChildren(){this.innerHTML=''}
 });}
 const window={scrollTo(){}};
 if(native)window.FanAndroid={openShop:(...args)=>calls.push(args),pick:i=>calls.push(i),openApp:i=>calls.push(['open',i])};
 let saved=initial;
 const context=vm.createContext({
   window,
   document:{querySelector:field,addEventListener(a,fn){actions[a]=fn}},
   localStorage:{getItem:()=>saved,setItem:(k,v)=>saved=v},
   setTimeout(){},clearTimeout(){},setInterval(){}
 });
 const run=code=>vm.runInContext(code,context);
 scripts.forEach(run);
 const tap=name=>actions.click({target:{closest:()=>({dataset:{do:name}})}});
 const input=(name,value)=>field('#root').input({target:{id:name,dataset:{field:name},value,checked:value}});
 const confirm=()=>{input('confirm',true);tap('calculate')};
 return {run,field,tap,input,confirm,calls,shots:window.receiveShots,html:()=>field('#root').innerHTML,saved:()=>saved};
}
const a=client();
assert.match(a.html(),/今天想吃什么/);assert.doesNotMatch(a.html(),/示例比价/);assert.doesNotMatch(a.html(),/选两张结算截图/);
a.tap('nav:2');assert.match(a.html(),/还没有比价记录/);
a.tap('new');a.tap('calculate');assert.match(a.field('#error').textContent,/淘宝闪购/);
a.input('p0','19.10');assert.match(a.field('#threshold').textContent,/美团外卖实付低于 ¥19.10/);
a.input('p1','17.4');a.input('fee1','2');a.input('shop','小满（南园店）');a.input('dish','<img src=q>');a.tap('calculate');
assert.match(a.field('#error').textContent,/请先核对/);
a.confirm();assert.match(a.html(),/淘宝闪购更省/);assert.match(a.html(),/0.30/);
assert.ok(!a.html().includes('<img src=q>'));
const t=JSON.parse(a.saved())[0].t;
a.tap('nav:1');assert.match(a.html(),/可先看淘宝闪购/);
a.tap('reuse:'+t);assert.equal(a.run("d.p.join('')"),'');assert.equal(a.run('d.shop'),'小满（南园店）');
a.input('p0','2.999');a.input('p1','2');a.confirm();assert.equal(JSON.parse(a.saved()).length,1);
a.input('p0','2');a.confirm();assert.match(a.html(),/两边同价/);
a.tap('edit:'+t);a.input('p1','10');a.confirm();assert.equal(JSON.parse(a.saved()).length,2);assert.match(a.html(),/美团外卖更省/);
const b=client(true,a.saved());
b.tap('nav:2');b.tap('view:'+t);assert.match(b.html(),/历史比价/);assert.match(b.html(),/选两张结算截图/);
b.tap('reuse:'+t);b.tap('lookup:1');assert.deepEqual(b.calls[0],[1,'小满（南园店）']);
b.tap('reset');b.tap('pick:2');assert.equal(b.calls[1],2);
b.shots([{slot:2,text:'美团外卖\n小满（北园店）\n已优惠 ¥8.6\n实付 ¥12.30\n电话 13812345678'},
 {slot:2,text:'淘宝闪购\n小满（南园店）\n需支付 ¥12.31'}]);
assert.match(b.html(),/店名不同/);assert.equal(b.run("d.p.join(',')"),'12.31,12.30');
b.tap('swap');b.confirm();assert.match(b.field('#error').textContent,/平台似乎反了/);
b.tap('swap');b.confirm();assert.match(b.html(),/美团外卖更省/);assert.match(b.html(),/0.01/);
assert.doesNotMatch(b.saved(),/13812345678|已优惠|thumb|data:image/);
b.tap('open:1');assert.deepEqual(b.calls[2],['open',1]);
b.shots([{slot:2,text:'美团外卖\n实付 ¥1'},{slot:2,text:'美团外卖\n需支付 ¥2'}]);
b.confirm();assert.match(b.field('#error').textContent,/两份内容都识别/);b.tap('reset');
b.shots([{slot:0,text:'实付 ¥19\n实付 ¥20'}]);assert.equal(b.run('d.p[0]'),'');b.tap('cand:0:1900');assert.equal(b.run('d.p[0]'),'19.00');
b.tap('clear:0');b.tap('paste:0');b.field('#pasted').value='实付 ¥0.00';b.tap('read:0');assert.equal(b.run('d.p[0]'),'0.00');
b.tap('nav:2');b.tap('delete:all');b.tap('remove:all');assert.equal(b.saved(),'[]');
console.log('State checks passed: quotes, extra fees, branch conflicts, cents, validation, correction, privacy, templates, native callbacks and deletion.');
