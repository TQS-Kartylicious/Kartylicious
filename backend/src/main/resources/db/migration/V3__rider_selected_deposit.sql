-- Existing attempts retain the former €20 deposit; fresh schemas receive this column from JPA.
do $$
begin
  if to_regclass('public.payment_attempts') is not null then
    alter table payment_attempts
      add column if not exists deposit_amount_minor bigint not null default 2000;
  end if;
end $$;
