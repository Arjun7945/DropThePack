-- =====================================================================
-- Drop the Pack: baseline schema (PostgreSQL 16 + PostGIS 3)
-- Conventions: UUID keys, money in paise (BIGINT), TIMESTAMPTZ in UTC,
-- coordinates as geography(Point,4326), routes as geography(LineString,4326)
-- =====================================================================
CREATE EXTENSION IF NOT EXISTS postgis;
CREATE EXTENSION IF NOT EXISTS pgcrypto;

-- ============================ identity ===============================
CREATE TABLE app_user (
  id                    UUID PRIMARY KEY DEFAULT gen_random_uuid(),
  phone_enc             BYTEA        NOT NULL,
  phone_hash            CHAR(64)     NOT NULL UNIQUE,
  full_name             VARCHAR(120) NOT NULL DEFAULT '',
  email                 VARCHAR(160),
  photo_media_id        UUID,
  status                VARCHAR(20)  NOT NULL DEFAULT 'ACTIVE' CHECK (status IN ('ACTIVE','SUSPENDED','DELETED')),
  kyc_status            VARCHAR(20)  NOT NULL DEFAULT 'NONE' CHECK (kyc_status IN ('NONE','PENDING','VERIFIED','REJECTED')),
  emergency_contact_enc BYTEA,
  phone_verified_at     TIMESTAMPTZ,
  created_at            TIMESTAMPTZ  NOT NULL DEFAULT now(),
  updated_at            TIMESTAMPTZ  NOT NULL DEFAULT now(),
  version               BIGINT       NOT NULL DEFAULT 0
);

CREATE TABLE user_role (
  user_id    UUID        NOT NULL REFERENCES app_user(id) ON DELETE CASCADE,
  role       VARCHAR(20) NOT NULL CHECK (role IN ('SENDER','PARTNER','ADMIN','SUPPORT')),
  granted_at TIMESTAMPTZ NOT NULL DEFAULT now(),
  PRIMARY KEY (user_id, role)
);

CREATE TABLE otp_challenge (
  id          UUID PRIMARY KEY DEFAULT gen_random_uuid(),
  phone_hash  CHAR(64)    NOT NULL,
  purpose     VARCHAR(20) NOT NULL CHECK (purpose IN ('LOGIN','PHONE_CHANGE')),
  code_hash   CHAR(64)    NOT NULL,
  attempts    SMALLINT    NOT NULL DEFAULT 0 CHECK (attempts <= 5),
  expires_at  TIMESTAMPTZ NOT NULL,
  consumed_at TIMESTAMPTZ,
  created_at  TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE INDEX ix_otp_phone_recent ON otp_challenge (phone_hash, created_at DESC);

CREATE TABLE refresh_token (
  id         UUID PRIMARY KEY DEFAULT gen_random_uuid(),
  user_id    UUID        NOT NULL REFERENCES app_user(id) ON DELETE CASCADE,
  token_hash CHAR(64)    NOT NULL UNIQUE,
  expires_at TIMESTAMPTZ NOT NULL,
  revoked_at TIMESTAMPTZ,
  created_at TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE INDEX ix_refresh_user ON refresh_token (user_id);

CREATE TABLE kyc_verification (
  id             UUID PRIMARY KEY DEFAULT gen_random_uuid(),
  user_id        UUID        NOT NULL REFERENCES app_user(id),
  provider       VARCHAR(20) NOT NULL CHECK (provider IN ('DIGILOCKER','MANUAL')),
  doc_type       VARCHAR(20) NOT NULL CHECK (doc_type IN ('AADHAAR','DRIVING_LICENCE','PAN','VOTER_ID','PASSPORT')),
  doc_ref_masked VARCHAR(20),
  provider_ref   VARCHAR(80),
  verified_name  VARCHAR(120),
  verified_dob   DATE,
  doc_media_id   UUID,
  status         VARCHAR(20) NOT NULL CHECK (status IN ('INITIATED','PENDING_REVIEW','VERIFIED','REJECTED','EXPIRED')),
  consent_at     TIMESTAMPTZ NOT NULL,
  reviewed_by    UUID REFERENCES app_user(id),
  reviewed_at    TIMESTAMPTZ,
  reject_reason  VARCHAR(200),
  created_at     TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE INDEX ix_kyc_user ON kyc_verification (user_id, created_at DESC);
CREATE INDEX ix_kyc_pending ON kyc_verification (status) WHERE status = 'PENDING_REVIEW';
CREATE UNIQUE INDEX ux_kyc_provider_ref ON kyc_verification (provider_ref) WHERE provider_ref IS NOT NULL;

CREATE TABLE business_profile (
  user_id             UUID PRIMARY KEY REFERENCES app_user(id) ON DELETE CASCADE,
  business_name       VARCHAR(160) NOT NULL,
  gstin               VARCHAR(15) UNIQUE,
  verification_status VARCHAR(20) NOT NULL DEFAULT 'PENDING' CHECK (verification_status IN ('PENDING','VERIFIED','REJECTED')),
  created_at          TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE TABLE address (
  id                UUID PRIMARY KEY DEFAULT gen_random_uuid(),
  user_id           UUID         NOT NULL REFERENCES app_user(id) ON DELETE CASCADE,
  label             VARCHAR(40)  NOT NULL,
  kind              VARCHAR(10)  NOT NULL CHECK (kind IN ('PICKUP','RECEIVER')),
  line_enc          BYTEA        NOT NULL,
  place_label       VARCHAR(120),
  point             geography(Point,4326) NOT NULL,
  contact_name      VARCHAR(120),
  contact_phone_enc BYTEA,
  created_at        TIMESTAMPTZ  NOT NULL DEFAULT now()
);
CREATE INDEX ix_address_user ON address (user_id);

-- ============================== media ================================
CREATE TABLE media_asset (
  id             UUID PRIMARY KEY DEFAULT gen_random_uuid(),
  owner_id       UUID         NOT NULL REFERENCES app_user(id),
  purpose        VARCHAR(30)  NOT NULL CHECK (purpose IN ('PROFILE','PACKAGE','PICKUP','HANDOVER','DELIVERY','INCIDENT','KYC')),
  storage_key    VARCHAR(300) NOT NULL UNIQUE,
  content_type   VARCHAR(50)  NOT NULL CHECK (content_type IN ('image/jpeg','image/png','image/webp')),
  size_bytes     INT          NOT NULL CHECK (size_bytes BETWEEN 1 AND 10485760),
  captured_at    TIMESTAMPTZ,
  captured_point geography(Point,4326),
  status         VARCHAR(12)  NOT NULL DEFAULT 'PENDING' CHECK (status IN ('PENDING','UPLOADED','DELETED')),
  created_at     TIMESTAMPTZ  NOT NULL DEFAULT now()
);
CREATE INDEX ix_media_owner ON media_asset (owner_id, created_at DESC);
ALTER TABLE app_user ADD CONSTRAINT fk_user_photo FOREIGN KEY (photo_media_id) REFERENCES media_asset(id);
ALTER TABLE kyc_verification ADD CONSTRAINT fk_kyc_media FOREIGN KEY (doc_media_id) REFERENCES media_asset(id);

-- ============================= partner ===============================
CREATE TABLE partner_profile (
  user_id            UUID PRIMARY KEY REFERENCES app_user(id),
  approval_status    VARCHAR(20) NOT NULL DEFAULT 'PENDING' CHECK (approval_status IN ('PENDING','APPROVED','SUSPENDED','REJECTED')),
  default_mode       VARCHAR(20) NOT NULL CHECK (default_mode IN ('WALK','BICYCLE','MOTORBIKE','CAR','BUS','TRAIN','OTHER')),
  max_weight_g       INT NOT NULL CHECK (max_weight_g > 0),
  max_length_mm      INT NOT NULL CHECK (max_length_mm > 0),
  max_width_mm       INT NOT NULL CHECK (max_width_mm > 0),
  max_height_mm      INT NOT NULL CHECK (max_height_mm > 0),
  max_parcels        SMALLINT NOT NULL DEFAULT 1 CHECK (max_parcels BETWEEN 1 AND 20),
  handling_limits    VARCHAR(300),
  rating_avg         NUMERIC(3,2) NOT NULL DEFAULT 0 CHECK (rating_avg BETWEEN 0 AND 5),
  rating_count       INT NOT NULL DEFAULT 0,
  reliability_points INT NOT NULL DEFAULT 100,
  completed_legs     INT NOT NULL DEFAULT 0,
  cancellation_count INT NOT NULL DEFAULT 0,
  approved_at        TIMESTAMPTZ,
  created_at         TIMESTAMPTZ NOT NULL DEFAULT now(),
  updated_at         TIMESTAMPTZ NOT NULL DEFAULT now(),
  version            BIGINT NOT NULL DEFAULT 0
);

CREATE TABLE vehicle (
  id         UUID PRIMARY KEY DEFAULT gen_random_uuid(),
  partner_id UUID        NOT NULL REFERENCES partner_profile(user_id),
  type       VARCHAR(20) NOT NULL CHECK (type IN ('WALK','BICYCLE','MOTORBIKE','SCOOTER','CAR','VAN','BUS','TRAIN')),
  name       VARCHAR(80),
  reg_number VARCHAR(15),
  color      VARCHAR(30),
  verified   BOOLEAN     NOT NULL DEFAULT false,
  active     BOOLEAN     NOT NULL DEFAULT true,
  created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
  CHECK (type IN ('WALK','BUS','TRAIN','BICYCLE') OR reg_number IS NOT NULL)
);
CREATE UNIQUE INDEX ux_vehicle_reg ON vehicle (reg_number) WHERE reg_number IS NOT NULL AND active;
CREATE INDEX ix_vehicle_partner ON vehicle (partner_id);

CREATE TABLE partner_journey (
  id           UUID PRIMARY KEY DEFAULT gen_random_uuid(),
  partner_id   UUID        NOT NULL REFERENCES partner_profile(user_id),
  vehicle_id   UUID        REFERENCES vehicle(id),
  travel_mode  VARCHAR(20) NOT NULL,
  origin       geography(Point,4326)      NOT NULL,
  destination  geography(Point,4326)      NOT NULL,
  route        geography(LineString,4326) NOT NULL,
  origin_label VARCHAR(120),
  dest_label   VARCHAR(120),
  departure_at TIMESTAMPTZ NOT NULL,
  arrival_at   TIMESTAMPTZ NOT NULL,
  status       VARCHAR(20) NOT NULL DEFAULT 'PLANNED' CHECK (status IN ('PLANNED','IN_PROGRESS','COMPLETED','CANCELLED')),
  created_at   TIMESTAMPTZ NOT NULL DEFAULT now(),
  CHECK (arrival_at > departure_at)
);
CREATE INDEX gx_journey_route ON partner_journey USING GIST (route);
CREATE INDEX ix_journey_time ON partner_journey (status, departure_at);
CREATE INDEX ix_journey_partner ON partner_journey (partner_id, departure_at DESC);

CREATE TABLE partner_last_location (
  partner_id  UUID PRIMARY KEY REFERENCES partner_profile(user_id),
  point       geography(Point,4326) NOT NULL,
  heading_deg SMALLINT,
  speed_mps   REAL,
  available   BOOLEAN NOT NULL DEFAULT false,
  updated_at  TIMESTAMPTZ NOT NULL
);
CREATE INDEX gx_last_location ON partner_last_location USING GIST (point);

CREATE TABLE partner_payout_account (
  partner_id          UUID PRIMARY KEY REFERENCES partner_profile(user_id),
  method              VARCHAR(10) NOT NULL CHECK (method IN ('UPI','BANK')),
  account_enc         BYTEA       NOT NULL,
  ifsc                VARCHAR(11),
  provider_account_id VARCHAR(60),
  masked_display      VARCHAR(40) NOT NULL,
  verified            BOOLEAN NOT NULL DEFAULT false,
  created_at          TIMESTAMPTZ NOT NULL DEFAULT now()
);

-- ============================ delivery ===============================
CREATE TABLE shipment (
  id                       UUID PRIMARY KEY DEFAULT gen_random_uuid(),
  public_code              VARCHAR(12) NOT NULL UNIQUE,
  sender_id                UUID        NOT NULL REFERENCES app_user(id),
  type                     VARCHAR(10) NOT NULL DEFAULT 'FORWARD' CHECK (type IN ('FORWARD','RETURN')),
  parent_shipment_id       UUID        REFERENCES shipment(id),
  status                   VARCHAR(20) NOT NULL DEFAULT 'DRAFT' CHECK (status IN (
                             'DRAFT','MATCHING','AWAITING_PAYMENT','ACTIVE','IN_TRANSIT','OUT_FOR_DELIVERY',
                             'DELIVERED','DELIVERY_FAILED','RETURN_REQUESTED','RETURNED','CANCELLED','EXPIRED')),
  speed_tier               VARCHAR(10) NOT NULL CHECK (speed_tier IN ('QUICK','MEDIUM','NORMAL')),
  pickup_point             geography(Point,4326) NOT NULL,
  pickup_address_enc       BYTEA       NOT NULL,
  pickup_label             VARCHAR(120),
  pickup_contact_name      VARCHAR(120) NOT NULL,
  pickup_contact_phone_enc BYTEA       NOT NULL,
  drop_point               geography(Point,4326) NOT NULL,
  drop_address_enc         BYTEA       NOT NULL,
  drop_label               VARCHAR(120),
  receiver_name_enc        BYTEA       NOT NULL,
  receiver_phone_enc       BYTEA       NOT NULL,
  route                    geography(LineString,4326),
  route_distance_m         INT,
  route_duration_s         INT,
  preferred_pickup_at      TIMESTAMPTZ NOT NULL,
  deliver_by               TIMESTAMPTZ NOT NULL,
  match_deadline           TIMESTAMPTZ,
  payment_due_by           TIMESTAMPTZ,
  delivery_charge_paise    BIGINT,
  platform_fee_paise       BIGINT,
  total_price_paise        BIGINT,
  price_breakdown          JSONB,
  prepaid                  BOOLEAN     NOT NULL DEFAULT false,
  initial_custodian_id     UUID        REFERENCES app_user(id),
  needs_replacement        BOOLEAN     NOT NULL DEFAULT false,
  tracking_token_hash      CHAR(64)    UNIQUE,
  published_at             TIMESTAMPTZ,
  activated_at             TIMESTAMPTZ,
  delivered_at             TIMESTAMPTZ,
  created_at               TIMESTAMPTZ NOT NULL DEFAULT now(),
  updated_at               TIMESTAMPTZ NOT NULL DEFAULT now(),
  version                  BIGINT      NOT NULL DEFAULT 0,
  CHECK (deliver_by > preferred_pickup_at),
  CHECK ((type = 'RETURN') = (parent_shipment_id IS NOT NULL)),
  CHECK (status = 'DRAFT' OR route IS NOT NULL)
);
CREATE INDEX ix_shipment_sender ON shipment (sender_id, created_at DESC);
CREATE INDEX ix_shipment_status ON shipment (status) WHERE status IN ('MATCHING','AWAITING_PAYMENT','ACTIVE','IN_TRANSIT','OUT_FOR_DELIVERY');
CREATE INDEX gx_shipment_route ON shipment USING GIST (route);
CREATE INDEX gx_shipment_pickup ON shipment USING GIST (pickup_point);
CREATE INDEX ix_shipment_parent ON shipment (parent_shipment_id) WHERE parent_shipment_id IS NOT NULL;

CREATE TABLE package_item (
  id                   UUID PRIMARY KEY DEFAULT gen_random_uuid(),
  shipment_id          UUID         NOT NULL REFERENCES shipment(id) ON DELETE CASCADE,
  category             VARCHAR(30)  NOT NULL CHECK (category IN ('DOCUMENTS_NON_ID','CLOTHING','ELECTRONICS','FOOD_PACKED','BOOKS','MEDICINE_OTC','HOUSEHOLD','OTHER')),
  content_brief        VARCHAR(500) NOT NULL CHECK (length(content_brief) >= 10),
  weight_g             INT          NOT NULL CHECK (weight_g BETWEEN 1 AND 30000),
  length_mm            INT          NOT NULL CHECK (length_mm > 0),
  width_mm             INT          NOT NULL CHECK (width_mm > 0),
  height_mm            INT          NOT NULL CHECK (height_mm > 0),
  quantity             SMALLINT     NOT NULL DEFAULT 1 CHECK (quantity BETWEEN 1 AND 20),
  declared_value_paise BIGINT       CHECK (declared_value_paise >= 0),
  fragile              BOOLEAN      NOT NULL DEFAULT false,
  handling_notes       VARCHAR(300)
);
CREATE INDEX ix_package_shipment ON package_item (shipment_id);

CREATE TABLE shipment_photo (
  shipment_id UUID     NOT NULL REFERENCES shipment(id) ON DELETE CASCADE,
  media_id    UUID     NOT NULL REFERENCES media_asset(id),
  sort_order  SMALLINT NOT NULL DEFAULT 0,
  PRIMARY KEY (shipment_id, media_id)
);

CREATE TABLE declaration_acceptance (
  id           UUID PRIMARY KEY DEFAULT gen_random_uuid(),
  shipment_id  UUID        NOT NULL REFERENCES shipment(id) ON DELETE CASCADE,
  declaration  VARCHAR(30) NOT NULL CHECK (declaration IN ('NO_ILLEGAL_ITEMS','NO_ID_OR_CRITICAL_DOCS')),
  text_version VARCHAR(10) NOT NULL,
  accepted_by  UUID        NOT NULL REFERENCES app_user(id),
  accepted_at  TIMESTAMPTZ NOT NULL DEFAULT now(),
  ip_address   VARCHAR(45),
  UNIQUE (shipment_id, declaration)
);

CREATE TABLE segment (
  id                  UUID PRIMARY KEY DEFAULT gen_random_uuid(),
  shipment_id         UUID        NOT NULL REFERENCES shipment(id),
  seq                 SMALLINT    NOT NULL CHECK (seq >= 1),
  status              VARCHAR(20) NOT NULL CHECK (status IN (
                        'OPEN','RESERVED','CONFIRMED','IN_CUSTODY','HANDOFF_PENDING',
                        'COMPLETED','RELEASED','REPLACED','VOID')),
  partner_id          UUID        REFERENCES partner_profile(user_id),
  journey_id          UUID        REFERENCES partner_journey(id),
  vehicle_id          UUID        REFERENCES vehicle(id),
  start_point         geography(Point,4326) NOT NULL,
  end_point           geography(Point,4326) NOT NULL,
  start_label         VARCHAR(120),
  end_label           VARCHAR(120),
  start_fraction      NUMERIC(6,5) NOT NULL CHECK (start_fraction BETWEEN 0 AND 1),
  end_fraction        NUMERIC(6,5) NOT NULL CHECK (end_fraction BETWEEN 0 AND 1),
  fixed_end           BOOLEAN     NOT NULL DEFAULT false,
  is_final            BOOLEAN     NOT NULL DEFAULT false,
  is_replacement      BOOLEAN     NOT NULL DEFAULT false,
  replaces_segment_id UUID        REFERENCES segment(id),
  distance_m          INT,
  est_duration_s      INT,
  planned_start_at    TIMESTAMPTZ,
  planned_end_at      TIMESTAMPTZ,
  actual_start_at     TIMESTAMPTZ,
  actual_end_at       TIMESTAMPTZ,
  earning_paise       BIGINT      NOT NULL DEFAULT 0 CHECK (earning_paise >= 0),
  bonus_paise         BIGINT      NOT NULL DEFAULT 0 CHECK (bonus_paise >= 0),
  boost_level         SMALLINT    NOT NULL DEFAULT 0,
  late_reported       BOOLEAN     NOT NULL DEFAULT false,
  reserved_at         TIMESTAMPTZ,
  created_at          TIMESTAMPTZ NOT NULL DEFAULT now(),
  updated_at          TIMESTAMPTZ NOT NULL DEFAULT now(),
  version             BIGINT      NOT NULL DEFAULT 0,
  CHECK (end_fraction > start_fraction),
  CHECK (status IN ('OPEN','VOID') OR partner_id IS NOT NULL),
  CHECK (planned_end_at IS NULL OR planned_start_at IS NULL OR planned_end_at > planned_start_at)
);
-- one live leg per position in the chain: the hard guard against double booking
CREATE UNIQUE INDEX ux_segment_live_seq ON segment (shipment_id, seq) WHERE status NOT IN ('RELEASED','REPLACED','VOID');
-- a DP holds at most one live leg of the same shipment
CREATE UNIQUE INDEX ux_segment_dp_once ON segment (shipment_id, partner_id)
  WHERE partner_id IS NOT NULL AND status NOT IN ('RELEASED','REPLACED','VOID');
CREATE INDEX gx_segment_open_start ON segment USING GIST (start_point) WHERE status = 'OPEN';
CREATE INDEX ix_segment_partner ON segment (partner_id, status, planned_start_at);
CREATE INDEX ix_segment_active ON segment (status, planned_end_at) WHERE status IN ('CONFIRMED','IN_CUSTODY','HANDOFF_PENDING');
CREATE INDEX ix_segment_shipment ON segment (shipment_id, seq);

CREATE TABLE handover (
  id                 UUID PRIMARY KEY DEFAULT gen_random_uuid(),
  shipment_id        UUID        NOT NULL REFERENCES shipment(id),
  type               VARCHAR(10) NOT NULL CHECK (type IN ('PICKUP','RELAY','FINAL')),
  boundary_seq       SMALLINT    NOT NULL,
  from_segment_id    UUID        REFERENCES segment(id),
  to_segment_id      UUID        REFERENCES segment(id),
  giver_user_id      UUID        REFERENCES app_user(id),
  point              geography(Point,4326) NOT NULL,
  scheduled_at       TIMESTAMPTZ,
  status             VARCHAR(25) NOT NULL DEFAULT 'SCHEDULED' CHECK (status IN (
                       'SCHEDULED','CODE_ISSUED','LOCKED','CODE_VERIFIED','CONDITION_RECORDED',
                       'PHOTO_CAPTURED','OTP_SENT','COMPLETED','COMPLETED_WITH_ISSUE','FAILED','SUPERSEDED')),
  code_enc           BYTEA,
  code_hash          CHAR(64),
  code_issued_at     TIMESTAMPTZ,
  code_expires_at    TIMESTAMPTZ,
  code_attempts      SMALLINT    NOT NULL DEFAULT 0 CHECK (code_attempts <= 5),
  otp_sends          SMALLINT    NOT NULL DEFAULT 0 CHECK (otp_sends <= 4),
  delivery_attempts  SMALLINT    NOT NULL DEFAULT 0,
  condition          VARCHAR(20) CHECK (condition IN ('GOOD','DAMAGED','WET','TORN','BROKEN','OPENED_TAMPERED','OTHER')),
  condition_notes    VARCHAR(500),
  giver_confirmed_at TIMESTAMPTZ,
  taker_confirmed_at TIMESTAMPTZ,
  verified_at        TIMESTAMPTZ,
  completed_at       TIMESTAMPTZ,
  created_at         TIMESTAMPTZ NOT NULL DEFAULT now(),
  version            BIGINT      NOT NULL DEFAULT 0,
  CHECK (status NOT IN ('COMPLETED','COMPLETED_WITH_ISSUE') OR type = 'FINAL' OR condition IS NOT NULL)
);
CREATE UNIQUE INDEX ux_handover_live_boundary ON handover (shipment_id, boundary_seq) WHERE status <> 'SUPERSEDED';
CREATE INDEX ix_handover_due ON handover (status, scheduled_at);
CREATE INDEX ix_handover_from ON handover (from_segment_id);
CREATE INDEX ix_handover_to ON handover (to_segment_id);

CREATE TABLE handover_photo (
  handover_id UUID        NOT NULL REFERENCES handover(id),
  media_id    UUID        NOT NULL REFERENCES media_asset(id),
  kind        VARCHAR(20) NOT NULL CHECK (kind IN ('CONDITION','ISSUE_DETAIL','CLOSING')),
  taken_by    UUID        NOT NULL REFERENCES app_user(id),
  created_at  TIMESTAMPTZ NOT NULL DEFAULT now(),
  PRIMARY KEY (handover_id, media_id)
);

CREATE TABLE shipment_event (
  id          BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
  shipment_id UUID        NOT NULL REFERENCES shipment(id),
  type        VARCHAR(40) NOT NULL,
  actor_id    UUID,
  message     VARCHAR(300) NOT NULL,
  payload     JSONB       NOT NULL DEFAULT '{}',
  created_at  TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE INDEX ix_shipment_event ON shipment_event (shipment_id, id);

CREATE TABLE cancellation (
  id                 UUID PRIMARY KEY DEFAULT gen_random_uuid(),
  shipment_id        UUID        NOT NULL REFERENCES shipment(id),
  segment_id         UUID        REFERENCES segment(id),
  requested_by       UUID        REFERENCES app_user(id),
  actor_role         VARCHAR(10) NOT NULL CHECK (actor_role IN ('SENDER','PARTNER','SYSTEM','SUPPORT')),
  kind               VARCHAR(25) NOT NULL CHECK (kind IN ('SENDER_CANCEL','SENDER_CHANGE_DP','DP_STANDARD','DP_LATE','DP_EMERGENCY','SYSTEM_EXPIRY','RETURN_RELEASE')),
  reason_code        VARCHAR(30) NOT NULL,
  reason_text        VARCHAR(500),
  minutes_before_due INT,
  custody_held       BOOLEAN     NOT NULL DEFAULT false,
  location           geography(Point,4326),
  status             VARCHAR(20) NOT NULL CHECK (status IN ('APPROVED','PENDING_REVIEW','REJECTED')),
  penalty_points     INT         NOT NULL DEFAULT 0,
  fee_paise          BIGINT      NOT NULL DEFAULT 0,
  reviewed_by        UUID        REFERENCES app_user(id),
  reviewed_at        TIMESTAMPTZ,
  created_at         TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE INDEX ix_cancel_shipment ON cancellation (shipment_id);
CREATE INDEX ix_cancel_review ON cancellation (status) WHERE status = 'PENDING_REVIEW';

-- ============================= tracking ==============================
CREATE TABLE location_ping (
  id          BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
  partner_id  UUID        NOT NULL,
  point       geography(Point,4326) NOT NULL,
  accuracy_m  REAL,
  speed_mps   REAL,
  heading_deg SMALLINT,
  recorded_at TIMESTAMPTZ NOT NULL,
  received_at TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE INDEX ix_ping_partner ON location_ping (partner_id, recorded_at DESC);
CREATE INDEX ix_ping_recorded ON location_ping (recorded_at);

-- ============================= payment ===============================
CREATE TABLE payment (
  id                  UUID PRIMARY KEY DEFAULT gen_random_uuid(),
  shipment_id         UUID        NOT NULL REFERENCES shipment(id),
  payer_id            UUID        NOT NULL REFERENCES app_user(id),
  kind                VARCHAR(20) NOT NULL CHECK (kind IN ('DELIVERY','RETURN_FEE')),
  amount_paise        BIGINT      NOT NULL CHECK (amount_paise > 0),
  refunded_paise      BIGINT      NOT NULL DEFAULT 0,
  currency            CHAR(3)     NOT NULL DEFAULT 'INR',
  provider            VARCHAR(20) NOT NULL,
  provider_order_id   VARCHAR(60) NOT NULL UNIQUE,
  provider_payment_id VARCHAR(60) UNIQUE,
  status              VARCHAR(20) NOT NULL CHECK (status IN ('CREATED','CAPTURED','FAILED','REFUNDED','PARTIALLY_REFUNDED')),
  failure_reason      VARCHAR(200),
  created_at          TIMESTAMPTZ NOT NULL DEFAULT now(),
  updated_at          TIMESTAMPTZ NOT NULL DEFAULT now(),
  version             BIGINT      NOT NULL DEFAULT 0
);
CREATE UNIQUE INDEX ux_payment_one_captured ON payment (shipment_id, kind) WHERE status IN ('CAPTURED','REFUNDED','PARTIALLY_REFUNDED');
CREATE INDEX ix_payment_shipment ON payment (shipment_id);

CREATE TABLE ledger_entry (
  id           BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
  txn_id       UUID        NOT NULL,
  account_type VARCHAR(20) NOT NULL CHECK (account_type IN ('SENDER_PAYMENT','PARTNER_WALLET','PLATFORM_REVENUE','ESCROW','PAYOUT_CLEARING')),
  account_id   UUID,
  shipment_id  UUID REFERENCES shipment(id),
  segment_id   UUID REFERENCES segment(id),
  amount_paise BIGINT      NOT NULL,
  entry_type   VARCHAR(30) NOT NULL,
  memo         VARCHAR(200),
  created_at   TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE INDEX ix_ledger_account ON ledger_entry (account_type, account_id, created_at);
CREATE INDEX ix_ledger_txn ON ledger_entry (txn_id);
-- an earning or bonus is credited once per segment
CREATE UNIQUE INDEX ux_ledger_segment_credit ON ledger_entry (segment_id, entry_type)
  WHERE account_type = 'PARTNER_WALLET' AND entry_type IN ('LEG_EARNING','LEG_BONUS');

CREATE TABLE payout (
  id           UUID PRIMARY KEY DEFAULT gen_random_uuid(),
  partner_id   UUID        NOT NULL REFERENCES partner_profile(user_id),
  amount_paise BIGINT      NOT NULL CHECK (amount_paise > 0),
  status       VARCHAR(20) NOT NULL CHECK (status IN ('REQUESTED','PROCESSING','PAID','FAILED')),
  provider_ref VARCHAR(60) UNIQUE,
  requested_at TIMESTAMPTZ NOT NULL DEFAULT now(),
  paid_at      TIMESTAMPTZ
);
CREATE INDEX ix_payout_partner ON payout (partner_id, requested_at DESC);

-- ============================== rating ===============================
CREATE TABLE rating (
  id            UUID PRIMARY KEY DEFAULT gen_random_uuid(),
  shipment_id   UUID        NOT NULL REFERENCES shipment(id),
  rater_id      UUID,
  ratee_id      UUID        NOT NULL REFERENCES app_user(id),
  context       VARCHAR(20) NOT NULL CHECK (context IN ('SENDER_TO_DP','DP_TO_DP','RECEIVER_TO_DP')),
  stars         SMALLINT    NOT NULL CHECK (stars BETWEEN 1 AND 5),
  punctuality   SMALLINT    CHECK (punctuality BETWEEN 1 AND 5),
  communication SMALLINT    CHECK (communication BETWEEN 1 AND 5),
  care          SMALLINT    CHECK (care BETWEEN 1 AND 5),
  comment       VARCHAR(500),
  created_at    TIMESTAMPTZ NOT NULL DEFAULT now(),
  CHECK (rater_id IS NULL OR rater_id <> ratee_id)
);
CREATE UNIQUE INDEX ux_rating_once ON rating (shipment_id, context, COALESCE(rater_id, '00000000-0000-0000-0000-000000000000'::uuid), ratee_id);
CREATE INDEX ix_rating_ratee ON rating (ratee_id, created_at DESC);

CREATE TABLE reliability_event (
  id         BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
  partner_id UUID        NOT NULL REFERENCES partner_profile(user_id),
  delta      INT         NOT NULL,
  reason     VARCHAR(30) NOT NULL CHECK (reason IN ('LEG_COMPLETED','LATE','CANCEL_AVOIDABLE','CANCEL_LATE','CANCEL_EMERGENCY','INCIDENT_FAULT','ADMIN_ADJUST')),
  ref_id     UUID,
  created_at TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE INDEX ix_reliability_partner ON reliability_event (partner_id, created_at DESC);

-- ========================== notification =============================
CREATE TABLE user_device (
  id           UUID PRIMARY KEY DEFAULT gen_random_uuid(),
  user_id      UUID        NOT NULL REFERENCES app_user(id) ON DELETE CASCADE,
  fcm_token    TEXT        NOT NULL UNIQUE,
  platform     VARCHAR(10) NOT NULL CHECK (platform IN ('ANDROID','IOS','WEB')),
  app_version  VARCHAR(20),
  last_seen_at TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE INDEX ix_device_user ON user_device (user_id);

CREATE TABLE notification (
  id          UUID PRIMARY KEY DEFAULT gen_random_uuid(),
  user_id     UUID        NOT NULL REFERENCES app_user(id),
  template    VARCHAR(50) NOT NULL,
  title       VARCHAR(120) NOT NULL,
  body        VARCHAR(400) NOT NULL,
  shipment_id UUID,
  data        JSONB       NOT NULL DEFAULT '{}',
  push_status VARCHAR(10) NOT NULL CHECK (push_status IN ('QUEUED','SENT','FAILED','NO_DEVICE')),
  read_at     TIMESTAMPTZ,
  created_at  TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE INDEX ix_notification_user ON notification (user_id, created_at DESC);

-- ============================= support ===============================
CREATE TABLE incident (
  id          UUID PRIMARY KEY DEFAULT gen_random_uuid(),
  shipment_id UUID        NOT NULL REFERENCES shipment(id),
  handover_id UUID        REFERENCES handover(id),
  reported_by UUID        REFERENCES app_user(id),
  reporter_role VARCHAR(10) NOT NULL CHECK (reporter_role IN ('SENDER','PARTNER','RECEIVER','SYSTEM')),
  type        VARCHAR(30) NOT NULL CHECK (type IN ('DAMAGE','TAMPERING','MISSING_ITEM','RECEIVER_UNAVAILABLE','SUSPECTED_PROHIBITED','SAFETY','LATE','REPLACEMENT_STALLED','OTHER')),
  description VARCHAR(1000),
  status      VARCHAR(20) NOT NULL DEFAULT 'OPEN' CHECK (status IN ('OPEN','INVESTIGATING','RESOLVED','REJECTED')),
  resolution  VARCHAR(1000),
  assigned_to UUID        REFERENCES app_user(id),
  created_at  TIMESTAMPTZ NOT NULL DEFAULT now(),
  resolved_at TIMESTAMPTZ
);
CREATE INDEX ix_incident_open ON incident (status, created_at) WHERE status IN ('OPEN','INVESTIGATING');
CREATE INDEX ix_incident_shipment ON incident (shipment_id);

CREATE TABLE incident_photo (
  incident_id UUID NOT NULL REFERENCES incident(id) ON DELETE CASCADE,
  media_id    UUID NOT NULL REFERENCES media_asset(id),
  PRIMARY KEY (incident_id, media_id)
);

CREATE TABLE admin_audit_log (
  id          BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
  admin_id    UUID        NOT NULL REFERENCES app_user(id),
  action      VARCHAR(60) NOT NULL,
  target_type VARCHAR(30) NOT NULL,
  target_id   UUID,
  detail      VARCHAR(1000),
  created_at  TIMESTAMPTZ NOT NULL DEFAULT now()
);

-- ============================ platform ===============================
CREATE TABLE idempotency_record (
  user_id       UUID        NOT NULL,
  idem_key      VARCHAR(80) NOT NULL,
  operation     VARCHAR(40) NOT NULL,
  response_body TEXT,                    -- NULL while the first request is still running
  created_at    TIMESTAMPTZ NOT NULL DEFAULT now(),
  PRIMARY KEY (user_id, idem_key, operation)
);

-- ShedLock: one scheduled-job runner when the app runs on several instances
CREATE TABLE shedlock (
  name       VARCHAR(64)  NOT NULL PRIMARY KEY,
  lock_until TIMESTAMP    NOT NULL,
  locked_at  TIMESTAMP    NOT NULL,
  locked_by  VARCHAR(255) NOT NULL
);
