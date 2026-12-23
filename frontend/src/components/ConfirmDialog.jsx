import { AlertTriangle, CheckCircle2, X } from 'lucide-react';

export default function ConfirmDialog({
  open,
  title,
  message,
  confirmLabel = 'Confirm',
  cancelLabel = 'Keep',
  tone = 'danger',
  busy = false,
  onConfirm,
  onCancel
}) {
  if (!open) return null;

  const isPrimary = tone === 'primary';

  return (
    <div className="modal-backdrop" role="dialog" aria-modal="true" aria-labelledby="confirm-dialog-title">
      <div className="modal-card">
        <div className="modal-header">
          <div className="modal-title-wrap">
            {isPrimary ? (
              <CheckCircle2 size={20} color="var(--teal-700)" />
            ) : (
              <AlertTriangle size={20} color="#b91c1c" />
            )}
            <h2 id="confirm-dialog-title">{title}</h2>
          </div>
          <button
            type="button"
            className="icon-btn"
            onClick={onCancel}
            disabled={busy}
            aria-label="Close confirmation"
          >
            <X size={18} />
          </button>
        </div>

        <p className="modal-body">{message}</p>

        <div className="modal-actions">
          <button type="button" className="btn btn-outline" onClick={onCancel} disabled={busy}>
            {cancelLabel}
          </button>
          <button
            type="button"
            className={`btn ${isPrimary ? 'btn-primary' : 'btn-danger'}`}
            onClick={onConfirm}
            disabled={busy}
          >
            {busy ? 'Processing...' : confirmLabel}
          </button>
        </div>
      </div>
    </div>
  );
}
