# YUMIE — THUẬT TOÁN GỢI Ý MÓN ĂN ("HÔM NAY NẤU GÌ?")

## 1. Mục tiêu và phạm vi

- Tính năng "Hôm nay nấu gì?" hoạt động **100% cục bộ bằng Java trên Android** dựa trên dữ liệu công thức thật đã xuất bản (`status = 'published'`) tải từ Supabase REST API qua `RecipeDAO.getPublishedRecipesForRecommendation(...)`.
- Không sử dụng Python Backend, LLM, RAG, embedding hay thư viện AI ngoài (thuộc phạm viPhase 7.7 không triển khai).
- Đảm bảo phản hồi nhanh, minh bạch, giải thích được lý do gợi ý và không đánh lừa người dùng khi dữ liệu thời gian còn thiếu (`total_minutes IS NULL`).

---

## 2. Dữ liệu đầu vào từ Supabase

Mỗi công thức `published` được tải kèm danh sách rút gọn nguyên liệu liên kết:

- `recipes`: `id`, `title`, `description`, `image_url`, `prep_minutes`, `cook_minutes`, `total_minutes`, `servings`, `difficulty`, `meal_types`, `dish_type`, `is_soup`, `cost_level`, `time_is_estimate`.
- Nhúng `recipe_ingredients(is_optional, ingredients(id, ingredient_group))`.
- Chỉ lấy các liên kết **bắt buộc** (`is_optional = false`) khi tính mức độ khớp nguyên liệu để các gia vị tùy chọn không làm phồng sai điểm số.
- Giá trị `ingredient_group` hợp lệ theo Schema V2 (`9` nhóm): `trung`, `thit`, `ca`, `rau`, `dau_hu`, `ca_chua`, `ga`, `mi_bun`, `khac`.

---

## 3. Ràng buộc bắt buộc (Hard Constraints)

Trước khi chấm điểm, mỗi công thức phải thỏa toàn bộ ràng buộc bắt buộc tương ứng với lựa chọn của người dùng trong `WhatToCookBottomSheet`:

| Tiêu chí | Lựa chọn người dùng | Điều kiện bắt buộc trên `Recipe` |
| --- | --- | --- |
| Bữa ăn (`mealCode`) | `sang` / `trua` / `toi` | `meal_types` chứa mã bữa ăn tương ứng (nếu không chọn bữa, bỏ qua điều kiện) |
| Thời gian (`timeBand`) | `under_15` (`< 15 phút`) | `total_minutes != null && total_minutes < 15` |
| Thời gian (`timeBand`) | `15_to_30` (`15–30 phút`) | `total_minutes != null && total_minutes >= 15 && total_minutes <= 30` |
| Thời gian (`timeBand`) | `over_30` (`> 30 phút`) | `total_minutes != null && total_minutes > 30` |
| Thời gian (`timeBand`) | Không chọn (`TIME_ANY`) | Chấp nhận mọi `total_minutes`, kể cả `NULL` |
| Sở thích (`preference`) | `vegan` (Món chay) | `dish_type = 'mon_chay'` |
| Sở thích (`preference`) | `broth` (Có nước / Canh) | `is_soup = true || dish_type = 'mon_nuoc'` |
| Sở thích (`preference`) | `savory` (Món mặn) | `dish_type = 'mon_man'` |
| Sở thích (`preference`) | `any` (Gì cũng được) | Không giới hạn `dish_type` / `is_soup` |

**Lưu ý trung thực dữ liệu:** Khi người dùng chọn khoảng thời gian cụ thể, mọi công thức có `total_minutes = NULL` **bị loại** khỏi tập khớp chuẩn (`exactResults`). Hệ thống hiển thị rõ tổng số công thức có dữ liệu thời gian trên banner của `RecommendationResultsActivity`. Với các món có `time_is_estimate = true`, giao diện luôn hiển thị tiền tố `"Khoảng ... phút"`.

---

## 4. Chuẩn hóa nhóm nguyên liệu và công thức chấm điểm

### 4.1. Khử trùng lặp nhóm nguyên liệu

- Mỗi công thức được trích xuất thành một tập `Set<String>` các `ingredient_group` duy nhất từ những nguyên liệu có `is_optional = false`.
- Nhờ dùng `Set`, một công thức chứa 3 loại rau (`rau muống`, `hành lá`, `ngò`) vẫn chỉ được tính **1 lần** cho nhóm `rau`, tránh lệch điểm.

### 4.2. Công thức tính điểm `matchScore` (`0..100`)

Gọi tập tiêu chí được người dùng chọn là các trọng số $w_i$ và mức đạt chuẩn hóa $m_i \in [0, 1]$:

- **Bữa ăn** ($w_{\text{meal}} = 20$): $m_{\text{meal}} = 1$ nếu thỏa.
- **Thời gian** ($w_{\text{time}} = 20$): $m_{\text{time}} = 1$ nếu thỏa, $0$ nếu không thỏa (chỉ xuất hiện trong danh sách `outOfTimeBandResults` khi người dùng **chủ động bấm xem**).
- **Sở thích** ($w_{\text{pref}} = 20$): $m_{\text{pref}} = 1$ nếu thỏa.
- **Nguyên liệu** ($w_{\text{ing}} = 40$): $m_{\text{ing}} = \frac{|\text{nhóm khớp}|}{|\text{nhóm người dùng chọn}|} \in [0, 1]$.

Điểm phù hợp:

$$\text{matchScore} = \operatorname{round}\left(100 \times \frac{\sum w_i \cdot m_i}{\sum w_i}\right)$$

Khi người dùng không chọn tiêu chí nào ($\sum w_i = 0$), `hasScoredMatch = false` và `matchScore = 0`; giao diện hiển thị huy hiệu trung thực **`"Gợi ý mở"`** (tuyệt đối **không** bịa điểm phần trăm `%` vô căn cứ).

---

## 5. Thứ tự ưu tiên, Nới lỏng có xác nhận và "Đổi gợi ý"

1. **Nhánh chuẩn (`exactResults`):** Thỏa **toàn bộ ràng buộc bắt buộc** (`mealOk && timeOk && prefOk`). Nếu người dùng có chọn nhóm nguyên liệu, mọi món khớp từ `1` nhóm trở lên có điểm cao hơn và xếp phía trên các món thỏa ràng buộc bắt buộc nhưng chưa khớp nguyên liệu. Sắp xếp giảm dần theo: `matchScore DESC` → `matchedIngredientGroupsCount DESC` → có `imageUrl` → `totalMinutes ASC` (có thời gian xếp trước `NULL`) → `title ASC`.
2. **Không tự nới lỏng ràng buộc thời gian (`outOfTimeBandResults`):**
   - Nếu người dùng đã chọn khoảng thời gian cụ thể (`under_15`, `15_to_30`, `over_30`) mà `exactResults` rỗng, hệ thống **không** tự động đổ món sai thời gian vào kết quả chính mà hiển thị trạng thái rỗng trung thực.
   - Ứng viên giữ nguyên `mealOk && prefOk` (tuyệt đối không vi phạm `Món chay`, `Món mặn`, `Có nước`) được đặt vào `outOfTimeBandResults` với giải thích chiều chênh lệch chính xác (`ngắn hơn mức Trên 30 phút`, `nhanh hơn mức 15–30 phút`, hoặc `dài hơn mức Dưới 15 phút`). Người dùng phải **chủ động bấm nút** `"Xem N món khác khoảng thời gian"` mới hiển thị nhóm này.
3. **Nút "Đổi gợi ý" (`shuffleSuggestionsPreservingOrderBand`):** Chỉ xoay vòng các món nằm **trong cùng một nhóm đồng hạng** `(fallback, hasScoredMatch, matchScore, matchedIngredientGroupsCount)`, đảm bảo bất biến `matchScore(i) >= matchScore(i+1)` luôn được giữ nguyên tuyệt đối.
