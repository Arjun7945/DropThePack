import { Footer } from "@/components/brand/footer";
import { Audiences } from "@/components/landing/audiences";
import { BoardShowcase } from "@/components/landing/board-showcase";
import { CityMarquee, FinalCta } from "@/components/landing/cta-footer";
import { Features } from "@/components/landing/features";
import { Hero } from "@/components/landing/hero";
import { LandingNav } from "@/components/landing/landing-nav";
import { RelayStory } from "@/components/landing/relay-story";
import { Stats } from "@/components/landing/stats";
import { SmoothScroll } from "@/components/motion/smooth-scroll";

export default function LandingPage() {
  return (
    <>
      <SmoothScroll />
      <LandingNav />
      <main className="overflow-x-clip">
        <Hero />
        <CityMarquee />
        <RelayStory />
        <BoardShowcase />
        <Features />
        <Stats />
        <Audiences />
        <FinalCta />
      </main>
      <Footer />
    </>
  );
}
