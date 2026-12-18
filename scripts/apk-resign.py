"""Re-sign an Alpine .apk: drop its signature stream, sign the control stream with our key, keep the data stream."""
import subprocess, sys, zlib, os, tempfile
src, dst, key = sys.argv[1], sys.argv[2], sys.argv[3]
raw = open(src, 'rb').read()
streams, pos = [], 0
while pos < len(raw):
    d = zlib.decompressobj(31); d.decompress(raw[pos:])
    used = len(raw) - pos - len(d.unused_data)
    streams.append(raw[pos:pos + used]); pos += used
    if not d.eof: break
assert len(streams) == 3, f"expected 3 gzip streams, got {len(streams)}"
with tempfile.TemporaryDirectory() as t:
    ctl = os.path.join(t, 'control.tar.gz'); open(ctl, 'wb').write(streams[1])
    subprocess.run(['abuild-sign', '-q', '-k', key, ctl], check=True)
    open(dst, 'wb').write(open(ctl, 'rb').read() + streams[2])
print('re-signed', os.path.basename(dst))
