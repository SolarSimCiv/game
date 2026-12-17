package net.notaglitch.SolarSim;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.zip.GZIPOutputStream;

/**
 * Private, rotating Minecraft-style session logs for Android API 21+, Windows
 * and dedicated servers. Mirrors stdout/stderr and redacts known credential
 * formats before they are ever written to disk.
 */
public final class SolarSimLog {
    private static final Pattern SECRETS=Pattern.compile(
            "(?i)(Bearer\\s+)[A-Za-z0-9._~+/-]+|((?:access|refresh|id)[_-]?token|authorization|password|secret|registration[_-]?code|(?:oauth[_-]?)?code)\\s*[:=]\\s*[^\\s,}]+");
    private static final Object LOCK=new Object();
    private static final AtomicBoolean INIT=new AtomicBoolean();
    private static volatile PrintStream originalOut,originalErr;
    private static volatile Writer sink;
    private static volatile File latest;
    /** The latest lines, for a live console; line numbers count from 1 since the process started. */
    private static final int RECENT=600;
    private static final java.util.ArrayDeque<String> recent=new java.util.ArrayDeque<>();
    private static long lineCount;

    private SolarSimLog(){}

    private static String clock(String pattern){
        return new SimpleDateFormat(pattern,Locale.US).format(new Date());
    }

    public static void install(File folder,String label){
        if(!INIT.compareAndSet(false,true))return;
        synchronized(LOCK){
            originalOut=System.out;
            originalErr=System.err;
            try{
                if(!folder.isDirectory()&&!folder.mkdirs())
                    throw new IOException("Could not create private log directory");
                latest=new File(folder,"latest.log");
                if(latest.isFile()&&latest.length()>0){
                    File archive=new File(folder,clock("yyyy-MM-dd_HH-mm-ss")+"-"+
                            Long.toHexString(System.nanoTime())+".log.gz");
                    byte[] buffer=new byte[16384];
                    try(InputStream in=new BufferedInputStream(new FileInputStream(latest));
                        OutputStream out=new GZIPOutputStream(new FileOutputStream(archive))){
                        int n;
                        while((n=in.read(buffer))!=-1)out.write(buffer,0,n);
                    }
                    archive.setReadable(false,false);
                    archive.setReadable(true,true);
                    archive.setWritable(false,false);
                    archive.setWritable(true,true);
                }
                sink=new BufferedWriter(new OutputStreamWriter(new FileOutputStream(latest,false),StandardCharsets.UTF_8));
                latest.setReadable(false,false);
                latest.setReadable(true,true);
                latest.setWritable(false,false);
                latest.setWritable(true,true);
                System.setOut(new PrintStream(new Mirror(originalOut,"INFO"),true,"UTF-8"));
                System.setErr(new PrintStream(new Mirror(originalErr,"ERROR"),true,"UTF-8"));
                log("Bootstrap","INFO","Logging started: "+label);
                int retention=30;
                try{retention=Integer.parseInt(System.getProperty("solarsim.logs.retention_days","30"));}
                catch(NumberFormatException ignored){}
                long cutoff=System.currentTimeMillis()-(Math.max(1,Math.min(365,retention))*86400000L);
                File[] files=folder.listFiles();
                if(files!=null){
                    for(File f:files){
                        if(f.getName().endsWith(".log.gz")&&f.lastModified()<cutoff)
                            f.delete();
                    }
                }
                Runtime.getRuntime().addShutdownHook(new Thread(SolarSimLog::close,"solar-log-close"));
            }catch(Exception e){
                if(originalErr!=null)originalErr.println("Could not initialize logs: "+e.getClass().getSimpleName());
            }
        }
    }

    public static void log(String category,String level,String message){
        synchronized(LOCK){
            String safeCategory=category==null?"Main":category.replaceAll("[\\r\\n\\[\\]]","_");
            String safeLevel=level==null?"INFO":level.replaceAll("[^A-Z]","");
            String line="["+clock("HH:mm:ss")+"] ["+safeCategory+"/"+safeLevel+"]: "+
                    redact(message).replace("\r","").replace("\n","\\n");
            recent.addLast(line);
            if(recent.size()>RECENT)recent.removeFirst();
            lineCount++;
            if(sink==null)return;
            try{
                sink.write(line+"\n");
                sink.flush();
            }catch(IOException e){
                try{sink.close();}catch(IOException ignored){}
                sink=null;
                if(originalErr!=null)originalErr.println("Log sink failed: "+e.getClass().getSimpleName());
            }
        }
    }

    /** How many lines have been logged since the process started. */
    public static long count(){synchronized(LOCK){return lineCount;}}

    /** Lines logged after line number {@code seen}, oldest first. */
    public static Lines after(long seen,int maxLines,int maxChars){
        synchronized(LOCK){
            long number=lineCount-recent.size(),first=0;
            java.util.ArrayList<String> out=new java.util.ArrayList<>();
            int chars=0;
            for(String line:recent){
                if(++number<=seen)continue;
                String item=line.length()>1000?line.substring(0,1000)+"...":line;
                if(!out.isEmpty()&&(out.size()>=maxLines||chars+item.length()>maxChars))break;
                if(out.isEmpty())first=number;
                chars+=item.length();
                out.add(item);
            }
            return new Lines(out.isEmpty()?seen+1:first,out);
        }
    }

    public static final class Lines {
        /** number of the first line here */
        public final long from;
        public final java.util.List<String> text;
        Lines(long from,java.util.List<String> text){this.from=from;this.text=text;}
        public long last(){return from+text.size()-1;}
    }

    public static String redact(String text){
        if(text==null)return "";
        Matcher m=SECRETS.matcher(text);
        StringBuffer out=new StringBuffer();
        while(m.find()){
            String replacement=m.group(1)!=null ? m.group(1)+"[REDACTED]" : m.group(2)+"=[REDACTED]";
            m.appendReplacement(out,Matcher.quoteReplacement(replacement));
        }
        m.appendTail(out);
        return out.toString();
    }

    public static void close(){
        synchronized(LOCK){
            if(sink!=null){try{sink.flush();sink.close();}catch(IOException ignored){}sink=null;}
        }
    }

    public static String tail(int maxLines,int charLimit){
        File file=latest;
        if(file==null||!file.isFile())return "";
        int max=Math.max(100,Math.min(8000,charLimit));
        try(RandomAccessFile reader=new RandomAccessFile(file,"r")){
            int count=(int)Math.min(reader.length(),Math.max(16384,max*3));
            byte[] buffer=new byte[count];
            reader.seek(reader.length()-count);
            reader.readFully(buffer);
            String[] lines=new String(buffer,StandardCharsets.UTF_8).split("\n");
            StringBuilder out=new StringBuilder();
            for(int i=Math.max(0,lines.length-Math.min(150,maxLines));i<lines.length;i++){
                if(out.length()>0)out.append('\n');
                out.append(lines[i]);
            }
            String result=out.toString();
            return redact(result.length()>max?result.substring(result.length()-max):result);
        }catch(IOException ignored){return "";}
    }

    private static final class Mirror extends OutputStream {
        private final PrintStream console;
        private final String level;
        private final ByteArrayOutputStream buffer=new ByteArrayOutputStream();
        Mirror(PrintStream console,String level){this.console=console;this.level=level;}
        @Override public synchronized void write(int c){
            console.write(c);
            if(c==10)commit();
            else if(buffer.size()<8192)buffer.write(c);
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
            String line=new String(buffer.toByteArray(),StandardCharsets.UTF_8);
            buffer.reset();
            SolarSimLog.log(Thread.currentThread().getName(),level,line);
        }
        @Override public void flush(){console.flush();}
    }
}
