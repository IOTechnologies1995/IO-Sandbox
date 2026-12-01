const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const ALICE_UID = "alice_dev_123";
const BOB_UID = "bob_dev_456";

const [emulatorHost, emulatorPortStr] = (
  process.env.FIRESTORE_EMULATOR_HOST || "127.0.0.1:8085"
).split(":");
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

test("Unauthenticated user: cannot list, get, create, or delete notes", async () => {
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  const now = new Date(Date.now() - 1000);

  await assertFails(
    unauthDb.collection("users").doc(ALICE_UID).collection("notes").get()
  );
  await assertFails(
    unauthDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("notes")
      .doc("note_1")
      .set({
        userId: ALICE_UID,
        title: "Unauthorized Note",
        content: "Should fail",
        tag: "DEV",
        pinned: false,
        createdAt: now,
        updatedAt: now,
      })
  );
});

test("Authenticated owner: valid Kotlin create, partial edit, pin toggle, list, and delete succeed", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const created = new Date(Date.now() - 10000);
  const notesRef = aliceDb.collection("users").doc(ALICE_UID).collection("notes");

  // Empty subcollection list must succeed (no existing() reference in allow list)
  await assertSucceeds(notesRef.get());

  // Mirror NotesRepository.createNote payload (NO @DocumentId `id` field)
  await assertSucceeds(
    notesRef.doc("note_1").set({
      userId: ALICE_UID,
      title: "App Check Handshake Check",
      content: "Verified debug token injection via launch intent extra.",
      tag: "INFRA",
      pinned: false,
      createdAt: created,
      updatedAt: created,
    })
  );

  // Mirror NotesRepository.observeNotes / pingFirestore queries
  await assertSucceeds(notesRef.get());
  await assertSucceeds(notesRef.limit(1).get());
  await assertSucceeds(notesRef.doc("note_1").get());

  // Mirror NotesRepository.updateNote partial update (preserves createdAt & userId)
  await assertSucceeds(
    notesRef.doc("note_1").update({
      title: "App Check Handshake Verified",
      content: "Updated content after debug run.",
      tag: "DEV",
      pinned: true,
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Mirror NotesRepository.togglePin partial update
  await assertSucceeds(
    notesRef.doc("note_1").update({
      pinned: false,
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Mirror NotesRepository.deleteNote
  await assertSucceeds(notesRef.doc("note_1").delete());
});

test("Security bounds: reject cross-user access, ghost fields, immutable edits, invalid enums, and future timestamps", async () => {
  const created = new Date(Date.now() - 10000);
  await testEnv.withSecurityRulesDisabled(async (context) => {
    await context
      .firestore()
      .collection("users")
      .doc(BOB_UID)
      .collection("notes")
      .doc("bob_note_1")
      .set({
        userId: BOB_UID,
        title: "Bob Private Infra Key",
        content: "Private note",
        tag: "INFRA",
        pinned: false,
        createdAt: created,
        updatedAt: created,
      });
  });

  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const aliceNotes = aliceDb.collection("users").doc(ALICE_UID).collection("notes");
  const bobNotes = aliceDb.collection("users").doc(BOB_UID).collection("notes");

  // Cross-user isolation
  await assertFails(bobNotes.get());
  await assertFails(bobNotes.doc("bob_note_1").get());
  await assertFails(bobNotes.doc("bob_note_1").update({ title: "Hijacked", updatedAt: new Date(Date.now() - 1000) }));
  await assertFails(bobNotes.doc("bob_note_1").delete());

  // Identity spoofing on create
  await assertFails(
    aliceNotes.doc("spoof_note").set({
      userId: BOB_UID,
      title: "Spoofed",
      content: "Bad owner",
      tag: "DEV",
      pinned: false,
      createdAt: created,
      updatedAt: created,
    })
  );

  // Shadow field / @DocumentId `id` key rejected
  await assertFails(
    aliceNotes.doc("ghost_note").set({
      id: "ghost_note",
      userId: ALICE_UID,
      title: "Has extra id",
      content: "Should fail",
      tag: "DEV",
      pinned: false,
      createdAt: created,
      updatedAt: created,
    })
  );

  // Invalid tag enum rejected
  await assertFails(
    aliceNotes.doc("bad_tag").set({
      userId: ALICE_UID,
      title: "Bad Tag",
      content: "Body",
      tag: "ADMIN",
      pinned: false,
      createdAt: created,
      updatedAt: created,
    })
  );

  // Oversized title (> 120 chars) rejected
  await assertFails(
    aliceNotes.doc("big_title").set({
      userId: ALICE_UID,
      title: "A".repeat(121),
      content: "Body",
      tag: "BUG",
      pinned: false,
      createdAt: created,
      updatedAt: created,
    })
  );

  // Future timestamp rejected
  await assertFails(
    aliceNotes.doc("future_ts").set({
      userId: ALICE_UID,
      title: "Future",
      content: "Body",
      tag: "TEST",
      pinned: false,
      createdAt: new Date(Date.now() + 60000),
      updatedAt: new Date(Date.now() + 60000),
    })
  );

  // Seed valid Alice note, then verify immutable fields cannot be mutated
  await assertSucceeds(
    aliceNotes.doc("valid_note").set({
      userId: ALICE_UID,
      title: "Valid",
      content: "Initial",
      tag: "DEV",
      pinned: false,
      createdAt: created,
      updatedAt: created,
    })
  );

  // Reject createdAt mutation
  await assertFails(
    aliceNotes.doc("valid_note").update({
      createdAt: new Date(Date.now() - 1000),
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Reject ghost field injection on update
  await assertFails(
    aliceNotes.doc("valid_note").update({
      title: "Updated",
      isVerified: true,
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Reject invalid type poisoning on allowlisted key
  await assertFails(
    aliceNotes.doc("valid_note").update({
      pinned: "yes",
      updatedAt: new Date(Date.now() - 1000),
    })
  );
});
