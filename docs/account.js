
/* حساب کاربری فریم روی سایت؛ همان حساب اپ */
const FRAME_HOST="frameapp.cv";
const ACCOUNT_URL="https://account."+FRAME_HOST+"/";
const SB_URL="https://scnqbiytlodrsazuyuih.supabase.co",SB_KEY="sb_publishable_5z79A8cu1kj4vDxoa9rXVw_Sx5kpIlu";
const acct={
 get s(){try{const l=JSON.parse(localStorage.getItem("frame_session")||"null");if(l)return l;
   const m=document.cookie.match(/(?:^|; )frame_session=([^;]*)/);
   return m?JSON.parse(decodeURIComponent(m[1])):null}catch(e){return null}},
 set s(v){try{v?localStorage.setItem("frame_session",JSON.stringify(v)):localStorage.removeItem("frame_session")}catch(e){}
  if(location.hostname===FRAME_HOST||location.hostname.endsWith("."+FRAME_HOST)){
   document.cookie="frame_session="+(v?encodeURIComponent(JSON.stringify(v)):"")+
    "; Domain=."+FRAME_HOST+"; Path=/; Max-Age="+(v?2592000:0)+"; Secure; SameSite=Lax"}},
 get user(){return this.s&&this.s.user},
 async fetchT(url,opt={}){const c=new AbortController();const t=setTimeout(()=>c.abort(),12000);
  try{return await fetch(url,{...opt,signal:c.signal})}finally{clearTimeout(t)}},
 async req(path,opt={}){const h={"apikey":SB_KEY,"Content-Type":"application/json",...(opt.headers||{})};
  if(opt.auth&&this.s)h.Authorization="Bearer "+this.s.access_token;
  else h.Authorization="Bearer "+SB_KEY;
  if(opt.prefer)h.Prefer=opt.prefer;
  const send=()=>this.fetchT(SB_URL+path,{method:opt.method||"GET",headers:h,body:opt.body?JSON.stringify(opt.body):undefined});
  let r;
  try{r=await send();
   if(r.status===401&&opt.auth&&this.s){
    if(await this.refresh()){h.Authorization="Bearer "+this.s.access_token;r=await send();}
    else if(this.lastNetErr)return{ok:false,code:0,j:null,t:""};
   }
  }catch(e){this.lastNetErr=true;return{ok:false,code:0,j:null,t:""}}
  this.lastNetErr=false;
  const t=await r.text();let j=null;try{j=JSON.parse(t)}catch(e){}
  return{ok:r.ok,code:r.status,j,t}},
 async refresh(){if(!this.s||!this.s.refresh_token)return false;
  let r;
  try{r=await this.fetchT(SB_URL+"/auth/v1/token?grant_type=refresh_token",{method:"POST",
   headers:{"apikey":SB_KEY,"Content-Type":"application/json"},
   body:JSON.stringify({refresh_token:this.s.refresh_token})});}
  catch(e){this.lastNetErr=true;return false}
  if(!r.ok){this.s=null;return false}this.s=await r.json();return true},
 err(r){const m=((r.j&&(r.j.msg||r.j.message||r.j.error_description||r.j.error))||r.t||"").toLowerCase();
  if(m.includes("invalid login"))return"نام کاربری یا رمز عبور اشتباه است؛ اگر در اپ ایمیل بازیابی ثبت کرده‌ای، اینجا با همان ایمیل وارد شو";
  if(m.includes("already registered")||m.includes("already exists"))return"این ایمیل قبلاً ثبت شده؛ وارد شو یا ایمیل دیگری بده";
  if(m.includes("duplicate")||m.includes("unique")||m.includes("database error"))return"این نام کاربری یا ایمیل قبلاً گرفته شده؛ دیگری انتخاب کن";
  if(m.includes("password"))return"رمز عبور حداقل ۶ حرف باشد";
  return"انجام نشد؛ اینترنت را چک کن و دوباره تلاش کن"},
 norm(u){return u.replace(/[۰-۹]/g,d=>"۰۱۲۳۴۵۶۷۸۹".indexOf(d)).replace(/[٠-٩]/g,d=>"٠١٢٣٤٥٦٧٨٩".indexOf(d))
  .replace(/[\s\u200c\u200f\ufeff]/g,"").toLowerCase().replace(/^@/,"")},
 valid(u,p){if(!/^[a-z0-9_]{3,20}$/.test(u))return"نام کاربری باید ۳ تا ۲۰ حرف انگلیسی کوچک، عدد یا _ باشد";
  if(p.length<6)return"رمز عبور حداقل ۶ حرف باشد";return null},
 validEmail(e){return /^[^@\s]+@[^@\s]+\.[^@\s]+$/.test(e)&&!e.endsWith("@frame.app")},
 remember(u,e){try{const m=JSON.parse(localStorage.getItem("frame_user_email")||"{}");
  m[u]=e;localStorage.setItem("frame_user_email",JSON.stringify(m))}catch(x){}},
 remembered(u){try{return JSON.parse(localStorage.getItem("frame_user_email")||"{}")[u]||""}catch(x){return""}},
 async register(u,email,p,name){u=this.norm(u);email=this.norm(email);
  const v=this.valid(u,p);if(v)return v;
  if(["admin","administrator","frame","frameapp","frame_app","support","moderator","mod",
   "root","system","official","staff","owner","supabase","google","apple","netflix",
   "help","info","security"].includes(u))
   return"این نام کاربری رزرو مدیریت فریم است؛ نام دیگری انتخاب کن";
  if(!this.validEmail(email))return"ایمیل واقعی را درست وارد کن";
  const av=await this.req("/rest/v1/rpc/username_available",{method:"POST",body:{p_username:u}});
  if(av.ok&&av.t.trim()==="false")return"این نام کاربری قبلاً گرفته شده؛ نام دیگری انتخاب کن";
  const r=await this.req("/auth/v1/signup?redirect_to="+encodeURIComponent(ACCOUNT_URL),{method:"POST",body:{email,password:p,
   data:{username:u,display_name:(name||"").trim()||u}}});
  if(!r.ok)return this.err(r);
  if(!r.j||!r.j.access_token){const ids=r.j&&r.j.user&&r.j.user.identities;
   return(ids&&ids.length===0)?"این ایمیل قبلاً ثبت شده؛ وارد شو یا ایمیل دیگری بده"
    :"حساب ساخته شد؛ ایمیلت را برای تأیید چک کن و بعد وارد شو"}
  this.s=r.j;this.remember(u,email);await this.ensureProfile(u,name);await refreshAccountState();updateFrameHeader();return null},
 async login(u,p){const inp=this.norm(u);
  if(inp.includes("@")){
   if(!this.validEmail(inp)&&!inp.endsWith("@frame.app"))return"ایمیل را درست وارد کن";
   return this.loginEmail(inp,p)}
  if(!/^[a-z0-9_]{3,20}$/.test(inp))return"نام کاربری را درست وارد کن";
  // حساب‌های تازه با ایمیل واقعی ساخته می‌شوند؛ ایمیل از روی نام کاربری و رمز پیدا می‌شود
  const rpc=await this.req("/rest/v1/rpc/login_email_for_username",
   {method:"POST",body:{p_username:inp,p_password:p}});
  const found=rpc.ok&&typeof rpc.j==="string"?rpc.j:"";
  if(found)return this.loginEmail(found,p,inp);
  const remembered=this.remembered(inp);
  if(remembered){const e=await this.loginEmail(remembered,p,inp);if(!e)return null}
  return this.loginEmail(inp+"@frame.app",p,inp)},
 async loginEmail(email,p,username){const r=await this.req("/auth/v1/token?grant_type=password",
   {method:"POST",body:{email,password:p}});
  if(!r.ok||!r.j||!r.j.access_token)return this.err(r);
  this.s=r.j;
  const meta=(this.user&&this.user.user_metadata)||{};
  const u=username||meta.username||"";
  const prof=await this.ensureProfile(u||email.split("@")[0].replace(/[^a-z0-9_]/g,"").slice(0,20),"");
  const realU=(prof&&prof.username)||u;
  if(realU&&!email.endsWith("@frame.app"))this.remember(realU,email);
  const st=await refreshAccountState();
  if(st&&st.is_banned){this.s=null;updateFrameHeader();
   return"حسابت مسدود شده است"+(st.ban_reason?"؛ دلیل: "+st.ban_reason:"")}
  updateFrameHeader();
  return null},
 async recover(email){const e=this.norm(email);
  if(!/^[^@\s]+@[^@\s]+\.[^@\s]+$/.test(e)||e.endsWith("@frame.app"))return"ایمیل واقعی حسابت را وارد کن";
  const r=await this.req("/auth/v1/recover?redirect_to="+encodeURIComponent(ACCOUNT_URL),
   {method:"POST",body:{email:e}});
  return r.ok?null:this.err(r)},
 async resetPassword(token,p){if(p.length<6)return"رمز عبور حداقل ۶ حرف باشد";
  let r;
  try{r=await this.fetchT(SB_URL+"/auth/v1/user",{method:"PUT",
   headers:{"apikey":SB_KEY,"Authorization":"Bearer "+token,"Content-Type":"application/json"},
   body:JSON.stringify({password:p})});}
  catch(e){return"ارتباط برقرار نشد؛ اینترنت را چک کن و دوباره تلاش کن"}
  return r.ok?null:"لینک بازیابی معتبر نیست یا منقضی شده؛ دوباره درخواست بده"},
 async logout(){try{await this.req("/auth/v1/logout",{method:"POST",auth:true})}catch(e){}
  this.s=null;try{localStorage.removeItem("frame_role");localStorage.removeItem("frame_name")}catch(e){}
  updateFrameHeader();location.href=ACCOUNT_URL},
 async ensureProfile(u,name){if(!this.user)return;
  const r=await this.req("/rest/v1/profiles?id=eq."+this.user.id+"&select=id,username,display_name,avatar",{auth:true});
  if(r.ok&&Array.isArray(r.j)&&r.j[0])return r.j[0];
  const ins=await this.req("/rest/v1/profiles",{method:"POST",auth:true,prefer:"return=representation",
   body:{id:this.user.id,username:u,display_name:(name||"").trim()||u}});
  return ins.j&&ins.j[0]},
 async profile(){if(!this.user)return null;
  const r=await this.req("/rest/v1/profiles?id=eq."+this.user.id+
   "&select=id,username,display_name,avatar,favorites,continue_watching",{auth:true});
  return(r.ok&&r.j&&r.j[0])||null},
 async patch(body){const r=await this.req("/rest/v1/profiles?id=eq."+this.user.id,
  {method:"PATCH",auth:true,prefer:"return=representation",body});
  return r.ok?null:this.err(r)},
 deviceId(){let id=localStorage.getItem("frame_device");
  if(!id){id=(crypto.randomUUID?crypto.randomUUID():"web-"+Date.now()+"-"+Math.random().toString(36).slice(2));
   localStorage.setItem("frame_device",id)}return id}
};
/* روی ساب‌دامنه حساب، لینک‌های سایت به دامنه اصلی بروند */
if(location.hostname==="account.frameapp.cv"){
 document.addEventListener("click",e=>{
  const a=e.target.closest&&e.target.closest("a[href]");if(!a)return;
  const h=a.getAttribute("href");
  if(!h||h.startsWith("#")||h.startsWith("http")||h.startsWith("frame:")||a.hasAttribute("data-open-app"))return;
  if(/^(account\.html)?([?#].*)?$/.test(h))return;
  e.preventDefault();location.href="https://"+FRAME_HOST+"/"+h.replace(/^\.\//,"");},true);
}
/* دکمه حساب در هدر همه صفحه‌ها؛ بعد از ورود/خروج همان لحظه به‌روز می‌شود */
function frameAccountName(){
 try{const n=localStorage.getItem("frame_name");if(n)return n}catch(e){}
 const m=(acct.user&&acct.user.user_metadata)||{};
 return m.display_name||m.username||""}
async function refreshAccountState(){
 if(!acct.user)return null;
 try{const st=await acct.req("/rest/v1/rpc/my_account_state",{method:"POST",auth:true,body:{}});
  if(st.ok&&st.j){try{localStorage.setItem("frame_role",st.j.role||"user");
    const n=st.j.display_name||st.j.username||"";if(n)localStorage.setItem("frame_name",n)}catch(x){}
   return st.j}}catch(x){}
 return null}
function updateFrameHeader(){
 const btns=document.querySelector(".brandBtns")||document.querySelector(".navlinks");
 if(!btns)return;
 const pill=btns.classList.contains("brandBtns");
 let a=document.getElementById("acctBtn");
 if(!a){a=document.createElement("a");a.id="acctBtn";btns.appendChild(a)}
 a.href=ACCOUNT_URL;a.className=pill?"pillBtn":"";
 const name=acct.user?frameAccountName():"";
 a.textContent=acct.user?(name?name+" · حساب من":"حساب من"):"ورود / ثبت‌نام";
 let role="";try{role=localStorage.getItem("frame_role")||""}catch(e){}
 const staff=!!acct.user&&(role==="admin"||role==="moderator");
 let b=document.getElementById("admBtn");
 if(staff&&!b){b=document.createElement("a");b.id="admBtn";const lo=document.getElementById("logoutBtnHdr");lo?btns.insertBefore(b,lo):btns.appendChild(b)}
 if(b){if(staff){b.href=location.hostname==="account.frameapp.cv"?"https://"+FRAME_HOST+"/admin.html":"admin.html";
   b.className=pill?"pillBtn red":"";b.textContent="پنل ادمین";b.style.display=""}
  else b.remove()}
 let out=document.getElementById("logoutBtnHdr");
 if(acct.user&&!out){out=document.createElement("button");out.id="logoutBtnHdr";out.type="button";
  out.onclick=()=>acct.logout();btns.appendChild(out)}
 if(out){if(acct.user){out.className=pill?"pillBtn":"";out.textContent="خروج";out.style.display=""}
  else out.remove()}
 const foot=document.querySelector(".footLinks");
 if(foot&&!foot.querySelector('a[href$="support.html"]')){
  const sa=document.createElement("a");
  sa.href=location.hostname==="account.frameapp.cv"?"https://"+FRAME_HOST+"/support.html":"support.html";
  sa.textContent="پشتیبانی";foot.appendChild(sa);}}
window.updateFrameHeader=updateFrameHeader;
window.refreshAccountState=refreshAccountState;
document.addEventListener("DOMContentLoaded",async()=>{
 updateFrameHeader();
 if(acct.user){await refreshAccountState();updateFrameHeader()}});
