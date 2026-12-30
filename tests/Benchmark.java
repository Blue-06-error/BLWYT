package app.aeri.video;

import java.nio.*;
import java.nio.file.*;
import java.util.Arrays;

// Microbenchmark for the host bridge only. Does not measure Android rendering or audio latency.
public final class Benchmark {
    private static void measure(String name, Runnable action) {
        for(int i=0;i<50;i++)action.run();
        long[] ns=new long[500];
        for(int i=0;i<ns.length;i++){
            long start=System.nanoTime();
            action.run();
            ns[i]=System.nanoTime()-start;
        }
        Arrays.sort(ns);
        System.out.printf("%s p50 %.3f ms, p95 %.3f ms%n",name,ns[249]/1e6,ns[474]/1e6);
    }
    public static void main(String[] args)throws Exception {
        String root=Files.createTempDirectory("aeri-bench").toString();
        String req="{\"op\":\"db\",\"action\":\"lists\"}";
        measure("Empty list query",()->{
            if(!NativeCore.request(root,req,"").contains("names"))throw new AssertionError();
        });
        ByteBuffer b=ByteBuffer.allocateDirect(1920).order(ByteOrder.LITTLE_ENDIAN);
        NativeCore.equalize(b,b.capacity(),48000,2,new float[]{3,2,1,0,-1,-2,-1,1,2,3});
        measure("10 ms of stereo PCM16 with EQ",()->{
            for(int i=0;i<b.capacity();i+=2)b.putShort(i,(short)(i*7));
            NativeCore.equalize(b,b.capacity(),48000,2,null);
        });
    }
}
