package org.telusko.rag_lab.chunking;

public record TextChunk(String text,int startOffset,int endOffset) {
}
