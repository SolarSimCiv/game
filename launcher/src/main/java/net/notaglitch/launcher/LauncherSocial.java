package net.notaglitch.launcher;

import net.notaglitch.SolarSim.DesktopPlatform;
import net.notaglitch.SolarSim.NagController;
import net.notaglitch.SolarSim.NagSocial;
import net.notaglitch.SolarSim.NagWindowsCallback;
import net.notaglitch.SolarSim.NagWindowsStore;
import net.notaglitch.SolarSim.SocialFriend;
import net.notaglitch.SolarSim.discord.SocialSdkBackend;

import javax.imageio.ImageIO;
import javax.swing.*;
import javax.swing.border.EmptyBorder;
import java.awt.*;
import java.awt.event.*;
import java.awt.geom.Ellipse2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.net.URI;
import java.net.http.*;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Supplier;

/**
 * Launcher social UI uses the SAME Windows DPAPI account vault, OAuth PKCE flow,
 * localhost callback and Discord SDK as SolarSim Civ's desktop game.
 * The launcher closes its social connections before starting the game so the
 * game can restore the stored credentials without competing refresh-token
 * rotations, OAuth callback ports or Discord sessions.
 */
final class LauncherSocial implements AutoCloseable {
    private static final Color BG=LauncherView.BG, PANEL=LauncherView.PANEL,
            TEXT=LauncherView.TEXT, MUTED=LauncherView.MUTED,
            HOVER=new Color(53,49,78), BORDER=new Color(66,60,91),
            GREEN=new Color(76,198,145), OFFLINE=new Color(124,125,148);
    private static final long DISCORD_APP_ID=1580459145897705545L;
    private static final int MENU_WIDTH=340, MENU_HEIGHT=490;
    private static final Set<String> AVATAR_HOSTS=Set.of(
        "accounts.notaglitch.net", "solarsim.fun", "cdn.discordapp.com",
        "media.discordapp.net", "lh3.googleusercontent.com",
        "lh4.googleusercontent.com", "lh5.googleusercontent.com",
        "lh6.googleusercontent.com", "avatars.githubusercontent.com",
        "cdn.meta-achievements.org", "meta-achievements.org");
    private final JFrame frame;
    private final LauncherView view;
    private final Supplier<Path> gameFolder;
    private final NagController nag;
    private final boolean callbackReady;
    private final ScheduledExecutorService io=Executors.newSingleThreadScheduledExecutor(r -> {
        Thread t=new Thread(r,"solarsim-launcher-social");t.setDaemon(true);return t;
    });
    private final AtomicBoolean discordStarted=new AtomicBoolean(false);
    private volatile SocialSdkBackend discord;
    private volatile String discordStatus="Not connected";
    private volatile List<SocialFriend> discordFriends=List.of();
    private final javax.swing.Timer refreshTimer;
    private final ActionListener profileListener;
    private final WindowListener windowListener;
    private JPanel dropdownPanel, dropdownBlocker, friendRows;
    private JScrollPane friendScroll;
    private LauncherMessages messages;
    private String section="account";
    private String avatarUrl="", currentFriendFingerprint="";
    private final Map<String,BufferedImage> images=new ConcurrentHashMap<>();
    private final Set<String> requested=ConcurrentHashMap.newKeySet();
    private volatile boolean closing;

    LauncherSocial(JFrame frame,LauncherView view,Supplier<Path> gameFolder){
        this.frame=frame;this.view=view;this.gameFolder=gameFolder;
        nag=new NagController(new NagWindowsStore("nag"), new NagController.Launcher() {
            public boolean open(String url){return browse(url);}
            public void onNotice(String notice){SwingUtilities.invokeLater(() -> {
                if(!closing)view.profile.setToolTipText(notice);
            });}
        }, session -> SwingUtilities.invokeLater(() -> notice(
                "Invitation accepted. Open SolarSim Civ to join the session.")),
           DesktopPlatform.current().nagPlatformName(), UUID.randomUUID().toString(),LauncherMain.VERSION);
        callbackReady=NagWindowsCallback.attach(nag);
        messages=new LauncherMessages(nag);
        profileListener=e -> {
            if(dropdownPanel!=null)hideMenu();
            else openMenu("account");
        };
        view.profile.addActionListener(profileListener);
        refreshTimer=new javax.swing.Timer(1800,e -> refreshState());
        refreshTimer.start();
        windowListener=new WindowAdapter(){
            @Override public void windowClosing(WindowEvent e){close();}
            @Override public void windowClosed(WindowEvent e){close();}
        };
        frame.addWindowListener(windowListener);
    }

    private boolean browse(String address) {
        try{
            URI u=URI.create(address);
            return DesktopPlatform.openUrl(u);
        }catch(Exception ignored){return false;}
    }
    private void notice(String s) {
        LauncherUpdateDialog.message(frame,"SolarSim Civ Launcher",s);
    }
    private void signIn() {
        if(!callbackReady){
            notice("No local OAuth callback port is available. Close other SolarSim windows and retry.");
            return;
        }
        String callback=NagWindowsCallback.redirectUri();
        if(callback==null || !nag.signIn(callback))
            notice("Not a Glitch sign-in could not start. Try restarting the launcher.");
    }

    private static boolean allowedAvatar(String address) {
        if(address==null || address.length()>2048)return false;
        try {
            URI u=URI.create(address);
            return "https".equalsIgnoreCase(u.getScheme())
                && u.getUserInfo()==null && (u.getPort()==-1 || u.getPort()==443)
                && u.getHost()!=null && AVATAR_HOSTS.contains(u.getHost().toLowerCase(Locale.ROOT));
        }catch(Exception ignored){return false;}
    }
    private void requestAvatar(String address) {
        if(closing || !allowedAvatar(address) || images.containsKey(address) || !requested.add(address))return;
        io.execute(() -> {
            try{
                HttpClient client=HttpClient.newBuilder().followRedirects(HttpClient.Redirect.NEVER)
                    .connectTimeout(Duration.ofSeconds(4)).build();
                HttpResponse<byte[]> response=client.send(HttpRequest.newBuilder(URI.create(address))
                    .timeout(Duration.ofSeconds(8)).GET().build(),HttpResponse.BodyHandlers.ofByteArray());
                byte[] raw=response.body();
                if(response.statusCode()!=200 || raw.length==0 || raw.length>1_048_576)return;
                BufferedImage img=ImageIO.read(new ByteArrayInputStream(raw));
                if(img==null || img.getWidth()>2048 || img.getHeight()>2048)return;
                images.put(address,img);
                SwingUtilities.invokeLater(() -> {
                    if(closing)return;
                    if(address.equals(avatarUrl))view.setAvatar(img);
                    if(friendRows!=null)friendRows.repaint();
                });
            }catch(Exception ignored){}
        });
    }

    private void refreshState() {
        if(closing)return;
        if(messages!=null)messages.poll();
        NagSocial.Snapshot state=nag.snapshot();
        if(dropdownPanel!=null && "messages".equals(section) && !state.profile.signedIn()){openMenu("account");return;}
        view.profile.setToolTipText(state.profile.signedIn()?
            state.profile.username+" · "+state.status:"Accounts and friends");
        String avatar=state.profile.signedIn()?state.profile.avatarUrl:"";
        if(!avatar.equals(avatarUrl)){
            avatarUrl=avatar;
            view.setAvatar(images.get(avatar));
            requestAvatar(avatar);
        }
        if(dropdownPanel!=null && "friends".equals(section)) {
            String stamp=fingerprint(state);
            if(!stamp.equals(currentFriendFingerprint)){
                currentFriendFingerprint=stamp;
                populateFriends(state);
            }
        }
    }
    private String fingerprint(NagSocial.Snapshot state){
        StringBuilder b=new StringBuilder(state.profile.username).append('|')
                .append(state.status).append('|').append(state.incoming).append('|')
                .append(discordStatus).append('|').append(discordStarted.get());
        for(NagSocial.Relationship f:state.friends)
            b.append('|').append(f.friend.id).append(':').append(f.friend.status).append(':').append(f.status);
        for(SocialFriend f:discordFriends)
            b.append('|').append(f.id).append(':').append(f.status);
        return b.toString();
    }

    private JPanel panel(LayoutManager layout) {return LauncherView.panel(layout,PANEL);}
    private JLabel label(String s,int size,Color color) {return LauncherView.label(s,size,color);}
    private void line(JPanel box) {
        JSeparator s=new JSeparator();s.setForeground(BORDER);s.setBackground(BORDER);
        s.setMaximumSize(new Dimension(Integer.MAX_VALUE,1));s.setAlignmentX(Component.LEFT_ALIGNMENT);
        box.add(Box.createVerticalStrut(8));box.add(s);box.add(Box.createVerticalStrut(8));
    }
    private JButton entry(String name,Runnable action) {
        JButton b=LauncherView.button(name,false);
        b.setHorizontalAlignment(SwingConstants.LEFT);
        b.setFont(LauncherFonts.ui(Font.PLAIN,13));
        b.setAlignmentX(Component.LEFT_ALIGNMENT);
        b.setMaximumSize(new Dimension(Integer.MAX_VALUE,36));
        b.setPreferredSize(new Dimension(MENU_WIDTH-30,36));
        b.setMinimumSize(new Dimension(0,36));
        b.addActionListener(e -> action.run());
        return b;
    }

    private JPanel column(){
        JPanel p=panel(new BorderLayout());
        p.setLayout(new BoxLayout(p,BoxLayout.Y_AXIS));
        p.setAlignmentX(Component.LEFT_ALIGNMENT);
        return p;
    }
    private void header(JPanel host,NagSocial.Snapshot state,boolean back){
        JPanel bar=panel(new BorderLayout(8,0));
        bar.setAlignmentX(Component.LEFT_ALIGNMENT);
        bar.setPreferredSize(new Dimension(MENU_WIDTH-30,48));
        bar.setMaximumSize(new Dimension(Integer.MAX_VALUE,48));
        if(back){
            JButton backBtn=LauncherView.button("‹",false);
            backBtn.setFont(LauncherFonts.symbol(Font.BOLD,20));
            backBtn.setPreferredSize(new Dimension(40,40));
            backBtn.addActionListener(e -> SwingUtilities.invokeLater(() -> openMenu("account")));
            bar.add(backBtn,BorderLayout.WEST);
        }else{
            JLabel avatar=new JLabel(avatarIcon(state.profile.username,state.profile.avatarUrl,false,38));
            bar.add(avatar,BorderLayout.WEST);
        }
        JPanel names=panel(new GridLayout(2,1,0,3));
        JLabel a=label(back?("messages".equals(section)?"Messages":"Friends"):state.profile.signedIn()?state.profile.username:"Your account",16,TEXT);
        a.setFont(LauncherFonts.ui(Font.BOLD,16));
        names.add(a);
        names.add(label(back?"Not a Glitch & Discord":state.profile.signedIn()?
                state.status:"Not signed in",11,MUTED));
        bar.add(names,BorderLayout.CENTER);
        host.add(bar);
        host.add(Box.createVerticalStrut(11));
    }

    private void hideMenu(){
        if(dropdownPanel==null)return;
        JLayeredPane layer=frame.getLayeredPane();
        layer.remove(dropdownPanel);
        if(dropdownBlocker!=null)layer.remove(dropdownBlocker);
        dropdownPanel=null;dropdownBlocker=null;friendRows=null;friendScroll=null;
        if(messages!=null)messages.detach();
        layer.revalidate();layer.repaint();
    }
    private void openMenu(String page){
        hideMenu();
        if(closing)return;
        section=page;
        NagSocial.Snapshot state=nag.snapshot();
        JPanel content=new JPanel(){
            @Override protected void paintComponent(Graphics original){
                Graphics2D g=(Graphics2D)original.create();
                g.setRenderingHint(RenderingHints.KEY_ANTIALIASING,RenderingHints.VALUE_ANTIALIAS_ON);
                g.setColor(PANEL);g.fillRoundRect(0,0,getWidth()-1,getHeight()-1,22,22);
                g.setColor(BORDER);g.drawRoundRect(0,0,getWidth()-1,getHeight()-1,22,22);
                g.dispose();
            }
        };
        content.setLayout(new BoxLayout(content,BoxLayout.Y_AXIS));
        content.setOpaque(false);
        content.setBorder(new EmptyBorder(15,14,15,14));
        header(content,state,!page.equals("account"));
        if(page.equals("account")){
            if(state.profile.signedIn()){
                content.add(entry("Manage my account",() -> {
                    hideMenu();browse("https://accounts.notaglitch.net/account.html");
                }));
            }else{
                content.add(entry("Sign in with Not a Glitch",() -> {hideMenu();signIn();}));
            }
            content.add(entry("Friends",() -> SwingUtilities.invokeLater(() -> openMenu("friends"))));
            content.add(entry("Messages",() -> SwingUtilities.invokeLater(() -> openMenu("messages"))));
            content.add(Box.createVerticalGlue());
            line(content);
            if(state.profile.signedIn())
                content.add(entry("Sign out",() -> {hideMenu();nag.signOut();}));
            else
                content.add(label("Sign in to sync your friends and account.",11,MUTED));
        }else if(page.equals("messages")){
            messages.attach(content,state.profile.signedIn());
        }else{
            // Friends are an actual subpage, not another window.
            friendRows=column();
            friendRows.setBackground(PANEL);
            friendScroll=new JScrollPane(friendRows);
            friendScroll.setBorder(null);
            friendScroll.setOpaque(false);
            friendScroll.getViewport().setBackground(PANEL);
            friendScroll.setHorizontalScrollBarPolicy(ScrollPaneConstants.HORIZONTAL_SCROLLBAR_NEVER);
            friendScroll.getVerticalScrollBar().setUnitIncrement(16);
            friendScroll.setAlignmentX(Component.LEFT_ALIGNMENT);
            friendScroll.setMaximumSize(new Dimension(Integer.MAX_VALUE,MENU_HEIGHT-105));
            friendScroll.setPreferredSize(new Dimension(MENU_WIDTH-32,MENU_HEIGHT-105));
            content.add(friendScroll);
            currentFriendFingerprint=fingerprint(state);
            populateFriends(state);
        }
        content.setSize(MENU_WIDTH,content.getPreferredSize().height);
        JLayeredPane layer=frame.getLayeredPane();
        dropdownBlocker=new JPanel();
        dropdownBlocker.setOpaque(false);
        dropdownBlocker.setBounds(0,0,layer.getWidth(),layer.getHeight());
        dropdownBlocker.addMouseListener(new MouseAdapter(){
            public void mousePressed(MouseEvent e){hideMenu();}
        });
        layer.add(dropdownBlocker,JLayeredPane.MODAL_LAYER);
        dropdownPanel=content;
        int height=Math.min(MENU_HEIGHT,layer.getHeight()-65);
        Point from=SwingUtilities.convertPoint(view.profile,0,view.profile.getHeight(),layer);
        int x=Math.max(8,Math.min(layer.getWidth()-MENU_WIDTH-8,
            from.x+view.profile.getWidth()-MENU_WIDTH));
        int y=Math.max(8,Math.min(layer.getHeight()-height-8,from.y));
        content.setBounds(x,y,MENU_WIDTH,height);
        layer.add(content,JLayeredPane.POPUP_LAYER);
        layer.revalidate();layer.repaint();
    }

    private Icon avatarIcon(String name,String url,boolean online,int size){
        requestAvatar(url);
        return new Icon(){
            public int getIconWidth(){return size;}
            public int getIconHeight(){return size;}
            public void paintIcon(Component c,Graphics g0,int x,int y){
                Graphics2D g=(Graphics2D)g0.create();
                g.setRenderingHint(RenderingHints.KEY_ANTIALIASING,RenderingHints.VALUE_ANTIALIAS_ON);
                int diameter=size-4;
                g.setColor(new Color(89,77,137));
                g.fillOval(x+1,y+1,diameter,diameter);
                BufferedImage im=images.get(url);
                if(im!=null){
                    Shape prev=g.getClip();
                    g.setClip(new Ellipse2D.Double(x+1,y+1,diameter,diameter));
                    double scale=Math.max(diameter/(double)im.getWidth(),diameter/(double)im.getHeight());
                    int dw=(int)Math.round(im.getWidth()*scale),dh=(int)Math.round(im.getHeight()*scale);
                    g.drawImage(im,x+1+(diameter-dw)/2,y+1+(diameter-dh)/2,dw,dh,null);
                    g.setClip(prev);
                }else{
                    String initial=(name==null || name.isBlank())?"?":name.substring(0,1).toUpperCase(Locale.ROOT);
                    g.setColor(TEXT);
                    g.setFont(LauncherFonts.ui(Font.BOLD,Math.max(14,size/2)));
                    FontMetrics metrics=g.getFontMetrics();
                    g.drawString(initial,x+1+(diameter-metrics.stringWidth(initial))/2,
                        y+1+(diameter+metrics.getAscent()-metrics.getDescent())/2);
                }
                if(online){
                    g.setColor(PANEL);g.fillOval(x+size-15,y+size-15,13,13);
                    g.setColor(GREEN);g.fillOval(x+size-13,y+size-13,9,9);
                }
                g.dispose();
            }
        };
    }
    private void sectionTitle(String s){
        JLabel header=label(s,11,MUTED);
        header.setFont(LauncherFonts.ui(Font.BOLD,11));
        header.setBorder(new EmptyBorder(9,6,7,0));
        header.setAlignmentX(Component.LEFT_ALIGNMENT);
        friendRows.add(header);
    }
    private void row(String name,String status,String url,boolean online,Runnable click){
        JPanel box=panel(new BorderLayout(10,0));
        box.setBorder(new EmptyBorder(5,7,5,7));
        box.setAlignmentX(Component.LEFT_ALIGNMENT);
        box.setMaximumSize(new Dimension(Integer.MAX_VALUE,57));
        box.setPreferredSize(new Dimension(MENU_WIDTH-40,54));
        box.add(new JLabel(avatarIcon(name,url,online,39)),BorderLayout.WEST);
        JPanel labels=panel(new GridLayout(2,1,0,3));
        JLabel n=label(name,13,TEXT);
        n.setFont(LauncherFonts.ui(Font.BOLD,13));
        labels.add(n);
        labels.add(label(status,11,online?GREEN:MUTED));
        box.add(labels,BorderLayout.CENTER);
        if(click!=null){
            JButton action=LauncherView.button("Accept",false);
            action.setFont(LauncherFonts.ui(Font.PLAIN,11));
            action.addActionListener(e -> click.run());
            box.add(action,BorderLayout.EAST);
        }
        friendRows.add(box);
    }
    private void populateFriends(NagSocial.Snapshot state){
        if(friendRows==null)return;
        int pos=friendScroll==null?0:friendScroll.getVerticalScrollBar().getValue();
        friendRows.removeAll();
        sectionTitle("NOT A GLITCH");
        if(!state.profile.signedIn()){
            friendRows.add(entry("Sign in to view NAG friends",() -> {
                hideMenu();signIn();
            }));
        }else{
            int accepted=0,requests=0;
            for(NagSocial.Relationship rel:state.friends){
                if("accepted".equals(rel.status)){
                    accepted++;
                    boolean online=rel.friend.status.toLowerCase(Locale.ROOT).startsWith("online");
                    row(rel.friend.name,rel.friend.status,rel.friend.avatarUrl,online,null);
                }else if(rel.status.contains("pending")){
                    requests++;
                    boolean incoming=rel.status.contains("incoming");
                    row(rel.friend.name,incoming?"Incoming friend request":"Request pending",
                        rel.friend.avatarUrl,false,incoming?()->nag.acceptFriend(rel.friend.id):null);
                }
            }
            if(accepted==0)friendRows.add(label("No friends online or connected yet.",12,MUTED));
            if(requests>0)friendRows.add(label(requests+" pending friend request(s)",11,MUTED));
            friendRows.add(entry("Add friend",this::addFriend));
        }
        sectionTitle("DISCORD");
        String stateText=discordStatus;
        if(!discordStarted.get()){
            friendRows.add(entry("Connect Discord",this::connectDiscord));
            if(!"Not connected".equals(stateText))friendRows.add(label(stateText,11,MUTED));
        }else{
            friendRows.add(label(stateText,11,MUTED));
            for(SocialFriend f:discordFriends){
                boolean online=!"Offline".equalsIgnoreCase(f.status);
                row(f.name,f.status,f.avatarUrl,online,null);
            }
            if(discordFriends.isEmpty())friendRows.add(label("No Discord friends available.",11,MUTED));
        }
        friendRows.revalidate();friendRows.repaint();
        if(friendScroll!=null)SwingUtilities.invokeLater(() -> {
            if(friendScroll!=null)friendScroll.getVerticalScrollBar().setValue(pos);
        });
    }
    private void addFriend(){
        if(!nag.snapshot().profile.signedIn()){
            notice("Sign in to Not a Glitch first.");return;
        }
        String username=LauncherUpdateDialog.input(frame,"Add friend","Not a Glitch username:","");
        if(username!=null && username.matches("[A-Za-z0-9_.-]{3,20}"))
            nag.friendRequest(username);
        else if(username!=null)notice("Use a username of 3-20 letters, digits, dots, underscores or dashes.");
    }
    private static Path resolveDiscordNativeDir(Path gameDir, DesktopPlatform.Target target) {
        String partner = target.discordPartnerLibName();
        String shim = target.discordShimLibName();
        Path[] candidates = switch (target.os()) {
            case WINDOWS -> new Path[]{ gameDir, gameDir.resolve("app") };
            case LINUX -> new Path[]{ gameDir.resolve("lib/app"), gameDir };
            case MACOS -> new Path[]{
                gameDir.resolve("SolarSimCiv.app/Contents/app"),
                gameDir.resolve("SolarSimCiv.app/Contents/Frameworks"),
                gameDir
            };
        };
        for (Path dir : candidates) {
            if (Files.isRegularFile(dir.resolve(partner)) && Files.isRegularFile(dir.resolve(shim))) {
                return dir;
            }
        }
        return null;
    }

    private void connectDiscord(){
        if(discordStarted.get()){
            openMenu("friends");return;
        }
        DesktopPlatform.Target target=DesktopPlatform.current();
        if(!target.supportsDiscordSocialSdk()){
            discordStatus="Discord Social SDK unavailable on "+target.displayName()+"; in-game Rich Presence uses Local IPC";
            return;
        }
        discordStatus="Connecting to Discord...";
        io.execute(() -> {
            try{
                Path dir=gameFolder.get();
                Path nativeDir=resolveDiscordNativeDir(dir,target);
                if(nativeDir==null){
                    discordStatus="Game installation (with Discord SDK) required";
                    return;
                }
                if(!SocialSdkBackend.loadFromDir(nativeDir.toFile())){
                    discordStatus="Discord native SDK unavailable";return;
                }
                SocialSdkBackend sdk=new SocialSdkBackend();
                if(!sdk.start(DISCORD_APP_ID,"")){
                    discordStatus="Discord SDK could not initialize";return;
                }
                discord=sdk;
                discordStarted.set(true);
                discordStatus=sdk.socialStatus();
                if(!sdk.restoringSession()){
                    if(!sdk.authorize())discordStatus="Discord authorization could not start";
                }
                io.scheduleWithFixedDelay(() -> {
                    try{
                        sdk.tick();
                        discordStatus=sdk.socialStatus();
                        discordFriends=sdk.friends();
                    }catch(Exception ignored){}
                },0,300,TimeUnit.MILLISECONDS);
            }catch(Exception ignored){discordStatus="Discord SDK unavailable";}
        });
    }

    /**
     * Session handoff: the game and launcher use the same DPAPI refresh-token
     * files. Release both clients before game startup to avoid token rotation
     * conflicts, localhost callback contention and Discord SDK double sessions.
     */
    @Override public void close(){
        if(closing)return;
        closing=true;
        hideMenu();
        refreshTimer.stop();
        messages.close();
        view.profile.removeActionListener(profileListener);
        frame.removeWindowListener(windowListener);
        NagWindowsCallback.detach();
        nag.close(); // does NOT clear the user's credentials or sign them out
        try{
            Future<?> stopped=io.submit(() -> {
                SocialSdkBackend sdk=discord;
                if(sdk!=null)sdk.shutdown();
            });
            stopped.get(3,TimeUnit.SECONDS);
        }catch(Exception ignored){}
        io.shutdownNow();
        images.clear();requested.clear();
    }
}
