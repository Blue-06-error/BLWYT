package app.aeri.video;

import java.io.*;
import java.util.*;

public class FeedTest {
    public static void main(String[] args) throws Exception {
        Set<String> ids=new HashSet<>();
        for(String[] source:Feed.CHANNELS){
            try(InputStream in=new FileInputStream(new File(args[0],source[1]+".xml"))){
                List<Feed> feed=Feed.parse(in,source[0]);
                if(feed.size()!=5)throw new AssertionError(source[1]);
                for(Feed video:feed){
                    if(!ids.add(video.id) || video.channel.isEmpty() || video.date.length()<10 ||
                       !video.id.equals(VideoLink.id("https://m.youtube.com/watch?v="+video.id)))
                        throw new AssertionError(video.id);
                }
                System.out.println(feed.get(0).channel+" OK");
            }
        }
        System.out.println(ids.size()+" distinct videos parsed");
    }
}
