package dev.memit.app;

import android.content.Context;
import android.graphics.*;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.util.*;

/** Bakes the selected filter and random overlay into a JPEG for upload. */
public final class PhotoComposer {
    private PhotoComposer(){}
    public static void compose(Context context,File normalized,File output,OverlayGenerator.Overlay overlay,boolean gray) throws IOException {
        byte[] input=Files.readAllBytes(normalized.toPath());
        Bitmap source=BitmapFactory.decodeByteArray(input,0,input.length);
        if(source==null)throw new IOException("Не удалось прочитать снимок");
        int side=Math.min(source.getWidth(),source.getHeight());
        Bitmap result=Bitmap.createBitmap(side,side,Bitmap.Config.ARGB_8888);
        Canvas canvas=new Canvas(result);
        Paint photo=new Paint(Paint.ANTI_ALIAS_FLAG|Paint.FILTER_BITMAP_FLAG);
        if(gray){ColorMatrix matrix=new ColorMatrix();matrix.setSaturation(0);photo.setColorFilter(new ColorMatrixColorFilter(matrix));}
        int left=(source.getWidth()-side)/2,top=(source.getHeight()-side)/2;
        canvas.drawBitmap(source,new Rect(left,top,left+side,top+side),new Rect(0,0,side,side),photo);
        photo.setColorFilter(null);
        drawOverlay(context,canvas,side,overlay);
        try(FileOutputStream stream=new FileOutputStream(output)){
            if(!result.compress(Bitmap.CompressFormat.JPEG,90,stream))throw new IOException("Не удалось сохранить мем");
        }finally{source.recycle();result.recycle();}
        if(output.length()>10L*1024*1024)throw new IOException("Снимок превышает 10 МБ");
    }
    private static Typeface impact(Context context){
        try{return Typeface.createFromAsset(context.getAssets(),"Impact.ttf");}
        catch(RuntimeException missing){return Typeface.create("sans-serif-condensed-black",Typeface.BOLD);}
    }
    private static void drawOverlay(Context context,Canvas canvas,int side,OverlayGenerator.Overlay overlay){
        int margin=Math.max(6,Math.round(side*.045f));
        Paint text=new Paint(Paint.ANTI_ALIAS_FLAG|Paint.SUBPIXEL_TEXT_FLAG);
        text.setTextAlign(Paint.Align.CENTER);text.setTypeface(impact(context));
        String phrase=overlay.text==null?null:overlay.text.toUpperCase(Locale.forLanguageTag("ru"));
        if(phrase!=null&&!text.hasGlyph(phrase))text.setTypeface(Typeface.create("sans-serif-condensed",Typeface.BOLD));
        float size=Math.min(side*.12f,140f);List<String> lines=Collections.emptyList();
        if(phrase!=null){
            do{text.setTextSize(size);lines=wrap(text,phrase,side-2*margin);if(lines.size()*size*1.16f<side*.52f&&widest(text,lines)<=side-2*margin)break;size-=2;}while(size>Math.max(9,side*.025f));
        }
        Paint emojiPaint=new Paint(Paint.ANTI_ALIAS_FLAG|Paint.SUBPIXEL_TEXT_FLAG);emojiPaint.setTextAlign(Paint.Align.CENTER);emojiPaint.setTypeface(Typeface.DEFAULT);
        String emoji=overlay.emoji;
        if(emoji!=null&&!emojiPaint.hasGlyph(emoji))emoji=emojiPaint.hasGlyph("🙂")?"🙂":"★";
        float emojiSize=emoji==null?0:side*(phrase==null?.25f:.15f);emojiPaint.setTextSize(emojiSize);
        float lineHeight=size*1.16f;
        float textHeight=phrase==null?0:lines.size()*lineHeight;
        float gap=phrase!=null&&emoji!=null?side*.015f:0;
        float total=textHeight+gap+emojiSize;
        float yTop=overlay.position==0?margin:overlay.position==1?(side-total)/2:side-margin-total;
        yTop=Math.max(margin,Math.min(yTop,side-margin-total));
        if(phrase!=null){
            text.setTextSize(size);
            float baseline=yTop+size;
            for(String line:lines){
                text.setStyle(Paint.Style.STROKE);text.setStrokeJoin(Paint.Join.ROUND);text.setStrokeWidth(Math.max(2,size*.085f));text.setColor(Color.BLACK);canvas.drawText(line,side/2f,baseline,text);
                text.setStyle(Paint.Style.FILL);text.setColor(Color.WHITE);canvas.drawText(line,side/2f,baseline,text);
                baseline+=lineHeight;
            }
        }
        if(emoji!=null){emojiPaint.setColor(Color.WHITE);canvas.drawText(emoji,side/2f,yTop+textHeight+gap+emojiSize*.9f,emojiPaint);}
    }
    private static float widest(Paint paint,List<String> lines){float max=0;for(String s:lines)max=Math.max(max,paint.measureText(s));return max;}
    private static List<String> wrap(Paint paint,String phrase,int width){List<String> lines=new ArrayList<>();String current="";for(String word:phrase.split(" ")){String joined=current.isEmpty()?word:current+" "+word;if(!current.isEmpty()&&paint.measureText(joined)>width){lines.add(current);current=word;}else current=joined;}if(!current.isEmpty())lines.add(current);return lines;}
}
