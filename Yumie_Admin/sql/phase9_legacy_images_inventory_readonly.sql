-- ============================================================================
-- Yumie Phase 9 Pre-Deployment — Read-Only Legacy Image Inventory (Supabase SQL Editor)
-- Chạy truy vấn CHỈ ĐỌC (SELECT-only) này trên Supabase Cloud Dashboard -> SQL Editor
-- TRƯỚC KHI triển khai 009..012_private_user_recipe_images_storage.sql.
-- Không thay đổi bất kỳ dữ liệu hay tệp Storage nào.
-- ============================================================================

-- 1) Tổng quan toàn bộ công thức theo source_type và status
select source_type,
       status,
       count(*) as recipe_count,
       count(*) filter (where image_url ilike '%/recipe-images/users/%') as legacy_public_bucket_user_images,
       count(*) filter (where image_url ilike '%/user-recipe-images/%') as private_bucket_user_images
from public.recipes
group by source_type, status
order by source_type, status;

-- 2) Kiểm tra toàn bộ object hiện có trong bucket cũ 'recipe-images' dưới prefix 'users/%'
select o.bucket_id,
       o.name as object_path,
       split_part(o.name, '/', 2) as path_owner_id,
       o.created_at,
       o.updated_at,
       (o.metadata->>'size')::bigint as size_bytes,
       o.metadata->>'mimetype' as mime_type
from storage.objects o
where o.bucket_id = 'recipe-images'
  and o.name like 'users/%'
order by o.created_at desc, o.name;

-- 3) Đối chiếu giữa object 'recipe-images/users/%' và bảng public.recipes (phát hiện ảnh đang gắn bài viết vs ảnh mồ côi)
with legacy_objects as (
    select o.id as object_id,
           o.name as object_path,
           split_part(o.name, '/', 2) as path_owner_id,
           o.created_at,
           (o.metadata->>'size')::bigint as size_bytes
    from storage.objects o
    where o.bucket_id = 'recipe-images'
      and o.name like 'users/%'
)
select l.object_path,
       l.path_owner_id,
       l.size_bytes,
       r.id as recipe_id,
       r.owner_id as recipe_owner_id,
       r.source_type,
       r.status,
       r.title,
       r.image_url,
       case
           when r.id is null then 'ORPHAN_IN_RECIPE_IMAGES'
           when r.owner_id::text = l.path_owner_id then 'REFERENCED_OWNER_MATCH'
           else 'REFERENCED_OWNER_MISMATCH_INVESTIGATE'
       end as inventory_state
from legacy_objects l
left join public.recipes r
  on r.image_url like ('%/storage/v1/object/public/recipe-images/' || l.object_path)
order by inventory_state, l.created_at desc;

-- 4) Kiểm tra mọi công thức của user có image_url trỏ về recipe-images nhưng thiếu object thực tế hoặc trỏ host lạ
select r.id,
       r.owner_id,
       r.source_type,
       r.status,
       r.title,
       r.image_url,
       exists (
           select 1
           from storage.objects o
           where o.bucket_id = 'recipe-images'
             and r.image_url like ('%/storage/v1/object/public/recipe-images/' || o.name)
       ) as exists_in_legacy_bucket,
       exists (
           select 1
           from storage.objects o
           where o.bucket_id = 'user-recipe-images'
             and r.image_url like ('%/storage/v1/object/authenticated/user-recipe-images/' || o.name)
       ) as exists_in_private_bucket
from public.recipes r
where r.source_type = 'user'
   or r.image_url ilike '%/recipe-images/users/%'
   or r.image_url ilike '%/user-recipe-images/%'
order by r.updated_at desc;

-- 5) Kết luận nhanh (= 0 hay > 0) cho quyết định trước khi chạy migration 012:
select
    (select count(*) from storage.objects where bucket_id = 'recipe-images' and name like 'users/%')
        as legacy_storage_object_count,
    (select count(*) from public.recipes where image_url ilike '%/recipe-images/users/%')
        as recipes_referencing_legacy_user_images,
    case
        when (select count(*) from storage.objects where bucket_id = 'recipe-images' and name like 'users/%') = 0
         and (select count(*) from public.recipes where image_url ilike '%/recipe-images/users/%') = 0
            then 'READY_ZERO_LEGACY_USER_IMAGES'
        else 'MIGRATION_REQUIRED_RUN_MIGRATE_LEGACY_USER_IMAGES'
    end as pre_012_decision;
