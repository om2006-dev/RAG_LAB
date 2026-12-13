package org.telusko.rag_lab.search;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import org.telusko.rag_lab.model.EvaluationModels;

import java.util.List;
import java.util.UUID;

@Repository
public class PostgresVectorSearch implements VectorSearch {
    private final JdbcTemplate jdbc;

    public PostgresVectorSearch(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public List<EvaluationModels.Hit> search(UUID runId, String vectorLiteral, int limit) {
        return jdbc.query("""
            SELECT chunk_number, content, start_offset, end_offset,
                   embedding <=> ?::vector AS distance
            FROM chunks
            WHERE run_id = ?
            ORDER BY embedding <=> ?::vector
            LIMIT ?
            """,
                (rs, rowNum) -> new EvaluationModels.Hit(
                        rs.getInt("chunk_number"),
                        rs.getString("content"),
                        rs.getInt("start_offset"),
                        rs.getInt("end_offset"),
                        rs.getDouble("distance")
                ),
                vectorLiteral, runId, vectorLiteral, limit
        );
    }
}
