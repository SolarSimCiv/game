package net.notaglitch.SolarSim;

import android.content.Context;
import android.graphics.Canvas;
import android.util.DisplayMetrics;
import android.view.MotionEvent;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.List;
import org.junit.Assert;
import org.junit.Test;

public class SocialPopoverTest {
    private static SimView view(int discordCount, int nagCount) {
        DisplayMetrics metrics = new DisplayMetrics();
        metrics.widthPixels = 1280;
        metrics.heightPixels = 720;
        metrics.density = 1.0f;
        SimView.discordJoin = true;
        SimView v = new SimView(new Context(metrics));
        v.desktopSetSize(1280, 720);
        ArrayList<SocialFriend> discord = new ArrayList<>();
        for (int i = 0; i < discordCount; i++)
            discord.add(new SocialFriend(String.valueOf(i + 1000),
                    "Discord friend " + i, "Online", ""));
        ArrayList<NagSocial.Relationship> nag = new ArrayList<>();
        for (int i = 0; i < nagCount; i++)
            nag.add(new NagSocial.Relationship(new SocialFriend(
                    "nag-" + i, "NAG friend " + i, "Online", ""), "accepted"));
        NagSocial.Snapshot snapshot = new NagSocial.Snapshot(
                new NagSocial.Profile("", "", ""), "Not signed in",
                nag, List.of(), 0);
        SimView.Host host = (SimView.Host) Proxy.newProxyInstance(
                SimView.Host.class.getClassLoader(), new Class<?>[]{SimView.Host.class},
                (proxy, method, args) -> {
                    switch (method.getName()) {
                        case "discordFriends": return discord;
                        case "discordStatus": return "Connected to Discord";
                        case "nagSnapshot": return snapshot;
                        case "nagSearchResults": return List.of();
                        case "drawNagAvatar": return false;
                        case "drawSocialFriendAvatar": return false;
                    }
                    if (method.getReturnType() == boolean.class) return false;
                    if (method.getReturnType() == int.class) return 0;
                    if (method.getReturnType() == float.class) return 0f;
                    return null;
                });
        v.setHost(host);
        v.screen = 1;
        return v;
    }

    private static void draw(SimView v) {
        BufferedImage frame = new BufferedImage(1280, 720, BufferedImage.TYPE_INT_ARGB);
        Graphics2D graphics = frame.createGraphics();
        try { v.desktopDraw(new Canvas(graphics)); }
        finally { graphics.dispose(); }
    }

    private static void click(SimView v, float x, float y) {
        v.onTouchEvent(MotionEvent.obtainPointer(MotionEvent.ACTION_DOWN, x, y));
        v.onTouchEvent(MotionEvent.obtainPointer(MotionEvent.ACTION_UP, x, y));
    }

    @Test public void popupIsAnchoredAndDoesNotReplaceTitleScreen() {
        SimView v = view(311, 12);
        draw(v);
        float x = v.socialAvatarRect.centerX(), y = v.socialAvatarRect.centerY();
        click(v, x, y);
        Assert.assertTrue(v.socialMenu);
        draw(v);
        Assert.assertTrue(v.socialPopupRect.top >= v.socialAvatarRect.bottom);
        Assert.assertEquals(v.socialAvatarRect.right, v.socialPopupRect.right, 0.01f);
        boolean hasNewGame = false, hasNagLogin = false, hasDiscordAuthorize = false;
        for (int i = 0; i < v.uiN; i++) {
            int id = v.ui.get(i).id;
            if (id == SimView.U_T_NEW) hasNewGame = true;
            if (id == SimView.U_T_NAG_LOGIN) hasNagLogin = true;
            if (id == SimView.U_T_SOCIAL_DISCORD) hasDiscordAuthorize = true;
        }
        Assert.assertTrue("Title menu is still built beneath the popover", hasNewGame);
        Assert.assertTrue("Guest NAG login remains visible", hasNagLogin);
        Assert.assertFalse("Discord authorization not shown when connected", hasDiscordAuthorize);
        for (int i = v.socialOverlayFirst; i < v.uiN; i++) {
            SimView.Btn button = v.ui.get(i);
            if (button.id == SimView.U_T_NAG_LOGIN)
                Assert.assertEquals("Social labels must not reserve space for a nonexistent icon",
                        SimView.ST_SOCIAL, button.style);
            if (button.id == SimView.U_T_SOCIAL_INVITE_BASE)
                Assert.assertEquals(SimView.ST_SOCIAL, button.style);
        }
        Assert.assertEquals(311, v.socialDiscordCount);
        Assert.assertTrue(v.socialDiscordRows >= 1);
        Assert.assertTrue(v.socialDiscordRows < 311);
        Assert.assertEquals(12, v.socialNagCount);
    }

    @Test public void wheelScrollsListsIndependentlyAndOutsideClickDismisses() {
        SimView v = view(311, 25);
        draw(v);
        click(v, v.socialAvatarRect.centerX(), v.socialAvatarRect.centerY());
        draw(v);
        v.onGenericMotionEvent(MotionEvent.obtainScroll(
                v.socialDiscordListRect.centerX(), v.socialDiscordListRect.centerY(), -3));
        Assert.assertTrue(v.socialDiscordFirst > 0);
        Assert.assertEquals(0, v.socialNagFirst);
        int discordPosition = v.socialDiscordFirst;
        v.onGenericMotionEvent(MotionEvent.obtainScroll(
                v.socialNagListRect.centerX(), v.socialNagListRect.centerY(), -2));
        Assert.assertTrue(v.socialNagFirst > 0);
        Assert.assertEquals(discordPosition, v.socialDiscordFirst);
        draw(v);
        click(v, 50, 50);
        Assert.assertFalse(v.socialMenu);
        draw(v);
    }

    @Test public void scrollbarDragCanReachEndOfLongFriendList() {
        SimView v = view(311, 0);
        draw(v);
        click(v, v.socialAvatarRect.centerX(), v.socialAvatarRect.centerY());
        draw(v);
        float x = v.socialDiscordListRect.right - 3f * v.dp;
        float start = v.socialDiscordListRect.top + 3f * v.dp;
        float end = v.socialDiscordListRect.bottom - 2f * v.dp;
        v.onTouchEvent(MotionEvent.obtainPointer(MotionEvent.ACTION_DOWN, x, start));
        v.onTouchEvent(MotionEvent.obtainPointer(MotionEvent.ACTION_MOVE, x, end));
        v.onTouchEvent(MotionEvent.obtainPointer(MotionEvent.ACTION_UP, x, end));
        Assert.assertEquals(311 - v.socialDiscordRows, v.socialDiscordFirst);
    }

    @Test public void avatarCacheOnlyAllowsExpectedHttpsCdnHosts() {
        Assert.assertTrue(SocialAvatarCache.allowed("https://cdn.discordapp.com/avatars/1/abc.png"));
        Assert.assertTrue(SocialAvatarCache.allowed("https://accounts.notaglitch.net/avatar/a.png"));
        Assert.assertTrue(SocialAvatarCache.allowed("https://accounts.notaglitch.net/api/avatar/0123456789abcdef0123456789abcdef.webp"));
        Assert.assertTrue(SocialAvatarCache.allowed("https://lh3.googleusercontent.com/a/profile"));
        Assert.assertTrue(SocialAvatarCache.allowed("https://avatars.githubusercontent.com/u/123"));
        Assert.assertTrue(SocialAvatarCache.allowed("https://meta-achievements.org/avatar.png"));
        Assert.assertFalse(SocialAvatarCache.allowed("http://cdn.discordapp.com/avatars/1/abc.png"));
        Assert.assertFalse(SocialAvatarCache.allowed("https://cdn.discordapp.com.evil.invalid/avatar"));
        Assert.assertFalse(SocialAvatarCache.allowed("https://127.0.0.1/avatar"));
        Assert.assertFalse(SocialAvatarCache.allowed("https://user:pass@cdn.discordapp.com/a"));
    }
}
