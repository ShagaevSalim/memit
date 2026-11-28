package dev.memit.app;

import android.app.Application;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import androidx.annotation.NonNull;
import androidx.lifecycle.AndroidViewModel;
import androidx.lifecycle.LiveData;
import androidx.lifecycle.MutableLiveData;
import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public final class CaptureViewModel extends AndroidViewModel {
    public static final class State {
        public final boolean busy;
        public final String message;
        public final File photo;
        public final Bitmap preview;
        public final OverlayGenerator.Overlay overlay;
        public final boolean grayscale;
        State(boolean busy, String message, File photo, Bitmap preview,OverlayGenerator.Overlay overlay,boolean grayscale) {
            this.busy = busy; this.message = message; this.photo = photo; this.preview = preview;this.overlay=overlay;this.grayscale=grayscale;
        }
    }
    private final MutableLiveData<State> state = new MutableLiveData<>(new State(false, "Лови момент. Мем мы сделаем сами.", null, null,null,false));
    private final ExecutorService io = Executors.newSingleThreadExecutor();
    private final OverlayGenerator generator=new OverlayGenerator();
    private File raw;
    private volatile boolean cleared;

    public CaptureViewModel(@NonNull Application app) { super(app); }
    public LiveData<State> state() { return state; }
    public State current() { return state.getValue(); }

    public File beginCapture() throws IOException {
        if (current().busy) return null;
        raw = File.createTempFile("capture-", ".jpg", getApplication().getCacheDir());
        state.setValue(new State(true, "Ловим момент…", null, null,null,false));
        return raw;
    }

    public void captured(File input) {
        io.execute(() -> {
            File normalized=null;
            try {
                normalized=File.createTempFile("normalized-", ".jpg", getApplication().getCacheDir());
                PhotoNormalizer.normalize(input, normalized);
                OverlayGenerator.Overlay overlay=generator.generate();
                // Save and preview the untouched photo. Styling is applied only when sending.
                if(PhotoArchive.enabled(getApplication()))PhotoArchive.save(getApplication(), normalized);
                BitmapFactory.Options options = new BitmapFactory.Options();
                options.inSampleSize = 2;
                byte[] jpeg = Files.readAllBytes(normalized.toPath());
                Bitmap preview = BitmapFactory.decodeByteArray(jpeg, 0, jpeg.length, options);
                if (preview == null) throw new IOException("Не удалось показать снимок");
                if (cleared) { preview.recycle(); return; }
                File photo=normalized;
                normalized=null;
                state.postValue(new State(false, "Снимок готов. Оформление появится после отправки.", photo, preview,overlay,false));
            } catch (Exception e) {
                if (!cleared) state.postValue(new State(false, "Не удалось подготовить снимок. Попробуйте ещё раз.", null, null,null,false));
            } finally { input.delete();if(normalized!=null)normalized.delete(); }
        });
    }

    public void selectFilter(boolean grayscale) {
        State shot=current();
        if (shot.busy || shot.photo==null || shot.grayscale==grayscale) return;
        state.setValue(new State(false,shot.message,shot.photo,shot.preview,shot.overlay,grayscale));
    }

    public void captureError() {
        if (raw != null) raw.delete();
        state.setValue(new State(false, "Не удалось сделать снимок. Проверьте камеру и повторите.", null, null,null,false));
    }

    public void retake() {
        State old = current();
        if (old.busy) return;
        if (old.photo != null) old.photo.delete();
        // ImageView can still reference the old bitmap until the next frame; let the GC release it.
        state.setValue(new State(false, "Лови момент. Мем мы сделаем сами.", null, null,null,false));
    }

    public void send(AppSettings settings) {
        State shot = current();
        if (shot.busy || shot.photo == null) return;
        state.setValue(new State(true, "Отправляем готовый мем…", shot.photo, shot.preview,shot.overlay,shot.grayscale));
        io.execute(() -> {
            File composed=null;
            try {
                composed=File.createTempFile("ready-", ".jpg", getApplication().getCacheDir());
                PhotoComposer.compose(getApplication(),shot.photo,composed,shot.overlay,shot.grayscale);
                new ApiClient(settings).uploadComposed(composed,shot.overlay,shot.grayscale);
                shot.photo.delete();
                if (!cleared) state.postValue(new State(false, "Отправлено! " + settings.recipientName() + " получит мем по кнопке «Обновить» в своём виджете.", null, null,null,false));
            } catch (Exception e) {
                if (!cleared) state.postValue(new State(false, ApiClient.readableError(e), shot.photo, shot.preview,shot.overlay,shot.grayscale));
            } finally {if(composed!=null)composed.delete();}
        });
    }

    @Override protected void onCleared() {
        cleared = true;
        State last = current();
        File lastRaw = raw;
        io.execute(() -> {
            if (last.photo != null) last.photo.delete();
            if (lastRaw != null) lastRaw.delete();
        });
        io.shutdown();
    }
}
