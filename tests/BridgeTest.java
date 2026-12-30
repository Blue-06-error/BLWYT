package app.aeri.video;

import java.nio.*;
import java.nio.file.*;

public final class BridgeTest {
    private static String root;
    private static void check(String query,String match) {
        String reply=NativeCore.request(root,query,"");
        if(!reply.contains(match)||reply.contains("\"error\""))throw new AssertionError(reply);
    }
    public static void main(String[] args)throws Exception {
        root=Files.createTempDirectory("aeri-bridge").toString();
        check("{\"op\":\"db\",\"action\":\"search\",\"q\":\"Café 🎥\"}","value");
        check("{\"op\":\"db\",\"action\":\"searches\"}","Café 🎥");
        String picks="{\"op\":\"db\",\"action\":\"list\",\"name\":\"For you\"}";
        String candidates="\"items\":[{\"kind\":\"video\",\"id\":\"aaaaaaaaaaa\",\"title\":\"Café\"},{\"kind\":\"video\",\"id\":\"bbbbbbbbbbb\",\"title\":\"Bikes\"}]}";
        check("{\"op\":\"db\",\"action\":\"pool\",\"private\":true,"+candidates,"value");
        check(picks,"\"items\":[]");
        check("{\"op\":\"db\",\"action\":\"pool\","+candidates,"value");
        String ranked=NativeCore.request(root,picks,"");
        if(!ranked.contains("aaaaaaaaaaa")||ranked.indexOf("aaaaaaaaaaa")>=ranked.indexOf("bbbbbbbbbbb"))
            throw new AssertionError(ranked);
        check("{\"op\":\"db\",\"action\":\"clearPool\"}","value");
        check(picks,"\"items\":[]");
        check("{\"op\":\"db\",\"action\":\"deleteAll\"}","value");
        check("{\"op\":\"db\",\"action\":\"searches\"}","\"terms\":[]");
        check("{\"op\":\"lyrics\",\"body\":\"[00:02.00]Hello\"}","Hello");
        ByteBuffer data=ByteBuffer.allocateDirect(16384).order(ByteOrder.LITTLE_ENDIAN);
        for(int i=0;i<data.capacity();i+=2)data.putShort((short)1200);
        NativeCore.equalize(data,data.capacity(),48000,2,new float[]{6,4,3,2,1,0,0,0,0,0});
        if(data.getShort(data.capacity()-2)==1200)throw new AssertionError("PCM unchanged");
        NativeCore.equalize(data,data.capacity(),48000,2,null);
        System.out.println("JNI library, Unicode, SQLite, lyrics and direct PCM passed");
    }
}
