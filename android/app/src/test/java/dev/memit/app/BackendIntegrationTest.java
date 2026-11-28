package dev.memit.app;

import android.graphics.*;
import androidx.exifinterface.media.ExifInterface;
import androidx.test.core.app.ApplicationProvider;
import java.io.*;
import org.json.JSONObject;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.*;
import static org.junit.Assert.*;

/** Opt-in integration using the shipping Android client against a real Spring Boot process. */
@RunWith(RobolectricTestRunner.class) @Config(sdk = 35) @GraphicsMode(GraphicsMode.Mode.NATIVE)
public class BackendIntegrationTest {
    @Test public void normalizedPhotoReachesBothRecipientsAndReturnsStableSquareJpeg() throws Exception {
        String address = System.getenv("MEMIT_TEST_BASE_URL");
        Assume.assumeTrue("Set MEMIT_TEST_BASE_URL to an isolated running demo backend", address != null);
        File directory = ApplicationProvider.getApplicationContext().getCacheDir();
        File input = File.createTempFile("integration-source", ".jpg", directory);
        File normalized = File.createTempFile("integration-normalized", ".jpg", directory);
        Bitmap image = Bitmap.createBitmap(400, 600, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(image); canvas.drawColor(Color.rgb(255, 196, 52));
        Paint paint = new Paint(); paint.setColor(Color.rgb(81, 67, 130)); canvas.drawRect(50, 50, 300, 500, paint);
        try (FileOutputStream stream = new FileOutputStream(input)) { image.compress(Bitmap.CompressFormat.JPEG, 95, stream); }
        image.recycle();
        ExifInterface exif = new ExifInterface(input);
        exif.setAttribute(ExifInterface.TAG_ORIENTATION, "6"); exif.saveAttributes();
        PhotoNormalizer.normalize(input, normalized);
        File composed=File.createTempFile("integration-composed",".jpg",directory);
        OverlayGenerator.Overlay overlay=new OverlayGenerator.Overlay(OverlayGenerator.Type.TEXT_AND_EMOJI,"приемлемо","🔥",2);
        PhotoComposer.compose(ApplicationProvider.getApplicationContext(),normalized,composed,overlay,true);
        String suffix=Long.toString(System.nanoTime(),36);
        AppSettings[] accounts=new AppSettings[2];
        for(int i=0;i<2;i++){
            String username="e2e"+suffix+i;
            JSONObject body=new JSONObject().put("username",username).put("displayName","Тестер "+i).put("password","test-password-123");
            JSONObject session=new ApiClient(new AppSettings(0,address,true)).account("auth/register",body);
            accounts[i]=new AppSettings(session.getInt("id"),address,true,session.getString("token"),session.getString("displayName"),0,"");
        }
        JSONObject invitation=new ApiClient(accounts[0]).account("friends",new JSONObject().put("username","e2e"+suffix+1));
        new ApiClient(accounts[1]).account("friends/requests/"+invitation.getLong("id")+"/accept",new JSONObject());
        for(int i=0;i<2;i++)accounts[i]=new AppSettings(accounts[i].userId,address,true,accounts[i].token,accounts[i].name,accounts[1-i].userId,accounts[1-i].name);
        for (int sender = 0;sender<2;sender++) {
            ApiClient send = new ApiClient(accounts[sender]); send.health();
            ApiClient.Photo uploaded = send.uploadComposed(composed,overlay,true);
            ApiClient receive = new ApiClient(accounts[1-sender]);
            ApiClient.Photo incoming = receive.latest(); assertEquals(uploaded.id, incoming.id);
            byte[] bytes = receive.download(incoming);
            assertArrayEquals(java.nio.file.Files.readAllBytes(composed.toPath()),bytes);
            Bitmap meme = BitmapFactory.decodeByteArray(bytes, 0, bytes.length);
            assertEquals(400, meme.getWidth()); assertEquals(400, meme.getHeight()); meme.recycle();
            assertArrayEquals(bytes, receive.download(incoming));
        }
        input.delete(); normalized.delete();composed.delete();
    }
}
