import { Ticket } from 'lucide-react';

const TOKEN_STATUS_LABELS = {
  WAITING: 'Waiting',
  CALLED: 'Called',
  SERVING: 'Serving',
  COMPLETED: 'Completed',
  CANCELLED: 'Cancelled'
};

export default function TokenBadge({ tokenNumber, tokenStatus, showStatus = false }) {
  if (!tokenNumber) {
    return null;
  }

  const statusLabel = tokenStatus ? TOKEN_STATUS_LABELS[tokenStatus] || tokenStatus : null;

  return (
    <span className="token-badge" title={statusLabel ? `Token status: ${statusLabel}` : 'Queue token'}>
      <Ticket size={14} />
      <span>Token #{tokenNumber}</span>
      {showStatus && statusLabel && (
        <span className="token-status-dot">· {statusLabel}</span>
      )}
    </span>
  );
}
