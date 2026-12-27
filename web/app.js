import { initializeApp } from "https://www.gstatic.com/firebasejs/10.14.1/firebase-app.js";
import {
  getAuth, onAuthStateChanged, signInWithEmailAndPassword,
  createUserWithEmailAndPassword, signOut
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

let auth;
let db;
let currentUser = null;
let chatsUnsubscribe = null;
let messagesUnsubscribe = null;
let selectedChat = null;
let chatsCache = [];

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
    "permission-denied": "دسترسی رد شد؛ قواعد Firestore را بررسی کنید.",
    "unavailable": "اتصال به Firebase برقرار نشد. اینترنت را بررسی کنید."
  };
  return known[code] || error?.message || "عملیات ناموفق بود.";
}
function setAuthenticated(user) {
  currentUser = user;
  authView.classList.toggle("hidden", Boolean(user));
  appView.classList.toggle("hidden", !user);
  if (!user) {
    stopChatListeners();
    selectedChat = null;
    chatsCache = [];
    $("chat-list").replaceChildren();
    $("messages").replaceChildren();
    $("user-email").textContent = "";
    $("my-uid").textContent = "";
    showStatus(authStatus, "");
    return;
  }
  $("user-email").textContent = user.email || "حساب NEXORA";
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
  if (!chatsCache.length) {
    const empty = document.createElement("div");
    empty.className = "empty-note";
    empty.textContent = "هنوز گفتگویی ندارید.";
    list.append(empty);
    return;
  }
  for (const chat of chatsCache) {
    const button = document.createElement("button");
    button.type = "button";
    button.className = "chat-item" + (selectedChat?.id === chat.id ? " active" : "");
    const title = document.createElement("strong");
    title.textContent = "کاربر " + chat.peerUid.slice(0, 10) + (chat.peerUid.length > 10 ? "…" : "");
    const preview = document.createElement("span");
    preview.textContent = chat.lastMessage || "برای شروع گفتگو انتخاب کنید";
    button.append(title, preview);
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
async function createPrivateChat(peerUid) {
  const peer = peerUid.trim();
  if (!peer || peer === currentUser.uid) throw new Error("شناسه مخاطب معتبر نیست.");

  // Read only chats the signed-in user already participates in.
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
      id: existingDoc.id,
      peerUid: peer,
      lastMessage: data.lastMessage || "",
      updatedAt: data.updatedAt?.toMillis?.() || 0
    });
    return;
  }

  // addDoc creates a new chat without a preliminary read of a missing document.
  const chatRef = await addDoc(collection(db, "chats"), {
    participants: [currentUser.uid, peer].sort(),
    createdAt: serverTimestamp(),
    updatedAt: serverTimestamp()
  });

  openChat({
    id: chatRef.id,
    peerUid: peer,
    lastMessage: "",
    updatedAt: Date.now()
  });
}
function init() {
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
    } finally {
      $("login-btn").disabled = false;
    }
  });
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
    } finally {
      $("register-btn").disabled = false;
    }
  });
  $("logout-btn").addEventListener("click", () => signOut(auth));
  $("copy-uid").addEventListener("click", async () => {
    try {
      await navigator.clipboard.writeText(currentUser.uid);
      showStatus(chatStatus, "UID کپی شد.");
    } catch {
      showStatus(chatStatus, "کپی خودکار ممکن نیست؛ UID را دستی انتخاب کنید.", true);
    }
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
    } catch (error) {
      showStatus(chatStatus, friendlyError(error), true);
    } finally {
      button.disabled = false;
    }
  });
  $("send-form").addEventListener("submit", async (event) => {
    event.preventDefault();
    const text = $("message-input").value.trim();
    if (!text || !selectedChat) return;
    $("send-btn").disabled = true;
    try {
      const chatRef = doc(db, "chats", selectedChat.id);
      await addDoc(collection(db, "chats", selectedChat.id, "messages"), {
        senderUid: currentUser.uid,
        text,
        createdAt: serverTimestamp()
      });
      await setDoc(chatRef, { lastMessage: text, updatedAt: serverTimestamp() }, { merge: true });
      $("message-input").value = "";
      showStatus(messageStatus, "");
    } catch (error) {
      showStatus(messageStatus, friendlyError(error), true);
    } finally {
      $("send-btn").disabled = false;
    }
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