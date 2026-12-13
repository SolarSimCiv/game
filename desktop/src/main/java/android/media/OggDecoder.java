package android.media;

import com.jcraft.jogg.Packet;
import com.jcraft.jogg.Page;
import com.jcraft.jogg.StreamState;
import com.jcraft.jogg.SyncState;
import com.jcraft.jorbis.Block;
import com.jcraft.jorbis.Comment;
import com.jcraft.jorbis.DspState;
import com.jcraft.jorbis.Info;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;

public final class OggDecoder {
    public static final class DecodedAudio {
        public final int sampleRate;
        public final int channels;
        public final byte[] pcm;
        public final int durationMs;

        public DecodedAudio(int sampleRate, int channels, byte[] pcm, int durationMs) {
            this.sampleRate = sampleRate;
            this.channels = channels;
            this.pcm = pcm;
            this.durationMs = durationMs;
        }
    }

    public static final class HeaderInfo {
        public final int sampleRate;
        public final int channels;
        public final int durationMs;

        public HeaderInfo(int sampleRate, int channels, int durationMs) {
            this.sampleRate = sampleRate;
            this.channels = channels;
            this.durationMs = durationMs;
        }
    }

    public interface PcmSink {
        boolean accept(byte[] pcm, int len) throws InterruptedException;
    }

    public static byte[] readAllBytes(InputStream in) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buf = new byte[8192];
        int r;
        while ((r = in.read(buf)) >= 0) {
            if (r > 0) out.write(buf, 0, r);
        }
        return out.toByteArray();
    }

    public static HeaderInfo probeHeader(byte[] oggBytes) throws IOException {
        SyncState oy = new SyncState();
        StreamState os = new StreamState();
        Page og = new Page();
        Packet op = new Packet();
        Info vi = new Info();
        Comment vc = new Comment();

        oy.init();
        int offset = 0;
        boolean streamInit = false;
        int packetsRead = 0;
        try {
            while (packetsRead < 3 && offset < oggBytes.length) {
                int chunk = Math.min(4096, oggBytes.length - offset);
                int idx = oy.buffer(chunk);
                System.arraycopy(oggBytes, offset, oy.data, idx, chunk);
                offset += chunk;
                oy.wrote(chunk);

                while (packetsRead < 3 && oy.pageout(og) > 0) {
                    if (!streamInit) {
                        os.init(og.serialno());
                        vi.init();
                        vc.init();
                        streamInit = true;
                    }
                    os.pagein(og);
                    while (packetsRead < 3) {
                        int res = os.packetout(op);
                        if (res <= 0) break;
                        if (vi.synthesis_headerin(vc, op) < 0) {
                            throw new IOException("Invalid Vorbis header");
                        }
                        packetsRead++;
                    }
                }
            }
            if (!streamInit || packetsRead < 3 || vi.rate <= 0 || vi.channels <= 0) {
                throw new IOException("Incomplete Ogg Vorbis headers");
            }
            long totalSamples = findLastGranulePos(oggBytes);
            int durationMs = totalSamples > 0 ? (int) ((totalSamples * 1000L) / vi.rate) : 0;
            return new HeaderInfo(vi.rate, vi.channels, durationMs);
        } finally {
            if (streamInit) os.clear();
            vi.clear();
            oy.clear();
        }
    }

    private static long findLastGranulePos(byte[] data) {
        // Scan backward for the last valid OggS capture pattern (version 0) and read 8-byte LE granulepos at +6.
        for (int i = data.length - 27; i >= 0; i--) {
            if (data[i] == 'O' && data[i + 1] == 'g' && data[i + 2] == 'g' && data[i + 3] == 'S' && data[i + 4] == 0) {
                long g = 0;
                for (int b = 7; b >= 0; b--) {
                    g = (g << 8) | (data[i + 6 + b] & 0xFFL);
                }
                if (g > 0) return g;
            }
        }
        return -1L;
    }

    public static DecodedAudio decodeAll(InputStream in) throws IOException {
        byte[] bytes = readAllBytes(in);
        HeaderInfo info = probeHeader(bytes);
        ByteArrayOutputStream pcmOut = new ByteArrayOutputStream(Math.max(4096, bytes.length * 4));
        try {
            streamDecode(new ByteArrayInputStream(bytes), (pcm, len) -> {
                pcmOut.write(pcm, 0, len);
                return true;
            });
        } catch (InterruptedException ignored) {
            Thread.currentThread().interrupt();
        }
        byte[] pcm = pcmOut.toByteArray();
        int bytesPerFrame = Math.max(2, info.channels * 2);
        int computedMs = (int) ((pcm.length / bytesPerFrame) * 1000L / Math.max(1, info.sampleRate));
        return new DecodedAudio(info.sampleRate, info.channels, pcm, Math.max(info.durationMs, computedMs));
    }

    public static void streamDecode(InputStream in, PcmSink sink) throws IOException, InterruptedException {
        SyncState oy = new SyncState();
        StreamState os = new StreamState();
        Page og = new Page();
        Packet op = new Packet();
        Info vi = new Info();
        Comment vc = new Comment();
        DspState vd = new DspState();
        Block vb = new Block(vd);

        oy.init();
        boolean streamInit = false;
        boolean synthInit = false;
        byte[] pcmBuf = new byte[8192];
        try {
            int hdrPackets = 0;
            boolean eof = false;
            while (!eof) {
                int index = oy.buffer(4096);
                int bytes = in.read(oy.data, index, 4096);
                if (bytes <= 0) {
                    eof = true;
                } else {
                    oy.wrote(bytes);
                }

                while (true) {
                    int pageRes = oy.pageout(og);
                    if (pageRes == 0) break;
                    if (pageRes < 0) continue;

                    if (!streamInit) {
                        os.init(og.serialno());
                        vi.init();
                        vc.init();
                        streamInit = true;
                    }
                    os.pagein(og);
                    while (true) {
                        int pktRes = os.packetout(op);
                        if (pktRes == 0) break;
                        if (pktRes < 0) continue;
                        if (hdrPackets < 3) {
                            if (vi.synthesis_headerin(vc, op) < 0) {
                                throw new IOException("Corrupt Vorbis header");
                            }
                            hdrPackets++;
                            if (hdrPackets == 3) {
                                vd.synthesis_init(vi);
                                vb.init(vd);
                                synthInit = true;
                            }
                            continue;
                        }
                        if (!synthInit) continue;
                        if (vb.synthesis(op) == 0) {
                            vd.synthesis_blockin(vb);
                        }
                        float[][][] pcmf = new float[1][][];
                        int[] idx = new int[vi.channels];
                        int samples;
                        while ((samples = vd.synthesis_pcmout(pcmf, idx)) > 0) {
                            int frameBytes = vi.channels * 2;
                            int maxFrames = Math.max(1, pcmBuf.length / frameBytes);
                            int bout = Math.min(samples, maxFrames);
                            int outPos = 0;
                            float[][] chans = pcmf[0];
                            for (int i = 0; i < bout; i++) {
                                for (int ch = 0; ch < vi.channels; ch++) {
                                    int val = Math.round(chans[ch][idx[ch] + i] * 32767f);
                                    if (val > 32767) val = 32767;
                                    else if (val < -32768) val = -32768;
                                    pcmBuf[outPos++] = (byte) (val & 0xFF);
                                    pcmBuf[outPos++] = (byte) ((val >>> 8) & 0xFF);
                                }
                            }
                            vd.synthesis_read(bout);
                            if (!sink.accept(pcmBuf, outPos)) {
                                return;
                            }
                        }
                    }
                    if (og.eos() != 0) eof = true;
                }
            }
        } finally {
            if (synthInit) {
                vb.clear();
                vd.clear();
            }
            if (streamInit) os.clear();
            vi.clear();
            oy.clear();
        }
    }
}
