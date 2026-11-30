package org.telusko.rag_lab.Services;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;
import org.telusko.rag_lab.evaluation.EvaluationModels;
import org.telusko.rag_lab.storage.EvaluationRepository;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class EvaluationServiceTest {
    @Test
    void savesQuestionWithGoldSpanInsideIngestedDocument() {
        var repository = new StubEvaluationRepository(120);
        var service = new EvaluationService(repository);

        var response = service.addQuestion(
                new EvaluationModels.AddQuestionRequest("guide.txt", "Where is the guide?", 10, 120)
        );

        assertEquals(repository.savedId, response.id());
        assertEquals("guide.txt", repository.savedDocumentName);
        assertEquals("Where is the guide?", repository.savedQuestion);
        assertEquals(10, repository.savedGoldStart);
        assertEquals(120, repository.savedGoldEnd);
    }

    @Test
    void rejectsQuestionWhenDocumentHasNotBeenIngested() {
        var service = new EvaluationService(new StubEvaluationRepository(null));

        var error = assertThrows(ResponseStatusException.class, () -> service.addQuestion(
                new EvaluationModels.AddQuestionRequest("missing.txt", "Question?", 0, 5)
        ));

        assertEquals(HttpStatus.NOT_FOUND, error.getStatusCode());
    }

    @Test
    void rejectsGoldSpanOutsideIngestedDocument() {
        var service = new EvaluationService(new StubEvaluationRepository(20));

        var error = assertThrows(ResponseStatusException.class, () -> service.addQuestion(
                new EvaluationModels.AddQuestionRequest("guide.txt", "Question?", 10, 21)
        ));

        assertEquals(HttpStatus.BAD_REQUEST, error.getStatusCode());
    }

    @Test
    void rejectsEmptyOrReversedGoldSpan() {
        var service = new EvaluationService(new StubEvaluationRepository(20));

        for (int[] span : new int[][]{{10, 10}, {15, 10}}) {
            var error = assertThrows(ResponseStatusException.class, () -> service.addQuestion(
                    new EvaluationModels.AddQuestionRequest("guide.txt", "Question?", span[0], span[1])
            ));

            assertEquals(HttpStatus.BAD_REQUEST, error.getStatusCode());
        }
    }

    private static class StubEvaluationRepository extends EvaluationRepository {
        private final Integer documentEndOffset;
        private final UUID savedId = UUID.randomUUID();
        private String savedDocumentName;
        private String savedQuestion;
        private int savedGoldStart;
        private int savedGoldEnd;

        private StubEvaluationRepository(Integer documentEndOffset) {
            super(null, null, null);
            this.documentEndOffset = documentEndOffset;
        }

        @Override
        public Integer findDocumentEndOffset(String documentName) {
            return documentEndOffset;
        }

        @Override
        public UUID addQuestion(String documentName, String question, int goldStart, int goldEnd) {
            savedDocumentName = documentName;
            savedQuestion = question;
            savedGoldStart = goldStart;
            savedGoldEnd = goldEnd;
            return savedId;
        }
    }
}
