"""Exercise the real ingest and browser identity paths with synthetic data."""
from datetime import datetime, timedelta, timezone
from copy import deepcopy
import os
import unittest

os.environ.setdefault("DATABASE_URL", "sqlite://")

from fastapi import FastAPI
from fastapi.testclient import TestClient
from sqlalchemy import create_engine
from sqlalchemy.dialects.postgresql import JSONB
from sqlalchemy.ext.compiler import compiles
from sqlalchemy.orm import Session
from sqlalchemy.pool import StaticPool

from app.auth import token_hash
from app.config import get_settings
from app.database import get_db
from app.models import BrowserSession, Device, HealthSnapshot, IngestToken, User
from app.routers import health, ingest


@compiles(JSONB, "sqlite")
def compile_jsonb(type_, compiler, **kw):
    return "JSON"


class HealthHubTests(unittest.TestCase):
    def setUp(self):
        self.now = datetime.now(timezone.utc)
        self.today = self.now.date().isoformat()
        self.yesterday = (self.now.date() - timedelta(days=1)).isoformat()
        self.engine = create_engine("sqlite://", poolclass=StaticPool, connect_args={"check_same_thread": False})
        for model in (User, BrowserSession, IngestToken, Device, HealthSnapshot):
            model.__table__.create(self.engine)
        with Session(self.engine) as db:
            for user_id, name in enumerate(("alice", "bob"), start=1):
                db.add(User(id=user_id, username=name, username_normalized=name, display_name=name, password_hash="!synthetic"))
                db.add(IngestToken(user_id=user_id, token_hash=token_hash(f"ingest-{name}"), token_prefix="synthetic"))
                db.add(BrowserSession(user_id=user_id, token_hash=token_hash(f"browser-{name}"), expires_at=self.now + timedelta(days=1)))
            db.commit()

        app = FastAPI()
        app.include_router(health.router)
        app.include_router(ingest.router)

        def session():
            with Session(self.engine) as db:
                yield db

        app.dependency_overrides[get_db] = session
        self.client = TestClient(app)
        self.cookie_name = get_settings().session_cookie_name

    def tearDown(self):
        self.client.close()
        self.engine.dispose()

    def day(self, date, **metrics):
        return {"date": date, "metrics": metrics, "sources": ["com.synthetic.reader"], "errors": []}

    def payload(self, *, device="shared-device", captured=None, days=None):
        timestamp = (captured or self.now).isoformat()
        payload = {"deviceId": device, "capturedAt": timestamp, "timezone": "UTC", "metrics": {"stepsToday": 42}}
        if days is not None:
            payload["healthHub"] = {
                "version": 1,
                "capturedAt": timestamp,
                "permissions": {"steps": "granted", "weightKg": "missing"},
                "days": days,
            }
        return payload

    def upload(self, payload, user="alice"):
        return self.client.post("/api/v1/ingest/health-snapshot", headers={"Authorization": f"Bearer ingest-{user}"}, json=payload)

    def get(self, path, user="alice", **params):
        return self.client.get(path, headers={"Cookie": f"{self.cookie_name}=browser-{user}"}, params=params)

    def hub(self, device="shared-device", user="alice", days=7):
        return self.get("/api/v1/health/hub", user=user, deviceId=device, days=days)

    def test_auth_and_device_isolation(self):
        path = "/api/v1/health/hub"
        self.assertEqual(self.client.get(path, params={"deviceId": "shared-device"}).status_code, 401)
        self.assertEqual(self.client.post("/api/v1/ingest/health-snapshot", json=self.payload()).status_code, 401)
        for user, device, value in (("alice", "shared-device", 10), ("alice", "alice-phone", 20), ("bob", "shared-device", 50)):
            self.assertEqual(self.upload(self.payload(device=device, days=[self.day(self.today, steps=value)]), user).status_code, 200)
            self.assertEqual(self.hub(device=device, user=user).json()["days"][0]["metrics"]["steps"], value)
        self.assertEqual(self.hub(user="bob", device="alice-phone").status_code, 404)
        self.assertEqual(self.hub().json()["days"][0]["metrics"]["steps"], 10)
        self.assertEqual(self.hub(days=15).status_code, 422)
        self.assertEqual(self.get(path).status_code, 422)

    def test_legacy_snapshot_keeps_existing_dashboard_data(self):
        self.assertEqual(self.upload(self.payload()).status_code, 200)
        response = self.hub(days=14)
        self.assertEqual(response.status_code, 200)
        data = response.json()
        self.assertFalse(data["available"])
        self.assertEqual(data["days"], [])
        self.assertEqual(data["rangeStart"], (self.now.date() - timedelta(days=13)).isoformat())
        self.assertIsNone(data["capturedAt"])
        legacy = self.get("/api/v1/health/latest", deviceId="shared-device").json()
        self.assertEqual(legacy["snapshot"]["stepsToday"], 42)

    def test_merges_dates_and_uses_newest_daily_row_including_corrections(self):
        older = self.payload(captured=self.now - timedelta(hours=2), days=[
            self.day(self.yesterday, steps=60), self.day(self.today, steps=80, weightKg=73),
        ])
        correction = self.day(self.today, steps=0, weightKg=None)
        correction["errors"] = ["weightKg: unavailable"]
        newest = self.payload(captured=self.now - timedelta(hours=1), days=[correction])
        newest["healthHub"]["permissions"]["weightKg"] = "granted"
        for payload in (newest, older, newest, self.payload()):
            self.assertEqual(self.upload(payload).status_code, 200)
        data = self.hub(days=30).json()
        self.assertTrue(data["available"])
        self.assertEqual(data["permissions"]["weightKg"], "granted")
        self.assertEqual([row["date"] for row in data["days"]], [self.yesterday, self.today])
        self.assertEqual(data["days"][0]["metrics"], {"steps": 60})
        today = data["days"][1]
        self.assertEqual(today["metrics"], {"steps": 0, "weightKg": None})
        self.assertEqual(today["capturedAt"], data["capturedAt"])
        self.assertEqual(datetime.fromisoformat(today["capturedAt"]), self.now - timedelta(hours=1))
        self.assertEqual(today["sources"], correction["sources"])
        self.assertEqual(today["errors"], correction["errors"])

    def test_retains_raw_extension_with_all_supported_metrics(self):
        values = {
            "steps": 7200, "distanceKm": 6.5, "activeCaloriesKcal": 415, "totalCaloriesKcal": 1950,
            "heartRateAvgBpm": 72, "heartRateMinBpm": 54, "heartRateMaxBpm": 144, "restingHeartRateBpm": 61,
            "weightKg": 73.4, "sleepMinutes": 400, "bodyFatPercent": 18, "leanBodyMassKg": 59,
            "oxygenSaturationPercent": 97.8, "respiratoryRate": 15.5, "hrvRmssdMillis": 38, "hydrationLiters": 0,
        }
        payload = self.payload(days=[self.day(self.today, **values)])
        response = self.upload(payload)
        self.assertEqual(response.status_code, 200)
        snapshot_id = response.json()["snapshotId"]
        raw = self.get(f"/api/v1/health/snapshot/{snapshot_id}").json()["rawPayload"]
        self.assertEqual(raw, payload)
        self.assertEqual(self.hub().json()["days"][0]["metrics"], values)

    def test_invalid_extension_is_rejected_before_creating_a_device(self):
        valid = self.payload(days=[self.day(self.today, steps=123)])
        day = valid["healthHub"]["days"][0]
        bad_hubs = [None, [], *[
            {**valid["healthHub"], **changes} for changes in (
                {"version": True}, {"version": 2}, {"capturedAt": "2026-12-01T12:00:00"},
                {"permissions": {"steps": "denied"}}, {"days": [day] * 32}, {"days": [day, day]},
                {"days": [{**day, "date": "2026-W48-2"}]}, {"days": [{**day, "date": "2026-02-30"}]},
                {"days": [{**day, "metrics": {"steps": True}}]}, {"days": [{**day, "metrics": {"steps": "123"}}]},
                {"days": [{**day, "metrics": {"steps": -1}}]}, {"days": [{**day, "metrics": {"unknown": 123}}]},
                {"days": [{**day, "sources": ["x" * 201]}]}, {"days": [{**day, "errors": ["x"] * 25}]},
            )
        ]]
        for hub in bad_hubs:
            with self.subTest(hub=hub):
                payload = deepcopy(valid)
                payload["healthHub"] = hub
                self.assertEqual(self.upload(payload).status_code, 422)
        self.assertEqual(self.hub().status_code, 404)


if __name__ == "__main__":
    unittest.main()
