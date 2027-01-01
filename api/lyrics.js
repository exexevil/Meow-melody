import { applyCors, fetchLrclib, isPlainObject, sendUpstreamError } from "../lib/lrclib.js";

function normalizeTitle(value) {
  return String(value ?? "")
    .normalize("NFKC")
    .toLowerCase()
    .replace(/[^\\p{L}\\p{N}]/gu, "");
}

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

function hasUsableLyrics(record) {
  return Boolean(record?.plainLyrics || record?.syncedLyrics);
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

  let lookup;
  if (id) {
    if (!/^\\d{1,12}$/.test(id)) return res.status(400).json({ error: "id must be numeric" });
    lookup = { path: `/api/get/${id}`, params: {} };
  } else {
    if (!track) {
      return res.status(400).json({ error: "track title is required" });
    }
    // Match by title alone. Artist, album and duration metadata are deliberately ignored.
    lookup = { path: "/api/search", params: { q: track } };
  }

  try {
    const { response, body } = await fetchLrclib(lookup.path, lookup.params);
    if (response.status === 404) {
      res.setHeader("Cache-Control", "public, s-maxage=300, stale-while-revalidate=600");
      return res.status(404).json({ found: false, message: "No lyrics record matched this title." });
    }
    if (response.status === 429 || response.status === 503 || !response.ok) {
      return sendUpstreamError(res, response);
    }

    if (id) {
      if (!isPlainObject(body)) {
        res.setHeader("Cache-Control", "no-store");
        return res.status(502).json({ error: "Lyrics provider returned an invalid response." });
      }
      if (!hasUsableLyrics(body)) {
        res.setHeader("Cache-Control", "public, s-maxage=300, stale-while-revalidate=600");
        return res.status(404).json({ found: false, message: "The selected record has no usable lyrics." });
      }
      res.setHeader("Cache-Control", "public, s-maxage=3600, stale-while-revalidate=86400");
      return res.status(200).json({
        found: true,
        lyrics: normalizeLyrics(body),
        match: "selected"
      });
    }

    if (!Array.isArray(body)) {
      res.setHeader("Cache-Control", "no-store");
      return res.status(502).json({ error: "Lyrics provider returned an invalid search response." });
    }

    const requestedTitle = normalizeTitle(track);
    const exactMatches = body.filter((record) =>
      isPlainObject(record) &&
      normalizeTitle(record.trackName || record.name) === requestedTitle &&
      hasUsableLyrics(record) &&
      record.id != null
    );
    const uniqueMatches = [...new Map(
      exactMatches.map((record) => [String(record.id), record])
    ).values()];

    // Never choose arbitrarily when multiple artists/versions share the same title.
    // The Android app will show those records as user-selectable alternatives.
    if (uniqueMatches.length !== 1) {
      res.setHeader("Cache-Control", "public, s-maxage=300, stale-while-revalidate=600");
      return res.status(404).json({
        found: false,
        ambiguous: uniqueMatches.length > 1,
        message: uniqueMatches.length > 1
          ? "Multiple lyrics records share this title. Choose a version."
          : "No exact title match was found."
      });
    }

    res.setHeader("Cache-Control", "public, s-maxage=3600, stale-while-revalidate=86400");
    return res.status(200).json({
      found: true,
      lyrics: normalizeLyrics(uniqueMatches[0]),
      match: "title"
    });
  } catch (error) {
    res.setHeader("Cache-Control", "no-store");
    const timedOut = error?.name === "TimeoutError" || error?.name === "AbortError";
    return res.status(timedOut ? 504 : 502).json({
      error: timedOut ? "Lyrics provider request timed out." : "Unable to reach the lyrics provider."
    });
  }
}
