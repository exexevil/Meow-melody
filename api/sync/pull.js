import { authenticateRequest, pullBackup } from "../../lib/supabase-rest.js";

export default async function handler(req, res) {
  res.setHeader("Access-Control-Allow-Origin", "*");
  res.setHeader("Access-Control-Allow-Methods", "GET, OPTIONS");
  res.setHeader("Access-Control-Allow-Headers", "Authorization, Content-Type");
  if (req.method === "OPTIONS") return res.status(204).end();
  if (req.method !== "GET") {
    res.setHeader("Allow", "GET, OPTIONS");
    return res.status(405).json({ error: "Method not allowed" });
  }
  try {
    const auth = await authenticateRequest(req);
    const backup = await pullBackup(auth);
    res.setHeader("Cache-Control", "private, no-store, max-age=0");
    return res.status(200).json({
      found: Boolean(backup),
      revision: backup?.revision ?? 0,
      updatedAt: backup?.updated_at ?? null,
      payload: backup?.payload ?? null
    });
  } catch (error) {
    res.setHeader("Cache-Control", "no-store");
    return res.status(error?.status || 502).json({ error: error?.message || "Cloud sync failed." });
  }
}
