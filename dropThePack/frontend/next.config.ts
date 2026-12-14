import type { NextConfig } from "next";

/**
 * Drop the Pack web app.
 *
 * The browser never talks to the backend directly for REST calls: everything under /api/v1 goes through the
 * proxy route handler in src/app/api/v1/[...path]/route.ts, which reads BACKEND_URL at runtime. That keeps the
 * app same-origin (no CORS, one Docker image for every environment). Live updates use the backend's WebSocket
 * directly (NEXT_PUBLIC_WS_URL), and media files load from the signed URLs the backend hands out.
 */
const nextConfig: NextConfig = {
  output: "standalone",
  reactStrictMode: true,
  poweredByHeader: false,
  logging: {
    // The /api/v1 proxy writes its own JSON line per request, with tokens masked; the dev server's line would
    // repeat it with the full URL (signed media and tracking tokens included).
    incomingRequests: { ignore: [/^\/api\/v1\//] },
  },
  cacheComponents: true,
  partialPrefetching: true,
  turbopack: {
    rules: {
      "*.css": {
        loaders: ["@tailwindcss/turbopack"],
        as: "*.css",
      },
    },
  },
  async headers() {
    return [
      {
        source: "/:path*",
        headers: [
          { key: "X-Content-Type-Options", value: "nosniff" },
          { key: "Referrer-Policy", value: "strict-origin-when-cross-origin" },
          { key: "X-Frame-Options", value: "SAMEORIGIN" },
          { key: "Permissions-Policy", value: "camera=(self), geolocation=(self), microphone=()" },
        ],
      },
    ];
  },
};

export default nextConfig;
