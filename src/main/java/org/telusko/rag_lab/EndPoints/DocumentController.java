package org.telusko.rag_lab.EndPoints;

import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.telusko.rag_lab.Services.DocumentService;
import org.telusko.rag_lab.chunking.ChunkStrategy;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import java.util.UUID;

@RestController
@RequestMapping("/api/documents")
public class DocumentController {
    private final DocumentService service;

    public DocumentController(DocumentService service) {
        this.service = service;
    }

    @PostMapping
    public IngestResponse ingest(@Valid @RequestBody IngestRequest request) {
    var result = service.ingest(
            request.name(),
            request.text(),
            request.chunkSize(),
            request.chunkOverlap(),
            request.strategy()
    );

    return new IngestResponse(
            result.documentId(),
            result.runId(),
            result.chunksSaved()
    );
}

public record IngestRequest(
        @NotBlank String name,
        @NotBlank String text,
        @Min(1) int chunkSize,
        @Min(0) int chunkOverlap,
        ChunkStrategy strategy) {
    public IngestRequest {
        strategy = strategy == null ? ChunkStrategy.FIXED : strategy;
    }
}

public record IngestResponse(UUID documentId, UUID runId, int chunksSaved) {}
}
