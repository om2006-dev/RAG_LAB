package org.telusko.rag_lab.search;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import org.telusko.rag_lab.evaluation.EvaluationModels;

import java.util.List;

@Repository
public class PostgresVectorSearch implements VectorSearch {
    private final JdbcTemplate jdbc;

    public PostgresVectorSearch(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public List<EvaluationModels.Hit> search(String documentName, String vectorLiteral, int limit) {
        return jdbc.query("""
            SELECT start_offset, end_offset, embedding <=> ?::vector AS distance
            FROM document_chunks
            WHERE document_name = ?
            ORDER BY embedding <=> ?::vector
            LIMIT ?
            """,
                (rs, rowNum) -> new EvaluationModels.Hit(
                        rs.getInt("start_offset"),
                        rs.getInt("end_offset"),
                        rs.getDouble("distance")
                ),
                vectorLiteral, documentName, vectorLiteral, limit
        );
    }
}
