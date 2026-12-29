CREATE TABLE IF NOT EXISTS google_auth_nonces (
  nonce_hash TEXT PRIMARY KEY,
  expires_at TEXT NOT NULL,
  created_at TEXT NOT NULL DEFAULT (strftime('%Y-%m-%dT%H:%M:%fZ','now'))
);
CREATE INDEX IF NOT EXISTS idx_google_auth_nonces_expiry ON google_auth_nonces(expires_at);
