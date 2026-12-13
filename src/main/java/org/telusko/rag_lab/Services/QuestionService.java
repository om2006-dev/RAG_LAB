package org.telusko.rag_lab.Services;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;
import org.telusko.rag_lab.config.OllamaEmbeddingClient;
import org.telusko.rag_lab.model.EvaluationModels;
import org.telusko.rag_lab.storage.EvaluationRepository;

import java.util.UUID;

@Service
public class QuestionService {
    private final EvaluationRepository repository;
    private final OllamaEmbeddingClient embeddings;

    public QuestionService(
            EvaluationRepository repository,
            OllamaEmbeddingClient embeddings) {
        this.repository = repository;
        this.embeddings = embeddings;
    }

    public EvaluationModels.SearchResponse search(
            UUID runId,
            String query,
            int topK) {
        EvaluationRepository.RunInfo run = repository.findRun(runId);
        if (run == null) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Run not found");
        }
        String vector = embeddings.embed(query, run.embeddingModel()).toString();
        return new EvaluationModels.SearchResponse(
                runId,
                query,
                topK,
                repository.search(runId, vector, topK)
        );
    }
}
