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
  updateDoc,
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
const soundToggleBtn = document.getElementById("soundToggleBtn");
const unlinkBtn = document.getElementById("unlinkBtn");
const signedInUserLabel = document.getElementById("signedInUserLabel");
const myAvatar = document.getElementById("myAvatar");
const syncBanner = document.getElementById("syncBanner");
const toastEl = document.getElementById("toast");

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
const mobileBackBtn = document.getElementById("mobileBackBtn");
const activeChatAvatar = document.getElementById("activeChatAvatar");
const activeChatTitle = document.getElementById("activeChatTitle");
const activeChatSub = document.getElementById("activeChatSub");
const msgSearchToggleBtn = document.getElementById("msgSearchToggleBtn");
const msgSearchBar = document.getElementById("msgSearchBar");
const msgSearchInput = document.getElementById("msgSearchInput");
const msgSearchCount = document.getElementById("msgSearchCount");
const msgSearchCloseBtn = document.getElementById("msgSearchCloseBtn");
const messagesArea = document.getElementById("messagesArea");
const replyBar = document.getElementById("replyBar");
const replyBarSender = document.getElementById("replyBarSender");
const replyBarText = document.getElementById("replyBarText");
const replyCancelBtn = document.getElementById("replyCancelBtn");
const emojiToggleBtn = document.getElementById("emojiToggleBtn");
const emojiPicker = document.getElementById("emojiPicker");
const composerForm = document.getElementById("composerForm");
const composerInput = document.getElementById("composerInput");

const AVATAR_COLORS = ["#008069", "#0284c7", "#7c3aed", "#db2777", "#ea580c", "#16a34a", "#0d9488", "#4f46e5"];
const QUICK_REACTIONS = ["❤️", "👍", "😂", "😮", "🙏"];
const EMOJI_LIST = [
  "😀","😂","😍","🥰","😎","🤩","😭","🙏",
  "👍","👎","❤️","🔥","✨","🎉","💯","🤝",
  "😊","😉","🤔","😮","😢","😡","🥳","🤗",
  "👋","👌","✅","⭐","🚀","💡","📌","📎",
  "🇮🇳","🇧🇩","☕","🍕","🎵","📸","⏰","💬",
];

// Persistent State
let darkMode = localStorage.getItem("cw_dark") === "1";
let soundEnabled = localStorage.getItem("cw_sound") !== "0";
if (darkMode) document.body.classList.add("dark");
soundToggleBtn.textContent = soundEnabled ? "🔔" : "🔕";

let activeSessionId = "";
let activePairKey = "";
let activePairCode = "";
let currentLinkedSessionId = localStorage.getItem("chatwave_web_session_id") || "";
let qrSessionStarted = false;
let unsubPairListener = null;
let unsubChats = null;
let unsubMessages = null;
let unsubRevokeListener = null;
let activeChatId = "";
let activeChatObj = null;
let chatsCache = [];
let messagesCache = [];
let lastKnownChatTimestamps = new Map();
let replyTarget = null;
let recaptchaVerifier = null;
let confirmationResult = null;
let toastTimer = null;

// ─── Utilities ──────────────────────────────────────────────────────────────
function showToast(message) {
  toastEl.textContent = message;
  toastEl.classList.remove("hidden");
  clearTimeout(toastTimer);
  toastTimer = setTimeout(() => toastEl.classList.add("hidden"), 2400);
}

function toggleDarkMode() {
  darkMode = !darkMode;
  document.body.classList.toggle("dark", darkMode);
  localStorage.setItem("cw_dark", darkMode ? "1" : "0");
}

function randomHex(byteLen) {
  const bytes = new Uint8Array(byteLen);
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
  const data = new TextEncoder().encode(text);
  const digest = await crypto.subtle.digest("SHA-256", data);
  return Array.from(new Uint8Array(digest), (b) => b.toString(16).padStart(2, "0")).join("");
}

function getBrowserName() {
  const ua = navigator.userAgent;
  if (ua.includes("Edg/")) return "Microsoft Edge";
  if (ua.includes("Chrome/")) return "Google Chrome";
  if (ua.includes("Firefox/")) return "Mozilla Firefox";
  if (ua.includes("Safari/")) return "Safari";
  return "Web Browser";
}

function avatarColor(seed = "") {
  let h = 0;
  for (let i = 0; i < seed.length; i++) h = ((h << 5) - h + seed.charCodeAt(i)) | 0;
  return AVATAR_COLORS[Math.abs(h) % AVATAR_COLORS.length];
}

function initials(name = "?") {
  const clean = name.trim();
  if (!clean) return "?";
  const parts = clean.split(/\s+/);
  return (parts[0][0] + (parts[1]?.[0] || "")).toUpperCase();
}

function formatTime(ts) {
  const d = ts?.toDate ? ts.toDate() : ts instanceof Date ? ts : null;
  if (!d) return "";
  return d.toLocaleTimeString([], { hour: "2-digit", minute: "2-digit" });
}

function formatDateLabel(ts) {
  const d = ts?.toDate ? ts.toDate() : null;
  if (!d) return "";
  const now = new Date();
  const sameDay = (a, b) =>
    a.getFullYear() === b.getFullYear() &&
    a.getMonth() === b.getMonth() &&
    a.getDate() === b.getDate();
  if (sameDay(d, now)) return "Today";
  const y = new Date(now);
  y.setDate(now.getDate() - 1);
  if (sameDay(d, y)) return "Yesterday";
  return d.toLocaleDateString([], { day: "numeric", month: "short", year: "numeric" });
}

function formatListTime(ts) {
  const label = formatDateLabel(ts);
  if (label === "Today") return formatTime(ts);
  return label;
}

function playChime() {
  if (!soundEnabled) return;
  try {
    const AudioCtx = window.AudioContext || window.webkitAudioContext;
    if (!AudioCtx) return;
    const ctx = new AudioCtx();
    const osc = ctx.createOscillator();
    const gain = ctx.createGain();
    osc.type = "sine";
    osc.frequency.setValueAtTime(660, ctx.currentTime);
    osc.frequency.exponentialRampToValueAtTime(880, ctx.currentTime + 0.08);
    gain.gain.setValueAtTime(0.05, ctx.currentTime);
    gain.gain.exponentialRampToValueAtTime(0.001, ctx.currentTime + 0.22);
    osc.connect(gain);
    gain.connect(ctx.destination);
    osc.start();
    osc.stop(ctx.currentTime + 0.24);
    setTimeout(() => ctx.close().catch(() => {}), 350);
  } catch (_) {}
}

function appendLinkedText(container, text) {
  const urlRegex = /(https?:\/\/[^\s<]+)/g;
  let last = 0;
  let match;
  while ((match = urlRegex.exec(text)) !== null) {
    if (match.index > last) {
      container.appendChild(document.createTextNode(text.slice(last, match.index)));
    }
    const a = document.createElement("a");
    a.href = match[0];
    a.target = "_blank";
    a.rel = "noopener noreferrer";
    a.textContent = match[0];
    container.appendChild(a);
    last = match.index + match[0].length;
  }
  if (last < text.length) {
    container.appendChild(document.createTextNode(text.slice(last)));
  }
}

function renderRealQr(payload) {
  qrBox.innerHTML = "";
  if (typeof window.qrcode === "function") {
    const qr = window.qrcode(0, "M");
    qr.addData(payload);
    qr.make();
    qrBox.innerHTML = qr.createSvgTag({ cellSize: 5, margin: 2, scalable: true });
  } else {
    const fallback = document.createElement("div");
    fallback.textContent = "Use Pairing Code below";
    qrBox.appendChild(fallback);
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

function showSyncBanner(msg) {
  if (!msg) {
    syncBanner.classList.add("hidden");
    syncBanner.textContent = "";
  } else {
    syncBanner.textContent = msg;
    syncBanner.classList.remove("hidden");
  }
}

// ─── Emoji Picker Setup ─────────────────────────────────────────────────────
EMOJI_LIST.forEach((em) => {
  const b = document.createElement("button");
  b.type = "button";
  b.className = "emoji-btn";
  b.textContent = em;
  b.addEventListener("click", () => {
    const start = composerInput.selectionStart ?? composerInput.value.length;
    const end = composerInput.selectionEnd ?? composerInput.value.length;
    composerInput.value =
      composerInput.value.slice(0, start) + em + composerInput.value.slice(end);
    composerInput.focus();
    composerInput.setSelectionRange(start + em.length, start + em.length);
  });
  emojiPicker.appendChild(b);
});

// ─── Real QR + Pairing Code Session Registration ────────────────────────────
async function startPairingSession() {
  clearError(pairError);
  if (unsubPairListener) { unsubPairListener(); unsubPairListener = null; }

  activeSessionId = randomHex(12);
  activePairKey = randomHex(16);
  activePairCode = randomPairCode();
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
              "). Deploy Cloud Functions (Blaze plan) OR sign in right now with one click:";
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
        showError(pairError, `Pairing sync note: ${err.message}. You can sign in using Google or Phone OTP tabs.`);
      }
    );
  } catch (err) {
    showError(pairError, `Could not create cloud pairing session: ${err.message}`);
    sessionStatus.textContent = "Offline / Check Firestore rules";
  }
}

// ─── Tabs ───────────────────────────────────────────────────────────────────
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
  webGoogleSignInBtn.disabled = true;
  webGoogleSignInBtn.textContent = "Opening Google Sign-In...";
  try {
    const provider = new GoogleAuthProvider();
    await signInWithPopup(auth, provider);
  } catch (err) {
    showError(webGoogleError, err.message || "Google sign-in failed.");
  } finally {
    webGoogleSignInBtn.disabled = false;
    webGoogleSignInBtn.textContent = "Continue with Google";
  }
});

// ─── Direct Phone Number OTP Login on Desktop ───────────────────────────────
function resetRecaptcha() {
  if (recaptchaVerifier) {
    try { recaptchaVerifier.clear(); } catch (_) {}
    recaptchaVerifier = null;
  }
  const container = document.getElementById("recaptcha-container");
  if (container) container.innerHTML = "";
}

webSendOtpBtn.addEventListener("click", async () => {
  clearError(webPhoneError);
  const raw = webPhoneInput.value.replace(/[\s\-().]/g, "").replace(/^0+/, "");
  if (!raw || raw.length < 7) {
    showError(webPhoneError, "Enter a valid mobile number.");
    return;
  }
  const e164 = raw.startsWith("+") ? raw : `${countryCodeSelect.value}${raw}`;
  webPhoneStatus.textContent = `Sending OTP to ${e164}...`;
  webSendOtpBtn.disabled = true;
  try {
    if (!recaptchaVerifier) {
      recaptchaVerifier = new RecaptchaVerifier(auth, "recaptcha-container", { size: "normal" });
    }
    confirmationResult = await signInWithPhoneNumber(auth, e164, recaptchaVerifier);
    webOtpVerifyWrap.classList.remove("hidden");
    webPhoneStatus.textContent = `OTP sent to ${e164}. Enter the 6-digit code below.`;
    webOtpInput.focus();
  } catch (err) {
    webPhoneStatus.textContent = "";
    resetRecaptcha();
    showError(webPhoneError, err.message || "OTP send failed. Ensure Phone Auth is enabled in Firebase Console.");
  } finally {
    webSendOtpBtn.disabled = false;
  }
});

webVerifyOtpBtn.addEventListener("click", async () => {
  clearError(webPhoneError);
  const code = webOtpInput.value.replace(/\D/g, "").trim();
  if (!confirmationResult || code.length < 6) {
    showError(webPhoneError, "Enter the full 6-digit OTP code.");
    return;
  }
  webVerifyOtpBtn.disabled = true;
  try {
    await confirmationResult.confirm(code);
  } catch (err) {
    showError(webPhoneError, err.message || "Invalid OTP code.");
  } finally {
    webVerifyOtpBtn.disabled = false;
  }
});

// ─── Best-Effort User Profile Sync on Web Login ─────────────────────────────
async function ensureWebProfile(user) {
  try {
    await setDoc(
      doc(db, "users", user.uid),
      {
        uid: user.uid,
        online: true,
        lastSeen: serverTimestamp(),
      },
      { merge: true }
    );
  } catch (_) {}
}

// ─── Live Firestore Chats & Messages Sync ───────────────────────────────────
function subscribeChats(user) {
  if (unsubChats) unsubChats();
  lastKnownChatTimestamps.clear();
  const q = query(
    collection(db, "chats"),
    where("participants", "array-contains", user.uid),
    limit(80)
  );
  unsubChats = onSnapshot(
    q,
    (snap) => {
      showSyncBanner("");
      const firstLoad = lastKnownChatTimestamps.size === 0;
      chatsCache = snap.docs
        .map((d) => ({ id: d.id, ...d.data() }))
        .sort((a, b) => (b.updatedAt?.toMillis?.() || 0) - (a.updatedAt?.toMillis?.() || 0));

      let shouldChime = false;
      chatsCache.forEach((c) => {
        const ms = c.updatedAt?.toMillis?.() || 0;
        const prev = lastKnownChatTimestamps.get(c.id) || 0;
        if (!firstLoad && ms > prev && c.lastSenderId !== user.uid && (c.id !== activeChatId || document.hidden)) {
          shouldChime = true;
        }
        lastKnownChatTimestamps.set(c.id, ms);
      });
      if (shouldChime) playChime();
      renderChats(chatSearchInput.value, user.uid);
    },
    (err) => {
      showSyncBanner(`Sync issue: ${err.message}`);
    }
  );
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
  const items = chatsCache.filter((c) => {
    if (!term) return true;
    const title = getChatTitle(c, myUid).toLowerCase();
    const last = (c.lastMessage || "").toLowerCase();
    return title.includes(term) || last.includes(term);
  });

  if (items.length === 0) {
    const empty = document.createElement("li");
    empty.className = "chat-item";
    empty.style.justifyContent = "center";
    empty.style.color = "var(--muted)";
    empty.textContent = term ? "No matching chats found." : "No chats yet. Start a chat on Android!";
    chatListEl.appendChild(empty);
    return;
  }

  items.forEach((chat) => {
    const title = getChatTitle(chat, myUid);
    const unread = (chat.unreadCounts && Number(chat.unreadCounts[myUid])) || 0;

    const li = document.createElement("li");
    li.className = "chat-item" + (chat.id === activeChatId ? " active" : "");

    const av = document.createElement("div");
    av.className = "avatar";
    av.style.background = avatarColor(chat.id);
    av.textContent = chat.savedVault ? "★" : chat.aiChat ? "AI" : initials(title);

    const body = document.createElement("div");
    body.className = "chat-item-body";

    const top = document.createElement("div");
    top.className = "chat-item-top";
    const nameEl = document.createElement("div");
    nameEl.className = "chat-item-name";
    nameEl.textContent = title;
    const timeEl = document.createElement("div");
    timeEl.className = "chat-item-time";
    timeEl.textContent = formatListTime(chat.updatedAt);
    top.append(nameEl, timeEl);

    const bottom = document.createElement("div");
    bottom.className = "chat-item-bottom";
    const lastEl = document.createElement("div");
    lastEl.className = "chat-item-last";
    if (unread > 0) lastEl.style.fontWeight = "700";
    lastEl.textContent = chat.lastMessage?.startsWith("e2ee:")
      ? "🔒 Encrypted message"
      : (chat.lastMessage || "Open to view messages");
    bottom.appendChild(lastEl);

    if (unread > 0) {
      const badge = document.createElement("span");
      badge.className = "unread-pill";
      badge.textContent = unread > 99 ? "99+" : String(unread);
      bottom.appendChild(badge);
    }

    body.append(top, bottom);
    li.append(av, body);
    li.addEventListener("click", () => selectChat(chat, myUid));
    chatListEl.appendChild(li);
  });
}

function setReplyTarget(msg) {
  replyTarget = msg;
  if (!msg) {
    replyBar.classList.add("hidden");
    return;
  }
  replyBarSender.textContent = msg.senderName || "Message";
  replyBarText.textContent = msg.text?.startsWith("e2ee:")
    ? "🔒 Encrypted message"
    : (msg.text || `[${msg.fileType || "media"}]`);
  replyBar.classList.remove("hidden");
  composerInput.focus();
}

function renderMessages(myUid) {
  messagesArea.innerHTML = "";
  const term = msgSearchInput.value.toLowerCase().trim();
  const visible = messagesCache.filter((m) => !m.deleted);

  if (visible.length === 0) {
    const empty = document.createElement("div");
    empty.className = "empty-chat";
    empty.textContent = "No messages yet. Say hello!";
    messagesArea.appendChild(empty);
    msgSearchCount.textContent = "";
    return;
  }

  let matchCount = 0;
  let lastDate = "";
  visible.forEach((m) => {
    const dateLabel = formatDateLabel(m.timestamp);
    if (dateLabel && dateLabel !== lastDate) {
      lastDate = dateLabel;
      const divider = document.createElement("div");
      divider.className = "date-divider";
      divider.textContent = dateLabel;
      messagesArea.appendChild(divider);
    }

    const isMine = m.senderId === myUid;
    const isMatch = term && (m.text || "").toLowerCase().includes(term);
    if (isMatch) matchCount++;

    const row = document.createElement("div");
    row.className = `msg-row ${isMine ? "out" : "in"}${isMatch ? " highlight" : ""}`;

    const bubble = document.createElement("div");
    bubble.className = `msg ${isMine ? "out" : "in"}`;

    if (activeChatObj?.group && !isMine && m.senderName) {
      const s = document.createElement("div");
      s.className = "msg-sender";
      s.textContent = m.senderName;
      bubble.appendChild(s);
    }

    if (m.replyToText) {
      const qBox = document.createElement("div");
      qBox.className = "msg-quote";
      const qs = document.createElement("strong");
      qs.textContent = m.replyToSender || "Reply";
      const qt = document.createElement("span");
      qt.textContent = m.replyToText.startsWith("e2ee:") ? "🔒 Encrypted message" : m.replyToText;
      qBox.append(qs, qt);
      bubble.appendChild(qBox);
    }

    // Media rendering matching Android ChatMessage schema (mediaUrl / fileData)
    const src = m.mediaUrl || (m.fileData?.startsWith("data:") ? m.fileData : "");
    if (m.fileType === "image" && src) {
      const img = document.createElement("img");
      img.className = "msg-media";
      img.src = src;
      img.alt = m.fileName || "Photo";
      img.addEventListener("click", () => window.open(src, "_blank", "noopener"));
      bubble.appendChild(img);
    } else if (m.fileType === "video" && src) {
      const v = document.createElement("video");
      v.src = src;
      v.controls = true;
      bubble.appendChild(v);
    } else if (m.fileType === "audio" && src) {
      const a = document.createElement("audio");
      a.src = src;
      a.controls = true;
      bubble.appendChild(a);
    } else if (m.fileType === "poll" && m.pollQuestion) {
      const p = document.createElement("div");
      p.className = "poll-box";
      const pq = document.createElement("strong");
      pq.textContent = `📊 ${m.pollQuestion}`;
      p.appendChild(pq);
      const votes = Object.values(m.pollVotes || {});
      (m.pollOptions || []).forEach((opt, idx) => {
        const line = document.createElement("div");
        line.className = "poll-opt";
        const count = votes.filter((v) => Number(v) === idx).length;
        const lSpan = document.createElement("span");
        lSpan.textContent = opt;
        const rSpan = document.createElement("strong");
        rSpan.textContent = String(count);
        line.append(lSpan, rSpan);
        p.appendChild(line);
      });
      bubble.appendChild(p);
    } else if (m.fileType === "location" && (m.latitude || m.longitude)) {
      const loc = document.createElement("a");
      loc.href = `https://maps.google.com/?q=${encodeURIComponent(`${m.latitude},${m.longitude}`)}`;
      loc.target = "_blank";
      loc.rel = "noopener noreferrer";
      loc.textContent = `📍 ${m.locationLabel || `${m.latitude.toFixed(4)}, ${m.longitude.toFixed(4)}`}`;
      bubble.appendChild(loc);
    }

    const body = document.createElement("div");
    body.className = "msg-text";
    if (m.text?.startsWith("e2ee:")) {
      body.textContent = "🔒 Encrypted message (open on Android to decrypt)";
    } else if (m.text) {
      appendLinkedText(body, m.text);
    } else if (!src && m.fileType !== "poll" && m.fileType !== "location") {
      body.textContent = `[${m.fileType || "media"}] ${m.fileName || ""}`;
    }
    if (body.childNodes.length > 0) bubble.appendChild(body);

    const meta = document.createElement("div");
    meta.className = "msg-meta";
    if (m.edited) {
      const ed = document.createElement("span");
      ed.textContent = "edited";
      meta.appendChild(ed);
    }
    const timeEl = document.createElement("span");
    timeEl.textContent = formatTime(m.timestamp);
    meta.appendChild(timeEl);
    if (isMine) {
      const readBy = Array.isArray(m.readBy) ? m.readBy : [];
      const seen = readBy.some((uid) => uid !== myUid);
      const ticks = document.createElement("span");
      ticks.className = seen ? "ticks read" : "ticks";
      ticks.textContent = seen ? "✓✓" : "✓";
      meta.appendChild(ticks);
    }
    bubble.appendChild(meta);
    row.appendChild(bubble);

    // Reactions row
    const reactionValues = Object.values(m.reactions || {}).filter(Boolean);
    if (reactionValues.length > 0) {
      const counts = new Map();
      reactionValues.forEach((em) => counts.set(em, (counts.get(em) || 0) + 1));
      const rRow = document.createElement("div");
      rRow.className = "msg-reactions";
      counts.forEach((cnt, em) => {
        const chip = document.createElement("span");
        chip.textContent = cnt > 1 ? `${em}${cnt}` : em;
        rRow.appendChild(chip);
      });
      row.appendChild(rRow);
    }

    // Hover/focus action strip
    const actions = document.createElement("div");
    actions.className = "msg-actions";
    const rBtn = document.createElement("button");
    rBtn.type = "button";
    rBtn.className = "msg-act-btn";
    rBtn.title = "Reply";
    rBtn.textContent = "↩";
    rBtn.addEventListener("click", () => setReplyTarget(m));
    actions.appendChild(rBtn);

    const cBtn = document.createElement("button");
    cBtn.type = "button";
    cBtn.className = "msg-act-btn";
    cBtn.title = "Copy";
    cBtn.textContent = "📋";
    cBtn.addEventListener("click", () => {
      navigator.clipboard?.writeText(m.text || "").catch(() => {});
      showToast("Copied message");
    });
    actions.appendChild(cBtn);

    QUICK_REACTIONS.forEach((em) => {
      const eBtn = document.createElement("button");
      eBtn.type = "button";
      eBtn.className = "msg-act-btn";
      eBtn.textContent = em;
      eBtn.title = `React ${em}`;
      eBtn.addEventListener("click", async () => {
        try {
          const cur = m.reactions?.[myUid];
          await updateDoc(doc(db, "chats", activeChatId, "messages", m.id), {
            [`reactions.${myUid}`]: cur === em ? "" : em,
          });
        } catch (err) {
          showToast(`Reaction failed: ${err.message}`);
        }
      });
      actions.appendChild(eBtn);
    });

    if (isMine) {
      const dBtn = document.createElement("button");
      dBtn.type = "button";
      dBtn.className = "msg-act-btn";
      dBtn.title = "Delete";
      dBtn.textContent = "🗑";
      dBtn.addEventListener("click", async () => {
        if (!confirm("Delete this message for everyone?")) return;
        try {
          await updateDoc(doc(db, "chats", activeChatId, "messages", m.id), {
            deleted: true,
            text: "",
          });
          showToast("Message deleted");
        } catch (err) {
          showToast(`Delete failed: ${err.message}`);
        }
      });
      actions.appendChild(dBtn);
    }

    row.appendChild(actions);
    messagesArea.appendChild(row);
  });

  msgSearchCount.textContent = term ? `${matchCount} match${matchCount === 1 ? "" : "es"}` : "";
}

function selectChat(chat, myUid) {
  activeChatId = chat.id;
  activeChatObj = chat;
  setReplyTarget(null);
  emojiPicker.classList.add("hidden");
  workspaceScreen.classList.add("chat-open");

  const title = getChatTitle(chat, myUid);
  activeChatTitle.textContent = title;
  activeChatSub.textContent = chat.group
    ? `${(chat.participants || []).length} members`
    : chat.savedVault
      ? "Private cloud notes"
      : "Direct synced chat";
  activeChatAvatar.textContent = chat.savedVault ? "★" : chat.aiChat ? "AI" : initials(title);
  activeChatAvatar.style.background = avatarColor(chat.id);
  activeChatAvatar.classList.remove("hidden");
  msgSearchToggleBtn.classList.remove("hidden");

  renderChats(chatSearchInput.value, myUid);

  // Clear unread count for this user best-effort
  if ((chat.unreadCounts && Number(chat.unreadCounts[myUid])) > 0) {
    updateDoc(doc(db, "chats", chat.id), { [`unreadCounts.${myUid}`]: 0 }).catch(() => {});
  }

  if (unsubMessages) unsubMessages();
  // Query DESC + reverse so long chats always display the LATEST 150 messages
  const q = query(
    collection(db, "chats", chat.id, "messages"),
    orderBy("timestamp", "desc"),
    limit(150)
  );
  unsubMessages = onSnapshot(
    q,
    (snap) => {
      const stickBottom =
        messagesArea.scrollTop + messagesArea.clientHeight >= messagesArea.scrollHeight - 100 ||
        messagesCache.length === 0;
      messagesCache = snap.docs
        .map((d) => ({ id: d.id, ...d.data() }))
        .reverse();
      renderMessages(myUid);
      if (stickBottom) messagesArea.scrollTop = messagesArea.scrollHeight;
    },
    (err) => {
      showSyncBanner(`Could not load messages: ${err.message}`);
    }
  );
}

composerForm.addEventListener("submit", async (e) => {
  e.preventDefault();
  const user = auth.currentUser;
  const text = composerInput.value.trim();
  if (!user || !activeChatId || !text) return;

  const myName = user.displayName || user.phoneNumber || user.email || "Web User";
  const reply = replyTarget;
  composerInput.value = "";
  setReplyTarget(null);
  emojiPicker.classList.add("hidden");

  try {
    await addDoc(collection(db, "chats", activeChatId, "messages"), {
      senderId: user.uid,
      senderName: myName,
      text,
      fileType: "text",
      replyToId: reply?.id || "",
      replyToSender: reply?.senderName || "",
      replyToText: reply?.text || "",
      readBy: [user.uid],
      timestamp: serverTimestamp(),
    });
    await setDoc(
      doc(db, "chats", activeChatId),
      {
        lastMessage: text,
        lastSenderId: user.uid,
        lastSenderName: myName,
        updatedAt: serverTimestamp(),
      },
      { merge: true }
    );
  } catch (err) {
    composerInput.value = text;
    showToast(`Could not send: ${err.message}`);
  }
});

// ─── Remote Logout Listener (ONLY for QR-linked sessions) ───────────────────
function watchRevocation(sessionId) {
  if (!sessionId) return;
  if (unsubRevokeListener) unsubRevokeListener();
  unsubRevokeListener = onSnapshot(
    doc(db, "webSessions", sessionId),
    async (snap) => {
      if (snap.exists() && snap.data()?.status === "revoked") {
        localStorage.removeItem("chatwave_web_session_id");
        currentLinkedSessionId = "";
        await signOut(auth);
      }
    },
    () => {}
  );
}

// ─── Global Auth State Gate ─────────────────────────────────────────────────
onAuthStateChanged(auth, (user) => {
  if (user) {
    if (unsubPairListener) { unsubPairListener(); unsubPairListener = null; }
    pairScreen.classList.add("hidden");
    workspaceScreen.classList.remove("hidden");
    const display = user.displayName || user.phoneNumber || user.email || "Connected";
    signedInUserLabel.textContent = display;
    myAvatar.textContent = initials(display);
    myAvatar.style.background = avatarColor(user.uid);
    ensureWebProfile(user);
    subscribeChats(user);
    if (currentLinkedSessionId) watchRevocation(currentLinkedSessionId);
  } else {
    if (unsubChats) { unsubChats(); unsubChats = null; }
    if (unsubMessages) { unsubMessages(); unsubMessages = null; }
    if (unsubRevokeListener) { unsubRevokeListener(); unsubRevokeListener = null; }
    activeChatId = "";
    activeChatObj = null;
    chatsCache = [];
    messagesCache = [];
    workspaceScreen.classList.add("hidden");
    workspaceScreen.classList.remove("chat-open");
    pairScreen.classList.remove("hidden");
    qrSessionStarted = false;
    const activeTab = document.querySelector(".tab-btn.active")?.dataset?.tab;
    if (activeTab === "qr") {
      qrSessionStarted = true;
      startPairingSession();
    }
  }
});

// ─── Controls & Keyboard Shortcuts ──────────────────────────────────────────
refreshQrBtn.addEventListener("click", startPairingSession);
copyPairCodeBtn.addEventListener("click", () => {
  if (!activePairCode) return;
  navigator.clipboard?.writeText(activePairCode).catch(() => {});
  showToast("Pairing code copied!");
});
pairThemeBtn.addEventListener("click", toggleDarkMode);
themeToggleBtn.addEventListener("click", toggleDarkMode);
soundToggleBtn.addEventListener("click", () => {
  soundEnabled = !soundEnabled;
  localStorage.setItem("cw_sound", soundEnabled ? "1" : "0");
  soundToggleBtn.textContent = soundEnabled ? "🔔" : "🔕";
  showToast(soundEnabled ? "Message chime ON" : "Message chime muted");
});
chatSearchInput.addEventListener("input", (e) => renderChats(e.target.value));
mobileBackBtn.addEventListener("click", () => workspaceScreen.classList.remove("chat-open"));
replyCancelBtn.addEventListener("click", () => setReplyTarget(null));
emojiToggleBtn.addEventListener("click", () => emojiPicker.classList.toggle("hidden"));
msgSearchToggleBtn.addEventListener("click", () => {
  msgSearchBar.classList.toggle("hidden");
  if (!msgSearchBar.classList.contains("hidden")) msgSearchInput.focus();
});
msgSearchCloseBtn.addEventListener("click", () => {
  msgSearchInput.value = "";
  msgSearchBar.classList.add("hidden");
  renderMessages(auth.currentUser?.uid);
});
msgSearchInput.addEventListener("input", () => renderMessages(auth.currentUser?.uid));

document.addEventListener("keydown", (e) => {
  if (e.key === "Escape") {
    emojiPicker.classList.add("hidden");
    setReplyTarget(null);
    if (!msgSearchBar.classList.contains("hidden")) {
      msgSearchInput.value = "";
      msgSearchBar.classList.add("hidden");
      renderMessages(auth.currentUser?.uid);
    }
  }
});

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
