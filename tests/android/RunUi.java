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
   a.manual();sheetShot(a,"manual","添加禁止创建路径");ShadowDialog.getLatestDialog().dismiss();
   a.diagnosis();sheetShot(a,"diagnostics","接入与诊断");ShadowDialog.getLatestDialog().dismiss();
   ctl.pause().stop().destroy();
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
   mark(v,"Music").performClick();a.onBackPressed();
   assertFalse(Source.current(a).items.containsKey("/Music"));
   a.manual();sleep();assertNotNull(ShadowDialog.getLatestDialog());ShadowDialog.getLatestDialog().dismiss();
   a.edit("/DCIM");sleep();ShadowDialog.getLatestDialog().dismiss();
   a.diagnosis();sleep();ShadowDialog.getLatestDialog().dismiss();
   a.startBrowser();sleep();assertNotNull(seek(v,"选择防删路径"));
   a.onBackPressed();sleep();assertNotNull(seek(v,"安卓目录预设"));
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
 void layout(View v,int w,int h){
   v.measure(View.MeasureSpec.makeMeasureSpec(w,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(h,View.MeasureSpec.EXACTLY));
   v.layout(0,0,w,h);
 }
 void awaitList(View v,int count)throws Exception{
   ListView l=find(v,ListView.class,null);
   for(int i=0;i<30&&l.getCount()!=count;i++){Thread.sleep(60);ShadowLooper.idleMainLooper();}
   assertEquals(count,l.getCount());sleep();layout(v,720,1504);
 }
 @Test public void pickerRetainsPositionAndDraft()throws Exception{
   java.nio.file.Path base=java.nio.file.Files.createTempDirectory("chooser");
   for(int i=0;i<72;i++)java.nio.file.Files.createDirectory(base.resolve("Folder-"+(100+i)));
   java.nio.file.Files.createDirectories(base.resolve("Folder-136/Cache"));
   java.nio.file.Files.createFile(base.resolve("Folder-136/Cache/info.txt"));
   ShadowEnvironment.setExternalStorageDirectory(base);
   var ctl=Robolectric.buildActivity(Home.class).setup();
   Home a=ctl.get();View v=a.getWindow().getDecorView();
   assertTrue(a.add(Arrays.asList("/Folder-135","/Folder-134/sub","/Missing"),false));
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
   mark(v,"选择 info.txt").performClick();a.onBackPressed();awaitList(v,1);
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
   assertTrue(updated.items.containsKey("/Missing"));assertTrue(updated.items.containsKey("/Folder-134/sub"));
   assertTrue(java.nio.file.Files.isDirectory(base.resolve("Folder-135")));
   a.startBrowser();awaitList(v,72);mark(v,"选择 Folder-100").performClick();seek(v,"取消").performClick();
   assertEquals(updated.encode(),Source.current(a).encode());
   ctl.pause().stop().destroy();
 }
 @Test public void cleanupPreviewCanBeCancelled()throws Exception{
   java.nio.file.Path base=java.nio.file.Files.createTempDirectory("preview");
   java.nio.file.Files.createDirectories(base.resolve("Cache/a"));
   java.nio.file.Files.writeString(base.resolve("Cache/a/test.tmp"),"hello");
   java.nio.file.Files.createFile(base.resolve("catalog.db"));
   ShadowEnvironment.setExternalStorageDirectory(base);
   var ctl=Robolectric.buildActivity(Home.class).setup();Home a=ctl.get();View v=a.getWindow().getDecorView();
   assertTrue(a.add(Arrays.asList("/Cache","/catalog.db","/Other","/Documents"),false));
   a.tab(true);assertTrue(a.add(Arrays.asList("/Documents/keep.txt"),false));a.tab(false);
   a.showCleanup();sleep();sleep();layout(v,720,1504);
   assertFalse(mark(v,"/Other").isEnabled());assertFalse(mark(v,"/Documents").isEnabled());
   assertFalse(mark(v,"/Cache").isChecked());assertFalse(mark(v,"/catalog.db").isChecked());
   mark(v,"/Cache").performClick();shot(a,"cleanup");
   seek(v,"预览待删内容").performClick();sleep();sleep();
   AlertDialog d=(AlertDialog)ShadowDialog.getLatestDialog();assertTrue(d.isShowing());
   assertEquals("永久删除",d.getButton(DialogInterface.BUTTON_POSITIVE).getText().toString());
   sheetShot(a,"confirmation","确认永久删除");
   assertEquals(3,find(d.getWindow().getDecorView(),ListView.class,null).getCount());
   d.getButton(DialogInterface.BUTTON_NEGATIVE).performClick();sleep();
   assertTrue(java.nio.file.Files.exists(base.resolve("Cache/a/test.tmp")));
   assertTrue(Source.current(a).items.containsKey("/Cache"));
   a.onBackPressed();assertNotNull(seek(v,"清理已有内容"));ctl.pause().stop().destroy();
 }
 @Test @Config(sdk=35,qualifiers="zh-rCN-w320dp-h568dp-xhdpi")
 public void narrowPresets()throws Exception{
   RuntimeEnvironment.setFontScale(1.35f);
   ShadowEnvironment.setExternalStorageDirectory(Paths.get("/storage/emulated/0"));
   var ctl=Robolectric.buildActivity(Home.class).setup();
   Home a=ctl.get();View v=a.getWindow().getDecorView();
   shot(a,"narrow-home",640,1136);
   a.diagnosis();sheetShot(a,"narrow-dialog","接入与诊断");ShadowDialog.getLatestDialog().dismiss();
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
 @Test public void diagnosticSeparatesPrimaryAndBackup()throws Exception{
   ShadowEnvironment.setExternalStorageDirectory(Paths.get("/storage/emulated/0"));
   var ctl=Robolectric.buildActivity(Home.class).setup();Home a=ctl.get();sleep();
   Client.Status state=new Client.Status();
   state.hooks=1|2|8|16|32|64;state.connected=state.same=true;
   state.host="com.android.providers.media.module";state.deleteInfo="未找到 deleteFileForFuse 方法";
   state.last="新建目录  /storage/emulated/0/Pictures/.gs";
   String diagnostic=a.diagnostics(state);
   assertTrue(diagnostic.contains("未接入　删除文件（主入口）"));
   assertTrue(diagnostic.contains("备用入口　直接删除"));assertTrue(diagnostic.contains("尚未验证"));
   java.lang.reflect.Field field=Home.class.getDeclaredField("state");field.setAccessible(true);field.set(a,state);
   a.drawStatus();assertNotNull(seek(a.getWindow().getDecorView(),"文件防删待验证"));
   state.test=new Client.Verification(5,62,62,false,"deleteFileUnchecked");a.drawStatus();
   assertTrue(a.diagnostics(state).contains("通过  ·  deleteFileUnchecked"));
   assertNotNull(seek(a.getWindow().getDecorView(),"文件防删自检通过"));
   state.test=new Client.Verification(5,58,62,true,"");a.drawStatus();
   assertNotNull(seek(a.getWindow().getDecorView(),"文件防删未拦住"));
   ctl.pause().stop().destroy();
 }
}
