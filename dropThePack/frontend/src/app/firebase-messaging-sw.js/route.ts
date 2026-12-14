import firebasePkg from "firebase/package.json";
import { config, webPushEnabled } from "@/lib/config";

/**
 * The Firebase Cloud Messaging service worker, served at /firebase-messaging-sw.js with this deployment's
 * public Firebase settings filled in. Shows background alerts and opens the right page on click.
 * Without Firebase settings it is an empty worker that does nothing.
 */
export function GET() {
  const v = firebasePkg.version;
  const body = webPushEnabled
    ? `importScripts("https://www.gstatic.com/firebasejs/${v}/firebase-app-compat.js");
importScripts("https://www.gstatic.com/firebasejs/${v}/firebase-messaging-compat.js");
firebase.initializeApp(${JSON.stringify({
        apiKey: config.firebase.apiKey,
        projectId: config.firebase.projectId,
        appId: config.firebase.appId,
        messagingSenderId: config.firebase.messagingSenderId,
      })});
const messaging = firebase.messaging();
messaging.onBackgroundMessage(function (payload) {
  var n = payload.notification || {};
  var data = payload.data || {};
  self.registration.showNotification(n.title || "Drop the Pack", { body: n.body || "", icon: "/icon.svg", badge: "/icon.svg", data: data });
});
self.addEventListener("notificationclick", function (event) {
  event.notification.close();
  var d = event.notification.data || {};
  var url = d.screen === "LEG" && d.segmentId ? "/deliver/my-legs/" + d.segmentId
    : d.screen === "FEED" ? "/deliver/board"
    : d.screen === "WALLET" ? "/wallet"
    : d.shipmentId ? "/send/" + d.shipmentId : "/inbox";
  event.waitUntil(clients.openWindow(url));
});
`
    : "// Web push is not configured for this deployment.\n";
  return new Response(body, {
    headers: { "Content-Type": "application/javascript; charset=utf-8", "Cache-Control": "no-cache", "Service-Worker-Allowed": "/" },
  });
}
