package io.github.nirlvy.pathdeny;

import android.content.*;
import android.net.Uri;
import android.os.*;
import android.system.OsConstants;
import android.util.Log;
import java.lang.reflect.*;
import java.util.*;
import java.util.concurrent.atomic.AtomicBoolean;
import de.robv.android.xposed.*;
import de.robv.android.xposed.callbacks.XC_LoadPackage;

/** Only runs in the selected media provider APK. No global framework or file API hooks. */
public final class Entry implements IXposedHookLoadPackage {
    private static final Set<String> HOSTS=new HashSet<>(Arrays.asList("com.android.providers.media.module",
        "com.google.android.providers.media.module","com.android.providers.media"));
    private static final AtomicBoolean loaded=new AtomicBoolean();
    private static final Gate gate=new Gate();
    private static final long SESSION=SystemClock.elapsedRealtimeNanos();
    private static volatile int mask;
    private static volatile DeletionHooks deletes;
    private static volatile String host="";
    private static final String TAG="PathDeny";
    private static final int CTL=100, INIT=101, FILE=102, DIR=103, MOVE=105, DB_PATH=107;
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
            install(c,FILE,1,"insertFileIfNecessaryForFuse",int.class,String.class,int.class);
            install(c,DIR,2,"isDirAccessAllowedForFuse",int.class,String.class,int.class,int.class);
            install(c,MOVE,8,"renameForFuse",int.class,String.class,String.class,int.class);
            install(c,DB_PATH,32,"ensureFileColumns",void.class,int.class,Uri.class,Bundle.class,ContentValues.class,boolean.class,String.class);
            deletes=new DeletionHooks(c,gate);deletes.install();
            Log.i(TAG,"MediaProvider hooks="+(mask|deletes.bits())+" "+deletes.details());
        }catch(Throwable x){Log.w(TAG,"MediaProvider init: "+x.getClass().getSimpleName());}
    }
    private static int constant(Class<?> type,String name,int fallback){
        try{Field f=type.getDeclaredField(name);f.setAccessible(true);return f.getInt(null);}catch(Throwable e){return fallback;}
    }
    private static void install(Class<?> c,int op,int bit,String name,Class<?> result,Class<?>... args){
        try{
            Method m=c.getDeclaredMethod(name,args);
            if(m.getReturnType()!=result)return;
            m.setAccessible(true);
            if(XposedBridge.hookMethod(m,new Callback(op))==null)return;
            mask|=bit;
        }catch(Throwable x){Log.w(TAG,"Unavailable "+name+" "+x.getClass().getSimpleName());}
    }
    private static void initial(Context c){
        // Never start another app or touch storage synchronously from a FUSE worker.
        Thread t=new Thread(()->{
            DeletionHooks d=deletes;
            if(d!=null&&(d.bits()&DeletionHooks.DIRECT)==0)d.install();
            for(int wait:new int[]{0,2000,10000,30000}){
                if(gate.policy.get()!=Policy.EMPTY)return;
                try{
                    if(wait!=0)Thread.sleep(wait);
                    Bundle r;
                    try(ContentProviderClient source=c.getContentResolver().acquireUnstableContentProviderClient(Uri.parse("content://"+Policy.AUTH))){
                        r=source==null?null:source.call("snapshot",null,null);
                    }
                    if(r!=null){
                        gate.policy.compareAndSet(Policy.EMPTY,Policy.parse(r.getString("config")));
                        return;
                    }
                }catch(Exception ignored){}
            }
            Log.w(TAG,"Open PathDeny to sync configuration");
        },"PathDeny-init");t.setDaemon(true);t.start();
    }
    private static Bundle bridge(ContentProvider provider,String action,Bundle in){
        Bundle out=new Bundle();
        // getCallingPackage() is checked by ContentProvider against the Binder UID.
        if(!Policy.APP.equals(provider.getCallingPackage())||in==null)return out;
        int uid=Binder.getCallingUid();
        if(uid/100000!=0)return out;
        String nonce=in.getString("nonce");
        if("sync".equals(action)){
            Policy p=Policy.parse(in.getString("config"));gate.policy.set(p);
        }else if("begin".equals(action)){
            gate.trial=new Gate.Trial(nonce,uid,SystemClock.elapsedRealtime());
        }else if("finish".equals(action)){
            Gate.Trial trial=gate.trial;
            if(trial!=null&&trial.issuer==uid&&trial.base.equals("/Download/PathDeny-"+nonce)){
                out.putInt("flags",trial.flags.get());out.putString("deleteVia",trial.deleteVia);gate.trial=null;
            }
        }else if(!"ping".equals(action))return out;
        DeletionHooks d=deletes;
        out.putInt("protocol",1);out.putInt("rulesVersion",Policy.RULES_VERSION);out.putInt("mask",mask|(d==null?0:d.bits()));out.putString("host",host);
        out.putString("deleteInfo",d==null?"删除接口尚未初始化":d.details());
        out.putLong("session",SESSION);out.putLong("hits",gate.denied.get());out.putString("last",gate.last);
        out.putString("config",gate.policy.get().encode());return out;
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
                    Uri uri=(Uri)a[1];ContentValues cv=(ContentValues)a[3];
                    if(uri==null||cv==null)return;
                    String target=cv.getAsString("_data"),rel=cv.getAsString("relative_path"),name=cv.getAsString("_display_name");
                    if((target==null||target.isEmpty())&&rel!=null&&name!=null&&
                        ("external_primary".equals(uri.getPathSegments().get(0))||"external".equals(uri.getPathSegments().get(0)))){
                        if(rel.endsWith("/"))rel=rel.substring(0,rel.length()-1);
                        target=Policy.BASE+"/"+(rel.isEmpty()?"":rel+"/")+name;
                    }
                    if(target!=null)checkTarget(p,target);
                    return;
                }
                int kind;
                if(op==FILE)kind=Policy.CREATE;
                else if(op==MOVE)kind=Policy.RENAME;
                else if(op==DIR){
                    int access=(Integer)a[2];if(access!=mk&&access!=rm)return;
                    kind=access==mk?Policy.MKDIR:Policy.RMDIR;
                }else return;
                if(gate.block(kind,(String)a[0],op==MOVE?(String)a[1]:null,(Integer)a[op==MOVE?2:1],now))
                    p.setResult(OsConstants.EACCES);
            }catch(RuntimeException ex){if(op==CTL&&Policy.METHOD.equals(a[0]))p.setResult(Bundle.EMPTY);}
        }
        private void checkTarget(MethodHookParam p,String dst){
            String src=(String)p.args[5];if(dst.equals(src))return;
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
                    String path=((ContentValues)p.args[3]).getAsString("_data");
                    if(path!=null)checkTarget(p,path);
                }
            }catch(RuntimeException ignored){}
        }
    }
}
