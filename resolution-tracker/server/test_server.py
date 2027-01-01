import json
import tempfile
import threading
import time
import unittest
import urllib.error
import urllib.request
from http.server import ThreadingHTTPServer
from pathlib import Path

import server


class ServerTest(unittest.TestCase):
    def setUp(self):
        self.dir = tempfile.TemporaryDirectory()
        self.addCleanup(self.dir.cleanup)
        store = server.Store(Path(self.dir.name) / "t.db")
        self.addCleanup(store.db.close)
        self.http = ThreadingHTTPServer(("127.0.0.1", 0), server.make_handler(store, "secret"))
        self.http.RequestHandlerClass.log_message = lambda *a: None
        threading.Thread(target=self.http.serve_forever, args=(0.02,), daemon=True).start()
        self.addCleanup(self.http.server_close)
        self.addCleanup(self.http.shutdown)

    def sync(self, *changes, token="secret"):
        request = urllib.request.Request(
            f"http://127.0.0.1:{self.http.server_port}/api/sync",
            json.dumps({"changes": changes}).encode(),
            {"Authorization": f"Bearer {token}"},
        )
        try:
            with urllib.request.urlopen(request) as response:
                return response.status, json.load(response).get("entries")
        except urllib.error.HTTPError as error:
            with error:
                return error.code, None

    @staticmethod
    def change(value, updated_at, habit="training", date="2027-01-01"):
        return {"date": date, "habit": habit, "value": value, "updated_at": updated_at}

    def test_newest_edit_wins(self):
        self.sync(self.change(1, 200))
        _, entries = self.sync(self.change(0, 100))
        self.assertEqual(entries[0]["value"], 1)
        _, entries = self.sync(self.change(None, 300))
        self.assertIsNone(entries[0]["value"])

    def test_future_clock_is_clamped(self):
        _, entries = self.sync(self.change(1, 10**15))
        self.assertLessEqual(entries[0]["updated_at"], time.time() * 1000)

    def test_rejects_bad_token(self):
        self.assertEqual(self.sync(token="nope")[0], 401)
        self.assertEqual(self.sync(token="n\u00f8")[0], 401)

    def test_rejects_bad_changes_as_a_whole(self):
        for bad in (
            self.change(2, 1), self.change(True, 1), self.change(25, 1, "sleep"),
            self.change(1, 1, "chess"), self.change(1, 1, date="2027-02-30"),
            self.change(1, "1"), self.change(float("nan"), 1), "x",
        ):
            self.assertEqual(self.sync(self.change(1, 1), bad)[0], 400, bad)
        self.assertEqual(self.sync(), (200, []))

    def test_token_is_private_and_stable(self):
        path = Path(self.dir.name)
        token = server.load_token(path)
        self.assertEqual(token, server.load_token(path))
        self.assertEqual((path / "token").stat().st_mode & 0o777, 0o600)


if __name__ == "__main__":
    unittest.main()
