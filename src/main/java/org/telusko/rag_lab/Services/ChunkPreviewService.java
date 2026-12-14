package org.telusko.rag_lab.Services;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;
import org.telusko.rag_lab.chunking.Chunker;
import org.telusko.rag_lab.chunking.TextChunk;

import java.util.List;

@Service
public class ChunkPreviewService {
    public List<TextChunk> preview(String text, int chunkSize, int overlap) {
        try {
            return new Chunker(chunkSize, overlap).split(text);
        } catch (IllegalArgumentException exception) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    exception.getMessage(),
                    exception
            );
        }
    }
}
