package com.dropthepack.delivery.internal.app;

import com.dropthepack.delivery.internal.domain.Segment;
import com.dropthepack.delivery.internal.domain.Shipment;
import com.dropthepack.delivery.internal.domain.SpeedTier;
import com.dropthepack.shared.config.DtpProperties;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Service;

/**
 * Price = max(min, base + per-km x distance + per-kg x weight) x tier multiplier.
 * The delivery charge is shared by the partners in proportion to the route each covers; the
 * platform fee is added on top. All amounts in paise.
 */
@Service
public class PricingService {

    private final DtpProperties props;

    PricingService(DtpProperties props) {
        this.props = props;
    }

    public Quote quote(int routeDistanceM, int totalWeightG, SpeedTier tier, Duration routeDuration) {
        DtpProperties.Pricing p = props.pricing();
        DtpProperties.TierRules rules = props.matching().forTier(tier.name());
        double km = routeDistanceM / 1000.0;
        double kg = Math.ceil(totalWeightG / 1000.0);
        long raw = p.basePaise() + Math.round(p.perKmPaise() * km) + Math.round(p.perKgPaise() * kg);
        long charge = roundToRupee(Math.round(Math.max(p.minPaise(), raw) * rules.priceMultiplier()));
        long fee = roundToRupee(charge * p.platformFeeBasisPoints() / 10_000);
        Duration transit = Duration.ofSeconds(Math.round(routeDuration.toSeconds() * (1 + rules.scheduleSlack())));
        Map<String, Object> breakdown = new LinkedHashMap<>();
        breakdown.put("distanceKm", Math.round(km * 10) / 10.0);
        breakdown.put("chargeableKg", kg);
        breakdown.put("basePaise", p.basePaise());
        breakdown.put("distancePaise", Math.round(p.perKmPaise() * km));
        breakdown.put("weightPaise", Math.round(p.perKgPaise() * kg));
        breakdown.put("tierMultiplier", rules.priceMultiplier());
        breakdown.put("deliveryChargePaise", charge);
        breakdown.put("platformFeePaise", fee);
        return new Quote(tier, charge, fee, charge + fee, transit, rules.matchingAllowance(), breakdown);
    }

    /** Earning for a leg covering [from, to] of the route; the final leg takes whatever is left so the total is exact. */
    public long legEarning(Shipment shipment, double fromFraction, double toFraction, boolean isFinal,
                           List<Segment> otherCommittedLegs) {
        long charge = shipment.getDeliveryChargePaise();
        if (isFinal) {
            long others = otherCommittedLegs.stream().mapToLong(Segment::getEarningPaise).sum();
            return Math.max(0, charge - others);
        }
        return Math.max(0, Math.round(charge * (toFraction - fromFraction)));
    }

    public long cancelAfterActiveFee() {
        return props.pricing().cancelAfterActiveFeePaise();
    }

    public double returnMultiplier() {
        return props.pricing().returnRewardMultiplier();
    }

    private static long roundToRupee(long paise) {
        return Math.round(paise / 100.0) * 100;
    }

    public record Quote(SpeedTier tier, long deliveryChargePaise, long platformFeePaise, long totalPaise,
                        Duration expectedTransit, Duration matchingAllowance, Map<String, Object> breakdown) {}
}
