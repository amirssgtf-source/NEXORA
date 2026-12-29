const { onCall, HttpsError } = require("firebase-functions/v2/https");
const admin = require("firebase-admin");

admin.initializeApp();

const db = admin.firestore();
const RECENT_AUTH_SECONDS = 5 * 60;

function requireRecentAuthentication(request) {
  if (!request.auth) {
    throw new HttpsError("unauthenticated", "برای این عملیات ابتدا وارد حساب شو.");
  }
  const authTime = Number(request.auth.token.auth_time || 0);
  const age = Math.floor(Date.now() / 1000) - authTime;
  if (!authTime || age < 0 || age > RECENT_AUTH_SECONDS) {
    throw new HttpsError(
      "failed-precondition",
      "برای امنیت، یک بار خارج شو و دوباره وارد حساب شو؛ سپس عملیات را تکرار کن."
    );
  }
  return request.auth.uid;
}

async function markSessionsRevoked(uid) {
  const ref = db.collection("users").doc(uid).collection("sessions");
  const snapshot = await ref.get();
  const docs = snapshot.docs;
  for (let offset = 0; offset < docs.length; offset += 450) {
    const batch = db.batch();
    docs.slice(offset, offset + 450).forEach((doc) => {
      batch.set(doc.ref, {
        revoked: true,
        revokedAt: admin.firestore.FieldValue.serverTimestamp()
      }, { merge: true });
    });
    await batch.commit();
  }
}

async function deleteQueryDocuments(query) {
  const snapshot = await query.get();
  for (const doc of snapshot.docs) {
    await db.recursiveDelete(doc.ref);
  }
  return snapshot.size;
}

async function deleteStoragePrefix(bucket, prefix) {
  const [files] = await bucket.getFiles({ prefix });
  for (let offset = 0; offset < files.length; offset += 100) {
    await Promise.all(files.slice(offset, offset + 100).map((file) =>
      file.delete({ ignoreNotFound: true })
    ));
  }
  return files.length;
}

exports.revokeAllSessions = onCall({ region: "us-central1", maxInstances: 10 }, async (request) => {
  const uid = request.auth?.uid;
  if (!uid) throw new HttpsError("unauthenticated", "ابتدا وارد حساب شو.");

  // Firebase refresh tokens are revoked account-wide. Existing ID tokens can
  // remain valid until expiry; the app also watches its session documents and signs out.
  await admin.auth().revokeRefreshTokens(uid);
  await markSessionsRevoked(uid);

  return { success: true, revokedRefreshTokens: true };
});

exports.deleteMyAccount = onCall({ region: "us-central1", maxInstances: 5, timeoutSeconds: 540 }, async (request) => {
  const uid = requireRecentAuthentication(request);
  if (request.data?.confirmation !== "DELETE NEXORA ACCOUNT") {
    throw new HttpsError("invalid-argument", "عبارت تأیید حذف حساب صحیح نیست.");
  }

  const userRecord = await admin.auth().getUser(uid);
  const bucket = admin.storage().bucket();
  // Preflight Storage access before removing any Firestore documents.
  await bucket.getMetadata();
  const [userFileListing, profileFileListing] = await Promise.all([
    bucket.getFiles({ prefix: `users/${uid}/` }),
    bucket.getFiles({ prefix: `profile-images/${uid}/` })
  ]);
  const filesToDelete = [...userFileListing[0], ...profileFileListing[0]];

  await admin.auth().revokeRefreshTokens(uid);

  const chatCount = await deleteQueryDocuments(
    db.collection("chats").where("participants", "array-contains", uid)
  );
  const ticketCount = await deleteQueryDocuments(
    db.collection("support_tickets").where("uid", "==", uid)
  );
  const usernameCount = await deleteQueryDocuments(
    db.collection("usernames").where("uid", "==", uid)
  );

  const accountDocs = [
    db.collection("users").doc(uid),
    db.collection("public_profiles").doc(uid),
    db.collection("private_users").doc(uid),
    db.collection("user_settings").doc(uid)
  ];
  for (const ref of accountDocs) {
    await db.recursiveDelete(ref);
  }

  for (let offset = 0; offset < filesToDelete.length; offset += 100) {
    await Promise.all(filesToDelete.slice(offset, offset + 100).map((file) =>
      file.delete({ ignoreNotFound: true })
    ));
  }

  await admin.auth().deleteUser(uid);

  return {
    success: true,
    deletedChats: chatCount,
    deletedTickets: ticketCount,
    deletedUsernameClaims: usernameCount,
    deletedStorageFiles: filesToDelete.length
  };
});
