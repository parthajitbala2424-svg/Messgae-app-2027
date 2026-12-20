const { onDocumentCreated } = require("firebase-functions/v2/firestore");
const { onSchedule } = require("firebase-functions/v2/scheduler");
const { onCall, HttpsError } = require("firebase-functions/v2/https");
const crypto = require("crypto");
const { getFirestore } = require("firebase-admin/firestore");
const admin = require("firebase-admin");

admin.initializeApp();

const DATABASE_ID = "ai-studio-android-chatwave-2ba5973a-9386-4d41-b039-91604524de86";
const db = getFirestore(DATABASE_ID);
const messaging = admin.messaging();

/**
 * Triggers whenever a new chat message is created:
 * 1) Sends high-priority FCM data notifications to background/offline recipients.
 * 2) Sends server-side Business Greeting or Away Auto-Reply securely on behalf of the business user.
 */
exports.onNewMessagePush = onDocumentCreated(
  { document: "chats/{chatId}/messages/{messageId}", database: DATABASE_ID },
  async (event) => {
  const snap = event.data;
  if (!snap) return;

  const message = snap.data();
  const chatId = event.params.chatId;
  const senderId = message.senderId || "";
  if (!senderId || message.silent === true) return;

  const chatSnap = await db.collection("chats").doc(chatId).get();
  if (!chatSnap.exists) return;
  const chat = chatSnap.data();

  const participants = Array.isArray(chat.participants) ? chat.participants : [];
  const mutedBy = Array.isArray(chat.mutedBy) ? chat.mutedBy : [];
  const recipientIds = participants.filter((uid) => uid !== senderId && !mutedBy.includes(uid));

  const senderTitle = chat.group ? `${chat.groupName || "Group"} • ${message.senderName || "Member"}` : (message.senderName || "ChatWave");
  const rawPreview = buildMessagePreview(message);

  // 1) FCM Push Notification fan-out
  const tokenDocs = await Promise.all(
    recipientIds.map((uid) => db.collection("users").doc(uid).get())
  );

  const tokens = [];
  const businessAutoReplies = [];

  for (const doc of tokenDocs) {
    if (!doc.exists) continue;
    const u = doc.data();
    if (u.fcmToken && typeof u.fcmToken === "string") {
      tokens.push(u.fcmToken);
    }

    // 2) Server-side Business Auto-Reply (only for 1-to-1 chats, avoiding loops)
    if (!chat.group && !message.isAutoReply && u.businessAccount === true && u.awayReplyEnabled === true) {
      const replyText = (u.businessAwayMessage || u.businessGreeting || "").trim();
      if (replyText.length > 0 && !u.online) {
        businessAutoReplies.push({
          businessUid: doc.id,
          businessName: u.name || "Business Account",
          replyText,
        });
      }
    }
  }

  if (tokens.length > 0) {
    await messaging.sendEachForMulticast({
      tokens,
      data: {
        type: "message",
        chatId,
        senderTitle,
        preview: rawPreview,
      },
      android: {
        priority: "high",
        ttl: 3600 * 1000,
      },
    });
  }

  for (const autoReply of businessAutoReplies) {
    await db.collection("chats").doc(chatId).collection("messages").add({
      senderId: autoReply.businessUid,
      senderName: autoReply.businessName,
      text: autoReply.replyText,
      fileType: "text",
      isAutoReply: true,
      readBy: [autoReply.businessUid],
      timestamp: admin.firestore.FieldValue.serverTimestamp(),
    });
    await db.collection("chats").doc(chatId).set(
      {
        lastMessage: autoReply.replyText,
        lastSenderId: autoReply.businessUid,
        updatedAt: admin.firestore.FieldValue.serverTimestamp(),
      },
      { merge: true }
    );
  }
});

/**
 * Triggers high-priority CallStyle ringing FCM notification when a new call starts.
 */
exports.onIncomingCallPush = onDocumentCreated(
  { document: "calls/{callId}", database: DATABASE_ID },
  async (event) => {
  const snap = event.data;
  if (!snap) return;

  const call = snap.data();
  if (call.status !== "ringing" || !call.calleeId) return;

  const calleeSnap = await db.collection("users").doc(call.calleeId).get();
  if (!calleeSnap.exists) return;
  const token = calleeSnap.data().fcmToken;
  if (!token) return;

  await messaging.send({
    token,
    data: {
      type: "call",
      callId: event.params.callId,
      callerName: call.callerName || "ChatWave Call",
      callType: call.callType || "audio",
    },
    android: {
      priority: "high",
      ttl: 30 * 1000,
    },
  });
});

/**
 * Scheduled daily job to clean up expired 24-hour status stories.
 */
exports.cleanupExpiredStatuses = onSchedule("every 6 hours", async () => {
  const cutoff = admin.firestore.Timestamp.fromMillis(Date.now() - 24 * 60 * 60 * 1000);
  const expiredSnap = await db.collection("statuses").where("createdAt", "<", cutoff).limit(200).get();
  if (expiredSnap.empty) return;

  const batch = db.batch();
  expiredSnap.docs.forEach((doc) => batch.delete(doc.ref));
  await batch.commit();
});

/**
 * HTTPS Callable Function used by ChatWave Web Companion after the user approves
 * pairing via QR scan or 8-char pairing code on Android.
 * Verifies SHA-256(pairKey) in constant time and mints a one-time Firebase Custom Token.
 */
exports.claimWebSession = onCall({ cors: true }, async (request) => {
  const sessionId = typeof request.data?.sessionId === "string" ? request.data.sessionId.trim() : "";
  const pairKey = typeof request.data?.pairKey === "string" ? request.data.pairKey.trim() : "";
  if (sessionId.length < 16 || pairKey.length < 12) {
    throw new HttpsError("invalid-argument", "Invalid pairing session credentials.");
  }

  const ref = db.collection("webSessions").doc(sessionId);
  const snap = await ref.get();
  if (!snap.exists) {
    throw new HttpsError("not-found", "Pairing session not found or expired.");
  }

  const session = snap.data();
  if (session.status !== "approved" || !session.ownerUid) {
    throw new HttpsError("failed-precondition", "Session has not been approved on your phone yet.");
  }

  const createdMs = session.createdAt?.toMillis ? session.createdAt.toMillis() : Date.now();
  if (Date.now() - createdMs > 10 * 60 * 1000) {
    await ref.delete().catch(() => {});
    throw new HttpsError("deadline-exceeded", "Pairing session expired. Please refresh the QR code.");
  }

  const expectedHash = String(session.pairKeyHash || "");
  const providedHash = crypto.createHash("sha256").update(pairKey).digest("hex");
  const expectedBuf = Buffer.from(expectedHash, "utf8");
  const providedBuf = Buffer.from(providedHash, "utf8");
  if (expectedBuf.length !== providedBuf.length || !crypto.timingSafeEqual(expectedBuf, providedBuf)) {
    throw new HttpsError("permission-denied", "Pairing key mismatch.");
  }

  const ownerUid = session.ownerUid;
  let customToken;
  try {
    customToken = await admin.auth().createCustomToken(ownerUid, {
      linkedWebSession: sessionId,
    });
  } catch (err) {
    console.error("createCustomToken failed:", err);
    throw new HttpsError(
      "permission-denied",
      "Cloud Function needs IAM Service Account Token Creator role & iamcredentials.googleapis.com enabled."
    );
  }

  await ref.update({
    status: "claimed",
    claimedAt: admin.firestore.FieldValue.serverTimestamp(),
  });
  if (session.pairCode) {
    await db.collection("pairingCodes").doc(String(session.pairCode)).delete().catch(() => {});
  }

  return {
    customToken,
    ownerUid,
    ownerName: session.ownerName || "ChatWave User",
  };
});

function buildMessagePreview(message) {
  if (message.text && typeof message.text === "string" && message.text.startsWith("e2ee:")) {
    return "🔒 Encrypted message";
  }
  switch (message.fileType) {
    case "image": return "📷 Photo";
    case "video": return "🎥 Video";
    case "audio": return "🎤 Voice message";
    case "document": return `📄 ${message.fileName || "Document"}`;
    case "location": return "📍 Location";
    case "poll": return `📊 Poll: ${message.pollQuestion || ""}`;
    case "split_bill": return `💸 Split Bill`;
    case "order": return `🛍️ Order: ${message.orderTitle || ""}`;
    default: return (message.text || "New message").slice(0, 120);
  }
}
