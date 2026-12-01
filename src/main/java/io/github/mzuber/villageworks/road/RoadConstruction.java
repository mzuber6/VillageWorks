package io.github.mzuber.villageworks.road;

import java.util.*;

/** One paid road plan and task cursor; independent, durable cargo and claims for its crew. */
public final class RoadConstruction {
    public static final int MAX_CREW=8;
    public static final class Member {
        private UUID worker;
        private final Map<String,Integer> supplies=new TreeMap<>(),recovered=new TreeMap<>();
        private boolean depot=true;
        private int relocationChecked=-1,claim=-1;
        private String note="Collecting supplies";
        private Member(UUID worker){this.worker=Objects.requireNonNull(worker);}
        public UUID worker(){return worker;}
        public Map<String,Integer> supplies(){return supplies;} public Map<String,Integer> recovered(){return recovered;}
        public int available(String id){return supplies.getOrDefault(id,0)+recovered.getOrDefault(id,0);}
        public int carried(){return supplies.values().stream().mapToInt(Integer::intValue).sum()+recovered.values().stream().mapToInt(Integer::intValue).sum();}
        public void consume(String id){
            if(id.isEmpty())return;
            var map=recovered.getOrDefault(id,0)>0?recovered:supplies;
            int n=map.getOrDefault(id,0);if(n<=0)throw new IllegalStateException("Missing carried material");
            if(n==1)map.remove(id);else map.put(id,n-1);
        }
        public boolean depot(){return depot;} public void depot(boolean value){depot=value;}
        public int relocationChecked(){return relocationChecked;} public void relocationChecked(int value){relocationChecked=value;}
        public int claim(){return claim;}
        public String note(){return note;} public void note(String value){note=Objects.requireNonNull(value);}
    }
    private final int fee;
    private final int[] done;
    private final Map<UUID,Member> crew=new LinkedHashMap<>();
    private String note="Collecting supplies";
    public RoadConstruction(UUID worker,int fee,int cells){this.fee=fee;this.done=new int[cells];add(worker);}
    public Collection<Member> members(){return List.copyOf(crew.values());}
    public Member member(UUID worker){return crew.get(worker);}
    public boolean hasWorker(UUID id){return crew.containsKey(id);}
    public int size(){return crew.size();}
    public Member add(UUID worker){
        if(crew.size()>=MAX_CREW||crew.containsKey(worker))throw new IllegalStateException("Crew full or worker already assigned");
        var m=new Member(worker);crew.put(worker,m);return m;
    }
    public boolean claimedByOther(Member member,int cell){return crew.values().stream().anyMatch(m->m!=member&&m.claim==cell);}
    public void claim(Member member,int cell){
        if(crew.get(member.worker)!=member||cell<0||cell>=done.length||claimedByOther(member,cell))throw new IllegalStateException("Invalid or duplicate work claim");
        member.claim=cell;
    }
    public void release(Member member){member.claim=-1;}
    public void handoff(Member from,Member to){
        if(from==to||crew.get(from.worker)!=from||crew.get(to.worker)!=to)throw new IllegalStateException("Invalid cargo handoff");
        from.supplies.forEach((k,n)->to.supplies.merge(k,n,Integer::sum));
        from.recovered.forEach((k,n)->to.recovered.merge(k,n,Integer::sum));
        from.supplies.clear();from.recovered.clear();release(from);
        to.depot(true);
    }
    public void replace(UUID old,UUID replacement){
        var member=crew.get(old);
        if(member==null||crew.containsKey(replacement))throw new IllegalStateException("Invalid replacement");
        crew.remove(old);member.worker=Objects.requireNonNull(replacement);release(member);member.depot(true);member.relocationChecked(-1);
        member.note("Replacement worker collecting supplies");crew.put(replacement,member);
    }
    public void remove(UUID worker){
        if(crew.size()<=1)throw new IllegalStateException("Replace the last worker or cancel construction");
        var member=crew.get(worker);if(member==null)throw new IllegalStateException("Worker not in crew");
        var receiver=crew.values().stream().filter(m->m!=member).findFirst().orElseThrow();
        handoff(member,receiver);crew.remove(worker);
    }
    public int fee(){return fee;} public int cells(){return done.length;}
    public int done(int cell){return done[cell];}
    public void advance(int cell){done[cell]++;}
    public void restoreDone(int cell,int n){done[cell]=n;}
    public int completed(){return Arrays.stream(done).sum();}
    public int available(String id){return crew.values().stream().mapToInt(m->m.available(id)).sum();}
    public int carried(){return crew.values().stream().mapToInt(Member::carried).sum();}
    public String note(){return note;} public void note(String value){note=Objects.requireNonNull(value);}
    // Legacy single-worker accessors retained for v4 compatibility/test callers.
    private Member first(){return crew.values().iterator().next();}
    public UUID worker(){return first().worker();} public void worker(UUID id){replace(first().worker(),id);}
    public Map<String,Integer> supplies(){return first().supplies();} public Map<String,Integer> recovered(){return first().recovered();}
    public void consume(String id){first().consume(id);}
    public boolean depot(){return first().depot();} public void depot(boolean value){first().depot(value);}
    public int relocationChecked(){return first().relocationChecked();} public void relocationChecked(int value){first().relocationChecked(value);}
}
