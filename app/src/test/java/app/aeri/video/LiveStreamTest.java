package app.aeri.video;

import android.net.Uri;
import androidx.media3.datasource.*;
import androidx.media3.exoplayer.hls.playlist.*;
import androidx.media3.exoplayer.dash.DashUtil;
import androidx.media3.common.*;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

/** Opt-in network smoke test. Never log media URLs, headers or response bodies. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk=35)
public class LiveStreamTest {
    @Test public void manualResolutionAndCompatibility(){
        var movie=new Tube.Movie();
        for(int h:new int[]{2160,1080,720,480,360}){
            String url="https://example.invalid/"+h;
            movie.add(url,"video/mp4");
            movie.heights.put(url,h);
            movie.audio.put(url,"https://example.invalid/hi");
        }
        var all=VideoSourcesKt.videoSources(movie);
        Assert.assertEquals(1080,VideoSourcesKt.forQuality(all,0,false).get(0).getHeight());
        for(int h:new int[]{2160,1080,720,480,360}){
            var selected=VideoSourcesKt.forQuality(all,h,false).get(0);
            Assert.assertEquals(h,selected.getHeight());
            Assert.assertEquals("https://example.invalid/hi",selected.getAudio());
        }
        var safe=VideoSourcesKt.forQuality(all,2160,true);
        Assert.assertEquals(720,safe.get(0).getHeight());
        for(var s:safe)Assert.assertTrue(s.getHeight()<=720);
    }
    @Test public void originalAfterDubs()throws Exception{
        Assume.assumeTrue("1".equals(System.getenv("AERI_LIVE_TEST")));
        var english=Tube.resolve("565uU9YEP18");
        Assert.assertEquals("en",english.originalLanguage);
        Assert.assertTrue(english.original);
        Assert.assertEquals("en",english.language);
        var dub=english.withLanguage("ja");
        Assert.assertNotNull(dub);
        Assert.assertEquals("ja",dub.language);
        Assert.assertEquals(english.heights,dub.heights);
        Assert.assertFalse(dub.original);
        Assert.assertFalse(english.audio.equals(dub.audio));
        var back=dub.withLanguage(dub.originalLanguage);
        Assert.assertTrue(back.original);
        Assert.assertTrue(english.audio.equals(back.audio));
        for(var movie:new Tube.Movie[]{english,dub,back}){
            var source=VideoSourcesKt.videoSources(movie).get(0);
            Assert.assertNotNull(source.getAudio());
            Assert.assertTrue(source.getAudio().equals(movie.audio.get(source.getUrl())));
        }
    }
    @Test public void originalHindiAfterDub()throws Exception{
        Assume.assumeTrue("1".equals(System.getenv("AERI_LIVE_TEST")));
        var hindi=Tube.resolve("3qDnfdsjG70");
        Assert.assertEquals("hi",hindi.originalLanguage);
        Assert.assertTrue(hindi.original);
        var english=hindi.withLanguage("en");
        Assert.assertFalse(english.original);
        Assert.assertTrue(hindi.audio.equals(english.withLanguage("hi").audio));
    }
    @Test public void multilingualAudio()throws Exception{
        Assume.assumeTrue("1".equals(System.getenv("AERI_LIVE_TEST")));
        var original=Tube.resolve("0e3GPea1Tyg");
        Assert.assertTrue(original.original);
        Assert.assertEquals("en",original.language);
        Assert.assertTrue(original.availableLanguages.contains("hi"));
        var hindi=Tube.resolve("0e3GPea1Tyg","hi");
        Assert.assertEquals("hi",hindi.language);
        Assert.assertFalse(hindi.audio.isEmpty());
    }
    @Test public void brokenDashFallsBackAndLiveKeepsPlaylist(){
        var movie=new Tube.Movie();
        movie.add("https://example.invalid/live.m3u8",MimeTypes.APPLICATION_M3U8);
        movie.add("https://example.invalid/video",MimeTypes.VIDEO_MP4);
        movie.audio.put(movie.urls.get(1),"https://example.invalid/audio");
        movie.manifests.put(movie.urls.get(1),"<MPD/>");
        var options=VideoSourcesKt.videoSources(movie);
        Assert.assertEquals(2,options.size());
        Assert.assertEquals("MP4 pair",options.get(1).getLabel());
        movie.live=true;
        Assert.assertEquals("HLS",VideoSourcesKt.videoSources(movie).get(0).getLabel());
    }

    @Test public void publicDashPair(){
        Assume.assumeTrue("1".equals(System.getenv("AERI_LIVE_TEST")));
        String stage="extract";
        try{
            var movie=Tube.resolve("aqz-KE-bpKQ");
            stage="parse "+movie.manifests.size()+" manifests";
            var choices=VideoSourcesKt.videoSources(movie);
            var levels=new java.util.TreeSet<Integer>();
            for(var choice:choices)if(choice.getAudio()!=null)levels.add(choice.getHeight());
            System.out.println("Paired video heights "+levels);
            Assert.assertTrue("Expected HD stream above 720p",levels.contains(1080));
            Assert.assertTrue("Expected smaller resolution",levels.first()<720);
            Assert.assertEquals(1080,VideoSourcesKt.forQuality(choices,1080,false).get(0).getHeight());
            var pair=choices.get(0);
            Assert.assertEquals("DASH pair",pair.getLabel());
            stage="merge";
            var source=pair.build(RuntimeEnvironment.getApplication(),
                new MediaItem.Builder().setMediaId("sample").build(),true);
            Assert.assertTrue(source instanceof androidx.media3.exoplayer.source.MergingMediaSource);
            for(int type:new int[]{C.TRACK_TYPE_VIDEO,C.TRACK_TYPE_AUDIO}){
                var manifest=type==C.TRACK_TYPE_VIDEO?pair.getPicture():pair.getSound();
                var set=manifest.getPeriod(0).adaptationSets.get(0);
                Assert.assertEquals(type,set.type);
                var rep=set.representations.get(0);
                stage="track "+type+" init";
                var http=new DefaultHttpDataSource.Factory().createDataSource();
                Assert.assertNotNull(DashUtil.loadSampleFormat(http,type,rep));
                stage="track "+type+" index";
                var index=DashUtil.loadChunkIndex(http,type,rep);
                Assert.assertTrue(index!=null&&index.length>0);
                System.out.println("DASH track "+type+" chunks "+index.length);
            }
            stage="prepare merged source";
            var player=new androidx.media3.exoplayer.ExoPlayer.Builder(RuntimeEnvironment.getApplication()).build();
            try{
                player.setMediaSource(source);
                player.prepare();
                var main=org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper());
                for(int i=0;i<300;i++){
                    main.idleFor(java.time.Duration.ofMillis(20));
                    if(player.getPlayerError()!=null){
                        stage="prepare "+player.getPlayerError().getErrorCodeName();
                        throw new AssertionError();
                    }
                    if(!player.getCurrentTracks().isEmpty())break;
                    Thread.sleep(20);
                }
                stage="track groups";
                Assert.assertTrue(player.getCurrentTracks().containsType(C.TRACK_TYPE_VIDEO));
                Assert.assertTrue(player.getCurrentTracks().containsType(C.TRACK_TYPE_AUDIO));
                System.out.println("ExoPlayer prepared audio and video track groups");
            }finally{player.release();}
        }catch(Throwable failure){
            Assert.fail(stage+" "+failure.getClass().getSimpleName());
        }
    }

    private static HlsPlaylist read(Uri uri)throws Exception{
        var source=new DefaultHttpDataSource.Factory().createDataSource();
        try(var stream=new DataSourceInputStream(source,new DataSpec(uri))){
            return new HlsPlaylistParser().parse(uri,stream);
        }
    }
    @Test public void publicHls(){
        Assume.assumeTrue("1".equals(System.getenv("AERI_LIVE_TEST")));
        String stage="resolve";
        try{
            var movie=Tube.resolve("aqz-KE-bpKQ");
            Assert.assertEquals(androidx.media3.common.MimeTypes.APPLICATION_M3U8,movie.types.get(movie.urls.get(0)));
            stage="master";
            var master=(HlsMultivariantPlaylist)read(Uri.parse(movie.urls.get(0)));
            stage="variant";
            var uri=master.variants.get(0).url;
            var media=(HlsMediaPlaylist)read(uri);
            stage="segment";
            var chunk=androidx.media3.common.util.UriUtil.resolveToUri(uri.toString(),media.segments.get(0).url);
            var source=new DefaultHttpDataSource.Factory().createDataSource();
            try(var stream=new DataSourceInputStream(source,new DataSpec(chunk))){
                Assert.assertTrue(stream.read(new byte[512])>0);
            }
        }catch(Throwable failure){
            StringBuilder report=new StringBuilder(stage);
            for(Throwable e=failure;e!=null;e=e.getCause()){
                report.append(" ").append(e.getClass().getSimpleName());
                if(e instanceof HttpDataSource.InvalidResponseCodeException http) report.append(http.responseCode);
                if(e.getStackTrace().length>0)report.append(" at ").append(e.getStackTrace()[0]);
            }
            Assert.fail(report.toString());
        }
    }

    @Test public void channelUploads()throws Exception{
        Assume.assumeTrue("1".equals(System.getenv("AERI_LIVE_TEST")));
        var items=new org.json.JSONArray();
        for(String[] channel:Feed.CHANNELS){
            items.put(new org.json.JSONObject().put("id",channel[1]).put("kind","channel"));
        }
        var request=new org.json.JSONObject().put("op","uploads").put("items",items).put("country","US");
        String path=RuntimeEnvironment.getApplication().getFilesDir().getAbsolutePath();
        var result=new org.json.JSONObject(NativeCore.request(path,request.toString(),""));
        Assert.assertFalse(result.has("error"));
        var videos=result.getJSONObject("value").getJSONArray("items");
        Assert.assertTrue(videos.length()>0);
        Assert.assertTrue(videos.getJSONObject(0).getString("id").length()==11);
        System.out.println("Public channel uploads: "+videos.length());
        request.put("items",new org.json.JSONArray().put(items.getJSONObject(0))).put("refresh",true);
        var refreshed=new org.json.JSONObject(NativeCore.request(path,request.toString(),""));
        int count=refreshed.getJSONObject("value").getJSONArray("items").length();
        System.out.println("One refreshed channel: "+count);
        Assert.assertTrue(count>6);
    }
}
