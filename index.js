const { onCall, HttpsError } = require("firebase-functions/v2/https");
const admin = require("firebase-admin");

admin.initializeApp();
const db = admin.firestore();
const { FieldValue } = admin.firestore;
const STATUSES = ["PRESENT", "LATE", "EXCUSED", "ABSENT"];
const SESSIONS = ["MORNING", "AFTERNOON"];

/**
 * Trusted attendance correction. Only an ADMIN of the school may call it.
 * Writes the attendance record at the deterministic key and appends an audit log in one transaction.
 */
exports.correctAttendance = onCall({ region: "asia-southeast1" }, async (req) => {
  if (!req.auth) throw new HttpsError("unauthenticated", "Sign in required");
  const { schoolId, lrn, date, session, status, reason } = req.data || {};

  if (!/^[0-9]{12}$/.test(lrn || "")) throw new HttpsError("invalid-argument", "LRN must be 12 digits");
  if (!/^\d{4}-\d{2}-\d{2}$/.test(date || "")) throw new HttpsError("invalid-argument", "Bad date");
  if (!SESSIONS.includes(session)) throw new HttpsError("invalid-argument", "Bad session");
  if (!STATUSES.includes(status)) throw new HttpsError("invalid-argument", "Bad status");
  if (typeof reason !== "string" || reason.trim().length < 5) throw new HttpsError("invalid-argument", "Reason required");
  if (typeof schoolId !== "string" || !schoolId) throw new HttpsError("invalid-argument", "schoolId required");

  const user = (await db.doc(`users/${req.auth.uid}`).get()).data();
  if (!user || user.role !== "ADMIN" || user.schoolId !== schoolId) {
    throw new HttpsError("permission-denied", "Administrator of this school required");
  }

  const key = `${lrn}_${date}_${session}`;
  const attRef = db.doc(`schools/${schoolId}/attendance/${key}`);
  const stuRef = db.doc(`schools/${schoolId}/students/${lrn}`);

  await db.runTransaction(async (tx) => {
    const [att, stu] = await Promise.all([tx.get(attRef), tx.get(stuRef)]);
    if (!stu.exists) throw new HttpsError("not-found", "Unknown LRN");
    const before = att.exists ? att.data().status : null;
    const base = att.exists ? {} : {
      eventId: `corr-${key}`, lrn, section: stu.data().section, attendanceDate: date, session,
      originDeviceId: "ADMIN_CORRECTION", scanTimestamp: null, serverReceivedAt: FieldValue.serverTimestamp(),
    };
    tx.set(attRef, {
      ...base, status, correctedBy: req.auth.uid, correctedAt: FieldValue.serverTimestamp(), correctionReason: reason.trim(),
    }, { merge: true });
    tx.set(db.collection(`schools/${schoolId}/auditLogs`).doc(), {
      action: "ATTENDANCE_CORRECTION", target: key, actorUid: req.auth.uid, at: FieldValue.serverTimestamp(),
      details: `${before} -> ${status}: ${reason.trim()}`,
    });
  });
  return { ok: true };
});
