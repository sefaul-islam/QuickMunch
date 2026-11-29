import React, { useState } from 'react';
import { Link, useParams } from 'react-router-dom';
import {
  ArrowLeft,
  Store,
  Utensils,
  Mail,
  Phone,
  MapPin,
  Clock,
  CheckCircle2,
  XCircle,
  SearchCheck,
  AlertCircle,
  AlertTriangle,
  RefreshCw,
  UserCheck,
} from 'lucide-react';
import { Button } from '../components/ui/Button';
import { Modal } from '../components/ui/Modal';
import { ApplicationStatusBadge } from '../components/restaurant/ApplicationStatusBadge';
import {
  useAdminRestaurantApplicationDetailQuery,
  useMarkApplicationUnderReviewMutation,
  useUpdateApplicationStatusMutation,
  useReconcileApplicationRoleMutation,
} from '../hooks/queries/useRestaurantApplicationQueries';
import { resolveImageUrl, onRestaurantImgError } from '../lib/imageUtils';
import { ApiError } from '../api/apiError';

interface RejectApplicationModalBodyProps {
  restaurantName: string;
  isSubmitting: boolean;
  serverError: string | null;
  onCancel: () => void;
  onConfirmReject: (reason: string) => Promise<void>;
}

const RejectApplicationModalBody: React.FC<RejectApplicationModalBodyProps> = ({
  restaurantName,
  isSubmitting,
  serverError,
  onCancel,
  onConfirmReject,
}) => {
  const [reason, setReason] = useState('');
  const [validationError, setValidationError] = useState<string | null>(null);

  const handleSubmit = async (e: React.FormEvent) => {
    e.preventDefault();
    const trimmed = reason.trim();
    if (!trimmed) {
      setValidationError('Please provide an explanation so the applicant knows what to fix.');
      return;
    }
    if (trimmed.length > 500) {
      setValidationError('Rejection reason must be 500 characters or fewer.');
      return;
    }
    setValidationError(null);
    await onConfirmReject(trimmed);
  };

  return (
    <form onSubmit={handleSubmit} className="space-y-4">
      <p className="text-sm text-charcoal-muted leading-relaxed">
        Rejecting <strong>{restaurantName}</strong> notifies the applicant and stores your feedback on
        their application record.
      </p>

      {(validationError || serverError) && (
        <div
          role="alert"
          className="p-3 rounded-lg bg-red-50 border border-red-200 text-xs text-red-700"
        >
          {validationError || serverError}
        </div>
      )}

      <div className="space-y-1.5">
        <div className="flex items-center justify-between">
          <label htmlFor="rejection-reason-input" className="text-xs font-semibold text-charcoal">
            Rejection Reason <span className="text-red-600">*</span>
          </label>
          <span className="text-[11px] text-charcoal-muted tabular-nums">
            {reason.length}/500
          </span>
        </div>
        <textarea
          id="rejection-reason-input"
          rows={4}
          maxLength={500}
          value={reason}
          onChange={(e) => {
            setReason(e.target.value);
            if (validationError) setValidationError(null);
          }}
          placeholder="Explain why the application was rejected (e.g. incomplete business address or contact details)..."
          disabled={isSubmitting}
          className="w-full bg-cream-card text-charcoal text-sm placeholder:text-charcoal-faint border border-cream-border focus:border-primary focus:ring-1 focus:ring-primary rounded-lg p-3 outline-none resize-y"
        />
      </div>

      <div className="flex items-center justify-end gap-2.5 pt-2">
        <Button type="button" variant="ghost" onClick={onCancel} disabled={isSubmitting}>
          Cancel
        </Button>
        <Button
          type="submit"
          variant="terracotta"
          pill
          isLoading={isSubmitting}
          leftIcon={<XCircle size={15} />}
        >
          Confirm Rejection
        </Button>
      </div>
    </form>
  );
};

export const AdminRestaurantApplicationDetailPage: React.FC = () => {
  const { applicationId } = useParams<{ applicationId: string }>();

  const {
    data: application,
    isLoading,
    isError,
    error,
    refetch,
  } = useAdminRestaurantApplicationDetailQuery(applicationId);

  const markUnderReviewMutation = useMarkApplicationUnderReviewMutation();
  const updateStatusMutation = useUpdateApplicationStatusMutation();
  const reconcileRoleMutation = useReconcileApplicationRoleMutation();

  const [isApproveModalOpen, setIsApproveModalOpen] = useState(false);
  const [isRejectModalOpen, setIsRejectModalOpen] = useState(false);
  const [actionSuccessMessage, setActionSuccessMessage] = useState<string | null>(null);
  const [actionErrorMessage, setActionErrorMessage] = useState<string | null>(null);

  const extractErrMsg = (err: unknown, fallback: string) => {
    if (err instanceof ApiError) return err.message;
    return err instanceof Error ? err.message : fallback;
  };

  const handleMarkUnderReview = async () => {
    if (!application) return;
    setActionErrorMessage(null);
    setActionSuccessMessage(null);
    try {
      await markUnderReviewMutation.mutateAsync(application.id);
      setActionSuccessMessage('Application moved to Under Review.');
    } catch (err) {
      setActionErrorMessage(extractErrMsg(err, 'Failed to move application under review.'));
    }
  };

  const handleApproveConfirm = async () => {
    if (!application) return;
    setActionErrorMessage(null);
    setActionSuccessMessage(null);
    try {
      const updated = await updateStatusMutation.mutateAsync({
        id: application.id,
        data: { status: 'APPROVED' },
      });
      setIsApproveModalOpen(false);
      setActionSuccessMessage(
        updated.roleAssigned
          ? `Approved ${updated.restaurantName}, created restaurant profile, and assigned RESTAURANT_OWNER role.`
          : `Approved ${updated.restaurantName} and created restaurant profile. Keycloak role sync is still pending — you can retry below.`
      );
    } catch (err) {
      if (err instanceof ApiError && err.status === 502) {
        setIsApproveModalOpen(false);
        await refetch();
      }
      setActionErrorMessage(extractErrMsg(err, 'Failed to approve application.'));
    }
  };

  const handleRejectConfirm = async (rejectionReason: string) => {
    if (!application) return;
    setActionErrorMessage(null);
    setActionSuccessMessage(null);
    try {
      await updateStatusMutation.mutateAsync({
        id: application.id,
        data: { status: 'REJECTED', rejectionReason },
      });
      setIsRejectModalOpen(false);
      setActionSuccessMessage('Application rejected and reviewer notes saved.');
    } catch (err) {
      setActionErrorMessage(extractErrMsg(err, 'Failed to reject application.'));
    }
  };

  const handleReconcileRole = async () => {
    if (!application) return;
    setActionErrorMessage(null);
    setActionSuccessMessage(null);
    try {
      const updated = await reconcileRoleMutation.mutateAsync(application.id);
      if (updated.roleAssigned) {
        setActionSuccessMessage('Keycloak RESTAURANT_OWNER role reconciled successfully.');
      } else {
        setActionErrorMessage('Role reconciliation did not complete. Verify Keycloak admin configuration.');
      }
    } catch (err) {
      setActionErrorMessage(extractErrMsg(err, 'Failed to reconcile Keycloak role.'));
    }
  };

  if (isLoading) {
    return (
      <div className="max-w-4xl mx-auto px-4 sm:px-6 lg:px-8 py-10 space-y-6">
        <div className="h-5 w-40 bg-cream-border/60 rounded animate-pulse" />
        <div className="bg-cream-card border border-cream-border rounded-xl p-8 space-y-4 animate-pulse">
          <div className="h-8 w-64 bg-cream-border/60 rounded" />
          <div className="h-4 w-full bg-cream-border/40 rounded" />
          <div className="h-32 w-full bg-cream-border/30 rounded" />
        </div>
      </div>
    );
  }

  if (isError || !application) {
    return (
      <div className="max-w-3xl mx-auto px-4 sm:px-6 lg:px-8 py-12 space-y-4">
        <Link
          to="/admin/restaurant-applications"
          className="inline-flex items-center gap-1.5 text-sm font-medium text-primary hover:underline"
        >
          <ArrowLeft size={15} /> Back to Applications
        </Link>
        <div className="bg-cream-card border border-red-200 rounded-xl p-8 text-center space-y-4">
          <AlertCircle size={30} className="text-red-600 mx-auto" />
          <h1 className="font-serif text-2xl font-semibold text-charcoal">
            Application Could Not Be Loaded
          </h1>
          <p className="text-sm text-charcoal-muted">
            {error?.message || 'The requested restaurant application was not found.'}
          </p>
          <Button variant="secondary" size="sm" onClick={() => refetch()}>
            Retry
          </Button>
        </div>
      </div>
    );
  }

  const canMarkUnderReview = application.status === 'PENDING';
  const canDecide =
    application.status === 'PENDING' || application.status === 'UNDER_REVIEW';
  const isBusy =
    markUnderReviewMutation.isPending ||
    updateStatusMutation.isPending ||
    reconcileRoleMutation.isPending;

  const logoUrl = application.logoObjectKey ? resolveImageUrl(application.logoObjectKey) : null;

  return (
    <div className="max-w-4xl mx-auto px-4 sm:px-6 lg:px-8 py-10 space-y-6">
      {/* Breadcrumb */}
      <div>
        <Link
          to="/admin/restaurant-applications"
          className="inline-flex items-center gap-1.5 text-xs font-semibold text-charcoal-muted hover:text-primary transition-colors"
        >
          <ArrowLeft size={14} />
          Back to Restaurant Applications
        </Link>
      </div>

      {/* Feedback Alerts */}
      {actionSuccessMessage && (
        <div
          role="status"
          className="p-4 rounded-xl bg-sage border border-primary/20 text-primary text-sm font-medium flex items-center gap-2.5"
        >
          <CheckCircle2 size={18} className="shrink-0" />
          <span>{actionSuccessMessage}</span>
        </div>
      )}

      {actionErrorMessage && !isApproveModalOpen && !isRejectModalOpen && (
        <div
          role="alert"
          className="p-4 rounded-xl bg-red-50 border border-red-200 text-red-800 text-sm flex items-center gap-2.5"
        >
          <AlertCircle size={18} className="shrink-0 text-red-600" />
          <span>{actionErrorMessage}</span>
        </div>
      )}

      {/* Main Detail Header */}
      <div className="bg-cream-card border border-cream-border rounded-xl p-6 sm:p-8 shadow-warm-sm space-y-6">
        <div className="flex flex-col sm:flex-row sm:items-start justify-between gap-5 border-b border-cream-border pb-6">
          <div className="flex items-start gap-4">
            {logoUrl ? (
              <img
                src={logoUrl}
                alt={`${application.restaurantName} logo`}
                onError={onRestaurantImgError}
                className="w-20 h-20 rounded-xl object-cover border border-cream-border bg-white shrink-0"
              />
            ) : (
              <div className="w-20 h-20 rounded-xl bg-sage/60 text-primary flex items-center justify-center shrink-0 border border-primary/15">
                <Store size={28} />
              </div>
            )}

            <div className="space-y-1.5">
              <div className="flex flex-wrap items-center gap-2.5">
                <span className="text-xs font-mono text-charcoal-muted">
                  Application #{application.id}
                </span>
                <ApplicationStatusBadge status={application.status} />
              </div>
              <h1 className="font-serif text-3xl font-semibold text-charcoal">
                {application.restaurantName}
              </h1>
              <p className="text-xs text-charcoal-muted flex items-center gap-1.5">
                <Clock size={12} />
                Submitted {new Date(application.createdAt).toLocaleString()}
              </p>
            </div>
          </div>

          {/* Review Decision Actions (Hidden for terminal APPROVED / REJECTED) */}
          {canDecide && (
            <div className="flex flex-wrap items-center gap-2.5">
              {canMarkUnderReview && (
                <Button
                  variant="secondary"
                  size="sm"
                  pill
                  isLoading={markUnderReviewMutation.isPending}
                  disabled={isBusy}
                  leftIcon={<SearchCheck size={15} />}
                  onClick={handleMarkUnderReview}
                >
                  Move to Under Review
                </Button>
              )}

              <Button
                variant="primary"
                size="sm"
                pill
                disabled={isBusy}
                leftIcon={<CheckCircle2 size={15} />}
                onClick={() => {
                  setActionErrorMessage(null);
                  setIsApproveModalOpen(true);
                }}
              >
                Approve
              </Button>

              <Button
                variant="terracotta"
                size="sm"
                pill
                disabled={isBusy}
                leftIcon={<XCircle size={15} />}
                onClick={() => {
                  setActionErrorMessage(null);
                  setIsRejectModalOpen(true);
                }}
              >
                Reject
              </Button>
            </div>
          )}
        </div>

        {/* Approved Role Provisioning / Reconciliation Banner */}
        {application.status === 'APPROVED' && (
          <div
            className={`rounded-xl p-4 border flex flex-col sm:flex-row sm:items-center justify-between gap-4 ${
              application.roleAssigned
                ? 'bg-sage/45 border-primary/20'
                : 'bg-amber-50 border-amber-300'
            }`}
          >
            <div className="flex items-start gap-3">
              {application.roleAssigned ? (
                <UserCheck size={18} className="text-primary shrink-0 mt-0.5" />
              ) : (
                <AlertTriangle size={18} className="text-amber-700 shrink-0 mt-0.5" />
              )}
              <div className="space-y-0.5 text-sm">
                <p className="font-semibold text-charcoal">
                  {application.roleAssigned
                    ? 'Restaurant Owner role synced in Keycloak'
                    : 'Keycloak RESTAURANT_OWNER role sync incomplete'}
                </p>
                <p className="text-xs text-charcoal-muted">
                  Created Restaurant ID:{' '}
                  <span className="font-mono font-semibold text-charcoal">
                    {application.restaurantId ?? 'Pending'}
                  </span>
                  {' · '}Reviewed by{' '}
                  <span className="font-mono">{application.reviewedBy || 'Admin'}</span>
                </p>
              </div>
            </div>

            {!application.roleAssigned && (
              <Button
                variant="secondary"
                size="sm"
                pill
                isLoading={reconcileRoleMutation.isPending}
                leftIcon={<RefreshCw size={14} />}
                onClick={handleReconcileRole}
              >
                Retry Keycloak Role Sync
              </Button>
            )}
          </div>
        )}

        {/* Rejected Feedback Banner */}
        {application.status === 'REJECTED' && (
          <div className="rounded-xl p-4 bg-red-50/70 border border-red-200 space-y-1">
            <p className="text-xs font-semibold uppercase tracking-wider text-red-800">
              Rejection Reason
            </p>
            <p className="text-sm text-charcoal">
              {application.rejectionReason || 'No rejection reason recorded.'}
            </p>
            {application.reviewedBy && (
              <p className="text-xs text-charcoal-muted pt-1">
                Reviewed by <span className="font-mono">{application.reviewedBy}</span>
                {application.reviewedAt
                  ? ` on ${new Date(application.reviewedAt).toLocaleString()}`
                  : ''}
              </p>
            )}
          </div>
        )}

        {/* Business Details */}
        <dl className="grid grid-cols-1 sm:grid-cols-2 gap-4 text-sm">
          <div className="p-3.5 rounded-lg bg-cream border border-cream-border/70">
            <dt className="text-xs text-charcoal-muted flex items-center gap-1.5 mb-1">
              <Utensils size={13} /> Cuisine Type
            </dt>
            <dd className="font-semibold text-charcoal">{application.cuisineType}</dd>
          </div>

          <div className="p-3.5 rounded-lg bg-cream border border-cream-border/70">
            <dt className="text-xs text-charcoal-muted mb-1">Applicant Subject ID</dt>
            <dd className="font-mono text-xs text-charcoal break-all">{application.applicantId}</dd>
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

          <div className="sm:col-span-2 p-3.5 rounded-lg bg-cream border border-cream-border/70">
            <dt className="text-xs text-charcoal-muted mb-1">Description</dt>
            <dd className="text-charcoal leading-relaxed whitespace-pre-line">
              {application.description || 'No description provided.'}
            </dd>
          </div>
        </dl>
      </div>

      {/* Approve Confirmation Modal */}
      <Modal
        isOpen={isApproveModalOpen}
        onClose={() => !updateStatusMutation.isPending && setIsApproveModalOpen(false)}
        title="Approve Restaurant Application"
        description={`Confirm onboarding for ${application.restaurantName}`}
        maxWidth="md"
      >
        <div className="space-y-4">
          <p className="text-sm text-charcoal-muted leading-relaxed">
            Approving this application will immediately create the active restaurant record in
            QuickMunch and assign the <strong>RESTAURANT_OWNER</strong> role to the applicant.
          </p>

          {actionErrorMessage && isApproveModalOpen && (
            <div
              role="alert"
              className="p-3 rounded-lg bg-red-50 border border-red-200 text-xs text-red-700"
            >
              {actionErrorMessage}
            </div>
          )}

          <div className="flex items-center justify-end gap-2.5 pt-2">
            <Button
              type="button"
              variant="ghost"
              disabled={updateStatusMutation.isPending}
              onClick={() => setIsApproveModalOpen(false)}
            >
              Cancel
            </Button>
            <Button
              type="button"
              variant="primary"
              pill
              isLoading={updateStatusMutation.isPending}
              leftIcon={<CheckCircle2 size={15} />}
              onClick={handleApproveConfirm}
            >
              Confirm Approval
            </Button>
          </div>
        </div>
      </Modal>

      {/* Reject Reason Modal */}
      <Modal
        isOpen={isRejectModalOpen}
        onClose={() => !updateStatusMutation.isPending && setIsRejectModalOpen(false)}
        title="Reject Restaurant Application"
        description={`Provide feedback for ${application.restaurantName}`}
        maxWidth="md"
      >
        {isRejectModalOpen && (
          <RejectApplicationModalBody
            restaurantName={application.restaurantName}
            isSubmitting={updateStatusMutation.isPending}
            serverError={actionErrorMessage}
            onCancel={() => setIsRejectModalOpen(false)}
            onConfirmReject={handleRejectConfirm}
          />
        )}
      </Modal>
    </div>
  );
};
