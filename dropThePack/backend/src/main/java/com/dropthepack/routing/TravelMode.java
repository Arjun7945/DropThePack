package com.dropthepack.routing;

/** Travel modes understood by the Routes API. */
public enum TravelMode {
    DRIVE, TWO_WHEELER, BICYCLE, WALK, TRANSIT;

    /** Maps a vehicle or transport mode name (vehicle.type / partner default mode) to a routing mode. */
    public static TravelMode fromVehicle(String vehicleType) {
        if (vehicleType == null) {
            return DRIVE;
        }
        return switch (vehicleType) {
            case "MOTORBIKE", "SCOOTER" -> TWO_WHEELER;
            case "BICYCLE" -> BICYCLE;
            case "WALK" -> WALK;
            case "BUS", "TRAIN" -> TRANSIT;
            default -> DRIVE;
        };
    }
}
