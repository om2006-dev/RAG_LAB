package org.telusko.rag_lab.EndPoints;

import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.telusko.rag_lab.Services.EvaluationService;
import org.telusko.rag_lab.evaluation.EvaluationModels;

import java.util.List;

@RestController
@RequestMapping("/api/evaluations")
public class EvaluationController {
    private final EvaluationService service;

    public EvaluationController(EvaluationService service) {
        this.service = service;
    }

    @PostMapping("/questions")
    @ResponseStatus(HttpStatus.CREATED)
    public EvaluationModels.AddQuestionResponse addQuestion(
            @Valid @RequestBody EvaluationModels.AddQuestionRequest request) {
        return service.addQuestion(request);
    }

    @GetMapping("/datasets/{documentName}/questions")
    public List<EvaluationModels.EvalQuestion> getQuestions(
            @PathVariable String documentName) {
        return service.getQuestions(documentName);
    }
}
