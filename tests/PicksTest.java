package app.aeri.video;

import com.grack.nanojson.*;
import java.nio.file.Files;

/** Public live smoke test. Uses a new local database and no account. */
public final class PicksTest {
    public static void main(String[] args) throws Exception {
        String root=Files.createTempDirectory("blwyt-picks").toString();
        String page=NativeCore.request(root,"{\"mode\":\"next\",\"id\":\"aqz-KE-bpKQ\"}","");
        JsonObject result=JsonParser.object().from(page).getObject("value");
        if(result==null)throw new AssertionError("Could not load related videos");
        JsonArray related=result.getArray("items");
        String pool="{\"op\":\"db\",\"action\":\"pool\",\"items\":"+JsonWriter.string(related)+"}";
        NativeCore.request(root,pool,"");
        String picks=NativeCore.request(root,"{\"op\":\"db\",\"action\":\"list\",\"name\":\"For you\"}","");
        int count=JsonParser.object().from(picks).getObject("value").getArray("items").size();
        System.out.println(related.size()+" public suggestions, "+count+" ranked picks");
        if(count==0)throw new AssertionError("No eligible suggestions");
        int fresh=0;
        for(String[] channel:Feed.CHANNELS){
            try{fresh+=Feed.fetch(channel).size();}catch(java.io.IOException ignored){}
        }
        System.out.println(fresh+" starter uploads");
        if(fresh==0)throw new AssertionError("No starter uploads");
    }
}
