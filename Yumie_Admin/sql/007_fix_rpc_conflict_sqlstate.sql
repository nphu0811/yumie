-- ============================================================================
-- YUMIE — SQL MIGRATION 007: FIX RPC CONFLICT SQLSTATE (40001 -> PT409)
-- ============================================================================
-- Mục đích:
-- 1. Thay thế mã lỗi xung đột nghiệp vụ chủ động '40001' bằng 'PT409' trong
--    hai RPC public.user_save_recipe(...) và public.admin_review_recipe(...),
--    tránh PostgREST hiểu nhầm thành serialization_failure và lặp retry vô hạn.
-- 2. Đồng bộ private.guard_user_recipe_write() để bản ghi Data API trực tiếp
--    cũng khóa dòng ảnh Storage đồng nhất với bản 005 mới nhất (trường hợp DB
--    đã chạy bản 005 trước bản vá Phase 8.1).
-- 3. Giữ nguyên 100% chữ ký RPC, SECURITY INVOKER, search_path = '', quyền
--    EXECUTE, kiểm tra owner/source_type/status, optimistic concurrency và
--    bảo vệ Storage từ migration 006. Không sửa dữ liệu hiện có và không chạy
--    lại migration 004.
-- ============================================================================

begin;

create or replace function private.guard_user_recipe_write()
returns trigger
language plpgsql
security invoker
set search_path = ''
as $$
declare
    v_uid uuid := (select auth.uid());
    v_clean_img text;
    v_path text;
begin
    if current_user not in ('authenticated', 'anon') then
        return new;
    end if;

    if coalesce(private.is_admin(), false) then
        return new;
    end if;

    if v_uid is null then
        raise exception 'Yêu cầu xác thực để ghi công thức.' using errcode = '42501';
    end if;

    if new.owner_id is distinct from v_uid or new.source_type is distinct from 'user' then
        raise exception 'Không được thay đổi chủ sở hữu hoặc nguồn công thức.' using errcode = '42501';
    end if;

    if new.status not in ('draft', 'pending') then
        raise exception 'Người dùng thường không có quyền tự xuất bản công thức.' using errcode = '42501';
    end if;

    if tg_op = 'UPDATE' then
        if old.owner_id is distinct from v_uid or old.source_type is distinct from 'user'
           or old.status not in ('draft', 'rejected') then
            raise exception 'Chỉ được chỉnh sửa công thức cá nhân ở trạng thái Nháp hoặc Bị từ chối.'
                using errcode = '42501';
        end if;
    end if;

    v_clean_img := nullif(btrim(coalesce(new.image_url, '')), '');
    if v_clean_img is not null then
        if tg_op = 'INSERT' or v_clean_img is distinct from nullif(btrim(coalesce(old.image_url, '')), '') then
            if v_clean_img !~ '^https?://[^/]+/storage/v1/object/public/recipe-images/' then
                raise exception 'URL ảnh công thức phải thuộc kho lưu trữ Yumie Storage hợp lệ.'
                    using errcode = '22023';
            end if;
            v_path := private.extract_recipe_image_object_path(v_clean_img);
            if v_path is null or v_path !~ (
                '^users/'
                || v_uid::text
                || '/[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}\.(jpg|png|webp)$'
            ) then
                raise exception 'Không được gắn ảnh ngoài thư mục riêng của tài khoản hiện tại.'
                    using errcode = '42501';
            end if;
            -- Đồng bộ khóa dòng ảnh cho ghi trực tiếp qua Data API giống trong RPC.
            perform private.verify_and_lock_user_recipe_image(v_clean_img);
        end if;
    end if;

    if new.status = 'pending' then
        perform 1 from public.recipe_ingredients where recipe_id = new.id;
        if not found then
            raise exception 'Công thức gửi duyệt phải có ít nhất một nguyên liệu.'
                using errcode = '22023';
        end if;
        perform 1 from public.recipe_steps where recipe_id = new.id;
        if not found then
            raise exception 'Công thức gửi duyệt phải có ít nhất một bước chế biến.'
                using errcode = '22023';
        end if;
    end if;

    return new;
end;
$$;

create or replace function public.user_save_recipe(
    p_recipe_id uuid default null,
    p_expected_updated_at timestamptz default null,
    p_title text default '',
    p_description text default null,
    p_image_url text default null,
    p_prep_minutes integer default null,
    p_cook_minutes integer default null,
    p_servings integer default null,
    p_difficulty text default 'de',
    p_meal_types text[] default array['trua']::text[],
    p_dish_type text default 'mon_man',
    p_is_soup boolean default false,
    p_cost_level text default 'vua',
    p_tips text default null,
    p_time_is_estimate boolean default false,
    p_status text default 'draft',
    p_ingredients jsonb default '[]'::jsonb,
    p_steps jsonb default '[]'::jsonb
)
returns jsonb
language plpgsql
security invoker
set search_path = ''
as $$
declare
    v_uid uuid := (select auth.uid());
    v_recipe_id uuid;
    v_existing_owner uuid;
    v_existing_source_type text;
    v_existing_status text;
    v_existing_updated_at timestamptz;
    v_existing_image_url text;
    v_final_updated_at timestamptz;
    v_target_status text := lower(btrim(coalesce(p_status, 'draft')));
    v_clean_title text := btrim(coalesce(p_title, ''));
    v_clean_image_url text := nullif(btrim(coalesce(p_image_url, '')), '');
    v_ing jsonb;
    v_step jsonb;
    v_ing_id uuid;
    v_ing_name text;
    v_ing_group text;
    v_qty_text text;
    v_step_instruction text;
    v_pos integer := 0;
    v_step_num integer := 0;
begin
    if v_uid is null then
        raise exception 'Bạn cần đăng nhập để lưu công thức cá nhân.'
            using errcode = '42501';
    end if;

    if v_target_status not in ('draft', 'pending') then
        raise exception 'Người dùng chỉ được lưu nháp (draft) hoặc gửi duyệt (pending).'
            using errcode = '42501';
    end if;

    if char_length(v_clean_title) < 2 then
        raise exception 'Tên món ăn phải có ít nhất 2 ký tự.'
            using errcode = '22023';
    end if;

    if p_ingredients is null or jsonb_typeof(p_ingredients) <> 'array' then
        raise exception 'Danh sách nguyên liệu phải là mảng JSON hợp lệ.'
            using errcode = '22023';
    end if;

    if p_steps is null or jsonb_typeof(p_steps) <> 'array' then
        raise exception 'Danh sách bước chế biến phải là mảng JSON hợp lệ.'
            using errcode = '22023';
    end if;

    if jsonb_array_length(p_ingredients) > 100 or jsonb_array_length(p_steps) > 100 then
        raise exception 'Mỗi công thức tối đa 100 nguyên liệu và 100 bước chế biến.'
            using errcode = '22023';
    end if;

    if v_target_status = 'pending' then
        if jsonb_array_length(p_ingredients) = 0 then
            raise exception 'Công thức gửi duyệt phải có ít nhất một nguyên liệu.'
                using errcode = '22023';
        end if;

        if jsonb_array_length(p_steps) = 0 then
            raise exception 'Công thức gửi duyệt phải có ít nhất một bước chế biến.'
                using errcode = '22023';
        end if;
    end if;

    if p_expected_updated_at is null then
        -- TẠO MỚI (IDEMPOTENT THEO UUID DO CLIENT TẠO TRƯỚC)
        v_recipe_id := coalesce(p_recipe_id, gen_random_uuid());

        if v_clean_image_url is not null then
            perform private.verify_and_lock_user_recipe_image(v_clean_image_url);
        end if;

        begin
            insert into public.recipes (
                id,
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
                status
            )
            values (
                v_recipe_id,
                v_uid,
                v_clean_title,
                nullif(btrim(coalesce(p_description, '')), ''),
                v_clean_image_url,
                p_prep_minutes,
                p_cook_minutes,
                p_servings,
                nullif(btrim(coalesce(p_difficulty, '')), ''),
                p_meal_types,
                coalesce(nullif(btrim(coalesce(p_dish_type, '')), ''), 'mon_man'),
                coalesce(p_is_soup, false),
                nullif(btrim(coalesce(p_cost_level, '')), ''),
                nullif(btrim(coalesce(p_tips, '')), ''),
                coalesce(p_time_is_estimate, false),
                'user',
                'draft'
            );
        exception
            when unique_violation then
                raise exception 'Công thức với mã thao tác này đã tồn tại trên máy chủ. Vui lòng đối chiếu và tải lại dữ liệu trước khi lưu tiếp.'
                    using errcode = 'PT409';
        end;
    else
        -- CẬP NHẬT VỚI OPTIMISTIC CONCURRENCY CHECK (p_expected_updated_at)
        if p_recipe_id is null then
            raise exception 'Thiếu mã công thức cần cập nhật.'
                using errcode = '22023';
        end if;

        select r.owner_id, r.source_type, r.status, r.updated_at, r.image_url
        into v_existing_owner, v_existing_source_type, v_existing_status, v_existing_updated_at, v_existing_image_url
        from public.recipes r
        where r.id = p_recipe_id
        for update;

        if not found then
            raise exception 'Không tìm thấy công thức cần chỉnh sửa hoặc công thức đã bị xóa.'
                using errcode = 'P0002';
        end if;

        if v_existing_owner is distinct from v_uid or v_existing_source_type <> 'user' then
            raise exception 'Bạn không có quyền chỉnh sửa công thức này.'
                using errcode = '42501';
        end if;

        if v_existing_status not in ('draft', 'rejected') then
            raise exception 'Chỉ được chỉnh sửa công thức đang ở trạng thái Nháp hoặc Bị từ chối.'
                using errcode = '42501';
        end if;

        if v_existing_updated_at is distinct from p_expected_updated_at then
            raise exception 'Công thức đã thay đổi kể từ lúc bạn mở biểu mẫu. Vui lòng tải lại dữ liệu mới nhất.'
                using errcode = 'PT409';
        end if;

        if v_clean_image_url is not null
           and v_clean_image_url is distinct from nullif(btrim(coalesce(v_existing_image_url, '')), '') then
            perform private.verify_and_lock_user_recipe_image(v_clean_image_url);
        end if;

        v_recipe_id := p_recipe_id;

        delete from public.recipe_ingredients where recipe_id = v_recipe_id;
        delete from public.recipe_steps where recipe_id = v_recipe_id;

        update public.recipes
        set
            title = v_clean_title,
            description = nullif(btrim(coalesce(p_description, '')), ''),
            image_url = v_clean_image_url,
            prep_minutes = p_prep_minutes,
            cook_minutes = p_cook_minutes,
            servings = p_servings,
            difficulty = nullif(btrim(coalesce(p_difficulty, '')), ''),
            meal_types = p_meal_types,
            dish_type = coalesce(nullif(btrim(coalesce(p_dish_type, '')), ''), 'mon_man'),
            is_soup = coalesce(p_is_soup, false),
            cost_level = nullif(btrim(coalesce(p_cost_level, '')), ''),
            tips = nullif(btrim(coalesce(p_tips, '')), ''),
            time_is_estimate = coalesce(p_time_is_estimate, false),
            status = 'draft'
        where id = v_recipe_id;
    end if;

    -- Chèn danh sách nguyên liệu theo position 1..N
    for v_ing in select value from jsonb_array_elements(p_ingredients)
    loop
        v_pos := v_pos + 1;
        v_ing_id := nullif(btrim(coalesce(v_ing ->> 'ingredient_id', '')), '')::uuid;
        v_ing_name := regexp_replace(btrim(coalesce(v_ing ->> 'ingredient_name', '')), '\s+', ' ', 'g');
        v_qty_text := btrim(coalesce(v_ing ->> 'quantity_text', ''));
        v_ing_group := coalesce(nullif(btrim(coalesce(v_ing ->> 'ingredient_group', '')), ''), 'khac');

        if v_qty_text = '' then
            raise exception 'Định lượng nguyên liệu thứ % không được để trống.', v_pos
                using errcode = '22023';
        end if;

        if v_ing_group not in ('trung','thit','ca','rau','dau_hu','ca_chua','ga','mi_bun','khac') then
            v_ing_group := 'khac';
        end if;

        if v_ing_id is null then
            if char_length(v_ing_name) < 2 or char_length(v_ing_name) > 80 then
                raise exception 'Tên nguyên liệu mới thứ % phải từ 2 đến 80 ký tự.', v_pos
                    using errcode = '22023';
            end if;

            select i.id into v_ing_id
            from public.ingredients i
            where lower(regexp_replace(btrim(i.name), '\s+', ' ', 'g')) = lower(v_ing_name)
            limit 1;

            if v_ing_id is null then
                insert into public.ingredients (name, ingredient_group, created_by)
                values (v_ing_name, v_ing_group, v_uid)
                on conflict do nothing
                returning id into v_ing_id;

                if v_ing_id is null then
                    select i.id into v_ing_id
                    from public.ingredients i
                    where lower(regexp_replace(btrim(i.name), '\s+', ' ', 'g')) = lower(v_ing_name)
                    limit 1;
                end if;
            end if;
        end if;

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
            v_ing_id,
            v_qty_text,
            nullif(btrim(coalesce(v_ing ->> 'note', '')), ''),
            coalesce((v_ing ->> 'is_optional')::boolean, false),
            v_pos
        );
    end loop;

    -- Chèn danh sách bước nấu theo step_number 1..M
    for v_step in select value from jsonb_array_elements(p_steps)
    loop
        v_step_num := v_step_num + 1;
        v_step_instruction := btrim(coalesce(v_step ->> 'instruction', ''));
        if char_length(v_step_instruction) < 10 then
            raise exception 'Bước thứ % phải mô tả tối thiểu 10 ký tự.', v_step_num
                using errcode = '22023';
        end if;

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
            v_step_instruction
        );
    end loop;

    if v_target_status = 'pending' then
        update public.recipes
        set status = 'pending'
        where id = v_recipe_id;
    end if;

    select r.updated_at, r.status
    into v_final_updated_at, v_target_status
    from public.recipes r
    where r.id = v_recipe_id;

    return jsonb_build_object(
        'id', v_recipe_id,
        'updated_at', v_final_updated_at,
        'status', v_target_status
    );
end;
$$;

revoke all on function public.user_save_recipe(
    uuid, timestamptz, text, text, text, integer, integer, integer, text, text[], text,
    boolean, text, text, boolean, text, jsonb, jsonb
) from public, anon, authenticated;

grant execute on function public.user_save_recipe(
    uuid, timestamptz, text, text, text, integer, integer, integer, text, text[], text,
    boolean, text, text, boolean, text, jsonb, jsonb
) to authenticated;

create or replace function public.admin_review_recipe(
    p_recipe_id uuid,
    p_decision text,
    p_expected_updated_at timestamptz
)
returns uuid
language plpgsql
security invoker
set search_path = ''
as $$
declare
    v_recipe public.recipes%rowtype;
begin
    if not coalesce(private.is_admin(), false) then
        raise exception 'Tài khoản không có quyền quản trị.' using errcode = '42501';
    end if;
    if p_decision is null or p_decision not in ('published', 'rejected') then
        raise exception 'Quyết định duyệt không hợp lệ.' using errcode = '22023';
    end if;

    select r.* into v_recipe from public.recipes r where r.id = p_recipe_id for update;
    if not found then
        raise exception 'Không tìm thấy công thức.' using errcode = 'P0002';
    end if;
    if v_recipe.status <> 'pending' or p_expected_updated_at is null
       or v_recipe.updated_at is distinct from p_expected_updated_at then
        raise exception 'Công thức đã thay đổi hoặc đã được xử lý. Vui lòng tải lại.' using errcode = 'PT409';
    end if;

    if p_decision = 'published' then
        -- Keep existing child rows stable while validating and changing status.
        perform 1 from public.recipe_ingredients where recipe_id = p_recipe_id for share;
        if not found then
            raise exception 'Công thức xuất bản phải có ít nhất một nguyên liệu.' using errcode = '22023';
        end if;
        perform 1 from public.recipe_steps where recipe_id = p_recipe_id for share;
        if not found then
            raise exception 'Công thức xuất bản phải có ít nhất một bước chế biến.' using errcode = '22023';
        end if;
    end if;

    -- Source/owner/content stay unchanged. Existing attribution constraints still apply.
    update public.recipes set status = p_decision where id = p_recipe_id;
    return p_recipe_id;
end;
$$;

revoke all on function public.admin_review_recipe(uuid, text, timestamptz) from public, anon, authenticated;
grant execute on function public.admin_review_recipe(uuid, text, timestamptz) to authenticated;

commit;
