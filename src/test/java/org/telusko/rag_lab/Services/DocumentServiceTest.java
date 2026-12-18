package org.telusko.rag_lab.Services;

import org.junit.jupiter.api.Test;
import org.telusko.rag_lab.chunking.ChunkStrategy;
import org.telusko.rag_lab.config.OllamaEmbeddingClient;
import org.telusko.rag_lab.storage.DocumentRepository;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;

class DocumentServiceTest {
    @Test
    void reusesSavedRunForSameDocumentAndChunkConfiguration() {
        UUID documentId = UUID.randomUUID();
        UUID runId = UUID.randomUUID();
        var repository = new StubDocumentRepository(documentId, runId);
        var embeddings = new CountingEmbeddingClient();
        var service = new DocumentService(repository, embeddings, "test-model");

        var result = service.ingest("guide.txt", "document text", 5, 1);

        assertEquals(documentId, result.documentId());
        assertEquals(runId, result.runId());
        assertEquals(3, result.chunksSaved());
        assertEquals(0, embeddings.calls);
        assertEquals(0, repository.savedChunks);
        assertEquals(ChunkStrategy.FIXED, repository.searchedStrategy);
    }

    @Test
    void savesEveryChunkUnderTheNewRunId() {
        UUID documentId = UUID.randomUUID();
        var repository = new StubDocumentRepository(documentId, null);
        var embeddings = new CountingEmbeddingClient();
        var service = new DocumentService(repository, embeddings, "test-model");

        var result = service.ingest("guide.txt", "abcdefghij", 5, 1);

        assertEquals(documentId, result.documentId());
        assertEquals(repository.createdRunId, result.runId());
        assertEquals(3, result.chunksSaved());
        assertEquals(3, embeddings.calls);
        assertEquals(3, repository.savedChunks);
        assertEquals(3, repository.recordedChunkCount);
        assertEquals(repository.createdRunId, repository.savedChunkRunIds.get(0));
        assertEquals(repository.createdRunId, repository.savedChunkRunIds.get(1));
        assertEquals(repository.createdRunId, repository.savedChunkRunIds.get(2));
    }

    @Test
    void persistsSentenceStrategyAndDoesNotReuseFixedStrategyRun() {
        UUID documentId = UUID.randomUUID();
        var repository = new StubDocumentRepository(documentId, null);
        var service = new DocumentService(repository, new CountingEmbeddingClient(), "test-model");

        service.ingest("guide.txt", "One. Two. Three.", 10, 0, ChunkStrategy.SENTENCE);

        assertEquals(ChunkStrategy.SENTENCE, repository.searchedStrategy);
        assertEquals(ChunkStrategy.SENTENCE, repository.createdStrategy);
        assertEquals(2, repository.savedChunks);
    }

    private static class StubDocumentRepository extends DocumentRepository {
        private final UUID documentId;
        private final UUID existingRunId;
        private final UUID createdRunId = UUID.randomUUID();
        private final List<UUID> savedChunkRunIds = new ArrayList<>();
        private int savedChunks;
        private int recordedChunkCount;
        private ChunkStrategy searchedStrategy;
        private ChunkStrategy createdStrategy;

        private StubDocumentRepository(UUID documentId, UUID existingRunId) {
            super(null);
            this.documentId = documentId;
            this.existingRunId = existingRunId;
        }

        @Override
        public UUID saveOrGetDocument(String name, String content) {
            return documentId;
        }

        @Override
        public UUID findRunId(
                UUID requestedDocumentId,
                int chunkSize,
                int overlap,
                String model,
                ChunkStrategy strategy) {
            searchedStrategy = strategy;
            return existingRunId;
        }

        @Override
        public UUID createRun(
                UUID requestedDocumentId,
                int chunkSize,
                int overlap,
                String model,
                String indexType,
                ChunkStrategy strategy) {
            createdStrategy = strategy;
            return createdRunId;
        }

        @Override
        public void saveChunk(
                UUID runId,
                int chunkNumber,
                int startOffset,
                int endOffset,
                String content,
                String embedding) {
            savedChunks++;
            savedChunkRunIds.add(runId);
        }

        @Override
        public int countChunks(UUID runId) {
            return 3;
        }

        @Override
        public void updateRunChunkCount(UUID runId, int chunkCount) {
            recordedChunkCount = chunkCount;
        }
    }

    private static class CountingEmbeddingClient extends OllamaEmbeddingClient {
        private int calls;

        private CountingEmbeddingClient() {
            super("http://localhost", "test-model");
        }

        @Override
        public List<Float> embed(String text) {
            calls++;
            return List.of(1.0f);
        }

        @Override
        public List<Float> embed(String text, String model) {
            calls++;
            return List.of(1.0f);
        }
    }
}
