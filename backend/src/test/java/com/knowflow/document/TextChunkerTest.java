package com.knowflow.document;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class TextChunkerTest {
    private final TextChunker chunker = new TextChunker();

    @Test
    void splitsLongSectionsWithOverlapAndPreservesHeadingMetadata() {
        String text = "甲".repeat(1900);
        ParsedDocument document = new ParsedDocument(List.of(
                new ParsedDocument.Section(3, "差旅住宿与特殊审批", text)));

        List<TextChunker.Chunk> chunks = chunker.chunk(document);

        assertTrue(chunks.size() >= 3);
        assertTrue(chunks.stream().allMatch(c -> "差旅住宿与特殊审批".equals(c.heading())));
        assertTrue(chunks.stream().allMatch(c -> Integer.valueOf(3).equals(c.pageNumber())));
        assertTrue(chunks.get(0).content().endsWith(chunks.get(1).content().substring(0, 120)));
    }

    @Test
    void prefersNaturalChineseSentenceBoundariesWhenAvailable() {
        String text = ("差旅报销标准需要经过部门审批。".repeat(100));
        ParsedDocument document = new ParsedDocument(List.of(
                new ParsedDocument.Section(1, "报销标准", text)));
        List<TextChunker.Chunk> chunks = chunker.chunk(document);
        assertTrue(chunks.size() > 1);
        assertTrue(chunks.getFirst().content().endsWith("。"));
    }
    @Test
    void keepsEarlyMiddleAndLateEvidenceInVeryLongChinesePolicy() {
        String text = "适用范围：全体员工。" + "甲".repeat(1400)
                + "跨部门审批：需要部门负责人和财务共同确认。" + "乙".repeat(1400)
                + "例外情形：紧急出差可事后补充审批。";
        ParsedDocument document = new ParsedDocument(List.of(
                new ParsedDocument.Section(1, "员工差旅制度", text)));

        List<TextChunker.Chunk> chunks = chunker.chunk(document);
        String indexedText = chunks.stream().map(TextChunker.Chunk::content).reduce("", String::concat);

        assertTrue(chunks.size() >= 4);
        assertTrue(indexedText.contains("适用范围：全体员工"));
        assertTrue(indexedText.contains("跨部门审批：需要部门负责人和财务共同确认"));
        assertTrue(indexedText.contains("例外情形：紧急出差可事后补充审批"));
    }

    @Test
    void includesHeadingInEmbeddingInputWithoutDuplicatingStoredContent() {
        TextChunker.Chunk chunk = new TextChunker.Chunk(0, 1, "员工制度 > 差旅标准", "普通员工住宿标准为每晚400元。");
        assertEquals("员工制度 > 差旅标准\n普通员工住宿标准为每晚400元。", TextChunker.embeddingText(chunk));
        assertEquals("普通员工住宿标准为每晚400元。", chunk.content());
    }

}
