import React from 'react';
import {
  Repeat,
  LogOut,
  ExternalLink,
  ChefHat,
  Mail,
  UserCheck,
} from 'lucide-react';
import { useNavigate } from 'react-router-dom';
import { useAuth } from '../../../hooks/useAuth';
import { Button } from '../../../components/ui/Button';
import type { AppRole } from '../../../auth/jwt';

const ROLE_DISPLAY_NAMES: Record<AppRole, string> = {
  CUSTOMER: 'Customer',
  RESTAURANT_OWNER: 'Restaurant Owner',
  DELIVERY_MAN: 'Delivery Partner',
};

export const SettingsTab: React.FC = () => {
  const { user, appRoles, logout } = useAuth();
  const navigate = useNavigate();

  const displayName = user
    ? [user.firstName, user.lastName].filter(Boolean).join(' ') || user.email
    : 'Kitchen Partner';

  return (
    <div className="max-w-3xl space-y-8 animate-fade-in">
      {/* Header */}
      <div className="border-b border-cream-border/70 pb-5">
        <h2 className="font-serif text-2xl sm:text-3xl font-bold text-charcoal tracking-tight">
          Settings & Operating Profile
        </h2>
        <p className="text-xs sm:text-sm text-charcoal-muted mt-0.5">
          Manage your partner account details, active roles, and session preferences.
        </p>
      </div>

      {/* Partner Profile Card */}
      <div className="bg-white rounded-2xl border border-cream-border p-6 shadow-warm-sm space-y-5">
        <div className="flex items-center gap-3 border-b border-cream-border/60 pb-4">
          <div className="w-12 h-12 rounded-2xl bg-terracotta text-cream flex items-center justify-center font-bold text-lg shadow-warm-sm">
            <ChefHat size={24} />
          </div>
          <div>
            <span className="text-[10px] font-bold uppercase tracking-wider text-terracotta-dark bg-terracotta-surface px-2 py-0.5 rounded-full">
              Partner Profile
            </span>
            <h3 className="font-serif text-lg font-bold text-charcoal mt-0.5">{displayName}</h3>
          </div>
        </div>

        <div className="space-y-3 text-xs">
          <div className="flex justify-between py-2 border-b border-cream-border/40">
            <span className="text-charcoal-muted">Full Name</span>
            <span className="font-semibold text-charcoal">
              {[user?.firstName, user?.lastName].filter(Boolean).join(' ') || 'N/A'}
            </span>
          </div>
          <div className="flex justify-between py-2 border-b border-cream-border/40">
            <span className="text-charcoal-muted flex items-center gap-1.5">
              <Mail size={13} />
              <span>Email</span>
            </span>
            <span className="font-semibold text-charcoal">{user?.email || 'N/A'}</span>
          </div>
          <div className="flex justify-between items-center py-2">
            <span className="text-charcoal-muted flex items-center gap-1.5">
              <UserCheck size={13} />
              <span>Account Access</span>
            </span>
            <div className="flex gap-1.5 flex-wrap justify-end">
              {appRoles.map((r) => (
                <span
                  key={r}
                  className="px-2.5 py-0.5 rounded-full bg-primary-surface text-primary text-[11px] font-semibold"
                >
                  {ROLE_DISPLAY_NAMES[r] || r}
                </span>
              ))}
            </div>
          </div>
        </div>

        <div className="pt-2">
          <Button
            type="button"
            variant="secondary"
            size="sm"
            fullWidth
            rightIcon={<ExternalLink size={13} />}
            onClick={() => navigate('/account')}
          >
            Manage Delivery Addresses & Account
          </Button>
        </div>
      </div>

      {/* Account Operations & Role Switch */}
      <div className="bg-white rounded-2xl border border-cream-border p-6 shadow-warm-sm flex flex-col sm:flex-row sm:items-center justify-between gap-4">
        <div>
          <h4 className="font-serif text-base font-bold text-charcoal">Account Session</h4>
          <p className="text-xs text-charcoal-muted mt-0.5">
            Switch between your QuickMunch roles or sign out of your account.
          </p>
        </div>

        <div className="flex items-center gap-3">
          {appRoles.length > 1 && (
            <Button
              type="button"
              variant="secondary"
              size="md"
              leftIcon={<Repeat size={14} className="text-terracotta" />}
              onClick={() => navigate('/select-role')}
            >
              Switch Role
            </Button>
          )}

          <Button
            type="button"
            variant="outline"
            size="md"
            className="!border-rose-200 !text-rose-700 hover:!bg-rose-50"
            leftIcon={<LogOut size={14} />}
            onClick={() => logout({ redirectUri: window.location.origin })}
          >
            Sign Out
          </Button>
        </div>
      </div>
    </div>
  );
};
