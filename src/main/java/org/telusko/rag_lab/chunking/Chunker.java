package org.telusko.rag_lab.chunking;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public class Chunker {
    private static final Pattern SENTENCE_SEPARATOR = Pattern.compile("\\. ");
    private static final Pattern PARAGRAPH_SEPARATOR = Pattern.compile("\\R[\\t ]*\\R(?:[\\t ]*\\R)*");

    private final int chunkSize;
    private final int overlap;
    private final ChunkStrategy strategy;

    public Chunker(int chunkSize, int overlap) {
        this(chunkSize, overlap, ChunkStrategy.FIXED);
    }

    public Chunker(int chunkSize, int overlap, ChunkStrategy strategy) {
        if (chunkSize <= 0 || overlap < 0 || overlap >= chunkSize) {
            throw new IllegalArgumentException(
                    "Chunk size must be positive and overlap must be non-negative and smaller than chunk size"
            );
        }
        this.chunkSize = chunkSize;
        this.overlap = overlap;
        this.strategy = Objects.requireNonNull(strategy, "strategy");
    }

    public List<TextChunk> split(String text) {
        return switch (strategy) {
            case FIXED -> splitFixed(text);
            case SENTENCE -> splitByUnits(text, SENTENCE_SEPARATOR);
            case PARAGRAPH -> splitByUnits(text, PARAGRAPH_SEPARATOR);
        };
    }

    private List<TextChunk> splitFixed(String text) {
        List<TextChunk> chunks = new ArrayList<>();
        int start = 0;

        while (start < text.length()) {
            int end = Math.min(start + chunkSize, text.length());
            int contentStart = start;
            int contentEnd = end;
            while (contentStart < contentEnd && Character.isWhitespace(text.charAt(contentStart))) {
                contentStart++;
            }
            while (contentEnd > contentStart && Character.isWhitespace(text.charAt(contentEnd - 1))) {
                contentEnd--;
            }

            if (contentStart < contentEnd) {
                chunks.add(new TextChunk(
                        text.substring(contentStart, contentEnd),
                        contentStart,
                        contentEnd
                ));
            }
            if (end == text.length()) break;
            start = end - overlap;
        }
        return chunks;
    }

    private List<TextChunk> splitByUnits(String text, Pattern separator) {
        if (text.isEmpty()) {
            return List.of();
        }

        List<int[]> ranges = new ArrayList<>();
        Matcher matcher = separator.matcher(text);
        int unitStart = 0;
        int groupStart = -1;
        int groupEnd = -1;
        while (matcher.find()) {
            int unitEnd = matcher.end();
            int[] nextGroup = addUnit(unitStart, unitEnd, groupStart, groupEnd, ranges);
            groupStart = nextGroup[0];
            groupEnd = nextGroup[1];
            unitStart = unitEnd;
        }
        int[] finalGroup = addUnit(unitStart, text.length(), groupStart, groupEnd, ranges);
        if (finalGroup[0] >= 0) {
            ranges.add(new int[]{finalGroup[0], finalGroup[1]});
        }

        List<TextChunk> chunks = new ArrayList<>();
        int previousStart = 0;
        int previousEnd = 0;
        for (int i = 0; i < ranges.size(); i++) {
            int[] range = ranges.get(i);
            int start = range[0];
            if (i > 0 && overlap > 0) {
                start = Math.max(previousStart + 1, previousEnd - overlap);
            }
            int contentStart = start;
            int contentEnd = range[1];
            while (contentStart < contentEnd && Character.isWhitespace(text.charAt(contentStart))) {
                contentStart++;
            }
            while (contentEnd > contentStart && Character.isWhitespace(text.charAt(contentEnd - 1))) {
                contentEnd--;
            }
            if (contentStart < contentEnd) {
                chunks.add(new TextChunk(
                        text.substring(contentStart, contentEnd),
                        contentStart,
                        contentEnd
                ));
            }
            previousStart = start;
            previousEnd = range[1];
        }
        return chunks;
    }

    private int[] addUnit(
            int unitStart,
            int unitEnd,
            int groupStart,
            int groupEnd,
            List<int[]> ranges) {
        if (unitStart >= unitEnd) {
            return new int[]{groupStart, groupEnd};
        }

        if (unitEnd - unitStart > chunkSize) {
            if (groupStart >= 0) {
                ranges.add(new int[]{groupStart, groupEnd});
            }
            int start = unitStart;
            while (start < unitEnd) {
                int end = Math.min(start + chunkSize, unitEnd);
                ranges.add(new int[]{start, end});
                start = end;
            }
            return new int[]{-1, -1};
        }

        if (groupStart < 0) {
            return new int[]{unitStart, unitEnd};
        }
        if (unitEnd - groupStart > chunkSize) {
            ranges.add(new int[]{groupStart, groupEnd});
            return new int[]{unitStart, unitEnd};
        }
        return new int[]{groupStart, unitEnd};
    }
}
