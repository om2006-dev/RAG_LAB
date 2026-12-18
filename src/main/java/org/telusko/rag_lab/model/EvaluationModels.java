package org.telusko.rag_lab.model;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonValue;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import org.telusko.rag_lab.chunking.ChunkStrategy;

import java.util.List;
import java.util.UUID;

public class EvaluationModels {
    public record AddQuestionRequest(
            @NotNull UUID documentId,
            @NotBlank String question,
            @Min(0) int goldStart,
            @Min(1) int goldEnd) {}

    public record AddQuestionResponse(UUID id) {}

    public record RunEvaluationRequest(
            @Min(1) int topK,
            SearchMode mode,
            Distance distance,
            IndexMode indexMode) {
        public RunEvaluationRequest {
            mode = mode == null ? SearchMode.VECTOR : mode;
            distance = distance == null ? Distance.COSINE : distance;
            indexMode = indexMode == null ? IndexMode.HNSW : indexMode;
        }

        public RunEvaluationRequest(int topK) {
            this(topK, null, null, null);
        }
    }

    public record RunResponse(
            UUID evaluationId,
            UUID experimentId,
            UUID runId,
            int topK,
            int questionCount,
            double recallAtK,
            double mrr,
            double ndcgAtK,
            double embedP50Ms,
            double embedP95Ms,
            double searchP50Ms,
            double searchP95Ms,
            double totalP50Ms,
            double totalP95Ms) {}

    public record ExperimentComparison(
            UUID experimentId,
            int chunkSize,
            int chunkOverlap,
            ChunkStrategy strategy,
            SearchMode searchMode,
            Distance distance,
            int topK,
            double hitRate,
            double mrr,
            double p50Ms,
            double p95Ms) {}

    public record QuestionEvaluationResult(
            UUID questionId,
            String question,
            boolean hit,
            Integer rankFound,
            double latencyMs) {}

    public record SavedExperiment(UUID experimentId, UUID evaluationId) {}

    public record EvalQuestion(
            UUID id,
            UUID documentId,
            String question,
            int goldStart,
            int goldEnd) {}

    public record Hit(
            int chunkNumber,
            String content,
            int startOffset,
            int endOffset,
            double distance,
            Boolean overlapsGoldSpan) {
        public Hit(
                int chunkNumber,
                String content,
                int startOffset,
                int endOffset,
                double distance) {
            this(chunkNumber, content, startOffset, endOffset, distance, null);
        }
    }

    public record SearchResponse(
            UUID runId,
            String query,
            int topK,
            List<Hit> matches) {}

    public enum SearchMode {
        VECTOR, KEYWORD, HYBRID
    }

    public enum Distance {
        COSINE, L2
    }

    public enum IndexMode {
        HNSW("hnsw"),
        EXACT("exact");

        private final String jsonValue;

        IndexMode(String jsonValue) {
            this.jsonValue = jsonValue;
        }

        @JsonCreator
        public static IndexMode fromJson(String value) {
            for (IndexMode mode : values()) {
                if (mode.jsonValue.equalsIgnoreCase(value)) {
                    return mode;
                }
            }
            throw new IllegalArgumentException("indexMode must be 'hnsw' or 'exact'");
        }

        @JsonValue
        public String toJson() {
            return jsonValue;
        }
    }
}
