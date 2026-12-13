package org.telusko.rag_lab.Services;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;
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
        var service = new EvaluationService(repository, embeddingClient());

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
    }

    private static EvaluationService service(EvaluationRepository repository) {
        return new EvaluationService(repository, embeddingClient());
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
        public List<EvaluationModels.Hit> search(UUID requestedRunId, String vector, int limit) {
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
        public UUID saveEvaluation(UUID requestedRunId, Object config, Object metrics) {
            savedRunId = requestedRunId;
            savedTopK = (int) ((java.util.Map<?, ?>) config).get("topK");
            return UUID.randomUUID();
        }
    }
}
