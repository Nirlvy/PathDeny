package io.github.nirlvy.pathdeny;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.*;
import android.graphics.drawable.*;
import android.view.View;
import android.view.animation.DecelerateInterpolator;
import android.widget.Switch;

/** Lightweight translucent materials with a shared background for each theme and orientation. */
final class Glass {
    static final int CARD=1, HERO=2, TRACK=3, SELECTED=4, BUTTON=5, BLUE=6, DIALOG=7, BLUE_MIST=8, FIELD=9;
    static int alpha(int c,int a){return (c&0xffffff)|(a<<24);}
    static abstract class Layer extends Drawable {
        final Paint p=new Paint(Paint.ANTI_ALIAS_FLAG|Paint.DITHER_FLAG|Paint.FILTER_BITMAP_FLAG);
        @Override public int getOpacity(){return PixelFormat.TRANSLUCENT;}
        @Override public void setColorFilter(ColorFilter filter){p.setColorFilter(filter);invalidateSelf();}
        @Override public void setAlpha(int a){p.setAlpha(a);invalidateSelf();}
    }
    static final class Sky extends Layer {
        private static final Bitmap[] CACHE=new Bitmap[4];
        final boolean night;
        private Bitmap bitmap;
        private boolean landscape;
        Sky(boolean night){this.night=night;}
        private static void light(Canvas c,Paint p,float x,float y,float rx,float ry,int color,float angle){
            int save=c.save();
            c.translate(x,y);c.rotate(angle);c.scale(rx,ry);
            p.setShader(new RadialGradient(0,0,1,new int[]{color,alpha(color,Color.alpha(color)*2/3),alpha(color,0)},new float[]{0f,.46f,1},Shader.TileMode.CLAMP));
            c.drawRect(-1,-1,1,1,p);c.restoreToCount(save);
        }
        private static void curve(Canvas c,Paint p,int color,float blur,float sx,float sy,float x1,float y1,float x2,float y2,float ex,float ey,float width){
            Path path=new Path();path.moveTo(sx,sy);path.cubicTo(x1,y1,x2,y2,ex,ey);
            p.setShader(null);p.setColor(color);p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(width);
            p.setMaskFilter(new BlurMaskFilter(blur,BlurMaskFilter.Blur.NORMAL));c.drawPath(path,p);
            p.setMaskFilter(null);p.setStyle(Paint.Style.FILL);p.setColor(Color.WHITE);
        }
        private static synchronized Bitmap background(boolean night,boolean landscape){
            int index=(night?2:0)+(landscape?1:0);
            if(CACHE[index]!=null)return CACHE[index];
            int w=landscape?480:324,h=landscape?300:646;
            Bitmap bitmap=Bitmap.createBitmap(w,h,Bitmap.Config.ARGB_8888);Canvas c=new Canvas(bitmap);
            Paint p=new Paint(Paint.ANTI_ALIAS_FLAG|Paint.DITHER_FLAG);
            c.scale(w/400f,h/840f);
            c.drawColor(night?0xff111626:0xfff0f4fb);
            light(c,p,352,61,340,225,night?0xff16467b:0xff8ecaFF,-19);
            light(c,p,33,2,288,179,night?0xff17233a:0xfff4fbff,0);
            light(c,p,28,251,256,176,night?0xcc253c6d:0xe7bedaff,-28);
            light(c,p,404,329,294,244,night?0xb739305f:0xded4c9ff,17);
            light(c,p,128,540,283,260,night?0xff0f1725:0xffeef5ff,5);
            light(c,p,353,655,272,178,night?0xb2253b61:0xa4bfdeff,-34);
            light(c,p,-56,868,352,208,night?0xd632315d:0xd3d6d1ff,-28);
            light(c,p,358,854,197,127,night?0xe7152a45:0xffe5f7ff,0);
            curve(c,p,night?0x801144aa:0x9e548fff,41,462,-39,213,115,341,100,28,255,79);
            curve(c,p,night?0x604585d9:0xc6e4ffff,14,488,-32,246,27,342,219,-55,257,27);
            curve(c,p,night?0x323096fc:0xc6ffffff,9,459,5,275,44,328,207,-61,271,8);
            curve(c,p,night?0x442c5bb3:0x5699baff,39,-90,806,163,585,283,801,512,484,75);
            curve(c,p,night?0x382484d4:0xbeffffff,18,-48,799,177,611,229,824,479,491,25);
            curve(c,p,night?0x427055ac:0x6ec9adfc,25,64,890,244,664,273,833,501,669,67);
            CACHE[index]=bitmap;return bitmap;
        }
        @Override public void draw(Canvas c){
            Rect r=getBounds();if(r.isEmpty())return;
            boolean wide=r.width()>r.height();
            if(bitmap==null||landscape!=wide){landscape=wide;bitmap=background(night,wide);}
            c.drawBitmap(bitmap,null,r,p);
        }
    }
    static final class Panel extends Layer {
        final float radius,unit;
        final boolean night;
        final int kind;
        final RectF rect=new RectF();
        final Paint edge=new Paint(Paint.ANTI_ALIAS_FLAG|Paint.DITHER_FLAG);
        final Paint shine=new Paint(Paint.ANTI_ALIAS_FLAG|Paint.DITHER_FLAG);
        int[] colors;
        Panel(boolean dark,float density,int style,float round){
            night=dark;unit=density;kind=style;radius=round*unit;
            switch(style){
                case HERO: palette(0xdcffffff,0x9beffcFF,0x8df1f0ff, 0xc3304669,0xac213557,0x9622274d);break;
                case TRACK: palette(0x6bbed0e9,0x6fbecfea,0x79c5d3ed, 0x7d0a1022,0x87141e35,0x890b1020);break;
                case SELECTED: palette(0xffffffff,0xf4ffffff,0xe0f6f9ff, 0xd6546585,0xdf364568,0xe2374260);break;
                case BLUE: palette(0xff2269d7,0xff1763d2,0xff1255c0, 0xff276acb,0xff1a60cd,0xff1656c1);break;
                case BLUE_MIST: palette(0xabf6fcff,0x94e6f3ff,0x98e4eaff, 0x9d305489,0xa4274274,0x81304878);break;
                case BUTTON: palette(0xe4ffffff,0xc6ffffff,0xa9f5faff, 0xc9435271,0xb7354362,0xb4212f4f);break;
                case DIALOG: palette(0xffffffff,0xfff6faff,0xffeaf1ff, 0xff323d55,0xff252e43,0xff1c2438);break;
                case FIELD: palette(0xb3e3e9f6,0xaadce6fa,0xaae1ebff, 0x940a1428,0x8e0a1426,0x8d162238);break;
                default: palette(0xd4ffffff,0xaeffffff,0x9bedf6ff, 0xc9303b55,0xb3222e45,0xae202941);
            }
        }
        private void palette(int l1,int l2,int l3,int d1,int d2,int d3){colors=night?new int[]{d1,d2,d3}:new int[]{l1,l2,l3};}
        @Override protected void onBoundsChange(Rect bounds){
            if(bounds.isEmpty())return;
            float w=bounds.width(),h=bounds.height(),x=bounds.left,y=bounds.top;
            float stroke=Math.max(1f,unit*(kind==HERO?1.07f:.8f));
            rect.set(bounds);rect.inset(stroke/2,stroke/2);
            p.setShader(new LinearGradient(x,y,x+w*.47f,y+h,colors,new float[]{0,.53f,1},Shader.TileMode.CLAMP));
            edge.setStyle(Paint.Style.STROKE);edge.setStrokeWidth(stroke);
            int hi=kind==BLUE?0x76ffffff:night?0x69e9f9ff:0xffffffff;
            int low=night?0x0c9cbcff:0x4880a6db;
            edge.setShader(new LinearGradient(x,y,x+w*.78f,y+h*.7f,new int[]{hi,alpha(hi,night?43:153),low,alpha(hi,night?30:201)},new float[]{0,.35f,.74f,1},Shader.TileMode.CLAMP));
            shine.setShader(new RadialGradient(x+w*.85f,y-h*.32f,Math.max(1,h*1.1f),
                 kind==HERO?(night?0x7069baff:0x9066bcff):0x30e2ffff,0x00e2ffff,Shader.TileMode.CLAMP));
        }
        @Override public void draw(Canvas c){
            if(rect.isEmpty())return;
            float r=Math.min(radius,rect.height()/2);
            c.drawRoundRect(rect,r,r,p);
            if(kind==HERO||kind==BLUE)c.drawRoundRect(rect,r,r,shine);
            c.drawRoundRect(rect,r,r,edge);
        }
        @Override public void getOutline(Outline out){out.setRoundRect(getBounds(),Math.min(radius,getBounds().height()/2f));out.setAlpha(.7f);}
    }
    static final class Toggle extends Switch{
        private final Paint ink=new Paint(Paint.ANTI_ALIAS_FLAG);
        private final float unit;
        private final boolean night;
        private float fraction;
        private ValueAnimator animator;
        Toggle(Context c,boolean isDark){
            super(c);night=isDark;unit=getResources().getDisplayMetrics().density;
            setBackground(null);setShowText(false);
            setSwitchMinWidth(Math.round(46*unit));
            setMinHeight(Math.round(48*unit));setMinWidth(Math.round(50*unit));
            fraction=isChecked()?1:0;
        }
        @Override public void onMeasure(int widthSpec,int heightSpec){
            int width=Math.max(getSuggestedMinimumWidth(),Math.round(46*unit)+getPaddingLeft()+getPaddingRight());
            int height=Math.max(getSuggestedMinimumHeight(),Math.round(27*unit)+getPaddingTop()+getPaddingBottom());
            super.onMeasure(widthSpec,heightSpec);
            setMeasuredDimension(resolveSize(width,widthSpec),resolveSize(height,heightSpec));
        }
        @Override public void setChecked(boolean on){
            super.setChecked(on);float dest=isChecked()?1:0;
            if(animator!=null)animator.cancel();
            if(fraction==dest||!isLaidOut()||!isAttachedToWindow()||!ValueAnimator.areAnimatorsEnabled()){
                fraction=dest;invalidate();return;
            }
            animator=ValueAnimator.ofFloat(fraction,dest);animator.setDuration(190);
            animator.setInterpolator(new DecelerateInterpolator(1.7f));
            animator.addUpdateListener(a->{fraction=(float)a.getAnimatedValue();invalidate();});animator.start();
        }
        @Override protected void onDetachedFromWindow(){
            if(animator!=null)animator.cancel();fraction=isChecked()?1:0;super.onDetachedFromWindow();
        }
        @Override protected void onDraw(Canvas c){
            int save=c.save();c.translate(getWidth()/2f,getHeight()/2f);c.scale(unit,unit);
            float t=fraction;
            boolean enabled=isEnabled();
            ink.setColor(enabled?(night?0xff556078:0xffbdc8db):(night?0xff3d4351:0xffd6ddea));
            c.drawRoundRect(-23,-13.5f,23,13.5f,14,14,ink);
            ink.setColor(alpha(0xff1677ff,(int)((enabled?255:100)*t)));c.drawRoundRect(-23,-13.5f,23,13.5f,14,14,ink);
            ink.setColor(0x22ffffff);c.drawRoundRect(-21,-12.5f,21,-1f,13,13,ink);
            float pos=9.5f*(t*2-1);if(getLayoutDirection()==View.LAYOUT_DIRECTION_RTL)pos=-pos;
            float r=enabled&&isPressed()?11.6f:10.8f;
            ink.setColor(0x30375186);c.drawCircle(pos,.75f,r+.6f,ink);
            ink.setColor(enabled?Color.WHITE:night?0xffaeb5c4:0xfff4f6fa);c.drawCircle(pos,0,r,ink);c.restoreToCount(save);
        }
    }
}
