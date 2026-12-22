const KEY="154af46672b74f4741d136d32601dd91";
const API="https://api.themoviedb.org/3/",IMG="https://image.tmdb.org/t/p/";
const fa=s=>String(s??"").replace(/\d/g,d=>"۰۱۲۳۴۵۶۷۸۹"[d]).replace(/\./g,"٫");
const esc=s=>String(s??"").replace(/[&<>"']/g,c=>({"&":"&amp;","<":"&lt;",">":"&gt;",'"':"&quot;","'":"&#39;"}[c]));
async function api(path,params={}){const u=new URL(API+path);u.searchParams.set("api_key",KEY);u.searchParams.set("language","fa-IR");Object.entries(params).forEach(([k,v])=>u.searchParams.set(k,v));const r=await fetch(u);if(!r.ok)throw new Error(r.status);return r.json()}
function norm(x,tv){return{id:x.id,tv:!!tv,title:x.title||x.name||x.original_title||x.original_name||"بدون نام",orig:x.original_title||x.original_name||"",year:(x.release_date||x.first_air_date||"").slice(0,4),poster:x.poster_path,backdrop:x.backdrop_path,rate:x.vote_average||0,overview:x.overview||""}}
function card(x){const t=norm(x,x._tv);return `<a class="tcard" href="title.html?id=${t.tv?"s":"m"}${t.id}">${t.poster?`<img loading="lazy" src="${IMG}w342${t.poster}" alt="">`:`<div class="noimg">FRAME</div>`}<div class="tinfo"><b>${esc(t.title)}</b><span>${fa(t.year)} · ${t.tv?"سریال":"فیلم"}${t.rate?` · ★ ${fa(t.rate.toFixed(1))}`:""}</span></div></a>`}
async function row(el,title,path,tv,params={}){el.innerHTML=`<div class="rowHead"><h2>${title}</h2></div><div class="rail"><div class="skel"></div><div class="skel"></div><div class="skel"></div><div class="skel"></div></div>`;try{const d=await api(path,params);const items=(d.results||[]).filter(x=>x.poster_path).slice(0,18);items.forEach(x=>x._tv=tv);el.querySelector(".rail").innerHTML=items.map(card).join("")||`<p class="empty">چیزی پیدا نشد.</p>`}catch(e){el.querySelector(".rail").innerHTML=`<p class="empty">بارگذاری نشد؛ اینترنت یا فیلترشکن را چک کن.</p>`}}
async function latestDownloads(){async function latest(repo,pre){const r=await fetch("https://api.github.com/repos/"+repo+"/releases?per_page=30");if(!r.ok)throw 0;const l=await r.json();return l.find(x=>!!x.prerelease===pre&&(x.assets||[]).some(a=>a.name.endsWith(".apk")))}function apply(kind,rel){if(!rel)return;const apk=rel.assets.find(a=>a.name.endsWith(".apk")),ver=fa(rel.tag_name.replace(/^v/,""));document.querySelectorAll('[data-dl="'+kind+'"]').forEach(a=>a.href=apk.browser_download_url);document.querySelectorAll('[data-ver="'+kind+'"]').forEach(e=>e.textContent=ver)}latest("mahd3v/Frame",false).then(r=>apply("phone",r)).catch(()=>{});latest("mahd3v/Frame",true).then(r=>apply("beta",r)).catch(()=>{});latest("mahd3v/FrameTV",false).then(r=>apply("tv",r)).catch(()=>{})}

/* --- live search suggestions --- */
function liveSuggest(input){
  const form=input.closest("form");if(!form||form.dataset.suggest)return;form.dataset.suggest="1";form.classList.add("suggestWrap");
  const box=document.createElement("div");box.className="suggest";box.hidden=true;box.setAttribute("role","listbox");form.appendChild(box);
  input.setAttribute("aria-expanded","false");input.setAttribute("aria-autocomplete","list");
  let timer=null,seq=0,active=-1,items=[];
  const cache=new Map();
  function close(){box.hidden=true;input.setAttribute("aria-expanded","false");active=-1}
  function open(){box.hidden=false;input.setAttribute("aria-expanded","true")}
  function render(list){
    items=list;active=-1;
    if(!list.length){box.innerHTML=`<div class="suggestMsg">چیزی پیدا نشد؛ اسم را جور دیگری بنویس.</div>`;open();return}
    box.innerHTML=list.map((x,i)=>{const t=norm(x,x._tv);return `<a class="suggestItem" role="option" data-i="${i}" href="title.html?id=${t.tv?"s":"m"}${t.id}">${t.poster?`<img loading="lazy" src="${IMG}w92${t.poster}" alt="">`:`<span class="suggestNo">F</span>`}<span class="suggestTxt"><b>${esc(t.title)}</b><span>${t.year?fa(t.year)+" · ":""}${t.tv?"سریال":"فیلم"}${t.rate?` · ★ ${fa(t.rate.toFixed(1))}`:""}</span></span></a>`}).join("");
    open();
  }
  async function run(q){
    const my=++seq;
    if(cache.has(q)){render(cache.get(q));return}
    box.innerHTML=`<div class="suggestMsg">در حال جستجو…</div>`;open();
    try{
      const [m,s]=await Promise.all([api("search/movie",{query:q,include_adult:false}),api("search/tv",{query:q,include_adult:false})]);
      if(my!==seq)return;
      const ql=q.toLowerCase();
      const score=x=>{const names=[x.title||x.name||"",x.original_title||x.original_name||""].map(n=>n.toLowerCase());return names.some(n=>n.startsWith(ql))?3:names.some(n=>n.split(/[\s:·-]+/).some(w=>w.startsWith(ql)))?2:names.some(n=>n.includes(ql))?1:0};
      const list=[...(m.results||[]).map(x=>({...x,_tv:false})),...(s.results||[]).map(x=>({...x,_tv:true}))]
        .sort((a,b)=>(score(b)-score(a))||((b.poster_path?1:0)-(a.poster_path?1:0))||((b.popularity||0)-(a.popularity||0))).slice(0,7);
      cache.set(q,list);render(list);
    }catch(e){if(my===seq){box.innerHTML=`<div class="suggestMsg">جستجو انجام نشد؛ اینترنت را چک کن.</div>`;open()}}
  }
  input.addEventListener("input",()=>{
    clearTimeout(timer);
    const q=input.value.trim();
    if([...q].length<2){seq++;close();return}
    timer=setTimeout(()=>run(q),220);
  });
  input.addEventListener("focus",()=>{if(items.length&&[...input.value.trim()].length>=2)open()});
  input.addEventListener("keydown",e=>{
    if(box.hidden)return;
    const links=[...box.querySelectorAll(".suggestItem")];
    if(e.key==="Escape"){close();return}
    if(!links.length)return;
    if(e.key==="ArrowDown"||e.key==="ArrowUp"){
      e.preventDefault();
      active=e.key==="ArrowDown"?(active+1)%links.length:(active-1+links.length)%links.length;
      links.forEach((a,i)=>a.classList.toggle("on",i===active));
    }else if(e.key==="Enter"&&active>=0){e.preventDefault();location.href=links[active].href}
  });
  document.addEventListener("click",e=>{if(!form.contains(e.target))close()});
}
function initSuggest(){document.querySelectorAll(".headSearch2 input[type=search],.searchBox input[type=search]").forEach(liveSuggest)}
if(document.readyState==="loading")document.addEventListener("DOMContentLoaded",initSuggest);else initSuggest();

/* --- باز کردن اپ فریم از سایت؛ اگر نصب نبود، صفحه دانلود --- */
function frameDeepPath(p){p=String(p||"").replace(/^\/+/,"");return p||"t"}
function frameIntentUrl(p){
  const path=frameDeepPath(p);
  const fallback=encodeURIComponent("https://doodkesh.tech/download.html");
  return "intent://"+path+"#Intent;scheme=frame;package=com.moviebox.app;"+
    "action=android.intent.action.VIEW;category=android.intent.category.BROWSABLE;"+
    "S.browser_fallback_url="+fallback+";end";
}
function openFrameApp(p){
  const path=frameDeepPath(p);
  if(/Android/i.test(navigator.userAgent)){location.href=frameIntentUrl(path);return}
  let gone=false;
  const cancel=()=>{gone=true};
  document.addEventListener("visibilitychange",cancel,{once:true});
  window.addEventListener("pagehide",cancel,{once:true});
  location.href="frame://"+path;
  setTimeout(()=>{if(!gone&&!document.hidden)location.href="download.html"},1600);
}
document.addEventListener("click",e=>{
  const a=e.target.closest&&e.target.closest("[data-open-app]");
  if(!a)return;
  e.preventDefault();
  openFrameApp(a.getAttribute("data-open-app"));
});
