package app.aeri.video;

import org.schabi.newpipe.extractor.ServiceList;
import java.util.*;

/** Print format metadata only. No media downloads or account credentials. */
public final class TrackProbe {
    public static void main(String[] ids)throws Exception{
        Class.forName(Tube.class.getName());
        for(String id:ids){
            if(!id.matches("[a-zA-Z0-9_-]{11}"))continue;
            try{
                var x=ServiceList.YouTube.getStreamExtractor("https://www.youtube.com/watch?v="+id);
                x.fetchPage();
                var tracks=new LinkedHashSet<String>();
                for(var a:x.getAudioStreams()){
                    tracks.add(a.getAudioLocale()+" "+a.getAudioTrackType()+" "+a.getFormat()+" "+a.getDeliveryMethod());
                }
                System.out.println(id+" combined="+x.getVideoStreams().size()+" videoOnly="+x.getVideoOnlyStreams().size()+" audio="+tracks.size());
                tracks.stream().filter(t->t.contains("M4A")||t.contains("ORIGINAL")).limit(45).forEach(System.out::println);
                System.out.println("HLS="+!Objects.toString(x.getHlsUrl(),"").isEmpty());
            }catch(Exception e){System.out.println(id+" "+e.getClass().getSimpleName()+" "+Objects.toString(e.getMessage(),"").replaceAll("https?://[^ ]+","[link]"));}
        }
    }
}
