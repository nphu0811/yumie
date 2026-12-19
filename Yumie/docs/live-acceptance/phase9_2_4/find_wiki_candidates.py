#!/usr/bin/env python3
"""
Phase 9.2.4 — Research open-license replacement images on Wikibooks, Wikipedia (vi/en),
and Wikimedia Commons for the 41 EMPTY_OR_NULL Wiki recipes.
Strictly checks license metadata (CC0 / Public Domain / CC BY / CC BY-SA), verifies PIL decode,
and builds visual contact sheets so every candidate can be visually inspected before staging.
"""

import io
import json
import re
import time
import urllib.parse
import urllib.request
from pathlib import Path
from PIL import Image, ImageDraw

AUDIT_JSON = Path(__file__).with_name("wiki_audit_results.json")
CANDIDATES_JSON = Path(__file__).with_name("wiki_image_candidates.json")
SCRATCH_DIR = Path(
    r"C:\Users\admin\.gemini\antigravity\brain\aefcc5cb-11c6-4f83-a52a-c4c8c2a266fa\scratch\phase9_2_4"
)
CAND_THUMBS = SCRATCH_DIR / "thumbs_candidates"
CAND_ORIG = SCRATCH_DIR / "candidate_originals"
CAND_SHEETS = SCRATCH_DIR / "contact_sheets"

UA = "YumieWikiAudit/1.0 (https://yumie.example; academic-android-project) Python-urllib/3"

ALLOWED_LICENSES_RE = re.compile(
    r"^(CC0|Public domain|PDM|CC[\s-]BY(?:[\s-]SA)?\s*[0-9.]+)",
    re.IGNORECASE,
)

# Curated fallback search terms (still verified via real Wikimedia Commons search + metadata + visual inspection)
EXTRA_SEARCH_TERMS = {
    "Ba chỉ kho nấm đông cô": ["thịt kho", "thit kho tau"],
    "Bò nhúng giấm": ["bò nhúng dấm", "bo nhung giam", "bo nhung dam"],
    "Bún bò chay": ["bún bò huế chay", "bun bo chay", "bun chay"],
    "Bún bung": ["bún bung", "bun bung"],
    "Bún gạo xào tôm trứng": ["bún xào", "bun gao xao", "fried rice vermicelli"],
    "Bún nước tương": ["bún nước tương", "bún chay"],
    "Bún thịt xào": ["bún thịt nướng", "bun thit xao", "bún thịt xào"],
    "Bún trộn chay": ["bún trộn chay", "bún chay"],
    "Bún xào chay": ["bún xào chay", "bún chay"],
    "Cá basa kho tộ": ["cá kho tộ", "ca kho to", "cá kho"],
    "Cá bống kho tiêu": ["cá bống kho", "cá kho tiêu", "ca bong kho"],
    "Cá hồi xào cải thìa": ["pan seared salmon bok choy", "salmon pak choi", "ca hoi"],
    "Cá nục kho cà chua": ["cá nục kho", "cá kho cà chua"],
    "Canh mướp bò viên": ["canh mướp", "luffa soup"],
    "Canh nấm đậu hũ trứng": ["tofu mushroom soup", "canh đậu hũ"],
    "Canh nghêu rau răm": ["canh nghêu", "clam soup"],
    "Canh sườn chua": ["canh chua sườn", "canh suon chua", "pork rib soup"],
    "Cao lầu chay": ["cao lầu", "cao lau"],
    "Cháo sườn": ["cháo sườn", "chao suon"],
    "Chè bưởi": ["chè bưởi", "che buoi"],
    "Cơm rang trứng": ["cơm chiên trứng", "cơm chiên", "egg fried rice"],
    "Gà xào lăn": ["gà xào lăn", "cà ri gà"],
    "Gỏi bưởi chay": ["gỏi bưởi", "goi buoi", "pomelo salad"],
    "Hoa cải xào nấm chao": ["cải thìa xào nấm", "bok choy mushroom stir fry"],
    "Khoai tây xào cà chua": ["khoai tây xào", "stir fried potato tomato"],
    "Mì xào thịt bò cải ngọt": ["mì xào bò", "mi xao bo", "beef chow mein"],
    "Mực nhồi thịt": ["mực nhồi thịt", "muc nhoi thit", "stuffed squid"],
    "Mướp xào nấm": ["mướp xào", "stir fried luffa"],
    "Nấm kho tiêu chay": ["nấm kho tiêu", "nam kho tieu"],
    "Nấm kim châm hấp nước tương": ["enoki mushroom", "steamed enoki"],
    "Nấm kim châm sốt thịt băm": ["enoki minced pork", "enoki mushroom"],
    "Phở cuốn thịt bò": ["phở cuốn", "pho cuon"],
    "Thịt ba chỉ xào mắm ruốc": ["thịt xào mắm ruốc", "thịt kho mắm ruốc"],
    "Thịt bò xào dưa chua": ["thịt bò xào dưa chua", "bò xào dưa chua"],
    "Thịt bò xào hoa thiên lý": ["thịt bò xào hoa thiên lý", "bò xào thiên lý"],
    "Trứng chiên lá mơ": ["trứng rán", "trứng chiên", "vietnamese omelette"],
    "Trứng cuộn tôm": ["trứng cuộn", "tamagoyaki shrimp"],
    "Trứng cút sốt cà chua": ["trứng cút sốt cà chua", "quail eggs tomato"],
    "Trứng sốt tôm cà chua": ["trứng chưng", "tomato egg shrimp stir fry"],
    "Vịt om sấu": ["vịt om sấu", "vit om sau"],
    "Xúp bí đao": ["canh bí đao", "winter melon soup", "xúp bí"],
}


def api_json(url):
    req = urllib.request.Request(url, headers={"User-Agent": UA, "Accept": "application/json"})
    with urllib.request.urlopen(req, timeout=15) as r:
        return json.loads(r.read().decode("utf-8"))


def strip_html(s):
    if not s:
        return ""
    return re.sub(r"\s+", " ", re.sub(r"<[^>]+>", " ", s)).strip()


def normalize_license(raw_lic: str) -> str:
    if not raw_lic:
        return ""
    s = strip_html(raw_lic)
    if re.search(r"public domain|pdm", s, re.I):
        return "Public domain"
    m = re.match(r"(CC0|CC[\s-]BY(?:[\s-]SA)?\s*[0-9.]+)", s, re.I)
    if m:
        return re.sub(r"\s+", " ", m.group(1).upper()).replace("CC-", "CC ")
    return s


def search_commons(term: str, limit: int = 6):
    q = urllib.parse.urlencode({
        "action": "query",
        "format": "json",
        "generator": "search",
        "gsrnamespace": "6",
        "gsrsearch": term,
        "gsrlimit": str(limit),
        "prop": "imageinfo",
        "iiprop": "url|mime|size|extmetadata",
        "iiurlwidth": "800",
    })
    data = api_json(f"https://commons.wikimedia.org/w/api.php?{q}")
    pages = (data.get("query") or {}).get("pages") or {}
    found = []
    for _, page in pages.items():
        infos = page.get("imageinfo") or []
        if not infos:
            continue
        info = infos[0]
        mime = (info.get("mime") or "").lower()
        if mime not in ("image/jpeg", "image/png", "image/webp"):
            continue
        w = info.get("width") or 0
        h = info.get("height") or 0
        if w < 360 or h < 260:
            continue
        meta = info.get("extmetadata") or {}
        raw_lic = (meta.get("LicenseShortName") or {}).get("value") or ""
        lic = normalize_license(raw_lic)
        if not ALLOWED_LICENSES_RE.match(lic):
            continue
        artist = strip_html((meta.get("Artist") or {}).get("value") or "") or "Wikimedia Commons contributor"
        title = page.get("title") or ""
        if any(bad in title.lower() for bad in ("logo", "map", "flag", "diagram", "icon", "coat_of_arms")):
            continue
        found.append({
            "commons_title": title,
            "image_source_url": info.get("descriptionurl") or f"https://commons.wikimedia.org/wiki/{urllib.parse.quote(title.replace(' ', '_'))}",
            "download_url": info.get("thumburl") or info.get("url"),
            "orig_url": info.get("url"),
            "image_license": lic,
            "image_author": artist[:120],
            "width": w,
            "height": h,
            "search_term": term,
        })
    return found


def check_wikibooks_page_images(source_url: str):
    if not source_url:
        return []
    parsed = urllib.parse.urlparse(source_url)
    if "wikibooks.org" not in parsed.netloc and "wikipedia.org" not in parsed.netloc:
        return []
    page_title = urllib.parse.unquote(parsed.path.replace("/wiki/", "", 1))
    q = urllib.parse.urlencode({
        "action": "query",
        "format": "json",
        "titles": page_title,
        "prop": "images",
        "imlimit": "15",
    })
    data = api_json(f"https://{parsed.netloc}/w/api.php?{q}")
    pages = (data.get("query") or {}).get("pages") or {}
    file_titles = []
    for _, p in pages.items():
        for im in (p.get("images") or []):
            t = im.get("title") or ""
            if re.search(r"\.(jpg|jpeg|png|webp)$", t, re.I):
                file_titles.append(t)
    if not file_titles:
        return []
    q2 = urllib.parse.urlencode({
        "action": "query",
        "format": "json",
        "titles": "|".join(file_titles[:10]),
        "prop": "imageinfo",
        "iiprop": "url|mime|size|extmetadata",
        "iiurlwidth": "800",
    })
    d2 = api_json(f"https://{parsed.netloc}/w/api.php?{q2}")
    out = []
    for _, p in ((d2.get("query") or {}).get("pages") or {}).items():
        infos = p.get("imageinfo") or []
        if not infos:
            continue
        info = infos[0]
        mime = (info.get("mime") or "").lower()
        if mime not in ("image/jpeg", "image/png", "image/webp"):
            continue
        if (info.get("width") or 0) < 360 or (info.get("height") or 0) < 260:
            continue
        meta = info.get("extmetadata") or {}
        lic = normalize_license((meta.get("LicenseShortName") or {}).get("value") or "")
        if not ALLOWED_LICENSES_RE.match(lic):
            continue
        artist = strip_html((meta.get("Artist") or {}).get("value") or "") or "Wikimedia contributor"
        title = p.get("title") or ""
        if any(bad in title.lower() for bad in ("icon", "logo", "flag", "wikibooks", "stars", "symbol")):
            continue
        out.append({
            "commons_title": title,
            "image_source_url": info.get("descriptionurl") or f"https://commons.wikimedia.org/wiki/{urllib.parse.quote(title.replace(' ', '_'))}",
            "download_url": info.get("thumburl") or info.get("url"),
            "orig_url": info.get("url"),
            "image_license": lic,
            "image_author": artist[:120],
            "width": info.get("width"),
            "height": info.get("height"),
            "search_term": "source_url_page",
        })
    return out


def download_and_verify(url: str, dest_orig: Path, dest_thumb: Path):
    req = urllib.request.Request(url, headers={"User-Agent": UA, "Accept": "image/*"})
    with urllib.request.urlopen(req, timeout=18) as resp:
        raw = resp.read(10 * 1024 * 1024)
    with Image.open(io.BytesIO(raw)) as im:
        im.verify()
    with Image.open(io.BytesIO(raw)) as im2:
        rgb = im2.convert("RGB")
        dest_orig.write_bytes(raw)
        rgb.thumbnail((320, 320))
        rgb.save(dest_thumb, "JPEG", quality=82)
        return im2.size


def build_candidate_sheets(entries):
    CAND_SHEETS.mkdir(parents=True, exist_ok=True)
    cols, rows_per_sheet = 4, 5
    per_sheet = cols * rows_per_sheet
    cell_w, cell_h = 310, 230
    for page in range(0, len(entries), per_sheet):
        chunk = entries[page : page + per_sheet]
        sheet = Image.new("RGB", (cols * cell_w, rows_per_sheet * cell_h), (255, 249, 243))
        draw = ImageDraw.Draw(sheet)
        for i, e in enumerate(chunk):
            r, c = i // cols, i % cols
            x0, y0 = c * cell_w + 8, r * cell_h + 8
            if e.get("thumb_path") and Path(e["thumb_path"]).exists():
                th = Image.open(e["thumb_path"]).convert("RGB")
                th.thumbnail((cell_w - 16, cell_h - 54))
                sheet.paste(th, (x0 + (cell_w - 16 - th.width) // 2, y0))
            line1 = f"[{e['index']}] {e['title']}"[:34]
            line2 = (e.get("chosen") or {}).get("commons_title", "NO_MATCH").replace("File:", "")[:34]
            draw.text((x0, y0 + cell_h - 48), line1, fill=(41, 37, 34))
            draw.text((x0, y0 + cell_h - 32), line2, fill=(100, 90, 80))
        sheet.save(CAND_SHEETS / f"candidates_sheet_{page // per_sheet + 1}.jpg", "JPEG", quality=85)


def main():
    CAND_THUMBS.mkdir(parents=True, exist_ok=True)
    CAND_ORIG.mkdir(parents=True, exist_ok=True)

    audit = json.loads(AUDIT_JSON.read_text(encoding="utf-8"))
    missing = [r for r in audit["results"] if r["audit_category"] != "VALID_DECODABLE"]
    out = []

    for r in missing:
        idx = r["index"]
        rid = r["id"]
        title = r["title"]
        candidates = []

        # 1) Source Wikibooks/Wikipedia page images
        try:
            candidates.extend(check_wikibooks_page_images(r.get("source_url")))
        except Exception:
            pass

        # 2) Direct title + curated alternate terms on Commons
        terms = [title] + EXTRA_SEARCH_TERMS.get(title, [])
        seen_urls = {c["image_source_url"] for c in candidates}
        for t in terms:
            if len(candidates) >= 4:
                break
            try:
                for c in search_commons(t, limit=4):
                    if c["image_source_url"] not in seen_urls:
                        seen_urls.add(c["image_source_url"])
                        candidates.append(c)
                time.sleep(0.15)
            except Exception:
                pass

        chosen = None
        thumb_path = None
        verified_candidates = []
        for c_idx, cand in enumerate(candidates[:3]):
            try:
                ext = "jpg"
                t_path = CAND_THUMBS / f"{idx:03d}_{c_idx}_{rid}.{ext}"
                o_path = CAND_ORIG / f"{idx:03d}_{c_idx}_{rid}.orig"
                download_and_verify(cand["download_url"], o_path, t_path)
                cand_rec = dict(cand)
                cand_rec["thumb_path"] = str(t_path)
                cand_rec["orig_file"] = str(o_path)
                verified_candidates.append(cand_rec)
                if chosen is None:
                    chosen = cand_rec
                    thumb_path = str(t_path)
                time.sleep(0.12)
            except Exception:
                continue

        out.append({
            "index": idx,
            "id": rid,
            "title": title,
            "category": r["category"],
            "source_url": r.get("source_url"),
            "ingredient_count": r.get("ingredient_count"),
            "step_count": r.get("step_count"),
            "favorite_count": r.get("favorite_count"),
            "chosen": chosen,
            "thumb_path": thumb_path,
            "all_candidates": verified_candidates,
        })
        print(f"[{idx}] {title}: {len(verified_candidates)} candidate(s) -> {(chosen or {}).get('commons_title', 'NONE')}")

    build_candidate_sheets(out)
    CANDIDATES_JSON.write_text(json.dumps(out, ensure_ascii=False, indent=2), encoding="utf-8")
    matched = sum(1 for x in out if x["chosen"] is not None)
    print(f"DONE: matched {matched}/{len(out)} missing Wiki recipes.")


if __name__ == "__main__":
    main()
