-- ============================================================================
-- YUMIE ANDROID — SQL MIGRATION 005 (V2): USER TRANSACTIONAL RECIPE SAVE RPC
-- & DATA API WRITE GUARDS
-- ============================================================================
-- Rà soát & gia cố Phase 8:
-- 1. Idempotency & Optimistic Concurrency trên public.user_save_recipe(...):
--    - Khi tạo mới (p_expected_updated_at IS NULL): sử dụng UUID p_recipe_id do
--      client sinh trước. Nếu UUID đã tồn tại (do lần gửi trước đã commit nhưng
--      client mất phản hồi, hoặc xung đột UUID khác), RPC KHÔNG tạo trùng và
--      KHÔNG ghi đè dữ liệu cũ, trả lỗi PT409 (HTTP 409 Conflict trong PostgREST) rõ ràng để client đối chiếu.
--    - Khi cập nhật (p_expected_updated_at IS NOT NULL): khóa dòng FOR UPDATE,
--      kiểm tra updated_at = p_expected_updated_at; nếu đã đổi sẽ trả PT409 (HTTP 409 Conflict).
--    - Trả về jsonb { id, updated_at, status } để client đồng bộ ngay updated_at mới.
-- 2. Kiểm soát image_url & khóa đồng thời Storage:
--    - Người dùng thường chỉ được gắn URL thuộc users/<auth.uid()>/<uuid>.(jpg|png|webp)
--      (hoặc giữ nguyên URL cũ không đổi khi sửa bài bị từ chối).
--    - Hàm nội bộ private.verify_and_lock_user_recipe_image(text) (SECURITY DEFINER,
--      search_path = '', REVOKE từ public/anon) kiểm tra ảnh tồn tại trong
--      storage.objects và khóa dòng FOR UPDATE trong transaction để ngăn
--      xóa đồng thời (DELETE storage.objects sẽ phải đợi và bị chặn khi đã commit).
-- 3. Trigger private.guard_user_recipe_write() bảo vệ ngay cả khi client ghi
--    trực tiếp qua Supabase Data API thay vì qua RPC (chặn đổi owner/source/status
--    trái phép, chặn gắn URL ảnh ngoài namespace users/<uid>/, chặn pending rỗng).
-- 4. Khử trùng lặp tên nguyên liệu theo chuẩn hóa khoảng trắng + chữ thường,
--    giới hạn tên hợp lệ 2..80 ký tự và nhóm hợp lệ theo Schema V2.
-- ============================================================================

begin;

-- Trích xuất đường dẫn đối tượng trong bucket recipe-images từ URL công khai (bỏ ?query và #fragment)
create or replace function private.extract_recipe_image_object_path(p_url text)
returns text
language sql
immutable
security invoker
set search_path = ''
as $$
    select nullif(
        split_part(
            split_part(
                split_part(btrim(coalesce(p_url, '')), '/storage/v1/object/public/recipe-images/', 2),
                '?',
                1
            ),
            '#',
            1
        ),
        ''
    );
$$;

revoke all on function private.extract_recipe_image_object_path(text) from public;
grant execute on function private.extract_recipe_image_object_path(text) to authenticated;

-- Kiểm tra và khóa bản ghi ảnh trong storage.objects (nếu bucket đã cấu hình)
-- nhằm tuần tự hóa thao tác lưu công thức với thao tác xóa ảnh đồng thời.
create or replace function private.verify_and_lock_user_recipe_image(p_image_url text)
returns void
language plpgsql
security definer
set search_path = ''
as $$
declare
    v_uid uuid := (select auth.uid());
    v_clean_url text := nullif(btrim(coalesce(p_image_url, '')), '');
    v_path text;
    v_dummy uuid;
begin
    if v_clean_url is null then
        return;
    end if;

    if v_uid is null then
        raise exception 'Bạn cần đăng nhập để gắn ảnh công thức.' using errcode = '42501';
    end if;

    if v_clean_url !~ '^https?://[^/]+/storage/v1/object/public/recipe-images/' then
        raise exception 'URL ảnh công thức phải thuộc kho lưu trữ Yumie Storage hợp lệ.'
            using errcode = '22023';
    end if;

    v_path := private.extract_recipe_image_object_path(v_clean_url);
    if v_path is null or v_path !~ (
        '^users/'
        || v_uid::text
        || '/[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}\.(jpg|png|webp)$'
    ) then
        raise exception 'Ảnh công thức phải nằm trong thư mục riêng của tài khoản hiện tại.'
            using errcode = '42501';
    end if;

    if to_regclass('storage.objects') is not null
       and exists (select 1 from storage.buckets where id = 'recipe-images') then
        select o.id
        into v_dummy
        from storage.objects o
        where o.bucket_id = 'recipe-images'
          and o.name = v_path
        for update;

        if not found then
            raise exception 'Tệp ảnh không tồn tại hoặc đã bị xóa trên Storage. Vui lòng chọn ảnh lại.'
                using errcode = '22023';
        end if;
    end if;
end;
$$;

revoke all on function private.verify_and_lock_user_recipe_image(text) from public, anon, authenticated;
grant execute on function private.verify_and_lock_user_recipe_image(text) to authenticated;
drop function if exists private.verify_and_lock_user_recipe_image(uuid, text);

-- Trigger guard bảo vệ khi người dùng thường ghi trực tiếp qua PostgREST Data API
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
            -- Direct PostgREST writes need the same existence check and row lock
            -- as the transactional RPC, otherwise they bypass delete serialization.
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

drop trigger if exists yumie_guard_user_recipe_write on public.recipes;
create trigger yumie_guard_user_recipe_write
before insert or update on public.recipes
for each row execute function private.guard_user_recipe_write();

-- Xóa signature cũ (17 tham số) trước khi tạo signature mới có p_expected_updated_at & trả về jsonb
drop function if exists public.user_save_recipe(
    uuid, text, text, text, integer, integer, integer, text, text[], text,
    boolean, text, text, boolean, text, jsonb, jsonb
);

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

commit;
