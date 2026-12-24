/* Radio+ TV 2.4 — TV UI over the shared local Android catalog and audio engine. */
(()=>{
'use strict';
if(window.RadioTvNav?.version==='2.4')return;
const $=id=>document.getElementById(id);
const get=(k,d)=>{try{return JSON.parse(localStorage.getItem(k))??d}catch{return d}};
const put=(k,v)=>{try{localStorage.setItem(k,JSON.stringify(v))}catch{}};
const countries=[['SI','Slovenija','🇸🇮'],['HR','Hrvaška','🇭🇷'],['AT','Avstrija','🇦🇹'],['DE','Nemčija','🇩🇪'],['IT','Italija','🇮🇹'],['GB','Združeno kraljestvo','🇬🇧'],['US','ZDA','🇺🇸'],['ALL','Svet','🌍']];
const priority=['Radio Fantasy','Radio Aktual','Radio Capris','Radio Antena','Radio 1','Best FM','Radio Center','Toti Radio','Radio Salomon','Mister Deejay','Radio Frajer'];
const families=[...priority,'Rock Radio','Radio Veseljak','Retro Radio','Radio M','Radio FOX Velenje'];
const PAGE=10,ROWS=5;
const state={tab:'all',focus:'list',tabIndex:1,index:0,countryIndex:0,menu:false,full:false,foreground:true,playing:false,stations:[],snap:{},signature:'',artKey:'',popId:'',brightness:Math.max(10,Math.min(100,Number(get('radioTV23_brightness',70))||70)),shift:0};
let idleTimer,brightnessTimer,noticeTimer,lastScreen='',renderStarted=false;
const api=()=>window.RadioPlusTV;
const norm=x=>String(x||'').normalize('NFD').replace(/[\u0300-\u036f]/g,'').toLowerCase().replace(/[^a-z0-9]+/g,' ').trim();
const aliases={'Radio Center':['Hitradio Center','Center'],'Toti Radio':['Radio Toti','Toti'],'Radio Salomon':['Radio Salamon','Salamon','Salomon'],'Mister Deejay':['Radio Mister Deejay','Radio Mister DJ','Mister DJ','Radio Deejay'],'Radio Frajer':['Frajer Radio','Radi Frajer'],'Best FM':['Radio Best FM']};
function parts(name){
 for(const base of families){
  for(const prefix of [base,...(aliases[base]||[]), ...(base.startsWith('Radio ')?[base.slice(6)]:[])]){
   const m=String(name).match(new RegExp('^'+prefix+'(?:\\b|$)','i'));
   if(m){const extra=name.slice(m[0].length).replace(/^[\s–—:·-]+/,'').trim();return [base,extra?extra[0].toLocaleUpperCase('sl')+extra.slice(1):''];}
  }
 }
 return [name,''];
}
function rank(s){const i=priority.indexOf(parts(s.name)[0]);return i<0?priority.length:i}
function sort(rows,country){
 if(state.tab==='fav')return rows;
 if(country!=='SI')return rows.sort((a,b)=>b.popularity-a.popularity||a.name.localeCompare(b.name,'sl'));
 // First the eleven requested main channels; thematic programs and remaining stations follow alphabetically.
 return rows.sort((a,b)=>{
  const x=parts(a.name),y=parts(b.name),r1=x[1]?priority.length:rank(a),r2=y[1]?priority.length:rank(b);
  return r1-r2||x[0].localeCompare(y[0],'sl',{numeric:true})||x[1].localeCompare(y[1],'sl',{numeric:true});
 });
}
function el(tag,cl,txt){const n=document.createElement(tag);if(cl)n.className=cl;if(txt!==undefined)n.textContent=txt;return n}
function setText(id,val){const n=$(id);if(n&&n.textContent!==val)n.textContent=val}
function valid(src){try{const u=new URL(src,location.href);return u.protocol==='https:'||u.protocol==='file:'?u.href:''}catch{return ''}}
const failedLogos=new Set();
function artInto(host,urls,large=false,key=''){
 const candidates=[...new Set(urls.map(valid).filter(Boolean))];
 let i=0;
 const next=()=>{
  if(large&&state.artKey!==key)return;
  while(i<candidates.length&&failedLogos.has(candidates[i]))i++;
  if(i>=candidates.length){host.replaceChildren(el('span','rptv-empty','♫'));if(large)setBackdrop('');return}
  const u=candidates[i++],im=new Image();im.alt='';im.decoding='async';im.referrerPolicy='no-referrer';
  im.onload=()=>{
   if(!host.isConnected||(large&&state.artKey!==key))return;
   host.replaceChildren(im);if(large)setBackdrop(u===valid(state.snap.cover)?u:'');
  };
  im.onerror=()=>{failedLogos.add(u);next()};im.src=u;
 };
 if(!large)host.replaceChildren(el('span','rptv-empty','♫'));
 next();
}
function setBackdrop(url){
 const bg=$('rptv-background'),previous=$('rptv-background-old');if(!bg||!previous||bg.dataset.url===url)return;
 previous.style.backgroundImage=bg.style.backgroundImage;previous.style.opacity=bg.dataset.url?'1':'0';
 bg.dataset.url=url;bg.style.transition='none';bg.style.opacity='0';bg.style.backgroundImage=url?'url('+JSON.stringify(url)+')':'none';
 requestAnimationFrame(()=>requestAnimationFrame(()=>{bg.style.transition='opacity 1s ease';bg.style.opacity=url?'1':'0';previous.style.opacity='0'}));
}
function bridge(){
 const active=state.foreground&&state.playing, brightness=state.full?state.brightness:100;
 $('rptv-root')?.style.setProperty('--dim',String((100-brightness)/100));
 const key=active+'|'+brightness;if(key===lastScreen)return;lastScreen=key;
 try{window.RadioTvScreen?.update(active,brightness)}catch{}
}
function showFull(on){
 if(state.full===on)return;state.full=on;
 $('rptv-root')?.classList.toggle('rptv-full',on);
 if(on){state.menu=false;drawMenu();state.shift=0;setShift();}
 else {$('rptv-root')?.style.removeProperty('--shift-x');$('rptv-root')?.style.removeProperty('--shift-y');$('rptv-bright')?.classList.remove('show');}
 bridge();requestAnimationFrame(fitCover);
}
function activity(){
 clearTimeout(idleTimer);
 if(state.foreground&&state.playing&&!state.full&&!state.menu)idleTimer=setTimeout(()=>{if(state.foreground&&state.playing&&!state.menu)showFull(true)},60000);
}
function setShift(){const p=[[0,0],[4,2],[-4,3],[2,-4],[-3,-2]][state.shift%5];$('rptv-root')?.style.setProperty('--shift-x',p[0]+'px');$('rptv-root')?.style.setProperty('--shift-y',p[1]+'px')}
function adjustBrightness(dir){
 state.brightness=Math.max(10,Math.min(100,state.brightness+dir*10));put('radioTV23_brightness',state.brightness);
 setText('rptv-bright','Zatemnitev '+(100-state.brightness)+' %  ·  Svetlost '+state.brightness+' %');
 $('rptv-bright')?.classList.add('show');clearTimeout(brightnessTimer);brightnessTimer=setTimeout(()=>$('rptv-bright')?.classList.remove('show'),3000);bridge();
}
function fitCover(){
 const left=$('rptv-left'),wrap=$('rptv-cover');if(!left||!wrap)return;
 const cs=getComputedStyle(left),children=[...left.children].filter(x=>x!==wrap&&getComputedStyle(x).display!=='none');
 const h=left.clientHeight-parseFloat(cs.paddingTop)-parseFloat(cs.paddingBottom)-children.reduce((n,x)=>n+x.getBoundingClientRect().height,0)-parseFloat(cs.rowGap)*children.length;
 const w=left.clientWidth-parseFloat(cs.paddingLeft)-parseFloat(cs.paddingRight);
 const side=Math.max(0,Math.floor(Math.min(w,h,state.full?Infinity:600)));if(wrap.style.width!==side+'px'){wrap.style.width=side+'px';wrap.style.height=side+'px'}
}
function clock(){setText('rptv-clock',new Date().toLocaleTimeString('sl-SI',{hour:'2-digit',minute:'2-digit',hour12:false}))}
function notice(msg){setText('rptv-notice',msg);$('rptv-notice').classList.add('show');clearTimeout(noticeTimer);noticeTimer=setTimeout(()=>$('rptv-notice')?.classList.remove('show'),3200)}
function build(){
 const css=el('style');css.textContent=`
 html,body{overflow:hidden!important}
 #rptv-root{position:fixed;inset:0;z-index:2147483640;font:500 clamp(13px,1.15vw,22px)/1.25 system-ui,Roboto,Arial,sans-serif;color:#f5f8fc;background:radial-gradient(ellipse at 10% 45%,#173b58,#0a192b 70%);display:grid;grid-template-columns:minmax(210px,42%) minmax(0,1fr);grid-template-rows:minmax(0,1fr) auto;gap:clamp(10px,1.6vw,30px);padding:clamp(12px,1.5vw,28px);box-sizing:border-box;overflow:hidden;isolation:isolate;--shift-x:0px;--shift-y:0px}
 #rptv-root *{box-sizing:border-box}
 #rptv-root.rptv-full:after{content:'';position:absolute;inset:0;background:#000;opacity:var(--dim,0);pointer-events:none;z-index:3;transition:opacity .2s ease}
 #rptv-background,#rptv-background-old{position:absolute;inset:-80px;background-size:cover;background-position:center;filter:blur(75px) saturate(.85) brightness(.42);z-index:-2;opacity:0;pointer-events:none;transition:opacity 1s ease}
 #rptv-root:not(.rptv-full) #rptv-background,#rptv-root:not(.rptv-full) #rptv-background-old{visibility:hidden}
 #rptv-left{min-width:0;min-height:0;display:flex;flex-direction:column;align-items:center;gap:clamp(4px,.75vh,10px);padding:clamp(10px,1.2vw,22px);background:#173049bb;border:1px solid #45627d;border-radius:22px}
 #rptv-cover{flex:none;aspect-ratio:1;max-width:100%;border-radius:16px;background:#1f3549;overflow:hidden;display:grid;place-items:center;box-shadow:0 12px 30px #040e1b70}
 #rptv-cover img,.rptv-icon img{width:100%;height:100%;object-fit:contain;display:block}
 #rptv-cover .rptv-empty{font-size:clamp(40px,7vw,100px);color:#829ab0}
 .rptv-song{text-align:center;width:100%;display:flex;flex-direction:column;gap:3px;flex:none;min-height:0}
 .rptv-title{font-size:clamp(17px,1.95vw,36px);font-weight:850;white-space:nowrap;overflow:hidden;text-overflow:ellipsis}
 .rptv-artist{font-size:clamp(13px,1.5vw,27px);color:#c6d6e5;white-space:nowrap;overflow:hidden;text-overflow:ellipsis}
 #rptv-name{font-size:clamp(12px,1.2vw,22px);color:#a7bfd5;text-align:center;max-width:100%;white-space:nowrap;overflow:hidden;text-overflow:ellipsis;flex:none}
 .rptv-eq{height:clamp(11px,2vh,23px);width:80%;display:flex;align-items:center;justify-content:center;gap:4px;flex:none}
 .rptv-eq i{width:4px;height:100%;background:#76e3e3;border-radius:3px;transform:scaleY(.16)}
 #rptv-root.rptv-playing:not(.rptv-hidden) .rptv-eq i{animation:rptv-eq var(--speed) var(--delay) infinite alternate ease-in-out}
 @keyframes rptv-eq{from{transform:scaleY(.15)}to{transform:scaleY(1)}}
 .rptv-tabs{display:grid;grid-template-columns:1.2fr 1.15fr .85fr;gap:7px;width:100%;margin-top:auto;flex:none}
 .rptv-tab{border:2px solid #37536a;background:#213e56;border-radius:12px;padding:clamp(5px,1vh,12px) 2px;text-align:center;font-size:clamp(10px,1.05vw,19px);font-weight:750;color:#c5d5e5;white-space:nowrap}
 .rptv-tab.active{background:#38607e;color:white;border-color:#7398b5}
 .rptv-tab.focused,.rptv-country.focused{outline:3px solid white;outline-offset:2px}
 .rptv-right{min-height:0;min-width:0;display:flex;flex-direction:column;gap:9px}
 #rptv-list{flex:1;min-height:0;display:grid;grid-template-rows:repeat(5,minmax(0,1fr));grid-template-columns:repeat(2,minmax(0,1fr));grid-auto-flow:column;gap:clamp(6px,1vh,12px)}
 .rptv-station{display:flex;align-items:center;min-height:0;min-width:0;gap:clamp(6px,.8vw,15px);padding:5px 9px;background:#213e58;border:2px solid #3b5770;border-radius:16px}
 .rptv-station.focused{border-color:white;box-shadow:0 0 0 3px #ffffff42;background:#345a78}
 .rptv-station.playing{background:#285575;border-color:#6195ad}
 .rptv-station.playing.focused{border-color:#fff}
 .rptv-icon{height:100%;aspect-ratio:1;max-width:35%;max-height:120px;flex:none;overflow:hidden;border-radius:9px;background:#24384a;display:grid;place-items:center;color:#8da5b9;font-size:25px}
 .rptv-label{min-width:0;flex:1;display:flex;flex-direction:column;justify-content:center;gap:3px}
 .rptv-label strong{font-size:clamp(12px,1.25vw,24px);font-weight:800;line-height:1.13}
 .rptv-label small{font-size:clamp(10px,1.05vw,20px);color:#c0d0e0}
 .rptv-label strong,.rptv-label small{white-space:nowrap;overflow:hidden;text-overflow:ellipsis;max-width:100%}
 .rptv-mark{flex:none;display:flex;flex-direction:column;align-items:center;justify-content:center;min-width:clamp(23px,2.4vw,46px);gap:3px}
 .rptv-star{font-size:clamp(18px,2vw,34px);line-height:1;color:#87a0b7}
 .rptv-star.on{color:#ffd05c;text-shadow:0 0 12px #ffc64028}
 .rptv-star.pop{animation:pop .3s ease}@keyframes pop{50%{transform:scale(1.3)}}
 .rptv-live{font-weight:800;font-size:clamp(8px,.72vw,14px);color:#fff;white-space:nowrap}.rptv-live:before{content:'';display:inline-block;width:.62em;height:.62em;background:#fa525a;border-radius:100%;margin-right:4px;vertical-align:1px}
 .rptv-unavailable{font-size:11px;color:#c8b792}
 .rptv-footer{display:flex;align-items:center;justify-content:center;gap:10px;min-height:1.8em;color:#a6bfd3}
 .rptv-dots{display:flex;align-items:center;gap:5px}
 .rptv-dot{width:6px;height:6px;background:#526d85;border-radius:8px}.rptv-dot.active{width:19px;background:#69d8dc}
 #rptv-root .rptv-bottom{grid-column:1/-1;display:grid;grid-template-columns:1fr auto;align-items:center;min-height:clamp(26px,4.2vh,50px)}
 .rptv-help{display:flex;align-items:center;gap:clamp(7px,1vw,20px);font-size:clamp(10px,.92vw,17px);color:#b6cadd;white-space:nowrap}
 #rptv-root kbd{font:inherit;font-weight:800;color:#f6fafc;background:#28465e;border:1px solid #5b778e;border-radius:5px;padding:2px 6px;margin-right:4px}
 #rptv-clock{font-size:clamp(23px,2.5vw,48px);font-weight:650;font-variant-numeric:tabular-nums;letter-spacing:.025em;white-space:nowrap}
 #rptv-root.rptv-full{grid-template-columns:1fr;grid-template-rows:1fr;background:#0b1528}
 .rptv-full #rptv-left{background:transparent;border:0;justify-content:center;padding:clamp(12px,2vh,26px);transform:translate(var(--shift-x),var(--shift-y))}
 .rptv-full .rptv-right,.rptv-full .rptv-tabs,.rptv-full .rptv-help{display:none!important}
 .rptv-full .rptv-bottom{position:absolute;right:clamp(18px,2.2vw,42px);top:clamp(14px,2vh,36px);transform:translate(var(--shift-x),var(--shift-y))}
 .rptv-full #rptv-clock{font-size:clamp(32px,3.7vw,70px)}
 .rptv-full .rptv-title{font-size:clamp(25px,2.4vw,44px)}
 .rptv-full .rptv-artist{font-size:clamp(19px,1.8vw,33px)}
 #rptv-bright,#rptv-notice{display:none;position:absolute;bottom:clamp(15px,3vh,36px);left:clamp(15px,2vw,40px);padding:12px 19px;border-radius:12px;background:#111d2de8;border:1px solid #7890a6;color:#fff;z-index:4;font-size:clamp(12px,1.3vw,24px)}
 #rptv-notice{bottom:8vh;left:50%;transform:translateX(-50%);white-space:nowrap}
 #rptv-bright.show,#rptv-notice.show{display:block}
 #rptv-country-menu{display:none;position:absolute;inset:0;z-index:5;background:#071321bb;place-items:center}
 #rptv-country-menu.show{display:grid}
 .rptv-country-panel{width:min(60vw,850px);padding:28px;background:#17324b;border:1px solid #587b96;border-radius:20px;box-shadow:0 24px 70px #0009}
 .rptv-country-panel h2{margin:0 0 17px;font-size:clamp(20px,2vw,35px)}
 .rptv-countries{display:grid;grid-template-columns:repeat(2,1fr);gap:12px}
 .rptv-country{padding:16px;border:2px solid #40617d;border-radius:12px;background:#23445f}
 .rptv-country.current{color:#83e5e9}
 @media(max-width:1000px){#rptv-root{padding:11px;gap:10px}#rptv-left{padding:10px}.rptv-station{padding:3px 5px;gap:5px}.rptv-help{gap:7px;font-size:9px}.rptv-help kbd{padding:1px 3px}}
 `;
 document.head.append(css);
 const root=el('main');root.id='rptv-root';
 root.innerHTML=`<div id="rptv-background-old"></div><div id="rptv-background"></div>
 <section id="rptv-left"><div id="rptv-cover"><span class="rptv-empty">♫</span></div><div class="rptv-eq" id="rptv-eq"></div>
 <div class="rptv-song"><div class="rptv-title" id="rptv-title"></div><div class="rptv-artist" id="rptv-artist"></div></div><div id="rptv-name"></div>
 <nav class="rptv-tabs"><div class="rptv-tab" data-index="0">★ Priljubljene</div><div class="rptv-tab" data-index="1">Vse postaje</div><div class="rptv-tab" data-index="2" id="rptv-country-tab">🇸🇮 Države</div></nav></section>
 <section class="rptv-right"><div id="rptv-list"></div><div class="rptv-footer" id="rptv-page"></div></section>
 <footer class="rptv-bottom"><div></div><time id="rptv-clock"></time></footer>
 <div id="rptv-bright"></div><div id="rptv-notice"></div><div id="rptv-country-menu"><section class="rptv-country-panel"><h2>Izberi državo</h2><div class="rptv-countries" id="rptv-countries"></div></section></div>`;
 document.body.append(root);
 for(let i=0;i<31;i++){const bar=el('i');bar.style.setProperty('--speed',(.4+(i*17%19)/20)+'s');bar.style.setProperty('--delay',-(i%10)/9+'s');$('rptv-eq').append(bar)}
 // All Android keys are routed natively to one navigation model; no slider focus.
 root.querySelectorAll('*').forEach(n=>{n.tabIndex=-1});
 root.addEventListener('click',e=>{const card=e.target.closest('[data-tv-id]'),tab=e.target.closest('[data-index]'),country=e.target.closest('[data-country]');if(card){state.index=state.stations.findIndex(x=>x.id===card.dataset.tvId);state.focus='list';select()}else if(tab){state.focus='tabs';state.tabIndex=Number(tab.dataset.index);select()}else if(country){state.countryIndex=countries.findIndex(x=>x[0]===country.dataset.country);select()}});
 window.addEventListener('resize',fitCover);clock();fitCover();
}
function drawMenu(){
 const menu=$('rptv-country-menu');if(!menu)return;menu.classList.toggle('show',state.menu);if(!state.menu)return;
 const list=$('rptv-countries');list.replaceChildren();
 countries.forEach((c,i)=>{const n=el('div','rptv-country'+(i===state.countryIndex?' focused':'')+(state.snap.country===c[0]?' current':''),c[2]+'  '+c[1]+(state.snap.country===c[0]?'  ✓':''));n.dataset.country=c[0];list.append(n)});
}
function drawList(){
 const list=$('rptv-list');list.replaceChildren();
 const begin=Math.floor(state.index/PAGE)*PAGE,batch=state.stations.slice(begin,begin+PAGE);
 batch.forEach((s,i)=>{
  const playing=state.snap.playing&&s.id===state.snap.active;
  const card=el('div','rptv-station'+(playing?' playing':'')+(state.focus==='list'&&begin+i===state.index?' focused':''));card.dataset.tvId=s.id;
  const img=el('div','rptv-icon'),label=el('div','rptv-label'),mark=el('div','rptv-mark'),[base,extra]=parts(s.name);
  label.append(el('strong','',base));if(extra)label.append(el('small','',extra));
  const star=el('span','rptv-star'+(s.favorite?' on':'')+(state.popId===s.id?' pop':''),s.favorite?'★':'☆');mark.append(star);
  if(playing)mark.append(el('span','rptv-live','LIVE'));else if(!s.available)mark.append(el('span','rptv-unavailable','–'));
  card.append(img,label,mark);list.append(card);artInto(img,s.logos||[s.logo]);
 });
 if(!batch.length){const empty=el('div','rptv-label',state.snap.loading?'Nalagam postaje …':state.snap.directoryStatus|| (state.tab==='fav'?'Ni priljubljenih. Drži OK na izbrani postaji.':'Ni postaj.'));empty.style.gridColumn='1/-1';empty.style.gridRow='1/6';empty.style.textAlign='center';list.append(empty)}
 const page=$('rptv-page');page.replaceChildren();
 const total=Math.max(1,Math.ceil(state.stations.length/PAGE)),curr=Math.floor(begin/PAGE)+1;
 page.append(el('span','','‹'));const dots=el('div','rptv-dots');
 if(total<=18){for(let i=1;i<=total;i++)dots.append(el('i','rptv-dot'+(i===curr?' active':'')));}
 else {for(let i=Math.max(1,curr-4);i<=Math.min(total,curr+4);i++)dots.append(el('i','rptv-dot'+(i===curr?' active':'')));}
 page.append(dots,el('span','','›'),el('span','',curr+' / '+total+'  ·  '+state.stations.length+' postaj'));
 document.querySelectorAll('.rptv-tab').forEach(n=>{const i=Number(n.dataset.index);n.classList.toggle('active',i===(state.tab==='fav'?0:1));n.classList.toggle('focused',state.focus==='tabs'&&state.tabIndex===i)});
 state.popId='';
}
function refresh(){
 if(!api()){if(!$('rptv-root'))build();setText('rptv-title','Predvajalnik se pripravlja …');return}
 if(!$('rptv-root'))build();
 if(!state.mounted){api().mount?.();state.mounted=true}
 const snap=api().snapshot();state.snap=snap;
 const oldId=state.stations[state.index]?.id,oldCountry=state.country;
 state.country=snap.country;state.stations=sort(api().stations(state.tab),snap.country);
 if(oldId&&oldCountry===snap.country){const next=state.stations.findIndex(s=>s.id===oldId);if(next>=0)state.index=next}
 state.index=Math.max(0,Math.min(state.index,state.stations.length-1));
 const signature=JSON.stringify([state.tab,state.index,state.focus,state.tabIndex,state.stations.map(s=>[s.id,s.favorite,s.available,s.logo]),snap.playing,snap.active,snap.country,snap.loading]);
 if(signature!==state.signature){state.signature=signature;drawList()}
 const c=countries.find(x=>x[0]===snap.country)||countries[0];setText('rptv-country-tab',c[2]+' Države');
 const key=[snap.active,snap.cover,snap.logo].join('|');
 if(key!==state.artKey){state.artKey=key;artInto($('rptv-cover'),[snap.cover,snap.logo],true,key)}
 setText('rptv-title',snap.title||(!snap.name?'Izberi postajo':snap.status||''));
 setText('rptv-artist',snap.artist||'');setText('rptv-name',snap.name||'Radio+');
 if(snap.playing!==state.playing){state.playing=snap.playing;activity()}
 $('rptv-root').classList.toggle('rptv-playing',state.playing);bridge();fitCover();
}
function changed(){state.signature='';refresh();activity()}
function page(d){if(state.menu)return;if(state.full){showFull(false);activity();return}const next=Math.floor(state.index/PAGE)+d,total=Math.ceil(state.stations.length/PAGE);if(next>=0&&next<total){state.index=next*PAGE;state.focus='list'}changed()}
function move(dir){
 activity();
 if(state.full){if(dir==='up'||dir==='down')adjustBrightness(dir==='up'?1:-1);else{showFull(false);activity()}return true}
 if(state.menu){let next=state.countryIndex+(dir==='left'?-1:dir==='right'?1:dir==='up'?-2:2);state.countryIndex=Math.max(0,Math.min(countries.length-1,next));drawMenu();return true}
 if(state.focus==='tabs'){if(dir==='left')state.tabIndex=Math.max(0,state.tabIndex-1);else if(dir==='right'){if(state.tabIndex<2)state.tabIndex++;else state.focus='list'}else if(dir==='up'||dir==='down')state.focus='list';changed();return true}
 const row=state.index%ROWS,col=Math.floor((state.index%PAGE)/ROWS),len=state.stations.length;
 if(dir==='up'){if(row>0)state.index--;else if(state.index>=PAGE)state.index=Math.floor(state.index/PAGE)*PAGE-PAGE+col*ROWS+ROWS-1}
 else if(dir==='down'){if(row<ROWS-1&&state.index+1<len)state.index++;else if(row===ROWS-1){const next=(Math.floor(state.index/PAGE)+1)*PAGE;if(next<len)state.index=Math.min(len-1,next+col*ROWS)}}
 else if(dir==='right'&&col===0&&state.index+ROWS<len)state.index+=ROWS;
 else if(dir==='left'){if(col===1)state.index-=ROWS;else{state.focus='tabs';state.tabIndex=state.tab==='fav'?0:1}}
 changed();return true;
}
function select(){
 if(!api())return false;
 if(state.full){api().toggle();refresh();return true}
 if(state.menu){const c=countries[state.countryIndex];state.menu=false;state.tab='all';state.stations=[];state.tabIndex=1;state.index=0;state.focus='list';api().country(c[0]);drawMenu();changed();return true}
 if(state.focus==='tabs'){
  if(state.tabIndex===2){state.menu=true;state.countryIndex=Math.max(0,countries.findIndex(c=>c[0]===state.snap.country));drawMenu();activity();return true}
  state.tab=state.tabIndex===0?'fav':'all';state.stations=[];try{localStorage.setItem('radio_tv_tab_20',state.tab)}catch{}state.index=0;state.focus='list';changed();return true;
 }
 const s=state.stations[state.index];if(!s)return false;
 if(!api().select(s.id))notice('Ta postaja trenutno nima povezave za predvajanje.');
 changed();return true;
}
function favorite(){
 if(!api()||state.full||state.menu||state.focus!=='list')return false;
 const s=state.stations[state.index];if(!s)return false;
 const added=api().favorite(s.id);state.popId=s.id;notice(added?'★ Dodano med priljubljene':'Odstranjeno iz priljubljenih');changed();return true;
}
function back(){if(state.full){showFull(false);activity();return true}if(state.menu){state.menu=false;drawMenu();activity();return true}if(state.focus!=='list'){state.focus='list';changed();return true}return false}
function init(){
 if(renderStarted)return;renderStarted=true;
 let saved;try{saved=localStorage.getItem('radio_tv_tab_20')}catch{}
 state.tab=saved==='fav' ? 'fav':'all';
 build();refresh();setInterval(()=>{if(state.foreground)refresh()},700);setInterval(clock,10000);
 setInterval(()=>{if(state.full&&state.foreground){state.shift++;setShift()}},300000);
}
window.RadioTvNav={version:'2.4',move,page,select,favorite,back,foreground(on){state.foreground=on;$('rptv-root')?.classList.toggle('rptv-hidden',!on);lastScreen='';if(!on){clearTimeout(idleTimer);bridge()}else{refresh();activity()}},init};
if(document.readyState==='loading')document.addEventListener('DOMContentLoaded',init,{once:true});else init();
})();
