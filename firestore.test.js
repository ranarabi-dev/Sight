const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const STUDENT_UID = "student_alice_01";
const VOLUNTEER_UID = "volunteer_bob_02";
const OTHER_UID = "other_charlie_03";

const [emulatorHost, emulatorPortStr] = (process.env.FIRESTORE_EMULATOR_HOST || "127.0.0.1:8085").split(":");
const emulatorPort = parseInt(emulatorPortStr, 10);

const VALID_SHA256 = "a".repeat(64);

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

async function seedVerifiedUser(uid, role) {
  const now = new Date(Date.now() - 5000);
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    await ctx.firestore().collection("users").doc(uid).set({
      userId: uid,
      fullName: role === "student" ? "Ayesha Khan" : "Bilal Ahmed",
      ueEmail: role === "student" ? "ayesha@ue.edu.pk" : "bilal@ue.edu.pk",
      rollNumber: role === "student" ? "BSCSF22M012" : "BSITF21M044",
      department: "Computer Science",
      role,
      emergencyContact: role === "student" ? "+923001234567" : "",
      emailVerified: true,
      available: role === "volunteer",
      activeSchedule: "Mon-Fri 08:30 - 16:00",
      averageRating: 0.0,
      ratingCount: 0,
      createdAt: now,
      updatedAt: now,
    });
  });
}

test("Unauthenticated users cannot read or write any collection", async () => {
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  await assertFails(unauthDb.collection("users").doc(STUDENT_UID).get());
  await assertFails(unauthDb.collection("help_requests").where("status", "==", "open").get());
  await assertFails(unauthDb.collection("active_locations").doc("req_1").get());
});

test("User registration, PII isolation, and atomic @ue.edu.pk OTP verification", async () => {
  const studentDb = testEnv.authenticatedContext(STUDENT_UID).firestore();
  const volunteerDb = testEnv.authenticatedContext(VOLUNTEER_UID).firestore();
  const now = new Date(Date.now() - 2000);

  // Non-ue.edu.pk email rejected
  await assertFails(
    studentDb.collection("users").doc(STUDENT_UID).set({
      userId: STUDENT_UID,
      fullName: "Ayesha Khan",
      ueEmail: "ayesha@gmail.com",
      rollNumber: "BSCSF22M012",
      department: "CS",
      role: "student",
      emergencyContact: "+923001234567",
      emailVerified: false,
      available: false,
      activeSchedule: "",
      averageRating: 0.0,
      ratingCount: 0,
      createdAt: now,
      updatedAt: now,
    })
  );

  // Roll number not equal to 11 characters rejected
  await assertFails(
    studentDb.collection("users").doc(STUDENT_UID).set({
      userId: STUDENT_UID,
      fullName: "Ayesha Khan",
      ueEmail: "ayesha@ue.edu.pk",
      rollNumber: "BSCS-01",
      department: "CS",
      role: "student",
      emergencyContact: "+923001234567",
      emailVerified: false,
      available: false,
      activeSchedule: "",
      averageRating: 0.0,
      ratingCount: 0,
      createdAt: now,
      updatedAt: now,
    })
  );

  // Student without emergencyContact rejected
  await assertFails(
    studentDb.collection("users").doc(STUDENT_UID).set({
      userId: STUDENT_UID,
      fullName: "Ayesha Khan",
      ueEmail: "ayesha@ue.edu.pk",
      rollNumber: "BSCSF22M012",
      department: "CS",
      role: "student",
      emergencyContact: "",
      emailVerified: false,
      available: false,
      activeSchedule: "",
      averageRating: 0.0,
      ratingCount: 0,
      createdAt: now,
      updatedAt: now,
    })
  );

  // Cannot self-verify emailVerified = true on create
  await assertFails(
    studentDb.collection("users").doc(STUDENT_UID).set({
      userId: STUDENT_UID,
      fullName: "Ayesha Khan",
      ueEmail: "ayesha@ue.edu.pk",
      rollNumber: "BSCSF22M012",
      department: "CS",
      role: "student",
      emergencyContact: "+923001234567",
      emailVerified: true,
      available: false,
      activeSchedule: "",
      averageRating: 0.0,
      ratingCount: 0,
      createdAt: now,
      updatedAt: now,
    })
  );

  // Valid initial profile creation succeeds
  await assertSucceeds(
    studentDb.collection("users").doc(STUDENT_UID).set({
      userId: STUDENT_UID,
      fullName: "Ayesha Khan",
      ueEmail: "ayesha@ue.edu.pk",
      rollNumber: "BSCSF22M012",
      department: "CS",
      role: "student",
      emergencyContact: "+923001234567",
      emailVerified: false,
      available: false,
      activeSchedule: "",
      averageRating: 0.0,
      ratingCount: 0,
      createdAt: now,
      updatedAt: now,
    })
  );

  // PII isolation: another user cannot read student's profile or list users
  await assertFails(volunteerDb.collection("users").doc(STUDENT_UID).get());
  await assertFails(studentDb.collection("users").get());

  // Cannot bypass OTP to set emailVerified = true without email_otps doc deletion
  await assertFails(
    studentDb.collection("users").doc(STUDENT_UID).update({
      emailVerified: true,
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Can switch role before email verification (e.g. student -> volunteer)
  await assertSucceeds(
    studentDb.collection("users").doc(STUDENT_UID).update({
      role: "volunteer",
      emergencyContact: "",
      updatedAt: new Date(Date.now() - 1500),
    })
  );
  // Switch back to student with emergencyContact before OTP verification
  await assertSucceeds(
    studentDb.collection("users").doc(STUDENT_UID).update({
      role: "student",
      emergencyContact: "+923001234567",
      updatedAt: new Date(Date.now() - 1200),
    })
  );

  // Create OTP doc
  await assertSucceeds(
    studentDb.collection("email_otps").doc(STUDENT_UID).set({
      userId: STUDENT_UID,
      ueEmail: "ayesha@ue.edu.pk",
      otpHash: VALID_SHA256,
      attempts: 0,
      hourlySendCount: 1,
      windowStartMs: Date.now() - 1000,
      expiresAtMs: Date.now() + 600000,
      createdAt: now,
      updatedAt: now,
    })
  );

  // Atomic batch: delete email_otps/{uid} + mark emailVerified: true
  const batch = studentDb.batch();
  batch.delete(studentDb.collection("email_otps").doc(STUDENT_UID));
  batch.update(studentDb.collection("users").doc(STUDENT_UID), {
    emailVerified: true,
    updatedAt: new Date(Date.now() - 1000),
  });
  await assertSucceeds(batch.commit());

  // Role cannot be changed after email verification
  await assertFails(
    studentDb.collection("users").doc(STUDENT_UID).update({
      role: "volunteer",
      updatedAt: new Date(Date.now() - 500),
    })
  );
});

test("Help request lifecycle, live GPS isolation, and terminal locking", async () => {
  await seedVerifiedUser(STUDENT_UID, "student");
  await seedVerifiedUser(VOLUNTEER_UID, "volunteer");
  await seedVerifiedUser(OTHER_UID, "volunteer");

  const studentDb = testEnv.authenticatedContext(STUDENT_UID).firestore();
  const volunteerDb = testEnv.authenticatedContext(VOLUNTEER_UID).firestore();
  const otherDb = testEnv.authenticatedContext(OTHER_UID).firestore();
  const now = new Date(Date.now() - 3000);

  // Student creates open request with pickup coordinates
  await assertSucceeds(
    studentDb.collection("help_requests").doc("req_01").set({
      studentId: STUDENT_UID,
      studentName: "Ayesha Khan",
      pickupLandmark: "Block A Ground Stairs",
      pickupLat: 31.45175,
      pickupLng: 74.29375,
      destination: "Room 205",
      destLat: 31.4525,
      destLng: 74.2941,
      status: "open",
      expiresAtMs: Date.now() + 1200000,
      createdAt: now,
      updatedAt: now,
    })
  );

  // Filtered queries match allow list
  await assertSucceeds(studentDb.collection("help_requests").where("studentId", "==", STUDENT_UID).get());
  await assertSucceeds(volunteerDb.collection("help_requests").where("status", "==", "open").get());
  // Unfiltered collection list rejected
  await assertFails(volunteerDb.collection("help_requests").get());

  // Volunteer cannot read active_locations before accepting
  await assertFails(volunteerDb.collection("active_locations").doc("req_01").get());

  // Volunteer atomically accepts request and creates active_locations/{requestId}
  const acceptBatch = volunteerDb.batch();
  acceptBatch.update(volunteerDb.collection("help_requests").doc("req_01"), {
    status: "accepted",
    volunteerId: VOLUNTEER_UID,
    volunteerName: "Bilal Ahmed",
    updatedAt: new Date(Date.now() - 1000),
  });
  acceptBatch.set(volunteerDb.collection("active_locations").doc("req_01"), {
    requestId: "req_01",
    studentId: STUDENT_UID,
    volunteerId: VOLUNTEER_UID,
    status: "accepted",
    studentLat: 31.4521,
    studentLng: 74.2935,
    volunteerLat: 31.4519,
    volunteerLng: 74.2932,
    updatedAt: new Date(Date.now() - 1000),
  });
  await assertSucceeds(acceptBatch.commit());

  // Paired volunteer and student can read and update their own GPS; third party cannot
  await assertSucceeds(volunteerDb.collection("active_locations").doc("req_01").get());
  await assertFails(otherDb.collection("active_locations").doc("req_01").get());
  await assertSucceeds(
    studentDb.collection("active_locations").doc("req_01").update({
      studentLat: 31.4522,
      studentLng: 74.2936,
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Volunteer completes mission & terminates live location sharing in batch
  const completeBatch = volunteerDb.batch();
  completeBatch.update(volunteerDb.collection("help_requests").doc("req_01"), {
    status: "completed",
    updatedAt: new Date(Date.now() - 200),
  });
  completeBatch.update(volunteerDb.collection("active_locations").doc("req_01"), {
    status: "completed",
    updatedAt: new Date(Date.now() - 200),
  });
  await assertSucceeds(completeBatch.commit());

  // Location sharing is immediately blocked once completed
  await assertFails(volunteerDb.collection("active_locations").doc("req_01").get());
  // Terminal state lock blocks re-opening completed request
  await assertFails(
    studentDb.collection("help_requests").doc("req_01").update({
      status: "open",
      updatedAt: new Date(Date.now() - 100),
    })
  );

  // Student submits 4-metric rating keyed by requestId
  await assertSucceeds(
    studentDb.collection("ratings").doc("req_01").set({
      requestId: "req_01",
      studentId: STUDENT_UID,
      volunteerId: VOLUNTEER_UID,
      behaviour: 5,
      cooperation: 5,
      punctuality: 4,
      helpfulness: 5,
      averageScore: 4.75,
      comment: "Very patient and helpful escort to Room 205.",
      createdAt: new Date(Date.now() - 100),
    })
  );
  // Other user cannot forge a rating
  await assertFails(
    otherDb.collection("ratings").doc("req_01").set({
      requestId: "req_01",
      studentId: OTHER_UID,
      volunteerId: VOLUNTEER_UID,
      behaviour: 1,
      cooperation: 1,
      punctuality: 1,
      helpfulness: 1,
      averageScore: 1.0,
      comment: "Fake",
      createdAt: new Date(Date.now() - 100),
    })
  );
});
