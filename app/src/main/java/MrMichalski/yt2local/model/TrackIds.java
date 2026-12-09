package MrMichalski.yt2local.model;

import java.security.SecureRandom;
import java.util.Set;

public final class TrackIds {

    private static final char[] ALPHABET = "abcdefghijklmnopqrstuvwxyz234567".toCharArray();
    private static final int LENGTH = 8;
    private static final SecureRandom RANDOM = new SecureRandom();

    private TrackIds() {
    }

    public static String newId() {
        char[] out = new char[LENGTH];
        for (int i = 0; i < LENGTH; i++) {
            out[i] = ALPHABET[RANDOM.nextInt(ALPHABET.length)];
        }
        return new String(out);
    }

    public static String newId(Set<String> taken) {
        String id;
        do {
            id = newId();
        } while (taken.contains(id));
        return id;
    }

    public static boolean isValid(String id) {
        if (id == null || id.length() != LENGTH) return false;
        for (int i = 0; i < id.length(); i++) {
            char c = id.charAt(i);
            boolean ok = (c >= 'a' && c <= 'z') || (c >= '2' && c <= '7');
            if (!ok) return false;
        }
        return true;
    }
}
