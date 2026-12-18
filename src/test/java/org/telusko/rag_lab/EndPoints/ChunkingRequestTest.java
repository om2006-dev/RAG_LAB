package org.telusko.rag_lab.EndPoints;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.telusko.rag_lab.chunking.ChunkStrategy;

import static org.junit.jupiter.api.Assertions.assertEquals;

class ChunkingRequestTest {
    private final ObjectMapper objectMapper = new ObjectMapper();

    @Test
    void ingestionDefaultsToFixedStrategyAndAcceptsSentenceStrategy() throws Exception {
        var defaultRequest = objectMapper.readValue(
                """
                {"name":"guide.txt","text":"One. Two.","chunkSize":20,"chunkOverlap":0}
                """,
                DocumentController.IngestRequest.class
        );
        var sentenceRequest = objectMapper.readValue(
                """
                {"name":"guide.txt","text":"One. Two.","chunkSize":20,"chunkOverlap":0,"strategy":"sentence"}
                """,
                DocumentController.IngestRequest.class
        );

        assertEquals(ChunkStrategy.FIXED, defaultRequest.strategy());
        assertEquals(ChunkStrategy.SENTENCE, sentenceRequest.strategy());
    }

    @Test
    void previewAcceptsParagraphStrategy() throws Exception {
        var request = objectMapper.readValue(
                """
                {"text":"First.\\n\\nSecond.","chunkSize":20,"overlap":0,"strategy":"paragraph"}
                """,
                ChunkController.PreviewRequest.class
        );

        assertEquals(ChunkStrategy.PARAGRAPH, request.strategy());
    }
}
