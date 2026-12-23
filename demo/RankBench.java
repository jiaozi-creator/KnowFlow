import com.knowflow.agent.Fusion;
import com.knowflow.agent.ReviewEngine.Source;
import java.util.*;
import java.util.concurrent.*;

/** Synthetic candidate reranking only. No database, embedding or network calls. */
public class RankBench {
    static int run(List<Source> rows,List<Source> dense) {
        var ranked=Fusion.rank("标准版交付时限",rows,dense);
        if (ranked.size()!=6 || ranked.stream().map(Source::document).distinct().count()!=6)
            throw new AssertionError("missing diversity");
        return ranked.hashCode();
    }
    public static void main(String[] args) throws Exception {
        var rows=new ArrayList<Source>();
        for(int i=0;i<150;i++) {
            String body=switch(i%4) {
                case 0->"标准版的交付时限以合同为准。";
                case 1->"开票规则及邮寄说明。";
                case 2->"交付例外需要额外的审批。";
                default->"项目验收安排说明。";
            };
            rows.add(new Source(i,i/3,"sample"+i/3,1,body.repeat(6)+i));
        }
        var dense=List.copyOf(rows.subList(12,30));
        int expected=run(rows,dense);
        for(int i=0;i<80;i++)run(rows,dense);
        var durations=new long[400];
        try(var pool=Executors.newFixedThreadPool(4)){
            List<Future<?>> jobs=new ArrayList<>();
            for(int i=0;i<durations.length;i++){
                final int j=i;
                jobs.add(pool.submit(()->{
                    long start=System.nanoTime();
                    if(run(rows,dense)!=expected) throw new AssertionError("unstable ranking");
                    durations[j]=System.nanoTime()-start;
                }));
            }
            for(var job:jobs)job.get();
        }
        Arrays.sort(durations);
        System.out.printf(Locale.ROOT,"Java %s | candidate-only | 150 lexical + 18 synthetic dense candidates | 4 threads | 80 warm-ups | 400 timed calls%n",Runtime.version());
        System.out.printf(Locale.ROOT,"PASS deterministic results and six distinct documents. p50 %.3f ms, p95 %.3f ms, p99 %.3f ms%n",
            durations[199]/1e6,durations[379]/1e6,durations[395]/1e6);
    }
}
