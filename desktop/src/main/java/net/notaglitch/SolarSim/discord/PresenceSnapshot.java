package net.notaglitch.SolarSim.discord;

import java.util.Objects;

public final class PresenceSnapshot {
    public final String details;
    public final String state;
    public final long startEpochMs;
    public final String largeImage;
    public final String largeText;
    public final String smallImage;
    public final String smallText;
    public final String partyId;
    public final int partySize;
    public final int partyMax;
    public final boolean partyPublic;
    public final String joinSecret;

    public PresenceSnapshot(
            String details,
            String state,
            long startEpochMs,
            String largeImage,
            String largeText,
            String smallImage,
            String smallText,
            String partyId,
            int partySize,
            int partyMax,
            boolean partyPublic,
            String joinSecret) {
        this.details = clampText(details, 128);
        this.state = clampText(state, 128);
        this.startEpochMs = Math.max(0L, startEpochMs);
        this.largeImage = clampAsset(largeImage, 300);
        this.largeText = clampText(largeText, 128);
        this.smallImage = clampAsset(smallImage, 300);
        this.smallText = clampText(smallText, 128);
        this.partyId = clampText(partyId, 128);
        this.partySize = partySize;
        this.partyMax = partyMax;
        this.partyPublic = partyPublic;
        this.joinSecret = clampText(joinSecret, 128);
    }

    static String clampText(String s, int maxLen) {
        if (s == null) return null;
        String t = s.trim();
        if (t.length() < 2) return null;
        return t.length() <= maxLen ? t : t.substring(0, maxLen);
    }

    static String clampAsset(String s, int maxLen) {
        if (s == null) return null;
        String t = s.trim();
        if (t.isEmpty()) return null;
        return t.length() <= maxLen ? t : t.substring(0, maxLen);
    }

    public boolean hasParty() {
        return partyId != null && partySize >= 1 && partyMax >= partySize;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (!(o instanceof PresenceSnapshot)) return false;
        PresenceSnapshot that = (PresenceSnapshot) o;
        return startEpochMs == that.startEpochMs
                && partySize == that.partySize
                && partyMax == that.partyMax
                && partyPublic == that.partyPublic
                && Objects.equals(details, that.details)
                && Objects.equals(state, that.state)
                && Objects.equals(largeImage, that.largeImage)
                && Objects.equals(largeText, that.largeText)
                && Objects.equals(smallImage, that.smallImage)
                && Objects.equals(smallText, that.smallText)
                && Objects.equals(partyId, that.partyId)
                && Objects.equals(joinSecret, that.joinSecret);
    }

    @Override
    public int hashCode() {
        return Objects.hash(details, state, startEpochMs, largeImage, largeText,
                smallImage, smallText, partyId, partySize, partyMax, partyPublic, joinSecret);
    }
}
