#!/usr/bin/env python3
"""A stand-in for the Not a Glitch account service: every code is approved at once. accounts.py [port]
A token is "<name>-" followed by dashes, so a test can be any player it likes; other tokens are refused."""
import itertools, json, re, sys
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer

people = itertools.count(1)


class Accounts(BaseHTTPRequestHandler):
    def answer(self, status, body):
        data = json.dumps(body).encode()
        self.send_response(status)
        self.send_header("Content-Type", "application/json")
        self.send_header("Content-Length", str(len(data)))
        self.end_headers()
        self.wfile.write(data)

    def handle_any(self):
        self.rfile.read(int(self.headers.get("Content-Length") or 0))
        who = re.fullmatch(r"Bearer ([A-Za-z0-9]+)-{30,}", self.headers.get("Authorization") or "")
        user = who and {"sub": who[1].encode().hex().ljust(32, "0")[:32], "username": who[1]}
        if self.path == "/api/device/code":
            self.answer(200, {"device_code": "d" * 43, "user_code": "ABCD-1234", "expires_in": 600, "interval": 5})
        elif self.path in ("/api/device/token", "/api/mobile/token"):
            name = "Linked%d" % next(people)
            self.answer(200, {"access_token": name.ljust(50, "-"), "refresh_token": "r" * 50, "expires_in": 900,
                              "user": {"id": name.encode().hex().ljust(32, "0")[:32], "username": name}})
        elif not user:
            self.answer(401, {"error": "invalid_token"})
        elif self.path == "/oauth/userinfo":
            self.answer(200, user)
        else:
            self.answer(200, {"user": user, "friends": [], "invites": []})

    do_GET = do_POST = do_DELETE = handle_any

    def log_message(self, form, *args):
        print(self.command, self.path, args[1], flush=True)


ThreadingHTTPServer(("", int(sys.argv[1]) if len(sys.argv) > 1 else 49700), Accounts).serve_forever()
