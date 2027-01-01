#!/usr/bin/env python3
"""Sync server for the resolution tracker. Python standard library only.

One row per (date, habit). Clients POST their offline changes to /api/sync and
get the full state back. The most recent edit to a row wins.
"""
import argparse
import datetime
import hmac
import json
import os
import re
import secrets
import sqlite3
import threading
import time
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from pathlib import Path

HABITS = ("training", "bible", "sleep")
MAX_BODY = 4 * 1024 * 1024
DEFAULT_DATA = Path(
    os.environ.get("XDG_DATA_HOME") or Path.home() / ".local/share"
) / "resolution-tracker-server"


class BadRequest(Exception):
    pass


def validate(change):
    """Return a clean (date, habit, value, updated_at) tuple or raise BadRequest."""
    if not isinstance(change, dict):
        raise BadRequest("each change must be an object")
    date, habit = change.get("date"), change.get("habit")
    value, updated_at = change.get("value"), change.get("updated_at")
    try:
        if not re.fullmatch(r"[0-9]{4}-[0-9]{2}-[0-9]{2}", date):
            raise ValueError
        datetime.date.fromisoformat(date)
    except (TypeError, ValueError):
        raise BadRequest("date must be YYYY-MM-DD") from None
    if habit not in HABITS:
        raise BadRequest("unknown habit")
    if value is not None:
        limit = 24 if habit == "sleep" else 1
        if type(value) not in (int, float) or not 0 <= value <= limit:
            raise BadRequest(f"{habit} must be null or between 0 and {limit}")
    if type(updated_at) is not int or updated_at < 0:
        raise BadRequest("updated_at must be a time in milliseconds")
    # A device with a fast clock must not win every later conflict.
    return date, habit, value, min(updated_at, int(time.time() * 1000))


class Store:
    def __init__(self, path):
        self.lock = threading.Lock()
        self.db = sqlite3.connect(path, check_same_thread=False)
        self.db.execute(
            """CREATE TABLE IF NOT EXISTS entries (
                 date TEXT NOT NULL, habit TEXT NOT NULL, value REAL,
                 updated_at INTEGER NOT NULL, PRIMARY KEY (date, habit))"""
        )
        self.db.commit()

    def sync(self, changes):
        rows = [validate(c) for c in changes]
        with self.lock:
            with self.db:
                self.db.executemany(
                    """INSERT INTO entries VALUES (?, ?, ?, ?)
                       ON CONFLICT (date, habit) DO UPDATE SET
                         value = excluded.value, updated_at = excluded.updated_at
                       WHERE excluded.updated_at >= entries.updated_at""",
                    rows,
                )
            found = self.db.execute(
                "SELECT date, habit, value, updated_at FROM entries ORDER BY date, habit"
            ).fetchall()
        return [dict(zip(("date", "habit", "value", "updated_at"), r)) for r in found]


def make_handler(store, token):
    expected = f"Bearer {token}".encode()

    class Handler(BaseHTTPRequestHandler):
        timeout = 15

        def reply(self, status, body):
            data = json.dumps(body).encode()
            self.send_response(status)
            self.send_header("Content-Type", "application/json")
            self.send_header("Content-Length", str(len(data)))
            self.end_headers()
            self.wfile.write(data)

        def do_GET(self):
            if self.path == "/health":
                self.reply(200, {"ok": True})
            else:
                self.reply(404, {"error": "not found"})

        def do_POST(self):
            given = self.headers.get("Authorization", "").encode()
            if not hmac.compare_digest(given, expected):
                return self.reply(401, {"error": "wrong or missing token"})
            if self.path != "/api/sync":
                return self.reply(404, {"error": "not found"})
            try:
                length = int(self.headers.get("Content-Length", ""))
                if not 0 <= length <= MAX_BODY:
                    raise BadRequest("body is too large")
                body = json.loads(self.rfile.read(length))
                changes = body.get("changes", []) if isinstance(body, dict) else None
                if not isinstance(changes, list):
                    raise BadRequest("changes must be a list")
                entries = store.sync(changes)
            except (BadRequest, ValueError) as error:
                return self.reply(400, {"error": str(error)})
            self.reply(200, {"entries": entries})

    return Handler


def load_token(data_dir):
    path = data_dir / "token"
    if not path.exists():
        # 80 bits, in lowercase groups that are easy to type on a phone.
        raw = "".join(secrets.choice("abcdefghjkmnpqrstuvwxyz23456789") for _ in range(16))
        text = "-".join(raw[i:i + 4] for i in range(0, 16, 4))
        fd = os.open(path, os.O_WRONLY | os.O_CREAT | os.O_EXCL, 0o600)
        with os.fdopen(fd, "w") as file:
            file.write(text + "\n")
    token = path.read_text().strip()
    if not token:
        raise SystemExit(f"{path} is empty; delete it to generate a new token")
    return token


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--host", default="0.0.0.0")
    parser.add_argument("--port", type=int, default=8787)
    parser.add_argument("--data", type=Path, default=DEFAULT_DATA)
    parser.add_argument("--show-token", action="store_true", help="print the token and exit")
    args = parser.parse_args()

    args.data.mkdir(parents=True, exist_ok=True, mode=0o700)
    token = load_token(args.data)
    if args.show_token:
        print(token)
        return
    store = Store(args.data / "tracker.db")
    server = ThreadingHTTPServer((args.host, args.port), make_handler(store, token))
    print(f"Listening on http://{args.host}:{server.server_port}", flush=True)
    try:
        server.serve_forever()
    except KeyboardInterrupt:
        pass


if __name__ == "__main__":
    main()
