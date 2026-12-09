package MrMichalski.yt2local.model;

import androidx.annotation.Nullable;

public class Remote {

    public static final String ON_REMOVED_KEEP = "keep";
    public static final String ON_REMOVED_FORGET = "forget";

    public String provider = "youtube";
    @Nullable public String id;
    @Nullable public String url;
    public String title;
    public String addedAt;
    @Nullable public String lastSyncedAt;
    public String onRemoved = ON_REMOVED_KEEP;

    public boolean forgetsRemoved() {
        return ON_REMOVED_FORGET.equals(onRemoved);
    }
}
