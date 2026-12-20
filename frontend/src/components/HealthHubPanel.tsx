import { useEffect, useState } from "react";

import { ApiError, dashboardApi } from "../apiV2";
import { formatDateTime } from "../format";
import { healthHubMetrics } from "../healthHubTypes";
import type { HealthHubDay, HealthHubResponse, HubMetric, HubRange } from "../healthHubTypes";

const rangeOptions = [7, 14, 30] as const;
const number = new Intl.NumberFormat(undefined, { maximumFractionDigits: 3 });

type HubResult = {
  deviceId: string;
  range: HubRange;
  refreshKey: number;
  data?: HealthHubResponse;
  message?: string;
};

type DailyPoint = { date: string; value: number | null; record?: HealthHubDay };

export function HealthHubPanel({ deviceId, refreshKey }: { deviceId: string; refreshKey: number }) {
  const [range, setRange] = useState<HubRange>(7);
  const [metric, setMetric] = useState<HubMetric>("steps");
  const [result, setResult] = useState<HubResult>();

  useEffect(() => {
    if (!deviceId) return;
    const controller = new AbortController();
    dashboardApi.healthHub(deviceId, range, controller.signal).then((data) => {
      if (!controller.signal.aborted) setResult({ deviceId, range, refreshKey, data });
    }).catch((error: unknown) => {
      if (controller.signal.aborted) return;
      // Older servers may serve the dashboard HTML for an unknown API path.
      const unavailable = (error instanceof ApiError && error.status === 404) || error instanceof SyntaxError;
      setResult({ deviceId, range, refreshKey, message: unavailable ? "Daily health history is unavailable on this server." : "Could not load daily health history. Refresh to retry." });
    });
    return () => controller.abort();
  }, [deviceId, range, refreshKey]);

  const current = result?.deviceId === deviceId && result.range === range && result.refreshKey === refreshKey ? result : undefined;
  const data = current?.data;
  const { label, unit } = healthHubMetrics[metric];
  const points = data?.available ? dailyPoints(data, range, metric) : [];
  const emptyMessage = !deviceId ? "Sync health data from Android to see daily history."
    : !current ? "Loading daily health history…"
    : current.message ?? "This device has not uploaded daily health summaries yet.";

  return (
    <section className="min-w-0 rounded-[1.25rem] border border-app-border bg-app-surface p-4 shadow-soft sm:rounded-[1.5rem] sm:p-5" aria-labelledby="health-hub-title">
      <div className="flex flex-wrap items-start justify-between gap-3">
        <div>
          <h2 id="health-hub-title" className="text-2xl font-semibold">Health Hub</h2>
          {data?.available ? <p className="mt-1 text-sm text-app-muted">Latest capture {formatDateTime(data.capturedAt)}</p> : null}
        </div>
        {deviceId ? <div className="flex flex-wrap items-end gap-3">
          <label className="text-sm font-semibold text-app-muted">Metric
            <select value={metric} onChange={(event) => setMetric(event.target.value as HubMetric)} className="mt-1 block min-h-11 max-w-full rounded-xl border border-app-border bg-app-elevated px-3 text-app-text">
              {(Object.keys(healthHubMetrics) as HubMetric[]).map((key) => <option key={key} value={key}>{healthHubMetrics[key].label}</option>)}
            </select>
          </label>
          <label className="text-sm font-semibold text-app-muted">Period
            <select value={range} onChange={(event) => setRange(Number(event.target.value) as HubRange)} className="mt-1 block min-h-11 rounded-xl border border-app-border bg-app-elevated px-3 text-app-text">
              {rangeOptions.map((days) => <option key={days} value={days}>{days} days</option>)}
            </select>
          </label>
        </div> : null}
      </div>

      {data?.available ? <>
        {metric === "sleepMinutes" ? <p className="mt-4 text-sm text-app-muted">Counts session time in minutes by the phone’s calendar day, with sessions split at midnight.</p> : null}
        {data.permissions[metric] === "missing" ? <p className="mt-4 text-sm text-app-muted">Health Connect permission is missing for {label.toLowerCase()}.</p> : null}
        <p className="mt-4 text-sm text-app-muted">Today’s readings for {data.rangeEnd} may be partial.</p>
        {data.scanLimited ? <p className="mt-2 text-sm text-app-muted">This view checked the latest 512 Health Hub uploads.</p> : null}
        {points.some((point) => point.value !== null) ? <DailyChart points={points} label={label} unit={unit} />
          : <p className="mt-4 rounded-xl border border-dashed border-app-border p-4 text-sm text-app-muted">No {label.toLowerCase()} readings in this period.</p>}
        <div className="mt-4 max-h-72 overflow-auto rounded-xl border border-app-border" tabIndex={0} aria-label="Daily health readings">
          <table className="w-full text-left text-sm" aria-label={`${label} readings by day`}>
            <thead className="sticky top-0 bg-app-elevated text-app-muted">
              <tr><th className="px-3 py-2" scope="col">Date</th><th className="px-3 py-2" scope="col">{label}</th><th className="px-3 py-2" scope="col">Day sources</th><th className="px-3 py-2" scope="col">Captured</th></tr>
            </thead>
            <tbody>
              {[...points].reverse().map(({ date, value, record }) => {
                const metricError = record?.errors.find((error) => error.startsWith(`${metric}:`));
                return <tr key={date} className="border-t border-app-border align-top">
                  <th className="whitespace-nowrap px-3 py-2 font-medium" scope="row"><time dateTime={date}>{date}</time></th>
                  <td className="px-3 py-2">{value !== null ? formatValue(value, unit) : metricError?.slice(metric.length + 1).trim() || (record ? "No reading" : "No upload")}</td>
                  <td className="break-all px-3 py-2 text-app-muted">{record?.sources.length ? record.sources.join(", ") : "—"}</td>
                  <td className="whitespace-nowrap px-3 py-2 text-app-muted">{record ? <time dateTime={record.capturedAt}>{formatDateTime(record.capturedAt)}</time> : "—"}</td>
                </tr>;
              })}
            </tbody>
          </table>
        </div>
      </> : <p role="status" className="mt-4 rounded-xl border border-dashed border-app-border p-4 text-sm text-app-muted">{emptyMessage}</p>}
    </section>
  );
}

function dailyPoints(data: HealthHubResponse, range: HubRange, metric: HubMetric): DailyPoint[] {
  const records = new Map(data.days.map((day) => [day.date, day]));
  const firstDay = new Date(`${data.rangeStart}T00:00:00Z`);
  return Array.from({ length: range }, (_, offset) => {
    const day = new Date(firstDay);
    day.setUTCDate(day.getUTCDate() + offset);
    const date = day.toISOString().slice(0, 10);
    const record = records.get(date);
    return { date, value: record?.metrics[metric] ?? null, record };
  });
}

function DailyChart({ points, label, unit }: { points: DailyPoint[]; label: string; unit: string }) {
  const high = Math.max(...points.map((point) => point.value ?? 0));
  return (
    <figure className="mt-4 rounded-xl border border-app-border bg-app-elevated p-3 sm:p-4" aria-label={`${label} daily bar chart`}>
      <div className="mb-2 flex justify-between gap-3 text-xs text-app-muted">
        <span>{label}</span><span>{formatValue(high, unit)} highest</span>
      </div>
      <div className="flex h-24 items-end gap-0.5 border-b border-app-border sm:gap-1.5">
        {points.map(({ date, value }) => <div key={date} className="flex h-full min-w-0 flex-1 items-end" title={`${date} · ${value === null ? "No reading" : formatValue(value, unit)}`}>
          {value === null ? <div className="mb-1 h-1 w-full border-b border-dashed border-app-border" />
            : <div className="min-h-[2px] w-full rounded-t bg-app-accent" style={{ height: `${high ? value / high * 100 : 0}%` }} />}
        </div>)}
      </div>
      <div className="mt-2 flex justify-between text-xs text-app-muted"><span>{points[0].date}</span><span>{points[points.length - 1].date}</span></div>
    </figure>
  );
}

function formatValue(value: number, unit: string) {
  return unit ? `${number.format(value)} ${unit}` : number.format(value);
}
