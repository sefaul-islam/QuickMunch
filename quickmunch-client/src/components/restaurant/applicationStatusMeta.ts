import type { ApplicationStatus } from '../../api/types/restaurantApplication';

export interface StatusMeta {
  label: string;
  headline: string;
  description: string;
  badgeClasses: string;
  borderClasses: string;
  surfaceClasses: string;
}

export function getApplicationStatusMeta(status: ApplicationStatus): StatusMeta {
  switch (status) {
    case 'PENDING':
      return {
        label: 'Pending Review',
        headline: 'Application received — awaiting review',
        description:
          'Your restaurant partnership application has been submitted and is currently in our review queue.',
        badgeClasses: 'bg-amber-50 text-amber-800 border-amber-200',
        borderClasses: 'border-amber-200',
        surfaceClasses: 'bg-amber-50/50',
      };
    case 'UNDER_REVIEW':
      return {
        label: 'Under Review',
        headline: 'Our team is reviewing your kitchen',
        description:
          'A QuickMunch administrator is actively inspecting your restaurant details and verification documents.',
        badgeClasses: 'bg-blue-50 text-blue-800 border-blue-200',
        borderClasses: 'border-blue-200',
        surfaceClasses: 'bg-blue-50/50',
      };
    case 'APPROVED':
      return {
        label: 'Approved',
        headline: 'Congratulations — your restaurant is approved!',
        description:
          'Your restaurant profile has been created and partner access is enabled for your account.',
        badgeClasses: 'bg-sage text-primary border-primary/20',
        borderClasses: 'border-primary/25',
        surfaceClasses: 'bg-sage/40',
      };
    case 'REJECTED':
      return {
        label: 'Rejected',
        headline: 'Application needs updates before approval',
        description:
          'Unfortunately, your previous application was not approved. Review the reviewer notes below and submit an updated application when ready.',
        badgeClasses: 'bg-red-50 text-red-700 border-red-200',
        borderClasses: 'border-red-200',
        surfaceClasses: 'bg-red-50/40',
      };
  }
}
