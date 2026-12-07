# Từ điển dữ liệu và quy tắc phân loại — Yumie Giai đoạn 6.1

Tài liệu này quy định chuẩn phân loại thống nhất giữa kho dữ liệu (`data/*.json`, `sql/004_import_wiki_recipes.sql`), Yumie Admin Web (`js/recipe-dao.js`, `js/ingredient-dao.js`) và giao diện lọc/gợi ý trên ứng dụng Android (`bottom_sheet_what_to_cook.xml`, `strings.xml`).

## 1. Phân loại công thức (`public.recipes`)

### 1.1. `dish_type` và `is_soup`

| `dish_type` | `is_soup` | Ý nghĩa & phạm vi áp dụng trong Yumie |
|---|---|---|
| `mon_nuoc` | `true` | Món nước mặn dùng chan hoặc ăn nóng bằng tô: **phở nước, bún nước, hủ tiếu nước, bánh canh, bánh đa nước, canh mặn, xúp, cháo**. |
| `mon_man` | `false` | Món mặn ăn cùng cơm hoặc món khô/trộn: **kho, chiên, xào, nướng, luộc, gỏi mặn, cơm, bún trộn/bún đậu** và các **món om** (`Vịt om sấu`, `Ốc nấu chuối đậu` dù có nước om nhưng là món mặn dùng kèm cơm/bún, không phải canh hay bún phở nước). |
| `mon_chay` | `true` hoặc `false` | Món thuần thực vật (không thịt, gia cầm, hải sản, trứng, sữa, nước mắm mặn, mắm tôm, dầu hào mặn). Nếu là món bún/hủ tiếu chay có nước dùng (`Bún bò chay`, `Hủ tiếu chay`) thì giữ `dish_type = 'mon_chay'` và `is_soup = true`; các món xào, kho, hấp, chiên, bún trộn chay đặt `is_soup = false`. |
| `khac` | `false` | Món bánh (`Bánh mì`, `Bánh xèo`, `Bánh bột lọc`, `Bánh chưng`, `Bánh đúc nóng`), món cuốn (`Gỏi cuốn`, `Bò bía`, `Phở cuốn`), xôi, chè và đồ chấm/ăn vặt (`Kho quẹt`, `Bánh tráng trộn`). Món chè luôn giữ `is_soup = false` để không lẫn vào bộ lọc **Món canh / Món nước**. |

### 1.2. Quy tắc kiểm duyệt món chay (`mon_chay`)

- **Loại trừ hoàn toàn:** Thịt động vật, hải sản, nước mắm mặn, dầu hào thường, hạt nêm thịt/xương, mắm tôm/mắm ruốc, **trứng** (ví dụ `Canh nấm đậu phụ` trên Wikibooks có lòng trắng trứng và `Xúp bí đao` có lòng trắng trứng đều được phân loại `mon_nuoc`, không gắn `mon_chay`).
- **Gia vị/nguyên liệu dễ lẫn:**
  - `Bún bò chay` & `Cao lầu chay`: đổi sang **`Sa tế chay`** và ghi chú chọn loại không tôm khô.
  - `Hoành thánh` (`Cao lầu chay`): ghi chú chọn vỏ hoành thánh chay không trứng.
  - `Chả chay`, `Sườn non chay`, `Hạt nêm chay`, `Dầu hào chay`, `Nước mắm chay`: chuẩn hóa rõ nguyên liệu chay.
  - **Ăn chay trường / Ngũ Tân:** Các món thuần thực vật phổ thông có dùng `hành lá`, `hành tím` hoặc `tỏi` (`Nấm kim châm hấp nước tương`, `Hoa cải xào nấm chao`, `Khoai tây xào cà chua`, `Bún nước tương`, `Bún trộn chay`) vẫn được xếp `mon_chay` (plant-based) nhưng có ghi chú rõ trong `tips` hoặc phần nguyên liệu để người ăn chay Ngũ Tân bỏ hoặc thay bằng `Hành boa rô`.

### 1.3. `meal_types`, `difficulty` và `cost_level`

- **`meal_types` (`text[]`, không rỗng):** Tập hợp con của `['sang', 'trua', 'toi']`:
  - `sang`: phở, bún/hủ tiếu/bánh canh, cháo, xôi, bánh mì, bánh đúc nóng, trứng ốp la, cơm rang/chiên, mì xào.
  - `trua` / `toi`: các món mặn ăn cơm, canh, xào, bún/phở/cơm và món chay chính.
- **`difficulty` (`de` | `trung_binh` | `kho`):** **Nhãn đánh giá biên tập tương đối** kết hợp thang độ khó (nếu nguồn có ghi) và số công đoạn kỹ thuật:
  - `de`: thao tác đơn giản (luộc, chiên, xào nhanh, canh cơ bản, 1–4 bước ngắn).
  - `trung_binh`: nhiều công đoạn hoặc cần canh độ sánh/hầm/chiên cuốn nhiều lớp.
  - `kho`: nấu lâu nhiều giờ, nhiều thành phần phụ trợ phức tạp (`Phở bò`, `Phở gà`, `Bún bung`, `Bún ốc`, `Bánh đa cua`, `Cơm sườn nướng`, `Bánh chưng`).
- **`cost_level` (`thap` | `vua` | `cao`):** **Nhãn ước lượng chi phí tương đối mang tính biên tập** dựa trên mặt bằng nguyên liệu đạm/gia vị phổ thông tại hộ gia đình Việt Nam, **không** phải kết quả khảo sát giá bán lẻ thực tế:
  - `thap`: nguyên liệu bình dân phổ biến hằng ngày (trứng, đậu hũ, rau củ, nấm thông thường, cá cơm/cá nục/cá basa, cơm nguội, bún).
  - `vua`: thịt heo, thịt gà, tôm, cá lóc/cá bống hoặc kết hợp nhiều nhóm nguyên liệu gia đình.
  - `cao`: nguyên liệu giá thành cao hoặc nhiều loại hải sản/thịt/sản phẩm đặc sản cùng lúc (thịt bò thăn, cua, mực, vịt, lạp xưởng + chả + nhiều loại topping, kem tươi whipping cream).

## 2. Danh mục 9 nhóm nguyên liệu (`public.ingredients.ingredient_group`)

Tám nhóm đầu ánh xạ trực tiếp với 8 chip chọn nguyên liệu trong `bottom_sheet_what_to_cook.xml`; nhóm thứ chín (`khac`) chứa gia vị, chất tạo hương/chua, tinh bột và đồ khô để giữ kết quả lọc nguyên liệu chính sạch sẽ:

| Mã `ingredient_group` | Nhãn Admin / Android | Quy tắc xếp nhóm | Số lượng hiện tại |
|---|---|---|---:|
| `trung` | Trứng | `Trứng gà`, `Trứng vịt`, `Trứng cút`. | 3 |
| `thit` | Thịt heo / bò | Thịt heo, bò, vịt, nội tạng, chả thịt, giò sống, lạp xưởng, pa tê, xúc xích. | 27 |
| `ga` | Thịt gà / gia cầm | `Thịt gà`, `Cánh gà`, `Đùi gà`. | 3 |
| `ca` | Cá & thủy hải sản | Cá các loại, chả cá, tôm tươi/khô, mực tươi/khô, cua, ốc, hến, nghêu. | 16 |
| `dau_hu` | Đậu hũ | `Đậu hũ` và các chế phẩm protein đậu nành/mì căn thuần chay (`Tàu hũ ky`, `Sườn non chay`, `Chả chay`, `Mì căn`, `Chao trắng`). | 6 |
| `ca_chua` | Cà chua | `Cà chua` (tách riêng khớp đúng chip `Cà chua` trên Android). | 1 |
| `mi_bun` | Mì, bún & phở | Chỉ gồm các loại sợi mì/bún/phở: `Bánh phở`, `Bún tươi`, `Bún khô`, `Sợi hủ tiếu`, `Bánh canh`, `Bánh đa đỏ`, `Sợi cao lầu`, `Miến`, `Mì tôm`. (`Bánh mì`, `Bánh tráng`, `Hoành thánh` chuyển sang `khac` để tránh nhiễu chip `Mì / Bún`). | 9 |
| `rau` | Rau & thảo mộc | Rau ăn lá, củ quả nấu canh/xào, nấm ăn, dưa chua và rau thơm ăn kèm (`Ngò rí`, `Rau răm`, `Thì là`, `Lá mơ`...). Gia vị củ quả tạo mùi/vị (`Tỏi`, `Hành tím`, `Hành lá`, `Gừng`, `Sả`, `Ớt`, `Chanh`...) đặt sang `khac` để chip `Rau` chỉ gợi ý món thực sự có rau/củ/nấm. | 54 |
| `khac` | Gia vị & khác | Gia vị nêm nếm, nước chấm, gia vị tươi/khô, bột/gạo/đậu hạt, bánh tráng/bánh mì và phụ gia khác. | 88 |

## 3. Quy ước chuẩn hóa từ đồng nghĩa vùng miền (`ingredients.json`)

| Tên chuẩn lưu trong DB | Biến thể vùng miền / nguồn đã gộp về tên chuẩn | Ghi chú |
|---|---|---|
| `Đậu hũ` | Đậu phụ, đậu khuôn | Gồm đậu hũ trắng, đậu hũ non; phân biệt rõ biến thể trong `note` từng món. |
| `Dứa` | Thơm, khóm | Phân biệt `Dứa` ăn với `Lá dứa` (lá nếp). |
| `Ngò rí` | Rau mùi | Giữ nguyên `Ngò gai` (mùi tàu) và `Rau ngổ` (ngò om) là hai loại rau khác nhau. |
| `Dọc mùng` | Bạc hà (miền Nam) | Không gộp với lá bạc hà (mint). |
| `Củ sắn` | Củ đậu (miền Bắc) | Phân biệt với `Khoai mì` (sắn lát/bột củ mì ở miền Bắc dùng trong `Chè bà ba`). |
| `Nấm đông cô` | Nấm hương | Chuẩn hóa tên nấm hương thành `Nấm đông cô`. |
| `Nấm mèo` | Mộc nhĩ, nấm tai mèo | Chuẩn hóa về `Nấm mèo`. |
| `Hành boa rô` | Tỏi tây, boaro | Dùng phổ biến trong món chay và cơm chiên. |
| `Bột ngọt` | Mì chính | Tên chuẩn duy nhất `Bột ngọt`. |
| `Nước tương` | Xì dầu | Tên chuẩn duy nhất `Nước tương`. |
| `Giấm` | Dấm | Riêng `Dấm bỗng` (giấm hèm rượu miền Bắc) giữ riêng vì đặc trưng hương vị bún bung/bún ốc. |
| `Tắc` | Quả quất | Chuẩn hóa về `Tắc`. |
| `Đậu phộng` | Lạc | Chuẩn hóa về `Đậu phộng`. |
| `Bún gạo` vs `Bún khô` | Bún gạo khô | Gộp về `Bún khô` (phân biệt với `Bún tươi`). |
| `Cơm nguội` vs `Gạo tẻ` | Cơm chín để nguội | Giữ riêng `Cơm nguội` cho món cơm rang/cơm chiên; `Gạo tẻ` dùng cho cháo/bột. |
