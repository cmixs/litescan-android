package tw.litescan.pocket;

import com.google.zxing.*;
import com.google.zxing.common.*;
import com.google.zxing.datamatrix.DataMatrixReader;
import com.google.zxing.oned.*;
import com.google.zxing.qrcode.QRCodeReader;
import java.util.Map;

final class Decoder {
    // Share row sampling across linear formats without linking unrelated readers.
    static final class Linear extends OneDReader {
        private final OneDReader[] formats = {new EAN13Reader(), new EAN8Reader(),
            new UPCEReader(), new Code39Reader(), new Code128Reader(), new ITFReader()};

        // Same 15 attempts as ZXing OneDReader. Only text and format are
        // displayed, so no orientation metadata or result-point copy is needed.
        @Override public Result decode(BinaryBitmap image)throws NotFoundException{
            int h=image.getHeight(),step=Math.max(1,h>>5);
            BitArray row=new BitArray(image.getWidth());
            for(int i=0;i<15;i++){
                int y=h/2+((i&1)==0?1:-1)*((i+1)/2)*step;
                if(y<0||y>=h)break;
                try{row=image.getBlackRow(y,row);}
                catch(NotFoundException ignored){continue;}
                try{return decodeRow(y,row,null);}
                catch(NotFoundException ignored){}
                reverse(row);
                try{return decodeRow(y,row,null);}
                catch(NotFoundException ignored){}
            }
            throw NotFoundException.getNotFoundInstance();
        }

        static void reverse(BitArray row){
            int[] a=row.getBitArray();
            int words=(row.getSize()+31)>>>5;
            for(int i=0,j=words-1;i<=j;i++,j--){
                int tmp=Integer.reverse(a[i]);
                a[i]=Integer.reverse(a[j]);
                a[j]=tmp;
            }
            int padding=words*32-row.getSize();
            if(padding>0){
                for(int i=0;i<words-1;i++)
                    a[i]=(a[i]>>>padding)|(a[i+1]<<(32-padding));
                a[words-1]>>>=padding;
            }
        }

        @Override public Result decodeRow(int y, BitArray row, Map<DecodeHintType,?> hints)
                throws NotFoundException {
            for (OneDReader format : formats) {
                try {
                    Result r = format.decodeRow(y,row,hints);
                    if (r.getBarcodeFormat()==BarcodeFormat.EAN_13 && r.getText().startsWith("0"))
                        return new Result(r.getText().substring(1),r.getRawBytes(),
                            r.getResultPoints(),BarcodeFormat.UPC_A);
                    return r;
                } catch (ReaderException ignored) {}
            }
            throw NotFoundException.getNotFoundInstance();
        }
    }

    private final Reader[] readers={new Linear(),new QRCodeReader(),new DataMatrixReader()};

    Result read(LuminanceSource image) {
        return readBitmap(new BinaryBitmap(new HybridBinarizer(image)));
    }

    private Result readBitmap(BinaryBitmap bitmap) {
        for (Reader reader:readers) {
            try {return reader.decode(bitmap);}
            catch (ReaderException | RuntimeException ignored) {}
            finally {reader.reset();}
        }
        return null;
    }

    static void grayRow(int[] row,byte[] destination,int offset){
        for(int pixel:row){
            int r=(pixel>>16)&255, g=(pixel>>8)&255, b=pixel&255;
            destination[offset++]=(byte)((r+2*g+b)>>2);
        }
    }

    // Logical square in display orientation. Read the sensor rows in place.
    static final class Frame extends LuminanceSource {
        final byte[] data;
        final int stride,base,n,mask,plane;
        final boolean rotated;
        boolean cross,saved;
        Frame(byte[] data,int w,int h,boolean rotated,boolean inverted){
            super(Math.min(w,h),Math.min(w,h));
            this.data=data; stride=w; plane=w*h; n=getWidth(); this.rotated=rotated;
            base=(h-n)/2*w+(w-n)/2;
            mask=inverted?255:0;
        }
        @Override public byte[] getRow(int y,byte[] row){
            if(row==null||row.length<n)row=new byte[n];
            boolean vertical=rotated!=cross;
            int start=vertical?base+(n-1)*stride+y:base+y*stride;
            int step=vertical?-stride:1;
            for(int x=0;x<n;x++,start+=step)row[x]=(byte)(data[start]^mask);
            return row;
        }
        @Override public byte[] getMatrix(){
            byte[] pixels=new byte[n*n],row=new byte[n];
            for(int y=0;y<n;y++)System.arraycopy(getRow(y,row),0,pixels,y*n,n);
            return pixels;
        }
    }

    // Adapted from ZXing HybridBinarizer (Copyright 2009 ZXing authors,
    // Apache 2.0). Same 8x8 thresholds and edge overlap, sensor-order reads.
    static final class CameraBins extends GlobalHistogramBinarizer {
        final Frame f;
        CameraBins(Frame f){super(f);this.f=f;}
        // A supported linear code has at least 12 dark runs. Count starts
        // across packed words, including runs crossing the word boundary.
        private static boolean plausible(BitArray row){
            int last=0,runs=0;
            for(int word:row.getBitArray()){
                runs+=Integer.bitCount(word & ~((word<<1)|last));
                if(runs>=12)return true;
                last=word>>>31;
            }
            return false;
        }

        // Adjacent scan lines often have identical bars. Store the last
        // candidate in the unused NV21 tail until 2D processing starts.
        private boolean repeated(BitArray row){
            int[] words=row.getBitArray();
            byte[] data=f.data;
            int start=f.plane;
            if(data.length-start<4*words.length)return false;
            boolean same=f.saved;
            f.saved=true;
            for(int word:words){
                if(same && data[start]==(byte)word && data[start+1]==(byte)(word>>>8)
                        && data[start+2]==(byte)(word>>>16)&& data[start+3]==(byte)(word>>>24)){
                    start+=4;
                    continue;
                }
                same=false;
                data[start++]=(byte)word;
                data[start++]=(byte)(word>>>8);
                data[start++]=(byte)(word>>>16);
                data[start++]=(byte)(word>>>24);
            }
            return same;
        }

        // Keep ZXing's original horizontal positions. Reuse otherwise empty
        // attempts for perpendicular lines and the outer part of the finder.
        @Override public BitArray getBlackRow(int y,BitArray row)throws NotFoundException{
            boolean candidate=false;
            try{
                row=super.getBlackRow(y,row);
                candidate=plausible(row);
            }catch(NotFoundException ignored){}
            if(candidate){
                if(repeated(row))throw NotFoundException.getNotFoundInstance();
                return row;
            }
            int step=Math.max(1,f.n>>5);
            int index=(y-f.n/2)/step;
            int distance=Math.abs(index);
            if(distance>7||f.n<40)throw NotFoundException.getNotFoundInstance();
            // Offsets are in units of 1/32 of the cropped width.
            int delta;
            switch(distance){
                case 1: delta=5; break;
                case 2: case 3: delta=10; break;
                case 4: delta=2; break;
                case 5: delta=7; break;
                default: delta=12;
            }
            int line=distance==0?f.n/2:f.n/2+(index<0?-1:1)*delta*step;
            f.cross=distance!=3&&distance!=7;
            try{
                row=super.getBlackRow(line,row);
                if(plausible(row)&&!repeated(row))return row;
                throw NotFoundException.getNotFoundInstance();
            }finally{f.cross=false;}
        }
        @Override public BitMatrix getBlackMatrix() throws NotFoundException {
            int n=f.n,w=f.stride;
            if(n<40)return super.getBlackMatrix();
            int blocks=(n+7)/8, count=blocks*blocks;
            byte[] pixels=f.data;
            // The worker has exclusive use of the callback buffer. Only borrow
            // the unused end of NV21, never the luminance plane.
            int end=f.plane;
            byte[] stats=pixels.length-end>=2*count?pixels:new byte[2*count];
            int bp=stats.length-2*count, lows=bp+count;
            int xor=f.mask;
            boolean rot=f.rotated;
            for(int by=0;by<blocks;by++){
                int y=Math.min(by*8,n-8);
                for(int bx=0;bx<blocks;bx++){
                    int x=Math.min(bx*8,n-8), k=by*blocks+bx;
                    int start=f.base+(rot?(n-8-x)*w+y:y*w+x);
                    int sum=0,low=255,high=0;
                    for(int j=0;j<8;j++,start+=w){
                        for(int i=0;i<8;i++){
                            int v=(pixels[start+i]&255)^xor;
                            sum+=v;
                            low=Math.min(low,v); high=Math.max(high,v);
                        }
                        if(high-low>24){
                            for(j++;j<8;j++){
                                start+=w;
                                for(int i=0;i<8;i++)sum+=(pixels[start+i]&255)^xor;
                            }
                            low=0; // no lower bound for skipped rows
                            break;
                        }
                    }
                    int point=sum>>6;
                    if(high-low<=24){
                        point=low/2;
                        if(by>0&&bx>0){
                            int p=bp+k;
                            int neighbor=((stats[p-blocks]&255)+2*(stats[p-1]&255)
                                +(stats[p-blocks-1]&255))/4;
                            if(low<neighbor)point=neighbor;
                        }
                    }
                    stats[bp+k]=(byte)point;
                    stats[lows+k]=(byte)low;
                }
            }
            BitMatrix output=new BitMatrix(n);
            for(int by=0;by<blocks;by++){
                int y=Math.min(by*8,n-8);
                int top=bp+Math.max(0,Math.min(by-2,blocks-5))*blocks;
                int sum=0;
                for(int j=0;j<5;j++)for(int i=0;i<5;i++)sum+=stats[top+j*blocks+i]&255;
                for(int bx=0;bx<blocks;bx++){
                    if(bx>=3&&bx<blocks-2){
                        int left=top+bx-3;
                        for(int j=0;j<5;j++,left+=blocks)
                            sum+=(stats[left+5]&255)-(stats[left]&255);
                    }
                    int t=sum/25;
                    if((stats[lows+by*blocks+bx]&255)>t)continue;
                    int x=Math.min(bx*8,n-8);
                    int start=f.base+(rot?(n-8-x)*w+y:y*w+x);
                    for(int j=0;j<8;j++,start+=w)
                        for(int i=0;i<8;i++)
                            if(((pixels[start+i]&255)^xor)<=t){
                                if(rot)output.set(x+7-j,y+i);
                                else output.set(x+i,y+j);
                            }
                }
            }
            return output;
        }
    }

    Result frame(byte[] data,int w,int h,boolean rotate,boolean inverted){
        Frame frame=new Frame(data,w,h,rotate,inverted);
        return readBitmap(new BinaryBitmap(new CameraBins(frame)));
    }
}
