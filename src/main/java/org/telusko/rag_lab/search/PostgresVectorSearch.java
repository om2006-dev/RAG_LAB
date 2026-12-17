package org.telusko.rag_lab.search;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;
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
    @Transactional
    public List<EvaluationModels.Hit> search(
            UUID runId,
            String vectorLiteral,
            int limit,
            EvaluationModels.Distance distance,
            EvaluationModels.IndexMode indexMode) {
        String operator = switch (distance) {
            case COSINE -> "<=>";
            case L2 -> "<->";
        };

        if (indexMode == EvaluationModels.IndexMode.EXACT) {
            jdbc.execute("SET LOCAL enable_indexscan = off");
        }

        return jdbc.query("""
            SELECT chunk_number, content, start_offset, end_offset,
                   embedding %s ?::vector AS distance
            FROM chunks
            WHERE run_id = ?
            ORDER BY embedding %s ?::vector
            LIMIT ?
            """.formatted(operator, operator),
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

    @Override
    public List<EvaluationModels.Hit> keywordSearch(UUID runId, String query, int limit) {
        return jdbc.query("""
            SELECT chunk_number, content, start_offset, end_offset,
                   ts_rank(tsv, plainto_tsquery('english', ?)) AS distance
            FROM chunks
            WHERE run_id = ?
              AND tsv @@ plainto_tsquery('english', ?)
            ORDER BY ts_rank(tsv, plainto_tsquery('english', ?)) DESC
            LIMIT ?
            """,
                (rs, rowNum) -> new EvaluationModels.Hit(
                        rs.getInt("chunk_number"),
                        rs.getString("content"),
                        rs.getInt("start_offset"),
                        rs.getInt("end_offset"),
                        rs.getDouble("distance")
                ),
                query, runId, query, query, limit
        );
    }
}
