package dev.memit.app;

import android.content.Context;
import android.graphics.*;
import androidx.test.core.app.ApplicationProvider;
import java.io.*;
import java.nio.file.Files;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class) @Config(sdk=35) @GraphicsMode(GraphicsMode.Mode.NATIVE)
public class PhotoComposerTest {
 @Test public void composedPreviewAndArchiveAreSameSquareJpeg() throws Exception {
  Context context=ApplicationProvider.getApplicationContext();
  File input=File.createTempFile("compose-in-",".jpg",context.getCacheDir()),output=File.createTempFile("compose-out-",".jpg",context.getCacheDir());
  Bitmap source=Bitmap.createBitmap(600,800,Bitmap.Config.ARGB_8888);source.eraseColor(Color.rgb(10,150,230));
  try(FileOutputStream stream=new FileOutputStream(input)){source.compress(Bitmap.CompressFormat.JPEG,95,stream);}source.recycle();
  PhotoComposer.compose(context,input,output,new OverlayGenerator.Overlay(OverlayGenerator.Type.TEXT_AND_EMOJI,"ситуация штатная","🔥",2),true);
  Bitmap result=BitmapFactory.decodeFile(output.getAbsolutePath());assertEquals(600,result.getWidth());assertEquals(600,result.getHeight());
  File archived=PhotoArchive.save(context,output);assertArrayEquals(Files.readAllBytes(output.toPath()),Files.readAllBytes(archived.toPath()));
  File dir=new File("build/reports/design");dir.mkdirs();try(FileOutputStream stream=new FileOutputStream(new File(dir,"random-overlay.png"))){result.compress(Bitmap.CompressFormat.PNG,100,stream);}result.recycle();
  input.delete();output.delete();archived.delete();
 }
}
