'use strict';
const $=s=>document.querySelector(s);
const root=$('#root'), sheet=$('#sheet'), api=window.FanAndroid;
const icons={
help:'<circle cx="12" cy="12" r="9"/><path d="M9 9a3 3 0 1 1 4.4 2.6c-1 .5-1.4 1.1-1.4 2M12 17h.01"/>',
compare:'<path d="M3 8h17l-5-5M21 16H4l5 5"/>',
heart:'<path d="M12 21 4 13C-3 6 6-1 12 6c6-7 15 0 8 7Z"/>',
clock:'<path d="M3 10a9 9 0 1 1 1 7M3 4v6h6M12 7v5l4 2"/>',
plus:'<path d="M5 12h14M12 5v14"/>',x:'<path d="m6 6 12 12M6 18 18 6"/>',
scan:'<path d="M3 8V5q0-2 2-2h3M16 3h3q2 0 2 2v3M21 16v3q0 2-2 2h-3M8 21H5q-2 0-2-2v-3M2 12h20M7 8h10M7 16h6"/>',
down:'<path d="m6 9 6 6 6-6"/>',back:'<path d="m15 5-7 7 7 7"/>',go:'<path d="M4 12h16m-7-7 7 7-7 7"/>',
check:'<path d="m5 12 4 4L19 6"/>',note:'<path d="M6 3h12v18l-3-2-3 2-3-2-3 2ZM9 8h6M9 12h4"/>',
copy:'<rect x="8" y="8" width="12" height="13" rx="2"/><path d="M16 5V3H4v12h1"/>',
pic:'<rect x="3" y="4" width="18" height="16" rx="3"/><circle cx="9" cy="10" r="2"/><path d="m7 20 8-8 6 6"/>',
shield:'<path d="M12 2 3 6v5q0 7 9 11 9-4 9-11V6Z"/><path d="m8 12 3 3 5-6"/>',
bin:'<path d="M3 6h18M6 6l1 15h10l1-15M9 6V3h6v3M10 10v7M14 10v7"/>'
};
const icon=(id,size=20)=>'<svg class="ico" aria-hidden="true" width="'+size+'" height="'+size+'" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.9" stroke-linecap="round" stroke-linejoin="round">'+icons[id]+'</svg>';
const art=id=>'<svg aria-hidden="true" viewBox="0 0 '+({mascot:'205 196',bowl:'46 46',store:'48 48'})[id]+'" class="'+id+'"><use href="#'+id+'" width="100%" height="100%"/></svg>';
const h=x=>String(x??'').replace(/[&<>"']/g,c=>({'&':'&amp;','<':'&lt;','>':'&gt;','"':'&quot;',"'":'&#39;'}[c]));
const btn=(action,label,cls='',attrs='')=>'<button type="button" class="'+cls+'" data-do="'+action+'" '+attrs+'>'+label+'</button>';
const price=n=>(n/100).toFixed(2);
const cash=n=>'¥'+price(n);
const parseMoney=str=>{const m=/^(\d{1,4})(?:[.．](\d{1,2}))?$/.exec(str.trim());return m?Number(m[1])*100+Number((m[2]||'').padEnd(2,'0')):null};
const platforms=['淘宝闪购','美团外卖'], short=['淘宝','美团'];
const mark=i=>'<span class="platform p'+i+'" aria-hidden="true">'+(i===0?'淘':'美')+'</span>';
const demo={shop:'一碗小满（南园店）',dish:'照烧鸡腿饭 · 标准份 × 1',p:[2250,1790],fee:[0,0],demo:true};
const time=t=>{const d=new Date(t),two=n=>String(n).padStart(2,'0');return (d.getFullYear()===new Date().getFullYear()?'':d.getFullYear()+'/')+(d.getMonth()+1)+'月'+d.getDate()+'日 '+two(d.getHours())+':'+two(d.getMinutes())};
const total=r=>r.p.map((v,i)=>v+r.fee[i]);
const winner=r=>{const [a,b]=total(r);return a===b?-1:a<b?0:1};
const blank=()=>({shop:'',dish:'',p:['',''],fee:['',''],info:[null,null],confirm:false,more:false,notice:'',editId:null});
const key='fanbibi.local.v1';
let records=[],persistent=true,tab=0,showForm=false,d=blank(),current,sessionId=null,toastId;
try{
 const data=JSON.parse(localStorage.getItem(key)||'[]');
 if(Array.isArray(data))records=data.filter(x=>x&&Number.isSafeInteger(x.t)&&x.t>0&&typeof x.shop==='string'&&typeof x.dish==='string'&&[x.p,x.fee].every(a=>Array.isArray(a)&&a.length===2&&a.every(v=>Number.isInteger(v)&&v>=0&&v<1000000))).slice(0,120);
}catch{persistent=false}
current=records[0]||demo;
function save(){try{localStorage.setItem(key,JSON.stringify(records));persistent=true}catch{persistent=false;toast('本地存储不可用，本次结果仅在当前页面保留')}}
function toast(msg){const t=$('#toast');t.textContent=String(msg);t.className='on';clearTimeout(toastId);toastId=setTimeout(()=>t.className='',3400)}
window.nativeNotice=toast;
/*AUTO*/
function nav(){
 return '<nav>'+['比价','常点','记录'].map((v,i)=>btn('nav:'+i,icon(['compare','heart','clock'][i],22)+v,i===tab?'active':'',i===tab?'aria-current="page"':'')).join('')+'</nav>';
}
function receipt(r){
 const cost=total(r),w=winner(r),delta=Math.abs(cost[0]-cost[1]),fresh=r.t===sessionId&&Date.now()-r.t<600000;
 const tag=r.demo?'示例比价':(fresh?'本次比价':'历史比价')+' · '+time(r.t);
 const title=w<0?'两边同价':(fresh||r.demo?platforms[w]+'更省':short[w]+'当时更省');
 const head='<section class="receipt"><div class="head">'+art('mascot')+'<div class="heroText"><span class="tag">'+icon(r.demo?'note':'clock',14)+tag+'</span><h1>'+title+'</h1><div class="bigprice"><small>¥</small>'+price(Math.min(...cost))+'</div><div class="saving">'+(w<0?'可以按送达时间选':'比'+short[1-w]+'少花 <strong>'+price(delta)+'</strong> 元')+'</div></div></div>';
 const info='<div class="storeline"><span class="storeicon">'+art('store')+'</span><div><h3>'+h(r.shop||'这份外卖')+'</h3><div class="minor">'+h(r.dish||'同一份餐 · 同一收货地')+'</div></div></div>';
 const rows=platforms.map((name,i)=>'<div class="pricerow '+(i===w?'win':'')+'">'+mark(i)+'<b>'+name+'</b>'+(i===w?'<span class="winlabel">更省</span>':'')+'<strong>'+cash(cost[i])+'</strong></div>').join('');
 const lines=r.demo?[['餐品',2800,2800],['打包费',200,200],['配送费',250,190],['满减和用券',-1000,-1400],['结算实付',...r.p]]:[['结算实付',...r.p],['额外买券',...r.fee],['本单总花费',...cost]];
 const table='<table><thead><tr><th>费用</th><th>淘宝闪购</th><th>美团外卖</th></tr></thead><tbody>'+lines.map(([title,...vals])=>'<tr><td>'+title+'</td>'+vals.map(n=>'<td>'+(n<0?'−':'')+cash(Math.abs(n))+'</td>').join('')+'</tr>').join('')+'</tbody></table>';
 const fees='<details class="breakdown"><summary><span>'+icon('note',16)+(r.demo?'已含打包费、配送费和优惠':r.fee.some(Boolean)?'已计入额外买券的费用':'按两边结算实付比较')+'</span><b>明细 '+icon('down',15)+'</b></summary>'+table+'<p>'+(r.demo?'美团多优惠 4 元，配送费再少 0.60 元。示例价格仅用于体验。':'实付金额已计入平台优惠与配送等费用。另买券的花费只加一次。')+'</p></details>';
 let actions='';
 if(r.automatic)actions='<div class="actions">'+btn('reuse:'+r.t,'重新自动查价','primary')+'</div><p class="small">这是当时的结算价。重新查价会读取两边的新报价。</p>';
 else if(!r.demo)actions='<div class="actions">'+(api&&fresh&&w>=0?btn('open:'+w,'打开'+platforms[w]+icon('go',18),'primary'):'')+btn('reuse:'+r.t,'再比这单','light')+btn('edit:'+r.t,'更正金额','linkbtn')+'</div><p class="small">记录时间为确认时间。下单前请复核平台最新应付金额。</p>';
 return head+'<div class="bill">'+info+'<div class="tear"></div>'+rows+fees+actions+'</div></section>';
}
function platformInput(i){
 const p=d.info[i];
 let details='';
 if(p){
   const isMismatch=p.platform!=null&&p.platform!==i;
   const photo=p.thumb?btn('photo:'+i,'<img alt="放大查看结算截图" src="'+p.thumb+'">','thumb'):'';
   const suggestions=p.candidates.length>1?'<div class="candidates">'+p.candidates.slice(0,5).map(n=>btn('cand:'+i+':'+n,cash(n),'smallbtn')).join('')+'</div>':'';
   const label=isMismatch?'疑似'+platforms[p.platform]+'，请核对':p.cents==null?(p.candidates.length?'多个金额，请选实付':'未读到金额，请手填'):'识别到「'+p.evidence+'」· 请核对';
   details='<div class="recognized">'+photo+'<div class="grow"><div class="'+(isMismatch||p.cents===null?'warn':'')+'">'+h(label)+'</div>'+(p.shop?'<div class="shoptext">'+h(p.shop)+'</div>':'')+suggestions+'</div>'+btn('clear:'+i,icon('x',16),'square','aria-label="移除此项"')+'</div>';
 }
 return '<div class="entry"><div class="entryline">'+mark(i)+'<div><b>'+platforms[i]+'</b><div class="entryactions">'+(api?btn('pick:'+i,icon('pic',14)+'选图'):'')+btn('paste:'+i,icon('copy',13)+'贴文字')+'</div></div><label class="money"><span>¥</span><input id="amt'+i+'" data-field="p'+i+'" aria-label="'+platforms[i]+'实付金额" inputmode="decimal" autocomplete="off" maxlength="8" placeholder="0.00" value="'+h(d.p[i])+'"></label></div>'+details+'</div>';
}
function form(){
 const mismatched=d.info[0]?.shop&&d.info[1]?.shop&&d.info[0].shop!==d.info[1].shop;
 const title=d.editId?'更正记录':'比一单';
 const lookup=api&&d.shop&&!d.editId&&!d.info.every(Boolean)?'<div class="lookup"><h3>'+h(d.shop)+'</h3><p>'+h(d.dish)+'</p><div class="two">'+platforms.map((name,i)=>btn('lookup:'+i,mark(i)+name,'launch')).join('')+'</div><p>点平台复制店名并打开，粘贴到搜索框即可。</p></div>':'';
 const native=api?btn('pick:2',icon('scan',20)+' 选两张结算截图','light wide'):'';
 const more='<details class="optional" id="more" '+(d.more?'open':'')+'><summary>额外买券费用<span>选填 '+icon('down',16)+'</span></summary><p>只填为这单另付、且未包含在实付里的钱。</p><div class="two">'+platforms.map((n,i)=>'<label>'+n+'<input inputmode="decimal" aria-label="'+n+'额外购券费" data-field="fee'+i+'" placeholder="¥ 0.00" maxlength="8" value="'+h(d.fee[i])+'"></label>').join('')+'</div></details>';
 return '<section class="form sheet"><div class="row"><h2>'+btn('back',icon('back'),'mobile square','aria-label="返回结果"')+title+'</h2>'+(d.info.some(Boolean)||d.p.some(Boolean)?btn('swap',icon('compare',16)+' 对调平台','linkbtn'):btn('templates',icon('heart',16)+' 从常点选','linkbtn'))+'</div><p class="intro">'+(api?'选图识别或填写实付。请核对平台和金额。':'填两个结算实付，或粘贴从截图复制的文字。')+'</p>'+lookup+native+
 '<div class="pair">'+platformInput(0)+platformInput(1)+'</div><div id="threshold" aria-live="polite"></div>'+
 ((mismatched||d.notice)?'<div class="warning">'+h(mismatched?'两张图的店名不同，请先核对具体分店。':d.notice)+'</div>':'')+more+
 '<div class="two namefields"><label>门店 <em>选填</em><input data-field="shop" placeholder="店名和分店" autocomplete="off" maxlength="40" value="'+h(d.shop)+'"></label><label>餐品 <em>选填</em><input data-field="dish" maxlength="50" autocomplete="off" placeholder="品名、规格和份数" value="'+h(d.dish)+'"></label></div>'+
 '<label class="check"><input type="checkbox" id="confirm" '+(d.confirm?'checked':'')+'>已确认同一分店、同款同量、同一地址和配送方式，并核对了同一时段的两笔实付</label><div id="error" role="alert"></div>'+btn('calculate',(d.editId?'更新比价':'看看哪边更省')+' '+icon('go',19),'primary wide')+
 '<p class="small">'+icon('shield',14)+(persistent?'只在本机记录比价，填好门店和餐品可存为常点':'当前页面无法持久保存记录')+'</p>'+(d.info.some(Boolean)||d.shop||d.editId?'<div class="reset">'+btn('reset','重新填写','linkbtn')+'</div>':'')+'</section>';
}
function list(){
 let items='';
 if(tab===1){
   const groups=new Map;
   for(const r of records){
    if(!r.shop||!r.dish)continue;
    const id=JSON.stringify([r.shop,r.dish]);
    if(!groups.has(id))groups.set(id,[]);
    groups.get(id).push(r);
   }
   for(const g of groups.values()){
    const r=g[0], recent=g.slice(0,7),wins=[0,1].map(i=>recent.filter(v=>winner(v)===i).length);
    const stats='近 '+recent.length+' 次 · 淘宝更省 '+wins[0]+' 次，美团更省 '+wins[1]+' 次';
    const hint=r.automatic?'历史统计':wins[0]===wins[1]?'两边都看看':'可先看'+platforms[Number(wins[1]>wins[0])];
    const sameMeal=prefs&&r.shop===prefs.shop&&r.dish===prefs.dish;
    const choose=sameMeal?btn('autoRun','立即查价','light'):btn('autoChoose:'+r.t,'设为常查','light');
    items+='<article><div class="row"><div class="storeline"><span class="storeicon">'+art('store')+'</span><div><h3>'+h(r.shop)+'</h3><div class="minor">'+h(r.dish)+'</div></div></div>'+choose+'</div><div class="stats">'+stats+'<b>'+hint+'</b></div></article>';
   }
 } else {
   items=records.map(r=>{
     const w=winner(r),t=total(r);
     return '<article><div class="row"><span class="minor">'+time(r.t)+'</span>'+btn('delete:'+r.t,icon('bin',17),'square','aria-label="删除本条记录"')+'</div><h3>'+h(r.shop||'这份外卖')+'</h3><div class="minor">'+h(r.dish)+'</div><div class="stats">淘宝 '+cash(t[0])+'　美团 '+cash(t[1])+'<b>'+(w<0?'同价':short[w]+'省 '+cash(Math.abs(t[0]-t[1])))+'</b></div><div class="actions">'+btn('view:'+r.t,'查看明细','linkbtn')+btn('reuse:'+r.t,'再比一次','light')+'</div></article>';
   }).join('');
 }
 return '<section class="list"><div class="row"><h2>'+(tab===1?'我的常点':'比价记录')+'</h2>'+(tab===2&&records.length?btn('delete:all','全部清空','linkbtn'):'')+'</div><p class="intro">'+(tab===1?'同名门店和餐品自动归在一起。历史低价仅供参考。':'保留最近 120 次比价，金额包含为这单另付的券费。')+'</p>'+(items||'<div class="empty">'+art('mascot')+'<h3>'+(tab===1?'还没有常点的餐':'还没有比价记录')+'</h3><p>'+(tab===1?'查到两边报价后，常点的餐会显示在这里。':'两边的结算价都核对成功才会记录。')+'</p>'+btn('nav:0','返回比价 '+icon('go',17),'primary')+'</div>')+'</section>';
}
function threshold(){
 const field=$('#threshold');if(!field)return;
 const amts=d.p.map(parseMoney),extra=d.fee.map(v=>v.trim()?parseMoney(v):0);
 let hint='';
 if(amts.filter(n=>n!=null).length===1&&extra.every(n=>n!=null)){
  const i=amts[0]==null?1:0,limit=amts[i]+extra[i]-extra[1-i];
  hint=limit>0?platforms[1-i]+'实付低于 '+cash(limit)+' 才更省。':'按当前买券费用，另一边无法更低。';
 }
 field.textContent=hint;
}
function render(scroll=true){
 const head='<header><div class="brand">'+art('bowl')+'饭比比</div>'+nav()+btn('help',icon('help',23),'square','aria-label="使用说明"')+'</header>';
 const mobileActions='<div class="mobile start">'+btn(api?'pick:2':'new',icon(api?'scan':'plus',21)+(api?'选两张结算截图':'比一单'),'primary wide')+(api?btn('new','手动填写或粘贴文字','linkbtn'):'<p class="small">可手填实付或粘贴结算文字</p>')+'</div>';
 if(home&&!tab){root.innerHTML=head+'<main class="single autohome">'+autoHome()+'</main>';if(scroll)window.scrollTo(0,0);return}
 if(!tab&&!showForm&&current.automatic){root.innerHTML=head+'<main class="single">'+receipt(current)+'</main>';if(scroll)window.scrollTo(0,0);return}
 root.innerHTML=head+'<main class="'+(tab?'single':showForm?'editing':'result')+'">'+(tab?list():'<div class="left">'+receipt(current)+mobileActions+'</div>'+form())+'</main>';
 if($('#more'))$('#more').ontoggle=e=>{if(e.target.isConnected)d.more=e.target.open};
 threshold();
 if(scroll)window.scrollTo(0,0);
}
function refreshReceipt(){
 if(!home&&tab===0&&!showForm&&current.t===sessionId&&Date.now()-sessionId>=600000){
  sessionId=null;render(false);
 }
}
function modal(title,body){
 sheet.innerHTML='<div class="row"><h2>'+h(title)+'</h2>'+btn('close',icon('x'),'square','aria-label="关闭"')+'</div>'+body;
 if(!sheet.open)sheet.showModal();
}
function openForm(next){
 home=false;configuring=false;d=next;tab=0;showForm=true;render();
}
function resetInput(i){d.info[i]=null;d.p[i]='';d.fee[i]='';d.confirm=false;d.notice=''}
function fail(msg,el){$('#error').textContent=msg;el?.focus();$('#error').scrollIntoView({block:'nearest'});return false}
function calculate(){
 const p=d.p.map(parseMoney),fee=d.fee.map(v=>v.trim()?parseMoney(v):0);
 for(let i=0;i<2;i++){
   if(p[i]==null)return fail('请填写'+platforms[i]+'的实付金额，最多两位小数。',$('#amt'+i));
   if(fee[i]==null){$('#more').open=true;return fail('请检查'+platforms[i]+'的买券费用。',$('[data-field="fee'+i+'"]'))}
 }
 if(d.info[0]?.platform!=null&&d.info[0].platform===d.info[1]?.platform)return fail('两份内容都识别为'+platforms[d.info[0].platform]+'。请换一份，或移除识别结果后手填。');
 if(d.info.some((x,i)=>x?.platform!=null&&x.platform!==i))return fail('平台似乎反了，请对调或移除错误的识别结果。');
 if(!d.confirm)return fail('请先核对两边的门店、餐品、地址、时间和实付金额。',$('#confirm'));
 const r={shop:d.shop.trim(),dish:d.dish.trim(),p,fee,t:d.editId||Math.max(Date.now(),(records[0]?.t||0)+1)};
 if(d.editId)records=records.map(x=>x.t===d.editId?r:x);
 else records=[r,...records].slice(0,120);
 current=r;sessionId=r.t;d=blank();showForm=false;tab=0;save();render();
}
function accept(shots){
 if(!Array.isArray(shots)||shots.length===0)return toast('没有读到截图，请手填金额。');
 if(sheet.open)sheet.close();
 if(!showForm&&d.editId)d=blank();
 const results=shots.slice(0,2).map(s=>{
  const p=parseShot(s.text);
  p.thumb=typeof s.thumb==='string'&&/^data:image\/(?:jpeg|png|webp);base64,[A-Za-z0-9+/=]+$/.test(s.thumb)?s.thumb:'';
  return {p,slot:s.slot};
 });
 if(results.length===2){
  if(results[0].p.platform===1||results[1].p.platform===0)results.reverse();
  results[0].slot=0;results[1].slot=1;
 }
 d.notice='';
 for(const {p,slot} of results){
  const i=slot===0||slot===1?slot:p.platform??(d.p[0]||d.info[0]?1:0);
  d.info[i]=p;d.p[i]=p.cents==null?'':price(p.cents);d.fee[i]='';
  if(!d.shop&&p.shop)d.shop=p.shop;
  else if(d.shop&&p.shop&&d.shop!==p.shop)d.notice='识别的店名与填写的店名不同，请核对具体分店。';
  if(p.platform==null&&slot===2)d.notice='请核对图片对应的平台，顺序相反时可对调。';
 }
 if(!d.notice&&results.length===2&&results.some(r=>r.p.platform==null))d.notice='请核对两张图对应的平台，顺序相反时可对调。';
 if(d.info[0]?.platform!=null&&d.info[0].platform===d.info[1]?.platform)d.notice='两份内容似乎来自同一平台，请重新选择。';
 d.confirm=false;openForm(d);
}
window.receiveShots=accept;
setInterval(refreshReceipt,30000);
function back(){
 if(sheet.open){sheet.close();return true}
 if(busy){autoClick("autoStop");return true}
 if(configuring){configuring=false;if(prefs)render();else showSearch(true);return true}
 if(!tab&&home&&!browsing){showSearch(true);return true}
 if(tab||!home||showForm){home=true;if(d.editId)d=blank();tab=0;showForm=false;render();return true}
 return false;
}
window.handleAndroidBack=back;
root.addEventListener('input',e=>{
 if(searchInput(e.target))return;
 if(e.target.id==='autoOn'){
   $('[data-do="autoSave"]').textContent=ready()&&e.target.checked?'保存并查价':'保存这份餐';return;
 }
 if((e.target.id==='branch'||e.target.id==='food')&&prefs){
   // A previously granted empty-cart choice belongs to one shop and dish.
   $('#autoAdd').checked=false;
   return;
 }
 const field=e.target.dataset.field;
 if(e.target.id==='confirm'){d.confirm=e.target.checked;$('#error').textContent='';return}
 if(!field)return;
 if(field==='dish'||field==='shop')d[field]=e.target.value;
 else d[field.slice(0,-1)][Number(field.slice(-1))]=e.target.value;
 $('#error').textContent='';
 threshold();
 if(d.confirm){d.confirm=false;$('#confirm').checked=false}
});
document.addEventListener('click',e=>{
 const b=e.target.closest('button[data-do]');if(!b)return;
 const [action,id,val]=b.dataset.do.split(':'),i=Number(id);
 if(autoClick(action,id))return;
 const r=records.find(r=>r.t===i);
 switch(action){
 case 'nav':if(!i){showSearch(true);break}home=true;configuring=false;if(d.editId)d=blank();tab=i;showForm=false;render();break;
 case 'back':case 'close':back();break;
 case 'new':if(sheet.open)sheet.close();openForm(d.editId?blank():d);break;
 case 'templates':tab=1;render();break;
 case 'view':if(r){home=false;current=r;tab=0;showForm=false;render()}break;
 case 'reuse':case 'edit':
   if(!r)break;
   if(action==='reuse'&&(nativeAuto||r.automatic)){
     if(r.automatic&&r.fromSearch)reuseSearch(r);
     else if(prefs&&r.shop===prefs.shop&&r.dish===prefs.dish)startPrice();
     else editMeal(r);
     break;
   }
   const n=blank();n.shop=r.shop;n.dish=r.dish;
   if(action==='edit'){n.editId=r.t;n.p=r.p.map(price);n.fee=r.fee.map(f=>f?price(f):'');n.more=r.fee.some(Boolean)}
   openForm(n);break;
 case 'delete':
   modal(id==='all'?'清空本机记录？':'删除这次比价？','<p>对应的常点统计会同步更新。删除后无法恢复。</p><div class="actions">'+btn('close','取消','light')+btn('remove:'+id,'确认删除','danger')+'</div>');break;
 case 'remove':
   records=id==='all'?[]:records.filter(x=>x.t!==i);
   if(id==='all'||current.t===i)current=records[0]||demo;
   if(id==='all'||d.editId===i)d=blank();
   sheet.close();save();render();break;
 case 'reset':openForm(blank());break;
 case 'pick':
   if(api){if(!showForm&&i===2&&d.editId)d=blank();api.pick(i)}break;
 case 'lookup':if(api&&d.shop.trim())api.openShop(i,d.shop.trim());break;
 case 'open':if(api)api.openApp(i);break;
 case 'paste':
   modal('粘贴'+platforms[i]+'结算文字','<p>从系统相册中复制包含“实付”或“需支付”的文字。无需粘贴姓名、电话和地址。</p><textarea id="pasted" aria-label="结算文字" rows="5" maxlength="12000" placeholder="例如　实付 ¥21.50"></textarea>'+btn('read:'+i,'提取金额','primary wide'));$('#pasted').focus();break;
 case 'read':
   const txt=$('#pasted').value;if(!txt.trim()){$('#pasted').placeholder='请先粘贴结算文字';return}
   accept([{text:txt,slot:i}]);break;
 case 'swap':d.p.reverse();d.fee.reverse();d.info.reverse();d.confirm=false;d.notice='';render(false);break;
 case 'cand':d.p[i]=price(Number(val));d.confirm=false;render(false);break;
 case 'clear':resetInput(i);render(false);break;
 case 'photo':modal('核对'+platforms[i],'<img class="fullshot" alt="本次选择的截图" src="'+d.info[i].thumb+'">');break;
 case 'calculate':calculate();break;
 case 'help':
   if(home){modal('自动查价怎么用','<h3>直接搜今天想吃的菜</h3><p>填一次收货点，在首页输入菜名。手机会依次搜索淘宝闪购和美团外卖。仅列出当前能核对的同名分店和同款单品。只有一项匹配且已允许空车加购时会自动继续，多项时点选一份。只比较本轮订单预览的实付价，不把列表起价当成实付。</p><h3>也可以设置常查餐</h3><p>先在两边登录并选好相同的收货地址，填写完整分店和无需选规格的单品。收货点短语仅用于在两侧的地址栏中核对，不会帮你修改地址。</p><h3>打开后自动查两边</h3><p>启用系统服务后，按固定步骤在前台查找并核对订单预览。若已允许，只有明确空车时才选入一件。可点停止条终止。不会清空购物车、领取付费券、提交订单或付款。</p><h3>读不到就留空</h3><p>未核对到分店、单份餐品、收货点、即时配送和应付金额时不评价哪家便宜。系统不允许操作或平台未提供相关控件时，查价可能失败。</p><h3>本地数据</h3><p>“更改收货点”里可清除搜餐收货点，常查餐设置单独管理。“记录”可清除本机的比价历史。关闭系统服务可撤销访问权限。</p>'+btn('close','知道了','primary wide')+btn('new','其他方式比价','linkbtn wide'));break}
   modal('饭比比怎么用','<h3>两边都停在提交订单前</h3><p>选同一分店、餐品规格、份数和收货地址，分别用好优惠券，看含配送和打包的最终实付。</p><h3>核对数字，再比总花费</h3><p>'+(api?'从相册分享两张截图，或在这里选图。识别可能有误，点击小图核对。':'这是离线体验版。可直接填写金额，或粘贴系统相册提取的文字。安卓工程另含选图识别。')+'为这一单单独花钱买的券，记在“额外买券费用”里。已包含在实付里的不用再加。</p><h3>下次少填两项</h3><p>填好门店和餐品后，“常点”会记住它们。再次比价会清空旧金额。当前没有连接平台账号，价格以平台结算页为准。</p><h3>你的记录</h3><p>只在本机保存填写的门店、餐品、金额和时间。截图与粘贴原文不存入历史。可在“记录”清空。不会自动下单或付款。</p>'+btn('close','知道了','primary wide'));break;
 }
});
sheet.addEventListener('close',()=>{if(!sheet.open)sheet.replaceChildren()});
document.addEventListener('visibilitychange',()=>{
 if(!document.hidden){refreshReceipt();refreshAuto();resumePick()}
});
render();
if(nativeAuto)setTimeout(()=>{if(!document.hidden&&home&&!tab&&api.isLaunch?.())window.onFanOpen()},350);
