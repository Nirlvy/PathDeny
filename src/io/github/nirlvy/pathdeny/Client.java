package io.github.nirlvy.pathdeny;

import android.content.*;
import android.content.pm.ProviderInfo;
import android.net.Uri;
import android.os.Bundle;
import android.os.Environment;
import java.io.*;
import java.nio.file.Files;
import java.util.*;

final class Client {
    private final Context c;
    private volatile Verification latest;
    static final class Verification {
        final long session;
        final int passed;
        final boolean removed;
        final String via;
        Verification(long token,int actual,int observed,boolean removed,String via){
            session=token;passed=actual&observed&62;this.removed=removed;this.via=via;
        }
        boolean deletePassed(){return (passed&4)!=0&&!removed;}
        String deletion(){
            if(removed)return "测试文件被删除，未拦住";
            if(!deletePassed())return "未验证，未同时确认命中和文件保留";
            return "通过"+(via.isEmpty()?"":"  ·  "+via);
        }
        String reportText(){
            return Integer.bitCount(passed)+" / 5 通过\n\n新建文件　"+report(2,passed)+"\n创建目录　"+report(16,passed)
                +"\n改名移入　"+report(8,passed)+"\n删除文件　"+deletion()+"\n删除目录　"+report(32,passed)
                +"\n\n只验证本应用在 Download 下的普通文件操作。";
        }
    }
    static final class Status {
        boolean connected,same,old;
        int hooks;
        long hits,session;
        Verification test;
        String host="media",reason="",last="",deleteInfo="";
        boolean canTest(){return connected&&same&&!old;}
        boolean ready(){return canTest()&&(hooks&15)==15;}
        boolean direct(){return (hooks&DeletionHooks.DIRECT)!=0;}
        boolean fallback(){return (hooks&(DeletionHooks.UNCHECKED|DeletionHooks.INVALIDATE|DeletionHooks.EXACT_QUERY))!=0;}
        String routes(){
            List<String> active=new ArrayList<>();
            if((hooks&DeletionHooks.UNCHECKED)!=0)active.add("直接删除");
            if((hooks&DeletionHooks.EXACT_QUERY)!=0)active.add("按路径删除");
            if((hooks&DeletionHooks.INVALIDATE)!=0)active.add("文件清理");
            return active.isEmpty()?"无":String.join("、",active);
        }
    }
    Client(Context ctx){c=ctx.getApplicationContext();}
    Bundle call(String action,String data,String nonce){
        Bundle options=new Bundle();
        if(data!=null)options.putString("config",data);
        if(nonce!=null)options.putString("nonce",nonce);
        Bundle r;
        try(ContentProviderClient media=c.getContentResolver().acquireUnstableContentProviderClient(Uri.parse("content://media"))){
            if(media==null)throw new IllegalStateException("媒体存储不可用");
            r=media.call(Policy.METHOD,action,options);
        }catch(android.os.RemoteException e){throw new IllegalStateException("媒体存储连接已中断",e);}
        if(r==null||r.getInt("protocol")!=1)throw new IllegalStateException("未收到模块回应");
        return r;
    }
    Status sync(Policy p){
        Status s=new Status();
        try{
            ProviderInfo pi=c.getPackageManager().resolveContentProvider("media",0);
            if(pi!=null)s.host=pi.packageName;
            String data=p.encode();
            Bundle r=call("sync",data,null);
            s.connected=true;s.hooks=r.getInt("mask");s.host=r.getString("host",s.host);
            s.old=r.getInt("rulesVersion")<3;s.same=!s.old&&data.equals(r.getString("config"));s.last=r.getString("last","");
            s.hits=r.getLong("hits");s.session=r.getLong("session");s.deleteInfo=r.getString("deleteInfo","");
            Verification result=latest;
            if(s.canTest()&&s.session!=0&&result!=null&&s.session==result.session)s.test=result;
        }catch(RuntimeException e){s.reason=e.getClass().getSimpleName();}
        return s;
    }
    static File root(){return Environment.getExternalStorageDirectory();}
    static boolean userZero(){try {return Policy.BASE.equals(root().getAbsolutePath());}catch(RuntimeException unavailable){return false;}}
    static boolean permission(){try {return Environment.isExternalStorageManager();}catch(RuntimeException unavailable){return false;}}
    static String cleanNonce(){return UUID.randomUUID().toString().replace("-","");}
    static String report(int expected,int got){
        return (expected&got)==expected?"通过":"未验证";
    }
    String check(Policy policy){
        if(!userZero()||!permission())return "请在主用户中允许所有文件访问权限，再运行自检。";
        latest=null;
        Status s=sync(policy);
        if(!s.canTest())return "模块尚未同步，请在接入与诊断中检查版本和作用域。";
        if(!policy.enabled)return "请先启用拦截。";
        String nonce=cleanNonce();
        File dir=new File(root(),"Download");
        if(!dir.isDirectory())return "Download 目录不存在，自检未执行。";
        String prefix="PathDeny-"+nonce;
        File temp=new File(dir,prefix+"-control"),file=new File(dir,prefix+"-file"),folder=new File(dir,prefix+"-dir"),
            keep=new File(dir,prefix+"-keep"),safe=new File(dir,prefix+"-safe"),move=new File(dir,prefix+"-move");
        List<File> mine=new ArrayList<>();
        boolean started=false;
        try{
            for(File f:new File[]{file,folder,keep,safe,move,temp})if(f.exists())return "随机名称冲突，请重新测试。";
            if(!temp.createNewFile())return "对照文件无法创建。";mine.add(temp);
            if(!keep.createNewFile())return "测试文件无法创建。";mine.add(keep);
            if(!safe.mkdir())return "测试目录无法创建，请确认 Download 允许写入。";mine.add(safe);
            call("begin",null,nonce);started=true;
            int actual=0;
            try{if(file.createNewFile())mine.add(file);else if(!file.exists())actual|=2;}
            catch(IOException e){if(!file.exists())actual|=2;}
            if(folder.mkdir())mine.add(folder);else if(!folder.exists())actual|=16;
            boolean removed;
            try{removed=keep.delete()||!keep.exists();}
            catch(SecurityException blocked){removed=!keep.exists();}
            if(!removed)actual|=4;
            if(!safe.delete()&&safe.isDirectory())actual|=32;
            if(temp.renameTo(move))mine.add(move);else if(temp.exists()&&!move.exists())actual|=8;
            Bundle reply=call("finish",null,nonce);started=false;
            if(reply.getLong("session")!=s.session)return "测试中媒体存储已重启，请重新自检。";
            Verification result=new Verification(s.session,actual,reply.getInt("flags"),removed,reply.getString("deleteVia",""));
            latest=result;
            return result.reportText();
        }catch(Exception e){return "自检中断 · "+e.getClass().getSimpleName()+"\n请检查 Download 的写入权限与当前规则。";}
        finally{
            if(started)try{call("finish",null,nonce);}catch(Exception ignored){}
            for(File f:mine)try{Files.deleteIfExists(f.toPath());}catch(Exception ignored){}
        }
    }
}
