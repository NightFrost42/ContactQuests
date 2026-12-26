"""Fetch the official Create jar for the interoperability tests. This mod does not depend on Create."""
import hashlib
import io
import json
from pathlib import Path
import urllib.parse
import urllib.request
import zipfile

ROOT = Path(__file__).resolve().parents[2]
CACHE = ROOT / "test-downloads"
PINNED = {
    "version": "6.0.8",
    "url": "https://cdn.modrinth.com/data/LNytGWDc/versions/8amzvn9x/create-1.20.1-6.0.8.jar",
    "sha512": "5b51f5d31437d9bfbf221b67459abd87260d284874e1e23b7ed1d522b23a48059a3b1d2c1c541428da35dc6be15561b4f3c7f36aac6df3a0e8db6a278f6b0316",
}


class Unavailable(Exception):
    """Create could not be obtained, so nothing was tested."""


def fetch(url):
    request = urllib.request.Request(url, headers={"User-Agent": "gradle-dependency-check"})
    with urllib.request.urlopen(request, timeout=120) as response:
        return response.read()


def newest():
    query = urllib.parse.urlencode({"game_versions": '["1.20.1"]', "loaders": '["forge"]'})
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


def unpack(jar):
    """Split Create into the mods it consists of and return their folder.

    The published jar and the mods inside it use the obfuscated names of Minecraft's methods. The tests run with
    readable names, so Gradle has to translate every one of these jars. MixinExtras does not use Minecraft and stays inside.
    """
    folder = CACHE / jar.stem
    folder.mkdir(parents=True, exist_ok=True)
    index = "META-INF/jarjar/metadata.json"
    with zipfile.ZipFile(jar) as source:
        nested = json.loads(source.read(index))["jars"] if index in source.namelist() else []
        kept = [entry for entry in nested if entry["identifier"]["artifact"].startswith("mixinextras")]
        moved = {entry["path"]: entry["identifier"]["artifact"] for entry in nested if entry not in kept}
        parts = {name: source.read(path) for path, name in moved.items()}
        main = io.BytesIO()
        with zipfile.ZipFile(main, "w", zipfile.ZIP_DEFLATED) as target:
            for item in source.infolist():
                if item.filename not in moved:
                    data = json.dumps({"jars": kept}).encode() if item.filename == index else source.read(item)
                    target.writestr(item, data)
    parts["create"] = main.getvalue()
    # The version is the content, because Gradle remembers translated jars by their version.
    wanted = {f"{name.lower()}-{hashlib.sha512(data).hexdigest()[:12]}.jar": data for name, data in parts.items()}
    for path in folder.iterdir():
        if path.name not in wanted:
            path.unlink()
    for name, data in wanted.items():
        (folder / name).write_bytes(data)
    return folder
