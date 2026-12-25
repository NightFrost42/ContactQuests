"""Fetch the official Create jar for the interoperability tests. This mod does not depend on Create."""
import hashlib
import json
from pathlib import Path
import urllib.parse
import urllib.request

ROOT = Path(__file__).resolve().parents[2]
CACHE = ROOT / "test-downloads"
PINNED = {
    "version": "6.0.10",
    "url": "https://cdn.modrinth.com/data/LNytGWDc/versions/UjX6dr61/create-1.21.1-6.0.10.jar",
    "sha512": "11cc8fc049d2f67f6548c7abfada6b82a3adb5c7ca410a742de04bbca76e03862c518721b88d806f6e6d768a4d68531fdb903a85859b25d1484d550cc7bafd4b",
}


class Unavailable(Exception):
    """Create could not be obtained, so nothing was tested."""


def fetch(url):
    request = urllib.request.Request(url, headers={"User-Agent": "gradle-dependency-check"})
    with urllib.request.urlopen(request, timeout=120) as response:
        return response.read()


def newest():
    query = urllib.parse.urlencode({"game_versions": '["1.21.1"]', "loaders": '["neoforge"]'})
    versions = json.loads(fetch(f"https://api.modrinth.com/v2/project/LNytGWDc/version?{query}"))
    version = max((v for v in versions if v["version_type"] == "release"), key=lambda v: v["date_published"])
    file = next(f for f in version["files"] if f["primary"])
    return {"version": version["version_number"], "url": file["url"], "sha512": file["hashes"]["sha512"]}


def digest(path):
    return hashlib.sha512(path.read_bytes()).hexdigest()


def obtain(latest=False):
    """Return the verified jar and what it is. Downloads are kept in a folder that git ignores."""
    try:
        wanted = newest() if latest else PINNED
        path = CACHE / urllib.parse.unquote(wanted["url"].rsplit("/", 1)[1])
        if not path.is_file() or digest(path) != wanted["sha512"]:
            CACHE.mkdir(exist_ok=True)
            part = path.with_suffix(".part")
            part.write_bytes(fetch(wanted["url"]))
            if digest(part) != wanted["sha512"]:
                part.unlink()
                raise Unavailable(f"the download of Create {wanted['version']} does not match its published hash")
            part.replace(path)
        return path, wanted
    except (OSError, ValueError, StopIteration) as error:
        raise Unavailable(f"Create could not be downloaded ({error}). To run offline, put the jar into {CACHE}") from error
