self.addEventListener("fetch", (event) => {
  const url = new URL(event.request.url);
  if (
    event.request.mode !== "navigate" ||
    url.origin !== self.location.origin ||
    url.pathname !== "/app/"
  )
    return;
  event.respondWith(
    fetch(event.request).catch(
      () =>
        new Response(
          '<!doctype html><meta charset="utf-8"><meta name="viewport" content="width=device-width, initial-scale=1"><title>Health Hub</title><main style="font:18px system-ui;text-align:center;padding:20vh 1rem"><h1>Health Hub</h1><p dir="rtl">אין חיבור לרשת. בדקו את החיבור ונסו שוב.</p><p>You are offline. Check your connection and try again.</p><a href="">ניסיון חוזר · Retry</a></main>',
          {
            headers: {
              "Content-Type": "text/html; charset=utf-8",
              "Cache-Control": "no-store",
            },
          },
        ),
    ),
  );
});

self.addEventListener("push", (event) => {
  const { mealId, lang } = event.data.json();
  event.waitUntil(
    Promise.all([
      self.registration.showNotification("Health Hub", {
        body: lang === "he" ? "נוספה ארוחה חדשה" : "New meal logged",
        icon: "/app/icon-192.png",
        data: { mealId },
        tag: "meal-" + mealId,
      }),
      self.clients
        .matchAll({ type: "window" })
        .then((list) => list.forEach((c) => c.postMessage("refresh"))),
    ]),
  );
});
self.addEventListener("notificationclick", (event) => {
  event.notification.close();
  const url = "/app/?meal=" + Number(event.notification.data.mealId);
  event.waitUntil(
    self.clients.matchAll({ type: "window" }).then(async (list) => {
      const client = list.find((c) => new URL(c.url).pathname === "/app/");
      if (!client) return self.clients.openWindow(url);
      await client.focus();
      client.postMessage({ mealId: event.notification.data.mealId });
    }),
  );
});
