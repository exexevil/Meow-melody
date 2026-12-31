import { applyCors, fetchLrclib, isPlainObject, sendUpstreamError } from "../lib/lrclib.js";

function normalizeLyrics(record) {
  return {
    id: record.id ?? null,
    trackName: record.trackName || record.name || "",
    artistName: record.artistName || "",
    albumName: record.albumName || null,
    duration: record.duration ?? null,
    instrumental: Boolean(record.instrumental),
    plainLyrics: record.plainLyrics || null,
    syncedLyrics: record.syncedLyrics || null,
    hasWordSync: Boolean(record.hasWordSync)
  };
}

export default async function handler(req, res) {
  applyCors(res);
  if (req.method === "OPTIONS") return res.status(204).end();
  if (req.method !== "GET") {
    res.setHeader("Allow", "GET, OPTIONS");
    return res.status(405).json({ error: "Method not allowed" });
  }

  const q = req.query || {};
  const id = String(q.id || "").trim();
  const track = String(q.track || "").trim().slice(0, 200);
  const artist = String(q.artist || "").trim().slice(0, 200);
  const album = String(q.album || "").trim().slice(0, 200);
  const durationText = String(q.duration || "").trim();
  const duration = durationText ? Number(durationText) : undefined;
  let path;
  let params = {};

  if (id) {
    if (!/^\d{1,12}$/.test(id)) return res.status(400).json({ error: "id must be numeric" });
    path = `/api/get/${id}`;
  } else {
    if (!track || !artist) {
      return res.status(400).json({ error: "track and artist are required" });
    }
    if (durationText && (!Number.isFinite(duration) || duration <= 0 || duration > 86400)) {
      return res.status(400).json({ error: "duration must be between 1 and 86400 seconds" });
    }
    path = "/api/get";
    params = {
      track_name: track,
      artist_name: artist,
      album_name: album || undefined,
      duration
    };
  }

  try {
    const { response, body } = await fetchLrclib(path, params);
    if (response.status === 404) {
      res.setHeader("Cache-Control", "public, s-maxage=300, stale-while-revalidate=600");
      return res.status(404).json({ found: false, message: "No lyrics record matched this track." });
    }
    if (response.status === 429 || response.status === 503 || !response.ok) {
      return sendUpstreamError(res, response);
    }
    if (!isPlainObject(body)) {
      res.setHeader("Cache-Control", "no-store");
      return res.status(502).json({ error: "Lyrics provider returned an invalid response." });
    }
    res.setHeader("Cache-Control", "public, s-maxage=3600, stale-while-revalidate=86400");
    return res.status(200).json({
      found: Boolean(body.plainLyrics || body.syncedLyrics || body.instrumental),
      lyrics: normalizeLyrics(body)
    });
  } catch (error) {
    res.setHeader("Cache-Control", "no-store");
    const timedOut = error?.name === "TimeoutError" || error?.name === "AbortError";
    return res.status(timedOut ? 504 : 502).json({
      error: timedOut ? "Lyrics provider request timed out." : "Unable to reach the lyrics provider."
    });
  }
}
