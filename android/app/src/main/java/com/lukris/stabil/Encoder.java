package com.lukris.stabil;

import android.content.Context;
import android.media.Image;
import android.media.MediaCodec;
import android.media.MediaCodecInfo;
import android.media.MediaExtractor;
import android.media.MediaFormat;
import android.media.MediaMuxer;
import android.net.Uri;
import java.io.IOException;
import java.nio.ByteBuffer;

/** Menulis frame I420 menjadi MP4 H.264 dan menyalin audio aslinya. */
public class Encoder {
    private final MediaCodec codec;
    private final MediaMuxer muxer;
    private final MediaCodec.BufferInfo info = new MediaCodec.BufferInfo();
    private final MediaExtractor audio = new MediaExtractor();
    private final int width, height;
    private int videoTrack = -1, audioTrack = -1;
    private boolean started;

    public Encoder(Context context, Uri source, String path, int w, int h, int fps, int rotation) throws IOException {
        width = w;
        height = h;
        MediaFormat f = MediaFormat.createVideoFormat("video/avc", w, h);
        f.setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420Flexible);
        f.setInteger(MediaFormat.KEY_BIT_RATE, (int) Math.min(16000000L, Math.max(4000000L, (long) w * h * fps / 3)));
        f.setInteger(MediaFormat.KEY_FRAME_RATE, fps);
        f.setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 1);
        codec = MediaCodec.createEncoderByType("video/avc");
        codec.configure(f, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE);
        codec.start();
        muxer = new MediaMuxer(path, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4);
        muxer.setOrientationHint(rotation);
        audio.setDataSource(context, source, null);
    }

    public void write(byte[] i420, long timeUs) {
        int in;
        while ((in = codec.dequeueInputBuffer(10000)) < 0) drain(false);
        Image image = codec.getInputImage(in);
        int offset = 0;
        for (int p = 0; p < 3; p++) {
            Image.Plane plane = image.getPlanes()[p];
            ByteBuffer buf = plane.getBuffer();
            int rs = plane.getRowStride(), ps = plane.getPixelStride();
            int pw = p == 0 ? width : width / 2, ph = p == 0 ? height : height / 2;
            for (int y = 0; y < ph; y++) {
                for (int x = 0; x < pw; x++) buf.put(y * rs + x * ps, i420[offset++]);
            }
        }
        codec.queueInputBuffer(in, 0, width * height * 3 / 2, timeUs, 0);
        drain(false);
    }

    private void drain(boolean end) {
        while (true) {
            int out = codec.dequeueOutputBuffer(info, end ? 10000 : 0);
            if (out == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                videoTrack = muxer.addTrack(codec.getOutputFormat());
                int a = Decoder.findTrack(audio, "audio/");
                if (a >= 0) {
                    try {
                        audioTrack = muxer.addTrack(audio.getTrackFormat(a));
                        audio.selectTrack(a);
                    } catch (RuntimeException e) {
                        audioTrack = -1; // format audio tidak didukung MP4
                    }
                }
                muxer.start();
                started = true;
            } else if (out >= 0) {
                if ((info.flags & MediaCodec.BUFFER_FLAG_CODEC_CONFIG) == 0 && info.size > 0 && started) {
                    muxer.writeSampleData(videoTrack, codec.getOutputBuffer(out), info);
                }
                codec.releaseOutputBuffer(out, false);
                if ((info.flags & MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) return;
            } else if (!end) {
                return;
            }
        }
    }

    public void finish() {
        int in;
        while ((in = codec.dequeueInputBuffer(10000)) < 0) drain(false);
        codec.queueInputBuffer(in, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM);
        drain(true);
        if (audioTrack >= 0) {
            ByteBuffer b = ByteBuffer.allocate(1 << 20);
            MediaCodec.BufferInfo a = new MediaCodec.BufferInfo();
            int n;
            while ((n = audio.readSampleData(b, 0)) >= 0) {
                a.set(0, n, audio.getSampleTime(), MediaCodec.BUFFER_FLAG_KEY_FRAME);
                muxer.writeSampleData(audioTrack, b, a);
                audio.advance();
            }
        }
        muxer.stop();
        close();
    }

    public void close() {
        try {
            codec.release();
            muxer.release();
            audio.release();
        } catch (RuntimeException ignored) {
        }
    }
}
