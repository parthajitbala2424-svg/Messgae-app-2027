import { initializeApp } from "https://www.gstatic.com/firebasejs/10.14.1/firebase-app.js";
import {
  getAuth,
  onAuthStateChanged,
  signOut,
  GoogleAuthProvider,
  signInWithPopup,
  RecaptchaVerifier,
  signInWithPhoneNumber,
  signInWithCustomToken,
} from "https://www.gstatic.com/firebasejs/10.14.1/firebase-auth.js";
import {
  getFirestore,
  collection,
  doc,
  setDoc,
  addDoc,
  onSnapshot,
  query,
  where,
  orderBy,
  limit,
  serverTimestamp,
} from "https://www.gstatic.com/firebasejs/10.14.1/firebase-firestore.js";
import {
  getFunctions,
  httpsCallable,
} from "https://www.gstatic.com/firebasejs/10.14.1/firebase-functions.js";

// Project config matching google-services.json (public Web client config)
const firebaseConfig = {
  apiKey: "AIzaSyAXN_B5fpSmWZkJkJi9Wv-QwdQ9-3NDZ1c",
  authDomain: "gen-lang-client-0334424259.firebaseapp.com",
  projectId: "gen-lang-client-0334424259",
  storageBucket: "gen-lang-client-0334424259.firebasestorage.app",
  messagingSenderId: "373857144980",
};

const FIRESTORE_DATABASE_ID =
  "ai-studio-android-chatwave-2ba5973a-9386-4d41-b039-91604524de86";

const app = initializeApp(firebaseConfig);
const auth = getAuth(app);
const db = getFirestore(app, FIRESTORE_DATABASE_ID);
const functions = getFunctions(app);
const claimWebSessionFn = httpsCallable(functions, "claimWebSession");

// DOM Elements
const pairScreen = document.getElementById("pairScreen");
const workspaceScreen = document.getElementById("workspaceScreen");
const qrBox = document.getElementById("qrBox");
const pairCodeDisplay = document.getElementById("pairCodeDisplay");
const sessionStatus = document.getElementById("sessionStatus");
const pairError = document.getElementById("pairError");
const refreshQrBtn = document.getElementById("refreshQrBtn");
const copyPairCodeBtn = document.getElementById("copyPairCodeBtn");
const pairThemeBtn = document.getElementById("pairThemeBtn");
const themeToggleBtn = document.getElementById("themeToggleBtn");
const unlinkBtn = document.getElementById("unlinkBtn");
const signedInUserLabel = document.getElementById("signedInUserLabel");

const countryCodeSelect = document.getElementById("countryCodeSelect");
const webPhoneInput = document.getElementById("webPhoneInput");
const webSendOtpBtn = document.getElementById("webSendOtpBtn");
const webOtpVerifyWrap = document.getElementById("webOtpVerifyWrap");
const webOtpInput = document.getElementById("webOtpInput");
const webVerifyOtpBtn = document.getElementById("webVerifyOtpBtn");
const webPhoneStatus = document.getElementById("webPhoneStatus");
const webPhoneError = document.getElementById("webPhoneError");

const webGoogleSignInBtn = document.getElementById("webGoogleSignInBtn");
const webGoogleError = document.getElementById("webGoogleError");

const chatListEl = document.getElementById("chatList");
const chatSearchInput = document.getElementById("chatSearchInput");
const activeChatTitle = document.getElementById("activeChatTitle");
const activeChatSub = document.getElementById("activeChatSub");
const messagesArea = document.getElementById("messagesArea");
const composerForm = document.getElementById("composerForm");
const composerInput = document.getElementById("composerInput");

let activeSessionId = "";
let activePairKey = "";
let activePairCode = "";
let activeChatId = null;
let chatsCache = [];
let unsubPairListener = null;
let unsubRevokeListener = null;
let unsubChats = null;
let unsubMessages = null;
let confirmationResult = null;
let recaptchaVerifier = null;
let currentLinkedSessionId = localStorage.getItem("chatwave_web_session_id") || "";

function randomHex(bytesLen) {
  const bytes = new Uint8Array(bytesLen);
  crypto.getRandomValues(bytes);
  return Array.from(bytes, (b) => b.toString(16).padStart(2, "0")).join("");
}

function randomPairCode() {
  const alphabet = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789";
  const bytes = new Uint8Array(8);
  crypto.getRandomValues(bytes);
  return Array.from(bytes, (b) => alphabet[b % alphabet.length]).join("");
}

async function sha256Hex(text) {
  const buf = await crypto.subtle.digest("SHA-256", new TextEncoder().encode(text));
  return Array.from(new Uint8Array(buf), (b) => b.toString(16).padStart(2, "0")).join("");
}

function getBrowserName() {
  const ua = navigator.userAgent;
  if (ua.includes("Edg/")) return "Microsoft Edge (Desktop)";
  if (ua.includes("Chrome/")) return "Google Chrome (Desktop)";
  if (ua.includes("Firefox/")) return "Firefox (Desktop)";
  if (ua.includes("Safari/")) return "Safari (Desktop)";
  return "Web Browser";
}

function renderRealQr(payload) {
  qrBox.innerHTML = "";
  if (typeof window.qrcode === "function") {
    const qr = window.qrcode(0, "M");
    qr.addData(payload);
    qr.make();
    qrBox.innerHTML = qr.createSvgTag(4, 2);
  } else {
    const pre = document.createElement("div");
    pre.style.fontSize = "11px";
    pre.style.wordBreak = "break-all";
    pre.textContent = payload;
    qrBox.appendChild(pre);
  }
}

function showError(el, msg) {
  el.textContent = msg;
  el.classList.remove("hidden");
}

function clearError(el) {
  el.textContent = "";
  el.classList.add("hidden");
}

// ─── Real QR + Pairing Code Session Registration ────────────────────────────
async function startPairingSession() {
  clearError(pairError);
  if (unsubPairListener) { unsubPairListener(); unsubPairListener = null; }

  activeSessionId = randomHex(12); // 24 chars >= 16 rule requirement
  activePairKey = randomHex(16);   // 32 chars
  activePairCode = randomPairCode(); // 8 chars
  const browserName = getBrowserName();

  const payload = `chatwave://web?s=${encodeURIComponent(activeSessionId)}&k=${encodeURIComponent(activePairKey)}&name=${encodeURIComponent(browserName)}`;
  renderRealQr(payload);
  pairCodeDisplay.textContent = `${activePairCode.slice(0, 4)}-${activePairCode.slice(4, 8)}`;
  sessionStatus.textContent = "Awaiting approval from your Android phone...";

  try {
    const pairKeyHash = await sha256Hex(activePairKey);
    await setDoc(doc(db, "webSessions", activeSessionId), {
      sessionId: activeSessionId,
      pairKeyHash,
      pairCode: activePairCode,
      browserName,
      status: "pending",
      createdAt: serverTimestamp(),
    });
    await setDoc(doc(db, "pairingCodes", activePairCode), {
      sessionId: activeSessionId,
      status: "pending",
      createdAt: serverTimestamp(),
    });

    unsubPairListener = onSnapshot(
      doc(db, "webSessions", activeSessionId),
      async (snap) => {
        if (!snap.exists()) return;
        const data = snap.data();
        if (data.status === "approved") {
          sessionStatus.textContent = "Approved! Signing into your linked chats...";
          try {
            const res = await claimWebSessionFn({
              sessionId: activeSessionId,
              pairKey: activePairKey,
            });
            currentLinkedSessionId = activeSessionId;
            localStorage.setItem("chatwave_web_session_id", activeSessionId);
            await signInWithCustomToken(auth, res.data.customToken);
          } catch (err) {
            sessionStatus.textContent =
              "Phone approved! Choose Google or Phone OTP below to finish opening chats.";
            pairError.textContent = "";
            const msg = document.createElement("span");
            msg.textContent =
              "Phone approved pairing, but Cloud Function 'claimWebSession' could not complete automatic sign-in (" +
              (err?.code || err?.message || "internal") +
              "). Please deploy Cloud Functions (Blaze plan) OR sign in right now with one click: ";
            const googleBtn = document.createElement("button");
            googleBtn.type = "button";
            googleBtn.className = "btn-secondary";
            googleBtn.style.margin = "8px 6px 0 0";
            googleBtn.textContent = "Sign in with Google";
            googleBtn.addEventListener("click", () => {
              document.querySelector('.tab-btn[data-tab="google"]')?.click();
              webGoogleSignInBtn?.click();
            });
            const phoneBtn = document.createElement("button");
            phoneBtn.type = "button";
            phoneBtn.className = "btn-secondary";
            phoneBtn.style.margin = "8px 0 0 0";
            phoneBtn.textContent = "Sign in with Phone OTP";
            phoneBtn.addEventListener("click", () => {
              document.querySelector('.tab-btn[data-tab="phone"]')?.click();
            });
            pairError.appendChild(msg);
            pairError.appendChild(document.createElement("br"));
            pairError.appendChild(googleBtn);
            pairError.appendChild(phoneBtn);
            pairError.classList.remove("hidden");
          }
        } else if (data.status === "revoked") {
          sessionStatus.textContent = "Session was revoked on phone. Regenerating...";
          setTimeout(startPairingSession, 1200);
        }
      },
      (err) => {
        showError(pairError, `Pairing sync note: ${err.message}. You can still sign in using Google or Phone OTP tabs.`);
      }
    );
  } catch (err) {
    showError(pairError, `Could not create cloud pairing session: ${err.message}`);
    sessionStatus.textContent = "Offline / Deploy firestore.rules first";
  }
}

// ─── Tabs ───────────────────────────────────────────────────────────────────
let qrSessionStarted = false;
document.querySelectorAll(".tab-btn").forEach((btn) => {
  btn.addEventListener("click", () => {
    document.querySelectorAll(".tab-btn").forEach((b) => b.classList.remove("active"));
    document.querySelectorAll(".tab-pane").forEach((p) => p.classList.remove("active"));
    btn.classList.add("active");
    document.getElementById(`tab-${btn.dataset.tab}`).classList.add("active");
    if (btn.dataset.tab === "qr" && !qrSessionStarted && !auth.currentUser) {
      qrSessionStarted = true;
      startPairingSession();
    }
  });
});

// ─── Direct Google Sign-In on Desktop ───────────────────────────────────────
webGoogleSignInBtn.addEventListener("click", async () => {
  clearError(webGoogleError);
  try {
    const provider = new GoogleAuthProvider();
    await signInWithPopup(auth, provider);
  } catch (err) {
    showError(webGoogleError, err.message || "Google sign-in failed.");
  }
});

// ─── Direct Phone Number OTP Login on Desktop ───────────────────────────────
webSendOtpBtn.addEventListener("click", async () => {
  clearError(webPhoneError);
  const raw = webPhoneInput.value.replace(/[\s\-().]/g, "").replace(/^0+/, "");
  if (!raw || raw.length < 7) {
    showError(webPhoneError, "Enter a valid mobile number.");
    return;
  }
  const e164 = raw.startsWith("+") ? raw : `${countryCodeSelect.value}${raw}`;
  webPhoneStatus.textContent = `Sending OTP to ${e164}...`;
  try {
    if (!recaptchaVerifier) {
      recaptchaVerifier = new RecaptchaVerifier(auth, "recaptcha-container", { size: "normal" });
    }
    confirmationResult = await signInWithPhoneNumber(auth, e164, recaptchaVerifier);
    webOtpVerifyWrap.classList.remove("hidden");
    webPhoneStatus.textContent = `OTP sent to ${e164}. Enter the 6-digit code below.`;
  } catch (err) {
    webPhoneStatus.textContent = "";
    showError(webPhoneError, err.message || "OTP send failed. Ensure Phone Auth is enabled in Firebase Console.");
  }
});

webVerifyOtpBtn.addEventListener("click", async () => {
  clearError(webPhoneError);
  const code = webOtpInput.value.replace(/\D/g, "").trim();
  if (!confirmationResult || code.length < 6) {
    showError(webPhoneError, "Enter the full 6-digit OTP code.");
    return;
  }
  try {
    await confirmationResult.confirm(code);
  } catch (err) {
    showError(webPhoneError, err.message || "Invalid OTP code.");
  }
});

// ─── Live Firestore Chats & Messages Sync ───────────────────────────────────
function subscribeChats(user) {
  if (unsubChats) unsubChats();
  const q = query(
    collection(db, "chats"),
    where("participants", "array-contains", user.uid),
    limit(60)
  );
  unsubChats = onSnapshot(q, (snap) => {
    chatsCache = snap.docs
      .map((d) => ({ id: d.id, ...d.data() }))
      .sort((a, b) => (b.updatedAt?.toMillis?.() || 0) - (a.updatedAt?.toMillis?.() || 0));
    renderChats(chatSearchInput.value, user.uid);
  });
}

function getChatTitle(chat, myUid) {
  if (chat.savedVault) return "Saved Messages";
  if (chat.group) return chat.groupName || "Group Chat";
  if (chat.aiChat) return "ChatWave AI";
  const otherUid = (chat.participants || []).find((p) => p !== myUid);
  return (chat.participantNames && chat.participantNames[otherUid]) || chat.lastSenderName || "Chat";
}

function renderChats(filter = "", myUid = auth.currentUser?.uid) {
  chatListEl.innerHTML = "";
  const term = filter.toLowerCase().trim();
  const items = chatsCache.filter((c) => getChatTitle(c, myUid).toLowerCase().includes(term));
  if (items.length === 0) {
    const empty = document.createElement("li");
    empty.className = "chat-item";
    empty.textContent = "No chats found yet.";
    chatListEl.appendChild(empty);
    return;
  }
  items.forEach((chat) => {
    const li = document.createElement("li");
    li.className = "chat-item" + (chat.id === activeChatId ? " active" : "");
    const titleEl = document.createElement("div");
    titleEl.className = "chat-item-name";
    titleEl.textContent = getChatTitle(chat, myUid);
    const lastEl = document.createElement("div");
    lastEl.className = "chat-item-last";
    lastEl.textContent = chat.lastMessage?.startsWith("e2ee:") ? "🔒 Encrypted message" : (chat.lastMessage || "Open to view messages");
    li.append(titleEl, lastEl);
    li.addEventListener("click", () => selectChat(chat, myUid));
    chatListEl.appendChild(li);
  });
}

function selectChat(chat, myUid) {
  activeChatId = chat.id;
  activeChatTitle.textContent = getChatTitle(chat, myUid);
  activeChatSub.textContent = chat.group ? `${(chat.participants || []).length} members` : "Direct synced chat";
  renderChats(chatSearchInput.value, myUid);

  if (unsubMessages) unsubMessages();
  const q = query(
    collection(db, "chats", chat.id, "messages"),
    orderBy("timestamp", "asc"),
    limit(150)
  );
  unsubMessages = onSnapshot(q, (snap) => {
    messagesArea.innerHTML = "";
    if (snap.empty) {
      const empty = document.createElement("div");
      empty.className = "empty-chat";
      empty.textContent = "No messages yet. Say hello!";
      messagesArea.appendChild(empty);
      return;
    }
    snap.docs.forEach((docSnap) => {
      const m = docSnap.data();
      if (m.deleted) return;
      const bubble = document.createElement("div");
      bubble.className = `msg ${m.senderId === myUid ? "out" : "in"}`;
      if (chat.group && m.senderId !== myUid && m.senderName) {
        const s = document.createElement("div");
        s.className = "msg-sender";
        s.textContent = m.senderName;
        bubble.appendChild(s);
      }
      const body = document.createElement("div");
      body.textContent = m.text?.startsWith("e2ee:")
        ? "🔒 Encrypted message (view on Android for local key decryption)"
        : (m.text || `[${m.fileType || "media"}] ${m.fileName || ""}`);
      bubble.appendChild(body);
      messagesArea.appendChild(bubble);
    });
    messagesArea.scrollTop = messagesArea.scrollHeight;
  });
}

composerForm.addEventListener("submit", async (e) => {
  e.preventDefault();
  const user = auth.currentUser;
  const text = composerInput.value.trim();
  if (!user || !activeChatId || !text) return;
  composerInput.value = "";
  try {
    await addDoc(collection(db, "chats", activeChatId, "messages"), {
      senderId: user.uid,
      senderName: user.displayName || user.phoneNumber || "Web User",
      text,
      fileType: "text",
      readBy: [user.uid],
      timestamp: serverTimestamp(),
    });
    await setDoc(
      doc(db, "chats", activeChatId),
      {
        lastMessage: text,
        lastSenderId: user.uid,
        updatedAt: serverTimestamp(),
      },
      { merge: true }
    );
  } catch (err) {
    alert(`Could not send message: ${err.message}`);
  }
});

// ─── Remote Logout Listener (when Android revokes this browser!) ───────────
function watchRevocation(sessionId) {
  if (!sessionId) return;
  if (unsubRevokeListener) unsubRevokeListener();
  unsubRevokeListener = onSnapshot(doc(db, "webSessions", sessionId), async (snap) => {
    if (!snap.exists() || snap.data()?.status === "revoked") {
      localStorage.removeItem("chatwave_web_session_id");
      currentLinkedSessionId = "";
      await signOut(auth);
    }
  });
}

// ─── Global Auth State Gate ─────────────────────────────────────────────────
onAuthStateChanged(auth, (user) => {
  if (user) {
    if (unsubPairListener) { unsubPairListener(); unsubPairListener = null; }
    pairScreen.classList.add("hidden");
    workspaceScreen.classList.remove("hidden");
    signedInUserLabel.textContent = user.displayName || user.phoneNumber || user.email || "Linked";
    subscribeChats(user);
    if (currentLinkedSessionId) watchRevocation(currentLinkedSessionId);
  } else {
    if (unsubChats) { unsubChats(); unsubChats = null; }
    if (unsubMessages) { unsubMessages(); unsubMessages = null; }
    if (unsubRevokeListener) { unsubRevokeListener(); unsubRevokeListener = null; }
    workspaceScreen.classList.add("hidden");
    pairScreen.classList.remove("hidden");
    qrSessionStarted = false;
    const activeTab = document.querySelector(".tab-btn.active")?.dataset?.tab;
    if (activeTab === "qr") {
      qrSessionStarted = true;
      startPairingSession();
    }
  }
});

// Controls
refreshQrBtn.addEventListener("click", startPairingSession);
copyPairCodeBtn.addEventListener("click", () => {
  if (!activePairCode) return;
  navigator.clipboard?.writeText(activePairCode).catch(() => {});
  copyPairCodeBtn.textContent = "Copied!";
  setTimeout(() => (copyPairCodeBtn.textContent = "Copy Code"), 1200);
});
pairThemeBtn.addEventListener("click", () => document.body.classList.toggle("dark"));
themeToggleBtn.addEventListener("click", () => document.body.classList.toggle("dark"));
chatSearchInput.addEventListener("input", (e) => renderChats(e.target.value));
unlinkBtn.addEventListener("click", async () => {
  if (currentLinkedSessionId) {
    try {
      await setDoc(doc(db, "webSessions", currentLinkedSessionId), { status: "revoked" }, { merge: true });
    } catch (_) {}
    localStorage.removeItem("chatwave_web_session_id");
    currentLinkedSessionId = "";
  }
  await signOut(auth);
});
