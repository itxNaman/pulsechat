import { initializeApp } from "firebase-admin/app";
import { FieldValue, getFirestore } from "firebase-admin/firestore";
import { getMessaging } from "firebase-admin/messaging";
import * as logger from "firebase-functions/logger";
import { onDocumentWritten } from "firebase-functions/v2/firestore";
import { HttpsError, onCall } from "firebase-functions/v2/https";
import { defineSecret } from "firebase-functions/params";

initializeApp();

const DATABASE_ID = "ai-studio-android-connectr-e9a6dc18-6a5f-4f42-8961-409b604de1e3";
const BOOTSTRAP_ADMIN_EMAILS = new Set(["itx.naman@gmail.com"]);
const githubDispatchToken = defineSecret("GITHUB_DISPATCH_TOKEN");

const db = getFirestore(DATABASE_ID);

const INVALID_TOKEN_CODES = new Set([
  "messaging/registration-token-not-registered",
  "messaging/invalid-registration-token",
  "messaging/invalid-argument",
]);

interface ReleaseDoc {
  versionCode?: number;
  versionName?: string;
  releaseNotes?: string;
  mandatory?: boolean;
  releaseStatus?: string;
}

interface AdminDoc {
  adminEmails?: string[];
  adminUids?: string[];
  githubOwner?: string;
  githubRepo?: string;
  workflowFile?: string;
}

/**
 * Triggered automatically whenever `app_config/latest_release` changes.
 * Sends FCM update notifications to registered installations that are still
 * running an older versionCode, suppresses duplicate notifications per versionCode,
 * and cleans up expired/invalid FCM tokens.
 */
export const onReleasePublished = onDocumentWritten(
  {
    document: "app_config/latest_release",
    database: DATABASE_ID,
  },
  async (event) => {
    const afterData = event.data?.after?.data() as ReleaseDoc | undefined;
    if (!afterData) {
      logger.info("latest_release deleted; skipping notifications.");
      return;
    }

    if (afterData.releaseStatus !== "published") {
      logger.info("Release status is not published; skipping notifications.", {
        releaseStatus: afterData.releaseStatus,
      });
      return;
    }

    const versionCode = Number(afterData.versionCode ?? 0);
    const versionName = String(afterData.versionName ?? "").trim();
    if (!Number.isInteger(versionCode) || versionCode <= 0 || !versionName) {
      logger.warn("Invalid versionCode or versionName on latest_release; skipping.", afterData);
      return;
    }

    // Deduplicate per versionCode across retries or metadata-only updates.
    const dispatchRef = db.collection("app_config").doc("notification_dispatch");
    const shouldSend = await db.runTransaction(async (tx) => {
      const snap = await tx.get(dispatchRef);
      const data = snap.data() ?? {};
      const notifiedList: number[] = Array.isArray(data.notifiedVersionCodes)
        ? data.notifiedVersionCodes.map((n: unknown) => Number(n))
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
      logger.info(`Notifications already dispatched for versionCode ${versionCode}; skipping duplicate.`);
      return;
    }

    const installationsSnap = await db
      .collection("app_installations")
      .where("notificationEnabled", "==", true)
      .where("currentVersionCode", "<", versionCode)
      .get();

    const targets: Array<{ docId: string; token: string }> = [];
    installationsSnap.forEach((doc) => {
      const token = String(doc.get("fcmToken") ?? "").trim();
      if (token.length > 0) {
        targets.push({ docId: doc.id, token });
      }
    });

    if (targets.length === 0) {
      logger.info(`No outdated installations with FCM tokens found for v${versionName} (${versionCode}).`);
      return;
    }

    const messaging = getMessaging();
    const invalidDocIds: string[] = [];
    let successCount = 0;

    // FCM multicast supports up to 500 tokens per batch.
    for (let i = 0; i < targets.length; i += 500) {
      const chunk = targets.slice(i, i + 500);
      const tokens = chunk.map((t) => t.token);

      const response = await messaging.sendEachForMulticast({
        tokens,
        notification: {
          title: "New Update Available",
          body: "A new version of the app is ready. Tap to update.",
        },
        data: {
          type: "app_update",
          versionCode: String(versionCode),
          versionName,
          mandatory: String(Boolean(afterData.mandatory)),
          title: "New Update Available",
          body: "A new version of the app is ready. Tap to update.",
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
          const code = res.error?.code ?? "";
          if (INVALID_TOKEN_CODES.has(code)) {
            invalidDocIds.push(chunk[idx].docId);
          } else {
            logger.warn("FCM delivery warning", {
              docId: chunk[idx].docId,
              code,
              message: res.error?.message,
            });
          }
        }
      });
    }

    // Clean up expired or unregistered FCM tokens.
    if (invalidDocIds.length > 0) {
      const batch = db.batch();
      invalidDocIds.forEach((docId) => {
        batch.update(db.collection("app_installations").doc(docId), {
          fcmToken: FieldValue.delete(),
          lastSeen: FieldValue.serverTimestamp(),
        });
      });
      await batch.commit();
      logger.info(`Cleaned up ${invalidDocIds.length} invalid/expired FCM tokens.`);
    }

    logger.info(
      `Sent update notification for v${versionName} (${versionCode}) to ${successCount}/${targets.length} installations.`
    );
  }
);

/**
 * Authenticated administrator callable that triggers the GitHub Actions
 * "Build & Publish Android Update" workflow without storing any GitHub PAT
 * inside the Android client APK.
 */
export const triggerReleaseWorkflow = onCall(
  {
    secrets: [githubDispatchToken],
  },
  async (request) => {
    if (!request.auth) {
      throw new HttpsError("unauthenticated", "Authentication is required.");
    }

    const uid = request.auth.uid;
    const email = String(request.auth.token.email ?? "").toLowerCase();
    const isClaimAdmin = request.auth.token.admin === true;

    const adminSnap = await db.collection("app_config").doc("admin").get();
    const adminData = (adminSnap.data() ?? {}) as AdminDoc;

    const allowedEmails = new Set(
      (adminData.adminEmails ?? []).map((e) => e.toLowerCase())
    );
    const allowedUids = new Set(adminData.adminUids ?? []);

    const isAdmin =
      isClaimAdmin ||
      BOOTSTRAP_ADMIN_EMAILS.has(email) ||
      (email.length > 0 && allowedEmails.has(email)) ||
      allowedUids.has(uid);

    if (!isAdmin) {
      throw new HttpsError("permission-denied", "Only authorised release administrators can trigger builds.");
    }

    const owner = String(adminData.githubOwner ?? "").trim();
    const repo = String(adminData.githubRepo ?? "").trim();
    const workflowFile = String(adminData.workflowFile ?? "publish-android-update.yml").trim();

    if (!owner || !repo) {
      throw new HttpsError(
        "failed-precondition",
        "GitHub Owner and Repo Name must be saved in Admin Release Control first."
      );
    }

    const payload = (request.data ?? {}) as {
      versionName?: string;
      releaseNotes?: string;
      updateType?: string;
    };

    const versionName = String(payload.versionName ?? "").trim();
    const releaseNotes = String(payload.releaseNotes ?? "").trim() || `Maintenance update v${versionName}`;
    const updateType = payload.updateType === "mandatory" ? "mandatory" : "optional";

    if (!/^[0-9]+\.[0-9]+\.[0-9]+(-[a-zA-Z0-9._-]+)?$/.test(versionName)) {
      throw new HttpsError(
        "invalid-argument",
        "versionName must follow semantic versioning such as 1.2.0"
      );
    }

    const token = githubDispatchToken.value().trim();
    if (!token) {
      throw new HttpsError(
        "failed-precondition",
        "GITHUB_DISPATCH_TOKEN secret is not configured in Firebase Functions."
      );
    }

    const dispatchUrl = `https://api.github.com/repos/${encodeURIComponent(owner)}/${encodeURIComponent(repo)}/actions/workflows/${encodeURIComponent(workflowFile)}/dispatches`;

    const response = await fetch(dispatchUrl, {
      method: "POST",
      headers: {
        Authorization: `Bearer ${token}`,
        Accept: "application/vnd.github+json",
        "X-GitHub-Api-Version": "2022-11-28",
        "Content-Type": "application/json",
      },
      body: JSON.stringify({
        ref: "main",
        inputs: {
          version_name: versionName,
          release_notes: releaseNotes,
          update_type: updateType,
        },
      }),
    });

    if (!response.ok) {
      const errorText = await response.text();
      logger.error("GitHub workflow dispatch failed", { status: response.status, errorText });
      throw new HttpsError(
        "internal",
        `GitHub rejected workflow dispatch (${response.status}). Check repo permissions and token scope.`
      );
    }

    const workflowUrl = `https://github.com/${owner}/${repo}/actions/workflows/${workflowFile}`;
    return {
      dispatched: true,
      workflowUrl,
    };
  }
);
