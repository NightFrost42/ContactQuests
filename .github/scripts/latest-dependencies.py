"""Print the Gradle options that select the newest released dependencies for this branch.

Players update FTB Quests and Contact without waiting for this mod, so a weekly run uses them first."""
import json
from pathlib import Path
import re
import sys
import urllib.parse
import urllib.request

ROOT = Path(__file__).resolve().parents[2]
FTB = {"ftbquests": "ftb-quests", "ftblibrary": "ftb-library", "ftbteams": "ftb-teams"}


def read(url):
    request = urllib.request.Request(url, headers={"User-Agent": "gradle-dependency-check"})
    with urllib.request.urlopen(request, timeout=30) as response:
        return response.read().decode("utf-8")


def number(version):
    return tuple(int(part) for part in re.findall(r"\d+", version))


def properties(path):
    lines = (line.strip() for line in path.read_text(encoding="utf-8").splitlines())
    return dict((part.strip() for part in line.split("=", 1)) for line in lines if "=" in line and not line.startswith("#"))


def newest(versions, accepted):
    """The newest release inside a range such as [2101.1.38,2101.2)."""
    low, high = re.fullmatch(r"\[([\d.]+),([\d.]+)\)", accepted).groups()
    releases = [version for version in versions if re.fullmatch(r"[\d.]+", version) and number(low) <= number(version) < number(high)]
    return max(releases, key=number)


def main():
    project = properties(ROOT / "gradle.properties")
    minecraft = project["minecraft_version"]
    loader = "neoforge" if "neo_version" in project else "forge"
    options = {}
    for name, artifact in FTB.items():
        listing = read(f"https://maven.ftb.dev/releases/dev/ftb/mods/{artifact}-{loader}/maven-metadata.xml")
        options[f"{name}_version"] = newest(re.findall(r"<version>([^<]+)</version>", listing), project[f"{name}_version_range"])
        print(f"{artifact}: {project[f'{name}_version']} -> {options[f'{name}_version']}", file=sys.stderr)
    query = urllib.parse.urlencode({"game_versions": json.dumps([minecraft]), "loaders": json.dumps([loader])})
    releases = [version for version in json.loads(read(f"https://api.modrinth.com/v2/project/contact-loverekindled/version?{query}"))
                if version["version_type"] == "release"]
    contact = max(releases, key=lambda version: version["date_published"])
    options["contact_dependency"] = f"maven.modrinth:contact-loverekindled:{contact['id']}"
    print(f"contact: {contact['version_number']}", file=sys.stderr)
    print(" ".join(f"-P{name}={value}" for name, value in options.items()))


if __name__ == "__main__":
    main()
