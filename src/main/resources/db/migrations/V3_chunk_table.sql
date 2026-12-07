CREATE TABLE IF NOT EXISTS evaluation_runs (
    id UUID PRIMARY KEY,
    document_id UUID NOT NULL REFERENCES documents(id),
    chunk_size INTEGER NOT NULL CHECK (chunk_size > 0),
    chunk_overlap INTEGER NOT NULL CHECK (chunk_overlap >= 0),
    embedding_model TEXT NOT NULL,
    index_type TEXT NOT NULL,
    top_k INTEGER NOT NULL CHECK (top_k > 0),
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    CHECK (chunk_overlap < chunk_size)
);

CREATE TABLE IF NOT EXISTS chunks (
    id UUID PRIMARY KEY,
    run_id UUID NOT NULL REFERENCES evaluation_runs(id) ON DELETE CASCADE,
    chunk_number INTEGER NOT NULL,
    start_offset INTEGER NOT NULL CHECK (start_offset >= 0),
    end_offset INTEGER NOT NULL CHECK (end_offset > start_offset),
    content TEXT NOT NULL,
    embedding VECTOR(768) NOT NULL,
    UNIQUE (run_id, chunk_number)
);

CREATE INDEX IF NOT EXISTS chunks_embedding_hnsw
    ON chunks USING hnsw (embedding vector_cosine_ops);