import React, { useEffect, useMemo, useRef, useState } from 'react';
import { useNavigate } from 'react-router-dom';
import {
  Bike,
  Navigation,
  MapPin,
  Repeat,
  CheckCircle2,
  Power,
  Radio,
  Play,
  Square,
  PackageCheck,
  AlertCircle,
  RefreshCw,
  Edit3,
} from 'lucide-react';
import { useAuth } from '../hooks/useAuth';
import {
  useAcceptDeliveryMutation,
  useAvailableDeliveriesQuery,
  useMyRiderDeliveriesQuery,
  useMyRiderProfileQuery,
  useOrderDeliveryTrackingQuery,
  useUpdateDeliveryStatusMutation,
  useUpdateRiderLocationMutation,
  useUpdateRiderShiftMutation,
  useUpsertRiderProfileMutation,
} from '../hooks/queries/useDeliveryQueries';
import { LiveDeliveryMap } from '../components/delivery/LiveDeliveryMap';
import { Button } from '../components/ui/Button';
import { Input } from '../components/ui/Input';
import { ApiError } from '../api/apiError';
import type { DeliveryStatus, VehicleType } from '../api/types/delivery';

const VEHICLE_OPTIONS: { value: VehicleType; label: string }[] = [
  { value: 'MOTORBIKE', label: 'Motorbike' },
  { value: 'BICYCLE', label: 'Bicycle' },
  { value: 'SCOOTER', label: 'Scooter' },
  { value: 'CAR', label: 'Car' },
  { value: 'WALKING', label: 'Walking' },
];

export const DeliveryDashboardPage: React.FC = () => {
  const { user, appRoles } = useAuth();
  const navigate = useNavigate();

  const riderProfileQuery = useMyRiderProfileQuery();
  const rider = riderProfileQuery.data ?? null;
  const needsProfileSetup = riderProfileQuery.isError && riderProfileQuery.error.status === 404;

  const availableDeliveriesQuery = useAvailableDeliveriesQuery(Boolean(rider));
  const myDeliveriesQuery = useMyRiderDeliveriesQuery(Boolean(rider));

  const upsertProfileMutation = useUpsertRiderProfileMutation();
  const updateShiftMutation = useUpdateRiderShiftMutation();
  const updateLocationMutation = useUpdateRiderLocationMutation();
  const acceptDeliveryMutation = useAcceptDeliveryMutation();
  const updateDeliveryStatusMutation = useUpdateDeliveryStatusMutation();

  const [editingProfile, setEditingProfile] = useState(false);
  const [fullName, setFullName] = useState(
    user ? [user.firstName, user.lastName].filter(Boolean).join(' ') : '',
  );
  const [phoneNumber, setPhoneNumber] = useState(user?.phoneNumber ?? '');
  const [vehicleType, setVehicleType] = useState<VehicleType>('MOTORBIKE');
  const [vehiclePlateNumber, setVehiclePlateNumber] = useState('');
  const [feedbackError, setFeedbackError] = useState<string | null>(null);

  const [isGpsSharing, setIsGpsSharing] = useState(false);
  const [isSimulatingRoute, setIsSimulatingRoute] = useState(false);
  const geoWatchIdRef = useRef<number | null>(null);
  const simTimerRef = useRef<ReturnType<typeof setInterval> | null>(null);

  const myDeliveries = myDeliveriesQuery.data ?? [];
  const activeDelivery = useMemo(
    () => myDeliveries.find((d) => !['DELIVERED', 'CANCELLED'].includes(d.status)) ?? null,
    [myDeliveries],
  );
  const completedDeliveries = useMemo(
    () => myDeliveries.filter((d) => d.status === 'DELIVERED'),
    [myDeliveries],
  );
  const availableDeliveries = availableDeliveriesQuery.data ?? [];

  const activeTrackingQuery = useOrderDeliveryTrackingQuery(
    activeDelivery?.orderId ?? null,
    Boolean(activeDelivery),
  );

  useEffect(() => {
    if (rider && !editingProfile) {
      setFullName(rider.fullName);
      setPhoneNumber(rider.phoneNumber);
      setVehicleType(rider.vehicleType);
      setVehiclePlateNumber(rider.vehiclePlateNumber ?? '');
    }
  }, [rider, editingProfile]);

  useEffect(() => {
    return () => {
      if (geoWatchIdRef.current !== null && typeof navigator !== 'undefined' && navigator.geolocation) {
        navigator.geolocation.clearWatch(geoWatchIdRef.current);
      }
      if (simTimerRef.current !== null) {
        clearInterval(simTimerRef.current);
      }
    };
  }, []);

  const displayName =
    rider?.fullName ||
    (user ? [user.firstName, user.lastName].filter(Boolean).join(' ') || user.email : 'Courier Partner');

  const handleSaveProfile = async (e: React.FormEvent) => {
    e.preventDefault();
    setFeedbackError(null);
    try {
      await upsertProfileMutation.mutateAsync({
        fullName: fullName.trim(),
        phoneNumber: phoneNumber.trim(),
        vehicleType,
        vehiclePlateNumber: vehiclePlateNumber.trim() || undefined,
      });
      setEditingProfile(false);
    } catch (err) {
      setFeedbackError(err instanceof ApiError ? err.message : 'Unable to save rider profile.');
    }
  };

  const handleToggleShift = async () => {
    if (!rider) return;
    setFeedbackError(null);
    const nextStatus = rider.status === 'AVAILABLE' ? 'OFFLINE' : 'AVAILABLE';
    try {
      await updateShiftMutation.mutateAsync(nextStatus);
    } catch (err) {
      setFeedbackError(err instanceof ApiError ? err.message : 'Unable to update shift status.');
    }
  };

  const handleToggleBrowserGps = () => {
    setFeedbackError(null);
    if (isGpsSharing) {
      if (geoWatchIdRef.current !== null && navigator.geolocation) {
        navigator.geolocation.clearWatch(geoWatchIdRef.current);
        geoWatchIdRef.current = null;
      }
      setIsGpsSharing(false);
      return;
    }

    if (typeof navigator === 'undefined' || !navigator.geolocation) {
      setFeedbackError('Browser Geolocation API is not available on this device. Use Simulate GPS instead.');
      return;
    }

    setIsGpsSharing(true);
    geoWatchIdRef.current = navigator.geolocation.watchPosition(
      (pos) => {
        const speedKmh = pos.coords.speed != null && pos.coords.speed >= 0
          ? Number((pos.coords.speed * 3.6).toFixed(1))
          : undefined;
        const heading = pos.coords.heading != null && pos.coords.heading >= 0
          ? Number(pos.coords.heading.toFixed(1))
          : undefined;
        void updateLocationMutation.mutateAsync({
          latitude: Number(pos.coords.latitude.toFixed(7)),
          longitude: Number(pos.coords.longitude.toFixed(7)),
          heading,
          speedKmh,
          accuracyMeters: Number(pos.coords.accuracy.toFixed(1)),
        });
      },
      (err) => {
        setFeedbackError(`GPS error: ${err.message}`);
        setIsGpsSharing(false);
      },
      { enableHighAccuracy: true, maximumAge: 3000, timeout: 10000 },
    );
  };

  const handleToggleSimulatedRoute = () => {
    setFeedbackError(null);
    if (isSimulatingRoute) {
      if (simTimerRef.current !== null) {
        clearInterval(simTimerRef.current);
        simTimerRef.current = null;
      }
      setIsSimulatingRoute(false);
      return;
    }

    const startLat = Number(activeDelivery?.pickupLatitude ?? rider?.currentLatitude ?? 23.7925);
    const startLng = Number(activeDelivery?.pickupLongitude ?? rider?.currentLongitude ?? 90.4078);
    const endLat = Number(activeDelivery?.dropoffLatitude ?? 23.7465);
    const endLng = Number(activeDelivery?.dropoffLongitude ?? 90.3760);
    const totalSteps = 10;
    let step = 0;

    setIsSimulatingRoute(true);
    const pushStep = () => {
      const ratio = Math.min(1, step / totalSteps);
      const lat = Number((startLat + (endLat - startLat) * ratio).toFixed(7));
      const lng = Number((startLng + (endLng - startLng) * ratio).toFixed(7));
      void updateLocationMutation.mutateAsync({
        latitude: lat,
        longitude: lng,
        speedKmh: 24.5,
        accuracyMeters: 8.0,
      });
      step += 1;
      if (step > totalSteps && simTimerRef.current !== null) {
        clearInterval(simTimerRef.current);
        simTimerRef.current = null;
        setIsSimulatingRoute(false);
      }
    };

    pushStep();
    simTimerRef.current = setInterval(pushStep, 2000);
  };

  const handleAcceptDelivery = async (deliveryId: number) => {
    setFeedbackError(null);
    try {
      await acceptDeliveryMutation.mutateAsync(deliveryId);
    } catch (err) {
      setFeedbackError(err instanceof ApiError ? err.message : 'Unable to accept this delivery.');
    }
  };

  const handleDeliveryTransition = async (deliveryId: number, status: DeliveryStatus) => {
    setFeedbackError(null);
    try {
      await updateDeliveryStatusMutation.mutateAsync({ deliveryId, status });
      if (status === 'DELIVERED' && simTimerRef.current !== null) {
        clearInterval(simTimerRef.current);
        simTimerRef.current = null;
        setIsSimulatingRoute(false);
      }
    } catch (err) {
      setFeedbackError(err instanceof ApiError ? err.message : 'Unable to update delivery status.');
    }
  };

  return (
    <div className="py-8 sm:py-12 max-w-5xl mx-auto px-4 sm:px-6 lg:px-8 space-y-8">
      {/* Header Profile Title */}
      <div className="flex flex-col sm:flex-row sm:items-center justify-between gap-4 border-b border-cream-border/80 pb-6">
        <div className="flex items-center gap-4">
          <div className="w-16 h-16 rounded-2xl bg-sage-deep text-cream flex items-center justify-center font-serif text-2xl font-bold shadow-warm">
            <Bike size={28} />
          </div>
          <div>
            <div className="flex items-center gap-2 flex-wrap">
              <span className="px-2.5 py-0.5 rounded-full bg-sage-light text-sage-deep text-[11px] font-bold tracking-wide uppercase">
                Delivery Partner
              </span>
              {rider && (
                <span
                  className={`px-2.5 py-0.5 rounded-full text-[11px] font-bold border ${
                    rider.status === 'AVAILABLE'
                      ? 'bg-emerald-50 text-emerald-800 border-emerald-200'
                      : rider.status === 'ON_DELIVERY'
                        ? 'bg-amber-50 text-amber-800 border-amber-200'
                        : 'bg-cream-surface text-charcoal-muted border-cream-border'
                  }`}
                >
                  {rider.status.replace('_', ' ')}
                </span>
              )}
            </div>
            <h1 className="font-serif text-2xl sm:text-4xl font-bold text-charcoal tracking-tight">
              Delivery Dispatch Hub
            </h1>
            <p className="text-xs sm:text-sm text-charcoal-muted">
              Active courier account: <strong className="text-charcoal">{displayName}</strong>
              {rider ? ` • ${rider.vehicleType} • ${rider.totalDeliveries} completed` : ''}
            </p>
          </div>
        </div>

        <div className="flex items-center gap-2 flex-wrap shrink-0">
          {rider && rider.status !== 'ON_DELIVERY' && (
            <Button
              type="button"
              variant={rider.status === 'AVAILABLE' ? 'outline' : 'primary'}
              size="sm"
              pill
              isLoading={updateShiftMutation.isPending}
              leftIcon={<Power size={14} />}
              onClick={() => void handleToggleShift()}
            >
              {rider.status === 'AVAILABLE' ? 'Go Offline' : 'Go Online'}
            </Button>
          )}

          {rider && (
            <Button
              type="button"
              variant="ghost"
              size="sm"
              leftIcon={<Edit3 size={13} />}
              onClick={() => setEditingProfile((prev) => !prev)}
            >
              Profile
            </Button>
          )}

          {appRoles.length > 1 && (
            <button
              type="button"
              onClick={() => navigate('/select-role')}
              className="inline-flex items-center gap-1.5 px-4 py-2 rounded-full text-xs font-semibold bg-white hover:bg-cream-surface text-charcoal border border-cream-border transition-all cursor-pointer shadow-warm-sm"
            >
              <Repeat size={13} className="text-terracotta" />
              <span>Switch Role</span>
            </button>
          )}
        </div>
      </div>

      {feedbackError && (
        <div
          role="alert"
          className="p-3.5 rounded-xl bg-rose-50 border border-rose-200 flex items-center gap-2 text-xs text-rose-700"
        >
          <AlertCircle size={15} className="shrink-0" />
          <span>{feedbackError}</span>
        </div>
      )}

      {/* Rider Profile Setup / Edit Form */}
      {(needsProfileSetup || editingProfile) && (
        <form
          onSubmit={handleSaveProfile}
          className="bg-white rounded-2xl border border-cream-border p-6 shadow-warm-sm space-y-4"
        >
          <div>
            <h2 className="font-serif text-xl font-bold text-charcoal">
              {rider ? 'Update Courier Profile' : 'Register Your Courier Profile'}
            </h2>
            <p className="text-xs text-charcoal-muted mt-0.5">
              Set your vehicle and contact details to start accepting deliveries and broadcasting GPS location.
            </p>
          </div>

          <div className="grid grid-cols-1 sm:grid-cols-2 gap-4">
            <div>
              <label htmlFor="rider-full-name" className="text-xs font-semibold text-charcoal block mb-1">
                Full Name *
              </label>
              <Input
                id="rider-full-name"
                value={fullName}
                onChange={(e) => setFullName(e.target.value)}
                required
              />
            </div>

            <div>
              <label htmlFor="rider-phone" className="text-xs font-semibold text-charcoal block mb-1">
                Phone Number *
              </label>
              <Input
                id="rider-phone"
                value={phoneNumber}
                onChange={(e) => setPhoneNumber(e.target.value)}
                required
              />
            </div>

            <div>
              <label htmlFor="rider-vehicle" className="text-xs font-semibold text-charcoal block mb-1">
                Vehicle Type *
              </label>
              <select
                id="rider-vehicle"
                value={vehicleType}
                onChange={(e) => setVehicleType(e.target.value as VehicleType)}
                className="w-full h-10 rounded-lg border border-cream-border bg-cream-card px-3 text-sm text-charcoal"
              >
                {VEHICLE_OPTIONS.map((opt) => (
                  <option key={opt.value} value={opt.value}>
                    {opt.label}
                  </option>
                ))}
              </select>
            </div>

            <div>
              <label htmlFor="rider-plate" className="text-xs font-semibold text-charcoal block mb-1">
                Vehicle Plate (optional)
              </label>
              <Input
                id="rider-plate"
                value={vehiclePlateNumber}
                onChange={(e) => setVehiclePlateNumber(e.target.value)}
                placeholder="DHAKA-METRO-1234"
              />
            </div>
          </div>

          <div className="flex justify-end gap-2">
            {rider && (
              <Button type="button" variant="ghost" size="sm" onClick={() => setEditingProfile(false)}>
                Cancel
              </Button>
            )}
            <Button type="submit" variant="primary" size="sm" isLoading={upsertProfileMutation.isPending}>
              Save Rider Profile
            </Button>
          </div>
        </form>
      )}

      {/* GPS Controls Banner */}
      {rider && (
        <div className="p-4 bg-white rounded-2xl border border-cream-border shadow-warm-sm flex flex-col sm:flex-row sm:items-center justify-between gap-4">
          <div className="space-y-0.5 text-xs">
            <p className="font-semibold text-charcoal flex items-center gap-1.5">
              <Radio
                size={14}
                className={isGpsSharing || isSimulatingRoute ? 'text-emerald-600 animate-pulse' : 'text-sage-deep'}
              />
              <span>Real-Time GPS Telemetry</span>
            </p>
            <p className="text-charcoal-muted font-mono text-[11px]">
              {rider.currentLatitude != null && rider.currentLongitude != null
                ? `Last GPS: ${Number(rider.currentLatitude).toFixed(5)}, ${Number(rider.currentLongitude).toFixed(5)}`
                : 'No GPS ping sent yet — start GPS or simulate a route to appear in nearby dispatch.'}
            </p>
          </div>

          <div className="flex items-center gap-2 flex-wrap">
            <Button
              type="button"
              variant={isGpsSharing ? 'outline' : 'secondary'}
              size="sm"
              leftIcon={isGpsSharing ? <Square size={13} /> : <Navigation size={13} />}
              onClick={handleToggleBrowserGps}
            >
              {isGpsSharing ? 'Stop Live GPS' : 'Start Live GPS'}
            </Button>
            <Button
              type="button"
              variant={isSimulatingRoute ? 'outline' : 'primary'}
              size="sm"
              leftIcon={isSimulatingRoute ? <Square size={13} /> : <Play size={13} />}
              onClick={handleToggleSimulatedRoute}
            >
              {isSimulatingRoute ? 'Stop Simulation' : 'Simulate GPS Route'}
            </Button>
          </div>
        </div>
      )}

      {/* Active Delivery Mission + Live Route Map */}
      {activeDelivery && (
        <div className="bg-white rounded-2xl border-2 border-primary/20 p-6 shadow-editorial space-y-5">
          <div className="flex flex-wrap items-center justify-between gap-3 border-b border-cream-border/70 pb-4">
            <div>
              <span className="text-[10px] font-bold uppercase tracking-wider text-primary bg-primary-surface px-2.5 py-0.5 rounded-full">
                Active Delivery
              </span>
              <h2 className="font-serif text-xl font-bold text-charcoal mt-1">
                Order #{activeDelivery.orderNumber}
              </h2>
              <p className="text-xs text-charcoal-muted">
                Status: <strong className="text-charcoal">{activeDelivery.status.replaceAll('_', ' ')}</strong>
                {activeDelivery.recipientName ? ` • Recipient: ${activeDelivery.recipientName}` : ''}
                {activeDelivery.recipientPhone ? ` (${activeDelivery.recipientPhone})` : ''}
              </p>
            </div>

            <div className="flex flex-wrap items-center gap-2">
              {activeDelivery.status === 'ASSIGNED' && (
                <>
                  <Button
                    type="button"
                    variant="secondary"
                    size="sm"
                    isLoading={updateDeliveryStatusMutation.isPending}
                    onClick={() => void handleDeliveryTransition(activeDelivery.id, 'ARRIVED_AT_RESTAURANT')}
                  >
                    Arrived at Kitchen
                  </Button>
                  <Button
                    type="button"
                    variant="primary"
                    size="sm"
                    isLoading={updateDeliveryStatusMutation.isPending}
                    leftIcon={<PackageCheck size={14} />}
                    onClick={() => void handleDeliveryTransition(activeDelivery.id, 'PICKED_UP')}
                  >
                    Confirm Pickup
                  </Button>
                </>
              )}

              {activeDelivery.status === 'ARRIVED_AT_RESTAURANT' && (
                <Button
                  type="button"
                  variant="primary"
                  size="sm"
                  isLoading={updateDeliveryStatusMutation.isPending}
                  leftIcon={<PackageCheck size={14} />}
                  onClick={() => void handleDeliveryTransition(activeDelivery.id, 'PICKED_UP')}
                >
                  Confirm Pickup
                </Button>
              )}

              {activeDelivery.status === 'PICKED_UP' && (
                <>
                  <Button
                    type="button"
                    variant="secondary"
                    size="sm"
                    isLoading={updateDeliveryStatusMutation.isPending}
                    onClick={() => void handleDeliveryTransition(activeDelivery.id, 'IN_TRANSIT')}
                  >
                    In Transit
                  </Button>
                  <Button
                    type="button"
                    variant="primary"
                    size="sm"
                    isLoading={updateDeliveryStatusMutation.isPending}
                    leftIcon={<CheckCircle2 size={14} />}
                    onClick={() => void handleDeliveryTransition(activeDelivery.id, 'DELIVERED')}
                  >
                    Mark Delivered
                  </Button>
                </>
              )}

              {activeDelivery.status === 'IN_TRANSIT' && (
                <Button
                  type="button"
                  variant="primary"
                  size="sm"
                  isLoading={updateDeliveryStatusMutation.isPending}
                  leftIcon={<CheckCircle2 size={14} />}
                  onClick={() => void handleDeliveryTransition(activeDelivery.id, 'DELIVERED')}
                >
                  Mark Delivered
                </Button>
              )}
            </div>
          </div>

          <LiveDeliveryMap
            pickupLatitude={activeTrackingQuery.data?.pickupLatitude ?? activeDelivery.pickupLatitude}
            pickupLongitude={activeTrackingQuery.data?.pickupLongitude ?? activeDelivery.pickupLongitude}
            pickupLabel={activeDelivery.pickupAddress}
            dropoffLatitude={activeTrackingQuery.data?.dropoffLatitude ?? activeDelivery.dropoffLatitude}
            dropoffLongitude={activeTrackingQuery.data?.dropoffLongitude ?? activeDelivery.dropoffLongitude}
            dropoffLabel={activeDelivery.dropoffAddress}
            riderLocation={
              activeTrackingQuery.data?.currentRiderLocation ??
              (rider?.currentLatitude != null && rider.currentLongitude != null
                ? {
                    latitude: rider.currentLatitude,
                    longitude: rider.currentLongitude,
                    heading: rider.currentHeading,
                    speedKmh: rider.currentSpeedKmh,
                    accuracyMeters: null,
                    recordedAt: rider.lastLocationAt ?? new Date().toISOString(),
                  }
                : null)
            }
            routeHistory={activeTrackingQuery.data?.routeHistory ?? []}
            remainingDistanceKm={
              activeTrackingQuery.data?.remainingDistanceKm ?? activeDelivery.estimatedDistanceKm
            }
            estimatedEtaMinutes={
              activeTrackingQuery.data?.estimatedEtaMinutes ?? activeDelivery.estimatedEtaMinutes
            }
            status={activeDelivery.status}
            isStreamConnected={isGpsSharing || isSimulatingRoute}
          />
        </div>
      )}

      {/* Operational Modules: Available Dispatches + Fulfillment History */}
      <div className="grid grid-cols-1 md:grid-cols-2 gap-6">
        {/* Available Dispatches */}
        <div className="bg-white rounded-2xl border border-cream-border p-6 shadow-warm-sm space-y-4">
          <div className="flex items-center justify-between border-b border-cream-border/60 pb-3">
            <h2 className="font-serif text-lg font-bold text-charcoal flex items-center gap-2">
              <Navigation size={18} className="text-sage-deep" />
              <span>Available Dispatches</span>
            </h2>
            <button
              type="button"
              onClick={() => void availableDeliveriesQuery.refetch()}
              className="inline-flex items-center gap-1 text-[11px] font-semibold text-primary hover:underline cursor-pointer"
            >
              <RefreshCw size={12} className={availableDeliveriesQuery.isFetching ? 'animate-spin' : ''} />
              <span>Refresh</span>
            </button>
          </div>

          {!rider ? (
            <p className="text-xs text-charcoal-muted">Register your rider profile above to view open dispatches.</p>
          ) : availableDeliveries.length === 0 ? (
            <div className="p-6 text-center bg-cream-surface/40 rounded-xl border border-dashed border-cream-border space-y-2">
              <MapPin size={20} className="mx-auto text-charcoal-faint" />
              <p className="text-xs font-semibold text-charcoal">No Dispatches Currently Queued</p>
              <p className="text-[11px] text-charcoal-muted max-w-xs mx-auto">
                Ready orders from partner kitchens automatically appear here for pickup.
              </p>
            </div>
          ) : (
            <div className="space-y-3">
              {availableDeliveries.map((d) => (
                <div
                  key={d.id}
                  className="p-4 rounded-xl bg-cream-surface/50 border border-cream-border space-y-2 text-xs"
                >
                  <div className="flex items-center justify-between gap-2">
                    <span className="font-bold text-charcoal">Order #{d.orderNumber}</span>
                    {d.estimatedDistanceKm != null && (
                      <span className="text-[11px] font-semibold text-primary tabular-nums">
                        {Number(d.estimatedDistanceKm).toFixed(2)} km
                      </span>
                    )}
                  </div>
                  <p className="text-[11px] text-charcoal-muted">
                    <strong>Pickup:</strong> {d.pickupAddress || `Restaurant #${d.restaurantId}`}
                  </p>
                  <p className="text-[11px] text-charcoal-muted">
                    <strong>Dropoff:</strong> {d.dropoffAddress}
                  </p>
                  <div className="pt-1 flex justify-end">
                    <Button
                      type="button"
                      variant="primary"
                      size="sm"
                      disabled={rider.status !== 'AVAILABLE' || acceptDeliveryMutation.isPending}
                      onClick={() => void handleAcceptDelivery(d.id)}
                    >
                      Accept Delivery
                    </Button>
                  </div>
                </div>
              ))}
            </div>
          )}
        </div>

        {/* Fulfillment History */}
        <div className="bg-white rounded-2xl border border-cream-border p-6 shadow-warm-sm space-y-4">
          <div className="flex items-center justify-between border-b border-cream-border/60 pb-3">
            <h2 className="font-serif text-lg font-bold text-charcoal flex items-center gap-2">
              <CheckCircle2 size={18} className="text-emerald-700" />
              <span>Fulfillment History</span>
            </h2>
            <span className="text-[10px] uppercase font-bold tracking-wider text-charcoal-muted bg-cream-surface px-2 py-0.5 rounded">
              {completedDeliveries.length} Completed
            </span>
          </div>

          {completedDeliveries.length === 0 ? (
            <div className="p-6 text-center bg-cream-surface/40 rounded-xl border border-dashed border-cream-border space-y-2">
              <Bike size={20} className="mx-auto text-charcoal-faint" />
              <p className="text-xs font-semibold text-charcoal">No Completed Deliveries Yet</p>
              <p className="text-[11px] text-charcoal-muted max-w-xs mx-auto">
                Completed dropoffs and delivery timestamps will appear here.
              </p>
            </div>
          ) : (
            <div className="space-y-2.5">
              {completedDeliveries.map((d) => (
                <div
                  key={d.id}
                  className="p-3.5 rounded-xl bg-emerald-50/40 border border-emerald-200/70 flex items-center justify-between gap-2 text-xs"
                >
                  <div className="min-w-0">
                    <p className="font-bold text-charcoal">Order #{d.orderNumber}</p>
                    <p className="text-[11px] text-charcoal-muted truncate">{d.dropoffAddress}</p>
                  </div>
                  <span className="text-[10px] font-bold text-emerald-800 bg-emerald-100 px-2 py-0.5 rounded-full shrink-0">
                    DELIVERED
                  </span>
                </div>
              ))}
            </div>
          )}
        </div>
      </div>
    </div>
  );
};
