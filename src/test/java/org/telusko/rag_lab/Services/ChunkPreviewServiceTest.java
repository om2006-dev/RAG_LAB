package org.telusko.rag_lab.Services;

import org.junit.jupiter.api.Test;
import org.telusko.rag_lab.chunking.ChunkStrategy;
import org.telusko.rag_lab.chunking.TextChunk;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class ChunkPreviewServiceTest {
    private final ChunkPreviewService service = new ChunkPreviewService();

    @Test
    void previewsChunksAndTheirSourceOffsets() {
        var chunks = service.preview("abcdefghij", 5, 1);

        assertEquals(3, chunks.size());
        assertEquals("abcde", chunks.get(0).text());
        assertEquals(0, chunks.get(0).startOffset());
        assertEquals(5, chunks.get(0).endOffset());
        assertEquals("efghi", chunks.get(1).text());
        assertEquals(4, chunks.get(1).startOffset());
        assertEquals(9, chunks.get(1).endOffset());
        assertEquals("ij", chunks.get(2).text());
        assertEquals(8, chunks.get(2).startOffset());
        assertEquals(10, chunks.get(2).endOffset());
    }

    @Test
    void reportsOffsetsForTrimmedChunkText() {
        var chunks = service.preview(" abcde ", 7, 0);

        assertEquals(1, chunks.size());
        assertEquals("abcde", chunks.get(0).text());
        assertEquals(1, chunks.get(0).startOffset());
        assertEquals(6, chunks.get(0).endOffset());
    }

    @Test
    void rejectsInvalidChunkSettings() {
        var error = assertThrows(
                ResponseStatusException.class,
                () -> service.preview("text", 4, 4)
        );

        assertEquals(HttpStatus.BAD_REQUEST, error.getStatusCode());
    }

    @Test
    void previewsSentenceChunksAndOffsets() {
        var chunks = service.preview(
                "One. Two. Three.",
                10,
                0,
                ChunkStrategy.SENTENCE
        );

        assertEquals(2, chunks.size());
        assertEquals("One. Two.", chunks.get(0).text());
        assertEquals(0, chunks.get(0).startOffset());
        assertEquals(9, chunks.get(0).endOffset());
        assertEquals("Three.", chunks.get(1).text());
        assertEquals(10, chunks.get(1).startOffset());
        assertEquals(16, chunks.get(1).endOffset());
    }

    @Test
    void previewsParagraphChunks() {
        var chunks = service.preview(
                "Alpha.\n\nBravo.",
                10,
                0,
                ChunkStrategy.PARAGRAPH
        );

        assertEquals(List.of("Alpha.", "Bravo."), chunks.stream().map(TextChunk::text).toList());
        assertEquals(0, chunks.get(0).startOffset());
        assertEquals(6, chunks.get(0).endOffset());
        assertEquals(8, chunks.get(1).startOffset());
        assertEquals(14, chunks.get(1).endOffset());
    }
}
