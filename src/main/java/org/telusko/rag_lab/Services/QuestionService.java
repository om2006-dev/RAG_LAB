package org.telusko.rag_lab.Services;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;
import org.telusko.rag_lab.config.OllamaEmbeddingClient;
import org.telusko.rag_lab.model.EvaluationModels;
import org.telusko.rag_lab.model.EvaluationModels.Distance;
import org.telusko.rag_lab.model.EvaluationModels.IndexMode;
import org.telusko.rag_lab.model.EvaluationModels.SearchMode;
import org.telusko.rag_lab.storage.EvaluationRepository;

import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@Service
public class QuestionService {
    private static final int HYBRID_CANDIDATE_LIMIT = 20;
    private static final int RECIPROCAL_RANK_FUSION_CONSTANT = 60;

    private final EvaluationRepository repository;
    private final OllamaEmbeddingClient embeddings;

    public QuestionService(
            EvaluationRepository repository,
            OllamaEmbeddingClient embeddings) {
        this.repository = repository;
        this.embeddings = embeddings;
    }

    public EvaluationModels.SearchResponse search(
            UUID runId,
            String query,
            int topK,
            SearchMode mode,
            Distance distance,
            IndexMode indexMode) {
        return search(runId, query, topK, mode, distance, indexMode, null);
    }

    public EvaluationModels.SearchResponse search(
            UUID runId,
            String query,
            int topK,
            SearchMode mode,
            Distance distance,
            IndexMode indexMode,
            UUID goldQuestionId) {
        return searchForEvaluation(
                runId, query, topK, mode, distance, indexMode, goldQuestionId
        ).response();
    }

    public SearchExecution searchForEvaluation(
            UUID runId,
            String query,
            int topK,
            SearchMode mode,
            Distance distance,
            IndexMode indexMode) {
        return searchForEvaluation(runId, query, topK, mode, distance, indexMode, null);
    }

    public SearchExecution searchForEvaluation(
            UUID runId,
            String query,
            int topK,
            SearchMode mode,
            Distance distance,
            IndexMode indexMode,
            UUID goldQuestionId) {
        long totalStart = System.nanoTime();
        EvaluationRepository.RunInfo run = repository.findRun(runId);
        if (run == null) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Run not found");
        }
        EvaluationModels.EvalQuestion goldQuestion = null;
        if (goldQuestionId != null) {
            goldQuestion = repository.findQuestion(run.documentId(), goldQuestionId);
            if (goldQuestion == null) {
                throw new ResponseStatusException(
                        HttpStatus.NOT_FOUND, "Gold question not found for this run's document"
                );
            }
        }

        String vector = null;
        double embeddingLatencyMs = 0.0;
        if (mode == SearchMode.VECTOR || mode == SearchMode.HYBRID) {
            long embeddingStart = System.nanoTime();
            vector = embeddings.embed(query, run.embeddingModel()).toString();
            embeddingLatencyMs = elapsedMillis(embeddingStart);
        }

        long searchStart = System.nanoTime();
        List<EvaluationModels.Hit> matches = switch (mode) {
            case VECTOR -> repository.search(runId, vector, topK, distance, indexMode);
            case KEYWORD -> repository.keywordSearch(runId, query, topK);
            case HYBRID -> hybridSearch(runId, query, vector, topK, distance, indexMode);
        };
        if (goldQuestion != null) {
            EvaluationModels.EvalQuestion selectedGoldQuestion = goldQuestion;
            matches = matches.stream()
                    .map(hit -> new EvaluationModels.Hit(
                            hit.chunkNumber(),
                            hit.content(),
                            hit.startOffset(),
                            hit.endOffset(),
                            hit.distance(),
                            overlaps(hit, selectedGoldQuestion)
                    ))
                    .toList();
        }
        var response = new EvaluationModels.SearchResponse(
                runId,
                query,
                topK,
                matches
        );
        return new SearchExecution(
                response,
                embeddingLatencyMs,
                elapsedMillis(searchStart),
                elapsedMillis(totalStart)
        );
    }

    private static boolean overlaps(
            EvaluationModels.Hit hit,
            EvaluationModels.EvalQuestion question) {
        return hit.startOffset() < question.goldEnd()
                && hit.endOffset() > question.goldStart();
    }

    private List<EvaluationModels.Hit> hybridSearch(
            UUID runId,
            String query,
            String vector,
            int topK,
            Distance distance,
            IndexMode indexMode) {
        List<EvaluationModels.Hit> vectorHits = vectorSearch(
                runId, vector, HYBRID_CANDIDATE_LIMIT, distance, indexMode
        );
        List<EvaluationModels.Hit> keywordHits = repository.keywordSearch(
                runId, query, HYBRID_CANDIDATE_LIMIT
        );

        Map<Integer, EvaluationModels.Hit> hitsByChunk = new HashMap<>();
        Map<Integer, Double> scoresByChunk = new HashMap<>();
        addReciprocalRankScores(vectorHits, hitsByChunk, scoresByChunk);
        addReciprocalRankScores(keywordHits, hitsByChunk, scoresByChunk);

        return scoresByChunk.entrySet().stream()
                .sorted(Map.Entry.<Integer, Double>comparingByValue(Comparator.reverseOrder())
                        .thenComparing(Map.Entry.comparingByKey()))
                .limit(topK)
                .map(entry -> hitsByChunk.get(entry.getKey()))
                .toList();
    }

    private List<EvaluationModels.Hit> vectorSearch(
            UUID runId,
            String vector,
            int limit,
            Distance distance,
            IndexMode indexMode) {
        return repository.search(runId, vector, limit, distance, indexMode);
    }

    private static void addReciprocalRankScores(
            List<EvaluationModels.Hit> rankedHits,
            Map<Integer, EvaluationModels.Hit> hitsByChunk,
            Map<Integer, Double> scoresByChunk) {
        for (int i = 0; i < rankedHits.size(); i++) {
            EvaluationModels.Hit hit = rankedHits.get(i);
            hitsByChunk.putIfAbsent(hit.chunkNumber(), hit);
            double reciprocalRank = 1.0 / (RECIPROCAL_RANK_FUSION_CONSTANT + i + 1);
            scoresByChunk.merge(hit.chunkNumber(), reciprocalRank, Double::sum);
        }
    }

    private static double elapsedMillis(long startNanos) {
        return (System.nanoTime() - startNanos) / 1_000_000.0;
    }

    public record SearchExecution(
            EvaluationModels.SearchResponse response,
            double embeddingLatencyMs,
            double searchLatencyMs,
            double totalLatencyMs) {}
}
