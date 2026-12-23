package com.knowflow.document;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.assertTrue;

class DocumentParserServiceTest {
    private final DocumentParserService parser = new DocumentParserService();

    @Test
    void parsesUtf16LeChineseMarkdownWithoutMojibake() throws Exception {
        String source = "# 员工差旅管理制度\n\n## 住宿标准\n\n普通员工国内出差住宿标准原则上不超过每晚400元。";
        byte[] body = source.getBytes(StandardCharsets.UTF_16LE);
        byte[] withBom = new byte[body.length + 2];
        withBom[0] = (byte) 0xFF;
        withBom[1] = (byte) 0xFE;
        System.arraycopy(body, 0, withBom, 2, body.length);

        ParsedDocument parsed = parser.parse(withBom, "travel-policy.md");
        String text = parsed.sections().getFirst().text();

        assertTrue(text.contains("员工差旅管理制度"));
        assertTrue(text.contains("普通员工国内出差住宿标准"));
        assertTrue(text.contains("400元"));
        assertTrue(parsed.sections().getFirst().heading().contains("员工差旅管理制度 > 住宿标准"));
    }
    @Test
    void doesNotTreatHeadingsInsideMarkdownCodeFencesAsSectionHeadings() throws Exception {
        String source = "# 主标题\n正文\n```text\n## 这不是标题\n```\n## 真正的章节\n章节正文";
        ParsedDocument parsed = parser.parse(source.getBytes(StandardCharsets.UTF_8), "fence.md");

        assertEquals(2, parsed.sections().size());
        assertEquals("主标题", parsed.sections().getFirst().heading());
        assertTrue(parsed.sections().getFirst().text().contains("## 这不是标题"));
        assertEquals("主标题 > 真正的章节", parsed.sections().getLast().heading());
    }

}
