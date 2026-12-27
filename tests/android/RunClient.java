package io.github.nirlvy.pathdeny;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.database.Cursor;
import android.net.Uri;
import android.os.Bundle;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowEnvironment;

import java.nio.file.*;
import java.util.*;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=35,shadows={RunUi.TemporaryUser.class})
public class RunClient {
    /** Replies to the real client IPC without providing an actual FUSE implementation. */
    public static class Media extends ContentProvider {
        final List<String> calls=new ArrayList<>();
        int version=Policy.RULES_VERSION;
        String config;
        boolean failBegin;
        @Override public Bundle call(String method,String action,Bundle args){
            assertEquals(Policy.METHOD,method);
            calls.add(action);
            if(action.equals("sync"))config=args.getString("config");
            if(action.equals("begin")&&failBegin)return null;
            Bundle reply=new Bundle();
            reply.putInt("protocol",1);
            reply.putInt("rulesVersion",version);
            reply.putLong("session",5);
            reply.putString("config",config);
            return reply;
        }
        @Override public boolean onCreate(){return true;}
        @Override public String getType(Uri uri){return null;}
        @Override public Cursor query(Uri u,String[] p,String s,String[] a,String o){return null;}
        @Override public int delete(Uri u,String s,String[] a){throw new AssertionError();}
        @Override public int update(Uri u,ContentValues v,String s,String[] a){throw new AssertionError();}
        @Override public Uri insert(Uri u,ContentValues v){throw new AssertionError();}
    }

    private Path dir,keep;
    private Client client;
    private Media media;

    @Before public void setup()throws Exception {
        Path root=Files.createTempDirectory("probe");
        dir=Files.createDirectory(root.resolve("Download"));
        keep=Files.writeString(dir.resolve("PathDeny-user-file"),"untouched");
        ShadowEnvironment.setExternalStorageDirectory(root);
        media=Robolectric.setupContentProvider(Media.class,"media");
        client=new Client(RuntimeEnvironment.getApplication());
    }
    private void unchanged()throws Exception {
        try(var children=Files.list(dir)){assertEquals(List.of(keep),children.toList());}
        assertEquals("untouched",Files.readString(keep));
    }
    @Test public void oldModuleNeverReceivesNewConfiguration()throws Exception {
        media.version=Policy.RULES_VERSION-1;
        Client.Status status=client.sync(Policy.parse("1\nG/Download/.*"));
        assertTrue(status.old);
        assertFalse(status.canTest());
        assertEquals(List.of("ping"),media.calls);
        unchanged();
    }
    @Test public void brokenSnapshotDoesNotDisableLiveRules()throws Exception {
        Source.prefs(RuntimeEnvironment.getApplication()).edit().putString("snapshot","invalid").commit();
        var ctl=Robolectric.buildActivity(Home.class).setup();
        try{
            RunUi ui=new RunUi();
            var decor=ctl.get().getWindow().getDecorView();
            for(int i=0;i<20&&ui.seek(decor,"本地规则读取失败")==null;i++)RunUi.sleep();
            assertNotNull(ui.seek(decor,"本地规则读取失败"));
            assertTrue(media.calls.isEmpty());
        }finally{ctl.pause().stop().destroy();}
    }
    @Test public void conflictStopsBeforeAnyCreation()throws Exception {
        try(WatchService watcher=FileSystems.getDefault().newWatchService()){
            dir.register(watcher,StandardWatchEventKinds.ENTRY_CREATE);
            for(String rule:List.of("D/Download","G/Download/*","G/download/pathdeny-*","T/DOWNLOAD")){
                media.calls.clear();
                String result=client.check(Policy.parse("1\n"+rule));
                assertTrue(result,result.contains("拦截自检"+(rule.startsWith("T")?"清理":"准备")));
                assertEquals(List.of("ping","sync"),media.calls);
                unchanged();
            }
            assertNull(watcher.poll(100,java.util.concurrent.TimeUnit.MILLISECONDS));
        }
    }
    @Test public void interruptedOrIneffectiveProbeLeavesNoFiles()throws Exception {
        Policy rules=Policy.parse("1\nG/Download/.*");
        media.failBegin=true;
        assertTrue(client.check(rules).contains("自检已中断"));
        assertEquals(List.of("ping","sync","begin","finish"),media.calls);
        unchanged();
        media.failBegin=false;
        media.calls.clear();
        String report=client.check(rules);
        assertTrue(report,report.contains("0 / 5 项通过"));
        assertEquals(List.of("ping","sync","begin","finish"),media.calls);
        unchanged();
    }
}
