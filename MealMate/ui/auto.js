// A launcher lookup requires a favourite explicitly enabled in search mode.
const autoKey='fanbibi.autoprice.v1';
const inflightKey='fanbibi.inflight.v1',quoteLife=120000,maxGap=90000,runLimit=145000;
const nativeAuto=!!(api&&typeof api.start==='function'&&typeof api.isReady==='function');
let home=true,prefs=null,configuring=false,busy=false,requestAt=0,lastAuto=null,autoError='';
let runTimer,expiryTimer,awaitingPermission=0;
const clean=(s,min,max)=>typeof s==='string'&&s.trim().length>=min&&s.length<=max&&!/[\x00-\x1f\x7f-\x9f\u200b-\u200f\u2028-\u202e\ufeff]/.test(s);
function validPrefs(p){
 return p&&clean(p.shop,3,40)&&clean(p.dish,2,50)&&clean(p.area,3,20)&&!/[0-9０-９]{7}/.test(p.area)
   &&!/^(送至|配送地址|收货地址|收餐地址|收货信息|配送至|送到|送达地址)/.test(p.area.trim())
   &&typeof p.allowAdd==='boolean'&&typeof p.enabled==='boolean';
}
try{
 const v=JSON.parse(localStorage.getItem(autoKey)||'null');
 if(validPrefs(v))prefs={...v,enabled:v.enabled&&v.launchOptIn===true};
}catch{}
let draftPrefs=prefs?{...prefs}:{shop:'',dish:'',area:'',enabled:true,allowAdd:false};
function ready(){try{return nativeAuto&&api.isReady()===true}catch{return false}}
function inflight(){try{return Number(localStorage.getItem(inflightKey))}catch{return 0}}
function clearRun(){
 clearTimeout(runTimer);
 try{localStorage.removeItem(inflightKey);localStorage.removeItem(contextKey)}catch{}
 busy=false;awaitingPermission=0;
}
function resetQuote(message=''){
 clearRun();clearTimeout(expiryTimer);
 lastAuto=null;requestAt=0;autoError=message;
}
function putPrefs(v){
 if(v)v={...v,launchOptIn:true};
 try{if(v)localStorage.setItem(autoKey,JSON.stringify(v));else localStorage.removeItem(autoKey)}
 catch{toast('设置保存失败，请检查本地存储。');return false}
 resetQuote();prefs=v;return true;
}
function saveMeal(){
 const v={shop:$('#branch').value.trim(),dish:$('#food').value.trim(),area:$('#area').value.trim(),
  enabled:$('#autoOn').checked,allowAdd:$('#autoAdd').checked};
 if(!validPrefs(v)){
   $('#autoWarn').textContent='请填完整店名、单品名和至少三个字的收货点名称。只写地点，不要带“收货地址”、电话或门牌。';return;
 }
 if(!putPrefs(v))return;
 draftPrefs={...v};configuring=false;browsing=false;oneMeal=null;
 if(ready()&&v.enabled)startPrice();else render();
}
function editMeal(record){
 browsing=false;oneMeal=null;resetQuote();
 draftPrefs=prefs?{...prefs}:{shop:'',dish:'',area:findMeal.area,enabled:false,allowAdd:false};
 if(record){draftPrefs.shop=record.shop;draftPrefs.dish=record.dish;draftPrefs.allowAdd=false}
 home=true;tab=0;configuring=true;showForm=false;render();
}
function setupCard(ok) {
 const p=draftPrefs;
 function field(id,title,value,eg,max){
  return '<label class="configfield">'+title+'<input autocomplete="off" maxlength="'+max+'" id="'+id+'" value="'+h(value)+'" placeholder="'+h(eg)+'"></label>';
 }
 return '<section class="sheet setup"><div class="row"><h2>常点的一餐</h2>'+btn('autoBack','取消','linkbtn')+
 '</div><p class="intro">两边先登录，选好同一收货地址。启用开屏查价后，每次打开都查这家店的一份单品，按即时配送比较。暂只支持两边同名、无需选规格的餐品。</p>'+
 field('branch','门店全称，含分店名',p.shop,'例如 一碗小满（南园店）',40)+
 field('food','餐品全名',p.dish,'例如 照烧鸡腿饭',50)+
 field('area','两个平台都能看到的收货点短语',p.area,'例如 青禾大厦东门，勿填电话和门牌',20)+
 '<label class="check"><input type="checkbox" id="autoOn" '+(p.enabled?'checked':'')+'><span><b>打开饭比比时自动查价</b><br>手机会在前台依次打开淘宝闪购、美团外卖。可随时停止。</span></label>'+
 '<label class="check"><input type="checkbox" id="autoAdd" '+(p.allowAdd?'checked':'')+'><span><b>允许空购物车时自动选入一份</b><br>想省去手动加购，请勾选此项。选入的餐品可能留在购物车。不勾选时只查已有同款购物车。</span></label>'+
 '<p class="smallprint">需要系统无障碍权限来读取可见控件和执行固定步骤。仅在本机保存设置。不会提交订单、买券或支付。</p><p id="autoWarn" role="alert"></p>'+
 btn('autoSave',ok&&p.enabled?'保存并查价':'保存这份餐','primary wide')+
 (prefs?btn('forget','删除自动查价设置','linkbtn wide'):'')+'</section>';
}
function quoteState(latest,now=Date.now()){
 const live=latest&&latest.p.map((v,i)=>{
   const t=latest.at[i];
   return Number.isInteger(v)&&v>=0&&v<1000000&&Number.isSafeInteger(t)&&t>=requestAt
     &&t<=now+2000&&now-t<quoteLife?v:null;
 });
 const pair=!!live&&live.every(n=>n!=null);
 return {live,pair,complete:!busy&&pair&&Math.abs(latest.at[0]-latest.at[1])<=maxGap};
}
function autoHome(){
 if(browsing&&!configuring)return searchHome();
 const meal=oneMeal||prefs;
 const ok=ready();
 const latest=lastAuto,getting=busy;
 const {live,pair,complete}=quoteState(latest);
 const w=complete?winner({p:live,fee:[0,0]}):-1;
 let title='打开就比价',sub='同一家店 · 同一份餐',large='',tag='淘宝闪购 × 美团外卖';
 if(meal&&!configuring){
   title=!nativeAuto?'请使用安卓版':!ok?'等待开启服务':!meal.enabled&&!oneMeal?'自动查价已暂停':'准备查价';
   sub='按两边当前结算页应付金额比较';
   if(getting){title='正在查价';sub='查完自动返回，随时可以停止';tag='正在查询 · '+platforms[latest.slot===1?1:0]}
   else if(latest){
    tag='本次查询 · '+time(requestAt);
    title=complete?(w<0?'两边同价':platforms[w]+'更省'):'暂时无法比价';
    if(complete){large='<div class="bigprice"><small>¥</small>'+price(Math.min(...live))+'</div>';
      sub=w<0?'可以按送达时间选':'比'+short[1-w]+'少花 <strong>'+price(Math.abs(live[0]-live[1]))+'</strong> 元'}
    else sub=pair?'两次报价相隔超过 90 秒，请重新查价':'缺少两边同期实付，不推荐平台';
   }
 }
 const head='<section class="receipt"><div class="head autohead">'+art('mascot')+'<div class="heroText"><span class="tag">'+icon('compare',14)+tag+'</span><h1>'+title+'</h1>'+large+'<div class="saving">'+sub+'</div></div></div>';
 let body='';
 if(meal&&!configuring){
   body+='<div class="storeline"><span class="storeicon">'+art('store')+'</span><div class="grow"><h3>'+h(meal.shop)+'</h3><div class="minor">'+h(meal.dish)+' × 1 · 即时配送</div></div>'+(!getting&&!oneMeal?btn('autoEdit','修改','linkbtn'):'')+'</div><div class="tear"></div>';
   body+=platforms.map((name,i)=>{
    const known=live&&live[i]!=null;
    const message=latest?(known?'结算页 · '+time(latest.at[i]).split(' ').pop():(latest.p[i]!=null?'已过期，请重查':latest.status[i]||'未读到报价')):'等待查询';
    return '<div class="pricerow '+(i===w?'win':'')+'">'+mark(i)+'<div class="grow"><b>'+name+'</b><div class="minor">'+h(message)+'</div></div><strong>'+(known?cash(live[i]):'—')+'</strong></div>';
   }).join('');
   if(autoError)body+='<p class="warning">'+h(autoError)+'</p>';
   if(getting)body+=btn('autoStop','停止查价','light wide');
   else if(!nativeAuto)body+='<p class="smallprint">浏览器不能操作外卖 App。请在安卓手机安装后使用。</p>';
   else if(!ok)body+='<p class="smallprint">在系统无障碍设置中开启饭比比。服务只在查价期间操作两个平台。'+(meal.enabled?'开启后返回这里，自动开始查价。':'')+'</p>'+btn('autoSettings','前往系统设置','primary wide');
   else {
    if(complete&&w>=0)body+=btn('open:'+w,'打开'+platforms[w]+'核对 '+icon('go',18),'primary wide');
    else if(complete)body+='<div class="two">'+platforms.map((name,i)=>btn('open:'+i,'打开'+name,'light launch')).join('')+'</div>';
    body+=btn(oneMeal?'onceAgain':'autoRun',oneMeal?'重查已有购物车':latest?'重新查价':'立即查价',complete?'light wide':'primary wide');
    if(oneMeal&&oneMeal.allowAdd)body+='<p class="smallprint">刚才加入的餐品可能留在购物车。重查时不会再加购。</p>';
    if(!oneMeal)body+='<div class="row"><span class="minor">'+(meal.allowAdd?'空车可选入一份':'仅查已有同款购物车')+'</span>'+btn('autoToggle',meal.enabled?'暂停自动查价':'启用自动查价','linkbtn')+'</div>';
    if(complete)body+='<p class="smallprint">仅比较当前已选优惠，报价约两分钟后过期。付款前请复核地址、商品和金额。</p>';
   }
   if(!getting){
     if(oneMeal&&findMeal.results?.length>1)body+=btn('otherMatch','看其他匹配','light wide');
     body+=btn('searchHome','换一道菜','linkbtn wide');
   }
 }else body='<div class="pairline">'+mark(0)+'淘宝闪购 '+icon('compare',17)+mark(1)+'美团外卖</div>';
 return '<div class="autoWrap">'+head+'<div class="bill">'+body+'</div></section>'+
 ((!meal||configuring)?setupCard(ok):'')+'</div>';
}
function scheduleExpiry(){
 clearTimeout(expiryTimer);
 if(busy||!lastAuto)return;
 const now=Date.now();
 const due=lastAuto.at.map(t=>t+quoteLife-now).filter(ms=>ms>0&&ms<=quoteLife+2000);
 if(due.length)expiryTimer=setTimeout(()=>{
   refreshAuto();scheduleExpiry();
 },Math.min(...due));
}
function refreshAuto(){
 if(home&&lastAuto&&!busy&&!tab&&!configuring)render(false);
}
function stopPrice(message){
 if(browsing){invalidatePicks();findMeal.allowAdd=false;findMeal.error=message}
 resetQuote(message);
 try{api.cancel()}catch{autoError='无法确认已停止。请点手机顶部的停止条。'}
 render();
}
function startPrice(temporary=null){
 const meal=temporary||prefs;
 if(busy||!meal)return;
 browsing=false;oneMeal=temporary;
 tab=0;home=true;showForm=false;configuring=false;pendingPick=waitingForSearch=0;
 if(!ready()){resetQuote();render();return}
 runNative({shop:meal.shop,dish:meal.dish,area:meal.area,allowAdd:meal.allowAdd});
}
function runNative(payload){
 resetQuote();
 busy=true;requestAt=Math.max(Date.now(),lastRound+1);lastRound=requestAt;
 const id=requestAt;
 if(!browsing)lastAuto={slot:0,p:[null,null],at:[0,0],status:['正在打开','等待查询']};
 render();
 try{
   // Only an outstanding round can be resumed. Never persist platform result lists.
   if(browsing||oneMeal){
     const ctx={id,query:findMeal.query,allowAdd:browsing?findMeal.allowAdd:oneMeal.allowAdd};
     if(oneMeal){ctx.shop=oneMeal.shop;ctx.dish=oneMeal.dish}
     localStorage.setItem(contextKey,JSON.stringify(ctx));
   }
   localStorage.setItem(inflightKey,String(id));
   runTimer=setTimeout(()=>{if(busy&&requestAt===id)stopPrice('查询超时，请重新查价。')},runLimit);
   api.start(JSON.stringify({...payload,requestAt:id}));
 }catch{resetQuote('启动失败，请检查本地存储和查价服务。');findMeal.error=autoError;render()}
}
function stateShape(s){
 return s&&typeof s.running==='boolean'&&[s.p,s.at,s.status].every(a=>Array.isArray(a)&&a.length===2);
}
window.onPriceState=s=>{
 if(!busy||!requestAt||!stateShape(s))return;
 if(s.requestAt!=null&&s.requestAt!==0&&s.requestAt!==requestAt)return;
 if(browsing){
   if(s.requestAt!==0&&(s.kind!=='search'||s.requestAt!==requestAt))return;
   if(!pendingAck)receiveSearch(s);
   return;
 }
 const meal=oneMeal||prefs;
 if(!meal||s.kind==='search')return;
 lastAuto={slot:s.slot,p:s.p.slice(),at:s.at.slice(),status:s.status.slice()};
 if(!s.running){
   clearRun();
   if(quoteState(lastAuto).complete){
     const row={t:Math.max(...s.at),shop:meal.shop,dish:meal.dish,p:s.p.slice(),fee:[0,0],automatic:true,fromSearch:!!oneMeal};
     records=[row,...records.filter(x=>x.t!==row.t)].slice(0,120);save();
   }
   scheduleExpiry();
 }
 tab=0;home=true;showForm=configuring=false;render(false);
};
// Native retains the final state until this handler acknowledges it. A replay from an
// earlier or cancelled round must never overwrite or clear a newer in-flight query.
window.onFanResult=s=>{
 if(!nativeAuto||!stateShape(s)||s.running)return true;
 const id=s.requestAt;
 if(!Number.isSafeInteger(id)||id<0)return true;
 if(!id){
   if(!busy||s.p.some(v=>v!=null))return true; // synchronous startup failure only
 }else{
   if(busy?id!==requestAt:id!==inflight())return true;
   const age=Date.now()-id;
   if(age>=runLimit||age< -2000){
     resetQuote('本次查询已过期，请重新查价。');findMeal.error=autoError;render(false);return true;
   }
   if(!busy){
     let ctx;
     try{ctx=JSON.parse(localStorage.getItem(contextKey)||'null')}catch{return true}
     if(ctx){
       if(ctx.id!==id||!validQuery(ctx.query)||!validArea(findMeal.area))return true;
       findMeal.query=ctx.query;findMeal.allowAdd=ctx.allowAdd===true;
       browsing=!ctx.shop;
       if(browsing!==(s.kind==='search'))return true;
       if(!browsing){
         const temp={shop:ctx.shop,dish:ctx.dish,area:findMeal.area,enabled:false,allowAdd:findMeal.allowAdd};
         if(!validPrefs(temp))return true;
         oneMeal=temp;findMeal.allowAdd=false;
       }
     }else{
       if(!prefs||s.kind==='search')return true;
       browsing=false;oneMeal=null;
     }
     requestAt=lastRound=id;busy=true;
   }
 }
 window.onPriceState(s);
 return true;
};
window.onFanReady=()=>{
 if(configuring||!home||tab||busy||sheet.open)return;
 if(browsing){
   if(waitingForSearch>Date.now()&&ready())beginSearch();
   else if(!document.hidden){render(false);resumePick()}
   return;
 }
 if(!prefs&&!oneMeal)return;
 // A general resume after a quote, a share or an external link must not trigger a run.
 if(!ready()&&lastAuto)resetQuote();
 if(awaitingPermission>Date.now()&&prefs?.enabled&&!oneMeal&&ready())startPrice();
 else render(false);
};
window.onFanOpen=()=>{
 if(!nativeAuto||busy||sheet.open||configuring)return;
 if(prefs?.enabled)startPrice();else if(!browsing||tab||!home||findMeal.results)showSearch(true);
};
function autoClick(action,id){
 if(busy&&action!=='autoStop')return true;
 awaitingPermission=0;
 if(searchAction(action,id))return true;
 switch(action){
  case 'autoSettings':
   if(prefs?.enabled&&!oneMeal)awaitingPermission=Date.now()+runLimit;
   try{api.settings()}catch{awaitingPermission=0;toast('请在系统无障碍设置中找到饭比比。')}
   break;
  case 'autoToggle':if(putPrefs({...prefs,enabled:!prefs.enabled}))render(false);break;
  case 'autoEdit':editMeal();break;
  case 'autoChoose':editMeal(records.find(x=>x.t===Number(id)));break;
  case 'autoBack':configuring=false;if(prefs)render();else showSearch(true);break;
  case 'autoSave':saveMeal();break;
  case 'autoRun':startPrice();break;
  case 'autoStop':stopPrice('本次已停止。');break;
  case 'open':
   if(!home)return false;
   if(!quoteState(lastAuto).complete){render(false);toast('报价已过期，请重新查价。');break}
   return false;
  case 'forget':modal('删除常查设置？','<p>将清除这份餐和收货点短语，停止以后自动查价。已有比价记录可在记录页单独清除。</p>'+btn('autoForget','确认删除','danger wide'));break;
  case 'autoForget':if(putPrefs(null)){sheet.close();showSearch(true)}break;
  default:return false;
 }
 return true;
}
