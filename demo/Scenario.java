import com.knowflow.agent.ReviewEngine.*;
import com.knowflow.agent.*;
import com.knowflow.agent.RuntimePolicy.Outcome;
import static com.knowflow.agent.ReviewEngine.*;
import java.util.*;
import java.nio.file.*;

class Scenario {
    static int checks;
    static void check(boolean valid,String description) {
        if(!valid) throw new AssertionError(description);
        System.out.println("PASS "+(++checks)+"  "+description);
    }
    static void refuses(Runnable action,String description) {
        try { action.run(); }
        catch(IllegalArgumentException|IllegalStateException expected) {check(true,description);return;}
        throw new AssertionError(description);
    }
    public static void main(String[] args) throws Exception {
        var a=new Source(101,11,"销售手册",1,Files.readString(Path.of("demo/sales.md")).strip());
        var b=new Source(201,12,"合同条款",2,Files.readString(Path.of("demo/contract.md")).strip());
        Search index=(tool,q)->List.of(a,a,b);
        var start=State.start();
        var search=advance(start,demo(start),index);
        check(search.evidence().size()==2,"片段按 ID 去重");
        var review=advance(search,demo(search),index);
        check(review.phase()==Phase.REVIEW,"检测到时限差异，暂停等待确认");
        System.out.println(review.finding());
        review.quotes().forEach(q->System.out.println("["+q.id()+"] "+q.text()));
        check(decide(review,"approve").phase()==Phase.APPROVED,"确认");
        check(decide(review,"reject").phase()==Phase.REJECTED,"驳回");
        check(decide(search,"cancel").phase()==Phase.CANCELLED,"取消");
        refuses(()->decide(search,"approve"),"不能绕过证据直接建单");
        refuses(()->decide(decide(review,"approve"),"approve"),"拦截重复审批");
        refuses(()->advance(review,demo(search),index),"等待确认时禁止 Agent 继续执行");
        refuses(()->advance(search,demo(start),index),"重复查询被阻止");
        refuses(()->advance(start,new Call("delete_document","42",List.of()),index),"白名单外工具被阻止");
        var quote=new Quote(101,a.text());
        for (Quote q:List.of(quote,new Quote(999,b.text()),new Quote(201,"这是一段不存在的原文"))) {
            refuses(()->advance(search,new Call("propose_review","核查",List.of(quote,q)),index),"拒绝同源或伪造引文 #"+q.id());
        }
        var single=advance(start,demo(start),(t,q)->List.of(a));
        check(advance(single,demo(single),index).phase()==Phase.INSUFFICIENT,"单文档不生成提案");
        State loop=start;
        for(int i=0;i<=MAX_CALLS;i++)loop=advance(loop,new Call("semantic_search","word"+i,List.of()),index);
        check(loop.phase()==Phase.EXHAUSTED,"限制搜索循环");
        check(start.events().isEmpty(),"历史状态未被修改");
        var draft=checkDraft(review);
        check(draft.phase()==Phase.VERIFYING && runnable(draft),"核验角色会接管待检查提案");
        refuses(()->decide(draft,"approve"),"未通过核验时不能审批");
        refuses(()->verdict(draft,new Call("literal_search","交付",List.of())),"核验角色不可调用搜索工具");
        var more=verdict(draft,new Call("request_evidence","核对补充协议",List.of()));
        check(runnable(more) && more.quotes().isEmpty() && more.evidence().size()==2,"补证保留来源并撤销旧提案");
        check(verdict(draft,new Call("abstain","不足",List.of())).phase()==Phase.INSUFFICIENT,"核验可拒绝");
        check(verdict(draft,new Call("confirm_sources","已核对",List.of())).phase()==Phase.REVIEW,"通过核验仍需人审");
        check(RuntimePolicy.after(Outcome.RETRY,0,1).delaySeconds()==2,"首次退避 2s");
        check(RuntimePolicy.after(Outcome.RETRY,1,2).delaySeconds()==4,"第二次退避 4s");
        check(RuntimePolicy.after(Outcome.RETRY,2,3).stop(),"连续三次失败停止");
        check(RuntimePolicy.after(Outcome.UNAVAILABLE,0,1).stop(),"配置错误不重试");
        check(RuntimePolicy.after(Outcome.SUCCESS,2,3).failures()==0,"成功清空连续失败计数");
        check(RuntimePolicy.after(Outcome.RETRY,0,8).stop(),"总预算覆盖重试预算");
        var extra=new Source(102,11,"销售手册",2,"交付时间的其他说明");
        var other=new Source(301,13,"其他",1,"差旅审批 20 元");
        var fusion=Fusion.rank("交付",List.of(a,b,extra,other),List.of(a,extra,b,b));
        check(fusion.size()==3,"跨通道融合去重");
        check(fusion.get(0).document()!=fusion.get(1).document(),"优先覆盖不同来源");
        check(Fusion.lexical("审批",List.of(a,b,other)).getFirst().equals(other),"中文 BM25");
        check(Fusion.rank("未知",List.of(a,b),List.of()).isEmpty(),"无词项时不伪造结果");
        check(Fusion.terms("API 2026 交付").equals(List.of("api","2026","交付")),"中英文及数字分词");
    }
}
