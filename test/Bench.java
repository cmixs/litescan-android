package tw.litescan.pocket;
import java.lang.management.ManagementFactory;
import com.google.zxing.*;
import com.google.zxing.common.BitMatrix;
import java.util.*;

public class Bench {
    public static void main(String[] args)throws Exception{
        com.sun.management.ThreadMXBean bean=(com.sun.management.ThreadMXBean)ManagementFactory.getThreadMXBean();
        long tid=Thread.currentThread().threadId();
        Decoder d=new Decoder();
        byte[] raw=new byte[1280*720*3/2],work=raw.clone();
        for(String kind:new String[]{"empty","QR_CODE","CODE_128","noise"}){
            Arrays.fill(raw,(byte)205);
            Random random=new Random(42);
            for(int i=0;i<1280*720;i++)raw[i]-=random.nextInt(kind.equals("noise")?170:12);
            if(kind.contains("_")){
                BitMatrix code=new MultiFormatWriter().encode("1234567890",BarcodeFormat.valueOf(kind),420,420);
                for(int y=0;y<420;y++)for(int x=0;x<420;x++)
                    if(code.get(x,y))raw[(569-x)*1280+430+y]=20;
            }
            int count=60;
            long[] samples=new long[7];
            long alloc=0;
            for(int round=-3;round<7;round++){
                long bytes=bean.getThreadAllocatedBytes(tid),time=bean.getCurrentThreadCpuTime();
                for(int i=0;i<count;i++){
                    System.arraycopy(raw,0,work,0,raw.length);
                    Result r=d.frame(work,1280,720,true,i%6==5);
                    if(kind.contains("_")&&i%6!=5&&(r==null||!"1234567890".equals(r.getText())))throw new AssertionError();
                }
                long elapsed=bean.getCurrentThreadCpuTime()-time;
                alloc=(bean.getThreadAllocatedBytes(tid)-bytes)/count;
                if(round>=0)samples[round]=elapsed/count;
            }
            Arrays.sort(samples);
            System.out.printf("%s %d bytes/frame %d us/frame%n",kind,alloc,samples[3]/1000);
        }
    }
}
