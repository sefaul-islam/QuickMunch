import React, { useEffect, useState } from 'react';
import { Bike, Phone, RefreshCw, AlertCircle, Navigation } from 'lucide-react';
import { useAuth } from '../../hooks/useAuth';
import { useOrderDeliveryTrackingQuery } from '../../hooks/queries/useDeliveryQueries';
import { subscribeToOrderTrackingStream } from '../../api/deliveries';
import { LiveDeliveryMap } from './LiveDeliveryMap';
import type { DeliveryTrackingResponse, LiveTrackingUpdate } from '../../api/types/delivery';

export interface CustomerOrderTrackerProps {
  orderId: number;
}

export const CustomerOrderTracker: React.FC<CustomerOrderTrackerProps> = ({ orderId }) => {
  const { getAccessToken, isAuthenticated } = useAuth();
  const trackingQuery = useOrderDeliveryTrackingQuery(orderId, true);
  const [liveState, setLiveState] = useState<DeliveryTrackingResponse | null>(null);
  const [isConnected, setIsConnected] = useState(false);

  const tracking = liveState ?? trackingQuery.data ?? null;

  useEffect(() => {
    if (trackingQuery.data && !liveState) {
      setLiveState(trackingQuery.data);
    }
  }, [trackingQuery.data, liveState]);

  useEffect(() => {
    if (!isAuthenticated || !tracking || tracking.status === 'DELIVERED' || tracking.status === 'CANCELLED') {
      return;
    }

    const unsubscribe = subscribeToOrderTrackingStream(orderId, getAccessToken, {
      onConnectionChange: (connected) => setIsConnected(connected),
      onSnapshot: (snapshot) => setLiveState(snapshot),
      onUpdate: (update: LiveTrackingUpdate) => {
        setLiveState((prev) => {
          if (!prev) return prev;
          const nextLocation =
            update.latitude != null && update.longitude != null
              ? {
                  latitude: update.latitude,
                  longitude: update.longitude,
                  heading: update.heading,
                  speedKmh: update.speedKmh,
                  accuracyMeters: update.accuracyMeters,
                  recordedAt: update.timestamp,
                }
              : prev.currentRiderLocation;

          const nextHistory =
            update.eventType === 'LOCATION_UPDATED' && nextLocation
              ? [...prev.routeHistory, nextLocation]
              : prev.routeHistory;

          return {
            ...prev,
            status: update.status,
            currentRiderLocation: nextLocation,
            remainingDistanceKm: update.remainingDistanceKm ?? prev.remainingDistanceKm,
            estimatedEtaMinutes: update.estimatedEtaMinutes ?? prev.estimatedEtaMinutes,
            routeHistory: nextHistory,
            updatedAt: update.timestamp,
          };
        });
      },
    });

    return unsubscribe;
  }, [isAuthenticated, orderId, getAccessToken, tracking?.deliveryId, tracking?.status]);

  if (trackingQuery.isLoading && !tracking) {
    return (
      <div className="p-4 rounded-xl bg-cream-surface/60 border border-cream-border flex items-center gap-2 text-xs text-charcoal-muted">
        <RefreshCw size={13} className="animate-spin text-primary" />
        <span>Loading live delivery map...</span>
      </div>
    );
  }

  if (trackingQuery.isError && !tracking) {
    return (
      <div className="p-3.5 rounded-xl bg-amber-50/70 border border-amber-200 flex items-center gap-2 text-xs text-amber-900">
        <AlertCircle size={14} className="shrink-0" />
        <span>
          {trackingQuery.error.status === 404
            ? 'Dispatch has not been created yet. Live rider tracking begins once the kitchen marks your order Ready.'
            : trackingQuery.error.message}
        </span>
      </div>
    );
  }

  if (!tracking) return null;

  return (
    <div className="space-y-3 pt-2">
      <div className="flex flex-wrap items-center justify-between gap-2 p-3 rounded-xl bg-sage-light/40 border border-sage-deep/20 text-xs">
        <div className="flex items-center gap-2">
          <Bike size={16} className="text-sage-deep" />
          <div>
            <p className="font-bold text-charcoal">
              {tracking.riderName
                ? `${tracking.riderName} (${tracking.riderVehicleType ?? 'Courier'})`
                : 'Awaiting Rider Assignment'}
            </p>
            <p className="text-[11px] text-charcoal-muted">
              Delivery status: <strong className="text-charcoal">{tracking.status.replaceAll('_', ' ')}</strong>
              {tracking.riderVehiclePlateNumber ? ` • Plate ${tracking.riderVehiclePlateNumber}` : ''}
            </p>
          </div>
        </div>

        <div className="flex items-center gap-2">
          {tracking.riderPhone && (
            <a
              href={`tel:${tracking.riderPhone}`}
              className="inline-flex items-center gap-1 px-2.5 py-1 rounded-full bg-white border border-cream-border text-[11px] font-semibold text-charcoal hover:bg-cream-surface"
            >
              <Phone size={11} className="text-primary" />
              <span>{tracking.riderPhone}</span>
            </a>
          )}
          <button
            type="button"
            onClick={() => void trackingQuery.refetch()}
            className="inline-flex items-center gap-1 px-2.5 py-1 rounded-full bg-white border border-cream-border text-[11px] font-semibold text-primary hover:bg-cream-surface cursor-pointer"
          >
            <Navigation size={11} />
            <span>Sync</span>
          </button>
        </div>
      </div>

      <LiveDeliveryMap
        pickupLatitude={tracking.pickupLatitude}
        pickupLongitude={tracking.pickupLongitude}
        pickupLabel={tracking.pickupAddress}
        dropoffLatitude={tracking.dropoffLatitude}
        dropoffLongitude={tracking.dropoffLongitude}
        dropoffLabel={tracking.dropoffAddress}
        riderLocation={tracking.currentRiderLocation}
        routeHistory={tracking.routeHistory}
        remainingDistanceKm={tracking.remainingDistanceKm}
        estimatedEtaMinutes={tracking.estimatedEtaMinutes}
        status={tracking.status}
        isStreamConnected={isConnected}
      />
    </div>
  );
};
