package MrMichalski.yt2local.util;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;

public final class Streams {

    private static final int CHUNK = 64 * 1024;

    private Streams() {
    }

    public static byte[] readAll(InputStream in) throws IOException {
        return readAll(in, Long.MAX_VALUE);
    }

    public static byte[] readAll(InputStream in, long maxBytes) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] chunk = new byte[CHUNK];
        long total = 0;
        int n;
        while ((n = in.read(chunk)) != -1) {
            total += n;
            if (total > maxBytes) throw new IOException("more than " + maxBytes + " bytes");
            out.write(chunk, 0, n);
        }
        return out.toByteArray();
    }

    public static long copy(InputStream in, File target) throws IOException {
        long total = 0;
        try (OutputStream out = new FileOutputStream(target)) {
            byte[] chunk = new byte[CHUNK];
            int n;
            while ((n = in.read(chunk)) != -1) {
                out.write(chunk, 0, n);
                total += n;
            }
            out.flush();
        }
        return total;
    }
}
