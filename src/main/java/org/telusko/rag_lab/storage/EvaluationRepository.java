package org.telusko.rag_lab.storage;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;
import org.telusko.rag_lab.chunking.ChunkStrategy;
import org.telusko.rag_lab.model.EvaluationModels;
import org.telusko.rag_lab.search.VectorSearch;

import java.util.List;
import java.util.Map;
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

    public EvaluationModels.EvalQuestion findQuestion(UUID documentId, UUID questionId) {
        List<EvaluationModels.EvalQuestion> questions = jdbc.query("""
            SELECT id, document_id, question, gold_start, gold_end
            FROM gold_questions
            WHERE document_id = ?
              AND id = ?
            """,
                (rs, rowNum) -> new EvaluationModels.EvalQuestion(
                        rs.getObject("id", UUID.class),
                        rs.getObject("document_id", UUID.class),
                        rs.getString("question"),
                        rs.getInt("gold_start"),
                        rs.getInt("gold_end")
                ),
                documentId,
                questionId
        );
        return questions.isEmpty() ? null : questions.get(0);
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

    public List<EvaluationModels.Hit> search(
            UUID runId,
            String vector,
            int limit,
            EvaluationModels.Distance distance,
            EvaluationModels.IndexMode indexMode) {
        return vectorSearch.search(runId, vector, limit, distance, indexMode);
    }

    public List<EvaluationModels.Hit> keywordSearch(UUID runId, String query, int limit) {
        return vectorSearch.keywordSearch(runId, query, limit);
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

    @Transactional
    public EvaluationModels.SavedExperiment saveExperimentEvaluation(
            UUID runId,
            int topK,
            EvaluationModels.SearchMode mode,
            EvaluationModels.Distance distance,
            EvaluationModels.IndexMode indexMode,
            double hitRate,
            double mrr,
            double p50Ms,
            double p95Ms,
            List<EvaluationModels.QuestionEvaluationResult> questionResults,
            Object config,
            Object metrics) {
        UUID experimentId = UUID.randomUUID();
        jdbc.update("""
            INSERT INTO experiments
                (id, run_id, search_mode, distance, top_k, index_mode,
                 hit_rate, mrr, p50_ms, p95_ms)
            VALUES (?, ?, ?, ?, ?, ?, 0, 0, 0, 0)
            """,
                experimentId,
                runId,
                mode.name(),
                distance.name(),
                topK,
                indexMode.toJson()
        );

        for (EvaluationModels.QuestionEvaluationResult result : questionResults) {
            UUID resultId = UUID.randomUUID();
            try {
                jdbc.update("""
                    INSERT INTO evaluation_results
                        (id, run_id, config, metrics, experiment_id, hit, rank_found, latency_ms)
                    VALUES (?, ?, ?::jsonb, ?::jsonb, ?, ?, ?, ?)
                    """,
                        resultId,
                        runId,
                        objectMapper.writeValueAsString(Map.of(
                                "questionId", result.questionId(),
                                "question", result.question()
                        )),
                        objectMapper.writeValueAsString(result),
                        experimentId,
                        result.hit(),
                        result.rankFound(),
                        result.latencyMs()
                );
            } catch (JsonProcessingException e) {
                throw new IllegalStateException("Could not serialize per-question evaluation result", e);
            }
        }

        int updated = jdbc.update("""
            UPDATE experiments
            SET hit_rate = ?, mrr = ?, p50_ms = ?, p95_ms = ?
            WHERE id = ?
            """,
                hitRate, mrr, p50Ms, p95Ms, experimentId
        );
        if (updated != 1) {
            throw new IllegalStateException("Could not update experiment metrics");
        }

        UUID evaluationId = saveEvaluationSummary(runId, experimentId, config, metrics);
        return new EvaluationModels.SavedExperiment(experimentId, evaluationId);
    }

    public List<EvaluationModels.ExperimentComparison> findExperimentComparisons(List<UUID> experimentIds) {
        String placeholders = String.join(", ", java.util.Collections.nCopies(experimentIds.size(), "?"));
        return jdbc.query("""
            SELECT experiments.id, runs.chunk_size, runs.chunk_overlap, runs.chunk_strategy,
                   experiments.search_mode, experiments.distance, experiments.top_k,
                   experiments.hit_rate, experiments.mrr, experiments.p50_ms, experiments.p95_ms
            FROM experiments
            JOIN evaluation_runs AS runs ON runs.id = experiments.run_id
            WHERE experiments.id IN (%s)
            """.formatted(placeholders),
                (rs, rowNum) -> new EvaluationModels.ExperimentComparison(
                        rs.getObject("id", UUID.class),
                        rs.getInt("chunk_size"),
                        rs.getInt("chunk_overlap"),
                        ChunkStrategy.fromJson(rs.getString("chunk_strategy")),
                        EvaluationModels.SearchMode.valueOf(rs.getString("search_mode")),
                        EvaluationModels.Distance.valueOf(rs.getString("distance")),
                        rs.getInt("top_k"),
                        rs.getDouble("hit_rate"),
                        rs.getDouble("mrr"),
                        rs.getDouble("p50_ms"),
                        rs.getDouble("p95_ms")
                ),
                experimentIds.toArray()
        );
    }

    private UUID saveEvaluationSummary(UUID runId, UUID experimentId, Object config, Object metrics) {
        UUID id = UUID.randomUUID();
        try {
            jdbc.update("""
                INSERT INTO evaluation_results
                    (id, run_id, config, metrics, experiment_id)
                VALUES (?, ?, ?::jsonb, ?::jsonb, ?)
                """,
                    id,
                    runId,
                    objectMapper.writeValueAsString(config),
                    objectMapper.writeValueAsString(metrics),
                    experimentId
            );
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Could not serialize evaluation result", e);
        }
        return id;
    }

    public record RunInfo(UUID documentId, String embeddingModel) {}
}
