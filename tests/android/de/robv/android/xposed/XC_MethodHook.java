package de.robv.android.xposed;
public abstract class XC_MethodHook {
    public static final class Unhook {}
    public static class MethodHookParam {
        public Object[] args;
        public Object thisObject,result;
        public Throwable throwable;
        boolean returnEarly;
        public void setResult(Object r){result=r;returnEarly=true;}
        public void setThrowable(Throwable t){throwable=t;returnEarly=true;}
        public boolean hasThrowable(){return throwable!=null;}
        public Object getResult(){return result;}
    }
    protected void beforeHookedMethod(MethodHookParam p){}
    protected void afterHookedMethod(MethodHookParam p){}
}
