package io.github.nirlvy.pathdeny;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.*;
import org.robolectric.shadow.api.Shadow;
import org.robolectric.shadows.ShadowBinder;
import org.robolectric.shadows.ShadowContentProvider;
import org.robolectric.shadows.ShadowLog;
import android.content.ContentResolver;
import android.content.ContentValues;
import android.content.Context;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageInfo;
import android.content.pm.ProviderInfo;
import android.net.Uri;
import android.os.Bundle;
import android.system.OsConstants;
import com.android.providers.media.LocalCallingIdentity;
import com.android.providers.media.MediaProvider;
import de.robv.android.xposed.callbacks.XC_LoadPackage;
import de.robv.android.xposed.XposedBridge;
import java.io.File;
import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import static de.robv.android.xposed.XposedBridge.invoke;
import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;
@RunWith(RobolectricTestRunner.class)
@Config(sdk=35)
public class RunHook {
 private static final String NONCE="abcdef0123456789abcdef0123456789";
 private static final int UID=12345;
 private static Object entryField(String name)throws Exception{
    Field f=Entry.class.getDeclaredField(name);f.setAccessible(true);return f.get(null);
 }
 private void loadProvider(){
    Entry entry=new Entry();XC_LoadPackage.LoadPackageParam p=new XC_LoadPackage.LoadPackageParam();
    p.classLoader=getClass().getClassLoader();
    p.packageName="android";entry.handleLoadPackage(p);assertEquals(0,XposedBridge.hooks.size());
    p.packageName="com.google.android.providers.media.module";entry.handleLoadPackage(p);assertEquals(9,XposedBridge.hooks.size());
 }
 @Test public void registrationAndCallbacks() throws Exception {
    loadProvider();
    Gate gate=(Gate)entryField("gate");
    gate.policy.set(Policy.parse("1\nB/junk\nP/DCIM\nT/Keep\nB/Download/ad"));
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
    assertNull(invoke("ensureFileColumns",0,u,Bundle.EMPTY,null,true,null));
    assertNull(invoke("ensureFileColumns",0,Uri.parse("content://media"),Bundle.EMPTY,cv,true,null));
    assertNull(invoke("ensureFileColumns",0,Uri.parse("content://other/external_primary/file"),Bundle.EMPTY,cv,true,null));
    assertNull(invoke("ensureFileColumns",0,Uri.parse("content://media/1234-5678/file"),Bundle.EMPTY,cv,true,null));
    cv.put("relative_path","//Download///");AtomicBoolean touched=new AtomicBoolean();
    assertTrue(XposedBridge.invokeWithOriginal(null,"ensureFileColumns",()->touched.set(true),0,u,Bundle.EMPTY,cv,true,null)
        instanceof SecurityException);
    assertFalse(touched.get());
    assertNull(invoke("ensureFileColumns",0,u,Bundle.EMPTY,cv,true,root+"/Download/ad"));
    assertNull(invoke("ensureFileColumns",0,u,Bundle.EMPTY,cv,true,"/storage/emulated/10/Download/ad"));
    cv.put("_user_id",10);assertNull(invoke("ensureFileColumns",0,u,Bundle.EMPTY,cv,true,null));
    cv.remove("_user_id");
    for(String alias:List.of("/Download/./","./Download//","/Download/part/../")){
        cv.put("relative_path",alias);
        assertTrue(XposedBridge.invokeWithOriginal(null,"ensureFileColumns",()->touched.set(true),0,u,Bundle.EMPTY,cv,true,null)
            instanceof SecurityException);
        assertFalse(touched.get());
    }
    cv.put("relative_path","/../Download/");
    assertNull(invoke("ensureFileColumns",0,u,Bundle.EMPTY,cv,true,null));
    cv.clear();
    assertTrue(XposedBridge.invokeWithOriginal(null,"ensureFileColumns",()->cv.put("_data",root+"/Download/ad"),
        0,u,Bundle.EMPTY,cv,true,null) instanceof SecurityException);
    assertNull(invoke("ensureFileColumns",0,u,Bundle.EMPTY,cv,true,root+"/Download/ad"));
    cv.put("_data","/storage/1234-5678/Download/x");
    assertTrue(invoke("ensureFileColumns",0,u,Bundle.EMPTY,cv,true,root+"/Keep/x") instanceof SecurityException);
    gate.policy.set(Policy.parse("1\nG/Download/.*"));
    String hidden=root+"/Download/.cache",plain=root+"/Download/book.pdf";
    assertEquals(e,invoke(add,hidden,id));assertEquals(e,invoke(dir,hidden,id,3));
    assertNull(invoke(dir,hidden,id,4));assertNull(invoke(del,hidden,id));
    assertNull(invoke(add,plain,id));assertNull(invoke(add,root+"/Download/sub/.cache",id));
    assertEquals(e,invoke(mv,plain,hidden,id));assertNull(invoke(mv,hidden,plain,id));
    cv.clear();cv.put("relative_path","Download/");cv.put("_display_name",".record");
    assertTrue(invoke("ensureFileColumns",0,u,Bundle.EMPTY,cv,true,null) instanceof SecurityException);
    cv.put("_display_name","book.pdf");assertNull(invoke("ensureFileColumns",0,u,Bundle.EMPTY,cv,true,null));
    gate.policy.set(Policy.EMPTY);
    assertNull(invoke(add,junk,id));assertNull(invoke(dir,junk,id,3));assertNull(invoke(del,dcim,id));
 }
 static class ExtraArgument {
    public int deleteFileForFuse(String path,int uid,int pid,boolean flag){return 0;}
    public int canDeleteFileForFuse(String path,int uid){return 1;}
 }
 static class Ambiguous {
    public int deleteFileForFuse(String a,String b,int uid){return 0;}
    public boolean unlinkForFuse(int uid,String packageName,File path){return true;}
 }
 static class UnknownOverloads {
    public int deleteFileForFuse(String path,int flags,boolean overwrite){return 0;}
    public int deleteFileUnchecked(String path,int flags){return 0;}
    public int removeFileForFuse(String path,int flags){return 0;}
 }
 static class Legacy {
    public int isDirectoryCreationOrDeletionAllowedForFuse(String path,int uid,boolean create){return 0;}
    public int deleteFile(String path,int uid){return 0;}
    private static int deleteFileUnchecked(String path){return 0;}
 }
 static class FallbackOnly {
    public int deleteFileUnchecked(String path,LocalCallingIdentity identity){return 0;}
    public void deleteAndInvalidate(java.io.File file){}
    public int delete(Uri uri,String selection,String[] args){return 0;}
    public int delete(Uri uri,Bundle extras){return 0;}
    public void deleteIfAllowed(Uri uri,Bundle opts,String path){}
 }
 static class Unsupported {
    public Object deleteFileForFuse(String path,int uid){return null;}
 }
 @Before public void clean()throws Exception{
    XposedBridge.reset();
    ((AtomicBoolean)entryField("loaded")).set(false);
    Gate gate=(Gate)entryField("gate");gate.policy.set(Policy.EMPTY);gate.trial=null;
 }
 @Test public void knownLegacySignaturesAndBlacklistedFileSemantics()throws Exception{
    Gate g=new Gate();g.policy.set(Policy.parse("1\nB/Pictures/.gs\nP/DCIM\nP/keep\nT/Safe"));
    String root=Policy.BASE;
    Entry.installDirectories(Legacy.class);((Gate)entryField("gate")).policy.set(g.policy.get());
    String dir="isDirectoryCreationOrDeletionAllowedForFuse";
    assertEquals(13,invoke(dir,root+"/Pictures/.gs",UID,true));
    assertNull(invoke(dir,root+"/Pictures/.gs",UID,false));
    assertNull(invoke(dir,root+"/DCIM",UID,true));
    assertEquals(13,invoke(dir,root+"/DCIM",UID,false));
    DeletionHooks d=new DeletionHooks(Legacy.class,g);d.install();
    assertEquals(DeletionHooks.DIRECT|DeletionHooks.UNCHECKED,d.bits());
    assertTrue(d.details().contains("deleteFile(String, int)"));
    assertNull(invoke("deleteFile",root+"/Pictures/.gs",UID));
    assertNull(invoke("deleteFile",root+"/DCIM/photo",UID));
    assertNull(invoke("deleteFile","/storage/emulated/10/keep",UID));
    assertEquals(13,invoke("deleteFile",root+"/keep",UID));
    assertEquals(13,invoke("deleteFile",root+"/Safe/child",UID));
    assertEquals(13,invoke("deleteFileUnchecked",root+"/Safe/child"));
    Gate.Trial trial=new Gate.Trial(NONCE,UID,android.os.SystemClock.elapsedRealtime());g.trial=trial;
    assertNull(invoke("deleteFile",root+trial.base+"-keep",UID+1));
    assertNull(invoke("deleteFileUnchecked",root+trial.base+"-keep"));
    assertEquals(0,trial.flags.get());
    assertEquals(13,invoke("deleteFile",root+trial.base+"-keep",UID));
    assertEquals(4,trial.flags.get());
 }
 @Test public void vendorSignaturesProtectPathsWithoutAttributingUnverifiedUids()throws Exception{
    Gate g=new Gate();g.policy.set(Policy.parse("1\nB/Pictures/.gs\nP/DCIM\nP/keep\nT/Safe"));
    String root=Policy.BASE,keep=root+"/keep";
    DeletionHooks d=new DeletionHooks(ExtraArgument.class,g);d.install();
    assertEquals(DeletionHooks.DIRECT,d.bits());assertTrue(d.details().contains("int, int, boolean"));
    assertFalse(XposedBridge.hooked("canDeleteFileForFuse"));
    assertNull(invoke("deleteFileForFuse",root+"/Pictures/.gs",UID,23,true));
    assertNull(invoke("deleteFileForFuse",root+"/DCIM/photo",UID,23,true));
    assertNull(invoke("deleteFileForFuse","/storage/emulated/10/keep",UID,23,true));
    assertEquals(13,invoke("deleteFileForFuse",keep,UID,23,true));
    assertEquals(13,invoke("deleteFileForFuse",root+"/Safe/child",UID,23,true));
    d=new DeletionHooks(Ambiguous.class,g);d.install();
    assertEquals(DeletionHooks.DIRECT,d.bits());
    assertEquals(Boolean.FALSE,invoke("unlinkForFuse",UID,"com.demo",new File(keep)));
    assertNull(invoke("unlinkForFuse",UID,"com.demo",new File(root+"/keeps")));
    assertNull(invoke("deleteFileForFuse",keep,root+"/other",UID));
    assertNull(invoke("deleteFileForFuse",keep,"/storage/emulated/10/other",UID));
    assertEquals(13,invoke("deleteFileForFuse","com.demo",keep,UID));
    assertEquals(13,invoke("deleteFileForFuse",keep,"com.demo",UID));
    Gate.Trial trial=new Gate.Trial(NONCE,UID,android.os.SystemClock.elapsedRealtime());g.trial=trial;
    String target=root+trial.base+"-keep";
    assertNull(invoke("deleteFileForFuse",target,UID,UID,true));
    assertNull(invoke("deleteFileForFuse",target,"com.demo",UID));
    assertNull(invoke("unlinkForFuse",UID,"com.demo",new File(target)));
    assertEquals(0,trial.flags.get());
 }
 @Test public void fallbackProtectsAndTrialNeedsCorrectUid()throws Exception{
    Gate g=new Gate();g.policy.set(Policy.parse("1\nB/junk\nT/Safe\nP/photo"));
    String root=Policy.BASE,keep=root+"/Safe/file";
    DeletionHooks d=new DeletionHooks(FallbackOnly.class,g);d.install();
    assertEquals(64|128|256|16,d.bits());assertTrue(d.details().contains("未找到"));
    LocalCallingIdentity identity=new LocalCallingIdentity(UID);
    assertEquals(13,invoke("deleteFileUnchecked",keep,identity));
    assertNull(invoke("deleteFileUnchecked",root+"/junk",identity));
    assertNull(invoke("deleteFileUnchecked",root+"/Safer/file",identity));
    assertTrue(invoke("deleteIfAllowed",null,null,keep) instanceof SecurityException);
    Uri uri=Uri.parse("content://media/external_primary/file");
    assertTrue(invoke("delete",uri,"_data = ?",new String[]{keep}) instanceof SecurityException);
    assertNull(invoke("delete",uri,"_data LIKE ?",new String[]{keep}));
    assertNull(invoke("delete",uri,"_data=? OR _data=?",new String[]{keep,"x"}));
    assertNull(invoke("delete",Uri.parse("content://media/xxxx/file"),"_data=?",new String[]{keep}));
    assertNull(invoke("delete",uri,"_data=?",new String[]{root+"/junk"}));
    assertNull(invoke("delete",uri,"_d a t a=?",new String[]{keep}));
    assertNull(invoke("delete",uri,Bundle.EMPTY));
    assertNull(invoke("delete",uri,(Object)null));
    Bundle exact=new Bundle();
    exact.putString(ContentResolver.QUERY_ARG_SQL_SELECTION," (_DATA = ?) ");
    exact.putStringArray(ContentResolver.QUERY_ARG_SQL_SELECTION_ARGS,new String[]{keep});
    assertTrue(invoke("delete",uri,exact) instanceof SecurityException);
    assertNull(invoke("delete",Uri.parse("content://media/external_primary/file/42"),exact));
    assertNull(invoke("delete",Uri.parse("content://media/external_primary/audio/playlists/42/members"),exact));
    assertNull(invoke("delete",Uri.parse("content://media/external_primary/file?deletedata=false"),exact));
    exact.putStringArray(ContentResolver.QUERY_ARG_SQL_SELECTION_ARGS,new String[]{keep,"any"});
    assertNull(invoke("delete",uri,exact));
    long before=g.denied.get();invoke("deleteAndInvalidate",new java.io.File(keep));assertEquals(before+1,g.denied.get());
    long now=android.os.SystemClock.elapsedRealtime();
    Gate.Trial test=new Gate.Trial(NONCE,UID,now);
    g.trial=test;
    String target=root+test.base+"-keep";
    assertNull(invoke("deleteFileUnchecked",target,null));assertEquals(0,test.flags.get());
    assertNull(invoke("deleteFileUnchecked",target,new LocalCallingIdentity(UID+1)));
    assertNull(invoke("deleteIfAllowed",null,null,target));assertEquals(0,test.flags.get());
    assertEquals(13,invoke("deleteFileUnchecked",target,identity));
    assertEquals(4,test.flags.get());assertEquals("deleteFileUnchecked",test.deleteVia);
    g.policy.set(Policy.parse("0\nT/Safe"));assertNull(invoke("deleteFileUnchecked",keep,null));
 }
 @Test public void rejectedAndUnrecognizedSignaturesNotMarkedAsInstalled(){
    Gate g=new Gate();DeletionHooks d=new DeletionHooks(Legacy.class,g);
    XposedBridge.reject="deleteFile";d.install();
    assertEquals(DeletionHooks.UNCHECKED,d.bits());assertTrue(d.details().contains("IllegalArgumentException"));
    XposedBridge.reject="";d.install();d.install();
    assertEquals(DeletionHooks.DIRECT|DeletionHooks.UNCHECKED,d.bits());assertEquals(2,XposedBridge.registrations);
    XposedBridge.reset();
    d=new DeletionHooks(UnknownOverloads.class,g);d.install();
    assertEquals(0,d.bits());assertEquals(0,XposedBridge.registrations);
    assertTrue(d.details().contains("removeFileForFuse"));
    DeletionHooks bad=new DeletionHooks(Unsupported.class,g);bad.install();
    assertEquals(0,bad.bits());assertTrue(bad.details().contains("不支持的签名"));
 }
 @Test public void bootstrapRetriesAndPreservesNewerBridgeSync(){
    Gate target=new Gate();
    AtomicInteger reads=new AtomicInteger();
    List<Long> pauses=new ArrayList<>();
    Entry.retryInitialSnapshot(target,()->{
        int n=reads.incrementAndGet();
        if(n<10)throw new android.os.RemoteException("unavailable");
        if(n==10)return "invalid";
        return "1\nB/boot";
    },pauses::add);
    assertEquals(11,reads.get());
    assertEquals(List.of(2000L,4000L,8000L,16000L,32000L,64000L,128000L,256000L,300000L,300000L),pauses);
    assertEquals("1\nB/boot",target.policy.get().encode());
    assertTrue(ShadowLog.getLogsForTag("PathDeny").stream().anyMatch(e->e.msg.contains("RemoteException")));
    assertFalse(ShadowLog.getLogsForTag("PathDeny").stream().anyMatch(e->e.msg.contains("unavailable diagnostic detail")));
    Entry.retryInitialSnapshot(target,()->{throw new AssertionError("already synced");},
        wait->{throw new AssertionError("already synced");});

    Gate racing=new Gate();
    Policy fresh=Policy.parse("0\nB/new");
    Entry.retryInitialSnapshot(racing,()->{
        racing.policy.set(fresh);
        return "1\nB/stale";
    },wait->{throw new AssertionError("retry after sync");});
    assertSame(fresh,racing.policy.get());

    Gate betweenAttempts=new Gate();
    Entry.retryInitialSnapshot(betweenAttempts,()->{
        assertSame(Policy.EMPTY,betweenAttempts.policy.get());
        throw new android.os.RemoteException();
    },wait->betweenAttempts.policy.set(fresh));
    assertSame(fresh,betweenAttempts.policy.get());
 }
 private static Bundle bridge(MediaProvider provider,String action,Bundle options){
    return (Bundle)XposedBridge.invokeOn(provider,"call",Policy.METHOD,action,options);
 }
 @Test public void bridgeRequiresAppAndOwnerUidAndBindsChallenge()throws Exception{
    loadProvider();
    MediaProvider provider=new MediaProvider();
    Gate gate=(Gate)entryField("gate");
    Bundle config=new Bundle();config.putString("config","1\nB/real");
    ShadowBinder.setCallingUid(UID);
    ShadowContentProvider shadow=Shadow.extract(provider);
    shadow.setCallingPackage("com.other");
    assertEquals(0,bridge(provider,"sync",config).getInt("protocol"));
    assertSame(Policy.EMPTY,gate.policy.get());
    shadow.setCallingPackage(Policy.APP);
    ShadowBinder.setCallingUid(100000+UID);
    assertEquals(0,bridge(provider,"sync",config).getInt("protocol"));
    assertSame(Policy.EMPTY,gate.policy.get());
    ShadowBinder.setCallingUid(UID);
    assertEquals(0,bridge(provider,"ping",null).getInt("protocol"));
    Bundle reply=bridge(provider,"sync",config);
    long session=reply.getLong("session");
    assertEquals(1,reply.getInt("protocol"));
    assertEquals(Policy.RULES_VERSION,reply.getInt("rulesVersion"));
    assertEquals(config.getString("config"),reply.getString("config"));
    assertEquals(session,bridge(provider,"ping",Bundle.EMPTY).getLong("session"));
    config.putString("config","invalid");
    assertEquals(0,bridge(provider,"sync",config).getInt("protocol"));
    assertEquals("1\nB/real",gate.policy.get().encode());

    Bundle challenge=new Bundle();challenge.putString("nonce",NONCE);
    Bundle wrong=new Bundle();wrong.putString("nonce","bad-nonce");
    assertEquals(0,bridge(provider,"begin",wrong).getInt("protocol"));assertNull(gate.trial);
    assertEquals(1,bridge(provider,"begin",challenge).getInt("protocol"));
    assertEquals(UID,gate.trial.issuer);
    assertEquals(0,bridge(provider,"finish",wrong).getInt("flags"));assertNotNull(gate.trial);
    String keep=Policy.BASE+gate.trial.base+"-keep";
    assertNull(invoke("deleteFileForFuse",keep,UID+1));assertEquals(0,gate.trial.flags.get());
    assertEquals(13,invoke("deleteFileForFuse",keep,UID));
    ShadowBinder.setCallingUid(UID+1);
    assertEquals(0,bridge(provider,"finish",challenge).getInt("flags"));assertNotNull(gate.trial);
    ShadowBinder.setCallingUid(UID);
    reply=bridge(provider,"finish",challenge);
    assertEquals(session,reply.getLong("session"));assertEquals(4,reply.getInt("flags"));
    assertEquals("deleteFileForFuse",reply.getString("deleteVia"));
    assertNull(gate.trial);assertNull(invoke("deleteFileForFuse",keep,UID));
 }
 @Test public void sourceSnapshotRequiresResolvedMediaProviderUid(){
    Context app=RuntimeEnvironment.getApplication();
    Source source=Robolectric.setupContentProvider(Source.class,Policy.AUTH);
    assertNull(source.call("other",null,null));
    assertThrows(SecurityException.class,()->source.call("snapshot",null,null));
    PackageInfo pkg=new PackageInfo();pkg.packageName="com.android.providers.media.module";
    pkg.applicationInfo=new ApplicationInfo();
    pkg.applicationInfo.packageName=pkg.packageName;pkg.applicationInfo.uid=UID;
    ProviderInfo media=new ProviderInfo();
    media.authority="media";media.packageName=pkg.packageName;media.applicationInfo=pkg.applicationInfo;
    media.name=MediaProvider.class.getName();media.enabled=true;
    pkg.providers=new ProviderInfo[]{media};
    shadowOf(app.getPackageManager()).installPackage(pkg);
    assertNotNull(app.getPackageManager().resolveContentProvider("media",0));
    Source.prefs(app).edit().putString("snapshot","1\nB/folder").commit();
    ShadowBinder.setCallingUid(UID+1);
    assertThrows(SecurityException.class,()->source.call("snapshot",null,null));
    ShadowBinder.setCallingUid(UID);
    assertEquals("1\nB/folder",source.call("snapshot",null,null).getString("config"));
 }
 @Test public void probeChecksPreparationNewItemsRenameAndCleanupBeforeCreation(){
    File download=new File(Policy.BASE,"Download");
    Client.ProbePaths paths=new Client.ProbePaths(download,NONCE);
    assertEquals("准备",paths.conflict(Policy.parse("1\nD/Download")));
    assertEquals("准备",paths.conflict(Policy.parse("1\nG/Download/*")));
    assertEquals("新建",paths.conflict(Policy.parse("1\nB/Download/"+paths.file.getName())));
    assertEquals("改名移入",paths.conflict(Policy.parse("1\nB/Download/"+paths.move.getName())));
    assertEquals("清理",paths.conflict(Policy.parse("1\nT/Download")));
    assertEquals("清理",paths.conflict(Policy.parse("1\nP/Download/"+paths.safe.getName())));
    assertNull(paths.conflict(Policy.parse("1\nG/Download/.*\ng/Download/*")));
    assertNull(paths.conflict(Policy.parse("1\nB/Download")));
    assertNull(paths.conflict(Policy.parse("1\nP/Download")));
 }
 @Test public void partialRegistrationRemainsTestable(){
    Client.Status s=new Client.Status();s.connected=s.same=true;s.hooks=1|2|8|16|32|64;
    assertTrue(s.canTest());assertFalse(s.ready());assertTrue(s.mediaReady());assertTrue(s.fallback());assertFalse(s.direct());
    s.hooks=15|DeletionHooks.EXACT_QUERY;
    assertFalse(s.mediaReady());assertFalse(s.ready());
    s.hooks|=Entry.MEDIA_PATH;
    assertFalse(s.mediaReady());assertFalse(s.ready());
    s.hooks|=DeletionHooks.MEDIA;
    assertTrue(s.mediaReady());assertTrue(s.ready());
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
