package app.aeri.video;

import android.os.Looper;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.Config;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=35,qualifiers="w1024dp-h768dp-land")
public class LaunchTest {
    @Test public void shortsPagination(){
        assertFalse(ShortsFeedKt.nearShortsEnd(0,0));
        assertFalse(ShortsFeedKt.nearShortsEnd(5,10));
        assertTrue(ShortsFeedKt.nearShortsEnd(6,10));
        assertTrue(ShortsFeedKt.nearShortsEnd(0,1));
        assertFalse(ShortsFeedKt.nearShortsEnd(10,10));
    }
    @Test public void automaticUpdateOffers() {
        try(var controller=Robolectric.buildActivity(MainActivity.class).create()){
            int[] calls={0};
            var updates=new AppUpdates(controller.get(), continuation -> {
                int attempt=++calls[0];
                if(attempt==3)return null;
                if(attempt==4)throw new IllegalStateException("offline");
                return new Update("0.6.5","https://example.org/test",1234,"a".repeat(64));
            });
            updates.checkOnOpen();
            assertTrue(updates.getPromptVisible());
            updates.dismissPrompt();
            assertFalse(updates.getPromptVisible());
            assertNotNull(updates.getCandidate());
            updates.checkOnOpen();
            assertEquals(2,calls[0]);
            assertTrue(updates.getPromptVisible());
            assertFalse(updates.getInstalling());
            updates.checkOnOpen();
            assertFalse(updates.getPromptVisible());
            assertNull(updates.getCandidate());
            updates.checkOnOpen();
            assertFalse(updates.getPromptVisible());
            assertFalse(updates.getBusy());
            updates.runUpdate(false);
            assertNotNull(updates.getCandidate());
            assertFalse(updates.getPromptVisible());
        }
    }
    @Test public void updateSelection()throws Exception{
        var releases=new org.json.JSONArray();
        for(String version:new String[]{"0.6.10","0.6.9","0.7.0"}){
            String tag="v"+version+"-beta", name="BLWYT-"+version+"-arm64.apk";
            var asset=new org.json.JSONObject().put("name",name).put("size",1234)
                .put("browser_download_url","https://github.com/Blue-06-error/BLWYT/releases/download/"+tag+"/"+name)
                .put("digest","sha256:"+"a".repeat(64));
            releases.put(new org.json.JSONObject().put("tag_name",tag).put("draft",version.equals("0.7.0"))
                .put("assets",new org.json.JSONArray().put(asset)));
        }
        assertEquals("0.6.10",AppUpdatesKt.newestRelease(releases,"0.6.3").getVersion());
        assertNull(AppUpdatesKt.newestRelease(releases,"0.6.10"));
        releases.getJSONObject(0).getJSONArray("assets").getJSONObject(0).put("browser_download_url","https://example.org/bad.apk");
        assertNull(AppUpdatesKt.newestRelease(releases,"0.6.9"));
    }
    @Test public void recommendationPublishers()throws Exception {
        for(String name:new String[]{"NASA","BBC Earth","BBC Radio 1","BBC News हिन्दी","BBCArabic","CBeebies","The Story | BBC"}){
            assertFalse(ApiKt.allowedSuggestion(new org.json.JSONObject().put("author",name)));
        }
        assertFalse(ApiKt.allowedSuggestion(new org.json.JSONObject().put("channel","UCwmZiChSryoWQCZMIQezgTg")));
        assertTrue(ApiKt.allowedSuggestion(new org.json.JSONObject().put("author","Other channel").put("title","NASA research on BBC")));
    }
    @Test public void originalBeforeDub(){
        var original=org.schabi.newpipe.extractor.stream.AudioTrackType.ORIGINAL;
        var dubbed=org.schabi.newpipe.extractor.stream.AudioTrackType.DUBBED;
        for(String lang:new String[]{"en","hi"}){
            assertTrue(Tube.audioRank(original,lang,"")>Tube.audioRank(dubbed,"ar",""));
            assertTrue(Tube.audioRank(original,lang,"")>Tube.audioRank(dubbed,"bn",""));
        }
        assertTrue(Tube.audioRank(dubbed,"hi","hi")>Tube.audioRank(original,"en","hi"));
    }
    @Test public void refreshPrioritizesUnseenAndNewItems() throws Exception {
        var feed=new FeedRotation();
        var original=new java.util.ArrayList<org.json.JSONObject>();
        for(int i=0;i<18;i++)original.add(new org.json.JSONObject().put("id","video"+i));
        var second=feed.order(original,original);
        assertEquals("video6",second.get(0).getString("id"));
        var third=feed.order(second,original);
        assertEquals("video12",third.get(0).getString("id"));
        original.add(new org.json.JSONObject().put("id","fresh"));
        original.add(original.get(0));
        var next=feed.order(third,original);
        assertEquals("fresh",next.get(0).getString("id"));
        assertEquals(19,next.size());
    }
    @Test public void createAndRender() throws Exception {
        org.robolectric.shadows.ShadowChoreographer.setPaused(true);
        org.robolectric.shadows.ShadowChoreographer.setFrameDelay(java.time.Duration.ofMillis(16));
        try (var controller=Robolectric.buildActivity(MainActivity.class).setup()) {
            MainActivity activity=controller.get();
            Shadows.shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(250));
            assertTrue(activity.getWindow().getDecorView().isShown());
            assertFalse(activity.isFinishing());
            var field=MainActivity.class.getDeclaredField("s");
            field.setAccessible(true);
            Studio studio=(Studio)field.get(activity);
            var playback=studio.getSound();
            assertFalse(MainActivityKt.canFloat(studio));
            playback.setItem(new org.json.JSONObject().put("kind","video").put("id","example"));
            playback.setPlaying(true);
            assertFalse(MainActivityKt.canFloat(studio));
            playback.onVideoSizeChanged(new androidx.media3.common.VideoSize(1920,1080));
            assertTrue(MainActivityKt.canFloat(studio));
            playback.setAudioOnly(true);
            assertFalse(MainActivityKt.canFloat(studio));
            playback.setAudioOnly(false);
            studio.setAutoPip(false);
            assertFalse(MainActivityKt.canFloat(studio));
            studio.setAutoPip(true);
            playback.setPlaying(false);
            assertFalse(MainActivityKt.canFloat(studio));
            playback.setItem(null);
            playback.onVideoSizeChanged(androidx.media3.common.VideoSize.UNKNOWN);
            assertEquals(1024,activity.getResources().getConfiguration().screenWidthDp);
            String diagnostic=PlaybackKt.diagnose("Stream lookup",new java.net.UnknownHostException("private-url"));
            assertTrue(diagnostic.contains("DNS"));
            assertFalse(diagnostic.contains("private-url"));
            assertTrue(PlaybackKt.needsSafePlayer(androidx.media3.common.PlaybackException.ERROR_CODE_FAILED_RUNTIME_CHECK));
            assertFalse(PlaybackKt.needsSafePlayer(androidx.media3.common.PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS));
            var failure=new IllegalArgumentException("private-url");
            failure.setStackTrace(new StackTraceElement[]{new StackTraceElement("android.media.MediaCodec","setOutputSurface","MediaCodec.java",123)});
            String detail=PlaybackKt.diagnose("Video stream",failure);
            assertTrue(detail.contains("MediaCodec.setOutputSurface"));
            assertFalse(detail.contains("private-url"));
            Accounts accounts=studio.getAccounts();
            assertEquals(1,MainActivityKt.videoColumns(599,"curated"));
            assertEquals(2,MainActivityKt.videoColumns(600,"uploads"));
            assertEquals(3,MainActivityKt.videoColumns(1024,"search"));
            assertEquals(1,MainActivityKt.videoColumns(1024,"comments"));
            assertEquals("curated",studio.homeRoute().getString("mode"));
            assertEquals(BuildConfig.WEB_CLIENT_ID,accounts.getWebId());
            assertFalse(accounts.getCanEdit());
            accounts.setActive("sample@example.invalid");
            assertEquals("uploads",studio.homeRoute().getString("mode"));
            assertTrue(studio.homeRoute().getBoolean("google"));
            studio.setRecommend(true);
            assertEquals("picks",studio.homeRoute().getString("mode"));
            studio.setPrivateMode(true);
            assertEquals("uploads",studio.homeRoute().getString("mode"));
            studio.setPrivateMode(false);
            studio.setRecommend(false);
            assertEquals(BuildConfig.YOUTUBE_WRITES,accounts.getCanEdit());
            accounts.setActive("");
            assertTrue(accounts.getActive().isEmpty());
            assertThrows(IllegalStateException.class,()->accounts.configure("invalid"));
            accounts.configure("123456-test.apps.googleusercontent.com");
            assertEquals("123456-test.apps.googleusercontent.com",accounts.getWebId());
            assertTrue(accounts.getActive().isEmpty());
            studio.getApi().getPrefs().edit().remove("webId").apply();
            var songs=new java.util.ArrayList<org.json.JSONObject>();
            for(String artist:new String[]{"A","A","A","B","B","C"}){
                songs.add(new org.json.JSONObject().put("author",artist).put("id","v"+songs.size()));
            }
            var shuffled=ShuffleKt.spreadArtists(songs);
            assertEquals(songs.size(),new java.util.HashSet<>(shuffled).size());
            for(int index=1;index<shuffled.size();index++){
                assertNotEquals(shuffled.get(index-1).getString("author"),shuffled.get(index).getString("author"));
            }
            for(String route:new String[]{"settings","themes","account","library","find"}){
                studio.go(route,new kotlin.Pair[0],true);
                Shadows.shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(100));
                assertEquals(route,studio.getMode());
                if(route.equals("themes")){
                    for(var preset:ThemesKt.getPresets()){
                        studio.getLook().setId(preset.getFirst());
                        Shadows.shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(50));
                        assertEquals(preset.getFirst(),studio.getLook().preset().getString("id"));
                    }
                }
            }
            studio.setDialog("Playback");
            Shadows.shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(150));
            studio.getSound().setQueue(shuffled);
            studio.setDialog("Queue");
            Shadows.shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(150));
            studio.setDialog("");
            var previous=studio.getSound().getPlayer();
            studio.getSound().switchToSafePlayer();
            var safe=studio.getSound().getPlayer();
            assertNotSame(previous,safe);
            studio.getSound().switchToSafePlayer();
            assertSame(safe,studio.getSound().getPlayer());
            assertEquals(720,safe.getTrackSelectionParameters().maxVideoHeight);
            var view=(androidx.media3.ui.PlayerView)activity.getLayoutInflater().inflate(R.layout.compat_player,null);
            assertTrue(view.getVideoSurfaceView() instanceof android.view.TextureView);
            view.setPlayer(safe);
            view.setPlayer(null);
            var shortItem=new org.json.JSONObject().put("kind","short").put("id","clip-one");
            playback.setItem(shortItem);
            playback.setPosition(4200L);
            studio.setPlayer(false);
            studio.setRoute(new org.json.JSONObject().put("mode","shorts"));
            studio.setRows(java.util.List.of(shortItem,new org.json.JSONObject().put("kind","short").put("id","clip-two")));
            Shadows.shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(200));
            studio.setRoute(new org.json.JSONObject().put("mode","library"));
            Shadows.shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(200));
            assertSame(safe,playback.getPlayer());
            assertEquals(4200L,playback.getPosition());
            assertSame(shortItem,playback.getItem());
            playback.setItem(null);
            assertTrue(NativeCore.request(activity.getFilesDir().getAbsolutePath(),"{\"op\":\"db\",\"action\":\"lists\"}","").contains("names"));
        }
    }
}
