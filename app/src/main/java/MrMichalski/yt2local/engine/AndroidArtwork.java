package MrMichalski.yt2local.engine;

import android.graphics.BitmapFactory;

import org.jaudiotagger.tag.images.StandardArtwork;

public final class AndroidArtwork extends StandardArtwork {

    @Override
    public boolean setImageFromData() {
        byte[] data = getBinaryData();
        if (data == null || data.length == 0) return false;

        BitmapFactory.Options options = new BitmapFactory.Options();
        options.inJustDecodeBounds = true;
        BitmapFactory.decodeByteArray(data, 0, data.length, options);
        if (options.outWidth <= 0 || options.outHeight <= 0) return false;

        setWidth(options.outWidth);
        setHeight(options.outHeight);
        return true;
    }

    @Override
    public Object getImage() {
        byte[] data = getBinaryData();
        return data == null ? null : BitmapFactory.decodeByteArray(data, 0, data.length);
    }
}
