package com.dropthepack.delivery;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.dropthepack.AbstractIntegrationTest;
import com.dropthepack.TestData;
import com.dropthepack.delivery.internal.app.ChainService;
import com.dropthepack.delivery.internal.app.PartnerLegService;
import com.dropthepack.delivery.internal.app.ShipmentService;
import com.dropthepack.delivery.internal.app.Views;
import com.dropthepack.delivery.internal.domain.Declaration;
import com.dropthepack.delivery.internal.domain.PackageCategory;
import com.dropthepack.delivery.internal.domain.SpeedTier;
import com.dropthepack.shared.geo.LatLng;
import com.dropthepack.shared.web.ApiException;
import com.dropthepack.shared.web.ErrorCode;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;

class RelayChainIntegrationTest extends AbstractIntegrationTest {

    static final LatLng PALAKKAD = new LatLng(10.7867, 76.6548);
    static final LatLng THRISSUR = new LatLng(10.5276, 76.2144);

    @Autowired ShipmentService shipments;
    @Autowired ChainService chain;
    @Autowired PartnerLegService legs;
    @Autowired TestData data;
    @Autowired JdbcTemplate jdbc;

    private static LatLng along(double t) {
        return new LatLng(PALAKKAD.lat() + (THRISSUR.lat() - PALAKKAD.lat()) * t,
                PALAKKAD.lng() + (THRISSUR.lng() - PALAKKAD.lng()) * t);
    }

    private Views.ShipmentDetail published(UUID sender) {
        Instant now = Instant.now();
        var draft = shipments.createDraft(sender, new ShipmentService.DraftInput(SpeedTier.NORMAL,
                new ShipmentService.PlaceInput(PALAKKAD, "12 Fort Road, Palakkad", "Palakkad", "Sender", "+919876500001"),
                new ShipmentService.PlaceInput(THRISSUR, "4 Round North, Thrissur", "Thrissur", "Receiver", "+919876500002"),
                now.plus(Duration.ofMinutes(15)), now.plus(Duration.ofHours(10)),
                List.of(new ShipmentService.ItemInput(PackageCategory.BOOKS, "A box of paperback books", 1500, 300, 200,
                        100, 1, null, false, null))));
        shipments.addPhoto(sender, draft.id(), data.uploadedPhoto(sender, "PACKAGE"));
        shipments.acceptDeclarations(sender, draft.id(), new ShipmentService.DeclarationInput(
                List.of(Declaration.values()), Declaration.CURRENT_TEXT_VERSION), "127.0.0.1");
        return shipments.publish(sender, draft.id());
    }

    private UUID openLeg(UUID shipmentId) {
        return shipments.get(jdbc.queryForObject("SELECT sender_id FROM shipment WHERE id = ?", UUID.class, shipmentId),
                        shipmentId)
                .legs().stream().filter(l -> l.status().equals("OPEN")).findFirst().orElseThrow().segmentId();
    }

    @Test
    void twentyPartnersRaceForOneLegAndExactlyOneWins() throws Exception {
        UUID sender = data.verifiedUser("Race Sender");
        var s = published(sender);
        UUID leg = openLeg(s.id());
        List<UUID[]> partners = new ArrayList<>();
        for (int i = 0; i < 20; i++) {
            partners.add(data.partner("Racer " + i));
        }
        ExecutorService pool = Executors.newFixedThreadPool(20);
        CountDownLatch start = new CountDownLatch(1);
        ConcurrentLinkedQueue<Object> results = new ConcurrentLinkedQueue<>();
        for (UUID[] p : partners) {
            pool.submit(() -> {
                try {
                    start.await();
                    results.add(chain.accept(p[0], leg, new ChainService.AcceptCommand(p[1], null, null, null, null)));
                } catch (ApiException e) {
                    results.add(e.code());
                } catch (Exception e) {
                    results.add(e);
                }
                return null;
            });
        }
        start.countDown();
        pool.shutdown();
        assertThat(pool.awaitTermination(60, TimeUnit.SECONDS)).isTrue();

        assertThat(results).hasSize(20);
        assertThat(results.stream().filter(r -> r instanceof ChainService.AcceptResult)).hasSize(1);
        assertThat(results.stream().filter(r -> r == ErrorCode.LEG_TAKEN)).hasSize(19);
        Integer reserved = jdbc.queryForObject(
                "SELECT count(*) FROM segment WHERE shipment_id = ? AND status = 'RESERVED'", Integer.class, s.id());
        assertThat(reserved).isEqualTo(1);
        assertThat(shipments.get(sender, s.id()).status()).isEqualTo("AWAITING_PAYMENT");
    }

    @Test
    void partialAcceptSplitsTheLegAndTheRestStaysOpen() {
        UUID sender = data.verifiedUser("Split Sender");
        var s = published(sender);
        UUID[] p = data.partner("Splitter");
        var r = chain.accept(p[0], openLeg(s.id()), new ChainService.AcceptCommand(p[1], null, along(0.4), "Relay A", null));
        assertThat(r.wholeLeg()).isFalse();
        assertThat(r.chainComplete()).isFalse();
        var detail = shipments.get(sender, s.id());
        assertThat(detail.legs()).extracting(Views.Leg::status).containsExactly("RESERVED", "OPEN");
        assertThat(detail.legs().get(1).startFraction()).isEqualTo(detail.legs().get(0).endFraction());
        assertThat(detail.legs().get(1).startLabel()).isEqualTo("Relay A");
    }

    @Test
    void thePartnersOwnArrivalTimeShapesTheScheduleButPromisesNothingBeforePickup() {
        UUID sender = data.verifiedUser("Arrival Sender");
        var s = published(sender);
        UUID[] p = data.partner("Punctual");
        UUID leg = openLeg(s.id());
        var estimate = legs.estimate(p[0], leg, p[1], null, null);
        assertThat(estimate.arrivalAt()).isAfter(estimate.startAt().plusSeconds(estimate.travelSeconds() - 1));

        Instant tooSoon = estimate.startAt().plusSeconds(estimate.travelSeconds() / 4);
        assertThatThrownBy(() -> chain.accept(p[0], leg, new ChainService.AcceptCommand(p[1], null, null, null, tooSoon)))
                .isInstanceOf(ApiException.class).hasMessageContaining("sooner than the road allows");

        Instant later = estimate.arrivalAt().plus(Duration.ofHours(1));
        chain.accept(p[0], leg, new ChainService.AcceptCommand(p[1], null, null, null, later));
        var detail = shipments.get(sender, s.id());
        var mine = detail.legs().getFirst();
        assertThat(Duration.between(mine.partnerArrivalAt(), later).abs()).isLessThan(Duration.ofSeconds(5));
        assertThat(mine.plannedEndAt()).isEqualTo(mine.partnerArrivalAt());
        assertThat(mine.partnerPhone()).startsWith("+91");
        assertThat(detail.delivery().estimatedArrivalAt()).isNull();
        assertThat(detail.delivery().transitSeconds()).isGreaterThan(estimate.travelSeconds());

        chain.changeExpectedArrival(p[0], leg, later.plus(Duration.ofMinutes(30)));
        var moved = shipments.get(sender, s.id()).legs().getFirst().partnerArrivalAt();
        assertThat(Duration.between(later, moved).toMinutes()).isBetween(29L, 31L);
    }

    @Test
    void dropPointsFarFromTheRouteOrBackwardsAreRejected() {
        UUID sender = data.verifiedUser("Drop Sender");
        var s = published(sender);
        UUID[] p = data.partner("Wanderer");
        UUID leg = openLeg(s.id());
        LatLng farAway = new LatLng(11.2588, 75.7804);
        assertThatThrownBy(() -> chain.accept(p[0], leg, new ChainService.AcceptCommand(p[1], null, farAway, "Kozhikode", null)))
                .isInstanceOf(ApiException.class)
                .satisfies(e -> assertThat(((ApiException) e).code()).isEqualTo(ErrorCode.DROP_POINT_INVALID));
        assertThatThrownBy(() -> chain.accept(p[0], leg, new ChainService.AcceptCommand(p[1], null, along(0.01), "Too close", null)))
                .isInstanceOf(ApiException.class)
                .satisfies(e -> assertThat(((ApiException) e).code()).isEqualTo(ErrorCode.DROP_POINT_INVALID));
    }

    @Test
    void theOpenBoardShowsEveryNewPackageToEveryPartnerRegardlessOfDistance() {
        UUID sender = data.verifiedUser("Board Sender");
        var s = published(sender);
        UUID[] far = data.partner("Board Far");
        LatLng kozhikode = new LatLng(11.2588, 75.7804);

        var board = legs.board(far[0], kozhikode, null, PartnerLegService.BoardSort.NEWEST, false, 100);
        var mine = board.stream().filter(b -> b.leg().shipmentId().equals(s.id())).findFirst().orElseThrow();
        assertThat(mine.pickupLabel()).isEqualTo("Palakkad");
        assertThat(mine.dropLabel()).isEqualTo("Thrissur");
        assertThat(mine.fitsVehicle()).isTrue();
        assertThat(mine.distanceFromMeM()).isGreaterThan(50_000);
        assertThat(mine.coverPhotoUrl()).isNotBlank();
        assertThat(mine.itemCount()).isEqualTo(1);

        // the far-away partner picks it straight from the board
        chain.accept(far[0], mine.leg().segmentId(), new ChainService.AcceptCommand(far[1], null, null, null, null));
        UUID[] other = data.partner("Board Other");
        assertThat(legs.board(other[0], null, null, PartnerLegService.BoardSort.EARNING, false, 100))
                .noneMatch(b -> b.leg().segmentId().equals(mine.leg().segmentId()));
        // the tier filter narrows the board
        assertThat(legs.board(far[0], null, "QUICK", PartnerLegService.BoardSort.NEWEST, false, 100))
                .allMatch(b -> b.leg().speedTier().equals("QUICK"));
    }

    @Test
    void theFeedShowsLegsNearThePartnerAndHidesDistantOnes() {
        UUID sender = data.verifiedUser("Feed Sender");
        var s = published(sender);
        UUID[] near = data.partner("Near");
        UUID[] far = data.partner("Far");
        assertThat(legs.feed(near[0], PALAKKAD, null)).extracting(Views.FeedItem::shipmentId).contains(s.id());
        assertThat(legs.feed(far[0], new LatLng(9.9312, 76.2673), null)).extracting(Views.FeedItem::shipmentId)
                .doesNotContain(s.id());
        assertThatThrownBy(() -> legs.feed(sender, PALAKKAD, null)).isInstanceOf(ApiException.class);
    }

    @Test
    void aPartnerCannotHoldTwoLegsOfTheSameParcel() {
        UUID sender = data.verifiedUser("Twice Sender");
        var s = published(sender);
        UUID[] p = data.partner("Greedy");
        chain.accept(p[0], openLeg(s.id()), new ChainService.AcceptCommand(p[1], null, along(0.4), "A", null));
        assertThatThrownBy(() -> chain.accept(p[0], openLeg(s.id()), new ChainService.AcceptCommand(p[1], null, null, null, null)))
                .isInstanceOf(ApiException.class)
                .satisfies(e -> assertThat(((ApiException) e).code()).isEqualTo(ErrorCode.ALREADY_IN_CHAIN));
    }

    @Test
    void releasingALegReopensAndMergesTheGap() {
        UUID sender = data.verifiedUser("Release Sender");
        var s = published(sender);
        UUID[] p = data.partner("Quitter");
        var r = chain.accept(p[0], openLeg(s.id()), new ChainService.AcceptCommand(p[1], null, along(0.5), "Half", null));
        chain.partnerCancel(p[0], r.segmentId(), new ChainService.CancelCommand("CHANGE_OF_PLANS", null, false, null));
        var detail = shipments.get(sender, s.id());
        assertThat(detail.legs()).hasSize(1);
        assertThat(detail.legs().getFirst().status()).isEqualTo("OPEN");
        assertThat(detail.legs().getFirst().startFraction()).isEqualTo(0.0);
        assertThat(detail.legs().getFirst().endFraction()).isEqualTo(1.0);
    }
}
