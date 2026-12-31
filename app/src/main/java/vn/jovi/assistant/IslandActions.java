package vn.jovi.assistant;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Typeface;
import android.graphics.drawable.InsetDrawable;
import android.graphics.drawable.RippleDrawable;
import android.view.Gravity;
import android.widget.LinearLayout;
import android.widget.TextClock;
import android.widget.TextView;

import java.util.function.Consumer;

import static vn.jovi.assistant.WakeIsland.Icon;

/** The user chooses a city explicitly. Never infer a location from the device clock. */
final class IslandActions extends LinearLayout {
    private final LinearLayout main, weather, questions;
    private final boolean stacked;

    IslandActions(Context context, Runnable alarm, Consumer<String> query) {
        super(context);
        float density = getResources().getDisplayMetrics().density;
        var cfg = getResources().getConfiguration();
        stacked = Math.min(cfg.screenWidthDp - 24,390) / cfg.fontScale < 344;
        setBackground(WakeIsland.surface(0x1ec5d8ee,15,density));
        setPadding(dp(3),0,dp(3),0);
        setOrientation(VERTICAL);
        main = row();
        weather = row();
        questions = row();
        if (!stacked) {
            TextClock time = new TextClock(context);
            time.setFormat24Hour("HH:mm");
            time.setFormat12Hour("h:mm");
            time.setGravity(Gravity.CENTER);
            time.setTypeface(Typeface.create("sans-serif-medium",Typeface.NORMAL));
            time.setTextColor(WakeIsland.INK);
            time.setTextSize(13);
            time.setSingleLine(true);
            main.addView(time,new LayoutParams(0,dp(48),.77f));
        }
        add(main, R.string.island_alarm,Icon.ALARM,1.37f,alarm);
        add(main, R.string.island_weather,Icon.WEATHER,1.0f,()->show(weather));
        add(main, R.string.island_more,Icon.ASK,1.06f,()->show(questions));
        for (int city : new int[]{R.string.island_hn,R.string.island_hcm,R.string.island_dn}) {
            add(weather,city,null,1f,()->query.accept(context.getString(R.string.island_forecast,
                    context.getString(city == R.string.island_hcm ? R.string.island_hcm_full : city))));
        }
        add(weather,R.string.island_close,Icon.CLOSE,.66f,this::reset);
        add(questions,R.string.island_time,Icon.ALARM,1f,()->query.accept(context.getString(R.string.island_time_query)));
        add(questions,R.string.island_date,null,1f,()->query.accept(context.getString(R.string.island_date_query)));
        add(questions,R.string.island_battery,null,1f,()->query.accept(context.getString(R.string.island_battery_query)));
        add(questions,R.string.island_close,Icon.CLOSE,.66f,this::reset);
        reset();
    }

    void reset() { show(main); }

    private void show(LinearLayout selected) {
        for (int i=0; i<getChildCount();i++) getChildAt(i).setVisibility(getChildAt(i)==selected?VISIBLE:GONE);
    }

    private LinearLayout row() {
        var row = new LinearLayout(getContext());
        row.setOrientation(stacked ? VERTICAL : HORIZONTAL);
        row.setGravity(Gravity.CENTER);
        addView(row,-1,-2);
        return row;
    }

    private void add(LinearLayout row,int text,Icon glyph,float weight,Runnable action) {
        var button = new TextView(getContext());
        button.setFilterTouchesWhenObscured(true);
        button.setGravity(Gravity.CENTER);
        button.setMinHeight(dp(48));
        button.setClickable(true);
        button.setFocusable(true);
        button.setAccessibilityDelegate(new AccessibilityDelegate() {
            @Override public void onInitializeAccessibilityNodeInfo(android.view.View host,
                    android.view.accessibility.AccessibilityNodeInfo info) {
                super.onInitializeAccessibilityNodeInfo(host,info);
                info.setClassName("android.widget.Button");
            }
        });
        button.setTextColor(WakeIsland.INK);
        button.setTextSize(stacked ? 14 : 12);
        button.setPadding(dp(3),dp(7),dp(3),dp(7));
        if (text==R.string.island_close && !stacked) button.setContentDescription(getContext().getString(text));
        else button.setText(text);
        if (glyph!=null) {
            button.setCompoundDrawablePadding(dp(4));
            button.setCompoundDrawablesRelativeWithIntrinsicBounds(
                    new WakeIsland.Glyph(getContext(),glyph,15,WakeIsland.CYAN),null,null,null);
            if (text==R.string.island_close && !stacked) {
                button.setPadding(0,0,0,0);
                button.setCompoundDrawables(null,null,null,null);
                button.setCompoundDrawablePadding(0);
                button.setForeground(new WakeIsland.Glyph(getContext(), Icon.CLOSE, 18, WakeIsland.CYAN));
                button.setForegroundGravity(Gravity.CENTER);
            }
            else {
                // Compound drawables are pinned to the start of a TextView by default.
                int inset = dp(4);
                button.setPaddingRelative(inset,dp(7),dp(2),dp(7));
                button.addOnLayoutChangeListener((v,l,t,r,b,ol,ot,or,ob) -> {
                    if (r==l) return;
                    int total = dp(19)+(int)Math.ceil(button.getPaint().measureText(button.getText().toString()));
                    int pad = Math.max(dp(3),(r-l-total)/2);
                    if (Math.abs(pad-button.getPaddingStart())>1)
                        button.setPaddingRelative(pad,dp(7),pad,dp(7));
                });
            }
        }
        var surface = WakeIsland.surface(0x1ed1eaff,10,getResources().getDisplayMetrics().density);
        button.setBackground(new InsetDrawable(new RippleDrawable(
                ColorStateList.valueOf(0x4268eddd),surface,null),dp(2),dp(6),dp(2),dp(6)));
        button.setOnClickListener(v -> {if (isShown() && v.isShown()) action.run();});
        row.addView(button,stacked ? new LayoutParams(-1,-2) : new LayoutParams(0,-2,weight));
    }

    private int dp(int n){return Math.round(n*getResources().getDisplayMetrics().density);}
}
