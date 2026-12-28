-- ============================================================
-- فریم (Frame) — پنل ادمین سایت frameapp.cv
-- این فایل را یک بار در Supabase اجرا کن:
--   SQL Editor > New query > کل متن را بچسبان > Run
--
-- چه کار می‌کند؟
--  ۱) حساب «mahdi» ادمین می‌شود (تنها ادمین اولیه).
--  ۲) نام کاربری admin و نام‌های رسمی مشابه رزرو می‌شوند و
--     هیچ‌کس نمی‌تواند با آن‌ها ثبت‌نام کند.
--  ۳) نقش‌ها (کاربر/ناظر/ادمین)، مسدودسازی و کاربر تستی اضافه می‌شود.
--  ۴) جدول‌های اعلان، بنر، نسخه‌ها، گزارش خطا، درخواست فیلم،
--     گزارش نظر و ثبت فعالیت ادمین ساخته می‌شوند.
--  ۵) همه عملیات پنل از توابع امن سمت سرور انجام می‌شود؛
--     کلید محرمانه‌ای در سایت نیست و کاربر عادی به پنل دسترسی ندارد.
-- داده‌ای پاک نمی‌شود (به‌جز: اگر کسی قبلاً نام کاربری admin را گرفته
-- باشد، نامش عوض و حسابش مسدود می‌شود تا admin رزرو بماند).
-- ============================================================

-- ---------- ستون‌های مدیریتی پروفایل ----------
alter table public.profiles
    add column if not exists role text not null default 'user'
        check (role in ('user', 'moderator', 'admin')),
    add column if not exists is_banned boolean not null default false,
    add column if not exists ban_reason text not null default '',
    add column if not exists is_test boolean not null default false,
    add column if not exists last_seen_at timestamptz;

-- ---------- نام‌های کاربری رزرو ----------
create table if not exists public.reserved_usernames (
    username text primary key
);
alter table public.reserved_usernames enable row level security;
revoke all on public.reserved_usernames from anon, authenticated;

insert into public.reserved_usernames (username) values
    ('admin'), ('administrator'), ('frame'), ('frameapp'), ('frame_app'),
    ('support'), ('moderator'), ('mod'), ('root'), ('system'),
    ('official'), ('staff'), ('owner'), ('supabase'), ('google'),
    ('apple'), ('netflix'), ('help'), ('info'), ('security')
on conflict (username) do nothing;

-- اگر کسی قبلاً admin را گرفته، نامش را عوض و مسدودش کن تا رزرو بماند
update public.profiles
   set username = 'user_' || substr(replace(id::text, '-', ''), 1, 10),
       is_banned = true,
       ban_reason = 'نام کاربری رزرو ادمین'
 where username = 'admin';

create or replace function public.is_reserved_username(p_username text)
returns boolean
language sql
stable
security definer
set search_path = public
as $$
    select exists (
        select 1 from public.reserved_usernames
         where username = lower(trim(coalesce(p_username, '')))
    );
$$;
revoke all on function public.is_reserved_username(text) from public;
grant execute on function public.is_reserved_username(text) to anon, authenticated;

-- ادمین اصلی: حساب محمد
update public.profiles
   set role = 'admin', is_banned = false, ban_reason = ''
 where username = 'mahdi';

-- ---------- بررسی نقش (سمت سرور) ----------
create or replace function public.is_admin()
returns boolean
language sql
stable
security definer
set search_path = public
as $$
    select exists (
        select 1 from public.profiles
         where id = auth.uid() and role = 'admin' and not is_banned
    );
$$;

create or replace function public.is_staff()
returns boolean
language sql
stable
security definer
set search_path = public
as $$
    select exists (
        select 1 from public.profiles
         where id = auth.uid() and role in ('admin', 'moderator') and not is_banned
    );
$$;

create or replace function public.is_banned_user()
returns boolean
language sql
stable
security definer
set search_path = public
as $$
    select exists (
        select 1 from public.profiles
         where id = auth.uid() and is_banned
    );
$$;

revoke all on function public.is_admin() from public;
revoke all on function public.is_staff() from public;
revoke all on function public.is_banned_user() from public;
grant execute on function public.is_admin() to authenticated;
grant execute on function public.is_staff() to authenticated;
grant execute on function public.is_banned_user() to authenticated;

-- نقش و وضعیت حساب خودم (برای باز شدن پنل)
create or replace function public.my_account_state()
returns jsonb
language sql
stable
security definer
set search_path = public
as $$
    select coalesce((
        select jsonb_build_object(
            'username', username, 'display_name', display_name,
            'role', role, 'is_banned', is_banned, 'ban_reason', ban_reason)
          from public.profiles where id = auth.uid()
    ), jsonb_build_object('role', 'guest', 'is_banned', false));
$$;
revoke all on function public.my_account_state() from public;
grant execute on function public.my_account_state() to authenticated;

-- ---------- محافظت از ستون‌های مدیریتی ----------
-- کاربر عادی نمی‌تواند نقش/مسدودی/نام کاربری خودش را عوض کند،
-- حتی اگر مستقیم به API درخواست بفرستد.
create or replace function public.guard_profile_admin_columns()
returns trigger
language plpgsql
security definer
set search_path = public
as $$
begin
    if auth.uid() is not null and not public.is_admin() then
        if new.role is distinct from old.role
           or new.is_banned is distinct from old.is_banned
           or new.ban_reason is distinct from old.ban_reason
           or new.is_test is distinct from old.is_test
           or new.username is distinct from old.username then
            raise exception 'forbidden';
        end if;
    end if;
    return new;
end;
$$;

drop trigger if exists profiles_guard_admin_columns on public.profiles;
create trigger profiles_guard_admin_columns
    before update on public.profiles
    for each row execute function public.guard_profile_admin_columns();

-- ---------- ثبت‌نام: نام رزرو و تکراری رد شود ----------
create or replace function public.username_available(p_username text)
returns boolean
language sql
stable
security definer
set search_path = public
as $$
    select not public.is_reserved_username(p_username)
       and not exists (
        select 1 from public.profiles where username = lower(trim(p_username))
    );
$$;
revoke all on function public.username_available(text) from public;
grant execute on function public.username_available(text) to anon, authenticated;

create or replace function public.handle_new_frame_user()
returns trigger
language plpgsql
security definer
set search_path = public
as $$
declare
    v_username text := lower(coalesce(new.raw_user_meta_data ->> 'username',
                                      split_part(new.email, '@', 1)));
begin
    if public.is_reserved_username(v_username) then
        raise exception 'reserved_username';
    end if;
    insert into public.profiles (id, username, display_name)
    values (new.id, v_username,
            coalesce(new.raw_user_meta_data ->> 'display_name', ''))
    on conflict (id) do nothing;
    return new;
end;
$$;

drop trigger if exists on_auth_user_created_frame on auth.users;
create trigger on_auth_user_created_frame
    after insert on auth.users
    for each row execute function public.handle_new_frame_user();

-- ---------- نظرات: مخفی‌سازی و مسدودی ----------
alter table public.comments
    add column if not exists hidden boolean not null default false,
    add column if not exists hidden_reason text not null default '';

drop policy if exists "comments are readable by everyone" on public.comments;
create policy "comments are readable by everyone"
    on public.comments for select
    using (not hidden or auth.uid() = user_id or public.is_staff());

drop policy if exists "users can insert their own comments" on public.comments;
create policy "users can insert their own comments"
    on public.comments for insert
    to authenticated
    with check (auth.uid() = user_id and not public.is_banned_user());

drop policy if exists "users can delete their own comments" on public.comments;
create policy "users can delete their own comments"
    on public.comments for delete
    to authenticated
    using (auth.uid() = user_id or public.is_staff());

drop policy if exists "staff can moderate comments" on public.comments;
create policy "staff can moderate comments"
    on public.comments for update
    to authenticated
    using (public.is_staff())
    with check (public.is_staff());

grant select, insert, update, delete on public.comments to authenticated;
grant select, insert on public.comments to anon;

-- ---------- جدول‌های پنل ----------
create table if not exists public.announcements (
    id         bigint generated always as identity primary key,
    title      text not null check (char_length(title) between 1 and 120),
    body       text not null default '' check (char_length(body) <= 1000),
    link       text not null default '' check (char_length(link) <= 500),
    active     boolean not null default true,
    starts_at  timestamptz,
    ends_at    timestamptz,
    created_by uuid references auth.users (id) on delete set null,
    created_at timestamptz not null default now(),
    updated_at timestamptz not null default now()
);

create table if not exists public.site_settings (
    key        text primary key,
    value      jsonb not null default '{}'::jsonb,
    updated_at timestamptz not null default now()
);

create table if not exists public.app_versions (
    platform     text primary key check (platform in ('phone', 'tv')),
    version      text not null default '',
    download_url text not null default '',
    changelog    text not null default '',
    active       boolean not null default false,
    updated_at   timestamptz not null default now()
);
insert into public.app_versions (platform) values ('phone'), ('tv')
on conflict (platform) do nothing;

create table if not exists public.bug_reports (
    id         bigint generated always as identity primary key,
    user_id    uuid references auth.users (id) on delete set null,
    username   text not null default '',
    title      text not null check (char_length(title) between 1 and 160),
    body       text not null default '' check (char_length(body) <= 3000),
    page       text not null default '' check (char_length(page) <= 300),
    status     text not null default 'new'
               check (status in ('new', 'in_progress', 'resolved', 'closed')),
    created_at timestamptz not null default now(),
    updated_at timestamptz not null default now()
);

create table if not exists public.title_requests (
    id         bigint generated always as identity primary key,
    user_id    uuid references auth.users (id) on delete set null,
    username   text not null default '',
    title      text not null check (char_length(title) between 1 and 200),
    year       text not null default '' check (char_length(year) <= 10),
    kind       text not null default 'movie' check (kind in ('movie', 'tv', 'anime')),
    note       text not null default '' check (char_length(note) <= 1000),
    status     text not null default 'pending'
               check (status in ('pending', 'approved', 'rejected', 'done')),
    created_at timestamptz not null default now(),
    updated_at timestamptz not null default now()
);

create table if not exists public.comment_reports (
    id         bigint generated always as identity primary key,
    comment_id bigint not null references public.comments (id) on delete cascade,
    user_id    uuid references auth.users (id) on delete set null,
    username   text not null default '',
    reason     text not null default '' check (char_length(reason) <= 500),
    status     text not null default 'new'
               check (status in ('new', 'resolved', 'dismissed')),
    created_at timestamptz not null default now(),
    unique (comment_id, user_id)
);

create table if not exists public.admin_logs (
    id         bigint generated always as identity primary key,
    actor_id   uuid references auth.users (id) on delete set null,
    actor_name text not null default '',
    action     text not null,
    target     text not null default '',
    detail     text not null default '',
    created_at timestamptz not null default now()
);

alter table public.announcements enable row level security;
alter table public.site_settings enable row level security;
alter table public.app_versions enable row level security;
alter table public.bug_reports enable row level security;
alter table public.title_requests enable row level security;
alter table public.comment_reports enable row level security;
alter table public.admin_logs enable row level security;
revoke all on public.announcements, public.site_settings, public.app_versions,
    public.bug_reports, public.title_requests, public.comment_reports,
    public.admin_logs from anon, authenticated;

create or replace function public.log_admin_action(
    p_action text, p_target text default '', p_detail text default '')
returns void
language plpgsql
security definer
set search_path = public
as $$
begin
    insert into public.admin_logs (actor_id, actor_name, action, target, detail)
    values (auth.uid(),
            coalesce((select username from public.profiles where id = auth.uid()), ''),
            left(p_action, 80), left(coalesce(p_target, ''), 200),
            left(coalesce(p_detail, ''), 500));
end;
$$;
revoke all on function public.log_admin_action(text, text, text) from public;

-- ---------- تنظیمات عمومی سایت (بنر + اعلان + نسخه‌ها) ----------
create or replace function public.public_site_config()
returns jsonb
language sql
stable
security definer
set search_path = public
as $$
    select jsonb_build_object(
        'banner', coalesce((select value from public.site_settings where key = 'banner'),
                           '{"enabled":false,"text":"","link":""}'::jsonb),
        'announcements', coalesce((
            select jsonb_agg(jsonb_build_object(
                       'id', id, 'title', title, 'body', body, 'link', link,
                       'updated_at', updated_at) order by created_at desc)
              from public.announcements
             where active
               and (starts_at is null or starts_at <= now())
               and (ends_at is null or ends_at >= now())
        ), '[]'::jsonb),
        'versions', coalesce((
            select jsonb_object_agg(platform, jsonb_build_object(
                       'version', version, 'download_url', download_url,
                       'changelog', changelog, 'active', active))
              from public.app_versions
        ), '{}'::jsonb)
    );
$$;
revoke all on function public.public_site_config() from public;
grant execute on function public.public_site_config() to anon, authenticated;

-- ============================================================
-- توابع پنل ادمین — همه سمت سرور و فقط برای نقش مجاز
-- ============================================================

create or replace function public.admin_overview()
returns jsonb
language plpgsql
stable
security definer
set search_path = public
as $$
declare v jsonb;
begin
    if not public.is_staff() then raise exception 'forbidden'; end if;
    select jsonb_build_object(
        'users_total', (select count(*) from public.profiles),
        'users_today', (select count(*) from public.profiles
                         where created_at >= date_trunc('day', now())),
        'users_week', (select count(*) from public.profiles
                        where created_at >= now() - interval '7 days'),
        'users_active_week', (select count(*) from auth.users
                               where last_sign_in_at >= now() - interval '7 days'),
        'users_banned', (select count(*) from public.profiles where is_banned),
        'users_test', (select count(*) from public.profiles where is_test),
        'moderators', (select count(*) from public.profiles where role = 'moderator'),
        'comments_total', (select count(*) from public.comments),
        'comments_hidden', (select count(*) from public.comments where hidden),
        'ratings_total', (select count(*) from public.ratings),
        'shared_lists', (select count(*) from public.shared_lists),
        'open_comment_reports', (select count(*) from public.comment_reports where status = 'new'),
        'open_bugs', (select count(*) from public.bug_reports where status in ('new', 'in_progress')),
        'pending_requests', (select count(*) from public.title_requests where status = 'pending'),
        'registrations_14d', coalesce((
            select jsonb_agg(jsonb_build_object('day', d.day, 'count', d.cnt) order by d.day)
              from (select gs::date as day,
                           (select count(*) from public.profiles p
                             where p.created_at::date = gs::date) as cnt
                      from generate_series(now()::date - 13, now()::date,
                                           interval '1 day') gs) d
        ), '[]'::jsonb),
        'latest_users', coalesce((
            select jsonb_agg(x order by x.created_at desc) from (
                select username, display_name, role, created_at
                  from public.profiles order by created_at desc limit 8) x
        ), '[]'::jsonb),
        'latest_comments', coalesce((
            select jsonb_agg(x order by x.created_at desc) from (
                select id, username, left(body, 120) as body, tmdb_id, media_type,
                       hidden, created_at
                  from public.comments order by created_at desc limit 8) x
        ), '[]'::jsonb)
    ) into v;
    return v;
end;
$$;

create or replace function public.admin_list_users(
    p_search text default '', p_filter text default 'all',
    p_limit int default 50, p_offset int default 0)
returns jsonb
language plpgsql
stable
security definer
set search_path = public
as $$
declare v jsonb; v_q text := '%' || lower(trim(coalesce(p_search, ''))) || '%';
begin
    if not public.is_admin() then raise exception 'forbidden'; end if;
    select jsonb_build_object(
        'total', (select count(*) from public.profiles p
                   join auth.users u on u.id = p.id
                  where (trim(coalesce(p_search, '')) = ''
                         or lower(p.username) like v_q
                         or lower(p.display_name) like v_q
                         or lower(coalesce(u.email, '')) like v_q)
                    and (p_filter = 'all'
                         or (p_filter = 'banned' and p.is_banned)
                         or (p_filter = 'test' and p.is_test)
                         or (p_filter = 'staff' and p.role in ('admin', 'moderator'))
                         or (p_filter = 'today' and p.created_at >= date_trunc('day', now())))),
        'items', coalesce((
            select jsonb_agg(x order by x.created_at desc) from (
                select p.id, p.username, p.display_name, u.email, p.role,
                       p.is_banned, p.ban_reason, p.is_test, p.created_at,
                       u.last_sign_in_at,
                       jsonb_array_length(coalesce(p.favorites, '[]'::jsonb)) as favorites_count,
                       (select count(*) from public.comments c where c.user_id = p.id) as comments_count
                  from public.profiles p
                  join auth.users u on u.id = p.id
                 where (trim(coalesce(p_search, '')) = ''
                        or lower(p.username) like v_q
                        or lower(p.display_name) like v_q
                        or lower(coalesce(u.email, '')) like v_q)
                   and (p_filter = 'all'
                        or (p_filter = 'banned' and p.is_banned)
                        or (p_filter = 'test' and p.is_test)
                        or (p_filter = 'staff' and p.role in ('admin', 'moderator'))
                        or (p_filter = 'today' and p.created_at >= date_trunc('day', now())))
                 order by p.created_at desc
                 limit least(greatest(p_limit, 1), 200)
                offset greatest(p_offset, 0)) x
        ), '[]'::jsonb)
    ) into v;
    return v;
end;
$$;

create or replace function public.admin_set_user(
    p_user_id uuid, p_role text default null, p_is_banned boolean default null,
    p_ban_reason text default null, p_is_test boolean default null)
returns jsonb
language plpgsql
security definer
set search_path = public
as $$
declare v_old public.profiles%rowtype;
begin
    if not public.is_admin() then raise exception 'forbidden'; end if;
    select * into v_old from public.profiles where id = p_user_id;
    if not found then raise exception 'not_found'; end if;
    if p_user_id = auth.uid()
       and ((p_role is not null and p_role <> 'admin')
            or coalesce(p_is_banned, false)) then
        raise exception 'cannot_demote_self';
    end if;
    if v_old.role = 'admin' and p_role is not null and p_role <> 'admin'
       and (select count(*) from public.profiles where role = 'admin') <= 1 then
        raise exception 'last_admin';
    end if;
    update public.profiles set
        role = coalesce(p_role, role),
        is_banned = coalesce(p_is_banned, is_banned),
        ban_reason = case when coalesce(p_is_banned, is_banned)
                          then left(coalesce(p_ban_reason, ban_reason), 300) else '' end,
        is_test = coalesce(p_is_test, is_test)
     where id = p_user_id;
    perform public.log_admin_action('set_user', v_old.username,
        format('role=%s banned=%s test=%s', coalesce(p_role, v_old.role),
               coalesce(p_is_banned, v_old.is_banned),
               coalesce(p_is_test, v_old.is_test)));
    return jsonb_build_object('ok', true);
end;
$$;

create or replace function public.admin_delete_test_users()
returns jsonb
language plpgsql
security definer
set search_path = public
as $$
declare v_count int;
begin
    if not public.is_admin() then raise exception 'forbidden'; end if;
    delete from auth.users u
     using public.profiles p
     where p.id = u.id and p.is_test and p.role <> 'admin' and p.id <> auth.uid();
    get diagnostics v_count = row_count;
    perform public.log_admin_action('delete_test_users', '', v_count::text);
    return jsonb_build_object('ok', true, 'deleted', v_count);
end;
$$;

create or replace function public.admin_list_comments(
    p_search text default '', p_filter text default 'all', p_limit int default 60)
returns jsonb
language plpgsql
stable
security definer
set search_path = public
as $$
begin
    if not public.is_staff() then raise exception 'forbidden'; end if;
    return coalesce((
        select jsonb_agg(x order by x.created_at desc) from (
            select id, tmdb_id, media_type, user_id, username, body, spoiler,
                   hidden, hidden_reason, created_at,
                   (select count(*) from public.comment_reports r
                     where r.comment_id = c.id and r.status = 'new') as open_reports
              from public.comments c
             where (trim(coalesce(p_search, '')) = ''
                    or lower(c.username) like '%' || lower(trim(p_search)) || '%'
                    or lower(c.body) like '%' || lower(trim(p_search)) || '%')
               and (p_filter = 'all'
                    or (p_filter = 'hidden' and c.hidden)
                    or (p_filter = 'visible' and not c.hidden)
                    or (p_filter = 'reported' and exists (
                        select 1 from public.comment_reports r
                         where r.comment_id = c.id and r.status = 'new')))
             order by c.created_at desc
             limit least(greatest(p_limit, 1), 200)) x
    ), '[]'::jsonb);
end;
$$;

create or replace function public.admin_set_comment(
    p_id bigint, p_action text, p_reason text default '')
returns jsonb
language plpgsql
security definer
set search_path = public
as $$
declare v_name text;
begin
    if not public.is_staff() then raise exception 'forbidden'; end if;
    select username into v_name from public.comments where id = p_id;
    if v_name is null then raise exception 'not_found'; end if;
    if p_action = 'hide' then
        update public.comments set hidden = true,
            hidden_reason = left(coalesce(p_reason, ''), 300) where id = p_id;
    elsif p_action = 'show' then
        update public.comments set hidden = false, hidden_reason = '' where id = p_id;
    elsif p_action = 'delete' then
        delete from public.comments where id = p_id;
    else
        raise exception 'bad_action';
    end if;
    update public.comment_reports set status = 'resolved'
     where comment_id = p_id and status = 'new' and p_action in ('hide', 'delete');
    perform public.log_admin_action('comment_' || p_action, v_name, p_reason);
    return jsonb_build_object('ok', true);
end;
$$;

create or replace function public.admin_ratings_overview()
returns jsonb
language plpgsql
stable
security definer
set search_path = public
as $$
begin
    if not public.is_admin() then raise exception 'forbidden'; end if;
    return jsonb_build_object(
        'total', (select count(*) from public.ratings),
        'titles', coalesce((
            select jsonb_agg(x order by x.votes desc) from (
                select title_key, count(*) as votes, max(created_at) as last_at
                  from public.ratings group by title_key
                 order by votes desc limit 40) x), '[]'::jsonb),
        'devices', coalesce((
            select jsonb_agg(x order by x.votes desc) from (
                select device_id, count(*) as votes, max(created_at) as last_at
                  from public.ratings group by device_id
                 having count(*) >= 5
                 order by votes desc limit 40) x), '[]'::jsonb)
    );
end;
$$;

create or replace function public.admin_delete_ratings(
    p_title_key text default null, p_device_id text default null)
returns jsonb
language plpgsql
security definer
set search_path = public
as $$
declare v_count int;
begin
    if not public.is_admin() then raise exception 'forbidden'; end if;
    if p_title_key is null and p_device_id is null then
        raise exception 'bad_request';
    end if;
    delete from public.ratings
     where (p_title_key is null or title_key = p_title_key)
       and (p_device_id is null or device_id = p_device_id);
    get diagnostics v_count = row_count;
    perform public.log_admin_action('delete_ratings',
        coalesce(p_title_key, p_device_id, ''), v_count::text);
    return jsonb_build_object('ok', true, 'deleted', v_count);
end;
$$;

create or replace function public.admin_list_shared_lists()
returns jsonb
language plpgsql
stable
security definer
set search_path = public
as $$
begin
    if not public.is_admin() then raise exception 'forbidden'; end if;
    return coalesce((
        select jsonb_agg(x order by x.updated_at desc) from (
            select id, kind, owner_name,
                   jsonb_array_length(items) as items_count,
                   created_at, updated_at
              from public.shared_lists
             order by updated_at desc limit 100) x
    ), '[]'::jsonb);
end;
$$;

create or replace function public.admin_delete_shared_list(p_id text)
returns jsonb
language plpgsql
security definer
set search_path = public
as $$
declare v_count int;
begin
    if not public.is_admin() then raise exception 'forbidden'; end if;
    delete from public.shared_lists where id = p_id;
    get diagnostics v_count = row_count;
    perform public.log_admin_action('delete_shared_list', p_id, '');
    return jsonb_build_object('ok', true, 'deleted', v_count);
end;
$$;

create or replace function public.admin_list_announcements()
returns jsonb
language plpgsql
stable
security definer
set search_path = public
as $$
begin
    if not public.is_admin() then raise exception 'forbidden'; end if;
    return jsonb_build_object(
        'banner', coalesce((select value from public.site_settings where key = 'banner'),
                           '{"enabled":false,"text":"","link":""}'::jsonb),
        'announcements', coalesce((
            select jsonb_agg(x order by x.created_at desc) from (
                select id, title, body, link, active, starts_at, ends_at,
                       created_at, updated_at
                  from public.announcements order by created_at desc limit 50) x
        ), '[]'::jsonb),
        'versions', coalesce((
            select jsonb_agg(x order by x.platform) from (
                select platform, version, download_url, changelog, active, updated_at
                  from public.app_versions order by platform) x
        ), '[]'::jsonb)
    );
end;
$$;

create or replace function public.admin_save_announcement(
    p_id bigint default null, p_title text default '', p_body text default '',
    p_link text default '', p_active boolean default true)
returns jsonb
language plpgsql
security definer
set search_path = public
as $$
declare v_id bigint;
begin
    if not public.is_admin() then raise exception 'forbidden'; end if;
    if char_length(trim(coalesce(p_title, ''))) = 0 then
        raise exception 'bad_title';
    end if;
    if p_id is null then
        insert into public.announcements (title, body, link, active, created_by)
        values (left(trim(p_title), 120), left(coalesce(p_body, ''), 1000),
                left(coalesce(p_link, ''), 500), coalesce(p_active, true), auth.uid())
        returning id into v_id;
    else
        update public.announcements set
            title = left(trim(p_title), 120), body = left(coalesce(p_body, ''), 1000),
            link = left(coalesce(p_link, ''), 500),
            active = coalesce(p_active, active), updated_at = now()
         where id = p_id returning id into v_id;
        if v_id is null then raise exception 'not_found'; end if;
    end if;
    perform public.log_admin_action('save_announcement', v_id::text, p_title);
    return jsonb_build_object('ok', true, 'id', v_id);
end;
$$;

create or replace function public.admin_delete_announcement(p_id bigint)
returns jsonb
language plpgsql
security definer
set search_path = public
as $$
begin
    if not public.is_admin() then raise exception 'forbidden'; end if;
    delete from public.announcements where id = p_id;
    perform public.log_admin_action('delete_announcement', p_id::text, '');
    return jsonb_build_object('ok', true);
end;
$$;

create or replace function public.admin_set_banner(
    p_enabled boolean, p_text text default '', p_link text default '')
returns jsonb
language plpgsql
security definer
set search_path = public
as $$
begin
    if not public.is_admin() then raise exception 'forbidden'; end if;
    insert into public.site_settings (key, value, updated_at)
    values ('banner', jsonb_build_object(
        'enabled', coalesce(p_enabled, false) and char_length(trim(coalesce(p_text, ''))) > 0,
        'text', left(trim(coalesce(p_text, '')), 300),
        'link', left(trim(coalesce(p_link, '')), 500)), now())
    on conflict (key) do update
        set value = excluded.value, updated_at = now();
    perform public.log_admin_action('set_banner', '', p_text);
    return jsonb_build_object('ok', true);
end;
$$;

create or replace function public.admin_save_version(
    p_platform text, p_version text default '', p_download_url text default '',
    p_changelog text default '', p_active boolean default false)
returns jsonb
language plpgsql
security definer
set search_path = public
as $$
begin
    if not public.is_admin() then raise exception 'forbidden'; end if;
    if p_platform not in ('phone', 'tv') then raise exception 'bad_platform'; end if;
    insert into public.app_versions (platform, version, download_url, changelog, active, updated_at)
    values (p_platform, left(trim(coalesce(p_version, '')), 30),
            left(trim(coalesce(p_download_url, '')), 500),
            left(coalesce(p_changelog, ''), 2000),
            coalesce(p_active, false), now())
    on conflict (platform) do update set
        version = excluded.version, download_url = excluded.download_url,
        changelog = excluded.changelog, active = excluded.active, updated_at = now();
    perform public.log_admin_action('save_version', p_platform, p_version);
    return jsonb_build_object('ok', true);
end;
$$;

-- ---------- ارسال کاربر: گزارش خطا / درخواست / گزارش نظر ----------
create or replace function public.submit_bug_report(
    p_title text, p_body text default '', p_page text default '')
returns jsonb
language plpgsql
security definer
set search_path = public
as $$
declare v_id bigint; v_name text;
begin
    if auth.uid() is null then raise exception 'login_required'; end if;
    if public.is_banned_user() then raise exception 'banned'; end if;
    if char_length(trim(coalesce(p_title, ''))) < 3 then raise exception 'bad_title'; end if;
    if (select count(*) from public.bug_reports
         where user_id = auth.uid() and created_at > now() - interval '1 hour') >= 10 then
        raise exception 'rate_limited';
    end if;
    select username into v_name from public.profiles where id = auth.uid();
    insert into public.bug_reports (user_id, username, title, body, page)
    values (auth.uid(), coalesce(v_name, ''), left(trim(p_title), 160),
            left(coalesce(p_body, ''), 3000), left(coalesce(p_page, ''), 300))
    returning id into v_id;
    return jsonb_build_object('ok', true, 'id', v_id);
end;
$$;

create or replace function public.submit_title_request(
    p_title text, p_year text default '', p_kind text default 'movie',
    p_note text default '')
returns jsonb
language plpgsql
security definer
set search_path = public
as $$
declare v_id bigint; v_name text;
begin
    if auth.uid() is null then raise exception 'login_required'; end if;
    if public.is_banned_user() then raise exception 'banned'; end if;
    if char_length(trim(coalesce(p_title, ''))) < 2 then raise exception 'bad_title'; end if;
    if p_kind not in ('movie', 'tv', 'anime') then p_kind := 'movie'; end if;
    if (select count(*) from public.title_requests
         where user_id = auth.uid() and created_at > now() - interval '1 hour') >= 10 then
        raise exception 'rate_limited';
    end if;
    select username into v_name from public.profiles where id = auth.uid();
    insert into public.title_requests (user_id, username, title, year, kind, note)
    values (auth.uid(), coalesce(v_name, ''), left(trim(p_title), 200),
            left(coalesce(p_year, ''), 10), p_kind, left(coalesce(p_note, ''), 1000))
    returning id into v_id;
    return jsonb_build_object('ok', true, 'id', v_id);
end;
$$;

create or replace function public.report_comment(
    p_comment_id bigint, p_reason text default '')
returns jsonb
language plpgsql
security definer
set search_path = public
as $$
declare v_name text;
begin
    if auth.uid() is null then raise exception 'login_required'; end if;
    if public.is_banned_user() then raise exception 'banned'; end if;
    select username into v_name from public.profiles where id = auth.uid();
    insert into public.comment_reports (comment_id, user_id, username, reason)
    values (p_comment_id, auth.uid(), coalesce(v_name, ''),
            left(coalesce(p_reason, ''), 500))
    on conflict (comment_id, user_id) do update
        set reason = excluded.reason, status = 'new', created_at = now();
    return jsonb_build_object('ok', true);
end;
$$;

create or replace function public.my_submissions()
returns jsonb
language plpgsql
stable
security definer
set search_path = public
as $$
begin
    if auth.uid() is null then raise exception 'login_required'; end if;
    return jsonb_build_object(
        'bugs', coalesce((
            select jsonb_agg(x order by x.created_at desc) from (
                select id, title, status, created_at from public.bug_reports
                 where user_id = auth.uid() order by created_at desc limit 20) x
        ), '[]'::jsonb),
        'requests', coalesce((
            select jsonb_agg(x order by x.created_at desc) from (
                select id, title, year, kind, status, created_at
                  from public.title_requests
                 where user_id = auth.uid() order by created_at desc limit 20) x
        ), '[]'::jsonb)
    );
end;
$$;

-- ---------- مدیریت گزارش‌ها و درخواست‌ها ----------
create or replace function public.admin_list_inbox(p_kind text default 'bugs')
returns jsonb
language plpgsql
stable
security definer
set search_path = public
as $$
begin
    if p_kind = 'reports' then
        if not public.is_staff() then raise exception 'forbidden'; end if;
        return coalesce((
            select jsonb_agg(x order by x.created_at desc) from (
                select r.id, r.comment_id, r.username, r.reason, r.status, r.created_at,
                       c.username as comment_username, left(c.body, 300) as comment_body,
                       c.tmdb_id, c.media_type, c.hidden as comment_hidden
                  from public.comment_reports r
                  join public.comments c on c.id = r.comment_id
                 order by (r.status = 'new') desc, r.created_at desc limit 100) x
        ), '[]'::jsonb);
    end if;
    if not public.is_admin() then raise exception 'forbidden'; end if;
    if p_kind = 'requests' then
        return coalesce((
            select jsonb_agg(x order by x.created_at desc) from (
                select id, username, title, year, kind, note, status, created_at
                  from public.title_requests
                 order by (status = 'pending') desc, created_at desc limit 100) x
        ), '[]'::jsonb);
    end if;
    return coalesce((
        select jsonb_agg(x order by x.created_at desc) from (
            select id, username, title, body, page, status, created_at
              from public.bug_reports
             order by (status in ('new', 'in_progress')) desc, created_at desc limit 100) x
    ), '[]'::jsonb);
end;
$$;

create or replace function public.admin_set_inbox_status(
    p_kind text, p_id bigint, p_status text)
returns jsonb
language plpgsql
security definer
set search_path = public
as $$
begin
    if p_kind = 'reports' then
        if not public.is_staff() then raise exception 'forbidden'; end if;
        if p_status not in ('new', 'resolved', 'dismissed') then
            raise exception 'bad_status';
        end if;
        update public.comment_reports set status = p_status where id = p_id;
    elsif p_kind = 'requests' then
        if not public.is_admin() then raise exception 'forbidden'; end if;
        if p_status not in ('pending', 'approved', 'rejected', 'done') then
            raise exception 'bad_status';
        end if;
        update public.title_requests set status = p_status, updated_at = now()
         where id = p_id;
    elsif p_kind = 'bugs' then
        if not public.is_admin() then raise exception 'forbidden'; end if;
        if p_status not in ('new', 'in_progress', 'resolved', 'closed') then
            raise exception 'bad_status';
        end if;
        update public.bug_reports set status = p_status, updated_at = now()
         where id = p_id;
    else
        raise exception 'bad_kind';
    end if;
    perform public.log_admin_action('inbox_' || p_kind, p_id::text, p_status);
    return jsonb_build_object('ok', true);
end;
$$;

create or replace function public.admin_list_logs(p_limit int default 80)
returns jsonb
language plpgsql
stable
security definer
set search_path = public
as $$
begin
    if not public.is_admin() then raise exception 'forbidden'; end if;
    return coalesce((
        select jsonb_agg(x order by x.created_at desc) from (
            select id, actor_name, action, target, detail, created_at
              from public.admin_logs order by created_at desc
             limit least(greatest(p_limit, 1), 300)) x
    ), '[]'::jsonb);
end;
$$;

-- ---------- مجوز اجرای توابع ----------
revoke all on function public.admin_overview() from public;
revoke all on function public.admin_list_users(text, text, int, int) from public;
revoke all on function public.admin_set_user(uuid, text, boolean, text, boolean) from public;
revoke all on function public.admin_delete_test_users() from public;
revoke all on function public.admin_list_comments(text, text, int) from public;
revoke all on function public.admin_set_comment(bigint, text, text) from public;
revoke all on function public.admin_ratings_overview() from public;
revoke all on function public.admin_delete_ratings(text, text) from public;
revoke all on function public.admin_list_shared_lists() from public;
revoke all on function public.admin_delete_shared_list(text) from public;
revoke all on function public.admin_list_announcements() from public;
revoke all on function public.admin_save_announcement(bigint, text, text, text, boolean) from public;
revoke all on function public.admin_delete_announcement(bigint) from public;
revoke all on function public.admin_set_banner(boolean, text, text) from public;
revoke all on function public.admin_save_version(text, text, text, text, boolean) from public;
revoke all on function public.submit_bug_report(text, text, text) from public;
revoke all on function public.submit_title_request(text, text, text, text) from public;
revoke all on function public.report_comment(bigint, text) from public;
revoke all on function public.my_submissions() from public;
revoke all on function public.admin_list_inbox(text) from public;
revoke all on function public.admin_set_inbox_status(text, bigint, text) from public;
revoke all on function public.admin_list_logs(int) from public;

grant execute on function public.admin_overview() to authenticated;
grant execute on function public.admin_list_users(text, text, int, int) to authenticated;
grant execute on function public.admin_set_user(uuid, text, boolean, text, boolean) to authenticated;
grant execute on function public.admin_delete_test_users() to authenticated;
grant execute on function public.admin_list_comments(text, text, int) to authenticated;
grant execute on function public.admin_set_comment(bigint, text, text) to authenticated;
grant execute on function public.admin_ratings_overview() to authenticated;
grant execute on function public.admin_delete_ratings(text, text) to authenticated;
grant execute on function public.admin_list_shared_lists() to authenticated;
grant execute on function public.admin_delete_shared_list(text) to authenticated;
grant execute on function public.admin_list_announcements() to authenticated;
grant execute on function public.admin_save_announcement(bigint, text, text, text, boolean) to authenticated;
grant execute on function public.admin_delete_announcement(bigint) to authenticated;
grant execute on function public.admin_set_banner(boolean, text, text) to authenticated;
grant execute on function public.admin_save_version(text, text, text, text, boolean) to authenticated;
grant execute on function public.submit_bug_report(text, text, text) to authenticated;
grant execute on function public.submit_title_request(text, text, text, text) to authenticated;
grant execute on function public.report_comment(bigint, text) to authenticated;
grant execute on function public.my_submissions() to authenticated;
grant execute on function public.admin_list_inbox(text) to authenticated;
grant execute on function public.admin_set_inbox_status(text, bigint, text) to authenticated;
grant execute on function public.admin_list_logs(int) to authenticated;

-- کنترل نهایی: اگر حساب mahdi هنوز ساخته نشده باشد این عدد صفر است؛
-- بعد از ثبت‌نام او، همین فایل را دوباره اجرا کن تا ادمین شود.
select username, role from public.profiles where username = 'mahdi';
