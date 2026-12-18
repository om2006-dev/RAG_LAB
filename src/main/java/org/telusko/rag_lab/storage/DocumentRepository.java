package org.telusko.rag_lab.storage;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import org.telusko.rag_lab.chunking.ChunkStrategy;

import java.util.List;
import java.util.UUID;

@Repository
public class DocumentRepository {
    private final JdbcTemplate jdbc;

    public DocumentRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public UUID saveOrGetDocument(String name, String content) {
        return jdbc.queryForObject("""
            INSERT INTO documents (id, document_name, content)
            VALUES (?, ?, ?)
            ON CONFLICT (document_name, (md5(content)))
            DO UPDATE SET document_name = EXCLUDED.document_name
            RETURNING id
            """,
                UUID.class,
                UUID.randomUUID(),
                name,
                content
        );
    }

    public UUID findRunId(
            UUID documentId,
            int chunkSize,
            int chunkOverlap,
            String embeddingModel,
            ChunkStrategy strategy) {
        List<UUID> runIds = jdbc.query("""
            SELECT id
            FROM evaluation_runs
            WHERE document_id = ?
              AND chunk_size = ?
              AND chunk_overlap = ?
              AND embedding_model = ?
              AND chunk_strategy = ?
            """,
                (rs, rowNum) -> rs.getObject("id", UUID.class),
                documentId,
                chunkSize,
                chunkOverlap,
                embeddingModel,
                strategy.toJson()
        );
        return runIds.isEmpty() ? null : runIds.get(0);
    }

    public UUID createRun(
            UUID documentId,
            int chunkSize,
            int chunkOverlap,
            String embeddingModel,
            String indexType,
            ChunkStrategy strategy) {
        UUID runId = UUID.randomUUID();
        jdbc.update("""
            INSERT INTO evaluation_runs
                (id, document_id, chunk_size, chunk_overlap, embedding_model, index_type, chunk_strategy)
            VALUES (?, ?, ?, ?, ?, ?, ?)
            """,
                runId,
                documentId,
                chunkSize,
                chunkOverlap,
                embeddingModel,
                indexType,
                strategy.toJson()
        );
        return runId;
    }

    public void saveChunk(
            UUID runId,
            int chunkNumber,
            int startOffset,
            int endOffset,
            String content,
            String embedding) {
        jdbc.update("""
            INSERT INTO chunks
                (id, run_id, chunk_number, start_offset, end_offset, content, embedding)
            VALUES (?, ?, ?, ?, ?, ?, ?::vector)
            """,
                UUID.randomUUID(),
                runId,
                chunkNumber,
                startOffset,
                endOffset,
                content,
                embedding
        );
    }

    public int countChunks(UUID runId) {
        Integer count = jdbc.queryForObject(
                "SELECT COUNT(*) FROM chunks WHERE run_id = ?",
                Integer.class,
                runId
        );
        return count == null ? 0 : count;
    }

    public void updateRunChunkCount(UUID runId, int chunkCount) {
        jdbc.update(
                "UPDATE evaluation_runs SET chunk_count = ? WHERE id = ?",
                chunkCount,
                runId
        );
    }
}
