package com.myles.cijian;

import android.content.Context;
import android.graphics.*;
import android.view.View;

/** Original miniature woodblock landscape. Rebuild the drawing only on a size change. */
final class Folio extends android.widget.FrameLayout {
    private final boolean night=Ui.DARK, mono=Ui.MONO, review;
    private final int tint=Ui.ACCENT;
    final int sky;
    private final Picture plate=new Picture();
    private final Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path=new Path();

    public Folio(Context c){this(c,false);}
    Folio(Context c,boolean review){
        super(c);
        this.review=review;
        sky=Ui.sky();
        setWillNotDraw(false);
    }

    @Override protected void onSizeChanged(int w,int h,int oldw,int oldh){
        if(w<1||h<1)return;
        Canvas canvas=plate.beginRecording(w,h);
        canvas.drawColor(sky);
        // The open sky at the left is reserved for type. The horizon is anchored to the right.
        float sceneWidth=Math.min(w*.53f,h*1.66f);
        float height=Math.min(h,sceneWidth*.90f);
        canvas.translate(w-sceneWidth,h-height);
        canvas.scale(sceneWidth/180,height/130f);
        paint.setStyle(Paint.Style.FILL);
        scene(canvas);
        plate.endRecording();
    }
    @Override protected void onDraw(Canvas canvas){
        if(android.os.Build.VERSION.SDK_INT>=28||!canvas.isHardwareAccelerated()){int save=canvas.save();plate.draw(canvas);canvas.restoreToCount(save);}
        else{
            float width=Math.min(getWidth()*.53f,getHeight()*1.66f);
            int restore=canvas.save();
            canvas.drawColor(sky);
            float height=Math.min(getHeight(),width*.90f);
            canvas.translate(getWidth()-width,getHeight()-height);
            canvas.scale(width/180,height/130f);
            scene(canvas);
            canvas.restoreToCount(restore);
        }
    }
    private void polygon(Canvas c,int color,float... pts){
        paint.setColor(color);path.rewind();path.moveTo(pts[0],pts[1]);
        for(int i=2;i<pts.length;i+=2)path.lineTo(pts[i],pts[i+1]);
        path.close();c.drawPath(path,paint);
    }
    private void line(Canvas c,int color,float x,float y,float dx,float dy){
        paint.setColor(color);c.drawRoundRect(x,y,x+dx,y+dy,dy/2,dy/2,paint);
    }
    private void disk(Canvas c,int color,float x,float y,float radius){
        paint.setColor(color);c.drawCircle(x,y,radius,paint);
    }
    private int ink(int day,int dark){return night?dark:day;}
    private void scene(Canvas c){
        // Limit the illustration to the same ink and paper as its surrounding controls.
        // The fixed gray steps keep depth even for saturated, white or black custom colors.
        int snow=mono?ink(0xffffffff,0xffdfdfdf):Accent.mix(0xffffffff,tint,night?.23:.045);
        int sun=mono?ink(0xffa4a4a4,0xffe6e6e6):
                Accent.mix(ink(0xfffa9770,0xffffe2b4),tint,night?.27:.16);
        int summit=Accent.mix(ink(0xffaaaaaa,0xff676767),tint,night?.24:.40);
        int shade=Accent.mix(ink(0xff707070,0xff424242),tint,night?.17:.45);
        int water=Accent.mix(ink(0xffdfdfdf,0xff303030),tint,night?.14:.20);
        int ridge=Accent.mix(ink(0xff484848,0xff171717),tint,night?.105:.48);
        int pine=Accent.mix(ink(0xff161616,0xff090909),tint,night?.055:.29);
        // Round sun or moon, high strips of cloud and migrating birds.
        int restore=c.save();
        float artWidth=Math.max(1,Math.min(getWidth()*.53f,getHeight()*1.66f));
        float stretch=(Math.min(getHeight(),artWidth*.90f)/130f)/(artWidth/180);
        c.translate(128,34);c.scale(Math.min(stretch,1),Math.min(1/stretch,1));
        disk(c,Accent.mix(sun,sky,.77),0,0,21);
        disk(c,sun,0,0,18);
        if(night){
            disk(c,mono?0x22888888:0x22df9455,7,-4,4);disk(c,mono?0x22888888:0x22df9455,2,-10,2);
        }
        c.restoreToCount(restore);
        int mist=Accent.mix(sky,snow,night?.18:.84);
        line(c,mist,128,40,48,2);line(c,mist,144,36,20,1.6f);
        line(c,mist,44,51,49,2);line(c,mist,52,48,23,1.5f);
        if(night){
            for(int i=0;i<9;i++)disk(c,mono?0x99ffffff:0x99fff3bf,40+(i*47)%138,6+(i*13)%28,i%3==0?.85f:.45f);
        }else{
            bird(c,67,30,1);bird(c,83,22,.72f);bird(c,54,25,.55f);
        }
        polygon(c,Accent.mix(summit,sky,.62),0,92,34,82,46,76,52,77,69,70,140,67,169,52,180,55,180,96);
        // Snow cap and facets of Mt Fuji.
        polygon(c,summit,15,90,46,79,71,66,88,51,94,44,103,44,119,60,141,73,171,86,180,91);
        polygon(c,shade,97,47,103,44,119,60,141,73,171,86,173,91,126,84,112,73,123,83,101,65);
        polygon(c,Accent.mix(summit,snow,.22),52,81,85,59,72,73,94,54,84,69);
        polygon(c,snow,71,66,87,51,94,43,98,44,103,43,119,60,125,64,108,56,111,62,100,53,102,62,96,55,88,64,90,57,82,63,84,58);
        polygon(c,Accent.mix(ridge,sky,.42),0,93,30,83,46,81,66,83,82,78,96,74,116,78,126,76,145,72,180,76,180,97);
        polygon(c,ridge,45,94,84,88,105,82,119,83,129,80,138,81,158,72,179,69,182,94);
        // Water, morning mist, and glints.
        polygon(c,water,-16,91,180,91,180,130,-16,130);
        int glint=Accent.mix(water,snow,night?.29:.68);
        for(int i=0;i<11;i++)line(c,glint,5+(i*41)%141,94+(i*53)%35,6+(i*3)%18,i%4==1?1.2f:.7f);
        line(c,glint,9,90,88,2);line(c,glint,52,88,30,1);
        for(int i=0;i<3;i++)line(c,Accent.mix(sun,water,.42),123+(i%2)*4,94+i*4,11-i,1.2f);
        polygon(c,pine,112,100,132,96,151,95,168,90,181,87,181,102);
        for(int x=139;x<=182;x+=4)fir(c,x,97-(x-140)*.14f,6+(x*7)%10,pine);
        if(review) shrine(c,128,94,0.86f);
        else boat(c,83,107,snow,pine);
        polygon(c,pine,104,132,125,123,141,121,147,116,167,111,179,106,182,104,181,132);
        for(int i=0;i<11;i++)fir(c,137+i*5,124-i*1.6f,6+(i*17)%14,pine);
        fir(c,172,114,42,pine);fir(c,159,116,28,pine);fir(c,165,116,34,pine);
        // Feather the left edge, without placing text directly on any detailed shapes.
        paint.setShader(new LinearGradient(-18,0,58,0,new int[]{sky,sky,sky&0xffffff},
                new float[]{0,.36f,1},Shader.TileMode.CLAMP));
        c.drawRect(-20,0,59,131,paint);paint.setShader(null);
    }
    private void bird(Canvas c,float x,float y,float size){
        int save=c.save();c.translate(x,y);c.scale(size,size);
        paint.setColor(Accent.mix(0xff454545,tint,.35));paint.setStyle(Paint.Style.STROKE);paint.setStrokeWidth(1.2f);paint.setStrokeCap(Paint.Cap.ROUND);
        path.rewind();path.moveTo(-5,-1.8f);path.quadTo(-2,-2,0,1);path.quadTo(2,-3,6,-3);c.drawPath(path,paint);
        paint.setStyle(Paint.Style.FILL);c.restoreToCount(save);
    }
    private void fir(Canvas c,float x,float y,float h,int color){
        float w=h*.18f;
        polygon(c,color,x,y-h,x+w*.7f,y-h*.56f,x+w*.38f,y-h*.59f,x+w,y-h*.29f,
                x+w*.54f,y-h*.33f,x+w*1.2f,y,x-w*1.2f,y,x-w*.54f,y-h*.33f,
                x-w,y-h*.29f,x-w*.38f,y-h*.59f,x-w*.7f,y-h*.56f);
    }
    private void boat(Canvas c,int x,int y,int sail,int hull){
        polygon(c,hull,x-11,y-2,x+11,y-2,x+7,y+1,x-7,y+1);
        polygon(c,sail,x-1,y-21,x-1,y-3,x-9,y-3);
        polygon(c,mono?ink(0xff545454,0xff9f9f9f):Accent.mix(0xfff49a67,tint,.22),x+1,y-17,x+8,y-3,x+1,y-3);
        line(c,mono?0x80ffffff:0x80fdf7e5,x-5,y+3,11,1);
    }
    private void shrine(Canvas c,int x,int y,float s){
        int r=c.save();c.translate(x,y);c.scale(s,s);
        int red=mono?ink(0xff202020,0xffc7c7c7):Accent.mix(ink(0xffa03723,0xffffc194),tint,.24);
        polygon(c,red,-11,2,-9,-24,-6,-24,-7,2);
        polygon(c,red,11,2,9,-24,6,-24,7,2);
        line(c,red,-15,-24,30,3);line(c,red,-13,-17,26,2.6f);
        polygon(c,Accent.mix(0xff161616,tint,.16),-19,-28,-10,-26,10,-26,19,-28,16,-24,-16,-24);
        line(c,red,-1.5f,-23,3,8);c.restoreToCount(r);
    }
}