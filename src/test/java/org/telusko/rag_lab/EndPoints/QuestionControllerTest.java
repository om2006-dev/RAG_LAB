package org.telusko.rag_lab.EndPoints;

import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.validation.Validation;
import org.junit.jupiter.api.Test;
import org.telusko.rag_lab.model.EvaluationModels;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;

class QuestionControllerTest {
    private final ObjectMapper objectMapper = new ObjectMapper();

    @Test
    void acceptsQueryAsAnAliasForQuestion() throws Exception {
        var request = objectMapper.readValue(
                """
                {"runId":"6d302608-9a9b-4973-976e-16b97807a6c2","query":"What is the Severity 1 response time?","topK":5,"mode":"HYBRID","distance":"L2","indexMode":"exact"}
                """,
                QuestionController.AskRequest.class
        );

        assertEquals("What is the Severity 1 response time?", request.question());
        assertEquals(UUID.fromString("6d302608-9a9b-4973-976e-16b97807a6c2"), request.runId());
        assertEquals(5, request.topK());
        assertEquals(EvaluationModels.SearchMode.HYBRID, request.mode());
        assertEquals(EvaluationModels.Distance.L2, request.distance());
        assertEquals(EvaluationModels.IndexMode.EXACT, request.indexMode());
        assertNull(request.goldQuestionId());
    }

    @Test
    void acceptsOptionalGoldQuestionId() throws Exception {
        UUID goldQuestionId = UUID.randomUUID();
        var request = objectMapper.readValue(
                """
                {"runId":"6d302608-9a9b-4973-976e-16b97807a6c2","question":"Where is it?","goldQuestionId":"%s"}
                """.formatted(goldQuestionId),
                QuestionController.AskRequest.class
        );

        assertEquals(goldQuestionId, request.goldQuestionId());
    }

    @Test
    void continuesToAcceptQuestionProperty() throws Exception {
        var request = objectMapper.readValue(
                """
                {"runId":"6d302608-9a9b-4973-976e-16b97807a6c2","question":"What is the Severity 1 response time?"}
                """,
                QuestionController.AskRequest.class
        );

        assertEquals("What is the Severity 1 response time?", request.question());
        assertEquals(EvaluationModels.SearchMode.VECTOR, request.mode());
        assertEquals(EvaluationModels.Distance.COSINE, request.distance());
        assertEquals(EvaluationModels.IndexMode.HNSW, request.indexMode());
    }

    @Test
    void rejectsBlankQuestion() {
        try (var factory = Validation.buildDefaultValidatorFactory()) {
            var violations = factory.getValidator().validate(
                    new QuestionController.AskRequest(
                            UUID.randomUUID(),
                            "  ",
                            5,
                            EvaluationModels.SearchMode.VECTOR,
                            EvaluationModels.Distance.COSINE,
                            EvaluationModels.IndexMode.HNSW
                    )
            );

            assertFalse(violations.isEmpty());
        }
    }
}
