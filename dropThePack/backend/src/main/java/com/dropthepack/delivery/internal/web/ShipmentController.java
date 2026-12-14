package com.dropthepack.delivery.internal.web;

import com.dropthepack.delivery.internal.app.ChainService;
import com.dropthepack.delivery.internal.app.ReturnService;
import com.dropthepack.delivery.internal.app.ShipmentService;
import com.dropthepack.delivery.internal.app.Views;
import com.dropthepack.delivery.internal.domain.Declaration;
import com.dropthepack.shared.idempotency.IdempotencyService;
import com.dropthepack.shared.security.CurrentUser;
import com.dropthepack.shared.web.PageResponse;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Sender API: create, price, publish, follow and cancel shipments. */
@RestController
@RequestMapping("/api/v1/shipments")
class ShipmentController {

    private final ShipmentService shipments;
    private final ChainService chain;
    private final IdempotencyService idempotency;

    ShipmentController(ShipmentService shipments, ChainService chain, IdempotencyService idempotency) {
        this.shipments = shipments;
        this.chain = chain;
        this.idempotency = idempotency;
    }

    record PhotoRequest(@NotNull UUID mediaId) {}

    record ReasonRequest(@Size(max = 500) String reason) {}

    record DeclarationText(String version, List<DeclarationItem> items) {}

    record DeclarationItem(String code, String text) {}

    @PostMapping("/quote")
    ShipmentService.QuoteResult quote(@Valid @RequestBody ShipmentService.QuoteInput req) {
        return shipments.quote(req);
    }

    /** The declaration wording the app must show before the sender accepts it. */
    @GetMapping("/declarations")
    DeclarationText declarations() {
        return new DeclarationText(Declaration.CURRENT_TEXT_VERSION, List.of(
                new DeclarationItem(Declaration.NO_ILLEGAL_ITEMS.name(),
                        "I confirm this parcel contains no illegal, dangerous, restricted or prohibited items "
                                + "(including drugs, weapons, explosives, flammables, cash, jewellery or live animals)."),
                new DeclarationItem(Declaration.NO_ID_OR_CRITICAL_DOCS.name(),
                        "I confirm this parcel contains no identity documents (Aadhaar, PAN, passport, licence) "
                                + "or critical original documents, and I accept responsibility for its contents.")));
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    Views.ShipmentDetail create(@Valid @RequestBody ShipmentService.DraftInput req,
                                @RequestHeader(value = "Idempotency-Key", required = false) String key) {
        UUID me = CurrentUser.id();
        return idempotency.execute(me, key, "shipment.create", Views.ShipmentDetail.class,
                () -> shipments.createDraft(me, req));
    }

    @PutMapping("/{id}")
    Views.ShipmentDetail update(@PathVariable UUID id, @Valid @RequestBody ShipmentService.DraftInput req) {
        return shipments.updateDraft(CurrentUser.id(), id, req);
    }

    @PostMapping("/{id}/photos")
    Views.ShipmentDetail addPhoto(@PathVariable UUID id, @Valid @RequestBody PhotoRequest req) {
        return shipments.addPhoto(CurrentUser.id(), id, req.mediaId());
    }

    @DeleteMapping("/{id}/photos/{mediaId}")
    Views.ShipmentDetail removePhoto(@PathVariable UUID id, @PathVariable UUID mediaId) {
        return shipments.removePhoto(CurrentUser.id(), id, mediaId);
    }

    @PostMapping("/{id}/declarations")
    Views.ShipmentDetail acceptDeclarations(@PathVariable UUID id, @Valid @RequestBody ShipmentService.DeclarationInput req,
                                            HttpServletRequest http) {
        return shipments.acceptDeclarations(CurrentUser.id(), id, req, http.getRemoteAddr());
    }

    @PostMapping("/{id}/publish")
    Views.ShipmentDetail publish(@PathVariable UUID id) {
        return shipments.publish(CurrentUser.id(), id);
    }

    @PostMapping("/{id}/cancel")
    ShipmentService.CancelResult cancel(@PathVariable UUID id, @Valid @RequestBody(required = false) ReasonRequest req) {
        return shipments.cancel(CurrentUser.id(), id, req == null ? null : req.reason());
    }

    @GetMapping
    PageResponse<Views.ShipmentSummary> list(@RequestParam(defaultValue = "all") String scope,
                                             @RequestParam(defaultValue = "0") int page,
                                             @RequestParam(defaultValue = "20") int size) {
        return shipments.list(CurrentUser.id(), scope, page, size);
    }

    @GetMapping("/{id}")
    Views.ShipmentDetail get(@PathVariable UUID id) {
        return shipments.get(CurrentUser.id(), id);
    }

    @GetMapping("/{id}/timeline")
    List<Views.TimelineEntry> timeline(@PathVariable UUID id) {
        return shipments.timeline(CurrentUser.id(), id);
    }

    /** The sender is not comfortable with a partner: release them before they collect the parcel. */
    @PostMapping("/{id}/legs/{segmentId}/change-partner")
    Views.ShipmentDetail changePartner(@PathVariable UUID id, @PathVariable UUID segmentId,
                                       @Valid @RequestBody(required = false) ReasonRequest req) {
        UUID me = CurrentUser.id();
        chain.senderChangePartner(me, id, segmentId, req == null ? null : req.reason());
        return shipments.get(me, id);
    }

    @GetMapping("/{id}/return-quote")
    ReturnService.ReturnQuote returnQuote(@PathVariable UUID id) {
        return shipments.returnQuote(CurrentUser.id(), id);
    }
}
