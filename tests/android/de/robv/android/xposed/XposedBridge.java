package de.robv.android.xposed;
import java.lang.reflect.Member;
import java.lang.reflect.Method;
import java.util.*;
public final class XposedBridge {
    public static final Map<Method,XC_MethodHook> hooks=new HashMap<>();
    public static String reject="";
    public static int registrations;
    public static void reset(){hooks.clear();reject="";registrations=0;}
    public static XC_MethodHook.Unhook hookMethod(Member m,XC_MethodHook h){
        if(m.getName().equals(reject))throw new IllegalArgumentException("registration failed");
        hooks.put((Method)m,h);registrations++;return new XC_MethodHook.Unhook();
    }
    public static boolean hooked(String method){return hooks.keySet().stream().anyMatch(m->m.getName().equals(method));}
    public static Object invoke(String method,Object...args){return invokeOn(null,method,args);}
    public static Object invokeOn(Object instance,String method,Object...args){
        return invokeWithOriginal(instance,method,()->{},args);
    }
    public static Object invokeWithOriginal(Object instance,String method,Runnable original,Object...args){
        XC_MethodHook.MethodHookParam p=new XC_MethodHook.MethodHookParam();
        p.args=args;p.thisObject=instance;
        XC_MethodHook cb=hooks.entrySet().stream()
            .filter(e->e.getKey().getName().equals(method)&&e.getKey().getParameterCount()==args.length)
            .map(Map.Entry::getValue).findFirst().orElseThrow(()->new AssertionError(method));
        cb.beforeHookedMethod(p);
        if(!p.returnEarly)original.run();
        cb.afterHookedMethod(p);
        return p.hasThrowable()?p.throwable:p.result;
    }
}
