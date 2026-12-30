package com.lukris.stabil;

import android.app.Activity;
import android.content.ContentValues;
import android.content.Intent;
import android.media.MediaMetadataRetriever;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.provider.MediaStore;
import android.view.Gravity;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;
import com.chaquo.python.Python;
import com.chaquo.python.android.AndroidPlatform;
import java.io.File;
import java.io.FileInputStream;
import java.io.InputStream;
import java.io.OutputStream;

public class MainActivity extends Activity {
    private TextView status;
    private ProgressBar bar;
    private Button pick, play;
    private Uri result;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setGravity(Gravity.CENTER);
        box.setPadding(48, 48, 48, 48);
        status = new TextView(this);
        status.setText("Pilih satu video. Pemrosesan berlangsung di perangkat tanpa mengunggah video.");
        status.setGravity(Gravity.CENTER);
        bar = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        pick = new Button(this);
        pick.setText("Pilih video");
        play = new Button(this);
        play.setText("Putar hasil");
        play.setEnabled(false);
        box.addView(status);
        box.addView(bar, new LinearLayout.LayoutParams(-1, -2));
        box.addView(pick);
        box.addView(play);
        setContentView(box);
        pick.setOnClickListener(v -> {
            Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
            i.addCategory(Intent.CATEGORY_OPENABLE);
            i.setType("video/*");
            startActivityForResult(i, 1);
        });
        play.setOnClickListener(v -> {
            Intent i = new Intent(Intent.ACTION_VIEW);
            i.setDataAndType(result, "video/mp4");
            i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            startActivity(i);
        });

    }

    @Override
    protected void onActivityResult(int request, int code, Intent data) {
        if (request != 1 || code != RESULT_OK || data == null) return;
        Uri source = data.getData();
        if (source == null || !"content".equals(source.getScheme())) {
            show(0, "Pilih video dari pemilih berkas Android.");
            return;
        }
        pick.setEnabled(false);
        play.setEnabled(false);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        new Thread(() -> process(source)).start();
    }

    private void show(int percent, String text) {
        runOnUiThread(() -> {
            bar.setProgress(percent);
            status.setText(text);
        });
    }

    private void process(Uri source) {
        File temp = new File(getCacheDir(), "hasil.mp4");
        Encoder encoder = null;
        try {
            show(0, "Menyiapkan stabilizer di perangkat...");
            if (!Python.isStarted()) Python.start(new AndroidPlatform(getApplicationContext()));
            MediaMetadataRetriever meta = new MediaMetadataRetriever();
            meta.setDataSource(this, source);
            int rotation = number(meta.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION), 0);
            long ms = number(meta.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION), 0);
            meta.release();
            // ukuran dan fps diukur dari hasil decode yang sebenarnya
            Decoder probe = new Decoder(this, source);
            byte[] first = probe.read();
            long t0 = probe.timeUs(), t1 = t0;
            int frames = 1;
            while (frames < 31 && probe.read() != null) {
                t1 = probe.timeUs();
                frames++;
            }
            int[] size = probe.size();
            probe.close();
            if (first == null || t1 <= t0) throw new IllegalStateException("Video tidak bisa dibaca");
            float fps = (frames - 1) * 1000000f / (t1 - t0);
            if (ms > 60000) show(0, "Video panjang, prosesnya akan lama...");
            encoder = new Encoder(this, source, temp.getPath(), size[0], size[1], Math.round(fps), rotation);
            Listener listener = this::show;
            Python.getInstance().getModule("bridge")
                    .callAttr("run", this, source, encoder, size[0], size[1], fps, listener);
            encoder.finish();
            encoder = null;
            result = save(temp);
            show(100, Build.VERSION.SDK_INT >= 29 ? "Selesai. Tersimpan di folder Movies/Stabil."
                    : "Selesai. Tersimpan di folder aplikasi (Android/data/com.lukris.stabil).");
            runOnUiThread(() -> play.setEnabled(Build.VERSION.SDK_INT >= 29));
        } catch (Throwable e) {
            show(0, "Gagal: " + e.getMessage());
        } finally {
            if (encoder != null) encoder.close();
            temp.delete();
            runOnUiThread(() -> {
                pick.setEnabled(true);
                getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
            });
        }
    }

    private static int number(String s, int fallback) {
        return s == null ? fallback : Integer.parseInt(s);
    }

    private Uri save(File file) throws Exception {
        String name = "stabil_" + System.currentTimeMillis() + ".mp4";
        Uri target;
        OutputStream out;
        if (Build.VERSION.SDK_INT >= 29) {
            ContentValues v = new ContentValues();
            v.put(MediaStore.MediaColumns.DISPLAY_NAME, name);
            v.put(MediaStore.MediaColumns.MIME_TYPE, "video/mp4");
            v.put(MediaStore.MediaColumns.RELATIVE_PATH, "Movies/Stabil");
            target = getContentResolver().insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, v);
            out = getContentResolver().openOutputStream(target);
        } else {
            File f = new File(getExternalFilesDir(Environment.DIRECTORY_MOVIES), name);
            target = Uri.fromFile(f);
            out = new java.io.FileOutputStream(f);
        }
        try (InputStream in = new FileInputStream(file); OutputStream o = out) {
            byte[] buf = new byte[1 << 16];
            int n;
            while ((n = in.read(buf)) > 0) o.write(buf, 0, n);
        }
        return target;
    }
}
