import { initializeApp } from "https://www.gstatic.com/firebasejs/10.14.1/firebase-app.js";
import {
  getAuth, onAuthStateChanged, signInWithEmailAndPassword,
  createUserWithEmailAndPassword, signOut, GoogleAuthProvider,
  signInWithPopup, linkWithPopup, reauthenticateWithPopup, unlink
} from "https://www.gstatic.com/firebasejs/10.14.1/firebase-auth.js";
import {
  getFirestore, collection, doc, getDocs, setDoc, addDoc,
  query, where, orderBy, onSnapshot, serverTimestamp
} from "https://www.gstatic.com/firebasejs/10.14.1/firebase-firestore.js";
import { firebaseConfig } from "./firebase-config.js";

const $ = (id) => document.getElementById(id);
const authView = $("auth-view");
const appView = $("app-view");
const authStatus = $("auth-status");
const chatStatus = $("chat-status");
const messageStatus = $("message-status");
const SETTINGS_KEY = "nexora.web.preferences.v1";
const FAVORITES_KEY = "nexora.web.favorites.v1";
const defaultSettings = { theme: "midnight", accentColor: "#8d82ff", wallpaper: "plain", compact: false, hideEmail: false, hidePreview: false, reduceMotion: false, fontSize: 100 };

let auth;
let db;
let currentUser = null;
let chatsUnsubscribe = null;
let messagesUnsubscribe = null;
let selectedChat = null;
let chatsCache = [];
let activeFilter = "all";
let favorites = loadFavorites();
let settings = loadSettings();

function safeRead(key, fallback) {
  try { const raw = localStorage.getItem(key); return raw ? JSON.parse(raw) : fallback; }
  catch { return fallback; }
}
function safeWrite(key, value) {
  try { localStorage.setItem(key, JSON.stringify(value)); } catch { /* Storage may be disabled. */ }
}
function loadSettings() {
  const saved = safeRead(SETTINGS_KEY, {});
  return { ...defaultSettings, ...(saved && typeof saved === "object" ? saved : {}) };
}
function loadFavorites() {
  const saved = safeRead(FAVORITES_KEY, []);
  return Array.isArray(saved) ? saved.filter((id) => typeof id === "string") : [];
}
function applySettings() {
  const resolvedTheme = settings.theme === "system" ? (window.matchMedia?.("(prefers-color-scheme: light)").matches ? "light" : "midnight") : settings.theme;
  document.documentElement.dataset.theme = resolvedTheme;
  document.documentElement.style.setProperty("--accent", settings.accentColor);
  document.documentElement.style.setProperty("--accent-strong", settings.accentColor);
  document.documentElement.style.setProperty("--accent-soft", `${settings.accentColor}22`);
  document.documentElement.dataset.wallpaper = settings.wallpaper;
  document.documentElement.dataset.reduceMotion = String(Boolean(settings.reduceMotion));
  document.documentElement.dataset.compact = String(Boolean(settings.compact));
  document.documentElement.style.setProperty("--font-scale", String(settings.fontSize / 100));
  $("user-email").textContent = settings.hideEmail ? "ایمیل پنهان شده" : (currentUser?.email || "حساب NEXORA");
}
function syncSettingsControls() {
  $("theme-select").value = settings.theme;
  $("accent-color").value = /^#[0-9a-f]{6}$/i.test(settings.accentColor) ? settings.accentColor : defaultSettings.accentColor;
  $("wallpaper-select").value = settings.wallpaper;
  $("compact-toggle").checked = Boolean(settings.compact);
  $("hide-email-toggle").checked = Boolean(settings.hideEmail);
  $("hide-preview-toggle").checked = Boolean(settings.hidePreview);
  $("reduce-motion-toggle").checked = Boolean(settings.reduceMotion);
  $("font-size").value = String(settings.fontSize);
  $("font-size-value").textContent = new Intl.NumberFormat("fa-IR").format(settings.fontSize) + "٪";
}
function showStatus(node, message, isError = false) {
  node.textContent = message || "";
  node.classList.toggle("error", Boolean(isError));
}
function friendlyError(error) {
  const code = error?.code || "";
  const known = {
    "auth/invalid-credential": "ایمیل یا رمز عبور صحیح نیست.",
    "auth/user-not-found": "این حساب پیدا نشد.",
    "auth/wrong-password": "رمز عبور اشتباه است.",
    "auth/email-already-in-use": "این ایمیل قبلاً ثبت شده است.",
    "auth/weak-password": "رمز عبور باید حداقل ۶ کاراکتر باشد.",
    "auth/invalid-email": "ساختار ایمیل معتبر نیست.",
    "auth/too-many-requests": "تلاش‌های زیاد؛ کمی بعد دوباره امتحان کنید.",
    "auth/account-exists-with-different-credential": "این ایمیل قبلاً با روش ورود دیگری ثبت شده است؛ با روش قبلی وارد شوید و سپس Google را از تنظیمات متصل کنید.",
    "auth/popup-closed-by-user": "ورود با گوگل لغو شد.",
    "auth/cancelled-popup-request": "درخواست ورود لغو شد.",
    "auth/network-request-failed": "اتصال اینترنت برقرار نیست.",
    "auth/requires-recent-login": "نشست منقضی شده است؛ دوباره وارد شوید و تلاش کنید.",
    "auth/credential-already-in-use": "این حساب Google به یک حساب NEXORA دیگر متصل است.",
    "auth/provider-already-linked": "این ارائه‌دهنده قبلاً متصل شده است.",
    "auth/no-such-provider": "این روش ورود به حساب متصل نیست.",
    "permission-denied": "دسترسی رد شد؛ قواعد Firestore یا دسترسی حساب را بررسی کنید.",
    "unavailable": "اتصال به Firebase برقرار نشد. اینترنت را بررسی کنید."
  };
  return known[code] || error?.message || "عملیات ناموفق بود.";
}
function setAuthenticated(user) {
  currentUser = user;
  authView.classList.toggle("hidden", Boolean(user));
  appView.classList.toggle("hidden", !user);
  applySettings();
  if (typeof updateGoogleAccountSection === "function") updateGoogleAccountSection();
  if (!user) {
    stopChatListeners();
    selectedChat = null;
    chatsCache = [];
    $("chat-list").replaceChildren();
    $("messages").replaceChildren();
    $("my-uid").textContent = "";
    showStatus(authStatus, "");
    return;
  }
  $("my-uid").textContent = user.uid;
  listenForChats(user);
  setDoc(doc(db, "users", user.uid), {
    uid: user.uid,
    email: user.email || "",
    updatedAt: serverTimestamp()
  }, { merge: true }).catch((error) => showStatus(chatStatus, friendlyError(error), true));
}
function stopChatListeners() {
  if (chatsUnsubscribe) chatsUnsubscribe();
  if (messagesUnsubscribe) messagesUnsubscribe();
  chatsUnsubscribe = null;
  messagesUnsubscribe = null;
}
function listenForChats(user) {
  if (chatsUnsubscribe) chatsUnsubscribe();
  const q = query(collection(db, "chats"), where("participants", "array-contains", user.uid));
  chatsUnsubscribe = onSnapshot(q, (snapshot) => {
    chatsCache = snapshot.docs.map((item) => {
      const data = item.data();
      const peerUid = (data.participants || []).find((uid) => uid !== user.uid) || "";
      return { id: item.id, peerUid, lastMessage: data.lastMessage || "", updatedAt: data.updatedAt?.toMillis?.() || 0 };
    }).sort((a, b) => b.updatedAt - a.updatedAt);
    renderChatList();
  }, (error) => showStatus(chatStatus, friendlyError(error), true));
}
function renderChatList() {
  const list = $("chat-list");
  list.replaceChildren();
  $("chat-count").textContent = new Intl.NumberFormat("fa-IR").format(chatsCache.length);
  const search = $("chat-search").value.trim().toLowerCase();
  const visible = chatsCache.filter((chat) => {
    const matchesSearch = !search || chat.peerUid.toLowerCase().includes(search) || chat.lastMessage.toLowerCase().includes(search);
    const matchesFilter = activeFilter === "all" || favorites.includes(chat.id);
    return matchesSearch && matchesFilter;
  });
  if (!visible.length) {
    const empty = document.createElement("div");
    empty.className = "empty-note";
    empty.textContent = search ? "گفتگویی با این عبارت پیدا نشد." : (activeFilter === "saved" ? "هنوز گفتگوی نشان‌شده‌ای ندارید." : "هنوز گفتگویی ندارید. اولین گفتگوی خود را شروع کنید.");
    list.append(empty);
    return;
  }
  for (const chat of visible) {
    const button = document.createElement("button");
    button.type = "button";
    button.className = "chat-item" + (selectedChat?.id === chat.id ? " active" : "");
    const avatar = document.createElement("span");
    avatar.className = "chat-avatar";
    avatar.textContent = chat.peerUid.slice(0, 1).toUpperCase() || "N";
    const copy = document.createElement("span");
    copy.className = "chat-copy";
    const title = document.createElement("strong");
    title.textContent = "کاربر " + chat.peerUid.slice(0, 12) + (chat.peerUid.length > 12 ? "…" : "");
    const preview = document.createElement("span");
    preview.textContent = settings.hidePreview ? "پیش‌نمایش پیام خاموش است" : (chat.lastMessage || "برای شروع گفتگو انتخاب کنید");
    copy.append(title, preview);
    button.append(avatar, copy);
    if (favorites.includes(chat.id)) {
      const star = document.createElement("span");
      star.className = "favorite-mark";
      star.textContent = "★";
      button.append(star);
    }
    button.addEventListener("click", () => openChat(chat));
    list.append(button);
  }
}
function openChat(chat) {
  selectedChat = chat;
  $("welcome-state").classList.add("hidden");
  $("chat-state").classList.remove("hidden");
  $("peer-title").textContent = "کاربر " + chat.peerUid;
  $("messages").replaceChildren();
  updateFavoriteButton();
  showStatus(messageStatus, "");
  if (messagesUnsubscribe) messagesUnsubscribe();
  const messagesQuery = query(
    collection(db, "chats", chat.id, "messages"),
    orderBy("createdAt", "asc")
  );
  messagesUnsubscribe = onSnapshot(messagesQuery, (snapshot) => {
    const container = $("messages");
    container.replaceChildren();
    for (const item of snapshot.docs) {
      const data = item.data();
      const bubble = document.createElement("article");
      bubble.className = "bubble" + (data.senderUid === currentUser.uid ? " outgoing" : "");
      const body = document.createElement("p");
      body.textContent = data.text || "";
      const time = document.createElement("time");
      time.textContent = data.createdAt?.toDate
        ? data.createdAt.toDate().toLocaleTimeString("fa-IR", { hour: "2-digit", minute: "2-digit" })
        : " ";
      bubble.append(body, time);
      container.append(bubble);
    }
    container.scrollTop = container.scrollHeight;
  }, (error) => showStatus(messageStatus, friendlyError(error), true));
  renderChatList();
}
function updateFavoriteButton() {
  const saved = selectedChat && favorites.includes(selectedChat.id);
  $("chat-favorite").textContent = saved ? "★" : "☆";
  $("chat-favorite").title = saved ? "برداشتن از نشان‌شده‌ها" : "نشان‌کردن گفتگو";
  $("chat-favorite").setAttribute("aria-label", $("chat-favorite").title);
}
async function createPrivateChat(peerUid) {
  const peer = peerUid.trim();
  if (!peer || peer === currentUser.uid) throw new Error("شناسه مخاطب معتبر نیست.");
  const ownChatsQuery = query(
    collection(db, "chats"),
    where("participants", "array-contains", currentUser.uid)
  );
  const ownChats = await getDocs(ownChatsQuery);
  const existingDoc = ownChats.docs.find((item) => {
    const members = item.data().participants || [];
    return members.length === 2 && members.includes(peer);
  });
  if (existingDoc) {
    const data = existingDoc.data();
    openChat({
      id: existingDoc.id, peerUid: peer, lastMessage: data.lastMessage || "",
      updatedAt: data.updatedAt?.toMillis?.() || 0
    });
    return;
  }
  const chatRef = await addDoc(collection(db, "chats"), {
    participants: [currentUser.uid, peer].sort(),
    createdAt: serverTimestamp(),
    updatedAt: serverTimestamp()
  });
  openChat({ id: chatRef.id, peerUid: peer, lastMessage: "", updatedAt: Date.now() });
}
function updateGoogleAccountSection() {
  const user = currentUser;
  const provider = user?.providerData?.find((item) => item.providerId === "google.com");
  const name = $("google-account-name");
  const email = $("google-account-email");
  const photo = $("google-account-photo");
  const state = $("google-account-state");
  const verify = $("google-account-verified");
  const connect = $("google-link-btn");
  const disconnect = $("google-unlink-btn");
  if (!name || !email || !state || !connect || !disconnect) return;
  name.textContent = provider?.displayName || user?.displayName || "حساب Google متصل نیست";
  email.textContent = provider?.email || user?.email || "—";
  state.textContent = provider ? "متصل" : "متصل نیست";
  verify.textContent = user?.emailVerified ? "ایمیل تأیید شده" : "ایمیل تأیید نشده";
  if (photo) {
    const photoUrl = provider?.photoURL || user?.photoURL || "";
    photo.src = photoUrl;
    photo.classList.toggle("hidden", !photoUrl);
  }
  connect.classList.toggle("hidden", Boolean(provider));
  disconnect.classList.toggle("hidden", !provider);
  disconnect.disabled = (user?.providerData?.length || 0) <= 1;
}
async function linkGoogleAccount() {
  if (!currentUser) return;
  try {
    const result = await linkWithPopup(currentUser, new GoogleAuthProvider());
    currentUser = result.user;
    updateGoogleAccountSection();
    showStatus(chatStatus, "حساب Google به همین حساب NEXORA متصل شد.");
  } catch (error) { showStatus(chatStatus, friendlyError(error), true); }
}
async function unlinkGoogleAccount() {
  if (!currentUser) return;
  if (currentUser.providerData.length <= 1) {
    showStatus(chatStatus, "ابتدا یک روش ورود دیگر اضافه کنید؛ تنها روش ورود قطع نمی‌شود.", true);
    return;
  }
  try {
    const provider = new GoogleAuthProvider();
    await reauthenticateWithPopup(currentUser, provider);
    await unlink(currentUser, "google.com");
    await currentUser.reload();
    currentUser = auth.currentUser;
    updateGoogleAccountSection();
    showStatus(chatStatus, "اتصال Google قطع شد.");
  } catch (error) { showStatus(chatStatus, friendlyError(error), true); }
}
function selectSettingsTab(tab) {
  const titles = {
    appearance: ["ظاهر برنامه", "فضای NEXORA را مطابق سلیقه خودت تنظیم کن."],
    display: ["نمایش و گفتگو", "چیدمان، خوانایی و نمایش پیام‌ها را مدیریت کن."],
    privacy: ["حریم خصوصی و امنیت", "کنترل‌های موجود و محدودیت‌های امنیتی نسخه فعلی."],
    account: ["حساب کاربری", "اطلاعات حساب و نشست فعال خود را ببین."]
  };
  document.querySelectorAll("[data-settings-tab]").forEach((button) => button.classList.toggle("active", button.dataset.settingsTab === tab));
  document.querySelectorAll("[data-settings-panel]").forEach((panel) => panel.classList.toggle("active", panel.dataset.settingsPanel === tab));
  $("settings-title").textContent = titles[tab][0];
  $("settings-subtitle").textContent = titles[tab][1];
}
function openSettings() {
  syncSettingsControls();
  $("privacy-session-email").textContent = currentUser?.email || "حساب ناشناس";
  $("account-email").textContent = currentUser?.email || "—";
  $("account-uid").textContent = currentUser?.uid || "—";
  selectSettingsTab("appearance");
  $("settings-dialog").showModal();
}
function init() {
  applySettings();
  $("open-settings").addEventListener("click", openSettings);
  $("sidebar-settings").addEventListener("click", openSettings);
  $("theme-select").addEventListener("change", (event) => { settings.theme = event.target.value; applySettings(); });
  $("accent-color").addEventListener("input", (event) => { settings.accentColor = event.target.value; applySettings(); });
  $("wallpaper-select").addEventListener("change", (event) => { settings.wallpaper = event.target.value; applySettings(); });
  window.matchMedia?.("(prefers-color-scheme: light)").addEventListener?.("change", () => { if (settings.theme === "system") applySettings(); });
  document.querySelectorAll("[data-theme-choice]").forEach((button) => button.addEventListener("click", () => {
    settings.theme = button.dataset.themeChoice;
    $("theme-select").value = settings.theme;
    applySettings();
  }));
  document.querySelectorAll("[data-settings-tab]").forEach((button) => button.addEventListener("click", () => selectSettingsTab(button.dataset.settingsTab)));
  $("compact-toggle").addEventListener("change", (event) => { settings.compact = event.target.checked; applySettings(); });
  $("hide-email-toggle").addEventListener("change", (event) => { settings.hideEmail = event.target.checked; applySettings(); });
  $("hide-preview-toggle").addEventListener("change", (event) => { settings.hidePreview = event.target.checked; renderChatList(); });
  $("reduce-motion-toggle").addEventListener("change", (event) => { settings.reduceMotion = event.target.checked; applySettings(); });
  $("font-size").addEventListener("input", (event) => {
    settings.fontSize = Number(event.target.value);
    $("font-size-value").textContent = new Intl.NumberFormat("fa-IR").format(settings.fontSize) + "٪";
    applySettings();
  });
  $("save-settings").addEventListener("click", () => {
    safeWrite(SETTINGS_KEY, settings);
    $("settings-dialog").close();
    showStatus(chatStatus, "تنظیمات ذخیره شد.");
  });
  $("reset-settings").addEventListener("click", () => {
    settings = { ...defaultSettings };
    syncSettingsControls();
    applySettings();
    renderChatList();
    safeWrite(SETTINGS_KEY, settings);
  });
  $("privacy-logout").addEventListener("click", () => signOut(auth));
  $("account-logout").addEventListener("click", () => signOut(auth));
  $("settings-copy-uid").addEventListener("click", async () => {
    try { await navigator.clipboard.writeText(currentUser.uid); showStatus(chatStatus, "UID کپی شد."); }
    catch { showStatus(chatStatus, "کپی خودکار ممکن نیست.", true); }
  });
  $("settings-dialog").querySelector(".close-settings").addEventListener("click", () => $("settings-dialog").close());
  $("settings-dialog").addEventListener("click", (event) => {
    if (event.target === $("settings-dialog")) $("settings-dialog").close();
  });
  $("chat-search").addEventListener("input", renderChatList);
  document.querySelectorAll(".filter-tab").forEach((tab) => tab.addEventListener("click", () => {
    activeFilter = tab.dataset.filter;
    document.querySelectorAll(".filter-tab").forEach((item) => item.classList.toggle("active", item === tab));
    renderChatList();
  }));
  $("chat-favorite").addEventListener("click", () => {
    if (!selectedChat) return;
    favorites = favorites.includes(selectedChat.id)
      ? favorites.filter((id) => id !== selectedChat.id)
      : [...favorites, selectedChat.id];
    safeWrite(FAVORITES_KEY, favorites);
    updateFavoriteButton();
    renderChatList();
  });

  if (firebaseConfig.appId.startsWith("REPLACE_")) {
    $("login-btn").disabled = true;
    $("register-btn").disabled = true;
    showStatus(authStatus, "ابتدا Web App را در Firebase ثبت و appId را در web/firebase-config.js وارد کنید.", true);
    return;
  }
  const app = initializeApp(firebaseConfig);
  auth = getAuth(app);
  db = getFirestore(app);

  $("auth-form").addEventListener("submit", async (event) => {
    event.preventDefault();
    const email = $("email").value.trim();
    const password = $("password").value;
    $("login-btn").disabled = true;
    showStatus(authStatus, "در حال ورود…");
    try {
      await signInWithEmailAndPassword(auth, email, password);
      showStatus(authStatus, "");
    } catch (error) {
      showStatus(authStatus, friendlyError(error), true);
    } finally { $("login-btn").disabled = false; }
  });
  $("google-login-btn").addEventListener("click", async () => {
    const button = $("google-login-btn");
    button.disabled = true;
    showStatus(authStatus, "در حال اتصال امن به Google…");
    try {
      await signInWithPopup(auth, new GoogleAuthProvider());
      showStatus(authStatus, "");
    } catch (error) {
      showStatus(authStatus, friendlyError(error), true);
    } finally { button.disabled = false; }
  });
  $("google-link-btn").addEventListener("click", linkGoogleAccount);
  $("google-unlink-btn").addEventListener("click", unlinkGoogleAccount);
  $("register-btn").addEventListener("click", async () => {
    const email = $("email").value.trim();
    const password = $("password").value;
    if (!email || password.length < 6) {
      showStatus(authStatus, "ایمیل را وارد کنید و رمز حداقل ۶ کاراکتری انتخاب کنید.", true);
      return;
    }
    $("register-btn").disabled = true;
    showStatus(authStatus, "در حال ساخت حساب…");
    try {
      await createUserWithEmailAndPassword(auth, email, password);
      showStatus(authStatus, "");
    } catch (error) {
      showStatus(authStatus, friendlyError(error), true);
    } finally { $("register-btn").disabled = false; }
  });
  $("logout-btn").addEventListener("click", () => signOut(auth));
  $("copy-uid").addEventListener("click", async () => {
    try {
      await navigator.clipboard.writeText(currentUser.uid);
      showStatus(chatStatus, "UID کپی شد.");
    } catch { showStatus(chatStatus, "کپی خودکار ممکن نیست؛ UID را دستی انتخاب کنید.", true); }
  });
  $("new-chat-form").addEventListener("submit", async (event) => {
    event.preventDefault();
    const button = event.currentTarget.querySelector("button");
    button.disabled = true;
    showStatus(chatStatus, "در حال ایجاد گفتگو…");
    try {
      await createPrivateChat($("peer-uid").value);
      $("peer-uid").value = "";
      showStatus(chatStatus, "");
    } catch (error) { showStatus(chatStatus, friendlyError(error), true); }
    finally { button.disabled = false; }
  });
  $("send-form").addEventListener("submit", async (event) => {
    event.preventDefault();
    const messageText = $("message-input").value.trim();
    if (!messageText || !selectedChat) return;
    $("send-btn").disabled = true;
    try {
      const chatRef = doc(db, "chats", selectedChat.id);
      await addDoc(collection(db, "chats", selectedChat.id, "messages"), {
        senderUid: currentUser.uid, text: messageText, createdAt: serverTimestamp()
      });
      await setDoc(chatRef, { lastMessage: messageText, updatedAt: serverTimestamp() }, { merge: true });
      $("message-input").value = "";
      showStatus(messageStatus, "");
    } catch (error) { showStatus(messageStatus, friendlyError(error), true); }
    finally { $("send-btn").disabled = false; }
  });
  $("back-btn").addEventListener("click", () => {
    $("chat-state").classList.add("hidden");
    $("welcome-state").classList.remove("hidden");
    if (messagesUnsubscribe) messagesUnsubscribe();
    messagesUnsubscribe = null;
    selectedChat = null;
    renderChatList();
  });
  onAuthStateChanged(auth, setAuthenticated);
}
init();