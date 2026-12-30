package app.aeri.video;

import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.util.*;

/** Check the master, variant and first bytes of a public test stream. No URL logging. */
public class StreamProbe {
    static HttpURLConnection open(URI uri) throws Exception {
        if(!"https".equals(uri.getScheme()))throw new IOException("HTTPS required");
        HttpURLConnection c=(HttpURLConnection)uri.toURL().openConnection();
        c.setConnectTimeout(12000);
        c.setReadTimeout(15000);
        if(!agent.isEmpty())c.setRequestProperty("User-Agent",agent);
        return c;
    }
    static String agent="";
    static List<String> playlist(URI url)throws Exception{
        HttpURLConnection c=open(url);
        try{
            System.out.println("Playlist "+c.getResponseCode()+" "+c.getContentType());
            if(c.getResponseCode()!=200)throw new IOException("Playlist unavailable");
            try(BufferedReader r=new BufferedReader(new InputStreamReader(c.getInputStream(),StandardCharsets.UTF_8))){
                return r.lines().limit(10000).toList();
            }
        }finally{c.disconnect();}
    }
    public static void main(String[] args){
        try{
            if(args.length>1)agent=args[1];
            Tube.Movie movie=Tube.resolve(args[0]);
            System.out.println("Sources "+movie.urls.size());
            URI master=URI.create(movie.urls.get(0));
            List<String> index=playlist(master);
            System.out.println("Variants "+index.stream().filter(l->l.startsWith("#EXT-X-STREAM-INF")).count());
            URI variant=master.resolve(index.stream().filter(s->!s.isBlank()&&!s.startsWith("#")).findFirst().orElseThrow());
            List<String> chunks=playlist(variant);
            URI media=variant.resolve(chunks.stream().filter(s->!s.isBlank()&&!s.startsWith("#")).findFirst().orElseThrow());
            HttpURLConnection c=open(media);
            try{
                System.out.println("Segment "+c.getResponseCode()+" "+c.getContentType());
                try(InputStream stream=c.getInputStream()){
                    if(stream.readNBytes(512).length!=512)throw new IOException();
                }
            }finally{c.disconnect();}
        }catch(Throwable e){System.err.println(e.getClass().getSimpleName());System.exit(1);}
    }
}
