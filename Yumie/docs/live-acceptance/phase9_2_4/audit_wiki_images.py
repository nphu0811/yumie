#!/usr/bin/env python3
"""
Phase 9.2.4 — Read-only Audit of all 100 Wiki recipe images in Yumie Cloud snapshot.
Checks HTTP status (with redirect chain + bounded retries), Content-Type, real PIL image
decode, resolution, and produces contact sheets for visual dish accuracy verification.
Outputs reports to Yumie/docs/live-acceptance/phase9_2_4/ and heavy image caches/contact sheets
to the scratch folder outside the repository.
"""

import io
import json
import os
import re
import ssl
import time
import urllib.error
import urllib.parse
import urllib.request
from pathlib import Path
from PIL import Image, ImageDraw, ImageFont

SNAPSHOT_PATH = Path(__file__).with_name("cloud_wiki_recipes_snapshot.json")
OUT_JSON = Path(__file__).with_name("wiki_audit_results.json")
OUT_MD = Path(__file__).with_name("wiki_audit_results.md")
SCRATCH_DIR = Path(
    r"C:\Users\admin\.gemini\antigravity\brain\aefcc5cb-11c6-4f83-a52a-c4c8c2a266fa\scratch\phase9_2_4"
)
ORIGINALS_DIR = SCRATCH_DIR / "originals"
THUMBS_DIR = SCRATCH_DIR / "thumbs_current"
SHEETS_DIR = SCRATCH_DIR / "contact_sheets"

USER_AGENT = "YumieWikiAudit/1.0 (https://yumie.example; academic-android-project) Python-urllib/3"
TIMEOUT_SEC = 18
MAX_RETRIES = 3


class RedirectRecorder(urllib.request.HTTPRedirectHandler):
    def __init__(self):
        self.chain = []

    def redirect_request(self, req, fp, code, msg, headers, newurl):
        self.chain.append({"code": code, "to": newurl})
        return super().redirect_request(req, fp, code, msg, headers, newurl)


def fetch_url_checked(url: str):
    redirects = []
    last_err = None
    for attempt in range(1, MAX_RETRIES + 1):
        recorder = RedirectRecorder()
        opener = urllib.request.build_opener(recorder)
        req = urllib.request.Request(
            url,
            headers={
                "User-Agent": USER_AGENT,
                "Accept": "image/avif,image/webp,image/png,image/jpeg,image/*;q=0.8,*/*;q=0.5",
            },
        )
        try:
            with opener.open(req, timeout=TIMEOUT_SEC) as resp:
                status = resp.getcode()
                final_url = resp.geturl()
                ctype = (resp.headers.get("Content-Type") or "").split(";")[0].strip().lower()
                raw = resp.read(15 * 1024 * 1024 + 1)
                return {
                    "ok": True,
                    "status": status,
                    "final_url": final_url,
                    "redirects": recorder.chain,
                    "content_type": ctype,
                    "bytes": raw,
                    "attempts": attempt,
                }
        except urllib.error.HTTPError as he:
            redirects = recorder.chain
            if he.code in (429, 500, 502, 503, 504) and attempt < MAX_RETRIES:
                retry_after = he.headers.get("Retry-After") if he.headers else None
                delay = min(5.0, float(retry_after)) if (retry_after and retry_after.isdigit()) else (1.2 * attempt)
                time.sleep(delay)
                last_err = f"HTTP_{he.code}"
                continue
            return {
                "ok": False,
                "status": he.code,
                "redirects": redirects,
                "error_class": f"HTTP_{he.code}" if he.code in (403, 404) else f"HTTP_{he.code}",
                "detail": str(he),
                "attempts": attempt,
            }
        except (urllib.error.URLError, TimeoutError, ssl.SSLError, OSError) as net_ex:
            last_err = str(net_ex)
            if attempt < MAX_RETRIES:
                time.sleep(1.0 * attempt)
                continue
            return {
                "ok": False,
                "status": None,
                "redirects": recorder.chain,
                "error_class": "NETWORK_TIMEOUT",
                "detail": last_err,
                "attempts": attempt,
            }
    return {"ok": False, "status": None, "redirects": redirects, "error_class": "NETWORK_TIMEOUT", "detail": str(last_err)}


def build_contact_sheets(valid_items):
    SHEETS_DIR.mkdir(parents=True, exist_ok=True)
    cols, rows_per_sheet = 5, 4
    per_sheet = cols * rows_per_sheet
    cell_w, cell_h = 260, 220
    for page_idx in range(0, len(valid_items), per_sheet):
        chunk = valid_items[page_idx : page_idx + per_sheet]
        sheet = Image.new("RGB", (cols * cell_w, rows_per_sheet * cell_h), (255, 249, 243))
        draw = ImageDraw.Draw(sheet)
        for i, entry in enumerate(chunk):
            r = i // cols
            c = i % cols
            x0, y0 = c * cell_w + 8, r * cell_h + 8
            thumb = Image.open(entry["thumb_path"]).convert("RGB")
            thumb.thumbnail((cell_w - 16, cell_h - 46))
            sheet.paste(thumb, (x0 + (cell_w - 16 - thumb.width) // 2, y0))
            label = f"[{entry['index']}] {entry['title']}"
            if len(label) > 32:
                label = label[:31] + "…"
            draw.text((x0, y0 + cell_h - 40), label, fill=(41, 37, 34))
        out_sheet = SHEETS_DIR / f"current_sheet_{page_idx // per_sheet + 1}.jpg"
        sheet.save(out_sheet, "JPEG", quality=85)


def main():
    ORIGINALS_DIR.mkdir(parents=True, exist_ok=True)
    THUMBS_DIR.mkdir(parents=True, exist_ok=True)
    SHEETS_DIR.mkdir(parents=True, exist_ok=True)

    snapshot = json.loads(SNAPSHOT_PATH.read_text(encoding="utf-8-sig"))
    rows = snapshot["rows"]
    results = []
    valid_for_sheets = []

    for idx, row in enumerate(rows, start=1):
        rid = row["id"]
        title = row["title"]
        url = (row.get("image_url") or "").strip()
        record = {
            "index": idx,
            "id": rid,
            "title": title,
            "category": row.get("category"),
            "ingredient_count": row.get("ingredient_count"),
            "step_count": row.get("step_count"),
            "favorite_count": row.get("favorite_count"),
            "source_url": row.get("source_url"),
            "image_url": row.get("image_url"),
            "image_source_url": row.get("image_source_url"),
            "image_license": row.get("image_license"),
            "image_author": row.get("image_author"),
        }

        if not url:
            record["audit_category"] = "EMPTY_OR_NULL"
            results.append(record)
            continue

        fetch = fetch_url_checked(url)
        time.sleep(0.15)
        record["http_status"] = fetch.get("status")
        record["redirects"] = fetch.get("redirects", [])
        record["final_url"] = fetch.get("final_url")
        record["attempts"] = fetch.get("attempts")

        if not fetch["ok"]:
            record["audit_category"] = fetch["error_class"]
            record["error_detail"] = fetch.get("detail")
            results.append(record)
            continue

        ctype = fetch["content_type"]
        raw = fetch["bytes"]
        record["content_type"] = ctype
        record["byte_size"] = len(raw)

        if not ctype.startswith("image/") or ctype == "image/svg+xml":
            record["audit_category"] = "NON_IMAGE_CONTENT"
            results.append(record)
            continue

        try:
            with Image.open(io.BytesIO(raw)) as im_verify:
                im_verify.verify()
            with Image.open(io.BytesIO(raw)) as im_load:
                im_rgb = im_load.convert("RGB")
                w, h = im_rgb.size
                fmt = (im_load.format or "").upper()
                orig_ext = {"JPEG": "jpg", "PNG": "png", "WEBP": "webp", "GIF": "gif"}.get(fmt, "img")
                (ORIGINALS_DIR / f"{rid}.{orig_ext}").write_bytes(raw)
                thumb_path = THUMBS_DIR / f"{idx:03d}_{rid}.jpg"
                thumb_copy = im_rgb.copy()
                thumb_copy.thumbnail((320, 320))
                thumb_copy.save(thumb_path, "JPEG", quality=82)
                record["width"] = w
                record["height"] = h
                record["format"] = fmt
                record["audit_category"] = "REDIRECT_VALID" if record["redirects"] else "VALID_DECODABLE"
                valid_for_sheets.append({"index": idx, "id": rid, "title": title, "thumb_path": str(thumb_path)})
        except Exception as dec_ex:
            record["audit_category"] = "DECODE_FAILED"
            record["error_detail"] = str(dec_ex)

        results.append(record)
        if idx % 10 == 0:
            print(f"Audited {idx}/{len(rows)}...")

    build_contact_sheets(valid_for_sheets)

    counts = {}
    for r in results:
        c = r["audit_category"]
        counts[c] = counts.get(c, 0) + 1

    OUT_JSON.write_text(json.dumps({"total": len(results), "summary": counts, "results": results}, ensure_ascii=False, indent=2), encoding="utf-8")

    md_lines = [
        "# Phase 9.2.4 — Audit Toàn Bộ 100 Ảnh Công Thức Wiki (Read-Only)",
        "",
        "## Tổng hợp phân loại",
        "",
        "| Phân loại | Số lượng |",
        "|---|---:|",
    ]
    for k, v in sorted(counts.items()):
        md_lines.append(f"| `{k}` | {v} |")
    md_lines.extend(["", "## Danh sách ảnh không khả dụng hoặc lỗi", "", "| # | Tên món | Category | Phân loại | HTTP | Chi tiết |", "|---:|---|---|---|---:|---|"])
    for r in results:
        if r["audit_category"] not in ("VALID_DECODABLE", "REDIRECT_VALID"):
            md_lines.append(
                f"| {r['index']} | {r['title']} | `{r['category']}` | `{r['audit_category']}` | {r.get('http_status') or '-'} | {r.get('error_detail') or (r.get('image_url') or 'null')[:80]} |"
            )
    OUT_MD.write_text("\n".join(md_lines) + "\n", encoding="utf-8")
    print("SUMMARY:", json.dumps(counts, ensure_ascii=False))


if __name__ == "__main__":
    main()
