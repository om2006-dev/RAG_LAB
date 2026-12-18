package org.telusko.rag_lab.Services;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.telusko.rag_lab.chunking.ChunkStrategy;
import org.telusko.rag_lab.chunking.Chunker;
import org.telusko.rag_lab.config.OllamaEmbeddingClient;
import org.telusko.rag_lab.storage.DocumentRepository;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import java.util.UUID;

@Service
public class DocumentService {
    private final DocumentRepository repository;
    private final OllamaEmbeddingClient embeddings;
    private final String embeddingModel;

    public DocumentService(
            DocumentRepository repository,
            OllamaEmbeddingClient embeddings,
            @Value("${app.ollama.model}") String embeddingModel) {
        this.repository = repository;
        this.embeddings = embeddings;
        this.embeddingModel = embeddingModel;
    }

    @Transactional
    public IngestResult ingest(String name, String text, int chunkSize, int chunkOverlap) {
        return ingest(name, text, chunkSize, chunkOverlap, ChunkStrategy.FIXED);
    }

    @Transactional
    public IngestResult ingest(
            String name,
            String text,
            int chunkSize,
            int chunkOverlap,
            ChunkStrategy strategy) {
        strategy = strategy == null ? ChunkStrategy.FIXED : strategy;
        if (chunkSize <= 0 || chunkOverlap < 0 || chunkOverlap >= chunkSize) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Chunk overlap must be non-negative and smaller than chunk size"
            );
        }

        UUID documentId = repository.saveOrGetDocument(name, text);
        UUID existingRunId = repository.findRunId(
                documentId, chunkSize, chunkOverlap, embeddingModel, strategy
        );
        //if the run already exists, return the existing run id and the number of chunks saved
        if (existingRunId != null) {
            return new IngestResult(
                    documentId, existingRunId, repository.countChunks(existingRunId)
            );
        }

        var chunks = new Chunker(chunkSize, chunkOverlap, strategy).split(text);
        //create a new evaluation run and save the chunks in the evaluation_runs table
        UUID runId = repository.createRun(
                documentId, chunkSize, chunkOverlap, embeddingModel, "hnsw", strategy
        );
        
        for (int i = 0; i < chunks.size(); i++) {
            var chunk = chunks.get(i);
            var vector = embeddings.embed(chunk.text());
            repository.saveChunk(
                    runId,
                    i,
                    chunk.startOffset(),
                    chunk.endOffset(),
                    chunk.text(),
                    vector.toString()
            );
        }
        repository.updateRunChunkCount(runId, chunks.size());

        return new IngestResult(documentId, runId, chunks.size());
    }

    public record IngestResult(UUID documentId, UUID runId, int chunksSaved) {}
}
