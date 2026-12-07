-- ============================================================================
-- YUMIE — SQL MIGRATION 008: OAUTH PROFILE METADATA & AVATAR SYNC (GOOGLE/FB)
-- ============================================================================
-- Mục đích:
-- 1. Nâng cấp trigger private.create_profile_for_new_user() để đọc chuẩn tên hiển
--    thị (display_name -> full_name -> name -> user_name -> email -> mặc định)
--    và avatar_url (avatar_url / picture string / picture.data.url chỉ https://)
--    khi người dùng đăng nhập lần đầu qua Google hoặc Facebook.
-- 2. Bổ sung trigger đồng bộ nhẹ khi auth.users cập nhật metadata (ví dụ liên kết
--    danh tính hợp lệ trên cùng user_id), KHÔNG tạo profile trùng và KHÔNG ghi đè
--    display_name/avatar_url tùy chỉnh đã có của người dùng.
-- 3. Không thay đổi migrations 001–004, không đụng dữ liệu import 004,
--    không nới lỏng RLS hay phân quyền bảng public.profiles / auth.users.
-- ============================================================================

begin;

create or replace function private.extract_oauth_display_name(
    p_meta jsonb,
    p_email text
)
returns text
language plpgsql
immutable
set search_path = ''
as $$
declare
    v_candidate text;
    v_email_prefix text;
begin
    v_candidate := coalesce(
        nullif(regexp_replace(btrim(coalesce(p_meta ->> 'display_name', '')), '\s+', ' ', 'g'), ''),
        nullif(regexp_replace(btrim(coalesce(p_meta ->> 'full_name', '')), '\s+', ' ', 'g'), ''),
        nullif(regexp_replace(btrim(coalesce(p_meta ->> 'name', '')), '\s+', ' ', 'g'), ''),
        nullif(regexp_replace(btrim(coalesce(p_meta ->> 'user_name', '')), '\s+', ' ', 'g'), '')
    );

    if v_candidate is null and p_email is not null and btrim(p_email) ~ '^[^@]+@[^@]+$' then
        v_email_prefix := regexp_replace(btrim(split_part(btrim(p_email), '@', 1)), '\s+', ' ', 'g');
        v_candidate := nullif(v_email_prefix, '');
    end if;

    v_candidate := left(coalesce(v_candidate, 'Đầu bếp Yumie'), 80);
    if char_length(btrim(v_candidate)) = 0 then
        return 'Đầu bếp Yumie';
    end if;
    return v_candidate;
end;
$$;

revoke all on function private.extract_oauth_display_name(jsonb, text) from public, anon, authenticated;

create or replace function private.extract_oauth_avatar_url(p_meta jsonb)
returns text
language plpgsql
immutable
set search_path = ''
as $$
declare
    v_url text;
begin
    if p_meta is null then
        return null;
    end if;

    if jsonb_typeof(p_meta -> 'avatar_url') = 'string' then
        v_url := nullif(btrim(p_meta ->> 'avatar_url'), '');
    end if;

    if v_url is null and jsonb_typeof(p_meta -> 'picture') = 'string' then
        v_url := nullif(btrim(p_meta ->> 'picture'), '');
    end if;

    if v_url is null and jsonb_typeof(p_meta -> 'picture') = 'object' then
        v_url := nullif(btrim(coalesce(p_meta -> 'picture' -> 'data' ->> 'url', '')), '');
    end if;

    if v_url is null or char_length(v_url) > 2048 then
        return null;
    end if;

    if v_url !~* '^https://\S+$' then
        return null;
    end if;

    return v_url;
end;
$$;

revoke all on function private.extract_oauth_avatar_url(jsonb) from public, anon, authenticated;

create or replace function private.create_profile_for_new_user()
returns trigger
language plpgsql
security definer
set search_path = ''
as $$
declare
    v_email text := nullif(to_jsonb(new) ->> 'email', '');
    v_display_name text;
    v_avatar_url text;
begin
    v_display_name := private.extract_oauth_display_name(new.raw_user_meta_data, v_email);
    v_avatar_url := private.extract_oauth_avatar_url(new.raw_user_meta_data);

    insert into public.profiles (id, display_name, avatar_url)
    values (new.id, v_display_name, v_avatar_url)
    on conflict (id) do nothing;

    return new;
end;
$$;

revoke all on function private.create_profile_for_new_user() from public, anon, authenticated;

create or replace function private.sync_profile_from_oauth_metadata()
returns trigger
language plpgsql
security definer
set search_path = ''
as $$
declare
    v_email text := nullif(to_jsonb(new) ->> 'email', '');
    v_display_name text;
    v_avatar_url text;
begin
    v_display_name := private.extract_oauth_display_name(new.raw_user_meta_data, v_email);
    v_avatar_url := private.extract_oauth_avatar_url(new.raw_user_meta_data);

    insert into public.profiles (id, display_name, avatar_url)
    values (new.id, v_display_name, v_avatar_url)
    on conflict (id) do update
    set
        avatar_url = coalesce(public.profiles.avatar_url, excluded.avatar_url),
        display_name = case
            when btrim(public.profiles.display_name) = 'Đầu bếp Yumie'
                 and btrim(excluded.display_name) <> 'Đầu bếp Yumie'
            then excluded.display_name
            else public.profiles.display_name
        end;

    return new;
end;
$$;

revoke all on function private.sync_profile_from_oauth_metadata() from public, anon, authenticated;

do $$
begin
    drop trigger if exists yumie_on_auth_user_created on auth.users;
    create trigger yumie_on_auth_user_created
        after insert on auth.users
        for each row execute function private.create_profile_for_new_user();

    drop trigger if exists yumie_on_auth_user_updated on auth.users;
    create trigger yumie_on_auth_user_updated
        after update of raw_user_meta_data on auth.users
        for each row execute function private.sync_profile_from_oauth_metadata();
exception
    when insufficient_privilege then
        raise exception 'Không đủ quyền cài trigger trên auth.users. Migration 008 bị hủy để đảm bảo tính toàn vẹn.';
end;
$$;

commit;
