#!/usr/bin/env python3
"""Package the two pinned language packs for Mini. Run after :app:prepareJoviVoices."""
import argparse
import hashlib
from pathlib import Path
import zipfile

ROOT = Path(__file__).resolve().parents[1] / "app"
CACHE = ROOT / "build" / "generated" / "wake-model" / "assets"
ASR = ROOT / "build" / "vietnamese-speech" / "assets" / "vi-asr"
INDEX = ROOT / "src" / "main" / "assets" / "jovi-voice-v1.tsv"
LANGUAGES = {
    "vi": ("voice-vi-model.zip", "efe5c8494212110471a79befc48c79da679e5b1fc52a4ffb500222ff86d622e5"),
    "en": ("wake-model.zip", "30f26242c4eb449f948e42cb302dd7a686cb29a3423a8367f99ff41780942498"),
}


def sources(lang):
    name, checksum = LANGUAGES[lang]
    path = CACHE / name
    if hashlib.sha256(path.read_bytes()).hexdigest() != checksum:
        raise ValueError("Unexpected source " + name)
    with zipfile.ZipFile(path) as model:
        for item in sorted(model.namelist()):
            if not item.endswith("/"):
                yield item, model.read(item)
    if lang == "vi":
        for path in sorted(ASR.iterdir()):
            if path.is_file():
                yield "vi-asr/" + path.name, path.read_bytes()


def publish(output):
    expected = INDEX.read_text("utf-8").splitlines()
    output.mkdir(parents=True, exist_ok=True)
    for lang in LANGUAGES:
        dest = output / ("Jovi-Voice-" + lang + "-v1.zip")
        tmp = dest.with_suffix(".partial")
        lines = []
        try:
            with zipfile.ZipFile(tmp, "w") as pack:
                for name, data in sources(lang):
                    lines.append(f"{lang}\t{name}\t{len(data)}\t{hashlib.sha256(data).hexdigest()}")
                    entry = zipfile.ZipInfo(name, (2026, 1, 1, 0, 0, 0))
                    entry.create_system = 3
                    entry.external_attr = 0o100644 << 16
                    pack.writestr(entry, data, zipfile.ZIP_DEFLATED, compresslevel=9)
            if lines != [row for row in expected if row.startswith(lang + "\t")]:
                raise ValueError("Voice data differs from the app’s trusted manifest")
            with zipfile.ZipFile(tmp) as pack:
                if pack.testzip() is not None:
                    raise ValueError("Bad voice archive")
            tmp.replace(dest)
            print(dest.name, dest.stat().st_size, flush=True)
        finally:
            tmp.unlink(missing_ok=True)


if __name__ == "__main__":
    parser = argparse.ArgumentParser()
    parser.add_argument("destination", type=Path)
    publish(parser.parse_args().destination)
