CREATE EXTENSION IF NOT EXISTS vector;

CREATE TABLE IF NOT EXISTS documents
(
        id UUID PRIMARY KEY,
        document_name TEXT NOT NULL,
        content TEXT NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now()
    );
