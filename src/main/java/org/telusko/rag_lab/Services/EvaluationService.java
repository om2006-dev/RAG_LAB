package org.telusko.rag_lab.Services;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;
import org.telusko.rag_lab.config.OllamaEmbeddingClient;
import org.telusko.rag_lab.model.EvaluationModels;
import org.telusko.rag_lab.storage.EvaluationRepository;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@Service
public class EvaluationService {
    private final EvaluationRepository repository;
    private final OllamaEmbeddingClient embeddings;

    public EvaluationService(
            EvaluationRepository repository,
            OllamaEmbeddingClient embeddings) {
        this.repository = repository;
        this.embeddings = embeddings;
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

        for (EvaluationModels.EvalQuestion question : questions) {
            long totalStart = System.nanoTime();
            long embedStart = System.nanoTime();
            String vector = embeddings.embed(question.question(), run.embeddingModel()).toString();
            embeddingLatencies.add(elapsedMillis(embedStart));

            long searchStart = System.nanoTime();
            List<EvaluationModels.Hit> hits = repository.search(runId, vector, request.topK());
            searchLatencies.add(elapsedMillis(searchStart));
            totalLatencies.add(elapsedMillis(totalStart));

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
            int idealRelevantCount = Math.min(relevantCount, request.topK());
            double idcg = 0.0;
            for (int i = 0; i < idealRelevantCount; i++) {
                idcg += 1.0 / log2(i + 2);
            }
            ndcgs.add(idcg == 0.0 ? 0.0 : dcg / idcg);
        }

        double recallAtK = mean(recalls);
        double mrr = mean(reciprocalRanks);
        double ndcgAtK = mean(ndcgs);
        Map<String, Object> metrics = Map.of(
                "recallAtK", recallAtK,
                "mrr", mrr,
                "ndcgAtK", ndcgAtK,
                "embedP50Ms", percentile(embeddingLatencies, 0.50),
                "embedP95Ms", percentile(embeddingLatencies, 0.95),
                "searchP50Ms", percentile(searchLatencies, 0.50),
                "searchP95Ms", percentile(searchLatencies, 0.95),
                "totalP50Ms", percentile(totalLatencies, 0.50),
                "totalP95Ms", percentile(totalLatencies, 0.95)
        );
        UUID evaluationId = repository.saveEvaluation(
                runId, Map.of("topK", request.topK()), metrics
        );

        return new EvaluationModels.RunResponse(
                evaluationId,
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
                (double) metrics.get("totalP50Ms"),
                (double) metrics.get("totalP95Ms")
        );
    }

    private static boolean overlaps(
            EvaluationModels.Hit hit,
            EvaluationModels.EvalQuestion question) {
        return hit.startOffset() < question.goldEnd()
                && hit.endOffset() > question.goldStart();
    }

    private static double elapsedMillis(long startNanos) {
        return (System.nanoTime() - startNanos) / 1_000_000.0;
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
