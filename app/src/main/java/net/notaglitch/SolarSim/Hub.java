package net.notaglitch.SolarSim;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;

import java.util.ArrayList;
import java.util.Locale;
import java.util.Map;

/**
 * The Galaxy Hub: the social centre of the galaxy map. One panel gathers
 * - a feed of everything that happens across the galaxy (news, star births, players' doings, chat, pings),
 * - the players sharing a co-op galaxy, where each one is, and chat with them,
 * - the civilizations you have met, with a way into diplomacy.
 * Pings put a pulsing marker on a star on every player's map.
 */
final class Hub {
    final CivView cv;
    final SimView v;

    static final int F_NEWS = 0, F_CHAT = 1, F_MARK = 2, F_EVENT = 3, F_DIP = 4;
    static final int T_FEED = 0, T_PLAYERS = 1, T_CIVS = 2, T_HAZ = 3;
    static final int C_HUB = 5100, C_HUB_CLOSE = 5101, C_HUB_SAY = 5102, C_HUB_PING = 5103, C_HUB_TAB = 5110,
            C_HUB_QUICK = 5120, C_HUB_FIND = 5130, C_HUB_TALK = 5200, C_HUB_CIV = 5400, C_HUB_ROW = 5600, C_HUB_HAZ = 5700, C_HUB_HAZ_SHOW = 6050, C_HUB_HAZ_OPEN = 6060;
    static final int HAZ_ROWS = 300;
    static final int C_HUB_CHANNEL = 63000;
    static final int C_CHAT_TOGGLE = 64000, C_CHAT_CLOSE = 64001, C_CHAT_SAY = 64002, C_CHAT_CHANNEL = 64010;
    /** the hazard list as last drawn (rows point into it) */
    private ArrayList<Galaxy.StarSys> hazList = new ArrayList<>();
    /** which hazard stars to list: 0 all, 1 charted, 2 mining */
    int hazShow;
    static final int MAX_FEED = 80;
    static final float MARK_SECONDS = 25f;
    static final String[] QUICK = {"Hello!", "On my way", "Need help here", "Trade?", "Look at this!"};
    static final int[] PCOL = {0xFF66C8FF, 0xFFFFB45A, 0xFF8CF08C, 0xFFFF7AD0};

    static final class Feed {
        int kind, who = -1, sys = -1;
        String title, text;
        String channel = ChatChannels.GLOBAL;
        String author;
        double day;
    }

    static final class Mark {
        int sys, who;
        long start;
    }

    final ArrayList<Feed> feed = new ArrayList<>();
    final ArrayList<Mark> marks = new ArrayList<>();
    boolean open;
    boolean floatingChatOpen;
    final RectF floatingChatRect = new RectF();
    int tab;
    int chatChannelIndex;
    int unread;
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
        chatChannelIndex = 0;
        marks.clear();
        open = false;
        floatingChatOpen = false;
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
        return (open && v.galaxyOpen && tab == T_FEED) || (floatingChatOpen && !v.galaxyOpen);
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
        Feed message = add(F_CHAT, who, -1, null, text);
        message.channel = channel;
        if (watching() && !ChatChannels.KEYS[chatChannelIndex].equals(channel)) unread++;
        if (who != myId()) {
            if (!watching() || !ChatChannels.KEYS[chatChannelIndex].equals(channel))
                v.toast("[" + channel + "] " + displayPlayer(who) + ": " + text);
            Sfx.play(Sfx.ORBIT);
        }
    }

    /** Chat sent from a NAG-authenticated website session by an offline or online member. */
    void chatNamed(String author, String channel, String text) {
        String key = ChatChannels.channel(channel);
        String clean = ChatChannels.clean(text);
        String name = ChatChannels.clean(author);
        if (key == null || clean == null || name == null) return;
        Feed item = add(F_CHAT, -1, -1, null, clean);
        item.channel = key;
        item.author = name;
        if (watching() && !ChatChannels.KEYS[chatChannelIndex].equals(key)) unread++;
        if (!watching() || !ChatChannels.KEYS[chatChannelIndex].equals(key))
            v.toast("[" + key + "] " + name + ": " + clean);
        Sfx.play(Sfx.ORBIT);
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

    void say(String text) {
        String t = Net.clean(text).trim();
        if (t.length() == 0 || !coop()) return;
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
            floatingChatOpen = !floatingChatOpen;
            if (floatingChatOpen) unread = 0;
            return true;
        }
        if (id == C_CHAT_CLOSE) {
            floatingChatOpen = false;
            return true;
        }
        if (id >= C_CHAT_CHANNEL && id < C_CHAT_CHANNEL + ChatChannels.KEYS.length) {
            chatChannelIndex = id - C_CHAT_CHANNEL;
            unread = 0;
            return true;
        }
        if (id == C_CHAT_SAY) {
            if (v.host != null && coop()) {
                String channel = ChatChannels.KEYS[chatChannelIndex];
                v.host.editText("Message to " + ChatChannels.NAMES[chatChannelIndex], "", new SimView.TextCallback() {
                    @Override public void done(String message) {
                        if (v.coop != null) v.coop.chat(channel, message);
                    }
                });
            }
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
        if (id >= C_HUB_CHANNEL && id < C_HUB_CHANNEL + ChatChannels.KEYS.length) {
            chatChannelIndex = id - C_HUB_CHANNEL;
            scroll = 0;
            if (tab == T_FEED) unread = 0;
            return true;
        }
        if (id == C_HUB_SAY) {
            if (v.host == null) return true;
            v.host.editText("Message to " + ChatChannels.NAMES[chatChannelIndex], "", new SimView.TextCallback() {
                @Override
                public void done(String s) {
                    say(s);
                }
            });
            return true;
        }
        if (id >= C_HUB_QUICK && id < C_HUB_QUICK + QUICK.length) {
            say(QUICK[id - C_HUB_QUICK]);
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

    /** An in-game chat panel that does not require the full galaxy map. */
    void drawFloatingChat(Canvas c, float w, float h) {
        if (!floatingChatOpen || !coop() || v.galaxyOpen) return;
        float dp = v.dp;
        float width = Math.min(w - 20 * dp, 380 * dp);
        float height = Math.min(h - 100 * dp, 320 * dp);
        if (width < 180 * dp || height < 140 * dp) return;
        float left = 10 * dp;
        float top = Math.max(v.topBarH + 28 * dp, h - height - 10 * dp);
        if (top + height > h - 8 * dp) top = h - height - 8 * dp;
        floatingChatRect.set(left, top, left + width, top + height);
        v.panel(c, floatingChatRect, 14 * dp, 0xF20D1326);
        v.btn(0, 4, 0, null, false, floatingChatRect.left, floatingChatRect.top,
                floatingChatRect.right, floatingChatRect.bottom);
        Paint t = v.text;
        t.setTextAlign(Paint.Align.LEFT);
        t.setTextSize(13 * dp);
        t.setFakeBoldText(true);
        t.setColor(0xFFFFFFFF);
        c.drawText("Galaxy chat", left + 12 * dp, top + 21 * dp, t);
        t.setFakeBoldText(false);
        SimView.Btn close = v.btn(C_CHAT_CLOSE, 1, Icons.CLOSE, null, false,
                left + width - 35 * dp, top + 5 * dp,
                left + width - 7 * dp, top + 33 * dp);
        cv.drawButton(c, close);
        float tabTop = top + 37 * dp, gap = 5 * dp;
        float tabWidth = (width - 24 * dp - 2 * gap) / 3;
        for (int i = 0; i < ChatChannels.KEYS.length; i++) {
            float x = left + 12 * dp + i * (tabWidth + gap);
            SimView.Btn channel = v.btn(C_CHAT_CHANNEL + i, 2, 0,
                    ChatChannels.NAMES[i], chatChannelIndex == i,
                    x, tabTop, x + tabWidth, tabTop + 30 * dp);
            channel.icon = -1;
            cv.drawButton(c, channel);
        }
        float feedTop = tabTop + 38 * dp, feedBottom = top + height - 53 * dp;
        c.save();
        c.clipRect(left + 9 * dp, feedTop, left + width - 9 * dp, feedBottom);
        ArrayList<Feed> messages = new ArrayList<>();
        for (Feed f : feed)
            if (f.kind == F_CHAT && ChatChannels.KEYS[chatChannelIndex].equals(f.channel))
                messages.add(f);
        float y = feedBottom - 5 * dp;
        float textWidth = width - 31 * dp;
        int first = Math.max(0, messages.size() - 32);
        for (int i = messages.size() - 1; i >= first; i--) {
            Feed f = messages.get(i);
            String author = f.author != null ? f.author : f.who == myId() ? "You" : displayPlayer(f.who);
            t.setTextAlign(Paint.Align.LEFT);
            t.setTextSize(10.5f * dp);
            ArrayList<String> wrapped = v.wrap(author + ": " + f.text, textWidth);
            y -= wrapped.size() * 14 * dp + 5 * dp;
            if (y < feedTop - 50 * dp) break;
            t.setColor(f.who == myId() ? 0xFFB6CEFF : 0xFFFFFFFF);
            for (int line = 0; line < wrapped.size(); line++)
                c.drawText(wrapped.get(line), left + 16 * dp,
                        y + (line + 1) * 14 * dp, t);
        }
        c.restore();
        SimView.Btn say = v.btn(C_CHAT_SAY, 2, 0,
                "Message " + ChatChannels.NAMES[chatChannelIndex] + "...",
                false, left + 12 * dp, top + height - 45 * dp,
                left + width - 12 * dp, top + height - 8 * dp);
        say.icon = -1;
        cv.drawButton(c, say);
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
        if (coop()) {
            float x0 = content.left + 4 * dp, x1 = content.right - 4 * dp;
            float channelW = (x1 - x0 - 12 * dp) / ChatChannels.KEYS.length;
            for (int i = 0; i < ChatChannels.KEYS.length; i++)
                btn(C_HUB_CHANNEL + i, ChatChannels.NAMES[i], 0,
                        chatChannelIndex == i, true, x0 + i * (channelW + 6 * dp),
                        oy, x0 + i * (channelW + 6 * dp) + channelW, oy + 32 * dp);
            oy += 38 * dp;
            btn(C_HUB_SAY, "Message " + ChatChannels.NAMES[chatChannelIndex] + "...",
                    0, true, true, x0, oy, x1, oy + 38 * dp);
            oy += 44 * dp;
            // quick phrases: as many as fit on two rows
            float gap = 6 * dp, bh = 30 * dp, x = x0;
            v.text.setTextSize(11 * dp);
            int rows = 0;
            for (int i = 0; i < QUICK.length; i++) {
                float bw = v.text.measureText(QUICK[i]) + 28 * dp;
                if (x + bw > x1) {
                    if (++rows >= 2) break;
                    x = x0;
                    oy += bh + gap;
                }
                btn(C_HUB_QUICK + i, QUICK[i], 0, false, true, x, oy, x + bw, oy + bh);
                x += bw + gap;
            }
            oy += bh + 10 * dp;
        } else {
            para("Galaxy news, newborn stars, wonders and diplomacy land here. In a co-op game this is where players chat and ping stars for each other.", 0x99FFFFFF);
        }
        if (feed.isEmpty()) {
            heading("Nothing yet");
            para("Big events across the galaxy will show up here as they happen.", 0x88FFFFFF);
            return;
        }
        heading("Latest");
        float tx = content.left + 18 * dp, tw = content.width() - 36 * dp;
        for (int i = feed.size() - 1; i >= 0; i--) {
            Feed f = feed.get(i);
            if (f.kind == F_CHAT && !ChatChannels.KEYS[chatChannelIndex].equals(f.channel)) continue;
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
            para("Everyone in a co-op galaxy shows up here with the star they are looking at. You can chat, and ping a star to put a marker on everyone's map.", 0x88FFFFFF);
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
        para("Tap a star on the map, then Ping, to mark it on everyone's map for " + (int) MARK_SECONDS + " seconds. Chat is on the Feed tab.", 0x99FFFFFF);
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
