package net.notaglitch.SolarSim;

import java.util.Locale;

/**
 * Three server-routed C7 public/game-scoped channels. Private/direct and group
 * messages require separate NAG-account authorization and are NOT exposed here.
 */
final class ChatChannels {
    static final String GLOBAL = "global", TRADING = "trading", ALLIANCE = "alliance";
    static final String[] KEYS = {GLOBAL, TRADING, ALLIANCE};
    static final String[] NAMES = {"Global", "Trading", "Alliance"};
    static final int MAX_CHARS = 512, MAX_WIRE = 2048;

    static final class Packet {
        final int sender;
        final String channel, text;
        Packet(int sender, String channel, String text) {
            this.sender = sender;
            this.channel = channel;
            this.text = text;
        }
    }

    private ChatChannels() {}

    static String channel(String input) {
        if (input == null) return null;
        String key = input.trim().toLowerCase(Locale.ROOT);
        for (String allowed : KEYS) if (allowed.equals(key)) return allowed;
        return null;
    }

    static String clean(String input) {
        if (input == null) return null;
        StringBuilder out = new StringBuilder(Math.min(MAX_CHARS, input.length()));
        for (int i = 0; i < input.length();) {
            int codePoint = input.codePointAt(i);
            int units = Character.charCount(codePoint);
            if (out.length() + units > MAX_CHARS) break;
            out.appendCodePoint(Character.isISOControl(codePoint) ? ' ' : codePoint);
            i += units;
        }
        String result = out.toString().trim();
        return result.isEmpty() ? null : result;
    }

    /** Client requests never contain a trusted sender identity. */
    static Packet fromClient(String wire) {
        if (wire == null || wire.length() > MAX_WIRE) return null;
        int tab = wire.indexOf('\t');
        if (tab <= 0) return null;
        String channel = channel(wire.substring(0, tab));
        String text = clean(wire.substring(tab + 1));
        return channel == null || text == null ? null : new Packet(-1, channel, text);
    }

    /** Only messages originating at the trusted game host may be parsed as broadcasts. */
    static Packet fromHost(String wire) {
        if (wire == null || wire.length() > MAX_WIRE) return null;
        int first = wire.indexOf('\t');
        if (first <= 0) return null;
        int second = wire.indexOf('\t', first + 1);
        if (second <= first + 1) return null;
        try {
            int sender = Integer.parseInt(wire.substring(0, first));
            if (sender < 0 || sender > Net.MAX_DEDICATED_PLAYERS) return null;
            String channel = channel(wire.substring(first + 1, second));
            String text = clean(wire.substring(second + 1));
            return channel == null || text == null ? null : new Packet(sender, channel, text);
        } catch (NumberFormatException invalid) {
            return null;
        }
    }

    static String clientWire(String channel, String text) {
        return channel + "\t" + text;
    }

    static String hostWire(int verifiedSender, String channel, String text) {
        return verifiedSender + "\t" + channel + "\t" + text;
    }
}
