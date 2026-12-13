--evaluation_run table saves the configs of the evaluation run, including the chunk size, chunk overlap, and embedding model used. Each evaluation run is associated with a specific document.
CREATE TABLE IF NOT EXISTS evaluation_runs (
    id UUID PRIMARY KEY,
    document_id UUID NOT NULL REFERENCES documents(id),
    chunk_size INTEGER NOT NULL CHECK (chunk_size > 0),
    chunk_overlap INTEGER NOT NULL CHECK (chunk_overlap >= 0),
    embedding_model TEXT NOT NULL,
    index_type TEXT NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    CHECK (chunk_overlap < chunk_size)
);
-- The chunks table saves the chunks generated from the document during the evaluation run. Each chunk is associated with a specific evaluation run and has a unique chunk number. The start_offset and end_offset indicate the position of the chunk in the original document content. The embedding column stores the vector representation of the chunk content, which is used for similarity search and retrieval.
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
-- The chunks_embedding_hnsw index is created on the embedding column of the chunks table using the hnsw index type. This index allows for efficient similarity search and retrieval of chunks based on their vector representations.
CREATE INDEX IF NOT EXISTS chunks_embedding_hnsw
    ON chunks USING hnsw (embedding vector_cosine_ops);