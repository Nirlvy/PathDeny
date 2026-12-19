package io.github.nirlvy.pathdeny;

import java.util.*;

/** One picker session, including rules whose files are absent or outside the current filter. */
final class Selection {
    static final int NONE=0, PARTIAL=1, CHECKED=2;
    final Policy base;
    final boolean white;
    private final Set<String> initial=new LinkedHashSet<>(), chosen=new LinkedHashSet<>();
    private final Map<String,Integer> descendants=new HashMap<>();
    private int added,removed;

    Selection(Policy policy,boolean protect){
        base=policy;
        white=protect;
        for(Map.Entry<String,Character> e:policy.items.entrySet()){
            if(Policy.white(e.getValue())==white){
                initial.add(e.getKey());
                chosen.add(e.getKey());
                countParents(e.getKey(),1);
            }
        }
    }
    private void countParents(String path,int delta){
        for(int i=path.lastIndexOf('/');i>0;i=path.lastIndexOf('/',i-1)){
            String parent=path.substring(0,i);
            int n=descendants.getOrDefault(parent,0)+delta;
            if(n==0)descendants.remove(parent);else descendants.put(parent,n);
        }
    }
    int state(String path){
        if(chosen.contains(path))return CHECKED;
        return descendants.containsKey(path)?PARTIAL:NONE;
    }
    boolean editable(String path){
        Character t=base.items.get(path);
        return !Policy.fixed(path)&&(t==null||Policy.white(t)==white)&&Policy.valid(path,Policy.type(white,false));
    }
    boolean set(String path,boolean value){
        if(!editable(path)||chosen.contains(path)==value)return false;
        if(value)chosen.add(path);else chosen.remove(path);
        int delta=value?1:-1;
        countParents(path,delta);
        if(initial.contains(path))removed-=delta;else added+=delta;
        return true;
    }
    int added(){return added;}
    int removed(){return removed;}
    Map<String,Character> result(){
        Map<String,Character> rules=new LinkedHashMap<>(base.items);
        for(String path:initial)if(!chosen.contains(path))rules.remove(path);
        for(String path:chosen)if(!initial.contains(path))rules.put(path,Policy.type(white,false));
        return rules;
    }
}
