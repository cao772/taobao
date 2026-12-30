// All platform labels, including the search term, are untrusted display text.
function searchView(v){
 const choices=Array.isArray(v.results)?v.results:null;
 const editing=!v.area||v.editingArea;
 const query=h(v.query||'');
 const platformPair='<div class="dishPair">'+mark(0)+'淘宝闪购<span>×</span>'+mark(1)+'美团外卖</div>';
 const statusRows=()=>'<div class="dishStates">'+platforms.map((name,i)=>{
   const active=v.loading&&i===v.slot;
   return '<div class="pricerow'+(active?' current':'')+'">'+mark(i)+'<div class="grow"><b>'+name+
     '</b><p>'+h(v.status?.[i]||(active?'正在搜索':'暂未取得结果'))+'</p></div>'+
     (active?'<span class="dishPulse" aria-hidden="true"></span>':'')+'</div>';
 }).join('')+'</div>';
 if(v.loading){
   return '<section class="receipt dishPage"><div class="head dishHero">'+art('mascot')+
     '<div class="heroText"><span class="tag">'+icon('compare',15)+' 正在搜两边</span><h1>'+query+'</h1></div></div>'+
     '<div class="bill"><div role="status" aria-live="polite">'+statusRows()+'</div>'+
     '<p class="smallprint">请保持手机解锁。搜完会自动回到饭比比。</p>'+
     btn('autoStop','停止搜索','light wide')+'</div></section>';
 }
 const searchIcon='<svg class="ico" width="20" height="20" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2.1" stroke-linecap="round" aria-hidden="true"><circle cx="10.5" cy="10.5" r="7.2"/><path d="m16 16 5 5"/></svg>';
 const action=v.native&&!v.ready?'开启服务':'搜两边';
 const submit=btn('dishSearch',action,editing?'primary wide':'primary');
 const field='<div class="dishQuery">'+searchIcon+'<input type="search" id="query" maxlength="28" enterkeyhint="search" autocomplete="off" aria-label="想吃的菜名" placeholder="试试牛肉面、黄焖鸡" value="'+query+'">'+(editing?'':submit)+'</div>';
 const hero='<div class="head dishHero">'+art('mascot')+'<div class="heroText">'+platformPair+
   '<h1>今天想吃什么？</h1></div>'+field+'</div>';
 const address=editing?'<label class="configfield" for="searchArea">收货点名称<input id="searchArea" autocomplete="off" maxlength="20" placeholder="例如 青禾大厦东门" value="'+h(v.area||'')+'" aria-describedby="dishAreaHint"></label>'+
   (v.editingArea?btn('clearArea','清除搜餐收货点','linkbtn'):'')+
   '<p class="smallprint" id="dishAreaHint">填两边默认地址里都有的地点名，不要填电话或门牌号。下次可直接搜菜。</p>':
   '<div class="row dishDestination"><span>'+icon('check',16)+' 已设收货点</span>'+btn('dishArea','更改收货点','linkbtn')+'</div>';
 const consent='<label class="check dishConsent"><input type="checkbox" id="searchAdd"'+(v.allowAdd?' checked':'')+'><span><b>本次允许空车时加入一份</b>'+
   '<span>只加要查的餐品，可能留在购物车。不会下单或付款。未勾选时只查车里已有的同款。</span></span></label>';
 const note=!v.native?'请在安卓手机上使用饭比比，在浏览器里无法查询外卖实付价。':
    !v.ready?'请先开启饭比比无障碍服务，用于在手机上搜索和核对结算价。':
    !choices?'手机会依次打开两个平台。只有一个匹配且允许加购时，自动查两边实付价。':'';
 let list='';
 if(choices?.length){
   const caption=choices.length===1?'找到同店同款':'选一份查实付价';
   list='<section class="dishResults"><h2>'+caption+'</h2><p>两边都搜到了以下同店同款，按一份即时配送查价。</p>'+
     choices.map((item,i)=>'<article class="dishChoice"><span class="storeicon">'+art('store')+'</span>'+
       '<div class="grow"><h3>'+h(item.dish)+'</h3><p>'+h(item.shop)+'</p></div>'+
       btn('dishPick:'+i,'查实付','primary','aria-label="查询'+h(item.shop)+'的'+h(item.dish)+'两边实付价"')+'</article>').join('')+'</section>';
 }else if(choices){
   list='<section class="sheet dishEmpty" role="status"><h2>暂未找到同店同款</h2>'+
     '<p>这次没能在两边核对到同一分店的同款餐品。可以换个菜名再搜。</p>'+statusRows()+'</section>';
 }
 return '<div class="dishPage"><section class="receipt">'+hero+'<div class="bill">'+address+consent+
   '<p id="searchWarn" role="alert">'+h(v.error||'')+'</p>'+(editing?submit:'')+
   (note?'<p class="smallprint">'+note+'</p>':'')+'</div></section>'+list+
   btn('fixedMeal',icon('heart',16)+(v.hasFavorite?'管理常查餐':'设置常查餐')+icon('go',16),'linkbtn dishFixed')+'</div>';
}
