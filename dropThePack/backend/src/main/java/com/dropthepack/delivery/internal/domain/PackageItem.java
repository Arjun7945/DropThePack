package com.dropthepack.delivery.internal.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.util.UUID;

@Entity
@Table(name = "package_item")
public class PackageItem {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "shipment_id", nullable = false)
    private UUID shipmentId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private PackageCategory category;

    @Column(name = "content_brief", nullable = false)
    private String contentBrief;

    @Column(name = "weight_g", nullable = false)
    private int weightG;

    @Column(name = "length_mm", nullable = false)
    private int lengthMm;

    @Column(name = "width_mm", nullable = false)
    private int widthMm;

    @Column(name = "height_mm", nullable = false)
    private int heightMm;

    @Column(nullable = false)
    private short quantity = 1;

    @Column(name = "declared_value_paise")
    private Long declaredValuePaise;

    @Column(nullable = false)
    private boolean fragile;

    @Column(name = "handling_notes")
    private String handlingNotes;

    protected PackageItem() {}

    public PackageItem(UUID shipmentId, PackageCategory category, String contentBrief, int weightG, int lengthMm,
                       int widthMm, int heightMm, int quantity, Long declaredValuePaise, boolean fragile,
                       String handlingNotes) {
        this.shipmentId = shipmentId;
        this.category = category;
        this.contentBrief = contentBrief;
        this.weightG = weightG;
        this.lengthMm = lengthMm;
        this.widthMm = widthMm;
        this.heightMm = heightMm;
        this.quantity = (short) quantity;
        this.declaredValuePaise = declaredValuePaise;
        this.fragile = fragile;
        this.handlingNotes = handlingNotes;
    }

    public PackageItem copyFor(UUID otherShipmentId) {
        return new PackageItem(otherShipmentId, category, contentBrief, weightG, lengthMm, widthMm, heightMm, quantity,
                declaredValuePaise, fragile, handlingNotes);
    }

    public int totalWeightG() { return weightG * quantity; }

    public UUID getId() { return id; }
    public UUID getShipmentId() { return shipmentId; }
    public PackageCategory getCategory() { return category; }
    public String getContentBrief() { return contentBrief; }
    public int getWeightG() { return weightG; }
    public int getLengthMm() { return lengthMm; }
    public int getWidthMm() { return widthMm; }
    public int getHeightMm() { return heightMm; }
    public int getQuantity() { return quantity; }
    public Long getDeclaredValuePaise() { return declaredValuePaise; }
    public boolean isFragile() { return fragile; }
    public String getHandlingNotes() { return handlingNotes; }
}
