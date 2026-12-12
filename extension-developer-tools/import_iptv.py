"""Convert an authorized M3U / Xtream export and XMLTV guide to a private TV library."""
import argparse
import datetime as dt
import getpass
import gzip
import hashlib
import http.client
import io
import ipaddress
import json
import os
from pathlib import Path
import re
import shutil
import socket
import ssl
import subprocess
import sys
import time
import unicodedata
from urllib.parse import urlencode, urlsplit
from xml.parsers import expat


def clean(text, limit):
    text = " ".join("".join(" " if unicodedata.category(c) in ("Cc", "Cf") else c for c in text).split())
    return text.encode("utf-16-le")[:limit * 2].decode("utf-16-le", errors="ignore").strip()


def check_url(url):
    parsed = urlsplit(url)
    if (len(url) > 2048 or not url.startswith("https://") or parsed.port not in (None, 443)
            or not parsed.hostname or "." not in parsed.hostname or parsed.username is not None
            or not parsed.hostname[-1].isalpha() or parsed.fragment or "\\" in url
            or parsed.hostname.rsplit(".", 1)[1] in {"localhost", "local", "internal", "test", "invalid", "onion"}
            or any(c.isspace() or ord(c) < 32 for c in url)):
        raise ValueError("Unsupported URL")
    return parsed


def xtream_urls(server, user, password):
    base = check_url(server)
    if base.query or not user or not password:
        raise ValueError("Missing server or credentials")
    query = urlencode({"username": user, "password": password})
    root = server.rstrip("/")
    return (root + "/get.php?" + query + "&type=m3u_plus&output=m3u8", root + "/xmltv.php?" + query)


def read_source(source, limit):
    if source.startswith("https://"):
        parsed = check_url(source)
        addresses = socket.getaddrinfo(parsed.hostname, 443, type=socket.SOCK_STREAM)
        if not addresses or any(not ipaddress.ip_address(a[4][0]).is_global for a in addresses):
            raise ValueError("Public host required")
        # Connect to the checked address while keeping the original TLS server name.
        conn = http.client.HTTPSConnection(parsed.hostname, timeout=25)
        with socket.create_connection((addresses[0][4][0], 443), timeout=25) as raw:
            conn.sock = ssl.create_default_context().wrap_socket(raw, server_hostname=parsed.hostname)
            try:
                conn.request("GET", (parsed.path or "/") + ("?" + parsed.query if parsed.query else ""))
                with conn.getresponse() as response:
                    if response.status != 200:
                        raise ValueError("Download failed")
                    data = response.read(limit + 1)
            finally:
                conn.close()
    else:
        with Path(source).open("rb") as stream:
            data = stream.read(limit + 1)
    if len(data) > limit:
        raise ValueError("Input too large")
    if data.startswith(b"\x1f\x8b"):
        with gzip.GzipFile(fileobj=io.BytesIO(data)) as stream:
            data = stream.read(limit + 1)
        if len(data) > limit:
            raise ValueError("Input too large")
    return data


def playlist(data):
    rows, seen, skipped = [], set(), 0
    meta = None
    for line in data.decode("utf-8-sig").splitlines():
        line = line.strip()
        if line.startswith("#EXTINF:"):
            match = re.match(r'^#EXTINF:((?:[^",]|"[^"]*")*),(.*)$', line)
            if not match:
                meta = None
                skipped += 1
                continue
            attrs, title = match.groups()
            tags = {k.lower(): v for k, v in re.findall(r'([\w-]+)="([^"]*)"', attrs)}
            meta = [tags.get("tvg-id", ""), clean(title or tags.get("tvg-name", ""), 64),
                    clean(tags.get("group-title", ""), 48) or "Other"]
        elif line.startswith("#EXTGRP:") and meta:
            meta[2] = clean(line[8:], 48) or "Other"
        elif line and not line.startswith("#") and meta:
            guide_id, title, group = meta
            meta = None
            try:
                url = check_url(line)
            except ValueError:
                skipped += 1
                continue
            if not title or line in seen:
                skipped += 1
                continue
            seen.add(line)
            identity = "\n".join((url.hostname, guide_id, group, title))
            key = "c" + hashlib.sha256(identity.encode()).hexdigest()[:20]
            if key in seen:
                skipped += 1
                continue
            seen.add(key)
            rows.append(dict(id=key, title=title, group=group, url=line, guide_id=guide_id,
                             format="hls" if url.path.lower().endswith(".m3u8") else "progressive"))
            if len(rows) == 5000:
                break
    if not rows:
        raise ValueError("No compatible channels")
    return rows, skipped


def timestamp(value):
    stamp = value.strip().replace(" ", "")
    if re.fullmatch(r"\d{14}", stamp):
        stamp += "+0000"
    return int(dt.datetime.strptime(stamp, "%Y%m%d%H%M%S%z").timestamp())


def guide(data, wanted, now):
    result = {}
    parser = expat.ParserCreate()
    current, text, depth, title_depth = None, [], 0, 0

    def reject(*args):
        raise ValueError("Unsupported XML declaration")

    def start(name, attrs):
        nonlocal current, text, depth, title_depth
        depth += 1
        if depth > 32:
            reject()
        if name == "programme" and attrs.get("channel") in wanted:
            current, text = attrs, []
        if current and name == "title" and not text:
            title_depth = depth

    def characters(value):
        if title_depth and len(text) < 128:
            text.append(value[:200])

    def end(name):
        nonlocal current, depth, title_depth
        if depth == title_depth:
            title_depth = 0
        depth -= 1
        if name != "programme" or not current:
            return
        attrs, current = current, None
        try:
            begin, finish = timestamp(attrs["start"]), timestamp(attrs["stop"])
        except (KeyError, ValueError, OverflowError):
            return
        title = clean("".join(text), 100)
        if title and 0 <= begin < finish <= 4102444800 and finish > now and begin < now + 86400:
            entries = result.setdefault(attrs["channel"], [])
            entries.append(dict(title=title, start=begin, end=finish))
            entries.sort(key=lambda entry: entry["start"])
            del entries[24:]

    parser.StartElementHandler = start
    parser.EndElementHandler = end
    parser.CharacterDataHandler = characters
    parser.StartDoctypeDeclHandler = parser.EntityDeclHandler = parser.ExternalEntityRefHandler = reject
    parser.Parse(data, True)
    return result


def convert(m3u, xml, now):
    rows, skipped = playlist(m3u)
    schedule = guide(xml, {r["guide_id"] for r in rows if r["guide_id"]}, now) if xml else {}
    for row in rows:
        row["programs"] = schedule.get(row.pop("guide_id"), [])
    origins = {urlsplit(row["url"]).hostname for row in rows}
    if len(origins) > 12:
        raise ValueError("Too many media origins")
    payload = json.dumps(rows, ensure_ascii=False, separators=(",", ":")).encode()
    if len(payload) > 8 * 1024 * 1024:
        raise ValueError("Library exceeds 8 MiB")
    return payload, len(rows), sum(bool(row["programs"]) for row in rows), skipped


def stage(serial, port, payload):
    adb = shutil.which("adb") or str(Path(os.environ["ANDROID_HOME"]) / "platform-tools" /
                                    ("adb.exe" if os.name == "nt" else "adb"))
    args = [adb, "-P", str(port), "-s", serial, "shell", "-T", "run-as", "com.nuviodebug.com"]
    subprocess.run(args + ["mkdir", "-p", "cache"], check=True)
    subprocess.run(args + ["tee", "cache/media-library.json"], input=payload,
                   stdout=subprocess.DEVNULL, check=True)


def main():
    cli = argparse.ArgumentParser(description=__doc__)
    sources = cli.add_mutually_exclusive_group(required=True)
    sources.add_argument("--m3u", help="UTF-8 file path or HTTPS URL, use - for a hidden URL prompt")
    sources.add_argument("--xtream", action="store_true", help="Prompt for server and credentials")
    cli.add_argument("--xmltv", help="XMLTV or .gz path, HTTPS URL or - for a hidden URL prompt")
    cli.add_argument("--no-guide", action="store_true")
    cli.add_argument("--serial", help="ADB target. Without this option only validate locally")
    cli.add_argument("--port", type=int, default=5037)
    args = cli.parse_args()
    source, xml = args.m3u, args.xmltv
    if args.xtream:
        source, default_xml = xtream_urls(input("HTTPS server: ").strip(),
                                          getpass.getpass("Username: "), getpass.getpass("Password: "))
        xml = xml or default_xml
    if source == "-":
        source = getpass.getpass("Playlist URL: ")
    if xml == "-":
        xml = getpass.getpass("Guide URL: ")
    m3u = read_source(source, 32 * 1024 * 1024)
    data = read_source(xml, 64 * 1024 * 1024) if xml and not args.no_guide else None
    payload, count, matched, skipped = convert(m3u, data, int(time.time()))
    print(f"{count} channels, {matched} with guide, {skipped} skipped. Limit 5000 channels.")
    if args.serial:
        stage(args.serial, args.port, payload)
        print("Select Extensions > Live TV > Import media library on the TV. Review before replacing.")


if __name__ == "__main__":
    try:
        main()
    except (ValueError, OSError, KeyError, http.client.HTTPException, expat.ExpatError, subprocess.SubprocessError):
        sys.exit("Import failed. Check the file, HTTPS provider, XMLTV dates, size limits and ADB target. "
                 "Try --no-guide if the provider has no compatible guide.")
