-- PROPOSAL: review before running manually. No application tables/columns changed.
-- Requires Schema V2, private.is_admin() and existing RLS. Not run by the frontend.
begin;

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
        raise exception 'Công thức đã thay đổi hoặc đã được xử lý. Vui lòng tải lại.' using errcode = '40001';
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
