/**
 * The delivery core: shipments, the progressive relay chain (segments), corridor matching,
 * segment locking, scheduling, custody handovers, cancellation, replacement and returns.
 * Other modules use {@link com.dropthepack.delivery.DeliveryFacade} and listen to {@link com.dropthepack.delivery.DeliveryEvents}.
 */
@org.springframework.modulith.ApplicationModule(displayName = "Delivery")
package com.dropthepack.delivery;
