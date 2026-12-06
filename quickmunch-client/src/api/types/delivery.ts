export type VehicleType = 'BICYCLE' | 'MOTORBIKE' | 'SCOOTER' | 'CAR' | 'WALKING';

export type RiderStatus = 'OFFLINE' | 'AVAILABLE' | 'ON_DELIVERY' | 'SUSPENDED';

export type DeliveryStatus =
  | 'PENDING_ASSIGNMENT'
  | 'ASSIGNED'
  | 'ARRIVED_AT_RESTAURANT'
  | 'PICKED_UP'
  | 'IN_TRANSIT'
  | 'DELIVERED'
  | 'CANCELLED';

export interface UpsertRiderProfileRequest {
  fullName: string;
  phoneNumber: string;
  vehicleType: VehicleType;
  vehiclePlateNumber?: string;
}

export interface UpdateRiderLocationRequest {
  latitude: number;
  longitude: number;
  heading?: number;
  speedKmh?: number;
  accuracyMeters?: number;
}

export interface RiderResponse {
  id: number;
  userId: string;
  fullName: string;
  phoneNumber: string;
  vehicleType: VehicleType;
  vehiclePlateNumber: string | null;
  status: RiderStatus;
  verified: boolean;
  currentLatitude: number | null;
  currentLongitude: number | null;
  currentHeading: number | null;
  currentSpeedKmh: number | null;
  lastLocationAt: string | null;
  totalDeliveries: number;
  createdAt: string;
}

export interface DeliveryResponse {
  id: number;
  orderId: number;
  orderNumber: string;
  customerId: string;
  restaurantId: number;
  status: DeliveryStatus;
  riderId: number | null;
  riderName: string | null;
  riderPhone: string | null;
  riderVehicleType: VehicleType | null;
  riderVehiclePlateNumber: string | null;
  pickupAddress: string | null;
  pickupLatitude: number | null;
  pickupLongitude: number | null;
  dropoffAddress: string;
  dropoffCity: string | null;
  dropoffPostalCode: string | null;
  recipientName: string | null;
  recipientPhone: string | null;
  deliveryInstructions: string | null;
  dropoffLatitude: number | null;
  dropoffLongitude: number | null;
  estimatedDistanceKm: number | null;
  estimatedEtaMinutes: number | null;
  assignedAt: string | null;
  pickedUpAt: string | null;
  deliveredAt: string | null;
  cancelledAt: string | null;
  cancellationReason: string | null;
  createdAt: string;
  updatedAt: string;
}

export interface LocationPointDTO {
  latitude: number;
  longitude: number;
  heading: number | null;
  speedKmh: number | null;
  accuracyMeters: number | null;
  recordedAt: string;
}

export interface DeliveryTrackingResponse {
  deliveryId: number;
  orderId: number;
  orderNumber: string;
  status: DeliveryStatus;
  riderId: number | null;
  riderName: string | null;
  riderPhone: string | null;
  riderVehicleType: VehicleType | null;
  riderVehiclePlateNumber: string | null;
  pickupAddress: string | null;
  pickupLatitude: number | null;
  pickupLongitude: number | null;
  dropoffAddress: string;
  dropoffLatitude: number | null;
  dropoffLongitude: number | null;
  currentRiderLocation: LocationPointDTO | null;
  remainingDistanceKm: number | null;
  estimatedEtaMinutes: number | null;
  routeHistory: LocationPointDTO[];
  updatedAt: string | null;
}

export interface LiveTrackingUpdate {
  eventType: string;
  deliveryId: number;
  orderId: number;
  orderNumber: string;
  status: DeliveryStatus;
  riderId: number | null;
  latitude: number | null;
  longitude: number | null;
  heading: number | null;
  speedKmh: number | null;
  accuracyMeters: number | null;
  remainingDistanceKm: number | null;
  estimatedEtaMinutes: number | null;
  timestamp: string;
}
