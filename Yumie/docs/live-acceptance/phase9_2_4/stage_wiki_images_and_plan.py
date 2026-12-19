#!/usr/bin/env python3
"""
Phase 9.2.4 — Compress & verify all 59 valid existing + 7 visually-verified recovered Wiki images
into WebP (~100-200 KB) in scratch/staged_webp, generate migration & rollback manifests,
and emit the complete unrecoverable-recipes decision table for user approval.
Does NOT touch Supabase Cloud!
"""

import hashlib
import io
import json
from pathlib import Path
from PIL import Image, ImageOps

BASE_DIR = Path(__file__).resolve().parent
AUDIT_JSON = BASE_DIR / "wiki_audit_results.json"
CANDIDATES_JSON = BASE_DIR / "wiki_image_candidates.json"
EXTRA_JSON = BASE_DIR / "wiki_extra_candidates.json"

SCRATCH = Path(
    r"C:\Users\admin\.gemini\antigravity\brain\aefcc5cb-11c6-4f83-a52a-c4c8c2a266fa\scratch\phase9_2_4"
)
ORIGINALS_DIR = SCRATCH / "originals"
STAGED_DIR = SCRATCH / "staged_webp"

MANIFEST_JSON = BASE_DIR / "wiki_images_migration_manifest.json"
ROLLBACK_SQL = Path(r"c:\Users\admin\AndroidStudioProjects\Yumie\Yumie_Admin\sql\rollback\rollback_924_wiki_images.sql")
UNREC_JSON = BASE_DIR / "wiki_unrecoverable_recipes.json"
UNREC_MD = BASE_DIR / "wiki_unrecoverable_recipes_report.md"
SUMMARY_MD = BASE_DIR / "PHASE9_2_4_WIKI_IMAGE_AUDIT_PLAN.md"

SUPABASE_PUBLIC_BASE = "https://piwsivlnxrmxltcdihch.supabase.co/storage/v1/object/public/recipe-images"

# Strictly hand-verified dishes after reading food_candidates_1..4 and extra_candidates_1..2 visually.
# Each entry maps recipe_index -> (source_json_type, title_match, candidate_index_in_verified)
APPROVED_RECOVERY = {
    14: ("main", "Bò nhúng giấm", 0),           # Vinegar Broth for Bo Nhung Dam (CC BY 2.0, eekim)
    15: ("main", "Bún bò chay", 0),             # Bún bò Huế chay (CC BY-SA 2.0, Đam Mê Ẩm Thực)
    30: ("extra", "Cá basa kho tộ", 1),         # File:Cá kho tộ, cá hú.jpg (CC BY-SA 2.0, Charles Haynes)
    59: ("extra", "Cơm rang trứng", 1),         # File:Fried rice in home.jpg (CC BY-SA 4.0, Peachyeung316)
    64: ("extra", "Gà xào lăn", 0),             # File:Vietnamese chicken coconut curry.jpg (CC BY 2.0)
    72: ("main", "Mì xào thịt bò cải ngọt", 1), # File:Buff Chowmein 2.jpg (CC BY-SA 4.0)
    100: ("main", "Xúp bí đao", 1),             # File:Mini Double Boiled Winter Melon Soup.jpg (CC BY-SA 4.0)
}

UNREC_REASONS = {
    1: "Ảnh trên Wikimedia khớp 'Thịt kho trứng' (có trứng luộc), không khớp đúng món 'Ba chỉ kho nấm đông cô'.",
    17: "Không tìm thấy ảnh mở đúng món 'Bún bung' (dọc mùng/sườn/chân giò) trên Wikibooks, Wikipedia hoặc Wikimedia Commons.",
    20: "Ảnh tìm thấy trên Commons là đĩa bún xào Đài Loan/Thái kèm thịt heo giòn hoặc bát canh súp khác, không khớp đúng công thức.",
    23: "Không có ảnh món 'Bún nước tương' chay đúng đặc trưng trên các nguồn giấy phép mở.",
    27: "Ảnh 'Bun.' trên Commons đều đi kèm chả giò chiên ('Combo'), dễ gây nhầm lẫn thành phần công thức.",
    28: "Ảnh tìm thấy thuộc món mặn ('Bún bò Nam Bộ'), không sử dụng cho công thức 'Bún trộn chay'.",
    29: "Ảnh 'Bihun goreng vegetarian' nằm trong hộp xốp mang về tối màu, chất lượng hiển thị kém; chưa có ảnh phù hợp.",
    31: "Không tìm thấy ảnh món 'Cá bống kho tiêu' chuẩn trên Wikimedia Commons/Openverse.",
    32: "Ảnh tìm thấy dùng bí ngòi/bông cải/đậu ve/bơ kiểu Âu, không phải 'Cá hồi xào cải thìa'.",
    34: "Ảnh tìm thấy là 'Cá nục rán chảo' không có sốt cà chua.",
    41: "Ảnh trùng 'Canh mướp đắng (khổ qua) nhồi thịt', không phải canh mướp hương bò viên.",
    42: "Ảnh không khớp thành phần canh nấm đậu hũ trứng.",
    43: "Không có ảnh món 'Canh nghêu rau răm' chuẩn trên các kho ảnh giấy phép mở.",
    44: "Ảnh tìm thấy là súp cà chua Thái 'Naam Ngiao', không phải 'Canh sườn chua' Việt Nam.",
    45: "Ảnh 'Cao lầu' hiện có đều là phiên bản có thịt xá xíu mặn, không đúng cho 'Cao lầu chay'.",
    51: "Không tìm thấy ảnh 'Cháo sườn' với giấy phép mở rõ ràng trên Wikimedia/Openverse.",
    54: "Các ảnh trả về là Chè ba màu ('Chendol2'), Chè hạt sen hoặc Chè xoài, không có ảnh 'Chè bưởi'.",
    65: "Ảnh 'Gỏi bưởi.jpg' có tôm thịt rõ rệt và ảnh khác có mực/mắm cua Thái, vi phạm tính chay của 'Gỏi bưởi chay'.",
    67: "Chỉ tìm thấy ảnh rau cải thìa sống hoặc mì ramen, không phải đĩa 'Hoa cải xào nấm chao'.",
    71: "Các ảnh tìm thấy đều kèm thịt bò ('Lomo Saltado') hoặc đậu hũ chiên, không khớp 'Khoai tây xào cà chua' chay.",
    73: "Ảnh trên Commons là mực nướng kiểu Philippines trong lễ hội, nhân nhồi và tạo hình khác biệt/mơ hồ ngữ cảnh.",
    75: "Ảnh 'Phat buap' là mướp xào trứng kiểu Thái, không phải 'Mướp xào nấm' chay.",
    76: "Ảnh tìm thấy là bánh trứng Frittata, không phải 'Nấm kho tiêu chay'.",
    77: "Chỉ tìm thấy menu nhà hàng hoặc khay đồ ăn khác; công thức hiện ĐANG ĐƯỢC NGƯỜI DÙNG YÊU THÍCH (favorite_count = 1).",
    78: "Chỉ có ảnh nấm kim châm mọc tự nhiên/thô chưa chế biến, không có ảnh món sốt thịt băm.",
    82: "Ảnh tìm thấy là bánh cuốn/tráng hấp hộp công nghiệp Hong Kong, không có nhân thịt bò và rau cuốn đặc trưng của 'Phở cuốn thịt bò'.",
    87: "Ảnh tìm thấy là hình minh họa tofu USDA MyPlate, không phải 'Thịt ba chỉ xào mắm ruốc'.",
    88: "Không tìm thấy ảnh 'Thịt bò xào dưa chua' trên các kho ảnh mở.",
    89: "Chỉ tìm thấy tranh vẽ thực vật hoa thiên lý, không có ảnh món ăn nấu chín.",
    90: "Không tìm thấy ảnh 'Trứng chiên lá mơ' thật.",
    91: "Ảnh Tamagoyaki là trứng cuộn thuần Nhật không thấy nhân tôm rõ như 'Trứng cuộn tôm'.",
    92: "Ảnh tìm thấy là đĩa trứng cút luộc và khoai tây chiên tách riêng, không phải 'Trứng cút sốt cà chua'.",
    94: "Ảnh tìm thấy là 'Canh cà chua trứng', không phải 'Trứng sốt tôm cà chua'.",
    95: "Không tìm thấy ảnh món 'Vịt om sấu' với giấy phép mở trên Wikimedia Commons/Openverse.",
}


def compress_to_webp(src_path: Path, dst_path: Path):
    with Image.open(src_path) as im:
        im = ImageOps.exif_transpose(im)
        rgb = im.convert("RGB")
        # Cap longest side to 1080px for sharp Android detail + hero rendering
        if max(rgb.size) > 1080:
            rgb.thumbnail((1080, 1080), Image.Resampling.LANCZOS)

        # Target ~100-200 KB band when possible while maintaining crispness
        best_bytes = None
        for quality in (86, 80, 74, 68, 60):
            buf = io.BytesIO()
            rgb.save(buf, format="WEBP", quality=quality, method=6)
            data = buf.getvalue()
            best_bytes = data
            if len(data) <= 190 * 1024:
                break

        dst_path.write_bytes(best_bytes)

    # Re-verify written WebP decodes cleanly
    with Image.open(dst_path) as check:
        check.verify()
    with Image.open(dst_path) as check2:
        w, h = check2.size
        fmt = check2.format

    sha = hashlib.sha256(dst_path.read_bytes()).hexdigest()
    return len(best_bytes), w, h, fmt, sha


def find_existing_original(recipe_id: str) -> Path:
    for ext in ("jpg", "png", "webp", "gif", "img"):
        p = ORIGINALS_DIR / f"{recipe_id}.{ext}"
        if p.exists():
            return p
    raise FileNotFoundError(f"Missing original for {recipe_id}")


def sql_str(val):
    if val is None:
        return "null"
    return "'" + str(val).replace("'", "''") + "'"


def main():
    STAGED_DIR.mkdir(parents=True, exist_ok=True)
    ROLLBACK_SQL.parent.mkdir(parents=True, exist_ok=True)

    audit = json.loads(AUDIT_JSON.read_text(encoding="utf-8"))
    cand_main = {x["index"]: x for x in json.loads(CANDIDATES_JSON.read_text(encoding="utf-8"))}
    cand_extra = {x["index"]: x for x in json.loads(EXTRA_JSON.read_text(encoding="utf-8"))}

    manifest_items = []
    unrecoverable_items = []

    for r in audit["results"]:
        idx = r["index"]
        rid = r["id"]
        obj_name = f"system/{rid}.webp"
        new_url = f"{SUPABASE_PUBLIC_BASE}/{obj_name}"
        dst_webp = STAGED_DIR / f"{rid}.webp"

        if r["audit_category"] == "VALID_DECODABLE":
            orig = find_existing_original(rid)
            size_b, w, h, fmt, sha = compress_to_webp(orig, dst_webp)
            manifest_items.append({
                "index": idx,
                "recipe_id": rid,
                "title": r["title"],
                "category": r["category"],
                "action": "migrate_existing_to_storage",
                "old_image_url": r.get("image_url"),
                "new_storage_object": obj_name,
                "new_image_url": new_url,
                "image_source_url": r.get("image_source_url"),
                "image_license": r.get("image_license"),
                "image_author": r.get("image_author"),
                "old_image_source_url": r.get("image_source_url"),
                "old_image_license": r.get("image_license"),
                "old_image_author": r.get("image_author"),
                "staged_local_file": str(dst_webp),
                "compressed_bytes": size_b,
                "width": w,
                "height": h,
                "format": fmt,
                "sha256": sha,
            })
        elif idx in APPROVED_RECOVERY:
            src_kind, expected_title, c_idx = APPROVED_RECOVERY[idx]
            assert r["title"] == expected_title
            pool = cand_main if src_kind == "main" else cand_extra
            chosen = pool[idx]["verified"][c_idx]
            orig = Path(chosen["orig_file"])
            size_b, w, h, fmt, sha = compress_to_webp(orig, dst_webp)
            manifest_items.append({
                "index": idx,
                "recipe_id": rid,
                "title": r["title"],
                "category": r["category"],
                "action": "recover_and_migrate_to_storage",
                "old_image_url": r.get("image_url"),
                "new_storage_object": obj_name,
                "new_image_url": new_url,
                "image_source_url": chosen["image_source_url"],
                "image_license": chosen["image_license"],
                "image_author": chosen["image_author"],
                "old_image_source_url": r.get("image_source_url"),
                "old_image_license": r.get("image_license"),
                "old_image_author": r.get("image_author"),
                "staged_local_file": str(dst_webp),
                "compressed_bytes": size_b,
                "width": w,
                "height": h,
                "format": fmt,
                "sha256": sha,
                "recovered_from_original_url": chosen["orig_url"],
            })
        else:
            fav_count = r.get("favorite_count") or 0
            rec_opt = (
                "Giữ lại với placeholder (đang có người dùng yêu thích)"
                if fav_count > 0
                else "Giữ lại với placeholder HOẶC xóa nếu được chủ đồ án phê duyệt"
            )
            unrecoverable_items.append({
                "index": idx,
                "recipe_id": rid,
                "title": r["title"],
                "category": r["category"],
                "old_image_url": r.get("image_url"),
                "reason": UNREC_REASONS.get(idx, "Không tìm thấy ảnh thay thế mở phù hợp đúng món."),
                "step_count": r.get("step_count"),
                "ingredient_count": r.get("ingredient_count"),
                "favorite_count": fav_count,
                "is_favorited": fav_count > 0,
                "recommended_option": rec_opt,
            })

    MANIFEST_JSON.write_text(json.dumps({
        "total_staged": len(manifest_items),
        "migrated_existing": sum(1 for x in manifest_items if x["action"] == "migrate_existing_to_storage"),
        "recovered_missing": sum(1 for x in manifest_items if x["action"] == "recover_and_migrate_to_storage"),
        "total_bytes": sum(x["compressed_bytes"] for x in manifest_items),
        "avg_kb": round(sum(x["compressed_bytes"] for x in manifest_items) / len(manifest_items) / 1024, 1),
        "items": manifest_items,
    }, ensure_ascii=False, indent=2), encoding="utf-8")

    # Generate SQL rollback script restoring pre-9.2.4 URL & attribution columns
    rb_lines = [
        "-- ============================================================================",
        "-- YUMIE — ROLLBACK PHASE 9.2.4 WIKI IMAGES METADATA",
        "-- Khôi phục nguyên trạng image_url / image_source_url / image_license / image_author",
        "-- cho 66 công thức Wiki về trạng thái trước đợt migrate sang bucket recipe-images.",
        "-- ============================================================================",
        "begin;",
        "",
    ]
    for it in manifest_items:
        rb_lines.append(
            f"update public.recipes set "
            f"image_url = {sql_str(it['old_image_url'])}, "
            f"image_source_url = {sql_str(it['old_image_source_url'])}, "
            f"image_license = {sql_str(it['old_image_license'])}, "
            f"image_author = {sql_str(it['old_image_author'])} "
            f"where id = {sql_str(it['recipe_id'])}::uuid and source_type = 'wiki';"
        )
    rb_lines.extend(["", "commit;", ""])
    ROLLBACK_SQL.write_text("\n".join(rb_lines), encoding="utf-8")

    UNREC_JSON.write_text(json.dumps({
        "total_unrecoverable": len(unrecoverable_items),
        "favorited_count": sum(1 for x in unrecoverable_items if x["is_favorited"]),
        "items": unrecoverable_items,
    }, ensure_ascii=False, indent=2), encoding="utf-8")

    md = [
        "# Phase 9.2.4 — Danh Sách Công Thức Wiki Không Thể Khôi Phục Ảnh (Chờ Duyệt)",
        "",
        f"- Tổng số công thức Wiki không có ảnh mở phù hợp đúng món: **{len(unrecoverable_items)}/100**",
        f"- Số món đang được người dùng yêu thích (`favorites`): **{sum(1 for x in unrecoverable_items if x['is_favorited'])}**",
        "- Lưu ý: Chưa xóa bất kỳ công thức hay ảnh nào trên Supabase Cloud. Chỉ xử lý theo danh sách bạn phê duyệt.",
        "",
        "| # | Recipe ID | Tên món | Danh mục | URL cũ | Nguyên nhân | Bước | NL | Yêu thích | Đề xuất |",
        "|---:|---|---|---|---|---|---:|---:|---|---|",
    ]
    for x in unrecoverable_items:
        fav_str = f"Có ({x['favorite_count']})" if x["is_favorited"] else "Không (0)"
        md.append(
            f"| {x['index']} | `{x['recipe_id']}` | {x['title']} | `{x['category']}` | "
            f"`{x['old_image_url'] or 'null'}` | {x['reason']} | {x['step_count']} | {x['ingredient_count']} | "
            f"{fav_str} | {x['recommended_option']} |"
        )
    UNREC_MD.write_text("\n".join(md) + "\n", encoding="utf-8")

    plan = [
        "# Phase 9.2.4 — Báo Cáo Audit Ảnh Công Thức Wiki & Kế Hoạch Khôi Phục",
        "",
        "## 1. Kết quả kiểm tra 100 công thức Wiki (Chỉ đọc)",
        "- **59 công thức** có URL Wikimedia: tải được HTTP 200, giải mã PIL thành công 59/59, kiểm tra trực quan 3 contact sheets khớp đúng món.",
        "- **41 công thức** có `image_url = null` (`EMPTY_OR_NULL`). Không có ca 404, 403, timeout, non-image hoặc sai món trong 59 URL hiện có.",
        "",
        "## 2. Kết quả tìm ảnh thay thế mở & kiểm định trực quan",
        "- Trong 41 công thức thiếu ảnh, đã tìm và xác minh trực quan **7 ảnh thay thế** đúng món ăn với giấy phép mở hợp lệ (`CC BY 2.0`, `CC BY-SA 2.0`, `CC BY-SA 4.0`) cùng đầy đủ tác giả & URL nguồn (`#14, #15, #30, #59, #64, #72, #100`).",
        "- **34 công thức** còn lại không có ảnh mở khớp chính xác đúng món ăn (từ chối dùng ảnh món khác, ảnh có thịt cho món chay, ảnh nguyên liệu sống hoặc menu); danh sách chi tiết nằm tại `wiki_unrecoverable_recipes_report.md` để chủ đồ án quyết định giữ với placeholder hay xóa.",
        "",
        "## 3. Kế hoạch lưu ổn định lên bucket `recipe-images` (Chờ phê duyệt)",
        f"- Tổng số ảnh đã nén sẵn sang chuẩn WebP cục bộ: **{len(manifest_items)} ảnh** (59 hiện có + 7 khôi phục mới).",
        f"- Kích thước trung bình sau nén: **{round(sum(x['compressed_bytes'] for x in manifest_items) / len(manifest_items) / 1024, 1)} KB/ảnh** (tổng ~{round(sum(x['compressed_bytes'] for x in manifest_items) / 1024 / 1024, 2)} MB).",
        "- Định danh object riêng theo UUID công thức: `system/<recipe_id>.webp` trong bucket `recipe-images` (không đụng `user-recipe-images`).",
        "- Quy trình an toàn trong `Yumie_Admin/scripts/apply-wiki-image-migration-924.mjs`: upload từng ảnh -> kiểm tra HTTP GET & MIME/size tải được từ CDN -> chỉ sau đó mới `UPDATE public.recipes` (`image_url`, `image_source_url`, `image_license`, `image_author`); kèm script khôi phục `Yumie_Admin/sql/rollback/rollback_924_wiki_images.sql`.",
    ]
    SUMMARY_MD.write_text("\n".join(plan) + "\n", encoding="utf-8")

    print(json.dumps({
        "staged": len(manifest_items),
        "migrated_existing": sum(1 for x in manifest_items if x["action"] == "migrate_existing_to_storage"),
        "recovered_missing": sum(1 for x in manifest_items if x["action"] == "recover_and_migrate_to_storage"),
        "unrecoverable": len(unrecoverable_items),
        "avg_kb": round(sum(x["compressed_bytes"] for x in manifest_items) / len(manifest_items) / 1024, 1),
        "max_kb": round(max(x["compressed_bytes"] for x in manifest_items) / 1024, 1),
        "min_kb": round(min(x["compressed_bytes"] for x in manifest_items) / 1024, 1),
    }, ensure_ascii=False))


if __name__ == "__main__":
    main()
