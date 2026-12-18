DROP INDEX IF EXISTS evaluation_runs_chunk_config_uq;

CREATE UNIQUE INDEX IF NOT EXISTS evaluation_runs_chunk_config_strategy_uq
    ON evaluation_runs (
        document_id,
        chunk_size,
        chunk_overlap,
        embedding_model,
        chunk_strategy
    );
