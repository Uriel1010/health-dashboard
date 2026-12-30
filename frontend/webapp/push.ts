export const worker =
  "serviceWorker" in navigator
    ? navigator.serviceWorker
        .register("/app/sw.js")
        .then(() => navigator.serviceWorker.ready)
        .catch(() => null)
    : Promise.resolve(null);

export async function request<T>(path: string, body?: unknown): Promise<T> {
  const response = await fetch("/api/v1/push/" + path, {
    method: body ? "POST" : "GET",
    cache: "no-store",
    headers: body ? { "Content-Type": "application/json" } : {},
    body: JSON.stringify(body),
  });
  if (!response.ok) throw new Error("Push " + response.status);
  return response.json();
}

export async function subscribe(key: string, lang: string) {
  const granted = await Notification.requestPermission();
  if (granted !== "granted") throw new Error("permission");
  const registration = await worker;
  if (!registration) throw new Error("worker");
  const sub = await registration.pushManager.subscribe({
    userVisibleOnly: true,
    applicationServerKey: Uint8Array.from(
      atob(key.replace(/-/g, "+").replace(/_/g, "/")),
      (c) => c.charCodeAt(0),
    ),
  });
  let identity = localStorage.getItem("web-install");
  if (!identity) {
    identity = JSON.stringify({
      installationId: crypto.randomUUID(),
      installationSecret: crypto.randomUUID() + crypto.randomUUID(),
    });
    localStorage.setItem("web-install", identity);
  }
  try {
    await request("web", {
      ...JSON.parse(identity),
      subscription: sub.toJSON(),
      lang,
    });
  } catch (error) {
    await sub.unsubscribe();
    throw error;
  }
}

export async function unsubscribe() {
  const sub = await (await worker)?.pushManager?.getSubscription();
  if (sub) await sub.unsubscribe();
}
