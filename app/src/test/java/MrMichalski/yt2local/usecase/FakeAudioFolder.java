package MrMichalski.yt2local.usecase;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

final class FakeAudioFolder implements AudioFolder {

    final Map<String, byte[]> files = new LinkedHashMap<>();
    final Map<String, Map<String, byte[]>> subfolders = new HashMap<>();
    final Set<String> undeletable = new HashSet<>();
    boolean failMoves;

    void put(String name, String content) {
        files.put(name, content.getBytes(StandardCharsets.UTF_8));
    }

    String read(String name) {
        byte[] bytes = files.get(name);
        return bytes == null ? null : new String(bytes, StandardCharsets.UTF_8);
    }

    Map<String, byte[]> subfolder(String name) {
        return subfolders.computeIfAbsent(name, k -> new LinkedHashMap<>());
    }

    @Override
    public void copyOut(String name, File target) throws IOException {
        byte[] bytes = files.get(name);
        if (bytes == null) throw new IOException(name + " was not found");
        Files.write(target.toPath(), bytes);
    }

    @Override
    public String importNew(File source, String desiredName, String mime) throws IOException {
        String name = unique(files.keySet(), desiredName);
        files.put(name, Files.readAllBytes(source.toPath()));
        return name;
    }

    @Override
    public String rename(String name, String desiredName) throws IOException {
        byte[] bytes = files.get(name);
        if (bytes == null) throw new IOException(name + " was not found");
        if (name.equals(desiredName)) return name;
        files.remove(name);
        String target = unique(files.keySet(), desiredName);
        files.put(target, bytes);
        return target;
    }

    @Override
    public String moveToSubfolder(String name, String subfolder) throws IOException {
        byte[] bytes = files.get(name);
        if (bytes == null) return null;
        if (failMoves) throw new IOException("could not move " + name);
        Map<String, byte[]> target = subfolder(subfolder);
        String moved = unique(target.keySet(), name);
        target.put(moved, bytes);
        files.remove(name);
        return moved;
    }

    @Override
    public String copyFromSubfolder(String subfolder, String name, String desiredName,
                                    String mime) throws IOException {
        byte[] bytes = subfolder(subfolder).get(name);
        if (bytes == null) throw new IOException(name + " was not found");
        String copy = unique(files.keySet(), desiredName);
        files.put(copy, bytes);
        return copy;
    }

    @Override
    public void delete(String name) throws IOException {
        if (!files.containsKey(name)) return;
        if (undeletable.contains(name)) throw new IOException("could not delete " + name);
        files.remove(name);
    }

    @Override
    public void deleteFromSubfolder(String subfolder, String name) {
        subfolder(subfolder).remove(name);
    }

    private static String unique(Set<String> taken, String desired) {
        if (!taken.contains(desired)) return desired;
        int dot = desired.lastIndexOf('.');
        String base = dot > 0 ? desired.substring(0, dot) : desired;
        String extension = dot > 0 ? desired.substring(dot) : "";
        for (int i = 2; ; i++) {
            String candidate = base + " (" + i + ")" + extension;
            if (!taken.contains(candidate)) return candidate;
        }
    }
}
