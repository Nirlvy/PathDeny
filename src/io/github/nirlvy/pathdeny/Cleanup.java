package io.github.nirlvy.pathdeny;

import java.io.IOException;
import java.io.InterruptedIOException;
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
    int folders, skipped, matched;

    static final class Item {
        final String relative;
        final boolean directory,direct;
        final Object key;
        final long length;
        final FileTime modified;
        Item(String rel,BasicFileAttributes a,boolean target){
            direct=target;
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
        if(root.getParent()==null||!Files.isDirectory(root,NOFOLLOW_LINKS))throw new NotDirectoryException(root.toString());
        policy=rules;
    }
    static boolean within(String path,String parent){
        String x=Policy.key(path),y=Policy.key(parent);
        return x.equals(y)||x.startsWith(y+"/");
    }
    static String blocked(Policy p,String rel){
        String original=p.existing(rel);
        Character t=p.items.get(original);
        if(!Policy.valid(rel,'B')||Policy.reserved(rel))return "系统目录或无效路径";
        if((t==null||Policy.pattern(t)||!rel.equals(original))&&!p.matchesDirectMask(rel))return "不在黑名单内";
        if(t!=null&&!Policy.on(t))return "规则已暂停";
        for(Map.Entry<String,Character> e:p.items.entrySet()){
            char c=e.getValue();
            if(!Policy.white(c)&&Policy.on(c))continue;
            String path=e.getKey();
            if(within(path,rel)||Policy.deep(c)&&within(rel,path))return "包含受保护或暂停的路径";
            if(Policy.pattern(c)){
                int slash=path.lastIndexOf('/');
                if(rel.length()>slash+1&&rel.regionMatches(true,0,path,0,slash+1)){
                    int end=rel.indexOf('/',slash+1);
                    if((end<0||Policy.deep(c))&&Policy.matchesName(Policy.key(path.substring(slash+1)),Policy.key(rel.substring(slash+1,end<0?rel.length():end))))
                        return "匹配已暂停的规则";
                }
            }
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
        plan.collectRoots(selected,false);
        return plan;
    }
    /** Expand masks in each literal parent once, before displaying the single confirmation. */
    static Cleanup scanAll(Path base,Policy policy)throws IOException{
        Cleanup plan=new Cleanup(base,policy);
        Set<String> candidates=new LinkedHashSet<>(),parents=new LinkedHashSet<>();
        for(Map.Entry<String,Character> e:policy.items.entrySet()){
            char c=e.getValue();
            if(Policy.white(c)||!Policy.on(c))continue;
            String rule=e.getKey();
            if(Policy.pattern(c))parents.add(Policy.standardFolder(rule.substring(0,rule.lastIndexOf('/'))));
            else candidates.add(rule);
        }
        for(String parent:parents)plan.expand(parent,candidates);
        plan.collectRoots(candidates,true);
        return plan;
    }
    private void expand(String parent,Set<String> candidates)throws IOException{
        Path folder=parent.isEmpty()?root:resolve(parent);
        try{
            if(!inspect(folder).isDirectory()){skipped++;return;}
            try(DirectoryStream<Path> children=Files.newDirectoryStream(folder)){
                for(Path child:children){
                    if(Thread.currentThread().isInterrupted())throw new InterruptedIOException();
                    String path=parent+"/"+child.getFileName();
                    if(policy.matchesDirectMask(path)&&candidates.add(path)&&candidates.size()>MAX_ENTRIES)
                        throw new LimitException("匹配项超过 2 万，请先缩小规则范围");
                }
            }
        }catch(InterruptedIOException|LimitException e){throw e;}
        catch(NoSuchFileException ignored){}
        catch(IOException|SecurityException|DirectoryIteratorException e){skipped++;}
    }
    static final class LimitException extends IOException{
        private static final long serialVersionUID=1L;
        LimitException(String message){super(message);}
    }
    static final class Changed extends IOException{
        private static final long serialVersionUID=1L;
        Changed(String message){super(message);}
    }
    private void collectRoots(Collection<String> selected,boolean auto)throws IOException{
        List<String> ordered=new ArrayList<>(selected);
        ordered.sort(Policy::compare);
        Set<String> accepted=new HashSet<>();
        for(String s:ordered){
            if(Thread.currentThread().isInterrupted())throw new InterruptedIOException();
            String stop=blocked(policy,s);
            if(stop!=null){
                if(!auto)throw new IOException(s+"  "+stop);
                skipped++;continue;
            }
            boolean covered=false;
            String key=Policy.key(s);
            for(int end=key.lastIndexOf('/');end>0;end=key.lastIndexOf('/',end-1))
                if(accepted.contains(key.substring(0,end))){covered=true;break;}
            if(covered||accepted.contains(key))continue;
            int before=entries.size(),dirs=folders;long size=bytes;
            try{
                collect(s,0,0);
                accepted.add(key);targets.add(s);
                if(policy.matchesDirectMask(s))matched++;
            }catch(InterruptedIOException|LimitException e){throw e;}
            catch(IOException|SecurityException|DirectoryIteratorException e){
                if(!auto)throw e;
                // A link or inaccessible descendant invalidates this entire candidate.
                if(before!=entries.size()||!(e instanceof NoSuchFileException))skipped++;
                entries.subList(before,entries.size()).clear();folders=dirs;bytes=size;
            }
        }
    }
    private void collect(String rel,int depth,int pending)throws IOException{
        if(Thread.currentThread().isInterrupted())throw new InterruptedIOException();
        if(depth>96)throw new IOException("目录层级过深");
        if(Policy.reserved(rel))throw new IOException("包含系统目录");
        if(entries.size()>=MAX_ENTRIES)throw new LimitException("一次最多清理 2 万项，请先缩小规则范围");
        Path path=resolve(rel);
        Item item=new Item(rel,inspect(path),depth==0);
        entries.add(item);
        if(item.directory){
            folders++;
            List<String> children=new ArrayList<>();
            try(DirectoryStream<Path> stream=Files.newDirectoryStream(path)){
                for(Path child:stream){
                    if(Thread.currentThread().isInterrupted())throw new InterruptedIOException();
                    if(pending+children.size()+entries.size()>=MAX_ENTRIES)throw new LimitException("一次最多清理 2 万项，请先缩小规则范围");
                    children.add(child.getFileName().toString());
                }
            }
            children.sort(Policy::compare);
            // Bound the total number of unvisited siblings across all open directories.
            int remaining=pending+children.size();
            for(String child:children)collect(rel+"/"+child,depth+1,--remaining);
        }else bytes+=item.length;
    }
    static final class Result {
        int deleted,skipped;
    }
    Result execute(Policy current)throws IOException{
        if(!policy.encode().equals(current.encode()))throw new Changed("规则已更改，未删除文件。请重新预览。");
        for(String s:targets)if(blocked(current,s)!=null)throw new Changed("保护范围已变化，未删除文件。请重新预览。");
        // Abort before the first unlink if any entry changed after the preview.
        for(Item item:entries){
            if(Thread.currentThread().isInterrupted())throw new InterruptedIOException();
            BasicFileAttributes now;
            try{now=inspect(resolve(item.relative));}
            catch(NoSuchFileException e){throw new Changed("预览中的文件已移走，未删除文件。请重新预览。");}
            catch(AccessDeniedException e){throw new Changed("无法读取预览中的文件，请检查访问权限。");}
            if(!item.matches(now,true))throw new Changed("预览后内容有变化，未删除文件。请重新预览。");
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
