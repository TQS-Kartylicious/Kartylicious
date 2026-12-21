-- Backfill provider markers on legacy rows when the legacy Hibernate-managed tables exist.
-- A fresh database does not have these tables yet, so guard each update.
do $$
begin
  if to_regclass('public.payment_methods') is not null then
    update payment_methods set provider = 'SIMULATED' where provider is null;
  end if;
  if to_regclass('public.payment_authorizations') is not null then
    update payment_authorizations set provider = 'SIMULATED' where provider is null;
  end if;
end $$;
