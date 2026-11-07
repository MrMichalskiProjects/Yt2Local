package MrMichalski.yt2local.engine;

import android.media.MediaCodec;
import android.media.MediaExtractor;
import android.media.MediaFormat;
import android.media.MediaMuxer;
import android.os.Build;
import android.util.Log;

import androidx.annotation.RequiresApi;

import java.io.File;
import java.io.IOException;
import java.nio.ByteBuffer;

public final class OggRemuxer {

    private static final String TAG = "OggRemuxer";
    private static final int BUFFER_SIZE = 1024 * 1024;

    private OggRemuxer() {
    }

    @RequiresApi(Build.VERSION_CODES.Q)
    public static File remux(File input, File outputDir) throws IOException {
        String name = input.getName();
        File output = oggFile(input, outputDir);

        MediaExtractor extractor = new MediaExtractor();
        MediaMuxer muxer = null;
        boolean started = false;

        try {
            extractor.setDataSource(input.getAbsolutePath());
            OpusTrack audio = selectOpusTrack(extractor, name);
            extractor.selectTrack(audio.index);

            muxer = new MediaMuxer(output.getAbsolutePath(),
                    MediaMuxer.OutputFormat.MUXER_OUTPUT_OGG);
            int track = muxer.addTrack(audio.format);
            muxer.start();
            started = true;

            copySamples(extractor, muxer, track, audio.format);
            return output;
        } catch (Exception e) {
            output.delete();
            Log.w(TAG, "could not remux " + name, e);
            if (e instanceof IOException) throw (IOException) e;
            throw new IOException("could not remux " + name, e);
        } finally {
            release(muxer, started);
            extractor.release();
        }
    }

    private static File oggFile(File input, File outputDir) {
        String name = input.getName();
        int dot = name.lastIndexOf('.');
        String base = dot > 0 ? name.substring(0, dot) : name;
        return new File(outputDir, base + ".opus");
    }

    private static OpusTrack selectOpusTrack(MediaExtractor extractor, String name)
            throws IOException {
        for (int i = 0; i < extractor.getTrackCount(); i++) {
            MediaFormat format = extractor.getTrackFormat(i);
            String mime = format.getString(MediaFormat.KEY_MIME);
            if (mime == null || !mime.startsWith("audio/")) continue;
            if (!"audio/opus".equalsIgnoreCase(mime)) {
                throw new IOException("Ogg remux only supports Opus, found " + mime);
            }
            return new OpusTrack(i, format);
        }
        throw new IOException("no audio track in " + name);
    }

    private static void copySamples(MediaExtractor extractor, MediaMuxer muxer,
                                    int track, MediaFormat format) {
        int size = format.containsKey(MediaFormat.KEY_MAX_INPUT_SIZE)
                ? format.getInteger(MediaFormat.KEY_MAX_INPUT_SIZE)
                : BUFFER_SIZE;
        if (size < BUFFER_SIZE) size = BUFFER_SIZE;

        ByteBuffer buffer = ByteBuffer.allocateDirect(size);
        MediaCodec.BufferInfo info = new MediaCodec.BufferInfo();

        while (true) {
            buffer.clear();
            int sampleSize = extractor.readSampleData(buffer, 0);
            if (sampleSize < 0) break;

            buffer.position(0);
            buffer.limit(sampleSize);
            info.offset = 0;
            info.size = sampleSize;
            info.presentationTimeUs = extractor.getSampleTime();
            info.flags = toBufferFlags(extractor.getSampleFlags());
            muxer.writeSampleData(track, buffer, info);
            extractor.advance();
        }
    }

    private static int toBufferFlags(int sampleFlags) {
        int flags = 0;
        if ((sampleFlags & MediaExtractor.SAMPLE_FLAG_SYNC) != 0) {
            flags |= MediaCodec.BUFFER_FLAG_KEY_FRAME;
        }
        if ((sampleFlags & MediaExtractor.SAMPLE_FLAG_PARTIAL_FRAME) != 0) {
            flags |= MediaCodec.BUFFER_FLAG_PARTIAL_FRAME;
        }
        return flags;
    }

    private static void release(MediaMuxer muxer, boolean started) {
        if (muxer == null) return;
        if (started) {
            try {
                muxer.stop();
            } catch (Exception e) {
                Log.w(TAG, "could not stop muxer", e);
            }
        }
        try {
            muxer.release();
        } catch (Exception ignored) {
        }
    }

    private static final class OpusTrack {
        final int index;
        final MediaFormat format;

        OpusTrack(int index, MediaFormat format) {
            this.index = index;
            this.format = format;
        }
    }
}
