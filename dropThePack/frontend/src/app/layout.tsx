import "@fontsource-variable/bricolage-grotesque";
import "./globals.css";
import { GeistMono } from "geist/font/mono";
import { GeistSans } from "geist/font/sans";
import type { Metadata, Viewport } from "next";
import { Providers } from "@/components/providers/providers";
import { project } from "@/lib/project";
import { themeBootScript } from "@/lib/theme/theme";

export const metadata: Metadata = {
  title: { default: "Drop the Pack — community parcel relay", template: "%s · Drop the Pack" },
  description:
    "Send parcels across town and between cities through verified people already travelling that way. Live tracking, handover codes, photo proof at every step.",
  applicationName: "Drop the Pack",
  authors: [{ name: project.author }],
  icons: { icon: "/icon.svg" },
  openGraph: {
    title: "Drop the Pack",
    description: "Your parcel rides with people already going that way.",
    type: "website",
  },
};

export const viewport: Viewport = {
  themeColor: [
    { media: "(prefers-color-scheme: light)", color: "#f7faf9" },
    { media: "(prefers-color-scheme: dark)", color: "#050908" },
  ],
  width: "device-width",
  initialScale: 1,
  viewportFit: "cover",
};

export default function RootLayout({ children }: LayoutProps<"/">) {
  return (
    <html lang="en" suppressHydrationWarning className={`${GeistSans.variable} ${GeistMono.variable} h-full antialiased`}>
      <head>
        <script dangerouslySetInnerHTML={{ __html: themeBootScript }} />
      </head>
      <body className="min-h-full">
        <Providers>{children}</Providers>
      </body>
    </html>
  );
}
