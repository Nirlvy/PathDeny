package de.robv.android.xposed;
import java.lang.reflect.Member;
import java.util.*;
public final class XposedBridge {
    public static final Map<String,XC_MethodHook> hooks=new HashMap<>();
    public static String reject="";
    public static int registrations;
    public static void reset(){hooks.clear();reject="";registrations=0;}
    public static XC_MethodHook.Unhook hookMethod(Member m,XC_MethodHook h){
        if(m.getName().equals(reject))throw new IllegalArgumentException("registration failed");
        hooks.put(m.getName(),h);registrations++;return new XC_MethodHook.Unhook();
    }
    public static Object invoke(String method,Object...args){return invokeOn(null,method,args);}
    public static Object invokeOn(Object instance,String method,Object...args){
        XC_MethodHook.MethodHookParam p=new XC_MethodHook.MethodHookParam();
        p.args=args;p.thisObject=instance;
        XC_MethodHook cb=Objects.requireNonNull(hooks.get(method),method);cb.beforeHookedMethod(p);cb.afterHookedMethod(p);
        return p.hasThrowable()?p.throwable:p.result;
    }
}
