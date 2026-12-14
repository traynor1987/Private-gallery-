CREATE TABLE assistant_requests (
  request_id TEXT PRIMARY KEY,
  reserved_at INTEGER NOT NULL,
  completed_at INTEGER,
  reserved_micro_usd INTEGER NOT NULL CHECK (reserved_micro_usd > 0),
  outcome TEXT NOT NULL CHECK (outcome IN ('reserved', 'completed', 'uncertain'))
);
CREATE INDEX assistant_requests_by_time ON assistant_requests(reserved_at);
CREATE TABLE assistant_gateway (
  singleton INTEGER PRIMARY KEY CHECK (singleton = 1),
  pricing_halted INTEGER NOT NULL CHECK (pricing_halted IN (0, 1))
);
INSERT INTO assistant_gateway VALUES (1, 0);
