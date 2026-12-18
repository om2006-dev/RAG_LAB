package org.telusko.rag_lab.Services;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;
import org.telusko.rag_lab.chunking.ChunkStrategy;
import org.telusko.rag_lab.config.OllamaEmbeddingClient;
import org.telusko.rag_lab.model.EvaluationModels;
import org.telusko.rag_lab.storage.EvaluationRepository;

import java.util.UUID;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class EvaluationServiceTest {
    private static final UUID DOCUMENT_ID = UUID.randomUUID();

    @Test
    void savesQuestionWithGoldSpanInsideDocument() {
        var repository = new StubEvaluationRepository(120);
        var service = service(repository);

        var response = service.addQuestion(
                new EvaluationModels.AddQuestionRequest(
                        DOCUMENT_ID, "Where is the guide?", 10, 120
                )
        );

        assertEquals(repository.savedId, response.id());
        assertEquals(DOCUMENT_ID, repository.savedDocumentId);
        assertEquals("Where is the guide?", repository.savedQuestion);
        assertEquals(10, repository.savedGoldStart);
        assertEquals(120, repository.savedGoldEnd);
    }

    @Test
    void rejectsQuestionWhenDocumentDoesNotExist() {
        var service = service(new StubEvaluationRepository(null));

        var error = assertThrows(ResponseStatusException.class, () -> service.addQuestion(
                new EvaluationModels.AddQuestionRequest(
                        DOCUMENT_ID, "Question?", 0, 5
                )
        ));

        assertEquals(HttpStatus.NOT_FOUND, error.getStatusCode());
    }

    @Test
    void rejectsGoldSpanOutsideDocument() {
        var service = service(new StubEvaluationRepository(20));

        var error = assertThrows(ResponseStatusException.class, () -> service.addQuestion(
                new EvaluationModels.AddQuestionRequest(
                        DOCUMENT_ID, "Question?", 10, 21
                )
        ));

        assertEquals(HttpStatus.BAD_REQUEST, error.getStatusCode());
    }

    @Test
    void rejectsEmptyOrReversedGoldSpan() {
        var service = service(new StubEvaluationRepository(20));

        for (int[] span : new int[][]{{10, 10}, {15, 10}}) {
            var error = assertThrows(ResponseStatusException.class, () -> service.addQuestion(
                    new EvaluationModels.AddQuestionRequest(
                            DOCUMENT_ID, "Question?", span[0], span[1]
                    )
            ));

            assertEquals(HttpStatus.BAD_REQUEST, error.getStatusCode());
        }
    }

    @Test
    void evaluatesSearchResultsAgainstGoldSpanAndSavesMetrics() {
        UUID runId = UUID.randomUUID();
        var repository = new EvaluationStubRepository(runId);
        var service = service(repository);

        var result = service.evaluate(
                runId,
                new EvaluationModels.RunEvaluationRequest(2)
        );

        assertEquals(runId, result.runId());
        assertEquals(1, result.questionCount());
        assertEquals(1.0, result.recallAtK());
        assertEquals(0.5, result.mrr());
        assertEquals(1.0 / (Math.log(3) / Math.log(2)), result.ndcgAtK(), 1e-9);
        assertEquals(runId, repository.savedRunId);
        assertEquals(2, repository.savedTopK);
        assertEquals(repository.expectedExperimentId, result.experimentId());
        assertEquals(EvaluationModels.SearchMode.VECTOR, repository.savedMode);
        assertEquals(EvaluationModels.Distance.COSINE, repository.savedDistance);
        assertEquals(EvaluationModels.IndexMode.HNSW, repository.savedIndexMode);
        assertEquals(1.0, repository.savedHitRate);
        assertEquals(1, repository.savedQuestionResults.size());
        assertEquals(2, repository.savedQuestionResults.get(0).rankFound());
        assertEquals(true, repository.savedQuestionResults.get(0).hit());
    }

    @Test
    void evaluationUsesRequestedSearchSettingsAndKeywordSearchPath() {
        UUID runId = UUID.randomUUID();
        var repository = new EvaluationStubRepository(runId);
        var noEmbeddingClient = new OllamaEmbeddingClient("http://localhost", "test-model") {
            @Override
            public List<Float> embed(String text, String model) {
                throw new AssertionError("Keyword evaluation must not generate embeddings");
            }
        };
        var service = new EvaluationService(
                repository,
                new QuestionService(repository, noEmbeddingClient)
        );

        service.evaluate(
                runId,
                new EvaluationModels.RunEvaluationRequest(
                        2,
                        EvaluationModels.SearchMode.KEYWORD,
                        EvaluationModels.Distance.L2,
                        EvaluationModels.IndexMode.EXACT
                )
        );

        assertEquals(EvaluationModels.SearchMode.KEYWORD, repository.savedMode);
        assertEquals(EvaluationModels.Distance.L2, repository.savedDistance);
        assertEquals(EvaluationModels.IndexMode.EXACT, repository.savedIndexMode);
        assertEquals(2, repository.keywordSearchLimit);
    }

    @Test
    void comparesExperimentsInRequestedOrderAndRejectsUnknownIds() {
        UUID firstId = UUID.randomUUID();
        UUID secondId = UUID.randomUUID();
        var repository = new EvaluationStubRepository(UUID.randomUUID());
        repository.comparisons = List.of(
                new EvaluationModels.ExperimentComparison(
                        firstId, 500, 50, ChunkStrategy.FIXED,
                        EvaluationModels.SearchMode.VECTOR,
                        EvaluationModels.Distance.COSINE, 5, 0.8, 0.6, 12, 30
                ),
                new EvaluationModels.ExperimentComparison(
                        secondId, 800, 100, ChunkStrategy.SENTENCE,
                        EvaluationModels.SearchMode.KEYWORD,
                        EvaluationModels.Distance.L2, 10, 0.7, 0.5, 8, 20
                )
        );
        var service = service(repository);

        var results = service.compareExperiments(List.of(secondId, firstId));

        assertEquals(List.of(secondId, firstId),
                results.stream().map(EvaluationModels.ExperimentComparison::experimentId).toList());
        assertEquals(800, results.get(0).chunkSize());
        assertEquals(100, results.get(0).chunkOverlap());
        assertEquals(ChunkStrategy.SENTENCE, results.get(0).strategy());

        var error = assertThrows(org.springframework.web.server.ResponseStatusException.class,
                () -> service.compareExperiments(List.of(UUID.randomUUID())));
        assertEquals(HttpStatus.NOT_FOUND, error.getStatusCode());
    }

    private static EvaluationService service(EvaluationRepository repository) {
        return new EvaluationService(
                repository,
                new QuestionService(repository, embeddingClient())
        );
    }

    private static OllamaEmbeddingClient embeddingClient() {
        return new OllamaEmbeddingClient("http://localhost", "test-model") {
            @Override
            public List<Float> embed(String text) {
                return List.of(1.0f);
            }

            @Override
            public List<Float> embed(String text, String model) {
                return List.of(1.0f);
            }
        };
    }

    private static class StubEvaluationRepository extends EvaluationRepository {
        private final Integer documentLength;
        private final UUID savedId = UUID.randomUUID();
        private UUID savedDocumentId;
        private String savedQuestion;
        private int savedGoldStart;
        private int savedGoldEnd;

        private StubEvaluationRepository(Integer documentLength) {
            super(null, null, null);
            this.documentLength = documentLength;
        }

        @Override
        public Integer findDocumentLength(UUID documentId) {
            return documentLength;
        }

        @Override
        public UUID addQuestion(UUID documentId, String question, int goldStart, int goldEnd) {
            savedDocumentId = documentId;
            savedQuestion = question;
            savedGoldStart = goldStart;
            savedGoldEnd = goldEnd;
            return savedId;
        }
    }

    private static class EvaluationStubRepository extends EvaluationRepository {
        private final UUID runId;
        private UUID savedRunId;
        private int savedTopK;
        private EvaluationModels.SearchMode savedMode;
        private EvaluationModels.Distance savedDistance;
        private EvaluationModels.IndexMode savedIndexMode;
        private double savedHitRate;
        private int keywordSearchLimit;
        private List<EvaluationModels.QuestionEvaluationResult> savedQuestionResults;
        private final UUID expectedExperimentId = UUID.randomUUID();
        private List<EvaluationModels.ExperimentComparison> comparisons = List.of();

        private EvaluationStubRepository(UUID runId) {
            super(null, null, null);
            this.runId = runId;
        }

        @Override
        public RunInfo findRun(UUID requestedRunId) {
            return runId.equals(requestedRunId) ? new RunInfo(DOCUMENT_ID, "test-model") : null;
        }

        @Override
        public List<EvaluationModels.EvalQuestion> findQuestions(UUID documentId) {
            return List.of(new EvaluationModels.EvalQuestion(
                    UUID.randomUUID(), documentId, "Question?", 5, 10
            ));
        }

        @Override
        public List<EvaluationModels.Hit> search(
                UUID requestedRunId,
                String vector,
                int limit,
                EvaluationModels.Distance distance,
                EvaluationModels.IndexMode indexMode) {
            return List.of(
                    new EvaluationModels.Hit(0, "irrelevant", 0, 5, 0.1),
                    new EvaluationModels.Hit(1, "relevant", 5, 10, 0.2)
            );
        }

        @Override
        public List<EvaluationModels.Hit> keywordSearch(UUID requestedRunId, String query, int limit) {
            keywordSearchLimit = limit;
            return List.of(
                    new EvaluationModels.Hit(0, "irrelevant", 0, 5, 0.1),
                    new EvaluationModels.Hit(1, "relevant", 5, 10, 0.2)
            );
        }

        @Override
        public int countRelevantChunks(UUID requestedRunId, EvaluationModels.EvalQuestion question) {
            return 1;
        }

        @Override
        public EvaluationModels.SavedExperiment saveExperimentEvaluation(
                UUID requestedRunId,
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
            savedRunId = requestedRunId;
            savedTopK = topK;
            savedMode = mode;
            savedDistance = distance;
            savedIndexMode = indexMode;
            savedHitRate = hitRate;
            savedQuestionResults = questionResults;
            return new EvaluationModels.SavedExperiment(expectedExperimentId, UUID.randomUUID());
        }

        @Override
        public List<EvaluationModels.ExperimentComparison> findExperimentComparisons(List<UUID> ids) {
            return comparisons.stream()
                    .filter(comparison -> ids.contains(comparison.experimentId()))
                    .toList();
        }
    }
}
