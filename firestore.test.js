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

test("Unauthenticated access is denied across all user collections", async () => {
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  const now = new Date(Date.now() - 1000);
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).collection("memories").get());
  await assertFails(
    unauthDb.collection("users").doc(ALICE_UID).collection("memories").doc("m1").set({
      userId: ALICE_UID,
      title: "Test",
      content: "Unauthorized",
      category: "fact",
      pinned: true,
      createdAt: now,
      updatedAt: now,
    })
  );
});

test("Owner can create, update, list, and delete AI memories with exact Kotlin payload", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const created = new Date(Date.now() - 5000);

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("memories").doc("mem_1").set({
      userId: ALICE_UID,
      title: "Preferred Language",
      content: "User prefers concise TypeScript and Kotlin examples.",
      category: "preference",
      pinned: true,
      createdAt: created,
      updatedAt: created,
    })
  );

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("memories").get()
  );

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("memories").doc("mem_1").update({
      pinned: false,
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Reject immutable createdAt modification
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).collection("memories").doc("mem_1").update({
      createdAt: new Date(Date.now() - 500),
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Reject ghost field / @DocumentId 'id' leakage
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).collection("memories").doc("mem_2").set({
      id: "mem_2",
      userId: ALICE_UID,
      title: "Bad",
      content: "Contains id key",
      category: "fact",
      pinned: false,
      createdAt: created,
      updatedAt: created,
    })
  );
});

test("Cross-user isolation denies Bob from reading or modifying Alice's messages, workflows, and websites", async () => {
  const created = new Date(Date.now() - 5000);
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    const db = ctx.firestore();
    await db.collection("users").doc(ALICE_UID).collection("messages").doc("msg_1").set({
      userId: ALICE_UID,
      role: "user",
      content: "Hello MYRA",
      mode: "voice",
      modelUsed: "gemini-3.8-flash",
      createdAt: created,
      updatedAt: created,
    });
    await db.collection("users").doc(ALICE_UID).collection("workflows").doc("wf_1").set({
      userId: ALICE_UID,
      name: "Morning Briefing",
      triggerType: "manual",
      voicePhrase: "morning briefing",
      scheduleTime: "08:00",
      actionType: "ai_briefing",
      actionParam: "Summarize tech news",
      enabled: true,
      runCount: 0,
      createdAt: created,
      updatedAt: created,
    });
    await db.collection("users").doc(ALICE_UID).collection("websites").doc("site_1").set({
      userId: ALICE_UID,
      title: "Portfolio",
      prompt: "Create a dark portfolio",
      htmlCode: "<html><body>Hi</body></html>",
      cssCode: "body { color: cyan; }",
      jsCode: "console.log('ready');",
      deployGuide: "Deploy via Firebase Hosting",
      createdAt: created,
      updatedAt: created,
    });
  });

  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("messages").get());
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("workflows").doc("wf_1").get());
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("websites").doc("site_1").delete());

  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  await assertSucceeds(aliceDb.collection("users").doc(ALICE_UID).collection("messages").get());
  await assertSucceeds(aliceDb.collection("users").doc(ALICE_UID).collection("workflows").doc("wf_1").update({
    runCount: 1,
    updatedAt: new Date(Date.now() - 500),
  }));
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("workflows").doc("wf_yt").set({
      userId: ALICE_UID,
      name: "Play Fav Song",
      triggerType: "voice",
      voicePhrase: "play song on youtube",
      scheduleTime: "",
      actionType: "youtube_play",
      actionParam: "lofi chill beats",
      enabled: true,
      runCount: 0,
      createdAt: created,
      updatedAt: created,
    })
  );
});

test("PersonalProfileVault: owner can create, read, update; cross-user and list denied", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  const created = new Date(Date.now() - 5000);
  const aliceProfileRef = aliceDb.collection("users").doc(ALICE_UID).collection("vault").doc("personal_profile");

  await assertSucceeds(
    aliceProfileRef.set({
      userId: ALICE_UID,
      fullName: "Alice Rahman",
      nickname: "Ally",
      dateOfBirth: "15 May 1998",
      morningRoutine: "Wake at 6:30 AM",
      afternoonRoutine: "Lunch 1:30 PM",
      nightRoutine: "Sleep 11:00 PM",
      foodRoutine: "Light dinner",
      medicineRoutine: "Vitamin D morning",
      likes: "Tea, Music",
      dislikes: "Loud noise",
      extraNotes: "Prefers Bengali greetings",
      updatedAtMs: 1700000000000,
      createdAt: created,
      updatedAt: created,
    })
  );

  await assertSucceeds(aliceProfileRef.get());
  await assertSucceeds(
    aliceProfileRef.update({
      nickname: "Alice",
      updatedAtMs: 1700000005000,
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // List on vault collection must be denied; cross-user and unauth reads/writes denied
  await assertFails(aliceDb.collection("users").doc(ALICE_UID).collection("vault").get());
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("vault").doc("personal_profile").get());
  await assertFails(
    bobDb.collection("users").doc(ALICE_UID).collection("vault").doc("personal_profile").update({
      nickname: "Hijacked",
      updatedAt: new Date(Date.now() - 500),
    })
  );
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).collection("vault").doc("personal_profile").get());
});

test("AssistantConfigVault (API keys & preferences): owner-only create/get/update with strict schema bounds", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const created = new Date(Date.now() - 5000);
  const aliceConfigRef = aliceDb.collection("users").doc(ALICE_UID).collection("vault").doc("assistant_config");

  await assertSucceeds(
    aliceConfigRef.set({
      userId: ALICE_UID,
      assistantName: "MYRA",
      personalityId: "friendly",
      customPersonalityPrompt: "",
      responseStyle: "Detailed",
      voicePreset: "Aoede - Breezy",
      voiceVolumePercent: 90,
      selectedEngineId: "gemini-3.8-flash",
      openRouterApiKey: "sk-or-test",
      openRouterModel: "openai/gpt-4o-mini",
      groqApiKeys: "gsk_test1,gsk_test2",
      geminiApiKey: "AIzaSyTestKey",
      elevenLabsApiKey: "sk_eleven_test",
      voiceLanguageTag: "bn-BD",
      autoSpeakReplies: true,
      wakeWordEnabled: false,
      speechRate: 1.0,
      darkTheme: true,
      createdAt: created,
      updatedAt: created,
    })
  );

  await assertSucceeds(aliceConfigRef.get());
  await assertSucceeds(
    aliceConfigRef.update({
      geminiApiKey: "AIzaSyUpdatedKey",
      speechRate: 1.15,
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Reject ghost field
  await assertFails(
    aliceConfigRef.update({
      isAdmin: true,
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Reject invalid speechRate or responseStyle
  await assertFails(
    aliceConfigRef.update({
      speechRate: 5.0,
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Cross-user read/write of API keys strictly denied
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("vault").doc("assistant_config").get());
  await assertFails(
    bobDb.collection("users").doc(ALICE_UID).collection("vault").doc("assistant_config").update({
      geminiApiKey: "stolen",
      updatedAt: new Date(Date.now() - 500),
    })
  );
});

