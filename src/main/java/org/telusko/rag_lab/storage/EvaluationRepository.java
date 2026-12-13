package org.telusko.rag_lab.storage;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import org.telusko.rag_lab.model.EvaluationModels;
import org.telusko.rag_lab.search.VectorSearch;

import java.util.List;
import java.util.UUID;

@Repository
public class EvaluationRepository {
    private final JdbcTemplate jdbc;
    private final ObjectMapper objectMapper;
    private final VectorSearch vectorSearch;

    public EvaluationRepository(
            JdbcTemplate jdbc,
            ObjectMapper objectMapper,
            VectorSearch vectorSearch) {
        this.jdbc = jdbc;
        this.objectMapper = objectMapper;
        this.vectorSearch = vectorSearch;
    }

    public Integer findDocumentLength(UUID documentId) {
        List<String> contents = jdbc.query("""
            SELECT content
            FROM documents
            WHERE id = ?
            """,
                (rs, rowNum) -> rs.getString("content"),
                documentId
        );
        return contents.isEmpty() ? null : contents.get(0).length();
    }

    public UUID addQuestion(UUID documentId, String question, int goldStart, int goldEnd) {
        UUID id = UUID.randomUUID();
        jdbc.update("""
            INSERT INTO gold_questions
                (id, document_id, question, gold_start, gold_end)
            VALUES (?, ?, ?, ?, ?)
            """,
                id, documentId, question, goldStart, goldEnd
        );
        return id;
    }

    public List<EvaluationModels.EvalQuestion> findQuestions(UUID documentId) {
        return jdbc.query("""
            SELECT id, document_id, question, gold_start, gold_end
            FROM gold_questions
            WHERE document_id = ?
            ORDER BY created_at, id
            """,
                (rs, rowNum) -> new EvaluationModels.EvalQuestion(
                        rs.getObject("id", UUID.class),
                        rs.getObject("document_id", UUID.class),
                        rs.getString("question"),
                        rs.getInt("gold_start"),
                        rs.getInt("gold_end")
                ),
                documentId
        );
    }

    public RunInfo findRun(UUID runId) {
        List<RunInfo> runs = jdbc.query("""
            SELECT document_id, embedding_model
            FROM evaluation_runs
            WHERE id = ?
            """,
                (rs, rowNum) -> new RunInfo(
                        rs.getObject("document_id", UUID.class),
                        rs.getString("embedding_model")
                ),
                runId
        );
        return runs.isEmpty() ? null : runs.get(0);
    }

    public List<EvaluationModels.Hit> search(UUID runId, String vector, int limit) {
        return vectorSearch.search(runId, vector, limit);
    }

    public int countRelevantChunks(UUID runId, EvaluationModels.EvalQuestion question) {
        Integer count = jdbc.queryForObject("""
            SELECT COUNT(*)
            FROM chunks
            WHERE run_id = ?
              AND start_offset < ?
              AND end_offset > ?
            """,
                Integer.class,
                runId,
                question.goldEnd(),
                question.goldStart()
        );
        return count == null ? 0 : count;
    }

    public UUID saveEvaluation(UUID runId, Object config, Object metrics) {
        UUID id = UUID.randomUUID();
        try {
            jdbc.update("""
                INSERT INTO evaluation_results (id, run_id, config, metrics)
                VALUES (?, ?, ?::jsonb, ?::jsonb)
                """,
                    id,
                    runId,
                    objectMapper.writeValueAsString(config),
                    objectMapper.writeValueAsString(metrics)
            );
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Could not serialize evaluation result", e);
        }
        return id;
    }

    public record RunInfo(UUID documentId, String embeddingModel) {}
}
