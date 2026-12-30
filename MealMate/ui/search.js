// Search is the default home. A one-off quote never replaces a saved favourite.
const searchAreaKey='fanbibi.area.v1', contextKey='fanbibi.round.v1';
let browsing=true, oneMeal=null, waitingForSearch=0, pendingPick=0, pendingAck=0, pickUntil=0, lastRound=0;
const findMeal={query:'',area:'',allowAdd:false,editingArea:false,results:null,status:[],error:'',slot:0};
function validArea(s){
 return clean(s,3,20)&&!/[0-9]{7}/.test(s.normalize('NFKC').replace(/\s/g,''))
   &&!/^(送至|配送地址|收货地址|收餐地址|收货信息|配送至|送到|送达地址)/.test(s.trim());
}
function validQuery(s){
 const normalized=s.normalize('NFKC').replace(/\s/g,'');
 return clean(s,1,28)&&/^[a-zA-Z0-9\u3400-\u9fff()·+&-]+$/.test(normalized)
    &&/[a-zA-Z\u3400-\u9fff]/.test(normalized)&&!/[0-9]{7}|手机|电话|地址|密码|验证码|支付|下单|登录/.test(normalized);
}
try{
 const area=localStorage.getItem(searchAreaKey);
 if(validArea(area))findMeal.area=area;
 else if(area===null&&prefs&&validArea(prefs.area))findMeal.area=prefs.area;
}catch{}
let savedArea=findMeal.area;
// Process death may have interrupted normal cleanup. Do not keep stale search text.
try{
 const id=inflight(), age=Date.now()-id;
 if(!Number.isSafeInteger(id)||!id||age>=runLimit||age< -2000){
   localStorage.removeItem(contextKey);
   localStorage.removeItem(inflightKey);
 }
}catch{}
function searchHome(){
 return searchView({...findMeal,ready:ready(),native:nativeAuto,hasFavorite:!!prefs,loading:busy});
}
function invalidatePicks(){
 pendingAck=pendingPick=0;waitingForSearch=0;
 findMeal.matchedAt=0;findMeal.results=null;findMeal.status=[];findMeal.error='';
}
function showSearch(fresh=false){
 resetQuote();browsing=true;oneMeal=null;configuring=false;home=true;tab=0;showForm=false;
 findMeal.allowAdd=false;waitingForSearch=pendingPick=0;
 if(fresh){invalidatePicks();findMeal.query='';findMeal.area=savedArea;findMeal.editingArea=false}
 render();
}
function searchInput(el){
 if(!['query','searchArea','searchAdd'].includes(el.id))return false;
 if(el.id==='searchAdd'){findMeal.allowAdd=el.checked;pendingPick=0;return true}
 const hadResults=!!findMeal.results;
 invalidatePicks();
 if(el.id==='query')findMeal.query=el.value;
 else {findMeal.area=el.value;findMeal.editingArea=true;findMeal.allowAdd=false;$('#searchAdd').checked=false}
 if(hadResults){
   $('.dishResults')?.remove?.();$('.dishEmpty')?.remove?.();
   findMeal.allowAdd=false;$('#searchAdd').checked=false;
 }
 $('#searchWarn').textContent='';
 return true;
}
function submitSearch(){
 const query=$('#query').value.trim();
 const area=(!findMeal.area||findMeal.editingArea)?$('#searchArea').value.trim():findMeal.area;
 const add=$('#searchAdd').checked===true;
 if(!validQuery(query)){ $('#searchWarn').textContent='请输入想吃的菜名，如牛肉面。请勿填写电话或地址。';return }
 if(!validArea(area)){ $('#searchWarn').textContent='请填写至少三个字的收货点名称，不要写电话或完整地址。';return }
 if(!nativeAuto){$('#searchWarn').textContent='请在安卓手机上搜索两边的餐品。';return}
 try{localStorage.setItem(searchAreaKey,area)}catch{$('#searchWarn').textContent='无法保存收货点，请检查本地存储。';return}
 invalidatePicks();
 savedArea=area;
 Object.assign(findMeal,{area,query,allowAdd:add,editingArea:false});
 if(!ready()){
   waitingForSearch=Date.now()+runLimit;
   render();
   try{api.settings()}catch{waitingForSearch=0;findMeal.error='请在系统无障碍设置中开启饭比比。';render()}
   return;
 }
 beginSearch();
}
function beginSearch(){
 if(!ready()||busy||!validQuery(findMeal.query)||!validArea(findMeal.area))return;
 invalidatePicks();oneMeal=null;browsing=true;
 findMeal.slot=0;findMeal.status=['正在搜索','等待查询'];
 // The discovery phase never receives the destination or permission to modify a cart.
 runNative({kind:'search',query:findMeal.query});
}
function receiveSearch(s){
 findMeal.slot=s.slot===1?1:0;findMeal.status=s.status.slice();
 if(!s.running){
   pendingPick=0;
   // Keep the UI locked until native has released the completed search. In particular,
   // a fast tap must not send the quote while the service still holds the first result.
   pendingAck=s.kind==='search'&&s.requestAt===requestAt?requestAt:0;
   if(!pendingAck)clearRun();
   const pairs=Array.isArray(s.matches)?s.matches:[];
   const fold=x=>x.normalize('NFKC').replace(/\s/g,'').toLowerCase();
   const valid=!!pendingAck&&pairs.length<=8&&pairs.every(p=>Array.isArray(p)&&p.length===2&&
     clean(p[0],3,40)&&clean(p[1],2,50)&&!/[<>]/.test(p.join(''))&&fold(p[1]).includes(fold(findMeal.query)));
   findMeal.matchedAt=requestAt;
   findMeal.results=valid?pairs.map(([shop,dish])=>({shop,dish})):[];
   if(pendingAck){
     clearTimeout(runTimer);
     const id=pendingAck;
     runTimer=setTimeout(()=>{if(pendingAck===id)stopPrice('搜餐结果未能确认，请重新搜索。')},5000);
     if(findMeal.results.length===1&&findMeal.allowAdd){
       pendingPick=requestAt;
       pickUntil=Date.now()+2500;
     }
   }
   if(!findMeal.results.length)findMeal.allowAdd=false;
 }
 tab=0;home=true;showForm=configuring=false;render(false);
}
function pickDish(index,automatic=false){
 if(!browsing||busy||pendingAck||tab||!home||configuring||sheet.open||document.hidden)return;
 const item=findMeal.results?.[index];
 pendingPick=0;
 if(!item||Date.now()-findMeal.matchedAt>=runLimit||Date.now()<findMeal.matchedAt
      ||$('#query').value.trim()!==findMeal.query||findMeal.editingArea){
   invalidatePicks();findMeal.allowAdd=false;findMeal.error='请重新搜索，确认最新的同店同款。';render();return;
 }
 if(!ready()){findMeal.error='请开启服务后重新搜索。';render();return}
 const allowAdd=automatic?findMeal.allowAdd:$('#searchAdd').checked===true;
 const meal={shop:item.shop,dish:item.dish,area:findMeal.area,allowAdd,enabled:false};
 if(!validPrefs(meal)){findMeal.error='这份餐品信息不完整，请换一份。';render();return}
 findMeal.allowAdd=false;
 startPrice(meal);
}
// Native calls this only once it is free to accept a second, separate request.
function resumePick(){
 if(!pendingPick||pendingAck||document.hidden)return;
 if(Date.now()>pickUntil||!findMeal.allowAdd||findMeal.results?.length!==1){
   pendingPick=0;findMeal.allowAdd=false;render(false);return;
 }
 pendingPick=0;pickDish(0,true);
}
window.onSearchAck=id=>{
 if(!id||id!==pendingAck||id!==requestAt||!busy||!browsing)return;
 pendingAck=0;clearRun();render(false);resumePick();
};
function reuseSearch(record){
 showSearch(true);
 findMeal.query=validQuery(record.dish)?record.dish:'';
 // An old record is not new permission to change a cart.
 const meal={shop:record.shop,dish:record.dish,area:savedArea,allowAdd:false,enabled:false};
 if(findMeal.query&&ready()&&validArea(savedArea)&&validPrefs(meal)){
   startPrice(meal);
 }else render(false);
}
function searchAction(action,id){
 if(action!=='dishSearch')waitingForSearch=0;
 if(action!=='dishPick')pendingPick=0;
 switch(action){
  case 'dishSearch':submitSearch();break;
  case 'dishPick':pickDish(Number(id));break;
  case 'dishArea':invalidatePicks();findMeal.editingArea=true;findMeal.allowAdd=false;render();break;
  case 'clearArea':
   try{localStorage.setItem(searchAreaKey,'')}catch{toast('清除失败，请检查本机存储。');break}
   invalidatePicks();savedArea=findMeal.area='';findMeal.editingArea=true;findMeal.allowAdd=false;render();break;
  case 'fixedMeal':
    invalidatePicks();findMeal.allowAdd=false;browsing=false;oneMeal=null;
    if(prefs){resetQuote();render()}else editMeal();
    break;
  case 'searchHome':showSearch(true);break;
  case 'otherMatch':showSearch();break;
  case 'onceAgain':
    // This is an explicit new selection of the same one-off dish.
    if(oneMeal)startPrice({...oneMeal,allowAdd:false});
    break;
  default:return false;
 }
 return true;
}
root.addEventListener('keydown',e=>{
 if(e.key==='Enter'&&!e.isComposing&&e.keyCode!==229&&e.target.id==='query'&&browsing&&!busy){
   e.preventDefault();
   if((findMeal.editingArea||!findMeal.area)&&!$('#searchArea').value.trim())$('#searchArea').focus();
   else submitSearch();
 }
});
