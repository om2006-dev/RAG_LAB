package org.telusko.rag_lab.Services;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;
import org.telusko.rag_lab.model.EvaluationModels;
import org.telusko.rag_lab.storage.EvaluationRepository;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@Service
public class EvaluationService {
    private final EvaluationRepository repository;
    private final QuestionService questionService;

    public EvaluationService(
            EvaluationRepository repository,
            QuestionService questionService) {
        this.repository = repository;
        this.questionService = questionService;
    }

    public EvaluationModels.AddQuestionResponse addQuestion(
            EvaluationModels.AddQuestionRequest request) {
        if (request.goldEnd() <= request.goldStart()) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST, "goldEnd must be greater than goldStart"
            );
        }

        Integer documentLength = repository.findDocumentLength(request.documentId());
        if (documentLength == null) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Document not found");
        }
        if (request.goldEnd() > documentLength) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST, "Gold span extends beyond the document"
            );
        }

        return new EvaluationModels.AddQuestionResponse(repository.addQuestion(
                request.documentId(),
                request.question(),
                request.goldStart(),
                request.goldEnd()
        ));
    }

    public List<EvaluationModels.EvalQuestion> getQuestions(UUID documentId) {
        if (repository.findDocumentLength(documentId) == null) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Document not found");
        }
        return repository.findQuestions(documentId);
    }

    public EvaluationModels.RunResponse evaluate(
            UUID runId,
            EvaluationModels.RunEvaluationRequest request) {
        EvaluationRepository.RunInfo run = repository.findRun(runId);
        if (run == null) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Run not found");
        }

        List<EvaluationModels.EvalQuestion> questions = repository.findQuestions(run.documentId());
        if (questions.isEmpty()) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST, "Add at least one gold question before evaluating"
            );
        }

        List<Double> recalls = new ArrayList<>();
        List<Double> reciprocalRanks = new ArrayList<>();
        List<Double> ndcgs = new ArrayList<>();
        List<Double> embeddingLatencies = new ArrayList<>();
        List<Double> searchLatencies = new ArrayList<>();
        List<Double> totalLatencies = new ArrayList<>();
        List<EvaluationModels.QuestionEvaluationResult> questionResults = new ArrayList<>();

        for (EvaluationModels.EvalQuestion question : questions) {
            QuestionService.SearchExecution execution = questionService.searchForEvaluation(
                    runId,
                    question.question(),
                    request.topK(),
                    request.mode(),
                    request.distance(),
                    request.indexMode()
            );
            List<EvaluationModels.Hit> hits = execution.response().matches();
            embeddingLatencies.add(execution.embeddingLatencyMs());
            searchLatencies.add(execution.searchLatencyMs());
            totalLatencies.add(execution.totalLatencyMs());

            int relevantCount = repository.countRelevantChunks(runId, question);
            int retrievedRelevant = 0;
            int firstRelevantRank = 0;
            double dcg = 0.0;
            for (int i = 0; i < hits.size(); i++) {
                EvaluationModels.Hit hit = hits.get(i);
                boolean relevant = overlaps(hit, question);
                if (relevant) {
                    retrievedRelevant++;
                    if (firstRelevantRank == 0) {
                        firstRelevantRank = i + 1;
                    }
                    dcg += 1.0 / log2(i + 2);
                }
            }

            recalls.add(relevantCount == 0 ? 0.0 : (double) retrievedRelevant / relevantCount);
            reciprocalRanks.add(firstRelevantRank == 0 ? 0.0 : 1.0 / firstRelevantRank);
            questionResults.add(new EvaluationModels.QuestionEvaluationResult(
                    question.id(),
                    question.question(),
                    firstRelevantRank > 0,
                    firstRelevantRank == 0 ? null : firstRelevantRank,
                    execution.totalLatencyMs()
            ));
            int idealRelevantCount = Math.min(relevantCount, request.topK());
            double idcg = 0.0;
            for (int i = 0; i < idealRelevantCount; i++) {
                idcg += 1.0 / log2(i + 2);
            }
            ndcgs.add(idcg == 0.0 ? 0.0 : dcg / idcg);
        }

        double recallAtK = mean(recalls);
        double hitRate = (double) questionResults.stream().filter(
                EvaluationModels.QuestionEvaluationResult::hit
        ).count() / questionResults.size();
        double mrr = mean(reciprocalRanks);
        double ndcgAtK = mean(ndcgs);
        double p50Ms = percentile(totalLatencies, 0.50);
        double p95Ms = percentile(totalLatencies, 0.95);
        Map<String, Object> config = Map.of(
                "topK", request.topK(),
                "searchMode", request.mode(),
                "distance", request.distance(),
                "indexMode", request.indexMode().toJson()
        );
        Map<String, Object> metrics = Map.ofEntries(
                Map.entry("hitRate", hitRate),
                Map.entry("recallAtK", recallAtK),
                Map.entry("mrr", mrr),
                Map.entry("ndcgAtK", ndcgAtK),
                Map.entry("p50Ms", p50Ms),
                Map.entry("p95Ms", p95Ms),
                Map.entry("embedP50Ms", percentile(embeddingLatencies, 0.50)),
                Map.entry("embedP95Ms", percentile(embeddingLatencies, 0.95)),
                Map.entry("searchP50Ms", percentile(searchLatencies, 0.50)),
                Map.entry("searchP95Ms", percentile(searchLatencies, 0.95)),
                Map.entry("totalP50Ms", p50Ms),
                Map.entry("totalP95Ms", p95Ms)
        );
        EvaluationModels.SavedExperiment saved = repository.saveExperimentEvaluation(
                runId,
                request.topK(),
                request.mode(),
                request.distance(),
                request.indexMode(),
                hitRate,
                mrr,
                p50Ms,
                p95Ms,
                questionResults,
                config,
                metrics
        );

        return new EvaluationModels.RunResponse(
                saved.evaluationId(),
                saved.experimentId(),
                runId,
                request.topK(),
                questions.size(),
                recallAtK,
                mrr,
                ndcgAtK,
                (double) metrics.get("embedP50Ms"),
                (double) metrics.get("embedP95Ms"),
                (double) metrics.get("searchP50Ms"),
                (double) metrics.get("searchP95Ms"),
                p50Ms,
                p95Ms
        );
    }

    public List<EvaluationModels.ExperimentComparison> compareExperiments(List<UUID> experimentIds) {
        if (experimentIds == null || experimentIds.isEmpty()) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST, "Provide at least one experimentId"
            );
        }
        List<UUID> requestedIds = List.copyOf(new LinkedHashSet<>(experimentIds));
        if (requestedIds.size() > 100) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST, "Compare at most 100 experiments at a time"
            );
        }

        Map<UUID, EvaluationModels.ExperimentComparison> comparisonsById = new LinkedHashMap<>();
        repository.findExperimentComparisons(requestedIds).forEach(
                comparison -> comparisonsById.put(comparison.experimentId(), comparison)
        );
        List<UUID> missingIds = requestedIds.stream()
                .filter(id -> !comparisonsById.containsKey(id))
                .toList();
        if (!missingIds.isEmpty()) {
            throw new ResponseStatusException(
                    HttpStatus.NOT_FOUND, "Experiment not found: " + missingIds
            );
        }
        return requestedIds.stream().map(comparisonsById::get).toList();
    }

    private static boolean overlaps(
            EvaluationModels.Hit hit,
            EvaluationModels.EvalQuestion question) {
        return hit.startOffset() < question.goldEnd()
                && hit.endOffset() > question.goldStart();
    }

    private static double mean(List<Double> values) {
        return values.stream().mapToDouble(Double::doubleValue).average().orElse(0.0);
    }

    private static double percentile(List<Double> values, double percentile) {
        List<Double> sorted = values.stream().sorted().toList();
        if (sorted.size() == 1) {
            return sorted.get(0);
        }
        double position = percentile * (sorted.size() - 1);
        int lowerIndex = (int) Math.floor(position);
        int upperIndex = (int) Math.ceil(position);
        double fraction = position - lowerIndex;
        return sorted.get(lowerIndex)
                + fraction * (sorted.get(upperIndex) - sorted.get(lowerIndex));
    }

    private static double log2(int value) {
        return Math.log(value) / Math.log(2);
    }
}
