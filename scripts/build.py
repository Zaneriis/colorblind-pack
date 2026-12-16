#!/usr/bin/env python3
from __future__ import annotations

import argparse
import hashlib
import json
import re
import sys
import zipfile
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
CONFIG_PATH = ROOT / "packs.json"
VERSION_PATH = ROOT / "VERSION"
FIXED_TIMESTAMP = (2020, 1, 1, 0, 0, 0)
SEMVER_RE = re.compile(r"^\d+\.\d+\.\d+(?:-[0-9A-Za-z.-]+)?$")


def read_version(value: str | None) -> str:
    version = value.strip() if value else VERSION_PATH.read_text(encoding="utf-8").strip()
    if not SEMVER_RE.match(version):
        raise SystemExit(f"Invalid version: {version!r} (expected semver like 1.0.0)")
    return version


def collect_entries(sources: list[Path]) -> dict[str, bytes]:
    entries: dict[str, bytes] = {}
    for source in sources:
        if not source.is_dir():
            raise SystemExit(f"Pack source directory not found: {source}")
        for path in sorted(source.rglob("*")):
            if not path.is_file():
                continue
            arcname = path.relative_to(source).as_posix()
            if arcname in {"pack.mcmeta", "pack.png"}:
                continue
            data = path.read_bytes()
            if arcname in entries and entries[arcname] != data:
                raise SystemExit(f"Conflicting file in merged pack: {arcname} ({path})")
            entries[arcname] = data
    return entries


def build_variant(release_id: str, variant: dict, packs: dict, version: str, out_dir: Path) -> Path:
    pack_keys = variant["packs"]
    sources = [ROOT / packs[key]["path"] for key in pack_keys]

    first_mcmeta = sources[0] / "pack.mcmeta"
    mcmeta = json.loads(first_mcmeta.read_text(encoding="utf-8"))
    if "description" in variant:
        mcmeta.setdefault("pack", {})["description"] = variant["description"]

    icon_path = ROOT / variant["icon"] if "icon" in variant else sources[0] / "pack.png"
    if not icon_path.is_file():
        raise SystemExit(f"Pack icon not found: {icon_path}")

    entries = collect_entries(sources)
    entries["pack.mcmeta"] = (json.dumps(mcmeta, indent=2, ensure_ascii=True) + "\n").encode("utf-8")
    entries["pack.png"] = icon_path.read_bytes()

    if not any(name.startswith("assets/") for name in entries):
        raise SystemExit(f"Release {release_id!r} contains no assets")

    filename = f"colorblind-{release_id}-v{version}.zip"
    output = out_dir / filename
    with zipfile.ZipFile(output, "w", compression=zipfile.ZIP_DEFLATED, compresslevel=9) as zf:
        for arcname in sorted(entries):
            info = zipfile.ZipInfo(arcname, date_time=FIXED_TIMESTAMP)
            info.compress_type = zipfile.ZIP_DEFLATED
            info.external_attr = 0o644 << 16
            zf.writestr(info, entries[arcname])
    return output


def main() -> int:
    parser = argparse.ArgumentParser(description="Build the colorblind resource packs.")
    parser.add_argument("--version", help="Version to embed in file names (defaults to VERSION file)")
    parser.add_argument("--out", default="dist", help="Output directory (default: dist)")
    args = parser.parse_args()

    version = read_version(args.version)
    config = json.loads(CONFIG_PATH.read_text(encoding="utf-8"))
    packs = config["packs"]
    out_dir = (ROOT / args.out).resolve()
    out_dir.mkdir(parents=True, exist_ok=True)

    built: list[Path] = []
    for release_id, variant in config["releases"].items():
        output = build_variant(release_id, variant, packs, version, out_dir)
        built.append(output)
        print(f"Built {output.relative_to(ROOT) if out_dir.is_relative_to(ROOT) else output}")

    sha256_lines = []
    sha1_lines = []
    for path in built:
        data = path.read_bytes()
        sha256_lines.append(f"{hashlib.sha256(data).hexdigest()}  {path.name}")
        sha1_lines.append(f"{hashlib.sha1(data).hexdigest()}  {path.name}")
    for algorithm, lines in (("SHA256SUMS.txt", sha256_lines), ("SHA1SUMS.txt", sha1_lines)):
        sums_path = out_dir / algorithm
        sums_path.write_text("\n".join(lines) + "\n", encoding="utf-8")
        print(f"Wrote {sums_path}")
    return 0


if __name__ == "__main__":
    sys.exit(main())
