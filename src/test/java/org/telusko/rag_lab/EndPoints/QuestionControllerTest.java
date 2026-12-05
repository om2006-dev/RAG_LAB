package org.telusko.rag_lab.EndPoints;

import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.validation.Validation;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

class QuestionControllerTest {
    private final ObjectMapper objectMapper = new ObjectMapper();

    @Test
    void acceptsQueryAsAnAliasForQuestion() throws Exception {
        var request = objectMapper.readValue(
                """
                {"query":"What is the Severity 1 response time?"}
                """,
                QuestionController.AskRequest.class
        );

        assertEquals("What is the Severity 1 response time?", request.question());
    }

    @Test
    void continuesToAcceptQuestionProperty() throws Exception {
        var request = objectMapper.readValue(
                """
                {"question":"What is the Severity 1 response time?"}
                """,
                QuestionController.AskRequest.class
        );

        assertEquals("What is the Severity 1 response time?", request.question());
    }

    @Test
    void rejectsBlankQuestion() {
        try (var factory = Validation.buildDefaultValidatorFactory()) {
            var violations = factory.getValidator().validate(new QuestionController.AskRequest("  "));

            assertFalse(violations.isEmpty());
        }
    }
}
