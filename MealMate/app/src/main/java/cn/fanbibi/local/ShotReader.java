package cn.fanbibi.local;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Rect;
import android.net.Uri;
import android.util.Base64;

import com.google.android.gms.tasks.Tasks;
import com.google.mlkit.vision.common.InputImage;
import com.google.mlkit.vision.text.Text;
import com.google.mlkit.vision.text.TextRecognition;
import com.google.mlkit.vision.text.TextRecognizer;
import com.google.mlkit.vision.text.chinese.ChineseTextRecognizerOptions;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;

final class ShotReader {
    private static final int MAX_BYTES = 12 * 1024 * 1024;
    private static final long MAX_PIXELS = 4_500_000;
    private static final int MAX_SIDE = 4500;
    private ShotReader() {}

    /** Run off the main thread. Never write, upload or log image contents. */
    static JSONArray read(Context context, List<Uri> chosen, int slot) throws Exception {
        JSONArray result = new JSONArray();
        TextRecognizer client = null;
        try {
            try {
                client = TextRecognition.getClient(new ChineseTextRecognizerOptions.Builder().build());
            } catch (RuntimeException ignored) { /* Thumbnail and manual input still work. */ }
            for (Uri uri : chosen) {
                if (Thread.interrupted()) throw new InterruptedException();
                Bitmap bitmap = decode(context, uri);
                String thumbnail = thumbnail(bitmap);
                String lines = "";
                if (client != null) {
                    try {
                        InputImage input = InputImage.fromBitmap(bitmap, 0);
                        Text text = Tasks.await(client.process(input), 20, TimeUnit.SECONDS);
                        lines = rows(text);
                    } catch (InterruptedException interrupted) {
                        throw interrupted;
                    } catch (Exception unreadable) {
                        // Empty text is intentional. The user can read the thumbnail.
                    }
                }
                result.put(new JSONObject().put("slot", slot).put("text", lines).put("thumb", thumbnail));
            }
            return result;
        } finally {
            if (client != null) client.close();
        }
    }

    private static Bitmap decode(Context context, Uri source) throws IOException {
        byte[] raw;
        try (InputStream stream = context.getContentResolver().openInputStream(source);
             ByteArrayOutputStream buffer = new ByteArrayOutputStream()) {
            if (stream == null) throw new IOException();
            byte[] block = new byte[32 * 1024];
            int count;
            while ((count = stream.read(block)) > 0) {
                if (Thread.currentThread().isInterrupted() || buffer.size() + count > MAX_BYTES)
                    throw new IOException();
                buffer.write(block, 0, count);
            }
            raw = buffer.toByteArray();
        }
        BitmapFactory.Options info = new BitmapFactory.Options();
        info.inJustDecodeBounds = true;
        BitmapFactory.decodeByteArray(raw, 0, raw.length, info);
        int w = info.outWidth, h = info.outHeight;
        if (w < 32 || h < 32 || w > 24000 || h > 24000 || (long) w * h > 60_000_000)
            throw new IOException();
        info.inJustDecodeBounds = false;
        int scale = 1;
        while ((long) w * h > MAX_PIXELS * scale * scale || Math.max(w,h) > MAX_SIDE * scale)
            scale *= 2;
        info.inSampleSize = scale;
        Bitmap bitmap = BitmapFactory.decodeByteArray(raw, 0, raw.length, info);
        if (bitmap == null) throw new IOException();
        return bitmap;
    }

    private static String thumbnail(Bitmap bitmap) throws IOException {
        double ratio = Math.min(1d, Math.min(600.0 / bitmap.getWidth(), 1460.0 / bitmap.getHeight()));
        Bitmap thumb = Bitmap.createScaledBitmap(bitmap,
                Math.max(1, (int) Math.round(bitmap.getWidth() * ratio)),
                Math.max(1, (int) Math.round(bitmap.getHeight() * ratio)), true);
        ByteArrayOutputStream stream = new ByteArrayOutputStream();
        try {
            if (!thumb.compress(Bitmap.CompressFormat.JPEG, 82, stream)) throw new IOException();
            return "data:image/jpeg;base64," + Base64.encodeToString(stream.toByteArray(), Base64.NO_WRAP);
        } finally {
            if (thumb != bitmap) thumb.recycle();
        }
    }

    private static String rows(Text text) {
        ArrayList<TextRows.Part> parts = new ArrayList<>();
        for (Text.TextBlock block : text.getTextBlocks()) {
            for (Text.Line line : block.getLines()) {
                Rect rect = line.getBoundingBox();
                if (rect != null && !rect.isEmpty()) {
                    parts.add(new TextRows.Part(rect.left, rect.top, rect.bottom, line.getText()));
                }
            }
        }
        return parts.isEmpty() ? text.getText() : TextRows.combine(parts);
    }
}
