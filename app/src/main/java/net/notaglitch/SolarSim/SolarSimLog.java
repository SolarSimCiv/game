package net.notaglitch.SolarSim;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.time.*;
import java.time.format.DateTimeFormatter;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.regex.Pattern;
import java.util.zip.GZIPOutputStream;

/** Rotating, secret-redacted, Minecraft-style logs for game clients and dedicated servers. */
public final class SolarSimLog {
    private static final DateTimeFormatter CLOCK=DateTimeFormatter.ofPattern("HH:mm:ss");
    private static final DateTimeFormatter ARCHIVE=DateTimeFormatter.ofPattern("yyyy-MM-dd_HH-mm-ss");
    private static final Pattern SECRETS=Pattern.compile("(?i)(Bearer\\s+)[A-Za-z0-9._~+/-]+|((?:access|refresh|id)[_-]?token|authorization|password|secret|registration[_-]?code|(?:oauth[_-]?)?code)\\s*[:=]\\s*[^\\s,}]+");
    private static final Object LOCK=new Object();
    private static final AtomicBoolean INIT=new AtomicBoolean();
    private static volatile PrintStream originalOut,originalErr;
    private static volatile Writer sink;
    private static volatile Path latest;
    private SolarSimLog(){}

    public static void install(Path folder,String label){
        if(!INIT.compareAndSet(false,true))return;
        synchronized(LOCK){
            originalOut=System.out;originalErr=System.err;
            try{
                Files.createDirectories(folder);
                latest=folder.resolve("latest.log");
                if(Files.isRegularFile(latest)&&Files.size(latest)>0){
                    Path archive=folder.resolve(ARCHIVE.format(LocalDateTime.now())+"-"+Long.toHexString(System.nanoTime())+".log.gz");
                    try(InputStream in=Files.newInputStream(latest);
                        OutputStream out=new GZIPOutputStream(Files.newOutputStream(archive,StandardOpenOption.CREATE_NEW))){
                        in.transferTo(out);
                    }
                }
                sink=Files.newBufferedWriter(latest,StandardCharsets.UTF_8,StandardOpenOption.CREATE,StandardOpenOption.TRUNCATE_EXISTING);
                System.setOut(new PrintStream(new Mirror(originalOut,"INFO"),true,StandardCharsets.UTF_8));
                System.setErr(new PrintStream(new Mirror(originalErr,"ERROR"),true,StandardCharsets.UTF_8));
                log("Bootstrap","INFO","Logging started: "+label);
                try(var files=Files.list(folder)){
                    int days=30;
                    try { days=Integer.parseInt(System.getProperty("solarsim.logs.retention_days","30")); }
                    catch(NumberFormatException ignored){}
                    Instant cutoff=Instant.now().minus(Duration.ofDays(Math.max(1,Math.min(365,days))));
                    files.filter(p->p.getFileName().toString().endsWith(".log.gz")).forEach(p->{
                        try{if(Files.getLastModifiedTime(p).toInstant().isBefore(cutoff))Files.deleteIfExists(p);}
                        catch(IOException ignored){}
                    });
                }
                Runtime.getRuntime().addShutdownHook(new Thread(SolarSimLog::close,"solar-log-close"));
            }catch(Exception e){originalErr.println("Could not initialize logs: "+e.getClass().getSimpleName());}
        }
    }
    public static void log(String category,String level,String message){
        synchronized(LOCK){
            if(sink==null)return;
            String categorySafe=category==null?"Main":category.replaceAll("[\\r\\n\\[\\]]","_");
            String levelSafe=level==null?"INFO":level.replaceAll("[^A-Z]","");
            try{
                sink.write("["+LocalTime.now().format(CLOCK)+"] ["+categorySafe+"/"+levelSafe+"]: "+
                        redact(message).replace("\r","").replace("\n","\\n")+"\n");
                sink.flush();
            }catch(IOException e){
                try{sink.close();}catch(IOException ignored){}
                sink=null; originalErr.println("Log sink failed: "+e.getClass().getSimpleName());
            }
        }
    }
    public static String redact(String s){
        if(s==null)return "";
        return SECRETS.matcher(s).replaceAll(m->m.group(1)!=null?m.group(1)+"[REDACTED]":m.group(2)+"=[REDACTED]");
    }
    public static void close(){
        synchronized(LOCK){if(sink!=null){try{sink.flush();sink.close();}catch(IOException ignored){}sink=null;}}
    }
    public static String tail(int lineLimit,int charLimit){
        Path p=latest;
        if(p==null||!Files.isRegularFile(p))return "";
        int max=Math.max(100,Math.min(8000,charLimit));
        try(var f=new RandomAccessFile(p.toFile(),"r")){
            int n=(int)Math.min(f.length(),Math.max(16384,max*3));
            byte[] bytes=new byte[n];f.seek(f.length()-n);f.readFully(bytes);
            String[] lines=new String(bytes,StandardCharsets.UTF_8).split("\n");
            StringBuilder out=new StringBuilder();
            for(int i=Math.max(0,lines.length-Math.min(150,lineLimit));i<lines.length;i++){
                if(out.length()>0)out.append('\n');
                out.append(lines[i]);
            }
            String result=out.toString();
            return redact(result.length()>max?result.substring(result.length()-max):result);
        }catch(IOException ignored){return "";}
    }
    private static final class Mirror extends OutputStream {
        private final PrintStream console;private final String level;
        private final ByteArrayOutputStream buffer=new ByteArrayOutputStream();
        Mirror(PrintStream console,String level){this.console=console;this.level=level;}
        @Override public synchronized void write(int c){
            console.write(c);
            if(c==10)commit();else if(buffer.size()<8192)buffer.write(c);
        }
        @Override public synchronized void write(byte[] data,int offset,int len){
            console.write(data,offset,len);
            for(int i=offset;i<offset+len;i++){
                if(data[i]==10)commit();
                else if(buffer.size()<8192)buffer.write(data[i]);
            }
        }
        private void commit(){
            if(buffer.size()==0)return;
            String text=buffer.toString(StandardCharsets.UTF_8);buffer.reset();
            SolarSimLog.log(Thread.currentThread().getName(),level,text);
        }
        @Override public void flush(){console.flush();}
    }
}
