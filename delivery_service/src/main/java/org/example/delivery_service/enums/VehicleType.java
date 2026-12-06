package org.example.delivery_service.enums;

public enum VehicleType {
    BICYCLE(15.0),
    MOTORBIKE(28.0),
    SCOOTER(22.0),
    CAR(25.0),
    WALKING(5.0);

    private final double averageUrbanSpeedKmh;

    VehicleType(double averageUrbanSpeedKmh) {
        this.averageUrbanSpeedKmh = averageUrbanSpeedKmh;
    }

    public double averageUrbanSpeedKmh() {
        return averageUrbanSpeedKmh;
    }
}
