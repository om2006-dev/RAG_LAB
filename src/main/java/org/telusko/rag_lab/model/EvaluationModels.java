package org.telusko.rag_lab.model;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

import java.util.List;
import java.util.UUID;

public class EvaluationModels {
    public record AddQuestionRequest(
            @NotNull UUID documentId,
            @NotBlank String question,
            @Min(0) int goldStart,
            @Min(1) int goldEnd) {}

    public record AddQuestionResponse(UUID id) {}

    public record RunEvaluationRequest(@Min(1) int topK) {}

    public record RunResponse(
            UUID evaluationId,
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
            double distance) {}

    public record SearchResponse(
            UUID runId,
            String query,
            int topK,
            List<Hit> matches) {}
}
