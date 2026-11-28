package dev.memit.app;

import android.app.Application;
import android.graphics.*;
import android.os.Looper;
import androidx.test.core.app.ApplicationProvider;
import java.io.*;
import java.util.concurrent.TimeUnit;
import okhttp3.mockwebserver.*;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.Shadows;
import org.robolectric.annotation.*;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class) @Config(sdk = 35) @GraphicsMode(GraphicsMode.Mode.NATIVE)
public class CaptureViewModelTest {
    private CaptureViewModel model;
    private MockWebServer server;
    @Before public void setup() throws Exception {
        Application app = ApplicationProvider.getApplicationContext();
        model = new CaptureViewModel(app);
        server = new MockWebServer(); server.start();
        File input = model.beginCapture();
        assertTrue(model.current().busy);
        assertNull(model.beginCapture());
        Bitmap bitmap = Bitmap.createBitmap(120, 160, Bitmap.Config.ARGB_8888); bitmap.eraseColor(Color.BLUE);
        try (FileOutputStream stream = new FileOutputStream(input)) { bitmap.compress(Bitmap.CompressFormat.JPEG, 95, stream); }
        bitmap.recycle(); model.captured(input); awaitIdle();
        assertNotNull(model.current().photo);
        assertNotNull(model.current().overlay);
        assertNotNull(model.current().preview);
    }
    @After public void teardown() throws Exception { server.shutdown(); model.onCleared(); }
    private void awaitIdle() throws Exception {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(10);
        while (model.current().busy && System.nanoTime() < deadline) { Thread.sleep(20); Shadows.shadowOf(Looper.getMainLooper()).idle(); }
        assertFalse("Operation must terminate", model.current().busy);
    }
    @Test public void filterSelectionDoesNotChangePhotoOrPreview() throws Exception {
        CaptureViewModel.State first=model.current();
        File original=first.photo;
        byte[] before=java.nio.file.Files.readAllBytes(original.toPath());
        File archived=null;
        for(File candidate:PhotoArchive.list(ApplicationProvider.getApplicationContext()))
            if(java.util.Arrays.equals(before,java.nio.file.Files.readAllBytes(candidate.toPath())))archived=candidate;
        assertNotNull(archived);
        model.selectFilter(!first.grayscale);
        CaptureViewModel.State changed=model.current();
        assertEquals(!first.grayscale,changed.grayscale);
        assertSame(first.overlay,changed.overlay);
        assertSame(first.preview,changed.preview);
        assertEquals(original,changed.photo);
        assertArrayEquals(before,java.nio.file.Files.readAllBytes(original.toPath()));
        assertArrayEquals(before,java.nio.file.Files.readAllBytes(archived.toPath()));
        assertFalse(changed.busy);
    }
    @Test public void repeatedSendIsBlockedAndFailureCanBeRetriedWithSamePhoto() throws Exception {
        AppSettings settings = new AppSettings(1, server.url("/").toString(), true);
        File shot = model.current().photo;
        OverlayGenerator.Overlay chosen=model.current().overlay;
        Bitmap preview=model.current().preview;
        byte[] original=java.nio.file.Files.readAllBytes(shot.toPath());
        model.selectFilter(true);
        File sourceCopy=File.createTempFile("source-copy-", ".jpg",shot.getParentFile());
        java.nio.file.Files.copy(shot.toPath(),sourceCopy.toPath(),java.nio.file.StandardCopyOption.REPLACE_EXISTING);
        File expected=File.createTempFile("expected-", ".jpg",shot.getParentFile());
        PhotoComposer.compose(ApplicationProvider.getApplicationContext(),sourceCopy,expected,chosen,true);
        byte[] composed=java.nio.file.Files.readAllBytes(expected.toPath());expected.delete();sourceCopy.delete();
        server.enqueue(new MockResponse().setResponseCode(500).setBody("{\"message\":\"Попробуйте ещё раз\"}").setBodyDelay(300, TimeUnit.MILLISECONDS));
        model.send(settings); model.send(settings);
        assertTrue(model.current().busy); awaitIdle();
        assertEquals(1, server.getRequestCount());
        assertEquals(shot, model.current().photo); assertTrue(shot.isFile());assertSame(chosen,model.current().overlay);assertSame(preview,model.current().preview);
        assertArrayEquals(original,java.nio.file.Files.readAllBytes(shot.toPath()));
        server.enqueue(new MockResponse().setResponseCode(201).setBody("{\"id\":1,\"imageUrl\":\"/api/photos/1/image\"}"));
        model.send(settings); awaitIdle();
        assertEquals(2, server.getRequestCount()); assertNull(model.current().photo); assertFalse(shot.exists());
        RecordedRequest sent=server.takeRequest(3,TimeUnit.SECONDS);server.takeRequest(3,TimeUnit.SECONDS);
        assertEquals("1",sent.getHeader("X-Memit-Precomposed"));
        byte[] multipart=sent.getBody().readByteArray();int start=-1,end=-1;for(int i=0;i<multipart.length-1;i++){if(start<0&&(multipart[i]&255)==255&&(multipart[i+1]&255)==216)start=i;if(start>=0&&(multipart[i]&255)==255&&(multipart[i+1]&255)==217)end=i+2;}
        assertTrue(start>=0&&end>start);assertArrayEquals(composed,java.util.Arrays.copyOfRange(multipart,start,end));
        assertFalse(java.util.Arrays.equals(original,composed));
        assertTrue(model.current().message.contains("Отправлено"));
    }
}
