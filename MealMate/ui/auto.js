// Only a locally saved, explicitly enabled meal is eligible for launch-time lookup.
const autoKey='fanbibi.autoprice.v1';
const nativeAuto=!!(api&&typeof api.start==='function'&&typeof api.isReady==='function');
let home=true,prefs=null,configuring=false,busy=false,requestAt=0,lastAuto=null,autoError='';
const clean=(s,min,max)=>typeof s==='string'&&s.trim().length>=min&&s.length<=max&&!/[\x00-\x1f\x7f]/.test(s);
function validPrefs(p){
 return p&&clean(p.shop,3,40)&&clean(p.dish,2,50)&&clean(p.area,3,20)&&!/\d{7}/.test(p.area)
   &&typeof p.allowAdd==='boolean'&&typeof p.enabled==='boolean';
}
try{
 const v=JSON.parse(localStorage.getItem(autoKey)||'null');
 if(validPrefs(v))prefs=v;
}catch{}
let draftPrefs=prefs?{...prefs}:{shop:'',dish:'',area:'',enabled:true,allowAdd:false};
function ready(){try{return nativeAuto&&api.isReady()===true}catch{return false}}
function putPrefs(v){
 try{if(v)localStorage.setItem(autoKey,JSON.stringify(v));else localStorage.removeItem(autoKey)}
 catch{toast('设置保存失败，请检查本地存储。');return false}
 prefs=v;return true;
}
function saveMeal(){
 const v={shop:$('#branch').value.trim(),dish:$('#food').value.trim(),area:$('#area').value.trim(),
  enabled:$('#autoOn').checked,allowAdd:$('#autoAdd').checked};
 if(!validPrefs(v)){
   $('#autoWarn').textContent='请填写完整店名、单品和至少三个字的收货点短语，不要填电话或详细地址。';return;
 }
 if(!putPrefs(v))return;
 draftPrefs={...v};configuring=false;lastAuto=null;requestAt=0;autoError='';
 if(ready()&&v.enabled)startPrice();else render();
}
function editMeal(record){
 draftPrefs=prefs?{...prefs}:{shop:'',dish:'',area:'',enabled:true,allowAdd:false};
 if(record){draftPrefs.shop=record.shop;draftPrefs.dish=record.dish;draftPrefs.allowAdd=false}
 home=true;tab=0;configuring=true;showForm=false;render();
}
function setupCard(ok) {
 const p=draftPrefs;
 function field(id,title,value,eg,max){
  return '<label class="configfield">'+title+'<input autocomplete="off" maxlength="'+max+'" id="'+id+'" value="'+h(value)+'" placeholder="'+h(eg)+'"></label>';
 }
 return '<section class="sheet setup"><div class="row"><h2>常点的一餐</h2>'+(prefs?btn('autoBack','取消','linkbtn'):'')+
 '</div><p class="intro">首次设置一次。支持两边名称一致、无需选规格的单品，固定一份、即时配送。</p>'+
 field('branch','门店全称，含分店名',p.shop,'例如 一碗小满（南园店）',40)+
 field('food','餐品全名',p.dish,'例如 照烧鸡腿饭',50)+
 field('area','两个平台都能看到的收货点短语',p.area,'例如 青禾大厦东门，勿填电话和门牌',20)+
 '<label class="check"><input type="checkbox" id="autoOn" '+(p.enabled?'checked':'')+'><span><b>打开饭比比时自动查价</b><br>手机会在前台依次打开淘宝闪购、美团外卖。可随时停止。</span></label>'+
 '<label class="check"><input type="checkbox" id="autoAdd" '+(p.allowAdd?'checked':'')+'><span><b>允许空购物车时选入一份</b><br>仅限上面的同名单品，可能留在购物车。不勾选时只查已有同款购物车。</span></label>'+
 '<p class="smallprint">需要系统无障碍权限来读取可见控件和执行固定步骤。仅在本机保存设置。不会提交订单、买券或支付。</p><p id="autoWarn" role="alert"></p>'+
 btn('autoSave',ok&&p.enabled?'保存并查价':'保存这份餐','primary wide')+
 (prefs?btn('forget','删除自动查价设置','linkbtn wide'):'')+'</section>';
}
function autoHome(){
 const ok=ready();
 const latest=lastAuto,getting=busy;
 const live=latest&&latest.p.map((v,i)=>Number.isInteger(v)&&v>=0&&v<1000000&&Number.isSafeInteger(latest.at[i])&&latest.at[i]>=requestAt&&latest.at[i]<=Date.now()+2000&&Date.now()-latest.at[i]<120000?v:null);
 const complete=!getting&&live&&live.every(n=>n!=null)&&Math.abs(latest.at[0]-latest.at[1])<=90000;
 const w=complete?winner({p:live,fee:[0,0]}):-1;
 let title='打开就比价',sub='同一家店 · 同一份餐',large='',tag='淘宝闪购 × 美团外卖';
 if(prefs&&!configuring){
   title=!nativeAuto?'请使用安卓版':!ok?'等待开启服务':!prefs.enabled?'自动查价已暂停':'准备查价';
   sub='按两边当前结算页应付金额比较';
   if(getting){title='正在查价';sub='查完自动返回，随时可以停止';tag='正在查询 · '+platforms[latest.slot===1?1:0]}
   else if(latest){
    tag='本次查询 · '+time(requestAt);
    title=complete?(w<0?'两边同价':platforms[w]+'更省'):'暂时无法比价';
    if(complete){large='<div class="bigprice"><small>¥</small>'+price(Math.min(...live))+'</div>';
      sub=w<0?'可以按送达时间选':'比'+short[1-w]+'少花 <strong>'+price(Math.abs(live[0]-live[1]))+'</strong> 元'}
    else sub='缺少两边同期实付，不推荐平台';
   }
 }
 const head='<section class="receipt"><div class="head autohead">'+art('mascot')+'<div class="heroText"><span class="tag">'+icon('compare',14)+tag+'</span><h1>'+title+'</h1>'+large+'<div class="saving">'+sub+'</div></div></div>';
 let body='';
 if(prefs&&!configuring){
   body+='<div class="storeline"><span class="storeicon">'+art('store')+'</span><div class="grow"><h3>'+h(prefs.shop)+'</h3><div class="minor">'+h(prefs.dish)+' × 1 · 即时配送</div></div>'+(!getting?btn('autoEdit','修改','linkbtn'):'')+'</div><div class="tear"></div>';
   body+=platforms.map((name,i)=>{
    const known=live&&live[i]!=null;
    const message=latest?(known?'结算页 · '+time(latest.at[i]).split(' ').pop():(latest.p[i]!=null?'已过期，请重查':latest.status[i]||'未读到报价')):'等待查询';
    return '<div class="pricerow '+(i===w?'win':'')+'">'+mark(i)+'<div class="grow"><b>'+name+'</b><div class="minor">'+h(message)+'</div></div><strong>'+(known?cash(live[i]):'—')+'</strong></div>';
   }).join('');
   if(autoError)body+='<p class="warning">'+h(autoError)+'</p>';
   if(getting)body+=btn('autoStop','停止查价','light wide');
   else if(!nativeAuto)body+='<p class="smallprint">浏览器不能操作外卖 App。请在安卓手机安装后使用。</p>';
   else if(!ok)body+='<p class="smallprint">在系统无障碍设置中开启饭比比。服务只在查价任务中读取和操作两个平台的界面。</p>'+btn('autoSettings','前往系统设置','primary wide');
   else {
    if(complete&&w>=0)body+=btn('open:'+w,'打开'+platforms[w]+'核对 '+icon('go',18),'primary wide');
    else if(complete)body+='<div class="two">'+platforms.map((name,i)=>btn('open:'+i,'打开'+name,'light launch')).join('')+'</div>';
    body+=btn('autoRun',latest?'重新查价':'立即查价',complete?'light wide':'primary wide');
    body+='<div class="row"><span class="minor">'+(prefs.allowAdd?'空车可选入一份':'仅查已有同款购物车')+'</span>'+btn('autoToggle',prefs.enabled?'暂停自动查价':'启用自动查价','linkbtn')+'</div>';
    if(complete)body+='<p class="smallprint">仅比较当前已选优惠，报价约两分钟后过期。付款前请复核地址、商品和金额。</p>';
   }
 }else body='<div class="pairline">'+mark(0)+'淘宝闪购 '+icon('compare',17)+mark(1)+'美团外卖</div>';
 return '<div class="autoWrap">'+head+'<div class="bill">'+body+'</div></section>'+
 ((!prefs||configuring)?setupCard(ok):'')+(!getting?'<div class="manualPath">'+btn('new','其他方式比价','linkbtn')+'</div>':'')+'</div>';
}
function startPrice(){
 if(busy||!prefs||!ready())return;
 tab=0;home=true;showForm=false;configuring=false;autoError='';
 busy=true;requestAt=Date.now();
 lastAuto={slot:0,p:[null,null],at:[0,0],status:['正在打开','等待查询']};render();
 const id=requestAt;
 try{api.start(JSON.stringify({shop:prefs.shop,dish:prefs.dish,area:prefs.area,allowAdd:prefs.allowAdd}))}
 catch{busy=false;lastAuto=null;autoError='启动失败，请检查服务状态。';render();return}
 setTimeout(()=>{if(busy&&requestAt===id){api.cancel();busy=false;lastAuto=null;autoError='查询超时，请重新打开。';render()}},145000);
}
window.onPriceState=s=>{
 if(!prefs||!busy||!requestAt||!s||![s.p,s.at,s.status].every(a=>Array.isArray(a)&&a.length===2))return;
 lastAuto={slot:s.slot,p:s.p.slice(),at:s.at.slice(),status:s.status.slice()};
 busy=s.running===true;
 const [a,b]=s.at;
 if(!busy&&s.p.every(v=>Number.isInteger(v)&&v>=0&&v<1000000)
     &&s.at.every(t=>Number.isSafeInteger(t)&&t>=requestAt&&t<=Date.now()+2000&&Date.now()-t<120000)&&Math.abs(a-b)<=90000){
  const row={t:Math.max(a,b),shop:prefs.shop,dish:prefs.dish,p:s.p.slice(),fee:[0,0],automatic:true};
  records=[row,...records.filter(x=>x.t!==row.t)].slice(0,120);save();
 }
 tab=0;home=true;showForm=configuring=false;render(false);
};
window.onFanReady=()=>{if(prefs&&!configuring&&home&&!tab&&!busy)render(false)};
window.onFanOpen=()=>{
 if(!nativeAuto||busy||sheet.open||configuring||!prefs)return;
 home=true;showForm=false;tab=0;
 if(prefs.enabled&&ready())startPrice();else render();
};
function autoClick(action,id){
 if(busy&&action!=='autoStop')return true;
 switch(action){
  case 'autoSettings':api.settings();break;
  case 'autoToggle':if(putPrefs({...prefs,enabled:!prefs.enabled}))render(false);break;
  case 'autoEdit':editMeal();break;
  case 'autoChoose':editMeal(records.find(x=>x.t===Number(id)));break;
  case 'autoBack':configuring=false;render();break;
  case 'autoSave':saveMeal();break;
  case 'autoRun':startPrice();break;
  case 'autoStop':busy=false;lastAuto=null;requestAt=0;autoError='本次已停止。';api.cancel();render();break;
  case 'forget':modal('删除常查设置？','<p>将清除这份餐和收货点短语，停止以后自动查价。已有比价记录可在记录页单独清除。</p>'+btn('autoForget','确认删除','danger wide'));break;
  case 'autoForget':if(putPrefs(null)){sheet.close();lastAuto=null;requestAt=0;editMeal()}break;
  default:return false;
 }
 return true;
}
setInterval(()=>{if(home&&lastAuto&&!busy&&!tab&&!configuring&&!sheet.open)render(false)},15000);
