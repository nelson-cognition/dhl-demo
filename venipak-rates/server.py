# -*- coding: utf-8 -*-
"""Venipak rates web service

    POST /ws/quote   {"shipment_id": "...", "weight_g": ..., ...}
    GET  /ws/ping

    python3 server.py [port]
"""
import json
import sys
from http.server import BaseHTTPRequestHandler, HTTPServer

import rates


class Handler(BaseHTTPRequestHandler):
    def reply(self, code, body):
        data = json.dumps(body).encode("utf-8")
        self.send_response(code)
        self.send_header("Content-Type", "application/json; charset=utf-8")
        self.send_header("Content-Length", str(len(data)))
        self.end_headers()
        self.wfile.write(data)

    def do_GET(self):
        if self.path == "/ws/ping":
            self.reply(200, {"ok": True})
        else:
            self.reply(404, {"error": "not found"})

    def do_POST(self):
        if self.path != "/ws/quote":
            self.reply(404, {"error": "not found"})
            return
        try:
            shipment = json.loads(self.rfile.read(int(self.headers.get("Content-Length", 0))))
            self.reply(200, rates.quote(shipment))
        except (ValueError, TypeError) as e:
            self.reply(400, {"error": str(e)})

    def log_message(self, *args):
        pass


if __name__ == "__main__":
    port = int(sys.argv[1]) if len(sys.argv) > 1 else 8083
    HTTPServer(("127.0.0.1", port), Handler).serve_forever()
