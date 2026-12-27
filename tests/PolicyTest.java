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
 static void wildcardTests()throws Exception{
   Policy hidden=parse("1\nG/Download/.*");
   check(hidden.encode().equals("1\nG/Download/.*"));
   check(standardFolder(input("/sdcard/download/.*")).equals("/Download/.*"));
   check(standardFolder("/downloaded/.*").equals("/downloaded/.*"));
   for(String prefix:ROOTS){
     for(int op:new int[]{CREATE,MKDIR}){
       for(String name:new String[]{".a",".hidden.zip","..abc",".中文",".a[b]"}){
         check(hidden.deny(op,prefix+"/Download/"+name,null));
         check(hidden.deny(op,prefix+"/download/"+name,null));
       }
       for(String name:new String[]{"app.apk","a.tmp","regular","sub/.nested",".hidden/nested",".",".."})
         check(!hidden.deny(op,prefix+"/Download/"+name,null));
       check(!hidden.deny(op,prefix+"/Download2/.bad",null));
       check(!hidden.deny(op,prefix+"/DCIM/.bad",null));
       check(!hidden.deny(op,prefix+"/Download",null));
       check(!hidden.deny(op,prefix+"//",null));
     }
     check(hidden.deny(RENAME,prefix+"/Download/a",prefix+"/Download/.a"));
     check(!hidden.deny(RENAME,prefix+"/Download/.a",prefix+"/Download/a"));
     check(!hidden.deny(DELETE,prefix+"/Download/.bad",null));
     check(!hidden.deny(RMDIR,prefix+"/Download/.bad",null));
   }
   check(!hidden.deny(CREATE,"/storage/emulated/1/Download/.bad",null));
   check(!parse("0\nG/Download/.*").deny(CREATE,A+"/Download/.bad",null));
   check(!parse("1\ng/Download/.*").deny(CREATE,A+"/Download/.bad",null));
   check(parse("1\nH/Download/.*").deny(CREATE,A+"/Download/.bad/a",null));
   check(!parse("1\nH/Download/.*").deny(CREATE,A+"/Download/a/.bad/nested",null));
   check(parse("1\nG/.*").deny(CREATE,A+"/.test",null));
   check(!parse("1\nG/.*").deny(CREATE,A+"/Download/.test",null));
   check(!parse("1\nG/And*").deny(MKDIR,A+"/Android",null));
   check(!parse("1\nG/Android/*").deny(MKDIR,A+"/Android/data",null));
   check(!parse("1\nG/Android/*").deny(CREATE,A+"/Android/obb",null));
   for(String s:new String[]{"/*","/**","/a/**","/*/file","/a/b*/.c","/Android/data/.*","/a/../.*","/ANDROID/OBB/*.tmp","/empty"})
      refused(()->parse("1\nG"+s));
   check(matchesName("*.tmp","a.tmp"));check(!matchesName("*.tmp","a.tmp.txt"));
   check(!matchesName("*.tmp","a.TMP"));check(matchesName("c*.*.tmp","c.txt.tmp"));
   check(matchesName("*[a]*","x[a]"));check(!matchesName("*[a]*","xa"));
   check(matchesName("a*b*c","abc"));check(matchesName("a*b*c","a-bcxxbc"));
   check(!matchesName("a*b*c","a-bcx"));check(matchesName(".*",".data"));
   Policy old=parse("1\nB/Download/.*\nP/literal*\nD/fold*");
   check(!old.deny(CREATE,A+"/Download/.abc",null));
   check(old.deny(CREATE,A+"/Download/.*",null));
   check(!old.deny(DELETE,A+"/literal.jpg",null));
   check(old.deny(DELETE,A+"/literal*",null));
   check(!old.deny(CREATE,A+"/folder/sub",null));
   check(new Selection(hidden,false).state("/Download")==Selection.PARTIAL);
   check(new Selection(hidden,false).result().equals(hidden.items));
 }
 static void batchTests(Path root)throws Exception{
   Path dir=Files.createDirectories(root.resolve("Download"));
   for(String file:new String[]{".cache/item","visible.txt",".file",".pause",".pinned/keep",".guard",".skip.tmp","app.tmp","sub/.keep"}){
      Path p=dir.resolve(file);Files.createDirectories(p.getParent());Files.writeString(p,"abc");
   }
   Files.createSymbolicLink(dir.resolve(".link"),dir.resolve("visible.txt"));
   Files.createDirectories(dir.resolve(".linked-dir"));
   Files.createSymbolicLink(dir.resolve(".linked-dir/link"),dir.resolve("visible.txt"));
   Files.createSymbolicLink(root.resolve("bridge"),dir);
   Files.createDirectories(root.resolve("Android/data"));
   Files.createDirectories(root.resolve("Android/obb"));
   Files.writeString(root.resolve("Android/data/keep"),"preserve");
   Files.createFile(root.resolve(".root"));
   Files.createFile(root.resolve("old"));
   Policy p=parse("1\nG/Download/.*\nG/Download/*.tmp\nG/bridge/*\nG/Android/*\nG/.*\nB/old\nB/Download/.cache/item\nB/missing\nb/Download/.pause\ng/Download/.skip*\nP/Download/.pinned/keep\nP/Download/.guard");
   Cleanup summary=Cleanup.scanAll(root,p);
   Set<String> expected=new HashSet<>(Arrays.asList("/.root","/Download/.cache","/Download/.file","/Download/app.tmp","/old"));
   check(new HashSet<>(summary.targets).equals(expected));
   check(summary.targets.size()==5&&summary.entries.size()==6&&summary.folders==1&&summary.matched==4);
   check(summary.skipped>=5);
   check(summary.bytes==9);
   refused(()->summary.execute(parse(p.encode()+"\nP/Download/.cache/preserve")));
   check(Files.exists(dir.resolve(".cache/item")));
   Files.writeString(dir.resolve(".file"),"new size");
   refused(()->summary.execute(p));check(Files.exists(root.resolve(".root")));
   Cleanup ready=Cleanup.scanAll(root,p);
   Files.writeString(dir.resolve(".later"),"arrived after preview");
   check(ready.execute(p).deleted==6);
   for(String path:expected)check(!Files.exists(root.resolve(path.substring(1))));
   for(String keep:new String[]{".later",".pinned/keep",".guard",".pause",".skip.tmp","visible.txt","sub/.keep",".linked-dir/link",".link"})
      check(Files.exists(dir.resolve(keep)));
   check(Files.exists(root.resolve("Android/data/keep")));check(Files.isDirectory(root.resolve("Android/obb")));
   check(Cleanup.scanAll(root,parse("1\nb/Download/visible.txt\ng/Download/.*")).entries.isEmpty());
   check(Cleanup.scanAll(root,parse("1\nG/Download/.*\nT/Download")).entries.isEmpty());
   check(Cleanup.scanAll(root,parse("1\nB/Download\nb/Download/visible.txt")).entries.isEmpty());
   check(Cleanup.scanAll(root,parse("1\nB/Download/.*")).entries.isEmpty());
   check(Cleanup.scanAll(root,parse("1\nG/Download/.l*t*r")).targets.equals(Collections.singletonList("/Download/.later")));
   check(Cleanup.scanAll(root,parse("1\nG/download/.lat*")).targets.equals(Collections.singletonList("/Download/.later")));
   Files.createDirectories(root.resolve("data/media"));
   check(Cleanup.scanAll(root,parse("1\nG/da*")).entries.isEmpty());
 }
 public static void main(String[]a)throws Exception{
   wildcardTests();batchTests(Files.createTempDirectory("PathDeny-batch"));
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
