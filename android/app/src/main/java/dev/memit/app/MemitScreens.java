package dev.memit.app;

import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.View;
import android.widget.*;

/** Shared native components for the full-screen Figma sections. */
final class MemitScreens {
    static final int INK=Color.rgb(38,35,30), MUTED=Color.rgb(128,120,111), CREAM=Color.rgb(255,248,239);
    static final int YELLOW=Color.rgb(255,193,61), LAVENDER=Color.rgb(233,223,248), WHITE=Color.WHITE;
    private MemitScreens(){}
    static int dp(Context c,float n){return Math.round(n*c.getResources().getDisplayMetrics().density);}
    static GradientDrawable bg(Context c,int color,int radius){GradientDrawable d=new GradientDrawable();d.setColor(color);d.setCornerRadius(dp(c,radius));return d;}
    static LinearLayout vertical(Context c){LinearLayout v=new LinearLayout(c);v.setOrientation(LinearLayout.VERTICAL);return v;}
    static LinearLayout horizontal(Context c){LinearLayout v=new LinearLayout(c);v.setOrientation(LinearLayout.HORIZONTAL);v.setGravity(Gravity.CENTER_VERTICAL);return v;}
    static TextView text(Context c,String value,int size,boolean bold,int color){TextView t=new TextView(c);t.setText(value);t.setTextSize(size);t.setTextColor(color);if(bold)t.setTypeface(Typeface.DEFAULT,Typeface.BOLD);return t;}
    static LinearLayout page(Context c,String title,String subtitle){LinearLayout page=vertical(c);page.setPadding(dp(c,24),dp(c,24),dp(c,24),dp(c,24));page.addView(text(c,title,28,true,INK));TextView sub=text(c,subtitle,14,false,MUTED);LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(-1,-2);p.topMargin=dp(c,8);page.addView(sub,p);return page;}
    static LinearLayout card(Context c,int color){LinearLayout v=vertical(c);v.setPadding(dp(c,16),dp(c,16),dp(c,16),dp(c,16));v.setBackground(bg(c,color,20));return v;}
    static Button button(Context c,String label,boolean primary){androidx.appcompat.widget.AppCompatButton b=new androidx.appcompat.widget.AppCompatButton(c);b.setText(label);b.setAllCaps(false);b.setTextColor(INK);b.setTypeface(Typeface.DEFAULT,Typeface.BOLD);b.setTextSize(15);b.setBackground(bg(c,primary?YELLOW:WHITE,18));b.setMinHeight(dp(c,52));return b;}
    static void add(LinearLayout parent,View child,int top){Context c=parent.getContext();LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(-1,-2);p.topMargin=dp(c,top);parent.addView(child,p);}
    static ScrollView scroll(Context c,LinearLayout body){ScrollView s=new ScrollView(c);s.setFillViewport(true);s.setBackgroundColor(CREAM);s.addView(body);return s;}
    static ImageView icon(Context c,int drawable,int size){ImageView i=new ImageView(c);i.setImageResource(drawable);i.setLayoutParams(new LinearLayout.LayoutParams(dp(c,size),dp(c,size)));return i;}
}
