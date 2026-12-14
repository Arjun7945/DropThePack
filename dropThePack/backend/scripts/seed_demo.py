#!/usr/bin/env python3
"""
Fills a local backend (offline providers: DTP_SMS_PROVIDER=log, DTP_KYC_PROVIDER=fake,
DTP_PAYMENT_PROVIDER=fake, DTP_ROUTES_PROVIDER=fake) with demo data for a live walkthrough of the web app:

  * a verified sender with five parcels posted across Kerala (they all appear on the open board),
  * a verified, approved delivery partner who has already accepted one leg,
  * a named staff account for the operations console (its phone must be in DTP_ADMIN_PHONES).

Then sign in on the web app with one of the phones below; the demo OTP is shown on the sign-in screen.

Usage:  python3 scripts/seed_demo.py [--base http://localhost:8080]
"""
import argparse
import datetime as dt
import itertools
import pathlib
import uuid

import requests

PHOTOS = itertools.cycle(sorted((pathlib.Path(__file__).parent / "demo-photos").glob("*.jpg")))
SENDER_PHONE, PARTNER_PHONE = "+919800000101", "+919800000102"
ADMIN_PHONE = "+919999999999"

PLACES = {
    "Palakkad Fort": (10.7867, 76.6548),
    "Thrissur Round": (10.5276, 76.2144),
    "Kochi Marine Drive": (9.9816, 76.2756),
    "Kozhikode Beach": (11.2588, 75.7804),
    "Alappuzha Boat Jetty": (9.4981, 76.3388),
    "Kottayam KSRTC": (9.5916, 76.5222),
    "Guruvayur Temple": (10.5946, 76.0410),
}
PARCELS = [
    ("Palakkad Fort", "Thrissur Round", "BOOKS", "Three paperback novels", 1200, "NORMAL"),
    ("Kochi Marine Drive", "Alappuzha Boat Jetty", "CLOTHING", "Two cotton sarees", 800, "MEDIUM"),
    ("Thrissur Round", "Kochi Marine Drive", "DOCUMENTS_NON_ID", "Signed property papers", 200, "QUICK"),
    ("Kottayam KSRTC", "Kochi Marine Drive", "FOOD_PACKED", "Sealed jar of home-made pickle", 900, "NORMAL"),
    ("Guruvayur Temple", "Kozhikode Beach", "HOUSEHOLD", "Steel tiffin box set", 1500, "MEDIUM"),
]


def ll(p):
    return {"lat": p[0], "lng": p[1]}


class Api:
    def __init__(self, base, name):
        self.base, self.name, self.token = base, name, None

    def call(self, method, path, body=None, expect=(200, 201, 204), headers=None):
        h = dict(headers or {})
        if self.token:
            h["Authorization"] = f"Bearer {self.token}"
        r = requests.request(method, self.base + path, json=body, headers=h, timeout=30)
        if r.status_code not in expect:
            raise SystemExit(f"[{self.name}] {method} {path} -> {r.status_code}: {r.text}")
        return r.json() if r.content and r.headers.get("content-type", "").startswith("application/json") else None

    def login(self, phone, full_name):
        ch = self.call("POST", "/api/v1/auth/otp/request", {"phone": phone})
        if not ch.get("devCode"):
            raise SystemExit("The backend is not in offline mode (no devCode). Set DTP_SMS_PROVIDER=log.")
        s = self.call("POST", "/api/v1/auth/otp/verify",
                      {"phone": phone, "challengeId": ch["challengeId"], "code": ch["devCode"], "fullName": full_name})
        self.token = s["accessToken"]
        if self.call("GET", "/api/v1/kyc")["status"] != "VERIFIED":
            session = self.call("POST", "/api/v1/kyc/digilocker/session")
            requests.get(session["consentUrl"], timeout=30, allow_redirects=False)
        return self

    def upload(self, purpose):
        jpeg = next(PHOTOS).read_bytes()
        t = self.call("POST", "/api/v1/media/upload-url",
                      {"purpose": purpose, "contentType": "image/jpeg", "sizeBytes": len(jpeg)})
        requests.put(t["uploadUrl"], data=jpeg, headers={"Content-Type": "image/jpeg"}, timeout=30).raise_for_status()
        self.call("POST", f"/api/v1/media/{t['mediaId']}/complete")
        return t["mediaId"]


def post_parcel(sender, src, dst, category, brief, grams, tier):
    now = dt.datetime.now(dt.timezone.utc)
    draft = sender.call("POST", "/api/v1/shipments", {
        "speedTier": tier,
        "pickup": {"location": ll(PLACES[src]), "address": f"{src}, Kerala", "label": src,
                   "contactName": "Anu Sender", "contactPhone": SENDER_PHONE},
        "drop": {"location": ll(PLACES[dst]), "address": f"{dst}, Kerala", "label": dst,
                 "contactName": "Ravi Receiver", "contactPhone": "+919800000109"},
        "preferredPickupAt": (now + dt.timedelta(minutes=20)).isoformat(),
        "deliverBy": (now + dt.timedelta(hours=12)).isoformat(),
        "items": [{"category": category, "contentBrief": brief, "weightG": grams, "lengthMm": 300,
                   "widthMm": 200, "heightMm": 120, "quantity": 1, "fragile": category == "FOOD_PACKED"}]},
        headers={"Idempotency-Key": str(uuid.uuid4())})
    sid = draft["id"]
    sender.call("POST", f"/api/v1/shipments/{sid}/photos", {"mediaId": sender.upload("PACKAGE")})
    decl = sender.call("GET", "/api/v1/shipments/declarations")
    sender.call("POST", f"/api/v1/shipments/{sid}/declarations",
                {"accepted": [d["code"] for d in decl["items"]], "textVersion": decl["version"]})
    sender.call("POST", f"/api/v1/shipments/{sid}/publish")
    print(f"   posted {src} -> {dst}")
    return sid


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--base", default="http://localhost:8080")
    base = ap.parse_args().base

    print("== Sender Anu posts parcels")
    sender = Api(base, "sender").login(SENDER_PHONE, "Anu Sender")
    ids = [post_parcel(sender, *p) for p in PARCELS]

    print("== Partner Bindu joins and takes a leg")
    partner = Api(base, "partner").login(PARTNER_PHONE, "Bindu Partner")
    me = partner.call("GET", "/api/v1/partner/me")
    if not me.get("profile"):
        partner.call("POST", "/api/v1/partner/apply", {"defaultMode": "MOTORBIKE", "maxWeightG": 10000, "maxLengthMm": 600,
                                                       "maxWidthMm": 500, "maxHeightMm": 400, "maxParcels": 3})
    vehicles = [v for v in partner.call("GET", "/api/v1/partner/vehicles") if v["active"]]
    vehicle = vehicles[0] if vehicles else partner.call(
        "POST", "/api/v1/partner/vehicles", {"type": "SCOOTER", "name": "Activa", "regNumber": "KL 08 AB 4321", "color": "Blue"})
    here = PLACES["Palakkad Fort"]
    partner.call("PUT", "/api/v1/partner/availability", {"available": True, "point": ll(here)})
    board = partner.call("GET", f"/api/v1/partner/board?sort=NEAREST&lat={here[0]}&lng={here[1]}")
    leg = next((b["leg"] for b in board if b["leg"]["shipmentId"] == ids[0]), None)
    if leg:
        road = partner.call("GET", f"/api/v1/partner/legs/{leg['segmentId']}/estimate?vehicleId={vehicle['id']}")
        partner.call("POST", f"/api/v1/partner/legs/{leg['segmentId']}/accept",
                     {"vehicleId": vehicle["id"], "expectedArrivalAt": road["arrivalAt"]},
                     headers={"Idempotency-Key": str(uuid.uuid4())})
        print("   Bindu accepted Palakkad -> Thrissur")
    admin = Api(base, "admin")
    ch = admin.call("POST", "/api/v1/auth/otp/request", {"phone": ADMIN_PHONE})
    admin.token = admin.call("POST", "/api/v1/auth/otp/verify", {"phone": ADMIN_PHONE, "challengeId": ch["challengeId"],
                                                                 "code": ch["devCode"], "fullName": "Ops Admin"})["accessToken"]
    if (admin.call("GET", "/api/v1/me").get("fullName") or "") == "":
        admin.call("PATCH", "/api/v1/me", {"fullName": "Ops Admin"})

    print(f"\nDone. Sign in at http://localhost:3000/login as\n  sender  {SENDER_PHONE}\n  partner {PARTNER_PHONE}\n  admin   {ADMIN_PHONE} (must be listed in DTP_ADMIN_PHONES)")


if __name__ == "__main__":
    main()
