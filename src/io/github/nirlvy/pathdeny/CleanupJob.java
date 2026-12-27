package io.github.nirlvy.pathdeny;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Handler;
import android.os.Looper;

import java.io.IOException;
import java.lang.ref.WeakReference;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Only an explicitly confirmed plan reaches this process-scoped worker. A new
 * window can observe it without resubmitting it. Never replay a plan after death.
 * The lifecycle and delivery methods run on the main thread.
 */
final class CleanupJob {
    private static final String REPORT="cleanup-report";
    private static final String UNCERTAIN="上次清理未能返回结果，请重新预览剩余内容。";
    private static final ExecutorService queue=Executors.newSingleThreadExecutor();
    private static WeakReference<Home> observer=new WeakReference<>(null);
    private static boolean running;
    private static String pending;

    static void observe(Home owner){
        observer=new WeakReference<>(owner);
        if(!running&&pending==null)pending=Source.prefs(owner).getString(REPORT,null);
        deliver();
    }
    static void detach(Home owner){
        if(observer.get()==owner)observer.clear();
    }
    static void start(Home owner,Cleanup plan){
        if(owner.closed()||running)return;
        Context app=owner.getApplicationContext();
        running=true;
        deliver();
        queue.execute(()->run(app,plan));
    }
    private static void run(Context app,Cleanup plan){
        String result;
        try{
            SharedPreferences prefs=Source.prefs(app);
            if(!prefs.edit().putString(REPORT,UNCERTAIN).commit()){
                result="无法记录清理进度，未删除文件。";
            }else{
                Cleanup.Result r=plan.execute(Source.confirmed(app));
                result="已删除 "+r.deleted+" 项"+(r.skipped==0?"":"，跳过 "+r.skipped+" 项（内容或权限有变化）")+"。黑名单规则已保留。";
            }
        }catch(Cleanup.Changed e){result=e.getMessage();}
        catch(SecurityException e){result="没有删除权限，请检查文件访问权限。";}
        catch(IOException|RuntimeException e){result="无法核对文件，已停止清理。请重新预览。";}
        final String done=result;
        try{Source.prefs(app).edit().putString(REPORT,done).apply();}
        catch(RuntimeException ignored){} // Still notify the active window.
        new Handler(Looper.getMainLooper()).post(()->{
            running=false;
            pending=done;
            deliver();
        });
    }
    private static void deliver(){
        Home owner=observer.get();
        if(owner==null||owner.closed())return;
        if(running){owner.cleanupState(true,null);return;}
        if(pending!=null){
            String result=pending;pending=null;
            Source.prefs(owner).edit().remove(REPORT).apply();
            owner.cleanupState(false,result);
        }
    }
    private CleanupJob(){}
}
