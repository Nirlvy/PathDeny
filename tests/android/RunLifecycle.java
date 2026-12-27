package io.github.nirlvy.pathdeny;

import android.app.AlertDialog;
import android.content.DialogInterface;
import android.content.SharedPreferences;
import android.widget.Switch;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowEnvironment;
import org.robolectric.shadows.ShadowLooper;
import org.robolectric.shadows.ShadowToast;

import java.nio.file.*;
import java.lang.reflect.Proxy;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=35,qualifiers="zh-rCN-w360dp-h752dp-xhdpi",shadows={RunUi.TemporaryUser.class})
public class RunLifecycle {
    private static void awaitResult(String fragment)throws Exception {
        for(int i=0;i<250;i++){
            ShadowLooper.idleMainLooper();
            String result=ShadowToast.getTextOfLatestToast();
            if(result!=null&&result.contains(fragment))return;
            Thread.sleep(60);
        }
        fail("Missing "+fragment+" in result: "+ShadowToast.getTextOfLatestToast());
    }

    @Test public void confirmedCleanupSurvivesRecreation()throws Exception {
        Path base=Files.createTempDirectory("lifecycle");
        Path dir=Files.createDirectory(base.resolve("Batch"));
        Path keep=Files.createFile(base.resolve("keep"));
        int count=1000;
        for(int i=0;i<count;i++)Files.createFile(dir.resolve("tmp"+i));
        ShadowEnvironment.setExternalStorageDirectory(base);
        var ctl=Robolectric.buildActivity(Home.class).setup();
        try(WatchService observer=FileSystems.getDefault().newWatchService()){
            Home a=ctl.get();
            assertTrue(a.add(List.of("/Batch"),false));
            RunUi ui=new RunUi();
            ui.seek(a.getWindow().getDecorView(),"清理全部匹配项").performClick();
            AlertDialog confirmation=ui.awaitCleanup();
            dir.register(observer,StandardWatchEventKinds.ENTRY_DELETE);
            confirmation.getButton(DialogInterface.BUTTON_POSITIVE).performClick();
            ShadowLooper.idleMainLooper();
            assertNotNull(observer.poll(20,TimeUnit.SECONDS));
            ctl.recreate();
            awaitResult("已删除 "+(count+1)+" 项");
            assertTrue(Files.notExists(dir));
            assertTrue(Files.exists(keep));
            assertTrue(Source.current(ctl.get()).items.containsKey("/Batch"));
            assertFalse(Source.prefs(ctl.get()).contains("cleanup-report"));
        }finally{ctl.pause().stop().destroy();}
    }

    @Test public void stalePreviewAndUncertainReportNeverRepeatDeletion()throws Exception {
        Path base=Files.createTempDirectory("stale");
        Path keep=Files.createFile(base.resolve("keep"));
        ShadowEnvironment.setExternalStorageDirectory(base);
        var ctl=Robolectric.buildActivity(Home.class).setup();
        try{
            Home a=ctl.get();
            assertTrue(a.add(List.of("/keep"),false));
            Cleanup plan=Cleanup.scanAll(base,Source.current(a));
            Source.prefs(a).edit().putString("snapshot","1").commit();
            CleanupJob.start(a,plan);
            awaitResult("规则已更改");
            assertTrue(Files.exists(keep));
            Source.prefs(a).edit().putString("snapshot","1\nB/keep")
                .putString("cleanup-report","上次清理未能返回结果，请重新预览剩余内容。").commit();
            ctl.recreate();
            awaitResult("请重新预览剩余内容");
            assertFalse(Source.prefs(ctl.get()).contains("cleanup-report"));
            assertTrue(Files.exists(keep));
        }finally{ctl.pause().stop().destroy();}
    }

    @Test public void finishedCleanupWaitsForAVisibleWindow()throws Exception {
        Path base=Files.createTempDirectory("detached");
        Path target=Files.createFile(base.resolve("target"));
        ShadowEnvironment.setExternalStorageDirectory(base);
        var ctl=Robolectric.buildActivity(Home.class).setup();
        try{
            Home a=ctl.get();
            assertTrue(a.add(List.of("/target"),false));
            Cleanup plan=Cleanup.scanAll(base,Source.current(a));
            ctl.pause();
            CleanupJob.start(a,plan);
            for(int i=0;i<200&&!Source.prefs(a).getString("cleanup-report","").contains("已删除 1 项");i++){
                Thread.sleep(25);ShadowLooper.idleMainLooper();
            }
            assertTrue(Files.notExists(target));
            ShadowLooper.idleMainLooper();
            assertTrue(Source.prefs(a).getString("cleanup-report","").contains("已删除 1 项"));
            ctl.resume();
            awaitResult("已删除 1 项");
            assertFalse(Source.prefs(a).contains("cleanup-report"));
        }finally{ctl.pause().stop().destroy();}
    }

    @Test public void toggleBurstRetainsOnlyTheFinalChoiceAcrossRotation()throws Exception {
        ShadowEnvironment.setExternalStorageDirectory(Files.createTempDirectory("switches"));
        var ctl=Robolectric.buildActivity(Home.class).setup();
        try{
            Home a=ctl.get();
            assertTrue(a.add(List.of("/sample"),false));
            RunUi ui=new RunUi();
            Switch toggle=ui.find(a.getWindow().getDecorView(),Switch.class,"/sample");
            for(int i=0;i<11;i++){
                toggle.performClick();
                assertSame(toggle,ui.find(a.getWindow().getDecorView(),Switch.class,"/sample"));
                assertEquals(i%2!=0,toggle.isChecked());
            }
            ctl.recreate();
            Switch restored=ui.find(ctl.get().getWindow().getDecorView(),Switch.class,"/sample");
            assertFalse(restored.isChecked());
            assertEquals("1\nb/sample",Source.confirmed(ctl.get()).encode());
        }finally{ctl.pause().stop().destroy();}
    }

    @Test public void failedBackgroundWriteRollsBackBeforeCleanup()throws Exception {
        Path base=Files.createTempDirectory("rollback");
        Path keep=Files.createFile(base.resolve("keep"));
        ShadowEnvironment.setExternalStorageDirectory(base);
        var ctl=Robolectric.buildActivity(Home.class).setup();
        CountDownLatch release=new CountDownLatch(1),started=new CountDownLatch(1);
        try{
            Home a=ctl.get();
            SharedPreferences prefs=Source.prefs(a);
            AtomicBoolean first=new AtomicBoolean(true);
            Thread ui=Thread.currentThread();
            ClassLoader loader=getClass().getClassLoader();
            SharedPreferences failing=(SharedPreferences)Proxy.newProxyInstance(loader,
                new Class<?>[]{SharedPreferences.class},(proxy,method,args)->{
                    if(!method.getName().equals("edit"))return method.invoke(prefs,args);
                    SharedPreferences.Editor delegate=prefs.edit();
                    return Proxy.newProxyInstance(loader,new Class<?>[]{SharedPreferences.Editor.class},(editor,op,values)->{
                        Object result=op.invoke(delegate,values);
                        if(op.getName().equals("commit")&&first.getAndSet(false)){
                            assertNotSame(ui,Thread.currentThread());
                            started.countDown();
                            assertTrue(release.await(10,TimeUnit.SECONDS));
                            return false;
                        }
                        return result==delegate?editor:result;
                    });
                });
            var save=Source.save(failing,Policy.parse("1\nB/keep"));
            assertTrue(started.await(5,TimeUnit.SECONDS));
            assertFalse(save.isDone());
            Cleanup preview=Cleanup.scanAll(base,Source.current(a));
            assertEquals(1,preview.entries.size());
            CleanupJob.start(a,preview);
            for(int i=0;i<100&&!prefs.contains("cleanup-report");i++)Thread.sleep(10);
            assertTrue(prefs.contains("cleanup-report"));
            assertTrue(Files.exists(keep));
            release.countDown();
            assertFalse(save.get(5,TimeUnit.SECONDS));
            awaitResult("规则已更改");
            assertTrue(Files.exists(keep));
            assertEquals("1",Source.confirmed(a).encode());
        }finally{release.countDown();ctl.pause().stop().destroy();}
    }
}
