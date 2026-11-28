package dev.memit.app;

import android.content.Context;
import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.Arrays;
import java.util.Comparator;

/** Private, persistent copies of photographs made in the app. */
public final class PhotoArchive {
    private PhotoArchive() {}
    public static boolean enabled(Context context){return context.getSharedPreferences("memit_photos",Context.MODE_PRIVATE).getBoolean("save",true);}
    public static void setEnabled(Context context,boolean enabled){context.getSharedPreferences("memit_photos",Context.MODE_PRIVATE).edit().putBoolean("save",enabled).apply();}

    public static File save(Context context, File source) throws IOException {
        File directory = new File(context.getFilesDir(), "photos");
        if (!directory.isDirectory() && !directory.mkdirs()) throw new IOException("Не удалось создать галерею");
        File destination = File.createTempFile("photo-", ".jpg", directory);
        try {
            Files.copy(source.toPath(), destination.toPath(), StandardCopyOption.REPLACE_EXISTING);
            return destination;
        } catch (IOException e) {
            destination.delete();
            throw e;
        }
    }

    public static File[] list(Context context) {
        File[] photos = new File(context.getFilesDir(), "photos").listFiles(
                file -> file.isFile() && file.getName().endsWith(".jpg"));
        if (photos == null) return new File[0];
        Arrays.sort(photos, Comparator.comparingLong(File::lastModified).reversed());
        return photos;
    }
}
