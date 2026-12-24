/* Local catalogue and view adapter. The native foreground service owns all audio. */
(()=>{
'use strict';
const get=(k,d)=>{try{return JSON.parse(localStorage.getItem(k))??d}catch{return d}};
const put=(k,v)=>{try{localStorage.setItem(k,JSON.stringify(v))}catch{}};
const all=new Map((window.RADIO_CATALOG||[]).map(s=>[s.id,s]));
let favorites=get('tv24_favorites',[]),favRows=get('tv24_favorite_rows',{}),country='SI',rows=[...all.values()],loading=false,req=0,notice='';
let cached=get('tv24_directory_cache',{});
for(const s of Object.values(favRows))if(s?.id&&!all.has(s.id))all.set(s.id,s);
function update(){window.RadioTvNav?.refresh?.()}
function isUrl(x){try{return ['http:','https:'].includes(new URL(x).protocol)}catch{return false}}
function normalize(s){return String(s||'').normalize('NFD').replace(/[\u0300-\u036f]/g,'').toLowerCase().replace(/[^a-z0-9]+/g,' ').trim()}
function foreign(data){
 const seen=new Set(),out=[];
 for(const x of data.slice(0,400)){
  if(!x.name||!x.stationuuid)continue;
  const urls=[...new Set([x.url_resolved,x.url].filter(isUrl))];
  if(!urls.length)continue;
  const code=x.countrycode||'ALL',key=code+':'+normalize(x.name);
  if(seen.has(key))continue;seen.add(key);
  // Known Slovenian channels always use the supplied local data.
  if(code==='SI'&&[...all.values()].some(s=>s.country==='SI'&&normalize(s.name)===normalize(x.name)))continue;
  const logo=String(x.favicon||'').startsWith('https://')?x.favicon:'';
  const s={id:'rb-'+x.stationuuid,name:x.name.trim(),country:code,popularity:Math.max(Number(x.clickcount)||0,0),logo,logos:[logo].filter(Boolean),urls};
  out.push(s);all.set(s.id,s);
 }
 return out;
}
function setCountry(code){
 if(!['SI','HR','AT','DE','IT','GB','US','ALL'].includes(code))return;
 country=code;notice='';const id=++req;
 if(code==='SI'){rows=window.RADIO_CATALOG.slice();loading=false;return}
 rows=foreign(cached[code]?.data||[]);if(code==='ALL')rows=[...rows,...window.RADIO_CATALOG];loading=true;
 try{window.RadioNative.loadDirectory(code,id)}catch{loading=false;notice='Imenik ni dosegljiv'}
}
window.RadioDirectoryResult=(id,data,error)=>{
 if(id!==req)return;
 loading=false;
 if(Array.isArray(data)&&data.length){rows=foreign(data);if(country==='ALL')rows=[...rows,...window.RADIO_CATALOG];cached[country]={data:data.slice(0,400),time:Date.now()};put('tv24_directory_cache',cached)}
 else if(!rows.length)notice=error||'Imenik ni dosegljiv';
};
function readSnapshot(){
 let snap={};
 try{snap=JSON.parse(window.RadioNative.snapshot())||{}}catch{}
 const current=all.get(snap.active);
 return {...snap,country,loading,directoryStatus:notice,logo:snap.logo||current?.logo||''};
}
window.RadioPlusTV=Object.freeze({
 version:'2.4',mount(){},
 stations(tab='all'){
  const group=tab==='fav'?favorites.map(id=>all.get(id)).filter(Boolean):rows;
  return group.map(s=>({...s,available:!!s.urls?.length,favorite:favorites.includes(s.id)}));
 },
 snapshot:readSnapshot,
 country:setCountry,
 select(id){const s=all.get(id);if(!s?.urls?.length)return false;try{window.RadioNative.select(JSON.stringify(s));return true}catch{return false}},
 toggle(){try{window.RadioNative.toggle()}catch{}},
 favorite(id){const s=all.get(id);if(!s)return false;const i=favorites.indexOf(id);
  if(i>=0){favorites.splice(i,1);delete favRows[id]}else{favorites.push(id);favRows[id]=s}
  put('tv24_favorites',favorites);put('tv24_favorite_rows',favRows);return i<0;
 }
});
})();
