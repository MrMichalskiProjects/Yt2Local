package MrMichalski.yt2local.model;

public final class FileNames {

    private static final int MAX_LENGTH = 120;

    private FileNames() {
    }

    public static String sanitize(String raw) {
        if (raw == null) return "untitled";

        StringBuilder out = new StringBuilder(raw.length());
        boolean lastWasSpace = false;
        for (int i = 0; i < raw.length(); i++) {
            char c = raw.charAt(i);
            boolean illegal = c == '/' || c == '\\' || c == ':' || c == '*' || c == '?'
                    || c == '"' || c == '<' || c == '>' || c == '|' || c < 0x20 || c == 0x7f;
            if (illegal || Character.isWhitespace(c)) {
                if (!lastWasSpace) {
                    out.append(' ');
                    lastWasSpace = true;
                }
            } else {
                out.append(c);
                lastWasSpace = false;
            }
        }

        String s = out.toString().trim();
        if (s.length() > MAX_LENGTH) {
            s = s.substring(0, MAX_LENGTH).trim();
        }
        while (s.endsWith(".")) {
            s = s.substring(0, s.length() - 1).trim();
        }
        return s.isEmpty() ? "untitled" : s;
    }

    public static String extensionOf(String fileName, String fallback) {
        int dot = fileName.lastIndexOf('.');
        if (dot < 0 || dot == fileName.length() - 1) return fallback;
        return fileName.substring(dot + 1).toLowerCase(java.util.Locale.US);
    }
}
