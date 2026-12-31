const LRCLIB_BASE = "https://lrclib.net";
const USER_AGENT = "MEOW MELODY Lyrics/1.0 (https://github.com/exexevil/Meow-melody)";

export async function fetchLrclib(path, params = {}) {
  const url = new URL(path, LRCLIB_BASE);
  for (const [key, value] of Object.entries(params)) {
    if (value !== undefined && value !== null && String(value).trim() !== "") {
      url.searchParams.set(key, String(value));
    }
  }
  const response = await fetch(url, {
    headers: { Accept: "application/json", "User-Agent": USER_AGENT },
    signal: AbortSignal.timeout(10000)
  });
  const type = response.headers.get("content-type") || "";
  const body = type.includes("application/json")
    ? await response.json().catch(() => null)
    : await response.text().catch(() => "");
  return { response, body };
}

export function applyCors(res) {
  res.setHeader("Access-Control-Allow-Origin", "*");
  res.setHeader("Access-Control-Allow-Methods", "GET, OPTIONS");
  res.setHeader("Access-Control-Allow-Headers", "Content-Type");
}

export function sendUpstreamError(res, response) {
  const retryAfter = response.headers.get("retry-after");
  if (retryAfter) res.setHeader("Retry-After", retryAfter);
  res.setHeader("Cache-Control", "no-store");
  const status = response.status === 429 ? 429 : response.status === 503 ? 503 : 502;
  return res.status(status).json({
    error: status === 429 || status === 503
      ? "Lyrics provider is temporarily rate-limiting or overloaded."
      : "Lyrics provider is temporarily unavailable.",
    retryAfter: retryAfter || null
  });
}

export function isPlainObject(value) {
  return value !== null && typeof value === "object" && !Array.isArray(value);
}
