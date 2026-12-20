from datetime import date, datetime, timedelta, timezone
from typing import Annotated, Literal
from zoneinfo import ZoneInfo, ZoneInfoNotFoundError

from pydantic import AwareDatetime, BaseModel, ConfigDict, Field, StringConstraints, ValidationError, field_validator, model_validator
from sqlalchemy import select
from sqlalchemy.orm import Session

from app.models import Device, HealthSnapshot


HubMetric = Literal[
    "steps", "distanceKm", "activeCaloriesKcal", "totalCaloriesKcal",
    "heartRateAvgBpm", "heartRateMinBpm", "heartRateMaxBpm", "restingHeartRateBpm",
    "weightKg", "sleepMinutes", "bodyFatPercent", "leanBodyMassKg",
    "oxygenSaturationPercent", "respiratoryRate", "hrvRmssdMillis", "hydrationLiters",
]
MetricValue = Annotated[float, Field(strict=True, ge=0, allow_inf_nan=False)] | None
MetricPermissions = dict[HubMetric, Literal["granted", "missing"]]
SourceName = Annotated[str, StringConstraints(strict=True, min_length=1, max_length=200)]
ErrorMessage = Annotated[str, StringConstraints(strict=True, min_length=1, max_length=240)]
MAX_HUB_SNAPSHOTS = 512


class HealthHubDay(BaseModel):
    model_config = ConfigDict(extra="forbid")

    date: date
    metrics: dict[HubMetric, MetricValue]
    sources: list[SourceName] = Field(max_length=24)
    errors: list[ErrorMessage] = Field(max_length=24)

    @field_validator("date", mode="before")
    @classmethod
    def validate_date(cls, value):
        if isinstance(value, date):
            return value
        if not isinstance(value, str) or len(value) != 10:
            raise ValueError("expected YYYY-MM-DD")
        parsed = date.fromisoformat(value)
        if parsed.isoformat() != value:
            raise ValueError("expected YYYY-MM-DD")
        return parsed


class HealthHubPayload(BaseModel):
    model_config = ConfigDict(extra="forbid")

    version: Annotated[int, Field(strict=True, ge=1, le=1)]
    days: list[HealthHubDay] = Field(max_length=31)
    permissions: MetricPermissions
    capturedAt: AwareDatetime

    @field_validator("capturedAt", mode="before")
    @classmethod
    def validate_captured_at(cls, value):
        if not isinstance(value, str) or not 20 <= len(value) <= 40 or "T" not in value:
            raise ValueError("expected an ISO timestamp with a timezone")
        return value

    @model_validator(mode="after")
    def validate_unique_dates(self):
        if len({day.date for day in self.days}) != len(self.days):
            raise ValueError("dates must be unique")
        return self


class HealthHubDayOut(HealthHubDay):
    capturedAt: AwareDatetime


class HealthHubResponse(BaseModel):
    deviceId: str
    available: bool
    rangeStart: date
    rangeEnd: date
    capturedAt: AwareDatetime | None = None
    permissions: MetricPermissions = Field(default_factory=dict)
    days: list[HealthHubDayOut] = Field(default_factory=list)
    scanLimited: bool = False


def get_health_hub(db: Session, device: Device, days: int, default_timezone: str) -> HealthHubResponse:
    hub_json = HealthSnapshot.raw_payload_json["healthHub"]
    # Select only hub payloads. The device/capture index orders the bounded candidate set.
    rows = db.execute(
        select(hub_json, HealthSnapshot.timezone)
        .where(HealthSnapshot.device_fk == device.id, hub_json.as_string().is_not(None))
        .order_by(HealthSnapshot.captured_at.desc(), HealthSnapshot.received_at.desc(), HealthSnapshot.id.desc())
        .limit(MAX_HUB_SNAPSHOTS + 1)
    ).all()
    candidates = []
    for hub, zone in rows[:MAX_HUB_SNAPSHOTS]:
        try:
            candidates.append((HealthHubPayload.model_validate(hub), zone))
        except ValidationError:
            # An older ingest service may have stored the extension without validation.
            continue
    candidates.sort(key=lambda candidate: candidate[0].capturedAt, reverse=True)

    latest, device_timezone = candidates[0] if candidates else (None, None)
    today = datetime.now(_timezone(device_timezone, default_timezone)).date()
    start = today - timedelta(days=days - 1)
    by_date: dict[date, HealthHubDayOut] = {}
    for snapshot, _ in candidates:
        for day in snapshot.days:
            if start <= day.date <= today and day.date not in by_date:
                by_date[day.date] = HealthHubDayOut(**dict(day), capturedAt=snapshot.capturedAt)
        if len(by_date) == days:
            break

    return HealthHubResponse(
        deviceId=device.device_id,
        available=latest is not None,
        rangeStart=start,
        rangeEnd=today,
        capturedAt=latest.capturedAt if latest else None,
        permissions=latest.permissions if latest else {},
        days=[by_date[day] for day in sorted(by_date)],
        scanLimited=len(rows) > MAX_HUB_SNAPSHOTS,
    )


def _timezone(device_timezone: str | None, default_timezone: str):
    for name in (device_timezone, default_timezone):
        if name:
            try:
                return ZoneInfo(name)
            except (ValueError, ZoneInfoNotFoundError):
                continue
    return timezone.utc
