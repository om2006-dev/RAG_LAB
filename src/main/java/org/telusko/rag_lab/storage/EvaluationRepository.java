package org.telusko.rag_lab.storage;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import org.telusko.rag_lab.evaluation.EvaluationModels;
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

    public UUID addQuestion(String documentName, String question,
                            int goldStart, int goldEnd) {
        UUID id = UUID.randomUUID();

        jdbc.update("""
            INSERT INTO eval_questions
                (id, document_name, question, gold_start, gold_end)
            VALUES (?, ?, ?, ?, ?)
            """,
                id, documentName, question, goldStart, goldEnd
        );

        return id;
    }

    public List<EvaluationModels.EvalQuestion> findQuestions(String documentName) {
        return jdbc.query("""
            SELECT id, document_name, question, gold_start, gold_end
            FROM eval_questions
            WHERE document_name = ?
            ORDER BY created_at, id
            """,
                (rs, rowNum) -> new EvaluationModels.EvalQuestion(
                        rs.getObject("id", UUID.class),
                        rs.getString("document_name"),
                        rs.getString("question"),
                        rs.getInt("gold_start"),
                        rs.getInt("gold_end")
                ),
                documentName
        );
    }

    public Integer findDocumentEndOffset(String documentName) {
        return jdbc.queryForObject("""
            SELECT MAX(end_offset)
            FROM document_chunks
            WHERE document_name = ?
            """,
                Integer.class,
                documentName
        );
    }

    public List<EvaluationModels.Hit> search(String documentName, String vector, int limit) {
        return vectorSearch.search(documentName, vector, limit);
    }

    public int countRelevantChunks(EvaluationModels.EvalQuestion question) {
        Integer count = jdbc.queryForObject("""
            SELECT COUNT(*)
            FROM document_chunks
            WHERE document_name = ?
              AND start_offset < ?
              AND end_offset > ?
            """,
                Integer.class,
                question.documentName(),
                question.goldEnd(),
                question.goldStart()
        );

        return count == null ? 0 : count;
    }

    public void saveRun(UUID id, String documentName,
                        Object config, Object metrics) {
        try {
            jdbc.update("""
                INSERT INTO experiments (id, document_name, config, metrics)
                VALUES (?, ?, ?::jsonb, ?::jsonb)
                """,
                    id,
                    documentName,
                    objectMapper.writeValueAsString(config),
                    objectMapper.writeValueAsString(metrics)
            );
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Could not serialize experiment", e);
        }
    }

    public List<String> listRuns(String documentName) {
        return jdbc.query("""
            SELECT jsonb_build_object(
                'id', id,
                'documentName', document_name,
                'config', config,
                'metrics', metrics,
                'createdAt', created_at
            )::text
            FROM experiments
            WHERE document_name = ?
            ORDER BY created_at DESC
            """,
                (rs, rowNum) -> rs.getString(1),
                documentName
        );
    }
}