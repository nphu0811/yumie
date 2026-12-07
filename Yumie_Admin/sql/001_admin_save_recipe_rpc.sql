-- ============================================================================
-- YUMIE ADMIN — SQL MIGRATION 001: TRANSACTIONAL RECIPE SAVE RPC
-- ============================================================================
-- Lý do cần chạy migration này:
-- 1. Khi thêm hoặc sửa một công thức trên Admin Web, dữ liệu nằm trên 3 bảng:
--    public.recipes, public.recipe_ingredients và public.recipe_steps.
-- 2. Nếu gọi nhiều HTTP request rời rạc từ JavaScript, khi bước lưu nguyên liệu
--    hoặc các bước nấu bị lỗi (ví dụ sai khóa ngoại hoặc câu hướng dẫn < 10 ký tự),
--    bảng recipes vẫn bị ghi dở dang gây mất toàn vẹn dữ liệu.
-- 3. Hàm public.admin_save_recipe(...) chạy trọn gói trong MỘT transaction của
--    PostgreSQL, giữ nguyên cơ chế RLS (SECURITY INVOKER), kiểm tra quyền Admin
--    qua private.is_admin(), và không đụng tới cột tự tính total_minutes.
--
-- Bản rà soát: giữ nguyên nguồn/chủ sở hữu khi sửa; kiểm tra điều kiện xuất bản.
-- Chữ ký RPC giữ nguyên để tương thích DAO hiện tại.
--
-- Cách chạy:
-- Mở Supabase Dashboard -> SQL Editor -> dán toàn bộ nội dung file này và nhấn Run.
-- ============================================================================

begin;

create or replace function public.admin_save_recipe(
    p_recipe_id uuid default null,
    p_title text default '',
    p_description text default null,
    p_image_url text default null,
    p_prep_minutes integer default null,
    p_cook_minutes integer default null,
    p_servings integer default null,
    p_difficulty text default null,
    p_meal_types text[] default array['trua', 'toi']::text[],
    p_dish_type text default 'mon_man',
    p_is_soup boolean default false,
    p_cost_level text default null,
    p_tips text default null,
    p_time_is_estimate boolean default false,
    p_source_type text default 'user',
    p_status text default 'draft',
    p_source_url text default null,
    p_source_author text default null,
    p_source_license text default null,
    p_source_changes text default null,
    p_image_source_url text default null,
    p_image_author text default null,
    p_image_license text default null,
    p_ingredients jsonb default '[]'::jsonb,
    p_steps jsonb default '[]'::jsonb
)
returns uuid
language plpgsql
security invoker
set search_path = ''
as $$
declare
    v_recipe_id uuid;
    v_owner_id uuid;
    v_existing_owner uuid;
    v_existing_source_type text;
    v_ing jsonb;
    v_step jsonb;
    v_pos integer := 0;
    v_step_num integer := 0;
begin
    -- 1. Kiểm tra quyền Admin ở phía server (kết hợp cùng RLS trên các bảng)
    if not coalesce(private.is_admin(), false) then
        raise exception 'Tài khoản không có quyền quản trị.'
            using errcode = '42501';
    end if;

    if p_ingredients is null or jsonb_typeof(p_ingredients) <> 'array' then
        raise exception 'Danh sách nguyên liệu phải là mảng JSON hợp lệ.'
            using errcode = '22023';
    end if;

    if p_steps is null or jsonb_typeof(p_steps) <> 'array' then
        raise exception 'Danh sách bước chế biến phải là mảng JSON hợp lệ.'
            using errcode = '22023';
    end if;

    -- Kiểm tra dữ liệu bắt buộc phía server.
    if p_source_type is null or p_source_type not in ('wiki', 'user') then
        raise exception 'Nguồn công thức không hợp lệ.'
            using errcode = '22023';
    end if;

    if p_status is null or p_status not in ('draft', 'pending', 'published', 'rejected') then
        raise exception 'Trạng thái công thức không hợp lệ.'
            using errcode = '22023';
    end if;

    if jsonb_array_length(p_ingredients) > 100 or jsonb_array_length(p_steps) > 100 then
        raise exception 'Mỗi công thức tối đa 100 nguyên liệu và 100 bước chế biến.'
            using errcode = '22023';
    end if;

    if p_status = 'published' then
        if jsonb_array_length(p_ingredients) = 0 then
            raise exception 'Công thức xuất bản phải có ít nhất một nguyên liệu.'
                using errcode = '22023';
        end if;

        if jsonb_array_length(p_steps) = 0 then
            raise exception 'Công thức xuất bản phải có ít nhất một bước chế biến.'
                using errcode = '22023';
        end if;
    end if;

    -- 2. Xác định chủ sở hữu. Khi sửa, khóa dòng để giữ nguyên nguồn và chủ sở hữu.
    if p_recipe_id is null then
        if p_source_type = 'wiki' then
            v_owner_id := null;
        else
            v_owner_id := (select auth.uid());
        end if;
    else
        select r.owner_id, r.source_type
        into v_existing_owner, v_existing_source_type
        from public.recipes r
        where r.id = p_recipe_id
        for update;

        if not found then
            raise exception 'Không tìm thấy công thức cần cập nhật.'
                using errcode = 'P0002';
        end if;

        if p_source_type is distinct from v_existing_source_type then
            raise exception 'Không được thay đổi nguồn của công thức đã tạo.'
                using errcode = '22023';
        end if;

        v_owner_id := v_existing_owner;
    end if;

    -- 3. Thêm mới hoặc cập nhật bảng public.recipes (KHÔNG ghi cột generated total_minutes)
    if p_recipe_id is null then
        insert into public.recipes (
            owner_id,
            title,
            description,
            image_url,
            prep_minutes,
            cook_minutes,
            servings,
            difficulty,
            meal_types,
            dish_type,
            is_soup,
            cost_level,
            tips,
            time_is_estimate,
            source_type,
            status,
            source_url,
            source_author,
            source_license,
            source_changes,
            image_source_url,
            image_author,
            image_license
        )
        values (
            v_owner_id,
            btrim(coalesce(p_title, '')),
            nullif(btrim(coalesce(p_description, '')), ''),
            nullif(btrim(coalesce(p_image_url, '')), ''),
            p_prep_minutes,
            p_cook_minutes,
            p_servings,
            nullif(btrim(coalesce(p_difficulty, '')), ''),
            p_meal_types,
            p_dish_type,
            coalesce(p_is_soup, false),
            nullif(btrim(coalesce(p_cost_level, '')), ''),
            nullif(btrim(coalesce(p_tips, '')), ''),
            coalesce(p_time_is_estimate, false),
            p_source_type,
            p_status,
            nullif(btrim(coalesce(p_source_url, '')), ''),
            nullif(btrim(coalesce(p_source_author, '')), ''),
            nullif(btrim(coalesce(p_source_license, '')), ''),
            nullif(btrim(coalesce(p_source_changes, '')), ''),
            nullif(btrim(coalesce(p_image_source_url, '')), ''),
            nullif(btrim(coalesce(p_image_author, '')), ''),
            nullif(btrim(coalesce(p_image_license, '')), '')
        )
        returning id into v_recipe_id;
    else
        update public.recipes
        set
            title = btrim(coalesce(p_title, '')),
            description = nullif(btrim(coalesce(p_description, '')), ''),
            image_url = nullif(btrim(coalesce(p_image_url, '')), ''),
            prep_minutes = p_prep_minutes,
            cook_minutes = p_cook_minutes,
            servings = p_servings,
            difficulty = nullif(btrim(coalesce(p_difficulty, '')), ''),
            meal_types = p_meal_types,
            dish_type = p_dish_type,
            is_soup = coalesce(p_is_soup, false),
            cost_level = nullif(btrim(coalesce(p_cost_level, '')), ''),
            tips = nullif(btrim(coalesce(p_tips, '')), ''),
            time_is_estimate = coalesce(p_time_is_estimate, false),
            status = p_status,
            source_url = nullif(btrim(coalesce(p_source_url, '')), ''),
            source_author = nullif(btrim(coalesce(p_source_author, '')), ''),
            source_license = nullif(btrim(coalesce(p_source_license, '')), ''),
            source_changes = nullif(btrim(coalesce(p_source_changes, '')), ''),
            image_source_url = nullif(btrim(coalesce(p_image_source_url, '')), ''),
            image_author = nullif(btrim(coalesce(p_image_author, '')), ''),
            image_license = nullif(btrim(coalesce(p_image_license, '')), '')
        where id = p_recipe_id
        returning id into v_recipe_id;

        if v_recipe_id is null then
            raise exception 'Không tìm thấy công thức cần cập nhật.'
                using errcode = 'P0002';
        end if;

        -- Xóa danh sách nguyên liệu & bước nấu cũ trong cùng transaction trước khi chèn mới
        delete from public.recipe_ingredients where recipe_id = v_recipe_id;
        delete from public.recipe_steps where recipe_id = v_recipe_id;
    end if;

    -- 4. Chèn danh sách nguyên liệu theo đúng thứ tự position (1..N)
    for v_ing in select value from jsonb_array_elements(p_ingredients)
    loop
        v_pos := v_pos + 1;
        insert into public.recipe_ingredients (
            recipe_id,
            ingredient_id,
            quantity_text,
            note,
            is_optional,
            position
        )
        values (
            v_recipe_id,
            (v_ing ->> 'ingredient_id')::uuid,
            btrim(coalesce(v_ing ->> 'quantity_text', '')),
            nullif(btrim(coalesce(v_ing ->> 'note', '')), ''),
            coalesce((v_ing ->> 'is_optional')::boolean, false),
            v_pos
        );
    end loop;

    -- 5. Chèn danh sách các bước nấu theo thứ tự step_number (1..M)
    for v_step in select value from jsonb_array_elements(p_steps)
    loop
        v_step_num := v_step_num + 1;
        insert into public.recipe_steps (
            recipe_id,
            step_number,
            title,
            instruction
        )
        values (
            v_recipe_id,
            v_step_num,
            nullif(btrim(coalesce(v_step ->> 'title', '')), ''),
            btrim(coalesce(v_step ->> 'instruction', ''))
        );
    end loop;

    return v_recipe_id;
end;
$$;

revoke all on function public.admin_save_recipe(
    uuid, text, text, text, integer, integer, integer, text, text[], text,
    boolean, text, text, boolean, text, text, text, text, text, text,
    text, text, text, jsonb, jsonb
) from public, anon, authenticated;

grant execute on function public.admin_save_recipe(
    uuid, text, text, text, integer, integer, integer, text, text[], text,
    boolean, text, text, boolean, text, text, text, text, text, text,
    text, text, text, jsonb, jsonb
) to authenticated;

commit;
