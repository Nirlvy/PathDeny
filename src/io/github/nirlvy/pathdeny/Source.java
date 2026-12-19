package io.github.nirlvy.pathdeny;

import android.content.*;
import android.content.pm.ProviderInfo;
import android.database.Cursor;
import android.net.Uri;
import android.os.Binder;
import android.os.Bundle;

/** Read-only bootstrap for a newly started MediaProvider. No rules in public storage. */
public final class Source extends ContentProvider {
    static SharedPreferences prefs(Context ctx){
        return ctx.createDeviceProtectedStorageContext().getSharedPreferences("pathdeny",Context.MODE_PRIVATE);
    }
    static Policy current(Context ctx){
        return Policy.parse(prefs(ctx).getString("snapshot","1"));
    }
    @Override public boolean onCreate(){return true;}
    @Override public Bundle call(String method,String arg,Bundle extras){
        if(!"snapshot".equals(method))return null;
        int caller=Binder.getCallingUid();
        Context ctx=getContext();
        ProviderInfo pi=ctx.getPackageManager().resolveContentProvider("media",0);
        if(pi==null||pi.applicationInfo.uid!=caller)throw new SecurityException("MediaProvider only");
        Bundle result=new Bundle();result.putString("config",current(ctx).encode());return result;
    }
    @Override public String getType(Uri uri){return null;}
    @Override public Cursor query(Uri u,String[] p,String s,String[] a,String o){return null;}
    @Override public int delete(Uri u,String s,String[] a){throw new UnsupportedOperationException();}
    @Override public int update(Uri u,ContentValues c,String s,String[] a){throw new UnsupportedOperationException();}
    @Override public Uri insert(Uri u,ContentValues c){throw new UnsupportedOperationException();}
}
