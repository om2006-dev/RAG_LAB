package org.telusko.rag_lab.search;

import org.telusko.rag_lab.evaluation.EvaluationModels;

import java.util.List;

public interface VectorSearch {
    List<EvaluationModels.Hit> search(String documentName, String vectorLiteral, int limit);
}
