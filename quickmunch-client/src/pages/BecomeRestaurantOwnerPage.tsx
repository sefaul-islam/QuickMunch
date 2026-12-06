import React, { useState, useCallback } from 'react';
import { Link, useNavigate } from 'react-router-dom';
import {
  Store,
  Phone,
  Mail,
  Utensils,
  FileText,
  ArrowRight,
  AlertCircle,
  CheckCircle2,
  ShieldCheck,
  Sparkles,
  RotateCcw,
} from 'lucide-react';
import { useAuth } from '../hooks/useAuth';
import { Input } from '../components/ui/Input';
import { AddressAutocompleteInput } from '../components/ui/AddressAutocompleteInput';
import { Button } from '../components/ui/Button';
import type { PlaceSuggestion } from '../api/places';
import { NativeImagePicker } from '../components/food/NativeImagePicker';
import { ApplicationStatusBadge } from '../components/restaurant/ApplicationStatusBadge';
import { restaurantApplicationsApi } from '../api/restaurantApplications';
import {
  useMyRestaurantApplicationQuery,
  useSubmitRestaurantApplicationMutation,
} from '../hooks/queries/useRestaurantApplicationQueries';
import { ApiError } from '../api/apiError';
import { useQueryClient } from '@tanstack/react-query';
import { queryKeys } from '../hooks/queries/queryKeys';

interface FormValues {
  restaurantName: string;
  cuisineType: string;
  email: string;
  contactNumber: string;
  address: string;
  latitude: number | null;
  longitude: number | null;
  description: string;
  logoObjectKey: string;
}

const CONTACT_PHONE_REGEX = /^[+]?[0-9\s\-()]{7,20}$/;
const EMAIL_REGEX = /^[^\s@]+@[^\s@]+\.[^\s@]+$/;

export const BecomeRestaurantOwnerPage: React.FC = () => {
  const { user, isAuthenticated } = useAuth();
  const navigate = useNavigate();
  const queryClient = useQueryClient();

  const {
    data: existingApplication,
    isLoading: isCheckingExisting,
    isError: isCheckError,
    error: checkError,
    refetch: refetchApplication,
  } = useMyRestaurantApplicationQuery(isAuthenticated);

  const submitMutation = useSubmitRestaurantApplicationMutation();

  const [form, setForm] = useState<FormValues>(() => ({
    restaurantName: '',
    cuisineType: '',
    email: user?.email || '',
    contactNumber: user?.phoneNumber || '',
    address: '',
    latitude: null,
    longitude: null,
    description: '',
    logoObjectKey: '',
  }));

  const [clientErrors, setClientErrors] = useState<Record<string, string>>({});
  const [submitError, setSubmitError] = useState<string | null>(null);

  const handleFieldChange = useCallback((field: keyof FormValues, value: string) => {
    setForm((prev) => ({
      ...prev,
      [field]: value,
      ...(field === 'address' ? { latitude: null, longitude: null } : {}),
    }));
    setClientErrors((prev) => {
      if (!prev[field]) return prev;
      const next = { ...prev };
      delete next[field];
      return next;
    });
    setSubmitError(null);
  }, []);

  const handleAddressPlaceSelect = useCallback((place: PlaceSuggestion) => {
    setForm((prev) => ({
      ...prev,
      address: place.displayName || place.street || place.mainText || prev.address,
      latitude: place.latitude ?? null,
      longitude: place.longitude ?? null,
    }));
    setClientErrors((prev) => {
      if (!prev.address) return prev;
      const next = { ...prev };
      delete next.address;
      return next;
    });
    setSubmitError(null);
  }, []);

  const handleRequestLogoUploadUrl = useCallback((file: File) => {
    return restaurantApplicationsApi.getLogoUploadUrl(file.name, file.type);
  }, []);

  const handlePrefillRejected = useCallback(() => {
    if (!existingApplication) return;
    setForm({
      restaurantName: existingApplication.restaurantName || '',
      cuisineType: existingApplication.cuisineType || '',
      email: existingApplication.email || '',
      contactNumber: existingApplication.contactNumber || '',
      address: existingApplication.address || '',
      latitude: existingApplication.latitude ?? null,
      longitude: existingApplication.longitude ?? null,
      description: existingApplication.description || '',
      logoObjectKey: existingApplication.logoObjectKey || '',
    });
    setClientErrors({});
    setSubmitError(null);
  }, [existingApplication]);

  const validateForm = (): Record<string, string> => {
    const errors: Record<string, string> = {};
    const name = form.restaurantName.trim();
    const cuisine = form.cuisineType.trim();
    const email = form.email.trim();
    const contact = form.contactNumber.trim();
    const address = form.address.trim();
    const description = form.description.trim();

    if (!name) {
      errors.restaurantName = 'Restaurant name is required.';
    } else if (name.length < 2 || name.length > 100) {
      errors.restaurantName = 'Restaurant name must be between 2 and 100 characters.';
    }

    if (!cuisine) {
      errors.cuisineType = 'Cuisine type is required.';
    } else if (cuisine.length > 80) {
      errors.cuisineType = 'Cuisine type must be at most 80 characters.';
    }

    if (!email) {
      errors.email = 'Business email is required.';
    } else if (!EMAIL_REGEX.test(email) || email.length > 150) {
      errors.email = 'Please enter a valid business email address.';
    }

    if (!contact) {
      errors.contactNumber = 'Contact number is required.';
    } else if (!CONTACT_PHONE_REGEX.test(contact)) {
      errors.contactNumber = 'Enter 7–20 digits (spaces, +, -, or parentheses allowed).';
    }

    if (!address) {
      errors.address = 'Business street address is required.';
    } else if (address.length > 255) {
      errors.address = 'Address must be at most 255 characters.';
    }

    if (description.length > 500) {
      errors.description = 'Description must be at most 500 characters.';
    }

    if (form.logoObjectKey.startsWith('blob:')) {
      errors.logoObjectKey = 'Logo image has not finished uploading to cloud storage. Please wait or remove it.';
    }

    return errors;
  };

  const handleSubmit = async (e: React.FormEvent) => {
    e.preventDefault();
    if (submitMutation.isPending) return;

    const errors = validateForm();
    if (Object.keys(errors).length > 0) {
      setClientErrors(errors);
      return;
    }

    setSubmitError(null);

    try {
      const created = await submitMutation.mutateAsync({
        restaurantName: form.restaurantName.trim(),
        cuisineType: form.cuisineType.trim(),
        email: form.email.trim(),
        contactNumber: form.contactNumber.trim(),
        address: form.address.trim(),
        description: form.description.trim() || undefined,
        logoObjectKey: form.logoObjectKey.trim() || undefined,
        ...(form.latitude != null && form.longitude != null
          ? { latitude: form.latitude, longitude: form.longitude }
          : {}),
      });

      queryClient.setQueryData(
        queryKeys.restaurantApplications.me(String(user?.id ?? 'current')),
        created
      );
      navigate('/restaurant-application/status', {
        replace: true,
        state: { justSubmitted: true },
      });
    } catch (err) {
      if (err instanceof ApiError) {
        if (err.fieldErrors && Object.keys(err.fieldErrors).length > 0) {
          setClientErrors(err.fieldErrors);
        }
        setSubmitError(err.message);
      } else {
        setSubmitError(err instanceof Error ? err.message : 'Unable to submit application.');
      }
    }
  };

  const hasNonRejectedApplication =
    !!existingApplication && existingApplication.status !== 'REJECTED';

  return (
    <div className="max-w-4xl mx-auto px-4 sm:px-6 lg:px-8 py-10">
      {/* Header */}
      <div className="mb-8">
        <span className="inline-flex items-center gap-1.5 text-xs font-semibold uppercase tracking-wider text-primary bg-sage/70 px-3 py-1 rounded-full mb-3">
          <Sparkles size={13} />
          QuickMunch Partner Kitchens
        </span>
        <h1 className="font-serif text-3xl sm:text-4xl font-semibold text-charcoal tracking-tight">
          Become a Restaurant Owner
        </h1>
        <p className="text-sm sm:text-base text-charcoal-muted mt-2 max-w-2xl leading-relaxed">
          Apply to list your kitchen on QuickMunch. Once an administrator reviews and approves your
          application, your restaurant profile is created automatically and owner tools unlock on your account.
        </p>
      </div>

      {/* Checking existing application */}
      {isCheckingExisting && (
        <div className="bg-cream-card border border-cream-border rounded-xl p-8 animate-pulse space-y-4">
          <div className="h-5 w-48 bg-cream-border/60 rounded" />
          <div className="h-4 w-72 bg-cream-border/40 rounded" />
          <div className="h-32 w-full bg-cream-border/30 rounded-lg" />
        </div>
      )}

      {/* Error fetching existing status */}
      {!isCheckingExisting && isCheckError && (
        <div className="bg-cream-card border border-red-200 rounded-xl p-6 flex flex-col sm:flex-row sm:items-center justify-between gap-4">
          <div className="flex items-start gap-3">
            <AlertCircle size={20} className="text-red-600 shrink-0 mt-0.5" />
            <div>
              <h2 className="text-sm font-semibold text-charcoal">
                Could not verify existing application status
              </h2>
              <p className="text-xs text-charcoal-muted mt-1">
                {checkError?.message || 'Please check your connection and try again.'}
              </p>
            </div>
          </div>
          <Button variant="secondary" size="sm" onClick={() => refetchApplication()}>
            Retry
          </Button>
        </div>
      )}

      {/* Active / Approved Duplicate Guard */}
      {!isCheckingExisting && !isCheckError && hasNonRejectedApplication && existingApplication && (
        <div className="bg-cream-card border border-cream-border rounded-xl p-6 sm:p-8 shadow-warm-sm space-y-6">
          <div className="flex flex-col sm:flex-row sm:items-center justify-between gap-3 pb-5 border-b border-cream-border">
            <div>
              <p className="text-xs font-semibold uppercase tracking-wider text-charcoal-muted">
                Existing Application On File
              </p>
              <h2 className="font-serif text-2xl font-semibold text-charcoal mt-1">
                {existingApplication.restaurantName}
              </h2>
            </div>
            <ApplicationStatusBadge status={existingApplication.status} />
          </div>

          <div className="flex items-start gap-3 p-4 rounded-xl bg-sage/40 border border-primary/15 text-sm text-charcoal">
            <CheckCircle2 size={18} className="text-primary shrink-0 mt-0.5" />
            <div>
              {existingApplication.status === 'APPROVED' ? (
                <p>
                  Your application has already been approved! You can view your approval summary and
                  activate your Restaurant Owner workspace from the status page.
                </p>
              ) : (
                <p>
                  You already have an active application ({existingApplication.status.replace('_', ' ')}).
                  Duplicate submissions are not permitted while an application is being processed.
                </p>
              )}
            </div>
          </div>

          <div className="flex flex-wrap items-center gap-3">
            <Link to="/restaurant-application/status">
              <Button variant="primary" pill rightIcon={<ArrowRight size={16} />}>
                View Application Status
              </Button>
            </Link>
            <Link to="/customer/dashboard">
              <Button variant="secondary" pill>
                Back to Dashboard
              </Button>
            </Link>
          </div>
        </div>
      )}

      {/* Application Form (New or Previously Rejected) */}
      {!isCheckingExisting && !isCheckError && !hasNonRejectedApplication && (
        <div className="space-y-6">
          {existingApplication?.status === 'REJECTED' && (
            <div className="bg-red-50/70 border border-red-200 rounded-xl p-5 flex flex-col sm:flex-row sm:items-start justify-between gap-4">
              <div className="space-y-1.5">
                <div className="flex items-center gap-2">
                  <ApplicationStatusBadge status="REJECTED" />
                  <span className="text-xs text-charcoal-muted">
                    Previous application for <strong>{existingApplication.restaurantName}</strong>
                  </span>
                </div>
                {existingApplication.rejectionReason && (
                  <p className="text-sm text-charcoal mt-2">
                    <span className="font-semibold text-red-800">Reviewer note:</span>{' '}
                    {existingApplication.rejectionReason}
                  </p>
                )}
                <p className="text-xs text-charcoal-muted">
                  Address the feedback above and submit a new application below.
                </p>
              </div>
              <Button
                type="button"
                variant="secondary"
                size="sm"
                leftIcon={<RotateCcw size={13} />}
                onClick={handlePrefillRejected}
              >
                Pre-fill Previous Details
              </Button>
            </div>
          )}

          <form
            onSubmit={handleSubmit}
            noValidate
            className="bg-cream-card border border-cream-border rounded-xl p-6 sm:p-8 shadow-warm-sm space-y-6"
          >
            {submitError && (
              <div
                role="alert"
                className="p-4 rounded-lg bg-red-50 border border-red-200 text-red-800 text-sm flex items-start gap-2.5"
              >
                <AlertCircle size={18} className="shrink-0 mt-0.5 text-red-600" />
                <span>{submitError}</span>
              </div>
            )}

            <div className="grid grid-cols-1 sm:grid-cols-2 gap-5">
              {/* Restaurant Name */}
              <div className="space-y-1.5">
                <label htmlFor="restaurantName" className="block text-xs font-semibold text-charcoal">
                  Restaurant Name <span className="text-red-600">*</span>
                </label>
                <Input
                  id="restaurantName"
                  name="restaurantName"
                  placeholder="e.g. Saffron & Cedar Kitchen"
                  value={form.restaurantName}
                  onChange={(e) => handleFieldChange('restaurantName', e.target.value)}
                  leftIcon={<Store size={16} />}
                  hasError={!!clientErrors.restaurantName}
                  disabled={submitMutation.isPending}
                  required
                />
                {clientErrors.restaurantName && (
                  <p className="text-xs text-red-600">{clientErrors.restaurantName}</p>
                )}
              </div>

              {/* Cuisine Type */}
              <div className="space-y-1.5">
                <label htmlFor="cuisineType" className="block text-xs font-semibold text-charcoal">
                  Cuisine Type <span className="text-red-600">*</span>
                </label>
                <Input
                  id="cuisineType"
                  name="cuisineType"
                  placeholder="e.g. Mediterranean, Thai, Wood-Fired Pizza"
                  value={form.cuisineType}
                  onChange={(e) => handleFieldChange('cuisineType', e.target.value)}
                  leftIcon={<Utensils size={16} />}
                  hasError={!!clientErrors.cuisineType}
                  disabled={submitMutation.isPending}
                  required
                />
                {clientErrors.cuisineType && (
                  <p className="text-xs text-red-600">{clientErrors.cuisineType}</p>
                )}
              </div>

              {/* Business Email */}
              <div className="space-y-1.5">
                <label htmlFor="businessEmail" className="block text-xs font-semibold text-charcoal">
                  Business Email <span className="text-red-600">*</span>
                </label>
                <Input
                  id="businessEmail"
                  name="email"
                  type="email"
                  placeholder="kitchen@example.com"
                  value={form.email}
                  onChange={(e) => handleFieldChange('email', e.target.value)}
                  leftIcon={<Mail size={16} />}
                  hasError={!!clientErrors.email}
                  disabled={submitMutation.isPending}
                  required
                />
                {clientErrors.email && (
                  <p className="text-xs text-red-600">{clientErrors.email}</p>
                )}
              </div>

              {/* Contact Number */}
              <div className="space-y-1.5">
                <label htmlFor="contactNumber" className="block text-xs font-semibold text-charcoal">
                  Contact Number <span className="text-red-600">*</span>
                </label>
                <Input
                  id="contactNumber"
                  name="contactNumber"
                  type="tel"
                  placeholder="+1 (555) 234-5678"
                  value={form.contactNumber}
                  onChange={(e) => handleFieldChange('contactNumber', e.target.value)}
                  leftIcon={<Phone size={16} />}
                  hasError={!!clientErrors.contactNumber}
                  disabled={submitMutation.isPending}
                  required
                />
                {clientErrors.contactNumber && (
                  <p className="text-xs text-red-600">{clientErrors.contactNumber}</p>
                )}
              </div>
            </div>

            {/* Business Address */}
            <div className="space-y-1.5">
              <label htmlFor="businessAddress" className="block text-xs font-semibold text-charcoal">
                Business Address <span className="text-red-600">*</span>
              </label>
              <AddressAutocompleteInput
                id="businessAddress"
                name="address"
                placeholder="142 Elmwood Ave, Suite 4, Portland, OR"
                value={form.address}
                onChange={(val) => handleFieldChange('address', val)}
                onSelectPlace={handleAddressPlaceSelect}
                latitude={form.latitude}
                longitude={form.longitude}
                onClearCoordinates={() =>
                  setForm((prev) => ({ ...prev, latitude: null, longitude: null }))
                }
                hasError={!!clientErrors.address}
                disabled={submitMutation.isPending}
                required
              />
              {clientErrors.address && (
                <p className="text-xs text-red-600">{clientErrors.address}</p>
              )}
            </div>

            {/* Description */}
            <div className="space-y-1.5">
              <div className="flex items-center justify-between">
                <label htmlFor="description" className="block text-xs font-semibold text-charcoal">
                  Kitchen Story & Description <span className="text-charcoal-muted font-normal">(Optional)</span>
                </label>
                <span className="text-[11px] text-charcoal-muted tabular-nums">
                  {form.description.length}/500
                </span>
              </div>
              <div className="relative">
                <FileText
                  size={16}
                  className="absolute left-3.5 top-3 text-charcoal-muted pointer-events-none"
                />
                <textarea
                  id="description"
                  name="description"
                  rows={4}
                  maxLength={500}
                  placeholder="Tell reviewers about your dishes, kitchen hours, and specialties..."
                  value={form.description}
                  onChange={(e) => handleFieldChange('description', e.target.value)}
                  disabled={submitMutation.isPending}
                  className={`w-full bg-cream-card text-charcoal text-sm placeholder:text-charcoal-faint border ${
                    clientErrors.description
                      ? 'border-red-600 focus:ring-red-600'
                      : 'border-cream-border focus:border-primary focus:ring-1 focus:ring-primary'
                  } rounded-lg py-2.5 pl-10 pr-3.5 transition-all duration-150 ease-out outline-none shadow-warm-sm hover:border-charcoal-muted/40 resize-y`}
                />
              </div>
              {clientErrors.description && (
                <p className="text-xs text-red-600">{clientErrors.description}</p>
              )}
            </div>

            {/* S3 Presigned Logo Upload */}
            <div className="space-y-1.5 pt-1">
              <NativeImagePicker
                id="restaurant-application-logo"
                label="Restaurant Logo (Optional)"
                description="Uploaded directly to secure cloud storage (JPEG, PNG, or WebP up to 5MB)"
                value={form.logoObjectKey}
                onChange={(val) => handleFieldChange('logoObjectKey', val)}
                onRequestUploadUrl={handleRequestLogoUploadUrl}
                allowManualUrl={false}
                disabled={submitMutation.isPending}
              />
              {clientErrors.logoObjectKey && (
                <p className="text-xs text-red-600">{clientErrors.logoObjectKey}</p>
              )}
            </div>

            {/* Footer & Submit */}
            <div className="pt-4 border-t border-cream-border flex flex-col sm:flex-row sm:items-center justify-between gap-4">
              <div className="flex items-center gap-2 text-xs text-charcoal-muted">
                <ShieldCheck size={15} className="text-primary shrink-0" />
                <span>Applicant identity is verified automatically via your signed-in account.</span>
              </div>

              <div className="flex items-center gap-3 self-end sm:self-auto">
                <Link to="/customer/dashboard">
                  <Button type="button" variant="ghost" disabled={submitMutation.isPending}>
                    Cancel
                  </Button>
                </Link>
                <Button
                  type="submit"
                  variant="primary"
                  pill
                  isLoading={submitMutation.isPending}
                  rightIcon={<ArrowRight size={16} />}
                >
                  Submit Application
                </Button>
              </div>
            </div>
          </form>
        </div>
      )}
    </div>
  );
};
