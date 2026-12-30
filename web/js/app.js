/**
 * NEXORA Web — interface and account workflows.
 * Message composition stays disabled until browser E2EE key management is implemented.
 */
let currentUser=null, currentConvId=null, pollTimer=null, googleSignInNonce=null, allConversations=[];
const $=(id)=>document.getElementById(id);
function showError(message){$("errorBox").textContent=message;$("errorBox").style.display="block";}
function hideError(){$("errorBox").style.display="none";}
function esc(value=""){return String(value).replace(/[&<>"']/g,c=>({"&":"&amp;","<":"&lt;",">":"&gt;",'"':"&quot;","'":"&#39;"}[c]));}
function nonce(){const b=crypto.getRandomValues(new Uint8Array(32));return [...b].map(x=>x.toString(16).padStart(2,"0")).join("");}
function initGoogleSignIn(){
 if(!window.google||!NEXORA_CONFIG.GOOGLE_CLIENT_ID){$("googleSignInContainer").textContent="ورود گوگل در دسترس نیست.";return;}
 googleSignInNonce=nonce();
 google.accounts.id.initialize({client_id:NEXORA_CONFIG.GOOGLE_CLIENT_ID,callback:handleGoogleCredential,nonce:googleSignInNonce,auto_select:false});
 google.accounts.id.renderButton($("googleSignInContainer"),{theme:"filled_blue",size:"large",shape:"pill",text:"signin_with",locale:"fa"});
}
async function handleGoogleCredential(response){
 hideError();const usedNonce=googleSignInNonce;googleSignInNonce=null;
 try{const data=await api.loginWithGoogle(response.credential,usedNonce);currentUser=data.user||data;enterApp();}
 catch(e){showError(e.message||"ورود ناموفق بود");googleSignInNonce=nonce();google.accounts.id.initialize({client_id:NEXORA_CONFIG.GOOGLE_CLIENT_ID,callback:handleGoogleCredential,nonce:googleSignInNonce});}
}
async function tryAutoLogin(){if(!api.token)return;try{const data=await api.me();currentUser={...(data.user||data),verified:!!data.verified};enterApp();}catch{api.setToken(null);}}
function enterApp(){
 $("authScreen").classList.add("hidden");$("mainApp").classList.remove("hidden");
 const name=currentUser.display_name||currentUser.name||currentUser.email||"کاربر";
 $("meName").textContent=name;$("meAvatar").textContent=name[0]||"N";$("meVerifiedBadge").classList.toggle("hidden",!currentUser.verified);
 loadConversations();loadProfile();
}
async function logout(){try{await api.logout();}catch{}currentUser=null;currentConvId=null;if(pollTimer)clearInterval(pollTimer);$("mainApp").classList.add("hidden");$("authScreen").classList.remove("hidden");}
$("logoutBtn").onclick=logout;
function showView(view){
 document.querySelectorAll(".tool-btn").forEach(b=>b.classList.toggle("active",b.dataset.view===view));
 $("chatList").classList.toggle("hidden",view!=="chats");$("chatSearchWrap").classList.toggle("hidden",view!=="chats");
 $("welcomePanel").classList.add("hidden");$("chatHeader").classList.add("hidden");$("messagesArea").classList.add("hidden");$("composer").classList.add("hidden");
 $("savedView").classList.toggle("hidden",view!=="saved");$("settingsView").classList.toggle("hidden",view!=="settings");
 if(view==="chats"){if(!currentConvId)$("welcomePanel").classList.remove("hidden");}
 if(view==="saved")loadSavedMessages();if(view==="settings")loadProfile();
}
document.querySelectorAll(".tool-btn").forEach(b=>b.onclick=()=>showView(b.dataset.view));
$("settingsBtn").onclick=()=>showView("settings");
$("welcomeNewChat").onclick=()=>openNewChat();
function openNewChat(){$("newChatModal").classList.remove("hidden");$("userSearchInput").focus();}
$("closeNewChat").onclick=()=>$("newChatModal").classList.add("hidden");
$("newChatModal").addEventListener("click",e=>{if(e.target===$("newChatModal"))$("newChatModal").classList.add("hidden");});
async function loadConversations(){
 try{const data=await api.getConversations();allConversations=data.conversations||[];renderConversations();}
 catch(e){$("chatList").innerHTML='<div class="empty-list">بارگذاری گفتگوها ناموفق بود.<br><small>'+esc(e.message)+'</small></div>';}
}
function renderConversations(){
 const term=$("searchInput").value.trim().toLowerCase();
 const list=allConversations.filter(c=>(c.title||c.participants||"گفتگوی خصوصی").toLowerCase().includes(term));
 if(!list.length){$("chatList").innerHTML='<div class="empty-list">هنوز گفتگویی ندارید.<br>برای شروع، روی «گفتگوی جدید» بزنید.</div>';return;}
 $("chatList").innerHTML="";
 list.forEach((c,i)=>{const title=c.title||c.participants||"گفتگوی خصوصی";const item=document.createElement("button");item.className="chat-item"+(currentConvId===c.id?" active":"");item.innerHTML='<span class="chat-avatar">'+esc(title[0]||"N")+'</span><span class="chat-meta"><span class="chat-name">'+esc(title)+'</span><span class="chat-preview">'+(c.kind==="group"?"گروه":"گفتگوی خصوصی")+'</span></span>';item.onclick=()=>openChat(c.id,title);$("chatList").appendChild(item);});
}
$("searchInput").addEventListener("input",renderConversations);
async function openChat(id,title){
 currentConvId=id;showView("chats");$("welcomePanel").classList.add("hidden");$("chatHeader").classList.remove("hidden");$("messagesArea").classList.remove("hidden");$("composer").classList.remove("hidden");
 $("chatTitle").textContent=title;$("headerAvatar").textContent=title[0]||"N";await loadMessages();
 if(pollTimer)clearInterval(pollTimer);pollTimer=setInterval(()=>{loadMessages();loadConversations();},NEXORA_CONFIG.POLL_INTERVAL);
 if(innerWidth<=800)$("sidebar").classList.add("hide");
}
$("backBtn").onclick=()=>{$("sidebar").classList.remove("hide");};
async function loadMessages(){
 if(!currentConvId)return;
 try{const data=await api.getMessages(currentConvId);const messages=(data.messages||[]).slice().reverse();const box=$("messagesArea");box.innerHTML="";
 if(!messages.length){box.innerHTML='<div class="empty-chat"><div class="big-icon">🔐</div><h3>گفتگو آماده است</h3><p>هنوز پیامی در این گفتگو ثبت نشده است.</p></div>';return;}
 messages.forEach(m=>{const own=m.sender_id===currentUser.id;const bubble=document.createElement("article");bubble.className="msg "+(own?"out":"in");bubble.innerHTML='<div class="encrypted-label">🔒 پیام رمزنگاری‌شده</div><div class="msg-meta">'+new Date(m.created_at).toLocaleString("fa-IR")+'</div>';box.appendChild(bubble);});
 box.scrollTop=box.scrollHeight;
 }catch(e){$("messagesArea").innerHTML='<div class="empty-list">دریافت پیام‌ها ناموفق بود: '+esc(e.message)+'</div>';}
}
$("userSearchForm").onsubmit=async e=>{
 e.preventDefault();const email=$("userSearchInput").value.trim();const results=$("userSearchResults");results.textContent="در حال جستجو...";
 try{const data=await api.searchUsers(email);const users=data.users||[];if(!users.length){results.textContent="کاربری با این ایمیل پیدا نشد؛ کاربر باید قبلاً وارد NEXORA شده باشد.";return;}
 results.innerHTML="";users.forEach(u=>{const row=document.createElement("div");row.className="user-result";row.innerHTML='<div><strong>'+esc(u.display_name)+'</strong><small>'+esc(u.email)+'</small></div><button class="primary-btn">شروع گفتگو</button>';row.querySelector("button").onclick=()=>startConversation(u);results.appendChild(row);});
 }catch(err){results.textContent="جستجو انجام نشد: "+err.message;}
};
async function startConversation(user){
 try{const data=await api.createConversation({kind:"direct",member_ids:[user.id]});$("newChatModal").classList.add("hidden");await loadConversations();await openChat(data.id,user.display_name||user.email);}
 catch(e){alert("ساخت گفتگو ناموفق بود: "+e.message);}
}
async function loadSavedMessages(){
 const list=$("savedList");list.innerHTML='<div class="empty-list">در حال بارگذاری...</div>';
 try{const data=await api.getSavedMessages();const rows=data.saved_messages||[];if(!rows.length){list.innerHTML='<div class="empty-list">هنوز یادداشتی ذخیره نکرده‌اید.</div>';return;}
 list.innerHTML="";rows.forEach(n=>{const card=document.createElement("article");card.className="saved-card";card.innerHTML='<div class="saved-card-top"><h3>'+esc(n.title||"یادداشت")+'</h3><button class="icon-btn delete-saved" title="حذف">🗑</button></div><p>'+esc(n.content)+'</p><small>'+new Date(n.created_at).toLocaleString("fa-IR")+'</small>';card.querySelector("button").onclick=async()=>{if(confirm("این یادداشت حذف شود؟")){await api.deleteSavedMessage(n.id);loadSavedMessages();}};list.appendChild(card);});
 }catch(e){list.innerHTML='<div class="empty-list">خطا در دریافت یادداشت‌ها: '+esc(e.message)+'</div>';}
}
$("addSavedBtn").onclick=()=>$("savedModal").classList.remove("hidden");
$("closeSavedModal").onclick=()=>$("savedModal").classList.add("hidden");
$("savedForm").onsubmit=async e=>{e.preventDefault();try{await api.createSavedMessage($("savedTitle").value.trim(),$("savedBody").value.trim());$("savedForm").reset();$("savedModal").classList.add("hidden");loadSavedMessages();}catch(err){alert("ذخیره نشد: "+err.message);}};
async function loadProfile(){
 try{const data=await api.getProfile();const p=data.profile||{};$("profileName").value=currentUser.display_name||"";$("profileEmail").value=currentUser.email||"";$("profileUsername").value=p.username||"";$("profileBio").value=p.bio||"";}
 catch(e){$("profileFeedback").textContent="دریافت نمایه ناموفق بود: "+e.message;}
}
$("profileForm").onsubmit=async e=>{e.preventDefault();const feedback=$("profileFeedback");try{await api.updateProfile({username:$("profileUsername").value.trim()||null,bio:$("profileBio").value.trim()});feedback.textContent="تغییرات ذخیره شد.";feedback.className="feedback success";}catch(err){feedback.textContent=err.message;feedback.className="feedback error";}};
window.addEventListener("load",()=>setTimeout(()=>{initGoogleSignIn();tryAutoLogin();},400));
