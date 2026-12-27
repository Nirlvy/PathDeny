package io.github.nirlvy.pathdeny;

import java.util.*;
import java.nio.charset.StandardCharsets;

/** Immutable snapshot. FUSE callbacks must never touch the filesystem, a provider or Binder. */
final class Policy {
    static final String APP="io.github.nirlvy.pathdeny", METHOD=APP+".bridge.v1", AUTH=APP+".rules";
    static final String BASE="/storage/emulated/0";
    static final int MAX=256, LIMIT=96000, RULES_VERSION=4;
    static final String[] FIXED={"/Android","/Android/data"};
    private static final String[] RESERVED={"/Android/data","/Android/obb","/storage","/sdcard","/data/media","/mnt/user"};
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
    // Index by the literal parent. Never interpret legacy B/D paths as patterns.
    private final Map<String,List<String>> masks=new HashMap<>(), subMasks=new HashMap<>();
    private static int reject(String msg){throw new IllegalArgumentException(msg);}
    static boolean white(char c){return "PpTt".indexOf(c)>=0;}
    static boolean deep(char c){return "TtDdHh".indexOf(c)>=0;}
    static boolean pattern(char c){return "GgHh".indexOf(c)>=0;}
    static char patternType(boolean tree){return tree?'H':'G';}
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
            if("BbDdPpTtGgHh".indexOf(c)<0 || !valid(path,c))reject("路径不可用，请检查目录或规则类型");
            if(!fixed(path)&&(size+=path.length()+2)>LIMIT)reject("规则总长度过大");
            if(!on(c))continue;
            boolean w=white(c);
            if(pattern(c)){
                int slash=path.lastIndexOf('/');
                String parent=standardFolder(path.substring(0,slash)),name=path.substring(slash+1);
                masks.computeIfAbsent(parent,k->new ArrayList<>()).add(name);
                if(deep(c))subMasks.computeIfAbsent(parent,k->new ArrayList<>()).add(name);
            }else{
                (w?protect:create).add(path);
                if(deep(c))(w?safeTree:newTree).add(path);
            }
            for(int end=path.lastIndexOf('/');end>0;end=path.lastIndexOf('/',end-1))
                (w?oldAnc:newAnc).add(path.substring(0,end));
        }
    }
    static boolean valid(String path,char c){
        if(path==null||!path.startsWith("/")||path.length()<2||path.length()>2048||path.endsWith("/")||path.contains("//"))return false;
        if(fixed(path))return c=='P'||c=='p';
        if(pattern(c)){
            // Stars only in the last component. Never allow a catch-all over shared storage.
            if(path.indexOf('*')<=path.lastIndexOf('/')||path.contains("**")||path.equals("/*")||reserved(path))return false;
        }
        for(String a:RESERVED)
            if(path.equals(a)||path.startsWith(a+"/"))return false;
        for(String part:path.substring(1).split("/")){
            if(part.equals(".")||part.equals("..")||part.getBytes(StandardCharsets.UTF_8).length>255)return false;
            for(int i=0;i<part.length();i++)if(Character.isISOControl(part.charAt(i)))return false;
        }
        return true;
    }
    static boolean reserved(String path){
        if(path.equalsIgnoreCase("/Android"))return true;
        for(String dir:RESERVED){
            int n=dir.length();
            if(path.regionMatches(true,0,dir,0,n)&&(path.length()==n||path.charAt(n)=='/'))return true;
        }
        return false;
    }
    static String standardFolder(String path){
        if(!path.startsWith("/Download")&&(path.length()==9||path.startsWith("/",9))&&path.regionMatches(true,0,"/Download",0,9))
            return "/Download"+path.substring(9);
        return path;
    }
    // '*' consumes zero or more characters of a single name. Dots and brackets are literal.
    static boolean matchesName(String mask,String name){
        int m=0,n=0,star=-1,retry=0;
        while(n<name.length()){
            if(m<mask.length()&&mask.charAt(m)=='*'){star=m++;retry=n;}
            else if(m<mask.length()&&mask.charAt(m)==name.charAt(n)){m++;n++;}
            else if(star>=0){m=star+1;n=++retry;}
            else return false;
        }
        while(m<mask.length()&&mask.charAt(m)=='*')m++;
        return m==mask.length();
    }
    private static boolean match(Map<String,List<String>> index,String path,int end){
        int split=path.lastIndexOf('/',end-1);
        List<String> group=index.get(standardFolder(path.substring(0,split)));
        if(group==null)return false;
        String name=path.substring(split+1,end);
        for(String mask:group)if(matchesName(mask,name))return true;
        return false;
    }
    boolean matchesDirectMask(String path){
        return path!=null&&path.length()>=2&&!masks.isEmpty()&&!reserved(path)&&match(masks,path,path.length());
    }
    boolean matchesMask(String path){
        if(path==null||path.length()<2||masks.isEmpty()||reserved(path))return false;
        if(match(masks,path,path.length()))return true;
        if(!subMasks.isEmpty())for(int end=path.lastIndexOf('/');end>0;end=path.lastIndexOf('/',end-1))
            if(match(subMasks,path,end))return true;
        return false;
    }
    private boolean blocksCreation(String path){
        return applies(path,create,newTree)||matchesMask(path);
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
        if(op==CREATE||op==MKDIR)return blocksCreation(p);
        if(op==DELETE||op==RMDIR)return applies(p,protect,safeTree)||oldAnc.contains(p);
        if(op!=RENAME)return false;
        String q=relative(to);
        if(Objects.equals(p,q))return false;
        return applies(p,protect,safeTree)||oldAnc.contains(p)||blocksCreation(q)||newAnc.contains(q)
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
