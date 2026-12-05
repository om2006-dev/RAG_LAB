package org.telusko.rag_lab.Services;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;
import org.telusko.rag_lab.evaluation.EvaluationModels;
import org.telusko.rag_lab.storage.EvaluationRepository;

import java.util.List;

@Service
public class EvaluationService {
    private final EvaluationRepository repository;

    public EvaluationService(EvaluationRepository repository) {
        this.repository = repository;
    }

    public EvaluationModels.AddQuestionResponse addQuestion(
            EvaluationModels.AddQuestionRequest request) {
        if (request.goldEnd() <= request.goldStart()) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "goldEnd must be greater than goldStart"
            );
        }

        Integer documentEndOffset = repository.findDocumentEndOffset(request.documentName());
        if (documentEndOffset == null) {
            throw new ResponseStatusException(
                    HttpStatus.NOT_FOUND,
                    "Document has not been ingested"
            );
        }
        if (request.goldEnd() > documentEndOffset) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Gold span extends beyond the ingested document"
            );
        }

        return new EvaluationModels.AddQuestionResponse(
                repository.addQuestion(
                        request.documentName(),
                        request.question(),
                        request.goldStart(),
                        request.goldEnd()
                )
        );
    }

    public List<EvaluationModels.EvalQuestion> getQuestions(String documentName) {
        return repository.findQuestions(documentName);
    }
}
