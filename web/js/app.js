/**
 * NEXORA Web App
 * ظاهر تلگرام + اتصال به API واقعی /v1
 */

let currentUser = null;
let currentConvId = null;
let pollTimer = null;
let lastMsgCount = 0;
let googleSignInNonce = null;

function showError(msg) {
  const el = document.getElementById("errorBox");
  el.textContent = msg;
  el.style.display = "block";
}

function hideError() {
  document.getElementById("errorBox").style.display = "none";
}

function escapeHtml(text) {
  const d = document.createElement("div");
  d.textContent = text;
  return d.innerHTML;
}

function generateNonce() {
  const array = new Uint8Array(32);
  crypto.getRandomValues(array);
  return Array.from(array, (b) => b.toString(16).padStart(2, "0")).join("");
}

function initGoogleSignIn() {
  if (!window.google || !NEXORA_CONFIG.GOOGLE_CLIENT_ID || NEXORA_CONFIG.GOOGLE_CLIENT_ID.includes("YOUR_")) {
    console.warn("Google Client ID not configured.");
    document.getElementById("googleSignInContainer").innerHTML = `
      <div style="color:var(--text2);font-size:13px;line-height:1.6;padding:12px;background:var(--input);border-radius:10px;">
        برای فعال شدن ورود با گوگل:<br>
        ۱. فایل <code>js/config.js</code> را باز کنید<br>
        ۲. <code>GOOGLE_CLIENT_ID</code> و <code>API_BASE</code> را تنظیم کنید
      </div>
    `;
    return;
  }

  googleSignInNonce = generateNonce();
  google.accounts.id.initialize({
    client_id: NEXORA_CONFIG.GOOGLE_CLIENT_ID,
    callback: handleGoogleCredential,
    nonce: googleSignInNonce,
    auto_select: false,
  });

  google.accounts.id.renderButton(
    document.getElementById("googleSignInContainer"),
    { theme: "filled_blue", size: "large", shape: "pill", text: "signin_with", locale: "fa" }
  );
}

async function handleGoogleCredential(response) {
  hideError();
  const idToken = response.credential;
  const nonce = googleSignInNonce;
  googleSignInNonce = null;
  if (!nonce) {
    showError("نشست ورود گوگل منقضی شده است؛ صفحه را تازه‌سازی کنید.");
    return;
  }
  try {
    const data = await api.loginWithGoogle(idToken, nonce);
    currentUser = data.user || data;
    enterApp();
  } catch (err) {
    showError(err.message || "ورود ناموفق بود");
    console.error(err);
  }
}

async function tryAutoLogin() {
  if (!api.token) return;
  try {
    currentUser = await api.me();
    enterApp();
  } catch {
    api.setToken(null);
  }
}

function enterApp() {
  document.getElementById("authScreen").classList.add("hidden");
  document.getElementById("mainApp").classList.remove("hidden");
  const name = currentUser.display_name || currentUser.name || currentUser.email || "کاربر";
  document.getElementById("meName").textContent = name;
  document.getElementById("meAvatar").textContent = name[0] || "?";
  loadConversations();
}

document.getElementById("logoutBtn").onclick = async () => {
  try { await api.logout(); } catch {}
  currentUser = null;
  currentConvId = null;
  if (pollTimer) clearInterval(pollTimer);
  document.getElementById("mainApp").classList.add("hidden");
  document.getElementById("authScreen").classList.remove("hidden");
};

async function loadConversations() {
  const list = document.getElementById("chatList");
  try {
    const data = await api.getConversations();
    const conversations = data.conversations || data || [];
    if (!conversations.length) {
      list.innerHTML = `<div class="empty-list">هنوز گفتگویی ندارید.</div>`;
      return;
    }
    list.innerHTML = "";
    const colors = ["#e17076", "#7bc862", "#65aadd", "#ee7aae", "#a695e7", "#f5b759", "#2AABEE"];
    conversations.forEach((c, i) => {
      const title = c.title || c.name || "گفتگو";
      const lastMsg = c.last_message || c.preview || "—";
      const time = c.updated_at || c.last_message_at
        ? new Date(c.updated_at || c.last_message_at).toLocaleTimeString("fa-IR", { hour: "2-digit", minute: "2-digit" })
        : "";
      const color = colors[i % colors.length];
      const el = document.createElement("div");
      el.className = `chat-item ${currentConvId === c.id ? "active" : ""}`;
      el.onclick = () => openChat(c.id, title, color);
      el.innerHTML = `
        <div class="chat-avatar" style="background:${color}">${title[0] || "?"}</div>
        <div class="chat-meta">
          <div class="chat-top-row">
            <div class="chat-name">${escapeHtml(title)}</div>
            <div class="chat-time">${time}</div>
          </div>
          <div class="chat-preview">${escapeHtml(lastMsg)}</div>
        </div>
      `;
      list.appendChild(el);
    });
  } catch (err) {
    list.innerHTML = `<div class="empty-list">خطا در بارگذاری گفتگوها<br><small>${escapeHtml(err.message)}</small></div>`;
  }
}

async function openChat(convId, title, color = "#2AABEE") {
  currentConvId = convId;
  lastMsgCount = 0;
  document.getElementById("chatHeader").classList.remove("hidden");
  document.getElementById("composer").classList.remove("hidden");
  document.getElementById("emptyState")?.remove();
  document.getElementById("chatTitle").textContent = title;
  document.getElementById("headerAvatar").textContent = title[0] || "?";
  document.getElementById("headerAvatar").style.background = color;
  document.getElementById("chatStatus").textContent = "—";
  await loadMessages(true);
  if (pollTimer) clearInterval(pollTimer);
  pollTimer = setInterval(() => {
    loadMessages(false);
    loadConversations();
  }, NEXORA_CONFIG.POLL_INTERVAL);
  if (window.innerWidth <= 800) {
    document.getElementById("sidebar").classList.add("hide");
  }
}

document.getElementById("backBtn")?.addEventListener("click", () => {
  document.getElementById("sidebar").classList.remove("hide");
});

async function loadMessages(forceScroll = false) {
  if (!currentConvId) return;
  try {
    const data = await api.getMessages(currentConvId);
    const messages = data.messages || data || [];
    if (!forceScroll && messages.length === lastMsgCount) return;
    lastMsgCount = messages.length;
    const box = document.getElementById("messagesArea");
    const nearBottom = box.scrollHeight - box.scrollTop - box.clientHeight < 130;
    box.innerHTML = `<div class="date-sep">امروز</div>`;
    messages.forEach((m) => {
      const isOut = (m.sender_id || m.user_id) === (currentUser.id || currentUser.user_id);
      const content = m.content || m.body || m.ciphertext || "[پیام رمزشده]";
      const time = new Date(m.created_at || m.timestamp || Date.now()).toLocaleTimeString("fa-IR", {
        hour: "2-digit", minute: "2-digit",
      });
      const div = document.createElement("div");
      div.className = `msg ${isOut ? "out" : "in"}`;
      div.innerHTML = `
        ${escapeHtml(content)}
        <div class="msg-meta">
          <span>${time}</span>
          ${isOut ? '<span class="ticks">✓✓</span>' : ""}
        </div>
      `;
      box.appendChild(div);
    });
    if (forceScroll || nearBottom) box.scrollTop = box.scrollHeight;
  } catch (err) {
    console.error("loadMessages:", err);
  }
}

document.getElementById("sendBtn").onclick = sendMessage;
document.getElementById("msgInput").addEventListener("keydown", (e) => {
  if (e.key === "Enter" && !e.shiftKey) {
    e.preventDefault();
    sendMessage();
  }
});

document.getElementById("msgInput").addEventListener("input", function () {
  this.style.height = "auto";
  this.style.height = Math.min(this.scrollHeight, 120) + "px";
});

async function sendMessage() {
  const input = document.getElementById("msgInput");
  const content = input.value.trim();
  if (!content || !currentConvId) return;
  input.value = "";
  input.style.height = "auto";
  try {
    await api.sendMessage(currentConvId, content);
    await loadMessages(true);
    await loadConversations();
  } catch (err) {
    alert("خطا در ارسال پیام: " + err.message);
  }
}

window.onload = () => {
  setTimeout(() => {
    initGoogleSignIn();
    tryAutoLogin();
  }, 400);
};
