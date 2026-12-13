CREATE UNIQUE INDEX IF NOT EXISTS documents_name_content_uq
    ON documents (document_name, (md5(content)));

CREATE UNIQUE INDEX IF NOT EXISTS evaluation_runs_chunk_config_uq
    ON evaluation_runs (document_id, chunk_size, chunk_overlap, embedding_model);

CREATE TABLE IF NOT EXISTS gold_questions (
    id UUID PRIMARY KEY,
    document_id UUID NOT NULL REFERENCES documents(id) ON DELETE CASCADE,
    question TEXT NOT NULL,
    gold_start INTEGER NOT NULL CHECK (gold_start >= 0),
    gold_end INTEGER NOT NULL CHECK (gold_end > gold_start),
    created_at TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE INDEX IF NOT EXISTS gold_questions_document_id_idx
    ON gold_questions(document_id, created_at, id);

CREATE TABLE IF NOT EXISTS evaluation_results (
    id UUID PRIMARY KEY,
    run_id UUID NOT NULL REFERENCES evaluation_runs(id) ON DELETE CASCADE,
    config JSONB NOT NULL,
    metrics JSONB NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE INDEX IF NOT EXISTS evaluation_results_run_id_idx
    ON evaluation_results(run_id, created_at DESC);
