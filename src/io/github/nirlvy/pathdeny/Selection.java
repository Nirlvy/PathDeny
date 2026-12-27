package io.github.nirlvy.pathdeny;

import java.util.*;

/** One picker session, including rules whose files are absent or outside the current filter. */
final class Selection {
    static final int NONE=0, PARTIAL=1, CHECKED=2;
    final Policy base;
    final boolean white;
    private final Map<String,String> initial=new LinkedHashMap<>(), chosen=new LinkedHashMap<>();
    private final Map<String,Integer> descendants=new HashMap<>();
    private int added,removed;

    Selection(Policy policy,boolean protect){
        base=policy;
        white=protect;
        for(Map.Entry<String,Character> e:policy.items.entrySet()){
            if(Policy.white(e.getValue())==white){
                String k=Policy.key(e.getKey());
                initial.put(k,e.getKey());
                chosen.put(k,e.getKey());
                countParents(k,1);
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
        String k=Policy.key(path);
        if(chosen.containsKey(k))return CHECKED;
        return descendants.containsKey(k)?PARTIAL:NONE;
    }
    boolean editable(String path){
        Character t=base.items.get(base.existing(path));
        return !Policy.fixed(path)&&(t==null||Policy.white(t)==white)&&Policy.valid(path,Policy.type(white,false));
    }
    boolean set(String path,boolean value){
        String k=Policy.key(path);
        if(!editable(path)||chosen.containsKey(k)==value)return false;
        if(value)chosen.put(k,initial.getOrDefault(k,path));else chosen.remove(k);
        int delta=value?1:-1;
        countParents(k,delta);
        if(initial.containsKey(k))removed-=delta;else added+=delta;
        return true;
    }
    int added(){return added;}
    int removed(){return removed;}
    Map<String,Character> result(){
        Map<String,Character> rules=new LinkedHashMap<>(base.items);
        for(String k:initial.keySet())if(!chosen.containsKey(k))rules.remove(initial.get(k));
        for(String k:chosen.keySet())if(!initial.containsKey(k))rules.put(chosen.get(k),Policy.type(white,false));
        return rules;
    }
}
