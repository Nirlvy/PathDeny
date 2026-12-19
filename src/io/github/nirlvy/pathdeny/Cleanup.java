package io.github.nirlvy.pathdeny;

import java.io.IOException;
import java.nio.file.*;
import java.nio.file.attribute.*;
import java.util.*;
import static java.nio.file.LinkOption.NOFOLLOW_LINKS;

/**
 * A one-off, user-reviewed deletion plan. Not used by the LSPosed module.
 * Refuse an unsafe or incomplete scan. Never rediscover files during deletion.
 */
final class Cleanup {
    static final int MAX_ENTRIES=20000;
    final Path root;
    final Policy policy;
    final List<Item> entries=new ArrayList<>();
    final List<String> targets=new ArrayList<>();
    long bytes;
    int folders;

    static final class Item {
        final String relative;
        final boolean directory;
        final Object key;
        final long length;
        final FileTime modified;
        Item(String rel,BasicFileAttributes a){
            relative=rel;directory=a.isDirectory();key=a.fileKey();
            length=a.size();modified=a.lastModifiedTime();
        }
        boolean matches(BasicFileAttributes a,boolean before){
            if(directory!=a.isDirectory()||!Objects.equals(key,a.fileKey()))return false;
            if(directory&&!before)return true; // Removing our children updates the directory itself.
            return length==a.size()&&modified.equals(a.lastModifiedTime());
        }
    }
    Cleanup(Path base,Policy rules)throws IOException{
        root=base.toRealPath();
        if(root.getParent()==null||!Files.isDirectory(root,NOFOLLOW_LINKS))throw new IOException("无法确定共享存储位置");
        policy=rules;
    }
    static boolean within(String path,String parent){
        return path.equalsIgnoreCase(parent)||(path.length()>parent.length()
            &&path.charAt(parent.length())=='/'&&path.regionMatches(true,0,parent,0,parent.length()));
    }
    static String blocked(Policy p,String rel){
        Character t=p.items.get(rel);
        if(t==null||Policy.white(t)||!Policy.valid(rel,t))return "不在黑名单内";
        if(!Policy.on(t))return "规则已暂停";
        if(within(rel,"/Android/data")||within(rel,"/Android/obb")||rel.equalsIgnoreCase("/Android"))return "系统目录";
        for(Map.Entry<String,Character> e:p.items.entrySet()){
            if(!Policy.white(e.getValue()))continue;
            if(within(e.getKey(),rel)||Policy.deep(e.getValue())&&within(rel,e.getKey()))return "涉及防删白名单";
        }
        return null;
    }
    private Path resolve(String rel)throws IOException{
        if(!rel.startsWith("/")||rel.length()<2||rel.contains("//"))throw new IOException("无效路径");
        Path path=root.resolve(rel.substring(1));
        if(path.equals(root)||!path.startsWith(root)||!path.equals(path.normalize()))throw new IOException("不在共享存储内");
        return path;
    }
    private BasicFileAttributes inspect(Path path)throws IOException{
        // Reject links at the root of a selection, at its ancestors, and in its children.
        Path current=root;
        for(Path segment:root.relativize(path)){
            current=current.resolve(segment);
            if(Files.isSymbolicLink(current))throw new IOException("跳过链接及其子项");
        }
        BasicFileAttributes a=Files.readAttributes(path,BasicFileAttributes.class,NOFOLLOW_LINKS);
        if(a.isSymbolicLink()||!(a.isDirectory()||a.isRegularFile())||!path.toRealPath().equals(path))
            throw new IOException("不支持链接或特殊文件");
        return a;
    }
    String status(String rel){
        String reason=blocked(policy,rel);
        if(reason!=null)return reason;
        try{inspect(resolve(rel));return null;}
        catch(NoSuchFileException e){return "不存在，无需清理";}
        catch(IOException|RuntimeException e){return "无法安全读取";}
    }
    static Cleanup scan(Path base,Policy policy,Collection<String> selected)throws IOException{
        Cleanup plan=new Cleanup(base,policy);
        if(selected.isEmpty())throw new IOException("未选中任何路径");
        List<String> ordered=new ArrayList<>(selected);
        ordered.sort(Comparator.comparingInt(String::length));
        for(String s:ordered){
            String stop=blocked(policy,s);
            if(stop!=null)throw new IOException(s+"  "+stop);
            boolean covered=false;
            for(String parent:plan.targets)if(s.equals(parent)||s.startsWith(parent+"/")){covered=true;break;}
            if(!covered)plan.targets.add(s);
        }
        plan.targets.sort(Policy::compare);
        for(String top:plan.targets)plan.collect(top,0);
        return plan;
    }
    private void collect(String rel,int depth)throws IOException{
        if(Thread.currentThread().isInterrupted())throw new IOException("已取消");
        if(depth>96)throw new IOException("目录过深，请选择子目录");
        if(entries.size()>=MAX_ENTRIES)throw new IOException("一次最多预览 2 万项，请分批选择");
        Path path=resolve(rel);
        Item item=new Item(rel,inspect(path));
        entries.add(item);
        if(item.directory){
            folders++;
            try(DirectoryStream<Path> stream=Files.newDirectoryStream(path)){
                for(Path child:stream)collect(rel+"/"+child.getFileName().toString(),depth+1);
            }
        }else bytes+=item.length;
    }
    static final class Result {
        int deleted,skipped;
    }
    Result execute(Policy current)throws IOException{
        if(!policy.encode().equals(current.encode()))throw new IOException("规则已更改，请重新预览");
        for(String s:targets)if(blocked(current,s)!=null)throw new IOException("保护范围已变化，请重新预览");
        // Abort before the first unlink if any entry changed after the preview.
        for(Item item:entries){
            if(Thread.currentThread().isInterrupted()||!item.matches(inspect(resolve(item.relative)),true))
                throw new IOException("预览后内容有变化，请重新检查");
        }
        Result result=new Result();
        for(int i=entries.size()-1;i>=0;i--){
            if(Thread.currentThread().isInterrupted()){result.skipped+=i+1;break;}
            Item item=entries.get(i);
            try{
                Path path=resolve(item.relative);
                if(!item.matches(inspect(path),false)){result.skipped++;continue;}
                Files.delete(path); // Removes a directory only if empty. Newly created files are never included.
                result.deleted++;
            }catch(IOException|RuntimeException e){result.skipped++;}
        }
        return result;
    }
}
