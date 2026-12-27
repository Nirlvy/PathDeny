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
                +"\n\n自检范围为 Download 中的文件操作。媒体库操作需另行验证。"
                +(allPassed()?"":"\n请查看状态后重新自检。");
        }
    }
    static final class Status {
        boolean connected,same,old,unreadable;
        int hooks;
        long hits,session;
        Verification test;
        String host="media",reason="",last="",deleteInfo="";
        boolean canTest(){return connected&&same&&!old;}
        boolean ready(){
            int fuse=Entry.FUSE_CREATE|Entry.FUSE_DIR|Entry.FUSE_RENAME|DeletionHooks.DIRECT;
            return canTest()&&(hooks&fuse)==fuse&&mediaReady();
        }
        boolean mediaReady(){
            return (hooks&Entry.MEDIA_PATH)!=0&&(hooks&(DeletionHooks.MEDIA|DeletionHooks.INVALIDATE))!=0;
        }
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
            // Only send rules to a module that understands the current matching semantics.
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
    static final class ProbePaths {
        final String nonce;
        final File control,file,folder,keep,safe,move;
        ProbePaths(File dir,String nonce){
            this.nonce=nonce;
            String prefix="PathDeny-"+nonce;
            control=new File(dir,prefix+"-control");
            file=new File(dir,prefix+"-file");
            folder=new File(dir,prefix+"-dir");
            keep=new File(dir,prefix+"-keep");
            safe=new File(dir,prefix+"-safe");
            move=new File(dir,prefix+"-move");
        }
        // Always check the user-0 Download namespace used by Gate.Trial.
        private static String logicalPath(File path){return Policy.BASE+"/Download/"+path.getName();}
        private static boolean denied(Policy p,int op,File path){
            return p.deny(op,logicalPath(path),null);
        }
        String conflict(Policy p){
            if(denied(p,Policy.CREATE,control)||denied(p,Policy.CREATE,keep)||denied(p,Policy.MKDIR,safe))
                return "准备";
            if(denied(p,Policy.CREATE,file)||denied(p,Policy.MKDIR,folder))return "新建";
            if(denied(p,Policy.DELETE,control)||denied(p,Policy.DELETE,file)||denied(p,Policy.DELETE,keep)||
                denied(p,Policy.DELETE,move)||denied(p,Policy.RMDIR,folder)||denied(p,Policy.RMDIR,safe))
                return "清理";
            if(p.deny(Policy.RENAME,logicalPath(control),logicalPath(move)))return "改名移入";
            return null;
        }
    }
    String check(Policy policy){
        if(!userZero())return "请切回手机的主用户，再运行自检。";
        if(!permission())return "请开启文件访问权限，再运行自检。";
        latest=null;
        Status s=sync(policy);
        if(!s.canTest())return "暂时无法运行自检，请打开「查看状态」。";
        if(!policy.enabled)return "请先启用拦截。";
        File dir=new File(root(),"Download");
        if(!dir.isDirectory())return "请先在文件管理器中创建下载文件夹（Download），再运行自检。";
        ProbePaths paths=new ProbePaths(dir,cleanNonce());
        String conflict=paths.conflict(policy);
        if(conflict!=null)return "Download 的现有规则会拦截自检"+conflict+"。请检查相关规则后重试。";
        List<File> mine=new ArrayList<>();
        List<String> failed=new ArrayList<>();
        String report;
        try{
            report=runProbe(paths,s.session,mine);
        }finally{
            for(File f:mine)try{Files.deleteIfExists(f.toPath());}
            catch(IOException|RuntimeException e){failed.add(f.getName());}
        }
        if(failed.isEmpty())return report;
        return report+"\n\nDownload 中未能清理的自检项\n"+String.join("\n",failed);
    }
    private String runProbe(ProbePaths paths,long session,List<File> mine){
        File temp=paths.control,file=paths.file,folder=paths.folder,keep=paths.keep,safe=paths.safe,move=paths.move;
        String nonce=paths.nonce;
        boolean started=false;
        try{
            for(File f:new File[]{file,folder,keep,safe,move,temp})if(f.exists())return "请重新运行自检。";
            if(!temp.createNewFile())return "无法创建自检文件，请检查设备剩余空间和文件访问权限。";mine.add(temp);
            if(!keep.createNewFile())return "无法创建自检文件，请检查设备剩余空间和文件访问权限。";mine.add(keep);
            if(!safe.mkdir())return "无法创建自检目录，请检查设备剩余空间和文件访问权限。";mine.add(safe);
            started=true;call("begin",null,nonce);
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
            if(reply.getLong("session")!=session)return "自检已中断，请重新运行。";
            Verification result=new Verification(session,actual,reply.getInt("flags"),removed,reply.getString("deleteVia",""));
            latest=result;
            return result.reportText();
        }catch(Exception e){return "自检已中断，请打开「查看状态」重新检测。";}
        finally{
            if(started)try{call("finish",null,nonce);}catch(Exception ignored){}
        }
    }
}
