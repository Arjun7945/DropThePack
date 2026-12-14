package com.dropthepack.partner;

import java.util.UUID;

public record VehicleView(UUID id, UUID partnerId, String type, String name, String regNumber, String color,
                          boolean verified, boolean active) {}
