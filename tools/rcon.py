#!/usr/bin/env python3
"""
Minimal Minecraft RCON client for driving /twg gate commands on the dev
server (G6). Usage:

    python3 tools/rcon.py "twg status" "twg pin" "twg golden"

Requires enable-rcon=true in the server's server.properties.
"""

import socket
import struct
import sys

HOST = "127.0.0.1"
PORT = 25575
PASSWORD = "twg-m4-gate"

SERVERDATA_AUTH = 3
SERVERDATA_AUTH_RESPONSE = 2
SERVERDATA_EXECCOMMAND = 2
SERVERDATA_RESPONSE_VALUE = 0


class Rcon:
    def __init__(self, host, port, password, timeout=30.0):
        self.sock = socket.create_connection((host, port), timeout=timeout)
        self.sock.settimeout(timeout)
        self.request_id = 0
        self._auth(password)

    def _pack(self, req_type, body):
        payload = struct.pack("<ii", self.request_id, req_type) + body.encode("utf-8") + b"\x00\x00"
        return struct.pack("<i", len(payload)) + payload

    def _read(self):
        raw_len = self._recv_exact(4)
        (length,) = struct.unpack("<i", raw_len)
        data = self._recv_exact(length)
        req_id, req_type = struct.unpack("<ii", data[:8])
        body = data[8:-2].decode("utf-8", "replace")
        return req_id, req_type, body

    def _recv_exact(self, n):
        buf = b""
        while len(buf) < n:
            chunk = self.sock.recv(n - len(buf))
            if not chunk:
                raise ConnectionError("rcon connection closed")
            buf += chunk
        return buf

    def _auth(self, password):
        self.request_id += 1
        self.sock.sendall(self._pack(SERVERDATA_AUTH, password))
        req_id, req_type, _ = self._read()
        if req_id != self.request_id:
            raise PermissionError("rcon auth rejected (bad password?)")
        # some servers send an extra empty response packet
        self.sock.settimeout(0.5)
        try:
            self._read()
        except (socket.timeout, OSError):
            pass
        self.sock.settimeout(30.0)

    def command(self, cmd):
        self.request_id += 1
        my_id = self.request_id
        self.sock.sendall(self._pack(SERVERDATA_EXECCOMMAND, cmd))
        # read until a packet with our id and type RESPONSE_VALUE arrives
        while True:
            req_id, req_type, body = self._read()
            if req_id == my_id:
                return body

    def close(self):
        try:
            self.sock.close()
        except OSError:
            pass


def main():
    if len(sys.argv) < 2:
        print(__doc__)
        return 2
    rcon = Rcon(HOST, PORT, PASSWORD)
    try:
        for cmd in sys.argv[1:]:
            print(f"=== /{cmd}")
            print(rcon.command(cmd))
    finally:
        rcon.close()
    return 0


if __name__ == "__main__":
    sys.exit(main())
