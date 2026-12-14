ALTER TABLE evaluation_runs
    ADD COLUMN IF NOT EXISTS chunk_strategy TEXT NOT NULL DEFAULT 'fixed',
    ADD COLUMN IF NOT EXISTS chunk_count INTEGER NOT NULL DEFAULT 0
        CHECK (chunk_count >= 0);

UPDATE evaluation_runs AS runs
SET chunk_count = (
    SELECT COUNT(*)
    FROM chunks
    WHERE chunks.run_id = runs.id
)
WHERE runs.chunk_count = 0;

ALTER TABLE chunks
    ADD COLUMN IF NOT EXISTS tsv TSVECTOR
        GENERATED ALWAYS AS (to_tsvector('english'::regconfig, content)) STORED;

CREATE INDEX IF NOT EXISTS chunks_tsv_gin
    ON chunks USING gin (tsv);

DROP INDEX IF EXISTS chunks_embedding_hnsw;

CREATE INDEX IF NOT EXISTS chunks_embedding_hnsw_cosine
    ON chunks USING hnsw (embedding vector_cosine_ops);

CREATE INDEX IF NOT EXISTS chunks_embedding_hnsw_l2
    ON chunks USING hnsw (embedding vector_l2_ops);

CREATE TABLE IF NOT EXISTS experiments (
    id UUID PRIMARY KEY,
    run_id UUID NOT NULL REFERENCES evaluation_runs(id) ON DELETE CASCADE,
    search_mode TEXT NOT NULL,
    distance TEXT NOT NULL,
    top_k INTEGER NOT NULL CHECK (top_k > 0),
    index_mode TEXT NOT NULL,
    hit_rate DOUBLE PRECISION NOT NULL CHECK (hit_rate >= 0 AND hit_rate <= 1),
    mrr DOUBLE PRECISION NOT NULL CHECK (mrr >= 0 AND mrr <= 1),
    p50_ms DOUBLE PRECISION NOT NULL CHECK (p50_ms >= 0),
    p95_ms DOUBLE PRECISION NOT NULL CHECK (p95_ms >= 0),
    created_at TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE INDEX IF NOT EXISTS experiments_run_id_created_at_idx
    ON experiments(run_id, created_at DESC);

ALTER TABLE evaluation_results
    ADD COLUMN IF NOT EXISTS experiment_id UUID
        REFERENCES experiments(id) ON DELETE CASCADE,
    ADD COLUMN IF NOT EXISTS hit BOOLEAN,
    ADD COLUMN IF NOT EXISTS rank_found INTEGER
        CHECK (rank_found IS NULL OR rank_found > 0),
    ADD COLUMN IF NOT EXISTS latency_ms DOUBLE PRECISION
        CHECK (latency_ms IS NULL OR latency_ms >= 0);
