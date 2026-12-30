#!/usr/bin/env python3
"""Check Jovi release APK contents. Pass one or more signed beta02 files."""
import argparse
import hashlib
from pathlib import Path
from zipfile import ZipFile

ROOT = Path(__file__).resolve().parents[1]
INDEX = "assets/jovi-voice-v1.tsv"
WEIGHTS = "assets/qwen3/model.onnx"
VI = "assets/voice-vi-model.zip"
EN = "assets/wake-model.zip"
ALL = {"arm64-v8a", "armeabi-v7a", "x86", "x86_64"}
# Budgets are for the APK in decimal bytes. No extracted data or user models.
BUDGET = {
    "MiniArm64": 52_000_000, "MiniUniversal": 135_000_000,
    "LiteArm64": 208_000_000, "LiteUniversal": 290_000_000,
    "FullArm64": 735_000_000, "FullUniversal": 818_000_000,
}


def require(ok, reason):
    if not ok:
        raise ValueError(reason)


def file_digest(stream):
    digest = hashlib.sha256()
    for block in iter(lambda: stream.read(1024 * 1024), b""):
        digest.update(block)
    return digest.hexdigest()


def verify(path, variant=None):
    variant = variant or path.stem.split("-")[-1]
    require(variant in BUDGET, "Specify --variant for an APK without a variant suffix")
    mini = variant.startswith("Mini")
    full = variant.startswith("Full")
    require(path.stat().st_size <= BUDGET[variant], variant + " exceeds its size budget")
    with ZipFile(path) as apk:
        names = set(apk.namelist())
        require(len(names) == len(apk.namelist()), "Repeated archive member")
        abis = {n.split("/")[1] for n in names if n.startswith("lib/")}
        require(abis == ({"arm64-v8a"} if variant.endswith("Arm64") else ALL), "Wrong ABI set")
        for abi in abis:
            libs = {n.split("/")[-1] for n in names if n.startswith("lib/" + abi + "/")}
            require({"libjnidispatch.so", "libvosk.so", "libtranslate_jni.so"} <= libs, abi)
            if "64" in abi:
                require({"libonnxruntime.so", "libonnxruntime-genai.so", "libsherpa-onnx-jni.so"} <= libs, abi)
        require((WEIGHTS in names) == full, "Wrong Qwen3 weights")
        require({"assets/qwen3/tokenizer.json", "assets/vi-vad/silero_vad.onnx", INDEX} <= names,
                "Missing tokenizer, voice activity detector or trusted index")
        if full:
            with apk.open(WEIGHTS) as source:
                require(file_digest(source) == "35fe34321ea9b1eaa43dfa648dd199903d01d93f97dc2b24fe1d16079ebea957",
                        "Unexpected Qwen3 0.6B data")
        index = (ROOT / "app/src/main" / INDEX).read_text("utf-8").splitlines()
        require(apk.read(INDEX).decode("utf-8").splitlines() == index, "Voice index mismatch")
        for voice in (VI, EN):
            require((voice in names) == (not mini), "Wrong Vosk packaging")
        asr = {name for name in names if name.startswith("assets/vi-asr/")}
        expected = {"assets/" + row.split("\t")[1] for row in index if row.startswith("vi\tvi-asr/")}
        require(asr == (set() if mini else expected), "Wrong Vietnamese ASR files")
        require(apk.testzip() is None, "ZIP integrity check failed")
    print("PASS", variant, path.stat().st_size, "bytes")


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("files", type=Path, nargs="+")
    parser.add_argument("--variant", choices=sorted(BUDGET))
    args = parser.parse_args()
    for source in args.files:
        verify(source, args.variant)
