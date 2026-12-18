package org.telusko.rag_lab.chunking;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonValue;

public enum ChunkStrategy {
    FIXED("fixed"),
    SENTENCE("sentence"),
    PARAGRAPH("paragraph");

    private final String value;

    ChunkStrategy(String value) {
        this.value = value;
    }

    @JsonCreator
    public static ChunkStrategy fromJson(String value) {
        for (ChunkStrategy strategy : values()) {
            if (strategy.value.equalsIgnoreCase(value)) {
                return strategy;
            }
        }
        throw new IllegalArgumentException("strategy must be 'fixed', 'sentence', or 'paragraph'");
    }

    @JsonValue
    public String toJson() {
        return value;
    }
}
