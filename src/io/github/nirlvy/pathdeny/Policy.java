package io.github.nirlvy.pathdeny;

import java.util.*;
import java.nio.charset.StandardCharsets;

/** Immutable snapshot. FUSE callbacks must never touch the filesystem, a provider or Binder. */
final class Policy {
    static final String APP="io.github.nirlvy.pathdeny", METHOD=APP+".bridge.v1", AUTH=APP+".rules";
    static final String BASE="/storage/emulated/0";
    static final int MAX=256, LIMIT=96000;
    static final String[] FIXED={"/Android","/Android/data"};
    static final String[] PRESETS={"Alarms","Audiobooks","DCIM","Documents","Download","Movies","Music","Notifications","Pictures","Podcasts","Recordings","Ringtones"};
    static final String[] LABELS={"闹钟","有声书","相机","文档","下载","影片","音乐","通知音","图片和截图","播客","录音","铃声"};
    static boolean fixed(String path){return FIXED[0].equals(path)||FIXED[1].equals(path);}
    static int compare(String a,String b){
        int c=a.compareToIgnoreCase(b);
        return c!=0?c:a.compareTo(b);
    }
    static int order(String a,String b){
        return fixed(a)==fixed(b)?compare(a,b):fixed(a)?-1:1;
    }
    static final String[] ROOTS={BASE,"/storage/self/primary","/sdcard","/mnt/user/0/primary","/data/media/0"};
    static final int CREATE=1, DELETE=2, RENAME=3, MKDIR=4, RMDIR=5;
    static final Policy EMPTY=new Policy(false,new LinkedHashMap<>());
    final boolean enabled;
    final Map<String,Character> items;
    private final Set<String> create=new HashSet<>(), protect=new HashSet<>(), newTree=new HashSet<>(), safeTree=new HashSet<>(), oldAnc=new HashSet<>(), newAnc=new HashSet<>();
    private static int reject(String msg){throw new IllegalArgumentException(msg);}
    static boolean white(char c){return "PpTt".indexOf(c)>=0;}
    static boolean deep(char c){return "TtDd".indexOf(c)>=0;}
    static boolean on(char c){return Character.isUpperCase(c);}
    static char toggle(char c,boolean on){return on?Character.toUpperCase(c):Character.toLowerCase(c);}
    static char type(boolean white,boolean tree){return white?(tree?'T':'P'):(tree?'D':'B');}
    Policy(boolean active, Map<String,Character> entries){
        enabled=active;
        // Required rules are local invariants. Old snapshots can omit them or contain a paused /Android.
        Map<String,Character> all=new LinkedHashMap<>();
        for(String path:FIXED)all.put(path,'P');
        for(Map.Entry<String,Character> entry:entries.entrySet()){
            String path=entry.getKey();
            if(fixed(path)){
                if(!valid(path,entry.getValue()))reject("必选目录仅支持防删");
            }else all.put(path,entry.getValue());
        }
        if(all.size()-FIXED.length>MAX)reject("最多 256 条自选规则");
        items=Collections.unmodifiableMap(all);
        int size=0;
        for(Map.Entry<String,Character> e:items.entrySet()){
            char c=e.getValue();String path=e.getKey();
            if("BbDdPpTt".indexOf(c)<0 || !valid(path,c))reject("路径不可用，请检查目录或规则类型");
            if(!fixed(path)&&(size+=path.length()+2)>LIMIT)reject("规则总长度过大");
            if(!on(c))continue;
            boolean w=white(c);
            (w?protect:create).add(path);
            if(deep(c))(w?safeTree:newTree).add(path);
            for(int end=path.lastIndexOf('/');end>0;end=path.lastIndexOf('/',end-1))
                (w?oldAnc:newAnc).add(path.substring(0,end));
        }
    }
    static boolean valid(String path,char c){
        if(path==null||!path.startsWith("/")||path.length()<2||path.length()>2048||path.endsWith("/")||path.contains("//"))return false;
        if(fixed(path))return c=='P'||c=='p';
        for(String a:new String[]{"/Android/data","/Android/obb","/storage","/sdcard","/data/media","/mnt/user"})
            if(path.equals(a)||path.startsWith(a+"/"))return false;
        for(String part:path.substring(1).split("/")){
            if(part.equals(".")||part.equals("..")||part.getBytes(StandardCharsets.UTF_8).length>255)return false;
            for(int i=0;i<part.length();i++)if(Character.isISOControl(part.charAt(i)))return false;
        }
        return true;
    }
    static String input(String s){
        if(!s.startsWith("/"))s="/"+s;
        if(s.endsWith("/")&&s.length()>1)s=s.substring(0,s.length()-1);
        for(String root:ROOTS){
            if(s.equals(root))return "";
            if(s.startsWith(root+"/"))return s.substring(root.length());
        }
        return s;
    }
    static String relative(String full){
        if(full==null||full.isEmpty()||full.length()>4200)return null;
        for(String root:ROOTS){
            int n=root.length();
            if(full.length()>n+1&&full.startsWith(root)&&full.charAt(n)=='/'){
                String path=full.substring(n);
                if(path.endsWith("/"))path=path.substring(0,path.length()-1);
                if(path.contains("//")||path.contains("/../")||path.contains("/./")||path.endsWith("/..")||path.endsWith("/."))return null;
                return path;
            }
        }
        return null;
    }
    static boolean applies(String path,Set<String> exact,Set<String> tree){
        if(path==null)return false;
        if(exact.contains(path))return true;
        if(tree.isEmpty())return false;
        for(int i=path.lastIndexOf('/');i>0;i=path.lastIndexOf('/',i-1))
            if(tree.contains(path.substring(0,i)))return true;
        return false;
    }
    boolean deny(int op,String from,String to){
        if(!enabled||items.isEmpty())return false;
        String p=relative(from);
        if(op==CREATE||op==MKDIR)return applies(p,create,newTree);
        if(op==DELETE||op==RMDIR)return applies(p,protect,safeTree)||oldAnc.contains(p);
        if(op!=RENAME)return false;
        String q=relative(to);
        if(Objects.equals(p,q))return false;
        return applies(p,protect,safeTree)||oldAnc.contains(p)||applies(q,create,newTree)||newAnc.contains(q)
              ||applies(q,protect,safeTree)||oldAnc.contains(q);
    }
    String encode(){
        StringBuilder out=new StringBuilder(enabled?"1":"0");
        for(Map.Entry<String,Character> e:items.entrySet())if(!fixed(e.getKey()))out.append('\n').append(e.getValue().charValue()).append(e.getKey());
        return out.toString();
    }
    static Policy parse(String data){
        if(data==null||data.length()>LIMIT+1)throw new IllegalArgumentException("配置长度错误");
        String[] lines=data.split("\n",-1);
        if(!lines[0].equals("1")&&!lines[0].equals("0"))reject("不支持的配置格式");
        Map<String,Character> all=new LinkedHashMap<>();
        for(int i=1;i<lines.length;i++){
            if(lines[i].length()<3||all.put(lines[i].substring(1),lines[i].charAt(0))!=null)reject("路径重复或为空");
        }
        return new Policy(lines[0].equals("1"),all);
    }
}
