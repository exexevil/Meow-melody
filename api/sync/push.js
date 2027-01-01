import { authenticateRequest, pushBackup } from "../../lib/supabase-rest.js";

export default async function handler(req, res) {
  res.setHeader("Access-Control-Allow-Origin", "*");
  res.setHeader("Access-Control-Allow-Methods", "POST, OPTIONS");
  res.setHeader("Access-Control-Allow-Headers", "Authorization, Content-Type");
  if (req.method === "OPTIONS") return res.status(204).end();
  if (req.method !== "POST") {
    res.setHeader("Allow", "POST, OPTIONS");
    return res.status(405).json({ error: "Method not allowed" });
  }
  try {
    const auth = await authenticateRequest(req);
    const body = req.body && typeof req.body === "object" ? req.body : {};
    const revision = Number(body.expectedRevision);
    if (!Number.isSafeInteger(revision) || revision < 0) {
      return res.status(400).json({ error: "expectedRevision must be a non-negative integer." });
    }
    const payload = body.payload;
    if (!payload || typeof payload !== "object" || Array.isArray(payload) || payload.schemaVersion !== 1) {
      return res.status(400).json({ error: "A valid cloud backup payload (schemaVersion 1) is required." });
    }
    const result = await pushBackup(auth, revision, payload);
    res.setHeader("Cache-Control", "private, no-store, max-age=0");
    if (result?.conflict) {
      return res.status(409).json({ conflict: true, revision: result.revision, updatedAt: result.updated_at });
    }
    return res.status(200).json({ saved: true, revision: result.revision, updatedAt: result.updated_at });
  } catch (error) {
    res.setHeader("Cache-Control", "no-store");
    return res.status(error?.status || 502).json({ error: error?.message || "Cloud sync failed." });
  }
}
