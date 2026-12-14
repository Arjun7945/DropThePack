-- Duty: being available lasts until the partner switches it off (or is idle for hours), not until their last
-- location is ten minutes old. A partner can also work around a chosen place instead of their live location.
ALTER TABLE partner_last_location
  ALTER COLUMN point DROP NOT NULL,
  ALTER COLUMN updated_at DROP NOT NULL,
  ADD COLUMN duty_point   geography(Point,4326),
  ADD COLUMN duty_label   VARCHAR(120),
  ADD COLUMN duty_seen_at TIMESTAMPTZ;
UPDATE partner_last_location SET duty_seen_at = updated_at WHERE available;
CREATE INDEX gx_duty_point ON partner_last_location USING GIST (duty_point) WHERE duty_point IS NOT NULL;

-- Legs: the road their partner takes, how long that partner says they need, and the latest live estimate.
ALTER TABLE segment
  ADD COLUMN route_polyline   TEXT,
  ADD COLUMN partner_travel_s INT CHECK (partner_travel_s > 0),
  ADD COLUMN live_eta_at      TIMESTAMPTZ;
