package org.telusko.rag_lab.search;

import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.transaction.annotation.Transactional;
import org.telusko.rag_lab.model.EvaluationModels;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PostgresVectorSearchTest {
    @Test
    void selectsCosineOperatorFromDistanceEnumAndBindsValues() {
        assertSearchUsesOperator(EvaluationModels.Distance.COSINE, "<=>");
    }

    @Test
    void selectsL2OperatorFromDistanceEnumAndBindsValues() {
        assertSearchUsesOperator(EvaluationModels.Distance.L2, "<->");
    }

    @Test
    void exactSearchDisablesIndexScansBeforeQueryAndRunsTransactionally() throws Exception {
        var jdbc = new CapturingJdbcTemplate();
        var search = new PostgresVectorSearch(jdbc);

        search.search(
                UUID.randomUUID(),
                "[0.1, 0.2]",
                7,
                EvaluationModels.Distance.COSINE,
                EvaluationModels.IndexMode.EXACT
        );

        assertEquals(List.of("SET LOCAL enable_indexscan = off", "query"), jdbc.calls);
        Method searchMethod = PostgresVectorSearch.class.getMethod(
                "search",
                UUID.class,
                String.class,
                int.class,
                EvaluationModels.Distance.class,
                EvaluationModels.IndexMode.class
        );
        assertTrue(searchMethod.isAnnotationPresent(Transactional.class));
    }

    @Test
    void hnswSearchDoesNotChangePlannerSettings() {
        var jdbc = new CapturingJdbcTemplate();
        var search = new PostgresVectorSearch(jdbc);

        search.search(
                UUID.randomUUID(),
                "[0.1, 0.2]",
                7,
                EvaluationModels.Distance.COSINE,
                EvaluationModels.IndexMode.HNSW
        );

        assertEquals(List.of("query"), jdbc.calls);
    }

    @Test
    void keywordSearchFiltersByRunRanksMatchesAndBindsValues() {
        var jdbc = new CapturingJdbcTemplate();
        var search = new PostgresVectorSearch(jdbc);
        UUID runId = UUID.randomUUID();

        search.keywordSearch(runId, "support response time", 4);

        assertTrue(jdbc.sql.contains("tsv @@ plainto_tsquery('english', ?)"));
        assertTrue(jdbc.sql.contains("ORDER BY ts_rank(tsv, plainto_tsquery('english', ?)) DESC"));
        assertTrue(jdbc.sql.contains("WHERE run_id = ?"));
        assertTrue(jdbc.sql.contains("LIMIT ?"));
        assertArrayEquals(
                new Object[]{"support response time", runId, "support response time", "support response time", 4},
                jdbc.parameters
        );
    }

    private static void assertSearchUsesOperator(
            EvaluationModels.Distance distance,
            String expectedOperator) {
        var jdbc = new CapturingJdbcTemplate();
        var search = new PostgresVectorSearch(jdbc);
        UUID runId = UUID.randomUUID();
        String vector = "[0.1, 0.2]";

        search.search(
                runId,
                vector,
                7,
                distance,
                EvaluationModels.IndexMode.HNSW
        );

        assertTrue(jdbc.sql.contains("embedding " + expectedOperator + " ?::vector"));
        assertTrue(jdbc.sql.contains("ORDER BY embedding " + expectedOperator + " ?::vector"));
        assertArrayEquals(new Object[]{vector, runId, vector, 7}, jdbc.parameters);
    }

    private static class CapturingJdbcTemplate extends JdbcTemplate {
        private String sql;
        private Object[] parameters;
        private final List<String> calls = new ArrayList<>();

        @Override
        public void execute(String sql) {
            calls.add(sql);
        }

        @Override
        public <T> List<T> query(String sql, RowMapper<T> rowMapper, Object... args) {
            calls.add("query");
            this.sql = sql;
            this.parameters = args;
            return List.of();
        }
    }
}
