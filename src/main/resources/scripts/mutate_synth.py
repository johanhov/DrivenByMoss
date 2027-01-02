#!/usr/bin/env python3
"""Deep synth preset mutator (Step 1: u-he Zebra 3 CLAP .bwpreset).

Reads the currently loaded Zebra 3 preset from Bitwig's User Library (or u-he's
.h2p directories), safely mutates continuous musical parameters inside active
#cm= sections using Johan's Zebra 3 taste-profile guardrails while preserving
the binary section byte-for-byte, writes a fresh .bwpreset with a new UUID into
<presets-dir>/Zebra3/_Mutated/, prunes old temp mutations (> 8), and prints a
single-line JSON result to stdout.
"""

from __future__ import annotations

import argparse
import io
import json
import math
import os
import random
import re
import struct
import sys
import unicodedata
import uuid
import xml.etree.ElementTree as ET
import zipfile

BIN_MARKER = b"// Section for ugly compressed binary Data"
MUTATED_SUFFIX_RE = re.compile(r"(?i)_mut(\d+)$")
KEEP_MAX_MUTATED = 8

TEMPLATE_MARKER_UUID = b"42e5a890-ec7b-4893-8ad5-6341127495bc"
TEMPLATE_MARKER_NAME = b"\x00\x00\x00\x08Nylonics"

JUCE_ALPH = ".ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789+"
JUCE_IDX = {c: i for i, c in enumerate(JUCE_ALPH)}

LOCAL_ZEBRA3_ROOT = "/Library/Audio/Presets/u-he/Zebra3"
USER_ZEBRA3_ROOT = os.path.expanduser("~/Library/Audio/Presets/u-he/Zebra3")
LOCAL_ZEBRALETTE3_ROOT = "/Library/Audio/Presets/u-he/Zebralette3"
USER_ZEBRALETTE3_ROOT = os.path.expanduser("~/Library/Audio/Presets/u-he/Zebralette3")
LOCAL_ZEBRAHZ_ROOT = "/Library/Audio/Presets/u-he/ZebraHZ"
USER_ZEBRAHZ_ROOT = os.path.expanduser("~/Library/Audio/Presets/u-he/ZebraHZ")
LOCAL_ZEBRA2_ROOT = "/Library/Audio/Presets/u-he/Zebra2"
USER_ZEBRA2_ROOT = os.path.expanduser("~/Library/Audio/Presets/u-he/Zebra2")
LOCAL_DIVA_ROOT = "/Library/Audio/Presets/u-he/Diva"
USER_DIVA_ROOT = os.path.expanduser("~/Library/Audio/Presets/u-he/Diva")
LOCAL_HIVE_ROOT = "/Library/Audio/Presets/u-he/Hive"
USER_HIVE_ROOT = os.path.expanduser("~/Library/Audio/Presets/u-he/Hive")
LOCAL_REPRO1_ROOT = "/Library/Audio/Presets/u-he/Repro-1"
USER_REPRO1_ROOT = os.path.expanduser("~/Library/Audio/Presets/u-he/Repro-1")
LOCAL_REPRO5_ROOT = "/Library/Audio/Presets/u-he/Repro-5"
USER_REPRO5_ROOT = os.path.expanduser("~/Library/Audio/Presets/u-he/Repro-5")

AMOUNT_CONFIG = {
    "subtle": (0.35, 0.10),
    "medium": (0.58, 0.22),
    "wild":   (0.92, 0.48),
}

# Strictly never touch these parameter names (case-insensitive substring match)
FORBIDDEN_SUBSTRINGS = (
    "tune", "fine", "oct", "vol", "gain", "out", "master", "pan",
    "mode", "type", "model", "routing", "voices", "bypass", "sync",
    "index", "source", "target", "trig", "gate", "keyscale",
    "transpose", "semi", "coarse", "cents", "mono", "legato",
)
FORBIDDEN_EXACT = {"on", "off", "enable", "active", "mute", "solo", "inv", "invert"}


def fail(msg: str) -> None:
    print(json.dumps({"ok": False, "error": msg}))
    sys.exit(0)


def sanitize_filename(name: str) -> str:
    return re.sub(r'[<>:"/\\|?*]', "-", name).strip()


def juce_b64_decode(s: str) -> bytes:
    """Decode JUCE-style base64 payload prefixed with '<byte_size>.'."""
    dot = s.index(".")
    size = int(s[:dot])
    b64 = s[dot + 1:].strip()
    out = bytearray()
    i, n = 0, len(b64)
    while i < n and len(out) < size:
        v0 = JUCE_IDX[b64[i]] if i < n else 0
        v1 = JUCE_IDX[b64[i + 1]] if i + 1 < n else 0
        v2 = JUCE_IDX[b64[i + 2]] if i + 2 < n else 0
        v3 = JUCE_IDX[b64[i + 3]] if i + 3 < n else 0
        i += 4
        bits = v0 | (v1 << 6) | (v2 << 12) | (v3 << 18)
        out.append(bits & 0xFF)
        if len(out) < size:
            out.append((bits >> 8) & 0xFF)
        if len(out) < size:
            out.append((bits >> 16) & 0xFF)
    return bytes(out)


def juce_b64_encode(data: bytes) -> str:
    """Encode bytes into exact JUCE MemoryBlock::toBase64Encoding() format."""
    size = len(data)
    out = []
    i = 0
    while i < size:
        b0 = data[i]
        has_b1 = i + 1 < size
        has_b2 = i + 2 < size
        b1 = data[i + 1] if has_b1 else 0
        b2 = data[i + 2] if has_b2 else 0
        bits = b0 | (b1 << 8) | (b2 << 16)
        out.append(JUCE_ALPH[bits & 0x3F])
        out.append(JUCE_ALPH[(bits >> 6) & 0x3F])
        if has_b1:
            out.append(JUCE_ALPH[(bits >> 12) & 0x3F])
        if has_b2:
            out.append(JUCE_ALPH[(bits >> 18) & 0x3F])
        i += 3
    return f"{size}." + "".join(out)


def encode_btwg_string(val: str) -> bytes:
    s = unicodedata.normalize("NFC", val)
    if s.isascii():
        b = s.encode("ascii")
        return struct.pack(">I", len(b)) + b
    b = s.encode("utf-16-be")
    return struct.pack(">I", 0x80000000 | (len(b) // 2)) + b


def replace_meta_string(meta: bytes, key: str, new_val: str) -> bytes:
    key_b = key.encode("utf-8")
    pattern = struct.pack(">I", len(key_b)) + key_b + b"\x08"
    idx = meta.find(pattern)
    if idx == -1:
        return meta
    val_len_pos = idx + len(pattern)
    raw_len = struct.unpack(">I", meta[val_len_pos:val_len_pos + 4])[0]
    old_byte_len = (raw_len & 0x7FFFFFFF) * 2 if (raw_len & 0x80000000) else raw_len
    return (
        meta[:val_len_pos]
        + encode_btwg_string(new_val)
        + meta[val_len_pos + 4 + old_byte_len:]
    )


def read_meta_string(meta: bytes, key: str) -> str:
    key_b = key.encode("utf-8")
    pattern = struct.pack(">I", len(key_b)) + key_b + b"\x08"
    idx = meta.find(pattern)
    if idx == -1:
        return ""
    val_len_pos = idx + len(pattern)
    raw_len = struct.unpack(">I", meta[val_len_pos:val_len_pos + 4])[0]
    if raw_len & 0x80000000:
        byte_len = (raw_len & 0x7FFFFFFF) * 2
        return meta[val_len_pos + 4:val_len_pos + 4 + byte_len].decode("utf-16-be", errors="replace")
    return meta[val_len_pos + 4:val_len_pos + 4 + raw_len].decode("ascii", errors="replace")


def parse_h2p_meta(h2p_text: str):
    categories, features, character = [], [], []
    m = re.search(r"/\*@Meta(.*?)\*/", h2p_text, re.DOTALL)
    if not m:
        return categories, features, character
    block = m.group(1)

    def extract_field(field):
        fm = re.search(rf"{field}:\s*\n?'([^']*)'", block)
        return fm.group(1) if fm else ""

    for raw, target in [
        (extract_field("Categories"), categories),
        (extract_field("Features"), features),
        (extract_field("Character"), character),
    ]:
        for part in raw.split(","):
            for sub in part.split(":"):
                sub = sub.strip()
                if sub:
                    target.append(sub)
    return categories, features, character


def find_bwpreset(roots: list[str], target_stem: str) -> str | None:
    target_lower = target_stem.lower()
    for root in roots:
        if not os.path.isdir(root):
            continue
        for dirpath, _dirnames, filenames in os.walk(root):
            for fn in filenames:
                if fn.lower().endswith(".bwpreset") and fn[:-9].lower() == target_lower:
                    return os.path.join(dirpath, fn)
    return None


def find_h2p_file(roots: list[str], target_stem: str) -> str | None:
    target_lower = target_stem.lower()
    for root in roots:
        if not os.path.isdir(root):
            continue
        for dirpath, _dirnames, filenames in os.walk(root):
            for fn in filenames:
                if fn.lower().endswith(".h2p") and fn[:-4].lower() == target_lower:
                    return os.path.join(dirpath, fn)
    return None


def extract_h2p_from_bwpreset(bw_path: str) -> tuple[bytes, bytes, str, bytes | None] | None:
    """Return (raw_h2p_bytes, bw_header_bytes, orig_tags, state_uuid_bytes)."""
    with open(bw_path, "rb") as f:
        data = f.read()
    zip_idx = data.find(b"PK\x03\x04")
    if zip_idx == -1:
        return None
    bw_header = data[:zip_idx]
    body_offset = int(bw_header[16:24].decode("ascii"), 16)
    orig_tags = read_meta_string(bw_header[:body_offset], "tags")

    try:
        with zipfile.ZipFile(io.BytesIO(data[zip_idx:])) as zf:
            state_entries = [n for n in zf.namelist() if n.endswith(".clap-preset")]
            if not state_entries:
                return None
            state_uuid = os.path.basename(state_entries[0]).split(".", 1)[0].encode("ascii")
            payload = zf.read(state_entries[0])
    except zipfile.BadZipFile:
        return None

    am_idx = payload.find(b"#AM=Zebra3")
    if am_idx == -1:
        return None
    meta_idx = payload.find(b"/*@Meta")
    start = meta_idx if (meta_idx != -1 and meta_idx < am_idx) else am_idx
    h2p_raw = payload[start:].rstrip(b"\x00")
    return h2p_raw, bw_header, orig_tags, state_uuid


def extract_uuid_and_name_from_header(body_part: bytes) -> tuple[bytes | None, bytes | None]:
    m_uuid = re.search(rb"[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}", body_part)
    found_uuid = m_uuid.group(0) if m_uuid else None
    return found_uuid, None


def param_rule(module: str, key: str, orig_val: float, amount: str = "medium", synth: str = "") -> tuple[float, float, float | None] | None:
    """Return (min_val, max_val, warm_pull_target_or_None) for safe continuous params."""
    kl = key.lower()
    ml = module.lower()
    is_wild = amount == "wild"

    if kl in FORBIDDEN_EXACT or any(sub in kl for sub in FORBIDDEN_SUBSTRINGS):
        return None

    # Filters
    if ml.startswith(("filter", "vcf", "d-vcf", "d-hpf", "hpf", "xmf")):
        if kl.endswith("no") or kl in ("moddw", "vmod", "gmod", "envpol"):
            return None
        if kl in ("cut", "cutoff", "freq"):
            if synth == "diva" and kl == "freq":
                return (30.0, 140.0, None) if is_wild else (40.0, 118.0, 68.0)
            if synth == "hive" and kl == "cutoff":
                return (30.0, 140.0, None) if is_wild else (40.0, 118.0, 68.0)
            if ml.startswith(("d-vcf", "d-hpf", "xmf")) or (ml.startswith("vcf") and orig_val > 75.0):
                return (18.0, 140.0, None) if is_wild else (35.0, 115.0, 62.0)
            return (18.0, 95.0, None) if is_wild else (35.0, 68.0, 52.0)
        if synth == "hive" and kl == "damp":
            return (10.0, 85.0, None)
        if kl in ("res", "reso", "resonance"):
            return (0.0, 32.0, None) if is_wild else (0.0, 10.0, None)
        if kl in ("drv", "drive", "oload", "fback", "shpmix"):
            return (0.0, 38.0, None) if is_wild else (0.0, 14.0, None)
        if kl == "bias":
            return (-80.0, 80.0, None) if is_wild else (-40.0, 40.0, None)
        if kl in ("fm1", "fm2", "foff", "fmdpt", "fm2dpt", "resdpt", "fbdpt", "ffmdpt") or any(t in kl for t in ("env", "keyf", "mod", "fmod", "amt")):
            span = 45.0 if is_wild else 18.0
            lo = 0.0 if synth in ("repro1", "repro5") else -100.0
            return (max(lo, orig_val - span), min(100.0, orig_val + span), None)
        return None

    # Physical modeling: Modal (keep harmonic/warm controls only)
    if ml.startswith("modal"):
        modal_rules = (
            {
                "blend": (0.0, 100.0, None),
                "positn": (0.0, 100.0, None),
                "decay": (15.0, 98.0, None),
                "absorpt": (0.0, 95.0, None),
                "purify": (0.0, 95.0, None),
            }
            if is_wild
            else {
                "blend": (0.0, 65.0, None),
                "positn": (0.0, 100.0, None),
                "decay": (30.0, 90.0, None),
                "absorpt": (0.0, 75.0, None),
                "purify": (0.0, 70.0, None),
            }
        )
        return modal_rules.get(kl)

    # Physical modeling: Exciter (exclude metallic/noisy jitter & bounce)
    if ml.startswith("excitr"):
        exc_rules = {
            "imdist": (5.0, 70.0, None),
            "env": (30.0, 100.0, None),
            "stiff": (10.0, 80.0, None),
            "nsamp": (0.0, 30.0, None),
        }
        return exc_rules.get(kl)

    # Comb (keep warm, musical controls only)
    if ml.startswith("comb"):
        if kl == "fb" and orig_val < 0.0:
            return (-92.0, -10.0, None) if is_wild else (-82.0, -25.0, None)
        comb_rules = (
            {
                "damp": (10.0, 95.0, None),
                "tone": (10.0, 95.0, None),
                "tne": (10.0, 95.0, None),
                "fb": (10.0, 92.0, None),
                "diffuse": (0.0, 90.0, None),
            }
            if is_wild
            else {
                "damp": (25.0, 90.0, None),
                "tone": (20.0, 85.0, None),
                "tne": (20.0, 85.0, None),
                "fb": (25.0, 82.0, None),
                "diffuse": (0.0, 55.0, None),
            }
        )
        return comb_rules.get(kl)

    # Oscillators / FMO
    if ml.startswith("osc") or ml.startswith("fmo"):
        if kl in ("wave", "wave1", "wave2", "wave3", "subwave"):
            return None
        if kl == "wnum":
            return (1.0, 16.0, None)
        if kl in ("sfx1", "sfx2"):
            span = 65.0 if is_wild else 30.0
            return (max(-100.0, orig_val - span), min(100.0, orig_val + span), None)
        if kl in ("shape1", "shape2", "shape3"):
            return (1.0, 9.0, None)
        if kl == "pw":
            return (5.0, 90.0, None)
        if kl in ("pwmdpt", "sh1dpt"):
            return (-50.0, 50.0, None)
        if kl == "oscmix":
            return (0.0, 100.0, None)
        if ml.startswith("osc") and synth == "diva" and kl == "fm":
            return (0.0, 85.0, None) if is_wild else (0.0, 45.0, None)
        if kl == "drift":
            return (0.0, 85.0, None) if is_wild else (0.0, 45.0, None)
        if kl == "noise":
            return (0.0, 70.0, None) if is_wild else (0.0, 35.0, None)
        if kl in ("dgtlsp2", "dgtlsp3", "dgtlsp4"):
            return (0.0, 100.0, None)
        if ml.startswith("fmo") and kl == "fm":
            return (0.0, 100.0, None) if is_wild else (0.0, 65.0, None)
        if "fx" in ml:
            if kl == "value" or kl == "center":
                return (0.0, 100.0, None)
            if kl == "depth":
                return (-60.0, 60.0, None) if is_wild else (-35.0, 35.0, None)
        if kl == "pos":
            return (0.0, 100.0, None)
        if "width" in kl:
            return (20.0, 100.0, None) if is_wild else (50.0, 90.0, None)
        if kl in ("wtapos", "wt2dp"):
            return (0.0, 100.0, None)
        if kl == "vibrato":
            return (0.0, 40.0, None) if is_wild else (0.0, 20.0, None)
        if "detune" in kl or kl == "dtun":
            span = 18.0 if is_wild else 8.0
            lo = 0.0 if synth == "hive" else -100.0
            return (max(lo, orig_val - span), min(100.0, orig_val + span), None)
        if any(t in kl for t in (
            "morph", "wave", "warp", "symm", "bright", "damp", "tone", "tilt", "spread",
        )):
            if orig_val < 0.0:
                return (-100.0, 100.0, None)
            return (0.0, 100.0, None)
        return None

    # Envelopes
    if ml.startswith(("env", "ampenv", "modenv", "aenv", "fenv")):
        if kl in ("attack", "atk"):
            if is_wild:
                return (0.0, 95.0, None)
            return (2.0, 85.0, None) if orig_val >= 2.0 else (0.0, 40.0, None)
        if kl in ("decay", "dec"):
            return (10.0, 100.0, None) if is_wild else (25.0, 95.0, None)
        if kl in ("sustain", "sus"):
            return (0.0, 100.0, None) if is_wild else (0.0, 85.0, None)
        if kl in ("release", "rel"):
            return (15.0, 98.0, None) if is_wild else (35.0, 92.0, None)
        return None

    # Modulation
    if ml.startswith(("lfo", "vlfo", "mseg", "mod")):
        if ml.startswith("modfx"):
            if kl in ("drywet", "mix"):
                return (0.0, 65.0, None) if is_wild else (12.0, 40.0, None)
            if kl in ("depth", "dpth"):
                return (5.0, 95.0, None) if is_wild else (10.0, 65.0, None)
            if kl in ("rate", "speed", "sped"):
                return (5.0, 85.0, None) if is_wild else (5.0, 55.0, None)
            if kl == "cent":
                return (15.0, 85.0, None)
            return None
        if synth in ("diva", "hive") and ml.startswith(("lfo", "vlfo")) and kl == "rate":
            return (-5.0, 5.0, None)
        if synth in ("repro1", "repro5") and ml == "lfo" and kl == "freq":
            return (0.0, 100.0, None)
        if synth in ("repro1", "repro5") and ml == "mod" and kl in ("envamt", "lfoamt", "oscbamt"):
            span = 55.0 if is_wild else 25.0
            return (max(0.0, orig_val - span), min(100.0, orig_val + span), None)
        if kl in ("rate", "depth", "amp", "delay", "smooth", "fade", "dmd1", "dly"):
            return (0.0, 100.0, None)
        return None

    # Repro VMod / VDetune / MIX
    if ml == "vmod":
        if kl in ("envamt", "oscbamt"):
            span = 55.0 if is_wild else 25.0
            return (max(0.0, orig_val - span), min(100.0, orig_val + span), None)
        return None

    if ml == "vdetune":
        if kl == "amount":
            return (0.0, 65.0, None) if is_wild else (0.0, 35.0, None)
        return None

    if ml == "mix" and synth in ("repro1", "repro5"):
        if kl in ("osca", "oscb") and orig_val > 0.0:
            span = 50.0 if is_wild else 25.0
            return (max(0.0, orig_val - span), min(100.0, orig_val + span), None)
        if kl == "noise":
            return (0.0, 70.0, None) if is_wild else (0.0, 35.0, None)
        return None

    # Repro Effects
    if ml == "drench":
        if kl == "decay":
            return (10.0, 95.0, None) if is_wild else (20.0, 85.0, None)
        if kl == "mix":
            return (5.0, 75.0, None) if is_wild else (10.0, 45.0, None)
        if kl == "tone":
            return (-70.0, 70.0, None) if is_wild else (-35.0, 35.0, None)
        return None

    if ml == "lyrebrd":
        if kl == "mix":
            return (0.0, 75.0, None) if is_wild else (10.0, 45.0, None)
        if kl == "regen":
            return (5.0, 85.0, None) if is_wild else (15.0, 60.0, None)
        return None

    if ml == "jaws":
        if kl == "folds":
            return (0.0, 70.0, None) if is_wild else (0.0, 35.0, None)
        if kl == "bias":
            return (-70.0, 70.0, None) if is_wild else (-30.0, 30.0, None)
        return None

    if ml == "resq":
        if kl in ("bassg", "midg", "highg"):
            return (-12.0, 12.0, None) if is_wild else (-6.0, 6.0, None)
        if kl in ("bassf", "midf", "highf"):
            return (15.0, 85.0, None)
        return None

    if ml == "sonicon":
        if kl == "trans":
            return (-10.0, 10.0, None) if is_wild else (-5.0, 5.0, None)
        if kl == "width":
            return (25.0, 100.0, None)
        return None

    if ml == "velvet":
        if kl == "hbump":
            return (0.0, 100.0, None) if is_wild else (0.0, 70.0, None)
        if kl == "wowfltr":
            return (0.0, 65.0, None) if is_wild else (0.0, 30.0, None)
        if kl == "cm_mix":
            return (0.0, 100.0, None) if is_wild else (0.0, 60.0, None)
        return None

    # Diva / Hive Effects
    if ml.startswith(("chrs", "chorus")):
        if kl == "depth":
            return (5.0, 95.0, None) if is_wild else (10.0, 65.0, None)
        if kl == "rate":
            return (5.0, 85.0, None) if is_wild else (5.0, 55.0, None)
        if kl == "wet":
            return (0.0, 80.0, None) if is_wild else (10.0, 55.0, None)
        return None

    if ml.startswith("phase"):
        if kl == "rate":
            return (5.0, 85.0, None) if is_wild else (5.0, 60.0, None)
        if kl == "fb":
            return (0.0, 85.0, None) if is_wild else (0.0, 55.0, None)
        if kl == "wet":
            return (0.0, 80.0, None) if is_wild else (10.0, 55.0, None)
        if kl == "center":
            return (20.0, 80.0, None)
        if kl == "stereo":
            return (-50.0, 50.0, None)
        return None

    if ml.startswith("plate"):
        if kl == "damp":
            return (20.0, 85.0, None)
        if kl == "decay":
            return (10.0, 90.0, None) if is_wild else (15.0, 75.0, None)
        if kl == "diff":
            return (25.0, 95.0, None)
        if kl == "size":
            return (20.0, 180.0, None)
        if kl == "wet":
            return (5.0, 65.0, None) if is_wild else (8.0, 42.0, None)
        return None

    if ml.startswith("rtary"):
        if kl == "drive":
            return (0.0, 80.0, None) if is_wild else (0.0, 40.0, None)
        if kl == "fast":
            return (15.0, 85.0, None)
        if kl == "slow":
            return (5.0, 40.0, None)
        if kl == "mix":
            return (10.0, 90.0, None) if is_wild else (15.0, 65.0, None)
        return None

    # Effects
    if ml.startswith(("rev", "nurev")):
        if kl in ("decay", "fb"):
            return (25.0, 95.0, None) if is_wild else (50.0, 85.0, None)
        if kl in ("drywet", "wet", "mix"):
            return (10.0, 65.0, None) if is_wild else (20.0, 42.0, None)
        if kl == "diffusn":
            return (30.0, 90.0, None)
        if kl in ("damping", "damp"):
            return (25.0, 85.0, None)
        if kl == "size":
            return (20.0, 180.0, None) if (ml.startswith("nurev") or synth == "hive") else (25.0, 85.0, None)
        if kl == "width":
            return (20.0, 100.0, None)
        if kl == "tone":
            return (-60.0, 60.0, None) if is_wild else (-25.0, 25.0, None)
        return None

    if ml.startswith("delay"):
        if kl in ("drywet", "mix"):
            return (0.0, 52.0, None) if is_wild else (10.0, 34.0, None)
        if "feedback" in kl or kl in ("fb", "feedb", "feedbck"):
            return (10.0, 72.0, None) if is_wild else (15.0, 48.0, None)
        if kl == "diffuse":
            return (0.0, 100.0, None)
        if kl == "width":
            return (20.0, 100.0, None)
        if kl == "wow":
            return (0.0, 70.0, None)
        if kl == "lp":
            return (20.0, 95.0, None)
        if kl == "hp":
            return (0.0, 55.0, None)
        return None

    if ml.startswith(("distort", "dist")):
        if kl == "amount":
            return (0.0, 75.0, None) if is_wild else (0.0, 40.0, None)
        if kl == "tone":
            return (15.0, 85.0, None)
        if kl == "mix":
            return (0.0, 85.0, None) if is_wild else (0.0, 50.0, None)
        return None

    if ml.startswith("shape"):
        if kl == "depth":
            return (0.0, 85.0, None) if is_wild else (0.0, 45.0, None)
        if kl == "edge":
            return (20.0, 90.0, None)
        return None

    if ml.startswith("fold"):
        if kl == "folds":
            return (0.0, 85.0, None) if is_wild else (0.0, 40.0, None)
        if kl == "bias":
            return (-70.0, 70.0, None) if is_wild else (-30.0, 30.0, None)
        return None

    if ml.startswith("eq"):
        if kl in ("bassg", "midg", "highg"):
            return (-12.0, 12.0, None) if is_wild else (-6.0, 6.0, None)
        if any(t in kl for t in ("low", "mid", "high", "tilt")):
            return (-12.0, 12.0, None) if orig_val < 0.0 else (0.0, 100.0, None)
        return None

    return None


def format_like(orig_str: str, new_val: float) -> str:
    if "." in orig_str:
        decimals = len(orig_str.split(".", 1)[1])
        return f"{new_val:.{decimals}f}"
    return f"{int(round(new_val))}"


def mutate_h2p(h2p_raw: bytes, amount: str, synth: str = "") -> tuple[bytes, int, str]:
    """Mutate Zebra 3 .h2p bytes preserving the binary tail byte-for-byte."""
    bin_idx = h2p_raw.find(BIN_MARKER)
    if bin_idx != -1:
        text_bytes = h2p_raw[:bin_idx]
        bin_tail = h2p_raw[bin_idx:]
    else:
        text_bytes = h2p_raw
        bin_tail = b""

    text = text_bytes.decode("utf-8", errors="replace")
    newline = "\r\n" if "\r\n" in text else "\n"
    lines = text.splitlines()

    prob, sigma_frac = AMOUNT_CONFIG.get(amount, AMOUNT_CONFIG["medium"])
    cur_mod = None
    candidates: list[tuple[int, str, str, str, float, tuple[float, float, float | None]]] = []

    for i, raw_line in enumerate(lines):
        stripped = raw_line.strip()
        if stripped.startswith("#cm="):
            cur_mod = stripped[4:].strip()
            continue
        if not cur_mod or "=" not in stripped or stripped.startswith("#") or stripped.startswith("//"):
            continue
        # Only plain single numeric assignments like Key=12.34
        m = re.match(r"^(\s*)([A-Za-z0-9_]+)(\s*=\s*)(-?\d+(?:\.\d+)?)(\s*)$", raw_line)
        if not m:
            continue
        key = m.group(2)
        val_str = m.group(4)
        try:
            orig_val = float(val_str)
        except ValueError:
            continue
        rule = param_rule(cur_mod, key, orig_val, amount, synth=synth)
        if rule is not None:
            candidates.append((i, m.group(1) + key + m.group(3), val_str, m.group(5), orig_val, rule))

    if not candidates:
        return h2p_raw, 0, text

    rng = random.SystemRandom()
    chosen = [c for c in candidates if rng.random() < prob]
    # Guarantee at least 3 parameters mutated if available
    if len(chosen) < min(3, len(candidates)):
        remaining = [c for c in candidates if c not in chosen]
        rng.shuffle(remaining)
        need = min(3, len(candidates)) - len(chosen)
        chosen.extend(remaining[:need])

    changed_count = 0
    for idx, prefix, orig_str, suffix, orig_val, (lo, hi, pull) in chosen:
        span = hi - lo
        if span <= 0:
            continue
        base = orig_val
        if pull is not None:
            # Gentle pull toward warm cutoff sweet spot
            base = orig_val + (pull - orig_val) * 0.25
        delta = rng.gauss(0.0, sigma_frac * span)
        # Avoid near-zero no-op mutations
        if abs(delta) < 0.02 * span:
            delta = (0.04 * span) * (1.0 if rng.random() >= 0.5 else -1.0)
        new_val = max(lo, min(hi, base + delta))
        new_str = format_like(orig_str, new_val)
        if new_str != orig_str:
            lines[idx] = prefix + new_str + suffix
            changed_count += 1

    new_text = newline.join(lines)
    if text.endswith(("\n", "\r\n")):
        new_text += newline
    return new_text.encode("utf-8") + bin_tail, changed_count, new_text


def build_zebra3_bwpreset(
    bw_header_tmpl: bytes,
    source_stem_for_tmpl: str,
    tmpl_state_uuid: bytes | None,
    h2p_bytes: bytes,
    preset_name: str,
    author: str,
    comment: str,
    category: str,
    tags: str,
) -> bytes:
    body_offset = int(bw_header_tmpl[16:24].decode("ascii"), 16)
    meta_part = bw_header_tmpl[:body_offset]
    body_part = bw_header_tmpl[body_offset:]

    meta_part = replace_meta_string(meta_part, "comment", comment)
    meta_part = replace_meta_string(meta_part, "creator", author)
    meta_part = replace_meta_string(meta_part, "preset_category", category)
    meta_part = replace_meta_string(meta_part, "tags", tags)

    delta_meta = len(meta_part) - body_offset
    if delta_meta > 0:
        if meta_part.endswith((b" " * delta_meta) + b"\n"):
            meta_part = meta_part[:-(delta_meta + 1)] + b"\n"
        else:
            meta_core = meta_part[:-1].rstrip(b" ")
            meta_part = meta_core + b"  \n"
            new_body_off_hex = f"{len(meta_part):08x}".encode("ascii")
            meta_part = meta_part[:16] + new_body_off_hex + meta_part[24:]
    elif delta_meta < 0:
        if meta_part.endswith(b"\n"):
            meta_part = meta_part[:-1] + (b" " * (-delta_meta)) + b"\n"
        else:
            meta_part = meta_part + (b" " * (-delta_meta))

    new_uuid = str(uuid.uuid4()).encode("ascii")
    if tmpl_state_uuid and tmpl_state_uuid in body_part:
        body_part = body_part.replace(tmpl_state_uuid, new_uuid)
    elif TEMPLATE_MARKER_UUID in body_part:
        body_part = body_part.replace(TEMPLATE_MARKER_UUID, new_uuid)
    else:
        old_uuid_m = re.search(rb"[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}", body_part)
        if old_uuid_m:
            body_part = body_part.replace(old_uuid_m.group(0), new_uuid, 1)
    clap_entry_name = f"plugin-states/{new_uuid.decode('ascii')}.clap-preset"

    new_marker = encode_btwg_string(preset_name)
    if TEMPLATE_MARKER_NAME in body_part:
        body_part = body_part.replace(TEMPLATE_MARKER_NAME, new_marker, 1)
    elif source_stem_for_tmpl:
        old_marker = encode_btwg_string(source_stem_for_tmpl)
        if old_marker in body_part:
            body_part = body_part.replace(old_marker, new_marker, 1)

    new_bw_header = meta_part + body_part
    new_zip_offset_hex = f"{len(new_bw_header):08x}".encode("ascii")
    new_bw_header = new_bw_header[:32] + new_zip_offset_hex + new_bw_header[40:]

    h2p_norm = h2p_bytes.replace(b"\r\n", b"\n")
    if not h2p_norm.endswith(b"\n"):
        h2p_norm += b"\n"
    clap_state = (
        b"clap\x00\x00\x00\x0fcom.u-he.Zebra3#pgm="
        + f"{preset_name}.h2p\n".encode("utf-8")
        + h2p_norm
        + b"\x00\x00"
    )

    zip_buf = io.BytesIO()
    with zipfile.ZipFile(zip_buf, "w", compression=zipfile.ZIP_DEFLATED) as zf:
        zf.writestr(clap_entry_name, clap_state)

    return new_bw_header + zip_buf.getvalue()


def next_mutated_stem(out_dir: str, base_name: str) -> str:
    pattern = re.compile(rf"(?i)^{re.escape(base_name)}_mut(\d+)$")
    max_n = 0
    if os.path.isdir(out_dir):
        for fn in os.listdir(out_dir):
            if not fn.lower().endswith(".bwpreset"):
                continue
            m = pattern.match(fn[:-9])
            if m:
                n = int(m.group(1))
                if n > max_n:
                    max_n = n
    return f"{base_name}_mut{max_n + 1}"


def prune_old_mutations(out_dir: str, keep_max: int) -> None:
    if not os.path.isdir(out_dir):
        return
    files = []
    for fn in os.listdir(out_dir):
        if fn.lower().endswith(".bwpreset"):
            fp = os.path.join(out_dir, fn)
            if os.path.isfile(fp):
                files.append((os.path.getmtime(fp), fp))
    if len(files) <= keep_max:
        return
    files.sort(key=lambda t: t[0])
    for _mtime, fp in files[:-keep_max]:
        try:
            os.remove(fp)
        except OSError:
            pass


def write_mutated_bwpreset_from_source(
    bw_header: bytes,
    orig_state_uuid: bytes,
    entry_ext: str,
    source_stem: str,
    new_stem: str,
    out_dir: str,
    new_state_bytes: bytes,
    amount: str,
    preset_name: str,
    changed_count: int,
    extra_tags: list[str],
) -> None:
    """Write a mutated .bwpreset preserving device UUID #1 and replacing state UUID #2."""
    body_offset = int(bw_header[16:24].decode("ascii"), 16)
    orig_tags = read_meta_string(bw_header[:body_offset], "tags")
    orig_category = read_meta_string(bw_header[:body_offset], "preset_category") or "Synth"

    tag_tokens = ["mutated"] + [t.lower() for t in extra_tags if t]
    seen = set(tag_tokens)
    for tok in orig_tags.split():
        tl = tok.lower()
        if tl not in seen and not re.fullmatch(r"fav-[1-7]", tl):
            seen.add(tl)
            tag_tokens.append(tl)
    tags_str = " ".join(tag_tokens)
    comment = f"Mutated ({amount}) from {preset_name} ({changed_count} params)"

    meta_part = bw_header[:body_offset]
    body_part = bw_header[body_offset:]
    meta_part = replace_meta_string(meta_part, "comment", comment)
    meta_part = replace_meta_string(meta_part, "creator", "Mutate")
    meta_part = replace_meta_string(meta_part, "preset_category", orig_category)
    meta_part = replace_meta_string(meta_part, "tags", tags_str)

    delta_meta = len(meta_part) - body_offset
    if delta_meta > 0:
        if meta_part.endswith((b" " * delta_meta) + b"\n"):
            meta_part = meta_part[:-(delta_meta + 1)] + b"\n"
        else:
            meta_core = meta_part[:-1].rstrip(b" ")
            meta_part = meta_core + b"  \n"
            meta_part = meta_part[:16] + f"{len(meta_part):08x}".encode("ascii") + meta_part[24:]
    elif delta_meta < 0:
        if meta_part.endswith(b"\n"):
            meta_part = meta_part[:-1] + (b" " * (-delta_meta)) + b"\n"
        else:
            meta_part = meta_part + (b" " * (-delta_meta))

    new_uuid = str(uuid.uuid4()).encode("ascii")
    if orig_state_uuid not in body_part:
        fail("State UUID not found in body")
    body_part = body_part.replace(orig_state_uuid, new_uuid)
    entry_name = f"plugin-states/{new_uuid.decode('ascii')}{entry_ext}"

    old_marker = encode_btwg_string(source_stem)
    if old_marker in body_part:
        body_part = body_part.replace(old_marker, encode_btwg_string(new_stem), 1)

    new_bw_header = meta_part + body_part
    new_bw_header = new_bw_header[:32] + f"{len(new_bw_header):08x}".encode("ascii") + new_bw_header[40:]

    zip_buf = io.BytesIO()
    with zipfile.ZipFile(zip_buf, "w", compression=zipfile.ZIP_DEFLATED) as zf:
        zf.writestr(entry_name, new_state_bytes)

    out_path = os.path.join(out_dir, f"{new_stem}.bwpreset")
    with open(out_path, "wb") as f:
        f.write(new_bw_header + zip_buf.getvalue())

    prune_old_mutations(out_dir, KEEP_MAX_MUTATED)

    print(json.dumps({
        "ok": True,
        "presetName": new_stem,
        "path": out_path,
        "changed": changed_count,
    }))


NOISY2_FX_RULES = {
    ".//tab[@name='NoisyFX']/tab[@name='Reverb']/tab[@name='PlateSize']/slider[@name='size']": (0.65, 0.94, None),
    ".//tab[@name='NoisyFX']/tab[@name='Reverb']/tab[@name='Decay']/slider[@name='time']": (0.42, 0.85, None),
    ".//tab[@name='NoisyFX']/tab[@name='Reverb']/tab[@name='DryWet']/slider[@name='drywet']": (0.16, 0.40, None),
    ".//tab[@name='NoisyFX']/tab[@name='Reverb']/slider[@name='hf_damp']": (6500.0, 9500.0, None),
    ".//tab[@name='NoisyFX']/tab[@name='Reverb']/slider[@name='diffusion']": (0.25, 0.90, None),
    ".//tab[@name='NoisyFX']/tab[@name='Delay']/tab[@name='DryWet']/slider[@name='drywet']": (0.00, 0.22, None),
    ".//tab[@name='NoisyFX']/tab[@name='Delay']/slider[@name='fback']": (0.25, 0.58, None),
}


def mutate_noisy2_vstw_blob(vstw_blob: bytes, amount: str) -> tuple[bytes, int]:
    """Mutate a Noisy 2 VstW binary chunk with Johan's taste-profile guardrails."""
    if len(vstw_blob) < 184 or vstw_blob[:4] != b"VstW":
        return vstw_blob, 0
    idx_xml = vstw_blob.find(b"<?xml")
    idx_pp_start = vstw_blob.find(b"<ProductPreset>")
    idx_pp_end = vstw_blob.rfind(b"</ProductPreset>")
    idx_xml_end = vstw_blob.rfind(b"</Noisy2>")
    if min(idx_xml, idx_pp_start, idx_pp_end, idx_xml_end) == -1:
        return vstw_blob, 0
    idx_pp_end += len(b"</ProductPreset>")
    idx_xml_end += len(b"</Noisy2>")

    xml_prefix = vstw_blob[idx_xml:idx_pp_start]
    xml_suffix = vstw_blob[idx_pp_end:idx_xml_end]
    tail = vstw_blob[idx_xml_end:]

    try:
        root = ET.fromstring(vstw_blob[idx_pp_start:idx_pp_end])
    except ET.ParseError:
        return vstw_blob, 0

    candidates: list[tuple[ET.Element, float, float, float, float | None]] = []

    def _add_slider(el: ET.Element | None, lo: float, hi: float, pull: float | None = None) -> None:
        if el is None:
            return
        raw_v = el.attrib.get("value")
        if raw_v is None:
            return
        try:
            v = float(raw_v)
        except ValueError:
            return
        candidates.append((el, v, lo, hi, pull))

    is_wild = amount == "wild"
    for layer_name in ("Layer1", "Layer2"):
        layer = root.find(f".//tab[@name='Voice']/tab[@name='{layer_name}']")
        if layer is None:
            continue
        if is_wild:
            _add_slider(layer.find(".//tab[@name='Filter']/slider[@name='cutoff']"), 0.12, 0.85, None)
            _add_slider(layer.find(".//tab[@name='Filter']/slider[@name='resonance']"), 0.00, 0.28, None)
            _add_slider(layer.find(".//tab[@name='SoftClipper']/slider[@name='drive']"), 0.05, 0.75, None)
            _add_slider(layer.find(".//tab[@name='SoftClipper']/slider[@name='feedback']"), 0.00, 0.90, None)
            _add_slider(layer.find(".//tab[@name='Resonators']/slider[@name='drywet']"), 0.55, 1.00, None)
        else:
            _add_slider(layer.find(".//tab[@name='Filter']/slider[@name='cutoff']"), 0.22, 0.65, 0.40)
            _add_slider(layer.find(".//tab[@name='Filter']/slider[@name='resonance']"), 0.00, 0.12, None)
            _add_slider(layer.find(".//tab[@name='SoftClipper']/slider[@name='drive']"), 0.08, 0.45, None)
            _add_slider(layer.find(".//tab[@name='SoftClipper']/slider[@name='feedback']"), 0.00, 0.75, None)
            _add_slider(layer.find(".//tab[@name='Resonators']/slider[@name='drywet']"), 0.82, 1.00, None)
        _add_slider(layer.find(".//tab[@name='Filter']/slider[@name='expr_amount']"), 0.15, 1.00, None)
        _add_slider(layer.find(".//tab[@name='Filter']/slider[@name='expr_fall']"), 0.00, 0.85, None)
        for rname in ("Resonator1", "Resonator2", "Resonator3"):
            rtab = layer.find(f".//tab[@name='{rname}']")
            if rtab is None:
                continue
            for sl in rtab.findall(".//slider"):
                sname = sl.attrib.get("name", "").lower()
                if sname in ("decay", "damping", "brightness", "tone", "damp", "color"):
                    _add_slider(sl, 0.10, 0.90, None)

    for xpath, (lo, hi, pull) in NOISY2_FX_RULES.items():
        if is_wild:
            if "Reverb/tab[@name='DryWet']" in xpath:
                lo, hi = 0.08, 0.58
            elif "Delay/tab[@name='DryWet']" in xpath:
                lo, hi = 0.00, 0.42
            elif "Delay/slider[@name='fback']" in xpath:
                lo, hi = 0.15, 0.78
        _add_slider(root.find(xpath), lo, hi, pull)

    if not candidates:
        return vstw_blob, 0

    prob, sigma_frac = AMOUNT_CONFIG.get(amount, AMOUNT_CONFIG["medium"])
    max_pp_params = {"subtle": 8, "medium": 16, "wild": 40}.get(amount, 16)
    rng = random.SystemRandom()
    chosen = [c for c in candidates if rng.random() < prob]
    if len(chosen) > max_pp_params:
        rng.shuffle(chosen)
        chosen = chosen[:max_pp_params]
    if len(chosen) < min(3, len(candidates)):
        rem = [c for c in candidates if c not in chosen]
        rng.shuffle(rem)
        chosen.extend(rem[:min(3, len(candidates)) - len(chosen)])

    changed = 0
    for el, orig_v, lo, hi, pull in chosen:
        span = hi - lo
        base = orig_v + (pull - orig_v) * 0.25 if pull is not None else orig_v
        delta = rng.gauss(0.0, sigma_frac * span)
        if abs(delta) < 0.02 * span:
            delta = (0.04 * span) * (1.0 if rng.random() >= 0.5 else -1.0)
        new_v = max(lo, min(hi, base + delta))
        new_str = f"{new_v:.2f}" if hi > 10.0 else f"{new_v:.6f}"
        if abs(new_v - orig_v) > (1.0 if hi > 10.0 else 0.002):
            el.set("value", new_str)
            changed += 1

    if changed == 0:
        return vstw_blob, 0

    pp_bytes = ET.tostring(root, encoding="utf-8")
    new_xml_body = xml_prefix + pp_bytes + xml_suffix
    new_xml_len = len(new_xml_body)
    prefix = bytearray(vstw_blob[:180])
    new_total = 184 + new_xml_len + len(tail)
    struct.pack_into(">I", prefix, 20, new_total - 24)
    struct.pack_into(">I", prefix, 172, new_total - 176)
    return bytes(prefix) + struct.pack("<I", new_xml_len) + new_xml_body + tail, changed


PP_MACRO_SKIP = (
    "vol", "gain", "level", "out", "pan", "pitch", "tune", "semi", "oct",
    "inharmonic", "detune", "dist", "drive", "crush", "bit", "noise",
)


def _pp_param_rule(key: str) -> tuple[float, float, bool] | None:
    """Return (lo, hi, is_log) for safe continuous Phase Plant state.json keys."""
    kl = key.lower()
    if kl == "cutoff":
        return (80.0, 12000.0, True)
    if kl in ("q", "resonance"):
        return (0.5, 3.0, False)
    if kl in ("mix", "wet"):
        return (0.05, 0.55, False)
    if kl == "decay":
        return (0.15, 6.0, True)
    if kl == "attack":
        return (0.002, 1.5, True)
    if kl == "release":
        return (0.05, 4.0, True)
    if kl == "sustain":
        return (0.0, 0.85, False)
    if kl in ("size", "spread", "width", "damping", "depth", "morph", "frame", "pulse_width"):
        return (0.0, 1.0, False)
    if kl == "feedback":
        return (0.05, 0.60, False)
    if kl == "rate":
        return (0.05, 6.0, True)
    return None


def mutate_phaseplant_blob(pp_blob: bytes, amount: str) -> tuple[bytes, int]:
    """Mutate a Phase Plant v2 ZIP state.json blob while preserving wavetables/samples."""
    if len(pp_blob) < 12 or pp_blob[8:12] != b"PK\x03\x04":
        return pp_blob, 0
    zlen = struct.unpack("<I", pp_blob[4:8])[0]
    if 8 + zlen > len(pp_blob):
        return pp_blob, 0

    try:
        with zipfile.ZipFile(io.BytesIO(pp_blob[8:8 + zlen])) as zf:
            if "state.json" not in zf.namelist():
                return pp_blob, 0
            entries = {n: zf.read(n) for n in zf.namelist()}
    except zipfile.BadZipFile:
        return pp_blob, 0

    try:
        state = json.loads(entries["state.json"].decode("utf-8"))
    except Exception:
        return pp_blob, 0

    model = state.get("model")
    if not isinstance(model, dict):
        return pp_blob, 0

    candidates: list[tuple[dict, str, float, tuple[float, float, bool], bool]] = []

    macros = model.get("macros")
    if isinstance(macros, list):
        for mac in macros:
            if not isinstance(mac, dict) or "value" not in mac:
                continue
            mname = str(mac.get("name", "")).strip().lower()
            if any(tok in mname for tok in PP_MACRO_SKIP):
                continue
            raw = mac["value"]
            try:
                v = float(raw)
            except (TypeError, ValueError):
                continue
            candidates.append((mac, "value", v, (0.0, 1.0, False), isinstance(raw, str)))

    def _walk(obj) -> None:
        if isinstance(obj, dict):
            for k, val in obj.items():
                if isinstance(val, (dict, list)):
                    _walk(val)
                else:
                    rule = _pp_param_rule(k)
                    if rule is None:
                        continue
                    try:
                        fv = float(val)
                    except (TypeError, ValueError):
                        continue
                    lo, hi, _ = rule
                    # Only mutate params already inside a reasonable range (avoid sentinel/off values)
                    if fv < lo * 0.1 or fv > hi * 10.0:
                        continue
                    candidates.append((obj, k, fv, rule, isinstance(val, str)))
        elif isinstance(obj, list):
            for item in obj:
                _walk(item)

    if "voice" in model:
        _walk(model["voice"])
    if "lanes" in model:
        _walk(model["lanes"])

    if not candidates:
        return pp_blob, 0

    prob, sigma_frac = AMOUNT_CONFIG.get(amount, AMOUNT_CONFIG["medium"])
    max_pp_params = {"subtle": 8, "medium": 16, "wild": 40}.get(amount, 16)
    rng = random.SystemRandom()
    chosen = [c for c in candidates if rng.random() < prob]
    if len(chosen) > max_pp_params:
        rng.shuffle(chosen)
        chosen = chosen[:max_pp_params]
    if len(chosen) < min(3, len(candidates)):
        rem = [c for c in candidates if c not in chosen]
        rng.shuffle(rem)
        chosen.extend(rem[:min(3, len(candidates)) - len(chosen)])

    changed = 0
    for target_dict, key, orig_v, (lo, hi, is_log), was_str in chosen:
        if is_log and orig_v > 0 and lo > 0:
            log_lo, log_hi = math.log(lo), math.log(hi)
            log_span = log_hi - log_lo
            base = max(log_lo, min(log_hi, math.log(orig_v)))
            delta = rng.gauss(0.0, sigma_frac * log_span)
            if abs(delta) < 0.03 * log_span:
                delta = (0.05 * log_span) * (1.0 if rng.random() >= 0.5 else -1.0)
            new_v = math.exp(max(log_lo, min(log_hi, base + delta)))
        else:
            span = hi - lo
            delta = rng.gauss(0.0, sigma_frac * span)
            if abs(delta) < 0.02 * span:
                delta = (0.04 * span) * (1.0 if rng.random() >= 0.5 else -1.0)
            new_v = max(lo, min(hi, orig_v + delta))

        if abs(new_v - orig_v) <= 1e-4 * max(1.0, abs(orig_v)):
            continue
        formatted = f"{new_v:.6g}"
        target_dict[key] = formatted if was_str else float(formatted)
        changed += 1

    if changed == 0:
        return pp_blob, 0

    entries["state.json"] = json.dumps(state, separators=(",", ":")).encode("utf-8")
    zip_buf = io.BytesIO()
    with zipfile.ZipFile(zip_buf, "w", compression=zipfile.ZIP_DEFLATED) as zf:
        for n, b in entries.items():
            zf.writestr(n, b)
    new_zip = zip_buf.getvalue()
    return pp_blob[:4] + struct.pack("<I", len(new_zip)) + new_zip + pp_blob[8 + zlen:], changed


def mutate_ctrl_e(presets_dir: str, preset_name: str, amount: str) -> None:
    """Mutate a Zebra 3, Noisy 2, or Phase Plant v2 patch wrapped inside CTRL-E."""
    ctrl_e_root = os.path.join(presets_dir, "Ctrl-E")
    matched_bw = find_bwpreset([ctrl_e_root], preset_name)
    if not matched_bw:
        fail(f"CTRL-E preset not found: {preset_name}")

    with open(matched_bw, "rb") as f:
        raw = f.read()
    zip_idx = raw.find(b"PK\x03\x04")
    if zip_idx == -1:
        fail("Invalid CTRL-E .bwpreset")
    bw_header = raw[:zip_idx]

    try:
        with zipfile.ZipFile(io.BytesIO(raw[zip_idx:])) as zf:
            state_entries = [n for n in zf.namelist() if n.endswith(".vstpreset")]
            if not state_entries:
                fail("No .vstpreset in CTRL-E")
            pay = zf.read(state_entries[0])
    except zipfile.BadZipFile:
        fail("Bad ZIP in CTRL-E")

    if len(pay) < 56 or pay[:4] != b"VST3" or pay[48:52] != b"VC2!":
        fail("Unexpected CTRL-E VST3")

    list_offset = struct.unpack("<Q", pay[40:48])[0]
    xml_len = struct.unpack("<I", pay[52:56])[0]
    if 56 + xml_len > list_offset or list_offset > len(pay):
        fail("Corrupt VST3 offsets")

    xml_bytes = pay[56:56 + xml_len]
    comp_tail = pay[56 + xml_len:list_offset]
    outer_xml = xml_bytes.decode("utf-8", errors="strict")

    m1 = re.search(r"(<loadedPluginState[^>]*>)([^<]+)(</loadedPluginState>)", outer_xml)
    if not m1:
        fail("No loadedPluginState")
    inner_blob = juce_b64_decode(m1.group(2))
    if len(inner_blob) < 8 or inner_blob[:4] != b"VC2!":
        fail("Unexpected inner VC2! state")
    inner_xml_len = struct.unpack("<I", inner_blob[4:8])[0]
    if 8 + inner_xml_len > len(inner_blob):
        fail("Corrupt inner VC2! len")
    inner_xml = inner_blob[8:8 + inner_xml_len].decode("utf-8", errors="strict")
    inner_tail = inner_blob[8 + inner_xml_len:]

    m2 = re.search(r"(<IComponent>)([^<]+)(</IComponent>)", inner_xml)
    if not m2:
        fail("No IComponent")
    icomp = juce_b64_decode(m2.group(2))

    extra_tags: list[str] = []
    if b"#AM=Zebra3" in icomp:
        am_idx = icomp.find(b"#AM=Zebra3")
        meta_idx = icomp.find(b"/*@Meta")
        start = meta_idx if (meta_idx != -1 and meta_idx < am_idx) else am_idx
        stripped_right = icomp[start:].rstrip(b"\x00")
        end = start + len(stripped_right)
        mutated_h2p, changed_count, _mutated_text = mutate_h2p(icomp[start:end], amount)
        new_icomp = icomp[:start] + mutated_h2p + icomp[end:]
        extra_tags = ["zebra3"]
    elif b"<ProductPreset" in icomp and icomp[:4] == b"VstW":
        new_icomp, changed_count = mutate_noisy2_vstw_blob(icomp, amount)
        extra_tags = ["noisy2"]
    elif len(icomp) >= 12 and icomp[8:12] == b"PK\x03\x04":
        new_icomp, changed_count = mutate_phaseplant_blob(icomp, amount)
        extra_tags = ["phase-plant"]
    else:
        fail("Unsupported CTRL-E inner synth")

    if changed_count == 0:
        fail("No mutable params")

    new_icomp_b64 = juce_b64_encode(new_icomp)
    new_inner_xml = inner_xml[:m2.start(2)] + new_icomp_b64 + inner_xml[m2.end(2):]
    m3 = re.search(r"(<IEditController>)([^<]+)(</IEditController>)", new_inner_xml)
    if m3:
        old_iedit = juce_b64_decode(m3.group(2))
        if (
            (extra_tags == ["zebra3"] and b"#AM=Zebra3" in old_iedit)
            or (extra_tags == ["noisy2"] and b"<ProductPreset" in old_iedit)
            or (extra_tags == ["phase-plant"] and len(old_iedit) >= 12 and old_iedit[8:12] == b"PK\x03\x04")
        ):
            new_inner_xml = new_inner_xml[:m3.start(2)] + new_icomp_b64 + new_inner_xml[m3.end(2):]
    new_inner_xml_bytes = new_inner_xml.encode("utf-8")
    new_inner_blob = b"VC2!" + struct.pack("<I", len(new_inner_xml_bytes)) + new_inner_xml_bytes + inner_tail
    new_outer_b64 = juce_b64_encode(new_inner_blob)
    new_outer_xml = outer_xml[:m1.start(2)] + new_outer_b64 + outer_xml[m1.end(2):]

    # Also mutate active mapped CTRL-E macro sliders (macro0..macro7)
    macro_sigma = {"subtle": 0.08, "medium": 0.17, "wild": 0.40}.get(amount, 0.17)
    is_wild_macro = amount == "wild"
    macro_skip = (
        "empty", "vol", "gain", "level", "out", "pan", "pitch", "tune", "oct",
        "inharmonic", "detune", "dist", "drive", "crush", "bit", "noise", "fm", "ring",
    )
    rng = random.SystemRandom()

    def _mutate_macro_tab(match: re.Match) -> str:
        nonlocal changed_count
        tab_name = match.group(1)
        body = match.group(2)
        if not re.fullmatch(r"macro[0-7]", tab_name):
            return match.group(0)
        name_m = re.search(r'targetParameterName"\s+stringValue="([^"]*)"', body)
        if not name_m:
            return match.group(0)
        mname = name_m.group(1).strip().lower()
        if any(tok in mname for tok in macro_skip):
            return match.group(0)
        val_m = re.search(r'(<slider\s+name="value"\s+value=")([^"]+)(")', body)
        if not val_m:
            return match.group(0)
        try:
            orig_v = float(val_m.group(2))
        except ValueError:
            return match.group(0)
        if is_wild_macro:
            lo_m, hi_m = 0.0, (0.65 if "delay" in mname else 1.0)
        else:
            lo_m, hi_m = 0.05, (0.38 if "delay" in mname else 0.75)
        delta = rng.gauss(0.0, macro_sigma)
        if abs(delta) < 0.02:
            delta = 0.035 if rng.random() >= 0.5 else -0.035
        new_v = max(lo_m, min(hi_m, orig_v + delta))
        if abs(new_v - orig_v) < 0.005:
            return match.group(0)
        changed_count += 1
        new_body = body[:val_m.start(2)] + f"{new_v:.6f}" + body[val_m.end(2):]
        return f'<tab name="{tab_name}">{new_body}</tab>'

    new_outer_xml = re.sub(r'<tab name="(macro\d+)">(.*?)</tab>', _mutate_macro_tab, new_outer_xml, flags=re.DOTALL)

    source_stem = os.path.basename(matched_bw)[:-9]
    base_name = sanitize_filename(MUTATED_SUFFIX_RE.sub("", preset_name).strip()) or "Preset"
    out_dir = os.path.join(ctrl_e_root, "_Mutated")
    os.makedirs(out_dir, exist_ok=True)
    new_stem = next_mutated_stem(out_dir, base_name)

    new_outer_xml = re.sub(r'(<CtrlEState\s+presetName=")[^"]*(")', rf'\g<1>{new_stem}\g<2>', new_outer_xml, count=1)

    new_xml_bytes = new_outer_xml.encode("utf-8")
    new_comp = b"VC2!" + struct.pack("<I", len(new_xml_bytes)) + new_xml_bytes + comp_tail
    new_list_offset = 48 + len(new_comp)
    new_header = pay[:40] + struct.pack("<Q", new_list_offset)
    new_list = (
        b"List"
        + struct.pack("<I", 2)
        + b"Comp" + struct.pack("<QQ", 48, len(new_comp))
        + b"Cont" + struct.pack("<QQ", new_list_offset, 0)
    )
    new_pay = new_header + new_comp + new_list
    orig_state_uuid = os.path.basename(state_entries[0]).split(".", 1)[0].encode("ascii")

    write_mutated_bwpreset_from_source(
        bw_header, orig_state_uuid, ".vstpreset", source_stem, new_stem,
        out_dir, new_pay, amount, preset_name, changed_count, extra_tags,
    )


def mutate_native_noisy2(presets_dir: str, preset_name: str, amount: str) -> None:
    """Mutate a native Noisy 2 VST3 .bwpreset."""
    n2_root = os.path.join(presets_dir, "Noisy2")
    matched_bw = find_bwpreset([n2_root], preset_name)
    if not matched_bw:
        fail(f"Noisy2 preset not found: {preset_name}")

    with open(matched_bw, "rb") as f:
        raw = f.read()
    zip_idx = raw.find(b"PK\x03\x04")
    if zip_idx == -1:
        fail("Invalid Noisy2 .bwpreset")
    bw_header = raw[:zip_idx]

    with zipfile.ZipFile(io.BytesIO(raw[zip_idx:])) as zf:
        state_entries = [n for n in zf.namelist() if n.endswith(".vstpreset")]
        if not state_entries:
            fail("No .vstpreset in Noisy2")
        pay = zf.read(state_entries[0])

    if len(pay) < 52 or pay[:4] != b"VST3":
        fail("Unexpected Noisy2 VST3")
    list_offset = struct.unpack("<Q", pay[40:48])[0]
    new_comp, changed_count = mutate_noisy2_vstw_blob(pay[48:list_offset], amount)
    if changed_count == 0:
        fail("No mutable params")

    new_list_offset = 48 + len(new_comp)
    new_header = pay[:40] + struct.pack("<Q", new_list_offset)
    new_list = (
        b"List"
        + struct.pack("<I", 2)
        + b"Comp" + struct.pack("<QQ", 48, len(new_comp))
        + b"Cont" + struct.pack("<QQ", new_list_offset, 0)
    )
    new_pay = new_header + new_comp + new_list

    source_stem = os.path.basename(matched_bw)[:-9]
    base_name = sanitize_filename(MUTATED_SUFFIX_RE.sub("", preset_name).strip()) or "Preset"
    out_dir = os.path.join(n2_root, "_Mutated")
    os.makedirs(out_dir, exist_ok=True)
    new_stem = next_mutated_stem(out_dir, base_name)
    orig_state_uuid = os.path.basename(state_entries[0]).split(".", 1)[0].encode("ascii")

    write_mutated_bwpreset_from_source(
        bw_header, orig_state_uuid, ".vstpreset", source_stem, new_stem,
        out_dir, new_pay, amount, preset_name, changed_count, ["noisy2"],
    )


def mutate_native_phaseplant(presets_dir: str, preset_name: str, amount: str) -> None:
    """Mutate a native Phase Plant v2 ZIP VST3 .bwpreset."""
    pp_root = os.path.join(presets_dir, "Phase Plant")
    matched_bw = find_bwpreset([pp_root], preset_name)
    if not matched_bw:
        fail(f"Phase Plant preset not found: {preset_name}")

    with open(matched_bw, "rb") as f:
        raw = f.read()
    zip_idx = raw.find(b"PK\x03\x04")
    if zip_idx == -1:
        fail("Invalid Phase Plant .bwpreset")
    bw_header = raw[:zip_idx]

    with zipfile.ZipFile(io.BytesIO(raw[zip_idx:])) as zf:
        state_entries = [n for n in zf.namelist() if n.endswith(".vstpreset")]
        if not state_entries:
            fail("No .vstpreset in Phase Plant")
        pay = zf.read(state_entries[0])

    if len(pay) < 52 or pay[:4] != b"VST3":
        fail("Unexpected Phase Plant VST3")
    list_offset = struct.unpack("<Q", pay[40:48])[0]
    comp = pay[48:list_offset]
    if len(comp) < 12 or comp[8:12] != b"PK\x03\x04":
        fail("Phase Plant v1 binary")

    new_comp, changed_count = mutate_phaseplant_blob(comp, amount)
    if changed_count == 0:
        fail("No mutable params")

    new_list_offset = 48 + len(new_comp)
    new_header = pay[:40] + struct.pack("<Q", new_list_offset)
    list_chunk = pay[list_offset:]
    if list_chunk.startswith(b"List") and len(list_chunk) >= 8:
        n_entries = struct.unpack("<I", list_chunk[4:8])[0]
        if n_entries == 1:
            new_list = b"List" + struct.pack("<I", 1) + b"Comp" + struct.pack("<QQ", 48, len(new_comp))
        else:
            new_list = (
                b"List"
                + struct.pack("<I", 2)
                + b"Comp" + struct.pack("<QQ", 48, len(new_comp))
                + b"Cont" + struct.pack("<QQ", new_list_offset, 0)
            )
    else:
        new_list = b"List" + struct.pack("<I", 1) + b"Comp" + struct.pack("<QQ", 48, len(new_comp))
    new_pay = new_header + new_comp + new_list

    source_stem = os.path.basename(matched_bw)[:-9]
    base_name = sanitize_filename(MUTATED_SUFFIX_RE.sub("", preset_name).strip()) or "Preset"
    out_dir = os.path.join(pp_root, "_Mutated")
    os.makedirs(out_dir, exist_ok=True)
    new_stem = next_mutated_stem(out_dir, base_name)
    orig_state_uuid = os.path.basename(state_entries[0]).split(".", 1)[0].encode("ascii")

    write_mutated_bwpreset_from_source(
        bw_header, orig_state_uuid, ".vstpreset", source_stem, new_stem,
        out_dir, new_pay, amount, preset_name, changed_count, ["phase-plant"],
    )


def mutate_native_zebralette3(presets_dir: str, preset_name: str, amount: str) -> None:
    """Mutate a native Zebralette 3 CLAP .bwpreset."""
    zl3_root = os.path.join(presets_dir, "Zebralette3")
    matched_bw = find_bwpreset([zl3_root], preset_name)

    h2p_raw = None
    bw_header = None
    orig_state_uuid: bytes | None = None
    source_stem = ""

    if matched_bw:
        with open(matched_bw, "rb") as f:
            raw = f.read()
        zip_idx = raw.find(b"PK\x03\x04")
        if zip_idx != -1:
            bw_header = raw[:zip_idx]
            source_stem = os.path.basename(matched_bw)[:-9]
            try:
                with zipfile.ZipFile(io.BytesIO(raw[zip_idx:])) as zf:
                    state_entries = [n for n in zf.namelist() if n.endswith(".clap-preset")]
                    if state_entries:
                        orig_state_uuid = os.path.basename(state_entries[0]).split(".", 1)[0].encode("ascii")
                        payload = zf.read(state_entries[0])
                        am_idx = payload.find(b"#AM=Zebralette3")
                        if am_idx != -1:
                            meta_idx = payload.find(b"/*@Meta")
                            start = meta_idx if (meta_idx != -1 and meta_idx < am_idx) else am_idx
                            h2p_raw = payload[start:].rstrip(b"\x00")
            except zipfile.BadZipFile:
                pass

    if h2p_raw is None:
        matched_h2p = find_h2p_file([USER_ZEBRALETTE3_ROOT, LOCAL_ZEBRALETTE3_ROOT], preset_name)
        if matched_h2p:
            with open(matched_h2p, "rb") as f:
                h2p_raw = f.read()

    if h2p_raw is None:
        fail(f"Zebralette3 preset not found: {preset_name}")

    if bw_header is None or orig_state_uuid is None:
        # Borrow the first available Zebralette 3 .bwpreset as template header
        tmpl_bw = None
        if os.path.isdir(zl3_root):
            for dp, _dirs, fns in os.walk(zl3_root):
                for fn in sorted(fns):
                    if fn.lower().endswith(".bwpreset"):
                        tmpl_bw = os.path.join(dp, fn)
                        break
                if tmpl_bw:
                    break
        if not tmpl_bw:
            fail("No Zebralette3 template .bwpreset")
        with open(tmpl_bw, "rb") as f:
            traw = f.read()
        zidx = traw.find(b"PK\x03\x04")
        if zidx == -1:
            fail("Invalid Zebralette3 template")
        bw_header = traw[:zidx]
        source_stem = os.path.basename(tmpl_bw)[:-9]
        with zipfile.ZipFile(io.BytesIO(traw[zidx:])) as zf:
            state_entries = [n for n in zf.namelist() if n.endswith(".clap-preset")]
            if not state_entries:
                fail("No .clap-preset in template")
            orig_state_uuid = os.path.basename(state_entries[0]).split(".", 1)[0].encode("ascii")

    mutated_h2p, changed_count, _mutated_text = mutate_h2p(h2p_raw, amount)
    if changed_count == 0:
        fail("No mutable params")

    base_name = sanitize_filename(MUTATED_SUFFIX_RE.sub("", preset_name).strip()) or "Preset"
    out_dir = os.path.join(zl3_root, "_Mutated")
    os.makedirs(out_dir, exist_ok=True)
    new_stem = next_mutated_stem(out_dir, base_name)

    h2p_norm = mutated_h2p.replace(b"\r\n", b"\n")
    if not h2p_norm.endswith(b"\n"):
        h2p_norm += b"\n"
    clap_state = (
        b"clap\x00\x00\x00\x14com.u-he.Zebralette3#pgm="
        + f"{new_stem}.h2p\n".encode("utf-8")
        + h2p_norm
        + b"\x00\x00"
    )

    write_mutated_bwpreset_from_source(
        bw_header, orig_state_uuid, ".clap-preset", source_stem, new_stem,
        out_dir, clap_state, amount, preset_name, changed_count, ["zebralette3"],
    )


def mutate_native_zebrahz(presets_dir: str, preset_name: str, amount: str) -> None:
    """Mutate a native ZebraHZ CLAP .bwpreset."""
    zhz_root = os.path.join(presets_dir, "ZebraHZ")
    matched_bw = find_bwpreset([zhz_root], preset_name)

    h2p_raw = None
    bw_header = None
    orig_state_uuid: bytes | None = None
    source_stem = ""

    if matched_bw:
        with open(matched_bw, "rb") as f:
            raw = f.read()
        zip_idx = raw.find(b"PK\x03\x04")
        if zip_idx != -1:
            bw_header = raw[:zip_idx]
            source_stem = os.path.basename(matched_bw)[:-9]
            try:
                with zipfile.ZipFile(io.BytesIO(raw[zip_idx:])) as zf:
                    state_entries = [n for n in zf.namelist() if n.endswith(".clap-preset")]
                    if state_entries:
                        orig_state_uuid = os.path.basename(state_entries[0]).split(".", 1)[0].encode("ascii")
                        payload = zf.read(state_entries[0])
                        am_m = re.search(rb"#AM=Zebra(?:HZ|2)\b", payload)
                        if am_m:
                            am_idx = am_m.start()
                            meta_m = re.search(rb"/\*@meta", payload, re.IGNORECASE)
                            start = meta_m.start() if (meta_m and meta_m.start() < am_idx) else am_idx
                            h2p_raw = payload[start:].rstrip(b"\x00")
            except zipfile.BadZipFile:
                pass

    if h2p_raw is None:
        matched_h2p = find_h2p_file([USER_ZEBRAHZ_ROOT, LOCAL_ZEBRAHZ_ROOT, USER_ZEBRA2_ROOT, LOCAL_ZEBRA2_ROOT], preset_name)
        if matched_h2p:
            with open(matched_h2p, "rb") as f:
                h2p_raw = f.read()

    if h2p_raw is None:
        fail(f"ZebraHZ preset not found: {preset_name}")

    if bw_header is None or orig_state_uuid is None:
        tmpl_bw = None
        if os.path.isdir(zhz_root):
            for dp, _dirs, fns in os.walk(zhz_root):
                for fn in sorted(fns):
                    if fn.lower().endswith(".bwpreset"):
                        tmpl_bw = os.path.join(dp, fn)
                        break
                if tmpl_bw:
                    break
        if not tmpl_bw:
            fail("No ZebraHZ template .bwpreset")
        with open(tmpl_bw, "rb") as f:
            traw = f.read()
        zidx = traw.find(b"PK\x03\x04")
        if zidx == -1:
            fail("Invalid ZebraHZ template")
        bw_header = traw[:zidx]
        source_stem = os.path.basename(tmpl_bw)[:-9]
        with zipfile.ZipFile(io.BytesIO(traw[zidx:])) as zf:
            state_entries = [n for n in zf.namelist() if n.endswith(".clap-preset")]
            if not state_entries:
                fail("No .clap-preset in template")
            orig_state_uuid = os.path.basename(state_entries[0]).split(".", 1)[0].encode("ascii")

    mutated_h2p, changed_count, _mutated_text = mutate_h2p(h2p_raw, amount)
    if changed_count == 0:
        fail("No mutable params")

    base_name = sanitize_filename(MUTATED_SUFFIX_RE.sub("", preset_name).strip()) or "Preset"
    out_dir = os.path.join(zhz_root, "_Mutated")
    os.makedirs(out_dir, exist_ok=True)
    new_stem = next_mutated_stem(out_dir, base_name)

    h2p_norm = mutated_h2p.replace(b"\r\n", b"\n")
    if not h2p_norm.endswith(b"\n"):
        h2p_norm += b"\n"
    clap_state = (
        b"clap\x00\x00\x00\x10com.u-he.ZebraHZ#pgm="
        + f"{new_stem}.h2p\n".encode("utf-8")
        + h2p_norm
        + b"\x00\x00"
    )

    write_mutated_bwpreset_from_source(
        bw_header, orig_state_uuid, ".clap-preset", source_stem, new_stem,
        out_dir, clap_state, amount, preset_name, changed_count, ["zebrahz"],
    )


def mutate_native_diva(presets_dir: str, preset_name: str, amount: str) -> None:
    """Mutate a native Diva CLAP .bwpreset."""
    diva_root = os.path.join(presets_dir, "Diva")
    matched_bw = find_bwpreset([diva_root], preset_name)

    h2p_raw = None
    bw_header = None
    orig_state_uuid: bytes | None = None
    source_stem = ""

    if matched_bw:
        with open(matched_bw, "rb") as f:
            raw = f.read()
        zip_idx = raw.find(b"PK\x03\x04")
        if zip_idx != -1:
            bw_header = raw[:zip_idx]
            source_stem = os.path.basename(matched_bw)[:-9]
            try:
                with zipfile.ZipFile(io.BytesIO(raw[zip_idx:])) as zf:
                    state_entries = [n for n in zf.namelist() if n.endswith(".clap-preset")]
                    if state_entries:
                        orig_state_uuid = os.path.basename(state_entries[0]).split(".", 1)[0].encode("ascii")
                        payload = zf.read(state_entries[0])
                        am_m = re.search(rb"#AM=Diva\b", payload)
                        if am_m:
                            am_idx = am_m.start()
                            meta_m = re.search(rb"/\*@meta", payload, re.IGNORECASE)
                            start = meta_m.start() if (meta_m and meta_m.start() < am_idx) else am_idx
                            h2p_raw = payload[start:].rstrip(b"\x00")
            except zipfile.BadZipFile:
                pass

    if h2p_raw is None:
        matched_h2p = find_h2p_file([USER_DIVA_ROOT, LOCAL_DIVA_ROOT], preset_name)
        if matched_h2p:
            with open(matched_h2p, "rb") as f:
                h2p_raw = f.read()

    if h2p_raw is None:
        fail(f"Diva preset not found: {preset_name}")

    if bw_header is None or orig_state_uuid is None:
        tmpl_bw = None
        if os.path.isdir(diva_root):
            for dp, _dirs, fns in os.walk(diva_root):
                for fn in sorted(fns):
                    if fn.lower().endswith(".bwpreset"):
                        tmpl_bw = os.path.join(dp, fn)
                        break
                if tmpl_bw:
                    break
        if not tmpl_bw:
            fail("No Diva template .bwpreset")
        with open(tmpl_bw, "rb") as f:
            traw = f.read()
        zidx = traw.find(b"PK\x03\x04")
        if zidx == -1:
            fail("Invalid Diva template")
        bw_header = traw[:zidx]
        source_stem = os.path.basename(tmpl_bw)[:-9]
        with zipfile.ZipFile(io.BytesIO(traw[zidx:])) as zf:
            state_entries = [n for n in zf.namelist() if n.endswith(".clap-preset")]
            if not state_entries:
                fail("No .clap-preset in template")
            orig_state_uuid = os.path.basename(state_entries[0]).split(".", 1)[0].encode("ascii")

    mutated_h2p, changed_count, _mutated_text = mutate_h2p(h2p_raw, amount, synth="diva")
    if changed_count == 0:
        fail("No mutable params")

    base_name = sanitize_filename(MUTATED_SUFFIX_RE.sub("", preset_name).strip()) or "Preset"
    out_dir = os.path.join(diva_root, "_Mutated")
    os.makedirs(out_dir, exist_ok=True)
    new_stem = next_mutated_stem(out_dir, base_name)

    h2p_norm = mutated_h2p.replace(b"\r\n", b"\n")
    if not h2p_norm.endswith(b"\n"):
        h2p_norm += b"\n"
    clap_state = (
        b"clap\x00\x00\x00\rcom.u-he.Diva#pgm="
        + f"{new_stem}.h2p\n".encode("utf-8")
        + h2p_norm
        + b"\x00\x00"
    )

    write_mutated_bwpreset_from_source(
        bw_header, orig_state_uuid, ".clap-preset", source_stem, new_stem,
        out_dir, clap_state, amount, preset_name, changed_count, ["diva"],
    )


def mutate_native_hive(presets_dir: str, preset_name: str, amount: str) -> None:
    """Mutate a native Hive CLAP .bwpreset."""
    hive_root = os.path.join(presets_dir, "Hive")
    matched_bw = find_bwpreset([hive_root], preset_name)

    h2p_raw = None
    bw_header = None
    orig_state_uuid: bytes | None = None
    source_stem = ""

    if matched_bw:
        with open(matched_bw, "rb") as f:
            raw = f.read()
        zip_idx = raw.find(b"PK\x03\x04")
        if zip_idx != -1:
            bw_header = raw[:zip_idx]
            source_stem = os.path.basename(matched_bw)[:-9]
            try:
                with zipfile.ZipFile(io.BytesIO(raw[zip_idx:])) as zf:
                    state_entries = [n for n in zf.namelist() if n.endswith(".clap-preset")]
                    if state_entries:
                        orig_state_uuid = os.path.basename(state_entries[0]).split(".", 1)[0].encode("ascii")
                        payload = zf.read(state_entries[0])
                        am_m = re.search(rb"#AM=Hive\b", payload)
                        if am_m:
                            am_idx = am_m.start()
                            meta_m = re.search(rb"/\*@meta", payload, re.IGNORECASE)
                            start = meta_m.start() if (meta_m and meta_m.start() < am_idx) else am_idx
                            h2p_raw = payload[start:].rstrip(b"\x00")
            except zipfile.BadZipFile:
                pass

    if h2p_raw is None:
        matched_h2p = find_h2p_file([USER_HIVE_ROOT, LOCAL_HIVE_ROOT], preset_name)
        if matched_h2p:
            with open(matched_h2p, "rb") as f:
                h2p_raw = f.read()

    if h2p_raw is None:
        fail(f"Hive preset not found: {preset_name}")

    if bw_header is None or orig_state_uuid is None:
        tmpl_bw = None
        if os.path.isdir(hive_root):
            for dp, _dirs, fns in os.walk(hive_root):
                for fn in sorted(fns):
                    if fn.lower().endswith(".bwpreset"):
                        tmpl_bw = os.path.join(dp, fn)
                        break
                if tmpl_bw:
                    break
        if not tmpl_bw:
            fail("No Hive template .bwpreset")
        with open(tmpl_bw, "rb") as f:
            traw = f.read()
        zidx = traw.find(b"PK\x03\x04")
        if zidx == -1:
            fail("Invalid Hive template")
        bw_header = traw[:zidx]
        source_stem = os.path.basename(tmpl_bw)[:-9]
        with zipfile.ZipFile(io.BytesIO(traw[zidx:])) as zf:
            state_entries = [n for n in zf.namelist() if n.endswith(".clap-preset")]
            if not state_entries:
                fail("No .clap-preset in template")
            orig_state_uuid = os.path.basename(state_entries[0]).split(".", 1)[0].encode("ascii")

    mutated_h2p, changed_count, _mutated_text = mutate_h2p(h2p_raw, amount, synth="hive")
    if changed_count == 0:
        fail("No mutable params")

    base_name = sanitize_filename(MUTATED_SUFFIX_RE.sub("", preset_name).strip()) or "Preset"
    out_dir = os.path.join(hive_root, "_Mutated")
    os.makedirs(out_dir, exist_ok=True)
    new_stem = next_mutated_stem(out_dir, base_name)

    h2p_norm = mutated_h2p.replace(b"\r\n", b"\n")
    if not h2p_norm.endswith(b"\n"):
        h2p_norm += b"\n"
    clap_state = (
        b"clap\x00\x00\x00\rcom.u-he.Hive#pgm="
        + f"{new_stem}.h2p\n".encode("utf-8")
        + h2p_norm
        + b"\x00\x00"
    )

    write_mutated_bwpreset_from_source(
        bw_header, orig_state_uuid, ".clap-preset", source_stem, new_stem,
        out_dir, clap_state, amount, preset_name, changed_count, ["hive"],
    )


def mutate_native_repro(presets_dir: str, preset_name: str, amount: str, is_repro5: bool) -> None:
    """Mutate a native Repro-1 or Repro-5 CLAP .bwpreset."""
    folder = "Repro-5" if is_repro5 else "Repro-1"
    am_tag = b"#AM=Repro-5" if is_repro5 else b"#AM=Repro-1"
    plugin_id = b"com.u-he.Repro-5" if is_repro5 else b"com.u-he.Repro-1"
    synth_key = "repro5" if is_repro5 else "repro1"
    tag = "repro-5" if is_repro5 else "repro-1"
    h2p_roots = [USER_REPRO5_ROOT, LOCAL_REPRO5_ROOT] if is_repro5 else [USER_REPRO1_ROOT, LOCAL_REPRO1_ROOT]

    repro_root = os.path.join(presets_dir, folder)
    matched_bw = find_bwpreset([repro_root], preset_name)

    h2p_raw = None
    bw_header = None
    orig_state_uuid: bytes | None = None
    source_stem = ""

    if matched_bw:
        with open(matched_bw, "rb") as f:
            raw = f.read()
        zip_idx = raw.find(b"PK\x03\x04")
        if zip_idx != -1:
            bw_header = raw[:zip_idx]
            source_stem = os.path.basename(matched_bw)[:-9]
            try:
                with zipfile.ZipFile(io.BytesIO(raw[zip_idx:])) as zf:
                    state_entries = [n for n in zf.namelist() if n.endswith(".clap-preset")]
                    if state_entries:
                        orig_state_uuid = os.path.basename(state_entries[0]).split(".", 1)[0].encode("ascii")
                        payload = zf.read(state_entries[0])
                        am_m = re.search(re.escape(am_tag) + rb"\b", payload)
                        if am_m:
                            am_idx = am_m.start()
                            meta_m = re.search(rb"/\*@meta", payload, re.IGNORECASE)
                            start = meta_m.start() if (meta_m and meta_m.start() < am_idx) else am_idx
                            h2p_raw = payload[start:].rstrip(b"\x00")
            except zipfile.BadZipFile:
                pass

    if h2p_raw is None:
        matched_h2p = find_h2p_file(h2p_roots, preset_name)
        if matched_h2p:
            with open(matched_h2p, "rb") as f:
                h2p_raw = f.read()

    if h2p_raw is None:
        fail(f"{folder} preset not found: {preset_name}")

    if bw_header is None or orig_state_uuid is None:
        tmpl_bw = None
        if os.path.isdir(repro_root):
            for dp, _dirs, fns in os.walk(repro_root):
                for fn in sorted(fns):
                    if fn.lower().endswith(".bwpreset"):
                        tmpl_bw = os.path.join(dp, fn)
                        break
                if tmpl_bw:
                    break
        if not tmpl_bw:
            fail(f"No {folder} template .bwpreset")
        with open(tmpl_bw, "rb") as f:
            traw = f.read()
        zidx = traw.find(b"PK\x03\x04")
        if zidx == -1:
            fail(f"Invalid {folder} template")
        bw_header = traw[:zidx]
        source_stem = os.path.basename(tmpl_bw)[:-9]
        with zipfile.ZipFile(io.BytesIO(traw[zidx:])) as zf:
            state_entries = [n for n in zf.namelist() if n.endswith(".clap-preset")]
            if not state_entries:
                fail("No .clap-preset in template")
            orig_state_uuid = os.path.basename(state_entries[0]).split(".", 1)[0].encode("ascii")

    mutated_h2p, changed_count, _mutated_text = mutate_h2p(h2p_raw, amount, synth=synth_key)
    if changed_count == 0:
        fail("No mutable params")

    base_name = sanitize_filename(MUTATED_SUFFIX_RE.sub("", preset_name).strip()) or "Preset"
    out_dir = os.path.join(repro_root, "_Mutated")
    os.makedirs(out_dir, exist_ok=True)
    new_stem = next_mutated_stem(out_dir, base_name)

    h2p_norm = mutated_h2p.replace(b"\r\n", b"\n")
    if not h2p_norm.endswith(b"\n"):
        h2p_norm += b"\n"
    clap_state = (
        b"clap\x00\x00\x00\x10"
        + plugin_id
        + b"#pgm="
        + f"{new_stem}.h2p\n".encode("utf-8")
        + h2p_norm
        + b"\x00\x00"
    )

    write_mutated_bwpreset_from_source(
        bw_header, orig_state_uuid, ".clap-preset", source_stem, new_stem,
        out_dir, clap_state, amount, preset_name, changed_count, [tag],
    )


def main() -> None:
    parser = argparse.ArgumentParser(description="Deep synth preset mutator")
    parser.add_argument("--synth", required=True)
    parser.add_argument("--preset", required=True)
    parser.add_argument("--presets-dir", required=True)
    parser.add_argument("--amount", default="medium", choices=["subtle", "medium", "wild"])
    args = parser.parse_args()

    synth_lower = args.synth.strip().lower()
    is_ctrl_e = "ctrl-e" in synth_lower or "ctrle" in synth_lower
    is_zebralette3 = "zebralette3" in synth_lower or "zebralette 3" in synth_lower
    is_zebrahz = "zebrahz" in synth_lower or "zebra hz" in synth_lower
    is_diva = "diva" in synth_lower
    is_hive = "hive" in synth_lower
    is_repro1 = "repro-1" in synth_lower or "repro 1" in synth_lower or "repro1" in synth_lower
    is_repro5 = "repro-5" in synth_lower or "repro 5" in synth_lower or "repro5" in synth_lower
    is_zebra3 = not is_zebralette3 and not is_zebrahz and ("zebra3" in synth_lower or "zebra 3" in synth_lower)
    is_noisy2 = "noisy2" in synth_lower or "noisy 2" in synth_lower
    is_phaseplant = "phaseplant" in synth_lower or "phase plant" in synth_lower
    if not (is_ctrl_e or is_zebralette3 or is_zebrahz or is_diva or is_hive or is_repro1 or is_repro5 or is_zebra3 or is_noisy2 or is_phaseplant):
        fail(f"Unsupported synth: {args.synth}")

    preset_name = args.preset.strip()
    if preset_name.lower().endswith(".bwpreset"):
        preset_name = preset_name[:-9]
    if preset_name.lower().endswith(".h2p"):
        preset_name = preset_name[:-4]
    if not preset_name:
        fail("No preset name")

    presets_dir = os.path.abspath(args.presets_dir)
    if is_ctrl_e:
        mutate_ctrl_e(presets_dir, preset_name, args.amount)
        return
    if is_zebralette3:
        mutate_native_zebralette3(presets_dir, preset_name, args.amount)
        return
    if is_zebrahz:
        mutate_native_zebrahz(presets_dir, preset_name, args.amount)
        return
    if is_diva:
        mutate_native_diva(presets_dir, preset_name, args.amount)
        return
    if is_hive:
        mutate_native_hive(presets_dir, preset_name, args.amount)
        return
    if is_repro1:
        mutate_native_repro(presets_dir, preset_name, args.amount, is_repro5=False)
        return
    if is_repro5:
        mutate_native_repro(presets_dir, preset_name, args.amount, is_repro5=True)
        return
    if is_noisy2:
        mutate_native_noisy2(presets_dir, preset_name, args.amount)
        return
    if is_phaseplant:
        mutate_native_phaseplant(presets_dir, preset_name, args.amount)
        return
    zebra_search_roots = [
        os.path.join(presets_dir, "Zebra3"),
        os.path.join(presets_dir, "Ctrl-E", "Zebra3"),
    ]

    h2p_raw = None
    bw_header_tmpl = None
    tmpl_stem = "Nylonics"
    tmpl_state_uuid: bytes | None = None
    orig_tags = ""

    matched_bw = find_bwpreset(zebra_search_roots, preset_name)
    if matched_bw:
        extracted = extract_h2p_from_bwpreset(matched_bw)
        if extracted:
            h2p_raw, matched_header, orig_tags, tmpl_state_uuid = extracted
            bw_header_tmpl = matched_header
            tmpl_stem = os.path.basename(matched_bw)[:-9]

    if h2p_raw is None:
        matched_h2p = find_h2p_file([USER_ZEBRA3_ROOT, LOCAL_ZEBRA3_ROOT], preset_name)
        if matched_h2p:
            with open(matched_h2p, "rb") as f:
                h2p_raw = f.read()

    if h2p_raw is None:
        fail(f"Preset not found: {preset_name}")

    # Prefer Nylonics.bwpreset template if available, else matched preset header
    nylonics_path = os.path.join(presets_dir, "Zebra3", "Nylonics.bwpreset")
    if os.path.isfile(nylonics_path):
        with open(nylonics_path, "rb") as f:
            ndata = f.read()
        zidx = ndata.find(b"PK\x03\x04")
        if zidx != -1:
            bw_header_tmpl = ndata[:zidx]
            tmpl_stem = "Nylonics"
            tmpl_state_uuid = TEMPLATE_MARKER_UUID

    if bw_header_tmpl is None:
        fail("No Zebra3 template .bwpreset")

    mutated_h2p, changed_count, mutated_text = mutate_h2p(h2p_raw, args.amount)
    if changed_count == 0:
        fail("No mutable params")

    categories, features, character = parse_h2p_meta(mutated_text)
    primary_cat = categories[0] if categories else "Synth"

    tag_tokens = ["mutated", "zebra3"]
    seen = set(tag_tokens)
    for tok in orig_tags.split():
        tl = tok.lower()
        if tl not in seen and not re.fullmatch(r"fav-[1-7]", tl):
            seen.add(tl)
            tag_tokens.append(tl)
    for raw in categories + features + character:
        tl = raw.lower().replace(" ", "-")
        if tl and tl not in seen:
            seen.add(tl)
            tag_tokens.append(tl)
    tags_str = " ".join(tag_tokens)

    base_name = sanitize_filename(MUTATED_SUFFIX_RE.sub("", preset_name).strip()) or "Preset"
    out_dir = os.path.join(presets_dir, "Zebra3", "_Mutated")
    os.makedirs(out_dir, exist_ok=True)
    new_stem = next_mutated_stem(out_dir, base_name)
    out_path = os.path.join(out_dir, f"{new_stem}.bwpreset")

    comment = f"Mutated ({args.amount}) from {preset_name} ({changed_count} params)"
    bw_bytes = build_zebra3_bwpreset(
        bw_header_tmpl,
        tmpl_stem,
        tmpl_state_uuid,
        mutated_h2p,
        new_stem,
        "Mutate",
        comment,
        primary_cat,
        tags_str,
    )

    with open(out_path, "wb") as f:
        f.write(bw_bytes)

    prune_old_mutations(out_dir, KEEP_MAX_MUTATED)

    print(json.dumps({
        "ok": True,
        "presetName": new_stem,
        "path": out_path,
        "changed": changed_count,
    }))


if __name__ == "__main__":
    main()
