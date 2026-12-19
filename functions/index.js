const { onDocumentCreated } = require("firebase-functions/v2/firestore");
const { onSchedule } = require("firebase-functions/v2/scheduler");
const admin = require("firebase-admin");

admin.initializeApp();

const db = admin.firestore();
const messaging = admin.messaging();

/**
 * Triggers whenever a new chat message is created:
 * 1) Sends high-priority FCM data notifications to background/offline recipients.
 * 2) Sends server-side Business Greeting or Away Auto-Reply securely on behalf of the business user.
 */
exports.onNewMessagePush = onDocumentCreated("chats/{chatId}/messages/{messageId}", async (event) => {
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
exports.onIncomingCallPush = onDocumentCreated("calls/{callId}", async (event) => {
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
