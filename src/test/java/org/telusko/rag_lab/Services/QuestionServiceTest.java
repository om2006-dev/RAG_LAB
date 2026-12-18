package org.telusko.rag_lab.Services;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;
import org.telusko.rag_lab.config.OllamaEmbeddingClient;
import org.telusko.rag_lab.model.EvaluationModels;
import org.telusko.rag_lab.storage.EvaluationRepository;

import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

class QuestionServiceTest {
    private static final UUID RUN_ID = UUID.randomUUID();
    private static final UUID DOCUMENT_ID = UUID.randomUUID();

    @Test
    void acceptsExactModeForVectorSearch() {
        var repository = new StubEvaluationRepository();
        var service = new QuestionService(repository, embeddingClient());

        var response = service.search(
                RUN_ID,
                "A question",
                5,
                EvaluationModels.SearchMode.VECTOR,
                EvaluationModels.Distance.COSINE,
                EvaluationModels.IndexMode.EXACT
        );

        assertEquals(RUN_ID, response.runId());
        assertEquals(EvaluationModels.IndexMode.EXACT, repository.indexMode);
    }

    @Test
    void keywordModeUsesKeywordSearchWithoutEmbedding() {
        var repository = new StubEvaluationRepository();
        var embeddings = new OllamaEmbeddingClient("http://localhost", "test-model") {
            @Override
            public List<Float> embed(String text, String model) {
                throw new AssertionError("Keyword search must not generate embeddings");
            }
        };
        var service = new QuestionService(repository, embeddings);

        var response = service.search(
                RUN_ID,
                "A question",
                3,
                EvaluationModels.SearchMode.KEYWORD,
                EvaluationModels.Distance.L2,
                EvaluationModels.IndexMode.EXACT
        );

        assertEquals(RUN_ID, response.runId());
        assertEquals("A question", repository.keywordQuery);
        assertEquals(3, repository.keywordLimit);
        assertEquals(1, response.matches().size());
        assertNull(repository.indexMode);
        assertNull(response.matches().get(0).overlapsGoldSpan());
    }

    @Test
    void hybridModeFusesTopTwentyResultsAndReturnsTopK() {
        var repository = new StubEvaluationRepository();
        repository.vectorHits = List.of(
                hit(1, "vector first"),
                hit(2, "shared chunk")
        );
        repository.keywordHits = List.of(
                hit(2, "shared chunk"),
                hit(3, "keyword second")
        );
        var service = new QuestionService(repository, embeddingClient());

        var response = service.search(
                RUN_ID,
                "A question",
                2,
                EvaluationModels.SearchMode.HYBRID,
                EvaluationModels.Distance.COSINE,
                EvaluationModels.IndexMode.HNSW
        );

        assertEquals(20, repository.vectorLimit);
        assertEquals(20, repository.keywordLimit);
        assertEquals(2, response.matches().size());
        assertEquals(2, response.matches().get(0).chunkNumber());
        assertEquals(0.2, response.matches().get(0).distance());
        assertEquals(1, response.matches().get(1).chunkNumber());
        assertEquals(0.1, response.matches().get(1).distance());
    }

    @Test
    void marksRetrievedChunksThatOverlapRequestedGoldSpan() {
        UUID goldQuestionId = UUID.randomUUID();
        var repository = new StubEvaluationRepository();
        repository.goldQuestionId = goldQuestionId;
        repository.goldQuestion = new EvaluationModels.EvalQuestion(
                goldQuestionId, DOCUMENT_ID, "A question", 10, 20
        );
        repository.vectorHits = List.of(
                new EvaluationModels.Hit(0, "outside", 0, 8, 0.1),
                new EvaluationModels.Hit(1, "overlap", 15, 25, 0.2)
        );
        var service = new QuestionService(repository, embeddingClient());

        var response = service.search(
                RUN_ID,
                "A question",
                2,
                EvaluationModels.SearchMode.VECTOR,
                EvaluationModels.Distance.COSINE,
                EvaluationModels.IndexMode.HNSW,
                goldQuestionId
        );

        assertEquals(0, response.matches().get(0).startOffset());
        assertEquals(8, response.matches().get(0).endOffset());
        assertEquals(false, response.matches().get(0).overlapsGoldSpan());
        assertEquals(15, response.matches().get(1).startOffset());
        assertEquals(25, response.matches().get(1).endOffset());
        assertEquals(true, response.matches().get(1).overlapsGoldSpan());
    }

    @Test
    void rejectsGoldQuestionThatDoesNotBelongToRunDocument() {
        var service = new QuestionService(new StubEvaluationRepository(), embeddingClient());

        var error = assertThrows(
                ResponseStatusException.class,
                () -> service.search(
                        RUN_ID,
                        "A question",
                        2,
                        EvaluationModels.SearchMode.VECTOR,
                        EvaluationModels.Distance.COSINE,
                        EvaluationModels.IndexMode.HNSW,
                        UUID.randomUUID()
                )
        );

        assertEquals(HttpStatus.NOT_FOUND, error.getStatusCode());
    }

    private static EvaluationModels.Hit hit(int chunkNumber, String content) {
        return new EvaluationModels.Hit(
                chunkNumber, content, chunkNumber, chunkNumber + 1, chunkNumber / 10.0
        );
    }

    private static OllamaEmbeddingClient embeddingClient() {
        return new OllamaEmbeddingClient("http://localhost", "test-model") {
            @Override
            public List<Float> embed(String text, String model) {
                return List.of(1.0f);
            }
        };
    }

    private static class StubEvaluationRepository extends EvaluationRepository {
        private EvaluationModels.IndexMode indexMode;
        private String keywordQuery;
        private int keywordLimit;
        private int vectorLimit;
        private UUID goldQuestionId;
        private EvaluationModels.EvalQuestion goldQuestion;
        private List<EvaluationModels.Hit> vectorHits = List.of();
        private List<EvaluationModels.Hit> keywordHits = List.of(
                new EvaluationModels.Hit(0, "A match", 0, 7, 0.25)
        );

        private StubEvaluationRepository() {
            super(null, null, null);
        }

        @Override
        public RunInfo findRun(UUID runId) {
            return RUN_ID.equals(runId) ? new RunInfo(DOCUMENT_ID, "test-model") : null;
        }

        @Override
        public EvaluationModels.EvalQuestion findQuestion(UUID documentId, UUID questionId) {
            return questionId.equals(goldQuestionId) ? goldQuestion : null;
        }

        @Override
        public List<EvaluationModels.Hit> search(
                UUID runId,
                String vector,
                int limit,
                EvaluationModels.Distance distance,
                EvaluationModels.IndexMode indexMode) {
            this.indexMode = indexMode;
            this.vectorLimit = limit;
            return vectorHits;
        }

        @Override
        public List<EvaluationModels.Hit> keywordSearch(UUID runId, String query, int limit) {
            this.keywordQuery = query;
            this.keywordLimit = limit;
            return keywordHits;
        }
    }
}
