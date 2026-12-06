import React, { useState, useEffect, useRef, useId } from 'react';
import { MapPin, Loader2, Navigation, CheckCircle2, Search, X } from 'lucide-react';
import { placesApi, type PlaceSuggestion } from '../../api/places';

export interface AddressAutocompleteInputProps {
  id?: string;
  name?: string;
  value: string;
  onChange: (value: string) => void;
  onSelectPlace: (place: PlaceSuggestion) => void;
  placeholder?: string;
  latitude?: number | null;
  longitude?: number | null;
  onClearCoordinates?: () => void;
  biasLat?: number;
  biasLng?: number;
  hasError?: boolean;
  disabled?: boolean;
  required?: boolean;
  showGeolocateButton?: boolean;
  debounceMs?: number;
  className?: string;
  ariaLabel?: string;
}

function createSessionToken(): string {
  if (typeof crypto !== 'undefined' && typeof crypto.randomUUID === 'function') {
    return crypto.randomUUID();
  }
  return `sess-${Date.now()}-${Math.random().toString(36).slice(2, 10)}`;
}

export const AddressAutocompleteInput: React.FC<AddressAutocompleteInputProps> = ({
  id,
  name,
  value,
  onChange,
  onSelectPlace,
  placeholder = 'Search street address, area, or landmark...',
  latitude,
  longitude,
  onClearCoordinates,
  biasLat,
  biasLng,
  hasError = false,
  disabled = false,
  required = false,
  showGeolocateButton = true,
  debounceMs = 280,
  className = '',
  ariaLabel,
}) => {
  const generatedId = useId();
  const inputId = id ?? `address-autocomplete-${generatedId}`;
  const listboxId = `${inputId}-listbox`;

  const [suggestions, setSuggestions] = useState<PlaceSuggestion[]>([]);
  const [isOpen, setIsOpen] = useState(false);
  const [isSearching, setIsSearching] = useState(false);
  const [isResolving, setIsResolving] = useState(false);
  const [isGeolocating, setIsGeolocating] = useState(false);
  const [geoError, setGeoError] = useState<string | null>(null);
  const [activeIndex, setActiveIndex] = useState(-1);

  const containerRef = useRef<HTMLDivElement>(null);
  const userHasTypedRef = useRef(false);
  const requestCounterRef = useRef(0);
  const sessionTokenRef = useRef<string>(createSessionToken());

  // Close dropdown on outside click
  useEffect(() => {
    const handleOutsideClick = (event: MouseEvent) => {
      if (containerRef.current && !containerRef.current.contains(event.target as Node)) {
        setIsOpen(false);
      }
    };
    document.addEventListener('mousedown', handleOutsideClick);
    return () => document.removeEventListener('mousedown', handleOutsideClick);
  }, []);

  // Debounced autocomplete query triggered only after user types
  useEffect(() => {
    if (!userHasTypedRef.current || disabled) {
      return;
    }

    const trimmed = value.trim();
    if (trimmed.length < 2) {
      setSuggestions([]);
      setIsOpen(false);
      setIsSearching(false);
      return;
    }

    const requestId = ++requestCounterRef.current;
    const timer = setTimeout(async () => {
      setIsSearching(true);
      setGeoError(null);
      try {
        const results = await placesApi.autocomplete(trimmed, {
          lat: biasLat,
          lng: biasLng,
          sessionToken: sessionTokenRef.current,
        });
        if (requestCounterRef.current !== requestId) return;
        setSuggestions(results);
        setActiveIndex(-1);
        setIsOpen(results.length > 0);
      } catch {
        if (requestCounterRef.current !== requestId) return;
        setSuggestions([]);
        setIsOpen(false);
      } finally {
        if (requestCounterRef.current === requestId) {
          setIsSearching(false);
        }
      }
    }, debounceMs);

    return () => clearTimeout(timer);
  }, [value, biasLat, biasLng, debounceMs, disabled]);

  const handleSelectSuggestion = async (suggestion: PlaceSuggestion) => {
    userHasTypedRef.current = false;
    setIsOpen(false);
    setSuggestions([]);
    setActiveIndex(-1);
    setGeoError(null);

    let resolved: PlaceSuggestion = suggestion;
    if (
      (suggestion.latitude == null || suggestion.longitude == null) &&
      suggestion.placeId
    ) {
      setIsResolving(true);
      try {
        const details = await placesApi.getDetails(
          suggestion.placeId,
          sessionTokenRef.current,
        );
        if (details) {
          resolved = details;
        }
      } catch {
        // Fallback to geocoding by displayName if place details fails
        try {
          const geocoded = await placesApi.geocode(suggestion.displayName);
          if (geocoded) {
            resolved = geocoded;
          }
        } catch {
          // Proceed with displayName only; backend can still geocode
        }
      } finally {
        setIsResolving(false);
      }
    }

    // Start a fresh Places session token after selection
    sessionTokenRef.current = createSessionToken();
    onSelectPlace(resolved);
  };

  const handleUseCurrentLocation = () => {
    if (disabled || isGeolocating) return;
    if (typeof navigator === 'undefined' || !navigator.geolocation) {
      setGeoError('Browser geolocation is unavailable.');
      return;
    }

    setIsGeolocating(true);
    setGeoError(null);

    navigator.geolocation.getCurrentPosition(
      async (position) => {
        const lat = Number(position.coords.latitude.toFixed(7));
        const lng = Number(position.coords.longitude.toFixed(7));
        try {
          const reversed = await placesApi.reverseGeocode(lat, lng);
          userHasTypedRef.current = false;
          if (reversed) {
            onSelectPlace({
              ...reversed,
              latitude: reversed.latitude ?? lat,
              longitude: reversed.longitude ?? lng,
            });
          } else {
            onSelectPlace({
              placeId: `gps:${lat},${lng}`,
              provider: 'gps',
              displayName: `${lat.toFixed(5)}, ${lng.toFixed(5)}`,
              mainText: `${lat.toFixed(5)}, ${lng.toFixed(5)}`,
              latitude: lat,
              longitude: lng,
            });
          }
        } catch {
          userHasTypedRef.current = false;
          onSelectPlace({
            placeId: `gps:${lat},${lng}`,
            provider: 'gps',
            displayName: `${lat.toFixed(5)}, ${lng.toFixed(5)}`,
            mainText: `${lat.toFixed(5)}, ${lng.toFixed(5)}`,
            latitude: lat,
            longitude: lng,
          });
        } finally {
          setIsGeolocating(false);
        }
      },
      () => {
        setGeoError('Location permission denied or unavailable.');
        setIsGeolocating(false);
      },
      { enableHighAccuracy: true, timeout: 8000 },
    );
  };

  const handleKeyDown = (e: React.KeyboardEvent<HTMLInputElement>) => {
    if (!isOpen || suggestions.length === 0) return;

    if (e.key === 'ArrowDown') {
      e.preventDefault();
      setActiveIndex((prev) => (prev + 1) % suggestions.length);
    } else if (e.key === 'ArrowUp') {
      e.preventDefault();
      setActiveIndex((prev) => (prev <= 0 ? suggestions.length - 1 : prev - 1));
    } else if (e.key === 'Enter' && activeIndex >= 0) {
      e.preventDefault();
      void handleSelectSuggestion(suggestions[activeIndex]);
    } else if (e.key === 'Escape') {
      setIsOpen(false);
      setActiveIndex(-1);
    }
  };

  const hasPinnedCoords = latitude != null && longitude != null;
  const activeProvider = suggestions[0]?.provider;

  return (
    <div ref={containerRef} className="relative w-full space-y-1.5">
      <div className="relative flex items-center w-full">
        <div className="absolute left-3.5 text-charcoal-muted pointer-events-none flex items-center">
          {isSearching || isResolving ? (
            <Loader2 size={16} className="animate-spin text-primary" />
          ) : (
            <Search size={16} />
          )}
        </div>

        <input
          id={inputId}
          name={name}
          type="text"
          role="combobox"
          aria-label={ariaLabel}
          aria-expanded={isOpen}
          aria-controls={listboxId}
          aria-autocomplete="list"
          aria-activedescendant={
            activeIndex >= 0 ? `${listboxId}-option-${activeIndex}` : undefined
          }
          autoComplete="off"
          placeholder={placeholder}
          value={value}
          disabled={disabled}
          required={required}
          onChange={(e) => {
            userHasTypedRef.current = true;
            onChange(e.target.value);
          }}
          onFocus={() => {
            if (suggestions.length > 0) setIsOpen(true);
          }}
          onKeyDown={handleKeyDown}
          className={`w-full bg-cream-card text-charcoal text-sm placeholder:text-charcoal-faint border rounded-lg py-2.5 pl-10 ${
            showGeolocateButton ? 'pr-11' : 'pr-3.5'
          } outline-none transition-all duration-150 ${
            hasError
              ? 'border-red-500 focus:border-red-600 focus:ring-1 focus:ring-red-600'
              : 'border-cream-border hover:border-charcoal-faint focus:border-primary focus:ring-1 focus:ring-primary'
          } shadow-warm-sm disabled:bg-cream-dark/50 disabled:cursor-not-allowed ${className}`}
        />

        {showGeolocateButton && (
          <button
            type="button"
            title="Use current GPS location"
            aria-label="Use current GPS location"
            onClick={handleUseCurrentLocation}
            disabled={disabled || isGeolocating}
            className="absolute right-2 p-1.5 rounded-md text-charcoal-muted hover:text-primary hover:bg-primary-surface/50 transition-colors cursor-pointer disabled:opacity-50"
          >
            {isGeolocating ? (
              <Loader2 size={15} className="animate-spin text-primary" />
            ) : (
              <Navigation size={15} />
            )}
          </button>
        )}
      </div>

      {/* Pinned GPS coordinates feedback */}
      {hasPinnedCoords && (
        <div className="flex items-center justify-between gap-2 px-2.5 py-1 rounded-md bg-emerald-50/90 border border-emerald-200/80 text-[11px] text-emerald-800">
          <span className="inline-flex items-center gap-1.5 font-medium tabular-nums">
            <CheckCircle2 size={13} className="text-emerald-600 shrink-0" />
            GPS coordinates pinned: {Number(latitude).toFixed(5)}, {Number(longitude).toFixed(5)}
          </span>
          {onClearCoordinates && !disabled && (
            <button
              type="button"
              onClick={onClearCoordinates}
              aria-label="Clear pinned coordinates"
              className="text-emerald-700 hover:text-emerald-950 p-0.5 rounded cursor-pointer"
            >
              <X size={12} />
            </button>
          )}
        </div>
      )}

      {geoError && (
        <p className="text-[11px] text-amber-700">{geoError}</p>
      )}

      {/* Autocomplete suggestions dropdown */}
      {isOpen && suggestions.length > 0 && (
        <div
          id={listboxId}
          role="listbox"
          className="absolute z-50 left-0 right-0 mt-1 bg-white border border-cream-border rounded-xl shadow-editorial overflow-hidden"
        >
          <ul className="divide-y divide-cream-border/60 max-h-60 overflow-y-auto">
            {suggestions.map((suggestion, index) => {
              const isActive = index === activeIndex;
              return (
                <li
                  key={`${suggestion.placeId}-${index}`}
                  id={`${listboxId}-option-${index}`}
                  role="option"
                  aria-selected={isActive}
                >
                  <button
                    type="button"
                    onMouseDown={(e) => {
                      e.preventDefault();
                      void handleSelectSuggestion(suggestion);
                    }}
                    onMouseEnter={() => setActiveIndex(index)}
                    className={`w-full px-3.5 py-2.5 text-left flex items-start gap-2.5 transition-colors cursor-pointer ${
                      isActive ? 'bg-primary-surface/50' : 'hover:bg-cream-surface'
                    }`}
                  >
                    <MapPin size={15} className="text-primary shrink-0 mt-0.5" />
                    <div className="min-w-0 flex-1">
                      <p className="text-xs font-semibold text-charcoal truncate">
                        {suggestion.mainText || suggestion.displayName}
                      </p>
                      <p className="text-[11px] text-charcoal-muted truncate">
                        {suggestion.secondaryText || suggestion.displayName}
                      </p>
                    </div>
                  </button>
                </li>
              );
            })}
          </ul>
          {activeProvider && (
            <div className="px-3 py-1.5 bg-cream-surface/70 border-t border-cream-border/60 flex items-center justify-between text-[10px] text-charcoal-muted">
              <span>Select a suggestion to auto-pin GPS coordinates</span>
              <span className="font-medium">
                {activeProvider === 'google' ? 'Powered by Google Maps' : 'OpenStreetMap'}
              </span>
            </div>
          )}
        </div>
      )}
    </div>
  );
};
