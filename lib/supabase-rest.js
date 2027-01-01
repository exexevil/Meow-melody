const MAX_PAYLOAD_BYTES = 1_500_000;

function config() {
  const url = String(process.env.SUPABASE_URL || "").replace(/\/$/, "");
  const key = String(process.env.SUPABASE_ANON_KEY || "");
  if (!url || !key) {
    const error = new Error("Cloud sync is not configured on the server.");
    error.status = 503;
    throw error;
  }
  return { url, key };
}

export async function authenticateRequest(req) {
  const { url, key } = config();
  const authorization = String(req.headers.authorization || "");
  const match = authorization.match(/^Bearer\s+(.+)$/i);
  if (!match) {
    const error = new Error("Sign in is required.");
    error.status = 401;
    throw error;
  }
  const response = await fetch(`${url}/auth/v1/user`, {
    headers: { apikey: key, Authorization: `Bearer ${match[1]}` },
    signal: AbortSignal.timeout(8000)
  });
  if (!response.ok) {
    const error = new Error("Your session is invalid or expired. Please sign in again.");
    error.status = 401;
    throw error;
  }
  const user = await response.json();
  if (!user?.id) {
    const error = new Error("Unable to verify the signed-in account.");
    error.status = 401;
    throw error;
  }
  return { userId: user.id, accessToken: match[1], url, key };
}

export async function pullBackup(auth) {
  const query = new URLSearchParams({
    select: "revision,payload,updated_at",
    user_id: `eq.${auth.userId}`,
    limit: "1"
  });
  const response = await fetch(`${auth.url}/rest/v1/meow_cloud_backups?${query}`, {
    headers: {
      apikey: auth.key,
      Authorization: `Bearer ${auth.accessToken}`,
      Accept: "application/json"
    },
    signal: AbortSignal.timeout(10000)
  });
  if (!response.ok) throw providerError(response);
  const rows = await response.json();
  return rows[0] || null;
}

export async function pushBackup(auth, expectedRevision, payload) {
  const encoded = JSON.stringify(payload);
  if (Buffer.byteLength(encoded, "utf8") > MAX_PAYLOAD_BYTES) {
    const error = new Error("Cloud backup is too large. Remove large imported lyrics or split the backup.");
    error.status = 413;
    throw error;
  }
  const response = await fetch(`${auth.url}/rest/v1/rpc/save_meow_cloud_backup`, {
    method: "POST",
    headers: {
      apikey: auth.key,
      Authorization: `Bearer ${auth.accessToken}`,
      "Content-Type": "application/json",
      Accept: "application/json"
    },
    body: JSON.stringify({
      p_expected_revision: expectedRevision,
      p_payload: payload
    }),
    signal: AbortSignal.timeout(12000)
  });
  if (!response.ok) throw providerError(response);
  return response.json();
}

function providerError(response) {
  const error = new Error("Cloud database request failed.");
  error.status = response.status === 401 || response.status === 403 ? 403 : 502;
  error.retryAfter = response.headers.get("retry-after");
  return error;
}
