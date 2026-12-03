#!/usr/bin/env python3
"""Mesure la dérive d'horloge d'une télé DLNA : on lui sert un flux MPEG-TS en direct (ffmpeg, temps réel, 25 im/s)
et on relève chaque 30 s le retard accumulé (données produites mais pas encore lues par la télé).
Usage : derive-tele.py <ip_télé> [minutes]"""
import sys, socket, threading, time, subprocess, collections, re, urllib.request, http.server

TV = sys.argv[1]; MINUTES = float(sys.argv[2]) if len(sys.argv) > 2 else 20
ME = socket.socket(socket.AF_INET, socket.SOCK_DGRAM); ME.connect((TV, 80)); ME = ME.getsockname()[0]
PORT = 8765
VBR = 4_000_000  # débit vidéo visé (b/s)
buf = collections.deque(); lock = threading.Lock(); produced = [0]; sent = [0]; t0 = [None]; client = [None]

ff = subprocess.Popen(["ffmpeg", "-loglevel", "error", "-re", "-f", "lavfi", "-i", "testsrc2=size=1920x1080:rate=25",
    "-f", "lavfi", "-i", "sine=frequency=440:sample_rate=44100", "-c:v", "libx264", "-preset", "ultrafast", "-tune", "zerolatency",
    "-g", "25", "-b:v", "4M", "-maxrate", "4M", "-bufsize", "2M", "-pix_fmt", "yuv420p", "-c:a", "aac", "-b:a", "128k",
    "-f", "mpegts", "-muxrate", "4600000", "pipe:1"], stdout=subprocess.PIPE)

def pump():
    while True:
        b = ff.stdout.read(188 * 64)
        if not b: break
        with lock:
            if client[0]: buf.append(b); produced[0] += len(b)
threading.Thread(target=pump, daemon=True).start()

class H(http.server.BaseHTTPRequestHandler):
    protocol_version = "HTTP/1.1"
    def log_message(self, *a): pass
    def do_HEAD(self): print(time.strftime("%H:%M:%S"), "HEAD", self.client_address[0], flush=True); self.head()
    def head(self):
        self.send_response(200)
        for k, v in [("Content-Type", "video/mpeg"), ("Transfer-Encoding", "chunked"), ("transferMode.dlna.org", "Streaming"),
                     ("contentFeatures.dlna.org", "DLNA.ORG_OP=00;DLNA.ORG_CI=0;DLNA.ORG_FLAGS=01700000000000000000000000000000")]:
            self.send_header(k, v)
        self.end_headers()
    def do_GET(self):
        self.head()
        print(f"{time.strftime('%H:%M:%S')} télé branchée ({self.client_address[0]})", flush=True)
        with lock: buf.clear(); client[0] = self; t0[0] = time.time(); produced[0] = sent[0] = 0
        try:
            while True:
                with lock: b = buf.popleft() if buf else None
                if b is None: time.sleep(0.005); continue
                self.wfile.write(b"%x\r\n" % len(b) + b + b"\r\n"); sent[0] += len(b)
        except Exception as e:
            print(f"{time.strftime('%H:%M:%S')} télé débranchée : {e}", flush=True)
            with lock: client[0] = None

srv = http.server.ThreadingHTTPServer(("0.0.0.0", PORT), H)
threading.Thread(target=srv.serve_forever, daemon=True).start()

d = urllib.request.urlopen(f"http://{TV}:49152/description.xml", timeout=4).read().decode()
ctl = re.search(r'AVTransport:1</serviceType>.*?<controlURL>(.*?)</controlURL>', d, re.S).group(1)
def soap(act, body=""):
    x = f'<?xml version="1.0"?><s:Envelope xmlns:s="http://schemas.xmlsoap.org/soap/envelope/" s:encodingStyle="http://schemas.xmlsoap.org/soap/encoding/"><s:Body><u:{act} xmlns:u="urn:schemas-upnp-org:service:AVTransport:1"><InstanceID>0</InstanceID>{body}</u:{act}></s:Body></s:Envelope>'
    r = urllib.request.Request(f"http://{TV}:49152" + ("" if ctl.startswith("/") else "/") + ctl, x.encode(),
        {"Content-Type": 'text/xml; charset="utf-8"', "SOAPACTION": f'"urn:schemas-upnp-org:service:AVTransport:1#{act}"'})
    return urllib.request.urlopen(r, timeout=8).read().decode()
url = f"http://{ME}:{PORT}/live.ts"
didl = ('&lt;DIDL-Lite xmlns="urn:schemas-upnp-org:metadata-1-0/DIDL-Lite/" xmlns:dc="http://purl.org/dc/elements/1.1/" '
        'xmlns:upnp="urn:schemas-upnp-org:metadata-1-0/upnp/"&gt;&lt;item id="1" parentID="0" restricted="1"&gt;'
        '&lt;dc:title&gt;Test&lt;/dc:title&gt;&lt;upnp:class&gt;object.item.videoItem&lt;/upnp:class&gt;'
        f'&lt;res protocolInfo="http-get:*:video/mpeg:DLNA.ORG_OP=00;DLNA.ORG_CI=0;DLNA.ORG_FLAGS=01700000000000000000000000000000"&gt;{url}&lt;/res&gt;'
        '&lt;/item&gt;&lt;/DIDL-Lite&gt;')
soap("Stop") if False else None
soap("SetAVTransportURI", f"<CurrentURI>{url}</CurrentURI><CurrentURIMetaData>{didl}</CurrentURIMetaData>"); time.sleep(1); soap("Play", "<Speed>1</Speed>")
print("lecture demandée", url, flush=True)
end = time.time() + MINUTES * 60
while time.time() < end:
    time.sleep(30)
    st = re.search(r"<CurrentTransportState>(.*?)<", soap("GetTransportInfo"))
    with lock: back = produced[0] - sent[0]
    el = time.time() - t0[0] if t0[0] else 0
    print(f"{time.strftime('%H:%M:%S')} {el/60:5.1f} min  télé {st.group(1) if st else '?'}  retard {back/1e6:6.2f} Mo ≈ {back*8/4.6e6:5.2f} s", flush=True)
soap("Stop"); ff.kill()
