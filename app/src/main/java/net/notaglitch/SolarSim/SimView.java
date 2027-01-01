package net.notaglitch.SolarSim;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Canvas;
import android.graphics.Typeface;
import android.graphics.Color;
import android.graphics.DashPathEffect;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.SweepGradient;
import android.graphics.Matrix;
import android.view.MotionEvent;
import android.view.ScaleGestureDetector;
import android.view.View;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Locale;
import java.util.Random;

public class SimView extends View {
    static final double AIM_SLOWMO = 0.12d;
    static final int A_DETONATE = 8;
    static final int A_FEED = 12;
    static final int A_FLING = 1;
    static final int A_FOLLOW = 0;
    static final int A_GROW = 6;
    static final int A_MOON = 2;
    static final int A_NOVA = 9;
    static final int A_PLANET = 3;
    static final int A_SHRINK = 7;
    static final int A_STABILIZE = 5;
    static final int A_STAR = 4;
    static final int A_SUPERNOVA = 10;
    static final int A_WIND = 11;
    static final int BASE_SUBSTEPS = 8;
    static final int BG_STARS = 450;
    static final double DAY = 9.6d;
    static final double DT = 0.02d;
    static final double DT_MIN = 1.0E-4d;
    static final double EPS2 = 0.010000000000000002d;
    static final double ETA = 0.02d;
    static final double ETA_CROSS = 0.1d;
    static final int MAX_BODIES = 260;
    static final int MAX_PARTICLES = 2500;
    static final int MAX_SLOTS = 12;
    static final int MODE_COMET = 5;
    static final int MODE_DETONATE = 8;
    static final int MODE_FLING = 1;
    static final int MODE_MOON = 3;
    static final int MODE_NONE = 0;
    static final int MODE_NOVA = 11;
    static final int MODE_PLANET = 2;
    static final int MODE_SHOCK = 7;
    static final int MODE_STABILIZE = 9;
    static final int MODE_STAR = 4;
    static final int MODE_SUPERNOVA = 10;
    static final int MODE_WELL = 6;
    static final int MODE_WIND = 12;
    static final int NEBULAE = 6;
    static final double ROT_YEARS = 20.0d;
    static final int SCR_CREATE = 2;
    static final int SCR_GAME = 0;
    static final int SCR_OPTIONS = 4;
    static final int SCR_SAVES = 3;
    static final int SCR_TITLE = 1;
    static final double SOFTENING = 0.1d;
    static final int ST_BLOCK = 4;
    static final int ST_CAP = 14;
    static final int ST_CARD = 9;
    static final int ST_CHIP = 8;
    static final int ST_FIELD = 13;
    static final int ST_HEAD = 10;
    static final int ST_HINT = 6;
    static final int ST_ICON = 1;
    static final int ST_MENU = 11;
    static final int ST_PILL = 2;
    static final int ST_RES = 17;
    static final int ST_SLIDER = 12;
    /** a plain rounded card behind other controls (no label, not tappable) */
    static final int ST_PANEL = 18;
    // Popover controls never reserve room for the old menu-style leading icon.
    static final int ST_SOCIAL = 23, ST_SOCIAL_FRIEND = 24;
    static final int ST_SLOT = 16;
    static final int ST_SPEED = 7;
    static final int ST_STACK = 5;
    static final int ST_TEXT = 3;
    static final int ST_TILE = 0;
    static final int ST_TOGGLE = 15;
    static final double SYS_SCALE = 400.0d;
    static final int U_ACT = 900;
    static final int U_BLOCK = 0;
    static final int U_CARD_CLOSE = 18;
    static final int U_CARD_FOLLOW = 17;
    static final int U_CHIP = 23;
    static final int U_C_CREATE = 519;
    static final int U_C_HAB = 515;
    static final int U_C_LANE_NEXT = 517;
    static final int U_C_HAZ_PREV = 545, U_C_HAZ_NEXT = 546;
    static final int U_C_LANE_PREV = 516;
    static final int U_C_NAME = 510;
    static final int U_C_NAME_DICE = 511;
    static final int U_C_SEED_DICE = 518;
    static final int U_C_SHAPE_NEXT = 513;
    static final int U_C_SHAPE_PREV = 512;
    static final int U_C_STARS = 514;
    static final int U_FASTER = 3;
    static final int U_FOLLOW = 4;
    static final int U_GALAXY = 24;
    static final int U_GAL_BACK = 25;
    static final int U_GEN_DONE = 31;
    static final int U_GEN_REROLL = 36;
    static final int U_GEN_SHAPE_NEXT = 33;
    static final int U_GEN_SHAPE_PREV = 32;
    static final int U_GEN_SIZE_NEXT = 35;
    static final int U_GEN_SIZE_PREV = 34;
    static final int U_GROW = 15;
    static final int U_HELP = 8;
    static final int U_HIDE = 9;
    static final int U_MASS_MINUS = 13;
    static final int U_MASS_PLUS = 14;
    static final int U_MENU = 19;
    static final int U_MENU_BG = 22;
    static final int U_MENU_CLOSE = 21;
    static final int U_MENU_GAME = 40;
    static final int U_O_LABELS = 531;
    static final int U_O_Q_NEXT = 534;
    static final int U_O_Q_PREV = 533;
    static final int U_O_TRAILS = 530;
    static final int U_O_FPS = 12190, U_O_BENCH = 12191;
    static final int U_O_SCALE_PREV = 12192, U_O_SCALE_NEXT = 12193;
    static final int U_O_WIND = 532;
    static final int U_O_WIPE = 535;
    /** Options · EVENTS: prev / next for news, warnings, crises (9700..9705) */
    static final int U_O_EV = 9700;
    static final int U_O_MUSIC = 536;
    static final int U_O_SFX = 537;
    static final int U_O_THANKS = 538;
    static final int U_O_KEYS = 539;
    static final int U_O_VOL_MASTER = 547, U_O_VOL_MUSIC = 548, U_O_VOL_SFX = 549;
    /** the planetary guidebook (screen 5) */
    static final int U_GUIDE = 41, SCREEN_GUIDE = 5;
    Guide guide = new Guide();
    long guideScanAt;
    final java.util.ArrayList<Object[]> guideRows = new java.util.ArrayList<>();
    final RectF rf = new RectF();
    boolean musicOn = true, sfxOn = true, showCredits, showKeys;
    /** volumes from the options sliders, 0..1 (0: off) */
    float volMaster = 1f, volMusic = 0.8f, volSfx = 0.8f;
    /** master volume to restore when the in-game menu's sound button unmutes */
    float volUnmute = 1f;
    static final int U_MENU_SOUND = 49;

    /** pushes the sliders' volumes to the music and the sound effects */
    void applyVolumes() {
        this.musicOn = this.volMaster * this.volMusic > 0.001f;
        this.sfxOn = this.volMaster * this.volSfx > 0.001f;
        if (this.music != null) this.music.setLevel(this.volMaster * this.volMusic);
        Sfx.level = this.volMaster * this.volSfx;
        Sfx.enabled = this.sfxOn;
    }

    /** the music in the game, where it plays, and thanks to its composers */
    static final String[][] CREDITS = {
            {"Across the Galaxy", "Menus, star systems, and the alert theme for big events"},
            {"Relaxing Space Music – Cosmos", "Galaxy map"},
            {"Space Cinematic Ambient", "Black holes"},
    };
    static final int U_PAUSE = 1;
    static final int U_PICK = 300;
    static final int U_POWER = 100;
    static final int U_POWER_OFF = 20;
    static final int U_PRESET = 400;
    static final int U_RESET = 5;
    static final int U_SCENE = 6;
    static final int U_SHOW = 10;
    static final int U_SHRINK = 16;
    static final int U_SLOT = 1_000_000;
    static final int U_SLOT_DEL = 2_000_000; // further apart than galaxies are numbered: 200 apart, galaxy 203 was the delete button of 3
    static final int U_SLOWER = 2;
    static final int U_S_BACK = 506;
    static final int U_TRAILS = 7;
    static final int U_TYPE_NEXT = 12;
    static final int U_TYPE_PREV = 11;
    static final int U_T_CONTINUE = 501;
    static final int U_T_NEW = 500;
    static final int U_T_OPTIONS = 503;
    static final int U_T_QUIT = 504;
    static final int U_T_SANDBOX = 505;
    static final int U_T_SAVES = 502;
    static final int U_T_SINGLE = 590;
    static final int U_T_MULTI = 591;
    static final int U_T_NEW_BACK = 592;
    static final int U_T_HOST = 593;
    static final int U_T_JOIN = 594;
    static final int U_T_SERVERS = 595, U_T_RELAY = 599;
    /** title screen is showing the Multi-player menu (Host / Join / Servers) */
    boolean multiMenu;
    static final int U_T_HOST_NEW = 596;
    static final int U_T_HOST_LOAD = 597;
    static final int U_T_SRV_REFRESH = 598;
    static final int U_T_SRV = 570; // 570..573: a game found on the Wi-Fi or a relay
    static final int U_T_SRV_PREV = 574, U_T_SRV_NEXT = 575, U_T_HOST_PUBLIC = 578, U_T_HOST_PASS = 579, U_T_BROWSE_RELAYS = 589, U_T_ADD_PRIVATE_SERVER = 12140,
            U_T_ADDRESS_IP = 12141, U_T_ADDRESS_PORT = 12142, U_T_ADDRESS_SAVE = 12143,
            U_T_RELAY_PREV = 12144, U_T_RELAY_NEXT = 12145, U_T_RELAY_REFRESH = 12146,
            U_T_ADD_PRIVATE_RELAY = 12147, U_T_RELAY_TOGGLE_BASE = 12150;
    boolean hostMenu, serverMenu, hostNext, searching;
    boolean relayMenu, addressMenu, addressIsRelay, addressSaving, directoryLoading;
    String addressHost = "", addressPort = "47620", directoryStatus = "";
    int relayPage;
    final java.util.List<RelayDirectory.Entry> publicRelayDirectory = new java.util.ArrayList<>();
    /** the Servers screen's page, and the password last typed to join a game */
    int serverPage;
    String coopPassword = "";
    java.util.List<Net.Found> servers = new java.util.ArrayList<>();
    static final int U_C_MAP_PREV = 580, U_C_MAP_NEXT = 581, U_C_NATIVES_PREV = 12520, U_C_NATIVES_NEXT = 12521, U_C_RIVALS_PREV = 12500, U_C_RIVALS_NEXT = 12501, U_C_MODE_PREV = 12502, U_C_MODE_NEXT = 12503, U_C_GEN_PREV = 12504, U_C_GEN_NEXT = 12505;
    static final int U_C_SPEC_PREV = 582, U_C_SPEC_NEXT = 583;
    static final int U_C_PRIV_PREV = 584, U_C_PRIV_NEXT = 585, U_T_HOST_PRIVACY = 586;
    static final int U_T_LEAVE_COOP = 587;
    static final int U_T_MODS = 12199;
    /** Profile-anchored social popover, available on the title and during gameplay. */
    static final int U_T_SOCIAL = 12200, U_T_SOCIAL_CLOSE = 12201;
    static final int U_T_SOCIAL_FRIENDS = 12202, U_T_SOCIAL_ACCOUNT = 12203;
    static final int U_T_SOCIAL_DISCORD = 12204, U_T_SOCIAL_PAGE = 12205, U_T_SOCIAL_MESSAGES = 12206;
    static final int U_T_SOCIAL_INVITE_BASE = 12220;
    static final int U_T_NAG_LOGIN = 12300, U_T_NAG_LOGOUT = 12301;
    static final int U_T_NAG_FIND = 12302, U_T_NAG_PAGE = 12303;
    static final int U_T_NAG_INVITES = 12304, U_T_NAG_DISCORD_SHARE = 12305;
    static final int U_T_NAG_ACTION_BASE = 12310;
    static final int U_T_NAG_INVITE_BASE = 12320;
    boolean nagShowInvitations;
    boolean nagShowSearch;
    boolean socialMenu;
    final java.util.Map<Integer,String> remoteCivilizationNames=new java.util.HashMap<>();
    String civilizationName(int playerId) {
        if(coop!=null && coop.vsMode() && coop.net!=null) {
            if(coop.net.host && coop.vsGame!=null) {
                VsGame.Profile p=coop.vsGame.bySeat(playerId);
                if(p!=null && !p.civ.civName.isEmpty())return p.civ.civName;
            }
            String remote=remoteCivilizationNames.get(playerId);
            if(remote!=null && !remote.isEmpty())return remote;
        }
        return civ!=null && playerId==(coop!=null&&coop.net!=null?coop.net.myId:0)
            && !civ.civName.isEmpty()?civ.civName:"Unnamed Civilization";
    }

    void receiveCivilizationNames(String body) {
        remoteCivilizationNames.clear();
        if(body==null)return;
        for(String row:body.split("\n")) {
            String[] fields=row.split("\t",2);
            if(fields.length!=2)continue;
            try {
                int id=Integer.parseInt(fields[0]);
                if(id>=0&&id<=Net.MAX_DEDICATED_PLAYERS) {
                    String safe=CivName.safe(fields[1]);
                    remoteCivilizationNames.put(id,safe);
                    if(coop!=null && coop.net!=null && id==coop.net.myId
                            && civ!=null && !safe.isEmpty())civ.civName=safe;
                }
            } catch(NumberFormatException ignored){}
        }
    }

    void askCivilizationName() {
        if(civ==null||host==null)return;
        if(coop!=null && coop.vsMode() && coop.net!=null && coop.net.host
                && coop.net.dedicated) {
            toast("Civilization renaming requires an authenticated client");
            return;
        }
        host.editText("Civilization name (3–32 letters, separate from NAG username)",
            civ.civName==null?"":civ.civName,proposed->{
                if(!CivName.valid(proposed)) {
                    toast("Use 3–32 letters, numbers, spaces, hyphens or apostrophes");
                    return;
                }
                if(coop!=null && coop.vsMode() && coop.net!=null) {
                    if(coop.net.host) {
                        if(coop.vsGame!=null) {
                            VsGame.Profile p=coop.vsGame.bySeat(0);
                            if(p!=null) {
                                p.civ.civName=CivName.safe(proposed);
                                civ.civName=p.civ.civName;
                                coop.vsGame.persist();
                                coop.vsGame.publishCivilizationNames();
                                saveGame();
                                toast("Civilization renamed");
                            }
                        }
                    } else coop.net.send("CIV_RENAME",CivName.safe(proposed));
                } else {
                    civ.civName=CivName.safe(proposed);
                    saveGame();
                    toast("Civilization renamed");
                }
            });
    }

    /** Dedicated-game native inbox; contents are host-authenticated, never stored in the UI. */
    boolean nativeMessagesOpen;
    /** the open in-game text prompt (themed, drawn over everything), or null; promptIme is the platform keyboard */
    TextPrompt prompt;
    TextPrompt.Ime promptIme;

    /** opens the game's own text prompt (TextPrompt.TEXT, NUMBER or PASSWORD); a prompt already open is replaced */
    void showPrompt(String title, String initial, int kind, TextCallback cb) {
        showPrompt(title, initial, kind, cb, null, null, true);
    }

    /** as above, with a hint greyed in the empty field, the OK button's label (null: OK), and whether the starting
     *  text starts selected (false: the caret waits after it, as the chat line wants for "/") */
    void showPrompt(String title, String initial, int kind, TextCallback cb, String hint, String okLabel, boolean selectAll) {
        replacePrompt();
        prompt = new TextPrompt(this, title, initial, kind, cb);
        prompt.hint = hint;
        prompt.okLabel = okLabel;
        if (!selectAll) prompt.anchor = prompt.caret;
        if (promptIme != null) promptIme.open(prompt);
        invalidate();
    }

    /** a new prompt replaces an open one: it closes unanswered, but a confirm still hears its cancel */
    private void replacePrompt() {
        TextPrompt old = prompt;
        if (old == null) return;
        old.close();
        if (old.onCancel != null) old.onCancel.run();
    }

    /** the game's own yes/no box: onOk on the filled button, onCancel (may be null) on the other, Esc or Back */
    void showConfirm(String title, String message, String okLabel, String cancelLabel, Runnable onOk, Runnable onCancel) {
        replacePrompt();
        prompt = new TextPrompt(this, title, null, TextPrompt.CONFIRM, onOk == null ? null : t -> onOk.run());
        prompt.message = message;
        prompt.okLabel = okLabel;
        prompt.cancelLabel = cancelLabel;
        prompt.onCancel = onCancel;
        invalidate();
    }
    boolean nativeMessagesFromGame;
    String nativeMessageSelected="";
    org.json.JSONObject nativeMessageSnapshot=new org.json.JSONObject();
    org.json.JSONObject nativeMessageCurrent=new org.json.JSONObject();
    int nativeMessagesPage;
    int nativeMessageContactsPage;
    long nativeMessagesNextRefresh;
    boolean nativeMessagesRefreshList;
    boolean nativeMessagesRequesting;
    long nativeMessagesEpoch;
    int nativeMessageChannel=-1;
    int nativeMessagesPressed=-1;
    static final int U_DM_BACK=12900,U_DM_PREV=12901,U_DM_NEXT=12902,
            U_DM_REFRESH=12903,U_DM_CREATE=12904,U_DM_ACCEPT=12905,
            U_DM_DECLINE=12906,U_DM_SEND=12907,U_DM_CLOSE=12908,
            U_DM_CONTACT_BASE=12920,U_DM_CONVO_BASE=12950,
            U_DM_GROUP=12980,U_DM_LEAVE=12981,U_DM_INVITE=12982,
            U_DM_CHANNEL_BASE=12930;
    int socialNagFirst, socialDiscordFirst;
    int socialNagCount, socialDiscordCount, socialNagRows, socialDiscordRows;
    int socialOverlayFirst, socialPressedId = -1, socialDragSection;
    boolean socialTouchCaptured, socialDragging, socialScrollbarDragging;
    float socialDownY, socialRowHeight;
    int socialScrollStart;
    final RectF socialAvatarRect = new RectF();
    final RectF socialPopupRect = new RectF();
    final RectF socialNagListRect = new RectF();
    final RectF socialDiscordListRect = new RectF();
    final java.util.List<SocialAvatarRow> socialAvatarRows = new java.util.ArrayList<>();

    static final class SocialAvatarRow {
        final SocialFriend friend;
        final RectF bounds;
        SocialAvatarRow(SocialFriend friend, RectF bounds) {
            this.friend = friend;
            this.bounds = bounds;
        }
    }
    static final int U_T_ROSTER = 12100, U_T_ROSTER_PREV = 12101, U_T_ROSTER_NEXT = 12102;
    static final int U_T_ROSTER_CODE = 12105;
    static final int U_T_RENAME_CIV = 12104;
    static final int U_O_ORBIT_RATE = 12103;
    static final int U_T_HOST_CAPACITY = 12110;
    static final int U_T_HOST_MODE = 12111, U_T_PLAYER_NAME = 12113;
    static final int U_T_HOST_ACCOUNT = 12114;
    static final int U_T_VS_MOD_SPECIES = 12115;
    static final int U_T_VS_SPAWN_FRIEND = 12116, U_T_VS_SPAWN_ALLOW = 12117;
    static final int U_T_ROSTER_ALLY = 12120; // 12120..12122
    static final int U_T_DIP_ALLY = 12130, U_T_DIP_WAR = 12131;
    static final int U_T_DIP_ALLIANCE_WAR = 12132, U_T_DIP_PEACE = 12133;
    static final int U_T_DIP_CHARTS = 12134, U_T_DIP_COHAB = 12135, U_T_DIP_RECON = 12136;
    int diplomacyTarget = -1;
    boolean rosterMenu;
    static final int U_T_VS_SPECIES = 12106; // the commander, who settles the species
    static final int U_C_COMMANDER = 12107;
    static final int U_T_VS_START = 12109;
    /** the first time in a VS galaxy: the menu that chooses the species and where to start. The server waits for the answer */
    boolean vsSetup;
    String vsSetupGalaxy = "";
    /** the species the host's mods add {id, name, description, how they look or ""}, and the one chosen, or -1 for one of the game's own */
    final java.util.ArrayList<String[]> vsModSpecies = new java.util.ArrayList<>();
    int vsModSpeciesAt = -1;
    /** the friend to start near, chosen for this galaxy only ("" = anywhere) */
    String vsSpawnFriend = "";
    int rosterPage;
    static final int U_T_ACHIEVEMENTS = 576, U_T_LEADERBOARDS = 577;
    /** the species of a new civilisation (Civ.SP_*) */
    int cSpecies = Civ.SP_TERRESTRIAL;
    String cCustomSpecies = "";
    java.util.List<net.notaglitch.solarsim.api.registry.SpeciesDef> cModSpecies = java.util.List.of();
    private void readCreateSpecies() {
        var mm = net.notaglitch.SolarSim.mods.ModManager.get();
        if (mm != null) mm.scanInstalledMods();
        cModSpecies = mm == null ? java.util.List.of() : mm.previewSpeciesForSlot(prefs().getInt("nextSlot", 1));
        cModes = mm == null ? java.util.List.of() : mm.previewModesForSlot(prefs().getInt("nextSlot", 1));
        cMode = ""; // every new galaxy starts from the usual game
        cWorldGens = mm == null ? java.util.List.of() : mm.previewWorldGensForSlot(prefs().getInt("nextSlot", 1));
        cWorldGen = "";
        if (selectedCustomSpecies() == null) cCustomSpecies = "";
        ModPeople.coming(mm == null ? null : mm.previewPeopleForSlot(prefs().getInt("nextSlot", 1)));
        cCommander = Commander.clean(prefs().getString("commander.last", ""));
        if (cCustomSpecies.isEmpty() && !cCommander.isEmpty()) cSpecies = Commander.species(Looks.read(cCommander));
    }
    /** the game mode of a new galaxy ("" = the usual game), and those the chosen mods offer */
    String cMode = "";
    java.util.List<net.notaglitch.solarsim.api.registry.GameModeDef> cModes = java.util.List.of();
    net.notaglitch.solarsim.api.registry.GameModeDef createMode() {
        for (var d : cModes) if (d.id().toString().equals(cMode)) return d;
        return null;
    }
    /** how a new galaxy is made ("" = the usual way), and what the chosen mods offer */
    String cWorldGen = "";
    java.util.List<net.notaglitch.solarsim.api.registry.WorldGenDef> cWorldGens = java.util.List.of();
    net.notaglitch.solarsim.api.registry.WorldGenDef createWorldGenDef() {
        if (createCreative) return null;
        for (var d : cWorldGens) if (d.id().toString().equals(cWorldGen)) return d;
        return null;
    }
    private WorldGen createWorldGen() { return WorldGen.of(createWorldGenDef()); }
    void cycleCreateWorldGen(int delta) {
        int at = 0;
        for (int n = 0; n < cWorldGens.size(); n++) if (cWorldGens.get(n).id().toString().equals(cWorldGen)) at = n + 1;
        at = Math.floorMod(at + delta, cWorldGens.size() + 1);
        cWorldGen = at == 0 ? "" : cWorldGens.get(at - 1).id().toString();
        var d = createWorldGenDef();
        regenPreview();
        toast(d == null ? "Stars and worlds as usual" : (d.name() + ": " + d.description()).trim());
    }
    void cycleCreateMode(int delta) {
        int at = 0;
        for (int n = 0; n < cModes.size(); n++) if (cModes.get(n).id().toString().equals(cMode)) at = n + 1;
        at = Math.floorMod(at + delta, cModes.size() + 1);
        cMode = at == 0 ? "" : cModes.get(at - 1).id().toString();
        var d = createMode();
        if (d != null) GameModes.setup(this, d);
        else if (selectedCustomSpecies() == null && !cCommander.isEmpty()) cSpecies = Commander.species(Looks.read(cCommander));
        regenPreview();
        toast(d == null ? "The usual game" : (d.name() + ": " + d.description() + " " + GameModes.goal(d)
                + (d.rules().overrides() ? " Choosing it lets its mod change the game's own numbers and calculations." : "")).trim());
    }
    /** whether the game mode has already decided this row of the screen; the player is told */
    private boolean modeDecides(java.util.function.Function<net.notaglitch.solarsim.api.registry.GameModeDef.Setup, Object> what) {
        var d = createCreative ? null : createMode();
        if (d == null || what.apply(d.setup()) == null) return false;
        toast(d.name() + " decides this");
        return true;
    }
    private net.notaglitch.solarsim.api.registry.SpeciesDef selectedCustomSpecies() {
        for (var def : cModSpecies) if (def.id().toString().equals(cCustomSpecies)) return def;
        return null;
    }
    String createSpeciesName() {
        var def = selectedCustomSpecies();
        return def == null ? Civ.SPECIES_NAMES[cSpecies] : def.name();
    }
    void cycleCreateSpecies(int delta) {
        int index = 0; // the commander's own, then those of mods
        for (int n=0;n<cModSpecies.size();n++)
            if(cModSpecies.get(n).id().toString().equals(cCustomSpecies)) index=1+n;
        index=Math.floorMod(index+delta,1+cModSpecies.size());
        if(index==0){
            cCustomSpecies="";
            cSpecies=cCommander.isEmpty()?Civ.SP_TERRESTRIAL:Commander.species(Looks.read(cCommander));
        }
        else {cSpecies=Civ.SP_TERRESTRIAL;cCustomSpecies=cModSpecies.get(index-1).id().toString();}
        var def=selectedCustomSpecies();
        toast(createSpeciesName()+": "+(def==null?Civ.SPECIES_DESC[cSpecies]:def.description()));
    }
    /** create screen: a civilisation galaxy with no fog of war */
    boolean cReveal;
    /** a new galaxy's computer-run civilizations: off leaves the galaxy to the players */
    boolean cRivals = true;
    /** a new galaxy's native peoples, who can't travel in space yet (experimental) */
    boolean cNatives = true;
    /** co-op host: false = Invite Only / Ask to Join (default), true = Open join from Discord status */
    boolean coopOpenJoin;
    /** set by the desktop launcher when Discord can be used (no Discord options on phones) */
    static boolean discordJoin;


    boolean hasLiveCoop() {
        return this.coop != null && (this.coop.host() || this.coop.started) && this.galaxy != null && this.currentSystem != null;
    }

    /** fog of war: whether this system's details (planets, life, notable features, wormholes) are known */
    boolean charted(Galaxy.StarSys st) {
        if (st == null) return false;
        Civ c = this.civ;
        if (c == null || !c.fog || st.owner != this.galaxy) return true;
        return st.visited || c.seen.contains(st.index);
    }

    boolean fogOn() {
        return this.civ != null && this.civ.fog;
    }

    /** the co-op session (hosting or joined), or null */
    Coop coop;
    /** A visitor's server galaxy is never an owned local save, even after disconnect. */
    boolean multiplayerGuest;

    void netLock(boolean on) {
        if (this.host != null) this.host.netLock(on);
    }

    /** a civilisation save to host from the Multi-player menu: the last one played */
    SlotInfo lastCivSlot() {
        int last = prefs().getInt("lastSlot", -1);
        SlotInfo best = null;
        for (SlotInfo si : this.slots) {
            if (si.creative || si.old) continue;
            if (si.id == last) return si;
            if (best == null || si.savedAt > best.savedAt) best = si;
        }
        return best;
    }

    void startHosting() {
        if (this.civ == null || this.galaxy == null) return;
        loadRelay();
        try {
            Net.HostOptions o = new Net.HostOptions();
            o.listed = hostPublic();
            o.password = hostPassword();
            o.maxPlayers = hostCapacity();
            o.mode = hostGameMode();
            o.accountRequired = hostOnlineMode();
            if (o.accountRequired && (host == null || !host.nagSnapshot().profile.signedIn())) {
                toast("Online mode requires signing in to your Not a Glitch account");
                return;
            }
            if ("vs".equals(o.mode)) { this.speedIdx = CIV_SPEED_DEFAULT; this.paused = false; }
            o.species = this.civ.species;
            String name = o.accountRequired ? host.nagSnapshot().profile.username : multiplayerName();
            Net n = Net.startHost(name, this.galaxy.name, o);
            this.coop = new Coop(this, n);
            this.civ.craftTag = "";
            netLock(true);
            toast("Hosting " + ("vs".equals(o.mode) ? "VS." : "Co-op") + (o.listed ? " · listed in Servers" : "") + (o.password.length() > 0 ? " · password on" : "")
                    + " · your code is in " + this.coop.codePlace());
        } catch (java.io.IOException e) {
            toast("Couldn't start hosting on this network");
        }
    }

    void askJoinCode() {
        if (this.host == null) return;
        loadRelay();
        this.host.editText("Host's code (like ABC-DEF), or 4 digits on the same Wi-Fi", "", new TextCallback() {
            public void done(String str) {
                String code = str.trim();
                if (code.matches("[0-9]{4}")) {
                    joinCode(code);
                    return;
                }
                if (Net.isRelayCode(code)) {
                    joinRelay(Net.relayCodeOf(code));
                    return;
                }
                java.net.InetSocketAddress a = Online.decode(code);
                if (a == null) {
                    toast("That isn't a code. Anyone in the game finds it in Menu > Players");
                    return;
                }
                Net.Found g = new Net.Found();
                g.addr = a.getAddress();
                g.port = a.getPort();
                g.code = code.toUpperCase(java.util.Locale.US);
                g.name = "the host's galaxy";
                g.hostName = "the host";
                joinFound(g);
            }
        });
    }

    // ---- relay server setting ----
    static final String DEFAULT_RELAY = "srv.spacesim.fun"; // Google Cloud relay; players can still change it

    String relaySetting() {
        try {
            return prefs().getString("relay", DEFAULT_RELAY);
        } catch (RuntimeException e) {
            return DEFAULT_RELAY;
        }
    }

    void loadRelay() {
        Net.relayAddr = relaySetting();
    }

    void askRelay() {
        if (this.host == null) return;
        this.host.editText("Relay server address (like relay.example.com or 203.0.113.5:47620). Leave empty to turn it off", relaySetting(), new TextCallback() {
            public void done(String str) {
                String a = str.trim().replace("http://", "").replace("https://", "");
                if (a.endsWith("/")) a = a.substring(0, a.length() - 1);
                prefs().edit().putString("relay", a).apply();
                Net.relayAddr = a;
                toast(a.length() == 0 ? "Relay server off · online play uses your router (works on most home Wi-Fi)" : "Relay server set to " + a + " · host and join codes now work on any network");
            }
        });
    }

    String hostGameMode() {
        return "vs".equals(prefs().getString("coopGameMode", "coop")) ? "vs" : "coop";
    }

    /** NAG account identity takes precedence over any locally persisted nickname. */
    String authenticatedPlayerName() {
        if (host == null) return null;
        NagSocial.Profile profile = host.nagSnapshot().profile;
        if (!profile.signedIn() || profile.username == null) return null;
        String verifiedName = Net.clean(profile.username).trim();
        return verifiedName.isEmpty() ? null : verifiedName.substring(0, Math.min(32, verifiedName.length()));
    }

    boolean allowVsNearbySpawns() {
        return prefs().getBoolean("allowVsNearbySpawns",false);
    }

    /** whether others may ask to start near you: part of the setup menu, and of the pause menu from then on */
    void toggleVsNearbySpawns() {
        boolean on = !allowVsNearbySpawns();
        prefs().edit().putBoolean("allowVsNearbySpawns", on).apply();
        if (hasLiveCoop() && coop.vsMode() && !coop.host()) coop.net.send("VS_NEARBY", on ? "1" : "0");
    }

    void askVsSpawnFriend() {
        if (host == null) return;
        host.editText("Friend's username to start near (blank = random)", vsSpawnFriend, name -> {
            String candidate = Net.clean(name).trim();
            if (!candidate.isEmpty() && Net.spawnName(candidate).isEmpty()) {
                toast("Enter a 3–32 character username, or leave blank for random.");
                return;
            }
            vsSpawnFriend = candidate;
        });
    }

    /** the world being opened, or null: its screen covers everything and takes no input */
    WorldLoad worldLoad;
    /** set by the apps: open worlds behind a loading screen. Servers and tests open them at once */
    boolean loadingScreens;

    /** opens a saved galaxy from a menu; then: what follows once it's open, or null */
    void openSlot(int id, Runnable then) {
        SlotInfo s = slotById(id);
        if (s != null && modsInTheWay(s)) return;
        if (!loadingScreens || s == null || s.old) {
            loadSlot(id);
            if (then != null) then.run();
            return;
        }
        worldLoad = WorldLoad.own("Loading world", s.name, () -> slotGalaxy(s), g -> {
            builtGalaxy = g;
            loadSlot(id);
            builtGalaxy = null;
            if (then != null) then.run();
        });
    }

    private Galaxy builtGalaxy;

    private static Galaxy slotGalaxy(SlotInfo s) {
        return new Galaxy(s.name, s.seed, s.type, s.n, s.hab, s.lanes, s.creative ? Galaxy.GEN : Math.max(3, Math.min(s.gen, Galaxy.GEN)), WorldGen.read(s.recipe)); // creative saves regenerate with today's rules; a civilization keeps the galaxy it was founded in
    }

    /** the Create button: the preview is the new galaxy, unless something changed since it was drawn */
    void openNewGalaxy() {
        if (!loadingScreens) {
            createGalaxy();
            return;
        }
        Galaxy ready = cDirty ? null : cPreview;
        String name = cName;
        long seed = cSeed;
        int type = cType, stars = cStars, hab = cHab, lanes = Galaxy.lanesArg(cLanes, Galaxy.HAZ_STEPS[cHaz]);
        WorldGen recipe = createWorldGen();
        worldLoad = WorldLoad.own("Generating world", name, () -> ready != null ? ready : new Galaxy(name, seed, type, stars, hab, lanes, Galaxy.GEN, recipe), g -> {
            cPreview = g;
            cDirty = false;
            createGalaxy();
        });
    }

    private static Galaxy joinedGalaxy(String welcome) {
        String[] g = welcome.split("\n", 2)[0].split("\t", -1);
        return new Galaxy(g[0], Long.parseLong(g[1]), Integer.parseInt(g[2]), Integer.parseInt(g[3]), Integer.parseInt(g[4]), Integer.parseInt(g[5]),
                Math.max(3, Math.min(Integer.parseInt(g[6]), Galaxy.GEN)), g.length > 8 ? WorldGen.read(g[8]) : null);
    }

    /** let into someone's game: their galaxy is built behind the loading screen before the rest of it is read */
    void loadJoinedWorld(String welcome) {
        if (!loadingScreens) return;
        if (worldLoad == null || !worldLoad.joining) worldLoad = WorldLoad.join(Net.clean(welcome.split("\t", 2)[0]).trim());
        worldLoad.build(() -> joinedGalaxy(welcome));
    }

    /** the server has no civilization for this player yet */
    void openVsSetup(String galaxyName) {
        if (screen != 1) openTitleMenu();
        socialMenu = false;
        String[] lines = galaxyName.split("\n");
        vsSetupGalaxy = Net.clean(lines[0]).trim();
        vsModSpecies.clear();
        for (int i = 1; i < lines.length && i <= 64; i++) {
            String[] f = lines[i].split("\t", -1);
            if (f.length == 4 && net.notaglitch.solarsim.api.ModId.isValid(f[0])) vsModSpecies.add(new String[]{f[0], Net.clean(f[1]), Net.clean(f[2]), net.notaglitch.solarsim.api.ModId.isValid(f[3]) ? f[3] : ""});
        }
        vsModSpecies.sort((a, b) -> a[1].compareTo(b[1]));
        vsModSpeciesAt = -1;
        vsSpawnFriend = "";
        vsSetup = true;
    }

    void startVsCivilization() {
        if (!vsSetup || coop == null) return;
        vsSetup = false;
        coop.net.send("VS_SETUP", vsSpecies() + "\t" + vsSpawnFriend + "\t" + (allowVsNearbySpawns() ? 1 : 0)
                + "\t" + (vsModSpeciesAt < 0 ? "" : vsModSpecies.get(vsModSpeciesAt)[0]) + "\t" + vsCommander());
        if (loadingScreens) worldLoad = WorldLoad.join(vsSetupGalaxy);
        else toast("Founding your civilization...");
    }

    void cancelVsSetup() {
        vsSetup = false;
        if (coop != null) coop.end();
        toast("Left without starting a civilization");
    }

    String multiplayerName() {
        String verified = authenticatedPlayerName();
        if (verified != null) return verified;
        String text = Net.clean(prefs().getString("multiplayerName", "Player")).trim();
        return text.isEmpty() ? "Player" : text.substring(0, Math.min(32, text.length()));
    }

    void askPlayerName() {
        if (this.host == null) return;
        if (authenticatedPlayerName() != null) {
            toast("Player name is locked to your Not a Glitch username while signed in");
            return;
        }
        this.host.editText("Player name (up to 32 characters)", multiplayerName(), new TextCallback() {
            public void done(String name) {
                String clean = Net.clean(name).trim();
                if (clean.isEmpty()) clean = "Player";
                prefs().edit().putString("multiplayerName", clean.substring(0, Math.min(32, clean.length()))).apply();
            }
        });
    }

    // ---- commanders: who leads a civilization that is about to start, or an old one that has none yet

    final CommanderView commanderView = new CommanderView(this);
    /** made by the player for the next galaxy, as Looks writes them, or "" */
    String cCommander = "";
    /** by what is asked of them: someone who fits where the player's own doesn't, the same until another is asked for */
    private final java.util.HashMap<String, String> fitting = new java.util.HashMap<>();

    private String commanderFor(String made, int species, net.notaglitch.solarsim.api.registry.SpeciesDef custom, String people, int age) {
        PeopleArt.Look k = Looks.read(made);
        if (k != null && (people != null ? people.equals(k.people) : custom != null || Commander.species(k) == species)) return made;
        return fitting.computeIfAbsent(species + "|" + people + "|" + age, x -> Looks.write("", Commander.born(species, people, new Random().nextLong(), age)));
    }

    /** who will lead the galaxy being set up */
    String createCommander() {
        var custom = selectedCustomSpecies();
        return commanderFor(cCommander, cSpecies, custom, Commander.people(custom), createAge());
    }

    /** the age a new civilization starts in: 0 on its homeworld in the Stone Age, 8 in space */
    private int createAge() {
        var d = createCreative ? null : createMode();
        return d != null && d.home() != null ? 0 : 8;
    }

    private void editCreateCommander() {
        var custom = selectedCustomSpecies();
        var mode = createCreative ? null : createMode();
        boolean fixed = mode != null && mode.setup().speciesId() != null; // the mode has decided the species, so only those bodies
        commanderView.open(createCommander(), fixed && custom == null ? cSpecies : -1, Commander.people(custom), createAge(), "Done", false, made -> {
            cCommander = made;
            prefs().edit().putString("commander.last", made).apply();
            if (selectedCustomSpecies() == null) cSpecies = Commander.species(Looks.read(made));
        });
    }

    /** who the player will lead a VS galaxy with: "" if that has to wait until the host's mods are here */
    String vsCommander() {
        String people = vsPeople();
        if (people != null && ModPeople.def(people) == null) return "";
        return commanderFor(prefs().getString("vs.commander", ""), vsSpecies(), null, people, 8);
    }

    /** the only people the chosen species of a mod can have, or null */
    private String vsPeople() {
        String s = vsModSpeciesAt < 0 ? "" : vsModSpecies.get(vsModSpeciesAt)[3];
        return s.isEmpty() ? null : s;
    }

    private void editVsCommander() {
        String people = vsPeople();
        if (people != null && ModPeople.def(people) == null) {
            toast("This species comes with the host's mods. You can choose your commander once you're there");
            return;
        }
        commanderView.open(vsCommander(), -1, people, 8, "Done", false, made ->
                prefs().edit().putString("vs.commander", made).putInt("vsSpecies", Commander.species(Looks.read(made))).apply());
    }

    private Galaxy commanderOffered;

    /** a galaxy from before there were commanders asks for one each time it is opened, until someone is kept */
    private void offerCommander() {
        if (this.screen != 0 || this.host == null || this.galaxy == null || this.commanderOffered == this.galaxy || !canChooseCommander() || this.prompt != null || modsUi.open || commanderView.open
                || gamePauseMenu || socialMenu || nativeMessagesOpen || bench.running || coop != null && coop.net != null && coop.net.dedicated) return;
        this.commanderOffered = this.galaxy;
        chooseCommander();
        toast(Homeland.on(this.civ) ? "Choose who founded your family" : "Choose who leads your civilization");
    }

    /** an older civilization's own commander, chosen once */
    boolean canChooseCommander() {
        return civ != null && Commander.open(civ) && (coop == null || coop.host() || coop.vsMode() || coop.net != null && coop.net.remoteDedicated);
    }

    void chooseCommander() {
        if (!canChooseCommander()) return;
        var custom = civ.customSpecies();
        String people = Commander.people(custom);
        commanderView.open(Looks.write("", Commander.of(civ)), custom == null ? civ.species : -1, ModPeople.def(people) == null ? null : people, Commander.age(civ), "Keep them", true, made -> {
            if (civ == null || !Commander.open(civ)) return;
            if (coop != null && coop.vsMode() && !coop.host()) { // the host has the last word
                coop.net.send("COMMANDER", made);
                return;
            }
            civ.commander = Commander.checked(made, civ.species, civ.customSpecies());
            if (coop != null && coop.vsMode() && coop.vsGame != null) {
                VsGame.Profile p = coop.vsGame.bySeat(0);
                if (p != null) p.civ.commander = civ.commander;
                coop.vsGame.persist();
            }
            saveGame();
        });
        if (coop == null && !paused) { // nothing goes on without them
            paused = true;
            commanderView.closed = () -> paused = false;
        }
    }

    int vsSpecies() {
        return Math.max(0, Math.min(Civ.NSPECIES - 1, prefs().getInt("vsSpecies", Civ.SP_TERRESTRIAL)));
    }

    String vsIdentity() {
        String id = prefs().getString("vs.identity", "");
        if (!VsGame.validToken(id)) {
            id = java.util.UUID.randomUUID().toString();
            prefs().edit().putString("vs.identity", id).commit();
        }
        return id;
    }

    int hostCapacity() {
        return Math.max(2, Math.min(Net.MAX_HOST_PLAYERS, prefs().getInt("coopMaxPlayers", Net.DEFAULT_HOST_PLAYERS)));
    }

    void askHostCapacity() {
        if (this.host == null) return;
        this.host.editNumber("Maximum players (2 to 32, including host)", String.valueOf(hostCapacity()), new TextCallback() {
            public void done(String number) {
                try {
                    int count = Integer.parseInt(number.trim());
                    if (count < 2 || count > Net.MAX_HOST_PLAYERS) {
                        toast("Choose a player count from 2 to 32");
                        return;
                    }
                    prefs().edit().putInt("coopMaxPlayers", count).apply();
                    toast("Room capacity set to " + count + " players");
                } catch (NumberFormatException e) {
                    toast("Enter a whole number between 2 and 32");
                }
            }
        });
    }

    /** Dedicated server defaults online; a game hosted by a player defaults offline. */
    boolean hostOnlineMode() {
        return prefs().getBoolean("coopAccountOnline", false);
    }

    boolean hostPublic() {
        try {
            return prefs().getBoolean("coopPublic", false);
        } catch (RuntimeException e) {
            return false;
        }
    }

    String hostPassword() {
        try {
            return prefs().getString("coopPassword", "");
        } catch (RuntimeException e) {
            return "";
        }
    }

    /** the relays the Servers screen asks: the default one, this player's relay, and any they added */
    java.util.List<String> browseRelays() {
        java.util.LinkedHashMap<String, String> m = new java.util.LinkedHashMap<>();
        java.util.ArrayList<String> all = new java.util.ArrayList<>();
        all.add(DEFAULT_RELAY);
        all.add(relaySetting());
        String extra = "";
        try {
            extra = prefs().getString("browseRelays", "");
        } catch (RuntimeException ignored) {
        }
        for (String a : extra.split("[,\\s]+")) all.add(a);
        java.util.HashSet<String> disabled = new java.util.HashSet<>();
        String disabledRaw = prefs().getString("browseRelaysDisabled", "");
        for (String d : disabledRaw.split(",")) {
            String address = normalizePrivateServer(d);
            if (address != null) disabled.add(address);
        }
        for (String a : all) {
            String normalized = normalizePrivateServer(a);
            if (normalized != null && !disabled.contains(normalized)) m.put(normalized, normalized);
        }
        return new java.util.ArrayList<>(m.values());
    }

    /** Private servers use the direct dedicated-server gateway, not the relay subscription list. */
    static String normalizePrivateServer(String input) {
        String a = input == null ? "" : input.trim();
        if (a.isEmpty() || a.length() > 253 || a.contains("/") || a.contains("\\")
                || a.contains("@") || a.contains("?") || a.contains("#")
                || a.indexOf(' ') >= 0 || a.indexOf((char)9) >= 0) return null;
        if (a.startsWith("[") || a.contains("://")) return null;
        int colon = a.indexOf(':');
        if (colon != a.lastIndexOf(':')) return null; // IPv6 syntax isn't supported by the existing gateway.
        String host = colon < 0 ? a : a.substring(0, colon);
        String port = colon < 0 ? "47620" : a.substring(colon + 1);
        if (!host.matches("(?i)[a-z0-9](?:[a-z0-9.-]{0,251}[a-z0-9])?")
                || host.contains("..") || !port.matches("[0-9]{1,5}")) return null;
        int n;
        try { n = Integer.parseInt(port); } catch (NumberFormatException e) { return null; }
        if (n < 1 || n > 65535) return null;
        return host.toLowerCase(java.util.Locale.US) + ":" + n;
    }

    java.util.List<String> privateServers() {
        java.util.LinkedHashSet<String> out = new java.util.LinkedHashSet<>();
        String raw = prefs().getString("privateServers", "");
        for (String entry : raw.split(",")) {
            String normalized = normalizePrivateServer(entry);
            if (normalized != null) out.add(normalized);
            if (out.size() == 32) break;
        }
        return new java.util.ArrayList<>(out);
    }

    /** Address editor uses in-game controls for separate hostname and port fields. */
    void beginAddressEntry(boolean relay) {
        addressIsRelay = relay;
        addressHost = "";
        addressPort = "47620";
        addressSaving = false;
        addressMenu = true;
        invalidate();
    }

    void askPrivateServer() {
        beginAddressEntry(false);
    }

    java.util.List<RelayDirectory.Entry> relayRows() {
        java.util.LinkedHashMap<String, RelayDirectory.Entry> rows = new java.util.LinkedHashMap<>();
        for (RelayDirectory.Entry entry : publicRelayDirectory) rows.put(entry.address, entry);
        for (String address : browseRelays()) {
            if (!rows.containsKey(address))
                rows.put(address, new RelayDirectory.Entry("Saved relay", address, ""));
        }
        return new java.util.ArrayList<>(rows.values());
    }

    void fetchPublicRelays() {
        if (directoryLoading) return;
        directoryLoading = true;
        directoryStatus = "Checking public relays...";
        Net.thread("solar-relay-directory", () -> {
            try {
                java.util.List<RelayDirectory.Entry> result = RelayDirectory.fetch();
                post(() -> {
                    directoryLoading = false;
                    publicRelayDirectory.clear();
                    publicRelayDirectory.addAll(result);
                    relayPage = 0;
                    directoryStatus = result.isEmpty() ? "No public relays are online" :
                            result.size() + " public relays online";
                    invalidate();
                });
            } catch (Exception e) {
                post(() -> {
                    directoryLoading = false;
                    directoryStatus = "Directory unavailable; saved relays still available";
                    invalidate();
                });
            }
        });
    }

    void toggleRelay(String endpoint) {
        String normalized = normalizePrivateServer(endpoint);
        if (normalized == null) return;
        boolean subscribed = browseRelays().contains(normalized);
        java.util.LinkedHashSet<String> extras = new java.util.LinkedHashSet<>();
        java.util.LinkedHashSet<String> disabled = new java.util.LinkedHashSet<>();
        for (String entry : prefs().getString("browseRelays", "").split("[,\\s]+")) {
            String n = normalizePrivateServer(entry);
            if (n != null) extras.add(n);
        }
        for (String entry : prefs().getString("browseRelaysDisabled", "").split(",")) {
            String n = normalizePrivateServer(entry);
            if (n != null) disabled.add(n);
        }
        if (subscribed) {
            extras.remove(normalized);
            disabled.add(normalized);
        } else {
            disabled.remove(normalized);
            extras.add(normalized);
        }
        prefs().edit().putString("browseRelays", String.join(",", extras))
                .putString("browseRelaysDisabled", String.join(",", disabled)).apply();
        toast(subscribed ? "Removed relay: " + normalized : "Added relay: " + normalized);
        invalidate();
    }

    void saveAddressEntry() {
        if (addressSaving) return;
        String endpoint = normalizePrivateServer(addressHost + ":" + addressPort);
        if (endpoint == null) {
            toast("Enter a valid IP/hostname and a port between 1 and 65535");
            return;
        }
        if (addressIsRelay && browseRelays().contains(endpoint)) {
            toast("Relay already added: " + endpoint);
            addressMenu = false;
            return;
        }
        if (!addressIsRelay && privateServers().contains(endpoint)) {
            toast("Private server already saved: " + endpoint);
            addressMenu = false;
            return;
        }
        final boolean relay = addressIsRelay;
        addressSaving = true;
        toast("Connecting to " + endpoint + "...");
        Net.thread("verify-private-endpoint", () -> {
            boolean valid = relay ? Net.probeRelay(endpoint, 4000) :
                    Net.probePrivateServer(endpoint, 4000);
            post(() -> {
                addressSaving = false;
                if (!valid) {
                    toast((relay ? "Relay" : "Dedicated server") +
                            " is unreachable or failed the SolarSim handshake");
                    invalidate();
                    return;
                }
                if (relay) {
                    if (!browseRelays().contains(endpoint)) toggleRelay(endpoint);
                } else {
                    java.util.List<String> saved = privateServers();
                    if (saved.size() >= 32) {
                        toast("Private server list is full (32 entries)");
                        return;
                    }
                    saved.add(endpoint);
                    prefs().edit().putString("privateServers", String.join(",", saved)).apply();
                    toast("Saved private server: " + endpoint);
                }
                addressMenu = false;
                if (!relay && serverMenu) findServers();
                invalidate();
            });
        });
    }

    void askBrowseRelays() {
        relayMenu = true;
        relayPage = 0;
        fetchPublicRelays();
        invalidate();
    }

    void askHostPassword() {
        if (this.host == null) return;
        this.host.editText("Password friends must type to join (leave empty for none)", hostPassword(), new TextCallback() {
            public void done(String str) {
                String pw = Net.clean(str.trim());
                if (pw.length() > 40) pw = pw.substring(0, 40);
                prefs().edit().putString("coopPassword", pw).apply();
                toast(pw.length() == 0 ? "No password · anyone with the code can join" : "Password set for games you host");
            }
        });
    }

    /**
     * A host whose SimView has no window (the XR builds) sets this: post() then runs through it. A detached View's own
     * post() waits for a window that never comes, so network replies (joining a co-op room...) would never land.
     */
    java.util.concurrent.Executor poster;

    @Override
    public boolean post(Runnable action) {
        java.util.concurrent.Executor p = this.poster;
        if (p == null) return super.post(action);
        p.execute(action);
        return true;
    }

    void joinRelay(final String code) {
        if (Net.relayAddr == null || Net.relayAddr.trim().length() == 0) {
            toast("Set the relay server first (Multi-player > Relay server), the same one the host uses");
            return;
        }
        joinRelayAt(Net.relayAddr, code, "", null);
    }

    /** joins a room on a given relay (one from the Servers list), with a password if the game has one */
    void joinRelayAt(final String relay, final String code, final String password, final String gameName) {
        leaveCoop();
        this.coopPassword = password == null ? "" : password;
        final String identity = vsIdentity();
        final int species = vsSpecies();
        final String displayName = multiplayerName();
        final String accountToken = host == null ? null : host.nagAccessToken();
        toast("Joining " + (gameName != null ? gameName : "the game") + "...");
        netLock(true);
        Net.thread("net-join", new Runnable() {
            public void run() {
                try {
                    final Net n = Net.joinRelay(relay, code, displayName,
                            password == null ? "" : password, identity, species, accountToken,
                            "", allowVsNearbySpawns());
                    n.hostName = "the host";
                    if (gameName != null) n.gameName = gameName;
                    post(new Runnable() {
                        public void run() {
                            SimView.this.coop = new Coop(SimView.this, n);
                        }
                    });
                } catch (final java.io.IOException e) {
                    post(new Runnable() {
                        public void run() {
                            netLock(false);
                            toast(e.getMessage() != null ? e.getMessage() : "Couldn't reach the relay server");
                        }
                    });
                }
            }
        });
    }

    void joinCode(final String code) {
        if (this.searching) return;
        leaveCoop();
        this.searching = true;
        netLock(true);
        toast("Looking for that game on this Wi-Fi...");
        Net.thread("net-find", new Runnable() {
            public void run() {
                final java.util.List<Net.Found> got = Net.find(code, 5000);
                post(new Runnable() {
                    public void run() {
                        SimView.this.searching = false;
                        if (got.isEmpty()) {
                            netLock(false);
                            toast("No game with that code found. Both phones need to be on the same Wi-Fi");
                        } else {
                            joinFound(got.get(0));
                        }
                    }
                });
            }
        });
    }

    void findServers() {
        if (this.searching) return;
        this.searching = true;
        netLock(true);
        this.servers = new java.util.ArrayList<>();
        this.serverPage = 0;
        final java.util.List<String> relays = browseRelays();
        final java.util.List<String> privateAddresses = privateServers();
        Net.thread("net-list", new Runnable() {
            public void run() {
                final java.util.List<java.util.List<Net.Found>> parts = java.util.Collections.synchronizedList(new java.util.ArrayList<java.util.List<Net.Found>>());
                java.util.ArrayList<Thread> ts = new java.util.ArrayList<>();
                ts.add(Net.thread("net-list-wifi", new Runnable() {
                    public void run() {
                        parts.add(Net.find("*", 2500));
                    }
                }));
                for (final String r : privateAddresses) {
                    if (relays.contains(r)) continue;
                    ts.add(Net.thread("net-list-private-server", () -> parts.add(Net.listPrivateServer(r, 4000))));
                }
                for (final String r : relays) {
                    ts.add(Net.thread("net-list-relay", new Runnable() {
                        public void run() {
                            parts.add(Net.listRelay(r, 4000));
                        }
                    }));
                }
                for (Thread t : ts) {
                    try {
                        t.join(6000);
                    } catch (InterruptedException e) {
                        break;
                    }
                }
                final java.util.List<Net.Found> got = mergeServers(parts);
                post(new Runnable() {
                    public void run() {
                        SimView.this.searching = false;
                        SimView.this.servers = got;
                        if (got.isEmpty()) toast("No games found on this Wi-Fi or the relay servers right now");
                        invalidate();
                    }
                });
            }
        });
    }

    /** one list: dedicated servers first, then games on this Wi-Fi, then the rest; one row per game */
    static java.util.List<Net.Found> mergeServers(java.util.List<java.util.List<Net.Found>> parts) {
        java.util.LinkedHashMap<String, Net.Found> m = new java.util.LinkedHashMap<>();
        synchronized (parts) {
            for (java.util.List<Net.Found> l : parts) {
                for (Net.Found g : l) {
                    String key = g.relay != null ? "r:" + g.relay.toLowerCase(java.util.Locale.US) + "/" + g.relayCode : "w:" + g.addr + ":" + g.port;
                    if (!m.containsKey(key)) m.put(key, g);
                }
            }
        }
        java.util.ArrayList<Net.Found> out = new java.util.ArrayList<>(m.values());
        java.util.Collections.sort(out, new java.util.Comparator<Net.Found>() {
            public int compare(Net.Found a, Net.Found b) {
                return Integer.compare(rank(a), rank(b));
            }

            int rank(Net.Found g) {
                return g.proto != Net.PROTO ? 3 : g.dedicated ? 0 : g.relay == null ? 1 : 2;
            }
        });
        return out;
    }

    /** a game picked on the Servers screen */
    void joinListed(final Net.Found g) {
        if (g.relay == null) {
            joinFound(g);
            return;
        }
        if (g.proto != Net.PROTO) {
            toast(g.proto < Net.PROTO ? "That game runs an older version of SolarSimCiv" : "That game needs a newer version · update the app to join");
            return;
        }
        if (g.accountRequired && (host == null || host.nagAccessToken() == null)) {
            toast("Online Mode: sign into your Not a Glitch account to join this server");
            return;
        }
        if (g.players >= g.max) {
            toast("That game is full (" + g.max + " players at most)");
            return;
        }
        if (g.locked && this.host != null) {
            this.host.editText("Password for " + g.name, "", new TextCallback() {
                public void done(String str) {
                    joinRelayAt(g.relay, g.relayCode, str.trim(), g.name);
                }
            });
            return;
        }
        joinRelayAt(g.relay, g.relayCode, "", g.name);
    }

    String serverRowSub(Net.Found g) {
        if (g.direct) return "Private dedicated server · "+g.players+"/"+g.max+
            " players · "+g.pingMs+" ms · "+g.relay+" · direct IP";
        if (g.relay == null) return g.players + " player" + (g.players == 1 ? "" : "s") + " · this Wi-Fi · tap to join";
        final String region = g.regionCode == null || g.regionCode.isEmpty() ? "" : g.regionCode + " / ";
        final String latency = g.pingMs < 0 ? "" : g.pingMs + " ms / ";
        if (g.proto != Net.PROTO) return region + latency + "Needs update · " + g.relay;
        return region + latency + ("vs".equals(g.mode) ? "VS. · " : "Co-op · ") + (g.dedicated ? "Dedicated server · " : g.hostName.length() > 0 ? g.hostName + " · " : "") + g.players + "/" + g.max
                + (g.accountRequired ? " - NAG required" : " - guests allowed") + (g.locked ? " · password" : "") + (g.players >= g.max ? " · full" : "") + " · " + g.relay;
    }

    void joinFound(final Net.Found g) {
        final String identity = vsIdentity();
        final int species = vsSpecies();
        final String displayName = multiplayerName();
        final String accountToken = host == null ? null : host.nagAccessToken();
        if (g.accountRequired && (accountToken == null || accountToken.isBlank())) {
            toast("This server is Online Mode: sign into Not a Glitch before joining");
            return;
        }
        leaveCoop();
        toast("Joining " + g.name + "...");
        netLock(true);
        Net.thread("net-join", new Runnable() {
            public void run() {
                try {
                    final Net n = Net.join(g, displayName, identity, species, accountToken,
                            "", allowVsNearbySpawns());
                    if (g.hostName.equals("the host")) n.hostName = "the host";
                    post(new Runnable() {
                        public void run() {
                            SimView.this.coop = new Coop(SimView.this, n);
                        }
                    });
                } catch (final java.io.IOException e) {
                    post(new Runnable() {
                        public void run() {
                            netLock(false);
                            toast("Couldn't connect to " + g.name + ". Check you're on the same Wi-Fi");
                        }
                    });
                }
            }
        });
    }

    /** joiner: open the host's galaxy with the shared civilisation */
    boolean startingCoop;

    boolean startCoop(String welcome, String civText) {
        try {
            String[] parts = welcome.split("\n", 2);
            String[] g = parts[0].split("\t", -1);
            Civ c = Civ.load(civText);
            if (c == null) return false;
            if (this.coop != null) this.coop.takeMods(c);
            this.modsActed = false;
            c.deals = new java.util.ArrayList<>();
            saveGame(); // persist any owned solo galaxy before entering a remote session
            this.multiplayerGuest = true;
            this.currentSlot = -1;
            this.galaxy = worldLoad != null && worldLoad.joining && worldLoad.galaxy != null ? worldLoad.galaxy : joinedGalaxy(welcome);
            this.galTime = 0.0d;
            this.rogues.clear();
            this.laneSys = null;
            loadGalState(parts.length > 1 ? parts[1] : null);
            seedDice();
            if (this.coop != null) this.coop.applyPendingSaved();
            // A remote session does not allocate any local save slot.
            this.orbitRate = g.length > 7 ? validatedOrbitRate(Double.parseDouble(g[7])) : PHYS_MUL;
            this.lifeOnly = false;
            this.guide = new Guide();
            this.civ = c;
            civView.civ = c;
            civView.wonShown = c.won;
            civView.overlay = 0;
            int myId = this.coop != null ? this.coop.net.myId : 1;
            // Every dedicated-server seat needs its own craft suffix (not just four letters).
            c.craftTag = (this.coop != null && this.coop.net.remoteDedicated) || myId > 3 ? "p" + myId
                    : String.valueOf((char) ('a' + Math.max(1, Math.min(3, myId))));
            Galaxy.StarSys homeSys = c.homeSys >= 0 && c.homeSys < this.galaxy.systems.size() ? this.galaxy.systems.get(c.homeSys) : homeSystem();
            CivView.ensureHome(homeSys, c.homeBody, c.species, c.homeType);
            this.speedIdx = CIV_SPEED_DEFAULT;
            this.startingCoop = true;
            try {
                loadSystem(homeSys);
                if (this.coop != null) this.coop.applyPendingSys(homeSys.index);
            } finally {
                this.startingCoop = false;
            }
            this.screen = 0;
            this.follow = false;
            this.paused = false;
            this.worldLoad = null;
            this.newChoice = this.multiMenu = this.hostMenu = this.serverMenu = false;
            Body hb = civView.find(c.homeBody);
            if (hb != null) {
                this.selected = hb;
                this.follow = true;
                this.zoom = clamp((0.42d * Math.min(getWidth(), getHeight())) / Math.max(2.5d, civView.focusRadius(hb)), 0.02d, 300.0d);
            }
            saveGame();
            toast("Joined " + this.galaxy.name + (this.coop != null && this.coop.vsMode()
                    ? " · VS.: your species has independent resources and research"
                    : " · resources and research are shared"));
            return true;
        } catch (RuntimeException e) {
            return false;
        }
    }
    /** title screen is showing the Single-player / Multi-player choice after New Galaxy */
    boolean newChoice;
    boolean singleMenu;
    static final double WIND_A = 3.0d;
    int activeButton;
    int activeSlider;
    Body aimBody;
    boolean ambientWind;
    int[] bgStarCol;
    float[] bgStars;
    final ArrayList<Body> bodies;
    boolean bodyPanelShown;
    final ArrayList<String> bpDesc;
    float bpDescY;
    float bpHeadY;
    Lore.Info bpInfo;
    float bpInfoR;
    float bpResY;
    final ArrayList<String> bpStats;
    float bpStatsY;
    final Paint btnPaint;
    boolean cDirty;
    /** the galaxy-size slider's top: 300 notables last to 3000 stars at 10% each */
    static final int MAX_STARS = 2000;
    /** the size a new galaxy starts at; the benchmark plays its normal scenes at this size */
    static final int DEFAULT_STARS = 330;
    int cHab;
    int cLanes;
    /** index into Galaxy.HAZ_STEPS: the share of hazard stars */
    int cHaz;
    String cName;
    Galaxy cPreview;
    long cSeed;
    int cStars;
    int cType;
    double camX;
    double camY;
    final RectF cardRect;
    final Path clipPath;
    int createBack;
    int currentSlot;
    Galaxy.StarSys currentSystem;
    final Paint dashPaint;
    int deleteArmed;
    long deleteArmedAt;
    float downX;
    float downY;
    float baseDp;
    float dp;
    int uiScale = UI_SCALE_DEFAULT;
    final ArrayList<Fx> effects;
    boolean follow;
    int frame;
    final RectF freeRect;
    float gRotC;
    float gRotS;
    Galaxy.StarSys gSel;
    final RectF galCard;
    /** room the star card keeps above the star's name for its buttons */
    float galCardHead;
    double galTime;
    Galaxy galaxy;
    Body followTarget;
    Civ civ;
    final CivView civView = new CivView(this);

    boolean civActive() {
        return civ != null && galaxy != null && currentSystem != null && currentSystem.owner == galaxy;
    }
    boolean galaxyOpen;
    double gcx;
    double gcy;
    double gzoom;
    boolean helpOpen;
    final RectF holeOval;
    final ArrayList<Body> holes;
    Host host;
    final Icons icons;
    Galaxy.StarSys laneSys;
    float laneX;
    float laneY;
    int lastSteps;
    long lastTapTime;
    float lastX;
    float lastY;
    boolean lifeOnly;
    final float[] lineBuf;
    boolean listDragging;
    float listMax;
    final RectF listRect;
    float listScroll;
    final RectF menuContent;
    boolean menuDragging;
    int menuFirst;
    float menuMaxScroll;
    boolean menuOpen;
    /** Minecraft-like game menu is independent of the Powers inventory. */
    boolean gamePauseMenu;
    boolean gamePauseWasPaused;
    boolean gamePausePlayers;
    boolean gamePauseReturnFromOptions;
    int gamePausePressed = -1;
    int gamePauseRosterPage;
    /** whether the player lists show the server code; hidden again each time one is opened */
    boolean codeShown;
    float menuScroll;
    final RectF menuSheet;
    double minStep2;
    int mode;
    boolean modeFromPanel;
    boolean moved;
    float[] nebR;
    RadialGradient[] nebShader;
    float[] nebX;
    float[] nebY;
    double newMoonMass;
    double newPlanetMass;
    double newStarMass;
    int nextGroup;
    int pCount;
    int pCursor;
    final Paint paint;
    int panFrames;
    Body panSel;
    final RectF panelRect;
    boolean paused;
    /** a clock (ms) and frame count that run only while the game does: shuttles, ship exhausts and skirmishes are
     *  timed by them, so pausing freezes them. Star glow, wormholes and selection rings keep the real frame count */
    long playMs = android.os.SystemClock.uptimeMillis();
    int playFrame;
    private long playReal = -1;
    final int[] pcol;
    /** a particle that glows blue instead of the usual hot orange (a Type Ia supernova's sparks) */
    final boolean[] pcool;
    /** set while spraying particles that should glow blue (see pcool) */
    boolean coolSpray;
    final ArrayList<Body> pending;
    Body placeHost;
    double placeOffX;
    double placeOffY;
    boolean placeOnBody;
    int planetChoice;
    final float[] plife;
    final float[] pmax;
    final float[] predict;
    int predictCount;
    int preset;
    final RectF previewRect;
    final float[] pvx;
    final float[] pvy;
    final float[] px;
    final float[] py;
    int quality;
    final ArrayList<Integer> recent;
    final ArrayList<Remnant> remnants;
    BodyRenderer renderer;
    final Random rnd;
    final ArrayList<Rogue> rogues;
    int[] route;
    Galaxy.StarSys routeFrom;
    Galaxy routeGalaxy;
    final Paint routePaint;
    Galaxy.StarSys routeTo;
    boolean running;
    final ScaleGestureDetector scaleDetector;
    boolean scaling;
    boolean sceneDirty;
    String sceneName;
    int screen;
    Body selected;
    final ArrayList<Shock> shocks;
    boolean showLabels;
    double simTime;
    /** how far the worlds have turned: runs with the game clock (stops when paused), capped so fast-forward doesn't blur them */
    double spinClock;
    final ArrayList<SlotInfo> slots;
    boolean spawnAim;
    Body spawnHost;
    double spawnX;
    double spawnY;
    int speedIdx;
    int starChoice;
    final ArrayList<Body> stars;
    Body statBody;
    String[] statCache;
    int statFrame;
    final Paint text;
    Galaxy titleGalaxy;
    TitleGalaxy titleArt;
    final Path tmpPath;
    final RectF tmpRect;
    final ArrayList<String> toastText;
    final ArrayList<Long> toastTime;
    float topBarH;
    LinearGradient topGrad;
    float topGradH;
    double trailClock;
    /** sim time between trail samples */
    static final double TRAIL_DT = 0.3d;
    final Paint trailPaint;
    boolean trails;
    final ArrayList<Btn> ui;
    boolean uiHidden;
    int uiN;
    float viewOffX;
    float viewOffY;
    RadialGradient vignette;
    RadialGradient discGlow, discCore;

    void discLayer(Canvas canvas, RadialGradient g, float x, float y, float r, float w, float h) {
        if (r <= 0 || x + r < 0 || y + r < 0 || x - r > w || y - r > h) return;
        this.discM.setScale(r, r);
        this.discM.postTranslate(x, y);
        g.setLocalMatrix(this.discM);
        this.paint.setShader(g);
        if (x - r <= 0 && y - r <= 0 && x + r >= w && y + r >= h) canvas.drawRect(0.0f, 0.0f, w, h, this.paint); // covers the screen
        else canvas.drawCircle(x, y, r, this.paint);
        this.paint.setShader(null);
    }


    final android.graphics.Matrix discM = new android.graphics.Matrix();

    void drawVignette(Canvas canvas, float w, float h) {
        this.paint.setShader(this.vignette);
        float cx = this.vigW / 2.0f, cy = this.vigH / 2.0f, clear = (float) Math.hypot(this.vigW, this.vigH) * 0.6f * 0.6f - 1;
        if (this.vigW != (int) w || this.vigH != (int) h || clear <= 0) {
            canvas.drawRect(0.0f, 0.0f, w, h, this.paint);
        } else if (clear * clear >= cx * cx + cy * cy) {
            // nothing on screen is far enough out to darken
        } else if (clear > cx) { // upright: bands at the top and bottom
            float half = (float) Math.sqrt(clear * clear - cx * cx);
            canvas.drawRect(0.0f, 0.0f, w, cy - half, this.paint);
            canvas.drawRect(0.0f, cy + half, w, h, this.paint);
        } else if (clear > cy) { // sideways: bands at the left and right
            float half = (float) Math.sqrt(clear * clear - cy * cy);
            canvas.drawRect(0.0f, 0.0f, cx - half, h, this.paint);
            canvas.drawRect(cx + half, 0.0f, w, h, this.paint);
        } else {
            canvas.drawRect(0.0f, 0.0f, w, h, this.paint);
        }
        this.paint.setShader(null);
    }


    /** the size the vignette was made for: it is clear inside 0.6 of its radius, so only the bands outside that are drawn */
    int vigW, vigH;
    boolean wellActive;
    double wellMass;
    double wellX;
    double wellY;
    Body windStar;
    long wipeArmed;
    double zoom;
    static final double G = 1.0d;
    static final double[] SPEEDS = {0.01d, 0.02d, 0.05d, 0.1d, 0.25d, 0.5d, G, 2.0d, 4.0d, 8.0d, 16.0d};
    /** galaxy (civilisation) game: days per second */
    static final double[] CIV_SPEEDS = {0.25d, 0.5d, 0.75d, 1.0d, 1.5d, 2.0d, 4.0d};
    static final int CIV_SPEED_DEFAULT = 3;

    double[] speeds() {
        return civActive() ? CIV_SPEEDS : SPEEDS;
    }

    /** current speed in days per second (the index is clamped to the active table) */
    double speed() {
        double[] t = speeds();
        return t[Math.max(0, Math.min(t.length - 1, this.speedIdx))];
    }
    static final String[] PRESETS = {"Solar System", "Binary Stars", "Protoplanetary Disk", "Lone Star", "Unique System"};
    /** the sandbox's unique-system preset: which of the hand-designed systems is loaded, and its data */
    int uniquePreset = -1;
    Galaxy.StarSys presetSys;
    static final String[] MODE_NAMES = {"None", "Fling", "Planet", "Moon", "Star", "Comets", "Grav Well", "Shockwave", "Detonate", "Stabilize", "Supernova", "Nova", "Solar Wind"};
    static final int U_GAL_TRAVEL = 28;
    static final int U_GAL_CLOSE = 29;
    static final int U_GEN_OPEN = 30;
    static final int[] MODE_ICONS = {0, 1, 2, 3, 4, 5, 6, 7, 8, 9, U_GAL_TRAVEL, U_GAL_CLOSE, U_GEN_OPEN};
    static final String[] MODE_DESC = {"Just watch and inspect", "Slingshot any body", "Place a planet in orbit", "Give a planet a moon", "Place a star or black hole", "Launch a comet swarm", "Pull everything to your finger", "Blast things outward", "Blow a planet apart", "Make an orbit perfectly circular", "Make a star explode", "A star flares and puffs off gas", "Hold to blow light things away"};
    static final String[] MODE_HINTS = {"Just watch: drag to pan, pinch to zoom, tap a body for info", "Press a body, drag back like a slingshot, release to fling", "Hold and slide to where it should orbit, then let go. Start on a body (or select one) to orbit it", "Hold and slide out from a planet, then let go: the moon orbits at that distance", "Hold and slide to where it should orbit, then let go. Start on a body (or select one) to orbit it", "Drag back and release to launch a swarm of comets", "Hold and drag: everything is pulled toward your finger", "Tap to blast everything nearby outward", "Tap a planet to blow it apart", "Tap a body to put it on a perfect circular orbit", "Tap a star: it explodes, blasts its neighbours and leaves a remnant", "Tap a star: it flares up and throws off a shell of gas", "Hold near a star: its wind blows dust, comets and small moons away"};
    static final String[] STAR_CHOICES = {"Red dwarf", "Orange dwarf", "Sun-like star", "Blue giant", "White dwarf", "Neutron star", "Black hole"};
    static final double[] STAR_MASS = {2500.0d, 7000.0d, 20000.0d, 45000.0d, 12000.0d, 25000.0d, 65000.0d};
    static final double[] STAR_MIN = {500.0d, 3500.0d, 9000.0d, 40000.0d, 2000.0d, 5000.0d, 60000.0d};
    static final double[] STAR_MAX = {3499.0d, 8999.0d, 39999.0d, 59999.0d, 27999.0d, 59999.0d, 300000.0d};
    static final double[] PLANET_MASS = {G, 2.0d, 5.0d, 6.0d, 5.0d, 1.5d, 2.0d, 5.0d, 60.0d, 12.0d};
    static final String[] SYL = {"ka", "ze", "lo", "ri", "tha", "mun", "vor", "el", "is", "dra", "no", "qua", "sil", "ter", "bo", "xa", "ny", "or", "phe", "gan", "lu", "ve", "ast", "rin"};
    static final String[] ACT_NAMES = {"Follow", "Fling", "Add moon", "Add planet", "Add star", "Stabilize", "Grow", "Shrink", "Detonate", "Nova", "Supernova", "Solar wind", "Feed"};
    static final int U_GAL_LIFE = 26;
    static final int U_GAL_RANDOM = 27;
    static final int[] ACT_ICONS = {14, 1, 3, 2, 4, 9, U_GAL_LIFE, U_GAL_RANDOM, 8, U_GAL_CLOSE, U_GAL_TRAVEL, U_GEN_OPEN, 6};
    static final int[] ACT_MODE = {-1, 1, 3, 2, 4, -1, -1, -1, -1, -1, -1, 12, -1};
    static final String[][] CATEGORY_NAMES = {new String[]{"Observe"}, new String[]{"Create"}, new String[]{"Move"}, new String[]{"Destroy"}, new String[]{"Star Powers"}};
    static final int[][] CATEGORIES = {new int[]{0}, new int[]{2, 3, 4, 5}, new int[]{1, 9, 6}, new int[]{7, 8}, new int[]{10, 11, 12}};
    static final int[] CATEGORY_COLORS = {-6641464, 0xffff9817, -8585296, -30118, -12192};
    static final String[] QUALITY_NAMES = {"Fast", "Balanced", "Precise"};
    static final double[] QUALITY_BUDGET = {0.45d, G, 2.2d};
    static final float ANDROID_UI_SCALE = 0.65f;
    static final int UI_SCALE_DEFAULT = 1;
    static final String[] UI_SCALE_NAMES = {"Small", "Normal", "Large", "Extra Large"};
    static final String[] UI_SCALE_SUBS = {"compact", "default", "bigger UI", "largest UI"};
    static final float[] UI_SCALE_FACTORS = {0.85f, 1.0f, 1.2f, 1.45f};

    public interface Host {
        void editText(String str, String str2, TextCallback textCallback);

        void editNumber(String str, String str2, TextCallback textCallback);

        /** The chat's input line: {@code hint} greys the empty field, and the text starts as
         *  {@code start} with the cursor after it ("/" to type a command). */
        default void chatLine(String title, String hint, String start, TextCallback textCallback) {
            editText(title, start, textCallback);
        }

        /** Pixels to keep clear at each edge (display cutouts, the home-gesture strip), or null. */
        default android.graphics.RectF safeInsets() { return null; }

        /** Platform implementations should mask credentials on screen. */
        default void editPassword(String prompt, TextCallback callback) { editText(prompt,"",callback); }

        void netLock(boolean on);

        void quit();

        /** Optional platform URL opener. Browsing never exposes OAuth tokens to the game. */
        default boolean openUrl(String url) { return false; }

        /** All social data is read-only until a provider has authenticated the user. */
        default java.util.List<SocialFriend> discordFriends() {
            return java.util.Collections.emptyList();
        }
        default String discordStatus() { return "Not connected on this platform"; }
        default boolean connectDiscord() { return false; }
        default boolean inviteDiscord(String userId) { return false; }
        default NagSocial.Snapshot nagSnapshot() {
            return NagSocial.Snapshot.signedOut("Not signed in");
        }
        default boolean nagLogin() { return false; }
        default void nagLogout() { }
        default void nagSearch(String username) { }
        default void nagAdd(String username) { }
        default void nagAcceptFriend(String id) { }
        default void nagInvite(String userId, String sessionId) { }
        default void nagAcceptInvite(String id) { }
        default void nagDeclineInvite(String id) { }
        default void nagDiscordShare(String sessionId) { }
        default java.util.List<SocialFriend> nagSearchResults() {
            return java.util.Collections.emptyList();
        }
        default boolean drawNagAvatar(Canvas canvas, RectF bounds) { return false; }
        default boolean drawSocialFriendAvatar(Canvas canvas, RectF bounds, SocialFriend friend) { return false; }
        /** Short-lived OAuth access token is read only at join time, never persisted with a galaxy. */
        default String nagAccessToken() { return null; }
    }

    public interface TextCallback {
        void done(String str);
    }

    static /* synthetic */ double access$1226(SimView simView, double d) {
        double d2 = simView.camX - d;
        simView.camX = d2;
        return d2;
    }

    static /* synthetic */ double access$1326(SimView simView, double d) {
        double d2 = simView.camY - d;
        simView.camY = d2;
        return d2;
    }

    static class Fx {
        float age;
        int color;
        boolean flash;
        float life;
        double maxR;
        double x;
        double y;

        private Fx() {
        }
    }

    static final class Btn {
        int icon;
        int id;
        String label;
        boolean off;
        boolean on;
        final RectF r;
        int style;
        String sub;
        float val;

        private Btn() {
            this.r = new RectF();
        }
    }

    public SimView(Context context) {
        super(context);
        this.minStep2 = 4.0E-4d;
        this.lastSteps = 0;
        this.bodies = new ArrayList<>();
        this.pending = new ArrayList<>();
        this.rnd = new Random();
        this.paused = false;
        this.running = true;
        this.speedIdx = 6;
        this.simTime = 0.0d;
        this.frame = 0;
        this.nextGroup = 1;
        this.px = new float[MAX_PARTICLES];
        this.py = new float[MAX_PARTICLES];
        this.pvx = new float[MAX_PARTICLES];
        this.pvy = new float[MAX_PARTICLES];
        this.plife = new float[MAX_PARTICLES];
        this.pmax = new float[MAX_PARTICLES];
        this.pcol = new int[MAX_PARTICLES];
        this.pcool = new boolean[MAX_PARTICLES];
        this.pCount = 0;
        this.pCursor = 0;
        this.effects = new ArrayList<>();
        this.camX = 0.0d;
        this.camY = 0.0d;
        this.zoom = G;
        this.follow = false;
        this.trails = true;
        this.preset = 0;
        this.mode = 0;
        this.newPlanetMass = 6.0d;
        this.newMoonMass = 0.05d;
        this.newStarMass = 20000.0d;
        this.planetChoice = 0;
        this.starChoice = 2;
        this.selected = null;
        this.scaling = false;
        this.moved = false;
        this.activeButton = -1;
        this.lastTapTime = 0L;
        this.aimBody = null;
        this.spawnAim = false;
        this.spawnHost = null;
        this.placeHost = null;
        this.placeOnBody = false;
        this.predict = new float[U_PRESET];
        this.predictCount = 0;
        this.wellActive = false;
        this.paint = new Paint(1);
        this.text = new Paint(1);
        this.btnPaint = new Paint(1);
        this.trailPaint = new Paint(1);
        this.dashPaint = new Paint(1);
        this.tmpRect = new RectF();
        this.clipPath = new Path();
        this.stars = new ArrayList<>();
        this.trailClock = 0.0d;
        this.lineBuf = new float[720];
        this.icons = new Icons();
        this.ui = new ArrayList<>();
        this.uiN = 0;
        this.panelRect = new RectF();
        this.cardRect = new RectF();
        this.uiHidden = false;
        this.helpOpen = false;
        this.topGradH = -1.0f;
        this.toastText = new ArrayList<>();
        this.toastTime = new ArrayList<>();
        this.holes = new ArrayList<>();
        this.modeFromPanel = false;
        this.bodyPanelShown = false;
        this.freeRect = new RectF();
        this.bpDesc = new ArrayList<>();
        this.bpStats = new ArrayList<>();
        this.statFrame = -1000;
        this.shocks = new ArrayList<>();
        this.remnants = new ArrayList<>();
        this.windStar = null;
        this.recent = new ArrayList<>();
        this.menuOpen = false;
        this.menuScroll = 0.0f;
        this.menuMaxScroll = 0.0f;
        this.menuSheet = new RectF();
        this.menuContent = new RectF();
        this.menuDragging = false;
        this.menuFirst = 0;
        this.route = new int[0];
        this.routePaint = new Paint(1);
        this.galaxyOpen = false;
        this.lifeOnly = false;
        this.gcx = 0.0d;
        this.gcy = 0.0d;
        this.gzoom = 0.0d;
        this.gSel = null;
        this.currentSystem = null;
        this.sceneName = PRESETS[0];
        this.galCard = new RectF();
        this.galCardHead = 0;
        this.holeOval = new RectF();
        this.tmpPath = new Path();
        this.screen = 1;
        this.createBack = 1;
        this.cType = 0;
        this.cStars = DEFAULT_STARS;
        this.cHab = U_GEN_SHAPE_NEXT;
        this.cLanes = 1;
        this.cHaz = 3; // 30%
        this.cSeed = 1L;
        this.cDirty = true;
        this.activeSlider = -1;
        this.previewRect = new RectF();
        this.listRect = new RectF();
        this.showLabels = true;
        this.ambientWind = true;
        this.quality = 1;
        this.wipeArmed = 0L;
        this.deleteArmedAt = 0L;
        this.deleteArmed = -1;
        this.slots = new ArrayList<>();
        this.currentSlot = -1;
        this.listScroll = 0.0f;
        this.listMax = 0.0f;
        this.listDragging = false;
        this.galTime = 0.0d;
        this.gRotC = 1.0f;
        this.gRotS = 0.0f;
        this.rogues = new ArrayList<>();
        this.baseDp = Math.max(0.55f, context.getResources().getDisplayMetrics().density * ANDROID_UI_SCALE);
        this.dp = this.baseDp;
        this.text.setColor(-1);
        // Website SST Typewriter, with a fallback for platforms missing the bundled font.
        this.text.setTypeface(SolarSimTheme.font(context));
        this.text.setSubpixelText(true);
        this.text.setLinearText(true);
        this.trailPaint.setStyle(Paint.Style.STROKE);
        this.dashPaint.setStyle(Paint.Style.STROKE);
        applyUiScale();
        Sfx.init(getContext());
        loadOptions();
        for (int i : new int[]{2, 4, 1, 10, 5, 11}) {
            this.recent.add(Integer.valueOf(i));
        }
        this.scaleDetector = new ScaleGestureDetector(context, new ScaleGestureDetector.SimpleOnScaleGestureListener() { // from class: com.solarsim.SimView.1
            float fx;
            float fy;

            @Override // android.view.ScaleGestureDetector.SimpleOnScaleGestureListener, android.view.ScaleGestureDetector.OnScaleGestureListener
            public boolean onScaleBegin(ScaleGestureDetector scaleGestureDetector) {
                SimView.this.scaling = true;
                SimView.this.cancelAim();
                SimView.this.wellActive = false;
                this.fx = scaleGestureDetector.getFocusX();
                this.fy = scaleGestureDetector.getFocusY();
                return true;
            }

            @Override // android.view.ScaleGestureDetector.SimpleOnScaleGestureListener, android.view.ScaleGestureDetector.OnScaleGestureListener
            public boolean onScale(ScaleGestureDetector scaleGestureDetector) {
                if (SimView.this.galaxyOpen) {
                    double focusX = ((((double) scaleGestureDetector.getFocusX()) - (((double) SimView.this.getWidth()) / 2.0d)) / SimView.this.gzoom) + SimView.this.gcx;
                    double focusY = ((((double) scaleGestureDetector.getFocusY()) - (((double) SimView.this.getHeight()) / 2.0d)) / SimView.this.gzoom) + SimView.this.gcy;
                    SimView.this.gzoom = SimView.clamp(SimView.this.gzoom * ((double) scaleGestureDetector.getScaleFactor()), (0.1d * ((double) SimView.this.dp)) / (SimView.this.galaxy != null ? SimView.this.galaxy.scale : 1.0d), 12.0f * SimView.this.dp);
                    SimView.this.gcx = (focusX - ((((double) scaleGestureDetector.getFocusX()) - (((double) SimView.this.getWidth()) / 2.0d)) / SimView.this.gzoom)) - (((double) (scaleGestureDetector.getFocusX() - this.fx)) / SimView.this.gzoom);
                    SimView.this.gcy = (focusY - ((((double) scaleGestureDetector.getFocusY()) - (((double) SimView.this.getHeight()) / 2.0d)) / SimView.this.gzoom)) - (((double) (scaleGestureDetector.getFocusY() - this.fy)) / SimView.this.gzoom);
                    this.fx = scaleGestureDetector.getFocusX();
                    this.fy = scaleGestureDetector.getFocusY();
                } else {
                    double dSxToWorld = SimView.this.sxToWorld(scaleGestureDetector.getFocusX());
                    double dSyToWorld = SimView.this.syToWorld(scaleGestureDetector.getFocusY());
                    // Clamp synthetic emulator pinches so a single noisy
                    // Ctrl+wheel event cannot jerk the camera across the map.
                    double factor = SimView.clamp(scaleGestureDetector.getScaleFactor(), 0.80d, 1.25d);
                    SimView.this.zoom = SimView.clamp(SimView.this.zoom * factor, 0.02d, 300.0d);
                    if (!SimView.this.follow) {
                        SimView.this.camX = dSxToWorld - ((((double) scaleGestureDetector.getFocusX()) - (((double) SimView.this.getWidth()) / 2.0d) - SimView.this.viewShiftX) / SimView.this.zoom);
                        SimView.this.camY = dSyToWorld - ((((double) scaleGestureDetector.getFocusY()) - (((double) SimView.this.getHeight()) / 2.0d)) / SimView.this.zoom);
                        SimView.access$1226(SimView.this, ((double) (scaleGestureDetector.getFocusX() - this.fx)) / SimView.this.zoom);
                        SimView.access$1326(SimView.this, ((double) (scaleGestureDetector.getFocusY() - this.fy)) / SimView.this.zoom);
                    }
                    this.fx = scaleGestureDetector.getFocusX();
                    this.fy = scaleGestureDetector.getFocusY();
                }
                return true;
            }
        });
        loadPreset(0);
    }

    public void setRunning(boolean z) {
        this.running = z;
        if (!z) {
            music.pauseNow();
            saveGame();
        }
        if (z) {
            postInvalidateOnAnimation();
        }
    }

    void loadPreset(int i) {
        storeCurrentSystem();
        clearScene();
        this.currentSystem = null;
        this.presetSys = null;
        this.sceneName = PRESETS[i];
        switch (i) {
            case 4: {
                // one of the hand-designed unique systems (a new one each time the button is pressed)
                if (this.uniquePreset < 0) this.uniquePreset = this.rnd.nextInt(Notables.count());
                int k = this.uniquePreset;
                Galaxy.StarSys st = new Galaxy.StarSys();
                st.name = Notables.NAMES[k];
                st.seed = k * 7919L + 11;
                st.index = -1;
                st.special = Galaxy.S_NOTABLE0 + k;
                Notables.build(st, k, new Random(st.seed));
                this.presetSys = st;
                this.sceneName = st.name;
                populateSystem(st);
                zeroMomentum();
                this.zoom = clamp((0.44d * Math.min(getWidth(), getHeight())) / Math.max(60.0d, st.outerOrbit()), 0.02d, 300.0d);
                toast(st.name + ": " + Notables.DESCS[k]);
                break;
            }
            case 0:
                solarSystem();
                this.zoom = 0.9d;
                break;
            case 1:
                binary();
                this.zoom = 0.8d;
                break;
            case 2:
                disk();
                this.zoom = 0.9d;
                break;
            default:
                this.bodies.add(new Body("Star", 0.0d, 0.0d, 0.0d, 0.0d, 20000.0d, -11654, true));
                this.zoom = G;
                break;
        }
    }

    void solarSystem() {
        Body body = new Body("Sun", 0.0d, 0.0d, 0.0d, 0.0d, 20000.0d, 0, true);
        this.bodies.add(body);
        orbiter(body, "Mercury", 75.0d, 0.3d, -6252400, false).type(0);
        orbiter(body, "Venus", 105.0d, 5.0d, -1521800, false).type(6);
        moon(orbiter(body, "Earth", 150.0d, 6.0d, -13671224, false).type(3), "Moon", 3.6d, 0.07d, -4672340, false).type(0);
        moon(orbiter(body, "Mars", 210.0d, 0.8d, -3647430, false).type(1), "Phobos", 1.3d, 0.002d, -7570324, false).type(0);
        Body bodyType = orbiter(body, "Jupiter", 330.0d, 60.0d, -2514842, false).type(7);
        moon(bodyType, "Io", 9.0d, 0.01d, -1519520, false).type(5);
        moon(bodyType, "Europa", 11.5d, 0.008d, -1515312, false).type(4);
        moon(bodyType, "Ganymede", 14.0d, 0.015d, -6516604, false).type(0);
        moon(bodyType, "Callisto", 17.0d, 0.012d, -9674664, false).type(0);
        Body bodyType2 = orbiter(body, "Saturn", 500.0d, 25.0d, -1848178, false).type(7);
        bodyType2.rings = true;
        moon(bodyType2, "Rhea", 9.0d, 0.005d, -2565928, false).type(4);
        moon(bodyType2, "Titan", 14.0d, 0.03d, -2580408, false).type(6);
        Body bodyType3 = orbiter(body, "Uranus", 700.0d, 8.0d, -7348768, false).type(8);
        bodyType3.rings = true;
        moon(bodyType3, "Titania", 6.0d, 0.003d, -3620680, false).type(4);
        moon(bodyType3, "Oberon", 9.0d, 0.003d, -5726056, false).type(0);
        moon(orbiter(body, "Neptune", 900.0d, 10.0d, -12952360, false).type(8), "Triton", 6.5d, 0.006d, -1517344, true).type(4);
        zeroMomentum();
    }

    void binary() {
        double d = 10000.0d + 6000.0d;
        double dSqrt = Math.sqrt((G * d) / 140.0d);
        this.bodies.add(new Body("Alpha", ((-140.0d) * 6000.0d) / d, 0.0d, 0.0d, ((-dSqrt) * 6000.0d) / d, 10000.0d, 0, true));
        this.bodies.add(new Body("Beta", (140.0d * 10000.0d) / d, 0.0d, 0.0d, (dSqrt * 10000.0d) / d, 6000.0d, 0, true));
        String[] strArr = {"Tatoo", "Eden", "Vesper", "Orin"};
        int[] iArr = {-2578328, -12607408, -7714256, -8398640};
        int[] iArr2 = {1, 10, 5, 8};
        double[] dArr = {340.0d, 440.0d, 590.0d, 770.0d};
        double[] dArr2 = {6.0d, 12.0d, 4.0d, 15.0d};
        int i = 0;
        while (true) {
            int i2 = i;
            if (i2 < dArr.length) {
                double dNextDouble = this.rnd.nextDouble() * 3.141592653589793d * 2.0d;
                double dSqrt2 = Math.sqrt((G * d) / dArr[i2]);
                Body bodyType = new Body(strArr[i2], dArr[i2] * Math.cos(dNextDouble), dArr[i2] * Math.sin(dNextDouble), (-dSqrt2) * Math.sin(dNextDouble), Math.cos(dNextDouble) * dSqrt2, dArr2[i2], iArr[i2], false).type(iArr2[i2]);
                this.bodies.add(bodyType);
                if (i2 == 1) {
                    moon(bodyType, strArr[i2] + " I", 4.0d, 0.03d, -3355444, false).type(0);
                    moon(bodyType, strArr[i2] + " II", 6.5d, 0.02d, -2561808, false).type(4);
                }
                if (i2 == 3) {
                    bodyType.rings = true;
                    moon(bodyType, strArr[i2] + " I", 6.0d, 0.04d, -2568000, false).type(4);
                }
                i = i2 + 1;
            } else {
                return;
            }
        }
    }

    void disk() {
        Body body = new Body("Protostar", 0.0d, 0.0d, 0.0d, 0.0d, 15000.0d, 0, true);
        this.bodies.add(body);
        int i = 0;
        while (true) {
            int i2 = i;
            if (i2 < 140) {
                double dPow = 90.0d + (Math.pow(this.rnd.nextDouble(), 0.8d) * 600.0d);
                double dNextDouble = this.rnd.nextDouble() * 3.141592653589793d * 2.0d;
                double dSqrt = Math.sqrt((G * body.m) / dPow) * (0.97d + (this.rnd.nextDouble() * 0.06d));
                double dNextDouble2 = 0.3d + (this.rnd.nextDouble() * WIND_A);
                int i3 = dPow > 330.0d ? 4 : 0;
                Body bodyType = new Body("Planetesimal", Math.cos(dNextDouble) * dPow, dPow * Math.sin(dNextDouble), (-dSqrt) * Math.sin(dNextDouble), Math.cos(dNextDouble) * dSqrt, dNextDouble2, planetColor(i3), false).type(i3);
                bodyType.debris = true;
                bodyType.accretes = true;
                bodyType.k = 1.6d;
                bodyType.updateRadius();
                this.bodies.add(bodyType);
                i = i2 + 1;
            } else {
                zeroMomentum();
                return;
            }
        }
    }

    static double circularSpeed(double d, double d2) {
        double d3 = (d2 * d2) + EPS2;
        return Math.sqrt((((G * d) * d2) * d2) / (d3 * Math.sqrt(d3)));
    }

    Body orbiter(Body body, String str, double d, double d2, int i, boolean z) {
        double dNextDouble = this.rnd.nextDouble() * 3.141592653589793d * 2.0d;
        double dCircularSpeed = circularSpeed(body.m + d2, d) * ((double) (z ? -1 : 1));
        Body body2 = new Body(str, body.x + (Math.cos(dNextDouble) * d), body.y + (Math.sin(dNextDouble) * d), body.vx - (Math.sin(dNextDouble) * dCircularSpeed), (Math.cos(dNextDouble) * dCircularSpeed) + body.vy, d2, i, false);
        this.bodies.add(body2);
        return body2;
    }

    Body moon(Body body, String str, double d, double d2, int i, boolean z) {
        Body bodyOrbiter = orbiter(body, str, d, d2, i, z);
        bodyOrbiter.moon = true;
        bodyOrbiter.updateRadius();
        return bodyOrbiter;
    }

    void zeroMomentum() {
        double d = 0.0d;
        double d2 = 0.0d;
        double d3 = 0.0d;
        for (Body body : this.bodies) {
            d3 += body.m * body.vx;
            d2 += body.m * body.vy;
            d = body.m + d;
        }
        for (Body body2 : this.bodies) {
            body2.vx -= d3 / d;
            body2.vy -= d2 / d;
        }
    }

    /* JADX WARN: Code duplicated, block: B:46:0x01d5  */
    void computeAccelerations() {
        double d;
        int size = this.bodies.size();
        this.minStep2 = 4.0E-4d;
        for (int i = 0; i < size; i++) {
            Body body = this.bodies.get(i);
            body.ax = 0.0d;
            body.ay = 0.0d;
        }
        for (int i2 = 0; i2 < size; i2++) {
            Body body2 = this.bodies.get(i2);
            if (body2.eater == null) {
                for (int i3 = i2 + 1; i3 < size; i3++) {
                    Body body3 = this.bodies.get(i3);
                    if (body3.eater == null && !Body.inert(body2, body3)) {
                        double d2 = body3.x - body2.x;
                        double d3 = body3.y - body2.y;
                        double d4 = (d2 * d2) + (d3 * d3) + EPS2;
                        double dSqrt = Math.sqrt(d4);
                        double d5 = d4 * dSqrt;
                        double d6 = G / d5;
                        double d7 = body3.m * d6;
                        double d8 = d6 * body2.m;
                        body2.ax += d2 * d7;
                        body2.ay = (d7 * d3) + body2.ay;
                        body3.ax -= d2 * d8;
                        body3.ay -= d3 * d8;
                        if (body2.group == 0 || body2.group != body3.group || Math.min(body2.age, body3.age) >= 1.5d) {
                            double d9 = (4.0E-4d * d5) / (G * (body2.m + body3.m));
                            double d10 = body3.vx - body2.vx;
                            double d11 = body3.vy - body2.vy;
                            double d12 = (d10 * d10) + (d11 * d11);
                            if (d12 > 1.0E-12d) {
                                double dMax = Math.max((dSqrt - body2.r) - body3.r, 0.5d * (body2.r + body3.r));
                                d = (dMax * (EPS2 * dMax)) / d12;
                                if (d >= d9) {
                                    d = d9;
                                }
                            } else {
                                d = d9;
                            }
                            if (d < this.minStep2) {
                                this.minStep2 = d;
                            }
                        }
                    }
                }
            }
        }
        if (this.windStar != null && this.windStar.alive) {
            Body body4 = this.windStar;
            for (int i4 = 0; i4 < size; i4++) {
                Body body5 = this.bodies.get(i4);
                if (body5 != body4 && !body5.star) {
                    double d13 = body5.x - body4.x;
                    double d14 = body5.y - body4.y;
                    double d15 = (body4.r * body4.r) + (d13 * d13) + (d14 * d14);
                    double dSqrt2 = Math.sqrt(d15);
                    double dWindAccel = windAccel(body4, body5.m, d15);
                    body5.ax += (d13 / dSqrt2) * dWindAccel;
                    body5.ay = (dWindAccel * (d14 / dSqrt2)) + body5.ay;
                }
            }
        }
        if (this.wellActive) {
            for (int i5 = 0; i5 < size; i5++) {
                Body body6 = this.bodies.get(i5);
                double d16 = this.wellX - body6.x;
                double d17 = this.wellY - body6.y;
                double d18 = (d16 * d16) + (d17 * d17) + 225.0d;
                double dSqrt3 = (G * this.wellMass) / (d18 * Math.sqrt(d18));
                body6.ax = (d16 * dSqrt3) + body6.ax;
                body6.ay += d17 * dSqrt3;
            }
        }
        if (this.civ != null && !this.civ.modState.fieldsNow.isEmpty()) SimFields.accelerate(this);
    }

    void step(double d) {
        int size = this.bodies.size();
        boolean analytic = civActive();
        for (int i = 0; i < size; i++) {
            Body body = this.bodies.get(i);
            // Locked spacecraft follow Kepler propagation exclusively, never a
            // competing N-body integration that will be snapped back next frame.
            if (analytic && civView.keplerRailed(body)) {
                body.age += d;
                continue;
            }
            body.vx += 0.5d * d * body.ax;
            body.vy += 0.5d * d * body.ay;
            body.x += body.vx * d;
            body.y += body.vy * d;
            body.age += d;
        }
        computeAccelerations();
        for (int i2 = 0; i2 < size; i2++) {
            Body body2 = this.bodies.get(i2);
            if (analytic && civView.keplerRailed(body2)) continue;
            body2.vx += 0.5d * d * body2.ax;
            body2.vy += 0.5d * d * body2.ay;
        }
        this.galTime += d;
        if (analytic) civView.propagateRailedBodies();
        handleCollisions();
        blackHoles(d);
        this.simTime += d;
    }

    void advance() {
        double d;
        if (this.paused) {
            d = 0.0d;
            if (this.coop != null) this.coop.resetFrameClock();
        } else {
            boolean slow = isAiming() || (this.coop != null && !this.coop.net.host && this.coop.started && this.coop.hostAiming);
            d = speed() * 0.16d * (slow ? AIM_SLOWMO : G);
            if (this.coop != null) {
                if (this.coop.net.host) d *= this.coop.frameScale();
                else if (this.coop.started) d *= this.coop.frameScale() * this.coop.pace; // keep up with the host's clock
            }
        }
        // civ mode: planets move slower than the calendar/economy
        double eco = d;
        this.spinClock += Math.min(eco, 0.32d);
        if (civActive()) d *= physMul();
        if (d > 0.0d) {
            int iMax = Math.max(1, this.bodies.size());
            int iMax2 = Math.max(8, ((int) (700000.0d * QUALITY_BUDGET[this.quality])) / (iMax * iMax));
            computeAccelerations();
            int i = 0;
            double d2 = d;
            while (d2 > 1.0E-12d) {
                int i2 = iMax2 - i;
                double dMax = Math.max(i2 <= 1 ? d2 : Math.max(Math.min(0.02d, Math.sqrt(this.minStep2)), d2 / ((double) i2)), DT_MIN);
                if (dMax >= 0.8d * d2) {
                    dMax = d2;
                }
                step(dMax);
                if (civActive()) {
                    civView.substep();
                    civView.tugStep(dMax);
                }
                // trails sample the path every TRAIL_DT of sim time inside the steps, so at any warp a trail spans the
                // same stretch of orbit: sampled once a frame, fast warps strung a comet's trail over many orbits
                this.trailClock += dMax;
                if (this.trailClock >= TRAIL_DT) {
                    this.trailClock = Math.min(this.trailClock - TRAIL_DT, TRAIL_DT);
                    for (int t = 0; t < this.bodies.size(); t++) this.bodies.get(t).recordTrail();
                }
                d2 -= dMax;
                i++;
            }
            if (this.coop != null) this.coop.smoothBodies();
            this.lastSteps = i;
            updateParticles(d);
            galaxyTick(d);
            if (civActive()) {
                if (Homeland.on(this.civ)) civView.clock(eco);
                else civView.tick(eco);
            }
            for (int size = this.bodies.size() - 1; size >= 0; size--) {
                Body body = this.bodies.get(size);
                if (Math.abs(body.x) > 1000000.0d || Math.abs(body.y) > 1000000.0d) {
                    removeBody(size);
                }
            }
        }
        for (Body body2 : this.bodies) {
            if (body2.feed > 0.0f) {
                body2.feed = Math.max(0.0f, body2.feed - (0.006f * (1.0f + body2.feed)));
            }
        }
        for (int size2 = this.effects.size() - 1; size2 >= 0; size2--) {
            Fx fx = this.effects.get(size2);
            fx.age += 0.016666668f;
            if (fx.age > fx.life) {
                this.effects.remove(size2);
            }
        }
    }

    void removeBody(int i) {
        Body bodyRemove = this.bodies.remove(i);
        bodyRemove.alive = false;
        if (this.selected == bodyRemove) {
            this.selected = null;
        }
        if (this.aimBody == bodyRemove) {
            cancelAim();
        }
    }

    Body heaviest() {
        Body body = null;
        for (Body body2 : this.bodies) {
            if (body != null && body2.m <= body.m) {
                body2 = body;
            }
            body = body2;
        }
        return body;
    }

    /* JADX WARN: Code duplicated, block: B:45:0x00c0  */
    void handleCollisions() {
        int size = this.bodies.size();
        boolean z = false;
        for (int i = 0; i < size; i++) {
            Body body = this.bodies.get(i);
            if (body.alive && body.eater == null) {
                int i2 = i + 1;
                boolean z2 = z;
                while (true) {
                    if (i2 >= size) {
                        z = z2;
                        break;
                    }
                    Body body2 = this.bodies.get(i2);
                    if (!body2.alive) {
                        z = z2;
                    } else if (body2.eater != null) {
                        z = z2;
                    } else if (body.craft != 0 || body2.craft != 0) {
                        z = z2;
                        if (body.craft == 0 || body2.craft == 0) {
                            Body cb = body.craft != 0 ? body : body2;
                            Body nb = cb == body ? body2 : body;
                            double cdx = cb.x - nb.x;
                            double cdy = cb.y - nb.y;
                            if ((cdx * cdx) + (cdy * cdy) < nb.r * nb.r && !civView.railed(cb)) {
                                civView.crash(cb, nb);
                                z = true;
                                if (!body.alive) {
                                    break;
                                }
                            }
                        }
                    } else if (Body.inert(body, body2)) {
                        z = z2;
                    } else {
                        double d = body2.x - body.x;
                        double d2 = body2.y - body.y;
                        double d3 = (body.r + body2.r) * 0.9d;
                        double d4 = (d * d) + (d2 * d2);
                        if (d4 >= d3 * d3) {
                            if (tidalCheck(body, body2, d4)) {
                                z = true;
                                if (!body.alive) {
                                    break;
                                }
                            } else {
                                z = z2;
                            }
                        } else if (body.group == 0 || body.group != body2.group || Math.min(body.age, body2.age) >= 1.5d
                                || (d * (body2.vx - body.vx)) + (d2 * (body2.vy - body.vy)) < 0.0d) { // fresh fragments may pass through only while flying apart; one falling back hits
                            collide(body, body2);
                            z = true;
                            if (!body.alive) {
                                break;
                            }
                        } else {
                            z = z2;
                        }
                    }
                    i2++;
                    z2 = z;
                }
            }
        }
        if (z || !this.pending.isEmpty()) {
            for (int size2 = this.bodies.size() - 1; size2 >= 0; size2--) {
                if (!this.bodies.get(size2).alive) {
                    this.bodies.remove(size2);
                }
            }
            this.bodies.addAll(this.pending);
            this.pending.clear();
            computeAccelerations();
        }
    }

    /** the open card's materials: real shares and tonnes (Materials) */
    ArrayList<Lore.Res> bpRes = new ArrayList<>();

    void collide(Body body, Body body2) {
        double d;
        double d2;
        double d3;
        double d4;
        double d5;
        double d6;
        double d7;
        if ((body.impactor != 0 || body2.impactor != 0) && civActive()) civView.impact(body.impactor != 0 ? body : body2, body.impactor != 0 ? body2 : body);
        Body body3 = body.m >= body2.m ? body : body2;
        Body body4 = body3 == body ? body2 : body;
        double d8 = body.m + body2.m;
        double d9 = ((body.x * body.m) + (body2.x * body2.m)) / d8;
        double d10 = ((body.y * body.m) + (body2.y * body2.m)) / d8;
        double d11 = ((body.vx * body.m) + (body2.vx * body2.m)) / d8;
        double d12 = ((body.vy * body.m) + (body2.vy * body2.m)) / d8;
        double d13 = body4.vx - body3.vx;
        double d14 = body4.vy - body3.vy;
        double dHypot = Math.hypot(d13, d14);
        double dSqrt = Math.sqrt((2.0d * d8) / (body.r + body2.r));
        double dMax = dHypot / Math.max(1.0E-6d, dSqrt);
        double d15 = body4.x - body3.x;
        double d16 = body4.y - body3.y;
        double dHypot2 = Math.hypot(d15, d16);
        if (dHypot2 < 1.0E-9d) {
            d = G;
            d2 = 0.0d;
        } else {
            d = d15 / dHypot2;
            d2 = d16 / dHypot2;
        }
        double d17 = body3.x + (body3.r * d);
        double d18 = body3.y + (body3.r * d2);
        boolean z = body3.star || body4.star;
        boolean z2 = !z && dMax > 1.3d && body4.m > body3.m * 0.002d && body4.m > 0.02d;
        double d19 = -((d13 * d) + (d14 * d2));
        double dAbs = dHypot > 1.0E-9d ? Math.abs((d13 * d2) - (d14 * d)) / dHypot : 0.0d;
        if (body3.blackHole) {
            swallow(body3, body4, d9, d10, d11, d12, d8, d, d2);
        } else if (body3.star && body4.star) {
            starMerger(body3, body4, d9, d10, d11, d12, d8);
        } else {
            if (!z && d19 > 0.0d && dAbs > 0.65d && dMax > 0.7d && body4.m > 0.01d) {
                hitAndRun(body3, body4, d, d2, d13, d14, dHypot, dMax);
                return;
            }
            if (civActive()) civView.worldsCollide(body3, body4, dHypot);
            if (!z2) {
                body3.x = d9;
                body3.y = d10;
                body3.vx = d11;
                body3.vy = d12;
                Materials.absorb(body3, body4); // the two worlds' matter mixes, by mass
                body3.m = d8;
                body3.updateRadius();
                body3.accreted();
                body4.alive = false;
                if (this.selected == body4) {
                    this.selected = body3;
                }
                if (this.aimBody == body4) {
                    cancelAim();
                }
                // a big glancing blow throws a disc of molten rock into orbit, which gathers into a moon (as Earth's did)
                if (!z && !body3.moon && body3.craft == 0 && dAbs > 0.3d && body4.m >= 0.08d * (d8 - body4.m) && d8 >= 0.5d && this.rnd.nextDouble() < 0.6d) {
                    startMoonDisc(body3, d8, (d15 * d14) - (d16 * d13) < 0.0d ? -1 : 1, body4.color);
                }
                double d20 = body3.x + (((body3.r * 1.15d) + 0.3d) * d);
                double d21 = (((body3.r * 1.15d) + 0.3d) * d2) + body3.y;
                spray(d20, d21, d11, d12, d, d2, dSqrt * 0.25d, dSqrt * (z ? 0.5d : 0.9d), (int) clamp(4.0d + (10.0d * dMax) + (Math.cbrt(body4.m) * 4.0d), 4.0d, z ? 60.0d : 40.0d), z ? -16288 : body4.color, 1.4d);
                addFx(d20, d21, Math.max(body3.r * 1.5d, body4.r * 4.0d), z ? -12160 : body4.color, 0.6f, true);
                return;
            }
            double dMin = Math.min(((body4.m > 0.1d * body3.m ? G : 0.3d) * clamp(0.05d * (dMax - 2.0d), 0.0d, 0.3d) * body3.m) + (body4.m * clamp(0.2d + (0.3d * (dMax - 1.3d)), 0.2d, G)), 0.6d * d8);
            double d22 = d8 - dMin;
            double d23 = dMin * 0.85d;
            double d24 = dMin - d23;
            int iClamp = (int) clamp(Math.round(WIND_A + (1.5d * dMax)), WIND_A, 10.0d);
            if (this.bodies.size() + this.pending.size() + iClamp > MAX_BODIES) {
                iClamp = 0;
                d3 = dMin;
                d4 = 0.0d;
            } else {
                d3 = d24;
                d4 = d23;
            }
            Materials.Comp mixed = Materials.mix(Materials.of(body3), body3.m, Materials.of(body4), body4.m); // shattered together: core and debris alike
            body3.comp = mixed;
            body3.m = d22;
            body3.x = d9;
            body3.y = d10;
            body3.updateRadius();
            body4.alive = false;
            if (this.selected == body4) {
                this.selected = body3;
            }
            if (this.aimBody == body4 || this.aimBody == body3) {
                cancelAim();
            }
            int i = this.nextGroup;
            this.nextGroup = i + 1;
            body3.group = i;
            body3.age = 0.0d;
            double dSqrt2 = Math.sqrt((2.0d * d22) / body3.r);
            double d25 = body3.x + (((body3.r * 1.2d) + 0.3d) * d);
            double d26 = body3.y + (((body3.r * 1.2d) + 0.3d) * d2);
            double d27 = dHypot > 1.0E-9d ? d13 / dHypot : d;
            double d28 = dHypot > 1.0E-9d ? d14 / dHypot : d2;
            ArrayList<Body> arrayList = new ArrayList();
            if (iClamp > 0) {
                double[] dArr = new double[iClamp];
                int i2 = 0;
                double d29 = 0.0d;
                while (i2 < iClamp) {
                    dArr[i2] = 0.05d + (this.rnd.nextDouble() * this.rnd.nextDouble());
                    double d30 = dArr[i2] + d29;
                    i2++;
                    d29 = d30;
                }
                int i3 = 0;
                d5 = d3;
                while (i3 < iClamp) {
                    double d31 = (dArr[i3] * d4) / d29;
                    if (d31 < 0.01d) {
                        d7 = d5 + d31;
                    } else {
                        double dNextGaussian = (0.8d * d) + (0.7d * d27) + (this.rnd.nextGaussian() * 0.6d);
                        double dNextGaussian2 = (this.rnd.nextGaussian() * 0.6d) + (0.8d * d2) + (0.7d * d28);
                        double dHypot3 = Math.hypot(dNextGaussian, dNextGaussian2);
                        if (dHypot3 < 1.0E-9d) {
                            dHypot3 = G;
                            dNextGaussian2 = d2;
                            dNextGaussian = d;
                        }
                        double d32 = dNextGaussian / dHypot3;
                        double d33 = dNextGaussian2 / dHypot3;
                        Body body5 = new Body("Debris", 0.0d, 0.0d, 0.0d, 0.0d, d31, vary(this.rnd.nextBoolean() ? body4.color : body3.color), false);
                        body5.x = body3.x + ((body3.r + (body5.r * 1.5d) + 0.5d) * d32);
                        body5.y = body3.y + ((body3.r + (body5.r * 1.5d) + 0.5d) * d33);
                        double dNextDouble = (0.6d + (this.rnd.nextDouble() * 1.1d)) * dSqrt2;
                        body5.vx = d32 * dNextDouble;
                        body5.vy = d33 * dNextDouble;
                        body5.debris = true;
                        body5.group = i;
                        Materials.inherit(body5, mixed);
                        arrayList.add(body5);
                        d7 = d5;
                    }
                    i3++;
                    d5 = d7;
                }
                double d34 = 0.0d;
                double d35 = 0.0d;
                double d36 = 0.0d;
                Iterator it = arrayList.iterator();
                while (true) {
                    d6 = d36;
                    if (!it.hasNext()) {
                        break;
                    }
                    Body body6 = (Body) it.next();
                    d34 += body6.m * body6.vx;
                    d35 += body6.m * body6.vy;
                    d36 = body6.m + d6;
                }
                if (d6 > 0.0d) {
                    d34 /= d6;
                    d35 /= d6;
                }
                for (Body body7 : arrayList) {
                    body7.vx += d11 - (0.7d * d34);
                    body7.vy += d12 - (0.7d * d35);
                }
            } else {
                d5 = d3;
            }
            double d37 = (d8 * d11) - (d5 * d11);
            double d38 = (d8 * d12) - (d5 * d12);
            Iterator it2 = arrayList.iterator();
            while (true) {
                double d39 = d38;
                if (!it2.hasNext()) {
                    body3.vx = d37 / d22;
                    body3.vy = d39 / d22;
                    this.pending.addAll(arrayList);
                    int iClamp2 = (int) clamp(40.0d + (ROT_YEARS * dMax), 40.0d, 180.0d);
                    spray(d25, d26, d11, d12, (0.7d * d) + (0.5d * d27), (0.7d * d2) + (0.5d * d28), dSqrt2 * 0.8d, dSqrt2 * 2.0d, iClamp2 / 2, body4.color, 2.5d);
                    spray(d25, d26, d11, d12, d, d2, dSqrt2 * 0.7d, dSqrt2 * 1.6d, iClamp2 / 2, body3.color, 2.5d);
                    spray(d25, d26, d11, d12, d, d2, dSqrt2 * 0.5d, dSqrt2 * 2.2d, iClamp2 / 4, -20400, 0.8d);
                    addFx(d25, d26, 10.0d + (body3.r * 6.0d), -8016, 0.9f, true);
                    addFx(d25, d26, (body3.r * 12.0d) + 30.0d, -24480, 1.2f, false);
                    return;
                }
                Body body8 = (Body) it2.next();
                d37 -= body8.m * body8.vx;
                d38 = d39 - (body8.vy * body8.m);
            }
        }
    }

    void hitAndRun(Body body, Body body2, double d, double d2, double d3, double d4, double d5, double d6) {
        double d7;
        double d8;
        double d9 = body.m + body2.m;
        double d10 = (body.m * body2.m) / d9;
        double d11 = -d2;
        double d12 = (d3 * d11) + (d4 * d);
        double d13 = (-((d3 * d) + (d4 * d2))) * 1.25d * d10;
        double d14 = d10 * (-0.15d) * d12;
        double d15 = (d13 * d) + (d14 * d11);
        double d16 = (d14 * d) + (d13 * d2);
        body2.vx += d15 / body2.m;
        body2.vy += d16 / body2.m;
        body.vx -= d15 / body.m;
        body.vy -= d16 / body.m;
        double dMax = Math.max(0.0d, ((body.r + body2.r) * 0.97d) - Math.hypot(body2.x - body.x, body2.y - body.y));
        body2.x += ((d * dMax) * body.m) / d9;
        body2.y += ((d2 * dMax) * body.m) / d9;
        body.x -= ((d * dMax) * body2.m) / d9;
        body.y -= ((dMax * d2) * body2.m) / d9;
        int i = this.nextGroup;
        this.nextGroup = i + 1;
        body.group = i;
        body2.group = i;
        body.age = 0.0d;
        body2.age = 0.0d;
        double dClamp = body2.m * clamp(0.08d + (AIM_SLOWMO * (d6 - 0.7d)), 0.05d, 0.4d);
        double dSignum = Math.signum(d12);
        double d17 = body.x + (body.r * d);
        double d18 = body.y + (body.r * d2);
        int iClamp = (int) clamp(2.0d + d6, 2.0d, 5.0d);
        int i2 = ((this.bodies.size() + this.pending.size()) + iClamp > MAX_BODIES || dClamp < 0.02d) ? 0 : iClamp;
        double d19 = i2 > 0 ? 0.8d * dClamp : 0.0d;
        double d20 = dClamp - d19;
        double d21 = body2.m * body2.vx;
        double d22 = body2.vy * body2.m;
        body2.m -= dClamp;
        double d23 = body2.vx;
        double d24 = body2.vy;
        int i3 = 0;
        while (true) {
            int i4 = i3;
            d7 = d22;
            d8 = d21;
            if (i4 >= i2) {
                break;
            }
            Body body3 = new Body("Debris", 0.0d, 0.0d, 0.0d, 0.0d, d19 / ((double) i2), vary(body2.color), false);
            double dNextDouble = (this.rnd.nextDouble() - 0.5d) * 0.8d;
            double d25 = (d11 * dSignum) + ((0.4d + dNextDouble) * d);
            double d26 = ((dNextDouble + 0.4d) * d2) + (d * dSignum);
            double dHypot = Math.hypot(d25, d26);
            double d27 = d25 / dHypot;
            double d28 = d26 / dHypot;
            body3.x = (((body3.r * 2.0d) + 0.3d + (((double) i4) * body3.r)) * d27) + d17;
            body3.y = (((body3.r * 2.0d) + 0.3d + (((double) i4) * body3.r)) * d28) + d18;
            double dNextDouble2 = (0.1d + (this.rnd.nextDouble() * 0.25d)) * d5;
            body3.vx = (d27 * dNextDouble2) + d23;
            body3.vy = (d28 * dNextDouble2) + d24;
            body3.debris = true;
            body3.group = i;
            Materials.inherit(body3, body2); // torn off the smaller world
            d21 = d8 - (body3.m * body3.vx);
            d22 = d7 - (body3.m * body3.vy);
            this.pending.add(body3);
            i3 = i4 + 1;
        }
        body2.vx = (d8 - (d20 * d23)) / body2.m;
        body2.vy = (d7 - (d20 * d24)) / body2.m;
        body2.updateRadius();
        if (body2.m < 0.005d) {
            body2.alive = false;
            if (this.selected == body2) {
                this.selected = body;
            }
        }
        if (this.aimBody == body2 || this.aimBody == body) {
            cancelAim();
        }
        int iClamp2 = (int) clamp(ROT_YEARS + (15.0d * d6), ROT_YEARS, 90.0d);
        spray(d17, d18, ((body.vx * body.m) + (body2.vx * body2.m)) / (body.m + body2.m), ((body.vy * body.m) + (body2.vy * body2.m)) / (body.m + body2.m), d11 * dSignum, d * dSignum, d5 * 0.2d, d5 * 0.7d, iClamp2, body2.color, 2.0d);
        spray(d17, d18, body.vx, body.vy, d, d2, d5 * 0.1d, d5 * 0.4d, iClamp2 / 3, -20400, 0.8d);
        addFx(d17, d18, Math.max(body2.r * 5.0d, body.r * 1.5d), -8016, 0.6f, true);
    }

    boolean tidalCheck(Body body, Body body2, double d) {
        double dCbrt;
        Body body3 = body.m >= body2.m ? body : body2;
        if (body3 != body) {
            body2 = body;
        }
        if (body2.star || body2.debris || body2.m < 0.05d || body3.m < 30.0d * body2.m) {
            return false;
        }
        if (body3.blackHole) {
            dCbrt = 8.0d * body3.r;
        } else {
            dCbrt = (body3.star ? 2.6d : 1.3d) * body3.r * ((Math.cbrt(body3.m) / body3.r) / (Math.cbrt(body2.m) / body2.physR()));
        }
        if (d >= dCbrt * dCbrt) {
            return false;
        }
        if (body3.blackHole && !body2.moon) {
            toast(body2.name + " was shredded by " + body3.name);
        }
        tidalDisrupt(body2, body3);
        return true;
    }

    void tidalDisrupt(Body body, Body body2) {
        double d = body.x - body2.x;
        double d2 = body.y - body2.y;
        double dHypot = Math.hypot(d, d2);
        double d3 = d / dHypot;
        double d4 = d2 / dHypot;
        double d5 = body.vx - body2.vx;
        double d6 = body.vy - body2.vy;
        double dHypot2 = Math.hypot(d5, d6);
        double d7 = dHypot2 > 1.0E-9d ? d5 / dHypot2 : -d4;
        double d8 = dHypot2 > 1.0E-9d ? d6 / dHypot2 : d3;
        int iClamp = (int) clamp(4.0d + (Math.cbrt(body.m) * 2.0d), 4.0d, 9.0d);
        int i = (this.bodies.size() + this.pending.size()) + iClamp > MAX_BODIES ? 0 : iClamp;
        double d9 = i > 0 ? (body.m * 0.9d) / ((double) i) : 0.0d;
        int i2 = this.nextGroup;
        this.nextGroup = i2 + 1;
        int i3 = 0;
        while (true) {
            int i4 = i3;
            if (i4 >= i) {
                break;
            }
            double d10 = (-1.0d) + ((2.0d * ((double) i4)) / ((double) (i - 1)));
            Body body3 = new Body("Shard", 0.0d, 0.0d, 0.0d, 0.0d, d9, vary(body.color), false);
            body3.x = body.x + (((0.8d * d3) + (1.2d * d7)) * d10 * body.r * 1.6d);
            body3.y = body.y + (((0.8d * d4) + (1.2d * d8)) * d10 * body.r * 1.6d);
            double dMax = Math.max(dHypot2, 0.5d) * AIM_SLOWMO * d10;
            body3.vx = body.vx + (((0.7d * d7) + (0.3d * d3)) * dMax);
            body3.vy = (dMax * ((0.7d * d8) + (0.3d * d4))) + body.vy;
            body3.debris = true;
            body3.group = i2;
            Materials.inherit(body3, body);
            this.pending.add(body3);
            i3 = i4 + 1;
        }
        body.alive = false;
        if (this.selected == body) {
            this.selected = null;
        }
        if (this.aimBody == body) {
            cancelAim();
        }
        spray(body.x, body.y, body.vx, body.vy, d7, d8, (0.05d * dHypot2) + 0.2d, (0.25d * dHypot2) + 0.5d, U_MENU_GAME, body.color, 2.5d);
        spray(body.x, body.y, body.vx, body.vy, -d7, -d8, 0.2d + (0.05d * dHypot2), 0.5d + (0.25d * dHypot2), U_MENU_GAME, body.color, 2.5d);
        addFx(body.x, body.y, 4.0d + (body.r * 6.0d), body2.blackHole ? -5213953 : -14192, 0.8f, false);
    }

    void starMerger(Body body, Body body2, double d, double d2, double d3, double d4, double d5) {
        int i;
        // what kind of bang: two neutron stars make a kilonova, a white dwarf pair can set off a Type Ia,
        // two ordinary stars swell into a luminous red nova
        boolean kilo = body.stype == 2 && body2.stype == 2;
        boolean dwarfs = body.stype == 1 && body2.stype == 1;
        String n1 = body.name, n2 = body2.name;
        Materials.absorb(body, body2);
        body.x = d;
        body.y = d2;
        body.vx = d3;
        body.vy = d4;
        body.m = d5;
        body.updateRadius();
        body2.alive = false;
        if (this.selected == body2) {
            this.selected = body;
        }
        if (this.aimBody == body2) {
            cancelAim();
        }
        double dSqrt = Math.sqrt((2.0d * d5) / body.r);
        int i2 = 0;
        while (i2 < 3) {
            double dCos = Math.cos(((double) i2) * 2.1d);
            double dSin = Math.sin(((double) i2) * 2.1d);
            double d6 = dSqrt * 0.3d;
            double d7 = dSqrt * 0.9d;
            if (i2 == 0) {
                i = -1;
            } else {
                i = i2 == 1 ? body.color : -20384;
            }
            spray(d, d2, d3, d4, dCos, dSin, d6, d7, 60, i, WIND_A);
            i2++;
        }
        blastParticles(d, d2, body.r * 15.0d, dSqrt * 0.4d);
        // the big one: a long white flash, a shock front that rolls across the system, and a glowing cloud left behind
        double reach = Math.max(SYS_SCALE * 0.9, 600.0d * Math.sqrt(d5 / 20000.0d)) * (kilo ? 1.3 : 1.0);
        float slow = civActive() ? 3.5f : 1f;
        if (!(dwarfs && d5 >= 4000.0d)) { // (a Type Ia brings its own blast)
            addShock(d, d2, reach, kilo ? 3.0d : 1.6d, kilo ? 0xFFFFD27A : 0xFFFF8A5A, kilo);
            if (civActive()) lastShock().seconds = 12f;
            addRemnant(d, d2, reach * 0.4, kilo ? REM_KILO : REM_MERGE);
        }
        addFx(d, d2, 40.0d + body.r * 20.0d, -1, 2.2f * slow, true);
        addFx(d, d2, reach * 0.6, kilo ? 0xFFFFD27A : 0xFFFFA060, 3.0f * slow, true);
        addFx(d, d2, reach * 0.35, -1, 1.4f * slow, false);
        addFx(d, d2, body.r * 10.0d, body.color, 1.6f, false);
        addFx(d, d2, body.r * 18.0d, -6305537, 2.2f, false);
        body.flare = 1.0f;
        if (civActive()) body.flareFade = 0.997f;
        body.look = null;
        if (kilo) {
            toast("KILONOVA! " + n1 + " and " + n2 + " collided, forging gold and platinum");
            if (d5 >= 12000.0d) { body.stype = 3; body.updateRadius(); toast("The wreck was too heavy to stand: it collapsed into a black hole"); }
        } else if (dwarfs && d5 >= 4000.0d) {
            toast("Type Ia SUPERNOVA! " + n1 + " and " + n2 + " merged past the limit a white dwarf can bear");
            supernovaBlast(body, Math.max(SYS_SCALE, 600.0d * Math.sqrt(d5 / 20000.0d)), 2.0d + 6.0d * Math.sqrt(d5 / 20000.0d), true);
            body.alive = false; // blown completely apart
            if (this.selected == body) this.selected = null;
        } else {
            toast("Stellar collision! " + n1 + " and " + n2 + " merged in a luminous red nova");
        }
    }

    void swallow(Body body, Body body2, double d, double d2, double d3, double d4, double d5, double d6, double d7) {
        body.vx = d3;
        body.vy = d4;
        body.m = d5;
        body.updateRadius();
        body2.alive = false;
        if (this.selected == body2) {
            this.selected = body;
        }
        if (this.aimBody == body2) {
            cancelAim();
        }
        double dSqrt = Math.sqrt((G * body.m) / (body.r * WIND_A));
        double d8 = (body.r * d6 * 2.5d) + body.x;
        double d9 = (body.r * d7 * 2.5d) + body.y;
        spray(d8, d9, body.vx, body.vy, -d7, d6, dSqrt * 0.6d, dSqrt * 1.1d, 50, -24512, 2.0d);
        spray(d8, d9, body.vx, body.vy, -d7, d6, dSqrt * 0.6d, dSqrt * 1.1d, U_GAL_BACK, -5213953, 2.0d);
        addFx(body.x, body.y, 6.0d * body.r, -20384, 0.7f, true);
    }

    static double pullZone(Body body) {
        return 10.0d * body.r;
    }

    void blackHoles(double d) {
        this.holes.clear();
        for (Body body : this.bodies) {
            if (body.blackHole && body.alive && body.eater == null) {
                this.holes.add(body);
            }
        }
        boolean zFall = false;
        for (Body body2 : this.bodies) {
            if (body2.alive) {
                if (body2.eater != null) {
                    zFall |= fall(body2, d);
                } else if (!this.holes.isEmpty() && !body2.blackHole) {
                    for (Body body3 : this.holes) {
                        if (body2.m <= body3.m * 0.5d) {
                            double d2 = body2.x - body3.x;
                            double d3 = body2.y - body3.y;
                            double dHypot = Math.hypot(d2, d3);
                            double dPullZone = pullZone(body3);
                            if (dHypot < dPullZone && dHypot >= 1.0E-9d) {
                                if (dHypot >= (body2.star ? body2.r * 1.2d : body2.r) + (body3.r * WIND_A)) {
                                    double d4 = G - (dHypot / dPullZone);
                                    double dMin = Math.min(0.5d, d4 * 0.16d * d4 * Math.sqrt((G * body3.m) / ((dHypot * dHypot) * dHypot)) * d);
                                    double d5 = d2 / dHypot;
                                    double d6 = d3 / dHypot;
                                    double d7 = body2.vx - body3.vx;
                                    double d8 = body2.vy - body3.vy;
                                    double d9 = (d7 * d5) + (d8 * d6);
                                    double d10 = d7 - (d5 * d9);
                                    double d11 = d8 - (d6 * d9);
                                    body2.vx -= dMin * d10;
                                    body2.vy -= dMin * d11;
                                    body3.vx = (((d10 * dMin) * body2.m) / body3.m) + body3.vx;
                                    body3.vy += ((d11 * dMin) * body2.m) / body3.m;
                                    break;
                                }
                                startFall(body2, body3, d2, d3, dHypot);
                                break;
                            }
                        }
                    }
                }
            }
        }
        if (zFall) {
            for (int size = this.bodies.size() - 1; size >= 0; size--) {
                if (!this.bodies.get(size).alive) {
                    removeBody(size);
                }
            }
        }
    }

    void startFall(Body body, Body body2, double d, double d2, double d3) {
        int i;
        double d4 = body.vx - body2.vx;
        double d5 = body.vy - body2.vy;
        body.eater = body2;
        body.fallT = 0.0d;
        body.fallR0 = d3;
        body.fallA = Math.atan2(d2, d);
        body.fallDir = (d5 * d) - (d4 * d2) >= 0.0d ? G : -1.0d;
        body.fallSize = body.r;
        double dSqrt = 3.2d / Math.sqrt((G * body2.m) / ((d3 * d3) * d3));
        if (body.star) {
            i = 90;
        } else {
            i = body.debris ? U_GEN_OPEN : 60;
        }
        body.fallDur = Math.max(dSqrt, ((double) i) * 0.16d);
        body.fallEmit = 0.0d;
        double d6 = body2.m + body.m;
        body2.vx = ((body2.m * body2.vx) + (body.m * body.vx)) / d6;
        body2.vy = ((body2.m * body2.vy) + (body.m * body.vy)) / d6;
        if (this.aimBody == body) {
            cancelAim();
        }
        if (body.star) {
            toast(body.name + " is being torn apart by " + body2.name + "!");
            addFx(body.x, body.y, 4.0d * body.r, -8016, 0.8f, true);
        } else {
            if (body.debris || body.moon) {
                return;
            }
            toast(body2.name + " is pulling in " + body.name);
        }
    }

    boolean fall(Body body, double d) {
        int i;
        float f;
        int i2;
        Body body2 = body.eater;
        if (!body2.alive) {
            body.eater = null;
            body.r = body.fallSize;
            return false;
        }
        body.fallT += d;
        double d2 = body.fallT / body.fallDur;
        if (d2 >= G) {
            body2.m += body.m;
            body2.updateRadius();
            float f2 = body2.feed;
            if (body.star) {
                f = 1.6f;
            } else {
                f = body.debris ? 0.12f : 0.6f;
            }
            body2.feed = Math.min(2.5f, f + f2);
            body.alive = false;
            if (this.selected == body) {
                this.selected = body2;
            }
            double dSqrt = Math.sqrt((G * body2.m) / (body2.r * WIND_A));
            if (body.star) {
                i2 = 70;
            } else {
                i2 = body.debris ? 6 : U_GAL_BACK;
            }
            spray(body2.x, body2.y, body2.vx, body2.vy, 0.0d, G, 0.2d * dSqrt, 0.6d * dSqrt, i2, -16272, 1.2d);
            addFx(body2.x, body2.y, body2.r * ((double) (body.star ? 14 : 5)), body.star ? -8016 : -20384, body.star ? 1.2f : 0.5f, body.star);
            if (body.star) {
                blastParticles(body2.x, body2.y, 30.0d * body2.r, 0.3d * Math.sqrt((G * body2.m) / (body2.r * 10.0d)));
            }
            if (!body.debris && !body.moon) {
                toast(body2.name + " swallowed " + body.name);
            }
            return true;
        }
        double dPow = (body2.r * 0.9d) + ((body.fallR0 - (body2.r * 0.9d)) * Math.pow(G - d2, 1.4d));
        double dSqrt2 = Math.sqrt((G * body2.m) / ((dPow * dPow) * dPow));
        body.fallA += body.fallDir * dSqrt2 * d;
        double dCos = Math.cos(body.fallA);
        double dSin = Math.sin(body.fallA);
        double d3 = dSqrt2 * dPow;
        body.x = body2.x + (dCos * dPow);
        body.y = (dPow * dSin) + body2.y;
        body.vx = body2.vx - ((dSin * d3) * body.fallDir);
        body.vy = body2.vy + (dCos * d3 * body.fallDir);
        body.r = (G - (d2 * 0.8d)) * body.fallSize;
        double d4 = body.fallEmit;
        double d5 = d / body.fallDur;
        if (body.star) {
            i = MAX_BODIES;
        } else {
            i = body.debris ? 8 : 70;
        }
        body.fallEmit = (((double) i) * d5) + d4;
        while (body.fallEmit >= G) {
            body.fallEmit -= G;
            double dNextDouble = (this.rnd.nextDouble() - 0.5d) * body.fallSize;
            addParticle(body.x + (dCos * dNextDouble), body.y + (dNextDouble * dSin), (body2.vx + ((body.vx - body2.vx) * (0.75d + (this.rnd.nextDouble() * 0.2d)))) - ((dCos * d3) * 0.15d), (body2.vy + ((body.vy - body2.vy) * (0.75d + (this.rnd.nextDouble() * 0.2d)))) - ((dSin * d3) * 0.15d), (float) (0.6d + (this.rnd.nextDouble() * 0.6d)), this.rnd.nextInt(3) == 0 ? -16272 : lighten(body.color));
        }
        return false;
    }

    void drawFallStream(Canvas canvas, Body body) {
        Body body2 = body.eater;
        double d = body.fallT / body.fallDur;
        float fScreenRadius = screenRadius(body);
        this.paint.setStyle(Paint.Style.FILL);
        int iLighten = body.star ? -10080 : lighten(body.color);
        int i = 14;
        while (true) {
            int i2 = i;
            if (i2 >= 1) {
                double dMin = Math.min(G, (((double) i2) * 0.025d) + d);
                double dMax = Math.max(0.0d, d - (((double) i2) * 0.012d));
                int i3 = 0;
                while (true) {
                    int i4 = i3;
                    if (i4 < 2) {
                        double d2 = i4 == 0 ? dMin : dMax;
                        double dPow = (body2.r * 0.9d) + ((body.fallR0 - (body2.r * 0.9d)) * Math.pow(G - d2, 1.4d));
                        double dSqrt = ((d2 - d) * body.fallDur * 0.5d * (Math.sqrt((G * body2.m) / Math.pow(Math.max(1.0E-6d, Math.hypot(body.x - body2.x, body.y - body2.y)), WIND_A)) + Math.sqrt((G * body2.m) / ((dPow * dPow) * dPow))) * body.fallDir) + body.fallA;
                        float fWx = wx(body2.x + (Math.cos(dSqrt) * dPow));
                        float fWy = wy((Math.sin(dSqrt) * dPow) + body2.y);
                        float f = 1.0f - (i2 / 15.0f);
                        this.paint.setColor((((int) ((i4 == 0 ? 150 : 90) * f)) << U_GALAXY) | (16777215 & iLighten));
                        canvas.drawCircle(fWx, fWy, Math.max(this.dp * 0.8f, (i4 == 0 ? 0.8f : 0.6f) * f * fScreenRadius), this.paint);
                        i3 = i4 + 1;
                    } else { break; }
                }
                i = i2 - 1;
            } else {
                return;
            }
        }
    }

    void blastParticles(double d, double d2, double d3, double d4) {
        for (int i = 0; i < this.pCount; i++) {
            double d5 = ((double) this.px[i]) - d;
            double d6 = ((double) this.py[i]) - d2;
            double dHypot = Math.hypot(d5, d6);
            if (dHypot <= d3 && dHypot >= 1.0E-6d) {
                double d7 = (G - (dHypot / d3)) * d4;
                float[] fArr = this.pvx;
                fArr[i] = ((float) ((d5 / dHypot) * d7)) + fArr[i];
                float[] fArr2 = this.pvy;
                fArr2[i] = fArr2[i] + ((float) ((d6 / dHypot) * d7));
            }
        }
    }

    void spray(double d, double d2, double d3, double d4, double d5, double d6, double d7, double d8, int i, int i2, double d9) {
        double dAtan2 = Math.atan2(d6, d5);
        for (int i3 = 0; i3 < i; i3++) {
            double dNextGaussian = (this.rnd.nextGaussian() * 0.9d) + dAtan2;
            double dNextDouble = (this.rnd.nextDouble() * (d8 - d7)) + d7;
            addParticle(d, d2, (Math.cos(dNextGaussian) * dNextDouble) + d3, d4 + (Math.sin(dNextGaussian) * dNextDouble), (float) ((0.5d + this.rnd.nextDouble()) * d9), this.rnd.nextInt(4) == 0 ? lighten(i2) : i2 | (-16777216));
        }
    }

    void addParticle(double d, double d2, double d3, double d4, float f, int i) {
        int i2;
        if (this.pCount < MAX_PARTICLES) {
            i2 = this.pCount;
            this.pCount = i2 + 1;
        } else {
            i2 = this.pCursor;
            this.pCursor = (this.pCursor + 1) % MAX_PARTICLES;
        }
        this.px[i2] = (float) d;
        this.py[i2] = (float) d2;
        this.pvx[i2] = (float) d3;
        this.pvy[i2] = (float) d4;
        this.plife[i2] = 60.0f * f * 1.5f;
        this.pmax[i2] = this.plife[i2];
        this.pcol[i2] = i;
        this.pcool[i2] = this.coolSpray;
    }

    void updateParticles(double d) {
        double d2;
        double d3;
        if (this.pCount != 0) {
            Body bodyHeaviest = heaviest();
            double d4 = bodyHeaviest == null ? 0.0d : bodyHeaviest.m * 0.002d;
            ArrayList arrayList = new ArrayList();
            for (Body body : this.bodies) {
                if (body.m >= d4) {
                    arrayList.add(body);
                }
            }
            int size = arrayList.size();
            double[] dArr = new double[size];
            double[] dArr2 = new double[size];
            double[] dArr3 = new double[size];
            double[] dArr4 = new double[size];
            for (int i = 0; i < size; i++) {
                Body body2 = (Body) arrayList.get(i);
                dArr[i] = body2.x;
                dArr2[i] = body2.y;
                dArr3[i] = body2.m;
                dArr4[i] = body2.r;
            }
            int iClamp = (int) clamp(Math.ceil(d / 0.05d), 2.0d, 8.0d);
            float f = (float) (d / ((double) iClamp));
            int i2 = 0;
            while (true) {
                int i3 = i2;
                if (i3 >= this.pCount) {
                    break;
                }
                if (this.plife[i3] > 0.0f) {
                    int i4 = 0;
                    while (true) {
                        int i5 = i4;
                        if (i5 >= iClamp || this.plife[i3] <= 0.0f) {
                            break;
                        }
                        double d5 = 0.0d;
                        double d6 = 0.0d;
                        for (int i6 = 0; i6 < size; i6++) {
                            double d7 = dArr[i6] - ((double) this.px[i3]);
                            double d8 = dArr2[i6] - ((double) this.py[i3]);
                            double d9 = (d7 * d7) + (d8 * d8) + G;
                            if (d9 < dArr4[i6] * dArr4[i6]) {
                                this.plife[i3] = 0.0f;
                                break;
                            }
                            double dSqrt = (G * dArr3[i6]) / (d9 * Math.sqrt(d9));
                            d5 += d7 * dSqrt;
                            d6 += d8 * dSqrt;
                        }
                        if (this.wellActive) {
                            double d10 = this.wellX - ((double) this.px[i3]);
                            double d11 = this.wellY - ((double) this.py[i3]);
                            double d12 = (d10 * d10) + (d11 * d11) + 225.0d;
                            double dSqrt2 = (G * this.wellMass) / (d12 * Math.sqrt(d12));
                            d2 = d6 + (d11 * dSqrt2);
                            d3 = d5 + (d10 * dSqrt2);
                        } else {
                            d2 = d6;
                            d3 = d5;
                        }
                        if (this.windStar != null && this.windStar.alive) {
                            double d13 = ((double) this.px[i3]) - this.windStar.x;
                            double d14 = ((double) this.py[i3]) - this.windStar.y;
                            double d15 = (d13 * d13) + (d14 * d14) + G;
                            double dSqrt3 = Math.sqrt(d15);
                            double dWindAccel = windAccel(this.windStar, 0.002d, d15) * WIND_A;
                            d3 += (d13 / dSqrt3) * dWindAccel;
                            d2 += dWindAccel * (d14 / dSqrt3);
                        }
                        float[] fArr = this.pvx;
                        fArr[i3] = (float) (((double) fArr[i3]) + (((double) f) * d3));
                        float[] fArr2 = this.pvy;
                        fArr2[i3] = (float) (((double) fArr2[i3]) + (((double) f) * d2));
                        float[] fArr3 = this.px;
                        fArr3[i3] = fArr3[i3] + (this.pvx[i3] * f);
                        float[] fArr4 = this.py;
                        fArr4[i3] = fArr4[i3] + (this.pvy[i3] * f);
                        i4 = i5 + 1;
                    }
                    float[] fArr5 = this.plife;
                    fArr5[i3] = fArr5[i3] - 1.0f;
                }
                i2 = i3 + 1;
            }
            int i7 = 0;
            for (int i8 = 0; i8 < this.pCount; i8++) {
                if (this.plife[i8] > 0.0f) {
                    if (i7 != i8) {
                        this.px[i7] = this.px[i8];
                        this.py[i7] = this.py[i8];
                        this.pvx[i7] = this.pvx[i8];
                        this.pvy[i7] = this.pvy[i8];
                        this.plife[i7] = this.plife[i8];
                        this.pmax[i7] = this.pmax[i8];
                        this.pcol[i7] = this.pcol[i8];
                        this.pcool[i7] = this.pcool[i8];
                    }
                    i7++;
                }
            }
            this.pCount = i7;
            if (this.pCursor >= this.pCount) {
                this.pCursor = 0;
            }
        }
    }

    void addFx(double d, double d2, double d3, int i, float f, boolean z) {
        if (Double.isNaN(d) || Double.isNaN(d2) || Double.isNaN(d3) || Double.isInfinite(d) || Double.isInfinite(d2)) return;
        Fx fx = new Fx();
        fx.x = d;
        fx.y = d2;
        fx.maxR = d3;
        fx.color = i;
        fx.life = f;
        fx.flash = z;
        this.effects.add(fx);
    }

    boolean isAiming() {
        return ((this.aimBody != null || this.spawnAim) && this.moved) || civView.aiming();
    }

    /* JADX INFO: Access modifiers changed from: private */
    public void cancelAim() {
        this.aimBody = null;
        this.spawnAim = false;
        this.spawnHost = null;
        this.placeHost = null;
        this.placeOnBody = false;
        this.predictCount = 0;
    }

    Body dominantAttractor(double d, double d2, Body body) {
        Body body2 = null;
        double d3 = 0.0d;
        for (Body body3 : this.bodies) {
            if (body3 != body) {
                double d4 = body3.m / ((((body3.x - d) * (body3.x - d)) + ((body3.y - d2) * (body3.y - d2))) + G);
                if (d4 <= d3) {
                    d4 = d3;
                    body3 = body2;
                }
                d3 = d4;
                body2 = body3;
            }
        }
        return body2;
    }

    double maxLaunchSpeed(double d, double d2, Body body) {
        Body bodyDominantAttractor = dominantAttractor(d, d2, body);
        if (bodyDominantAttractor == null) {
            return 6.0d;
        }
        double dMax = Math.max(4.0d, circularSpeed(bodyDominantAttractor.m, Math.max(G, Math.hypot(d - bodyDominantAttractor.x, d2 - bodyDominantAttractor.y))) * 2.2d);
        return (body == null || !body.star || bodyDominantAttractor.m >= body.m) ? dMax : Math.max(dMax, 24.0d);
    }

    float maxDrag() {
        return 150.0f * this.dp;
    }

    double aimPower() {
        return Math.min(G, Math.hypot(this.lastX - this.downX, this.lastY - this.downY) / ((double) maxDrag()));
    }

    double[] aimDeltaV(double d, double d2, Body body) {
        double d3 = this.lastX - this.downX;
        double d4 = this.lastY - this.downY;
        double dHypot = Math.hypot(d3, d4);
        if (dHypot < 0.001d) {
            return new double[]{0.0d, 0.0d};
        }
        double dMaxLaunchSpeed = maxLaunchSpeed(d, d2, body) * Math.pow(aimPower(), 1.3d);
        return new double[]{((-d3) / dHypot) * dMaxLaunchSpeed, ((-d4) / dHypot) * dMaxLaunchSpeed};
    }

    double[] spawnVelocity() {
        if (placing()) {
            if (this.spawnHost == null) {
                return new double[]{0.0d, 0.0d};
            }
            double[] dArrOrbitVelocity = orbitVelocity(this.spawnHost, currentNewMass());
            return new double[]{dArrOrbitVelocity[0], dArrOrbitVelocity[1]};
        }
        Body bodyDominantAttractor = this.mode == 3 ? this.spawnHost : dominantAttractor(this.spawnX, this.spawnY, null);
        double d = 0.0d;
        double d2 = 0.0d;
        if (bodyDominantAttractor != null) {
            d = bodyDominantAttractor.vx;
            d2 = bodyDominantAttractor.vy;
            if (Math.hypot(this.lastX - this.downX, this.lastY - this.downY) < 14.0f * this.dp) {
                double d3 = this.spawnX - bodyDominantAttractor.x;
                double d4 = this.spawnY - bodyDominantAttractor.y;
                double dMax = Math.max(G, Math.hypot(d3, d4));
                double dCircularSpeed = circularSpeed(bodyDominantAttractor.m, dMax);
                return new double[]{d - ((d4 * dCircularSpeed) / dMax), d2 + ((d3 * dCircularSpeed) / dMax)};
            }
        }
        double d5 = d;
        double[] dArrAimDeltaV = aimDeltaV(this.spawnX, this.spawnY, null);
        return new double[]{dArrAimDeltaV[0] + d5, dArrAimDeltaV[1] + d2};
    }

    void spawnBody() {
        Body bodyType;
        int i;
        double[] dArrSpawnVelocity = spawnVelocity();
        if (this.mode != 5) {
            if (this.mode == 4) {
                bodyType = new Body(newName(), this.spawnX, this.spawnY, dArrSpawnVelocity[0], dArrSpawnVelocity[1], this.newStarMass, 0, true);
                if (this.starChoice == 4) {
                    bodyType.stype = 1;
                } else if (this.starChoice == 5) {
                    bodyType.stype = 2;
                }
                bodyType.updateRadius();
                bodyType.event = null;
            } else if (this.mode == 3) {
                int iNextInt = this.rnd.nextInt(10);
                if (iNextInt < 5) {
                    i = 0;
                } else {
                    i = iNextInt < 9 ? 4 : 5;
                }
                bodyType = new Body((this.spawnHost != null ? this.spawnHost.name + " " : "") + "moon " + newName(), this.spawnX, this.spawnY, dArrSpawnVelocity[0], dArrSpawnVelocity[1], this.newMoonMass, planetColor(i), false);
                bodyType.moon = true;
                bodyType.type(i);
            } else {
                int iRandomPlanetType = this.planetChoice == 0 ? randomPlanetType(this.newPlanetMass) : Body.PICK_TYPES[this.planetChoice - 1];
                bodyType = new Body(newName(), this.spawnX, this.spawnY, dArrSpawnVelocity[0], dArrSpawnVelocity[1], this.newPlanetMass, planetColor(iRandomPlanetType), false).type(iRandomPlanetType);
                if ((iRandomPlanetType == 7 || iRandomPlanetType == 8) && this.rnd.nextInt(3) == 0) {
                    bodyType.rings = true;
                }
            }
            if (this.spawnHost != null && this.spawnHost.alive) {
                double[] dArrOrbitVelocity = orbitVelocity(this.spawnHost, bodyType.m);
                this.spawnHost.vx -= dArrOrbitVelocity[2];
                this.spawnHost.vy -= dArrOrbitVelocity[3];
            }
            this.bodies.add(bodyType);
            addFx(bodyType.x, bodyType.y, 6.0d + (bodyType.r * 4.0d), -5580545, 0.5f, false);
            return;
        }
        spawnComets(dArrSpawnVelocity);
    }

    void spawnComets(double[] dArr) {
        int iMin = Math.min(5, 260 - this.bodies.size());
        if (iMin > 0) {
            double d = ((double) (14.0f * this.dp)) / this.zoom;
            double dHypot = Math.hypot(dArr[0], dArr[1]);
            int i = 0;
            while (true) {
                int i2 = i;
                if (i2 < iMin) {
                    double dNextGaussian = this.rnd.nextGaussian() * d;
                    double dNextGaussian2 = this.rnd.nextGaussian() * d;
                    double dNextDouble = 0.96d + (this.rnd.nextDouble() * 0.08d);
                    Body bodyType = new Body("Comet " + newName(), dNextGaussian + this.spawnX, dNextGaussian2 + this.spawnY, (dArr[0] * dNextDouble) + (this.rnd.nextGaussian() * dHypot * 0.02d), (dNextDouble * dArr[1]) + (this.rnd.nextGaussian() * dHypot * 0.02d), 0.02d + (this.rnd.nextDouble() * 0.03d), planetColor(9), false).type(9);
                    bodyType.debris = true;
                    this.bodies.add(bodyType);
                    i = i2 + 1;
                } else {
                    addFx(this.spawnX, this.spawnY, d * WIND_A, -6301441, 0.6f, false);
                    return;
                }
            }
        } else {
            toast("Too many bodies — try Reset");
        }
    }

    void detonate(Body body) {
        double d;
        double d2;
        double d3;
        double d4;
        if (!body.blackHole) {
            int iIndexOf = this.bodies.indexOf(body);
            if (iIndexOf >= 0) {
                if (!body.star) {
                    double dSqrt = Math.sqrt((2.0d * body.m) / Math.max(body.r, 0.05d)) + G;
                    int iMin = Math.min((int) clamp(6.0d + (Math.cbrt(body.m) * 2.0d), 6.0d, 14.0d), 260 - this.bodies.size());
                    double d5 = iMin > 0 ? body.m * 0.8d : 0.0d;
                    int i = this.nextGroup;
                    this.nextGroup = i + 1;
                    ArrayList<Body> arrayList = new ArrayList();
                    double[] dArr = new double[Math.max(iMin, 1)];
                    double d6 = 0.0d;
                    int i2 = 0;
                    while (true) {
                        d = d6;
                        if (i2 >= iMin) {
                            break;
                        }
                        dArr[i2] = 0.1d + this.rnd.nextDouble();
                        d6 = dArr[i2] + d;
                        i2++;
                    }
                    double d7 = 0.0d;
                    double d8 = 0.0d;
                    int i3 = 0;
                    while (true) {
                        int i4 = i3;
                        d2 = d8;
                        d3 = d7;
                        if (i4 >= iMin) {
                            break;
                        }
                        double dNextDouble = this.rnd.nextDouble() * 3.141592653589793d * 2.0d;
                        double dNextDouble2 = dSqrt * (0.9d + (this.rnd.nextDouble() * 1.3d));
                        Body body2 = new Body("Debris", 0.0d, 0.0d, 0.0d, 0.0d, (dArr[i4] * d5) / d, vary(body.color), false);
                        body2.ptype = body.ptype == 5 ? 5 : 0;
                        body2.x = body.x + (Math.cos(dNextDouble) * (body.r + body2.r + 0.3d));
                        body2.y = body.y + (Math.sin(dNextDouble) * (body.r + body2.r + 0.3d));
                        body2.vx = Math.cos(dNextDouble) * dNextDouble2;
                        body2.vy = Math.sin(dNextDouble) * dNextDouble2;
                        body2.debris = true;
                        body2.group = i;
                        Materials.inherit(body2, body); // the fragments are the world, in pieces
                        d7 = d3 + (body2.m * body2.vx);
                        d8 = (body2.m * body2.vy) + d2;
                        arrayList.add(body2);
                        i3 = i4 + 1;
                    }
                    double d9 = 0.0d;
                    Iterator it = arrayList.iterator();
                    while (true) {
                        d4 = d9;
                        if (!it.hasNext()) {
                            break;
                        } else {
                            d9 = ((Body) it.next()).m + d4;
                        }
                    }
                    for (Body body3 : arrayList) {
                        body3.vx += body.vx - (d3 / d4);
                        body3.vy += body.vy - (d2 / d4);
                    }
                    int i5 = 0;
                    while (i5 < 3) {
                        spray(body.x, body.y, body.vx, body.vy, Math.cos(((double) i5) * 2.1d), Math.sin(((double) i5) * 2.1d), 0.5d * dSqrt, 2.2d * dSqrt, 50, i5 == 2 ? -20400 : body.color, 2.5d);
                        i5++;
                    }
                    addFx(body.x, body.y, 8.0d + (body.r * 6.0d), -8016, 0.9f, true);
                    addFx(body.x, body.y, 30.0d + (body.r * 14.0d), -24480, 1.3f, false);
                    String str = body.name;
                    removeBody(iIndexOf);
                    this.bodies.addAll(arrayList);
                    toast(str + " was blown apart!");
                    return;
                }
                supernova(body);
                return;
            }
            return;
        }
        toast("Nothing escapes a black hole — not even an explosion.");
    }

    void stabilize(Body body) {
        Body bodyDominantAttractor = dominantAttractor(body.x, body.y, body);
        if (bodyDominantAttractor != null) {
            double d = body.x - bodyDominantAttractor.x;
            double d2 = body.y - bodyDominantAttractor.y;
            double dMax = Math.max(1.0E-6d, Math.hypot(d, d2));
            double d3 = ((body.vy - bodyDominantAttractor.vy) * d) - ((body.vx - bodyDominantAttractor.vx) * d2) >= 0.0d ? G : -1.0d;
            double dCircularSpeed = circularSpeed(bodyDominantAttractor.m + body.m, dMax);
            body.vx = bodyDominantAttractor.vx - ((d2 * (d3 * dCircularSpeed)) / dMax);
            body.vy = (((d3 * dCircularSpeed) * d) / dMax) + bodyDominantAttractor.vy;
            addFx(body.x, body.y, 6.0d + (body.r * 4.0d), -8585296, 0.6f, false);
            addFx(bodyDominantAttractor.x, bodyDominantAttractor.y, dMax, -2005074000, 0.9f, false);
            toast(body.name + " now circles " + bodyDominantAttractor.name);
            return;
        }
        toast("There's nothing for " + body.name + " to orbit.");
    }

    void announceEvents() {
        for (Body body : this.bodies) {
            if (body.event != null) {
                String str = body.event;
                body.event = null;
                toast(str);
                if (this.coop != null && this.coop.host()) this.coop.share(str);
                if (str.startsWith("SUPERNOVA")) {
                    supernovaBlast(body, 500.0d, 5.0d, false);
                } else if (str.contains("black hole")) {
                    addFx(body.x, body.y, ROT_YEARS + (body.r * 10.0d), -5213953, 1.4f, false);
                    addFx(body.x, body.y, 6.0d + (body.r * 4.0d), -1, 0.8f, true);
                    blastParticles(body.x, body.y, 60.0d + (body.r * 30.0d), 6.0d);
                } else if (str.contains("ignited")) {
                    addFx(body.x, body.y, 6.0d * body.r, -8032, 1.0f, true);
                    addFx(body.x, body.y, body.r * 14.0d, body.color, 1.4f, false);
                } else {
                    addFx(body.x, body.y, 4.0d + (body.r * 5.0d), -5580545, 0.8f, false);
                }
            }
        }
    }

    /** a text of the galaxy that is played, with the names the player gave */
    String called(String s) { return civView != null && civView.civ != null && civActive() ? civView.civ.names.in(s) : s; }

    void toast(String str) {
        str = called(str);
        long now = System.currentTimeMillis();
        for (int i = this.toastText.size() - 1; i >= 0; i--) {
            if (str.equals(this.toastText.get(i))) {
                this.toastText.remove(i);
                this.toastTime.remove(i);
            }
        }
        this.toastText.add(str);
        this.toastTime.add(Long.valueOf(now));
        while (this.toastText.size() > 3) {
            this.toastText.remove(0);
            this.toastTime.remove(0);
        }
    }

    String newName() {
        int iNextInt = this.rnd.nextInt(2) + 2;
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < iNextInt; i++) {
            sb.append(SYL[this.rnd.nextInt(SYL.length)]);
        }
        sb.setCharAt(0, Character.toUpperCase(sb.charAt(0)));
        if (this.rnd.nextInt(3) == 0) {
            sb.append(' ').append((char) (this.rnd.nextInt(6) + 98));
        }
        return sb.toString();
    }

    int randomPlanetType(double d) {
        if (d < 0.5d) {
            int[] iArr = {0, 4, 5, 1};
            return iArr[this.rnd.nextInt(iArr.length)];
        }
        if (d < ROT_YEARS) {
            int[] iArr2 = {0, 1, 2, 3, 10, 10, 4, 5, 6};
            return iArr2[this.rnd.nextInt(iArr2.length)];
        }
        if (d < 40.0d) {
            return !this.rnd.nextBoolean() ? 7 : 8;
        }
        return this.rnd.nextInt(4) != 0 ? 7 : 8;
    }

    int planetColor(int i) {
        return Body.planetColor(i, this.rnd);
    }

    double ghostRadius() {
        if (this.mode == 4) {
            double dCbrt = Math.cbrt(this.newStarMass);
            if (this.newStarMass >= 60000.0d) {
                return AIM_SLOWMO * dCbrt;
            }
            if (this.starChoice == 4) {
                return 0.09d * dCbrt;
            }
            if (this.starChoice == 5) {
                return 0.035d * dCbrt;
            }
            return Body.STAR_K * (this.newStarMass >= 40000.0d ? 1.33d : 1.0d) * dCbrt;
        }
        if (this.mode == 3) {
            return Math.cbrt(this.newMoonMass) * 0.5d;
        }
        if (this.mode == 5) {
            return 0.2d;
        }
        return Math.cbrt(this.newPlanetMass) * 0.5d;
    }

    int ghostColor() {
        if (this.mode != 4) {
            return this.mode == 5 ? -1429214977 : -1433879553;
        }
        if (this.newStarMass >= 60000.0d) {
            return -1426087872;
        }
        if (this.starChoice == 4) {
            return -1427574529;
        }
        if (this.starChoice == 5) {
            return -1432295169;
        }
        return (Body.starColor(this.newStarMass) & 16777215) | (-1442840576);
    }

    double currentNewMass() {
        if (this.mode == 4) {
            return this.newStarMass;
        }
        return this.mode == 3 ? this.newMoonMass : this.newPlanetMass;
    }

    static String fmtMass(double d) {
        if (d >= 100.0d) {
            return String.format(Locale.US, "%,.0f", Double.valueOf(d));
        }
        if (d >= 10.0d) {
            return String.format(Locale.US, "%.1f", Double.valueOf(d));
        }
        return d >= G ? String.format(Locale.US, "%.2f", Double.valueOf(d)) : trimZeros3(d);
    }

    static String trimZeros3(double d) {
        String strSubstring = String.format(Locale.US, "%.3f", Double.valueOf(d));
        while (strSubstring.endsWith("0") && strSubstring.indexOf(46) >= 0 && !strSubstring.endsWith(".0")) {
            strSubstring = strSubstring.substring(0, strSubstring.length() - 1);
        }
        return strSubstring;
    }

    boolean placing() {
        return this.mode == 2 || this.mode == 3 || this.mode == 4;
    }

    Body orbitHost(double d, double d2) {
        if (this.placeHost != null && this.placeHost.alive) {
            return this.placeHost;
        }
        if (this.selected != null && this.selected.alive) {
            return this.selected;
        }
        if (this.mode == 3) {
            Body body = null;
            double d3 = 1.0E18d;
            float fWx = wx(d);
            float fWy = wy(d2);
            for (Body body2 : this.bodies) {
                if (!body2.star && !body2.moon && !body2.debris && body2.m >= 0.05d) {
                    double dHypot = Math.hypot(wx(body2.x) - fWx, wy(body2.y) - fWy) - ((double) screenRadius(body2));
                    if (dHypot >= d3) {
                        dHypot = d3;
                        body2 = body;
                    }
                    d3 = dHypot;
                    body = body2;
                }
            }
            if (body != null) {
                return body;
            }
        }
        return dominantAttractor(d, d2, null);
    }

    void updatePlacement(boolean z) {
        Body body;
        if (!z && this.spawnHost != null && this.spawnHost.alive) {
            body = this.spawnHost;
            this.spawnX = body.x + this.placeOffX;
            this.spawnY = body.y + this.placeOffY;
        } else {
            this.spawnX = sxToWorld(this.lastX);
            this.spawnY = syToWorld(this.lastY);
            if (!z || this.spawnHost == null || !this.spawnHost.alive || this.placeHost == null) {
                this.spawnHost = orbitHost(this.spawnX, this.spawnY);
            }
            body = this.spawnHost;
            if (body != null) {
                this.placeOffX = this.spawnX - body.x;
                this.placeOffY = this.spawnY - body.y;
            } else {
                return;
            }
        }
        double d = this.spawnX - body.x;
        double d2 = this.spawnY - body.y;
        double dHypot = Math.hypot(d, d2);
        double dGhostRadius = (body.r * 1.4d) + ghostRadius() + 0.3d;
        if (dHypot < dGhostRadius) {
            if (dHypot < 1.0E-9d) {
                d2 = 0.0d;
                dHypot = 1.0d;
                d = 1.0d;
            }
            this.spawnX = body.x + ((d / dHypot) * dGhostRadius);
            this.spawnY = body.y + ((d2 / dHypot) * dGhostRadius);
        }
    }

    double orbitSense(Body body) {
        Body bodyDominantAttractor = dominantAttractor(body.x, body.y, body);
        if (bodyDominantAttractor == null) {
            return G;
        }
        return ((body.x - bodyDominantAttractor.x) * (body.vy - bodyDominantAttractor.vy)) - ((body.vx - bodyDominantAttractor.vx) * (body.y - bodyDominantAttractor.y)) < 0.0d ? -1.0d : 1.0d;
    }

    double[] orbitVelocity(Body body, double d) {
        double d2 = this.spawnX - body.x;
        double d3 = this.spawnY - body.y;
        double dMax = Math.max(1.0E-6d, Math.hypot(d2, d3));
        double dCircularSpeed = circularSpeed(body.m + d, dMax) * orbitSense(body);
        double d4 = body.m / (body.m + d);
        return new double[]{body.vx - (((dCircularSpeed * d3) / dMax) * d4), body.vy + (((dCircularSpeed * d2) / dMax) * d4), ((d3 * (-dCircularSpeed)) / dMax) * (G - d4), ((d2 * dCircularSpeed) / dMax) * (G - d4)};
    }

    double placementRisk(Body body) {
        Body bodyDominantAttractor = dominantAttractor(body.x, body.y, body);
        if (bodyDominantAttractor == null || bodyDominantAttractor.m < body.m) {
            return 0.0d;
        }
        return clamp(((Math.hypot(this.spawnX - body.x, this.spawnY - body.y) / (Math.cbrt(body.m / (bodyDominantAttractor.m * WIND_A)) * Math.hypot(body.x - bodyDominantAttractor.x, body.y - bodyDominantAttractor.y))) - 0.35d) / 0.4d, 0.0d, G);
    }

    void shockwave(float f, float f2) {
        double dSxToWorld = sxToWorld(f);
        double dSyToWorld = syToWorld(f2);
        double d = ((double) (170.0f * this.dp)) / this.zoom;
        Body bodyHeaviest = heaviest();
        double dSqrt = 2.2d * Math.sqrt(((bodyHeaviest != null ? bodyHeaviest.m : 1000.0d) * G) / d);
        for (Body body : this.bodies) {
            double d2 = body.x - dSxToWorld;
            double d3 = body.y - dSyToWorld;
            double dHypot = Math.hypot(d2, d3);
            if (dHypot <= d && dHypot >= 1.0E-6d) {
                double d4 = ((G - (dHypot / d)) * dSqrt) / (G + (body.m / 2000.0d));
                body.vx = ((d2 / dHypot) * d4) + body.vx;
                body.vy += (d3 / dHypot) * d4;
            }
        }
        for (int i = 0; i < this.pCount; i++) {
            double d5 = ((double) this.px[i]) - dSxToWorld;
            double d6 = ((double) this.py[i]) - dSyToWorld;
            double dHypot2 = Math.hypot(d5, d6);
            if (dHypot2 <= d && dHypot2 >= 1.0E-6d) {
                double d7 = (G - (dHypot2 / d)) * dSqrt;
                float[] fArr = this.pvx;
                fArr[i] = ((float) ((d5 / dHypot2) * d7)) + fArr[i];
                float[] fArr2 = this.pvy;
                fArr2[i] = fArr2[i] + ((float) ((d6 / dHypot2) * d7));
            }
        }
        addFx(dSxToWorld, dSyToWorld, d, -8335105, 0.8f, false);
        addFx(dSxToWorld, dSyToWorld, d * 0.6d, -1, 0.5f, false);
    }

    void computePrediction(double d, double d2, double d3, double d4, Body body) {
        ArrayList arrayList = new ArrayList(this.bodies);
        arrayList.remove(body);
        Collections.sort(arrayList, new Comparator<Body>() { // from class: com.solarsim.SimView.2
            @Override // java.util.Comparator
            public int compare(Body body2, Body body3) {
                return Double.compare(body3.m, body2.m);
            }
        });
        int iMin = Math.min(12, arrayList.size());
        double[] dArr = new double[iMin];
        double[] dArr2 = new double[iMin];
        double[] dArr3 = new double[iMin];
        double[] dArr4 = new double[iMin];
        double[] dArr5 = new double[iMin];
        double[] dArr6 = new double[iMin];
        double[] dArr7 = new double[iMin];
        double[] dArr8 = new double[iMin];
        for (int i = 0; i < iMin; i++) {
            Body body2 = (Body) arrayList.get(i);
            dArr[i] = body2.x;
            dArr2[i] = body2.y;
            dArr3[i] = body2.vx;
            dArr4[i] = body2.vy;
            dArr5[i] = body2.m;
            dArr6[i] = body2.r;
        }
        this.predictCount = 0;
        double[] dArr9 = new double[2];
        predAcc(d, d2, dArr, dArr2, dArr5, iMin, dArr9);
        double d5 = dArr9[0];
        double d6 = dArr9[1];
        predBodyAcc(dArr, dArr2, dArr5, iMin, dArr7, dArr8);
        int i2 = 0;
        double d7 = d6;
        double d8 = d5;
        while (i2 < 700) {
            double d9 = d3 + (0.5d * 0.04d * d8);
            double d10 = d4 + (0.5d * 0.04d * d7);
            double d11 = (0.04d * d9) + d;
            double d12 = (0.04d * d10) + d2;
            for (int i3 = 0; i3 < iMin; i3++) {
                dArr3[i3] = dArr3[i3] + (0.5d * 0.04d * dArr7[i3]);
                dArr4[i3] = dArr4[i3] + (0.5d * 0.04d * dArr8[i3]);
                dArr[i3] = dArr[i3] + (dArr3[i3] * 0.04d);
                dArr2[i3] = dArr2[i3] + (dArr4[i3] * 0.04d);
            }
            predBodyAcc(dArr, dArr2, dArr5, iMin, dArr7, dArr8);
            predAcc(d11, d12, dArr, dArr2, dArr5, iMin, dArr9);
            d8 = dArr9[0];
            double d13 = dArr9[1];
            d3 = d9 + (0.5d * 0.04d * d8);
            d4 = d10 + (0.5d * 0.04d * d13);
            for (int i4 = 0; i4 < iMin; i4++) {
                dArr3[i4] = dArr3[i4] + (0.5d * 0.04d * dArr7[i4]);
                dArr4[i4] = dArr4[i4] + (0.5d * 0.04d * dArr8[i4]);
            }
            if (i2 % 4 == 0 && (this.predictCount * 2) + 1 < this.predict.length) {
                this.predict[this.predictCount * 2] = (float) d11;
                this.predict[(this.predictCount * 2) + 1] = (float) d12;
                this.predictCount++;
            }
            boolean z = false;
            for (int i5 = 0; i5 < iMin; i5++) {
                double d14 = dArr[i5] - d11;
                double d15 = dArr2[i5] - d12;
                if ((d14 * d14) + (d15 * d15) < dArr6[i5] * dArr6[i5]) {
                    z = true;
                    break;
                }
            }
            if (!z) {
                i2++;
                d7 = d13;
                d2 = d12;
                d = d11;
            } else {
                return;
            }
        }
    }

    static void predAcc(double d, double d2, double[] dArr, double[] dArr2, double[] dArr3, int i, double[] dArr4) {
        double d3 = 0.0d;
        double d4 = 0.0d;
        for (int i2 = 0; i2 < i; i2++) {
            double d5 = dArr[i2] - d;
            double d6 = dArr2[i2] - d2;
            double d7 = (d5 * d5) + (d6 * d6) + EPS2;
            double dSqrt = (G * dArr3[i2]) / (d7 * Math.sqrt(d7));
            d3 += d5 * dSqrt;
            d4 += d6 * dSqrt;
        }
        dArr4[0] = d3;
        dArr4[1] = d4;
    }

    static void predBodyAcc(double[] dArr, double[] dArr2, double[] dArr3, int i, double[] dArr4, double[] dArr5) {
        for (int i2 = 0; i2 < i; i2++) {
            dArr4[i2] = 0.0d;
            dArr5[i2] = 0.0d;
        }
        for (int i3 = 0; i3 < i; i3++) {
            for (int i4 = i3 + 1; i4 < i; i4++) {
                double d = dArr[i4] - dArr[i3];
                double d2 = dArr2[i4] - dArr2[i3];
                double d3 = (d * d) + (d2 * d2) + EPS2;
                double dSqrt = G / (d3 * Math.sqrt(d3));
                dArr4[i3] = dArr4[i3] + (dArr3[i4] * d * dSqrt);
                dArr5[i3] = dArr5[i3] + (dArr3[i4] * d2 * dSqrt);
                dArr4[i4] = dArr4[i4] - ((d * dArr3[i3]) * dSqrt);
                dArr5[i4] = dArr5[i4] - ((d2 * dArr3[i3]) * dSqrt);
            }
        }
    }

    float screenRadius(Body body) {
        float fClamp;
        double dCbrt = Math.cbrt(body.m);
        if (body.star) {
            // zoomed out, a star is always the biggest thing in its system: 9-16dp by mass (dead stars 6dp), above any planet's 7dp
            // a supermassive black hole 9dp, the heart of its system
            fClamp = (body.blackHole && body.m >= 400000.0d ? 9.0f : body.stype != 0 || body.blackHole ? 6.0f : (float) clamp(6.0d + (dCbrt * 0.25d), 9.0d, 16.0d)) * this.dp;
        } else {
            fClamp = (body.moon || body.debris) ? ((float) clamp((dCbrt * 2.0d) + 0.8d, G, WIND_A)) * this.dp : ((float) clamp((dCbrt * 1.1d) + 2.2d, 2.6d, 7.0d)) * this.dp; // zoomed out, every planet stays a findable dot
        }
        return (float) Math.max(body.r * this.zoom, fClamp);
    }

    /** landscape: the world is centred left of the side panel, not on the whole screen */
    float viewShiftX;
    /** toasts centre over this width when > 0 (the world area beside a side panel) */
    float toastW;

    float wx(double d) {
        return (float) (((d - this.camX) * this.zoom) + (((double) getWidth()) / 2.0d) + this.viewShiftX);
    }

    float wy(double d) {
        return (float) (((d - this.camY) * this.zoom) + (((double) getHeight()) / 2.0d));
    }

    /* JADX INFO: Access modifiers changed from: private */
    public double sxToWorld(float f) {
        return ((((double) f) - (((double) getWidth()) / 2.0d) - this.viewShiftX) / this.zoom) + this.camX;
    }

    /* JADX INFO: Access modifiers changed from: private */
    public double syToWorld(float f) {
        return ((((double) f) - (((double) getHeight()) / 2.0d)) / this.zoom) + this.camY;
    }

    @Override // android.view.View
    protected void onSizeChanged(int i, int i2, int i3, int i4) {
        int i5;
        Random random = new Random(42L);
        this.bgStars = new float[1800];
        this.bgStarCol = new int[BG_STARS];
        int i6 = 0;
        while (true) {
            int i7 = i6;
            if (i7 >= BG_STARS) {
                break;
            }
            this.bgStars[i7 * 4] = random.nextFloat() * i * 2.0f;
            this.bgStars[(i7 * 4) + 1] = random.nextFloat() * i2 * 2.0f;
            float fNextFloat = random.nextFloat();
            this.bgStars[(i7 * 4) + 2] = (fNextFloat * fNextFloat * 1.6f) + 0.35f;
            this.bgStars[(i7 * 4) + 3] = random.nextFloat() * 6.28f;
            float fNextFloat2 = random.nextFloat();
            int[] iArr = this.bgStarCol;
            if (fNextFloat2 < 0.15f) {
                i5 = 11060479;
            } else if (fNextFloat2 < 0.75f) {
                i5 = 15790847;
            } else {
                i5 = fNextFloat2 < 0.92f ? 16773320 : 16763040;
            }
            iArr[i7] = i5;
            i6 = i7 + 1;
        }
        int[] iArr2 = {8011007, 2780159, 1358024, 12729502, 3952840, 9055202};
        this.nebX = new float[6];
        this.nebY = new float[6];
        this.nebShader = new RadialGradient[6];
        this.nebR = new float[6];
        int i8 = 0;
        while (true) {
            int i9 = i8;
            if (i9 < 6) {
                this.nebX[i9] = random.nextFloat() * nebPeriod(i, i2);
                this.nebY[i9] = random.nextFloat() * nebPeriod(i, i2);
                this.nebR[i9] = (0.35f + (random.nextFloat() * 0.5f)) * Math.max(i, i2);
                int i10 = iArr2[i9 % iArr2.length];
                int iNextInt = random.nextInt(U_CARD_CLOSE) + U_MENU_BG;
                this.nebShader[i9] = new RadialGradient(0.0f, 0.0f, this.nebR[i9], new int[]{(iNextInt << U_GALAXY) | i10, i10 | ((iNextInt / 3) << U_GALAXY), 0}, new float[]{0.0f, 0.5f, 1.0f}, Shader.TileMode.CLAMP);
                i8 = i9 + 1;
            } else {
                this.vignette = new RadialGradient(i / 2.0f, i2 / 2.0f, ((float) Math.hypot(i, i2)) * 0.6f, new int[]{0, 0, -1728053248}, new float[]{0.0f, 0.6f, 1.0f}, Shader.TileMode.CLAMP);
                this.vigW = i;
                this.vigH = i2;
                return;
            }
        }
    }

    final AmbientMusic music = new AmbientMusic(getContext());
    final PcInput pc = new PcInput(this);
    final PadInput pad = new PadInput(this);
    /** what keys and controller buttons do, and the page that changes them */
    final Controls controls = new Controls(this);

    @Override // android.view.View: mouse wheel
    public boolean onGenericMotionEvent(MotionEvent e) {
        if (pc.generic(e)) {
            invalidate();
            return true;
        }
        return super.onGenericMotionEvent(e);
    }

    /** which song belongs to what's on screen: the galaxy map has its own; black hole systems have theirs */
    AmbientMusic.Song musicHere() {
        if (this.screen != 0) return AmbientMusic.DEFAULT; // title, saves, create, options
        if (civActive() && this.civView.alarmOn()) return AmbientMusic.ALERT; // world event / trouble in this system
        if (this.galaxyOpen) return AmbientMusic.GALAXY;
        return atBlackHole() ? AmbientMusic.BLACK_HOLE : AmbientMusic.DEFAULT;
    }

    /** you're in a black hole system */
    boolean atBlackHole() {
        return this.screen == 0 && this.currentSystem != null && this.galaxy != null && this.currentSystem.owner == this.galaxy
                && (this.currentSystem.kind == 7 || this.currentSystem.kind == 8);
    }

    // ---- frame pipeline: tickSimulation() -> renderWorld2D() -> renderHud2D(). The XR host calls tickSimulation() on its own
    //      fixed-rate thread and renders the world in 3D instead, so nothing in the tick may depend on a Canvas ----
    /** what the last tick prepared: a full-screen menu, the galaxy map, or a star system */
    static final int FRAME_SYSTEM = 0, FRAME_SCREEN = 1, FRAME_GALAXY = 2;
    int frameKind = FRAME_SYSTEM;
    /** platform achievements, leaderboards and co-op presence (Play Games, Meta Horizon, Discord...): a no-op by default */
    final PlatformHooks platformHooks = new PlatformHooks(this);
    final net.notaglitch.SolarSim.mods.ModsUi modsUi = new net.notaglitch.SolarSim.mods.ModsUi();
    /** what mod rules can react to */
    private final ModWatch modWatch = new ModWatch();
    private String modStateSent = "";
    /** the other players hear of it at the next tick */
    boolean modStateDue;

    /** mods act in single player and for the host of a co-op game. In Versus everyone runs their own civilization, with the
     *  mods of the host: once those are in, and once it is in space, for until then the host runs it */
    private boolean modsAct() {
        if (this.civ == null) return false;
        if (this.coop == null) return true;
        if (this.coop.host()) return !(this.coop.vsMode() && this.coop.net.dedicated);
        return this.coop.vsMode() && !this.coop.asks() && this.coop.modsReady();
    }
    /** Versus: mods have been told of this civilization */
    private boolean modsActed;

    /** what mods scheduled, and packets that stay in this game; once a tick wherever a galaxy is on screen */
    private void tickMods() {
        PlayerHooks.on.tick(this);
    }

    /** the rules of the active mods, and what they change; once a tick */
    private void modTick() {
        net.notaglitch.SolarSim.mods.ModManager mm = net.notaglitch.SolarSim.mods.ModManager.get();
        if (mm == null || this.civ == null) {
            SimHooks.leave(null);
            return;
        }
        boolean vs = this.coop != null && this.coop.vsMode(), act = modsAct();
        mm.visiting = vs && !this.coop.host();
        if (vs && this.coop.host() && (this.frame & 31) == 0) { // everyone in VS plays by the overrides its host approved
            String policy = mm.registries().policyJson(this.civ.modState);
            if (!policy.equals(modStateSent)) {
                modStateSent = policy;
                this.coop.net.broadcast("MOD_POLICY", policy, null);
            }
        }
        if (vs && !act) { // a server's own civilization is nobody's; a guest's is the host's to run until it reaches space
            if (this.coop.host()) SimHooks.commons(this, this.civ);
            else SimHooks.leave(this.civ);
            this.civ.fx.clear();
            modWatch.reset(this.civ);
            this.modsActed = false;
            return;
        }
        if (vs && !this.modsActed) modsLoaded(this.coop.takeFresh());
        this.civ.modState.vanilla = act ? this.civ.res : null;
        modWatch.poll(this.civ, (trigger, day, tech, craft, species) -> modRule(mm, act, trigger, day, tech, craft, species));
        if (act) {
            String result = this.civ.modState.modeResult;
            GameModes.tick(this.civ);
            if (vs && this.coop.host() && !result.equals(this.civ.modState.modeResult)) this.coop.vsGame.ended(this.coop.vsGame.profiles.get(VsGame.HOST));
        }
        SimHooks.tick(this, this.civ, act);
        mm.refreshEffects(this.civ.modState, this.civ.fx, act);
        if (act && !vs && this.coop != null && ((this.frame & 31) == 0 || this.modStateDue)) { // joiners are told what the mods have done
            this.modStateDue = false;
            String state = mm.stateForClients(this.civ.modState);
            if (!state.equals(modStateSent)) {
                modStateSent = state;
                this.coop.net.broadcast("MOD_STATE", state, null);
            }
        }
    }

    /** the host's mods changed this civilization: nothing of that is news to the mods here */
    void modsHeard() {
        net.notaglitch.SolarSim.mods.ModManager mm = net.notaglitch.SolarSim.mods.ModManager.get();
        if (mm != null && this.civ != null && modsAct()) mm.refreshEffects(this.civ.modState, this.civ.fx, true);
    }

    private void modRule(net.notaglitch.SolarSim.mods.ModManager mm, boolean act, String trigger, int day, String tech, String craft, String species) {
        if (act && trigger.equals("day_elapsed")) mm.applyDailyCustomResources(this.civ.modState, this.civ.colonies.size(), t -> ModGameplay.unlocked(this.civ, t));
        if (act && trigger.equals("system_explored")) {
            var event=ModGameplay.explore(this.civ,day,new java.util.Random(31L*day+this.civ.visited.hashCode()).nextDouble());
            if(event!=null)toast(event.title()+" — see Empire for choices");
        }
        if (act && trigger.equals("day_elapsed")) Quests.day(this.civ, this.galaxy, day);
        mm.fireRuleTrigger(trigger, day, tech, craft, species, this.civ.modState, act, this::toast, msg -> {
            toast(msg);
            if (this.coop != null) this.coop.everyone(msg);
        });
    }

    /** a galaxy with mods has been opened or started, or its mods have changed */
    void modsLoaded() {
        modsLoaded(false);
    }

    /** @param created the galaxy has just been made */
    void modsLoaded(boolean created) {
        net.notaglitch.SolarSim.mods.ModManager mm = net.notaglitch.SolarSim.mods.ModManager.get();
        if (mm == null || this.civ == null) return;
        boolean vs = this.coop != null && this.coop.vsMode(), act = modsAct();
        ModPeople.coming(null); // the galaxy's own mods say it from here
        mm.visiting = vs && !this.coop.host();
        this.modsActed = act;
        if (vs && !act) {
            this.civ.hooks.loaded(created); // a server's galaxy looks again at what its mods keep
            return;
        }
        this.civ.modState.vanilla = act ? this.civ.res : null;
        if (act) mm.initializeCustomResources(this.civ.modState);
        modWatch.reset(this.civ);
        modRule(mm, act, "galaxy_loaded", (int) Math.floor(this.civ.day), null, null, ModWatch.speciesId(this.civ));
        SimHooks.loaded(this, this.civ, act, created);
        mm.refreshEffects(this.civ.modState, this.civ.fx, act);
    }

    /** the host's word on what its mods have done (MOD_STATE) */
    void receiveModState(String json) {
        if (this.civ != null) {
            this.civ.modState.load(json);
            this.civ.refreshMods();
            civView.map.refresh();
        }
    }

    /** a server's mods are in: what they say about starting up */
    void serverModsReady() {
        modsLoaded(this.coop != null && this.coop.vsMode() && modsAct() && this.coop.takeFresh());
    }

    boolean modsAvailable() {
        return net.notaglitch.SolarSim.mods.ModManager.get() != null;
    }

    private void openMods() {
        modsUi.openManager(null);
    }

    private void openWorldMods() {
        net.notaglitch.SolarSim.mods.ModManager mm = net.notaglitch.SolarSim.mods.ModManager.get();
        if (mm == null) return;
        final int slot = this.currentSlot;
        final java.util.Set<String> before = mm.savedModsForSlot(slot);
        modsUi.openWorldPicker(slot, () -> {
            if (this.currentSlot != slot || before.equals(mm.savedModsForSlot(slot))) return;
            mm.activateForWorldSlot(slot);
            modsLoaded();
            if (this.coop != null && this.coop.host()) this.coop.share.changed();
        });
    }

    /** the screen mods were last told of */
    private int modScreen;
    private final ModScreen.View modView = new ModScreen.View() {
        @Override public int screen() { return SimView.this.screen; }
        @Override public float width() { return getWidth(); }
        @Override public float height() { return getHeight(); }
        @Override public float density() { return SimView.this.dp; }
        @Override public void toast(String message) { SimView.this.toast(message); }
        @Override public String current() { return modCurrent(); }
        @Override public boolean go(String screen) { return modGo(screen); }
        @Override public boolean map(String body) { return SimView.this.screen == 0 && civActive() && civView.map.open(body); }
        @Override public boolean visit(String body, String city, String building) {
            if (SimView.this.screen != 0 || !civActive() || worldLoad != null || commanderView.open || socialMenu || gamePausePlayers) return false;
            if (!civView.map.visit(body, city, building)) return false;
            closeGamePauseMenu(); // it would lie over the place
            SimView.this.galaxyOpen = false;
            return true;
        }
        @Override public boolean press(String item) { return modPress(item); }
        @Override public void back() { onBack(); }
        @Override public void prompt(String title, String initial, java.util.function.Consumer<String> done) {
            SimView.this.showPrompt(title, initial, TextPrompt.TEXT, done::accept);
        }
        @Override public RectF insets() { return SimView.this.host == null ? null : SimView.this.host.safeInsets(); }
        @Override public float uiScale() { return UI_SCALE_FACTORS[SimView.this.uiScale]; }
        @Override public boolean reduceMotion() { return SimView.this.reduceMotion; }
        @Override public boolean highContrast() { return SimView.this.highContrast; }
        @Override public int using() { return SimView.this.controls.mode; }
        @Override public void theme(int[] colors) {
            SolarSimTheme.apply(colors);
            SimView.this.topGradH = -1.0f;
        }
    };

    /** Options: no mod screen slides or fades in, and mod screens are black, white and yellow */
    boolean reduceMotion, highContrast;
    /** the mods page was open, or the game has just started: the title screen's mods may have to change */
    private boolean menuModsDue = true;

    static final String[] MOD_TABS = {"EMPIRE", "FLEET", "SUPPLY", "RESEARCH", "DIPLOMACY"}; // CivView.TAB_O's order

    /** the SDK's name for what is showing. SUBMENU: something no mod may cover */
    private String modCurrent() {
        if (worldLoad != null || modsUi.open || commanderView.open || bench.running || bench.showingResults() || nativeMessagesOpen || socialMenu || vsSetup || upgradeSlot >= 0 || modsMissingFor != null)
            return "SUBMENU";
        switch (this.screen) {
            case 1: return newChoice || singleMenu || multiMenu || hostMenu || serverMenu || relayMenu || addressMenu || rosterMenu ? "SUBMENU" : "TITLE";
            case 2: return "CREATE";
            case 3: return "SAVES";
            case 4: return showKeys || showCredits ? "SUBMENU" : "OPTIONS";
            case SCREEN_GUIDE: return "GUIDE";
        }
        if (gamePauseMenu) return gamePausePlayers ? "SUBMENU" : "PAUSE";
        if (menuOpen || helpOpen) return "SUBMENU";
        if (civActive() && civView.picker.open()) return "SUBMENU";
        if (galaxyOpen) return "GALAXY";
        if (!civActive() || civView.overlay == CivView.O_NONE) return "GAME";
        if (civView.detail != null) return "SUBMENU";
        if (civView.overlay == CivView.O_GOALS) return "GOALS";
        for (int i = 0; i < MOD_TABS.length; i++) if (CivView.TAB_O[i] == civView.overlay) return MOD_TABS[i];
        return "SUBMENU";
    }

    private boolean modGo(String to) {
        String from = modCurrent();
        if (from.equals("SUBMENU")) return false;
        if (from.equals(to)) return true;
        if (this.screen == 1) {
            switch (to) {
                case "SAVES": onScreenUi(U_T_SAVES); return true;
                case "OPTIONS": onScreenUi(U_T_OPTIONS); return true;
                case "CREATE": openCreate(); return true;
                default: return false;
            }
        }
        if (this.screen != 0) { // only back to where it was opened from
            boolean game = this.screen == SCREEN_GUIDE || (this.screen == 4 && gamePauseReturnFromOptions) || (this.screen == 2 && this.createBack == 0);
            if (!to.equals(game ? "GAME" : "TITLE")) return false;
            onBack();
            if (game) closeGamePauseMenu();
            return true;
        }
        int tab = java.util.Arrays.asList(MOD_TABS).indexOf(to);
        if ((tab >= 0 || to.equals("GOALS")) && !civActive()) return false;
        switch (to) {
            case "TITLE": case "SAVES": case "CREATE": case "SUBMENU": return false;
            case "PAUSE": openGamePauseMenu(); return true;
            case "OPTIONS": openGameOptionsFromPause(); return true;
        }
        closeGamePauseMenu();
        if (to.equals("GUIDE")) openGuide();
        else if (to.equals("GALAXY")) openGalaxy();
        else {
            this.galaxyOpen = false;
            if (tab >= 0) civView.openTab(tab);
            else if (civActive()) civView.openOverlay(to.equals("GOALS") ? CivView.O_GOALS : CivView.O_NONE);
        }
        return true;
    }

    private boolean modPress(String item) {
        String at = modCurrent();
        if (item.startsWith("TITLE_")) {
            if (!at.equals("TITLE")) return false;
            boolean hasAch = platformHooks.services().hasAchievementsUi();
            boolean hasLb = platformHooks.services().hasLeaderboardsUi();
            switch (item) {
                case "TITLE_SINGLEPLAYER": onScreenUi(U_T_NEW); return true;
                case "TITLE_MULTIPLAYER": onScreenUi(U_T_MULTI); return true;
                case "TITLE_OPTIONS": onScreenUi(U_T_OPTIONS); return true;
                case "TITLE_MODS": onScreenUi(U_T_MODS); return true;
                case "TITLE_QUIT": onScreenUi(U_T_QUIT); return true;
                case "TITLE_ACHIEVEMENTS": if (hasAch) onScreenUi(U_T_ACHIEVEMENTS); return hasAch;
                case "TITLE_LEADERBOARDS": if (hasLb) onScreenUi(U_T_LEADERBOARDS); return hasLb;
                default: return false;
            }
        }
        if (item.startsWith("PAUSE_")) {
            if (!at.equals("PAUSE")) return false;
            for (int i = 0; i < vanillaPauseActions(); i++) if (item.equals(gamePauseItem(i))) {
                gamePauseAction(i);
                return true;
            }
            return false;
        }
        int tab = item.startsWith("TAB_") ? java.util.Arrays.asList(MOD_TABS).indexOf(item.substring(4)) : -1;
        return tab >= 0 && this.screen == 0 && !at.equals("SUBMENU") && modGo(MOD_TABS[tab]);
    }

    /** mods' buttons in the game's menus: one id for each place in the list, whichever menu is open */
    static final int U_MOD_MENU = 930000, MAX_MOD_MENU = 6;

    static java.util.List<ModScreen.Entry> modEntries(String menu) {
        java.util.List<ModScreen.Entry> all = ModScreen.entries(menu);
        return all.size() > MAX_MOD_MENU ? all.subList(0, MAX_MOD_MENU) : all;
    }

    static void pressModEntry(String menu, int i) {
        java.util.List<ModScreen.Entry> all = modEntries(menu);
        if (i >= 0 && i < all.size()) all.get(i).press().run();
    }

    /** the frame meter behind the FPS counter, and the benchmark run */
    final Benchmark bench = new Benchmark();
    /** Options: show the FPS counter */
    boolean showFps;

    /** the host: after every frame */
    Runnable afterFrame;

    @Override // android.view.View
    protected void onDraw(Canvas canvas) {
        long frameStart = Benchmark.now();
        if (bench.running) bench.drive(this);
        tickSimulation();
        renderWorld2D(canvas);
        renderHud2D(canvas);
        if (prompt != null) prompt.draw(canvas);
        pad.draw(canvas);
        bench.frame(frameStart, Benchmark.now());
        bench.after(this);
        if (bench.running || bench.showingResults()) bench.draw(this, canvas);
        else if (this.showFps) bench.drawCounter(this, canvas);
        if (afterFrame != null) afterFrame.run();
        if (this.running) {
            postInvalidateOnAnimation();
        }
    }

    /** one frame of game state: co-op, music, physics, civilization, events and the camera. Draws nothing. Returns frameKind */
    /** a world of any system: the one that is there, or one made just as it would be if someone went there */
    Body bodyOf(int sys, String name) {
        if (this.currentSystem != null && this.currentSystem.index == sys) return civView.find(name);
        if (this.galaxy == null || sys < 0 || sys >= this.galaxy.systems.size()) return null;
        Galaxy.StarSys s = this.galaxy.systems.get(sys);
        for (Galaxy.Planet p : s.planets) {
            Body b = null;
            if (p.name.equals(name)) b = new Body(p.name, 0, 0, 0, 0, p.m, p.color, false).type(p.type);
            for (Galaxy.Moon m : p.moons) if (m.name.equals(name)) b = new Body(m.name, 0, 0, 0, 0, m.m, m.color, false).type(m.type);
            if (b == null) continue;
            b.seed = Body.worldSeed(s.seed, name);
            b.magnetar = s.hz == Hazard.MAGNETAR;
            return b;
        }
        return null;
    }

    /** the time before space travel: only its own clock runs, and the map of the homeworld is the whole game */
    private long homeAt;
    private int homeSaves;
    private int homeFrame() {
        this.galaxyOpen = false;
        civView.civ = this.civ;
        if (this.galaxy != null && (this.currentSystem == null || this.currentSystem.index != this.civ.homeSys)) loadSystem(this.galaxy.systems.get(this.civ.homeSys));
        long now = android.os.SystemClock.uptimeMillis();
        double dt = this.homeAt == 0 ? 0 : Math.max(0, Math.min(250, now - this.homeAt)) / 1000.0;
        this.homeAt = now;
        this.civ.galaxyRef = this.galaxy;
        this.wasHome = true;
        boolean vs = this.coop != null && this.coop.vsMode();
        // guests see what the host tells them. A server's own civilization in Versus is nobody's, and in co-op it waits for company
        boolean runs = this.coop == null || this.coop.host() && !(this.coop.net.dedicated && (vs || this.coop.net.players() == 0));
        if (this.coop != null) tickMods();
        PlanetMap m = PlanetMap.of(this.renderer, civView.find(this.civ.homeBody));
        if (m != null) Homeland.look(m); // a Versus host may have looked at another player's people since
        if (!this.paused) {
            this.spinClock += Math.min(0.32, dt * speed());
            if (vs && this.coop.vsGame != null && this.coop.vsGame.spaceOpen()) advance(); // for those who are in space already
            if (runs) {
                int age = this.civ.modState.home.age;
                this.civ.modState.vanilla = this.civ.res;
                Homeland.frame(this.civ, this.galaxy, m, dt * speed());
                if (!Homeland.on(this.civ)) {
                    leaveHome();
                    saveGame();
                    if (vs) this.coop.vsGame.inSpace(this.coop.vsGame.profiles.get(VsGame.HOST));
                    return this.frameKind = FRAME_SCREEN;
                }
                if (age != this.civ.modState.home.age || ++this.homeSaves >= 3600) {
                    this.homeSaves = 0;
                    saveGame();
                }
            }
        }
        civView.homeFrame();
        return this.frameKind = FRAME_SYSTEM;
    }

    private boolean wasHome;
    /** space travel has begun: the usual screens are back */
    private void leaveHome() {
        this.wasHome = false;
        this.homeAt = 0;
        civView.map.close();
        civView.overlay = CivView.O_NONE;
        this.selected = civView.find(this.civ.homeBody);
    }

    int tickSimulation() {
        this.frame++;
        ModScreen.attach(modView);
        if (this.modScreen != this.screen) {
            int from = this.modScreen;
            this.modScreen = this.screen;
            if (this.screen == 1) this.menuModsDue = true;
            ModScreen.screenChanged(from, this.screen);
        }
        if (modsUi.open) this.menuModsDue = true;
        else if (this.menuModsDue && this.screen == 1 && !hasLiveCoop() && this.worldLoad == null) {
            this.menuModsDue = false;
            ModScreen.menuMods();
        }
        ModScreen.tick();
        long real = android.os.SystemClock.uptimeMillis();
        if (!this.paused) {
            if (this.playReal >= 0) this.playMs += real - this.playReal;
            this.playFrame++;
        }
        this.playReal = real;
        cloud.poll();
        if (this.coop != null) this.coop.poll();
        if (this.running) {
            music.update(musicHere());
            pc.tick();
            pad.tick();
            if (this.screen == 0 && System.currentTimeMillis() >= this.guideScanAt) {
                this.guideScanAt = System.currentTimeMillis() + 1000;
                guideScan();
            }
        }
        if (!bench.running) platformHooks.tick(); // a benchmark galaxy earns nothing
        if (!bench.running && this.worldLoad == null) modTick();
        if (this.worldLoad != null) {
            this.worldLoad.tick(this);
            if (this.worldLoad != null) return this.frameKind = FRAME_SCREEN;
        }
        offerCommander();
        if (this.screen != 0) {
            if (hasLiveCoop() && civActive() && Homeland.on(this.civ)) homeFrame();
            else if (hasLiveCoop()) {
                advance();
                if (civActive()) {
                    civView.civ = this.civ;
                    civView.frame();
                }
                if (this.selected != null && !this.selected.alive) {
                    this.selected = null;
                }
            }
            return this.frameKind = FRAME_SCREEN;
        }
        if (civActive() && Homeland.on(this.civ)) return homeFrame();
        if (this.wasHome && civActive()) leaveHome(); // the host's people have reached space
        this.homeAt = 0;
        if (this.galaxyOpen) {
            if (this.aimBody != null && !this.aimBody.alive) {
                cancelAim();
            }
            advance();
            tickMods();
            if (this.selected != null && !this.selected.alive) {
                this.selected = null;
            }
            announceEvents();
            return this.frameKind = FRAME_GALAXY;
        }
        if (this.aimBody != null && !this.aimBody.alive) {
            cancelAim();
        }
        advance();
        tickMods();
        if (civActive()) {
            civView.civ = this.civ;
            civView.frame();
        }
        if (this.selected != null && !this.selected.alive) {
            this.selected = null;
        }
        announceEvents();
        updateShocks();
        updateMoonDiscs();
        updateStorms();
        emitWind();
        if (this.windStar != null && !this.windStar.alive) {
            this.windStar = null;
        }
        if (!this.follow) {
            this.followTarget = null;
        } else if (this.selected != null) {
            this.followTarget = this.selected;
        } else if (this.followTarget != null && (!this.followTarget.alive || !this.bodies.contains(this.followTarget))) {
            this.followTarget = null;
        }
        if (this.follow && civView.mode != 0 && civView.trackOn && civActive()) {
            this.panFrames = 0;
        } else if (this.follow) {
            Body bodyHeaviest = this.selected != null ? this.selected : this.followTarget != null ? this.followTarget : heaviest();
            if (bodyHeaviest != null) {
                double d = bodyHeaviest == this.selected ? ((double) this.viewOffX) / this.zoom : 0.0d;
                double d2 = bodyHeaviest == this.selected ? ((double) this.viewOffY) / this.zoom : 0.0d;
                this.camX = bodyHeaviest.x - d;
                this.camY = bodyHeaviest.y - d2;
            }
            this.panFrames = 0;
        } else if (this.panFrames > 0 && this.selected != null) {
            this.camX += ((this.selected.x - (((double) this.viewOffX) / this.zoom)) - this.camX) * 0.2d;
            this.camY += ((this.selected.y - (((double) this.viewOffY) / this.zoom)) - this.camY) * 0.2d;
            this.panFrames--;
        }
        if (this.spawnAim && placing()) {
            updatePlacement(false);
        }
        return this.frameKind = FRAME_SYSTEM;
    }

    /** the world under the HUD: the star system, or the whole galaxy map (which draws its own overlays) */
    void renderWorld2D(Canvas canvas) {
        if (this.frameKind != FRAME_GALAXY) MapLayer.idle();
        if (this.frameKind == FRAME_SCREEN) return;
        if (this.frameKind == FRAME_GALAXY) {
            MapLayer.beginFrame();
            drawGalaxy(canvas);
            return;
        }
        canvas.drawColor(-16579573);
        if (civActive() && civView.overlay == CivView.O_MAP || Homeland.on(this.civ)) return; // the planet map covers it all
        drawBackground(canvas, -16579573);
        if (civActive()) civView.drawNebulaTint(canvas); // inside a nebula: its glow behind everything
        drawRemnants(canvas);
        drawLocalWormhole(canvas);
        drawMoonDiscs(canvas);
        if (civActive()) {
            civView.drawNebulaLocal(canvas);
        }
        if (this.trails) {
            drawTrails(canvas);
        }
        drawParticles(canvas);
        drawStormsBack(canvas);
        if (civActive()) {
            civView.drawBehindBodies(canvas);
        }
        drawBodies(canvas);
        drawStormsFront(canvas);
        if (civActive()) {
            civView.drawWorld(canvas);
        }
        drawShocks(canvas);
        drawBlasts(canvas);
        drawEffects(canvas);
        drawWell(canvas);
        drawAim(canvas);
        ModScreen.drawSystem(canvas, getWidth(), getHeight(), this.currentSystem == null ? -1 : this.currentSystem.index);
        if (this.vignette != null) {
            this.paint.setStyle(Paint.Style.FILL);
            drawVignette(canvas, getWidth(), getHeight());
        }
    }

    /** menus, panels and cards: what the XR host shows on its flat HUD panel */
    void renderHud2D(Canvas canvas) {
        renderMenus(canvas);
        ModSound.tick();
        var art = CivView.art();
        if (art == null) return;
        long now = System.nanoTime();
        art.density(this.dp);
        art.frame(canvas, this.modFrameAt == 0 ? 0 : Math.min(0.1f, (now - this.modFrameAt) / 1e9f));
        this.modFrameAt = now;
    }

    private long modFrameAt;

    /** The screen's real edges, which the scenery and backdrops of its pages reach. Only the console version lays its pages out in a safe area. */
    float edgeL() { return 0; }
    float edgeT() { return 0; }
    float edgeR() { return getWidth(); }
    float edgeB() { return getHeight(); }
    /** What lies behind a page or dialog covers the whole screen. */
    void fillScreen(Canvas c, Paint p) { c.drawRect(edgeL(), edgeT(), edgeR(), edgeB(), p); }
    void drawFullWidthHeader(Canvas c, float height, Paint p) { c.drawRect(0, 0, getWidth(), height, p); }

    private void renderMenus(Canvas canvas) {
        net.notaglitch.SolarSim.mods.ModCanvasBridge.edgeL = edgeL();
        net.notaglitch.SolarSim.mods.ModCanvasBridge.edgeT = edgeT();
        net.notaglitch.SolarSim.mods.ModCanvasBridge.edgeR = edgeR();
        net.notaglitch.SolarSim.mods.ModCanvasBridge.edgeB = edgeB();
        if (this.frameKind == FRAME_SCREEN) {
            drawScreen(canvas);
            drawModSurface(canvas);
            if (modsUi.open) modsUi.draw(canvas, getWidth(), getHeight(), this.dp);
            if (commanderView.open) commanderView.draw(canvas, getWidth(), getHeight(), this.dp);
            return;
        }
        if (this.frameKind == FRAME_GALAXY) {
            ModScreen.drawGalaxy(canvas, getWidth(), getHeight(), (float) this.gcx, (float) this.gcy, (float) this.gzoom);
            if(nativeMessagesOpen) drawNativeMessages(canvas);
            else if(gamePauseMenu) drawGamePauseMenu(canvas);
            drawModSurface(canvas);
            if (modsUi.open) modsUi.draw(canvas, getWidth(), getHeight(), this.dp);
            if (commanderView.open) commanderView.draw(canvas, getWidth(), getHeight(), this.dp);
            return; // drawGalaxy() already drew the map's own panels
        }
        if (civActive() && !this.menuOpen) {
            civView.drawUi(canvas);
        } else {
            if (!civActive()) this.viewShiftX = 0;
            drawUi(canvas);
        }
        ModScreen.drawHud(canvas, getWidth(), getHeight(), this.dp, !this.menuOpen && !this.helpOpen && !gamePauseMenu && !nativeMessagesOpen
                && (!civActive() || civView.overlay == CivView.O_NONE));
        if (nativeMessagesOpen) drawNativeMessages(canvas);
        else if (gamePauseMenu) drawGamePauseMenu(canvas);
        drawModSurface(canvas);
        if (modsUi.open) modsUi.draw(canvas, getWidth(), getHeight(), this.dp);
        if (commanderView.open) commanderView.draw(canvas, getWidth(), getHeight(), this.dp);
    }

    /** a mod's screen or dialog over the game's, with the messages it would hide on top again */
    private void drawModSurface(Canvas canvas) {
        if (!ModScreen.surface()) return;
        ModScreen.drawSurface(canvas, getWidth(), getHeight(), this.dp);
        drawToasts(canvas);
    }

    /** the background nebulae: they only slide (a slow parallax) and repeat every nebPeriod, so they are drawn once into a
     *  small repeating tile over the background colour, at 1/NEB_DOWN of the screen's resolution (they are soft gradients, so
     *  nothing is lost), and the screen is filled from it. The gradients were redrawn every frame, overlapping */
    static boolean nebTileOn = true;
    static final int NEB_DOWN = 8;
    android.graphics.Bitmap nebTile;
    int nebTileBg, nebTileW, nebTileH;
    android.graphics.BitmapShader nebTileShader;
    final android.graphics.Matrix nebTileM = new android.graphics.Matrix();
    final Paint nebTilePaint = new Paint(Paint.FILTER_BITMAP_FLAG);

    boolean drawNebTile(Canvas canvas, int bg, int width, int height, float period, float f, float f2) {
        if (width <= 0 || height <= 0 || this.nebShader == null || this.nebShader[0] == null) return false;
        int t = Math.max(8, (int) Math.ceil(period / NEB_DOWN));
        float sc = period / t;
        if (this.nebTile == null || this.nebTileBg != bg || this.nebTileW != width || this.nebTileH != height || this.nebTile.getWidth() != t) {
            if (this.nebTile != null) this.nebTile.recycle();
            this.nebTile = android.graphics.Bitmap.createBitmap(t, t, android.graphics.Bitmap.Config.ARGB_8888);
            Canvas tc = new Canvas(this.nebTile);
            tc.drawColor(bg);
            tc.scale(1 / sc, 1 / sc);
            Paint np = new Paint(Paint.ANTI_ALIAS_FLAG);
            np.setStyle(Paint.Style.FILL);
            np.setColor(0xFF000000);
            for (int k = 0; k < 6; k++)
                for (int a = -1; a <= 1; a++)
                    for (int b = -1; b <= 1; b++) {
                        float x = this.nebX[k] + a * period, y = this.nebY[k] + b * period, r = this.nebR[k];
                        if (x + r < 0 || y + r < 0 || x - r > period || y - r > period) continue;
                        tc.save();
                        tc.translate(x, y);
                        np.setShader(this.nebShader[k]);
                        tc.drawCircle(0.0f, 0.0f, r, np);
                        tc.restore();
                    }
            this.nebTileShader = new android.graphics.BitmapShader(this.nebTile, Shader.TileMode.REPEAT, Shader.TileMode.REPEAT);
            this.nebTileBg = bg;
            this.nebTileW = width;
            this.nebTileH = height;
        }
        this.nebTileM.setScale(sc, sc);
        this.nebTileM.postTranslate(-mod(f, period), -mod(f2, period));
        this.nebTileShader.setLocalMatrix(this.nebTileM);
        this.nebTilePaint.setShader(this.nebTileShader);
        canvas.drawRect(0.0f, 0.0f, width, height, this.nebTilePaint);
        return true;
    }

    void drawBackground(Canvas canvas) {
        drawBackground(canvas, -16579573);
    }

    /** bg: the colour the screen was just cleared to (the nebula tile is drawn over it) */
    void drawBackground(Canvas canvas, int bg) {
        if (this.bgStars != null) {
            int width = getWidth();
            int height = getHeight();
            this.paint.setStyle(Paint.Style.FILL);
            float f = (float) (this.camX * this.zoom * 0.015d);
            float f2 = (float) (this.camY * this.zoom * 0.015d);
            float fNebPeriod = nebPeriod(width, height);
            if (nebTileOn && drawNebTile(canvas, bg, width, height, fNebPeriod, f, f2)) {
                // drawn from the stored tile
            } else {
            int i = 0;
            while (true) {
                int i2 = i;
                if (i2 >= 6) {
                    break;
                }
                float fMod = mod(this.nebX[i2] - f, fNebPeriod);
                float fMod2 = mod(this.nebY[i2] - f2, fNebPeriod);
                int i3 = -1;
                while (true) {
                    int i4 = i3;
                    if (i4 <= 1) {
                        for (int i5 = -1; i5 <= 1; i5++) {
                            float f3 = (i4 * fNebPeriod) + fMod;
                            float f4 = (i5 * fNebPeriod) + fMod2;
                            float f5 = this.nebR[i2];
                            if (f3 + f5 >= 0.0f && f4 + f5 >= 0.0f && f3 - f5 <= width && f4 - f5 <= height) {
                                canvas.save();
                                canvas.translate(f3, f4);
                                this.paint.setShader(this.nebShader[i2]);
                                canvas.drawCircle(0.0f, 0.0f, f5, this.paint);
                                canvas.restore();
                            }
                        }
                        i3 = i4 + 1;
                    } else { break; }
                }
                i = i2 + 1;
            }
            }
            this.paint.setShader(null);
            float f6 = (float) (this.camX * this.zoom * 0.05d);
            float f7 = (float) (this.camY * this.zoom * 0.05d);
            float f8 = 0.03f * this.frame;
            for (int i6 = 0; i6 < BG_STARS; i6++) {
                float fMod3 = mod(this.bgStars[i6 * 4] - f6, width * 2) - (width / 2.0f);
                float fMod4 = mod(this.bgStars[(i6 * 4) + 1] - f7, height * 2) - (height / 2.0f);
                if (fMod3 >= 0.0f && fMod4 >= 0.0f && fMod3 <= width && fMod4 <= height) {
                    float f9 = this.bgStars[(i6 * 4) + 2];
                    float fSin = 0.88f + (0.12f * ((float) Math.sin((0.35f * f8) + this.bgStars[(i6 * 4) + 3])));
                    int i7 = this.bgStarCol[i6];
                    if (f9 > 1.4f) {
                        this.paint.setColor((((int) (40.0f * fSin)) << U_GALAXY) | i7);
                        canvas.drawCircle(fMod3, fMod4, this.dp * f9 * 2.2f, this.paint);
                    }
                    float f10 = f9 * this.dp * 0.65f;
                    this.paint.setColor((((int) ((fSin * 210.0f) * Math.min(1.0f, f10 / 1.2f))) << U_GALAXY) | i7);
                    canvas.drawCircle(fMod3, fMod4, Math.max(f10, 1.2f), this.paint);
                }
            }
        }
    }

    final android.graphics.Path trailPath = new android.graphics.Path();
    float[] trailPts = new float[2 * (Body.TRAIL + 1)];

    /** trails as smooth curves (Catmull-Rom through the samples, ending at the body), fading and thinning toward the tail */
    void drawTrails(Canvas canvas) {
        this.trailPaint.setStrokeCap(Paint.Cap.ROUND);
        this.trailPaint.setStrokeJoin(Paint.Join.ROUND);
        this.trailPaint.setStyle(Paint.Style.STROKE);
        float[] P = trailPts;
        for (Body body : this.bodies) {
            int cnt = body.trailCount;
            if (cnt < 2 || (body.debris && body.m < 0.3d && body.ptype != 9)) continue;
            if (body.moon && this.zoom < WIND_A) continue;
            int start = ((body.trailHead - cnt) + Body.TRAIL) % Body.TRAIL;
            int n = 0;
            for (int k = 0; k < cnt; k++) {
                int q = (start + k) % Body.TRAIL;
                P[2 * n] = wx(body.trail[q * 2]);
                P[2 * n + 1] = wy(body.trail[q * 2 + 1]);
                n++;
            }
            P[2 * n] = wx(body.x);
            P[2 * n + 1] = wy(body.y);
            n++;
            boolean faint = body.moon || body.debris;
            // fades in from the tail in many short bands of one width: butt ends, so the joins don't bead up
            int bands = Math.max(2, Math.min(14, n / 2));
            float w0 = (faint ? 0.8f : 1.15f) * this.dp;
            int col = body.color & 16777215;
            this.trailPaint.setStrokeCap(Paint.Cap.BUTT);
            for (int band = 0; band < bands; band++) {
                int s0 = (n - 1) * band / bands, s1 = (n - 1) * (band + 1) / bands;
                if (s1 <= s0) continue;
                trailPath.reset();
                trailPath.moveTo(P[2 * s0], P[2 * s0 + 1]);
                for (int j = s0; j < s1; j++) {
                    int a = Math.max(0, j - 1), d = Math.min(n - 1, j + 2);
                    float x1 = P[2 * j], y1 = P[2 * j + 1], x2 = P[2 * j + 2], y2 = P[2 * j + 3];
                    trailPath.cubicTo(x1 + (x2 - P[2 * a]) / 6f, y1 + (y2 - P[2 * a + 1]) / 6f,
                            x2 - (P[2 * d] - x1) / 6f, y2 - (P[2 * d + 1] - y1) / 6f, x2, y2);
                }
                float f = (band + 0.5f) / bands;
                float fa = f * f * (3 - 2 * f); // smooth in, no step at the tail
                if (!faint && f > 0.6f) { // a soft glow along the newest part
                    float g = (f - 0.6f) / 0.4f;
                    this.trailPaint.setStrokeWidth(w0 * 3.2f);
                    this.trailPaint.setColor(col | (((int) (26 * g * g)) << 24));
                    canvas.drawPath(trailPath, this.trailPaint);
                }
                this.trailPaint.setStrokeWidth(w0 * (0.55f + 0.45f * f));
                this.trailPaint.setColor(col | (((int) ((faint ? 95 : 175) * fa)) << 24));
                canvas.drawPath(trailPath, this.trailPaint);
            }
        }
        this.trailPaint.setStrokeCap(Paint.Cap.ROUND);
    }

    void drawParticles(Canvas canvas) {
        this.paint.setStyle(Paint.Style.FILL);
        int width = getWidth();
        int height = getHeight();
        float fMin = this.dp * Math.min(Math.max(1.0f, (float) (0.35d * this.zoom)), 3.0f);
        for (int i = 0; i < this.pCount; i++) {
            float fWx = wx(this.px[i]);
            float fWy = wy(this.py[i]);
            if (fWx >= -10.0f && fWy >= -10.0f && fWx <= width + 10 && fWy <= height + 10) {
                float f = this.plife[i] / this.pmax[i];
                int i2 = this.pcol[i] & 16777215;
                int i3 = this.pcol[i] >>> U_GALAXY;
                if (i3 < 255) {
                    this.paint.setColor((((int) (Math.min(1.0f, f * 2.0f) * i3)) << U_GALAXY) | i2);
                    canvas.drawCircle(fWx, fWy, 0.8f * fMin, this.paint);
                } else {
                    if (f > 0.55f) {
                        this.paint.setColor((((int) (((f - 0.55f) / 0.45f) * 70.0f)) << U_GALAXY) | (this.pcool[i] ? 0xA8C8FF : 16756832)); // a hot glow: orange, or blue for a cool spark
                        canvas.drawCircle(fWx, fWy, 3.0f * fMin, this.paint);
                    }
                    this.paint.setColor(i2 | (((int) (235.0f * Math.min(1.0f, 1.5f * f))) << U_GALAXY));
                    canvas.drawCircle(fWx, fWy, ((f * 0.4f) + 0.6f) * fMin, this.paint);
                }
            }
        }
    }

    /** the clock worlds turn by (continents, clouds, and what's built on them): game time, so it stops when paused */
    double surfaceSpinT() {
        return this.spinClock * 6.25d;
    }

    Body lightSource(Body body) {
        Body body2 = null;
        double d = 0.0d;
        for (Body body3 : this.stars) {
            if (body3 != body) {
                double d2 = body3.m / ((((body3.x - body.x) * (body3.x - body.x)) + ((body3.y - body.y) * (body3.y - body.y))) + G);
                if (d2 <= d) {
                    d2 = d;
                    body3 = body2;
                }
                d = d2;
                body2 = body3;
            }
        }
        return body2;
    }

    final ArrayList<Body> drawOrder = new ArrayList<>();
    static int drawLayer(Body b) {
        if (b.star) return 0;
        if (b.debris || b.ptype == 9) return 1;
        if (b.craft != 0) return 4;
        return b.moon ? 3 : 2;
    }
    static final java.util.Comparator<Body> DRAW_ORDER = new java.util.Comparator<Body>() {
        public int compare(Body a, Body b) {
            int la = drawLayer(a), lb = drawLayer(b);
            if (la != lb) return la - lb;
            return la == 2 ? Double.compare(b.m, a.m) : 0;
        }
    };

    void drawBodies(Canvas canvas) {
        float fMax;
        Body bodyLightSource;
        int width = getWidth();
        int height = getHeight();
        this.stars.clear();
        for (Body body : this.bodies) {
            if (body.star && !body.blackHole) {
                this.stars.add(body);
            }
        }
        for (Body body2 : this.bodies) {
            if (body2.ptype == 9 && !body2.star) {
                float fWx = wx(body2.x);
                float fWy = wy(body2.y);
                if (fWx >= (-200.0f) * this.dp && fWy >= (-200.0f) * this.dp && fWx <= width + (200.0f * this.dp) && fWy <= height + (200.0f * this.dp) && (bodyLightSource = lightSource(body2)) != null) {
                    double d = bodyLightSource.x - body2.x;
                    double d2 = bodyLightSource.y - body2.y;
                    double d3 = (d * d) + (d2 * d2) + G;
                    double dSqrt = Math.sqrt(d3);
                    this.renderer.drawCometTail(canvas, body2, fWx, fWy, screenRadius(body2), (float) (d / dSqrt), (float) (d2 / dSqrt), bodyLightSource.m / d3, (float) (body2.vx - bodyLightSource.vx), (float) (body2.vy - bodyLightSource.vy));
                }
            }
        }
        // visitors (comets and interstellar objects): kept quiet so they don't clutter the system. A faint short name to
        // follow them by (the full name is on their card), a soft dot when they're too small to see, and the spinning
        // marker ring only on the one you've selected
        for (Body vb : this.bodies) {
            if (vb.impactor == 0 || !vb.alive) continue;
            float vx0 = wx(vb.x), vy0 = wy(vb.y);
            if (vx0 < -50 || vy0 < -50 || vx0 > width + 50 || vy0 > height + 50) continue;
            int vc = vb.impactor == 1 ? 0x9FE6FF : 0xFFC27A;
            float sr = screenRadius(vb), rr = Math.max(sr + 7 * this.dp, 11 * this.dp);
            if (sr < 1.5f * this.dp) {
                this.paint.setStyle(Paint.Style.FILL);
                this.paint.setColor(0x30000000 | vc);
                canvas.drawCircle(vx0, vy0, 3.5f * this.dp, this.paint);
                this.paint.setColor(0xB0000000 | vc);
                canvas.drawCircle(vx0, vy0, 1.3f * this.dp, this.paint);
            }
            boolean sel = vb == this.selected;
            if (sel) {
                this.paint.setStyle(Paint.Style.STROKE);
                this.paint.setStrokeWidth(1.3f * this.dp);
                this.paint.setColor(0xAA000000 | vc);
                for (int q = 0; q < 4; q++) canvas.drawArc(vx0 - rr, vy0 - rr, vx0 + rr, vy0 + rr, q * 90 + 15 + (float) (this.spinClock * 20 % 90), 60, false, this.paint);
            }
            this.paint.setStyle(Paint.Style.FILL);
            this.text.setTextAlign(Paint.Align.LEFT);
            this.text.setTextSize((sel ? 10 : 9) * this.dp);
            this.text.setColor((sel ? 0xCC000000 : 0x70000000) | vc);
            String vn = sel ? vb.name : visitorShortName(vb.name);
            canvas.drawText(vn, vx0 + (sel ? rr : Math.max(sr, 3.5f * this.dp)) + 4 * this.dp, vy0 + 3 * this.dp, this.text);
        }
        // zoomed out: faint orbit rings for the planets, so the layout reads at a glance
        if (this.zoom < 3.0d) {
            Body sun = anchorBody();
            if (sun != null && sun.star) {
                float sx = wx(sun.x), sy = wy(sun.y);
                this.paint.setStyle(Paint.Style.STROKE);
                this.paint.setStrokeWidth(1.0f * this.dp);
                int a = (int) (34 * Math.min(1.0d, (3.0d - this.zoom) / 1.5d));
                this.paint.setColor((a << 24) | 0xFFFFFF);
                for (Body ob : this.bodies) {
                    if (!ob.alive || ob.star || ob.moon || ob.debris || ob.craft != 0 || ob.impactor != 0 || ob.ptype == 9) continue;
                    float rr = (float) (Math.hypot(ob.x - sun.x, ob.y - sun.y) * this.zoom);
                    if (rr < 6 * this.dp) continue;
                    canvas.drawCircle(sx, sy, rr, this.paint);
                }
                this.paint.setStyle(Paint.Style.FILL);
                // an asteroid belt reads as a faint band: from its inner to its outer rocks (the middle 80%)
                beltD.clear();
                for (Body ob : this.bodies) if (ob.alive && ob.debris && "Asteroid".equals(ob.name)) beltD.add(Math.hypot(ob.x - sun.x, ob.y - sun.y));
                if (beltD.size() >= 10) {
                    java.util.Collections.sort(beltD);
                    float r1 = (float) (beltD.get(beltD.size() / 10) * this.zoom), r2 = (float) (beltD.get(beltD.size() * 9 / 10) * this.zoom);
                    if (r2 - r1 > 3 * this.dp) {
                        this.paint.setStyle(Paint.Style.STROKE);
                        this.paint.setStrokeWidth(r2 - r1);
                        this.paint.setColor(((int) (a * 0.45f) << 24) | 0xC8A880);
                        canvas.drawCircle(sx, sy, (r1 + r2) / 2, this.paint);
                        this.paint.setStyle(Paint.Style.FILL);
                    }
                }
            }
        }
        // back to front: stars and their glow, then dust and rubble, then planets (biggest first), then moons
        labelBoxes.clear();
        if (civActive()) civView.reserveLabelSpace(); // colony badges, site frames and rival names first, so names go round them
        reserveWormholeLabel();
        drawOrder.clear();
        drawOrder.addAll(this.bodies);
        java.util.Collections.sort(drawOrder, DRAW_ORDER);
        for (Body body3 : drawOrder) {
            float fWx2 = wx(body3.x);
            float fWy2 = wy(body3.y);
            float fScreenRadius = screenRadius(body3);
            if (body3.blackHole) {
                fMax = (body3.m >= 400000.0d ? 11.0f : 8.0f) * fScreenRadius; // a supermassive one's jets reach further
            } else if (!body3.star) {
                fMax = 2.4f * fScreenRadius;
            } else if (body3.stype == 2) {
                fMax = Math.max(80.0f * fScreenRadius, 170.0f * this.dp);
            } else {
                fMax = body3.stype == 1 ? Math.max(14.0f * fScreenRadius, 36.0f * this.dp) : 8.0f * fScreenRadius; // its planetary nebula
            }
            if (body3.blackHole && body3.feed > 0.02f) {
                fMax = Math.max(fMax, 20.0f * fScreenRadius);
            }
            if (fWx2 + fMax >= 0.0f && fWy2 + fMax >= 0.0f && fWx2 - fMax <= width && fWy2 - fMax <= height) {
                if (body3.eater != null) {
                    drawFallStream(canvas, body3);
                }
                if (body3.blackHole && body3.feed > 0.02f) {
                    float fMin = fScreenRadius * (8.0f + (8.0f * Math.min(1.0f, body3.feed)));
                    float fMin2 = Math.min(1.0f, body3.feed);
                    this.paint.setStyle(Paint.Style.FILL);
                    this.paint.setShader(new RadialGradient(fWx2, fWy2, fMin, new int[]{0, (((int) (170.0f * fMin2)) << U_GALAXY) | 16760944, (((int) (fMin2 * 60.0f)) << U_GALAXY) | 11563263, 0}, new float[]{0.08f, 0.16f, 0.45f, 1.0f}, Shader.TileMode.CLAMP));
                    canvas.drawCircle(fWx2, fWy2, fMin, this.paint);
                    this.paint.setShader(null);
                }
                if (body3.star) {
                    this.renderer.drawStar(canvas, body3, fWx2, fWy2, fScreenRadius, this.frame);
                    if (body3.flare > 0.02f) {
                        float fMax2 = (1.0f + (3.0f * body3.flare)) * Math.max(10.0f * fScreenRadius, 50.0f * this.dp);
                        this.paint.setStyle(Paint.Style.FILL);
                        this.paint.setShader(new RadialGradient(fWx2, fWy2, fMax2, new int[]{(((int) (230.0f * body3.flare)) << U_GALAXY) | 16777215, (((int) (90.0f * body3.flare)) << U_GALAXY) | (body3.color & 16777215), 0}, new float[]{0.0f, 0.25f, 1.0f}, Shader.TileMode.CLAMP));
                        canvas.drawCircle(fWx2, fWy2, fMax2, this.paint);
                        this.paint.setShader(null);
                    }
                } else {
                    Body bodyLightSource2 = lightSource(body3);
                    float f = -0.6f;
                    float f2 = -0.6f;
                    if (bodyLightSource2 != null) {
                        float f3 = (float) (bodyLightSource2.x - body3.x);
                        float f4 = (float) (bodyLightSource2.y - body3.y);
                        float fHypot = (float) Math.hypot(f3, f4);
                        if (fHypot > 0.001d) {
                            f = f3 / fHypot;
                            f2 = f4 / fHypot;
                        }
                    }
                    this.renderer.spinT = surfaceSpinT();
                    this.renderer.drawPlanet(canvas, body3, fWx2, fWy2, fScreenRadius, f, f2, this.frame);
                }
                if (body3 == this.selected) {
                    this.paint.setStyle(Paint.Style.STROKE);
                    this.paint.setStrokeWidth(1.5f * this.dp);
                    this.paint.setColor(-865665076);
                    float fSin = (6.0f * this.dp) + fScreenRadius + (((float) Math.sin(((double) this.frame) * 0.1d)) * 1.5f * this.dp);
                    this.tmpRect.set(fWx2 - fSin, fWy2 - fSin, fWx2 + fSin, fSin + fWy2);
                    for (int i = 0; i < 4; i++) {
                        canvas.drawArc(this.tmpRect, (this.frame * 1.5f) + (i * 90), 55.0f, false, this.paint);
                    }
                    this.paint.setStyle(Paint.Style.FILL);
                }
                if (this.showLabels && !body3.debris && labelHere(body3, fScreenRadius) && labelRoom(called(body3.name), fWx2 + fScreenRadius + (4.0f * this.dp), (fWy2 - fScreenRadius) - (2.0f * this.dp), (body3.moon ? 9 : 10) * this.dp)) {
                    this.text.setTextAlign(Paint.Align.LEFT);
                    this.text.setTextSize((body3.moon ? 9 : 10) * this.dp);
                    this.text.setColor(-1442840576);
                    canvas.drawText(called(body3.name), fWx2 + fScreenRadius + (4.0f * this.dp) + 1.0f, ((fWy2 - fScreenRadius) - (2.0f * this.dp)) + 1.0f, this.text);
                    this.text.setColor(body3.moon ? -1996488705 : -1140850689);
                    canvas.drawText(called(body3.name), fWx2 + fScreenRadius + (4.0f * this.dp), (fWy2 - fScreenRadius) - (2.0f * this.dp), this.text);
                }
            }
        }
    }

    final ArrayList<RectF> labelBoxes = new ArrayList<>();
    final ArrayList<Double> beltD = new ArrayList<>();

    /** first come (stars, then the biggest planets) keeps its name; a later label that would sit on top of it is skipped this frame */
    boolean labelRoom(String name, float x, float y, float size) {
        RectF r = labelFits(name, x, y, size);
        if (r == null) return false;
        labelBoxes.add(r);
        return true;
    }

    /** bottom of the bar, resource strip and tutorial card over the world (set each frame by the HUD) */
    float hudTop = 0;

    /** the box a name would take at (x, y), or null if it would hit another name, a reserved spot, or the HUD over the world */
    RectF labelFits(String name, float x, float y, float size) {
        this.text.setTextSize(size);
        float w = this.text.measureText(name);
        RectF r = new RectF(x - 2 * this.dp, y - size, x + w + 2 * this.dp, y + 0.3f * size);
        if (r.top < hudTop || r.left < 0 || r.right > getWidth()) return null;
        for (RectF o : labelBoxes) if (RectF.intersects(o, r)) return null;
        return r;
    }

    /** names only where they help: planets and stars while they are small on screen, moons only once they sit clear of their planet */
    boolean labelHere(Body b, float screenR) {
        if (b.craft != 0 || b.impactor != 0) return false;
        if (screenR > 14 * this.dp) return false; // big enough to see what it is (and its card names it)
        if (!b.moon) return true;
        Body host = null;
        double hd = 1e18;
        for (Body o : this.bodies) {
            if (o == b || o.moon || o.star || o.debris || o.craft != 0 || !o.alive || o.m <= b.m) continue;
            double d = Math.hypot(o.x - b.x, o.y - b.y);
            if (d < hd) {
                hd = d;
                host = o;
            }
        }
        return host == null || hd * this.zoom > 46 * this.dp;
    }

    void drawEffects(Canvas canvas) {
        for (Fx fx : this.effects) {
            float f = fx.age / fx.life;
            float fWx = wx(fx.x);
            float fWy = wy(fx.y);
            float fMax = (float) Math.max(fx.maxR * this.zoom, 8.0f * this.dp);
            if (Float.isNaN(fWx) || Float.isNaN(fWy) || Float.isNaN(fMax) || Float.isNaN(f) || Float.isInfinite(fWx) || Float.isInfinite(fWy)) continue; // a bad effect never crashes the frame
            int i = (int) (220.0f * (1.0f - f));
            if (fx.flash) {
                this.paint.setStyle(Paint.Style.FILL);
                float fMax2 = Math.max(1.0f, ((f * 0.7f) + 0.3f) * fMax);
                this.paint.setShader(new RadialGradient(fWx, fWy, fMax2, new int[]{(fx.color & 16777215) | (i << U_GALAXY), 0}, (float[]) null, Shader.TileMode.CLAMP));
                canvas.drawCircle(fWx, fWy, fMax2, this.paint);
                this.paint.setShader(null);
            } else {
                this.paint.setStyle(Paint.Style.STROKE);
                this.paint.setStrokeWidth((2.5f * this.dp * (1.0f - f)) + 0.5f);
                this.paint.setColor((fx.color & 16777215) | (i << U_GALAXY));
                canvas.drawCircle(fWx, fWy, ((float) Math.sqrt(f)) * fMax, this.paint);
            }
        }
        this.paint.setStyle(Paint.Style.FILL);
    }

    void drawWell(Canvas canvas) {
        if (this.wellActive) {
            float fWx = wx(this.wellX);
            float fWy = wy(this.wellY);
            float f = this.frame * 0.08f;
            this.paint.setStyle(Paint.Style.FILL);
            this.paint.setShader(new RadialGradient(fWx, fWy, this.dp * 60.0f, new int[]{-872415232, 1719291391, 0}, new float[]{0.15f, 0.5f, 1.0f}, Shader.TileMode.CLAMP));
            canvas.drawCircle(fWx, fWy, this.dp * 60.0f, this.paint);
            this.paint.setShader(null);
            this.paint.setStyle(Paint.Style.STROKE);
            this.paint.setStrokeWidth(2.0f * this.dp);
            for (int i = 0; i < 3; i++) {
                float f2 = ((0.4f * f) + (i / 3.0f)) % 1.0f;
                float f3 = (70.0f * this.dp * (1.0f - f2)) + (4.0f * this.dp);
                this.paint.setColor(Color.argb((int) (f2 * 160.0f), 170, 140, 255));
                this.tmpRect.set(fWx - f3, fWy - f3, fWx + f3, f3 + fWy);
                canvas.drawArc(this.tmpRect, ((f * 60.0f) + (i * 120)) % 360.0f, 220.0f, false, this.paint);
            }
            this.paint.setStyle(Paint.Style.FILL);
        }
    }

    void drawPlacement(Canvas canvas) {
        float fWx = wx(this.spawnX);
        float fWy = wy(this.spawnY);
        float fMax = (float) Math.max(ghostRadius() * this.zoom, 3.0f * this.dp);
        Body body = this.spawnHost;
        if (body != null) {
            double[] dArrSpawnVelocity = spawnVelocity();
            computePrediction(this.spawnX, this.spawnY, dArrSpawnVelocity[0], dArrSpawnVelocity[1], null);
            double dPlacementRisk = placementRisk(body);
            int iHSVToColor = Color.HSVToColor(new float[]{(float) (130.0d * (G - dPlacementRisk)), 0.7f, 1.0f});
            float fWx2 = wx(body.x);
            float fWy2 = wy(body.y);
            float fHypot = (float) Math.hypot(fWx - fWx2, fWy - fWy2);
            this.dashPaint.setColor((16777215 & iHSVToColor) | 1996488704);
            canvas.drawCircle(fWx2, fWy2, fHypot, this.dashPaint);
            this.dashPaint.setColor(1442840575);
            canvas.drawLine(fWx2, fWy2, fWx, fWy, this.dashPaint);
            this.paint.setStyle(Paint.Style.STROKE);
            this.paint.setStrokeWidth(1.5f * this.dp);
            this.paint.setColor((16777215 & iHSVToColor) | (-1442840576));
            canvas.drawCircle(fWx2, fWy2, screenRadius(body) + (5.0f * this.dp), this.paint);
            this.paint.setStyle(Paint.Style.FILL);
            for (int i = 0; i < this.predictCount; i++) {
                float f = 1.0f - (i / this.predictCount);
                this.paint.setColor((16777215 & iHSVToColor) | (((int) (30.0f + (150.0f * f))) << U_GALAXY));
                canvas.drawCircle(wx(this.predict[i * 2]), wy(this.predict[(i * 2) + 1]), (f + 0.8f) * this.dp, this.paint);
            }
            String string = new StringBuilder().append("Orbit ").append(body.name).append("  ·  r ").append(trimZeros3(Math.hypot(this.spawnX - body.x, this.spawnY - body.y))).append(dPlacementRisk > 0.6d ? "  ·  too far, may escape" : dPlacementRisk > 0.05d ? "  ·  loosely held" : "").toString();
            this.text.setTextAlign(Paint.Align.CENTER);
            fitText(string, getWidth() - (24.0f * this.dp), 12.0f * this.dp);
            float f2 = (fWy - fMax) - (46.0f * this.dp);
            if (f2 < this.topBarH + (20.0f * this.dp)) {
                f2 = fWy + fMax + (60.0f * this.dp);
            }
            float fMeasureText = this.text.measureText(string);
            this.tmpRect.set((fWx - (fMeasureText / 2.0f)) - (10.0f * this.dp), (f2 - this.text.getTextSize()) - (6.0f * this.dp), (fMeasureText / 2.0f) + fWx + (10.0f * this.dp), (8.0f * this.dp) + f2);
            float width = this.tmpRect.left < 4.0f * this.dp ? (4.0f * this.dp) - this.tmpRect.left : 0.0f;
            if (this.tmpRect.right + width > getWidth() - (4.0f * this.dp)) {
                width = (getWidth() - (4.0f * this.dp)) - this.tmpRect.right;
            }
            this.tmpRect.offset(width, 0.0f);
            this.paint.setColor(-871690206);
            canvas.drawRoundRect(this.tmpRect, 10.0f * this.dp, 10.0f * this.dp, this.paint);
            this.text.setColor(iHSVToColor);
            canvas.drawText(string, width + fWx, f2, this.text);
        }
        this.paint.setStyle(Paint.Style.FILL);
        this.paint.setColor(ghostColor());
        canvas.drawCircle(fWx, fWy, fMax, this.paint);
        this.paint.setStyle(Paint.Style.STROKE);
        this.paint.setStrokeWidth(1.5f * this.dp);
        this.paint.setColor(-1426063361);
        canvas.drawCircle(fWx, fWy, (4.0f * this.dp) + fMax, this.paint);
        this.paint.setStyle(Paint.Style.FILL);
    }

    void drawAim(Canvas canvas) {
        double d;
        double d2;
        Body body;
        double d3;
        double d4;
        double d5;
        boolean z = this.aimBody != null && this.moved;
        if (z || this.spawnAim) {
            if (!this.spawnAim || !placing()) {
                if (z) {
                    d = this.aimBody.x;
                    d2 = this.aimBody.y;
                    d5 = this.aimBody.r;
                    body = this.aimBody;
                    double[] dArrAimDeltaV = aimDeltaV(d, d2, this.aimBody);
                    d3 = this.aimBody.vx + dArrAimDeltaV[0];
                    d4 = this.aimBody.vy + dArrAimDeltaV[1];
                } else {
                    d = this.spawnX;
                    d2 = this.spawnY;
                    body = null;
                    double dGhostRadius = ghostRadius();
                    double[] dArrSpawnVelocity = spawnVelocity();
                    d3 = dArrSpawnVelocity[0];
                    d4 = dArrSpawnVelocity[1];
                    d5 = dGhostRadius;
                }
                computePrediction(d, d2, d3, d4, body);
                float fWx = wx(d);
                float fWy = wy(d2);
                float fScreenRadius = z ? screenRadius(this.aimBody) : (float) Math.max(this.zoom * d5, 3.0f * this.dp);
                double dAimPower = aimPower();
                boolean z2 = Math.hypot((double) (this.lastX - this.downX), (double) (this.lastY - this.downY)) < ((double) (14.0f * this.dp));
                int iHSVToColor = (z || !z2) ? Color.HSVToColor(new float[]{(float) (130.0d * (G - dAimPower)), 0.8f, 1.0f}) : -7352065;
                this.paint.setStyle(Paint.Style.FILL);
                for (int i = 0; i < this.predictCount; i++) {
                    float f = 1.0f - (i / this.predictCount);
                    this.paint.setColor((16777215 & iHSVToColor) | (((int) (40.0f + (180.0f * f))) << U_GALAXY));
                    canvas.drawCircle(wx(this.predict[i * 2]), wy(this.predict[(i * 2) + 1]), (f + 1.0f) * this.dp, this.paint);
                }
                if (!z) {
                    this.paint.setColor(ghostColor());
                    canvas.drawCircle(fWx, fWy, fScreenRadius, this.paint);
                    if (this.mode == 3 && this.spawnHost != null) {
                        this.dashPaint.setColor(1442840575);
                        canvas.drawLine(wx(this.spawnHost.x), wy(this.spawnHost.y), fWx, fWy, this.dashPaint);
                    }
                }
                if (!z2) {
                    double d6 = this.lastX - this.downX;
                    double d7 = this.lastY - this.downY;
                    double dHypot = Math.hypot(d6, d7);
                    float f2 = (float) ((-d6) / dHypot);
                    float f3 = (float) ((-d7) / dHypot);
                    float fMin = (float) Math.min(dHypot, maxDrag());
                    this.dashPaint.setColor(-1996488705);
                    canvas.drawLine(fWx, fWy, fWx - (f2 * fMin), fWy - (f3 * fMin), this.dashPaint);
                    this.paint.setStyle(Paint.Style.FILL);
                    this.paint.setColor(-1996488705);
                    canvas.drawCircle(fWx - (f2 * fMin), fWy - (f3 * fMin), 5.0f * this.dp, this.paint);
                    float fMax = Math.max(fScreenRadius + (14.0f * this.dp), 24.0f * this.dp);
                    this.tmpRect.set(fWx - fMax, fWy - fMax, fWx + fMax, fWy + fMax);
                    this.paint.setStyle(Paint.Style.STROKE);
                    this.paint.setStrokeCap(Paint.Cap.ROUND);
                    this.paint.setStrokeWidth(5.0f * this.dp);
                    this.paint.setColor(1157627903);
                    canvas.drawCircle(fWx, fWy, fMax, this.paint);
                    this.paint.setColor(iHSVToColor);
                    canvas.drawArc(this.tmpRect, -90.0f, (float) (360.0d * dAimPower), false, this.paint);
                    this.paint.setStrokeCap(Paint.Cap.BUTT);
                    this.paint.setStyle(Paint.Style.FILL);
                    double dMaxLaunchSpeed = maxLaunchSpeed(d, d2, body) * Math.pow(dAimPower, 1.3d);
                    this.text.setTextSize(12.0f * this.dp);
                    this.text.setColor(iHSVToColor);
                    canvas.drawText(String.format(Locale.US, "%d%%  Δv %.1f", Integer.valueOf((int) Math.round(dAimPower * 100.0d)), Double.valueOf(dMaxLaunchSpeed)), (0.75f * fMax) + fWx, fMax + fWy + (16.0f * this.dp), this.text);
                    return;
                }
                return;
            }
            drawPlacement(canvas);
        }
    }

    // ---- world-space input, for 3D pointers (an XR controller or hand ray hitting the ecliptic plane) ----
    /** true while a world-point event is being handled: the HUD's buttons are skipped */
    boolean worldInput;
    long worldDownTime;

    /** can a world point be acted on now? (a star system is open, no menu or full-screen card on top) */
    boolean acceptsWorldInput() {
        return this.screen == 0 && !this.galaxyOpen && !this.menuOpen;
    }

    /**
     * A pointer at world point (worldX, worldY) on the ecliptic: action is MotionEvent.ACTION_DOWN, ACTION_MOVE, ACTION_UP
     * or ACTION_CANCEL. It drives the same gestures as a finger on the flat screen (aim and launch, burns, sandbox tools,
     * selection), but never the HUD. Returns false when the world can't take input right now.
     */
    boolean updateAimWorldPoint(double worldX, double worldY, int action) {
        if (!acceptsWorldInput()) return false;
        long now = android.os.SystemClock.uptimeMillis();
        if (action == MotionEvent.ACTION_DOWN) this.worldDownTime = now;
        MotionEvent e = MotionEvent.obtain(this.worldDownTime, now, action, wx(worldX), wy(worldY), 0);
        this.worldInput = true;
        try {
            return onTouchEvent(e);
        } finally {
            this.worldInput = false;
            e.recycle();
        }
    }

    /** a click on the world at (worldX, worldY): selects the body there (or uses the current tool on it) */
    boolean selectWorldPoint(double worldX, double worldY) {
        if (!updateAimWorldPoint(worldX, worldY, MotionEvent.ACTION_DOWN)) return false;
        return updateAimWorldPoint(worldX, worldY, MotionEvent.ACTION_UP);
    }

    Body bodyAt(float f, float f2) {
        Body body = null;
        float f3 = 30.0f * this.dp;
        for (Body body2 : this.bodies) {
            float fHypot = ((float) Math.hypot(wx(body2.x) - f, wy(body2.y) - f2)) - screenRadius(body2);
            if ((body2.debris && body2.m < 0.3d) || body2.moon) {
                fHypot += 8.0f * this.dp;
            }
            if (fHypot >= f3) {
                fHypot = f3;
                body2 = body;
            }
            f3 = fHypot;
            body = body2;
        }
        return body;
    }

    @Override // android.view.View
    public boolean onTouchEvent(MotionEvent motionEvent) {
        if (modsUi.open) {
            if (motionEvent.getActionMasked() == MotionEvent.ACTION_DOWN) {
                modsUi.onTap(motionEvent.getX(), motionEvent.getY());
                invalidate();
            }
            return true;
        }
        if (bench.running || bench.showingResults()) {
            if (motionEvent.getActionMasked() == MotionEvent.ACTION_DOWN) {
                if (bench.running) bench.cancel(this);
                else bench.dismiss();
                invalidate();
            }
            return true;
        }
        if (prompt != null) {
            if (!prompt.inline) return prompt.touch(motionEvent);
            if (prompt.touch(motionEvent)) return true;
            // the chat line is typed in place: a tap anywhere but the chat puts it away, and goes on to the game
            if (motionEvent.getActionMasked() == MotionEvent.ACTION_DOWN && (civView == null || civView.hub == null
                    || civView.hub.chatHit(motionEvent.getX(), motionEvent.getY()) == 0)) prompt.cancel();
        }
        if (commanderView.open) return commanderView.touch(motionEvent);
        if (worldLoad != null) return true;
        if (nativeMessagesOpen) return nativeMessagesTouch(motionEvent);
        if (ModScreen.surfaceTouch(motionEvent.getActionMasked(), motionEvent.getX(), motionEvent.getY())) {
            invalidate();
            return true;
        }
        if (screen==0 && gamePauseMenu) return gamePauseTouch(motionEvent);
        if (socialTouch(motionEvent)) return true;
        String str;
        Btn btnHitUi;
        if (this.screen != 0) {
            return screenTouch(motionEvent);
        }
        if (ModScreen.touch(motionEvent.getActionMasked(), motionEvent.getX(), motionEvent.getY(), 0, this.galaxyOpen)) {
            invalidate();
            return true;
        }
        // the chat (bottom left) takes its own taps and drags ahead of the map and the game
        if (civActive() && (this.galaxyOpen || !this.menuOpen) && civView.hub.chatTouch(motionEvent)) {
            invalidate();
            return true;
        }
        if (this.galaxyOpen) {
            return galaxyTouch(motionEvent);
        }
        if (this.menuOpen) {
            return menuTouch(motionEvent);
        }
        if (civActive()) {
            return civView.touch(motionEvent);
        }
        float x = motionEvent.getX();
        float y = motionEvent.getY();
        int actionMasked = motionEvent.getActionMasked();
        if (actionMasked != 0 && this.activeButton != -1) {
            if (actionMasked == 1) {
                if (this.activeButton >= 0 && this.activeButton != 0 && (btnHitUi = hitUi(x, y)) != null && btnHitUi.id == this.activeButton) {
                    onUi(btnHitUi.id);
                }
                this.activeButton = -1;
                return true;
            }
            if (actionMasked != 3) {
                return true;
            }
            this.activeButton = -1;
            return true;
        }
        this.scaleDetector.onTouchEvent(motionEvent);
        switch (actionMasked) {
            case 0:
                this.scaling = false;
                this.moved = false;
                cancelAim();
                this.lastX = x;
                this.downX = x;
                this.lastY = y;
                this.downY = y;
                if (this.helpOpen) {
                    this.helpOpen = false;
                    this.activeButton = -2;
                    return true;
                }
                Btn btnHitUi2 = hitUi(x, y);
                if (btnHitUi2 != null) {
                    this.activeButton = btnHitUi2.id;
                    return true;
                }
                this.activeButton = -1;
                switch (this.mode) {
                    case 1:
                        this.aimBody = bodyAt(x, y);
                        if (this.aimBody != null || !this.modeFromPanel || this.selected == null || !this.selected.alive) {
                            return true;
                        }
                        this.aimBody = this.selected;
                        return true;
                    case 2:
                    case 3:
                    case Body.P_ICE /* 4 */:
                        Body bodyBodyAt = bodyAt(x, y);
                        this.placeHost = bodyBodyAt;
                        this.placeOnBody = bodyBodyAt != null;
                        if (bodyBodyAt != null) {
                            this.selected = bodyBodyAt;
                        }
                        this.spawnAim = true;
                        updatePlacement(true);
                        if (this.spawnHost != null || this.mode != 3) {
                            return true;
                        }
                        toast("There is no planet to give a moon");
                        cancelAim();
                        return true;
                    case Body.P_LAVA /* 5 */:
                        this.spawnX = sxToWorld(x);
                        this.spawnY = syToWorld(y);
                        this.spawnAim = true;
                        return true;
                    case Body.P_TOXIC /* 6 */:
                        Body bodyHeaviest = heaviest();
                        this.wellMass = Math.max(2000.0d, (bodyHeaviest != null ? bodyHeaviest.m : 0.0d) * 0.5d);
                        this.wellX = sxToWorld(x);
                        this.wellY = syToWorld(y);
                        this.wellActive = true;
                        return true;
                    case Body.P_GAS /* 7 */:
                    case Body.P_ICEGIANT /* 8 */:
                    case Body.P_COMET /* 9 */:
                    case Body.P_BIO /* 10 */:
                    case 11:
                    default:
                        return true;
                    case 12:
                        this.windStar = (!this.modeFromPanel || this.selected == null || !this.selected.star || this.selected.blackHole) ? starNear(x, y) : this.selected;
                        if (this.windStar != null) {
                            return true;
                        }
                        toast("There's no star to blow a wind");
                        return true;
                }
            case 1:
                if (this.mode != 0 && !this.scaling) {
                    this.sceneDirty = true;
                }
                this.lastX = x;
                this.lastY = y;
                this.wellActive = false;
                this.windStar = null;
                if (this.scaling) {
                    this.scaling = false;
                    cancelAim();
                    return true;
                }
                if (this.spawnAim && placing() && this.placeOnBody && !this.moved) {
                    StringBuilder sbAppend = new StringBuilder().append("Selected ").append(this.selected.name).append(": hold and slide out from it to place an orbiting ");
                    if (this.mode == 4) {
                        str = "star";
                    } else {
                        str = this.mode == 3 ? "moon" : "planet";
                    }
                    toast(sbAppend.append(str).toString());
                } else if (this.spawnAim) {
                    if (placing() && this.spawnHost == null && this.bodies.size() > 0) {
                        cancelAim();
                        return true;
                    }
                    spawnBody();
                } else if (this.aimBody != null && this.moved && this.aimBody.alive) {
                    double[] dArrAimDeltaV = aimDeltaV(this.aimBody.x, this.aimBody.y, this.aimBody);
                    this.aimBody.vx += dArrAimDeltaV[0];
                    this.aimBody.vy += dArrAimDeltaV[1];
                    addFx(this.aimBody.x, this.aimBody.y, (this.aimBody.r * WIND_A) + 8.0d, -1, 0.4f, false);
                } else if (!this.moved) {
                    Body bodyBodyAt2 = bodyAt(x, y);
                    if (this.mode == 7) {
                        shockwave(x, y);
                    } else if (this.mode == 8) {
                        if (bodyBodyAt2 != null) {
                            detonate(bodyBodyAt2);
                        } else {
                            toast("Tap right on a planet to detonate it");
                        }
                    } else if (this.mode == 10 || this.mode == 11) {
                        Body bodyStarNear = (bodyBodyAt2 == null || !bodyBodyAt2.star) ? starNear(x, y) : bodyBodyAt2;
                        if (bodyStarNear == null) {
                            toast("There's no star here");
                        } else if (bodyBodyAt2 != null && !bodyBodyAt2.star) {
                            toast("Tap a star — " + bodyBodyAt2.name + " is a planet");
                        } else if (this.mode == 10) {
                            supernova(bodyStarNear);
                        } else {
                            nova(bodyStarNear);
                        }
                    } else if (this.mode == 9) {
                        if (bodyBodyAt2 != null) {
                            stabilize(bodyBodyAt2);
                            this.selected = bodyBodyAt2;
                        } else {
                            toast("Tap a planet, moon or star to stabilize it");
                        }
                    } else if (this.mode == 0 || this.mode == 1) {
                        long jCurrentTimeMillis = System.currentTimeMillis();
                        if (bodyBodyAt2 == null && jCurrentTimeMillis - this.lastTapTime < 300) {
                            Body bodyHeaviest2 = heaviest();
                            this.camX = bodyHeaviest2 != null ? bodyHeaviest2.x : 0.0d;
                            this.camY = bodyHeaviest2 != null ? bodyHeaviest2.y : 0.0d;
                        }
                        this.lastTapTime = jCurrentTimeMillis;
                        this.selected = bodyBodyAt2;
                    }
                }
                cancelAim();
                return true;
            case 2:
                if (this.scaling || motionEvent.getPointerCount() > 1) {
                    this.lastX = x;
                    this.lastY = y;
                    return true;
                }
                if (Math.hypot(x - this.downX, y - this.downY) > 10.0f * this.dp) {
                    this.moved = true;
                }
                if (this.mode == 6 && this.wellActive) {
                    this.wellX = sxToWorld(x);
                    this.wellY = syToWorld(y);
                } else if (this.spawnAim && placing()) {
                    if (this.placeHost != null && this.placeHost.alive && this.spawnHost == this.placeHost) {
                        this.placeOffX += ((double) (x - this.lastX)) / this.zoom;
                        this.placeOffY += ((double) (y - this.lastY)) / this.zoom;
                        this.lastX = x;
                        this.lastY = y;
                        updatePlacement(false);
                    } else {
                        this.lastX = x;
                        this.lastY = y;
                        updatePlacement(true);
                    }
                } else if ((this.mode != 12 || this.windStar == null) && this.aimBody == null && !this.spawnAim && this.moved) {
                    this.camX -= ((double) (x - this.lastX)) / this.zoom;
                    this.camY -= ((double) (y - this.lastY)) / this.zoom;
                    this.follow = false;
                }
                if (this.aimBody != null && this.moved) {
                    this.selected = this.aimBody;
                }
                this.lastX = x;
                this.lastY = y;
                return true;
            case 3:
                cancelAim();
                this.activeButton = -1;
                this.scaling = false;
                this.wellActive = false;
                this.windStar = null;
                return true;
            case Body.P_ICE /* 4 */:
            default:
                return true;
            case Body.P_LAVA /* 5 */:
                cancelAim();
                return true;
        }
    }

    Btn btn(int i, int i2, int i3, String str, boolean z, float f, float f2, float f3, float f4) {
        Btn btn;
        if (this.uiN < this.ui.size()) {
            btn = this.ui.get(this.uiN);
        } else {
            btn = new Btn();
            this.ui.add(btn);
        }
        this.uiN++;
        btn.id = i;
        btn.style = i2;
        btn.icon = i3;
        btn.label = str;
        btn.on = z;
        btn.sub = null;
        btn.val = 0.0f;
        btn.off = false;
        btn.r.set(f, f2, f3, f4);
        return btn;
    }

    String speedLabel() {
        double d = speed();
        return fmtNum(d) + (d == 1.0d ? " day" : " days");
    }

    static String fmtNum(double d) {
        String s = String.format(Locale.US, "%.2f", d);
        while (s.endsWith("0")) s = s.substring(0, s.length() - 1);
        if (s.endsWith(".")) s = s.substring(0, s.length() - 1);
        return s;
    }

    /** calendar text: 30-day months, 12 months a year */
    static String ymd(long days) {
        return "Year " + (days / 360 + 1) + ", Month " + ((days % 360) / 30 + 1) + ", Day " + (days % 30 + 1);
    }

    void buildUi() {
        float f;
        this.uiN = 0;
        float width = getWidth();
        float height = getHeight();
        float f2 = 8.0f * this.dp;
        float f3 = 6.0f * this.dp;
        this.topBarH = 0.0f;
        this.bodyPanelShown = false;
        this.viewOffY = 0.0f;
        this.viewOffX = 0.0f;
        if (this.selected == null) {
            this.panSel = null;
        }
        this.panelRect.setEmpty();
        this.cardRect.setEmpty();
        if (this.uiHidden) {
            float f4 = 44.0f * this.dp;
            btn(10, 1, U_POWER_OFF, "Show", false, (width - f2) - f4, f2, width - f2, f2 + f4);
            return;
        }
        this.topBarH = 54.0f * this.dp;
        btn(0, 4, 0, null, false, 0.0f, 0.0f, width, this.topBarH);
        float f5 = (width < 430.0f * this.dp ? 44.0f : 50.0f) * this.dp;
        float f6 = width - f2;
        btn(9, 5, U_MENU, "Hide", false, f6 - f5, 4.0f * this.dp, f6, this.topBarH - (4.0f * this.dp));
        float f7 = f6 - f5;
        btn(8, 5, U_CARD_CLOSE, "Help", this.helpOpen, f7 - f5, 4.0f * this.dp, f7, this.topBarH - (4.0f * this.dp));
        float f8 = f7 - f5;
        btn(U_GALAXY, 5, U_GEN_SHAPE_NEXT, "Galaxy", false, f8 - f5, 4.0f * this.dp, f8, this.topBarH - (4.0f * this.dp));
        float f9 = f8 - f5;
        btn(U_MENU_GAME, 5, U_GEN_DONE, "Menu", false, f9 - f5, 4.0f * this.dp, f9, this.topBarH - (4.0f * this.dp));
        float fGuide = f9 - f5;
        btn(U_GUIDE, 5, Icons.BOOK, "Guide", false, fGuide - f5, 4.0f * this.dp, fGuide, this.topBarH - (4.0f * this.dp));
        if (this.selected == null && this.modeFromPanel) {
            this.mode = 0;
            this.modeFromPanel = false;
            cancelAim();
        }
        if (this.selected == null) {
            boolean z = width >= 600.0f * this.dp;
            float fMin = Math.min(width - (2.0f * f2), 980.0f * this.dp);
            float f10 = (width - fMin) / 2.0f;
            float f11 = 58.0f * this.dp;
            float f12 = this.dp * 50.0f;
            this.panelRect.set(f10, (height - f2) - (((((z ? f12 : (2.0f * f12) + f3) + f2) + f3) + f11) + f2), f10 + fMin, height - f2);
            btn(0, 4, 0, null, false, this.panelRect.left, this.panelRect.top, this.panelRect.right, this.panelRect.bottom);
            float f13 = f10 + f2;
            float f14 = (f10 + fMin) - f2;
            float f15 = this.panelRect.top + f2;
            if (z) {
                float f16 = ((f14 - f13) * 0.56f) + f13;
                contextRow(f13, f15, f16 - f3, f15 + f12);
                timeRow(f16 + f3, f15, f14, f15 + f12);
                f = f12 + f3 + f15;
            } else {
                contextRow(f13, f15, f14, f15 + f12);
                float f17 = f12 + f3 + f15;
                timeRow(f13, f17, f14, f17 + f12);
                f = f17 + f12 + f3;
            }
            powerRow(f13, f, f14, f + f11);
            return;
        }
        buildBodyPanel(width, height, f2, f3);
    }

    int[] actionsFor(Body body) {
        if (body.blackHole) {
            return new int[]{0, 1, 12, 3, 4, 5, 6, 7};
        }
        if (!body.star) {
            return (body.moon || body.debris) ? new int[]{0, 1, 5, 6, 7, 8} : new int[]{0, 1, 2, 5, 6, 7, 8};
        }
        if (body.stype == 2) {
            return new int[]{0, 1, 3, 4, 5, 9, 6, 7};
        }
        return new int[]{0, 1, 3, 4, 5, 9, 10, 11, 6, 7};
    }

    boolean actOn(int i) {
        if (i == 0) {
            return this.follow;
        }
        return ACT_MODE[i] >= 0 && ACT_MODE[i] == this.mode;
    }

    void bodyAction(int i) {
        Body body = this.selected;
        if (body != null && body.alive) {
            if (i != 0) {
                this.sceneDirty = true;
            }
            int i2 = ACT_MODE[i];
            if (i2 >= 0) {
                if (this.mode != i2) {
                    setMode(i2);
                    this.modeFromPanel = true;
                    return;
                } else {
                    setMode(0);
                    this.modeFromPanel = false;
                    return;
                }
            }
            switch (i) {
                case 0:
                    this.follow = this.follow ? false : true;
                    break;
                case Body.P_LAVA /* 5 */:
                    stabilize(body);
                    toast(body.name + " is now on a circular orbit");
                    break;
                case Body.P_TOXIC /* 6 */:
                case Body.P_GAS /* 7 */:
                    body.m = clamp((i == 6 ? 1.5d : 0.6666666666666666d) * body.m, 0.001d, 300000.0d);
                    body.updateRadius();
                    body.accreted();
                    break;
                case Body.P_ICEGIANT /* 8 */:
                    detonate(body);
                    break;
                case Body.P_COMET /* 9 */:
                    nova(body);
                    break;
                case Body.P_BIO /* 10 */:
                    supernova(body);
                    break;
                case 12:
                    feed(body);
                    break;
            }
        }
    }

    void feed(Body body) {
        Body body2 = null;
        double d = 1.0E18d;
        for (Body body3 : this.bodies) {
            if (body3 != body && !body3.blackHole && body3.eater == null && body3.m <= body.m * 0.5d) {
                double dHypot = Math.hypot(body3.x - body.x, body3.y - body.y);
                if (dHypot >= d) {
                    dHypot = d;
                    body3 = body2;
                }
                d = dHypot;
                body2 = body3;
            }
        }
        if (body2 != null) {
            startFall(body2, body, body2.x - body.x, body2.y - body.y, Math.max(d, body.r * 1.5d));
        } else {
            toast("There's nothing nearby to feed " + body.name);
        }
    }

    void buildBodyPanel(float f, float f2, float f3, float f4) {
        float fMin;
        int i;
        float f5;
        float size;
        float size2;
        int i2;
        int length;
        float fMax;
        float f6;
        float f7;
        int i3;
        Body body = this.selected;
        this.bodyPanelShown = true;
        boolean z = f > 1.15f * f2;
        boolean z2 = z && f >= 620.0f * this.dp;
        if (z2) {
            fMin = Math.min(f - (2.0f * f3), 560.0f * this.dp);
        } else {
            fMin = z ? Math.min(400.0f * this.dp, 0.46f * f) : Math.min(f - (2.0f * f3), 600.0f * this.dp);
        }
        float f8 = z ? f3 : (f - fMin) / 2.0f;
        float f9 = f8 + fMin;
        float f10 = f8 + (14.0f * this.dp);
        float fMin2 = z2 ? Math.min(250.0f * this.dp, fMin * 0.42f) : 0.0f;
        float f11 = z2 ? ((f9 - (14.0f * this.dp)) - fMin2) - (14.0f * this.dp) : f9 - (14.0f * this.dp);
        float f12 = f11 - f10;
        this.bpInfo = Lore.of(body);
        this.bpRes = Materials.chips(body, 6, seamLeft(body));
        if (inHomeSystem()) { // the home system's giants were scooped of their helium-3 long ago
            for (int hi = this.bpRes.size() - 1; hi >= 0; hi--) if ("Helium-3".equals(this.bpRes.get(hi).name)) this.bpRes.remove(hi);
        }
        boolean z3 = this.mode != 0;
        if (this.statBody != body || this.frame - this.statFrame > 12 || this.statCache == null) {
            this.statCache = bodyStats(body);
            this.statBody = body;
            this.statFrame = this.frame;
        }
        int[] iArrActionsFor = actionsFor(body);
        float f13 = 46.0f * this.dp;
        float f14 = 6.0f * this.dp;
        float f15 = 26.0f * this.dp;
        float f16 = 6.0f * this.dp;
        float f17 = z2 ? fMin2 : f12;
        float f18 = (f2 - f3) - (this.topBarH + f3);
        float[] fArr = new float[this.bpRes.size()];
        int i4 = 0;
        while (true) {
            if (i4 == 0) {
                i = z ? 3 : 4;
            } else {
                i = i4 == 1 ? 2 : 0;
            }
            int i5 = i4 == 0 ? 5 : i4 == 1 ? 3 : 2;
            int i6 = i4 >= 3 ? 1 : 3;
            f5 = (i4 >= 2 ? 46 : 54) * this.dp;
            this.bpDesc.clear();
            this.text.setTextSize(12.5f * this.dp);
            if (!z3 && i > 0) {
                ArrayList<String> arrayListWrap = wrap(this.bpInfo.desc, f12);
                int i7 = 0;
                while (true) {
                    int i8 = i7;
                    if (i8 >= arrayListWrap.size() || i8 >= i) {
                        break;
                    }
                    this.bpDesc.add(arrayListWrap.get(i8));
                    i7 = i8 + 1;
                }
                if (arrayListWrap.size() > i) {
                    this.bpDesc.set(i - 1, this.bpDesc.get(i - 1) + "…");
                }
            }
            size = z3 ? 50.0f * this.dp : this.bpDesc.size() * 16 * this.dp;
            this.bpStats.clear();
            this.text.setTextSize(11.5f * this.dp);
            for (String str : this.statCache) {
                for (String str2 : wrap(str, f12)) {
                    if (this.bpStats.size() < i5) {
                        this.bpStats.add(str2);
                    }
                }
            }
            size2 = this.bpStats.size() * 15 * this.dp;
            this.text.setTextSize(11.0f * this.dp);
            float f19 = 0.0f;
            int i9 = 1;
            int i10 = 0;
            int i11 = 0;
            while (true) {
                i2 = i10;
                if (i11 >= fArr.length) {
                    break;
                }
                Lore.Res res = this.bpRes.get(i11);
                fArr[i11] = Math.min(f12, this.text.measureText(res.name + "  " + res.level()) + (30.0f * this.dp));
                if (f19 <= 0.0f || fArr[i11] + f19 <= f12) {
                    i3 = i9;
                } else {
                    if (i9 == i6) {
                        break;
                    }
                    i3 = i9 + 1;
                    f19 = 0.0f;
                }
                f19 += fArr[i11] + f16;
                i10 = i2 + 1;
                i11++;
                i9 = i3;
            }
            float f20 = (16.0f * this.dp) + (i9 * f15) + ((i9 - 1) * f16);
            int iMax = Math.max(3, Math.min(iArrActionsFor.length, (int) ((f17 + f14) / ((60.0f * this.dp) + f14))));
            int length2 = ((iArrActionsFor.length + iMax) - 1) / iMax;
            length = ((iArrActionsFor.length + length2) - 1) / length2;
            float f21 = ((length2 - 1) * f14) + (length2 * f5);
            float f22 = f20 + (10.0f * this.dp) + f13 + size + (8.0f * this.dp) + size2 + (8.0f * this.dp) + (12.0f * this.dp);
            fMax = z2 ? Math.max(f22, f21 + (10.0f * this.dp) + f13 + (12.0f * this.dp)) : f22 + f21 + (12.0f * this.dp);
            if (fMax <= f18 || i4 >= 3) {
                break;
            } else {
                i4++;
            }
        }
        float fMax2 = Math.max(this.topBarH + f3, (f2 - f3) - fMax);
        this.panelRect.set(f8, fMax2, f9, fMax2 + fMax);
        btn(0, 4, 0, null, false, f8, fMax2, f9, fMax2 + fMax);
        if ((f - f9) * (f2 - this.topBarH) > Math.max(0.0f, fMax2 - this.topBarH) * f) {
            this.freeRect.set(f9, this.topBarH, f, f2);
        } else {
            this.freeRect.set(0.0f, this.topBarH, f, fMax2);
        }
        this.viewOffX = this.freeRect.centerX() - (f / 2.0f);
        this.viewOffY = this.freeRect.centerY() - (f2 / 2.0f);
        if (this.panSel != body) {
            this.panSel = body;
            float fWx = wx(body.x);
            float fWy = wy(body.y);
            float f23 = 30.0f * this.dp;
            if (!this.follow && (fWx < this.freeRect.left + f23 || fWx > this.freeRect.right - f23 || fWy < this.freeRect.top + f23 || fWy > this.freeRect.bottom - f23)) {
                this.panFrames = U_GAL_LIFE;
            }
        }
        float f24 = 36.0f * this.dp;
        float f25 = fMax2 + (10.0f * this.dp);
        this.bpHeadY = f25;
        btn(U_CARD_CLOSE, 1, U_GAL_BACK, "Close", false, (f9 - (8.0f * this.dp)) - f24, f25, f9 - (8.0f * this.dp), f25 + f24);
        btn(1, 1, this.paused ? 11 : 10, this.paused ? "Play" : "Pause", this.paused, (f9 - (14.0f * this.dp)) - (2.0f * f24), f25, (f9 - (14.0f * this.dp)) - f24, f25 + f24);
        float f26 = f25 + f13;
        if (z3) {
            contextRow(f10, f26, f11 - (44.0f * this.dp), (50.0f * this.dp) + f26);
            btn(U_POWER_OFF, 1, U_GAL_BACK, null, false, f11 - (36.0f * this.dp), f26 + (7.0f * this.dp), f11, f26 + (43.0f * this.dp));
        }
        this.bpDescY = f26;
        this.bpInfoR = f11;
        float f27 = f26 + (8.0f * this.dp) + size;
        this.bpStatsY = f27;
        float f28 = f27 + (8.0f * this.dp) + size2;
        this.bpResY = f28;
        float f29 = f28 + (16.0f * this.dp);
        float f30 = 0.0f;
        int i12 = 0;
        while (true) {
            int i13 = i12;
            if (i13 >= i2) {
                break;
            }
            if (f30 > 0.0f && fArr[i13] + f30 > f12) {
                f30 = 0.0f;
                f29 += f15 + f16;
            }
            float f31 = f30;
            Lore.Res res2 = this.bpRes.get(i13);
            Btn btn = btn(0, 17, res2.color, res2.name, false, f10 + f31, f29, f10 + f31 + fArr[i13], f29 + f15);
            btn.sub = res2.level();
            btn.val = res2.amount;
            f30 = fArr[i13] + f16 + f31;
            i12 = i13 + 1;
        }
        float f32 = (12.0f * this.dp) + f15 + f29;
        if (z2) {
            f6 = (14.0f * this.dp) + f11;
            f7 = (10.0f * this.dp) + fMax2 + f13;
        } else {
            f6 = f10;
            f7 = f32;
        }
        float f33 = (f17 - ((length - 1) * f14)) / length;
        int i14 = 0;
        while (true) {
            int i15 = i14;
            if (i15 < iArrActionsFor.length) {
                float f34 = f6 + ((i15 % length) * (f33 + f14));
                float f35 = f7 + ((i15 / length) * (f5 + f14));
                int i16 = iArrActionsFor[i15];
                btn(i16 + U_ACT, 0, ACT_ICONS[i16], ACT_NAMES[i16], actOn(i16), f34, f35, f34 + f33, f35 + f5);
                i14 = i15 + 1;
            } else {
                return;
            }
        }
    }

    void drawBodyPanel(Canvas canvas) {
        int i;
        Body body = this.selected;
        float f = (this.dp * 14.0f) + this.panelRect.left;
        float fWidth = this.panelRect.width() - (120.0f * this.dp);
        this.paint.setStyle(Paint.Style.FILL);
        this.paint.setColor(body.blackHole ? -24512 : body.color | (-16777216));
        canvas.drawCircle((this.dp * 8.0f) + f, this.bpHeadY + (this.dp * 14.0f), this.dp * 8.0f, this.paint);
        if (body.blackHole) {
            this.paint.setColor(-16777216);
            canvas.drawCircle((this.dp * 8.0f) + f, this.bpHeadY + (this.dp * 14.0f), this.dp * 5.0f, this.paint);
        }
        this.text.setTextAlign(Paint.Align.LEFT);
        this.text.setFakeBoldText(true);
        fitText(body.name, fWidth - (22.0f * this.dp), 17.0f * this.dp);
        this.text.setColor(-1);
        canvas.drawText(body.name, (24.0f * this.dp) + f, this.bpHeadY + (20.0f * this.dp), this.text);
        this.text.setFakeBoldText(false);
        String strTypeName = body.typeName();
        fitText(strTypeName, fWidth, this.dp * 12.0f);
        Paint paint = this.text;
        if (body.blackHole) {
            i = -2576129;
        } else if (body.star) {
            i = -11126;
        } else {
            i = body.ptype == 10 ? -8585296 : -7352065;
        }
        paint.setColor(i);
        canvas.drawText(strTypeName, (24.0f * this.dp) + f, this.bpHeadY + (37.0f * this.dp), this.text);
        this.text.setTextSize(12.5f * this.dp);
        this.text.setColor(-637534209);
        for (int i2 = 0; i2 < this.bpDesc.size(); i2++) {
            canvas.drawText(this.bpDesc.get(i2), f, this.bpDescY + (this.dp * 12.0f) + (i2 * 16 * this.dp), this.text);
        }
        this.text.setTextSize(11.5f * this.dp);
        this.text.setColor(-1711276033);
        for (int i3 = 0; i3 < this.bpStats.size(); i3++) {
            canvas.drawText(this.bpStats.get(i3), f, this.bpStatsY + (11.0f * this.dp) + (i3 * 15 * this.dp), this.text);
        }
        this.paint.setColor(536870911);
        canvas.drawRect(f, this.bpStatsY - (this.dp * 5.0f), this.bpInfoR, this.bpStatsY - (4.0f * this.dp), this.paint);
        this.text.setTextSize(9.5f * this.dp);
        this.text.setFakeBoldText(true);
        this.text.setColor(-2130706433);
        canvas.drawText(body.star ? "STELLAR RESOURCES" : "RESOURCES", f, this.bpResY + (10.0f * this.dp), this.text);
        this.text.setFakeBoldText(false);
    }

    void drawResChip(Canvas canvas, Btn btn) {
        int i;
        RectF rectF = btn.r;
        float fHeight = rectF.height() / 2.0f;
        this.paint.setStyle(Paint.Style.FILL);
        this.paint.setColor(385875967);
        canvas.drawRoundRect(rectF, fHeight, fHeight, this.paint);
        this.paint.setColor((btn.icon & 16777215) | 637534208);
        this.tmpRect.set(rectF.left, rectF.top, rectF.left + Math.max(rectF.height(), rectF.width() * btn.val), rectF.bottom);
        canvas.drawRoundRect(this.tmpRect, fHeight, fHeight, this.paint);
        this.paint.setColor(btn.icon | (-16777216));
        canvas.drawCircle(rectF.left + (13.0f * this.dp), rectF.centerY(), 4.5f * this.dp, this.paint);
        this.text.setTextAlign(Paint.Align.LEFT);
        this.text.setTextSize(11.0f * this.dp);
        this.text.setColor(-251658241);
        float f = rectF.left + (23.0f * this.dp);
        float fCenterY = (4.0f * this.dp) + rectF.centerY();
        canvas.drawText(btn.label, f, fCenterY, this.text);
        float fMeasureText = this.text.measureText(btn.label + "  ");
        Paint paint = this.text;
        if (btn.val >= 0.55f) {
            i = -6488120;
        } else {
            i = btn.val >= 0.3f ? -8054 : -24448;
        }
        paint.setColor(i);
        canvas.drawText(btn.sub, f + fMeasureText, fCenterY, this.text);
    }

    String[] bodyStats(Body body) {
        String str;
        int i;
        ArrayList arrayList = new ArrayList();
        String str2 = "Mass " + fmtMass(body.m) + "  ·  Radius " + trimZeros3(body.r);
        if (!body.star) {
            str2 = str2 + "  ·  Gravity " + String.format(Locale.US, "%.2f", Double.valueOf(body.m / Math.max(0.01d, body.r * body.r)));
        }
        arrayList.add(str2);
        Body bodyDominantAttractor = dominantAttractor(body.x, body.y, body);
        if (body.blackHole) {
            int i2 = 0;
            Iterator<Body> it = this.bodies.iterator();
            while (true) {
                i = i2;
                if (!it.hasNext()) {
                    break;
                }
                Body next = it.next();
                if (next != body && Math.hypot(next.x - body.x, next.y - body.y) < pullZone(body)) {
                    i++;
                }
                i2 = i;
            }
            arrayList.add("Event horizon " + trimZeros3(body.r) + "  ·  Pull zone " + ((int) pullZone(body)) + "  ·  " + i + (i == 1 ? " body" : " bodies") + " inside");
        } else if (body.star) {
            if (body.stype == 1) {
                arrayList.add("Class D  ·  Surface ~25,000 K  ·  Earth-sized and slowly cooling");
            } else if (body.stype == 2) {
                if (body.hybrid) arrayList.add("Spins " + (((int) ((body.seed >>> 3) % 40)) + 12) + " times a second, in jolts  ·  ~20 km across  ·  Field ~10¹¹ tesla  ·  Quakes often");
                else if (body.magnetar) arrayList.add("Spins once every " + (((int) ((body.seed >>> 3) % 9)) + 2) + " seconds  ·  ~20 km across  ·  Field ~10¹¹ tesla");
                else arrayList.add("Spins " + (((int) ((body.seed >>> 3) % 600)) + 5) + " times a second  ·  ~20 km across  ·  Surface ~600,000 K");
            } else {
                int iRound = ((int) Math.round(interp(Math.log10(body.m), new double[]{2.7d, 3.54d, 3.95d, 4.3d, 4.6d, 4.78d}, new double[]{2600.0d, 3900.0d, 5200.0d, 5800.0d, 8500.0d, 20000.0d}) / 100.0d)) * U_POWER;
                if (body.m < 3500.0d) {
                    str = "M";
                } else if (body.m < 9000.0d) {
                    str = "K";
                } else if (body.m < 25000.0d) {
                    str = "G";
                } else {
                    str = body.m < 40000.0d ? "F" : "B";
                }
                double dPow = Math.pow(body.m / 20000.0d, 3.5d);
                arrayList.add(new StringBuilder().append("Class ").append(str).append("  ·  Surface ~").append(String.format(Locale.US, "%,d", Integer.valueOf(iRound))).append(" K  ·  Luminosity ").append(dPow < 0.1d ? String.format(Locale.US, "%.3f", Double.valueOf(dPow)) : dPow < 10.0d ? String.format(Locale.US, "%.1f", Double.valueOf(dPow)) : String.format(Locale.US, "%,d", Integer.valueOf((int) dPow))).append("× Sun").toString());
            }
            int i3 = 0;
            for (Body body2 : this.bodies) {
                if (!body2.star && !body2.moon && !body2.debris && dominantAttractor(body2.x, body2.y, body2) == body) {
                    i3++;
                }
            }
            if (body.blackHole || body.stype != 0) {
                arrayList.add(i3 + (i3 == 1 ? " planet" : " planets") + " in orbit");
            } else {
                arrayList.add("Habitable zone ~" + ((int) hzOf(body)) + "  ·  " + i3 + (i3 == 1 ? " planet" : " planets"));
            }
        }
        if (bodyDominantAttractor != null && (!body.star || bodyDominantAttractor.m > body.m * 0.25d)) {
            double d = G * (bodyDominantAttractor.m + body.m);
            double d2 = body.x - bodyDominantAttractor.x;
            double d3 = body.y - bodyDominantAttractor.y;
            double d4 = body.vx - bodyDominantAttractor.vx;
            double d5 = body.vy - bodyDominantAttractor.vy;
            double dHypot = Math.hypot(d2, d3);
            double d6 = (d4 * d4) + (d5 * d5);
            double d7 = (d6 / 2.0d) - (d / dHypot);
            if (body.eater != null) {
                arrayList.add("Falling into " + body.eater.name + "!");
            } else if (d7 < 0.0d) {
                double d8 = (-d) / (2.0d * d7);
                double d9 = (d2 * d5) - (d3 * d4);
                double dSqrt = Math.sqrt(Math.max(0.0d, ((d9 * ((2.0d * d7) * d9)) / (d * d)) + G));
                arrayList.add(new StringBuilder().append("Orbits ").append(bodyDominantAttractor.name).append("  ·  dist ").append((int) dHypot).append("  ·  period ").append(fmtPeriod(Math.sqrt(((d8 * d8) * d8) / d) * 6.283185307179586d / (civActive() ? physMul() : G))).append("  ·  ecc ").append(String.format(Locale.US, "%.2f", Double.valueOf(dSqrt))).append(dSqrt > 0.6d ? " (wild)" : dSqrt < 0.05d ? " (circular)" : "").toString());
            } else {
                arrayList.add("Escaping " + bodyDominantAttractor.name + " at speed " + String.format(Locale.US, "%.1f", Double.valueOf(Math.sqrt(d6))) + "!");
            }
        } else if (body.star) {
            arrayList.add("Centre of its system  ·  speed " + String.format(Locale.US, "%.1f", Double.valueOf(Math.hypot(body.vx, body.vy))));
        }
        if (!body.star) {
            Body body3 = null;
            double d10 = 0.0d;
            for (Body body4 : this.bodies) {
                if (body4.star && !body4.blackHole && body4.stype == 0) {
                    double d11 = body4.m / ((((body4.x - body.x) * (body4.x - body.x)) + ((body4.y - body.y) * (body4.y - body.y))) + G);
                    if (d11 <= d10) {
                        d11 = d10;
                        body4 = body3;
                    }
                    d10 = d11;
                    body3 = body4;
                }
            }
            int i4 = 0;
            if (!body.moon && !body.debris) {
                for (Body body5 : this.bodies) {
                    if (body5 != body && !body5.star && body5.m < body.m && dominantAttractor(body5.x, body5.y, body5) == body) {
                        i4++;
                    }
                }
            }
            String str3 = "No sunlight  ·  Frozen";
            if (body3 != null) {
                double dHypot2 = hzDist(body, body3) / Math.max(G, hzOf(body3));
                if (dHypot2 < 0.5d) {
                    str3 = "Climate: Scorching";
                } else if (dHypot2 < 0.85d) {
                    str3 = "Climate: Hot";
                } else if (dHypot2 < 1.35d) {
                    str3 = "Climate: Temperate (habitable zone)";
                } else {
                    str3 = dHypot2 < 2.3d ? "Climate: Cold" : "Climate: Frozen";
                }
            }
            if (body.ptype == Body.P_LAVA && !body.debris && (str3.endsWith("Frozen") || str3.endsWith("Cold"))) {
                // a lava world far from warmth is heated from inside: say so instead of calling it frozen
                str3 = (body3 == null ? "No sunlight" : "Far from its star's warmth")
                        + "  ·  Molten: " + (body.magnetar ? "field-heated" : "tidal heating");
            }
            arrayList.add(new StringBuilder().append(str3).append((body.moon || body.debris) ? "" : "  ·  " + i4 + (i4 == 1 ? " moon" : " moons")).toString());
        }
        if (!body.blackHole && !body.star) arrayList.add(Materials.classLine(body)); // what mining it gives: the classes that replaced metals and fuel
        double[] left = body.blackHole || body.star ? null : seamLeft(body);
        if (left != null) { // what mining has taken out of it
            String[] nm = {"Structurals", "Volatiles", "Exotics"};
            StringBuilder sb = new StringBuilder("Mined out: ");
            for (int k = 0; k < 3; k++) {
                if (k > 0) sb.append("  ·  ");
                double gone = 1 - left[k];
                sb.append(nm[k]).append(' ').append(left[k] < 0 ? "none there" : gone <= 0 ? "none" : left[k] <= 0.01 ? "all" : Materials.fmtShare(gone));
            }
            arrayList.add(sb.toString());
            int rich = this.currentSystem.index != this.civ.homeSys ? Materials.rich(body) : 0;
            if (rich != 0 && left[0] >= 0 && left[0] < 0.05) arrayList.add("Deep veins: mines here keep a fifth of their first yield"); // B3
        }
        if (!body.star && inHomeSystem() && this.civ.inexhaustible(this.civ.homeSys, body.name)) // the tutorial world can't be worked out
            arrayList.add("Mining: never runs out · mines here stop at level " + Civ.HOME_MINE_CAP);
        if (!body.star && civActive() && this.civ != null && this.currentSystem != null && this.galaxy != null && this.currentSystem.owner == this.galaxy) {
            Civ.Colony col = this.civ.colony(this.currentSystem.index, body.name); // A3: what using this world has done to it
            if (col != null) {
                String pl = this.civ.polLine(col);
                if (pl != null) arrayList.add(pl);
                String fl = this.civ.focusLine(col);
                if (fl != null) arrayList.add(fl);
                if (col.farm > 0 && !this.civ.robotic()) arrayList.add(this.civ.openFarm(col) ? "Open farms · rich soil, but pollution reaches them" : "Dome farms · sealed from pollution, the same yield on any world");
            }
            if (this.currentSystem.index != this.civ.homeSys) { // B2: rich veins pay only outside home
                String rl = Materials.richLine(Materials.rich(body));
                if (rl != null) arrayList.add(rl + " · mines here dig up to twice as much of it");
            }
        }
        if ((body.ptype == 7 || body.ptype == 8) && !body.star && civActive() && this.civ != null && this.currentSystem != null
                && this.galaxy != null && this.currentSystem.owner == this.galaxy) { // where fusion builds get their fuel
            arrayList.add(inHomeSystem() ? "Helium-3: none left worth scooping in your home system"
                    : "Helium-3: " + (body.ptype == 7 ? "rich" : "thin") + " · a Helium-3 Scoop or Gas Harvester stockpiles it here");
        }
        if (body.star && Civ.recipesOn && civActive() && this.civ != null && this.currentSystem != null && this.galaxy != null
                && this.currentSystem.owner == this.galaxy && !this.civ.colonies.isEmpty()) { // the key materials stored in this system
            int sys = this.currentSystem.index;
            double[] here = this.civ.matStock.get(sys);
            String h = here == null ? "" : Civ.matsText(here);
            arrayList.add("Stockpile here: " + (h.isEmpty() ? "empty" : h));
            if (this.civ.supplyNet(sys).size() > 1) {
                String n = Civ.matsText(this.civ.matsFor(sys));
                arrayList.add("With the trade network: " + (n.isEmpty() ? "empty" : n));
            }
        }
        return (String[]) arrayList.toArray(new String[0]);
    }

    boolean inHomeSystem() {
        return civActive() && this.civ != null && this.currentSystem != null && this.galaxy != null
                && this.currentSystem.owner == this.galaxy && this.currentSystem.index == this.civ.homeSys;
    }

    /** share of each class (structurals, volatiles, exotics) still in this world (-1: it never had any), or null if your people never mined it */
    double[] seamLeft(Body body) {
        if (!civActive() || this.civ == null || this.currentSystem == null || this.galaxy == null || this.currentSystem.owner != this.galaxy) return null;
        int sys = this.currentSystem.index;
        if (!this.civ.mined.containsKey(Civ.key(sys, body.name))) return null;
        double[] rv = civView.reservesOf(sys, body.name, body.ptype);
        if (rv == null) return null;
        double[] out = new double[3];
        for (int k = 0; k < 3; k++) out[k] = rv[k] <= 1e-9 ? -1 : this.civ.leftOf(sys, body.name, rv, k);
        return out;
    }

    /** this system's habitable-zone distance (a galaxy system knows its dwarfs and binaries; sandbox stars use mass) */
    double hzOf(Body star) {
        Galaxy.StarSys csx = this.galaxy != null && this.currentSystem != null && this.currentSystem.owner == this.galaxy ? this.currentSystem
                : this.currentSystem == null ? this.presetSys : null; // a sandbox unique-system preset knows its zones too
        if (csx != null) {
            Galaxy.StarSys cs = csx;
            for (int i = 0; i < cs.sStars.size(); i++) if (cs.sStars.get(i).name.equals(star.name)) return Galaxy.habitableZone(cs, i);
            return Galaxy.habitableZone(cs);
        }
        return habZone(star.m);
    }

    /** distance used for climate: from the pair's centre of mass in a binary, else from the star itself */
    double hzDist(Body b, Body star) {
        Galaxy.StarSys csx = this.galaxy != null && this.currentSystem != null && this.currentSystem.owner == this.galaxy ? this.currentSystem
                : this.currentSystem == null ? this.presetSys : null;
        if (csx != null && csx.kind == 4) {
            double m = 0, x = 0, y = 0;
            for (Body s : this.bodies) {
                if (s.star && s.alive) {
                    m += s.m;
                    x += s.x * s.m;
                    y += s.y * s.m;
                }
            }
            if (m > 0 && Math.hypot(b.x - x / m, b.y - y / m) > Math.hypot(star.x - x / m, star.y - y / m) * 2) {
                return Math.hypot(b.x - x / m, b.y - y / m); // circles both stars
            }
        }
        return Math.hypot(b.x - star.x, b.y - star.y);
    }

    static double habZone(double d) {
        return 150.0d * Math.pow(d / 20000.0d, 0.9d);
    }

    static double interp(double d, double[] dArr, double[] dArr2) {
        if (d <= dArr[0]) {
            return dArr2[0];
        }
        for (int i = 1; i < dArr.length; i++) {
            if (d <= dArr[i]) {
                return (((dArr2[i] - dArr2[i - 1]) * (d - dArr[i - 1])) / (dArr[i] - dArr[i - 1])) + dArr2[i - 1];
            }
        }
        return dArr2[dArr2.length - 1];
    }

    void contextRow(float f, float f2, float f3, float f4) {
        String str;
        if (this.mode == 2 || this.mode == 4) {
            float f5 = (f + f3) / 2.0f;
            float f6 = 6.0f * this.dp;
            if (this.mode == 4) {
                str = STAR_CHOICES[this.starChoice];
            } else {
                str = this.planetChoice == 0 ? "Random type" : Body.P_NAMES[Body.PICK_TYPES[this.planetChoice - 1]];
            }
            selector(11, 12, str, "TYPE", f, f2, f5 - (f6 / 2.0f), f4);
            selector(13, 14, fmtMass(currentNewMass()), "MASS", f5 + (f6 / 2.0f), f2, f3, f4);
            return;
        }
        if (this.mode == 3) {
            float f7 = f + ((f3 - f) * 0.55f);
            btn(0, 6, 0, MODE_HINTS[this.mode], false, f, f2, f7 - (3.0f * this.dp), f4);
            selector(13, 14, fmtMass(this.newMoonMass), "MOON MASS", f7 + (3.0f * this.dp), f2, f3, f4);
            return;
        }
        btn(0, 6, MODE_ICONS[this.mode], MODE_HINTS[this.mode], false, f, f2, f3, f4);
    }

    void selector(int i, int i2, String str, String str2, float f, float f2, float f3, float f4) {
        float fMin = Math.min(40.0f * this.dp, (f3 - f) * 0.25f);
        boolean z = i != 13;
        btn(i, 2, z ? U_CHIP : U_MENU_BG, null, false, f, f2 + (4.0f * this.dp), f + fMin, f4 - (4.0f * this.dp));
        btn(0, 3, 0, str, false, f + fMin, f2, f3 - fMin, f4).sub = str2;
        btn(i2, 2, z ? U_GALAXY : U_MENU_CLOSE, null, false, f3 - fMin, f2 + (4.0f * this.dp), f3, f4 - (4.0f * this.dp));
    }

    void timeRow(float f, float f2, float f3, float f4) {
        float f5 = (f3 - f) / 6.0f;
        btn(1, 5, this.paused ? 11 : 10, this.paused ? "Play" : "Pause", this.paused, f, f2, f + f5, f4);
        btn(2, 5, 12, "Slower", false, f + f5, f2, f + (2.0f * f5), f4);
        btn(0, 7, 0, speedLabel(), false, f + (2.0f * f5), f2, f + (3.0f * f5), f4).sub = "per second";
        btn(3, 5, 13, "Faster", false, f + (3.0f * f5), f2, f + (4.0f * f5), f4);
        btn(4, 5, 14, "Follow", this.follow, f + (4.0f * f5), f2, f + (5.0f * f5), f4);
        btn(5, 5, 15, "Reset", false, f + (5.0f * f5), f2, f3, f4);
    }

    Btn hitUi(float f, float f2) {
        if (this.worldInput) return null; // a 3D pointer on the world never lands on the flat HUD's buttons
        // Back is drawn over the scrolling lists (rows scrolled under the top bar are clipped), so it wins the tap
        for (int i = 0; i < this.uiN; i++) {
            Btn btn = this.ui.get(i);
            if (btn.id == U_S_BACK && btn.r.contains(f, f2)) return btn;
        }

        for (int i = this.uiN - 1; i >= 0; i--) {
            Btn btn = this.ui.get(i);
            // The NAG account popover handles its own input, and must not shadow other UI.
            if (btn.id == U_T_SOCIAL || (socialMenu && i >= socialOverlayFirst)) continue;
            if (btn.r.contains(f, f2)) {
                return btn;
            }
        }
        return null;
    }

    void onUi(int i) {
        if (i >= 1 && i <= 3 && coop != null && (coop.vsMode() || (!coop.host() && coop.net.remoteDedicated))) {
            toast("Time controls are locked in this multiplayer mode");
            return;
        }
        boolean z;
        boolean z2 = true;
        z2 = true;
        if (i < U_ACT || i >= 950) {
            if (i < U_PICK) {
                if (i < U_POWER) {
                    switch (i) {
                        case 1:
                            this.paused = !this.paused;
                            if (this.coop != null) this.coop.timeChanged();
                            break;
                        case 2:
                            this.speedIdx = Math.max(0, Math.min(speeds().length - 1, this.speedIdx) - 1);
                            if (this.coop != null) this.coop.timeChanged();
                            break;
                        case 3:
                            this.speedIdx = Math.max(0, Math.min(speeds().length - 1, this.speedIdx + 1));
                            if (this.coop != null) this.coop.timeChanged();
                            break;
                        case Body.P_ICE /* 4 */:
                        case 17:
                            this.follow = this.follow ? false : true;
                            break;
                        case Body.P_LAVA /* 5 */:
                            if (this.currentSystem != null) {
                                boolean z3 = this.currentSystem.saved != null || this.sceneDirty;
                                forgetSystem(this.currentSystem);
                                boolean z4 = (this.currentSystem.x == this.currentSystem.hx && this.currentSystem.y == this.currentSystem.hy) ? false : true;
                                Iterator<Galaxy.StarSys> it = this.galaxy.systems.iterator();
                                boolean z5 = z4;
                                while (true) {
                                    boolean z6 = z5;
                                    if (it.hasNext()) {
                                        Galaxy.StarSys next = it.next();
                                        if (next.merged && next.mergedInto == this.currentSystem.index) {
                                            next.merged = false;
                                            next.mergedInto = -1;
                                            z = true;
                                        } else {
                                            z = z6;
                                        }
                                        z5 = z;
                                    } else {
                                        this.currentSystem.x = this.currentSystem.hx;
                                        this.currentSystem.y = this.currentSystem.hy;
                                        this.currentSystem.arrivals.clear();
                                        if (z6) {
                                            this.galaxy.rebuildLanes();
                                            this.routeGalaxy = null;
                                            this.laneSys = null;
                                        }
                                        loadSystem(this.currentSystem);
                                        toast(z3 ? "Reset " + this.sceneName + " to how it was first discovered" : "Reset " + this.sceneName);
                                        break;
                                    }
                                }
                            } else {
                                loadPreset(this.preset);
                                toast("Reset " + this.sceneName);
                            }
                            break;
                        case Body.P_TOXIC /* 6 */:
                            this.preset = (this.preset + 1) % PRESETS.length;
                            if (this.preset == 4) this.uniquePreset = this.rnd.nextInt(Notables.count());
                            loadPreset(this.preset);
                            if (this.preset != 4) toast(PRESETS[this.preset]);
                            break;
                        case Body.P_GAS /* 7 */:
                            this.trails = this.trails ? false : true;
                            if (!this.trails) {
                                Iterator<Body> it2 = this.bodies.iterator();
                                while (it2.hasNext()) {
                                    it2.next().clearTrail();
                                }
                            }
                            break;
                        case Body.P_ICEGIANT /* 8 */:
                            this.helpOpen = true;
                            break;
                        case Body.P_COMET /* 9 */:
                            this.uiHidden = true;
                            toast("Tap the eye in the corner to bring the controls back");
                            break;
                        case Body.P_BIO /* 10 */:
                            this.uiHidden = false;
                            break;
                        case 11:
                        case 12:
                            int i2 = i != 12 ? -1 : 1;
                            if (this.mode == 4) {
                                this.starChoice = ((this.starChoice + i2) + STAR_CHOICES.length) % STAR_CHOICES.length;
                                this.newStarMass = STAR_MASS[this.starChoice];
                            } else {
                                int length = Body.PICK_TYPES.length + 1;
                                this.planetChoice = ((i2 + this.planetChoice) + length) % length;
                                this.newPlanetMass = this.planetChoice == 0 ? 6.0d : PLANET_MASS[this.planetChoice - 1];
                            }
                            break;
                        case 13:
                        case 14:
                            double d = i == 14 ? 1.5d : 0.6666666666666666d;
                            if (this.mode == 4) {
                                this.newStarMass = clamp(this.newStarMass * d, STAR_MIN[this.starChoice], STAR_MAX[this.starChoice]);
                            } else if (this.mode == 3) {
                                this.newMoonMass = clamp(this.newMoonMass * d, 0.002d, 5.0d);
                            } else {
                                int i3 = this.planetChoice != 0 ? Body.PICK_TYPES[this.planetChoice - 1] : -1;
                                if (i3 != 7 && i3 != 8) {
                                    z2 = false;
                                }
                                this.newPlanetMass = clamp(this.newPlanetMass * d, z2 ? 8.0d : 0.05d, (this.planetChoice == 0 || z2) ? 3000.0d : 19.0d);
                            }
                            break;
                        case 15:
                        case 16:
                            if (this.selected != null) {
                                this.selected.m = clamp(this.selected.m * (i == 15 ? 1.5d : 0.6666666666666666d), 0.001d, 300000.0d);
                                this.selected.updateRadius();
                                this.selected.accreted();
                            }
                            break;
                        case U_CARD_CLOSE /* 18 */:
                            this.selected = null;
                            break;
                        case U_MENU /* 19 */:
                        case U_CHIP /* 23 */:
                            this.menuOpen = true;
                            this.menuScroll = 0.0f;
                            cancelAim();
                            break;
                        case U_POWER_OFF /* 20 */:
                            setMode(0);
                            this.modeFromPanel = false;
                            break;
                        case U_MENU_CLOSE /* 21 */:
                        case U_MENU_BG /* 22 */:
                        case U_GAL_BACK /* 25 */:
                        case U_GAL_LIFE /* 26 */:
                        case U_GAL_RANDOM /* 27 */:
                        case U_GAL_TRAVEL /* 28 */:
                        case U_GAL_CLOSE /* 29 */:
                        case U_GEN_OPEN /* 30 */:
                        case U_GEN_DONE /* 31 */:
                        case U_GEN_SHAPE_PREV /* 32 */:
                        case U_GEN_SHAPE_NEXT /* 33 */:
                        case U_GEN_SIZE_PREV /* 34 */:
                        case U_GEN_SIZE_NEXT /* 35 */:
                        case U_GEN_REROLL /* 36 */:
                        case 37:
                        case 38:
                        case 39:
                        default:
                            if (i >= U_ACT && i < ACT_NAMES.length + U_ACT) {
                                bodyAction(i - 900);
                                break;
                            }
                            break;
                        case U_GALAXY /* 24 */:
                            openGalaxy();
                            break;
                        case U_MENU_GAME /* 40 */:
                            openGamePauseMenu();
                            break;
                        case U_GUIDE:
                            openGuide();
                            break;
                    }
                    return;
                }
                setMode(i - 100);
                this.modeFromPanel = false;
                return;
            }
            setMode(i - 300);
            this.menuOpen = false;
            this.modeFromPanel = false;
            return;
        }
        bodyAction(i - 900);
    }

    void drawUi(Canvas canvas) {
        buildUi();
        if (this.uiHidden) {
            this.menuOpen = false;
        }
        if (this.menuOpen) {
            buildMenu();
        }
        float width = getWidth();
        if (!this.uiHidden) {
            if (this.topGradH != this.topBarH) {
                this.topGradH = this.topBarH;
                this.topGrad = new LinearGradient(0.0f, 0.0f, 0.0f, this.topBarH * 1.5f, -435812076, 395540, Shader.TileMode.CLAMP);
            }
            this.paint.setStyle(Paint.Style.FILL);
            this.paint.setShader(this.topGrad);
            canvas.drawRect(0.0f, 0.0f, width, this.topBarH * 1.5f, this.paint);
            this.paint.setShader(null);
            float f = this.dp * 14.0f;
            float f2 = (width - (5.0f * (width < 430.0f * this.dp ? 44.0f : 50.0f) * this.dp)) - (this.dp * 26.0f); // left of the five top-bar buttons
            this.text.setTextAlign(Paint.Align.LEFT);
            this.text.setFakeBoldText(true);
            fitText(this.sceneName, f2, 17.0f * this.dp);
            this.text.setColor(-1);
            canvas.drawText(this.sceneName, f, this.dp * 24.0f, this.text);
            this.text.setFakeBoldText(false);
            String str = this.bodies.size() + " bodies  ·  " + calendar() + (this.paused ? "  ·  PAUSED" : "");
            fitText(str, f2, 12.0f * this.dp);
            this.text.setColor(this.paused ? -14224 : -1711276033);
            canvas.drawText(str, f, 43.0f * this.dp, this.text);
            panel(canvas, this.panelRect, 18.0f * this.dp, -536145886);
            if (this.selected != null && this.bodyPanelShown) {
                drawBodyPanel(canvas);
            }
        }
        int i = this.menuOpen ? this.menuFirst : this.uiN;
        for (int i2 = 0; i2 < i; i2++) {
            drawBtn(canvas, this.ui.get(i2));
        }
        if (this.menuOpen) {
            drawMenu(canvas);
        }
        drawSocialOverlay(canvas);
        drawToasts(canvas);
        if (this.helpOpen) {
            drawHelp(canvas);
        }
    }

    void panel(Canvas canvas, RectF rectF, float f, int i) {
        this.paint.setStyle(Paint.Style.FILL);
        this.paint.setColor(i);
        canvas.drawRoundRect(rectF, f, f, this.paint);
        this.paint.setStyle(Paint.Style.STROKE);
        this.paint.setStrokeWidth(1.0f * this.dp);
        this.paint.setColor(SolarSimTheme.BORDER);
        canvas.drawRoundRect(rectF, f, f, this.paint);
        this.paint.setStyle(Paint.Style.FILL);
    }

    /** fitText, then cut the line short with an ellipsis if it still does not fit */
    String fitLine(String str, float f, float f2) {
        fitText(str, f, f2);
        if (this.text.measureText(str) <= f) return str;
        int n = this.text.breakText(str, true, f - this.text.measureText("…"), null);
        int sp = str.lastIndexOf(' ', n);
        if (sp > n * 2 / 3) n = sp;
        return str.substring(0, Math.max(0, n)).trim() + "…";
    }

    /** the string cut to fit maxW at the current text size, ending in "…" if it had to be cut */
    String ellipsize(String str, float maxW) {
        if (maxW <= 0 || this.text.measureText(str) <= maxW) return str;
        int n = this.text.breakText(str, true, Math.max(0, maxW - this.text.measureText("…")), null);
        return str.substring(0, Math.max(0, n)).trim() + "…";
    }

    void fitText(String str, float f, float f2) {
        this.text.setTextSize(f2);
        float fMeasureText = this.text.measureText(str);
        if (fMeasureText <= f || fMeasureText <= 0.0f) {
            return;
        }
        // The old 8dp minimum made long labels physically wider than
        // narrow buttons, so adjacent texts collided. Use the measured
        // width rather than forcing a minimum larger than its container.
        this.text.setTextSize(Math.max(1.0f * this.dp, (f2 * f) / fMeasureText));
    }

    void drawBtn(Canvas canvas, Btn btn) {
        if (btn.id == U_T_ROSTER_CODE) {
            drawCodeEye(canvas, btn.r);
            return;
        }
        if (btn.id == U_T_SOCIAL) {
            RectF r = btn.r;
            float cx = r.centerX(), cy = r.centerY(), radius = Math.min(r.width(), r.height()) * 0.5f;
            this.paint.setStyle(Paint.Style.FILL);
            boolean paintedAvatar = this.host != null && this.host.drawNagAvatar(canvas, r);
            if (!paintedAvatar) {
                this.paint.setColor(SolarSimTheme.SURFACE);
                canvas.drawCircle(cx, cy, radius, this.paint);
            this.paint.setColor(SolarSimTheme.PLANET_BLUE);
            canvas.drawCircle(cx, cy - radius * 0.23f, radius * 0.27f, this.paint);
            this.tmpRect.set(cx - radius * 0.52f, cy + radius * 0.10f,
                    cx + radius * 0.52f, cy + radius * 0.85f);
            canvas.drawOval(this.tmpRect, this.paint);
            }
            this.paint.setStyle(Paint.Style.STROKE);
            this.paint.setColor(this.activeButton == btn.id ? SolarSimTheme.SOLAR_LIGHT : SolarSimTheme.BORDER);
            this.paint.setStrokeWidth(Math.max(dp, radius * 0.09f));
            canvas.drawCircle(cx, cy, radius * 0.95f, this.paint);
            this.paint.setStyle(Paint.Style.FILL);
            return;
        }
        float f;
        ArrayList<String> arrayListWrap;
        int i;
        int i2;
        int i3;
        boolean z = this.activeButton == btn.id && btn.id != 0;
        RectF rectF = btn.r;
        float fCenterX = rectF.centerX();
        float fCenterY = rectF.centerY();
        int i4 = btn.on ? -1 : -637534209;
        switch (btn.style) {
            case 0:
                float f2 = 12.0f * this.dp;
                this.paint.setStyle(Paint.Style.FILL);
                Paint paint = this.paint;
                if (btn.on) {
                    i3 = 1429901280;
                } else {
                    i3 = z ? 872415231 : 352321535;
                }
                paint.setColor(i3);
                canvas.drawRoundRect(rectF, f2, f2, this.paint);
                if (btn.on) {
                    this.paint.setStyle(Paint.Style.STROKE);
                    this.paint.setStrokeWidth(1.5f * this.dp);
                    this.paint.setColor(SolarSimTheme.SOLAR);
                    canvas.drawRoundRect(rectF, f2, f2, this.paint);
                    this.paint.setStyle(Paint.Style.FILL);
                }
                this.icons.draw(canvas, btn.icon, fCenterX, (rectF.height() * 0.38f) + rectF.top, Math.min(11.0f * this.dp, rectF.height() * 0.2f), btn.on ? -1 : -859843329);
                this.text.setTextAlign(Paint.Align.CENTER);
                this.text.setFakeBoldText(btn.on);
                fitText(btn.label, rectF.width() - (this.dp * 6.0f), 10.5f * this.dp);
                this.text.setColor(btn.on ? -1 : -1275068417);
                canvas.drawText(btn.label, fCenterX, rectF.bottom - (9.0f * this.dp), this.text);
                this.text.setFakeBoldText(false);
                break;
            case 1:
                float fMin = Math.min(rectF.width(), rectF.height()) / 2.0f;
                this.paint.setStyle(Paint.Style.FILL);
                Paint paint2 = this.paint;
                if (z) {
                    i2 = 1442840575;
                } else if (btn.on) {
                    i2 = 1429901280;
                } else {
                    i2 = this.uiHidden ? -1726998480 : 587202559;
                }
                paint2.setColor(i2);
                canvas.drawCircle(fCenterX, fCenterY, fMin, this.paint);
                this.icons.draw(canvas, btn.icon, fCenterX, fCenterY, 0.45f * fMin, i4);
                break;
            case 2:
                float fHeight = rectF.height() / 2.0f;
                this.paint.setStyle(Paint.Style.FILL);
                Paint paint3 = this.paint;
                if (z) {
                    i = 1442840575;
                } else {
                    i = btn.on ? 1429901280 : 536870911;
                }
                paint3.setColor(i);
                canvas.drawRoundRect(rectF, fHeight, fHeight, this.paint);
                if (btn.label == null) {
                    this.icons.draw(canvas, btn.icon, fCenterX, fCenterY, 0.24f * rectF.height(), i4);
                } else if (btn.icon < 0) {
                    this.text.setTextAlign(Paint.Align.CENTER);
                    fitText(btn.label, rectF.width() - (10.0f * this.dp), 11.0f * this.dp);
                    this.text.setColor(i4);
                    canvas.drawText(btn.label, fCenterX, (this.text.getTextSize() * 0.35f) + fCenterY, this.text);
                } else {
                    float fHeight2 = rectF.height() * 0.22f;
                    this.text.setTextAlign(Paint.Align.LEFT);
                    fitText(btn.label, (rectF.width() - (fHeight2 * 2.0f)) - (22.0f * this.dp), 11.0f * this.dp);
                    float fMeasureText = (fCenterX - ((this.text.measureText(btn.label) + ((fHeight2 * 2.0f) + (this.dp * 6.0f))) / 2.0f)) + fHeight2;
                    this.icons.draw(canvas, btn.icon, fMeasureText, fCenterY, fHeight2, i4);
                    this.text.setColor(i4);
                    canvas.drawText(btn.label, fMeasureText + fHeight2 + (this.dp * 6.0f), (this.text.getTextSize() * 0.35f) + fCenterY, this.text);
                }
                break;
            case 3:
                this.text.setTextAlign(Paint.Align.CENTER);
                this.text.setTextSize(8.5f * this.dp);
                this.text.setColor(-2130706433);
                if (btn.sub != null) {
                    canvas.drawText(btn.sub, fCenterX, rectF.top + (15.0f * this.dp), this.text);
                }
                this.text.setFakeBoldText(true);
                fitText(btn.label, rectF.width() - (this.dp * 4.0f), btn.sub == null ? 14.0f * this.dp : 13.0f * this.dp);
                this.text.setColor(-1);
                canvas.drawText(btn.label, fCenterX, btn.sub == null ? (5.0f * this.dp) + fCenterY : rectF.bottom - (14.0f * this.dp), this.text);
                this.text.setFakeBoldText(false);
                break;
            case Body.P_LAVA /* 5 */:
                float f3 = 10.0f * this.dp;
                this.paint.setStyle(Paint.Style.FILL);
                if (z || btn.on) {
                    this.paint.setColor(z ? 872415231 : 1077579744);
                    this.tmpRect.set(rectF.left + (this.dp * 2.0f), rectF.top, rectF.right - (this.dp * 2.0f), rectF.bottom);
                    canvas.drawRoundRect(this.tmpRect, f3, f3, this.paint);
                }
                float fMin2 = Math.min(9.0f * this.dp, rectF.height() * 0.2f);
                Icons icons = this.icons;
                int i5 = btn.icon;
                float fHeight3 = (rectF.height() * 0.38f) + rectF.top;
                if (btn.on) {
                    i4 = SolarSimTheme.SOLAR;
                }
                icons.draw(canvas, i5, fCenterX, fHeight3, fMin2, i4);
                this.text.setTextAlign(Paint.Align.CENTER);
                fitText(btn.label, rectF.width() - (this.dp * 4.0f), 9.5f * this.dp);
                this.text.setColor(btn.on ? -4202241 : -1711276033);
                canvas.drawText(btn.label, fCenterX, rectF.bottom - (this.dp * 6.0f), this.text);
                break;
            case Body.P_TOXIC /* 6 */:
                float f4 = 12.0f * this.dp;
                float f5 = rectF.left + (10.0f * this.dp);
                this.paint.setStyle(Paint.Style.FILL);
                this.paint.setColor(285212671);
                canvas.drawRoundRect(rectF, f4, f4, this.paint);
                if (btn.icon != 0 || this.mode == 0) {
                    this.icons.draw(canvas, btn.icon, f5 + (9.0f * this.dp), fCenterY, this.dp * 8.0f, -862990081);
                    f = (26.0f * this.dp) + f5;
                } else {
                    f = f5;
                }
                this.text.setTextAlign(Paint.Align.LEFT);
                float f6 = (rectF.right - (8.0f * this.dp)) - f;
                this.text.setTextSize(11.5f * this.dp);
                ArrayList<String> arrayListWrap2 = wrap(btn.label, f6);
                if (arrayListWrap2.size() > 2) {
                    this.text.setTextSize(10.0f * this.dp);
                    arrayListWrap = wrap(btn.label, f6);
                } else {
                    arrayListWrap = arrayListWrap2;
                }
                float textSize = 1.25f * this.text.getTextSize();
                float textSize2 = (this.text.getTextSize() * 0.35f) + (fCenterY - (((arrayListWrap.size() - 1) * textSize) / 2.0f));
                this.text.setColor(-855638017);
                for (int i6 = 0; i6 < arrayListWrap.size() && i6 < 3; i6++) {
                    canvas.drawText(arrayListWrap.get(i6), f, (i6 * textSize) + textSize2, this.text);
                }
                break;
            case Body.P_GAS /* 7 */:
                this.text.setTextAlign(Paint.Align.CENTER);
                this.text.setFakeBoldText(true);
                fitText(btn.label, rectF.width() - (this.dp * 4.0f), 15.0f * this.dp);
                this.text.setColor(this.paused ? 1728053247 : -1);
                canvas.drawText(btn.label, fCenterX, (3.0f * this.dp) + fCenterY, this.text);
                this.text.setFakeBoldText(false);
                this.text.setTextSize(9.5f * this.dp);
                this.text.setColor(-2130706433);
                canvas.drawText(btn.sub, fCenterX, rectF.bottom - (this.dp * 6.0f), this.text);
                break;
            case Body.P_ICEGIANT /* 8 */:
                drawChip(canvas, btn, z);
                break;
            case Body.P_COMET /* 9 */:
                drawPowerCard(canvas, btn, z);
                break;
            case Body.P_BIO /* 10 */:
                drawHead(canvas, btn);
                break;
            case 11:
            case 12:
            case 13:
            case 14:
            case 15:
            case 16:
            case ST_COMMANDER:
            case ST_NOTE:
            case ST_PANEL:
                drawScreenBtn(canvas, btn, z);
                break;
            case 17:
                drawResChip(canvas, btn);
                break;
            case ST_SOCIAL:
            case ST_SOCIAL_FRIEND:
                drawSocialPopoverButton(canvas, btn, z);
                break;
        }
    }

    /** A compact, accessible social button: no phantom icon taking 54dp of width. */
    void drawSocialPopoverButton(Canvas canvas, Btn btn, boolean hovered) {
        RectF r = btn.r;
        float d = dp, radius = Math.min(12.0f * d, r.height() * 0.3f);
        this.paint.setStyle(Paint.Style.FILL);
        this.paint.setColor(btn.off ? 0xa014193e : hovered ? 0xe0344169 : 0xc0202a52);
        canvas.drawRoundRect(r, radius, radius, this.paint);
        this.paint.setStyle(Paint.Style.STROKE);
        this.paint.setColor(btn.off ? 0x40576b99 : 0x8c6685c0);
        this.paint.setStrokeWidth(d);
        canvas.drawRoundRect(r, radius, radius, this.paint);
        this.paint.setStyle(Paint.Style.FILL);
        boolean friend = btn.style == ST_SOCIAL_FRIEND;
        float left = friend ? r.left + 51.0f * d : r.centerX();
        float width = friend ? Math.max(12.0f * d, r.right - left - 8.0f * d)
                : Math.max(12.0f * d, r.width() - 16.0f * d);
        boolean subtitle = btn.sub != null && r.height() >= 35.0f * d;
        this.text.setTextAlign(friend ? Paint.Align.LEFT : Paint.Align.CENTER);
        this.text.setFakeBoldText(false);
        fitText(btn.label == null ? "" : btn.label, width,
                Math.min(13.0f * d, r.height() * 0.35f));
        this.text.setColor(btn.off ? SolarSimTheme.MUTED_TEXT : SolarSimTheme.TEXT);
        canvas.drawText(btn.label == null ? "" : btn.label, left,
                subtitle ? r.centerY() - 1.0f * d : r.centerY() + this.text.getTextSize() * 0.33f,
                this.text);
        if (subtitle) {
            fitText(btn.sub, width, Math.min(10.5f * d, r.height() * 0.25f));
            this.text.setColor(btn.off ? SolarSimTheme.MUTED_TEXT : SolarSimTheme.SECONDARY_TEXT);
            canvas.drawText(btn.sub, left, r.centerY() + 13.0f * d, this.text);
        }
    }

    ArrayList<String> wrap(String str, float f) {
        ArrayList<String> arrayList = new ArrayList<>();
        String[] strArrSplit = str.split(" ");
        StringBuilder sb = new StringBuilder();
        for (String str2 : strArrSplit) {
            String str3 = sb.length() == 0 ? str2 : ((Object) sb) + " " + str2;
            if (sb.length() > 0 && this.text.measureText(str3) > f) {
                arrayList.add(sb.toString());
                sb.setLength(0);
                sb.append(str2);
            } else {
                sb.setLength(0);
                sb.append(str3);
            }
        }
        if (sb.length() > 0) {
            arrayList.add(sb.toString());
        }
        return arrayList;
    }

    void drawToasts(Canvas canvas) {
        long jCurrentTimeMillis = System.currentTimeMillis();
        for (int size = this.toastText.size() - 1; size >= 0; size--) {
            if (jCurrentTimeMillis - this.toastTime.get(size).longValue() > 3800) {
                this.toastText.remove(size);
                this.toastTime.remove(size);
            }
        }
        // Notifications are viewport overlays: center them on the full screen, not the world panel.
        float width = getWidth();
        float f = this.uiHidden ? 60.0f * this.dp : this.topBarH + (10.0f * this.dp);
        // the controls page says what changed while you look at it: in its empty title bar, or at the bottom of a narrow screen
        if (this.screen == 4 && this.showKeys) f = width >= 640.0f * this.dp ? 8.0f * this.dp : getHeight() - (80.0f * this.dp);
        this.text.setTextAlign(Paint.Align.CENTER);
        int i = 0;
        float f2 = f;
        while (i < this.toastText.size()) {
            String str = this.toastText.get(i);
            long jLongValue = jCurrentTimeMillis - this.toastTime.get(i).longValue();
            float fMax = jLongValue < 200 ? jLongValue / 200.0f : jLongValue > 3200 ? Math.max(0.0f, (3800 - jLongValue) / 600.0f) : 1.0f;
            // one line, shrunk a little if need be; a long message wraps onto more lines instead of running off the screen
            float maxW = width - (64.0f * this.dp);
            fitText(str, maxW, 13.0f * this.dp);
            ArrayList<String> lines;
            if (this.text.getTextSize() < 11.0f * this.dp - 0.01f) {
                this.text.setTextSize(11.0f * this.dp);
                lines = wrap(str, maxW);
                if (lines.size() > 4) { // very long: the fourth line ends with "…"
                    while (lines.size() > 4) lines.remove(lines.size() - 1);
                    lines.set(3, lines.get(3) + " …");
                }
            } else {
                lines = new ArrayList<>();
                lines.add(str);
            }
            float fMeasureText = 0;
            for (String ln : lines) fMeasureText = Math.max(fMeasureText, Math.min(maxW, this.text.measureText(ln)));
            float lineH = this.text.getTextSize() * 1.3f;
            float f3 = lines.size() == 1 ? 32.0f * this.dp : lines.size() * lineH + 14.0f * this.dp;
            float rad = Math.min(f3 / 2.0f, 16.0f * this.dp);
            this.tmpRect.set(((width / 2.0f) - (fMeasureText / 2.0f)) - (16.0f * this.dp), f2, (fMeasureText / 2.0f) + (width / 2.0f) + (16.0f * this.dp), f2 + f3);
            this.paint.setStyle(Paint.Style.FILL);
            // the plate turns solid well before its text does (and stays solid until the text has gone),
            // so whatever is under a toast never shows through it while it fades
            float plate = Math.min(1f, fMax * 4f);
            this.paint.setColor((((int) (238.0f * plate)) << U_GALAXY) | 1055283);
            canvas.drawRoundRect(this.tmpRect, rad, rad, this.paint);
            this.paint.setStyle(Paint.Style.STROKE);
            this.paint.setStrokeWidth(1.0f * this.dp);
            this.paint.setColor((((int) (112.0f * plate)) << U_GALAXY) | 5944575);
            canvas.drawRoundRect(this.tmpRect, rad, rad, this.paint);
            this.paint.setStyle(Paint.Style.FILL);
            this.text.setColor((((int) (fMax * 255.0f)) << U_GALAXY) | 16777215);
            float ty = f2 + f3 / 2.0f - (lines.size() - 1) * lineH / 2.0f + this.text.getTextSize() * 0.35f;
            for (String ln : lines) {
                canvas.drawText(ln, width / 2.0f, ty, this.text);
                ty += lineH;
            }
            i++;
            f2 += (6.0f * this.dp) + f3;
        }
        drawAchievementPopup(canvas);
    }

    // ---- Achievement unlocked popup banner (used for local unlocks & providers without a native OS overlay) ----
    private final java.util.ArrayDeque<String[]> achPopupQueue = new java.util.ArrayDeque<>();
    private String achPopupTitle;
    private String achPopupSub;
    private String achPopupIconKey;
    private long achPopupStartMs;
    private static final long ACH_POPUP_DURATION_MS = 4200L;

    void queueAchievementPopup(String iconKey, String title, String subtitle) {
        String t = title == null ? "Achievement Unlocked" : title;
        String s = subtitle == null ? "Achievement Unlocked" : subtitle;
        String k = iconKey == null ? "" : iconKey;
        synchronized (this.achPopupQueue) {
            if (t.equals(this.achPopupTitle)
                    && k.equals(this.achPopupIconKey == null ? "" : this.achPopupIconKey)) {
                return;
            }
            for (String[] existing : this.achPopupQueue) {
                if (existing.length > 2 && t.equals(existing[0]) && k.equals(existing[2])) {
                    return;
                }
            }
            if (this.achPopupQueue.size() < 24) {
                this.achPopupQueue.addLast(new String[]{t, s, k});
            }
        }
        postInvalidate();
    }

    void drawAchievementPopup(Canvas canvas) {
        long now = System.currentTimeMillis();
        if (this.achPopupTitle != null && now - this.achPopupStartMs >= ACH_POPUP_DURATION_MS) {
            this.achPopupTitle = null;
            this.achPopupSub = null;
            this.achPopupIconKey = null;
        }
        if (this.achPopupTitle == null) {
            synchronized (this.achPopupQueue) {
                String[] next = this.achPopupQueue.pollFirst();
                if (next != null) {
                    this.achPopupTitle = next[0];
                    this.achPopupSub = next[1];
                    this.achPopupIconKey = next.length > 2 ? next[2] : "";
                    this.achPopupStartMs = now;
                }
            }
        }
        if (this.achPopupTitle == null) return;
        long elapsed = Math.max(0L, now - this.achPopupStartMs);
        float alpha = elapsed < 320L ? elapsed / 320.0f
                : elapsed > ACH_POPUP_DURATION_MS - 450L
                ? Math.max(0.0f, (ACH_POPUP_DURATION_MS - elapsed) / 450.0f) : 1.0f;
        float slide = (1.0f - Math.min(1.0f, elapsed / 280.0f)) * (-24.0f * this.dp);
        float width = getWidth();
        float d = this.dp;
        float cardW = Math.min(width - 28.0f * d, 380.0f * d);
        float cardH = 62.0f * d;
        float left = (width - cardW) / 2.0f;
        float top = 16.0f * d + slide;
        this.tmpRect.set(left, top, left + cardW, top + cardH);
        float rad = 12.0f * d;
        int plateAlpha = (int) (242.0f * alpha);
        this.paint.setStyle(Paint.Style.FILL);
        this.paint.setColor((plateAlpha << 24) | 0x101829);
        canvas.drawRoundRect(this.tmpRect, rad, rad, this.paint);
        this.paint.setStyle(Paint.Style.STROKE);
        this.paint.setStrokeWidth(2.0f * d);
        this.paint.setColor(((int) (220.0f * alpha) << 24) | (SolarSimTheme.SOLAR & 0xFFFFFF));
        canvas.drawRoundRect(this.tmpRect, rad, rad, this.paint);
        this.paint.setStyle(Paint.Style.FILL);
        float sq = 42.0f * d;
        float ix = left + 10.0f * d;
        float iy = top + (cardH - sq) / 2.0f;
        android.graphics.Bitmap bmp = (this.achPopupIconKey != null && !this.achPopupIconKey.isEmpty())
                ? achievementIcons().getBitmap(this.achPopupIconKey, Math.max(32, Math.round(sq)), true) : null;
        if (bmp != null) {
            this.paint.setAlpha((int) (255.0f * alpha));
            this.tmpRect.set(ix, iy, ix + sq, iy + sq);
            canvas.drawBitmap(bmp, null, this.tmpRect, this.paint);
            this.paint.setAlpha(255);
        } else {
            this.icons.draw(canvas, Icons.FLAG, ix + sq / 2.0f, iy + sq / 2.0f, 24.0f * d,
                    ((int) (255.0f * alpha) << 24) | (SolarSimTheme.SOLAR & 0xFFFFFF));
        }
        float textLeft = ix + sq + 12.0f * d;
        float textW = (left + cardW) - textLeft - 12.0f * d;
        this.text.setTextAlign(Paint.Align.LEFT);
        this.text.setFakeBoldText(true);
        this.text.setColor(((int) (255.0f * alpha) << 24) | (SolarSimTheme.SOLAR_LIGHT & 0xFFFFFF));
        String subLine = fitLine(this.achPopupSub, textW, 11.0f * d);
        canvas.drawText(subLine, textLeft, top + 24.0f * d, this.text);
        this.text.setColor(((int) (255.0f * alpha) << 24) | 0xFFFFFF);
        String titleLine = fitLine(this.achPopupTitle, textW, 14.0f * d);
        canvas.drawText(titleLine, textLeft, top + 44.0f * d, this.text);
        this.text.setFakeBoldText(false);
        postInvalidate();
    }

    void drawHelp(Canvas canvas) {
        float f;
        float width = getWidth();
        float height = getHeight();
        this.paint.setStyle(Paint.Style.FILL);
        this.paint.setColor(-872415232);
        fillScreen(canvas, this.paint);
        float fMin = Math.min(width - (24.0f * this.dp), 460.0f * this.dp);
        float f2 = (width - fMin) / 2.0f;
        ArrayList arrayList = new ArrayList();
        ArrayList arrayList2 = new ArrayList();
        float f3 = (fMin - (40.0f * this.dp)) - (30.0f * this.dp);
        this.text.setTextSize(12.0f * this.dp);
        arrayList.add("How to play");
        arrayList2.add(-1);
        for (String str : new String[]{"Drag empty space to pan, pinch to zoom", "Double-tap empty space to re-centre", "Tap a body to select it and see its details", "Pick a power at the bottom; choose None to just watch", "Tap Galaxy (top) to travel to any of hundreds of star systems", "Menu (top) saves your game and returns to the title screen"}) {
            Iterator<String> it = wrap(str, (30.0f * this.dp) + f3).iterator();
            while (it.hasNext()) {
                arrayList.add(it.next());
                arrayList2.add(-2);
            }
        }
        arrayList.add("Powers");
        arrayList2.add(-1);
        int i = 1;
        while (true) {
            int i2 = i;
            if (i2 >= MODE_NAMES.length) {
                break;
            }
            arrayList.add(MODE_NAMES[i2]);
            arrayList2.add(Integer.valueOf(i2));
            Iterator<String> it2 = wrap(MODE_HINTS[i2], f3).iterator();
            while (it2.hasNext()) {
                arrayList.add(it2.next());
                arrayList2.add(-3);
            }
            i = i2 + 1;
        }
        float f4 = 17.0f * this.dp;
        float f5 = 0.0f;
        Iterator it3 = arrayList2.iterator();
        while (true) {
            f = f5;
            if (!it3.hasNext()) {
                break;
            }
            int iIntValue = ((Integer) it3.next()).intValue();
            f5 = (iIntValue == -1 ? 30.0f * this.dp : iIntValue >= 0 ? 20.0f * this.dp : f4) + f;
        }
        float fMin2 = Math.min(1.0f, (height - (90.0f * this.dp)) / f);
        float f6 = (f * fMin2) + (56.0f * this.dp);
        float f7 = (height - f6) / 2.0f;
        this.tmpRect.set(f2, f7, f2 + fMin, f7 + f6);
        panel(canvas, this.tmpRect, 18.0f * this.dp, -267710430);
        float f8 = f7 + (20.0f * this.dp);
        this.text.setTextAlign(Paint.Align.LEFT);
        int i3 = 0;
        while (true) {
            int i4 = i3;
            if (i4 < arrayList.size()) {
                int iIntValue2 = ((Integer) arrayList2.get(i4)).intValue();
                if (iIntValue2 == -1) {
                    float f9 = f8 + (22.0f * this.dp * fMin2);
                    this.text.setFakeBoldText(true);
                    this.text.setTextSize(15.0f * this.dp * fMin2);
                    this.text.setColor(SolarSimTheme.SOLAR);
                    canvas.drawText((String) arrayList.get(i4), (20.0f * this.dp) + f2, f9, this.text);
                    this.text.setFakeBoldText(false);
                    f8 = f9 + (8.0f * this.dp * fMin2);
                } else if (iIntValue2 >= 0) {
                    float f10 = f8 + (20.0f * this.dp * fMin2);
                    this.icons.draw(canvas, MODE_ICONS[iIntValue2], f2 + (29.0f * this.dp), f10 - ((4.0f * this.dp) * fMin2), 7.0f * this.dp * fMin2, -4205313);
                    this.text.setFakeBoldText(true);
                    this.text.setTextSize(12.5f * this.dp * fMin2);
                    this.text.setColor(-1);
                    canvas.drawText((String) arrayList.get(i4), (50.0f * this.dp) + f2, f10, this.text);
                    this.text.setFakeBoldText(false);
                    f8 = f10;
                } else {
                    float f11 = f8 + (f4 * fMin2);
                    this.text.setTextSize(12.0f * this.dp * fMin2);
                    this.text.setColor(-1275068417);
                    canvas.drawText((String) arrayList.get(i4), ((iIntValue2 == -2 ? U_POWER_OFF : 50) * this.dp) + f2, f11, this.text);
                    f8 = f11;
                }
                i3 = i4 + 1;
            } else {
                this.text.setTextAlign(Paint.Align.CENTER);
                this.text.setTextSize(11.0f * this.dp);
                this.text.setColor(-2130706433);
                canvas.drawText("Tap anywhere to close", width / 2.0f, (f7 + f6) - (14.0f * this.dp), this.text);
                return;
            }
        }
    }

    static final class Shock {
        float seconds = 6f; // galaxy game: how long it takes to spread, in real seconds
        double R;
        float age;
        int color;
        double maxR;
        boolean sterilize;
        boolean fancy; // a supernova's: its Blast draws the front instead
        double strength;
        double x;
        double y;

        private Shock() {
        }
    }

    static final class Remnant {
        double R, target; // the cloud billows out from a small knot to its full size
        float age;
        float[] ang;
        int[] col;
        float[] dist;
        float life;
        float[] rad;
        double x;
        double y;

        private Remnant() {
        }
    }

    // ---- great solar storms: a front of hot wind rolls out from the star across the whole system, then a gale streams after it.
    //      Everything in its path is pushed outward: worlds and their moons alike by a little (so moons stay with their worlds),
    //      craft more, rubble and comets a lot. Timed in real seconds, so it plays out the same at any game speed ----
    static final class Storm {
        Body star;
        double reach, power;
        float age, life;
        int color;
    }
    final ArrayList<Storm> storms = new ArrayList<>();

    void addStorm(Body star, double reach, double power, float seconds, int color) {
        Storm s = new Storm();
        s.star = star;
        s.reach = reach;
        s.power = power;
        s.life = seconds;
        s.color = color;
        storms.add(s);
    }

    /** how far the front has got */
    static double stormFront(Storm s) {
        return s.reach * Math.pow(Math.min(1.0, s.age / (0.45 * s.life)), 0.75);
    }

    /** the gale's strength now: a sharp rise as the front passes, then a long fade */
    static double stormGust(Storm s) {
        float f = s.age / s.life;
        return f < 0.06f ? f / 0.06f : Math.max(0, 1 - (f - 0.06f) / 0.94f);
    }

    /** 0..1: how hard the storm blows at a point (for craft and shuttles) */
    double stormAt(double x, double y) {
        double best = 0;
        for (Storm s : storms) {
            if (s.star == null || !s.star.alive) continue;
            double d = Math.hypot(x - s.star.x, y - s.star.y);
            if (d > stormFront(s)) continue;
            best = Math.max(best, stormGust(s) * s.power * (0.4 + 0.6 * Math.max(0, 1 - d / s.reach)));
        }
        return best;
    }

    /** A6: how fast a storm's own clock runs at a game speed (days a second). Its real length grows as you slow down,
     *  without taking over a session: 103 s at 4x, about 3½ minutes at 1x, 7 minutes at a quarter day a second.
     *  The push per frame is divided by the frames it lasts, so the total push (and so moon safety) stays the same */
    static float stormRate(double speed) {
        double s = Math.max(0.25, Math.min(4.0, speed));
        return (float) (CivView.STORM_SECONDS * Math.sqrt(s) / 210.0);
    }

    /** a great storm's length in real seconds at this speed */
    static double stormRealSeconds(double speed) {
        return CivView.STORM_SECONDS / stormRate(speed);
    }

    void updateStorms() {
        if (this.paused) return;
        float rate = stormRate(speed());
        float dt = 0.016666668f * rate;
        for (int i = storms.size() - 1; i >= 0; i--) {
            Storm s = storms.get(i);
            s.age += dt;
            if (s.age >= s.life || s.star == null || !s.star.alive) {
                storms.remove(i);
                continue;
            }
            double R = stormFront(s), gust = stormGust(s) * s.power;
            double frames = s.life * 60 * 0.5 / rate; // the push over the storm adds up to about this many frames at full strength
            for (Body b : this.bodies) {
                if (b == s.star || b.star || b.blackHole || b.eater != null) continue;
                double dx = b.x - s.star.x, dy = b.y - s.star.y, d = Math.hypot(dx, dy);
                if (d > R || d < 1e-6) continue;
                // the share of the local orbital speed this body can lose or gain over a whole storm
                double share = (b.debris || b.ptype == 9) ? 0.3 : b.craft != 0 ? 0.02 : 0.012;
                double vc = Math.sqrt(G * s.star.m / d);
                double front = Math.max(0, 1 - Math.abs(R - d) / (0.08 * s.reach)); // the front itself hits hardest
                double kick = share * vc * gust * (1 + 2 * front) / frames * Math.max(0.3, 1 - d / s.reach);
                b.vx += dx / d * kick;
                b.vy += dy / d * kick;
            }
        }
    }

    /** the wind: streaks streaming out from the star behind the front, and a faint wash over the whole view */
    void drawStormsBack(Canvas canvas) {
        for (int si = 0; si < storms.size(); si++) {
            Storm s = storms.get(si);
            if (s.star == null || !s.star.alive || newerStorm(si)) continue;
            double R = stormFront(s);
            float gust = (float) Math.min(1, stormGust(s) * s.power);
            float cx = wx(s.star.x), cy = wy(s.star.y), Rs = (float) (R * this.zoom);
            int col = s.color & 0xFFFFFF;
            this.paint.setStyle(Paint.Style.FILL);
            this.paint.setColor(((int) (22 * gust) << 24) | col);
            canvas.drawRect(0, 0, getWidth(), getHeight(), this.paint);
            // streaks: each flies outward and comes round again from the star, so the gale keeps coming
            this.paint.setStyle(Paint.Style.STROKE);
            this.paint.setStrokeCap(Paint.Cap.ROUND);
            java.util.Random rnd = new java.util.Random(s.star.seed);
            int n = 320;
            for (int i = 0; i < n; i++) {
                double ang = rnd.nextDouble() * Math.PI * 2, ph = rnd.nextDouble(), sp = 0.18 + 0.22 * rnd.nextDouble();
                double fr = (ph + s.age * sp) % 1.0;
                double r = fr * s.reach;
                if (r > R) continue;
                double len = s.reach * (0.05 + 0.09 * rnd.nextDouble()) * (0.6 + 0.4 * gust);
                double r0 = Math.max(0, r - len);
                float ca = (float) Math.cos(ang + 0.15 * fr), sa = (float) Math.sin(ang + 0.15 * fr);
                float x1 = cx + ca * (float) (r * this.zoom), y1 = cy + sa * (float) (r * this.zoom);
                float x0 = cx + ca * (float) (r0 * this.zoom), y0 = cy + sa * (float) (r0 * this.zoom);
                if (Math.max(x0, x1) < -20 || Math.min(x0, x1) > getWidth() + 20 || Math.max(y0, y1) < -20 || Math.min(y0, y1) > getHeight() + 20) continue;
                float fade = (float) (1 - fr * 0.6);
                this.paint.setStrokeWidth(this.dp * (0.8f + 1.1f * (float) rnd.nextDouble()));
                this.paint.setShader(new LinearGradient(x0, y0, x1, y1, col, ((int) (215 * gust * fade) << 24) | (i % 3 == 0 ? 0xFFF0D0 : col), Shader.TileMode.CLAMP));
                canvas.drawLine(x0, y0, x1, y1, this.paint);
                this.paint.setShader(null);
            }
            this.paint.setStrokeCap(Paint.Cap.BUTT);
            // the front: a broad bright band
            if (Rs > 2 && s.age < 0.6f * s.life) {
                float fa = 1 - s.age / (0.6f * s.life);
                float band = Math.max(10 * this.dp, 0.06f * Rs);
                float in = Math.max(0, (Rs - band) / Rs);
                this.paint.setStyle(Paint.Style.FILL);
                this.paint.setShader(new RadialGradient(cx, cy, Rs + band * 0.3f, new int[]{0, 0, ((int) (90 * fa) << 24) | col, ((int) (170 * fa) << 24) | 0xFFFFFF, 0},
                        new float[]{0, in * Rs / (Rs + band * 0.3f), (Rs - band * 0.3f) / (Rs + band * 0.3f), Rs / (Rs + band * 0.3f), 1}, Shader.TileMode.CLAMP));
                canvas.drawCircle(cx, cy, Rs + band * 0.3f, this.paint);
                this.paint.setShader(null);
            }
        }
    }

    /** a later storm from the same star is still blowing: it draws the wind, so two don't pile their streaks and wash
     *  on top of each other */
    boolean newerStorm(int i) {
        Body st = storms.get(i).star;
        for (int j = i + 1; j < storms.size(); j++) if (storms.get(j).star == st) return true;
        return false;
    }

    /** worlds in the wind light up: a glowing bow on the side facing the star, where their magnetic fields meet it */
    void drawStormsFront(Canvas canvas) {
        for (int si = 0; si < storms.size(); si++) {
            Storm s = storms.get(si);
            if (s.star == null || !s.star.alive || newerStorm(si)) continue;
            double R = stormFront(s);
            float gust = (float) Math.min(1, stormGust(s) * s.power);
            this.paint.setStyle(Paint.Style.STROKE);
            this.paint.setStrokeCap(Paint.Cap.ROUND);
            for (Body b : this.bodies) {
                if (b.star || b.debris || b.craft != 0 || b.ptype == 9) continue;
                double dx = b.x - s.star.x, dy = b.y - s.star.y, d = Math.hypot(dx, dy);
                if (d > R || d < 1e-6) continue;
                float sr = screenRadius(b), bx = wx(b.x), by = wy(b.y);
                if (bx < -50 || by < -50 || bx > getWidth() + 50 || by > getHeight() + 50) continue;
                float rr = sr * (b.moon ? 1.5f : 1.9f) + 3 * this.dp;
                float deg = (float) Math.toDegrees(Math.atan2(-dy, -dx));
                float flick = 0.75f + 0.25f * (float) Math.sin(s.age * 9 + b.seed % 17);
                this.tmpRect.set(bx - rr, by - rr, bx + rr, by + rr);
                this.paint.setStrokeWidth(Math.max(1.5f * this.dp, 0.18f * sr));
                this.paint.setColor(((int) (70 * gust * flick) << 24) | 0x7FE3FF);
                canvas.drawArc(this.tmpRect, deg - 55, 110, false, this.paint);
                this.paint.setStrokeWidth(Math.max(1f, 0.06f * sr));
                this.paint.setColor(((int) (170 * gust * flick) << 24) | 0xC8F4FF);
                canvas.drawArc(this.tmpRect, deg - 45, 90, false, this.paint);
            }
            this.paint.setStrokeCap(Paint.Cap.BUTT);
        }
    }

    Shock lastShock() {
        return this.shocks.get(this.shocks.size() - 1);
    }

    void addShock(double d, double d2, double d3, double d4, int i, boolean z) {
        Shock shock = new Shock();
        shock.x = d;
        shock.y = d2;
        shock.maxR = d3;
        shock.strength = d4;
        shock.color = i;
        shock.sterilize = z;
        this.shocks.add(shock);
    }

    void updateShocks() {
        if (!this.paused) {
            double dMin = Math.min(G, speed()) * (isAiming() ? AIM_SLOWMO : G);
            for (int size = this.shocks.size() - 1; size >= 0; size--) {
                Shock shock = this.shocks.get(size);
                double d = shock.R;
                shock.R = Math.min(shock.maxR, shock.R + (civActive() ? shock.maxR / (60.0d * shock.seconds) : (shock.maxR / 150.0d) * Math.max(0.15d, dMin)));
                shock.age += 1.0f;
                for (Body body : this.bodies) {
                    if (!body.blackHole) {
                        double d2 = body.x - shock.x;
                        double d3 = body.y - shock.y;
                        double dHypot = Math.hypot(d2, d3);
                        if (dHypot > d && dHypot <= shock.R && dHypot >= 1.0E-6d) {
                            double d4 = (shock.strength * (G - (dHypot / shock.maxR))) / (G + (body.m / 3000.0d));
                            body.vx = ((d2 / dHypot) * d4) + body.vx;
                            body.vy += (d3 / dHypot) * d4;
                            if (shock.sterilize && !body.star && (body.ptype == 10 || body.ptype == 3)) {
                                if (dHypot < shock.maxR * 0.7d) {
                                    body.ptype = 1;
                                    body.color = planetColor(1);
                                    body.look = null;
                                    toast("Life on " + body.name + " was wiped out by the blast");
                                    addFx(body.x, body.y, (body.r * 4.0d) + WIND_A, -28592, 0.8f, true);
                                }
                            }
                        }
                    }
                }
                if (shock.R >= shock.maxR) {
                    this.shocks.remove(size);
                }
            }
            for (int k = this.blasts.size() - 1; k >= 0; k--) {
                Blast bl = this.blasts.get(k);
                bl.age += 0.016666668f;
                if (this.shocks.contains(bl.shock)) bl.R = bl.shock.R;
                else bl.done += 0.016666668f;
                if (bl.done > 1.2f * bl.slow && bl.age > 4f * bl.slow) this.blasts.remove(k);
            }
            for (int size2 = this.remnants.size() - 1; size2 >= 0; size2--) {
                Remnant remnant = this.remnants.get(size2);
                remnant.age += 0.016666668f;
                remnant.R = remnant.R < remnant.target ? remnant.R + (remnant.target - remnant.R) * 0.035d : remnant.R * 1.0006d;
                if (remnant.age > remnant.life) {
                    this.remnants.remove(size2);
                }
            }
            for (Body body2 : this.bodies) {
                if (body2.flare > 0.0f) {
                    body2.flare = body2.flare < 0.01f ? 0.0f : body2.flare * (civActive() ? body2.flareFade : 0.985f);
                }
            }
        }
    }

    static final int REM_CC = 0, REM_IA = 1, REM_MERGE = 2, REM_KILO = 3;
    static final int[][] REM_PAL = {
            {0xFFFF4060, 0xFF40C0B0, 0xFFFFA040, 0xFF6080FF, 0xFFC060FF}, // core collapse: hydrogen red, oxygen teal, sulphur, iron blue
            {0xFF7FB0FF, 0xFFB0D0FF, 0xFFD8E6FF, 0xFF80A0FF},             // Type Ia: hot blue-white shell
            {0xFFFF5A3A, 0xFFFF9A4A, 0xFFFFC27A, 0xFFE0607A},             // luminous red nova: cool red dusty outflow
            {0xFFFFD27A, 0xFFB57BFF, 0xFFFF9A5A, 0xFF8A7BFF}};            // kilonova: gold and violet

    void addRemnant(double d, double d2, double d3, boolean z) {
        addRemnant(d, d2, d3, z ? REM_IA : REM_CC);
    }

    void addRemnant(double d, double d2, double d3, int kind) {
        Remnant remnant = new Remnant();
        remnant.x = d;
        remnant.y = d2;
        remnant.target = d3;
        remnant.R = d3 * 0.12;
        remnant.life = kind >= REM_MERGE ? 60.0f : 45.0f;
        remnant.ang = new float[9];
        remnant.dist = new float[9];
        remnant.rad = new float[9];
        remnant.col = new int[9];
        int[] iArr = REM_PAL[kind];
        for (int i = 0; i < 9; i++) {
            remnant.ang[i] = this.rnd.nextFloat() * 6.283f;
            remnant.dist[i] = (this.rnd.nextFloat() * 0.6f) + 0.25f;
            remnant.rad[i] = (this.rnd.nextFloat() * 0.35f) + 0.25f;
            remnant.col[i] = iArr[this.rnd.nextInt(iArr.length)];
        }
        this.remnants.add(remnant);
    }

    // ---- moons from impact discs: after a giant glancing impact, a ring of debris circles the world and gathers into a moon ----
    static final class MoonDisc {
        Body planet;
        double a, mass;
        int dir, color;
        long seed;
        float age, life = 6.0f;
    }

    final ArrayList<MoonDisc> moonDiscs = new ArrayList<>();

    int moonsOf(Body p) {
        int n = 0;
        for (Body b : this.bodies) if (b.alive && b.moon && dominantAttractor(b.x, b.y, b) == p) n++;
        return n;
    }

    void startMoonDisc(Body p, double total, int dir, int col) {
        for (MoonDisc md : this.moonDiscs) if (md.planet == p) return;
        if (moonsOf(p) >= 3) return;
        double a = p.r * (3.0d + this.rnd.nextDouble() * 1.5d);
        Body host = dominantAttractor(p.x, p.y, p);
        if (host != null && host.m > p.m) {
            double hill = Math.hypot(p.x - host.x, p.y - host.y) * Math.cbrt(p.m / (3.0d * host.m));
            if (a > 0.35d * hill) return; // too close to its star: the debris can't stay bound, it falls back
        }
        MoonDisc md = new MoonDisc();
        md.planet = p;
        md.a = a;
        md.mass = total * (0.01d + this.rnd.nextDouble() * 0.025d);
        md.dir = dir;
        md.color = col;
        md.seed = this.rnd.nextLong();
        this.moonDiscs.add(md);
        toast("The impact threw a disc of debris around " + p.name + " · it may gather into a moon");
    }

    void updateMoonDiscs() {
        if (this.paused || this.moonDiscs.isEmpty()) return;
        for (int i = this.moonDiscs.size() - 1; i >= 0; i--) {
            MoonDisc md = this.moonDiscs.get(i);
            Body p = md.planet;
            if (!p.alive || !this.bodies.contains(p)) { this.moonDiscs.remove(i); continue; }
            md.age += 0.016666668f;
            if (md.age < md.life) continue;
            this.moonDiscs.remove(i);
            if (this.bodies.size() + this.pending.size() >= MAX_BODIES) continue;
            int n = moonsOf(p);
            String[] rom = {"I", "II", "III", "IV", "V"};
            p.m -= md.mass;
            p.updateRadius();
            String nm = p.name + " " + rom[Math.min(n, 4)];
            for (int k = 0; k < rom.length; k++) { // the first numeral no moon here already has
                boolean used = false;
                for (Body b : this.bodies) if (b.alive && b.name.equals(p.name + " " + rom[k])) used = true;
                if (!used) { nm = p.name + " " + rom[k]; break; }
            }
            Body moon = orbiter(p, nm, Math.max(md.a, p.r * 2.6d), md.mass, vary(lighten(0xFF9A8E80)), md.dir < 0).type(0);
            moon.moon = true;
            moon.updateRadius();
            moon.seed = md.seed;
            Materials.inherit(moon, p); // gathered from the planet's own debris
            moon.color = planetColor(0);
            addFx(moon.x, moon.y, moon.r * 6.0d + 2.0d, 0xFFFFC890, 0.8f, true);
            toast("A new moon, " + moon.name + ", gathered from the debris around " + p.name);
        }
    }

    void drawMoonDiscs(Canvas canvas) {
        if (this.moonDiscs.isEmpty()) return;
        this.paint.setStyle(Paint.Style.FILL);
        for (MoonDisc md : this.moonDiscs) {
            Body p = md.planet;
            float cx = wx(p.x), cy = wy(p.y);
            float t = Math.min(1.0f, md.age / md.life);
            float spread = t < 0.2f ? t / 0.2f : 1.0f;              // flung out from the surface...
            float gather = t < 0.45f ? 0.0f : (t - 0.45f) / 0.55f;  // ...then pulled together into one clump
            gather = gather * gather * (3 - 2 * gather);
            float pr = screenRadius(p);
            float ar = (float) Math.max(md.a * this.zoom, pr * 2.2f);
            float om = md.dir * (1.6f + 1.2f * t);                    // radians per second, faster as it gathers
            float clump = md.age * om * 0.85f;
            // a faint glowing ring of hot dust
            float ringA = (1 - gather) * Math.min(1, spread * 2);
            if (ringA > 0.02f) {
                float rr = pr + (ar - pr) * spread;
                this.paint.setShader(new RadialGradient(cx, cy, rr * 1.35f, new int[]{0, 0, ((int) (70 * ringA) << 24) | 0xFFB070, ((int) (26 * ringA) << 24) | 0xC08060, 0},
                        new float[]{0, Math.max(0, pr / (rr * 1.35f)), 0.74f, 0.86f, 1}, Shader.TileMode.CLAMP));
                canvas.drawCircle(cx, cy, rr * 1.35f, this.paint);
                this.paint.setShader(null);
            }
            java.util.Random r = new java.util.Random(md.seed);
            for (int k = 0; k < 70; k++) {
                float base = r.nextFloat() * 6.283f, rad = 0.75f + r.nextFloat() * 0.5f, sz = 0.5f + r.nextFloat();
                float ang = base + md.age * om * (1.25f / (float) Math.pow(rad, 1.5));
                float d = (float) Math.IEEEremainder(clump - ang, 6.283185307179586);
                ang += d * gather;
                float rk = (pr + (ar * rad - pr) * spread) * (1 - gather) + ar * gather;
                rk *= 1 + (float) Math.sin(base * 3 + md.age) * 0.03f * (1 - gather);
                float x = cx + (float) Math.cos(ang) * rk, y = cy + (float) Math.sin(ang) * rk;
                int hot = t < 0.5f ? 0xFFFFC080 : 0xFFC0A080;
                this.paint.setColor(((int) (200 * Math.min(1, spread * 1.5f)) << 24) | (hot & 0xFFFFFF));
                canvas.drawCircle(x, y, Math.max(0.8f, sz * this.dp * (1 + gather)), this.paint);
            }
        }
    }

    final Matrix remM = new Matrix();

    void drawRemnants(Canvas canvas) {
        if (this.remnants.isEmpty()) return;
        this.paint.setStyle(Paint.Style.FILL);
        for (Remnant remnant : this.remnants) {
            float fade = Math.min(1.0f, remnant.age * 2.0f) * Math.max(0.0f, 1.0f - (remnant.age / remnant.life));
            float cx = wx(remnant.x), cy = wy(remnant.y);
            float f = (float) (remnant.R * this.zoom);
            if (f < 2.0f || cx + 2 * f < 0 || cy + 2 * f < 0 || cx - 2 * f > getWidth() || cy - 2 * f > getHeight()) continue;
            int c0 = remnant.col[0] & 0xFFFFFF;
            // the shell: a faint glowing bubble, brightest just inside its edge
            float sr = f * 1.04f;
            this.paint.setShader(new RadialGradient(cx, cy, sr, new int[]{0, ((int) (16 * fade) << 24) | c0, ((int) (72 * fade) << 24) | c0, 0},
                    new float[]{0.0f, 0.6f, 0.93f, 1.0f}, Shader.TileMode.CLAMP));
            canvas.drawCircle(cx, cy, sr, this.paint);
            // clouds of glowing gas drifting inside it
            for (int k = 0; k < remnant.ang.length; k++) {
                float a = remnant.ang[k] + remnant.age * 0.01f;
                float bx = cx + (float) Math.cos(a) * remnant.dist[k] * f, by = cy + (float) Math.sin(a) * remnant.dist[k] * f;
                float br = remnant.rad[k] * f;
                int al = (int) (80.0f * fade), col = remnant.col[k] & 0xFFFFFF;
                this.paint.setShader(new RadialGradient(bx, by, br, new int[]{(al << 24) | col, ((al / 3) << 24) | col, 0}, new float[]{0.0f, 0.5f, 1.0f}, Shader.TileMode.CLAMP));
                canvas.drawCircle(bx, by, br, this.paint);
            }
            // wispy filaments along the shock edge, tapering away at both ends
            this.paint.setStyle(Paint.Style.STROKE);
            this.paint.setStrokeCap(Paint.Cap.ROUND);
            for (int k = 0; k < remnant.ang.length; k++) {
                for (int w = 0; w < 2; w++) {
                    float rr = f * (0.9f + 0.1f * ((k * 7 + w * 3) % 5) / 4f);
                    float start = (float) Math.toDegrees(remnant.ang[k]) + w * 23f;
                    float sweep = (remnant.rad[k] * 70.0f) + 30.0f - w * 12f;
                    int col = remnant.col[(k + w) % remnant.col.length] & 0xFFFFFF, al = (int) ((w == 0 ? 120 : 70) * fade);
                    float q = sweep / 360f;
                    SweepGradient sg = new SweepGradient(cx, cy, new int[]{col, (al << 24) | col, col, col}, new float[]{0, q * 0.5f, q, 1});
                    remM.setRotate(start, cx, cy);
                    sg.setLocalMatrix(remM);
                    this.paint.setShader(sg);
                    this.paint.setStrokeWidth(Math.max(1.0f, (w == 0 ? 0.018f : 0.01f) * f));
                    this.tmpRect.set(cx - rr, cy - rr, cx + rr, cy + rr);
                    canvas.drawArc(this.tmpRect, start, sweep, false, this.paint);
                }
            }
            this.paint.setShader(null);
            this.paint.setStrokeCap(Paint.Cap.BUTT);
            this.paint.setStyle(Paint.Style.FILL);
        }
    }

    void drawShocks(Canvas canvas) {
        for (Shock shock : this.shocks) {
            if (shock.fancy) continue; // drawn by its Blast
            float fWx = wx(shock.x);
            float fWy = wy(shock.y);
            float f = (float) (shock.R * this.zoom);
            if (f >= 1.0f) {
                int i = (int) ((1.0f - ((float) (shock.R / shock.maxR))) * 200.0f);
                this.paint.setStyle(Paint.Style.FILL);
                float fMax = Math.max(0.0f, (f - Math.max(6.0f * this.dp, 0.12f * f)) / f);
                this.paint.setShader(new RadialGradient(fWx, fWy, f, new int[]{0, 0, (shock.color & 16777215) | ((i / 2) << U_GALAXY), (i << U_GALAXY) | 16777215, 0}, new float[]{0.0f, fMax, fMax + ((1.0f - fMax) * 0.6f), 0.97f, 1.0f}, Shader.TileMode.CLAMP));
                canvas.drawCircle(fWx, fWy, f, this.paint);
                this.paint.setShader(null);
            }
        }
    }

    void supernova(Body body) {
        String str;
        if (!body.blackHole) {
            if (body.stype != 2) {
                String str2 = body.name;
                double d = body.m;
                double dMax = Math.max(SYS_SCALE, 600.0d * Math.sqrt(d / 20000.0d));
                double dSqrt = 2.0d + (6.0d * Math.sqrt(d / 20000.0d));
                boolean z = body.stype == 1;
                supernovaBlast(body, dMax, dSqrt, z);
                if (z) {
                    int iIndexOf = this.bodies.indexOf(body);
                    if (iIndexOf >= 0) {
                        removeBody(iIndexOf);
                    }
                    if (this.selected == body) {
                        this.selected = null;
                    }
                    toast("Type Ia SUPERNOVA! " + str2 + " was blown completely apart.");
                    return;
                }
                if (d >= 40000.0d) {
                    body.m = 0.5d * d;
                    body.stype = 3;
                    str = "a black hole";
                } else if (d >= 8000.0d) {
                    body.m = 0.3d * d;
                    body.stype = 2;
                    str = "a spinning neutron star";
                } else {
                    body.m = 0.5d * d;
                    body.stype = 1;
                    str = "a white dwarf";
                }
                body.updateRadius();
                body.event = null;
                body.look = null;
                body.flare = 1.0f;
                toast("SUPERNOVA! " + str2 + " exploded and left " + str + ".");
                return;
            }
            toast(body.name + " is already a supernova remnant. Try Nova for an X-ray burst.");
            return;
        }
        toast("A black hole can't explode — it already collapsed.");
    }

    void supernovaBlast(Body body, double d, double d2, boolean z) {
        int[] sparks = z ? new int[]{-1, 0xFF9FC9FF, 0xFFB0D0FF, 0xFFE4EEFF, 0xFF80A0FF} // a Type Ia: blue-white, no warm tones
                : new int[]{-1, -6305537, -28592, -49056, -4161281};
        int i2 = 0;
        this.coolSpray = z; // a Type Ia's sparks glow blue, not orange
        while (i2 < 5) {
            int i = sparks[i2];
            spray(body.x, body.y, body.vx, body.vy, Math.cos(((double) i2) * 1.26d), Math.sin(((double) i2) * 1.26d), 4.0d, 22.0d, 36, i, 4.5d);
            i2++;
        }
        this.coolSpray = false;
        addShock(body.x, body.y, d, d2, z ? -6305537 : -20368, true);
        if (civActive()) lastShock().seconds = 16f; // the galaxy game: a blast that takes its time crossing the system
        addRemnant(body.x, body.y, d * 0.35d, z);
        Blast bl = new Blast();
        bl.x = body.x;
        bl.y = body.y;
        bl.shock = lastShock();
        bl.shock.fancy = true;
        bl.maxR = d;
        bl.ia = z;
        bl.seed = this.rnd.nextLong();
        bl.slow = civActive() ? 3.5f : 1f;
        this.blasts.add(bl);
    }

    // ---- the supernova itself: a blinding flash with long spikes and a lens streak, a ring of light racing out ahead, a
    //      turbulent glowing shock front with fingers of ejecta punching through it, and a fireball cooling behind it from
    //      white through orange to red (a Type Ia stays blue-white). Timed in real seconds, stretched in the galaxy game ----
    static final class Blast {
        double x, y, R, maxR;
        Shock shock;
        float age, done, slow = 1f;
        long seed;
        boolean ia;
    }

    final ArrayList<Blast> blasts = new ArrayList<>();
    final Path blastPath = new Path();

    static int blend(int a, int b, float t) {
        t = Math.max(0f, Math.min(1f, t));
        int r = (int) (((a >> 16) & 255) + (((b >> 16) & 255) - ((a >> 16) & 255)) * t);
        int g = (int) (((a >> 8) & 255) + (((b >> 8) & 255) - ((a >> 8) & 255)) * t);
        int bb = (int) ((a & 255) + ((b & 255) - (a & 255)) * t);
        return (r << 16) | (g << 8) | bb;
    }

    void drawBlasts(Canvas c) {
        if (this.blasts.isEmpty()) return;
        Paint p = this.paint;
        for (Blast bl : this.blasts) {
            float cx = wx(bl.x), cy = wy(bl.y), t = bl.age / bl.slow, dp = this.dp;
            if (Float.isNaN(cx) || Float.isNaN(cy) || Float.isInfinite(cx) || Float.isInfinite(cy)) continue;
            float R = (float) (bl.R * this.zoom), q = (float) Math.min(1, bl.R / bl.maxR);
            float fade = Math.max(0f, 1f - bl.done / (1.2f * bl.slow)); // the front fades once the shock has spent itself
            java.util.Random r = new java.util.Random(bl.seed);
            int hot = bl.ia ? 0xE8F0FF : 0xFFF4D8, mid = bl.ia ? 0x9CC4FF : 0xFFA040, cool = bl.ia ? 0x6A8CFF : 0xE0405A;
            int front = q < 0.5f ? blend(hot, mid, q * 2) : blend(mid, cool, (q - 0.5f) * 2);
            p.setStyle(Paint.Style.FILL);
            p.setColor(0xFF000000);
            // 1) the fireball: glowing gas filling the bubble, cooling and thinning as it grows
            float heat = (float) Math.exp(-t * 0.7f) * fade;
            if (R > 2f && heat > 0.02f) {
                int core = blend(hot, mid, 1 - heat);
                p.setShader(new RadialGradient(cx, cy, R, new int[]{((int) (0xB0 * heat) << 24) | core, ((int) (0x60 * heat) << 24) | blend(core, front, 0.5f), ((int) (0x28 * heat) << 24) | front, 0}, new float[]{0f, 0.35f, 0.75f, 1f}, Shader.TileMode.CLAMP));
                c.drawCircle(cx, cy, R, p);
            }
            // 2) the shock front: lumpy and turbulent, with fingers where the ejecta push through
            if (R > 4f && fade > 0.01f) {
                float p1 = r.nextFloat() * 6.28f, p2 = r.nextFloat() * 6.28f, p3 = r.nextFloat() * 6.28f;
                int nf = 22;
                float[] fa = new float[nf], fw = new float[nf], fh = new float[nf];
                for (int k = 0; k < nf; k++) {
                    fa[k] = r.nextFloat() * 6.2832f;
                    fw[k] = 0.09f + 0.1f * r.nextFloat();
                    fh[k] = 0.03f + 0.08f * r.nextFloat();
                }
                Path path = this.blastPath;
                path.reset();
                int n = 144;
                float maxr = 0;
                for (int i = 0; i <= n; i++) {
                    float a = i * 6.2832f / n;
                    float rr = 1f + 0.03f * (float) (Math.sin(5 * a + p1) + 0.6 * Math.sin(11 * a + p2) + 0.4 * Math.sin(23 * a + p3 + t * 0.6f));
                    for (int k = 0; k < nf; k++) {
                        float d = (float) Math.abs(Math.IEEEremainder(a - fa[k], 6.2832));
                        if (d < fw[k]) rr += fh[k] * 0.5f * (1 + (float) Math.cos(Math.PI * d / fw[k])) * (0.4f + 0.6f * q); // a rounded bulge
                    }
                    float px = cx + (float) Math.cos(a) * R * rr, py = cy + (float) Math.sin(a) * R * rr;
                    maxr = Math.max(maxr, rr);
                    if (i == 0) path.moveTo(px, py); else path.lineTo(px, py);
                }
                path.close();
                float gR = R * maxr, in = 0.72f / maxr, edge = Math.min(0.9f, 0.97f / maxr);
                int al = (int) (fade * (1 - 0.55f * q) * 255);
                p.setShader(new RadialGradient(cx, cy, gR, new int[]{0, 0, ((al * 0x30 / 255) << 24) | front, ((al * 0x90 / 255) << 24) | blend(front, 0xFFFFFF, 0.35f), ((al * 0x50 / 255) << 24) | front, 0},
                        new float[]{0f, in, Math.min(edge - 0.02f, in + 0.14f), edge, Math.min(0.995f, edge + 0.08f), 1f}, Shader.TileMode.CLAMP));
                c.drawPath(path, p);
                p.setShader(null);
                p.setStyle(Paint.Style.STROKE);
                p.setStrokeJoin(Paint.Join.ROUND);
                p.setStrokeWidth(Math.max(4f, 0.035f * R));
                p.setColor(((al * 0x34 / 255) << 24) | front);
                c.drawPath(path, p);
                p.setStrokeWidth(Math.max(1.2f, 0.007f * R));
                p.setColor(((al * 0xC0 / 255) << 24) | blend(front, 0xFFFFFF, 0.55f));
                c.drawPath(path, p);
                p.setStrokeJoin(Paint.Join.MITER);
                // 3) streamers of ejecta: bright knots racing out, some ahead of the front, trailing hot gas
                p.setStrokeCap(Paint.Cap.ROUND);
                int[] pal = REM_PAL[bl.ia ? REM_IA : REM_CC];
                for (int k = 0; k < 40; k++) {
                    float a = r.nextFloat() * 6.2832f, v = 0.55f + 0.6f * r.nextFloat(), len = 0.15f + 0.25f * r.nextFloat();
                    int col = pal[r.nextInt(pal.length)] & 0xFFFFFF;
                    float ca = (float) Math.cos(a), sa = (float) Math.sin(a), d = R * v;
                    int ka = (int) (al * (0.7f + 0.3f * (float) Math.sin(t * 3 + k)));
                    p.setStrokeWidth(Math.max(2.5f, 0.02f * R));
                    p.setShader(new LinearGradient(cx + ca * d * (1 - len), cy + sa * d * (1 - len), cx + ca * d, cy + sa * d, 0, (ka << 24) | col, Shader.TileMode.CLAMP));
                    c.drawLine(cx + ca * d * (1 - len), cy + sa * d * (1 - len), cx + ca * d, cy + sa * d, p);
                    p.setShader(null);
                    p.setStrokeWidth(Math.max(4f, 0.032f * R));
                    p.setColor((Math.min(255, ka + 40) << 24) | blend(col, 0xFFFFFF, 0.6f));
                    c.drawPoint(cx + ca * d, cy + sa * d, p);
                }
                p.setStrokeCap(Paint.Cap.BUTT);
                p.setStyle(Paint.Style.FILL);
            }
            // 4) the flash of light breaking out, racing across the system ahead of everything
            if (t < 1.4f) {
                float lr = (t / 1.4f) * 1.1f * (float) Math.hypot(getWidth(), getHeight()), la = (1 - t / 1.4f);
                float lw = 10f * dp + 30f * dp * t;
                p.setColor(0xFF000000);
                p.setShader(new RadialGradient(cx, cy, lr + lw, new int[]{0, ((int) (0x50 * la) << 24) | (bl.ia ? 0xC8DCFF : 0xFFF0D8), ((int) (0x18 * la) << 24) | 0xFFFFFF, 0},
                        new float[]{Math.max(0f, (lr - lw * 2) / (lr + lw)), lr / (lr + lw), Math.min(0.995f, (lr + lw * 0.5f) / (lr + lw)), 1f}, Shader.TileMode.CLAMP));
                c.drawCircle(cx, cy, lr + lw, p);
            }
            // 5) the core flash, outshining everything: a bloom, eight spikes and a horizontal streak
            float fl = t < 0.08f ? t / 0.08f : (float) Math.exp(-(t - 0.08f) * 2.0f);
            if (fl > 0.01f) {
                int fc = bl.ia ? 0xC8DCFF : 0xFFF0D0;
                float B = 120f * dp * (0.55f + 0.45f * fl);
                p.setColor(0xFF000000);
                p.setShader(new RadialGradient(cx, cy, B, new int[]{((int) (0xFF * fl) << 24) | 0xFFFFFF, ((int) (0xB0 * fl) << 24) | fc, ((int) (0x38 * fl) << 24) | fc, 0}, new float[]{0f, 0.12f, 0.4f, 1f}, Shader.TileMode.CLAMP));
                c.drawCircle(cx, cy, B, p);
                float L = 380f * dp * (float) Math.pow(fl, 0.6f), tilt = (float) (r.nextFloat() * Math.PI / 4);
                Path sp = this.blastPath;
                sp.reset();
                for (int k = 0; k < 8; k++) {
                    float a = tilt + k * (float) Math.PI / 4, l = k % 2 == 0 ? L : L * 0.45f, w = (k % 2 == 0 ? 3.2f : 2f) * dp;
                    float ca = (float) Math.cos(a), sa = (float) Math.sin(a);
                    sp.moveTo(cx - sa * w, cy + ca * w);
                    sp.lineTo(cx + ca * l, cy + sa * l);
                    sp.lineTo(cx + sa * w, cy - ca * w);
                    sp.close();
                }
                p.setShader(new RadialGradient(cx, cy, Math.max(1f, L), new int[]{((int) (0xF0 * fl) << 24) | 0xFFFFFF, ((int) (0x70 * fl) << 24) | fc, 0}, new float[]{0f, 0.35f, 1f}, Shader.TileMode.CLAMP));
                c.drawPath(sp, p);
                c.save();
                c.scale(1f, 0.035f, cx, cy);
                float S = 520f * dp * (0.4f + 0.6f * fl);
                p.setShader(new RadialGradient(cx, cy, S, new int[]{((int) (0xC0 * fl) << 24) | 0xFFFFFF, ((int) (0x60 * fl) << 24) | (bl.ia ? 0x9CC4FF : 0xBFD8FF), 0}, new float[]{0f, 0.3f, 1f}, Shader.TileMode.CLAMP));
                c.drawCircle(cx, cy, S, p);
                c.restore();
            }
            p.setShader(null);
        }
    }

    void nova(Body body) {
        String str;
        double d;
        double d2;
        if (!body.blackHole) {
            if (body.stype == 1) {
                str = "Classical nova! " + body.name + " flared to 100,000× its brightness";
                d = 260.0d;
                d2 = 1.6d;
            } else if (body.stype == 2) {
                str = "X-ray burst on " + body.name + "!";
                d = 200.0d;
                d2 = 1.2d;
            } else {
                str = "Superflare! " + body.name + " threw off a shell of hot gas";
                d = 160.0d + (body.r * 4.0d);
                d2 = G;
            }
            body.flare = 1.0f;
            body.m *= 0.985d;
            body.updateRadius();
            body.event = null;
            addShock(body.x, body.y, d, d2, -12160, false);
            if (civActive()) {
                lastShock().seconds = 9f;
                body.flareFade = 0.997f;
            }
            int i = body.stype == 2 ? (body.magnetar ? 0xFFC69CFF : -6231809) : body.color | (-16777216);
            int i2 = 0;
            while (i2 < 3) {
                spray(body.x, body.y, body.vx, body.vy, Math.cos(((double) i2) * 2.1d), Math.sin(((double) i2) * 2.1d), WIND_A, 12.0d, 70, i2 == 1 ? -1 : i, 3.5d);
                i2++;
            }
            float slow = civActive() ? 3f : 1f;
            addFx(body.x, body.y, (body.r * 6.0d) + 10.0d, -1, 1.0f * slow, true);
            addFx(body.x, body.y, d * 0.5d, -8032, 1.5f * slow, false);
            toast(str);
            return;
        }
        toast("Black holes don't flare — try Solar Wind on a star instead.");
    }

    Body starNear(float f, float f2) {
        Body body = null;
        double d = 1.0E18d;
        for (Body body2 : this.bodies) {
            if (body2.star && !body2.blackHole) {
                double dHypot = Math.hypot(wx(body2.x) - f, wy(body2.y) - f2) - ((double) screenRadius(body2));
                if (dHypot >= d) {
                    dHypot = d;
                    body2 = body;
                }
                d = dHypot;
                body = body2;
            }
        }
        return body;
    }

    void emitWind() {
        if (!this.paused) {
            Iterator<Body> it = this.bodies.iterator();
            while (it.hasNext()) {
                Body next = it.next();
                if (next.star && !next.blackHole) {
                    boolean z = next == this.windStar;
                    if (z || (this.frame + ((int) (next.seed & 3))) % 3 == 0) {
                        if (z || (this.ambientWind && this.pCount <= 1500)) {
                            int i = z ? 14 : 1;
                            double dSqrt = (45.0d * Math.sqrt(Math.max(0.3d, next.m / 20000.0d))) + 15.0d;
                            int iLighten = next.stype == 2 ? 10545407 : lighten(next.color) & 16777215;
                            int i2 = 0;
                            while (true) {
                                int i3 = i2;
                                if (i3 < i) {
                                    double dNextDouble = this.rnd.nextDouble() * 3.141592653589793d * 2.0d;
                                    double dNextDouble2 = dSqrt * (z ? 1.6d + this.rnd.nextDouble() : 0.8d + (this.rnd.nextDouble() * 0.5d));
                                    double d = 1.05d * next.r;
                                    addParticle(next.x + (Math.cos(dNextDouble) * d), (d * Math.sin(dNextDouble)) + next.y, next.vx + (Math.cos(dNextDouble) * dNextDouble2), (Math.sin(dNextDouble) * dNextDouble2) + next.vy, z ? (this.rnd.nextFloat() * 0.6f) + 0.9f : (this.rnd.nextFloat() * 0.5f) + 0.7f, ((z ? 176 : 80) << U_GALAXY) | iLighten);
                                    i2 = i3 + 1;
                                } else { break; }
                            }
                        }
                    }
                }
            }
        }
    }

    double windAccel(Body body, double d, double d2) {
        return (((WIND_A * (body.m / 20000.0d)) * 10000.0d) / d2) / (G + (ROT_YEARS * d));
    }

    int categoryOf(int i) {
        for (int i2 = 0; i2 < CATEGORIES.length; i2++) {
            for (int i3 : CATEGORIES[i2]) {
                if (i3 == i) {
                    return i2;
                }
            }
        }
        return 0;
    }

    void setMode(int i) {
        if (i != this.mode) {
            this.mode = i;
            cancelAim();
            this.wellActive = false;
            this.windStar = null;
            toast(MODE_NAMES[i] + ": " + MODE_HINTS[i]);
        }
        if (i != 0) {
            this.recent.remove(Integer.valueOf(i));
            this.recent.add(0, Integer.valueOf(i));
            while (this.recent.size() > 8) {
                this.recent.remove(this.recent.size() - 1);
            }
        }
    }

    void powerRow(float f, float f2, float f3, float f4) {
        int i;
        float f5 = 6.0f * this.dp;
        float f6 = f4 - f2;
        float f7 = 62.0f * this.dp;
        btn(U_MENU, 0, U_GEN_DONE, "Powers", this.menuOpen, f, f2, f + f7, f4);
        float f8 = f + f7 + f5;
        float f9 = 54.0f * this.dp;
        int iMax = (int) Math.max(0.0d, Math.floor(((((f3 - f8) - Math.max(150.0f * this.dp, Math.min(230.0f * this.dp, (f3 - f8) * 0.5f))) - f5) + f5) / (f9 + f5)));
        int i2 = 0;
        Iterator<Integer> it = this.recent.iterator();
        while (true) {
            i = i2;
            if (!it.hasNext()) {
                break;
            } else {
                i2 = it.next().intValue() != this.mode ? i + 1 : i;
            }
        }
        int iMin = Math.min(iMax, i);
        float f10 = iMin == 0 ? f3 - f8 : (f3 - f8) - (iMin * (f9 + f5));
        btn(U_CHIP, 8, MODE_ICONS[this.mode], MODE_NAMES[this.mode], true, f8, f2, f8 + f10, f4).sub = CATEGORY_NAMES[categoryOf(this.mode)][0];
        if (this.mode != 0) {
            btn(U_POWER_OFF, 1, U_GAL_BACK, null, false, ((f8 + f10) - (0.62f * f6)) - (4.0f * this.dp), f2 + (0.19f * f6), (f8 + f10) - (4.0f * this.dp), f2 + (0.81f * f6));
        }
        float f11 = f8 + f10 + f5;
        Iterator<Integer> it2 = this.recent.iterator();
        int i3 = iMin;
        while (it2.hasNext()) {
            int iIntValue = it2.next().intValue();
            if (i3 != 0) {
                if (iIntValue != this.mode) {
                    btn(iIntValue + U_POWER, 0, MODE_ICONS[iIntValue], MODE_NAMES[iIntValue], false, f11, f2, f11 + f9, f4);
                    f11 += f9 + f5;
                    i3--;
                }
            } else {
                return;
            }
        }
    }

    void buildMenu() {
        this.menuFirst = this.uiN;
        float width = getWidth();
        float height = getHeight();
        btn(U_MENU_BG, 4, 0, null, false, 0.0f, 0.0f, width, height);
        float fMin = Math.min(width - (16.0f * this.dp), 860.0f * this.dp);
        this.menuSheet.set((width - fMin) / 2.0f, Math.max(16.0f * this.dp, 0.08f * height), (fMin + width) / 2.0f, height - (8.0f * this.dp));
        btn(0, 4, 0, null, false, this.menuSheet.left, this.menuSheet.top, this.menuSheet.right, this.menuSheet.bottom);
        float f = 40.0f * this.dp;
        btn(U_MENU_CLOSE, 1, U_GAL_BACK, null, false, (this.menuSheet.right - (10.0f * this.dp)) - f, this.menuSheet.top + (10.0f * this.dp), this.menuSheet.right - (10.0f * this.dp), this.menuSheet.top + (10.0f * this.dp) + f);
        { float sw = 150.0f * this.dp, sr = this.menuSheet.right - (10.0f * this.dp) - f - (8.0f * this.dp);
          btn(U_MENU_SOUND, 15, 0, "Sound", this.volMaster > 0.001f, sr - sw, this.menuSheet.top + (10.0f * this.dp), sr, this.menuSheet.top + (10.0f * this.dp) + f).sub = this.volMaster > 0.001f ? Math.round(this.volMaster * 100) + "% master" : "Muted"; }
        this.menuContent.set(this.menuSheet.left + (12.0f * this.dp), this.menuSheet.top + (60.0f * this.dp), this.menuSheet.right - (12.0f * this.dp), this.menuSheet.bottom - (10.0f * this.dp));
        int iMax = (int) Math.max(2.0d, Math.floor((this.menuContent.width() + (8.0f * this.dp)) / (168.0f * this.dp)));
        float f2 = 8.0f * this.dp;
        float fWidth = (this.menuContent.width() - ((iMax - 1) * f2)) / iMax;
        float f3 = 64.0f * this.dp;
        float f4 = 30.0f * this.dp;
        float f5 = this.menuContent.top - this.menuScroll;
        int i = 0;
        while (true) {
            int i2 = i;
            if (i2 >= CATEGORIES.length) {
                break;
            }
            btn(0, 10, 0, CATEGORY_NAMES[i2][0], false, this.menuContent.left, f5, this.menuContent.right, f5 + f4).icon = i2;
            float f6 = f5 + f4;
            int[] iArr = CATEGORIES[i2];
            int i3 = 0;
            while (true) {
                int i4 = i3;
                if (i4 < iArr.length) {
                    int i5 = i4 % iMax;
                    float f7 = this.menuContent.left + (i5 * (fWidth + f2));
                    if (i5 == 0 && i4 > 0) {
                        f6 += f3 + f2;
                    }
                    if (f6 + f3 > this.menuContent.top && f6 < this.menuContent.bottom) {
                        btn(iArr[i4] + U_PICK, 9, MODE_ICONS[iArr[i4]], MODE_NAMES[iArr[i4]], this.mode == iArr[i4], f7, f6, f7 + fWidth, f6 + f3).sub = MODE_DESC[iArr[i4]];
                    }
                    i3 = i4 + 1;
                } else { break; }
            }
            f5 = f6 + f3 + f2 + (4.0f * this.dp);
            i = i2 + 1;
        }
        this.menuMaxScroll = Math.max(0.0f, ((this.menuScroll + f5) - this.menuContent.top) - this.menuContent.height());
        if (this.menuScroll > this.menuMaxScroll) {
            this.menuScroll = this.menuMaxScroll;
        }
    }

    /* JADX WARN: Can't fix incorrect switch cases order, some code will duplicate */
    boolean menuTouch(MotionEvent motionEvent) {
        Btn btnHitMenu;
        float x = motionEvent.getX();
        float y = motionEvent.getY();
        switch (motionEvent.getActionMasked()) {
            case 0:
                this.lastX = x;
                this.downX = x;
                this.lastY = y;
                this.downY = y;
                this.menuDragging = false;
                Btn btnHitMenu2 = hitMenu(x, y);
                this.activeButton = btnHitMenu2 != null ? btnHitMenu2.id : -1;
                return true;
            case 1:
                if (!this.menuDragging && (btnHitMenu = hitMenu(x, y)) != null && btnHitMenu.id == this.activeButton) {
                    if (btnHitMenu.id >= U_PICK) {
                        setMode(btnHitMenu.id - 300);
                        this.menuOpen = false;
                    } else if (btnHitMenu.id == U_MENU_SOUND) {
                        if (this.volMaster > 0.001f) { this.volUnmute = this.volMaster; this.volMaster = 0f; }
                        else this.volMaster = this.volUnmute > 0.001f ? this.volUnmute : 1f;
                        applyVolumes();
                        saveOptions();
                        buildMenu();
                        toast(this.volMaster > 0.001f ? "Sound on" : "Sound off. Volume sliders are in Options");
                    } else if (btnHitMenu.id == U_MENU_CLOSE || btnHitMenu.id == U_MENU_BG) {
                        this.menuOpen = false;
                    }
                }
                this.activeButton = -1;
                return true;
            case 2:
                if (Math.abs(y - this.downY) > 10.0f * this.dp) {
                    this.menuDragging = true;
                    this.activeButton = -1;
                }
                if (this.menuDragging) {
                    this.menuScroll = (float) clamp(this.menuScroll - (y - this.lastY), 0.0d, this.menuMaxScroll);
                }
                this.lastX = x;
                this.lastY = y;
                return true;
            case 3:
                this.activeButton = -1;
                return true;
            default:
                return true;
        }
    }

    Btn hitMenu(float f, float f2) {
        Btn btnHitUi = hitUi(f, f2);
        if (btnHitUi == null || btnHitUi.id < U_PICK || this.menuContent.contains(f, f2)) {
            return btnHitUi;
        }
        return null;
    }

    void drawMenu(Canvas canvas) {
        float width = getWidth();
        float height = getHeight();
        this.paint.setStyle(Paint.Style.FILL);
        this.paint.setColor(-1342177280);
        fillScreen(canvas, this.paint);
        panel(canvas, this.menuSheet, 22.0f * this.dp, -234155998);
        this.text.setTextAlign(Paint.Align.LEFT);
        this.text.setFakeBoldText(true);
        this.text.setTextSize(this.dp * 20.0f);
        this.text.setColor(-1);
        canvas.drawText("Powers", this.menuSheet.left + (this.dp * 20.0f), this.menuSheet.top + (37.0f * this.dp), this.text);
        this.text.setFakeBoldText(false);
        this.text.setTextSize(11.0f * this.dp);
        this.text.setColor(-2130706433);
        canvas.drawText("Pick one, then use it on the sky", this.menuSheet.left + (this.dp * 20.0f), this.menuSheet.top + (53.0f * this.dp), this.text);
        canvas.save();
        canvas.clipRect(this.menuContent.left - (this.dp * 4.0f), this.menuContent.top, this.menuContent.right + (this.dp * 4.0f), this.menuContent.bottom);
        int i = this.menuFirst;
        while (true) {
            int i2 = i;
            if (i2 >= this.uiN) {
                break;
            }
            Btn btn = this.ui.get(i2);
            if (btn.style == 9 || btn.style == 10) {
                drawBtn(canvas, btn);
            }
            i = i2 + 1;
        }
        canvas.restore();
        int i3 = this.menuFirst;
        while (true) {
            int i4 = i3;
            if (i4 >= this.uiN) {
                break;
            }
            Btn btn2 = this.ui.get(i4);
            if (btn2.id == U_MENU_CLOSE || btn2.id == U_MENU_SOUND) {
                drawBtn(canvas, btn2);
            }
            i3 = i4 + 1;
        }
        if (this.menuMaxScroll > 0.0f) {
            float fHeight = (this.menuContent.height() / (this.menuContent.height() + this.menuMaxScroll)) * this.menuContent.height();
            float fHeight2 = this.menuContent.top + ((this.menuContent.height() - fHeight) * (this.menuScroll / this.menuMaxScroll));
            this.paint.setColor(1090519039);
            this.tmpRect.set(this.menuSheet.right - (6.0f * this.dp), fHeight2, this.menuSheet.right - (3.0f * this.dp), fHeight + fHeight2);
            canvas.drawRoundRect(this.tmpRect, this.dp * 2.0f, this.dp * 2.0f, this.paint);
        }
    }

    void drawPowerCard(Canvas canvas, Btn btn, boolean z) {
        int i;
        RectF rectF = btn.r;
        int i2 = CATEGORY_COLORS[categoryOf(btn.id - 300)];
        float f = 14.0f * this.dp;
        this.paint.setStyle(Paint.Style.FILL);
        Paint paint = this.paint;
        if (btn.on) {
            i = 1076521648;
        } else {
            i = z ? 822083583 : 352321535;
        }
        paint.setColor(i);
        canvas.drawRoundRect(rectF, f, f, this.paint);
        if (btn.on) {
            this.paint.setStyle(Paint.Style.STROKE);
            this.paint.setStrokeWidth(1.5f * this.dp);
            this.paint.setColor(SolarSimTheme.SOLAR);
            canvas.drawRoundRect(rectF, f, f, this.paint);
            this.paint.setStyle(Paint.Style.FILL);
        }
        float f2 = rectF.left + (30.0f * this.dp);
        float fCenterY = rectF.centerY();
        this.paint.setColor((16777215 & i2) | 805306368);
        canvas.drawCircle(f2, fCenterY, 19.0f * this.dp, this.paint);
        this.icons.draw(canvas, btn.icon, f2, fCenterY, this.dp * 10.0f, i2);
        float f3 = rectF.left + (58.0f * this.dp);
        float f4 = (rectF.right - (8.0f * this.dp)) - f3;
        this.text.setTextAlign(Paint.Align.LEFT);
        this.text.setFakeBoldText(true);
        fitText(btn.label, f4, this.dp * 14.0f);
        this.text.setColor(-1);
        canvas.drawText(btn.label, f3, fCenterY - (3.0f * this.dp), this.text);
        this.text.setFakeBoldText(false);
        fitText(btn.sub, f4, 11.0f * this.dp);
        this.text.setColor(-1711276033);
        canvas.drawText(btn.sub, f3, (this.dp * 14.0f) + fCenterY, this.text);
    }

    void drawChip(Canvas canvas, Btn btn, boolean z) {
        RectF rectF = btn.r;
        int i = CATEGORY_COLORS[categoryOf(this.mode)];
        float f = this.dp * 14.0f;
        this.paint.setStyle(Paint.Style.FILL);
        this.paint.setColor(z ? 1090519039 : 620756991);
        canvas.drawRoundRect(rectF, f, f, this.paint);
        this.paint.setStyle(Paint.Style.STROKE);
        this.paint.setStrokeWidth(1.5f * this.dp);
        this.paint.setColor((i & 16777215) | (-1610612736));
        canvas.drawRoundRect(rectF, f, f, this.paint);
        this.paint.setStyle(Paint.Style.FILL);
        float f2 = rectF.left + (26.0f * this.dp);
        float fCenterY = rectF.centerY();
        this.paint.setColor((i & 16777215) | 889192448);
        canvas.drawCircle(f2, fCenterY, 17.0f * this.dp, this.paint);
        this.icons.draw(canvas, btn.icon, f2, fCenterY, this.dp * 9.5f, i);
        float f3 = (50.0f * this.dp) + rectF.left;
        float fHeight = (rectF.right - f3) - (this.mode != 0 ? rectF.height() * 0.7f : 8.0f * this.dp);
        this.text.setTextAlign(Paint.Align.LEFT);
        this.text.setTextSize(9.0f * this.dp);
        this.text.setColor((i & 16777215) | (-1073741824));
        canvas.drawText(btn.sub.toUpperCase(Locale.US), f3, fCenterY - (6.0f * this.dp), this.text);
        this.text.setFakeBoldText(true);
        fitText(btn.label, fHeight, 15.0f * this.dp);
        this.text.setColor(-1);
        canvas.drawText(btn.label, f3, (12.0f * this.dp) + fCenterY, this.text);
        this.text.setFakeBoldText(false);
    }

    void drawHead(Canvas canvas, Btn btn) {
        int i = CATEGORY_COLORS[btn.icon];
        this.text.setTextAlign(Paint.Align.LEFT);
        this.text.setFakeBoldText(true);
        this.text.setTextSize(this.dp * 12.0f);
        this.text.setColor(i);
        canvas.drawText(btn.label.toUpperCase(Locale.US), btn.r.left + (4.0f * this.dp), btn.r.bottom - (9.0f * this.dp), this.text);
        this.text.setFakeBoldText(false);
        this.paint.setColor((i & 16777215) | 805306368);
        canvas.drawRect((14.0f * this.dp) + this.text.measureText(btn.label.toUpperCase(Locale.US)) + btn.r.left, btn.r.bottom - (13.0f * this.dp), btn.r.right, btn.r.bottom - (this.dp * 12.0f), this.paint);
    }

    /**
     * "YOU ARE HERE" over the current system: drawn after the lanes and colony glows,
     * on a dark plate so no lane or star shows through it, and above the selection
     * reticle (which reaches about 27dp up) so its tick never cuts the text.
     */
    private void drawYouAreHere(Canvas canvas) {
        if (this.currentSystem == null || this.currentSystem.owner != this.galaxy) return;
        float x = sX(this.currentSystem), base = sY(this.currentSystem) - 32.0f * this.dp;
        this.text.setTextAlign(Paint.Align.CENTER);
        this.text.setTextSize(10.0f * this.dp);
        float hw = this.text.measureText("YOU ARE HERE") / 2 + 5 * this.dp;
        this.tmpRect.set(x - hw, base - 11.0f * this.dp, x + hw, base + 4.0f * this.dp);
        this.paint.setStyle(Paint.Style.FILL);
        this.paint.setColor(0xD00A1020);
        canvas.drawRoundRect(this.tmpRect, 7 * this.dp, 7 * this.dp, this.paint);
        this.text.setColor(SolarSimTheme.SOLAR);
        canvas.drawText("YOU ARE HERE", x, base, this.text);
    }

    void openGalaxy() {
        if (Homeland.on(this.civ)) return; // nobody can go there yet
        if (this.galaxy != null) {
            if (civActive()) civView.refreshSeen();
            this.galaxyOpen = true;
            this.menuOpen = false;
            this.helpOpen = false;
            cancelAim();
            this.wellActive = false;
            this.windStar = null;
            float fMin = (float) ((0.46f * Math.min(getWidth(), getHeight())) / (1000.0d * this.galaxy.scale));
            if (this.currentSystem == null || this.currentSystem.owner != this.galaxy) {
                this.gcx = 0.0d;
                this.gcy = 0.0d;
                this.gzoom = fMin;
                this.gSel = null;
                return;
            }
            updGalRot();
            this.gcx = rX(this.currentSystem.x, this.currentSystem.y);
            this.gcy = rY(this.currentSystem.x, this.currentSystem.y);
            this.gzoom = ((double) fMin) * 2.5d;
            this.gSel = this.currentSystem;
            return;
        }
        openCreate();
    }

    /** how fast each kind of galaxy turns, as a share of a spiral's pace: ellipticals and irregulars have no ordered spin */
    static final double[] GAL_SPIN = {1.0, 1.0, 0.0, 0.8, 0.0};

    void updGalRot() {
        int gt = this.galaxy == null ? 0 : this.galaxy.type;
        double spin = gt >= 0 && gt < GAL_SPIN.length ? GAL_SPIN[gt] : 1.0;
        // turned against the way the arms wind outward, so the arms trail behind the rotation as real spiral arms do
        double d = -(this.galTime / 70080.0d) * 3.141592653589793d * 2.0d * spin;
        this.gRotC = (float) Math.cos(d);
        this.gRotS = (float) Math.sin(d);
    }

    double rX(double d, double d2) {
        return (((double) this.gRotC) * d) - (((double) this.gRotS) * d2);
    }

    double rY(double d, double d2) {
        return (((double) this.gRotS) * d) + (((double) this.gRotC) * d2);
    }

    float sX(Galaxy.StarSys starSys) {
        return gsx(rX(starSys.x, starSys.y));
    }

    float sY(Galaxy.StarSys starSys) {
        return gsy(rY(starSys.x, starSys.y));
    }

    float gsx(double d) {
        return (float) (((d - this.gcx) * this.gzoom) + (((double) getWidth()) / 2.0d));
    }

    float gsy(double d) {
        return (float) (((d - this.gcy) * this.gzoom) + (((double) getHeight()) / 2.0d));
    }

    void clearScene() {
        this.bodies.clear();
        this.pending.clear();
        this.effects.clear();
        this.shocks.clear();
        this.blasts.clear();
        this.storms.clear();
        this.remnants.clear();
        this.windStar = null;
        this.pCount = 0;
        this.pCursor = 0;
        this.selected = null;
        cancelAim();
        this.simTime = 0.0d;
        this.camY = 0.0d;
        this.camX = 0.0d;
        this.follow = false;
    }

    static final int WORM_COLOR = 0xFFB07CFF;
    final android.graphics.Path wormPath = new android.graphics.Path();

    /**
     * galaxy map: each wormhole pair as a faint bowed thread, brightest at the mouths and all but gone in the middle (so
     * it never scores a line across the map), with a few sparks running along it. Picking either end lights it up.
     */
    void drawWormholes(Canvas canvas, float width, float height) {
        Galaxy g = this.galaxy;
        if (g == null || g.wormA.length == 0) return;
        float t = (System.currentTimeMillis() % 100000L) / 1000f;
        for (int i = 0; i < g.wormA.length; i++) {
            Galaxy.StarSys a = g.systems.get(g.wormA[i]), b = g.systems.get(g.wormB[i]);
            if (!charted(a) && !charted(b)) continue; // undiscovered: finding either mouth shows where it leads
            boolean lit = this.gSel == a || this.gSel == b;
            float ax = sX(a), ay = sY(a), bx = sX(b), by = sY(b);
            float mx = (ax + bx) / 2, my = (ay + by) / 2, dx = bx - ax, dy = by - ay;
            float cx = mx - dy * 0.18f, cy = my + dx * 0.18f; // bowed to one side, clear of the lanes
            wormPath.reset();
            wormPath.moveTo(ax, ay);
            wormPath.quadTo(cx, cy, bx, by);
            int end = lit ? 0xD0 : 0x70, mid = lit ? 0x60 : 0x0C;
            this.paint.setStyle(Paint.Style.STROKE);
            this.paint.setStrokeCap(Paint.Cap.ROUND);
            this.paint.setStrokeWidth((lit ? 1.8f : 1.2f) * this.dp);
            this.paint.setShader(new LinearGradient(ax, ay, bx, by, new int[]{(end << 24) | 0xB07CFF, (mid << 24) | 0x8A6CFF, (end << 24) | 0xB07CFF},
                    new float[]{0, 0.5f, 1}, Shader.TileMode.CLAMP));
            canvas.drawPath(wormPath, this.paint);
            this.paint.setShader(null);
            // sparks drifting through, both ways
            this.paint.setStyle(Paint.Style.FILL);
            for (int k = 0; k < (lit ? 6 : 3); k++) {
                float u = ((t * 0.12f + k / (lit ? 6f : 3f)) % 1f);
                if ((k & 1) == 1) u = 1 - u;
                float om = 1 - u, px = om * om * ax + 2 * om * u * cx + u * u * bx, py = om * om * ay + 2 * om * u * cy + u * u * by;
                float vis = (float) Math.pow(Math.abs(u - 0.5f) * 2, 1.5f); // fade out mid-way, like the thread
                int al = (int) ((lit ? 230 : 150) * Math.max(lit ? 0.35f : 0f, vis));
                if (al < 6) continue;
                this.paint.setShader(new RadialGradient(px, py, 3.2f * this.dp, new int[]{(al << 24) | 0xE8DCFF, 0}, null, Shader.TileMode.CLAMP));
                canvas.drawCircle(px, py, 3.2f * this.dp, this.paint);
            }
            this.paint.setShader(null);
            float r = Math.max(8.5f * this.dp, (float) Math.min(14 * this.dp, this.gzoom * 12)); // round the star, not over it
            drawVortex(canvas, ax, ay, r, t, 1, a.seed, false);
            drawVortex(canvas, bx, by, r, t, -1, b.seed, false);
        }
        this.paint.setStrokeCap(Paint.Cap.BUTT);
        this.paint.setStyle(Paint.Style.FILL);
    }

    /**
     * A wormhole mouth: a soft violet glow, spiral arms of light winding in, a bright thin rim where light is bent round
     * the throat, and (when big enough) a dim window onto the far side's stars.
     */
    void drawVortex(Canvas c, float x, float y, float r, float t, int dir, long seed, boolean detailed) {
        Paint p = this.paint;
        p.setStyle(Paint.Style.FILL);
        // outer glow
        float g = r * 2.4f;
        p.setShader(new RadialGradient(x, y, g, new int[]{0x00000000, 0x55603CC0, 0x22402890, 0}, new float[]{0, r / g, 0.62f, 1}, Shader.TileMode.CLAMP));
        c.drawCircle(x, y, g, p);
        // spiral arms: tapered streaks winding into the throat
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeCap(Paint.Cap.BUTT); // (round ends would bead where the translucent segments overlap)
        p.setShader(null);
        int arms = detailed ? 5 : 3, steps = detailed ? 26 : 12;
        float spin = dir * t * (detailed ? 0.9f : 1.6f);
        for (int a = 0; a < arms; a++) {
            float a0 = spin + a * 6.2831853f / arms;
            float px = 0, py = 0;
            for (int k = 0; k <= steps; k++) {
                float u = k / (float) steps;               // 0 at the outside, 1 at the rim
                float rr = r * (2.05f - 1.05f * u);
                float th = a0 + dir * 2.6f * u * u;          // winds tighter toward the throat
                float qx = x + (float) Math.cos(th) * rr, qy = y + (float) Math.sin(th) * rr;
                if (k > 0) {
                    int al = (int) (200 * u * u);
                    p.setStrokeWidth(Math.max(0.6f, r * (detailed ? 0.045f : 0.09f) * (0.3f + u)));
                    p.setColor((al << 24) | ((a & 1) == 0 ? 0xC6A2FF : 0x8FD8FF));
                    c.drawLine(px, py, qx, qy, p);
                }
                px = qx;
                py = qy;
            }
        }
        // the throat: a dim window onto somewhere else (on the map, the star itself sits in it)
        p.setStyle(Paint.Style.FILL);
        if (detailed) {
            p.setShader(new RadialGradient(x, y, r, new int[]{0xFF0A0620, 0xFF120A30, 0xFF2A1660}, new float[]{0, 0.7f, 1}, Shader.TileMode.CLAMP));
            c.drawCircle(x, y, r, p);
            p.setShader(null);
        }
        if (detailed && r > 14 * this.dp) {
            java.util.Random rnd = new java.util.Random(seed);
            float turn = dir * t * 0.05f;
            for (int k = 0; k < 40; k++) {
                float th = rnd.nextFloat() * 6.2831853f + turn, d = (float) Math.sqrt(rnd.nextFloat()) * r * 0.92f;
                float sz = (0.5f + rnd.nextFloat()) * this.dp * 0.9f;
                int col = rnd.nextInt(3) == 0 ? 0xFFE0C0 : 0xC8D8FF;
                // squeezed toward the rim, as a lens would
                float sq = 0.55f + 0.45f * (d / r);
                p.setColor(((int) (110 + rnd.nextInt(120)) << 24) | col);
                c.drawCircle(x + (float) Math.cos(th) * d * sq, y + (float) Math.sin(th) * d * sq, sz, p);
            }
        }
        // the bright, thin rim: brightest on the side the light comes round
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(Math.max(1.0f, r * (detailed ? 0.05f : 0.12f)));
        SweepGradient sg = new SweepGradient(x, y, new int[]{0xFFF2E8FF, 0x99B07CFF, 0x667FD8FF, 0x99B07CFF, 0xFFF2E8FF}, null);
        remM.setRotate((dir * t * 40) % 360, x, y);
        sg.setLocalMatrix(remM);
        p.setShader(sg);
        c.drawCircle(x, y, r, p);
        p.setShader(null);
        p.setStrokeCap(Paint.Cap.BUTT);
        p.setStyle(Paint.Style.FILL);
    }

    // ---- the wormhole mouth in the system on screen: a stand-in body (not in bodies) that craft can aim at and fly into ----
    Body wormBody;
    double wormR, wormW, wormAng0;
    int wormFor = -1;

    /** keeps wormBody on its circular orbit around the stars' centre of mass (null if this system has no wormhole) */
    void updateWormBody() {
        Galaxy.StarSys st = this.currentSystem;
        if (st == null || this.galaxy == null || st.owner != this.galaxy || this.galaxy.wormTo(st.index) < 0) {
            this.wormBody = null;
            this.wormFor = -1;
            return;
        }
        double M = 0, cx = 0, cy = 0, cvx = 0, cvy = 0;
        for (Body b : this.bodies) {
            if (!b.alive || !b.star || b.eater != null) continue;
            M += b.m;
            cx += b.m * b.x;
            cy += b.m * b.y;
            cvx += b.m * b.vx;
            cvy += b.m * b.vy;
        }
        if (M <= 0) {
            this.wormBody = null;
            return;
        }
        cx /= M;
        cy /= M;
        cvx /= M;
        cvy /= M;
        if (this.wormBody == null || this.wormFor != st.index) {
            this.wormFor = st.index;
            this.wormR = wormSpot(st, cx, cy);
            this.wormW = wormSize(this.wormR);
            this.wormAng0 = new java.util.Random(st.seed ^ 0x77AAL).nextDouble() * Math.PI * 2;
            Galaxy.StarSys to = this.galaxy.systems.get(this.galaxy.wormTo(st.index));
            this.wormBody = new Body("Wormhole to " + to.name, 0, 0, 0, 0, 1.0E-9, 0xFFB07CFF, false);
        }
        // a rip in space, not a body: it doesn't orbit, it stays put beside the system's centre of mass
        this.wormBody.r = this.wormW;
        this.wormBody.x = cx + Math.cos(this.wormAng0) * this.wormR;
        this.wormBody.y = cy + Math.sin(this.wormAng0) * this.wormR;
        this.wormBody.vx = cvx;
        this.wormBody.vy = cvy;
    }

    /**
     * Where the mouth sits: in the widest gap between the worlds' orbits (planets sweep whole circles, so a fixed point
     * on one of their paths would be hit sooner or later), well clear of the star; past the outermost world if the gaps
     * are all narrow.
     */
    double wormSpot(Galaxy.StarSys st, double cx, double cy) {
        java.util.ArrayList<Double> rs = new java.util.ArrayList<>();
        double starR = 0;
        for (Body b : this.bodies) {
            if (!b.alive || b.eater != null) continue;
            double d = Math.hypot(b.x - cx, b.y - cy);
            if (b.star) starR = Math.max(starR, d + b.r);
            else if (b.craft == 0 && !b.debris && !b.moon && b.impactor == 0 && b.m >= 0.02) rs.add(d);
        }
        double fallback = wormOrbit(st);
        if (rs.isEmpty()) return fallback;
        java.util.Collections.sort(rs);
        double lo = Math.max(starR * 4, Galaxy.innerOrbit(st) * 2);
        double best = -1, spot = Math.max(lo, rs.get(rs.size() - 1) * 1.45); // beyond the last world
        double prev = lo;
        for (double r : rs) {
            if (r > prev) {
                double gap = r / prev; // how roomy, as a ratio: the same in a tight inner system as far out
                if (gap > 1.9 && gap > best) {
                    best = gap;
                    spot = Math.sqrt(r * prev);
                }
            }
            prev = Math.max(prev, r);
        }
        return spot;
    }

    /** how far out a system's wormhole circles: past the habitable zone, inside reach of ordinary launches */
    static double wormOrbit(Galaxy.StarSys st) {
        double hz = Galaxy.habitableZone(st);
        return Math.max(Galaxy.innerOrbit(st) * 3, Math.max(hz * 1.9, Math.min(st.outerOrbit() * 0.75, hz * 3.0)));
    }

    /** the mouth's radius: big enough to aim a craft into */
    static double wormSize(double orbit) {
        return Math.max(4, Math.min(22, orbit * 0.05));
    }

    /** the wormhole's label (from last frame's mouth), so planet names step round it */
    void reserveWormholeLabel() {
        Body w = this.wormBody;
        if (w == null || this.currentSystem == null) return;
        float x = wx(w.x), y = wy(w.y);
        float r = (float) Math.max(12 * this.dp, w.r * this.zoom);
        this.text.setTextSize(11 * this.dp);
        float hw = this.text.measureText(w.name + (civActive() ? " · fly a craft in" : "")) / 2 + 3 * this.dp;
        float base = y + r * 2.1f + 12 * this.dp;
        labelBoxes.add(new RectF(x - hw, base - 11 * this.dp, x + hw, base + 4 * this.dp));
    }

    /** inside a system: the wormhole mouth, labelled with where it leads */
    void drawLocalWormhole(Canvas canvas) {
        updateWormBody();
        Body w = this.wormBody;
        if (w == null) return;
        float x = wx(w.x), y = wy(w.y);
        float r = (float) Math.max(12 * this.dp, w.r * this.zoom);
        if (x < -r * 2 || y < -r * 2 || x > getWidth() + r * 2 || y > getHeight() + r * 2) return;
        float t = (System.currentTimeMillis() % 100000L) / 1000f;
        Galaxy.StarSys to = this.galaxy.systems.get(this.galaxy.wormTo(this.currentSystem.index));
        drawVortex(canvas, x, y, r, t, 1, to.seed, true);
        this.paint.setStyle(Paint.Style.FILL);
        this.text.setTextAlign(Paint.Align.CENTER);
        this.text.setTextSize(11 * this.dp);
        this.text.setFakeBoldText(false);
        this.text.setColor(0xDDCDB4FF);
        canvas.drawText(w.name + (civActive() ? " · fly a craft in" : ""), x, y + r * 2.1f + 12 * this.dp, this.text);
        this.text.setTextAlign(Paint.Align.LEFT);
    }

    void loadSystem(Galaxy.StarSys starSys) {
        clearScene();
        this.sceneDirty = false;
        this.currentSystem = starSys;
        starSys.visited = true;
        this.sceneName = starSys.name;
        Body bodyPopulateSystem = populateSystem(starSys);
        this.zoom = clamp((0.44d * ((double) Math.min(getWidth(), getHeight()))) / Math.max(60.0d, starSys.outerOrbit()), 0.02d, 300.0d);
        if (bodyPopulateSystem != null) {
            this.selected = bodyPopulateSystem;
            if (!Homeland.on(this.civ)) toast("Life detected! " + bodyPopulateSystem.name + " is a living world");
        } else {
            toast("Arrived at " + starSys.name + " · " + (starSys.mag == Magnetars.HYBRID ? "Pulsar-magnetar hybrid" : starSys.hz >= 0 ? Hazard.NAMES[starSys.hz] : starSys.special >= 0 ? Galaxy.SPECIAL_NAMES[starSys.special] : Galaxy.KIND_NAMES[starSys.kind]));
        }
        if (starSys.special >= 0) {
            toast(Galaxy.SPECIAL_NAMES[starSys.special] + ": " + Galaxy.SPECIAL_DESC[starSys.special]);
        }
        if (starSys.mag >= 0) toast(Magnetars.TEXT[starSys.mag][0] + ": " + Magnetars.TEXT[starSys.mag][1]);
        civView.civ = this.civ;
        if (this.civ != null && starSys.index == this.civ.homeSys) this.civ.surveyed.remove("moons:settled"); // made anew
        civView.onSystemLoaded();
        if (this.coop != null && !this.startingCoop) this.coop.onEnterSystem(starSys.index);
    }

    /** a moon that was destroyed, for systems that are made anew (a star joined them): kept with the civilization's surveys */
    private static String goneKey(int sys, String moon) { return "gone:" + Civ.key(sys, moon); }

    /** before {@code from} is made anew as part of {@code to}: remembers which of its moons no longer exist */
    void noteGoneMoons(Galaxy.StarSys from, Galaxy.StarSys to) {
        java.util.List<Body> left = this.currentSystem == from ? this.bodies : from.saved == null ? null : parseBodies(from.saved);
        if (this.civ == null || left == null || left.isEmpty()) return; // as it was made
        java.util.HashSet<String> names = new java.util.HashSet<>();
        for (Body b : left) if (b.alive) names.add(b.name);
        for (Galaxy.Planet p : from.planets) for (Galaxy.Moon m : p.moons) if (!names.contains(m.name)) this.civ.surveyed.add(goneKey(to.index, m.name));
    }

    /** whether the system was saved after its star exploded */
    boolean savedRemnant(Galaxy.StarSys st) {
        java.util.List<Body> was = st.saved == null ? null : parseBodies(st.saved);
        if (was != null) for (Body b : was) if (b.star && b.stype == 2) return true;
        return false;
    }

    /**
     * Where a world's moons go. Hand-made systems give moon distances that predate the believable sizes, so a moon could
     * start inside a big planet or inside its Roche limit and be torn apart at once. All the world's moons move out together
     * (keeping their order and spacing) until each is clear of both; if that would put them past what the world can hold
     * (0.4 Hill radii), or start out there, they are spread back in between the inner limit and that.
     */
    /** closest approach to the system's centre of a body on its current orbit about mass M there (its Hill sphere is smallest then) */
    static double periapsis(Body b, double M) {
        double r = Math.hypot(b.x, b.y), v2 = b.vx * b.vx + b.vy * b.vy, mu = G * (M + b.m);
        double inv = 2 / r - v2 / mu;
        if (inv <= 0) return r;
        double a = 1 / inv, h = b.x * b.vy - b.y * b.vx, e2 = 1 - h * h / (mu * a);
        return a * (1 - Math.sqrt(Math.max(0, e2)));
    }

    /** the smallest a moon is drawn beside its planet: a giant's moons are a few hundredths of it across and read as background stars */
    static final double MOON_MIN = 0.15;

    /** draw a moon at least MOON_MIN of its planet across (its k is saved; tides still see its matter, Body.physR) */
    static void moonFloor(Body mb, Body p) {
        if (mb.r >= MOON_MIN * p.r || mb.m <= 0) return;
        mb.k = MOON_MIN * p.r / Math.cbrt(mb.m);
        mb.updateRadius();
    }

    /** how close a moon may sit to its world: clear of the surface and, for a heavy moon, of the Roche limit in tidalCheck */
    static double moonNeed(Body p, Galaxy.Moon mo) {
        Body t = new Body("t", 0, 0, 0, 0, mo.m, 0, false);
        t.moon = true; // a moon's own size, as moon() gives it
        t.type(mo.type);
        double tr = Math.max(t.r, MOON_MIN * p.r); // as drawn (moonFloor)
        // well clear of the planet as drawn: at least 2 of its radii (2.5 left 29% of giants with no room for any moon), and past its
        // rings (drawn out to 2.35) by the moon's own width
        double need = Math.max((p.r + tr) * 1.4, Math.max(2.0 * p.r, p.rings ? 2.35 * p.r + 2 * tr : 0));
        if (mo.m >= 0.05 && p.m >= 30 * mo.m && t.physR() > 0)
            need = Math.max(need, 1.15 * 1.3 * p.r * ((Math.cbrt(p.m) / p.r) / (Math.cbrt(mo.m) / t.physR())));
        return need;
    }

    /** the step outward from one moon to the next: at least 18% (30% round a giant), and 4 mutual Hill radii between the pair so they never stir each other up */
    static double moonStep(Body p, Galaxy.Moon a, Galaxy.Moon b) {
        double c = 2 * Math.cbrt((a.m + b.m) / (3 * p.m));
        // a giant's family (GEN 16: up to 6 small moons) packed at 1.18 sat on the edge of chaos and lost a moon in about 1 system in 150; 1.3 holds
        double least = p.ptype == Body.P_GAS || p.ptype == Body.P_ICEGIANT ? 1.3 : 1.18;
        return c >= 0.9 ? 1e9 : Math.max(least, (1 + c) / (1 - c));
    }

    /**
     * Where each moon goes (NaN: no room, leave it out). Moons sit clear of the surface and Roche limit, a moon-mass step apart,
     * and inside 0.4 Hill radii (0.36 round a giant) of the planet's closest approach to its star (past that the star pulls them into their world).
     * When they don't all fit, the smallest ordinary moons are dropped; special (tagged) moons always stay.
     */
    static double[] moonDists(Body p, ArrayList<Galaxy.Moon> ms, double hill) {
        int n = ms.size();
        double[] ds = new double[n];
        if (n == 0) return ds;
        double[] need = new double[n];
        double f = 1;
        for (int i = 0; i < n; i++) {
            need[i] = moonNeed(p, ms.get(i));
            if (ms.get(i).d > 0) f = Math.max(f, need[i] / ms.get(i).d);
        }
        for (int i = 0; i < n; i++) ds[i] = ms.get(i).d * f;
        if (hill <= 0) return ds; // around a companion star: no cap
        // round a giant, keep moons a little further in: at 0.39-0.40 Hill the star swung them about and SystemSweep lost one in 2 of 1705 systems
        boolean giant = p.ptype == Body.P_GAS || p.ptype == Body.P_ICEGIANT;
        double lim = hill * (giant ? 0.36 : 0.4);
        // innermost first, as written
        Integer[] order = new Integer[n];
        for (int i = 0; i < n; i++) order[i] = i;
        final double[] key = ds.clone();
        java.util.Arrays.sort(order, new java.util.Comparator<Integer>() {
            public int compare(Integer x, Integer y) {
                return Double.compare(key[x], key[y]);
            }
        });
        boolean[] keep = new boolean[n];
        java.util.Arrays.fill(keep, true);
        while (true) {
            // pack the kept moons outward from the innermost, each a step past the last
            // first from where the innermost was written (a planned home moon stays where it was put), else as tight as allowed
            double[] pk = new double[n];
            int kept = 0, last = -1;
            boolean fits = true;
            for (int pass = 0; pass < 2; pass++) {
                double x = 0;
                int prev = -1;
                kept = 0;
                for (int k = 0; k < n; k++) {
                    int i = order[k];
                    if (!keep[i]) continue;
                    x = prev < 0 ? (pass == 0 ? Math.max(need[i], ds[i]) : need[i]) : Math.max(need[i], x * moonStep(p, ms.get(prev), ms.get(i)));
                    pk[i] = x;
                    prev = i;
                    last = i;
                    kept++;
                }
                if (kept == 0 || pk[last] <= lim) break;
            }
            if (kept == 0) break;
            if (pk[last] > lim) fits = false;
            if (fits) {
                // the written spacing if it keeps every rule, else the packed one spread evenly out to the limit
                boolean asWritten = true;
                int prev = -1;
                for (int k = 0; k < n; k++) {
                    int i = order[k];
                    if (!keep[i]) continue;
                    if (ds[i] < need[i] || ds[i] > lim || (prev >= 0 && ds[i] < ds[prev] * moonStep(p, ms.get(prev), ms.get(i)))) asWritten = false;
                    prev = i;
                }
                if (!asWritten) {
                    double to = Math.max(pk[last], hill * 0.34); // several moons: the outermost a little inside the limit, where the star stirs it less
                    double g = kept > 1 ? Math.pow(to / pk[last], 1.0 / (kept - 1)) : 1;
                    int j = 0;
                    for (int k = 0; k < n; k++) {
                        int i = order[k];
                        if (!keep[i]) continue;
                        ds[i] = kept > 1 ? pk[i] * Math.pow(g, j) : Math.max(need[i], Math.min(ds[i], giant ? hill * 0.34 : lim)); // a lone moon: back in, never inside its limit
                        j++;
                    }
                }
                break;
            }
            // too many: drop the smallest ordinary moon and try again; if only special moons are left, place them as packed
            int drop = -1;
            for (int i = 0; i < n; i++) if (keep[i] && ms.get(i).tag == 0 && (drop < 0 || ms.get(i).m < ms.get(drop).m)) drop = i;
            if (drop < 0) {
                for (int i = 0; i < n; i++) if (keep[i]) ds[i] = pk[i];
                break;
            }
            keep[drop] = false;
        }
        for (int i = 0; i < n; i++) if (!keep[i]) ds[i] = Double.NaN;
        return ds;
    }

    /** a planet of the data as the view builds it, for its size */
    static Body sizeOf(Galaxy.Planet p) {
        Body b = new Body("t", 0, 0, 0, 0, p.m, 0, false).type(p.type);
        b.rings = p.rings; // moons keep clear of the rings (moonNeed)
        return b;
    }

    /** the radius such a world gets in the scene */
    static double sizeOf(int type, double m) {
        return new Body("t", 0, 0, 0, 0, m, 0, false).type(type).r;
    }

    Body populateSystem(Galaxy.StarSys starSys) {
        Random random = new Random(starSys.seed ^ 2685821657736338717L);
        double d = starSys.totalMass();
        if (starSys.kind == 4) {
            double dSqrt = Math.sqrt((G * d) / starSys.sep);
            Body body = new Body(starSys.name + " A", ((-starSys.sep) * starSys.m2) / d, 0.0d, 0.0d, ((-dSqrt) * starSys.m2) / d, starSys.m1, 0, true);
            Body body2 = new Body(starSys.name + " B", (starSys.sep * starSys.m1) / d, 0.0d, 0.0d, (starSys.m1 * dSqrt) / d, starSys.m2, 0, true);
            this.bodies.add(body);
            this.bodies.add(body2);
        } else {
            Body body3 = new Body(starSys.name, 0.0d, 0.0d, 0.0d, 0.0d, starSys.m1, 0, true);
            if (starSys.kind == 5) {
                body3.stype = 1;
            } else if (starSys.kind == 6) {
                body3.stype = 2;
                body3.magnetar = starSys.hz == Hazard.MAGNETAR;
                body3.hybrid = body3.magnetar && starSys.mag == Magnetars.HYBRID;
            }
            body3.updateRadius();
            body3.event = null;
            this.bodies.add(body3);
        }
        ArrayList<Body> sBodies = new ArrayList<>(); // the companion stars, in sStars order (planets name them by index)
        for (Galaxy.Planet planet : starSys.sStars) {
            double dNextDouble = random.nextDouble() * 3.141592653589793d * 2.0d;
            double dCircularSpeed = circularSpeed(planet.m + d, planet.a);
            Body body4 = new Body(planet.name, planet.a * Math.cos(dNextDouble), planet.a * Math.sin(dNextDouble), (-dCircularSpeed) * Math.sin(dNextDouble), Math.cos(dNextDouble) * dCircularSpeed, planet.m, 0, true);
            body4.updateRadius();
            body4.event = null;
            this.bodies.add(body4);
            sBodies.add(body4);
        }
        Body body5 = null;
        for (Galaxy.Planet planet2 : starSys.planets) {
            Body bodyType;
            if (planet2.host >= 0 && planet2.host < sBodies.size()) {
                // planet around a companion star (e.g. a star orbiting a black hole)
                bodyType = orbiter(sBodies.get(planet2.host), planet2.name, planet2.a, planet2.m, planet2.color, false).type(planet2.type);
            } else {
                double dNextDouble2 = random.nextDouble() * 3.141592653589793d * 2.0d;
                double dCircularSpeed2 = circularSpeed(planet2.m + d, planet2.a);
                bodyType = new Body(planet2.name, planet2.a * Math.cos(dNextDouble2), planet2.a * Math.sin(dNextDouble2), (-dCircularSpeed2) * Math.sin(dNextDouble2), Math.cos(dNextDouble2) * dCircularSpeed2, planet2.m, planet2.color, false).type(planet2.type);
                this.bodies.add(bodyType);
            }
            bodyType.rings = planet2.rings;
            bodyType.seed = Body.worldSeed(starSys.seed, planet2.name);
            Body body6 = planet2.living() ? bodyType : body5;
            double[] md = moonDists(bodyType, planet2.moons, planet2.host >= 0 ? 0 : periapsis(bodyType, d) * Math.cbrt(planet2.m / (3 * d)));
            for (int mi = 0; mi < planet2.moons.size(); mi++) {
                Galaxy.Moon moon = planet2.moons.get(mi);
                if (Double.isNaN(md[mi])) continue; // no room (Galaxy.fitMoons drops these from the data first)
                if (this.civ != null && this.civ.surveyed.contains(goneKey(starSys.index, moon.name))) continue;
                Body mb = moon(bodyType, moon.name, md[mi], moon.m, moon.color, false).type(moon.type);
                mb.seed = Body.worldSeed(starSys.seed, moon.name);
                moonFloor(mb, bodyType);
            }
            body5 = body6;
        }
        if (starSys.hz == Hazard.MAGNETAR) for (Body b : this.bodies) if (!b.star) b.magnetar = true; // scarred by the star: each world's card says how
        specialExtras(starSys, random);
        if (starSys.newborn) newbornDisk(starSys, random);
        zeroMomentum();
        return body5;
    }

    /** a star newly born from a nebula: still wrapped in the disc of planetesimals its worlds will grow from */
    void newbornDisk(Galaxy.StarSys st, Random r) {
        Body c = this.bodies.get(0);
        double sc = Math.cbrt(c.m / 15000.0d);
        for (int i = 0; i < 80; i++) {
            double a = (70 + Math.pow(r.nextDouble(), 0.8) * 480) * sc, an = r.nextDouble() * Math.PI * 2;
            double v = Math.sqrt(G * c.m / a) * (0.97 + r.nextDouble() * 0.06);
            int t = a > 260 * sc ? 4 : 0;
            Body b = new Body("Planetesimal", c.x + Math.cos(an) * a, c.y + Math.sin(an) * a, c.vx - Math.sin(an) * v, c.vy + Math.cos(an) * v,
                    0.2 + r.nextDouble() * 0.9, planetColor(t), false).type(t);
            b.debris = true;
            b.accretes = true;
            b.k = 1.6d;
            b.updateRadius();
            this.bodies.add(b);
        }
        // and the warm dust still falling in
        for (int i = 0; i < 40; i++) {
            double a = (40 + r.nextDouble() * 300) * sc, an = r.nextDouble() * Math.PI * 2, v = Math.sqrt(G * c.m / a);
            Body b = new Body("Warm dust", c.x + Math.cos(an) * a, c.y + Math.sin(an) * a, c.vx - Math.sin(an) * v, c.vy + Math.cos(an) * v,
                    0.002, r.nextInt(2) == 0 ? 0xFFFFB070 : 0xFFE88A50, false).type(5);
            b.debris = true;
            b.k = 0.6d;
            b.updateRadius();
            this.bodies.add(b);
        }
    }

    /** the civilisation's own homeworld, in its home system */
    boolean isHomeWorld(Body p) {
        return this.civ != null && this.currentSystem != null && this.currentSystem.index == this.civ.homeSys && p.name.equals(this.civ.homeBody);
    }

    /** whether a moon circles this world (within its Hill radius h) */
    boolean hasMoon(Body p, double h) {
        for (Body o : this.bodies) if (o != p && o.moon && Math.hypot(o.x - p.x, o.y - p.y) < h) return true;
        return false;
    }

    /** space objects of notable systems: belts, dust disks, comet storms, moonlet rings, trojans, panel swarms, rogues */
    void notableExtras(Galaxy.StarSys st, Random r) {
        double M = st.totalMass();
        for (String e : st.extras.split(";")) {
            String[] a = e.split("/");
            try {
                switch (a[0]) {
                    case "belt":
                    case "dust": {
                        boolean dust = a[0].equals("dust");
                        double a1 = Double.parseDouble(a[1]), a2 = Double.parseDouble(a[2]);
                        int n = Integer.parseInt(a[3]);
                        // keep the rubble out of each planet's feeding zone (about 3.5 Hill radii either side of its orbit):
                        // rocks there are swept up or flung out within a few orbits, so a real belt never survives there.
                        // A rocky world with moons gets a wider, strict margin (BELT_CLEAR Hill radii): a rock flung inward
                        // from the belt's edge would knock its moons off. The belt keeps only the stretches outside those.
                        ArrayList<double[]> zones = new ArrayList<>(), clear = new ArrayList<>(), whole = new ArrayList<>();
                        clear.add(new double[]{a1, a2});
                        whole.add(new double[]{a1, a2});
                        for (Body p : this.bodies) {
                            if (p.star || p.debris || p.moon || p.m < 0.3) continue;
                            double pa = Math.hypot(p.x, p.y), h = pa * Math.cbrt(p.m / (3 * M));
                            zones.add(new double[]{pa - 3.5 * h, pa + 3.5 * h});
                            // the civ's homeworld counts as one with moons: it gets them only after the scene loads
                            if (isHomeWorld(p) || (p.ptype != 7 && p.ptype != 8 && p.m < 15 && hasMoon(p, h))) clear = Galaxy.cut(clear, pa - Galaxy.BELT_CLEAR * h, pa + Galaxy.BELT_CLEAR * h);
                        }
                        double len = 0;
                        for (double[] z : clear) len += z[1] - z[0];
                        boolean homeIn = false; // never let rocks back next to a homeworld: they knock its moons off
                        for (Body p : this.bodies) if (isHomeWorld(p)) {
                            double pa = Math.hypot(p.x, p.y), h = pa * Math.cbrt(p.m / (3 * M));
                            if (pa + Galaxy.BELT_CLEAR * h > a1 && pa - Galaxy.BELT_CLEAR * h < a2) homeIn = true;
                        }
                        if (!homeIn && len < 0.25 * (a2 - a1)) { // a hand-made belt hugging a moon's world: keep the belt, soft rule only
                            clear = whole;
                            len = a2 - a1;
                        }
                        if (len <= 0) break;
                        for (int i = 0; i < n; i++) {
                            double d = a1;
                            for (int tries = 0; tries < 24; tries++) {
                                double pick = r.nextDouble() * len;
                                for (double[] z : clear) {
                                    if (pick <= z[1] - z[0]) { d = z[0] + pick; break; }
                                    pick -= z[1] - z[0];
                                }
                                boolean ok = true;
                                for (double[] z : zones) if (d > z[0] && d < z[1]) ok = false;
                                if (ok) break;
                            }
                            double an = r.nextDouble() * Math.PI * 2, v = Math.sqrt(G * M / d) * (0.985 + r.nextDouble() * 0.03);
                            int t = dust ? 5 : (r.nextInt(4) == 0 ? 4 : 0);
                            Body b = new Body(dust ? "Warm dust" : "Asteroid", Math.cos(an) * d, Math.sin(an) * d, -Math.sin(an) * v, Math.cos(an) * v,
                                    dust ? 0.002 : 0.02 + r.nextDouble() * 0.15, dust ? (r.nextInt(2) == 0 ? 0xFFFFB070 : 0xFFE88A50) : planetColor(t), false).type(t);
                            b.debris = true;
                            b.k = dust ? 0.6d : 1.4d;
                            b.updateRadius();
                            this.bodies.add(b);
                        }
                        break;
                    }
                    case "oort": { // a far, cold cloud of sleeping comets on near-circular orbits
                        int n = Integer.parseInt(a[1]);
                        double a1 = Double.parseDouble(a[2]), a2 = Double.parseDouble(a[3]);
                        for (int i = 0; i < n; i++) {
                            double d = a1 + (a2 - a1) * r.nextDouble(), an = r.nextDouble() * Math.PI * 2, v = Math.sqrt(G * M / d) * (0.97 + r.nextDouble() * 0.06);
                            Body b = new Body("Comet", Math.cos(an) * d, Math.sin(an) * d, -Math.sin(an) * v, Math.cos(an) * v, 0.02, planetColor(9), false).type(9);
                            b.debris = true;
                            b.updateRadius();
                            this.bodies.add(b);
                        }
                        break;
                    }
                    case "starswarm": { // ancient light-catching panels in a band around the star
                        double d0 = Double.parseDouble(a[1]);
                        int n = Integer.parseInt(a[2]);
                        for (int i = 0; i < n; i++) {
                            double d = d0 * (0.97 + r.nextDouble() * 0.06), an = (i + r.nextDouble() * 0.5) * Math.PI * 2 / n, v = Math.sqrt(G * M / d);
                            Body b = new Body("Orbital panel", Math.cos(an) * d, Math.sin(an) * d, -Math.sin(an) * v, Math.cos(an) * v, 0.0005, 0xFFFFD58A, false).type(0);
                            b.debris = true;
                            b.k = 0.6d;
                            b.updateRadius();
                            this.bodies.add(b);
                        }
                        break;
                    }
                    case "comets":
                    case "bigcomet": {
                        boolean big = a[0].equals("bigcomet");
                        int n = big ? 1 : Integer.parseInt(a[1]);
                        double q0 = Double.parseDouble(a[big ? 1 : 2]), Q0 = Double.parseDouble(a[big ? 2 : 3]);
                        for (int i = 0; i < n; i++) {
                            double q = q0 * (big ? 1 : 0.8 + r.nextDouble() * 0.6), Q = Q0 * (big ? 1 : 0.7 + r.nextDouble() * 0.5);
                            double sa = (q + Q) / 2, v = Math.sqrt(G * M * (2 / Q - 1 / sa)), an = r.nextDouble() * Math.PI * 2;
                            double dir = big || r.nextInt(5) != 0 ? 1 : -1; // a few go the wrong way round
                            Body b = new Body(big ? a[3] : "Comet", Math.cos(an) * Q, Math.sin(an) * Q, -Math.sin(an) * v * dir, Math.cos(an) * v * dir,
                                    big ? 0.4 : 0.03, planetColor(9), false).type(9);
                            b.debris = !big;
                            b.updateRadius();
                            this.bodies.add(b);
                        }
                        break;
                    }
                    case "rogue": {
                        double sa = Double.parseDouble(a[1]), ecc = Double.parseDouble(a[2]), m = Double.parseDouble(a[3]);
                        int t = Integer.parseInt(a[4]);
                        double Q = sa * (1 + ecc), v = Math.sqrt(G * M * (2 / Q - 1 / sa)), an = r.nextDouble() * Math.PI * 2;
                        Body b = new Body(a[5], Math.cos(an) * Q, Math.sin(an) * Q, -Math.sin(an) * v, Math.cos(an) * v, m, planetColor(t), false).type(t);
                        this.bodies.add(b);
                        break;
                    }
                    default: { // ring / troj / swarm around a planet
                        Body p = null;
                        for (Body b : this.bodies) if (a[1].equals(b.name)) p = b;
                        if (p == null) break;
                        int n = Integer.parseInt(a[2]);
                        if (a[0].equals("troj") || a[0].equals("arc")) {
                            boolean arc = a[0].equals("arc"); // collision debris strung out ahead of and behind the planet
                            double R = Math.hypot(p.x, p.y), base = Math.atan2(p.y, p.x), v = Math.sqrt(G * M / R);
                            for (int i = 0; i < n; i++) {
                                double an = arc ? base + (i % 2 == 0 ? 1 : -1) * (0.25 + r.nextDouble() * 0.6) : base + (i % 2 == 0 ? 1 : -1) * Math.PI / 3 + (r.nextDouble() - 0.5) * 0.35, d = R * (0.97 + r.nextDouble() * 0.06);
                                double vv = Math.sqrt(G * M / d);
                                Body b = new Body(arc ? "Debris" : "Trojan", Math.cos(an) * d, Math.sin(an) * d, -Math.sin(an) * vv, Math.cos(an) * vv,
                                        0.02 + r.nextDouble() * 0.08, planetColor(0), false).type(0);
                                b.debris = true;
                                b.k = 1.4d;
                                b.updateRadius();
                                this.bodies.add(b);
                            }
                        } else {
                            boolean swarm = a[0].equals("swarm");
                            double pr = p.r > 0 ? p.r : 0.5 * Math.cbrt(p.m);
                            for (int i = 0; i < n; i++) {
                                double d = swarm ? pr * (3.0 + (i % 2) * 0.4) : pr * (1.7 + r.nextDouble() * 0.9), an = r.nextDouble() * Math.PI * 2, v = Math.sqrt(G * p.m / d);
                                Body b = new Body(swarm ? "Orbital panel" : "Moonlet", p.x + Math.cos(an) * d, p.y + Math.sin(an) * d, p.vx - Math.sin(an) * v, p.vy + Math.cos(an) * v,
                                        0.0005, swarm ? 0xFFFFD58A : 0xFFD8D0C4, false).type(0);
                                b.debris = true;
                                b.k = 0.6d;
                                b.updateRadius();
                                this.bodies.add(b);
                            }
                        }
                        break;
                    }
                }
            } catch (RuntimeException ex) {
                // a bad entry never breaks the system
            }
        }
    }

    /** debris fields of unique systems: a nursery disk, a relic Dyson swarm */
    void specialExtras(Galaxy.StarSys st, Random r) {
        if (st.extras != null) notableExtras(st, r);
        if (st.special == Galaxy.S_SHROUD) { // a glowing accretion disk around the black hole
            Body c = this.bodies.get(0);
            for (int i = 0; i < 70; i++) {
                double a = 110 + r.nextDouble() * 60, an = r.nextDouble() * Math.PI * 2, v = Math.sqrt(G * c.m / a);
                Body b = new Body("Accretion glow", c.x + Math.cos(an) * a, c.y + Math.sin(an) * a, c.vx - Math.sin(an) * v, c.vy + Math.cos(an) * v,
                        0.003, i % 3 == 0 ? 0xFFFFE2A8 : 0xFFFF9A4A, false).type(0);
                b.debris = true;
                b.k = 0.6d;
                b.updateRadius();
                this.bodies.add(b);
            }
            return;
        }
        if (st.special != Galaxy.S_NURSERY && st.special != Galaxy.S_RELIC) return;
        Body c = this.bodies.get(0);
        boolean nursery = st.special == Galaxy.S_NURSERY;
        int n = nursery ? 90 : 36;
        for (int i = 0; i < n; i++) {
            double a = nursery ? 330 + Math.pow(r.nextDouble(), 0.8) * 420 : 46 + (i % 3) * 9 + r.nextDouble() * 2;
            double an = r.nextDouble() * Math.PI * 2;
            double v = Math.sqrt(G * c.m / a) * (nursery ? 0.97 + r.nextDouble() * 0.06 : 1.0);
            int t = nursery ? (a > 560 ? 4 : 0) : 0;
            double m = nursery ? 0.3 + r.nextDouble() * 1.2 : 0.004;
            Body b = new Body(nursery ? "Planetesimal" : "Swarm panel", c.x + Math.cos(an) * a, c.y + Math.sin(an) * a, c.vx - Math.sin(an) * v, c.vy + Math.cos(an) * v,
                    m, nursery ? planetColor(t) : 0xFFFFD58A, false).type(t);
            b.debris = true;
            b.k = nursery ? 1.6d : 0.6d;
            b.accretes = nursery;
            b.updateRadius();
            this.bodies.add(b);
        }
    }

    void buildGalaxyUi() {
        this.uiN = 0;
        float width = getWidth();
        float height = getHeight();
        float f = 8.0f * this.dp;
        this.topBarH = 56.0f * this.dp;
        btn(0, 4, 0, null, false, 0.0f, 0.0f, width, this.topBarH);
        float f2 = 42.0f * this.dp;
        btn(U_GAL_BACK, 1, U_CHIP, null, false, f, (this.topBarH - f2) / 2.0f, f + f2, (f2 + this.topBarH) / 2.0f);
        float f3 = 56.0f * this.dp;
        float f4 = width - f;
        btn(U_GAL_RANDOM, 5, 16, "Surprise", false, f4 - f3, 4.0f * this.dp, f4, this.topBarH - (4.0f * this.dp));
        float f5 = f4 - f3;
        btn(U_GAL_LIFE, 5, U_GEN_SHAPE_PREV, "Life only", this.lifeOnly, f5 - f3, 4.0f * this.dp, f5, this.topBarH - (4.0f * this.dp));
        if (this.civ != null) { // map mode: the wild regions in full colour, with what each gives
            float f6 = f5 - f3;
            btn(CivView.C_REGIONS, 5, Icons.REGIONS, "Regions", civView.regionLens, f6 - f3, 4.0f * this.dp, f6, this.topBarH - (4.0f * this.dp));
        }
        if (this.civ != null) {
            civView.buildGalaxyCard(width, height);
            return;
        }
        if (this.gSel != null) {
            float fMin = Math.min(width - (2.0f * f), 420.0f * this.dp);
            this.galCardHead = 0;
            this.galCard.set((width - fMin) / 2.0f, (height - f) - (186.0f * this.dp), (fMin + width) / 2.0f, height - f);
            btn(0, 4, 0, null, false, this.galCard.left, this.galCard.top, this.galCard.right, this.galCard.bottom);
            btn(U_GAL_CLOSE, 1, U_GAL_BACK, null, false, (this.galCard.right - (8.0f * this.dp)) - (36.0f * this.dp), (8.0f * this.dp) + this.galCard.top, this.galCard.right - (8.0f * this.dp), (44.0f * this.dp) + this.galCard.top);
            btn(U_GAL_TRAVEL, 2, U_GALAXY, this.gSel == this.currentSystem ? "Return here" : "Travel here", true, (14.0f * this.dp) + this.galCard.left, this.galCard.bottom - (54.0f * this.dp), this.galCard.right - (14.0f * this.dp), this.galCard.bottom - (12.0f * this.dp));
            return;
        }
        float f6 = 140.0f * this.dp;
        float fMin2 = Math.min(width - (2.0f * f), 560.0f * this.dp);
        this.galCard.set((width - fMin2) / 2.0f, (height - f) - f6, (fMin2 + width) / 2.0f, height - f);
        btn(0, 4, 0, null, false, this.galCard.left, this.galCard.top, this.galCard.right, this.galCard.bottom);
        float f7 = 6.0f * this.dp;
        float f8 = this.galCard.left + (10.0f * this.dp);
        float f9 = this.galCard.right - (10.0f * this.dp);
        btn(U_GEN_OPEN, 2, U_GEN_SHAPE_NEXT, "Create a new galaxy", false, f8, (10.0f * this.dp) + this.galCard.top, f9, (50.0f * this.dp) + this.galCard.top);
        float length = ((f9 - f8) - ((PRESETS.length - 1) * f7)) / PRESETS.length;
        float f10 = (84.0f * this.dp) + this.galCard.top;
        String[] strArr = {"Solar Sys.", "Binary", "Disk", "Lone Star", "Unique"};
        int i = 0;
        while (i < PRESETS.length) {
            btn(i + U_PRESET, 2, 16, length > 110.0f * this.dp ? PRESETS[i] : strArr[i], this.currentSystem == null && this.preset == i, f8 + (i * (length + f7)), f10 + (4.0f * this.dp), (i * (length + f7)) + f8 + length, this.galCard.bottom - (12.0f * this.dp));
            i++;
        }
    }

    void onGalaxyUi(int i) {
        if (i >= 2000 && this.civ != null) {
            civView.onUi(i);
            return;
        }
        if (this.civ != null && i == U_GAL_TRAVEL && this.gSel != null && !civView.canView(this.gSel)) {
            toast("Out of sensor range. Expand your colonies or research better sensors");
            return;
        }
        if (i >= U_PRESET && i < 2000) {
            this.preset = i - 400;
            if (this.preset == 4) this.uniquePreset = this.rnd.nextInt(Notables.count()); // a different unique system each press
            loadPreset(this.preset);
            this.galaxyOpen = false;
            if (this.preset != 4) toast(PRESETS[this.preset]);
        }
        switch (i) {
            case U_GAL_BACK /* 25 */:
                this.galaxyOpen = false;
                break;
            case U_GAL_LIFE /* 26 */:
                this.lifeOnly = this.lifeOnly ? false : true;
                if (this.lifeOnly && this.gSel != null && !(this.gSel.habitable && charted(this.gSel))) {
                    this.gSel = null;
                    break;
                }
                break;
            case U_GAL_RANDOM /* 27 */:
                Galaxy.StarSys starSysRandomHabitable = this.galaxy.randomHabitable(this.rnd, this.gSel);
                if (fogOn()) {
                    ArrayList<Galaxy.StarSys> kn = new ArrayList<>();
                    for (Galaxy.StarSys q : this.galaxy.systems) if (q.habitable && q != this.gSel && charted(q)) kn.add(q);
                    starSysRandomHabitable = kn.isEmpty() ? null : kn.get(this.rnd.nextInt(kn.size()));
                    if (starSysRandomHabitable == null) toast("No living worlds charted yet. Sensors and telescopes chart the stars around you");
                }
                if (starSysRandomHabitable != null) {
                    this.gSel = starSysRandomHabitable;
                    updGalRot();
                    this.gcx = rX(starSysRandomHabitable.x, starSysRandomHabitable.y);
                    this.gcy = rY(starSysRandomHabitable.x, starSysRandomHabitable.y);
                    this.gzoom = Math.max(this.gzoom, ((0.46f * Math.min(getWidth(), getHeight())) / (1000.0d * this.galaxy.scale)) * 3.0f);
                }
                break;
            case U_GAL_TRAVEL /* 28 */:
                if (this.gSel != null) {
                    Galaxy.StarSys starSys = this.gSel;
                    this.galaxyOpen = false;
                    if (starSys != this.currentSystem) {
                        storeCurrentSystem();
                        enterSystem(starSys);
                    }
                    saveGame();
                }
                break;
            case U_GAL_CLOSE /* 29 */:
                this.gSel = null;
                break;
            case U_GEN_OPEN /* 30 */:
                this.galaxyOpen = false;
                openCreate();
                break;
        }
    }

    /* JADX WARN: Can't fix incorrect switch cases order, some code will duplicate */
    boolean galaxyTouch(MotionEvent motionEvent) {
        Btn btnHitUi;
        updGalRot();
        this.scaleDetector.onTouchEvent(motionEvent);
        float x = motionEvent.getX();
        float y = motionEvent.getY();
        switch (motionEvent.getActionMasked()) {
            case 0:
                this.scaling = false;
                this.moved = false;
                this.lastX = x;
                this.downX = x;
                this.lastY = y;
                this.downY = y;
                Btn btnHitUi2 = hitUi(x, y);
                this.activeButton = btnHitUi2 != null ? btnHitUi2.id : -1;
                return true;
            case 1:
                if (this.activeButton != -1) {
                    if (this.activeButton >= 0 && this.activeButton != 0 && (btnHitUi = hitUi(x, y)) != null && btnHitUi.id == this.activeButton) {
                        onGalaxyUi(btnHitUi.id);
                    }
                    this.activeButton = -1;
                } else {
                    if (!this.moved && !this.scaling) {
                        this.gSel = starAt(x, y);
                    }
                    this.scaling = false;
                }
                return true;
            case 2:
                if (this.civ != null && civView.hub.open && !this.scaling && motionEvent.getPointerCount() == 1 && civView.hub.content.contains(this.downX, this.downY)) {
                    if (Math.hypot(x - this.downX, y - this.downY) > 10.0f * this.dp) this.moved = true;
                    if (this.moved) {
                        this.activeButton = -1;
                        civView.hub.drag(this.downX, this.downY, y - this.lastY);
                    }
                    this.lastX = x;
                    this.lastY = y;
                    return true;
                }
                if (this.activeButton != -1 || this.scaling || motionEvent.getPointerCount() > 1) {
                    this.lastX = x;
                    this.lastY = y;
                } else {
                    if (Math.hypot(x - this.downX, y - this.downY) > 10.0f * this.dp) {
                        this.moved = true;
                    }
                    if (this.moved) {
                        this.gcx -= ((double) (x - this.lastX)) / this.gzoom;
                        this.gcy -= ((double) (y - this.lastY)) / this.gzoom;
                        double ext = Math.max(1200.0d, this.galaxy.extent() + 150); // uncovered pockets can lie past the rim
                        this.gcx = clamp(this.gcx, -ext, ext);
                        this.gcy = clamp(this.gcy, -ext, ext);
                    }
                    this.lastX = x;
                    this.lastY = y;
                }
                return true;
            case 3:
                this.activeButton = -1;
                this.scaling = false;
                return true;
            case Body.P_ICE /* 4 */:
            default:
                return true;
            case Body.P_LAVA /* 5 */:
                this.activeButton = -1;
                return true;
        }
    }

    /** the star a tap there picks on the galaxy map, or null */
    Galaxy.StarSys starAt(float x, float y) {
        Galaxy.StarSys best = null;
        float bd = 26.0f * this.dp;
        for (Galaxy.StarSys s : this.galaxy.systems) {
            if (s.merged || (s.hz >= 0 && this.civ != null) || (this.lifeOnly && !(s.habitable && charted(s)))) continue; // hazard stars: picked from the Galaxy Hub's list
            float d = (float) Math.hypot(sX(s) - x, sY(s) - y);
            if (d < bd) {
                bd = d;
                best = s;
            }
        }
        return best;
    }

    void updateRoute() {
        Galaxy.StarSys starSys = (this.currentSystem == null || this.currentSystem.owner != this.galaxy) ? null : this.currentSystem;
        if (starSys != this.routeFrom || this.gSel != this.routeTo || this.galaxy != this.routeGalaxy) {
            this.routeFrom = starSys;
            this.routeTo = this.gSel;
            this.routeGalaxy = this.galaxy;
            this.route = (starSys == null || this.gSel == null || this.gSel == starSys) ? new int[0] : this.galaxy.route(starSys.index, this.gSel.index);
        }
    }

    /** a black hole on the galaxy map: the glowing disk, the part behind the hole bent up over its shadow, a thin photon
     *  ring, the shadow, then the near side of the disk, brighter on the side turning toward us */
    void drawHole(Canvas canvas, float f, float f2, float f3, boolean z) {
        int hot = z ? 0xFFF2D6 : 0xDDEBFF, warm = z ? 0xFFA040 : 0x7FA8FF, deep = z ? 0xB0401A : 0x3A4FB0;
        float R = f3;
        Paint p = this.paint;
        p.setStyle(Paint.Style.FILL);
        p.setShader(new RadialGradient(f, f2, R * 3.4f, new int[]{0x70000000 | warm, 0x26000000 | warm, 0x0A000000 | deep, 0}, new float[]{0f, 0.3f, 0.6f, 1f}, Shader.TileMode.CLAMP));
        canvas.drawCircle(f, f2, R * 3.4f, p);
        p.setShader(null);
        float rx = 2.0f * R, ry = 0.36f * R, dw = Math.max(1.4f * this.dp, 0.2f * R);
        this.holeOval.set(f - rx, f2 - ry, f + rx, f2 + ry);
        LinearGradient doppler = new LinearGradient(f - rx, f2, f + rx, f2, new int[]{0xFF000000 | hot, 0xFF000000 | warm, 0xB0000000 | deep}, new float[]{0.1f, 0.5f, 1f}, Shader.TileMode.CLAMP);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeCap(Paint.Cap.ROUND);
        // the far side of the disk
        p.setStrokeWidth(dw * 0.8f);
        p.setShader(doppler);
        p.setAlpha(170);
        canvas.drawArc(this.holeOval, 180f, 180f, false, p);
        // lensed light: the far disk seen again, arching over the top of the shadow (and a faint one under it)
        if (R > 2.5f * this.dp) {
            float lr = 0.93f * R, lw = Math.max(1f, 0.2f * R);
            p.setStrokeCap(Paint.Cap.BUTT);
            p.setStrokeWidth(lw);
            p.setShader(new LinearGradient(f, f2 - lr - lw, f, f2 + lr + lw, new int[]{0xF0000000 | hot, 0xA0000000 | warm, 0x30000000 | warm, 0x50000000 | warm}, new float[]{0f, 0.35f, 0.62f, 1f}, Shader.TileMode.CLAMP));
            p.setAlpha(255);
            canvas.drawCircle(f, f2, lr, p);
            p.setStrokeCap(Paint.Cap.ROUND);
        }
        // shadow, edged by the photon ring
        p.setShader(null);
        p.setStyle(Paint.Style.FILL);
        p.setColor(0xFF000000);
        canvas.drawCircle(f, f2, 0.78f * R, p);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(Math.max(0.8f, 0.06f * R));
        p.setColor(0xD0000000 | hot);
        canvas.drawCircle(f, f2, 0.8f * R, p);
        // the near side of the disk, in front of the shadow
        p.setStrokeWidth(dw);
        p.setShader(doppler);
        p.setAlpha(255);
        canvas.drawArc(this.holeOval, 0f, 180f, false, p);
        p.setStrokeWidth(Math.max(0.8f, dw * 0.28f));
        p.setShader(null);
        p.setColor(0x90000000 | hot);
        canvas.drawArc(this.holeOval, 15f, 150f, false, p);
        p.setStrokeCap(Paint.Cap.BUTT);
        if (z) { // a hot spot riding the disk
            double d = this.frame * 0.035d;
            float sx = f + (float) Math.cos(d) * rx, sy = f2 + (float) Math.sin(d) * ry;
            if (Math.sin(d) > 0 || Math.abs(sx - f) > 0.8f * R) {
                p.setStyle(Paint.Style.FILL);
                float hr = Math.max(1.2f * this.dp, 0.22f * R);
                p.setShader(new RadialGradient(sx, sy, hr * 2, new int[]{0xFF000000 | hot, 0x60000000 | warm, 0}, null, Shader.TileMode.CLAMP));
                canvas.drawCircle(sx, sy, hr * 2, p);
                p.setShader(null);
            }
        }
        p.setStyle(Paint.Style.FILL);
        p.setAlpha(255);
    }

    static int kindColor(Galaxy.StarSys starSys) {
        return starSys.color | (-16777216);
    }

    // ---- hyperlanes on the galaxy map ----
    /** which galaxy (and lane count) the lane stats below were worked out for */
    private Galaxy laneStatsOf;
    private int laneStatsN = -1;
    /** the median lane length, galaxy units: the local star spacing along an arm */
    private float laneMed;
    /** a lane well over the usual length: a bridge between arms, or into the core (the choke points) */
    private boolean[] laneBridge = new boolean[0];

    private void laneStats() {
        Galaxy g = this.galaxy;
        if (g == laneStatsOf && g.laneCount == laneStatsN) return;
        laneStatsOf = g;
        laneStatsN = g.laneCount;
        int n = g.laneCount;
        float[] len = new float[n];
        for (int i = 0; i < n; i++) {
            Galaxy.StarSys a = g.systems.get(g.laneA[i]), b = g.systems.get(g.laneB[i]);
            len[i] = (float) Math.hypot(a.x - b.x, a.y - b.y);
        }
        float[] sorted = len.clone();
        java.util.Arrays.sort(sorted);
        laneMed = n == 0 ? 1 : Math.max(1e-3f, sorted[n / 2]);
        laneBridge = new boolean[n];
        for (int i = 0; i < n; i++) laneBridge[i] = len[i] > 2.2f * laneMed;
    }

    /** how big a star's halo may be drawn: under 40% of the usual gap between stars, so neighbours' halos never merge over their lane */
    float galHaloCap() {
        laneStats();
        return (float) Math.max(2.0f * this.dp, 0.4 * laneMed * this.gzoom);
    }

    /** the soft halo round each star (the old halo, capped by the star spacing) */
    void drawStarHalos(Canvas canvas, float width, float height, float cap) {
        this.paint.setStyle(Paint.Style.FILL);
        for (Galaxy.StarSys st : this.galaxy.systems) {
            if (st.merged || st.hz >= 0 || st.kind >= 7) continue;
            float x = sX(st), y = sY(st);
            if (x < -30 || y < -30 || x > width + 30 || y > height + 30) continue;
            boolean known = charted(st);
            if (this.lifeOnly && !(known && st.habitable)) continue;
            float core = (st.kind == 3 ? 3.6f : st.kind == 0 ? 2.2f : 2.8f) * this.dp;
            this.paint.setColor((kindColor(st) & 0xFFFFFF) | (known ? 0x40000000 : 0x18000000));
            canvas.drawCircle(x, y, Math.min(2.6f * core, Math.max(1.3f * core, cap)), this.paint);
        }
    }

    /**
     * the hyperlanes, over the halos: a clear line between each pair of linked stars, a dark edge under it so it reads
     * over a bright arm. Bridge lanes (between arms, into the core: the choke points) are drawn brighter and wider.
     */
    /** scratch for drawLanes: the visible lanes' ends, ordinary lanes and bridges */
    private float[] laneOrd = new float[0], laneBr = new float[0];

    void drawLanes(Canvas canvas, float width, float height) {
        laneStats();
        Galaxy g = this.galaxy;
        int nOrd = 0, nBr = 0;
        if (laneOrd.length < g.laneCount * 4) {
            laneOrd = new float[g.laneCount * 4];
            laneBr = new float[g.laneCount * 4];
        }
        for (int i = 0; i < g.laneCount; i++) {
            Galaxy.StarSys a = g.systems.get(g.laneA[i]), b = g.systems.get(g.laneB[i]);
            float x1 = sX(a), y1 = sY(a), x2 = sX(b), y2 = sY(b);
            if (Math.max(x1, x2) < 0 || Math.min(x1, x2) > width || Math.max(y1, y2) < 0 || Math.min(y1, y2) > height) continue;
            boolean br = i < laneBridge.length && laneBridge[i];
            float[] to = br ? laneBr : laneOrd;
            int k = br ? nBr : nOrd;
            to[k] = x1;
            to[k + 1] = y1;
            to[k + 2] = x2;
            to[k + 3] = y2;
            if (br) nBr += 4;
            else nOrd += 4;
        }
        // straight ends, not round ones: the graphics card draws those itself, and the stars cover the ends
        float w = (float) Math.max(1.0f * this.dp, Math.min(2.0f * this.dp, this.gzoom * 1.5d));
        this.paint.setStyle(Paint.Style.STROKE);
        this.paint.setStrokeCap(Paint.Cap.BUTT);
        this.paint.setColor(this.lifeOnly ? 0x30020408 : 0x90020408); // a dark edge under every lane
        this.paint.setStrokeWidth(w + 2 * this.dp);
        canvas.drawLines(laneOrd, 0, nOrd, this.paint);
        this.paint.setStrokeWidth(1.5f * w + 2 * this.dp);
        canvas.drawLines(laneBr, 0, nBr, this.paint);
        this.paint.setColor(this.lifeOnly ? 0x308FB8FF : 0x808FB8FF);
        this.paint.setStrokeWidth(w);
        canvas.drawLines(laneOrd, 0, nOrd, this.paint);
        this.paint.setColor(this.lifeOnly ? 0x40B8E0FF : 0xC0B8E0FF); // bridges on top, brighter and wider
        this.paint.setStrokeWidth(1.5f * w);
        canvas.drawLines(laneBr, 0, nBr, this.paint);
        this.paint.setStyle(Paint.Style.FILL);
    }

    void drawGalaxy(Canvas canvas) {
        float f;
        float f2;
        int i;
        updGalRot();
        float width = getWidth();
        float height = getHeight();
        canvas.drawColor(-16645366);
        drawBackground(canvas, -16645366);
        float fGsx = gsx(0.0d);
        float fGsy = gsy(0.0d);
        float f3 = (float) (1000.0d * this.galaxy.scale * this.gzoom);
        this.paint.setStyle(Paint.Style.FILL);
        // the disc's glow and its bright core: gradients made once at unit size and moved into place, not made anew each frame,
        // and drawn only where they meet the screen
        if (this.discGlow == null) {
            this.discGlow = new RadialGradient(0.0f, 0.0f, 1.0f, new int[]{1077561984, 405418080, 0}, new float[]{0.0f, 0.6f, 1.0f}, Shader.TileMode.CLAMP);
            this.discCore = new RadialGradient(0.0f, 0.0f, 1.0f, new int[]{-1056968496, 1358938240, 0}, new float[]{0.0f, 0.35f, 1.0f}, Shader.TileMode.CLAMP);
        }
        discLayer(canvas, this.discGlow, fGsx, fGsy, 1.15f * f3, width, height);
        discLayer(canvas, this.discCore, fGsx, fGsy, 0.32f * f3, width, height);
        float[] fArr = this.galaxy.dust;
        float fMax = (float) Math.max(0.7d, Math.min(2.5d, this.gzoom * 1.5d));
        for (int i2 = 0; i2 < fArr.length; i2 += 4) {
            float fGsx2 = gsx(rX(fArr[i2], fArr[i2 + 1]));
            float fGsy2 = gsy(rY(fArr[i2], fArr[i2 + 1]));
            if (fGsx2 >= -4.0f && fGsy2 >= -4.0f && fGsx2 <= 4.0f + width && fGsy2 <= 4.0f + height) {
                this.paint.setColor(Float.floatToRawIntBits(fArr[i2 + 3]) | 1476395008);
                canvas.drawCircle(fGsx2, fGsy2, fArr[i2 + 2] * fMax * this.dp * 0.8f, this.paint);
            }
        }
        if (this.civ != null) {
            civView.drawNebulaeGalaxy(canvas);
        }
        updateRoute();
        // Development: halos underneath, hyperlanes and bright bridges above.
        float haloCap = galHaloCap();
        drawStarHalos(canvas,width,height,haloCap);
        drawLanes(canvas,width,height);
        drawWormholes(canvas, width, height);
        this.paint.setStyle(Paint.Style.FILL);
        if (this.route.length > 1) {
            this.routePaint.setStyle(Paint.Style.STROKE);
            this.routePaint.setStrokeCap(Paint.Cap.ROUND);
            this.routePaint.setStrokeWidth(2.5f * this.dp);
            this.routePaint.setColor(1079686399);
            int i5 = 0;
            while (true) {
                int i6 = i5;
                if (i6 + 1 >= this.route.length) {
                    break;
                }
                Galaxy.StarSys starSys3 = this.galaxy.systems.get(this.route[i6]);
                Galaxy.StarSys starSys4 = this.galaxy.systems.get(this.route[i6 + 1]);
                if (!this.galaxy.wormHop(starSys3.index, starSys4.index)) canvas.drawLine(sX(starSys3), sY(starSys3), sX(starSys4), sY(starSys4), this.routePaint);
                i5 = i6 + 1;
            }
            this.routePaint.setStrokeWidth(2.0f * this.dp);
            this.routePaint.setColor(SolarSimTheme.SOLAR);
            this.routePaint.setPathEffect(new DashPathEffect(new float[]{8.0f * this.dp, 6.0f * this.dp}, (-this.frame) * 0.6f * this.dp));
            int i7 = 0;
            while (true) {
                int i8 = i7;
                if (i8 + 1 >= this.route.length) {
                    break;
                }
                Galaxy.StarSys starSys5 = this.galaxy.systems.get(this.route[i8]);
                Galaxy.StarSys starSys6 = this.galaxy.systems.get(this.route[i8 + 1]);
                if (!this.galaxy.wormHop(starSys5.index, starSys6.index)) canvas.drawLine(sX(starSys5), sY(starSys5), sX(starSys6), sY(starSys6), this.routePaint);
                i7 = i8 + 1;
            }
            this.routePaint.setPathEffect(null);
        }
        boolean z = this.gzoom * 22.0d > ((double) (40.0f * this.dp));
        float fSin = 0.5f + (0.5f * ((float) Math.sin(((double) this.frame) * 0.08d)));
        Hazard.drawMap(this, canvas, width, height);
        this.text.setTextAlign(Paint.Align.CENTER);
        this.text.setTextSize(10.0f * this.dp);
        for (Galaxy.StarSys starSys7 : this.galaxy.systems) {
            if (!starSys7.merged && starSys7.hz < 0) {
                float fSX3 = sX(starSys7);
                float fSY3 = sY(starSys7);
                if (starSys7.x != starSys7.hx || starSys7.y != starSys7.hy) {
                    this.routePaint.setStrokeWidth(1.2f * this.dp);
                    this.routePaint.setColor(-2130726832);
                    this.routePaint.setPathEffect(new DashPathEffect(new float[]{4.0f * this.dp, 4.0f * this.dp}, 0.0f));
                    canvas.drawLine(gsx(rX(starSys7.hx, starSys7.hy)), gsy(rY(starSys7.hx, starSys7.hy)), fSX3, fSY3, this.routePaint);
                    this.routePaint.setPathEffect(null);
                }
                if (fSX3 >= -30.0f && fSY3 >= -30.0f && fSX3 <= 30.0f + width && fSY3 <= 30.0f + height) {
                    boolean known7 = charted(starSys7);
                    boolean z2 = this.lifeOnly && !(known7 && starSys7.habitable);
                    int iKindColor = kindColor(starSys7);
                    if (starSys7.kind == 3) {
                        f2 = 3.6f;
                    } else {
                        f2 = starSys7.kind == 0 ? 2.2f : 2.8f;
                    }
                    float fClamp = f2 * this.dp;
                    if (starSys7.kind >= 7) {
                        boolean z3 = starSys7.kind == 8;
                        fClamp = (z3 ? (float) clamp(this.gzoom * 9.0d, 7.0d, 16.0d) : 3.4f) * this.dp;
                        if (z2) {
                            this.paint.setColor(1353740543);
                            canvas.drawCircle(fSX3, fSY3, 0.6f * fClamp, this.paint);
                        } else {
                            drawHole(canvas, fSX3, fSY3, fClamp, z3);
                        }
                    }
                    this.paint.setColor(z2 ? (16777215 & iKindColor) | 1342177280 : known7 ? iKindColor : (16777215 & iKindColor) | 0x73000000); // uncharted: a faint point of light
                    canvas.drawCircle(fSX3, fSY3, fClamp, this.paint);
                    if (starSys7.kind == 4 && !z2) {
                        canvas.drawCircle((1.6f * fClamp) + fSX3, fSY3 - (0.6f * fClamp), 0.7f * fClamp, this.paint);
                    }
                    if (starSys7.habitable && known7) {
                        this.paint.setStyle(Paint.Style.STROKE);
                        // life: a thin, gently breathing ring (bold only when you filter for life)
                        this.paint.setStrokeWidth((this.lifeOnly ? 1.4f : 0.9f) * this.dp);
                        this.paint.setColor((((int) (this.lifeOnly ? 230.0f : 70.0f + (50.0f * fSin))) << U_GALAXY) | 8191920);
                        canvas.drawCircle(fSX3, fSY3, (3.0f * this.dp) + fClamp, this.paint);
                        this.paint.setStyle(Paint.Style.FILL);
                    }
                    if (starSys7.visited) {
                        this.paint.setColor(-855638017);
                        canvas.drawCircle(fSX3 + fClamp + (3.0f * this.dp), fSY3 + fClamp + (3.0f * this.dp), 1.6f * this.dp, this.paint);
                    }
                    if (starSys7.saved != null && !z2) {
                        this.paint.setColor(-20400);
                        float f4 = (fSX3 - fClamp) - (4.0f * this.dp);
                        float f5 = (fSY3 - fClamp) - (4.0f * this.dp);
                        float f6 = 2.4f * this.dp;
                        this.tmpPath.reset();
                        this.tmpPath.moveTo(f4, f5 - f6);
                        this.tmpPath.lineTo(f4 + f6, f5);
                        this.tmpPath.lineTo(f4, f5 + f6);
                        this.tmpPath.lineTo(f4 - f6, f5);
                        this.tmpPath.close();
                        canvas.drawPath(this.tmpPath, this.paint);
                    }
                    if (z || (starSys7.kind == 8 && this.gzoom * 22.0d > 18.0f * this.dp)) {
                        if (!z2) {
                            Paint paint = this.text;
                            if (starSys7.kind >= 7) {
                                i = -858214145;
                            } else {
                                i = !known7 ? 0x66FFFFFF : starSys7.habitable ? -862126136 : -1711276033;
                            }
                            paint.setColor(i);
                            canvas.drawText(starSys7.name, fSX3, fSY3 + fClamp + (15.0f * this.dp), this.text);
                        }
                    }
                }
            }
        }
        for (Rogue rogue : this.rogues) {
            float fGsx3 = gsx(rX(rogue.gx, rogue.gy));
            float fGsy3 = gsy(rY(rogue.gx, rogue.gy));
            if (fGsx3 >= -30.0f && fGsy3 >= -30.0f && fGsx3 <= 30.0f + width && fGsy3 <= 30.0f + height) {
                double dRX = rX(rogue.gvx, rogue.gvy);
                double dRY = rY(rogue.gvx, rogue.gvy);
                double dHypot = Math.hypot(dRX, dRY);
                if (rogue.star) {
                    f = 2.8f;
                } else {
                    f = rogue.minor ? 1.3f : 2.0f;
                }
                float f7 = f * this.dp;
                if (dHypot > 1.0E-9d) {
                    this.routePaint.setStrokeWidth(0.8f * f7);
                    this.routePaint.setColor((rogue.color & 16777215) | 1610612736);
                    canvas.drawLine(fGsx3, fGsy3, fGsx3 - ((((float) (dRX / dHypot)) * 14.0f) * this.dp), fGsy3 - ((((float) (dRY / dHypot)) * 14.0f) * this.dp), this.routePaint);
                }
                this.paint.setStyle(Paint.Style.FILL);
                this.paint.setColor((rogue.color & 16777215) | 1342177280);
                canvas.drawCircle(fGsx3, fGsy3, 2.4f * f7, this.paint);
                this.paint.setColor(rogue.hole ? -16777216 : rogue.color | (-16777216));
                canvas.drawCircle(fGsx3, fGsy3, f7, this.paint);
                if (z && !rogue.minor) {
                    this.text.setColor(-855648096);
                    canvas.drawText(rogue.name, fGsx3, (fGsy3 - f7) - (6.0f * this.dp), this.text);
                }
            }
        }
        if (this.currentSystem != null && this.currentSystem.owner == this.galaxy) {
            float fSX4 = sX(this.currentSystem);
            float fSY4 = sY(this.currentSystem);
            this.paint.setStyle(Paint.Style.STROKE);
            this.paint.setStrokeWidth(2.0f * this.dp);
            this.paint.setColor(SolarSimTheme.SOLAR);
            this.tmpRect.set(fSX4 - (12.0f * this.dp), fSY4 - (12.0f * this.dp), (12.0f * this.dp) + fSX4, (12.0f * this.dp) + fSY4);
            int i9 = 0;
            while (true) {
                int i10 = i9;
                if (i10 >= 3) {
                    break;
                }
                canvas.drawArc(this.tmpRect, (i10 * 120) + ((-this.frame) * 2.0f), 60.0f, false, this.paint);
                i9 = i10 + 1;
            }
            this.paint.setStyle(Paint.Style.FILL);
        }
        if (this.gSel != null) {
            float fSX5 = sX(this.gSel);
            float fSY5 = sY(this.gSel);
            this.paint.setStyle(Paint.Style.STROKE);
            this.paint.setStrokeWidth(1.5f * this.dp);
            this.paint.setColor(-285212673);
            float f8 = (16.0f * this.dp) + (3.0f * fSin * this.dp);
            canvas.drawCircle(fSX5, fSY5, f8, this.paint);
            canvas.drawLine((fSX5 - f8) - (8.0f * this.dp), fSY5, (4.0f * this.dp) + (fSX5 - f8), fSY5, this.paint);
            canvas.drawLine((fSX5 + f8) - (4.0f * this.dp), fSY5, (8.0f * this.dp) + fSX5 + f8, fSY5, this.paint);
            canvas.drawLine(fSX5, (fSY5 - f8) - (8.0f * this.dp), fSX5, (fSY5 - f8) + (4.0f * this.dp), this.paint);
            canvas.drawLine(fSX5, (fSY5 + f8) - (4.0f * this.dp), fSX5, fSY5 + f8 + (8.0f * this.dp), this.paint);
            this.paint.setStyle(Paint.Style.FILL);
        }
        if (this.vignette != null) drawVignette(canvas, width, height);
        if (this.civ != null) {
            civView.drawGalGlows(canvas);
            civView.hub.drawMap(canvas);
            civView.drawGalaxyCivInfo(canvas);
        }
        drawYouAreHere(canvas);
        buildGalaxyUi();
        if (this.topGradH != this.topBarH) {
            this.topGradH = this.topBarH;
            this.topGrad = new LinearGradient(0.0f, 0.0f, 0.0f, this.topBarH * 1.5f, -435812076, 395540, Shader.TileMode.CLAMP);
        }
        this.paint.setShader(this.topGrad);
        canvas.drawRect(0.0f, 0.0f, width, this.topBarH * 1.5f, this.paint);
        this.paint.setShader(null);
        float f9 = 58.0f * this.dp;
        float f10 = ((width - f9) - ((this.civ != null ? 168.0f : 112.0f) * this.dp)) - (12.0f * this.dp); // with a civilization: three buttons
        this.text.setTextAlign(Paint.Align.LEFT);
        this.text.setFakeBoldText(true);
        String str = Galaxy.TYPE_NAMES[this.galaxy.type] + " galaxy";
        fitText(str, f10, 18.0f * this.dp);
        str = ellipsize(str, f10);
        this.text.setColor(-1);
        canvas.drawText(str, f9, 25.0f * this.dp, this.text);
        this.text.setFakeBoldText(false);
        String str2 = this.galaxy.systems.size() + " stars  ·  " + this.galaxy.habitableCount + " with life  ·  " + this.galaxy.laneCount + " hyperlanes";
        if (fogOn()) {
            int ch = 0, lf = 0;
            for (Galaxy.StarSys q : this.galaxy.systems) {
                if (q.merged || !charted(q)) continue;
                ch++;
                if (q.habitable) lf++;
            }
            str2 = this.galaxy.systems.size() + " stars  ·  " + ch + " charted  ·  " + lf + (this.civ != null ? " life" : " with life found");
        }
        fitText(str2, f10, 11.5f * this.dp);
        if (this.text.measureText(str2) > f10) { // still too wide at the smallest size: tighter spacing, then "…" before the buttons
            str2 = str2.replace("  ·  ", " · ");
            str2 = ellipsize(str2, f10);
        }
        this.text.setColor(-6488120);
        canvas.drawText(str2, f9, 43.0f * this.dp, this.text);
        panel(canvas, this.galCard, 18.0f * this.dp, -301264862);
        this.text.setTextAlign(Paint.Align.LEFT);
        if (this.civ != null) {
            if (this.gSel != null) {
                drawSystemCard(canvas, this.gSel);
            }
            civView.drawGalaxyCard(canvas);
        } else if (this.gSel != null) {
            drawSystemCard(canvas, this.gSel);
        } else {
            this.text.setTextSize(10.0f * this.dp);
            this.text.setColor(-2130706433);
            canvas.drawText("TAP A STAR TO SEE ITS PLANETS  ·  OR PLAY A CLASSIC SCENE", this.galCard.left + (14.0f * this.dp), this.galCard.top + (72.0f * this.dp), this.text);
        }
        int i11 = 0;
        while (true) {
            int i12 = i11;
            if (i12 >= this.uiN) {
                if (this.civ != null && civView.picker.open()) civView.picker.draw(canvas, getWidth(), getHeight()); // the satellite picker
                if (civActive() && !civView.picker.open() && !uiHidden && !socialMenu
                        && !(civView.hub.open && civView.hub.rect.left < 72.0f * this.dp)) civView.hub.drawChat(canvas);
                else if (this.civ != null) civView.hub.hideChat();
                drawToasts(canvas);
                return;
            } else {
                if (this.civ == null || i12 < civView.hub.btnFrom) civView.drawButton(canvas, this.ui.get(i12)); // the hub drew its own, clipped
                i11 = i12 + 1;
            }
        }
    }

    void drawSystemCard(Canvas canvas, Galaxy.StarSys starSys) {
        String str;
        Galaxy.Planet planet;
        String str2;
        String str3;
        float f = this.galCard.left + (16.0f * this.dp);
        float f2 = this.galCard.top + this.galCardHead + (28.0f * this.dp);
        float fWidth = this.galCard.width() - (70.0f * this.dp);
        this.paint.setColor(kindColor(starSys));
        canvas.drawCircle((6.0f * this.dp) + f, f2 - (6.0f * this.dp), 6.0f * this.dp, this.paint);
        this.text.setTextAlign(Paint.Align.LEFT);
        this.text.setFakeBoldText(true);
        fitText(starSys.name, fWidth - (20.0f * this.dp), 17.0f * this.dp);
        this.text.setColor(-1);
        canvas.drawText(starSys.name, (20.0f * this.dp) + f, f2, this.text);
        this.text.setFakeBoldText(false);
        boolean z = (starSys.saved == null || starSys.liveKind == null) ? false : true;
        boolean known = charted(starSys);
        if (starSys.hz >= 0) {
            str = "⚠ " + Hazard.NAMES[starSys.hz] + (starSys.mag >= 0 ? ": " + Magnetars.TEXT[starSys.mag][0] : "") + "  ·  danger " + Hazard.dangerText(Hazard.DANGER[starSys.hz]) + (known ? "  ·  " + starSys.planets.size() + " worlds to mine" : "  ·  uncharted");
        } else if (!known && starSys.kind != 8) {
            str = Galaxy.KIND_NAMES[starSys.kind] + "  ·  uncharted";
        } else if (z) {
            str = starSys.liveKind + "  ·  " + starSys.livePlanets.size() + " planets  ·  " + starSys.liveMoons + " moons  ·  changed by you";
        } else if (starSys.kind == 8) {
            str = "Supermassive black hole  ·  " + starSys.sStars.size() + " stars in orbit";
        } else {
            str = (starSys.special >= 0 ? "★ " + Galaxy.SPECIAL_NAMES[starSys.special] + "  ·  " : "") + Galaxy.kindLabel(starSys) + "  ·  " + starSys.planets.size() + " planets  ·  " + starSys.moonCount() + " moons" + (Galaxy.beltRich(starSys) > 0 ? "  ·  asteroid belt" : "") + (starSys.visited ? "  ·  visited" : "");
        }
        if (starSys.x != starSys.hx || starSys.y != starSys.hy) {
            str = str + "  ·  drifting";
        }
        if (!starSys.arrivals.isEmpty()) {
            str = str + "  ·  " + starSys.arrivals.size() + (starSys.arrivals.size() == 1 ? " visitor" : " visitors") + " waiting";
        }
        fitText(str, this.galCard.width() - (32.0f * this.dp), 11.5f * this.dp);
        this.text.setColor(-1275068417);
        canvas.drawText(str, f, (20.0f * this.dp) + f2, this.text);
        Galaxy.Planet planetBioWorld = z ? null : starSys.bioWorld();
        planet = planetBioWorld;
        if (z && starSys.liveLife) {
            for (Galaxy.Planet next : starSys.livePlanets) {
                if (next.living()) { planet = next; break; }
            }
        }
        if (planet != null) {
            str2 = "Life detected on " + planet.name;
        } else {
            str2 = (!z || starSys.bioWorld() == null) ? "No life detected" : "Life wiped out";
        }
        if (starSys.special >= 0 && planet == null) {
            str2 = Galaxy.SPECIAL_DESC[starSys.special];
        }
        if (!known) {
            planet = null;
            str2 = "Details unknown: bring it into sensor or telescope range, or visit";
        }
        if (starSys.hz >= 0) {
            planet = null;
            str2 = starSys.mag >= 0 ? Magnetars.TEXT[starSys.mag][1] : Hazard.DESCS[starSys.hz];
        }
        if (planet != null) {
            this.icons.draw(canvas, U_GEN_SHAPE_PREV, f + (6.0f * this.dp), f2 + (36.0f * this.dp), this.dp * 6.0f, -8585296);
        }
        str2 = fitLine(str2, this.galCard.width() - (50.0f * this.dp), 12.0f * this.dp);
        this.text.setColor(planet != null ? -6488120 : -2130706433);
        canvas.drawText(str2, (planet != null ? 18.0f * this.dp : 0.0f) + f, (40.0f * this.dp) + f2, this.text);
        if (this.currentSystem == null || this.currentSystem.owner != this.galaxy) {
            str3 = "Travel anywhere to start exploring the lanes";
        } else if (starSys == this.currentSystem) {
            str3 = "You are here";
        } else if (this.route.length > 1) {
            str3 = (this.route.length - 1) + " jump" + (this.route.length > 2 ? "s" : "") + " from " + this.currentSystem.name + (this.galaxy.viaWorm(this.route) ? " via wormhole" : "");
            if (civActive()) str3 = str3 + civView.routeNote(this.currentSystem.index, starSys.index, this.route);
        } else {
            str3 = "No hyperlane route";
        }
        if (starSys.hz >= 0) {
            str3 = starSys.hz == Hazard.MAGNETAR ? (starSys.mag >= 0 ? "Prize: " + Magnetars.TEXT[starSys.mag][2] + "  ·  " : "")
                    + (civActive() && this.civ.tech[Civ.T_FARADAY] ? "Faraday rigs can reach it; nothing flies through its field" : "Dead zone: no craft survives its field without Faraday Hulls")
                    : "Off the hyperlanes · uninhabitable · reach it with hardened satellites from a star base";
        }
        if (civActive() && starSys.hz < 0 && civView.habShort(starSys) != null) {
            str3 = str3 + "  ·  " + civView.habShort(starSys);
        }
        if (civActive() && known && civView.anomalyShort(starSys) != null) {
            str3 = str3 + "  ·  " + civView.anomalyShort(starSys);
        }
        if (civActive() && known && civView.pocketShort(starSys) != null) {
            str3 = str3 + "  ·  " + civView.pocketShort(starSys);
        }
        if (civActive() && known && civView.chokeShort(starSys) != null) {
            str3 = str3 + "  ·  " + civView.chokeShort(starSys);
        }
        if (civActive() && known && civView.wildShort(starSys) != null) {
            str3 = str3 + "  ·  " + civView.wildShort(starSys);
        }
        int worm = this.galaxy != null && starSys.owner == this.galaxy ? this.galaxy.wormTo(starSys.index) : -1;
        if (worm >= 0 && known) str3 = "◎ Wormhole to " + this.galaxy.systems.get(worm).name + " (fly a craft through)  ·  " + str3;
        str3 = fitLine(str3, this.galCard.width() - (32.0f * this.dp), 11.5f * this.dp);
        this.text.setColor(-7354113);
        canvas.drawText(str3, f, (60.0f * this.dp) + f2, this.text);
        float f3 = f + (4.0f * this.dp);
        float f4 = f2 + (86.0f * this.dp);
        float f5 = (this.galCard.right - (16.0f * this.dp)) - f3;
        ArrayList<Galaxy.Planet> arrayList = !known ? new ArrayList<Galaxy.Planet>() : z ? starSys.livePlanets : starSys.planets;
        float fMin = Math.min(34.0f * this.dp, f5 / Math.max(1, arrayList.size()));
        for (Galaxy.Planet planet2 : arrayList) {
            float fMax = (float) Math.max(2.5d * ((double) this.dp), Math.min(11.0f * this.dp, (2.5d + (2.2d * Math.cbrt(planet2.m))) * ((double) this.dp)));
            this.paint.setColor(planet2.color | (-16777216));
            canvas.drawCircle((fMin / 2.0f) + f3, f4, fMax, this.paint);
            if (planet2.rings) {
                this.paint.setStyle(Paint.Style.STROKE);
                this.paint.setStrokeWidth(1.2f * this.dp);
                this.paint.setColor(-1426063361);
                this.tmpRect.set(((fMin / 2.0f) + f3) - (1.7f * fMax), f4 - (0.45f * fMax), (fMin / 2.0f) + f3 + (1.7f * fMax), (0.45f * fMax) + f4);
                canvas.drawOval(this.tmpRect, this.paint);
                this.paint.setStyle(Paint.Style.FILL);
            }
            if (planet2.living()) {
                this.paint.setStyle(Paint.Style.STROKE);
                this.paint.setStrokeWidth(1.5f * this.dp);
                this.paint.setColor(-8585296);
                canvas.drawCircle((fMin / 2.0f) + f3, f4, fMax + (3.0f * this.dp), this.paint);
                this.paint.setStyle(Paint.Style.FILL);
            }
            f3 += fMin;
        }
    }

    public void setHost(Host host) {
        this.host = host;
    }

    static final class SlotInfo {
        int current;
        String currentName;
        int gen;
        int hab;
        int id;
        int lanes;
        boolean lifeOnly;
        int n;
        String name;
        long savedAt;
        long seed;
        int type;
        boolean creative; // saved without a civilization: a free-play creative galaxy
        boolean old;      // a civilization saved by an older version of the game: can't be loaded
        String visited;
        String recipe = ""; // the mod's way it was made (WorldGen)

        private SlotInfo() {
        }
    }

    private SaveFolders saves;

    /** the settings, and every saved galaxy in a folder of its own */
    SaveFolders prefs() {
        if (this.saves == null) this.saves = SaveFolders.of(getContext());
        return this.saves;
    }

    void setBaseDp(float base) {
        this.baseDp = Math.max(0.55f, base);
        applyUiScale();
    }

    void setUiScale(int level) {
        int next = (int) clamp(level, 0.0d, UI_SCALE_FACTORS.length - 1);
        this.uiScale = next;
        applyUiScale();
        saveOptions();
    }

    void applyUiScale() {
        float nextDp = Math.max(0.55f, this.baseDp * UI_SCALE_FACTORS[this.uiScale]);
        if (this.renderer != null && Math.abs(nextDp - this.dp) < 1e-4f) return;
        this.dp = nextDp;
        this.text.setTextSize(13.0f * this.dp);
        this.trailPaint.setStrokeWidth(1.5f * this.dp);
        this.dashPaint.setStrokeWidth(1.5f * this.dp);
        this.dashPaint.setPathEffect(new DashPathEffect(new float[]{6.0f * this.dp, 5.0f * this.dp}, 0.0f));
        this.renderer = new BodyRenderer(this.dp);
        this.topGradH = -1.0f;
        invalidate();
    }

    void loadOptions() {
        try {
            SharedPreferences sharedPreferencesPrefs = prefs();
            this.trails = sharedPreferencesPrefs.getInt("opt.trails", 1) == 1;
            this.showLabels = sharedPreferencesPrefs.getInt("opt.labels", 1) == 1;
            this.ambientWind = sharedPreferencesPrefs.getInt("opt.wind", 1) == 1;
            this.showFps = sharedPreferencesPrefs.getInt("opt.fps", 0) == 1;
            this.reduceMotion = sharedPreferencesPrefs.getInt("opt.reduceMotion", 0) == 1;
            this.highContrast = sharedPreferencesPrefs.getInt("opt.highContrast", 0) == 1;
            this.controls.loadMods(sharedPreferencesPrefs.getString("opt.modInputs", ""));
            this.uiScale = (int) clamp(sharedPreferencesPrefs.getInt("opt.uiScale", UI_SCALE_DEFAULT), 0.0d, UI_SCALE_FACTORS.length - 1);
            this.controls.load(sharedPreferencesPrefs.getString("opt.keys", ""), false);
            this.controls.load(sharedPreferencesPrefs.getString("opt.pad", ""), true);
            this.controls.loadSymbols(sharedPreferencesPrefs.getString("opt.pad.symbols", ""));
            this.quality = (int) clamp(sharedPreferencesPrefs.getInt("opt.quality", 1), 0.0d, 2.0d);
            boolean oldMusic = sharedPreferencesPrefs.getInt("opt.music", 1) == 1, oldSfx = sharedPreferencesPrefs.getInt("opt.sfx", 1) == 1; // the old on/off switches
            this.volMaster = sharedPreferencesPrefs.getInt("opt.vol.master", 100) / 100f;
            this.volMusic = sharedPreferencesPrefs.getInt("opt.vol.music", oldMusic ? 80 : 0) / 100f;
            this.volSfx = sharedPreferencesPrefs.getInt("opt.vol.sfx", oldSfx ? 80 : 0) / 100f;
            int[] evDef = CivView.evDefault;
            for (int k = 0; k < CivView.evAct.length; k++)
                CivView.evAct[k] = (int) clamp(sharedPreferencesPrefs.getInt("opt.ev." + k, evDef[k]), 0.0d, CivView.ACT_NAMES.length - 1);
            applyUiScale();
            applyVolumes();
            refreshSlots();
        } catch (RuntimeException e) {
        }
    }

    void saveOptions() {
        try {
            prefs().edit().putInt("opt.trails", this.trails ? 1 : 0).putInt("opt.labels", this.showLabels ? 1 : 0).putInt("opt.wind", this.ambientWind ? 1 : 0).putInt("opt.fps", this.showFps ? 1 : 0).putInt("opt.uiScale", this.uiScale).putInt("opt.quality", this.quality).putInt("opt.music", this.musicOn ? 1 : 0).putInt("opt.sfx", this.sfxOn ? 1 : 0)
                    .putInt("opt.vol.master", Math.round(this.volMaster * 100)).putInt("opt.vol.music", Math.round(this.volMusic * 100)).putInt("opt.vol.sfx", Math.round(this.volSfx * 100))
                    .putString("opt.keys", this.controls.save(false)).putString("opt.pad", this.controls.save(true)).putString("opt.pad.symbols", this.controls.symbols)
                    .putInt("opt.reduceMotion", this.reduceMotion ? 1 : 0).putInt("opt.highContrast", this.highContrast ? 1 : 0).putString("opt.modInputs", this.controls.saveMods())
                    .putInt("opt.ev.0", CivView.evAct[0]).putInt("opt.ev.1", CivView.evAct[1]).putInt("opt.ev.2", CivView.evAct[2]).apply();
        } catch (RuntimeException e) {
        }
    }

    static String esc(String str) {
        return str == null ? "" : str.replace('\t', ' ').replace('\n', ' ');
    }

    /** a ".ssworld" the player opened: it gets a folder of its own, and the list of galaxies shows it */
    void openWorldFile(byte[] file) {
        int id;
        try {
            id = WorldFiles.add(prefs(), file);
        } catch (java.io.IOException e) {
            toast("This world can't be added. " + e.getMessage() + ".");
            return;
        }
        refreshSlots();
        SlotInfo added = slotById(id);
        if (this.screen == 1 || this.screen == 3) {
            this.listScroll = 0.0f;
            this.screen = 3;
        }
        toast("\u201c" + (added == null ? "The world" : added.name) + "\u201d is in your saved galaxies");
    }

    void refreshSlots() {
        prefs().rescan(); // galaxies can be put in the folder by hand
        listSlots();
    }

    private void listSlots() {
        this.slots.clear();
        for (String str : prefs().getString("slots", "").split(",")) {
            if (str.length() != 0) {
                try {
                    int i = Integer.parseInt(str);
                    String[] strArrSplit = prefs().getString("slot." + i, "").split("\t", -1);
                    if (strArrSplit.length >= 12) {
                        SlotInfo slotInfo = new SlotInfo();
                        slotInfo.id = i;
                        slotInfo.name = strArrSplit[0];
                        slotInfo.type = Integer.parseInt(strArrSplit[1]);
                        slotInfo.n = Integer.parseInt(strArrSplit[2]);
                        slotInfo.hab = Integer.parseInt(strArrSplit[3]);
                        slotInfo.lanes = Integer.parseInt(strArrSplit[4]);
                        slotInfo.seed = Long.parseLong(strArrSplit[5]);
                        slotInfo.current = Integer.parseInt(strArrSplit[6]);
                        slotInfo.currentName = strArrSplit[7];
                        slotInfo.savedAt = Long.parseLong(strArrSplit[8]);
                        slotInfo.visited = strArrSplit[9];
                        slotInfo.lifeOnly = "1".equals(strArrSplit[10]);
                        slotInfo.gen = Math.max(1, Integer.parseInt(strArrSplit[11]));
                        slotInfo.recipe = prefs().getString("worldgen." + i, "");
                        slotInfo.creative = !prefs().contains("civ." + i);
                        slotInfo.old = !slotInfo.creative && !oldSaveOk(prefs().getString("civ." + i, null));
                        this.slots.add(slotInfo);
                    }
                } catch (RuntimeException e) {
                }
            }
        }
        Collections.sort(this.slots, new Comparator<SlotInfo>() { // from class: com.solarsim.SimView.3
            @Override // java.util.Comparator
            public int compare(SlotInfo slotInfo2, SlotInfo slotInfo3) {
                return Long.compare(slotInfo3.savedAt, slotInfo2.savedAt);
            }
        });
    }

    SlotInfo slotById(int i) {
        for (SlotInfo slotInfo : this.slots) {
            if (slotInfo.id == i) {
                return slotInfo;
            }
        }
        return null;
    }

    void saveGame() {
        // Only the host/dedicated server persists a multiplayer galaxy. A visitor may never
        // overwrite a single-player slot or create a new slot from a remote snapshot.
        if (multiplayerGuest || (this.coop != null && !this.coop.host())) return;
        if (this.coop != null && this.coop.host() && this.coop.vsGame != null)
            this.coop.vsGame.persist();
        if (this.currentSlot >= 0 && this.galaxy != null) {
            try {
                StringBuilder sb = new StringBuilder();
                for (Galaxy.StarSys starSys : this.galaxy.systems) {
                    if (starSys.visited) {
                        if (sb.length() > 0) {
                            sb.append(',');
                        }
                        sb.append(starSys.index);
                    }
                }
                boolean z = this.currentSystem != null && this.currentSystem.owner == this.galaxy;
                prefs().edit().putString("slot." + this.currentSlot, esc(this.galaxy.name) + "\t" + this.galaxy.type + "\t" + this.galaxy.genStars + "\t" + this.galaxy.habPct + "\t" + this.galaxy.lanesArg + "\t" + this.galaxy.seed + "\t" + (z ? this.currentSystem.index : -1) + "\t" + esc(z ? this.currentSystem.name : this.sceneName) + "\t" + System.currentTimeMillis() + "\t" + ((Object) sb) + "\t" + (this.lifeOnly ? 1 : 0) + "\t" + this.galaxy.gen).putString("state." + this.currentSlot, snapshot()).putString("gstate." + this.currentSlot, galState()).putString("guide." + this.currentSlot, this.guide.save()).putInt("lastSlot", this.currentSlot).putFloat("orbit.rate." + this.currentSlot, (float) this.orbitRate).apply();
                if (this.galaxy.recipe != null) prefs().edit().putString("worldgen." + this.currentSlot, this.galaxy.recipe.text()).apply();
                if (z) {
                    storeCurrentSystem();
                }
                if (this.civ != null) {
                    if (z) {
                        civView.syncCrafts();
                    }
                    this.civ.hooks.saving();
                    prefs().edit().putString("civ." + this.currentSlot, this.civ.save())
                            .putString("civ.mods." + this.currentSlot, this.civ.modState.toJson()).apply();
                } else {
                    prefs().edit().remove("civ." + this.currentSlot).apply();
                }
                net.notaglitch.SolarSim.mods.ModManager mm = net.notaglitch.SolarSim.mods.ModManager.get();
                if (mm != null) mm.noteVersions(this.currentSlot);
                listSlots();
            } catch (RuntimeException e) {
            }
        }
    }

    static final class Rogue {
        int color;
        double gvx;
        double gvy;
        double gx;
        double gy;
        boolean hole;
        String line;
        boolean minor;
        String name;
        boolean star;

        Rogue() {
        }
    }

    /** Standard orbit integration pace in civilization mode. Economy time stays independent. */
    static final double PHYS_MUL = 0.02d;
    /** A reversible, per-save compatibility pace for older worlds whose orbits appear immobile. */
    static final double LEGACY_PHYS_MUL = 0.20d;
    double orbitRate = PHYS_MUL;

    /** Reject malformed saved or network values rather than corrupting a galaxy's physics clock. */
    static double validatedOrbitRate(double value) {
        // a host's mods may slow it to a hundredth or speed it up tenfold
        return Double.isFinite(value) && value >= PHYS_MUL * 0.01 - 0.000001d
                && value <= LEGACY_PHYS_MUL * 10 + 0.000001d ? value : PHYS_MUL;
    }

    /** Existing converted saves have civ.backup.N but no orbit rate. Pick up the fix on load. */
    static double slotOrbitRate(android.content.SharedPreferences preferences, int slot) {
        String key = "orbit.rate." + slot;
        if (preferences.contains(key))
            return Math.max(PHYS_MUL, Math.min(LEGACY_PHYS_MUL, validatedOrbitRate(preferences.getFloat(key, (float) PHYS_MUL))));
        String old = preferences.getString("civ.backup." + slot, null);
        return Civ.canUpgrade(old) ? LEGACY_PHYS_MUL : PHYS_MUL;
    }

    /** Real orbital integration pace, independent from economy/calendar progression. */
    double physMul() {
        return civ == null ? orbitRate : orbitRate * civ.hooks.orbitSpeed();
    }

    String calendar() {
        if (civActive()) {
            long jc = (long) civ.day;
            return ymd(jc);
        }
        long j = (long) (this.galTime / DAY);
        return ymd(j);
    }

    static String fmtPeriod(double d) {
        double d2 = d / DAY;
        if (d2 < G) {
            return String.format(Locale.US, "%.1f hours", Double.valueOf(d2 * 24.0d));
        }
        if (d2 < 30.0d) {
            return (d2 < 10.0d ? String.format(Locale.US, "%.1f", Double.valueOf(d2)) : String.valueOf(Math.round(d2))) + " days";
        }
        if (d2 < 360.0d) {
            return String.format(Locale.US, "%.1f months", Double.valueOf(d2 / 30.0d));
        }
        return String.format(Locale.US, "%.1f years", Double.valueOf(d2 / 360.0d));
    }

    static double sysRadius(Galaxy.StarSys starSys) {
        return Math.max(900.0d, starSys.outerOrbit() * 1.6d);
    }

    Body anchorBody() {
        Body body = null;
        for (Body body2 : this.bodies) {
            if (body2.eater != null || !body2.star || (body != null && body2.m <= body.m)) {
                body2 = body;
            }
            body = body2;
        }
        if (body == null) {
            for (Body body3 : this.bodies) {
                if (body == null || body3.m > body.m) {
                    body = body3;
                }
            }
        }
        return body;
    }

    void galaxyTick(double d) {
        if (this.galaxy != null) {
            boolean coJoiner = this.coop != null && !this.coop.host();
            Galaxy.StarSys starSys = (this.currentSystem == null || this.currentSystem.owner != this.galaxy || this.currentSystem.merged) ? null : this.currentSystem;
            Body bodyAnchorBody = starSys != null ? anchorBody() : null;
            if (starSys != null && bodyAnchorBody != null) {
                starSys.x = (float) (((double) starSys.hx) + (bodyAnchorBody.x / SYS_SCALE));
                starSys.y = (float) (((double) starSys.hy) + (bodyAnchorBody.y / SYS_SCALE));
                if (this.laneSys != starSys) {
                    this.laneSys = starSys;
                    this.laneX = starSys.x;
                    this.laneY = starSys.y;
                }
                if (Math.hypot(starSys.x - this.laneX, starSys.y - this.laneY) > 2.5d) {
                    this.galaxy.rebuildLanes();
                    this.laneX = starSys.x;
                    this.laneY = starSys.y;
                    this.routeGalaxy = null;
                }
                double dSysRadius = sysRadius(starSys);
                for (int size = this.bodies.size() - 1; size >= 0; size--) {
                    Body body = this.bodies.get(size);
                    if (body != bodyAnchorBody && body != civView.plunger && !civView.plungeGroup.contains(body) && body.eater == null && body.alive) {
                        double dHypot = Math.hypot(body.x - bodyAnchorBody.x, body.y - bodyAnchorBody.y);
                        if (dHypot >= dSysRadius) {
                            double d2 = body.vx - bodyAnchorBody.vx;
                            double d3 = body.vy - bodyAnchorBody.vy;
                            if (((((d2 * d2) + (d3 * d3)) / 2.0d) - ((G * (bodyAnchorBody.m + body.m)) / dHypot) > 0.0d) || dHypot >= WIND_A * dSysRadius) {
                                if (body.craft != 0 && civView.railed(body)) {
                                    continue;
                                }
                                if (body.craft != 0) {
                                    civView.lost(body, "drifted out of the system and was lost");
                                    removeBody(size);
                                    continue;
                                }
                                if (coJoiner) continue; // host owns escaping natural bodies / rogues
                                if (body.impactor != 0) { // a visitor on its way back out: gone for good
                                    removeBody(size);
                                    this.sceneDirty = true;
                                    continue;
                                }
                                if ((!body.debris || body.m >= 0.3d) && this.rogues.size() < 60) {
                                    Rogue rogue = new Rogue();
                                    rogue.gx = ((double) starSys.hx) + (body.x / SYS_SCALE);
                                    rogue.gy = ((double) starSys.hy) + (body.y / SYS_SCALE);
                                    rogue.gvx = body.vx / SYS_SCALE;
                                    rogue.gvy = body.vy / SYS_SCALE;
                                    rogue.line = bodyLine(body);
                                    rogue.name = body.name;
                                    rogue.color = body.blackHole ? -5213953 : body.color;
                                    rogue.star = body.star;
                                    rogue.hole = body.blackHole;
                                    rogue.minor = body.debris || body.moon;
                                    this.rogues.add(rogue);
                                    if (!rogue.minor) {
                                        toast(body.name + " escaped " + starSys.name + " into interstellar space");
                                    }
                                }
                                removeBody(size);
                                this.sceneDirty = true;
                            }
                        }
                    }
                }
                if (!coJoiner) {
                    for (Galaxy.StarSys starSys2 : this.galaxy.systems) {
                        if (starSys2 != starSys && !starSys2.merged && !civView.inEncounter(starSys2.index)) {
                            double dSysRadius2 = sysRadius(starSys2) / SYS_SCALE;
                            if (Math.abs(starSys2.x - starSys.x) <= dSysRadius2 && Math.abs(starSys2.y - starSys.y) <= dSysRadius2 && Math.hypot(starSys2.x - starSys.x, starSys2.y - starSys.y) < dSysRadius2 && Math.hypot(starSys2.x - starSys.hx, starSys2.y - starSys.hy) >= dSysRadius2) {
                                mergeSystem(starSys, starSys2);
                                break;
                            }
                        }
                    }
                }
            }
            for (int size2 = this.rogues.size() - 1; size2 >= 0; size2--) {
                Rogue rogue2 = this.rogues.get(size2);
                rogue2.gx += rogue2.gvx * d;
                rogue2.gy += rogue2.gvy * d;
                if (coJoiner) continue; // host resolves rogue exits and arrivals, synced via GAL
                if (Math.hypot(rogue2.gx, rogue2.gy) > 1600.0d) {
                    this.rogues.remove(size2);
                    if (!rogue2.minor) {
                        toast(rogue2.name + " has left the galaxy forever");
                    }
                } else {
                    boolean civ1 = civActive();
                    for (Galaxy.StarSys starSys3 : this.galaxy.systems) {
                        if (!starSys3.merged) {
                            double dSysRadius3 = sysRadius(starSys3) / SYS_SCALE;
                            double reach = civ1 ? Math.max(dSysRadius3 * 3, 8.0) : dSysRadius3;
                            if (Math.abs(((double) starSys3.x) - rogue2.gx) <= reach && Math.abs(((double) starSys3.y) - rogue2.gy) <= reach) {
                                double dd = Math.hypot(((double) starSys3.x) - rogue2.gx, ((double) starSys3.y) - rogue2.gy);
                                if (dd < dSysRadius3) {
                                    if (!civ1 || civView.rogueArrive(rogue2, starSys3)) arrive(rogue2, starSys3);
                                    this.rogues.remove(size2);
                                    break;
                                }
                                if (civ1 && dd < reach) civView.roguePass(rogue2, starSys3);
                            }
                        }
                    }
                }
            }
            return;
        }
        this.rogues.clear();
    }

    void arrive(Rogue rogue, Galaxy.StarSys starSys) {
        double d = (rogue.gx - ((double) starSys.hx)) * SYS_SCALE;
        double d2 = (rogue.gy - ((double) starSys.hy)) * SYS_SCALE;
        double d3 = rogue.gvx * SYS_SCALE;
        double d4 = rogue.gvy * SYS_SCALE;
        if (starSys == this.currentSystem && starSys.owner == this.galaxy) {
            Body bodyLine = parseBodyLine(rogue.line);
            if (bodyLine != null) {
                bodyLine.x = d;
                bodyLine.y = d2;
                bodyLine.vx = d3;
                bodyLine.vy = d4;
                this.bodies.add(bodyLine);
                this.sceneDirty = true;
                if (!rogue.minor) {
                    toast("Interstellar visitor! " + rogue.name + " has entered " + starSys.name);
                    return;
                }
                return;
            }
            return;
        }
        starSys.arrivals.add(this.galTime + "\t" + d + "\t" + d2 + "\t" + d3 + "\t" + d4 + "\t" + rogue.line);
        if (!rogue.minor) {
            toast(rogue.name + " has reached the " + starSys.name + " system");
        }
    }

    int insertArrivals(Galaxy.StarSys starSys, double d, double d2) {
        double d3;
        Body bodyLine;
        if (starSys.arrivals.isEmpty()) {
            return 0;
        }
        double dMax = 0.0d;
        Iterator<String> it = starSys.arrivals.iterator();
        while (true) {
            d3 = dMax;
            if (!it.hasNext()) {
                break;
            }
            String next = it.next();
            try {
                dMax = Math.max(d3, Double.parseDouble(next.substring(0, next.indexOf(9))));
            } catch (RuntimeException e) {
                dMax = d3;
            }
        }
        Iterator<String> it2 = starSys.arrivals.iterator();
        int i = 0;
        while (it2.hasNext()) {
            String[] strArrSplit = it2.next().split("\t", 6);
            if (strArrSplit.length >= 6 && (bodyLine = parseBodyLine(strArrSplit[5])) != null) {
                try {
                    double d4 = Double.parseDouble(strArrSplit[0]);
                    double d5 = Double.parseDouble(strArrSplit[3]);
                    double d6 = Double.parseDouble(strArrSplit[4]);
                    bodyLine.x = Double.parseDouble(strArrSplit[1]) + ((d3 - d4) * d5) + d;
                    bodyLine.y = ((d3 - d4) * d6) + Double.parseDouble(strArrSplit[2]) + d2;
                    bodyLine.vx = d5;
                    bodyLine.vy = d6;
                    this.bodies.add(bodyLine);
                    i++;
                } catch (RuntimeException e2) {
                }
            }
        }
        starSys.arrivals.clear();
        this.sceneDirty = true;
        return i;
    }

    ArrayList<Body> systemBodies(Galaxy.StarSys starSys) {
        ArrayList<Body> bodies;
        if (starSys.saved == null || (bodies = parseBodies(starSys.saved)) == null) {
            ArrayList arrayList = new ArrayList(this.bodies);
            this.bodies.clear();
            populateSystem(starSys);
            ArrayList<Body> arrayList2 = new ArrayList<>(this.bodies);
            this.bodies.clear();
            this.bodies.addAll(arrayList);
            return arrayList2;
        }
        return bodies;
    }

    void mergeSystem(Galaxy.StarSys starSys, Galaxy.StarSys starSys2) {
        double d = ((double) (starSys2.hx - starSys.hx)) * SYS_SCALE;
        double d2 = SYS_SCALE * ((double) (starSys2.hy - starSys.hy));
        for (Body body : systemBodies(starSys2)) {
            body.x += d;
            body.y += d2;
            this.bodies.add(body);
        }
        insertArrivals(starSys2, d, d2);
        forgetSystem(starSys2);
        starSys2.merged = true;
        starSys2.mergedInto = starSys.index;
        starSys2.visited = true;
        this.galaxy.rebuildLanes();
        this.routeGalaxy = null;
        this.laneX = starSys.x;
        this.laneY = starSys.y;
        if (this.gSel == starSys2) {
            this.gSel = starSys;
        }
        this.sceneDirty = true;
        toast("Collision! " + starSys.name + " has crashed into the " + starSys2.name + " system");
    }

    String galState() {
        StringBuilder sbAppend = new StringBuilder("g1\t").append(this.galTime).append('\n');
        for (Galaxy.Pocket pk : this.galaxy.pockets) sbAppend.append("p\t").append(pk.id).append('\n'); // first: later lines may name their stars
        for (Galaxy.StarSys starSys : this.galaxy.systems) {
            if (starSys.x != starSys.hx || starSys.y != starSys.hy || starSys.merged) {
                sbAppend.append("o\t").append(starSys.index).append('\t').append(starSys.x - starSys.hx).append('\t').append(starSys.y - starSys.hy).append('\t').append(starSys.merged ? 1 : 0).append('\t').append(starSys.mergedInto).append('\n');
            }
            if (starSys.seedOverride)
                sbAppend.append("h\t").append(starSys.index).append('\t').append(starSys.seed).append('\n');
            Iterator<String> it = starSys.arrivals.iterator();
            while (it.hasNext()) {
                sbAppend.append("a\t").append(starSys.index).append('\t').append(it.next()).append('\n');
            }
        }
        for (Rogue rogue : this.rogues) {
            sbAppend.append("r\t").append(rogue.gx).append('\t').append(rogue.gy).append('\t').append(rogue.gvx).append('\t').append(rogue.gvy).append('\t').append(rogue.minor ? 1 : 0).append('\t').append(rogue.line).append('\n');
        }
        return sbAppend.toString();
    }

    /** re-creates the pockets a saved galaxy had uncovered, in their order, before anything refers to their stars */
    void revealSavedPockets(String gstate) {
        if (gstate == null || this.galaxy == null) return;
        int before = this.galaxy.pockets.size();
        for (String ln : gstate.split("\n")) {
            if (!ln.startsWith("p\t")) continue;
            try {
                this.galaxy.revealPocket(Integer.parseInt(ln.substring(2).trim()));
            } catch (RuntimeException ignored) {
            }
        }
        if (this.galaxy.pockets.size() != before) this.routeGalaxy = null;
    }

    void loadGalState(String str) {
        boolean z;
        this.rogues.clear();
        this.galTime = 0.0d;
        this.laneSys = null;
        if (str != null && str.startsWith("g1")) {
            revealSavedPockets(str);
            boolean z2 = false;
            for (String str2 : str.split("\n")) {
                try {
                    if (str2.startsWith("g1")) {
                        this.galTime = Double.parseDouble(str2.split("\t")[1]);
                        z = z2;
                    } else if (str2.startsWith("o\t")) {
                        String[] strArrSplit = str2.split("\t");
                        Galaxy.StarSys starSys = this.galaxy.systems.get(Integer.parseInt(strArrSplit[1]));
                        double dx = Double.parseDouble(strArrSplit[2]);
                        double dy = Double.parseDouble(strArrSplit[3]);
                        boolean merged = "1".equals(strArrSplit[4]);
                        int mergedInto = Integer.parseInt(strArrSplit[5]);
                        starSys.x = (float) (((double) starSys.hx) + dx);
                        starSys.y = (float) (((double) starSys.hy) + dy);
                        starSys.merged = merged;
                        starSys.mergedInto = mergedInto;
                        z = z2 || merged || mergedInto >= 0 || Math.hypot(dx, dy) > 2.5d;
                    } else if (str2.startsWith("h\t")) {
                        String[] seedParts = str2.split("\t", 3);
                        int index = Integer.parseInt(seedParts[1]);
                        if (index >= 0 && index < galaxy.systems.size()) {
                            Galaxy.StarSys target = galaxy.systems.get(index);
                            Galaxy.applyHomeSeed(target, Long.parseLong(seedParts[2]));
                        }
                        z = z2;
                    } else if (str2.startsWith("a\t")) {
                        String[] strArrSplit2 = str2.split("\t", 3);
                        this.galaxy.systems.get(Integer.parseInt(strArrSplit2[1])).arrivals.add(strArrSplit2[2]);
                        z = z2;
                    } else {
                        if (str2.startsWith("r\t")) {
                            String[] strArrSplit3 = str2.split("\t", 7);
                            Rogue rogue = new Rogue();
                            rogue.gx = Double.parseDouble(strArrSplit3[1]);
                            rogue.gy = Double.parseDouble(strArrSplit3[2]);
                            rogue.gvx = Double.parseDouble(strArrSplit3[3]);
                            rogue.gvy = Double.parseDouble(strArrSplit3[4]);
                            rogue.minor = "1".equals(strArrSplit3[5]);
                            rogue.line = strArrSplit3[6];
                            Body bodyLine = parseBodyLine(rogue.line);
                            if (bodyLine != null) {
                                rogue.name = bodyLine.name;
                                rogue.color = bodyLine.blackHole ? -5213953 : bodyLine.color;
                                rogue.star = bodyLine.star;
                                rogue.hole = bodyLine.blackHole;
                                this.rogues.add(rogue);
                            }
                        }
                        z = z2;
                    }
                    z2 = z;
                } catch (RuntimeException e) {
                }
            }
            if (z2) {
                this.galaxy.rebuildLanes();
            }
        }
    }

    void applyGalStateLive(String str) {
        if (str == null || !str.startsWith("g1") || this.galaxy == null) return;
        revealSavedPockets(str);
        for (Galaxy.StarSys st : this.galaxy.systems) st.arrivals.clear();
        ArrayList<Rogue> newRogues = new ArrayList<>();
        boolean lanesChanged = false;
        for (String line : str.split("\n")) {
            try {
                if (line.startsWith("g1\t")) {
                    this.galTime = Double.parseDouble(line.split("\t")[1]);
                } else if (line.startsWith("o\t")) {
                    String[] f = line.split("\t");
                    Galaxy.StarSys starSys = this.galaxy.systems.get(Integer.parseInt(f[1]));
                    float nx = (float) (((double) starSys.hx) + Double.parseDouble(f[2]));
                    float ny = (float) (((double) starSys.hy) + Double.parseDouble(f[3]));
                    boolean m = "1".equals(f[4]);
                    int mi = Integer.parseInt(f[5]);
                    if (starSys.merged != m || starSys.mergedInto != mi || Math.hypot(starSys.x - nx, starSys.y - ny) > 2.5d) {
                        lanesChanged = true;
                    }
                    starSys.x = nx;
                    starSys.y = ny;
                    starSys.merged = m;
                    starSys.mergedInto = mi;
                } else if (line.startsWith("h\t")) {
                    String[] seedParts = line.split("\t", 3);
                    int index = Integer.parseInt(seedParts[1]);
                    if (index >= 0 && index < galaxy.systems.size()) {
                        Galaxy.StarSys target = galaxy.systems.get(index);
                        if (target.seedOverride || (target.saved == null && !target.visited))
                            Galaxy.applyHomeSeed(target, Long.parseLong(seedParts[2]));
                    }
                } else if (line.startsWith("a\t")) {
                    String[] f = line.split("\t", 3);
                    this.galaxy.systems.get(Integer.parseInt(f[1])).arrivals.add(f[2]);
                } else if (line.startsWith("r\t")) {
                    String[] f = line.split("\t", 7);
                    Rogue rogue = new Rogue();
                    rogue.gx = Double.parseDouble(f[1]);
                    rogue.gy = Double.parseDouble(f[2]);
                    rogue.gvx = Double.parseDouble(f[3]);
                    rogue.gvy = Double.parseDouble(f[4]);
                    rogue.minor = "1".equals(f[5]);
                    rogue.line = f[6];
                    Body bodyLine = parseBodyLine(rogue.line);
                    if (bodyLine != null) {
                        rogue.name = bodyLine.name;
                        rogue.color = bodyLine.blackHole ? -5213953 : bodyLine.color;
                        rogue.star = bodyLine.star;
                        rogue.hole = bodyLine.blackHole;
                        newRogues.add(rogue);
                    }
                }
            } catch (RuntimeException ignored) {
            }
        }
        this.rogues.clear();
        this.rogues.addAll(newRogues);
        if (lanesChanged) {
            this.galaxy.rebuildLanes();
            this.routeGalaxy = null;
        }
    }

    void storeCurrentSystem() {
        if (civActive()) {
            civView.syncCrafts();
        }
        if (this.galaxy != null && this.currentSystem != null && this.currentSystem.owner == this.galaxy && !this.bodies.isEmpty()) {
            Galaxy.StarSys starSys = this.currentSystem;
            if (this.sceneDirty || starSys.saved != null || !matchesOriginal(starSys) || craftHere(starSys)) {
                starSys.saved = snapshot();
                summarize(starSys);
                if (this.coop != null) this.coop.onSystemStored(starSys);
                if (this.currentSlot >= 0) {
                    String str = "syslist." + this.currentSlot;
                    String string = prefs().getString(str, "");
                    boolean z = false;
                    for (String str2 : string.split(",")) {
                        if (str2.equals("" + starSys.index)) {
                            z = true;
                        }
                    }
                    SharedPreferences.Editor editorPutString = prefs().edit().putString("sys." + this.currentSlot + "." + starSys.index, starSys.saved);
                    if (!z) {
                        editorPutString.putString(str, string.length() == 0 ? "" + starSys.index : string + "," + starSys.index);
                    }
                    editorPutString.apply();
                }
            }
        }
    }

    /** Preserve systems that contain any of our spacecraft at their actual orbital epoch. */
    boolean craftHere(Galaxy.StarSys starSys) {
        if (!civActive()) return false;
        for (Civ.CraftRec craft : this.civ.crafts)
            if (craft.sys == starSys.index) return true;
        return false;
    }

    boolean matchesOriginal(Galaxy.StarSys starSys) {
        HashMap map = new HashMap();
        if (starSys.kind == 4) {
            map.put(starSys.name + " A", Double.valueOf(starSys.m1));
            map.put(starSys.name + " B", Double.valueOf(starSys.m2));
        } else {
            map.put(starSys.name, Double.valueOf(starSys.m1));
        }
        for (Galaxy.Planet planet : starSys.sStars) {
            map.put(planet.name, Double.valueOf(planet.m));
        }
        for (Galaxy.Planet planet2 : starSys.planets) {
            map.put(planet2.name, Double.valueOf(planet2.m));
            for (Galaxy.Moon moon : planet2.moons) {
                map.put(moon.name, Double.valueOf(moon.m));
            }
        }
        int natural = 0;
        for (Body nbody : this.bodies) {
            if (nbody.craft == 0) {
                natural++;
            }
        }
        if (natural != map.size()) {
            return false;
        }
        for (Body body : this.bodies) {
            if (body.craft != 0) {
                continue;
            }
            Double d = (Double) map.get(body.name);
            if (d == null || Math.abs(body.m - d.doubleValue()) > Math.max(G, d.doubleValue()) * 1.0E-6d) {
                return false;
            }
        }
        return true;
    }

    void summarize(Galaxy.StarSys starSys) {
        starSys.livePlanets.clear();
        starSys.liveMoons = 0;
        starSys.liveBodies = 0;
        starSys.liveLife = false;
        starSys.liveKind = null;
        ArrayList<Body> bodies = parseBodies(starSys.saved);
        if (bodies != null) {
            Body body = null;
            for (Body body2 : bodies) {
                starSys.liveBodies++;
                if (!body2.star) {
                    boolean cradle = this.civ != null && this.civ.cradle(starSys.index, body2.name, body2.ptype);
                    if (body2.ptype == 10 || cradle) {
                        starSys.liveLife = true;
                    }
                    if (body2.moon) {
                        starSys.liveMoons++;
                    } else if (!body2.debris) {
                        Galaxy.Planet planet = new Galaxy.Planet();
                        planet.name = body2.name;
                        planet.m = body2.m;
                        planet.color = body2.color;
                        planet.rings = body2.rings;
                        planet.type = body2.ptype;
                        planet.cradle = cradle;
                        planet.a = body == null ? Math.hypot(body2.x, body2.y) : Math.hypot(body2.x - body.x, body2.y - body.y);
                        starSys.livePlanets.add(planet);
                    }
                } else if (body == null || body2.m > body.m) {
                    body = body2;
                }
            }
            if (body != null) {
                for (Galaxy.Planet planet2 : starSys.livePlanets) {
                    for (Body body3 : bodies) {
                        if (body3.name.equals(planet2.name)) {
                            planet2.a = Math.hypot(body3.x - body.x, body3.y - body.y);
                            break;
                        }
                    }
                }
            }
            Collections.sort(starSys.livePlanets, new Comparator<Galaxy.Planet>() { // from class: com.solarsim.SimView.4
                @Override // java.util.Comparator
                public int compare(Galaxy.Planet planet3, Galaxy.Planet planet4) {
                    return Double.compare(planet3.a, planet4.a);
                }
            });
            starSys.liveKind = body == null ? "No star left" : body.typeName();
        }
    }

    void enterSystem(Galaxy.StarSys starSys) {
        int keepSpeed = this.speedIdx;
        if (starSys.saved != null && restore(starSys.saved)) {
            this.speedIdx = keepSpeed;
            this.currentSystem = starSys;
            starSys.visited = true;
            this.sceneName = starSys.name;
            this.sceneDirty = false;
            this.follow = false;
            toast("Back at " + starSys.name + " · just as you left it");
            civView.civ = this.civ;
            civView.onSystemLoaded();
            if (this.coop != null && !this.startingCoop) this.coop.onEnterSystem(starSys.index);
        } else {
            starSys.saved = null;
            loadSystem(starSys);
        }
        int iInsertArrivals = insertArrivals(starSys, 0.0d, 0.0d);
        if (iInsertArrivals > 0) {
            toast(iInsertArrivals + (iInsertArrivals == 1 ? " visitor" : " visitors") + " from interstellar space arrived while you were away");
        }
    }

    void forgetSystem(Galaxy.StarSys starSys) {
        starSys.saved = null;
        starSys.livePlanets.clear();
        starSys.liveKind = null;
        if (this.currentSlot >= 0) {
            String str = "syslist." + this.currentSlot;
            StringBuilder sb = new StringBuilder();
            for (String str2 : prefs().getString(str, "").split(",")) {
                if (str2.length() > 0 && !str2.equals("" + starSys.index)) {
                    if (sb.length() > 0) {
                        sb.append(',');
                    }
                    sb.append(str2);
                }
            }
            prefs().edit().remove("sys." + this.currentSlot + "." + starSys.index).putString(str, sb.toString()).apply();
        }
    }

    void deleteSlot(int i) {
        prefs().delete(i);
        for (int size = this.slots.size() - 1; size >= 0; size--) {
            if (this.slots.get(size).id == i) {
                this.slots.remove(size);
            }
        }
        if (this.currentSlot == i) {
            this.currentSlot = -1;
        }
    }

    String liveBodiesText() {
        StringBuilder sb = new StringBuilder();
        for (Body b : this.bodies) {
            if (b.craft == 0 && b.alive) sb.append(bodyLine(b)).append('\n');
        }
        return sb.toString();
    }

    String wrapSavedSystem(Galaxy.StarSys st, double simT, String bodyLines) {
        int sp = this.civ != null ? CIV_SPEED_DEFAULT : 6;
        double spd = this.civ != null ? CIV_SPEEDS[CIV_SPEED_DEFAULT] : SPEEDS[6];
        return "v1\t" + simT + "\t0\t0\t1\t" + esc(st.name) + "\t" + sp + "\t" + spd + "\n" + bodyLines;
    }

    String snapshot() {
        StringBuilder sb = new StringBuilder();
        sb.append("v1\t").append(this.simTime).append('\t').append(this.camX).append('\t').append(this.camY).append('\t').append(this.zoom).append('\t').append(esc(this.sceneName)).append('\t').append(this.speedIdx).append('\t').append(speed()).append('\n');
        Iterator<Body> it = this.bodies.iterator();
        while (it.hasNext()) {
            Body sbody = it.next();
            if (sbody.craft == 0 && sbody.alive) {
                sb.append(bodyLine(sbody)).append('\n');
            }
        }
        return sb.toString();
    }

    static String bodyLine(Body body) {
        return esc(body.name) + "\t" + body.x + "\t" + body.y + "\t" + body.vx + "\t" + body.vy + "\t" + body.m + "\t" + body.color + "\t" + ((body.debris ? 4 : 0) | (body.moon ? 2 : 0) | (body.star ? 1 : 0) | (body.rings ? 8 : 0) | (body.accretes ? 16 : 0) | (body.magnetar ? 32 : 0) | (body.hybrid ? 64 : 0)) + "\t" + body.ptype + "\t" + body.stype + "\t" + body.k + "\t" + body.seed + "\t" + Materials.save(body)
                + "\t" + body.impactor + "\t" + body.surf + "\t" + body.flare + "\t" + body.feed;
    }

    static Body parseBodyLine(String str) {
        try {
            String[] strArrSplit = str.split("\t", -1);
            if (strArrSplit.length < 12) {
                return null;
            }
            int i = Integer.parseInt(strArrSplit[7]);
            Body body = new Body(strArrSplit[0], Double.parseDouble(strArrSplit[1]), Double.parseDouble(strArrSplit[2]), Double.parseDouble(strArrSplit[3]), Double.parseDouble(strArrSplit[4]), Double.parseDouble(strArrSplit[5]), Integer.parseInt(strArrSplit[6]), (i & 1) != 0);
            body.moon = (i & 2) != 0;
            body.debris = (i & 4) != 0;
            body.rings = (i & 8) != 0;
            body.accretes = (i & 16) != 0;
            body.magnetar = (i & 32) != 0;
            body.hybrid = (i & 64) != 0; // older builds ignore this bit
            body.ptype = Integer.parseInt(strArrSplit[8]);
            body.stype = Integer.parseInt(strArrSplit[9]);
            body.k = Double.parseDouble(strArrSplit[10]);
            body.seed = Long.parseLong(strArrSplit[11]);
            if (strArrSplit.length > 12) body.comp = Materials.load(strArrSplit[12]);
            if (strArrSplit.length > 13 && strArrSplit[13].length() > 0) body.impactor = Integer.parseInt(strArrSplit[13]);
            if (strArrSplit.length > 14 && strArrSplit[14].length() > 0) body.surf = Integer.parseInt(strArrSplit[14]);
            if (strArrSplit.length > 15 && strArrSplit[15].length() > 0) body.flare = Float.parseFloat(strArrSplit[15]);
            if (strArrSplit.length > 16 && strArrSplit[16].length() > 0) body.feed = Float.parseFloat(strArrSplit[16]);
            body.updateRadius();
            body.event = null;
            body.look = null;
            if (Double.isNaN(body.x) || Double.isNaN(body.vx)) {
                return null;
            }
            return body;
        } catch (RuntimeException e) {
            return null;
        }
    }

    static ArrayList<Body> parseBodies(String str) {
        if (str == null || !str.startsWith("v1")) {
            return null;
        }
        try {
            String[] strArrSplit = str.split("\n");
            ArrayList<Body> arrayList = new ArrayList<>();
            for (int i = 1; i < strArrSplit.length; i++) {
                Body bodyLine = parseBodyLine(strArrSplit[i]);
                if (bodyLine != null) {
                    arrayList.add(bodyLine);
                }
            }
            return arrayList;
        } catch (RuntimeException e) {
            return null;
        }
    }

    boolean restore(String str) {
        ArrayList<Body> bodies = parseBodies(str);
        if (bodies == null || bodies.isEmpty()) {
            return false;
        }
        try {
            String[] strArrSplit = str.substring(0, str.indexOf(10)).split("\t", -1);
            clearScene();
            this.bodies.addAll(bodies);
            this.simTime = Double.parseDouble(strArrSplit[1]);
            this.camX = Double.parseDouble(strArrSplit[2]);
            this.camY = Double.parseDouble(strArrSplit[3]);
            this.zoom = clamp(Double.parseDouble(strArrSplit[4]), 0.02d, 300.0d);
            this.sceneName = strArrSplit[5];
            double[] tab = this.civ != null ? CIV_SPEEDS : SPEEDS;
            if (strArrSplit.length > 7) {
                // saved as days per second: pick the closest entry of the active table
                double want = Double.parseDouble(strArrSplit[7]);
                int best = 0;
                for (int k = 1; k < tab.length; k++) if (Math.abs(tab[k] - want) < Math.abs(tab[best] - want)) best = k;
                this.speedIdx = best;
            } else {
                this.speedIdx = this.civ != null ? CIV_SPEED_DEFAULT : (int) clamp(Integer.parseInt(strArrSplit[6]), 0.0d, SPEEDS.length - 1);
            }
            return true;
        } catch (RuntimeException e) {
            return false;
        }
    }

    static final String OLD_SAVE = "Older save - conversion required";
    int upgradeSlot = -1;
    static final int U_UPGRADE_YES = 588, U_UPGRADE_NO = 569;

    /** a civilization save written by this version of the game */
    static boolean oldSaveOk(String civText) {
        return Civ.isCurrent(civText); // civ23 and civ24 open as they are (Civ.DIRECT_TAGS)
    }

    void confirmUpgrade() {
        int i = upgradeSlot;
        upgradeSlot = -1;
        if (i < 0) return;
        String original = prefs().getString("civ." + i, null);
        Civ converted = Civ.upgrade(original);
        SlotInfo slot = slotById(i);
        if (converted == null || slot == null || converted.homeSys >= slot.n) {
            toast("Conversion failed. Your original save is unchanged.");
            return;
        }
        android.content.SharedPreferences.Editor edit = prefs().edit();
        // Preserve the earliest source save for future migrations; also store a per-version snapshot.
        if (!prefs().contains("civ.backup." + i)) edit.putString("civ.backup." + i, original);
        int legacyVersion = Civ.upgradeVersion(original);
        if (legacyVersion > 0) edit.putString("civ.backup.v" + legacyVersion + "." + i, original);
        // Keep the original orbit state too, so a legacy conversion can always be reviewed.
        if (!prefs().contains("state.backup." + i))
            edit.putString("state.backup." + i, prefs().getString("state." + i, ""));
        edit.putFloat("orbit.rate." + i, (float) LEGACY_PHYS_MUL);
        if (!edit.putString("civ." + i, converted.save()).commit()) {
            toast("Could not save conversion");
            return;
        }
        slot.old = false;
        openSlot(i, null);
    }

    /** the galaxy whose mods aren't all here, or null, and what is wrong with them */
    String modsMissingFor;
    static final int ST_NOTE = 97;
    java.util.List<String> modsMissing = new ArrayList<>();
    static final int U_MISSING_MODS = 12910, U_MISSING_CLOSE = 12911;

    /** a galaxy made with mods only opens with them: without, what they brought would be lost at the next save */
    private boolean modsInTheWay(SlotInfo s) {
        net.notaglitch.SolarSim.mods.ModManager mm = net.notaglitch.SolarSim.mods.ModManager.get();
        java.util.List<String> why = mm != null ? mm.problemsForSlot(s.id) : new ArrayList<>();
        if (mm == null && !prefs().getString("mods.slot." + s.id, "").isEmpty()) why.add("It was made with mods, which can't be used here");
        modsMissing = why;
        modsMissingFor = why.isEmpty() ? null : s.name;
        return modsMissingFor != null;
    }

    private void drawMissingMods(Canvas canvas) {
        uiN = 0;
        int n = Math.min(5, modsMissing.size());
        float wide = Math.min(getWidth() - 24 * dp, 620 * dp), x = (getWidth() - wide) / 2, high = (132 + 34 * n) * dp, y = (getHeight() - high) / 2;
        btn(0, ST_PANEL, 0, null, false, x, y, x + wide, y + high);
        btn(0, ST_NOTE, 0, (modsMissingFor.trim().isEmpty() ? "This galaxy" : "\u201c" + modsMissingFor + "\u201d") + " needs its mods", false, x + 8 * dp, y + 8 * dp, x + wide - 8 * dp, y + 52 * dp);
        for (int k = 0; k < n; k++) {
            String line = k == 4 && modsMissing.size() > 5 ? "and " + (modsMissing.size() - 4) + " more" : modsMissing.get(k);
            btn(0, ST_NOTE, 0, line, false, x + 8 * dp, y + (52 + 34 * k) * dp, x + wide - 8 * dp, y + (86 + 34 * k) * dp);
        }
        float top = y + high - 68 * dp;
        boolean mods = net.notaglitch.SolarSim.mods.ModManager.get() != null;
        if (mods) btn(U_MISSING_MODS, 11, 2, "Mods", true, x + 8 * dp, top, x + wide / 2 - 4 * dp, top + 56 * dp);
        btn(U_MISSING_CLOSE, 11, U_GAL_BACK, "Close", false, mods ? x + wide / 2 + 4 * dp : x + 8 * dp, top, x + wide - 8 * dp, top + 56 * dp);
        for (int k = 0; k < uiN; k++) drawBtn(canvas, ui.get(k));
    }

    void loadSlot(int i) {
        SlotInfo slotInfoSlotById = slotById(i);
        if (slotInfoSlotById != null && modsInTheWay(slotInfoSlotById)) return;
        if (slotInfoSlotById != null && slotInfoSlotById.old) {
            if (!Civ.canUpgrade(prefs().getString("civ." + i, null))) {
                toast("This save format is not supported for conversion");
                return;
            }
            upgradeSlot = i;
            return;
        }
        if (slotInfoSlotById != null) {
            leaveCoop();
            multiplayerGuest = false;
            this.galaxy = builtGalaxy != null ? builtGalaxy : slotGalaxy(slotInfoSlotById);
            revealSavedPockets(prefs().getString("gstate." + i, null)); // uncovered stars exist before their visits and saved states load
            for (String str : slotInfoSlotById.visited.split(",")) {
                try {
                    if (str.length() > 0) {
                        this.galaxy.systems.get(Integer.parseInt(str)).visited = true;
                    }
                } catch (RuntimeException e) {
                }
            }
            this.lifeOnly = slotInfoSlotById.lifeOnly;
            this.guide = Guide.load(prefs().getString("guide." + i, null));
            String civStr = prefs().getString("civ." + i, null);
            this.civ = civStr != null ? Civ.load(civStr) : null;
            if (this.civ != null) {
                String modStateJson = prefs().getString("civ.mods." + i, null);
                if (modStateJson != null) {
                    this.civ.modState.load(modStateJson);
                }
            }
            net.notaglitch.SolarSim.mods.ModManager _mmLoad = net.notaglitch.SolarSim.mods.ModManager.get();
            if (_mmLoad != null) {
                java.util.List<String> _missing = _mmLoad.activateForWorldSlot(i);
                if (!_missing.isEmpty()) toast("Missing world mods: " + String.join(", ", _missing));
                if (this.civ != null) {
                    modsLoaded();
                }
            }
            civView.civ = this.civ;
            civView.wonShown = this.civ != null && this.civ.won;
            civView.overlay = 0;
            if (this.civ != null && this.civ.homeSys >= 0 && this.civ.homeSys < this.galaxy.systems.size()) {
                CivView.ensureHome(this.galaxy.systems.get(this.civ.homeSys), this.civ.homeBody, this.civ.species, this.civ.homeType);
            } else if (this.civ == null) {
                CivView.ensureHome(homeSystem(), null, Civ.SP_TERRESTRIAL); // creative galaxies get the same home system as a civilization
            }
            for (String str2 : prefs().getString("syslist." + i, "").split(",")) {
                try {
                    if (str2.length() != 0) {
                        Galaxy.StarSys starSys = this.galaxy.systems.get(Integer.parseInt(str2));
                        starSys.saved = prefs().getString("sys." + i + "." + str2, null);
                        if (starSys.saved != null) {
                            summarize(starSys);
                        }
                    }
                } catch (RuntimeException e2) {
                }
            }
            loadGalState(prefs().getString("gstate." + i, null));
            seedDice(); // a loaded game rolls on from its own clock
            this.currentSystem = (slotInfoSlotById.current < 0 || slotInfoSlotById.current >= this.galaxy.systems.size()) ? null : this.galaxy.systems.get(slotInfoSlotById.current);
            this.currentSlot = i;
            // A world converted before this repair also needs a pre-physics-adjustment backup.
            if (Civ.canUpgrade(prefs().getString("civ.backup." + i, null))
                    && !prefs().contains("state.backup." + i)) {
                String oldState = prefs().getString("state." + i, null);
                if (oldState != null) prefs().edit().putString("state.backup." + i, oldState).commit();
            }
            this.orbitRate = slotOrbitRate(prefs(), i);
            if (!restore(prefs().getString("state." + i, null))) {
                if (this.currentSystem != null) {
                    enterSystem(this.currentSystem);
                } else {
                    loadSystem(homeSystem());
                }
            } else {
                civView.onSystemLoaded();
            }
            this.sceneDirty = (this.currentSystem == null || this.currentSystem.saved == null) ? false : true;
            if (this.currentSystem != null) {
                this.currentSystem.visited = true;
            }
            this.gSel = null;
            this.galaxyOpen = false;
            this.screen = 0;
            prefs().edit().putInt("lastSlot", i).apply();
            toast("Welcome back to " + this.galaxy.name);
        }
    }

    /* JADX WARN: Code duplicated, block: B:10:0x002d  */
    /* JADX WARN: Code duplicated, block: B:17:? A[RETURN, SYNTHETIC] */
    Galaxy.StarSys homeSystem() {
        Galaxy.StarSys starSysRandomHabitable = this.galaxy.randomHabitable(new Random(this.galaxy.seed), null);
        if (starSysRandomHabitable != null) {
            return starSysRandomHabitable;
        }
        for (Galaxy.StarSys starSys : this.galaxy.systems) {
            if (starSys.kind == 2) {
                if (starSys == null) {
                    return this.galaxy.systems.get(0);
                }
                return starSys;
            }
        }
        return this.galaxy.systems.get(0);
    }

    void leaveCoop() {
        closeNativeMessages();
        nativeMessageSnapshot=new org.json.JSONObject();
        nativeMessageCurrent=new org.json.JSONObject();
        if (this.coop != null) {
            saveGame();
            boolean wasHost = this.coop.host();
            remoteCivilizationNames.clear();
            this.coop.end();
            net.notaglitch.SolarSim.mods.ModManager _mmLeave = net.notaglitch.SolarSim.mods.ModManager.get();
            if (_mmLeave != null) _mmLeave.unloadServerSessionMods();
            toast(wasHost ? "Stopped hosting. The host's galaxy is saved"
                    : "Disconnected. Only the host keeps the multiplayer save");
        }
    }

    /** Menu key opens an in-world dialog, rather than changing to the title. */
    void openGamePauseMenu() {
        if (screen != 0 || gamePauseMenu) return;
        cancelAim();
        menuOpen = false; // Powers menu must never catch the pause menu's taps.
        helpOpen = false;
        socialMenu = false;
        gamePauseWasPaused = paused;
        if (!hasLiveCoop()) paused = true; // Multiplayer time stays host-authoritative.
        gamePauseMenu = true;
        gamePausePlayers = false;
        gamePausePressed = -1;
        gamePauseRosterPage = 0;
    }

    void closeGamePauseMenu() {
        if (!gamePauseMenu) return;
        if (!hasLiveCoop()) paused = gamePauseWasPaused;
        gamePauseMenu = false;
        gamePausePlayers = false;
        gamePausePressed = -1;
    }

    /** In a game the friends and messages popover opens only from the pause menu. */
    void openGameSocialFromPause() {
        closeGamePauseMenu();
        socialMenu = true;
        socialNagFirst = socialDiscordFirst = 0;
        nagShowSearch = nagShowInvitations = false;
    }

    /** Return to the in-game menu after opening the normal Options page. */
    void openGameOptionsFromPause() {
        closeGamePauseMenu();
        gamePauseReturnFromOptions = true;
        showCredits = false;
        showKeys = false;
        listScroll = 0;
        screen = 4;
    }

    /** whether this galaxy can have its own choice of mods: a saved one with a civilization */
    private boolean worldModsHere() {
        return modsAvailable() && this.currentSlot >= 0 && this.civ != null;
    }

    /** a mod's own row: this and its place in the list */
    private static final int PAUSE_MOD = 100;

    /** what each row of the pause menu does: the game's actions without those a mod hid, and mods' own above the last */
    private int[] gamePauseRows() {
        int n = vanillaPauseActions(), at = 0;
        int mods = ModScreen.present() ? modEntries("PAUSE").size() : 0;
        int[] rows = new int[n + mods];
        for (int i = 0; i < n; i++) {
            if (i == n - 1) for (int k = 0; k < mods; k++) rows[at++] = PAUSE_MOD + k;
            String item = gamePauseItem(i);
            if (item == null || !ModScreen.hidden(item)) rows[at++] = i;
        }
        return at == rows.length ? rows : java.util.Arrays.copyOf(rows, at);
    }

    /** the SDK's name for one of the game's own actions, or null */
    private String gamePauseItem(int action) {
        boolean live = hasLiveCoop();
        if (action == 0) return "PAUSE_RESUME";
        if (action == 1) return "PAUSE_GALAXY";
        if (action == vanillaPauseActions() - 1) return "PAUSE_EXIT";
        if (action == (live ? 3 : 2)) return "PAUSE_SOCIAL";
        if (action == (live ? 4 : 3)) return "PAUSE_OPTIONS";
        return !live && action == 4 ? "PAUSE_MODS" : null;
    }

    int gamePauseActions() {
        return gamePauseRows().length;
    }

    private void gamePauseRow(int row) {
        int[] rows = gamePauseRows();
        if (row >= rows.length) return;
        if (rows[row] >= PAUSE_MOD) pressModEntry("PAUSE", rows[row] - PAUSE_MOD);
        else gamePauseAction(rows[row]);
    }

    private int vanillaPauseActions() {
        return !hasLiveCoop() ? (worldModsHere() ? 6 : 5) : coop.vsMode() ? 7 : 6;
    }

    private RectF gamePauseBounds() {
        int count = gamePauseActions();
        float ww = Math.min(getWidth() - 28.0f * dp, 432.0f * dp);
        float available = Math.max(1.0f, getHeight() - 24.0f * dp);
        float rowHeight = Math.min(50.0f * dp, Math.max(24.0f * dp,
                (available - 112.0f * dp - (count - 1) * 7.0f * dp) / count));
        float hh = 112.0f * dp + count * rowHeight + (count - 1) * 7.0f * dp;
        return new RectF((getWidth() - ww) / 2.0f, (getHeight() - hh) / 2.0f,
                (getWidth() + ww) / 2.0f, (getHeight() + hh) / 2.0f);
    }

    RectF gamePauseActionBounds(int action) {
        RectF panel = gamePauseBounds();
        int count = gamePauseActions();
        float rowHeight = (panel.height() - 112.0f * dp - (count - 1) * 7.0f * dp) / count;
        float y = panel.top + 84.0f * dp + action * (rowHeight + 7.0f * dp);
        return new RectF(panel.left + 20.0f * dp, y,
                panel.right - 20.0f * dp, y + rowHeight);
    }

    private String gamePauseActionLabel(int action) {
        if (!hasLiveCoop()) {
            switch(action) {
                case 0: return "Back to Game";
                case 1: return "Galaxy Map";
                case 2: return "Friends & Messages";
                case 3: return "Options";
                case 4: return worldModsHere() ? "Mods in this galaxy" : "Save & Quit to Title";
                case 5: return "Save & Quit to Title";
                default: return "";
            }
        }
        switch(action) {
            case 0: return "Back to Game";
            case 1: return "Galaxy Map";
            case 2: return coop.vsMode() ? "Players & Alliances" : "Players";
            case 3: return "Friends & Messages";
            case 4: return "Options";
            case 5: return coop.vsMode() ? "VS Spawn Placement: " + (allowVsNearbySpawns() ? "Friends Can Start Nearby" : "Nobody Nearby") : "Disconnect";
            case 6: return "Disconnect";
            default: return "";
        }
    }

    /** Keep the multiplayer roster on top of the world, including server-managed players. */
    private int gamePauseRosterPageSize() {
        return Math.max(3,Math.min(8,(int)((getHeight() / dp - 230.0f) / 29.0f)));
    }

    private RectF gamePauseRosterBounds() {
        float ww = Math.min(getWidth()-28.0f*dp,432.0f*dp);
        // Leave room between the final player entry and the navigation buttons.
        float hh = (200.0f+gamePauseRosterPageSize()*29.0f)*dp;
        hh = Math.min(hh,getHeight()-24.0f*dp);
        return new RectF((getWidth()-ww)/2.0f,(getHeight()-hh)/2.0f,
                (getWidth()+ww)/2.0f,(getHeight()+hh)/2.0f);
    }

    /** the server code as the player lists show it: ###-### until the eye is tapped */
    String serverCodeText() {
        Net n=coop==null?null:coop.net;
        if(n==null) return "";
        String code=n.shareCode(), wifi=n.wifiCode();
        if(!codeShown) {code=Net.maskCode(code);wifi=Net.maskCode(wifi);}
        return code+(wifi.isEmpty()?"":"  ·  Wi-Fi "+wifi);
    }

    /** 0 back, 1 previous page, 2 next page, 3 the eye that shows or hides the server code */
    RectF gamePauseRosterButton(int action) {
        RectF panel=gamePauseRosterBounds();
        if(action==3) return new RectF(panel.right-56.0f*dp,panel.top+68.0f*dp,panel.right-20.0f*dp,panel.top+104.0f*dp);
        float gap=8.0f*dp, pad=20.0f*dp;
        float buttonWidth=(panel.width()-pad*2.0f-gap*2.0f)/3.0f;
        float left=panel.left+pad+action*(buttonWidth+gap);
        return new RectF(left,panel.bottom-58.0f*dp,left+buttonWidth,panel.bottom-15.0f*dp);
    }

    private static String gamePausePlayerName(String rosterLine) {
        if (rosterLine==null) return "Unknown player";
        String name=rosterLine.substring(Math.min(rosterLine.length(),rosterLine.indexOf('\t')+1)).trim();
        if(name.isEmpty()) return "Unknown player";
        return name.length()>40 ? name.substring(0,40)+"..." : name;
    }

    void gamePauseAction(int action) {
        boolean multiplayer=hasLiveCoop();
        if(gamePausePlayers) {
            java.util.List<String> players=multiplayer && coop.net!=null
                    ? coop.net.roster():java.util.Collections.emptyList();
            int maxPage=Math.max(0,(players.size()-1)/gamePauseRosterPageSize());
            if(action==3) codeShown=!codeShown;
            if(action==0) gamePausePlayers=false;
            if(action==1) gamePauseRosterPage=Math.max(0,gamePauseRosterPage-1);
            if(action==2) gamePauseRosterPage=Math.min(maxPage,gamePauseRosterPage+1);
            return;
        }
        switch(action) {
            case 0:
                closeGamePauseMenu();
                break;
            case 1:
                closeGamePauseMenu();
                if(galaxy!=null) openGalaxy();
                else toast("Start or load a galaxy first");
                break;
            case 2:
                if(multiplayer) {
                    codeShown=false;
                    gamePausePlayers=true;
                    gamePauseRosterPage=0;
                } else openGameSocialFromPause();
                break;
            case 3:
                if(multiplayer) openGameSocialFromPause();
                else openGameOptionsFromPause();
                break;
            case 4:
                if(multiplayer) openGameOptionsFromPause();
                else if(worldModsHere()) openWorldMods();
                else {
                    closeGamePauseMenu();
                    openTitleMenu(); // Saves singleplayer, including the existing slot.
                }
                break;
            case 5:
            case 6:
                if(!multiplayer) {
                    closeGamePauseMenu();
                    openTitleMenu(); // Saves singleplayer, including the existing slot.
                }
                else if(multiplayer && action==5 && coop.vsMode()) toggleVsNearbySpawns();
                else if(multiplayer) {
                    closeGamePauseMenu();
                    leaveCoop();
                    openTitleMenu(); // Explicit disconnect, never an implicit save reset.
                }
                break;
        }
    }

    /** The pause menu owns all touch input; taps cannot fire a button behind it. */
    boolean gamePauseTouch(MotionEvent e) {
        float x=e.getX(),y=e.getY();
        switch(e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN: {
                gamePausePressed=-1;
                int count=gamePausePlayers?4:gamePauseActions();
                for(int i=0;i<count;i++) {
                    RectF rect=gamePausePlayers?gamePauseRosterButton(i):gamePauseActionBounds(i);
                    if(rect.contains(x,y)) {gamePausePressed=i;break;}
                }
                return true;
            }
            case MotionEvent.ACTION_UP: {
                int pressed=gamePausePressed;
                gamePausePressed=-1;
                if(pressed>=0) {
                    RectF rect=gamePausePlayers?gamePauseRosterButton(pressed):gamePauseActionBounds(pressed);
                    if(rect.contains(x,y)) {
                        if(gamePausePlayers) gamePauseAction(pressed);
                        else gamePauseRow(pressed);
                    }
                }
                return true;
            }
            case MotionEvent.ACTION_CANCEL: gamePausePressed=-1;return true;
            default: return true;
        }
    }

    private void drawGamePauseMenu(Canvas canvas) {
        paint.setShader(null);
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(0xBD04050F);
        fillScreen(canvas, paint);
        if(gamePausePlayers) {
            drawGamePausePlayers(canvas);
            return;
        }
        boolean multiplayer=hasLiveCoop();
        RectF rect=gamePauseBounds();
        panel(canvas,rect,16.0f*dp,SolarSimTheme.SURFACE);
        text.setTextAlign(Paint.Align.CENTER);
        text.setFakeBoldText(true);
        text.setColor(SolarSimTheme.TEXT);
        text.setTextSize(24.0f*dp);
        canvas.drawText(multiplayer?"MULTIPLAYER":"GAME PAUSED",
                rect.centerX(),rect.top+34.0f*dp,text);
        text.setFakeBoldText(false);
        text.setColor(SolarSimTheme.SECONDARY_TEXT);
        String subtitle=multiplayer
                ? "The server continues running while this menu is open"
                : "Your galaxy is paused until you resume";
        fitText(subtitle,rect.width()-36.0f*dp,12.0f*dp);
        canvas.drawText(subtitle,rect.centerX(),rect.top+57.0f*dp,text);
        paint.setColor(SolarSimTheme.BORDER);
        canvas.drawRect(rect.left+20.0f*dp,rect.top+69.0f*dp,
                rect.right-20.0f*dp,rect.top+70.0f*dp,paint);
        int[] rows=gamePauseRows();
        java.util.List<ModScreen.Entry> modRows=modEntries("PAUSE");
        for(int i=0;i<rows.length;i++) {
            RectF button=gamePauseActionBounds(i);
            boolean emphasis=i==0;
            boolean exit=i==rows.length-1;
            paint.setColor(emphasis?SolarSimTheme.SOLAR:SolarSimTheme.CARD);
            if(emphasis) paint.setShader(SolarSimTheme.primary(
                    button.left,button.top,button.right,button.bottom));
            canvas.drawRoundRect(button,12.0f*dp,12.0f*dp,paint);
            paint.setShader(null);
            if(!emphasis) {
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth(1.0f*dp);
                paint.setColor(exit?SolarSimTheme.SOLAR:SolarSimTheme.BORDER);
                canvas.drawRoundRect(button,12.0f*dp,12.0f*dp,paint);
                paint.setStyle(Paint.Style.FILL);
            }
            text.setColor(emphasis?SolarSimTheme.NAVY:
                    exit?SolarSimTheme.SOLAR_LIGHT:SolarSimTheme.TEXT);
            text.setFakeBoldText(emphasis);
            text.setTextAlign(Paint.Align.CENTER);
            String label=rows[i]<PAUSE_MOD?gamePauseActionLabel(rows[i]):rows[i]-PAUSE_MOD<modRows.size()?modRows.get(rows[i]-PAUSE_MOD).label():"";
            label=fitLine(label,button.width()-20.0f*dp,15.0f*dp);
            canvas.drawText(label,button.centerX(),button.centerY()+text.getTextSize()*0.35f,text);
        }
        text.setFakeBoldText(false);
    }

    /** the button that shows or hides the server code: an eye, struck through while the code is showing (tap to hide) */
    private void drawCodeEye(Canvas canvas,RectF r) {
        float cx=r.centerX(),cy=r.centerY(),radius=Math.min(r.width(),r.height())/2.0f;
        paint.setShader(null);
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(SolarSimTheme.CARD);
        canvas.drawCircle(cx,cy,radius,paint);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(1.0f*dp);
        paint.setColor(codeShown?SolarSimTheme.SOLAR:SolarSimTheme.BORDER);
        canvas.drawCircle(cx,cy,radius,paint);
        int col=codeShown?SolarSimTheme.SOLAR_LIGHT:SolarSimTheme.TEXT;
        icons.draw(canvas,16,cx,cy,radius*0.5f,col);
        if(codeShown) {
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(1.8f*dp);
            paint.setColor(col);
            canvas.drawLine(cx-radius*0.5f,cy+radius*0.5f,cx+radius*0.5f,cy-radius*0.5f,paint);
        }
        paint.setStyle(Paint.Style.FILL);
    }

    private void drawGamePausePlayers(Canvas canvas) {
        RectF rect=gamePauseRosterBounds();
        paint.setStyle(Paint.Style.FILL);
        panel(canvas,rect,16.0f*dp,SolarSimTheme.SURFACE);
        text.setTextAlign(Paint.Align.CENTER);
        text.setFakeBoldText(true);
        text.setColor(SolarSimTheme.TEXT);
        text.setTextSize(21.0f*dp);
        canvas.drawText(coop!=null && coop.vsMode()?"PLAYERS & ALLIANCES":"CONNECTED PLAYERS",
                rect.centerX(),rect.top+32.0f*dp,text);
        text.setFakeBoldText(false);
        java.util.List<String> players=coop!=null&&coop.net!=null
                ? coop.net.roster():java.util.Collections.emptyList();
        int count=players.size(),size=gamePauseRosterPageSize();
        int maxPage=Math.max(0,(count-1)/size);
        gamePauseRosterPage=Math.min(gamePauseRosterPage,maxPage);
        text.setColor(SolarSimTheme.SECONDARY_TEXT);
        text.setTextSize(12.0f*dp);
        canvas.drawText(count+" online   ·   Page "+(gamePauseRosterPage+1)+"/"+(maxPage+1),
                rect.centerX(),rect.top+54.0f*dp,text);
        paint.setColor(SolarSimTheme.BORDER);
        canvas.drawRect(rect.left+20.0f*dp,rect.top+63.0f*dp,
                rect.right-20.0f*dp,rect.top+64.0f*dp,paint);
        RectF eye=gamePauseRosterButton(3);
        text.setTextAlign(Paint.Align.LEFT);
        text.setColor(SolarSimTheme.SECONDARY_TEXT);
        text.setTextSize(13.0f*dp);
        float codeY=eye.centerY()+5.0f*dp, codeLeft=rect.left+24.0f*dp;
        canvas.drawText("Server code",codeLeft,codeY,text);
        codeLeft+=text.measureText("Server code")+14.0f*dp;
        String codeText=serverCodeText();
        if(codeText.isEmpty()) codeText="Not ready yet";
        text.setTextAlign(Paint.Align.RIGHT);
        text.setFakeBoldText(true);
        text.setColor(codeShown?SolarSimTheme.SOLAR_LIGHT:SolarSimTheme.TEXT);
        fitText(codeText,eye.left-12.0f*dp-codeLeft,16.0f*dp);
        canvas.drawText(codeText,eye.left-12.0f*dp,codeY,text);
        text.setFakeBoldText(false);
        drawCodeEye(canvas,eye);
        text.setTextAlign(Paint.Align.LEFT);
        if(count==0) {
            text.setColor(SolarSimTheme.MUTED_TEXT);
            text.setTextSize(14.0f*dp);
            canvas.drawText("Waiting for the server's player list...",
                    rect.left+24.0f*dp,rect.top+138.0f*dp,text);
        } else {
            for(int i=gamePauseRosterPage*size;i<Math.min(count,(gamePauseRosterPage+1)*size);i++) {
                float y=rect.top+(136.0f+(i%size)*29.0f)*dp;
                text.setColor(SolarSimTheme.TEXT);
                String label=gamePausePlayerName(players.get(i));
                fitText(label,rect.width()-48.0f*dp,14.0f*dp);
                canvas.drawText(label,rect.left+24.0f*dp,y,text);
            }
        }
        for(int i=0;i<3;i++) {
            RectF button=gamePauseRosterButton(i);
            paint.setColor(i==0?SolarSimTheme.SOLAR:SolarSimTheme.CARD);
            if(i==0) paint.setShader(SolarSimTheme.primary(
                    button.left,button.top,button.right,button.bottom));
            canvas.drawRoundRect(button,12.0f*dp,12.0f*dp,paint);
            paint.setShader(null);
            if(i!=0) {
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth(1.0f*dp);
                paint.setColor(SolarSimTheme.BORDER);
                canvas.drawRoundRect(button,12.0f*dp,12.0f*dp,paint);
                paint.setStyle(Paint.Style.FILL);
            }
            text.setTextAlign(Paint.Align.CENTER);
            text.setColor(i==0?SolarSimTheme.NAVY:SolarSimTheme.TEXT);
            String label=i==0?"Back":i==1?"Previous":"Next";
            fitText(label,button.width()-10.0f*dp,13.0f*dp);
            canvas.drawText(label,button.centerX(),button.centerY()+text.getTextSize()*0.35f,text);
        }
    }

    void openTitleMenu() {
        closeGamePauseMenu();
        gamePauseReturnFromOptions = false;
        saveGame();
        cancelAim();
        this.wellActive = false;
        this.windStar = null;
        this.galaxyOpen = false;
        this.menuOpen = false;
        this.helpOpen = false;
        this.newChoice = this.singleMenu = this.multiMenu = this.hostMenu = this.serverMenu = this.rosterMenu = this.relayMenu = this.addressMenu = false;
        this.screen = 1;
        refreshSlots();
        if (hasLiveCoop()) {
            toast(this.coop.host()
                    ? "Co-op room stays open · tap Continue Co-op to return"
                    : "Still in co-op · tap Continue Co-op to return");
        }
    }

    void toTitle() {
        leaveCoop();
        openTitleMenu();
    }

    public boolean onBack() {
        if (worldLoad != null) { // joining can be called off; a galaxy of one's own is open in a moment
            if (worldLoad.joining && coop != null) {
                coop.end();
                toast("Stopped joining");
            }
            return true;
        }
        if (modsUi.open) { modsUi.close(); return true; }
        if (bench.running) { bench.cancel(this); return true; }
        if (bench.showingResults()) { bench.dismiss(); return true; }
        if (prompt != null) { prompt.cancel(); return true; }
        if (commanderView.open) { commanderView.back(); return true; }
        if(nativeMessagesOpen) {closeNativeMessages();return true;}
        if (ModScreen.surfaceBack()) return true;
        if (screen == 0 && gamePauseMenu) {
            if(gamePausePlayers) gamePausePlayers=false;
            else closeGamePauseMenu();
            return true;
        }
        if (modsMissingFor != null) { modsMissingFor = null; return true; }
        if (upgradeSlot >= 0) { upgradeSlot = -1; return true; }
        if (this.screen == 0) {
            if (ModScreen.back()) return true;
            if (this.socialMenu) { // it came from the pause menu: back goes back there
                this.socialMenu = false;
                openGamePauseMenu();
                return true;
            }
            if (civActive() && civView.hub.floatingChatOpen) {
                civView.hub.setChatOpen(false);
                return true;
            }
            if (this.helpOpen) {
                this.helpOpen = false;
                return true;
            }
            if (this.menuOpen) {
                this.menuOpen = false;
                return true;
            }
            if (this.galaxyOpen && civActive() && civView.picker.open()) {
                civView.picker.close();
                return true;
            }
            if (this.galaxyOpen) {
                this.galaxyOpen = false;
                return true;
            }
            if (civActive() && civView.onBack()) {
                return true;
            }
            openGamePauseMenu();
            return true;
        }
        if (this.screen == 2) {
            this.screen = this.createBack;
            return true;
        }
        if (this.screen == 1) {
            if (this.socialMenu) {
                this.socialMenu = false;
                return true;
            }
            if (this.vsSetup) {
                cancelVsSetup();
                return true;
            }
            if (this.rosterMenu) {
                if (this.diplomacyTarget >= 0) this.diplomacyTarget = -1;
                else this.rosterMenu = false;
                return true;
            }
            if (this.addressMenu) {
                this.addressMenu = false;
                return true;
            }
            if (this.relayMenu) {
                this.relayMenu = false;
                return true;
            }
            if (this.serverMenu || this.hostMenu) {
                this.serverMenu = this.hostMenu = false;
                return true;
            }
            if (this.multiMenu) {
                this.multiMenu = false;
                return true;
            }
            if (this.singleMenu) {
                this.singleMenu = false;
                return true;
            }
            if (this.newChoice) {
                this.newChoice = false;
                return true;
            }
            return false;
        }
        if (this.screen == 3 && cloud.back()) return true;
        if (this.screen == SCREEN_GUIDE) {
            this.screen = 0;
            return true;
        }
        if (this.screen == 4 && this.showAchievementsBrowser) {
            this.showAchievementsBrowser = false;
            this.listScroll = 0.0f;
            this.screen = this.achReturnScreen;
            return true;
        }
        if (this.screen == 4 && (this.showCredits || this.showKeys || this.showPlatformSignIn)) {
            boolean backToAch = this.showPlatformSignIn && this.returnToAchBrowser;
            this.showCredits = this.showKeys = this.showPlatformSignIn = false;
            this.returnToAchBrowser = false;
            this.listScroll = 0.0f;
            if (backToAch) {
                this.showAchievementsBrowser = true;
                return true;
            }
            if (this.platformSubFromTitle) {
                this.platformSubFromTitle = false;
                this.screen = 1;
            }
            return true;
        }
        if (this.screen == 4 && gamePauseReturnFromOptions) {
            gamePauseReturnFromOptions=false;
            screen=0;
            openGamePauseMenu();
            return true;
        }
        this.screen = 1;
        return true;
    }

    /** the create screen makes a creative galaxy (all sandbox tools, no civilization) when opened from Sandbox play */
    boolean createCreative;

    void openCreate() {
        this.createCreative = this.screen == 0 && this.civ == null;
        this.createBack = this.screen == 0 ? 0 : 1;
        if (this.screen == 0) {
            saveGame();
        }
        this.galaxyOpen = false;
        boolean fromTitle = this.screen == 1;
        this.screen = 2;
        readCreateSpecies();
        Random random = new Random();
        this.cName = Galaxy.randomName(random);
        this.cSeed = random.nextInt(999999) + 1;
        if (fromTitle && TitleGalaxy.seed != 0) { // from the title: start from the galaxy turning behind the menu
            this.cName = TitleGalaxy.name;
            this.cSeed = TitleGalaxy.seed;
            this.cType = TitleGalaxy.type;
        }
        this.cDirty = true;
        regenPreview();
    }

    /* JADX INFO: Access modifiers changed from: private */
    public void regenPreview() {
        this.cPreview = new Galaxy(this.cName, this.cSeed, this.cType, this.cStars, this.cHab, Galaxy.lanesArg(this.cLanes, Galaxy.HAZ_STEPS[this.cHaz]), Galaxy.GEN, createWorldGen());
        this.cDirty = false;
    }

    /** the game's dice (visitors, flares, star and great events, debris, names) are seeded from the galaxy and its clock,
     *  so a game plays out the same from the same start. Unseeded, each run rolled its own comets and debris, and the
     *  same start reached a transfer window days apart from one run to the next */
    void seedDice() {
        long s = (this.galaxy != null ? this.galaxy.seed : 0) * 0x9E3779B97F4A7C15L + Double.doubleToLongBits(this.galTime);
        this.rnd.setSeed(s);
        civView.seedDice(s);
    }

    void createGalaxy() {
        if (this.cDirty || this.cPreview == null) {
            regenPreview();
        }
        leaveCoop();
        saveGame();
        multiplayerGuest = false;
        this.galaxy = this.cPreview;
        this.cPreview = null;
        this.galTime = 0.0d;
        seedDice();
        this.rogues.clear();
        this.laneSys = null;
        int i = prefs().getInt("nextSlot", 1);
        prefs().edit().putInt("nextSlot", i + 1).apply();
        this.currentSlot = i;
        this.orbitRate = PHYS_MUL; // a new galaxy is not a converted legacy world
        this.lifeOnly = false;
        this.guide = new Guide(); // a new run starts a new guidebook
        net.notaglitch.SolarSim.mods.ModManager _mmNew = net.notaglitch.SolarSim.mods.ModManager.get();
        if (!this.createCreative && _mmNew != null) _mmNew.activateForWorldSlot(this.currentSlot);
        WorldGen coded = this.createCreative ? null : WorldGen.coded(this.galaxy); // what the mod's own code adds, once its mod runs
        if (coded != null && coded != this.galaxy.recipe) this.galaxy = this.galaxy.remade(coded);
        Galaxy.StarSys homeSys = homeSystem();
        if (this.createCreative) { // a separate creative galaxy: every sandbox tool, no civilization
            CivView.ensureHome(homeSys, null, Civ.SP_TERRESTRIAL); // same generation as a civilization galaxy: living homeworld, moons, sister world
            this.civ = null;
            civView.civ = null;
            this.speedIdx = 6;
            loadSystem(homeSys);
            this.screen = 0;
            this.follow = false;
            this.paused = false;
            saveGame();
            toast("Creative galaxy: every tool is yours, no civilization. Saved separately");
            return;
        }
        var selected = _mmNew == null || cCustomSpecies.isEmpty() ? null
                : _mmNew.registries().species().get(net.notaglitch.solarsim.api.ModId.of(cCustomSpecies)).orElse(null);
        Galaxy.Planet homePlanet = CivView.ensureHome(homeSys, null, this.cSpecies, Civ.homeTypeOf(selected));
        this.civ = Civ.found(homeSys.index, homeSys.name, homePlanet != null ? homePlanet.name : homeSys.name, homePlanet != null ? homePlanet.type : 10, this.cSpecies);
        this.civ.fog = !this.cReveal;
        if (!this.cRivals) this.civ.rivalsPlaced = true; // placed, and there are none
        this.civ.nativesOn = this.cNatives;
        this.civ.seen.add(homeSys.index);
        if (selected != null) this.civ.modState.customSpeciesId = cCustomSpecies;
        this.civ.commander = Commander.checked(createCommander(), this.civ.species, selected);
        ModPeople.coming(null); // its mods run now
        fitting.clear();
        if (_mmNew != null && !cMode.isEmpty()) {
            var mode = _mmNew.registries().gameModes().get(net.notaglitch.solarsim.api.ModId.of(cMode)).orElse(null);
            if (mode != null) GameModes.begin(this.civ, this.galaxy, mode);
        }
        civView.civ = this.civ;
        civView.wonShown = false;
        this.speedIdx = CIV_SPEED_DEFAULT;
        civView.overlay = 0;
        loadSystem(homeSys);
        this.screen = 0;
        this.follow = false;
        this.paused = false;
        Body hb = civView.find(this.civ.homeBody);
        if (hb != null) {
            this.selected = hb;
            this.follow = true;
            this.zoom = clamp((0.42d * Math.min(getWidth(), getHeight())) / Math.max(2.5d, civView.focusRadius(hb)), 0.02d, 300.0d);
        }
        saveGame();
        if (Homeland.on(this.civ)) {
            civView.map.place = "";
            civView.map.enter(null);
        } else toast("Your people await on " + this.civ.homeBody + ". Launch a station to begin");
        modsLoaded(true); // after the messages above: only the last few are kept
        if (this.hostNext) {
            this.hostNext = false;
            startHosting();
        }
    }

    void topBack(String str) {
        float width = getWidth();
        float f = 42.0f * this.dp;
        float f2 = 8.0f * this.dp;
        this.topBarH = 56.0f * this.dp;
        btn(0, 4, 0, null, false, 0.0f, 0.0f, width, this.topBarH);
        btn(U_S_BACK, 1, U_CHIP, str, false, f2, (this.topBarH - f) / 2.0f, f2 + f, (this.topBarH + f) / 2.0f);
    }

    /** a new player's start in a VS galaxy: a screen of its own, everything centred */
    void buildVsSetupUi() {
        this.uiN = 0;
        this.socialAvatarRect.setEmpty();
        float w = getWidth(), h = getHeight(), W = Math.min(w - 32 * dp, 480 * dp), x = (w - W) / 2;
        // heading, species row, its description, two choices, the last row: squeezed together on a short window
        float all = vsSetupHeight();
        float k = Math.min(1, (h - 16 * dp) / (all * dp)), gap = 10 * dp * k, row = 54 * dp * k;
        float y = (h - all * dp * k) / 2 + 92 * dp * k;
        String who = vsCommander();
        btn(U_T_VS_SPECIES, ST_COMMANDER, 0, who.isEmpty() ? "Your commander" : commanderLabel(who), false, x, y, x + W, y + row).sub = who.isEmpty() ? "Chosen once you're there" : "Your commander · " + Civ.SPECIES_NAMES[vsSpecies()];
        if (!vsModSpecies.isEmpty()) {
            y += row + gap;
            btn(U_T_VS_MOD_SPECIES, 0, 0, vsModSpeciesAt < 0 ? "Species: as your commander" : vsModSpecies.get(vsModSpeciesAt)[1], vsModSpeciesAt >= 0, x, y, x + W, y + row)
                    .sub = vsModSpeciesAt < 0 ? vsModSpecies.size() + " more from mods" : (vsModSpeciesAt + 1) + " of " + vsModSpecies.size() + " from mods";
        }
        y += row + 46 * dp * k;
        btn(U_T_VS_SPAWN_FRIEND, 0, 0, "Start: " + (vsSpawnFriend.isEmpty() ? "Anywhere" : "Near " + vsSpawnFriend), false, x, y, x + W, y + row)
                .sub = vsSpawnFriend.isEmpty() ? "Select to start near a friend instead" : "6–12 jumps away if they're online and allow it, otherwise anywhere";
        y += row + gap;
        btn(U_T_VS_SPAWN_ALLOW, 0, 0, "Friends can start near you: " + (allowVsNearbySpawns() ? "Yes" : "No"), false, x, y, x + W, y + row)
                .sub = "You can change this later in the pause menu";
        y += row + 18 * dp * k;
        float half = (W - gap) / 2;
        btn(U_T_VS_START, 0, 0, "Start civilization", true, x, y, x + half, y + row);
        btn(U_T_NEW_BACK, 0, 0, "Cancel", false, x + half + gap, y, x + W, y + row);
    }

    private static final int ST_COMMANDER = 9107;

    private String commanderLabel(String who) {
        String name = Looks.nameOf(who);
        if (!name.isEmpty()) return name;
        PeopleArt.Look k = shownCommander(who);
        if (k == null) return "Choose";
        var folk = ModPeople.def(k.people);
        return k.of != null ? "Custom" : folk != null ? folk.name() : PeopleArt.SUBS[k.kind].length > 1 ? PeopleArt.SUBS[k.kind][k.sub] : PeopleArt.KINDS[k.kind];
    }

    private String shownText;
    private PeopleArt.Look shown;

    /** read once, not for every frame */
    private PeopleArt.Look shownCommander(String who) {
        if (!who.equals(shownText)) { shown = Looks.read(who); shownText = who; }
        return shown;
    }

    static float commanderTime() { return System.nanoTime() / 1000000 % 3600000 / 1000f; }

    private float vsSetupHeight() { return vsModSpecies.isEmpty() ? 382 : 446; }

    void drawVsSetup(Canvas canvas) {
        buildVsSetupUi();
        float cx = getWidth() / 2f, W = this.ui.get(uiN - 1).r.right - this.ui.get(0).r.left;
        float k = Math.min(1, (getHeight() - 16 * dp) / (vsSetupHeight() * dp)), top = this.ui.get(0).r.top - 92 * dp * k;
        text.setTextAlign(Paint.Align.CENTER);
        text.setFakeBoldText(true);
        text.setColor(SolarSimTheme.TEXT);
        fitText("New civilization", W, 28 * dp * k);
        canvas.drawText("New civilization", cx, top + 28 * dp * k, text);
        text.setFakeBoldText(false);
        text.setColor(SolarSimTheme.SECONDARY_TEXT);
        fitText(vsSetupGalaxy, W, 15 * dp * k);
        canvas.drawText(vsSetupGalaxy, cx, top + 50 * dp * k, text);
        text.setColor(SolarSimTheme.MUTED_TEXT);
        String once = "Your commander and species can't be changed later in this galaxy";
        fitText(once, W, 12 * dp * k);
        canvas.drawText(once, cx, top + 78 * dp * k, text);
        for (int i = 0; i < uiN; i++) {
            Btn b = this.ui.get(i);
            paint.setShader(b.on ? SolarSimTheme.primary(b.r.left, b.r.top, b.r.right, b.r.bottom) : null);
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(b.on ? SolarSimTheme.SOLAR : SolarSimTheme.CARD);
            canvas.drawRoundRect(b.r, 12 * dp, 12 * dp, paint);
            paint.setShader(null);
            if (!b.on) {
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth(dp);
                paint.setColor(SolarSimTheme.BORDER);
                canvas.drawRoundRect(b.r, 12 * dp, 12 * dp, paint);
                paint.setStyle(Paint.Style.FILL);
            }
            float room = b.r.width() - 16 * dp, mid = b.r.centerY();
            if (b.id == U_T_VS_SPECIES) {
                PeopleArt.Look look = shownCommander(vsCommander());
                float size = b.r.height() - 6 * dp;
                if (look != null) CommanderView.portrait(canvas, paint, look, b.r.left + 8 * dp, b.r.top + 3 * dp, size, commanderTime());
                room -= 2 * size;
            }
            text.setColor(b.on ? SolarSimTheme.NAVY : SolarSimTheme.TEXT);
            text.setFakeBoldText(true);
            fitText(b.label, room, 15 * dp * k);
            canvas.drawText(b.label, b.r.centerX(), b.sub == null ? mid + text.getTextSize() * 0.35f : mid - 3 * dp * k, text);
            text.setFakeBoldText(false);
            if (b.sub != null) {
                text.setColor(b.on ? SolarSimTheme.NAVY : SolarSimTheme.SECONDARY_TEXT);
                fitText(b.sub, room, 11.5f * dp * k);
                canvas.drawText(b.sub, b.r.centerX(), mid + 14 * dp * k, text);
            }
        }
        text.setColor(SolarSimTheme.SECONDARY_TEXT);
        String about = vsModSpeciesAt < 0 ? Civ.SPECIES_DESC[vsSpecies()] : vsModSpecies.get(vsModSpeciesAt)[2];
        fitText(about, W, 13 * dp * k);
        canvas.drawText(about, cx, this.ui.get(vsModSpecies.isEmpty() ? 0 : 1).r.bottom + 27 * dp * k, text);
    }

    void buildTitleUi() {
        if (this.vsSetup) {
            buildVsSetupUi();
            return;
        }
        float f;
        float f2;
        float f3;
        float f4;
        this.uiN = 0;
        float width = getWidth();
        float height = getHeight();
        boolean z = width > 1.15f * height;
        float f5 = 10.0f * this.dp;
        float fMin = Math.min(width - (48.0f * this.dp), 340.0f * this.dp);
        if (z) {
            float fMin2 = Math.min(0.46f * width, 360.0f * this.dp);
            f = (0.52f * width) + (((width * 0.48f) - fMin2) / 2.0f);
            float fMin3 = Math.min(54.0f * this.dp, ((height - (32.0f * this.dp)) - (5.0f * f5)) / 6.0f);
            f2 = (height - ((6.0f * fMin3) + (5.0f * f5))) / 2.0f;
            f3 = fMin3;
            f4 = fMin2;
        } else {
            float fMin4 = Math.min(56.0f * this.dp, (((height - Math.min(0.4f * height, ((height - (276.0f * this.dp)) - (5.0f * f5)) - (24.0f * this.dp))) - (24.0f * this.dp)) - (5.0f * f5)) / 6.0f);
            f = (width - fMin) / 2.0f;
            f2 = (height - (24.0f * this.dp)) - ((6.0f * fMin4) + (5.0f * f5));
            f3 = fMin4;
            f4 = fMin;
        }
        // Fit every menu row inside the usable viewport, counting every button
        // (Back too): one short clipped the final button against Android's
        // navigation edge at 2560 x 1440 landscape.
        // Use scaled gaps so shorter windows can still display the full menu.
        boolean guest = authenticatedPlayerName() == null; // signed in, the account's name is used: nothing to choose
        if (this.hostMenu || this.multiMenu) {
            int rowCount = this.multiMenu ? (guest ? 7 : 6) : (discordJoin ? 9 : 8);
            float edge = 24.0f * this.dp;
            float available = Math.max(0.0f, height - 2.0f * edge);
            f5 = Math.min(f5, Math.max(2.0f * this.dp, available / (rowCount * 9.0f)));
            f3 = Math.min(54.0f * this.dp,
                    Math.max(1.0f * this.dp, (available - (rowCount - 1) * f5) / rowCount));
            float usedHeight = rowCount * f3 + (rowCount - 1) * f5;
            f2 = Math.max(edge, (height - usedHeight) / 2.0f);
        }
        SlotInfo slotInfo = null;
        int i = prefs().getInt("lastSlot", -1);
        for (SlotInfo slotInfo2 : this.slots) {
            if (slotInfo2.id != i) {
                slotInfo2 = slotInfo;
            }
            slotInfo = slotInfo2;
        }
        SlotInfo slotInfo3 = (slotInfo != null || this.slots.isEmpty()) ? slotInfo : this.slots.get(0);
        if (this.rosterMenu && !hasLiveCoop()) this.rosterMenu = false;
        if (this.rosterMenu) {
            if (this.diplomacyTarget >= 0 && this.coop.vsMode()) {
                int target = this.diplomacyTarget;
                float y = f2;
                String targetName = "Player " + target;
                for (String member : this.coop.net.roster()) {
                    String[] pair = member.split("\t", 2);
                    try {
                        if (Integer.parseInt(pair[0]) == target) targetName = pair.length > 1 ? pair[1] : targetName;
                    } catch (NumberFormatException ignored) { }
                }
                Btn title = btn(0, 11, 16, "Diplomacy: " + targetName,
                        false, f, y, f + f4, y + f3);
                String reconSt = this.coop.reconStatusText(target);
                title.sub = (this.coop.warringSeats.contains(target) ? "At war" :
                        this.coop.alliedSeats.contains(target) ? "Allied" : "Neutral")
                        + (this.coop.chartSeats.contains(target) ? " · Charts" : "")
                        + (this.coop.cohabSeats.contains(target) ? " · Cohab" : "")
                        + (reconSt != null ? " · " + reconSt : "");
                title.off = true;
                y += f3 + f5;
                Btn alliance = btn(U_T_DIP_ALLY, 11, 16,
                        this.coop.allianceActionText(target), false, f, y, f + f4, y + f3);
                alliance.off = this.coop.warringSeats.contains(target);
                y += f3 + f5;
                if (this.coop.warringSeats.contains(target)) {
                    btn(U_T_DIP_PEACE, 11, 16,
                            this.coop.warActionText(target), false, f, y, f + f4, y + f3);
                    y += f3 + f5;
                    Btn recon = btn(U_T_DIP_RECON, 11, 16,
                            this.coop.reconActionText(target), false, f, y, f + f4, y + f3);
                    recon.sub = "1 warship · 120 cr · 60 vol · 40 struct";
                    recon.off = Boolean.TRUE.equals(this.coop.vsReconBusy.get(target));
                    y += f3 + f5;
                } else {
                    btn(U_T_DIP_CHARTS, 11, 16,
                            this.coop.chartsActionText(target), false, f, y, f + f4, y + f3);
                    y += f3 + f5;
                    btn(U_T_DIP_COHAB, 11, 16,
                            this.coop.cohabActionText(target), false, f, y, f + f4, y + f3);
                    y += f3 + f5;
                    Btn individual = btn(U_T_DIP_WAR, 11, 16, "Declare civilization war",
                            false, f, y, f + f4, y + f3);
                    individual.off = this.coop.alliedSeats.contains(target);
                    y += f3 + f5;
                    Btn collective = btn(U_T_DIP_ALLIANCE_WAR, 11, 16,
                            "Declare alliance war", false, f, y, f + f4, y + f3);
                    collective.sub = "Both alliances participate";
                    collective.off = this.coop.alliedSeats.contains(target);
                    y += f3 + f5;
                }
                btn(U_T_NEW_BACK, 11, U_GAL_BACK, "Back to player list",
                        false, f, y, f + f4, y + f3);
                return;
            }
            java.util.List<String> members = this.coop.net.roster();
            int per = 3;
            int pages = Math.max(1, (members.size() + per - 1) / per);
            this.rosterPage = Math.max(0, Math.min(this.rosterPage, pages - 1));
            float y = f2;
            float eyeW = Math.min(f3, 48.0f * this.dp);
            btn(U_T_ROSTER_CODE, 1, 16, null, false, f + f4 - eyeW, y + (f3 - eyeW) / 2, f + f4, y + (f3 + eyeW) / 2);
            Btn heading = btn(0, 11, 16, "Connected players", false, f, y, f + f4 - eyeW - f5, y + f3);
            heading.sub = members.size() + " / " + this.coop.net.maxPlayers
                    + (this.coop.net.dedicated || this.coop.net.remoteDedicated ? "  · Dedicated server" : "  · Co-op")
                    + (serverCodeText().isEmpty() ? "" : "  · Code " + serverCodeText());
            heading.off = true;
            y += f3 + f5;
            if (members.isEmpty()) {
                Btn empty = btn(0, 11, 16, "Waiting for the player list...", false, f, y, f + f4, y + f3);
                empty.off = true;
                y += f3 + f5;
            }
            for (int k = 0; k < per; k++) {
                int idx = this.rosterPage * per + k;
                if (idx >= members.size()) break;
                String row = members.get(idx);
                String[] parts = row.split("\t", 2);
                int peerId;
                try { peerId = Integer.parseInt(parts[0]); }
                catch (NumberFormatException ex) { continue; }
                String name = parts.length > 1 ? parts[1] : "Player " + peerId;
                boolean me = peerId == this.coop.net.myId;
                boolean canAlly = this.coop.vsMode() && !me;
                float actionWidth = canAlly ? Math.min(f4 * 0.30f, 94.0f * this.dp) : 0;
                Btn item = btn(0, 11, 16, name + (me ? " (You)" : ""), false,
                        f, y, f + f4 - (canAlly ? actionWidth + f5 : 0), y + f3);
                item.sub = peerId == 0 ? "Host" : "Player " + peerId;
                item.off = true;
                if (canAlly) {
                    btn(U_T_ROSTER_ALLY + k, 11, 16, "Diplomacy",
                            false, f + f4 - actionWidth, y, f + f4, y + f3);
                }
                y += f3 + f5;
            }
            if (pages > 1) {
                float half = (f4 - f5) / 2;
                Btn prev = btn(U_T_ROSTER_PREV, 11, U_GAL_BACK, "Previous", false, f, y, f + half, y + f3);
                prev.off = rosterPage == 0;
                prev.sub = "Page " + (rosterPage + 1) + " / " + pages;
                Btn next = btn(U_T_ROSTER_NEXT, 11, U_GEN_SHAPE_NEXT, "Next", false, f + half + f5, y, f + f4, y + f3);
                next.off = rosterPage >= pages - 1;
                y += f3 + f5;
            }
            if(this.coop.vsMode()) {
                Btn name=btn(U_T_RENAME_CIV,11,16,"Rename my civilization",
                    false,f,y,f+f4,y+f3);
                name.sub="Current: "+civilizationName(this.coop.net.myId);
                y+=f3+f5;
            }
            btn(U_T_NEW_BACK, 11, U_GAL_BACK, "Back", false, f, y, f + f4, y + f3);
            return;
        }
        if (this.addressMenu) {
            float y = f2;
            Btn title = btn(0, 11, 16, addressIsRelay ? "Add private relay" : "Add private server",
                    false, f, y, f + f4, y + f3);
            title.sub = "Enter an IP address / hostname and port separately";
            title.off = true;
            y += f3 + f5;
            Btn ip = btn(U_T_ADDRESS_IP, 11, 16,
                    "IP / Hostname: " + (addressHost.isEmpty() ? "Tap to enter" : addressHost),
                    false, f, y, f + f4, y + f3);
            ip.sub = "Domain name or IPv4 address";
            y += f3 + f5;
            Btn port = btn(U_T_ADDRESS_PORT, 11, 16,
                    "Port: " + addressPort, false, f, y, f + f4, y + f3);
            port.sub = "TCP port number · default 47620";
            y += f3 + f5;
            Btn save = btn(U_T_ADDRESS_SAVE, 11, U_GEN_SHAPE_NEXT,
                    addressSaving ? "Connecting..." : "Connect & Add",
                    false, f, y, f + f4, y + f3);
            save.sub = "Verify the endpoint before saving it";
            save.off = addressSaving;
            y += f3 + f5;
            btn(U_T_NEW_BACK, 11, U_GAL_BACK, "Cancel",
                    false, f, y, f + f4, y + f3);
            return;
        }
        if (this.relayMenu) {
            float y = f2;
            Btn title = btn(0, 11, 16, "Browse Relays", false, f, y, f + f4, y + f3);
            title.sub = directoryStatus + " · + to add, - to remove";
            title.off = true;
            y += f3 + f5;
            java.util.List<RelayDirectory.Entry> rows = relayRows();
            int per = 3;
            int pages = Math.max(1, (rows.size() + per - 1) / per);
            relayPage = Math.max(0, Math.min(relayPage, pages - 1));
            for (int k = 0; k < per; k++) {
                int idx = relayPage * per + k;
                if (idx >= rows.size()) break;
                RelayDirectory.Entry relay = rows.get(idx);
                float actionW = Math.min(68 * dp, f4 * 0.18f);
                Btn entry = btn(0, 11, 16, relay.name, false, f, y,
                        f + f4 - actionW - f5, y + f3);
                entry.sub = relay.address + (relay.region.isEmpty() ? "" : " - " + relay.region);
                entry.off = true;
                boolean added = browseRelays().contains(relay.address);
                Btn toggle = btn(U_T_RELAY_TOGGLE_BASE + k, 11, -1,
                        added ? "\u2212" : "+", false,
                        f + f4 - actionW, y, f + f4, y + f3);
                toggle.sub = added ? "Remove relay" : "Add relay";
                y += f3 + f5;
            }
            if (pages > 1) {
                float half = (f4 - f5) * 0.5f;
                Btn prev = btn(U_T_RELAY_PREV, 11, U_GAL_BACK,
                        "Previous", false, f, y, f + half, y + f3);
                prev.off = relayPage == 0;
                Btn next = btn(U_T_RELAY_NEXT, 11, U_GEN_SHAPE_NEXT,
                        "Next", false, f + half + f5, y, f + f4, y + f3);
                next.off = relayPage >= pages - 1;
                y += f3 + f5;
            }
            btn(U_T_ADD_PRIVATE_RELAY, 11, U_GEN_SHAPE_NEXT,
                    "Add private relay", false, f, y, f + f4, y + f3)
                    .sub = "IP/hostname and port";
            y += f3 + f5;
            Btn refresh = btn(U_T_RELAY_REFRESH, 11, 2,
                    directoryLoading ? "Refreshing..." : "Refresh public relays",
                    false, f, y, f + f4, y + f3);
            refresh.off = directoryLoading;
            y += f3 + f5;
            btn(U_T_NEW_BACK, 11, U_GAL_BACK, "Back to Multiplayer",
                    false, f, y, f + f4, y + f3);
            return;
        }
        if (this.serverMenu) {
            float y = f2;
            int per = this.servers.size() > 4 ? 3 : 4; // a page of three leaves a row for Prev / Next
            int pages = Math.max(1, (this.servers.size() + per - 1) / per);
            this.serverPage = Math.max(0, Math.min(this.serverPage, pages - 1));
            for (int k = 0; k < per; k++) {
                int idx = this.serverPage * per + k;
                if (idx >= this.servers.size()) break;
                Net.Found g = this.servers.get(idx);
                Btn sb = btn(U_T_SRV + k, 11, U_GEN_SHAPE_NEXT, g.name, idx == 0, f, y, f + f4, y + f3);
                sb.sub = serverRowSub(g);
                sb.off = g.relay != null && g.proto != Net.PROTO;
                y += f3 + f5;
            }
            if (pages > 1) {
                float half = (f4 - f5) / 2.0f;
                Btn pb = btn(U_T_SRV_PREV, 11, U_GAL_BACK, "Previous", false, f, y, f + half, y + f3);
                pb.sub = "Page " + (this.serverPage + 1) + " of " + pages;
                pb.off = this.serverPage == 0;
                Btn nb = btn(U_T_SRV_NEXT, 11, U_GEN_SHAPE_NEXT, "Next", false, f + half + f5, y, f + f4, y + f3);
                nb.sub = (this.servers.size() - Math.min(this.servers.size(), (this.serverPage + 1) * per)) + " more";
                nb.off = this.serverPage >= pages - 1;
                y += f3 + f5;
            }
            Btn rb = btn(U_T_SRV_REFRESH, 11, 2, this.searching ? "Searching..." : "Search again", this.servers.isEmpty(), f, y, f + f4, y + f3);
            rb.sub = this.searching ? "Looking on Wi-Fi, public relays and private servers" : this.servers.isEmpty() ? "No games found yet" : this.servers.size() + " game" + (this.servers.size() == 1 ? "" : "s") + " found";
            rb.off = this.searching;
            y += f3 + f5;
            btn(U_T_ADD_PRIVATE_SERVER, 11, U_GEN_SHAPE_NEXT, "Add private server", false, f, y, f + f4, y + f3)
                    .sub = privateServers().size() + " saved; direct connection without public relay listing";
            y += f3 + f5;
            btn(U_T_NEW_BACK, 11, U_GAL_BACK, "Back", false, f, y, f + f4, y + f3);
            return;
        }
        if (this.hostMenu) {
            btn(U_T_HOST_NEW, 11, U_GEN_SHAPE_NEXT, "Host a new galaxy", true, f, f2, f + f4, f2 + f3).sub = "Create a galaxy for everyone to build together";
            float h1 = f2 + f3 + f5;
            SlotInfo ls = lastCivSlot();
            Btn lb = btn(U_T_HOST_LOAD, 11, 16, "Host a saved game", false, f, h1, f + f4, h1 + f3);
            lb.sub = ls != null ? ls.name + " · " + ls.currentName : "No civilisation saved yet";
            lb.off = ls == null;
            float h2 = h1 + f3 + f5;
            boolean pub = hostPublic();
            Btn pb = btn(U_T_HOST_PUBLIC, 11, 2, pub ? "List publicly: On" : "List publicly: Off", false, f, h2, f + f4, h2 + f3);
            pb.sub = pub ? "Anyone can find your game in Servers" : "Only people you give the code to can join";
            pb.on = pub;
            float h3 = h2 + f3 + f5;
            String pw = hostPassword();
            btn(U_T_HOST_PASS, 11, 16, pw.length() > 0 ? "Password: On" : "Password: Off", false, f, h3, f + f4, h3 + f3).sub = pw.length() > 0 ? "Joiners must type it · tap to change" : "Tap to set one";
            float h4 = h3 + f3 + f5;
            Btn capacity = btn(U_T_HOST_CAPACITY, 11, 16,
                    "Players: " + hostCapacity() + " / 32 max", false, f, h4, f + f4, h4 + f3);
            capacity.sub = "Set any room size from 2 to 32, including yourself";
            h4 += f3 + f5;
            Btn mode = btn(U_T_HOST_MODE, 11, 16,
                    "Game mode: " + ("vs".equals(hostGameMode()) ? "VS." : "Co-op"), false, f, h4, f + f4, h4 + f3);
            mode.sub = "Co-op: one shared species. VS.: independent species and alliances.";
            h4 += f3 + f5;
            Btn online = btn(U_T_HOST_ACCOUNT, 11, 2,
                    hostOnlineMode() ? "Account mode: Online (NAG required)" : "Account mode: Offline (guests)",
                    false, f, h4, f + f4, h4 + f3);
            online.sub = hostOnlineMode() ? "Only verified Not a Glitch accounts may join"
                    : "Friends can join without an account";
            h4 += f3 + f5;
            if (discordJoin) {
                Btn privacy = btn(U_T_HOST_PRIVACY, 11, 2, this.coopOpenJoin ? "Discord Join: Open" : "Discord Join: Invite Only", false, f, h4, f + f4, h4 + f3);
                privacy.sub = this.coopOpenJoin ? "Friends on Discord can join straight from your status" : "Ask to Join only - players must request or be invited";
                h4 += f3 + f5;
            }
            btn(U_T_NEW_BACK, 11, U_GAL_BACK, "Back", false, f, h4, f + f4, h4 + f3);

            return;
        }
        if (this.multiMenu) {
            btn(U_T_HOST, 11, U_GEN_SHAPE_NEXT, "Host a game", true, f, f2, f + f4, f2 + f3).sub = "Friends anywhere join with your online code";
            float h1 = f2 + f3 + f5;
            btn(U_T_JOIN, 11, 16, "Join a host", false, f, h1, f + f4, h1 + f3).sub = "Type the host's online code (or Wi-Fi 4-digit code)";
            float h2 = h1 + f3 + f5;
            btn(U_T_SERVERS, 11, 2, "Servers", false, f, h2, f + f4, h2 + f3).sub = "Browse public games, dedicated servers and this Wi-Fi";
            float h3 = h2 + f3 + f5;
            String ra = relaySetting();
            btn(U_T_RELAY, 11, U_GEN_SHAPE_NEXT, "Relay server", false, f, h3, f + f4, h3 + f3).sub = ra.length() == 0 ? "Not set · needed for mobile data and strict networks" : ra;
            float h4 = h3 + f3 + f5;
            int nr = browseRelays().size();
            btn(U_T_BROWSE_RELAYS, 11, 2, "Browse relays", false, f, h4, f + f4, h4 + f3).sub =  "Manage " + nr + " selected relays (+/-), or add a private relay";
            float h5 = h4 + f3 + f5;
            if (guest) {
                btn(U_T_PLAYER_NAME, 11, 16, "Player name: " + multiplayerName(), false, f, h5, f + f4, h5 + f3);
                h5 += f3 + f5;
            }
            btn(U_T_NEW_BACK, 11, U_GAL_BACK, "Back", false, f, h5, f + f4, h5 + f3);
            return;
        }
        if (this.singleMenu) {
            // Position the complete singleplayer group, not the old six-row menu.
            int rows = slotInfo3 == null ? 4 : 5;
            float groupHeight = rows * f3 + (rows - 1) * f5;
            float y = Math.max(8.0f * dp, (height - groupHeight) / 2.0f);
            if (slotInfo3 != null) {
                Btn cont = btn(U_T_CONTINUE, 11, 11, "Continue Galaxy", true,
                        f, y, f + f4, y + f3);
                cont.sub = slotInfo3.name + " - " + slotInfo3.currentName;
                y += f3 + f5;
            }
            btn(U_T_SINGLE, 11, U_GEN_SHAPE_NEXT, "New Galaxy",
                    slotInfo3 == null, f, y, f + f4, y + f3)
                    .sub = "Create a new singleplayer civilization";
            y += f3 + f5;
            btn(U_T_SAVES, 11, 16, "Saved Galaxies", false,
                    f, y, f + f4, y + f3)
                    .sub = this.slots.size() + " saved galaxies";
            y += f3 + f5;
            btn(U_T_SANDBOX, 11, 2, "Sandbox", false,
                    f, y, f + f4, y + f3)
                    .sub = "Creative mode";
            y += f3 + f5;
            btn(U_T_NEW_BACK, 11, U_GAL_BACK, "Back to main menu",
                    false, f, y, f + f4, y + f3);
            return;
        }
        // Center the entire menu group vertically even when Resume or
        // achievements add optional rows. Keep landscape and portrait aligned.
        java.util.List<ModScreen.Entry> mods = modEntries("TITLE");
        boolean single = !ModScreen.hidden("TITLE_SINGLEPLAYER"), multi = !ModScreen.hidden("TITLE_MULTIPLAYER");
        boolean hasAch = platformHooks.services().hasAchievementsUi();
        boolean hasLb = platformHooks.services().hasLeaderboardsUi();
        boolean achievements = hasAch && !ModScreen.hidden("TITLE_ACHIEVEMENTS"), leaderboards = hasLb && !ModScreen.hidden("TITLE_LEADERBOARDS");
        int mainRows = 1 + (single ? 1 : 0) + (multi ? 1 : 0) + (hasLiveCoop() ? 2 : 0)
                + (achievements || leaderboards ? 1 : 0) + mods.size();
        if (!mods.isEmpty()) { // the mods' rows may need the others to be lower
            f5 = Math.min(f5, (height - 16.0f * dp) / (mainRows * 9.0f));
            f3 = Math.min(f3, (height - 16.0f * dp - (mainRows - 1) * f5) / mainRows);
        }
        float mainGroupHeight = mainRows * f3 + (mainRows - 1) * f5;
        float y = Math.max(8.0f * dp, (height - mainGroupHeight) / 2.0f);
        if (hasLiveCoop()) {
            Btn resume = btn(U_T_CONTINUE, 11, 11,
                    this.coop.vsMode() ? "Resume VS." : "Resume Multiplayer",
                    true, f, y, f + f4, y + f3);
            resume.sub = "Return to your connected session";
            y += f3 + f5;
        }
        if (hasLiveCoop()) {
            Btn leave = btn(U_T_LEAVE_COOP, 11, U_GAL_BACK,
                    "Leave Multiplayer", false,f,y,f+f4,y+f3);
            leave.sub = "Disconnect safely; your local worlds remain saved";
            y += f3 + f5;
        }
        if (single) {
            btn(U_T_NEW, 11, U_GEN_SHAPE_NEXT, "Singleplayer", true,
                    f, y, f + f4, y + f3)
                    .sub = slotInfo3 == null ? "New Galaxy, Saved Galaxies, Sandbox" :
                            "Continue Galaxy, New Galaxy, Saved Galaxies, Sandbox";
            y += f3 + f5;
        }
        if (multi) {
            btn(U_T_MULTI, 11, U_GEN_SHAPE_NEXT, "Multiplayer", false,
                    f, y, f + f4, y + f3)
                    .sub = "Host, join, browse servers, manage relays";
            y += f3 + f5;
        }
        for (int k = 0; k < mods.size(); k++) {
            btn(U_MOD_MENU + k, 11, U_GEN_SHAPE_NEXT, mods.get(k).label(), false, f, y, f + f4, y + f3).sub = subOf(mods.get(k));
            y += f3 + f5;
        }
        float half = (f4 - f5) / 2f;
        if (modsAvailable()) {
            float third = (f4 - 2 * f5) / 3f;
            btn(U_T_OPTIONS, 11, U_CARD_CLOSE, "Options", false, f, y, f + third, y + f3);
            btn(U_T_MODS, 11, 2, "Mods", false, f + third + f5, y, f + 2 * third + f5, y + f3);
            btn(U_T_QUIT, 11, U_GAL_BACK, "Quit", false, f + 2 * (third + f5), y, f + f4, y + f3);
        } else {
            btn(U_T_OPTIONS, 11, U_CARD_CLOSE, "Options", false,
                    f, y, f + half, y + f3).sub = "Sound, display";
            btn(U_T_QUIT, 11, U_GAL_BACK, "Quit", false,
                    f + half + f5, y, f + f4, y + f3).sub = "Saves first";
        }
        if (achievements || leaderboards) {
            y += f3 + f5;
            if (achievements) btn(U_T_ACHIEVEMENTS, 11, Icons.FLAG, "Achievements", false,
                    f, y, leaderboards ? f + half : f + f4, y + f3);
            if (leaderboards) btn(U_T_LEADERBOARDS, 11, Icons.STAR, "Leaderboards", false,
                    achievements ? f + half + f5 : f, y, f + f4, y + f3);
        }
    }

    /** The drawer is built after the underlying screen, so its hit targets always win. */
    void drawSocialOverlay(Canvas canvas) {
        if (screen != 1 && screen != 0) {
            socialMenu = false;
            return;
        }
        if (screen == 0 && uiHidden) {
            socialMenu = false;
            return;
        }
        socialOverlayFirst = uiN;
        socialAvatarRows.clear();
        float d = dp;
        float size = 42.0f * d;
        float right = getWidth() - 12.0f * d;
        // Gameplay has a second toolbar row immediately below topBarH; keep its
        // Menu / Galaxy / Goals / Guide buttons unobstructed.
        float top = screen == 1 ? 10.0f * d : topBarH + 44.0f * d;
        socialAvatarRect.set(right - size, top, right, top + size);
        // During play there is no avatar: the popover opens from the pause menu only.
        if (screen == 0) {
            if (!socialMenu) {
                socialAvatarRect.setEmpty();
                return;
            }
        } else btn(U_T_SOCIAL, 1, 0, null, false,
                socialAvatarRect.left, socialAvatarRect.top,
                socialAvatarRect.right, socialAvatarRect.bottom);
        if (socialMenu) buildSocialUi();
        if (screen == 0) socialAvatarRect.setEmpty();
        for (int i = socialOverlayFirst; i < uiN; i++) drawBtn(canvas, ui.get(i));
        if (socialMenu) {
            for (SocialAvatarRow avatar : socialAvatarRows) drawSocialFriendAvatar(canvas, avatar);
            drawSocialScrollbar(canvas, socialNagListRect, socialNagFirst, socialNagCount, socialNagRows);
            drawSocialScrollbar(canvas, socialDiscordListRect, socialDiscordFirst,
                    socialDiscordCount, socialDiscordRows);
        }
    }

    void buildSocialUi() {
        NagSocial.Snapshot data = host == null
                ? NagSocial.Snapshot.signedOut("Unavailable") : host.nagSnapshot();
        java.util.List<SocialFriend> discord = host == null
                ? java.util.Collections.emptyList() : host.discordFriends();
        if (discord == null) discord = java.util.Collections.emptyList();
        java.util.List<NagSocial.Relationship> nagFriends = data.friends;
        java.util.List<NagSocial.Invitation> nagInvites = new java.util.ArrayList<>();
        for (NagSocial.Invitation invite : data.invites) {
            if ("direct".equals(invite.kind) && "pending".equals(invite.status)
                    && data.profile.id.equals(invite.recipientId)
                    && invite.expiresAt > System.currentTimeMillis()) nagInvites.add(invite);
        }
        java.util.List<SocialFriend> matches = host == null
                ? java.util.Collections.emptyList() : host.nagSearchResults();
        if (matches == null) matches = java.util.Collections.emptyList();
        float d = dp, gap = 3.0f * d, pad = 6.0f * d;
        float popupTop = socialAvatarRect.bottom + 6.0f * d;
        float available = getHeight() - popupTop - 10.0f * d;
        float width = Math.min(400.0f * d, getWidth() - 18.0f * d);
        float right = getWidth() - 12.0f * d;
        float left = Math.max(6.0f * d, right - width);
        float row = Math.max(26.0f * d, Math.min(42.0f * d,
                (available - 16.0f * d) / 12.0f));
        float desired = Math.min(620.0f * d, available);
        int listRows = Math.max(2, (int) ((desired - 2 * pad - 7 * row - 6 * gap) / (row + gap)));
        socialNagRows = Math.max(1, Math.min(3, (listRows + 1) / 3));
        socialDiscordRows = Math.max(1, Math.min(8, listRows - socialNagRows));
        socialRowHeight = row + gap;
        float contentHeight = 2 * pad + (7 + socialNagRows + socialDiscordRows) * row
                + (6 + socialNagRows + socialDiscordRows) * gap;
        socialPopupRect.set(left, popupTop, right, popupTop + contentHeight);
        btn(0, ST_PANEL, 0, null, false,
                socialPopupRect.left, socialPopupRect.top,
                socialPopupRect.right, socialPopupRect.bottom);
        float inset = 6 * d, insideLeft = left + inset;
        float insideRight = right - inset - 8 * d; // room for scrollbar
        float usable = insideRight - insideLeft;
        float y = popupTop + pad;
        Btn profile = btn(0, ST_SOCIAL, 0, data.profile.signedIn()
                ? data.profile.username : "Not a Glitch account", false,
                insideLeft, y, insideRight, y + row);
        profile.sub = data.status;
        profile.off = true;
        y += row + gap;
        float third = (usable - 2 * gap) / 3.0f;
        if (data.profile.signedIn()) {
            btn(U_T_NAG_LOGOUT, ST_SOCIAL, 0, "Sign out", false,
                    insideLeft, y, insideLeft + third, y + row);
            btn(U_T_NAG_FIND, ST_SOCIAL, 0, "Find friends", false,
                    insideLeft + third + gap, y, insideLeft + third * 2 + gap, y + row);
            btn(U_T_NAG_INVITES, ST_SOCIAL, 0, "Invites (" + nagInvites.size() + ")", false,
                    insideLeft + 2 * (third + gap), y, insideRight, y + row);
        } else {
            btn(U_T_NAG_LOGIN, ST_SOCIAL, 0, "Sign in with Not a Glitch", false,
                    insideLeft, y, insideRight, y + row);
        }
        y += row + gap;
        socialNagCount = nagShowSearch ? matches.size() :
                nagShowInvitations ? nagInvites.size() : nagFriends.size();
        Btn nagHeader = btn(0, ST_SOCIAL, 0,
                nagShowSearch ? "NAG USER SEARCH (" + socialNagCount + ")" :
                nagShowInvitations ? "NAG INVITATIONS (" + socialNagCount + ")" :
                "NOT A GLITCH FRIENDS (" + socialNagCount + ")", false,
                insideLeft, y, insideRight, y + row);
        nagHeader.off = true;
        y += row + gap;
        socialNagFirst = Math.max(0, Math.min(socialNagFirst,
                Math.max(0, socialNagCount - socialNagRows)));
        socialNagListRect.set(insideLeft, y, insideRight + 8 * d,
                y + socialNagRows * row + (socialNagRows - 1) * gap);
        for (int i = 0; i < socialNagRows; i++) {
            int index = socialNagFirst + i;
            if (index < socialNagCount) {
                SocialFriend friend;
                String description;
                boolean canAct;
                String actionLabel;
                if (nagShowSearch) {
                    friend = matches.get(index);
                    description = friend.status;
                    canAct = "none".equals(friend.status);
                    actionLabel = "Request";
                } else if (nagShowInvitations) {
                    NagSocial.Invitation invitation = nagInvites.get(index);
                    friend = new SocialFriend("", "Invitation " + (index + 1),
                            "Join a multiplayer galaxy", "");
                    description = friend.status;
                    canAct = true;
                    actionLabel = "Accept";
                } else {
                    NagSocial.Relationship rel = nagFriends.get(index);
                    friend = rel.friend;
                    description = "accepted".equals(rel.status) ? friend.status : rel.status;
                    canAct = data.profile.signedIn() &&
                            ("incoming".equals(rel.status)
                             || ("accepted".equals(rel.status) && socialRoomCode() != null));
                    actionLabel = "incoming".equals(rel.status) ? "Accept" : "Invite";
                }
                float actionWidth = Math.min(92 * d, usable * 0.28f);
                Btn person = btn(0, ST_SOCIAL_FRIEND, 0, friend.name, false,
                        insideLeft, y, insideRight - actionWidth - gap, y + row);
                person.sub = description;
                person.off = true;
                addSocialAvatar(friend, person.r);
                Btn action = btn(U_T_NAG_ACTION_BASE + i, ST_SOCIAL, 0, actionLabel, false,
                        insideRight - actionWidth, y, insideRight, y + row);
                action.off = !canAct;
            } else if (i == 0 && socialNagCount == 0) {
                Btn empty = btn(0, ST_SOCIAL, 0,
                        nagShowInvitations ? "No incoming invitations" :
                        nagShowSearch ? "No matching accounts" :
                        "No Not a Glitch friends yet", false,
                        insideLeft, y, insideRight, y + row);
                empty.off = true;
            }
            y += row + gap;
        }
        btn(U_T_NAG_DISCORD_SHARE, ST_SOCIAL, 0, "Share invite", false,
                insideLeft, y, insideLeft + third, y + row)
                .off = !data.profile.signedIn() || socialRoomCode() == null;
        btn(U_T_SOCIAL_FRIENDS, ST_SOCIAL, 0, "Manage online", false,
                insideLeft + third + gap, y, insideLeft + 2 * third + gap, y + row);
        btn(0, ST_SOCIAL, 0, socialNagCount > socialNagRows
                ? (socialNagFirst + 1) + "-" + Math.min(socialNagCount,
                socialNagFirst + socialNagRows) + "/" + socialNagCount : "NAG friends",
                false, insideLeft + 2 * (third + gap), y, insideRight, y + row).off = true;
        y += row + gap;
        String status = host == null ? "Unavailable" : host.discordStatus();
        boolean connected = status != null &&
                (status.toLowerCase(java.util.Locale.ROOT).contains("connected to discord")
                 || status.toLowerCase(java.util.Locale.ROOT).startsWith("connected"));
        if (!discord.isEmpty()) connected = true;
        Btn discordHeader = btn(0, ST_SOCIAL, 0, "DISCORD FRIENDS (" + discord.size() + ")",
                false, insideLeft, y, insideRight, y + row);
        discordHeader.sub = status;
        discordHeader.off = true;
        y += row + gap;
        socialDiscordCount = discord.size();
        socialDiscordFirst = Math.max(0, Math.min(socialDiscordFirst,
                Math.max(0, socialDiscordCount - socialDiscordRows)));
        socialDiscordListRect.set(insideLeft, y, insideRight + 8 * d,
                y + socialDiscordRows * row + (socialDiscordRows - 1) * gap);
        for (int i = 0; i < socialDiscordRows; i++) {
            int index = socialDiscordFirst + i;
            if (index < discord.size()) {
                SocialFriend friend = discord.get(index);
                float actionWidth = Math.min(82 * d, usable * 0.27f);
                Btn person = btn(0, ST_SOCIAL_FRIEND, 0, friend.name, false,
                        insideLeft, y, insideRight - actionWidth - gap, y + row);
                person.sub = friend.status;
                person.off = true;
                addSocialAvatar(friend, person.r);
                btn(U_T_SOCIAL_INVITE_BASE + i, ST_SOCIAL, 0, "Invite", false,
                        insideRight - actionWidth, y, insideRight, y + row)
                        .off = socialRoomCode() == null;
            } else if (i == 0 && discord.isEmpty()) {
                Btn empty = btn(0, ST_SOCIAL, 0, "No Discord friends loaded", false,
                        insideLeft, y, insideRight, y + row);
                empty.off = true;
            }
            y += row + gap;
        }
        AchievementTracker tr = platformHooks.achievements();
        String achBtnLabel = tr != null && tr.isPlatinumUnlocked()
                ? "Master of the Cosmos ★ (" + tr.totalUnlockedCount() + "/" + AchievementCatalog.TOTAL_COUNT + ")"
                : "Achievements · " + (tr != null ? tr.baseUnlockedCount() : 0) + "/" + AchievementCatalog.BASE_COUNT
                  + (tr != null ? " (" + tr.platformName() + ")" : "");
        btn(U_T_SOCIAL_ACHIEVEMENTS, ST_SOCIAL, 0, achBtnLabel, false,
                insideLeft, y, insideRight, y + row);
        y += row + gap;
        if (!connected) btn(U_T_SOCIAL_DISCORD, ST_SOCIAL, 0, "Authorize Discord", false,
                insideLeft, y, insideLeft + third, y + row);
        else btn(0, ST_SOCIAL, 0, "Discord linked", false,
                insideLeft, y, insideLeft + third, y + row).off = true;
        btn(U_T_SOCIAL_MESSAGES, ST_SOCIAL, 0, "Messages", false,
                insideLeft + third + gap, y, insideLeft + 2 * third + gap, y + row).off = !data.profile.signedIn();
        btn(U_T_SOCIAL_CLOSE, ST_SOCIAL, Icons.CLOSE, "Close", false,
                insideLeft + 2 * (third + gap), y, insideRight, y + row);
    }

    private void addSocialAvatar(SocialFriend friend, RectF row) {
        float radius = Math.min(14.0f * dp, row.height() * 0.3f);
        float cx = row.left + 28.0f * dp;
        socialAvatarRows.add(new SocialAvatarRow(friend,
                new RectF(cx - radius, row.centerY() - radius,
                          cx + radius, row.centerY() + radius)));
    }

    private void drawSocialFriendAvatar(Canvas canvas, SocialAvatarRow row) {
        RectF r = row.bounds;
        boolean image = host != null && host.drawSocialFriendAvatar(canvas, r, row.friend);
        if (!image) {
            this.paint.setStyle(Paint.Style.FILL);
            this.paint.setColor(0xff344c78);
            canvas.drawCircle(r.centerX(), r.centerY(), r.width() * 0.5f, this.paint);
            this.text.setTextAlign(Paint.Align.CENTER);
            this.text.setFakeBoldText(true);
            this.text.setTextSize(12.0f * dp);
            this.text.setColor(0xffeaf2ff);
            String name = row.friend.name.trim();
            String initial = name.isEmpty() ? "?" : name.substring(0, 1).toUpperCase(java.util.Locale.ROOT);
            canvas.drawText(initial, r.centerX(), r.centerY() + 4.0f * dp, this.text);
            this.text.setFakeBoldText(false);
        }
        int dot = ("Online".equalsIgnoreCase(row.friend.status) ||
                row.friend.status.startsWith("online ")) ? 0xff43c78d :
                "Away".equalsIgnoreCase(row.friend.status) ? 0xfff3c75d :
                "Do not disturb".equalsIgnoreCase(row.friend.status) ? 0xffee6469 : 0xff8490ab;
        this.paint.setColor(dot);
        canvas.drawCircle(r.right - 1.0f * dp, r.bottom - 1.0f * dp, 3.5f * dp, this.paint);
    }

    private void drawSocialScrollbar(Canvas canvas, RectF r, int first, int count, int visible) {
        if (count <= visible || r.isEmpty()) return;
        float x = r.right - 4.0f * dp;
        float top = r.top, height = r.height();
        float thumb = Math.max(20.0f * dp, height * visible / count);
        float offset = (height - thumb) * first / (float)(count - visible);
        this.paint.setStyle(Paint.Style.FILL);
        this.paint.setColor(0x664c5c89);
        canvas.drawRoundRect(x - 2.0f * dp, top, x + 2.0f * dp, top + height,
                2.0f * dp, 2.0f * dp, this.paint);
        this.paint.setColor(0xff8aa6e2);
        canvas.drawRoundRect(x - 3.0f * dp, top + offset, x + 3.0f * dp,
                top + offset + thumb, 3.0f * dp, 3.0f * dp, this.paint);
    }

    private float socialWheelRows;

    /** Wheel scrolling stays inside the popover and never zooms the galaxy behind it. */
    boolean socialWheel(float x, float y, float d) {
        if (!socialMenu || (screen != 0 && screen != 1)) return false;
        if (socialWheelRows * d > 0) socialWheelRows = 0; // turned round
        socialWheelRows -= d * 2; // two rows a notch; a trackpad's small steps add up
        int direction = (int) socialWheelRows;
        socialWheelRows -= direction;
        if (socialNagListRect.contains(x, y)) {
            socialNagFirst = Math.max(0, Math.min(socialNagFirst + direction,
                    Math.max(0, socialNagCount - socialNagRows)));
        } else if (socialDiscordListRect.contains(x, y)) {
            socialDiscordFirst = Math.max(0, Math.min(socialDiscordFirst + direction,
                    Math.max(0, socialDiscordCount - socialDiscordRows)));
        }
        return true;
    }

    Btn socialHit(float x, float y) {
        for (int i = uiN - 1; i >= socialOverlayFirst; i--) {
            Btn b = ui.get(i);
            if (b.r.contains(x, y)) return b;
        }
        return null;
    }

    private void scrollSocialTo(int section, float y, boolean track) {
        RectF r = section == 1 ? socialNagListRect : socialDiscordListRect;
        int max = section == 1 ? Math.max(0, socialNagCount - socialNagRows) :
                Math.max(0, socialDiscordCount - socialDiscordRows);
        float thumb = Math.max(20.0f * dp, r.height() *
                (section == 1 ? socialNagRows : socialDiscordRows) /
                Math.max(1, section == 1 ? socialNagCount : socialDiscordCount));
        int next = track ? Math.round(max * Math.max(0, Math.min(1,
                (y - r.top - thumb * 0.5f) / Math.max(1, r.height() - thumb)))) :
                Math.round(socialScrollStart + (socialDownY - y) / Math.max(1, socialRowHeight));
        next = Math.max(0, Math.min(max, next));
        if (section == 1) socialNagFirst = next;
        else socialDiscordFirst = next;
    }

    /** Consume popover events before gameplay can pan, select, or activate a covered button. */
    boolean socialTouch(MotionEvent event) {
        if ((screen != 0 && screen != 1) || (screen == 0 && uiHidden)) return false;
        float x = event.getX(), y = event.getY();
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN: {
                if (!socialMenu && !socialAvatarRect.contains(x, y)) return false;
                socialTouchCaptured = true;
                socialDragging = false;
                socialScrollbarDragging = false;
                socialDragSection = 0;
                socialDownY = y;
                activeButton = -1;
                if (socialAvatarRect.contains(x, y)) {
                    socialPressedId = U_T_SOCIAL;
                    return true;
                }
                if (!socialPopupRect.contains(x, y)) {
                    socialMenu = false;
                    socialPressedId = -1;
                    return true;
                }
                socialDragSection = socialNagListRect.contains(x, y) ? 1 :
                        socialDiscordListRect.contains(x, y) ? 2 : 0;
                socialScrollStart = socialDragSection == 1 ? socialNagFirst : socialDiscordFirst;
                if (socialDragSection != 0) {
                    RectF rect = socialDragSection == 1 ? socialNagListRect : socialDiscordListRect;
                    socialScrollbarDragging = x >= rect.right - 14.0f * dp;
                    if (socialScrollbarDragging) {
                        socialDragging = true;
                        scrollSocialTo(socialDragSection, y, true);
                    }
                }
                Btn hit = socialHit(x, y);
                socialPressedId = hit == null || hit.off ? -1 : hit.id;
                return true;
            }
            case MotionEvent.ACTION_MOVE:
                if (!socialTouchCaptured) return false;
                if (socialDragSection != 0 && (socialScrollbarDragging ||
                        Math.abs(y - socialDownY) > 8.0f * dp)) {
                    socialDragging = true;
                    socialPressedId = -1;
                    scrollSocialTo(socialDragSection, y, socialScrollbarDragging);
                }
                return true;
            case MotionEvent.ACTION_UP:
                if (!socialTouchCaptured) return false;
                socialTouchCaptured = false;
                int action = socialPressedId;
                socialPressedId = -1;
                if (!socialDragging) {
                    if (action == U_T_SOCIAL && socialAvatarRect.contains(x, y)) {
                        socialMenu = !socialMenu;
                        if (socialMenu) {
                            socialNagFirst = socialDiscordFirst = 0;
                            nagShowSearch = nagShowInvitations = false;
                        }
                    } else if (socialMenu && action > 0) {
                        Btn hit = socialHit(x, y);
                        if (hit != null && !hit.off && hit.id == action) onScreenUi(action);
                    }
                }
                return true;
            case MotionEvent.ACTION_CANCEL:
                if (!socialTouchCaptured) return false;
                socialTouchCaptured = false;
                socialPressedId = -1;
                return true;
            default:
                return socialTouchCaptured;
        }
    }

    /** Session locator understood by all current game flavors; validation is still handled by relay. */
    String socialRoomCode() {
        if (!hasLiveCoop() || coop.net == null || coop.net.relayCode == null
                || coop.net.players() >= coop.net.maxPlayers) return null;
        return NagSessionId.encode(SocialJoinSecret.encode(Net.relayAddr, coop.net.relayCode));
    }

    void buildCreateUi() {
        float f;
        float f2;
        float fMax;
        this.uiN = 0;
        topBack(this.hostNext ? "Host a Galaxy" : "Create Galaxy");
        float width = getWidth();
        float height = getHeight();
        float f3 = 12.0f * this.dp;
        boolean z = width > 1.15f * height;
        float f4 = this.topBarH + (6.0f * this.dp);
        float f5 = height - f3;
        float f6 = this.dp * 56.0f;
        float f7 = 6.0f * this.dp;
        boolean z2 = width > height * 1.15f;
        boolean modes = !this.createCreative && !this.cModes.isEmpty(), gens = !this.createCreative && !this.cWorldGens.isEmpty(); // GAME MODE and GENERATION, only with mods that have some
        boolean modded = !this.createCreative && !this.cModSpecies.isEmpty(); // SPECIES, only to pick a mod's: otherwise the commander's body decides it
        int rows = this.createCreative ? 7 : (this.hostNext && discordJoin ? 12 : 11) + (modes ? 1 : 0) + (gens ? 1 : 0) + (modded ? 1 : 0); // civilisations get COMMANDER, MAP, OTHER CIVS and NATIVE PEOPLES rows (+ DISCORD JOIN when hosting)
        float fMax2 = Math.max(this.dp * 38.0f, Math.min(this.dp * 54.0f, ((((f5 - f4) - f6) - (2.0f * f7)) - (z2 ? 0.0f : (120.0f * this.dp) + (2.0f * f7))) / rows));
        float f8 = (z2 || (((rows * fMax2) + f6) + (4.0f * f7)) + (110.0f * this.dp) <= f5 - f4) ? f6 : 50.0f * this.dp;
        if (rows * fMax2 + f7 + f8 > f5 - f4) { // no room, and the page doesn't scroll: lower rows, so the last button stays on it
            f8 = Math.min(f8, 40.0f * this.dp);
            fMax2 = Math.max(this.dp * 18.0f, (f5 - f4 - f7 - f8) / rows);
        }
        float f9 = (rows * fMax2) + f7 + f8;
        if (z) {
            f = (0.5f * width) + (f3 / 2.0f);
            f2 = width - f3;
            this.previewRect.set(f3, f4, (0.5f * width) - (f3 / 2.0f), f5);
            fMax = Math.max(f4, ((f4 + f5) - f9) / 2.0f);
        } else {
            float fMin = Math.min(width - f3, (560.0f * this.dp) + f3);
            float f10 = ((width - f3) - fMin) / 2.0f;
            f = f3 + f10;
            f2 = fMin + f10;
            float f11 = (f5 - f9) - (2.0f * f7);
            if (f11 - f4 >= 80.0f * this.dp) {
                this.previewRect.set(f3, f4, width - f3, f11);
            } else {
                this.previewRect.setEmpty();
            }
            fMax = f5 - f9;
        }
        float fMin2 = Math.min(104.0f * this.dp, (f2 - f) * 0.3f);
        float f12 = f + fMin2 + (6.0f * this.dp);
        float f13 = Math.min(40.0f * this.dp, fMax2); // the dice stay in their rows
        String[] strArr = {"NAME", "SHAPE", "STARS", "LIFE", "HYPERLANES", "SEED"};
        String[] strArr2 = {null, null, "" + this.cStars, this.cHab + "%", null, null};
        float f14 = fMax;
        for (int i = 0; i < 6; i++) {
            btn(0, 14, 0, strArr[i], false, f, f14, f + fMin2, f14 + fMax2).sub = strArr2[i];
            float f15 = f14 + fMax2;
            switch (i) {
                case 0:
                    btn(U_C_NAME, 13, 0, this.cName, false, f12, f14 + (5.0f * this.dp), (f2 - f13) - (6.0f * this.dp), f15 - (5.0f * this.dp));
                    btn(U_C_NAME_DICE, 1, 16, null, false, f2 - f13, f14 + ((fMax2 - f13) / 2.0f), f2, f14 + ((fMax2 + f13) / 2.0f));
                    break;
                case 1:
                    selector(U_C_SHAPE_PREV, U_C_SHAPE_NEXT, Galaxy.TYPE_NAMES[this.cType], null, f12, f14, f2, f15);
                    break;
                case 2:
                    btn(U_C_STARS, 12, 0, null, false, f12, f14, f2, f15).val = (this.cStars - 50) / (float) (MAX_STARS - 50);
                    break;
                case 3:
                    btn(U_C_HAB, 12, 0, null, false, f12, f14, f2, f15).val = this.cHab / 100.0f;
                    break;
                case Body.P_ICE /* 4 */:
                    selector(U_C_LANE_PREV, U_C_LANE_NEXT, Galaxy.LANE_NAMES[this.cLanes], null, f12, f14, f2, f15);
                    break;
                default:
                    btn(0, 3, 0, "#" + this.cSeed, false, f12, f14, (f2 - f13) - (6.0f * this.dp), f15);
                    btn(U_C_SEED_DICE, 1, 16, null, false, f2 - f13, f14 + ((fMax2 - f13) / 2.0f), f2, f14 + ((fMax2 + f13) / 2.0f));
                    break;
            }
            f14 += fMax2;
        }
        btn(0, 14, 0, "HAZARD STARS", false, f, f14, f + fMin2, f14 + fMax2).sub = this.cHaz == 0 ? "none" : "off the lanes";
        selector(U_C_HAZ_PREV, U_C_HAZ_NEXT, Galaxy.HAZ_NAMES[this.cHaz] + (this.cHaz == 0 ? "" : " · " + Math.round(this.cStars * Galaxy.HAZ_STEPS[this.cHaz] / 100.0f)), null, f12, f14, f2, f14 + fMax2);
        f14 += fMax2;
        if (modes) {
            var d = createMode();
            btn(0, 14, 0, "GAME MODE", false, f, f14, f + fMin2, f14 + fMax2).sub = d == null ? "the usual game" : "from a mod";
            selector(U_C_MODE_PREV, U_C_MODE_NEXT, d == null ? "Standard" : d.name(), null, f12, f14, f2, f14 + fMax2);
            f14 += fMax2;
        }
        if (gens) {
            var d = createWorldGenDef();
            btn(0, 14, 0, "GENERATION", false, f, f14, f + fMin2, f14 + fMax2).sub = d == null ? "stars as usual" : "from a mod";
            selector(U_C_GEN_PREV, U_C_GEN_NEXT, d == null ? "Standard" : d.name(), null, f12, f14, f2, f14 + fMax2);
            f14 += fMax2;
        }
        if (!this.createCreative) {
            btn(0, 14, 0, "COMMANDER", false, f, f14, f + fMin2, f14 + fMax2).sub = selectedCustomSpecies() != null ? "modded species" : this.cSpecies == Civ.SP_AQUATIC ? "ocean dwellers" : this.cSpecies == Civ.SP_ROBOTIC ? "rock dwellers" : "land dwellers";
            btn(U_C_COMMANDER, ST_COMMANDER, 0, commanderLabel(createCommander()), false, f12, f14 + 2.0f * this.dp, f2, f14 + fMax2 - 2.0f * this.dp).sub = createSpeciesName();
            f14 += fMax2;
            if (modded) {
                btn(0, 14, 0, "SPECIES", false, f, f14, f + fMin2, f14 + fMax2).sub = selectedCustomSpecies() != null ? "from a mod" : "as the commander";
                selector(U_C_SPEC_PREV, U_C_SPEC_NEXT, createSpeciesName(), null, f12, f14, f2, f14 + fMax2);
                f14 += fMax2;
            }
            btn(0, 14, 0, "MAP", false, f, f14, f + fMin2, f14 + fMax2).sub = this.cReveal ? "all known" : "fog of war";
            selector(U_C_MAP_PREV, U_C_MAP_NEXT, this.cReveal ? "Reveal whole map" : "Explore", null, f12, f14, f2, f14 + fMax2);
            f14 += fMax2;
            btn(0, 14, 0, "OTHER CIVS", false, f, f14, f + fMin2, f14 + fMax2).sub = this.cRivals ? "computer-run" : "players only";
            selector(U_C_RIVALS_PREV, U_C_RIVALS_NEXT, this.cRivals ? "Computer civilizations" : "None", null, f12, f14, f2, f14 + fMax2);
            f14 += fMax2;
            btn(0, 14, 0, "NATIVE PEOPLES", false, f, f14, f + fMin2, f14 + fMax2).sub = "experimental";
            selector(U_C_NATIVES_PREV, U_C_NATIVES_NEXT, this.cNatives ? "On other worlds" : "None", null, f12, f14, f2, f14 + fMax2);
            f14 += fMax2;
            if (this.hostNext && discordJoin) {
                btn(0, 14, 0, "DISCORD JOIN", false, f, f14, f + fMin2, f14 + fMax2).sub = this.coopOpenJoin ? "open to friends" : "ask to join";
                selector(U_C_PRIV_PREV, U_C_PRIV_NEXT, this.coopOpenJoin ? "Open" : "Invite Only", null, f12, f14, f2, f14 + fMax2);
                f14 += fMax2;
            }
        }
        float f16 = f14 + f7;
        btn(U_C_CREATE, 11, U_GEN_SHAPE_NEXT, "Create Galaxy", true, f, f16, f2, f16 + f8).sub = previewStats();
        if (fMax2 < 32.0f * this.dp) for (int i = 0; i < this.uiN; i++) { // low rows have room for one line
            Btn b = this.ui.get(i);
            if (b.id != 0 || b.sub == null) continue;
            if (b.label.equals("STARS") || b.label.equals("LIFE")) b.label += " " + b.sub;
            b.sub = null;
        }
    }

    String previewStats() {
        if (this.cPreview == null) {
            return "";
        }
        return this.cDirty ? "Release to update the preview" : this.cPreview.systems.size() + " stars · " + this.cPreview.habitableCount + " living worlds · " + this.cPreview.laneCount + " lanes";
    }

    void openGuide() {
        guideScan();
        cancelAim();
        this.menuOpen = false;
        this.galaxyOpen = false;
        this.listScroll = 0.0f;
        this.screen = SCREEN_GUIDE;
    }

    void guideScan() {
        if (Homeland.on(this.civ)) return; // its pages are about space
        try {
            java.util.ArrayList<String> fresh = this.guide.scan(this);
            if (civActive() && this.civ != null) fresh.addAll(this.guide.scanMats(this.civ, civView, this.currentSystem != null ? this.currentSystem.name : "home"));
            if (fresh.size() == 1) toast("Guidebook: new entry · " + fresh.get(0));
            else if (fresh.size() > 1) toast("Guidebook: " + fresh.size() + " new entries");
        } catch (RuntimeException e) {
            // never let the journal break the game
        }
    }

    /** rows: {kind 0 header / 1 entry / 2 locked / 3 note, icon, title, text, sub} */
    void guideRowsBuild() {
        this.guideRows.clear();
        Guide g = this.guide;
        guideRows.add(new Object[]{0, 0, "THIS RUN", g.systems.size() + (g.systems.size() == 1 ? " place explored · " : " places explored · ") + g.found.size() + " entries", null});
        // stars
        guideRows.add(new Object[]{0, 0, "STARS", g.count("s:") + " of " + Galaxy.KIND_NAMES.length + " found", null});
        for (int k = 0; k < Galaxy.KIND_NAMES.length; k++) guideEntry("s:" + k, Icons.STAR);
        guideRows.add(new Object[]{0, 0, "PLANETS", g.count("p:") + " of " + Body.P_NAMES.length + " found", null});
        for (int k = 0; k < Body.P_NAMES.length; k++) guideEntry("p:" + k, k == 10 ? Icons.BIO : k == 9 ? Icons.COMET : Icons.PLANET);
        guideRows.add(new Object[]{0, 0, "SPACE OBJECTS", g.count("o:") + " of " + Guide.OBJECTS.length + " found", null});
        for (String[] o : Guide.OBJECTS) guideEntry("o:" + o[0], o[0].equals("moon") ? Icons.MOON : o[0].contains("comet") ? Icons.COMET : Icons.ORBIT);
        if (this.civ != null) { // B5: material tiers and where each comes from
            guideRows.add(new Object[]{0, 0, "MATERIALS", g.count("m:") + " of " + (Materials.NKEY + 2) + " found", null});
            guideEntry("m:tiers", Icons.PICK);
            for (int k = 0; k < Materials.NKEY; k++) guideEntry("m:" + k, Icons.PICK);
            guideEntry("m:rich", Icons.PICK);
        }
        int tags = Galaxy.TAG_NAMES.length - 1, sysN = Galaxy.SPECIAL_NAMES.length;
        guideRows.add(new Object[]{0, 0, "UNIQUE WORLDS", g.count("t:") + " of " + tags + " found", null});
        for (int k = 1; k <= tags; k++) if (g.has("t:" + k)) guideEntry("t:" + k, Icons.FLAG);
        if (g.count("t:") < tags) guideRows.add(new Object[]{3, 0, (tags - g.count("t:")) + " more unique worlds are out there", null, null});
        guideRows.add(new Object[]{0, 0, "UNIQUE SYSTEMS", g.count("x:") + " of " + sysN + " found", null});
        for (int k = 0; k < sysN; k++) if (g.has("x:" + k)) guideEntry("x:" + k, Icons.GALAXY);
        if (g.count("x:") < sysN) guideRows.add(new Object[]{3, 0, (sysN - g.count("x:")) + " more unique systems are out there", null, null});
        guideRows.add(new Object[]{0, 0, "RECORDS", null, null});
        if (g.bigStar != null) guideRows.add(new Object[]{1, Icons.STAR, "Heaviest star", g.bigStar + " · mass " + (int) g.bigStarM, null});
        if (g.bigPlanet != null) guideRows.add(new Object[]{1, Icons.PLANET, "Biggest planet", g.bigPlanet + " · mass " + String.format(java.util.Locale.US, "%.1f", g.bigPlanetM), null});
        if (g.mostMoonsName != null) guideRows.add(new Object[]{1, Icons.MOON, "Most moons", g.mostMoonsName + " · " + g.mostMoons + (g.mostMoons == 1 ? " moon" : " moons"), null});
        if (g.mostBodiesSys != null) guideRows.add(new Object[]{1, Icons.ORBIT, "Busiest place", g.mostBodiesSys + " · " + g.mostBodies + " bodies", null});
    }

    void guideEntry(String id, int icon) {
        if (this.guide.has(id)) guideRows.add(new Object[]{1, icon, Guide.name(id), Guide.desc(id), this.guide.foundLine(id)});
        else guideRows.add(new Object[]{2, icon, "???", "Not found yet", null});
    }

    void buildGuideUi() {
        this.uiN = 0;
        topBack("Guidebook");
        guideRowsBuild();
        float width = getWidth();
        float w = Math.min(width - (12.0f * this.dp * 2.0f), 560.0f * this.dp);
        float x0 = (width - w) / 2.0f;
        this.listRect.set(x0, this.topBarH + (6.0f * this.dp), x0 + w, getHeight() - (12.0f * this.dp));
        float total = 0;
        for (Object[] r : guideRows) total += guideRowH(r, w) + 6.0f * this.dp;
        this.listMax = Math.max(0.0f, total - this.listRect.height());
        if (this.listScroll > this.listMax) this.listScroll = this.listMax;
    }

    float guideRowH(Object[] r, float w) {
        int kind = (Integer) r[0];
        if (kind == 0) return 34.0f * this.dp;
        if (kind == 3 || kind == 2) return 40.0f * this.dp;
        this.text.setTextSize(12.0f * this.dp);
        int lines = r[3] == null ? 0 : wrap((String) r[3], w - 64.0f * this.dp).size();
        return (30.0f + lines * 16.0f + (r[4] != null ? 18.0f : 0.0f) + 10.0f) * this.dp;
    }

    void drawGuide(Canvas canvas) {
        RectF lr = this.listRect;
        float w = lr.width();
        canvas.save();
        canvas.clipRect(lr.left - 4.0f * this.dp, lr.top, lr.right + 4.0f * this.dp, lr.bottom);
        float y = lr.top - this.listScroll;
        for (Object[] r : guideRows) {
            float h = guideRowH(r, w);
            if (y + h > lr.top && y < lr.bottom) {
                int kind = (Integer) r[0];
                this.text.setTextAlign(Paint.Align.LEFT);
                if (kind == 0) {
                    this.text.setFakeBoldText(true);
                    this.text.setTextSize(11.0f * this.dp);
                    this.text.setColor(SolarSimTheme.SOLAR);
                    canvas.drawText((String) r[2], lr.left + 4.0f * this.dp, y + 24.0f * this.dp, this.text);
                    this.text.setFakeBoldText(false);
                    if (r[3] != null) {
                        this.text.setTextAlign(Paint.Align.RIGHT);
                        this.text.setColor(0x99FFFFFF);
                        canvas.drawText((String) r[3], lr.right - 4.0f * this.dp, y + 24.0f * this.dp, this.text);
                    }
                } else if (kind == 3) {
                    this.text.setTextSize(12.0f * this.dp);
                    this.text.setColor(0x80FFFFFF);
                    canvas.drawText((String) r[2], lr.left + 14.0f * this.dp, y + 25.0f * this.dp, this.text);
                } else {
                    boolean locked = kind == 2;
                    this.paint.setStyle(Paint.Style.FILL);
                    this.paint.setColor(locked ? 0x40141B2E : 0xD9141B2E);
                    this.rf.set(lr.left, y, lr.right, y + h);
                    canvas.drawRoundRect(this.rf, 14.0f * this.dp, 14.0f * this.dp, this.paint);
                    this.paint.setStyle(Paint.Style.STROKE);
                    this.paint.setStrokeWidth(1.0f * this.dp);
                    this.paint.setColor(locked ? 0x1FFFFFFF : 0x38FFFFFF);
                    canvas.drawRoundRect(this.rf, 14.0f * this.dp, 14.0f * this.dp, this.paint);
                    this.paint.setStyle(Paint.Style.FILL);
                    this.icons.draw(canvas, (Integer) r[1], lr.left + 26.0f * this.dp, y + (locked ? h / 2.0f : 22.0f * this.dp), 9.0f * this.dp, locked ? 0x40FFFFFF : 0xE6FFFFFF);
                    float tx = lr.left + 50.0f * this.dp;
                    this.text.setFakeBoldText(true);
                    this.text.setTextSize(14.0f * this.dp);
                    this.text.setColor(locked ? 0x50FFFFFF : 0xFFFFFFFF);
                    canvas.drawText((String) r[2], tx, y + (locked ? h / 2.0f + 5.0f * this.dp : 26.0f * this.dp), this.text);
                    this.text.setFakeBoldText(false);
                    if (locked) {
                        this.text.setTextAlign(Paint.Align.RIGHT);
                        this.text.setTextSize(11.0f * this.dp);
                        this.text.setColor(0x50FFFFFF);
                        canvas.drawText((String) r[3], lr.right - 14.0f * this.dp, y + h / 2.0f + 4.0f * this.dp, this.text);
                    } else {
                        float ly = y + 26.0f * this.dp;
                        this.text.setTextSize(12.0f * this.dp);
                        this.text.setColor(0xCCFFFFFF);
                        if (r[3] != null) {
                            for (String line : wrap((String) r[3], w - 64.0f * this.dp)) {
                                ly += 16.0f * this.dp;
                                canvas.drawText(line, tx, ly, this.text);
                            }
                        }
                        if (r[4] != null) {
                            ly += 18.0f * this.dp;
                            this.text.setTextSize(11.0f * this.dp);
                            this.text.setColor(SolarSimTheme.SOLAR);
                            fitText((String) r[4], w - 64.0f * this.dp, 11.0f * this.dp);
                            canvas.drawText((String) r[4], tx, ly, this.text);
                        }
                    }
                }
            }
            y += h + 6.0f * this.dp;
        }
        canvas.restore();
    }

    void buildKeysUi() {
        this.uiN = 0;
        topBack(this.controls.title());
        this.controls.build();
    }

    void buildCreditsUi() {
        this.uiN = 0;
        topBack("Special thanks");
        float width = getWidth();
        float fMin = Math.min(width - ((12.0f * this.dp) * 2.0f), 480.0f * this.dp);
        float f = (width - fMin) / 2.0f;
        float f2 = f + fMin;
        float y = this.topBarH + (10.0f * this.dp);
        float h = 60.0f * this.dp;
        float gap = 8.0f * this.dp;
        btn(0, 14, 0, "THANK YOU TO THE COMPOSERS", false, f, y, f2, y + h).sub = "whose free space music makes this galaxy feel alive";
        y += h + gap;
        for (String[] c : CREDITS) {
            btn(0, 11, Icons.NOTE, c[0], false, f, y, f2, y + h).sub = c[1];
            y += h + gap;
        }
    }

    private static final int U_O_MOTION = U_MOD_MENU + 100, U_O_CONTRAST = U_MOD_MENU + 101;
    private static final int U_O_GJ_ACCOUNT = U_MOD_MENU + 210, U_GJ_USER = U_MOD_MENU + 211,
            U_GJ_TOKEN = U_MOD_MENU + 212, U_GJ_SIGNIN = U_MOD_MENU + 213,
            U_GJ_SIGNOUT = U_MOD_MENU + 214, U_GJ_WEB = U_MOD_MENU + 215,
            U_GJ_OPEN_SIGNIN = U_MOD_MENU + 216;
    static final int U_T_SOCIAL_ACHIEVEMENTS = U_MOD_MENU + 220;
    static final int U_ACH_TAB_BASE = U_MOD_MENU + 221;
    static final int U_ACH_WEB = U_MOD_MENU + 230;
    private static final String[] ACH_TAB_LABELS = {
            "All (120)", "SP (25)", "Co-op (20)", "VS (25)", "Groundwork (25)", "Antimatter (24)"
    };
    boolean showPlatformSignIn, platformSubFromTitle, returnToAchBrowser;
    boolean showAchievementsBrowser;
    int achFilterTab, achReturnScreen = 1;
    private AchievementIcons achIcons;
    private final RectF achHeroRect = new RectF();
    private final RectF achHeroIconRect = new RectF();
    private final java.util.ArrayList<Object[]> achRowDraws = new java.util.ArrayList<>();
    String gjDraftUser = "", gjDraftToken = "", gjStatusMsg = "";

    AchievementIcons achievementIcons() {
        if (this.achIcons == null) {
            this.achIcons = new AchievementIcons();
            this.achIcons.load(getContext());
        }
        return this.achIcons;
    }

    void openAchievementsBrowser() {
        this.socialMenu = false;
        this.showCredits = this.showKeys = this.showPlatformSignIn = false;
        this.returnToAchBrowser = false;
        this.achReturnScreen = this.screen == 4 ? 1 : this.screen;
        this.showAchievementsBrowser = true;
        this.listScroll = 0.0f;
        this.screen = 4;
    }

    void buildAchievementsBrowserUi() {
        this.uiN = 0;
        this.achRowDraws.clear();
        topBack("Achievements & Trophies");
        float d = this.dp;
        float width = getWidth();
        float panelW = Math.min(width - 24.0f * d, 620.0f * d);
        float left = (width - panelW) / 2.0f;
        float right = left + panelW;
        float y = this.topBarH + 8.0f * d;

        // "Stats on Web" button at top-right of the header strip
        float webW = 118.0f * d;
        float webH = 30.0f * d;
        btn(U_ACH_WEB, ST_SOCIAL, 0, "Stats on Web", false, right - webW, this.topBarH - webH - 8.0f * d, right, this.topBarH - 8.0f * d);

        // Hero card: Master of the Cosmos (square cosmic emblem + per-platform counts)
        float heroH = 82.0f * d;
        this.achHeroRect.set(left, y, right, y + heroH);
        float sqHero = 62.0f * d;
        this.achHeroIconRect.set(left + 10.0f * d, y + (heroH - sqHero) / 2.0f, left + 10.0f * d + sqHero, y + (heroH + sqHero) / 2.0f);
        y += heroH + 8.0f * d;

        PlatformServices ps = platformHooks.services();
        if (ps.supportsManualSignIn()) {
            float utilH = 30.0f * d;
            float utilGap = 6.0f * d;
            float utilHalf = (panelW - utilGap) / 2.0f;
            String acctLabel = ps.isSignedIn() && ps.signedInUser() != null && !ps.signedInUser().isEmpty()
                    ? "Game Jolt: " + ps.signedInUser()
                    : "Sign in to Game Jolt";
            Btn gjAcctBtn = btn(U_GJ_OPEN_SIGNIN, 12, 0, acctLabel, !ps.isSignedIn(), left, y, left + utilHalf, y + utilH);
            gjAcctBtn.sub = null;
            Btn gjWebBtn = btn(U_GJ_WEB, 12, 0, "Open on Game Jolt", false, left + utilHalf + utilGap, y, right, y + utilH);
            gjWebBtn.sub = null;
            y += utilH + 8.0f * d;
        }

        // 6 category filter tabs
        float tabGap = 4.0f * d;
        float tabH = 30.0f * d;
        float tabW = (panelW - tabGap * (ACH_TAB_LABELS.length - 1)) / ACH_TAB_LABELS.length;
        for (int t = 0; t < ACH_TAB_LABELS.length; t++) {
            float tx = left + t * (tabW + tabGap);
            Btn tb = btn(U_ACH_TAB_BASE + t, 12, 0, ACH_TAB_LABELS[t], this.achFilterTab == t, tx, y, tx + tabW, y + tabH);
            tb.sub = null;
        }
        y += tabH + 8.0f * d;

        this.listRect.set(left, y, right, getHeight() - 32.0f * d);
        AchievementTracker tr = platformHooks.achievements();
        java.util.List<AchievementCatalog.Entry> entries = AchievementCatalog.byTab(this.achFilterTab);
        float rowH = 60.0f * d;
        float gap = 6.0f * d;
        float ry = this.listRect.top + 2.0f * d - this.listScroll;
        for (AchievementCatalog.Entry e : entries) {
            boolean unlocked = tr != null && tr.isUnlocked(e.id);
            int curProg = tr != null ? tr.progressOf(e.id) : 0;
            if (ry + rowH >= this.listRect.top && ry <= this.listRect.bottom) {
                this.achRowDraws.add(new Object[]{
                        new RectF(left, ry, right, ry + rowH),
                        e,
                        Boolean.valueOf(unlocked),
                        Integer.valueOf(curProg)
                });
            }
            ry += rowH + gap;
        }
        this.listMax = Math.max(0.0f, (ry + this.listScroll) - this.listRect.bottom);
        if (this.listScroll > this.listMax) this.listScroll = this.listMax;
    }

    private void drawAchievementsHeroAndRows(Canvas canvas) {
        float d = this.dp;
        AchievementTracker tr = platformHooks.achievements();
        AchievementIcons icons = achievementIcons();
        int baseDone = tr != null ? tr.baseUnlockedCount() : 0;
        int totalDone = tr != null ? tr.totalUnlockedCount() : 0;
        boolean platDone = tr != null && tr.isPlatinumUnlocked();
        String platName = tr != null ? tr.platformName() : "Standalone";

        // Hero card backdrop
        this.paint.setStyle(Paint.Style.FILL);
        this.paint.setColor(0xE8101829);
        canvas.drawRoundRect(this.achHeroRect, 10.0f * d, 10.0f * d, this.paint);
        this.paint.setStyle(Paint.Style.STROKE);
        this.paint.setStrokeWidth(1.5f * d);
        this.paint.setColor(platDone ? 0xFFE8F0FF : 0xFF4B6B94);
        canvas.drawRoundRect(this.achHeroRect, 10.0f * d, 10.0f * d, this.paint);
        this.paint.setStyle(Paint.Style.FILL);

        // Square Master of the Cosmos emblem
        int heroPx = Math.max(48, Math.round(this.achHeroIconRect.width()));
        android.graphics.Bitmap heroBmp = icons.getBitmap("solarsim_platinum", heroPx, platDone || baseDone > 0);
        if (heroBmp != null) {
            canvas.drawBitmap(heroBmp, null, this.achHeroIconRect, this.paint);
        }

        float tx = this.achHeroIconRect.right + 12.0f * d;
        float tw = this.achHeroRect.right - tx - 12.0f * d;
        this.text.setTextAlign(Paint.Align.LEFT);
        this.text.setFakeBoldText(true);
        this.text.setColor(platDone ? 0xFFFFE082 : 0xFFFFFFFF);
        this.text.setTextSize(15.0f * d);
        canvas.drawText(fitLine("Master of the Cosmos" + (platDone ? " ★" : ""), tw, 15.0f * d),
                tx, this.achHeroRect.top + 23.0f * d, this.text);

        this.text.setFakeBoldText(false);
        this.text.setColor(0xFF9AC4E8);
        this.text.setTextSize(11.0f * d);
        String meta = platName + " · Base " + baseDone + "/" + AchievementCatalog.BASE_COUNT
                + " · Total " + totalDone + "/" + AchievementCatalog.TOTAL_COUNT
                + " (per-platform)";
        canvas.drawText(fitLine(meta, tw, 11.0f * d), tx, this.achHeroRect.top + 40.0f * d, this.text);

        // Base progress bar
        float barTop = this.achHeroRect.top + 48.0f * d;
        float barH = 8.0f * d;
        this.tmpRect.set(tx, barTop, tx + tw, barTop + barH);
        this.paint.setColor(0xFF1F2A44);
        canvas.drawRoundRect(this.tmpRect, 4.0f * d, 4.0f * d, this.paint);
        float frac = Math.max(0.0f, Math.min(1.0f, baseDone / (float) AchievementCatalog.BASE_COUNT));
        if (frac > 0.0f) {
            this.tmpRect.set(tx, barTop, tx + tw * frac, barTop + barH);
            this.paint.setColor(platDone ? 0xFFFFE082 : 0xFF71CDE9);
            canvas.drawRoundRect(this.tmpRect, 4.0f * d, 4.0f * d, this.paint);
        }

        String statsLine = tr == null ? ""
                : "Peak Pop: " + tr.stat("peakPop") + "M · Max Systems: " + tr.stat("maxSystems")
                  + " · Visited: " + tr.stat("systemsVisited") + " · Guide: " + tr.stat("guideEntries");
        this.text.setColor(0xFFB4C3DC);
        this.text.setTextSize(10.0f * d);
        canvas.drawText(fitLine(statsLine, tw, 10.0f * d), tx, this.achHeroRect.bottom - 10.0f * d, this.text);

        // Clipped scrollable rows
        canvas.save();
        canvas.clipRect(this.listRect.left - 2.0f * d, this.listRect.top, this.listRect.right + 2.0f * d, this.listRect.bottom);
        for (Object[] row : this.achRowDraws) {
            RectF r = (RectF) row[0];
            AchievementCatalog.Entry e = (AchievementCatalog.Entry) row[1];
            boolean unlocked = ((Boolean) row[2]).booleanValue();
            int curProg = ((Integer) row[3]).intValue();
            boolean masked = e.secret && !unlocked;

            this.paint.setStyle(Paint.Style.FILL);
            this.paint.setColor(unlocked ? 0xE6142238 : 0xCC0D1326);
            canvas.drawRoundRect(r, 8.0f * d, 8.0f * d, this.paint);
            this.paint.setStyle(Paint.Style.STROKE);
            this.paint.setStrokeWidth(1.0f * d);
            this.paint.setColor(unlocked ? (e.pack == AchievementCatalog.Pack.PLATINUM ? 0xFFE8F0FF : 0xFF71CDE9) : 0xFF283452);
            canvas.drawRoundRect(r, 8.0f * d, 8.0f * d, this.paint);
            this.paint.setStyle(Paint.Style.FILL);

            float sq = 46.0f * d;
            float ix = r.left + 8.0f * d;
            float iy = r.top + (r.height() - sq) / 2.0f;
            String iconKey = e.displayIconKey(unlocked);
            android.graphics.Bitmap bmp = icons.getBitmap(iconKey, Math.max(32, Math.round(sq)), unlocked || masked);
            if (bmp != null) {
                this.tmpRect.set(ix, iy, ix + sq, iy + sq);
                canvas.drawBitmap(bmp, null, this.tmpRect, this.paint);
            }

            float rx = ix + sq + 10.0f * d;
            float rw = r.right - rx - 10.0f * d;
            String badge = unlocked ? "UNLOCKED" : masked ? "SECRET" : e.conditional ? "CONDITIONAL" : e.mode.name();
            float badgeW = 68.0f * d;

            this.text.setTextAlign(Paint.Align.LEFT);
            this.text.setFakeBoldText(true);
            this.text.setColor(unlocked ? 0xFFFFFFFF : masked ? 0xFFAAB4CE : 0xFFD4DEEE);
            this.text.setTextSize(13.0f * d);
            canvas.drawText(fitLine(e.displayTitle(unlocked), rw - badgeW - 6.0f * d, 13.0f * d),
                    rx, r.top + 20.0f * d, this.text);

            this.text.setTextAlign(Paint.Align.RIGHT);
            this.text.setTextSize(9.5f * d);
            this.text.setColor(unlocked ? 0xFF7CDD9E : masked ? 0xFFB894F6 : 0xFF7A8FB4);
            canvas.drawText(badge, r.right - 10.0f * d, r.top + 19.0f * d, this.text);

            this.text.setTextAlign(Paint.Align.LEFT);
            this.text.setFakeBoldText(false);
            this.text.setColor(unlocked ? 0xFFB9CDE8 : 0xFF8395B4);
            this.text.setTextSize(10.5f * d);
            canvas.drawText(fitLine(e.displayDescription(unlocked), rw, 10.5f * d),
                    rx, r.top + 36.0f * d, this.text);

            if (!unlocked && !masked && e.progressTarget > 1) {
                float pTop = r.top + 45.0f * d;
                float pH = 5.0f * d;
                float pW = rw - 54.0f * d;
                this.tmpRect.set(rx, pTop, rx + pW, pTop + pH);
                this.paint.setColor(0xFF1D2740);
                canvas.drawRoundRect(this.tmpRect, 2.5f * d, 2.5f * d, this.paint);
                float pf = Math.max(0.0f, Math.min(1.0f, curProg / (float) e.progressTarget));
                if (pf > 0.0f) {
                    this.tmpRect.set(rx, pTop, rx + pW * pf, pTop + pH);
                    this.paint.setColor(0xFF71CDE9);
                    canvas.drawRoundRect(this.tmpRect, 2.5f * d, 2.5f * d, this.paint);
                }
                this.text.setTextAlign(Paint.Align.RIGHT);
                this.text.setTextSize(9.0f * d);
                this.text.setColor(0xFF9AB0CE);
                canvas.drawText(curProg + "/" + e.progressTarget, r.right - 10.0f * d, pTop + 5.0f * d, this.text);
                this.text.setTextAlign(Paint.Align.LEFT);
            }
        }
        canvas.restore();
    }

    private static String subOf(ModScreen.Entry e) { return e.sub().isEmpty() ? null : e.sub(); }

    void buildPlatformSignInUi() {
        this.uiN = 0;
        PlatformServices ps = platformHooks.services();
        topBack("Game Jolt Sign In");
        float width = getWidth();
        float fMin = Math.min(width - ((12.0f * this.dp) * 2.0f), 480.0f * this.dp);
        float f = (width - fMin) / 2.0f;
        float f2 = f + fMin;
        float y = this.topBarH + (14.0f * this.dp);
        float row = 56.0f * this.dp, gap = 10.0f * this.dp;
        String status = ps.accountStatus();
        Btn st = btn(0, 14, 0, ps.isSignedIn() ? "SIGNED IN AS " + (ps.signedInUser() == null ? "" : ps.signedInUser().toUpperCase(Locale.US)) : "GAME JOLT ACCOUNT", false, f, y, f2, y + row);
        st.sub = (gjStatusMsg != null && !gjStatusMsg.isEmpty()) ? gjStatusMsg : (status != null ? status : "Enter your Game Jolt username and Game Token");
        y += row + gap;
        if (ps.isSignedIn()) {
            btn(U_GJ_SIGNOUT, 11, U_GAL_BACK, "Sign out", false, f, y, f2, y + row).sub = "Disconnect this Game Jolt account";
            y += row + gap;
            btn(U_GJ_WEB, 11, Icons.STAR, "Open on Game Jolt", false, f, y, f2, y + row).sub = "View trophies and scores in your browser";
        } else {
            btn(U_GJ_USER, 11, Icons.HELP, gjDraftUser.isEmpty() ? "Username (tap to enter)" : "Username: " + gjDraftUser, false, f, y, f2, y + row).sub = "Your Game Jolt profile username";
            y += row + gap;
            String mask = gjDraftToken.isEmpty() ? "Game Token (tap to enter)" : "Game Token: ••••••••";
            btn(U_GJ_TOKEN, 11, Icons.HELP, mask, false, f, y, f2, y + row).sub = "Found under Game Token on your Game Jolt profile";
            y += row + gap;
            Btn go = btn(U_GJ_SIGNIN, 11, Icons.FLAG, "Sign in to Game Jolt", true, f, y, f2, y + row);
            go.sub = "Verify credentials and sync queued trophies";
            go.off = gjDraftUser.trim().isEmpty() || gjDraftToken.trim().isEmpty();
            y += row + gap;
            btn(U_GJ_WEB, 11, Icons.STAR, "Open Game Jolt page", false, f, y, f2, y + row).sub = "Browse trophies and scores in your browser";
        }
    }

    void buildOptionsUi() {
        String str;
        this.uiN = 0;
        if (this.showAchievementsBrowser) {
            buildAchievementsBrowserUi();
            return;
        }
        if (this.showPlatformSignIn) {
            buildPlatformSignInUi();
            return;
        }
        if (this.showCredits) {
            buildCreditsUi();
            return;
        }
        if (this.showKeys) {
            buildKeysUi();
            return;
        }
        topBack("Options");
        float width = getWidth();
        float fMin = Math.min(width - ((12.0f * this.dp) * 2.0f), 480.0f * this.dp);
        float f = (width - fMin) / 2.0f;
        float f2 = f + fMin;
        this.listRect.set(f, this.topBarH + (6.0f * this.dp), f2, getHeight() - (34.0f * this.dp));
        float y = this.listRect.top + (4.0f * this.dp) - this.listScroll;
        float row = 56.0f * this.dp, gap = 8.0f * this.dp, head = 30.0f * this.dp;
        // sound: three volume sliders (0 is off)
        y = optHead("SOUND", f, f2, y, head);
        y = volRow(U_O_VOL_MASTER, "Master volume", this.volMaster, f, f2, y, row) + gap;
        y = volRow(U_O_VOL_MUSIC, "Music", this.volMusic, f, f2, y, row) + gap;
        y = volRow(U_O_VOL_SFX, "Sound effects", this.volSfx, f, f2, y, row) + gap;
        // display
        y = optHead("DISPLAY", f, f2, y + 4.0f * this.dp, head);
        if (vis(y, row)) btn(U_O_TRAILS, 15, 0, "Orbit trails", this.trails, f, y, f2, y + row).sub = "Fading lines behind moving bodies";
        y += row + gap;
        if (vis(y, row)) btn(U_O_LABELS, 15, 0, "Body labels", this.showLabels, f, y, f2, y + row).sub = "Names next to planets and stars";
        y += row + gap;
        if (vis(y, row)) btn(U_O_WIND, 15, 0, "Ambient solar wind", this.ambientWind, f, y, f2, y + row).sub = "Stars gently shed glowing gas";
        y += row + gap;
        if (vis(y, row)) {
            Btn sb = btn(0, 14, 0, "UI SCALE", false, f + (4.0f * this.dp), y, f + (110.0f * this.dp), y + row);
            sb.sub = UI_SCALE_SUBS[this.uiScale];
            selector(U_O_SCALE_PREV, U_O_SCALE_NEXT, UI_SCALE_NAMES[this.uiScale], null, f + (116.0f * this.dp), y, f2, y + row);
        }
        y += row + gap;
        // simulation
        y = optHead("SIMULATION", f, f2, y + 4.0f * this.dp, head);
        if (vis(y, row)) {
            Btn btn = btn(0, 14, 0, "PHYSICS", false, f + (4.0f * this.dp), y, f + (110.0f * this.dp), y + row);
            btn.sub = this.quality == 0 ? "faster" : this.quality == 2 ? "most accurate" : "recommended";
            selector(U_O_Q_PREV, U_O_Q_NEXT, QUALITY_NAMES[this.quality], null, f + (116.0f * this.dp), y, f2, y + row);
        }
        y += row + gap;
        if (this.civ != null && this.currentSlot >= 0) {
            if (vis(y, row)) {
                Btn rateButton = btn(U_O_ORBIT_RATE, 11, 0,
                        "Orbital motion: " + (orbitRate > PHYS_MUL + 0.001 ? "Legacy (10x)" : "Standard"),
                        orbitRate > PHYS_MUL + 0.001, f, y, f2, y + row);
                rateButton.sub = "Per-world pace; economy time stays unchanged";
                rateButton.off = this.coop != null && !this.coop.host();
            }
            y += row + gap;
        }
        // more
        y = optHead("MORE", f, f2, y + 4.0f * this.dp, head);
        if (this.controls.mode != Controls.TOUCH) { // touch has no keys or buttons to set
            if (vis(y, row)) btn(U_O_KEYS, 11, Icons.HELP, this.controls.title(), false, f, y, f2, y + row).sub = this.controls.mode == Controls.PAD
                    ? Controls.familyName(this.controls.family()) + " · see and change every button" : "See and change every key";
            y += row + gap;
        }
        if (vis(y, row)) btn(U_O_THANKS, 11, Icons.NOTE, "Special thanks", false, f, y, f2, y + row).sub = "The composers of the game's music";
        y += row + gap;
        // events (A6): what news, warnings and crises do to the game speed
        y = optHead("EVENTS", f, f2, y + 4.0f * this.dp, head); // below MORE, so the rows above keep their place
        String[] evSub = {"Things that already happened", "Trouble building up", "Something of yours at risk"};
        for (int k = 0; k < CivView.EV_NAMES.length; k++) {
            if (vis(y, row)) {
                Btn eb = btn(0, 14, 0, CivView.EV_NAMES[k].toUpperCase(Locale.US), false, f + (4.0f * this.dp), y, f + (110.0f * this.dp), y + row);
                eb.sub = evSub[k];
                selector(U_O_EV + 2 * k, U_O_EV + 2 * k + 1, CivView.ACT_NAMES[CivView.evAct[k]], null, f + (116.0f * this.dp), y, f2, y + row);
            }
            y += row + gap;
        }
        // performance: last, so every row above keeps its place
        y = optHead("PERFORMANCE", f, f2, y + 4.0f * this.dp, head);
        if (vis(y, row)) btn(U_O_FPS, 15, 0, "FPS counter", this.showFps, f, y, f2, y + row).sub = "Frames per second in the corner";
        y += row + gap;
        if (vis(y, row)) {
            Btn bb = btn(U_O_BENCH, 11, Icons.HELP, "Run benchmark", false, f, y, f2, y + row);
            boolean inGame = gamePauseReturnFromOptions || hasLiveCoop();
            bb.sub = inGame ? "Return to the title screen first" : "Takes 2 minutes · sends anonymous specs and results to solarsim.fun";
            bb.off = inGame;
        }
        y += row + gap;
        if (platformHooks.services().supportsManualSignIn()) {
            PlatformServices ps = platformHooks.services();
            y = optHead("ACCOUNT", f, f2, y + 4.0f * this.dp, head);
            if (vis(y, row)) {
                Btn gjBtn = btn(U_O_GJ_ACCOUNT, 11, Icons.FLAG,
                        ps.isSignedIn() ? "Game Jolt: " + ps.signedInUser() : "Game Jolt: Sign in",
                        ps.isSignedIn(), f, y, f2, y + row);
                String st = ps.accountStatus();
                gjBtn.sub = st != null ? st : "Connect your Game Jolt account for trophies & scores";
            }
            y += row + gap;
        }
        if (ModScreen.present()) { // a build that runs no mod code has nothing for these to change
            y = optHead("MOD SCREENS", f, f2, y + 4.0f * this.dp, head);
            if (vis(y, row)) btn(U_O_MOTION, 15, 0, "Reduce motion", this.reduceMotion, f, y, f2, y + row).sub = "Mod screens open without sliding or fading";
            y += row + gap;
            if (vis(y, row)) btn(U_O_CONTRAST, 15, 0, "High contrast", this.highContrast, f, y, f2, y + row).sub = "Mod screens in black, white and yellow";
            y += row + gap;
            java.util.List<ModScreen.Entry> mods = modEntries("OPTIONS");
            for (int k = 0; k < mods.size(); k++) {
                if (vis(y, row)) btn(U_MOD_MENU + k, 11, Icons.HELP, mods.get(k).label(), false, f, y, f2, y + row).sub = subOf(mods.get(k));
                y += row + gap;
            }
        }
        y += 2.0f * gap;
        if (vis(y, 54.0f * this.dp)) {
            Btn btn2 = btn(U_O_WIPE, 11, U_GAL_BACK, System.currentTimeMillis() - this.wipeArmed < 4000L ? "Tap again to confirm" : "Delete all saved games", false, f, y, f2, y + (54.0f * this.dp));
            btn2.sub = this.slots.size() + " saved galax" + (this.slots.size() == 1 ? "y" : "ies");
            btn2.off = this.slots.isEmpty();
        }
        y += 54.0f * this.dp + gap;
        this.listMax = Math.max(0.0f, (y + this.listScroll) - this.listRect.bottom);
        if (this.listScroll > this.listMax) this.listScroll = this.listMax;
    }

    /** whether a row starting at y is (partly) inside the scrolling list */
    boolean vis(float y, float h) {
        return y + h > this.listRect.top && y < this.listRect.bottom;
    }

    /** a small section heading in the options list */
    float optHead(String t, float l, float r, float y, float h) {
        if (vis(y, h)) btn(0, 14, 0, t, false, l + (4.0f * this.dp), y, r, y + h);
        return y + h;
    }

    /** a volume row: its name and level on the left, the slider on the right */
    float volRow(int id, String name, float val, float l, float r, float y, float h) {
        if (vis(y, h)) {
            btn(0, ST_PANEL, 0, null, false, l, y, r, y + h);
            btn(0, 14, 0, name.toUpperCase(java.util.Locale.US), false, l + (14.0f * this.dp), y, l + (150.0f * this.dp), y + h).sub = val <= 0.001f ? "Off" : Math.round(val * 100) + "%";
            btn(id, 12, 0, null, false, l + (150.0f * this.dp), y, r - (6.0f * this.dp), y + h).val = val;
        }
        return y + h;
    }

    final CloudSaves cloud = new CloudSaves(this);

    void buildSavesUi() {
        this.uiN = 0;
        topBack(cloud.open ? "Cloud Saves" : "Saved Games");
        if (cloud.open) {
            cloud.build();
            return;
        }
        float width = getWidth();
        float height = getHeight();
        float f = 12.0f * this.dp;
        float fMin = Math.min(width - (2.0f * f), 560.0f * this.dp);
        float f2 = (width - fMin) / 2.0f;
        float f3 = f2 + fMin;
        this.listRect.set(f2, this.topBarH + (6.0f * this.dp), f3, height - f);
        if (this.slots.isEmpty()) {
            btn(U_T_NEW, 11, U_GEN_SHAPE_NEXT, "Create a galaxy", true, f2, (60.0f * this.dp) + this.listRect.top, f3, (116.0f * this.dp) + this.listRect.top).sub = "Your galaxies are saved automatically";
            btn(CloudSaves.U_OPEN, 11, 16, "Cloud saves", false, f2, (124.0f * this.dp) + this.listRect.top, f3, (176.0f * this.dp) + this.listRect.top);
            return;
        }
        float f4 = 88.0f * this.dp;
        float f5 = 8.0f * this.dp;
        float f6 = this.listRect.top - this.listScroll;
        if (f6 + 52.0f * this.dp > this.listRect.top) btn(CloudSaves.U_OPEN, 11, 16, "Cloud saves", false, f2, f6, f3, f6 + 52.0f * this.dp);
        f6 += 60.0f * this.dp;
        long jCurrentTimeMillis = System.currentTimeMillis();
        boolean z = jCurrentTimeMillis - this.deleteArmedAt < 4000;
        int i = 0;
        while (true) {
            int i2 = i;
            if (i2 >= this.slots.size()) {
                break;
            }
            SlotInfo slotInfo = this.slots.get(i2);
            if (f6 + f4 > this.listRect.top && f6 < this.listRect.bottom) {
                btn(slotInfo.id + U_SLOT, 16, 0, slotInfo.name, slotInfo.id == this.currentSlot, f2, f6, f3, f6 + f4).sub = slotInfo.old ? OLD_SAVE : (slotInfo.creative ? "Creative · " : "Civilization · ") + Galaxy.TYPE_NAMES[(int) clamp(slotInfo.type, 0.0d, 4.0d)] + " · " + slotInfo.n + " stars · " + slotInfo.hab + "% life · " + Galaxy.LANE_NAMES[(int) clamp(slotInfo.lanes & 15, 0.0d, WIND_A)] + " lanes" + ((slotInfo.lanes >> 4) > 0 && slotInfo.gen >= 8 ? " · " + (slotInfo.lanes >> 4) + "% hazard" : "") + "\nAt " + slotInfo.currentName + " · " + (slotInfo.visited.length() == 0 ? 0 : slotInfo.visited.split(",").length) + " visited · " + ago(jCurrentTimeMillis - slotInfo.savedAt);
                float f7 = 36.0f * this.dp;
                btn(slotInfo.id + U_SLOT_DEL, 1, U_GAL_BACK, null, z && this.deleteArmed == slotInfo.id, (f3 - (8.0f * this.dp)) - f7, f6 + (8.0f * this.dp), f3 - (8.0f * this.dp), (8.0f * this.dp) + f6 + f7).off = false;
            }
            f6 += f4 + f5;
            i = i2 + 1;
        }
        this.listMax = Math.max(0.0f, ((this.listScroll + f6) - this.listRect.top) - this.listRect.height());
        if (this.listScroll > this.listMax) {
            this.listScroll = this.listMax;
        }
    }

    static String ago(long j) {
        long j2 = j / 60000;
        if (j2 < 1) {
            return "just now";
        }
        if (j2 < 60) {
            return j2 + " min ago";
        }
        long j3 = j2 / 60;
        return j3 < 24 ? j3 + " h ago" : (j3 / 24) + " d ago";
    }

    void onScreenUi(int i) {
        if (this.screen == 3 && cloud.onUi(i)) return;
        if (this.controls.onUi(i)) return;
        if (i >= U_MOD_MENU && i < U_MOD_MENU + MAX_MOD_MENU) {
            pressModEntry(this.screen == 1 ? "TITLE" : "OPTIONS", i - U_MOD_MENU);
            return;
        }
        if (i == U_O_MOTION || i == U_O_CONTRAST) {
            if (i == U_O_MOTION) this.reduceMotion = !this.reduceMotion;
            else this.highContrast = !this.highContrast;
            saveOptions();
            return;
        }
        if (i == U_T_SOCIAL_ACHIEVEMENTS) {
            openAchievementsBrowser();
            return;
        }
        if (i == U_ACH_WEB) {
            if (this.host != null && !this.host.openUrl("https://solarsim.fun/achievements")) {
                toast("Opening your browser is unavailable on this platform");
            }
            return;
        }
        if (i >= U_ACH_TAB_BASE && i < U_ACH_TAB_BASE + ACH_TAB_LABELS.length) {
            this.achFilterTab = i - U_ACH_TAB_BASE;
            this.listScroll = 0.0f;
            return;
        }
        if (i == U_O_GJ_ACCOUNT || i == U_GJ_OPEN_SIGNIN) {
            this.returnToAchBrowser = (i == U_GJ_OPEN_SIGNIN && this.showAchievementsBrowser);
            this.showAchievementsBrowser = false;
            this.showPlatformSignIn = true;
            this.gjStatusMsg = "";
            this.listScroll = 0.0f;
            if (i == U_O_GJ_ACCOUNT) this.platformSubFromTitle = false;
            this.screen = 4;
            return;
        }
        if (i == U_GJ_USER) {
            if (this.host != null) this.host.editText("Game Jolt Username", this.gjDraftUser, val -> {
                this.gjDraftUser = val == null ? "" : val.trim();
                postInvalidate();
            });
            return;
        }
        if (i == U_GJ_TOKEN) {
            if (this.host != null) this.host.editPassword("Game Jolt Game Token", val -> {
                this.gjDraftToken = val == null ? "" : val.trim();
                postInvalidate();
            });
            return;
        }
        if (i == U_GJ_SIGNIN) {
            this.gjStatusMsg = "Signing in…";
            PlatformServices ps = platformHooks.services();
            ps.signIn(this.gjDraftUser, this.gjDraftToken, msg -> {
                this.gjStatusMsg = msg == null ? "" : msg;
                if (ps.isSignedIn()) {
                    this.gjDraftToken = "";
                    toast("Signed in to Game Jolt as " + ps.signedInUser());
                } else if (msg != null && !msg.isEmpty()) {
                    toast(msg);
                }
                postInvalidate();
            });
            return;
        }
        if (i == U_GJ_SIGNOUT) {
            platformHooks.services().signOut();
            this.gjStatusMsg = "Signed out";
            this.gjDraftToken = "";
            toast("Signed out of Game Jolt");
            postInvalidate();
            return;
        }
        if (i == U_GJ_WEB) {
            platformHooks.services().openStoreAchievementsWeb();
            return;
        }
        if (modsMissingFor != null) {
            if (i == U_MISSING_MODS || i == U_MISSING_CLOSE) modsMissingFor = null;
            if (i == U_MISSING_MODS) openMods();
            return;
        }
        if (upgradeSlot >= 0) { if (i == U_UPGRADE_YES) confirmUpgrade(); else if (i == U_UPGRADE_NO) upgradeSlot = -1; return; }
        switch (i) {
            case U_T_SOCIAL:
                this.socialMenu = !this.socialMenu;
                if (this.socialMenu) {
                    socialNagFirst = socialDiscordFirst = 0;
                    this.nagShowInvitations = this.nagShowSearch = false;
                }
                break;
            case U_T_NAG_LOGIN:
                if (host == null || !host.nagLogin()) toast("NAG sign-in is not configured on this platform");
                break;
            case U_T_NAG_LOGOUT:
                if (host != null) host.nagLogout();
                break;
            case U_T_NAG_FIND:
                if (host != null) host.editText("Search Not a Glitch usernames", "",
                        username -> {
                            if (host != null && username != null && !username.isBlank()) {
                                nagShowSearch = true;
                                nagShowInvitations = false;
                                socialNagFirst = 0;
                                host.nagSearch(username);
                            }
                        });
                break;
            case U_T_NAG_INVITES:
                nagShowInvitations = !nagShowInvitations;
                nagShowSearch = false;
                socialNagFirst = 0;
                break;
            case U_T_NAG_DISCORD_SHARE:
                if (host != null && socialRoomCode() != null) host.nagDiscordShare(socialRoomCode());
                break;
            case U_T_NAG_ACTION_BASE:
            case U_T_NAG_ACTION_BASE + 1:
            case U_T_NAG_ACTION_BASE + 2:
                if (host == null) break;
                NagSocial.Snapshot state = host.nagSnapshot();
                int target = socialNagFirst + i - U_T_NAG_ACTION_BASE;
                if (nagShowSearch) {
                    java.util.List<SocialFriend> matches = host.nagSearchResults();
                    if (target >= 0 && target < matches.size() &&
                            "none".equals(matches.get(target).status))
                        host.nagAdd(matches.get(target).name);
                } else if (nagShowInvitations) {
                    java.util.List<NagSocial.Invitation> incoming = new java.util.ArrayList<>();
                    for (NagSocial.Invitation invite : state.invites)
                        if ("direct".equals(invite.kind) && "pending".equals(invite.status)
                                && state.profile.id.equals(invite.recipientId)
                                && invite.expiresAt > System.currentTimeMillis()) incoming.add(invite);
                    if (target >= 0 && target < incoming.size()) host.nagAcceptInvite(incoming.get(target).id);
                } else if (target >= 0 && target < state.friends.size()) {
                    NagSocial.Relationship friend = state.friends.get(target);
                    if ("incoming".equals(friend.status)) host.nagAcceptFriend(friend.friend.id);
                    else if ("accepted".equals(friend.status) && socialRoomCode() != null)
                        host.nagInvite(friend.friend.id, socialRoomCode());
                }
                break;
            case U_T_SOCIAL_DISCORD:
                if (this.host == null || !this.host.connectDiscord())
                    toast("Discord Social login is unavailable on this platform");
                else toast("Opening Discord authorization");
                break;
            case U_T_SOCIAL_INVITE_BASE:
            case U_T_SOCIAL_INVITE_BASE + 1:
            case U_T_SOCIAL_INVITE_BASE + 2:
            case U_T_SOCIAL_INVITE_BASE + 3:
            case U_T_SOCIAL_INVITE_BASE + 4:
            case U_T_SOCIAL_INVITE_BASE + 5:
            case U_T_SOCIAL_INVITE_BASE + 6:
            case U_T_SOCIAL_INVITE_BASE + 7:
                if (this.host == null || !hasLiveCoop()
                        || this.coop.net.relayCode == null
                        || this.coop.net.players() >= this.coop.net.maxPlayers) {
                    toast("Host or join a relay multiplayer room with an available seat first");
                    break;
                }
                java.util.List<SocialFriend> recipients = this.host.discordFriends();
                int idx = socialDiscordFirst + i - U_T_SOCIAL_INVITE_BASE;
                if (idx >= 0 && idx < recipients.size()) {
                    SocialFriend recipient = recipients.get(idx);
                    if (!this.host.inviteDiscord(recipient.id))
                        toast("Discord Social is not connected; invite not sent");
                    else toast("Sending Discord invite to " + recipient.name);
                }
                break;
            case U_T_SOCIAL_CLOSE:
                this.socialMenu = false;
                break;
            case U_T_SOCIAL_MESSAGES:
                openNativeMessages();
                break;
            case U_T_SOCIAL_FRIENDS:
                if (this.host != null && !this.host.openUrl("https://solarsim.fun/friends.html"))
                    toast("Opening your browser is unavailable on this platform");
                break;
            case U_T_SOCIAL_ACCOUNT:
                if (this.host != null && !this.host.openUrl("https://accounts.notaglitch.net/account.html"))
                    toast("Opening your browser is unavailable on this platform");
                break;
            case U_T_NEW /* 500 */:
                this.screen = 1;
                this.multiMenu = this.hostMenu = this.serverMenu = false;
                this.newChoice = false;
                this.singleMenu = true;
                break;
            case U_T_SINGLE:
                this.singleMenu = false;
                this.newChoice = false;
                this.hostNext = false;
                openCreate();
                break;
            case U_T_MULTI:
                this.singleMenu = false;
                this.newChoice = false;
                this.multiMenu = true;
                break;
            case U_T_HOST:
                refreshSlots();
                this.coopOpenJoin = prefs().getBoolean("coop.openJoin", false);
                this.hostMenu = true;
                break;
            case U_T_HOST_NEW:
                this.hostNext = true;
                this.newChoice = this.multiMenu = this.hostMenu = false;
                openCreate();
                break;
            case U_T_HOST_LOAD: {
                SlotInfo ls = lastCivSlot();
                if (ls == null) break;
                this.newChoice = this.multiMenu = this.hostMenu = false;
                openSlot(ls.id, this::startHosting);
                break;
            }
            case U_T_JOIN:
                askJoinCode();
                break;
            case U_T_RELAY:
                askRelay();
                break;
            case U_T_SERVERS:
                this.serverMenu = true;
                findServers();
                break;
            case U_T_ROSTER:
                if (hasLiveCoop()) {
                    this.rosterPage = 0;
                    this.codeShown = false;
                    this.diplomacyTarget = -1;
                    this.rosterMenu = true;
                }
                break;
            case U_T_ROSTER_CODE:
                this.codeShown = !this.codeShown;
                break;
            case U_T_RENAME_CIV:
                askCivilizationName();
                break;
            case U_T_ROSTER_PREV:
                this.rosterPage = Math.max(0, this.rosterPage - 1);
                break;
            case U_T_ROSTER_NEXT:
                this.rosterPage++;
                break;
            case U_T_ROSTER_ALLY:
            case U_T_ROSTER_ALLY + 1:
            case U_T_ROSTER_ALLY + 2:
                if (hasLiveCoop() && this.coop.vsMode()) {
                    java.util.List<String> members = this.coop.net.roster();
                    int at = this.rosterPage * 3 + (i - U_T_ROSTER_ALLY);
                    if (at >= 0 && at < members.size()) {
                        String[] parts = members.get(at).split("\t", 2);
                        try { this.diplomacyTarget = Integer.parseInt(parts[0]); }
                        catch (NumberFormatException ignored) { }
                    }
                }
                break;
            case U_T_DIP_ALLY:
            case U_T_DIP_WAR:
            case U_T_DIP_ALLIANCE_WAR:
            case U_T_DIP_PEACE:
            case U_T_DIP_CHARTS:
            case U_T_DIP_COHAB:
            case U_T_DIP_RECON:
                if (hasLiveCoop() && this.coop.vsMode() && this.diplomacyTarget >= 0) {
                    if (i == U_T_DIP_ALLY) this.coop.allianceAction(this.diplomacyTarget);
                    else if (i == U_T_DIP_CHARTS) this.coop.chartsAction(this.diplomacyTarget);
                    else if (i == U_T_DIP_COHAB) this.coop.cohabAction(this.diplomacyTarget);
                    else if (i == U_T_DIP_RECON) this.coop.reconAction(this.diplomacyTarget);
                    else this.coop.warAction(this.diplomacyTarget, i == U_T_DIP_ALLIANCE_WAR);
                    this.diplomacyTarget = -1;
                }
                break;
            case U_T_ADD_PRIVATE_SERVER:
                askPrivateServer();
                break;
            case U_T_SRV_REFRESH:
                findServers();
                break;
            case U_T_SRV_PREV:
                this.serverPage = Math.max(0, this.serverPage - 1);
                break;
            case U_T_SRV_NEXT:
                this.serverPage++;
                break;
            case U_T_HOST_PUBLIC:
                prefs().edit().putBoolean("coopPublic", !hostPublic()).apply();
                break;
            case U_T_HOST_ACCOUNT:
                prefs().edit().putBoolean("coopAccountOnline", !hostOnlineMode()).apply();
                toast(hostOnlineMode() ? "Online mode: NAG account required" : "Offline mode: guest accounts accepted");
                break;
            case U_T_HOST_PASS:
                askHostPassword();
                break;
            case U_T_HOST_CAPACITY:
                askHostCapacity();
                break;
            case U_T_HOST_MODE:
                prefs().edit().putString("coopGameMode", "vs".equals(hostGameMode()) ? "coop" : "vs").apply();
                toast("Host game mode: " + ("vs".equals(hostGameMode()) ? "VS." : "Co-op"));
                break;
            case U_T_VS_SPECIES:
                editVsCommander();
                break;
            case U_T_VS_MOD_SPECIES: // each of them in turn, then the commander's own again
                vsModSpeciesAt = vsModSpeciesAt + 1 >= vsModSpecies.size() ? -1 : vsModSpeciesAt + 1;
                break;
            case U_T_VS_START:
                startVsCivilization();
                break;
            case U_T_VS_SPAWN_FRIEND:
                askVsSpawnFriend();
                break;
            case U_T_VS_SPAWN_ALLOW:
                toggleVsNearbySpawns();
                break;
            case U_T_PLAYER_NAME:
                askPlayerName();
                break;
            case U_T_BROWSE_RELAYS:
                askBrowseRelays();
                break;
            case U_T_ADD_PRIVATE_RELAY:
                beginAddressEntry(true);
                break;
            case U_T_ADDRESS_IP:
                if (host != null) host.editText("IP address / hostname", addressHost,
                        input -> { addressHost = input == null ? "" : input.trim(); invalidate(); });
                break;
            case U_T_ADDRESS_PORT:
                if (host != null) host.editNumber("Port (1-65535)", addressPort,
                        input -> { addressPort = input == null ? "" : input.trim(); invalidate(); });
                break;
            case U_T_ADDRESS_SAVE:
                saveAddressEntry();
                break;
            case U_T_RELAY_PREV:
                relayPage = Math.max(0, relayPage - 1);
                break;
            case U_T_RELAY_NEXT:
                relayPage++;
                break;
            case U_T_RELAY_REFRESH:
                fetchPublicRelays();
                break;
            case U_T_RELAY_TOGGLE_BASE:
            case U_T_RELAY_TOGGLE_BASE + 1:
            case U_T_RELAY_TOGGLE_BASE + 2: {
                int relayCandidateIndex = relayPage * 3 + i - U_T_RELAY_TOGGLE_BASE;
                java.util.List<RelayDirectory.Entry> candidates = relayRows();
                if (relayCandidateIndex >= 0 && relayCandidateIndex < candidates.size()) toggleRelay(candidates.get(relayCandidateIndex).address);
                break;
            }
            case U_T_SRV:
            case U_T_SRV + 1:
            case U_T_SRV + 2:
            case U_T_SRV + 3: {
                int per = this.servers.size() > 4 ? 3 : 4;
                int k = this.serverPage * per + (i - U_T_SRV);
                if (i - U_T_SRV < per && k < this.servers.size()) joinListed(this.servers.get(k));
                break;
            }
            case U_T_NEW_BACK:
                if (this.vsSetup) cancelVsSetup();
                else if (this.rosterMenu && this.diplomacyTarget >= 0) this.diplomacyTarget = -1;
                else if (this.rosterMenu) this.rosterMenu = false;
                else if (this.addressMenu) this.addressMenu = false;
                else if (this.relayMenu) this.relayMenu = false;
                else if (this.serverMenu) this.serverMenu = false;
                else if (this.hostMenu) this.hostMenu = false;
                else if (this.multiMenu) this.multiMenu = false;
                else if (this.singleMenu) this.singleMenu = false;
                else this.newChoice = false;
                break;
            case U_T_CONTINUE /* 501 */:
                if (hasLiveCoop()) {
                    this.newChoice = this.singleMenu = this.multiMenu = this.hostMenu = this.serverMenu = this.rosterMenu = false;
                    this.screen = 0;
                    break;
                }
                int i2 = prefs().getInt("lastSlot", -1);
                if (slotById(i2) == null && !this.slots.isEmpty()) {
                    i2 = this.slots.get(0).id;
                }
                if (slotById(i2) != null) {
                    openSlot(i2, null);
                }
                break;
            case U_T_LEAVE_COOP:
                leaveCoop();
                refreshSlots();
                break;
            case U_T_SAVES /* 502 */:
                refreshSlots();
                this.listScroll = 0.0f;
                this.screen = 3;
                break;
            case U_T_OPTIONS /* 503 */:
                this.listScroll = 0.0f;
                this.screen = 4;
                break;
            case U_T_ACHIEVEMENTS:
                openAchievementsBrowser();
                break;
            case U_T_LEADERBOARDS:
                platformHooks.services().showLeaderboardsUi();
                break;
            case U_T_MODS:
                openMods();
                break;
            case U_T_QUIT /* 504 */:
                leaveCoop();
                saveGame();
                if (this.host != null) {
                    this.host.quit();
                }
                break;
            case U_T_SANDBOX /* 505 */:
                leaveCoop();
                saveGame();
                this.guide = new Guide();
                this.currentSlot = -1;
                this.civ = null;
                civView.civ = null;
                this.speedIdx = 6;
                this.galaxy = null;
                this.currentSystem = null;
                this.gSel = null;
                this.preset = 0;
                loadPreset(0);
                this.screen = 0;
                toast("Sandbox: everything goes. Tap Galaxy to create a galaxy.");
                break;
            case U_S_BACK /* 506 */:
                onBack();
                break;
            case 507:
            case 508:
            case 509:
            case U_C_STARS /* 514 */:
            case U_C_HAB /* 515 */:
            case 520:
            case 521:
            case 522:
            case 523:
            case 524:
            case 525:
            case 526:
            case 527:
            case 528:
            case 529:
            default:
                if (i >= U_SLOT_DEL) {
                    int i3 = i - U_SLOT_DEL;
                    long jCurrentTimeMillis = System.currentTimeMillis();
                    if (this.deleteArmed == i3 && jCurrentTimeMillis - this.deleteArmedAt < 4000) {
                        SlotInfo slotInfoSlotById = slotById(i3);
                        deleteSlot(i3);
                        this.deleteArmed = -1;
                        if (slotInfoSlotById != null) {
                            toast("Deleted " + slotInfoSlotById.name);
                        }
                    } else {
                        this.deleteArmed = i3;
                        this.deleteArmedAt = jCurrentTimeMillis;
                        toast("Tap ✕ again to delete");
                    }
                } else if (i >= U_SLOT) {
                    openSlot(i - U_SLOT, null);
                }
                break;
            case U_C_NAME /* 510 */:
                if (this.host != null) {
                    this.host.editText("Galaxy name", this.cName, new TextCallback() { // from class: com.solarsim.SimView.5
                        @Override // com.solarsim.SimView.TextCallback
                        public void done(String str) {
                            String strTrim = str.trim();
                            if (strTrim.length() > 0) {
                                SimView simView = SimView.this;
                                if (strTrim.length() > SimView.U_MENU_GAME) {
                                    strTrim = strTrim.substring(0, SimView.U_MENU_GAME);
                                }
                                simView.cName = strTrim;
                            }
                            if (SimView.this.cPreview != null) {
                                SimView.this.regenPreview();
                            }
                        }
                    });
                }
                break;
            case U_C_NAME_DICE /* 511 */:
                this.cName = Galaxy.randomName(new Random());
                regenPreview();
                break;
            case U_C_SHAPE_PREV /* 512 */:
            case U_C_SHAPE_NEXT /* 513 */:
                if (modeDecides(net.notaglitch.solarsim.api.registry.GameModeDef.Setup::shape)) break;
                this.cType = (((i != U_C_SHAPE_NEXT ? -1 : 1) + this.cType) + Galaxy.TYPE_NAMES.length) % Galaxy.TYPE_NAMES.length;
                regenPreview();
                break;
            case U_C_LANE_PREV /* 516 */:
            case U_C_LANE_NEXT /* 517 */:
                if (modeDecides(net.notaglitch.solarsim.api.registry.GameModeDef.Setup::lanes)) break;
                this.cLanes = (int) clamp((i != U_C_LANE_NEXT ? -1 : 1) + this.cLanes, 0.0d, Galaxy.LANE_NAMES.length - 1);
                regenPreview();
                break;
            case U_C_HAZ_PREV:
            case U_C_HAZ_NEXT:
                if (modeDecides(net.notaglitch.solarsim.api.registry.GameModeDef.Setup::hazards)) break;
                this.cHaz = (int) clamp((i != U_C_HAZ_NEXT ? -1 : 1) + this.cHaz, 0.0d, Galaxy.HAZ_STEPS.length - 1);
                if (this.cHaz > 0) toast("Hazard stars: " + Galaxy.HAZ_STEPS[this.cHaz] + "% of the stars are deadly, uninhabitable ones off the hyperlanes. Reach them with hardened satellites from a star base, and mine them for big rewards");
                regenPreview();
                break;
            case U_C_SEED_DICE /* 518 */:
                if (modeDecides(net.notaglitch.solarsim.api.registry.GameModeDef.Setup::seed)) break;
                this.cSeed = new Random().nextInt(999999) + 1;
                regenPreview();
                break;
            case U_C_RIVALS_PREV:
            case U_C_RIVALS_NEXT:
                if (modeDecides(net.notaglitch.solarsim.api.registry.GameModeDef.Setup::rivals)) break;
                this.cRivals = !this.cRivals;
                toast(this.cRivals ? "Computer civilizations: peoples to meet, trade with and fight share the galaxy"
                        : "No computer civilizations: the galaxy belongs to you and the other players");
                break;
            case U_C_NATIVES_PREV:
            case U_C_NATIVES_NEXT:
                this.cNatives = !this.cNatives;
                toast(this.cNatives ? "Native peoples (experimental): some worlds have people who can't travel in space yet. Study, trade, ally or rule"
                        : "No native peoples: every world without a colony is empty");
                break;
            case U_C_MAP_PREV:
            case U_C_MAP_NEXT:
                if (modeDecides(net.notaglitch.solarsim.api.registry.GameModeDef.Setup::reveal)) break;
                this.cReveal = !this.cReveal;
                toast(this.cReveal ? "Reveal whole map: every star's worlds and wonders are known from the start"
                        : "Explore: you see every star, but its worlds stay unknown until sensors, telescopes or a visit chart them");
                break;
            case U_C_MODE_PREV:
            case U_C_MODE_NEXT:
                cycleCreateMode(i == U_C_MODE_NEXT ? 1 : -1);
                break;
            case U_C_GEN_PREV:
            case U_C_GEN_NEXT:
                if (!modeDecides(net.notaglitch.solarsim.api.registry.GameModeDef.Setup::worldgen)) cycleCreateWorldGen(i == U_C_GEN_NEXT ? 1 : -1);
                break;
            case U_C_COMMANDER:
                editCreateCommander();
                break;
            case U_C_SPEC_PREV:
            case U_C_SPEC_NEXT:
                if (modeDecides(net.notaglitch.solarsim.api.registry.GameModeDef.Setup::speciesId)) break;
                cycleCreateSpecies(i == U_C_SPEC_NEXT ? 1 : -1);
                break;
            case U_T_HOST_PRIVACY:
            case U_C_PRIV_PREV:
            case U_C_PRIV_NEXT:
                this.coopOpenJoin = !this.coopOpenJoin;
                prefs().edit().putBoolean("coop.openJoin", this.coopOpenJoin).apply();
                toast(this.coopOpenJoin
                        ? "Discord Join: Open · friends can join straight from your Discord status"
                        : "Discord Join: Invite Only · friends must Ask to Join or be invited");
                break;
            case U_C_CREATE /* 519 */:
                openNewGalaxy();
                break;
            case U_O_FPS:
                this.showFps = !this.showFps;
                saveOptions();
                break;
            case U_O_BENCH:
                if (!gamePauseReturnFromOptions && !hasLiveCoop()) bench.startShared(this);
                break;
            case U_O_TRAILS /* 530 */:
                this.trails = this.trails ? false : true;
                if (!this.trails) {
                    Iterator<Body> it = this.bodies.iterator();
                    while (it.hasNext()) {
                        it.next().clearTrail();
                    }
                }
                saveOptions();
                break;
            case U_O_MUSIC:
                this.musicOn = !this.musicOn;
                this.music.setEnabled(this.musicOn);
                saveOptions();
                break;
            case U_O_SFX:
                this.sfxOn = !this.sfxOn;
                Sfx.enabled = this.sfxOn;
                saveOptions();
                if (this.sfxOn) Sfx.play(Sfx.ORBIT);
                break;
            case U_O_THANKS:
                this.showCredits = true;
                break;
            case U_O_KEYS:
                this.showKeys = true;
                this.listScroll = 0.0f;
                break;
            case U_O_LABELS /* 531 */:
                this.showLabels = this.showLabels ? false : true;
                saveOptions();
                break;
            case U_O_WIND /* 532 */:
                this.ambientWind = this.ambientWind ? false : true;
                saveOptions();
                break;
            case U_O_EV:
            case U_O_EV + 1:
            case U_O_EV + 2:
            case U_O_EV + 3:
            case U_O_EV + 4:
            case U_O_EV + 5: {
                int k = (i - U_O_EV) / 2, n = CivView.ACT_NAMES.length;
                CivView.evAct[k] = (CivView.evAct[k] + ((i - U_O_EV) % 2 == 1 ? 1 : n - 1)) % n;
                saveOptions();
                break;
            }
            case U_O_ORBIT_RATE:
                if (this.civ != null && this.currentSlot >= 0
                        && (this.coop == null || this.coop.host())) {
                    this.orbitRate = orbitRate > PHYS_MUL + 0.001 ? PHYS_MUL : LEGACY_PHYS_MUL;
                    prefs().edit().putFloat("orbit.rate." + this.currentSlot, (float) this.orbitRate).apply();
                    toast("Orbital motion: " + (orbitRate > PHYS_MUL + 0.001 ? "legacy (10x)" : "standard"));
                }
                break;
            case U_O_Q_PREV /* 533 */:
            case U_O_Q_NEXT /* 534 */:
                this.quality = (int) clamp((i != U_O_Q_NEXT ? -1 : 1) + this.quality, 0.0d, 2.0d);
                saveOptions();
                break;
            case U_O_SCALE_PREV:
            case U_O_SCALE_NEXT:
                setUiScale(this.uiScale + (i == U_O_SCALE_NEXT ? 1 : -1));
                break;
            case U_O_WIPE /* 535 */:
                long jCurrentTimeMillis2 = System.currentTimeMillis();
                if (!this.slots.isEmpty()) {
                    if (jCurrentTimeMillis2 - this.wipeArmed < 4000) {
                        while (!this.slots.isEmpty()) {
                            deleteSlot(this.slots.get(0).id);
                        }
                        prefs().edit().remove("lastSlot").apply();
                        this.currentSlot = -1;
                        this.wipeArmed = 0L;
                        toast("All saved games deleted");
                    } else {
                        this.wipeArmed = jCurrentTimeMillis2;
                    }
                }
                break;
        }
    }

    Btn uiById(int i) {
        int i2 = 0;
        while (true) {
            int i3 = i2;
            if (i3 >= this.uiN) {
                return null;
            }
            if (this.ui.get(i3).id == i) {
                return this.ui.get(i3);
            }
            i2 = i3 + 1;
        }
    }

    void setSlider(int i, float f) {
        int iRound;
        Btn btnUiById = uiById(i);
        if (btnUiById != null) {
            float f2 = 12.0f * this.dp;
            float fClamp = (float) clamp(((f - btnUiById.r.left) - f2) / (btnUiById.r.width() - (f2 * 2.0f)), 0.0d, G);
            if (i == U_O_VOL_MASTER || i == U_O_VOL_MUSIC || i == U_O_VOL_SFX) {
                float vv = Math.round(fClamp * 20.0f) / 20.0f; // steps of 5%
                if (i == U_O_VOL_MASTER) this.volMaster = vv;
                else if (i == U_O_VOL_MUSIC) this.volMusic = vv;
                else this.volSfx = vv;
                applyVolumes();
                return;
            }
            if (i == U_C_STARS || i == U_C_HAB) {
                var decided = createCreative ? null : createMode();
                if (decided != null && (i == U_C_STARS ? decided.setup().stars() : decided.setup().habitable()) != null) return;
            }
            if (i == U_C_STARS) {
                int iRound2 = (Math.round((fClamp * (MAX_STARS - 50)) / 10.0f) * 10) + 50;
                if (iRound2 != this.cStars) {
                    this.cStars = iRound2;
                    this.cDirty = true;
                    return;
                }
                return;
            }
            if (i != U_C_HAB || (iRound = Math.round(fClamp * 20.0f) * 5) == this.cHab) {
                return;
            }
            this.cHab = iRound;
            this.cDirty = true;
        }
    }

    /* JADX WARN: Can't fix incorrect switch cases order, some code will duplicate */
    boolean screenTouch(MotionEvent motionEvent) {
        if (socialTouch(motionEvent)) return true;
        Btn btnHitUi;
        int i = -1;
        float x = motionEvent.getX();
        float y = motionEvent.getY();
        switch (motionEvent.getActionMasked()) {
            case 0:
                this.lastX = x;
                this.downX = x;
                this.lastY = y;
                this.downY = y;
                this.listDragging = false;
                Btn btnHitUi2 = hitUi(x, y);
                Btn btn = (btnHitUi2 == null || this.screen != 3 || btnHitUi2.id < U_SLOT || this.listRect.contains(x, y)) ? btnHitUi2 : null;
                this.activeButton = btn != null ? btn.id : -1;
                if (btn != null && btn.style == 12) {
                    i = btn.id;
                }
                this.activeSlider = i;
                if (this.activeSlider >= 0) {
                    setSlider(this.activeSlider, x);
                }
                return true;
            case 1:
                if (this.activeSlider >= 0) {
                    setSlider(this.activeSlider, x);
                    if (this.activeSlider == U_O_VOL_MASTER || this.activeSlider == U_O_VOL_MUSIC || this.activeSlider == U_O_VOL_SFX) {
                        saveOptions();
                        if (this.activeSlider != U_O_VOL_MUSIC) Sfx.play(Sfx.ORBIT); // hear the new level
                    }
                    this.activeSlider = -1;
                    this.activeButton = -1;
                    if (this.cDirty) {
                        regenPreview();
                    }
                } else {
                    if (!this.listDragging && this.activeButton >= 0 && this.activeButton != 0 && (btnHitUi = hitUi(x, y)) != null && btnHitUi.id == this.activeButton) {
                        onScreenUi(btnHitUi.id);
                    }
                    this.activeButton = -1;
                }
                return true;
            case 2:
                if (this.activeSlider >= 0) {
                    setSlider(this.activeSlider, x);
                } else {
                    if ((this.screen == 3 || this.screen == SCREEN_GUIDE || (this.screen == 4 && !this.showCredits)) && Math.abs(y - this.downY) > 10.0f * this.dp) {
                        this.listDragging = true;
                        this.activeButton = -1;
                    }
                    if (this.listDragging) {
                        this.listScroll = (float) clamp(this.listScroll - (y - this.lastY), 0.0d, this.listMax);
                    }
                    this.lastX = x;
                    this.lastY = y;
                }
                return true;
            case 3:
                this.activeButton = -1;
                this.activeSlider = -1;
                if (this.cDirty && this.screen == 2) {
                    regenPreview();
                }
                return true;
            default:
                return true;
        }
    }

    /** One closable inbox: NAG-wide direct/group messages and galaxy-scoped chat. */
    void openNativeMessages() {
        if(host==null || !host.nagSnapshot().profile.signedIn()) {
            toast("Sign in with Not a Glitch to view Messages");
            return;
        }
        nativeMessagesFromGame=screen==0;
        nativeMessagesOpen=true;
        nativeMessagesEpoch++;
        socialMenu=false;
        nativeMessageSelected="";
        nativeMessageChannel=-1;
        nativeMessagesPage=0;
        nativeMessageContactsPage=0;
        // Keep this account's list on screen while it reloads.
        String account=host.nagSnapshot().profile.id;
        if(!account.equals(nativeMessagesAccount)) {
            nativeMessagesAccount=account;
            nativeMessageSnapshot=new org.json.JSONObject();
        }
        nativeMessagesProblem="";
        nativeMessageLeaveArmed=0;
        nativeMessageCurrent=new org.json.JSONObject();
        nativeMessagesNextRefresh=0;
        nativeMessagesRefreshList=false;
        nativeMessagesRequesting=false;
        requestNativeMessages(true);
    }

    /** Which account nativeMessageSnapshot belongs to, and why it could not be loaded ("" = no problem). */
    private String nativeMessagesAccount="",nativeMessagesProblem="";
    private long nativeMessageLeaveArmed;

    /** What an empty list says: one that hasn't loaded must never look like there are no conversations. */
    static String nativeMessagesEmptyText(boolean loaded,String problem) {
        return loaded?"No Direct or Group conversations yet":
            problem.isEmpty()?"Loading your conversations...":problem;
    }

    /** Never run HTTPS on Android's draw thread or the desktop render thread. */
    private void nativeAccountRequest(String path, org.json.JSONObject payload) {
        if(!nativeMessagesOpen || nativeMessagesRequesting || host==null)return;
        String access=host.nagAccessToken();
        if(access==null || access.isEmpty()) {
            nativeMessagesProblem="Connecting to your account...";
            if(payload!=null)toast("Connecting to your account; try again in a moment");
            return;
        }
        String account=host.nagSnapshot().profile.id;
        long epoch=nativeMessagesEpoch;
        nativeMessagesRequesting=true;
        new Thread(()->{
            try {
                org.json.JSONObject response=NagApi.request(
                    payload==null?"GET":"POST",path,access,payload);
                post(()->{
                    if(epoch!=nativeMessagesEpoch)return;
                    nativeMessagesRequesting=false;
                    if(nativeMessagesOpen && host!=null &&
                        account.equals(host.nagSnapshot().profile.id))
                        receiveNativeMessages(response.toString());
                });
            }catch(java.io.IOException error){
                post(()->{
                    if(epoch!=nativeMessagesEpoch)return;
                    nativeMessagesRequesting=false;
                    if(nativeMessagesOpen && nativeMessagesProblem.isEmpty())
                        toast("Account messages unavailable: "+error.getMessage());
                    nativeMessagesProblem="Could not load your messages. They are safe; trying again...";
                });
            }
        },"solarsim-nag-messages").start();
    }

    void requestNativeMessages(boolean force) {
        if(!nativeMessagesOpen || nativeMessageChannel>=0 || nativeMessagesRequesting)return;
        long now=System.currentTimeMillis();
        if(!force && now<nativeMessagesNextRefresh)return;
        nativeMessagesNextRefresh=now+4500L;
        String id=nativeMessageSelected;
        String query=id.isEmpty()?"":("?id="+id);
        nativeAccountRequest("/api/social/messages"+query,null);
    }

    /** NAG's scoped, verified OAuth API provided this account's response. */
    void receiveNativeMessages(String body) {
        if(!nativeMessagesOpen || body==null || body.length()>1048576)return;
        try {
            org.json.JSONObject data=new org.json.JSONObject(body);
            if(data.has("error")) {
                toast(data.optString("error","Messages unavailable"));
            } else if(data.has("conversations")) {
                nativeMessageSnapshot=data;
                nativeMessagesProblem="";
                nativeMessagesRefreshList=false;
                if(!nativeMessageSelected.isEmpty() && nativeMessageChannel<0)
                    requestNativeMessages(true);
            } else if(data.has("messages") || data.has("pending")) {
                nativeMessageCurrent=data;
            } else if(data.optBoolean("ok",false)) {
                String created=data.optString("id","");
                if(created.matches("[0-9a-f-]{36}"))nativeMessageSelected=created;
                nativeMessagesRefreshList=true;
                nativeAccountRequest("/api/social/messages",null);
            }
        }catch(Exception invalid){
            toast("Invalid account messaging response");
        }
        nativeMessagesNextRefresh=System.currentTimeMillis()+4500L;
    }

    void closeNativeMessages() {
        nativeMessagesEpoch++;
        nativeMessagesOpen=false;
        nativeMessageSelected="";
        nativeMessageChannel=-1;
        nativeMessagesNextRefresh=0;
        nativeMessagesRefreshList=false;
        nativeMessagesRequesting=false;
    }

    /** Build JSON safely on Android, whose JSONObject.put is checked. */
    private static org.json.JSONObject nativePayload(Object... fields) {
        org.json.JSONObject payload=new org.json.JSONObject();
        try {
            for(int i=0;i+1<fields.length;i+=2)
                payload.put((String)fields[i],fields[i+1]);
        } catch(org.json.JSONException invalid) {
            return new org.json.JSONObject();
        }
        return payload;
    }

    void postNativeMessage(org.json.JSONObject data) {
        if(!nativeMessagesOpen || data==null || data.toString().length()>4096)return;
        if(nativeMessagesRequesting) {
            toast("Messages are refreshing; retry the action");
            return;
        }
        nativeAccountRequest("/api/social/messages",data);
    }

    /** Exact NAG usernames resolve to server-verified account IDs, on a worker. */
    private void resolveNativeMessageUsers(String[] names,
            java.util.function.Consumer<org.json.JSONArray> done) {
        if(host==null || !host.nagSnapshot().profile.signedIn())return;
        if(names.length<1 || names.length>7) {
            toast("Choose 1 to 7 players");return;
        }
        String access=host.nagAccessToken();
        if(access==null || access.isEmpty()) {
            toast("Sign in with NAG again");return;
        }
        String account=host.nagSnapshot().profile.id;
        long epoch=nativeMessagesEpoch;
        new Thread(()->{
            org.json.JSONArray members=new org.json.JSONArray();
            java.util.HashSet<String> unique=new java.util.HashSet<>();
            String problem=null;
            try {
                for(String entry:names) {
                    String wanted=entry.trim();
                    org.json.JSONObject found=NagApi.messageUserByName(access,wanted);
                    org.json.JSONArray users=found.optJSONArray("users");
                    org.json.JSONObject user=users==null || users.length()!=1?null:users.optJSONObject(0);
                    String id=user==null?"":user.optString("id","");
                    if(!id.matches("[a-f0-9]{32}") || !unique.add(id)) {
                        problem="Unknown, blocked or duplicate player: "+wanted;
                        break;
                    }
                    members.put(id);
                }
            }catch(java.io.IOException unavailable) {
                problem="Unable to resolve account usernames";
            }
            final String error=problem;
            post(()->{
                if(epoch!=nativeMessagesEpoch || !nativeMessagesOpen || host==null ||
                        !account.equals(host.nagSnapshot().profile.id))return;
                if(error!=null)toast(error);
                else done.accept(members);
            });
        },"solarsim-nag-lookup").start();
    }

    void createNativeMessage(boolean group) {
        if(host==null)return;
        host.editText(group?"Group member usernames (comma separated)":"Player username",
                "",input->{
            if(input==null || input.isBlank())return;
            String[] names=input.split(",");
            if(!group && names.length!=1){toast("Choose one player");return;}
            java.util.function.Consumer<String> create=title->
                resolveNativeMessageUsers(names,members->postNativeMessage(
                    nativePayload("action","create","members",members,"title",title)));
            if(group && names.length>1)
                host.editText("Group conversation title","Group conversation",title->{
                    if(title!=null)create.accept(title);
                });
            else create.accept("Direct messages");
        });
    }

    /** Fit NAG conversations below three galaxy channels even in landscape. */
    private int nativeMessagePageRows() {
        float h=Math.min(getHeight()-18*dp,620*dp);
        float rowH=Math.min(42*dp,Math.max(26*dp,(h-178*dp)/8f));
        return Math.max(1,Math.min(5,(int)((h-210*dp)/(rowH+5*dp))));
    }

    void nativeMessageAction(int id) {
        switch(id) {
            case U_DM_CLOSE: closeNativeMessages();break;
            case U_DM_BACK:
                nativeMessageSelected="";
                nativeMessageChannel=-1;
                nativeMessagesPage=0;
                nativeMessageCurrent=new org.json.JSONObject();
                requestNativeMessages(true);
                break;
            case U_DM_PREV: nativeMessagesPage=Math.max(0,nativeMessagesPage-1);break;
            case U_DM_NEXT: nativeMessagesPage++;break;
            case U_DM_REFRESH: requestNativeMessages(true);break;
            case U_DM_CREATE: createNativeMessage(false);break;
            case U_DM_GROUP: createNativeMessage(true);break;
            case U_DM_ACCEPT:
            case U_DM_DECLINE:
            case U_DM_LEAVE:
                if(id==U_DM_LEAVE && System.currentTimeMillis()-nativeMessageLeaveArmed>4000L) {
                    nativeMessageLeaveArmed=System.currentTimeMillis();
                    break;
                }
                nativeMessageLeaveArmed=0;
                postNativeMessage(nativePayload("action",
                    id==U_DM_ACCEPT?"accept":id==U_DM_DECLINE?"decline":"leave",
                    "id",nativeMessageSelected));
                if(id!=U_DM_ACCEPT)nativeMessageSelected="";
                requestNativeMessages(true);
                break;
            case U_DM_SEND:
                if(host!=null)host.editText(nativeMessageChannel>=0?
                        "Message to "+ChatChannels.NAMES[nativeMessageChannel]:"Message",
                        "",message->{
                    if(message==null || message.trim().isEmpty() || message.length()>512) {
                        toast("Message must be 1-512 characters");return;
                    }
                    if(nativeMessageChannel>=0) {
                        if(coop!=null && coop.net!=null && coop.started)
                            coop.chat(ChatChannels.KEYS[nativeMessageChannel],message);
                        else toast("Join a galaxy to use public chat");
                    }else {
                        postNativeMessage(nativePayload("action","send","id",
                                nativeMessageSelected,"text",message));
                    }
                });
                break;
            case U_DM_INVITE:
                if(host!=null)host.editText("Invite account by username","",name->{
                    if(name==null || !nativeMessageSelected.matches("[0-9a-f-]{36}"))return;
                    final String conversation=nativeMessageSelected;
                    resolveNativeMessageUsers(new String[]{name},members->{
                        if(conversation.equals(nativeMessageSelected))
                            postNativeMessage(nativePayload("action","invite","id",
                                    conversation,"member",members.optString(0)));
                    });
                });
                break;
            default:
                if(id>=U_DM_CHANNEL_BASE && id<U_DM_CHANNEL_BASE+3) {
                    if(coop==null || coop.net==null || !coop.started) {
                        toast("Join a galaxy to use that channel");
                    }else {
                        nativeMessageChannel=id-U_DM_CHANNEL_BASE;
                        nativeMessageSelected="";
                        nativeMessageCurrent=new org.json.JSONObject();
                    }
                    break;
                }
                if(id>=U_DM_CONVO_BASE && id<U_DM_CONVO_BASE+12) {
                    org.json.JSONArray all=nativeMessageSnapshot.optJSONArray("conversations");
                    int index=nativeMessagesPage*nativeMessagePageRows()+id-U_DM_CONVO_BASE;
                    if(all!=null && index<all.length()) {
                        String selected=all.optJSONObject(index).optString("id");
                        if(selected.matches("[0-9a-f-]{36}")) {
                            nativeMessageSelected=selected;
                            nativeMessageChannel=-1;
                            nativeMessageCurrent=new org.json.JSONObject();
                            requestNativeMessages(true);
                        }
                    }
                }
        }
    }

    /** Direct conversations display the other player's NAG username, not a generic label. */
    static String nativeConversationTitle(org.json.JSONObject conversation,String self) {
        if(conversation==null)return "Conversation";
        String title=conversation.optString("title","Conversation");
        if(!"direct".equals(conversation.optString("type")))return title;
        org.json.JSONArray members=conversation.optJSONArray("members");
        if(members!=null)for(int i=0;i<members.length();i++) {
            org.json.JSONObject player=members.optJSONObject(i);
            if(player!=null && !self.equals(player.optString("id","")))
                return player.optString("name","Player");
        }
        return title;
    }

    void drawNativeMessages(Canvas canvas) {
        if(!nativeMessagesOpen)return;
        requestNativeMessages(false);
        float ww=getWidth(),hh=getHeight(),pad=14.0f*dp;
        float w=Math.min(ww-2*pad,530.0f*dp);
        float left=(ww-w)/2.0f;
        float top=Math.max(9*dp,(hh-Math.min(hh-18*dp,620*dp))/2.0f);
        float bottom=hh-top;
        RectF panelRect=new RectF(left,top,left+w,bottom);
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(0xDB080C19);
        fillScreen(canvas, paint);
        panel(canvas,panelRect,14*dp,SolarSimTheme.SURFACE);
        uiN=0;
        float bx=left+12*dp,bw=w-24*dp,rowH=Math.min(42*dp,
                Math.max(26*dp,(panelRect.height()-178*dp)/8.0f));
        btn(U_DM_CLOSE,11,Icons.CLOSE,"Close",false,
                left+w-98*dp,top+10*dp,left+w-12*dp,top+45*dp);
        text.setTextAlign(Paint.Align.LEFT);
        text.setColor(SolarSimTheme.TEXT);
        text.setFakeBoldText(true);
        String currentTitle=nativeMessageChannel>=0
            ?ChatChannels.NAMES[nativeMessageChannel]+" - Galaxy"
            :nativeMessageSelected.isEmpty()?"MESSAGES":
            nativeConversationTitle(nativeMessageCurrent,nativeMessageSnapshot.optString("self",""));
        fitText(currentTitle,w-118*dp,18*dp);
        canvas.drawText(currentTitle,
            left+16*dp,top+35*dp,text);
        text.setFakeBoldText(false);
        float y=top+60*dp;
        if(nativeMessageChannel>=0) {
            text.setColor(SolarSimTheme.SECONDARY_TEXT);
            text.setTextSize(11*dp);
            canvas.drawText("Server-only channel • NAG-wide DMs stay separate",
                    bx,y+6*dp,text);
            y+=22*dp;
            Hub hub=civView.hub;
            int lines=0,maxLines=Math.max(2,(int)((bottom-top-175*dp)/(27*dp)));
            for(int i=hub.feed.size()-1;i>=0 && lines<maxLines;i--) {
                Hub.Feed item=hub.feed.get(i);
                if(item.kind!=Hub.F_CHAT ||
                    !ChatChannels.KEYS[nativeMessageChannel].equals(item.channel))continue;
                String who=item.author!=null?item.author:
                    item.who==hub.myId()?"You":hub.displayPlayer(item.who);
                text.setColor(SolarSimTheme.TEXT);
                canvas.drawText(fitLine(who+": "+item.text,bw-14*dp,12*dp),
                    bx+6*dp,y+20*dp+lines*27*dp,text);
                lines++;
            }
            if(lines==0) {
                text.setColor(SolarSimTheme.SECONDARY_TEXT);
                canvas.drawText("No recent messages on this server",bx+6*dp,y+22*dp,text);
            }
            boolean connected=coop!=null && coop.net!=null && coop.started;
            btn(U_DM_SEND,11,0,"Message "+ChatChannels.NAMES[nativeMessageChannel],
                    true,bx,bottom-103*dp,bx+bw,bottom-62*dp).off=!connected;
            btn(U_DM_BACK,11,0,"All messages",false,
                    bx,bottom-54*dp,bx+bw,bottom-15*dp);
        } else if(nativeMessageSelected.isEmpty()) {
            float tabGap=5*dp,tabW=(bw-2*tabGap)/3f;
            for(int channel=0;channel<3;channel++) {
                btn(U_DM_CHANNEL_BASE+channel,11,0,ChatChannels.NAMES[channel],
                    false,bx+channel*(tabW+tabGap),y,
                    bx+channel*(tabW+tabGap)+tabW,y+rowH).off=
                        coop==null || coop.net==null || !coop.started;
            }
            y+=rowH+6*dp;
            org.json.JSONArray conversations=nativeMessageSnapshot.optJSONArray("conversations");
            int count=conversations==null?0:conversations.length();
            int rows=nativeMessagePageRows();
            int pages=Math.max(1,(count+rows-1)/rows);
            nativeMessagesPage=Math.min(nativeMessagesPage,pages-1);
            for(int i=0;i<rows && nativeMessagesPage*rows+i<count;i++){
                org.json.JSONObject chat=conversations.optJSONObject(nativeMessagesPage*rows+i);
                String title=nativeConversationTitle(chat,nativeMessageSnapshot.optString("self",""));
                boolean pending=chat!=null && chat.optBoolean("pending");
                Btn item=btn(U_DM_CONVO_BASE+i,11,0,
                        (pending?"Request: ":"")+title,false,
                        bx,y,bx+bw,y+rowH);
                item.sub=chat==null?"":chat.optString("type","direct");
                y+=rowH+5*dp;
            }
            if(count==0) {
                text.setColor(SolarSimTheme.SECONDARY_TEXT);
                text.setTextSize(12*dp);
                canvas.drawText(nativeMessagesEmptyText(conversations!=null,nativeMessagesProblem),
                    bx,y+18*dp,text);
            }
            float footer=bottom-104*dp;
            btn(U_DM_PREV,11,0,"Previous",false,bx,footer,bx+bw*.30f,footer+38*dp)
                .off=nativeMessagesPage==0;
            btn(U_DM_NEXT,11,0,"Next",false,bx+bw*.34f,footer,
                bx+bw*.64f,footer+38*dp).off=nativeMessagesPage>=pages-1;
            btn(U_DM_REFRESH,11,0,"Refresh",false,bx+bw*.68f,footer,
                bx+bw,footer+38*dp);
            btn(U_DM_CREATE,11,0,"New direct message",false,
                bx,bottom-55*dp,bx+bw*.48f,bottom-15*dp);
            btn(U_DM_GROUP,11,0,"New group",false,
                bx+bw*.52f,bottom-55*dp,bx+bw,bottom-15*dp);
        } else {
            boolean pending=nativeMessageCurrent.optBoolean("pending");
            org.json.JSONArray messages=nativeMessageCurrent.optJSONArray("messages");
            int count=messages==null?0:messages.length();
            int visible=Math.max(1,(int)((panelRect.height()-174*dp)/(32*dp)));
            int start=Math.max(0,count-visible);
            float lineY=top+77*dp;
            for(int i=start;i<count;i++){
                org.json.JSONObject m=messages.optJSONObject(i);
                if(m==null)continue;
                String line=m.optString("name")+": "+m.optString("text");
                text.setColor(SolarSimTheme.TEXT);
                String safe=fitLine(line,bw-14*dp,12.2f*dp);
                canvas.drawText(safe,bx+7*dp,lineY,text);
                lineY+=30*dp;
            }
            if(pending) {
                text.setTextSize(12*dp);
                text.setColor(SolarSimTheme.SECONDARY_TEXT);
                canvas.drawText("Accept this invitation to view messages",bx,top+81*dp,text);
                btn(U_DM_ACCEPT,11,0,"Accept",true,bx,bottom-103*dp,
                    bx+bw*.48f,bottom-62*dp);
                btn(U_DM_DECLINE,11,0,"Decline",false,
                    bx+bw*.52f,bottom-103*dp,bx+bw,bottom-62*dp);
            } else {
                btn(U_DM_SEND,11,0,"Send message",true,bx,bottom-103*dp,
                    bx+bw*.48f,bottom-62*dp);
                btn(U_DM_INVITE,11,0,"Invite player",false,
                    bx+bw*.52f,bottom-103*dp,bx+bw,bottom-62*dp)
                    .off=!"group".equals(nativeMessageCurrent.optString("type")) ||
                         !nativeMessageCurrent.optBoolean("canManage");
            }
            btn(U_DM_BACK,11,0,"All messages",false,bx,bottom-54*dp,
                bx+bw*.48f,bottom-15*dp);
            btn(U_DM_LEAVE,11,0,System.currentTimeMillis()-nativeMessageLeaveArmed<4000L
                    ?"Tap again to confirm":"direct".equals(nativeMessageCurrent.optString("type"))
                    ?"Hide chat":"Leave group",false,
                bx+bw*.52f,bottom-54*dp,bx+bw,bottom-15*dp);
        }
        // Hit targets are only the visible buttons over this modal.
        for(int i=0;i<uiN;i++)drawBtn(canvas,ui.get(i));
    }

    boolean nativeMessagesTouch(MotionEvent event) {
        if(!nativeMessagesOpen)return false;
        float x=event.getX(),y=event.getY();
        switch(event.getActionMasked()){
            case MotionEvent.ACTION_DOWN:{
                nativeMessagesPressed=-1;
                for(int i=uiN-1;i>=0;i--) {
                    Btn item=ui.get(i);
                    if(!item.off && item.r.contains(x,y)) {
                        nativeMessagesPressed=item.id;break;
                    }
                }
                return true;
            }
            case MotionEvent.ACTION_UP:{
                int selected=nativeMessagesPressed;
                nativeMessagesPressed=-1;
                for(int i=uiN-1;i>=0 && selected>=0;i--) {
                    Btn item=ui.get(i);
                    if(!item.off && item.id==selected && item.r.contains(x,y)) {
                        nativeMessageAction(selected);break;
                    }
                }
                return true;
            }
            case MotionEvent.ACTION_CANCEL:nativeMessagesPressed=-1;return true;
            default:return true;
        }
    }

    void drawScreen(Canvas canvas) {
        int i = 0;
        float width = getWidth();
        float height = getHeight();
        canvas.drawColor(-16645366);
        drawBackground(canvas);
        if (worldLoad != null) {
            uiN = 0;
            worldLoad.draw(this, canvas);
            return;
        }
        if (screen == 1 && vsSetup) {
            drawVsSetup(canvas);
            return;
        }
        if (modsMissingFor != null) {
            drawMissingMods(canvas);
            return;
        }
        if (upgradeSlot >= 0) {
            uiN = 0;
            float w = Math.min(width - 24 * dp, 540 * dp), x = (width - w) / 2, y = height / 2 - 90 * dp;
            btn(0, ST_PANEL, 0, null, false, x, y, x + w, y + 180 * dp);
            btn(0, 14, 0, "Are you sure you want to load this save?", false, x + 8 * dp, y + 8 * dp, x + w - 8 * dp, y + 52 * dp);
            btn(0, 14, 0, "Conversion will take a moment.", false, x + 8 * dp, y + 52 * dp, x + w - 8 * dp, y + 96 * dp);
            btn(U_UPGRADE_YES, 11, 0, "Convert and load", true, x + 8 * dp, y + 106 * dp, x + w / 2 - 4 * dp, y + 162 * dp);
            btn(U_UPGRADE_NO, 11, 0, "Cancel", false, x + w / 2 + 4 * dp, y + 106 * dp, x + w - 8 * dp, y + 162 * dp);
            for (int k = 0; k < uiN; k++) drawBtn(canvas, ui.get(k));
            return;
        }
        if (this.screen == 4 && this.showKeys && this.controls.drawAsking(canvas)) return;
        switch (this.screen) {
            case 1:
                buildTitleUi();
                drawTitle(canvas);
                break;
            case 2:
                buildCreateUi();
                drawCreate(canvas);
                break;
            case 3:
            default:
                buildSavesUi();
                drawScreenTop(canvas, cloud.open ? "Cloud Saves" : "Saved Games");
                break;
            case SCREEN_GUIDE:
                buildGuideUi();
                drawGuide(canvas);
                drawScreenTop(canvas, "Guidebook");
                break;
            case Body.P_ICE /* 4 */:
                buildOptionsUi();
                drawScreenTop(canvas, this.showAchievementsBrowser ? "Achievements & Trophies"
                        : this.showPlatformSignIn ? "Game Jolt Account"
                        : this.showCredits ? "Special thanks" : this.showKeys ? this.controls.title() : "Options");
                break;
        }
        if (this.screen == 4 && this.showAchievementsBrowser) {
            for (int i2 = 0; i2 < this.uiN; i2++) {
                drawBtn(canvas, this.ui.get(i2));
            }
            drawAchievementsHeroAndRows(canvas);
        } else if (this.screen == 3 || (this.screen == 4 && !this.showCredits)) {
            canvas.save();
            canvas.clipRect(this.listRect.left - (this.dp * 4.0f), this.listRect.top, this.listRect.right + (this.dp * 4.0f), this.listRect.bottom);
            for (int i2 = 0; i2 < this.uiN; i2++) {
                drawBtn(canvas, this.ui.get(i2));
            }
            if (this.screen == 4 && this.showKeys) this.controls.draw(canvas);
            canvas.restore();
            while (i < this.uiN) {
                if (this.ui.get(i).id == U_S_BACK) {
                    drawBtn(canvas, this.ui.get(i));
                }
                i++;
            }
            if (this.screen == 3 && this.slots.isEmpty()) {
                this.text.setTextAlign(Paint.Align.CENTER);
                this.text.setTextSize(13.0f * this.dp);
                this.text.setColor(-1711276033);
                canvas.drawText("No saved galaxies yet", width / 2.0f, this.listRect.top + (36.0f * this.dp), this.text);
            }
        } else {
            while (i < this.uiN) {
                drawBtn(canvas, this.ui.get(i));
                i++;
            }
        }
        if (this.screen == 4) {
            this.text.setTextAlign(Paint.Align.CENTER);
            this.text.setTextSize(11.0f * this.dp);
            this.text.setColor(1627389951);
            canvas.drawText("SolarSim Civ " + BuildConfig.VERSION_NAME, width / 2.0f, height - (16.0f * this.dp), this.text);
        }
        if (this.screen == 1) drawSocialOverlay(canvas);
        if(nativeMessagesOpen) drawNativeMessages(canvas);
        if (this.screen != SCREEN_GUIDE) drawToasts(canvas); // the book reads better without game messages on top
    }

    void drawScreenTop(Canvas canvas, String str) {
        float width = getWidth();
        if (this.topGradH != this.topBarH) {
            this.topGradH = this.topBarH;
            this.topGrad = new LinearGradient(0.0f, 0.0f, 0.0f, this.topBarH * 1.5f, -435812076, 395540, Shader.TileMode.CLAMP);
        }
        this.paint.setStyle(Paint.Style.FILL);
        this.paint.setShader(this.topGrad);
        canvas.drawRect(0.0f, 0.0f, width, this.topBarH * 1.5f, this.paint);
        this.paint.setShader(null);
        this.text.setTextAlign(Paint.Align.LEFT);
        this.text.setFakeBoldText(true);
        fitText(str, width - (80.0f * this.dp), 19.0f * this.dp);
        this.text.setColor(-1);
        canvas.drawText(str, 60.0f * this.dp, (this.topBarH / 2.0f) + (7.0f * this.dp), this.text);
        this.text.setFakeBoldText(false);
    }

    void drawTitle(Canvas canvas) {
        float f;
        float width = getWidth();
        float height = getHeight();
        boolean z = width > 1.15f * height;
        Btn btn = this.uiN > 0 ? this.ui.get(0) : null;
        if (z) {
            f = height;
        } else {
            f = btn != null ? btn.r.top - (8.0f * this.dp) : 0.4f * height;
        }
        float f2 = z ? width * 0.26f : width / 2.0f;
        float topY = z ? 0.2f * height : Math.max(64.0f * this.dp, 0.22f * f);
        if (this.titleArt == null) this.titleArt = new TitleGalaxy();
        // the galaxy fills the space under the subtitle: down to the buttons in portrait, to the bottom edge in landscape
        float gTop = topY + 40.0f * this.dp, gBottom = z ? height - 24.0f * this.dp : f;
        float gHalf = Math.max(1.0f, Math.min(z ? 0.45f * width : width * 0.9f, 1.05f * (gBottom - gTop)) * 0.5f);
        this.titleArt.draw(this, canvas, f2, (gTop + gBottom) / 2.0f, gHalf, (float) TitleGalaxy.turn(System.nanoTime()));
        float fMax = z ? 0.2f * height : Math.max(64.0f * this.dp, 0.22f * f);
        this.text.setTextAlign(Paint.Align.CENTER);
        this.text.setFakeBoldText(true);
        fitText("SOLARSIM", (z ? 0.48f * width : width) - (32.0f * this.dp), 44.0f * this.dp);
        this.text.setColor(1079686399);
        for (int i = 0; i < 4; i++) {
            canvas.drawText("SOLARSIM", ((i - 1.5f) * 1.5f * this.dp) + f2, ((i % 2) * 2 * this.dp) + fMax, this.text);
        }
        this.text.setColor(-1);
        canvas.drawText("SOLARSIM", f2, fMax, this.text);
        this.text.setFakeBoldText(false);
        if (z) {
            width *= 0.48f;
        }
        fitText("Build worlds. Break stars. Explore the galaxy.", width - (32.0f * this.dp), 13.0f * this.dp);
        this.text.setColor(-1282420481);
        canvas.drawText("Build worlds. Break stars. Explore the galaxy.", f2, fMax + (26.0f * this.dp), this.text);
        this.text.setTextAlign(Paint.Align.CENTER);
        String foot = "SolarSim Civ " + BuildConfig.VERSION_NAME + " · " + TitleGalaxy.name + ", " + Galaxy.TYPE_NAMES[TitleGalaxy.type].toLowerCase(Locale.ROOT) + " galaxy · seed " + TitleGalaxy.seed + (this.volMaster * this.volMusic > 0.001f ? "" : " · music off");
        fitText(foot, getWidth() * (z ? 0.48f : 1f) - 24.0f * this.dp, 10.5f * this.dp);
        this.text.setColor(1627389951);
        canvas.drawText(foot, getWidth() * (z ? 0.76f : 0.5f), height - (12.0f * this.dp), this.text);
    }

    void drawSpinningGalaxy(Canvas canvas, Galaxy galaxy, float f, float f2, float f3, float f4, float f5) {
        float gs3 = (float) (f3 * galaxy.scale); // glows follow the galaxy's own size
        float fCos = (float) Math.cos(f4);
        float fSin = (float) Math.sin(f4);
        this.paint.setStyle(Paint.Style.FILL);
        this.paint.setShader(new RadialGradient(f, f2, 1100.0f * gs3, new int[]{1358946480, 406473360, 0}, new float[]{0.0f, 0.35f, 1.0f}, Shader.TileMode.CLAMP));
        this.tmpRect.set(f - (1100.0f * gs3), f2 - ((1100.0f * gs3) * f5), (1100.0f * gs3) + f, (1100.0f * gs3 * f5) + f2);
        canvas.drawOval(this.tmpRect, this.paint);
        this.paint.setShader(null);
        float[] fArr = galaxy.dust;
        for (int i = 0; i < fArr.length; i += 4) {
            float f6 = (fArr[i] * fCos) - (fArr[i + 1] * fSin);
            float f7 = ((fArr[i] * fSin) + (fArr[i + 1] * fCos)) * f5;
            this.paint.setColor(1610612736 | Float.floatToRawIntBits(fArr[i + 3]));
            canvas.drawCircle((f6 * f3) + f, (f7 * f3) + f2, fArr[i + 2] * this.dp * 0.75f, this.paint);
        }
        for (Galaxy.StarSys starSys : galaxy.systems) {
            float f8 = (starSys.x * fCos) - (starSys.y * fSin);
            float f9 = ((starSys.x * fSin) + (starSys.y * fCos)) * f5;
            this.paint.setColor(starSys.color | (-16777216));
            canvas.drawCircle((f8 * f3) + f, (f9 * f3) + f2, 1.4f * this.dp, this.paint);
        }
        this.paint.setShader(new RadialGradient(f, f2, 260.0f * gs3, new int[]{-1325402912, 1090502784, 0}, new float[]{0.0f, 0.3f, 1.0f}, Shader.TileMode.CLAMP));
        canvas.drawCircle(f, f2, 260.0f * gs3, this.paint);
        this.paint.setShader(null);
    }

    void drawCreate(Canvas canvas) {
        drawScreenTop(canvas, this.createCreative ? "Creative Galaxy" : "Create Galaxy");
        if (!this.previewRect.isEmpty() && this.cPreview != null) {
            panel(canvas, this.previewRect, 18.0f * this.dp, -872019692);
            canvas.save();
            canvas.clipRect(this.previewRect.left, this.previewRect.top, this.previewRect.right, this.previewRect.bottom);
            Galaxy galaxy = this.cPreview;
            float fCenterX = this.previewRect.centerX();
            float fCenterY = this.previewRect.centerY();
            float fMin = (float) ((Math.min(this.previewRect.width(), this.previewRect.height()) * 0.47f) / (1100.0d * galaxy.scale));
            this.paint.setStyle(Paint.Style.FILL);
            float[] fArr = galaxy.dust;
            for (int i = 0; i < fArr.length; i += 4) {
                this.paint.setColor(1342177280 | Float.floatToRawIntBits(fArr[i + 3]));
                canvas.drawCircle((fArr[i] * fMin) + fCenterX, (fArr[i + 1] * fMin) + fCenterY, fArr[i + 2] * this.dp * 0.6f, this.paint);
            }
            this.paint.setStyle(Paint.Style.STROKE);
            this.paint.setStrokeWidth(0.7f * this.dp);
            this.paint.setColor(1083160831);
            int i2 = 0;
            while (true) {
                int i3 = i2;
                if (i3 >= galaxy.laneCount) {
                    break;
                }
                Galaxy.StarSys starSys = galaxy.systems.get(galaxy.laneA[i3]);
                Galaxy.StarSys starSys2 = galaxy.systems.get(galaxy.laneB[i3]);
                canvas.drawLine((starSys.x * fMin) + fCenterX, fCenterY + (starSys.y * fMin), fCenterX + (starSys2.x * fMin), fCenterY + (starSys2.y * fMin), this.paint);
                i2 = i3 + 1;
            }
            this.paint.setStyle(Paint.Style.FILL);
            for (Galaxy.StarSys starSys3 : galaxy.systems) {
                float f = fCenterX + (starSys3.x * fMin);
                float f2 = fCenterY + (starSys3.y * fMin);
                if (starSys3.hz >= 0) { // hazard stars: dim red points
                    this.paint.setColor(starSys3.hz == Hazard.MAGNETAR ? 0xCCB48CFF : 0x99FF6A4A);
                    canvas.drawCircle(f, f2, 1.1f * this.dp, this.paint);
                } else if (starSys3.kind >= 7) {
                    drawHole(canvas, f, f2, this.dp * (starSys3.kind == 8 ? 4.5f : 2.2f), starSys3.kind == 8);
                } else {
                    this.paint.setColor(starSys3.color | (-16777216));
                    canvas.drawCircle(f, f2, 1.6f * this.dp, this.paint);
                    if (starSys3.habitable) {
                        this.paint.setStyle(Paint.Style.STROKE);
                        this.paint.setStrokeWidth(1.0f * this.dp);
                        this.paint.setColor(-1333985360);
                        canvas.drawCircle(f, f2, 3.5f * this.dp, this.paint);
                        this.paint.setStyle(Paint.Style.FILL);
                    }
                }
            }
            canvas.restore();
            this.text.setTextAlign(Paint.Align.LEFT);
            this.text.setFakeBoldText(true);
            fitText(this.cName, this.previewRect.width() - (28.0f * this.dp), 15.0f * this.dp);
            this.text.setColor(-1);
            canvas.drawText(this.cName, this.previewRect.left + (14.0f * this.dp), this.previewRect.top + (24.0f * this.dp), this.text);
            this.text.setFakeBoldText(false);
            String strPreviewStats = previewStats();
            fitText(strPreviewStats, this.previewRect.width() - (28.0f * this.dp), 11.0f * this.dp);
            this.text.setColor(-6488120);
            canvas.drawText(strPreviewStats, this.previewRect.left + (14.0f * this.dp), this.previewRect.bottom - (12.0f * this.dp), this.text);
        }
    }

    void drawScreenBtn(Canvas canvas, Btn btn, boolean z) {
        int i;
        int i2;
        RectF rectF = btn.r;
        rectF.centerX();
        float fCenterY = rectF.centerY();
        switch (btn.style) {
            case 11:
                float f = this.dp * 16.0f;
                this.paint.setStyle(Paint.Style.FILL);
                if (btn.off) {
                    i = SolarSimTheme.CARD;
                } else if (btn.on) {
                    i = SolarSimTheme.SOLAR;
                } else {
                    i = z ? 0xb81c2466 : SolarSimTheme.CARD;
                }
                this.paint.setColor(i);
                if (btn.on && !btn.off)
                    this.paint.setShader(SolarSimTheme.primary(rectF.left, rectF.top, rectF.right, rectF.bottom));
                canvas.drawRoundRect(rectF, f, f, this.paint);
                this.paint.setShader(null);
                if (!btn.on || btn.off) {
                    this.paint.setStyle(Paint.Style.STROKE);
                    this.paint.setStrokeWidth(1.0f * this.dp);
                    this.paint.setColor(btn.off ? 0x305a6eaa : btn.on ? SolarSimTheme.SOLAR_LIGHT : SolarSimTheme.BORDER);
                    canvas.drawRoundRect(rectF, f, f, this.paint);
                    this.paint.setStyle(Paint.Style.FILL);
                }
                int i3 = btn.off ? SolarSimTheme.MUTED_TEXT : btn.on
                        ? SolarSimTheme.NAVY : SolarSimTheme.TEXT;
                if (btn.icon < 0) { // a narrow card for one symbol, such as a relay's + or −: just the symbol, centred
                    this.text.setTextAlign(Paint.Align.CENTER);
                    this.text.setFakeBoldText(true);
                    fitText(btn.label, rectF.width() - 12.0f * this.dp, Math.min(26.0f * this.dp, rectF.height() * 0.5f));
                    this.text.setColor(btn.off ? SolarSimTheme.MUTED_TEXT : SolarSimTheme.PLANET_BLUE);
                    canvas.drawText(btn.label, rectF.centerX(), fCenterY + this.text.getTextSize() * 0.35f, this.text);
                    this.text.setFakeBoldText(false);
                    break;
                }
                float fMin = Math.min(11.0f * this.dp, rectF.height() * 0.2f);
                Icons icons = this.icons;
                int i4 = btn.icon;
                float f2 = (28.0f * this.dp) + rectF.left;
                int i5 = btn.off ? SolarSimTheme.MUTED_TEXT : btn.on
                        ? SolarSimTheme.NAVY : SolarSimTheme.PLANET_BLUE;
                icons.draw(canvas, i4, f2, fCenterY, fMin, i5);
                float f3 = rectF.left + (54.0f * this.dp);
                float f4 = (rectF.right - f3) - (12.0f * this.dp);
                this.text.setTextAlign(Paint.Align.LEFT);
                this.text.setFakeBoldText(true);
                fitText(btn.label, f4, 16.0f * this.dp);
                this.text.setColor(i3);
                boolean z2 = btn.sub != null && rectF.height() > 40.0f * this.dp;
                canvas.drawText(btn.label, f3, z2 ? fCenterY - (1.0f * this.dp) : (6.0f * this.dp) + fCenterY, this.text);
                this.text.setFakeBoldText(false);
                if (z2) {
                    fitText(btn.sub, f4, 11.0f * this.dp);
                    Paint paint = this.text;
                    if (btn.on) {
                        i2 = SolarSimTheme.NAVY;
                    } else {
                        i2 = btn.off ? SolarSimTheme.MUTED_TEXT : SolarSimTheme.SECONDARY_TEXT;
                    }
                    paint.setColor(i2);
                    canvas.drawText(btn.sub, f3, (15.0f * this.dp) + fCenterY, this.text);
                }
                break;
            case 12:
                float f5 = 12.0f * this.dp;
                float f6 = rectF.left + f5;
                float f7 = rectF.right - f5;
                float f8 = ((f7 - f6) * btn.val) + f6;
                this.paint.setStyle(Paint.Style.FILL);
                this.paint.setColor(822083583);
                this.tmpRect.set(f6, fCenterY - (3.0f * this.dp), f7, (3.0f * this.dp) + fCenterY);
                canvas.drawRoundRect(this.tmpRect, 3.0f * this.dp, 3.0f * this.dp, this.paint);
                this.paint.setColor(SolarSimTheme.SOLAR);
                this.tmpRect.set(f6, fCenterY - (3.0f * this.dp), f8, (3.0f * this.dp) + fCenterY);
                canvas.drawRoundRect(this.tmpRect, 3.0f * this.dp, 3.0f * this.dp, this.paint);
                this.paint.setColor(this.activeSlider == btn.id ? 1079686399 : 0);
                canvas.drawCircle(f8, fCenterY, 18.0f * this.dp, this.paint);
                this.paint.setColor(-1);
                canvas.drawCircle(f8, fCenterY, 10.0f * this.dp, this.paint);
                this.paint.setStyle(Paint.Style.STROKE);
                this.paint.setStrokeWidth(2.0f * this.dp);
                this.paint.setColor(SolarSimTheme.SOLAR);
                canvas.drawCircle(f8, fCenterY, 10.0f * this.dp, this.paint);
                this.paint.setStyle(Paint.Style.FILL);
                break;
            case ST_COMMANDER: {
                float q = 10.0f * this.dp, size = rectF.height() - 2 * this.dp, at = rectF.left + size + 12 * this.dp, room = rectF.right - at - 46 * this.dp;
                this.paint.setStyle(Paint.Style.FILL);
                this.paint.setColor(z ? 822083583 : 419430399);
                canvas.drawRoundRect(rectF, q, q, this.paint);
                this.paint.setStyle(Paint.Style.STROKE);
                this.paint.setStrokeWidth(1.0f * this.dp);
                this.paint.setColor(1358954495);
                canvas.drawRoundRect(rectF, q, q, this.paint);
                this.paint.setStyle(Paint.Style.FILL);
                PeopleArt.Look look = shownCommander(createCommander());
                if (look != null) CommanderView.portrait(canvas, this.paint, look, rectF.left + 5 * this.dp, rectF.top + this.dp, size, commanderTime());
                boolean two = rectF.height() > 30 * this.dp;
                this.text.setTextAlign(Paint.Align.LEFT);
                this.text.setFakeBoldText(true);
                fitText(btn.label, room, 14.0f * this.dp);
                this.text.setColor(SolarSimTheme.TEXT);
                canvas.drawText(btn.label, at, fCenterY + (two ? -1 : 5) * this.dp, this.text);
                this.text.setFakeBoldText(false);
                if (two) {
                    fitText(btn.sub, room, 10.5f * this.dp);
                    this.text.setColor(SolarSimTheme.SECONDARY_TEXT);
                    canvas.drawText(btn.sub, at, fCenterY + 12 * this.dp, this.text);
                }
                this.text.setTextAlign(Paint.Align.RIGHT);
                this.text.setTextSize(10.0f * this.dp);
                this.text.setColor(SolarSimTheme.SOLAR);
                canvas.drawText("EDIT", rectF.right - (10.0f * this.dp), (4.0f * this.dp) + fCenterY, this.text);
                break;
            }
            case 13:
                float f9 = this.dp * 10.0f;
                this.paint.setStyle(Paint.Style.FILL);
                this.paint.setColor(z ? 822083583 : 419430399);
                canvas.drawRoundRect(rectF, f9, f9, this.paint);
                this.paint.setStyle(Paint.Style.STROKE);
                this.paint.setStrokeWidth(1.0f * this.dp);
                this.paint.setColor(1358954495);
                canvas.drawRoundRect(rectF, f9, f9, this.paint);
                this.paint.setStyle(Paint.Style.FILL);
                this.text.setTextAlign(Paint.Align.LEFT);
                fitText(btn.label, rectF.width() - (50.0f * this.dp), 14.0f * this.dp);
                this.text.setColor(-1);
                canvas.drawText(btn.label, rectF.left + (12.0f * this.dp), (5.0f * this.dp) + fCenterY, this.text);
                this.text.setTextAlign(Paint.Align.RIGHT);
                this.text.setTextSize(10.0f * this.dp);
                this.text.setColor(SolarSimTheme.SOLAR);
                canvas.drawText("EDIT", rectF.right - (10.0f * this.dp), (4.0f * this.dp) + fCenterY, this.text);
                break;
            case ST_NOTE: // a line to read
                this.text.setTextAlign(Paint.Align.LEFT);
                fitText(btn.label, rectF.width() - 4.0f * this.dp, 14.0f * this.dp);
                this.text.setColor(0xFFDCE6F2);
                canvas.drawText(btn.label, rectF.left + 2.0f * this.dp, fCenterY + 5.0f * this.dp, this.text);
                break;
            case ST_PANEL:
                panel(canvas, rectF, 14.0f * this.dp, SolarSimTheme.CARD);
                break;
            case 14:
                this.text.setTextAlign(Paint.Align.LEFT);
                this.text.setTextSize(10.0f * this.dp);
                this.text.setColor(-1711276033);
                canvas.drawText(btn.label, (2.0f * this.dp) + rectF.left, btn.sub != null ? fCenterY - (4.0f * this.dp) : (4.0f * this.dp) + fCenterY, this.text);
                if (btn.sub != null) {
                    this.text.setFakeBoldText(true);
                    fitText(btn.sub, rectF.width() - (4.0f * this.dp), 15.0f * this.dp);
                    this.text.setColor(SolarSimTheme.SOLAR);
                    canvas.drawText(btn.sub, rectF.left + (2.0f * this.dp), (14.0f * this.dp) + fCenterY, this.text);
                    this.text.setFakeBoldText(false);
                }
                break;
            case 15:
                float f10 = this.dp * 14.0f;
                this.paint.setStyle(Paint.Style.FILL);
                this.paint.setColor(z ? 687865855 : 352321535);
                canvas.drawRoundRect(rectF, f10, f10, this.paint);
                this.text.setTextAlign(Paint.Align.LEFT);
                this.text.setFakeBoldText(true);
                fitText(btn.label, rectF.width() - (90.0f * this.dp), 15.0f * this.dp);
                this.text.setColor(-1);
                canvas.drawText(btn.label, rectF.left + (16.0f * this.dp), fCenterY - (2.0f * this.dp), this.text);
                this.text.setFakeBoldText(false);
                fitText(btn.sub, rectF.width() - (90.0f * this.dp), 11.0f * this.dp);
                this.text.setColor(-2130706433);
                canvas.drawText(btn.sub, rectF.left + (16.0f * this.dp), (15.0f * this.dp) + fCenterY, this.text);
                float f11 = this.dp * 44.0f;
                float f12 = this.dp * 24.0f;
                float f13 = (rectF.right - (16.0f * this.dp)) - f11;
                this.tmpRect.set(f13, fCenterY - (f12 / 2.0f), f13 + f11, (f12 / 2.0f) + fCenterY);
                this.paint.setColor(btn.on ? SolarSimTheme.SOLAR : 1090519039);
                canvas.drawRoundRect(this.tmpRect, f12 / 2.0f, f12 / 2.0f, this.paint);
                this.paint.setColor(-1);
                canvas.drawCircle(btn.on ? (f13 + f11) - (f12 / 2.0f) : (f12 / 2.0f) + f13, fCenterY, (f12 / 2.0f) - (3.0f * this.dp), this.paint);
                break;
            case 16:
                float f14 = this.dp * 14.0f;
                this.paint.setStyle(Paint.Style.FILL);
                this.paint.setColor(z ? 822083583 : 385875967);
                canvas.drawRoundRect(rectF, f14, f14, this.paint);
                if (btn.on) {
                    this.paint.setStyle(Paint.Style.STROKE);
                    this.paint.setStrokeWidth(1.5f * this.dp);
                    this.paint.setColor(SolarSimTheme.SOLAR);
                    canvas.drawRoundRect(rectF, f14, f14, this.paint);
                    this.paint.setStyle(Paint.Style.FILL);
                }
                this.icons.draw(canvas, U_GEN_SHAPE_NEXT, (26.0f * this.dp) + rectF.left, (26.0f * this.dp) + rectF.top, this.dp * 10.0f, -4205313);
                float f15 = rectF.left + (50.0f * this.dp);
                float f16 = (rectF.right - f15) - (52.0f * this.dp);
                this.text.setTextAlign(Paint.Align.LEFT);
                this.text.setFakeBoldText(true);
                fitText(btn.label, f16, 16.0f * this.dp);
                this.text.setColor(-1);
                canvas.drawText(btn.label, f15, rectF.top + (31.0f * this.dp), this.text);
                this.text.setFakeBoldText(false);
                String[] strArrSplit = btn.sub.split("\n");
                int i6 = 0;
                while (i6 < strArrSplit.length) {
                    fitText(strArrSplit[i6], (rectF.right - f15) - (14.0f * this.dp), 11.0f * this.dp);
                    this.text.setColor(i6 == 0 ? -1711276033 : -6488120);
                    canvas.drawText(strArrSplit[i6], f15, rectF.top + (52.0f * this.dp) + (i6 * 17 * this.dp), this.text);
                    i6++;
                }
                break;
        }
    }

    /* JADX INFO: Access modifiers changed from: private */
    public static double clamp(double d, double d2, double d3) {
        if (d < d2) {
            return d2;
        }
        return d > d3 ? d3 : d;
    }

    static float mod(float f, float f2) {
        float f3 = f % f2;
        return f3 < 0.0f ? f3 + f2 : f3;
    }

    /** a visitor's name without its kind ("Interstellar object Boast" is "Boast"; a great comet keeps "Great") */
    static String visitorShortName(String n) {
        if (n.startsWith("Interstellar object ")) return n.substring(20);
        if (n.startsWith("Comet ")) return n.substring(6);
        return n;
    }

    static int lighten(int i) {
        return Color.rgb(Math.min(255, Color.red(i) + 70), Math.min(255, Color.green(i) + 70), Math.min(255, Color.blue(i) + 70));
    }

    static float nebPeriod(int i, int i2) {
        return 3.0f * Math.max(i, i2);
    }

    static String trimZeros(double d) {
        String strSubstring = String.format(Locale.US, "%.2f", Double.valueOf(d));
        while (strSubstring.endsWith("0")) {
            strSubstring = strSubstring.substring(0, strSubstring.length() - 1);
        }
        return strSubstring;
    }

    static int darkenTo(int i, float f) {
        return Color.rgb((int) (Color.red(i) * f), (int) (Color.green(i) * f), (int) (Color.blue(i) * f));
    }

    static int darken(int i) {
        return Color.rgb(Color.red(i) / 4, Color.green(i) / 4, Color.blue(i) / 4);
    }

    int vary(int i) {
        float[] fArr = new float[3];
        Color.colorToHSV(i, fArr);
        fArr[1] = (float) clamp(((double) fArr[1]) * (0.7d + (this.rnd.nextDouble() * 0.5d)), 0.0d, G);
        fArr[2] = (float) clamp(((double) fArr[2]) * (0.6d + (this.rnd.nextDouble() * 0.4d)), 0.0d, G);
        return Color.HSVToColor(fArr);
    }
}
