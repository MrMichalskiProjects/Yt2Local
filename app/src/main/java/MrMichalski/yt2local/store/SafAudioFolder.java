package MrMichalski.yt2local.store;

import android.content.Context;
import android.net.Uri;

import androidx.annotation.Nullable;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.util.Map;

import MrMichalski.yt2local.model.FileNames;
import MrMichalski.yt2local.model.MediaTypes;
import MrMichalski.yt2local.usecase.AudioFolder;
import MrMichalski.yt2local.util.Streams;

public final class SafAudioFolder implements AudioFolder {

    private final Context ctx;
    private final Uri folder;

    public SafAudioFolder(Context ctx, String folderUri) {
        this.ctx = ctx.getApplicationContext();
        this.folder = Uri.parse(folderUri);
    }

    @Override
    public void copyOut(String name, File target) throws IOException {
        Uri doc = require(folder, name);
        try (InputStream in = ctx.getContentResolver().openInputStream(doc)) {
            if (in == null) throw new IOException("cannot read " + name);
            Streams.copy(in, target);
        }
    }

    @Override
    public String importNew(File source, String desiredName, String mime) throws IOException {
        String name = Saf.uniqueName(Saf.listChildren(ctx, folder), desiredName, null);
        Uri copy = Saf.copyInto(ctx, source, folder, name, mime);
        String actual = Saf.nameOf(ctx, copy);
        return actual == null ? name : actual;
    }

    @Override
    public String rename(String name, String desiredName) throws IOException {
        Map<String, Uri> children = Saf.listChildren(ctx, folder);
        Uri doc = children.get(name);
        if (doc == null) throw new IOException(name + " was not found");

        String target = Saf.uniqueName(children, desiredName, doc);
        if (target.equals(name)) return name;

        Uri renamed = Saf.rename(ctx, doc, target);
        if (renamed == null) return name;
        String actual = Saf.nameOf(ctx, renamed);
        return actual == null ? target : actual;
    }

    @Nullable
    @Override
    public String moveToSubfolder(String name, String subfolder) throws IOException {
        Uri doc = Saf.findChild(ctx, folder, name);
        if (doc == null) return null;

        Uri target = Saf.ensureFolder(ctx, folder, subfolder);
        if (target == null) throw new IOException("could not create " + subfolder + "/");
        String unique = Saf.uniqueName(Saf.listChildren(ctx, target), name, null);
        Saf.Copy moved = Saf.copyNew(ctx, doc, target, unique,
                MediaTypes.audio(FileNames.extensionOf(name, "bin")));
        if (!Saf.delete(ctx, doc)) {
            Saf.delete(ctx, moved.uri);
            throw new IOException("could not move " + name + " to " + subfolder + "/");
        }
        return moved.name;
    }

    @Override
    public String copyFromSubfolder(String subfolder, String name, String desiredName,
                                    String mime) throws IOException {
        Uri source = require(require(folder, subfolder), name);
        String unique = Saf.uniqueName(Saf.listChildren(ctx, folder), desiredName, null);
        return Saf.copyNew(ctx, source, folder, unique, mime).name;
    }

    @Override
    public void delete(String name) throws IOException {
        delete(folder, name);
    }

    @Override
    public void deleteFromSubfolder(String subfolder, String name) throws IOException {
        Uri parent = Saf.findChild(ctx, folder, subfolder);
        if (parent != null) delete(parent, name);
    }

    private void delete(Uri parent, String name) throws IOException {
        Uri doc = Saf.findChild(ctx, parent, name);
        if (doc != null && !Saf.delete(ctx, doc)) {
            throw new IOException("could not delete " + name);
        }
    }

    private Uri require(Uri parent, String name) throws IOException {
        Uri doc = Saf.findChild(ctx, parent, name);
        if (doc == null) throw new IOException(name + " was not found");
        return doc;
    }
}
