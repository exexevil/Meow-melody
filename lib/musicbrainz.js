const MUSICBRAINZ_BASE = "https://musicbrainz.org/ws/2";
const USER_AGENT = "MeowMelody/1.1.0 (https://github.com/exexevil/Meow-melody)";
let nextAllowedAt = 0;
let requestQueue = Promise.resolve();

async function throttledFetch(url) {
  const run = async () => {
    const wait = Math.max(0, nextAllowedAt - Date.now());
    if (wait) await new Promise((resolve) => setTimeout(resolve, wait));
    nextAllowedAt = Date.now() + 1100;
    return fetch(url, {
      headers: { Accept: "application/json", "User-Agent": USER_AGENT },
      signal: AbortSignal.timeout(10000)
    });
  };
  const result = requestQueue.then(run, run);
  requestQueue = result.then(() => undefined, () => undefined);
  return result;
}

export async function searchRecordings({ title, artist, album = "", limit = 5 }) {
  const clauses = [
    `recording:"${escapeLucene(title)}"`,
    `artist:"${escapeLucene(artist)}"`
  ];
  if (album) clauses.push(`release:"${escapeLucene(album)}"`);
  const url = new URL(`${MUSICBRAINZ_BASE}/recording/`);
  url.searchParams.set("query", clauses.join(" AND "));
  url.searchParams.set("fmt", "json");
  url.searchParams.set("limit", String(Math.min(5, Math.max(1, limit))));
  url.searchParams.set("inc", "releases");
  const response = await throttledFetch(url);
  if (!response.ok) {
    const error = new Error("Music metadata provider is temporarily unavailable.");
    error.status = response.status;
    error.retryAfter = response.headers.get("retry-after");
    throw error;
  }
  const body = await response.json();
  return (body.recordings || []).map((recording) => {
    const release = (recording.releases || []).find((item) => item.id) || null;
    return {
      recordingMbid: recording.id || null,
      title: recording.title || "",
      artist: (recording["artist-credit"] || [])
        .map((credit) => typeof credit === "string" ? credit : credit.name || credit.artist?.name || "")
        .join("")
        .trim(),
      album: release?.title || "",
      releaseMbid: release?.id || null,
      year: Number.parseInt((release?.date || "").slice(0, 4), 10) || null,
      releaseDate: release?.date || null,
      lengthMs: Number.isFinite(recording.length) ? recording.length : null
    };
  });
}

function escapeLucene(value) {
  return String(value).replace(/[+\-!(){}\[\]^"~*?:\\/]|&&|\|\|/g, "\\$&").slice(0, 160);
}
