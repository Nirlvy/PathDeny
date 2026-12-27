package io.github.nirlvy.pathdeny;
import android.app.*;
import android.content.*;
import android.view.*;
import android.widget.*;
import android.os.*;
import android.graphics.*;
import java.io.*;
import java.nio.file.Paths;
import java.util.*;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.*;
import org.robolectric.shadows.*;
import static org.junit.Assert.*;
@RunWith(RobolectricTestRunner.class)
@Config(sdk=35,qualifiers="zh-rCN-w360dp-h752dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class RunUi {
 static void sleep() throws Exception {Thread.sleep(200);ShadowLooper.idleMainLooper();}
 View seek(View v,String s){
   if(v instanceof TextView&&((TextView)v).getText().toString().startsWith(s))return v;
   if(v instanceof ViewGroup)for(int i=0;i<((ViewGroup)v).getChildCount();i++){View a=seek(((ViewGroup)v).getChildAt(i),s);if(a!=null)return a;}
   return null;
 }
 void shot(Home a,String filename)throws Exception{shot(a,filename,720,1504);}
 void shot(Home a,String filename,int w,int h)throws Exception{
   sleep();
   View view=a.getWindow().getDecorView();

   view.measure(View.MeasureSpec.makeMeasureSpec(w,1073741824),View.MeasureSpec.makeMeasureSpec(h,1073741824));view.layout(0,0,w,h);
   Bitmap frame=Bitmap.createBitmap(w,h,Bitmap.Config.ARGB_8888);
   view.draw(new Canvas(frame));
   try(FileOutputStream f=new FileOutputStream(filename+".png")){frame.compress(Bitmap.CompressFormat.PNG,100,f);}
 }
 // Robolectric renders each window separately. Combine both for the no-blur fallback.
 void sheetShot(Home a,String name,String title)throws Exception{
   sleep();
   AlertDialog d=(AlertDialog)ShadowDialog.getLatestDialog();assertTrue(d.isShowing());
   View base=a.getWindow().getDecorView();Window dialog=d.getWindow();
   WindowManager.LayoutParams params=dialog.getAttributes();View panel=dialog.getDecorView();
   int w=a.getResources().getDisplayMetrics().widthPixels,h=a.getResources().getDisplayMetrics().heightPixels;
   layout(base,w,h);
   assertTrue(params.width>0&&params.width<w);
   panel.measure(View.MeasureSpec.makeMeasureSpec(params.width,View.MeasureSpec.EXACTLY),
                 View.MeasureSpec.makeMeasureSpec(h-params.y*2,View.MeasureSpec.AT_MOST));
   int dh=panel.getMeasuredHeight();panel.layout(0,0,params.width,dh);
   assertTrue(dh>0&&dh<h);View head=seek(panel,title);
   assertNotNull(head);assertTrue(head.isShown());assertTrue(head.getWidth()>0);
   String overflow="";
   for(int id:new int[]{-1,-2,-3}){
      Button b=d.getButton(id);
      if(b==null||!b.isShown())continue;
      int[] pos=new int[2];b.getLocationInWindow(pos);
      if(pos[0]<0||pos[1]<0||pos[0]+b.getWidth()>params.width||pos[1]+b.getHeight()>dh)
          overflow+=b.getText()+" at ("+pos[0]+","+pos[1]+") size "+b.getWidth()+"x"+b.getHeight()+" in "+params.width+"x"+dh;
   }
   Bitmap frame=Bitmap.createBitmap(w,h,Bitmap.Config.ARGB_8888);Canvas c=new Canvas(frame);
   base.draw(c);c.drawColor(Color.argb(Math.round(255*params.dimAmount),0,0,0));
   c.translate((w-params.width)/2f,h-dh-params.y);panel.draw(c);
   try(FileOutputStream f=new FileOutputStream(name+".png")){frame.compress(Bitmap.CompressFormat.PNG,100,f);}
   assertEquals("Buttons must fit inside dialog","",overflow);
 }
 @Test public void glassDialogs()throws Exception{
   ShadowEnvironment.setExternalStorageDirectory(Paths.get("/storage/emulated/0"));
   var ctl=Robolectric.buildActivity(Home.class).setup();Home a=ctl.get();
   assertTrue(a.add(Arrays.asList("/Download/temp","/新建文件夹","/.test"),false));
   a.appSettings();sheetShot(a,"settings","应用设置");ShadowDialog.getLatestDialog().dismiss();
   a.manual();sheetShot(a,"manual","添加禁止创建路径");
   Dialog manual=ShadowDialog.getLatestDialog();a.manual();a.appSettings();assertSame(manual,ShadowDialog.getLatestDialog());manual.dismiss();
   a.diagnosis();sheetShot(a,"diagnostics","查看状态");Dialog shown=ShadowDialog.getLatestDialog();
   ctl.pause().stop().destroy();
   assertFalse(shown.isShowing());
 }
 @Test @Config(sdk=35,qualifiers="zh-rCN-w360dp-h752dp-night-xhdpi")
 public void darkModeAndControls() throws Exception {
   ShadowEnvironment.setExternalStorageDirectory(Paths.get("/storage/emulated/0"));
   var ctl=Robolectric.buildActivity(Home.class).setup();
   Home a=ctl.get();View v=a.getWindow().getDecorView();
   a.tab(true);
   a.presets();sleep();
   verifyFixed(v);mark(v,"DCIM").performClick();shot(a,"presets-night");
   seek(v,"保存预设").performClick();sleep();
   assertEquals("1\nP/DCIM",Source.current(a).encode());
   assertTrue(a.add(Arrays.asList("/Documents"),false));
   shot(a,"night");
   a.edit("/DCIM");sleep();
   sheetShot(a,"edit-night","编辑规则");
   AlertDialog ed=(AlertDialog)ShadowDialog.getLatestDialog();
   ed.getButton(DialogInterface.BUTTON_NEUTRAL).performClick();sleep();
   assertEquals("1\nP/Documents",Source.current(a).encode());
   a.tab(false);
   assertTrue(a.add(Arrays.asList("/Download/test"),true));
   assertTrue(a.save(new Policy(false,Source.current(a).items)));
   assertFalse(Source.current(a).enabled);
   ctl.pause().stop().destroy();
 }
 @Test @Config(sdk=35,qualifiers="zh-rCN-w320dp-h568dp-xhdpi")
 public void denyTreeKeepsRuleActionsAndExpansion() throws Exception {
   ShadowEnvironment.setExternalStorageDirectory(Paths.get("/storage/emulated/0"));
   var ctl=Robolectric.buildActivity(Home.class).setup();
   Home a=ctl.get();View v=a.getWindow().getDecorView();
   assertTrue(a.add(Arrays.asList("/Cache","/Cache/log","/Cache/data/tmp/a.txt",
           "/Cache/data/tmp/b.txt","/Cache/data/tmp/*.tmp","/Caches/only","/cache/lower"),false));
   View cache=find(v,LinearLayout.class,"/Cache，6 条规则");
   assertNotNull(cache);assertEquals("已折叠",cache.getStateDescription());
   assertNotNull(seek(v,"/Caches/only"));assertNull(find(v,Switch.class,"/cache/lower"));
   assertNull(find(v,Switch.class,"/Cache/log"));
   shot(a,"tree-collapsed",640,1504);
   cache.performClick();
   cache=find(v,LinearLayout.class,"/Cache，6 条规则");
   assertEquals("已展开",cache.getStateDescription());
   assertNotNull(find(v,Switch.class,"/cache/lower"));
   View nested=find(v,LinearLayout.class,"/Cache/data/tmp，3 条规则");
   assertNotNull(nested);assertNotNull(seek(nested,"data/tmp"));
   assertEquals("已折叠",nested.getStateDescription());
   assertNull(find(v,Switch.class,"/Cache/data/tmp/a.txt"));
   nested.performClick();
   layout(v,640,1136);
   View leaf=seek(v,"a.txt");
   assertNotNull(leaf);assertTrue(leaf.getWidth()>0);
   int[] pos=new int[2];
   Switch leafToggle=find(v,Switch.class,"/Cache/data/tmp/a.txt");
   assertNotNull(leafToggle);leafToggle.getLocationInWindow(pos);
   assertTrue(pos[0]>=0&&pos[0]+leafToggle.getWidth()<=640);
   ScrollView list=find(v,ScrollView.class,null);
   list.scrollTo(0,460);
   shot(a,"tree-open",640,1504);
   String pattern="/Cache/data/tmp/*.tmp";
   assertEquals(Character.valueOf('G'),Source.current(a).items.get(pattern));
   View editPattern=find(v,LinearLayout.class,pattern+"，通配符，编辑");
   assertNotNull(editPattern);editPattern.performClick();
   AlertDialog patternDialog=(AlertDialog)ShadowDialog.getLatestDialog();
   assertTrue(patternDialog.isShowing());
   assertNotNull(seek(patternDialog.getWindow().getDecorView(),pattern));
   find(patternDialog.getWindow().getDecorView(),CheckBox.class,null).performClick();
   patternDialog.getButton(DialogInterface.BUTTON_POSITIVE).performClick();ShadowLooper.idleMainLooper();
   assertEquals(Character.valueOf('H'),Source.current(a).items.get(pattern));
   Switch patternToggle=find(v,Switch.class,pattern);patternToggle.performClick();
   assertEquals(Character.valueOf('h'),Source.current(a).items.get(pattern));
   assertSame(patternToggle,find(v,Switch.class,pattern));
   find(v,Switch.class,pattern).performClick();
   assertEquals(Character.valueOf('H'),Source.current(a).items.get(pattern));
   find(v,Switch.class,"/Cache").performClick();
   assertEquals(Character.valueOf('b'),Source.current(a).items.get("/Cache"));
   assertTrue(find(v,Switch.class,"/Cache/data/tmp/a.txt").isChecked());
   find(v,LinearLayout.class,"/Cache，已暂停，编辑").performClick();
   AlertDialog dialog=(AlertDialog)ShadowDialog.getLatestDialog();
   assertTrue(dialog.isShowing());
   assertNotNull(seek(dialog.getWindow().getDecorView(),"/Cache"));
   dialog.getButton(DialogInterface.BUTTON_NEUTRAL).performClick();
   ShadowLooper.idleMainLooper();
   assertFalse(Source.current(a).items.containsKey("/Cache"));
   cache=find(v,LinearLayout.class,"/Cache，5 条规则");
   assertNotNull(cache);cache.performClick();
   assertNull(find(v,Switch.class,"/Cache/data/tmp/a.txt"));
   find(v,LinearLayout.class,"/Cache，5 条规则").performClick();
   assertNotNull(find(v,Switch.class,"/Cache/data/tmp/a.txt"));
   seek(v,"防删白名单").performClick();
   assertNotNull(seek(v,"安卓目录预设"));
   assertFalse(a.add(Arrays.asList("/Documents/.*"),false));
   assertNull(find(v,Switch.class,"/Cache/data/tmp/a.txt"));
   seek(v,"黑名单").performClick();
   assertNotNull(find(v,Switch.class,"/Cache/data/tmp/a.txt"));
   ctl.recreate();
   assertNotNull(find(ctl.get().getWindow().getDecorView(),Switch.class,"/Cache/data/tmp/a.txt"));
   ctl.pause().stop().destroy();
 }
 @Test public void launchAndEdit() throws Exception {
   ShadowEnvironment.setExternalStorageDirectory(Paths.get("/storage/emulated/0"));
   var ctl=Robolectric.buildActivity(Home.class).setup();
   Home a=ctl.get();
   View v=a.getWindow().getDecorView();
   shot(a,"default");
   assertNotNull(seek(v,"手动输入"));
   assertTrue(a.add(Arrays.asList("/Download/temp","/新建文件夹","/.test"),false));
   assertFalse(a.add(Arrays.asList("/Android/data"),false));
   shot(a,"custom");
   assertNotNull(seek(v,"/新建文件夹"));
   seek(v,"防删白名单").performClick();
   assertNotNull(seek(v,"安卓目录预设"));
   assertTrue(a.add(Arrays.asList("/Pictures","/DCIM"),false));
   assertFalse(a.add(Arrays.asList("/Download/temp"),false));
   assertTrue(a.add(Arrays.asList("/Documents/资料"),true));
   shot(a,"protect");
   assertEquals("1\nB/Download/temp\nB/新建文件夹\nB/.test\nP/Pictures\nP/DCIM\nT/Documents/资料",Source.current(a).encode());
   a.presets();sleep();
   verifyFixed(v);shot(a,"presets");
   assertTrue(mark(v,"DCIM").isChecked());assertFalse(mark(v,"Music").isChecked());
   mark(v,"Music").performClick();a.onBackPressed();discardDraft();
   assertFalse(Source.current(a).items.containsKey("/Music"));
   a.manual();sleep();assertNotNull(ShadowDialog.getLatestDialog());ShadowDialog.getLatestDialog().dismiss();
   a.edit("/DCIM");sleep();ShadowDialog.getLatestDialog().dismiss();
   a.diagnosis();sleep();ShadowDialog.getLatestDialog().dismiss();
   a.startBrowser();sleep();assertNotNull(seek(v,"选择防删路径"));
   a.onBackPressed();sleep();assertNotNull(seek(v,"安卓目录预设"));
   ctl.pause().stop().destroy();
 }
 @Test public void duplicateManualRuleAppliesDepthAndPreservesLiteralStars()throws Exception{
   ShadowEnvironment.setExternalStorageDirectory(Paths.get("/storage/emulated/0"));
   Source.prefs(RuntimeEnvironment.getApplication()).edit().putString("snapshot","1\nb/Download/File*.log\ng/Download/.*").commit();
   var ctl=Robolectric.buildActivity(Home.class).setup();Home a=ctl.get();
   for(String path:new String[]{"/download/file*.LOG","/download/.*"}){
     a.manual();AlertDialog dialog=(AlertDialog)ShadowDialog.getLatestDialog();
     View body=dialog.getWindow().getDecorView();find(body,EditText.class,null).setText(path);
     assertTrue(seek(body,"提交后将按勾选状态更新并启用已有规则").isShown());
     find(body,CheckBox.class,null).performClick();dialog.getButton(DialogInterface.BUTTON_POSITIVE).performClick();
     ShadowLooper.idleMainLooper();assertFalse(dialog.isShowing());
   }
   Policy current=Source.current(a);
   assertEquals("1\nD/Download/File*.log\nH/Download/.*",current.encode());
   assertFalse(current.deny(Policy.CREATE,Policy.BASE+"/Download/FileX.log",null));
   assertTrue(current.deny(Policy.CREATE,Policy.BASE+"/Download/.cache/child",null));
   a.edit("/Download/.*");AlertDialog stale=(AlertDialog)ShadowDialog.getLatestDialog();
   assertTrue(a.add(Collections.singleton("/download/.*"),false));
   stale.getButton(DialogInterface.BUTTON_NEUTRAL).performClick();ShadowLooper.idleMainLooper();
   assertEquals(Character.valueOf('G'),Source.current(a).items.get("/Download/.*"));
   ctl.pause().stop().destroy();
 }
 @Test public void treeExpansionSurvivesPathCompression()throws Exception{
   ShadowEnvironment.setExternalStorageDirectory(Paths.get("/storage/emulated/0"));
   var ctl=Robolectric.buildActivity(Home.class).setup();Home a=ctl.get();View v=a.getWindow().getDecorView();
   assertTrue(a.add(Arrays.asList("/Group","/Group/branch/a","/group/BRANCH/b"),false));
   find(v,LinearLayout.class,"/Group，3 条规则").performClick();
   find(v,LinearLayout.class,"/Group/branch，2 条规则").performClick();
   a.edit("/Group");AlertDialog remove=(AlertDialog)ShadowDialog.getLatestDialog();
   remove.getButton(DialogInterface.BUTTON_NEUTRAL).performClick();ShadowLooper.idleMainLooper();
   assertEquals("已展开",find(v,LinearLayout.class,"/Group/branch，2 条规则").getStateDescription());
   assertNotNull(find(v,Switch.class,"/group/BRANCH/b"));
   assertTrue(a.add(Arrays.asList("/Other","/Other/leaf"),false));
   assertNotNull(find(v,Switch.class,"/Group/branch/a"));
   ctl.pause().stop().destroy();
 }
 <T> T find(View v,Class<T> type,String desc){
   if(type.isInstance(v)&&(desc==null||desc.contentEquals(v.getContentDescription()==null?"":v.getContentDescription())))return type.cast(v);
   if(v instanceof ViewGroup)for(int i=0;i<((ViewGroup)v).getChildCount();i++){
     T child=find(((ViewGroup)v).getChildAt(i),type,desc);
     if(child!=null)return child;
   }
   return null;
 }
 CheckBox mark(View v,String desc){
   CheckBox c=find(v,CheckBox.class,desc);assertNotNull("checkbox "+desc,c);return c;
 }
 void verifyFixed(View v){
   for(String name:new String[]{"Android","Android/data"}){
     CheckBox check=mark(v,name);assertTrue(check.isChecked());assertFalse(check.isEnabled());
   }
 }
 void discardDraft(){
   AlertDialog d=(AlertDialog)ShadowDialog.getLatestDialog();
   assertTrue(d.isShowing());assertNotNull(seek(d.getWindow().getDecorView(),"放弃未保存的更改？"));
   d.getButton(DialogInterface.BUTTON_POSITIVE).performClick();ShadowLooper.idleMainLooper();
 }
 void layout(View v,int w,int h){
   v.measure(View.MeasureSpec.makeMeasureSpec(w,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(h,View.MeasureSpec.EXACTLY));
   v.layout(0,0,w,h);
 }
 void awaitList(View v,int count)throws Exception{
   ListView l=find(v,ListView.class,null);
   for(int i=0;i<30&&l.getCount()!=count;i++){Thread.sleep(60);ShadowLooper.idleMainLooper();}
   assertEquals(count,l.getCount());sleep();layout(v,720,1504);
 }
 @Test @Config(shadows={TemporaryUser.class})
 public void pickerRetainsPositionAndDraft()throws Exception{
   java.nio.file.Path base=java.nio.file.Files.createTempDirectory("chooser");
   for(int i=0;i<72;i++)java.nio.file.Files.createDirectory(base.resolve("Folder-"+(100+i)));
   java.nio.file.Files.createDirectories(base.resolve("Folder-136/Cache"));
   java.nio.file.Files.createFile(base.resolve("Folder-136/Cache/info.txt"));
   ShadowEnvironment.setExternalStorageDirectory(base);
   var ctl=Robolectric.buildActivity(Home.class).setup();
   Home a=ctl.get();View v=a.getWindow().getDecorView();
   assertTrue(a.add(Arrays.asList("/Folder-135","/Folder-134/*.tmp","/Missing"),false));
   a.startBrowser();awaitList(v,72);
   EditText search=find(v,EditText.class,null);ListView list=find(v,ListView.class,null);
   search.setText("Folder-1");sleep();layout(v,720,1504);
   list.setSelectionFromTop(33,-19);sleep();layout(v,720,1504);
   assertEquals(33,list.getFirstVisiblePosition());
   int offset=list.getChildAt(0).getTop();assertEquals(-19,offset);
   assertEquals("部分选中",mark(v,"选择 Folder-134").getStateDescription());
   CheckBox saved=mark(v,"选择 Folder-135");assertTrue(saved.isChecked());saved.performClick();
   assertFalse(saved.isChecked());assertTrue(Source.current(a).items.containsKey("/Folder-135"));
   ((View)mark(v,"选择 Folder-136").getParent()).performClick();awaitList(v,1);
   assertEquals("",search.getText().toString());
   ((View)mark(v,"选择 Cache").getParent()).performClick();awaitList(v,1);
   mark(v,"选择 info.txt").performClick();search.setText("info");
   ctl.recreate();a=ctl.get();v=a.getWindow().getDecorView();awaitList(v,1);
   search=find(v,EditText.class,null);list=find(v,ListView.class,null);
   assertEquals("info",search.getText().toString());assertTrue(mark(v,"选择 info.txt").isChecked());
   a.onBackPressed();awaitList(v,1);
   assertEquals("部分选中",mark(v,"选择 Cache").getStateDescription());
   seek(v,"上一级").performClick();awaitList(v,72);
   assertEquals("Folder-1",search.getText().toString());
   assertEquals(33,list.getFirstVisiblePosition());assertEquals(offset,list.getChildAt(0).getTop());
   assertFalse(mark(v,"选择 Folder-135").isChecked());
   CheckBox partial=mark(v,"选择 Folder-136");assertFalse(partial.isChecked());
   assertEquals("部分选中",partial.getStateDescription());
   partial.performClick();assertTrue(partial.isChecked());partial.performClick();
   assertEquals("部分选中",partial.getStateDescription());
   shot(a,"picker");seek(v,"保存  ·  新增 1  移除 1").performClick();sleep();
   Policy updated=Source.current(a);
   assertFalse(updated.items.containsKey("/Folder-135"));
   assertFalse(updated.items.containsKey("/Folder-136"));
   assertTrue(updated.items.containsKey("/Folder-136/Cache/info.txt"));
   assertTrue(updated.items.containsKey("/Missing"));assertTrue(updated.items.containsKey("/Folder-134/*.tmp"));
   assertTrue(java.nio.file.Files.isDirectory(base.resolve("Folder-135")));
   a.startBrowser();awaitList(v,72);mark(v,"选择 Folder-100").performClick();seek(v,"取消").performClick();discardDraft();
   assertEquals(updated.encode(),Source.current(a).encode());
   ctl.pause().stop().destroy();
 }
 @Implements(value=Client.class,isInAndroidSdk=false)
 public static class TemporaryUser {
   @Implementation protected static boolean userZero(){return true;}
   @Implementation protected static boolean permission(){return true;}
 }
 AlertDialog awaitCleanup()throws Exception{
   for(int i=0;i<25;i++){
     sleep();
     AlertDialog d=(AlertDialog)ShadowDialog.getLatestDialog();
     if(d!=null&&d.isShowing()&&d.getButton(DialogInterface.BUTTON_POSITIVE)!=null&&
        "永久删除".contentEquals(d.getButton(DialogInterface.BUTTON_POSITIVE).getText()))return d;
   }
   throw new AssertionError("Confirmation did not open");
 }
 @Test @Config(shadows={TemporaryUser.class})
 public void cleanupPreviewCanBeCancelled()throws Exception{
   java.nio.file.Path base=java.nio.file.Files.createTempDirectory("preview");
   java.nio.file.Files.createDirectories(base.resolve("Cache/a"));
   java.nio.file.Files.writeString(base.resolve("Cache/a/test.tmp"),"hello");
   java.nio.file.Files.createFile(base.resolve("catalog.db"));
   java.nio.file.Files.createDirectories(base.resolve("Download/.cache"));
   java.nio.file.Files.createDirectories(base.resolve("Documents"));
   java.nio.file.Files.writeString(base.resolve("Documents/keep.txt"),"keep");
   java.nio.file.Files.writeString(base.resolve("Download/.cache/record"),"abc");
   java.nio.file.Files.writeString(base.resolve("Download/keep.pdf"),"pdf");
   java.nio.file.Files.createFile(base.resolve("Download/.ok"));
   ShadowEnvironment.setExternalStorageDirectory(base);
   var ctl=Robolectric.buildActivity(Home.class).setup();Home a=ctl.get();View v=a.getWindow().getDecorView();
   assertEquals(base,Client.root().toPath());
   assertTrue(a.add(Arrays.asList("/Cache","/catalog.db","/Other","/Documents"),false));
   a.tab(true);assertTrue(a.add(Arrays.asList("/Documents/keep.txt","/Download/.ok"),false));a.tab(false);
   seek(v,"手动输入").performClick();sleep();
   AlertDialog manual=(AlertDialog)ShadowDialog.getLatestDialog();
   EditText input=find(manual.getWindow().getDecorView(),EditText.class,null);
   input.setText("/download/.*");manual.getButton(DialogInterface.BUTTON_POSITIVE).performClick();sleep();
   Policy initial=Source.current(a);
   assertEquals(Character.valueOf('G'),initial.items.get("/Download/.*"));
   assertTrue(initial.deny(Policy.CREATE,Policy.BASE+"/Download/.cache",null));
   assertFalse(initial.deny(Policy.CREATE,Policy.BASE+"/Download/keep.pdf",null));
   assertFalse(a.add(Arrays.asList("/*"),false));assertFalse(a.add(Arrays.asList("/Download/*/a"),false));
   seek(v,"清理全部匹配项").performClick();
   AlertDialog d=awaitCleanup();View dialog=d.getWindow().getDecorView();
   assertNull(find(dialog,CheckBox.class,null));assertNotNull(seek(dialog,"含通配符匹配项"));
   assertNotNull(seek(dialog,"直接匹配 3 项  ·  随目录清理 3 项"));
   assertEquals(6,find(dialog,ListView.class,null).getCount());
   sheetShot(a,"confirmation","确认永久删除");
   d.getButton(DialogInterface.BUTTON_NEGATIVE).performClick();sleep();
   assertTrue(java.nio.file.Files.exists(base.resolve("Cache/a/test.tmp")));
   assertTrue(java.nio.file.Files.exists(base.resolve("Download/.cache/record")));
   assertEquals(initial.encode(),Source.current(a).encode());
   seek(v,"清理全部匹配项").performClick();d=awaitCleanup();
   d.getButton(DialogInterface.BUTTON_POSITIVE).performClick();
   for(int i=0;i<24&&java.nio.file.Files.exists(base.resolve("Cache"));i++)sleep();
   sleep();
   for(String gone:new String[]{"Cache","catalog.db","Download/.cache"})assertFalse(java.nio.file.Files.exists(base.resolve(gone)));
   for(String keep:new String[]{"Download/.ok","Download/keep.pdf","Documents/keep.txt"})assertTrue(java.nio.file.Files.exists(base.resolve(keep)));
   assertEquals(initial.encode(),Source.current(a).encode());
   assertNotNull(seek(v,"清理全部匹配项"));ctl.pause().stop().destroy();
 }
 @Test @Config(sdk=35,qualifiers="zh-rCN-w320dp-h568dp-xhdpi")
 public void narrowPresets()throws Exception{
   RuntimeEnvironment.setFontScale(1.35f);
   ShadowEnvironment.setExternalStorageDirectory(Paths.get("/storage/emulated/0"));
   var ctl=Robolectric.buildActivity(Home.class).setup();
   Home a=ctl.get();View v=a.getWindow().getDecorView();
   shot(a,"narrow-home",640,1136);
   a.diagnosis();sheetShot(a,"narrow-dialog","查看状态");ShadowDialog.getLatestDialog().dismiss();
   assertTrue(a.add(Arrays.asList("/Download/Example.tmp"),false));
   a.edit("/Download/Example.tmp");sheetShot(a,"narrow-edit","编辑规则");ShadowDialog.getLatestDialog().dismiss();
   a.tab(true);a.presets();
   shot(a,"narrow",640,1136);verifyFixed(v);
   View save=seek(v,"保存预设");
   assertTrue(save.getHeight()>=90);
   int[] xy={0,0};save.getLocationInWindow(xy);assertTrue(xy[1]>0&&xy[1]+save.getHeight()<=1136);
   int y=0;
   for(String name:Policy.PRESETS){
      View mark=mark(v,name);mark.getLocationInWindow(xy);assertTrue(xy[0]+mark.getWidth()<=640);
      assertTrue(xy[1]>y);y=xy[1];
   }
   assertTrue(y>1136);assertTrue(find(v,ScrollView.class,null).canScrollVertically(1));
   mark(v,"Music").performClick();
   ScrollView scroll=find(v,ScrollView.class,null);scroll.scrollTo(0,400);int scrollY=scroll.getScrollY();assertTrue(scrollY>0);
   ctl.recreate();a=ctl.get();v=a.getWindow().getDecorView();layout(v,640,1136);
   assertEquals(scrollY,find(v,ScrollView.class,null).getScrollY());assertTrue(mark(v,"Music").isChecked());
   a.onBackPressed();AlertDialog prompt=(AlertDialog)ShadowDialog.getLatestDialog();
   prompt.getButton(DialogInterface.BUTTON_NEGATIVE).performClick();ShadowLooper.idleMainLooper();assertTrue(mark(v,"Music").isChecked());
   seek(v,"保存预设").performClick();assertEquals(Character.valueOf('P'),Source.current(a).items.get("/Music"));
   ctl.pause().stop().destroy();RuntimeEnvironment.setFontScale(1f);
 }
 @Test public void upgradeAndPersistedSelection()throws Exception{
   java.nio.file.Path base=java.nio.file.Files.createTempDirectory("upgrade");
   for(String name:new String[]{"Android/data","backups","baidu","BaiduNetdisk","DCIM","Documents","Download/cache","Fonts","Pictures"})
     java.nio.file.Files.createDirectories(base.resolve(name));
   java.nio.file.Files.writeString(base.resolve("Download/keep.txt"),"file");
   ShadowEnvironment.setExternalStorageDirectory(base);
   String old="1\np/Android\nD/backups\nP/DCIM\nB/Download/cache\nP/Documents\nb/baidu\nP/Pictures";
   Source.prefs(RuntimeEnvironment.getApplication()).edit().putString("snapshot",old).putBoolean("white",false).commit();
   var ctl=Robolectric.buildActivity(Home.class).setup();Home a=ctl.get();View v=a.getWindow().getDecorView();
   Policy policy=Source.current(a);
   assertEquals(Character.valueOf('P'),policy.items.get("/Android"));
   assertEquals(Character.valueOf('P'),policy.items.get("/Android/data"));
   a.startBrowser();awaitList(v,9);
   assertFalse(mark(v,"选择 Android").isEnabled());assertFalse(mark(v,"选择 DCIM").isEnabled());
   assertTrue(mark(v,"选择 backups").isChecked());
   assertEquals("部分选中",mark(v,"选择 Download").getStateDescription());
   mark(v,"选择 BaiduNetdisk").performClick();shot(a,"selection");
   ((View)mark(v,"选择 Download").getParent()).performClick();awaitList(v,2);
   mark(v,"选择 cache").performClick();a.onBackPressed();awaitList(v,9);
   assertEquals("未选中",mark(v,"选择 Download").getStateDescription());
   seek(v,"保存  ·  新增 1  移除 1").performClick();sleep();
   Policy next=Source.current(a);
   assertEquals(Character.valueOf('D'),next.items.get("/backups"));
   assertEquals(Character.valueOf('b'),next.items.get("/baidu"));
   assertEquals(Character.valueOf('B'),next.items.get("/BaiduNetdisk"));
   assertFalse(next.items.containsKey("/Download/cache"));
   assertTrue(java.nio.file.Files.isDirectory(base.resolve("Download/cache")));
   a.tab(true);a.startBrowser();awaitList(v,9);
   assertTrue(mark(v,"选择 Android").isChecked());assertFalse(mark(v,"选择 Android").isEnabled());
   ((View)mark(v,"选择 Android").getParent()).performClick();awaitList(v,1);
   assertTrue(mark(v,"选择 data").isChecked());assertFalse(mark(v,"选择 data").isEnabled());
   ctl.pause().stop().destroy();
 }
 @Test public void launcherCanBeHiddenAndRestoredIndependently()throws Exception{
   ShadowEnvironment.setExternalStorageDirectory(Paths.get("/storage/emulated/0"));
   var ctl=Robolectric.buildActivity(Home.class).setup();
   Home a=ctl.get();View v=a.getWindow().getDecorView();
   android.content.pm.PackageManager pm=a.getPackageManager();
   Intent launcher=new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER).setPackage(Policy.APP);
   Intent module=new Intent(Intent.ACTION_MAIN).addCategory("de.robv.android.xposed.category.MODULE_SETTINGS").setPackage(Policy.APP);
   assertFalse(a.iconHidden());
   assertEquals(1,pm.queryIntentActivities(launcher,0).size());
   assertEquals(Policy.APP+".Home",pm.queryIntentActivities(module,0).get(0).activityInfo.name);
   assertTrue(a.add(Arrays.asList("/Pictures/.gs"),false));
   String rules=Source.current(a).encode();
   for(int i=0;i<3;i++){
     find(v,ImageView.class,"设置").performClick();sleep();
     AlertDialog dialog=(AlertDialog)ShadowDialog.getLatestDialog();
     Switch hide=find(dialog.getWindow().getDecorView(),Switch.class,"隐藏桌面图标");
     assertEquals(i==2,hide.isChecked());hide.performClick();
     dialog.getButton(i==0?DialogInterface.BUTTON_NEGATIVE:DialogInterface.BUTTON_POSITIVE).performClick();sleep();
     boolean hidden=i==1;
     assertEquals(hidden,a.iconHidden());
     assertEquals(hidden?0:1,pm.queryIntentActivities(launcher,0).size());
     assertEquals(Policy.APP+".Home",pm.queryIntentActivities(module,0).get(0).activityInfo.name);
     assertNotNull(pm.resolveContentProvider(Policy.AUTH,0));assertEquals(rules,Source.current(a).encode());
   }
   ctl.pause().stop().destroy();
 }
 @Test public void diagnosticShowsStatusAndNextStep()throws Exception{
   ShadowEnvironment.setExternalStorageDirectory(Paths.get("/storage/emulated/0"));
   var ctl=Robolectric.buildActivity(Home.class).setup();Home a=ctl.get();sleep();
   Client.Status state=new Client.Status();
   state.host="com.android.providers.media.module";state.reason="IllegalStateException";
   state.deleteInfo="未找到 deleteFileForFuse 方法";
   state.last="新建目录  /storage/emulated/0/Pictures/.gs";
   java.lang.reflect.Field field=Home.class.getDeclaredField("state");field.setAccessible(true);field.set(a,state);
   java.lang.reflect.Field policyField=Home.class.getDeclaredField("policy");policyField.setAccessible(true);
   Policy current=(Policy)policyField.get(a);
   policyField.set(a,new Policy(true,current.items));
   assertTrue(a.diagnostics(null).startsWith("正在检查连接"));
   a.drawStatus();assertNotNull(seek(a.getWindow().getDecorView(),"尚未连接"));
   String disconnected=a.diagnostics(state);
   assertTrue(disconnected.contains("在 LSPosed 启用 PathDeny"));
   assertFalse(disconnected.contains(state.host));assertFalse(disconnected.contains(state.reason));
   state.connected=true;state.old=true;
   assertTrue(a.diagnostics(state).startsWith("需要重启手机"));
   state.old=false;
   assertTrue(a.diagnostics(state).startsWith("规则尚未同步"));
   a.drawStatus();assertNotNull(seek(a.getWindow().getDecorView(),"请打开「查看状态」重新检测"));
   state.same=true;state.hooks=15|Entry.MEDIA_PATH|DeletionHooks.MEDIA;state.hits=6;
   assertEquals("规则已同步\n已拦截 6 次。",a.diagnostics(state));
   state.hooks=1|2|8|32|64;
   a.drawStatus();assertNotNull(seek(a.getWindow().getDecorView(),"拦截待验证"));
   assertFalse(a.diagnostics(state).contains(state.deleteInfo));
   state.test=new Client.Verification(5,62,62,false,"deleteFileUnchecked");a.drawStatus();
   assertNotNull(seek(a.getWindow().getDecorView(),"自检通过"));
   assertTrue(a.diagnostics(state).contains("媒体路径的拦截仍未就绪"));
   state.hooks|=DeletionHooks.MEDIA;
   assertEquals("自检通过\n已验证 5 项文件操作。",a.diagnostics(state));
   assertFalse(state.test.reportText().contains("deleteFileUnchecked"));
   state.test=new Client.Verification(5,62,60,false,"");a.drawStatus();
   assertNotNull(seek(a.getWindow().getDecorView(),"部分操作未验证"));
   state.test=new Client.Verification(5,58,62,true,"");a.drawStatus();
   assertNotNull(seek(a.getWindow().getDecorView(),"文件删除未拦住"));
   policyField.set(a,new Policy(false,current.items));
   Source.prefs(a).edit().putString("snapshot",new Policy(false,current.items).encode()).commit();
   a.drawStatus();assertNotNull(seek(a.getWindow().getDecorView(),"拦截已暂停"));
   a.diagnosis();AlertDialog dialog=(AlertDialog)ShadowDialog.getLatestDialog();
   Button refresh=dialog.getButton(DialogInterface.BUTTON_POSITIVE);refresh.performClick();
   assertTrue(dialog.isShowing());assertNotNull(seek(dialog.getWindow().getDecorView(),"正在重新检测"));
   for(int i=0;i<10&&!refresh.isEnabled();i++)sleep();
   assertTrue(refresh.isEnabled());assertNotNull(seek(dialog.getWindow().getDecorView(),"拦截已暂停"));
   ctl.pause().stop().destroy();
 }
}
