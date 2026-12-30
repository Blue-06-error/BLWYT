package app.aeri.video;

import java.net.*;
import java.io.*;
import java.util.*;
import java.util.zip.GZIPInputStream;
import org.schabi.newpipe.extractor.*;
import org.schabi.newpipe.extractor.downloader.*;
import org.schabi.newpipe.extractor.stream.*;
import org.schabi.newpipe.extractor.services.youtube.dashmanifestcreators.YoutubeProgressiveDashManifestCreator;
import org.schabi.newpipe.extractor.search.SearchExtractor;
import org.schabi.newpipe.extractor.services.youtube.linkHandler.YoutubeSearchQueryHandlerFactory;

final class Tube extends Downloader {
    static { NewPipe.init(new Tube()); }

    @Override public Response execute(Request r) throws IOException {
        HttpURLConnection c=(HttpURLConnection)new URL(r.url()).openConnection();
        try {
            c.setConnectTimeout(12000);
            c.setReadTimeout(18000);
            c.setRequestMethod(r.httpMethod());
            c.setRequestProperty("User-Agent","Mozilla/5.0 (X11; Linux x86_64; rv:135.0) Gecko/20100101 Firefox/135.0");
            for(Map.Entry<String,List<String>> pair:r.headers().entrySet())
                c.setRequestProperty(pair.getKey(),String.join(", ",pair.getValue()));
            c.setRequestProperty("Accept-Encoding","gzip");
            byte[] data=r.dataToSend();
            if(data!=null){
                c.setDoOutput(true);
                try(OutputStream out=c.getOutputStream()){out.write(data);}
            }
            int code=c.getResponseCode();
            InputStream raw=code>=400?c.getErrorStream():c.getInputStream();
            StringBuilder body=new StringBuilder();
            if(raw!=null && !"HEAD".equals(r.httpMethod())){
                if("gzip".equalsIgnoreCase(c.getContentEncoding()))raw=new GZIPInputStream(raw);
                try(Reader reader=new InputStreamReader(raw,"UTF-8")){
                    char[] buf=new char[8192];int n;
                    while((n=reader.read(buf))!=-1)body.append(buf,0,n);
                }
            }
            return new Response(code,c.getResponseMessage(),c.getHeaderFields(),body.toString(),c.getURL().toString());
        } finally {c.disconnect();}
    }

    static List<Feed> search(String query) throws Exception {
        SearchExtractor search=ServiceList.YouTube.getSearchExtractor(query,
            Collections.singletonList(YoutubeSearchQueryHandlerFactory.VIDEOS),"");
        search.fetchPage();
        List<Feed> hits=new ArrayList<>();
        for(InfoItem item:search.getInitialPage().getItems()){
            if(!(item instanceof StreamInfoItem))continue;
            StreamInfoItem v=(StreamInfoItem)item;
            String id=VideoLink.id(v.getUrl());
            if(id!=null)hits.add(new Feed(id,v.getName(),v.getUploaderName(),"",""));
        }
        return hits;
    }

    static final class Movie {
        String title="",channel="";
        final List<String> urls=new ArrayList<>();
        final Map<String,String> types=new HashMap<>();
        final Map<String,String> audio=new HashMap<>();
        final Map<String,String> manifests=new HashMap<>();
        final Map<String,Integer> heights=new HashMap<>();
        boolean live;
        String language="";
        String originalLanguage="";
        boolean original;
        final Set<String> availableLanguages=new LinkedHashSet<>();
        private final Map<String,AudioStream> alternatives=new LinkedHashMap<>();
        private long seconds;
        private void offer(AudioStream a){
            String code=language(a);
            AudioTrackType type=a.getAudioTrackType();
            if(code.isEmpty()||type==AudioTrackType.DESCRIPTIVE||type==AudioTrackType.SECONDARY)return;
            if(type==AudioTrackType.ORIGINAL)originalLanguage=code;
            availableLanguages.add(code);
            AudioStream prior=alternatives.get(code);
            if(prior==null||audioRank(type,code,"")>audioRank(prior.getAudioTrackType(),code,"")
                    ||(type==prior.getAudioTrackType()&&a.getAverageBitrate()>prior.getAverageBitrate()))
                alternatives.put(code,a);
        }
        // Reuse this video's in-memory tracks. A second extractor request can
        // return a different set of dubs or fail while the first URL still works.
        Movie withLanguage(String code){
            AudioStream chosen=alternatives.get(code);
            if(chosen==null||audio.isEmpty())return null;
            Movie copy=new Movie();
            copy.title=title;copy.channel=channel;copy.live=live;copy.seconds=seconds;
            copy.language=code;copy.original=chosen.getAudioTrackType()==AudioTrackType.ORIGINAL;
            copy.originalLanguage=originalLanguage;
            copy.availableLanguages.addAll(availableLanguages);
            copy.alternatives.putAll(alternatives);
            copy.urls.addAll(urls);copy.types.putAll(types);
            copy.heights.putAll(heights);
            for(String url:audio.keySet()){
                copy.audio.put(url,chosen.getContent());
                if(manifests.containsKey(url))copy.manifests.put(url,manifests.get(url));
            }
            copy.manifest(chosen,seconds);
            return copy;
        }
        private void manifest(Stream stream,long duration){
            if(duration<=0||manifests.containsKey(stream.getContent()))return;
            try{
                String xml=YoutubeProgressiveDashManifestCreator.fromProgressiveStreamingUrl(
                    stream.getContent(),stream.getItagItem(),duration);
                if(xml!=null&&!xml.isEmpty())manifests.put(stream.getContent(),xml);
            }catch(Exception | LinkageError ignored){ /* A progressive URL can still play. */ }
        }
        void pair(VideoStream video,AudioStream sound,long duration){
            add(video.getContent(),video.getFormat()==MediaFormat.WEBM?"video/webm":"video/mp4");
            heights.put(video.getContent(),video.getHeight());
            audio.put(video.getContent(),sound.getContent());
            manifest(video,duration);
            manifest(sound,duration);
        }
        void add(String url,String mime) {
            if(url!=null && url.startsWith("https://") && !types.containsKey(url)){
                urls.add(url);
                types.put(url,mime);
            }
        }
    }

    private static int codecRank(VideoStream stream){
        String codec=String.valueOf(stream.getCodec());
        if(codec.startsWith("avc"))return 3;
        if(codec.startsWith("vp9")||codec.startsWith("vp09"))return 2;
        return 1;
    }
    private static boolean direct(Stream stream){
        return stream.isUrl() && stream.getDeliveryMethod()==DeliveryMethod.PROGRESSIVE_HTTP
            && stream.getContent().startsWith("https://");
    }

    static int audioRank(AudioTrackType type,String language,String preferred){
        boolean original=type==AudioTrackType.ORIGINAL;
        int bonus=language.equals("en")||language.equals("hi")?1:0;
        if(type==AudioTrackType.DESCRIPTIVE||type==AudioTrackType.SECONDARY)return 0;
        if(!preferred.isEmpty()&&preferred.equals(language))return original?100:90;
        if(original)return 80;
        if(type==null)return 60+bonus;
        return 30+bonus;
    }
    static String language(AudioStream stream){
        return stream.getAudioLocale()==null?"":stream.getAudioLocale().getLanguage();
    }
    static Movie resolve(String id) throws Exception {return resolve(id,"");}
    static Movie resolve(String id,String preferred) throws Exception {
        StreamExtractor extractor=ServiceList.YouTube.getStreamExtractor("https://www.youtube.com/watch?v="+id);
        extractor.fetchPage();
        Movie m=new Movie();
        long duration=0;
        try{m.live=extractor.getStreamType()==StreamType.LIVE_STREAM;}catch(Exception | LinkageError ignored){}
        try{duration=extractor.getLength();}catch(Exception | LinkageError ignored){}
        m.seconds=duration;
        // Missing optional metadata or an unavailable source must not discard a working manifest.
        try{m.title=extractor.getName();}catch(Exception | LinkageError ignored){}
        try{m.channel=extractor.getUploaderName();}catch(Exception | LinkageError ignored){}
        try{m.add(extractor.getHlsUrl(),"application/x-mpegURL");}catch(Exception | LinkageError ignored){}
        try{m.add(extractor.getDashMpdUrl(),"application/dash+xml");}catch(Exception | LinkageError ignored){}
        try{
            for(VideoStream s:extractor.getVideoStreams()){
                if(direct(s) && !s.isVideoOnly()){
                    if(s.getFormat()==MediaFormat.MPEG_4)m.add(s.getContent(),"video/mp4");
                    if(s.getFormat()==MediaFormat.WEBM)m.add(s.getContent(),"video/webm");
                    if(s.getHeight()>0)m.heights.put(s.getContent(),s.getHeight());
                }
            }
        }catch(Exception | LinkageError ignored){}
        try{
            AudioStream audio=null;
            int bestScore=-1;
            for(AudioStream a:extractor.getAudioStreams()){
                if(!direct(a)||a.getFormat()!=MediaFormat.M4A)continue;
                String lang=language(a);
                m.offer(a);
                int score=audioRank(a.getAudioTrackType(),lang,preferred);
                if(score>bestScore||(score==bestScore&&audio!=null&&a.getAverageBitrate()>audio.getAverageBitrate())){
                    audio=a;
                    bestScore=score;
                }
            }
            if(audio!=null){
                m.language=language(audio);
                m.original=audio.getAudioTrackType()==AudioTrackType.ORIGINAL;
                Map<Integer,VideoStream> levels=new TreeMap<>(Comparator.reverseOrder());
                for(VideoStream v:extractor.getVideoOnlyStreams()){
                    if(!direct(v)||v.getHeight()<=0)continue;
                    if(v.getFormat()!=MediaFormat.MPEG_4&&v.getFormat()!=MediaFormat.WEBM)continue;
                    VideoStream prior=levels.get(v.getHeight());
                    if(prior==null||codecRank(v)>codecRank(prior))levels.put(v.getHeight(),v);
                }
                for(VideoStream v:levels.values())m.pair(v,audio,duration);
            }
        }catch(Exception | LinkageError e){if(m.urls.isEmpty())throw e;}
        if(m.urls.isEmpty())throw new IOException("No compatible video stream");
        return m;
    }
}
