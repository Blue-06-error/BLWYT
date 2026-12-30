package app.aeri.video;

import javax.xml.parsers.SAXParserFactory;
import org.xml.sax.*;
import org.xml.sax.helpers.DefaultHandler;
import java.io.*;
import java.net.*;
import java.util.*;

final class Feed {
    static final String[][] CHANNELS = {
        {"Tech", "UCBJycsmduvYEL83R_U4JriQ"}, // MKBHD
        {"Science", "UCHnyfMqiRRG1u-2MsSQLbXA"}, // Veritasium
        {"Tech", "UCsBjURrPoezykLs9EqgamOA"}, // Fireship
        {"Learning", "UCsooa4yRKGN_zEE8iknghZA"} // TED-Ed
    };
    final String id,title,channel,category,date;
    Feed(String id,String title,String channel,String category,String date) {
        this.id=id; this.title=title; this.channel=channel; this.category=category; this.date=date;
    }
    static List<Feed> fetch(String[] source) throws Exception {
        HttpURLConnection c=(HttpURLConnection)new URL("https://www.youtube.com/feeds/videos.xml?channel_id="+source[1]).openConnection();
        c.setConnectTimeout(8000);
        c.setReadTimeout(10000);
        try(InputStream in=c.getInputStream()){
            return parse(in,source[0]);
        }finally{c.disconnect();}
    }

    static List<Feed> parse(InputStream in,String category) throws Exception {
        List<Feed> out=new ArrayList<>();
        SAXParserFactory factory=SAXParserFactory.newInstance();
        factory.setNamespaceAware(true);
        factory.newSAXParser().parse(in,new DefaultHandler(){
            final StringBuilder text=new StringBuilder();
            boolean entry;
            String id="",title="",channel="",date="";
            @Override public InputSource resolveEntity(String publicId,String systemId) throws SAXException {
                throw new SAXException("External entities disabled");
            }
            @Override public void startElement(String uri,String name,String q,Attributes a){
                text.setLength(0);
                if("entry".equals(name)){entry=true;id=title=date="";}
            }
            @Override public void characters(char[] ch,int start,int length){
                text.append(ch,start,length);
            }
            @Override public void endElement(String uri,String name,String q){
                if("name".equals(name)) channel=text.toString();
                if(!entry)return;
                switch(name){
                    case "videoId": id=text.toString(); break;
                    case "title": title=text.toString(); break;
                    case "published": date=text.toString(); break;
                    case "entry":
                        if(out.size()<5 && id.matches("[a-zA-Z0-9_-]{11}") && !title.isEmpty())
                            out.add(new Feed(id,title,channel,category,date));
                        entry=false;
                }
            }
        });
        return out;
    }
}
