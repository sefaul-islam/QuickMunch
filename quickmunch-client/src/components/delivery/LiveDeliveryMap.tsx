import React, { useMemo } from 'react';
import { Navigation, Clock, Compass, Radio, ExternalLink, MapPin, Store } from 'lucide-react';
import type { DeliveryStatus, LocationPointDTO } from '../../api/types/delivery';

export interface LiveDeliveryMapProps {
  pickupLatitude: number | null;
  pickupLongitude: number | null;
  pickupLabel?: string | null;
  dropoffLatitude: number | null;
  dropoffLongitude: number | null;
  dropoffLabel?: string | null;
  riderLocation: LocationPointDTO | null;
  routeHistory: LocationPointDTO[];
  remainingDistanceKm: number | null;
  estimatedEtaMinutes: number | null;
  status: DeliveryStatus;
  isStreamConnected?: boolean;
}

interface ProjectedPoint {
  x: number;
  y: number;
}

const SVG_WIDTH = 560;
const SVG_HEIGHT = 270;
const PADDING = 42;

export const LiveDeliveryMap: React.FC<LiveDeliveryMapProps> = ({
  pickupLatitude,
  pickupLongitude,
  pickupLabel,
  dropoffLatitude,
  dropoffLongitude,
  dropoffLabel,
  riderLocation,
  routeHistory,
  remainingDistanceKm,
  estimatedEtaMinutes,
  status,
  isStreamConnected = false,
}) => {
  const projection = useMemo(() => {
    const coords: { lat: number; lng: number }[] = [];
    if (pickupLatitude != null && pickupLongitude != null) {
      coords.push({ lat: Number(pickupLatitude), lng: Number(pickupLongitude) });
    }
    if (dropoffLatitude != null && dropoffLongitude != null) {
      coords.push({ lat: Number(dropoffLatitude), lng: Number(dropoffLongitude) });
    }
    if (riderLocation) {
      coords.push({ lat: Number(riderLocation.latitude), lng: Number(riderLocation.longitude) });
    }
    for (const pt of routeHistory) {
      coords.push({ lat: Number(pt.latitude), lng: Number(pt.longitude) });
    }

    if (coords.length === 0) {
      return null;
    }

    let minLat = Math.min(...coords.map((c) => c.lat));
    let maxLat = Math.max(...coords.map((c) => c.lat));
    let minLng = Math.min(...coords.map((c) => c.lng));
    let maxLng = Math.max(...coords.map((c) => c.lng));

    // Avoid collapsing to a single point when pickup/dropoff/rider overlap
    if (maxLat - minLat < 0.004) {
      minLat -= 0.002;
      maxLat += 0.002;
    }
    if (maxLng - minLng < 0.004) {
      minLng -= 0.002;
      maxLng += 0.002;
    }

    const latSpan = maxLat - minLat;
    const lngSpan = maxLng - minLng;
    const innerWidth = SVG_WIDTH - PADDING * 2;
    const innerHeight = SVG_HEIGHT - PADDING * 2;

    const project = (lat: number, lng: number): ProjectedPoint => ({
      x: PADDING + ((lng - minLng) / lngSpan) * innerWidth,
      y: PADDING + ((maxLat - lat) / latSpan) * innerHeight,
    });

    const pickup =
      pickupLatitude != null && pickupLongitude != null
        ? project(Number(pickupLatitude), Number(pickupLongitude))
        : null;
    const dropoff =
      dropoffLatitude != null && dropoffLongitude != null
        ? project(Number(dropoffLatitude), Number(dropoffLongitude))
        : null;
    const rider = riderLocation
      ? project(Number(riderLocation.latitude), Number(riderLocation.longitude))
      : null;

    const trailPoints = routeHistory
      .map((pt) => {
        const p = project(Number(pt.latitude), Number(pt.longitude));
        return `${p.x.toFixed(1)},${p.y.toFixed(1)}`;
      })
      .join(' ');

    return { pickup, dropoff, rider, trailPoints };
  }, [pickupLatitude, pickupLongitude, dropoffLatitude, dropoffLongitude, riderLocation, routeHistory]);

  const googleMapsUrl = useMemo(() => {
    const destLat = dropoffLatitude ?? riderLocation?.latitude;
    const destLng = dropoffLongitude ?? riderLocation?.longitude;
    if (destLat == null || destLng == null) return null;

    const params = new URLSearchParams({ api: '1', destination: `${destLat},${destLng}` });
    if (riderLocation) {
      params.set('origin', `${riderLocation.latitude},${riderLocation.longitude}`);
    } else if (pickupLatitude != null && pickupLongitude != null) {
      params.set('origin', `${pickupLatitude},${pickupLongitude}`);
    }
    return `https://www.google.com/maps/dir/?${params.toString()}`;
  }, [pickupLatitude, pickupLongitude, dropoffLatitude, dropoffLongitude, riderLocation]);

  const heading = riderLocation?.heading ?? 0;

  return (
    <div className="rounded-xl border border-cream-border bg-cream-surface/40 overflow-hidden space-y-0">
      {/* Telemetry Header */}
      <div className="px-4 py-2.5 bg-white border-b border-cream-border/70 flex flex-wrap items-center justify-between gap-2 text-xs">
        <div className="flex items-center gap-3 flex-wrap">
          <span className="inline-flex items-center gap-1.5 font-semibold text-charcoal">
            <Radio
              size={13}
              className={
                isStreamConnected
                  ? 'text-emerald-600 animate-pulse'
                  : 'text-charcoal-faint'
              }
            />
            <span>{isStreamConnected ? 'Live GPS Connected' : 'GPS Snapshot'}</span>
          </span>

          {remainingDistanceKm != null && (
            <span className="inline-flex items-center gap-1 text-charcoal-muted">
              <Navigation size={12} className="text-primary" />
              <strong className="text-charcoal tabular-nums">
                {Number(remainingDistanceKm).toFixed(2)} km
              </strong>
            </span>
          )}

          {estimatedEtaMinutes != null && status !== 'DELIVERED' && status !== 'CANCELLED' && (
            <span className="inline-flex items-center gap-1 text-charcoal-muted">
              <Clock size={12} className="text-terracotta" />
              <strong className="text-charcoal tabular-nums">~{estimatedEtaMinutes} min ETA</strong>
            </span>
          )}

          {riderLocation?.speedKmh != null && (
            <span className="inline-flex items-center gap-1 text-charcoal-muted">
              <Compass size={12} className="text-sage-deep" />
              <span className="tabular-nums">{Number(riderLocation.speedKmh).toFixed(0)} km/h</span>
            </span>
          )}
        </div>

        {googleMapsUrl && (
          <a
            href={googleMapsUrl}
            target="_blank"
            rel="noopener noreferrer"
            className="inline-flex items-center gap-1 text-[11px] font-semibold text-primary hover:underline"
          >
            <span>Open in Maps</span>
            <ExternalLink size={11} />
          </a>
        )}
      </div>

      {/* Coordinate-Projected Live Route Canvas */}
      <div className="relative bg-[#F5F1E8] px-2 py-2">
        {projection ? (
          <svg
            viewBox={`0 0 ${SVG_WIDTH} ${SVG_HEIGHT}`}
            className="w-full h-56 sm:h-64 rounded-lg bg-[#FAF7F2] border border-cream-border/80"
            role="img"
            aria-label="Live delivery GPS route map"
          >
            <defs>
              <pattern id="qm-map-grid" width="32" height="32" patternUnits="userSpaceOnUse">
                <path
                  d="M 32 0 L 0 0 0 32"
                  fill="none"
                  stroke="#E8E1D3"
                  strokeWidth="0.8"
                />
              </pattern>
            </defs>
            <rect width={SVG_WIDTH} height={SVG_HEIGHT} fill="url(#qm-map-grid)" />

            {/* Planned direct route line (pickup -> dropoff) */}
            {projection.pickup && projection.dropoff && (
              <line
                x1={projection.pickup.x}
                y1={projection.pickup.y}
                x2={projection.dropoff.x}
                y2={projection.dropoff.y}
                stroke="#B8C4BC"
                strokeWidth="2.5"
                strokeDasharray="6 6"
              />
            )}

            {/* Live rider GPS breadcrumb trail */}
            {projection.trailPoints && (
              <polyline
                points={projection.trailPoints}
                fill="none"
                stroke="#1B4332"
                strokeWidth="3.2"
                strokeLinecap="round"
                strokeLinejoin="round"
              />
            )}

            {/* Line from rider current GPS to destination */}
            {projection.rider && projection.dropoff && status !== 'DELIVERED' && (
              <line
                x1={projection.rider.x}
                y1={projection.rider.y}
                x2={projection.dropoff.x}
                y2={projection.dropoff.y}
                stroke="#C85A32"
                strokeWidth="2"
                strokeDasharray="4 4"
              />
            )}

            {/* Pickup Marker (Restaurant) */}
            {projection.pickup && (
              <g transform={`translate(${projection.pickup.x}, ${projection.pickup.y})`}>
                <circle r="11" fill="#1B4332" opacity="0.15" />
                <circle r="6.5" fill="#1B4332" stroke="#FAF7F2" strokeWidth="2" />
                <text
                  y="-13"
                  textAnchor="middle"
                  className="fill-charcoal text-[10px] font-bold"
                >
                  Kitchen
                </text>
              </g>
            )}

            {/* Dropoff Marker (Customer) */}
            {projection.dropoff && (
              <g transform={`translate(${projection.dropoff.x}, ${projection.dropoff.y})`}>
                <circle r="11" fill="#C85A32" opacity="0.18" />
                <circle r="6.5" fill="#C85A32" stroke="#FAF7F2" strokeWidth="2" />
                <text
                  y="-13"
                  textAnchor="middle"
                  className="fill-charcoal text-[10px] font-bold"
                >
                  Dropoff
                </text>
              </g>
            )}

            {/* Live Rider Marker */}
            {projection.rider && (
              <g
                transform={`translate(${projection.rider.x}, ${projection.rider.y})`}
                data-testid="live-rider-marker"
              >
                <circle r="18" fill="#059669" opacity="0.18">
                  <animate
                    attributeName="r"
                    values="12;20;12"
                    dur="2s"
                    repeatCount="indefinite"
                  />
                </circle>
                <circle r="9" fill="#059669" stroke="#FFFFFF" strokeWidth="2.5" />
                <g transform={`rotate(${heading})`}>
                  <polygon points="0,-6 4,4 0,2 -4,4" fill="#FFFFFF" />
                </g>
                <text
                  y="22"
                  textAnchor="middle"
                  className="fill-emerald-900 text-[10px] font-bold"
                >
                  Rider
                </text>
              </g>
            )}
          </svg>
        ) : (
          <div className="h-44 flex items-center justify-center text-xs text-charcoal-muted">
            Waiting for GPS coordinates...
          </div>
        )}
      </div>

      {/* Waypoint & GPS Coordinates Footer */}
      <div className="px-4 py-2.5 bg-white border-t border-cream-border/70 grid grid-cols-1 sm:grid-cols-2 gap-2 text-[11px] text-charcoal-muted">
        <div className="flex items-start gap-1.5 min-w-0">
          <Store size={13} className="text-primary shrink-0 mt-0.5" />
          <span className="truncate">
            <strong className="text-charcoal">Pickup:</strong> {pickupLabel || 'Partner Kitchen'}
          </span>
        </div>
        <div className="flex items-start gap-1.5 min-w-0">
          <MapPin size={13} className="text-terracotta shrink-0 mt-0.5" />
          <span className="truncate">
            <strong className="text-charcoal">Dropoff:</strong> {dropoffLabel || 'Customer Address'}
          </span>
        </div>
        {riderLocation && (
          <div className="sm:col-span-2 flex items-center justify-between text-[10px] font-mono text-charcoal-muted pt-1 border-t border-cream-border/50">
            <span>
              GPS: {Number(riderLocation.latitude).toFixed(5)}, {Number(riderLocation.longitude).toFixed(5)}
            </span>
            <span>
              {routeHistory.length} GPS {routeHistory.length === 1 ? 'ping' : 'pings'} recorded
            </span>
          </div>
        )}
      </div>
    </div>
  );
};
