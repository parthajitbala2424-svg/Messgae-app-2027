const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const ALICE_UID = "alice_123";
const BOB_UID = "bob_456";
const CHARLIE_UID = "charlie_789";

const [emulatorHost, emulatorPortStr] = (process.env.FIRESTORE_EMULATOR_HOST || "127.0.0.1:8085").split(":");
const emulatorPort = parseInt(emulatorPortStr, 10);

before(async () => {
  const rules = fs.readFileSync("./firestore.rules", "utf8");
  testEnv = await initializeTestEnvironment({
    projectId: PROJECT_ID,
    firestore: {
      rules,
      host: emulatorHost,
      port: emulatorPort,
    },
  });
});

after(async () => {
  if (testEnv) await testEnv.cleanup();
});

beforeEach(async () => {
  if (testEnv) await testEnv.clearFirestore();
});

test("Users: owner can create/update with ReadReceipts privacy fields; non-owner fails", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).set({
      name: "Alice",
      email: "alice@example.com",
      username: "alice",
      online: true,
      showReadReceipts: false,
      showOnlineStatus: true,
      lastSeen: new Date(Date.now() - 1000),
    })
  );

  await assertFails(
    bobDb.collection("users").doc(ALICE_UID).update({ name: "Hacked" })
  );
});

test("Calls: caller can create ringing video call; callee can accept/end; third-party fails", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const charlieDb = testEnv.authenticatedContext(CHARLIE_UID).firestore();

  await assertSucceeds(
    aliceDb.collection("calls").doc("call_1").set({
      callerId: ALICE_UID,
      callerName: "Alice",
      callerPhoto: "",
      calleeId: BOB_UID,
      calleeName: "Bob",
      calleePhoto: "",
      chatId: "chat_1",
      callType: "video",
      status: "ringing",
      callerMicMuted: false,
      calleeMicMuted: false,
      callerVideoOn: true,
      calleeVideoOn: true,
      durationSec: 0,
      createdAt: new Date(Date.now() - 1000),
    })
  );

  // Callee observes incoming ringing calls (matches ChatRepository.observeIncomingCalls)
  await assertSucceeds(
    bobDb.collection("calls").where("calleeId", "==", BOB_UID).where("status", "==", "ringing").get()
  );

  // Callee accepts call & adds ICE candidate; third-party fails
  await assertSucceeds(
    bobDb.collection("calls").doc("call_1").update({ status: "active", answerSdp: "v=0..." })
  );
  await assertSucceeds(
    bobDb.collection("calls").doc("call_1").collection("iceCandidates").add({
      senderId: BOB_UID,
      sdpMid: "0",
      sdpMLineIndex: 0,
      sdp: "candidate:1 1 udp 2122260223 192.168.1.1 54400 typ host",
    })
  );
  await assertFails(
    charlieDb.collection("calls").doc("call_1").collection("iceCandidates").add({
      senderId: CHARLIE_UID,
      sdpMid: "0",
      sdpMLineIndex: 0,
      sdp: "candidate:hijack",
    })
  );

  // Third-party Charlie cannot read or hijack call
  await assertFails(charlieDb.collection("calls").doc("call_1").get());
  await assertFails(charlieDb.collection("calls").doc("call_1").update({ status: "ended" }));

  // Unauthenticated cannot create or read calls
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  await assertFails(unauthDb.collection("calls").doc("call_1").get());
});

test("Chats & Messages: participants can mark unread/read and update readBy; non-participants blocked", async () => {
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    const fsDb = ctx.firestore();
    await fsDb.collection("chats").doc("chat_1").set({
      participants: [ALICE_UID, BOB_UID],
      group: false,
      unreadCounts: { [ALICE_UID]: 0, [BOB_UID]: 1 },
      lastMessageReadBy: [ALICE_UID],
    });
    await fsDb.collection("chats").doc("chat_1").collection("messages").doc("msg_1").set({
      senderId: ALICE_UID,
      text: "Hello",
      readBy: [ALICE_UID],
    });
  });

  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const charlieDb = testEnv.authenticatedContext(CHARLIE_UID).firestore();

  await assertSucceeds(
    bobDb.collection("chats").doc("chat_1").update({
      [`unreadCounts.${BOB_UID}`]: 0,
      lastMessageReadBy: [ALICE_UID, BOB_UID],
    })
  );
  await assertSucceeds(
    bobDb.collection("chats").doc("chat_1").collection("messages").doc("msg_1").update({
      readBy: [ALICE_UID, BOB_UID],
    })
  );
  await assertFails(
    charlieDb.collection("chats").doc("chat_1").get()
  );
});

test("View-Once wipe by recipient & User Cloud Backups/Sessions permissions", async () => {
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    const fsDb = ctx.firestore();
    await fsDb.collection("chats").doc("chat_2").set({
      participants: [ALICE_UID, BOB_UID],
      group: false,
    });
    await fsDb.collection("chats").doc("chat_2").collection("messages").doc("vo_1").set({
      senderId: ALICE_UID,
      fileType: "image",
      fileData: "secret_base64",
      viewOnce: true,
      viewOnceOpened: false,
    });
  });

  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();

  // Recipient can mark view-once opened & wipe fileData
  await assertSucceeds(
    bobDb.collection("chats").doc("chat_2").collection("messages").doc("vo_1").update({
      viewOnceOpened: true,
      fileData: "",
    })
  );

  // Recipient cannot mutate message text
  await assertFails(
    bobDb.collection("chats").doc("chat_2").collection("messages").doc("vo_1").update({
      text: "Tampered",
    })
  );

  // Owner can write/read backups and sessions; non-owner fails
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("backups").doc("latest").set({
      updatedAt: 12345,
      gmail: "alice@gmail.com",
    })
  );
  await assertFails(
    bobDb.collection("users").doc(ALICE_UID).collection("backups").doc("latest").get()
  );
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("sessions").doc("dev_1").set({
      deviceName: "Pixel 9",
    })
  );
  await assertFails(
    bobDb.collection("users").doc(ALICE_UID).collection("sessions").doc("dev_1").get()
  );
});

test("Communities, Split Bill, and Order Card rules", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const charlieDb = testEnv.authenticatedContext(CHARLIE_UID).firestore();

  await assertSucceeds(
    aliceDb.collection("communities").doc("comm_1").set({
      name: "Builders",
      ownerId: ALICE_UID,
      adminIds: [ALICE_UID],
      memberIds: [ALICE_UID],
      linkedChatIds: [],
      announcementText: "Welcome!",
    })
  );
  await assertSucceeds(
    bobDb.collection("communities").doc("comm_1").update({
      memberIds: [ALICE_UID, BOB_UID],
      updatedAt: new Date(),
    })
  );
  await assertFails(
    bobDb.collection("communities").doc("comm_1").update({
      announcementText: "Hijacked",
    })
  );

  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    const fsDb = ctx.firestore();
    await fsDb.collection("chats").doc("grp_1").set({
      participants: [ALICE_UID, BOB_UID],
      group: true,
      requireMemberApproval: true,
      pendingMemberIds: [],
    });
    await fsDb.collection("chats").doc("grp_1").collection("messages").doc("bill_1").set({
      senderId: ALICE_UID,
      fileType: "split_bill",
      splitPaidByMap: { [ALICE_UID]: 0, [BOB_UID]: 250 },
    });
    await fsDb.collection("chats").doc("grp_1").collection("messages").doc("ord_1").set({
      senderId: ALICE_UID,
      fileType: "order",
      orderStatus: "New Order",
    });
  });

  await assertSucceeds(
    charlieDb.collection("chats").doc("grp_1").update({
      pendingMemberIds: [CHARLIE_UID],
    })
  );
  await assertSucceeds(
    bobDb.collection("chats").doc("grp_1").collection("messages").doc("bill_1").update({
      splitPaidByMap: { [ALICE_UID]: 0, [BOB_UID]: 0 },
    })
  );
  await assertSucceeds(
    bobDb.collection("chats").doc("grp_1").collection("messages").doc("ord_1").update({
      orderStatus: "Paid",
    })
  );
});
