-- LDP Store — Supabase PostgreSQL Schema & Row Level Security (RLS)
-- Chạy toàn bộ file này trong Supabase Dashboard -> SQL Editor.

-- 1. Bảng danh sách Admin được phép thêm/sửa/xóa ứng dụng trong kho
create table if not exists public.admin_users (
    user_id uuid primary key references auth.users (id) on delete cascade,
    email text unique,
    created_at timestamptz not null default now()
);

alter table public.admin_users enable row level security;

-- Chỉ Admin tự xem được bản ghi của mình
drop policy if exists "admin_users_read_self" on public.admin_users;
create policy "admin_users_read_self"
    on public.admin_users
    for select
    to authenticated
    using (auth.uid() = user_id);

-- Hàm tiện ích kiểm tra user hiện tại có phải Admin
create or replace function public.is_ldp_admin()
returns boolean
language sql
stable
security definer
set search_path = public
as $$
    select exists (
        select 1 from public.admin_users where user_id = auth.uid()
    );
$$;

-- 2. Bảng catalog ứng dụng (apps.json v2 lưu trên cloud)
create table if not exists public.apps (
    id text primary key check (id ~ '^[a-zA-Z0-9_-]{1,80}$'),
    name text not null,
    developer text not null default '',
    package_name text not null default '',
    type text not null check (type in ('android_apk', 'web_app', 'windows_exe')),
    category text not null default 'Khác',
    short_description text not null default '',
    description text not null default '',
    featured boolean not null default false,
    banner_url text not null default '' check (banner_url = '' or banner_url like 'https://%'),
    icon_url text not null default '' check (icon_url = '' or icon_url like 'https://%'),
    screenshot_urls jsonb not null default '[]'::jsonb,
    share_url text not null default '' check (share_url = '' or share_url like 'https://%'),
    support_contact text not null default '',
    tags jsonb not null default '[]'::jsonb,
    channels jsonb not null default '{}'::jsonb,
    releases jsonb not null default '[]'::jsonb,
    download_count bigint not null default 0 check (download_count >= 0),
    updated_at timestamptz not null default now()
);

alter table public.apps enable row level security;

drop policy if exists "apps_public_read" on public.apps;
create policy "apps_public_read"
    on public.apps
    for select
    to anon, authenticated
    using (true);

drop policy if exists "apps_admin_insert" on public.apps;
create policy "apps_admin_insert"
    on public.apps
    for insert
    to authenticated
    with check (public.is_ldp_admin());

drop policy if exists "apps_admin_update" on public.apps;
create policy "apps_admin_update"
    on public.apps
    for update
    to authenticated
    using (public.is_ldp_admin())
    with check (public.is_ldp_admin());

drop policy if exists "apps_admin_delete" on public.apps;
create policy "apps_admin_delete"
    on public.apps
    for delete
    to authenticated
    using (public.is_ldp_admin());

-- 3. Bảng đánh giá & bình luận người dùng
create table if not exists public.app_reviews (
    id uuid primary key default gen_random_uuid(),
    app_id text not null references public.apps (id) on delete cascade,
    author_name text not null default 'Người dùng',
    rating int not null check (rating between 1 and 5),
    comment text not null default '' check (char_length(comment) <= 1000),
    created_at timestamptz not null default now()
);

create index if not exists idx_app_reviews_app_id on public.app_reviews (app_id, created_at desc);

alter table public.app_reviews enable row level security;

drop policy if exists "reviews_public_read" on public.app_reviews;
create policy "reviews_public_read"
    on public.app_reviews
    for select
    to anon, authenticated
    using (true);

drop policy if exists "reviews_public_insert" on public.app_reviews;
create policy "reviews_public_insert"
    on public.app_reviews
    for insert
    to anon, authenticated
    with check (
        rating between 1 and 5
        and char_length(author_name) between 1 and 60
        and char_length(comment) <= 1000
    );

drop policy if exists "reviews_admin_delete" on public.app_reviews;
create policy "reviews_admin_delete"
    on public.app_reviews
    for delete
    to authenticated
    using (public.is_ldp_admin());

-- 4. Bảng báo lỗi ứng dụng
create table if not exists public.bug_reports (
    id uuid primary key default gen_random_uuid(),
    app_id text not null,
    app_version text not null default '',
    device_model text not null default '',
    android_version text not null default '',
    description text not null check (char_length(description) between 5 and 2000),
    created_at timestamptz not null default now()
);

alter table public.bug_reports enable row level security;

drop policy if exists "bug_reports_public_insert" on public.bug_reports;
create policy "bug_reports_public_insert"
    on public.bug_reports
    for insert
    to anon, authenticated
    with check (
        char_length(app_id) between 1 and 80
        and char_length(description) between 5 and 2000
    );

drop policy if exists "bug_reports_admin_read" on public.bug_reports;
create policy "bug_reports_admin_read"
    on public.bug_reports
    for select
    to authenticated
    using (public.is_ldp_admin());

drop policy if exists "bug_reports_admin_delete" on public.bug_reports;
create policy "bug_reports_admin_delete"
    on public.bug_reports
    for delete
    to authenticated
    using (public.is_ldp_admin());

-- 5. RPC tăng lượt tải an toàn (chỉ tăng +1 mỗi lần gọi)
create or replace function public.increment_download(target_app_id text)
returns bigint
language plpgsql
security definer
set search_path = public
as $$
declare
    new_count bigint;
begin
    update public.apps
       set download_count = download_count + 1
     where id = target_app_id
     returning download_count into new_count;

    return coalesce(new_count, 0);
end;
$$;

grant execute on function public.increment_download(text) to anon, authenticated;

-- Sau khi tạo user Admin trong Authentication -> Users, thêm user vào admin_users:
-- insert into public.admin_users (user_id, email) values ('<UUID-CUA-ADMIN>', 'admin@example.com');
