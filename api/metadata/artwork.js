const COVER_ART_BASE = "https://coverartarchive.org";

export default async function handler(req, res) {
  res.setHeader("Access-Control-Allow-Origin", "*");
  res.setHeader("Access-Control-Allow-Methods", "GET, OPTIONS");
  res.setHeader("Access-Control-Allow-Headers", "Content-Type");
  if (req.method === "OPTIONS") return res.status(204).end();
  if (req.method !== "GET") {
    res.setHeader("Allow", "GET, OPTIONS");
    return res.status(405).json({ error: "Method not allowed" });
  }

  const mbid = String((req.query || {}).mbid || "").trim().toLowerCase();
  if (!/^[0-9a-f]{8}-[0-9a-f]{4}-[1-5][0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}$/.test(mbid)) {
    return res.status(400).json({ error: "A valid MusicBrainz release MBID is required." });
  }

  try {
    const response = await fetch(`${COVER_ART_BASE}/release/${mbid}`, {
      headers: { Accept: "application/json", "User-Agent": "MeowMelody/1.1.0 (https://github.com/exexevil/Meow-melody)" },
      signal: AbortSignal.timeout(10000)
    });
    if (response.status === 404) {
      res.setHeader("Cache-Control", "public, s-maxage=3600, stale-while-revalidate=86400");
      return res.status(404).json({ found: false });
    }
    if (!response.ok) {
      res.setHeader("Cache-Control", "no-store");
      if (response.headers.get("retry-after")) res.setHeader("Retry-After", response.headers.get("retry-after"));
      return res.status(response.status === 503 ? 503 : 502).json({ error: "Artwork provider is temporarily unavailable." });
    }
    const body = await response.json();
    const images = Array.isArray(body.images) ? body.images : [];
    const selected = images.find((image) => image.front) || images[0];
    if (!selected) {
      res.setHeader("Cache-Control", "public, s-maxage=3600");
      return res.status(200).json({ found: false });
    }
    const thumbs = selected.thumbnails || {};
    const imageUrl = selected.image || null;
    res.setHeader("Cache-Control", "public, s-maxage=604800, stale-while-revalidate=2592000");
    return res.status(200).json({
      found: Boolean(imageUrl),
      mbid,
      isFront: Boolean(selected.front),
      small: thumbs["250"] || thumbs.small || imageUrl,
      medium: thumbs["500"] || thumbs.large || imageUrl,
      large: thumbs["1200"] || imageUrl,
      image: imageUrl
    });
  } catch {
    res.setHeader("Cache-Control", "no-store");
    return res.status(502).json({ error: "Unable to reach the artwork provider." });
  }
}
