'use strict';
const device=require('./device.cjs'),assert=require('node:assert/strict');
const t=1789123456789,area='青禾大厦东门',shop='一碗小满（南园店）';
const dish='红烧牛肉面',choice=[shop,dish],other=['一碗小满（北园店）','清汤牛肉面'];
const fav='fanbibi.autoprice.v1',history='fanbibi.local.v1',round='fanbibi.round.v1',dest='fanbibi.area.v1';
function app(options={}){
 const d=device({now:t,...options});d.load();d.go();return d;
}
function search(d,term='牛肉面',consent=true,place=area){
 d.field('#query').value=term;d.field('#searchArea').value=place;d.field('#searchAdd').checked=consent;
 d.tap('dishSearch');
}
const result=(requestAt=t,matches=[choice])=>({requestAt,kind:'search',matches,slot:1,running:false,
 status:['已搜索','已搜索'],at:[0,0],p:[null,null]});
const bill=(requestAt,p=[1890,1675])=>({requestAt,slot:1,running:false,status:['已核对','未核实'],
 at:p.map(x=>x==null?0:requestAt),p});
function finish(d,state=result()){
 d.tick(3600);assert.equal(d.window.onFanResult(state),true);d.window.onSearchAck(state.requestAt);
}
// Migrating from fixed-meal lookup keeps the recipe without running it on launch.
const old=JSON.stringify({area,shop,dish:'白切鸡饭',enabled:true,allowAdd:true});
const a=app({store:new Map([[fav,old]])});assert.equal(a.calls.length,0);
assert.match(a.get(),/今天想吃什么/);assert.doesNotMatch(a.get(),/截图|白切鸡饭|青禾/);
search(a);
assert.deepEqual(a.calls,[{kind:'search',query:'牛肉面',requestAt:t}]);
a.window.onPriceState({...result(),running:true});a.tap('dishSearch');a.window.onFanOpen();
assert.equal(a.calls.length,1);assert.match(a.get(),/停止搜索/);
a.window.onFanResult(result(t-1));a.window.onSearchAck(t-1);assert.equal(a.calls.length,1);
a.tick(4000);a.window.onFanResult(result());a.tap('dishPick:0');a.window.onSearchAck(t-1);
assert.equal(a.calls.length,1);
a.window.onSearchAck(t);a.window.onSearchAck(t);a.window.onFanResult(result());
assert.deepEqual(a.calls[1],{shop,dish,area,allowAdd:true,requestAt:t+4000});
assert.equal(a.calls.length,2);assert.doesNotMatch(a.get(),/白切鸡饭|更省/);
a.tick(4000);a.window.onFanResult(bill(t+4000));
assert.match(a.get(),/美团外卖更省/);assert.match(a.get(),/18\.90/);assert.match(a.get(),/16\.75/);
assert.match(a.get(),/2\.15/);assert.equal(a.store.get(fav),old);
assert.equal(a.store.has(round),false);assert.doesNotMatch(a.store.get(history),/青禾|allowAdd/);
assert.equal(JSON.parse(a.store.get(history)).length,1);
a.tap('onceAgain');assert.equal(a.calls.at(-1).allowAdd,false);
a.window.onFanResult(bill(t+8000,[null,1200]));assert.doesNotMatch(a.get(),/更省|18\.90/);
a.tap('searchHome');assert.doesNotMatch(a.get(),/牛肉面.*× 1|12\.00|id="searchAdd" checked/);
a.tick(3500);search(a,'黄焖鸡',false);
assert.deepEqual(a.calls[3],{kind:'search',query:'黄焖鸡',requestAt:t+11500});
a.window.onSearchAck(t);a.window.onFanResult(result(t));assert.match(a.get(),/正在搜两边/);
finish(a,result(t+11500,[[shop,'招牌黄焖鸡饭']]));
assert.equal(a.calls.length,4);assert.match(a.get(),/招牌黄焖鸡饭/);a.tap('dishPick:0');
assert.equal(a.calls[4].dish,'招牌黄焖鸡饭');assert.equal(a.calls[4].allowAdd,false);
a.tap('autoStop');a.tap('nav:2');a.tap('reuse:'+(t+4000));
assert.equal(a.calls.at(-1).dish,dish);assert.equal(a.calls.at(-1).allowAdd,false);
assert.doesNotMatch(a.get(),/常点的一餐/);assert.equal(a.store.get(fav),old);

const b=app();search(b);finish(b,result(t,[choice,other]));assert.equal(b.calls.length,1);
assert.match(b.get(),/选一份查实付价/);assert.match(b.get(),/北园店/);
b.tap('dishPick:1');assert.equal(b.calls[1].shop,other[0]);assert.equal(b.calls[1].allowAdd,true);
b.window.onFanResult(bill(b.calls[1].requestAt));b.tap('otherMatch');
assert.match(b.get(),/选一份查实付价/);assert.doesNotMatch(b.get(),/id="searchAdd" checked/);
b.tick(146000);b.tap('dishPick:0');assert.equal(b.calls.length,2);assert.match(b.get(),/重新搜索/);
b.tap('dishArea');b.field('#root').input({target:{id:'searchArea',value:'未填完的收货点'}});
b.tap('nav:0');assert.equal(b.run('findMeal.area'),area);
b.tap('dishArea');b.tap('clearArea');assert.equal(b.store.get(dest),'');assert.match(b.get(),/id="searchArea"/);
const cleaned=app({store:new Map([[fav,old],[dest,'']])});assert.match(cleaned.get(),/id="searchArea"/);
const c=app({allowed:false});search(c);assert.deepEqual(c.calls,['settings']);
c.allow();c.window.onFanReady();c.window.onFanReady();assert.equal(c.calls.length,2);
c.revoke();finish(c);assert.equal(c.calls.length,2);assert.match(c.get(),/请开启服务/);
const stop=app();search(stop);stop.tap('autoStop');finish(stop);
assert.deepEqual(stop.calls.slice(1),['cancel']);assert.equal(stop.store.has(round),false);
const timeout=app();search(timeout);timeout.tick(145000);assert.match(timeout.get(),/查询超时/);
const lost=app();search(lost);lost.window.onFanResult(result());lost.tick(5000);lost.window.onSearchAck(t);
assert.deepEqual(lost.calls.slice(1),['cancel']);assert.match(lost.get(),/未能确认/);
for(const matches of [[],[[shop,'鸡腿饭']],[[shop,'牛肉面<script>']],Array(9).fill(choice),[[shop,null]]]){
 const x=app();search(x);finish(x,{...result(t,matches),status:['未找到','<script>']});
 assert.match(x.get(),/暂未找到同店同款/);assert.doesNotMatch(x.get(),/<script>|更省/);
 assert.equal(x.calls.length,1);assert.equal(x.store.has(history),false);
}
const fail=app();search(fail);fail.window.onFanResult({...bill(0,[null,null]),status:['请先解锁','未查询']});
assert.match(fail.get(),/请先解锁/);assert.equal(fail.store.has(round),false);
const edit=app();search(edit);finish(edit,result(t,[choice,other]));
edit.field('#root').input({target:{id:'query',value:'黄焖鸡'}});
edit.tap('dishPick:1');assert.equal(edit.calls.length,1);assert.equal(edit.field('#searchAdd').checked,false);
const invalid=app();
for(const q of [' ','支付','登录','<script>','13800000000','牛肉面1234567'])search(invalid,q);
search(invalid,'面',false,'收货地址');assert.equal(invalid.calls.length,0);
invalid.field('#searchArea').value=area;
const keydown=invalid.field('#root').keydown;
keydown({key:'Enter',isComposing:true,target:{id:'query'}});assert.equal(invalid.calls.length,0);
keydown({key:'Enter',target:{id:'query'},preventDefault(){}});assert.equal(invalid.calls.length,1);

const first=app();search(first);
const rebuilt=app({now:t+3000,store:first.store,launched:false});
// The lightweight DOM stub does not parse HTML input values.
rebuilt.field('#query').value='牛肉面';rebuilt.visible(false);finish(rebuilt);
assert.equal(rebuilt.calls.length,0);rebuilt.visible(true);rebuilt.visible(true);
assert.equal(rebuilt.calls.length,1);assert.equal(rebuilt.calls[0].dish,dish);
const again=app({now:t+12000,store:first.store,launched:false});
again.window.onFanResult(bill(rebuilt.calls[0].requestAt));assert.match(again.get(),/美团外卖更省/);
assert.equal(again.store.has(round),false);assert.equal(again.calls.length,0);
const away=app();search(away);away.visible(false);finish(away);away.tick(6000);away.visible(true);
assert.equal(away.calls.length,1);assert.doesNotMatch(away.get(),/id="searchAdd" checked/);
console.log('Search, one-off quotes, new dishes, permissions, consent, cancellation, matching, history, focus and recovery tests passed.');
