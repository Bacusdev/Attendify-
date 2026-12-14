// Run with the emulator:  firebase emulators:exec --only firestore "npm test" --project demo-attendify
const { initializeTestEnvironment, assertFails, assertSucceeds } = require("@firebase/rules-unit-testing");
const { doc, setDoc, updateDoc, deleteDoc, getDoc, serverTimestamp, Timestamp } = require("firebase/firestore");
const fs = require("fs");
const test = require("node:test");

const KEY = "000000000001_2026-12-14_MORNING";
const att = (o = {}) => ({
  eventId: "e1", lrn: "000000000001", section: "7-A", attendanceDate: "2026-12-14", session: "MORNING",
  status: "PRESENT", originDeviceId: "d1", scanTimestamp: Timestamp.now(), serverReceivedAt: serverTimestamp(), ...o,
});
let env;

test.before(async () => {
  env = await initializeTestEnvironment({ projectId: "demo-attendify", firestore: { rules: fs.readFileSync(__dirname + "/../firestore.rules", "utf8") } });
});
test.after(async () => env.cleanup());
test.beforeEach(async () => {
  await env.clearFirestore();
  await env.withSecurityRulesDisabled(async (ctx) => {
    const db = ctx.firestore();
    await setDoc(doc(db, "users/t1"), { role: "TEACHER", schoolId: "s1", sections: ["7-A"] });
    await setDoc(doc(db, "users/a1"), { role: "ADMIN", schoolId: "s1", sections: [] });
    await setDoc(doc(db, "users/x1"), { role: "TEACHER", schoolId: "s2", sections: ["7-A"] });
    await setDoc(doc(db, "schools/s1/devices/d1"), { ownerUid: "t1", revoked: false, name: "A", section: "7-A" });
    await setDoc(doc(db, "schools/s1/devices/d2"), { ownerUid: "t1", revoked: true, name: "B", section: "7-A" });
    await setDoc(doc(db, "schools/s1/students/000000000001"), { lrn: "000000000001", section: "7-A" });
  });
});
const as = (uid) => env.authenticatedContext(uid).firestore();

test("unauthenticated cannot create attendance", async () => {
  await assertFails(setDoc(doc(env.unauthenticatedContext().firestore(), `schools/s1/attendance/${KEY}`), att()));
});
test("teacher with registered device can create attendance", async () => {
  await assertSucceeds(setDoc(doc(as("t1"), `schools/s1/attendance/${KEY}`), att()));
});
test("second write to the same key is rejected (cross-device duplicate)", async () => {
  const db = as("t1");
  await assertSucceeds(setDoc(doc(db, `schools/s1/attendance/${KEY}`), att()));
  await assertFails(setDoc(doc(db, `schools/s1/attendance/${KEY}`), att({ eventId: "e2" })));
});
test("document id must match LRN_date_SESSION", async () => {
  await assertFails(setDoc(doc(as("t1"), "schools/s1/attendance/random-id"), att()));
});
test("revoked device cannot write", async () => {
  await assertFails(setDoc(doc(as("t1"), `schools/s1/attendance/${KEY}`), att({ originDeviceId: "d2" })));
});
test("teacher cannot record another section", async () => {
  await assertFails(setDoc(doc(as("t1"), `schools/s1/attendance/${KEY}`), att({ section: "8-B" })));
});
test("client cannot forge server timestamp", async () => {
  await assertFails(setDoc(doc(as("t1"), `schools/s1/attendance/${KEY}`), att({ serverReceivedAt: Timestamp.now() })));
});
test("teacher cannot update or delete attendance", async () => {
  await env.withSecurityRulesDisabled(async (ctx) => setDoc(doc(ctx.firestore(), `schools/s1/attendance/${KEY}`), { status: "PRESENT" }));
  await assertFails(updateDoc(doc(as("t1"), `schools/s1/attendance/${KEY}`), { status: "ABSENT" }));
  await assertFails(deleteDoc(doc(as("t1"), `schools/s1/attendance/${KEY}`)));
});
test("teacher cannot revoke a device; admin can", async () => {
  await assertFails(updateDoc(doc(as("t1"), "schools/s1/devices/d1"), { revoked: true }));
  await assertSucceeds(updateDoc(doc(as("a1"), "schools/s1/devices/d1"), { revoked: true }));
});
test("other school cannot read students", async () => {
  await assertFails(getDoc(doc(as("x1"), "schools/s1/students/000000000001")));
});
test("teacher cannot deactivate a student; admin can", async () => {
  const ref = (u) => doc(as(u), "schools/s1/students/000000000001");
  const next = { lrn: "000000000001", schoolId: "s1", enrollmentStatus: "INACTIVE" };
  await assertFails(setDoc(ref("t1"), next));
  await assertSucceeds(setDoc(ref("a1"), next));
});
