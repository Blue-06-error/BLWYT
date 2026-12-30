package app.aeri.video;

/** Live metadata regression. No media requests or URL logging. */
public final class OriginalAudioTest {
    public static void main(String[] args)throws Exception {
        String id=args.length==0?"3qDnfdsjG70":args[0];
        var original=Tube.resolve(id);
        if(!original.original||!"hi".equals(original.language)||original.audio.isEmpty())
            throw new AssertionError("Expected a paired Hindi original");
        if(!original.availableLanguages.contains("en"))
            throw new AssertionError("Sample no longer has the English dub");
        var dub=Tube.resolve(id,"en");
        if(!"en".equals(dub.language)||dub.audio.isEmpty()||dub.original)
            throw new AssertionError("English dub selection failed");
        var back=Tube.resolve(id,"hi");
        if(!back.original||!"hi".equals(back.language)||back.audio.isEmpty())
            throw new AssertionError("Returning to Hindi failed");
        System.out.println("Original Hindi -> English dub -> Hindi original passed");
    }
}
