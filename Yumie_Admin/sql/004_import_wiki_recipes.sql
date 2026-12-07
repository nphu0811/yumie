-- ============================================================================
-- YUMIE — MIGRATION 004: IMPORT VERIFIED WIKIBOOKS VIETNAMESE RECIPES (PHASE 6.1)
-- ============================================================================
-- Quy mô: 100 công thức (207 nguyên liệu duy nhất, 1210 liên kết, 351 bước).
-- Nguồn dữ liệu: Wikibooks tiếng Việt & Wikibooks Cookbook (CC BY-SA 4.0),
-- hình ảnh xác minh từ Wikimedia Commons (CC0 / Public Domain / CC BY / CC BY-SA).
--
-- Đặc tính an toàn:
-- * Chia theo từng batch 10 món, mỗi batch nằm trong một transaction BEGIN...COMMIT.
-- * Không ghi vào generated column public.recipes.total_minutes.
-- * Mọi công thức Wiki có source_type = 'wiki', owner_id = NULL, status = 'published'.
-- * Không tạo trùng nguyên liệu: dùng ON CONFLICT ((lower(btrim(name)))) DO NOTHING
--   và tra cứu ingredient_id động theo lower(btrim(name)).
-- * Không tạo trùng món theo source_url: kiểm tra NOT EXISTS trước khi INSERT.
-- * An toàn khi chạy lại nhiều lần (idempotent): giữ nguyên dữ liệu đã tồn tại,
--   không cập nhật/ghi đè các bản ghi trùng source_url.
-- ============================================================================

-- ----------------------------------------------------------------------------
-- BATCH 0: Chuẩn hóa và nạp danh mục nguyên liệu dùng chung (207 nguyên liệu)
-- ----------------------------------------------------------------------------
begin;

insert into public.ingredients (name, ingredient_group, created_by)
values
    ('Bánh canh', 'mi_bun', NULL),
    ('Bánh mì', 'khac', NULL),
    ('Bánh phở', 'mi_bun', NULL),
    ('Bánh tráng', 'khac', NULL),
    ('Bánh đa đỏ', 'mi_bun', NULL),
    ('Bì heo', 'thit', NULL),
    ('Bí đao', 'rau', NULL),
    ('Bò viên', 'thit', NULL),
    ('Bún khô', 'mi_bun', NULL),
    ('Bún tươi', 'mi_bun', NULL),
    ('Bơ đậu phộng', 'khac', NULL),
    ('Bưởi', 'rau', NULL),
    ('Bắp chuối', 'rau', NULL),
    ('Bắp cải', 'rau', NULL),
    ('Bắp cải tím', 'rau', NULL),
    ('Bắp ngọt', 'rau', NULL),
    ('Bột báng', 'khac', NULL),
    ('Bột bắp', 'khac', NULL),
    ('Bột gia vị bò kho', 'khac', NULL),
    ('Bột gạo', 'khac', NULL),
    ('Bột khoai', 'khac', NULL),
    ('Bột mì', 'khac', NULL),
    ('Bột nghệ', 'khac', NULL),
    ('Bột ngọt', 'khac', NULL),
    ('Bột năng', 'khac', NULL),
    ('Bột nếp', 'khac', NULL),
    ('Bột trà xanh', 'khac', NULL),
    ('Chanh', 'khac', NULL),
    ('Chao trắng', 'dau_hu', NULL),
    ('Chuối sứ', 'rau', NULL),
    ('Chuối xanh', 'rau', NULL),
    ('Chân giò heo', 'thit', NULL),
    ('Chả chay', 'dau_hu', NULL),
    ('Chả cá', 'ca', NULL),
    ('Chả cốm', 'thit', NULL),
    ('Chả giò', 'khac', NULL),
    ('Chả lá lốt', 'thit', NULL),
    ('Chả lụa', 'thit', NULL),
    ('Cua đồng', 'ca', NULL),
    ('Cà chua', 'ca_chua', NULL),
    ('Cà rốt', 'rau', NULL),
    ('Cà tím', 'rau', NULL),
    ('Cá basa', 'ca', NULL),
    ('Cá bống', 'ca', NULL),
    ('Cá hồi', 'ca', NULL),
    ('Cá lóc', 'ca', NULL),
    ('Cá lăng', 'ca', NULL),
    ('Cá nục', 'ca', NULL),
    ('Cánh gà', 'ga', NULL),
    ('Cơm nguội', 'khac', NULL),
    ('Cải ngọt', 'rau', NULL),
    ('Cải thìa', 'rau', NULL),
    ('Cải thảo', 'rau', NULL),
    ('Cật heo', 'thit', NULL),
    ('Củ cải khô', 'rau', NULL),
    ('Củ cải trắng', 'rau', NULL),
    ('Củ sắn', 'rau', NULL),
    ('Dưa chua', 'rau', NULL),
    ('Dưa leo', 'rau', NULL),
    ('Dấm bỗng', 'khac', NULL),
    ('Dầu hào', 'khac', NULL),
    ('Dầu hào chay', 'khac', NULL),
    ('Dầu mè', 'khac', NULL),
    ('Dầu ăn', 'khac', NULL),
    ('Dọc mùng', 'rau', NULL),
    ('Dứa', 'rau', NULL),
    ('Gan heo', 'thit', NULL),
    ('Gelatin', 'khac', NULL),
    ('Giá đỗ', 'rau', NULL),
    ('Giò sống', 'thit', NULL),
    ('Giấm', 'khac', NULL),
    ('Gạo nếp', 'khac', NULL),
    ('Gạo tấm', 'khac', NULL),
    ('Gạo tẻ', 'khac', NULL),
    ('Gừng', 'khac', NULL),
    ('Hoa hồi', 'khac', NULL),
    ('Hoa thiên lý', 'rau', NULL),
    ('Hoành thánh', 'khac', NULL),
    ('Hành boa rô', 'rau', NULL),
    ('Hành lá', 'khac', NULL),
    ('Hành phi', 'khac', NULL),
    ('Hành tây', 'rau', NULL),
    ('Hành tím', 'khac', NULL),
    ('Hạnh nhân', 'khac', NULL),
    ('Hạt nêm', 'khac', NULL),
    ('Hạt nêm chay', 'khac', NULL),
    ('Hạt điều màu', 'khac', NULL),
    ('Hẹ', 'rau', NULL),
    ('Hến', 'ca', NULL),
    ('Kem tươi', 'khac', NULL),
    ('Khoai lang', 'rau', NULL),
    ('Khoai mì', 'rau', NULL),
    ('Khoai tây', 'rau', NULL),
    ('Khô bò', 'thit', NULL),
    ('Khổ qua', 'rau', NULL),
    ('Kiệu chua', 'khac', NULL),
    ('Lá chuối', 'khac', NULL),
    ('Lá dứa', 'khac', NULL),
    ('Lá lốt', 'rau', NULL),
    ('Lá mơ', 'rau', NULL),
    ('Lê', 'rau', NULL),
    ('Lạp xưởng', 'thit', NULL),
    ('Me chín', 'khac', NULL),
    ('Miến', 'mi_bun', NULL),
    ('Muối', 'khac', NULL),
    ('Muối tôm', 'khac', NULL),
    ('Mè trắng', 'khac', NULL),
    ('Mì căn', 'dau_hu', NULL),
    ('Mì tôm', 'mi_bun', NULL),
    ('Măng chua', 'rau', NULL),
    ('Măng khô', 'rau', NULL),
    ('Măng tươi', 'rau', NULL),
    ('Mướp', 'rau', NULL),
    ('Mật ong', 'khac', NULL),
    ('Mắm cá linh', 'khac', NULL),
    ('Mắm nêm', 'khac', NULL),
    ('Mắm ruốc', 'khac', NULL),
    ('Mắm tôm', 'khac', NULL),
    ('Mẻ', 'khac', NULL),
    ('Mực khô', 'ca', NULL),
    ('Mực tươi', 'ca', NULL),
    ('Nghêu', 'ca', NULL),
    ('Nghệ', 'khac', NULL),
    ('Ngò gai', 'rau', NULL),
    ('Ngò rí', 'rau', NULL),
    ('Ngũ vị hương', 'khac', NULL),
    ('Nhãn', 'rau', NULL),
    ('Nước cốt dừa', 'khac', NULL),
    ('Nước dừa tươi', 'khac', NULL),
    ('Nước màu', 'khac', NULL),
    ('Nước mắm', 'khac', NULL),
    ('Nước mắm chay', 'khac', NULL),
    ('Nước tương', 'khac', NULL),
    ('Nạm bò', 'thit', NULL),
    ('Nấm bào ngư', 'rau', NULL),
    ('Nấm kim châm', 'rau', NULL),
    ('Nấm mèo', 'rau', NULL),
    ('Nấm rơm', 'rau', NULL),
    ('Nấm đông cô', 'rau', NULL),
    ('Pa tê', 'thit', NULL),
    ('Phèn chua', 'khac', NULL),
    ('Quả sấu', 'khac', NULL),
    ('Quế', 'khac', NULL),
    ('Rau muống', 'rau', NULL),
    ('Rau ngổ', 'rau', NULL),
    ('Rau quế', 'rau', NULL),
    ('Rau răm', 'rau', NULL),
    ('Riềng', 'khac', NULL),
    ('Rượu trắng', 'khac', NULL),
    ('Sa tế', 'khac', NULL),
    ('Sa tế chay', 'khac', NULL),
    ('Su hào', 'rau', NULL),
    ('Sườn heo', 'thit', NULL),
    ('Sườn non chay', 'dau_hu', NULL),
    ('Sả', 'khac', NULL),
    ('Sợi cao lầu', 'mi_bun', NULL),
    ('Sợi hủ tiếu', 'mi_bun', NULL),
    ('Sữa tươi', 'khac', NULL),
    ('Thì là', 'rau', NULL),
    ('Thảo quả', 'khac', NULL),
    ('Thịt ba chỉ', 'thit', NULL),
    ('Thịt bò thăn', 'thit', NULL),
    ('Thịt cua', 'ca', NULL),
    ('Thịt cốt lết', 'thit', NULL),
    ('Thịt gà', 'ga', NULL),
    ('Thịt heo quay', 'thit', NULL),
    ('Thịt heo xay', 'thit', NULL),
    ('Thịt nạc heo', 'thit', NULL),
    ('Thịt quả gấc', 'khac', NULL),
    ('Thịt vịt', 'thit', NULL),
    ('Thịt xá xíu', 'thit', NULL),
    ('Tim heo', 'thit', NULL),
    ('Tinh dầu bưởi', 'khac', NULL),
    ('Tiêu', 'khac', NULL),
    ('Tiêu xanh', 'khac', NULL),
    ('Trứng cút', 'trung', NULL),
    ('Trứng gà', 'trung', NULL),
    ('Trứng vịt', 'trung', NULL),
    ('Tàu hũ ky', 'dau_hu', NULL),
    ('Tía tô', 'rau', NULL),
    ('Tóp mỡ', 'thit', NULL),
    ('Tôm khô', 'ca', NULL),
    ('Tôm tươi', 'ca', NULL),
    ('Tương cà', 'khac', NULL),
    ('Tương hột', 'khac', NULL),
    ('Tương đen', 'khac', NULL),
    ('Tương ớt', 'khac', NULL),
    ('Tắc', 'khac', NULL),
    ('Tỏi', 'khac', NULL),
    ('Vôi trắng', 'khac', NULL),
    ('Vỏ bưởi', 'khac', NULL),
    ('Xà lách', 'rau', NULL),
    ('Xúc xích', 'thit', NULL),
    ('Xương bò', 'thit', NULL),
    ('Xương heo', 'thit', NULL),
    ('Đinh hương', 'khac', NULL),
    ('Đùi gà', 'ga', NULL),
    ('Đường', 'khac', NULL),
    ('Đường phèn', 'khac', NULL),
    ('Đậu Hà Lan', 'rau', NULL),
    ('Đậu hũ', 'dau_hu', NULL),
    ('Đậu phộng', 'khac', NULL),
    ('Đậu xanh', 'khac', NULL),
    ('Ốc bươu', 'ca', NULL),
    ('Ớt', 'khac', NULL),
    ('Ớt bột', 'khac', NULL),
    ('Ớt chuông', 'rau', NULL)
on conflict ((lower(btrim(name)))) do nothing;

commit;

-- ----------------------------------------------------------------------------
-- BATCH 1: Công thức 1–10 (10 món)
-- ----------------------------------------------------------------------------
begin;

-- [1] Phở bò (mon_nuoc, is_soup=true)
do $$
declare
    v_recipe_id uuid;
begin
    if not exists (select 1 from public.recipes where source_url = 'https://en.wikibooks.org/wiki/Cookbook:Ph%E1%BB%9F_B%C3%B2_(Vietnamese_Beef_Noodle_Soup)') then
        insert into public.recipes (
            owner_id, title, description, image_url,
            prep_minutes, cook_minutes, servings, difficulty,
            meal_types, dish_type, is_soup, cost_level,
            tips, time_is_estimate, source_type, status,
            source_url, source_author, source_license, source_changes,
            image_source_url, image_author, image_license
        )
        values (
            NULL, 'Phở bò', 'Món nước truyền thống nổi tiếng của Việt Nam với nước dùng xương bò ninh cùng quế, hồi, thảo quả, gừng và bánh phở ăn kèm thịt bò thái mỏng.', 'https://upload.wikimedia.org/wikipedia/commons/8/80/Typicalbeefpho.jpg',
            25, 420, NULL, 'kho',
            array['sang', 'trua', 'toi']::text[], 'mon_nuoc', true, 'cao',
            'Chần xương bò rồi hầm lửa nhỏ liu riu và hớt bọt thường xuyên để nước dùng trong; có thể thêm gân, nạm, sách hoặc bò viên khi dùng.', true, 'wiki', 'published',
            'https://en.wikibooks.org/wiki/Cookbook:Ph%E1%BB%9F_B%C3%B2_(Vietnamese_Beef_Noodle_Soup)', 'MarcGarver, Koavf, Mxn, Jomegat, Webaware, RonMeier, Kittycataclysm cùng 10 cộng tác viên ẩn danh (Wikibooks Cookbook)', 'CC BY-SA 4.0', 'Dịch sang tiếng Việt, biên tập lại thành các bước rõ ràng cho Yumie và chuẩn hóa danh mục nguyên liệu.',
            'https://commons.wikimedia.org/wiki/File:Typicalbeefpho.jpg', 'Dagobert29 at English Wikibooks', 'Public domain'
        )
        returning id into v_recipe_id;

        insert into public.recipe_ingredients (recipe_id, ingredient_id, quantity_text, note, is_optional, position)
        values
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Xương bò')) limit 1), '5 lb (~2,2 kg)', 'chọn xương có dính ít thịt', false, 1),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Thịt bò thăn')) limit 1), 'Vừa đủ', 'thái lát mỏng', false, 2),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Bánh phở')) limit 1), 'Vừa đủ', 'trần mềm', false, 3),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Hành tây')) limit 1), '2 củ lớn', 'bổ múi cau để nấu nước dùng và ít lát mỏng ăn kèm', false, 4),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Gừng')) limit 1), '1 nhánh nhỏ', 'thái nhỏ', false, 5),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Quế')) limit 1), '1 thanh nhỏ', NULL, false, 6),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Thảo quả')) limit 1), '2 quả', NULL, false, 7),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Đinh hương')) limit 1), '4 nụ', NULL, false, 8),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Hoa hồi')) limit 1), '1 cánh', NULL, false, 9),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Tiêu')) limit 1), '1 muỗng canh', 'tiêu đen nguyên hạt', false, 10),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Dầu ăn')) limit 1), '1 muỗng canh', 'dầu thực vật hoặc dầu đậu phộng', false, 11),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Hành lá')) limit 1), 'Vừa đủ', 'thái nhỏ', false, 12),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Ngò rí')) limit 1), 'Vừa đủ', 'thái nhỏ', false, 13),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Giá đỗ')) limit 1), 'Vừa đủ', 'ăn kèm', true, 14),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Rau quế')) limit 1), 'Vừa đủ', 'ăn kèm', true, 15),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Chanh')) limit 1), 'Vừa đủ', 'cắt múi cau', true, 16),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Ớt')) limit 1), 'Vừa đủ', 'nguyên trái hoặc cắt lát', true, 17),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Nước mắm')) limit 1), 'Vừa đủ', 'nêm hoặc chấm kèm', true, 18),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Tương đen')) limit 1), 'Vừa đủ', 'ăn kèm', true, 19),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Tương ớt')) limit 1), 'Vừa đủ', 'ăn kèm', true, 20);

        insert into public.recipe_steps (recipe_id, step_number, title, instruction)
        values
            (v_recipe_id, 1, 'Xào thơm hành tây', 'Đun nóng dầu ăn rồi đảo hành tây bổ múi cau cho đến khi xém vàng nhẹ, vớt ra để ráo dầu.'),
            (v_recipe_id, 2, 'Chần xương bò', 'Rửa sạch xương bò, cho vào nồi ngập nước lạnh, đun sôi rồi hạ lửa liu riu 10–15 phút không đậy nắp và hớt sạch bọt.'),
            (v_recipe_id, 3, 'Ninh nước dùng', 'Cho hành tây đã áp chảo, gừng, quế, thảo quả, hoa hồi, đinh hương và tiêu hạt vào nồi xương, đun sôi lại rồi hạ lửa nhỏ hầm khoảng 6–12 giờ, thường xuyên hớt bọt và châm thêm nước nếu cạn.'),
            (v_recipe_id, 4, 'Lọc nước dùng', 'Vớt bỏ xương, rau củ và gia vị thảo mộc qua rây để thu phần nước dùng trong, giữ nóng sôi trên bếp.'),
            (v_recipe_id, 5, 'Trình bày và thưởng thức', 'Cho bánh phở đã trụng mềm vào tô, xếp thịt bò thái lát mỏng lên trên rồi chan nước dùng thật sôi để làm chín thịt; rắc hành tây, hành lá, ngò rí và dùng kèm giá đỗ, rau quế, chanh, ớt.');
    end if;
end $$;

-- [2] Phở gà (mon_nuoc, is_soup=true)
do $$
declare
    v_recipe_id uuid;
begin
    if not exists (select 1 from public.recipes where source_url = 'https://vi.wikibooks.org/wiki/N%E1%BA%A5u_%C4%83n:Ph%E1%BB%9F_g%C3%A0') then
        insert into public.recipes (
            owner_id, title, description, image_url,
            prep_minutes, cook_minutes, servings, difficulty,
            meal_types, dish_type, is_soup, cost_level,
            tips, time_is_estimate, source_type, status,
            source_url, source_author, source_license, source_changes,
            image_source_url, image_author, image_license
        )
        values (
            NULL, 'Phở gà', 'Phở gà thanh ngọt với nước dùng hầm từ gà nguyên con, hành gừng nướng thơm và gia vị thảo quả, quế, hoa hồi.', 'https://upload.wikimedia.org/wikipedia/commons/d/df/Pho_ga.png',
            20, 225, NULL, 'kho',
            array['sang', 'trua', 'toi']::text[], 'mon_nuoc', true, 'vua',
            'Nướng sơ hành tây và gừng trước khi thả vào nồi giúp nước dùng dậy mùi thơm đặc trưng; giữ phần xương gà lại để ninh ngọt nước.', true, 'wiki', 'published',
            'https://vi.wikibooks.org/wiki/N%E1%BA%A5u_%C4%83n:Ph%E1%BB%9F_g%C3%A0', 'AmieKim, Iosraia, Đức Anh (Wikibooks tiếng Việt)', 'CC BY-SA 4.0', 'Biên tập lại quy trình nấu thành từng bước mạch lạc và chuẩn hóa tên nguyên liệu theo danh mục Yumie.',
            'https://commons.wikimedia.org/wiki/File:Pho_ga.png', 'Nguyen Thi Quynh Tram', 'CC BY 3.0'
        )
        returning id into v_recipe_id;

        insert into public.recipe_ingredients (recipe_id, ingredient_id, quantity_text, note, is_optional, position)
        values
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Thịt gà')) limit 1), '1 con (1,1–1,5 kg)', 'gà nguyên con', false, 1),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Bánh phở')) limit 1), '400 g', NULL, false, 2),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Thảo quả')) limit 1), 'Vừa đủ', NULL, false, 3),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Quế')) limit 1), 'Vừa đủ', NULL, false, 4),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Hoa hồi')) limit 1), 'Vừa đủ', NULL, false, 5),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Hành tây')) limit 1), 'Vừa đủ', 'một phần nướng nấu nước dùng, một phần thái mỏng', false, 6),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Hành lá')) limit 1), 'Vừa đủ', 'thái nhỏ', false, 7),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Gừng')) limit 1), 'Vừa đủ', 'nướng thơm', false, 8),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Giá đỗ')) limit 1), 'Vừa đủ', 'ăn kèm', true, 9),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Đường phèn')) limit 1), 'Vừa đủ', NULL, false, 10),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Muối')) limit 1), 'Vừa đủ', NULL, false, 11),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Hạt nêm')) limit 1), 'Vừa đủ', NULL, false, 12);

        insert into public.recipe_steps (recipe_id, step_number, title, instruction)
        values
            (v_recipe_id, 1, 'Nướng thơm hành gừng', 'Nướng sơ gừng và củ hành tây trên bếp cho dậy mùi thơm rồi cạo sạch phần cháy xém.'),
            (v_recipe_id, 2, 'Luộc và hầm gà', 'Cho gà vào nồi nước lạnh ngập mặt cùng muối và đường phèn, đun lửa lớn cho sôi bùng rồi hớt bọt, thả gừng và hành tây nướng vào và hạ lửa nhỏ hầm đến khi gà chín mềm.'),
            (v_recipe_id, 3, 'Tách thịt và ninh xương', 'Vớt gà ra để nguội rồi thái miếng vừa ăn; phần xương gà cho trở lại vào nồi nước dùng tiếp tục ninh.'),
            (v_recipe_id, 4, 'Nấu hương phở', 'Cho thảo quả, quế và hoa hồi vào túi vải rồi thả vào nồi nước dùng nấu thêm khoảng 45 phút, nêm muối, hạt nêm và đường cho vừa vị.'),
            (v_recipe_id, 5, 'Hoàn thành tô phở', 'Trụng chín bánh phở cho ra tô, xếp thịt gà lên trên, chan nước dùng nóng và rắc hành tây cùng hành lá thái nhỏ; dùng kèm giá đỗ.');
    end if;
end $$;

-- [3] Bún bò Huế (mon_nuoc, is_soup=true)
do $$
declare
    v_recipe_id uuid;
begin
    if not exists (select 1 from public.recipes where source_url = 'https://vi.wikibooks.org/wiki/N%E1%BA%A5u_%C4%83n:B%C3%BAn_b%C3%B2_Hu%E1%BA%BF') then
        insert into public.recipes (
            owner_id, title, description, image_url,
            prep_minutes, cook_minutes, servings, difficulty,
            meal_types, dish_type, is_soup, cost_level,
            tips, time_is_estimate, source_type, status,
            source_url, source_author, source_license, source_changes,
            image_source_url, image_author, image_license
        )
        values (
            NULL, 'Bún bò Huế', 'Món bún đặc sản xứ Huế đậm đà hương vị sả, mắm ruốc, giò heo, thịt bò nạm và chả lụa ăn kèm rau sống.', 'https://upload.wikimedia.org/wikipedia/commons/f/f5/Bun-Bo-Hue-2008.jpg',
            20, 40, 2, 'trung_binh',
            array['sang', 'trua', 'toi']::text[], 'mon_nuoc', true, 'cao',
            'Vớt giò heo và thịt nạm ngay khi vừa chín tới rồi ngâm vào thau nước pha chút muối để thịt trắng và không bị khô bã.', true, 'wiki', 'published',
            'https://vi.wikibooks.org/wiki/N%E1%BA%A5u_%C4%83n:B%C3%BAn_b%C3%B2_Hu%E1%BA%BF', 'Tuyenduong97, AmieKim, Iosraia, Nguyễn Thanh Quang, QT~viwikibooks, Lưu Ly, Mekong Bluesman, Viethavvh và 12 thành viên khác cùng 12 cộng tác viên ẩn danh (Wikibooks tiếng Việt)', 'CC BY-SA 4.0', 'Tách rõ các bước chuẩn bị nước dùng, sa tế điều màu và rau ăn kèm theo nguồn Wikibooks.',
            'https://commons.wikimedia.org/wiki/File:Bun-Bo-Hue-2008.jpg', 'Kham Tran', 'CC BY 3.0'
        )
        returning id into v_recipe_id;

        insert into public.recipe_ingredients (recipe_id, ingredient_id, quantity_text, note, is_optional, position)
        values
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Xương bò')) limit 1), '1 kg', 'chặt khúc', false, 1),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Chân giò heo')) limit 1), '1 cái', 'giò trước', false, 2),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Nạm bò')) limit 1), '500 g', NULL, false, 3),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Chả lụa')) limit 1), '1 cây', 'thái lát mỏng', false, 4),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Bún tươi')) limit 1), '1 gói lớn', NULL, false, 5),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Sả')) limit 1), '1 bó', '2/3 bó đập dập nấu nước dùng, 1/3 băm nhuyễn', false, 6),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Mắm ruốc')) limit 1), '2 muỗng canh', NULL, false, 7),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Hành tây')) limit 1), '2 củ', 'thái khoanh mỏng', false, 8),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Ớt bột')) limit 1), '1 muỗng cà phê', NULL, false, 9),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Hạt điều màu')) limit 1), '1 muỗng canh', 'dạng bột', false, 10),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Hành lá')) limit 1), '1 bó nhỏ', 'thái nhuyễn', false, 11),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Ngò gai')) limit 1), '1 bó', NULL, false, 12),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Rau quế')) limit 1), '1 bó', NULL, false, 13),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Bắp chuối')) limit 1), '1 cái', 'bào nhuyễn ngâm nước chanh', false, 14),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Rau muống')) limit 1), '1 bó', 'cọng bào nhuyễn', false, 15),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Giá đỗ')) limit 1), 'Vừa đủ', 'ăn kèm', true, 16),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Chanh')) limit 1), 'Vừa đủ', 'cắt miếng', true, 17),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Muối')) limit 1), '1/2 muỗng cà phê', NULL, false, 18),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Đường')) limit 1), '1 muỗng cà phê', NULL, false, 19),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Nước mắm')) limit 1), '2 muỗng canh', NULL, false, 20),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Dầu ăn')) limit 1), 'Vừa đủ', NULL, false, 21),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Ớt')) limit 1), 'Vừa đủ', 'cắt lát', true, 22);

        insert into public.recipe_steps (recipe_id, step_number, title, instruction)
        values
            (v_recipe_id, 1, 'Hầm xương và thịt', 'Đun sôi 3 lít nước rồi thả xương bò, giò heo, thịt nạm, 2/3 bó sả và muối vào; khi sôi lại thì hớt kỹ bọt và hạ lửa riu riu hầm chín.'),
            (v_recipe_id, 2, 'Xử lý thịt chín', 'Khi giò heo và thịt nạm vừa chín tới thì vớt ra ngâm vào thau nước pha chút muối để giữ màu đẹp, sau đó vớt ra để ráo.'),
            (v_recipe_id, 3, 'Nêm mắm ruốc nước lèo', 'Vớt bỏ sả khỏi nồi xương, hòa mắm ruốc lọc qua rây vào nồi nước dùng cùng đường và nước mắm, nêm nếm lại cho vừa ăn.'),
            (v_recipe_id, 4, 'Phi màu sả ớt', 'Làm nóng dầu ăn, phi thơm phần sả băm còn lại rồi cho ớt bột và bột hạt điều màu vào đảo nhanh, đổ qua rây vào nồi nước lèo cùng hành và ngò gai thái nhuyễn.'),
            (v_recipe_id, 5, 'Sơ chế rau và bún', 'Luộc chín bún để ráo; thái lát mỏng thịt giò, thịt nạm và chả lụa; chuẩn bị bắp chuối bào, rau muống bào, rau quế, giá đỗ và chanh ớt.'),
            (v_recipe_id, 6, 'Trình bày tô bún', 'Cho bún vào tô, xếp thịt giò heo, thịt nạm, chả lụa, hành tây và hành lá lên trên rồi chan nước lèo đang sôi, ăn nóng với rau sống và chanh ớt.');
    end if;
end $$;

-- [4] Bún riêu cua (mon_nuoc, is_soup=true)
do $$
declare
    v_recipe_id uuid;
begin
    if not exists (select 1 from public.recipes where source_url = 'https://vi.wikibooks.org/wiki/N%E1%BA%A5u_%C4%83n:B%C3%BAn_ri%C3%AAu_cua') then
        insert into public.recipes (
            owner_id, title, description, image_url,
            prep_minutes, cook_minutes, servings, difficulty,
            meal_types, dish_type, is_soup, cost_level,
            tips, time_is_estimate, source_type, status,
            source_url, source_author, source_license, source_changes,
            image_source_url, image_author, image_license
        )
        values (
            NULL, 'Bún riêu cua', 'Món bún có vị chua thanh mát đặc trưng từ cà chua, riêu cua đồng béo thơm, đậu hũ chiên vàng và mắm tôm.', 'https://upload.wikimedia.org/wikipedia/commons/f/fa/Bun_rieu_cua.jpg',
            25, 45, NULL, 'trung_binh',
            array['sang', 'trua', 'toi']::text[], 'mon_nuoc', true, 'vua',
            'Khi đổ hỗn hợp cua và trứng vào nồi nước dùng sôi thì vặn nhỏ lửa và không khuấy mạnh để riêu cua kết tảng đẹp.', true, 'wiki', 'published',
            'https://vi.wikibooks.org/wiki/N%E1%BA%A5u_%C4%83n:B%C3%BAn_ri%C3%AAu_cua', 'AmieKim, Iosraia, Đức Anh, Luciaminhhang (Wikibooks tiếng Việt)', 'CC BY-SA 4.0', 'Sắp xếp lại trình tự nấu nước dùng, làm riêu và hoàn thiện tô bún theo nguồn Wikibooks.',
            'https://commons.wikimedia.org/wiki/File:Bun_rieu_cua.jpg', 'Nguyen Thi Quynh Tram', 'CC BY 3.0'
        )
        returning id into v_recipe_id;

        insert into public.recipe_ingredients (recipe_id, ingredient_id, quantity_text, note, is_optional, position)
        values
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Xương heo')) limit 1), '800 g', NULL, false, 1),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Cua đồng')) limit 1), '1 hộp (160 g)', 'cua đồng xay hoặc đóng hộp', false, 2),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Trứng gà')) limit 1), '1 quả', NULL, false, 3),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Đậu hũ')) limit 1), '2 miếng', 'cắt miếng chiên vàng', false, 4),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Cà chua')) limit 1), '2–3 quả', 'cắt múi cau', false, 5),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Bún tươi')) limit 1), '1 bịch', NULL, false, 6),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Hạt điều màu')) limit 1), 'Vừa đủ', NULL, false, 7),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Mắm tôm')) limit 1), 'Vừa đủ', 'nêm hoặc ăn kèm', true, 8),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Hành lá')) limit 1), 'Vừa đủ', 'thái nhỏ', false, 9),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Rau muống')) limit 1), 'Vừa đủ', 'chẻ sợi ăn kèm', true, 10),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Xà lách')) limit 1), 'Vừa đủ', 'ăn kèm', true, 11),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Tía tô')) limit 1), 'Vừa đủ', 'ăn kèm', true, 12),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Ớt')) limit 1), 'Vừa đủ', 'ăn kèm', true, 13);

        insert into public.recipe_steps (recipe_id, step_number, title, instruction)
        values
            (v_recipe_id, 1, 'Ninh nước dùng xương', 'Rửa sạch xương heo, hầm với nước để lấy nước dùng ngọt và hớt bọt thường xuyên.'),
            (v_recipe_id, 2, 'Sơ chế đậu hũ và cà chua', 'Cắt đậu hũ thành miếng vừa ăn và chiên vàng; xào một nửa lượng cà chua với dầu điều cho ra màu đẹp.'),
            (v_recipe_id, 3, 'Làm riêu cua', 'Đánh tan trứng với phần cua đồng; khi nồi nước dùng sôi thì đổ hỗn hợp này vào rồi hạ nhỏ lửa để riêu chín nổi thành tảng.'),
            (v_recipe_id, 4, 'Nấu hoàn chỉnh nồi riêu', 'Cho dầu màu điều, phần cà chua đã xào, nửa cà chua còn lại và đậu hũ chiên vào nồi nước dùng, nêm nếm gia vị vừa ăn.'),
            (v_recipe_id, 5, 'Trình bày và dùng nóng', 'Trụng bún qua nước sôi, xả ráo rồi cho vào tô; múc nước dùng kèm riêu cua, cà chua và đậu hũ, rắc hành lá và ăn cùng rau sống, mắm tôm, ớt.');
    end if;
end $$;

-- [5] Bún mọc (mon_nuoc, is_soup=true)
do $$
declare
    v_recipe_id uuid;
begin
    if not exists (select 1 from public.recipes where source_url = 'https://vi.wikibooks.org/wiki/N%E1%BA%A5u_%C4%83n:B%C3%BAn_m%E1%BB%8Dc') then
        insert into public.recipes (
            owner_id, title, description, image_url,
            prep_minutes, cook_minutes, servings, difficulty,
            meal_types, dish_type, is_soup, cost_level,
            tips, time_is_estimate, source_type, status,
            source_url, source_author, source_license, source_changes,
            image_source_url, image_author, image_license
        )
        values (
            NULL, 'Bún mọc', 'Món bún miền Bắc thanh nhẹ với nước dùng xương ngọt trong, viên mọc giò sống trộn nấm mèo giòn sần sật và chả lụa.', 'https://thumb.wikimedia.org/wikipedia/commons/thumb/d/d0/Bun_moc.jpg/1280px-Bun_moc.jpg',
            20, 55, NULL, 'trung_binh',
            array['sang', 'trua', 'toi']::text[], 'mon_nuoc', true, 'vua',
            'Chia giò sống làm hai kiểu: một phần trộn nấm mèo thả luộc trong nước dùng và một phần vo viên chiên vàng để tăng hương vị.', true, 'wiki', 'published',
            'https://vi.wikibooks.org/wiki/N%E1%BA%A5u_%C4%83n:B%C3%BAn_m%E1%BB%8Dc', 'Đức Anh (Wikibooks tiếng Việt)', 'CC BY-SA 4.0', 'Biên tập thành các bước rõ ràng và chuẩn hóa tên nguyên liệu theo danh mục Yumie.',
            'https://commons.wikimedia.org/wiki/File:Bun_moc.jpg', 'Nguyen Thi Quynh Tram', 'CC BY 3.0'
        )
        returning id into v_recipe_id;

        insert into public.recipe_ingredients (recipe_id, ingredient_id, quantity_text, note, is_optional, position)
        values
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Xương heo')) limit 1), 'Vừa đủ', 'hoặc xương gà để hầm nước dùng', false, 1),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Giò sống')) limit 1), '500 g', NULL, false, 2),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Nấm mèo')) limit 1), 'Vài tai', 'ngâm nở, thái hạt lựu nhỏ', false, 3),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Chả lụa')) limit 1), '200 g', 'thái lát', true, 4),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Bún tươi')) limit 1), 'Vừa đủ', NULL, false, 5),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Hành tây')) limit 1), '1 củ', 'hầm cùng xương', false, 6),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Đường phèn')) limit 1), '1 cục nhỏ', NULL, false, 7),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Muối')) limit 1), 'Vừa đủ', NULL, false, 8),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Hành lá')) limit 1), 'Vừa đủ', 'thái nhỏ', false, 9),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Xà lách')) limit 1), 'Vừa đủ', 'rau sống ăn kèm', true, 10),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Chanh')) limit 1), 'Vừa đủ', 'ăn kèm', true, 11),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Ớt')) limit 1), 'Vừa đủ', 'ăn kèm', true, 12);

        insert into public.recipe_steps (recipe_id, step_number, title, instruction)
        values
            (v_recipe_id, 1, 'Hầm nước dùng xương', 'Rửa sạch và trụng sơ xương heo, cho vào nồi hầm với hành tây, đường phèn và muối khoảng 45–60 phút, hớt bọt thường xuyên rồi lọc lấy nước dùng trong.'),
            (v_recipe_id, 2, 'Chuẩn bị các loại mọc', 'Chia giò sống thành 3 phần: 1 phần trộn đều với nấm mèo thái nhỏ, 1 phần vo viên chiên vàng, phần còn lại vo viên để thả trực tiếp vào nước dùng.'),
            (v_recipe_id, 3, 'Luộc mọc trong nước dùng', 'Đun sôi lại nồi nước dùng, lần lượt múc từng muỗng giò sống trộn nấm mèo và thả các viên giò sống vào; khi mọc nổi lên là chín, nêm nếm lại vừa ăn rồi giữ lửa nhỏ.'),
            (v_recipe_id, 4, 'Hoàn thiện tô bún', 'Trụng bún qua nước sôi, xả nước lạnh cho ráo rồi xếp vào tô cùng các loại mọc và chả lụa; chan nước dùng nóng, rắc hành lá và dùng kèm rau sống, chanh ớt.');
    end if;
end $$;

-- [6] Bún thang (mon_nuoc, is_soup=true)
do $$
declare
    v_recipe_id uuid;
begin
    if not exists (select 1 from public.recipes where source_url = 'https://vi.wikibooks.org/wiki/N%E1%BA%A5u_%C4%83n:B%C3%BAn_thang') then
        insert into public.recipes (
            owner_id, title, description, image_url,
            prep_minutes, cook_minutes, servings, difficulty,
            meal_types, dish_type, is_soup, cost_level,
            tips, time_is_estimate, source_type, status,
            source_url, source_author, source_license, source_changes,
            image_source_url, image_author, image_license
        )
        values (
            NULL, 'Bún thang', 'Món bún tinh tế của ẩm thực Hà Nội với nhiều nguyên liệu thái sợi đẹp mắt: thịt gà xé, giò lụa, trứng tráng mỏng, củ cải khô và ruốc tôm.', 'https://upload.wikimedia.org/wikipedia/commons/a/a6/Bun_Thang_-_Vietnamese_egg_and_pork_soup_with_shrimp_paste.jpg',
            30, 120, 6, 'trung_binh',
            array['sang', 'trua', 'toi']::text[], 'mon_nuoc', true, 'cao',
            'Trứng đánh cùng một chút rượu trắng và hạt nêm rồi tráng thật mỏng trên chảo chống dính để thái sợi đều và không bị rách.', true, 'wiki', 'published',
            'https://vi.wikibooks.org/wiki/N%E1%BA%A5u_%C4%83n:B%C3%BAn_thang', 'Đức Anh (Wikibooks tiếng Việt)', 'CC BY-SA 4.0', 'Chỉnh sửa lại bước đánh trứng và hầm nước dùng nhất quán với danh sách nguyên liệu của nguồn.',
            'https://commons.wikimedia.org/wiki/File:Bun_Thang_-_Vietnamese_egg_and_pork_soup_with_shrimp_paste.jpg', 'HungryHuy', 'CC BY 2.0'
        )
        returning id into v_recipe_id;

        insert into public.recipe_ingredients (recipe_id, ingredient_id, quantity_text, note, is_optional, position)
        values
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Thịt gà')) limit 1), '300 g', 'thịt lườn gà', false, 1),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Xương heo')) limit 1), '500 g', 'xương ống', false, 2),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Tôm khô')) limit 1), '150 g', '50 g tôm nhỏ nấu nước dùng, 100 g tôm nõn làm ruốc', false, 3),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Chả lụa')) limit 1), '200 g', 'thái sợi', false, 4),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Trứng vịt')) limit 1), '2 quả', NULL, false, 5),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Nấm đông cô')) limit 1), '50 g', 'ngâm mềm, bỏ cuống', false, 6),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Củ cải khô')) limit 1), '50 g', NULL, false, 7),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Bún tươi')) limit 1), '1 kg', 'bún rối nhỏ', false, 8),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Giấm')) limit 1), '200 ml', 'giấm trắng để ngâm tỏi', false, 9),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Tỏi')) limit 1), '100 g', 'bóc vỏ, xắt mỏng', false, 10),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Rượu trắng')) limit 1), '1 ít', NULL, false, 11),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Rau răm')) limit 1), 'Vừa đủ', NULL, false, 12),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Hạt nêm')) limit 1), 'Vừa đủ', NULL, false, 13),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Mắm tôm')) limit 1), 'Vừa đủ', 'nêm khi ăn', true, 14),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Chanh')) limit 1), 'Vừa đủ', NULL, true, 15),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Ớt')) limit 1), 'Vừa đủ', NULL, true, 16);

        insert into public.recipe_steps (recipe_id, step_number, title, instruction)
        values
            (v_recipe_id, 1, 'Hầm nước dùng', 'Chần sơ xương ống heo rồi cho vào nồi nước lạnh hầm khoảng 2 giờ cùng 50 g tôm khô nhỏ để lấy nước ngọt; gần cuối cho nấm đông cô vào và nêm hạt nêm vừa ăn.'),
            (v_recipe_id, 2, 'Luộc gà và chuẩn bị topping', 'Luộc chín thịt lườn gà rồi xé sợi; thái sợi giò lụa; ngâm mềm phần tôm khô nõn rồi giã hoặc xay tơi làm ruốc tôm.'),
            (v_recipe_id, 3, 'Tráng trứng thái sợi', 'Đánh tan trứng vịt với chút hạt nêm và rượu trắng, tráng thành từng lớp mỏng rồi cuộn lại thái chỉ.'),
            (v_recipe_id, 4, 'Xào củ cải khô và ngâm tỏi', 'Ngâm củ cải khô trong nước ấm cho nở, xả sạch, ướp chút hạt nêm rồi xào sơ với tỏi phi; phần tỏi thái lát còn lại đem ngâm giấm trắng khoảng 1 giờ.'),
            (v_recipe_id, 5, 'Trình bày và thưởng thức', 'Cho bún vào tô, xếp lần lượt thịt gà xé, giò lụa, trứng sợi, củ cải khô và ruốc tôm lên mặt, chan nước dùng nóng, rắc rau răm và dùng kèm mắm tôm, chanh, ớt, tỏi ngâm.');
    end if;
end $$;

-- [7] Bún chả cá Nha Trang (mon_nuoc, is_soup=true)
do $$
declare
    v_recipe_id uuid;
begin
    if not exists (select 1 from public.recipes where source_url = 'https://vi.wikibooks.org/wiki/N%E1%BA%A5u_%C4%83n:B%C3%BAn_ch%E1%BA%A3_c%C3%A1_Nha_Trang') then
        insert into public.recipes (
            owner_id, title, description, image_url,
            prep_minutes, cook_minutes, servings, difficulty,
            meal_types, dish_type, is_soup, cost_level,
            tips, time_is_estimate, source_type, status,
            source_url, source_author, source_license, source_changes,
            image_source_url, image_author, image_license
        )
        values (
            NULL, 'Bún chả cá Nha Trang', 'Đặc sản biển Nha Trang với nước dùng trong thanh từ xương heo, cà chua, thơm và hai loại chả cá chiên, chả cá hấp dai ngon.', 'https://thumb.wikimedia.org/wikipedia/commons/thumb/f/f2/Bun_cha_ca_nha_trang.jpg/1280px-Bun_cha_ca_nha_trang.jpg',
            20, 55, NULL, 'trung_binh',
            array['sang', 'trua', 'toi']::text[], 'mon_nuoc', true, 'vua',
            'Quết kỹ chả cá trộn giò sống giúp miếng chả dai giòn tự nhiên; thêm chút đường phèn giúp nước lèo có vị ngọt thanh.', true, 'wiki', 'published',
            'https://vi.wikibooks.org/wiki/N%E1%BA%A5u_%C4%83n:B%C3%BAn_ch%E1%BA%A3_c%C3%A1_Nha_Trang', 'Luciaminhhang (Wikibooks tiếng Việt)', 'CC BY-SA 4.0', 'Biên tập lại các bước chế biến chả và nước dùng rõ ràng cho Yumie.',
            'https://commons.wikimedia.org/wiki/File:Bun_cha_ca_nha_trang.jpg', 'Nguyen Thi Quynh Tram', 'CC BY 3.0'
        )
        returning id into v_recipe_id;

        insert into public.recipe_ingredients (recipe_id, ingredient_id, quantity_text, note, is_optional, position)
        values
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Xương heo')) limit 1), '500 g', NULL, false, 1),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Giò sống')) limit 1), '250 g', NULL, false, 2),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Chả cá')) limit 1), '250 g', NULL, false, 3),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Cà chua')) limit 1), '2 quả', 'thái múi cau', false, 4),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Dứa')) limit 1), '1/4 quả', 'thái miếng mỏng', false, 5),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Hành tây')) limit 1), '1 củ', NULL, false, 6),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Bún tươi')) limit 1), '1 bịch', NULL, false, 7),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Hạt điều màu')) limit 1), 'Vừa đủ', NULL, false, 8),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Dầu ăn')) limit 1), 'Vừa đủ', NULL, false, 9),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Đường phèn')) limit 1), '2 cục nhỏ', NULL, false, 10),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Muối')) limit 1), 'Vừa đủ', NULL, false, 11),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Hạt nêm')) limit 1), 'Vừa đủ', NULL, false, 12),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Tiêu')) limit 1), 'Vừa đủ', NULL, false, 13),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Hành lá')) limit 1), 'Vừa đủ', 'thái nhỏ', false, 14);

        insert into public.recipe_steps (recipe_id, step_number, title, instruction)
        values
            (v_recipe_id, 1, 'Hầm nước dùng xương', 'Rửa sạch, trụng sơ xương heo rồi hầm lửa nhỏ cùng hành tây, đường phèn và ít muối khoảng 45–60 phút, vớt bọt thường xuyên rồi vớt xương ra.'),
            (v_recipe_id, 2, 'Quết và chiên chả cá', 'Trộn đều giò sống với chả cá, quết thật dai rồi chia đôi: một nửa vo viên ấn dẹt chiên vàng hai mặt, nửa còn lại để nấu chín trực tiếp trong nước dùng.'),
            (v_recipe_id, 3, 'Xào màu cà chua và hạt điều', 'Phi dầu điều với hạt điều màu rồi lọc bỏ hạt; xào 1/3 lượng cà chua thái múi cau cho ra màu đỏ đẹp.'),
            (v_recipe_id, 4, 'Nấu nước lèo', 'Đun sôi lại nồi nước dùng, múc từng muỗng chả cá còn lại thả vào nấu chín, tiếp tục cho dầu điều, cà chua xào, phần cà chua tươi và dứa vào, nêm muối và hạt nêm vừa miệng.'),
            (v_recipe_id, 5, 'Hoàn thành', 'Trụng bún cho ra tô, xếp chả cá chiên thái lát và chả nấu lên trên, chan nước dùng nóng và rắc hành lá.');
    end if;
end $$;

-- [8] Bún mắm (mon_nuoc, is_soup=true)
do $$
declare
    v_recipe_id uuid;
begin
    if not exists (select 1 from public.recipes where source_url = 'https://vi.wikibooks.org/wiki/N%E1%BA%A5u_%C4%83n:B%C3%BAn_m%E1%BA%AFm') then
        insert into public.recipes (
            owner_id, title, description, image_url,
            prep_minutes, cook_minutes, servings, difficulty,
            meal_types, dish_type, is_soup, cost_level,
            tips, time_is_estimate, source_type, status,
            source_url, source_author, source_license, source_changes,
            image_source_url, image_author, image_license
        )
        values (
            NULL, 'Bún mắm', 'Món bún đặc sản miền Tây đậm hương vị mắm cá linh nấu cùng sườn heo, cà tím, tôm, mực ống và thịt heo quay giòn.', 'https://thumb.wikimedia.org/wikipedia/commons/thumb/7/79/B%C3%BAn_M%E1%BA%AFm_S%C3%B3c_Tr%C4%83ng.jpg/1280px-B%C3%BAn_M%E1%BA%AFm_S%C3%B3c_Tr%C4%83ng.jpg',
            15, 30, 4, 'trung_binh',
            array['trua', 'toi']::text[], 'mon_nuoc', true, 'cao',
            'Nấu tan mắm cá linh rồi lọc kỹ qua rây để loại bỏ xương vụn trước khi hòa vào nồi nước dùng sườn.', true, 'wiki', 'published',
            'https://vi.wikibooks.org/wiki/N%E1%BA%A5u_%C4%83n:B%C3%BAn_m%E1%BA%AFm', 'NewUniverse (Wikibooks tiếng Việt)', 'CC BY-SA 4.0', 'Chỉnh lại trình tự sơ chế hải sản, lọc mắm và hoàn thiện tô bún dựa trên nguồn Wikibooks.',
            'https://commons.wikimedia.org/wiki/File:B%C3%BAn_M%E1%BA%AFm_S%C3%B3c_Tr%C4%83ng.jpg', 'Alpha', 'CC BY-SA 2.0'
        )
        returning id into v_recipe_id;

        insert into public.recipe_ingredients (recipe_id, ingredient_id, quantity_text, note, is_optional, position)
        values
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Mắm cá linh')) limit 1), '150 g', NULL, false, 1),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Tôm tươi')) limit 1), '200 g', 'cắt bỏ râu và đầu', false, 2),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Mực tươi')) limit 1), '1 con', 'mực ống cắt khoanh', false, 3),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Sườn heo')) limit 1), '200 g', 'chặt khúc', false, 4),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Thịt heo quay')) limit 1), '200 g', 'cắt miếng vừa ăn', false, 5),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Cà tím')) limit 1), '1 quả', 'cắt khúc', false, 6),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Bún tươi')) limit 1), '1 kg', NULL, false, 7),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Sả')) limit 1), '2 cây', 'đập dập, băm nhỏ', false, 8),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Ớt')) limit 1), '2 quả', 'cắt nhỏ', false, 9),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Ngò rí')) limit 1), '100 g', NULL, false, 10),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Hành lá')) limit 1), '100 g', NULL, false, 11),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Đường')) limit 1), 'Vừa đủ', NULL, false, 12),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Hạt nêm')) limit 1), '2 muỗng cà phê', NULL, false, 13),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Muối')) limit 1), '1 muỗng cà phê', NULL, false, 14),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Dầu ăn')) limit 1), '5 ml', NULL, false, 15);

        insert into public.recipe_steps (recipe_id, step_number, title, instruction)
        values
            (v_recipe_id, 1, 'Sơ chế nguyên liệu', 'Làm sạch mực cắt khoanh; rửa tôm bỏ đầu râu; sả đập dập cắt nhỏ; cà tím cắt khúc vừa ăn; sườn heo rửa sạch chặt khúc; hành lá, ngò rí và ớt cắt nhỏ.'),
            (v_recipe_id, 2, 'Nấu và lọc mắm cá linh', 'Đun sôi 200 ml nước rồi cho mắm cá linh vào nấu đến khi thịt cá rã mềm, lọc qua rây bỏ xác chỉ giữ phần nước cốt.'),
            (v_recipe_id, 3, 'Hầm sườn và xào cà tím', 'Đun sôi 500 ml nước cùng sườn heo khoảng 20 phút; trong chảo khác phi thơm sả với dầu ăn rồi cho cà tím vào xào khoảng 3 phút.'),
            (v_recipe_id, 4, 'Nấu nước dùng bún mắm', 'Cho cà tím xào, ớt và nước lọc mắm cá linh vào nồi sườn, nêm muối, hạt nêm và đường vừa ăn rồi nấu thêm 10 phút.'),
            (v_recipe_id, 5, 'Luộc hải sản và trình bày', 'Luộc chín tôm và mực, thái thịt heo quay miếng vừa ăn; xếp bún, hải sản, thịt heo quay, cà tím và rau thơm vào tô rồi chan nước dùng nóng.');
    end if;
end $$;

-- [9] Bún bung (mon_nuoc, is_soup=true)
do $$
declare
    v_recipe_id uuid;
begin
    if not exists (select 1 from public.recipes where source_url = 'https://vi.wikibooks.org/wiki/N%E1%BA%A5u_%C4%83n:B%C3%BAn_bung') then
        insert into public.recipes (
            owner_id, title, description, image_url,
            prep_minutes, cook_minutes, servings, difficulty,
            meal_types, dish_type, is_soup, cost_level,
            tips, time_is_estimate, source_type, status,
            source_url, source_author, source_license, source_changes,
            image_source_url, image_author, image_license
        )
        values (
            NULL, 'Bún bung', 'Món bún dân dã Hà Nội nấu từ sườn non, chân giò, dọc mùng vàng nhẹ mùi nghệ, mọc viên và vị chua thanh của dấm bỗng.', NULL,
            25, 60, 2, 'kho',
            array['sang', 'trua', 'toi']::text[], 'mon_nuoc', true, 'cao',
            'Dọc mùng bóp muối và rửa sạch trước khi chần nước nghệ giúp giảm ngứa và giữ độ giòn xanh đẹp.', true, 'wiki', 'published',
            'https://vi.wikibooks.org/wiki/N%E1%BA%A5u_%C4%83n:B%C3%BAn_bung', 'Hakutora, AmieKim, Iosraia, Mekong Bluesman, Duyệt-phố, Nad 9x cùng 3 cộng tác viên ẩn danh (Wikibooks tiếng Việt)', 'CC BY-SA 4.0', 'Hệ thống hóa các công đoạn hầm xương, xử lý dọc mùng và pha nước dùng từ văn bản gốc Wikibooks.',
            NULL, NULL, NULL
        )
        returning id into v_recipe_id;

        insert into public.recipe_ingredients (recipe_id, ingredient_id, quantity_text, note, is_optional, position)
        values
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Sườn heo')) limit 1), 'Vừa đủ', 'sườn sụn', false, 1),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Chân giò heo')) limit 1), 'Vừa đủ', 'chân giò bó và móng giò', false, 2),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Thịt heo xay')) limit 1), 'Vừa đủ', 'trộn giò sống, nấm hương và nấm mèo làm mọc', false, 3),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Giò sống')) limit 1), 'Vừa đủ', NULL, false, 4),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Nấm đông cô')) limit 1), 'Vừa đủ', NULL, false, 5),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Nấm mèo')) limit 1), 'Vừa đủ', NULL, false, 6),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Cà chua')) limit 1), 'Vừa đủ', 'bỏ hạt, thái múi cau', false, 7),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Dọc mùng')) limit 1), 'Vừa đủ', 'lột vỏ, thái vát', false, 8),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Bột nghệ')) limit 1), 'Vừa đủ', NULL, false, 9),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Dấm bỗng')) limit 1), 'Vừa đủ', NULL, false, 10),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Hành tím')) limit 1), 'Vừa đủ', NULL, false, 11),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Dầu ăn')) limit 1), 'Vừa đủ', NULL, false, 12),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Hành lá')) limit 1), 'Vừa đủ', 'thái nhỏ', false, 13),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Ngò rí')) limit 1), 'Vừa đủ', 'thái nhỏ', false, 14),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Bún tươi')) limit 1), 'Vừa đủ', NULL, false, 15);

        insert into public.recipe_steps (recipe_id, step_number, title, instruction)
        values
            (v_recipe_id, 1, 'Hầm xương và chân giò', 'Chần sơ sườn, chân giò bó và móng giò, rửa sạch rồi cho vào nồi đun sôi, hạ nhỏ lửa và mở vung hớt bọt liên tục để nước trong.'),
            (v_recipe_id, 2, 'Làm nguội thịt và xào sườn', 'Vớt thịt chân giò chín ngâm nước lạnh rồi giữ mát để dễ thái mỏng; sườn hầm 30–40 phút vớt ra xào săn với hành tím phi và bột nghệ; móng giò hầm 50–60 phút rồi vớt ra ráo nước.'),
            (v_recipe_id, 3, 'Sơ chế dọc mùng', 'Bóp dọc mùng với chút muối để khoảng 15 phút rồi rửa thật sạch, chần sơ qua nước sôi và trộn nhẹ với chút nghệ.'),
            (v_recipe_id, 4, 'Nấu mọc và pha dấm bỗng', 'Vo viên hỗn hợp thịt xay, giò sống, nấm hương, nấm mèo rồi thả vào nước dùng; khi mọc nổi lên là chín, vớt ra; nêm nước dùng với dấm bỗng và gia vị vừa miệng.'),
            (v_recipe_id, 5, 'Trình bày', 'Trụng bún cho vào tô, xếp thịt chân giò thái mỏng, sườn xào nghệ, móng giò, mọc viên, dọc mùng, cà chua, hành lá và ngò rí rồi chan nước dùng thật sôi.');
    end if;
end $$;

-- [10] Bún ốc (mon_nuoc, is_soup=true)
do $$
declare
    v_recipe_id uuid;
begin
    if not exists (select 1 from public.recipes where source_url = 'https://vi.wikibooks.org/wiki/N%E1%BA%A5u_%C4%83n:B%C3%BAn_%E1%BB%91c') then
        insert into public.recipes (
            owner_id, title, description, image_url,
            prep_minutes, cook_minutes, servings, difficulty,
            meal_types, dish_type, is_soup, cost_level,
            tips, time_is_estimate, source_type, status,
            source_url, source_author, source_license, source_changes,
            image_source_url, image_author, image_license
        )
        values (
            NULL, 'Bún ốc', 'Bún ốc chuẩn vị với thịt ốc bươu xào nghệ thơm giòn và nước dùng chua thanh từ cà chua, me và dấm bỗng.', 'https://upload.wikimedia.org/wikipedia/commons/3/37/B%C3%BAn_%E1%BB%91c.jpg',
            NULL, NULL, NULL, 'kho',
            array['sang', 'trua', 'toi']::text[], 'mon_nuoc', true, 'vua',
            'Ngâm ốc qua nước vo gạo để nhả sạch bùn đất và chỉ xào ốc nhanh tay trên lửa lớn để ốc giòn, không bị dai.', false, 'wiki', 'published',
            'https://vi.wikibooks.org/wiki/N%E1%BA%A5u_%C4%83n:B%C3%BAn_%E1%BB%91c', 'Hakutora, AmieKim, Iosraia, Đức Anh (Wikibooks tiếng Việt)', 'CC BY-SA 4.0', 'Tách rõ các bước sơ chế ốc, xào ốc ướp nghệ và nấu nước dùng cà chua me dấm.',
            'https://commons.wikimedia.org/wiki/File:B%C3%BAn_%E1%BB%91c.jpg', 'Thang Nguyen from Nottingham, United Kingdom', 'CC BY-SA 2.0'
        )
        returning id into v_recipe_id;

        insert into public.recipe_ingredients (recipe_id, ingredient_id, quantity_text, note, is_optional, position)
        values
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Ốc bươu')) limit 1), '500 g', 'lấy phần thịt nạc ốc', false, 1),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Xương heo')) limit 1), '300 g', 'hầm nước dùng', false, 2),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Cà chua')) limit 1), '500 g', 'chín, chẻ múi cau', false, 3),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Bún tươi')) limit 1), 'Vừa đủ', NULL, false, 4),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Me chín')) limit 1), '150 g', 'lọc lấy nước chua', false, 5),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Dấm bỗng')) limit 1), '1–2 muỗng', 'hoặc giấm thường', false, 6),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Nghệ')) limit 1), '2 muỗng canh', 'nghệ tươi giã nhỏ hoặc 1 muỗng bột nghệ', false, 7),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Hành tây')) limit 1), '100 g', 'hầm cùng xương', false, 8),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Hành tím')) limit 1), 'Vừa đủ', 'một phần băm xào, một phần phi vàng', false, 9),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Tỏi')) limit 1), 'Vừa đủ', 'băm nhuyễn', false, 10),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Gừng')) limit 1), '1 muỗng canh', 'gừng non băm', false, 11),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Hành lá')) limit 1), 'Vừa đủ', 'cắt nhỏ', false, 12),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Ớt')) limit 1), 'Vừa đủ', 'băm xào sa tế', false, 13),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Tía tô')) limit 1), 'Vừa đủ', 'rau thơm ăn kèm', true, 14),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Nước mắm')) limit 1), '1 muỗng canh', NULL, false, 15),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Muối')) limit 1), 'Vừa đủ', NULL, false, 16),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Đường')) limit 1), 'Vừa đủ', NULL, false, 17),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Bột ngọt')) limit 1), 'Vừa đủ', NULL, false, 18),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Dầu ăn')) limit 1), 'Vừa đủ', NULL, false, 19);

        insert into public.recipe_steps (recipe_id, step_number, title, instruction)
        values
            (v_recipe_id, 1, 'Hầm nước dùng và nước me', 'Hầm 300 g xương heo với hành tây và 2 muỗng cà phê muối để thu gần 2 lít nước dùng trong; nấu me chín với nước ấm rồi lọc lấy nước cốt chua.'),
            (v_recipe_id, 2, 'Làm sạch và ướp ốc', 'Ngâm ốc qua nước vo gạo 12 giờ, lấy thịt ốc bóp muối xả sạch nhớt để ráo; ướp thịt ốc với nghệ, nước mắm, muối, gừng băm, dầu ăn và dấm bỗng khoảng 20 phút.'),
            (v_recipe_id, 3, 'Xào ốc nhanh tay', 'Phi thơm hành tỏi băm với dầu ăn, trút ốc vào xào nhanh tay cho vừa chín tới rồi tắt bếp để ốc giữ độ giòn.'),
            (v_recipe_id, 4, 'Nấu nước dùng cà chua', 'Xào chín mềm cà chua, châm nước dùng xương và nước me vào, nêm muối, đường, bột ngọt cho có vị chua thanh đậm đà rồi rắc hành lá cắt nhỏ.'),
            (v_recipe_id, 5, 'Trình bày tô bún ốc', 'Cho bún vào tô, xếp ốc xào lên trên, chan nước dùng cà chua nóng, rắc hành phi, hành lá và dùng kèm rau thơm, ớt xào và nước mắm gừng.');
    end if;
end $$;

commit;

-- ----------------------------------------------------------------------------
-- BATCH 2: Công thức 11–20 (10 món)
-- ----------------------------------------------------------------------------
begin;

-- [11] Hủ tiếu Nam Vang (mon_nuoc, is_soup=true)
do $$
declare
    v_recipe_id uuid;
begin
    if not exists (select 1 from public.recipes where source_url = 'https://vi.wikibooks.org/wiki/N%E1%BA%A5u_%C4%83n:H%E1%BB%A7_ti%E1%BA%BFu_Nam_Vang') then
        insert into public.recipes (
            owner_id, title, description, image_url,
            prep_minutes, cook_minutes, servings, difficulty,
            meal_types, dish_type, is_soup, cost_level,
            tips, time_is_estimate, source_type, status,
            source_url, source_author, source_license, source_changes,
            image_source_url, image_author, image_license
        )
        values (
            NULL, 'Hủ tiếu Nam Vang', 'Món hủ tiếu nước dùng ngọt thanh từ xương heo, khô mực, tôm khô và củ cải trắng, ăn kèm thịt bằm, tôm tươi và tim gan cật.', 'https://thumb.wikimedia.org/wikipedia/commons/thumb/0/04/H%E1%BB%A7_ti%E1%BA%BFu_Nam_Vang.jpg/1280px-H%E1%BB%A7_ti%E1%BA%BFu_Nam_Vang.jpg',
            25, 55, NULL, 'trung_binh',
            array['sang', 'trua', 'toi']::text[], 'mon_nuoc', true, 'cao',
            'Luộc tim, gan, cật vừa sôi lại rồi tắt bếp đậy nắp 15 phút giúp nội tạng chín mềm bên trong mà không bị khô cứng.', true, 'wiki', 'published',
            'https://vi.wikibooks.org/wiki/N%E1%BA%A5u_%C4%83n:H%E1%BB%A7_ti%E1%BA%BFu_Nam_Vang', 'AmieKim, Iosraia, PentelandMartin (Wikibooks tiếng Việt)', 'CC BY-SA 4.0', 'Biên tập lại từng công đoạn nấu nước dùng, xử lý nhân và hoàn thiện tô hủ tiếu.',
            'https://commons.wikimedia.org/wiki/File:H%E1%BB%A7_ti%E1%BA%BFu_Nam_Vang.jpg', 'SauceSupreme', 'CC BY 2.0'
        )
        returning id into v_recipe_id;

        insert into public.recipe_ingredients (recipe_id, ingredient_id, quantity_text, note, is_optional, position)
        values
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Xương heo')) limit 1), '500 g', NULL, false, 1),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Thịt heo xay')) limit 1), '200 g', NULL, false, 2),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Gan heo')) limit 1), '300 g', NULL, false, 3),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Tim heo')) limit 1), '1 cái', NULL, false, 4),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Cật heo')) limit 1), '1 cái', NULL, false, 5),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Tôm tươi')) limit 1), '200–300 g', 'rút chỉ lưng', false, 6),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Tôm khô')) limit 1), '1 nhúm', 'ngâm nước ấm', false, 7),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Mực khô')) limit 1), '1 con vừa', 'nướng thơm', false, 8),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Sợi hủ tiếu')) limit 1), '1 bịch', 'hủ tiếu dai', false, 9),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Củ cải trắng')) limit 1), '1 củ', NULL, false, 10),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Hành tây')) limit 1), '1 củ', NULL, false, 11),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Giá đỗ')) limit 1), 'Vừa đủ', 'ăn kèm', true, 12),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Hẹ')) limit 1), 'Vừa đủ', 'cắt khúc', false, 13),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Xà lách')) limit 1), 'Vừa đủ', 'ăn kèm', true, 14),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Tỏi')) limit 1), 'Vừa đủ', 'băm nhỏ phi vàng', false, 15),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Đường phèn')) limit 1), '1 cục nhỏ', NULL, false, 16),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Muối')) limit 1), 'Vừa đủ', NULL, false, 17),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Hạt nêm')) limit 1), 'Vừa đủ', NULL, false, 18),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Tiêu')) limit 1), 'Vừa đủ', NULL, false, 19),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Rượu trắng')) limit 1), '2 muỗng canh', 'rửa khử mùi cật', false, 20),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Gừng')) limit 1), 'Vài lát', NULL, false, 21),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Dầu ăn')) limit 1), 'Vừa đủ', NULL, false, 22);

        insert into public.recipe_steps (recipe_id, step_number, title, instruction)
        values
            (v_recipe_id, 1, 'Hầm nước dùng ngọt thanh', 'Chần sơ xương heo, cho vào nồi hầm cùng muối và đường phèn; khi sôi thì thả hành tây, tôm khô ngâm mềm, mực khô nướng, củ cải trắng và hạt nêm vào hầm lửa vừa khoảng 45–60 phút, hớt bọt kỹ.'),
            (v_recipe_id, 2, 'Xào thịt bằm và luộc lòng', 'Xào thịt heo xay với chút muối, hạt nêm, tiêu cho ráo; làm sạch cật với nước pha rượu trắng và gừng; chần tim gan cật trong nước sôi có gừng muối 1 phút rồi tắt bếp ủ 15 phút, xả nước lạnh và thái lát.'),
            (v_recipe_id, 3, 'Phi tỏi thơm', 'Băm nhỏ tỏi phi vàng nhẹ trong dầu nóng rồi nhấc ngay khỏi bếp để tỏi không bị cháy đắng.'),
            (v_recipe_id, 4, 'Luộc tôm và nêm nước dùng', 'Đun sôi lại nồi nước dùng, thả tôm tươi vào luộc chín để tăng vị ngọt, cho 1–2 muỗng tỏi phi vào và nêm lại vừa miệng.'),
            (v_recipe_id, 5, 'Trình bày tô hủ tiếu', 'Trụng hủ tiếu cho vào tô, trộn chút dầu tỏi phi, xếp thịt bằm, tôm, tim gan cật thái lát lên mặt, chan nước dùng nóng, rắc hẹ cắt khúc và dùng kèm giá đỗ, xà lách.');
    end if;
end $$;

-- [12] Bánh canh cua (mon_nuoc, is_soup=true)
do $$
declare
    v_recipe_id uuid;
begin
    if not exists (select 1 from public.recipes where source_url = 'https://vi.wikibooks.org/wiki/N%E1%BA%A5u_%C4%83n:B%C3%A1nh_canh_cua') then
        insert into public.recipes (
            owner_id, title, description, image_url,
            prep_minutes, cook_minutes, servings, difficulty,
            meal_types, dish_type, is_soup, cost_level,
            tips, time_is_estimate, source_type, status,
            source_url, source_author, source_license, source_changes,
            image_source_url, image_author, image_license
        )
        values (
            NULL, 'Bánh canh cua', 'Tô bánh canh sánh nhẹ màu dầu điều bắt mắt với nước hầm xương heo, thịt cua, chả tôm tự làm và nấm rơm.', 'https://upload.wikimedia.org/wikipedia/commons/4/4f/B%C3%A1nh_Canh_Cua.jpg',
            20, 55, NULL, 'trung_binh',
            array['sang', 'trua', 'toi']::text[], 'mon_nuoc', true, 'cao',
            'Hòa bột năng với nước lạnh rồi chế từ từ vào nồi nước dùng đang sôi để kiểm soát độ sánh vừa ý.', true, 'wiki', 'published',
            'https://vi.wikibooks.org/wiki/N%E1%BA%A5u_%C4%83n:B%C3%A1nh_canh_cua', 'Đức Anh (Wikibooks tiếng Việt)', 'CC BY-SA 4.0', 'Chuẩn hóa thành phần thịt cua tươi/đóng hộp và sắp xếp lại trình tự nấu nước dùng, xào cua, tạo độ sánh.',
            'https://commons.wikimedia.org/wiki/File:B%C3%A1nh_Canh_Cua.jpg', 'bánh canh cu', 'CC0'
        )
        returning id into v_recipe_id;

        insert into public.recipe_ingredients (recipe_id, ingredient_id, quantity_text, note, is_optional, position)
        values
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Xương heo')) limit 1), '500 g', NULL, false, 1),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Thịt cua')) limit 1), '300 g', 'cua tươi gỡ thịt hoặc đóng hộp', false, 2),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Tôm tươi')) limit 1), '250 g', 'băm nhuyễn làm chả', false, 3),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Bánh canh')) limit 1), '400 g', NULL, false, 4),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Nấm rơm')) limit 1), '200 g', NULL, false, 5),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Hạt điều màu')) limit 1), '30 g', NULL, false, 6),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Hành tây')) limit 1), '2 củ', NULL, false, 7),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Hành tím')) limit 1), 'Vừa đủ', NULL, false, 8),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Hành lá')) limit 1), 'Vừa đủ', 'thái nhỏ', false, 9),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Bột năng')) limit 1), '1 muỗng canh', NULL, false, 10),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Dầu ăn')) limit 1), '4 muỗng canh', NULL, false, 11),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Nước mắm')) limit 1), 'Vừa đủ', NULL, false, 12),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Muối')) limit 1), 'Vừa đủ', NULL, false, 13),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Đường')) limit 1), 'Vừa đủ', NULL, false, 14),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Hạt nêm')) limit 1), 'Vừa đủ', NULL, false, 15),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Tiêu')) limit 1), 'Vừa đủ', NULL, false, 16);

        insert into public.recipe_steps (recipe_id, step_number, title, instruction)
        values
            (v_recipe_id, 1, 'Hầm xương với hành tây', 'Nướng sơ 1 củ hành tây; chần sạch xương heo rồi cho vào nồi cùng hành tây nướng và ít muối hầm khoảng 45–60 phút, vớt xương ra.'),
            (v_recipe_id, 2, 'Làm chả tôm và dầu điều', 'Băm nhỏ tôm và ướp với muối, đường, hạt nêm, tiêu; thắng dầu ăn với hạt điều màu rồi rây bỏ hạt.'),
            (v_recipe_id, 3, 'Xào thịt cua', 'Phi thơm 1/2 củ hành tây trong chảo, cho thịt cua cùng 2 muỗng dầu điều vào đảo nhẹ tay trên lửa nhỏ.'),
            (v_recipe_id, 4, 'Nấu nước dùng sánh', 'Đun sôi lại nước dùng, múc từng muỗng chả tôm thả vào nấu chín rồi vớt ra; thêm nấm rơm, dầu điều và nước bột năng pha loãng vào khuấy đều đến khi sánh nhẹ, nêm muối, hạt nêm và nước mắm vừa ăn.'),
            (v_recipe_id, 5, 'Trình bày', 'Cho sợi bánh canh, thịt cua và chả tôm vào tô, chan nước dùng nóng ngập mặt và rắc hành lá.');
    end if;
end $$;

-- [13] Bánh đa cua (mon_nuoc, is_soup=true)
do $$
declare
    v_recipe_id uuid;
begin
    if not exists (select 1 from public.recipes where source_url = 'https://vi.wikibooks.org/wiki/N%E1%BA%A5u_%C4%83n:B%C3%A1nh_%C4%91a_cua') then
        insert into public.recipes (
            owner_id, title, description, image_url,
            prep_minutes, cook_minutes, servings, difficulty,
            meal_types, dish_type, is_soup, cost_level,
            tips, time_is_estimate, source_type, status,
            source_url, source_author, source_license, source_changes,
            image_source_url, image_author, image_license
        )
        values (
            NULL, 'Bánh đa cua', 'Đặc sản Hải Phòng nổi tiếng với sợi bánh đa đỏ dai ngon, riêu cua đồng thơm ngậy gạch cua phi, chả lá lốt và rau muống chần.', 'https://upload.wikimedia.org/wikipedia/commons/8/81/BANH_DA_CUA_1.jpg',
            45, 80, 4, 'kho',
            array['sang', 'trua', 'toi']::text[], 'mon_nuoc', true, 'cao',
            'Khuấy nhẹ tay lúc nước cua chưa sôi và dừng khuấy khi nước gần sôi để thịt cua đóng tảng không bị vỡ nát.', true, 'wiki', 'published',
            'https://vi.wikibooks.org/wiki/N%E1%BA%A5u_%C4%83n:B%C3%A1nh_%C4%91a_cua', 'Iosraia (Wikibooks tiếng Việt)', 'CC BY-SA 4.0', 'Biên tập lại các bước lọc cua, nấu riêu, xào gạch và chần bánh đa theo nguồn Wikibooks.',
            'https://commons.wikimedia.org/wiki/File:BANH_DA_CUA_1.jpg', 'HoangTuanAnh', 'CC BY-SA 3.0'
        )
        returning id into v_recipe_id;

        insert into public.recipe_ingredients (recipe_id, ingredient_id, quantity_text, note, is_optional, position)
        values
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Cua đồng')) limit 1), '500 g', NULL, false, 1),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Thịt nạc heo')) limit 1), '200 g', 'thái lát mỏng', false, 2),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Cà chua')) limit 1), '2–3 quả', 'thái múi cau', false, 3),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Bánh đa đỏ')) limit 1), 'Vừa đủ', 'hoặc bánh đa trắng', false, 4),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Chả lá lốt')) limit 1), '1 đĩa', 'ăn kèm', true, 5),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Rau muống')) limit 1), 'Vừa đủ', 'nhặt cắt khúc', false, 6),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Me chín')) limit 1), 'Vừa đủ', 'nấu lấy nước chua', false, 7),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Hành tím')) limit 1), 'Vừa đủ', 'băm nhuyễn', false, 8),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Tỏi')) limit 1), 'Vừa đủ', 'băm nhuyễn', false, 9),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Hành lá')) limit 1), 'Vừa đủ', 'thái nhỏ', false, 10),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Ngò rí')) limit 1), 'Vừa đủ', 'thái nhỏ', false, 11),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Chanh')) limit 1), 'Vừa đủ', 'hoặc tắc', true, 12),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Ớt')) limit 1), 'Vừa đủ', 'hoặc tương ớt', true, 13),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Mắm tôm')) limit 1), '1 ít', NULL, true, 14),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Hạt nêm')) limit 1), 'Vừa đủ', NULL, false, 15),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Muối')) limit 1), 'Vừa đủ', NULL, false, 16),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Bột ngọt')) limit 1), 'Vừa đủ', NULL, false, 17),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Dầu ăn')) limit 1), 'Vừa đủ', NULL, false, 18);

        insert into public.recipe_steps (recipe_id, step_number, title, instruction)
        values
            (v_recipe_id, 1, 'Giã lọc cua đồng', 'Rửa sạch cua đồng, bóc mai yếm, khều gạch để riêng rồi giã hoặc xay nhuyễn thân cua với chút muối; hòa nước bóp đều và lọc qua rây 2–3 lần để thu nước thịt cua.'),
            (v_recipe_id, 2, 'Nấu riêu cua và nước me', 'Đun nhỏ lửa nồi nước cua, khuấy nhẹ rồi dừng khuấy khi nước gần sôi để riêu kết tảng, vớt riêu ra bát; cho me vào nồi đun mềm rồi dầm lọc lấy nước chua, nêm muối, hạt nêm, bột ngọt và chút mắm tôm.'),
            (v_recipe_id, 3, 'Phi gạch cua và xào cà chua', 'Phi thơm hành tỏi băm rồi cho gạch cua vào xào nhanh trút lên bát riêu; dùng chảo đó xào chín cà chua rồi trút vào nồi nước dùng.'),
            (v_recipe_id, 4, 'Chần thịt và rau', 'Thái mỏng thịt heo chần chín; chần nhanh rau muống và ngâm mềm bánh đa rồi nhúng qua nước sôi.'),
            (v_recipe_id, 5, 'Trình bày', 'Xếp bánh đa, thịt heo, riêu gạch cua, rau muống và chả lá lốt vào bát, chan nước dùng nóng, thêm hành ngò, chanh và tương ớt.');
    end if;
end $$;

-- [14] Canh chua cá (mon_nuoc, is_soup=true)
do $$
declare
    v_recipe_id uuid;
begin
    if not exists (select 1 from public.recipes where source_url = 'https://en.wikibooks.org/wiki/Cookbook:Canh_Chua_(Vietnamese_Hot_and_Sour_Soup)') then
        insert into public.recipes (
            owner_id, title, description, image_url,
            prep_minutes, cook_minutes, servings, difficulty,
            meal_types, dish_type, is_soup, cost_level,
            tips, time_is_estimate, source_type, status,
            source_url, source_author, source_license, source_changes,
            image_source_url, image_author, image_license
        )
        values (
            NULL, 'Canh chua cá', 'Món canh chua thanh mát đặc trưng của Việt Nam nấu từ cá, măng chua, dứa thơm và rau thơm.', 'https://thumb.wikimedia.org/wikipedia/commons/thumb/6/63/Canh_chua_c%C3%A1_l%C3%B3c_%E1%BB%9F_Th%E1%BB%A7y_Tr%C3%BAc_Qu%C3%A1n%2C_%C4%91%C6%B0%E1%BB%9Dng_Nguy%E1%BB%85n_Nh%E1%BB%AF_L%C3%A3m_%282%29.jpg/1280px-Canh_chua_c%C3%A1_l%C3%B3c_%E1%BB%9F_Th%E1%BB%A7y_Tr%C3%BAc_Qu%C3%A1n%2C_%C4%91%C6%B0%E1%BB%9Dng_Nguy%E1%BB%85n_Nh%E1%BB%AF_L%C3%A3m_%282%29.jpg',
            15, 15, NULL, 'de',
            array['trua', 'toi']::text[], 'mon_nuoc', true, 'vua',
            'Ướp cá trước với đầu hành đập dập, nước mắm và tiêu giúp thịt cá săn và đậm đà, không bị tanh khi nấu canh.', true, 'wiki', 'published',
            'https://en.wikibooks.org/wiki/Cookbook:Canh_Chua_(Vietnamese_Hot_and_Sour_Soup)', 'Cộng tác viên ẩn danh (Wikibooks Cookbook)', 'CC BY-SA 4.0', 'Dịch từ tiếng Anh sang tiếng Việt, quy đổi đơn vị rõ ràng và giữ nguyên số phút ướp và nấu từ nguồn.',
            'https://commons.wikimedia.org/wiki/File:Canh_chua_c%C3%A1_l%C3%B3c_%E1%BB%9F_Th%E1%BB%A7y_Tr%C3%BAc_Qu%C3%A1n,_%C4%91%C6%B0%E1%BB%9Dng_Nguy%E1%BB%85n_Nh%E1%BB%AF_L%C3%A3m_(2).jpg', 'Phương Huy (thảo luận)', 'Public domain'
        )
        returning id into v_recipe_id;

        insert into public.recipe_ingredients (recipe_id, ingredient_id, quantity_text, note, is_optional, position)
        values
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Cá lóc')) limit 1), '1 con', 'hoặc cá thịt trắng chắc thịt', false, 1),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Măng chua')) limit 1), '120 g (1/2 chén)', NULL, false, 2),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Dứa')) limit 1), '1/4 quả', 'bỏ lõi, thái lát', false, 3),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Hành lá')) limit 1), '2 nhánh', 'đầu hành đập dập để ướp, phần lá thái nhỏ', false, 4),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Ngò rí')) limit 1), '2 muỗng canh', 'thái nhỏ', false, 5),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Nước mắm')) limit 1), '2 muỗng canh + 4 muỗng cà phê', NULL, false, 6),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Muối')) limit 1), '3 muỗng cà phê', NULL, false, 7),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Tiêu')) limit 1), 'Vừa đủ', NULL, false, 8);

        insert into public.recipe_steps (recipe_id, step_number, title, instruction)
        values
            (v_recipe_id, 1, 'Ướp cá', 'Làm sạch cá, cắt khúc rồi ướp trong 15 phút với đầu hành đập dập, 4 muỗng cà phê nước mắm, 1 muỗng cà phê muối và tiêu xay.'),
            (v_recipe_id, 2, 'Nấu măng chua và dứa', 'Đun sôi 950 ml nước, cho măng chua và dứa thái lát vào nấu sôi khoảng 5 phút cho ra vị chua ngọt.'),
            (v_recipe_id, 3, 'Nấu cá và hoàn thiện', 'Thả cá đã ướp vào nồi nấu tiếp khoảng 10 phút, nêm 2 muỗng canh nước mắm và 2 muỗng cà phê muối còn lại; múc ra tô, rắc ngò rí và hành lá thái nhỏ.');
    end if;
end $$;

-- [15] Canh khổ qua nhồi thịt (mon_nuoc, is_soup=true)
do $$
declare
    v_recipe_id uuid;
begin
    if not exists (select 1 from public.recipes where source_url = 'https://vi.wikibooks.org/wiki/N%E1%BA%A5u_%C4%83n:Canh_kh%E1%BB%95_qua_nh%E1%BB%93i_th%E1%BB%8Bt') then
        insert into public.recipes (
            owner_id, title, description, image_url,
            prep_minutes, cook_minutes, servings, difficulty,
            meal_types, dish_type, is_soup, cost_level,
            tips, time_is_estimate, source_type, status,
            source_url, source_author, source_license, source_changes,
            image_source_url, image_author, image_license
        )
        values (
            NULL, 'Canh khổ qua nhồi thịt', 'Món canh thanh mát quen thuộc trong bữa cơm Việt với khổ qua nhồi thịt heo băm trộn nấm mèo và hành lá.', 'https://thumb.wikimedia.org/wikipedia/commons/thumb/8/8d/Canh_kh%E1%BB%95_qua.JPG/1280px-Canh_kh%E1%BB%95_qua.JPG',
            18, 27, 4, 'de',
            array['trua', 'toi']::text[], 'mon_nuoc', true, 'vua',
            'Không đậy nắp nồi khi hầm và thường xuyên hớt bọt để nước canh khổ qua trong và đẹp mắt.', true, 'wiki', 'published',
            'https://vi.wikibooks.org/wiki/N%E1%BA%A5u_%C4%83n:Canh_kh%E1%BB%95_qua_nh%E1%BB%93i_th%E1%BB%8Bt', 'AmieKim, Iosraia, PentelandMartin, Đức Anh cùng 1 cộng tác viên ẩn danh (Wikibooks tiếng Việt)', 'CC BY-SA 4.0', 'Biên tập lại các bước sơ chế khổ qua và nấu canh từ nguồn Wikibooks.',
            'https://commons.wikimedia.org/wiki/File:Canh_kh%E1%BB%95_qua.JPG', 'Ngô Trung', 'CC BY-SA 3.0'
        )
        returning id into v_recipe_id;

        insert into public.recipe_ingredients (recipe_id, ingredient_id, quantity_text, note, is_optional, position)
        values
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Khổ qua')) limit 1), '3 quả', 'cắt đôi, bỏ sạch ruột hạt', false, 1),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Thịt nạc heo')) limit 1), '200 g', 'thịt vai băm nhỏ', false, 2),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Nấm mèo')) limit 1), '2 tai', 'ngâm nở, thái chỉ', false, 3),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Hành lá')) limit 1), 'Vừa đủ', 'thái nhỏ', false, 4),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Ngò rí')) limit 1), 'Vừa đủ', NULL, false, 5),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Nước mắm')) limit 1), 'Vừa đủ', NULL, false, 6),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Muối')) limit 1), 'Vừa đủ', NULL, false, 7),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Hạt nêm')) limit 1), 'Vừa đủ', NULL, false, 8),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Tiêu')) limit 1), 'Vừa đủ', NULL, false, 9);

        insert into public.recipe_steps (recipe_id, step_number, title, instruction)
        values
            (v_recipe_id, 1, 'Chuẩn bị nhân thịt', 'Băm nhỏ thịt vai heo, trộn đều với nấm mèo thái chỉ, hành lá, tiêu, muối và hạt nêm cho vừa ăn.'),
            (v_recipe_id, 2, 'Nhồi khổ qua', 'Rửa sạch khổ qua cắt đôi, móc bỏ hết hạt rồi dùng muỗng nhỏ nhồi chặt phần nhân thịt vào từng khúc.'),
            (v_recipe_id, 3, 'Hầm canh', 'Đun sôi nồi nước có chút muối, thả khổ qua nhồi thịt vào rồi hạ lửa nhỏ hầm đến khi dùng đũa xăm qua thấy khổ qua mềm; không đậy nắp và hớt bọt thường xuyên.'),
            (v_recipe_id, 4, 'Nêm lại và hoàn thành', 'Nêm thêm nước mắm hoặc gia vị vừa miệng, rắc ngò rí lên mặt rồi tắt bếp dùng nóng.');
    end if;
end $$;

-- [16] Canh cà chua trứng (mon_nuoc, is_soup=true)
do $$
declare
    v_recipe_id uuid;
begin
    if not exists (select 1 from public.recipes where source_url = 'https://vi.wikibooks.org/wiki/N%E1%BA%A5u_%C4%83n:Canh_c%C3%A0_chua_tr%E1%BB%A9ng') then
        insert into public.recipes (
            owner_id, title, description, image_url,
            prep_minutes, cook_minutes, servings, difficulty,
            meal_types, dish_type, is_soup, cost_level,
            tips, time_is_estimate, source_type, status,
            source_url, source_author, source_license, source_changes,
            image_source_url, image_author, image_license
        )
        values (
            NULL, 'Canh cà chua trứng', 'Món canh gia đình nhanh gọn, dễ nấu với vị chua dịu của cà chua chín quyện cùng vân trứng gà tơi mềm.', 'https://upload.wikimedia.org/wikipedia/commons/d/d4/Canh_ca_chua_trung.png',
            6, 10, NULL, 'de',
            array['trua', 'toi']::text[], 'mon_nuoc', true, 'thap',
            'Chế trứng đã đánh tan từ từ vào nồi canh đang sôi và khuấy nhẹ một chiều để tạo sợi vân trứng đẹp.', true, 'wiki', 'published',
            'https://vi.wikibooks.org/wiki/N%E1%BA%A5u_%C4%83n:Canh_c%C3%A0_chua_tr%E1%BB%A9ng', 'ThiênĐế98, AmieKim, Iosraia (Wikibooks tiếng Việt)', 'CC BY-SA 4.0', 'Tách thành từng bước rõ ràng và chuẩn hóa tên nguyên liệu.',
            'https://commons.wikimedia.org/wiki/File:Canh_ca_chua_trung.png', 'Nguyen Thi Quynh Tram', 'CC BY 3.0'
        )
        returning id into v_recipe_id;

        insert into public.recipe_ingredients (recipe_id, ingredient_id, quantity_text, note, is_optional, position)
        values
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Cà chua')) limit 1), '3–4 quả', 'thái múi cau', false, 1),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Trứng gà')) limit 1), '2 quả', 'đánh tan', false, 2),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Thì là')) limit 1), '1 ít', 'hoặc hành lá thái nhỏ', false, 3),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Dầu ăn')) limit 1), '1 muỗng canh', NULL, false, 4),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Muối')) limit 1), 'Vừa đủ', NULL, false, 5),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Hạt nêm')) limit 1), 'Vừa đủ', NULL, false, 6);

        insert into public.recipe_steps (recipe_id, step_number, title, instruction)
        values
            (v_recipe_id, 1, 'Sơ chế nguyên liệu', 'Đánh tan đều trứng gà ra chén; rửa sạch cà chua và thái múi cau.'),
            (v_recipe_id, 2, 'Xào cà chua lấy màu', 'Làm nóng dầu ăn trong nồi, cho một nửa lượng cà chua vào xào mềm cho ra màu đẹp rồi thêm nước và chút muối đun sôi.'),
            (v_recipe_id, 3, 'Tạo vân trứng và hoàn thiện', 'Khi nước canh sôi thì rót từ từ trứng vào, tay còn lại dùng đũa khuấy nhẹ cho trứng bông vân; nêm hạt nêm, cho nốt phần cà chua còn lại vào rồi tắt bếp và rắc thì là hoặc hành lá.');
    end if;
end $$;

-- [17] Canh măng nấu chân giò (mon_nuoc, is_soup=true)
do $$
declare
    v_recipe_id uuid;
begin
    if not exists (select 1 from public.recipes where source_url = 'https://vi.wikibooks.org/wiki/N%E1%BA%A5u_%C4%83n:Canh_m%C4%83ng_n%E1%BA%A5u_ch%C3%A2n_gi%C3%B2') then
        insert into public.recipes (
            owner_id, title, description, image_url,
            prep_minutes, cook_minutes, servings, difficulty,
            meal_types, dish_type, is_soup, cost_level,
            tips, time_is_estimate, source_type, status,
            source_url, source_author, source_license, source_changes,
            image_source_url, image_author, image_license
        )
        values (
            NULL, 'Canh măng nấu chân giò', 'Món canh truyền thống ngày lễ Tết miền Bắc với măng khô giòn ngấm vị và chân giò heo ninh mềm béo ngậy.', 'https://upload.wikimedia.org/wikipedia/commons/2/2f/Canh_m%C4%83ng_h%E1%BA%A7m_th%E1%BB%8Bt_heo.jpg',
            NULL, NULL, NULL, 'trung_binh',
            array['trua', 'toi']::text[], 'mon_nuoc', true, 'cao',
            'Luộc măng khô và thay nước 2–3 lần đến khi nước trong để loại bỏ vị hăng đắng của măng.', false, 'wiki', 'published',
            'https://vi.wikibooks.org/wiki/N%E1%BA%A5u_%C4%83n:Canh_m%C4%83ng_n%E1%BA%A5u_ch%C3%A2n_gi%C3%B2', 'AmieKim, Iosraia (Wikibooks tiếng Việt)', 'CC BY-SA 4.0', 'Biên tập lại quy trình ngâm luộc măng, ninh chân giò và hoàn thiện nồi canh.',
            'https://commons.wikimedia.org/wiki/File:Canh_m%C4%83ng_h%E1%BA%A7m_th%E1%BB%8Bt_heo.jpg', 'Phương Huy at Vietnamese Wikipedia', 'Public domain'
        )
        returning id into v_recipe_id;

        insert into public.recipe_ingredients (recipe_id, ingredient_id, quantity_text, note, is_optional, position)
        values
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Măng khô')) limit 1), '300 g', NULL, false, 1),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Chân giò heo')) limit 1), '1,5 kg', 'chặt miếng to', false, 2),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Nấm mèo')) limit 1), 'Vừa đủ', 'ngâm nở, cắt chân', false, 3),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Hành lá')) limit 1), 'Vừa đủ', 'phần đầu trắng chẻ dọc, lá cắt khúc', false, 4),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Dầu ăn')) limit 1), '1 ít', NULL, false, 5),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Hạt nêm')) limit 1), 'Vừa đủ', NULL, false, 6),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Bột ngọt')) limit 1), 'Vừa đủ', NULL, false, 7);

        insert into public.recipe_steps (recipe_id, step_number, title, instruction)
        values
            (v_recipe_id, 1, 'Ngâm và luộc kỹ măng khô', 'Ngâm măng khô trong nước vo gạo 8–10 giờ cho nở mềm, cắt bỏ phần già, rửa sạch rồi luộc kỹ và thay nước 2–3 lần đến khi nước luộc hết màu vàng sậm.'),
            (v_recipe_id, 2, 'Ninh chân giò', 'Cạo rửa sạch chân giò heo, chặt miếng vừa ăn rồi cho vào nước lạnh ninh kỹ trên lửa vừa đến khi bắt đầu mềm.'),
            (v_recipe_id, 3, 'Xào thơm măng và nấm', 'Ngâm nở nấm mèo và bỏ chân; phi thơm đầu hành trắng với chút dầu ăn rồi cho măng vào xào săn cùng gia vị cho đậm đà.'),
            (v_recipe_id, 4, 'Nấu hoàn chỉnh nồi canh', 'Trút măng xào vào nồi chân giò ninh chung đến khi cả măng và thịt đều mềm; trước khi ăn thả đầu hành chẻ, nấm mèo vào đun sôi 3 phút, thêm hành lá cắt khúc và nêm vừa ăn.');
    end if;
end $$;

-- [18] Canh sườn chua (mon_nuoc, is_soup=true)
do $$
declare
    v_recipe_id uuid;
begin
    if not exists (select 1 from public.recipes where source_url = 'https://vi.wikibooks.org/wiki/N%E1%BA%A5u_%C4%83n:Canh_s%C6%B0%E1%BB%9Dn_chua') then
        insert into public.recipes (
            owner_id, title, description, image_url,
            prep_minutes, cook_minutes, servings, difficulty,
            meal_types, dish_type, is_soup, cost_level,
            tips, time_is_estimate, source_type, status,
            source_url, source_author, source_license, source_changes,
            image_source_url, image_author, image_license
        )
        values (
            NULL, 'Canh sườn chua', 'Canh sườn heo nấu chua cùng cà chua và quả sấu tạo vị chua thanh nhẹ, dễ ăn cho bữa cơm gia đình.', NULL,
            15, 30, NULL, 'de',
            array['trua', 'toi']::text[], 'mon_nuoc', true, 'vua',
            'Luộc chín sấu rồi dầm nát lọc lấy nước giúp canh có vị chua đều mà không bị lợn cợn vỏ hạt.', true, 'wiki', 'published',
            'https://vi.wikibooks.org/wiki/N%E1%BA%A5u_%C4%83n:Canh_s%C6%B0%E1%BB%9Dn_chua', 'AmieKim, Iosraia, Đức Anh (Wikibooks tiếng Việt)', 'CC BY-SA 4.0', 'Sắp xếp thành từng bước nấu rõ ràng và chuẩn hóa tên nguyên liệu.',
            NULL, NULL, NULL
        )
        returning id into v_recipe_id;

        insert into public.recipe_ingredients (recipe_id, ingredient_id, quantity_text, note, is_optional, position)
        values
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Sườn heo')) limit 1), '1 kg', 'sườn thăn chặt miếng 2 cm', false, 1),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Cà chua')) limit 1), '300 g', 'thái múi cau', false, 2),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Quả sấu')) limit 1), '100 g', NULL, false, 3),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Hành lá')) limit 1), 'Vừa đủ', 'thái nhỏ', false, 4),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Ngò rí')) limit 1), 'Vừa đủ', 'rau thơm thái nhỏ', false, 5),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Hạt nêm')) limit 1), 'Vừa đủ', NULL, false, 6),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Bột ngọt')) limit 1), 'Vừa đủ', NULL, false, 7),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Dầu ăn')) limit 1), 'Vừa đủ', NULL, false, 8);

        insert into public.recipe_steps (recipe_id, step_number, title, instruction)
        values
            (v_recipe_id, 1, 'Sơ chế và đảo sườn', 'Rửa sạch sườn để ráo, phi thơm hành rồi cho một phần cà chua vào xào nhuyễn, cho sườn vào đảo săn, chế lượng nước vừa đủ và nêm gia vị.'),
            (v_recipe_id, 2, 'Ninh sườn và dầm sấu', 'Đun nhỏ lửa mở vung đến khi sườn mềm, thả phần cà chua còn lại và quả sấu vào luộc chín rồi vớt sấu dầm nát lọc lấy nước chua trút lại vào nồi.'),
            (v_recipe_id, 3, 'Hoàn thành', 'Đun thêm khoảng 5 phút, nêm gia vị và bột ngọt vừa ăn, thả hành lá và rau thơm thái nhỏ vào rồi tắt bếp.');
    end if;
end $$;

-- [19] Cháo gà (mon_nuoc, is_soup=true)
do $$
declare
    v_recipe_id uuid;
begin
    if not exists (select 1 from public.recipes where source_url = 'https://vi.wikibooks.org/wiki/N%E1%BA%A5u_%C4%83n:Ch%C3%A1o_g%C3%A0') then
        insert into public.recipes (
            owner_id, title, description, image_url,
            prep_minutes, cook_minutes, servings, difficulty,
            meal_types, dish_type, is_soup, cost_level,
            tips, time_is_estimate, source_type, status,
            source_url, source_author, source_license, source_changes,
            image_source_url, image_author, image_license
        )
        values (
            NULL, 'Cháo gà', 'Món cháo gà nóng hổi, ngọt thanh từ nước luộc gà và thịt gà xé sợi, thích hợp cho bữa sáng hoặc khi cần bồi bổ.', 'https://thumb.wikimedia.org/wikipedia/commons/thumb/8/86/Ch%C3%A1o_g%C3%A0_nh%C3%A0_l%C3%A0m%2C_th%C3%A1ng_5_n%C4%83m_2020_%281%29.jpg/1280px-Ch%C3%A1o_g%C3%A0_nh%C3%A0_l%C3%A0m%2C_th%C3%A1ng_5_n%C4%83m_2020_%281%29.jpg',
            15, 50, 4, 'trung_binh',
            array['sang', 'toi']::text[], 'mon_nuoc', true, 'vua',
            'Thêm chút nước mắm khi nêm giúp nồi cháo dậy mùi thơm; có thể rắc thêm gừng thái chỉ và tía tô nếu dùng giải cảm.', true, 'wiki', 'published',
            'https://vi.wikibooks.org/wiki/N%E1%BA%A5u_%C4%83n:Ch%C3%A1o_g%C3%A0', 'Hakutora, Iosraia, Du hoặc du (Wikibooks tiếng Việt)', 'CC BY-SA 4.0', 'Biên tập lại công thức nấu cháo gà truyền thống trên bếp thành các bước gọn gàng.',
            'https://commons.wikimedia.org/wiki/File:Ch%C3%A1o_g%C3%A0_nh%C3%A0_l%C3%A0m,_th%C3%A1ng_5_n%C4%83m_2020_(1).jpg', 'Phương Huy', 'CC BY-SA 4.0'
        )
        returning id into v_recipe_id;

        insert into public.recipe_ingredients (recipe_id, ingredient_id, quantity_text, note, is_optional, position)
        values
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Thịt gà')) limit 1), '800 g', NULL, false, 1),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Gạo tẻ')) limit 1), '200 g', 'gạo thơm', false, 2),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Hành lá')) limit 1), 'Vừa đủ', 'thái nhỏ', false, 3),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Ngò rí')) limit 1), 'Vừa đủ', 'thái nhỏ', false, 4),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Chanh')) limit 1), '1 quả', 'ăn kèm', true, 5),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Muối')) limit 1), 'Vừa đủ', NULL, false, 6),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Hạt nêm')) limit 1), 'Vừa đủ', NULL, false, 7),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Nước mắm')) limit 1), '1 ít', NULL, false, 8),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Tiêu')) limit 1), 'Vừa đủ', NULL, false, 9);

        insert into public.recipe_steps (recipe_id, step_number, title, instruction)
        values
            (v_recipe_id, 1, 'Làm sạch và luộc gà', 'Xát muối rửa sạch thịt gà cho hết mùi hôi, cho vào nồi luộc chín với chút muối rồi vớt gà ra để nguội.'),
            (v_recipe_id, 2, 'Xé thịt và ninh gạo', 'Gỡ lấy phần thịt gà xé sợi để riêng; vo sạch gạo tẻ rồi cho vào nồi nước luộc gà cùng phần xương đã lọc để ninh cháo.'),
            (v_recipe_id, 3, 'Ninh nhừ cháo', 'Đậy vung ninh lửa vừa cho đến khi hạt gạo nở nhừ và sánh mịn, chú ý khuấy nhẹ để không bén đáy nồi rồi gắp bỏ xương gà.'),
            (v_recipe_id, 4, 'Hoàn thành nồi cháo', 'Trút thịt gà xé vào đun sôi lại, châm thêm nước nếu cháo quá đặc, nêm hạt nêm, muối và chút nước mắm, rắc hành lá, ngò rí thái nhỏ rồi múc ra bát dùng nóng với tiêu và chanh.');
    end if;
end $$;

-- [20] Cháo sườn (mon_nuoc, is_soup=true)
do $$
declare
    v_recipe_id uuid;
begin
    if not exists (select 1 from public.recipes where source_url = 'https://vi.wikibooks.org/wiki/N%E1%BA%A5u_%C4%83n:Ch%C3%A1o_s%C6%B0%E1%BB%9Dn') then
        insert into public.recipes (
            owner_id, title, description, image_url,
            prep_minutes, cook_minutes, servings, difficulty,
            meal_types, dish_type, is_soup, cost_level,
            tips, time_is_estimate, source_type, status,
            source_url, source_author, source_license, source_changes,
            image_source_url, image_author, image_license
        )
        values (
            NULL, 'Cháo sườn', 'Cháo sườn nấu từ bột gạo xay mịn hòa nước hầm sườn non sánh mượt, dịu nhẹ cho bữa sáng.', NULL,
            15, 95, NULL, 'de',
            array['sang', 'toi']::text[], 'mon_nuoc', true, 'vua',
            'Khuấy đều tay liên tục khi nấu bột gạo để cháo chín mịn mà không bị vón cục hay khê đáy nồi.', true, 'wiki', 'published',
            'https://vi.wikibooks.org/wiki/N%E1%BA%A5u_%C4%83n:Ch%C3%A1o_s%C6%B0%E1%BB%9Dn', 'Cộng tác viên ẩn danh (Wikibooks tiếng Việt)', 'CC BY-SA 4.0', 'Tách rõ các bước ninh sườn, xào thịt và khuấy cháo bột theo nguồn Wikibooks.',
            NULL, NULL, NULL
        )
        returning id into v_recipe_id;

        insert into public.recipe_ingredients (recipe_id, ingredient_id, quantity_text, note, is_optional, position)
        values
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Sườn heo')) limit 1), '600 g', 'sườn non chặt miếng', false, 1),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Gạo tẻ')) limit 1), '400 g', 'xay thành bột mịn', false, 2),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Dầu ăn')) limit 1), '1 ít', NULL, false, 3),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Bột năng')) limit 1), '2 muỗng nhỏ', 'hoặc bột đao tạo độ sánh', true, 4),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Nước mắm')) limit 1), 'Vừa đủ', NULL, false, 5),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Bột ngọt')) limit 1), 'Vừa đủ', NULL, false, 6),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Tiêu')) limit 1), 'Vừa đủ', NULL, false, 7),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Ngò rí')) limit 1), 'Vừa đủ', 'ăn kèm', true, 8);

        insert into public.recipe_steps (recipe_id, step_number, title, instruction)
        values
            (v_recipe_id, 1, 'Ninh sườn lấy nước ngọt', 'Rửa sạch sườn non, cho vào nồi ngập nước đun sôi và hớt sạch bọt rồi đậy vung ninh nhỏ lửa khoảng 1 giờ.'),
            (v_recipe_id, 2, 'Gỡ thịt và xào thơm', 'Vớt sườn ra để nguội, gỡ lấy phần thịt nạc ướp chút nước mắm rồi xào qua với dầu ăn cho thơm, xúc ra bát.'),
            (v_recipe_id, 3, 'Nấu cháo bột gạo', 'Hòa bột gạo tẻ mịn với nước ninh xương, đặt lên bếp vừa nấu vừa khuấy đều tay, cho thịt sườn xào vào nấu cùng khoảng 30 phút cho cháo sánh mượt rồi hòa bột năng vào, nêm nước mắm, bột ngọt vừa ăn và rắc tiêu, ngò rí.');
    end if;
end $$;

commit;

-- ----------------------------------------------------------------------------
-- BATCH 3: Công thức 21–30 (10 món)
-- ----------------------------------------------------------------------------
begin;

-- [21] Ba chỉ kho nấm đông cô (mon_man, is_soup=false)
do $$
declare
    v_recipe_id uuid;
begin
    if not exists (select 1 from public.recipes where source_url = 'https://vi.wikibooks.org/wiki/N%E1%BA%A5u_%C4%83n:Ba_ch%E1%BB%89_kho_n%E1%BA%A5m_%C4%91%C3%B4ng_c%C3%B4') then
        insert into public.recipes (
            owner_id, title, description, image_url,
            prep_minutes, cook_minutes, servings, difficulty,
            meal_types, dish_type, is_soup, cost_level,
            tips, time_is_estimate, source_type, status,
            source_url, source_author, source_license, source_changes,
            image_source_url, image_author, image_license
        )
        values (
            NULL, 'Ba chỉ kho nấm đông cô', 'Thịt ba chỉ kho mềm quyện vị ngọt thanh của nước dừa tươi và hương thơm nấm đông cô, rất đưa cơm.', NULL,
            15, 27, NULL, 'trung_binh',
            array['trua', 'toi']::text[], 'mon_man', false, 'vua',
            'Chần sơ thịt ba chỉ qua nước sôi giúp thịt dễ thái miếng đều và kho trong thố đất khi ăn sẽ giữ nóng lâu hơn.', true, 'wiki', 'published',
            'https://vi.wikibooks.org/wiki/N%E1%BA%A5u_%C4%83n:Ba_ch%E1%BB%89_kho_n%E1%BA%A5m_%C4%91%C3%B4ng_c%C3%B4', 'KhangXYZ cùng 2 cộng tác viên ẩn danh (Wikibooks tiếng Việt)', 'CC BY-SA 4.0', 'Biên tập lại hướng dẫn từng bước và ghi nhận mẹo chần thịt từ nguồn Wikibooks.',
            NULL, NULL, NULL
        )
        returning id into v_recipe_id;

        insert into public.recipe_ingredients (recipe_id, ingredient_id, quantity_text, note, is_optional, position)
        values
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Thịt ba chỉ')) limit 1), '200 g', 'thái miếng vừa ăn', false, 1),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Nấm đông cô')) limit 1), '100 g', 'nấm tươi', false, 2),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Nước dừa tươi')) limit 1), '200 ml', NULL, false, 3),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Hành lá')) limit 1), '1 nhánh', 'thái nhỏ', false, 4),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Hạt nêm')) limit 1), '1 muỗng cà phê', NULL, false, 5),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Đường')) limit 1), '1 muỗng canh', NULL, false, 6),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Nước mắm')) limit 1), '2 muỗng canh', NULL, false, 7),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Tiêu')) limit 1), 'Vừa đủ', NULL, false, 8),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Dầu ăn')) limit 1), '1 ít', NULL, false, 9);

        insert into public.recipe_steps (recipe_id, step_number, title, instruction)
        values
            (v_recipe_id, 1, 'Sơ chế nguyên liệu', 'Cắt bỏ chân nấm đông cô tươi, rửa qua nước muối loãng rồi để ráo; nhặt rửa sạch và thái nhỏ hành lá.'),
            (v_recipe_id, 2, 'Ướp thịt ba chỉ', 'Rửa sạch thịt ba chỉ, thái miếng vừa ăn rồi ướp với 1 muỗng cà phê hạt nêm khoảng 10 phút cho thấm.'),
            (v_recipe_id, 3, 'Thắng đường và kho thịt', 'Đun nóng chút dầu ăn, cho 1 muỗng canh đường vào khuấy đều trên lửa nhỏ đến khi lên màu vàng nâu thì cho thịt vào đảo săn; thêm nước mắm và nước dừa tươi kho lửa nhỏ cho thịt mềm.'),
            (v_recipe_id, 4, 'Kho cùng nấm đông cô', 'Cho nấm đông cô vào đảo đều, kho thêm khoảng 2 phút, nêm nếm lại vừa miệng rồi rắc hành lá và tiêu, tắt bếp dùng nóng với cơm trắng.');
    end if;
end $$;

-- [22] Thịt ba chỉ nướng (mon_man, is_soup=false)
do $$
declare
    v_recipe_id uuid;
begin
    if not exists (select 1 from public.recipes where source_url = 'https://vi.wikibooks.org/wiki/N%E1%BA%A5u_%C4%83n:Th%E1%BB%8Bt_ba_ch%E1%BB%89_n%C6%B0%E1%BB%9Bng') then
        insert into public.recipes (
            owner_id, title, description, image_url,
            prep_minutes, cook_minutes, servings, difficulty,
            meal_types, dish_type, is_soup, cost_level,
            tips, time_is_estimate, source_type, status,
            source_url, source_author, source_license, source_changes,
            image_source_url, image_author, image_license
        )
        values (
            NULL, 'Thịt ba chỉ nướng', 'Thịt ba chỉ ướp sả, hành tím, nước mắm và nước màu rồi nướng vàng thơm trong lò, ăn kèm cơm hoặc bún.', 'https://thumb.wikimedia.org/wikipedia/commons/thumb/7/7a/Thit_ba_chi_nuong.jpg/1280px-Thit_ba_chi_nuong.jpg',
            40, 20, NULL, 'de',
            array['trua', 'toi']::text[], 'mon_man', false, 'vua',
            'Ướp thịt hơi nhạt một chút nếu dự định ăn kèm bún và chấm nước mắm chua ngọt.', true, 'wiki', 'published',
            'https://vi.wikibooks.org/wiki/N%E1%BA%A5u_%C4%83n:Th%E1%BB%8Bt_ba_ch%E1%BB%89_n%C6%B0%E1%BB%9Bng', 'ThiênĐế98, AmieKim, Iosraia, Đức Anh cùng 1 cộng tác viên ẩn danh (Wikibooks tiếng Việt)', 'CC BY-SA 4.0', 'Chỉnh chính tả và trình bày lại các bước ướp, nướng lò rõ ràng cho Yumie.',
            'https://commons.wikimedia.org/wiki/File:Thit_ba_chi_nuong.jpg', 'Nguyen Thi Quynh Tram', 'CC BY 3.0'
        )
        returning id into v_recipe_id;

        insert into public.recipe_ingredients (recipe_id, ingredient_id, quantity_text, note, is_optional, position)
        values
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Thịt ba chỉ')) limit 1), '200 g', 'thái miếng vừa ăn', false, 1),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Sả')) limit 1), 'Vừa đủ', 'bào mỏng hoặc băm', false, 2),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Hành tím')) limit 1), 'Vừa đủ', 'băm nhỏ', false, 3),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Nước mắm')) limit 1), '1 muỗng canh', NULL, false, 4),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Nước màu')) limit 1), '1 ít', NULL, false, 5),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Hạt nêm')) limit 1), 'Vừa đủ', NULL, false, 6),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Tiêu')) limit 1), 'Vừa đủ', NULL, false, 7),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Dầu ăn')) limit 1), '1 ít', 'phết khay nướng', false, 8);

        insert into public.recipe_steps (recipe_id, step_number, title, instruction)
        values
            (v_recipe_id, 1, 'Ướp thịt ba chỉ', 'Thái thịt ba chỉ thành miếng vừa ăn, trộn đều cùng sả bào, hành tím băm, nước mắm, ít nước màu, hạt nêm và tiêu rồi ướp khoảng 30 phút cho ngấm.'),
            (v_recipe_id, 2, 'Chuẩn bị lò và khay', 'Làm nóng lò nướng ở 180 °C; trải giấy bạc lên khay nướng và phết một lớp dầu ăn mỏng rồi dàn đều thịt lên trên.'),
            (v_recipe_id, 3, 'Nướng chín vàng', 'Nướng thịt trong 15 phút rồi lật mặt thịt và nướng thêm khoảng 5 phút cho đến khi hai mặt chín vàng đều; dùng kèm bún, rau sống và nước mắm chua ngọt.');
    end if;
end $$;

-- [23] Thịt ba chỉ xào mắm ruốc (mon_man, is_soup=false)
do $$
declare
    v_recipe_id uuid;
begin
    if not exists (select 1 from public.recipes where source_url = 'https://vi.wikibooks.org/wiki/N%E1%BA%A5u_%C4%83n:Th%E1%BB%8Bt_ba_ch%E1%BB%89_x%C3%A0o_m%E1%BA%AFm_ru%E1%BB%91c') then
        insert into public.recipes (
            owner_id, title, description, image_url,
            prep_minutes, cook_minutes, servings, difficulty,
            meal_types, dish_type, is_soup, cost_level,
            tips, time_is_estimate, source_type, status,
            source_url, source_author, source_license, source_changes,
            image_source_url, image_author, image_license
        )
        values (
            NULL, 'Thịt ba chỉ xào mắm ruốc', 'Món mặn đậm đà hương vị miền Trung và miền Nam với thịt ba chỉ xào săn cùng sả băm và mắm ruốc thơm nồng.', NULL,
            25, 10, NULL, 'de',
            array['trua', 'toi']::text[], 'mon_man', false, 'vua',
            'Nếu dùng mắm ruốc thô còn cặn, hòa mắm vào chén nước để lắng rồi gạn lấy phần nước trong trước khi xào.', true, 'wiki', 'published',
            'https://vi.wikibooks.org/wiki/N%E1%BA%A5u_%C4%83n:Th%E1%BB%8Bt_ba_ch%E1%BB%89_x%C3%A0o_m%E1%BA%AFm_ru%E1%BB%91c', 'ThiênĐế98, Iosraia, Camlan, PentelandMartin, Đức Anh (Wikibooks tiếng Việt)', 'CC BY-SA 4.0', 'Sắp xếp các bước chuẩn bị và xào thịt từ nguồn Wikibooks.',
            NULL, NULL, NULL
        )
        returning id into v_recipe_id;

        insert into public.recipe_ingredients (recipe_id, ingredient_id, quantity_text, note, is_optional, position)
        values
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Thịt ba chỉ')) limit 1), '300 g', 'thái miếng vừa ăn', false, 1),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Mắm ruốc')) limit 1), '2 muỗng canh', NULL, false, 2),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Sả')) limit 1), 'Vừa đủ', 'băm nhỏ', false, 3),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Hành tím')) limit 1), 'Vừa đủ', 'băm nhỏ', false, 4),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Tỏi')) limit 1), 'Vừa đủ', 'băm nhỏ', false, 5),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Đường')) limit 1), 'Vừa đủ', NULL, false, 6),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Hạt nêm')) limit 1), 'Vừa đủ', NULL, false, 7),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Muối')) limit 1), 'Vừa đủ', NULL, false, 8),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Tiêu')) limit 1), 'Vừa đủ', NULL, false, 9),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Dầu ăn')) limit 1), 'Vừa đủ', NULL, false, 10);

        insert into public.recipe_steps (recipe_id, step_number, title, instruction)
        values
            (v_recipe_id, 1, 'Sơ chế và ướp thịt', 'Rửa sạch thịt ba chỉ, thái miếng vừa ăn; băm nhỏ sả, hành tím và tỏi rồi lấy một phần ướp thịt cùng chút hạt nêm khoảng 15 phút.'),
            (v_recipe_id, 2, 'Xào thơm sả và thịt', 'Làm nóng dầu ăn trong chảo, cho 1 muỗng canh sả băm vào phi thơm rồi trút thịt ba chỉ vào đảo đều đến khi thịt chín săn và đổi màu.'),
            (v_recipe_id, 3, 'Kho mắm ruốc', 'Cho mắm ruốc vào đảo đều với thịt (lọc bỏ cặn nếu cần), nêm đường và tiêu cho cân bằng vị mặn ngọt rồi dọn ăn kèm dưa leo thái lát.');
    end if;
end $$;

-- [24] Sườn xào chua ngọt (mon_man, is_soup=false)
do $$
declare
    v_recipe_id uuid;
begin
    if not exists (select 1 from public.recipes where source_url = 'https://vi.wikibooks.org/wiki/N%E1%BA%A5u_%C4%83n:S%C6%B0%E1%BB%9Dn_x%C3%A0o_chua_ng%E1%BB%8Dt') then
        insert into public.recipes (
            owner_id, title, description, image_url,
            prep_minutes, cook_minutes, servings, difficulty,
            meal_types, dish_type, is_soup, cost_level,
            tips, time_is_estimate, source_type, status,
            source_url, source_author, source_license, source_changes,
            image_source_url, image_author, image_license
        )
        values (
            NULL, 'Sườn xào chua ngọt', 'Sườn non rim mềm rồi tẩm bột chiên giòn và áo đều trong lớp sốt chua ngọt từ tương cà, giấm và ớt chuông, dứa tươi.', 'https://upload.wikimedia.org/wikipedia/commons/7/78/Suon_xao_chua_ngot.png',
            15, 35, NULL, 'trung_binh',
            array['trua', 'toi']::text[], 'mon_man', false, 'vua',
            'Xào rau củ với nước sốt nhanh tay trên lửa lớn để ớt chuông và hành tây giữ độ giòn, không bị mềm nhũn.', true, 'wiki', 'published',
            'https://vi.wikibooks.org/wiki/N%E1%BA%A5u_%C4%83n:S%C6%B0%E1%BB%9Dn_x%C3%A0o_chua_ng%E1%BB%8Dt', 'Tuyenduong97, AmieKim, Iosraia, Martin Urbanec, Levandinh1989, Đức Anh cùng 2 cộng tác viên ẩn danh (Wikibooks tiếng Việt)', 'CC BY-SA 4.0', 'Biên tập lại các bước luộc, rim, chiên sườn và làm sốt chua ngọt rõ ràng.',
            'https://commons.wikimedia.org/wiki/File:Suon_xao_chua_ngot.png', 'Nguyen Thi Quynh Tram', 'CC BY 3.0'
        )
        returning id into v_recipe_id;

        insert into public.recipe_ingredients (recipe_id, ingredient_id, quantity_text, note, is_optional, position)
        values
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Sườn heo')) limit 1), '500 g', 'sườn non chặt miếng nhỏ', false, 1),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Ớt chuông')) limit 1), '1 quả', '1/2 quả vàng và 1/2 quả đỏ thái vuông', false, 2),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Hành tây')) limit 1), '1 củ', 'thái miếng vuông', false, 3),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Dứa')) limit 1), '1 hộp nhỏ', 'thái miếng', false, 4),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Tỏi')) limit 1), '1–2 tép', 'băm nhỏ', false, 5),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Bột mì')) limit 1), '3 muỗng canh', NULL, false, 6),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Bột năng')) limit 1), '1 muỗng canh', NULL, false, 7),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Tương cà')) limit 1), '2 muỗng canh', NULL, false, 8),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Tương đen')) limit 1), '3 muỗng canh', NULL, false, 9),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Giấm')) limit 1), 'Vừa đủ', NULL, false, 10),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Nước mắm')) limit 1), '2 muỗng canh', NULL, false, 11),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Đường')) limit 1), 'Vừa đủ', NULL, false, 12),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Hạt nêm')) limit 1), 'Vừa đủ', NULL, false, 13),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Muối')) limit 1), 'Vừa đủ', NULL, false, 14),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Tiêu')) limit 1), 'Vừa đủ', NULL, false, 15),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Dầu ăn')) limit 1), 'Vừa đủ', NULL, false, 16);

        insert into public.recipe_steps (recipe_id, step_number, title, instruction)
        values
            (v_recipe_id, 1, 'Chần và rim mềm sườn', 'Luộc sơ sườn non 5 phút với chút muối và hạt nêm rồi vớt ra; phi thơm tỏi, cho sườn vào nêm nước mắm, đường, hạt nêm, tiêu cùng chút nước luộc sườn và rim lửa nhỏ khoảng 20 phút cho sườn thấm mềm.'),
            (v_recipe_id, 2, 'Pha bột và chiên sườn', 'Đánh tan 3 muỗng canh bột mì, 1 muỗng canh bột năng với chút muối, tiêu và 1 chén nước; nhúng sườn đã rim vào hỗn hợp bột rồi chiên ngập dầu đến khi vàng giòn hai mặt, vớt ra giấy thấm dầu.'),
            (v_recipe_id, 3, 'Xào sốt chua ngọt', 'Đun nóng ít dầu, cho hành tây, dứa và ớt chuông vào đảo nhanh lửa lớn cùng 2 muỗng sốt cà chua, 3 muỗng tương đen, giấm và 1/2 chén nước luộc sườn, nêm vừa ăn rồi rưới đều lên sườn chiên.');
    end if;
end $$;

-- [25] Cá kho tộ (mon_man, is_soup=false)
do $$
declare
    v_recipe_id uuid;
begin
    if not exists (select 1 from public.recipes where source_url = 'https://vi.wikibooks.org/wiki/N%E1%BA%A5u_%C4%83n:C%C3%A1_kho_t%E1%BB%99') then
        insert into public.recipes (
            owner_id, title, description, image_url,
            prep_minutes, cook_minutes, servings, difficulty,
            meal_types, dish_type, is_soup, cost_level,
            tips, time_is_estimate, source_type, status,
            source_url, source_author, source_license, source_changes,
            image_source_url, image_author, image_license
        )
        values (
            NULL, 'Cá kho tộ', 'Cá lóc kho đậm đà trong nồi đất với nước màu đường thắng vàng nâu, nước mắm, tiêu và hành ớt thơm cay.', 'https://thumb.wikimedia.org/wikipedia/commons/thumb/b/b4/C%C3%A1_kho_t%E1%BB%99.JPG/1280px-C%C3%A1_kho_t%E1%BB%99.JPG',
            135, 25, NULL, 'trung_binh',
            array['trua', 'toi']::text[], 'mon_man', false, 'vua',
            'Làm sạch máu bầm dọc xương sống cá để khử tanh; có thể dùng cá trê, cá bông lau hoặc thêm thịt ba chỉ và tép mỡ tùy thích.', true, 'wiki', 'published',
            'https://vi.wikibooks.org/wiki/N%E1%BA%A5u_%C4%83n:C%C3%A1_kho_t%E1%BB%99', 'Iosraia (Wikibooks tiếng Việt)', 'CC BY-SA 4.0', 'Tổng hợp các bước sơ chế, thắng nước màu và kho cá từ nội dung nguồn Wikibooks.',
            'https://commons.wikimedia.org/wiki/File:C%C3%A1_kho_t%E1%BB%99.JPG', 'Binh Giang', 'Public domain'
        )
        returning id into v_recipe_id;

        insert into public.recipe_ingredients (recipe_id, ingredient_id, quantity_text, note, is_optional, position)
        values
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Cá lóc')) limit 1), '1 con (~700 g)', 'làm sạch, cắt khúc', false, 1),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Nước mắm')) limit 1), 'Vừa đủ', NULL, false, 2),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Đường')) limit 1), 'Vừa đủ', 'một phần thắng màu, một phần ướp cá', false, 3),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Bột ngọt')) limit 1), 'Vừa đủ', NULL, false, 4),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Tiêu')) limit 1), 'Vừa đủ', NULL, false, 5),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Dầu ăn')) limit 1), 'Vừa đủ', NULL, false, 6),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Hành lá')) limit 1), 'Vừa đủ', 'lá cắt ngắn, đầu hành tước mỏng', false, 7),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Ớt')) limit 1), 'Vừa đủ', 'cắt lát mỏng', false, 8);

        insert into public.recipe_steps (recipe_id, step_number, title, instruction)
        values
            (v_recipe_id, 1, 'Sơ chế và ướp cá', 'Làm sạch cá lóc, lấy hết máu bầm ở xương sống, cắt khúc vừa ăn rồi ướp với nước mắm, đường, bột ngọt, tiêu và chút dầu ăn.'),
            (v_recipe_id, 2, 'Thắng nước màu', 'Cho ít đường vào nồi đun chảy đến khi chuyển màu nâu cánh gián thì thêm chút nước sôi để tạo nước màu.'),
            (v_recipe_id, 3, 'Kho cá', 'Xếp cá và nước ướp vào nồi nước màu, đun lửa lớn cho sôi và trở đều hai mặt rồi hạ nhỏ lửa kho liu riu đến khi nước cạn sánh; thêm chút dầu ăn, rắc hành lá và ớt lát rồi dùng nóng.');
    end if;
end $$;

-- [26] Cá nục kho cà chua (mon_man, is_soup=false)
do $$
declare
    v_recipe_id uuid;
begin
    if not exists (select 1 from public.recipes where source_url = 'https://vi.wikibooks.org/wiki/N%E1%BA%A5u_%C4%83n:C%C3%A1_n%E1%BB%A5c_kho_c%C3%A0_chua') then
        insert into public.recipes (
            owner_id, title, description, image_url,
            prep_minutes, cook_minutes, servings, difficulty,
            meal_types, dish_type, is_soup, cost_level,
            tips, time_is_estimate, source_type, status,
            source_url, source_author, source_license, source_changes,
            image_source_url, image_author, image_license
        )
        values (
            NULL, 'Cá nục kho cà chua', 'Cá nục nhỏ kho mềm xương quyện trong nước sốt cà chua đậm đà vị hành tỏi phi và nước mắm.', NULL,
            25, 20, NULL, 'trung_binh',
            array['trua', 'toi']::text[], 'mon_man', false, 'thap',
            'Xào chín nhừ cà chua trước khi cho cá vào kho giúp cá thấm sốt chua ngọt đều mà không bị nát.', true, 'wiki', 'published',
            'https://vi.wikibooks.org/wiki/N%E1%BA%A5u_%C4%83n:C%C3%A1_n%E1%BB%A5c_kho_c%C3%A0_chua', 'NewUniverse (Wikibooks tiếng Việt)', 'CC BY-SA 4.0', 'Biên tập lại từng bước ướp cá, xào sốt cà và kho liu riu theo nguồn Wikibooks.',
            NULL, NULL, NULL
        )
        returning id into v_recipe_id;

        insert into public.recipe_ingredients (recipe_id, ingredient_id, quantity_text, note, is_optional, position)
        values
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Cá nục')) limit 1), '1 kg', 'cá nục loại nhỏ', false, 1),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Cà chua')) limit 1), '500 g', 'băm nhỏ', false, 2),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Hành tím')) limit 1), 'Vừa đủ', 'băm nhỏ', false, 3),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Tỏi')) limit 1), 'Vừa đủ', 'băm nhỏ', false, 4),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Ớt')) limit 1), 'Vừa đủ', 'băm nhỏ', false, 5),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Hành lá')) limit 1), 'Vừa đủ', 'cắt nhỏ', false, 6),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Nước mắm')) limit 1), '2 muỗng cà phê', NULL, false, 7),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Nước màu')) limit 1), '2 muỗng cà phê', NULL, false, 8),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Đường')) limit 1), '2 muỗng cà phê', NULL, false, 9),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Hạt nêm')) limit 1), '1 muỗng cà phê', NULL, false, 10),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Bột ngọt')) limit 1), '1/2 muỗng cà phê', NULL, false, 11),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Tiêu')) limit 1), 'Vừa đủ', NULL, false, 12),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Muối')) limit 1), 'Vừa đủ', 'rửa cá', false, 13),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Dầu ăn')) limit 1), 'Vừa đủ', NULL, false, 14);

        insert into public.recipe_steps (recipe_id, step_number, title, instruction)
        values
            (v_recipe_id, 1, 'Làm sạch và ướp cá nục', 'Sơ chế cá nục, rửa với nước muối cho sạch rồi để ráo; ướp cá 20 phút với nước màu, đường, hạt nêm, nước mắm, bột ngọt và một phần hành, tỏi, ớt băm.'),
            (v_recipe_id, 2, 'Nấu sốt cà chua', 'Phi thơm phần hành tỏi băm còn lại với dầu ăn trong chảo, cho cà chua băm vào đảo đều đến khi chín mềm thành sốt.'),
            (v_recipe_id, 3, 'Kho cá', 'Xếp cá nục đã ướp vào chảo cà chua, thêm ít nước lọc và kho lửa riu riu đến khi nước kho sền sệt; nêm lại gia vị, rắc hành lá và tiêu rồi dùng nóng với cơm.');
    end if;
end $$;

-- [27] Chả cá Lã Vọng (mon_man, is_soup=false)
do $$
declare
    v_recipe_id uuid;
begin
    if not exists (select 1 from public.recipes where source_url = 'https://vi.wikibooks.org/wiki/N%E1%BA%A5u_%C4%83n:Ch%E1%BA%A3_c%C3%A1_L%C3%A3_V%E1%BB%8Dng') then
        insert into public.recipes (
            owner_id, title, description, image_url,
            prep_minutes, cook_minutes, servings, difficulty,
            meal_types, dish_type, is_soup, cost_level,
            tips, time_is_estimate, source_type, status,
            source_url, source_author, source_license, source_changes,
            image_source_url, image_author, image_license
        )
        values (
            NULL, 'Chả cá Lã Vọng', 'Đặc sản Hà Nội trứ danh với cá lăng ướp riềng mẻ nghệ nướng xém rồi đảo nóng cùng thì là và hành củ trên chảo mỡ.', 'https://thumb.wikimedia.org/wikipedia/commons/thumb/2/2f/Ch%E1%BA%A3_c%C3%A1_L%C3%A3_V%E1%BB%8Dng.jpg/1280px-Ch%E1%BA%A3_c%C3%A1_L%C3%A3_V%E1%BB%8Dng.jpg',
            45, 20, 4, 'trung_binh',
            array['trua', 'toi']::text[], 'mon_man', false, 'cao',
            'Không rán cá quá lâu khiến thịt cá bị cứng; có thể hấp cách thủy mắm tôm với chút rượu trắng 5 phút trước khi đánh cùng chanh đường để khử mùi tanh.', true, 'wiki', 'published',
            'https://vi.wikibooks.org/wiki/N%E1%BA%A5u_%C4%83n:Ch%E1%BA%A3_c%C3%A1_L%C3%A3_V%E1%BB%8Dng', 'Nguyennghiempham (Wikibooks tiếng Việt)', 'CC BY-SA 4.0', 'Loại bỏ văn phong hội thoại, chuẩn hóa từng bước ướp, nướng và rán cá cùng phần ăn kèm.',
            'https://commons.wikimedia.org/wiki/File:Ch%E1%BA%A3_c%C3%A1_L%C3%A3_V%E1%BB%8Dng.jpg', 'Lionel Ng from Singapore', 'CC BY-SA 2.0'
        )
        returning id into v_recipe_id;

        insert into public.recipe_ingredients (recipe_id, ingredient_id, quantity_text, note, is_optional, position)
        values
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Cá lăng')) limit 1), '1 kg', 'hoặc cá quả, cá tầm, giữ lại mỡ cá', false, 1),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Thì là')) limit 1), '1 mớ', 'để nguyên hoặc cắt khúc', false, 2),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Hành tím')) limit 1), '10 củ', 'chẻ mỏng', false, 3),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Riềng')) limit 1), '40 g', 'giã nhỏ', false, 4),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Mẻ')) limit 1), '4 muỗng', 'lọc lấy nước mịn', false, 5),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Mắm tôm')) limit 1), '1 muỗng', 'dùng ướp cá và pha chấm kèm', false, 6),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Đường')) limit 1), '2 muỗng', NULL, false, 7),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Bột nghệ')) limit 1), '1/4 muỗng', NULL, false, 8),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Bún tươi')) limit 1), 'Vừa đủ', 'bún rối hoặc bún lá ăn kèm', true, 9),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Đậu phộng')) limit 1), 'Vừa đủ', 'rang chín, ăn kèm', true, 10),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Chanh')) limit 1), 'Vừa đủ', 'pha mắm tôm', true, 11);

        insert into public.recipe_steps (recipe_id, step_number, title, instruction)
        values
            (v_recipe_id, 1, 'Sơ chế và lọc mẻ', 'Lọc mẻ qua rây lấy phần nước mịn; làm sạch cá, thấm khô rồi cắt miếng vừa ăn và giữ lại phần mỡ cá.'),
            (v_recipe_id, 2, 'Ướp cá', 'Trộn cá với nước mẻ, riềng giã nhỏ, mắm tôm, đường và bột nghệ, ướp khoảng 30–60 phút cho thấm đều.'),
            (v_recipe_id, 3, 'Nướng cá và sơ chế rau', 'Chẻ mỏng hành củ, cắt khúc thì là; nướng cá trên than hồng cho cháy xém nhẹ hai mặt, phết thêm chút dầu nếu cá khô.'),
            (v_recipe_id, 4, 'Đảo nóng trên chảo', 'Rán tan phần mỡ cá trong chảo, trút cá đã nướng vào cùng thì là và hành củ đảo nhanh tay cho rau vừa chín tái; dọn ăn nóng kèm bún tươi, đậu phộng rang và mắm tôm pha chanh đường.');
    end if;
end $$;

-- [28] Chả lá lốt (mon_man, is_soup=false)
do $$
declare
    v_recipe_id uuid;
begin
    if not exists (select 1 from public.recipes where source_url = 'https://vi.wikibooks.org/wiki/N%E1%BA%A5u_%C4%83n:Ch%E1%BA%A3_l%C3%A1_l%E1%BB%91t') then
        insert into public.recipes (
            owner_id, title, description, image_url,
            prep_minutes, cook_minutes, servings, difficulty,
            meal_types, dish_type, is_soup, cost_level,
            tips, time_is_estimate, source_type, status,
            source_url, source_author, source_license, source_changes,
            image_source_url, image_author, image_license
        )
        values (
            NULL, 'Chả lá lốt', 'Món chả gia đình thơm nức mùi lá lốt rán giòn bọc nhân thịt heo băm trộn nấm mèo và nấm hương.', 'https://thumb.wikimedia.org/wikipedia/commons/thumb/5/53/Nh%C3%A0_m%E1%BB%87_d%E1%BB%8Bp_L%E1%BB%85_2_th%C3%A1ng_9_n2023_%28m%C3%B3n_ch%E1%BA%A3_cu%E1%BB%91n_l%C3%A1_l%E1%BB%91t%29_%281%29.jpg/1280px-Nh%C3%A0_m%E1%BB%87_d%E1%BB%8Bp_L%E1%BB%85_2_th%C3%A1ng_9_n2023_%28m%C3%B3n_ch%E1%BA%A3_cu%E1%BB%91n_l%C3%A1_l%E1%BB%91t%29_%281%29.jpg',
            12, 8, 4, 'de',
            array['trua', 'toi']::text[], 'mon_man', false, 'vua',
            'Chọn lá lốt bánh tẻ vừa bản để dễ gói, không bị rách và giữ được độ thơm khi chiên.', true, 'wiki', 'published',
            'https://vi.wikibooks.org/wiki/N%E1%BA%A5u_%C4%83n:Ch%E1%BA%A3_l%C3%A1_l%E1%BB%91t', 'Đức Anh (Wikibooks tiếng Việt)', 'CC BY-SA 4.0', 'Biên tập lại các bước làm nhân, cuốn lá lốt và rán vàng.',
            'https://commons.wikimedia.org/wiki/File:Nh%C3%A0_m%E1%BB%87_d%E1%BB%8Bp_L%E1%BB%85_2_th%C3%A1ng_9_n2023_(m%C3%B3n_ch%E1%BA%A3_cu%E1%BB%91n_l%C3%A1_l%E1%BB%91t)_(1).jpg', 'Phương Huy', 'CC BY-SA 4.0'
        )
        returning id into v_recipe_id;

        insert into public.recipe_ingredients (recipe_id, ingredient_id, quantity_text, note, is_optional, position)
        values
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Thịt nạc heo')) limit 1), '300 g', 'băm nhuyễn', false, 1),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Lá lốt')) limit 1), 'Vừa đủ', 'rửa sạch, một ít lá non thái nhỏ', false, 2),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Nấm mèo')) limit 1), 'Vừa đủ', 'ngâm nở, thái nhỏ', false, 3),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Nấm đông cô')) limit 1), 'Vừa đủ', 'nấm hương ngâm nở, thái nhỏ', false, 4),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Hành tím')) limit 1), 'Vừa đủ', 'băm nhỏ', false, 5),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Hành lá')) limit 1), 'Vừa đủ', 'thái nhỏ', false, 6),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Hạt nêm')) limit 1), '1/2 muỗng', NULL, false, 7),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Tiêu')) limit 1), '1/2 muỗng', NULL, false, 8),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Dầu ăn')) limit 1), 'Vừa đủ', NULL, false, 9);

        insert into public.recipe_steps (recipe_id, step_number, title, instruction)
        values
            (v_recipe_id, 1, 'Trộn nhân chả', 'Rửa thịt với chút muối rồi băm nhuyễn; ngâm nở nấm mèo và nấm đông cô, cắt bỏ chân và thái nhỏ; trộn thịt với nấm, hành khô, hành lá, lá lốt non thái nhỏ cùng hạt nêm và tiêu.'),
            (v_recipe_id, 2, 'Cuốn chả lá lốt', 'Trải lá lốt đã rửa sạch và để ráo lên mặt phẳng, đặt lượng nhân vừa đủ vào giữa rồi cuộn chặt tay như cuốn nem cho đến hết.'),
            (v_recipe_id, 3, 'Rán chả và thưởng thức', 'Làm nóng dầu ăn trong chảo, xếp từng cuốn chả vào rán lửa vừa đến khi lá lốt xém giòn và thịt chín thơm; vớt ra đĩa dùng nóng với cơm hoặc bún.');
    end if;
end $$;

-- [29] Bò lúc lắc (mon_man, is_soup=false)
do $$
declare
    v_recipe_id uuid;
begin
    if not exists (select 1 from public.recipes where source_url = 'https://vi.wikibooks.org/wiki/N%E1%BA%A5u_%C4%83n:B%C3%B2_l%C3%BAc_l%E1%BA%AFc') then
        insert into public.recipes (
            owner_id, title, description, image_url,
            prep_minutes, cook_minutes, servings, difficulty,
            meal_types, dish_type, is_soup, cost_level,
            tips, time_is_estimate, source_type, status,
            source_url, source_author, source_license, source_changes,
            image_source_url, image_author, image_license
        )
        values (
            NULL, 'Bò lúc lắc', 'Thịt bò thăn thái khối vuông áp chảo chín tới phủ sốt đậm đà, dọn kèm khoai tây chiên vàng, cà chua, dưa leo và xà lách.', 'https://thumb.wikimedia.org/wikipedia/commons/thumb/d/de/Bo_Luc_Lac-_the_shaking_beef.jpg/1280px-Bo_Luc_Lac-_the_shaking_beef.jpg',
            15, 15, 5, 'trung_binh',
            array['trua', 'toi']::text[], 'mon_man', false, 'cao',
            'Chao thịt bò nhanh trên dầu nóng già đạt khoảng 80–90% rồi mới xóc cùng sốt sánh giúp miếng bò mềm mọng nước.', true, 'wiki', 'published',
            'https://vi.wikibooks.org/wiki/N%E1%BA%A5u_%C4%83n:B%C3%B2_l%C3%BAc_l%E1%BA%AFc', 'ThiênĐế98, AmieKim, Iosraia, NewUniverse (Wikibooks tiếng Việt)', 'CC BY-SA 4.0', 'Hoàn thiện trình tự chiên khoai, chao bò và làm sốt xóc bò theo nguồn Wikibooks.',
            'https://commons.wikimedia.org/wiki/File:Bo_Luc_Lac-_the_shaking_beef.jpg', 'Nick Nguyen', 'CC BY-SA 2.0'
        )
        returning id into v_recipe_id;

        insert into public.recipe_ingredients (recipe_id, ingredient_id, quantity_text, note, is_optional, position)
        values
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Thịt bò thăn')) limit 1), '500 g', 'thái khối vuông 1,5 cm', false, 1),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Khoai tây')) limit 1), '500 g', 'thái con chì', false, 2),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Cà chua')) limit 1), '300 g', 'cùng dưa leo thái lát', false, 3),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Dưa leo')) limit 1), 'Vừa đủ', NULL, false, 4),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Xà lách')) limit 1), '100 g', NULL, false, 5),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Hành tím')) limit 1), '15 g', NULL, false, 6),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Tỏi')) limit 1), '15 g', NULL, false, 7),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Nước tương')) limit 1), 'Vừa đủ', NULL, false, 8),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Bột năng')) limit 1), '1 ít', 'hoặc bột đao tạo độ sánh', false, 9),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Giấm')) limit 1), '1 ít', 'trộn dầu giấm rau', false, 10),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Muối')) limit 1), 'Vừa đủ', NULL, false, 11),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Tiêu')) limit 1), 'Vừa đủ', NULL, false, 12),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Bột ngọt')) limit 1), 'Vừa đủ', NULL, false, 13),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Đường')) limit 1), '1 ít', NULL, false, 14),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Dầu ăn')) limit 1), 'Vừa đủ', NULL, false, 15);

        insert into public.recipe_steps (recipe_id, step_number, title, instruction)
        values
            (v_recipe_id, 1, 'Ướp bò và chuẩn bị đồ ăn kèm', 'Thái thịt bò thăn thành khối vuông cỡ 1,5 cm, ướp muối, tiêu, bột ngọt và chút dầu ăn; thái khoai tây con chì chiên chín vàng rồi bày ra đĩa cùng xà lách, cà chua và dưa leo trộn dầu giấm.'),
            (v_recipe_id, 2, 'Chao thịt bò', 'Đun dầu nóng già trong chảo rồi cho thịt bò vào đảo nhanh tay cho chín khoảng 80–90%, trút ra để riêng.'),
            (v_recipe_id, 3, 'Nấu sốt và xóc bò', 'Phi thơm hành tỏi khô với chút dầu, thêm nửa chén nước dùng, nước tương, muối, tiêu, bột ngọt và ít bột năng pha loãng đến khi sánh nhẹ rồi cho thịt bò vào xóc đều; bày ra đĩa dùng nóng.');
    end if;
end $$;

-- [30] Bò nhúng giấm (mon_man, is_soup=false)
do $$
declare
    v_recipe_id uuid;
begin
    if not exists (select 1 from public.recipes where source_url = 'https://vi.wikibooks.org/wiki/N%E1%BA%A5u_%C4%83n:B%C3%B2_nh%C3%BAng_gi%E1%BA%A5m') then
        insert into public.recipes (
            owner_id, title, description, image_url,
            prep_minutes, cook_minutes, servings, difficulty,
            meal_types, dish_type, is_soup, cost_level,
            tips, time_is_estimate, source_type, status,
            source_url, source_author, source_license, source_changes,
            image_source_url, image_author, image_license
        )
        values (
            NULL, 'Bò nhúng giấm', 'Thịt bò thăn thái mỏng nhúng trong nước dừa tươi pha giấm thanh ngọt, cuốn bánh tráng cùng rau sống, khế, dưa leo và chấm mắm nêm.', NULL,
            NULL, NULL, NULL, 'de',
            array['trua', 'toi']::text[], 'mon_man', false, 'cao',
            'Ngâm sả thái thật mỏng với chút giấm, đường và tỏi 1–2 giờ trước khi ăn giúp tăng hương vị khi cuốn bánh tráng.', false, 'wiki', 'published',
            'https://vi.wikibooks.org/wiki/N%E1%BA%A5u_%C4%83n:B%C3%B2_nh%C3%BAng_gi%E1%BA%A5m', 'Đức Anh cùng 1 cộng tác viên ẩn danh (Wikibooks tiếng Việt)', 'CC BY-SA 4.0', 'Chuẩn hóa định lượng và tên nguyên liệu tiếng Việt từ nguồn Wikibooks.',
            NULL, NULL, NULL
        )
        returning id into v_recipe_id;

        insert into public.recipe_ingredients (recipe_id, ingredient_id, quantity_text, note, is_optional, position)
        values
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Thịt bò thăn')) limit 1), '1 lb (~450 g)', 'thái lát mỏng', false, 1),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Nước dừa tươi')) limit 1), '1 lon', NULL, false, 2),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Giấm')) limit 1), 'Vừa đủ', NULL, false, 3),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Đường')) limit 1), 'Vừa đủ', NULL, false, 4),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Sả')) limit 1), 'Vừa đủ', 'thái thật mỏng', false, 5),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Dứa')) limit 1), 'Vừa đủ', 'xay hoặc băm nhuyễn pha mắm nêm', false, 6),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Mắm nêm')) limit 1), '1 chai', NULL, false, 7),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Chanh')) limit 1), '1 muỗng cà phê', 'nước cốt chanh', false, 8),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Tỏi')) limit 1), 'Vừa đủ', NULL, false, 9),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Ớt')) limit 1), 'Vừa đủ', NULL, false, 10),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Bánh tráng')) limit 1), 'Vừa đủ', 'cuốn ăn kèm', false, 11),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Xà lách')) limit 1), 'Vừa đủ', 'rau sống ăn kèm', false, 12),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Dưa leo')) limit 1), 'Vừa đủ', NULL, false, 13),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Giá đỗ')) limit 1), 'Vừa đủ', NULL, true, 14),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Hẹ')) limit 1), 'Vừa đủ', NULL, true, 15);

        insert into public.recipe_steps (recipe_id, step_number, title, instruction)
        values
            (v_recipe_id, 1, 'Ngâm sả chua ngọt', 'Thái thật mỏng sả rồi ngâm với 2 muỗng cà phê giấm, 1/4 muỗng cà phê đường và chút tỏi trong 1–2 giờ cho thấm.'),
            (v_recipe_id, 2, 'Pha mắm nêm', 'Cho mắm nêm, dứa xay và 1 muỗng cà phê nước cốt chanh vào nồi nấu sôi rồi thêm đường từ từ cho đến khi hợp khẩu vị.'),
            (v_recipe_id, 3, 'Chuẩn bị nước nhúng và rau cuốn', 'Rửa sạch xà lách, rau thơm, dưa leo, giá đỗ và hẹ bày ra đĩa cùng bánh tráng và thịt bò thái mỏng.'),
            (v_recipe_id, 4, 'Nhúng bò và thưởng thức', 'Đun sôi nước dừa tươi với 1 muỗng cà phê giấm và 1/2 muỗng cà phê đường làm nước nhúng; nhúng bò chín tái tới đâu cuốn bánh tráng rau sống chấm mắm nêm tới đó.');
    end if;
end $$;

commit;

-- ----------------------------------------------------------------------------
-- BATCH 4: Công thức 31–40 (10 món)
-- ----------------------------------------------------------------------------
begin;

-- [31] Cánh gà chiên nước mắm (mon_man, is_soup=false)
do $$
declare
    v_recipe_id uuid;
begin
    if not exists (select 1 from public.recipes where source_url = 'https://vi.wikibooks.org/wiki/N%E1%BA%A5u_%C4%83n:C%C3%A1nh_g%C3%A0_chi%C3%AAn_n%C6%B0%E1%BB%9Bc_m%E1%BA%AFm') then
        insert into public.recipes (
            owner_id, title, description, image_url,
            prep_minutes, cook_minutes, servings, difficulty,
            meal_types, dish_type, is_soup, cost_level,
            tips, time_is_estimate, source_type, status,
            source_url, source_author, source_license, source_changes,
            image_source_url, image_author, image_license
        )
        values (
            NULL, 'Cánh gà chiên nước mắm', 'Cánh gà chiên giòn rụm rồi áo đều lớp sốt nước mắm tỏi đường mặn ngọt thơm lừng, rất hợp ăn cùng cơm nóng.', 'https://thumb.wikimedia.org/wikipedia/commons/thumb/c/c7/C%C3%A1nh_g%C3%A0_chi%C3%AAn_n%C6%B0%E1%BB%9Bc_m%E1%BA%AFm%2C_th%C3%A1ng_8_n%C4%83m_2018_%281%29.JPG/1280px-C%C3%A1nh_g%C3%A0_chi%C3%AAn_n%C6%B0%E1%BB%9Bc_m%E1%BA%AFm%2C_th%C3%A1ng_8_n%C4%83m_2018_%281%29.JPG',
            20, 22, 4, 'de',
            array['trua', 'toi']::text[], 'mon_man', false, 'vua',
            'Chà nhẹ muối lên da cánh gà khi rửa để khử mùi hôi và để ráo trước khi chiên giúp lớp da giòn hơn.', true, 'wiki', 'published',
            'https://vi.wikibooks.org/wiki/N%E1%BA%A5u_%C4%83n:C%C3%A1nh_g%C3%A0_chi%C3%AAn_n%C6%B0%E1%BB%9Bc_m%E1%BA%AFm', 'Đức Anh (Wikibooks tiếng Việt)', 'CC BY-SA 4.0', 'Biên tập lại từng bước sơ chế, chiên gà và rim sốt nước mắm.',
            'https://commons.wikimedia.org/wiki/File:C%C3%A1nh_g%C3%A0_chi%C3%AAn_n%C6%B0%E1%BB%9Bc_m%E1%BA%AFm,_th%C3%A1ng_8_n%C4%83m_2018_(1).JPG', 'Phương Huy (thảo luận)', 'Public domain'
        )
        returning id into v_recipe_id;

        insert into public.recipe_ingredients (recipe_id, ingredient_id, quantity_text, note, is_optional, position)
        values
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Cánh gà')) limit 1), '4 cái', 'cắt khớp vừa ăn', false, 1),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Bột năng')) limit 1), '100 g', NULL, true, 2),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Tỏi')) limit 1), '2 muỗng', 'băm nhỏ', false, 3),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Hành tím')) limit 1), 'Vừa đủ', 'băm nhỏ', false, 4),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Nước mắm')) limit 1), '2 muỗng + 3 muỗng canh', NULL, false, 5),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Đường')) limit 1), '3 muỗng cà phê', NULL, false, 6),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Hạt nêm')) limit 1), 'Vừa đủ', NULL, false, 7),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Tiêu')) limit 1), '1/3 muỗng cà phê', NULL, false, 8),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Ngò rí')) limit 1), 'Vừa đủ', 'trang trí', true, 9),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Ớt')) limit 1), 'Vừa đủ', 'trang trí', true, 10),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Dầu ăn')) limit 1), 'Vừa đủ', NULL, false, 11);

        insert into public.recipe_steps (recipe_id, step_number, title, instruction)
        values
            (v_recipe_id, 1, 'Sơ chế và ướp cánh gà', 'Chà nhẹ muối lên da cánh gà rồi rửa sạch, cắt miếng vừa ăn; ướp gà khoảng 15 phút với hạt nêm, 1 muỗng cà phê đường và 2 muỗng cà phê nước mắm.'),
            (v_recipe_id, 2, 'Pha nước sốt mắm', 'Khuấy tan 3 muỗng canh nước mắm với 2 muỗng cà phê đường và 1/3 muỗng cà phê tiêu trong chén nhỏ.'),
            (v_recipe_id, 3, 'Chiên gà và phi tỏi', 'Chiên cánh gà ngập dầu khoảng 15–20 phút đến khi vàng giòn, vớt ra giấy thấm dầu; phi thơm tỏi băm rồi vớt riêng.'),
            (v_recipe_id, 4, 'Áo sốt nước mắm', 'Chừa ít dầu trong chảo phi thơm hành tím băm, cho cánh gà và tỏi phi vào đảo đều rồi rưới chén sốt nước mắm, rim lửa vừa 3–4 phút cho sốt sệt bám đều cánh gà, bày ra đĩa với ngò rí và ớt.');
    end if;
end $$;

-- [32] Gà luộc (mon_man, is_soup=false)
do $$
declare
    v_recipe_id uuid;
begin
    if not exists (select 1 from public.recipes where source_url = 'https://vi.wikibooks.org/wiki/N%E1%BA%A5u_%C4%83n:G%C3%A0_lu%E1%BB%99c') then
        insert into public.recipes (
            owner_id, title, description, image_url,
            prep_minutes, cook_minutes, servings, difficulty,
            meal_types, dish_type, is_soup, cost_level,
            tips, time_is_estimate, source_type, status,
            source_url, source_author, source_license, source_changes,
            image_source_url, image_author, image_license
        )
        values (
            NULL, 'Gà luộc', 'Gà ta luộc da vàng bóng, thịt mềm ngọt tự nhiên với gừng và hành lá thơm dịu.', 'https://thumb.wikimedia.org/wikipedia/commons/thumb/e/e2/Chicken_in_Hanoi.jpg/1280px-Chicken_in_Hanoi.jpg?utm_source=commons.wikimedia.org&utm_campaign=imageinfo&utm_content=thumbnail',
            15, 30, 4, 'de',
            array['trua', 'toi']::text[], 'mon_man', false, 'vua',
            'Sau khi tắt bếp nên đậy nắp ủ thêm 10 phút rồi nhúng ngay gà vào nước lạnh giúp da căng bóng và thịt không bị khô.', true, 'wiki', 'published',
            'https://vi.wikibooks.org/wiki/N%E1%BA%A5u_%C4%83n:G%C3%A0_lu%E1%BB%99c', 'Đức Anh (Wikibooks tiếng Việt)', 'CC BY-SA 4.0', 'Chỉnh sửa lại văn phong hướng dẫn súc tích theo các bước luộc gà từ nguồn Wikibooks.',
            'https://commons.wikimedia.org/wiki/File:Chicken_in_Hanoi.jpg', 'Rosa Cabecinhas, Alcino Cunha', 'CC BY-SA 2.0'
        )
        returning id into v_recipe_id;

        insert into public.recipe_ingredients (recipe_id, ingredient_id, quantity_text, note, is_optional, position)
        values
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Thịt gà')) limit 1), '1 con', 'gà nguyên con làm sạch', false, 1),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Gừng')) limit 1), '2 củ', 'cắt lát', false, 2),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Hành lá')) limit 1), '3 cọng', 'cắt khúc', false, 3),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Muối')) limit 1), '2 muỗng cà phê', NULL, false, 4);

        insert into public.recipe_steps (recipe_id, step_number, title, instruction)
        values
            (v_recipe_id, 1, 'Làm sạch gà', 'Ngâm gà nguyên con trong nước muối loãng 10 phút rồi rửa sạch; nhúng nhanh gà vào nước sôi 10 giây rồi nhấc ra lặp lại vài lần và để ráo.'),
            (v_recipe_id, 2, 'Luộc và ủ gà', 'Đun sôi nồi nước cùng gừng lát, hành lá cắt khúc và muối rồi thả gà vào đậy nắp; khi nước sôi lại thì hạ nhỏ lửa luộc 15 phút, tắt bếp ủ thêm 10 phút rồi mới mở nắp.'),
            (v_recipe_id, 3, 'Làm nguội và chặt miếng', 'Ngâm gà vào nước lạnh vài phút cho da săn giòn, vớt ra để ráo rồi chặt miếng vừa ăn và xếp ra đĩa.');
    end if;
end $$;

-- [33] Vịt om sấu (mon_man, is_soup=false)
do $$
declare
    v_recipe_id uuid;
begin
    if not exists (select 1 from public.recipes where source_url = 'https://vi.wikibooks.org/wiki/N%E1%BA%A5u_%C4%83n:V%E1%BB%8Bt_om_s%E1%BA%A5u') then
        insert into public.recipes (
            owner_id, title, description, image_url,
            prep_minutes, cook_minutes, servings, difficulty,
            meal_types, dish_type, is_soup, cost_level,
            tips, time_is_estimate, source_type, status,
            source_url, source_author, source_license, source_changes,
            image_source_url, image_author, image_license
        )
        values (
            NULL, 'Vịt om sấu', 'Món đặc sản miền Bắc đậm đà với thịt vịt om mềm cùng vị chua thanh của sấu xanh và hương thơm sả, riềng, rau ngổ, ngò gai.', NULL,
            30, 35, 4, 'de',
            array['trua', 'toi']::text[], 'mon_man', false, 'cao',
            'Xát muối và chanh lên da vịt để khử hoàn toàn mùi hôi; dùng kèm bún tươi rất hợp.', true, 'wiki', 'published',
            'https://vi.wikibooks.org/wiki/N%E1%BA%A5u_%C4%83n:V%E1%BB%8Bt_om_s%E1%BA%A5u', 'WhoAlone (Wikibooks tiếng Việt)', 'CC BY-SA 4.0', 'Biên tập lại từng bước sơ chế vịt, xào săn và om sấu từ nguồn Wikibooks.',
            NULL, NULL, NULL
        )
        returning id into v_recipe_id;

        insert into public.recipe_ingredients (recipe_id, ingredient_id, quantity_text, note, is_optional, position)
        values
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Thịt vịt')) limit 1), '1 con (~1,5 kg)', 'chặt miếng vừa ăn', false, 1),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Quả sấu')) limit 1), '10 quả', NULL, false, 2),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Chanh')) limit 1), '1–2 quả', 'xát khử mùi vịt', false, 3),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Sả')) limit 1), 'Vừa đủ', 'băm nhỏ', false, 4),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Riềng')) limit 1), 'Vừa đủ', 'băm nhỏ', false, 5),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Gừng')) limit 1), 'Vừa đủ', 'băm nhỏ', false, 6),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Tỏi')) limit 1), 'Vừa đủ', 'băm nhỏ', false, 7),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Hành tím')) limit 1), 'Vừa đủ', 'băm nhỏ', false, 8),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Hành lá')) limit 1), 'Vừa đủ', NULL, false, 9),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Ngò gai')) limit 1), 'Vừa đủ', NULL, false, 10),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Rau ngổ')) limit 1), 'Vừa đủ', NULL, false, 11),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Muối')) limit 1), '1 muỗng cà phê', NULL, false, 12),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Đường')) limit 1), '1/2 muỗng cà phê', NULL, false, 13),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Hạt nêm')) limit 1), 'Vừa đủ', NULL, false, 14),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Dầu ăn')) limit 1), 'Vừa đủ', NULL, false, 15);

        insert into public.recipe_steps (recipe_id, step_number, title, instruction)
        values
            (v_recipe_id, 1, 'Sơ chế rau gia vị và khử mùi vịt', 'Rửa sạch hành lá, rau ngổ, ngò gai, quả sấu; băm nhỏ sả, gừng, tỏi, hành tím, riềng; bóp vịt với muối và chanh rồi rửa sạch và chặt miếng vừa ăn.'),
            (v_recipe_id, 2, 'Ướp thịt vịt', 'Ướp vịt với hành tím, gừng, tỏi, riềng, sả băm cùng 1 muỗng cà phê muối và 1/2 muỗng cà phê đường khoảng 20–30 phút.'),
            (v_recipe_id, 3, 'Xào săn và om sấu', 'Phi thơm phần hành, tỏi, sả còn lại rồi đổ vịt vào xào săn; thêm nước ngập thịt cùng quả sấu, đun sôi rồi hạ lửa nhỏ om khoảng 30 phút cho thịt mềm.'),
            (v_recipe_id, 4, 'Dầm sấu và hoàn thành', 'Khi sấu mềm thì dùng muôi dầm nhẹ đến khi đạt độ chua vừa ý, nêm lại gia vị và thả rau ngổ, ngò gai, hành lá vào rồi tắt bếp.');
    end if;
end $$;

-- [34] Ốc nấu chuối đậu (mon_man, is_soup=false)
do $$
declare
    v_recipe_id uuid;
begin
    if not exists (select 1 from public.recipes where source_url = 'https://vi.wikibooks.org/wiki/N%E1%BA%A5u_%C4%83n:%E1%BB%90c_n%E1%BA%A5u_chu%E1%BB%91i_%C4%91%E1%BA%ADu') then
        insert into public.recipes (
            owner_id, title, description, image_url,
            prep_minutes, cook_minutes, servings, difficulty,
            meal_types, dish_type, is_soup, cost_level,
            tips, time_is_estimate, source_type, status,
            source_url, source_author, source_license, source_changes,
            image_source_url, image_author, image_license
        )
        values (
            NULL, 'Ốc nấu chuối đậu', 'Món ăn dân dã đậm vị Bắc với ốc bươu giòn sần sật om cùng chuối xanh, đậu hũ chiên, thịt ba chỉ, nghệ, mẻ và lá tía tô.', 'https://thumb.wikimedia.org/wikipedia/commons/thumb/4/40/Chu%E1%BB%91i_%E1%BB%91c_%C4%91%E1%BA%ADu.jpg/1280px-Chu%E1%BB%91i_%E1%BB%91c_%C4%91%E1%BA%ADu.jpg',
            25, 25, 4, 'trung_binh',
            array['trua', 'toi']::text[], 'mon_man', false, 'vua',
            'Rán vàng đậu hũ và xào săn thịt ba chỉ cùng nghệ trước khi om giúp miếng chuối và đậu thấm gia vị mà không bị nát.', true, 'wiki', 'published',
            'https://vi.wikibooks.org/wiki/N%E1%BA%A5u_%C4%83n:%E1%BB%90c_n%E1%BA%A5u_chu%E1%BB%91i_%C4%91%E1%BA%ADu', 'TARGET6tidiem (Wikibooks tiếng Việt)', 'CC BY-SA 4.0', 'Tách đoạn văn gốc thành các bước sơ chế, xào và om chuối đậu rõ ràng.',
            'https://commons.wikimedia.org/wiki/File:Chu%E1%BB%91i_%E1%BB%91c_%C4%91%E1%BA%ADu.jpg', 'Thang Nguyen from Nottingham, United Kingdom', 'CC BY-SA 2.0'
        )
        returning id into v_recipe_id;

        insert into public.recipe_ingredients (recipe_id, ingredient_id, quantity_text, note, is_optional, position)
        values
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Ốc bươu')) limit 1), '1 kg', 'sơ chế lấy thịt ốc', false, 1),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Chuối xanh')) limit 1), '5 quả', 'tước vỏ, cắt miếng vừa ăn', false, 2),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Đậu hũ')) limit 1), '3 miếng', 'cắt miếng rán vàng', false, 3),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Thịt ba chỉ')) limit 1), '200 g', 'thái miếng vừa ăn', false, 4),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Nghệ')) limit 1), '1 củ', 'giã lọc lấy nước', false, 5),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Mắm tôm')) limit 1), '1/2 muỗng cà phê', NULL, false, 6),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Mẻ')) limit 1), 'Vừa đủ', 'lọc lấy nước chua', false, 7),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Dấm bỗng')) limit 1), 'Vừa đủ', NULL, true, 8),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Hành tây')) limit 1), '1 củ', NULL, false, 9),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Tỏi')) limit 1), 'Vừa đủ', NULL, false, 10),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Sả')) limit 1), 'Vừa đủ', NULL, false, 11),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Tía tô')) limit 1), 'Vừa đủ', 'thái nhỏ', false, 12),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Lá lốt')) limit 1), 'Vừa đủ', 'thái nhỏ', false, 13),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Ớt')) limit 1), 'Vừa đủ', NULL, true, 14),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Dầu ăn')) limit 1), 'Vừa đủ', NULL, false, 15);

        insert into public.recipe_steps (recipe_id, step_number, title, instruction)
        values
            (v_recipe_id, 1, 'Sơ chế nguyên liệu', 'Làm sạch ốc lấy thịt; rán vàng đậu hũ; tước vỏ chuối xanh, cắt miếng vừa ăn và ngâm nước pha chút mẻ hoặc chanh cho khỏi thâm.'),
            (v_recipe_id, 2, 'Xào thịt ba chỉ và ốc', 'Phi thơm hành tỏi, cho thịt ba chỉ vào xào săn rồi trút phần thịt ốc vào đảo nhanh tay cho ngấm gia vị.'),
            (v_recipe_id, 3, 'Om chuối và đậu', 'Cho chuối xanh và đậu hũ rán vào nồi cùng nước nghệ, nước mẻ, dấm bỗng, mắm tôm và lượng nước vừa đủ; đun sôi rồi hạ lửa vừa om đến khi chuối chín bở và nước hơi sánh.'),
            (v_recipe_id, 4, 'Hoàn thành', 'Nêm lại gia vị vừa ăn, rắc tía tô, lá lốt và ớt thái nhỏ rồi tắt bếp; dùng nóng với bún hoặc cơm.');
    end if;
end $$;

-- [35] Rau muống xào tỏi (mon_man, is_soup=false)
do $$
declare
    v_recipe_id uuid;
begin
    if not exists (select 1 from public.recipes where source_url = 'https://vi.wikibooks.org/wiki/N%E1%BA%A5u_%C4%83n:Rau_mu%E1%BB%91ng_x%C3%A0o_t%E1%BB%8Fi') then
        insert into public.recipes (
            owner_id, title, description, image_url,
            prep_minutes, cook_minutes, servings, difficulty,
            meal_types, dish_type, is_soup, cost_level,
            tips, time_is_estimate, source_type, status,
            source_url, source_author, source_license, source_changes,
            image_source_url, image_author, image_license
        )
        values (
            NULL, 'Rau muống xào tỏi', 'Món rau xào quen thuộc trong mọi bữa cơm Việt với rau muống xanh giòn quyện mùi thơm tỏi phi và dầu hào.', 'https://thumb.wikimedia.org/wikipedia/commons/thumb/c/c5/Rau_mu%E1%BB%91ng_x%C3%A0o_t%E1%BB%8Fi.jpg/1280px-Rau_mu%E1%BB%91ng_x%C3%A0o_t%E1%BB%8Fi.jpg',
            8, 5, 4, 'de',
            array['trua', 'toi']::text[], 'mon_man', false, 'thap',
            'Chần rau muống 1 phút trong nước sôi không đậy nắp rồi ngâm ngay vào nước đá lạnh giúp rau giữ được màu xanh mướt và độ giòn.', true, 'wiki', 'published',
            'https://vi.wikibooks.org/wiki/N%E1%BA%A5u_%C4%83n:Rau_mu%E1%BB%91ng_x%C3%A0o_t%E1%BB%8Fi', 'TARGET6tidiem (Wikibooks tiếng Việt)', 'CC BY-SA 4.0', 'Tách đoạn văn thành các bước nhặt rau, chần rau và xào tỏi theo nguồn Wikibooks.',
            'https://commons.wikimedia.org/wiki/File:Rau_mu%E1%BB%91ng_x%C3%A0o_t%E1%BB%8Fi.jpg', 'Andy Wright', 'CC BY 2.0'
        )
        returning id into v_recipe_id;

        insert into public.recipe_ingredients (recipe_id, ingredient_id, quantity_text, note, is_optional, position)
        values
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Rau muống')) limit 1), '500 g', 'nhặt sạch, cắt khúc vừa ăn', false, 1),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Tỏi')) limit 1), '1 củ', 'bóc vỏ, thái lát', false, 2),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Dầu ăn')) limit 1), '2 muỗng canh', NULL, false, 3),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Dầu hào')) limit 1), '1 muỗng canh', NULL, false, 4),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Nước mắm')) limit 1), '2 muỗng cà phê', NULL, false, 5),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Đường')) limit 1), '1 muỗng cà phê', NULL, false, 6),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Hạt nêm')) limit 1), '2/3 muỗng cà phê', 'hoặc bột canh', false, 7),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Muối')) limit 1), '1/2 muỗng cà phê', NULL, false, 8);

        insert into public.recipe_steps (recipe_id, step_number, title, instruction)
        values
            (v_recipe_id, 1, 'Nhặt và chần rau muống', 'Nhặt bỏ lá già úa, cắt khúc rồi rửa sạch rau muống; đun sôi nước với chút muối, thả rau vào chần khoảng 1 phút không đậy nắp rồi vớt ngay vào thau nước đá lạnh và để ráo.'),
            (v_recipe_id, 2, 'Phi tỏi và xào rau', 'Làm nóng 2 muỗng canh dầu ăn trong chảo, cho tỏi thái lát vào phi vàng thơm rồi cho rau muống vào đảo nhanh tay.'),
            (v_recipe_id, 3, 'Nêm gia vị và trình bày', 'Nêm đường, bột canh/hạt nêm, nước mắm và dầu hào vào đảo đều rồi tắt bếp ngay để rau giữ độ giòn, bày ra đĩa dùng nóng.');
    end if;
end $$;

-- [36] Cơm sườn nướng (Sườn bì chả) (mon_man, is_soup=false)
do $$
declare
    v_recipe_id uuid;
begin
    if not exists (select 1 from public.recipes where source_url = 'https://vi.wikibooks.org/wiki/N%E1%BA%A5u_%C4%83n:C%C6%A1m_s%C6%B0%E1%BB%9Dn_n%C6%B0%E1%BB%9Bng') then
        insert into public.recipes (
            owner_id, title, description, image_url,
            prep_minutes, cook_minutes, servings, difficulty,
            meal_types, dish_type, is_soup, cost_level,
            tips, time_is_estimate, source_type, status,
            source_url, source_author, source_license, source_changes,
            image_source_url, image_author, image_license
        )
        values (
            NULL, 'Cơm sườn nướng (Sườn bì chả)', 'Đĩa cơm tấm đầy đủ sườn cốt lết nướng mật ong, bì thịt trộn thính gạo, chả trứng hấp, đồ chua, mỡ hành và nước mắm pha.', 'https://thumb.wikimedia.org/wikipedia/commons/thumb/4/4b/Com_suon_nuong.jpg/1280px-Com_suon_nuong.jpg',
            NULL, NULL, NULL, 'kho',
            array['sang', 'trua', 'toi']::text[], 'mon_man', false, 'cao',
            'Thoa hỗn hợp lòng đỏ trứng lên mặt chả rồi nướng lửa trên 3–5 phút để chả có màu vàng óng đẹp mắt.', false, 'wiki', 'published',
            'https://vi.wikibooks.org/wiki/N%E1%BA%A5u_%C4%83n:C%C6%A1m_s%C6%B0%E1%BB%9Dn_n%C6%B0%E1%BB%9Bng', 'AmieKim, Iosraia, Đức Anh cùng 2 cộng tác viên ẩn danh (Wikibooks tiếng Việt)', 'CC BY-SA 4.0', 'Tóm lược có hệ thống từng thành phần từ công thức đầy đủ trên Wikibooks.',
            'https://commons.wikimedia.org/wiki/File:Com_suon_nuong.jpg', 'Nguyen Thi Quynh Tram', 'CC BY 3.0'
        )
        returning id into v_recipe_id;

        insert into public.recipe_ingredients (recipe_id, ingredient_id, quantity_text, note, is_optional, position)
        values
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Gạo tấm')) limit 1), 'Vừa đủ', NULL, false, 1),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Thịt cốt lết')) limit 1), '3 lát', NULL, false, 2),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Thịt nạc heo')) limit 1), '400 g', 'làm bì thịt', false, 3),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Bì heo')) limit 1), '200 g', 'thái sợi', false, 4),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Gạo nếp')) limit 1), '1/2 chén', 'rang xay thành thính', false, 5),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Trứng gà')) limit 1), '4 quả', 'làm chả trứng', false, 6),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Thịt heo xay')) limit 1), '1/3 chén', 'làm chả trứng', false, 7),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Miến')) limit 1), '1–2 lọn', 'ngâm nở cắt ngắn', false, 8),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Nấm mèo')) limit 1), 'Vài tai', 'ngâm nở thái nhỏ', false, 9),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Hành tây')) limit 1), '1/4 củ', 'thái hạt lựu', false, 10),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Cà rốt')) limit 1), '1 củ', 'thái sợi làm đồ chua', false, 11),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Củ cải trắng')) limit 1), 'Vừa đủ', 'làm đồ chua', true, 12),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Dưa leo')) limit 1), 'Vừa đủ', 'ăn kèm', false, 13),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Cà chua')) limit 1), 'Vừa đủ', 'ăn kèm', false, 14),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Hành lá')) limit 1), 'Vừa đủ', 'làm mỡ hành', false, 15),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Mật ong')) limit 1), '2 muỗng canh', NULL, false, 16),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Dầu hào')) limit 1), '2 muỗng nhỏ', NULL, false, 17),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Dầu mè')) limit 1), '1 muỗng nhỏ', NULL, false, 18),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Nước mắm')) limit 1), 'Vừa đủ', NULL, false, 19),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Giấm')) limit 1), 'Vừa đủ', NULL, false, 20),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Đường')) limit 1), 'Vừa đủ', NULL, false, 21),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Muối')) limit 1), 'Vừa đủ', NULL, false, 22),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Hạt nêm')) limit 1), 'Vừa đủ', NULL, false, 23),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Tiêu')) limit 1), 'Vừa đủ', NULL, false, 24),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Tỏi')) limit 1), 'Vừa đủ', NULL, false, 25),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Hành tím')) limit 1), 'Vừa đủ', NULL, false, 26),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Ớt')) limit 1), 'Vừa đủ', NULL, true, 27),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Dầu ăn')) limit 1), 'Vừa đủ', NULL, false, 28);

        insert into public.recipe_steps (recipe_id, step_number, title, instruction)
        values
            (v_recipe_id, 1, 'Ướp và nướng sườn cốt lết', 'Chần sơ cốt lết qua nước sôi, thấm khô rồi ướp với mật ong, muối, nước mắm, dầu hào, dầu mè, tiêu, tỏi và hành tím giã mịn qua đêm; nướng vàng hai mặt ở 180 °C khoảng 30–45 phút và phết nước sốt để thịt mềm.'),
            (v_recipe_id, 2, 'Làm bì thịt', 'Luộc sơ bì thái sợi; ướp thịt nạc với tỏi, nước mắm, đường, muối, tiêu, hạt nêm 3–4 giờ rồi ram chín vàng và xé sợi; rang vàng gạo nếp xay thành thính rồi trộn đều với thịt và bì.'),
            (v_recipe_id, 3, 'Hấp chả trứng', 'Trộn thịt heo xay, miến, nấm mèo, hành tây, hành khô cùng 4 lòng trắng và 3 lòng đỏ trứng, nêm gia vị rồi hấp chín 20–35 phút; quết lòng đỏ còn lại lên mặt và nướng sơ 3–5 phút cho vàng.'),
            (v_recipe_id, 4, 'Chuẩn bị nước mắm, đồ chua, mỡ hành', 'Nấu nước mắm đường theo tỷ lệ 1:1:1 với nước rồi thêm 1/2 phần giấm; ngâm cà rốt củ cải thái sợi với giấm đường; làm mỡ hành từ hành lá thái nhỏ trộn dầu nóng.'),
            (v_recipe_id, 5, 'Nấu cơm tấm và trình bày', 'Vo sạch gạo tấm và nấu chín tơi; múc cơm ra đĩa cùng sườn nướng, bì, chả trứng, đồ chua, dưa leo, cà chua, rưới mỡ hành và dùng kèm nước mắm.');
    end if;
end $$;

-- [37] Cơm hến (mon_man, is_soup=false)
do $$
declare
    v_recipe_id uuid;
begin
    if not exists (select 1 from public.recipes where source_url = 'https://vi.wikibooks.org/wiki/N%E1%BA%A5u_%C4%83n:C%C6%A1m_h%E1%BA%BFn') then
        insert into public.recipes (
            owner_id, title, description, image_url,
            prep_minutes, cook_minutes, servings, difficulty,
            meal_types, dish_type, is_soup, cost_level,
            tips, time_is_estimate, source_type, status,
            source_url, source_author, source_license, source_changes,
            image_source_url, image_author, image_license
        )
        values (
            NULL, 'Cơm hến', 'Món đặc sản Huế kết hợp cơm nguội trộn hến luộc, mắm ruốc Huế, rau sống, tóp mỡ, đậu phộng rang và nước hến nóng.', 'https://thumb.wikimedia.org/wikipedia/commons/thumb/0/00/L%E1%BB%85_h%E1%BB%99i_%E1%BA%A9m_th%E1%BB%B1c_C%E1%BB%ADa_Vi%E1%BB%87t_th4n2023_%C4%91%E1%BA%B7c_s%E1%BA%A3n_c%C6%A1m_h%E1%BA%BFn_V%C4%A9_D%E1%BA%A1_%283%29.jpg/1280px-L%E1%BB%85_h%E1%BB%99i_%E1%BA%A9m_th%E1%BB%B1c_C%E1%BB%ADa_Vi%E1%BB%87t_th4n2023_%C4%91%E1%BA%B7c_s%E1%BA%A3n_c%C6%A1m_h%E1%BA%BFn_V%C4%A9_D%E1%BA%A1_%283%29.jpg',
            NULL, NULL, NULL, 'trung_binh',
            array['sang', 'trua', 'toi']::text[], 'mon_man', false, 'thap',
            'Luộc hến không cần châm thêm nước vì hến tự tiết nước ngọt; dùng cơm để nguội giúp hạt cơm tơi khi chan nước hến nóng.', false, 'wiki', 'published',
            'https://vi.wikibooks.org/wiki/N%E1%BA%A5u_%C4%83n:C%C6%A1m_h%E1%BA%BFn', 'Luciaminhhang (Wikibooks tiếng Việt)', 'CC BY-SA 4.0', 'Biên tập lại quy trình đãi hến, nấu cơm và trình bày các gia vị đặc trưng xứ Huế.',
            'https://commons.wikimedia.org/wiki/File:L%E1%BB%85_h%E1%BB%99i_%E1%BA%A9m_th%E1%BB%B1c_C%E1%BB%ADa_Vi%E1%BB%87t_th4n2023_%C4%91%E1%BA%B7c_s%E1%BA%A3n_c%C6%A1m_h%E1%BA%BFn_V%C4%A9_D%E1%BA%A1_(3).jpg', 'Phương Huy', 'CC BY-SA 4.0'
        )
        returning id into v_recipe_id;

        insert into public.recipe_ingredients (recipe_id, ingredient_id, quantity_text, note, is_optional, position)
        values
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Hến')) limit 1), '3–5 kg', 'hến sống còn vỏ', false, 1),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Gạo tẻ')) limit 1), '1 lon', 'nấu cơm để nguội', false, 2),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Mắm ruốc')) limit 1), 'Vừa đủ', 'pha loãng với ít nước sôi', false, 3),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Đậu phộng')) limit 1), 'Vừa đủ', 'chiên giòn', false, 4),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Tóp mỡ')) limit 1), 'Vừa đủ', 'hoặc da heo chiên giòn', false, 5),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Bắp chuối')) limit 1), 'Vừa đủ', 'lõi chuối non thái sợi', false, 6),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Xà lách')) limit 1), 'Vừa đủ', 'cắt sợi', false, 7),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Gừng')) limit 1), 'Vừa đủ', 'gừng non cắt lát mỏng', false, 8),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Tỏi')) limit 1), 'Vừa đủ', 'băm phi thơm', false, 9),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Ớt bột')) limit 1), 'Vừa đủ', 'xào dầu ớt', false, 10),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Ớt')) limit 1), 'Vừa đủ', NULL, true, 11),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Mè trắng')) limit 1), 'Vừa đủ', 'muối mè rang', false, 12),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Muối')) limit 1), 'Vừa đủ', NULL, false, 13),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Dầu ăn')) limit 1), 'Vừa đủ', NULL, false, 14);

        insert into public.recipe_steps (recipe_id, step_number, title, instruction)
        values
            (v_recipe_id, 1, 'Luộc và đãi lấy thịt hến', 'Xốc rửa thật sạch vỏ hến, cho vào nồi đậy nắp nấu vài phút đến khi hến mở miệng hết rồi nhấc xuống xốc đãi lấy phần thịt hến; gạn lọc phần nước luộc hến để lắng trong và giữ nóng cùng vài lát gừng.'),
            (v_recipe_id, 2, 'Nấu cơm nguội và chuẩn bị phụ gia', 'Nấu chín gạo tẻ, xới tơi và để nguội; chuẩn bị rau sống, bắp chuối bào, đậu phộng chiên giòn, tóp mỡ, sa tế ớt tỏi, muối mè và nước ruốc Huế pha loãng.'),
            (v_recipe_id, 3, 'Trộn và thưởng thức', 'Cho rau, cơm nguội và vài muỗng thịt hến vào tô, thêm tóp mỡ, đậu phộng, sa tế, nước ruốc rồi chan ít nước hến nóng vừa đủ ướt cơm và trộn đều.');
    end if;
end $$;

-- [38] Cao lầu Hội An (mon_man, is_soup=false)
do $$
declare
    v_recipe_id uuid;
begin
    if not exists (select 1 from public.recipes where source_url = 'https://vi.wikibooks.org/wiki/N%E1%BA%A5u_%C4%83n:Cao_l%E1%BA%A7u_H%E1%BB%99i_An') then
        insert into public.recipes (
            owner_id, title, description, image_url,
            prep_minutes, cook_minutes, servings, difficulty,
            meal_types, dish_type, is_soup, cost_level,
            tips, time_is_estimate, source_type, status,
            source_url, source_author, source_license, source_changes,
            image_source_url, image_author, image_license
        )
        values (
            NULL, 'Cao lầu Hội An', 'Đặc sản Hội An với sợi cao lầu dai thơm, thịt xá xíu rim nước dừa xiêm, hoành thánh chiên giòn, giá trụng và rau sống.', 'https://thumb.wikimedia.org/wikipedia/commons/thumb/4/45/Cao_l%E1%BA%A7u_H%E1%BB%99i_An.jpg/1280px-Cao_l%E1%BA%A7u_H%E1%BB%99i_An.jpg',
            15, 35, 2, 'trung_binh',
            array['trua', 'toi']::text[], 'mon_man', false, 'vua',
            'Trộn sợi cao lầu đã luộc với chút dầu hành phi giúp sợi mì tơi, không dính và dậy mùi thơm.', true, 'wiki', 'published',
            'https://vi.wikibooks.org/wiki/N%E1%BA%A5u_%C4%83n:Cao_l%E1%BA%A7u_H%E1%BB%99i_An', 'Đức Anh (Wikibooks tiếng Việt)', 'CC BY-SA 4.0', 'Tách rõ các bước hầm nước dùng, rim thịt xá xíu nước dừa và trình bày tô cao lầu.',
            'https://commons.wikimedia.org/wiki/File:Cao_l%E1%BA%A7u_H%E1%BB%99i_An.jpg', 'Prenn', 'CC BY-SA 3.0'
        )
        returning id into v_recipe_id;

        insert into public.recipe_ingredients (recipe_id, ingredient_id, quantity_text, note, is_optional, position)
        values
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Sợi cao lầu')) limit 1), '500 g', 'cao lầu khô', false, 1),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Thịt ba chỉ')) limit 1), '500 g', 'hoặc thịt đùi heo', false, 2),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Xương heo')) limit 1), '500 g', 'xương ống hoặc xương đuôi', false, 3),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Nước dừa tươi')) limit 1), '1 quả', 'nước dừa xiêm', false, 4),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Hoành thánh')) limit 1), '100 g', 'chiên giòn', false, 5),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Giá đỗ')) limit 1), '200 g', 'chần sơ', false, 6),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Xà lách')) limit 1), 'Vừa đủ', 'rau sống ăn kèm', false, 7),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Ngũ vị hương')) limit 1), '1 gói', 'gia vị ướp xá xíu', false, 8),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Tương ớt')) limit 1), 'Vừa đủ', 'tương ớt Hội An', true, 9),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Hành tây')) limit 1), '1 củ', NULL, false, 10),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Hành tím')) limit 1), 'Vừa đủ', NULL, false, 11),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Nước mắm')) limit 1), 'Vừa đủ', NULL, false, 12),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Muối')) limit 1), 'Vừa đủ', NULL, false, 13),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Bột ngọt')) limit 1), 'Vừa đủ', NULL, false, 14),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Tiêu')) limit 1), 'Vừa đủ', NULL, false, 15),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Dầu ăn')) limit 1), 'Vừa đủ', NULL, false, 16);

        insert into public.recipe_steps (recipe_id, step_number, title, instruction)
        values
            (v_recipe_id, 1, 'Hầm nước dùng xương', 'Hầm 500 g xương heo với 1,5 lít nước trong 30 phút, hớt sạch bọt rồi cho hành tây vào hầm cùng và nêm muối, nước mắm, bột ngọt, tiêu vừa ăn.'),
            (v_recipe_id, 2, 'Luộc sợi cao lầu', 'Ngâm sợi cao lầu cho nở mềm rồi luộc chín, xả qua nước nguội và trộn với chút dầu hành phi cho sợi tơi.'),
            (v_recipe_id, 3, 'Rim thịt xá xíu nước dừa', 'Chiên sơ thịt heo rồi cho gia vị xá xíu và nước dừa xiêm vào rim lửa nhỏ với chút muối, bột ngọt đến khi thịt chín mềm thì gắp ra thái mỏng, giữ lại nước sốt rim.'),
            (v_recipe_id, 4, 'Chiên hoành thánh và trình bày', 'Cắt hoành thánh làm tư rồi chiên giòn; xếp giá chần, rau sống, sợi cao lầu và thịt xíu vào tô, chan 1 vá nước dùng và nửa vá sốt xá xíu rồi rắc hoành thánh chiên, ăn kèm tương ớt.');
    end if;
end $$;

-- [39] Bún thịt xào (mon_man, is_soup=false)
do $$
declare
    v_recipe_id uuid;
begin
    if not exists (select 1 from public.recipes where source_url = 'https://vi.wikibooks.org/wiki/N%E1%BA%A5u_%C4%83n:B%C3%BAn_th%E1%BB%8Bt_x%C3%A0o') then
        insert into public.recipes (
            owner_id, title, description, image_url,
            prep_minutes, cook_minutes, servings, difficulty,
            meal_types, dish_type, is_soup, cost_level,
            tips, time_is_estimate, source_type, status,
            source_url, source_author, source_license, source_changes,
            image_source_url, image_author, image_license
        )
        values (
            NULL, 'Bún thịt xào', 'Bún tươi trộn cùng thịt heo xào tỏi sả thơm mềm, chả giò chiên giòn, đồ chua cà rốt củ cải, đậu phộng rang và nước mắm chua ngọt.', NULL,
            15, 15, NULL, 'trung_binh',
            array['sang', 'trua', 'toi']::text[], 'mon_man', false, 'vua',
            'Ngâm cà rốt và củ cải trắng thái sợi trực tiếp vào nước mắm pha để làm đồ chua ăn kèm nhanh gọn.', true, 'wiki', 'published',
            'https://vi.wikibooks.org/wiki/N%E1%BA%A5u_%C4%83n:B%C3%BAn_th%E1%BB%8Bt_x%C3%A0o', 'NewUniverse (Wikibooks tiếng Việt)', 'CC BY-SA 4.0', 'Tách rõ các bước ướp thịt, pha nước mắm đồ chua, chiên chả giò và bày tô.',
            NULL, NULL, NULL
        )
        returning id into v_recipe_id;

        insert into public.recipe_ingredients (recipe_id, ingredient_id, quantity_text, note, is_optional, position)
        values
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Thịt nạc heo')) limit 1), '300 g', 'thịt nạc dăm', false, 1),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Bún tươi')) limit 1), '500 g', NULL, false, 2),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Chả giò')) limit 1), 'Vừa đủ', 'chiên ăn kèm', true, 3),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Cà rốt')) limit 1), 'Vừa đủ', 'thái sợi', false, 4),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Củ cải trắng')) limit 1), 'Vừa đủ', 'thái sợi', false, 5),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Giá đỗ')) limit 1), 'Vừa đủ', NULL, false, 6),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Dưa leo')) limit 1), 'Vừa đủ', 'cắt lát hoặc thái sợi', false, 7),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Xà lách')) limit 1), 'Vừa đủ', NULL, false, 8),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Rau quế')) limit 1), 'Vừa đủ', NULL, false, 9),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Đậu phộng')) limit 1), 'Vừa đủ', 'rang chín', false, 10),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Chanh')) limit 1), '1/2 quả', NULL, false, 11),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Giấm')) limit 1), '1 muỗng canh', NULL, false, 12),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Nước mắm')) limit 1), '3 muỗng canh', NULL, false, 13),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Đường')) limit 1), '2 muỗng canh', NULL, false, 14),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Hạt nêm')) limit 1), 'Vừa đủ', NULL, false, 15),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Tiêu')) limit 1), 'Vừa đủ', NULL, false, 16),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Hành tím')) limit 1), 'Vừa đủ', 'băm nhỏ', false, 17),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Tỏi')) limit 1), 'Vừa đủ', 'băm nhỏ', false, 18),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Ớt')) limit 1), 'Vừa đủ', 'băm nhỏ', true, 19),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Dầu ăn')) limit 1), 'Vừa đủ', NULL, false, 20);

        insert into public.recipe_steps (recipe_id, step_number, title, instruction)
        values
            (v_recipe_id, 1, 'Sơ chế và ướp thịt', 'Rửa sạch thịt nạc dăm, thái miếng vừa ăn rồi ướp 10 phút với hành tỏi ớt băm, hạt nêm, tiêu, đường và nước mắm.'),
            (v_recipe_id, 2, 'Pha nước mắm và đồ chua', 'Khuấy tan 1 muỗng canh giấm, 2 muỗng canh đường, 3 muỗng canh nước mắm, nước cốt 1/2 quả chanh, 2/3 chén nước lọc và tỏi ớt băm; cho cà rốt và củ cải thái sợi vào trộn chung.'),
            (v_recipe_id, 3, 'Xào thịt và chiên chả giò', 'Phi thơm hành tỏi băm với dầu ăn rồi xào thịt chín mềm; chiên chín vàng chả giò ăn kèm.'),
            (v_recipe_id, 4, 'Trình bày tô bún', 'Xếp rau xà lách, giá đỗ, dưa leo, rau quế và bún tươi vào tô, đặt thịt xào và chả giò lên trên, rắc đậu phộng rang và chan nước mắm chua ngọt khi ăn.');
    end if;
end $$;

-- [40] Bún đậu mắm tôm (mon_man, is_soup=false)
do $$
declare
    v_recipe_id uuid;
begin
    if not exists (select 1 from public.recipes where source_url = 'https://vi.wikibooks.org/wiki/N%E1%BA%A5u_%C4%83n:B%C3%BAn_%C4%91%E1%BA%ADu_m%E1%BA%AFm_t%C3%B4m') then
        insert into public.recipes (
            owner_id, title, description, image_url,
            prep_minutes, cook_minutes, servings, difficulty,
            meal_types, dish_type, is_soup, cost_level,
            tips, time_is_estimate, source_type, status,
            source_url, source_author, source_license, source_changes,
            image_source_url, image_author, image_license
        )
        values (
            NULL, 'Bún đậu mắm tôm', 'Mẹt bún lá truyền thống Hà Nội gồm đậu hũ chiên giòn, thịt chân giò luộc, chả cốm rán và mắm tôm đánh sủi bọt.', 'https://upload.wikimedia.org/wikipedia/commons/5/5a/B%C3%BAn_%C4%91%E1%BA%ADu_m%E1%BA%AFm_t%C3%B4m.jpg?utm_source=commons.wikimedia.org&utm_campaign=imageinfo&utm_content=thumbnail_unscaled',
            85, 35, 4, 'trung_binh',
            array['trua', 'toi']::text[], 'mon_man', false, 'vua',
            'Thêm một chút rượu trắng cùng đường và nước cốt chanh/tắc rồi khuấy mạnh tay giúp mắm tôm dậy bọt thơm và dịu mùi.', true, 'wiki', 'published',
            'https://vi.wikibooks.org/wiki/N%E1%BA%A5u_%C4%83n:B%C3%BAn_%C4%91%E1%BA%ADu_m%E1%BA%AFm_t%C3%B4m', 'Akira2112 (Wikibooks tiếng Việt)', 'CC BY-SA 4.0', 'Chỉnh chính tả và sắp xếp lại quy trình luộc giò, rán đậu, pha mắm tôm.',
            'https://commons.wikimedia.org/wiki/File:B%C3%BAn_%C4%91%E1%BA%ADu_m%E1%BA%AFm_t%C3%B4m.jpg', 'trungnguyen299', 'CC BY-SA 2.0'
        )
        returning id into v_recipe_id;

        insert into public.recipe_ingredients (recipe_id, ingredient_id, quantity_text, note, is_optional, position)
        values
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Bún tươi')) limit 1), '1,2 kg', 'bún lá', false, 1),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Đậu hũ')) limit 1), '4 bìa', 'cắt miếng vừa ăn', false, 2),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Chân giò heo')) limit 1), '500 g', 'hoặc thịt ba chỉ', false, 3),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Chả cốm')) limit 1), '300 g', NULL, false, 4),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Mắm tôm')) limit 1), '1 bát', NULL, false, 5),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Chanh')) limit 1), '2 muỗng canh', 'nước cốt chanh hoặc tắc', false, 6),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Đường')) limit 1), '2 muỗng canh', NULL, false, 7),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Rượu trắng')) limit 1), '1 ít', 'rượu nếp cái hoa vàng', true, 8),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Tỏi')) limit 1), '1 muỗng cà phê', 'băm nhỏ', false, 9),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Ớt')) limit 1), '1 muỗng cà phê', 'bỏ hạt, băm nhỏ', false, 10),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Gừng')) limit 1), '1 ít', 'đập dập luộc thịt', false, 11),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Hành tím')) limit 1), 'Vừa đủ', 'hành khô luộc thịt', false, 12),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Tía tô')) limit 1), 'Vừa đủ', 'rau thơm ăn kèm', false, 13),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Muối')) limit 1), 'Vừa đủ', NULL, false, 14),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Hạt nêm')) limit 1), 'Vừa đủ', NULL, false, 15),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Dầu ăn')) limit 1), 'Vừa đủ', NULL, false, 16);

        insert into public.recipe_steps (recipe_id, step_number, title, instruction)
        values
            (v_recipe_id, 1, 'Luộc thịt chân giò', 'Chần sạch chân giò với nước muối và gừng đập dập rồi rửa lại; luộc ngập nước cùng muối, hạt nêm và hành khô đến khi chín mềm (khoảng 20 phút sau khi sôi), vớt ngâm nước lạnh cho săn rồi thái lát mỏng.'),
            (v_recipe_id, 2, 'Rán đậu hũ và chả cốm', 'Ngâm đậu hũ với nước muối loãng rồi cắt miếng vuông, rán vàng giòn các mặt; tiếp tục rán vàng chả cốm rồi vớt để ráo dầu.'),
            (v_recipe_id, 3, 'Pha mắm tôm', 'Cho mắm tôm vào bát cùng đường, chút rượu nếp và nước cốt chanh hoặc tắc, dùng đũa đánh mạnh tay đến khi nổi bọt rồi thêm tỏi ớt băm.'),
            (v_recipe_id, 4, 'Trình bày', 'Rửa sạch rau thơm, lót lá chuối lên mẹt rồi bày bún lá, đậu hũ rán, thịt chân giò thái lát và chả cốm chấm cùng mắm tôm.');
    end if;
end $$;

commit;

-- ----------------------------------------------------------------------------
-- BATCH 5: Công thức 41–50 (10 món)
-- ----------------------------------------------------------------------------
begin;

-- [41] Mực nhồi thịt (mon_man, is_soup=false)
do $$
declare
    v_recipe_id uuid;
begin
    if not exists (select 1 from public.recipes where source_url = 'https://en.wikibooks.org/wiki/Cookbook:M%E1%BB%B1c_Nh%E1%BB%93i_Th%E1%BB%8Bt_(Vietnamese_Stuffed_Squid)') then
        insert into public.recipes (
            owner_id, title, description, image_url,
            prep_minutes, cook_minutes, servings, difficulty,
            meal_types, dish_type, is_soup, cost_level,
            tips, time_is_estimate, source_type, status,
            source_url, source_author, source_license, source_changes,
            image_source_url, image_author, image_license
        )
        values (
            NULL, 'Mực nhồi thịt', 'Mực ống nhồi thịt băm trộn râu mực và nấm mèo, rim cùng nước dùng gà, nước màu, cà rốt và măng.', NULL,
            35, 20, NULL, 'de',
            array['trua', 'toi']::text[], 'mon_man', false, 'cao',
            'Dùng tăm xiên cố định phần miệng thân mực sau khi nhồi để nhân không bị bung ra khi nấu.', true, 'wiki', 'published',
            'https://en.wikibooks.org/wiki/Cookbook:M%E1%BB%B1c_Nh%E1%BB%93i_Th%E1%BB%8Bt_(Vietnamese_Stuffed_Squid)', 'Kittycataclysm (Wikibooks Cookbook)', 'CC BY-SA 4.0', 'Dịch sang tiếng Việt, gộp danh sách nguyên liệu nhân và phần sốt rim thống nhất.',
            NULL, NULL, NULL
        )
        returning id into v_recipe_id;

        insert into public.recipe_ingredients (recipe_id, ingredient_id, quantity_text, note, is_optional, position)
        values
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Mực tươi')) limit 1), '12 con nhỏ', 'làm sạch thân, giữ râu mực băm nhân', false, 1),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Thịt heo xay')) limit 1), '250 g', 'thịt băm có chút mỡ', false, 2),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Nấm mèo')) limit 1), '4 tai', 'nấm đen khô ngâm nở 30 phút', false, 3),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Cà rốt')) limit 1), '1 củ nhỏ', 'thái lát', false, 4),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Măng tươi')) limit 1), '30 g', 'hoặc măng đóng hộp thái lát', false, 5),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Hành lá')) limit 1), '3 nhánh', '1 nhánh băm nhỏ, 2 nhánh cắt khúc', false, 6),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Tỏi')) limit 1), '2 tép', 'đập dập', false, 7),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Nước mắm')) limit 1), '2 muỗng canh + 1 muỗng cà phê', NULL, false, 8),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Nước màu')) limit 1), '1 muỗng canh', NULL, false, 9),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Đường')) limit 1), '1 nhúm', NULL, false, 10),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Muối')) limit 1), '1 nhúm', NULL, false, 11),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Tiêu')) limit 1), '1 nhúm', NULL, false, 12);

        insert into public.recipe_steps (recipe_id, step_number, title, instruction)
        values
            (v_recipe_id, 1, 'Trộn nhân và nhồi mực', 'Trộn đều râu mực băm nhỏ, thịt băm, tỏi đập dập, 1 nhánh hành lá thái nhỏ và 2 tai nấm ngâm nở băm nhuyễn với 1 muỗng cà phê nước mắm, chút đường, muối và tiêu; nhồi nhân vào thân mực và ghim tăm giữ kín miệng.'),
            (v_recipe_id, 2, 'Xếp nồi và nấu chín', 'Xếp mực nhồi vào thố hoặc nồi đất cùng cà rốt thái lát, măng lát, hành lá cắt khúc, phần nấm còn lại, nước màu, nước dùng và 2 muỗng canh nước mắm.'),
            (v_recipe_id, 3, 'Nướng hoặc om chín', 'Đặt vào lò nướng làm nóng sẵn ở 175 °C (350 °F) khoảng 20 phút cho đến khi mực chín thấm sốt rồi dùng nóng với cơm trắng.');
    end if;
end $$;

-- [42] Mực xào chua ngọt (mon_man, is_soup=false)
do $$
declare
    v_recipe_id uuid;
begin
    if not exists (select 1 from public.recipes where source_url = 'https://vi.wikibooks.org/wiki/N%E1%BA%A5u_%C4%83n:M%E1%BB%B1c_x%C3%A0o_chua_ng%E1%BB%8Dt') then
        insert into public.recipes (
            owner_id, title, description, image_url,
            prep_minutes, cook_minutes, servings, difficulty,
            meal_types, dish_type, is_soup, cost_level,
            tips, time_is_estimate, source_type, status,
            source_url, source_author, source_license, source_changes,
            image_source_url, image_author, image_license
        )
        values (
            NULL, 'Mực xào chua ngọt', 'Mực tươi khứa vẩy rồng giòn sần sật xào nhanh trên lửa lớn cùng dứa, cà chua, ớt chuông và hành tây.', 'https://thumb.wikimedia.org/wikipedia/commons/thumb/8/8f/M%C3%B3n_%C4%83n_T%E1%BA%BFt_2023_%28n%E1%BA%A5u_m%C3%B3n_m%E1%BB%B1c_x%C3%A0o%2C_%C4%91ang_x%C3%A0o_tr%C3%AAn_b%E1%BA%BFp%29_%281%29.jpg/1280px-M%C3%B3n_%C4%83n_T%E1%BA%BFt_2023_%28n%E1%BA%A5u_m%C3%B3n_m%E1%BB%B1c_x%C3%A0o%2C_%C4%91ang_x%C3%A0o_tr%C3%AAn_b%E1%BA%BFp%29_%281%29.jpg',
            35, 15, 4, 'trung_binh',
            array['trua', 'toi']::text[], 'mon_man', false, 'cao',
            'Chỉ xào mực nhanh tay khoảng 5 phút trên lửa lớn rồi trút ra riêng để mực giữ được độ giòn ngọt, không bị ra nước và dai.', true, 'wiki', 'published',
            'https://vi.wikibooks.org/wiki/N%E1%BA%A5u_%C4%83n:M%E1%BB%B1c_x%C3%A0o_chua_ng%E1%BB%8Dt', 'Đức Anh (Wikibooks tiếng Việt)', 'CC BY-SA 4.0', 'Biên tập lại ngắn gọn quy trình sơ chế mực với gừng và xào rau củ theo nguồn Wikibooks.',
            'https://commons.wikimedia.org/wiki/File:M%C3%B3n_%C4%83n_T%E1%BA%BFt_2023_(n%E1%BA%A5u_m%C3%B3n_m%E1%BB%B1c_x%C3%A0o,_%C4%91ang_x%C3%A0o_tr%C3%AAn_b%E1%BA%BFp)_(1).jpg', 'Phương Huy', 'CC BY-SA 4.0'
        )
        returning id into v_recipe_id;

        insert into public.recipe_ingredients (recipe_id, ingredient_id, quantity_text, note, is_optional, position)
        values
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Mực tươi')) limit 1), '400 g', 'mực ống hoặc mực lá, khứa vẩy rồng', false, 1),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Cà chua')) limit 1), '2 quả', 'thái múi cau', false, 2),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Hành tây')) limit 1), '1 củ vừa', 'thái múi cau', false, 3),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Ớt chuông')) limit 1), '1 quả', '1/2 xanh và 1/2 vàng thái miếng vuông', false, 4),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Dứa')) limit 1), '300 g', 'gọt sạch mắt, thái miếng vừa ăn', false, 5),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Hành lá')) limit 1), '50 g', 'cắt khúc 3 cm', false, 6),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Ngò rí')) limit 1), '100 g', 'gồm ngò rí và ngò tây', false, 7),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Ớt')) limit 1), '5 quả', 'ớt sừng thái lát', false, 8),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Hành tím')) limit 1), 'Vừa đủ', 'băm nhỏ', false, 9),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Tỏi')) limit 1), 'Vừa đủ', 'băm nhỏ', false, 10),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Gừng')) limit 1), '1 ít', 'đập dập rửa khử tanh mực', false, 11),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Nước mắm')) limit 1), '4 muỗng', NULL, false, 12),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Hạt nêm')) limit 1), '2 muỗng', NULL, false, 13),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Bột ngọt')) limit 1), '1 muỗng', NULL, false, 14),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Đường')) limit 1), '1/2 muỗng', NULL, false, 15),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Tiêu')) limit 1), '1/2 muỗng', NULL, false, 16),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Ớt bột')) limit 1), '1/2 muỗng', NULL, false, 17),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Muối')) limit 1), 'Vừa đủ', NULL, false, 18),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Dầu ăn')) limit 1), '5 muỗng', NULL, false, 19);

        insert into public.recipe_steps (recipe_id, step_number, title, instruction)
        values
            (v_recipe_id, 1, 'Làm sạch và ướp mực', 'Làm sạch túi mực và nang mực, rửa qua nước muối ấm pha gừng đập dập cho hết mùi tanh, cắt miếng và khứa vẩy rồng; ướp 20 phút với một nửa hành tỏi băm, hạt nêm, nước mắm, bột ngọt, tiêu và dầu ăn.'),
            (v_recipe_id, 2, 'Sơ chế rau củ', 'Cà chua và hành tây thái múi cau; dứa thái miếng; ớt chuông thái vuông; hành lá và ngò cắt khúc; trộn một nửa ớt thái lát với nước mắm ngon làm nước chấm.'),
            (v_recipe_id, 3, 'Xào mực và rau củ', 'Phi thơm phần hành tỏi băm còn lại với ớt bột, xào nhanh tay mực trên lửa lớn 5 phút rồi trút ra đĩa; tiếp tục xào dứa, ớt chuông, cà chua, hành tây khoảng 5 phút rồi trút mực vào đảo nhẹ cùng hành ngò và tắt bếp.');
    end if;
end $$;

-- [43] Nem lụi Huế (mon_man, is_soup=false)
do $$
declare
    v_recipe_id uuid;
begin
    if not exists (select 1 from public.recipes where source_url = 'https://vi.wikibooks.org/wiki/N%E1%BA%A5u_%C4%83n:Nem_l%E1%BB%A5i_Hu%E1%BA%BF') then
        insert into public.recipes (
            owner_id, title, description, image_url,
            prep_minutes, cook_minutes, servings, difficulty,
            meal_types, dish_type, is_soup, cost_level,
            tips, time_is_estimate, source_type, status,
            source_url, source_author, source_license, source_changes,
            image_source_url, image_author, image_license
        )
        values (
            NULL, 'Nem lụi Huế', 'Nem lụi nướng thơm lừng trên thân sả, ăn kèm bánh tráng, rau sống, bún tươi và nước lèo tương hột nấu cùng gan heo.', 'https://upload.wikimedia.org/wikipedia/commons/f/f6/Nem_l%E1%BB%A5i.jpg',
            45, 25, 4, 'trung_binh',
            array['trua', 'toi']::text[], 'mon_man', false, 'cao',
            'Ngâm gan heo vào sữa tươi không đường khoảng 30 phút trước khi băm giúp khử mùi và tạo độ béo mịn cho nước lèo tương đậu.', true, 'wiki', 'published',
            'https://vi.wikibooks.org/wiki/N%E1%BA%A5u_%C4%83n:Nem_l%E1%BB%A5i_Hu%E1%BA%BF', 'Đức Anh (Wikibooks tiếng Việt)', 'CC BY-SA 4.0', 'Chỉnh lỗi chính tả và trình bày mạch lạc các bước làm nem sả và nấu nước lèo.',
            'https://commons.wikimedia.org/wiki/File:Nem_l%E1%BB%A5i.jpg', 'Charles Haynes', 'CC BY-SA 2.0'
        )
        returning id into v_recipe_id;

        insert into public.recipe_ingredients (recipe_id, ingredient_id, quantity_text, note, is_optional, position)
        values
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Giò sống')) limit 1), '400 g', NULL, false, 1),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Thịt heo xay')) limit 1), '400 g', NULL, false, 2),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Sả')) limit 1), '5 cây', 'cắt khúc dài 15 cm để quấn nem', false, 3),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Gan heo')) limit 1), '150 g', NULL, false, 4),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Tương hột')) limit 1), '300 g', NULL, false, 5),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Sữa tươi')) limit 1), '40 ml', 'sữa tươi không đường ngâm gan', false, 6),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Bột năng')) limit 1), '1 muỗng cà phê', NULL, false, 7),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Đậu phộng')) limit 1), '15 g', 'rang vàng, giã thô', false, 8),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Mè trắng')) limit 1), '1/2 muỗng cà phê', 'rang vàng, giã thô', false, 9),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Bún tươi')) limit 1), '500 g', 'ăn kèm', true, 10),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Bánh tráng')) limit 1), '2 gói', 'cuốn ăn kèm', false, 11),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Xà lách')) limit 1), '4 cây', NULL, false, 12),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Rau răm')) limit 1), '15 g', NULL, false, 13),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Ngò rí')) limit 1), '15 g', NULL, false, 14),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Dưa leo')) limit 1), '1 quả', 'bổ đôi, thái thỏi ngắn', false, 15),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Hành tím')) limit 1), '1 muỗng cà phê', 'băm nhỏ', false, 16),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Ớt bột')) limit 1), '1 muỗng cà phê', NULL, false, 17),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Đường')) limit 1), '4 muỗng cà phê', NULL, false, 18),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Muối')) limit 1), '1/4 muỗng cà phê', NULL, false, 19),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Nước mắm')) limit 1), '1 muỗng cà phê', NULL, false, 20),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Bột ngọt')) limit 1), '1/4 muỗng cà phê', NULL, false, 21),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Tiêu')) limit 1), '1 muỗng cà phê', NULL, false, 22),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Dầu ăn')) limit 1), '2 muỗng canh', NULL, false, 23);

        insert into public.recipe_steps (recipe_id, step_number, title, instruction)
        values
            (v_recipe_id, 1, 'Sơ chế sả, gan và đồ cuốn', 'Cắt sả khúc 15 cm; rang vàng đậu phộng và mè rồi giã thô; ngâm gan heo trong sữa tươi 30 phút rồi rửa ráo và băm nhuyễn; rửa sạch rau sống và cắt dưa leo thỏi ngắn.'),
            (v_recipe_id, 2, 'Trộn thịt và tạo hình nem lụi', 'Trộn giò sống, thịt heo xay, hành tím băm, nước mắm, muối, tiêu và dầu ăn; thoa ít dầu lên tay rồi bọc hỗn hợp thịt quanh đầu cây sả, ấn dẹt nhẹ và xếp ra khay nướng.'),
            (v_recipe_id, 3, 'Nấu nước lèo tương hột', 'Phi thơm tỏi với dầu ăn, xào chín thịt xay và gan băm rồi thêm tương hột, ớt bột, đường và chút nước bột năng đun lửa nhỏ đến khi sánh mịn.'),
            (v_recipe_id, 4, 'Nướng nem và thưởng thức', 'Nướng chín vàng đều các cây nem lụi rồi xắt lát, dọn cùng bánh tráng, rau sống, bún tươi và chén nước lèo rắc đậu phộng mè rang.');
    end if;
end $$;

-- [44] Đùi gà nướng mật ong (mon_man, is_soup=false)
do $$
declare
    v_recipe_id uuid;
begin
    if not exists (select 1 from public.recipes where source_url = 'https://vi.wikibooks.org/wiki/N%E1%BA%A5u_%C4%83n:%C4%90%C3%B9i_g%C3%A0_n%C6%B0%E1%BB%9Bng_m%E1%BA%ADt_ong') then
        insert into public.recipes (
            owner_id, title, description, image_url,
            prep_minutes, cook_minutes, servings, difficulty,
            meal_types, dish_type, is_soup, cost_level,
            tips, time_is_estimate, source_type, status,
            source_url, source_author, source_license, source_changes,
            image_source_url, image_author, image_license
        )
        values (
            NULL, 'Đùi gà nướng mật ong', 'Đùi gà ướp gia vị nướng lò chín mềm, phết sốt mật ong tương ớt bóng đẹp, dọn kèm xà lách và cà chua trộn dầu giấm.', 'https://thumb.wikimedia.org/wikipedia/commons/thumb/3/32/Dui_ga_nuong_mat_ong.jpg/1280px-Dui_ga_nuong_mat_ong.jpg',
            15, 40, NULL, 'de',
            array['trua', 'toi']::text[], 'mon_man', false, 'vua',
            'Chỉ phết hỗn hợp sốt mật ong vào 10 phút nướng cuối cùng để lớp mật ong lên màu đẹp mà không bị cháy khét.', true, 'wiki', 'published',
            'https://vi.wikibooks.org/wiki/N%E1%BA%A5u_%C4%83n:%C4%90%C3%B9i_g%C3%A0_n%C6%B0%E1%BB%9Bng_m%E1%BA%ADt_ong', 'ThiênĐế98, AmieKim, Iosraia cùng 1 cộng tác viên ẩn danh (Wikibooks tiếng Việt)', 'CC BY-SA 4.0', 'Chuyển ngữ phần sốt cà chua sang tiếng Việt và giữ nguyên các bước nướng lò từ nguồn.',
            'https://commons.wikimedia.org/wiki/File:Dui_ga_nuong_mat_ong.jpg', 'Nguyen Thi Quynh Tram', 'CC BY 3.0'
        )
        returning id into v_recipe_id;

        insert into public.recipe_ingredients (recipe_id, ingredient_id, quantity_text, note, is_optional, position)
        values
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Đùi gà')) limit 1), '5 cái', 'xẻ vài đường lên thớ thịt', false, 1),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Mật ong')) limit 1), '2,5 muỗng canh', '1,5 muỗng ướp gà, 1 muỗng pha dầu giấm', false, 2),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Tương cà')) limit 1), '1 muỗng canh', NULL, false, 3),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Tương ớt')) limit 1), '1 muỗng canh', NULL, true, 4),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Xà lách')) limit 1), '100 g', NULL, false, 5),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Cà chua')) limit 1), '1 quả', 'thái khoanh', false, 6),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Tỏi')) limit 1), '1 tép nhỏ', 'đập dập', false, 7),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Hành tím')) limit 1), '3 củ', 'thái lát phi thơm', false, 8),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Giấm')) limit 1), '1 muỗng canh', 'pha dầu giấm', false, 9),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Dầu ăn')) limit 1), '3–4 muỗng canh', NULL, false, 10),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Muối')) limit 1), 'Vừa đủ', NULL, false, 11),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Tiêu')) limit 1), 'Vừa đủ', NULL, false, 12),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Hạt nêm')) limit 1), 'Vừa đủ', NULL, false, 13),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Đường')) limit 1), '1 ít', NULL, false, 14);

        insert into public.recipe_steps (recipe_id, step_number, title, instruction)
        values
            (v_recipe_id, 1, 'Ướp đùi gà và pha sốt', 'Rửa sạch, thấm khô và khứa nhẹ đùi gà rồi ướp đều muối, tiêu, hạt nêm; khuấy đều tương cà, tương ớt, mật ong và dầu ăn thành hỗn hợp sốt phết.'),
            (v_recipe_id, 2, 'Nướng đùi gà', 'Làm nóng lò 225 °C, phết dầu lên khay và xếp đùi gà cùng tỏi đập dập vào nướng 30 phút, sau đó phết đều sốt mật ong lên bề mặt và nướng tiếp 10 phút cho vàng óng.'),
            (v_recipe_id, 3, 'Trộn salad và trình bày', 'Pha giấm, mật ong, dầu ăn, muối, tiêu, hạt nêm và chút đường trộn đều với xà lách và cà chua thái khoanh, rắc hành phi rồi xếp đùi gà nướng lên trên.');
    end if;
end $$;

-- [45] Bún bò chay (mon_chay, is_soup=true)
do $$
declare
    v_recipe_id uuid;
begin
    if not exists (select 1 from public.recipes where source_url = 'https://vi.wikibooks.org/wiki/N%E1%BA%A5u_%C4%83n:B%C3%BAn_b%C3%B2_chay') then
        insert into public.recipes (
            owner_id, title, description, image_url,
            prep_minutes, cook_minutes, servings, difficulty,
            meal_types, dish_type, is_soup, cost_level,
            tips, time_is_estimate, source_type, status,
            source_url, source_author, source_license, source_changes,
            image_source_url, image_author, image_license
        )
        values (
            NULL, 'Bún bò chay', 'Món nước chay thanh ngọt từ nước hầm cà rốt củ cải trắng, thơm mùi sả và sa tế, ăn kèm nấm, đậu hũ, tàu hũ ky và chả chay.', NULL,
            12, 20, 4, 'de',
            array['sang', 'trua', 'toi']::text[], 'mon_chay', true, 'vua',
            'Hầm kỹ cà rốt và củ cải trắng giúp nước dùng bún bò chay có vị ngọt tự nhiên mà không cần nhiều gia vị. Lưu ý thuần chay: dùng sa tế chay không tôm khô và kiểm tra nhãn chả chay/sườn non chay thuần thực vật.', true, 'wiki', 'published',
            'https://vi.wikibooks.org/wiki/N%E1%BA%A5u_%C4%83n:B%C3%BAn_b%C3%B2_chay', 'Đức Anh (Wikibooks tiếng Việt)', 'CC BY-SA 4.0', 'Sắp xếp thành từng bước chuẩn bị nước dùng, chiên topping và hoàn thành tô bún chay.',
            NULL, NULL, NULL
        )
        returning id into v_recipe_id;

        insert into public.recipe_ingredients (recipe_id, ingredient_id, quantity_text, note, is_optional, position)
        values
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Bún tươi')) limit 1), 'Vừa đủ', 'sợi to hoặc nhỏ tùy ý', false, 1),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Cà rốt')) limit 1), '100 g', NULL, false, 2),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Củ cải trắng')) limit 1), '100 g', NULL, false, 3),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Nấm đông cô')) limit 1), '75 g', 'ngâm nở mềm', false, 4),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Nấm bào ngư')) limit 1), '75 g', 'xé đôi', false, 5),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Đậu hũ')) limit 1), '2 miếng', 'chiên giòn cắt miếng', false, 6),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Tàu hũ ky')) limit 1), '20 g', 'chiên giòn', false, 7),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Sườn non chay')) limit 1), '20 g', 'chiên giòn', false, 8),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Chả chay')) limit 1), '100 g', 'cắt miếng vừa ăn', false, 9),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Sả')) limit 1), 'Vừa đủ', 'cắt khúc, đập dập', false, 10),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Hành tây')) limit 1), '1 củ', 'thái lát mỏng', false, 11),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Ngò gai')) limit 1), 'Vừa đủ', 'cắt nhỏ', false, 12),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Rau muống')) limit 1), 'Vừa đủ', 'bào sợi ăn kèm', true, 13),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Rau quế')) limit 1), 'Vừa đủ', 'ăn kèm', true, 14),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Sa tế chay')) limit 1), 'Vừa đủ', 'chọn loại sa tế chay không chứa tôm khô', false, 15),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Dầu ăn')) limit 1), 'Vừa đủ', NULL, false, 16);

        insert into public.recipe_steps (recipe_id, step_number, title, instruction)
        values
            (v_recipe_id, 1, 'Nấu nước dùng rau củ', 'Hầm cà rốt và củ cải trắng với lượng nước vừa đủ để lấy độ ngọt tự nhiên; ngâm mềm nấm đông cô và xé đôi nấm bào ngư.'),
            (v_recipe_id, 2, 'Chiên giòn nguyên liệu chay', 'Chiên giòn tàu hũ ky, sườn non chay và đậu hũ rồi cắt miếng vừa ăn cùng chả chay.'),
            (v_recipe_id, 3, 'Nấu nước dùng sả thơm', 'Thả sả cắt khúc đập dập vào nồi nước dùng sôi cùng nấm đông cô, nấm bào ngư, đậu hũ và chả chay, nêm gia vị vừa ăn rồi tắt bếp.'),
            (v_recipe_id, 4, 'Trình bày', 'Cho bún và rau sống vào tô, xếp đậu hũ, tàu hũ ky, sườn non chay, chả chay lên trên, chan nước dùng nóng và thêm sa tế, ớt lát.');
    end if;
end $$;

-- [46] Bún xào chay (mon_chay, is_soup=false)
do $$
declare
    v_recipe_id uuid;
begin
    if not exists (select 1 from public.recipes where source_url = 'https://vi.wikibooks.org/wiki/N%E1%BA%A5u_%C4%83n:B%C3%BAn_x%C3%A0o_chay') then
        insert into public.recipes (
            owner_id, title, description, image_url,
            prep_minutes, cook_minutes, servings, difficulty,
            meal_types, dish_type, is_soup, cost_level,
            tips, time_is_estimate, source_type, status,
            source_url, source_author, source_license, source_changes,
            image_source_url, image_author, image_license
        )
        values (
            NULL, 'Bún xào chay', 'Đĩa bún xào chay ngũ sắc bắt mắt với bún gạo xào tơi cùng nấm mèo, cà rốt, bắp cải tím và ớt chuông.', NULL,
            15, 15, 1, 'de',
            array['sang', 'trua', 'toi']::text[], 'mon_chay', false, 'thap',
            'Trộn bún đã chần với chút dầu ăn trước khi xào riêng giúp sợi bún tơi, không dính chảo và không bị nát khi đảo với rau củ.', true, 'wiki', 'published',
            'https://vi.wikibooks.org/wiki/N%E1%BA%A5u_%C4%83n:B%C3%BAn_x%C3%A0o_chay', 'Đức Anh (Wikibooks tiếng Việt)', 'CC BY-SA 4.0', 'Chỉnh lỗi chính tả và tách bước xào bún, xào rau rõ ràng.',
            NULL, NULL, NULL
        )
        returning id into v_recipe_id;

        insert into public.recipe_ingredients (recipe_id, ingredient_id, quantity_text, note, is_optional, position)
        values
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Bún khô')) limit 1), '100 g', NULL, false, 1),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Nấm mèo')) limit 1), '50 g', 'ngâm nở, cắt sợi', false, 2),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Cà rốt')) limit 1), '1 củ nhỏ', 'cắt sợi', false, 3),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Bắp cải tím')) limit 1), '100 g', 'cắt sợi', false, 4),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Ớt chuông')) limit 1), '2 quả', '1 xanh và 1 đỏ cắt sợi', false, 5),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Nước tương')) limit 1), '10 g', NULL, false, 6),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Dầu mè')) limit 1), '5 g', NULL, false, 7),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Hạt nêm chay')) limit 1), '3 g', NULL, false, 8),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Dầu ăn')) limit 1), '30 ml', 'dầu oliu hoặc dầu thực vật', false, 9);

        insert into public.recipe_steps (recipe_id, step_number, title, instruction)
        values
            (v_recipe_id, 1, 'Sơ chế rau củ và bún', 'Rửa sạch và thái sợi bắp cải tím, cà rốt, ớt chuông xanh đỏ và nấm mèo; chần bún khô qua nước sôi rồi xả ráo và trộn chút dầu.'),
            (v_recipe_id, 2, 'Xào săn sợi bún', 'Làm nóng chảo với ít dầu rồi cho bún vào đảo nhanh tay đến khi sợi bún hơi ráo vàng thì trút ra đĩa.'),
            (v_recipe_id, 3, 'Xào rau củ và trộn bún', 'Xào tất cả rau củ thái sợi trên lửa vừa đến khi chín khoảng 80% thì cho bún vào đảo chung, nêm nước tương, dầu mè và hạt nêm chay rồi xào thêm 2–3 phút.');
    end if;
end $$;

-- [47] Hủ tiếu chay (mon_chay, is_soup=true)
do $$
declare
    v_recipe_id uuid;
begin
    if not exists (select 1 from public.recipes where source_url = 'https://vi.wikibooks.org/wiki/N%E1%BA%A5u_%C4%83n:H%E1%BB%A7_ti%E1%BA%BFu_chay') then
        insert into public.recipes (
            owner_id, title, description, image_url,
            prep_minutes, cook_minutes, servings, difficulty,
            meal_types, dish_type, is_soup, cost_level,
            tips, time_is_estimate, source_type, status,
            source_url, source_author, source_license, source_changes,
            image_source_url, image_author, image_license
        )
        values (
            NULL, 'Hủ tiếu chay', 'Hủ tiếu chay thanh đạm với nước dùng nấu từ su hào, cà rốt, củ cải trắng và lê tươi, ăn kèm nấm rơm, đậu hũ và tàu hũ ky.', 'https://thumb.wikimedia.org/wikipedia/commons/thumb/f/f2/Hu_tieu_chay.jpg/1280px-Hu_tieu_chay.jpg',
            15, 50, NULL, 'trung_binh',
            array['sang', 'trua', 'toi']::text[], 'mon_chay', true, 'vua',
            'Thêm trái lê hoặc táo vào nồi hầm rau củ giúp nước dùng chay có vị ngọt dịu tự nhiên; phần hành boa rô dùng cọng xanh hầm nước và phần trắng phi thơm.', true, 'wiki', 'published',
            'https://vi.wikibooks.org/wiki/N%E1%BA%A5u_%C4%83n:H%E1%BB%A7_ti%E1%BA%BFu_chay', 'AmieKim, Iosraia, Đức Anh cùng 1 cộng tác viên ẩn danh (Wikibooks tiếng Việt)', 'CC BY-SA 4.0', 'Chuẩn hóa tên nguyên liệu hành boa rô và loại bỏ phần hành tím nếu ăn chay thuần (chỉ dùng boa rô phi thơm).',
            'https://commons.wikimedia.org/wiki/File:Hu_tieu_chay.jpg', 'Nguyen Thi Quynh Tram', 'CC BY 3.0'
        )
        returning id into v_recipe_id;

        insert into public.recipe_ingredients (recipe_id, ingredient_id, quantity_text, note, is_optional, position)
        values
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Sợi hủ tiếu')) limit 1), '1 gói', 'hủ tiếu khô', false, 1),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Su hào')) limit 1), '1 củ', NULL, false, 2),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Cà rốt')) limit 1), '4–5 củ', '2 củ nấu nước dùng, còn lại thái xéo', false, 3),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Củ cải trắng')) limit 1), '1 củ nhỏ', NULL, false, 4),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Lê')) limit 1), '2 quả nhỏ', 'hoặc táo để tạo ngọt nước dùng', false, 5),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Hành boa rô')) limit 1), '1 cây', 'lá xanh nấu nước dùng, thân trắng phi thơm', false, 6),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Nấm rơm')) limit 1), '200 g', 'hoặc nấm đông cô', false, 7),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Đậu hũ')) limit 1), 'Vừa đủ', 'chiên vàng thái mỏng', false, 8),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Tàu hũ ky')) limit 1), '1–2 lá', 'chiên vàng', false, 9),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Chả chay')) limit 1), 'Vừa đủ', 'chọn chả lụa chay thuần thực vật', true, 10),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Giá đỗ')) limit 1), 'Vừa đủ', 'ăn kèm', true, 11),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Hẹ')) limit 1), 'Vừa đủ', 'ăn kèm', true, 12),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Đường phèn')) limit 1), '1 cục nhỏ', NULL, false, 13),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Muối')) limit 1), 'Vừa đủ', NULL, false, 14),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Hạt nêm chay')) limit 1), 'Vừa đủ', NULL, false, 15),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Dầu ăn')) limit 1), 'Vừa đủ', NULL, false, 16);

        insert into public.recipe_steps (recipe_id, step_number, title, instruction)
        values
            (v_recipe_id, 1, 'Hầm nước dùng rau củ', 'Nấu sôi nước với cà rốt, củ cải trắng, su hào, lê và phần lá xanh hành boa rô cùng muối, đường phèn; hạ nhỏ lửa hầm 30–45 phút rồi vớt bỏ xác rau củ và nêm hạt nêm chay.'),
            (v_recipe_id, 2, 'Chiên đậu hũ và tàu hũ ky', 'Chiên vàng đậu hũ rồi thái mỏng; chiên giòn tàu hũ ky; chần nấm rơm với chút muối cho sạch mùi rồi thả vào nồi nước dùng cùng cà rốt thái xéo nấu thêm 10 phút.'),
            (v_recipe_id, 3, 'Phi thơm boa rô và trình bày', 'Phi vàng phần thân trắng hành boa rô cho vào nồi nước dùng; trụng hủ tiếu ra tô, xếp đậu hũ, chả chay, bẻ vụn tàu hũ ky lên trên rồi chan nước dùng nóng, ăn kèm giá hẹ.');
    end if;
end $$;

-- [48] Chả giò chay (mon_chay, is_soup=false)
do $$
declare
    v_recipe_id uuid;
begin
    if not exists (select 1 from public.recipes where source_url = 'https://vi.wikibooks.org/wiki/N%E1%BA%A5u_%C4%83n:Ch%E1%BA%A3_gi%C3%B2_chay') then
        insert into public.recipes (
            owner_id, title, description, image_url,
            prep_minutes, cook_minutes, servings, difficulty,
            meal_types, dish_type, is_soup, cost_level,
            tips, time_is_estimate, source_type, status,
            source_url, source_author, source_license, source_changes,
            image_source_url, image_author, image_license
        )
        values (
            NULL, 'Chả giò chay', 'Chả giò chay giòn rụm bọc nhân đậu xanh hấp nhuyễn trộn đậu hũ, củ sắn, cà rốt, khoai tây, nấm mèo và miến.', 'https://thumb.wikimedia.org/wikipedia/commons/thumb/0/00/Chagiochay.JPG/1280px-Chagiochay.JPG',
            60, 20, NULL, 'trung_binh',
            array['trua', 'toi']::text[], 'mon_chay', false, 'vua',
            'Ướp củ sắn, cà rốt và khoai tây với muối rồi vắt thật ráo nước trước khi trộn nhân để chả giò chiên xong giữ được độ giòn lâu. Dùng bột năng kết dính thay trứng để giữ món hoàn toàn thuần chay.', true, 'wiki', 'published',
            'https://vi.wikibooks.org/wiki/N%E1%BA%A5u_%C4%83n:Ch%E1%BA%A3_gi%C3%B2_chay', 'Tuyenduong97, AmieKim, Iosraia, Đức Anh (Wikibooks tiếng Việt)', 'CC BY-SA 4.0', 'Thay thuật ngữ tiếng Đức sang tiếng Việt tự nhiên và sắp xếp rõ các bước chuẩn bị nhân, cuốn và chiên.',
            'https://commons.wikimedia.org/wiki/File:Chagiochay.JPG', 'Nguyen Thi Quynh Tram', 'CC BY 3.0'
        )
        returning id into v_recipe_id;

        insert into public.recipe_ingredients (recipe_id, ingredient_id, quantity_text, note, is_optional, position)
        values
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Bánh tráng')) limit 1), 'Vừa đủ', 'loại cuốn chả giò', false, 1),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Đậu hũ')) limit 1), '1 miếng', 'chiên vàng thái sợi', false, 2),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Đậu xanh')) limit 1), '50 g', 'đậu xanh cà ngâm qua đêm', false, 3),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Củ sắn')) limit 1), '1/2 chén', 'cắt sợi', false, 4),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Cà rốt')) limit 1), '1/2 chén', 'cắt sợi', false, 5),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Khoai tây')) limit 1), '1 củ', 'cắt sợi', false, 6),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Miến')) limit 1), '2–3 lọn', 'ngâm nở cắt ngắn', false, 7),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Nấm mèo')) limit 1), '3–4 tai', 'ngâm nở thái sợi hoặc hạt lựu', false, 8),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Bột năng')) limit 1), '1/2–1 muỗng canh', 'tạo kết dính nhân', false, 9),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Dầu hào chay')) limit 1), '1 muỗng canh', NULL, false, 10),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Hạt nêm chay')) limit 1), '1/2 muỗng cà phê', NULL, false, 11),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Dầu mè')) limit 1), '1/2 muỗng cà phê', NULL, false, 12),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Muối')) limit 1), '2 muỗng cà phê', NULL, false, 13),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Đường')) limit 1), '1 ít', NULL, false, 14),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Dầu ăn')) limit 1), 'Vừa đủ', 'chiên ngập dầu', false, 15),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Nước mắm chay')) limit 1), 'Vừa đủ', 'chấm kèm', true, 16);

        insert into public.recipe_steps (recipe_id, step_number, title, instruction)
        values
            (v_recipe_id, 1, 'Sơ chế đậu hũ và đậu xanh', 'Chiên vàng đều 4 mặt đậu hũ, thấm bớt dầu rồi thái sợi mỏng; hấp chín đậu xanh cà rồi tán hoặc xay nhuyễn.'),
            (v_recipe_id, 2, 'Làm ráo rau củ', 'Trộn củ sắn, cà rốt và khoai tây cắt sợi với 1 muỗng cà phê muối, để 15–20 phút cho ra bớt nước rồi vắt thật ráo.'),
            (v_recipe_id, 3, 'Trộn nhân và ướp lạnh', 'Trộn đều đậu hũ, đậu xanh, rau củ, nấm mèo và miến cùng muối, dầu hào chay, hạt nêm chay, đường, dầu mè và bột năng; để ngăn mát tủ lạnh khoảng 30 phút cho nhân định hình.'),
            (v_recipe_id, 4, 'Cuốn và chiên giòn', 'Đặt nhân vào bánh tráng cuốn chặt tay, dán mép bằng chút bột pha nước rồi chiên vàng giòn trong dầu nóng, dùng kèm nước mắm chay.');
    end if;
end $$;

-- [49] Nấm kho tiêu chay (mon_chay, is_soup=false)
do $$
declare
    v_recipe_id uuid;
begin
    if not exists (select 1 from public.recipes where source_url = 'https://vi.wikibooks.org/wiki/N%E1%BA%A5u_%C4%83n:N%E1%BA%A5m_kho_ti%C3%AAu_chay') then
        insert into public.recipes (
            owner_id, title, description, image_url,
            prep_minutes, cook_minutes, servings, difficulty,
            meal_types, dish_type, is_soup, cost_level,
            tips, time_is_estimate, source_type, status,
            source_url, source_author, source_license, source_changes,
            image_source_url, image_author, image_license
        )
        values (
            NULL, 'Nấm kho tiêu chay', 'Món kho chay đưa cơm với nấm rơm, nấm đông cô và mì căn kho sánh trong nước đường thắng, nước tương và tiêu xanh cay thơm.', NULL,
            10, 20, 2, 'trung_binh',
            array['trua', 'toi']::text[], 'mon_chay', false, 'vua',
            'Thắng đường lên màu cánh gián trước khi phi hành boa rô giúp nồi nấm kho có màu nâu óng đẹp mắt và mùi thơm hấp dẫn.', true, 'wiki', 'published',
            'https://vi.wikibooks.org/wiki/N%E1%BA%A5u_%C4%83n:N%E1%BA%A5m_kho_ti%C3%AAu_chay', 'NewUniverse (Wikibooks tiếng Việt)', 'CC BY-SA 4.0', 'Gom rõ gia vị kho, thắng màu và bước kho liu riu thành 3 bước mạch lạc.',
            NULL, NULL, NULL
        )
        returning id into v_recipe_id;

        insert into public.recipe_ingredients (recipe_id, ingredient_id, quantity_text, note, is_optional, position)
        values
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Nấm rơm')) limit 1), '100 g', NULL, false, 1),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Nấm đông cô')) limit 1), '100 g', NULL, false, 2),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Mì căn')) limit 1), '100 g', 'cắt miếng vừa ăn', false, 3),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Tiêu xanh')) limit 1), '3 nhánh', 'một phần đập dập, còn lại để nguyên nhánh', false, 4),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Hành boa rô')) limit 1), '20 g', 'băm nhuyễn', false, 5),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Ớt')) limit 1), '5 quả', 'cộng 5 g ớt băm', false, 6),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Nước mắm chay')) limit 1), '20 ml', NULL, false, 7),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Nước tương')) limit 1), '20 ml', NULL, false, 8),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Hạt nêm chay')) limit 1), '10 g', NULL, false, 9),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Đường')) limit 1), '40 g + 1 muỗng canh', NULL, false, 10),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Tiêu')) limit 1), '3 g', 'tiêu xay', false, 11),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Dầu ăn')) limit 1), '2 muỗng canh', 'dầu oliu hoặc dầu thực vật', false, 12);

        insert into public.recipe_steps (recipe_id, step_number, title, instruction)
        values
            (v_recipe_id, 1, 'Pha sốt kho tiêu', 'Khuấy tan trong chén hỗn hợp gồm 40 g đường, 20 ml nước tương, 20 ml nước mắm chay, 10 g hạt nêm chay, tiêu xanh đập dập, ớt băm và tiêu xay.'),
            (v_recipe_id, 2, 'Thắng đường và phi boa rô', 'Làm nóng 2 muỗng canh dầu ăn, cho 1 muỗng canh đường vào khuấy tan đến khi ngả màu vàng caramel thì phi thơm hành boa rô băm rồi đổ chén sốt vào đun sôi.'),
            (v_recipe_id, 3, 'Kho nấm và mì căn', 'Cho mì căn, nấm rơm, nấm đông cô cùng 80 ml nước vào đảo nhẹ, xếp tiêu xanh và ớt trái lên mặt, kho liu riu 15–20 phút đến khi nước kho sánh lại rồi dùng nóng.');
    end if;
end $$;

-- [50] Cao lầu chay (mon_chay, is_soup=false)
do $$
declare
    v_recipe_id uuid;
begin
    if not exists (select 1 from public.recipes where source_url = 'https://vi.wikibooks.org/wiki/N%E1%BA%A5u_%C4%83n:Cao_l%E1%BA%A7u_chay') then
        insert into public.recipes (
            owner_id, title, description, image_url,
            prep_minutes, cook_minutes, servings, difficulty,
            meal_types, dish_type, is_soup, cost_level,
            tips, time_is_estimate, source_type, status,
            source_url, source_author, source_license, source_changes,
            image_source_url, image_author, image_license
        )
        values (
            NULL, 'Cao lầu chay', 'Phiên bản chay của đặc sản Hội An với sợi cao lầu hấp nóng ăn cùng đậu hũ, tàu hũ ky rim ngũ vị, nấm xào và hoành thánh giòn.', NULL,
            75, 20, 4, 'trung_binh',
            array['trua', 'toi']::text[], 'mon_chay', false, 'vua',
            'Ngâm hành ớt với giấm, đường và nước theo tỷ lệ 1:2:2 khoảng 4 giờ trước bữa ăn để làm đồ chua ăn kèm đúng vị. Lưu ý thuần chay: chọn vỏ hoành thánh chay không trứng, sa tế chay không tôm khô và chả chay thuần thực vật.', true, 'wiki', 'published',
            'https://vi.wikibooks.org/wiki/N%E1%BA%A5u_%C4%83n:Cao_l%E1%BA%A7u_chay', 'Đức Anh (Wikibooks tiếng Việt)', 'CC BY-SA 4.0', 'Chuẩn hóa tên đậu hũ, tàu hũ ky và hành boa rô từ văn bản gốc.',
            NULL, NULL, NULL
        )
        returning id into v_recipe_id;

        insert into public.recipe_ingredients (recipe_id, ingredient_id, quantity_text, note, is_optional, position)
        values
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Sợi cao lầu')) limit 1), '1 kg', 'cao lầu tươi', false, 1),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Đậu hũ')) limit 1), '1 miếng lớn', 'cắt lát mỏng, chiên vàng', false, 2),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Tàu hũ ky')) limit 1), '100 g', 'phù trúc tươi chiên sơ', false, 3),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Chả chay')) limit 1), 'Vừa đủ', 'chọn chả lụa chay thuần thực vật', true, 4),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Nấm rơm')) limit 1), '100 g', NULL, false, 5),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Nấm bào ngư')) limit 1), '100 g', NULL, false, 6),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Hoành thánh')) limit 1), '100 g', 'vỏ hoành thánh chay không trứng, cắt miếng chiên giòn', false, 7),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Giá đỗ')) limit 1), '200 g', 'chần nước sôi', false, 8),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Hành boa rô')) limit 1), '1 nhánh', 'cắt nhỏ', false, 9),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Xà lách')) limit 1), 'Vừa đủ', 'ăn kèm cùng rau đắng, rau quế', false, 10),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Ngò rí')) limit 1), 'Vừa đủ', NULL, false, 11),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Ngũ vị hương')) limit 1), '1 gói', NULL, false, 12),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Nước tương')) limit 1), '5 muỗng', NULL, false, 13),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Hạt nêm chay')) limit 1), '2 muỗng', NULL, false, 14),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Tiêu')) limit 1), '1 muỗng', NULL, false, 15),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Đường')) limit 1), '1 muỗng', NULL, false, 16),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Giấm')) limit 1), 'Vừa đủ', 'ngâm hành ớt chua', true, 17),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Ớt')) limit 1), '1 quả', NULL, false, 18),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Sa tế chay')) limit 1), 'Vừa đủ', 'sa tế chay dùng kèm', true, 19),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Dầu ăn')) limit 1), 'Vừa đủ', NULL, false, 20);

        insert into public.recipe_steps (recipe_id, step_number, title, instruction)
        values
            (v_recipe_id, 1, 'Chiên và ướp đậu hũ, tàu hũ ky', 'Chiên vàng đậu hũ lát và tàu hũ ky tươi rồi ướp khoảng 1 giờ với 1/3 gói ngũ vị hương, 2 muỗng nước tương, 2 muỗng hạt nêm chay, tiêu và đầu hành boa rô.'),
            (v_recipe_id, 2, 'Rim nhân và nấu nước nấm', 'Phi thơm boa rô rồi cho đậu hũ, tàu hũ ky đã ướp và chả chay vào rim thấm rồi gắp ra; tiếp tục xào nấm bào ngư và nấm rơm trên chảo đó, thêm 2 chén nước, ngũ vị hương, nước tương, đường đun sôi và rắc lá boa rô.'),
            (v_recipe_id, 3, 'Chiên hoành thánh và hấp sợi cao lầu', 'Chiên vàng hoành thánh; chần giá đỗ; tách rời sợi cao lầu rồi hấp nóng khoảng 5 phút.'),
            (v_recipe_id, 4, 'Trình bày', 'Cho cao lầu vào tô cùng giá chần, rau sống, đậu hũ, tàu hũ ky, nấm và nước sốt, rắc hoành thánh chiên và ăn kèm sa tế, hành ớt ngâm chua.');
    end if;
end $$;

commit;

-- ----------------------------------------------------------------------------
-- BATCH 6: Công thức 51–60 (10 món)
-- ----------------------------------------------------------------------------
begin;

-- [51] Gỏi bưởi chay (mon_chay, is_soup=false)
do $$
declare
    v_recipe_id uuid;
begin
    if not exists (select 1 from public.recipes where source_url = 'https://vi.wikibooks.org/wiki/N%E1%BA%A5u_%C4%83n:G%E1%BB%8Fi_b%C6%B0%E1%BB%9Fi_chay') then
        insert into public.recipes (
            owner_id, title, description, image_url,
            prep_minutes, cook_minutes, servings, difficulty,
            meal_types, dish_type, is_soup, cost_level,
            tips, time_is_estimate, source_type, status,
            source_url, source_author, source_license, source_changes,
            image_source_url, image_author, image_license
        )
        values (
            NULL, 'Gỏi bưởi chay', 'Món gỏi thanh mát kết hợp múi bưởi mọng nước với tàu hũ ky chiên giòn, mì căn xào, chả chay và nước trộn chua ngọt.', NULL,
            NULL, NULL, NULL, 'de',
            array['trua', 'toi']::text[], 'mon_chay', false, 'vua',
            'Trộn gỏi ngay trước khi dọn ăn để tàu hũ ky giữ được độ giòn và múi bưởi không bị ra nước.', false, 'wiki', 'published',
            'https://vi.wikibooks.org/wiki/N%E1%BA%A5u_%C4%83n:G%E1%BB%8Fi_b%C6%B0%E1%BB%9Fi_chay', 'Đức Anh cùng 1 cộng tác viên ẩn danh (Wikibooks tiếng Việt)', 'CC BY-SA 4.0', 'Tách rõ nguyên liệu và các bước chế biến từng thành phần trước khi trộn gỏi.',
            NULL, NULL, NULL
        )
        returning id into v_recipe_id;

        insert into public.recipe_ingredients (recipe_id, ingredient_id, quantity_text, note, is_optional, position)
        values
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Bưởi')) limit 1), '1 quả', 'bóc vỏ, tách múi', false, 1),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Tàu hũ ky')) limit 1), '1 lá', 'tàu hũ ky non', false, 2),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Mì căn')) limit 1), '1 cây', 'xé nhỏ', false, 3),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Chả chay')) limit 1), '1 cây', 'chọn chả lụa chay thuần thực vật', false, 4),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Hành boa rô')) limit 1), '1 cây', 'tỏi tây thái nhỏ phi vàng', false, 5),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Kiệu chua')) limit 1), 'Vừa đủ', 'tước mỏng', false, 6),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Chanh')) limit 1), 'Vừa đủ', 'vắt lấy nước cốt', false, 7),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Ớt')) limit 1), 'Vừa đủ', 'thái sợi', false, 8),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Ngò rí')) limit 1), 'Vừa đủ', 'thái nhỏ', false, 9),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Nước tương')) limit 1), 'Vừa đủ', 'pha ớt chấm kèm', true, 10),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Muối')) limit 1), 'Vừa đủ', NULL, false, 11),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Tiêu')) limit 1), 'Vừa đủ', NULL, false, 12),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Đường')) limit 1), 'Vừa đủ', NULL, false, 13),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Dầu ăn')) limit 1), 'Vừa đủ', NULL, false, 14);

        insert into public.recipe_steps (recipe_id, step_number, title, instruction)
        values
            (v_recipe_id, 1, 'Chế biến tàu hũ ky, mì căn và boa rô', 'Chiên vàng tàu hũ ky rồi thái sợi; ướp mì căn với chút muối, tiêu, đường rồi xào săn; phi vàng hành boa rô thái nhỏ.'),
            (v_recipe_id, 2, 'Pha nước trộn và trộn gỏi', 'Khuấy tan nước cốt chanh với đường, muối và tiêu cho vừa vị chua ngọt; trộn đều múi bưởi cùng tàu hũ ky, mì căn, chả chay, boa rô phi, kiệu chua, ớt và ngò rí, dọn ra đĩa kèm nước tương ớt.');
    end if;
end $$;

-- [52] Bánh mì Việt Nam (khac, is_soup=false)
do $$
declare
    v_recipe_id uuid;
begin
    if not exists (select 1 from public.recipes where source_url = 'https://en.wikibooks.org/wiki/Cookbook:B%C3%A1nh_M%C3%AC') then
        insert into public.recipes (
            owner_id, title, description, image_url,
            prep_minutes, cook_minutes, servings, difficulty,
            meal_types, dish_type, is_soup, cost_level,
            tips, time_is_estimate, source_type, status,
            source_url, source_author, source_license, source_changes,
            image_source_url, image_author, image_license
        )
        values (
            NULL, 'Bánh mì Việt Nam', 'Ổ bánh mì giòn rụm kẹp đồ chua cà rốt củ cải ngâm giấm, dưa leo, ngò rí, ớt và các loại nhân thịt, pa tê tùy chọn.', 'https://thumb.wikimedia.org/wikipedia/commons/thumb/b/b6/Banh_Mi%2C_Eden_Center.jpg/1280px-Banh_Mi%2C_Eden_Center.jpg',
            12, 3, 1, 'de',
            array['sang', 'trua', 'toi']::text[], 'khac', false, 'thap',
            'Làm đồ chua cà rốt củ cải trước ít nhất một ngày và bảo quản trong ngăn mát để vị chua ngọt thấm đều.', true, 'wiki', 'published',
            'https://en.wikibooks.org/wiki/Cookbook:B%C3%A1nh_M%C3%AC', 'MarcGarver, JackPotte, Atcovi, Koavf, Az1568, Austncorp, Gentgeen, Kayau và 20 thành viên khác cùng 18 cộng tác viên ẩn danh (Wikibooks Cookbook)', 'CC BY-SA 4.0', 'Dịch sang tiếng Việt, phân biệt rõ thành phần nền và nhân kẹp tùy chọn theo đúng cấu trúc Yumie.',
            'https://commons.wikimedia.org/wiki/File:Banh_Mi,_Eden_Center.jpg', 'Flickr user: freshcrackedpepper https://www.flickr.com/people/24997828@N06/', 'CC BY 2.0'
        )
        returning id into v_recipe_id;

        insert into public.recipe_ingredients (recipe_id, ingredient_id, quantity_text, note, is_optional, position)
        values
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Bánh mì')) limit 1), '1 ổ', 'vỏ giòn, ruột mềm', false, 1),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Cà rốt')) limit 1), 'Vừa đủ', 'thái sợi làm đồ chua', false, 2),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Củ cải trắng')) limit 1), 'Vừa đủ', 'thái sợi làm đồ chua', false, 3),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Dưa leo')) limit 1), 'Vừa đủ', 'thái lát dài', false, 4),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Ngò rí')) limit 1), 'Vừa đủ', NULL, false, 5),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Ớt')) limit 1), 'Vừa đủ', 'thái lát mỏng', false, 6),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Giấm')) limit 1), 'Vừa đủ', 'nước ngâm đồ chua', false, 7),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Đường')) limit 1), 'Vừa đủ', NULL, false, 8),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Muối')) limit 1), 'Vừa đủ', NULL, false, 9),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Pa tê')) limit 1), 'Vừa đủ', 'tùy chọn nhân mặn', true, 10),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Chả lụa')) limit 1), 'Vừa đủ', 'tùy chọn nhân mặn', true, 11),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Thịt xá xíu')) limit 1), 'Vừa đủ', 'hoặc thịt nướng tùy chọn', true, 12),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Nước tương')) limit 1), 'Vừa đủ', 'hoặc sốt mayonnaise pha tương ớt', true, 13);

        insert into public.recipe_steps (recipe_id, step_number, title, instruction)
        values
            (v_recipe_id, 1, 'Làm đồ chua cà rốt củ cải', 'Xóc nhẹ cà rốt và củ cải thái sợi với chút muối để 5 phút rồi xả sạch; đun sôi hỗn hợp nước, giấm và đường theo tỷ lệ bằng nhau, để nguội rồi đổ ngập rau củ và bảo quản lạnh.'),
            (v_recipe_id, 2, 'Sơ chế bánh mì và nhân kẹp', 'Xẻ dọc một bên ổ bánh mì (có thể nướng giòn lại nếu thích) và chuẩn bị dưa leo, ngò rí, ớt lát cùng các loại nhân như pa tê, chả lụa hoặc thịt nướng.'),
            (v_recipe_id, 3, 'Kẹp bánh và thưởng thức', 'Phết pa tê hoặc sốt lên hai mặt ruột bánh, lần lượt xếp nhân thịt, đồ chua vắt ráo, dưa leo, ngò rí và ớt rồi dùng ngay.');
    end if;
end $$;

-- [53] Bánh mì bò kho (khac, is_soup=false)
do $$
declare
    v_recipe_id uuid;
begin
    if not exists (select 1 from public.recipes where source_url = 'https://vi.wikibooks.org/wiki/N%E1%BA%A5u_%C4%83n:B%C3%A1nh_m%C3%AC_b%C3%B2_kho') then
        insert into public.recipes (
            owner_id, title, description, image_url,
            prep_minutes, cook_minutes, servings, difficulty,
            meal_types, dish_type, is_soup, cost_level,
            tips, time_is_estimate, source_type, status,
            source_url, source_author, source_license, source_changes,
            image_source_url, image_author, image_license
        )
        values (
            NULL, 'Bánh mì bò kho', 'Thịt bò gân hầm mềm thơm hương sả, hoa hồi, quế hồi và gia vị bò kho sánh nhẹ, ăn kèm bánh mì giòn và muối tiêu chanh.', 'https://upload.wikimedia.org/wikipedia/commons/9/9a/Banh_mi_bo_kho.png',
            35, 50, 2, 'trung_binh',
            array['sang', 'trua', 'toi']::text[], 'khac', false, 'cao',
            'Chọn phần thịt nạm hoặc bắp bò có lẫn gân để sau khi hầm thịt mềm béo mà không bị khô.', true, 'wiki', 'published',
            'https://vi.wikibooks.org/wiki/N%E1%BA%A5u_%C4%83n:B%C3%A1nh_m%C3%AC_b%C3%B2_kho', 'KhangXYZ cùng 2 cộng tác viên ẩn danh (Wikibooks tiếng Việt)', 'CC BY-SA 4.0', 'Biên tập lại các bước ướp bò, xào săn và hầm cùng cà rốt tạo độ sánh.',
            'https://commons.wikimedia.org/wiki/File:Banh_mi_bo_kho.png', 'Nguyen Thi Quynh Tram', 'CC BY 3.0'
        )
        returning id into v_recipe_id;

        insert into public.recipe_ingredients (recipe_id, ingredient_id, quantity_text, note, is_optional, position)
        values
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Nạm bò')) limit 1), '500 g', 'thịt bò có gân, thái khối 3 cm', false, 1),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Bánh mì')) limit 1), '2 ổ', 'ăn kèm', false, 2),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Cà rốt')) limit 1), '2 củ', 'gọt vỏ, cắt khúc', false, 3),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Sả')) limit 1), '3–4 khúc', 'đập dập', false, 4),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Hoa hồi')) limit 1), '3 cánh', 'nướng sơ', false, 5),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Gừng')) limit 1), '1/2 củ', 'đập dập', false, 6),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Tỏi')) limit 1), '3 tép', 'băm nhuyễn', false, 7),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Bột gia vị bò kho')) limit 1), '1/2 gói', NULL, false, 8),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Tương cà')) limit 1), '2 muỗng cà phê', NULL, false, 9),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Rượu trắng')) limit 1), '1 muỗng canh', 'hoặc rượu ngũ vị', false, 10),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Bột năng')) limit 1), '1 muỗng canh', NULL, false, 11),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Muối')) limit 1), 'Vừa đủ', NULL, false, 12),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Hạt nêm')) limit 1), 'Vừa đủ', NULL, false, 13),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Đường')) limit 1), 'Vừa đủ', NULL, false, 14),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Tiêu')) limit 1), 'Vừa đủ', NULL, false, 15),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Dầu ăn')) limit 1), '2 muỗng canh', NULL, false, 16);

        insert into public.recipe_steps (recipe_id, step_number, title, instruction)
        values
            (v_recipe_id, 1, 'Sơ chế và ướp thịt bò', 'Thái thịt bò khối vuông dày 1–2 cm, ướp khoảng 30 phút với một nửa tỏi băm, 1/2 gói bột gia vị bò kho, rượu, muối, đường, hạt nêm và tiêu.'),
            (v_recipe_id, 2, 'Xào săn thịt bò', 'Nướng sơ hoa hồi; làm nóng dầu ăn phi vàng phần tỏi còn lại rồi cho hoa hồi và thịt bò vào đảo săn.'),
            (v_recipe_id, 3, 'Hầm bò với cà rốt', 'Chuyển thịt vào nồi đổ ngập nước cùng sả và gừng đập dập hầm lửa nhỏ 20 phút, tiếp tục cho cà rốt vào hầm thêm khoảng 25 phút đến khi thịt và cà rốt mềm; thêm tương cà và nêm vừa miệng.'),
            (v_recipe_id, 4, 'Tạo độ sánh và thưởng thức', 'Hòa bột năng với nửa chén nước rồi chế từ từ vào nồi bò kho đang sôi cho sánh nhẹ; múc ra tô dùng nóng với bánh mì giòn.');
    end if;
end $$;

-- [54] Bánh mì chảo (khac, is_soup=false)
do $$
declare
    v_recipe_id uuid;
begin
    if not exists (select 1 from public.recipes where source_url = 'https://vi.wikibooks.org/wiki/N%E1%BA%A5u_%C4%83n:B%C3%A1nh_m%C3%AC_ch%E1%BA%A3o') then
        insert into public.recipes (
            owner_id, title, description, image_url,
            prep_minutes, cook_minutes, servings, difficulty,
            meal_types, dish_type, is_soup, cost_level,
            tips, time_is_estimate, source_type, status,
            source_url, source_author, source_license, source_changes,
            image_source_url, image_author, image_license
        )
        values (
            NULL, 'Bánh mì chảo', 'Phần ăn sáng đầy đặn trong chảo nóng gồm trứng ốp la, xúc xích chiên, pa tê và nước sốt cà chua sánh đậm, ăn kèm bánh mì.', 'https://thumb.wikimedia.org/wikipedia/commons/thumb/4/4d/M%E1%BB%99t_ph%E1%BA%A7n_b%C3%A1nh_m%C3%AC_ch%E1%BA%A3o_v%E1%BB%9Bi_tr%E1%BB%A9ng_v%C3%A0_ch%E1%BA%A3_%2838657217774%29.jpg/1280px-M%E1%BB%99t_ph%E1%BA%A7n_b%C3%A1nh_m%C3%AC_ch%E1%BA%A3o_v%E1%BB%9Bi_tr%E1%BB%A9ng_v%C3%A0_ch%E1%BA%A3_%2838657217774%29.jpg',
            15, 15, 1, 'de',
            array['sang', 'trua']::text[], 'khac', false, 'vua',
            'Khứa vài đường chéo trên thân xúc xích trước khi rán để nhanh chín và thấm sốt; dùng chảo gang giúp giữ nóng lâu hơn.', true, 'wiki', 'published',
            'https://vi.wikibooks.org/wiki/N%E1%BA%A5u_%C4%83n:B%C3%A1nh_m%C3%AC_ch%E1%BA%A3o', 'Nguyenhai314 (Wikibooks tiếng Việt)', 'CC BY-SA 4.0', 'Lược bỏ phần văn quảng bá và chuẩn hóa các bước làm sốt cà và áp chảo.',
            'https://commons.wikimedia.org/wiki/File:M%E1%BB%99t_ph%E1%BA%A7n_b%C3%A1nh_m%C3%AC_ch%E1%BA%A3o_v%E1%BB%9Bi_tr%E1%BB%A9ng_v%C3%A0_ch%E1%BA%A3_(38657217774).jpg', 'Vinnie Cartabiano', 'CC BY 2.0'
        )
        returning id into v_recipe_id;

        insert into public.recipe_ingredients (recipe_id, ingredient_id, quantity_text, note, is_optional, position)
        values
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Bánh mì')) limit 1), '1–2 ổ', NULL, false, 1),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Trứng gà')) limit 1), '1 quả', NULL, false, 2),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Xúc xích')) limit 1), '1 cái', 'khứa đường chéo trên thân', false, 3),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Pa tê')) limit 1), '50 g', NULL, false, 4),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Cà chua')) limit 1), '2 quả', '1 phần cắt hạt lựu, 1 phần cắt khoanh', false, 5),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Hành tây')) limit 1), '1 củ', '1 phần cắt hạt lựu, 1 phần cắt khoanh', false, 6),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Dưa leo')) limit 1), '1 quả', 'ăn kèm', true, 7),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Xà lách')) limit 1), '100 g', 'ăn kèm', true, 8),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Tỏi')) limit 1), '1 muỗng cà phê', 'băm nhỏ', false, 9),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Tương ớt')) limit 1), '1 ít', NULL, false, 10),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Hạt nêm')) limit 1), 'Vừa đủ', NULL, false, 11),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Đường')) limit 1), 'Vừa đủ', NULL, false, 12),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Tiêu')) limit 1), 'Vừa đủ', NULL, false, 13),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Ngò rí')) limit 1), '1 ít', 'trang trí', true, 14),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Dầu ăn')) limit 1), 'Vừa đủ', NULL, false, 15);

        insert into public.recipe_steps (recipe_id, step_number, title, instruction)
        values
            (v_recipe_id, 1, 'Sơ chế nguyên liệu', 'Rửa sạch rau củ; chia đôi cà chua và hành tây thành một nửa cắt khoanh và một nửa cắt hạt lựu để nấu sốt; khứa nhẹ vài đường trên xúc xích.'),
            (v_recipe_id, 2, 'Rán xúc xích và trứng ốp la', 'Rán vàng đều xúc xích với chút dầu ăn, sau đó ốp la trứng gà đến độ chín mong muốn rồi gắp riêng.'),
            (v_recipe_id, 3, 'Nấu sốt cà chua và hoàn thiện', 'Phi thơm tỏi với hành tây cắt hạt lựu rồi xào nhuyễn cà chua hạt lựu, thêm chút tương ớt, nước và nêm hạt nêm, đường; xếp xúc xích, trứng, pa tê, cà chua và hành tây khoanh vào chảo sốt, rắc tiêu và dùng nóng với bánh mì.');
    end if;
end $$;

-- [55] Bánh xèo (khac, is_soup=false)
do $$
declare
    v_recipe_id uuid;
begin
    if not exists (select 1 from public.recipes where source_url = 'https://vi.wikibooks.org/wiki/N%E1%BA%A5u_%C4%83n:B%C3%A1nh_x%C3%A8o') then
        insert into public.recipes (
            owner_id, title, description, image_url,
            prep_minutes, cook_minutes, servings, difficulty,
            meal_types, dish_type, is_soup, cost_level,
            tips, time_is_estimate, source_type, status,
            source_url, source_author, source_license, source_changes,
            image_source_url, image_author, image_license
        )
        values (
            NULL, 'Bánh xèo', 'Bánh xèo giòn rụm pha từ bột gạo, bột năng, trứng gà, bột nghệ và nước cốt dừa, kẹp nhân tôm, thịt ba chỉ và giá đỗ.', 'https://thumb.wikimedia.org/wikipedia/commons/thumb/e/e5/B%C3%A1nh_x%C3%A8o_1.jpg/1280px-B%C3%A1nh_x%C3%A8o_1.jpg',
            35, 20, NULL, 'trung_binh',
            array['trua', 'toi']::text[], 'khac', false, 'vua',
            'Để bột nghỉ khoảng 30 phút sau khi pha giúp bột nở đều và khi đổ bánh dễ tạo viền giòn.', true, 'wiki', 'published',
            'https://vi.wikibooks.org/wiki/N%E1%BA%A5u_%C4%83n:B%C3%A1nh_x%C3%A8o', 'KhangXYZ cùng 3 cộng tác viên ẩn danh (Wikibooks tiếng Việt)', 'CC BY-SA 4.0', 'Chuẩn hóa chính tả và tách rõ 3 bước pha bột, làm nhân và đổ bánh từ nguồn Wikibooks.',
            'https://commons.wikimedia.org/wiki/File:B%C3%A1nh_x%C3%A8o_1.jpg', 'Kent Wang from Austin, TX', 'CC BY-SA 2.0'
        )
        returning id into v_recipe_id;

        insert into public.recipe_ingredients (recipe_id, ingredient_id, quantity_text, note, is_optional, position)
        values
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Bột gạo')) limit 1), '400 g', NULL, false, 1),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Bột năng')) limit 1), '500 g', NULL, false, 2),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Trứng gà')) limit 1), '3 quả', NULL, false, 3),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Nước cốt dừa')) limit 1), '30 g', 'hoặc dừa bào khô', false, 4),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Bột nghệ')) limit 1), '1 ít', 'xào với dầu ăn tạo màu', false, 5),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Thịt ba chỉ')) limit 1), 'Vừa đủ', 'luộc chín thái mỏng', false, 6),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Tôm tươi')) limit 1), 'Vừa đủ', 'xào sơ', false, 7),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Giá đỗ')) limit 1), 'Vừa đủ', NULL, false, 8),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Hành lá')) limit 1), 'Vừa đủ', 'thái nhỏ pha vào bột', false, 9),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Xà lách')) limit 1), 'Vừa đủ', 'ăn kèm', false, 10),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Rau quế')) limit 1), 'Vừa đủ', 'rau thơm ăn kèm', false, 11),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Nước mắm')) limit 1), 'Vừa đủ', 'pha giấm ớt chấm kèm', false, 12),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Đường')) limit 1), '30 g', NULL, false, 13),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Muối')) limit 1), '1 ít', NULL, false, 14),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Bột ngọt')) limit 1), '1 ít', NULL, false, 15),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Dầu ăn')) limit 1), 'Vừa đủ', NULL, false, 16);

        insert into public.recipe_steps (recipe_id, step_number, title, instruction)
        values
            (v_recipe_id, 1, 'Pha bột bánh xèo', 'Trộn bột gạo, bột năng, trứng gà, đường, muối, bột ngọt rồi chế từ từ 800 ml nước lạnh khuấy tan mịn; cho bột nghệ đảo dầu và dừa vào trộn cùng rồi để bột nghỉ 30 phút trước khi thêm dầu ăn và hành lá.'),
            (v_recipe_id, 2, 'Chuẩn bị nhân tôm thịt', 'Luộc chín thịt ba chỉ với chút muối, bột ngọt rồi thái lát mỏng; xào sơ tôm với chút muối cho săn và để ráo.'),
            (v_recipe_id, 3, 'Đổ bánh và thưởng thức', 'Tráng dầu nóng chảo, múc một vá bột láng mỏng khắp mặt chảo rồi cho thịt, tôm và giá đỗ vào giữa, đậy nắp đến khi vỏ giòn vàng thì gấp đôi lại; ăn nóng kèm xà lách, rau thơm và nước mắm chua ngọt.');
    end if;
end $$;

-- [56] Bánh bột lọc (khac, is_soup=false)
do $$
declare
    v_recipe_id uuid;
begin
    if not exists (select 1 from public.recipes where source_url = 'https://vi.wikibooks.org/wiki/N%E1%BA%A5u_%C4%83n:B%C3%A1nh_b%E1%BB%99t_l%E1%BB%8Dc') then
        insert into public.recipes (
            owner_id, title, description, image_url,
            prep_minutes, cook_minutes, servings, difficulty,
            meal_types, dish_type, is_soup, cost_level,
            tips, time_is_estimate, source_type, status,
            source_url, source_author, source_license, source_changes,
            image_source_url, image_author, image_license
        )
        values (
            NULL, 'Bánh bột lọc', 'Bánh bột lọc trần trong dai từ bột năng nhào nước sôi, gói nhân tôm rim đậm đà và rưới mỡ hành thơm béo.', 'https://upload.wikimedia.org/wikipedia/commons/d/d9/Banh_bot_loc.jpg',
            25, 20, 1, 'trung_binh',
            array['sang', 'trua', 'toi']::text[], 'khac', false, 'vua',
            'Cho vài muỗng dầu ăn vào nồi nước luộc giúp bánh không dính vào nhau và thả ngay vào tô nước lạnh sau khi vớt để vỏ bánh trong veo.', true, 'wiki', 'published',
            'https://vi.wikibooks.org/wiki/N%E1%BA%A5u_%C4%83n:B%C3%A1nh_b%E1%BB%99t_l%E1%BB%8Dc', 'Đức Anh (Wikibooks tiếng Việt)', 'CC BY-SA 4.0', 'Biên tập lại các bước rim tôm, nhồi bột năng và luộc bánh rõ ràng.',
            'https://commons.wikimedia.org/wiki/File:Banh_bot_loc.jpg', 'Nguyen Thi Quynh Tram', 'CC BY 3.0'
        )
        returning id into v_recipe_id;

        insert into public.recipe_ingredients (recipe_id, ingredient_id, quantity_text, note, is_optional, position)
        values
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Bột năng')) limit 1), '200 g', NULL, false, 1),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Tôm tươi')) limit 1), '200 g', 'tôm nhỏ', false, 2),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Hành lá')) limit 1), 'Vừa đủ', 'làm dầu hành', false, 3),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Dầu ăn')) limit 1), 'Vừa đủ', NULL, false, 4),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Nước mắm')) limit 1), 'Vừa đủ', NULL, false, 5),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Muối')) limit 1), 'Vừa đủ', NULL, false, 6),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Đường')) limit 1), 'Vừa đủ', NULL, false, 7),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Hạt nêm')) limit 1), 'Vừa đủ', NULL, false, 8),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Tiêu')) limit 1), 'Vừa đủ', NULL, false, 9),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Ớt bột')) limit 1), '1 ít', 'tạo màu đỏ hoặc dùng dầu điều', true, 10);

        insert into public.recipe_steps (recipe_id, step_number, title, instruction)
        values
            (v_recipe_id, 1, 'Sơ chế và rim tôm', 'Cắt đầu đuôi và rửa sạch tôm, ướp chút muối, nước mắm, đường, hạt nêm và ít ớt bột rồi rim chín săn.'),
            (v_recipe_id, 2, 'Nhào bột năng và gói bánh', 'Đổ 1 chén nước sôi vào tô bột năng trộn đều bằng đũa rồi nhào tay khi bớt nóng đến khi dẻo mịn; chia viên nhỏ, cán mỏng, đặt tôm vào giữa và gấp mép hình bán nguyệt miết chặt.'),
            (v_recipe_id, 3, 'Luộc bánh và làm dầu hành', 'Thả bánh vào nồi nước sôi có 2 muỗng dầu ăn, khuấy nhẹ; khi bánh nổi lên là chín, vớt thả vào tô nước lạnh cho trong; làm nóng hành lá thái nhỏ với dầu ăn, chút muối và đường.'),
            (v_recipe_id, 4, 'Trình bày', 'Vớt bánh bột lọc ra đĩa cho ráo, rưới dầu hành lên mặt và dùng kèm nước mắm chua ngọt.');
    end if;
end $$;

-- [57] Bánh chưng (khac, is_soup=false)
do $$
declare
    v_recipe_id uuid;
begin
    if not exists (select 1 from public.recipes where source_url = 'https://en.wikibooks.org/wiki/Cookbook:B%C3%A1nh_Ch%C6%B0ng') then
        insert into public.recipes (
            owner_id, title, description, image_url,
            prep_minutes, cook_minutes, servings, difficulty,
            meal_types, dish_type, is_soup, cost_level,
            tips, time_is_estimate, source_type, status,
            source_url, source_author, source_license, source_changes,
            image_source_url, image_author, image_license
        )
        values (
            NULL, 'Bánh chưng', 'Bánh truyền thống ngày Tết Việt Nam làm từ gạo nếp dẻo, nhân đậu xanh đánh nhuyễn và thịt ba chỉ ướp tiêu hành gói lá chuối hoặc lá dong.', 'https://thumb.wikimedia.org/wikipedia/commons/thumb/8/88/Banh_Chung.jpg/1280px-Banh_Chung.jpg',
            NULL, NULL, NULL, 'kho',
            array['sang', 'trua', 'toi']::text[], 'khac', false, 'cao',
            'Gói hai lớp lá và buộc lạt thật chắc để nước không ngấm vào trong khi luộc 6–8 tiếng; dùng dây chỉ sạch để cắt bánh thành miếng vuông đẹp.', false, 'wiki', 'published',
            'https://en.wikibooks.org/wiki/Cookbook:B%C3%A1nh_Ch%C6%B0ng', 'Kittycataclysm (Wikibooks Cookbook)', 'CC BY-SA 4.0', 'Dịch sang tiếng Việt, quy đổi định lượng và biên tập các bước nấu nhân, gói và luộc bánh.',
            'https://commons.wikimedia.org/wiki/File:Banh_Chung.jpg', 'Francesc Fort', 'CC BY-SA 4.0'
        )
        returning id into v_recipe_id;

        insert into public.recipe_ingredients (recipe_id, ingredient_id, quantity_text, note, is_optional, position)
        values
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Gạo nếp')) limit 1), '5,5 chén', 'vo sạch và ngâm nước qua đêm', false, 1),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Đậu xanh')) limit 1), '1,5 chén', 'đậu xanh cà vỏ ngâm 4 giờ hoặc qua đêm', false, 2),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Thịt ba chỉ')) limit 1), '500 g', 'cắt khối lớn vừa ăn', false, 3),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Lá chuối')) limit 1), '1 kg', 'hoặc lá dong để gói bánh', false, 4),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Hành tím')) limit 1), '3 củ', 'băm nhuyễn', false, 5),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Hành phi')) limit 1), '3 muỗng canh', NULL, false, 6),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Nước mắm')) limit 1), '2 muỗng canh', NULL, false, 7),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Dầu ăn')) limit 1), '1 muỗng canh', NULL, false, 8),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Muối')) limit 1), '2,5 muỗng cà phê', NULL, false, 9),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Tiêu')) limit 1), '2,5 muỗng cà phê', 'tiêu xay', false, 10);

        insert into public.recipe_steps (recipe_id, step_number, title, instruction)
        values
            (v_recipe_id, 1, 'Nấu và tán nhuyễn nhân đậu xanh', 'Cho đậu xanh đã ngâm vào nồi ngập nước, đun sôi rồi hạ nhỏ lửa nấu khoảng 20 phút đến khi mềm; tán nhuyễn đậu cùng 1 muỗng cà phê muối, hành phi, 1 muỗng cà phê tiêu và dầu ăn.'),
            (v_recipe_id, 2, 'Ướp thịt ba chỉ và nếp', 'Ướp thịt ba chỉ với hành tím băm, nước mắm, 1/2 muỗng cà phê muối và 1,5 muỗng cà phê tiêu vài giờ cho thấm; xóc gạo nếp đã ngâm ráo với chút muối.'),
            (v_recipe_id, 3, 'Gói bánh hai lớp lá', 'Tạo hình nhân đậu xanh bọc thịt; trải chéo hai lớp lá, cho lớp gạo nếp, đặt nhân vào giữa rồi phủ thêm lớp gạo nếp, gói vuông vức và buộc chặt dây lạt.'),
            (v_recipe_id, 4, 'Luộc bánh chín rền', 'Xếp khít bánh vào nồi lớn đổ ngập nước, đun sôi rồi hạ lửa liu riu luộc khoảng 6–8 giờ (châm nước sôi nếu cạn) cho đến khi nếp dẻo quyện; vớt ra ép ráo và để nguội trước khi cắt.');
    end if;
end $$;

-- [58] Gỏi cuốn (khac, is_soup=false)
do $$
declare
    v_recipe_id uuid;
begin
    if not exists (select 1 from public.recipes where source_url = 'https://en.wikibooks.org/wiki/Cookbook:Summer_Rolls') then
        insert into public.recipes (
            owner_id, title, description, image_url,
            prep_minutes, cook_minutes, servings, difficulty,
            meal_types, dish_type, is_soup, cost_level,
            tips, time_is_estimate, source_type, status,
            source_url, source_author, source_license, source_changes,
            image_source_url, image_author, image_license
        )
        values (
            NULL, 'Gỏi cuốn', 'Món cuốn thanh mát với bánh tráng mỏng cuốn tôm luộc, thịt luộc, bún tươi, dưa leo, xà lách và rau thơm.', 'https://thumb.wikimedia.org/wikipedia/commons/thumb/9/90/G%E1%BB%8Fi_cu%E1%BB%91n.jpg/1280px-G%E1%BB%8Fi_cu%E1%BB%91n.jpg',
            15, 0, 4, 'de',
            array['sang', 'trua', 'toi']::text[], 'khac', false, 'vua',
            'Chỉ nhúng bánh tráng nhanh vài giây qua nước ấm để bánh mềm vừa đủ cuốn mà không bị rách.', true, 'wiki', 'published',
            'https://en.wikibooks.org/wiki/Cookbook:Summer_Rolls', 'MarcGarver, Xania, Koavf, Webaware, Mwaseemlatif, Iosraia, Kittycataclysm cùng 1 cộng tác viên ẩn danh (Wikibooks Cookbook)', 'CC BY-SA 4.0', 'Dịch sang tiếng Việt và biên tập thành các bước cuốn gỏi rõ ràng.',
            'https://commons.wikimedia.org/wiki/File:G%E1%BB%8Fi_cu%E1%BB%91n.jpg', 'Tran Hai Duong', 'CC0'
        )
        returning id into v_recipe_id;

        insert into public.recipe_ingredients (recipe_id, ingredient_id, quantity_text, note, is_optional, position)
        values
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Bánh tráng')) limit 1), '4 cái', 'bánh tráng cuốn gỏi', false, 1),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Tôm tươi')) limit 1), '4–8 con', 'luộc chín, bóc vỏ', false, 2),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Thịt nạc heo')) limit 1), '50 g', 'luộc chín thái mỏng', false, 3),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Bún tươi')) limit 1), '50 g', NULL, false, 4),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Dưa leo')) limit 1), '1 quả', 'thái thanh dài', false, 5),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Xà lách')) limit 1), '4 lá', NULL, false, 6),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Cải thảo')) limit 1), '2 lá', 'cắt đôi theo chiều dọc', true, 7),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Ngò rí')) limit 1), 'Vừa đủ', 'kết hợp rau quế, húng lủi tùy thích', false, 8),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Rau quế')) limit 1), 'Vừa đủ', NULL, true, 9);

        insert into public.recipe_steps (recipe_id, step_number, title, instruction)
        values
            (v_recipe_id, 1, 'Làm mềm bánh tráng', 'Nhúng nhanh từng lá bánh tráng vào thau nước ấm trong vài giây cho ướt đều rồi trải lên đĩa hoặc thớt phẳng.'),
            (v_recipe_id, 2, 'Xếp nhân và cuốn gỏi', 'Xếp xà lách, cải thảo, rau thơm, bún, dưa leo, thịt và tôm gần mép bánh tráng, gấp mép dưới phủ lên nhân rồi gập hai cạnh bên vào trong và cuộn tròn chắc tay.'),
            (v_recipe_id, 3, 'Hoàn thành', 'Để cuốn nghỉ khoảng 5 phút cho bề mặt ráo nhẹ rồi dọn ăn cùng nước chấm yêu thích.');
    end if;
end $$;

-- [59] Bò bía (khac, is_soup=false)
do $$
declare
    v_recipe_id uuid;
begin
    if not exists (select 1 from public.recipes where source_url = 'https://en.wikibooks.org/wiki/Cookbook:B%C3%B2_b%C3%ADa') then
        insert into public.recipes (
            owner_id, title, description, image_url,
            prep_minutes, cook_minutes, servings, difficulty,
            meal_types, dish_type, is_soup, cost_level,
            tips, time_is_estimate, source_type, status,
            source_url, source_author, source_license, source_changes,
            image_source_url, image_author, image_license
        )
        values (
            NULL, 'Bò bía', 'Món cuốn đường phố Nam Bộ với bánh tráng cuốn củ sắn xào ngọt, lạp xưởng, trứng tráng thái sợi, tép khô rang và xà lách chấm tương đậu phộng.', 'https://thumb.wikimedia.org/wikipedia/commons/thumb/2/2a/Bo_Bia_Jicama_Rolls.jpg/1280px-Bo_Bia_Jicama_Rolls.jpg',
            30, 30, NULL, 'de',
            array['sang', 'trua', 'toi']::text[], 'khac', false, 'vua',
            'Xào củ sắn khoảng 10–15 phút để củ sắn hơi trong và tiết vị ngọt tự nhiên; chiên trứng thành lớp thật mỏng trước khi cuộn thái sợi.', true, 'wiki', 'published',
            'https://en.wikibooks.org/wiki/Cookbook:B%C3%B2_b%C3%ADa', 'ChemPro (Wikibooks Cookbook)', 'CC BY-SA 4.0', 'Dịch từ tiếng Anh sang tiếng Việt, chuẩn hóa nguyên liệu cho các phần nhân, nước chấm và cách cuốn.',
            'https://commons.wikimedia.org/wiki/File:Bo_Bia_Jicama_Rolls.jpg', 'Susan', 'CC BY 2.0'
        )
        returning id into v_recipe_id;

        insert into public.recipe_ingredients (recipe_id, ingredient_id, quantity_text, note, is_optional, position)
        values
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Bánh tráng')) limit 1), '9 cái', NULL, false, 1),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Củ sắn')) limit 1), '400 g', 'gọt vỏ, thái sợi', false, 2),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Lạp xưởng')) limit 1), '3 cây', 'luộc mềm rồi thái lát xéo', false, 3),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Trứng gà')) limit 1), '2 quả', 'tráng mỏng thái sợi', false, 4),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Tôm khô')) limit 1), '4 muỗng canh', 'tép khô rang thơm', false, 5),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Xà lách')) limit 1), 'Vừa đủ', NULL, false, 6),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Rau quế')) limit 1), 'Vừa đủ', NULL, false, 7),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Đậu phộng')) limit 1), 'Vừa đủ', 'giã nhỏ rắc nước chấm', false, 8),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Hành phi')) limit 1), 'Vừa đủ', NULL, false, 9),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Tỏi')) limit 1), '1 muỗng canh + 1 muỗng cà phê', 'băm nhỏ', false, 10),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Tương đen')) limit 1), '5 muỗng canh', 'làm nước chấm', false, 11),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Bơ đậu phộng')) limit 1), '1 muỗng canh', 'làm nước chấm', false, 12),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Đường')) limit 1), '1 muỗng canh', NULL, false, 13),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Dầu ăn')) limit 1), '2 muỗng canh', NULL, false, 14),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Muối')) limit 1), 'Vừa đủ', NULL, false, 15),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Tiêu')) limit 1), 'Vừa đủ', NULL, false, 16),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Cà rốt')) limit 1), 'Vừa đủ', 'đồ chua ăn kèm', true, 17),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Củ cải trắng')) limit 1), 'Vừa đủ', 'đồ chua ăn kèm', true, 18),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Ớt')) limit 1), 'Vừa đủ', NULL, true, 19);

        insert into public.recipe_steps (recipe_id, step_number, title, instruction)
        values
            (v_recipe_id, 1, 'Chuẩn bị phần nhân cuốn', 'Rang khô tép khô 2–3 phút trên lửa vừa cho thơm; luộc lạp xưởng khoảng 10 phút cho mềm bớt mỡ rồi thái lát xéo; đánh trứng với chút muối đường tráng mỏng rồi cuộn thái sợi.'),
            (v_recipe_id, 2, 'Xào củ sắn', 'Phi thơm tỏi băm với dầu ăn, cho củ sắn thái sợi cùng chút muối vào xào 10–15 phút đến khi củ sắn hơi trong và có vị ngọt tự nhiên.'),
            (v_recipe_id, 3, 'Nấu tương chấm bò bía', 'Phi vàng 1 muỗng canh tỏi băm rồi cho tương đen, 5 muỗng canh nước hoặc nước dùng, bơ đậu phộng và đường vào khuấy đều đun sôi nhẹ 1–2 phút cho sánh; rắc đậu phộng giã, đồ chua và ớt lên mặt.'),
            (v_recipe_id, 4, 'Cuốn bò bía và thưởng thức', 'Nhúng nhanh bánh tráng qua nước ấm, xếp xà lách, rau quế, củ sắn xào, lạp xưởng, trứng sợi, tép khô và hành phi vào rồi gập hai đầu cuộn chặt tay; dùng kèm tương chấm.');
    end if;
end $$;

-- [60] Bánh tráng trộn (khac, is_soup=false)
do $$
declare
    v_recipe_id uuid;
begin
    if not exists (select 1 from public.recipes where source_url = 'https://vi.wikibooks.org/wiki/N%E1%BA%A5u_%C4%83n:B%C3%A1nh_tr%C3%A1ng_tr%E1%BB%99n') then
        insert into public.recipes (
            owner_id, title, description, image_url,
            prep_minutes, cook_minutes, servings, difficulty,
            meal_types, dish_type, is_soup, cost_level,
            tips, time_is_estimate, source_type, status,
            source_url, source_author, source_license, source_changes,
            image_source_url, image_author, image_license
        )
        values (
            NULL, 'Bánh tráng trộn', 'Món ăn vặt nổi tiếng Sài Gòn từ bánh tráng cắt sợi trộn cùng muối tôm Tây Ninh, sa tế, khô bò, tắc, rau răm, hành phi và trứng cút.', 'https://upload.wikimedia.org/wikipedia/commons/8/82/Banh_trang_tron_%28mua_tai_truong_thpt_giadinh%29.jpg',
            NULL, NULL, NULL, 'de',
            array['sang', 'trua']::text[], 'khac', false, 'thap',
            'Cho rau răm và hành phi vào sau cùng và trộn nhẹ tay ngay trước khi ăn để bánh tráng dẻo thấm gia vị mà không bị nát.', false, 'wiki', 'published',
            'https://vi.wikibooks.org/wiki/N%E1%BA%A5u_%C4%83n:B%C3%A1nh_tr%C3%A1ng_tr%E1%BB%99n', 'Hakutora, AmieKim, Iosraia, Ashitagaarusa, Memberofc1, Hungda, Violetbonmua, Phương Huy và 6 thành viên khác cùng 8 cộng tác viên ẩn danh (Wikibooks tiếng Việt)', 'CC BY-SA 4.0', 'Chọn phương án 1 nhất quán với danh sách nguyên liệu của trang Wikibooks.',
            'https://commons.wikimedia.org/wiki/File:Banh_trang_tron_(mua_tai_truong_thpt_giadinh).jpg', 'Memberofc1 (thảo luận)', 'CC BY-SA 3.0'
        )
        returning id into v_recipe_id;

        insert into public.recipe_ingredients (recipe_id, ingredient_id, quantity_text, note, is_optional, position)
        values
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Bánh tráng')) limit 1), '100 g', 'loại mềm, cắt sợi nhỏ', false, 1),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Muối tôm')) limit 1), '2 muỗng cà phê', NULL, false, 2),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Sa tế')) limit 1), '1 muỗng cà phê', NULL, false, 3),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Hành phi')) limit 1), '1 muỗng canh', NULL, false, 4),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Tắc')) limit 1), '2 quả', 'vắt lấy nước cốt', false, 5),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Rau răm')) limit 1), 'Vừa đủ', 'rửa sạch, thái nhỏ', false, 6),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Khô bò')) limit 1), '50 g', 'xé sợi vừa ăn', false, 7),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Trứng cút')) limit 1), 'Vừa đủ', 'luộc chín, bóc vỏ', true, 8);

        insert into public.recipe_steps (recipe_id, step_number, title, instruction)
        values
            (v_recipe_id, 1, 'Sơ chế nguyên liệu', 'Cắt bánh tráng thành sợi vừa ăn; rửa sạch và thái nhỏ rau răm; xé sợi khô bò; vắt lấy nước cốt tắc và luộc chín trứng cút.'),
            (v_recipe_id, 2, 'Trộn bánh tráng', 'Cho bánh tráng sợi, muối tôm, sa tế, nước cốt tắc và khô bò vào thố lớn trộn đều cho thấm gia vị, sau cùng cho rau răm, hành phi và trứng cút vào đảo nhẹ rồi thưởng thức.');
    end if;
end $$;

commit;

-- ----------------------------------------------------------------------------
-- BATCH 7: Công thức 61–70 (10 món)
-- ----------------------------------------------------------------------------
begin;

-- [61] Kho quẹt (khac, is_soup=false)
do $$
declare
    v_recipe_id uuid;
begin
    if not exists (select 1 from public.recipes where source_url = 'https://vi.wikibooks.org/wiki/N%E1%BA%A5u_%C4%83n:Kho_qu%E1%BA%B9t') then
        insert into public.recipes (
            owner_id, title, description, image_url,
            prep_minutes, cook_minutes, servings, difficulty,
            meal_types, dish_type, is_soup, cost_level,
            tips, time_is_estimate, source_type, status,
            source_url, source_author, source_license, source_changes,
            image_source_url, image_author, image_license
        )
        values (
            NULL, 'Kho quẹt', 'Món chấm dân dã Nam Bộ đậm đà từ nước mắm ngon kho sệt với tôm khô, tóp mỡ giòn, hành tím và tiêu sọ, ăn kèm rau luộc hoặc cơm.', 'https://thumb.wikimedia.org/wikipedia/commons/thumb/4/4a/Kho_qu%E1%BA%B9t.jpg/1280px-Kho_qu%E1%BA%B9t.jpg',
            10, 15, NULL, 'de',
            array['trua', 'toi']::text[], 'khac', false, 'thap',
            'Chỉ cho tóp mỡ vào sau khi đã tắt bếp để tóp mỡ giữ được độ giòn, không bị mềm và mặn.', true, 'wiki', 'published',
            'https://vi.wikibooks.org/wiki/N%E1%BA%A5u_%C4%83n:Kho_qu%E1%BA%B9t', 'Hakutora, AmieKim, Iosraia, Memberofc1, Y Kpia Mlo, LÊ TẤN LỘC, Dinhtuydzao, Đức Anh cùng 2 cộng tác viên ẩn danh (Wikibooks tiếng Việt)', 'CC BY-SA 4.0', 'Biên tập lại quy trình thắng nước mắm kho quẹt sạch và nhất quán.',
            'https://commons.wikimedia.org/wiki/File:Kho_qu%E1%BA%B9t.jpg', 'Viethavvh', 'CC BY-SA 4.0'
        )
        returning id into v_recipe_id;

        insert into public.recipe_ingredients (recipe_id, ingredient_id, quantity_text, note, is_optional, position)
        values
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Nước mắm')) limit 1), 'Vừa đủ', 'nước mắm ngon', false, 1),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Tôm khô')) limit 1), '10 con', 'rửa sạch, ngâm mềm', false, 2),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Tóp mỡ')) limit 1), '5 miếng', NULL, false, 3),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Hành tím')) limit 1), '2 củ', 'bào mỏng', false, 4),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Đường')) limit 1), '1,5 muỗng', NULL, false, 5),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Bột ngọt')) limit 1), '1,5 muỗng', NULL, false, 6),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Tiêu')) limit 1), '10 hạt + 1 ít tiêu xay', 'tiêu sọ đập dập và tiêu xay', false, 7),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Ớt')) limit 1), '2 quả nhỏ', 'đập hơi dập', false, 8),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Dầu ăn')) limit 1), '1 muỗng', 'hoặc mỡ nước', false, 9);

        insert into public.recipe_steps (recipe_id, step_number, title, instruction)
        values
            (v_recipe_id, 1, 'Xào thơm hành và tôm khô', 'Rửa sạch và ngâm mềm tôm khô; cho hành tím bào mỏng vào nồi phi thơm với chút mỡ hoặc dầu ăn rồi cho tôm khô vào đảo săn.'),
            (v_recipe_id, 2, 'Kho sệt nước mắm', 'Châm ít nước xâm xấp mặt tôm, hòa tan nước mắm, đường và bột ngọt rồi thêm tiêu sọ đập dập, tiêu xay và ớt vào kho lửa riu riu.'),
            (v_recipe_id, 3, 'Hoàn thành', 'Khi hỗn hợp cạn sệt và nêm nếm vừa ăn thì nhắc xuống, để nguội bớt rồi cho tóp mỡ giòn vào; dùng chấm rau luộc hoặc ăn với cơm trắng.');
    end if;
end $$;

-- [62] Xôi gấc (khac, is_soup=false)
do $$
declare
    v_recipe_id uuid;
begin
    if not exists (select 1 from public.recipes where source_url = 'https://vi.wikibooks.org/wiki/N%E1%BA%A5u_%C4%83n:X%C3%B4i_g%E1%BA%A5c') then
        insert into public.recipes (
            owner_id, title, description, image_url,
            prep_minutes, cook_minutes, servings, difficulty,
            meal_types, dish_type, is_soup, cost_level,
            tips, time_is_estimate, source_type, status,
            source_url, source_author, source_license, source_changes,
            image_source_url, image_author, image_license
        )
        values (
            NULL, 'Xôi gấc', 'Xôi nếp dẻo thơm có màu đỏ cam rực rỡ từ thịt quả gấc chín quyện vị béo của nước cốt dừa.', 'https://thumb.wikimedia.org/wikipedia/commons/thumb/0/07/X%C3%B4i_g%E1%BA%A5c.JPG/1280px-X%C3%B4i_g%E1%BA%A5c.JPG',
            225, 25, NULL, 'trung_binh',
            array['sang']::text[], 'khac', false, 'vua',
            'Ngâm thịt gấc với một muỗng rượu trắng giúp màu đỏ của gấc lên tươi đẹp và thơm hơn khi đồ xôi.', true, 'wiki', 'published',
            'https://vi.wikibooks.org/wiki/N%E1%BA%A5u_%C4%83n:X%C3%B4i_g%E1%BA%A5c', 'AmieKim, Iosraia, PentelandMartin cùng 2 cộng tác viên ẩn danh (Wikibooks tiếng Việt)', 'CC BY-SA 4.0', 'Biên tập thành 3 bước chuẩn bị gấc nếp, đồ xôi và trình bày.',
            'https://commons.wikimedia.org/wiki/File:X%C3%B4i_g%E1%BA%A5c.JPG', 'Nguyễn Thanh Quang 07:20, 3 December 2007 (UTC)', 'Public domain'
        )
        returning id into v_recipe_id;

        insert into public.recipe_ingredients (recipe_id, ingredient_id, quantity_text, note, is_optional, position)
        values
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Gạo nếp')) limit 1), '500 g', 'nếp ngon', false, 1),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Thịt quả gấc')) limit 1), '250 g', 'tươi hoặc đông lạnh', false, 2),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Nước cốt dừa')) limit 1), '1/3 chén', 'hoặc 2 muỗng dầu ăn', false, 3),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Rượu trắng')) limit 1), '1 muỗng', NULL, false, 4),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Muối')) limit 1), '1 muỗng cà phê', NULL, false, 5),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Đường')) limit 1), '2 muỗng canh', NULL, false, 6);

        insert into public.recipe_steps (recipe_id, step_number, title, instruction)
        values
            (v_recipe_id, 1, 'Ngâm nếp và trộn gấc', 'Ngâm gạo nếp qua đêm hoặc 3–4 giờ trong nước ấm rồi để ráo; bóp nhuyễn thịt gấc với 1 muỗng rượu trắng rồi trộn đều cùng gạo nếp và 1 muỗng cà phê muối.'),
            (v_recipe_id, 2, 'Đồ xôi cùng nước cốt dừa', 'Cho nếp vào xửng hấp khoảng 10 phút thì rưới nước cốt dừa vào xới đều, đậy nắp hấp tiếp đến khi nếp chín dẻo.'),
            (v_recipe_id, 3, 'Trộn đường và trình bày', 'Khi xôi gần chín thì cho đường vào xới đều, hấp thêm khoảng 5 phút cho hạt xôi bóng mềm rồi đóng khuôn hoặc bày ra đĩa.');
    end if;
end $$;

-- [63] Xôi khúc (khac, is_soup=false)
do $$
declare
    v_recipe_id uuid;
begin
    if not exists (select 1 from public.recipes where source_url = 'https://vi.wikibooks.org/wiki/N%E1%BA%A5u_%C4%83n:X%C3%B4i_kh%C3%BAc') then
        insert into public.recipes (
            owner_id, title, description, image_url,
            prep_minutes, cook_minutes, servings, difficulty,
            meal_types, dish_type, is_soup, cost_level,
            tips, time_is_estimate, source_type, status,
            source_url, source_author, source_license, source_changes,
            image_source_url, image_author, image_license
        )
        values (
            NULL, 'Xôi khúc', 'Bánh khúc nếp dẻo thơm nhân đậu xanh thịt ba chỉ đậm tiêu hành, bọc áo gạo nếp đồ chín mềm và ăn cùng hành phi.', 'https://thumb.wikimedia.org/wikipedia/commons/thumb/8/85/Xoi_khuc.jpg/1280px-Xoi_khuc.jpg',
            NULL, NULL, NULL, 'trung_binh',
            array['sang']::text[], 'khac', false, 'vua',
            'Xếp các viên bánh cách xa nhau và cách thành xửng khi đồ để hơi nước lưu thông đều và bánh không dính vào nhau.', false, 'wiki', 'published',
            'https://vi.wikibooks.org/wiki/N%E1%BA%A5u_%C4%83n:X%C3%B4i_kh%C3%BAc', 'AmieKim, Iosraia, Đức Anh (Wikibooks tiếng Việt)', 'CC BY-SA 4.0', 'Sắp xếp các bước làm nhân, nhào bột, lăn nếp và hấp xôi khúc mạch lạc.',
            'https://commons.wikimedia.org/wiki/File:Xoi_khuc.jpg', 'Nguyen Thi Quynh Tram', 'CC BY 3.0'
        )
        returning id into v_recipe_id;

        insert into public.recipe_ingredients (recipe_id, ingredient_id, quantity_text, note, is_optional, position)
        values
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Gạo nếp')) limit 1), '800 g', 'ngâm qua đêm', false, 1),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Bột nếp')) limit 1), '300 g', NULL, false, 2),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Bột gạo')) limit 1), '50 g', NULL, false, 3),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Đậu xanh')) limit 1), '150 g', 'cà vỏ', false, 4),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Thịt ba chỉ')) limit 1), '100 g', 'thái miếng mỏng', false, 5),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Lá dứa')) limit 1), 'Vừa đủ', 'bột lá dứa hoặc lá rau xanh tạo màu', false, 6),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Hành tím')) limit 1), '1 củ', 'thái phi thơm', false, 7),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Dầu ăn')) limit 1), '2 muỗng canh', NULL, false, 8),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Muối')) limit 1), 'Vừa đủ', NULL, false, 9),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Tiêu')) limit 1), 'Vừa đủ', NULL, false, 10),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Hạt nêm')) limit 1), 'Vừa đủ', NULL, false, 11),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Đường')) limit 1), '1 ít', NULL, false, 12),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Hành phi')) limit 1), 'Vừa đủ', 'rắc ăn kèm', true, 13);

        insert into public.recipe_steps (recipe_id, step_number, title, instruction)
        values
            (v_recipe_id, 1, 'Chuẩn bị nếp và nhân đậu xanh thịt', 'Vo sạch nếp đã ngâm, để ráo và trộn 1/2 muỗng cà phê muối; nấu chín đậu xanh rồi xay nhuyễn; xào chín thịt ba chỉ ướp muối, tiêu, đường rồi phi hành tím trộn cùng đậu xanh và chia thành 15 viên nhân.'),
            (v_recipe_id, 2, 'Nhào vỏ bánh và bọc nhân', 'Lọc lấy 350 ml nước cốt lá dứa (hoặc nước rau xanh) rồi chế từ từ vào hỗn hợp bột nếp, bột gạo và chút muối nhào đến khi dẻo mịn; chia 15 phần vỏ và gói kín nhân.'),
            (v_recipe_id, 3, 'Lăn nếp và hấp xôi khúc', 'Lăn từng viên bánh qua gạo nếp; rải một lớp nếp dưới đáy xửng, xếp bánh lên rồi phủ thêm lớp nếp và hấp khoảng 40–45 phút đến khi xôi chín mềm, dùng nóng với hành phi.');
    end if;
end $$;

-- [64] Xôi mặn (khac, is_soup=false)
do $$
declare
    v_recipe_id uuid;
begin
    if not exists (select 1 from public.recipes where source_url = 'https://vi.wikibooks.org/wiki/N%E1%BA%A5u_%C4%83n:X%C3%B4i_m%E1%BA%B7n') then
        insert into public.recipes (
            owner_id, title, description, image_url,
            prep_minutes, cook_minutes, servings, difficulty,
            meal_types, dish_type, is_soup, cost_level,
            tips, time_is_estimate, source_type, status,
            source_url, source_author, source_license, source_changes,
            image_source_url, image_author, image_license
        )
        values (
            NULL, 'Xôi mặn', 'Xôi nếp hấp chín rưới nước tương đậm đà, phủ thịt xá xíu, chả lụa thái sợi, lạp xưởng áp chảo và trứng cút.', 'https://thumb.wikimedia.org/wikipedia/commons/thumb/d/dc/Xoi_man.JPG/1280px-Xoi_man.JPG',
            NULL, NULL, NULL, 'de',
            array['sang']::text[], 'khac', false, 'vua',
            'Áp chảo lạp xưởng trên chảo chống dính không dầu để lạp xưởng tự ra bớt mỡ và thơm ngon hơn; ăn kèm ít đồ chua cho đỡ ngấy.', false, 'wiki', 'published',
            'https://vi.wikibooks.org/wiki/N%E1%BA%A5u_%C4%83n:X%C3%B4i_m%E1%BA%B7n', 'AmieKim, Iosraia, Đức Anh (Wikibooks tiếng Việt)', 'CC BY-SA 4.0', 'Chỉnh lại cách gọi nước tương đặc và trình bày thành 3 bước rõ ràng.',
            'https://commons.wikimedia.org/wiki/File:Xoi_man.JPG', 'Nguyen Thi Quynh Tram', 'CC BY 3.0'
        )
        returning id into v_recipe_id;

        insert into public.recipe_ingredients (recipe_id, ingredient_id, quantity_text, note, is_optional, position)
        values
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Gạo nếp')) limit 1), '2 lon (~350 g)', 'ngâm mềm', false, 1),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Thịt xá xíu')) limit 1), 'Vừa đủ', 'thái sợi', false, 2),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Chả lụa')) limit 1), 'Vừa đủ', 'thái sợi', false, 3),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Lạp xưởng')) limit 1), 'Vừa đủ', 'áp chảo thái lát xéo', false, 4),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Trứng cút')) limit 1), 'Vừa đủ', 'luộc bóc vỏ', false, 5),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Nước tương')) limit 1), '2 muỗng canh', 'gồm nước tương thường và nước tương đặc', false, 6),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Đường')) limit 1), '1 ít', NULL, false, 7),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Muối')) limit 1), '1 ít', NULL, false, 8);

        insert into public.recipe_steps (recipe_id, step_number, title, instruction)
        values
            (v_recipe_id, 1, 'Chuẩn bị nhân mặn', 'Thái sợi thịt xá xíu và chả lụa; áp chảo lạp xưởng trên chảo không dính cho ra bớt mỡ rồi thái xéo mỏng; luộc trứng cút 8–10 phút, ngâm nước lạnh và bóc vỏ.'),
            (v_recipe_id, 2, 'Đồ xôi và pha nước tương', 'Xóc gạo nếp đã ngâm ráo với chút muối rồi hấp chín; khuấy tan 1,5 muỗng canh nước ấm với nước tương và chút đường.'),
            (v_recipe_id, 3, 'Trình bày', 'Rưới 1 muỗng nước tương pha lên xôi chín đảo đều, múc ra đĩa rồi xếp thịt xá xíu, chả lụa, lạp xưởng và trứng cút lên trên.');
    end if;
end $$;

-- [65] Xôi vò (khac, is_soup=false)
do $$
declare
    v_recipe_id uuid;
begin
    if not exists (select 1 from public.recipes where source_url = 'https://vi.wikibooks.org/wiki/N%E1%BA%A5u_%C4%83n:X%C3%B4i_v%C3%B2') then
        insert into public.recipes (
            owner_id, title, description, image_url,
            prep_minutes, cook_minutes, servings, difficulty,
            meal_types, dish_type, is_soup, cost_level,
            tips, time_is_estimate, source_type, status,
            source_url, source_author, source_license, source_changes,
            image_source_url, image_author, image_license
        )
        values (
            NULL, 'Xôi vò', 'Món xôi truyền thống có từng hạt nếp rời tơi vàng ươm nhờ lớp đậu xanh chín bở áo đều bên ngoài và mùi thơm lá dứa.', 'https://thumb.wikimedia.org/wikipedia/commons/thumb/7/76/Xoi_vo_-dung.jpg/1280px-Xoi_vo_-dung.jpg',
            335, 30, NULL, 'trung_binh',
            array['sang']::text[], 'khac', false, 'thap',
            'Lau khô hạt gạo nếp bằng khăn sạch trước khi vò với đậu xanh giúp hạt nếp tơi rời và bám đậu đều.', true, 'wiki', 'published',
            'https://vi.wikibooks.org/wiki/N%E1%BA%A5u_%C4%83n:X%C3%B4i_v%C3%B2', 'Tuyenduong97, AmieKim, Iosraia, Đức Anh (Wikibooks tiếng Việt)', 'CC BY-SA 4.0', 'Biên tập lại các bước hấp đậu, lau khô nếp và đồ xôi từ nguồn Wikibooks.',
            'https://commons.wikimedia.org/wiki/File:Xoi_vo_-dung.jpg', 'Nguyen Thi Quynh Tram', 'CC BY 3.0'
        )
        returning id into v_recipe_id;

        insert into public.recipe_ingredients (recipe_id, ingredient_id, quantity_text, note, is_optional, position)
        values
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Gạo nếp')) limit 1), '300 g', NULL, false, 1),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Đậu xanh')) limit 1), '150 g', 'cà vỏ', false, 2),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Lá dứa')) limit 1), 'Vừa đủ', NULL, false, 3),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Muối')) limit 1), 'Vừa đủ', NULL, false, 4),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Dầu ăn')) limit 1), '1 ít', NULL, false, 5),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Đường')) limit 1), 'Vừa đủ', 'tùy khẩu vị', false, 6);

        insert into public.recipe_steps (recipe_id, step_number, title, instruction)
        values
            (v_recipe_id, 1, 'Ngâm và hấp chín đậu xanh', 'Ngâm gạo nếp và đậu xanh ít nhất 5 giờ hoặc qua đêm; trộn đậu xanh với chút muối rồi hấp chín bở, để nguội bớt và xay nhuyễn.'),
            (v_recipe_id, 2, 'Vò nếp với đậu xanh', 'Đổ gạo nếp ra rổ rồi dùng khăn sạch thấm khô từng phần gạo; trộn 3/4 lượng đậu xanh vào gạo nếp, dùng tay vò nhẹ để đậu áo đều quanh hạt nếp cùng chút muối và dầu ăn.'),
            (v_recipe_id, 3, 'Đồ chín và hoàn thiện', 'Cho xôi vào xửng có lót lá dứa hấp gần chín thì rắc đường đảo đều, hấp thêm 3–4 phút rồi trút ra khay rộng trộn nốt 1/4 đậu xanh còn lại cho hạt xôi tơi nguội.');
    end if;
end $$;

-- [66] Chè bà ba (khac, is_soup=false)
do $$
declare
    v_recipe_id uuid;
begin
    if not exists (select 1 from public.recipes where source_url = 'https://vi.wikibooks.org/wiki/N%E1%BA%A5u_%C4%83n:Ch%C3%A8_b%C3%A0_ba') then
        insert into public.recipes (
            owner_id, title, description, image_url,
            prep_minutes, cook_minutes, servings, difficulty,
            meal_types, dish_type, is_soup, cost_level,
            tips, time_is_estimate, source_type, status,
            source_url, source_author, source_license, source_changes,
            image_source_url, image_author, image_license
        )
        values (
            NULL, 'Chè bà ba', 'Món chè thập cẩm đặc trưng Nam Bộ béo ngậy nước cốt dừa với khoai lang, khoai mì viên lá dứa, bột năng sợi và đậu xanh hấp.', 'https://thumb.wikimedia.org/wikipedia/commons/thumb/c/c3/Ch%C3%A8_b%C3%A0_ba.jpg/1280px-Ch%C3%A8_b%C3%A0_ba.jpg',
            NULL, NULL, NULL, 'trung_binh',
            array['trua', 'toi']::text[], 'khac', false, 'vua',
            'Luộc chín viên khoai mì lá dứa trước rồi thả ngay vào nước lạnh để viên khoai dai dẻo và không dính vào nhau.', false, 'wiki', 'published',
            'https://vi.wikibooks.org/wiki/N%E1%BA%A5u_%C4%83n:Ch%C3%A8_b%C3%A0_ba', 'AmieKim, Iosraia, CNBH, XxxNMTxxx, Xvn, Adj, Đức Anh, Kateru Zakuro cùng 5 cộng tác viên ẩn danh (Wikibooks tiếng Việt)', 'CC BY-SA 4.0', 'Chỉnh sửa lại tên nguyên liệu khoai mì và nước dão dừa nhất quán.',
            'https://commons.wikimedia.org/wiki/File:Ch%C3%A8_b%C3%A0_ba.jpg', 'Zxcvasdfqwer888', 'CC BY-SA 3.0'
        )
        returning id into v_recipe_id;

        insert into public.recipe_ingredients (recipe_id, ingredient_id, quantity_text, note, is_optional, position)
        values
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Khoai mì')) limit 1), '500 g', 'mài nhuyễn, vắt ráo', false, 1),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Khoai lang')) limit 1), '300 g', 'gọt vỏ, cắt khối vuông 2 cm', false, 2),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Bột năng')) limit 1), '150 g', 'nhào cán cắt sợi', false, 3),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Đậu xanh')) limit 1), '200 g', 'ngâm mềm, hấp chín', false, 4),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Nước cốt dừa')) limit 1), '500 g dừa nạo', 'vắt 1 chén nước cốt và 1–2 lít nước dão', false, 5),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Lá dứa')) limit 1), 'Vừa đủ', 'giã vắt lấy nước cốt xanh', false, 6),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Đường')) limit 1), '800 g', 'điều chỉnh theo khẩu vị', false, 7),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Muối')) limit 1), '1 ít', NULL, false, 8);

        insert into public.recipe_steps (recipe_id, step_number, title, instruction)
        values
            (v_recipe_id, 1, 'Chuẩn bị đậu xanh, lá dứa và nước dừa', 'Ngâm nở và hấp chín đậu xanh; giã vắt nước cốt lá dứa; vắt dừa nạo lấy 1 chén nước cốt và phần nước dão.'),
            (v_recipe_id, 2, 'Tạo hình bột lọc sợi và viên khoai mì', 'Nhào bột năng với nước sôi thành khối dẻo, cán mỏng 0,3 cm và cắt sợi dài; nhồi khoai mì mài với nước lá dứa rồi vo viên tròn đường kính 2 cm, luộc chín và thả ngay vào nước lạnh.'),
            (v_recipe_id, 3, 'Nấu hoàn chỉnh nồi chè', 'Đun sôi nước dão dừa với chút muối, thả khoai lang cắt khối vào nấu gần chín rồi cho viên khoai mì, sợi bột năng, đường và đậu xanh hấp vào nấu sánh và thêm nước cốt dừa.');
    end if;
end $$;

-- [67] Chè bưởi (khac, is_soup=false)
do $$
declare
    v_recipe_id uuid;
begin
    if not exists (select 1 from public.recipes where source_url = 'https://vi.wikibooks.org/wiki/N%E1%BA%A5u_%C4%83n:Ch%C3%A8_b%C6%B0%E1%BB%9Fi') then
        insert into public.recipes (
            owner_id, title, description, image_url,
            prep_minutes, cook_minutes, servings, difficulty,
            meal_types, dish_type, is_soup, cost_level,
            tips, time_is_estimate, source_type, status,
            source_url, source_author, source_license, source_changes,
            image_source_url, image_author, image_license
        )
        values (
            NULL, 'Chè bưởi', 'Món chè tráng miệng miền Tây nổi tiếng với cùi bưởi giòn sần sật áo bột năng nấu cùng đậu xanh chín bở, đường, lá dứa và nước cốt dừa.', NULL,
            NULL, NULL, 4, 'trung_binh',
            array['trua', 'toi']::text[], 'khac', false, 'vua',
            'Bóp cùi bưởi kỹ với muối và xả sạch nhiều lần rồi áo bột năng trước khi luộc giúp cùi hết đắng và giòn trong hấp dẫn.', false, 'wiki', 'published',
            'https://vi.wikibooks.org/wiki/N%E1%BA%A5u_%C4%83n:Ch%C3%A8_b%C6%B0%E1%BB%9Fi', 'Praxidicae, AmieKim, Iosraia, PentelandMartin, Đức Anh, Luciaminhhang, Trucnguyen92 (Wikibooks tiếng Việt)', 'CC BY-SA 4.0', 'Hệ thống hóa 3 công đoạn xử lý cùi bưởi, nấu nước cốt dừa và nấu chè.',
            NULL, NULL, NULL
        )
        returning id into v_recipe_id;

        insert into public.recipe_ingredients (recipe_id, ingredient_id, quantity_text, note, is_optional, position)
        values
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Vỏ bưởi')) limit 1), '1 quả', 'lấy phần cùi trắng thái miếng 3 mm', false, 1),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Đậu xanh')) limit 1), '300 g', 'bỏ vỏ, ngâm mềm', false, 2),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Bột năng')) limit 1), '300 g', NULL, false, 3),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Nước cốt dừa')) limit 1), '400 g cơm dừa', 'vắt lấy nước cốt và nước dão', false, 4),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Đường')) limit 1), '500 g', NULL, false, 5),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Muối')) limit 1), '100 g', 'bóp cùi bưởi và nêm', false, 6),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Lá dứa')) limit 1), '1 bó', NULL, false, 7),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Đậu phộng')) limit 1), '100 g', 'rang giã nhỏ', false, 8),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Vôi trắng')) limit 1), '1/2 muỗng cà phê', 'ngâm giòn cùi bưởi', true, 9),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Phèn chua')) limit 1), '1 muỗng cà phê', 'rửa trắng cùi bưởi', true, 10),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Tinh dầu bưởi')) limit 1), '1 muỗng cà phê', NULL, true, 11);

        insert into public.recipe_steps (recipe_id, step_number, title, instruction)
        values
            (v_recipe_id, 1, 'Sơ chế giòn cùi bưởi', 'Gọt bỏ lớp vỏ xanh lấy cùi trắng thái miếng nhỏ; bóp kỹ với muối nhiều lần và xả sạch vị đắng, bóp lại với phèn chua hoặc ngâm nước vôi trong rồi xả sạch; luộc cùi 10 phút, vắt ráo, ướp 200 g đường phơi ráo rồi áo đều bột năng.'),
            (v_recipe_id, 2, 'Nấu đậu xanh và nước cốt dừa', 'Nấu chín mềm đậu xanh và chắt ráo nước; khuấy nước dão dừa với đường, muối và ít bột năng trên lửa nhỏ đến khi sệt thì đổ nước cốt dừa vào khuấy đều 30 giây rồi bắc xuống.'),
            (v_recipe_id, 3, 'Nấu chè bưởi', 'Đun sôi 1,5 lít nước với đường, chút muối và lá dứa cho thơm rồi vớt bỏ lá; thả cùi bưởi áo bột vào khuấy liên tục đến khi nổi trong, chế thêm nước bột năng tạo sánh nhẹ rồi cho đậu xanh vào đảo đều và tắt bếp; dùng lạnh với nước cốt dừa và đậu phộng.');
    end if;
end $$;

-- [68] Chè bắp (khac, is_soup=false)
do $$
declare
    v_recipe_id uuid;
begin
    if not exists (select 1 from public.recipes where source_url = 'https://vi.wikibooks.org/wiki/N%E1%BA%A5u_%C4%83n:Ch%C3%A8_b%E1%BA%AFp') then
        insert into public.recipes (
            owner_id, title, description, image_url,
            prep_minutes, cook_minutes, servings, difficulty,
            meal_types, dish_type, is_soup, cost_level,
            tips, time_is_estimate, source_type, status,
            source_url, source_author, source_license, source_changes,
            image_source_url, image_author, image_license
        )
        values (
            NULL, 'Chè bắp', 'Chè bắp ngọt thanh từ hạt bắp non nấu sánh cùng nước luộc lõi và râu bắp, thơm dịu lá dứa và nước cốt dừa béo.', 'https://thumb.wikimedia.org/wikipedia/commons/thumb/5/5f/Ch%C3%A8_B%E1%BA%AFp.jpg/1280px-Ch%C3%A8_B%E1%BA%AFp.jpg',
            15, 25, NULL, 'de',
            array['trua', 'toi']::text[], 'khac', false, 'thap',
            'Tận dụng lõi bắp và râu bắp đun lấy nước nền giúp chè có vị ngọt tự nhiên và hương thơm đặc trưng của bắp.', true, 'wiki', 'published',
            'https://vi.wikibooks.org/wiki/N%E1%BA%A5u_%C4%83n:Ch%C3%A8_b%E1%BA%AFp', 'AmieKim, Iosraia, PentelandMartin (Wikibooks tiếng Việt)', 'CC BY-SA 4.0', 'Sắp xếp thành các bước luộc bắp, tạo sánh và hoàn thiện chè bắp.',
            'https://commons.wikimedia.org/wiki/File:Ch%C3%A8_B%E1%BA%AFp.jpg', 'Zxcvasdfqwer888', 'CC BY-SA 3.0'
        )
        returning id into v_recipe_id;

        insert into public.recipe_ingredients (recipe_id, ingredient_id, quantity_text, note, is_optional, position)
        values
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Bắp ngọt')) limit 1), '3–4 trái', NULL, false, 1),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Đường')) limit 1), '110 g', NULL, false, 2),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Lá dứa')) limit 1), '1–2 lá', 'hoặc tinh dầu bưởi', false, 3),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Nước cốt dừa')) limit 1), '250 ml', NULL, false, 4),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Bột bắp')) limit 1), '1 muỗng cà phê', NULL, false, 5),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Bột năng')) limit 1), 'Vừa đủ', 'hòa nước tỷ lệ 1:3', false, 6),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Muối')) limit 1), '1/4 muỗng cà phê', NULL, false, 7),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Mè trắng')) limit 1), 'Vừa đủ', 'rang chín, hoặc đậu phộng giã nhỏ', true, 8);

        insert into public.recipe_steps (recipe_id, step_number, title, instruction)
        values
            (v_recipe_id, 1, 'Luộc bắp và lấy nước ngọt', 'Rửa sạch bắp rồi luộc chín cùng ít râu bắp, vớt bắp ra để nguội và thái lấy phần hạt; giữ lại lõi và râu bắp đun tiếp lấy nước ngọt rồi vớt bỏ xác.'),
            (v_recipe_id, 2, 'Nấu sánh nước chè', 'Thả lá dứa vào nồi nước bắp đang sôi, hòa tan bột năng và bột bắp với nước rồi rót từ từ vào khuấy đều đến khi đạt độ sánh vừa ý, nêm đường và muối.'),
            (v_recipe_id, 3, 'Hoàn thành', 'Cho hạt bắp vào đun thêm 5–10 phút rồi tắt bếp và vớt bỏ lá dứa; múc chè ra chén dùng nóng hoặc lạnh cùng nước cốt dừa và mè rang.');
    end if;
end $$;

-- [69] Chè chuối (khac, is_soup=false)
do $$
declare
    v_recipe_id uuid;
begin
    if not exists (select 1 from public.recipes where source_url = 'https://vi.wikibooks.org/wiki/N%E1%BA%A5u_%C4%83n:Ch%C3%A8_chu%E1%BB%91i') then
        insert into public.recipes (
            owner_id, title, description, image_url,
            prep_minutes, cook_minutes, servings, difficulty,
            meal_types, dish_type, is_soup, cost_level,
            tips, time_is_estimate, source_type, status,
            source_url, source_author, source_license, source_changes,
            image_source_url, image_author, image_license
        )
        values (
            NULL, 'Chè chuối', 'Chè chuối sứ nấu nước cốt dừa béo thơm cùng bột báng, bột khoai dẻo dai và lá dứa, rắc đậu phộng rang giòn.', 'https://thumb.wikimedia.org/wikipedia/commons/thumb/5/52/Ch%C3%A8_chu%E1%BB%91i_20201125.jpg/1280px-Ch%C3%A8_chu%E1%BB%91i_20201125.jpg',
            150, 30, 20, 'de',
            array['trua', 'toi']::text[], 'khac', false, 'thap',
            'Ướp chuối sứ với chút muối và đường trước khi nấu giúp miếng chuối đậm vị và không bị bở nát.', true, 'wiki', 'published',
            'https://vi.wikibooks.org/wiki/N%E1%BA%A5u_%C4%83n:Ch%C3%A8_chu%E1%BB%91i', 'Tuyenduong97, Iosraia, Camlan, XxxNMTxxx, Martin Urbanec (Wikibooks tiếng Việt)', 'CC BY-SA 4.0', 'Biên tập lại các bước chuẩn bị nguyên liệu và nấu chè chuối từ nguồn Wikibooks.',
            'https://commons.wikimedia.org/wiki/File:Ch%C3%A8_chu%E1%BB%91i_20201125.jpg', 'Phương Huy', 'CC BY-SA 4.0'
        )
        returning id into v_recipe_id;

        insert into public.recipe_ingredients (recipe_id, ingredient_id, quantity_text, note, is_optional, position)
        values
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Chuối sứ')) limit 1), '15 trái', 'lột vỏ, ép hơi dẹp hoặc cắt khúc', false, 1),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Đường')) limit 1), '300 g', NULL, false, 2),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Bột báng')) limit 1), '100 g', 'rửa sạch, ngâm 2 giờ', false, 3),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Bột khoai')) limit 1), '100 g', 'rửa sạch, ngâm 2 giờ', false, 4),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Nước cốt dừa')) limit 1), '300 g dừa khô', 'vắt 1 chén nước cốt và 1–2 lít nước dão', false, 5),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Lá dứa')) limit 1), '10 cọng', 'cắt khúc, bó gọn', false, 6),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Muối')) limit 1), '2 muỗng cà phê', NULL, false, 7),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Đậu phộng')) limit 1), '50 g', 'rang chín, giã nhỏ', false, 8);

        insert into public.recipe_steps (recipe_id, step_number, title, instruction)
        values
            (v_recipe_id, 1, 'Sơ chế và ướp chuối', 'Lột vỏ chuối sứ, bỏ xơ, ép hơi dẹp hoặc cắt khúc rồi ướp với muối và đường cho thấm; rửa và ngâm bột báng, bột khoai khoảng 2 giờ; vắt dừa lấy nước cốt và nước dão.'),
            (v_recipe_id, 2, 'Nấu bột báng và chuối', 'Đun sôi nồi nước dão dừa rồi thả bột báng vào nấu trước, sau đó cho bột khoai, chuối ướp và bó lá dứa vào nấu sôi đến khi bột khoai chín trong.'),
            (v_recipe_id, 3, 'Thêm nước cốt dừa và thưởng thức', 'Chế nước cốt dừa vào nồi khuấy đều rồi nhắc xuống, múc ra chén và rắc đậu phộng rang giã nhỏ.');
    end if;
end $$;

-- [70] Chè khúc bạch (khac, is_soup=false)
do $$
declare
    v_recipe_id uuid;
begin
    if not exists (select 1 from public.recipes where source_url = 'https://vi.wikibooks.org/wiki/N%E1%BA%A5u_%C4%83n:Ch%C3%A8_kh%C3%BAc_b%E1%BA%A1ch') then
        insert into public.recipes (
            owner_id, title, description, image_url,
            prep_minutes, cook_minutes, servings, difficulty,
            meal_types, dish_type, is_soup, cost_level,
            tips, time_is_estimate, source_type, status,
            source_url, source_author, source_license, source_changes,
            image_source_url, image_author, image_license
        )
        values (
            NULL, 'Chè khúc bạch', 'Món chè thanh mát gồm những viên thạch sữa tươi whipping cream dẻo mịn vị nguyên bản và trà xanh, chan nước đường phèn lá dứa cùng nhãn và hạnh nhân rang.', 'https://thumb.wikimedia.org/wikipedia/commons/thumb/6/68/Ch%C3%A8_kh%C3%BAc_b%E1%BA%A1ch_%E1%BB%9F_qu%C3%A1n_Th%E1%BA%A3o_Vy_2020_09_06.jpg/1280px-Ch%C3%A8_kh%C3%BAc_b%E1%BA%A1ch_%E1%BB%9F_qu%C3%A1n_Th%E1%BA%A3o_Vy_2020_09_06.jpg',
            260, 20, 5, 'trung_binh',
            array['trua', 'toi']::text[], 'khac', false, 'cao',
            'Nên nấu cách thủy hỗn hợp sữa và gelatin ở lửa nhỏ để sữa không bị sôi mất mùi béo và lọc qua rây trước khi làm lạnh 4 giờ; giữ lạnh chè thay vì dùng đá để giữ nguyên vị béo thanh.', true, 'wiki', 'published',
            'https://vi.wikibooks.org/wiki/N%E1%BA%A5u_%C4%83n:Ch%C3%A8_kh%C3%BAc_b%E1%BA%A1ch', 'Đức Anh (Wikibooks tiếng Việt)', 'CC BY-SA 4.0', 'Tóm lược có hệ thống 4 công đoạn làm thạch trắng, thạch trà xanh, nấu nước đường và hoàn thành từ nguồn Wikibooks.',
            'https://commons.wikimedia.org/wiki/File:Ch%C3%A8_kh%C3%BAc_b%E1%BA%A1ch_%E1%BB%9F_qu%C3%A1n_Th%E1%BA%A3o_Vy_2020_09_06.jpg', 'Phương Huy', 'CC BY-SA 4.0'
        )
        returning id into v_recipe_id;

        insert into public.recipe_ingredients (recipe_id, ingredient_id, quantity_text, note, is_optional, position)
        values
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Sữa tươi')) limit 1), '250 ml', '150 ml ngâm gelatin, 100 ml pha thạch', false, 1),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Kem tươi')) limit 1), '250 ml', 'whipping cream', false, 2),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Gelatin')) limit 1), '15 g', 'dạng bột', false, 3),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Đường phèn')) limit 1), '150 g', '50–60 g nấu thạch, 80–90 g nấu nước đường', false, 4),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Bột trà xanh')) limit 1), '2 g', 'tạo thạch màu xanh', false, 5),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Hạnh nhân')) limit 1), '20 g', 'cắt lát rang vàng', false, 6),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Nhãn')) limit 1), 'Vừa đủ', 'nhãn tươi tách cùi hoặc nhãn hộp', false, 7),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Lá dứa')) limit 1), '6 lá', 'cuộn gọn', false, 8);

        insert into public.recipe_steps (recipe_id, step_number, title, instruction)
        values
            (v_recipe_id, 1, 'Làm thạch sữa trắng và trà xanh', 'Ngâm gelatin trong 150 ml sữa tươi 15 phút cho nở; trộn phần sữa còn lại, kem tươi và 50–60 g đường chia 2 phần: chưng cách thủy phần 1 với một nửa gelatin, lọc qua rây vào khuôn; phần 2 làm tương tự và hòa thêm bột trà xanh, làm lạnh 4 giờ cho đông rồi cắt khúc.'),
            (v_recipe_id, 2, 'Nấu nước đường phèn lá dứa', 'Đun sôi 1 lít nước với 80–90 g đường phèn cho tan hết, thả lá dứa cuộn vào nồi rồi tắt bếp ngay và để nguội.'),
            (v_recipe_id, 3, 'Chuẩn bị nhãn và hạnh nhân', 'Rang vàng hạnh nhân lát trên lửa nhỏ; tách cùi nhãn tươi luộc sơ với nước đường hoặc dùng nhãn hộp.'),
            (v_recipe_id, 4, 'Trình bày', 'Xếp thạch khúc bạch và nhãn vào bát, chan nước đường phèn lá dứa ướp lạnh và rắc hạnh nhân rang lên trên.');
    end if;
end $$;

commit;

-- ----------------------------------------------------------------------------
-- BATCH 8: Công thức 71–80 (10 món)
-- ----------------------------------------------------------------------------
begin;

-- [71] Trứng ốp la (mon_man, is_soup=false)
do $$
declare
    v_recipe_id uuid;
begin
    if not exists (select 1 from public.recipes where source_url = 'https://vi.wikibooks.org/wiki/N%E1%BA%A5u_%C4%83n:Tr%E1%BB%A9ng_%E1%BB%91p_la') then
        insert into public.recipes (
            owner_id, title, description, image_url,
            prep_minutes, cook_minutes, servings, difficulty,
            meal_types, dish_type, is_soup, cost_level,
            tips, time_is_estimate, source_type, status,
            source_url, source_author, source_license, source_changes,
            image_source_url, image_author, image_license
        )
        values (
            NULL, 'Trứng ốp la', 'Món trứng chiên lòng đào nhanh gọn, phổ biến cho bữa sáng kèm bánh mì, cơm nóng hoặc mì.', 'https://upload.wikimedia.org/wikipedia/commons/a/ae/Sunny_side_up_by_yomi955.jpg?utm_source=commons.wikimedia.org&utm_campaign=imageinfo&utm_content=thumbnail_unscaled',
            2, 3, 1, 'de',
            array['sang']::text[], 'mon_man', false, 'thap',
            'Chiên trên lửa vừa và đậy vung chảo khoảng 1 phút giúp lòng trắng chín đều mà lòng đỏ vẫn giữ độ béo mềm.', true, 'wiki', 'published',
            'https://vi.wikibooks.org/wiki/N%E1%BA%A5u_%C4%83n:Tr%E1%BB%A9ng_%E1%BB%91p_la', 'Tuyenduong97, Hakutora, No-ADN-G, ThiênĐế98, AmieKim, Iosraia, Prenn (usurped 2), Phương Huy và 10 thành viên khác cùng 11 cộng tác viên ẩn danh (Wikibooks tiếng Việt)', 'CC BY-SA 4.0', 'Biên tập rõ từng bước theo trình tự chế biến và bổ sung gia vị sử dụng trong phần cách làm.',
            'https://commons.wikimedia.org/wiki/File:Sunny_side_up_by_yomi955.jpg', 'yomi955 from Kyoto', 'CC BY 2.0'
        )
        returning id into v_recipe_id;

        insert into public.recipe_ingredients (recipe_id, ingredient_id, quantity_text, note, is_optional, position)
        values
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Trứng gà')) limit 1), '2 quả', NULL, false, 1),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Dầu ăn')) limit 1), '1 muỗng canh', NULL, false, 2),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Hành lá')) limit 1), '1 ít', 'thái nhỏ', false, 3),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Hành tím')) limit 1), '1 ít', 'thái mỏng để phi thơm', true, 4),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Cà rốt')) limit 1), '1 ít', 'tỉa hoặc thái sợi ăn kèm', true, 5),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Muối')) limit 1), '1 ít', NULL, false, 6),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Tiêu')) limit 1), '1 ít', NULL, false, 7),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Tương ớt')) limit 1), 'Vừa đủ', 'ăn kèm', true, 8);

        insert into public.recipe_steps (recipe_id, step_number, title, instruction)
        values
            (v_recipe_id, 1, 'Làm nóng chảo dầu', 'Đặt chảo lên bếp với lượng dầu ăn vừa đủ, phi thơm nhẹ hành củ nếu thích.'),
            (v_recipe_id, 2, 'Ốp la trứng', 'Đập nhẹ 2 quả trứng vào chảo sao cho giữ nguyên lòng đỏ, rắc ít muối, tiêu và hành lá lên bề mặt.'),
            (v_recipe_id, 3, 'Hoàn thành', 'Đậy vung đến khi lòng trắng chín đều và lòng đỏ đạt độ chín mong muốn, xúc ra đĩa dùng nóng với bánh mì hoặc cơm cùng tương ớt.');
    end if;
end $$;

-- [72] Trứng chiên lá mơ (mon_man, is_soup=false)
do $$
declare
    v_recipe_id uuid;
begin
    if not exists (select 1 from public.recipes where source_url = 'https://vi.wikibooks.org/wiki/N%E1%BA%A5u_%C4%83n:Tr%E1%BB%A9ng_l%C3%A1_m%C6%A1') then
        insert into public.recipes (
            owner_id, title, description, image_url,
            prep_minutes, cook_minutes, servings, difficulty,
            meal_types, dish_type, is_soup, cost_level,
            tips, time_is_estimate, source_type, status,
            source_url, source_author, source_license, source_changes,
            image_source_url, image_author, image_license
        )
        values (
            NULL, 'Trứng chiên lá mơ', 'Món trứng chiên dân dã thơm mùi lá mơ thái nhuyễn, dễ làm và rất đưa cơm trong bữa ăn gia đình.', NULL,
            5, 8, 2, 'de',
            array['trua', 'toi']::text[], 'mon_man', false, 'thap',
            'Chọn lá mơ tươi, không bị sâu dập và thái thật nhuyễn để trứng chiên dễ cuộn, thơm đều.', true, 'wiki', 'published',
            'https://vi.wikibooks.org/wiki/N%E1%BA%A5u_%C4%83n:Tr%E1%BB%A9ng_l%C3%A1_m%C6%A1', 'Cộng tác viên Wikibooks tiếng Việt', 'CC BY-SA 4.0', 'Chuẩn hóa tên món phổ biến (Trứng chiên lá mơ) và biên tập mạch lạc 4 bước từ Wikibooks.',
            NULL, NULL, NULL
        )
        returning id into v_recipe_id;

        insert into public.recipe_ingredients (recipe_id, ingredient_id, quantity_text, note, is_optional, position)
        values
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Trứng gà')) limit 1), '3 quả', NULL, false, 1),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Lá mơ')) limit 1), '100 g', 'chọn lá tươi non', false, 2),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Dầu ăn')) limit 1), '2 muỗng canh', NULL, false, 3),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Nước mắm')) limit 1), '1 muỗng canh', NULL, false, 4),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Muối')) limit 1), '1/2 muỗng cà phê', NULL, false, 5),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Bột ngọt')) limit 1), '1/2 muỗng cà phê', NULL, false, 6),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Tiêu')) limit 1), '1/2 muỗng cà phê', NULL, false, 7);

        insert into public.recipe_steps (recipe_id, step_number, title, instruction)
        values
            (v_recipe_id, 1, 'Sơ chế lá mơ', 'Rửa sạch lá mơ, để thật ráo nước rồi thái nhuyễn.'),
            (v_recipe_id, 2, 'Đánh trứng với gia vị', 'Đập 3 quả trứng gà vào chén, cho lá mơ thái nhuyễn, muối, bột ngọt, tiêu và nước mắm vào khuấy đều.'),
            (v_recipe_id, 3, 'Chiên trứng', 'Làm nóng dầu ăn trong chảo, đổ hỗn hợp trứng lá mơ vào chiên lửa vừa đến khi chín vàng đều hai mặt.'),
            (v_recipe_id, 4, 'Cuộn và thưởng thức', 'Cuộn tròn trứng lại, gắp ra đĩa cắt miếng vừa ăn và dùng nóng với cơm trắng.');
    end if;
end $$;

-- [73] Trứng sốt tôm cà chua (mon_man, is_soup=false)
do $$
declare
    v_recipe_id uuid;
begin
    if not exists (select 1 from public.recipes where source_url = 'https://vi.wikibooks.org/wiki/N%E1%BA%A5u_%C4%83n:Tr%E1%BB%A9ng_s%E1%BB%91t_t%C6%B0%C6%A1ng_%E1%BB%9Bt') then
        insert into public.recipes (
            owner_id, title, description, image_url,
            prep_minutes, cook_minutes, servings, difficulty,
            meal_types, dish_type, is_soup, cost_level,
            tips, time_is_estimate, source_type, status,
            source_url, source_author, source_license, source_changes,
            image_source_url, image_author, image_license
        )
        values (
            NULL, 'Trứng sốt tôm cà chua', 'Trứng gà luộc cắt khoanh rưới sốt tôm tươi băm xào cà chua cay nhẹ, thích hợp ăn với bánh mì hoặc cơm.', NULL,
            15, 7, 2, 'de',
            array['sang', 'trua', 'toi']::text[], 'mon_man', false, 'thap',
            'Luộc trứng song song trong thời gian ướp tôm 15 phút để rút ngắn tổng thời gian nấu.', true, 'wiki', 'published',
            'https://vi.wikibooks.org/wiki/N%E1%BA%A5u_%C4%83n:Tr%E1%BB%A9ng_s%E1%BB%91t_t%C6%B0%C6%A1ng_%E1%BB%9Bt', 'AmieKim, Iosraia, Đức Anh (Wikibooks tiếng Việt)', 'CC BY-SA 4.0', 'Đặt tên phản ánh đúng nguyên liệu chính trong nguồn (trứng luộc, tôm băm, cà chua, ớt) và chia bước theo trình tự.',
            NULL, NULL, NULL
        )
        returning id into v_recipe_id;

        insert into public.recipe_ingredients (recipe_id, ingredient_id, quantity_text, note, is_optional, position)
        values
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Trứng gà')) limit 1), '4 quả', NULL, false, 1),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Tôm tươi')) limit 1), '100 g', 'bóc vỏ, băm thô', false, 2),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Cà chua')) limit 1), '1 quả', 'thái hạt lựu', false, 3),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Ớt')) limit 1), '2 quả', 'thái nhỏ', false, 4),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Tỏi')) limit 1), '1 tép', 'băm nhỏ', false, 5),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Hành lá')) limit 1), 'Vừa đủ', 'thái nhỏ', false, 6),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Gừng')) limit 1), '1 nhánh', 'gọt vỏ, băm nhuyễn', false, 7),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Nước mắm')) limit 1), 'Vừa đủ', NULL, false, 8),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Hạt nêm')) limit 1), 'Vừa đủ', NULL, false, 9),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Đường')) limit 1), 'Vừa đủ', NULL, false, 10),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Tiêu')) limit 1), 'Vừa đủ', NULL, false, 11),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Dầu ăn')) limit 1), 'Vừa đủ', NULL, false, 12);

        insert into public.recipe_steps (recipe_id, step_number, title, instruction)
        values
            (v_recipe_id, 1, 'Ướp tôm', 'Tôm tươi bóc vỏ, rửa sạch, băm thô rồi ướp cùng hạt nêm, tiêu và đường khoảng 15 phút.'),
            (v_recipe_id, 2, 'Luộc trứng', 'Trong lúc ướp tôm, luộc chín 4 quả trứng gà, bóc vỏ và cắt thành khoanh tròn.'),
            (v_recipe_id, 3, 'Nấu sốt tôm cà chua', 'Phi thơm tỏi với dầu ăn, cho tôm vào xào săn rồi thêm cà chua xào tiếp khoảng 5 phút, nêm nước mắm, hạt nêm, đường và cho ớt, gừng, hành lá vào.'),
            (v_recipe_id, 4, 'Trình bày', 'Xếp trứng cắt khoanh ra đĩa, rưới đều sốt tôm cà chua lên trên và dùng nóng với bánh mì hoặc cơm.');
    end if;
end $$;

-- [74] Trứng cút sốt cà chua (mon_man, is_soup=false)
do $$
declare
    v_recipe_id uuid;
begin
    if not exists (select 1 from public.recipes where source_url = 'https://vi.wikibooks.org/wiki/N%E1%BA%A5u_%C4%83n:Tr%E1%BB%A9ng_c%C3%BAt_s%E1%BB%91t_c%C3%A0_chua') then
        insert into public.recipes (
            owner_id, title, description, image_url,
            prep_minutes, cook_minutes, servings, difficulty,
            meal_types, dish_type, is_soup, cost_level,
            tips, time_is_estimate, source_type, status,
            source_url, source_author, source_license, source_changes,
            image_source_url, image_author, image_license
        )
        values (
            NULL, 'Trứng cút sốt cà chua', 'Trứng cút chiên vàng lớp vỏ ngoài, rim thấm trong nước sốt cà chua chua ngọt đậm đà rất hợp bữa cơm gia đình.', NULL,
            15, 15, 4, 'de',
            array['trua', 'toi']::text[], 'mon_man', false, 'thap',
            'Chiên sơ trứng cút sau khi luộc giúp vỏ trứng hơi săn lại, thấm sốt tốt hơn và không bị nát khi đảo.', true, 'wiki', 'published',
            'https://vi.wikibooks.org/wiki/N%E1%BA%A5u_%C4%83n:Tr%E1%BB%A9ng_c%C3%BAt_s%E1%BB%91t_c%C3%A0_chua', 'Đức Anh (Wikibooks tiếng Việt)', 'CC BY-SA 4.0', 'Biên tập lại quy trình luộc, chiên và rim sốt cà chua rõ ràng theo chuẩn Yumie.',
            NULL, NULL, NULL
        )
        returning id into v_recipe_id;

        insert into public.recipe_ingredients (recipe_id, ingredient_id, quantity_text, note, is_optional, position)
        values
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Trứng cút')) limit 1), '30 quả', NULL, false, 1),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Cà chua')) limit 1), '150 g', 'bỏ hạt, cắt nhỏ', false, 2),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Tương cà')) limit 1), '50 g', 'sốt cà chua', false, 3),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Hành tây')) limit 1), '50 g', 'cắt nhỏ', false, 4),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Hành tím')) limit 1), 'Vừa đủ', 'băm nhỏ', false, 5),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Hành lá')) limit 1), 'Vừa đủ', 'để riêng phần đầu hành và lá', false, 6),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Xà lách')) limit 1), 'Vừa đủ', 'ăn kèm', true, 7),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Dầu ăn')) limit 1), '2 muỗng canh', 'thêm dầu để chiên trứng', false, 8),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Hạt nêm')) limit 1), '2 muỗng cà phê', NULL, false, 9),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Đường')) limit 1), '2 muỗng cà phê', NULL, false, 10),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Nước mắm')) limit 1), '1 muỗng cà phê', NULL, false, 11),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Tiêu')) limit 1), '1/3 muỗng cà phê', NULL, false, 12);

        insert into public.recipe_steps (recipe_id, step_number, title, instruction)
        values
            (v_recipe_id, 1, 'Luộc và chiên trứng cút', 'Luộc chín trứng cút, bóc vỏ rồi cho vào chảo dầu chiên sơ cho đến khi bề mặt hơi vàng đều, vớt ra để ráo.'),
            (v_recipe_id, 2, 'Sơ chế rau củ', 'Rửa sạch cà chua, bỏ hạt rồi cắt nhỏ; cắt nhỏ hành tây, hành lá và băm hành tím.'),
            (v_recipe_id, 3, 'Nấu sốt cà chua', 'Phi thơm đầu hành và hành tím băm với 2 muỗng canh dầu ăn, cho hành tây và cà chua vào đảo đều, chế 200 ml nước cùng hạt nêm, đường, nước mắm, tiêu và sốt cà chua đun khoảng 5 phút.'),
            (v_recipe_id, 4, 'Rim trứng cút', 'Cho trứng cút đã chiên vào chảo sốt đảo nhẹ, nấu thêm khoảng 5 phút cho thấm vị, rắc hành lá rồi dùng nóng với cơm và xà lách.');
    end if;
end $$;

-- [75] Trứng cuộn tôm (mon_man, is_soup=false)
do $$
declare
    v_recipe_id uuid;
begin
    if not exists (select 1 from public.recipes where source_url = 'https://vi.wikibooks.org/wiki/N%E1%BA%A5u_%C4%83n:Tr%E1%BB%A9ng_cu%E1%BB%99n_t%C3%B4m') then
        insert into public.recipes (
            owner_id, title, description, image_url,
            prep_minutes, cook_minutes, servings, difficulty,
            meal_types, dish_type, is_soup, cost_level,
            tips, time_is_estimate, source_type, status,
            source_url, source_author, source_license, source_changes,
            image_source_url, image_author, image_license
        )
        values (
            NULL, 'Trứng cuộn tôm', 'Lớp trứng tráng mỏng vàng óng cuộn nhân tôm tươi xay quết cùng cà rốt thái nhỏ, vừa đẹp mắt vừa giàu đạm.', NULL,
            20, 15, 3, 'trung_binh',
            array['trua', 'toi']::text[], 'mon_man', false, 'vua',
            'Chừa khoảng 1 cm mép trứng khi phết nhân tôm để khi cuộn lại nhân không bị trào ra ngoài.', true, 'wiki', 'published',
            'https://vi.wikibooks.org/wiki/N%E1%BA%A5u_%C4%83n:Tr%E1%BB%A9ng_cu%E1%BB%99n_t%C3%B4m', 'Đức Anh (Wikibooks tiếng Việt)', 'CC BY-SA 4.0', 'Bổ sung dầu ăn và bột bắp tùy chọn đúng như hướng dẫn trong phần cách làm.',
            NULL, NULL, NULL
        )
        returning id into v_recipe_id;

        insert into public.recipe_ingredients (recipe_id, ingredient_id, quantity_text, note, is_optional, position)
        values
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Trứng gà')) limit 1), '2 quả', NULL, false, 1),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Tôm tươi')) limit 1), '12 con', 'bóc vỏ, xay nhuyễn', false, 2),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Cà rốt')) limit 1), '1 ít', 'thái hạt lựu nhỏ', false, 3),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Bột bắp')) limit 1), '1 muỗng cà phê', 'giúp tăng độ kết dính', true, 4),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Hạt nêm')) limit 1), 'Vừa đủ', NULL, false, 5),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Tiêu')) limit 1), 'Vừa đủ', NULL, false, 6),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Dầu ăn')) limit 1), 'Vừa đủ', NULL, false, 7);

        insert into public.recipe_steps (recipe_id, step_number, title, instruction)
        values
            (v_recipe_id, 1, 'Chuẩn bị nhân tôm', 'Tôm tươi bóc vỏ, làm sạch chỉ lưng rồi xay nhuyễn, ướp với chút hạt nêm, tiêu xay, cà rốt thái nhỏ và 1 thìa bột bắp nếu thích.'),
            (v_recipe_id, 2, 'Tráng trứng mỏng', 'Đánh tan trứng gà với chút hạt nêm; làm nóng ít dầu ăn trong chảo, đổ trứng láng mỏng và chiên chín vàng rồi tắt bếp.'),
            (v_recipe_id, 3, 'Phết nhân và cuộn', 'Đợi trứng nguội bớt, phết đều phần thịt tôm lên mặt trứng (chừa viền mép khoảng 1 cm) rồi cuộn tròn nhẹ nhàng và hấp hoặc áp chảo chín nhân trước khi cắt khoanh.');
    end if;
end $$;

-- [76] Cơm rang trứng (mon_man, is_soup=false)
do $$
declare
    v_recipe_id uuid;
begin
    if not exists (select 1 from public.recipes where source_url = 'https://vi.wikibooks.org/wiki/N%E1%BA%A5u_%C4%83n:C%C6%A1m_rang') then
        insert into public.recipes (
            owner_id, title, description, image_url,
            prep_minutes, cook_minutes, servings, difficulty,
            meal_types, dish_type, is_soup, cost_level,
            tips, time_is_estimate, source_type, status,
            source_url, source_author, source_license, source_changes,
            image_source_url, image_author, image_license
        )
        values (
            NULL, 'Cơm rang trứng', 'Cơm chiên trứng nhanh gọn với cơm nguội, hành lá, xà lách thái nhỏ và tiêu thơm cho bữa ăn 15 phút.', NULL,
            5, 10, 3, 'de',
            array['sang', 'trua', 'toi']::text[], 'mon_man', false, 'thap',
            'Dùng cơm nguội để tơi hạt; đảo đều trên lửa vừa đến khi hạt cơm săn vàng mới thêm rau và gia vị.', true, 'wiki', 'published',
            'https://vi.wikibooks.org/wiki/N%E1%BA%A5u_%C4%83n:C%C6%A1m_rang', 'Cộng tác viên Wikibooks tiếng Việt', 'CC BY-SA 4.0', 'Bổ sung cơm nguội, dầu ăn và hành tím đúng theo phần thực hiện trong nguồn Wikibooks.',
            NULL, NULL, NULL
        )
        returning id into v_recipe_id;

        insert into public.recipe_ingredients (recipe_id, ingredient_id, quantity_text, note, is_optional, position)
        values
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Cơm nguội')) limit 1), '3 chén', NULL, false, 1),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Trứng gà')) limit 1), '1–2 quả', NULL, false, 2),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Xà lách')) limit 1), '1 ít', 'dạng bắp, thái nhỏ', false, 3),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Hành lá')) limit 1), 'Vừa đủ', 'lấy đầu hành và lá thái nhỏ', false, 4),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Dầu ăn')) limit 1), 'Vừa đủ', NULL, false, 5),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Muối')) limit 1), 'Vừa đủ', NULL, false, 6),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Bột ngọt')) limit 1), 'Vừa đủ', NULL, false, 7),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Tiêu')) limit 1), 'Vừa đủ', NULL, false, 8);

        insert into public.recipe_steps (recipe_id, step_number, title, instruction)
        values
            (v_recipe_id, 1, 'Phi hành và chiên trứng', 'Làm nóng chảo với dầu ăn, phi thơm đầu hành rồi đập trứng vào đảo tơi.'),
            (v_recipe_id, 2, 'Rang cơm', 'Cho cơm nguội vào đảo đều trên lửa vừa đến khi hạt cơm tơi vàng.'),
            (v_recipe_id, 3, 'Hoàn thành', 'Thêm rau xà lách thái nhỏ, nêm muối, bột ngọt vừa ăn, cho ra đĩa và rắc thêm tiêu xay.');
    end if;
end $$;

-- [77] Cơm chiên tôm trứng (mon_man, is_soup=false)
do $$
declare
    v_recipe_id uuid;
begin
    if not exists (select 1 from public.recipes where source_url = 'https://en.wikibooks.org/wiki/Cookbook:Com_Chien_(Vietnamese_Fried_Rice)') then
        insert into public.recipes (
            owner_id, title, description, image_url,
            prep_minutes, cook_minutes, servings, difficulty,
            meal_types, dish_type, is_soup, cost_level,
            tips, time_is_estimate, source_type, status,
            source_url, source_author, source_license, source_changes,
            image_source_url, image_author, image_license
        )
        values (
            NULL, 'Cơm chiên tôm trứng', 'Cơm chiên kiểu Việt thơm mùi tỏi ớt với tôm cắt hạt lựu, cà rốt, đậu Hà Lan, trứng đánh tơi và trứng ốp la ăn kèm.', 'https://upload.wikimedia.org/wikipedia/commons/d/d1/Com_chien.jpg?utm_source=commons.wikimedia.org&utm_campaign=imageinfo&utm_content=thumbnail_unscaled',
            15, 15, 5, 'de',
            array['sang', 'trua', 'toi']::text[], 'mon_man', false, 'vua',
            'Xào tôm và rau củ trước khi trộn cơm để hạt cơm giữ được độ khô tơi và thấm đều gia vị.', true, 'wiki', 'published',
            'https://en.wikibooks.org/wiki/Cookbook:Com_Chien_(Vietnamese_Fried_Rice)', 'AdoniTzedek (Wikibooks Cookbook)', 'CC BY-SA 4.0', 'Dịch sang tiếng Việt, chuẩn hóa nguyên liệu (giữ đậu Hà Lan và bổ sung trứng ốp la ăn kèm đúng công thức gốc).',
            'https://commons.wikimedia.org/wiki/File:Com_chien.jpg', 'The original uploader was Triwikanto at English Wikibooks.', 'CC BY 3.0'
        )
        returning id into v_recipe_id;

        insert into public.recipe_ingredients (recipe_id, ingredient_id, quantity_text, note, is_optional, position)
        values
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Cơm nguội')) limit 1), '600 g', NULL, false, 1),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Tôm tươi')) limit 1), '200 g', 'cắt hạt lựu nhỏ', false, 2),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Trứng gà')) limit 1), '3 quả', '2 quả đánh tan trộn cơm, 1 quả ốp la ăn kèm', false, 3),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Cà rốt')) limit 1), '100 g', 'thái hạt lựu', false, 4),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Đậu Hà Lan')) limit 1), '100 g', NULL, false, 5),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Hành boa rô')) limit 1), '2 cây', 'băm nhỏ', false, 6),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Tỏi')) limit 1), '3 tép', 'băm nhỏ', false, 7),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Ớt')) limit 1), '2 quả', 'ớt đỏ băm nhỏ', false, 8),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Dầu ăn')) limit 1), '3 muỗng canh', NULL, false, 9),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Hạt nêm')) limit 1), '2 muỗng canh', 'bột nêm gà hoặc hạt nêm', false, 10),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Muối')) limit 1), '1 muỗng canh', 'gia giảm theo khẩu vị', false, 11),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Tiêu')) limit 1), '1 muỗng canh', 'gia giảm theo khẩu vị', false, 12);

        insert into public.recipe_steps (recipe_id, step_number, title, instruction)
        values
            (v_recipe_id, 1, 'Phi thơm gia vị', 'Đun nóng dầu ăn trong chảo chống dính, xào thơm tỏi, ớt và hành boa rô trong khoảng 1 phút.'),
            (v_recipe_id, 2, 'Xào nhân tôm rau', 'Cho tôm, cà rốt và đậu Hà Lan vào đảo đều rồi thêm trứng đã đánh tan trộn cho chín tơi.'),
            (v_recipe_id, 3, 'Chiên cơm và trình bày', 'Cho cơm vào đảo đều cùng muối, tiêu và hạt nêm đến khi hòa quyện; múc ra đĩa dùng kèm trứng ốp la.');
    end if;
end $$;

-- [78] Cơm tấm sườn nướng (mon_man, is_soup=false)
do $$
declare
    v_recipe_id uuid;
begin
    if not exists (select 1 from public.recipes where source_url = 'https://vi.wikibooks.org/wiki/N%E1%BA%A5u_%C4%83n:C%C6%A1m_t%E1%BA%A5m') then
        insert into public.recipes (
            owner_id, title, description, image_url,
            prep_minutes, cook_minutes, servings, difficulty,
            meal_types, dish_type, is_soup, cost_level,
            tips, time_is_estimate, source_type, status,
            source_url, source_author, source_license, source_changes,
            image_source_url, image_author, image_license
        )
        values (
            NULL, 'Cơm tấm sườn nướng', 'Món cơm tấm quen thuộc của miền Nam với sườn cốt lết nướng thơm lừng, rưới mỡ hành và nước mắm chua ngọt nấu sánh.', 'https://thumb.wikimedia.org/wikipedia/commons/thumb/b/b0/C%C6%A1m_T%E1%BA%A5m%2C_Da_Nang%2C_Vietnam.jpg/1280px-C%C6%A1m_T%E1%BA%A5m%2C_Da_Nang%2C_Vietnam.jpg?utm_source=commons.wikimedia.org&utm_campaign=imageinfo&utm_content=thumbnail',
            135, 25, 4, 'trung_binh',
            array['sang', 'trua', 'toi']::text[], 'mon_man', false, 'vua',
            'Trong lúc ướp sườn ít nhất 2 giờ, nấu cơm tấm và thắng nước mắm sánh trước; thỉnh thoảng phết nước ướp khi nướng để sườn không bị khô.', true, 'wiki', 'published',
            'https://vi.wikibooks.org/wiki/N%E1%BA%A5u_%C4%83n:C%C6%A1m_t%E1%BA%A5m', 'Tuyenduong97, AmieKim, Iosraia, Apple, Eternal Dragon, Bongdentoiac, Ngoclong19, Hungda và 7 thành viên khác cùng 8 cộng tác viên ẩn danh (Wikibooks tiếng Việt)', 'CC BY-SA 4.0', 'Chú thích rõ dùng nước mắm cho bước làm nước mắm và biên tập thành 4 bước gọn rõ.',
            'https://commons.wikimedia.org/wiki/File:C%C6%A1m_T%E1%BA%A5m,_Da_Nang,_Vietnam.jpg', 'Christopher Crouzet', 'CC BY-SA 4.0'
        )
        returning id into v_recipe_id;

        insert into public.recipe_ingredients (recipe_id, ingredient_id, quantity_text, note, is_optional, position)
        values
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Thịt cốt lết')) limit 1), '500 g', 'cắt lát dày khoảng 1,5 cm', false, 1),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Gạo tấm')) limit 1), '1/2 lon', NULL, false, 2),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Hành lá')) limit 1), 'Vừa đủ', 'làm 2 muỗng canh mỡ hành', false, 3),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Hành tím')) limit 1), '1 ít', 'băm cùng tỏi để ướp thịt', false, 4),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Tỏi')) limit 1), 'Vừa đủ', 'một phần ướp thịt, một phần băm pha nước mắm', false, 5),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Ớt')) limit 1), 'Vừa đủ', 'băm nhỏ pha nước mắm', false, 6),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Nước mắm')) limit 1), 'Vừa đủ', 'nấu nước mắm chấm', false, 7),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Đường')) limit 1), '2 muỗng canh', 'thêm đường nấu nước mắm', false, 8),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Dầu ăn')) limit 1), '2 muỗng canh', 'mỡ nước hoặc dầu ăn', false, 9),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Muối')) limit 1), '1/2 muỗng cà phê', NULL, false, 10),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Bột ngọt')) limit 1), '1/2 muỗng cà phê', NULL, false, 11),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Tiêu')) limit 1), 'Vừa đủ', NULL, false, 12),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Dưa leo')) limit 1), 'Vừa đủ', 'cắt lát ăn kèm', true, 13),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Cà chua')) limit 1), 'Vừa đủ', 'cắt lát ăn kèm', true, 14);

        insert into public.recipe_steps (recipe_id, step_number, title, instruction)
        values
            (v_recipe_id, 1, 'Sơ chế và ướp sườn', 'Rửa sạch sườn cốt lết, cắt mỏng khoảng 1,5 cm rồi ướp đều với mỡ nước, muối, đường, bột ngọt, hành tỏi băm và tiêu trong ít nhất 2 giờ.'),
            (v_recipe_id, 2, 'Nấu cơm tấm', 'Vo sạch gạo tấm rồi nấu chín tơi trong nồi với lượng nước vừa phải.'),
            (v_recipe_id, 3, 'Nướng sườn và nấu nước mắm', 'Nướng sườn trên than hoa hoặc lò nướng đến khi chín vàng đều hai mặt, thỉnh thoảng phết thêm gia vị ướp; nấu nước mắm với đường khoảng 10 phút cho hơi sánh rồi để nguội, thêm tỏi ớt băm.'),
            (v_recipe_id, 4, 'Trình bày', 'Xới cơm tấm ra đĩa, xếp sườn nướng, rưới mỡ hành và dọn kèm dưa leo, cà chua cùng nước mắm ớt.');
    end if;
end $$;

-- [79] Phở cuốn thịt bò (khac, is_soup=false)
do $$
declare
    v_recipe_id uuid;
begin
    if not exists (select 1 from public.recipes where source_url = 'https://vi.wikibooks.org/wiki/N%E1%BA%A5u_%C4%83n:Ph%E1%BB%9F_cu%E1%BB%91n') then
        insert into public.recipes (
            owner_id, title, description, image_url,
            prep_minutes, cook_minutes, servings, difficulty,
            meal_types, dish_type, is_soup, cost_level,
            tips, time_is_estimate, source_type, status,
            source_url, source_author, source_license, source_changes,
            image_source_url, image_author, image_license
        )
        values (
            NULL, 'Phở cuốn thịt bò', 'Bánh phở tươi cuộn thịt bò xào gừng tỏi mềm thơm cùng xà lách và rau thơm thanh mát, dễ làm tại nhà.', NULL,
            15, 5, NULL, 'de',
            array['trua', 'toi']::text[], 'khac', false, 'vua',
            'Xào thịt bò nhanh tay trên lửa lớn đến khi vừa chín tới để thịt mềm ngọt và không bị dai.', true, 'wiki', 'published',
            'https://vi.wikibooks.org/wiki/N%E1%BA%A5u_%C4%83n:Ph%E1%BB%9F_cu%E1%BB%91n', 'Đức Anh (Wikibooks tiếng Việt)', 'CC BY-SA 4.0', 'Bổ sung phân tách định lượng và 3 bước xào bò, cuốn phở rõ ràng.',
            NULL, NULL, NULL
        )
        returning id into v_recipe_id;

        insert into public.recipe_ingredients (recipe_id, ingredient_id, quantity_text, note, is_optional, position)
        values
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Thịt bò thăn')) limit 1), '200 g', 'thái lát mỏng', false, 1),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Bánh phở')) limit 1), '400 g', 'loại bánh phở lá để cuốn', false, 2),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Gừng')) limit 1), '1 củ', 'băm nhỏ', false, 3),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Tỏi')) limit 1), '1–2 củ', 'băm nhỏ', false, 4),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Xà lách')) limit 1), 'Vừa đủ', 'rửa sạch', false, 5),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Ngò rí')) limit 1), 'Vừa đủ', 'rau thơm ăn kèm', false, 6),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Dầu ăn')) limit 1), 'Vừa đủ', NULL, false, 7),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Muối')) limit 1), 'Vừa đủ', 'bột canh nêm thịt', false, 8);

        insert into public.recipe_steps (recipe_id, step_number, title, instruction)
        values
            (v_recipe_id, 1, 'Sơ chế rau và thịt bò', 'Rửa sạch xà lách và rau thơm, ngâm nước muối loãng 8–10 phút rồi để ráo; thịt bò thấm khô, thái mỏng và trộn đều với một nửa lượng tỏi, gừng băm cùng chút dầu ăn.'),
            (v_recipe_id, 2, 'Xào thịt bò', 'Đun nóng dầu ăn, phi thơm phần gừng tỏi còn lại rồi cho thịt bò vào đảo nhanh tay với lửa lớn, nêm nhạt và trút ra ngay khi vừa chín tới.'),
            (v_recipe_id, 3, 'Cuốn phở', 'Trải phẳng từng lá bánh phở lên đĩa, xếp rau sống và thịt bò lên trên rồi cuộn chặt tay, dùng kèm nước chấm chua ngọt.');
    end if;
end $$;

-- [80] Bánh đúc nóng (khac, is_soup=false)
do $$
declare
    v_recipe_id uuid;
begin
    if not exists (select 1 from public.recipes where source_url = 'https://vi.wikibooks.org/wiki/N%E1%BA%A5u_%C4%83n:B%C3%A1nh_%C4%91%C3%BAc_n%C3%B3ng') then
        insert into public.recipes (
            owner_id, title, description, image_url,
            prep_minutes, cook_minutes, servings, difficulty,
            meal_types, dish_type, is_soup, cost_level,
            tips, time_is_estimate, source_type, status,
            source_url, source_author, source_license, source_changes,
            image_source_url, image_author, image_license
        )
        values (
            NULL, 'Bánh đúc nóng', 'Món bánh truyền thống miền Bắc với phần bột gạo khuấy dẻo mịn ăn nóng cùng thịt heo băm, hành phi và nước mắm chua ngọt.', 'https://upload.wikimedia.org/wikipedia/commons/0/00/Banhduc-northern.jpg?utm_source=commons.wikimedia.org&utm_campaign=imageinfo&utm_content=thumbnail_unscaled',
            15, 30, NULL, 'trung_binh',
            array['sang', 'trua']::text[], 'khac', false, 'thap',
            'Khuấy liên tục trên lửa nhỏ khi nấu bột để bánh đúc dẻo mịn và không bị vón cục dưới đáy nồi.', true, 'wiki', 'published',
            'https://vi.wikibooks.org/wiki/N%E1%BA%A5u_%C4%83n:B%C3%A1nh_%C4%91%C3%BAc_n%C3%B3ng', 'Plutus (Wikibooks tiếng Việt)', 'CC BY-SA 4.0', 'Chuẩn hóa tên nguyên liệu và thêm đường/dầu ăn phù hợp cho bước xào thịt và pha nước mắm chua ngọt.',
            'https://commons.wikimedia.org/wiki/File:Banhduc-northern.jpg', 'Flickr user: hongnhung106 ( https://www.flickr.com/photos/53433754@N00/ )', 'CC BY 2.0'
        )
        returning id into v_recipe_id;

        insert into public.recipe_ingredients (recipe_id, ingredient_id, quantity_text, note, is_optional, position)
        values
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Bột gạo')) limit 1), '200 g', NULL, false, 1),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Thịt heo xay')) limit 1), '100 g', NULL, false, 2),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Hành phi')) limit 1), '1 muỗng canh', NULL, false, 3),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Muối')) limit 1), '1/2 muỗng cà phê', NULL, false, 4),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Nước mắm')) limit 1), '1 muỗng canh', 'pha nước chấm', false, 5),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Tiêu')) limit 1), '1 ít', NULL, false, 6),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Ngò rí')) limit 1), '1 ít', 'rau thơm ăn kèm', false, 7),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Dầu ăn')) limit 1), 'Vừa đủ', 'để xào thịt', false, 8);

        insert into public.recipe_steps (recipe_id, step_number, title, instruction)
        values
            (v_recipe_id, 1, 'Khuấy tan bột', 'Hòa 200 g bột gạo với 500 ml nước lọc và 1/2 muỗng cà phê muối cho tan mịn hoàn toàn.'),
            (v_recipe_id, 2, 'Nấu bánh đúc', 'Đun nồi bột trên lửa nhỏ, khuấy đều tay liên tục cho đến khi bột chín dẻo sánh mịn.'),
            (v_recipe_id, 3, 'Xào nhân và trình bày', 'Xào chín thịt heo băm, múc bánh đúc nóng ra bát, xếp thịt băm, hành phi, tiêu, rau thơm và chan nước mắm pha ấm lên trên.');
    end if;
end $$;

commit;

-- ----------------------------------------------------------------------------
-- BATCH 9: Công thức 81–90 (10 món)
-- ----------------------------------------------------------------------------
begin;

-- [81] Bún gạo xào tôm trứng (mon_man, is_soup=false)
do $$
declare
    v_recipe_id uuid;
begin
    if not exists (select 1 from public.recipes where source_url = 'https://vi.wikibooks.org/wiki/N%E1%BA%A5u_%C4%83n:B%C3%BAn_g%E1%BA%A1o_x%C3%A0o_t%C3%B4m_tr%E1%BB%A9ng') then
        insert into public.recipes (
            owner_id, title, description, image_url,
            prep_minutes, cook_minutes, servings, difficulty,
            meal_types, dish_type, is_soup, cost_level,
            tips, time_is_estimate, source_type, status,
            source_url, source_author, source_license, source_changes,
            image_source_url, image_author, image_license
        )
        values (
            NULL, 'Bún gạo xào tôm trứng', 'Món bún gạo xào nhanh gọn với tôm sú áp chảo và trứng tráng thái miếng tam giác thấm vị dầu hào.', NULL,
            15, 15, 1, 'de',
            array['sang', 'trua', 'toi']::text[], 'mon_man', false, 'vua',
            'Xả nước lạnh ngay sau khi trụng bún gạo và để thật ráo giúp sợi bún tơi, không bị dính khi xào.', true, 'wiki', 'published',
            'https://vi.wikibooks.org/wiki/N%E1%BA%A5u_%C4%83n:B%C3%BAn_g%E1%BA%A1o_x%C3%A0o_t%C3%B4m_tr%E1%BB%A9ng', 'Cộng tác viên Wikibooks tiếng Việt', 'CC BY-SA 4.0', 'Biên tập rõ từng công đoạn ngâm bún, chiên trứng, xào tôm và trộn đều.',
            NULL, NULL, NULL
        )
        returning id into v_recipe_id;

        insert into public.recipe_ingredients (recipe_id, ingredient_id, quantity_text, note, is_optional, position)
        values
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Bún khô')) limit 1), '1 vắt', 'bún gạo khô', false, 1),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Tôm tươi')) limit 1), '4 con', 'tôm sú bóc vỏ', false, 2),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Trứng gà')) limit 1), '1 quả', NULL, false, 3),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Hành tím')) limit 1), '1 củ', 'cắt nhỏ', false, 4),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Hành lá')) limit 1), 'Vừa đủ', 'xắt nhuyễn', false, 5),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Dầu hào')) limit 1), '1 muỗng cà phê', NULL, false, 6),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Hạt nêm')) limit 1), '1,5 muỗng cà phê', NULL, false, 7),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Dầu ăn')) limit 1), 'Vừa đủ', NULL, false, 8);

        insert into public.recipe_steps (recipe_id, step_number, title, instruction)
        values
            (v_recipe_id, 1, 'Trụng và ướp bún gạo', 'Ngâm bún gạo trong nước sôi pha chút dầu ăn khoảng 2 phút rồi xả nước lạnh, để thật ráo và trộn với 1 muỗng cà phê dầu hào cùng 1 muỗng cà phê hạt nêm.'),
            (v_recipe_id, 2, 'Chiên trứng mỏng', 'Đánh tan trứng với hành lá xắt nhuyễn và 1/2 muỗng cà phê hạt nêm, tráng mỏng chín vàng rồi cuộn lại cắt miếng tam giác nhỏ.'),
            (v_recipe_id, 3, 'Xào tôm và bún', 'Phi thơm hành tím với dầu ăn rồi vớt ra; xào tôm vừa vàng tới sau đó cho bún gạo vào xào nóng đến khi hơi xém cạnh, bày ra đĩa xếp xen kẽ tôm và trứng.');
    end if;
end $$;

-- [82] Canh nấm đậu hũ trứng (mon_nuoc, is_soup=true)
do $$
declare
    v_recipe_id uuid;
begin
    if not exists (select 1 from public.recipes where source_url = 'https://vi.wikibooks.org/wiki/N%E1%BA%A5u_%C4%83n:Canh_n%E1%BA%A5m_%C4%91%E1%BA%ADu_ph%E1%BB%A5') then
        insert into public.recipes (
            owner_id, title, description, image_url,
            prep_minutes, cook_minutes, servings, difficulty,
            meal_types, dish_type, is_soup, cost_level,
            tips, time_is_estimate, source_type, status,
            source_url, source_author, source_license, source_changes,
            image_source_url, image_author, image_license
        )
        values (
            NULL, 'Canh nấm đậu hũ trứng', 'Món canh thanh nhẹ kết hợp đậu hũ trắng, nấm đông cô, nấm mèo, măng tươi và vân trứng gà đánh tan hài hòa vị chua cay nhẹ.', NULL,
            8, 7, 6, 'de',
            array['trua', 'toi']::text[], 'mon_nuoc', true, 'thap',
            'Rót trứng đánh tan thật chậm kết hợp khuấy vòng tròn nhẹ tay để tạo các sợi vân trứng dài và mịn; có thể ngâm sẵn nấm đông cô khô trước khi nấu.', true, 'wiki', 'published',
            'https://vi.wikibooks.org/wiki/N%E1%BA%A5u_%C4%83n:Canh_n%E1%BA%A5m_%C4%91%E1%BA%ADu_ph%E1%BB%A5', 'NewUniverse (Wikibooks tiếng Việt)', 'CC BY-SA 4.0', 'Điều chỉnh tên gọi thành Canh nấm đậu hũ trứng để phản ánh đúng nguyên liệu có trứng gà, tránh nhầm lẫn với món chay.',
            NULL, NULL, NULL
        )
        returning id into v_recipe_id;

        insert into public.recipe_ingredients (recipe_id, ingredient_id, quantity_text, note, is_optional, position)
        values
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Đậu hũ')) limit 1), '1 miếng', 'đậu hũ trắng cắt dải mỏng', false, 1),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Trứng gà')) limit 1), '2 quả', 'đánh tan', false, 2),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Nấm mèo')) limit 1), '2 chén', 'nấm tươi hoặc đã ngâm, thái lát mỏng', false, 3),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Nấm đông cô')) limit 1), '6 tai', 'ngâm nước nóng, thái mỏng', false, 4),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Măng tươi')) limit 1), '1/2 chén', 'thái lát', false, 5),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Gừng')) limit 1), '3 lát', NULL, false, 6),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Tỏi')) limit 1), '2 tép', 'đập dập', false, 7),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Ớt')) limit 1), '1 quả', 'bỏ hạt, thái nhỏ', false, 8),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Hành lá')) limit 1), '2 cây', 'cắt nhỏ', false, 9),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Ngò rí')) limit 1), '1/4 chén', 'cắt nhỏ', false, 10),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Hạt nêm chay')) limit 1), '5 muỗng canh', 'hạt nêm nấm (gia giảm theo khẩu vị)', false, 11),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Nước tương')) limit 1), '2 muỗng canh', NULL, false, 12),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Giấm')) limit 1), '3 muỗng canh', 'giấm gạo hoặc giấm đỏ', false, 13),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Dầu mè')) limit 1), '1/2 muỗng cà phê', NULL, false, 14),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Tiêu')) limit 1), 'Vừa đủ', NULL, false, 15);

        insert into public.recipe_steps (recipe_id, step_number, title, instruction)
        values
            (v_recipe_id, 1, 'Nấu nước dùng nấm và măng', 'Cho 5 chén nước cùng hạt nêm, nấm mèo, măng tươi, gừng, tỏi, ớt và chút nước tương vào nồi, đun sôi rồi hạ nhỏ lửa.'),
            (v_recipe_id, 2, 'Ướp đậu hũ', 'Trộn phần nước tương còn lại với giấm và dầu mè rồi cho các miếng đậu hũ vào đảo nhẹ cho thấm.'),
            (v_recipe_id, 3, 'Hoàn thành canh vân trứng', 'Đun sôi lại nước dùng, thả nấm đông cô và toàn bộ đậu hũ cùng nước ướp vào; từ từ rót trứng đánh tan và khuấy nhẹ tạo vân mỏng, nêm tiêu và rắc hành lá, ngò rí.');
    end if;
end $$;

-- [83] Canh nghêu rau răm (mon_nuoc, is_soup=true)
do $$
declare
    v_recipe_id uuid;
begin
    if not exists (select 1 from public.recipes where source_url = 'https://vi.wikibooks.org/wiki/N%E1%BA%A5u_%C4%83n:Canh_ngh%C3%AAu_rau_r%C4%83m') then
        insert into public.recipes (
            owner_id, title, description, image_url,
            prep_minutes, cook_minutes, servings, difficulty,
            meal_types, dish_type, is_soup, cost_level,
            tips, time_is_estimate, source_type, status,
            source_url, source_author, source_license, source_changes,
            image_source_url, image_author, image_license
        )
        values (
            NULL, 'Canh nghêu rau răm', 'Canh nghêu ngọt thanh nấu cùng cà chua, đậu hũ non mềm mượt và mùi thơm đặc trưng của rau răm.', NULL,
            8, 7, 2, 'de',
            array['trua', 'toi']::text[], 'mon_nuoc', true, 'thap',
            'Ngâm nghêu trước cho nhả sạch cát và giữ lại phần nước luộc nghêu lắng trong để canh có vị ngọt tự nhiên.', true, 'wiki', 'published',
            'https://vi.wikibooks.org/wiki/N%E1%BA%A5u_%C4%83n:Canh_ngh%C3%AAu_rau_r%C4%83m', 'AmieKim, Iosraia, PentelandMartin (Wikibooks tiếng Việt)', 'CC BY-SA 4.0', 'Chuẩn hóa tên nguyên liệu (bột canh quy về muối) và biên tập thành 3 bước rõ ràng.',
            NULL, NULL, NULL
        )
        returning id into v_recipe_id;

        insert into public.recipe_ingredients (recipe_id, ingredient_id, quantity_text, note, is_optional, position)
        values
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Nghêu')) limit 1), '500 g', 'ngâm rửa sạch cát', false, 1),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Đậu hũ')) limit 1), '1 miếng', 'đậu hũ non hoặc đậu hũ trứng', false, 2),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Cà chua')) limit 1), '1 quả lớn', 'cắt múi cau', false, 3),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Rau răm')) limit 1), '1/2 chén', 'thái nhỏ', false, 4),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Hành tím')) limit 1), '1/2 muỗng canh', 'băm nhỏ', false, 5),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Muối')) limit 1), '2,5 muỗng cà phê', 'hoặc bột canh', false, 6),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Tiêu')) limit 1), '1/4 muỗng cà phê', NULL, false, 7),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Dầu ăn')) limit 1), '1/2 muỗng canh', NULL, false, 8);

        insert into public.recipe_steps (recipe_id, step_number, title, instruction)
        values
            (v_recipe_id, 1, 'Luộc tách thịt nghêu', 'Rửa sạch nghêu rồi luộc vừa há vỏ, vớt nghêu gỡ lấy thịt và giữ lại phần nước luộc trong; thái nhỏ rau răm, cắt múi cau cà chua và xắt miếng đậu hũ.'),
            (v_recipe_id, 2, 'Nấu canh với cà chua và đậu hũ', 'Phi thơm hành tím với dầu ăn, cho cà chua vào xào lấy màu rồi chế nước luộc nghêu vào, thêm đậu hũ đun sôi nhẹ và nêm gia vị vừa ăn.'),
            (v_recipe_id, 3, 'Hoàn thành', 'Cho thịt nghêu vào đảo đều rồi tắt bếp ngay để nghêu không bị dai, múc ra tô rắc rau răm và tiêu xay.');
    end if;
end $$;

-- [84] Canh mướp bò viên (mon_nuoc, is_soup=true)
do $$
declare
    v_recipe_id uuid;
begin
    if not exists (select 1 from public.recipes where source_url = 'https://vi.wikibooks.org/wiki/N%E1%BA%A5u_%C4%83n:Canh_m%C6%B0%E1%BB%9Bp_b%C3%B2_vi%C3%AAn') then
        insert into public.recipes (
            owner_id, title, description, image_url,
            prep_minutes, cook_minutes, servings, difficulty,
            meal_types, dish_type, is_soup, cost_level,
            tips, time_is_estimate, source_type, status,
            source_url, source_author, source_license, source_changes,
            image_source_url, image_author, image_license
        )
        values (
            NULL, 'Canh mướp bò viên', 'Món canh gia đình ngọt nước từ xương heo hầm sơ cùng cải trắng, mướp hương mềm và bò viên cắt miếng.', NULL,
            10, 10, NULL, 'de',
            array['trua', 'toi']::text[], 'mon_nuoc', true, 'vua',
            'Cho mướp vào sau cùng khi nước canh đã sôi và nấu vừa mềm tới để mướp giữ màu xanh và độ ngọt.', true, 'wiki', 'published',
            'https://vi.wikibooks.org/wiki/N%E1%BA%A5u_%C4%83n:Canh_m%C6%B0%E1%BB%9Bp_b%C3%B2_vi%C3%AAn', 'NewUniverse (Wikibooks tiếng Việt)', 'CC BY-SA 4.0', 'Chuẩn hóa tên Cải trắng thành Củ cải trắng và sắp xếp 3 bước rõ ràng.',
            NULL, NULL, NULL
        )
        returning id into v_recipe_id;

        insert into public.recipe_ingredients (recipe_id, ingredient_id, quantity_text, note, is_optional, position)
        values
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Xương heo')) limit 1), 'Vừa đủ', 'xương cổ', false, 1),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Mướp')) limit 1), 'Vừa đủ', 'gọt vỏ, cắt khúc', false, 2),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Củ cải trắng')) limit 1), 'Vừa đủ', 'cắt miếng', false, 3),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Bò viên')) limit 1), 'Vừa đủ', 'cắt đôi hoặc miếng vừa ăn', false, 4),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Hành lá')) limit 1), 'Vừa đủ', 'thái nhỏ', false, 5),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Hạt nêm')) limit 1), 'Vừa đủ', NULL, false, 6),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Đường')) limit 1), 'Vừa đủ', NULL, false, 7),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Muối')) limit 1), 'Vừa đủ', NULL, false, 8),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Tiêu')) limit 1), 'Vừa đủ', NULL, false, 9);

        insert into public.recipe_steps (recipe_id, step_number, title, instruction)
        values
            (v_recipe_id, 1, 'Nấu nước dùng xương', 'Cho xương heo và một phần củ cải trắng vào nồi nấu sôi, hớt sạch bọt rồi nêm chút hạt nêm, đường và muối.'),
            (v_recipe_id, 2, 'Nấu bò viên và mướp', 'Chuyển nước dùng trong sang nồi nấu canh, cho bò viên cắt miếng vào đun sôi rồi thêm phần củ cải trắng còn lại và mướp vào nấu vừa chín mềm.'),
            (v_recipe_id, 3, 'Hoàn thành', 'Nêm nếm lại cho vừa khẩu vị gia đình, múc canh ra tô và rắc hành lá, tiêu xay lên trên.');
    end if;
end $$;

-- [85] Canh bắp cải cuộn thịt (mon_nuoc, is_soup=true)
do $$
declare
    v_recipe_id uuid;
begin
    if not exists (select 1 from public.recipes where source_url = 'https://vi.wikibooks.org/wiki/N%E1%BA%A5u_%C4%83n:Canh_b%E1%BA%AFp_c%E1%BA%A3i_cu%E1%BB%99n_th%E1%BB%8Bt') then
        insert into public.recipes (
            owner_id, title, description, image_url,
            prep_minutes, cook_minutes, servings, difficulty,
            meal_types, dish_type, is_soup, cost_level,
            tips, time_is_estimate, source_type, status,
            source_url, source_author, source_license, source_changes,
            image_source_url, image_author, image_license
        )
        values (
            NULL, 'Canh bắp cải cuộn thịt', 'Lá bắp cải chần mềm cuộn nhân thịt bằm ướp đậm đà, buộc bằng cọng hành lá xanh và hầm chín ngọt thanh.', 'https://thumb.wikimedia.org/wikipedia/commons/thumb/3/3c/Canh_bap_cai_cuon_thit.jpg/1280px-Canh_bap_cai_cuon_thit.jpg?utm_source=commons.wikimedia.org&utm_campaign=imageinfo&utm_content=thumbnail',
            30, 20, NULL, 'trung_binh',
            array['trua', 'toi']::text[], 'mon_nuoc', true, 'thap',
            'Chần lá bắp cải khoảng 3 phút rồi xả nước lạnh sẽ giúp lá dẻo dai, dễ cuộn chặt mà không bị rách; giữ lại nước luộc rau để nấu canh thêm ngọt.', true, 'wiki', 'published',
            'https://vi.wikibooks.org/wiki/N%E1%BA%A5u_%C4%83n:Canh_b%E1%BA%AFp_c%E1%BA%A3i_cu%E1%BB%99n_th%E1%BB%8Bt', 'AmieKim, Iosraia (Wikibooks tiếng Việt)', 'CC BY-SA 4.0', 'Quy đổi tên Bắp cải xanh thay cho tên tiếng Đức trong nguồn và sắp xếp các bước theo trình tự song song hợp lý.',
            'https://commons.wikimedia.org/wiki/File:Canh_bap_cai_cuon_thit.jpg', 'Nguyen Thi Quynh Tram', 'CC BY 3.0'
        )
        returning id into v_recipe_id;

        insert into public.recipe_ingredients (recipe_id, ingredient_id, quantity_text, note, is_optional, position)
        values
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Thịt nạc heo')) limit 1), '300 g', 'thịt bằm (có thể trộn heo và bò)', false, 1),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Bắp cải')) limit 1), '1 bắp nhỏ', 'tách lá bỏ cuống cứng', false, 2),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Hành lá')) limit 1), '1 bó nhỏ', 'cọng xanh để buộc, đầu trắng băm ướp thịt', false, 3),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Muối')) limit 1), 'Vừa đủ', NULL, false, 4),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Tiêu')) limit 1), 'Vừa đủ', NULL, false, 5),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Hạt nêm')) limit 1), 'Vừa đủ', NULL, false, 6),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Đường')) limit 1), '1 ít', NULL, false, 7);

        insert into public.recipe_steps (recipe_id, step_number, title, instruction)
        values
            (v_recipe_id, 1, 'Ướp thịt bằm', 'Trộn thịt bằm với đầu hành lá trắng băm nhỏ, muối, tiêu, chút đường và hạt nêm rồi ướp lạnh khoảng 20–30 phút.'),
            (v_recipe_id, 2, 'Chần bắp cải và hành', 'Trong lúc ướp thịt, tách lá bắp cải rửa sạch, cắt bỏ cuống cứng, luộc sơ khoảng 3 phút rồi vớt ra xả nước lạnh (giữ lại nước luộc); trụng cọng hành lá xanh khoảng 1 phút.'),
            (v_recipe_id, 3, 'Cuộn thịt và nấu canh', 'Trải lá bắp cải, đặt 1–2 muỗng cà phê thịt bằm vào giữa, cuộn tròn và buộc cố định bằng hành lá rồi thả vào nồi nước luộc rau đang sôi nấu thêm 15–20 phút, nêm lại vừa ăn.');
    end if;
end $$;

-- [86] Xúp bí đao (mon_nuoc, is_soup=true)
do $$
declare
    v_recipe_id uuid;
begin
    if not exists (select 1 from public.recipes where source_url = 'https://vi.wikibooks.org/wiki/N%E1%BA%A5u_%C4%83n:X%C3%BAp_b%C3%AD_%C4%91ao') then
        insert into public.recipes (
            owner_id, title, description, image_url,
            prep_minutes, cook_minutes, servings, difficulty,
            meal_types, dish_type, is_soup, cost_level,
            tips, time_is_estimate, source_type, status,
            source_url, source_author, source_license, source_changes,
            image_source_url, image_author, image_license
        )
        values (
            NULL, 'Xúp bí đao', 'Món xúp ấm bụng với bí đao xay nhuyễn mịn kết hợp nấm rơm, bắp ngọt, cà rốt và sợi lòng trắng trứng.', NULL,
            10, 18, 3, 'de',
            array['sang', 'trua', 'toi']::text[], 'mon_nuoc', true, 'thap',
            'Vớt lát gừng ra trước khi xay bí đao để xúp giữ mùi thơm dịu mà không bị xơ gừng.', true, 'wiki', 'published',
            'https://vi.wikibooks.org/wiki/N%E1%BA%A5u_%C4%83n:X%C3%BAp_b%C3%AD_%C4%91ao', 'Cộng tác viên Wikibooks tiếng Việt', 'CC BY-SA 4.0', 'Bổ sung phân bước rõ ràng và chuẩn hóa tên Đậu Hà Lan thay cho đậu bo phương ngữ.',
            NULL, NULL, NULL
        )
        returning id into v_recipe_id;

        insert into public.recipe_ingredients (recipe_id, ingredient_id, quantity_text, note, is_optional, position)
        values
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Bí đao')) limit 1), '800 g', 'gọt vỏ, bỏ ruột, thái miếng', false, 1),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Nấm rơm')) limit 1), '75 g', 'chẻ đôi', false, 2),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Cà rốt')) limit 1), '2 muỗng canh', 'thái hạt lựu', false, 3),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Bắp ngọt')) limit 1), '1 muỗng canh', 'tách hạt', false, 4),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Đậu Hà Lan')) limit 1), '1 muỗng canh', NULL, false, 5),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Trứng gà')) limit 1), '1 lòng trắng', 'đánh tan', false, 6),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Gừng')) limit 1), '1 lát', NULL, false, 7),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Bột bắp')) limit 1), '1 muỗng canh', 'hòa với 4 muỗng canh nước', false, 8),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Muối')) limit 1), '2/3 muỗng cà phê', NULL, false, 9),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Đường')) limit 1), '1/2 muỗng cà phê', NULL, false, 10),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Dầu mè')) limit 1), 'Vừa đủ', NULL, false, 11),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Tiêu')) limit 1), 'Vừa đủ', NULL, false, 12);

        insert into public.recipe_steps (recipe_id, step_number, title, instruction)
        values
            (v_recipe_id, 1, 'Nấu và xay nhuyễn bí đao', 'Cho bí đao vào 3 ly nước dùng chay cùng lát gừng nấu khoảng 15 phút đến khi mềm, vớt gừng ra rồi xay nhuyễn bí.'),
            (v_recipe_id, 2, 'Chần nấm và rau củ', 'Làm sạch nấm rơm, trụng qua nước sôi và rửa lạnh, chẻ đôi; trụng sơ hạt bắp, đậu Hà Lan và cà rốt hạt lựu.'),
            (v_recipe_id, 3, 'Hoàn thành nồi xúp', 'Đun sôi lại phần bí xay, nêm muối và đường rồi cho nấm rơm, rau củ và nước bột bắp vào khuấy sánh; rót từ từ lòng trắng trứng khuấy đều rồi múc ra tô, rắc tiêu và dầu mè.');
    end if;
end $$;

-- [87] Nấm kim châm hấp nước tương (mon_chay, is_soup=false)
do $$
declare
    v_recipe_id uuid;
begin
    if not exists (select 1 from public.recipes where source_url = 'https://vi.wikibooks.org/wiki/N%E1%BA%A5u_%C4%83n:N%E1%BA%A5m_kim_ch%C3%A2m_h%E1%BA%A5p_n%C6%B0%E1%BB%9Bc_t%C6%B0%C6%A1ng') then
        insert into public.recipes (
            owner_id, title, description, image_url,
            prep_minutes, cook_minutes, servings, difficulty,
            meal_types, dish_type, is_soup, cost_level,
            tips, time_is_estimate, source_type, status,
            source_url, source_author, source_license, source_changes,
            image_source_url, image_author, image_license
        )
        values (
            NULL, 'Nấm kim châm hấp nước tương', 'Món chay thanh đạm làm siêu nhanh dưới 15 phút với nấm kim châm giòn ngọt hấp cùng nước tương pha đường và hành ớt.', NULL,
            5, 8, 2, 'de',
            array['trua', 'toi']::text[], 'mon_chay', false, 'thap',
            'Không hấp quá lâu khiến nấm ra nhiều nước và mất độ giòn; người ăn chay Ngũ Tân có thể thay hành lá bằng hành boa rô.', true, 'wiki', 'published',
            'https://vi.wikibooks.org/wiki/N%E1%BA%A5u_%C4%83n:N%E1%BA%A5m_kim_ch%C3%A2m_h%E1%BA%A5p_n%C6%B0%E1%BB%9Bc_t%C6%B0%C6%A1ng', 'Cộng tác viên Wikibooks tiếng Việt', 'CC BY-SA 4.0', 'Phân loại món chay thuần thực vật và bổ sung dầu ăn rưới sau hấp đúng theo hướng dẫn trong nguồn.',
            NULL, NULL, NULL
        )
        returning id into v_recipe_id;

        insert into public.recipe_ingredients (recipe_id, ingredient_id, quantity_text, note, is_optional, position)
        values
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Nấm kim châm')) limit 1), '250 g', 'cắt bỏ gốc, rửa sạch', false, 1),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Nước tương')) limit 1), '15 ml', NULL, false, 2),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Đường')) limit 1), '5 g', NULL, false, 3),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Ớt')) limit 1), '1 quả', 'cắt nhỏ', false, 4),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Hành lá')) limit 1), '100 g', 'cắt nhỏ (hoặc hành boa rô nếu ăn chay Ngũ Tân)', false, 5),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Dầu ăn')) limit 1), '1 ít', 'rưới tạo độ bóng', true, 6);

        insert into public.recipe_steps (recipe_id, step_number, title, instruction)
        values
            (v_recipe_id, 1, 'Sơ chế nguyên liệu', 'Cắt bỏ phần gốc nấm kim châm, tách nhẹ và rửa sạch; rửa và thái nhỏ ớt, hành lá.'),
            (v_recipe_id, 2, 'Hấp nấm với nước tương', 'Xếp nấm vào đĩa đặt vào xửng hấp kín nắp khoảng 5–7 phút; khuấy tan đường vào nước tương rồi chan đều lên nấm, hấp thêm 2 phút.'),
            (v_recipe_id, 3, 'Trình bày', 'Rắc hành lá và ớt lên mặt đĩa nấm, có thể rưới thêm chút dầu ăn và dùng ngay khi còn nóng.');
    end if;
end $$;

-- [88] Hoa cải xào nấm chao (mon_chay, is_soup=false)
do $$
declare
    v_recipe_id uuid;
begin
    if not exists (select 1 from public.recipes where source_url = 'https://vi.wikibooks.org/wiki/N%E1%BA%A5u_%C4%83n:Hoa_c%E1%BA%A3i_x%C3%A0o_n%E1%BA%A5m_chao') then
        insert into public.recipes (
            owner_id, title, description, image_url,
            prep_minutes, cook_minutes, servings, difficulty,
            meal_types, dish_type, is_soup, cost_level,
            tips, time_is_estimate, source_type, status,
            source_url, source_author, source_license, source_changes,
            image_source_url, image_author, image_license
        )
        values (
            NULL, 'Hoa cải xào nấm chao', 'Cải ngọt giòn xanh xào nhanh trên lửa lớn cùng nấm bào ngư dai ngọt và vị béo bùi đặc trưng của chao trắng.', NULL,
            7, 7, NULL, 'de',
            array['trua', 'toi']::text[], 'mon_chay', false, 'thap',
            'Xào nhanh với lửa lớn khi cho cải vào giúp rau giữ màu xanh tươi và không bị ra nước; ăn chay Ngũ Tân có thể bỏ tỏi.', true, 'wiki', 'published',
            'https://vi.wikibooks.org/wiki/N%E1%BA%A5u_%C4%83n:Hoa_c%E1%BA%A3i_x%C3%A0o_n%E1%BA%A5m_chao', 'Cộng tác viên Wikibooks tiếng Việt', 'CC BY-SA 4.0', 'Bổ sung dầu ăn dùng để xào theo đúng bước làm và chuẩn hóa chao trắng vào nhóm đạm đậu nành.',
            NULL, NULL, NULL
        )
        returning id into v_recipe_id;

        insert into public.recipe_ingredients (recipe_id, ingredient_id, quantity_text, note, is_optional, position)
        values
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Cải ngọt')) limit 1), '300 g', 'chọn cải có hoa non', false, 1),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Nấm bào ngư')) limit 1), '200 g', 'ngâm muối loãng, xả sạch, xé đôi', false, 2),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Chao trắng')) limit 1), '4 viên', 'tán nhuyễn với chút đường', false, 3),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Tỏi')) limit 1), 'Vừa đủ', 'băm nhuyễn (tùy chọn nếu kiêng Ngũ Tân)', true, 4),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Dầu mè')) limit 1), 'Vừa đủ', NULL, false, 5),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Nước tương')) limit 1), 'Vừa đủ', NULL, false, 6),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Muối')) limit 1), 'Vừa đủ', NULL, false, 7),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Đường')) limit 1), 'Vừa đủ', NULL, false, 8),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Tiêu')) limit 1), 'Vừa đủ', NULL, false, 9),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Dầu ăn')) limit 1), 'Vừa đủ', NULL, false, 10);

        insert into public.recipe_steps (recipe_id, step_number, title, instruction)
        values
            (v_recipe_id, 1, 'Xào sơ nấm bào ngư', 'Làm nóng chảo với dầu ăn, phi thơm một nửa tỏi băm rồi cho nấm bào ngư vào xào sơ, nêm nước tương, muối, đường và dầu mè, trút ra đĩa.'),
            (v_recipe_id, 2, 'Xào cải và chao', 'Phi thơm phần tỏi còn lại, cho cải ngọt vào đảo nhanh tay với lửa lớn cùng chao trắng tán nhuyễn.'),
            (v_recipe_id, 3, 'Trộn đều và hoàn thành', 'Trút lại nấm vào chảo đảo đều với cải rồi tắt bếp, rắc tiêu xay và dùng nóng với cơm trắng.');
    end if;
end $$;

-- [89] Mướp xào nấm (mon_chay, is_soup=false)
do $$
declare
    v_recipe_id uuid;
begin
    if not exists (select 1 from public.recipes where source_url = 'https://vi.wikibooks.org/wiki/N%E1%BA%A5u_%C4%83n:M%C6%B0%E1%BB%9Bp_x%C3%A0o_n%E1%BA%A5m') then
        insert into public.recipes (
            owner_id, title, description, image_url,
            prep_minutes, cook_minutes, servings, difficulty,
            meal_types, dish_type, is_soup, cost_level,
            tips, time_is_estimate, source_type, status,
            source_url, source_author, source_license, source_changes,
            image_source_url, image_author, image_license
        )
        values (
            NULL, 'Mướp xào nấm', 'Món xào chay thuần thực vật thanh mát với mướp khía thái sợi giòn ngọt, nấm chần nhanh và xốt gừng dầu mè thơm dịu.', NULL,
            8, 10, 3, 'de',
            array['trua', 'toi']::text[], 'mon_chay', false, 'thap',
            'Chần nấm 1 phút trong nước sôi trước khi xào giúp nấm sạch vị và ráo nước; công thức không dùng hành tỏi, phù hợp cả ăn chay Ngũ Tân.', true, 'wiki', 'published',
            'https://vi.wikibooks.org/wiki/N%E1%BA%A5u_%C4%83n:M%C6%B0%E1%BB%9Bp_x%C3%A0o_n%E1%BA%A5m', 'Cộng tác viên Wikibooks tiếng Việt', 'CC BY-SA 4.0', 'Bổ sung dầu ăn đúng theo bước xào và chuẩn hóa loại nấm sử dụng.',
            NULL, NULL, NULL
        )
        returning id into v_recipe_id;

        insert into public.recipe_ingredients (recipe_id, ingredient_id, quantity_text, note, is_optional, position)
        values
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Mướp')) limit 1), '550 g', 'mướp khía gọt vỏ, bỏ ruột, thái sợi', false, 1),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Nấm rơm')) limit 1), '3/4 hộp', 'hoặc nấm nút trắng hộp', false, 2),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Cà rốt')) limit 1), 'Vài lát', 'tỉa hoa', false, 3),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Cà chua')) limit 1), '3 quả', 'thái miếng tam giác trang trí', false, 4),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Gừng')) limit 1), '2 lát', NULL, false, 5),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Nước tương')) limit 1), '1 muỗng cà phê', NULL, false, 6),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Dầu mè')) limit 1), 'Vừa đủ', NULL, false, 7),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Bột năng')) limit 1), '1/2 muỗng cà phê', NULL, false, 8),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Muối')) limit 1), '1/2 muỗng cà phê', NULL, false, 9),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Đường')) limit 1), '1/4 muỗng cà phê', NULL, false, 10),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Dầu ăn')) limit 1), '2 muỗng canh', NULL, false, 11);

        insert into public.recipe_steps (recipe_id, step_number, title, instruction)
        values
            (v_recipe_id, 1, 'Sơ chế mướp và chần nấm', 'Gọt vỏ, bỏ ruột và thái sợi mướp khía; trụng nấm qua nước thật sôi khoảng 1 phút rồi vớt ra để ráo.'),
            (v_recipe_id, 2, 'Xào riêng từng nguyên liệu', 'Phi thơm gừng với 1 muỗng canh dầu ăn rồi xào chín tới phần mướp nêm chút muối; dùng chảo khác xào chín nấm, cà rốt cùng phần nước sốt pha nước tương, bột năng, muối, đường và dầu mè.'),
            (v_recipe_id, 3, 'Trình bày', 'Xếp mướp thành hình vòng tròn trên đĩa, đặt nấm vào giữa và trang trí cà chua xung quanh.');
    end if;
end $$;

-- [90] Khoai tây xào cà chua (mon_chay, is_soup=false)
do $$
declare
    v_recipe_id uuid;
begin
    if not exists (select 1 from public.recipes where source_url = 'https://vi.wikibooks.org/wiki/N%E1%BA%A5u_%C4%83n:Khoai_t%C3%A2y_x%C3%A0o_c%C3%A0_chua') then
        insert into public.recipes (
            owner_id, title, description, image_url,
            prep_minutes, cook_minutes, servings, difficulty,
            meal_types, dish_type, is_soup, cost_level,
            tips, time_is_estimate, source_type, status,
            source_url, source_author, source_license, source_changes,
            image_source_url, image_author, image_license
        )
        values (
            NULL, 'Khoai tây xào cà chua', 'Món xào bình dân thanh đạm với khoai tây bùi mềm hòa quyện sốt cà chua đậm đà, thích hợp dùng nóng với cơm.', NULL,
            15, 15, 4, 'de',
            array['trua', 'toi']::text[], 'mon_chay', false, 'thap',
            'Ngâm khoai tây đã cắt vào chậu nước khoảng 10 phút ngay sau khi gọt để khoai không bị thâm và xào trên lửa vừa để khoai chín đều không nát.', true, 'wiki', 'published',
            'https://vi.wikibooks.org/wiki/N%E1%BA%A5u_%C4%83n:Khoai_t%C3%A2y_x%C3%A0o_c%C3%A0_chua', 'Cộng tác viên Wikibooks tiếng Việt', 'CC BY-SA 4.0', 'Quy định dùng hạt nêm chay theo gợi ý ăn chay của bài viết gốc và chuẩn hóa gia vị.',
            NULL, NULL, NULL
        )
        returning id into v_recipe_id;

        insert into public.recipe_ingredients (recipe_id, ingredient_id, quantity_text, note, is_optional, position)
        values
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Khoai tây')) limit 1), '4 củ lớn', 'gọt vỏ, cắt miếng, ngâm nước', false, 1),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Cà chua')) limit 1), '2 quả', 'thái miếng', false, 2),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Tỏi')) limit 1), '2 tép', 'thái lát mỏng (tùy chọn nếu kiêng Ngũ Tân)', true, 3),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Hành lá')) limit 1), 'Vừa đủ', 'thái nhỏ (tùy chọn nếu kiêng Ngũ Tân)', true, 4),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Dầu ăn')) limit 1), 'Vừa đủ', NULL, false, 5),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Hạt nêm chay')) limit 1), 'Vừa đủ', NULL, false, 6),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Muối')) limit 1), 'Vừa đủ', NULL, false, 7),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Tiêu')) limit 1), 'Vừa đủ', NULL, false, 8);

        insert into public.recipe_steps (recipe_id, step_number, title, instruction)
        values
            (v_recipe_id, 1, 'Sơ chế khoai tây và cà chua', 'Gọt vỏ khoai tây, thái miếng và ngâm nước lạnh khoảng 10 phút cho khỏi thâm rồi để ráo; rửa sạch và thái cà chua, hành lá, tỏi.'),
            (v_recipe_id, 2, 'Xào khoai tây với cà chua', 'Phi thơm tỏi với dầu ăn, cho khoai tây vào đảo đều khoảng 2 phút rồi thêm cà chua xào cùng và nêm muối, hạt nêm chay, tiêu vừa ăn.'),
            (v_recipe_id, 3, 'Hoàn thành', 'Khi khoai chín mềm vừa tới thì rắc hành lá vào đảo nhẹ, tắt bếp múc ra đĩa dùng nóng với cơm.');
    end if;
end $$;

commit;

-- ----------------------------------------------------------------------------
-- BATCH 10: Công thức 91–100 (10 món)
-- ----------------------------------------------------------------------------
begin;

-- [91] Bún nước tương (mon_chay, is_soup=false)
do $$
declare
    v_recipe_id uuid;
begin
    if not exists (select 1 from public.recipes where source_url = 'https://vi.wikibooks.org/wiki/N%E1%BA%A5u_%C4%83n:B%C3%BAn_n%C6%B0%E1%BB%9Bc_t%C6%B0%C6%A1ng') then
        insert into public.recipes (
            owner_id, title, description, image_url,
            prep_minutes, cook_minutes, servings, difficulty,
            meal_types, dish_type, is_soup, cost_level,
            tips, time_is_estimate, source_type, status,
            source_url, source_author, source_license, source_changes,
            image_source_url, image_author, image_license
        )
        values (
            NULL, 'Bún nước tương', 'Món bún chay nhanh trong 15 phút với đậu hũ chiên giòn, dưa leo, giá trụng và rau sống chan nước tương tỏi ớt.', NULL,
            8, 7, 4, 'de',
            array['sang', 'trua', 'toi']::text[], 'mon_chay', false, 'thap',
            'Chiên vàng đều các mặt đậu hũ rồi đợi nguội bớt trước khi cắt nhỏ giúp miếng đậu không bị nát.', true, 'wiki', 'published',
            'https://vi.wikibooks.org/wiki/N%E1%BA%A5u_%C4%83n:B%C3%BAn_n%C6%B0%E1%BB%9Bc_t%C6%B0%C6%A1ng', 'Cộng tác viên Wikibooks tiếng Việt', 'CC BY-SA 4.0', 'Ghi rõ các rau sống gợi ý và chuẩn hóa 4 bước từ Wikibooks.',
            NULL, NULL, NULL
        )
        returning id into v_recipe_id;

        insert into public.recipe_ingredients (recipe_id, ingredient_id, quantity_text, note, is_optional, position)
        values
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Bún tươi')) limit 1), '1 kg', 'bún lá', false, 1),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Đậu hũ')) limit 1), '2 miếng', NULL, false, 2),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Dưa leo')) limit 1), '2 quả', 'xắt nhỏ', false, 3),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Giá đỗ')) limit 1), '500 g', 'trụng sơ nước sôi', false, 4),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Tía tô')) limit 1), '300 g', 'tổng rau sống ăn kèm (tía tô, rau cần...)', false, 5),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Hành lá')) limit 1), 'Vừa đủ', 'xắt nhuyễn làm dầu hành', false, 6),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Tỏi')) limit 1), 'Vừa đủ', 'băm nhỏ', false, 7),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Ớt')) limit 1), 'Vừa đủ', 'băm nhỏ', false, 8),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Nước tương')) limit 1), 'Vừa đủ', NULL, false, 9),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Dầu ăn')) limit 1), 'Vừa đủ', NULL, false, 10),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Bột ngọt')) limit 1), 'Vừa đủ', NULL, false, 11);

        insert into public.recipe_steps (recipe_id, step_number, title, instruction)
        values
            (v_recipe_id, 1, 'Sơ chế rau và giá', 'Rửa sạch rau sống và dưa leo để ráo rồi cắt vừa ăn; đun sôi nước trụng sơ giá đỗ và vớt ra để ráo.'),
            (v_recipe_id, 2, 'Chiên đậu hũ và làm dầu hành', 'Chiên vàng các mặt đậu hũ rồi cắt miếng nhỏ; đảo nhanh hành lá với chút dầu nóng làm dầu hành.'),
            (v_recipe_id, 3, 'Pha nước tương và trộn bún', 'Khuấy đều nước tương với tỏi ớt băm và chút bột ngọt; xếp rau sống, dưa leo, giá, bún và đậu hũ vào tô rồi chan dầu hành cùng nước tương pha.');
    end if;
end $$;

-- [92] Bún trộn chay (mon_chay, is_soup=false)
do $$
declare
    v_recipe_id uuid;
begin
    if not exists (select 1 from public.recipes where source_url = 'https://vi.wikibooks.org/wiki/N%E1%BA%A5u_%C4%83n:B%C3%BAn_tr%E1%BB%99n_chay') then
        insert into public.recipes (
            owner_id, title, description, image_url,
            prep_minutes, cook_minutes, servings, difficulty,
            meal_types, dish_type, is_soup, cost_level,
            tips, time_is_estimate, source_type, status,
            source_url, source_author, source_license, source_changes,
            image_source_url, image_author, image_license
        )
        values (
            NULL, 'Bún trộn chay', 'Tô bún chay thanh mát kết hợp đậu hũ chiên giòn, măng xé sợi xào nấm mèo nấm đông cô và đậu phộng, mè rang.', NULL,
            20, 15, 4, 'de',
            array['sang', 'trua', 'toi']::text[], 'mon_chay', false, 'thap',
            'Luộc sơ măng trong 3 phút rồi xả sạch giúp loại bỏ mùi hăng tự nhiên trước khi xào cùng nấm.', true, 'wiki', 'published',
            'https://vi.wikibooks.org/wiki/N%E1%BA%A5u_%C4%83n:B%C3%BAn_tr%E1%BB%99n_chay', 'NewUniverse (Wikibooks tiếng Việt)', 'CC BY-SA 4.0', 'Chuẩn hóa nấm hương thành Nấm đông cô và bổ sung hành tím, dầu ăn đúng theo bước nấu trong nguồn.',
            NULL, NULL, NULL
        )
        returning id into v_recipe_id;

        insert into public.recipe_ingredients (recipe_id, ingredient_id, quantity_text, note, is_optional, position)
        values
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Bún tươi')) limit 1), '500 g', NULL, false, 1),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Đậu hũ')) limit 1), '2 miếng', '2 hộp', false, 2),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Măng tươi')) limit 1), '200 g', 'xé sợi', false, 3),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Nấm mèo')) limit 1), 'Vừa đủ', 'ngâm nở 15 phút', false, 4),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Nấm đông cô')) limit 1), 'Vừa đủ', 'ngâm nở 15 phút', false, 5),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Xà lách')) limit 1), 'Vừa đủ', 'rửa sạch', false, 6),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Hành tím')) limit 1), '1 ít', 'phi thơm', false, 7),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Mè trắng')) limit 1), '1 muỗng canh', 'mè rang', false, 8),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Đậu phộng')) limit 1), 'Vừa đủ', 'rang chín', false, 9),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Nước tương')) limit 1), 'Vừa đủ', NULL, false, 10),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Muối')) limit 1), 'Vừa đủ', NULL, false, 11),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Bột ngọt')) limit 1), 'Vừa đủ', NULL, false, 12),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Dầu ăn')) limit 1), 'Vừa đủ', NULL, false, 13);

        insert into public.recipe_steps (recipe_id, step_number, title, instruction)
        values
            (v_recipe_id, 1, 'Ngâm nấm, luộc măng và chiên đậu', 'Ngâm nở nấm mèo và nấm đông cô khoảng 15 phút; song song xé sợi măng luộc 3 phút rồi xả sạch và cắt lát đậu hũ chiên vàng.'),
            (v_recipe_id, 2, 'Xào măng và nấm', 'Phi thơm hành tím với dầu ăn, cho măng và các loại nấm vào xào chín, nêm nước tương, muối, bột ngọt vừa ăn rồi trộn thêm mè rang.'),
            (v_recipe_id, 3, 'Trình bày', 'Cho bún tươi, xà lách, đậu hũ chiên và măng xào nấm ra tô, rắc đậu phộng rang và chan nước tương trộn đều.');
    end if;
end $$;

-- [93] Nấm kim châm sốt thịt băm (mon_man, is_soup=false)
do $$
declare
    v_recipe_id uuid;
begin
    if not exists (select 1 from public.recipes where source_url = 'https://vi.wikibooks.org/wiki/N%E1%BA%A5u_%C4%83n:N%E1%BA%A5m_s%E1%BB%91t_t%C6%B0%C6%A1ng') then
        insert into public.recipes (
            owner_id, title, description, image_url,
            prep_minutes, cook_minutes, servings, difficulty,
            meal_types, dish_type, is_soup, cost_level,
            tips, time_is_estimate, source_type, status,
            source_url, source_author, source_license, source_changes,
            image_source_url, image_author, image_license
        )
        values (
            NULL, 'Nấm kim châm sốt thịt băm', 'Nấm kim châm giòn ngọt rim thấm với thịt heo xay xào sốt dầu hào nước tương đậm đà, rất hao cơm.', NULL,
            10, 10, 3, 'de',
            array['trua', 'toi']::text[], 'mon_man', false, 'thap',
            'Rim nấm lửa nhỏ khoảng 5–7 phút cho đến khi nước sốt hơi sánh cạn để nấm không bị nát mà vẫn thấm đều gia vị.', true, 'wiki', 'published',
            'https://vi.wikibooks.org/wiki/N%E1%BA%A5u_%C4%83n:N%E1%BA%A5m_s%E1%BB%91t_t%C6%B0%C6%A1ng', 'Cộng tác viên Wikibooks tiếng Việt', 'CC BY-SA 4.0', 'Bổ sung dầu ăn và muối từ bước ướp thịt, đồng thời đặt tên rõ thành phần thịt băm tránh nhầm với món chay.',
            NULL, NULL, NULL
        )
        returning id into v_recipe_id;

        insert into public.recipe_ingredients (recipe_id, ingredient_id, quantity_text, note, is_optional, position)
        values
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Nấm kim châm')) limit 1), '1 túi', 'khoảng 150–200 g', false, 1),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Thịt heo xay')) limit 1), '100 g', NULL, false, 2),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Hành lá')) limit 1), 'Vừa đủ', 'lấy gốc hành băm và phần lá cắt nhỏ', false, 3),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Hành tím')) limit 1), 'Vừa đủ', 'thái khoanh', false, 4),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Ớt')) limit 1), 'Vừa đủ', 'băm nhỏ', false, 5),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Dầu hào')) limit 1), '1 muỗng canh', NULL, false, 6),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Nước tương')) limit 1), 'Vừa đủ', NULL, false, 7),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Tương ớt')) limit 1), '1/2 muỗng canh', NULL, false, 8),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Hạt nêm')) limit 1), '1 muỗng cà phê', NULL, false, 9),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Muối')) limit 1), '1 muỗng cà phê', NULL, false, 10),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Đường')) limit 1), '2 muỗng cà phê', NULL, false, 11),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Bột ngọt')) limit 1), '3 muỗng cà phê', NULL, false, 12),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Tiêu')) limit 1), '1 muỗng cà phê', NULL, false, 13),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Dầu ăn')) limit 1), 'Vừa đủ', NULL, false, 14);

        insert into public.recipe_steps (recipe_id, step_number, title, instruction)
        values
            (v_recipe_id, 1, 'Sơ chế và ướp thịt', 'Rửa sạch nấm kim châm để ráo; ướp thịt heo xay với gốc hành băm, hạt nêm, muối, đường, bột ngọt và tiêu rồi pha sẵn chén sốt dầu hào, tương ớt, đường và nước lọc.'),
            (v_recipe_id, 2, 'Xào thịt và rim nấm', 'Phi thơm hành tím với dầu ăn, cho thịt xay vào đảo chín tới rồi đổ chén nước sốt và nấm kim châm vào rim lửa nhỏ 5–7 phút đến khi sệt lại, rắc hành lá, ớt và tiêu.');
    end if;
end $$;

-- [94] Cá basa kho tộ (mon_man, is_soup=false)
do $$
declare
    v_recipe_id uuid;
begin
    if not exists (select 1 from public.recipes where source_url = 'https://vi.wikibooks.org/wiki/N%E1%BA%A5u_%C4%83n:C%C3%A1_basa_kho_t%E1%BB%99') then
        insert into public.recipes (
            owner_id, title, description, image_url,
            prep_minutes, cook_minutes, servings, difficulty,
            meal_types, dish_type, is_soup, cost_level,
            tips, time_is_estimate, source_type, status,
            source_url, source_author, source_license, source_changes,
            image_source_url, image_author, image_license
        )
        values (
            NULL, 'Cá basa kho tộ', 'Thịt cá basa béo mềm kho thắng nước màu vàng nâu đậm vị nước mắm và tiêu thơm cho bữa cơm gia đình.', NULL,
            20, 15, 4, 'de',
            array['trua', 'toi']::text[], 'mon_man', false, 'thap',
            'Không đậy nắp khi kho cá để hơi tanh bay bớt và nước kho sánh đậm màu đẹp hơn.', true, 'wiki', 'published',
            'https://vi.wikibooks.org/wiki/N%E1%BA%A5u_%C4%83n:C%C3%A1_basa_kho_t%E1%BB%99', 'Cộng tác viên Wikibooks tiếng Việt', 'CC BY-SA 4.0', 'Tính đủ thời gian ướp cá 15 phút ghi trong bước 1 bên cạnh thời gian kho.',
            NULL, NULL, NULL
        )
        returning id into v_recipe_id;

        insert into public.recipe_ingredients (recipe_id, ingredient_id, quantity_text, note, is_optional, position)
        values
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Cá basa')) limit 1), '1 con', 'cắt khúc vừa ăn', false, 1),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Hành tím')) limit 1), 'Vừa đủ', 'hành khô băm nhuyễn', false, 2),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Tỏi')) limit 1), 'Vừa đủ', 'băm nhuyễn', false, 3),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Ớt')) limit 1), 'Vừa đủ', 'ớt sừng thái lát', false, 4),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Hành lá')) limit 1), 'Vừa đủ', 'thái nhỏ', false, 5),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Nước mắm')) limit 1), '1 muỗng canh', NULL, false, 6),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Hạt nêm')) limit 1), '1 muỗng canh', NULL, false, 7),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Đường')) limit 1), '2 muỗng canh', '1 muỗng ướp cá, 1 muỗng thắng màu', false, 8),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Bột ngọt')) limit 1), '1/2 muỗng cà phê', NULL, false, 9),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Tiêu')) limit 1), '1/2 muỗng cà phê', NULL, false, 10),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Dầu ăn')) limit 1), 'Vừa đủ', NULL, false, 11);

        insert into public.recipe_steps (recipe_id, step_number, title, instruction)
        values
            (v_recipe_id, 1, 'Sơ chế và ướp cá', 'Làm sạch nhớt cá basa, cắt khúc vừa ăn rồi ướp với hành tỏi băm, hạt nêm, nước mắm, bột ngọt, tiêu và đường trong 15 phút.'),
            (v_recipe_id, 2, 'Thắng màu và kho cá', 'Đun chảy 1 muỗng đường với ít dầu ăn đến khi ngả màu nâu cánh gián rồi xếp cá vào lật đều cho săn mặt.'),
            (v_recipe_id, 3, 'Hoàn thành', 'Châm ít nước lọc và kho lửa nhỏ không đậy nắp đến khi cá chín thấm và nước sánh lại; thêm ớt thái lát, hành khô và hành lá rồi tắt bếp.');
    end if;
end $$;

-- [95] Cá bống kho tiêu (mon_man, is_soup=false)
do $$
declare
    v_recipe_id uuid;
begin
    if not exists (select 1 from public.recipes where source_url = 'https://vi.wikibooks.org/wiki/N%E1%BA%A5u_%C4%83n:C%C3%A1_b%E1%BB%91ng_kho_ti%C3%AAu') then
        insert into public.recipes (
            owner_id, title, description, image_url,
            prep_minutes, cook_minutes, servings, difficulty,
            meal_types, dish_type, is_soup, cost_level,
            tips, time_is_estimate, source_type, status,
            source_url, source_author, source_license, source_changes,
            image_source_url, image_author, image_license
        )
        values (
            NULL, 'Cá bống kho tiêu', 'Cá bống kho săn chắc thấm vị nước mắm và tiêu sọ cay ấm, rất đưa cơm đặc biệt vào những ngày se lạnh.', NULL,
            18, 12, NULL, 'de',
            array['trua', 'toi']::text[], 'mon_man', false, 'vua',
            'Trộn chút dầu ăn lúc ướp hoặc phi thơm với hành giúp cá săn chắc và không dính đáy nồi.', true, 'wiki', 'published',
            'https://vi.wikibooks.org/wiki/N%E1%BA%A5u_%C4%83n:C%C3%A1_b%E1%BB%91ng_kho_ti%C3%AAu', 'AmieKim, Iosraia, Đức Anh, KhangXYZ (Wikibooks tiếng Việt)', 'CC BY-SA 4.0', 'Thống nhất hành hoa về Hành lá và giữ đúng tiêu sọ nguyên hạt như công thức nguồn.',
            NULL, NULL, NULL
        )
        returning id into v_recipe_id;

        insert into public.recipe_ingredients (recipe_id, ingredient_id, quantity_text, note, is_optional, position)
        values
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Cá bống')) limit 1), '300 g', 'bỏ đầu, làm sạch', false, 1),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Tiêu')) limit 1), '30 g', 'tiêu sọ hạt', false, 2),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Hành lá')) limit 1), '50 g', 'giã nát ướp nước mắm đường', false, 3),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Hành tím')) limit 1), '1 ít', 'băm nhỏ', false, 4),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Nước mắm')) limit 1), '1 muỗng canh', NULL, false, 5),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Hạt nêm')) limit 1), '1 muỗng cà phê', NULL, false, 6),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Đường')) limit 1), '1 muỗng cà phê', NULL, false, 7),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Dầu ăn')) limit 1), '2 muỗng cà phê', NULL, false, 8),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Ớt')) limit 1), 'Vừa đủ', 'tùy thích nếu ăn cay', true, 9);

        insert into public.recipe_steps (recipe_id, step_number, title, instruction)
        values
            (v_recipe_id, 1, 'Sơ chế và ướp cá bống', 'Làm sạch cá bống để ráo rồi ướp hạt nêm và 1/2 muỗng cà phê đường khoảng 15 phút; hành lá giã nát trộn cùng nước mắm và 1/2 muỗng cà phê đường.'),
            (v_recipe_id, 2, 'Kho cá với tiêu sọ', 'Phi thơm hành tím băm với dầu ăn, châm 50 ml nước ấm rồi xếp cá và tiêu sọ vào nồi đun sôi.'),
            (v_recipe_id, 3, 'Kho cạn sệt', 'Hạ lửa nhỏ, khi cá săn lại thì trút hỗn hợp hành lá nước mắm vào tiếp tục kho đến khi nước sệt lại và thịt cá cứng săn.');
    end if;
end $$;

-- [96] Cá hồi xào cải thìa (mon_man, is_soup=false)
do $$
declare
    v_recipe_id uuid;
begin
    if not exists (select 1 from public.recipes where source_url = 'https://vi.wikibooks.org/wiki/N%E1%BA%A5u_%C4%83n:C%C3%A1_h%E1%BB%93i_x%C3%A0o_c%E1%BA%A3i_th%C3%ACa') then
        insert into public.recipes (
            owner_id, title, description, image_url,
            prep_minutes, cook_minutes, servings, difficulty,
            meal_types, dish_type, is_soup, cost_level,
            tips, time_is_estimate, source_type, status,
            source_url, source_author, source_license, source_changes,
            image_source_url, image_author, image_license
        )
        values (
            NULL, 'Cá hồi xào cải thìa', 'Món xào tiện lợi cực nhanh với cải thìa xanh giòn xào tỏi lửa lớn ăn kèm cá hồi ngâm dầu thơm béo.', NULL,
            6, 7, NULL, 'de',
            array['trua', 'toi']::text[], 'mon_man', false, 'vua',
            'Xào cải thìa nhanh trên lửa lớn để rau giữ màu xanh giòn; rưới phần dầu trong hộp cá hồi lên rau giúp món ăn thơm béo hơn.', true, 'wiki', 'published',
            'https://vi.wikibooks.org/wiki/N%E1%BA%A5u_%C4%83n:C%C3%A1_h%E1%BB%93i_x%C3%A0o_c%E1%BA%A3i_th%C3%ACa', 'AmieKim, Iosraia, Martin Urbanec (Wikibooks tiếng Việt)', 'CC BY-SA 4.0', 'Bổ sung tương ớt ăn kèm và chuẩn hóa gia vị xào.',
            NULL, NULL, NULL
        )
        returning id into v_recipe_id;

        insert into public.recipe_ingredients (recipe_id, ingredient_id, quantity_text, note, is_optional, position)
        values
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Cá hồi')) limit 1), '1 hộp', 'cá hồi ngâm dầu', false, 1),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Cải thìa')) limit 1), '250 g', 'cải cây nhỏ, giữ nguyên cây', false, 2),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Tỏi')) limit 1), 'Vừa đủ', 'băm nhỏ', false, 3),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Dầu hào')) limit 1), 'Vừa đủ', NULL, false, 4),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Nước tương')) limit 1), 'Vừa đủ', NULL, false, 5),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Dầu mè')) limit 1), 'Vừa đủ', NULL, false, 6),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Dầu ăn')) limit 1), 'Vừa đủ', NULL, false, 7),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Muối')) limit 1), 'Vừa đủ', NULL, false, 8),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Tiêu')) limit 1), 'Vừa đủ', NULL, false, 9),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Đường')) limit 1), 'Vừa đủ', NULL, false, 10),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Tương ớt')) limit 1), 'Vừa đủ', 'dùng kèm', true, 11);

        insert into public.recipe_steps (recipe_id, step_number, title, instruction)
        values
            (v_recipe_id, 1, 'Sơ chế cải thìa', 'Nhặt bỏ phần gốc cải thìa, ngâm nước muối loãng rửa sạch và để ráo.'),
            (v_recipe_id, 2, 'Xào cải và làm nóng cá hồi', 'Phi thơm tỏi với dầu ăn, cho cải thìa vào xào lửa lớn nêm gia vị vừa ăn rồi bày ra đĩa; cho cá hồi vào chảo đảo nhẹ hoặc hấp nóng.'),
            (v_recipe_id, 3, 'Trình bày', 'Xếp cá hồi lên trên đĩa cải thìa, rưới nhẹ phần nước dầu cá còn ấm lên rau và dùng kèm tương ớt.');
    end if;
end $$;

-- [97] Thịt bò xào dưa chua (mon_man, is_soup=false)
do $$
declare
    v_recipe_id uuid;
begin
    if not exists (select 1 from public.recipes where source_url = 'https://vi.wikibooks.org/wiki/N%E1%BA%A5u_%C4%83n:B%C3%B2_x%C3%A0o_d%C6%B0a') then
        insert into public.recipes (
            owner_id, title, description, image_url,
            prep_minutes, cook_minutes, servings, difficulty,
            meal_types, dish_type, is_soup, cost_level,
            tips, time_is_estimate, source_type, status,
            source_url, source_author, source_license, source_changes,
            image_source_url, image_author, image_license
        )
        values (
            NULL, 'Thịt bò xào dưa chua', 'Thịt bò xào tái mềm hòa quyện vị chua dịu giòn sần sật của dưa cải chua và cà chua chín.', NULL,
            12, 13, 3, 'de',
            array['trua', 'toi']::text[], 'mon_man', false, 'vua',
            'Xào thịt bò nhanh trên lửa lớn đến vừa tái rồi trút riêng trước khi xào dưa chua để thịt không bị dai và ra nước.', true, 'wiki', 'published',
            'https://vi.wikibooks.org/wiki/N%E1%BA%A5u_%C4%83n:B%C3%B2_x%C3%A0o_d%C6%B0a', 'Đức Anh, NewUniverse (Wikibooks tiếng Việt)', 'CC BY-SA 4.0', 'Bổ sung hành lá tùy chọn ở bước cuối đúng như nội dung công thức gốc.',
            NULL, NULL, NULL
        )
        returning id into v_recipe_id;

        insert into public.recipe_ingredients (recipe_id, ingredient_id, quantity_text, note, is_optional, position)
        values
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Thịt bò thăn')) limit 1), '500 g', 'thái lát mỏng', false, 1),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Dưa chua')) limit 1), '300 g', 'rửa sạch, vắt ráo', false, 2),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Cà chua')) limit 1), '2 quả', 'thái miếng', false, 3),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Hành tím')) limit 1), '2 củ', 'thái mỏng', false, 4),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Hành lá')) limit 1), '1 ít', 'tùy thích', true, 5),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Dầu ăn')) limit 1), 'Vừa đủ', NULL, false, 6),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Nước mắm')) limit 1), 'Vừa đủ', NULL, false, 7),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Hạt nêm')) limit 1), 'Vừa đủ', NULL, false, 8),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Muối')) limit 1), 'Vừa đủ', NULL, false, 9),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Đường')) limit 1), 'Vừa đủ', NULL, false, 10),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Tiêu')) limit 1), 'Vừa đủ', NULL, false, 11);

        insert into public.recipe_steps (recipe_id, step_number, title, instruction)
        values
            (v_recipe_id, 1, 'Sơ chế và ướp bò', 'Rửa dưa chua vắt ráo cắt vừa ăn, thái hành tím và cà chua; thái mỏng thịt bò rồi ướp chút dầu ăn, muối, tiêu và hạt nêm.'),
            (v_recipe_id, 2, 'Xào thịt bò tái', 'Phi thơm hành tím với dầu ăn, cho cà chua vào xào mềm rồi cho thịt bò vào đảo nhanh tay lửa lớn, nêm nước mắm và đường vừa ăn rồi trút ra bát.'),
            (v_recipe_id, 3, 'Xào dưa và hoàn thành', 'Dùng lại chảo xào dưa chua đến khi hơi săn, trút thịt bò vào đảo thêm khoảng 1 phút cùng hành lá rồi tắt bếp.');
    end if;
end $$;

-- [98] Thịt bò xào hoa thiên lý (mon_man, is_soup=false)
do $$
declare
    v_recipe_id uuid;
begin
    if not exists (select 1 from public.recipes where source_url = 'https://vi.wikibooks.org/wiki/N%E1%BA%A5u_%C4%83n:Th%E1%BB%8Bt_b%C3%B2_x%C3%A0o_thi%C3%AAn_l%C3%BD') then
        insert into public.recipes (
            owner_id, title, description, image_url,
            prep_minutes, cook_minutes, servings, difficulty,
            meal_types, dish_type, is_soup, cost_level,
            tips, time_is_estimate, source_type, status,
            source_url, source_author, source_license, source_changes,
            image_source_url, image_author, image_license
        )
        values (
            NULL, 'Thịt bò xào hoa thiên lý', 'Hoa thiên lý xanh giòn thơm mát xào nhanh tay với thịt bò thái mỏng ướp thấm gia vị, rất giàu dưỡng chất.', NULL,
            30, 7, 2, 'de',
            array['trua', 'toi']::text[], 'mon_man', false, 'vua',
            'Vặn lửa lớn khi xào cả thịt bò và hoa thiên lý để thịt mềm ngọt và hoa giữ được màu xanh giòn.', true, 'wiki', 'published',
            'https://vi.wikibooks.org/wiki/N%E1%BA%A5u_%C4%83n:Th%E1%BB%8Bt_b%C3%B2_x%C3%A0o_thi%C3%AAn_l%C3%BD', 'NewUniverse (Wikibooks tiếng Việt)', 'CC BY-SA 4.0', 'Tính đủ thời gian ướp thịt bò 30 phút ở Bước 1 bên cạnh thao tác xào 5–7 phút.',
            NULL, NULL, NULL
        )
        returning id into v_recipe_id;

        insert into public.recipe_ingredients (recipe_id, ingredient_id, quantity_text, note, is_optional, position)
        values
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Thịt bò thăn')) limit 1), '300 g', 'thái lát mỏng', false, 1),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Hoa thiên lý')) limit 1), '200 g', 'nhặt cuống già, rửa sạch', false, 2),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Tỏi')) limit 1), 'Vừa đủ', 'băm nhỏ', false, 3),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Hành tím')) limit 1), 'Vừa đủ', 'băm nhỏ', false, 4),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Dầu hào')) limit 1), '1 muỗng', NULL, false, 5),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Dầu ăn')) limit 1), 'Vừa đủ', NULL, false, 6),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Hạt nêm')) limit 1), 'Vừa đủ', NULL, false, 7),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Muối')) limit 1), 'Vừa đủ', NULL, false, 8),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Đường')) limit 1), 'Vừa đủ', NULL, false, 9),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Bột ngọt')) limit 1), 'Vừa đủ', NULL, false, 10),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Tiêu')) limit 1), 'Vừa đủ', NULL, false, 11);

        insert into public.recipe_steps (recipe_id, step_number, title, instruction)
        values
            (v_recipe_id, 1, 'Sơ chế và ướp thịt bò', 'Nhặt rửa sạch hoa thiên lý để ráo; thái lát mỏng thịt bò và ướp với hành tím băm, một nửa tỏi băm, muối, tiêu và dầu hào khoảng 30 phút.'),
            (v_recipe_id, 2, 'Xào thịt bò', 'Phi thơm phần tỏi băm còn lại với dầu ăn rồi cho thịt bò vào đảo nhanh trên lửa lớn khoảng 3 phút cho vừa chín tới, trút ra đĩa.'),
            (v_recipe_id, 3, 'Xào hoa thiên lý và hoàn thành', 'Cho thêm chút dầu vào chảo xào nhanh hoa thiên lý trên lửa lớn rồi trút thịt bò vào đảo chung khoảng 2 phút, nêm lại vừa ăn và tắt bếp.');
    end if;
end $$;

-- [99] Mì xào thịt bò cải ngọt (mon_man, is_soup=false)
do $$
declare
    v_recipe_id uuid;
begin
    if not exists (select 1 from public.recipes where source_url = 'https://vi.wikibooks.org/wiki/N%E1%BA%A5u_%C4%83n:Th%E1%BB%8Bt_b%C3%B2_x%C3%A0o_m%C3%AC_t%C3%B4m') then
        insert into public.recipes (
            owner_id, title, description, image_url,
            prep_minutes, cook_minutes, servings, difficulty,
            meal_types, dish_type, is_soup, cost_level,
            tips, time_is_estimate, source_type, status,
            source_url, source_author, source_license, source_changes,
            image_source_url, image_author, image_license
        )
        values (
            NULL, 'Mì xào thịt bò cải ngọt', 'Bữa sáng hoặc trưa nhanh gọn với sợi mì dai mềm xào cùng thịt bò ướp dầu hào và cải ngọt xanh giòn.', NULL,
            20, 10, 2, 'de',
            array['sang', 'trua', 'toi']::text[], 'mon_man', false, 'thap',
            'Trụng mì qua nước sôi khoảng 1 phút rồi trộn chút dầu ăn giúp sợi mì dai tơi và không bị bết khi xào.', true, 'wiki', 'published',
            'https://vi.wikibooks.org/wiki/N%E1%BA%A5u_%C4%83n:Th%E1%BB%8Bt_b%C3%B2_x%C3%A0o_m%C3%AC_t%C3%B4m', 'Cộng tác viên Wikibooks tiếng Việt', 'CC BY-SA 4.0', 'Bổ sung dầu ăn đúng theo bước xào và tính gộp 15 phút ướp thịt theo nội dung chi tiết của trang nguồn.',
            NULL, NULL, NULL
        )
        returning id into v_recipe_id;

        insert into public.recipe_ingredients (recipe_id, ingredient_id, quantity_text, note, is_optional, position)
        values
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Thịt bò thăn')) limit 1), '200 g', 'thái lát mỏng', false, 1),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Mì tôm')) limit 1), '2 gói', NULL, false, 2),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Cải ngọt')) limit 1), '300 g', 'cắt khúc', false, 3),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Tỏi')) limit 1), '1 củ', 'băm nhuyễn', false, 4),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Nước tương')) limit 1), '1 muỗng canh', NULL, false, 5),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Dầu hào')) limit 1), '1 muỗng canh', NULL, false, 6),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Hạt nêm')) limit 1), '1 muỗng cà phê', NULL, false, 7),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Muối')) limit 1), '1/2 muỗng cà phê', NULL, false, 8),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Bột ngọt')) limit 1), '1 ít', NULL, false, 9),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Tiêu')) limit 1), '1 ít', NULL, false, 10),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Dầu ăn')) limit 1), 'Vừa đủ', NULL, false, 11);

        insert into public.recipe_steps (recipe_id, step_number, title, instruction)
        values
            (v_recipe_id, 1, 'Sơ chế và ướp thịt bò', 'Thái mỏng thịt bò và ướp với 1/3 tỏi băm, nước tương, dầu hào, hạt nêm, muối, tiêu và bột ngọt trong khoảng 15 phút; rửa sạch cải ngọt và cắt khúc.'),
            (v_recipe_id, 2, 'Chần mì tôm', 'Chần sơ mì tôm qua nước sôi khoảng 1 phút cho mềm rời rồi vớt ra trộn cùng 1 muỗng cà phê dầu ăn để sợi mì tơi.'),
            (v_recipe_id, 3, 'Xào thịt bò và cải', 'Phi thơm tỏi xào thịt bò săn lại trong 2 phút rồi trút ra đĩa; tiếp tục phi tỏi xào cải ngọt khoảng 3 phút cho vừa chín tới.'),
            (v_recipe_id, 4, 'Xào mì hoàn thành', 'Cho mì tôm vào chảo đảo với 100 ml nước, trút thịt bò và cải ngọt vào xào chung cho thấm đều rồi rắc tiêu xay trước khi tắt bếp.');
    end if;
end $$;

-- [100] Gà xào lăn (mon_man, is_soup=false)
do $$
declare
    v_recipe_id uuid;
begin
    if not exists (select 1 from public.recipes where source_url = 'https://vi.wikibooks.org/wiki/N%E1%BA%A5u_%C4%83n:G%C3%A0_x%C3%A0o_l%C4%83n') then
        insert into public.recipes (
            owner_id, title, description, image_url,
            prep_minutes, cook_minutes, servings, difficulty,
            meal_types, dish_type, is_soup, cost_level,
            tips, time_is_estimate, source_type, status,
            source_url, source_author, source_license, source_changes,
            image_source_url, image_author, image_license
        )
        values (
            NULL, 'Gà xào lăn', 'Thịt đùi gà ướp nghệ thơm vàng xào săn cùng sả ớt, hành tím rồi rắc thêm mè trắng và đậu phộng rang bùi béo.', NULL,
            20, 10, NULL, 'trung_binh',
            array['trua', 'toi']::text[], 'mon_man', false, 'vua',
            'Rang chín đậu phộng và mè trắng trong thời gian chờ ướp gà 15 phút giúp món ăn hoàn thành nhanh gọn và dậy mùi.', true, 'wiki', 'published',
            'https://vi.wikibooks.org/wiki/N%E1%BA%A5u_%C4%83n:G%C3%A0_x%C3%A0o_l%C4%83n', 'NewUniverse (Wikibooks tiếng Việt)', 'CC BY-SA 4.0', 'Bổ sung đầy đủ gia vị ướp thịt gà, dầu ăn và mè trắng theo đúng hướng dẫn trong phần cách làm của Wikibooks.',
            NULL, NULL, NULL
        )
        returning id into v_recipe_id;

        insert into public.recipe_ingredients (recipe_id, ingredient_id, quantity_text, note, is_optional, position)
        values
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Đùi gà')) limit 1), '2 cái', 'thái miếng vừa ăn', false, 1),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Sả')) limit 1), 'Vừa đủ', 'băm nhỏ', false, 2),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Hành tím')) limit 1), 'Vừa đủ', 'băm nhỏ', false, 3),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Ớt')) limit 1), 'Vừa đủ', 'bỏ hạt, thái lát', false, 4),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Đậu phộng')) limit 1), 'Vừa đủ', 'rang chín, đập dập', false, 5),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Mè trắng')) limit 1), 'Vừa đủ', 'rang chín', false, 6),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Bột nghệ')) limit 1), '2 muỗng', NULL, false, 7),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Hành lá')) limit 1), 'Vừa đủ', 'cắt khúc', false, 8),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Ngò rí')) limit 1), 'Vừa đủ', 'cắt khúc', false, 9),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Dầu hào')) limit 1), 'Vừa đủ', NULL, false, 10),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Hạt nêm')) limit 1), '1 muỗng cà phê', NULL, false, 11),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Đường')) limit 1), '1 muỗng cà phê', NULL, false, 12),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Muối')) limit 1), 'Vừa đủ', NULL, false, 13),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Tiêu')) limit 1), 'Vừa đủ', NULL, false, 14),
            (v_recipe_id, (select id from public.ingredients where lower(btrim(name)) = lower(btrim('Dầu ăn')) limit 1), 'Vừa đủ', NULL, false, 15);

        insert into public.recipe_steps (recipe_id, step_number, title, instruction)
        values
            (v_recipe_id, 1, 'Sơ chế và ướp gà', 'Chặt đùi gà miếng vừa ăn, ướp cùng bột nghệ, hành tím băm, đường, hạt nêm, dầu hào, muối và tiêu khoảng 15 phút; đồng thời băm sả, cắt ớt, hành ngò và rang đậu phộng, mè.'),
            (v_recipe_id, 2, 'Xào gà với sả ớt', 'Phi thơm hành tím và sả băm với dầu ăn rồi cho thịt gà vào xào săn trên lửa vừa đến khi chín, thêm ớt thái lát và nêm nếm lại vừa ăn.'),
            (v_recipe_id, 3, 'Hoàn thành', 'Cho hành lá, ngò rí, mè rang và đậu phộng đập dập vào đảo đều rồi tắt bếp dùng nóng với cơm.');
    end if;
end $$;

commit;
