package app.aeri.video;

import java.util.*;
import java.net.*;
import java.io.*;

public class TubeTest {
    public static void main(String[] args) throws Exception {
        if(args.length==0 || args[0].equals("search")){
            List<Feed> hits=Tube.search("NASA space station tour");
            if(hits.isEmpty())throw new AssertionError("No search results");
            System.out.println(hits.size()+" results, first channel "+hits.get(0).channel);
            if(args.length>0)return;
        }
        Tube.Movie m=Tube.resolve(args.length>0?args[0]:"aqz-KE-bpKQ");
        System.out.println(m.title+" / "+m.urls.size()+" sources");
        System.out.println("Paired tracks: "+m.audio.size()+", generated manifests: "+m.manifests.size());
        for(String url:m.urls){
            HttpURLConnection c=(HttpURLConnection)new URL(url).openConnection();
            c.setConnectTimeout(10000);c.setReadTimeout(10000);
            c.setRequestProperty("Range","bytes=0-255");
            try{System.out.println(c.getResponseCode()+" "+c.getContentType());}
            finally{c.disconnect();}
        }
    }
}
