package tw.litescan.pocket;

import android.app.Activity;
import android.app.StatusBarManager;
import android.content.*;
import android.graphics.*;
import android.graphics.drawable.*;
import android.hardware.Camera;
import android.net.Uri;
import android.os.*;
import android.provider.Settings;
import android.view.*;
import android.widget.*;
import com.google.zxing.*;
import java.io.InputStream;
import java.util.List;
import java.util.concurrent.*;

@SuppressWarnings("deprecation")
public final class Scan extends Activity implements TextureView.SurfaceTextureListener {
    static final int BG=0xff14121b, PANEL=0xff292633, LILAC=0xffcbbbff,
        MINT=0xffacedd6, INK=0xff261947, WHITE=0xfff5efff;
    static final String CAMERA="android.permission.CAMERA";
    final ExecutorService worker=Executors.newSingleThreadExecutor();
    final Decoder decoder=new Decoder();
    final Handler main=new Handler(Looper.getMainLooper());
    TextureView preview;
    LinearLayout root;
    TextView status, flash;
    Camera camera;
    boolean paused, active, busy, torch, requested, swap, failed;
    int width,height,frames;
    Result result;

    int dp(int i){ return Math.round(i*getResources().getDisplayMetrics().density); }
    GradientDrawable shape(int color,int radius){
        GradientDrawable d=new GradientDrawable();
        d.setColor(color); d.setCornerRadius(dp(radius)); return d;
    }
    TextView label(String s,int size,int color){
        TextView t=new TextView(this);
        t.setText(s); t.setTextSize(size); t.setTextColor(color);
        t.setTypeface(Typeface.create("sans-serif-medium",0));
        t.setGravity(Gravity.CENTER); return t;
    }
    TextView button(String s,int color,int radius,View.OnClickListener listener){
        TextView t=label(s,16,color==PANEL?WHITE:INK);
        t.setBackground(new RippleDrawable(android.content.res.ColorStateList.valueOf(0x33222244),shape(color,radius),null));
        t.setFocusable(true); t.setOnClickListener(listener); return t;
    }
    void add(LinearLayout box,View v,int w,int h,float weight,int gap){
        LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(w,h,weight);
        if(box.getOrientation()==LinearLayout.VERTICAL) lp.topMargin=dp(gap);
        else lp.leftMargin=dp(gap);
        box.addView(v,lp);
    }
    @Override public void onCreate(Bundle saved){
        super.onCreate(saved);
        getWindow().setStatusBarColor(BG); getWindow().setNavigationBarColor(BG);
        root=new LinearLayout(this); root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(BG);
        root.setOnApplyWindowInsetsListener((v,in)->{
            v.setPadding(dp(20)+in.getSystemWindowInsetLeft(),dp(8)+in.getSystemWindowInsetTop(),
                dp(20)+in.getSystemWindowInsetRight(),dp(18)+in.getSystemWindowInsetBottom());
            return in;
        });
        setContentView(root);
        scanner();
        if(!allowed() && saved==null) ask();
    }
    private void panelHelp(){
        new android.app.AlertDialog.Builder(this).setTitle("加入快捷面板")
            .setMessage("從螢幕頂端往下滑，展開快捷面板。點選「編輯」或鉛筆圖示，將「輕掃」拖到常用區，再按完成。")
            .setPositiveButton("知道了",null).show();
    }
    private void addTile(){
        if(Build.VERSION.SDK_INT<33){panelHelp(); return;}
        try{
            ComponentName service=new ComponentName(this,ScanTile.class);
            int icon=getPackageManager().getServiceInfo(service,0).icon;
            getSystemService(StatusBarManager.class).requestAddTileService(
                service,"輕掃",Icon.createWithResource(this,icon),getMainExecutor(),code->{
                    if(isFinishing()||isDestroyed())return;
                    if(code==StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_ADDED)toast("已加入快捷面板");
                    else if(code==StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_ALREADY_ADDED)toast("輕掃已在快捷面板中");
                    else if(code!=StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_NOT_ADDED)panelHelp();
                });
        }catch(Exception e){panelHelp();}
    }
    @Override protected void onNewIntent(Intent intent){
        super.onNewIntent(intent);
        if(!ScanTile.SCAN.equals(intent.getAction()))return;
        imageRequest++;
        busy=false;
        if(result!=null)scanner();
        else {paused=false; failed=false; start();}
    }
    private int imageRequest;
    private void privacy(){
        try(java.io.BufferedReader reader=new java.io.BufferedReader(
                new java.io.InputStreamReader(getAssets().open("privacy.txt"),"UTF-8"))){
            StringBuilder text=new StringBuilder();
            for(String line;(line=reader.readLine())!=null;)text.append(line).append('\n');
            new android.app.AlertDialog.Builder(this).setMessage(text)
                .setPositiveButton("關閉",null).show();
        }catch(java.io.IOException e){toast("無法讀取隱私權政策");}
    }
    void scanner(){
        result=null; failed=false; paused=false;
        root.removeAllViews();
        LinearLayout head=new LinearLayout(this);
        head.setGravity(Gravity.CENTER_VERTICAL);
        ImageView logo=new ImageView(this); logo.setImageResource(getApplicationInfo().icon);
        logo.setContentDescription("關於輕掃與隱私權政策");
        logo.setFocusable(true);
        logo.setOnClickListener(v->privacy());
        logo.setPadding(dp(3),dp(3),dp(3),dp(3));
        add(head,logo,dp(48),dp(48),0,0);
        TextView title=label("輕掃",28,WHITE); title.setGravity(Gravity.START|Gravity.CENTER_VERTICAL);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        add(head,title,0,-2,1,10);
        TextView badge=button("＋ 快捷面板",PANEL,24,v->addTile());
        badge.setTextSize(14); badge.setTextColor(MINT);
        badge.setContentDescription("將輕掃加入快捷面板");
        badge.setPadding(dp(14),0,dp(14),0);
        add(head,badge,-2,dp(48),0,0);
        TextView info=button("ⓘ",PANEL,24,v->privacy());
        info.setTextSize(21);
        info.setContentDescription("隱私權政策");
        add(head,info,dp(48),dp(48),0,6);
        add(root,head,-1,dp(56),0,0);
        FrameLayout finder=new FrameLayout(this);
        finder.setBackground(shape(PANEL,44)); finder.setClipToOutline(true);
        preview=new TextureView(this); preview.setSurfaceTextureListener(this);
        finder.addView(preview);
        finder.addView(new View(this){
            final Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);
            @Override protected void onDraw(Canvas c){
                float x=getWidth()/2f,y=getHeight()/2f,r=Math.min(x,y)*0.82f;
                p.setStrokeWidth(dp(5)); p.setStrokeCap(Paint.Cap.ROUND);
                p.setStyle(Paint.Style.STROKE); p.setColor(MINT);
                float a=Math.min(dp(24),r/3),b=a*1.85f;
                for(int i=0;i<4;i++){
                    c.drawLine(x-r+b,y-r,x-r+a,y-r,p);
                    c.drawArc(x-r,y-r,x-r+2*a,y-r+2*a,180,90,false,p);
                    c.drawLine(x-r,y-r+a,x-r,y-r+b,p);
                    c.rotate(90,x,y);
                }
            }
        });
        add(root,finder,-1,0,1,14);
        status=label("",15,WHITE);
        status.setOnClickListener(v->{
            if(busy)return;
            if(!allowed()){
                if(requested&&!shouldShowRequestPermissionRationale(CAMERA))
                    startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,Uri.parse("package:"+getPackageName())));
                else ask();
            }else if(failed||paused){failed=false; paused=false; start();}
            else focus();
        });
        finder.setOnClickListener(v->status.performClick());
        add(root,status,-1,dp(64),0,0);
        LinearLayout actions=new LinearLayout(this);
        flash=button("手電筒",LILAC,32,v->light());
        add(actions,flash,0,-1,1.23f,0);
        add(actions,button("選取圖片",PANEL,20,v->pick()),0,-1,1,8);
        add(root,actions,-1,dp(64),0,0);
        disabled();
        if(active) start();
    }
    boolean allowed(){return checkSelfPermission(CAMERA)==0;}
    void ask(){requested=true; requestPermissions(new String[]{CAMERA},1);}
    @Override public void onRequestPermissionsResult(int code,String[] p,int[] grants){start();}
    @Override public void onResume(){super.onResume(); active=true; start();}
    @Override public void onPause(){active=false; stop(); super.onPause();}
    @Override public void onDestroy(){worker.shutdownNow();super.onDestroy();}
    public void onSurfaceTextureAvailable(SurfaceTexture s,int w,int h){start();}
    public void onSurfaceTextureSizeChanged(SurfaceTexture s,int w,int h){transform();}
    public void onSurfaceTextureUpdated(SurfaceTexture s){}
    public boolean onSurfaceTextureDestroyed(SurfaceTexture s){if(preview!=null&&s==preview.getSurfaceTexture())stop();return true;}
    void disabled(){
        if(flash==null)return;
        flash.setEnabled(false); flash.setAlpha(.42f); flash.setText("手電筒"); torch=false;
    }
    final Runnable idle=()->{
        if(camera!=null){
            stop(); paused=true;
            status.setText("已暫停省電，點此繼續掃描");
        }
    };
    void resetTimer(){
        main.removeCallbacks(idle);
        main.postDelayed(idle,60000);
    }
    @Override public void onUserInteraction(){
        super.onUserInteraction();
        if(camera!=null)resetTimer();
    }
    void stop(){
        main.removeCallbacks(idle);
        buffer=null;
        main.removeCallbacks(next);
        Camera old=camera; camera=null;
        if(old!=null){
            try{old.setPreviewCallbackWithBuffer(null);old.stopPreview();}catch(RuntimeException ignored){}
            old.release();
        }
        disabled();
        getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
    }
    void error(){
        stop(); failed=true; status.setText("相機無法使用，點此重試");
    }
    void start(){
        if(!active||result!=null||camera!=null||failed||paused)return;
        if(busy){status.setText("正在辨識圖片…");return;}
        if(!allowed()){
            status.setText(requested&&!shouldShowRequestPermissionRationale(CAMERA)?"點此前往設定開啟相機權限":"點此允許使用相機");
            return;
        }
        if(!preview.isAvailable())return;
        try{
            Camera.CameraInfo info=new Camera.CameraInfo();
            int id=0;
            for(;id<Camera.getNumberOfCameras();id++){
                Camera.getCameraInfo(id,info);
                if(info.facing==Camera.CameraInfo.CAMERA_FACING_BACK)break;
            }
            camera=Camera.open(id);
            int angle=(info.orientation-getWindowManager().getDefaultDisplay().getRotation()*90+360)%360;
            swap=angle%180!=0;
            camera.setDisplayOrientation(angle);
            Camera.Parameters p=camera.getParameters();
            double best=Double.MAX_VALUE;
            for(Camera.Size s:p.getSupportedPreviewSizes()){
                double score=Math.abs(Math.min(s.width,s.height)-720)+0.06*Math.max(s.width,s.height);
                if(score<best){best=score;width=s.width;height=s.height;}
            }
            p.setPreviewSize(width,height); p.setPreviewFormat(ImageFormat.NV21);
            if(p.getSupportedFocusModes().contains("continuous-picture"))p.setFocusMode("continuous-picture");
            camera.setParameters(p);
            List<String> modes=p.getSupportedFlashModes();
            if(modes!=null&&modes.contains("torch")){flash.setEnabled(true);flash.setAlpha(1);}
            transform();
            camera.setPreviewTexture(preview.getSurfaceTexture());
            camera.setErrorCallback((e,c)->{if(c==camera)error();});
            camera.setPreviewCallbackWithBuffer(this::decode);
            camera.startPreview();
            buffer=new byte[width*height*3/2];
            camera.addCallbackBuffer(buffer);
            resetTimer();
            status.setText("將 QR Code 或條碼對準框內");
            getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        }catch(Exception e){error();}
    }
    void transform(){
        if(camera==null)return;
        float w=preview.getWidth(),h=preview.getHeight();
        float aspect=swap?(float)height/width:(float)width/height;
        Matrix m=new Matrix();
        m.setScale(Math.max(1,aspect*h/w),Math.max(1,w/(aspect*h)),w/2,h/2);
        preview.setTransform(m);
    }
    void focus(){
        if(camera==null)return;
        try{ camera.cancelAutoFocus(); camera.autoFocus((ok,c)->{
            if(c==camera)try{c.cancelAutoFocus();}catch(RuntimeException ignored){}
        }); }catch(RuntimeException ignored){}
    }
    void light(){
        if(camera==null)return;
        try{
            Camera.Parameters p=camera.getParameters();
            p.setFlashMode(torch?"off":"torch");camera.setParameters(p);torch=!torch;
            flash.setText(torch?"關閉手電筒":"手電筒");
        }catch(RuntimeException e){toast("無法切換手電筒");}
    }
    byte[] buffer;
    final Runnable next=()->{
        if(camera!=null)try{camera.addCallbackBuffer(buffer);}catch(RuntimeException e){error();}
    };
    void decode(byte[] data,Camera c){
        if(c!=camera)return;
        if(data==null||data.length<width*height){error();return;}
        int w=width,h=height;
        boolean rotate=swap, invert=++frames%6==0;
        worker.execute(()->{
            Result r=decoder.frame(data,w,h,rotate,invert);
            main.post(()->{
                if(c!=camera)return;
                if(r!=null)show(r);else main.postDelayed(next,140);
            });
        });
    }
    void toast(String s){Toast.makeText(this,s,Toast.LENGTH_SHORT).show();}
    void pick(){
        if(busy)return;
        try{startActivityForResult(new Intent(Intent.ACTION_GET_CONTENT).setType("image/*").addCategory(Intent.CATEGORY_OPENABLE),2);}
        catch(ActivityNotFoundException e){toast("找不到圖片選擇器");}
    }
    @Override protected void onActivityResult(int request,int code,Intent intent){
        super.onActivityResult(request,code,intent);
        if(request!=2||code!=RESULT_OK||intent==null||intent.getData()==null)return;
        stop(); paused=false; failed=false; busy=true;
        int requestId=++imageRequest;
        Uri uri=intent.getData();
        worker.execute(()->{
            Result found=fromFile(uri);
            main.post(()->{
                if(isDestroyed()||requestId!=imageRequest)return;
                busy=false;
                if(found!=null)show(found);
                else {toast("無法辨識，請選擇更清晰的圖片");start();}
            });
        });
    }
    Result fromFile(Uri uri){
        if(!"content".equals(uri.getScheme()))return null;
        try{
            BitmapFactory.Options opt=new BitmapFactory.Options();
            opt.inJustDecodeBounds=true;
            try(InputStream in=getContentResolver().openInputStream(uri)){BitmapFactory.decodeStream(in,null,opt);}
            if(opt.outWidth<1||opt.outHeight<1)return null;
            opt.inJustDecodeBounds=false; opt.inSampleSize=1;
            while(Math.max(opt.outWidth,opt.outHeight)/opt.inSampleSize>1440)opt.inSampleSize*=2;
            Bitmap b;
            try(InputStream in=getContentResolver().openInputStream(uri)){b=BitmapFactory.decodeStream(in,null,opt);}
            if(b==null)return null;
            int w=b.getWidth(),h=b.getHeight();
            byte[] matrix=new byte[w*h];
            int[] row=new int[w];
            try{
                for(int y=0;y<h;y++){
                    b.getPixels(row,0,w,0,y,w,1);
                    Decoder.grayRow(row,matrix,y*w);
                }
            }finally{b.recycle();}
            LuminanceSource src=new PlanarYUVLuminanceSource(matrix,w,h,0,0,w,h,false);
            Result r=decoder.read(src);
            if(r==null)r=decoder.read(src.invert());
            if(r!=null)return r;
            byte[] turned=new byte[matrix.length];
            for(int y=0;y<h;y++)for(int x=0;x<w;x++)turned[x*h+h-1-y]=matrix[y*w+x];
            return decoder.read(new PlanarYUVLuminanceSource(turned,h,w,0,0,h,w,false));
        }catch(Exception e){return null;}
    }
    void show(Result r){
        stop(); result=r;
        preview.setSurfaceTextureListener(null);
        preview=null;
        flash=null;
        status=null;
        root.removeAllViews();
        String value=r.getText();
        Uri uri=Uri.parse(value).normalizeScheme();
        boolean link=("https".equals(uri.getScheme())||"http".equals(uri.getScheme()))&&
            uri.getHost()!=null&&!uri.getHost().isEmpty()&&uri.getUserInfo()==null;
        add(root,label(link?"已掃到網址":"掃描成功",30,WHITE),-1,dp(68),0,0);
        TextView type=label(r.getBarcodeFormat().toString().replace('_',' '),14,MINT);
        add(root,type,-1,-2,0,0);
        ScrollView scroll=new ScrollView(this);scroll.setBackground(shape(PANEL,32));
        TextView content=label(value,19,WHITE);content.setTextIsSelectable(true);
        content.setGravity(Gravity.START);content.setPadding(dp(22),dp(24),dp(22),dp(24));
        scroll.addView(content);
        add(root,scroll,-1,0,1,20);
        LinearLayout row=new LinearLayout(this);
        add(row,button("複製內容",PANEL,20,v->{
            getSystemService(ClipboardManager.class).setPrimaryClip(ClipData.newPlainText("輕掃",value));
            if(Build.VERSION.SDK_INT<33)toast("已複製");
        }),0,-1,1,0);
        if(link)add(row,button("開啟網址",MINT,20,v->{
            try{startActivity(new Intent(Intent.ACTION_VIEW,uri).addCategory(Intent.CATEGORY_BROWSABLE));}
            catch(RuntimeException e){toast("無法開啟網址");}
        }),0,-1,1,8);
        add(root,row,-1,dp(56),0,16);
        add(root,button("再掃一次",LILAC,32,v->scanner()),-1,dp(64),0,10);
        root.getChildAt(0).animate().translationYBy(dp(4)).setDuration(220).start();
    }
    @Override public void onBackPressed(){if(result!=null)scanner();else super.onBackPressed();}
}
