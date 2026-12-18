package org.telusko.rag_lab.EndPoints;

import com.fasterxml.jackson.annotation.JsonAlias;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.telusko.rag_lab.Services.QuestionService;
import org.telusko.rag_lab.model.EvaluationModels;
import org.telusko.rag_lab.model.EvaluationModels.Distance;
import org.telusko.rag_lab.model.EvaluationModels.IndexMode;
import org.telusko.rag_lab.model.EvaluationModels.SearchMode;

import java.util.UUID;


@RestController
@RequestMapping("/api/questions")
public class QuestionController {
    private final QuestionService service;
    private final int defaultTopK;

    public QuestionController(
            QuestionService service,
            @Value("${app.top-k}") int defaultTopK) {
        this.service = service;
        this.defaultTopK = defaultTopK;
    }

    @PostMapping
    public EvaluationModels.SearchResponse ask(@Valid @RequestBody AskRequest request) {
        int topK = request.topK() == null ? defaultTopK : request.topK();
        return service.search(
                request.runId(),
                request.question(),
                topK,
                request.mode(),
                request.distance(),
                request.indexMode(),
                request.goldQuestionId()
        );
    }

    public record AskRequest(
            @NotNull UUID runId,
            @JsonAlias("query") @NotBlank String question,
            @Min(1) Integer topK,
            SearchMode mode,
            Distance distance,
            IndexMode indexMode,
            UUID goldQuestionId) {
        public AskRequest {
            mode = mode == null ? SearchMode.VECTOR : mode;
            distance = distance == null ? Distance.COSINE : distance;
            indexMode = indexMode == null ? IndexMode.HNSW : indexMode;
        }

        public AskRequest(
                UUID runId,
                String question,
                Integer topK,
                SearchMode mode,
                Distance distance,
                IndexMode indexMode) {
            this(runId, question, topK, mode, distance, indexMode, null);
        }
    }
}
