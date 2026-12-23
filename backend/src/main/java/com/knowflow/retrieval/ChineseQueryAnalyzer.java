package com.knowflow.retrieval;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Lightweight, dependency-free Chinese query analyzer for PostgreSQL lexical search.
 * Keeps English identifiers and numbers, prefers known domain terms, and adds CJK bigrams
 * so Chinese queries do not depend on whitespace tokenization. This is a retrieval aid,
 * not a replacement for a dedicated production tokenizer such as IK/Jieba/OpenSearch.
 */
@Component
public class ChineseQueryAnalyzer {
    private static final Pattern CJK_RUN = Pattern.compile("[\\p{IsHan}]{2,}");
    private static final Pattern LATIN_OR_NUMBER = Pattern.compile("[\\p{IsLatin}\\d][\\p{IsLatin}\\d@+._/-]*");
    private final List<String> domainTerms;

    public ChineseQueryAnalyzer(@Value("${knowflow.retrieval.chinese-dictionary:}") String configuredTerms) {
        Set<String> terms = new LinkedHashSet<>(List.of(
                "差旅报销", "差旅管理", "报销标准", "报销流程", "审批流程", "费用报销", "住宿标准",
                "交通费用", "机票", "高铁", "火车票", "出租车", "发票", "增值税", "预算", "财务制度",
                "员工福利", "采购申请", "合同审批", "付款申请", "请假流程", "考勤制度", "绩效考核",
                "知识库", "向量检索", "混合检索", "重排序", "召回率", "权限控制", "多租户", "部门权限",
                "大语言模型", "检索增强生成", "向量数据库", "语义检索", "关键词检索", "文档切片",
                "向量嵌入", "提示词工程", "工具调用", "函数调用", "工作流编排", "多轮对话",
                "上下文窗口", "模型评测", "答案相关性", "忠实度评估", "中文分词", "长文档检索",
                "倒数排名", "知识库问答", "智能体", "模型重排", "混合召回", "检索链路"
        ));
        if (configuredTerms != null && !configuredTerms.isBlank()) {
            for (String term : configuredTerms.split("[,，;；\\n]+")) {
                if (!term.isBlank()) terms.add(Normalizer.normalize(term.trim(), Normalizer.Form.NFKC).toLowerCase(Locale.ROOT));
            }
        }
        this.domainTerms = terms.stream().sorted(Comparator.comparingInt(String::length).reversed()).toList();
    }

    public List<String> analyze(String input) {
        if (input == null || input.isBlank()) return List.of();
        String normalized = Normalizer.normalize(input, Normalizer.Form.NFKC).toLowerCase(Locale.ROOT).trim();
        LinkedHashSet<String> tokens = new LinkedHashSet<>();

        Matcher latin = LATIN_OR_NUMBER.matcher(normalized);
        while (latin.find()) add(tokens, latin.group());

        // Match domain phrases against the normalized full query so mixed Chinese/Latin
        // terminology (for example "BGE重排器") is retained as one searchable phrase.
        for (String term : domainTerms) {
            if (normalized.contains(term)) add(tokens, term);
        }

        Matcher cjk = CJK_RUN.matcher(normalized);
        while (cjk.find()) segmentCjkRun(cjk.group(), tokens);
        return tokens.stream().limit(48).toList();
    }

    /**
     * Maximum-forward matching against the configured Chinese domain dictionary.
     * Unknown spans fall back to overlapping bi-/trigrams so out-of-dictionary terms
     * remain searchable. This is deliberately a small domain tokenizer, not a full NLP segmenter.
     */
    private void segmentCjkRun(String run, Set<String> tokens) {
        int index = 0;
        while (index < run.length()) {
            String match = null;
            for (String term : domainTerms) {
                if (isChinesePhrase(term) && run.startsWith(term, index)) {
                    match = term;
                    break; // domainTerms are sorted longest-first
                }
            }
            if (match != null) {
                add(tokens, match);
                index += match.length();
            } else {
                int remaining = run.length() - index;
                if (remaining >= 3) add(tokens, run.substring(index, index + 3));
                if (remaining >= 2) add(tokens, run.substring(index, index + 2));
                index++;
            }
        }
    }

    private static boolean isChinesePhrase(String value) {
        return !value.isEmpty() && value.codePoints().allMatch(Character::isIdeographic);
    }

    /** Pipe is used as a SQL-safe delimiter; tokens containing it are discarded. */
    public String toSqlTerms(String input) {
        return analyze(input).stream().filter(t -> !t.contains("|")).reduce((a, b) -> a + "|" + b).orElse("");
    }

    private static void add(Set<String> target, String token) {
        if (token != null && token.length() >= 2 && token.length() <= 32) target.add(token);
    }
}
