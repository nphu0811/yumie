<div align="center">

<img src="Yumie_Admin/assets/icons/yumie-logo.svg" alt="Yumie Logo" width="84" height="84" />

# Yumie — Hôm nay ăn gì ngon ta?

**Ứng dụng gợi ý & chia sẻ công thức món ăn Việt Nam, đi kèm cổng quản trị Yumie Admin Web và backend Supabase Cloud.**

<p>
  <img src="https://img.shields.io/badge/Android-API%2024--37-F97345?style=for-the-badge&logo=android&logoColor=white" alt="Android API 24-37" />
  <img src="https://img.shields.io/badge/Java-11-ED8B00?style=for-the-badge&logo=openjdk&logoColor=white" alt="Java 11" />
  <img src="https://img.shields.io/badge/Supabase-PostgreSQL%2017-3ECF8E?style=for-the-badge&logo=supabase&logoColor=white" alt="Supabase" />
  <img src="https://img.shields.io/badge/Edge%20Functions-Deno%20%2F%20TS-111827?style=for-the-badge&logo=deno&logoColor=white" alt="Edge Functions" />
  <img src="https://img.shields.io/badge/Admin%20Web-Vanilla%20JS-F59E0B?style=for-the-badge&logo=javascript&logoColor=white" alt="Vanilla JS" />
</p>

<p>
  <a href="#-giao-diện-ứng-dụng">Giao diện</a> •
  <a href="#-tính-năng-nổi-bật">Tính năng</a> •
  <a href="#-kiến-trúc-hệ-thống">Kiến trúc</a> •
  <a href="#-cấu-trúc-thư-mục">Cấu trúc</a> •
  <a href="#-dữ-liệu--bảo-mật">Dữ liệu & Bảo mật</a> •
  <a href="#-cài-đặt--chạy-dự-án">Cài đặt</a> •
  <a href="#-kiểm-thử">Kiểm thử</a>
</p>

</div>

---

## 🖼️ Giao diện ứng dụng

### Android App (`Light Mode` & `Dark Mode`)

| Trang chủ | Khám phá | Chi tiết công thức |
| :---: | :---: | :---: |
| <img src="Yumie/docs/live-acceptance/phase9_2_2_to_9_2_4/screens/01_home_light.png" width="230" alt="Trang chủ Yumie" /> | <img src="Yumie/docs/live-acceptance/phase9_2_2_to_9_2_4/screens/10_explore_light.png" width="230" alt="Khám phá món ăn" /> | <img src="Yumie/docs/live-acceptance/phase9_2_2_to_9_2_4/screens/07_detail_wiki_photo_top.png" width="230" alt="Chi tiết công thức Phở bò" /> |

| Vòng quay Yumie (Light) | Kết quả Vòng quay | Vòng quay Yumie (Dark) |
| :---: | :---: | :---: |
| <img src="Yumie/docs/live-acceptance/phase9_2_2_to_9_2_4/screens/02_wheel_auto_light.png" width="230" alt="Vòng quay Yumie Light" /> | <img src="Yumie/docs/live-acceptance/phase9_2_2_to_9_2_4/screens/03_wheel_result_dialog_light.png" width="230" alt="Kết quả Vòng quay Yumie" /> | <img src="Yumie/docs/live-acceptance/phase9_2_2_to_9_2_4/screens/16_wheel_auto_dark.png" width="230" alt="Vòng quay Yumie Dark" /> |

### Yumie Admin Web

<p align="center">
  <img src="Yumie_Admin/docs/phase5-dashboard-1440.png" width="49%" alt="Admin Dashboard" />
  <img src="Yumie/docs/live-acceptance/phase9_2_2_to_9_2_4/screens/admin_web_wiki_webp_drawer.png" width="49%" alt="Quản lý công thức Wiki kèm nguồn ảnh" />
</p>

---

## ✨ Tính năng nổi bật

### 📱 Ứng dụng Android (`Yumie/`)
Điều hướng 4 tab chính: **Trang chủ** • **Khám phá** • **Cộng đồng** • **Cá nhân**

- **Trang chủ thông minh:** Danh mục món ăn trực quan, banner mở nhanh Vòng quay Yumie, mục **Yêu thích** vuốt ngang, gợi ý món `< 30 phút` / món thịt / món canh (ưu tiên hiển thị món có ảnh hợp lệ).
- **Vòng quay Yumie (Custom View + `ValueAnimator`):**
  - **Chế độ Tự động:** chọn ngẫu nhiên `2–8` món công khai từ toàn bộ kho công thức.
  - **Chế độ Tùy chỉnh:** tự chọn `2–8` món từ *Tất cả món ăn* hoặc *Món yêu thích*, lưu cấu hình riêng theo từng tài khoản.
  - Hiệu ứng quay mượt `3.2–4.6s`, confetti chúc mừng và hộp thoại kết quả khớp kim chỉ 12 giờ.
- **Tìm kiếm & Bộ lọc tách biệt (`SearchActivity`):** 3 trạng thái rõ ràng (*Mặc định + Lịch sử theo tài khoản & 8 danh mục DB*, *Gợi ý động debounced 350ms*, *Kết quả phân trang kèm chip lọc nhanh*).
- **Chi tiết công thức & Ghi công bản quyền:** Đầy đủ nguyên liệu, định lượng, các bước nấu, mẹo hay, yêu thích và liên kết nguồn tác giả/giấy phép ảnh Wikimedia.
- **Cộng đồng & Công thức cá nhân:** Tạo/sửa/xóa công thức, tải ảnh qua `PickVisualMedia` (lưu tại bucket riêng tư), chuyển đổi trạng thái **Riêng tư ↔ Công khai**.
- **Tài khoản & Bảo mật:** Đăng nhập Email/Password hoặc Google (Credential Manager + OAuth), cắt & tải ảnh đại diện vuông (`AvatarCropActivity`), quản lý thông tin cá nhân riêng tư, **Light / Dark Mode**, và **xóa tài khoản an toàn** kèm xác thực lại (*re-auth*).

### 🖥️ Trang quản trị (`Yumie_Admin/`)
- Giao diện responsive Desktop (`1440px`) & Mobile (`390px`), xác thực quyền qua bảng `private.admin_users`.
- **Dashboard tổng quan:** Thống kê kho Wiki, bài Cộng đồng công khai, nguyên liệu và người dùng.
- **Quản lý kho công thức Wiki:** Tạo/sửa/xuất bản qua RPC nguyên tử `admin_save_recipe` (kiểm soát xung đột lạc quan `PT409`), xem ảnh WebP & thông tin attribution trong drawer.
- **Quản lý nguyên liệu:** Thêm/sửa/xóa nguyên liệu dùng chung.
- **Kiểm duyệt Cộng đồng:** Tách biệt bài Wiki và bài người dùng; chỉ xem bài `public` (tuyệt đối ẩn bài `private`), hỗ trợ gỡ bài vi phạm sang `removed` kèm ghi chú.
- **Quản lý người dùng:** Không làm lộ PII riêng tư (`user_private_details`).

### ⚡ Supabase Cloud (`supabase/` & `Yumie_Admin/sql/`)
- **13 SQL migrations (`001` → `013`)** + `hotfix_011` bao phủ schema, RPC, RLS, triggers và Storage policies.
- **Edge Function `delete-account` (`ACTIVE`, `--no-verify-jwt`):** Tự xác minh JWT bằng `auth.getUser()`, kiểm tra re-auth (`password`/`google`), lease chống trùng, khóa ghi DB/Storage trong lúc xóa, dọn cả 3 bucket và hỗ trợ đối soát server-only (`action: "reconcile"`).

---

## 🏗️ Kiến trúc hệ thống

```mermaid
flowchart LR
    subgraph Clients["Ứng dụng Client"]
        AND["Android App (Java + XML)<br/>Volley • Picasso • Credential Manager"]
        ADM["Yumie Admin Web<br/>HTML • CSS • Vanilla JS"]
    end

    subgraph Supa["Supabase Cloud (PostgreSQL 17)"]
        AUTH["Supabase Auth<br/>Email & Google OAuth"]
        API["PostgREST API & RPC<br/>RLS nghiêm ngặt theo role"]
        DB[("PostgreSQL<br/>public.* • private.*")]
        ST["Storage Buckets<br/>recipe-images (public)<br/>user-recipe-images (private)<br/>user-avatars (private)"]
        EF["Edge Function<br/>delete-account (v4)"]
    end

    AND -->|"Publishable Key / User JWT"| AUTH
    AND -->|"REST + RPC"| API
    AND -->|"Upload / Signed URL"| ST
    AND -->|"Bearer JWT + Re-auth"| EF

    ADM -->|"Admin JWT"| AUTH
    ADM -->|"REST + RPC"| API
    ADM -->|"Wiki Images"| ST

    API --> DB
    EF --> DB
    EF --> ST
    EF --> AUTH
```

---

## 📂 Cấu trúc thư mục

```text
Yumie/
├── Yumie/                          # Ứng dụng Android (Java 11, XML, Gradle KTS)
│   ├── app/src/main/java/com/example/yumie/
│   │   ├── activities/             # Main, Search, RecipeWheel, RecipeDetail, AddEditRecipe, AvatarCrop, AccountInfo...
│   │   ├── adapters/               # RecyclerView / ListView / GridView adapters
│   │   ├── dao/                    # AuthDAO, ProfileDAO, RecipeDAO, FavoriteDAO
│   │   ├── fragments/              # Home, Explore, Community, Profile, WheelCustomPicker
│   │   ├── models/                 # Recipe, Ingredient, Step, User...
│   │   ├── network/                # SupabaseConfig, Volley, PicassoHelper, StorageHelper
│   │   ├── utils/                  # SessionHelper, ThemeHelper, RecipeWheelHelper, Validators...
│   │   └── views/                  # Custom Views (RecipeWheelView, WheelConfettiView, SquareCropImageView)
│   ├── app/src/test/               # 11 JVM unit test suites (67 tests)
│   ├── app/src/androidTest/        # 5 Instrumentation test suites (23 tests)
│   └── docs/                       # Báo cáo nghiệm thu & bằng chứng live E2E
├── Yumie_Admin/                    # Cổng quản trị Web (HTML/CSS/JS thuần, không cần build)
│   ├── pages/                      # dashboard, recipes, recipe-form, ingredients, community, users
│   ├── js/                         # DAOs, UI controllers, Supabase client, auth guard
│   ├── css/                        # Design system cam ấm (#F97345) & kem (#FFF9F3)
│   ├── sql/                        # Migrations 001→013, hotfix_011, verify & rollback scripts
│   ├── scripts/                    # Migration ảnh Wiki & ảnh người dùng cũ
│   └── tests/                      # Unit, JSDOM, Playwright, PG18 concurrency & Edge tests
├── supabase/
│   └── functions/delete-account/   # Edge Function (index.ts, handler.ts)
├── CODING_STYLE.md                 # Quy chuẩn mã nguồn của dự án
└── README.md
```

---

## 🗄️ Dữ liệu & Bảo mật

| Bảng / Bucket | Quy mô chuẩn | Quyền truy cập |
| --- | ---: | --- |
| `public.recipes` (Wiki) | **100** món (`66` ảnh WebP, `34` placeholder) | Public read (`published + public`); Admin write |
| `public.ingredients` | **207** nguyên liệu | Public read; Admin write |
| `public.recipe_ingredients` | **1,210** liên kết | Public read theo công thức |
| `public.recipe_steps` | **351** bước nấu | Public read theo công thức |
| `public.profiles` | Theo tài khoản | Owner read/update; ẩn với `anon`; khóa ghi avatar qua RPC |
| `public.favorites` | Theo tài khoản | Owner-only RLS |
| `public.user_private_details` | SĐT / ngày sinh | Owner-only RLS (Admin không đọc) |
| `private.admin_users` | Danh sách quản trị | Schema `private`, không expose qua Data API |
| `private.account_deletion_jobs` | Đối soát & khóa JWT cũ | Service-role / SQL admin only |
| `storage.recipe-images` | **66** file `.webp` (`5 MB` max) | Public read; Admin/service write |
| `storage.user-recipe-images` | Riêng tư (`5 MB` max) | Owner hoặc bài `published + public` |
| `storage.user-avatars` | Riêng tư (`2 MB` max) | Owner hoặc tác giả có bài `published + public` |

> [!IMPORTANT]
> **Nguyên tắc bảo mật:** Repository **chỉ** chứa `SUPABASE_URL` và `publishable key` công khai phía client. Tuyệt đối không commit `service_role` key, mật khẩu DB, file `.keystore`/`.jks` hay bản backup dữ liệu. Xem chi tiết tại [RLS_PERMISSION_MATRIX.md](Yumie/docs/RLS_PERMISSION_MATRIX.md).

---

## 🚀 Cài đặt & chạy dự án

### Yêu cầu môi trường
- **Android:** Android Studio mới nhất, JDK 11+, Android SDK **API 37** (`minSdk = 24`)
- **Admin Web:** Trình duyệt hiện đại & máy chủ tĩnh bất kỳ (VS Code Live Server, `python -m http.server`, `npx serve`)
- **Backend Tests (tùy chọn):** Node.js 20+, PostgreSQL 18 (cho suite kiểm thử cục bộ)

### 1. Chạy ứng dụng Android (`Yumie/`)
```bash
# Clone repository
git clone https://github.com/nphu0811/yumie.git
cd yumie/Yumie

# Build Debug APK & chạy Unit Test
./gradlew :app:assembleDebug :app:testDebugUnitTest
```
Mở thư mục `Yumie/` bằng **Android Studio**, chờ Gradle Sync hoàn tất và chạy trên máy ảo hoặc thiết bị thật (API 24+).

### 2. Chạy cổng quản trị (`Yumie_Admin/`)
```bash
cd Yumie_Admin
# Dùng Python
python -m http.server 8080
# Hoặc Node.js
npx serve -l 8080
```
Truy cập `http://localhost:8080/login.html` và đăng nhập bằng tài khoản có quyền trong `private.admin_users`.

### 3. Triển khai Supabase (nếu tự dựng project mới)
Xem đầy đủ thứ tự chạy migration `001` → `013`, `hotfix_011`, Edge Function `delete-account` và hướng dẫn đối soát tại [PENDING_MIGRATIONS.md](Yumie/docs/PENDING_MIGRATIONS.md).

```bash
# Triển khai Edge Function delete-account
supabase functions deploy delete-account --no-verify-jwt
```

---

## ✅ Kiểm thử

Tổng hợp kết quả nghiệm thu cuối (Chi tiết tại [FINAL_ACCEPTANCE.md](Yumie/docs/FINAL_ACCEPTANCE.md) & [PHASE9_2_2_TO_9_2_4_ACCEPTANCE_REPORT.md](Yumie/docs/PHASE9_2_2_TO_9_2_4_ACCEPTANCE_REPORT.md)):

| Nhóm kiểm thử | Kết quả |
| --- | --- |
| Gradle Build & `lintDebug` | **PASS** — `0 errors`, `0 warnings` |
| Android JVM Unit Tests | **PASS** — `67 / 67` tests (`11` suites) |
| Android Instrumentation Tests (`API 37`) | **PASS** — `23 / 23` tests (`5` suites) |
| Edge Function `delete-account` Integration | **PASS** — `6 / 6` tests |
| Admin Web Unit / JSDOM / Migration Scripts | **PASS** — `55 / 55` tests + PG `25 / 25` |
| Live Cloud, Admin Web & Emulator E2E | **PASS** — Đầy đủ Light/Dark Mode & Storage RLS |

---

## 📚 Tài liệu tham khảo

- [FINAL_ACCEPTANCE.md](Yumie/docs/FINAL_ACCEPTANCE.md) — Báo cáo nghiệm thu tổng thể Phase 8.4 → 9.2.4
- [PENDING_MIGRATIONS.md](Yumie/docs/PENDING_MIGRATIONS.md) — Danh sách SQL migrations `001`→`013` & Edge Function
- [RLS_PERMISSION_MATRIX.md](Yumie/docs/RLS_PERMISSION_MATRIX.md) — Ma trận phân quyền RLS & Storage
- [CODING_STYLE.md](CODING_STYLE.md) — Quy chuẩn code Android & Admin Web
- [Yumie_Admin/PRODUCT.md](Yumie_Admin/PRODUCT.md) — Tổng quan sản phẩm Admin Web

---

## ⚖️ Nguồn dữ liệu & Ghi công

- Nội dung công thức Wiki được tham khảo/biên tập từ **Wikibooks Cookbook** (`CC BY-SA 4.0`).
- **66** ảnh món ăn Wiki được lưu trữ định dạng WebP từ nguồn Wikimedia / nguồn mở hợp lệ; từng công thức đều hiển thị đầy đủ **tác giả ảnh**, **giấy phép** và **liên kết nguồn gốc** trên cả Android App và Admin Web.

<div align="center">
  <br />
  <sub>Made with 🧡 for Vietnamese home cooking — <b>Yumie</b></sub>
</div>
