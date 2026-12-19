package de.robv.android.xposed;
public abstract class XC_MethodHook {
    public static final class Unhook {}
    public static class MethodHookParam {
        public Object[] args;
        public Object thisObject,result;
        public Throwable throwable;
        public void setResult(Object r){result=r;}
        public void setThrowable(Throwable t){throwable=t;}
        public boolean hasThrowable(){return throwable!=null;}
        public Object getResult(){return result;}
    }
    protected void beforeHookedMethod(MethodHookParam p){}
    protected void afterHookedMethod(MethodHookParam p){}
}
