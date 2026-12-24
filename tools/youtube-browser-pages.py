"""Pretends to be every website for the browser test. Usage: youtube-browser-pages.py <port> <cert.pem> <log>

Pages report to the log what is on screen and how far it is scrolled.
"""
import http.server, ssl, sys, urllib.parse

PAGE = """<!doctype html><meta name=viewport content="width=device-width">
<style>body{margin:0;font:22px sans-serif}a,button{display:block;width:100%%;box-sizing:border-box;padding:24px;font:inherit}div{height:300px;border-top:1px solid;padding:24px}</style>
<a href="https://www.instagram.com/reels/abc/">Odkaz</a><button onclick="history.pushState(0,'','two');say('show')">Dalsi</button>
<h2>%s</h2>%s
<script>
const say=w=>fetch('/said?'+encodeURIComponent(w+' '+location.host+location.pathname+' t='+Date.now()+' y='+Math.round(scrollY)));
addEventListener('pageshow',()=>say('show'));addEventListener('popstate',()=>say('show'));
setInterval(()=>document.hidden||say('now'),1000);
let t;addEventListener('scroll',()=>{clearTimeout(t);t=setTimeout(()=>say('scrolled'),120)});
</script>"""


class Handler(http.server.BaseHTTPRequestHandler):
    def do_GET(self):
        if self.path.startswith("/said?"):
            with open(sys.argv[3], "a") as log:
                log.write(urllib.parse.unquote(self.path[6:]) + "\n")
            body = b""
        else:
            title = self.headers.get("Host", "") + self.path
            body = (PAGE % (title, "".join(f"<div>{n}</div>" for n in range(80)))).encode()
        self.send_response(200)
        self.send_header("Content-Type", "text/html; charset=utf-8")
        self.send_header("Content-Length", str(len(body)))
        self.end_headers()
        self.wfile.write(body)

    def log_message(self, *args):
        pass


server = http.server.ThreadingHTTPServer(("0.0.0.0", int(sys.argv[1])), Handler)
context = ssl.SSLContext(ssl.PROTOCOL_TLS_SERVER)
context.load_cert_chain(sys.argv[2])
server.socket = context.wrap_socket(server.socket, server_side=True)
server.serve_forever()
