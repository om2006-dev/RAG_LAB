package org.telusko.rag_lab.EndPoints;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.telusko.rag_lab.Services.ChunkPreviewService;
import org.telusko.rag_lab.chunking.ChunkStrategy;
import org.telusko.rag_lab.chunking.TextChunk;

import java.util.List;

@RestController
@RequestMapping("/api/chunks")
public class ChunkController {
    private final ChunkPreviewService service;

    public ChunkController(ChunkPreviewService service) {
        this.service = service;
    }

    @PostMapping("/preview")
    public List<TextChunk> preview(@Valid @RequestBody PreviewRequest request) {
        return service.preview(
                request.text(), request.chunkSize(), request.overlap(), request.strategy()
        );
    }

    public record PreviewRequest(
            @NotBlank String text,
            @Min(1) int chunkSize,
            @Min(0) int overlap,
            ChunkStrategy strategy) {
        public PreviewRequest {
            strategy = strategy == null ? ChunkStrategy.FIXED : strategy;
        }
    }
}
