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
  if (testEnv) {
    await testEnv.cleanup();
  }
});

beforeEach(async () => {
  if (testEnv) {
    await testEnv.clearFirestore();
  }
});

test("Unauthenticated user: cannot read users collection list", async () => {
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  await assertFails(unauthDb.collection("users").get());
});

test("Authenticated user: can create their own profile and read it", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const userDoc = aliceDb.collection("users").doc(ALICE_UID);
  await assertSucceeds(
    userDoc.set({
      userId: ALICE_UID,
      username: "alice_w",
      displayName: "Alice Wonderland",
      bio: "Hello world!",
      createdAt: new Date(),
    })
  );
  await assertSucceeds(userDoc.get());
});

test("Cross-user access: Charlie cannot read private conversation between Alice and Bob", async () => {
  await testEnv.withSecurityRulesDisabled(async (context) => {
    await context.firestore().collection("conversations").doc("conv_alice_bob").set({
      type: "direct",
      participants: [ALICE_UID, BOB_UID],
      createdAt: new Date(),
    });
  });

  const charlieDb = testEnv.authenticatedContext(CHARLIE_UID).firestore();
  await assertFails(charlieDb.collection("conversations").doc("conv_alice_bob").get());

  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  await assertSucceeds(aliceDb.collection("conversations").doc("conv_alice_bob").get());
});

test("Participant can send message in conversation; non-participant fails", async () => {
  await testEnv.withSecurityRulesDisabled(async (context) => {
    await context.firestore().collection("conversations").doc("conv_alice_bob").set({
      type: "direct",
      participants: [ALICE_UID, BOB_UID],
      createdAt: new Date(),
    });
  });

  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const msgDoc = aliceDb.collection("conversations").doc("conv_alice_bob").collection("messages").doc("msg_1");
  await assertSucceeds(
    msgDoc.set({
      conversationId: "conv_alice_bob",
      senderId: ALICE_UID,
      senderName: "Alice",
      text: "Hey Bob!",
      mediaType: "none",
      status: "sent",
      createdAt: new Date(),
    })
  );

  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const aliceMsgRef = bobDb.collection("conversations").doc("conv_alice_bob").collection("messages").doc("msg_1");
  await assertSucceeds(aliceMsgRef.update({ status: "delivered" }));
  await assertSucceeds(aliceMsgRef.update({ status: "read", readBy: [ALICE_UID, BOB_UID] }));
  // Cannot downgrade status back from read to sent
  await assertFails(aliceMsgRef.update({ status: "sent" }));

  const charlieDb = testEnv.authenticatedContext(CHARLIE_UID).firestore();
  const charlieMsgDoc = charlieDb.collection("conversations").doc("conv_alice_bob").collection("messages").doc("msg_2");
  await assertFails(
    charlieMsgDoc.set({
      conversationId: "conv_alice_bob",
      senderId: CHARLIE_UID,
      senderName: "Charlie",
      text: "Intruder!",
      mediaType: "none",
      status: "sent",
      createdAt: new Date(),
    })
  );
});

test("Exact username lookup: exact doc get succeeds while prefix listing fails for privacy", async () => {
  await testEnv.withSecurityRulesDisabled(async (context) => {
    await context.firestore().collection("usernames").doc("alice_w").set({
      username: "alice_w",
      userId: ALICE_UID,
      createdAt: new Date(),
    });
  });

  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  await assertSucceeds(bobDb.collection("usernames").doc("alice_w").get());
  await assertFails(
    bobDb.collection("usernames").orderBy("username").startAt("ali").endAt("ali\uf8ff").limit(15).get()
  );
  await assertFails(bobDb.collection("usernames").get());
});

test("Friend request: Alice sends request and recipient Bob accepts without permission error", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const reqId = `${ALICE_UID}_to_${BOB_UID}`;
  await assertSucceeds(
    aliceDb.collection("friendRequests").doc(reqId).set({
      fromUserId: ALICE_UID,
      fromUsername: "alice_w",
      fromDisplayName: "Alice",
      fromAvatarUrl: "avatar_emerald",
      toUserId: BOB_UID,
      toUsername: "bob_k",
      status: "pending",
      createdAt: new Date(Date.now() - 1000),
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  await assertSucceeds(
    bobDb.collection("friendRequests").doc(reqId).update({
      status: "accepted",
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Stranger Charlie cannot read or update the friend request
  const charlieDb = testEnv.authenticatedContext(CHARLIE_UID).firestore();
  await assertFails(charlieDb.collection("friendRequests").doc(reqId).get());
  await assertFails(
    charlieDb.collection("friendRequests").doc(reqId).update({
      status: "rejected",
      updatedAt: new Date(Date.now() - 500),
    })
  );
});

test("Phone directory: exact hashed lookup succeeds while listing fails; private phone config is owner-only", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const sampleHash = "e164_9f86d081884c7d659a2feaa0c55ad015a3bf4f1b2b0b822cd15d6c15b0f00a08";

  await assertSucceeds(
    aliceDb.collection("phoneDirectory").doc(sampleHash).set({
      phoneHash: sampleHash,
      userId: ALICE_UID,
      createdAt: new Date(Date.now() - 1000),
    })
  );

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("private").doc("phoneConfig").set({
      userId: ALICE_UID,
      phoneNumber: "+919876543210",
      hashes: [sampleHash],
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  await assertSucceeds(bobDb.collection("phoneDirectory").doc(sampleHash).get());
  await assertFails(bobDb.collection("phoneDirectory").get());
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("private").doc("phoneConfig").get());
});

test("Call session: caller and callee can read/update/reject; non-participant denied", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const callRef = aliceDb.collection("calls").doc("call_1");

  await assertSucceeds(
    callRef.set({
      callerId: ALICE_UID,
      callerName: "Alice",
      calleeId: BOB_UID,
      calleeName: "Bob",
      callType: "audio",
      status: "ringing",
      createdAt: new Date(),
      updatedAt: new Date(),
    })
  );

  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  await assertSucceeds(bobDb.collection("calls").doc("call_1").update({
    status: "rejected",
    updatedAt: new Date(),
  }));

  const charlieDb = testEnv.authenticatedContext(CHARLIE_UID).firestore();
  await assertFails(charlieDb.collection("calls").doc("call_1").get());
});

test("Library study status and logs: friends in sharedWith can read, strangers denied", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();

  await assertSucceeds(
    aliceDb.collection("studyStatuses").doc(ALICE_UID).set({
      userId: ALICE_UID,
      displayName: "Alice",
      username: "alice_w",
      avatarUrl: "avatar_emerald",
      studying: true,
      currentSubject: "Math",
      currentCategory: "study",
      currentNote: "Calculus exercises",
      sessionStartedAtMs: Date.now(),
      todayStudySeconds: 3600,
      todayActivitySeconds: 1200,
      todayDateKey: "2026-11-30",
      sharedWith: [ALICE_UID, BOB_UID],
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("studyLogs").doc("log_1").set({
      userId: ALICE_UID,
      subjectName: "Math",
      category: "study",
      note: "Chapter 4",
      durationSeconds: 1800,
      dateKey: "2026-11-30",
      sharedWith: [ALICE_UID, BOB_UID],
      createdAt: new Date(Date.now() - 1000),
    })
  );

  // Bob is a friend in sharedWith -> succeeds
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  await assertSucceeds(
    bobDb.collection("studyStatuses").where("sharedWith", "array-contains", BOB_UID).get()
  );
  await assertSucceeds(
    bobDb.collection("users").doc(ALICE_UID).collection("studyLogs").where("sharedWith", "array-contains", BOB_UID).get()
  );

  // Charlie is NOT in sharedWith -> fails
  const charlieDb = testEnv.authenticatedContext(CHARLIE_UID).firestore();
  await assertFails(charlieDb.collection("studyStatuses").doc(ALICE_UID).get());
  await assertFails(
    charlieDb.collection("users").doc(ALICE_UID).collection("studyLogs").where("sharedWith", "array-contains", BOB_UID).get()
  );
});

test("Video call waiting/busy states, videoFrames, call history queries, and private chatPrefs", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const charlieDb = testEnv.authenticatedContext(CHARLIE_UID).firestore();

  const callRef = aliceDb.collection("calls").doc("vcall_1");
  await assertSucceeds(
    callRef.set({
      callerId: ALICE_UID,
      callerName: "Alice",
      calleeId: BOB_UID,
      calleeName: "Bob",
      callType: "video",
      status: "ringing",
      createdAt: new Date(Date.now() - 2000),
      updatedAt: new Date(Date.now() - 2000),
    })
  );

  await assertSucceeds(bobDb.collection("calls").doc("vcall_1").update({
    status: "waiting",
    updatedAt: new Date(Date.now() - 1500),
  }));

  await assertSucceeds(bobDb.collection("calls").doc("vcall_1").update({
    status: "accepted",
    updatedAt: new Date(Date.now() - 1000),
  }));

  // Call logs queries for caller and callee
  await assertSucceeds(aliceDb.collection("calls").where("callerId", "==", ALICE_UID).get());
  await assertSucceeds(bobDb.collection("calls").where("calleeId", "==", BOB_UID).get());

  // Video frames allowed for participants, denied for stranger
  const frameRef = aliceDb.collection("calls").doc("vcall_1").collection("videoFrames").doc("frame_1");
  await assertSucceeds(
    frameRef.set({
      senderId: ALICE_UID,
      seq: 1,
      payload: "data:image/jpeg;base64,/9j/4AAQSkZJRg==",
      facingFront: true,
      memberUids: [ALICE_UID, BOB_UID],
      createdAt: new Date(Date.now() - 500),
    })
  );
  await assertSucceeds(
    frameRef.set({
      senderId: ALICE_UID,
      seq: 9,
      payload: "data:image/jpeg;base64,/9j/4AAQSkZJRg==",
      facingFront: true,
      memberUids: [ALICE_UID, BOB_UID],
      createdAt: new Date(Date.now() - 200),
    })
  );
  await assertFails(
    bobDb.collection("calls").doc("vcall_1").collection("videoFrames").doc("frame_1").set({
      senderId: BOB_UID,
      seq: 2,
      payload: "data:image/jpeg;base64,/9j/4AAQSkZJRg==",
      facingFront: true,
      memberUids: [ALICE_UID, BOB_UID],
      createdAt: new Date(Date.now() - 100),
    })
  );
  await assertSucceeds(
    bobDb.collection("calls").doc("vcall_1").collection("videoFrames").where("memberUids", "array-contains", BOB_UID).get()
  );
  await assertFails(charlieDb.collection("calls").doc("vcall_1").collection("videoFrames").doc("frame_1").get());

  // Private chatPrefs (archive + lock) are owner-only
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("private").doc("chatPrefs").set({
      userId: ALICE_UID,
      archivedConversationIds: ["dm_alice_bob"],
      lockedConversationIds: ["dm_alice_charlie"],
      lockPinHash: "abcd",
      updatedAt: new Date(Date.now() - 500),
    })
  );
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("private").doc("chatPrefs").get());
});

test("OTA releases & app_installations: users read latest_release & register installation; only admins publish or list installations", async () => {
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  const aliceDb = testEnv.authenticatedContext(ALICE_UID, { email: "alice@example.com" }).firestore();
  const adminDb = testEnv.authenticatedContext("admin_1", { email: "itx.naman@gmail.com" }).firestore();

  const validRelease = {
    versionCode: 2,
    versionName: "1.1.0",
    releaseNotes: "Improved call stability and group chat updates.",
    storagePath: "releases/app-v1.1.0.apk",
    apkSize: 24500000,
    sha256: "a".repeat(64),
    mandatory: false,
    minimumSupportedVersionCode: 1,
    releaseStatus: "published",
    publishedAt: new Date(Date.now() - 1000),
  };

  // Unauthenticated cannot read or write release config
  await assertFails(unauthDb.collection("app_config").doc("latest_release").get());
  await assertFails(unauthDb.collection("app_config").doc("latest_release").set(validRelease));

  // Regular signed-in user CANNOT publish release or read/write admin config
  await assertFails(aliceDb.collection("app_config").doc("latest_release").set(validRelease));
  await assertFails(aliceDb.collection("app_config").doc("admin").get());
  await assertFails(aliceDb.collection("app_config").doc("admin").set({ githubOwner: "attacker" }));

  // Admin CAN publish release metadata, archive history, and write admin config
  await assertSucceeds(adminDb.collection("app_config").doc("admin").set({
    adminEmails: ["itx.naman@gmail.com"],
    adminUids: ["admin_1"],
    githubOwner: "naman-org",
    githubRepo: "pulsechat",
    workflowFile: "publish-android-update.yml",
  }));
  await assertSucceeds(adminDb.collection("app_config").doc("latest_release").set(validRelease));
  await assertSucceeds(
    adminDb.collection("app_config").doc("latest_release").collection("history").doc("v_2").set(validRelease)
  );

  // Regular signed-in user CAN read latest_release
  await assertSucceeds(aliceDb.collection("app_config").doc("latest_release").get());

  // Regular signed-in user CAN register their own app installation, but CANNOT list other users' installations
  const installId = "inst_1234567890abcdef";
  await assertSucceeds(
    aliceDb.collection("app_installations").doc(installId).set({
      installationId: installId,
      fcmToken: "sample_fcm_token_xyz",
      currentVersionCode: 1,
      devicePlatform: "android",
      notificationEnabled: true,
      lastSeen: new Date(Date.now() - 1000),
    })
  );
  // Reject extra PII fields in app_installations
  await assertFails(
    aliceDb.collection("app_installations").doc("inst_pii_test_1234").set({
      installationId: "inst_pii_test_1234",
      fcmToken: "sample_fcm_token_xyz",
      currentVersionCode: 1,
      devicePlatform: "android",
      notificationEnabled: true,
      phoneNumber: "+919876543210",
      lastSeen: new Date(Date.now() - 1000),
    })
  );
  await assertFails(aliceDb.collection("app_installations").get());
  await assertSucceeds(adminDb.collection("app_installations").get());
});

test("Studora features: topics, notes & revocable sharing, goals, rooms, and opt-in leaderboard", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const charlieDb = testEnv.authenticatedContext(CHARLIE_UID).firestore();
  const past = new Date(Date.now() - 1000);

  // Topics & Goals (owner-only)
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("topics").doc("t1").set({
      userId: ALICE_UID,
      subjectId: "sub_math",
      subjectName: "Math",
      name: "Integration",
      archived: false,
      createdAt: past,
    })
  );
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("topics").doc("t1").get());

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("studyGoals").doc("g1").set({
      userId: ALICE_UID,
      title: "Daily Focus",
      kind: "DAILY",
      targetMinutes: 60,
      subjectName: "",
      archived: false,
      createdAt: past,
      updatedAt: past,
    })
  );
  // Goal below 5 minutes rejected by rules
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).collection("studyGoals").doc("g_bad").set({
      userId: ALICE_UID,
      title: "Too short",
      kind: "DAILY",
      targetMinutes: 2,
      archived: false,
      createdAt: past,
      updatedAt: past,
    })
  );

  // Private note & shared snapshot to Bob (Charlie cannot read)
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("studyNotes").doc("n1").set({
      userId: ALICE_UID,
      title: "Calculus Formulas",
      body: "Chain rule and u-sub",
      subjectName: "Math",
      createdAt: past,
      updatedAt: past,
    })
  );
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("studyNotes").doc("n1").get());

  const shareId = `${ALICE_UID}~n1`;
  await assertSucceeds(
    aliceDb.collection("users").doc(BOB_UID).collection("sharedStudyNotes").doc(shareId).set({
      ownerUid: ALICE_UID,
      ownerUsername: "alice_w",
      ownerDisplayName: "Alice",
      ownerAvatarUrl: "avatar_emerald",
      recipientUid: BOB_UID,
      noteId: "n1",
      title: "Calculus Formulas",
      body: "Chain rule and u-sub",
      subjectName: "Math",
      sharedAt: past,
    })
  );
  await assertSucceeds(bobDb.collection("users").doc(BOB_UID).collection("sharedStudyNotes").get());
  await assertFails(charlieDb.collection("users").doc(BOB_UID).collection("sharedStudyNotes").get());
  // Owner Alice can revoke Bob's copy
  await assertSucceeds(aliceDb.collection("users").doc(BOB_UID).collection("sharedStudyNotes").doc(shareId).delete());

  // Study Room & presence (invite-only)
  await assertSucceeds(
    aliceDb.collection("studyRooms").doc("room_1").set({
      name: "Night Owls",
      ownerUid: ALICE_UID,
      members: [ALICE_UID, BOB_UID],
      memberNames: { [ALICE_UID]: "Alice", [BOB_UID]: "Bob" },
      memberAvatars: {},
      createdAt: past,
    })
  );
  await assertSucceeds(
    bobDb.collection("studyRooms").doc("room_1").collection("presence").doc(BOB_UID).set({
      userId: BOB_UID,
      displayName: "Bob",
      avatarUrl: "",
      status: "studying",
      subjectName: "Physics",
      memberUids: [ALICE_UID, BOB_UID],
      updatedAt: past,
    })
  );
  await assertSucceeds(bobDb.collection("studyRooms").where("members", "array-contains", BOB_UID).get());
  await assertSucceeds(
    bobDb.collection("studyRooms").doc("room_1").collection("presence").where("memberUids", "array-contains", BOB_UID).get()
  );
  await assertFails(charlieDb.collection("studyRooms").doc("room_1").get());

  // Opt-in Leaderboard fail-closed check
  await assertSucceeds(
    aliceDb.collection("studyLeaderboards").doc(ALICE_UID).set({
      userId: ALICE_UID,
      displayName: "Alice",
      username: "alice_w",
      avatarUrl: "",
      optedIn: false,
      last7DaysSec: 3600,
      last30DaysSec: 7200,
      totalSessionsCount: 4,
      sharedWith: [ALICE_UID, BOB_UID],
      updatedAt: past,
    })
  );
  // While optedIn is false, Bob cannot read Alice's leaderboard profile, and filtered list returns 0
  await assertFails(bobDb.collection("studyLeaderboards").doc(ALICE_UID).get());
  await assertSucceeds(
    bobDb.collection("studyLeaderboards").where("optedIn", "==", true).where("sharedWith", "array-contains", BOB_UID).get()
  );
  await assertSucceeds(
    aliceDb.collection("studyLeaderboards").doc(ALICE_UID).update({
      optedIn: true,
      updatedAt: new Date(Date.now() - 500),
    })
  );
  await assertSucceeds(bobDb.collection("studyLeaderboards").doc(ALICE_UID).get());
  await assertSucceeds(
    bobDb.collection("studyLeaderboards").where("optedIn", "==", true).where("sharedWith", "array-contains", BOB_UID).get()
  );
});

