package org.telusko.rag_lab.search;

import java.util.List;

import org.telusko.rag_lab.model.EvaluationModels;

public interface VectorSearch {
    List<EvaluationModels.Hit> search(String documentName, String vectorLiteral, int limit);
}
