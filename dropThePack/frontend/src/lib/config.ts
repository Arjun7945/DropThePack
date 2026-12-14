/** Public, build-time configuration. Nothing here is secret. See .env.example. */
export const config = {
  /** Same-origin: every REST call goes through the /api/v1 proxy route. */
  apiBase: "",
  wsUrl: process.env.NEXT_PUBLIC_WS_URL || "ws://localhost:8080/ws",
  /** Google Maps JavaScript API key (restricted to this site by HTTP referrer). Empty = the keyless MapLibre map. */
  googleMapsKey: process.env.NEXT_PUBLIC_GOOGLE_MAPS_API_KEY || "",
  /** A map id is needed for the pins; DEMO_MAP_ID is Google's id for development. */
  googleMapId: process.env.NEXT_PUBLIC_GOOGLE_MAPS_MAP_ID || "DEMO_MAP_ID",
  mapStyle: process.env.NEXT_PUBLIC_MAP_STYLE_URL || "https://tiles.openfreemap.org/styles/liberty",
  mapStyleDark: process.env.NEXT_PUBLIC_MAP_STYLE_URL_DARK || "https://tiles.openfreemap.org/styles/dark",
  firebase: {
    apiKey: process.env.NEXT_PUBLIC_FIREBASE_API_KEY || "",
    projectId: process.env.NEXT_PUBLIC_FIREBASE_PROJECT_ID || "",
    appId: process.env.NEXT_PUBLIC_FIREBASE_APP_ID || "",
    messagingSenderId: process.env.NEXT_PUBLIC_FIREBASE_SENDER_ID || "",
    vapidKey: process.env.NEXT_PUBLIC_FIREBASE_VAPID_KEY || "",
  },
  appVersion: "web-1.0.0",
} as const;

export const webPushEnabled = Boolean(
  config.firebase.apiKey && config.firebase.projectId && config.firebase.appId && config.firebase.vapidKey,
);
