import React, { useState, useCallback } from 'react';
import { Link, useLocation, useNavigate } from 'react-router-dom';
import {
  Store,
  MapPin,
  Phone,
  Mail,
  Utensils,
  RefreshCw,
  ArrowRight,
  AlertCircle,
  CheckCircle2,
  ChefHat,
  Clock,
  LogIn,
  FilePlus2,
} from 'lucide-react';
import { useAuth } from '../hooks/useAuth';
import { Button } from '../components/ui/Button';
import { ApplicationStatusBadge } from '../components/restaurant/ApplicationStatusBadge';
import { getApplicationStatusMeta } from '../components/restaurant/applicationStatusMeta';
import { useMyRestaurantApplicationQuery } from '../hooks/queries/useRestaurantApplicationQueries';
import { resolveImageUrl, onRestaurantImgError } from '../lib/imageUtils';

export const RestaurantApplicationStatusPage: React.FC = () => {
  const { isAuthenticated, appRoles, activeRole, selectRole, refreshTokens, login } = useAuth();
  const navigate = useNavigate();
  const location = useLocation();
  const locationState = (location.state as { justSubmitted?: boolean } | null) || null;

  const {
    data: application,
    isLoading,
    isError,
    error,
    isFetching,
    refetch,
  } = useMyRestaurantApplicationQuery(isAuthenticated);

  const [isActivatingOwner, setIsActivatingOwner] = useState(false);
  const [roleSyncNotice, setRoleSyncNotice] = useState<string | null>(null);

  const handleOpenOwnerDashboard = useCallback(async () => {
    setRoleSyncNotice(null);

    if (activeRole === 'RESTAURANT_OWNER') {
      navigate('/owner/dashboard');
      return;
    }

    if (appRoles.includes('RESTAURANT_OWNER')) {
      selectRole('RESTAURANT_OWNER');
      navigate('/owner/dashboard');
      return;
    }

    setIsActivatingOwner(true);
    try {
      const updatedRoles = refreshTokens ? await refreshTokens() : appRoles;
      if (updatedRoles.includes('RESTAURANT_OWNER')) {
        selectRole('RESTAURANT_OWNER');
        navigate('/owner/dashboard');
        return;
      }

      setRoleSyncNotice(
        'Your current session token does not reflect the Restaurant Owner role yet. Sign in again to refresh your permissions, or contact support if approval role sync is still pending.'
      );
    } catch {
      setRoleSyncNotice(
        'Unable to refresh your session permissions automatically. Please sign in again to activate your Owner Dashboard.'
      );
    } finally {
      setIsActivatingOwner(false);
    }
  }, [activeRole, appRoles, navigate, refreshTokens, selectRole]);

  const handleForceReauth = useCallback(() => {
    login({
      redirectUri: window.location.origin + '/restaurant-application/status',
    });
  }, [login]);

  if (isLoading) {
    return (
      <div className="max-w-4xl mx-auto px-4 sm:px-6 lg:px-8 py-10 space-y-6">
        <div className="h-8 w-64 bg-cream-border/60 rounded animate-pulse" />
        <div className="bg-cream-card border border-cream-border rounded-xl p-8 space-y-4 animate-pulse">
          <div className="h-6 w-48 bg-cream-border/60 rounded" />
          <div className="h-4 w-full bg-cream-border/40 rounded" />
          <div className="h-28 w-full bg-cream-border/30 rounded-lg" />
        </div>
      </div>
    );
  }

  if (isError) {
    return (
      <div className="max-w-3xl mx-auto px-4 sm:px-6 lg:px-8 py-12">
        <div className="bg-cream-card border border-red-200 rounded-xl p-6 sm:p-8 text-center space-y-4">
          <AlertCircle size={32} className="text-red-600 mx-auto" />
          <h1 className="font-serif text-2xl font-semibold text-charcoal">
            Unable to load application status
          </h1>
          <p className="text-sm text-charcoal-muted max-w-md mx-auto">
            {error?.message || 'Something went wrong while fetching your application.'}
          </p>
          <Button variant="primary" pill onClick={() => refetch()}>
            Try Again
          </Button>
        </div>
      </div>
    );
  }

  // Empty state: user has never submitted a restaurant application (404 handled cleanly)
  if (!application) {
    return (
      <div className="max-w-3xl mx-auto px-4 sm:px-6 lg:px-8 py-12">
        <div className="bg-cream-card border border-cream-border rounded-xl p-8 sm:p-10 text-center shadow-warm-sm space-y-5">
          <div className="w-14 h-14 rounded-2xl bg-sage flex items-center justify-center text-primary mx-auto">
            <ChefHat size={28} />
          </div>
          <div className="space-y-2">
            <h1 className="font-serif text-3xl font-semibold text-charcoal">
              No Restaurant Application Found
            </h1>
            <p className="text-sm text-charcoal-muted max-w-md mx-auto leading-relaxed">
              You have not submitted a restaurant owner application yet. Tell us about your kitchen
              to start reaching QuickMunch customers.
            </p>
          </div>
          <div className="pt-2 flex flex-wrap justify-center gap-3">
            <Link to="/become-a-restaurant-owner">
              <Button variant="primary" pill rightIcon={<ArrowRight size={16} />}>
                Apply to Become a Restaurant Owner
              </Button>
            </Link>
            <Link to="/customer/dashboard">
              <Button variant="secondary" pill>
                Back to Dashboard
              </Button>
            </Link>
          </div>
        </div>
      </div>
    );
  }

  const meta = getApplicationStatusMeta(application.status);
  const logoUrl = application.logoObjectKey
    ? resolveImageUrl(application.logoObjectKey)
    : null;

  return (
    <div className="max-w-4xl mx-auto px-4 sm:px-6 lg:px-8 py-10 space-y-6">
      {/* Submission Toast Banner */}
      {locationState?.justSubmitted && (
        <div
          role="status"
          className="p-4 rounded-xl bg-sage border border-primary/20 text-primary flex items-center gap-3 text-sm font-medium shadow-warm-sm"
        >
          <CheckCircle2 size={18} className="shrink-0" />
          <span>
            Application submitted! Our review team has received your restaurant details.
          </span>
        </div>
      )}

      {/* Header */}
      <div className="flex flex-col sm:flex-row sm:items-end justify-between gap-4">
        <div>
          <p className="text-xs font-semibold uppercase tracking-wider text-charcoal-muted mb-1">
            Partner Onboarding
          </p>
          <h1 className="font-serif text-3xl sm:text-4xl font-semibold text-charcoal tracking-tight">
            Restaurant Application Status
          </h1>
        </div>

        <Button
          variant="secondary"
          size="sm"
          pill
          leftIcon={<RefreshCw size={14} className={isFetching ? 'animate-spin' : ''} />}
          onClick={() => refetch()}
          disabled={isFetching}
        >
          Refresh Status
        </Button>
      </div>

      {/* Main Status Callout Card */}
      <div
        className={`bg-cream-card border ${meta.borderClasses} rounded-xl p-6 sm:p-8 shadow-warm-sm space-y-6`}
      >
        <div className="flex flex-col sm:flex-row sm:items-start justify-between gap-4">
          <div className="space-y-2">
            <ApplicationStatusBadge status={application.status} />
            <h2 className="font-serif text-2xl font-semibold text-charcoal pt-1">
              {meta.headline}
            </h2>
            <p className="text-sm text-charcoal-muted max-w-2xl leading-relaxed">
              {meta.description}
            </p>
          </div>

          {logoUrl && (
            <div className="w-20 h-20 rounded-xl overflow-hidden border border-cream-border bg-white shrink-0 shadow-warm-sm">
              <img
                src={logoUrl}
                alt={`${application.restaurantName} logo`}
                onError={onRestaurantImgError}
                className="w-full h-full object-cover"
              />
            </div>
          )}
        </div>

        {/* Review Step Timeline for non-rejected applications */}
        {application.status !== 'REJECTED' && (
          <div className="grid grid-cols-3 gap-3 pt-2">
            {[
              { label: 'Submitted', active: true },
              {
                label: 'Under Review',
                active:
                  application.status === 'UNDER_REVIEW' || application.status === 'APPROVED',
              },
              { label: 'Approved', active: application.status === 'APPROVED' },
            ].map((step, index) => (
              <div
                key={step.label}
                className={`rounded-lg px-3 py-2.5 border text-xs font-semibold flex items-center gap-2 ${
                  step.active
                    ? 'bg-sage/60 border-primary/25 text-primary'
                    : 'bg-cream border-cream-border text-charcoal-muted'
                }`}
              >
                <span
                  className={`w-5 h-5 rounded-full flex items-center justify-center text-[11px] ${
                    step.active ? 'bg-primary text-cream' : 'bg-cream-border text-charcoal-muted'
                  }`}
                >
                  {index + 1}
                </span>
                <span>{step.label}</span>
              </div>
            ))}
          </div>
        )}

        {/* Approved Actions & Role Activation */}
        {application.status === 'APPROVED' && (
          <div className="bg-sage/45 border border-primary/20 rounded-xl p-5 space-y-4">
            <div className="flex flex-col sm:flex-row sm:items-center justify-between gap-4">
              <div className="space-y-1">
                <h3 className="text-sm font-semibold text-charcoal flex items-center gap-2">
                  <ChefHat size={16} className="text-primary" />
                  <span>Ready to manage {application.restaurantName}</span>
                </h3>
                <p className="text-xs text-charcoal-muted">
                  {application.restaurantId
                    ? `Created Restaurant ID #${application.restaurantId}. `
                    : ''}
                  {application.roleAssigned
                    ? 'Your Restaurant Owner role has been granted. Refresh your session to enter your Owner Dashboard.'
                    : 'Your restaurant is created; role provisioning may take a moment to sync.'}
                </p>
              </div>
              <Button
                variant="primary"
                pill
                isLoading={isActivatingOwner}
                onClick={handleOpenOwnerDashboard}
                rightIcon={<ArrowRight size={16} />}
              >
                Open Owner Dashboard
              </Button>
            </div>

            {roleSyncNotice && (
              <div
                role="alert"
                className="p-3.5 rounded-lg bg-white border border-amber-300 text-xs text-charcoal flex flex-col sm:flex-row sm:items-center justify-between gap-3"
              >
                <span>{roleSyncNotice}</span>
                <Button
                  type="button"
                  variant="secondary"
                  size="sm"
                  leftIcon={<LogIn size={13} />}
                  onClick={handleForceReauth}
                >
                  Sign In Again
                </Button>
              </div>
            )}
          </div>
        )}

        {/* Rejected Feedback & Reapply */}
        {application.status === 'REJECTED' && (
          <div className="bg-red-50/70 border border-red-200 rounded-xl p-5 space-y-4">
            <div className="space-y-1.5">
              <p className="text-xs font-semibold uppercase tracking-wider text-red-800">
                Reviewer Reason
              </p>
              <p className="text-sm text-charcoal leading-relaxed">
                {application.rejectionReason ||
                  'No specific explanation was provided by the reviewer.'}
              </p>
              {application.reviewedAt && (
                <p className="text-xs text-charcoal-muted">
                  Reviewed on {new Date(application.reviewedAt).toLocaleString()}
                </p>
              )}
            </div>
            <div>
              <Link to="/become-a-restaurant-owner">
                <Button variant="primary" pill leftIcon={<FilePlus2 size={15} />}>
                  Submit New Application
                </Button>
              </Link>
            </div>
          </div>
        )}
      </div>

      {/* Application Summary Details */}
      <div className="bg-cream-card border border-cream-border rounded-xl p-6 sm:p-8 shadow-warm-sm space-y-5">
        <div className="flex items-center justify-between border-b border-cream-border pb-4">
          <h3 className="font-serif text-xl font-semibold text-charcoal">
            Submitted Application Details
          </h3>
          <span className="text-xs text-charcoal-muted flex items-center gap-1.5">
            <Clock size={13} />
            Submitted {new Date(application.createdAt).toLocaleDateString()}
          </span>
        </div>

        <dl className="grid grid-cols-1 sm:grid-cols-2 gap-4 text-sm">
          <div className="p-3.5 rounded-lg bg-cream border border-cream-border/70">
            <dt className="text-xs text-charcoal-muted flex items-center gap-1.5 mb-1">
              <Store size={13} /> Restaurant Name
            </dt>
            <dd className="font-semibold text-charcoal">{application.restaurantName}</dd>
          </div>

          <div className="p-3.5 rounded-lg bg-cream border border-cream-border/70">
            <dt className="text-xs text-charcoal-muted flex items-center gap-1.5 mb-1">
              <Utensils size={13} /> Cuisine Type
            </dt>
            <dd className="font-semibold text-charcoal">{application.cuisineType}</dd>
          </div>

          <div className="p-3.5 rounded-lg bg-cream border border-cream-border/70">
            <dt className="text-xs text-charcoal-muted flex items-center gap-1.5 mb-1">
              <Mail size={13} /> Business Email
            </dt>
            <dd className="font-medium text-charcoal break-all">{application.email}</dd>
          </div>

          <div className="p-3.5 rounded-lg bg-cream border border-cream-border/70">
            <dt className="text-xs text-charcoal-muted flex items-center gap-1.5 mb-1">
              <Phone size={13} /> Contact Number
            </dt>
            <dd className="font-medium text-charcoal">{application.contactNumber}</dd>
          </div>

          <div className="sm:col-span-2 p-3.5 rounded-lg bg-cream border border-cream-border/70">
            <dt className="text-xs text-charcoal-muted flex items-center gap-1.5 mb-1">
              <MapPin size={13} /> Business Address
            </dt>
            <dd className="font-medium text-charcoal">{application.address}</dd>
          </div>

          {application.description && (
            <div className="sm:col-span-2 p-3.5 rounded-lg bg-cream border border-cream-border/70">
              <dt className="text-xs text-charcoal-muted mb-1">Description</dt>
              <dd className="text-charcoal leading-relaxed whitespace-pre-line">
                {application.description}
              </dd>
            </div>
          )}
        </dl>
      </div>
    </div>
  );
};
