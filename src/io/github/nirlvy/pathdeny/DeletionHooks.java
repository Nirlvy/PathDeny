package io.github.nirlvy.pathdeny;

import android.content.ContentResolver;
import android.net.Uri;
import android.os.Bundle;
import android.os.SystemClock;
import android.system.OsConstants;
import de.robv.android.xposed.XC_MethodHook;
import de.robv.android.xposed.XposedBridge;
import java.io.File;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;

/** Only MediaProvider methods. No hooks on java.io.File, libc, individual apps or system_server. */
final class DeletionHooks {
    static final int DIRECT=4, MEDIA=16, UNCHECKED=64, INVALIDATE=128, EXACT_QUERY=256;
    private static final Pattern DATA_EQUALS=Pattern.compile(
        "(?i)\\s*(?:_data\\s*=\\s*\\?|\\(\\s*_data\\s*=\\s*\\?\\s*\\))\\s*");
    private final Gate gate;
    private final Set<Method> active=new HashSet<>();
    private final Class<?> provider;
    private volatile String detail="";
    private volatile int bits;

    DeletionHooks(Class<?> provider, Gate gate){
        this.provider=provider;this.gate=gate;
    }
    int bits(){return bits;}
    String details(){return detail;}
    private static String signature(Method m){
        StringBuilder b=new StringBuilder(m.getName()).append('(');
        for(Class<?> t:m.getParameterTypes()){
            if(b.charAt(b.length()-1)!='(')b.append(", ");
            b.append(t.getSimpleName());
        }
        return b.append(") → ").append(m.getReturnType().getSimpleName()).toString();
    }
    private static void line(StringBuilder b,String msg){
        if(b.length()>1100)return;
        if(b.length()!=0)b.append('\n');
        b.append(msg);
    }
    private void exact(StringBuilder log,int kind,String name,Class<?> result,Field uid,Class<?>... types){
        try{
            Method m=provider.getDeclaredMethod(name,types);
            int modifiers=m.getModifiers();
            boolean legacyStatic=kind==UNCHECKED&&types.length==1;
            if(m.getReturnType()!=result||Modifier.isAbstract(modifiers)||Modifier.isStatic(modifiers)!=legacyStatic||
                m.isBridge()||m.isSynthetic()){
                line(log,"不支持的签名  "+signature(m));return;
            }
            if(!active.contains(m)){
                m.setAccessible(true);
                if(XposedBridge.hookMethod(m,new Callback(m,kind,uid))==null){
                    line(log,"未注册  "+signature(m));return;
                }
                active.add(m);bits|=kind;
            }
            if(kind==DIRECT)line(log,"主入口已注册  "+signature(m));
        }catch(NoSuchMethodException ignore){}
        catch(Throwable e){line(log,name+"  "+e.getClass().getSimpleName());}
    }
    private static Field identityUid(Class<?> identity){
        try{
            Field uid=identity.getDeclaredField("uid");
            if(uid.getType()!=int.class||Modifier.isStatic(uid.getModifiers()))return null;
            uid.setAccessible(true);return uid;
        }catch(ReflectiveOperationException|RuntimeException unavailable){return null;}
    }
    synchronized void install(){
        StringBuilder log=new StringBuilder();
        // These signatures have known path arguments and denial contracts.
        exact(log,DIRECT,"deleteFileForFuse",int.class,null,String.class,int.class);
        exact(log,DIRECT,"deleteFile",int.class,null,String.class,int.class);
        // Keep the exact vendor variants supported by previous releases.
        exact(log,DIRECT,"deleteFileForFuse",int.class,null,String.class,int.class,int.class,boolean.class);
        exact(log,DIRECT,"deleteFileForFuse",int.class,null,String.class,String.class,int.class);
        exact(log,DIRECT,"unlinkForFuse",boolean.class,null,int.class,String.class,File.class);
        exact(log,UNCHECKED,"deleteFileUnchecked",int.class,null,String.class);
        try{
            Class<?> identity=Class.forName("com.android.providers.media.LocalCallingIdentity",false,provider.getClassLoader());
            exact(log,UNCHECKED,"deleteFileUnchecked",int.class,identityUid(identity),String.class,identity);
        }catch(ClassNotFoundException ignored){}
        catch(LinkageError e){line(log,"LocalCallingIdentity  "+e.getClass().getSimpleName());}
        exact(log,MEDIA,"deleteIfAllowed",void.class,null,Uri.class,Bundle.class,String.class);
        exact(log,INVALIDATE,"deleteAndInvalidate",void.class,null,File.class);
        exact(log,INVALIDATE,"deleteAndInvalidate",void.class,null,Path.class);
        exact(log,EXACT_QUERY,"delete",int.class,null,Uri.class,String.class,String[].class);
        exact(log,EXACT_QUERY,"delete",int.class,null,Uri.class,Bundle.class);
        if((bits&DIRECT)==0)line(log,"未找到可用的 FUSE 文件删除入口");
        try{
            for(Method m:provider.getDeclaredMethods()){
                if(active.contains(m))continue;
                String n=m.getName().toLowerCase(Locale.ROOT);
                if(n.equals("deletefile")||n.equals("deletefileunchecked")||
                        n.contains("fuse")&&(n.contains("delet")||n.contains("unlink")||n.contains("removefile")))
                    line(log,"未注册的候选  "+signature(m));
            }
        }catch(Throwable e){line(log,"读取接口失败  "+e.getClass().getSimpleName());}
        detail=log.toString();
    }
    private static String queryPath(Object[] args){
        Uri uri=(Uri)args[0];
        if(!Entry.primaryMedia(uri)||uri.getEncodedQuery()!=null)return null;
        List<String> segments=uri.getPathSegments();
        // A single equality on a file collection identifies a path without a database lookup.
        if(segments.size()==2){
            if(!"file".equals(segments.get(1))&&!"downloads".equals(segments.get(1)))return null;
        }else if(segments.size()==3){
            String media=segments.get(1);
            if(!"media".equals(segments.get(2))||
                    !("audio".equals(media)||"images".equals(media)||"video".equals(media)))return null;
        }else return null;
        String where;
        String[] values;
        if(args.length==2){
            Bundle extras=(Bundle)args[1];
            if(extras==null)return null;
            where=extras.getString(ContentResolver.QUERY_ARG_SQL_SELECTION);
            values=extras.getStringArray(ContentResolver.QUERY_ARG_SQL_SELECTION_ARGS);
        }else{
            where=(String)args[1];
            values=(String[])args[2];
        }
        return where!=null&&where.length()<=64&&values!=null&&values.length==1&&DATA_EQUALS.matcher(where).matches()
            ?values[0]:null;
    }
    private static String invalidatePath(Object value){
        if(value instanceof File)return ((File)value).getPath();
        if(value instanceof Path)return value.toString();
        return null;
    }
    private static String soleAbsolutePath(String first,String second){
        boolean a=first!=null&&first.startsWith("/"),b=second!=null&&second.startsWith("/");
        return a==b?null:a?first:second;
    }

    private final class Callback extends XC_MethodHook {
        final String name;
        final int kind;
        final Field identityUid;
        final boolean directUid,booleanDenial,twoStrings;
        Callback(Method method,int kind,Field identityUid){
            name=method.getName();this.kind=kind;this.identityUid=identityUid;
            directUid=kind==DIRECT&&method.getParameterCount()==2;
            booleanDenial=method.getReturnType()==boolean.class;
            twoStrings=kind==DIRECT&&method.getParameterCount()==3&&!booleanDenial;
        }
        private int trialUid(Object[] args){
            if(gate.trial==null)return -1;
            if(directUid)return (Integer)args[1];
            if(identityUid!=null&&args[1]!=null)try{return identityUid.getInt(args[1]);}
            catch(IllegalAccessException ignored){}
            return -1;
        }
        @Override protected void beforeHookedMethod(MethodHookParam p){
            try{
                String path;
                switch(kind){
                    case EXACT_QUERY:path=queryPath(p.args);break;
                    case MEDIA:path=(String)p.args[2];break;
                    case INVALIDATE:path=invalidatePath(p.args[0]);break;
                    case DIRECT:
                        if(booleanDenial)path=invalidatePath(p.args[2]);
                        else if(twoStrings)path=soleAbsolutePath((String)p.args[0],(String)p.args[1]);
                        else path=(String)p.args[0];
                        break;
                    default:path=(String)p.args[0];
                }
                if(path==null||!gate.blockDelete(path,trialUid(p.args),SystemClock.elapsedRealtime(),name))return;
                if(kind==MEDIA||kind==EXACT_QUERY)p.setThrowable(new SecurityException("PathDeny: protected"));
                else if(kind==INVALIDATE)p.setResult(null);
                else if(booleanDenial)p.setResult(Boolean.FALSE);
                else p.setResult(OsConstants.EACCES);
            }catch(RuntimeException ignored){}
        }
    }
}
