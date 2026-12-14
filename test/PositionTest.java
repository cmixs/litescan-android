package tw.litescan.pocket;
import com.google.zxing.*;
import com.google.zxing.common.BitMatrix;
import java.util.*;
public class PositionTest {
    public static void main(String[] args)throws Exception {
        Decoder d=new Decoder();
        int[] total=new int[3],hits=new int[3];
        for(String[] example:new String[][]{
            {"EAN_13","5901234123457"},{"EAN_8","12345670"},{"CODE_39","ABC-123"},
            {"ITF","12345678"},{"CODE_128","SCAN-123456"},{"UPC_A","036000291452"},{"UPC_E","01234565"}}){
            String value=example[1];
            BitMatrix m=new MultiFormatWriter().encode(value,BarcodeFormat.valueOf(example[0]),480,80);
            for(int angle=0;angle<4;angle++)for(int shift:new int[]{0,-120,120,-216,216}){
                byte[] frame=new byte[1280*720*3/2];
                Arrays.fill(frame,(byte)205);
                int group=angle%2==1?2:Math.abs(shift)>180?1:0;
                for(int y=0;y<80;y++)for(int x=0;x<480;x++){
                    int a=120+(angle>=2?479-x:x),b=320+shift+y;
                    int col=angle%2==0?a:b,row=angle%2==0?b:a;
                    if(m.get(x,y))frame[(719-col)*1280+280+row]=25;
                }
                total[group]++;
                Result r=d.frame(frame,1280,720,true,false);
                if(r!=null){
                    if(!value.equals(r.getText()))throw new AssertionError(r.getText());
                    hits[group]++;
                }
            }
        }
        System.out.println("horizontal, edge, vertical: "+Arrays.toString(hits)+" / "+Arrays.toString(total));
        if(args.length==0&&!Arrays.equals(hits,total))throw new AssertionError();
    }
}
