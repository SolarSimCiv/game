package net.notaglitch.SolarSim;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Path;
import android.graphics.RectF;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Bounded, asynchronous Android image cache for Not a Glitch and Discord friends. */
final class NagAndroidFriends {
    private final ExecutorService io = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "solarsim-friend-avatars"); t.setDaemon(true); return t;
    });
    private final Map<String,Bitmap> cache = new LinkedHashMap<String,Bitmap>(32,0.75f,true) {
        protected boolean removeEldestEntry(Map.Entry<String,Bitmap> e) { return size() > 24; }
    };
    private final Set<String> pending = new HashSet<>();
    private volatile boolean closed;

    boolean draw(Canvas canvas, RectF bounds, String url) {
        if (!NagAndroidAvatar.allowedUrl(url) || closed) return false;
        Bitmap bitmap;
        synchronized(cache) { bitmap=cache.get(url); }
        if (bitmap==null) {
            request(url);
            return false;
        }
        canvas.save();
        Path clip=new Path();
        clip.addOval(bounds,Path.Direction.CW);
        canvas.clipPath(clip);
        canvas.drawBitmap(bitmap,null,bounds,
            new android.graphics.Paint(android.graphics.Paint.FILTER_BITMAP_FLAG));
        canvas.restore();
        return true;
    }

    private void request(String url) {
        synchronized(pending) {
            if (pending.contains(url) || closed) return;
            pending.add(url);
        }
        io.execute(() -> {
            HttpURLConnection connection=null;
            Bitmap bitmap=null;
            try {
                connection=(HttpURLConnection)new URL(url).openConnection();
                connection.setInstanceFollowRedirects(false);
                connection.setConnectTimeout(5000);
                connection.setReadTimeout(5000);
                if (connection.getResponseCode()==200 &&
                    connection.getContentLengthLong()<=1024*1024) {
                    ByteArrayOutputStream out=new ByteArrayOutputStream();
                    try(InputStream in=connection.getInputStream()) {
                        byte[] buffer=new byte[4096];
                        int n;
                        while((n=in.read(buffer))!=-1) {
                            if (out.size()+n>1024*1024) return;
                            out.write(buffer,0,n);
                        }
                    }
                    byte[] image=out.toByteArray();
                    BitmapFactory.Options bounds=new BitmapFactory.Options();
                    bounds.inJustDecodeBounds=true;
                    BitmapFactory.decodeByteArray(image,0,image.length,bounds);
                    BitmapFactory.Options opts=new BitmapFactory.Options();
                    opts.inPreferredConfig=Bitmap.Config.ARGB_8888;
                    while (Math.max(bounds.outWidth,bounds.outHeight)/opts.inSampleSize>256)
                        opts.inSampleSize*=2;
                    bitmap=BitmapFactory.decodeByteArray(image,0,image.length,opts);
                }
            } catch (Exception ignored) {
            } finally {
                if (connection!=null) connection.disconnect();
                synchronized(cache) { if (!closed && bitmap!=null) cache.put(url,bitmap); }
                synchronized(pending) { pending.remove(url); }
            }
        });
    }

    void close() {
        closed=true;
        io.shutdownNow();
        synchronized(cache) { cache.clear(); }
        synchronized(pending) { pending.clear(); }
    }
}
