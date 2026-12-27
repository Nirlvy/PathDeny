package io.github.nirlvy.pathdeny;

import android.content.*;
import android.net.Uri;
import android.os.*;
import android.system.OsConstants;
import android.util.Log;
import java.lang.reflect.*;
import java.util.*;
import java.util.concurrent.Callable;
import java.util.concurrent.atomic.AtomicBoolean;
import de.robv.android.xposed.*;
import de.robv.android.xposed.callbacks.XC_LoadPackage;

/** Only runs in the selected media provider APK. No global framework or file API hooks. */
public final class Entry implements IXposedHookLoadPackage {
    private static final Set<String> HOSTS=new HashSet<>(Arrays.asList("com.android.providers.media.module",
        "com.google.android.providers.media.module","com.android.providers.media"));
    private static final AtomicBoolean loaded=new AtomicBoolean();
    private static final AtomicBoolean bootstrapping=new AtomicBoolean();
    private static final Gate gate=new Gate();
    private static final long SESSION=SystemClock.elapsedRealtimeNanos();
    private static volatile int mask;
    private static volatile DeletionHooks deletes;
    private static volatile String host="";
    private static final String TAG="PathDeny";
    static final int FUSE_CREATE=1, FUSE_DIR=2, FUSE_RENAME=8, MEDIA_PATH=32;
    private static final int CTL=100, INIT=101, FILE=102, DIR=103, MOVE=105, DB_PATH=107, LEGACY_DIR=108;
    private static final long MAX_RETRY_MS=300000;
    private static int mk=3,rm=4;
    @Override public void handleLoadPackage(XC_LoadPackage.LoadPackageParam p){
        if(!HOSTS.contains(p.packageName)||android.os.Process.myUid()/100000!=0)return;
        try{
            Class<?> c=Class.forName("com.android.providers.media.MediaProvider",false,p.classLoader);
            if(!loaded.compareAndSet(false,true))return;
            host=p.packageName;
            mk=constant(c,"DIRECTORY_ACCESS_FOR_CREATE",3);
            rm=constant(c,"DIRECTORY_ACCESS_FOR_DELETE",4);
            install(c,CTL,0,"call",Bundle.class,String.class,String.class,Bundle.class);
            install(c,INIT,0,"onCreate",boolean.class);
            install(c,FILE,FUSE_CREATE,"insertFileIfNecessaryForFuse",int.class,String.class,int.class);
            installDirectories(c);
            install(c,MOVE,FUSE_RENAME,"renameForFuse",int.class,String.class,String.class,int.class);
            install(c,DB_PATH,MEDIA_PATH,"ensureFileColumns",void.class,int.class,Uri.class,Bundle.class,ContentValues.class,boolean.class,String.class);
            deletes=new DeletionHooks(c,gate);deletes.install();
            Log.i(TAG,"MediaProvider hooks="+(mask|deletes.bits())+" "+deletes.details());
        }catch(Throwable x){Log.w(TAG,"MediaProvider init: "+x.getClass().getSimpleName());}
    }
    private static int constant(Class<?> type,String name,int fallback){
        try{Field f=type.getDeclaredField(name);f.setAccessible(true);return f.getInt(null);}catch(Throwable e){return fallback;}
    }
    static void installDirectories(Class<?> c){
        install(c,DIR,FUSE_DIR,"isDirAccessAllowedForFuse",int.class,String.class,int.class,int.class);
        install(c,LEGACY_DIR,FUSE_DIR,"isDirectoryCreationOrDeletionAllowedForFuse",int.class,String.class,int.class,boolean.class);
    }
    private static void install(Class<?> c,int op,int bit,String name,Class<?> result,Class<?>... args){
        try{
            Method m=c.getDeclaredMethod(name,args);
            if(m.getReturnType()!=result||Modifier.isAbstract(m.getModifiers())||Modifier.isStatic(m.getModifiers())||
                m.isBridge()||m.isSynthetic())return;
            m.setAccessible(true);
            if(XposedBridge.hookMethod(m,new Callback(op))==null)return;
            mask|=bit;
        }catch(NoSuchMethodException ignored){}
        catch(Throwable x){Log.w(TAG,"Unavailable "+name+" "+x.getClass().getSimpleName());}
    }
    private static void initial(Context c){
        if(!bootstrapping.compareAndSet(false,true))return;
        // Never start another app or touch storage synchronously from a FUSE worker.
        Thread t=new Thread(()->{
            DeletionHooks d=deletes;
            if(d!=null&&(d.bits()&DeletionHooks.DIRECT)==0)d.install();
            retryInitialSnapshot(gate,()->{
                try(ContentProviderClient source=c.getContentResolver().acquireUnstableContentProviderClient(Uri.parse("content://"+Policy.AUTH))){
                    if(source==null)throw new IllegalStateException();
                    Bundle snapshot=source.call("snapshot",null,null);
                    return snapshot==null?null:snapshot.getString("config");
                }
            },Thread::sleep);
        },"PathDeny-init");t.setDaemon(true);t.start();
    }
    interface RetryPause {void sleep(long millis) throws InterruptedException;}
    static void retryInitialSnapshot(Gate target,Callable<String> snapshot,RetryPause pause){
        long wait=2000;
        try{
            while(target.policy.get()==Policy.EMPTY){
                try{
                    Policy loaded=Policy.parse(snapshot.call());
                    target.policy.compareAndSet(Policy.EMPTY,loaded);
                    return;
                }catch(InterruptedException stop){throw stop;}
                catch(Exception unavailable){
                    Log.w(TAG,"Rules snapshot unavailable "+unavailable.getClass().getSimpleName()+
                        "; retry in "+wait/1000+"s");
                }
                if(target.policy.get()!=Policy.EMPTY)return;
                pause.sleep(wait);
                wait=Math.min(wait*2,MAX_RETRY_MS);
            }
        }catch(InterruptedException stop){Thread.currentThread().interrupt();}
    }
    private static Bundle bridge(ContentProvider provider,String action,Bundle in){
        Bundle out=new Bundle();
        // getCallingPackage() is checked by ContentProvider against the Binder UID.
        if(!Policy.APP.equals(provider.getCallingPackage())||in==null)return out;
        int uid=Binder.getCallingUid();
        if(uid<0||uid>=100000)return out;
        String nonce=in.getString("nonce");
        if("sync".equals(action)){
            Policy p=Policy.parse(in.getString("config"));gate.policy.set(p);
        }else if("begin".equals(action)){
            gate.beginTrial(nonce,uid,SystemClock.elapsedRealtime());
        }else if("finish".equals(action)){
            Gate.Trial trial=gate.finishTrial(nonce,uid);
            if(trial!=null){
                out.putInt("flags",trial.flags.get());out.putString("deleteVia",trial.deleteVia);
            }
        }else if(!"ping".equals(action))return out;
        DeletionHooks d=deletes;
        out.putInt("protocol",1);out.putInt("rulesVersion",Policy.RULES_VERSION);out.putInt("mask",mask|(d==null?0:d.bits()));out.putString("host",host);
        out.putString("deleteInfo",d==null?"删除接口尚未初始化":d.details());
        out.putLong("session",SESSION);out.putLong("hits",gate.denied.get());out.putString("last",gate.last);
        out.putString("config",gate.policy.get().encode());return out;
    }
    static boolean primaryMedia(Uri uri){
        if(uri==null||!"content".equals(uri.getScheme())||!"media".equals(uri.getAuthority()))return false;
        List<String> segments=uri.getPathSegments();
        if(segments.size()<2)return false;
        String volume=segments.get(0);
        return "external_primary".equals(volume)||"external".equals(volume);
    }
    private static String requestedPath(Uri uri,ContentValues cv,String currentPath){
        if(uri==null||cv==null)return null;
        String target=cv.getAsString("_data");
        if(target!=null&&!target.isEmpty())return target;
        if(!primaryMedia(uri))return null;
        if(currentPath!=null&&Policy.relative(currentPath)==null)return null;
        Integer user=cv.getAsInteger("_user_id");
        if(user!=null&&user!=0)return null;
        String rel=cv.getAsString("relative_path"),name=cv.getAsString("_display_name");
        if(rel==null||rel.isEmpty()||name==null||name.isEmpty()||name.indexOf('/')>=0||
            ".".equals(name)||"..".equals(name))return null;
        // Reuse the lexical normalizer for both the preflight and resolved path.
        String path=Policy.relative(Policy.BASE+"/"+rel+"/"+name);
        return path==null?null:Policy.BASE+path;
    }
    private static final class Callback extends XC_MethodHook {
        final int op;
        Callback(int what){op=what;}
        @Override protected void beforeHookedMethod(MethodHookParam p){
            Object[] a=p.args;
            try{
                if(op==CTL){
                    if(Policy.METHOD.equals(a[0]))p.setResult(bridge((ContentProvider)p.thisObject,(String)a[1],(Bundle)a[2]));
                    return;
                }
                if(op==INIT)return;
                long now=SystemClock.elapsedRealtime();
                if(op==DB_PATH){
                    // For explicit MediaStore paths check the requested name before parent creation.
                    String target=requestedPath((Uri)a[1],(ContentValues)a[3],(String)a[5]);
                    if(target!=null)checkTarget(p,target);
                    return;
                }
                int kind;
                if(op==FILE)kind=Policy.CREATE;
                else if(op==MOVE)kind=Policy.RENAME;
                else if(op==DIR){
                    int access=(Integer)a[2];if(access!=mk&&access!=rm)return;
                    kind=access==mk?Policy.MKDIR:Policy.RMDIR;
                }else if(op==LEGACY_DIR)kind=(Boolean)a[2]?Policy.MKDIR:Policy.RMDIR;
                else return;
                if(gate.block(kind,(String)a[0],op==MOVE?(String)a[1]:null,(Integer)a[op==MOVE?2:1],now))
                    p.setResult(OsConstants.EACCES);
            }catch(RuntimeException ex){if(op==CTL&&Policy.METHOD.equals(a[0]))p.setResult(Bundle.EMPTY);}
        }
        private void checkTarget(MethodHookParam p,String dst){
            String src=(String)p.args[5];
            String path=Policy.relative(dst);
            if(dst.equals(src)||path!=null&&path.equals(Policy.relative(src)))return;
            int type=src==null?Policy.CREATE:Policy.RENAME;
            if(gate.block(type,src==null?dst:src,src==null?null:dst,-1,SystemClock.elapsedRealtime()))
                p.setThrowable(new SecurityException("PathDeny: blocked"));
        }
        @Override protected void afterHookedMethod(MethodHookParam p){
            if(p.hasThrowable())return;
            try{
                if(op==INIT&&Boolean.TRUE.equals(p.getResult())){
                    Context c=((ContentProvider)p.thisObject).getContext();if(c!=null)initial(c);
                }
                if(op==DB_PATH){
                    ContentValues cv=(ContentValues)p.args[3];
                    String path=cv==null?null:cv.getAsString("_data");
                    if(path!=null)checkTarget(p,path);
                }
            }catch(RuntimeException ignored){}
        }
    }
}
