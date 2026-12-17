package net.notaglitch.launcher;

import net.notaglitch.SolarSim.NagApi;
import net.notaglitch.SolarSim.NagController;
import org.json.JSONArray;
import org.json.JSONObject;

import javax.swing.*;
import javax.swing.border.EmptyBorder;
import java.awt.*;
import java.io.IOException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Native launcher inbox sharing the game's NAG OAuth session and account-wide server. */
final class LauncherMessages implements AutoCloseable {
    private static final String PATH="/api/social/messages";
    private static final Color TEXT=LauncherView.TEXT, MUTED=LauncherView.MUTED,
            PANEL=LauncherView.PANEL, BORDER=new Color(66,60,91);
    private final NagController nag;
    // Its own thread: Discord and avatars share another, and a slow call there used to hold messages up.
    private final ExecutorService io=Executors.newSingleThreadExecutor(r->{
        Thread thread=new Thread(r,"solarsim-launcher-messages");
        thread.setDaemon(true);
        return thread;
    });
    private JPanel content, body;
    private JLabel status;
    private JTextField composing;
    private String composingFor="";
    /** null until the conversations have loaded; kept while the menu is closed, for the same account only */
    private JSONArray inbox;
    private String account="";
    private String self="", selected="", displayedData="";
    private boolean attached, busy, closed;
    private long lastRefresh;
    private int generation;

    LauncherMessages(NagController nag) {
        this.nag=nag;
    }

    void attach(JPanel parent, boolean signedIn) {
        detach();
        attached=true;
        content=LauncherView.panel(new BorderLayout(0,8),PANEL);
        content.setAlignmentX(Component.LEFT_ALIGNMENT);
        content.setMaximumSize(new Dimension(Integer.MAX_VALUE,378));
        content.setPreferredSize(new Dimension(310,360));
        body=LauncherView.panel(new BorderLayout(0,6),PANEL);
        status=LauncherView.label("",11,MUTED);
        content.add(body,BorderLayout.CENTER);
        content.add(status,BorderLayout.SOUTH);
        parent.add(content);
        if (!signedIn) {
            status.setText("Sign in to Not a Glitch to view messages.");
            return;
        }
        String now=nag.snapshot().profile.id;
        if(!account.equals(now)) {account=now;inbox=null;self="";}
        showInbox();
    }

    void detach() {
        attached=false;
        generation++;
        busy=false;
        selected="";
        composing=null;
        composingFor="";
        displayedData="";
        content=null;
        body=null;
        status=null;
    }

    void poll() {
        if (!attached || closed || !nag.snapshot().profile.signedIn()) return;
        if (System.currentTimeMillis()-lastRefresh >= 6000) refresh();
    }

    private JPanel column() {
        JPanel panel=LauncherView.panel(new BorderLayout(),PANEL);
        panel.setLayout(new BoxLayout(panel,BoxLayout.Y_AXIS));
        return panel;
    }

    private JButton button(String text,Runnable action) {
        JButton b=LauncherView.button(text,false);
        b.setFont(new Font("Segoe UI",Font.PLAIN,12));
        b.setAlignmentX(Component.LEFT_ALIGNMENT);
        b.addActionListener(e->action.run());
        return b;
    }

    private void message(String text) {
        if (status!=null) status.setText(text);
    }

    private interface Work { JSONObject execute(String access) throws IOException; }
    private interface Result { void receive(JSONObject response); }

    private void runIO(Work work, Result onSuccess) {
        if (!attached || closed) return;
        if (busy) {message("Updating messages; please retry shortly.");return;}
        String access=nag.activeAccessToken();
        if (access==null) {
            message("Connecting to your account...");
            lastRefresh=0;
            return;
        }
        busy=true;
        int epoch=generation;
        io.execute(()->{
            JSONObject result=null;
            String error=null;
            try { result=work.execute(access); }
            catch(NagApi.ApiException failure) {
                error=failure.code==401?"Your sign-in expired; sign in again."
                        :failure.code==429?"Too many requests; retry shortly."
                        :"Messaging request failed (HTTP "+failure.code+").";
            }
            catch(IOException failure) { error="Messaging is temporarily unavailable."; }
            catch(Exception failure) { error="Messaging request failed."; }
            JSONObject value=result;
            String failureMessage=error;
            SwingUtilities.invokeLater(()->{
                if (closed || !attached || generation!=epoch) return;
                busy=false;
                if(failureMessage!=null) message(failureMessage+" Your messages are safe.");
                else {
                    message("");
                    onSuccess.receive(value);
                }
            });
        });
    }

    private void post(JSONObject action,Runnable after) {
        runIO(access->NagApi.request("POST",PATH,access,action),data->{
            if(data.optBoolean("ok")) {
                if(after!=null) after.run();
                else refresh();
            } else message("The server did not accept the change.");
        });
    }

    private void refresh() {
        if (busy || !attached || closed) return;
        lastRefresh=System.currentTimeMillis();
        String conversation=selected;
        String suffix=conversation.isEmpty()?"":"?id="+conversation;
        runIO(access->NagApi.request("GET",PATH+suffix,access,null),data->{
            if(!conversation.equals(selected)) {lastRefresh=0;refresh();return;}
            if(conversation.isEmpty()) {
                self=data.optString("self","");
                JSONArray loaded=data.optJSONArray("conversations");
                if(loaded==null) {message("Messages could not be read. Your messages are safe.");return;}
                inbox=loaded;
                renderInbox();
            }else {
                String fingerprint=data.toString();
                if(!fingerprint.equals(displayedData)) {
                    displayedData=fingerprint;
                    renderConversation(data);
                    markDisplayedRead(conversation,data);
                }
            }
        });
    }

    /** Mark only the most recently displayed message, never an undelivered invitation. */
    private void markDisplayedRead(String id,JSONObject data) {
        if(data.optBoolean("pending") || data.optInt("unreadCount",0)<=0) return;
        JSONArray messages=data.optJSONArray("messages");
        if(messages==null || messages.isEmpty()) return;
        JSONObject last=messages.optJSONObject(messages.length()-1);
        if(last==null) return;
        long through=last.optLong("id",0);
        if(through<=0 || !id.equals(selected)) return;
        runIO(access->NagApi.request("POST",PATH,access,
                new JSONObject().put("action","read").put("id",id).put("through",through)),
                response->{if(id.equals(selected))lastRefresh=0;});
    }

    private void showInbox() {
        composing=null;
        composingFor="";
        displayedData="";
        selected="";
        renderInbox();
        lastRefresh=0;
        refresh();
    }

    private void showConversation(String id) {
        if(!validConversation(id)) return;
        if(!id.equals(selected)){composing=null;composingFor="";displayedData="";}
        selected=id;
        body.removeAll();
        body.add(LauncherView.label("Loading conversation...",12,MUTED),BorderLayout.CENTER);
        body.revalidate();
        body.repaint();
        lastRefresh=0;
        refresh();
    }

    static boolean validConversation(String value) {
        return value!=null && value.matches("[0-9a-f]{8}(-[0-9a-f]{4}){3}-[0-9a-f]{12}");
    }

    static String conversationTitle(JSONObject c,String self) {
        if("direct".equals(c.optString("type"))) {
            JSONArray members=c.optJSONArray("members");
            if(members!=null) for(int i=0;i<members.length();i++){
                JSONObject member=members.optJSONObject(i);
                if(member!=null && !self.equals(member.optString("id")))
                    return member.optString("name","Direct message");
            }
            return "Direct message";
        }
        return plainTitle(c.optString("title","Group conversation"));
    }

    private static String plainTitle(String value) {
        return value.regionMatches(true,0,"<html",0,5)?" "+value:value;
    }

    static String historyText(JSONArray messages) {
        if(messages==null || messages.isEmpty()) return "No messages yet.";
        StringBuilder out=new StringBuilder();
        for(int i=0;i<messages.length() && i<400;i++) {
            JSONObject row=messages.optJSONObject(i);
            if(row==null) continue;
            if(out.length()>0) out.append("\n\n");
            out.append(row.optString("name","Unknown")).append(":\n")
                    .append(row.optString("text",""));
        }
        return out.length()==0?"No messages yet.":out.toString();
    }

    /** An inbox that hasn't loaded must never look like an empty one. */
    static String emptyText(JSONArray inbox) {
        return inbox==null?"Loading your conversations...":"No conversations yet.";
    }

    private void renderInbox() {
        if(body==null || !selected.isEmpty()) return;
        body.removeAll();
        JPanel toolbar=LauncherView.panel(new FlowLayout(FlowLayout.LEFT,4,0),PANEL);
        toolbar.add(button("New DM",()->create(false)));
        toolbar.add(button("New group",()->create(true)));
        toolbar.add(button("Refresh",()->{lastRefresh=0;refresh();}));
        body.add(toolbar,BorderLayout.NORTH);
        JPanel rows=column();
        if(inbox==null || inbox.isEmpty()) {
            JLabel none=LauncherView.label(emptyText(inbox),12,MUTED);
            none.setBorder(new EmptyBorder(10,4,0,0));
            rows.add(none);
        }
        for(int i=0;inbox!=null && i<inbox.length() && i<200;i++) {
            JSONObject conversation=inbox.optJSONObject(i);
            if(conversation==null) continue;
            String id=conversation.optString("id","");
            if(!validConversation(id)) continue;
            String title=conversationTitle(conversation,self);
            if(conversation.optBoolean("pending")) title="Invitation: "+title;
            int unread=conversation.optInt("unreadCount",0);
            if(unread>0)title+=" ("+unread+" unread)";
            JButton row=button(title,()->showConversation(id));
            row.setToolTipText(conversation.optString("type","direct")+" conversation");
            row.setMaximumSize(new Dimension(Integer.MAX_VALUE,40));
            rows.add(row);
        }
        JScrollPane scroll=new JScrollPane(rows);
        scroll.setBorder(BorderFactory.createLineBorder(BORDER));
        scroll.getViewport().setBackground(PANEL);
        scroll.setHorizontalScrollBarPolicy(ScrollPaneConstants.HORIZONTAL_SCROLLBAR_NEVER);
        scroll.getVerticalScrollBar().setUnitIncrement(16);
        body.add(scroll,BorderLayout.CENTER);
        body.revalidate();
        body.repaint();
    }

    private void renderConversation(JSONObject conversation) {
        if(body==null || selected.isEmpty()) return;
        String preservedDraft=selected.equals(composingFor) && composing!=null?composing.getText():"";
        body.removeAll();
        JPanel top=LauncherView.panel(new BorderLayout(5,3),PANEL);
        top.add(button("Back",this::showInbox),BorderLayout.WEST);
        String heading=conversationTitle(conversation,self);
        JLabel title=LauncherView.label(heading,13,TEXT);
        top.add(title,BorderLayout.CENTER);
        top.add(button("Refresh",()->{lastRefresh=0;refresh();}),BorderLayout.EAST);
        body.add(top,BorderLayout.NORTH);

        JTextArea transcript=new JTextArea(historyText(conversation.optJSONArray("messages")));
        transcript.setEditable(false);
        transcript.setLineWrap(true);
        transcript.setWrapStyleWord(true);
        transcript.setFont(new Font("Segoe UI",Font.PLAIN,12));
        transcript.setForeground(TEXT);
        transcript.setBackground(PANEL);
        transcript.setCaretPosition(transcript.getDocument().getLength());
        transcript.setBorder(new EmptyBorder(8,8,8,8));
        JScrollPane scroll=new JScrollPane(transcript);
        scroll.setBorder(BorderFactory.createLineBorder(BORDER));
        body.add(scroll,BorderLayout.CENTER);

        JPanel actions=LauncherView.panel(new BorderLayout(0,4),PANEL);
        if(conversation.optBoolean("pending")){
            JPanel buttons=LauncherView.panel(new FlowLayout(FlowLayout.LEFT,5,0),PANEL);
            buttons.add(button("Accept",()->post(new JSONObject().put("action","accept")
                    .put("id",selected),()->showConversation(selected))));
            buttons.add(button("Decline",()->post(new JSONObject().put("action","decline")
                    .put("id",selected),this::showInbox)));
            actions.add(buttons,BorderLayout.CENTER);
        }else{
            JPanel write=LauncherView.panel(new BorderLayout(5,0),PANEL);
            JTextField field=new JTextField(preservedDraft);
            composing=field;
            composingFor=selected;
            field.setToolTipText("Message (maximum 512 characters)");
            JButton send=button("Send",()->{
                String text=field.getText().trim();
                if(text.isEmpty() || text.length()>512) {
                    message("Messages must contain 1 to 512 characters.");
                    return;
                }
                String id=selected;
                post(new JSONObject().put("action","send").put("id",id).put("text",text),
                        ()->{if(id.equals(selected)){composing=null;composingFor="";showConversation(id);}});
            });
            field.addActionListener(e->send.doClick());
            write.add(field,BorderLayout.CENTER);
            write.add(send,BorderLayout.EAST);
            actions.add(write,BorderLayout.NORTH);
            JPanel manage=LauncherView.panel(new FlowLayout(FlowLayout.LEFT,5,0),PANEL);
            if("group".equals(conversation.optString("type")) && conversation.optBoolean("canManage"))
                manage.add(button("Invite",this::invite));
            boolean direct="direct".equals(conversation.optString("type"));
            manage.add(button(direct?"Hide chat":"Leave group",()->{
                if(JOptionPane.showConfirmDialog(content,direct?
                        "Hide this chat? Nothing is deleted, and it returns when either of you writes.":
                        "Leave this group? You will need a new invitation to come back.",
                        "Messages",JOptionPane.YES_NO_OPTION)==JOptionPane.YES_OPTION)
                    post(new JSONObject().put("action","leave").put("id",selected),this::showInbox);
            }));
            actions.add(manage,BorderLayout.SOUTH);
        }
        body.add(actions,BorderLayout.SOUTH);
        body.revalidate();
        body.repaint();
    }

    private void create(boolean group) {
        String who=JOptionPane.showInputDialog(content,
                group?"Enter 2 to 7 NAG usernames (comma-separated):":"Enter an exact NAG username:",
                group?"New group conversation":"New direct message",JOptionPane.QUESTION_MESSAGE);
        if(who==null) return;
        List<String> names=recipients(who);
        if(names.isEmpty() || names.size()>(group?7:1) || (group && names.size()<2)){
            message(group?"Enter 2 to 7 distinct NAG usernames.":"Enter one valid NAG username.");
            return;
        }
        String title="";
        if(group) {
            title=JOptionPane.showInputDialog(content,"Group title:","Group conversation",
                    JOptionPane.QUESTION_MESSAGE);
            if(title==null) return;
            title=title.trim();
            if(title.isEmpty() || title.length()>64) {
                message("Group titles must contain 1 to 64 characters.");
                return;
            }
        }
        String groupTitle=title;
        runIO(access->{
            JSONArray members=new JSONArray();
            for(String name:names){
                JSONObject search=NagApi.messageUserByName(access,name);
                JSONArray users=search.optJSONArray("users");
                if(users==null || users.length()!=1)
                    throw new IOException("Unknown account");
                members.put(users.getJSONObject(0).getString("id"));
            }
            JSONObject request=new JSONObject().put("action","create").put("members",members);
            if(group) request.put("title",groupTitle);
            return NagApi.request("POST",PATH,access,request);
        },data->{
            String id=data.optString("id","");
            if(validConversation(id))showConversation(id);
            else message("Could not create conversation.");
        });
    }

    static List<String> recipients(String raw) {
        if(raw==null) return List.of();
        String[] parts=raw.split(",",-1);
        if(parts.length<1 || parts.length>7)return List.of();
        List<String> names=new ArrayList<>();
        Set<String> seen=new HashSet<>();
        for(String part:parts) {
            String name=part.trim();
            if(!name.matches("[A-Za-z0-9_.-]{3,20}") ||
                    !seen.add(name.toLowerCase(java.util.Locale.ROOT))) return List.of();
            names.add(name);
        }
        return names;
    }

    private void invite() {
        String who=JOptionPane.showInputDialog(content,"Invite a NAG username:",
                "Invite to group",JOptionPane.QUESTION_MESSAGE);
        if(who==null) return;
        List<String> names=recipients(who);
        if(names.size()!=1){message("Enter one valid NAG username.");return;}
        String id=selected;
        runIO(access->{
            JSONArray users=NagApi.messageUserByName(access,names.get(0)).optJSONArray("users");
            if(users==null || users.length()!=1)throw new IOException("Unknown account");
            return NagApi.request("POST",PATH,access,new JSONObject().put("action","invite")
                    .put("id",id).put("member",users.getJSONObject(0).getString("id")));
        },data->showConversation(id));
    }

    @Override public void close(){
        closed=true;
        detach();
        io.shutdownNow();
    }
}