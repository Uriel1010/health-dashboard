export const healthHubMetrics = {
  steps: { label: "Steps", unit: "" },
  distanceKm: { label: "Distance", unit: "km" },
  activeCaloriesKcal: { label: "Active energy", unit: "kcal" },
  totalCaloriesKcal: { label: "Total energy", unit: "kcal" },
  heartRateAvgBpm: { label: "Average heart rate", unit: "bpm" },
  heartRateMinBpm: { label: "Minimum heart rate", unit: "bpm" },
  heartRateMaxBpm: { label: "Maximum heart rate", unit: "bpm" },
  restingHeartRateBpm: { label: "Resting heart rate", unit: "bpm" },
  weightKg: { label: "Weight", unit: "kg" },
  sleepMinutes: { label: "Sleep sessions", unit: "min" },
  bodyFatPercent: { label: "Body fat", unit: "%" },
  leanBodyMassKg: { label: "Lean body mass", unit: "kg" },
  oxygenSaturationPercent: { label: "Blood oxygen", unit: "%" },
  respiratoryRate: { label: "Respiratory rate", unit: "breaths/min" },
  hrvRmssdMillis: { label: "Heart rate variability (RMSSD)", unit: "ms" },
  hydrationLiters: { label: "Hydration", unit: "L" },
};

export type HubMetric = keyof typeof healthHubMetrics;
export type HubRange = 7 | 14 | 30;

export type HealthHubDay = {
  date: string;
  capturedAt: string;
  metrics: Partial<Record<HubMetric, number | null>>;
  sources: string[];
  errors: string[];
};

export type HealthHubResponse = {
  deviceId: string;
  available: boolean;
  rangeStart: string;
  rangeEnd: string;
  capturedAt: string | null;
  permissions: Partial<Record<HubMetric, "granted" | "missing">>;
  days: HealthHubDay[];
  scanLimited: boolean;
};
