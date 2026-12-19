package net.notaglitch.SolarSim;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;

import java.util.ArrayList;
import java.util.Locale;
import java.util.Map;

/**
 * The Galaxy Hub: the social centre of the galaxy map. One panel gathers
 * - a feed of everything that happens across the galaxy (news, star births, players' doings, pings),
 * - the players sharing a co-op galaxy and where each one is,
 * - the civilizations you have met, with a way into diplomacy.
 * Pings put a pulsing marker on a star on every player's map.
 *
 * Chat is not in the hub: it is a small icon at the bottom left of the game and the galaxy
 * map (see "the chat" below). It opens over the game with Global, Trading and Alliance tabs,
 * starts on Global, sends "/" lines as commands, and fades to a quarter when left alone.
 */
final class Hub {
    final CivView cv;
    final SimView v;

    static final int F_NEWS = 0, F_CHAT = 1, F_MARK = 2, F_EVENT = 3, F_DIP = 4, F_SYS = 5;
    static final int T_FEED = 0, T_PLAYERS = 1, T_CIVS = 2, T_HAZ = 3;
    static final int C_HUB = 5100, C_HUB_CLOSE = 5101, C_HUB_PING = 5103, C_HUB_TAB = 5110,
            C_HUB_FIND = 5130, C_HUB_TALK = 5200, C_HUB_CIV = 5400, C_HUB_ROW = 5600, C_HUB_HAZ = 5700, C_HUB_HAZ_SHOW = 6050, C_HUB_HAZ_OPEN = 6060;
    static final int HAZ_ROWS = 300;
    /** the chat's own targets (it handles its touches itself, ahead of the game's buttons) */
    static final int C_CHAT_TOGGLE = 64000, C_CHAT_SAY = 64002, C_CHAT_SLASH = 64003, C_CHAT_CHANNEL = 64010;
    /** the hazard list as last drawn (rows point into it) */
    private ArrayList<Galaxy.StarSys> hazList = new ArrayList<>();
    /** which hazard stars to list: 0 all, 1 charted, 2 mining */
    int hazShow;
    static final int MAX_FEED = 80, MAX_CHAT = 120;
    static final float MARK_SECONDS = 25f;
    static final int[] PCOL = {0xFF66C8FF, 0xFFFFB45A, 0xFF8CF08C, 0xFFFF7AD0};

    static final class Feed {
        int kind, who = -1, sys = -1;
        String title, text;
        String channel = ChatChannels.GLOBAL;
        String author;
        double day;
        /** uptime when it arrived (chat lines) */
        long at;
    }

    static final class Mark {
        int sys, who;
        long start;
    }

    final ArrayList<Feed> feed = new ArrayList<>();
    /** chat lines and the host's answers to commands, oldest first */
    final ArrayList<Feed> chatLog = new ArrayList<>();
    final ArrayList<Mark> marks = new ArrayList<>();
    boolean open;
    /** the chat is opened up (tabs, history, input line); closed it is just the icon */
    boolean floatingChatOpen;
    int tab;
    /** the chat tab being read and written to: Global unless the player picks another */
    int chatChannelIndex;
    /** feed items not seen yet */
    int unread;
    /** chat lines not seen yet, per channel */
    final int[] chatUnread = new int[ChatChannels.KEYS.length];
    float scroll, maxScroll;
    final RectF rect = new RectF(), content = new RectF(), tmp = new RectF();
    /** buttons from this index on were drawn clipped by the hub itself */
    int btnFrom = Integer.MAX_VALUE;
    private Canvas oc;
    private float oy;

    Hub(CivView cv) {
        this.cv = cv;
        this.v = cv.v;
    }

    private Galaxy seen;

    /** a different galaxy (new game, a load, joining a host): start the hub afresh */
    void sync() {
        if (v.galaxy != seen) {
            seen = v.galaxy;
            reset();
        }
    }

    void reset() {
        feed.clear();
        chatLog.clear();
        chatChannelIndex = 0;
        java.util.Arrays.fill(chatUnread, 0);
        marks.clear();
        open = false;
        floatingChatOpen = false;
        chatScroll = 0;
        unread = 0;
        scroll = 0;
    }

    /** The host supplies verified account names, distinct from civilization names. */
    String displayPlayer(int id) {
        return coop() ? v.coop.net.playerName(id) : pname(id);
    }

    /** a player's name: with a dedicated server (which isn't a player) the seats count from 1 */
    static String pname(int id) {
        return "Player " + (Net.hostIsServer ? id : id + 1);
    }

    static int pcol(int id) {
        return PCOL[((id % PCOL.length) + PCOL.length) % PCOL.length];
    }

    boolean coop() {
        return v.coop != null && !v.coop.net.closed;
    }

    int myId() {
        return coop() ? v.coop.net.myId : 0;
    }

    double day() {
        return cv.civ != null ? cv.civ.day : 0;
    }

    // =========================================================== feed

    Feed add(int kind, int who, int sys, String title, String text) {
        sync();
        Feed f = new Feed();
        f.kind = kind;
        f.who = who;
        f.sys = sys;
        f.title = title;
        f.text = text;
        f.day = day();
        feed.add(f);
        while (feed.size() > MAX_FEED) feed.remove(0);
        if (!watching()) unread++;
        return f;
    }

    /** the feed is on screen right now */
    boolean watching() {
        return open && v.galaxyOpen && tab == T_FEED;
    }

    void news(String title, String body, int sys) {
        add(F_NEWS, -1, sys, title, body);
    }

    /** a player's doings shared over co-op ("Player 2: reached orbit of ...") */
    void event(String text) {
        int who = -1;
        String t = text;
        if (t.startsWith("Player ") && t.indexOf(": ") > 7) { // a joiner's own doings
            try {
                who = Integer.parseInt(t.substring(7, t.indexOf(": ")).trim()) - 1;
                t = t.substring(t.indexOf(": ") + 2);
            } catch (NumberFormatException e) {
                who = -1;
            }
        }
        // news every copy of the galaxy tells by itself: already in the feed
        for (int i = feed.size() - 1; i >= Math.max(0, feed.size() - 30); i--) {
            Feed f = feed.get(i);
            if ((f.kind == F_NEWS || f.kind == F_DIP) && t.equals(f.title)) return;
        }
        if (who < 0 && t.length() > 6 && t.equals(t.toUpperCase(Locale.US))) add(F_NEWS, -1, -1, t, null); // a headline the host's copy told
        else add(F_EVENT, who, -1, null, t);
    }

    void chat(int who, String text) {
        chat(who, ChatChannels.GLOBAL, text);
    }

    void chat(int who, String channel, String text) {
        logChat(F_CHAT, who, null, channel, text);
        if (who != myId()) {
            if (!chatSeen()) v.toast("[" + channel + "] " + displayPlayer(who) + ": " + text);
            Sfx.play(Sfx.ORBIT);
        }
    }

    /** Chat sent from a NAG-authenticated website session by an offline or online member. */
    void chatNamed(String author, String channel, String text) {
        String key = ChatChannels.channel(channel);
        String clean = ChatChannels.clean(text);
        String name = ChatChannels.clean(author);
        if (key == null || clean == null || name == null) return;
        logChat(F_CHAT, -1, name, key, clean);
        if (!chatSeen()) v.toast("[" + key + "] " + name + ": " + clean);
        Sfx.play(Sfx.ORBIT);
    }

    /** The host's answer to this player's own command: shown in the chat, on every tab. */
    void system(String text) {
        if (text == null) return;
        for (String line : text.split("\n")) {
            String clean = ChatChannels.clean(line);
            if (clean != null) logChat(F_SYS, -1, null, null, clean);
        }
        if (!chatSeen()) v.toast(text.length() > 160 ? text.substring(0, 160) + "…" : text);
    }

    /** a line for the chat; it wakes the chat up and counts as unread until its tab is read */
    Feed logChat(int kind, int who, String author, String channel, String text) {
        sync();
        Feed f = new Feed();
        f.kind = kind;
        f.who = who;
        f.author = author;
        f.channel = channel;
        f.text = text;
        f.day = day();
        f.at = android.os.SystemClock.uptimeMillis();
        chatLog.add(f);
        while (chatLog.size() > MAX_CHAT) chatLog.remove(0);
        int ch = channelIndex(channel);
        boolean reading = floatingChatOpen && (ch < 0 || ch == chatChannelIndex);
        if (!reading && ch >= 0 && who != myId()) chatUnread[ch]++;
        wakeChat();
        return f;
    }

    static int channelIndex(String channel) {
        if (channel == null) return -1;
        for (int i = 0; i < ChatChannels.KEYS.length; i++) if (ChatChannels.KEYS[i].equals(channel)) return i;
        return -1;
    }

    void mark(int who, int sys) {
        Galaxy.StarSys st = cv.sysAt(sys);
        if (st == null) return;
        for (int i = marks.size() - 1; i >= 0; i--) if (marks.get(i).who == who) marks.remove(i); // one ping per player at a time
        Mark m = new Mark();
        m.sys = sys;
        m.who = who;
        m.start = android.os.SystemClock.uptimeMillis();
        marks.add(m);
        add(F_MARK, who, sys, null, (who == myId() ? "You" : displayPlayer(who)) + " pinged " + st.name);
        if (who != myId()) {
            if (!watching()) v.toast(displayPlayer(who) + " pinged " + st.name + (v.galaxyOpen ? "" : " · see the galaxy map"));
            Sfx.play(Sfx.ORBIT);
        }
    }

    // =========================================================== actions

    /** sends a line typed into the chat: a "/" line is a command, anything else goes to the open tab */
    void say(String text) {
        if (text == null || !coop()) return;
        String t = Net.clean(text).trim();
        if (t.length() == 0) return;
        wakeChat();
        if (ChatCommands.isCommand(t)) {
            v.coop.command(t);
            return;
        }
        if (t.length() > 160) t = t.substring(0, 160);
        v.coop.chat(ChatChannels.KEYS[chatChannelIndex], t);
    }

    void openHub() {
        open = true;
        v.gSel = null;
        scroll = 0;
        if (tab == T_FEED) unread = 0;
    }

    /** centres the galaxy map on a star and selects it */
    void focus(int sys) {
        Galaxy.StarSys st = cv.sysAt(sys);
        if (st == null || st.merged) return;
        open = false;
        v.galaxyOpen = true;
        v.gSel = st;
        v.updGalRot();
        v.gcx = v.rX(st.x, st.y);
        v.gcy = v.rY(st.x, st.y);
        v.gzoom = Math.max(v.gzoom, ((0.46f * Math.min(v.getWidth(), v.getHeight())) / 1000.0f) * 3.0f);
    }

    /** every player and the star each one is looking at (-1: none), host first */
    ArrayList<int[]> players() {
        ArrayList<int[]> out = new ArrayList<>();
        if (!coop()) return out;
        Coop co = v.coop;
        if (co.host()) {
            out.add(new int[]{0, co.mySys()});
            for (Net.Peer p : co.net.peers) if (p.alive && p.id > 0) out.add(new int[]{p.id, p.sys});
        } else {
            boolean me = false;
            for (Map.Entry<Integer, Integer> e : co.viewers.entrySet()) {
                int id = e.getKey();
                if (id == co.net.myId) {
                    me = true;
                    out.add(new int[]{id, co.mySys()});
                } else out.add(new int[]{id, e.getValue()});
            }
            if (!me) out.add(new int[]{co.net.myId, co.mySys()});
            // On a dedicated server seat 0 is the server itself, which isn't a player.
            if (Net.hostIsServer) for (int i = out.size() - 1; i >= 0; i--) if (out.get(i)[0] == 0) out.remove(i);
            java.util.Collections.sort(out, new java.util.Comparator<int[]>() {
                @Override
                public int compare(int[] a, int[] b) {
                    return a[0] - b[0];
                }
            });
        }
        return out;
    }

    boolean ui(int id) {
        if (id == C_CHAT_TOGGLE) {
            setChatOpen(!floatingChatOpen);
            return true;
        }
        if (id >= C_CHAT_CHANNEL && id < C_CHAT_CHANNEL + ChatChannels.KEYS.length) {
            chatChannelIndex = id - C_CHAT_CHANNEL;
            chatUnread[chatChannelIndex] = 0;
            chatScroll = 0;
            wakeChat();
            return true;
        }
        if (id == C_CHAT_SAY || id == C_CHAT_SLASH) {
            typeChat(id == C_CHAT_SLASH ? "/" : "");
            return true;
        }
        if (id == C_HUB) {
            if (open) open = false;
            else openHub();
            return true;
        }
        if (id == C_HUB_CLOSE) {
            open = false;
            return true;
        }
        if (id >= C_HUB_HAZ && id < C_HUB_HAZ + HAZ_ROWS) {
            int i = id - C_HUB_HAZ;
            if (i < hazList.size()) focus(hazList.get(i).index);
            return true;
        }
        if (id == C_HUB_HAZ_OPEN) {
            openHazards();
            return true;
        }
        if (id >= C_HUB_HAZ_SHOW && id < C_HUB_HAZ_SHOW + 3) {
            hazShow = id - C_HUB_HAZ_SHOW;
            scroll = 0;
            return true;
        }
        if (id >= C_HUB_TAB && id < C_HUB_TAB + 4) {
            tab = id - C_HUB_TAB;
            scroll = 0;
            if (tab == T_FEED) unread = 0;
            return true;
        }
        if (id == C_HUB_PING) {
            if (v.gSel != null && coop()) v.coop.mark(v.gSel.index);
            return true;
        }
        if (id >= C_HUB_FIND && id < C_HUB_FIND + 64) {
            for (int[] pl : players()) if (pl[0] == id - C_HUB_FIND && pl[1] >= 0) focus(pl[1]);
            return true;
        }
        if (id >= C_HUB_TALK && id < C_HUB_TALK + 200) {
            open = false;
            cv.openDiplomacy(id - C_HUB_TALK);
            return true;
        }
        if (id >= C_HUB_CIV && id < C_HUB_CIV + 200) {
            Civ.Rival r = cv.civ.rival(id - C_HUB_CIV);
            if (r != null) focus(r.homeSys);
            return true;
        }
        if (id >= C_HUB_ROW && id < C_HUB_ROW + MAX_FEED) {
            int i = id - C_HUB_ROW;
            if (i < feed.size()) focus(feed.get(i).sys);
            return true;
        }
        return false;
    }

    // =========================================================== the chat (bottom left)

    /** fully shown this long after a touch or a new line, then it fades to IDLE_ALPHA */
    static final long CHAT_AWAKE_MS = 6000, CHAT_FADE_MS = 700;
    /** with the chat closed, a new line shows above the icon this long, then fades out (like Minecraft) */
    static final long PEEK_MS = 10000, PEEK_FADE_MS = 1500;
    static final float IDLE_ALPHA = 0.25f;
    static final int PEEK_LINES = 6;
    static final int CHAT_BODY = 1;

    long chatWake = -CHAT_AWAKE_MS * 10;
    /** drawn on the last frame: only then does the chat take touches */
    boolean chatShown;
    private long chatDrawnAt;
    final RectF chatIcon = new RectF(), chatPanel = new RectF(), chatHistory = new RectF(),
            chatInput = new RectF(), chatSlash = new RectF();
    final RectF[] chatTabs = new RectF[ChatChannels.KEYS.length];
    {
        for (int i = 0; i < chatTabs.length; i++) chatTabs[i] = new RectF();
    }
    /** how far the history is scrolled back from the newest line, in pixels */
    float chatScroll, chatMaxScroll;
    private int chatPressed;
    private boolean chatCaptured, chatDragging;
    private float chatDownY, chatLastY;

    void wakeChat() {
        chatWake = android.os.SystemClock.uptimeMillis();
    }

    void setChatOpen(boolean on) {
        if (!on) closeChatLine();
        floatingChatOpen = on;
        chatScroll = 0;
        if (on) chatUnread[chatChannelIndex] = 0;
        wakeChat();
    }

    /** the chat's input line while you type in it (the game's own prompt, drawn in place), or null */
    TextPrompt chatLine;

    boolean typingChat() { return chatLine != null && chatLine.open() && v.prompt == chatLine; }

    void closeChatLine() {
        if (typingChat()) chatLine.cancel();
        chatLine = null;
    }

    String chatHint() { return "Message " + ChatChannels.NAMES[chatChannelIndex] + ", or / for a command"; }

    /** starts typing in the chat's input line, already holding {@code start} ("/" to type a command), as in Minecraft:
     *  you type in the chat itself, Enter sends to the tab you're on, Esc (Back) puts the line away */
    void typeChat(String start) {
        if (!coop()) return;
        if (!floatingChatOpen) setChatOpen(true);
        wakeChat();
        if (typingChat()) { // already typing: "/" starts a command in an empty line
            if (start != null && !start.isEmpty() && chatLine.text.length() == 0) chatLine.insert(start);
            if (v.promptIme != null) v.promptIme.open(chatLine);
            return;
        }
        v.showPrompt(ChatChannels.NAMES[chatChannelIndex] + " chat", start, TextPrompt.TEXT, new SimView.TextCallback() {
            @Override
            public void done(String s) {
                say(s);
            }
        }, chatHint(), "Send", false);
        chatLine = v.prompt;
        if (chatLine != null) chatLine.inline = true;
    }

    /** the chat is on screen, so a new line needs no toast */
    boolean chatSeen() {
        return chatShown && android.os.SystemClock.uptimeMillis() - chatDrawnAt < 500;
    }

    /** 1 while in use, fading to a quarter once left alone */
    float chatAlpha(long now) {
        long idle = now - chatWake;
        if (chatCaptured || idle <= CHAT_AWAKE_MS) return 1f;
        float t = Math.min(1f, (idle - CHAT_AWAKE_MS) / (float) CHAT_FADE_MS);
        return 1f - (1f - IDLE_ALPHA) * t;
    }

    int chatUnreadTotal() {
        int n = 0;
        for (int u : chatUnread) n += u;
        return n;
    }

    /** this frame the chat is not on screen (a menu or a full panel covers it) */
    void hideChat() {
        chatShown = false;
        chatCaptured = false;
    }

    /**
     * The chat at the bottom left: a bubble icon; above it the newest lines for a few seconds while
     * it is closed; opened, its channel tabs, the history and an input line. Call it once the
     * screen's own buttons are laid out: it sits just above anything at the bottom left (the galaxy
     * card, the bottom panel) and clear of the display cutout and the home-gesture strip.
     */
    void drawChat(Canvas c) {
        if (!coop() || v.galaxy == null) {
            floatingChatOpen = false;
            hideChat();
            return;
        }
        sync();
        float dp = v.dp, W = v.getWidth(), H = v.getHeight();
        RectF safe = v.host != null ? v.host.safeInsets() : null;
        float left = 10 * dp + (safe != null ? safe.left : 0);
        float right = W - 10 * dp - (safe != null ? safe.right : 0);
        float bottom = H - 10 * dp - (safe != null ? safe.bottom : 0);
        float icon = 48 * dp; // a full touch target
        for (int pass = 0; pass < 8; pass++) { // above whatever already sits at the bottom left
            boolean moved = false;
            for (int i = 0; i < v.uiN; i++) {
                RectF r = v.ui.get(i).r;
                if (r.right <= left || r.left >= left + icon || r.top < H * 0.45f) continue;
                if (r.top < bottom && r.bottom > bottom - icon) {
                    bottom = r.top - 8 * dp;
                    moved = true;
                }
            }
            if (!moved) break;
        }
        chatIcon.set(left, bottom - icon, left + icon, bottom);
        long now = android.os.SystemClock.uptimeMillis();
        float alpha = chatAlpha(now);
        if (!floatingChatOpen) drawChatPeek(c, now, right);
        int layer = alpha < 0.995f ? c.saveLayerAlpha(null, Math.round(255 * alpha)) : -1;
        if (floatingChatOpen) drawChatPanel(c, right);
        drawChatIcon(c);
        if (layer >= 0) c.restore();
        chatShown = true;
        chatDrawnAt = now;
    }

    private void drawChatIcon(Canvas c) {
        float dp = v.dp;
        Paint p = v.paint;
        p.setShader(null);
        p.setStyle(Paint.Style.FILL);
        p.setColor(floatingChatOpen ? 0xEE1C2A52 : 0xCC0D1326);
        c.drawRoundRect(chatIcon, 14 * dp, 14 * dp, p);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(1.2f * dp);
        p.setColor(floatingChatOpen ? 0xFF9DB4FF : 0x66FFFFFF);
        c.drawRoundRect(chatIcon, 14 * dp, 14 * dp, p);
        // a speech bubble
        float cx = chatIcon.centerX(), cy = chatIcon.centerY() - 1.5f * dp;
        p.setStyle(Paint.Style.FILL);
        p.setColor(0xFFFFFFFF);
        tmp.set(cx - 12 * dp, cy - 9 * dp, cx + 12 * dp, cy + 7 * dp);
        c.drawRoundRect(tmp, 5 * dp, 5 * dp, p);
        android.graphics.Path tail = new android.graphics.Path();
        tail.moveTo(cx - 7 * dp, cy + 5 * dp);
        tail.lineTo(cx - 9 * dp, cy + 13 * dp);
        tail.lineTo(cx - 1 * dp, cy + 6 * dp);
        tail.close();
        c.drawPath(tail, p);
        p.setColor(0xFF0D1326);
        for (int k = -1; k <= 1; k++) c.drawCircle(cx + k * 6.5f * dp, cy - 1 * dp, 1.8f * dp, p);
        int unreadAll = chatUnreadTotal();
        if (unreadAll > 0 && !floatingChatOpen) {
            float bx = chatIcon.right - 6 * dp, by = chatIcon.top + 6 * dp;
            p.setColor(0xFFFF5A5A);
            c.drawCircle(bx, by, 9 * dp, p);
            Paint t = v.text;
            t.setTextAlign(Paint.Align.CENTER);
            t.setFakeBoldText(true);
            t.setTextSize(10 * dp);
            t.setColor(0xFFFFFFFF);
            c.drawText(unreadAll > 9 ? "9+" : String.valueOf(unreadAll), bx, by + 3.5f * dp, t);
            t.setFakeBoldText(false);
        }
    }

    /** what a line says, with who said it ("" for the host's own answers) */
    private String chatAuthor(Feed f) {
        if (f.kind == F_SYS) return "";
        return f.author != null ? f.author : f.who == myId() ? "You" : displayPlayer(f.who);
    }

    /** one chat line wrapped to {@code width}, its author's name in their colour on the first row */
    private float drawChatLine(Canvas c, Feed f, float x, float y, float width, boolean tag, boolean draw) {
        float dp = v.dp;
        Paint t = v.text;
        t.setTextAlign(Paint.Align.LEFT);
        t.setTextSize(12 * dp);
        String author = chatAuthor(f);
        int ch = channelIndex(f.channel);
        String prefix = (tag && ch > 0 ? "[" + ChatChannels.NAMES[ch] + "] " : "") + (author.isEmpty() ? "" : author + ": ");
        ArrayList<String> rows = v.wrap(prefix + f.text, width);
        float rowH = 15.5f * dp;
        if (!draw) return rows.size() * rowH;
        for (int i = 0; i < rows.size(); i++) {
            String row = rows.get(i);
            float yy = y + (i + 1) * rowH - 4 * dp;
            if (i == 0 && prefix.length() > 0 && row.startsWith(prefix)) {
                t.setFakeBoldText(true);
                t.setColor(f.kind == F_SYS ? 0xFFFFD27A : f.author != null ? 0xFFD7C2FF : pcol(f.who));
                c.drawText(prefix, x, yy, t);
                float pw = t.measureText(prefix);
                t.setFakeBoldText(false);
                t.setColor(0xFFFFFFFF);
                c.drawText(row.substring(prefix.length()), x + pw, yy, t);
            } else {
                t.setColor(f.kind == F_SYS ? 0xFFFFE6B0 : 0xFFFFFFFF);
                c.drawText(row, x, yy, t);
            }
        }
        return rows.size() * rowH;
    }

    /** closed: the newest lines float above the icon for a few seconds */
    private void drawChatPeek(Canvas c, long now, float right) {
        float dp = v.dp;
        float width = Math.min(right - chatIcon.left, 360 * dp);
        float y = chatIcon.top - 8 * dp;
        float top = v.topBarH + 8 * dp;
        int shown = 0;
        Paint p = v.paint;
        for (int i = chatLog.size() - 1; i >= 0 && shown < PEEK_LINES; i--) {
            Feed f = chatLog.get(i);
            long age = now - f.at;
            if (age > PEEK_MS) break;
            float h = drawChatLine(c, f, 0, 0, width - 16 * dp, true, false) + 6 * dp;
            if (y - h < top) break;
            float fade = Math.min(1f, (PEEK_MS - age) / (float) PEEK_FADE_MS);
            c.saveLayerAlpha(null, Math.round(255 * fade));
            p.setShader(null);
            p.setStyle(Paint.Style.FILL);
            p.setColor(0x99000000);
            tmp.set(chatIcon.left, y - h, chatIcon.left + width, y);
            c.drawRoundRect(tmp, 6 * dp, 6 * dp, p);
            drawChatLine(c, f, chatIcon.left + 8 * dp, y - h + 3 * dp, width - 16 * dp, true, true);
            c.restore();
            y -= h + 3 * dp;
            shown++;
        }
    }

    /** opened: tabs, the history of the chosen tab (and the host's answers) and the input line */
    private void drawChatPanel(Canvas c, float right) {
        float dp = v.dp;
        Paint p = v.paint, t = v.text;
        float width = Math.min(right - chatIcon.left, 420 * dp);
        float panelR = chatIcon.left + width;
        // the input line beside the icon, a "/" key for commands at its end
        float rowT = chatIcon.top, rowB = chatIcon.bottom;
        chatSlash.set(panelR - 48 * dp, rowT, panelR, rowB);
        chatInput.set(chatIcon.right + 6 * dp, rowT, chatSlash.left - 6 * dp, rowB);
        float top = v.topBarH + 8 * dp;
        float tabsH = 44 * dp;
        float historyH = Math.max(48 * dp, Math.min(230 * dp, chatIcon.top - 6 * dp - top - tabsH - 12 * dp));
        chatPanel.set(chatIcon.left, chatIcon.top - 6 * dp - historyH - tabsH - 12 * dp, panelR, chatIcon.top - 6 * dp);
        p.setShader(null);
        p.setStyle(Paint.Style.FILL);
        p.setColor(0xC8060A18);
        c.drawRoundRect(chatPanel, 14 * dp, 14 * dp, p);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(1 * dp);
        p.setColor(0x33FFFFFF);
        c.drawRoundRect(chatPanel, 14 * dp, 14 * dp, p);
        // tabs: Global, Trading, Alliance
        float tabT = chatPanel.top + 6 * dp, gap = 6 * dp;
        float tabW = (chatPanel.width() - 12 * dp - gap * (chatTabs.length - 1)) / chatTabs.length;
        for (int i = 0; i < chatTabs.length; i++) {
            float x0 = chatPanel.left + 6 * dp + i * (tabW + gap);
            chatTabs[i].set(x0, tabT, x0 + tabW, tabT + tabsH);
            boolean on = i == chatChannelIndex;
            p.setStyle(Paint.Style.FILL);
            p.setColor(on ? 0xFF2C4A9A : 0x22FFFFFF);
            c.drawRoundRect(chatTabs[i], 10 * dp, 10 * dp, p);
            String name = ChatChannels.NAMES[i] + (chatUnread[i] > 0 && !on ? " · " + (chatUnread[i] > 9 ? "9+" : chatUnread[i]) : "");
            t.setTextAlign(Paint.Align.CENTER);
            t.setFakeBoldText(on);
            v.fitText(name, tabW - 8 * dp, 12.5f * dp);
            t.setColor(on ? 0xFFFFFFFF : chatUnread[i] > 0 ? 0xFFFFD27A : 0xAAFFFFFF);
            c.drawText(name, chatTabs[i].centerX(), chatTabs[i].centerY() + 4.5f * dp, t);
            t.setFakeBoldText(false);
        }
        // the history, newest at the bottom; drag it to read back
        chatHistory.set(chatPanel.left + 4 * dp, tabT + tabsH + 4 * dp, chatPanel.right - 4 * dp, chatPanel.bottom - 4 * dp);
        String key = ChatChannels.KEYS[chatChannelIndex];
        float textW = chatHistory.width() - 20 * dp;
        c.save();
        c.clipRect(chatHistory);
        float y = chatHistory.bottom - 4 * dp + chatScroll, total = 0;
        boolean any = false;
        for (int i = chatLog.size() - 1; i >= 0; i--) {
            Feed f = chatLog.get(i);
            if (f.kind != F_SYS && !key.equals(f.channel)) continue;
            any = true;
            float h = drawChatLine(c, f, 0, 0, textW, false, false);
            y -= h + 3 * dp;
            total += h + 3 * dp;
            if (y + h < chatHistory.top || y > chatHistory.bottom) continue;
            drawChatLine(c, f, chatHistory.left + 10 * dp, y, textW, false, true);
        }
        c.restore();
        chatMaxScroll = Math.max(0, total - chatHistory.height() + 8 * dp);
        if (chatScroll > chatMaxScroll) chatScroll = chatMaxScroll;
        if (!any) {
            t.setTextAlign(Paint.Align.CENTER);
            t.setTextSize(12 * dp);
            t.setColor(0x88FFFFFF);
            c.drawText("No messages in " + ChatChannels.NAMES[chatChannelIndex] + " yet", chatHistory.centerX(), chatHistory.centerY() - 4 * dp, t);
            c.drawText("Say hello, or type /help", chatHistory.centerX(), chatHistory.centerY() + 14 * dp, t);
        }
        if (chatMaxScroll > 0) {
            float frac = chatHistory.height() / (chatHistory.height() + chatMaxScroll);
            float bh = chatHistory.height() * frac;
            float by = chatHistory.bottom - bh - (chatHistory.height() - bh) * (chatScroll / chatMaxScroll);
            p.setStyle(Paint.Style.FILL);
            p.setColor(0x44FFFFFF);
            tmp.set(chatHistory.right - 4 * dp, by, chatHistory.right - 1 * dp, by + bh);
            c.drawRoundRect(tmp, 1.5f * dp, 1.5f * dp, p);
        }
        // the input line
        p.setStyle(Paint.Style.FILL);
        p.setColor(0xCC000000);
        c.drawRoundRect(chatInput, 12 * dp, 12 * dp, p);
        c.drawRoundRect(chatSlash, 12 * dp, 12 * dp, p);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(1 * dp);
        p.setColor(0x55FFFFFF);
        c.drawRoundRect(chatInput, 12 * dp, 12 * dp, p);
        c.drawRoundRect(chatSlash, 12 * dp, 12 * dp, p);
        if (typingChat()) { // typed in place: the text, the caret and the selection right in the line
            p.setColor(0xCCFFD27A);
            c.drawRoundRect(chatInput, 12 * dp, 12 * dp, p);
            chatLine.hint = chatHint(); // follows the tab you switch to
            chatLine.drawInline(c, chatInput);
        } else {
            t.setTextAlign(Paint.Align.LEFT);
            String hint = "Message " + ChatChannels.NAMES[chatChannelIndex] + "…";
            v.fitText(hint, chatInput.width() - 24 * dp, 13 * dp);
            t.setColor(0x99FFFFFF);
            c.drawText(hint, chatInput.left + 12 * dp, chatInput.centerY() + 4.5f * dp, t);
        }
        t.setTextAlign(Paint.Align.CENTER);
        t.setFakeBoldText(true);
        t.setTextSize(18 * dp);
        t.setColor(0xFFFFD27A);
        c.drawText("/", chatSlash.centerX(), chatSlash.centerY() + 6 * dp, t);
        t.setFakeBoldText(false);
    }

    /** which of the chat's targets is at x, y: a C_CHAT_ id, CHAT_BODY for the rest of the panel, 0 for none */
    int chatHit(float x, float y) {
        if (chatIcon.contains(x, y)) return C_CHAT_TOGGLE;
        if (!floatingChatOpen) return 0;
        for (int i = 0; i < chatTabs.length; i++) if (chatTabs[i].contains(x, y)) return C_CHAT_CHANNEL + i;
        if (chatSlash.contains(x, y)) return C_CHAT_SLASH;
        if (chatInput.contains(x, y)) return C_CHAT_SAY;
        if (chatPanel.contains(x, y)) return CHAT_BODY;
        return 0;
    }

    /**
     * The chat takes its own touches, ahead of the game's: taps on its icon, tabs and input line,
     * and drags on its history. A touch anywhere on it wakes it from its faded state. Touches
     * elsewhere (and on the closed chat's floating lines) go through to the game.
     */
    boolean chatTouch(android.view.MotionEvent e) {
        float x = e.getX(), y = e.getY();
        switch (e.getActionMasked()) {
            case android.view.MotionEvent.ACTION_DOWN: {
                chatCaptured = false;
                if (!chatSeen()) return false;
                int hit = chatHit(x, y);
                if (hit == 0) return false;
                chatCaptured = true;
                chatDragging = false;
                chatPressed = hit;
                chatDownY = chatLastY = y;
                wakeChat();
                return true;
            }
            case android.view.MotionEvent.ACTION_MOVE:
                if (!chatCaptured) return false;
                if (chatHistory.contains(x, chatDownY) && floatingChatOpen && (chatDragging || Math.abs(y - chatDownY) > 8 * v.dp)) {
                    chatDragging = true;
                    chatScroll = Math.max(0, Math.min(chatMaxScroll, chatScroll + (y - chatLastY)));
                }
                chatLastY = y;
                wakeChat();
                return true;
            case android.view.MotionEvent.ACTION_UP: {
                if (!chatCaptured) return false;
                chatCaptured = false;
                int pressed = chatPressed;
                chatPressed = 0;
                wakeChat();
                if (!chatDragging && pressed > CHAT_BODY && chatHit(x, y) == pressed) ui(pressed);
                return true;
            }
            case android.view.MotionEvent.ACTION_CANCEL:
                if (!chatCaptured) return false;
                chatCaptured = false;
                chatPressed = 0;
                return true;
            default:
                return chatCaptured;
        }
    }

    /** the open chat takes the wheel over its panel: up goes back through the history */
    boolean chatWheel(float x, float y, float step) {
        if (!floatingChatOpen || !chatSeen() || !chatPanel.contains(x, y)) return false;
        chatScroll = Math.max(0, Math.min(chatMaxScroll, chatScroll + step));
        wakeChat();
        return true;
    }

    /** the hub takes this drag (scrolls its list) */
    boolean drag(float downX, float downY, float dy) {
        if (!open || !content.contains(downX, downY)) return false;
        scroll = Math.max(0, Math.min(maxScroll, scroll - dy));
        return true;
    }

    // =========================================================== galaxy card buttons

    String label() {
        sync();
        int u = unread;
        return u > 0 ? "Hub · " + (u > 9 ? "9+" : String.valueOf(u)) : "Galaxy Hub";
    }

    /** lays the hub panel out in place of the galaxy card */
    void build(float w, float h) {
        sync();
        float dp = v.dp;
        float pw = Math.min(w - 16 * dp, 400 * dp);
        rect.set(w - 8 * dp - pw, v.topBarH + 6 * dp, w - 8 * dp, h - 8 * dp);
        v.galCard.set(rect);
        v.btn(0, 4, 0, null, false, rect.left, rect.top, rect.right, rect.bottom);
        v.btn(C_HUB_CLOSE, 1, 25, null, false, rect.right - 44 * dp, rect.top + 8 * dp, rect.right - 8 * dp, rect.top + 44 * dp);
        int nt = hazTab() ? 4 : 3;
        if (tab >= nt) tab = T_FEED;
        float tw = (rect.width() - 28 * dp - 6 * dp * (nt - 1)) / nt, ty = rect.top + 60 * dp;
        int np = players().size();
        String[] names = {unread > 0 && tab != T_FEED ? "Feed · " + unread : "Feed", np > 0 ? "Players · " + np : "Players", nt == 4 ? "Civs" : "Civilizations", "Hazards"};
        for (int i = 0; i < nt; i++) {
            float x0 = rect.left + 14 * dp + i * (tw + 6 * dp);
            v.btn(C_HUB_TAB + i, 2, 0, names[i], tab == i, x0, ty, x0 + tw, ty + 32 * dp).icon = -1;
        }
        content.set(rect.left + 6 * dp, ty + 40 * dp, rect.right - 6 * dp, rect.bottom - 8 * dp);
    }

    // =========================================================== drawing

    void draw(Canvas c) {
        float dp = v.dp;
        Paint t = v.text;
        t.setTextAlign(Paint.Align.LEFT);
        t.setFakeBoldText(true);
        t.setTextSize(18 * dp);
        t.setColor(0xFFFFFFFF);
        c.drawText("Galaxy Hub", rect.left + 16 * dp, rect.top + 30 * dp, t);
        t.setFakeBoldText(false);
        String sub;
        if (coop()) {
            int n = players().size();
            sub = (v.coop.host() ? "You host" : "Co-op") + " · " + n + (n == 1 ? " player" : " players") + " in " + v.galaxy.name;
        } else sub = "News and neighbours across " + (v.galaxy != null ? v.galaxy.name : "the galaxy");
        v.fitText(sub, rect.width() - 80 * dp, 11 * dp);
        t.setColor(0x99FFFFFF);
        c.drawText(sub, rect.left + 16 * dp, rect.top + 48 * dp, t);

        btnFrom = v.uiN;
        c.save();
        c.clipRect(content);
        oc = c;
        oy = content.top - scroll;
        if (tab == T_FEED) feedTab();
        else if (tab == T_PLAYERS) playersTab();
        else if (tab == T_HAZ) hazTabDraw();
        else civsTab();
        c.restore();
        maxScroll = Math.max(0, (oy + scroll) - content.bottom + 8 * dp);
        if (scroll > maxScroll) scroll = maxScroll;
        if (maxScroll > 0) {
            float frac = content.height() / (content.height() + maxScroll);
            float bh = content.height() * frac;
            float by = content.top + (content.height() - bh) * (scroll / maxScroll);
            v.paint.setStyle(Paint.Style.FILL);
            v.paint.setColor(0x44FFFFFF);
            tmp.set(rect.right - 6 * dp, by, rect.right - 3 * dp, by + bh);
            c.drawRoundRect(tmp, 2 * dp, 2 * dp, v.paint);
        }
    }

    private void btn(int id, String label, int icon, boolean on, boolean enabled, float x0, float y0, float x1, float y1) {
        if (y1 < content.top || y0 > content.bottom) return;
        SimView.Btn b = v.btn(id, 2, icon, label, on, x0, y0, x1, y1);
        if (icon == 0) b.icon = -1;
        b.off = !enabled;
        cv.drawButton(oc, b);
        b.r.set(x0, Math.max(y0, content.top), x1, Math.min(y1, content.bottom));
    }

    private void hit(int id, RectF r) {
        if (r.bottom < content.top || r.top > content.bottom) return;
        v.btn(id, 4, 0, null, false, r.left, Math.max(r.top, content.top), r.right, Math.min(r.bottom, content.bottom));
    }

    private void heading(String s) {
        float dp = v.dp;
        oy += 8 * dp;
        v.text.setTextAlign(Paint.Align.LEFT);
        v.text.setFakeBoldText(true);
        v.text.setTextSize(11 * dp);
        v.text.setColor(0xFF9DB4FF);
        oc.drawText(s.toUpperCase(Locale.US), content.left + 10 * dp, oy + 12 * dp, v.text);
        v.text.setFakeBoldText(false);
        oy += 20 * dp;
    }

    private void para(String s, int col) {
        float dp = v.dp;
        v.text.setTextAlign(Paint.Align.LEFT);
        v.text.setTextSize(12 * dp);
        for (String l : v.wrap(s, content.width() - 20 * dp)) {
            v.text.setColor(col);
            oc.drawText(l, content.left + 10 * dp, oy + 12 * dp, v.text);
            oy += 16 * dp;
        }
        oy += 4 * dp;
    }

    private RectF card(float hgt, int fill, int bar) {
        float dp = v.dp;
        RectF r = new RectF(content.left + 4 * dp, oy, content.right - 4 * dp, oy + hgt);
        Paint p = v.paint;
        p.setStyle(Paint.Style.FILL);
        p.setColor(fill);
        oc.drawRoundRect(r, 12 * dp, 12 * dp, p);
        if (bar != 0) {
            p.setColor(bar);
            tmp.set(r.left + 5 * dp, r.top + 9 * dp, r.left + 8 * dp, r.bottom - 9 * dp);
            oc.drawRoundRect(tmp, 1.5f * dp, 1.5f * dp, p);
        }
        oy += hgt + 6 * dp;
        return r;
    }

    String dayText(double d) {
        return "day " + (long) Math.floor(d);
    }

    void feedTab() {
        float dp = v.dp;
        para(coop() ? "Galaxy news, newborn stars, wonders, diplomacy, what other players do and their pings land here. Chat is the bubble at the bottom left."
                : "Galaxy news, newborn stars, wonders and diplomacy land here.", 0x99FFFFFF);
        if (feed.isEmpty()) {
            heading("Nothing yet");
            para("Big events across the galaxy will show up here as they happen.", 0x88FFFFFF);
            return;
        }
        heading("Latest");
        float tx = content.left + 18 * dp, tw = content.width() - 36 * dp;
        for (int i = feed.size() - 1; i >= 0; i--) {
            Feed f = feed.get(i);
            if (f.kind == F_CHAT) continue; // chat lives in the chat, at the bottom left
            int col;
            String tag;
            switch (f.kind) {
                case F_CHAT: col = pcol(f.who); tag = f.author != null ? f.author : f.who == myId() ? "You" : displayPlayer(f.who); break;
                case F_MARK: col = pcol(f.who); tag = "Ping"; break;
                case F_EVENT: col = f.who >= 0 ? pcol(f.who) : 0xFF8CF08C; tag = f.who >= 0 ? (f.who == myId() ? "You" : displayPlayer(f.who)) : "Players"; break;
                case F_DIP: {
                    Civ.Rival r = cv.civ.rival(f.who);
                    col = r != null ? r.color | 0xFF000000 : 0xFFFFD27A;
                    tag = "Diplomacy";
                    break;
                }
                default: col = 0xFFD7C2FF; tag = "Galaxy news"; break;
            }
            String head = f.title;
            if (head != null && head.startsWith("GALAXY NEWS · ")) head = head.substring(14);
            v.text.setTextSize(12 * dp);
            ArrayList<String> body = f.text == null ? new ArrayList<String>() : v.wrap(f.text, tw);
            boolean cut = (f.kind == F_NEWS || f.kind == F_DIP) && body.size() > 3;
            int nb = cut ? 3 : body.size();
            float hgt = 30 * dp + (head != null ? 17 * dp : 0) + nb * 15.5f * dp + 6 * dp;
            if (oy > content.bottom + 4 * dp) { // below the view: just count the height
                oy += hgt + 6 * dp;
                continue;
            }
            RectF r = card(hgt, f.kind == F_CHAT ? 0x22FFFFFF : 0x16FFFFFF, col);
            if (r.bottom < content.top) continue;
            Galaxy.StarSys st = cv.sysAt(f.sys);
            boolean go = st != null && !st.merged;
            v.text.setTextAlign(Paint.Align.LEFT);
            v.text.setFakeBoldText(true);
            v.text.setTextSize(10.5f * dp);
            v.text.setColor(col);
            oc.drawText(tag.toUpperCase(Locale.US), tx, r.top + 19 * dp, v.text);
            v.text.setFakeBoldText(false);
            v.text.setTextAlign(Paint.Align.RIGHT);
            v.text.setColor(0x77FFFFFF);
            oc.drawText(dayText(f.day) + (go ? "  ·  " + st.name + " ›" : ""), r.right - 12 * dp, r.top + 19 * dp, v.text);
            v.text.setTextAlign(Paint.Align.LEFT);
            float y = r.top + 36 * dp;
            if (head != null) {
                v.text.setFakeBoldText(true);
                v.fitText(head, tw, 12.5f * dp);
                v.text.setColor(0xFFFFFFFF);
                oc.drawText(head, tx, y, v.text);
                v.text.setFakeBoldText(false);
                y += 17 * dp;
            }
            v.text.setTextSize(12 * dp);
            for (int k = 0; k < nb; k++) {
                String l = body.get(k);
                if (cut && k == nb - 1) l = l.replaceAll("[\\s.,;:]*$", "") + "…";
                v.text.setColor(f.kind == F_CHAT ? 0xFFFFFFFF : 0xCCFFFFFF);
                oc.drawText(l, tx, y, v.text);
                y += 15.5f * dp;
            }
            if (go) hit(C_HUB_ROW + i, r);
        }
    }

    void playersTab() {
        float dp = v.dp;
        if (!coop()) {
            heading("Play together");
            para("This galaxy has just you in it. To share a galaxy with up to 3 friends, go back to the title screen and pick Multi-player: host a game, then give them your code.", 0xCCFFFFFF);
            para("Everyone in a co-op galaxy shows up here with the star they are looking at. You can chat from the bubble at the bottom left, and ping a star to put a marker on everyone's map.", 0x88FFFFFF);
            return;
        }
        heading("In this galaxy");
        int me = myId();
        for (int[] pl : players()) {
            int id = pl[0], sys = pl[1];
            Galaxy.StarSys st = cv.sysAt(sys);
            RectF r = card(58 * dp, 0x16FFFFFF, pcol(id));
            if (r.bottom < content.top || r.top > content.bottom) continue;
            v.text.setTextAlign(Paint.Align.LEFT);
            v.text.setFakeBoldText(true);
            v.text.setTextSize(13.5f * dp);
            v.text.setColor(pcol(id));
            String nm = displayPlayer(id) + (id == me ? " (you)" : "") + (id == 0 ? " · host" : "");
            v.fitText(nm, r.width() - 140 * dp, 13.5f * dp);
            oc.drawText(nm, r.left + 18 * dp, r.top + 24 * dp, v.text);
            v.text.setFakeBoldText(false);
            String where = st != null ? "Looking at " + st.name + (st == v.currentSystem && id != me ? " · same system as you" : "") : "On the galaxy map";
            v.fitText(where, r.width() - 120 * dp, 11.5f * dp);
            v.text.setColor(0xAAFFFFFF);
            oc.drawText(where, r.left + 18 * dp, r.top + 43 * dp, v.text);
            btn(C_HUB_FIND + id, "Find", Icons.ORBIT, false, st != null, r.right - 92 * dp, r.top + 12 * dp, r.right - 10 * dp, r.bottom - 12 * dp);
        }
        heading("Chat and pings");
        para("Tap a star on the map, then Ping, to mark it on everyone's map for " + (int) MARK_SECONDS + " seconds. Chat is the bubble at the bottom left: Global, Trading and Alliance tabs, and lines starting with / are commands (/help lists them).", 0x99FFFFFF);
        if (v.coop.host()) {
            heading("Invite");
            para(v.coop.details(), 0xCCFFFFFF);
        }
    }

    void civsTab() {
        float dp = v.dp;
        Civ civ = cv.civ;
        int met = 0;
        for (Civ.Rival r : civ.rivals) if (r.met && !r.gone) met++;
        if (met == 0) {
            heading("No contact yet");
            para("You haven't met another civilization. Sensors, telescopes and starships reach further out: when you meet one, it shows up here.", 0xCCFFFFFF);
            return;
        }
        heading("Civilizations you know");
        for (Civ.Rival r : civ.rivals) {
            if (!r.met || r.gone) continue;
            Galaxy.StarSys home = cv.sysAt(r.homeSys);
            boolean known = home != null && v.charted(home);
            RectF rc = card(84 * dp, 0x16FFFFFF, r.color);
            if (rc.bottom < content.top || rc.top > content.bottom) continue;
            v.text.setTextAlign(Paint.Align.LEFT);
            v.text.setFakeBoldText(true);
            v.fitText("The " + r.full(), rc.width() - 40 * dp, 13.5f * dp);
            v.text.setColor(r.color | 0xFF000000);
            oc.drawText("The " + r.full(), rc.left + 18 * dp, rc.top + 22 * dp, v.text);
            v.text.setFakeBoldText(false);
            String l2 = Civ.moodName(r.mood) + (known ? " · home: " + home.name : "");
            v.fitText(l2, rc.width() - 40 * dp, 11.5f * dp);
            v.text.setColor(0xCCFFFFFF);
            oc.drawText(l2, rc.left + 18 * dp, rc.top + 40 * dp, v.text);
            String l3 = cv.agreements(r);
            v.fitText(l3, rc.width() - 200 * dp, 11 * dp);
            v.text.setColor(0x88FFFFFF);
            oc.drawText(l3, rc.left + 18 * dp, rc.top + 66 * dp, v.text);
            float by0 = rc.bottom - 36 * dp, by1 = rc.bottom - 8 * dp;
            btn(C_HUB_TALK + r.id, "Talk", Icons.FLAG, false, true, rc.right - 172 * dp, by0, rc.right - 92 * dp, by1);
            btn(C_HUB_CIV + r.id, "Find", Icons.ORBIT, false, known, rc.right - 86 * dp, by0, rc.right - 10 * dp, by1);
        }
    }

    boolean hazTab() {
        return v.galaxy != null && v.galaxy.hazCount > 0;
    }

    /** open the hub on its hazard list */
    void openHazards() {
        openHub();
        tab = T_HAZ;
        scroll = 0;
    }

    void hazTabDraw() {
        float dp = v.dp;
        Civ civ = cv.civ;
        Galaxy g = v.galaxy;
        heading("Hazard stars · " + g.hazCount);
        para("Deadly stars off the hyperlanes. Nothing can live there, but their worlds can be mined. A crewed star base sends hardened satellites straight across open space: survey a star first, then send mining rigs. Every arrival risks the craft, and the star keeps chipping away at rigs, but the hauls are huge. Magnetars (violet rings on the map) kill any craft inside their field, but each one guards a world-sized prize: Faraday Hulls (Ascendant Age) let your star bases reach it, but the field slowly wears your rigs down and a starquake destroys everything you have in the system.", 0xBBFFFFFF);
        if (!civ.tech[Civ.T_HZNAV]) para("Research Hazard Navigation (Orbiters, needs Star Base and Radiation Hardening) to reach them.", 0xFFFFB45A);
        else if (!civ.tech[Civ.T_HZMINE]) para("Research Hazard Mining Rigs to start mining charted hazard stars.", 0xFFFFB45A);
        if (!civ.hzRigs.isEmpty()) para(civ.hzRigs.size() + (civ.hzRigs.size() == 1 ? " rig" : " rigs") + " mining · " + Civ.hzYieldText(civ.hzYield()) + " a day", 0xFFFFD24A);
        float x0 = content.left + 4 * dp, bw = (content.width() - 8 * dp - 12 * dp) / 3;
        String[] f = {"All", "Charted · " + civ.hzCharted.size(), "Mining"};
        for (int i = 0; i < 3; i++) btn(C_HUB_HAZ_SHOW + i, f[i], 0, hazShow == i, true, x0 + i * (bw + 6 * dp), oy, x0 + i * (bw + 6 * dp) + bw, oy + 32 * dp);
        oy += 40 * dp;
        hazList = new ArrayList<>();
        for (Galaxy.StarSys s : Hazard.list(civ, g)) {
            if (hazShow == 1 && !civ.hzCharted.contains(s.index)) continue;
            if (hazShow == 2 && Hazard.rigsAt(civ, s.index) == 0) continue;
            hazList.add(s);
            if (hazList.size() >= HAZ_ROWS) break;
        }
        if (hazList.isEmpty()) {
            para(hazShow == 1 ? "No hazard star charted yet." : "No rigs at work yet.", 0x88FFFFFF);
            return;
        }
        heading(cv.hasStarBase() ? "Nearest your star bases first" : "Nearest home first");
        for (int i = 0; i < hazList.size(); i++) {
            Galaxy.StarSys s = hazList.get(i);
            int t = s.hz;
            boolean charted = civ.hzCharted.contains(s.index);
            int rigs = Hazard.rigsAt(civ, s.index);
            int col = t == Hazard.MAGNETAR ? 0xFFB48CFF : rigs > 0 ? 0xFFFFD24A : charted ? 0xFFFFB45A : 0xFFFF6A4A;
            RectF r = card(50 * dp, s == v.gSel ? 0x2AFFFFFF : 0x16FFFFFF, col);
            if (r.bottom < content.top || r.top > content.bottom) continue;
            v.text.setTextAlign(Paint.Align.LEFT);
            v.text.setFakeBoldText(true);
            v.fitText(s.name, r.width() * 0.5f, 13 * dp);
            v.text.setColor(0xFFFFFFFF);
            oc.drawText(s.name, r.left + 18 * dp, r.top + 21 * dp, v.text);
            v.text.setFakeBoldText(false);
            String l2 = (s.mag >= 0 ? Hazard.NAMES[t] + ": " + Magnetars.TEXT[s.mag][0] : Hazard.NAMES[t]) + (rigs > 0 ? " · " + rigs + (rigs == 1 ? " rig" : " rigs") : charted ? " · charted" : "");
            v.fitText(l2, r.width() - 140 * dp, 11 * dp);
            v.text.setColor(0xAAFFFFFF);
            oc.drawText(l2, r.left + 18 * dp, r.top + 39 * dp, v.text);
            v.text.setTextAlign(Paint.Align.RIGHT);
            v.text.setTextSize(11 * dp);
            v.text.setColor(col);
            oc.drawText(Hazard.dangerText(Hazard.DANGER[t]), r.right - 12 * dp, r.top + 21 * dp, v.text);
            String why = Hazard.why(civ, g, s, charted);
            int src = Hazard.source(civ, g, s);
            String l3 = why == null && src >= 0 ? Hazard.days(civ, g, g.systems.get(src), s) + " days away" : t == Hazard.MAGNETAR && !civ.tech[Civ.T_FARADAY] ? "dead zone" : src >= 0 ? "in reach" : "out of reach";
            v.text.setColor(0x88FFFFFF);
            oc.drawText(l3, r.right - 12 * dp, r.top + 39 * dp, v.text);
            v.text.setTextAlign(Paint.Align.LEFT);
            hit(C_HUB_HAZ + i, r);
        }
    }

    // =========================================================== the galaxy map

    /** pings and where the other players are, drawn over the galaxy map */
    void drawMap(Canvas c) {
        if (v.galaxy == null) return;
        sync();
        float dp = v.dp;
        Paint p = v.paint;
        long now = android.os.SystemClock.uptimeMillis();
        int me = myId();
        float W = v.getWidth(), H = v.getHeight();
        // other players: a small tag at the star each is looking at
        if (coop()) {
            for (int[] pl : players()) {
                if (pl[0] == me) continue;
                Galaxy.StarSys st = cv.sysAt(pl[1]);
                if (st == null) continue;
                float x = v.sX(st), y = v.sY(st);
                if (x < -20 * dp || y < -20 * dp || x > W + 20 * dp || y > H + 20 * dp) continue;
                int col = pcol(pl[0]);
                float yy = y + 26 * dp; // below the star: "you are here" and pings sit above
                p.setStyle(Paint.Style.STROKE);
                p.setStrokeWidth(1.6f * dp);
                p.setColor((0xCC << 24) | (col & 0xFFFFFF));
                c.drawCircle(x, y, 9 * dp, p);
                p.setStyle(Paint.Style.FILL);
                String tag = displayPlayer(pl[0]);
                v.text.setTextAlign(Paint.Align.CENTER);
                v.text.setFakeBoldText(true);
                v.text.setTextSize(10 * dp);
                float tw = v.text.measureText(tag) + 10 * dp;
                tmp.set(x - tw / 2, yy - 13 * dp, x + tw / 2, yy + 1 * dp);
                p.setColor(0xCC0D1326);
                c.drawRoundRect(tmp, 7 * dp, 7 * dp, p);
                v.text.setColor(col);
                c.drawText(tag, x, yy - 2.5f * dp, v.text);
                v.text.setFakeBoldText(false);
            }
        }
        for (int i = marks.size() - 1; i >= 0; i--) {
            Mark m = marks.get(i);
            float age = (now - m.start) / 1000f;
            if (age > MARK_SECONDS) {
                marks.remove(i);
                continue;
            }
            Galaxy.StarSys st = cv.sysAt(m.sys);
            if (st == null) continue;
            int col = pcol(m.who) & 0xFFFFFF;
            float fade = Math.min(1f, (MARK_SECONDS - age) / 3f);
            float x = v.sX(st), y = v.sY(st);
            float mg = 26 * dp;
            boolean off = x < mg || y < v.topBarH + mg || x > W - mg || y > H - mg;
            if (off) { // off screen: an arrow at the edge pointing to it
                float cx = W / 2, cy = (v.topBarH + H) / 2;
                float dx = x - cx, dy = y - cy;
                float sx = dx != 0 ? ((dx > 0 ? W - mg : mg) - cx) / dx : Float.MAX_VALUE;
                float sy = dy != 0 ? ((dy > 0 ? H - mg : v.topBarH + mg) - cy) / dy : Float.MAX_VALUE;
                float s = Math.min(Math.abs(sx), Math.abs(sy));
                float ex = cx + dx * s, ey = cy + dy * s;
                float ang = (float) Math.atan2(dy, dx);
                float pulse = 0.6f + 0.4f * (float) Math.sin(age * 6);
                p.setStyle(Paint.Style.FILL);
                p.setColor(((int) (230 * fade * pulse) << 24) | col);
                android.graphics.Path path = new android.graphics.Path();
                float ca = (float) Math.cos(ang), sa = (float) Math.sin(ang);
                path.moveTo(ex + ca * 12 * dp, ey + sa * 12 * dp);
                path.lineTo(ex - ca * 6 * dp - sa * 8 * dp, ey - sa * 6 * dp + ca * 8 * dp);
                path.lineTo(ex - ca * 6 * dp + sa * 8 * dp, ey - sa * 6 * dp - ca * 8 * dp);
                path.close();
                c.drawPath(path, p);
                continue;
            }
            p.setStyle(Paint.Style.STROKE);
            for (int k = 0; k < 3; k++) {
                float u = ((age * 0.8f) + k / 3f) % 1f;
                float R = (10 + 34 * u) * dp;
                p.setStrokeWidth((2.6f - 1.6f * u) * dp);
                p.setColor(((int) (220 * (1 - u) * fade) << 24) | col);
                c.drawCircle(x, y, R, p);
            }
            // a pin above the star
            float py = y - 40 * dp - 3 * dp * (float) Math.abs(Math.sin(age * 3));
            p.setStyle(Paint.Style.FILL);
            p.setColor(((int) (255 * fade) << 24) | col);
            android.graphics.Path pin = new android.graphics.Path();
            pin.moveTo(x, y - 30 * dp);
            pin.lineTo(x - 5 * dp, py + 3 * dp);
            pin.lineTo(x + 5 * dp, py + 3 * dp);
            pin.close();
            c.drawPath(pin, p);
            c.drawCircle(x, py, 6 * dp, p);
            v.text.setTextAlign(Paint.Align.CENTER);
            v.text.setFakeBoldText(true);
            v.text.setTextSize(10.5f * dp);
            String who = m.who == me ? "Your ping" : displayPlayer(m.who);
            float tw = v.text.measureText(who) + 12 * dp;
            tmp.set(x - tw / 2, py - 26 * dp, x + tw / 2, py - 9 * dp);
            p.setColor(((int) (210 * fade) << 24) | 0x0D1326);
            c.drawRoundRect(tmp, 8 * dp, 8 * dp, p);
            v.text.setColor(((int) (255 * fade) << 24) | col);
            c.drawText(who, x, py - 13.5f * dp, v.text);
            v.text.setFakeBoldText(false);
        }
    }
}
