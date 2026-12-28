/* پنل ادمین فریم — همه عملیات سمت سرور (Supabase RPC) بررسی می‌شود */
const admRoot=document.getElementById("admRoot");
let admState=null,admTab="dashboard",admCounts={};
const faDate=s=>{if(!s)return"—";try{return new Intl.DateTimeFormat("fa-IR",{dateStyle:"medium",timeStyle:"short"}).format(new Date(s))}catch(e){return s}};
const faDay=s=>{if(!s)return"—";try{return new Intl.DateTimeFormat("fa-IR",{day:"numeric",month:"short"}).format(new Date(s))}catch(e){return s}};
function toast(msg,err){let t=document.querySelector(".toast");if(!t){t=document.createElement("div");t.className="toast";document.body.appendChild(t)}
 t.textContent=msg;t.className="toast show"+(err?" err":"");clearTimeout(t._h);t._h=setTimeout(()=>t.classList.remove("show"),3400)}
async function rpc(name,body={}){const r=await acct.req("/rest/v1/rpc/"+name,{method:"POST",auth:true,body});
 if(!r.ok){const m=((r.j&&(r.j.message||r.j.hint))||r.t||"");
  if(m.includes("forbidden"))throw new Error("دسترسی نداری؛ این بخش فقط برای ادمین است");
  if(m.includes("cannot_demote_self"))throw new Error("نمی‌توانی نقش ادمین خودت را برداری یا خودت را مسدود کنی");
  if(m.includes("last_admin"))throw new Error("این آخرین ادمین است و نمی‌شود نقشش را برداشت");
  if(m.includes("not_found"))throw new Error("پیدا نشد؛ شاید قبلاً حذف شده باشد");
  throw new Error("انجام نشد؛ اینترنت را چک کن و دوباره تلاش کن")}
 return r.j}
function confirmBox(title,text,okLabel="انجام شود",withInput=null){return new Promise(res=>{
 const bg=document.createElement("div");bg.className="modalBg";
 bg.innerHTML=`<div class="modal"><h3>${esc(title)}</h3><p>${esc(text)}</p>
 ${withInput!==null?`<input id="cfInput" placeholder="${esc(withInput)}">`:""}
 <div class="rowBtns"><button class="btn small" id="cfOk">${esc(okLabel)}</button>
 <button class="miniBtn" id="cfCancel">انصراف</button></div></div>`;
 document.body.appendChild(bg);
 const done=v=>{bg.remove();res(v)};
 bg.querySelector("#cfCancel").onclick=()=>done(null);
 bg.onclick=e=>{if(e.target===bg)done(null)};
 bg.querySelector("#cfOk").onclick=()=>done(withInput!==null?bg.querySelector("#cfInput").value.trim():true);
 const inp=bg.querySelector("#cfInput");if(inp)inp.focus();})}
const roleFa=r=>r==="admin"?"ادمین":r==="moderator"?"ناظر":"کاربر";
const statusFa=s=>({new:"جدید",in_progress:"در حال بررسی",resolved:"حل‌شده",closed:"بسته‌شده",
 pending:"در انتظار",approved:"تأییدشده",rejected:"ردشده",done:"انجام‌شده",dismissed:"نادیده گرفته‌شده"}[s]||s);
const statusPill=s=>`<span class="pill ${s==="new"||s==="pending"?"red":s==="in_progress"||s==="approved"?"amber":s==="resolved"||s==="done"?"green":""}">${statusFa(s)}</span>`;
const TABS=[["dashboard","داشبورد"],["users","کاربرها"],["comments","نظرات"],["reports","گزارش نظرها"],
 ["ratings","امتیازها"],["lists","لیست‌های اشتراکی"],["announce","اعلان و بنر"],["versions","نسخه‌ها"],
 ["bugs","گزارش خطا"],["requests","درخواست فیلم"],["logs","فعالیت ادمین"]];
const MOD_TABS=["dashboard","comments","reports"];
function shell(){const isAdmin=admState.role==="admin";
 const tabs=TABS.filter(([k])=>isAdmin||MOD_TABS.includes(k));
 admRoot.innerHTML=`
 <div class="admHead"><div><h1>پنل <span class="r">ادمین</span> فریم</h1>
 <p>مدیریت کاربرها، نظرات، اعلان‌ها و نسخه‌های سایت و اپ.</p></div>
 <div class="admWho"><div><b>${esc(admState.display_name||admState.username||"")}</b><br>
 <span dir="ltr">@${esc(admState.username||"")}</span></div>
 <span class="roleBadge ${isAdmin?"":"mod"}">${roleFa(admState.role)}</span>
 <button class="miniBtn" id="admLogout">خروج</button></div></div>
 <div class="admLayout"><nav class="admNav">${tabs.map(([k,label])=>
  `<button data-tab="${k}" class="${admTab===k?"on":""}"><span>${label}</span>${
   admCounts[k]?`<span class="cnt">${fa(admCounts[k])}</span>`:""}</button>`).join("")}</nav>
 <section class="admMain" id="admMain"><div class="admCard"><p class="emptyBox">در حال بارگذاری…</p></div></section></div>`;
 document.getElementById("admLogout").onclick=()=>acct.logout();
 admRoot.querySelectorAll("[data-tab]").forEach(b=>b.onclick=()=>{admTab=b.dataset.tab;shell()});
 renderTab();}
function mainEl(){return document.getElementById("admMain")}
function fail(e){mainEl().innerHTML=`<div class="admCard"><p class="emptyBox">${esc(e.message||"خطا رخ داد")}</p></div>`}
async function renderTab(){const fn={dashboard:tabDashboard,users:tabUsers,comments:tabComments,
 reports:()=>tabInbox("reports"),ratings:tabRatings,lists:tabLists,announce:tabAnnounce,
 versions:tabVersions,bugs:()=>tabInbox("bugs"),requests:()=>tabInbox("requests"),logs:tabLogs}[admTab];
 try{await fn()}catch(e){fail(e)}}

async function tabDashboard(){const d=await rpc("admin_overview");
 admCounts={reports:d.open_comment_reports,bugs:d.open_bugs,requests:d.pending_requests};
 const stats=[[d.users_total,"کل کاربرها"],[d.users_today,"ثبت‌نام امروز"],[d.users_week,"ثبت‌نام این هفته"],
  [d.users_active_week,"فعال در ۷ روز گذشته"],[d.comments_total,"کل نظرات"],[d.ratings_total,"کل امتیازها"],
  [d.shared_lists,"لیست اشتراکی"],[d.users_banned,"کاربر مسدود"],[d.moderators,"ناظر"],[d.users_test,"کاربر تستی"]];
 const max=Math.max(1,...(d.registrations_14d||[]).map(x=>x.count));
 mainEl().innerHTML=`
 <div class="admCard"><h2>آمار کلی</h2><p class="sub">وضعیت زنده سایت و اپ فریم.</p>
 <div class="statGrid">${stats.map(([n,l])=>`<div class="stat"><b>${fa(n)}</b><span>${l}</span></div>`).join("")}
 <div class="stat hot"><b>${fa(d.open_bugs)}</b><span>گزارش خطای باز</span></div>
 <div class="stat hot"><b>${fa(d.pending_requests)}</b><span>درخواست فیلم در انتظار</span></div>
 <div class="stat hot"><b>${fa(d.open_comment_reports)}</b><span>گزارش نظر بررسی‌نشده</span></div></div></div>
 <div class="admCard"><h2>ثبت‌نام ۱۴ روز گذشته</h2>
 <div class="chart">${(d.registrations_14d||[]).map(x=>
  `<div class="bar" title="${fa(x.count)} ثبت‌نام"><i style="height:${Math.max(3,Math.round(x.count/max*100))}px"></i><span>${faDay(x.day)}</span></div>`).join("")}</div></div>
 <div class="admCard"><h2>تازه‌ترین کاربرها</h2>${(d.latest_users||[]).length?
  `<div class="tblWrap"><table class="admTbl"><tr><th>نام کاربری</th><th>نام نمایشی</th><th>نقش</th><th>ثبت‌نام</th></tr>
  ${d.latest_users.map(u=>`<tr><td dir="ltr">@${esc(u.username)}</td><td>${esc(u.display_name||"—")}</td>
  <td><span class="pill ${u.role==="admin"?"red":u.role==="moderator"?"blue":""}">${roleFa(u.role)}</span></td>
  <td class="mut">${faDate(u.created_at)}</td></tr>`).join("")}</table></div>`:
  `<p class="emptyBox">هنوز کاربری ثبت‌نام نکرده.</p>`}</div>
 <div class="admCard"><h2>تازه‌ترین نظرات</h2>${(d.latest_comments||[]).length?
  d.latest_comments.map(c=>`<div class="listItem"><div class="top"><b dir="ltr">@${esc(c.username)}</b>
  ${c.hidden?'<span class="pill red">مخفی</span>':""}<span class="mut small">${faDate(c.created_at)}</span></div>
  <div class="body">${esc(c.body)}</div></div>`).join(""):
  `<p class="emptyBox">هنوز نظری ثبت نشده.</p>`}</div>`;
 document.querySelectorAll(".admNav [data-tab]").forEach(b=>{const k=b.dataset.tab;
  b.querySelector(".cnt")?.remove();
  if(admCounts[k])b.insertAdjacentHTML("beforeend",`<span class="cnt">${fa(admCounts[k])}</span>`)});}

async function tabUsers(){mainEl().innerHTML=`
 <div class="admCard"><h2>مدیریت کاربرها</h2>
 <p class="sub">جستجو با نام کاربری، نام نمایشی یا ایمیل. نقش ناظر فقط نظرات و گزارش‌ها را مدیریت می‌کند؛ ادمین به همه‌چیز دسترسی دارد.</p>
 <div class="toolbar"><input type="search" id="uSearch" placeholder="جستجوی کاربر…">
 <select id="uFilter"><option value="all">همه کاربرها</option><option value="today">ثبت‌نام امروز</option>
 <option value="staff">ادمین و ناظر</option><option value="banned">مسدود</option><option value="test">تستی</option></select>
 <button class="miniBtn danger" id="delTest">حذف همه کاربرهای تستی</button></div>
 <div id="uList"><p class="emptyBox">در حال بارگذاری…</p></div></div>`;
 const load=async()=>{const q=document.getElementById("uSearch").value,f=document.getElementById("uFilter").value;
  const d=await rpc("admin_list_users",{p_search:q,p_filter:f,p_limit:100,p_offset:0});
  const box=document.getElementById("uList");
  if(!d.items.length){box.innerHTML=`<p class="emptyBox">کاربری پیدا نشد.</p>`;return}
  box.innerHTML=`<p class="mut small" style="margin-bottom:10px">${fa(d.total)} کاربر</p>
  <div class="tblWrap"><table class="admTbl"><tr><th>کاربر</th><th>ایمیل</th><th>نقش</th><th>وضعیت</th>
  <th>ثبت‌نام / آخرین ورود</th><th>فعالیت</th><th>عملیات</th></tr>
  ${d.items.map(u=>`<tr><td><b>${esc(u.display_name||u.username)}</b><br><span class="mut" dir="ltr">@${esc(u.username)}</span></td>
  <td class="mut" dir="ltr">${esc(u.email||"—")}</td>
  <td><span class="pill ${u.role==="admin"?"red":u.role==="moderator"?"blue":""}">${roleFa(u.role)}</span></td>
  <td>${u.is_banned?`<span class="pill red">مسدود</span>${u.ban_reason?`<br><span class="mut small">${esc(u.ban_reason)}</span>`:""}`:'<span class="pill green">فعال</span>'}
  ${u.is_test?' <span class="pill amber">تستی</span>':""}</td>
  <td class="mut small">${faDate(u.created_at)}<br>${u.last_sign_in_at?faDate(u.last_sign_in_at):"ورودی ثبت نشده"}</td>
  <td class="mut small">${fa(u.favorites_count)} علاقه‌مندی<br>${fa(u.comments_count)} نظر</td>
  <td><div class="rowBtns">
   <button class="miniBtn" data-act="role" data-id="${u.id}" data-name="${esc(u.username)}" data-role="${u.role}">تغییر نقش</button>
   ${u.is_banned?`<button class="miniBtn good" data-act="unban" data-id="${u.id}" data-name="${esc(u.username)}">رفع مسدودی</button>`
    :`<button class="miniBtn danger" data-act="ban" data-id="${u.id}" data-name="${esc(u.username)}">مسدود کن</button>`}
   <button class="miniBtn" data-act="test" data-id="${u.id}" data-name="${esc(u.username)}" data-test="${u.is_test}">${u.is_test?"حذف نشان تستی":"نشان تستی"}</button>
  </div></td></tr>`).join("")}</table></div>`;
  box.querySelectorAll("[data-act]").forEach(b=>b.onclick=async()=>{try{
   if(b.dataset.act==="ban"){const reason=await confirmBox("مسدود کردن کاربر",
     `حساب @${b.dataset.name} مسدود می‌شود و دیگر نمی‌تواند نظر بدهد یا گزارش ثبت کند.`,"مسدود شود","دلیل مسدودی (اختیاری)");
    if(reason===null)return;
    await rpc("admin_set_user",{p_user_id:b.dataset.id,p_is_banned:true,p_ban_reason:reason});toast("کاربر مسدود شد")}
   else if(b.dataset.act==="unban"){await rpc("admin_set_user",{p_user_id:b.dataset.id,p_is_banned:false});toast("مسدودی برداشته شد")}
   else if(b.dataset.act==="test"){await rpc("admin_set_user",{p_user_id:b.dataset.id,p_is_test:b.dataset.test!=="true"});toast("انجام شد")}
   else if(b.dataset.act==="role"){const next=b.dataset.role==="user"?"moderator":b.dataset.role==="moderator"?"admin":"user";
    const ok=await confirmBox("تغییر نقش",`نقش @${b.dataset.name} از «${roleFa(b.dataset.role)}» به «${roleFa(next)}» تغییر کند؟`,"تغییر کند");
    if(!ok)return;await rpc("admin_set_user",{p_user_id:b.dataset.id,p_role:next});toast("نقش تغییر کرد")}
   load()}catch(e){toast(e.message,true)}})};
 let t;document.getElementById("uSearch").oninput=()=>{clearTimeout(t);t=setTimeout(()=>load().catch(e=>toast(e.message,true)),350)};
 document.getElementById("uFilter").onchange=()=>load().catch(e=>toast(e.message,true));
 document.getElementById("delTest").onclick=async()=>{const ok=await confirmBox("حذف کاربرهای تستی",
  "همه حساب‌هایی که نشان «تستی» دارند برای همیشه حذف می‌شوند. این کار برگشت ندارد.","حذف شوند");
  if(!ok)return;try{const r=await rpc("admin_delete_test_users");toast(fa(r.deleted)+" حساب تستی حذف شد");load()}
  catch(e){toast(e.message,true)}};
 await load();}

async function tabComments(){mainEl().innerHTML=`
 <div class="admCard"><h2>مدیریت نظرات</h2>
 <p class="sub">نظر مخفی‌شده برای بقیه دیده نمی‌شود ولی حذف نمی‌شود؛ هر وقت خواستی می‌توانی برگردانی.</p>
 <div class="toolbar"><input type="search" id="cSearch" placeholder="جستجو در نظر یا نام کاربری…">
 <select id="cFilter"><option value="all">همه نظرات</option><option value="reported">گزارش‌شده</option>
 <option value="visible">قابل مشاهده</option><option value="hidden">مخفی</option></select></div>
 <div id="cList"><p class="emptyBox">در حال بارگذاری…</p></div></div>`;
 const load=async()=>{const items=await rpc("admin_list_comments",
   {p_search:document.getElementById("cSearch").value,p_filter:document.getElementById("cFilter").value,p_limit:80});
  const box=document.getElementById("cList");
  if(!items.length){box.innerHTML=`<p class="emptyBox">نظری پیدا نشد.</p>`;return}
  box.innerHTML=items.map(c=>`<div class="listItem"><div class="top">
   <b dir="ltr">@${esc(c.username)}</b>
   <a class="pill blue" href="title.html?id=${c.media_type==="tv"?"s":"m"}${c.tmdb_id}">صفحه اثر</a>
   ${c.spoiler?'<span class="pill amber">اسپویل</span>':""}
   ${c.hidden?'<span class="pill red">مخفی</span>':""}
   ${c.open_reports?`<span class="pill red">${fa(c.open_reports)} گزارش</span>`:""}
   <span class="mut small">${faDate(c.created_at)}</span></div>
   <div class="body">${esc(c.body)}</div>
   ${c.hidden_reason?`<p class="mut small">دلیل مخفی‌سازی: ${esc(c.hidden_reason)}</p>`:""}
   <div class="rowBtns" style="margin-top:10px">
   ${c.hidden?`<button class="miniBtn good" data-act="show" data-id="${c.id}">نمایش بده</button>`
    :`<button class="miniBtn" data-act="hide" data-id="${c.id}">مخفی کن</button>`}
   <button class="miniBtn danger" data-act="delete" data-id="${c.id}">حذف نظر</button></div></div>`).join("");
  box.querySelectorAll("[data-act]").forEach(b=>b.onclick=async()=>{try{
   if(b.dataset.act==="hide"){const reason=await confirmBox("مخفی کردن نظر",
     "این نظر برای بقیه دیده نمی‌شود.","مخفی شود","دلیل (اختیاری)");if(reason===null)return;
    await rpc("admin_set_comment",{p_id:+b.dataset.id,p_action:"hide",p_reason:reason});toast("نظر مخفی شد")}
   else if(b.dataset.act==="show"){await rpc("admin_set_comment",{p_id:+b.dataset.id,p_action:"show"});toast("نظر دوباره نمایش داده می‌شود")}
   else{const ok=await confirmBox("حذف نظر","نظر برای همیشه حذف می‌شود.","حذف شود");if(!ok)return;
    await rpc("admin_set_comment",{p_id:+b.dataset.id,p_action:"delete"});toast("نظر حذف شد")}
   load()}catch(e){toast(e.message,true)}})};
 let t;document.getElementById("cSearch").oninput=()=>{clearTimeout(t);t=setTimeout(()=>load().catch(e=>toast(e.message,true)),350)};
 document.getElementById("cFilter").onchange=()=>load().catch(e=>toast(e.message,true));
 await load();}

async function tabInbox(kind){const titles={bugs:["گزارش‌های خطا","گزارش‌هایی که کاربرها از صفحه پشتیبانی فرستاده‌اند."],
 requests:["درخواست فیلم و سریال","عنوان‌هایی که کاربرها درخواست کرده‌اند."],
 reports:["گزارش نظرها","نظرهایی که کاربرها گزارش کرده‌اند؛ از بخش نظرات می‌توانی مخفی یا حذفشان کنی."]};
 const statuses={bugs:["new","in_progress","resolved","closed"],
  requests:["pending","approved","done","rejected"],reports:["new","resolved","dismissed"]};
 const items=await rpc("admin_list_inbox",{p_kind:kind});
 mainEl().innerHTML=`<div class="admCard"><h2>${titles[kind][0]}</h2><p class="sub">${titles[kind][1]}</p>
 ${items.length?items.map(x=>`<div class="listItem"><div class="top">
  <b>${esc(kind==="reports"?"نظر @"+x.comment_username:x.title)}</b>${statusPill(x.status)}
  <span class="mut small">از <span dir="ltr">@${esc(x.username||"")}</span> · ${faDate(x.created_at)}</span>
  ${kind==="requests"?`<span class="pill">${x.kind==="tv"?"سریال":x.kind==="anime"?"انیمه":"فیلم"}${x.year?" · "+fa(x.year):""}</span>`:""}
  ${kind==="reports"&&x.comment_hidden?'<span class="pill red">نظر مخفی است</span>':""}</div>
  <div class="body">${esc(kind==="reports"?(x.comment_body||"")+(x.reason?"\nدلیل گزارش: "+x.reason:""):
    kind==="requests"?(x.note||""):(x.body||"")+(x.page?"\nصفحه: "+x.page:""))}</div>
  <div class="rowBtns" style="margin-top:10px">${statuses[kind].map(s=>
   `<button class="miniBtn" data-st="${s}" data-id="${x.id}" ${x.status===s?"disabled":""}>${statusFa(s)}</button>`).join("")}
  ${kind==="reports"?`<a class="miniBtn" href="title.html?id=${x.media_type==="tv"?"s":"m"}${x.tmdb_id}">صفحه اثر</a>`:""}
  </div></div>`).join(""):`<p class="emptyBox">موردی نیست.</p>`}</div>`;
 mainEl().querySelectorAll("[data-st]").forEach(b=>b.onclick=async()=>{try{
  await rpc("admin_set_inbox_status",{p_kind:kind,p_id:+b.dataset.id,p_status:b.dataset.st});
  toast("وضعیت عوض شد");renderTab()}catch(e){toast(e.message,true)}});}

async function tabRatings(){const d=await rpc("admin_ratings_overview");
 mainEl().innerHTML=`<div class="admCard"><h2>مدیریت امتیازها</h2>
 <p class="sub">کل رأی‌ها: <b>${fa(d.total)}</b>. اگر رأی جعلی یا تکراری دیدی، رأی‌های یک عنوان یا یک دستگاه را حذف کن.</p>
 <h3 style="margin-bottom:10px">پررأی‌ترین عنوان‌ها</h3>
 ${d.titles.length?`<div class="tblWrap"><table class="admTbl"><tr><th>عنوان</th><th>رأی</th><th>آخرین رأی</th><th>عملیات</th></tr>
 ${d.titles.map(t=>`<tr><td dir="ltr">${esc(t.title_key)}</td><td>${fa(t.votes)}</td>
 <td class="mut">${faDate(t.last_at)}</td>
 <td><button class="miniBtn danger" data-title="${esc(t.title_key)}">حذف رأی‌های این عنوان</button></td></tr>`).join("")}
 </table></div>`:`<p class="emptyBox">هنوز رأیی ثبت نشده.</p>`}</div>
 <div class="admCard"><h2>دستگاه‌های مشکوک</h2>
 <p class="sub">دستگاه‌هایی که به ۵ عنوان یا بیشتر رأی داده‌اند.</p>
 ${d.devices.length?`<div class="tblWrap"><table class="admTbl"><tr><th>دستگاه</th><th>رأی</th><th>آخرین رأی</th><th>عملیات</th></tr>
 ${d.devices.map(t=>`<tr><td dir="ltr" class="small">${esc(String(t.device_id).slice(0,28))}…</td><td>${fa(t.votes)}</td>
 <td class="mut">${faDate(t.last_at)}</td>
 <td><button class="miniBtn danger" data-device="${esc(t.device_id)}">حذف رأی‌های این دستگاه</button></td></tr>`).join("")}
 </table></div>`:`<p class="emptyBox">دستگاه مشکوکی نیست.</p>`}</div>`;
 mainEl().querySelectorAll("[data-title],[data-device]").forEach(b=>b.onclick=async()=>{
  const ok=await confirmBox("حذف رأی‌ها","این رأی‌ها برای همیشه حذف می‌شوند.","حذف شوند");if(!ok)return;
  try{const r=await rpc("admin_delete_ratings",
   b.dataset.title?{p_title_key:b.dataset.title}:{p_device_id:b.dataset.device});
   toast(fa(r.deleted)+" رأی حذف شد");renderTab()}catch(e){toast(e.message,true)}});}

async function tabLists(){const items=await rpc("admin_list_shared_lists");
 mainEl().innerHTML=`<div class="admCard"><h2>لیست‌های اشتراکی</h2>
 <p class="sub">لیست‌هایی که کاربرها با لینک عمومی منتشر کرده‌اند. لیست نامناسب را حذف کن؛ لینکش از کار می‌افتد.</p>
 ${items.length?`<div class="tblWrap"><table class="admTbl"><tr><th>صاحب لیست</th><th>نوع</th><th>عنوان‌ها</th><th>آخرین تغییر</th><th>عملیات</th></tr>
 ${items.map(x=>`<tr><td>${esc(x.owner_name||"—")}</td>
 <td><span class="pill">${x.kind==="watch"?"لیست تماشا":"علاقه‌مندی‌ها"}</span></td>
 <td>${fa(x.items_count)}</td><td class="mut">${faDate(x.updated_at)}</td>
 <td><div class="rowBtns"><a class="miniBtn" href="list.html?id=${esc(x.id)}" target="_blank" rel="noopener">مشاهده</a>
 <button class="miniBtn danger" data-del="${esc(x.id)}">حذف لیست</button></div></td></tr>`).join("")}
 </table></div>`:`<p class="emptyBox">لیست اشتراکی منتشر نشده.</p>`}</div>`;
 mainEl().querySelectorAll("[data-del]").forEach(b=>b.onclick=async()=>{
  const ok=await confirmBox("حذف لیست اشتراکی","لیست حذف و لینکش از کار می‌افتد.","حذف شود");if(!ok)return;
  try{await rpc("admin_delete_shared_list",{p_id:b.dataset.del});toast("لیست حذف شد");renderTab()}
  catch(e){toast(e.message,true)}});}

async function tabAnnounce(){const d=await rpc("admin_list_announcements");
 const b=d.banner||{};
 mainEl().innerHTML=`
 <div class="admCard"><h2>بنر بالای سایت</h2>
 <p class="sub">یک نوار اطلاع‌رسانی بالای همه صفحه‌های سایت. خاموشش کنی همان لحظه برداشته می‌شود.</p>
 <form class="admForm" id="bannerForm">
 <label>متن بنر<input id="bnText" maxlength="300" value="${esc(b.text||"")}" placeholder="مثلاً: نسخه تازه فریم منتشر شد"></label>
 <label>لینک (اختیاری)<input id="bnLink" dir="ltr" value="${esc(b.link||"")}" placeholder="https://frameapp.cv/download.html"></label>
 <div class="switchRow"><span>بنر نمایش داده شود</span><input type="checkbox" id="bnOn" ${b.enabled?"checked":""}></div>
 <div><button class="btn small" type="submit">ذخیره بنر</button></div></form></div>
 <div class="admCard"><h2>اعلان همگانی تازه</h2>
 <p class="sub">اعلان فعال بالای سایت به همه کاربرها نشان داده می‌شود و هر کاربر می‌تواند ببنددش.</p>
 <form class="admForm" id="annForm">
 <label>عنوان اعلان<input id="anTitle" maxlength="120" required placeholder="مثلاً: نسخه ۸٫۵ فریم آمد"></label>
 <label>متن اعلان<textarea id="anBody" maxlength="1000" placeholder="توضیح کوتاه…"></textarea></label>
 <label>لینک (اختیاری)<input id="anLink" dir="ltr" placeholder="https://frameapp.cv/download.html"></label>
 <div class="switchRow"><span>همین حالا فعال باشد</span><input type="checkbox" id="anOn" checked></div>
 <div><button class="btn small" type="submit">انتشار اعلان</button></div></form></div>
 <div class="admCard"><h2>اعلان‌های قبلی</h2>
 ${d.announcements.length?d.announcements.map(a=>`<div class="listItem"><div class="top">
  <b>${esc(a.title)}</b>${a.active?'<span class="pill green">فعال</span>':'<span class="pill">خاموش</span>'}
  <span class="mut small">${faDate(a.created_at)}</span></div>
  <div class="body">${esc(a.body||"")}</div>
  <div class="rowBtns" style="margin-top:10px">
  <button class="miniBtn" data-toggle="${a.id}" data-on="${a.active}">${a.active?"خاموش کن":"فعال کن"}</button>
  <button class="miniBtn danger" data-del="${a.id}">حذف</button></div></div>`).join("")
  :`<p class="emptyBox">اعلانی منتشر نشده.</p>`}</div>`;
 document.getElementById("bannerForm").onsubmit=async e=>{e.preventDefault();try{
  await rpc("admin_set_banner",{p_enabled:document.getElementById("bnOn").checked,
   p_text:document.getElementById("bnText").value,p_link:document.getElementById("bnLink").value});
  toast("بنر ذخیره شد")}catch(err){toast(err.message,true)}};
 document.getElementById("annForm").onsubmit=async e=>{e.preventDefault();try{
  await rpc("admin_save_announcement",{p_title:document.getElementById("anTitle").value,
   p_body:document.getElementById("anBody").value,p_link:document.getElementById("anLink").value,
   p_active:document.getElementById("anOn").checked});
  toast("اعلان منتشر شد");renderTab()}catch(err){toast(err.message,true)}};
 mainEl().querySelectorAll("[data-toggle]").forEach(btn=>btn.onclick=async()=>{
  const a=d.announcements.find(x=>x.id==btn.dataset.toggle);try{
  await rpc("admin_save_announcement",{p_id:a.id,p_title:a.title,p_body:a.body,p_link:a.link,
   p_active:btn.dataset.on!=="true"});toast("انجام شد");renderTab()}catch(err){toast(err.message,true)}});
 mainEl().querySelectorAll("[data-del]").forEach(btn=>btn.onclick=async()=>{
  const ok=await confirmBox("حذف اعلان","اعلان برای همیشه حذف می‌شود.","حذف شود");if(!ok)return;
  try{await rpc("admin_delete_announcement",{p_id:+btn.dataset.del});toast("اعلان حذف شد");renderTab()}
  catch(err){toast(err.message,true)}});}

async function tabVersions(){const d=await rpc("admin_list_announcements");
 const by={};(d.versions||[]).forEach(v=>by[v.platform]=v);
 const card=(platform,label)=>{const v=by[platform]||{};return `
 <div class="admCard"><h2>${label}</h2>
 <p class="sub">اگر «فعال» باشد، صفحه دانلود سایت همین نسخه و لینک را نشان می‌دهد؛
 اگر خاموش باشد، آخرین نسخه منتشرشده خودکار از گیت‌هاب خوانده می‌شود.</p>
 <form class="admForm" data-platform="${platform}">
 <div class="formRow"><label>شماره نسخه<input name="version" dir="ltr" value="${esc(v.version||"")}" placeholder="8.4.2"></label>
 <label>لینک دانلود مستقیم<input name="url" dir="ltr" value="${esc(v.download_url||"")}" placeholder="https://…/Frame.apk"></label></div>
 <label>تغییرات این نسخه<textarea name="changelog" placeholder="هر تغییر در یک خط…">${esc(v.changelog||"")}</textarea></label>
 <div class="switchRow"><span>این نسخه روی سایت فعال باشد</span>
 <input type="checkbox" name="active" ${v.active?"checked":""}></div>
 <div><button class="btn small" type="submit">ذخیره ${label}</button></div></form></div>`};
 mainEl().innerHTML=card("phone","نسخه گوشی")+card("tv","نسخه تلویزیون");
 mainEl().querySelectorAll("form[data-platform]").forEach(f=>f.onsubmit=async e=>{e.preventDefault();
  const fd=new FormData(f);try{
  await rpc("admin_save_version",{p_platform:f.dataset.platform,p_version:fd.get("version"),
   p_download_url:fd.get("url"),p_changelog:fd.get("changelog"),p_active:fd.get("active")==="on"});
  toast("نسخه ذخیره شد")}catch(err){toast(err.message,true)}});}

async function tabLogs(){const items=await rpc("admin_list_logs",{p_limit:100});
 const actFa=a=>({set_user:"تغییر کاربر",delete_test_users:"حذف کاربرهای تستی",
  comment_hide:"مخفی‌کردن نظر",comment_show:"نمایش نظر",comment_delete:"حذف نظر",
  delete_ratings:"حذف رأی‌ها",delete_shared_list:"حذف لیست اشتراکی",
  save_announcement:"اعلان",delete_announcement:"حذف اعلان",set_banner:"بنر سایت",
  save_version:"نسخه‌ها",inbox_bugs:"گزارش خطا",inbox_requests:"درخواست فیلم",
  inbox_reports:"گزارش نظر"}[a]||a);
 mainEl().innerHTML=`<div class="admCard"><h2>ثبت فعالیت ادمین</h2>
 <p class="sub">هر تغییر مهم پنل با نام انجام‌دهنده و زمانش اینجا ثبت می‌شود.</p>
 ${items.length?`<div class="tblWrap"><table class="admTbl"><tr><th>عملیات</th><th>انجام‌دهنده</th><th>هدف</th><th>جزئیات</th><th>زمان</th></tr>
 ${items.map(x=>`<tr><td><span class="pill">${esc(actFa(x.action))}</span></td>
 <td dir="ltr">@${esc(x.actor_name||"")}</td><td>${esc(x.target||"—")}</td>
 <td class="mut small">${esc(x.detail||"")}</td><td class="mut">${faDate(x.created_at)}</td></tr>`).join("")}
 </table></div>`:`<p class="emptyBox">هنوز فعالیتی ثبت نشده.</p>`}</div>`;}

function loginView(msg){admRoot.innerHTML=`
 <div class="loginBox"><div class="admCard">
 <h2>ورود به پنل ادمین</h2>
 <p class="sub">فقط حساب ادمین فریم به این پنل دسترسی دارد. با همان حساب اپ وارد شو.</p>
 ${msg?`<p class="pill red" style="margin-bottom:14px">${esc(msg)}</p>`:""}
 <form class="admForm" id="admLogin">
 <label>نام کاربری یا ایمیل<input id="alUser" dir="ltr" autocomplete="username" required></label>
 <label>رمز عبور<input id="alPass" type="password" dir="ltr" autocomplete="current-password" required></label>
 <button class="btn" type="submit">ورود</button></form></div></div>`;
 document.getElementById("admLogin").onsubmit=async e=>{e.preventDefault();
  const btn=e.target.querySelector("button");btn.disabled=true;btn.textContent="در حال ورود…";
  const err=await acct.login(document.getElementById("alUser").value,
   document.getElementById("alPass").value);
  if(err){loginView(err);return}boot()};}
async function boot(){
 if(!acct.user){loginView();return}
 admRoot.innerHTML=`<p class="emptyBox" style="padding:70px 0">در حال بررسی دسترسی…</p>`;
 try{admState=await rpc("my_account_state")}catch(e){
  loginView("بررسی دسترسی انجام نشد؛ اینترنت را چک کن و دوباره وارد شو");return}
 if(admState.is_banned){loginView("این حساب مسدود شده است.");return}
 if(!["admin","moderator"].includes(admState.role)){
  admRoot.innerHTML=`<div class="loginBox"><div class="admCard">
  <h2>دسترسی نداری</h2><p class="sub">حساب <span dir="ltr">@${esc(admState.username||"")}</span>
  ادمین یا ناظر فریم نیست. اگر حساب دیگری داری، خارج شو و با آن وارد شو.</p>
  <div class="rowBtns"><button class="btn small" id="admOut">خروج از این حساب</button>
  <a class="miniBtn" href="./">برگشت به سایت</a></div></div></div>`;
  document.getElementById("admOut").onclick=()=>acct.logout();return}
 shell();}
boot();
