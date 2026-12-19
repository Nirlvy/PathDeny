package io.github.nirlvy.pathdeny;
import java.util.*;
import java.nio.file.*;
import static io.github.nirlvy.pathdeny.Policy.*;
public final class PolicyTest {
 static int count;
 static void check(boolean b){count++; if(!b)throw new AssertionError("case "+count);}
 static final String A=BASE;
 static void rejectBad(String key){try{parse("1\nB"+key);check(false);}catch(IllegalArgumentException e){check(true);}}
 interface Attempt {void run()throws Exception;}
 static void refused(Attempt action)throws Exception{
   try{action.run();check(false);}catch(java.io.IOException|IllegalArgumentException ok){check(true);}
 }
 static void mandatoryAndPicker()throws Exception{
   for(String x:new String[]{"1","1\np/Android","1\nP/Android","1\np/Android/data\np/Android"}){
     Policy p=parse(x);
     check(p.items.size()==2);check(p.encode().equals("1"));
     for(String dir:FIXED){
       check(p.items.get(dir)=='P');
       check(p.deny(DELETE,A+dir,null));check(p.deny(RMDIR,A+dir,null));
       check(p.deny(RENAME,A+dir,A+"/x"));check(p.deny(RENAME,A+"/x",A+dir));
       check(!p.deny(CREATE,A+dir,null));check(!p.deny(MKDIR,A+dir,null));
       check(!p.deny(DELETE,A+dir+"/cache",null));check(!p.deny(RENAME,A+dir+"/cache",A+"/cache"));
       check(!parse("0").deny(DELETE,A+dir,null));
       check(!valid(dir,'B'));check(!valid(dir,'T'));check(!valid(dir,'D'));
     }
   }
   rejectBad("/Android/data");refused(()->parse("1\nT/Android/data"));
   check(parse("0\np/Android\nb/Keep").encode().equals("0\nb/Keep"));
   Map<String,Character> max=new LinkedHashMap<>();
   for(int i=0;i<MAX;i++)max.put("/n"+i,'B');
   Policy cap=new Policy(true,max);check(parse(cap.encode()).items.size()==MAX+2);
   max.put("/more",'B');refused(()->new Policy(true,max));
   for(int i=1;i<PRESETS.length;i++)check(compare(PRESETS[i-1],PRESETS[i])<0);
   Policy original=parse("1\nD/old\nb/pause\nB/FooBar/only\nP/DCIM\nB/Gone/a");
   Selection draft=new Selection(original,false);
   check(draft.state("/Foo")==Selection.NONE);check(draft.state("/FooBar")==Selection.PARTIAL);
   check(draft.state("/DCIM")==Selection.NONE);check(!draft.set("/DCIM",true));
   check(!draft.set("/Android",true));check(!draft.set("/Android/data",true));
   check(draft.state("/old")==Selection.CHECKED);check(draft.added()==0&&draft.removed()==0);
   check(draft.set("/old",false));check(draft.removed()==1);check(!draft.result().containsKey("/old"));
   check(draft.set("/old",true));check(draft.removed()==0);check(draft.result().get("/old")=='D');
   check(draft.result().get("/pause")=='b');check(draft.result().get("/Gone/a")=='B');
   check(draft.set("/Foo/B/a",true));check(draft.set("/Foo/C",true));
   check(draft.state("/Foo/B")==Selection.PARTIAL);check(draft.state("/Foo")==Selection.PARTIAL);
   check(draft.set("/Foo",true));check(draft.state("/Foo")==Selection.CHECKED);check(draft.added()==3);
   check(draft.set("/Foo",false));check(draft.state("/Foo")==Selection.PARTIAL);
   check(draft.set("/Foo/B/a",false));check(draft.state("/Foo")==Selection.PARTIAL);
   check(draft.set("/Foo/C",false));check(draft.state("/Foo")==Selection.NONE);
   check(draft.result().equals(original.items));
   Selection white=new Selection(original,true);
   check(white.state("/Android")==Selection.CHECKED);check(white.state("/Android/data")==Selection.CHECKED);
   check(!white.set("/Android",false));check(!white.set("/Android/data",false));
   check(!white.set("/old",true));check(!white.set("/Android/data/foo",true));
   check(white.state("/Gone")==Selection.NONE);check(white.result().equals(original.items));
 }
 static void cleanupTests(Path root)throws Exception{
   Files.createDirectories(root.resolve("cache/sub"));Files.writeString(root.resolve("cache/sub/.hidden"),"123");
   Files.writeString(root.resolve("cache/test.txt"),"abcd");Files.writeString(root.resolve("keep"),"abcde");
   Policy p=parse("1\nB/cache\nB/cache/sub\nB/keep\nB/nothing\nb/off\nB/link\nB/link/sub");
   Cleanup candidate=new Cleanup(root,p);
   check(candidate.status("/cache")==null);check(candidate.status("/nothing")!=null);check(candidate.status("/off")!=null);
   refused(()->Cleanup.scan(root,p,Arrays.asList("/")));
   refused(()->Cleanup.scan(root,p,Arrays.asList("/Android/data")));
   refused(()->Cleanup.scan(root,p,Arrays.asList("/cache/../keep")));
   refused(()->Cleanup.scan(root,p,Arrays.asList("/missing")));
   refused(()->Cleanup.scan(root,p,Arrays.asList("/off")));
   for(String s:new String[]{"P/cache/test.txt","P/CACHE/Sub/.hidden","T/cache/sub/z","p/cache/test.txt"}){
     Policy q=parse(p.encode()+"\n"+s);
     check(Cleanup.blocked(q,"/cache")!=null);
     refused(()->Cleanup.scan(root,q,Arrays.asList("/cache")));
     check(Files.exists(root.resolve("cache/test.txt")));
   }
   check(Cleanup.blocked(parse("1\nT/cache\nB/cache/sub"),"/cache/sub")!=null);
   check(Cleanup.blocked(parse("1\nP/cache\nB/cache/sub"),"/cache/sub")==null);
   check(Cleanup.blocked(parse("1\nB/cache\nP/cache2"),"/cache")==null);
   check(Cleanup.blocked(parse("1\nB/ANDROID"),"/ANDROID")!=null);
   Files.createSymbolicLink(root.resolve("link"),root.resolve("cache"));
   refused(()->Cleanup.scan(root,p,Arrays.asList("/link")));refused(()->Cleanup.scan(root,p,Arrays.asList("/link/sub")));
   Files.createSymbolicLink(root.resolve("cache/alias"),root.resolve("keep"));
   refused(()->Cleanup.scan(root,p,Arrays.asList("/cache")));Files.delete(root.resolve("cache/alias"));
   Cleanup preview=Cleanup.scan(root,p,Arrays.asList("/cache/sub","/cache"));
   check(preview.entries.size()==4);check(preview.targets.size()==1);check(preview.folders==2);check(preview.bytes==7);
   refused(()->preview.execute(parse(p.encode()+"\nP/cache/file")));
   Files.writeString(root.resolve("cache/test.txt"),"updated size");
   refused(()->preview.execute(p));
   check(Files.exists(root.resolve("cache/sub/.hidden")));
   Cleanup again=Cleanup.scan(root,p,Arrays.asList("/cache"));
   Files.writeString(root.resolve("cache/new"),"changed");
   try{again.execute(p);}catch(java.io.IOException ok){}
   check(Files.exists(root.resolve("cache/new")));check(Files.isDirectory(root.resolve("cache")));
   Cleanup fresh=Cleanup.scan(root,p,Arrays.asList("/cache"));
   Cleanup.Result result=fresh.execute(p);check(result.skipped==0);check(result.deleted==fresh.entries.size());
   check(!Files.exists(root.resolve("cache")));check(Files.readString(root.resolve("keep")).equals("abcde"));
   check(p.items.containsKey("/cache"));
   check(Cleanup.scan(root,p,Arrays.asList("/keep")).execute(p).deleted==1);
   check(!Files.exists(root.resolve("keep")));
 }
 public static void main(String[]a)throws Exception{
   mandatoryAndPicker();cleanupTests(Files.createTempDirectory("PathDeny-fixture"));
   String s="1\nB/Download/ad\nD/Ads\nP/DCIM\nT/Documents/收藏\nP/个人/账单.pdf\nb/paused\np/pass";
   Policy p=parse(s);check(p.encode().equals(s));check(!parse("0"+s.substring(1)).deny(CREATE,A+"/Ads",null));
   for(String root:ROOTS){
     for(int create:new int[]{CREATE,MKDIR}){
       check(p.deny(create,root+"/Download/ad",null));check(!p.deny(create,root+"/Download/ads",null));
       check(!p.deny(create,root+"/Download/ad/s",null));check(p.deny(create,root+"/Ads/new",null));
       check(!p.deny(create,root+"/DCIM",null));check(!p.deny(create,root+"/paused",null));
     }
     for(int del:new int[]{DELETE,RMDIR}){
       check(!p.deny(del,root+"/DCIM/pic",null));check(p.deny(del,root+"/DCIM",null));
       check(p.deny(del,root+"/Documents/收藏/file",null));check(!p.deny(del,root+"/Documents/收藏夹",null));
       check(p.deny(del,root+"/个人/账单.pdf",null));check(p.deny(del,root+"/个人",null));
       check(!p.deny(del,root+"/Ads",null));check(!p.deny(del,root+"/pass",null));
     }
     check(p.deny(RENAME,root+"/x",root+"/Download/ad"));check(p.deny(RENAME,root+"/个人",root+"/x"));
     check(p.deny(RENAME,root+"/x",root+"/个人/账单.pdf"));check(p.deny(RENAME,root+"/x",root+"/Download"));
     check(!p.deny(RENAME,root+"/DCIM/a",root+"/DCIM/b"));check(p.deny(RENAME,root+"/x",root+"/Ads/f"));
     check(!p.deny(RENAME,root+"/x",root+"/Ad"));check(!p.deny(RENAME,root+"/DCIM",root+"/DCIM"));
     check(input(root+"/test/").equals("/test"));
   }
   for(String s1:new String[]{"","/","/Android","/Android/data/app","/Android/obb","/a/../b","/a/.","/x/","/ab//cd","/dd\n","/storage/emulated/10/DCIM","/storage/self/primary","\t","/a\t"})rejectBad(s1);
   for(String path:PRESETS)check(valid("/"+path,'P'));
   check(!valid("/Android",'T'));check(!valid("/Android",'D'));
   check(!p.deny(CREATE,"/storage/emulated/10/Ads",null));
   check(!p.deny(CREATE,"/storage/emulated/00/Ads",null));check(!p.deny(CREATE,null,null));
   check(!p.deny(DELETE,"/storage/emulated/1/DCIM",null));check(!p.deny(CREATE,"/sdcardX/Ads",null));
   Gate g=new Gate();g.policy.set(p);check(g.block(CREATE,A+"/Ads",null,123,30));check(g.denied.get()==1);
   Gate.Trial t=new Gate.Trial("0123456789abcdef0123456789abcdef",123,10);g.trial=t;
   check(!g.block(CREATE,A+t.base+"-file",null,321,10));
   check(g.block(CREATE,A+t.base+"-file",null,123,100));
   check(g.block(MKDIR,A+t.base+"-dir",null,123,101));
   check(g.block(RENAME,A+"/Download/a",A+t.base+"-move",123,102));
   check(g.block(DELETE,A+t.base+"-keep",null,123,104));
   check(g.block(RMDIR,A+t.base+"-safe",null,123,106));
   check(!g.block(RMDIR,A+t.base+"-safe",null,123,60000));check(t.flags.get()==62);check(g.denied.get()==1);
   System.out.println(count+" checks passed");
 }
}
