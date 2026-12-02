import crypto from "node:crypto";
import fs from "node:fs";
import process from "node:process";
import { cert, initializeApp } from "firebase-admin/app";
import { FieldValue, getFirestore } from "firebase-admin/firestore";
import { getMessaging } from "firebase-admin/messaging";
import { getStorage } from "firebase-admin/storage";

const DEFAULT_DATABASE_ID =
  "ai-studio-android-connectr-e9a6dc18-6a5f-4f42-8961-409b604de1e3";

const INVALID_FCM_TOKEN_CODES = new Set([
  "messaging/registration-token-not-registered",
  "messaging/invalid-registration-token",
  "messaging/invalid-argument",
]);

function parseArgs(argv) {
  const args = {};
  for (let i = 0; i < argv.length; i++) {
    const token = argv[i];
    if (token.startsWith("--")) {
      const [rawKey, inlineVal] = token.slice(2).split("=", 2);
      if (inlineVal !== undefined) {
        args[rawKey] = inlineVal;
      } else if (i + 1 < argv.length && !argv[i + 1].startsWith("--")) {
        args[rawKey] = argv[++i];
      } else {
        args[rawKey] = "true";
      }
    }
  }
  return args;
}

function initFirebase(projectId, storageBucket) {
  const serviceAccountPath = process.env.GOOGLE_APPLICATION_CREDENTIALS;
  if (serviceAccountPath && fs.existsSync(serviceAccountPath)) {
    const raw = JSON.parse(fs.readFileSync(serviceAccountPath, "utf8"));
    return initializeApp({
      credential: cert(raw),
      projectId,
      storageBucket,
    });
  }
  // Uses Application Default Credentials (Workload Identity Federation in GitHub Actions)
  return initializeApp({
    projectId,
    storageBucket,
  });
}

function computeFileSha256(filePath) {
  const hash = crypto.createHash("sha256");
  const fd = fs.openSync(filePath, "r");
  try {
    const buffer = Buffer.allocUnsafe(64 * 1024);
    let bytesRead = 0;
    while ((bytesRead = fs.readSync(fd, buffer, 0, buffer.length, null)) > 0) {
      hash.update(buffer.subarray(0, bytesRead));
    }
  } finally {
    fs.closeSync(fd);
  }
  return hash.digest("hex");
}

function appendGithubOutput(key, value) {
  const outPath = process.env.GITHUB_OUTPUT;
  if (outPath) {
    fs.appendFileSync(outPath, `${key}=${value}\n`, "utf8");
  }
}

async function main() {
  const args = parseArgs(process.argv.slice(2));
  const mode = args.mode;
  const projectId = args["project-id"] || process.env.FIREBASE_PROJECT_ID || "gen-lang-client-0555986509";
  const databaseId = args["database-id"] || DEFAULT_DATABASE_ID;
  const storageBucket = args["storage-bucket"] || `${projectId}.firebasestorage.app`;

  initFirebase(projectId, storageBucket);
  const db = getFirestore(databaseId);
  const latestRef = db.collection("app_config").doc("latest_release");

  if (mode === "check-version") {
    const snap = await latestRef.get();
    const prevVersionCode = snap.exists ? Number(snap.get("versionCode") || 0) : 0;
    const prevVersionName = snap.exists ? String(snap.get("versionName") || "") : "";
    const nextVersionCode = prevVersionCode >= 1 ? prevVersionCode + 1 : 2;

    console.log(
      `Previous published version: ${prevVersionName || "none"} (versionCode=${prevVersionCode})`
    );
    console.log(`Computed next monotonic versionCode=${nextVersionCode}`);

    appendGithubOutput("prev_version_code", String(prevVersionCode));
    appendGithubOutput("next_version_code", String(nextVersionCode));
    return;
  }

  if (mode === "publish") {
    const apkPath = args["apk-path"];
    const versionCode = Number(args["version-code"]);
    const versionName = String(args["version-name"] || "").trim();
    const releaseNotes = String(args["release-notes"] || "").trim();
    const mandatory = args.mandatory === "true";
    const minSupported = Math.max(1, Number(args["min-supported-version-code"] || 1));
    const expectedSha256 = String(args.sha256 || "").trim().toLowerCase();
    const workflowUrl = String(args["workflow-url"] || "").trim();
    const downloadUrl = String(args["download-url"] || "").trim();
    const storageMode = String(args["storage-mode"] || (downloadUrl ? "github" : "firebase"))
      .trim()
      .toLowerCase();

    if (!apkPath || !fs.existsSync(apkPath)) {
      throw new Error(`Signed APK not found at: ${apkPath}`);
    }
    if (!Number.isInteger(versionCode) || versionCode < 2) {
      throw new Error(`Invalid monotonic versionCode: ${versionCode}`);
    }
    if (!versionName) {
      throw new Error("version-name is required.");
    }

    const stat = fs.statSync(apkPath);
    const actualSha256 = computeFileSha256(apkPath);
    if (expectedSha256 && actualSha256 !== expectedSha256) {
      throw new Error(`SHA-256 mismatch before upload: expected=${expectedSha256}, actual=${actualSha256}`);
    }

    const storagePath = `releases/app-v${versionName}.apk`;

    if (storageMode === "firebase") {
      const bucket = getStorage().bucket(storageBucket);

      console.log(`Uploading signed APK (${stat.size} bytes) to gs://${storageBucket}/${storagePath}...`);
      await bucket.upload(apkPath, {
        destination: storagePath,
        resumable: false,
        metadata: {
          contentType: "application/vnd.android.package-archive",
          cacheControl: "private, max-age=0, no-transform",
          metadata: {
            versionCode: String(versionCode),
            versionName,
            sha256: actualSha256,
            mandatory: String(mandatory),
          },
        },
      });

      // Verify upload completion and exact byte size in Firebase Storage.
      const remoteFile = bucket.file(storagePath);
      const [exists] = await remoteFile.exists();
      if (!exists) {
        throw new Error(`Upload verification failed: ${storagePath} does not exist in Firebase Storage.`);
      }
      const [remoteMeta] = await remoteFile.getMetadata();
      const remoteSize = Number(remoteMeta.size || 0);
      if (remoteSize !== stat.size) {
        throw new Error(
          `Upload verification failed: remote size (${remoteSize}) != local APK size (${stat.size}).`
        );
      }
      console.log(`Verified Firebase Storage object gs://${storageBucket}/${storagePath} (${remoteSize} bytes).`);
    } else {
      if (!downloadUrl.startsWith("https://")) {
        throw new Error("download-url (https://...) is required when storage-mode is github.");
      }
      console.log(`Using GitHub Releases APK hosting (${stat.size} bytes): ${downloadUrl}`);
    }

    const buildTimestamp = new Date().toISOString();
    const releasePayload = {
      versionCode,
      versionName,
      releaseNotes: releaseNotes || `PulseChat update v${versionName}`,
      storagePath,
      ...(downloadUrl ? { downloadUrl } : {}),
      apkSize: stat.size,
      sha256: actualSha256,
      mandatory,
      minimumSupportedVersionCode: minSupported,
      releaseStatus: "published",
      workflowUrl,
      lastBuildResult: "success",
      lastBuildAt: buildTimestamp,
      publishedAt: FieldValue.serverTimestamp(),
    };

    // Transactional write guarantees monotonic versionCode enforcement.
    await db.runTransaction(async (tx) => {
      const currentSnap = await tx.get(latestRef);
      const currentVersionCode = currentSnap.exists
        ? Number(currentSnap.get("versionCode") || 0)
        : 0;
      if (versionCode <= currentVersionCode) {
        throw new Error(
          `Refusing to publish non-increasing versionCode ${versionCode} (current=${currentVersionCode}).`
        );
      }
      const historyRef = latestRef.collection("history").doc(`v_${versionCode}`);
      tx.set(latestRef, releasePayload, { merge: false });
      tx.set(historyRef, releasePayload, { merge: false });
    });

    console.log(
      `Successfully published v${versionName} (versionCode=${versionCode}) to Firestore (${databaseId}).`
    );

    // Dispatch FCM update notifications directly from CI so Blaze Cloud Functions are optional.
    try {
      await dispatchFcmUpdateNotifications(db, {
        versionCode,
        versionName,
        mandatory,
      });
    } catch (fcmErr) {
      console.warn("Non-fatal FCM dispatch warning:", fcmErr?.message || fcmErr);
    }
    return;
  }

  throw new Error(`Unsupported --mode: ${mode}`);
}

async function dispatchFcmUpdateNotifications(db, { versionCode, versionName, mandatory }) {
  const dispatchRef = db.collection("app_config").doc("notification_dispatch");
  const shouldSend = await db.runTransaction(async (tx) => {
    const snap = await tx.get(dispatchRef);
    const data = snap.exists ? snap.data() || {} : {};
    const notifiedList = Array.isArray(data.notifiedVersionCodes)
      ? data.notifiedVersionCodes.map((n) => Number(n))
      : [];
    if (notifiedList.includes(versionCode)) {
      return false;
    }
    tx.set(
      dispatchRef,
      {
        lastNotifiedVersionCode: versionCode,
        lastNotifiedVersionName: versionName,
        notifiedVersionCodes: FieldValue.arrayUnion(versionCode),
        dispatchedAt: FieldValue.serverTimestamp(),
      },
      { merge: true }
    );
    return true;
  });

  if (!shouldSend) {
    console.log(`Notifications already dispatched for versionCode ${versionCode}; skipping duplicate.`);
    return;
  }

  const installationsSnap = await db
    .collection("app_installations")
    .where("notificationEnabled", "==", true)
    .where("currentVersionCode", "<", versionCode)
    .get();

  const targets = [];
  installationsSnap.forEach((doc) => {
    const token = String(doc.get("fcmToken") || "").trim();
    if (token.length > 0) {
      targets.push({ docId: doc.id, token });
    }
  });

  if (targets.length === 0) {
    console.log(`No outdated installations with FCM tokens found for v${versionName} (${versionCode}).`);
    return;
  }

  const messaging = getMessaging();
  const invalidDocIds = [];
  let successCount = 0;

  for (let i = 0; i < targets.length; i += 500) {
    const chunk = targets.slice(i, i + 500);
    const tokens = chunk.map((t) => t.token);

    const response = await messaging.sendEachForMulticast({
      tokens,
      notification: {
        title: "New Update Available",
        body: `PulseChat v${versionName} is ready. Tap to update.`,
      },
      data: {
        type: "app_update",
        versionCode: String(versionCode),
        versionName,
        mandatory: String(Boolean(mandatory)),
        title: "New Update Available",
        body: `PulseChat v${versionName} is ready. Tap to update.`,
      },
      android: {
        priority: "high",
        notification: {
          channelId: "pulsechat_app_updates",
          priority: "high",
        },
      },
    });

    successCount += response.successCount;
    response.responses.forEach((res, idx) => {
      if (!res.success) {
        const code = res.error?.code || "";
        if (INVALID_FCM_TOKEN_CODES.has(code)) {
          invalidDocIds.push(chunk[idx].docId);
        }
      }
    });
  }

  if (invalidDocIds.length > 0) {
    const batch = db.batch();
    invalidDocIds.forEach((docId) => {
      batch.update(db.collection("app_installations").doc(docId), {
        fcmToken: FieldValue.delete(),
        lastSeen: FieldValue.serverTimestamp(),
      });
    });
    await batch.commit();
    console.log(`Cleaned up ${invalidDocIds.length} invalid/expired FCM tokens.`);
  }

  console.log(
    `Sent FCM update notification for v${versionName} (${versionCode}) to ${successCount}/${targets.length} devices.`
  );
}

main().catch((err) => {
  console.error("Release publisher failed:", err);
  process.exit(1);
});
