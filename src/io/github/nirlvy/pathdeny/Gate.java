package io.github.nirlvy.pathdeny;

import java.util.*;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;

/** Process state. An expiring challenge only affects paths created by the diagnostic UI. */
final class Gate {
    final AtomicReference<Policy> policy=new AtomicReference<>(Policy.EMPTY);
    final AtomicLong denied=new AtomicLong();
    volatile String last="";
    volatile Trial trial;
    synchronized void beginTrial(String nonce,int uid,long now){
        trial=new Trial(nonce,uid,now);
    }
    synchronized Trial finishTrial(String nonce,int uid){
        Trial current=trial;
        if(current==null||current.issuer!=uid||!current.base.equals("/Download/PathDeny-"+nonce))return null;
        trial=null;
        return current;
    }
    static class Trial{
        final String base;
        final long expires;
        final int issuer;
        volatile String deleteVia="";
        final AtomicInteger flags=new AtomicInteger();
        Trial(String nonce,int uid,long now){
            if(nonce==null||!nonce.matches("[0-9a-f]{32}"))throw new IllegalArgumentException();
            base="/Download/PathDeny-"+nonce;issuer=uid;expires=now+45000;
        }
        boolean matches(int op,String p,String q,int uid,long now){
            if(uid!=issuer||now>expires)return false;
            String a=Policy.relative(p),b=Policy.relative(q);
            boolean hit=(op==Policy.CREATE&&(base+"-file").equals(a))||
                (op==Policy.MKDIR&&(base+"-dir").equals(a))||
                (op==Policy.RENAME&&(base+"-move").equals(b))||
                (op==Policy.DELETE&&(base+"-keep").equals(a))||
                (op==Policy.RMDIR&&(base+"-safe").equals(a));
            if(hit)flags.getAndUpdate(v->v|(1<<op));
            return hit;
        }
    }
    boolean blockDelete(String src,int uid,long now,String method){
        Trial t=trial;
        if(t!=null&&t.matches(Policy.DELETE,src,null,uid,now)){
            t.deleteVia=method;
            return true;
        }
        return apply(Policy.DELETE,src,null);
    }
    boolean block(int op,String src,String dst,int uid,long now){
        Trial t=trial;
        if(t!=null&&t.matches(op,src,dst,uid,now))return true;
        return apply(op,src,dst);
    }
    private boolean apply(int op,String src,String dst){
        if(!policy.get().deny(op,src,dst))return false;
        denied.incrementAndGet();
        String name=op==Policy.CREATE?"新建文件":op==Policy.MKDIR?"新建目录":op==Policy.RENAME?"移动或改名":op==Policy.RMDIR?"删除目录":"删除文件";
        last=name+"  "+(op==Policy.RENAME?src+" → "+dst:src);
        return true;
    }
}
