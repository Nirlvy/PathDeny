package io.github.nirlvy.pathdeny;

import android.content.*;
import android.content.pm.ProviderInfo;
import android.database.Cursor;
import android.net.Uri;
import android.os.Binder;
import android.os.Bundle;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicReference;

/** Read-only bootstrap for a newly started MediaProvider. No rules in public storage. */
public final class Source extends ContentProvider {
    // UI reads see the newest switch position immediately, even across rotation.
    // A provider response or a permanent deletion must wait for the disk result.
    private static final ExecutorService writes=Executors.newSingleThreadExecutor();
    private static final class Save {
        final Policy next;
        final CompletableFuture<Boolean> done=new CompletableFuture<>();
        Save(Policy policy){next=policy;}
    }
    private static final AtomicReference<Save> pending=new AtomicReference<>();
    static SharedPreferences prefs(Context ctx){
        return ctx.createDeviceProtectedStorageContext().getSharedPreferences("pathdeny",Context.MODE_PRIVATE);
    }
    static Policy current(Context ctx){
        Save save=pending.get();
        return save==null?read(ctx):save.next;
    }
    static Policy confirmed(Context ctx){
        Save save;
        while((save=pending.get())!=null)save.done.join();
        return read(ctx);
    }
    private static Policy read(Context ctx){
        return Policy.fromStorage(prefs(ctx).getString("snapshot","1"));
    }
    // Submitted in UI event order. Never keep an Activity in the writer.
    static CompletableFuture<Boolean> save(SharedPreferences prefs,Policy next){
        Save task=new Save(next);
        pending.set(task);
        writes.execute(()->{
            boolean written=false;
            try{
                String previous=prefs.getString("snapshot",null);
                try{
                    written=prefs.edit().putString("snapshot",next.encode()).commit();
                }finally{
                    // Android updates its in-memory preferences even when commit fails.
                    if(!written)prefs.edit().putString("snapshot",previous).commit();
                }
            }catch(RuntimeException failure){written=false;}
            finally{
                pending.compareAndSet(task,null);
                task.done.complete(written);
            }
        });
        return task.done;
    }
    @Override public boolean onCreate(){return true;}
    @Override public Bundle call(String method,String arg,Bundle extras){
        if(!"snapshot".equals(method))return null;
        int caller=Binder.getCallingUid();
        Context ctx=getContext();
        ProviderInfo pi=ctx.getPackageManager().resolveContentProvider("media",0);
        if(caller<0||caller>=100000||pi==null||pi.applicationInfo==null||pi.applicationInfo.uid!=caller)
            throw new SecurityException("MediaProvider only");
        Bundle result=new Bundle();result.putString("config",confirmed(ctx).encode());return result;
    }
    @Override public String getType(Uri uri){return null;}
    @Override public Cursor query(Uri u,String[] p,String s,String[] a,String o){return null;}
    @Override public int delete(Uri u,String s,String[] a){throw new UnsupportedOperationException();}
    @Override public int update(Uri u,ContentValues c,String s,String[] a){throw new UnsupportedOperationException();}
    @Override public Uri insert(Uri u,ContentValues c){throw new UnsupportedOperationException();}
}
