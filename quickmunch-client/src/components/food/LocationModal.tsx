import React, { useState } from 'react';
import { MapPin, Check, Plus } from 'lucide-react';
import type { DeliveryAddress } from '../../types';
import type { PlaceSuggestion } from '../../api/places';
import { Modal } from '../ui/Modal';
import { Button } from '../ui/Button';
import { Input } from '../ui/Input';
import { AddressAutocompleteInput } from '../ui/AddressAutocompleteInput';

export interface LocationModalProps {
  isOpen: boolean;
  onClose: () => void;
  addresses: DeliveryAddress[];
  currentAddress: DeliveryAddress | null;
  onSelectAddress: (address: DeliveryAddress) => void;
}

export const LocationModal: React.FC<LocationModalProps> = ({
  isOpen,
  onClose,
  addresses,
  currentAddress,
  onSelectAddress,
}) => {
  const [selectedId, setSelectedId] = useState(currentAddress?.id ?? addresses[0]?.id ?? '');
  const [searchQuery, setSearchQuery] = useState('');
  const [customStreet, setCustomStreet] = useState('');
  const [customNeighborhood, setCustomNeighborhood] = useState('');
  const [customCity, setCustomCity] = useState('');
  const [customState, setCustomState] = useState('');
  const [customPostalCode, setCustomPostalCode] = useState('');
  const [customCountry, setCustomCountry] = useState('');
  const [customLat, setCustomLat] = useState<number | null>(null);
  const [customLng, setCustomLng] = useState<number | null>(null);
  const [isAddingNew, setIsAddingNew] = useState(addresses.length === 0);

  const handlePlaceSelect = (place: PlaceSuggestion) => {
    const resolvedStreet = place.street || place.mainText || place.displayName;
    const resolvedNeighborhood =
      [place.city, place.state].filter(Boolean).join(', ') ||
      place.secondaryText ||
      place.city ||
      resolvedStreet;

    setSearchQuery(place.displayName || resolvedStreet);
    setCustomStreet(resolvedStreet);
    setCustomNeighborhood(resolvedNeighborhood);
    setCustomCity(place.city || '');
    setCustomState(place.state || '');
    setCustomPostalCode(place.postalCode || '');
    setCustomCountry(place.country || '');
    setCustomLat(place.latitude ?? null);
    setCustomLng(place.longitude ?? null);
  };

  const handleConfirm = () => {
    if ((isAddingNew || addresses.length === 0) && customStreet.trim()) {
      const newAddress: DeliveryAddress = {
        id: `custom-${Date.now()}`,
        label: 'Delivery Address',
        street: customStreet.trim(),
        neighborhood: customNeighborhood.trim() || customCity.trim() || customStreet.trim(),
        ...(customCity.trim() ? { city: customCity.trim() } : {}),
        ...(customState.trim() ? { state: customState.trim() } : {}),
        ...(customPostalCode.trim() ? { postalCode: customPostalCode.trim() } : {}),
        ...(customCountry.trim() ? { country: customCountry.trim() } : {}),
        ...(customLat != null && customLng != null
          ? { latitude: customLat, longitude: customLng }
          : {}),
      };
      onSelectAddress(newAddress);
      setIsAddingNew(false);
      onClose();
    } else {
      const found = addresses.find((a) => a.id === selectedId);
      if (found) {
        onSelectAddress(found);
      }
      onClose();
    }
  };

  return (
    <Modal
      isOpen={isOpen}
      onClose={onClose}
      title="Choose Delivery Address"
      description="Search or select your neighborhood to pin exact GPS delivery coordinates."
      maxWidth="md"
    >
      <div className="space-y-3 mt-2" role="radiogroup" aria-label="Available delivery addresses">
        {addresses.map((address) => {
          const isSelected = selectedId === address.id && !isAddingNew;
          return (
            <button
              key={address.id}
              type="button"
              role="radio"
              aria-checked={isSelected}
              onClick={() => {
                setSelectedId(address.id);
                setIsAddingNew(false);
              }}
              className={`w-full flex items-center justify-between p-3.5 rounded-lg border transition-all cursor-pointer text-left focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-primary ${
                isSelected
                  ? 'border-primary bg-primary-surface/40'
                  : 'border-cream-border hover:bg-cream-surface'
              }`}
            >
              <div className="flex items-center gap-3">
                <div
                  className={`p-2 rounded-full ${
                    isSelected ? 'bg-primary text-cream' : 'bg-cream-border/60 text-charcoal'
                  }`}
                >
                  <MapPin size={16} />
                </div>
                <div>
                  <div className="flex items-center gap-2">
                    <span className="text-sm font-semibold text-charcoal">{address.label}</span>
                    {address.isDefault && (
                      <span className="text-[10px] bg-cream-border text-charcoal-muted px-1.5 py-0.2 rounded font-medium">
                        Default
                      </span>
                    )}
                    {address.latitude != null && address.longitude != null && (
                      <span className="text-[10px] bg-emerald-100 text-emerald-800 px-1.5 py-0.2 rounded font-medium">
                        GPS
                      </span>
                    )}
                  </div>
                  <p className="text-xs text-charcoal-muted mt-0.5">
                    {address.street}, {address.neighborhood}
                  </p>
                </div>
              </div>
              {isSelected && (
                <div className="w-5 h-5 rounded-full bg-primary flex items-center justify-center text-cream">
                  <Check size={12} strokeWidth={3} />
                </div>
              )}
            </button>
          );
        })}

        {/* Option to search or add custom address */}
        {!isAddingNew ? (
          <button
            type="button"
            onClick={() => setIsAddingNew(true)}
            className="w-full flex items-center justify-center gap-1.5 py-2.5 px-3 border border-dashed border-charcoal-muted/40 rounded-lg text-xs font-semibold text-charcoal hover:bg-cream-surface transition-colors cursor-pointer focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-primary"
          >
            <Plus size={14} />
            Search or enter a different delivery address
          </button>
        ) : (
          <div className="p-3.5 rounded-lg border border-primary bg-primary-surface/20 space-y-2.5">
            <div>
              <label htmlFor="location-search-input" className="text-xs font-semibold text-charcoal block mb-1">
                Search Address or Landmark
              </label>
              <AddressAutocompleteInput
                id="location-search-input"
                value={searchQuery}
                onChange={(val) => {
                  setSearchQuery(val);
                  if (!customStreet) setCustomStreet(val);
                }}
                onSelectPlace={handlePlaceSelect}
                latitude={customLat}
                longitude={customLng}
                onClearCoordinates={() => {
                  setCustomLat(null);
                  setCustomLng(null);
                }}
                placeholder="Type an address (e.g. Gulshan 2, Dhaka or 75 Bleeker St)..."
              />
            </div>

            <div>
              <label className="text-xs font-medium text-charcoal block mb-1">Street Address</label>
              <Input
                type="text"
                placeholder="e.g. 75 Bleeker St, Apt 4B"
                value={customStreet}
                onChange={(e) => {
                  setCustomStreet(e.target.value);
                  setCustomLat(null);
                  setCustomLng(null);
                }}
                className="text-xs py-2"
              />
            </div>

            <div>
              <label className="text-xs font-medium text-charcoal block mb-1">Neighborhood or City</label>
              <Input
                type="text"
                placeholder="e.g. Greenwich Village, NY"
                value={customNeighborhood}
                onChange={(e) => {
                  setCustomNeighborhood(e.target.value);
                  setCustomCity(e.target.value);
                }}
                className="text-xs py-2"
              />
            </div>
          </div>
        )}
      </div>

      <div className="flex items-center justify-end gap-2 mt-6 pt-4 border-t border-cream-border">
        <Button variant="ghost" size="sm" onClick={onClose}>
          Cancel
        </Button>
        <Button variant="primary" size="sm" onClick={handleConfirm}>
          Set Delivery Location
        </Button>
      </div>
    </Modal>
  );
};
