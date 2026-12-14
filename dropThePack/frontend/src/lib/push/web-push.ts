import { config, webPushEnabled } from "@/lib/config";
import { notificationsApi } from "@/lib/api/endpoints/misc";

const TOKEN_KEY = "dtp.push.token";

/**
 * Optional Firebase Cloud Messaging for web push (alerts while the tab is closed).
 * Without Firebase settings the app still gets every notification live over the WebSocket.
 * Returns true when the browser is registered with the backend for push.
 */
export async function enableWebPush(): Promise<boolean> {
  if (!webPushEnabled || typeof window === "undefined" || !("serviceWorker" in navigator) || !("Notification" in window)) {
    return false;
  }
  const permission = Notification.permission === "default" ? await Notification.requestPermission() : Notification.permission;
  if (permission !== "granted") return false;

  const [{ initializeApp, getApps }, { getMessaging, getToken, isSupported }] = await Promise.all([
    import("firebase/app"),
    import("firebase/messaging"),
  ]);
  if (!(await isSupported())) return false;
  const app =
    getApps()[0] ??
    initializeApp({
      apiKey: config.firebase.apiKey,
      projectId: config.firebase.projectId,
      appId: config.firebase.appId,
      messagingSenderId: config.firebase.messagingSenderId,
    });
  const registration = await navigator.serviceWorker.register("/firebase-messaging-sw.js");
  const token = await getToken(getMessaging(app), {
    vapidKey: config.firebase.vapidKey,
    serviceWorkerRegistration: registration,
  });
  if (!token) return false;
  await notificationsApi.registerDevice(token, config.appVersion);
  localStorage.setItem(TOKEN_KEY, token);
  return true;
}

/** Forgets this browser's push token (on sign out), so the next user of the browser gets no alerts for us. */
export async function disableWebPush(): Promise<void> {
  const token = typeof window === "undefined" ? null : localStorage.getItem(TOKEN_KEY);
  if (!token) return;
  localStorage.removeItem(TOKEN_KEY);
  await notificationsApi.unregisterDevice(token).catch(() => undefined);
}

/** A system notification for a live message while the tab is in the background (needs permission). */
export function showSystemNotification(title: string, body: string, url?: string) {
  if (typeof window === "undefined" || !("Notification" in window) || Notification.permission !== "granted") return;
  if (!document.hidden) return;
  const n = new Notification(title, { body, icon: "/icon.svg", badge: "/icon.svg", tag: url });
  n.onclick = () => {
    window.focus();
    if (url) window.location.assign(url);
    n.close();
  };
}
