-- Gestion à distance : un enregistrement par appareil ; payload est chiffré par l'appareil ou la page.
CREATE TABLE IF NOT EXISTS devices (
  id TEXT PRIMARY KEY,
  auth_hash TEXT NOT NULL,
  payload TEXT,
  version INTEGER NOT NULL DEFAULT 0,
  last_seen INTEGER NOT NULL
);
CREATE INDEX IF NOT EXISTS devices_last_seen ON devices(last_seen);
