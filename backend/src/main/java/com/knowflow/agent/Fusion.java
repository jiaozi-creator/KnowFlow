package com.knowflow.agent;

import java.util.*;
import java.util.regex.Pattern;
import static com.knowflow.agent.ReviewEngine.Source;

/** BM25 over bounded candidates. The dense lane is ordered by vector distance. */
public final class Fusion {
    private Fusion(){}
    private static final Pattern WORD=Pattern.compile("[a-z0-9]+|[\\p{IsHan}]+");
    public static List<String> terms(String s) {
        List<String> out=new ArrayList<>();
        var matcher=WORD.matcher(s.toLowerCase(Locale.ROOT));
        while(matcher.find()){
            String w=matcher.group();
            if(!Character.isIdeographic(w.codePointAt(0)))out.add(w);
            else {
                int[] cp=w.codePoints().toArray();
                for(int i=1;i<cp.length;i++)out.add(new String(cp,i-1,2));
            }
        }
        return out;
    }
    public static List<Source> lexical(String query,List<Source> candidates){
        var q=new HashSet<>(terms(query));
        Map<String,Integer> df=new HashMap<>();
        Map<Long,Map<String,Integer>> counts=new HashMap<>();
        Map<Long,Integer> lengths=new HashMap<>();
        for(var c:candidates){
            var words=terms(c.text());
            Map<String,Integer> tf=new HashMap<>();
            for(var term:words)if(q.contains(term))tf.merge(term,1,Integer::sum);
            tf.keySet().forEach(term->df.merge(term,1,Integer::sum));
            counts.put(c.id(),tf); lengths.put(c.id(),words.size());
        }
        double avg=Math.max(1,lengths.values().stream().mapToInt(x->x).average().orElse(1));
        Map<Long,Double> scores=new HashMap<>();
        for(var c:candidates){
            double sum=0;
            for(var e:counts.get(c.id()).entrySet()){
                int freq=e.getValue(),n=df.get(e.getKey());
                double idf=Math.log(1+(candidates.size()-n+.5)/(n+.5));
                sum+=idf*freq*2.2/(freq+1.2*(.25+.75*lengths.get(c.id())/avg));
            }
            scores.put(c.id(),sum);
        }
        return candidates.stream().filter(c->scores.get(c.id())>0)
                .sorted(Comparator.comparingDouble((Source c)->scores.get(c.id())).reversed()
                        .thenComparingLong(Source::id)).toList();
    }
    public static List<Source> rank(String query,List<Source> sparse,List<Source> dense){
        var scores=new HashMap<Long,Double>();
        var docs=new LinkedHashMap<Long,Source>();
        for(var lane:List.of(lexical(query,sparse),dense)){
            Set<Long> seen=new HashSet<>();
            for(var row:lane){
                if(!seen.add(row.id()))continue;
                docs.putIfAbsent(row.id(),row);
                scores.merge(row.id(),1.0/(60+seen.size()),Double::sum);
            }
        }
        var ranked=docs.values().stream().sorted(Comparator.comparingDouble(
                (Source x)->scores.get(x.id())).reversed().thenComparingLong(Source::id)).toList();
        // Select one representative per document before filling remaining slots.
        Set<Long> first=new HashSet<>();
        Set<Source> result=new LinkedHashSet<>();
        for(var row:ranked)if(first.add(row.document()))result.add(row);
        result.addAll(ranked);
        return result.stream().limit(6).toList();
    }
}
