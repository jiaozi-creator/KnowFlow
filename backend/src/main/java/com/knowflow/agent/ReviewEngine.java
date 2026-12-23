package com.knowflow.agent;

import java.util.*;
import java.util.regex.Pattern;

/** Pure transition function. All I/O is confined to a scoped read-only search port. */
public final class ReviewEngine {
    private ReviewEngine() {}
    public static final int MAX_CALLS = 8;
    public enum Phase { ACTIVE, VERIFYING, REVIEW, INSUFFICIENT, APPROVED, REJECTED, CANCELLED, EXHAUSTED }
    public record Source(long id, long document, String name, Integer page, String text) {}
    public record Quote(long id, String text) {}
    public record Event(String action, String detail, int added) {}
    public record State(Phase phase, List<Source> evidence, List<Event> events,
                        String finding, List<Quote> quotes) {
        public State {
            evidence = List.copyOf(evidence);
            events = List.copyOf(events);
            quotes = List.copyOf(quotes);
        }
        public static State start() {
            return new State(Phase.ACTIVE, List.of(), List.of(), "", List.of());
        }
    }
    public record Call(String tool, String value, List<Quote> quotes) {}
    @FunctionalInterface public interface Search {
        List<Source> find(String tool, String query);
    }

    private static String clean(String input, int max) {
        if (input == null || input.isBlank() || input.length() > max || input.indexOf(0) >= 0)
            throw new IllegalArgumentException("invalid input");
        return input.strip();
    }
    private static State append(State s, Phase phase, Event event, List<Source> rows,
                                String finding, List<Quote> quotes) {
        var events = new ArrayList<>(s.events());
        events.add(event);
        return new State(phase, rows, events, finding, quotes);
    }
    public static State advance(State s, Call call, Search index) {
        if (s.phase() != Phase.ACTIVE) throw new IllegalStateException("已暂停或结束");
        if (s.events().size() >= MAX_CALLS) return exhausted(s);
        String tool = clean(call.tool(), 40);
        return switch (tool) {
            case "literal_search", "semantic_search", "hybrid_search" -> {
                String query = clean(call.value(), 160);
                if (s.events().stream().anyMatch(e -> e.action().equals(tool) && e.detail().equals(query)))
                    throw new IllegalArgumentException("重复查询");
                var rows = new LinkedHashMap<Long,Source>();
                s.evidence().forEach(r -> rows.put(r.id(), r));
                for (Source row : index.find(tool, query)) {
                    if (rows.size() >= 16) break;
                    rows.putIfAbsent(row.id(), row);
                }
                yield append(s, Phase.ACTIVE, new Event(tool,query,rows.size()-s.evidence().size()),
                        List.copyOf(rows.values()), "", List.of());
            }
            case "propose_review" -> {
                if (call.quotes() == null || call.quotes().size() < 2 || call.quotes().size() > 4)
                    throw new IllegalArgumentException("需要 2 到 4 条引文");
                var docs = new HashSet<Long>();
                for (Quote q : call.quotes()) {
                    Source row = s.evidence().stream().filter(r -> r.id() == q.id()).findFirst()
                            .orElseThrow(() -> new IllegalArgumentException("未知证据"));
                    String text = clean(q.text(), 320);
                    if (text.length() < 6 || !row.text().contains(q.text()))
                        throw new IllegalArgumentException("原文校验失败");
                    docs.add(row.document());
                }
                if (docs.size() < 2) throw new IllegalArgumentException("至少需要两份独立文档");
                yield append(s, Phase.REVIEW, new Event(tool,"原文与文档来源已校验",0),
                        s.evidence(),clean(call.value(),1000),call.quotes());
            }
            case "abstain" -> append(s,Phase.INSUFFICIENT,new Event(tool,"未形成复核提案",0),
                    s.evidence(),clean(call.value(),500),List.of());
            default -> throw new IllegalArgumentException("未授权工具");
        };
    }
    public static boolean runnable(State s) {
        return s.phase()==Phase.ACTIVE || s.phase()==Phase.VERIFYING;
    }
    public static State checkDraft(State draft) {
        if(draft.phase()!=Phase.REVIEW)throw new IllegalStateException();
        return new State(Phase.VERIFYING,draft.evidence(),draft.events(),draft.finding(),draft.quotes());
    }
    public static State verdict(State draft,Call response) {
        if(draft.phase()!=Phase.VERIFYING)throw new IllegalStateException();
        String note=clean(response.value(),500);
        return switch(response.tool()) {
            case "confirm_sources" -> append(draft,Phase.REVIEW,new Event("confirm_sources",note,0),
                    draft.evidence(),draft.finding(),draft.quotes());
            case "request_evidence" -> append(draft,Phase.ACTIVE,new Event("request_evidence",note,0),
                    draft.evidence(),"",List.of());
            case "abstain" -> append(draft,Phase.INSUFFICIENT,new Event("abstain",note,0),
                    draft.evidence(),note,List.of());
            default -> throw new IllegalArgumentException("复核角色没有此权限");
        };
    }
    public static State exhausted(State s) { return stop(s,"调用预算耗尽"); }
    public static State stop(State s,String reason) {
        return append(s,Phase.EXHAUSTED,new Event("limit",reason,0),
                s.evidence(),reason,List.of());
    }
    public static State decide(State s, String decision) {
        Phase next = switch (decision) {
            case "approve" -> Phase.APPROVED;
            case "reject" -> Phase.REJECTED;
            case "cancel" -> Phase.CANCELLED;
            default -> throw new IllegalArgumentException("未知决定");
        };
        if (s.phase() != Phase.REVIEW && !(runnable(s) && next == Phase.CANCELLED))
            throw new IllegalStateException("当前状态不允许该操作");
        return append(s,next,new Event(decision,"用户确认",0),s.evidence(),s.finding(),s.quotes());
    }

    // Offline fixture for the delivery-window example. Never presented as model inference.
    public static Call demo(State s) {
        if (s.events().isEmpty()) return new Call("literal_search","交付",List.of());
        var days = Pattern.compile("([0-9]{1,3})\\s*(个工作日|天|日)");
        for (Source a : s.evidence()) for (Source b : s.evidence()) {
            if (a.document() == b.document()) continue;
            var x = days.matcher(a.text());
            var y = days.matcher(b.text());
            if (x.find() && y.find() && !x.group(0).equals(y.group(0))
                    && a.text().length() >= 6 && b.text().length() >= 6 && x.end() <= 300 && y.end() <= 300)
                return new Call("propose_review","两处交付时限的写法不同（"+x.group()+" / "+y.group()
                        +"），请核对适用范围、起算点和优先级。",List.of(
                        new Quote(a.id(),a.text().substring(0,Math.min(300,a.text().length()))),
                        new Quote(b.id(),b.text().substring(0,Math.min(300,b.text().length())))));
        }
        return new Call("abstain","示例规则未找到两份时限不同的交付文档。",List.of());
    }
}
