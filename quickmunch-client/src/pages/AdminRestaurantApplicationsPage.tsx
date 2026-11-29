import React, { useState } from 'react';
import { Link } from 'react-router-dom';
import {
  Shield,
  RefreshCw,
  ChevronLeft,
  ChevronRight,
  ArrowUpDown,
  AlertCircle,
  Inbox,
  ArrowRight,
  Store,
  Mail,
  Clock,
  CheckCircle2,
  AlertTriangle,
} from 'lucide-react';
import { Button } from '../components/ui/Button';
import { ApplicationStatusBadge } from '../components/restaurant/ApplicationStatusBadge';
import { useAdminRestaurantApplicationsQuery } from '../hooks/queries/useRestaurantApplicationQueries';
import type { ApplicationStatus } from '../api/types/restaurantApplication';
import { resolveImageUrl, onRestaurantImgError } from '../lib/imageUtils';

type StatusFilter = 'ALL' | ApplicationStatus;

const STATUS_TABS: { value: StatusFilter; label: string }[] = [
  { value: 'ALL', label: 'All Applications' },
  { value: 'PENDING', label: 'Pending' },
  { value: 'UNDER_REVIEW', label: 'Under Review' },
  { value: 'APPROVED', label: 'Approved' },
  { value: 'REJECTED', label: 'Rejected' },
];

const SORT_OPTIONS = [
  { value: 'createdAt,desc', label: 'Newest first' },
  { value: 'createdAt,asc', label: 'Oldest first' },
  { value: 'restaurantName,asc', label: 'Restaurant name (A–Z)' },
];

export const AdminRestaurantApplicationsPage: React.FC = () => {
  const [statusFilter, setStatusFilter] = useState<StatusFilter>('ALL');
  const [page, setPage] = useState(0);
  const [sort, setSort] = useState('createdAt,desc');
  const pageSize = 10;

  const { data, isLoading, isError, error, isFetching, refetch } =
    useAdminRestaurantApplicationsQuery({
      status: statusFilter === 'ALL' ? undefined : statusFilter,
      page,
      size: pageSize,
      sort,
    });

  const handleStatusChange = (nextStatus: StatusFilter) => {
    setStatusFilter(nextStatus);
    setPage(0);
  };

  const handleSortChange = (nextSort: string) => {
    setSort(nextSort);
    setPage(0);
  };

  const applications = data?.content || [];
  const totalElements = data?.totalElements ?? 0;
  const totalPages = data?.totalPages ?? 0;
  const currentPage = data?.page ?? page;

  return (
    <div className="max-w-7xl mx-auto px-4 sm:px-6 lg:px-8 py-10 space-y-6">
      {/* Header */}
      <div className="flex flex-col md:flex-row md:items-end justify-between gap-4 border-b border-cream-border pb-6">
        <div>
          <span className="inline-flex items-center gap-1.5 text-xs font-semibold uppercase tracking-wider text-primary bg-sage/70 px-3 py-1 rounded-full mb-2">
            <Shield size={12} />
            Admin Review Console
          </span>
          <h1 className="font-serif text-3xl sm:text-4xl font-semibold text-charcoal tracking-tight">
            Restaurant Applications
          </h1>
          <p className="text-sm text-charcoal-muted mt-1">
            Review prospective restaurant partner applications, verify details, and approve or reject onboarding requests.
          </p>
        </div>

        <div className="flex items-center gap-3 self-start md:self-auto">
          <div className="relative flex items-center">
            <ArrowUpDown
              size={14}
              className="absolute left-3 text-charcoal-muted pointer-events-none"
            />
            <select
              aria-label="Sort applications"
              value={sort}
              onChange={(e) => handleSortChange(e.target.value)}
              className="bg-cream-card border border-cream-border rounded-full pl-8 pr-4 py-2 text-xs font-medium text-charcoal focus:outline-none focus:border-primary cursor-pointer"
            >
              {SORT_OPTIONS.map((opt) => (
                <option key={opt.value} value={opt.value}>
                  {opt.label}
                </option>
              ))}
            </select>
          </div>

          <Button
            variant="secondary"
            size="sm"
            pill
            leftIcon={<RefreshCw size={14} className={isFetching ? 'animate-spin' : ''} />}
            onClick={() => refetch()}
            disabled={isFetching}
          >
            Refresh
          </Button>
        </div>
      </div>

      {/* Status Filter Tabs */}
      <div className="flex flex-wrap items-center justify-between gap-3">
        <div
          role="tablist"
          aria-label="Filter applications by status"
          className="flex flex-wrap items-center gap-2"
        >
          {STATUS_TABS.map((tab) => {
            const active = statusFilter === tab.value;
            return (
              <button
                key={tab.value}
                type="button"
                role="tab"
                aria-selected={active}
                onClick={() => handleStatusChange(tab.value)}
                className={`px-4 py-1.5 rounded-full text-xs font-semibold transition-colors cursor-pointer border ${
                  active
                    ? 'bg-primary text-cream border-primary shadow-warm-sm'
                    : 'bg-cream-card text-charcoal-muted border-cream-border hover:text-charcoal hover:border-charcoal-muted/40'
                }`}
              >
                {tab.label}
              </button>
            );
          })}
        </div>

        {!isLoading && !isError && (
          <p className="text-xs text-charcoal-muted tabular-nums">
            Showing {applications.length} of {totalElements} application
            {totalElements === 1 ? '' : 's'}
          </p>
        )}
      </div>

      {/* Loading State */}
      {isLoading && (
        <div className="space-y-3">
          {[1, 2, 3, 4].map((skeleton) => (
            <div
              key={skeleton}
              className="bg-cream-card border border-cream-border rounded-xl p-5 animate-pulse flex items-center justify-between gap-4"
            >
              <div className="flex items-center gap-4">
                <div className="w-12 h-12 rounded-xl bg-cream-border/60" />
                <div className="space-y-2">
                  <div className="h-4 w-48 bg-cream-border/60 rounded" />
                  <div className="h-3 w-64 bg-cream-border/40 rounded" />
                </div>
              </div>
              <div className="h-8 w-24 bg-cream-border/50 rounded-full" />
            </div>
          ))}
        </div>
      )}

      {/* Error State */}
      {!isLoading && isError && (
        <div
          role="alert"
          className="bg-cream-card border border-red-200 rounded-xl p-6 flex flex-col sm:flex-row sm:items-center justify-between gap-4"
        >
          <div className="flex items-start gap-3">
            <AlertCircle size={20} className="text-red-600 shrink-0 mt-0.5" />
            <div>
              <h2 className="text-sm font-semibold text-charcoal">
                Failed to load applications
              </h2>
              <p className="text-xs text-charcoal-muted mt-1">
                {error?.message || 'Unable to reach the Restaurant Service admin endpoint.'}
              </p>
            </div>
          </div>
          <Button variant="secondary" size="sm" onClick={() => refetch()}>
            Try Again
          </Button>
        </div>
      )}

      {/* Empty State */}
      {!isLoading && !isError && applications.length === 0 && (
        <div className="bg-cream-card border border-cream-border rounded-xl p-10 text-center space-y-3">
          <div className="w-12 h-12 rounded-2xl bg-sage/60 text-primary flex items-center justify-center mx-auto">
            <Inbox size={24} />
          </div>
          <h2 className="font-serif text-xl font-semibold text-charcoal">
            No applications match this filter
          </h2>
          <p className="text-sm text-charcoal-muted max-w-md mx-auto">
            {statusFilter === 'ALL'
              ? 'There are no restaurant owner applications submitted yet.'
              : `There are currently no applications with status ${statusFilter.replace('_', ' ')}.`}
          </p>
          {statusFilter !== 'ALL' && (
            <Button
              variant="secondary"
              size="sm"
              pill
              onClick={() => handleStatusChange('ALL')}
            >
              Show All Applications
            </Button>
          )}
        </div>
      )}

      {/* Application List */}
      {!isLoading && !isError && applications.length > 0 && (
        <div className="space-y-3">
          {applications.map((app) => {
            const logoUrl = app.logoObjectKey ? resolveImageUrl(app.logoObjectKey) : null;

            return (
              <div
                key={app.id}
                className="bg-cream-card border border-cream-border rounded-xl p-5 shadow-warm-sm hover:border-primary/30 transition-colors flex flex-col lg:flex-row lg:items-center justify-between gap-4"
              >
                <div className="flex items-start sm:items-center gap-4 min-w-0">
                  {logoUrl ? (
                    <img
                      src={logoUrl}
                      alt={`${app.restaurantName} logo`}
                      onError={onRestaurantImgError}
                      className="w-14 h-14 rounded-xl object-cover border border-cream-border shrink-0 bg-white"
                    />
                  ) : (
                    <div className="w-14 h-14 rounded-xl bg-sage/60 text-primary flex items-center justify-center shrink-0 border border-primary/15">
                      <Store size={22} />
                    </div>
                  )}

                  <div className="min-w-0 space-y-1">
                    <div className="flex flex-wrap items-center gap-2.5">
                      <h2 className="font-serif text-xl font-semibold text-charcoal truncate">
                        {app.restaurantName}
                      </h2>
                      <ApplicationStatusBadge status={app.status} />
                      {app.status === 'APPROVED' && (
                        <span
                          className={`inline-flex items-center gap-1 text-[11px] font-medium px-2 py-0.5 rounded-full border ${
                            app.roleAssigned
                              ? 'bg-emerald-50 text-emerald-700 border-emerald-200'
                              : 'bg-amber-50 text-amber-800 border-amber-200'
                          }`}
                        >
                          {app.roleAssigned ? (
                            <>
                              <CheckCircle2 size={11} />
                              Owner Role Synced
                            </>
                          ) : (
                            <>
                              <AlertTriangle size={11} />
                              Role Sync Pending
                            </>
                          )}
                        </span>
                      )}
                    </div>

                    <div className="flex flex-wrap items-center gap-x-4 gap-y-1 text-xs text-charcoal-muted">
                      <span className="font-medium text-charcoal">{app.cuisineType}</span>
                      <span className="inline-flex items-center gap-1">
                        <Mail size={12} />
                        {app.email}
                      </span>
                      <span className="inline-flex items-center gap-1">
                        <Clock size={12} />
                        Submitted {new Date(app.createdAt).toLocaleDateString()}
                      </span>
                    </div>
                  </div>
                </div>

                <div className="flex items-center gap-3 self-end lg:self-auto shrink-0">
                  <Link to={`/admin/restaurant-applications/${app.id}`}>
                    <Button
                      variant={
                        app.status === 'PENDING' || app.status === 'UNDER_REVIEW'
                          ? 'primary'
                          : 'secondary'
                      }
                      size="sm"
                      pill
                      rightIcon={<ArrowRight size={14} />}
                    >
                      Inspect Application
                    </Button>
                  </Link>
                </div>
              </div>
            );
          })}
        </div>
      )}

      {/* Pagination Controls */}
      {!isLoading && !isError && totalPages > 1 && (
        <div className="flex items-center justify-between pt-2 border-t border-cream-border">
          <p className="text-xs text-charcoal-muted tabular-nums">
            Page {currentPage + 1} of {totalPages}
          </p>
          <div className="flex items-center gap-2">
            <Button
              variant="secondary"
              size="sm"
              pill
              leftIcon={<ChevronLeft size={14} />}
              disabled={currentPage === 0}
              onClick={() => setPage((p) => Math.max(0, p - 1))}
            >
              Previous
            </Button>
            <Button
              variant="secondary"
              size="sm"
              pill
              rightIcon={<ChevronRight size={14} />}
              disabled={data?.last || currentPage + 1 >= totalPages}
              onClick={() => setPage((p) => p + 1)}
            >
              Next
            </Button>
          </div>
        </div>
      )}
    </div>
  );
};
