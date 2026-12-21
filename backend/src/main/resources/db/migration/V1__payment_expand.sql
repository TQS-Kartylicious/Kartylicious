-- Expand-first payment schema. Safe to run against the existing Hibernate-managed schema.
-- Legacy simulated rows are preserved and explicitly marked; no Stripe identifiers are invented.

create table if not exists payment_customers (
  user_id uuid primary key,
  provider varchar(16) not null,
  provider_customer_id varchar(255) not null unique,
  created_at timestamp(6) with time zone not null,
  updated_at timestamp(6) with time zone not null
);

create table if not exists payment_instruments (
  id uuid primary key,
  user_id uuid not null,
  provider varchar(16) not null,
  provider_method_id varchar(255) not null,
  brand varchar(32) not null,
  last_four varchar(4) not null,
  expiration_month integer not null,
  expiration_year integer not null,
  status varchar(16) not null,
  created_at timestamp(6) with time zone not null,
  updated_at timestamp(6) with time zone not null
);

create unique index if not exists idx_payment_instruments_provider_method
  on payment_instruments (provider, provider_method_id);
create index if not exists idx_payment_instruments_user_status
  on payment_instruments (user_id, status);

create table if not exists payment_attempts (
  id uuid primary key,
  user_id uuid not null,
  idempotency_key varchar(128) not null,
  payload_hash varchar(64) not null,
  type varchar(32) not null,
  state varchar(32) not null,
  hub_id varchar(128),
  kart_id varchar(128),
  booking_id uuid,
  ride_id uuid,
  authorization_id uuid,
  recovery_info varchar(1024),
  lease_owner varchar(128),
  lease_until timestamp(6) with time zone,
  version bigint not null default 0,
  created_at timestamp(6) with time zone not null,
  updated_at timestamp(6) with time zone not null
);
create unique index if not exists uk_payment_attempts_user_key
  on payment_attempts (user_id, idempotency_key);

create table if not exists payment_operations (
  id uuid primary key,
  attempt_id uuid,
  booking_id uuid,
  ride_id uuid,
  type varchar(40) not null,
  generation integer not null,
  amount_minor bigint not null,
  currency varchar(3) not null,
  idempotency_key varchar(160) not null,
  provider varchar(16) not null,
  provider_object_id varchar(255),
  provider_status varchar(64),
  local_status varchar(24) not null,
  failure_category varchar(64),
  version bigint not null default 0,
  created_at timestamp(6) with time zone not null,
  updated_at timestamp(6) with time zone not null
);
create unique index if not exists uk_payment_operations_idempotency
  on payment_operations (idempotency_key);
create index if not exists idx_payment_operations_attempt
  on payment_operations (attempt_id);

create table if not exists payment_authorization_generations (
  id uuid primary key,
  attempt_id uuid not null,
  user_id uuid not null,
  booking_id uuid,
  ride_id uuid,
  generation integer not null,
  amount_minor bigint not null,
  currency varchar(3) not null,
  provider varchar(16) not null,
  provider_intent_id varchar(255),
  provider_status varchar(64),
  capture_before timestamp(6) with time zone,
  status varchar(24) not null,
  created_at timestamp(6) with time zone not null,
  updated_at timestamp(6) with time zone not null
);
create unique index if not exists uk_authorization_generation_booking
  on payment_authorization_generations (booking_id, generation);
create unique index if not exists uk_authorization_provider_intent
  on payment_authorization_generations (provider, provider_intent_id);
create index if not exists idx_authorization_attempt
  on payment_authorization_generations (attempt_id);
create index if not exists idx_authorization_capture_before
  on payment_authorization_generations (capture_before);

create table if not exists ride_settlements (
  ride_id uuid primary key,
  user_id uuid not null,
  authorization_id uuid,
  fare_minor bigint not null,
  deposit_captured_minor bigint not null default 0,
  additional_charge_minor bigint not null default 0,
  released_minor bigint not null default 0,
  paid_minor bigint not null default 0,
  currency varchar(3) not null,
  status varchar(24) not null,
  provider_status varchar(64),
  failure_category varchar(64),
  created_at timestamp(6) with time zone not null,
  updated_at timestamp(6) with time zone not null
);

create table if not exists stripe_webhook_events (
  event_id varchar(255) primary key,
  type varchar(128) not null,
  provider_object_id varchar(255),
  outcome varchar(32) not null,
  received_at timestamp(6) with time zone not null,
  processed_at timestamp(6) with time zone
);

-- Legacy tables stay in place. Mark existing synthetic rows so the Stripe adapter can refuse them.
alter table if exists payment_methods
  add column if not exists provider varchar(16) not null default 'SIMULATED';
alter table if exists payment_authorizations
  add column if not exists provider varchar(16) not null default 'SIMULATED';
