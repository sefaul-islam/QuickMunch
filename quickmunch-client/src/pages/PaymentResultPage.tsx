import React, { useEffect, useState } from 'react';
import { Link, useSearchParams } from 'react-router-dom';
import { useQueryClient } from '@tanstack/react-query';
import {
  CheckCircle2,
  XCircle,
  AlertTriangle,
  ArrowRight,
  RefreshCw,
  CreditCard,
  Receipt,
  AlertCircle,
} from 'lucide-react';
import { Button } from '../components/ui/Button';
import { useAuth } from '../hooks/useAuth';
import { useInitiatePaymentMutation, usePaymentByTranIdQuery } from '../hooks/queries/usePaymentQueries';
import { generateIdempotencyKey, redirectToGateway } from '../api/payments';
import { ApiError } from '../api/apiError';
import { queryKeys } from '../hooks/queries/queryKeys';

export interface PaymentResultPageProps {
  outcome: 'success' | 'fail' | 'cancel';
}

export const PaymentResultPage: React.FC<PaymentResultPageProps> = ({ outcome }) => {
  const [searchParams] = useSearchParams();
  const { isAuthenticated, user } = useAuth();
  const queryClient = useQueryClient();

  const tranId = searchParams.get('tranId');
  const orderIdParam = searchParams.get('orderId');
  const statusParam = searchParams.get('status');

  const paymentQuery = usePaymentByTranIdQuery(tranId);
  const initiatePaymentMutation = useInitiatePaymentMutation();
  const [retryError, setRetryError] = useState<string | null>(null);

  useEffect(() => {
    if (isAuthenticated) {
      queryClient.invalidateQueries({ queryKey: queryKeys.orders.all() });
    }
  }, [isAuthenticated, queryClient]);

  const payment = paymentQuery.data;
  const resolvedOrderId = payment?.orderId ?? (orderIdParam ? Number(orderIdParam) : null);
  const resolvedStatus = payment?.status ?? statusParam ?? outcome.toUpperCase();

  const isVerifiedSuccess =
    resolvedStatus === 'PAID' || (outcome === 'success' && resolvedStatus !== 'VALIDATION_FAILED' && resolvedStatus !== 'FAILED');
  const isCancelled = resolvedStatus === 'CANCELLED' || outcome === 'cancel';

  const handleRetryPayment = async () => {
    if (!resolvedOrderId || Number.isNaN(resolvedOrderId)) return;
    setRetryError(null);
    try {
      const response = await initiatePaymentMutation.mutateAsync({
        idempotencyKey: generateIdempotencyKey(`retry-${resolvedOrderId}`),
        payload: {
          orderId: resolvedOrderId,
          customerName: user ? [user.firstName, user.lastName].filter(Boolean).join(' ') || undefined : undefined,
          customerPhone: user?.phoneNumber || undefined,
        },
      });
      if (!response.gatewayPageUrl) {
        setRetryError('Payment gateway did not return a checkout URL.');
        return;
      }
      redirectToGateway(response.gatewayPageUrl);
    } catch (err) {
      if (err instanceof ApiError) {
        setRetryError(err.message);
      } else {
        setRetryError('Unable to restart payment right now. Please try from your dashboard.');
      }
    }
  };

  return (
    <div className="py-12 sm:py-16 max-w-2xl mx-auto px-4 sm:px-6">
      <div className="bg-white rounded-2xl border border-cream-border p-6 sm:p-8 shadow-editorial space-y-6">
        <div className="flex flex-col items-center text-center space-y-3">
          {isVerifiedSuccess ? (
            <div className="w-16 h-16 rounded-2xl bg-emerald-50 border border-emerald-200 text-emerald-700 flex items-center justify-center">
              <CheckCircle2 size={34} />
            </div>
          ) : isCancelled ? (
            <div className="w-16 h-16 rounded-2xl bg-amber-50 border border-amber-200 text-amber-700 flex items-center justify-center">
              <AlertTriangle size={34} />
            </div>
          ) : (
            <div className="w-16 h-16 rounded-2xl bg-rose-50 border border-rose-200 text-rose-700 flex items-center justify-center">
              <XCircle size={34} />
            </div>
          )}

          <h1 className="font-serif text-2xl sm:text-3xl font-bold text-charcoal tracking-tight">
            {isVerifiedSuccess
              ? 'Payment Confirmed'
              : isCancelled
                ? 'Payment Cancelled'
                : 'Payment Could Not Be Completed'}
          </h1>
          <p className="text-xs sm:text-sm text-charcoal-muted max-w-md leading-relaxed">
            {isVerifiedSuccess
              ? 'Your SSLCommerz payment has been verified server-side and your order is synced.'
              : isCancelled
                ? 'You cancelled the SSLCommerz checkout session. Your order is still saved so you can pay anytime.'
                : payment?.failureReason ||
                  'The payment gateway could not complete or validate this transaction. You can safely retry.'}
          </p>
        </div>

        {/* Verified Payment Details */}
        {paymentQuery.isLoading ? (
          <div className="p-4 rounded-xl bg-cream-surface/60 border border-cream-border flex items-center justify-center gap-2 text-xs text-charcoal-muted">
            <RefreshCw size={14} className="animate-spin text-primary" />
            <span>Verifying payment details...</span>
          </div>
        ) : (
          <div className="p-4 sm:p-5 rounded-xl bg-cream-surface/60 border border-cream-border space-y-2.5 text-xs">
            <div className="flex items-center gap-2 font-semibold text-charcoal border-b border-cream-border/70 pb-2">
              <Receipt size={14} className="text-primary" />
              <span>Transaction Summary</span>
            </div>

            {payment?.orderNumber && (
              <div className="flex justify-between">
                <span className="text-charcoal-muted">Order Number</span>
                <span className="font-bold text-charcoal">#{payment.orderNumber}</span>
              </div>
            )}

            {resolvedOrderId && !payment?.orderNumber && (
              <div className="flex justify-between">
                <span className="text-charcoal-muted">Order ID</span>
                <span className="font-bold text-charcoal">#{resolvedOrderId}</span>
              </div>
            )}

            {tranId && (
              <div className="flex justify-between">
                <span className="text-charcoal-muted">Transaction ID</span>
                <span className="font-mono text-[11px] font-semibold text-charcoal">{tranId}</span>
              </div>
            )}

            <div className="flex justify-between">
              <span className="text-charcoal-muted">Payment Status</span>
              <span className="font-bold text-charcoal">{resolvedStatus}</span>
            </div>

            {payment && (
              <>
                <div className="flex justify-between">
                  <span className="text-charcoal-muted">Amount</span>
                  <span className="font-bold text-primary tabular-nums">
                    {Number(payment.amount).toFixed(2)} {payment.currency}
                  </span>
                </div>
                {payment.cardType && (
                  <div className="flex justify-between">
                    <span className="text-charcoal-muted">Payment Method</span>
                    <span className="font-medium text-charcoal">{payment.cardType}</span>
                  </div>
                )}
                {payment.bankTranId && (
                  <div className="flex justify-between">
                    <span className="text-charcoal-muted">Bank Reference</span>
                    <span className="font-mono text-[11px] text-charcoal">{payment.bankTranId}</span>
                  </div>
                )}
              </>
            )}
          </div>
        )}

        {retryError && (
          <div
            role="alert"
            className="p-3 rounded-lg bg-rose-50 border border-rose-200 flex items-center gap-2 text-xs text-rose-700"
          >
            <AlertCircle size={15} className="shrink-0" />
            <span>{retryError}</span>
          </div>
        )}

        <div className="flex flex-wrap items-center justify-center gap-3 pt-2">
          {!isVerifiedSuccess && resolvedOrderId && isAuthenticated && (
            <Button
              type="button"
              variant="primary"
              size="sm"
              pill
              isLoading={initiatePaymentMutation.isPending}
              leftIcon={<CreditCard size={15} />}
              onClick={handleRetryPayment}
            >
              Retry Payment
            </Button>
          )}

          <Link
            to="/customer/dashboard"
            className="inline-flex items-center gap-2 px-5 py-2.5 rounded-full bg-primary text-cream hover:bg-primary-hover text-xs font-semibold shadow-warm transition-colors"
          >
            <span>Go to My Orders</span>
            <ArrowRight size={14} />
          </Link>

          <Link
            to="/restaurants"
            className="inline-flex items-center gap-2 px-4 py-2.5 rounded-full bg-cream-surface text-charcoal hover:bg-cream-dark/30 border border-cream-border text-xs font-semibold transition-colors"
          >
            <span>Browse Kitchens</span>
          </Link>
        </div>
      </div>
    </div>
  );
};
