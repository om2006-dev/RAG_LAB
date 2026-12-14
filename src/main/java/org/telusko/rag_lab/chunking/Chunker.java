package org.telusko.rag_lab.chunking;

import java.util.ArrayList;
import java.util.List;

public class Chunker {
    private final int chunkSize;
    private final int overlap;

    public Chunker(int chunkSize, int overlap) {
        if (chunkSize <= 0 || overlap < 0 || overlap >= chunkSize) {
            throw new IllegalArgumentException(
                    "Chunk size must be positive and overlap must be non-negative and smaller than chunk size"
            );
        }
        this.chunkSize = chunkSize;
        this.overlap = overlap;
    }

    public List<TextChunk> split(String text) {
        List<TextChunk> chunks = new ArrayList<>();
        int start = 0;

        while (start < text.length()) {
            int end = Math.min(start + chunkSize, text.length());
            int contentStart = start;
            int contentEnd = end;
            while (contentStart < contentEnd && Character.isWhitespace(text.charAt(contentStart))) {
                contentStart++;
            }
            while (contentEnd > contentStart && Character.isWhitespace(text.charAt(contentEnd - 1))) {
                contentEnd--;
            }

            if (contentStart < contentEnd) {
                chunks.add(new TextChunk(
                        text.substring(contentStart, contentEnd),
                        contentStart,
                        contentEnd
                ));
            }
            if (end == text.length()) break;
            start = end - overlap;
        }
        return chunks;
    }
}
