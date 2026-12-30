package app.aeri.video;
public class VideoLinkTest {
    public static void main(String[] args) {
        String id="abc-123_XyZ";
        for (String prefix : new String[]{"https://m.youtube.com/watch?t=17&v=", "https://www.youtube.com/shorts/", "Watch https://youtu.be/", "https://youtube.com/live/"})
            if (!id.equals(VideoLink.id(prefix+id+"?si=abc".replace("?",prefix.contains("?")?"&":"?")))) throw new AssertionError(prefix);
        for (String invalid : new String[]{"https://notyoutube.com/watch?v="+id,"https://youtube.com.evil.com/watch?v="+id,"https://youtu.be/","https://youtube.com/watch?v=bad","cats"})
            if (VideoLink.id(invalid)!=null) throw new AssertionError(invalid);
        System.out.println("9 link tests passed");
    }
}
