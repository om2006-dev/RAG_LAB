package org.telusko.rag_lab.search;

import java.util.List;
import java.util.UUID;

import org.telusko.rag_lab.model.EvaluationModels;

public interface VectorSearch {
    List<EvaluationModels.Hit> search(UUID runId, String vectorLiteral, int limit);
}
