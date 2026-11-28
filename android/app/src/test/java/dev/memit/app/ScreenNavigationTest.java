package dev.memit.app;

import android.view.View;
import android.view.ViewGroup;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import java.io.File;
import java.io.FileOutputStream;
import android.widget.TextView;
import android.widget.EditText;
import android.widget.RadioButton;
import android.widget.ImageView;
import android.os.Looper;
import org.robolectric.Shadows;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class) @Config(sdk=35) @GraphicsMode(GraphicsMode.Mode.NATIVE)
public class ScreenNavigationTest {
    private boolean contains(View view,String text){
        if(view instanceof TextView && ((TextView)view).getText().toString().contains(text))return true;
        if(view instanceof ViewGroup){ViewGroup group=(ViewGroup)view;for(int i=0;i<group.getChildCount();i++)if(contains(group.getChildAt(i),text))return true;}
        return false;
    }
    private void preview(View root,String name){
        int width=390,height=844;root.measure(View.MeasureSpec.makeMeasureSpec(width,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(height,View.MeasureSpec.EXACTLY));root.layout(0,0,width,height);
        Bitmap bitmap=Bitmap.createBitmap(width,height,Bitmap.Config.ARGB_8888);root.draw(new Canvas(bitmap));
        File directory=new File("build/reports/design");directory.mkdirs();
        try(FileOutputStream out=new FileOutputStream(new File(directory,name+".png"))){bitmap.compress(Bitmap.CompressFormat.PNG,100,out);}catch(Exception e){throw new AssertionError(e);}finally{bitmap.recycle();}
    }
    private int countInputs(View view){int count=view instanceof EditText?1:0;if(view instanceof ViewGroup){ViewGroup group=(ViewGroup)view;for(int i=0;i<group.getChildCount();i++)count+=countInputs(group.getChildAt(i));}return count;}
    private RadioButton radio(View view,String label){if(view instanceof RadioButton&&((RadioButton)view).getText().toString().equals(label))return (RadioButton)view;if(view instanceof ViewGroup){ViewGroup group=(ViewGroup)view;for(int i=0;i<group.getChildCount();i++){RadioButton found=radio(group.getChildAt(i),label);if(found!=null)return found;}}return null;}
    private ImageView photoPreview(View view){if(view instanceof ImageView&&"Фото перед отправкой".equals(view.getContentDescription()))return (ImageView)view;if(view instanceof ViewGroup){ViewGroup group=(ViewGroup)view;for(int i=0;i<group.getChildCount();i++){ImageView found=photoPreview(group.getChildAt(i));if(found!=null)return found;}}return null;}
    @Test public void tabsAreFullScreenPagesAndStreakOpensReward(){
        MainActivity activity=Robolectric.buildActivity(MainActivity.class).create().get();
        activity.findViewById(R.id.nav_gallery).performClick();
        View panel=activity.findViewById(R.id.screen_panel);
        assertEquals(View.VISIBLE,panel.getVisibility());assertTrue(contains(panel,"Тёплые моменты"));
        preview(activity.findViewById(R.id.root),"gallery-figma");
        activity.findViewById(R.id.nav_friends).performClick();assertTrue(contains(panel,"Твои близкие"));
        preview(activity.findViewById(R.id.root),"friends-figma");
        activity.findViewById(R.id.nav_settings).performClick();assertTrue(contains(panel,"Настройки"));
        preview(activity.findViewById(R.id.root),"settings-figma");
        activity.findViewById(R.id.nav_camera).performClick();assertEquals(View.GONE,panel.getVisibility());
        activity.findViewById(R.id.settings).performClick();assertTrue(contains(panel,"Твоя награда"));
    }
    @Test public void editorKeepsThreeTabsAndOriginalPreview() throws Exception {
        MainActivity activity=Robolectric.buildActivity(MainActivity.class).create().get();
        java.lang.reflect.Field field=MainActivity.class.getDeclaredField("model");field.setAccessible(true);
        CaptureViewModel model=(CaptureViewModel)field.get(activity);
        File input=model.beginCapture();
        Bitmap bitmap=Bitmap.createBitmap(120,160,Bitmap.Config.ARGB_8888);
        bitmap.eraseColor(android.graphics.Color.BLUE);
        try(FileOutputStream out=new FileOutputStream(input)){bitmap.compress(Bitmap.CompressFormat.JPEG,95,out);}
        bitmap.recycle();model.captured(input);
        long deadline=System.nanoTime()+java.util.concurrent.TimeUnit.SECONDS.toNanos(10);
        while(model.current().busy&&System.nanoTime()<deadline){Thread.sleep(20);Shadows.shadowOf(Looper.getMainLooper()).idle();}
        assertFalse(model.current().busy);
        java.lang.reflect.Method render=MainActivity.class.getDeclaredMethod("render",CaptureViewModel.State.class);render.setAccessible(true);render.invoke(activity,model.current());
        assertEquals("Далее",((android.widget.Button)activity.findViewById(R.id.action)).getText().toString());
        java.lang.reflect.Method open=MainActivity.class.getDeclaredMethod("openEditor");open.setAccessible(true);open.invoke(activity);
        View panel=activity.findViewById(R.id.screen_panel);
        assertEquals(0,countInputs(panel));
        assertTrue(contains(panel,"Фильтры"));
        assertTrue(contains(panel,"Шрифты"));
        assertTrue(contains(panel,"Стикеры"));
        assertFalse(contains(panel,"Тип надписи"));
        assertTrue(contains(panel,"Чёрно-белый"));
        assertNull(radio(panel,"Эмодзи"));
        byte[] photo=java.nio.file.Files.readAllBytes(model.current().photo.toPath());
        Bitmap originalPreview=model.current().preview;
        RadioButton filter=radio(panel,"Чёрно-белый");assertNotNull(filter);filter.performClick();
        assertFalse(model.current().busy);
        assertTrue(model.current().grayscale);
        assertSame(originalPreview,model.current().preview);
        assertArrayEquals(photo,java.nio.file.Files.readAllBytes(model.current().photo.toPath()));
        preview(activity.findViewById(R.id.root),"editor-original");
        ImageView editorPhoto=photoPreview(panel);assertNotNull(editorPhoto);
        assertEquals(ImageView.ScaleType.FIT_CENTER,editorPhoto.getScaleType());
        assertEquals(editorPhoto.getWidth(),editorPhoto.getHeight());
    }
    @Test public void plusOpensAsBottomSheetOverCurrentPage() throws Exception {
        MainActivity activity=Robolectric.buildActivity(MainActivity.class).create().get();
        activity.findViewById(R.id.nav_friends).performClick();
        java.lang.reflect.Method open=MainActivity.class.getDeclaredMethod("openPlus");open.setAccessible(true);open.invoke(activity);
        android.app.Dialog sheet=org.robolectric.shadows.ShadowDialog.getLatestDialog();
        assertNotNull(sheet);assertTrue(sheet.isShowing());
        assertEquals(android.view.Gravity.BOTTOM,sheet.getWindow().getAttributes().gravity);
        assertTrue(contains(activity.findViewById(R.id.screen_panel),"Твои близкие"));
        preview(sheet.getWindow().getDecorView(),"plus-sheet");
        sheet.dismiss();
    }
}
