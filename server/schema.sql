CREATE TABLE IF NOT EXISTS companies (
    owner TEXT NOT NULL,
    id TEXT NOT NULL,
    name TEXT NOT NULL,
    address TEXT NOT NULL DEFAULT '',
    tax_office TEXT NOT NULL DEFAULT '',
    tax_number TEXT NOT NULL DEFAULT '',
    PRIMARY KEY (owner, id)
);
CREATE TABLE IF NOT EXISTS jobs (
    owner TEXT NOT NULL,
    id TEXT NOT NULL,
    company TEXT NOT NULL,
    created_at TEXT NOT NULL,
    status TEXT NOT NULL CHECK (status IN ('queued','claimed','sent','unknown')),
    content TEXT NOT NULL,
    test INTEGER NOT NULL CHECK (test IN (0,1)),
    payload_hash TEXT,
    grant_hash TEXT,
    printer TEXT,
    width INTEGER,
    PRIMARY KEY (owner, id)
);
CREATE INDEX IF NOT EXISTS jobs_history ON jobs (owner,test,created_at DESC,id DESC);
