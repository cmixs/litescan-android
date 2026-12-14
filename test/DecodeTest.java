package tw.litescan.pocket;
import com.google.zxing.*;
import com.google.zxing.common.BitMatrix;
import java.util.*;

public class DecodeTest {
    public static void main(String[] args) throws Exception {
        Decoder decoder=new Decoder();
        Random random=new Random(42);
        int[] rgb=random.ints(117).toArray();
        byte[] gray=new byte[rgb.length];
        for(int i=0;i<9;i++)Decoder.grayRow(Arrays.copyOfRange(rgb,i*13,i*13+13),gray,i*13);
        if(!Arrays.equals(gray,new RGBLuminanceSource(13,9,rgb).getMatrix()))throw new AssertionError();
        for(int size=1;size<=1024;size++){
            com.google.zxing.common.BitArray bits=new com.google.zxing.common.BitArray(size);
            for(int i=0;i<size;i++)if(random.nextBoolean())bits.set(i);
            com.google.zxing.common.BitArray ref=bits.clone();
            ref.reverse();
            Decoder.Linear.reverse(bits);
            if(!ref.equals(bits))throw new AssertionError("reverse "+size);
        }
        int cases=0;
        for(int[] dims:new int[][]{{40,40},{41,43},{64,75},{75,64},{90,90},{1280,720},{720,1280},{641,481}})
        for(int mode=0;mode<6;mode++)
        for(boolean rot:new boolean[]{true,false})for(boolean inv:new boolean[]{true,false}){
            int w=dims[0],h=dims[1],n=Math.min(w,h);
            byte[] data=new byte[w*h*3/2];
            for(int i=0;i<w*h;i++){
                int x=i%w, y=i/w;
                int v=mode==0?random.nextInt(256):mode==1?120+random.nextInt(25):
                    mode==2?x*255/w:mode==3?((x/17+y/17)%2)*195+random.nextInt(26):
                    mode==4?0:255;
                data[i]=(byte)v;
            }
            byte[] original=data.clone(),expected=new byte[n*n];
            for(int y=0;y<n;y++)for(int x=0;x<n;x++){
                int src=(y+(h-n)/2)*w+x+(w-n)/2;
                int dst=rot?x*n+n-1-y:y*n+x;
                expected[dst]=(byte)(original[src]^(inv?255:0));
            }
            Decoder.Frame frame=new Decoder.Frame(data,w,h,rot,inv);
            if(!Arrays.equals(frame.getMatrix(),expected))throw new AssertionError("rows");
            BitMatrix ref=new com.google.zxing.common.HybridBinarizer(
                new PlanarYUVLuminanceSource(expected,n,n,0,0,n,n,false)).getBlackMatrix();
            if(!ref.equals(new Decoder.CameraBins(frame).getBlackMatrix()))throw new AssertionError("bins "+cases);
            for(int i=0;i<w*h;i++)if(data[i]!=original[i])throw new AssertionError("Y plane");
            if(decoder.frame(data,w,h,rot,inv)!=null)throw new AssertionError("false positive "+cases);
            cases++;
        }
        System.out.println("Passed RGB conversion and "+cases+" pixel comparisons");
        for(String[] fixture:new String[][]{
            {"QR_CODE","https://example.org/test?a=42"},
            {"QR_CODE","輕掃測試 123"},
            {"CODE_128","SCAN-123456"},
            {"EAN_13","5901234123457"},
            {"EAN_8","12345670"},
            {"CODE_39","ABC-123"},
            {"ITF","12345678"},
            {"UPC_A","036000291452"},
            {"UPC_E","01234565"},
            {"DATA_MATRIX","DM1234"}
        }){
            BarcodeFormat format=BarcodeFormat.valueOf(fixture[0]);
            String value=fixture[1];
            BitMatrix m=new MultiFormatWriter().encode(value,format,480,480,
                Collections.singletonMap(EncodeHintType.CHARACTER_SET,"UTF-8"));
            int[] pixels=new int[720*720];
            Arrays.fill(pixels,-1);
            for(int y=0;y<480;y++)for(int x=0;x<480;x++)
                if(m.get(x,y))pixels[(120+y)*720+120+x]=0xff000000;
            check(decoder.read(new RGBLuminanceSource(720,720,pixels)),value);
            for(boolean rotate:new boolean[]{false,true})for(boolean invert:new boolean[]{false,true}){
                byte[] frame=new byte[1280*720*3/2];
                Arrays.fill(frame,(byte)(invert?0:255));
                for(int y=0;y<720;y++)for(int x=0;x<720;x++){
                    int offset=rotate?((719-x)*1280+280+y):(y*1280+280+x);
                    frame[offset]=(byte)(pixels[y*720+x]^(invert?255:0));
                }
                check(decoder.frame(frame,1280,720,rotate,invert),value);
            }
            System.out.println("Passed "+format+" "+value);
        }
        if(decoder.frame(new byte[1280*720],1280,720,true,false)!=null)throw new AssertionError();
    }
    static void check(Result r,String v){
        if(r==null||!(v.equals(r.getText())||("0"+v).equals(r.getText())))throw new AssertionError(v+" -> "+r);
    }
}
