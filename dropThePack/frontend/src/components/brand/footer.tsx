import { ArrowUpRight, GraduationCap } from "lucide-react";
import Link from "next/link";
import { Logo } from "@/components/brand/logo";
import { project } from "@/lib/project";
import { cn } from "@/lib/utils";

const explore = [
  { href: "#how", label: "How it works" },
  { href: "#board", label: "Open board" },
  { href: "#features", label: "Features" },
  { href: "#people", label: "For you" },
];

const start = [
  { href: "/login?next=/send/new", label: "Send a parcel" },
  { href: "/login?next=/send", label: "Follow my parcels" },
  { href: "/login?next=/deliver", label: "Deliver on my way" },
  { href: "/login", label: "Sign in" },
];

const details = [
  { label: "Name", value: project.author },
  { label: "Register no.", value: project.registerNumber },
  { label: "Batch", value: project.batch },
];

const stack = ["Next.js", "Spring Boot", "PostgreSQL + PostGIS", "Docker"];

const linkStyle = "rounded text-sm text-muted transition hover:text-foreground";

/** The landing page footer: what the app is, where to go, and whose project it is. */
export function Footer() {
  return (
    <footer className="border-t border-border bg-foreground/[0.02]">
      <div className="mx-auto max-w-6xl px-4 sm:px-6">
        <div className="grid grid-cols-2 gap-x-6 gap-y-10 py-14 lg:grid-cols-[1.5fr_0.8fr_0.9fr_1.5fr]">
          <div className="col-span-2 lg:col-span-1">
            <Logo />
            <p className="mt-4 font-display text-lg font-bold leading-snug">Your route. Someone&apos;s delivery. Your extra income.</p>
            <p className="mt-2 max-w-xs text-sm leading-relaxed text-muted">
              A community parcel relay: packages travel with verified people who are already going that way.
            </p>
          </div>

          <nav aria-labelledby="footer-explore">
            <FooterHeading id="footer-explore">Explore</FooterHeading>
            <ul className="mt-4 space-y-3">
              {explore.map((l) => (
                <li key={l.href}>
                  <a href={l.href} className={linkStyle}>
                    {l.label}
                  </a>
                </li>
              ))}
            </ul>
          </nav>

          <nav aria-labelledby="footer-start">
            <FooterHeading id="footer-start">Get started</FooterHeading>
            <ul className="mt-4 space-y-3">
              {start.map((l) => (
                <li key={l.href}>
                  <Link href={l.href} className={linkStyle}>
                    {l.label}
                  </Link>
                </li>
              ))}
            </ul>
          </nav>

          <section aria-labelledby="footer-project" className="glass col-span-2 rounded-3xl p-6 lg:col-span-1">
            <div className="flex items-center gap-2.5">
              <GraduationCap className="size-5 text-brand-600 dark:text-brand-300" aria-hidden />
              <FooterHeading id="footer-project">MCA project by</FooterHeading>
            </div>
            <dl className="mt-4 space-y-3 text-sm">
              {details.map((d) => (
                <div key={d.label} className="flex items-baseline justify-between gap-4">
                  <dt className="shrink-0 text-muted">{d.label}</dt>
                  <dd className="text-right font-semibold">{d.value}</dd>
                </div>
              ))}
            </dl>
          </section>
        </div>

        <div className="flex flex-col gap-4 border-t border-border py-6 text-xs text-muted md:flex-row md:items-center md:justify-between">
          <p>
            © {project.year} {project.author}. Drop the Pack is an academic project.
          </p>
          <p>Built with {stack.join(" · ")}</p>
          <a href={project.repository} target="_blank" rel="noreferrer" className="inline-flex items-center gap-1 font-semibold transition hover:text-foreground">
            Source code on GitHub <ArrowUpRight className="size-3.5" aria-hidden />
          </a>
        </div>
      </div>
    </footer>
  );
}

function FooterHeading({ id, children }: { id: string; children: React.ReactNode }) {
  return (
    <h2 id={id} className="text-sm font-bold">
      {children}
    </h2>
  );
}

/** The small footer under every other screen. */
export function ProjectCredit({ className }: { className?: string }) {
  return (
    <footer className={cn("flex flex-col gap-1 text-xs text-muted sm:flex-row sm:flex-wrap sm:justify-between sm:gap-x-6", className)}>
      <p>
        © {project.year} Drop the Pack · MCA project by <span className="font-semibold text-foreground">{project.author}</span>
      </p>
      <p>
        Register no. {project.registerNumber} · {project.batch}
      </p>
    </footer>
  );
}
