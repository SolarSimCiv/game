package net.notaglitch.launcher;

import javax.imageio.ImageIO;
import javax.swing.*;
import javax.swing.border.EmptyBorder;
import java.awt.*;
import java.awt.event.*;
import java.awt.geom.*;
import java.awt.font.TextAttribute;
import java.awt.image.BufferedImage;
import java.io.InputStream;
import java.util.HashMap;
import java.util.Map;
import java.util.Random;

/**
 * SolarSim Civ launcher: entirely custom-painted Swing widgets, with
 * vector glyphs rather than emoji or look-and-feel-dependent symbols.
 *
 * The updater's labels/actions remain separate from the visual design.
 */
public final class LauncherView {
    static final Color BG=new Color(16,19,34), PANEL=new Color(29,32,48),
        ACCENT=new Color(107,88,199), LIGHT_PURPLE=new Color(173,154,255),
        TEXT=new Color(244,241,255), MUTED=new Color(184,179,205),
        BORDER=new Color(57,56,78);
    private static final Font UI=LauncherFonts.ui(Font.PLAIN,13);
    public JPanel rootPanel,titleBar,banner,body,navigation,info;
    public JLabel versionLabel,status,detail,installLabel;
    public JLabel launcherVersion,latestGameVersion,installedGameVersion;
    public JButton primary,check,verify,folder,openFolder,minimize,close,profile;
    public JProgressBar progress;
    private final JLabel stateLabel=label("Preparing installation",12,MUTED);
    private final JLabel percentLabel=label("0%",12,MUTED);
    public volatile BufferedImage avatar;
    private static BufferedImage logo;

    static JPanel panel(LayoutManager layout,Color color){
        JPanel p=new JPanel(layout);
        p.setOpaque(true);p.setBackground(color);return p;
    }
    static JLabel label(String value,int size,Color color){
        JLabel l=new JLabel(value);
        l.setForeground(color);
        l.setFont(UI.deriveFont((float)size));
        return l;
    }
    static JButton button(String value,boolean main){
        return new RoundedButton(value,main);
    }
    private static void quality(Graphics2D g){
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING,RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING,RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_RENDERING,RenderingHints.VALUE_RENDER_QUALITY);
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION,RenderingHints.VALUE_INTERPOLATION_BICUBIC);
    }
    private static BufferedImage logo(){
        if(logo!=null)return logo;
        try(InputStream in=LauncherView.class.getResourceAsStream("/solarsim-icon.png")){
            if(in!=null)logo=ImageIO.read(in);
        }catch(Exception ignored){}
        return logo;
    }
    static class RoundedButton extends JButton {
        final boolean main;
        RoundedButton(String value,boolean main){
            super(value);this.main=main;
            setFont(LauncherFonts.ui(main?Font.BOLD:Font.PLAIN,main?22:13));
            setForeground(TEXT);
            setOpaque(false);setContentAreaFilled(false);setFocusPainted(false);
            setBorder(new EmptyBorder(8,14,8,14));
            setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        }
        @Override protected void paintComponent(Graphics gr){
            Graphics2D g=(Graphics2D)gr.create();quality(g);
            Color c=main?ACCENT:new Color(36,38,57);
            if(getModel().isPressed())c=c.darker();
            else if(getModel().isRollover())c=c.brighter();
            if(!isEnabled())c=new Color(65,62,84);
            g.setColor(c);g.fillRoundRect(0,0,getWidth()-1,getHeight()-1,13,13);
            if(main){
                g.setPaint(new GradientPaint(0,0,new Color(120,102,212,65),0,getHeight(),new Color(63,52,145,25)));
                g.fillRoundRect(0,0,getWidth()-1,getHeight()-1,13,13);
            }
            g.dispose();super.paintComponent(gr);
        }
    }
    private final class IconButton extends JButton {
        final String kind;
        IconButton(String kind){
            this.kind=kind;
            setOpaque(false);setContentAreaFilled(false);setFocusPainted(false);
            setBorder(new EmptyBorder(0,0,0,0));
            setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        }
        @Override protected void paintComponent(Graphics gr){
            Graphics2D g=(Graphics2D)gr.create();quality(g);
            int w=getWidth(),h=getHeight(),cx=w/2,cy=h/2;
            if(getModel().isRollover()){
                g.setColor(new Color(71,67,95,110));g.fillRoundRect(2,3,w-4,h-6,9,9);
            }
            g.setStroke(new BasicStroke(1.6f,BasicStroke.CAP_ROUND,BasicStroke.JOIN_ROUND));
            g.setColor(new Color(226,222,245));
            switch(kind){
                case "min" -> g.drawLine(cx-6,cy,cx+6,cy);
                case "close" -> {
                    g.drawLine(cx-5,cy-5,cx+5,cy+5);
                    g.drawLine(cx+5,cy-5,cx-5,cy+5);
                }
                case "profile" -> {
                    int x=8,y=(h-29)/2;
                    g.setColor(new Color(108,93,170));g.fillOval(x,y,29,29);
                    g.setColor(new Color(171,150,242));
                    g.setStroke(new BasicStroke(1));g.drawOval(x,y,29,29);
                    if(avatar!=null){
                        Shape old=g.getClip();
                        g.setClip(new Ellipse2D.Double(x+1,y+1,27,27));
                        double scale=Math.max(27.0/avatar.getWidth(),27.0/avatar.getHeight());
                        int dw=(int)Math.ceil(avatar.getWidth()*scale);
                        int dh=(int)Math.ceil(avatar.getHeight()*scale);
                        g.drawImage(avatar,x+1+(27-dw)/2,y+1+(27-dh)/2,dw,dh,null);
                        g.setClip(old);
                    }else{
                        g.setColor(TEXT);
                        g.fillOval(x+11,y+7,8,8);
                        g.fillArc(x+6,y+14,18,13,0,180);
                    }
                    g.setColor(MUTED);
                    int arrow=x+38;
                    g.drawLine(arrow,cy-2,arrow+4,cy+2);
                    g.drawLine(arrow+4,cy+2,arrow+8,cy-2);
                }
            }
            g.dispose();
        }
    }
    private static final class NavIcon implements Icon {
        private final String kind;
        NavIcon(String kind){this.kind=kind;}
        public int getIconWidth(){return 16;}
        public int getIconHeight(){return 16;}
        public void paintIcon(Component comp,Graphics gr,int x,int y){
            Graphics2D g=(Graphics2D)gr.create();quality(g);
            g.translate(x,y);g.setColor(new Color(214,206,245));
            g.setStroke(new BasicStroke(1.4f,BasicStroke.CAP_ROUND,BasicStroke.JOIN_ROUND));
            switch(kind){
                case "update" -> {
                    g.drawArc(2,2,12,12,37,265);
                    g.drawLine(11,2,14,5);g.drawLine(14,5,14,1);
                }
                case "shield" -> {
                    Path2D p=new Path2D.Double();p.moveTo(8,1);
                    p.lineTo(14,3);p.lineTo(13,10);p.quadTo(11,14,8,15);
                    p.quadTo(5,14,3,10);p.lineTo(2,3);p.closePath();g.draw(p);
                    g.drawLine(5,8,7,10);g.drawLine(7,10,11,6);
                }
                case "folder" -> {
                    g.drawRoundRect(1,5,14,9,2,2);
                    g.drawLine(1,5,1,3);g.drawLine(1,3,7,3);g.drawLine(7,3,9,5);
                }
                case "settings" -> {
                    g.drawOval(3,3,10,10);g.drawOval(6,6,4,4);
                    for(int i=0;i<8;i++){
                        double a=i*Math.PI/4;int a1=(int)(8+6*Math.cos(a)),b1=(int)(8+6*Math.sin(a));
                        int a2=(int)(8+8*Math.cos(a)),b2=(int)(8+8*Math.sin(a));
                        g.drawLine(a1,b1,a2,b2);
                    }
                }
            }
            g.dispose();
        }
    }
    private JButton nav(String value,String icon){
        JButton b=new JButton(value,new NavIcon(icon)){
            @Override protected void paintComponent(Graphics gr){
                Graphics2D g=(Graphics2D)gr.create();quality(g);
                if(getModel().isRollover()){
                    g.setColor(new Color(52,49,78,165));
                    g.fillRoundRect(2,2,getWidth()-4,getHeight()-4,9,9);
                }
                g.dispose();super.paintComponent(gr);
            }
        };
        b.setForeground(new Color(215,210,232));
        b.setFont(UI.deriveFont(12f));b.setIconTextGap(8);
        b.setOpaque(false);b.setContentAreaFilled(false);b.setFocusPainted(false);
        b.setBorder(new EmptyBorder(8,6,8,6));
        b.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        return b;
    }

    private final class Banner extends JPanel {
        private final double[] starX=new double[94],starY=new double[94],starR=new double[94];
        Banner(){
            super(null);setOpaque(true);
            Random rng=new Random(640221);
            for(int i=0;i<starX.length;i++){
                starX[i]=rng.nextDouble()*960;starY[i]=rng.nextDouble()*355;
                starR[i]=rng.nextDouble()>.9?1.35:.55;
            }
        }
        @Override protected void paintComponent(Graphics original){
            super.paintComponent(original);
            Graphics2D g=(Graphics2D)original.create();quality(g);
            int w=getWidth(),h=getHeight();
            if(w<=0||h<=0){g.dispose();return;}
            double scale=Math.min(w/960.0,h/355.0);
            double dx=(w-960*scale)*.5,dy=(h-355*scale)*.5;
            float planetX=(float)(dx+715*scale),planetY=(float)(dy+164*scale);
            float haloRadius=(float)(Math.max(w,h)*.68);
            g.setColor(new Color(16,19,34));g.fillRect(0,0,w,h);
            g.setPaint(new RadialGradientPaint(planetX,planetY,haloRadius,
                    new float[]{0f,.65f,1f},
                    new Color[]{new Color(73,52,111),new Color(33,27,64),
                            new Color(16,19,34)}));
            g.fillRect(0,0,w,h);
            for(int i=0;i<starX.length;i++){
                int alpha=70+(i*37%115);
                g.setColor(new Color(216,203,254,alpha));
                double sx=starX[i]/960*w,sy=starY[i]/355*h;
                double size=starR[i]*Math.max(.8,scale)*1.6;
                g.fill(new Ellipse2D.Double(sx,sy,size,size));
            }
            g.translate(dx,dy);
            g.scale(scale,scale);
            // Generated from the game's real purple Bio World variant.
            LauncherBioWorld.draw(g,715,164,120);
            // Left-hand wordmark, spacious and intentionally not stretched.
            g.setColor(Color.WHITE);
            g.setFont(LauncherFonts.ui(Font.BOLD,47));
            g.drawString("SolarSim Civ",37,113);
            g.setColor(new Color(189,174,235));
            Font track=LauncherFonts.ui(Font.BOLD,12);
            Map<TextAttribute,Object> attrs=new HashMap<>();
            attrs.put(TextAttribute.TRACKING,0.31f);
            g.setFont(track.deriveFont(attrs));
            g.drawString("BUILD YOUR CIVILIZATION",40,144);
            g.setColor(new Color(87,73,129));g.fillRoundRect(39,169,96,26,6,6);
            g.setColor(new Color(236,227,255));
            g.setFont(LauncherFonts.ui(Font.PLAIN,12));
            g.drawString("ALPHA",67,186);
            g.setColor(new Color(206,199,224));
            g.setFont(LauncherFonts.ui(Font.PLAIN,15));
            g.drawString("Explore. Expand. Evolve.",40,221);
            g.dispose();
        }
    }
    private final class RoundedProgress extends JProgressBar {
        RoundedProgress(){
            super(0,1000);setOpaque(false);
            setForeground(LIGHT_PURPLE);setBackground(new Color(54,50,78));
        }
        @Override protected void paintComponent(Graphics gr){
            Graphics2D g=(Graphics2D)gr.create();quality(g);
            int w=getWidth(),h=Math.min(7,getHeight());
            int y=(getHeight()-h)/2;
            g.setColor(getBackground());g.fillRoundRect(0,y,w,h,7,7);
            int fill=(int)Math.round(w*getPercentComplete());
            if(fill>0){
                g.setColor(getForeground());g.fillRoundRect(0,y,fill,h,7,7);
            }
            g.dispose();
        }
    }

    /** a tab's button: underlined while its page is open */
    private static final class TabButton extends JButton {
        boolean on;
        TabButton(String value){
            super(value);
            setFont(LauncherFonts.ui(Font.BOLD,13));setForeground(MUTED);
            setOpaque(false);setContentAreaFilled(false);setFocusPainted(false);
            setBorder(new EmptyBorder(9,16,10,16));
            setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        }
        @Override protected void paintComponent(Graphics gr){
            super.paintComponent(gr);
            if(!on && !getModel().isRollover() && !isFocusOwner())return;
            Graphics2D g=(Graphics2D)gr.create();quality(g);
            g.setColor(on?LIGHT_PURPLE:BORDER);
            g.fillRoundRect(14,getHeight()-4,getWidth()-28,3,3,3);
            g.dispose();
        }
    }
    static final String PLAY="Play",NOTES="Patch notes",SETTINGS="Settings";
    private final Map<String,TabButton> tabs=new java.util.LinkedHashMap<>();
    private final CardLayout cards=new CardLayout();
    private final JPanel pages=panel(cards,BG);
    private String tab=PLAY;
    final LauncherNotesPanel notes=new LauncherNotesPanel();
    final LauncherSettingsPanel settings;
    /** the versions to pick from, shared by the box under the Play button and the one in Settings */
    final DefaultComboBoxModel<LauncherSettingsPanel.Choice> versions=new DefaultComboBoxModel<>();
    final JComboBox<LauncherSettingsPanel.Choice> versionBox=LauncherWidgets.combo(versions);

    LauncherView(LauncherSettings saved){
        settings=new LauncherSettingsPanel(saved,versions);
        build();
    }
    String tab(){return tab;}
    /** opens a tab; Settings takes the whole window, the others keep the Play button in view */
    void showTab(String name){
        if(tab.equals(SETTINGS) && !name.equals(SETTINGS))settings.commit();
        tab=name;
        tabs.forEach((k,b)->{b.on=k.equals(name);b.setForeground(b.on?TEXT:MUTED);b.repaint();});
        cards.show(pages,name);
        body.setVisible(!name.equals(SETTINGS));
        if(name.equals(NOTES))notes.open();
    }
    private void build(){
        rootPanel=panel(new BorderLayout(),BG);
        titleBar=panel(new BorderLayout(),PANEL);
        titleBar.setPreferredSize(new Dimension(1000,44));

        JPanel brand=panel(new FlowLayout(FlowLayout.LEFT,10,10),PANEL);
        BufferedImage img=logo();
        JLabel brandIcon=new JLabel(){
            @Override protected void paintComponent(Graphics gr){
                Graphics2D g=(Graphics2D)gr.create();quality(g);
                if(img!=null)g.drawImage(img,0,0,22,22,null);
                else{
                    g.setColor(LIGHT_PURPLE);g.drawOval(3,3,16,16);
                    g.drawLine(4,17,19,4);
                }
                g.dispose();
            }
        };
        brandIcon.setPreferredSize(new Dimension(22,22));
        brand.add(brandIcon);
        JLabel name=label("SolarSim Civ Launcher · Alpha "+LauncherMain.VERSION,13,TEXT);
        name.setFont(LauncherFonts.ui(Font.BOLD,13));
        brand.add(name);
        titleBar.add(brand,BorderLayout.WEST);

        JPanel controls=panel(new FlowLayout(FlowLayout.RIGHT,2,3),PANEL);
        profile=new IconButton("profile");profile.setToolTipText("Account and friends");
        profile.setPreferredSize(new Dimension(60,38));
        minimize=new IconButton("min");minimize.setPreferredSize(new Dimension(38,38));
        close=new IconButton("close");close.setPreferredSize(new Dimension(38,38));
        controls.add(profile);controls.add(minimize);controls.add(close);
        titleBar.add(controls,BorderLayout.EAST);
        rootPanel.add(titleBar,BorderLayout.NORTH);

        banner=new Banner();banner.setPreferredSize(new Dimension(1000,355));
        JPanel center=panel(new BorderLayout(),BG);
        JPanel strip=panel(new FlowLayout(FlowLayout.LEFT,4,0),PANEL);
        strip.setBorder(new EmptyBorder(0,12,0,12));
        for(String page:new String[]{PLAY,NOTES,SETTINGS}){
            TabButton b=new TabButton(page);
            b.addActionListener(e -> showTab(page));
            tabs.put(page,b);strip.add(b);
        }
        center.add(strip,BorderLayout.NORTH);
        pages.add(banner,PLAY);pages.add(notes,NOTES);pages.add(settings,SETTINGS);
        center.add(pages,BorderLayout.CENTER);

        body=panel(new BorderLayout(),BG);
        body.setBorder(new EmptyBorder(16,32,12,32));
        body.setPreferredSize(new Dimension(1000,254));
        JPanel statusAndPlay=panel(new BorderLayout(18,0),BG);
        info=panel(new GridLayout(0,1,0,4),BG);
        versionLabel=label("Alpha "+LauncherMain.VERSION+" · Checking game version",17,TEXT);
        versionLabel.setFont(LauncherFonts.ui(Font.BOLD,17));
        JPanel versions=panel(new FlowLayout(FlowLayout.LEFT,0,0),BG);
        launcherVersion=label("",17,TEXT);
        latestGameVersion=label("",17,TEXT);
        installedGameVersion=label("",17,TEXT);
        for(JLabel part:new JLabel[]{launcherVersion,latestGameVersion,installedGameVersion}) {
            part.setFont(LauncherFonts.ui(Font.BOLD,15));
            versions.add(part);
        }
        status=label("Looking for the latest release",13,TEXT);
        detail=label("Downloading release metadata",12,MUTED);
        installLabel=label("",11,MUTED);
        info.add(versions);info.add(status);info.add(detail);info.add(installLabel);
        statusAndPlay.add(info,BorderLayout.CENTER);
        primary=button("Install",true);primary.setPreferredSize(new Dimension(200,58));
        JPanel play=panel(new BorderLayout(0,6),BG);
        versionBox.setPreferredSize(new Dimension(200,30));
        versionBox.setToolTipText("Game version");
        play.add(primary,BorderLayout.CENTER);play.add(versionBox,BorderLayout.SOUTH);
        statusAndPlay.add(play,BorderLayout.EAST);
        body.add(statusAndPlay,BorderLayout.NORTH);

        JPanel middle=panel(new BorderLayout(0,6),BG);
        middle.setBorder(new EmptyBorder(12,0,7,0));
        progress=new RoundedProgress();
        progress.setPreferredSize(new Dimension(800,13));
        middle.add(progress,BorderLayout.NORTH);
        JPanel progressLabels=panel(new BorderLayout(),BG);
        progressLabels.add(stateLabel,BorderLayout.WEST);
        progressLabels.add(percentLabel,BorderLayout.EAST);
        middle.add(progressLabels,BorderLayout.CENTER);
        body.add(middle,BorderLayout.CENTER);
        progress.addChangeListener(e ->{
            if(progress.isStringPainted() && progress.getString()!=null &&
               !progress.getString().isBlank())stateLabel.setText(progress.getString());
            percentLabel.setText((int)(progress.getPercentComplete()*100)+"%");
        });

        JPanel bottom=panel(new BorderLayout(0,10),BG);
        JSeparator divider=new JSeparator();
        divider.setForeground(BORDER);divider.setBackground(BORDER);
        bottom.add(divider,BorderLayout.NORTH);
        navigation=panel(new GridLayout(1,4,6,0),BG);
        navigation.setPreferredSize(new Dimension(100,43));
        check=nav("Check updates","update");
        verify=nav("Verify files","shield");
        openFolder=nav("Game files","folder");
        folder=nav("Settings","settings");
        navigation.add(check);navigation.add(verify);navigation.add(openFolder);navigation.add(folder);
        bottom.add(navigation,BorderLayout.CENTER);
        body.add(bottom,BorderLayout.SOUTH);
        center.add(body,BorderLayout.SOUTH);
        rootPanel.add(center,BorderLayout.CENTER);
        showTab(PLAY);
    }
    public void setAvatar(BufferedImage picture){
        avatar=picture;
        if(profile!=null)profile.repaint();
    }
    public void attach(JFrame frame){
        minimize.addActionListener(e -> frame.setState(Frame.ICONIFIED));
        close.addActionListener(e -> frame.dispatchEvent(new WindowEvent(frame,WindowEvent.WINDOW_CLOSING)));
        MouseAdapter drag=new MouseAdapter(){
            Point start;
            public void mousePressed(MouseEvent e){start=e.getPoint();}
            public void mouseDragged(MouseEvent e){
                if(start!=null)frame.setLocation(e.getXOnScreen()-start.x,e.getYOnScreen()-start.y);
            }
        };
        titleBar.addMouseListener(drag);titleBar.addMouseMotionListener(drag);
        for(Component c:((JPanel)titleBar.getComponent(0)).getComponents()){
            c.addMouseListener(drag);c.addMouseMotionListener(drag);
        }
    }
}
