import React from 'react';
import { Clock, SearchCheck, CheckCircle2, XCircle } from 'lucide-react';
import type { ApplicationStatus } from '../../api/types/restaurantApplication';
import { getApplicationStatusMeta } from './applicationStatusMeta';

const STATUS_ICONS: Record<ApplicationStatus, React.ReactNode> = {
  PENDING: <Clock size={14} className="text-amber-700" />,
  UNDER_REVIEW: <SearchCheck size={14} className="text-blue-700" />,
  APPROVED: <CheckCircle2 size={14} className="text-primary" />,
  REJECTED: <XCircle size={14} className="text-red-600" />,
};

export interface ApplicationStatusBadgeProps {
  status: ApplicationStatus;
  className?: string;
}

export const ApplicationStatusBadge: React.FC<ApplicationStatusBadgeProps> = ({
  status,
  className = '',
}) => {
  const meta = getApplicationStatusMeta(status);
  return (
    <span
      className={`inline-flex items-center gap-1.5 px-3 py-1 rounded-full text-xs font-semibold border ${meta.badgeClasses} ${className}`}
    >
      {STATUS_ICONS[status]}
      <span>{meta.label}</span>
    </span>
  );
};
