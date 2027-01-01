import { searchRecordings } from "../../lib/musicbrainz.js";

function sendError(res, status, message, retryAfter) {
  res.setHeader("Cache-Control", "no-store");
  if (retryAfter) res.setHeader("Retry-After", retryAfter);
  return res.status(status).json({ error: message });
}

export default async function handler(req, res) {
  res.setHeader("Access-Control-Allow-Origin", "*");
  res.setHeader("Access-Control-Allow-Methods", "GET, OPTIONS");
  res.setHeader("Access-Control-Allow-Headers", "Content-Type");
  if (req.method === "OPTIONS") return res.status(204).end();
  if (req.method !== "GET") {
    res.setHeader("Allow", "GET, OPTIONS");
    return sendError(res, 405, "Method not allowed");
  }

  const query = req.query || {};
  const title = String(query.title || "").trim().slice(0, 160);
  const artist = String(query.artist || "").trim().slice(0, 160);
  const album = String(query.album || "").trim().slice(0, 160);
  if (title.length < 2 || artist.length < 2) {
    return sendError(res, 400, "title and artist must contain at least 2 characters");
  }

  try {
    const results = await searchRecordings({ title, artist, album, limit: 5 });
    res.setHeader("Cache-Control", "public, s-maxage=86400, stale-while-revalidate=604800");
    return res.status(200).json({ results });
  } catch (error) {
    const status = error?.status === 503 ? 503 : error?.status === 429 ? 429 : 502;
    return sendError(res, status, "Music metadata provider is temporarily unavailable.", error?.retryAfter);
  }
}
