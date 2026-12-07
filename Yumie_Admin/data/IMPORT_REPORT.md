# Báo cáo hoàn thiện kho dữ liệu công thức — Yumie Giai đoạn 6.1

Mọi số liệu thống kê trong báo cáo này được **tính tự động trực tiếp từ `data/recipes.json` và `data/ingredients.json`** sau khi hoàn tất rà soát Giai đoạn 6.1.

## 1. Tổng quan số lượng

- **Tổng số công thức đạt chuẩn đưa vào kho:** **100** công thức (`92` từ `vi.wikibooks.org`, `8` từ `en.wikibooks.org`), gồm 70 món đã chuẩn hóa từ Giai đoạn 6 và 30 món ăn gia đình hằng ngày bổ sung ở Giai đoạn 6.1.
- **Số nguyên liệu duy nhất sau chuẩn hóa:** **207** nguyên liệu (`public.ingredients`), toàn bộ UUID của các nguyên liệu không đổi tên đều được bảo toàn nguyên vẹn.
- **Tổng số dòng liên kết công thức – nguyên liệu:** **1210** dòng (`public.recipe_ingredients`).
- **Tổng số bước chế biến:** **351** bước (`public.recipe_steps`, trung bình 3.51 bước/món, mọi bước đều `>= 10` ký tự).
- **Số món đã bổ sung thời gian (`prep_minutes` & `cook_minutes` khác `NULL`):** **88/100** món (`6` món `< 15` phút, `29` món `15–30` phút, `53` món `> 30` phút; xem chi tiết tại `data/TIME_ESTIMATION.md`).
- **Số món có ảnh Wikimedia Commons hợp lệ (HTTP 200):** **59/100** món (`41` món để `image_url = NULL` do chưa tìm thấy ảnh khớp chính xác món ăn).
- **Số trang ứng viên khác đã kiểm tra nhưng không đưa vào đợt này:** **106** trang.

## 2. Phân bố dữ liệu công thức (100 món)

### Theo loại món (`dish_type`) và `is_soup`

| Mã `dish_type` | Nhãn | Số lượng | `is_soup = true` | `is_soup = false` |
|---|---|---:|---:|---:|
| `mon_man` | Món mặn | 41 | 0 | 41 |
| `mon_nuoc` | Món nước | 25 | 25 | 0 |
| `mon_chay` | Món chay | 13 | 2 | 11 |
| `khac` | Món khác (bánh, cuốn, xôi, chè) | 21 | 0 | 21 |

### Theo bữa ăn phù hợp (`meal_types` — một món có thể thuộc nhiều bữa)

| Mã bữa ăn | Nhãn | Số công thức áp dụng |
|---|---|---:|
| `sang` | Bữa sáng | 43 |
| `trua` | Bữa trưa | 93 |
| `toi` | Bữa tối | 92 |

### Theo độ khó (`difficulty`) và chi phí tương đối (`cost_level` — nhãn biên tập)

- **Độ khó:** `de` = 52, `trung_binh` = 41, `kho` = 7.
- **Mức chi phí tương đối:** `thap` = 30, `vua` = 50, `cao` = 20.

## 3. Phân bố danh mục nguyên liệu chuẩn hóa

| Nhóm `ingredient_group` | Số nguyên liệu duy nhất |
|---|---:|
| `khac` | 88 |
| `rau` | 54 |
| `thit` | 27 |
| `ca` | 16 |
| `mi_bun` | 9 |
| `dau_hu` | 6 |
| `ga` | 3 |
| `trung` | 3 |
| `ca_chua` | 1 |

## 4. Thống kê các trường dữ liệu để `NULL` (đếm chính xác từ JSON)

| Cột dữ liệu | Số bản ghi `NULL` | Lý do chính xác |
|---|---:|---|
| `prep_minutes` | 12/100 | Gồm 6 món có thời gian ngâm/ủ qua đêm hoặc 48 giờ vượt `CHECK (prep_minutes <= 480)` và 6 món thiếu căn cứ thời lượng rõ ràng. |
| `cook_minutes` | 12/100 | Giữ đồng bộ `NULL` cùng `prep_minutes` cho 12 món trên (gồm `Bò nhúng giấm` nhúng ăn tại bàn không cố định thời gian). |
| `total_minutes` | 12/100 (tự sinh) | Cột `GENERATED ALWAYS` trong PostgreSQL; tuyệt đối không chèn hay gán trực tiếp. |
| `servings` | 47/100 | Nguồn bỏ trống mục `số người ăn`, ghi dạng khoảng mơ hồ, hoặc như `Phở gà` infobox gốc ghi `1` mâu thuẫn với 1 con gà 1,1–1,5 kg nên đưa về `NULL`. |
| `image_url` | 41/100 | Chưa tìm được ảnh Wikimedia Commons khớp chính xác đúng món với giấy phép mở hợp lệ. |
| `tips` | 0/100 | Mọi công thức đều có mẹo nấu thực tế dựa theo hướng dẫn nguồn hoặc lưu ý thuần chay/chế biến. |

## 5. Các hiệu chỉnh quan trọng trong Giai đoạn 6.1

1. **Sửa sai lệch đếm báo cáo cũ (`42/70` -> tính động hoàn toàn):** Báo cáo Giai đoạn 6 từng ghi nhầm số `42/70` ở mục 7 dù bảng mục 4 là `38/70`; toàn bộ báo cáo Giai đoạn 6.1 tính trực tiếp bằng mã nguồn từ JSON cuối cùng.
2. **Bổ sung thời gian thực tế cho bộ lọc Android:** Nâng từ `1/70` món lên **`88/100` món** có `prep_minutes` & `cook_minutes` xác thực (`6` món `< 15p`, `29` món `15–30p`, `53` món `> 30p`, `12` món `NULL`), đi kèm `data/TIME_ESTIMATION.md`.
3. **Bổ sung 30 món ăn gia đình hằng ngày:** Tăng độ phủ trứng (6 món trứng mới), cơm rang/chiên/tấm, canh gia đình hằng ngày, rau/nấm xào hấp nhanh và cá/thịt kho xào phổ thông.
4. **Chuẩn hóa `is_soup`, kiểm tra món chay và `Phở gà`:** Đưa `Vịt om sấu` và `Ốc nấu chuối đậu` về `is_soup = false` (`món om`), sửa `Bún bò chay`/`Cao lầu chay` thành `Sa tế chay`, ghi chú `Hoành thánh`/`Chả chay` và tách `Phở gà.servings = NULL` thay cho số `1` bất hợp lý từ infobox nguồn.
5. **Cập nhật ảnh Commons xác thực:** Bổ sung ảnh hợp lệ cho `Gà luộc` (món cũ) cùng `Trứng ốp la`, `Cơm chiên tôm trứng`, `Cơm tấm sườn nướng`, `Canh bắp cải cuộn thịt`, `Bánh đúc nóng` (nâng tổng ảnh lên **59/100**).
6. **Ranh giới nhóm `rau` / `mi_bun` / `khac`:** Tinh chỉnh `Bánh mì`, `Bánh tráng`, `Hoành thánh` sang `khac` và các gia vị hành tỏi gừng sả ớt chanh sang `khac` để hai chip `Rau` và `Mì / Bún` trên Android trả về kết quả chính xác hơn.

## 6. Cơ chế Idempotent của `sql/004_import_wiki_recipes.sql`

- Script chia thành **11 transaction độc lập** (`Batch 0` nạp 207 nguyên liệu + `Batch 1..10` mỗi batch 10 món).
- **Hành vi khi chạy lại:** Nguyên liệu dùng `ON CONFLICT ((lower(btrim(name)))) DO NOTHING` (tái sử dụng `ingredient_id` sẵn có); công thức dùng `IF NOT EXISTS (SELECT 1 FROM public.recipes WHERE source_url = ...)` nên **bỏ qua các công thức đã tồn tại và không tự cập nhật/ghi đè dữ liệu cũ**. Nếu sau này muốn cập nhật bản ghi Wiki đã import trước đó, cần viết migration `UPDATE` riêng có kiểm soát.

## 7. Nguồn dữ liệu và giấy phép hình ảnh

- **Công thức:** 100 trang Wikibooks (`92` VI, `8` EN), giấy phép **CC BY-SA 4.0**.
- **Hình ảnh (59 ảnh hợp lệ):** `CC BY 2.0` (8 ảnh), `CC BY 3.0` (19 ảnh), `CC BY-SA 2.0` (9 ảnh), `CC BY-SA 3.0` (6 ảnh), `CC BY-SA 4.0` (9 ảnh), `CC0` (2 ảnh), `Public domain` (6 ảnh).

## 8. Danh sách 106 trang ứng viên khác không chọn vào đợt này

| STT | Ngôn ngữ | Tiêu đề trang | Lý do loại / chưa chọn |
|---:|---|---|---|
| 1 | VI | [Nấu ăn:Bánh bèo chay](https://vi.wikibooks.org/wiki/N%E1%BA%A5u_%C4%83n:B%C3%A1nh_b%C3%A8o_chay) | Thành phần dị biệt không đặc trưng (dùng bánh phồng tôm chay luộc) |
| 2 | VI | [Nấu ăn:Bánh bèo nhân tôm](https://vi.wikibooks.org/wiki/N%E1%BA%A5u_%C4%83n:B%C3%A1nh_b%C3%A8o_nh%C3%A2n_t%C3%B4m) | Công thức quá sơ sài (gộp nhiều nguyên liệu không định lượng, chỉ 3 bước ngắn) |
| 3 | VI | [Nấu ăn:Bánh bột lọc Huế](https://vi.wikibooks.org/wiki/N%E1%BA%A5u_%C4%83n:B%C3%A1nh_b%E1%BB%99t_l%E1%BB%8Dc_Hu%E1%BA%BF) | Trùng món hoặc bản kém chi tiết hơn so với bản đã chọn |
| 4 | VI | [Nấu ăn:Bánh canh chả cá Nha Trang](https://vi.wikibooks.org/wiki/N%E1%BA%A5u_%C4%83n:B%C3%A1nh_canh_ch%E1%BA%A3_c%C3%A1_Nha_Trang) | Thiếu định lượng nguyên liệu rõ ràng (được thay bằng các món canh/cá định lượng rõ hơn) |
| 5 | VI | [Nấu ăn:Bánh cuốn Thanh Trì](https://vi.wikibooks.org/wiki/N%E1%BA%A5u_%C4%83n:B%C3%A1nh_cu%E1%BB%91n_Thanh_Tr%C3%AC) | Trang thông tin tổng quan/dinh dưỡng, không phải công thức nấu ăn |
| 6 | VI | [Nấu ăn:Bánh cuốn tráng chảo](https://vi.wikibooks.org/wiki/N%E1%BA%A5u_%C4%83n:B%C3%A1nh_cu%E1%BB%91n_tr%C3%A1ng_ch%E1%BA%A3o) | Chưa ưu tiên đưa vào tập 100 món chuẩn hóa (đã đủ đại diện cùng nhóm món) |
| 7 | VI | [Nấu ăn:Bánh giò](https://vi.wikibooks.org/wiki/N%E1%BA%A5u_%C4%83n:B%C3%A1nh_gi%C3%B2) | Chưa ưu tiên đưa vào tập 100 món chuẩn hóa (đã đủ đại diện cùng nhóm món) |
| 8 | VI | [Nấu ăn:Bò bía](https://vi.wikibooks.org/wiki/N%E1%BA%A5u_%C4%83n:B%C3%B2_b%C3%ADa) | Trùng món hoặc bản kém chi tiết hơn so với bản đã chọn |
| 9 | VI | [Nấu ăn:Bún bò Nam Bộ](https://vi.wikibooks.org/wiki/N%E1%BA%A5u_%C4%83n:B%C3%BAn_b%C3%B2_Nam_B%E1%BB%99) | Trang từ điển / bách khoa / xốt cơ bản hoặc bài ngoài chủ đề công thức món hoàn chỉnh |
| 10 | VI | [Nấu ăn:Bún chả giò chay](https://vi.wikibooks.org/wiki/N%E1%BA%A5u_%C4%83n:B%C3%BAn_ch%E1%BA%A3_gi%C3%B2_chay) | Trang từ điển / bách khoa / xốt cơ bản hoặc bài ngoài chủ đề công thức món hoàn chỉnh |
| 11 | VI | [Nấu ăn:Bún thịt xào sả ớt](https://vi.wikibooks.org/wiki/N%E1%BA%A5u_%C4%83n:B%C3%BAn_th%E1%BB%8Bt_x%C3%A0o_s%E1%BA%A3_%E1%BB%9Bt) | Trang từ điển / bách khoa / xốt cơ bản hoặc bài ngoài chủ đề công thức món hoàn chỉnh |
| 12 | VI | [Nấu ăn:Canh chua gà nấu lá giang](https://vi.wikibooks.org/wiki/N%E1%BA%A5u_%C4%83n:Canh_chua_g%C3%A0_n%E1%BA%A5u_l%C3%A1_giang) | Thiếu định lượng nguyên liệu rõ ràng (được thay bằng các món canh/cá định lượng rõ hơn) |
| 13 | VI | [Nấu ăn:Chả giò](https://vi.wikibooks.org/wiki/N%E1%BA%A5u_%C4%83n:Ch%E1%BA%A3_gi%C3%B2) | Thành phần không đặc trưng cho chả giò Việt Nam (dùng ớt tây xanh, nước tương, bột gừng) |
| 14 | VI | [Nấu ăn:Cua rang me](https://vi.wikibooks.org/wiki/N%E1%BA%A5u_%C4%83n:Cua_rang_me) | Chưa ưu tiên đưa vào tập 100 món chuẩn hóa (đã đủ đại diện cùng nhóm món) |
| 15 | VI | [Nấu ăn:Cá kho riềng](https://vi.wikibooks.org/wiki/N%E1%BA%A5u_%C4%83n:C%C3%A1_kho_ri%E1%BB%81ng) | Chưa ưu tiên đưa vào tập 100 món chuẩn hóa (đã đủ đại diện cùng nhóm món) |
| 16 | VI | [Nấu ăn:Cá trê kho tiêu](https://vi.wikibooks.org/wiki/N%E1%BA%A5u_%C4%83n:C%C3%A1_tr%C3%AA_kho_ti%C3%AAu) | Chưa ưu tiên đưa vào tập 100 món chuẩn hóa (đã đủ đại diện cùng nhóm món) |
| 17 | VI | [Nấu ăn:Cơm chiên dương châu](https://vi.wikibooks.org/wiki/N%E1%BA%A5u_%C4%83n:C%C6%A1m_chi%C3%AAn_d%C6%B0%C6%A1ng_ch%C3%A2u) | Món ăn nguồn gốc nước ngoài, ưu tiên món ăn gia đình Việt Nam |
| 18 | VI | [Nấu ăn:Cơm gà](https://vi.wikibooks.org/wiki/N%E1%BA%A5u_%C4%83n:C%C6%A1m_g%C3%A0) | Chưa ưu tiên đưa vào tập 100 món chuẩn hóa (đã đủ đại diện cùng nhóm món) |
| 19 | VI | [Nấu ăn:Gà rô ti nước dừa](https://vi.wikibooks.org/wiki/N%E1%BA%A5u_%C4%83n:G%C3%A0_r%C3%B4_ti_n%C6%B0%E1%BB%9Bc_d%E1%BB%ABa) | Chưa ưu tiên đưa vào tập 100 món chuẩn hóa (đã đủ đại diện cùng nhóm món) |
| 20 | VI | [Nấu ăn:Gỏi mít tôm thịt](https://vi.wikibooks.org/wiki/N%E1%BA%A5u_%C4%83n:G%E1%BB%8Fi_m%C3%ADt_t%C3%B4m_th%E1%BB%8Bt) | Chưa ưu tiên đưa vào tập 100 món chuẩn hóa (đã đủ đại diện cùng nhóm món) |
| 21 | VI | [Nấu ăn:Miến xào cua](https://vi.wikibooks.org/wiki/N%E1%BA%A5u_%C4%83n:Mi%E1%BA%BFn_x%C3%A0o_cua) | Chưa ưu tiên đưa vào tập 100 món chuẩn hóa (đã đủ đại diện cùng nhóm món) |
| 22 | VI | [Nấu ăn:Nem nướng Ninh Hòa](https://vi.wikibooks.org/wiki/N%E1%BA%A5u_%C4%83n:Nem_n%C6%B0%E1%BB%9Bng_Ninh_H%C3%B2a) | Trang thông tin tổng quan/dinh dưỡng, không phải công thức nấu ăn |
| 23 | VI | [Nấu ăn:Phở](https://vi.wikibooks.org/wiki/N%E1%BA%A5u_%C4%83n:Ph%E1%BB%9F) | Thiếu phần hướng dẫn các bước chế biến đầy đủ |
| 24 | VI | [Nấu ăn:Bánh chuối hấp](https://vi.wikibooks.org/wiki/N%E1%BA%A5u_%C4%83n:B%C3%A1nh_chu%E1%BB%91i_h%E1%BA%A5p) | Chưa ưu tiên đưa vào tập 100 món chuẩn hóa (đã đủ đại diện cùng nhóm món) |
| 25 | VI | [Nấu ăn:Bánh da lợn](https://vi.wikibooks.org/wiki/N%E1%BA%A5u_%C4%83n:B%C3%A1nh_da_l%E1%BB%A3n) | Chưa ưu tiên đưa vào tập 100 món chuẩn hóa (đã đủ đại diện cùng nhóm món) |
| 26 | VI | [Nấu ăn:Bánh mì hấp](https://vi.wikibooks.org/wiki/N%E1%BA%A5u_%C4%83n:B%C3%A1nh_m%C3%AC_h%E1%BA%A5p) | Chưa ưu tiên đưa vào tập 100 món chuẩn hóa (đã đủ đại diện cùng nhóm món) |
| 27 | VI | [Nấu ăn:Bò kho và xôi rán phồng](https://vi.wikibooks.org/wiki/N%E1%BA%A5u_%C4%83n:B%C3%B2_kho_v%C3%A0_x%C3%B4i_r%C3%A1n_ph%E1%BB%93ng) | Chưa ưu tiên đưa vào tập 100 món chuẩn hóa (đã đủ đại diện cùng nhóm món) |
| 28 | VI | [Nấu ăn:Canh hến nấu chua](https://vi.wikibooks.org/wiki/N%E1%BA%A5u_%C4%83n:Canh_h%E1%BA%BFn_n%E1%BA%A5u_chua) | Chưa ưu tiên đưa vào tập 100 món chuẩn hóa (đã đủ đại diện cùng nhóm món) |
| 29 | VI | [Nấu ăn:Cháo bò](https://vi.wikibooks.org/wiki/N%E1%BA%A5u_%C4%83n:Ch%C3%A1o_b%C3%B2) | Chưa ưu tiên đưa vào tập 100 món chuẩn hóa (đã đủ đại diện cùng nhóm món) |
| 30 | VI | [Nấu ăn:Chè hạt sen long nhãn](https://vi.wikibooks.org/wiki/N%E1%BA%A5u_%C4%83n:Ch%C3%A8_h%E1%BA%A1t_sen_long_nh%C3%A3n) | Chưa ưu tiên đưa vào tập 100 món chuẩn hóa (đã đủ đại diện cùng nhóm món) |
| 31 | VI | [Nấu ăn:Sườn cốt lết chiên xù](https://vi.wikibooks.org/wiki/N%E1%BA%A5u_%C4%83n:S%C6%B0%E1%BB%9Dn_c%E1%BB%91t_l%E1%BA%BFt_chi%C3%AAn_x%C3%B9) | Chưa ưu tiên đưa vào tập 100 món chuẩn hóa (đã đủ đại diện cùng nhóm món) |
| 32 | VI | [Nấu ăn:Thịt bò xào khoai tây](https://vi.wikibooks.org/wiki/N%E1%BA%A5u_%C4%83n:Th%E1%BB%8Bt_b%C3%B2_x%C3%A0o_khoai_t%C3%A2y) | Chưa ưu tiên đưa vào tập 100 món chuẩn hóa (đã đủ đại diện cùng nhóm món) |
| 33 | VI | [Nấu ăn:Thịt bò xào măng & ớt chuông](https://vi.wikibooks.org/wiki/N%E1%BA%A5u_%C4%83n:Th%E1%BB%8Bt_b%C3%B2_x%C3%A0o_m%C4%83ng_%26_%E1%BB%9Bt_chu%C3%B4ng) | Chưa ưu tiên đưa vào tập 100 món chuẩn hóa (đã đủ đại diện cùng nhóm món) |
| 34 | VI | [Nấu ăn:Thịt kho tàu chiên giòn](https://vi.wikibooks.org/wiki/N%E1%BA%A5u_%C4%83n:Th%E1%BB%8Bt_kho_t%C3%A0u_chi%C3%AAn_gi%C3%B2n) | Chưa ưu tiên đưa vào tập 100 món chuẩn hóa (đã đủ đại diện cùng nhóm món) |
| 35 | VI | [Nấu ăn:Tào phớ nước đường](https://vi.wikibooks.org/wiki/N%E1%BA%A5u_%C4%83n:T%C3%A0o_ph%E1%BB%9B_n%C6%B0%E1%BB%9Bc_%C4%91%C6%B0%E1%BB%9Dng) | Chưa ưu tiên đưa vào tập 100 món chuẩn hóa (đã đủ đại diện cùng nhóm món) |
| 36 | VI | [Nấu ăn:Vịt kho măng](https://vi.wikibooks.org/wiki/N%E1%BA%A5u_%C4%83n:V%E1%BB%8Bt_kho_m%C4%83ng) | Chưa ưu tiên đưa vào tập 100 món chuẩn hóa (đã đủ đại diện cùng nhóm món) |
| 37 | VI | [Nấu ăn:Ốc xào sả ớt](https://vi.wikibooks.org/wiki/N%E1%BA%A5u_%C4%83n:%E1%BB%90c_x%C3%A0o_s%E1%BA%A3_%E1%BB%9Bt) | Chưa ưu tiên đưa vào tập 100 món chuẩn hóa (đã đủ đại diện cùng nhóm món) |
| 38 | EN | [Cookbook:Cao lầu (Vietnamese Pork Noodles with Greens)](https://en.wikibooks.org/wiki/Cookbook:Cao_l%E1%BA%A7u_(Vietnamese_Pork_Noodles_with_Greens)) | Trùng món hoặc bản kém chi tiết hơn so với bản đã chọn |
| 39 | EN | [Cookbook:Phở Gà (Vietnamese Chicken Noodle Soup)](https://en.wikibooks.org/wiki/Cookbook:Ph%E1%BB%9F_G%C3%A0_(Vietnamese_Chicken_Noodle_Soup)) | Trùng món hoặc bản kém chi tiết hơn so với bản đã chọn |
| 40 | EN | [Cookbook:Vietnamese Fish Dipping Sauce (Nước mắm pha)](https://en.wikibooks.org/wiki/Cookbook:Vietnamese_Fish_Dipping_Sauce_(N%C6%B0%E1%BB%9Bc_m%E1%BA%AFm_pha)) | Nước chấm / phụ liệu / hướng dẫn cuốn phụ trợ, không phải món ăn độc lập |
| 41 | EN | [Cookbook:Vietnamese Rice Noodle and Beef Soup (Bún bò Huế)](https://en.wikibooks.org/wiki/Cookbook:Vietnamese_Rice_Noodle_and_Beef_Soup_(B%C3%BAn_b%C3%B2_Hu%E1%BA%BF)) | Trùng món hoặc bản kém chi tiết hơn so với bản đã chọn |
| 42 | VI | [Gỏi](https://vi.wikibooks.org/wiki/G%E1%BB%8Fi) | Trang từ điển / bách khoa / xốt cơ bản hoặc bài ngoài chủ đề công thức món hoàn chỉnh |
| 43 | VI | [Khích lệ tướng sĩ](https://vi.wikibooks.org/wiki/Kh%C3%ADch_l%E1%BB%87_t%C6%B0%E1%BB%9Bng_s%C4%A9) | Trang từ điển / bách khoa / xốt cơ bản hoặc bài ngoài chủ đề công thức món hoàn chỉnh |
| 44 | VI | [Nấu ăn:Bầu luộc trứng](https://vi.wikibooks.org/wiki/N%E1%BA%A5u_%C4%83n:B%E1%BA%A7u_lu%E1%BB%99c_tr%E1%BB%A9ng) | Chưa ưu tiên đưa vào tập 100 món chuẩn hóa (đã đủ đại diện cùng nhóm món) |
| 45 | VI | [Nấu ăn:Bồ câu xào lăn](https://vi.wikibooks.org/wiki/N%E1%BA%A5u_%C4%83n:B%E1%BB%93_c%C3%A2u_x%C3%A0o_l%C4%83n) | Chưa ưu tiên đưa vào tập 100 món chuẩn hóa (đã đủ đại diện cùng nhóm món) |
| 46 | VI | [Nấu ăn:Cá basa kho gừng](https://vi.wikibooks.org/wiki/N%E1%BA%A5u_%C4%83n:C%C3%A1_basa_kho_g%E1%BB%ABng) | Chưa ưu tiên đưa vào tập 100 món chuẩn hóa (đã đủ đại diện cùng nhóm món) |
| 47 | VI | [Nấu ăn:Cá cơm kho mỡ hành](https://vi.wikibooks.org/wiki/N%E1%BA%A5u_%C4%83n:C%C3%A1_c%C6%A1m_kho_m%E1%BB%A1_h%C3%A0nh) | Chưa ưu tiên đưa vào tập 100 món chuẩn hóa (đã đủ đại diện cùng nhóm món) |
| 48 | VI | [Nấu ăn:Cánh gà chiên bơ](https://vi.wikibooks.org/wiki/N%E1%BA%A5u_%C4%83n:C%C3%A1nh_g%C3%A0_chi%C3%AAn_b%C6%A1) | Chưa ưu tiên đưa vào tập 100 món chuẩn hóa (đã đủ đại diện cùng nhóm món) |
| 49 | VI | [Nấu ăn:Cánh gà kho trứng non](https://vi.wikibooks.org/wiki/N%E1%BA%A5u_%C4%83n:C%C3%A1nh_g%C3%A0_kho_tr%E1%BB%A9ng_non) | Chưa ưu tiên đưa vào tập 100 món chuẩn hóa (đã đủ đại diện cùng nhóm món) |
| 50 | VI | [Nấu ăn:Cơm chiên (cơm rang)](https://vi.wikibooks.org/wiki/N%E1%BA%A5u_%C4%83n:C%C6%A1m_chi%C3%AAn_(c%C6%A1m_rang)) | Trùng món hoặc bản kém chi tiết hơn so với bản đã chọn |
| 51 | VI | [Nấu ăn:Gà xào chua ngọt](https://vi.wikibooks.org/wiki/N%E1%BA%A5u_%C4%83n:G%C3%A0_x%C3%A0o_chua_ng%E1%BB%8Dt) | Chưa ưu tiên đưa vào tập 100 món chuẩn hóa (đã đủ đại diện cùng nhóm món) |
| 52 | VI | [Nấu ăn:Gỏi hến](https://vi.wikibooks.org/wiki/N%E1%BA%A5u_%C4%83n:G%E1%BB%8Fi_h%E1%BA%BFn) | Chưa ưu tiên đưa vào tập 100 món chuẩn hóa (đã đủ đại diện cùng nhóm món) |
| 53 | VI | [Nấu ăn:Ruốc](https://vi.wikibooks.org/wiki/N%E1%BA%A5u_%C4%83n:Ru%E1%BB%91c) | Chưa ưu tiên đưa vào tập 100 món chuẩn hóa (đã đủ đại diện cùng nhóm món) |
| 54 | VI | [Nấu ăn:Xốt Béchamel](https://vi.wikibooks.org/wiki/N%E1%BA%A5u_%C4%83n:X%E1%BB%91t_B%C3%A9chamel) | Trang từ điển / bách khoa / xốt cơ bản hoặc bài ngoài chủ đề công thức món hoàn chỉnh |
| 55 | VI | [Bún cá rô đồng Hải Dương](https://vi.wikibooks.org/wiki/B%C3%BAn_c%C3%A1_r%C3%B4_%C4%91%E1%BB%93ng_H%E1%BA%A3i_D%C6%B0%C6%A1ng) | Chưa ưu tiên đưa vào tập 100 món chuẩn hóa (đã đủ đại diện cùng nhóm món) |
| 56 | VI | [Ca dao A - Z](https://vi.wikibooks.org/wiki/Ca_dao_A_-_Z) | Trang từ điển / bách khoa / xốt cơ bản hoặc bài ngoài chủ đề công thức món hoàn chỉnh |
| 57 | VI | [Lạc long quân và Âu cơ](https://vi.wikibooks.org/wiki/L%E1%BA%A1c_long_qu%C3%A2n_v%C3%A0_%C3%82u_c%C6%A1) | Trang từ điển / bách khoa / xốt cơ bản hoặc bài ngoài chủ đề công thức món hoàn chỉnh |
| 58 | VI | [Sách Ca dao](https://vi.wikibooks.org/wiki/S%C3%A1ch_Ca_dao) | Trang từ điển / bách khoa / xốt cơ bản hoặc bài ngoài chủ đề công thức món hoàn chỉnh |
| 59 | VI | [Nấu ăn:Bánh mì chiên tôm](https://vi.wikibooks.org/wiki/N%E1%BA%A5u_%C4%83n:B%C3%A1nh_m%C3%AC_chi%C3%AAn_t%C3%B4m) | Chưa ưu tiên đưa vào tập 100 món chuẩn hóa (đã đủ đại diện cùng nhóm món) |
| 60 | VI | [Nấu ăn:Bánh tôm chiên](https://vi.wikibooks.org/wiki/N%E1%BA%A5u_%C4%83n:B%C3%A1nh_t%C3%B4m_chi%C3%AAn) | Chưa ưu tiên đưa vào tập 100 món chuẩn hóa (đã đủ đại diện cùng nhóm món) |
| 61 | VI | [Nấu ăn:Bí rợ bào chiên](https://vi.wikibooks.org/wiki/N%E1%BA%A5u_%C4%83n:B%C3%AD_r%E1%BB%A3_b%C3%A0o_chi%C3%AAn) | Chưa ưu tiên đưa vào tập 100 món chuẩn hóa (đã đủ đại diện cùng nhóm món) |
| 62 | VI | [Nấu ăn:Bò cuộn trứng](https://vi.wikibooks.org/wiki/N%E1%BA%A5u_%C4%83n:B%C3%B2_cu%E1%BB%99n_tr%E1%BB%A9ng) | Chưa ưu tiên đưa vào tập 100 món chuẩn hóa (đã đủ đại diện cùng nhóm món) |
| 63 | VI | [Nấu ăn:Bò cặp vách](https://vi.wikibooks.org/wiki/N%E1%BA%A5u_%C4%83n:B%C3%B2_c%E1%BA%B7p_v%C3%A1ch) | Chưa ưu tiên đưa vào tập 100 món chuẩn hóa (đã đủ đại diện cùng nhóm món) |
| 64 | VI | [Nấu ăn:Bún khô xào giòn](https://vi.wikibooks.org/wiki/N%E1%BA%A5u_%C4%83n:B%C3%BAn_kh%C3%B4_x%C3%A0o_gi%C3%B2n) | Trang từ điển / bách khoa / xốt cơ bản hoặc bài ngoài chủ đề công thức món hoàn chỉnh |
| 65 | VI | [Nấu ăn:Bột chiên](https://vi.wikibooks.org/wiki/N%E1%BA%A5u_%C4%83n:B%E1%BB%99t_chi%C3%AAn) | Chưa ưu tiên đưa vào tập 100 món chuẩn hóa (đã đủ đại diện cùng nhóm món) |
| 66 | VI | [Nấu ăn:Canh kim chi ức gà](https://vi.wikibooks.org/wiki/N%E1%BA%A5u_%C4%83n:Canh_kim_chi_%E1%BB%A9c_g%C3%A0) | Chưa ưu tiên đưa vào tập 100 món chuẩn hóa (đã đủ đại diện cùng nhóm món) |
| 67 | VI | [Nấu ăn:Cá viên chiên](https://vi.wikibooks.org/wiki/N%E1%BA%A5u_%C4%83n:C%C3%A1_vi%C3%AAn_chi%C3%AAn) | Chưa ưu tiên đưa vào tập 100 món chuẩn hóa (đã đủ đại diện cùng nhóm món) |
| 68 | VI | [Nấu ăn:Cơm gà rô ti đút lò](https://vi.wikibooks.org/wiki/N%E1%BA%A5u_%C4%83n:C%C6%A1m_g%C3%A0_r%C3%B4_ti_%C4%91%C3%BAt_l%C3%B2) | Chưa ưu tiên đưa vào tập 100 món chuẩn hóa (đã đủ đại diện cùng nhóm món) |
| 69 | VI | [Nấu ăn:Khoai môn chiên ngũ sắc](https://vi.wikibooks.org/wiki/N%E1%BA%A5u_%C4%83n:Khoai_m%C3%B4n_chi%C3%AAn_ng%C5%A9_s%E1%BA%AFc) | Chưa ưu tiên đưa vào tập 100 món chuẩn hóa (đã đủ đại diện cùng nhóm món) |
| 70 | VI | [Nấu ăn:Khoai tây chiên kiểu Đức](https://vi.wikibooks.org/wiki/N%E1%BA%A5u_%C4%83n:Khoai_t%C3%A2y_chi%C3%AAn_ki%E1%BB%83u_%C4%90%E1%BB%A9c) | Chưa ưu tiên đưa vào tập 100 món chuẩn hóa (đã đủ đại diện cùng nhóm món) |
| 71 | VI | [Nấu ăn:Lẩu cua đồng đơn giản](https://vi.wikibooks.org/wiki/N%E1%BA%A5u_%C4%83n:L%E1%BA%A9u_cua_%C4%91%E1%BB%93ng_%C4%91%C6%A1n_gi%E1%BA%A3n) | Chưa ưu tiên đưa vào tập 100 món chuẩn hóa (đã đủ đại diện cùng nhóm món) |
| 72 | VI | [Nấu ăn:Pad Thái](https://vi.wikibooks.org/wiki/N%E1%BA%A5u_%C4%83n:Pad_Th%C3%A1i) | Món ăn nguồn gốc nước ngoài, ưu tiên món ăn gia đình Việt Nam |
| 73 | VI | [Nấu ăn:Trứng vịt lộn](https://vi.wikibooks.org/wiki/N%E1%BA%A5u_%C4%83n:Tr%E1%BB%A9ng_v%E1%BB%8Bt_l%E1%BB%99n) | Chưa ưu tiên đưa vào tập 100 món chuẩn hóa (đã đủ đại diện cùng nhóm món) |
| 74 | VI | [Nấu ăn:Tào phớ](https://vi.wikibooks.org/wiki/N%E1%BA%A5u_%C4%83n:T%C3%A0o_ph%E1%BB%9B) | Chưa ưu tiên đưa vào tập 100 món chuẩn hóa (đã đủ đại diện cùng nhóm món) |
| 75 | VI | [Nấu ăn:Tương Nam Đàn](https://vi.wikibooks.org/wiki/N%E1%BA%A5u_%C4%83n:T%C6%B0%C6%A1ng_Nam_%C4%90%C3%A0n) | Chưa ưu tiên đưa vào tập 100 món chuẩn hóa (đã đủ đại diện cùng nhóm món) |
| 76 | VI | [Nấu ăn:Đường nho](https://vi.wikibooks.org/wiki/N%E1%BA%A5u_%C4%83n:%C4%90%C6%B0%E1%BB%9Dng_nho) | Trang từ điển / bách khoa / xốt cơ bản hoặc bài ngoài chủ đề công thức món hoàn chỉnh |
| 77 | VI | [Nấu ăn:Ốc nhồi nấu chuối](https://vi.wikibooks.org/wiki/N%E1%BA%A5u_%C4%83n:%E1%BB%90c_nh%E1%BB%93i_n%E1%BA%A5u_chu%E1%BB%91i) | Chưa ưu tiên đưa vào tập 100 món chuẩn hóa (đã đủ đại diện cùng nhóm món) |
| 78 | VI | [Dược thảo](https://vi.wikibooks.org/wiki/D%C6%B0%E1%BB%A3c_th%E1%BA%A3o) | Trang từ điển / bách khoa / xốt cơ bản hoặc bài ngoài chủ đề công thức món hoàn chỉnh |
| 79 | VI | [Phong thủy](https://vi.wikibooks.org/wiki/Phong_th%E1%BB%A7y) | Trang từ điển / bách khoa / xốt cơ bản hoặc bài ngoài chủ đề công thức món hoàn chỉnh |
| 80 | VI | [TÌm hiểu về Lịch](https://vi.wikibooks.org/wiki/T%C3%8Cm_hi%E1%BB%83u_v%E1%BB%81_L%E1%BB%8Bch) | Trang từ điển / bách khoa / xốt cơ bản hoặc bài ngoài chủ đề công thức món hoàn chỉnh |
| 81 | VI | [Xôi](https://vi.wikibooks.org/wiki/X%C3%B4i) | Trang từ điển / bách khoa / xốt cơ bản hoặc bài ngoài chủ đề công thức món hoàn chỉnh |
| 82 | VI | [Zeus](https://vi.wikibooks.org/wiki/Zeus) | Trang từ điển / bách khoa / xốt cơ bản hoặc bài ngoài chủ đề công thức món hoàn chỉnh |
| 83 | VI | [Nấu ăn:Benachin](https://vi.wikibooks.org/wiki/N%E1%BA%A5u_%C4%83n:Benachin) | Món ăn nguồn gốc nước ngoài, ưu tiên món ăn gia đình Việt Nam |
| 84 | VI | [Nấu ăn:Bigos](https://vi.wikibooks.org/wiki/N%E1%BA%A5u_%C4%83n:Bigos) | Món ăn nguồn gốc nước ngoài, ưu tiên món ăn gia đình Việt Nam |
| 85 | VI | [Nấu ăn:Bào ngư xào cá mú](https://vi.wikibooks.org/wiki/N%E1%BA%A5u_%C4%83n:B%C3%A0o_ng%C6%B0_x%C3%A0o_c%C3%A1_m%C3%BA) | Chưa ưu tiên đưa vào tập 100 món chuẩn hóa (đã đủ đại diện cùng nhóm món) |
| 86 | VI | [Nấu ăn:Bánh khúc](https://vi.wikibooks.org/wiki/N%E1%BA%A5u_%C4%83n:B%C3%A1nh_kh%C3%BAc) | Chưa ưu tiên đưa vào tập 100 món chuẩn hóa (đã đủ đại diện cùng nhóm món) |
| 87 | VI | [Nấu ăn:Bún](https://vi.wikibooks.org/wiki/N%E1%BA%A5u_%C4%83n:B%C3%BAn) | Trang từ điển / bách khoa / xốt cơ bản hoặc bài ngoài chủ đề công thức món hoàn chỉnh |
| 88 | VI | [Nấu ăn:Bún gạo lứt trộn ức gà](https://vi.wikibooks.org/wiki/N%E1%BA%A5u_%C4%83n:B%C3%BAn_g%E1%BA%A1o_l%E1%BB%A9t_tr%E1%BB%99n_%E1%BB%A9c_g%C3%A0) | Trang từ điển / bách khoa / xốt cơ bản hoặc bài ngoài chủ đề công thức món hoàn chỉnh |
| 89 | VI | [Nấu ăn:Bún hoa](https://vi.wikibooks.org/wiki/N%E1%BA%A5u_%C4%83n:B%C3%BAn_hoa) | Trang từ điển / bách khoa / xốt cơ bản hoặc bài ngoài chủ đề công thức món hoàn chỉnh |
| 90 | VI | [Nấu ăn:Cuốn diếp](https://vi.wikibooks.org/wiki/N%E1%BA%A5u_%C4%83n:Cu%E1%BB%91n_di%E1%BA%BFp) | Chưa ưu tiên đưa vào tập 100 món chuẩn hóa (đã đủ đại diện cùng nhóm món) |
| 91 | VI | [Nấu ăn:Cá bống đục kho cải chua](https://vi.wikibooks.org/wiki/N%E1%BA%A5u_%C4%83n:C%C3%A1_b%E1%BB%91ng_%C4%91%E1%BB%A5c_kho_c%E1%BA%A3i_chua) | Chưa ưu tiên đưa vào tập 100 món chuẩn hóa (đã đủ đại diện cùng nhóm món) |
| 92 | VI | [Nấu ăn:Cá mùi kho củ cải](https://vi.wikibooks.org/wiki/N%E1%BA%A5u_%C4%83n:C%C3%A1_m%C3%B9i_kho_c%E1%BB%A7_c%E1%BA%A3i) | Chưa ưu tiên đưa vào tập 100 món chuẩn hóa (đã đủ đại diện cùng nhóm món) |
| 93 | VI | [Nấu ăn:Cá ngừ hấp cải rổ](https://vi.wikibooks.org/wiki/N%E1%BA%A5u_%C4%83n:C%C3%A1_ng%E1%BB%AB_h%E1%BA%A5p_c%E1%BA%A3i_r%E1%BB%95) | Chưa ưu tiên đưa vào tập 100 món chuẩn hóa (đã đủ đại diện cùng nhóm món) |
| 94 | VI | [Nấu ăn:Cơm thái cực](https://vi.wikibooks.org/wiki/N%E1%BA%A5u_%C4%83n:C%C6%A1m_th%C3%A1i_c%E1%BB%B1c) | Chưa ưu tiên đưa vào tập 100 món chuẩn hóa (đã đủ đại diện cùng nhóm món) |
| 95 | VI | [Nấu ăn:Gân bò xào sa tế](https://vi.wikibooks.org/wiki/N%E1%BA%A5u_%C4%83n:G%C3%A2n_b%C3%B2_x%C3%A0o_sa_t%E1%BA%BF) | Chưa ưu tiên đưa vào tập 100 món chuẩn hóa (đã đủ đại diện cùng nhóm món) |
| 96 | VI | [Nấu ăn:Kimchi-jjigae](https://vi.wikibooks.org/wiki/N%E1%BA%A5u_%C4%83n:Kimchi-jjigae) | Món ăn nguồn gốc nước ngoài, ưu tiên món ăn gia đình Việt Nam |
| 97 | VI | [Nấu ăn:Mayonne](https://vi.wikibooks.org/wiki/N%E1%BA%A5u_%C4%83n:Mayonne) | Trang từ điển / bách khoa / xốt cơ bản hoặc bài ngoài chủ đề công thức món hoàn chỉnh |
| 98 | VI | [Nấu ăn:Rau thơm](https://vi.wikibooks.org/wiki/N%E1%BA%A5u_%C4%83n:Rau_th%C6%A1m) | Trang từ điển / bách khoa / xốt cơ bản hoặc bài ngoài chủ đề công thức món hoàn chỉnh |
| 99 | VI | [Nấu ăn:Súp kem bông cải xanh](https://vi.wikibooks.org/wiki/N%E1%BA%A5u_%C4%83n:S%C3%BAp_kem_b%C3%B4ng_c%E1%BA%A3i_xanh) | Chưa ưu tiên đưa vào tập 100 món chuẩn hóa (đã đủ đại diện cùng nhóm món) |
| 100 | VI | [Nấu ăn:Thịt dê xào sả ớt](https://vi.wikibooks.org/wiki/N%E1%BA%A5u_%C4%83n:Th%E1%BB%8Bt_d%C3%AA_x%C3%A0o_s%E1%BA%A3_%E1%BB%9Bt) | Chưa ưu tiên đưa vào tập 100 món chuẩn hóa (đã đủ đại diện cùng nhóm món) |
| 101 | VI | [Ares](https://vi.wikibooks.org/wiki/Ares) | Trang từ điển / bách khoa / xốt cơ bản hoặc bài ngoài chủ đề công thức món hoàn chỉnh |
| 102 | VI | [Chiến công của Hercules](https://vi.wikibooks.org/wiki/Chi%E1%BA%BFn_c%C3%B4ng_c%E1%BB%A7a_Hercules) | Trang từ điển / bách khoa / xốt cơ bản hoặc bài ngoài chủ đề công thức món hoàn chỉnh |
| 103 | VI | [Thảo dược](https://vi.wikibooks.org/wiki/Th%E1%BA%A3o_d%C6%B0%E1%BB%A3c) | Trang từ điển / bách khoa / xốt cơ bản hoặc bài ngoài chủ đề công thức món hoàn chỉnh |
| 104 | EN | [Cookbook:Egg Soda](https://en.wikibooks.org/wiki/Cookbook:Egg_Soda) | Chưa ưu tiên đưa vào tập 100 món chuẩn hóa (đã đủ đại diện cùng nhóm món) |
| 105 | EN | [Cookbook:Nem Assembly](https://en.wikibooks.org/wiki/Cookbook:Nem_Assembly) | Nước chấm / phụ liệu / hướng dẫn cuốn phụ trợ, không phải món ăn độc lập |
| 106 | EN | [Cookbook:Vietnamese Caramel Sauce (Nước Maøu)](https://en.wikibooks.org/wiki/Cookbook:Vietnamese_Caramel_Sauce_(N%C6%B0%E1%BB%9Bc_Ma%C3%B8u)) | Nước chấm / phụ liệu / hướng dẫn cuốn phụ trợ, không phải món ăn độc lập |
