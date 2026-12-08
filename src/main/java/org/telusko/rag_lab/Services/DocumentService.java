package org.telusko.rag_lab.Services;

import java.util.UUID;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.telusko.rag_lab.chunking.Chunker;
import org.telusko.rag_lab.chunking.TextChunk;
import org.telusko.rag_lab.config.OllamaEmbeddingClient;

@Service
public class DocumentService {
    private final JdbcTemplate jdbc;
    private final Chunker chunker;
    private final OllamaEmbeddingClient embeddings;

    public DocumentService(
            JdbcTemplate jdbc,
            Chunker chunker,
            OllamaEmbeddingClient embeddings) {
        this.jdbc = jdbc;
        this.chunker = chunker;
        this.embeddings = embeddings;
    }

    @Transactional
    public IngestResult ingest(String name, String text,int chunkSize,int chunkOverlap) 
        {
            var chunks = new Chunker(chunkSize,chunkOverlap).split(text);

            UUID documentId = UUID.randomUUID();
              jdbc.update("""
                INSERT INTO documents
                    (id, document_name,content)
                    VALUES (?, ?, ?)
                """,
                    documentId,
                    name,
                    text    
            );
            UUID runId = UUID.randomUUID();
               jdbc.update("""
                INSERT INTO evaluation_runs
            (id,document_id,chunk_size, chunk_overlap, embedding_model,index_type))
            values(?, ?, ?, ?, ?, ?)
                """,
                    runId,
                    documentId,
                    512,
                    64,
                    "nomic-embed-text",
                    "hnsw"
            );

               for (int i = 0; i < chunks.size(); i++) {
            var chunk = chunks.get(i);
            var vector = embeddings.embed(chunk.text());

            jdbc.update("""
                INSERT INTO chunks
                    (id, run_id, chunk_number, start_offset, end_offset,
                     content, embedding)
                VALUES (?, ?, ?, ?, ?, ?, ?::vector)
                """,
                UUID.randomUUID(),
                runId,
                i,
                chunk.startOffset(),
                chunk.endOffset(),
                chunk.text(),
                toVectorLiteral(vector)
            );
        }

           
     return new IngestResult(documentId, runId, chunks.size());
    }

    private static String toVectorLiteral(java.util.List<Float> vector) {
        return vector.toString();
    }

    public record IngestResult(UUID documentId, UUID runId, int chunksSaved) {}
}