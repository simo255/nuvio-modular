import gzip
import json
from pathlib import Path
import sys
import tempfile
import unittest
from urllib.parse import parse_qs, urlsplit

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))
import import_iptv as iptv


class ImportTest(unittest.TestCase):
    m3u = b'''#EXTM3U
#EXTINF:-1 tvg-id="sports" group-title="Sport",Match HD
https://video.example.org/live/demo/1.m3u8?signature=private
#EXTINF:-1 tvg-id="sports",Match SD
#EXTGRP:Sport
https://video.example.org/2.ts
#EXTINF:-1,Insecure
http://video.example.org/3.ts
#EXTINF:-1,Duplicate
https://video.example.org/2.ts
'''

    def test_playlist_and_xmltv_with_timezone(self):
        guide = b'''<tv><programme stop="20260102110000 +0200" channel="sports" start="20260102100000 +0200">
        <title lang="fr">Match &amp; info</title></programme></tv>'''
        now = iptv.timestamp("20260102083000 +0000")
        payload, count, matched, skipped = iptv.convert(self.m3u, guide, now)
        self.assertEqual((count, matched, skipped), (2, 2, 2))
        first, second = json.loads(payload)
        self.assertEqual(first["programs"][0], {"title": "Match & info", "start": now - 1800, "end": now + 1800})
        self.assertEqual(first["format"], "hls")
        self.assertEqual(second["format"], "progressive")
        self.assertEqual(second["group"], "Sport")
        self.assertNotIn("guide_id", first)
        self.assertEqual(iptv.convert(self.m3u, guide, now + 3600)[2], 0)

    def test_xtream_urls_and_credentials(self):
        m3u, epg = iptv.xtream_urls("https://example.org/base/", "user+name", "pass&=?")
        self.assertEqual(urlsplit(m3u).path, "/base/get.php")
        self.assertEqual(parse_qs(urlsplit(m3u).query)["output"], ["m3u8"])
        self.assertEqual(parse_qs(urlsplit(epg).query), {"username": ["user+name"], "password": ["pass&=?"]})
        self.assertEqual(urlsplit(epg).path, "/base/xmltv.php")

    def test_quoted_comma_and_channel_limit(self):
        rows = [f'#EXTINF:-1 group-title="Sport, TV",Station {i}\nhttps://example.org/{i}.m3u8'
                for i in range(5001)]
        data, count, _, _ = iptv.convert("\n".join(rows).encode(), None, 0)
        self.assertEqual(count, 5000)
        self.assertEqual(json.loads(data)[0]["group"], "Sport, TV")

    def test_private_targets_and_xml_entities_rejected(self):
        for target in ("http://example.org", "https://127.0.0.1", "https://a.local", "https://x:y@example.org"):
            with self.assertRaises(ValueError):
                iptv.check_url(target)
        with self.assertRaises(ValueError):
            iptv.guide(b'<!DOCTYPE tv [<!ENTITY foo "test">]><tv/>', set(), 0)

    def test_bounded_gzip_and_stable_ids(self):
        with tempfile.TemporaryDirectory() as root:
            path = Path(root) / "guide.xml.gz"
            path.write_bytes(gzip.compress(b"x" * 128))
            self.assertEqual(len(iptv.read_source(str(path), 128)), 128)
            with self.assertRaises(ValueError):
                iptv.read_source(str(path), 64)
        first = iptv.playlist(self.m3u)[0][0]
        other = iptv.playlist(self.m3u.replace(b"private", b"new"))[0][0]
        self.assertEqual(first["id"], other["id"])


if __name__ == "__main__":
    unittest.main()
