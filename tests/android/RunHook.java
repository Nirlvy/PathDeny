package io.github.nirlvy.pathdeny;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.*;
import android.content.ContentValues;
import android.net.Uri;
import android.os.Bundle;
import android.system.OsConstants;
import de.robv.android.xposed.callbacks.XC_LoadPackage;
import de.robv.android.xposed.XposedBridge;
import static de.robv.android.xposed.XposedBridge.invoke;
import static org.junit.Assert.*;
@RunWith(RobolectricTestRunner.class)
@Config(sdk=35)
public class RunHook {
 @Test public void registrationAndCallbacks() throws Exception {
    Entry entry=new Entry();XC_LoadPackage.LoadPackageParam p=new XC_LoadPackage.LoadPackageParam();
    p.classLoader=getClass().getClassLoader();
    p.packageName="android";entry.handleLoadPackage(p);assertEquals(0,XposedBridge.hooks.size());
    p.packageName="com.google.android.providers.media.module";entry.handleLoadPackage(p);assertEquals(8,XposedBridge.hooks.size());
    java.lang.reflect.Field f=Entry.class.getDeclaredField("gate");f.setAccessible(true);
    Gate gate=(Gate)f.get(null);gate.policy.set(Policy.parse("1\nB/junk\nP/DCIM\nT/Keep\nB/Download/ad"));
    String dir="isDirAccessAllowedForFuse",add="insertFileIfNecessaryForFuse",del="deleteFileForFuse",mv="renameForFuse";
    int id=12345,e=OsConstants.EACCES;
    String root=Policy.BASE,junk=root+"/junk",dcim=root+"/DCIM",control=root+"/Control",photo=dcim+"/1.jpg";
    assertEquals(13,e);assertEquals(e,invoke(dir,junk,id,3));assertNull(invoke(dir,junk,id,4));
    assertEquals(e,invoke(dir,dcim,id,4));assertNull(invoke(dir,dcim,id,3));
    assertEquals(e,invoke(dir,root+"/Android",id,4));
    assertEquals(e,invoke(dir,root+"/Android/data",id,4));
    assertNull(invoke(dir,root+"/Android/data/example",id,4));
    assertEquals(e,invoke(mv,root+"/Android/data",control,id));
    assertNull(invoke(add,root+"/Android/data/normal",id));
    for(int t=1;t<=2;t++){assertNull(invoke(dir,dcim,id,t));assertNull(invoke(dir,junk,id,t));}
    assertEquals(e,invoke(add,junk,id));assertNull(invoke(add,control,id));
    assertEquals(e,invoke(mv,control,junk,id));assertNull(invoke(mv,control,junk+"2",id));
    assertEquals(e,invoke(mv,dcim,control,id));assertNull(invoke(mv,photo,control,id));
    assertEquals(e,invoke(del,root+"/Keep/x",id));assertNull(invoke(del,photo,id));
    assertTrue(invoke("deleteIfAllowed",null,null,root+"/Keep/x") instanceof SecurityException);
    assertNull(invoke("deleteIfAllowed",null,null,photo));
    ContentValues cv=new ContentValues();cv.put("relative_path","Download/");cv.put("_display_name","ad");
    Uri u=Uri.parse("content://media/external_primary/file");
    assertTrue(invoke("ensureFileColumns",0,u,Bundle.EMPTY,cv,true,null) instanceof SecurityException);
    assertNull(invoke("ensureFileColumns",0,Uri.parse("content://media/1234-5678/file"),Bundle.EMPTY,cv,true,null));
    gate.policy.set(Policy.parse("1\nG/Download/.*"));
    String hidden=root+"/Download/.cache",plain=root+"/Download/book.pdf";
    assertEquals(e,invoke(add,hidden,id));assertEquals(e,invoke(dir,hidden,id,3));
    assertNull(invoke(dir,hidden,id,4));assertNull(invoke(del,hidden,id));
    assertNull(invoke(add,plain,id));assertNull(invoke(add,root+"/Download/sub/.cache",id));
    assertEquals(e,invoke(mv,plain,hidden,id));assertNull(invoke(mv,hidden,plain,id));
    cv.put("_display_name",".record");
    assertTrue(invoke("ensureFileColumns",0,u,Bundle.EMPTY,cv,true,null) instanceof SecurityException);
    cv.put("_display_name","book.pdf");assertNull(invoke("ensureFileColumns",0,u,Bundle.EMPTY,cv,true,null));
    gate.policy.set(Policy.EMPTY);
    assertNull(invoke(add,junk,id));assertNull(invoke(dir,junk,id,3));assertNull(invoke(del,dcim,id));
 }
 static class ExtraArgument {
    public int deleteFileForFuse(String path,int uid,int pid,boolean flag){return 0;}
    public int canDeleteFileForFuse(String path,int uid){return 1;}
 }
 static class OemAlternate {
    public boolean unlinkForFuse(int uid,String packageName,java.io.File path){return true;}
 }
 static class Ambiguous {
    public int deleteFileForFuse(String a,String b,int uid){return 0;}
 }
 static class FallbackOnly {
    public int deleteFileUnchecked(String path,Object identity){return 0;}
    public void deleteAndInvalidate(java.io.File file){}
    public int delete(Uri uri,String selection,String[] args){return 0;}
    public void deleteIfAllowed(Uri uri,Bundle opts,String path){}
    private int getCallingUidOrSelf(){return 12345;}
 }
 static class Unsupported {
    public Object deleteFileForFuse(String path,int uid){return null;}
 }
 @Before public void clean(){XposedBridge.reset();}
 @Test public void vendorVariantsAndBlacklistedFileSemantics()throws Exception{
    Gate g=new Gate();g.policy.set(Policy.parse("1\nB/Pictures/.gs\nP/DCIM\nP/keep\nT/Safe"));
    String root=Policy.BASE;
    DeletionHooks d=new DeletionHooks(ExtraArgument.class,g);d.install();
    assertEquals(4,d.bits());assertTrue(d.details().contains("int, int, boolean"));
    assertFalse(XposedBridge.hooks.containsKey("canDeleteFileForFuse"));
    assertNull(invoke("deleteFileForFuse",root+"/Pictures/.gs",12345,23,true));
    assertTrue(g.block(Policy.MKDIR,root+"/Pictures/.gs",null,12345,0));
    assertNull(invoke("deleteFileForFuse",root+"/DCIM/photo",12345,23,true));
    assertNull(invoke("deleteFileForFuse","/storage/emulated/10/keep",12345,23,true));
    assertEquals(13,invoke("deleteFileForFuse",root+"/keep",12345,23,true));
    assertEquals(13,invoke("deleteFileForFuse",root+"/Safe/child",12345,23,true));
    DeletionHooks alt=new DeletionHooks(OemAlternate.class,g);alt.install();
    assertEquals(Boolean.FALSE,invoke("unlinkForFuse",12345,"com.demo",new java.io.File(root+"/keep")));
    assertNull(invoke("unlinkForFuse",12345,"com.demo",new java.io.File(root+"/keeps")));
    new DeletionHooks(Ambiguous.class,g).install();
    assertNull(invoke("deleteFileForFuse",root+"/keep",root+"/other",12345));
    assertEquals(13,invoke("deleteFileForFuse","com.demo",root+"/keep",12345));
 }
 @Test public void fallbackProtectsAndTrialNeedsCorrectUid()throws Exception{
    Gate g=new Gate();g.policy.set(Policy.parse("1\nB/junk\nT/Safe\nP/photo"));
    String root=Policy.BASE,keep=root+"/Safe/file";
    FallbackOnly receiver=new FallbackOnly();
    DeletionHooks d=new DeletionHooks(FallbackOnly.class,g);d.install();
    assertEquals(64|128|256|16,d.bits());assertTrue(d.details().contains("未找到"));
    assertEquals(13,invoke("deleteFileUnchecked",keep,new Object()));
    assertNull(invoke("deleteFileUnchecked",root+"/junk",new Object()));
    assertNull(invoke("deleteFileUnchecked",root+"/Safer/file",new Object()));
    assertTrue(invoke("deleteIfAllowed",null,null,keep) instanceof SecurityException);
    Uri uri=Uri.parse("content://media/external_primary/file");
    assertTrue(invoke("delete",uri,"_data = ?",new String[]{keep}) instanceof SecurityException);
    assertNull(invoke("delete",uri,"_data LIKE ?",new String[]{keep}));
    assertNull(invoke("delete",uri,"_data=? OR _data=?",new String[]{keep,"x"}));
    assertNull(invoke("delete",Uri.parse("content://media/xxxx/file"),"_data=?",new String[]{keep}));
    assertNull(invoke("delete",uri,"_data=?",new String[]{root+"/junk"}));
    long before=g.denied.get();invoke("deleteAndInvalidate",new java.io.File(keep));assertEquals(before+1,g.denied.get());
    long now=android.os.SystemClock.elapsedRealtime();
    Gate.Trial test=new Gate.Trial("abcdef0123456789abcdef0123456789",12345,now);
    g.trial=test;
    String target=root+test.base+"-keep";
    assertNull(invoke("deleteFileUnchecked",target,null));assertEquals(0,test.flags.get());
    assertEquals(13,XposedBridge.invokeOn(receiver,"deleteFileUnchecked",target,null));
    assertEquals(4,test.flags.get());assertEquals("deleteFileUnchecked",test.deleteVia);
    g.policy.set(Policy.parse("0\nT/Safe"));assertNull(invoke("deleteFileUnchecked",keep,null));
 }
 @Test public void rejectedAndUnrecognizedSignaturesNotMarkedAsInstalled(){
    Gate g=new Gate();DeletionHooks d=new DeletionHooks(ExtraArgument.class,g);
    XposedBridge.reject="deleteFileForFuse";d.install();
    assertEquals(0,d.bits());assertTrue(d.details().contains("IllegalArgumentException"));
    XposedBridge.reject="";d.install();d.install();assertEquals(4,d.bits());assertEquals(1,XposedBridge.registrations);
    DeletionHooks bad=new DeletionHooks(Unsupported.class,g);bad.install();
    assertEquals(0,bad.bits());assertTrue(bad.details().contains("不支持的签名"));
 }
 @Test public void partialRegistrationRemainsTestable(){
    Client.Status s=new Client.Status();s.connected=s.same=true;s.hooks=1|2|8|16|32|64;
    assertTrue(s.canTest());assertFalse(s.ready());assertTrue(s.fallback());assertFalse(s.direct());
    Client.Verification deleted=new Client.Verification(22,58,62,true,"");
    assertFalse(deleted.deletePassed());assertTrue(deleted.reportText().contains("4 / 5"));
    assertTrue(deleted.reportText().contains("未拦住"));
    Client.Verification missing=new Client.Verification(22,62,58,false,"");
    assertFalse(missing.deletePassed());assertTrue(missing.reportText().contains("未验证"));
    Client.Verification blocked=new Client.Verification(22,62,62,false,"deleteFileUnchecked");
    assertTrue(blocked.deletePassed());assertTrue(blocked.reportText().contains("5 / 5"));
    s.old=true;assertFalse(s.canTest());
 }
}
