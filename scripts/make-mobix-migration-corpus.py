#!/usr/bin/env python3
"""Generate the deterministic `.mobix` v1 migration golden corpus.

Writes 5 synthetic v1 archives, `README.md`, and `checksums.sha256` under
`mobix-core/src/test/resources/fixtures/mobix-v1-migration/`.
Dependency-free and byte-deterministic (fixed ZIP timestamps, Unix create_system,
mode 0644, compact JSON preserving insertion order).

Usage:
    python3 scripts/make-mobix-migration-corpus.py
    python3 scripts/make-mobix-migration-corpus.py --check
"""

from __future__ import annotations

import argparse
import base64
import hashlib
import io
import json
import os
import sys
import zipfile

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
OUT = os.path.join(
    ROOT, "mobix-core", "src", "test", "resources", "fixtures", "mobix-v1-migration"
)

MIMETYPE = b"application/vnd.mobixournal+zip"
FIXED_TIME = (1980, 1, 1, 0, 0, 0)
CREATED = 1_775_952_000_000
EDITED = 1_776_038_400_000

PNG_1X1 = base64.b64decode(
    "iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAYAAAAfFcSJAAAADUlEQVR42mP8z8BQDwAEhQGAhKmMIQAAAABJRU5ErkJggg=="
)
MINI_PDF = (
    b"%PDF-1.4\n1 0 obj<</Type/Catalog/Pages 2 0 R>>endobj\n"
    b"2 0 obj<</Type/Pages/Count 1/Kids[3 0 R]>>endobj\n"
    b"3 0 obj<</Type/Page/Parent 2 0 R/MediaBox[0 0 200 200]>>endobj\n"
    b"xref\n0 4\n0000000000 65535 f \n0000000009 00000 n \n"
    b"0000000056 00000 n \n0000000111 00000 n \n"
    b"trailer<</Size 4/Root 1 0 R>>\nstartxref\n178\n%%EOF\n"
)
MINI_OGG = b"OggS\x00\x02\x00\x00\x00\x00\x00\x00\x00\x00synthetic-opus-audio-fixture"


def j(value) -> bytes:
    return json.dumps(value, ensure_ascii=False, separators=(",", ":")).encode("utf-8")


def sha(data: bytes) -> str:
    return hashlib.sha256(data).hexdigest()


def build_zip_bytes(entries: list[tuple[str, bytes]]) -> bytes:
    buf = io.BytesIO()
    with zipfile.ZipFile(buf, "w") as archive:
        info = zipfile.ZipInfo("mimetype", date_time=FIXED_TIME)
        info.compress_type = zipfile.ZIP_STORED
        info.create_system = 3
        info.external_attr = 0o644 << 16
        archive.writestr(info, MIMETYPE)
        for name, data in entries:
            info = zipfile.ZipInfo(name, date_time=FIXED_TIME)
            info.compress_type = zipfile.ZIP_DEFLATED
            info.create_system = 3
            info.external_attr = 0o644 << 16
            archive.writestr(info, data)
    return buf.getvalue()


def solid_bg() -> dict:
    return {"type": "solid", "color": "#ffffffff", "style": "ruled"}


def stroke_with_telemetry(element_id: str) -> dict:
    return {
        "type": "stroke",
        "id": element_id,
        "tool": "PEN",
        "color": "#1a237eff",
        "lineStyle": "PLAIN",
        "capStyle": "round",
        "bounds": {"left": 10.0, "top": 18.0, "right": 62.0, "bottom": 34.0},
        "points": [
            {"x": 10.0, "y": 20.0, "width": 1.4, "pressure": 0.45, "tilt": 0.12, "azimuth": 1.2, "dtMs": 0},
            {"x": 36.0, "y": 26.0, "width": 1.9, "pressure": 0.72, "tilt": 0.15, "azimuth": 1.25, "dtMs": 14},
            {"x": 62.0, "y": 32.0, "width": 1.2, "pressure": 0.38, "tilt": 0.10, "azimuth": 1.18, "dtMs": 28},
        ],
    }


def make_01_baseline_ink() -> bytes:
    page_bytes = j(
        {
            "widthPt": 595.28,
            "heightPt": 841.89,
            "background": solid_bg(),
            "layers": [{"name": "Ink", "elements": [stroke_with_telemetry("stk_mig_01")]}],
        }
    )
    manifest = {
        "formatVersion": 1,
        "minAppVersion": "2.0.0",
        "documentId": "11111111-1111-4111-8111-111111111101",
        "canvasMode": "PAGINATED",
        "created": CREATED,
        "modified": EDITED,
        "title": "Baseline ink migration fixture",
        "pages": [{"id": "pg_01", "entry": "pages/page_00001.json", "sha256": sha(page_bytes)}],
    }
    canvas = {
        "mode": "PAGINATED",
        "widthPt": 595.28,
        "heightPt": 841.89,
        "chunkSizePt": 1024.0,
        "origin": {"xPt": 0.0, "yPt": 0.0},
    }
    return build_zip_bytes(
        [
            ("manifest.json", j(manifest)),
            ("canvas.json", j(canvas)),
            ("pages/page_00001.json", page_bytes),
        ]
    )


def make_02_assets_and_unknowns() -> bytes:
    img_entry = f"assets/img_{sha(PNG_1X1)}.png"
    pdf_entry = f"assets/img_{sha(MINI_PDF)}.pdf"
    aud_entry = f"assets/aud_{sha(MINI_OGG)}.ogg"
    future_bin = b"\x00\x01FUTURE-BLOB-V9\xff"

    unknown_stroke = stroke_with_telemetry("stk_mig_02")
    unknown_stroke["futureStrokeKey"] = {"nested": [1, True, "keep"]}
    unknown_stroke["audioRef"] = {"assetId": aud_entry, "filename": "clip.ogg"}
    unknown_stroke["attrs"] = {"ts": "1234", "fn": "clip.ogg"}

    raw_el = {
        "type": "raw",
        "tag": "futureWidget",
        "attrs": {"version": "9"},
        "body": "<data>opaque</data>",
    }
    img_el = {
        "type": "image",
        "id": "img_mig_02",
        "bounds": {"left": 40.0, "top": 40.0, "right": 140.0, "bottom": 120.0},
        "asset": img_entry,
    }
    page_bytes = j(
        {
            "widthPt": 595.28,
            "heightPt": 841.89,
            "background": {
                "type": "pdf",
                "domain": "absolute",
                "filename": "source.pdf",
                "pageNo": 0,
                "asset": pdf_entry,
            },
            "layers": [{"name": "Mixed", "elements": [unknown_stroke, img_el, raw_el]}],
        }
    )
    manifest = {
        "formatVersion": 1,
        "minAppVersion": "2.0.0",
        "documentId": "11111111-1111-4111-8111-111111111102",
        "canvasMode": "PAGINATED",
        "created": CREATED,
        "modified": EDITED,
        "title": "Assets and unknowns fixture",
        "pages": [
            {
                "id": "pg_01",
                "entry": "pages/page_00001.json",
                "sha256": sha(page_bytes),
                "futurePartKey": "keep-part-extra",
            }
        ],
        "futureManifestKey": {"order": ["z", "a"]},
    }
    canvas = {
        "mode": "PAGINATED",
        "widthPt": 595.28,
        "heightPt": 841.89,
        "chunkSizePt": 1024.0,
        "origin": {"xPt": 0.0, "yPt": 0.0},
    }
    return build_zip_bytes(
        [
            ("manifest.json", j(manifest)),
            ("canvas.json", j(canvas)),
            ("pages/page_00001.json", page_bytes),
            (img_entry, PNG_1X1),
            (pdf_entry, MINI_PDF),
            (aud_entry, MINI_OGG),
            ("future/thing.bin", future_bin),
        ]
    )


def make_03_chunked_board() -> bytes:
    chunk_neg = j(
        {
            "widthPt": 1024.0,
            "heightPt": 1024.0,
            "background": solid_bg(),
            "layers": [{"elements": [stroke_with_telemetry("stk_chk_neg")]}],
        }
    )
    chunk_pos = j(
        {
            "widthPt": 1024.0,
            "heightPt": 1024.0,
            "background": solid_bg(),
            "layers": [{"elements": [stroke_with_telemetry("stk_chk_pos")]}],
        }
    )
    manifest = {
        "formatVersion": 1,
        "minAppVersion": "2.0.0",
        "documentId": "11111111-1111-4111-8111-111111111103",
        "canvasMode": "INFINITE_2D",
        "created": CREATED,
        "modified": EDITED,
        "title": "Chunked board migration fixture",
        "chunks": [
            {"id": "chk_m1_m2", "entry": "chunks/chunk_-1_-2.json", "sha256": sha(chunk_neg)},
            {"id": "chk_0_1", "entry": "chunks/chunk_0_1.json", "sha256": sha(chunk_pos)},
        ],
    }
    canvas = {
        "mode": "INFINITE_2D",
        "widthPt": 0.0,
        "heightPt": 0.0,
        "chunkSizePt": 1024.0,
        "origin": {"xPt": -128.0, "yPt": 64.0},
        "futureCanvasFlag": "keep-canvas-extra",
    }
    return build_zip_bytes(
        [
            ("manifest.json", j(manifest)),
            ("canvas.json", j(canvas)),
            ("chunks/chunk_-1_-2.json", chunk_neg),
            ("chunks/chunk_0_1.json", chunk_pos),
        ]
    )


def make_04_capabilities_mixed() -> bytes:
    page_bytes = j(
        {
            "widthPt": 595.28,
            "heightPt": 841.89,
            "background": solid_bg(),
            "layers": [{"elements": [stroke_with_telemetry("stk_mig_04")]}],
        }
    )
    manifest = {
        "formatVersion": 1,
        "minAppVersion": "2.0.0",
        "documentId": "11111111-1111-4111-8111-111111111104",
        "canvasMode": "PAGINATED",
        "created": CREATED,
        "modified": EDITED,
        "title": "Capabilities and outline fixture",
        "requiredCapabilities": ["example.org/stem.ink:1"],
        "optionalCapabilities": ["example.org/future-note:2"],
        "outline": {
            "version": 1,
            "nodes": [
                {
                    "id": "out_1",
                    "title": "Chapter 1",
                    "target": {"page": "pg_01"},
                    "children": [],
                    "futureNodeExtra": "keep-node",
                }
            ],
            "futureOutlineExtra": "keep-outline",
        },
        "pages": [{"id": "pg_01", "entry": "pages/page_00001.json", "sha256": sha(page_bytes)}],
    }
    canvas = {
        "mode": "PAGINATED",
        "widthPt": 595.28,
        "heightPt": 841.89,
        "chunkSizePt": 1024.0,
        "origin": {"xPt": 0.0, "yPt": 0.0},
    }
    return build_zip_bytes(
        [
            ("manifest.json", j(manifest)),
            ("canvas.json", j(canvas)),
            ("pages/page_00001.json", page_bytes),
        ]
    )


def make_05_read_only_higher_min_app() -> bytes:
    page_bytes = j(
        {
            "widthPt": 595.28,
            "heightPt": 841.89,
            "background": solid_bg(),
            "layers": [{"elements": [stroke_with_telemetry("stk_mig_05")]}],
        }
    )
    manifest = {
        "formatVersion": 1,
        "minAppVersion": "99.0.0",
        "documentId": "11111111-1111-4111-8111-111111111105",
        "canvasMode": "PAGINATED",
        "created": CREATED,
        "modified": EDITED,
        "title": "Higher minAppVersion read-only fixture",
        "requiredCapabilities": ["example.org/future-required:9"],
        "pages": [{"id": "pg_01", "entry": "pages/page_00001.json", "sha256": sha(page_bytes)}],
    }
    canvas = {
        "mode": "PAGINATED",
        "widthPt": 595.28,
        "heightPt": 841.89,
        "chunkSizePt": 1024.0,
        "origin": {"xPt": 0.0, "yPt": 0.0},
    }
    return build_zip_bytes(
        [
            ("manifest.json", j(manifest)),
            ("canvas.json", j(canvas)),
            ("pages/page_00001.json", page_bytes),
        ]
    )


def build_readme() -> bytes:
    text = """# `.mobix` v1 migration golden corpus

Deterministic v1 archives generated by `scripts/make-mobix-migration-corpus.py`
and verified by `MobixGoldenMigrationTest`. Kept separate from
`fixtures/mobix-v1/` and `spec/corpus-verdicts.csv` so future migrations can
be proved against fixed v1 baselines without altering conformance fixtures.

| Fixture | Covers |
|---|---|
| `01-v1-baseline-ink.mobix` | Minimal paginated v1 with stroke telemetry and `canvas.json` |
| `02-v1-assets-and-unknowns.mobix` | Bundled image/PDF/audio, `manifest.extra`, `part.extra`, `RawElement`, unknown element fields, and `future/thing.bin` |
| `03-v1-chunked-board.mobix` | `INFINITE_2D` chunked board with negative chunk coords and `canvas.extra` |
| `04-v1-capabilities-mixed.mobix` | `requiredCapabilities`, `optionalCapabilities`, and `outline` with extra fields |
| `05-v1-read-only-higher-min-app.mobix` | `minAppVersion = "99.0.0"` and unknown required capability |

Regenerate or check drift:

```sh
python3 scripts/make-mobix-migration-corpus.py
python3 scripts/make-mobix-migration-corpus.py --check
```
"""
    return text.encode("utf-8")


def generate_all() -> dict[str, bytes]:
    fixtures = {
        "01-v1-baseline-ink.mobix": make_01_baseline_ink(),
        "02-v1-assets-and-unknowns.mobix": make_02_assets_and_unknowns(),
        "03-v1-chunked-board.mobix": make_03_chunked_board(),
        "04-v1-capabilities-mixed.mobix": make_04_capabilities_mixed(),
        "05-v1-read-only-higher-min-app.mobix": make_05_read_only_higher_min_app(),
    }
    checksum_lines = [f"{sha(fixtures[name])}  {name}" for name in sorted(fixtures)]
    files = dict(fixtures)
    files["README.md"] = build_readme()
    files["checksums.sha256"] = ("\n".join(checksum_lines) + "\n").encode("utf-8")
    return files


def main() -> int:
    parser = argparse.ArgumentParser(description="Generate or check the v1 migration corpus.")
    parser.add_argument("--check", action="store_true", help="Verify existing files match generated bytes.")
    args = parser.parse_args()

    expected = generate_all()
    if args.check:
        mismatches = []
        for name, data in sorted(expected.items()):
            path = os.path.join(OUT, name)
            if not os.path.isfile(path):
                mismatches.append(f"missing {name}")
                continue
            with open(path, "rb") as fh:
                actual = fh.read()
            if actual != data:
                mismatches.append(f"changed {name}")
        if mismatches:
            print("Migration corpus drift detected:", ", ".join(mismatches), file=sys.stderr)
            return 1
        print(f"ok — {len(expected)} migration corpus files match deterministically")
        return 0

    os.makedirs(OUT, exist_ok=True)
    for name, data in sorted(expected.items()):
        path = os.path.join(OUT, name)
        with open(path, "wb") as fh:
            fh.write(data)
        print(f"wrote {os.path.relpath(path, ROOT)}")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
