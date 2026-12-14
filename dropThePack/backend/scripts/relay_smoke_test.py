#!/usr/bin/env python3
"""
End-to-end relay run against a locally running backend in offline mode
(DTP_SMS_PROVIDER=log, DTP_PAYMENT_PROVIDER=fake, DTP_KYC_PROVIDER=fake, DTP_ROUTES_PROVIDER=fake).

Story: a sender in Palakkad sends a parcel to Thrissur. Three partners split the route, the middle
partner falls ill mid-leg and hands over to a replacement, and the final partner delivers with the
receiver's OTP. Afterwards the script checks the money: partner wallets add up to the delivery charge.

Usage:  python3 scripts/relay_smoke_test.py --base http://localhost:8080 --log /path/to/app.log
The log is needed only to read the delivery OTP and tracking link that the dev SMS gateway prints.
"""
import argparse
import datetime as dt
import json
import os
import random
import re
import sys
import time
import uuid

import requests

# Enough of a JPEG for the upload flow (the server checks type and size, not pixels)
JPEG = b"\xff\xd8\xff\xe0" + bytes(200) + b"\xff\xd9"

PALAKKAD = (10.7867, 76.6548)
THRISSUR = (10.5276, 76.2144)


def along(t):
    """A point on the straight line the fake routing client draws between Palakkad and Thrissur."""
    return (PALAKKAD[0] + (THRISSUR[0] - PALAKKAD[0]) * t, PALAKKAD[1] + (THRISSUR[1] - PALAKKAD[1]) * t)


def ll(p):
    return {"lat": p[0], "lng": p[1]}


DUMP_DIR = None
_UUID = re.compile(r"[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}")


def dump(name, method, path, data):
    """With --dump, keep every JSON response so the app's tests can parse real payloads."""
    if not DUMP_DIR or data is None:
        return
    key = _UUID.sub("ID", path.split("?")[0]).strip("/").replace("/", "_")
    who = re.sub(r"[^A-Za-z]", "", name).lower() or "anon"
    with open(os.path.join(DUMP_DIR, f"{who}__{method.lower()}__{key}.json"), "w", encoding="utf-8") as f:
        json.dump(data, f, indent=2, sort_keys=True)


class Api:
    def __init__(self, base, name):
        self.base, self.name, self.token, self.id = base, name, None, None

    def call(self, method, path, body=None, expect=(200, 201, 204), headers=None):
        h = dict(headers or {})
        if self.token:
            h["Authorization"] = f"Bearer {self.token}"
        r = requests.request(method, self.base + path, json=body, headers=h, timeout=30)
        if r.status_code not in expect:
            raise SystemExit(f"[{self.name}] {method} {path} -> {r.status_code}: {r.text}")
        data = r.json() if r.content and r.headers.get("content-type", "").startswith("application/json") else None
        dump(self.name, method, path, data)
        return data

    def login(self, phone, full_name):
        ch = self.call("POST", "/api/v1/auth/otp/request", {"phone": phone})
        s = self.call("POST", "/api/v1/auth/otp/verify",
                      {"phone": phone, "challengeId": ch["challengeId"], "code": ch["devCode"], "fullName": full_name})
        self.token, self.id = s["accessToken"], s["userId"]
        session = self.call("POST", "/api/v1/kyc/digilocker/session")
        # the callback answers with a redirect to the web app; we only need the callback itself
        r = requests.get(session["consentUrl"], timeout=30, allow_redirects=False)
        if r.status_code != 303 or "/account/kyc?status=VERIFIED" not in r.headers.get("Location", ""):
            raise SystemExit(f"KYC callback did not redirect to the web app: {r.status_code} {r.headers}")
        return self

    def upload(self, purpose):
        t = self.call("POST", "/api/v1/media/upload-url",
                      {"purpose": purpose, "contentType": "image/jpeg", "sizeBytes": len(JPEG)})
        r = requests.put(t["uploadUrl"], data=JPEG, headers={"Content-Type": "image/jpeg"}, timeout=30)
        if r.status_code not in (200, 201, 204):
            raise SystemExit(f"upload failed {r.status_code} {r.text}")
        self.call("POST", f"/api/v1/media/{t['mediaId']}/complete")
        return t["mediaId"]


def step(msg):
    print(f"\n== {msg}")


def check(cond, msg):
    if not cond:
        raise SystemExit("FAILED: " + msg)
    print("   ok:", msg)


def estimate(p, segment_id, drop=None):
    q = f"?vehicleId={p.vehicle}" + (f"&dropLat={drop[0]}&dropLng={drop[1]}" if drop else "")
    return p.call("GET", f"/api/v1/partner/legs/{segment_id}/estimate{q}")


def accept(p, segment_id, drop=None, label=None, late_minutes=0):
    """Accepts a leg, promising our own estimate of the arrival plus late_minutes."""
    at = dt.datetime.fromisoformat(estimate(p, segment_id, drop)["arrivalAt"].replace("Z", "+00:00"))
    body = {"vehicleId": p.vehicle, "expectedArrivalAt": (at + dt.timedelta(minutes=late_minutes)).isoformat()}
    if drop:
        body.update(drop=ll(drop), dropLabel=label)
    return p.call("POST", f"/api/v1/partner/legs/{segment_id}/accept", body)


def partner(base, phone, name, where, mode="MOTORBIKE", reg=None):
    p = Api(base, name).login(phone, name)
    time.sleep(0.5)
    profile_mode = {"SCOOTER": "MOTORBIKE", "VAN": "CAR"}.get(mode, mode)
    p.call("POST", "/api/v1/partner/apply", {"defaultMode": profile_mode, "maxWeightG": 10000, "maxLengthMm": 600,
                                             "maxWidthMm": 500, "maxHeightMm": 400, "maxParcels": 3})
    reg = reg or f"KL {random.randint(10, 99)} AB {random.randint(1000, 9999)}"
    v = p.call("POST", "/api/v1/partner/vehicles", {"type": mode, "name": "My ride", "regNumber": reg, "color": "Red"})
    p.vehicle = v["id"]
    p.call("PUT", "/api/v1/partner/availability", {"available": True, "point": ll(where)})
    p.where = where
    return p


def last_log(log_path, pattern):
    with open(log_path, encoding="utf-8", errors="ignore") as f:
        matches = re.findall(pattern, f.read())
    return matches[-1] if matches else None


def handover(giver, taker, handover_id, purpose, giver_confirms=True):
    state = giver.call("GET", f"/api/v1/handovers/{handover_id}")
    code = state["code"]
    check(code is not None and len(code) == 6, f"{giver.name} sees the handover code")
    wrong = "000000" if code != "000000" else "111111"
    r = taker.call("POST", f"/api/v1/handovers/{handover_id}/verify", {"code": wrong}, expect=(422,))
    check(r["code"] == "CODE_INVALID", "a wrong code is rejected and counted")
    taker.call("POST", f"/api/v1/handovers/{handover_id}/verify", {"code": code})
    photo = taker.upload(purpose)
    taker.call("POST", f"/api/v1/handovers/{handover_id}/condition", {"condition": "GOOD", "photoMediaIds": [photo]})
    if giver_confirms:
        giver.call("POST", f"/api/v1/handovers/{handover_id}/confirm")
    done = taker.call("POST", f"/api/v1/handovers/{handover_id}/confirm")
    check(done["status"] == "COMPLETED", f"handover {giver.name} -> {taker.name} completed")


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--base", default="http://localhost:8080")
    ap.add_argument("--log", required=True)
    ap.add_argument("--dump", help="directory to save every JSON response in (test fixtures for the app)")
    a = ap.parse_args()
    global DUMP_DIR
    if a.dump:
        os.makedirs(a.dump, exist_ok=True)
        DUMP_DIR = a.dump
    base = a.base
    run = uuid.uuid4().int % 10_000_000
    phone = lambda i: f"+9198{run:07d}{i}"[:13]

    step("Sender signs up, verifies identity and drafts a parcel Palakkad -> Thrissur")
    sender = Api(base, "sender").login(phone(1), "Anu Sender")
    now = dt.datetime.now(dt.timezone.utc)
    quote = sender.call("POST", "/api/v1/shipments/quote",
                        {"pickup": ll(PALAKKAD), "drop": ll(THRISSUR), "totalWeightG": 1200})
    check(len(quote["tiers"]) == 3, "quote has three speed tiers")
    draft = sender.call("POST", "/api/v1/shipments", {
        "speedTier": "NORMAL",
        "pickup": {"location": ll(PALAKKAD), "address": "12 Fort Road, Palakkad", "label": "Palakkad Fort",
                   "contactName": "Anu Sender", "contactPhone": phone(1)},
        "drop": {"location": ll(THRISSUR), "address": "4 Round North, Thrissur", "label": "Thrissur Round",
                 "contactName": "Ravi Receiver", "contactPhone": phone(9)},
        "preferredPickupAt": (now + dt.timedelta(minutes=15)).isoformat(),
        "deliverBy": (now + dt.timedelta(hours=10)).isoformat(),
        "items": [{"category": "BOOKS", "contentBrief": "Three paperback novels in a box", "weightG": 1200,
                   "lengthMm": 300, "widthMm": 200, "heightMm": 100, "quantity": 1, "fragile": False}]},
        headers={"Idempotency-Key": f"create-{run}"})
    sid = draft["id"]
    again = sender.call("POST", "/api/v1/shipments", None, expect=(400,))
    check(again is not None, "an empty create is rejected by validation")
    r = sender.call("POST", f"/api/v1/shipments/{sid}/publish", expect=(422,))
    check(r["code"] == "PHOTO_REQUIRED", "cannot publish without a parcel photo")
    sender.call("POST", f"/api/v1/shipments/{sid}/photos", {"mediaId": sender.upload("PACKAGE")})
    decl = sender.call("GET", "/api/v1/shipments/declarations")
    sender.call("POST", f"/api/v1/shipments/{sid}/declarations",
                {"accepted": [d["code"] for d in decl["items"]], "textVersion": decl["version"]})
    pub = sender.call("POST", f"/api/v1/shipments/{sid}/publish")
    check(pub["status"] == "MATCHING", "published and matching")
    charge = pub["price"]["deliveryChargePaise"]

    step("Three partners split the route")
    a_pt, b_pt = along(0.3), along(0.65)
    dp1 = partner(base, phone(2), "Bindu", PALAKKAD)
    dp2 = partner(base, phone(3), "Charles", a_pt)
    dp3 = partner(base, phone(4), "Devi", b_pt, mode="CAR")
    board = dp3.call("GET", f"/api/v1/partner/board?sort=NEAREST&lat={b_pt[0]}&lng={b_pt[1]}")
    check(any(b["leg"]["shipmentId"] == sid for b in board), "the new parcel is on every partner's open board")
    feed = dp1.call("GET", f"/api/v1/partner/feed?lat={PALAKKAD[0]}&lng={PALAKKAD[1]}")
    leg = next((f for f in feed if f["shipmentId"] == sid), None)
    check(leg is not None, "Bindu sees the parcel in her feed")
    arrival = estimate(dp1, leg["segmentId"], a_pt)["arrivalAt"]
    r = accept(dp1, leg["segmentId"], a_pt, "Relay point A")
    check(not r["wholeLeg"] and not r["chainComplete"], "Bindu takes the first part only")
    loser = dp2.call("POST", f"/api/v1/partner/legs/{leg['segmentId']}/accept",
                     {"vehicleId": dp2.vehicle, "expectedArrivalAt": arrival}, expect=(409,))
    check(loser["code"] == "LEG_TAKEN", "a second partner cannot take the same leg")

    feed = dp2.call("GET", f"/api/v1/partner/feed?lat={a_pt[0]}&lng={a_pt[1]}")
    leg = next(f for f in feed if f["shipmentId"] == sid)
    accept(dp2, leg["segmentId"], b_pt, "Relay point B")
    feed = dp3.call("GET", f"/api/v1/partner/feed?lat={b_pt[0]}&lng={b_pt[1]}")
    leg = next(f for f in feed if f["shipmentId"] == sid)
    r = accept(dp3, leg["segmentId"], late_minutes=20)
    check(r["finalLeg"] and r["chainComplete"], "Devi takes the rest; the chain is complete")
    s = sender.call("GET", f"/api/v1/shipments/{sid}")
    check(s["status"] == "AWAITING_PAYMENT" and len(s["legs"]) == 3, "three legs, waiting for payment")
    check("estimatedArrivalAt" not in s["delivery"] and s["delivery"]["transitSeconds"] > 0,
          "before the pickup the sender sees how long it takes, not a time")

    step("Sender pays")
    co = sender.call("POST", "/api/v1/payments/checkout", {"shipmentId": sid, "kind": "DELIVERY"})
    check(co["amountPaise"] == s["price"]["totalPaise"], "checkout amount equals the price")
    sender.call("POST", "/api/v1/payments/verify", {"paymentId": co["paymentId"],
                                                    "providerPaymentId": f"pay_fake_{run}", "signature": "fake-signature"})
    s = sender.call("GET", f"/api/v1/shipments/{sid}")
    check(s["status"] == "ACTIVE", "payment activated the delivery")
    pickup = next(h for h in s["handovers"] if h["type"] == "PICKUP")
    check(pickup["code"] is not None, "sender sees the pickup code")

    step("Pickup and first relay")
    handover(sender, dp1, pickup["id"], "PICKUP", giver_confirms=False)
    check(sender.call("GET", f"/api/v1/shipments/{sid}")["status"] == "IN_TRANSIT", "parcel in transit")
    d = sender.call("GET", f"/api/v1/shipments/{sid}")["delivery"]
    check(d["estimatedArrivalAt"] and d["partnerArrivalAt"], "after the pickup there are two arrival times: ours and the partner's")
    check(d["partnerArrivalAt"] > d["estimatedArrivalAt"], "Devi said 20 minutes more than our estimate; ours stays our own")
    leg1 = dp1.call("GET", "/api/v1/partner/my-legs")[0]
    check(leg1["status"] == "IN_CUSTODY", "Bindu holds the parcel")
    later = (dt.datetime.now(dt.timezone.utc) + dt.timedelta(hours=2)).isoformat()
    dp1.call("POST", f"/api/v1/partner/my-legs/{leg1['segmentId']}/expected-arrival", {"expectedArrivalAt": later})
    moved = sender.call("GET", f"/api/v1/shipments/{sid}")["delivery"]
    check(moved["estimatedArrivalAt"] > d["estimatedArrivalAt"], "Bindu says she is later: the sender's estimate moves")
    handover(dp1, dp2, leg1["handoverOut"]["id"], "HANDOVER")

    step("Charles falls ill mid-leg; a replacement meets him")
    mid = along(0.45)
    dp2.call("POST", "/api/v1/tracking/pings", {"points": [{"point": ll(mid), "speedMps": 10,
                                                             "recordedAt": dt.datetime.now(dt.timezone.utc).isoformat()}]})
    leg2 = dp2.call("GET", "/api/v1/partner/my-legs")[0]
    dp2.call("POST", f"/api/v1/partner/legs/{leg2['segmentId']}/cancel",
             {"reasonCode": "ILLNESS", "reasonText": "Fever", "emergency": True, "location": ll(mid)})
    s = sender.call("GET", f"/api/v1/shipments/{sid}")
    check(s["needsReplacement"], "shipment flagged as needing a replacement")
    dp4 = partner(base, phone(5), "Eshwar", mid, mode="SCOOTER")
    feed = dp4.call("GET", f"/api/v1/partner/feed?lat={mid[0]}&lng={mid[1]}")
    rep = next(f for f in feed if f["shipmentId"] == sid)
    check(rep["urgent"], "the replacement leg is marked urgent")
    accept(dp4, rep["segmentId"])
    leg2 = next(l for l in dp2.call("GET", "/api/v1/partner/my-legs") if l["shipmentId"] == sid)
    check(leg2["status"] == "HANDOFF_PENDING", "Charles keeps custody until the handover")
    handover(dp2, dp4, leg2["handoverOut"]["id"], "HANDOVER")
    leg4 = dp4.call("GET", "/api/v1/partner/my-legs")[0]
    handover(dp4, dp3, leg4["handoverOut"]["id"], "HANDOVER")
    s = sender.call("GET", f"/api/v1/shipments/{sid}")
    check(s["status"] == "OUT_FOR_DELIVERY" and not s["needsReplacement"], "out for delivery with Devi")

    step("Final delivery with the receiver's OTP")
    leg3 = dp3.call("GET", "/api/v1/partner/my-legs")[0]
    check(leg3["handoverOut"]["contact"]["name"] == "Ravi Receiver", "final partner sees the receiver's name")
    check(leg1.get("handoverOut", {}).get("contact") is None, "an intermediate partner never sees the receiver")
    final_id = leg3["handoverOut"]["id"]
    dp3.call("POST", f"/api/v1/handovers/{final_id}/closing-photo", {"mediaId": dp3.upload("DELIVERY")})
    dp3.call("POST", f"/api/v1/handovers/{final_id}/otp")
    time.sleep(0.5)
    otp = last_log(a.log, r"delivery OTP for \S+ \(" + re.escape(s["publicCode"]) + r"\) is (\d{6})")
    check(otp is not None, "OTP was sent to the receiver")
    check(dp3.call("GET", f"/api/v1/handovers/{final_id}").get("testCode") == otp, "in development the code is also on Devi's screen")
    sender.call("GET", f"/api/v1/handovers/{final_id}", expect=(404,))
    print("   ok: the sender cannot open the delivery, so never sees the code")
    dp3.call("POST", f"/api/v1/handovers/{final_id}/deliver", {"code": otp})
    s = sender.call("GET", f"/api/v1/shipments/{sid}")
    check(s["status"] == "DELIVERED", "delivered")
    by_type = {}
    for h in s["handovers"]:
        by_type.setdefault(h["type"], h)
    check(by_type["PICKUP"]["to"]["name"] == "Bindu" and by_type["PICKUP"]["to"]["phone"], "the sender sees who collected the parcel, with a phone number")
    check(by_type["FINAL"]["from"]["name"] == "Devi" and by_type["FINAL"]["to"]["role"] == "RECEIVER", "and who delivered it to whom")

    token = last_log(a.log, r"tracking link for \S+: \S+/t/([A-Za-z0-9_-]+)")
    pub = Api(base, "receiver").call("GET", f"/api/v1/track/{token}")
    check(pub["status"] == "DELIVERED" and pub["deliveryPhotoUrl"], "receiver page shows delivery and photo")
    Api(base, "receiver").call("POST", f"/api/v1/track/{token}/rating", {"stars": 5, "comment": "Quick and polite"})

    step("Money: wallets add up to the delivery charge")
    time.sleep(3)
    total = 0
    for p in (dp1, dp2, dp3, dp4):
        w = p.call("GET", "/api/v1/partner/wallet")
        print(f"   {p.name}: Rs {w['balancePaise'] / 100:.2f}")
        total += w["balancePaise"]
    check(total == charge, f"partners earned Rs {total / 100:.2f} of Rs {charge / 100:.2f}")

    step("Ratings")
    for t in sender.call("GET", f"/api/v1/ratings/rateable?shipmentId={sid}"):
        sender.call("POST", "/api/v1/ratings", {"shipmentId": sid, "rateeId": t["partnerId"], "stars": 5})
    prof = dp3.call("GET", "/api/v1/partner/me")["profile"]
    check(prof["ratingCount"] >= 2, "Devi has the sender's and the receiver's ratings")
    print("   Devi:", {k: prof[k] for k in ("ratingAvg", "ratingCount", "reliabilityPoints", "completedLegs")})
    timeline = sender.call("GET", f"/api/v1/shipments/{sid}/timeline")
    print("   timeline:", " | ".join(e["type"] for e in timeline))
    returns_and_refunds(a, base, sender, dp1, dp2, dp3, phone)
    print("\nALL CHECKS PASSED")


def new_shipment(sender, run_tag):
    now = dt.datetime.now(dt.timezone.utc)
    d = sender.call("POST", "/api/v1/shipments", {
        "speedTier": "MEDIUM",
        "pickup": {"location": ll(PALAKKAD), "address": "12 Fort Road, Palakkad", "label": "Palakkad Fort",
                   "contactName": "Anu Sender", "contactPhone": "+919800000001"},
        "drop": {"location": ll(THRISSUR), "address": "4 Round North, Thrissur", "label": "Thrissur Round",
                 "contactName": "Ravi Receiver", "contactPhone": "+919800000009"},
        "preferredPickupAt": (now + dt.timedelta(minutes=15)).isoformat(),
        "deliverBy": (now + dt.timedelta(hours=8)).isoformat(),
        "items": [{"category": "CLOTHING", "contentBrief": "Two cotton shirts, folded " + run_tag, "weightG": 800,
                   "lengthMm": 300, "widthMm": 250, "heightMm": 80, "quantity": 1, "fragile": False}]})
    sid = d["id"]
    sender.call("POST", f"/api/v1/shipments/{sid}/photos", {"mediaId": sender.upload("PACKAGE")})
    decl = sender.call("GET", "/api/v1/shipments/declarations")
    sender.call("POST", f"/api/v1/shipments/{sid}/declarations",
                {"accepted": [x["code"] for x in decl["items"]], "textVersion": decl["version"]})
    return sender.call("POST", f"/api/v1/shipments/{sid}/publish")


def take_whole(p, sid, where):
    feed = p.call("GET", f"/api/v1/partner/feed?lat={where[0]}&lng={where[1]}")
    leg = next(f for f in feed if f["shipmentId"] == sid)
    return accept(p, leg["segmentId"])


def pay(sender, sid, kind, ref):
    co = sender.call("POST", "/api/v1/payments/checkout", {"shipmentId": sid, "kind": kind})
    sender.call("POST", "/api/v1/payments/verify", {"paymentId": co["paymentId"], "providerPaymentId": f"pay_fake_{ref}",
                                                    "signature": "fake-signature"})
    return co["amountPaise"]


def ping(p, where):
    p.call("POST", "/api/v1/tracking/pings", {"points": [{"point": ll(where), "speedMps": 8,
                                                           "recordedAt": dt.datetime.now(dt.timezone.utc).isoformat()}]})


def returns_and_refunds(a, base, sender, dp1, dp2, dp3, phone):
    step("Receiver unavailable -> the sender pays for a return")
    s = new_shipment(sender, "return")
    sid = s["id"]
    before = {p.name: p.call("GET", "/api/v1/partner/wallet")["balancePaise"] for p in (dp1, dp3)}
    take_whole(dp1, sid, PALAKKAD)
    pay(sender, sid, "DELIVERY", uuid.uuid4().hex[:10])
    pickup = next(h for h in sender.call("GET", f"/api/v1/shipments/{sid}")["handovers"] if h["type"] == "PICKUP")
    handover(sender, dp1, pickup["id"], "PICKUP", giver_confirms=False)
    ping(dp1, THRISSUR)
    leg = next(l for l in dp1.call("GET", "/api/v1/partner/my-legs") if l["shipmentId"] == sid)
    final_id = leg["handoverOut"]["id"]
    dp1.call("POST", f"/api/v1/handovers/{final_id}/closing-photo", {"mediaId": dp1.upload("DELIVERY")})
    dp1.call("POST", f"/api/v1/handovers/{final_id}/receiver-unavailable", {"notes": "Door locked, phone off"})
    s = sender.call("GET", f"/api/v1/shipments/{sid}")
    check(s["status"] == "DELIVERY_FAILED" and s["returnable"], "delivery failed; a return can be requested")
    q = sender.call("GET", f"/api/v1/shipments/{sid}/return-quote")
    paid = pay(sender, sid, "RETURN_FEE", uuid.uuid4().hex[:10])
    check(paid == q["totalPaise"], "return fee charged as quoted")
    s = sender.call("GET", f"/api/v1/shipments/{sid}")
    check(s["status"] == "RETURN_REQUESTED" and s["returnShipmentId"], "return shipment created")
    rid = s["returnShipmentId"]

    ping(dp3, THRISSUR)
    r = take_whole(dp3, rid, THRISSUR)
    check(r["chainComplete"], "Devi takes the whole return; prepaid, so it starts at once")
    leg = next(l for l in dp1.call("GET", "/api/v1/partner/my-legs") if l["shipmentId"] == sid)
    check(leg["handoverOut"]["shipmentId"] == rid, "the custodian is told to hand the parcel to the return partner")
    handover(dp1, dp3, leg["handoverOut"]["id"], "PICKUP", giver_confirms=False)
    rleg = next(l for l in dp3.call("GET", "/api/v1/partner/my-legs") if l["shipmentId"] == rid)
    fid = rleg["handoverOut"]["id"]
    dp3.call("POST", f"/api/v1/handovers/{fid}/closing-photo", {"mediaId": dp3.upload("DELIVERY")})
    dp3.call("POST", f"/api/v1/handovers/{fid}/otp")
    time.sleep(0.5)
    rcode = sender.call("GET", f"/api/v1/shipments/{rid}")["publicCode"]
    otp = last_log(a.log, r"delivery OTP for \S+ \(" + re.escape(rcode) + r"\) is (\d{6})")
    dp3.call("POST", f"/api/v1/handovers/{fid}/deliver", {"code": otp})
    time.sleep(2)
    check(sender.call("GET", f"/api/v1/shipments/{rid}")["status"] == "DELIVERED", "the return reached the sender")
    check(sender.call("GET", f"/api/v1/shipments/{sid}")["status"] == "RETURNED", "the original shipment is RETURNED")
    after = {p.name: p.call("GET", "/api/v1/partner/wallet")["balancePaise"] for p in (dp1, dp3)}
    check(after["Bindu"] - before["Bindu"] == s["price"]["deliveryChargePaise"], "the custodian was paid for carrying it")
    rprice = sender.call("GET", f"/api/v1/shipments/{rid}")["price"]["deliveryChargePaise"]
    check(after["Devi"] - before["Devi"] == rprice, "the return partner was paid the return charge")

    step("Sender cancels after paying -> refund minus the cancellation fee")
    s = new_shipment(sender, "cancel")
    sid = s["id"]
    ping(dp2, PALAKKAD)
    take_whole(dp2, sid, PALAKKAD)
    total = pay(sender, sid, "DELIVERY", uuid.uuid4().hex[:10])
    c = sender.call("POST", f"/api/v1/shipments/{sid}/cancel", {"reason": "Plans changed"})
    check(c["status"] == "CANCELLED" and c["refundDue"], "cancelled with a refund due")
    time.sleep(2)
    pays = sender.call("GET", f"/api/v1/payments?shipmentId={sid}")
    check(pays[0]["refundedPaise"] == total - c["cancellationFeePaise"], "refund = total - cancellation fee")
    check(len(dp2.call("GET", "/api/v1/partner/my-legs")) == 0, "the partner's leg was released")


if __name__ == "__main__":
    sys.exit(main())
