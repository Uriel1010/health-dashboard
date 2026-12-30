import React, { useEffect, useState, useRef } from "react";
import { createRoot } from "react-dom/client";
import { ApiError, authApi, dashboardApi as api } from "../src/apiV2";
import type {
  CurrentUser,
  NutritionTrendPoint,
  FoodGoals,
} from "../src/accountTypes";
import type { Meal, Snapshot } from "../src/types";
import { worker, subscribe, unsubscribe, request } from "./push";
import "./style.css";

const lang =
  localStorage.getItem("language") ||
  (navigator.language.startsWith("he") ? "he" : "en");
const t = (he: string, en: string) => (lang === "he" ? he : en);
document.documentElement.dir = t("rtl", "ltr");
document.documentElement.lang = lang;
const tabs = t(
  "היום,אוכל,מגמות,בריאות,הגדרות",
  "Today,Food,Trends,Health,Settings",
).split(",");
const paths = [
  "M3 10L12 3L21 10V21H15V14H9V21H3Z",
  "M4 3V10Q8 14 12 10V3M8 3V21M19 21V3Q14 6 15 14H19",
  "M3 18L10 10L14 14L21 5M15 5H21V11",
  "M12 21C-7 9 6 -2 12 6C18 -2 31 9 12 21Z",
  "M3 6H21M3 12H21M3 18H21M8 4V8M16 10V14M8 16V20",
];
const keys = ["caloriesKcal", "proteinG", "carbsG", "fatG", "fiberG"] as const;
const labels = t(
  "קלוריות,חלבון,פחמימות,שומן,סיבים",
  "Calories,Protein,Carbs,Fat,Fiber",
).split(",");
const colors = [
  "var(--accent)",
  "var(--teal)",
  "var(--gold)",
  "var(--pink)",
  "var(--accent)",
];
const round = Math.round;
const standalone = matchMedia("(display-mode: standalone)").matches;
const install = !standalone && (
  <aside>
    {t(
      "להתקנה באייפון, פתחו ב־Safari ובחרו שיתוף ← הוספה למסך הבית.",
      "On iPhone, open in Safari and choose Share → Add to Home Screen.",
    )}
  </aside>
);
const language = (
  <button
    className="quiet"
    onClick={() => {
      localStorage.setItem("language", t("en", "he"));
      location.reload();
    }}
  >
    {t("English", "עברית")}
  </button>
);

function Fields({ values }: { values?: FoodGoals }) {
  return (
    <div className="fields">
      {keys.map((k, i) => (
        <label key={k}>
          {labels[i]} {i ? "(g)" : ""}
          <input
            type="number"
            name={k}
            inputMode="decimal"
            defaultValue={values?.[k]}
            min="0"
            max={i === 0 ? 10000 : i === 4 ? 500 : 2000}
            step={values ? 1 : 0.1}
            required={!!values || !i}
          />
        </label>
      ))}
    </div>
  );
}
function macros(data: FormData) {
  return Object.fromEntries(
    keys.map((k) => [k, Number(data.get(k))]),
  ) as FoodGoals;
}

function Rings({ meals, goals }: { meals: Meal[]; goals: FoodGoals }) {
  const totals = keys.map((k) =>
    round(meals.reduce((a, m) => a + (m[k] || 0), 0)),
  );
  return (
    <section className="hero">
      <div className="rings">
        <svg viewBox="0 0 200 200">
          {keys.slice(0, 4).map((k, i) => {
            const ratio = goals[k] ? Math.min(1, totals[i] / goals[k]) : 0;
            return (
              <g key={k} fill="none" stroke={colors[i]} strokeWidth="9">
                <circle cx="100" cy="100" r={94 - i * 13} opacity=".14" />
                <circle
                  cx="100"
                  cy="100"
                  r={94 - i * 13}
                  pathLength="100"
                  strokeDasharray="100"
                  strokeDashoffset={100 - 100 * ratio}
                  strokeLinecap={ratio ? "round" : "butt"}
                  transform="rotate(-90 100 100)"
                />
              </g>
            );
          })}
        </svg>
        <div>
          <strong>{totals[0]}</strong>kcal
        </div>
      </div>
      <div>
        {keys.map((k, i) => (
          <div className="legend" key={k}>
            <i style={{ background: colors[i] }} />
            {labels[i]}
            <b dir="ltr">
              {totals[i]} / {goals[k] || "–"}
              {i ? " g" : ""}
            </b>
          </div>
        ))}
      </div>
    </section>
  );
}

function Trends({ points }: { points: NutritionTrendPoint[] }) {
  const [index, setIndex] = useState(0);
  const [days, setDays] = useState(7);
  const series = points.slice(-days);
  const metric = keys[index] as keyof NutritionTrendPoint["daily"];
  const values = series.filter((p) => p.hasMeals).map((p) => p.daily[metric]);
  const max = Math.max(1, ...values);
  return (
    <section>
      <div className="row">
        <select value={index} onChange={(e) => setIndex(+e.target.value)}>
          {labels.slice(0, 4).map((s, i) => (
            <option value={i} key={s}>
              {s}
            </option>
          ))}
        </select>
        <select value={days} onChange={(e) => setDays(+e.target.value)}>
          {[7, 14, 30].map((n) => (
            <option key={n} value={n}>
              {n} {t("ימים", "days")}
            </option>
          ))}
        </select>
      </div>
      <h2>
        {t("ממוצע בימי רישום", "Average on logged days")} ·{" "}
        {values.length
          ? round(values.reduce((a, b) => a + b, 0) / values.length)
          : "–"}
      </h2>
      <div className="bars" dir="ltr">
        {series.map((p) => (
          <i
            key={p.date}
            style={{
              height: Math.max(1, (p.daily[metric] * 100) / max) + "%",
              background: p.hasMeals ? colors[index] : "var(--muted)",
            }}
          />
        ))}
      </div>
      {series.reverse().map((p) => (
        <p key={p.date} className="row">
          <span>{p.date}</span>
          <b>{p.hasMeals ? round(p.daily[metric]) : "–"}</b>
        </p>
      ))}
    </section>
  );
}

function App() {
  const [user, setUser] = useState<CurrentUser | null>();
  const [tab, setTab] = useState(0),
    [date, setDate] = useState("");
  const [meals, setMeals] = useState<Meal[]>(),
    [detail, setDetail] = useState<Meal>();
  const [adding, setAdding] = useState(false),
    [error, setError] = useState(""),
    [busy, setBusy] = useState(false);
  const [points, setPoints] = useState<NutritionTrendPoint[]>(),
    [health, setHealth] = useState<Snapshot | null>();
  const [revision, refresh] = useState(0),
    [key, setKey] = useState(""),
    [enabled, setEnabled] = useState(false);
  const [link, setLink] = useState(
    Number(new URLSearchParams(location.search).get("meal")),
  );
  const mealId = useRef("");
  const day = date || user?.currentNutritionDate;
  function fail(e: unknown) {
    if (e instanceof ApiError && e.status === 401) {
      setUser(null);
      setMeals(undefined);
      setPoints(undefined);
      setHealth(undefined);
      setDetail(undefined);
      setAdding(false);
      setDate("");
      setTab(0);
      setEnabled(false);
    }
    setError(
      e instanceof ApiError
        ? e.detail
        : t(
            "הפעולה נכשלה. בדקו חיבור והרשאות ונסו שוב.",
            "Action failed. Check connection and permissions and retry.",
          ),
    );
  }
  async function run(fn: () => Promise<void>) {
    if (busy) return;
    setBusy(true);
    setError("");
    try {
      await fn();
    } catch (e) {
      fail(e);
    } finally {
      setBusy(false);
    }
  }
  useEffect(() => {
    authApi
      .me()
      .then(setUser)
      .catch((e) => {
        if (e.status === 401) setUser(null);
        else fail(e);
      });
    function update() {
      if (!document.hidden) refresh((v) => v + 1);
    }
    function message(e: MessageEvent) {
      if (e.data?.mealId) setLink(e.data.mealId);
      update();
    }
    navigator.serviceWorker?.addEventListener("message", message);
    document.addEventListener("visibilitychange", update);
    const timer = setInterval(update, 60000);
    return () => {
      clearInterval(timer);
      document.removeEventListener("visibilitychange", update);
      navigator.serviceWorker?.removeEventListener("message", message);
    };
  }, []);
  useEffect(() => {
    if (!user || user.mustChangePassword || !day) return;
    let active = true;
    async function load() {
      const current = await authApi.me();
      if (!active) return;
      if (current.id !== user!.id) {
        location.replace("/app/");
        return;
      }
      setUser(current);
      if (current.mustChangePassword) return;
      if (tab <= 1) {
        const data = await api.meals(date || current.currentNutritionDate);
        if (active) setMeals(data.meals);
      }
      if (tab === 2) {
        const data = await api.nutritionTrends(current.currentNutritionDate);
        if (active) setPoints(data.points);
      }
      if (tab === 3) {
        const devices = await api.devices();
        const latest = devices.length
          ? (await api.latest(devices[0].deviceId)).snapshot
          : null;
        if (active) setHealth(latest);
      }
      if (tab === 4) {
        const data = await request<{ key: string }>("web");
        const sub = await (await worker)?.pushManager?.getSubscription();
        if (active) {
          setKey(data.key || "");
          setEnabled(
            !!sub && localStorage.getItem("push-user") === String(current.id),
          );
        }
      }
    }
    load().catch((e) => {
      if (active) fail(e);
    });
    return () => {
      active = false;
    };
  }, [tab, day, user?.id, user?.mustChangePassword, revision]);
  useEffect(() => {
    if (!user || user.mustChangePassword || !link) return;
    let active = true;
    request<Meal>("meals/" + link)
      .then((m) => {
        if (active) {
          setAdding(false);
          setDetail(m);
        }
      })
      .catch(() => {
        if (active) setError(t("הארוחה אינה זמינה", "Meal unavailable"));
      })
      .finally(() => {
        if (active) {
          setLink(0);
          history.replaceState(null, "", "/app/");
        }
      });
    return () => {
      active = false;
    };
  }, [link, user?.id, user?.mustChangePassword]);
  const notice = error && (
    <aside role="alert">
      {error}{" "}
      <button
        onClick={() => {
          setError("");
          if (user === undefined) location.reload();
          else refresh((v) => v + 1);
        }}
      >
        {t("רענון", "Refresh")}
      </button>
    </aside>
  );
  const loading = <p>{t("טוען…", "Loading…")}</p>;
  const logout = (
    <button
      disabled={busy}
      className="quiet"
      onClick={() =>
        run(async () => {
          await authApi.logout();
          localStorage.removeItem("push-user");
          await unsubscribe().catch(() => {});
          location.replace("/app/");
        })
      }
    >
      {t("יציאה מהחשבון", "Sign out")}
    </button>
  );
  if (!user || user.mustChangePassword)
    return (
      <main className="welcome">
        <img width="80" src="/app/icon-192.png" alt="" />
        <h1>Health Hub</h1>
        {notice}
        {user === undefined ? (
          loading
        ) : (
          <form
            onSubmit={(e) => {
              e.preventDefault();
              const d = new FormData(e.currentTarget);
              run(async () => {
                const password = String(d.get("password"));
                setUser(
                  user
                    ? await authApi.changePassword(
                        password,
                        String(d.get("new")),
                      )
                    : await authApi.login(String(d.get("username")), password),
                );
                localStorage.removeItem("push-user");
              });
            }}
          >
            {user ? (
              <h2>{t("החלפת סיסמה זמנית", "Change temporary password")}</h2>
            ) : (
              <label>
                {t("שם משתמש", "Username")}
                <input
                  autoComplete="username"
                  name="username"
                  required
                  autoCapitalize="none"
                />
              </label>
            )}
            <label>
              {t("סיסמה", "Password")}
              <input
                type="password"
                autoComplete="current-password"
                name="password"
                required
              />
            </label>
            {user && (
              <label>
                {t("סיסמה חדשה", "New password")}
                <input
                  type="password"
                  autoComplete="new-password"
                  name="new"
                  required
                />
              </label>
            )}
            <button disabled={busy}>
              {user ? t("שמירה", "Save") : t("כניסה", "Sign in")}
            </button>
          </form>
        )}
        {user && logout}
        {install}
        {language}
      </main>
    );
  const close = () => {
    setDetail(undefined);
    setAdding(false);
    setError("");
  };
  return (
    <main>
      <header className="row">
        <div>
          <small>Health Hub</small>
          <h1>
            {tab === 0 ? t("שלום, ", "Hi, ") + user.displayName : tabs[tab]}
          </h1>
        </div>
        <button
          className="quiet"
          aria-label={t("רענון", "Refresh")}
          onClick={() => refresh((v) => v + 1)}
        >
          ↻
        </button>
      </header>
      {!adding && !detail && notice}
      {tab <= 1 && (
        <>
          {tab === 1 ? (
            <input
              aria-label={tabs[1]}
              type="date"
              value={day}
              max={user.currentNutritionDate}
              onChange={(e) => {
                if (e.target.value && e.target.value !== day) {
                  setMeals(undefined);
                  setDate(e.target.value);
                }
              }}
            />
          ) : (
            <p>
              {new Date(day + "T12:00").toLocaleDateString(lang, {
                weekday: "long",
                month: "long",
                day: "numeric",
              })}
            </p>
          )}
          {meals ? (
            <>
              <Rings meals={meals} goals={user.nutritionGoals} />
              <div className="row">
                <h2>{t("הארוחות שלי", "My meals")}</h2>
                <button
                  onClick={() => {
                    mealId.current = crypto.randomUUID();
                    setAdding(true);
                  }}
                >
                  ＋ {t("ארוחה עכשיו", "Log now")}
                </button>
              </div>
              <section>
                {meals.length ? (
                  meals.map((m) => (
                    <button
                      key={m.id}
                      className="row meal"
                      onClick={() => setDetail(m)}
                    >
                      <div>
                        {m.title}
                        <small>
                          {new Date(m.eatenAt).toLocaleTimeString(lang, {
                            hour: "2-digit",
                            minute: "2-digit",
                          })}
                        </small>
                      </div>
                      <b dir="ltr">{round(m.caloriesKcal)} kcal</b>
                    </button>
                  ))
                ) : (
                  <p>
                    {t(
                      "עדיין אין ארוחות ביום הזה",
                      "No meals logged for this day",
                    )}
                  </p>
                )}
              </section>
            </>
          ) : (
            loading
          )}
          {tab === 0 && install}
        </>
      )}
      {tab === 2 && (points ? <Trends points={points} /> : loading)}
      {tab === 3 &&
        (health === undefined ? (
          loading
        ) : (
          <section>
            {health ? (
              <>
                <small>
                  {new Date(health.capturedAt).toLocaleString(lang)}
                </small>
                {[
                  health.stepsToday,
                  health.distanceKmToday,
                  health.latestHeartRateBpm,
                  health.sleepMinutesLastNight,
                  health.activeCaloriesKcalToday,
                ].map((v, i) => (
                  <p className="row" key={i}>
                    {
                      t(
                        "צעדים,מרחק בק״מ,דופק,שינה בדקות,קלוריות פעילות",
                        "Steps,Distance (km),Heart rate,Sleep (min),Active calories",
                      ).split(",")[i]
                    }
                    <b>{v ?? "–"}</b>
                  </p>
                ))}
              </>
            ) : (
              t(
                "אין נתוני פעילות בחשבון. אפשר להשתמש בכל תכונות התזונה.",
                "No activity data on file. All nutrition features are available.",
              )
            )}
          </section>
        ))}
      {tab === 4 && (
        <>
          <section>
            {user.username} {language}
            {logout}
          </section>
          {install}
          <section>
            <h2>{t("התראות על ארוחות", "New meal notifications")}</h2>
            {!("PushManager" in window && "Notification" in window) ? (
              t(
                "נדרשת תמיכה בהתראות. באייפון פתחו ממסך הבית.",
                "On iPhone open from the Home Screen. Push support required.",
              )
            ) : !key ? (
              t("השרת עדיין לא הוגדר להתראות", "Server push is not configured")
            ) : (
              <button
                disabled={busy}
                onClick={() =>
                  run(async () => {
                    if (enabled) {
                      const identity = localStorage.getItem("web-install");
                      if (identity)
                        await request("web/disable", JSON.parse(identity));
                      await unsubscribe();
                      localStorage.removeItem("push-user");
                    } else {
                      await subscribe(key, lang);
                      localStorage.setItem("push-user", String(user.id));
                    }
                    setEnabled(!enabled);
                  })
                }
              >
                {enabled ? t("כיבוי", "Disable") : t("הפעלה", "Enable")}
              </button>
            )}
          </section>
          <form
            onSubmit={(e) => {
              e.preventDefault();
              const data = new FormData(e.currentTarget);
              run(async () => {
                setUser(await authApi.updateNutritionGoals(macros(data)));
                setTab(0);
              });
            }}
          >
            <h2>{t("יעדים יומיים", "Daily targets")}</h2>
            <Fields values={user.nutritionGoals} />
            <button disabled={busy}>{t("שמירה", "Save")}</button>
          </form>
        </>
      )}
      <nav>
        {tabs.map((s, i) => (
          <button
            key={s}
            aria-current={i === tab ? "page" : undefined}
            onClick={() => {
              setTab(i);
              setDate("");
              setMeals(undefined);
              refresh((v) => v + 1);
              setError("");
              scrollTo(0, 0);
            }}
          >
            <svg viewBox="0 0 24 24">
              <path d={paths[i]} />
            </svg>
            {s}
          </button>
        ))}
      </nav>
      {(adding || detail) && (
        <dialog
          ref={(el) => {
            if (el && !el.open) el.showModal();
          }}
          onCancel={close}
        >
          <button
            className="quiet"
            aria-label={t("סגירה", "Close")}
            onClick={close}
          >
            ×
          </button>
          {notice}
          {detail ? (
            <>
              <h2>{detail.title}</h2>
              <small>{new Date(detail.eatenAt).toLocaleString(lang)}</small>
              <p>{detail.notes}</p>
              {keys.map((k, i) => (
                <p className="row" key={k}>
                  {labels[i]}
                  <b>{detail[k] ?? "–"}</b>
                </p>
              ))}
              <button
                className="quiet"
                disabled={busy}
                onClick={() => {
                  if (confirm(t("למחוק את הארוחה?", "Delete meal?")))
                    run(async () => {
                      await api.deleteMeal(detail.id);
                      close();
                      refresh((v) => v + 1);
                    });
                }}
              >
                {t("מחיקה", "Delete")}
              </button>
            </>
          ) : (
            <form
              onSubmit={(e) => {
                e.preventDefault();
                const d = new FormData(e.currentTarget);
                run(async () => {
                  await api.createMeal({
                    ...macros(d),
                    clientMealId: mealId.current,
                    deviceId: "webapp",
                    timezone: user.serverTimezone,
                    eatenAt: new Date().toISOString(),
                    title: String(d.get("title")).trim(),
                    mealType: "other",
                    notes: String(d.get("notes")),
                  });
                  close();
                  setDate("");
                  setTab(0);
                  refresh((v) => v + 1);
                });
              }}
            >
              <label>
                {t("שם הארוחה", "Meal name")}
                <input name="title" required maxLength={512} />
              </label>
              <Fields />
              <label>
                {t("הערות", "Notes")}
                <input name="notes" />
              </label>
              <button disabled={busy}>{t("הוספה", "Add meal")}</button>
            </form>
          )}
        </dialog>
      )}
    </main>
  );
}
createRoot(document.getElementById("root")!).render(<App />);
