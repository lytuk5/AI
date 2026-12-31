package vn.jovi.assistant;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.drawable.GradientDrawable;
import android.os.SystemClock;
import android.os.PowerManager;
import android.view.View;
import android.view.animation.DecelerateInterpolator;
import android.widget.LinearLayout;

/** A top-centred voice surface. Its entire outline stays within the OS safe area. */
class WakeIsland extends LinearLayout {
    static final int INK = 0xfff4fbff, SUBTLE = 0xffccdeec, CYAN = 0xff8afff0;
    private final float d;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path outline = new Path();
    private final RectF box = new RectF();
    private final boolean motion;
    private boolean compact, split;
    void splitWave(boolean separate) { split = separate; invalidate(); }
    private LinearGradient glass, edge;
    private RadialGradient glint;

    WakeIsland(Context display) {
        super(display);
        d = getResources().getDisplayMetrics().density;
        PowerManager power = display.getSystemService(PowerManager.class);
        motion = ValueAnimator.areAnimatorsEnabled() && !AssistantProfile.read(display).getReduceMotion()
                && (power == null || !power.isPowerSaveMode());
        setWillNotDraw(false);
        setOrientation(VERTICAL);
        setClipChildren(false);
    }

    boolean motion() { return motion; }

    void size(boolean small) {
        compact = small;
        int inset = Math.round(d * (small ? 5 : 9));
        setPadding(inset, Math.round(d * (small ? 3 : 2)), inset, Math.round(d * (small ? 3 : 9)));
        updateShape(getWidth(), getHeight());
        invalidate();
    }

    void emerge(boolean initial) {
        if (!motion) return;
        animate().cancel();
        setPivotX(getWidth() / 2f);
        setPivotY(0);
        setScaleX(initial ? .62f : .88f);
        setScaleY(initial ? .48f : .88f);
        setAlpha(initial ? .48f : .85f);
        setTranslationY(initial ? -5 * d : 0);
        animate().alpha(1).scaleX(1).scaleY(1).translationY(0)
                .setDuration(initial ? 240 : 175).setInterpolator(new DecelerateInterpolator(1.6f)).start();
    }

    @Override protected void onSizeChanged(int w, int h, int oldW, int oldH) {
        super.onSizeChanged(w,h,oldW,oldH);
        updateShape(w,h);
    }

    private void updateShape(int w, int h) {
        if (w <= 0 || h <= 0) return;
        float m = w / 2f, top = 17 * d, r = 23 * d, pad = 1.6f * d;
        outline.reset();
        if (compact || w < d * 232 || h < d * 60) {
            box.set(pad,pad,w-pad,h-pad);
            outline.addRoundRect(box, h * .49f, h * .49f, Path.Direction.CW);
        } else {
            // Two tangent shoulders connect the live waveform to the rest of the surface.
            outline.moveTo(pad,top + r);
            outline.quadTo(pad,top,pad+r,top);
            outline.lineTo(m-79*d,top);
            outline.cubicTo(m-55*d,top,m-67*d,pad,m-43*d,pad);
            outline.lineTo(m+43*d,pad);
            outline.cubicTo(m+67*d,pad,m+55*d,top,m+79*d,top);
            outline.lineTo(w-pad-r,top);
            outline.quadTo(w-pad,top,w-pad,top+r);
            outline.lineTo(w-pad,h-pad-r);
            outline.quadTo(w-pad,h-pad,w-pad-r,h-pad);
            outline.lineTo(pad+r,h-pad);
            outline.quadTo(pad,h-pad,pad,h-pad-r);
            outline.close();
        }
        glass = new LinearGradient(0,0,w,h*.85f, new int[]{0xf311424b,0xf616303e,0xf71d2a3d,0xf935304b},
                new float[]{0,.4f,.74f,1},Shader.TileMode.CLAMP);
        edge = new LinearGradient(0,h*.08f,w,h*.58f,new int[]{0xb74cdbc9,0xe092f9e9,0x694bbacb,0x9880aabe,0xb6b492fc},
                new float[]{0,.12f,.49f,.75f,1},Shader.TileMode.CLAMP);
        glint = new RadialGradient(m,top,101*d,0x4334ccc9,Color.TRANSPARENT,Shader.TileMode.CLAMP);
    }

    @Override protected void onDraw(Canvas c) {
        super.onDraw(c);
        if (glass == null) return;
        paint.setStyle(Paint.Style.FILL);
        paint.setShader(glass);
        c.drawPath(outline,paint);
        paint.setShader(glint);
        c.drawPath(outline,paint);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(d * 1.05f);
        paint.setShader(edge);
        c.drawPath(outline,paint);
        paint.setStrokeWidth(d * 3.1f);
        paint.setAlpha(32);
        c.drawPath(outline,paint);
        paint.setAlpha(255);
        paint.setShader(null);
        if (!compact && !split && getWidth()>232*d) {
            // A discreet top capsule carries the eye toward the centre of the panel.
            float m=getWidth()/2f;
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(0xf3030a11);
            c.drawRoundRect(m-49*d,4*d,m+49*d,24*d,11*d,11*d,paint);
            paint.setColor(0xff536f77);
            c.drawRoundRect(m-15*d,13*d,m+15*d,15*d,1.2f*d,1.2f*d,paint);
            paint.setColor(0xffffffff);
        }
    }

    static GradientDrawable surface(int color, float radius, float density) {
        var bg = new GradientDrawable(GradientDrawable.Orientation.TL_BR,
                new int[]{color, (color & 0xffffff) | (Math.max(0, Color.alpha(color) - 14) << 24)});
        bg.setCornerRadius(radius * density);
        bg.setStroke(Math.max(1, Math.round(.75f * density)),0x40d5f5ff);
        return bg;
    }

    enum Icon { MOON, OPEN, MINUS, PLUS, CLOSE, MIC, ALARM, WEATHER, ASK, STOP, RETRY, SPEAKER }

    /** All shapes use the same 24-unit grid, independent of installed symbol fonts. */
    static final class Glyph extends android.graphics.drawable.Drawable {
        private final Icon kind;
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path line = new Path();
        private final int size;
        private final LinearGradient moon = new LinearGradient(4,4,20,20,
                new int[]{0xffa4fff2,0xffe3ebff,0xff9a8dff},null,Shader.TileMode.CLAMP);

        Glyph(Context context, Icon type, int dp, int color) {
            size = Math.round(dp*context.getResources().getDisplayMetrics().density);
            kind = type;
            p.setColor(color);
            p.setStrokeCap(Paint.Cap.ROUND);
            p.setStrokeJoin(Paint.Join.ROUND);
            p.setStrokeWidth(1.7f);
        }

        @Override public void draw(Canvas c) {
            var bounds = getBounds();
            c.save();
            c.translate(bounds.left,bounds.top);
            c.scale(bounds.width()/24f,bounds.height()/24f);
            p.setStyle(Paint.Style.STROKE);
            line.reset();
            switch (kind) {
                case MOON -> {
                    p.setShader(moon);
                    p.setStyle(Paint.Style.FILL);
                    line.moveTo(10,1.9f);
                    line.cubicTo(-2,4,0,21.9f,12.1f,21.9f);
                    line.cubicTo(17.4f,21.9f,21.4f,18.2f,22,13.8f);
                    line.cubicTo(14.5f,18.4f,5.7f,10.1f,10,1.9f);
                    c.drawPath(line,p);
                    star(c,15,6,4);
                    star(c,20.5f,10.2f,2);
                    star(c,21,2.8f,1.3f);
                    p.setShader(null);
                }
                case OPEN -> {
                    c.drawLine(14,5,19,5,p); c.drawLine(19,5,19,10,p); c.drawLine(19,5,13.5f,10.5f,p);
                    c.drawLine(10,19,5,19,p); c.drawLine(5,19,5,14,p); c.drawLine(5,19,10.5f,13.5f,p);
                }
                case CLOSE -> { c.drawLine(6,6,18,18,p); c.drawLine(18,6,6,18,p); }
                case PLUS, MINUS -> { c.drawLine(5,12,19,12,p); if(kind==Icon.PLUS)c.drawLine(12,5,12,19,p); }
                case MIC -> {
                    c.drawRoundRect(9,2,15,14,3,3,p);
                    c.drawArc(5,4,19,18,0,180,false,p);
                    c.drawLine(12,18,12,22,p); c.drawLine(9,22,15,22,p);
                }
                case ALARM -> {
                    c.drawCircle(12,13,8,p); c.drawLine(12,9,12,13,p); c.drawLine(12,13,15,15,p);
                    c.drawLine(2,6,6,2,p); c.drawLine(18,2,22,6,p);
                    c.drawLine(5,21,6.5f,19,p); c.drawLine(19,21,17.5f,19,p);
                }
                case WEATHER -> {
                    c.drawArc(10,3,20,13,202,185,false,p);
                    line.moveTo(7,20); line.cubicTo(0,20,1,12,6,12);
                    line.cubicTo(7,5,16,6,17,13); line.cubicTo(23,12,24,20,17,20); line.close();
                    c.drawPath(line,p);
                }
                case ASK -> {
                    c.drawCircle(12,12,9,p);
                    c.drawArc(9,6.8f,15,12,-165,255,false,p); c.drawLine(12,12,12,13.5f,p);
                    c.drawPoint(12,17,p);
                }
                case STOP -> { p.setStyle(Paint.Style.FILL); c.drawRoundRect(5,5,19,19,3,3,p); }
                case RETRY -> {
                    c.drawArc(4,4,20,20,194,306,false,p); c.drawLine(4,5,4,11,p); c.drawLine(4,11,10,11,p);
                }
                case SPEAKER -> {
                    line.moveTo(3,9); line.lineTo(7,9); line.lineTo(12,5); line.lineTo(12,19);
                    line.lineTo(7,15); line.lineTo(3,15); line.close(); c.drawPath(line,p);
                    c.drawArc(12,7,18,17,-70,140,false,p); c.drawArc(11,4,22,20,-64,128,false,p);
                }
            }
            c.restore();
        }

        private void star(Canvas c,float x,float y,float r) {
            line.reset();
            line.moveTo(x,y-r);
            line.quadTo(x,y,x+r,y); line.quadTo(x,y,x,y+r);
            line.quadTo(x,y,x-r,y); line.quadTo(x,y,x,y-r);
            c.drawPath(line,p);
        }
        @Override public int getIntrinsicHeight(){return size;}
        @Override public int getIntrinsicWidth(){return size;}
        @Override public void setAlpha(int a){p.setAlpha(a); invalidateSelf();}
        @Override public void setColorFilter(android.graphics.ColorFilter f){p.setColorFilter(f); invalidateSelf();}
        @Override public int getOpacity(){return android.graphics.PixelFormat.TRANSLUCENT;}
    }

    /** Samples only a scalar level from the current recorder. No second audio capture. */
    static final class Wave extends View {
        enum Mode { IDLE, READY, LISTEN, WORK, SPEAK }
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path curve = new Path();
        private final boolean motion;
        private final float d;
        private Mode mode = Mode.IDLE;
        private volatile float peak;
        private volatile long peakAt;
        private float envelope;
        private LinearGradient spectrum;
        private final boolean small;

        Wave(Context display, boolean motion, boolean small) {
            super(display);
            this.motion = motion;
            this.small = small;
            d = getResources().getDisplayMetrics().density;
            setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        }

        void mode(Mode value) {
            if (mode == value) return;
            mode = value;
            peak = envelope = 0;
            invalidate();
        }

        void level(float value) {
            if (!motion || !Float.isFinite(value)) return;
            long now = SystemClock.uptimeMillis();
            peak = Math.max(Math.min(1f,Math.max(0f,value)),now-peakAt<100 ? peak*.75f : 0f);
            peakAt = now;
        }

        @Override protected void onSizeChanged(int w,int h,int ow,int oh) {
            spectrum = new LinearGradient(0,0,Math.max(w,1),0,
                    new int[]{0x084affdd,0xff52efdb,0xffc1ffff,0xff86bcff,0xffbc96ff,0x089878ff},
                    new float[]{0,.23f,.46f,.61f,.77f,1},Shader.TileMode.CLAMP);
        }

        @Override protected void onDraw(Canvas c) {
            int w=getWidth(), h=getHeight();
            if (w<2 || h<2) return;
            long now = SystemClock.uptimeMillis();
            float phase = motion && mode!=Mode.IDLE ? (now % 2000) * .006283185f : .62f;
            float signal = now-peakAt<145 ? peak : 0;
            envelope += (signal-envelope)*(signal>envelope ? .66f : .17f);
            float amplitude = switch(mode) {
                case LISTEN -> motion ? .51f+.45f*envelope : .68f;
                case SPEAK -> .68f;
                case WORK -> .56f;
                case READY -> .25f;
                case IDLE -> .18f;
            };
            float center = h*.5f;
            if (!small) {
                p.setStyle(Paint.Style.FILL);
                p.setColor(0xee030c16);
                c.drawRoundRect(d,d,w-d,h-d,center,center,p);
                p.setStyle(Paint.Style.STROKE);
                p.setColor(0x5069d8da);
                p.setStrokeWidth(.85f*d);
                c.drawRoundRect(d,d,w-d,h-d,center,center,p);
            }
            p.setShader(spectrum);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeCap(Paint.Cap.ROUND);
            for (int band=0; band<4; band++) {
                curve.reset();
                for (int i=0; i<=72; i++) {
                    float x=i/72f, z=x*2-1;
                    float spread=(1-z*z);
                    float y=(float)(Math.sin(z*9.4+phase+band*1.59)*spread*spread*spread
                            *(center-2*d)*amplitude*(1-.12*band));
                    if (i==0) curve.moveTo(0,center); else curve.lineTo(w*x,center+y);
                }
                p.setStrokeWidth(4.2f*d);
                p.setAlpha(37);
                c.drawPath(curve,p);
                p.setStrokeWidth((band==0?1.32f:.85f)*d);
                p.setAlpha(245-band*37);
                c.drawPath(curve,p);
            }
            p.setShader(null);
            p.setAlpha(255);
            if (motion && mode!=Mode.IDLE && isShown()) postInvalidateDelayed(33);
        }
    }
}
