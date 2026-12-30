package com.lukris.stabil;

import android.content.Context;
import android.graphics.Rect;
import android.media.Image;
import android.media.MediaCodec;
import android.media.MediaCodecInfo;
import android.media.MediaExtractor;
import android.media.MediaFormat;
import android.net.Uri;
import java.io.IOException;
import java.nio.ByteBuffer;

/** Membaca video frame demi frame sebagai I420. */
public class Decoder {
    private final MediaExtractor extractor = new MediaExtractor();
    private final MediaCodec codec;
    private final MediaCodec.BufferInfo info = new MediaCodec.BufferInfo();
    private boolean inputDone, outputDone;
    private long timeUs;
    private int width, height;

    public Decoder(Context context, Uri uri) throws IOException {
        extractor.setDataSource(context, uri, null);
        int track = findTrack(extractor, "video/");
        if (track < 0) throw new IOException("Tidak ada jalur video");
        extractor.selectTrack(track);
        MediaFormat f = extractor.getTrackFormat(track);
        f.setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420Flexible);
        codec = MediaCodec.createDecoderByType(f.getString(MediaFormat.KEY_MIME));
        codec.configure(f, null, null, 0);
        codec.start();
    }

    static int findTrack(MediaExtractor e, String prefix) {
        for (int i = 0; i < e.getTrackCount(); i++) {
            if (e.getTrackFormat(i).getString(MediaFormat.KEY_MIME).startsWith(prefix)) return i;
        }
        return -1;
    }

    public long timeUs() { return timeUs; }

    /** Lebar dan tinggi frame terakhir (sudah genap). */
    public int[] size() { return new int[] {width, height}; }

    public byte[] read() {
        while (!outputDone) {
            if (!inputDone) {
                int in = codec.dequeueInputBuffer(10000);
                if (in >= 0) {
                    ByteBuffer b = codec.getInputBuffer(in);
                    int n = extractor.readSampleData(b, 0);
                    if (n < 0) {
                        codec.queueInputBuffer(in, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM);
                        inputDone = true;
                    } else {
                        codec.queueInputBuffer(in, 0, n, extractor.getSampleTime(), 0);
                        extractor.advance();
                    }
                }
            }
            int out = codec.dequeueOutputBuffer(info, 10000);
            if (out >= 0) {
                if ((info.flags & MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) outputDone = true;
                byte[] frame = null;
                if (info.size > 0) {
                    Image image = codec.getOutputImage(out);
                    width = image.getCropRect().width() / 2 * 2;
                    height = image.getCropRect().height() / 2 * 2;
                    frame = toI420(image);
                    image.close();
                    timeUs = info.presentationTimeUs;
                }
                codec.releaseOutputBuffer(out, false);
                if (frame != null) return frame;
            }
        }
        return null;
    }

    /** Ukuran dibulatkan ke genap, sesuai syarat encoder. */
    private static byte[] toI420(Image image) {
        Rect crop = image.getCropRect();
        int w = crop.width() / 2 * 2, h = crop.height() / 2 * 2;
        byte[] out = new byte[w * h * 3 / 2];
        int offset = 0;
        for (int p = 0; p < 3; p++) {
            Image.Plane plane = image.getPlanes()[p];
            ByteBuffer buf = plane.getBuffer();
            int rs = plane.getRowStride(), ps = plane.getPixelStride(), s = p == 0 ? 0 : 1;
            int pw = w >> s, ph = h >> s;
            byte[] row = new byte[(pw - 1) * ps + 1];
            for (int y = 0; y < ph; y++) {
                buf.position(((crop.top >> s) + y) * rs + (crop.left >> s) * ps);
                buf.get(row);
                for (int x = 0; x < pw; x++) out[offset++] = row[x * ps];
            }
        }
        return out;
    }

    public void close() {
        codec.stop();
        codec.release();
        extractor.release();
    }
}
