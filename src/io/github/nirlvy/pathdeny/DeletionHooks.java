package io.github.nirlvy.pathdeny;

import android.net.Uri;
import android.os.Bundle;
import android.os.SystemClock;
import android.system.OsConstants;
import de.robv.android.xposed.XC_MethodHook;
import de.robv.android.xposed.XposedBridge;
import java.io.File;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.Set;

/** Only MediaProvider methods. No hooks on java.io.File, libc, individual apps or system_server. */
final class DeletionHooks {
    static final int DIRECT=4, MEDIA=16, UNCHECKED=64, INVALIDATE=128, EXACT_QUERY=256;
    private final Gate gate;
    private final Set<Method> active=new HashSet<>();
    private final Class<?> provider;
    private final Method callingUid;
    private volatile String detail="";
    private volatile int bits;

    DeletionHooks(Class<?> provider, Gate gate){
        this.provider=provider;this.gate=gate;
        Method identity=null;
        try{
            identity=provider.getDeclaredMethod("getCallingUidOrSelf");
            identity.setAccessible(true);
        }catch(Throwable ignored){}
        callingUid=identity;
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
    private static boolean directName(String name){
        return name.equals("deleteFileForFuse")||name.equals("unlinkForFuse")||name.equals("removeFileForFuse");
    }
    // A named path operation must carry a concrete path and a well-defined denial result.
    private static boolean supported(Method m,int kind){
        Class<?> ret=m.getReturnType();
        Class<?>[] types=m.getParameterTypes();
        if(Modifier.isAbstract(m.getModifiers())||m.isBridge()||m.isSynthetic())return false;
        if(kind==MEDIA||kind==INVALIDATE)return ret==void.class;
        if(kind==EXACT_QUERY)return ret==int.class;
        if(ret!=int.class&&ret!=boolean.class)return false;
        boolean path=false;
        for(Class<?> t:types)if(t==String.class||t==File.class||t==Path.class)path=true;
        return path;
    }
    private void attach(Method m,int kind,StringBuilder log){
        try{
            if(!supported(m,kind)){
                line(log,"不支持的签名  "+signature(m));return;
            }
            if(!active.contains(m)){
                m.setAccessible(true);
                if(XposedBridge.hookMethod(m,new Callback(m,kind))==null){
                    line(log,"未注册  "+signature(m));return;
                }
                active.add(m);bits|=kind;
            }
            if(kind==DIRECT)line(log,"主入口已注册  "+signature(m));
        }catch(Throwable e){line(log,m.getName()+"  "+e.getClass().getSimpleName());}
    }
    private void exact(StringBuilder log,int kind,String name,Class<?>... types){
        try{attach(provider.getDeclaredMethod(name,types),kind,log);}
        catch(NoSuchMethodException ignore){}
        catch(Throwable e){line(log,name+"  "+e.getClass().getSimpleName());}
    }
    synchronized void install(){
        StringBuilder log=new StringBuilder();
        // Look up the exact platform signature even if enumeration fails on an unrelated OEM class.
        exact(log,DIRECT,"deleteFileForFuse",String.class,int.class);
        exact(log,MEDIA,"deleteIfAllowed",Uri.class,Bundle.class,String.class);
        exact(log,INVALIDATE,"deleteAndInvalidate",File.class);
        exact(log,INVALIDATE,"deleteAndInvalidate",Path.class);
        exact(log,EXACT_QUERY,"delete",Uri.class,String.class,String[].class);
        try{
            for(Method m:provider.getDeclaredMethods()){
                String n=m.getName();
                if(directName(n)){
                    if(n.equals("deleteFileForFuse")&&java.util.Arrays.equals(m.getParameterTypes(),new Class<?>[]{String.class,int.class}))continue;
                    attach(m,DIRECT,log);
                }else if(n.equals("deleteFileUnchecked")){
                    attach(m,UNCHECKED,log);
                }else if(n.toLowerCase(java.util.Locale.ROOT).contains("fuse")
                        &&(n.toLowerCase(java.util.Locale.ROOT).contains("delet")||n.toLowerCase(java.util.Locale.ROOT).contains("unlink"))){
                    // Unknown vendor APIs are reported only, never hooked by a substring match.
                    line(log,"其他候选  "+signature(m));
                }
            }
        }catch(Throwable e){line(log,"读取接口失败  "+e.getClass().getSimpleName());}
        if((bits&DIRECT)==0&&log.length()==0)line(log,"未找到 deleteFileForFuse 方法");
        detail=log.toString();
    }
    static String queryPath(Object[] args){
        if(args.length!=3||!(args[0] instanceof Uri)||!(args[1] instanceof String)||!(args[2] instanceof String[]))return null;
        Uri uri=(Uri)args[0];
        if(!"media".equals(uri.getAuthority())||uri.getPathSegments().isEmpty())return null;
        String volume=uri.getPathSegments().get(0);
        if(!"external_primary".equals(volume)&&!"external".equals(volume))return null;
        String where=(String)args[1];String[] values=(String[])args[2];
        if(values.length!=1||where.length()>64)return null;
        where=where.replace(" ","").replace("\t","");
        return "_data=?".equalsIgnoreCase(where)||"(_data=?)".equalsIgnoreCase(where)?values[0]:null;
    }
    private static String pathOf(Object value){
        if(value instanceof String)return (String)value;
        if(value instanceof File)return ((File)value).getPath();
        if(value instanceof Path)return value.toString();
        return null;
    }
    private static String singlePath(Object[] args){
        String found=null;
        for(Object a:args){
            String candidate=pathOf(a);
            if(Policy.relative(candidate)==null)continue;
            if(found!=null&&!found.equals(candidate))return null;
            found=candidate;
        }
        return found;
    }
    // Identity is needed only for the app's temporary self-test. Normal protection is path-only.
    private int trialUid(int kind,Object receiver,Object[] args){
        if(gate.trial==null)return -1;
        if(kind==DIRECT){
            for(Object a:args)if(a instanceof Integer)return (Integer)a;
        }
        if(receiver!=null&&callingUid!=null)try{return (Integer)callingUid.invoke(receiver);}
        catch(Exception ignored){}
        return -1;
    }
    private final class Callback extends XC_MethodHook {
        final int kind;final String name;final Class<?> result;
        Callback(Method m,int type){kind=type;name=m.getName();result=m.getReturnType();}
        @Override protected void beforeHookedMethod(MethodHookParam p){
            try{
                String path=kind==EXACT_QUERY?queryPath(p.args):kind==MEDIA?(String)p.args[2]:singlePath(p.args);
                if(path==null)return;
                if(!gate.blockDelete(path,trialUid(kind,p.thisObject,p.args),SystemClock.elapsedRealtime(),name))return;
                if(kind==MEDIA||kind==EXACT_QUERY)p.setThrowable(new SecurityException("PathDeny: protected"));
                else if(kind==INVALIDATE)p.setResult(null);
                else if(result==boolean.class)p.setResult(Boolean.FALSE);
                else p.setResult(OsConstants.EACCES);
            }catch(RuntimeException ignored){}
        }
    }
}
