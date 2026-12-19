-- ============================================================================
-- YUMIE — SQL MIGRATION 009: RECIPE CATEGORIES & 100 WIKI CLASSIFICATION
-- ============================================================================
-- Mục đích:
-- 1. Bổ sung cột public.recipes.category để phân loại chi tiết các nhóm món ăn
--    phục vụ HomeFragment (Thức ăn nhanh, Ăn vặt, Bún/Phở/Mì/Cháo, Cơm,
--    Món chay, Món dinh dưỡng, Tráng miệng) và nhóm Món chính cho món mặn/canh.
-- 2. Giữ nguyên toàn bộ meal_types, dish_type và is_soup phục vụ RecommendationEngine.
-- 3. Phân loại chính xác 100 công thức Wiki theo bản chất món ăn (KHÔNG đồng nhất
--    món < 30 phút với Thức ăn nhanh, KHÔNG gắn tuyên bố y khoa/dinh dưỡng chưa
--    kiểm chứng). Khớp đồng thời theo UUID live và theo title chuẩn của 004.
-- ============================================================================

begin;

alter table public.recipes
    add column if not exists category text;

update public.recipes
set category = 'mon_chinh'
where category is null
   or category not in (
       'thuc_an_nhanh',
       'an_vat',
       'bun_pho_mi_chao',
       'com',
       'mon_chay',
       'mon_dinh_duong',
       'trang_mieng',
       'mon_chinh'
   );

alter table public.recipes
    alter column category set default 'mon_chinh';

alter table public.recipes
    alter column category set not null;

alter table public.recipes
    drop constraint if exists recipes_category_check;

alter table public.recipes
    add constraint recipes_category_check check (
        category in (
            'thuc_an_nhanh',
            'an_vat',
            'bun_pho_mi_chao',
            'com',
            'mon_chay',
            'mon_dinh_duong',
            'trang_mieng',
            'mon_chinh'
        )
    );

create index if not exists recipes_category_idx
    on public.recipes(category);

-- Phân loại tường minh từng công thức trong 100 công thức Wiki chuẩn hóa.
with wiki_classification(id, title, category) as (
    values
        -- 1. Tráng miệng (5)
        ('3daebf14-96e2-464e-9489-cc755eccf4c6'::uuid, 'Chè bà ba', 'trang_mieng'),
        ('0848e124-f1d5-4da1-a875-346be16416a4'::uuid, 'Chè bắp', 'trang_mieng'),
        ('0b75578a-8c66-4496-bfde-190c27aaf7ae'::uuid, 'Chè bưởi', 'trang_mieng'),
        ('d89a9d7f-9d9c-484b-83ee-f777f2d57adc'::uuid, 'Chè chuối', 'trang_mieng'),
        ('9ae9db8d-e238-40cf-82ce-48ab37fe8573'::uuid, 'Chè khúc bạch', 'trang_mieng'),

        -- 2. Cơm (5)
        ('b7136169-2f9b-4505-a5e9-5ed67c12b5ab'::uuid, 'Cơm chiên tôm trứng', 'com'),
        ('0937eb16-0ec5-4c0e-a503-47f0aed6565a'::uuid, 'Cơm hến', 'com'),
        ('3dcca5d2-dc5a-4927-9be5-e712d64d949b'::uuid, 'Cơm rang trứng', 'com'),
        ('a5c723de-c81f-4481-ab4e-5d1fe45c3282'::uuid, 'Cơm sườn nướng (Sườn bì chả)', 'com'),
        ('00cec2b5-a60b-457d-ac7a-e0ed27f74adc'::uuid, 'Cơm tấm sườn nướng', 'com'),

        -- 3. Bún/Phở/Mì/Cháo (26 — trong đó 6 món chay vẫn giữ dish_type='mon_chay')
        ('301ece2b-9f09-43ee-99ac-219655118ee0'::uuid, 'Bánh canh cua', 'bun_pho_mi_chao'),
        ('507bb941-29ec-46e6-899c-75c0f5530056'::uuid, 'Bánh đa cua', 'bun_pho_mi_chao'),
        ('5c693bec-4123-4e46-bb8a-24dc7267b94e'::uuid, 'Bún bò chay', 'bun_pho_mi_chao'),
        ('94dbbb00-ffbb-446e-b6ce-8e56d0e31197'::uuid, 'Bún bò Huế', 'bun_pho_mi_chao'),
        ('a473296a-6ad7-43ad-bb29-9491051a344c'::uuid, 'Bún bung', 'bun_pho_mi_chao'),
        ('9f3d9b42-b24b-4b86-b90d-8de9f27975ca'::uuid, 'Bún chả cá Nha Trang', 'bun_pho_mi_chao'),
        ('24eaa9cb-6995-450b-a439-03fe40dd8b98'::uuid, 'Bún đậu mắm tôm', 'bun_pho_mi_chao'),
        ('c5bbfee9-1a33-4f4b-a96c-2f8f0998f324'::uuid, 'Bún gạo xào tôm trứng', 'bun_pho_mi_chao'),
        ('02708982-358e-46a4-b1c3-d17860d61438'::uuid, 'Bún mắm', 'bun_pho_mi_chao'),
        ('5d4e45a3-6d4f-4207-b95c-9f2a934fe78d'::uuid, 'Bún mọc', 'bun_pho_mi_chao'),
        ('778afd10-c3d6-48c8-893e-da5b975bc067'::uuid, 'Bún nước tương', 'bun_pho_mi_chao'),
        ('c40a00ea-e448-4049-90d5-aa88da3e066a'::uuid, 'Bún ốc', 'bun_pho_mi_chao'),
        ('ff3aa67e-94d5-48f2-80c0-6bdf66c99002'::uuid, 'Bún riêu cua', 'bun_pho_mi_chao'),
        ('71744582-4798-4052-b159-15d4fc48713f'::uuid, 'Bún thang', 'bun_pho_mi_chao'),
        ('8328e2d0-bdf7-4ba6-8c31-eeef559802e6'::uuid, 'Bún thịt xào', 'bun_pho_mi_chao'),
        ('1f51f528-42cf-487e-a5e1-d71478552b53'::uuid, 'Bún trộn chay', 'bun_pho_mi_chao'),
        ('026b753e-88a1-4f66-af2b-7c4ff01a2563'::uuid, 'Bún xào chay', 'bun_pho_mi_chao'),
        ('cdd5b781-0ba5-447e-a934-7538897fe96f'::uuid, 'Cao lầu chay', 'bun_pho_mi_chao'),
        ('4449b23d-11c1-4099-8022-4bb3aa2a49ed'::uuid, 'Cao lầu Hội An', 'bun_pho_mi_chao'),
        ('13d0d043-b4c0-4c3b-b15a-2d6681f788bb'::uuid, 'Cháo gà', 'bun_pho_mi_chao'),
        ('84c5dfd9-ccd6-43bf-a8f6-105059f023e6'::uuid, 'Cháo sườn', 'bun_pho_mi_chao'),
        ('eb90aa1c-1e25-4be9-aa3d-4cac59653985'::uuid, 'Hủ tiếu chay', 'bun_pho_mi_chao'),
        ('1c221b68-bae4-4fb0-b963-517dd0ae86d5'::uuid, 'Hủ tiếu Nam Vang', 'bun_pho_mi_chao'),
        ('182f8e32-fe20-4bfe-b9f9-13030c6eab81'::uuid, 'Mì xào thịt bò cải ngọt', 'bun_pho_mi_chao'),
        ('2f000081-e875-498a-bf76-f13ef474dbf1'::uuid, 'Phở bò', 'bun_pho_mi_chao'),
        ('888e92c3-bb47-4314-bfb2-d0db08523183'::uuid, 'Phở gà', 'bun_pho_mi_chao'),

        -- 4. Món chay không thuộc nhóm bún/phở/mì (7)
        ('890200c4-65e1-4f7d-ae87-d03e25087275'::uuid, 'Chả giò chay', 'mon_chay'),
        ('3cd2c839-6ffd-4829-86bc-54386a6487bc'::uuid, 'Gỏi bưởi chay', 'mon_chay'),
        ('e5bce18f-e6fb-413c-8f95-d14c9de58f99'::uuid, 'Hoa cải xào nấm chao', 'mon_chay'),
        ('6b45ea7b-c996-4b4e-b46a-4971889ce72c'::uuid, 'Khoai tây xào cà chua', 'mon_chay'),
        ('88338804-85a4-48f0-bf9b-7e32668908b9'::uuid, 'Mướp xào nấm', 'mon_chay'),
        ('1c7eef2f-e9a6-40de-9daa-d575b01060de'::uuid, 'Nấm kho tiêu chay', 'mon_chay'),
        ('f7f1fb4c-4820-4db5-b655-4a28721b349b'::uuid, 'Nấm kim châm hấp nước tương', 'mon_chay'),

        -- 5. Thức ăn nhanh (6 — phân loại theo đặc thù món tiện lợi mang đi/ăn liền)
        ('ed1cdaed-7735-4b8e-b4c5-46980c7721ad'::uuid, 'Bánh mì bò kho', 'thuc_an_nhanh'),
        ('0624a4f3-6a14-42b2-974a-9c1178ff88d9'::uuid, 'Bánh mì chảo', 'thuc_an_nhanh'),
        ('457f3a25-ae49-4fa3-8abd-83baf0ffb780'::uuid, 'Bánh mì Việt Nam', 'thuc_an_nhanh'),
        ('cb77e0d4-fd4d-489c-aebe-81df4ec9b5d0'::uuid, 'Trứng ốp la', 'thuc_an_nhanh'),
        ('d0cb292c-b85e-4634-94a4-f56d95424f0d'::uuid, 'Xôi khúc', 'thuc_an_nhanh'),
        ('7f12fd80-4fce-4afc-b6b0-b3bb8afe4350'::uuid, 'Xôi mặn', 'thuc_an_nhanh'),

        -- 6. Ăn vặt (10)
        ('3cc718cf-f5b2-4c80-b80f-d8c3a3e89de2'::uuid, 'Bánh bột lọc', 'an_vat'),
        ('8c17e81b-b123-4061-bd4f-774bad1704e2'::uuid, 'Bánh đúc nóng', 'an_vat'),
        ('3d679788-f195-4bca-b6fe-22c90daa0c4d'::uuid, 'Bánh tráng trộn', 'an_vat'),
        ('45816da4-ed09-4e79-9c4a-bdfb6fac636c'::uuid, 'Bánh xèo', 'an_vat'),
        ('76d25eb2-47fc-4478-8ecb-23d579dfd88a'::uuid, 'Bò bía', 'an_vat'),
        ('7cb5b0bc-2ab1-4ea4-bfd1-a08c44270772'::uuid, 'Gỏi cuốn', 'an_vat'),
        ('3d9aab0b-660a-46e2-8aba-cb3793ea34e1'::uuid, 'Nem lụi Huế', 'an_vat'),
        ('225616d5-a750-4f04-80f8-b2a51e2f998a'::uuid, 'Phở cuốn thịt bò', 'an_vat'),
        ('063d079b-a02b-4303-aa4f-23dea3e72113'::uuid, 'Xôi gấc', 'an_vat'),
        ('277b9ac7-d857-4f3f-a407-6da5c2f2f006'::uuid, 'Xôi vò', 'an_vat'),

        -- 7. Món dinh dưỡng (9 — món canh thanh nhẹ, rau củ, cá hấp/xào ít dầu mỡ theo đặc tính ẩm thực)
        ('0cdeda45-0e6f-4321-befe-5c3d1f3e7286'::uuid, 'Cá hồi xào cải thìa', 'mon_dinh_duong'),
        ('66e41511-1974-4298-92e4-854161951280'::uuid, 'Canh bắp cải cuộn thịt', 'mon_dinh_duong'),
        ('e8953299-287c-43f6-a816-3b9a862e0572'::uuid, 'Canh cà chua trứng', 'mon_dinh_duong'),
        ('03fcb28b-28e2-4b6d-a6b3-53eb6eb17bed'::uuid, 'Canh khổ qua nhồi thịt', 'mon_dinh_duong'),
        ('855493a7-64f2-4c34-a73d-bc8b53101f54'::uuid, 'Canh mướp bò viên', 'mon_dinh_duong'),
        ('58bb1077-5118-40cc-8830-05155176c9ae'::uuid, 'Canh nấm đậu hũ trứng', 'mon_dinh_duong'),
        ('67ab2f1a-dc59-4c2c-b0b9-ec9e9305ea2d'::uuid, 'Canh nghêu rau răm', 'mon_dinh_duong'),
        ('774ab3a0-d6a8-4564-8660-9a7385262de4'::uuid, 'Rau muống xào tỏi', 'mon_dinh_duong'),
        ('171d3485-7fc7-480f-becb-1e2419929bd3'::uuid, 'Xúp bí đao', 'mon_dinh_duong'),

        -- 8. Món chính (32 — món mặn và canh gia đình truyền thống)
        ('7cc7b1fb-f4e6-45dd-9561-5c9fd04d67df'::uuid, 'Ba chỉ kho nấm đông cô', 'mon_chinh'),
        ('cca89bd0-939c-4226-a64b-9092d940e86e'::uuid, 'Bánh chưng', 'mon_chinh'),
        ('5c314c11-c31c-465e-8cf6-c12bca6d94ff'::uuid, 'Bò lúc lắc', 'mon_chinh'),
        ('7e48364b-c37a-4220-a53c-d1396206208d'::uuid, 'Bò nhúng giấm', 'mon_chinh'),
        ('7a64603e-3397-4817-abb1-e33621ea73a9'::uuid, 'Cá basa kho tộ', 'mon_chinh'),
        ('ad7db080-a8fc-4207-ab02-d36118c6c352'::uuid, 'Cá bống kho tiêu', 'mon_chinh'),
        ('2075b2c1-82ce-4bd1-bc4f-d2bf8ff66540'::uuid, 'Cá kho tộ', 'mon_chinh'),
        ('8c99d3ba-2a61-4fff-8752-d737ec1f509d'::uuid, 'Cá nục kho cà chua', 'mon_chinh'),
        ('a7233f84-075f-4df3-805c-5133a76c41cb'::uuid, 'Canh chua cá', 'mon_chinh'),
        ('7aaf7169-0d55-4efd-9ff2-06cb4065db53'::uuid, 'Cánh gà chiên nước mắm', 'mon_chinh'),
        ('b8308d5b-ec43-4be9-ab4b-564df8567dc9'::uuid, 'Canh măng nấu chân giò', 'mon_chinh'),
        ('c54d7b01-c6f0-435d-a5dd-02396eb38d93'::uuid, 'Canh sườn chua', 'mon_chinh'),
        ('544be343-39a9-4922-86b1-ef3a163c9299'::uuid, 'Chả cá Lã Vọng', 'mon_chinh'),
        ('359ecad7-3790-467e-8c3d-9dd19fce01d9'::uuid, 'Chả lá lốt', 'mon_chinh'),
        ('65e6b057-0258-4fd1-b242-bcf223b995ea'::uuid, 'Đùi gà nướng mật ong', 'mon_chinh'),
        ('36f5a2a7-eff6-4b3b-a397-af67367c8899'::uuid, 'Gà luộc', 'mon_chinh'),
        ('4ee5548e-751e-4330-b14a-5b7f11948bf0'::uuid, 'Gà xào lăn', 'mon_chinh'),
        ('b9b3baa8-c262-429d-b313-056e0095cceb'::uuid, 'Kho quẹt', 'mon_chinh'),
        ('65c1f620-1388-4d1d-976f-5086a3028a2c'::uuid, 'Mực nhồi thịt', 'mon_chinh'),
        ('90e4fff8-7a92-41dc-8b65-11630ee1dbc1'::uuid, 'Mực xào chua ngọt', 'mon_chinh'),
        ('78c79f6b-93c7-4056-b5bd-4f19ffcb7180'::uuid, 'Nấm kim châm sốt thịt băm', 'mon_chinh'),
        ('ac29d363-2555-4669-8998-1c0ce29eafc5'::uuid, 'Ốc nấu chuối đậu', 'mon_chinh'),
        ('a9614ebb-8478-48fe-9707-6261ffd74495'::uuid, 'Sườn xào chua ngọt', 'mon_chinh'),
        ('440fd12e-b65a-4024-af64-97ba6d5f2f55'::uuid, 'Thịt ba chỉ nướng', 'mon_chinh'),
        ('7529a6a1-a3f3-4474-98f2-01353db8e5e6'::uuid, 'Thịt ba chỉ xào mắm ruốc', 'mon_chinh'),
        ('22351130-c496-4de0-a485-aae52dec6dee'::uuid, 'Thịt bò xào dưa chua', 'mon_chinh'),
        ('2166d6db-1d6e-4694-ae38-efa4fd5b5049'::uuid, 'Thịt bò xào hoa thiên lý', 'mon_chinh'),
        ('6bf64ef7-ce8f-4a76-aef8-a94555ec78cb'::uuid, 'Trứng chiên lá mơ', 'mon_chinh'),
        ('3aa407c0-886f-45de-8ab8-1c3b4df565e9'::uuid, 'Trứng cuộn tôm', 'mon_chinh'),
        ('0d2233aa-cfb7-45d8-bb33-4f79756c4dee'::uuid, 'Trứng cút sốt cà chua', 'mon_chinh'),
        ('a73cfb7e-91f0-4a26-83cc-3327fd534c02'::uuid, 'Trứng sốt tôm cà chua', 'mon_chinh'),
        ('f41a1b90-769c-452e-8c16-fcb1116ecb39'::uuid, 'Vịt om sấu', 'mon_chinh')
)
update public.recipes r
set category = wc.category
from wiki_classification wc
where r.source_type = 'wiki'
  and (r.id = wc.id or lower(btrim(r.title)) = lower(btrim(wc.title)));

do $$
declare
    v_wiki_count integer;
    v_non_main integer;
begin
    select count(*)
    into v_wiki_count
    from public.recipes
    where source_type = 'wiki'
      and status = 'published';

    if v_wiki_count = 100 then
        select count(*)
        into v_non_main
        from public.recipes
        where source_type = 'wiki'
          and status = 'published'
          and category in ('trang_mieng','com','bun_pho_mi_chao','mon_chay','thuc_an_nhanh','an_vat','mon_dinh_duong');

        if v_non_main <> 68 then
            raise exception 'Phân loại 100 công thức Wiki chưa khớp kỳ vọng (68 thuộc 7 nhóm chuyên biệt, nhận %).', v_non_main;
        end if;
    end if;
end;
$$;

commit;
