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
        int passedCount(){return Integer.bitCount(removed?passed&~4:passed);}
        boolean allPassed(){return passedCount()==5;}
        String deletion(){
            if(removed)return "未拦住";
            return deletePassed()?"通过":"未验证";
        }
        String reportText(){
            return passedCount()+" / 5 项通过\n\n新建文件　"+report(2,passed)+"\n新建目录　"+report(16,passed)
                +"\n改名移入　"+report(8,passed)+"\n删除文件　"+deletion()+"\n删除目录　"+report(32,passed)
                +(allPassed()?"\n\n已验证下载文件夹中的测试操作。":"\n\n请查看状态后重新自检。");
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
            // An old MediaProvider process cannot decode wildcard records.
            Bundle r=call("ping",null,null);
            s.old=r.getInt("rulesVersion")<Policy.RULES_VERSION;
            if(!s.old)r=call("sync",data,null);
            s.connected=true;s.hooks=r.getInt("mask");s.host=r.getString("host",s.host);
            s.same=!s.old&&data.equals(r.getString("config"));s.last=r.getString("last","");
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
        if(!userZero())return "请切回手机的主用户，再运行自检。";
        if(!permission())return "请开启文件访问权限，再运行自检。";
        latest=null;
        Status s=sync(policy);
        if(!s.canTest())return "暂时无法运行自检，请打开「查看状态」。";
        if(!policy.enabled)return "请先启用拦截。";
        String nonce=cleanNonce();
        File dir=new File(root(),"Download");
        if(!dir.isDirectory())return "请先在文件管理器中创建下载文件夹（Download），再运行自检。";
        String prefix="PathDeny-"+nonce;
        File temp=new File(dir,prefix+"-control"),file=new File(dir,prefix+"-file"),folder=new File(dir,prefix+"-dir"),
            keep=new File(dir,prefix+"-keep"),safe=new File(dir,prefix+"-safe"),move=new File(dir,prefix+"-move");
        List<File> mine=new ArrayList<>();
        boolean started=false;
        try{
            for(File f:new File[]{file,folder,keep,safe,move,temp})if(f.exists())return "请重新运行自检。";
            if(!temp.createNewFile())return "无法创建自检文件，请检查设备剩余空间和文件访问权限。";mine.add(temp);
            if(!keep.createNewFile())return "无法创建自检文件，请检查设备剩余空间和文件访问权限。";mine.add(keep);
            if(!safe.mkdir())return "无法创建自检目录，请检查设备剩余空间和文件访问权限。";mine.add(safe);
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
            if(reply.getLong("session")!=s.session)return "自检已中断，请重新运行。";
            Verification result=new Verification(s.session,actual,reply.getInt("flags"),removed,reply.getString("deleteVia",""));
            latest=result;
            return result.reportText();
        }catch(Exception e){return "自检已中断，请打开「查看状态」重新检测。";}
        finally{
            if(started)try{call("finish",null,nonce);}catch(Exception ignored){}
            for(File f:mine)try{Files.deleteIfExists(f.toPath());}catch(Exception ignored){}
        }
    }
}
